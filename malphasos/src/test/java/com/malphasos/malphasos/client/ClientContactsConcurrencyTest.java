package com.malphasos.malphasos.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.client.application.ports.input.ClientServicePort;
import com.malphasos.malphasos.client.application.services.client.commands.AddClientPhoneCommand;
import com.malphasos.malphasos.client.application.services.client.commands.ChooseDocumentContactsCommand;
import com.malphasos.malphasos.client.application.services.client.commands.CreateClientCommand;
import com.malphasos.malphasos.client.application.services.client.commands.RemoveClientPhoneCommand;
import com.malphasos.malphasos.client.domain.client.Client;
import com.malphasos.malphasos.client.domain.client.IdentificationType;
import com.malphasos.malphasos.client.domain.client.PhoneClient;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Dos escrituras de contactos de un mismo cliente a la vez, contra PostgreSQL real (V76, hallazgo de la revisión).
 *
 * <p>Escoger los contactos de los documentos marca y desmarca filas de otros contactos, y Hibernate escribe la fila
 * entera. Sin bloquear la fila del cliente, un {@code PATCH} que escoge el teléfono X mientras otra petición lo retira
 * podía escribir encima {@code b_estado_activo = true} con el valor que leyó, y revivir el teléfono, con las dos
 * respondiendo bien; dos elecciones podían dejar más de dos marcados, y dos altas chocaban con la posición.
 *
 * <p>Cada caso retiene la primera escritura dentro de su transacción, ya volcada a la base —con sus filas bloqueadas,
 * como estaría a mitad de una petición—, lanza la segunda en otro hilo, espera a que la segunda espere a la primera
 * (o termine, si nada la detiene) y solo entonces deja confirmar a la primera.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ClientContactsConcurrencyTest {

    @Autowired private ClientServicePort clientServicePort;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbcTemplate;

    private final List<UUID> creados = new ArrayList<>();
    private ExecutorService hilos;

    @BeforeEach
    void dosHilos() {
        hilos = Executors.newFixedThreadPool(2);
    }

    /** Borra lo que insertó, por identificador: la base es la de todas las pruebas. */
    @AfterEach
    void limpiar() {
        hilos.shutdownNow();
        for (UUID cliente : creados) {
            jdbcTemplate.update("DELETE FROM telefono_cliente WHERE k_id_cliente = ?", cliente);
            jdbcTemplate.update("DELETE FROM correo_cliente WHERE k_id_cliente = ?", cliente);
            jdbcTemplate.update("DELETE FROM cliente WHERE k_id_cliente = ?", cliente);
        }
    }

    private Client unClienteConTelefonos(String... telefonos) {
        String documento = String.format("%011d", Math.floorMod(System.nanoTime(), 100_000_000_000L));
        Client cliente = clientServicePort.create(new CreateClientCommand(
                documento, IdentificationType.NIT_JURIDICO, "Clinica concurrente " + documento, null));
        creados.add(cliente.getId());
        for (String telefono : telefonos) {
            cliente = clientServicePort.addPhone(new AddClientPhoneCommand(cliente.getId(), telefono));
        }

        return cliente;
    }

    private static UUID idDe(Client cliente, String telefono) {
        return cliente.getTelefonos().stream()
                .filter(t -> t.getTelefono().equals(telefono))
                .map(PhoneClient::getId)
                .findFirst()
                .orElseThrow();
    }

    /** Lo que quedó en la base de un teléfono: si está vigente y si está escogido. */
    private Map<String, Object> filaDe(UUID telefono) {
        return jdbcTemplate.queryForMap(
                "SELECT b_estado_activo, b_en_documentos FROM telefono_cliente WHERE k_id_telefono_cliente = ?",
                telefono);
    }

    /**
     * Corre {@code primera} en una transacción que se queda abierta, con lo escrito ya volcado; lanza
     * {@code segunda}, que abre la suya; y suelta la primera cuando la segunda la espera o ya terminó. Devuelve lo
     * que lanzó cada una, o nulo.
     */
    private Throwable[] enCarrera(Runnable primera, Runnable segunda) throws Exception {
        CountDownLatch dentro = new CountDownLatch(1);
        CountDownLatch soltar = new CountDownLatch(1);
        TransactionTemplate transaccion = new TransactionTemplate(transactionManager);

        Future<?> laPrimera = hilos.submit(() -> transaccion.executeWithoutResult(estado -> {
            primera.run();
            // Lo escrito llega a la base y sus filas quedan bloqueadas, como a mitad de una petición.
            entityManager.flush();
            dentro.countDown();
            try {
                if (!soltar.await(30, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Nadie solto la primera transaccion");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }));
        if (!dentro.await(30, TimeUnit.SECONDS)) {
            fail("La primera escritura no llego a retenerse: " + resultado(laPrimera));
        }

        Future<?> laSegunda = hilos.submit(segunda);
        esperarAQueEspereOTermine(laSegunda);
        soltar.countDown();

        return new Throwable[] {resultado(laPrimera), resultado(laSegunda)};
    }

    /** Hasta que la base tenga un bloqueo sin conceder —la segunda esperando— o la segunda haya terminado. */
    private void esperarAQueEspereOTermine(Future<?> segunda) throws InterruptedException {
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (System.nanoTime() < limite) {
            if (segunda.isDone()) {
                return;
            }
            Integer esperando = jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM pg_locks WHERE NOT granted", Integer.class);
            if (esperando != null && esperando > 0) {
                return;
            }
            Thread.sleep(20);
        }
        fail("La segunda escritura ni espero ni termino");
    }

    private static Throwable resultado(Future<?> tarea) throws InterruptedException {
        try {
            tarea.get(60, TimeUnit.SECONDS);
            return null;
        } catch (ExecutionException e) {
            return e.getCause();
        } catch (java.util.concurrent.TimeoutException e) {
            throw new IllegalStateException("Una de las dos escrituras no termino", e);
        }
    }

    @Test
    @DisplayName("retirar X mientras otra peticion lo escoge deja X retirado y sin marca: la eleccion ve el retiro y falla")
    void retirarMientrasSeEscoge() throws Exception {
        Client cliente = unClienteConTelefonos("6011111111", "6012222222");
        UUID x = idDe(cliente, "6011111111");

        Throwable[] errores = enCarrera(
                () -> clientServicePort.removePhone(new RemoveClientPhoneCommand(cliente.getId(), x)),
                () -> clientServicePort.chooseDocumentContacts(
                        new ChooseDocumentContactsCommand(cliente.getId(), List.of(x), List.of())));

        assertThat(errores[0]).isNull();
        // La eleccion llega cuando X ya esta retirado: lo rechaza, y no lo revive con lo que habia leido antes.
        assertThat(errores[1]).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retirado");
        assertThat(filaDe(x)).containsEntry("b_estado_activo", false).containsEntry("b_en_documentos", false);
    }

    @Test
    @DisplayName("escoger X mientras otra peticion lo retira deja X retirado y sin marca")
    void escogerMientrasSeRetira() throws Exception {
        Client cliente = unClienteConTelefonos("6011111111", "6012222222");
        UUID x = idDe(cliente, "6011111111");

        Throwable[] errores = enCarrera(
                () -> clientServicePort.chooseDocumentContacts(
                        new ChooseDocumentContactsCommand(cliente.getId(), List.of(x), List.of())),
                () -> clientServicePort.removePhone(new RemoveClientPhoneCommand(cliente.getId(), x)));

        assertThat(errores).containsOnlyNulls();
        assertThat(filaDe(x)).containsEntry("b_estado_activo", false).containsEntry("b_en_documentos", false);
    }

    @Test
    @DisplayName("dos elecciones a la vez no dejan mas de dos escogidos: gana la ultima entera")
    void dosEleccionesALaVez() throws Exception {
        Client cliente = unClienteConTelefonos("6011111111", "6012222222", "6013333333");
        UUID uno = idDe(cliente, "6011111111");
        UUID dos = idDe(cliente, "6012222222");
        UUID tres = idDe(cliente, "6013333333");

        Throwable[] errores = enCarrera(
                () -> clientServicePort.chooseDocumentContacts(
                        new ChooseDocumentContactsCommand(cliente.getId(), List.of(uno, dos), List.of())),
                () -> clientServicePort.chooseDocumentContacts(
                        new ChooseDocumentContactsCommand(cliente.getId(), List.of(tres), List.of())));

        assertThat(errores).containsOnlyNulls();
        assertThat(jdbcTemplate.queryForList(
                        "SELECT k_id_telefono_cliente FROM telefono_cliente WHERE k_id_cliente = ? AND b_en_documentos",
                        UUID.class, cliente.getId()))
                .containsExactly(tres);
    }

    @Test
    @DisplayName("dos altas de telefono a la vez entran las dos, cada una en su posicion")
    void dosAltasALaVez() throws Exception {
        Client cliente = unClienteConTelefonos("6011111111");

        Throwable[] errores = enCarrera(
                () -> clientServicePort.addPhone(new AddClientPhoneCommand(cliente.getId(), "6012222222")),
                () -> clientServicePort.addPhone(new AddClientPhoneCommand(cliente.getId(), "6013333333")));

        assertThat(errores).containsOnlyNulls();
        assertThat(jdbcTemplate.queryForList(
                        "SELECT i_orden FROM telefono_cliente WHERE k_id_cliente = ? ORDER BY i_orden",
                        Integer.class, cliente.getId()))
                .containsExactly(1, 2, 3);
    }
}

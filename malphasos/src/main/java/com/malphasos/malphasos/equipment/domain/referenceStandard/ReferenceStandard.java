package com.malphasos.malphasos.equipment.domain.referenceStandard;

import com.malphasos.malphasos.equipment.domain.referenceStandard.events.ReferenceStandardCreatedEvent;
import com.malphasos.malphasos.equipment.domain.referenceStandard.events.ReferenceStandardDeactivatedEvent;
import com.malphasos.malphasos.equipment.domain.referenceStandard.events.ReferenceStandardPayload;
import com.malphasos.malphasos.equipment.domain.referenceStandard.events.ReferenceStandardUncertaintiesClearedEvent;
import com.malphasos.malphasos.equipment.domain.referenceStandard.events.ReferenceStandardUncertaintiesClearedPayload;
import com.malphasos.malphasos.equipment.domain.referenceStandard.events.ReferenceStandardUncertaintiesDeclaredEvent;
import com.malphasos.malphasos.equipment.domain.referenceStandard.events.ReferenceStandardUncertaintiesDeclaredPayload;
import com.malphasos.malphasos.equipment.domain.referenceStandard.events.ReferenceStandardUpdatedEvent;
import com.malphasos.malphasos.shared.domain.events.AggregateRoot;
import com.malphasos.malphasos.shared.domain.numeric.SaneDecimal;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * Un equipo patrón de la empresa: el aparato de referencia, con su certificado de calibración vigente,
 * contra el que se toman las lecturas de una verificación (2026-10-14).
 *
 * <p>Decidido por el usuario: los patrones son un catálogo y no texto en cada reporte. El reporte copia lo
 * que el patrón tenía el día del servicio, así que renovar aquí un certificado no reescribe los reportes
 * viejos —es la misma decisión que con los pasos del protocolo—.
 */
@Getter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class ReferenceStandard extends AggregateRoot {

    static final int LARGO_NOMBRE = 120;
    static final int LARGO_MARCA = 80;
    static final int LARGO_SERIE = 60;
    static final int LARGO_CERTIFICADO = 80;

    /** Tope de tamaño: un certificado declara una incertidumbre por unidad, y son pocas. */
    public static final int MAXIMO_DE_INCERTIDUMBRES = 50;

    @EqualsAndHashCode.Include
    private final UUID id;

    private String nombre;

    /** Opcional: un patrón hecho en casa no tiene marca. */
    private String marca;

    private String serie;

    private String certificado;

    private LocalDate vencimientoCertificado;

    /** Lo demás que dicen de él los informes impresos. Nunca nula: sin datos es la ficha vacía. */
    private ReferenceStandardSheet ficha;

    private boolean estadoActivo;

    /**
     * Las incertidumbres que declara su certificado vigente, una por unidad (V70). Son dato del certificado
     * y cambian con él, por eso viven dentro del agregado y no aparte. Se reemplazan enteras.
     */
    private final List<StandardUncertainty> incertidumbres = new ArrayList<>();

    /**
     * La huella del PDF del certificado vigente (V77), o nula: no se ha subido, o el certificado se escribió a mano.
     * Va con el certificado: si cambia su número, el PDF de antes ya no es el suyo.
     */
    private String huellaCertificado;

    private ReferenceStandard(
            UUID id, String nombre, String marca, String serie, String certificado,
            LocalDate vencimientoCertificado, ReferenceStandardSheet ficha, boolean estadoActivo) {
        this.id = id;
        this.nombre = nombre;
        this.marca = marca;
        this.serie = serie;
        this.certificado = certificado;
        this.vencimientoCertificado = vencimientoCertificado;
        this.ficha = ficha;
        this.estadoActivo = estadoActivo;
    }

    public static ReferenceStandard create(
            String nombre, String marca, String serie, String certificado, LocalDate vencimientoCertificado,
            ReferenceStandardSheet ficha) {
        LocalDate vencimiento = exigirFecha(vencimientoCertificado);
        ReferenceStandard patron = new ReferenceStandard(UUID.randomUUID(),
                obligatorio(nombre, "nombre", LARGO_NOMBRE), opcional(marca, "marca", LARGO_MARCA),
                obligatorio(serie, "serie", LARGO_SERIE), obligatorio(certificado, "certificado", LARGO_CERTIFICADO),
                vencimiento, exigirFicha(ficha, vencimiento), true);
        patron.registerEvent(new ReferenceStandardCreatedEvent(
                patron.metadataFor(ReferenceStandardCreatedEvent.TYPE), patron.payload()));

        return patron;
    }

    /**
     * Leer de la base no es un hecho del dominio: no emite. Las incertidumbres van siempre, sin una
     * sobrecarga que las omita: un patrón rehidratado sin ellas y guardado después las borraría de la base.
     *
     * <p><b>Solo para las pruebas</b> y para construir un patrón que nunca tuvo PDF (V77): deja el patrón sin la
     * huella de su certificado, y uno rehidratado así y guardado después perdería su PDF. El almacén usa la de diez
     * argumentos, que la lleva.
     */
    public static ReferenceStandard rehydrate(
            UUID id, String nombre, String marca, String serie, String certificado,
            LocalDate vencimientoCertificado, ReferenceStandardSheet ficha, boolean estadoActivo,
            List<StandardUncertainty> incertidumbres) {
        return rehydrate(id, nombre, marca, serie, certificado, vencimientoCertificado, ficha, estadoActivo,
                incertidumbres, null);
    }

    /**
     * Con la huella del PDF de su certificado vigente (V77). Es la que usa el almacén: la de arriba lo deja sin PDF, y
     * un patrón rehidratado con ella y guardado después perdería el suyo. Por eso solo la usan las pruebas y quien
     * construye un patrón que nunca tuvo PDF.
     */
    public static ReferenceStandard rehydrate(
            UUID id, String nombre, String marca, String serie, String certificado,
            LocalDate vencimientoCertificado, ReferenceStandardSheet ficha, boolean estadoActivo,
            List<StandardUncertainty> incertidumbres, String huellaCertificado) {
        ReferenceStandard patron = new ReferenceStandard(
                id, nombre, marca, serie, certificado, vencimientoCertificado, ficha, estadoActivo);
        patron.incertidumbres.addAll(incertidumbres);
        patron.huellaCertificado = huellaCertificado;

        return patron;
    }

    /** Copia inmutable, sin orden propio. */
    public List<StandardUncertainty> getIncertidumbres() {
        return List.copyOf(incertidumbres);
    }

    /**
     * Corrige sus datos o renueva su certificado: van siempre todos, ficha incluida. No hace nada si son los
     * que ya tenía. Los reportes que ya copiaron este patrón no cambian.
     *
     * <p><b>Si cambia el número del certificado, se borran las incertidumbres que declaraba</b> (V70): eran
     * las de aquel certificado, y dejarlas haría pasar por vigentes valores que nadie revisó contra el
     * nuevo. Renovar solo el vencimiento, o corregir un dato que no es el número, no las toca.
     *
     * <p><b>Y el certificado que sale se devuelve</b> (V77, 2026-12-19): número, empresa, fechas y la huella de su PDF,
     * para que quien guarda lo pase a los anteriores. El patrón queda sin PDF, porque el nuevo se escribió a mano. Sin
     * cambio de número no sale ninguno y la huella se conserva.
     *
     * @return el certificado que salió, si cambió el número
     */
    public Optional<ReplacedCertificate> update(
            String nuevoNombre, String nuevaMarca, String nuevaSerie, String nuevoCertificado,
            LocalDate nuevoVencimiento, ReferenceStandardSheet nuevaFicha) {
        String n = obligatorio(nuevoNombre, "nombre", LARGO_NOMBRE);
        String m = opcional(nuevaMarca, "marca", LARGO_MARCA);
        String s = obligatorio(nuevaSerie, "serie", LARGO_SERIE);
        String c = obligatorio(nuevoCertificado, "certificado", LARGO_CERTIFICADO);
        LocalDate v = exigirFecha(nuevoVencimiento);
        ReferenceStandardSheet f = exigirFicha(nuevaFicha, v);

        if (n.equals(nombre) && Objects.equals(m, marca) && s.equals(serie) && c.equals(certificado)
                && v.equals(vencimientoCertificado) && f.equals(ficha)) {
            return Optional.empty();
        }

        String certificadoAnterior = this.certificado;
        Optional<ReplacedCertificate> saliente = c.equals(certificadoAnterior)
                ? Optional.empty()
                : Optional.of(certificadoVigente());
        this.nombre = n;
        this.marca = m;
        this.serie = s;
        this.certificado = c;
        this.vencimientoCertificado = v;
        this.ficha = f;
        registerEvent(new ReferenceStandardUpdatedEvent(metadataFor(ReferenceStandardUpdatedEvent.TYPE), payload()));

        if (saliente.isPresent()) {
            this.huellaCertificado = null;
            borrarIncertidumbres(certificadoAnterior, c);
        }

        return saliente;
    }

    /**
     * Pone el certificado que una persona confirmó contra su PDF (V77, 2026-12-19), con la huella de ese PDF. Si el
     * número es el vigente —comparado sin espacios en los extremos— <b>completa</b>: cambia los demás datos del
     * certificado y el PDF, y no sale ninguno. Si es otro, <b>renueva</b>: el vigente sale, con su PDF, y sus
     * incertidumbres se borran como al cambiar el número con {@link #update}. Nombre, marca, serie, modelo y código
     * interno no cambian: no son del certificado.
     *
     * <p>Un patrón retirado no recibe certificados: como a un tipo retirado, no se le cambia nada.
     *
     * @return el certificado que salió, si se renovó
     */
    public Optional<ReplacedCertificate> attachCertificate(
            String nuevoCertificado, String empresaCalibradora, LocalDate fechaCalibracion,
            LocalDate nuevoVencimiento, String rango, String resolucion, String huella) {
        if (!estadoActivo) {
            throw new IllegalArgumentException(
                    "El equipo patrón «" + nombre + "» está retirado: no recibe certificados");
        }

        String c = obligatorio(nuevoCertificado, "certificado", LARGO_CERTIFICADO);
        LocalDate v = exigirFecha(nuevoVencimiento);
        ReferenceStandardSheet f = exigirFicha(new ReferenceStandardSheet(ficha.modelo(), ficha.codigoInterno(),
                rango, resolucion, fechaCalibracion, empresaCalibradora), v);
        String h = CertificateFile.requireHuella(huella);

        if (c.equals(certificado) && v.equals(vencimientoCertificado) && f.equals(ficha)
                && h.equals(huellaCertificado)) {
            return Optional.empty();
        }

        String certificadoAnterior = this.certificado;
        Optional<ReplacedCertificate> saliente = c.equals(certificadoAnterior)
                ? Optional.empty()
                : Optional.of(certificadoVigente());

        this.certificado = c;
        this.vencimientoCertificado = v;
        this.ficha = f;
        this.huellaCertificado = h;
        registerEvent(new ReferenceStandardUpdatedEvent(metadataFor(ReferenceStandardUpdatedEvent.TYPE), payload()));

        if (saliente.isPresent()) {
            borrarIncertidumbres(certificadoAnterior, c);
        }

        return saliente;
    }

    /** El certificado vigente tal como está, para pasarlo a los anteriores. */
    private ReplacedCertificate certificadoVigente() {
        return new ReplacedCertificate(certificado, ficha.empresaCalibradora(), ficha.fechaCalibracion(),
                vencimientoCertificado, huellaCertificado);
    }

    private void borrarIncertidumbres(String certificadoAnterior, String certificadoNuevo) {
        if (incertidumbres.isEmpty()) {
            return;
        }

        int borradas = incertidumbres.size();
        incertidumbres.clear();
        registerEvent(new ReferenceStandardUncertaintiesClearedEvent(
                metadataFor(ReferenceStandardUncertaintiesClearedEvent.TYPE),
                new ReferenceStandardUncertaintiesClearedPayload(id, certificadoAnterior, certificadoNuevo, borradas)));
    }

    /**
     * Declara las incertidumbres del certificado vigente, enteras: lo que se envía es lo que queda, y una
     * lista vacía las quita todas. Una por unidad, y sin rangos: una sola U vale para todo el campo de la
     * unidad, como la declara el certificado.
     *
     * <p>Un patrón retirado no las declara, decidido por el usuario: como a un tipo retirado, no se le
     * cambia nada. Si lo pedido es lo que ya había, sin importar el orden, no emite nada.
     */
    public void declareUncertainties(List<StandardUncertainty> pedidas) {
        if (!estadoActivo) {
            throw new IllegalArgumentException(
                    "El equipo patrón «" + nombre + "» está retirado: no se le declaran incertidumbres");
        }
        if (pedidas == null) {
            throw new IllegalArgumentException("La lista de incertidumbres puede estar vacía, pero no faltar");
        }
        if (pedidas.size() > MAXIMO_DE_INCERTIDUMBRES) {
            throw new IllegalArgumentException(
                    "Un certificado declara como mucho " + MAXIMO_DE_INCERTIDUMBRES + " incertidumbres");
        }

        Set<UUID> unidades = new HashSet<>();
        List<StandardUncertainty> nuevas = new ArrayList<>();

        for (StandardUncertainty pedida : pedidas) {
            if (pedida == null || pedida.idUnidad() == null) {
                throw new IllegalArgumentException("Cada incertidumbre necesita su unidad");
            }
            if (!unidades.add(pedida.idUnidad())) {
                throw new IllegalArgumentException("La unidad " + pedida.idUnidad()
                        + " tiene dos incertidumbres: el certificado declara una por unidad");
            }

            StandardUncertainty nueva = new StandardUncertainty(
                    pedida.idUnidad(),
                    decimal(pedida.incertidumbre(), "incertidumbre", 6, 8),
                    decimal(pedida.factorCobertura(), "factor de cobertura", 2, 2));

            if (nueva.incertidumbre().signum() <= 0) {
                throw new IllegalArgumentException("La incertidumbre de un certificado es mayor que cero");
            }
            if (nueva.factorCobertura().compareTo(BigDecimal.ONE) < 0) {
                throw new IllegalArgumentException("El factor de cobertura de un certificado no baja de 1");
            }

            nuevas.add(nueva);
        }

        nuevas.sort(Comparator.comparing(u -> u.idUnidad().toString()));
        List<StandardUncertainty> actuales = new ArrayList<>(incertidumbres);
        actuales.sort(Comparator.comparing(u -> u.idUnidad().toString()));

        if (nuevas.equals(actuales)) {
            return;
        }

        incertidumbres.clear();
        incertidumbres.addAll(nuevas);
        registerEvent(new ReferenceStandardUncertaintiesDeclaredEvent(
                metadataFor(ReferenceStandardUncertaintiesDeclaredEvent.TYPE),
                new ReferenceStandardUncertaintiesDeclaredPayload(id, nuevas.size())));
    }

    /** Retira el patrón sin borrarlo. Retirar dos veces no emite dos eventos. */
    public void deactivate() {
        if (!estadoActivo) {
            return;
        }

        this.estadoActivo = false;
        registerEvent(new ReferenceStandardDeactivatedEvent(
                metadataFor(ReferenceStandardDeactivatedEvent.TYPE), payload()));
    }

    /**
     * Si su certificado vale ese día. El día del vencimiento todavía vale: un certificado «válido hasta
     * el 30» se puede usar el 30.
     */
    public boolean vigenteEl(LocalDate dia) {
        return !dia.isAfter(vencimientoCertificado);
    }

    /** La incertidumbre que su certificado declara para esa unidad, si la declara: MalphasOS no convierte unidades. */
    public Optional<StandardUncertainty> incertidumbreEn(UUID idUnidad) {
        return incertidumbres.stream().filter(declarada -> declarada.idUnidad().equals(idUnidad)).findFirst();
    }

    /**
     * La incertidumbre con la que este patrón calibra ese día un parámetro en esa unidad, si puede: <b>activo, con el
     * certificado vigente y con su incertidumbre declarada en la unidad</b>.
     *
     * <p>Es la regla con la que la orden reparte sus patrones a los parámetros de un reporte de calibración, y con la
     * que decide si pone sola el único que tiene para un tipo (2026-12-11): una sola, en el patrón, porque la usan dos
     * módulos y {@code work-order} no puede leer la de {@code report}. Así lo que la orden pone sola es lo que de
     * verdad llega a los reportes.
     */
    public Optional<StandardUncertainty> incertidumbreParaCalibrarEl(LocalDate dia, UUID idUnidad) {
        if (!estadoActivo || !vigenteEl(dia)) {
            return Optional.empty();
        }

        return incertidumbreEn(idUnidad);
    }

    @Override
    protected String aggregateType() {
        return "ReferenceStandard";
    }

    @Override
    protected String aggregateId() {
        return id.toString();
    }

    private ReferenceStandardPayload payload() {
        return new ReferenceStandardPayload(nombre, serie, certificado, vencimientoCertificado);
    }

    private static String obligatorio(String valor, String campo, int largo) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalArgumentException("Un equipo patrón necesita " + campo);
        }

        return acotado(valor.trim(), campo, largo);
    }

    static String opcional(String valor, String campo, int largo) {
        return valor == null || valor.isBlank() ? null : acotado(valor.trim(), campo, largo);
    }

    private static String acotado(String valor, String campo, int largo) {
        if (valor.length() > largo) {
            throw new IllegalArgumentException(
                    "El campo " + campo + " de un equipo patrón tiene como mucho " + largo + " caracteres");
        }

        return valor;
    }

    /**
     * Cabe en la columna: como mucho {@code decimales} decimales y {@code enteros} cifras enteras. Con la
     * escala fija en la de la columna, para que dos números iguales se comparen iguales.
     */
    private static BigDecimal decimal(BigDecimal valor, String campo, int decimales, int enteros) {
        if (valor == null) {
            throw new IllegalArgumentException("Cada incertidumbre necesita su " + campo);
        }

        BigDecimal sinCeros = SaneDecimal.require(valor, campo).stripTrailingZeros();
        if (sinCeros.scale() > decimales) {
            throw new IllegalArgumentException("El " + campo + " tiene como mucho " + decimales + " decimales");
        }
        if (sinCeros.precision() - sinCeros.scale() > enteros) {
            throw new IllegalArgumentException("El " + campo + " tiene como mucho " + enteros + " cifras enteras");
        }

        return valor.setScale(decimales, RoundingMode.UNNECESSARY);
    }

    private static LocalDate exigirFecha(LocalDate vencimiento) {
        if (vencimiento == null) {
            throw new IllegalArgumentException(
                    "Un equipo patrón necesita la fecha de vencimiento de su certificado");
        }

        return vencimiento;
    }

    /** La calibración que produjo el certificado no puede ser posterior a su vencimiento. */
    private static ReferenceStandardSheet exigirFicha(ReferenceStandardSheet ficha, LocalDate vencimiento) {
        Objects.requireNonNull(ficha, "La ficha de un equipo patrón no es nula: sin datos es VACIA");
        if (ficha.fechaCalibracion() != null && ficha.fechaCalibracion().isAfter(vencimiento)) {
            throw new IllegalArgumentException(
                    "La calibración de un equipo patrón no puede ser posterior al vencimiento de su certificado");
        }

        return ficha;
    }
}

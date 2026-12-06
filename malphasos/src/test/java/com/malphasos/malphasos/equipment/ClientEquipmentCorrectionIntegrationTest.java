package com.malphasos.malphasos.equipment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.malphasos.malphasos.TestcontainersConfiguration;
import com.malphasos.malphasos.dataload.EjemplosDeCarga;
import com.malphasos.malphasos.dataload.UbicacionDelEjemplo;
import com.malphasos.malphasos.equipment.application.ports.output.ClientEquipmentPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.ModelPersistencePort;
import com.malphasos.malphasos.equipment.domain.clientEquipment.ClientEquipment;
import com.malphasos.malphasos.person.application.ports.output.PersonPersistencePort;
import com.malphasos.malphasos.person.application.ports.output.PersonSignaturePersistencePort;
import com.malphasos.malphasos.person.domain.person.PersonSignature;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Corregir el modelo y la serie de un equipo que nada cita (2026-12-05), de punta a punta por el API y contra un
 * PostgreSQL real. Los equipos son los del ejemplo de carga: el tensiómetro DS44 con su serie, y el termómetro
 * con la provisional.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class ClientEquipmentCorrectionIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private ClientEquipmentPersistencePort equipos;
    @Autowired private ModelPersistencePort modelos;
    @Autowired private PersonPersistencePort personas;
    @Autowired private PersonSignaturePersistencePort firmas;

    private static final byte[] FIRMA = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 7};

    private UUID tensiometro;
    private UUID termometro;
    private UUID ds44;

    /**
     * Como dice la guía de carga: el catálogo, la firma del ingeniero, y después todo junto. Con el historial,
     * el tensiómetro y el termómetro tienen reportes.
     */
    private void losEquipos(boolean conHistorial) throws Exception {
        UbicacionDelEjemplo.crear(jdbcTemplate);
        cargar(EjemplosDeCarga.CATALOGO);
        UUID ingeniero = personas.findAll().stream().filter(p -> p.getCedula().equals("1000000001")).findFirst()
                .orElseThrow().getIdentificador();
        firmas.save(ingeniero, new PersonSignature(FIRMA, LocalDateTime.of(2026, 11, 7, 9, 0)));
        if (conHistorial) {
            cargar(EjemplosDeCarga.CATALOGO, EjemplosDeCarga.CLIENTE, EjemplosDeCarga.HISTORIAL);
        } else {
            cargar(EjemplosDeCarga.CATALOGO, EjemplosDeCarga.CLIENTE);
        }
        tensiometro = unidad("WA-123456").getId();
        termometro = equipos.findAll().stream().filter(ClientEquipment::isEstadoActivo)
                .filter(ClientEquipment::isSerieProvisional).findFirst().orElseThrow().getId();
        ds44 = modelos.findAll().stream().filter(m -> m.getNombre().equals("DS44")).findFirst().orElseThrow().getId();
    }

    private void cargar(String... nombres) throws Exception {
        var peticion = multipart("/v1/api/data-loads");
        for (String nombre : nombres) {
            peticion.file(new MockMultipartFile("archivos", nombre, "application/json",
                    EjemplosDeCarga.texto(nombre).getBytes()));
        }
        mockMvc.perform(peticion).andExpect(status().isOk());
    }

    private ClientEquipment unidad(String serie) {
        return equipos.findAll().stream().filter(ClientEquipment::isEstadoActivo)
                .filter(e -> serie.equals(e.getSerie())).findFirst().orElseThrow();
    }

    private static String identidad(UUID modelo, String serie) {
        return serie == null
                ? "{\"idModelo\":\"%s\"}".formatted(modelo)
                : "{\"idModelo\":\"%s\",\"serie\":\"%s\"}".formatted(modelo, serie);
    }

    @Test
    @DisplayName("un equipo que nada cita es corregible, y se le pone otro modelo y su serie")
    void corregirUnoLimpio() throws Exception {
        losEquipos(false);
        mockMvc.perform(get("/v1/api/client-equipments/" + termometro + "/usage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reportes").value(0))
                .andExpect(jsonPath("$.intervencionesExternas").value(0))
                .andExpect(jsonPath("$.foto").value(false))
                .andExpect(jsonPath("$.corregible").value(true))
                .andExpect(jsonPath("$.idModelo").value(equipos.findById(termometro).orElseThrow().getIdModelo().toString()));

        mockMvc.perform(patch("/v1/api/client-equipments/" + termometro + "/identity")
                        .contentType(MediaType.APPLICATION_JSON).content(identidad(ds44, "  TD-777 ")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serie").value("TD-777"))
                .andExpect(jsonPath("$.idModelo").value(ds44.toString()));

        ClientEquipment corregido = equipos.findById(termometro).orElseThrow();
        assertThat(corregido.getIdModelo()).isEqualTo(ds44);
        assertThat(corregido.getSerie()).isEqualTo("TD-777");
    }

    @Test
    @DisplayName("una serie vacía le pone la provisional a uno que tenía una real")
    void serieVaciaEsProvisional() throws Exception {
        losEquipos(false);
        mockMvc.perform(patch("/v1/api/client-equipments/" + tensiometro + "/identity")
                        .contentType(MediaType.APPLICATION_JSON).content(identidad(ds44, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serie").value("P:" + tensiometro.toString().substring(0, 6)));
    }

    @Test
    @DisplayName("la serie que ya tiene otro equipo del mismo modelo responde 409 con su código, y no cambia nada")
    void serieRepetida() throws Exception {
        losEquipos(false);
        mockMvc.perform(patch("/v1/api/client-equipments/" + termometro + "/identity")
                        .contentType(MediaType.APPLICATION_JSON).content(identidad(ds44, "WA-123456")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_025"));

        assertThat(equipos.findById(termometro).orElseThrow().isSerieProvisional()).isTrue();
    }

    @Test
    @DisplayName("una intervención externa, aunque se retire, lo bloquea: 409 con su código")
    void externaRetiradaBloquea() throws Exception {
        losEquipos(false);
        String ruta = "/v1/api/client-equipments/" + termometro + "/external-interventions";
        String creada = mockMvc.perform(post(ruta).contentType(MediaType.APPLICATION_JSON).content("""
                        {"realizada":"2026-11-20","tipoServicio":"CALIBRACION","descripcion":"Calibración",
                         "empresa":"Metrología S.A.S."}
                        """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        mockMvc.perform(delete(ruta + "/" + JsonPath.read(creada, "$.id")))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/v1/api/client-equipments/" + termometro + "/usage"))
                .andExpect(jsonPath("$.intervencionesExternas").value(1))
                .andExpect(jsonPath("$.corregible").value(false));
        mockMvc.perform(patch("/v1/api/client-equipments/" + termometro + "/identity")
                        .contentType(MediaType.APPLICATION_JSON).content(identidad(ds44, "TD-777")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_024"));
    }

    @Test
    @DisplayName("un equipo con reportes no se corrige: los cuenta report, que es quien los tiene")
    void conReportesNoSeCorrige() throws Exception {
        losEquipos(true);

        String uso = mockMvc.perform(get("/v1/api/client-equipments/" + tensiometro + "/usage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.corregible").value(false))
                .andReturn().getResponse().getContentAsString();
        assertThat(((Number) JsonPath.read(uso, "$.reportes")).longValue()).isPositive();

        mockMvc.perform(patch("/v1/api/client-equipments/" + tensiometro + "/identity")
                        .contentType(MediaType.APPLICATION_JSON).content(identidad(ds44, "OTRA")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ERR_EQUIPMENT_024"));
        assertThat(equipos.findById(tensiometro).orElseThrow().getSerie()).isEqualTo("WA-123456");
    }

    @Test
    @DisplayName("sin modelo responde 400, y un equipo que no existe 404")
    void datosInvalidos() throws Exception {
        losEquipos(false);
        mockMvc.perform(patch("/v1/api/client-equipments/" + termometro + "/identity")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"serie\":\"X\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/v1/api/client-equipments/" + UUID.randomUUID() + "/usage"))
                .andExpect(status().isNotFound());
    }
}

package com.malphasos.malphasos.equipment;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.TestcontainersConfiguration;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Comprueba {@code V74} (2026-12-14) sobre datos, en un esquema aparte en {@code V73}: los puntos que ya existen
 * quedan numerados por valor con los vigentes primero, la cantidad de lecturas por punto desaparece, y un borrador
 * con dos lecturas en un punto conserva la primera, numerada 1. Los reportes cerrados no se tocan.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class VerificationPointsInOrderMigrationTest {

    private static final String ESQUEMA = "prueba_v74";
    private static final String S = ESQUEMA + ".";

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID tipo;
    private UUID area;
    private UUID sede;
    private UUID modelo;
    private int equipos;

    @AfterEach
    void borrarEsquema() {
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + ESQUEMA + " CASCADE");
    }

    private void migrarHasta(String version) {
        Flyway.configure()
                .dataSource(dataSource)
                .schemas(ESQUEMA)
                .locations("classpath:db/migration")
                .target(version)
                .load()
                .migrate();
    }

    @BeforeEach
    void unCatalogoEnV73() {
        migrarHasta("73");
        tipo = UUID.randomUUID();
        UUID marca = UUID.randomUUID();
        UUID equipo = UUID.randomUUID();
        UUID fabricante = UUID.randomUUID();
        modelo = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "tipo_equipo (k_id_tipo_equipo, n_nombre_tipo_equipo,"
                + " t_definicion_tecnica, t_recomendaciones_cuidado, t_tecnologia_predominante)"
                + " VALUES (?, 'Oximetro', 'd', 'r', 'ELECTRONICA')", tipo);
        jdbcTemplate.update("INSERT INTO " + S + "marca (k_id_marca, n_nombre_marca) VALUES (?, 'Nonin')", marca);
        jdbcTemplate.update("INSERT INTO " + S + "equipo (k_id_equipo, k_id_tipo_equipo, k_id_marca)"
                + " VALUES (?, ?, ?)", equipo, tipo, marca);
        jdbcTemplate.update("INSERT INTO " + S + "fabricante (k_id_fabricante, n_nombre_fabricante)"
                + " VALUES (?, 'Nonin Medical')", fabricante);
        jdbcTemplate.update("INSERT INTO " + S + "modelo (k_id_modelo, k_id_fabricante, k_id_equipo,"
                + " n_nombre_modelo) VALUES (?, ?, ?, '9590')", modelo, fabricante, equipo);

        UUID ciudad = jdbcTemplate.queryForObject("SELECT k_id_ciudad FROM " + S + "ciudad LIMIT 1", UUID.class);
        // Los disparadores de V19 y V20 buscan en el esquema por defecto, no en este: sigla y número van a mano.
        jdbcTemplate.execute("ALTER TABLE " + S + "cliente DISABLE TRIGGER USER");
        jdbcTemplate.execute("ALTER TABLE " + S + "equipo_cliente DISABLE TRIGGER USER");
        UUID cliente = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "cliente (k_id_cliente, k_documento, n_tipo_identificacion,"
                + " n_razon_social, n_sigla) VALUES (?, '900111', 'NIT_juridico', 'Hospital', 'HOS')", cliente);
        sede = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "sede (k_id_sede, n_nombre_sede, t_calle, t_carrera, t_numero,"
                + " k_id_cliente, k_id_ciudad) VALUES (?, 'Norte', '1', '2', '3', ?, ?)", sede, cliente, ciudad);
        area = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "area_servicio (k_id_area_servicio, n_nombre_area, k_id_sede)"
                + " VALUES (?, 'Urgencias', ?)", area, sede);
    }

    private UUID unaVerificacion(String simbolo, String modalidad, Integer cantidad) {
        UUID id = UUID.randomUUID();
        int filas = jdbcTemplate.update("INSERT INTO " + S + "verificacion_tipo_equipo (k_id_verificacion,"
                + " k_id_tipo_equipo, k_id_unidad_medida, n_modalidad_verificacion, i_cantidad_datos)"
                + " SELECT ?, ?, k_id_unidad_medida, ?, ? FROM " + S + "unidad_medida WHERE n_simbolo_unidad = ?"
                + " LIMIT 1", id, tipo, modalidad, cantidad, simbolo);
        assertThat(filas).describedAs("la unidad " + simbolo + " esta sembrada").isEqualTo(1);
        return id;
    }

    private UUID unPunto(UUID verificacion, String valor, boolean activo) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "punto_verificacion (k_id_punto_verificacion, k_id_verificacion,"
                + " d_valor, b_estado_activo) VALUES (?, ?, ?::numeric, ?)", id, verificacion, valor, activo);
        return id;
    }

    private Integer ordenDe(UUID punto) {
        return jdbcTemplate.queryForObject("SELECT i_orden FROM " + S + "punto_verificacion"
                + " WHERE k_id_punto_verificacion = ?", Integer.class, punto);
    }

    /** Un reporte con ese estado y ese contenido; uno cerrado lleva además su documento congelado. */
    private UUID unReporte(String estado, String contenido) {
        equipos++;
        UUID equipo = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "equipo_cliente (k_id_equipo_cliente, k_serie, k_id_modelo,"
                + " k_id_area_servicio, n_numero_hoja_vida) VALUES (?, ?, ?, ?, ?)",
                equipo, "SN-" + equipos, modelo, area, "HV-HOS-" + equipos);
        UUID orden = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO " + S + "orden_trabajo (k_id_orden_trabajo, k_id_sede, f_fecha_mantenimiento,"
                + " n_periodicidad, t_tipo_servicio, t_estado_ejecucion, t_documento)"
                + " VALUES (?, ?, DATE '2026-01-10', 'ANUAL', 'PREVENTIVO', 'EJECUTADA', ?::jsonb)",
                orden, sede, "{\"numero\": \"4F2A9C\", \"equipos\": []}");
        UUID reporte = UUID.randomUUID();
        boolean cerrado = estado.equals("FINALIZADO");
        jdbcTemplate.update("INSERT INTO " + S + "reporte_servicio (k_id_reporte_servicio, k_id_orden_trabajo,"
                + " k_id_equipo_cliente, t_estado_reporte, t_resultado, f_finalizado, t_documento, t_contenido)"
                + " VALUES (?, ?, ?, ?, ?, ?::timestamp, ?::jsonb, ?::jsonb)",
                reporte, orden, equipo, estado, cerrado ? "OPERATIVO" : null, cerrado ? "2026-01-10 09:00" : null,
                cerrado ? "{\"verificaciones\": [{\"cantidadDatos\": 2}]}" : null, contenido);
        return reporte;
    }

    private String contenido(UUID reporte) {
        return jdbcTemplate.queryForObject("SELECT t_contenido::text FROM " + S + "reporte_servicio"
                + " WHERE k_id_reporte_servicio = ?", String.class, reporte);
    }

    private String documento(UUID reporte) {
        return jdbcTemplate.queryForObject("SELECT t_documento::text FROM " + S + "reporte_servicio"
                + " WHERE k_id_reporte_servicio = ?", String.class, reporte);
    }

    /** Las lecturas de una verificación del contenido, como «punto:secuencia:equipo», en su orden. */
    private List<String> lecturas(UUID reporte, int verificacion) {
        return jdbcTemplate.queryForList("SELECT coalesce(l ->> 'punto', '-') || ':' || (l ->> 'secuencia') || ':'"
                + " || (l ->> 'equipo') FROM " + S + "reporte_servicio r,"
                + " jsonb_array_elements(r.t_contenido -> 'verificaciones' -> ? -> 'lecturas') WITH ORDINALITY AS y(l, j)"
                + " WHERE r.k_id_reporte_servicio = ? ORDER BY y.j", String.class, verificacion, reporte);
    }

    private static String contenidoCon(String verificaciones) {
        return "{\"version\": 2, \"pasos\": [], \"accesorios\": [], \"verificaciones\": " + verificaciones + "}";
    }

    @Test
    @DisplayName("los puntos que ya estan quedan numerados por valor, los vigentes primero, en cada verificacion")
    void numeraLosPuntos() {
        UUID saturacion = unaVerificacion("%SpO2", "patron_constante", 2);
        UUID retirado = unPunto(saturacion, "75", false);
        UUID noventaYOcho = unPunto(saturacion, "98", true);
        UUID ochentaYCinco = unPunto(saturacion, "85", true);
        UUID noventaYCinco = unPunto(saturacion, "95", true);
        UUID pulso = unaVerificacion("lpm", "patron_constante", 1);
        UUID ciento = unPunto(pulso, "140", true);
        UUID cuarenta = unPunto(pulso, "40", true);

        migrarHasta("74");

        assertThat(List.of(ordenDe(ochentaYCinco), ordenDe(noventaYCinco), ordenDe(noventaYOcho), ordenDe(retirado)))
                .containsExactly(1, 2, 3, 4);
        assertThat(List.of(ordenDe(cuarenta), ordenDe(ciento))).containsExactly(1, 2);
    }

    @Test
    @DisplayName("la cantidad de lecturas por punto desaparece, y un valor ya puede repetirse")
    void quitaLaCantidad() {
        UUID saturacion = unaVerificacion("%SpO2", "patron_constante", 2);
        unPunto(saturacion, "98", true);

        migrarHasta("74");

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM information_schema.columns"
                + " WHERE table_schema = ? AND table_name = 'verificacion_tipo_equipo'"
                + " AND column_name = 'i_cantidad_datos'", Integer.class, ESQUEMA)).isZero();
        jdbcTemplate.update("INSERT INTO " + S + "punto_verificacion (k_id_punto_verificacion, k_id_verificacion,"
                + " i_orden, d_valor) VALUES (?, ?, 2, 98)", UUID.randomUUID(), saturacion);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM " + S + "punto_verificacion"
                + " WHERE k_id_verificacion = ? AND d_valor = 98 AND b_estado_activo", Integer.class, saturacion))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("un borrador conserva en cada punto su primera lectura, numerada 1, y no toca las de por tomas")
    void recortaLosBorradores() {
        UUID p98 = UUID.randomUUID();
        UUID p85 = UUID.randomUUID();
        // Las lecturas llegan desordenadas a proposito: se queda la de menor secuencia, no la primera escrita.
        UUID borrador = unReporte("BORRADOR", contenidoCon("""
                [{"id": "%s", "patrones": [], "lecturas": [
                   {"punto": "%s", "secuencia": 2, "patron": 98, "equipo": 97},
                   {"punto": "%s", "secuencia": 1, "patron": 85, "equipo": 86},
                   {"punto": "%s", "secuencia": 1, "patron": 98, "equipo": 99}]},
                 {"id": "%s", "patrones": [], "lecturas": [
                   {"punto": null, "secuencia": 1, "patron": 72, "equipo": 73},
                   {"punto": null, "secuencia": 2, "patron": 80, "equipo": 81}]}]
                """.formatted(UUID.randomUUID(), p98, p85, p98, UUID.randomUUID())));

        migrarHasta("74");

        assertThat(lecturas(borrador, 0)).containsExactly(p85 + ":1:86", p98 + ":1:99");
        assertThat(lecturas(borrador, 1)).containsExactly("-:1:73", "-:2:81");
        // El resto del contenido sigue ahi.
        assertThat(jdbcTemplate.queryForObject("SELECT t_contenido ->> 'version' FROM " + S + "reporte_servicio"
                + " WHERE k_id_reporte_servicio = ?", String.class, borrador)).isEqualTo("2");
    }

    @Test
    @DisplayName("la lectura que queda se renumera a 1 aunque la primera se hubiera borrado")
    void renumeraLaQueQueda() {
        UUID p98 = UUID.randomUUID();
        UUID borrador = unReporte("BORRADOR", contenidoCon("""
                [{"id": "%s", "patrones": [], "lecturas": [
                   {"punto": "%s", "secuencia": 3, "patron": 98, "equipo": 96},
                   {"punto": "%s", "secuencia": 2, "patron": 98, "equipo": 97}]}]
                """.formatted(UUID.randomUUID(), p98, p98)));

        migrarHasta("74");

        assertThat(lecturas(borrador, 0)).containsExactly(p98 + ":1:97");
    }

    @Test
    @DisplayName("un reporte cerrado no se toca: ni su contenido ni su documento")
    void noTocaLosCerrados() {
        UUID p98 = UUID.randomUUID();
        UUID cerrado = unReporte("FINALIZADO", contenidoCon("""
                [{"id": "%s", "patrones": [], "lecturas": [
                   {"punto": "%s", "secuencia": 1, "patron": 98, "equipo": 99},
                   {"punto": "%s", "secuencia": 2, "patron": 98, "equipo": 97}]}]
                """.formatted(UUID.randomUUID(), p98, p98)));
        String contenidoAntes = contenido(cerrado);
        String documentoAntes = documento(cerrado);

        migrarHasta("74");

        assertThat(contenido(cerrado)).isEqualTo(contenidoAntes);
        assertThat(documento(cerrado)).isEqualTo(documentoAntes);
        assertThat(lecturas(cerrado, 0)).hasSize(2);
    }

    @Test
    @DisplayName("un borrador sin segundas lecturas, o sin lecturas, queda igual")
    void noTocaLosBorradoresSinSegundas() {
        UUID p98 = UUID.randomUUID();
        UUID conUna = unReporte("BORRADOR", contenidoCon("""
                [{"id": "%s", "patrones": [{"id": "%s", "desdeOrden": true}], "lecturas": [
                   {"punto": "%s", "secuencia": 1, "patron": 98, "equipo": 99}]},
                 {"id": "%s", "patrones": [], "lecturas": [
                   {"punto": null, "secuencia": 2, "patron": 72, "equipo": 73}]}]
                """.formatted(UUID.randomUUID(), UUID.randomUUID(), p98, UUID.randomUUID())));
        UUID vacio = unReporte("BORRADOR", contenidoCon("[]"));
        String conUnaAntes = contenido(conUna);
        String vacioAntes = contenido(vacio);

        migrarHasta("74");

        assertThat(contenido(conUna)).isEqualTo(conUnaAntes);
        assertThat(contenido(vacio)).isEqualTo(vacioAntes);
    }

    /*
     * Lo que no tiene la forma de siempre (B1 del diseño, tras la revisión de código): la migración no puede tumbar
     * el arranque por una secuencia rara, ni en un borrador ni en un cerrado —el WHERE recorre también los cerrados,
     * y PostgreSQL no promete en qué orden evalúa sus condiciones—. Cada forma rara va en un borrador y en un cerrado
     * junto a una verificación normal con dos lecturas en un punto: en el borrador la normal se recorta, para que se
     * vea que la migración corrió, y la rara queda igual; el cerrado queda igual entero.
     */

    /** Una verificación normal con dos lecturas en el punto 98: la segunda sobra. */
    private static String normalCon(UUID punto) {
        return """
                {"id": "%s", "patrones": [], "lecturas": [
                   {"punto": "%s", "secuencia": 1, "patron": 98, "equipo": 99},
                   {"punto": "%s", "secuencia": 2, "patron": 98, "equipo": 97}]}
                """.formatted(UUID.randomUUID(), punto, punto);
    }

    private String verificacion(UUID reporte, int posicion) {
        return jdbcTemplate.queryForObject("SELECT (t_contenido -> 'verificaciones' -> ?)::text FROM " + S
                + "reporte_servicio WHERE k_id_reporte_servicio = ?", String.class, posicion, reporte);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            // «lecturas» como texto.
            "\"lecturas\": \"basura\"",
            // Una lectura en un punto sin secuencia, junto a una 2 del mismo punto: sin secuencia no se sabe cual es
            // la primera, y quedarse con las dos numeradas 1 duplicaria el punto.
            "\"lecturas\": [{\"punto\": \"%1$s\", \"patron\": 98, \"equipo\": 99},"
                    + " {\"punto\": \"%1$s\", \"secuencia\": 2, \"patron\": 98, \"equipo\": 97}]",
            // Una secuencia de texto que no es un numero.
            "\"lecturas\": [{\"punto\": \"%1$s\", \"secuencia\": 1, \"patron\": 98, \"equipo\": 99},"
                    + " {\"punto\": \"%1$s\", \"secuencia\": \"2a\", \"patron\": 98, \"equipo\": 97}]",
            // Una secuencia booleana.
            "\"lecturas\": [{\"punto\": \"%1$s\", \"secuencia\": true, \"patron\": 98, \"equipo\": 99},"
                    + " {\"punto\": \"%1$s\", \"secuencia\": 2, \"patron\": 98, \"equipo\": 97}]",
            // Una secuencia nula.
            "\"lecturas\": [{\"punto\": \"%1$s\", \"secuencia\": null, \"patron\": 98, \"equipo\": 99},"
                    + " {\"punto\": \"%1$s\", \"secuencia\": 2, \"patron\": 98, \"equipo\": 97}]"})
    @DisplayName("una verificacion con forma rara queda entera como estaba, en un borrador y en un cerrado, sin tumbar"
            + " la migracion")
    void formaRara(String lecturasRaras) {
        String rara = "{\"id\": \"" + UUID.randomUUID() + "\", \"patrones\": [], "
                + lecturasRaras.formatted(UUID.randomUUID()) + "}";
        UUID p98 = UUID.randomUUID();
        UUID borrador = unReporte("BORRADOR", contenidoCon("[" + rara + ", " + normalCon(p98) + "]"));
        UUID cerrado = unReporte("FINALIZADO", contenidoCon("[" + rara + ", " + normalCon(p98) + "]"));
        String raraAntes = verificacion(borrador, 0);
        String cerradoAntes = contenido(cerrado);

        migrarHasta("74");

        assertThat(verificacion(borrador, 0)).isEqualTo(raraAntes);
        assertThat(lecturas(borrador, 1)).describedAs("la normal del mismo borrador si se recorta")
                .containsExactly(p98 + ":1:99");
        assertThat(contenido(cerrado)).isEqualTo(cerradoAntes);
    }

    @Test
    @DisplayName("una secuencia 2.0 es un numero: se compara como numeric, y queda la 1.0 numerada 1")
    void secuenciaNoEntera() {
        UUID p98 = UUID.randomUUID();
        UUID borrador = unReporte("BORRADOR", contenidoCon("""
                [{"id": "%s", "patrones": [], "lecturas": [
                   {"punto": "%s", "secuencia": 2.0, "patron": 98, "equipo": 97},
                   {"punto": "%s", "secuencia": 1.0, "patron": 98, "equipo": 99}]}]
                """.formatted(UUID.randomUUID(), p98, p98)));
        UUID cerrado = unReporte("FINALIZADO", contenidoCon("""
                [{"id": "%s", "patrones": [], "lecturas": [
                   {"punto": "%s", "secuencia": 2.0, "patron": 98, "equipo": 97},
                   {"punto": "%s", "secuencia": 1.5, "patron": 98, "equipo": 99}]}]
                """.formatted(UUID.randomUUID(), p98, p98)));
        String cerradoAntes = contenido(cerrado);

        migrarHasta("74");

        assertThat(lecturas(borrador, 0)).containsExactly(p98 + ":1:99");
        assertThat(contenido(cerrado)).isEqualTo(cerradoAntes);
    }

    @Test
    @DisplayName("dos lecturas del mismo punto con la misma secuencia: queda la que va antes, y el punto no se duplica")
    void mismaSecuencia() {
        UUID p98 = UUID.randomUUID();
        UUID borrador = unReporte("BORRADOR", contenidoCon("""
                [{"id": "%s", "patrones": [], "lecturas": [
                   {"punto": "%s", "secuencia": 2, "patron": 98, "equipo": 96},
                   {"punto": "%s", "secuencia": 2, "patron": 98, "equipo": 97}]}]
                """.formatted(UUID.randomUUID(), p98, p98)));

        migrarHasta("74");

        assertThat(lecturas(borrador, 0)).containsExactly(p98 + ":1:96");
    }

    @Test
    @DisplayName("un borrador con verificaciones vacio o sin ellas queda igual, y un cerrado sin ellas no tumba la"
            + " migracion")
    void sinVerificaciones() {
        UUID vacio = unReporte("BORRADOR", contenidoCon("[]"));
        // CHK_reporte_servicio_contenido (V59) exige el arreglo desde entonces; aqui se quita en este esquema para
        // ver que, si alguno lo hubiera perdido, la migracion lo dejaria como esta en vez de fallar.
        jdbcTemplate.execute("ALTER TABLE " + S + "reporte_servicio DROP CONSTRAINT \"CHK_reporte_servicio_contenido\"");
        String sinEllas = "{\"version\": 2, \"pasos\": [], \"accesorios\": []}";
        UUID borradorSin = unReporte("BORRADOR", sinEllas);
        UUID cerradoSin = unReporte("FINALIZADO", sinEllas);
        UUID borradorTexto = unReporte("BORRADOR", "{\"version\": 2, \"pasos\": [], \"accesorios\": [],"
                + " \"verificaciones\": \"basura\"}");
        List<String> antes = List.of(contenido(vacio), contenido(borradorSin), contenido(cerradoSin),
                contenido(borradorTexto));

        migrarHasta("74");

        assertThat(List.of(contenido(vacio), contenido(borradorSin), contenido(cerradoSin), contenido(borradorTexto)))
                .isEqualTo(antes);
    }

    // ------------------------------------------------ casos añadidos por QA (2026-12-14)

    /** Si el contenido de ese reporte es, como jsonb, exactamente ese. */
    private boolean contenidoEs(UUID reporte, String esperado) {
        return jdbcTemplate.queryForObject("SELECT t_contenido = ?::jsonb FROM " + S + "reporte_servicio"
                + " WHERE k_id_reporte_servicio = ?", Boolean.class, esperado, reporte);
    }

    @Test
    @DisplayName("una lectura sola con secuencia 2 en un punto, sin la 1, se queda y pasa a ser la 1")
    void soloLaSegunda() {
        // El ingeniero borró la primera y dejó la segunda: es la única de ese punto, y no se pierde.
        UUID p98 = UUID.randomUUID();
        UUID p85 = UUID.randomUUID();
        UUID borrador = unReporte("BORRADOR", contenidoCon("""
                [{"id": "%s", "patrones": [], "lecturas": [
                   {"punto": "%s", "secuencia": 1, "patron": 85, "equipo": 86},
                   {"punto": "%s", "secuencia": 2, "patron": 98, "equipo": 97}]}]
                """.formatted(UUID.randomUUID(), p85, p98)));

        migrarHasta("74");

        assertThat(lecturas(borrador, 0)).containsExactly(p85 + ":1:86", p98 + ":1:97");
    }

    @Test
    @DisplayName("una verificación cuyas lecturas no son un arreglo se deja como está, y el resto se recorta igual")
    void lecturasQueNoSonArreglo() {
        // Un contenido que no tiene la forma de siempre no tumba el arranque: esa verificación queda intacta,
        // la de al lado —con una segunda lectura en un punto— se recorta, y lo que no son verificaciones
        // (la calibración, la versión) no se toca.
        UUID p50 = UUID.randomUUID();
        UUID rara = UUID.randomUUID();
        UUID nula = UUID.randomUUID();
        UUID normal = UUID.randomUUID();
        String antes = """
                {"version": 2, "pasos": [], "accesorios": [], "calibracion": {"puntos": [{"secuencia": 3}]},
                 "verificaciones": [
                  {"id": "%s", "patrones": [], "lecturas": {"punto": "%s", "secuencia": 2}},
                  {"id": "%s", "patrones": [], "lecturas": null},
                  {"id": "%s", "patrones": [], "lecturas": [
                     {"punto": "%s", "secuencia": 1, "patron": 50, "equipo": 51},
                     {"punto": "%s", "secuencia": 2, "patron": 50, "equipo": 52}]}]}
                """.formatted(rara, p50, nula, normal, p50, p50);
        String despues = """
                {"version": 2, "pasos": [], "accesorios": [], "calibracion": {"puntos": [{"secuencia": 3}]},
                 "verificaciones": [
                  {"id": "%s", "patrones": [], "lecturas": {"punto": "%s", "secuencia": 2}},
                  {"id": "%s", "patrones": [], "lecturas": null},
                  {"id": "%s", "patrones": [], "lecturas": [
                     {"punto": "%s", "secuencia": 1, "patron": 50, "equipo": 51}]}]}
                """.formatted(rara, p50, nula, normal, p50);
        UUID borrador = unReporte("BORRADOR", antes);

        migrarHasta("74");

        assertThat(contenidoEs(borrador, despues)).isTrue();
    }

    @Test
    @DisplayName("dos puntos con el mismo valor en un borrador: cada uno conserva su lectura (no se recorta por valor)")
    void dosPuntosConElMismoValor() {
        // La migración agrupa por el identificador del punto, no por su valor: un borrador escrito ya con
        // dos puntos 98 —imposible antes de V74, pero la regla tiene que ser la del punto— no pierde ninguna.
        UUID primero98 = UUID.randomUUID();
        UUID segundo98 = UUID.randomUUID();
        UUID borrador = unReporte("BORRADOR", contenidoCon("""
                [{"id": "%s", "patrones": [], "lecturas": [
                   {"punto": "%s", "secuencia": 1, "patron": 98, "equipo": 98},
                   {"punto": "%s", "secuencia": 1, "patron": 98, "equipo": 97},
                   {"punto": "%s", "secuencia": 2, "patron": 98, "equipo": 96}]}]
                """.formatted(UUID.randomUUID(), primero98, segundo98, segundo98)));

        migrarHasta("74");

        assertThat(lecturas(borrador, 0)).containsExactly(primero98 + ":1:98", segundo98 + ":1:97");
    }

    @Test
    @DisplayName("una toma con una secuencia de texto no deja entera su verificacion: las lecturas en un punto se"
            + " recortan igual")
    void tomaRaraJuntoAPuntos() {
        // QA, 2026-12-14. Lo que deja entera una verificación es una lectura en un punto con una secuencia que
        // no es un número; una toma así no, porque nunca se compara con otra: la igualdad de puntos la descarta antes.
        UUID p98 = UUID.randomUUID();
        UUID borrador = unReporte("BORRADOR", contenidoCon("""
                [{"id": "%s", "patrones": [], "lecturas": [
                   {"punto": "%s", "secuencia": 1, "patron": 98, "equipo": 99},
                   {"punto": null, "secuencia": "x", "patron": 70, "equipo": 71},
                   {"punto": "%s", "secuencia": 2, "patron": 98, "equipo": 97}]}]
                """.formatted(UUID.randomUUID(), p98, p98)));

        migrarHasta("74");

        assertThat(lecturas(borrador, 0)).containsExactly(p98 + ":1:99", "-:x:71");
    }
}

package com.malphasos.malphasos.equipment.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.equipment.application.services.lifeSheet.UnaHojaDeVida;
import com.malphasos.malphasos.equipment.domain.intervention.InterventionResult;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PdfMetadata;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import java.time.LocalDate;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * Lo que imprime la hoja de vida en PDF (2026-10-18), leído en el HTML que Gotenberg convierte. Recoge los
 * casos de {@code hoja-de-vida.spec.ts}, que la fijaban cuando la pintaba Angular.
 */
class LifeSheetHtmlRendererTest {

    private static final PoweredByMark MARCA = new PoweredByMark("9.8.7");

    private static final LifeSheetHtmlRenderer RENDERER =
            new LifeSheetHtmlRenderer(motor(), "https://malphasos.example/", MARCA);

    private static SpringTemplateEngine motor() {
        ClassLoaderTemplateResolver plantillas = new ClassLoaderTemplateResolver();
        plantillas.setPrefix("templates/");
        plantillas.setSuffix(".html");
        plantillas.setTemplateMode(TemplateMode.HTML);
        plantillas.setCharacterEncoding("UTF-8");
        SpringTemplateEngine motor = new SpringTemplateEngine();
        motor.setTemplateResolver(plantillas);

        return motor;
    }

    private static Document pintar(UnaHojaDeVida hoja) {
        return Jsoup.parse(RENDERER.render(hoja.impresa()));
    }

    private static List<Element> hojas(Document documento) {
        return documento.select(".hv-hoja");
    }

    @Test
    @DisplayName("dos hojas: la banda con el equipo y el QR que lleva a esta hoja de vida en la aplicación")
    void laBanda() {
        Document documento = pintar(new UnaHojaDeVida());

        assertThat(hojas(documento)).hasSize(2);
        // Con el formato de la cabecera del informe técnico (2026-12-03).
        assertThat(documento.selectFirst(".hv-banda__titulo").text()).isEqualTo("Hoja de vida N.º HV-CDN-0001");
        assertThat(documento.selectFirst(".hv-banda__rotulo").text()).isEqualTo("Clínica de Ejemplo · Urgencias");
        assertThat(documento.selectFirst("[data-equipo]").text()).isEqualTo("Báscula · Kern · MS-200 · Serie SN-1");
        assertThat(documento.selectFirst("[data-equipo] strong").text()).isEqualTo("Báscula");
        // La banda de la hoja 2 va en el encabezado de la tabla que la envuelve: se repite en cada página
        // del historial (2026-12-03).
        assertThat(hojas(documento).get(1).select("table.hv-marco > thead header.hv-banda")).hasSize(1);
        // La segunda hoja, con el número a la derecha como la verificación del informe (2026-12-03).
        assertThat(hojas(documento).get(1).selectFirst("header [data-numero]").text())
                .isEqualTo("Hoja de vida N.º HV-CDN-0001 Báscula Kern MS-200 · Serie SN-1");
        assertThat(documento.selectFirst(".hv-qr svg").attr("aria-label"))
                .endsWith("https://malphasos.example/equipos/" + UnaHojaDeVida.ID + "/hoja-de-vida");
        assertThat(documento.selectFirst(".hv-qr path").attr("d")).isNotBlank();
        // Con dos módulos de margen dentro del dibujo, como el del informe técnico (2026-12-03).
        assertThat(documento.selectFirst(".hv-qr svg").attr("viewBox")).startsWith("-2 -2 ");
    }

    @Test
    @DisplayName("la foto del equipo va en el recuadro de «Qué es» (V58), y sin ella el recuadro dice que falta")
    void laFoto() {
        String foto = "data:image/png;base64,iVBORw0KGgo=";

        Element conFoto = pintar(new UnaHojaDeVida().conFoto(foto)).selectFirst(".hv-que-es .hv-foto");
        Element sinFoto = pintar(new UnaHojaDeVida()).selectFirst(".hv-que-es .hv-foto");

        assertThat(conFoto.tagName()).isEqualTo("img");
        assertThat(conFoto.attr("src")).isEqualTo(foto);
        assertThat(conFoto.attr("alt")).isEqualTo("Foto del equipo");
        assertThat(sinFoto.tagName()).isEqualTo("div");
        assertThat(sinFoto.text()).isEqualTo("Foto del equipo");
        assertThat(pintar(new UnaHojaDeVida()).select(".hv-que-es img")).isEmpty();
    }

    /** Los pares etiqueta-valor de un {@code dl}, en su orden. */
    private static List<String> pares(Element lista) {
        return lista.select("> div").stream()
                .map(dato -> dato.selectFirst("dt").text() + ": " + dato.selectFirst("dd").text())
                .toList();
    }

    @Test
    @DisplayName("el UUID en la fila de estado, y el equipo a la derecha del cliente con su riesgo y su área abajo (2026-12-05)")
    void estadoEIdentificacion() {
        Element primera = hojas(pintar(new UnaHojaDeVida())).get(0);

        Element uuid = primera.select(".hv-estado > div").last();
        assertThat(uuid.selectFirst("dt").text()).isEqualTo("UUID");
        assertThat(uuid.selectFirst("dd").text()).isEqualTo("INT-7");
        assertThat(uuid.selectFirst("dd").hasClass("hv-rojo")).isTrue();
        assertThat(primera.select(".hv-estado dt").eachText()).doesNotContain("Riesgo");

        List<Element> tarjetas = primera.select(".hv-dos > .hv-tarjeta");
        assertThat(tarjetas).extracting(tarjeta -> tarjeta.selectFirst("h2").text())
                .containsExactly("Cliente", "Identificación del equipo");
        assertThat(pares(tarjetas.get(1).selectFirst("dl"))).containsExactly(
                "Tipo: Báscula", "Marca · Modelo: Kern · MS-200", "Serie: SN-1", "Placa: —",
                "Registro INVIMA: INVIMA 2020DM-0001", "Tipo de riesgo: Clase IIa", "Área: Urgencias");
        Element area = tarjetas.get(1).select("dl > div").last();
        assertThat(area.classNames()).contains("hv-ancho", "hv-area");
        assertThat(pares(primera.selectFirst(".hv-rejilla"))).containsExactly(
                "Tecnología: Electrónica", "Uso: Clínico", "Alimentación: Red eléctrica",
                "Voltaje · Corriente: 110 V · 0,1 A", "Potencia · Frecuencia: 20 W · 60 Hz", "Rango: 0 a 200 kg",
                "Resolución: 0,1 kg", "Específicas: —");
        // Bajo la definición y uso, cada dato con su etiqueta y sin el valor (2026-12-06).
        assertThat(primera.select(".hv-que-es h2").eachText())
                .containsExactly("Definición y uso", "Origen y compra del equipo");
        assertThat(pares(primera.selectFirst(".hv-que-es .hv-compra"))).containsExactly(
                "Fabricante: Kern & Sohn", "País de origen: Alemania", "Proveedor: Proveedor Ejemplo",
                "Fecha de compra: 05 mar 2024");
    }

    @Test
    @DisplayName("los cuidados y la limpieza cotidiana van aparte, cada uno con su título (2026-12-05)")
    void cuidadosYLimpieza() {
        Element segunda = hojas(pintar(new UnaHojaDeVida())).get(1);

        assertThat(segunda.select("h2").eachText()).contains("Cuidados del equipo", "Limpieza cotidiana")
                .doesNotContain("Cuidado y limpieza");
        assertThat(segunda.selectFirst(".hv-limpieza").text()).isEqualTo("Paño con alcohol al 70 %");
        assertThat(segunda.text()).doesNotContain("Cada día:");
    }

    @Test
    @DisplayName("la hoja 1 solo lleva lo de tamaño fijo; el protocolo, el cuidado y el historial van en la 2")
    void queVaEnCadaHoja() {
        // Decidido por el usuario el 2026-10-17: el protocolo crece con cada paso y desbordaba la hoja 1.
        Document documento = pintar(new UnaHojaDeVida().conPasos(3));
        Element primera = hojas(documento).get(0);
        Element segunda = hojas(documento).get(1);

        assertThat(primera.text()).contains("Identificación del equipo", "Cliente", "Definición y uso",
                        "Características técnicas")
                .doesNotContain("Protocolo preventivo", "Historial de servicio técnico");
        assertThat(segunda.text()).contains("Protocolo preventivo", "Cuidados del equipo", "Limpieza cotidiana",
                "Historial de servicio técnico");
        assertThat(segunda.select("ol.hv-lista > li")).hasSize(3);
        assertThat(segunda.selectFirst("ol.hv-lista > li").text())
                .isEqualTo("Paso 1. Qué se hace en el paso 1 Para este equipo: Alcohol isopropílico");
    }

    @Test
    @DisplayName("el número de página no lo escribe la hoja: lo pone el pie de cada página")
    void sinPaginaEnLaHoja() {
        // Decía «Página 2» aunque el historial ocupara tres páginas.
        assertThat(pintar(new UnaHojaDeVida()).text()).doesNotContain("Página");
    }

    @Test
    @DisplayName("el pie dice el código del formato, la fecha y qué página es de cuántas")
    void elPie() {
        Document pie = Jsoup.parse(RENDERER.renderPie(new UnaHojaDeVida().impresa()));

        assertThat(pie.text()).contains("FT-HV-01 · Actualizada el 18 oct 2026");
        assertThat(pie.select(".pageNumber")).hasSize(1);
        assertThat(pie.select(".totalPages")).hasSize(1);
    }

    @Test
    @DisplayName("R5 · el pie lleva a la derecha la marca «Powered by MalphasOS» y luego el número, centrados en vertical")
    void laMarcaEnElPie() {
        Document pie = Jsoup.parse(RENDERER.renderPie(new UnaHojaDeVida().impresa()));

        Element derecha = pie.selectFirst(".pie > .pie__derecha");
        assertThat(derecha).isNotNull();
        assertThat(derecha.children()).hasSize(2);
        Element marca = derecha.child(0);
        assertThat(marca.tagName()).isEqualTo("img");
        assertThat(marca.attr("src")).isEqualTo(MARCA.dataUri());
        assertThat(marca.attr("alt")).isEmpty();
        assertThat(marca.hasAttr("alt")).isTrue();
        assertThat(marca.attr("height")).isEqualTo("20");
        assertThat(derecha.child(1).text()).isEqualTo("Página de");
        assertThat(derecha.child(1).select(".pageNumber, .totalPages")).hasSize(2);
        // Una sola vez: el pie se repite en cada página.
        assertThat(pie.select("img")).hasSize(1);

        String css = pie.select("style").html().replaceAll("\\s+", " ");
        assertThat(css).contains(".pie { display: flex; justify-content: space-between; align-items: center;")
                .contains(".pie__derecha { display: flex; align-items: center; gap: 20px; }")
                // C6 · 20 px con -2 px arriba y abajo: la fila sigue de 16 px y la línea del pie no se mueve.
                .contains(".pie__derecha img { display: block; height: 20px; margin: -2px 0; }");
    }

    @Test
    @DisplayName("R5 · la marca está también sin empresa configurada, y la hoja no la lleva: va solo en el pie")
    void laMarcaSinEmpresaYSoloEnElPie() {
        Document pie = Jsoup.parse(RENDERER.renderPie(new UnaHojaDeVida().sinEmpresa().impresa()));

        assertThat(pie.selectFirst(".pie__derecha img").attr("src")).isEqualTo(MARCA.dataUri());
        assertThat(RENDERER.render(new UnaHojaDeVida().impresa())).doesNotContain(MARCA.dataUri());
    }

    @Test
    @DisplayName("cada hoja mide la carta menos el margen del pie, que es donde Gotenberg lo pone")
    void altoDeHoja() {
        assertThat(LifeSheetHtmlRenderer.ALTO_DE_HOJA).isEqualTo("10.50in");
        assertThat(pintar(new UnaHojaDeVida()).selectFirst("style").data()).contains("min-height: 10.50in");
    }

    @Test
    @DisplayName("el historial marca el resultado por la forma y deja seis renglones para anotar a mano")
    void elHistorial() {
        Document documento = pintar(new UnaHojaDeVida()
                .con(InterventionResult.OPERATIVO_CON_RESTRICCIONES, LocalDate.of(2026, 10, 4)));

        Element fila = documento.selectFirst("tr.hv-fila");
        assertThat(fila.select("td").get(0).text()).isEqualTo("04 oct 2026");
        assertThat(fila.selectFirst(".hv-resultado").hasClass("hv-rojo")).isTrue();
        assertThat(fila.selectFirst(".hv-marca").hasClass("hv-marca--OPERATIVO_CON_RESTRICCIONES")).isTrue();
        assertThat(documento.select("tr.hv-en-blanco")).hasSize(LifeSheetHtmlRenderer.FILAS_EN_BLANCO);
    }

    @Test
    @DisplayName("lo que el cierre baja lo llenan renglones en blanco hasta él, y el resto es margen (2026-11-21)")
    void renglonesHastaLasFirmas() {
        Document documento = Jsoup.parse(RENDERER.render(new UnaHojaDeVida().impresa(), 3 * 44 + 10));

        assertThat(documento.select("tr.hv-en-blanco")).hasSize(LifeSheetHtmlRenderer.FILAS_EN_BLANCO + 3);
        assertThat(documento.selectFirst(".hv-cierre").attr("style")).isEqualTo("margin-top: 18.00px");
    }

    @Test
    @DisplayName("el cierre es el servicio técnico en una línea, sin firmas (2026-12-06)")
    void cierreSinFirmas() {
        Document documento = Jsoup.parse(RENDERER.render(new UnaHojaDeVida().impresa(), 0));

        Element cierre = documento.selectFirst(".hv-cierre");
        assertThat(cierre.selectFirst(".hv-cierre__rotulo").text()).isEqualTo("Servicio técnico");
        assertThat(cierre.children().eachText()).hasSizeGreaterThan(1)
                .allSatisfy(dato -> assertThat(dato).isNotBlank());
        assertThat(documento.text()).doesNotContain("Elaboró", "Recibió", "Profesional responsable");
    }

    @Test
    @DisplayName("sin nada que bajar, un renglón —eran seis hasta el 2026-12-06— y el margen de la plantilla")
    void sinBajar() {
        Document documento = Jsoup.parse(RENDERER.render(new UnaHojaDeVida().impresa(), 0));

        assertThat(documento.select("tr.hv-en-blanco")).hasSize(1);
        assertThat(documento.selectFirst(".hv-cierre").hasAttr("style")).isFalse();
    }

    @Test
    @DisplayName("un historial vacío lo dice: no se esconde")
    void historialVacio() {
        assertThat(pintar(new UnaHojaDeVida()).text()).contains("Sin intervenciones todavía.");
    }

    @Test
    @DisplayName("con logo, un solo escudo, fijo y fuera de las hojas: se repite en cada página (2026-12-03)")
    void unSoloEscudo() {
        Document documento = pintar(new UnaHojaDeVida().conLogo(new com.malphasos.malphasos.company.domain
                .serviceCompany.CompanyLogo(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 1},
                        "image/png")));

        assertThat(documento.select("img.hv-escudo")).singleElement()
                .satisfies(escudo -> assertThat(escudo.parent().tagName()).isEqualTo("body"));
        assertThat(documento.select(".hv-hoja img.hv-escudo")).isEmpty();
    }

    @Test
    @DisplayName("sin logo no hay escudo ni imagen en la banda, y sin empresa el documento sale igual")
    void sinLogoNiEmpresa() {
        assertThat(pintar(new UnaHojaDeVida()).select("img")).isEmpty();
        assertThat(hojas(pintar(new UnaHojaDeVida().sinEmpresa()))).hasSize(2);
    }

    @Test
    @DisplayName("un equipo dado de baja lo dice en la banda")
    void deBaja() {
        assertThat(pintar(new UnaHojaDeVida().deBaja()).selectFirst("[data-equipo]").text())
                .endsWith("· De baja");
        assertThat(pintar(new UnaHojaDeVida()).selectFirst("[data-equipo]").text()).doesNotContain("De baja");
    }

    @Test
    @DisplayName("el recuadro del cliente no lleva «Responsable», y los teléfonos ocupan su ancho (2026-12-17)")
    void clienteSinResponsable() {
        Document documento = pintar(new UnaHojaDeVida());
        Element cliente = documento.select("section.hv-tarjeta").stream()
                .filter(tarjeta -> tarjeta.selectFirst("h2") != null && tarjeta.selectFirst("h2").text().equals("Cliente"))
                .findFirst()
                .orElseThrow();

        assertThat(cliente.select("dt").eachText())
                .containsExactly("Razón social · NIT", "Sede · Ciudad", "Dirección", "Teléfonos", "Correo");
        // El responsable de la hoja no sale en el recuadro del cliente.
        assertThat(cliente.text()).doesNotContain("Grace Hopper");
        // Sin hueco: con la fila del responsable fuera, los teléfonos van a todo el ancho y el recuadro sigue en
        // cuatro filas.
        Element telefonos = cliente.select("dt").stream().filter(dt -> dt.text().equals("Teléfonos")).findFirst()
                .orElseThrow().parent();
        assertThat(telefonos.hasClass("hv-ancho")).isTrue();
        assertThat(telefonos.selectFirst("dd").text()).isEqualTo("601 000 0000");
    }

    @Test
    @DisplayName("QA: sin «Responsable» en el recuadro del cliente, el historial sigue diciendo quien hizo cada servicio")
    void elHistorialConservaSuResponsable() {
        Document documento = pintar(new UnaHojaDeVida().con(InterventionResult.OPERATIVO, UnaHojaDeVida.HOY));

        Element linea = documento.selectFirst("tr.hv-fila");
        assertThat(linea).isNotNull();
        assertThat(linea.selectFirst(".hv-responsable")).isNotNull();
        assertThat(linea.selectFirst(".hv-responsable").text()).contains("Ada Lovelace");
        assertThat(linea.selectFirst(".hv-descripcion").text()).isEqualTo("Limpieza y verificación eléctrica");
    }

    @Test
    @DisplayName("R10 · la hoja lleva tras el título sus dos <meta>: el autor es la empresa y el creador, MalphasOS con su versión")
    void lasPropiedadesDelPdf() {
        String html = RENDERER.render(new UnaHojaDeVida().impresa());
        Document cabeza = Jsoup.parse(html);
        Element titulo = cabeza.selectFirst("head > title");
        assertThat(titulo.nextElementSibling().attr("name")).isEqualTo("author");
        assertThat(titulo.nextElementSibling().nextElementSibling().attr("name")).isEqualTo("generator");
        assertThat(cabeza.select("head > meta[name=generator]")).singleElement()
                .extracting(e -> e.attr("content")).isEqualTo("MalphasOS 9.8.7");
        assertThat(PdfMetadata.fromHtml(html))
                .contains(new PdfMetadata("Servicios Biomédicos de Ejemplo S.A.S.", MARCA.creador()));
    }

    @Test
    @DisplayName("R11 · sin empresa, el creador sin autor; y el pie no lleva metadatos")
    void lasPropiedadesSinEmpresaYElPie() {
        assertThat(PdfMetadata.fromHtml(RENDERER.render(new UnaHojaDeVida().sinEmpresa().impresa())))
                .contains(new PdfMetadata(null, "MalphasOS 9.8.7"));
        assertThat(PdfMetadata.fromHtml(RENDERER.renderPie(new UnaHojaDeVida().impresa()))).isEmpty();
    }
}

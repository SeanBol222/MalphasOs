package com.malphasos.malphasos.equipment.infrastructure.output.pdf;

import com.malphasos.malphasos.equipment.application.model.lifeSheet.LifeSheetPrint;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.ClosingAtBottom;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PdfFonts;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.QrSvg;
import java.util.Locale;
import java.util.OptionalDouble;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

/**
 * Pinta la hoja de vida en HTML con {@code templates/hoja-de-vida.html}, y su pie con
 * {@code templates/hoja-de-vida-pie.html} (2026-10-18). Va aparte de la conversión para poder probar qué
 * se imprime sin levantar Gotenberg.
 *
 * <p>Lo único que añade a la hoja es lo que depende de dónde corre la aplicación: el QR lleva a esta hoja
 * de vida en el frontend, en la dirección pública que diga {@code app.frontend-url}, y pide iniciar
 * sesión —decidido el 2026-10-05, sin enlace público—.
 */
@Component
public class LifeSheetHtmlRenderer {

    /** El margen de abajo de cada página, donde va el pie, en pulgadas. */
    public static final double MARGEN_DEL_PIE = 0.5;

    /** El alto de cada hoja: la carta menos el margen del pie. */
    static final String ALTO_DE_HOJA = String.format(Locale.ROOT, "%.2fin", 11 - MARGEN_DEL_PIE);

    /**
     * El cierre de la hoja 2 al pie de su última página (2026-11-21). Desde el 2026-12-06, sin las firmas: la
     * empresa del servicio técnico en una línea, y la marca es su rótulo, que el PDF escribe en mayúsculas.
     * La cabecera del historial también lo contiene, pero la marca se busca desde la última página y el cierre
     * siempre está en ella. La línea de base objetivo es la de antes, 21 puntos de relleno sobre el alto de
     * hoja: la última línea del cierre sigue siendo texto de 12 px, y medida contra Gotenberg queda igual.
     * Por debajo del alto de hoja solo está el pie numerado.
     */
    public static final ClosingAtBottom.Spec CIERRE =
            new ClosingAtBottom.Spec("SERVICIO TÉCNICO", 732.75, (11 - MARGEN_DEL_PIE) * 72);

    /**
     * Las líneas en blanco del historial cuando no hay que bajar nada: para anotar a mano. Eran seis hasta el
     * 2026-12-06, cuando el usuario vio el cierre mandado a una página de líneas aunque cabía tras el último
     * servicio: las seis no cabían, el cierre se iba a la página siguiente y esa se llenaba de líneas. Una basta
     * para que el cierre no quede pegado al historial; lo que sobra hasta el pie lo siguen llenando líneas.
     */
    static final int FILAS_EN_BLANCO = 1;

    /** Lo que ocupa una línea en blanco, en píxeles CSS: medido en el PDF, con su borde. */
    static final double ALTO_DE_FILA = 44;

    /** El margen del cierre sobre el historial, el de la plantilla. */
    private static final double MARGEN_DEL_CIERRE = 8;

    /** Un texto de la cabecera del historial, que se repite en cada página por la que pasa la tabla. */
    static final String CABECERA_DEL_HISTORIAL = "Descripción y responsable";

    /**
     * Lo que baja de más el cierre cuando las primeras filas llegan a su página, en píxeles CSS: los márgenes
     * que Chromium quita a lo primero de una página y que vuelven al dejar de serlo. Medido el 2026-12-05 en
     * las hojas de vida reales cuyo cierre estaba solo en su página: 15 en todas.
     */
    static final double LO_QUE_REAPARECE = 15;

    /**
     * Y si tras las filas que caben quedan en la página de antes menos de {@link #HUECO_QUE_RETIENE} píxeles,
     * la primera fila que llega a la del cierre lo baja otros tantos. Medido igual, y barriendo la bajada
     * píxel a píxel en dos hojas: con 26 o más sobrando, nada; con 22 o menos, 44 más.
     */
    static final double LO_QUE_PASA_SI_NO_HAY_HUECO = 44;

    static final double HUECO_QUE_RETIENE = 24;

    /**
     * Cuánto pedir en la primera vuelta (2026-12-05). Bajar el cierre con filas es lineal mientras el historial
     * llega a la página del cierre. Cuando el cierre no cupo detrás del historial y está solo en su página, no:
     * las primeras filas caen en el hueco que dejó en la anterior, sin moverlo, y cuando llegan a su página
     * vuelven sus márgenes. Contarlo a mano costaba una o dos conversiones más en una de cada tres hojas de vida,
     * y en una de cada catorce otra página. Aquí se mide el hueco en el primer PDF —dónde acaba de verdad la
     * última línea del historial— y se piden esas filas de más. Si no acierta, las vueltas siguientes corrigen.
     */
    static double primeraBajada(byte[] pdf, ClosingAtBottom.Posicion donde, double pixeles) {
        if (donde.pagina() < 2 || ClosingAtBottom.contiene(pdf, donde.pagina(), CABECERA_DEL_HISTORIAL)) {
            return pixeles;
        }
        OptionalDouble borde = ClosingAtBottom.bordeMasBajo(pdf, donde.pagina() - 1, CIERRE.limite());
        if (borde.isEmpty()) {
            return pixeles;
        }
        double hueco = (CIERRE.limite() - borde.getAsDouble()) * 4 / 3;
        int caben = (int) Math.floor(hueco / ALTO_DE_FILA);
        double sobra = hueco - caben * ALTO_DE_FILA;

        return pixeles + caben * ALTO_DE_FILA - LO_QUE_REAPARECE
                - (sobra < HUECO_QUE_RETIENE ? LO_QUE_PASA_SI_NO_HAY_HUECO : 0);
    }

    private final ITemplateEngine plantillas;
    private final String frontend;
    private final PoweredByMark marca;

    public LifeSheetHtmlRenderer(ITemplateEngine plantillas, @Value("${app.frontend-url}") String frontend,
            PoweredByMark marca) {
        this.plantillas = plantillas;
        this.marca = marca;
        this.frontend = frontend.endsWith("/") ? frontend.substring(0, frontend.length() - 1) : frontend;
    }

    public String render(LifeSheetPrint hoja) {
        return render(hoja, 0);
    }

    /**
     * Con el cierre bajado tantos píxeles: ver {@link ClosingAtBottom}. Lo que baja lo llenan líneas en
     * blanco del historial, hasta el cierre (2026-11-21, pedido por el usuario); lo que no llega a una
     * línea entera queda de margen.
     */
    public String render(LifeSheetPrint hoja, double bajadaDelCierre) {
        int filas = (int) Math.floor(Math.max(bajadaDelCierre, 0) / ALTO_DE_FILA);
        double resto = bajadaDelCierre - filas * ALTO_DE_FILA;

        Context contexto = contexto(hoja);
        contexto.setVariable("filasEnBlanco", FILAS_EN_BLANCO + filas);
        contexto.setVariable("estiloDelCierre", resto > 0 ? ClosingAtBottom.estilo(MARGEN_DEL_CIERRE + resto) : null);
        contexto.setVariable("qr", QrSvg.of(frontend + "/equipos/" + hoja.idEquipoCliente() + "/hoja-de-vida"));
        contexto.setVariable("altoDeHoja", ALTO_DE_HOJA);
        contexto.setVariable("fuenteLatinaExtendida", PdfFonts.LATINA_EXTENDIDA);

        return plantillas.process("hoja-de-vida", contexto);
    }

    public String renderPie(LifeSheetPrint hoja) {
        return plantillas.process("hoja-de-vida-pie", contexto(hoja));
    }

    /** Lo que comparten la hoja y su pie: la marca va en el pie, que Gotenberg repite en cada página. */
    private Context contexto(LifeSheetPrint hoja) {
        Context contexto = new Context(Locale.forLanguageTag("es-CO"));
        contexto.setVariable("hoja", hoja);
        contexto.setVariable("marca", marca);
        contexto.setVariable("fuenteLatina", PdfFonts.LATINA);

        return contexto;
    }
}

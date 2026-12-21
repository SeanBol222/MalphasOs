package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.malphasos.malphasos.report.application.model.CalibrationSheet;
import com.malphasos.malphasos.report.application.model.ReportDocumentView;
import com.malphasos.malphasos.report.application.model.ReportSheet;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.CalibrationSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnaCalibracion;
import com.malphasos.malphasos.report.application.services.serviceReport.sheet.ReportSheetComposer;
import com.malphasos.malphasos.report.application.sheet.UnInforme;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeCheck;
import com.malphasos.malphasos.report.domain.serviceReport.IntakeState;
import com.malphasos.malphasos.report.domain.serviceReport.ReportDocument;
import com.malphasos.malphasos.report.domain.serviceReport.ServiceResult;
import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * El PDF de un informe cerrado se convierte una vez (2026-12-05): con la plantilla de verdad, para que la
 * huella salga del HTML real, y sin Gotenberg, que se cuenta.
 */
class StoredReportPdfAdapterTest {

    @TempDir
    Path directorio;

    private final GotenbergReportPdfAdapter conversor = mock(GotenbergReportPdfAdapter.class);
    private StoredReportPdfAdapter adaptador;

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

    /** El adaptador de un servidor que corre en esa versión, con el mismo conversor y el mismo directorio. */
    private StoredReportPdfAdapter adaptadorEn(String version) {
        PoweredByMark marca = new PoweredByMark(version);

        return new StoredReportPdfAdapter(conversor, new PrintableReportRenderer(
                new ReportHtmlRenderer(motor(), "http://localhost:5173", marca),
                new CalibrationHtmlRenderer(motor(), "http://localhost:5173", marca)),
                new ReportPdfFileStore(directorio.toString()));
    }

    @BeforeEach
    void montar() {
        adaptador = adaptadorEn("9.8.7");
        when(conversor.render(any())).thenReturn(new byte[] {1}, new byte[] {2}, new byte[] {3});
    }

    private static ReportSheet cerrado(UnInforme informe) {
        return ReportSheetComposer.compose(informe.cerrado(ServiceResult.OPERATIVO).vista());
    }

    private long guardados() throws IOException {
        try (Stream<Path> todos = Files.list(directorio)) {
            return todos.count();
        }
    }

    @Test
    @DisplayName("un informe cerrado se convierte la primera vez, y la segunda se entrega lo guardado")
    void unaVez() throws IOException {
        byte[] primero = adaptador.render(cerrado(new UnInforme().conLecturas()));
        // Compuesto otra vez desde cero, como en otra petición: la huella no depende de la instancia.
        byte[] segundo = adaptador.render(cerrado(new UnInforme().conLecturas()));

        assertThat(segundo).isEqualTo(primero).isEqualTo(new byte[] {1});
        verify(conversor, times(1)).render(any());
        assertThat(guardados()).isEqualTo(1);
    }

    @Test
    @DisplayName("si cambia lo que dice —una firma que llega después, la aprobación—, se convierte otra vez")
    void cambiaLoQueDice() throws IOException {
        adaptador.render(cerrado(new UnInforme()));
        UnInforme corregido = new UnInforme();
        corregido.ingresoOperativo = new IntakeCheck(IntakeState.NO_CONFORME, "No enciende la pantalla ni el piloto");

        byte[] nuevo = adaptador.render(cerrado(corregido));

        assertThat(nuevo).isEqualTo(new byte[] {2});
        verify(conversor, times(2)).render(any());
        // Y el viejo se borra: uno por informe.
        assertThat(guardados()).isEqualTo(1);
    }

    @Test
    @DisplayName("un borrador se convierte siempre, y no se guarda")
    void borrador() throws IOException {
        ReportSheet borrador = ReportSheetComposer.compose(new UnInforme().vista());

        adaptador.render(borrador);
        adaptador.render(borrador);

        assertThat(borrador.borrador()).isTrue();
        verify(conversor, times(2)).render(any());
        assertThat(guardados()).isZero();
    }

    @Test
    @DisplayName("la huella es del HTML entero, y la versión del conversor entra en ella")
    void laHuella() {
        ReportSheet hoja = cerrado(new UnInforme());

        assertThat(adaptador.huella(hoja)).hasSize(64).isEqualTo(adaptador.huella(cerrado(new UnInforme())));
        verify(conversor, never()).render(any());
    }

    /**
     * Un informe cerrado pintado con otros contactos de hoy de su cliente (V76), como lo hace el servicio: el mismo
     * documento congelado con el bloque del cliente cambiado.
     */
    private static ReportSheet cerradoConContactos(List<String> telefonos, List<String> correos) {
        ReportDocumentView vista = new UnInforme().cerrado(ServiceResult.OPERATIVO).vista();
        ReportDocument congelado = vista.documento();
        ReportDocument hoy = congelado.conCliente(congelado.cliente().conContactos(telefonos, correos));

        return ReportSheetComposer.compose(new ReportDocumentView(vista.reporte(), hoy, vista.logo(),
                vista.firmaIngeniero(), vista.firmaRecibe(), vista.congelado(), vista.recibe(), vista.aprobacion()));
    }

    @Test
    @DisplayName("QA V76: otra eleccion de contactos del cliente cambia la huella, y el PDF guardado se regenera")
    void otraEleccionDeContactos() throws IOException {
        ReportSheet antes = cerradoConContactos(List.of("6011111111"), List.of("antes@ejemplo.test"));
        ReportSheet otroTelefono = cerradoConContactos(List.of("6012222222"), List.of("antes@ejemplo.test"));
        ReportSheet otroCorreo = cerradoConContactos(List.of("6011111111"), List.of("hoy@ejemplo.test"));

        assertThat(adaptador.huella(antes))
                .isEqualTo(adaptador.huella(cerradoConContactos(List.of("6011111111"), List.of("antes@ejemplo.test"))))
                .isNotEqualTo(adaptador.huella(otroTelefono))
                .isNotEqualTo(adaptador.huella(otroCorreo));

        adaptador.render(antes);
        byte[] regenerado = adaptador.render(otroTelefono);

        assertThat(regenerado).isEqualTo(new byte[] {2});
        verify(conversor, times(2)).render(any());
        // Uno por informe: el de la eleccion vieja se borra al guardar el nuevo, no antes.
        assertThat(guardados()).isEqualTo(1);
    }

    private static CalibrationSheet calibracion(UnaCalibracion calibracion) {
        UnaCalibracion.Ejemplo ejemplo = calibracion.ejemplo();

        return CalibrationSheetComposer.compose(ejemplo.vista(), ejemplo.calibracion());
    }

    @Test
    @DisplayName("un informe de calibración cerrado también se convierte una vez, con la huella de su propio HTML (2026-12-11)")
    void calibracionUnaVez() throws IOException {
        byte[] primero = adaptador.render(calibracion(UnaCalibracion.termohigrometro()));
        byte[] segundo = adaptador.render(calibracion(UnaCalibracion.termohigrometro()));

        assertThat(segundo).isEqualTo(primero).isEqualTo(new byte[] {1});
        verify(conversor, times(1)).render(any());
        assertThat(guardados()).isEqualTo(1);
        // La huella sale de la plantilla de calibración: lo que dice el informe de calibración está en ella.
        String huella = adaptador.huella(calibracion(UnaCalibracion.termohigrometro()));
        assertThat(huella).isNotEqualTo(adaptador.huella(calibracion(UnaCalibracion.balanza())));
        assertThat(Files.exists(directorio.resolve(
                calibracion(UnaCalibracion.termohigrometro()).idReporte() + "." + huella + ".pdf"))).isTrue();
    }

    @Test
    @DisplayName("un borrador de calibración se convierte siempre, y no se guarda")
    void calibracionBorrador() throws IOException {
        CalibrationSheet borrador = calibracion(UnaCalibracion.termohigrometro().borrador());

        adaptador.render(borrador);
        adaptador.render(borrador);

        verify(conversor, times(2)).render(any());
        assertThat(guardados()).isZero();
    }

    /**
     * R9 (2026-12-20): la marca de cada página lleva la versión que corre, así que otra versión es otro HTML y otra
     * huella. Cada informe guardado se vuelve a convertir la primera vez que se pide tras instalar una versión nueva,
     * sin tocar {@code StoredReportPdfAdapter.VERSION}, y nadie recibe uno con la versión de antes.
     */
    @Test
    @DisplayName("R9 · otra versión de MalphasOS cambia la huella del informe técnico; la misma versión, no")
    void otraVersionOtraHuella() {
        ReportSheet hoja = cerrado(new UnInforme().conLecturas());

        assertThat(adaptadorEn("9.8.7").huella(hoja))
                .isEqualTo(adaptador.huella(cerrado(new UnInforme().conLecturas())))
                .isNotEqualTo(adaptadorEn("9.8.8").huella(hoja));
        verify(conversor, never()).render(any());
    }

    @Test
    @DisplayName("R9 · también la del informe de calibración")
    void otraVersionOtraHuellaDeCalibracion() {
        CalibrationSheet hoja = calibracion(UnaCalibracion.termohigrometro());

        assertThat(adaptadorEn("9.8.7").huella(hoja)).isEqualTo(adaptador.huella(hoja))
                .isNotEqualTo(adaptadorEn("9.8.8").huella(hoja));
    }

    @Test
    @DisplayName("R9 · tras instalar otra versión, el PDF guardado con la anterior se convierte otra vez al pedirlo, y se queda uno")
    void otraVersionSeRegenera() throws IOException {
        byte[] conLaAnterior = adaptador.render(cerrado(new UnInforme().conLecturas()));
        StoredReportPdfAdapter nuevo = adaptadorEn("9.8.8");

        byte[] conLaNueva = nuevo.render(cerrado(new UnInforme().conLecturas()));
        byte[] otraVez = nuevo.render(cerrado(new UnInforme().conLecturas()));

        assertThat(conLaAnterior).isEqualTo(new byte[] {1});
        assertThat(conLaNueva).isEqualTo(otraVez).isEqualTo(new byte[] {2});
        verify(conversor, times(2)).render(any());
        assertThat(guardados()).isEqualTo(1);
    }

    /**
     * La huella de un informe técnico fijo, escrita a mano (2026-12-11). Un cambio del documento que el informe no
     * imprime —la versión 4 congela los resultados de una calibración y el rango del modelo— no puede cambiar el HTML
     * de un informe que no calibra: si lo cambiara, todos los PDF guardados se volverían a convertir sin que nada de
     * lo que dicen hubiera cambiado. Si esta prueba falla porque la plantilla del informe cambió a propósito, se
     * escribe la huella nueva: es el aviso de que cada PDF guardado se convertirá otra vez al pedirse.
     */
    @Test
    @DisplayName("la huella de un informe técnico fijo no cambia si no cambia lo que imprime")
    void laHuellaFija() {
        assertThat(adaptador.huella(cerrado(new UnInforme().conLecturas()))).isEqualTo(HUELLA_DEL_INFORME_FIJO);
    }

    /**
     * La aclaración del informe de calibración (V73) viaja en el documento de todo informe, y el técnico no la imprime:
     * con ella o sin ella, el HTML —y la huella— de un informe técnico es el mismo, y ningún PDF guardado se vuelve a
     * convertir porque la empresa la escriba.
     */
    @Test
    @DisplayName("la aclaración del informe de calibración no cambia la huella de un informe técnico (V73)")
    void laAclaracionDeCalibracionNoEntra() {
        UnInforme conAclaracion = new UnInforme().conLecturas();
        ReportDocument.Empresa e = conAclaracion.empresa;
        conAclaracion.empresa = new ReportDocument.Empresa(e.nombre(), e.nit(), e.direccion(), e.ciudad(), e.movil(),
                e.garantia(), e.aclaracion(), e.codigoInforme(), e.huellaDelLogo(),
                "Calibración por comparación directa contra patrones trazables.");

        assertThat(adaptador.huella(cerrado(conAclaracion))).isEqualTo(HUELLA_DEL_INFORME_FIJO);
    }

    /**
     * Medida sobre el informe de {@link UnInforme} con sus lecturas, cerrado operativo, antes de la versión 4. Escrita
     * otra vez el 2026-12-20, cuando el pie ganó la marca «Powered by MalphasOS 9.8.7» (la versión de las pruebas): era
     * {@code f2f48665…a930621b}. Y otra ese mismo día, cuando la cabeza ganó las dos {@code <meta>} de las propiedades
     * del PDF: era {@code fb1b1287…2b2f026c}. Y otra en la segunda vuelta de ese día, cuando la marca pasó a 20 px y
     * la caja del centro del pie a cuerpo cero: era {@code b926af32…0044a3cdea}; y cuando el comentario de las
     * {@code <meta>} dejó de decir que las propiedades van a Gotenberg: era {@code 9cba0ca6…14aca2f6f}.
     */
    private static final String HUELLA_DEL_INFORME_FIJO =
            "c5d3027af652ba9772dd67e3b27d8f87735f53b95be06673077c11c6fa16770e";
}

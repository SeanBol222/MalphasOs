package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.malphasos.malphasos.equipment.certificate.PdfDePrueba;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * La segunda línea contra una bomba de descompresión (V77, QA): mide los flujos de objetos de la tabla de referencias
 * de PDFBox antes de que lea ninguno. Y lo que hace PDFBox 3.0.3 por su cuenta, medido, que es por lo que esta línea
 * existe y por lo que va antes de {@code Loader.loadPDF}. PDF inventados.
 */
class CrossReferenceReaderTest {

    private static final long MB = 1024L * 1024;

    /** Los bytes que este hilo ha pedido a la memoria desde que arrancó. */
    private static long asignado() {
        return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean()).getCurrentThreadAllocatedBytes();
    }

    @Nested
    class LoQueHacePdfBox {

        @Test
        @DisplayName("Loader.loadPDF solo ya infla el flujo de objetos de las páginas: por eso se mide antes de abrir")
        void abrirInfla() throws Exception {
            byte[] pdf = PdfDePrueba.conFlujoDeObjetos(256 * MB, "sinTipo");
            long antes = asignado();
            try (PDDocument ignorado = Loader.loadPDF(pdf)) {
                assertThat(asignado() - antes).isGreaterThan(200 * MB);
            }
        }

        @Test
        @DisplayName("con la tabla rota, su reparación infla lo que encuentra por las letras /ObjStm, sin mirar /Type")
        void repararInfla() {
            byte[] pdf = PdfDePrueba.conFlujoDeObjetos(256 * MB, "sinReferenciasNiTipo");
            long antes = asignado();
            // Lo infla entero y después no encuentra páginas: el daño ya está hecho cuando falla.
            assertThatThrownBy(() -> Loader.loadPDF(pdf).close()).isInstanceOf(IOException.class);
            assertThat(asignado() - antes).isGreaterThan(200 * MB);
        }
    }

    @Nested
    class LasBombas {

        @ParameterizedTest(name = "escrita «{0}», se rechaza leyendo solo la tabla, sin inflar nada")
        @ValueSource(strings = {"normal", "sinTipo", "tipoRef", "endobjPegado", "comentarioAntesDeObj"})
        @DisplayName("una bomba de 1 GB se rechaza por la tabla de PDFBox, como se escriba el flujo")
        void porLaTabla(String forma) throws Exception {
            byte[] pdf = PdfDePrueba.conFlujoDeObjetos(1024 * MB, forma);
            // Lo que PDFBox carga la primera vez —sus clases y tablas— no es del archivo.
            CrossReferenceReader.medir(PdfDePrueba.conFlujoDeObjetos(1024, forma),
                    ObjectStreamInflationBound.MAXIMO_INFLADO);
            long antes = asignado();
            long inicio = System.nanoTime();
            assertThatThrownBy(() -> CrossReferenceReader.medir(pdf, ObjectStreamInflationBound.MAXIMO_INFLADO))
                    .isInstanceOf(ObjectStreamInflationBound.NoSeAbre.class);
            assertThat(asignado() - antes).isLessThan(32 * MB);
            assertThat((System.nanoTime() - inicio) / 1_000_000L).isLessThan(5_000);
        }
    }

    @Nested
    class LosHonrados {

        @Test
        @DisplayName("los PDF que guarda PDFBox, con flujos de objetos, entran")
        void deLibreria() throws Exception {
            CrossReferenceReader.medir(PdfDePrueba.conPaginas(30, "honrado"),
                    ObjectStreamInflationBound.MAXIMO_INFLADO);
        }

        @Test
        @DisplayName("uno con restricciones del dueño entra: sus flujos de objetos se miden descifrados")
        void cifrado() throws Exception {
            CrossReferenceReader.medir(PdfDePrueba.cifradoSinContrasenaDeApertura(),
                    ObjectStreamInflationBound.MAXIMO_INFLADO);
        }

        @ParameterizedTest(name = "escrito «{0}», entra")
        @ValueSource(strings = {"normal", "sinTipo", "tipoRef", "endobjPegado", "comentarioAntesDeObj",
                "sinReferencias"})
        @DisplayName("un flujo de objetos honrado entra, también sin /Type y con la tabla rota")
        void escritosDeOtraManera(String forma) throws Exception {
            CrossReferenceReader.medir(PdfDePrueba.conFlujoDeObjetos(1024, forma),
                    ObjectStreamInflationBound.MAXIMO_INFLADO);
        }

        @Test
        @DisplayName("un flujo de objetos de 63 MB entra; el tope es el mismo que antes de abrir")
        void bajoElTope() throws Exception {
            CrossReferenceReader.medir(PdfDePrueba.conFlujoDeObjetos(63 * MB, "sinTipo"),
                    ObjectStreamInflationBound.MAXIMO_INFLADO);
        }
    }
}

package com.malphasos.malphasos.report.infrastructure.output.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Los PDF de los informes cerrados en disco (2026-12-05). */
class ReportPdfFileStoreTest {

    private static final UUID INFORME = UUID.fromString("1dc6f5c8-0000-4000-8000-000000000001");
    private static final UUID OTRO = UUID.fromString("2dc6f5c8-0000-4000-8000-000000000002");

    @TempDir
    Path directorio;

    private static long archivos(Path directorio) throws IOException {
        try (Stream<Path> todos = Files.list(directorio)) {
            return todos.count();
        }
    }

    @Test
    @DisplayName("lo guardado se lee con su huella, y con otra no")
    void guardarYLeer() {
        ReportPdfFileStore guardados = new ReportPdfFileStore(directorio.resolve("informes").toString());

        guardados.store(INFORME, "aaa", new byte[] {1, 2, 3});

        assertThat(guardados.find(INFORME, "aaa")).hasValue(new byte[] {1, 2, 3});
        assertThat(guardados.find(INFORME, "bbb")).isEmpty();
        assertThat(guardados.find(OTRO, "aaa")).isEmpty();
    }

    @Test
    @DisplayName("guardar otra huella del mismo informe borra la vieja, y no toca los de otros informes")
    void reemplazar() throws IOException {
        ReportPdfFileStore guardados = new ReportPdfFileStore(directorio.toString());
        guardados.store(INFORME, "aaa", new byte[] {1});
        guardados.store(OTRO, "aaa", new byte[] {9});

        guardados.store(INFORME, "bbb", new byte[] {2});

        assertThat(guardados.find(INFORME, "aaa")).isEmpty();
        assertThat(guardados.find(INFORME, "bbb")).hasValue(new byte[] {2});
        assertThat(guardados.find(OTRO, "aaa")).hasValue(new byte[] {9});
        // Ni un temporal olvidado.
        assertThat(archivos(directorio)).isEqualTo(2);
    }

    @Test
    @DisplayName("si no se puede escribir, no falla: el PDF se queda sin guardar")
    void sinPoderEscribir() throws IOException {
        Path unArchivo = Files.writeString(directorio.resolve("no-es-un-directorio"), "x");
        ReportPdfFileStore guardados = new ReportPdfFileStore(unArchivo.toString());

        guardados.store(INFORME, "aaa", new byte[] {1});

        assertThat(guardados.find(INFORME, "aaa")).isEmpty();
    }
}

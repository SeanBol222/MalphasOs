package com.malphasos.malphasos.report.infrastructure.output.pdf;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Los PDF de los informes cerrados, guardados en disco (2026-12-05): uno por informe, {@code <id>.<huella>.pdf},
 * en {@code app.pdf.store-dir}. Ver {@link StoredReportPdfAdapter}.
 *
 * <p>En disco y no en la base, decidido por el usuario: son regenerables —si se pierden, se vuelven a
 * convertir—, y en la base engordarían cada respaldo diario hasta en unos 2 GB. Por eso nada de aquí es un
 * error para quien pide el PDF: lo que no se lee es que no está, y lo que no se escribe se queda sin
 * guardar, con un aviso en el log.
 */
@Slf4j
@Component
public class ReportPdfFileStore {

    private final Path directorio;

    public ReportPdfFileStore(@Value("${app.pdf.store-dir:${java.io.tmpdir}/malphasos-informes}") String directorio) {
        this.directorio = Path.of(directorio);
    }

    /** El PDF guardado del informe con esa huella, o nada si no hay o es de otra. */
    public Optional<byte[]> find(UUID idReporte, String huella) {
        try {
            return Optional.of(Files.readAllBytes(archivo(idReporte, huella)));
        } catch (NoSuchFileException noEsta) {
            return Optional.empty();
        } catch (IOException ilegible) {
            log.warn("No se pudo leer el PDF guardado del informe {}: se convierte otra vez", idReporte, ilegible);
            return Optional.empty();
        }
    }

    /**
     * Guarda el PDF y borra los de otras huellas del mismo informe. Se escribe aparte y se mueve de una vez,
     * para que quien lo lea a la vez no encuentre medio PDF.
     */
    public void store(UUID idReporte, String huella, byte[] pdf) {
        try {
            Files.createDirectories(directorio);
            Path temporal = Files.createTempFile(directorio, idReporte + ".", ".tmp");
            try {
                Files.write(temporal, pdf);
                Files.move(temporal, archivo(idReporte, huella), StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporal);
            }
            borrarOtras(idReporte, huella);
        } catch (IOException noSeEscribe) {
            log.warn("No se pudo guardar el PDF del informe {} en {}", idReporte, directorio, noSeEscribe);
        }
    }

    private void borrarOtras(UUID idReporte, String huella) throws IOException {
        try (DirectoryStream<Path> suyos = Files.newDirectoryStream(directorio, idReporte + ".*.pdf")) {
            for (Path viejo : suyos) {
                if (!viejo.equals(archivo(idReporte, huella))) {
                    Files.deleteIfExists(viejo);
                }
            }
        }
    }

    private Path archivo(UUID idReporte, String huella) {
        return directorio.resolve(idReporte + "." + huella + ".pdf");
    }
}

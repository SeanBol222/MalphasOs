package com.malphasos.malphasos.equipment.application.ports.input;

import com.malphasos.malphasos.equipment.application.model.referenceStandard.CertificatePdf;
import com.malphasos.malphasos.equipment.application.model.referenceStandard.StandardCertificates;
import com.malphasos.malphasos.equipment.application.model.referenceStandard.UploadedCertificate;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.ConfirmCertificateCommand;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.UploadCertificateCommand;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Los certificados en PDF de los equipos patrón (V77, 2026-12-19). */
public interface StandardCertificateServicePort {

    /**
     * El PDF vigente y los anteriores de cada uno de esos patrones, sin una consulta por patrón: una por lote. Un
     * patrón sin nada no viene en el mapa.
     */
    Map<UUID, StandardCertificates> certificatesOf(Collection<ReferenceStandard> patrones);

    /** Si este servidor lee certificados con IA: tiene clave (R1). */
    boolean readingAvailable();

    /**
     * Valida y guarda el PDF y, si se pide, lo lee (R1, R2, R4): el mismo PDF dos veces se guarda una vez y da dos
     * lecturas. Que la IA falle no es un error: la lectura queda FALLIDA con su motivo.
     */
    UploadedCertificate upload(UploadCertificateCommand command);

    /** Confirma lo revisado: completa el certificado vigente o lo renueva (D12, R7 a R10). */
    ReferenceStandard confirm(ConfirmCertificateCommand command);

    /**
     * El PDF con esa huella, si es de ese patrón (R11): su vigente, el de un certificado anterior suyo o el de una
     * lectura suya.
     */
    CertificatePdf pdfOf(UUID idPatron, String huella);
}

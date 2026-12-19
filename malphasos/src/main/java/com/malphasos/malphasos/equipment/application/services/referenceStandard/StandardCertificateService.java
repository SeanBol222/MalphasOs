package com.malphasos.malphasos.equipment.application.services.referenceStandard;

import com.malphasos.malphasos.equipment.application.model.referenceStandard.StandardCertificates;
import com.malphasos.malphasos.equipment.application.ports.input.StandardCertificateServicePort;
import com.malphasos.malphasos.equipment.application.ports.output.CertificateFilePort;
import com.malphasos.malphasos.equipment.application.ports.output.PreviousCertificatePort;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import com.malphasos.malphasos.equipment.domain.referenceStandard.PreviousCertificate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.person.application.ports.input.PersonCommunicationPort;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los certificados en PDF de los equipos patrón (V77, 2026-12-19): el del vigente, guardado con el patrón, y los
 * anteriores, que salen al renovar. El certificado vigente sigue en el patrón, donde lo leen reportes y órdenes.
 */
@Service
@RequiredArgsConstructor
public class StandardCertificateService implements StandardCertificateServicePort {

    private final CertificateFilePort certificateFilePort;
    private final PreviousCertificatePort previousCertificatePort;
    private final PersonCommunicationPort personCommunicationPort;

    /**
     * Tres consultas por lote, sean cuantos sean los patrones: los anteriores, los archivos y los nombres de quienes
     * subieron los vigentes (decidido en el diseño: el listado no hace una consulta por patrón).
     */
    @Override
    @Transactional(readOnly = true)
    public Map<UUID, StandardCertificates> certificatesOf(Collection<ReferenceStandard> patrones) {
        if (patrones.isEmpty()) {
            return Map.of();
        }

        Map<UUID, List<PreviousCertificate>> anteriores = previousCertificatePort.findByStandards(
                patrones.stream().map(ReferenceStandard::getId).toList());

        Set<String> huellas = new HashSet<>();
        patrones.stream().map(ReferenceStandard::getHuellaCertificado).filter(Objects::nonNull).forEach(huellas::add);
        anteriores.values().stream().flatMap(List::stream).map(PreviousCertificate::huellaCertificado)
                .filter(Objects::nonNull).forEach(huellas::add);

        Map<String, CertificateFile> archivos = huellas.isEmpty() ? Map.of() : certificateFilePort.findByHuellas(huellas);

        Set<UUID> operadores = new HashSet<>();
        patrones.stream().map(ReferenceStandard::getHuellaCertificado).filter(Objects::nonNull).map(archivos::get)
                .filter(Objects::nonNull).map(CertificateFile::idOperador).filter(Objects::nonNull)
                .forEach(operadores::add);
        Map<UUID, String> nombres = operadores.isEmpty() ? Map.of() : personCommunicationPort.namesOf(operadores);

        Map<UUID, StandardCertificates> porPatron = new HashMap<>();
        for (ReferenceStandard patron : patrones) {
            CertificateFile vigente = patron.getHuellaCertificado() == null
                    ? null : archivos.get(patron.getHuellaCertificado());
            List<StandardCertificates.Previous> suyos = anteriores.getOrDefault(patron.getId(), List.of()).stream()
                    .map(anterior -> new StandardCertificates.Previous(anterior,
                            anterior.huellaCertificado() == null ? null : archivos.get(anterior.huellaCertificado())))
                    .toList();

            if (vigente == null && suyos.isEmpty()) {
                continue;
            }

            porPatron.put(patron.getId(), new StandardCertificates(vigente,
                    vigente == null || vigente.idOperador() == null ? null : nombres.get(vigente.idOperador()), suyos));
        }

        return porPatron;
    }
}

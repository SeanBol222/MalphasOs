package com.malphasos.malphasos.equipment.application.ports.output;

import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * El almacén de los PDF de los certificados de los patrones (V77), por su huella: lo mismo subido dos veces se guarda
 * una vez. No declara borrar: un PDF lo puede citar un certificado anterior.
 */
public interface CertificateFilePort {

    /** Lo guarda si esa huella no estaba; si estaba, no cambia nada, tampoco quién la subió primero. */
    void saveIfAbsent(CertificateFile archivo, byte[] contenido);

    Optional<CertificateFile> findByHuella(String huella);

    /** Los de esas huellas, en una consulta; las que no existan no vienen en el mapa. */
    Map<String, CertificateFile> findByHuellas(Collection<String> huellas);

    /** Los bytes del PDF. */
    Optional<byte[]> contentOf(String huella);
}

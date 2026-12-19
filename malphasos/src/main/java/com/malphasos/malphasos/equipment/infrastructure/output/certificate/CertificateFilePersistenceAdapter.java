package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import com.malphasos.malphasos.equipment.application.ports.output.CertificateFilePort;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateFile;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los PDF de los certificados (V77) sobre {@code archivo_certificado}, con SQL: una fila por huella, que no se
 * reescribe. {@code ON CONFLICT DO NOTHING} hace que dos subidas del mismo PDF a la vez no choquen: la segunda no
 * escribe nada, y sus bytes son los mismos.
 *
 * <p>Las consultas de lo que se dice del archivo no traen los bytes: el listado de patrones no los necesita.
 */
@Component
@RequiredArgsConstructor
public class CertificateFilePersistenceAdapter implements CertificateFilePort {

    private static final String COLUMNAS =
            "k_huella, n_nombre_archivo, i_paginas, i_tamano_bytes, f_subido, k_id_operador";

    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional
    public void saveIfAbsent(CertificateFile archivo, byte[] contenido) {
        jdbcTemplate.update(
                """
                INSERT INTO archivo_certificado (k_huella, b_contenido, n_nombre_archivo, i_paginas, i_tamano_bytes,
                                                 f_subido, k_id_operador)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (k_huella) DO NOTHING
                """,
                archivo.huella(), contenido, archivo.nombre(), archivo.paginas(), archivo.tamanoBytes(),
                Timestamp.from(archivo.subido()), archivo.idOperador());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CertificateFile> findByHuella(String huella) {
        return jdbcTemplate.query("SELECT " + COLUMNAS + " FROM archivo_certificado WHERE k_huella = ?",
                CertificateFilePersistenceAdapter::archivo, huella).stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, CertificateFile> findByHuellas(Collection<String> huellas) {
        Map<String, CertificateFile> porHuella = new HashMap<>();
        if (huellas.isEmpty()) {
            return porHuella;
        }

        List<CertificateFile> archivos = jdbcTemplate.query(
                "SELECT " + COLUMNAS + " FROM archivo_certificado WHERE k_huella = ANY (?)",
                ps -> ps.setArray(1, ps.getConnection().createArrayOf("varchar", huellas.toArray())),
                (fila, n) -> archivo(fila, n));
        archivos.forEach(archivo -> porHuella.put(archivo.huella(), archivo));

        return porHuella;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<byte[]> contentOf(String huella) {
        return jdbcTemplate.query("SELECT b_contenido FROM archivo_certificado WHERE k_huella = ?",
                (fila, n) -> fila.getBytes("b_contenido"), huella).stream().findFirst();
    }

    private static CertificateFile archivo(ResultSet fila, int n) throws SQLException {
        return new CertificateFile(fila.getString("k_huella"), fila.getString("n_nombre_archivo"),
                fila.getInt("i_paginas"), fila.getInt("i_tamano_bytes"), fila.getTimestamp("f_subido").toInstant(),
                fila.getObject("k_id_operador", UUID.class));
    }
}

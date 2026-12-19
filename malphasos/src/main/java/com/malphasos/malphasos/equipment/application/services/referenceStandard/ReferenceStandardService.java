package com.malphasos.malphasos.equipment.application.services.referenceStandard;

import com.malphasos.malphasos.equipment.application.ports.input.ReferenceStandardServicePort;
import com.malphasos.malphasos.equipment.application.ports.output.MetrologyCatalogPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.PreviousCertificatePort;
import com.malphasos.malphasos.equipment.application.ports.output.ReferenceStandardPersistencePort;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.DeactivateReferenceStandardCommand;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.DeclareStandardUncertaintiesCommand;
import com.malphasos.malphasos.equipment.application.services.referenceStandard.commands.SaveReferenceStandardCommand;
import com.malphasos.malphasos.equipment.domain.exception.MeasurementUnitNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardNotFoundException;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.equipment.domain.referenceStandard.StandardUncertainty;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardInternalCodeTakenException;
import com.malphasos.malphasos.equipment.domain.exception.ReferenceStandardSerialTakenException;
import com.malphasos.malphasos.equipment.domain.referenceStandard.PreviousCertificate;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReplacedCertificate;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El catálogo de equipos patrón. Dos reglas viven aquí y no en el agregado, porque exigen mirar a los
 * demás: que ni la serie ni el código interno se repitan entre los vigentes —el código, desde V35—. La
 * base las impide también, con un índice único parcial cada una; aquí se comprueban antes para responder
 * «esa serie ya la tiene tal patrón» y no un conflicto de integridad genérico.
 *
 * <p>Retirar un patrón no mira si algún reporte lo usó: los reportes copian lo que tenía, y retirarlo
 * solo impide elegirlo en adelante.
 */
@Service
@RequiredArgsConstructor
public class ReferenceStandardService implements ReferenceStandardServicePort {

    private final ReferenceStandardPersistencePort referenceStandardPersistencePort;
    private final MetrologyCatalogPersistencePort metrologyCatalogPersistencePort;
    private final EventDispatcherPort eventDispatcherPort;
    private final PreviousCertificatePort previousCertificatePort;
    private final Clock reloj;

    @Override
    @Transactional(readOnly = true)
    public List<ReferenceStandard> findAll() {
        return referenceStandardPersistencePort.findAll();
    }

    @Override
    @Transactional(readOnly = true)
    public ReferenceStandard findById(UUID id) {
        return referenceStandardPersistencePort.findById(id)
                .orElseThrow(() -> new ReferenceStandardNotFoundException(id));
    }

    @Override
    @Transactional
    public ReferenceStandard create(SaveReferenceStandardCommand command) {
        ReferenceStandard patron = ReferenceStandard.create(command.nombre(), command.marca(), command.serie(),
                command.certificado(), command.vencimientoCertificado(), command.ficha());
        exigirSerieLibre(patron);
        exigirCodigoInternoLibre(patron);

        return persistAndPublish(patron);
    }

    /**
     * Si cambia el número del certificado, el que sale pasa a los anteriores con su PDF y el patrón queda sin PDF
     * (V77, 2026-12-19): el nuevo se escribió a mano. Se guarda después del patrón, en la misma transacción.
     */
    @Override
    @Transactional
    public ReferenceStandard update(SaveReferenceStandardCommand command) {
        ReferenceStandard patron = findById(command.id());
        Optional<ReplacedCertificate> saliente = patron.update(command.nombre(), command.marca(), command.serie(),
                command.certificado(), command.vencimientoCertificado(), command.ficha());
        exigirSerieLibre(patron);
        exigirCodigoInternoLibre(patron);

        ReferenceStandard guardado = persistAndPublish(patron);
        saliente.ifPresent(certificado -> previousCertificatePort.save(
                PreviousCertificate.of(patron.getId(), certificado, Instant.now(reloj))));

        return guardado;
    }

    @Override
    @Transactional
    public void deactivate(DeactivateReferenceStandardCommand command) {
        ReferenceStandard patron = findById(command.id());
        patron.deactivate();
        persistAndPublish(patron);
    }

    /**
     * Las incertidumbres del certificado (V70). Cada unidad existe —si no, 404 con su identificador— y, si el
     * patrón no la declaraba ya, está vigente: una unidad retirada que ya estaba puede seguir, porque exigir
     * quitarla antes de guardar cualquier otro cambio haría que la pantalla no pudiera guardar nada.
     */
    @Override
    @Transactional
    public ReferenceStandard declareUncertainties(DeclareStandardUncertaintiesCommand command) {
        ReferenceStandard patron = findById(command.id());

        if (!patron.isEstadoActivo()) {
            throw new IllegalArgumentException(
                    "El equipo patrón «" + patron.getNombre() + "» está retirado: no se le declaran incertidumbres");
        }

        exigirUnidades(command.incertidumbres(), patron);
        patron.declareUncertainties(command.incertidumbres());

        if (!patron.hasPendingEvents()) {
            return patron;
        }

        return persistAndPublish(patron);
    }

    private void exigirUnidades(List<StandardUncertainty> pedidas, ReferenceStandard patron) {
        if (pedidas == null) {
            return;
        }
        // Antes de consultar nada: una lista más larga que el tope la rechaza el agregado.
        if (pedidas.size() > ReferenceStandard.MAXIMO_DE_INCERTIDUMBRES) {
            throw new IllegalArgumentException("Un certificado declara como mucho "
                    + ReferenceStandard.MAXIMO_DE_INCERTIDUMBRES + " incertidumbres");
        }

        for (StandardUncertainty pedida : pedidas) {
            if (pedida == null || pedida.idUnidad() == null) {
                continue;
            }

            MeasurementUnit unidad = metrologyCatalogPersistencePort.findUnitById(pedida.idUnidad())
                    .orElseThrow(() -> new MeasurementUnitNotFoundException(pedida.idUnidad()));

            boolean yaLaDeclaraba = patron.getIncertidumbres().stream()
                    .anyMatch(actual -> actual.idUnidad().equals(pedida.idUnidad()));

            if (!unidad.estadoActivo() && !yaLaDeclaraba) {
                throw new IllegalArgumentException(
                        "La unidad «" + unidad.simbolo() + "» está retirada: no se declara una incertidumbre en ella");
            }
        }
    }

    /** Otro vigente con la misma serie, que no sea este mismo. */
    private void exigirSerieLibre(ReferenceStandard patron) {
        if (!patron.isEstadoActivo()) {
            return;
        }

        referenceStandardPersistencePort.findActiveBySerie(patron.getSerie())
                .filter(otro -> !otro.getId().equals(patron.getId()))
                .ifPresent(otro -> {
                    throw new ReferenceStandardSerialTakenException(patron.getSerie(), otro.getNombre());
                });
    }

    /** Otro vigente con el mismo código interno, que no sea este mismo. Sin código no hay nada que comparar. */
    private void exigirCodigoInternoLibre(ReferenceStandard patron) {
        String codigo = patron.getFicha().codigoInterno();

        if (!patron.isEstadoActivo() || codigo == null) {
            return;
        }

        referenceStandardPersistencePort.findActiveByCodigoInterno(codigo)
                .filter(otro -> !otro.getId().equals(patron.getId()))
                .ifPresent(otro -> {
                    throw new ReferenceStandardInternalCodeTakenException(codigo, otro.getNombre());
                });
    }

    private ReferenceStandard persistAndPublish(ReferenceStandard patron) {
        ReferenceStandard guardado = referenceStandardPersistencePort.save(patron);
        eventDispatcherPort.dispatchAll(patron.pullEvents());

        return guardado;
    }
}

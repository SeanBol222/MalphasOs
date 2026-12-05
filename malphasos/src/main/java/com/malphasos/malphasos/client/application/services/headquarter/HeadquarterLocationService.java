package com.malphasos.malphasos.client.application.services.headquarter;

import com.malphasos.malphasos.client.application.model.HeadquarterLocation;
import com.malphasos.malphasos.client.application.ports.input.HeadquarterLocationPort;
import com.malphasos.malphasos.client.application.ports.output.HeadquarterPersistencePort;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dice dónde está un lote de sedes. Va aparte de {@link HeadquarterService} por lo mismo que
 * {@code ServiceAreaLocationService}: no es un caso de uso de la sede, es una pregunta que hace otro
 * módulo.
 */
@Service
@RequiredArgsConstructor
public class HeadquarterLocationService implements HeadquarterLocationPort {

    private final HeadquarterPersistencePort headquarterPersistencePort;

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, HeadquarterLocation> locate(Collection<UUID> idsSedes) {
        // Sin sedes no se pregunta: un «IN ()» vacío es lo que el resto del módulo ya evita.
        if (idsSedes == null || idsSedes.isEmpty()) {
            return Map.of();
        }

        return headquarterPersistencePort.locate(idsSedes).stream()
                .collect(Collectors.toUnmodifiableMap(HeadquarterLocation::idSede, Function.identity()));
    }
}

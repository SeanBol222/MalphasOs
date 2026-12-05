package com.malphasos.malphasos.client.application.ports.input;

import com.malphasos.malphasos.client.application.model.HeadquarterLocation;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Dónde está un lote de sedes: su nombre y el de su cliente.
 *
 * <p>Existe para el listado de órdenes de trabajo (2026-12-04), que pinta cliente y sede en cada fila.
 * La pantalla pedía cada sede por separado —unas 165 peticiones para 2811 órdenes—; con esto el
 * servidor manda los nombres dentro de cada orden, en una consulta para el listado entero. Es el mismo
 * patrón que {@link ServiceAreaLocationPort}.
 */
public interface HeadquarterLocationPort {

    /**
     * La ubicación de cada sede pedida, por su identificador. Una sede que no existe no aparece en el
     * mapa; las retiradas sí, porque una orden vieja sigue diciendo dónde se hizo.
     */
    Map<UUID, HeadquarterLocation> locate(Collection<UUID> idsSedes);
}

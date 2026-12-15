package com.malphasos.malphasos.equipment.application.services.calibrationTemplate;

import com.malphasos.malphasos.equipment.application.model.calibration.CalibrationTemplateDetail;
import com.malphasos.malphasos.equipment.application.model.calibration.CalibrationTemplateDetail.TypeRef;
import com.malphasos.malphasos.equipment.application.model.calibration.CalibrationTemplateSummary;
import com.malphasos.malphasos.equipment.application.model.calibration.CalibrationTemplateSummary.ParameterRef;
import com.malphasos.malphasos.equipment.application.model.calibration.CalibrationTemplateSummary.TypeName;
import com.malphasos.malphasos.equipment.application.model.calibration.EquipmentTypeForCalibration;
import com.malphasos.malphasos.equipment.application.model.calibration.EquipmentTypeForCalibration.CalibrationRef;
import com.malphasos.malphasos.equipment.application.ports.input.CalibrationTemplateServicePort;
import com.malphasos.malphasos.equipment.application.ports.output.CalibrationDraftsPort;
import com.malphasos.malphasos.equipment.application.ports.output.CalibrationParameterStandardsPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.CalibrationTemplatePersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.EquipmentTypePersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.MetrologyCatalogPersistencePort;
import com.malphasos.malphasos.equipment.application.ports.output.ReferenceStandardPersistencePort;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.AssignCalibrationTemplateTypesCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.CopyCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.CreateCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.DeclareCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.application.services.calibrationTemplate.commands.RetireCalibrationTemplateCommand;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationFamily;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameter;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationParameterStandards;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.CalibrationTemplate.ParameterDraft;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationTemplateDeclaredEvent;
import com.malphasos.malphasos.equipment.domain.equipmentType.EquipmentType;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateNameTakenException;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationTemplateTypeInOpenReportsException;
import com.malphasos.malphasos.equipment.domain.exception.EquipmentTypeNotFoundException;
import com.malphasos.malphasos.equipment.domain.exception.MeasurementUnitNotFoundException;
import com.malphasos.malphasos.equipment.domain.magnitude.Magnitude;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.equipment.domain.referenceStandard.ReferenceStandard;
import com.malphasos.malphasos.shared.application.ports.output.EventDispatcherPort;
import com.malphasos.malphasos.shared.domain.events.DomainEvent;
import com.malphasos.malphasos.shared.domain.events.Payload;
import java.text.Collator;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Las calibraciones del catálogo (V75). Las reglas que exigen mirar fuera del agregado viven aquí:
 *
 * <ul>
 *   <li>el nombre no lo tiene otra vigente (409);
 *   <li>cada unidad existe (404), está vigente si es nueva en el parámetro (400) y es de una magnitud de la
 *       familia (400);
 *   <li>cada tipo existe (404) y está vigente si entra (400);
 *   <li>un tipo con borradores de calibración abiertos con datos no entra, ni sale, ni se mueve, ni se retira la
 *       calibración que lo calibra (409, E6);
 *   <li>un tipo que entra y estaba en otra calibración sale de ella en la misma transacción (E5).
 * </ul>
 *
 * <p><b>Toda escritura sobre una calibración que existe la lee bloqueada</b> ({@code SELECT … FOR UPDATE}) antes de
 * comprobar nada, y asociar tipos bloquea también las calibraciones de las que salen, todas en orden de
 * identificador. Dos escrituras a la vez sobre la misma calibración se ponen en fila y la segunda decide sobre lo
 * que dejó la primera: una retirada no se deshace ni un tipo se mueve sin pasar por E6.
 *
 * <p>Una unidad retirada que el parámetro ya tenía puede seguir: exigir cambiarla antes de guardar cualquier otro
 * cambio haría que la pantalla no pudiera guardar nada. Una calibración retirada se lee pero no se cambia: un
 * {@code PATCH}, una copia o asociarle tipos responden 400.
 */
@Service
@RequiredArgsConstructor
public class CalibrationTemplateService implements CalibrationTemplateServicePort {

    private static final Comparator<String> ALFABETICO = alfabetico();

    private final CalibrationTemplatePersistencePort calibrationTemplatePersistencePort;
    private final EquipmentTypePersistencePort equipmentTypePersistencePort;
    private final MetrologyCatalogPersistencePort metrologyCatalogPersistencePort;
    private final CalibrationParameterStandardsPersistencePort calibrationParameterStandardsPersistencePort;
    private final CalibrationDraftsPort calibrationDraftsPort;
    private final ReferenceStandardPersistencePort referenceStandardPersistencePort;
    private final EventDispatcherPort eventDispatcherPort;

    @Override
    @Transactional(readOnly = true)
    public CalibrationTemplate templateOf(UUID idTipoEquipo) {
        exigirTipo(idTipoEquipo);

        return calibrationTemplatePersistencePort.findByType(idTipoEquipo).orElseGet(CalibrationTemplate::undeclared);
    }

    @Override
    @Transactional(readOnly = true)
    public CalibrationTemplateDetail detailOfType(UUID idTipoEquipo) {
        return detalle(templateOf(idTipoEquipo));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CalibrationTemplateSummary> list() {
        List<CalibrationTemplate> vigentes = calibrationTemplatePersistencePort.findAllActive();
        Map<UUID, EquipmentType> tipos = tiposPorId(
                vigentes.stream().flatMap(plantilla -> plantilla.getTipos().stream()).collect(Collectors.toSet()));
        Map<UUID, String> simbolos = new HashMap<>();

        return vigentes.stream()
                .sorted(Comparator.comparing(CalibrationTemplate::getFamilia)
                        .thenComparing(CalibrationTemplate::getNombre, ALFABETICO))
                .map(plantilla -> new CalibrationTemplateSummary(
                        plantilla.getId(), plantilla.getNombre(), plantilla.getFamilia(),
                        plantilla.getParametros().stream()
                                .map(parametro -> new ParameterRef(parametro.nombre(), simbolos.computeIfAbsent(
                                        parametro.idUnidad(), this::simbolo)))
                                .toList(),
                        plantilla.getTipos().stream()
                                .map(tipos::get)
                                .filter(Objects::nonNull)
                                .sorted(Comparator.comparing(EquipmentType::getNombre, ALFABETICO))
                                .map(tipo -> new TypeName(tipo.getId(), tipo.getNombre()))
                                .toList(),
                        patronesDistintos(plantilla)))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public CalibrationTemplateDetail get(UUID idPlantilla) {
        return detalle(exigirPlantilla(idPlantilla));
    }

    @Override
    @Transactional
    public CalibrationTemplateDetail create(CreateCalibrationTemplateCommand command) {
        if (command.familia() == null) {
            throw new IllegalArgumentException("Una calibración necesita su familia");
        }

        exigirNombreLibre(command.nombre(), null);
        exigirUnidades(command.parametros(), command.familia(), null);
        CalibrationTemplate plantilla = CalibrationTemplate.create(
                command.nombre(), command.familia(), command.metodo(), command.parametros());

        return detalle(guardar(plantilla));
    }

    @Override
    @Transactional
    public CalibrationTemplateDetail declare(DeclareCalibrationTemplateCommand command) {
        CalibrationTemplate plantilla = exigirVigente(bloquear(command.idPlantilla()), "no se cambia");

        exigirNombreLibre(command.nombre(), plantilla.getId());
        exigirUnidades(command.parametros(), plantilla.getFamilia(), plantilla);
        plantilla.declare(command.nombre(), command.metodo(), command.parametros());

        if (!plantilla.hasPendingEvents()) {
            return detalle(plantilla);
        }

        List<DomainEvent<? extends Payload>> eventos = plantilla.pullEvents();
        CalibrationTemplate guardada = calibrationTemplatePersistencePort.save(plantilla);
        eventDispatcherPort.dispatchAll(eventos);
        quitarPatronesDeLaUnidadCambiada(eventos);

        return detalle(guardada);
    }

    @Override
    @Transactional
    public void retire(RetireCalibrationTemplateCommand command) {
        CalibrationTemplate plantilla = bloquear(command.idPlantilla());

        if (!plantilla.isEstadoActivo()) {
            return;
        }

        exigirSinBorradoresConDatos(plantilla.getTipos());
        plantilla.retire();
        guardarAsociacion(plantilla);
    }

    @Override
    @Transactional
    public CalibrationTemplateDetail copy(CopyCalibrationTemplateCommand command) {
        CalibrationTemplate original = exigirVigente(bloquear(command.idPlantilla()), "no se duplica");

        exigirNombreLibre(command.nombre(), null);
        CalibrationTemplate copia = original.copy(command.nombre());
        CalibrationTemplate guardada = guardar(copia);
        copiarPatrones(original, copia);

        return detalle(guardada);
    }

    @Override
    @Transactional
    public CalibrationTemplateDetail assignTypes(AssignCalibrationTemplateTypesCommand command) {
        List<UUID> pedidos = command.tipos();
        boolean seLee = pedidos != null && pedidos.size() <= CalibrationTemplate.MAXIMO_DE_TIPOS
                && pedidos.stream().noneMatch(Objects::isNull);

        // Primero los bloqueos, antes de comprobar nada: esta calibración y, si la lista se puede leer, las que hoy
        // tienen alguno de sus tipos.
        Map<UUID, CalibrationTemplate> bloqueadas =
                bloquearConLasDuenas(command.idPlantilla(), seLee ? pedidos : List.of());
        CalibrationTemplate plantilla = exigirVigente(bloqueadas.get(command.idPlantilla()), "no se le asocian tipos");

        if (pedidos == null) {
            throw new IllegalArgumentException("La lista de tipos puede estar vacía, pero no faltar");
        }
        // Antes de consultar nada más: el agregado rechaza una lista más larga que el tope, y no vale la pena hacer
        // una consulta por tipo para llegar a ese rechazo.
        if (pedidos.size() > CalibrationTemplate.MAXIMO_DE_TIPOS) {
            throw new IllegalArgumentException(
                    "Una calibración se asocia a como mucho " + CalibrationTemplate.MAXIMO_DE_TIPOS
                            + " tipos por petición");
        }
        if (!seLee) {
            throw new IllegalArgumentException("Cada tipo de la lista necesita su identificador");
        }

        Set<UUID> antes = plantilla.getTipos();
        Set<UUID> entran = command.tipos().stream().filter(tipo -> !antes.contains(tipo))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<UUID> salen = antes.stream().filter(tipo -> !command.tipos().contains(tipo))
                .collect(Collectors.toCollection(LinkedHashSet::new));

        Map<UUID, EquipmentType> tiposQueEntran = tiposPorId(entran);
        for (UUID tipo : entran) {
            EquipmentType encontrado = tiposQueEntran.get(tipo);
            if (encontrado == null) {
                throw new EquipmentTypeNotFoundException(tipo);
            }
            if (!encontrado.isEstadoActivo()) {
                throw new IllegalArgumentException("El tipo de equipo «" + encontrado.getNombre()
                        + "» está retirado: no se le asocia una calibración");
            }
        }

        Set<UUID> cambian = new LinkedHashSet<>(entran);
        cambian.addAll(salen);
        exigirSinBorradoresConDatos(cambian);

        plantilla.assignTypes(command.tipos());
        if (!plantilla.hasPendingEvents()) {
            return detalle(plantilla);
        }

        // E5: un tipo que entra y estaba en otra calibración sale de ella. Se guarda antes la otra, y la tabla de
        // asociación lleva el tipo como llave: nunca está en dos.
        for (CalibrationTemplate otra : bloqueadas.values()) {
            if (otra.getId().equals(plantilla.getId()) || otra.getTipos().stream().noneMatch(entran::contains)) {
                continue;
            }
            otra.assignTypes(otra.getTipos().stream().filter(tipo -> !entran.contains(tipo)).toList());
            guardarAsociacion(otra);
        }

        return detalle(guardarAsociacion(plantilla));
    }

    /**
     * Bloquea la calibración y las que hoy tienen alguno de los tipos pedidos, en orden de identificador, para que
     * dos asociaciones cruzadas no se esperen la una a la otra. Con los bloqueos tomados vuelve a leer de quién es
     * cada tipo: si entretanto otra petición se llevó uno a una calibración que no estaba bloqueada, bloquea también
     * esa y vuelve a mirar, hasta que no cambie nada.
     *
     * <p>Cada calibración se lee justo después de bloquearla, y lo leído ya no cambia: cambiarle el nombre, los
     * parámetros, si está vigente o los tipos —también llevárselos a otra— exige su bloqueo.
     */
    private Map<UUID, CalibrationTemplate> bloquearConLasDuenas(UUID idPlantilla, List<UUID> tipos) {
        Map<UUID, CalibrationTemplate> bloqueadas = new HashMap<>();
        Set<UUID> vistas = new HashSet<>();
        Set<UUID> porBloquear = new TreeSet<>(calibrationTemplatePersistencePort.ownersOf(tipos).values());
        porBloquear.add(idPlantilla);

        while (!porBloquear.isEmpty()) {
            for (UUID id : porBloquear) {
                vistas.add(id);
                calibrationTemplatePersistencePort.findByIdForUpdate(id).ifPresent(leida -> bloqueadas.put(id, leida));
            }
            if (!bloqueadas.containsKey(idPlantilla)) {
                throw new CalibrationTemplateNotFoundException(idPlantilla);
            }

            porBloquear = new TreeSet<>(calibrationTemplatePersistencePort.ownersOf(tipos).values());
            porBloquear.removeAll(vistas);
        }

        return bloqueadas;
    }

    @Override
    @Transactional(readOnly = true)
    public List<EquipmentTypeForCalibration> typesForAssignment() {
        List<EquipmentType> vigentes = equipmentTypePersistencePort.findAll().stream()
                .filter(EquipmentType::isEstadoActivo)
                .sorted(Comparator.comparing(EquipmentType::getNombre, ALFABETICO))
                .toList();

        Map<UUID, CalibrationRef> calibracionDe = new HashMap<>();
        for (CalibrationTemplate plantilla : calibrationTemplatePersistencePort.findAllActive()) {
            CalibrationRef ref = new CalibrationRef(plantilla.getId(), plantilla.getNombre());
            plantilla.getTipos().forEach(tipo -> calibracionDe.put(tipo, ref));
        }

        Map<UUID, Integer> borradores = vigentes.isEmpty()
                ? Map.of()
                : calibrationDraftsPort.openDraftsWithDataByType(vigentes.stream().map(EquipmentType::getId).toList());

        return vigentes.stream()
                .map(tipo -> new EquipmentTypeForCalibration(tipo.getId(), tipo.getNombre(),
                        calibracionDe.get(tipo.getId()), borradores.getOrDefault(tipo.getId(), 0)))
                .toList();
    }

    /** Guarda si está vigente y sus tipos, y publica sus eventos después. */
    private CalibrationTemplate guardarAsociacion(CalibrationTemplate plantilla) {
        List<DomainEvent<? extends Payload>> eventos = plantilla.pullEvents();
        CalibrationTemplate guardada = calibrationTemplatePersistencePort.saveAssociation(plantilla);
        eventDispatcherPort.dispatchAll(eventos);

        return guardada;
    }

    /** Guarda la calibración, y publica sus eventos después: se publican los del agregado recibido. */
    private CalibrationTemplate guardar(CalibrationTemplate plantilla) {
        List<DomainEvent<? extends Payload>> eventos = plantilla.pullEvents();
        CalibrationTemplate guardada = calibrationTemplatePersistencePort.save(plantilla);
        eventDispatcherPort.dispatchAll(eventos);

        return guardada;
    }

    /**
     * Un parámetro que cambia de unidad pierde los patrones admitidos (decidido por el usuario): se admitieron
     * para la unidad de antes. Es otro agregado, así que se vacía por el suyo y con sus eventos, en la misma
     * transacción que la plantilla.
     */
    private void quitarPatronesDeLaUnidadCambiada(List<DomainEvent<? extends Payload>> eventos) {
        for (DomainEvent<? extends Payload> evento : eventos) {
            if (!(evento instanceof CalibrationTemplateDeclaredEvent declarada)) {
                continue;
            }

            for (UUID idParametro : declarada.payload().parametrosConUnidadCambiada()) {
                CalibrationParameterStandards patrones = calibrationParameterStandardsPersistencePort
                        .findByParameter(idParametro);
                patrones.assign(List.of());

                if (patrones.hasPendingEvents()) {
                    calibrationParameterStandardsPersistencePort.save(patrones);
                    eventDispatcherPort.dispatchAll(patrones.pullEvents());
                }
            }
        }
    }

    /**
     * La copia trae los patrones admitidos de cada parámetro (regla 8), <b>solo los vigentes</b>: en el original un
     * patrón que se retiró después de admitirlo puede seguir, pero en la copia sería añadirlo, y un patrón retirado no
     * se añade. El original y la copia tienen los parámetros en el mismo orden, así que se emparejan por posición.
     */
    private void copiarPatrones(CalibrationTemplate original, CalibrationTemplate copia) {
        List<CalibrationParameter> deLaCopia = copia.getParametros();
        List<CalibrationParameterStandards> delOriginal = calibrationParameterStandardsPersistencePort
                .findByParameters(original.getParametros().stream().map(CalibrationParameter::id).toList());
        Map<UUID, Boolean> vigente = new HashMap<>();

        for (int i = 0; i < delOriginal.size() && i < deLaCopia.size(); i++) {
            List<UUID> vigentes = delOriginal.get(i).getPatrones().stream()
                    .filter(patron -> vigente.computeIfAbsent(patron, id -> referenceStandardPersistencePort
                            .findById(id).map(ReferenceStandard::isEstadoActivo).orElse(false)))
                    .sorted()
                    .toList();
            if (vigentes.isEmpty()) {
                continue;
            }

            CalibrationParameterStandards patrones = CalibrationParameterStandards.empty(deLaCopia.get(i).id());
            patrones.assign(vigentes);
            List<DomainEvent<? extends Payload>> eventos = patrones.pullEvents();
            calibrationParameterStandardsPersistencePort.save(patrones);
            eventDispatcherPort.dispatchAll(eventos);
        }
    }

    private CalibrationTemplateDetail detalle(CalibrationTemplate plantilla) {
        if (plantilla.getTipos().isEmpty()) {
            return new CalibrationTemplateDetail(plantilla, List.of());
        }

        return new CalibrationTemplateDetail(plantilla, tiposPorId(plantilla.getTipos()).values().stream()
                .sorted(Comparator.comparing(EquipmentType::getNombre, ALFABETICO))
                .map(tipo -> new TypeRef(tipo.getId(), tipo.getNombre(), tipo.isEstadoActivo()))
                .toList());
    }

    private int patronesDistintos(CalibrationTemplate plantilla) {
        Set<UUID> distintos = new HashSet<>();
        calibrationParameterStandardsPersistencePort
                .findByParameters(plantilla.getParametros().stream().map(CalibrationParameter::id).toList())
                .forEach(patrones -> distintos.addAll(patrones.getPatrones()));

        return distintos.size();
    }

    private String simbolo(UUID idUnidad) {
        return metrologyCatalogPersistencePort.findUnitById(idUnidad).map(MeasurementUnit::simbolo).orElse(null);
    }

    private Map<UUID, EquipmentType> tiposPorId(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }

        return equipmentTypePersistencePort.findAllById(ids).stream()
                .collect(Collectors.toMap(EquipmentType::getId, Function.identity()));
    }

    private void exigirTipo(UUID idTipoEquipo) {
        if (equipmentTypePersistencePort.findById(idTipoEquipo).isEmpty()) {
            throw new EquipmentTypeNotFoundException(idTipoEquipo);
        }
    }

    private CalibrationTemplate exigirPlantilla(UUID idPlantilla) {
        return calibrationTemplatePersistencePort.findById(idPlantilla)
                .orElseThrow(() -> new CalibrationTemplateNotFoundException(idPlantilla));
    }

    /** La calibración, leída con su fila bloqueada hasta el final de la transacción; 404 si no existe. */
    private CalibrationTemplate bloquear(UUID idPlantilla) {
        return calibrationTemplatePersistencePort.findByIdForUpdate(idPlantilla)
                .orElseThrow(() -> new CalibrationTemplateNotFoundException(idPlantilla));
    }

    /** Una calibración retirada se lee pero no se cambia: 400, como un dato que no se admite. */
    private CalibrationTemplate exigirVigente(CalibrationTemplate plantilla, String queNo) {
        if (!plantilla.isEstadoActivo()) {
            throw new IllegalArgumentException(
                    "La calibración «" + plantilla.getNombre() + "» está retirada: " + queNo);
        }

        return plantilla;
    }

    /** El nombre no lo tiene otra vigente, sin mirar mayúsculas ni los espacios de los bordes. */
    private void exigirNombreLibre(String nombre, UUID propia) {
        if (nombre == null || nombre.isBlank()) {
            return;
        }

        Optional<UUID> otra = calibrationTemplatePersistencePort.findActiveIdByName(nombre.trim());
        if (otra.isPresent() && !otra.get().equals(propia)) {
            throw new CalibrationTemplateNameTakenException(nombre.trim());
        }
    }

    /** E6: ningún tipo de los que cambian tiene borradores de calibración abiertos con datos. */
    private void exigirSinBorradoresConDatos(Collection<UUID> tipos) {
        if (tipos.isEmpty()) {
            return;
        }

        Map<UUID, Integer> conDatos = calibrationDraftsPort.openDraftsWithDataByType(List.copyOf(tipos));
        for (UUID tipo : tipos) {
            Integer reportes = conDatos.get(tipo);
            if (reportes != null && reportes > 0) {
                String nombre = equipmentTypePersistencePort.findById(tipo).map(EquipmentType::getNombre)
                        .orElse(tipo.toString());
                throw new CalibrationTemplateTypeInOpenReportsException(nombre, reportes);
            }
        }
    }

    /**
     * Cada unidad pedida existe —si no, 404 con su identificador—, si no la tenía ya ese parámetro está vigente, y
     * es de una magnitud de la familia (E4).
     */
    private void exigirUnidades(List<ParameterDraft> pedidos, CalibrationFamily familia, CalibrationTemplate actual) {
        if (pedidos == null) {
            return;
        }
        // Antes de consultar nada: una lista más larga que el tope la rechaza el agregado, y no vale la pena
        // hacer una consulta por parámetro para llegar a ese rechazo.
        if (pedidos.size() > CalibrationTemplate.MAXIMO_DE_PARAMETROS) {
            throw new IllegalArgumentException("Una plantilla de calibración tiene como mucho "
                    + CalibrationTemplate.MAXIMO_DE_PARAMETROS + " parámetros");
        }

        Map<UUID, String> codigoDeMagnitud = new HashMap<>();

        for (ParameterDraft pedido : pedidos) {
            if (pedido == null || pedido.idUnidad() == null) {
                continue;
            }

            MeasurementUnit unidad = metrologyCatalogPersistencePort.findUnitById(pedido.idUnidad())
                    .orElseThrow(() -> new MeasurementUnitNotFoundException(pedido.idUnidad()));

            boolean yaLaTenia = actual != null && pedido.id() != null && actual.parametroPorId(pedido.id())
                    .map(parametro -> parametro.idUnidad().equals(pedido.idUnidad()))
                    .orElse(false);

            if (!unidad.estadoActivo() && !yaLaTenia) {
                throw new IllegalArgumentException(
                        "La unidad «" + unidad.simbolo() + "» está retirada: no se elige para un parámetro");
            }

            String codigo = codigoDeMagnitud.computeIfAbsent(unidad.magnitudId(), id -> metrologyCatalogPersistencePort
                    .findMagnitudeById(id).map(Magnitude::codigo).orElse(null));
            if (!familia.admiteMagnitud(codigo)) {
                throw new IllegalArgumentException("La unidad «" + unidad.simbolo() + "» no es de una magnitud de "
                        + nombreDe(familia) + ": no se elige para «" + pedido.nombre() + "»");
            }
        }
    }

    private static String nombreDe(CalibrationFamily familia) {
        return switch (familia) {
            case BALANZAS -> "balanzas, básculas y grameras";
            case TERMOMETRIA -> "termohigrómetros y termómetros";
        };
    }

    /** Sin tildes ni mayúsculas, como se ordena un catálogo en español. */
    private static Comparator<String> alfabetico() {
        Collator collator = Collator.getInstance(Locale.forLanguageTag("es"));
        collator.setStrength(Collator.PRIMARY);

        return Comparator.nullsLast(collator::compare);
    }
}

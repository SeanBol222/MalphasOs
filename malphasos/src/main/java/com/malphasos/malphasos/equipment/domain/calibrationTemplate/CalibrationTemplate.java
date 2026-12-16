package com.malphasos.malphasos.equipment.domain.calibrationTemplate;

import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationTemplateCreatedEvent;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationTemplateCreatedPayload;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationTemplateDeactivatedEvent;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationTemplateDeactivatedPayload;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationTemplateDeclaredEvent;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationTemplateDeclaredPayload;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationTemplateTypesAssignedEvent;
import com.malphasos.malphasos.equipment.domain.calibrationTemplate.events.CalibrationTemplateTypesAssignedPayload;
import com.malphasos.malphasos.equipment.domain.exception.CalibrationParameterNotFoundException;
import com.malphasos.malphasos.shared.domain.events.AggregateRoot;
import com.malphasos.malphasos.shared.domain.numeric.SaneDecimal;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * Una calibración del catálogo (V70, rehecha por V75 el 2026-12-14): con qué parámetros, pruebas y puntos se
 * calibra, el método que imprime la portada, y qué tipos de equipo se calibran con ella.
 *
 * <p>Decidido por el usuario: una calibración <b>se define una vez y se le asocian tipos</b>, no al revés. Tiene
 * identidad propia, un nombre y una {@link CalibrationFamily familia}, que se elige al crearla y no cambia. Los
 * puntos son de la calibración: «Báscula de piso, 40 a 120 kg» y «Gramera, 100 a 5000 g» son dos calibraciones
 * de la misma familia, y «Duplicar» ({@link #copy}) copia una para cambiarle los puntos. Los tipos son un conjunto
 * de identificadores: un tipo está en una calibración como mucho, y eso lo cuida el servicio, que lo mueve.
 *
 * <p>Es un agregado propio y no una colección más de {@code EquipmentType}, como los protocolos de un tipo y los
 * patrones de cada verificación: cambia por motivos distintos y no necesita al tipo para validarse.
 *
 * <p>Se declara entera, como una lista de protocolos: se recibe lo que se quiere y el agregado decide qué
 * conserva. <b>Qué conserva</b> es la regla de identidad de V70: un parámetro enviado con su identificador
 * lo conserva; una prueba conserva el suyo mientras sea de la misma forma en el mismo parámetro; un punto
 * lo conserva solo si es idéntico a uno de antes. Un punto que cambia se retira y nace otro, porque lo que
 * un borrador abierto citó era el punto de entonces.
 *
 * <p>Una calibración vigente tiene al menos un parámetro: una lista vacía ya no la retira (V75); se retira con
 * {@link #retire}. La de un tipo que no se calibra es {@link #undeclared()}: sin identidad y sin parámetros.
 */
@Getter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class CalibrationTemplate extends AggregateRoot {

    static final int LARGO_METODO = 2000;
    static final int LARGO_NOMBRE = 80;
    static final int LARGO_POSICION = 60;
    static final int REPETICIONES_MINIMAS = 2;
    static final int REPETICIONES_MAXIMAS = 30;
    static final int MINIMO_DE_POSICIONES = 2;

    /** varchar(120) de V75: el nombre de la calibración. El de un parámetro es {@link #LARGO_NOMBRE}. */
    public static final int LARGO_NOMBRE_CALIBRACION = 120;

    /** Topes de tamaño: una plantilla real no se acerca, y sin ellos una petición puede pedir millones de filas. */
    public static final int MAXIMO_DE_PARAMETROS = 50;
    public static final int MAXIMO_DE_PUNTOS = 200;

    /** Tope de tipos por petición (V75): el catálogo de una empresa no se acerca. */
    public static final int MAXIMO_DE_TIPOS = 500;

    /** numeric(14, 6) de V70: seis decimales y ocho enteros. */
    private static final int DECIMALES = 6;
    private static final int ENTEROS = 8;

    /** Lo que se pide para un parámetro. El identificador, si viene, es el de uno que ya tiene la plantilla. */
    public record ParameterDraft(
            UUID id, String nombre, UUID idUnidad, boolean resolucionEnCero, List<TestDraft> pruebas) {
    }

    /** Lo que se pide para una prueba. Las lecturas por punto son las de su forma si no se dicen. */
    public record TestDraft(CalibrationShape forma, Integer repeticiones, BigDecimal carga, List<PointDraft> puntos) {
    }

    /**
     * Lo que se pide para un punto: su valor nominal, su posición o ninguno de los dos —un punto libre, V71—, y su
     * error máximo permitido.
     */
    public record PointDraft(BigDecimal valor, String posicion, BigDecimal emp, boolean empInterpolado) {
    }

    /** Nulo solo en {@link #undeclared()}. */
    @EqualsAndHashCode.Include
    private final UUID id;

    /** Nulo solo en {@link #undeclared()}. */
    private String nombre;

    /** Nula solo en {@link #undeclared()}. No cambia. */
    private final CalibrationFamily familia;

    private boolean estadoActivo;

    /** Nulo mientras no tiene parámetros. */
    private String metodo;

    private final List<CalibrationParameter> parametros = new ArrayList<>();

    private final Set<UUID> tipos = new LinkedHashSet<>();

    private CalibrationTemplate(
            UUID id, String nombre, CalibrationFamily familia, boolean estadoActivo, String metodo,
            List<CalibrationParameter> parametros, Collection<UUID> tipos) {
        this.id = id;
        this.nombre = nombre;
        this.familia = familia;
        this.estadoActivo = estadoActivo;
        this.metodo = metodo;
        this.parametros.addAll(parametros);
        this.tipos.addAll(tipos);
    }

    /**
     * Crea una calibración en el catálogo, sin tipos: se le asocian después. Necesita al menos un parámetro, y su
     * familia dice cuáles caben.
     *
     * @throws CalibrationParameterNotFoundException si un parámetro trae identificador: una calibración nueva no
     *                                               tiene ninguno que conservar
     */
    public static CalibrationTemplate create(
            String nombre, CalibrationFamily familia, String metodo, List<ParameterDraft> parametros) {
        if (familia == null) {
            throw new IllegalArgumentException("Una calibración necesita su familia");
        }

        String nombreLimpio = nombreDeCalibracion(nombre);
        exigirLista(parametros);
        UUID id = UUID.randomUUID();
        CalibrationTemplate nueva = new CalibrationTemplate(id, nombreLimpio, familia, true, null, List.of(), List.of());
        List<CalibrationParameter> construidos = nueva.construir(parametros);
        nueva.exigirLaFamilia(construidos);
        nueva.metodo = metodo(metodo);
        nueva.parametros.addAll(construidos);
        nueva.registerEvent(new CalibrationTemplateCreatedEvent(
                nueva.metadataFor(CalibrationTemplateCreatedEvent.TYPE),
                new CalibrationTemplateCreatedPayload(id, nombreLimpio, familia, construidos.size(), null)));

        return nueva;
    }

    /**
     * La de un tipo que no se calibra: sin identidad, sin nombre, sin familia, sin método y sin parámetros. Solo la
     * devuelve quien busca la calibración de un tipo; no se guarda ni se declara.
     */
    public static CalibrationTemplate undeclared() {
        return new CalibrationTemplate(null, null, null, false, null, List.of(), List.of());
    }

    /** Leer de la base no es un hecho del dominio: no emite. Cada nivel se ordena como se imprime. */
    public static CalibrationTemplate rehydrate(
            UUID id, String nombre, CalibrationFamily familia, boolean estadoActivo, String metodo,
            List<CalibrationParameter> parametros, Collection<UUID> tipos) {
        if (id == null) {
            throw new IllegalArgumentException("Una calibración guardada tiene su identificador");
        }
        if (familia == null) {
            throw new IllegalArgumentException("Una calibración guardada tiene su familia");
        }

        return new CalibrationTemplate(
                id, nombre, familia, estadoActivo,
                parametros.isEmpty() ? null : metodo,
                parametros.stream()
                        .map(parametro -> new CalibrationParameter(
                                parametro.id(), parametro.nombre(), parametro.idUnidad(), parametro.orden(),
                                parametro.resolucionEnCero(),
                                parametro.pruebas().stream()
                                        .map(prueba -> new CalibrationTest(
                                                prueba.id(), prueba.forma(), prueba.repeticiones(), prueba.carga(),
                                                prueba.puntos().stream()
                                                        .sorted(Comparator.comparingInt(CalibrationPoint::orden))
                                                        .toList()))
                                        .sorted(Comparator.comparing(CalibrationTest::forma))
                                        .toList()))
                        .sorted(Comparator.comparingInt(CalibrationParameter::orden))
                        .toList(),
                tipos == null ? List.of() : tipos);
    }

    /** Copia inmutable, en el orden en que se imprimen. */
    public List<CalibrationParameter> getParametros() {
        return List.copyOf(parametros);
    }

    /** Copia inmutable de los tipos que se calibran con ella. */
    public Set<UUID> getTipos() {
        return Set.copyOf(tipos);
    }

    /** Si calibra: está vigente y tiene al menos un parámetro. La «sin declarar» no. */
    public boolean declarada() {
        return estadoActivo && !parametros.isEmpty();
    }

    /** El parámetro vigente con ese identificador, para quien necesita saber si es de esta plantilla. */
    public Optional<CalibrationParameter> parametroPorId(UUID idParametro) {
        return parametros.stream().filter(parametro -> parametro.id().equals(idParametro)).findFirst();
    }

    /**
     * Declara la calibración entera: su nombre, su método y sus parámetros. La familia no se toca. Una lista vacía
     * ya no la retira (V75): es inválida; para retirarla está {@link #retire}.
     *
     * <p><b>Un parámetro que cambia de unidad pierde los patrones admitidos</b>, decidido por el usuario: los
     * patrones se admiten para una unidad, y con otra nadie los ha revisado. El agregado de los patrones es
     * otro, así que aquí solo se dice cuáles son —el evento los lleva— y quien guarda los borra.
     *
     * <p>Si lo pedido la deja como estaba —mismo nombre, mismo método, mismos parámetros con sus mismas pruebas y
     * puntos— no emite nada.
     *
     * @throws IllegalStateException si está retirada, o es la «sin declarar»
     * @throws CalibrationParameterNotFoundException si un identificador de parámetro no es de esta plantilla
     */
    public void declare(String nuevoNombre, String nuevoMetodo, List<ParameterDraft> pedidos) {
        exigirVigente("declarar");

        String nombreNuevo = nombreDeCalibracion(nuevoNombre);
        exigirLista(pedidos);
        List<CalibrationParameter> nuevos = construir(pedidos);
        exigirLaFamilia(nuevos);
        String metodoNuevo = metodo(nuevoMetodo);

        if (nombreNuevo.equals(nombre) && metodoNuevo.equals(metodo) && nuevos.equals(parametros)) {
            return;
        }

        List<UUID> conOtraUnidad = nuevos.stream()
                .filter(nuevo -> parametros.stream().anyMatch(
                        antes -> antes.id().equals(nuevo.id()) && !antes.idUnidad().equals(nuevo.idUnidad())))
                .map(CalibrationParameter::id)
                .toList();

        this.nombre = nombreNuevo;
        this.metodo = metodoNuevo;
        this.parametros.clear();
        this.parametros.addAll(nuevos);
        registerEvent(new CalibrationTemplateDeclaredEvent(
                metadataFor(CalibrationTemplateDeclaredEvent.TYPE),
                new CalibrationTemplateDeclaredPayload(id, nuevos.size(), conOtraUnidad)));
    }

    /**
     * Retira la calibración: sus tipos dejan de calibrarse en el sistema (E7). Conserva sus parámetros, que se
     * siguen leyendo: un reporte abierto puede citarlos. Retirar la que ya lo está no emite nada.
     */
    public void retire() {
        if (!estadoActivo) {
            return;
        }

        List<UUID> quitados = List.copyOf(tipos);
        this.estadoActivo = false;
        this.tipos.clear();
        registerEvent(new CalibrationTemplateDeactivatedEvent(
                metadataFor(CalibrationTemplateDeactivatedEvent.TYPE),
                new CalibrationTemplateDeactivatedPayload(id, quitados)));
    }

    /**
     * Fija los tipos que se calibran con ella: la lista entera, sin repetidos; vacía, los quita todos. Si es la
     * misma que había no emite nada. Que un tipo no esté en otra calibración lo cuida el servicio, que lo saca de
     * ella en la misma transacción.
     *
     * @throws IllegalStateException si está retirada, o es la «sin declarar»
     */
    public void assignTypes(Collection<UUID> pedidos) {
        exigirVigente("asociarle tipos");

        if (pedidos == null) {
            throw new IllegalArgumentException("La lista de tipos puede estar vacía, pero no faltar");
        }
        if (pedidos.size() > MAXIMO_DE_TIPOS) {
            throw new IllegalArgumentException(
                    "Una calibración se asocia a como mucho " + MAXIMO_DE_TIPOS + " tipos por petición");
        }

        Set<UUID> nuevos = new LinkedHashSet<>();
        for (UUID pedido : pedidos) {
            if (pedido == null) {
                throw new IllegalArgumentException("Cada tipo de la lista necesita su identificador");
            }
            if (!nuevos.add(pedido)) {
                throw new IllegalArgumentException("El tipo " + pedido + " está dos veces en la lista");
            }
        }

        if (nuevos.equals(tipos)) {
            return;
        }

        List<UUID> anadidos = nuevos.stream().filter(tipo -> !tipos.contains(tipo)).toList();
        List<UUID> quitados = tipos.stream().filter(tipo -> !nuevos.contains(tipo)).toList();
        tipos.clear();
        tipos.addAll(nuevos);
        registerEvent(new CalibrationTemplateTypesAssignedEvent(
                metadataFor(CalibrationTemplateTypesAssignedEvent.TYPE),
                new CalibrationTemplateTypesAssignedPayload(id, anadidos, quitados)));
    }

    /**
     * Otra calibración igual a esta, con otro nombre: misma familia y mismo método, los mismos parámetros, pruebas
     * y puntos con identificadores nuevos —en el mismo orden—, y sin tipos. Es «Duplicar»: se copia una para
     * cambiarle los puntos. La copia emite su propio evento de creación; esta no cambia.
     *
     * @throws IllegalStateException si está retirada, o es la «sin declarar»
     */
    public CalibrationTemplate copy(String nombreDeLaCopia) {
        exigirVigente("duplicar");

        String nombreLimpio = nombreDeCalibracion(nombreDeLaCopia);
        List<CalibrationParameter> copiados = parametros.stream()
                .map(parametro -> new CalibrationParameter(
                        UUID.randomUUID(), parametro.nombre(), parametro.idUnidad(), parametro.orden(),
                        parametro.resolucionEnCero(),
                        parametro.pruebas().stream()
                                .map(prueba -> new CalibrationTest(
                                        UUID.randomUUID(), prueba.forma(), prueba.repeticiones(), prueba.carga(),
                                        prueba.puntos().stream()
                                                .map(punto -> new CalibrationPoint(
                                                        UUID.randomUUID(), punto.orden(), punto.valor(),
                                                        punto.posicion(), punto.emp(), punto.empInterpolado()))
                                                .toList()))
                                .toList()))
                .toList();
        UUID idCopia = UUID.randomUUID();
        CalibrationTemplate copia = new CalibrationTemplate(
                idCopia, nombreLimpio, familia, true, metodo, copiados, List.of());
        copia.registerEvent(new CalibrationTemplateCreatedEvent(
                copia.metadataFor(CalibrationTemplateCreatedEvent.TYPE),
                new CalibrationTemplateCreatedPayload(idCopia, nombreLimpio, familia, copiados.size(), id)));

        return copia;
    }

    @Override
    protected String aggregateType() {
        return "CalibrationTemplate";
    }

    @Override
    protected String aggregateId() {
        return id == null ? "sin-declarar" : id.toString();
    }

    private void exigirVigente(String accion) {
        if (id == null) {
            throw new IllegalStateException("Un tipo que no se calibra no tiene calibración que " + accion);
        }
        if (!estadoActivo) {
            throw new IllegalStateException("La calibración «" + nombre + "» está retirada: no se puede " + accion);
        }
    }

    private static void exigirLista(List<ParameterDraft> pedidos) {
        if (pedidos == null || pedidos.isEmpty()) {
            throw new IllegalArgumentException("Una calibración necesita al menos un parámetro");
        }
        if (pedidos.size() > MAXIMO_DE_PARAMETROS) {
            throw new IllegalArgumentException(
                    "Una calibración tiene como mucho " + MAXIMO_DE_PARAMETROS + " parámetros");
        }
    }

    private static String nombreDeCalibracion(String nombre) {
        if (nombre == null || nombre.isBlank()) {
            throw new IllegalArgumentException("Una calibración necesita su nombre");
        }
        if (nombre.trim().length() > LARGO_NOMBRE_CALIBRACION) {
            throw new IllegalArgumentException(
                    "El nombre de una calibración tiene como mucho " + LARGO_NOMBRE_CALIBRACION + " caracteres");
        }

        return nombre.trim();
    }

    /**
     * Las reglas de su familia que el agregado puede ver (E4, E4b): la prueba de posiciones solo donde la familia
     * la admite, con un parámetro fijo —«Masa» en balanzas—, exactamente uno y con ese nombre, y la repetibilidad
     * dentro de las lecturas y los puntos de la familia (2026-12-15). Que la unidad sea de una magnitud de la
     * familia lo mira el servicio, que conoce el catálogo metrológico.
     *
     * <p>Mira lo que se declara: los puntos construidos son los vigentes, y los que se retiran al declarar no
     * cuentan. {@link #rehydrate} no lo mira: una calibración guardada antes de la regla se lee, y se corrige al
     * declararla de nuevo.
     */
    private void exigirLaFamilia(List<CalibrationParameter> nuevos) {
        familia.parametroFijo().ifPresent(fijo -> {
            if (nuevos.size() != 1 || !nuevos.getFirst().nombre().equals(fijo)) {
                throw new IllegalArgumentException("Una calibración de «" + familia.etiqueta()
                        + "» tiene un solo parámetro, llamado «" + fijo + "»");
            }
        });

        if (!familia.admitePosiciones()) {
            for (CalibrationParameter parametro : nuevos) {
                if (parametro.pruebas().stream().anyMatch(prueba -> prueba.forma() == CalibrationShape.POSICIONES)) {
                    throw new IllegalArgumentException("La prueba de posiciones no cabe en una calibración de «"
                            + familia.etiqueta() + "»: «" + parametro.nombre() + "»");
                }
            }
        }

        for (CalibrationParameter parametro : nuevos) {
            for (CalibrationTest prueba : parametro.pruebas()) {
                if (prueba.forma() != CalibrationShape.REPETIBILIDAD) {
                    continue;
                }
                if (prueba.repeticiones() < familia.repeticionesMinimas()
                        || prueba.repeticiones() > familia.repeticionesMaximas()) {
                    throw new IllegalArgumentException("La repetibilidad de «" + parametro.nombre() + "» lee entre "
                            + familia.repeticionesMinimas() + " y " + familia.repeticionesMaximas()
                            + " veces por punto en una calibración de «" + familia.etiqueta() + "»");
                }
                if (prueba.puntos().size() > familia.puntosDeRepetibilidad()) {
                    throw new IllegalArgumentException("La repetibilidad de «" + parametro.nombre()
                            + "» tiene como mucho " + familia.puntosDeRepetibilidad()
                            + " puntos en una calibración de «" + familia.etiqueta() + "»");
                }
            }
        }
    }

    private static String metodo(String metodo) {
        if (metodo == null || metodo.isBlank()) {
            throw new IllegalArgumentException("Una calibración necesita su método de calibración");
        }
        if (metodo.trim().length() > LARGO_METODO) {
            throw new IllegalArgumentException(
                    "El método de calibración tiene como mucho " + LARGO_METODO + " caracteres");
        }

        return metodo.trim();
    }

    private List<CalibrationParameter> construir(List<ParameterDraft> pedidos) {
        Set<UUID> reusados = new HashSet<>();
        Set<String> nombres = new HashSet<>();
        List<CalibrationParameter> nuevos = new ArrayList<>();

        for (ParameterDraft pedido : pedidos) {
            if (pedido == null) {
                throw new IllegalArgumentException("Cada parámetro de la lista necesita sus datos");
            }

            CalibrationParameter actual = null;

            if (pedido.id() != null) {
                actual = parametroPorId(pedido.id())
                        .orElseThrow(() -> new CalibrationParameterNotFoundException(id, pedido.id()));
                if (!reusados.add(pedido.id())) {
                    throw new IllegalArgumentException("El parámetro " + pedido.id() + " está dos veces en la lista");
                }
            }

            String nombre = nombre(pedido.nombre());
            if (!nombres.add(nombre.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Dos parámetros se llaman «" + nombre + "»");
            }
            if (pedido.idUnidad() == null) {
                throw new IllegalArgumentException("El parámetro «" + nombre + "» necesita su unidad");
            }

            // Con otra unidad, nada de lo que el parámetro tenía se conserva: un borrador abierto que citara una
            // lectura o un punto de antes la leería en la unidad nueva.
            CalibrationParameter paraConservar =
                    actual != null && actual.idUnidad().equals(pedido.idUnidad()) ? actual : null;

            nuevos.add(new CalibrationParameter(
                    actual != null ? actual.id() : UUID.randomUUID(), nombre, pedido.idUnidad(), nuevos.size() + 1,
                    pedido.resolucionEnCero(), pruebas(nombre, pedido.pruebas(), paraConservar)));
        }

        return nuevos;
    }

    private static String nombre(String nombre) {
        if (nombre == null || nombre.isBlank()) {
            throw new IllegalArgumentException("Un parámetro de calibración necesita su nombre");
        }
        if (nombre.trim().length() > LARGO_NOMBRE) {
            throw new IllegalArgumentException(
                    "El nombre de un parámetro tiene como mucho " + LARGO_NOMBRE + " caracteres");
        }

        return nombre.trim();
    }

    /**
     * Las pruebas de un parámetro: al menos una —un parámetro sin pruebas no calibra nada—, una de cada forma
     * como mucho, y en el orden en que se imprimen.
     */
    private static List<CalibrationTest> pruebas(String parametro, List<TestDraft> pedidas, CalibrationParameter actual) {
        if (pedidas == null || pedidas.isEmpty()) {
            throw new IllegalArgumentException("El parámetro «" + parametro + "» necesita al menos una prueba");
        }

        Map<CalibrationShape, CalibrationTest> antes = new EnumMap<>(CalibrationShape.class);
        if (actual != null) {
            actual.pruebas().forEach(prueba -> antes.put(prueba.forma(), prueba));
        }

        Map<CalibrationShape, CalibrationTest> nuevas = new EnumMap<>(CalibrationShape.class);

        for (TestDraft pedida : pedidas) {
            if (pedida == null || pedida.forma() == null) {
                throw new IllegalArgumentException("Cada prueba del parámetro «" + parametro + "» necesita su forma");
            }
            if (nuevas.containsKey(pedida.forma())) {
                throw new IllegalArgumentException("El parámetro «" + parametro + "» tiene dos pruebas de "
                        + pedida.forma().name().toLowerCase(Locale.ROOT));
            }

            CalibrationTest anterior = antes.get(pedida.forma());
            int repeticiones = repeticiones(parametro, pedida);
            BigDecimal carga = carga(parametro, pedida);

            // Las lecturas por punto y la carga de la prueba de posiciones son parte de lo que se mide: con otras,
            // las lecturas de antes no valen, y la prueba y sus puntos nacen de nuevo.
            if (anterior != null && (anterior.repeticiones() != repeticiones || !Objects.equals(anterior.carga(), carga))) {
                anterior = null;
            }

            nuevas.put(pedida.forma(), new CalibrationTest(
                    anterior != null ? anterior.id() : UUID.randomUUID(), pedida.forma(), repeticiones, carga,
                    puntos(parametro, pedida, anterior)));
        }

        return List.copyOf(nuevas.values());
    }

    /** Las lecturas por punto que su forma admite: exactitud y posiciones, una; repetibilidad, de 2 a 30. */
    private static int repeticiones(String parametro, TestDraft prueba) {
        Integer pedidas = prueba.repeticiones();

        if (prueba.forma() == CalibrationShape.REPETIBILIDAD) {
            if (pedidas == null || pedidas < REPETICIONES_MINIMAS || pedidas > REPETICIONES_MAXIMAS) {
                throw new IllegalArgumentException("La repetibilidad de «" + parametro + "» lee entre "
                        + REPETICIONES_MINIMAS + " y " + REPETICIONES_MAXIMAS + " veces por punto");
            }

            return pedidas;
        }

        if (pedidas != null && pedidas != 1) {
            throw new IllegalArgumentException("La prueba de " + prueba.forma().name().toLowerCase(Locale.ROOT)
                    + " de «" + parametro + "» lee una sola vez por punto");
        }

        return 1;
    }

    /** Solo las posiciones llevan carga, y es positiva. */
    private static BigDecimal carga(String parametro, TestDraft prueba) {
        if (prueba.forma() != CalibrationShape.POSICIONES) {
            if (prueba.carga() != null) {
                throw new IllegalArgumentException("Solo la prueba de posiciones lleva carga: «" + parametro + "»");
            }

            return null;
        }

        BigDecimal carga = decimal(prueba.carga(), "carga de las posiciones de «" + parametro + "»");
        if (carga == null || carga.signum() <= 0) {
            throw new IllegalArgumentException(
                    "La prueba de posiciones de «" + parametro + "» necesita una carga mayor que cero");
        }

        return carga;
    }

    private static List<CalibrationPoint> puntos(String parametro, TestDraft prueba, CalibrationTest anterior) {
        if (prueba.puntos() == null || prueba.puntos().isEmpty()) {
            throw new IllegalArgumentException("La prueba de " + prueba.forma().name().toLowerCase(Locale.ROOT)
                    + " de «" + parametro + "» necesita al menos un punto");
        }
        if (prueba.puntos().size() > MAXIMO_DE_PUNTOS) {
            throw new IllegalArgumentException("Una prueba de «" + parametro + "» tiene como mucho "
                    + MAXIMO_DE_PUNTOS + " puntos");
        }

        boolean deposiciones = prueba.forma() == CalibrationShape.POSICIONES;
        List<CalibrationPoint> disponibles = new ArrayList<>(anterior == null ? List.of() : anterior.puntos());
        Set<String> posiciones = new HashSet<>();
        List<CalibrationPoint> nuevos = new ArrayList<>();

        for (PointDraft pedido : prueba.puntos()) {
            if (pedido == null) {
                throw new IllegalArgumentException("Cada punto de «" + parametro + "» necesita sus datos");
            }

            BigDecimal valor = decimal(pedido.valor(), "valor de un punto de «" + parametro + "»");
            String posicion = posicion(pedido.posicion());
            BigDecimal emp = decimal(pedido.emp(), "error máximo permitido de un punto de «" + parametro + "»");

            if (deposiciones) {
                if (posicion == null || valor != null) {
                    throw new IllegalArgumentException(
                            "Los puntos de la prueba de posiciones de «" + parametro + "» son posiciones, sin valor");
                }
                if (!posiciones.add(posicion.toLowerCase(Locale.ROOT))) {
                    throw new IllegalArgumentException("La posición «" + posicion + "» de «" + parametro
                            + "» está dos veces");
                }
            } else {
                // Sin valor es un punto libre (V71): en una calibración por comparación nadie fija el valor, y el
                // equipo se compara contra lo que marca el patrón en ese momento. Libres y con nominal caben juntos.
                if (posicion != null) {
                    throw new IllegalArgumentException(
                            "Una posición solo cabe en la prueba de posiciones: «" + parametro + "»");
                }
            }
            if (emp == null || emp.signum() <= 0) {
                throw new IllegalArgumentException(
                        "El error máximo permitido de un punto de «" + parametro + "» es mayor que cero");
            }

            UUID id = reutilizar(disponibles, valor, posicion, emp, pedido.empInterpolado());
            nuevos.add(new CalibrationPoint(
                    id != null ? id : UUID.randomUUID(), nuevos.size() + 1, valor, posicion, emp,
                    pedido.empInterpolado()));
        }

        if (deposiciones && nuevos.size() < MINIMO_DE_POSICIONES) {
            throw new IllegalArgumentException("La prueba de posiciones de «" + parametro + "» necesita al menos "
                    + MINIMO_DE_POSICIONES + " posiciones");
        }

        return nuevos;
    }

    /**
     * El identificador de un punto de antes idéntico a este, que sale de los disponibles: uno por punto. La identidad
     * es valor, posición, EMP y marca de interpolado, también en un punto libre (V71, decidido por el usuario el
     * 2026-12-10): su orden es cómo se muestra y se distingue en pantalla (X1, X2…), no quién es. Dos libres con el
     * mismo EMP son intercambiables, y sus identificadores se reparten en el orden en que llegan.
     */
    private static UUID reutilizar(
            List<CalibrationPoint> disponibles, BigDecimal valor, String posicion, BigDecimal emp, boolean interpolado) {
        for (int i = 0; i < disponibles.size(); i++) {
            CalibrationPoint antes = disponibles.get(i);

            if (Objects.equals(antes.valor(), valor) && Objects.equals(antes.posicion(), posicion)
                    && Objects.equals(antes.emp(), emp) && antes.empInterpolado() == interpolado) {
                disponibles.remove(i);

                return antes.id();
            }
        }

        return null;
    }

    private static String posicion(String posicion) {
        if (posicion == null) {
            return null;
        }
        if (posicion.isBlank()) {
            throw new IllegalArgumentException("El nombre de una posición no puede quedar en blanco");
        }
        if (posicion.trim().length() > LARGO_POSICION) {
            throw new IllegalArgumentException(
                    "El nombre de una posición tiene como mucho " + LARGO_POSICION + " caracteres");
        }

        return posicion.trim();
    }

    /** Cabe en numeric(14, 6): como mucho seis decimales y ocho enteros. Con la escala fija, para comparar. */
    private static BigDecimal decimal(BigDecimal valor, String campo) {
        if (valor == null) {
            return null;
        }

        BigDecimal sinCeros = SaneDecimal.require(valor, campo).stripTrailingZeros();
        if (sinCeros.scale() > DECIMALES) {
            throw new IllegalArgumentException("El " + campo + " tiene como mucho " + DECIMALES + " decimales");
        }
        if (sinCeros.precision() - sinCeros.scale() > ENTEROS) {
            throw new IllegalArgumentException("El " + campo + " tiene como mucho " + ENTEROS + " cifras enteras");
        }

        return valor.setScale(DECIMALES, RoundingMode.UNNECESSARY);
    }
}

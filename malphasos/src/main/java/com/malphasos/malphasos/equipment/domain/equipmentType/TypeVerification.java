package com.malphasos.malphasos.equipment.domain.equipmentType;

import com.malphasos.malphasos.equipment.domain.magnitude.Magnitude;
import com.malphasos.malphasos.equipment.domain.magnitude.MeasurementUnit;
import com.malphasos.malphasos.shared.domain.numeric.SaneDecimal;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * Una de las cosas que se verifican en un tipo de equipo: qué magnitud, con qué unidad, con qué
 * modalidad y en qué valores, en orden.
 *
 * <p><b>Ya no dice cuántas lecturas se toman por punto, y es la corrección del 2026-12-14</b> ({@code V74},
 * decidido por el usuario). Llevaba {@code cantidadDatos} desde {@code V8}: en cada punto se tomaban esas
 * lecturas. En una verificación por puntos se toma <b>una lectura en cada punto</b>, y lo que de verdad
 * se repetía era el punto: el simulador de un oxímetro recorre 85, 95, 98 y 98 %SpO2, y como un valor no
 * podía repetirse la carga metió el segundo 98 como segunda lectura del primero. Desde ese día los puntos
 * son una lista <b>ordenada</b> que <b>admite valores repetidos</b>, y la posición es la de la lista. Las
 * verificaciones por tomas —patrón y equipo variables— no cambian: el ingeniero añade las que hizo.
 *
 * <p><b>Por qué existe este nivel.</b> Hasta el 2026-10-03 el tipo de equipo declaraba <i>una</i>
 * modalidad, <i>una</i> cantidad de lecturas y una lista de puntos, cada uno con su unidad. Un
 * termohigrómetro lo desmiente: mide temperatura <b>y</b> humedad relativa, en unidades distintas, en
 * puntos distintos —0 °C no es 40 %HR— y a veces con modalidades distintas. Con el modelo anterior
 * había que registrarlo como dos tipos de equipo, que es mentira: es un aparato, con una hoja de vida
 * y un reporte.
 *
 * <p><b>No es un agregado.</b> No tiene vida fuera de su {@link EquipmentType}: se entra y se sale por
 * él, igual que un {@link VerificationPoint} se entra y se sale por su verificación. Lo que sí tiene es
 * identidad propia, porque una lectura de un reporte apunta a ella.
 *
 * <p>Las reglas que atan modalidad y puntos <b>bajaron aquí</b> desde el tipo, que es su sitio: ahora
 * pueden valer distinto para la temperatura y para la humedad del mismo aparato. (Eran tres, con la
 * cantidad de lecturas, hasta {@code V74}.)
 *
 * <p><b>Lleva la magnitud y la unidad enteras, no sus identificadores</b>, y es una excepción
 * razonada a la convención de referenciar por identificador. Esa convención guarda fronteras entre
 * <i>agregados</i>, y ni {@link Magnitude} ni {@link MeasurementUnit} lo son: son datos de referencia
 * inmutables del mismo módulo, que entran sembrados y nadie edita. Con solo los identificadores, ni el
 * reporte ni la pantalla podrían decir «temperatura en °C» sin volver a consultar el catálogo — y el
 * servicio ya lo consulta para validarlos, así que embeberlos no cuesta una consulta más.
 *
 * @param magnitud qué se mide
 * @param unidad   en qué unidad. El esquema garantiza que es una unidad <i>de esa</i> magnitud
 * @param puntos   los valores constantes, <b>retirados incluidos</b>: con ellos se firmaron reportes. Cada
 *                 uno con su posición (V74); un valor puede repetirse
 * @param tolerancia el error admitido, en la unidad de la verificación (V26, 2026-10-14). Nula si no se
 *                   declaró: los tipos anteriores no la tienen, y la conformidad dice entonces «sin
 *                   tolerancia» en lugar de inventarse una. La regla de conformidad no vive aquí sino
 *                   en la lectura del reporte, que copia la tolerancia al tomarse (V27)
 */
public record TypeVerification(
        UUID id,
        Magnitude magnitud,
        MeasurementUnit unidad,
        VerificationMode modalidad,
        List<VerificationPoint> puntos,
        boolean estadoActivo,
        BigDecimal tolerancia) {

    /** Los decimales que la columna guarda, los mismos que los puntos y las lecturas. */
    public static final int DECIMALES_TOLERANCIA = 4;

    /**
     * Cuántos puntos vigentes admite una verificación (2026-12-14, hallazgo de la revisión de seguridad): sin tope,
     * una petición podía declarar millones y cada reporte nuevo los copiaría. Ninguna verificación real pasa de
     * unas decenas. Los retirados no cuentan: una real de la carga tiene 198, con los que se firmaron sus reportes.
     */
    public static final int MAXIMO_PUNTOS = 100;

    /** Sin tolerancia: la forma de antes de V26, que siguen usando quienes no la declaran. */
    public TypeVerification(
            UUID id,
            Magnitude magnitud,
            MeasurementUnit unidad,
            VerificationMode modalidad,
            List<VerificationPoint> puntos,
            boolean estadoActivo) {
        this(id, magnitud, unidad, modalidad, puntos, estadoActivo, null);
    }

    /**
     * Solo lo que no puede faltar nunca, ni leyendo de la base.
     *
     * <p>Las reglas cruzadas —modalidad contra puntos— <b>no van aquí</b>: viven en
     * {@link #validar} y las aplica {@link #of}. Es la misma razón por la que el agregado tiene
     * {@code rehydrate}: una fila vieja que ya no cumple una regla nueva tiene que poder cargarse para
     * poder corregirla, y si la regla estuviera en el constructor no habría forma de leerla.
     */
    public TypeVerification {
        if (id == null) {
            throw new IllegalArgumentException("Una verificacion necesita su identificador");
        }
        if (magnitud == null) {
            throw new IllegalArgumentException("Una verificacion necesita saber que magnitud mide");
        }
        if (unidad == null) {
            throw new IllegalArgumentException("Una verificacion necesita su unidad");
        }
        if (!unidad.esDeLaMagnitud(magnitud.id())) {
            // Ultima defensa, no la primera: el servicio lo comprueba antes para dar un mensaje con
            // codigo propio, y desde V48 el esquema guarda solo la unidad. Aqui esta para que el
            // objeto no pueda existir en ese estado ni siquiera dentro de una prueba.
            throw new IllegalArgumentException(
                    "La unidad " + unidad.simbolo() + " no es de la magnitud " + magnitud.nombre());
        }
        if (modalidad == null) {
            throw new IllegalArgumentException(
                    "Una verificacion necesita su modalidad: una que no dice como se hace no es una"
                            + " verificacion");
        }

        puntos = puntos == null ? List.of() : List.copyOf(puntos);
    }

    /**
     * Una verificación nueva, activa, con sus reglas comprobadas.
     *
     * <p>Los puntos quedan numerados 1, 2, 3… <b>en el orden de la lista</b>, sea cual sea la posición que
     * traigan: la declaración es la lista (V74).
     */
    public static TypeVerification of(
            Magnitude magnitud,
            MeasurementUnit unidad,
            VerificationMode modalidad,
            List<VerificationPoint> puntos) {

        return of(magnitud, unidad, modalidad, puntos, null);
    }

    /** Lo mismo, con la tolerancia de V26. */
    public static TypeVerification of(
            Magnitude magnitud,
            MeasurementUnit unidad,
            VerificationMode modalidad,
            List<VerificationPoint> puntos,
            BigDecimal tolerancia) {

        List<VerificationPoint> pedidos = validar(modalidad, puntos);

        return new TypeVerification(UUID.randomUUID(), magnitud, unidad, modalidad, pedidos,
                true, validarTolerancia(tolerancia));
    }

    /** Una verificación que vuelve de la base, con su estado tal como está guardado y sin validar. */
    public static TypeVerification rehydrate(
            UUID id,
            Magnitude magnitud,
            MeasurementUnit unidad,
            VerificationMode modalidad,
            List<VerificationPoint> puntos,
            boolean estadoActivo) {

        return rehydrate(id, magnitud, unidad, modalidad, puntos, estadoActivo, null);
    }

    /** Lo mismo, con la tolerancia de V26. */
    public static TypeVerification rehydrate(
            UUID id,
            Magnitude magnitud,
            MeasurementUnit unidad,
            VerificationMode modalidad,
            List<VerificationPoint> puntos,
            boolean estadoActivo,
            BigDecimal tolerancia) {

        return new TypeVerification(id, magnitud, unidad, modalidad, puntos, estadoActivo, tolerancia);
    }

    /**
     * La misma verificación, retirada, <b>y sus puntos con ella</b>.
     *
     * <p>Retirar la verificación y dejar sus puntos activos dejaría puntos vivos colgando de algo que ya
     * no se verifica, y la pantalla los seguiría ofreciendo.
     */
    public TypeVerification deactivated() {
        return new TypeVerification(
                id,
                magnitud,
                unidad,
                modalidad,
                puntos.stream().map(punto -> punto.estadoActivo() ? punto.deactivated() : punto).toList(),
                false,
                tolerancia);
    }

    /**
     * Los puntos en los que se verifica hoy, <b>en su orden</b>, que es como se recorren.
     *
     * <p>Hasta el 2026-12-14 iban ordenados por valor: un valor no se repetía y el orden de menor a mayor
     * era el único que había. Desde {@code V74} el orden lo declara el catálogo —80, 40, 80, 140 lpm—.
     */
    public List<VerificationPoint> puntosActivos() {
        return puntos.stream()
                .filter(VerificationPoint::estadoActivo)
                .sorted(Comparator.comparingInt(VerificationPoint::orden))
                .toList();
    }

    /**
     * Cuántas lecturas pide esta verificación en total: una en cada punto vigente (V74). Por tomas, ninguna
     * fija: las que el ingeniero haga.
     */
    public int lecturasEsperadas() {
        return modalidad == VerificationMode.PATRON_EQUIPO_VARIABLE ? 0 : puntosActivos().size();
    }

    /** Si las dos miden la misma magnitud. Un tipo no declara dos veces la misma. */
    public boolean mideLaMismaMagnitudQue(TypeVerification otra) {
        return magnitud.id().equals(otra.magnitud.id());
    }

    /**
     * Si la otra declara exactamente lo mismo, puntos incluidos. Lo usa el «no emitir si no cambia».
     *
     * <p>Los puntos se comparan <b>en orden</b> desde el 2026-12-14 (V74): los mismos valores en otro orden
     * son otra declaración, porque el orden es el recorrido. Hasta ese día bastaba con que fueran el mismo
     * conjunto de valores.
     */
    public boolean declaraLoMismoQue(TypeVerification otra) {
        if (!magnitud.id().equals(otra.magnitud.id())
                || !unidad.id().equals(otra.unidad.id())
                || modalidad != otra.modalidad
                || !mismaTolerancia(tolerancia, otra.tolerancia)) {

            return false;
        }

        List<VerificationPoint> mios = puntosActivos();
        List<VerificationPoint> suyos = otra.puntosActivos();

        if (mios.size() != suyos.size()) {
            return false;
        }
        for (int i = 0; i < mios.size(); i++) {
            if (!mios.get(i).mideLoMismoQue(suyos.get(i))) {
                return false;
            }
        }

        return true;
    }

    /** 0,5 y 0,50 son la misma tolerancia: se comparan por valor, no por escala. */
    private static boolean mismaTolerancia(BigDecimal una, BigDecimal otra) {
        return una == null ? otra == null : otra != null && una.compareTo(otra) == 0;
    }

    /** Positiva y con los decimales que la columna guarda, o nula. */
    private static BigDecimal validarTolerancia(BigDecimal tolerancia) {
        if (tolerancia == null) {
            return null;
        }
        if (tolerancia.signum() <= 0) {
            throw new IllegalArgumentException(
                    "La tolerancia tiene que ser mayor que cero: una tolerancia cero exige una igualdad que"
                            + " ningun instrumento da");
        }
        SaneDecimal.require(tolerancia, "la tolerancia");
        if (tolerancia.stripTrailingZeros().scale() > DECIMALES_TOLERANCIA) {
            throw new IllegalArgumentException(
                    "La tolerancia admite como mucho " + DECIMALES_TOLERANCIA + " decimales");
        }

        return tolerancia;
    }

    /**
     * Las reglas que atan modalidad y puntos, en un solo sitio, y la numeración de los puntos.
     *
     * <p>Están aquí y no en el esquema porque el esquema no puede mirar la tabla de puntos desde el
     * {@code CHECK} de la verificación: que una modalidad constante exija <b>al menos un punto</b>, y que
     * una por tomas no tenga ninguno, solo se puede comprobar aquí.
     *
     * <p>Hasta el 2026-12-14 eran tres reglas: la cantidad de lecturas por punto entre 1 y 100 —también en
     * la base, {@code CHK_verificacion_cantidad_datos}— y un valor que no se repite. {@code V74} quitó la
     * cantidad, y un valor repetido es ahora un punto más (85, 95, 98, 98).
     */
    private static List<VerificationPoint> validar(VerificationMode modalidad, List<VerificationPoint> puntos) {

        List<VerificationPoint> recibidos = puntos == null ? List.of() : puntos;
        List<VerificationPoint> pedidos = IntStream.range(0, recibidos.size())
                .mapToObj(i -> recibidos.get(i).enPosicion(i + 1))
                .toList();

        if (modalidad == VerificationMode.PATRON_EQUIPO_VARIABLE) {
            if (!pedidos.isEmpty()) {
                throw new IllegalArgumentException(
                        "Con patron y equipo variables no hay puntos de verificacion: no hay nada"
                                + " constante que declarar");
            }

            return pedidos;
        }

        if (pedidos.isEmpty()) {
            throw new IllegalArgumentException(
                    "La modalidad " + modalidad + " necesita al menos un punto de verificacion:"
                            + " es el valor en el que se mantiene lo constante");
        }
        if (pedidos.size() > MAXIMO_PUNTOS) {
            throw new IllegalArgumentException("Una verificacion admite como mucho " + MAXIMO_PUNTOS
                    + " puntos, y se recibieron " + pedidos.size());
        }

        return pedidos;
    }
}

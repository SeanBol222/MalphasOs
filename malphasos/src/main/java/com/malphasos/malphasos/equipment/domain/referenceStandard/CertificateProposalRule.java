package com.malphasos.malphasos.equipment.domain.referenceStandard;

import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction.Confidence;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction.Field;
import com.malphasos.malphasos.equipment.domain.referenceStandard.CertificateExtraction.Point;
import com.malphasos.malphasos.shared.domain.numeric.SaneDecimal;
import com.malphasos.malphasos.equipment.domain.magnitude.UnitConverter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * De lo que la IA leyó a lo que el servidor propone (V77, D10): pura, sin red ni base, y probada sola.
 *
 * <p>La regla es que <b>nada se inventa</b> (R6): un texto que no cabe en su columna, una fecha que no es una fecha o
 * que es posterior a hoy y un número que no se deja leer quedan nulos y marcados para revisar; no se cortan ni se
 * completan. <b>La IA no decide la U</b>: devuelve todos los puntos que lee, y aquí se toma la mayor de cada unidad
 * entre los que no son relativos (D4). El vencimiento nunca se propone: es lo que la persona tiene que mirar.
 */
public final class CertificateProposalRule {

    static final String NOTA_RELATIVA = "Viene como porcentaje de la lectura";
    static final String NOTA_ALGUNAS_RELATIVAS =
            "Algunos puntos vienen como porcentaje de la lectura y no se tuvieron en cuenta";
    static final String NOTA_SIN_NUMERO = "No se pudo leer el número de ningún punto";
    static final String NOTA_ALGUNO_ILEGIBLE = "Algún punto no se pudo leer y no se tuvo en cuenta";
    static final String NOTA_MILES = "Puede llevar un separador de miles: revise el número contra el PDF";
    static final String NOTA_K_DISTINTOS = "Los puntos traen factores de cobertura distintos";

    private static final java.util.regex.Pattern MILES =
            java.util.regex.Pattern.compile("^\\+?[1-9][0-9]*[.,][0-9]{3}$");

    /** Un número escrito con más de esto no es un número de un certificado: no se intenta leer. */
    private static final int LARGO_NUMERO = 40;

    /** Lo que se muestra de la unidad o del punto tal como venían: solo para que la persona los ubique. */
    private static final int LARGO_TEXTO_LEIDO = 80;

    private CertificateProposalRule() {
    }

    /** Sin unidades en uso: cada incertidumbre se propone en la unidad leída. */
    public static Optional<CertificateProposal> propose(
            CertificateExtraction leido, String seriePatron, List<UnitOption> unidades, int paginas, LocalDate hoy) {
        return propose(leido, seriePatron, unidades, Set.of(), paginas, hoy);
    }

    /**
     * @param seriePatron la serie del patrón, para decir si la leída coincide
     * @param unidades las unidades vigentes del catálogo, las mismas que se le dieron a la IA
     * @param unidadesEnUso las unidades en que se usa el patrón: a ellas se convierte la incertidumbre (V78, E3)
     * @param paginas las del PDF: una página fuera de ellas no se cree
     * @param hoy el día de la aplicación: una calibración posterior no se cree
     * @return vacío si no es un certificado de calibración o no se leyó nada de él
     */
    public static Optional<CertificateProposal> propose(
            CertificateExtraction leido, String seriePatron, List<UnitOption> unidades, Set<UUID> unidadesEnUso,
            int paginas, LocalDate hoy) {
        if (!leido.esCertificadoDeCalibracion() || nadaLeido(leido)) {
            return Optional.empty();
        }

        return Optional.of(new CertificateProposal(
                serie(leido.serie(), seriePatron, paginas),
                texto(leido.certificado(), ReferenceStandard.LARGO_CERTIFICADO, paginas),
                texto(leido.laboratorio(), ReferenceStandardSheet.LARGO_EMPRESA, paginas),
                fecha(leido.fechaCalibracion(), paginas, hoy),
                texto(leido.rango(), ReferenceStandardSheet.LARGO_RANGO, paginas),
                texto(leido.resolucion(), ReferenceStandardSheet.LARGO_RESOLUCION, paginas),
                incertidumbres(leido.puntos(), unidades, unidadesEnUso, paginas)));
    }

    private static boolean nadaLeido(CertificateExtraction leido) {
        return leido.puntos().isEmpty()
                && List.of(campo(leido.serie()), campo(leido.certificado()), campo(leido.laboratorio()),
                        campo(leido.fechaCalibracion()), campo(leido.rango()), campo(leido.resolucion()))
                .stream().allMatch(c -> limpio(c.valor()) == null);
    }

    private static Field campo(Field campo) {
        return campo == null ? Field.VACIO : campo;
    }

    private static boolean baja(Field campo) {
        return campo.confianza() == Confidence.BAJA;
    }

    private static String limpio(String valor) {
        return valor == null || valor.isBlank() ? null : valor.strip();
    }

    private static Integer pagina(Integer pagina, int paginas) {
        return pagina != null && pagina >= 1 && pagina <= paginas ? pagina : null;
    }

    /** Un texto: si no cabe en su columna, nulo y dudoso. Si no vino, nulo y sin página. */
    private static CertificateProposal.Read<String> texto(Field original, int largo, int paginas) {
        Field campo = campo(original);
        String valor = limpio(campo.valor());

        if (valor == null) {
            return new CertificateProposal.Read<>(null, null, baja(campo));
        }
        if (valor.codePointCount(0, valor.length()) > largo) {
            return new CertificateProposal.Read<>(null, pagina(campo.pagina(), paginas), true);
        }

        return new CertificateProposal.Read<>(valor, pagina(campo.pagina(), paginas), baja(campo));
    }

    /** Una fecha ISO que no sea posterior a hoy. Lo demás, nulo y dudoso. */
    private static CertificateProposal.Read<LocalDate> fecha(Field original, int paginas, LocalDate hoy) {
        Field campo = campo(original);
        String valor = limpio(campo.valor());

        if (valor == null) {
            return new CertificateProposal.Read<>(null, null, baja(campo));
        }

        try {
            LocalDate fecha = LocalDate.parse(valor);
            if (fecha.isAfter(hoy)) {
                return new CertificateProposal.Read<>(null, pagina(campo.pagina(), paginas), true);
            }
            return new CertificateProposal.Read<>(fecha, pagina(campo.pagina(), paginas), baja(campo));
        } catch (DateTimeParseException noEsUnaFecha) {
            return new CertificateProposal.Read<>(null, pagina(campo.pagina(), paginas), true);
        }
    }

    /** La serie leída y si es la del patrón: sin espacios, sin guiones y sin mayúsculas. Sin serie, no coincide. */
    private static CertificateProposal.Serial serie(Field original, String seriePatron, int paginas) {
        Field campo = campo(original);
        String valor = limpio(campo.valor());

        if (valor == null || valor.length() > ReferenceStandard.LARGO_SERIE) {
            return new CertificateProposal.Serial(null, valor == null ? null : pagina(campo.pagina(), paginas), false);
        }

        String leida = normalizada(valor);
        boolean coincide = !leida.isEmpty() && seriePatron != null && leida.equals(normalizada(seriePatron));

        return new CertificateProposal.Serial(valor, pagina(campo.pagina(), paginas), coincide);
    }

    static String normalizada(String serie) {
        return serie.replaceAll("[\\s\\-‐‑‒–—]", "").toUpperCase(Locale.ROOT);
    }

    /**
     * Los puntos agrupados, en el orden en que aparecen; de cada grupo, la mayor U (D4). Los de unidades convertibles de
     * una misma magnitud son un solo grupo y se comparan en la unidad base: «0,17 g» y «83 mg» van juntos (V78, C1). Los
     * de unidades sin factor se agrupan por unidad, y los de una unidad que no se reconoce, por cómo aparece.
     */
    private static List<CertificateProposal.Uncertainty> incertidumbres(
            List<Point> puntos, List<UnitOption> unidades, Set<UUID> unidadesEnUso, int paginas) {
        Map<String, List<Point>> grupos = new LinkedHashMap<>();
        Map<UUID, UnitOption> porId = new LinkedHashMap<>();
        unidades.forEach(u -> porId.put(u.id(), u));

        for (Point punto : puntos) {
            if (punto == null) {
                continue;
            }
            UnitOption unidad = porId.get(idDeLaUnidad(punto.unidad(), unidades));
            String clave;
            if (unidad == null) {
                clave = "?" + (limpio(punto.unidadComoAparece()) == null
                        ? "" : punto.unidadComoAparece().strip().toLowerCase(Locale.ROOT));
            } else if (unidad.convertible()) {
                clave = "M:" + unidad.magnitudId();
            } else {
                clave = "U:" + unidad.id();
            }
            grupos.computeIfAbsent(clave, k -> new ArrayList<>()).add(punto);
        }

        List<CertificateProposal.Uncertainty> propuestas = new ArrayList<>();
        grupos.values().forEach(grupo -> propuestas.addAll(deUnGrupo(grupo, unidades, porId, unidadesEnUso, paginas)));

        return propuestas;
    }

    /**
     * La unidad de la respuesta, si es una y solo una de las ofrecidas: por su etiqueta, o por su símbolo si la IA lo
     * devolvió solo. Una respuesta que casa con dos —«%» es humedad relativa y concentración— o con ninguna queda sin
     * unidad, y el grupo, dudoso: no se adivina.
     */
    static UUID idDeLaUnidad(String respuesta, List<UnitOption> unidades) {
        if (respuesta == null || CertificateExtraction.OTRA.equals(respuesta.strip())) {
            return null;
        }

        String buscada = respuesta.strip();
        List<UUID> porEtiqueta = unidades.stream().filter(u -> u.etiqueta().equals(buscada)).map(UnitOption::id)
                .distinct().toList();
        if (!porEtiqueta.isEmpty()) {
            return porEtiqueta.size() == 1 ? porEtiqueta.getFirst() : null;
        }

        List<UUID> porSimbolo = unidades.stream().filter(u -> u.simbolo().equals(buscada)).map(UnitOption::id)
                .distinct().toList();

        return porSimbolo.size() == 1 ? porSimbolo.getFirst() : null;
    }

    /**
     * De un grupo, una fila por unidad destino (V78, C2 y C3): las unidades en uso del patrón de la misma magnitud y
     * con factor; si no hay ninguna, la del punto escogido. Lo dudoso del grupo se conserva en todas sus filas (C5), y
     * convertir, por sí solo, no vuelve dudosa una fila: solo el redondeo (C4).
     */
    private static List<CertificateProposal.Uncertainty> deUnGrupo(
            List<Point> grupo, List<UnitOption> unidades, Map<UUID, UnitOption> porId, Set<UUID> unidadesEnUso,
            int paginas) {
        Point elegido = null;
        UnitOption unidadElegida = null;
        BigDecimal mayor = null;
        BigDecimal mayorEnBase = null;
        boolean dudoso = false;
        boolean algunaRelativa = false;
        boolean algunNumeroIlegible = false;
        boolean algunMilesPosible = false;
        boolean kDistintos = false;
        String unidadDistinta = null;
        BigDecimal unK = null;

        for (Point punto : grupo) {
            UnitOption unidad = porId.get(idDeLaUnidad(punto.unidad(), unidades));
            if (unidad == null || punto.confianza() == Confidence.BAJA) {
                dudoso = true;
            }
            if (unidad != null && unidadDistinta == null && !coincideLaEscrita(unidad.simbolo(), punto.unidadComoAparece())) {
                unidadDistinta = "La unidad leída (" + unidad.simbolo() + ") no es la escrita en el certificado ("
                        + textoLeido(punto.unidadComoAparece(), "?") + ")";
            }

            BigDecimal k = factor(punto.factorCobertura());
            if (k == null) {
                dudoso = true;
            } else if (unK == null) {
                unK = k;
            } else if (unK.compareTo(k) != 0) {
                kDistintos = true;
            }

            if (punto.esRelativa()) {
                algunaRelativa = true;
                continue;
            }

            BigDecimal u = incertidumbre(punto.incertidumbre());
            if (u == null) {
                algunNumeroIlegible = true;
                continue;
            }
            if (quizaMiles(punto.incertidumbre())) {
                algunMilesPosible = true;
            }
            // Comparados en la unidad base cuando la unidad se convierte; si no, todos son de la misma unidad.
            BigDecimal enBase = unidad != null && unidad.convertible() ? u.multiply(unidad.factorConversion()) : u;
            if (mayorEnBase == null || enBase.compareTo(mayorEnBase) > 0) {
                mayorEnBase = enBase;
                mayor = u;
                elegido = punto;
                unidadElegida = unidad;
            }
        }

        List<String> notas = new ArrayList<>();
        if (elegido == null) {
            notas.add(algunaRelativa && !algunNumeroIlegible ? NOTA_RELATIVA : NOTA_SIN_NUMERO);
        } else {
            if (algunaRelativa) {
                notas.add(NOTA_ALGUNAS_RELATIVAS);
            }
            if (algunNumeroIlegible) {
                notas.add(NOTA_ALGUNO_ILEGIBLE);
            }
        }
        if (algunMilesPosible) {
            notas.add(NOTA_MILES);
        }
        if (kDistintos) {
            notas.add(NOTA_K_DISTINTOS);
        }
        if (unidadDistinta != null) {
            notas.add(unidadDistinta);
        }
        dudoso = dudoso || !notas.isEmpty();

        Point referencia = elegido != null ? elegido : grupo.getFirst();
        UnitOption unidadDeReferencia = elegido != null ? unidadElegida
                : porId.get(idDeLaUnidad(referencia.unidad(), unidades));
        String unidadLeida = textoLeido(referencia.unidadComoAparece(),
                unidadDeReferencia == null ? "?" : unidadDeReferencia.simbolo());
        BigDecimal k = elegido == null ? null : factor(elegido.factorCobertura());
        Integer pagina = pagina(referencia.pagina(), paginas);
        String punto = textoLeido(referencia.punto(), null);

        // Sin un número que convertir, una sola fila, en la unidad leída.
        List<UnitOption> destinos = mayor == null
                ? java.util.Collections.singletonList(unidadDeReferencia)
                : destinos(unidadDeReferencia, unidades, unidadesEnUso);
        List<CertificateProposal.Uncertainty> filas = new ArrayList<>();
        for (UnitOption destino : destinos) {
            List<String> notasDeLaFila = new ArrayList<>(notas);
            boolean filaDudosa = dudoso;
            BigDecimal valor = mayor;

            if (mayor != null && destino != null && !destino.id().equals(unidadDeReferencia.id())) {
                // Con la unidad desde la que de verdad se convirtió, no con la escrita: si no coinciden, la nota lo
                // dice aparte y la fila sale dudosa.
                String desde = "Convertida desde " + conComa(mayor) + " " + unidadDeReferencia.simbolo();
                valor = UnitConverter.convert(mayor, unidadDeReferencia.magnitudId(),
                        unidadDeReferencia.factorConversion(), destino.magnitudId(), destino.factorConversion())
                        .orElse(null);
                if (valor != null && Math.max(valor.stripTrailingZeros().scale(), 0) > 6) {
                    valor = valor.setScale(6, RoundingMode.UP);
                    filaDudosa = true;
                    desde += ", redondeada hacia arriba";
                }
                if (valor != null && !cabe(valor, 6, 8)) {
                    valor = null;
                    filaDudosa = true;
                    desde += ": el número no cabe";
                }
                notasDeLaFila.add(desde);
            }

            filas.add(new CertificateProposal.Uncertainty(destino == null ? null : destino.id(), unidadLeida, valor,
                    k, pagina, punto, grupo.size(), filaDudosa,
                    notasDeLaFila.isEmpty() ? null : String.join(". ", notasDeLaFila)));
        }

        return filas;
    }

    /**
     * Las unidades a las que se propone la U de un grupo (V78, C2): las que usa el patrón de esa magnitud y con factor,
     * de la menor a la mayor; si no usa ninguna, o la leída no se convierte, la leída. Una lista con un nulo si no se
     * reconoció la unidad.
     */
    private static List<UnitOption> destinos(UnitOption leida, List<UnitOption> unidades, Set<UUID> unidadesEnUso) {
        if (leida == null || !leida.convertible()) {
            return java.util.Collections.singletonList(leida);
        }

        List<UnitOption> enUso = unidades.stream()
                .filter(u -> unidadesEnUso.contains(u.id()))
                .filter(UnitOption::convertible)
                .filter(u -> u.magnitudId().equals(leida.magnitudId()))
                .sorted(java.util.Comparator.comparing(UnitOption::factorConversion)
                        .thenComparing(UnitOption::simbolo))
                .toList();

        return enUso.isEmpty() ? List.of(leida) : enUso;
    }

    /**
     * Si la unidad escrita en el certificado es la unidad del catálogo que se eligió, sin mirar mayúsculas, espacios,
     * «º» por «°» ni la palabra de la magnitud pegada al final —«%HR», «% Hr» y «%hr» son «%»—. Sin unidad escrita no
     * hay nada que comparar.
     */
    static boolean coincideLaEscrita(String simbolo, String escrita) {
        String limpia = limpio(escrita);
        if (limpia == null) {
            return true;
        }

        String a = normalizadaComoUnidad(simbolo);
        String b = normalizadaComoUnidad(limpia);
        return a.equals(b) || sinMagnitudAlFinal(a).equals(sinMagnitudAlFinal(b));
    }

    private static String normalizadaComoUnidad(String unidad) {
        return unidad.replace('º', '°').replace('˚', '°').replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private static String sinMagnitudAlFinal(String unidad) {
        return unidad.startsWith("%") ? unidad.replaceFirst("^%(hr|rh)$", "%") : unidad;
    }

    /** Como se escribe en un certificado: con coma decimal y sin ceros de más. */
    private static String conComa(BigDecimal valor) {
        BigDecimal limpio = valor.stripTrailingZeros();
        return (limpio.scale() < 0 ? limpio.setScale(0) : limpio).toPlainString().replace('.', ',');
    }

    /**
     * «1,234» o «1.234»: un solo separador seguido de exactamente tres cifras y una parte entera que no es cero. Se lee
     * como decimal, pero puede ser un separador de miles —1234—: se propone marcado para revisar.
     */
    static boolean quizaMiles(String texto) {
        String limpio = limpio(texto);
        return limpio != null && MILES.matcher(limpio).matches();
    }

    private static String textoLeido(String valor, String siFalta) {
        String limpio = limpio(valor);
        if (limpio == null || limpio.codePointCount(0, limpio.length()) > LARGO_TEXTO_LEIDO) {
            return siFalta;
        }

        return limpio;
    }

    /** Una U: mayor que cero, de escala razonable y que quepa en {@code numeric(14,6)}. */
    static BigDecimal incertidumbre(String texto) {
        BigDecimal valor = numero(texto);
        if (valor == null || valor.signum() <= 0) {
            return null;
        }

        return cabe(valor, 6, 8) ? valor : null;
    }

    /** Un factor de cobertura: desde 1, y que quepa en {@code numeric(4,2)}. */
    static BigDecimal factor(String texto) {
        BigDecimal valor = numero(texto);
        if (valor == null || valor.compareTo(BigDecimal.ONE) < 0) {
            return null;
        }

        return cabe(valor, 2, 2) ? valor : null;
    }

    private static boolean cabe(BigDecimal valor, int decimales, int enteros) {
        BigDecimal sinCeros = valor.stripTrailingZeros();
        int escala = Math.max(sinCeros.scale(), 0);

        return escala <= decimales && sinCeros.precision() - sinCeros.scale() <= enteros;
    }

    /** Con punto decimal; una coma sola se acepta como decimal. Nada más largo de lo que tiene sentido. */
    private static BigDecimal numero(String texto) {
        String limpio = limpio(texto);
        if (limpio == null || limpio.length() > LARGO_NUMERO) {
            return null;
        }
        if (limpio.indexOf('.') < 0 && limpio.chars().filter(c -> c == ',').count() == 1) {
            limpio = limpio.replace(',', '.');
        }

        try {
            BigDecimal valor = new BigDecimal(limpio);
            return SaneDecimal.isSane(valor) ? valor : null;
        } catch (NumberFormatException noEsUnNumero) {
            return null;
        }
    }
}

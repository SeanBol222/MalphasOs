package com.malphasos.malphasos.equipment.infrastructure.output.certificate;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObject;
import org.apache.pdfbox.cos.COSObjectKey;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdfparser.PDFParser;

/**
 * Mide los flujos de objetos que PDFBox <b>mismo</b> va a usar, antes de que lea ninguno (V77): los contenedores a los
 * que apuntan las entradas comprimidas de su propia tabla de referencias, por su cadena de filtros, con el mismo
 * contador y el mismo tope que {@link ObjectStreamInflationBound}. Decide por esa tabla, nunca por el {@code /Type}
 * del flujo, de modo que no importa cómo esté escrito el archivo: lo que PDFBox va a inflar es lo que se mide.
 *
 * <p><b>Por qué antes de {@code Loader.loadPDF} y no después</b>: abrir el documento no se queda en la tabla. PDFBox
 * comprueba el árbol de páginas al abrirlo y eso lee los objetos comprimidos de las páginas, que infla su flujo de
 * objetos entero en memoria (medido: 307 MB asignados al abrir un PDF con un flujo de objetos de 256 MB). Así que se
 * usa el analizador de PDFBox parado justo después de leer las referencias cruzadas y el tráiler y de preparar el
 * descifrado: hasta ahí no infla ningún flujo de objetos, salvo el que su reparación lee cuando la tabla está rota, que
 * es lo que mide la primera línea.
 *
 * <p>Los datos se leen con {@link COSStream#createRawInputStream()}: descifrados, sin decodificar. Leer un contenedor
 * lee también su {@code /Length} y su {@code /Filter}, y si alguno es un objeto comprimido PDFBox infla el contenedor
 * donde vive: por eso un contenedor se lee solo cuando los contenedores de los que depende ya se midieron, y si
 * dependen unos de otros en círculo, el archivo no se abre.
 */
final class CrossReferenceReader extends PDFParser {

    private final byte[] pdf;

    private CrossReferenceReader(byte[] pdf) throws IOException {
        super(new RandomAccessReadBuffer(pdf));
        this.pdf = pdf;
    }

    /**
     * Lee la tabla de referencias del PDF con PDFBox y mide sus flujos de objetos.
     *
     * @throws ObjectStreamInflationBound.NoSeAbre si pasan del tope o si alguno no se puede medir
     * @throws IOException si PDFBox no lo puede leer, o pide contraseña para abrirse
     */
    static void medir(byte[] pdf, long maximo) throws IOException, ObjectStreamInflationBound.NoSeAbre {
        CrossReferenceReader lector = new CrossReferenceReader(pdf);
        try {
            lector.medirContenedores(maximo);
        } finally {
            if (lector.document != null) {
                lector.document.close();
            }
        }
    }

    private void medirContenedores(long maximo) throws IOException, ObjectStreamInflationBound.NoSeAbre {
        if (!parsePDFHeader() && !parseFDFHeader()) {
            throw new IOException("sin cabecera de PDF");
        }
        retrieveTrailer();
        prepareDecryption();
        Map<COSObjectKey, Long> tabla = document.getXrefTable();

        Set<Long> pendientes = new TreeSet<>();
        for (Long donde : tabla.values()) {
            if (donde != null && donde < 0) {
                pendientes.add(-donde);
            }
        }

        Set<Long> medidos = new TreeSet<>();
        long total = 0;
        while (!pendientes.isEmpty()) {
            boolean avanzo = false;
            for (Long contenedor : List.copyOf(pendientes)) {
                if (!medidos.containsAll(dependencias(tabla, contenedor))) {
                    continue;
                }
                total += medirUno(contenedor, maximo - total);
                if (total > maximo) {
                    throw new ObjectStreamInflationBound.NoSeAbre(
                            "los flujos de objetos se inflan por encima del tope");
                }
                pendientes.remove(contenedor);
                medidos.add(contenedor);
                avanzo = true;
            }
            if (!avanzo) {
                throw new ObjectStreamInflationBound.NoSeAbre("flujos de objetos que dependen unos de otros");
            }
        }
    }

    /**
     * Los contenedores que PDFBox infla para leer este: el suyo, si él mismo está comprimido, y los de su
     * {@code /Length} y su {@code /Filter}, si son objetos comprimidos.
     */
    private Set<Long> dependencias(Map<COSObjectKey, Long> tabla, long contenedor)
            throws ObjectStreamInflationBound.NoSeAbre {
        Long donde = tabla.get(new COSObjectKey(contenedor, 0));
        if (donde == null || donde == 0) {
            throw new ObjectStreamInflationBound.NoSeAbre("un flujo de objetos que no está en la tabla");
        }
        Set<Long> dependencias = new TreeSet<>();
        if (donde < 0) {
            dependencias.add(-donde);
            return dependencias;
        }
        for (long numero : ObjectStreamInflationBound.referenciasDeLargoYFiltros(pdf, donde, contenedor)) {
            for (Map.Entry<COSObjectKey, Long> entrada : tabla.entrySet()) {
                if (entrada.getKey().getNumber() == numero && entrada.getValue() != null && entrada.getValue() < 0) {
                    dependencias.add(-entrada.getValue());
                }
            }
        }
        return dependencias;
    }

    private long medirUno(long contenedor, long quedan) throws IOException, ObjectStreamInflationBound.NoSeAbre {
        COSBase objeto = document.getObjectFromPool(new COSObjectKey(contenedor, 0)).getObject();
        if (!(objeto instanceof COSStream flujo)) {
            // PDFBox no lo va a leer como flujo de objetos: no infla nada.
            return 0;
        }
        try (InputStream crudo = flujo.createRawInputStream()) {
            return ObjectStreamInflationBound.contar(crudo, nombres(flujo.getFilters()), quedan);
        }
    }

    private static List<String> nombres(COSBase filtros) throws ObjectStreamInflationBound.NoSeAbre {
        List<String> nombres = new ArrayList<>();
        if (filtros == null) {
            return nombres;
        }
        if (filtros instanceof COSName nombre) {
            nombres.add(nombre.getName());
            return nombres;
        }
        if (filtros instanceof COSArray lista) {
            for (COSBase elemento : lista) {
                COSBase directo = elemento instanceof COSObject indirecto ? indirecto.getObject() : elemento;
                if (!(directo instanceof COSName nombre)) {
                    throw new ObjectStreamInflationBound.NoSeAbre("una cadena de filtros que no se deja leer");
                }
                nombres.add(nombre.getName());
            }
            return nombres;
        }
        throw new ObjectStreamInflationBound.NoSeAbre("una cadena de filtros que no se deja leer");
    }
}

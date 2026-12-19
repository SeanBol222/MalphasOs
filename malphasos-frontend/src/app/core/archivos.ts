/** Los números de un tamaño, como se escriben aquí: «1.023», «8,4». */
const NUMERO = new Intl.NumberFormat('es-CO', { maximumFractionDigits: 1 });

/**
 * El tamaño de un archivo, para decirlo en pantalla: «8,4 MB», «512 KB», «900 B». Lo usan Importar datos
 * (2026-12-18) y el certificado de un patrón (2026-12-19), y vive aquí para que ninguna de las dos
 * pantallas cargue la otra.
 */
export function tamanoDeArchivo(bytes: number): string {
  if (bytes < 1024) {
    return `${NUMERO.format(bytes)} B`;
  }
  // Se decide la unidad por lo que se va a escribir, ya redondeado: 1.048.575 bytes son «1 MB» y no
  // «1.024 KB».
  const kilobytes = Math.round((bytes / 1024) * 10) / 10;
  if (kilobytes < 1024) {
    return `${NUMERO.format(kilobytes)} KB`;
  }

  return `${NUMERO.format(bytes / (1024 * 1024))} MB`;
}

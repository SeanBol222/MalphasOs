/**
 * Los números de una calibración en pantalla: con coma decimal, como se escriben en Colombia, y sin que
 * la pantalla haga ninguna cuenta con ellos (decidido por el usuario el 2026-12-11: no se enseña un número
 * distinto del que se firma).
 *
 * <p><b>Lo que se escribe se lee aquí antes de mandarlo.</b> El servidor rechaza con un 400 todo decimal
 * con más de 18 cifras de escala ({@code @SaneScale}), y además el número viaja en JSON como un
 * {@code number} de JavaScript, que solo guarda 15 cifras exactas: «20,123456789012345678» llegaría
 * redondeado sin que nadie lo viera. Se rechaza antes, con un mensaje, lo que pase de 15 cifras; con eso
 * la escala nunca llega a 18. Una lectura real lleva cuatro o cinco.
 */

/** Lo que dice una casilla: su valor, o por qué no es un número. Vacía es {@code null} sin error. */
export interface NumeroLeido {
  readonly valor: number | null;
  readonly error: string | null;
}

/** Cuántas cifras guarda exactas un número de JavaScript, y por tanto cuántas se dejan escribir. */
export const CIFRAS_MAXIMAS = 15;

const FORMA = /^-?\d+(\.\d+)?$/;

/**
 * Lee lo que se escribió en una casilla: «19,7», «19.7», «-0,5» o «−0,5». Sin separador de miles ni
 * exponente: «1.234,5» es ambiguo y «1e3» no lo escribe nadie que esté leyendo un equipo.
 */
export function leerNumero(texto: string | null | undefined): NumeroLeido {
  const limpio = (texto ?? '').trim().replace(/\s+/g, '');

  if (!limpio) {
    return { valor: null, error: null };
  }

  const normal = limpio.replace('−', '-').replace(',', '.');
  if (!FORMA.test(normal)) {
    return { valor: null, error: 'Escriba un número, con coma decimal: 19,7' };
  }
  if (normal.replace(/[^\d]/g, '').length > CIFRAS_MAXIMAS) {
    return { valor: null, error: `Demasiadas cifras: hasta ${CIFRAS_MAXIMAS}` };
  }

  return { valor: Number(normal), error: null };
}

const PARA_CASILLA = new Intl.NumberFormat('es-CO', {
  useGrouping: false,
  maximumFractionDigits: 20,
});

/**
 * Un número del servidor para ponerlo en una casilla: «19,7». Vacío si no hay. Con {@code minimo}, al menos
 * esos decimales —los de la resolución del equipo—, sin quitarle ninguno de los que tenga.
 */
export function enCasilla(valor: number | null | undefined, minimo = 0): string {
  if (valor === null || valor === undefined) {
    return '';
  }

  return minimo
    ? new Intl.NumberFormat('es-CO', {
        useGrouping: false,
        minimumFractionDigits: Math.min(minimo, 20),
        maximumFractionDigits: 20,
      }).format(valor)
    : PARA_CASILLA.format(valor);
}

/**
 * Cuántos decimales tiene la resolución del equipo: 0,1 tiene uno, 0,05 dos, 1 ninguno. Es con cuántos se
 * escriben sus lecturas —una báscula de 0,1 kg marca «60,0», no «60»—, y se cuentan en el número que dice la
 * resolución, no se deducen de ningún resultado. Cero si no hay resolución.
 */
export function decimalesDeLaResolucion(resolucion: number | null | undefined): number {
  if (!resolucion || !Number.isFinite(resolucion) || resolucion <= 0) {
    return 0;
  }
  const [mantisa, exponente] = resolucion.toString().split('e-');
  const decimales = (mantisa.split('.')[1] ?? '').length;

  return exponente ? decimales + Number(exponente) : decimales;
}

/** Un número para leerlo, con la coma y el signo menos tipográfico: «0,3», «−0,5». «—» si no hay. */
export function conComa(valor: number | null | undefined): string {
  if (valor === null || valor === undefined) {
    return '—';
  }

  // Con el valor absoluto, un cero negativo —que JSON sí trae— no se escribe «−0».
  return `${valor < 0 ? '−' : ''}${enCasilla(Math.abs(valor))}`;
}

/**
 * Un valor de la plantilla o una referencia para leerlo —el nominal, la carga—, con al menos los decimales de la
 * resolución y el menos tipográfico: «60,0», «−20,0». «—» si no hay.
 */
export function conResolucion(valor: number | null | undefined, minimo: number): string {
  return valor === null || valor === undefined ? '—' : enCasilla(valor, minimo).replace('-', '−');
}

/**
 * Un número que el servidor manda ya impreso —la U, la media, el error, la desviación del informe—: su texto
 * exacto, con la coma en lugar del punto y el menos tipográfico en lugar del guion ASCII que trae —una media de
 * un congelador, «-20.48», es «−20,48», como en el informe—. Sus cifras son las que se firman, y aquí no se
 * redondea ni se rellena nada (decidido por el usuario el 2026-12-11). «—» si no hay.
 */
export function impreso(texto: string | null | undefined): string {
  return texto === null || texto === undefined || texto === ''
    ? '—'
    : texto.replace('.', ',').replace(/^-/, '−');
}

/**
 * Un error impreso, con su signo siempre a la vista: «+0,9», «−0,4», «0,0». Solo se pone delante el signo —el
 * más que JSON no trae, y el menos tipográfico en vez del guion—; las cifras son las del servidor.
 */
export function conSigno(texto: string | null | undefined): string {
  const conComa = impreso(texto);
  // Un cero no lleva signo —el servidor ya lo manda sin él—, y un negativo trae ya su menos tipográfico.
  if (conComa === '—' || conComa.startsWith('−')) {
    return conComa;
  }

  return /[1-9]/.test(conComa) ? `+${conComa}` : conComa;
}

/**
 * Lo que se pega desde una hoja de cálculo, en filas y columnas: una fila por renglón y una celda por
 * tabulador. Solo se quitan los renglones en blanco del final —la hoja de cálculo termina lo copiado con un
 * salto—: uno en blanco en medio es una toma que no se anotó, y quitarlo correría las de debajo a la suya. Las
 * celdas no se leen aquí: cada una va a su casilla tal cual, y es la casilla la que dice si no es un número.
 */
export function bloquePegado(texto: string | null | undefined): string[][] {
  const renglones = (texto ?? '').split(/\r?\n/);
  while (renglones.length && renglones[renglones.length - 1].trim() === '') {
    renglones.pop();
  }

  return renglones.map((renglon) => renglon.split('\t').map((celda) => celda.trim()));
}

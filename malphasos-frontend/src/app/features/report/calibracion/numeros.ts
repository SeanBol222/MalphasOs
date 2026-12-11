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

/** Un número del servidor para ponerlo en una casilla: «19,7». Vacío si no hay. */
export function enCasilla(valor: number | null | undefined): string {
  return valor === null || valor === undefined ? '' : PARA_CASILLA.format(valor);
}

/**
 * Un número para leerlo, con la coma y el signo menos tipográfico; con {@code decimales}, exactamente
 * esos. «—» si no hay.
 */
export function conComa(valor: number | null | undefined, decimales?: number): string {
  if (valor === null || valor === undefined) {
    return '—';
  }

  const texto = new Intl.NumberFormat('es-CO', {
    useGrouping: false,
    minimumFractionDigits: decimales ?? 0,
    maximumFractionDigits: decimales ?? 20,
  }).format(Math.abs(valor));

  return (valor < 0 && Number(texto.replace(',', '.')) !== 0 ? '−' : '') + texto;
}

/**
 * Un número que el servidor manda ya impreso —la U, la media, el error, la desviación del informe—: su texto
 * exacto, con la coma en lugar del punto y nada más. Sus cifras son las que se firman, y aquí no se redondea ni
 * se rellena nada (decidido por el usuario el 2026-12-11). «—» si no hay.
 */
export function impreso(texto: string | null | undefined): string {
  return texto === null || texto === undefined || texto === '' ? '—' : texto.replace('.', ',');
}

/**
 * Un error impreso, con su signo siempre a la vista: «+0,9», «−0,4», «0,0». Solo se pone delante el signo —el
 * más que JSON no trae, y el menos tipográfico en vez del guion—; las cifras son las del servidor.
 */
export function conSigno(texto: string | null | undefined): string {
  const conComa = impreso(texto);
  if (conComa === '—') {
    return conComa;
  }
  if (conComa.startsWith('-')) {
    return `−${conComa.slice(1)}`;
  }

  return /[1-9]/.test(conComa) ? `+${conComa}` : conComa;
}

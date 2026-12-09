/**
 * La sigla que le corresponde a una razón social, para avisarla al dar de alta un cliente (2026-12-06).
 *
 * <p><b>Es la tercera copia de la regla</b>: la de verdad es {@code ClientAcronym.base} en el backend, y
 * tiene una gemela en SQL, {@code sigla_base}. Esta solo anticipa lo que el servidor pondrá, y la prueba
 * usa los mismos casos que la de Java para que no se aparten. El desempate con un número —«CNO2» si ya
 * la tiene otro cliente— lo decide el servidor, que sabe qué siglas existen, y la pantalla lo dice.
 */
const FORMAS_JURIDICAS = new Set(['SAS', 'SA', 'LTDA', 'EU', 'SCA', 'SENC', 'S', 'C']);
const PALABRAS_VACIAS = new Set(['DE', 'DEL', 'LA', 'LAS', 'LOS', 'EL', 'Y', 'E', 'EN']);

export function siglaBase(razonSocial: string): string {
  const palabras = palabrasSignificativas(razonSocial);
  let sigla = '';

  for (const palabra of palabras) {
    if (sigla.length === 6) break;
    sigla += palabra[0];
  }

  if (sigla.length < 3 && palabras.length) {
    const ultima = palabras[palabras.length - 1];
    for (let i = 1; i < ultima.length && sigla.length < 3; i++) {
      sigla += ultima[i];
    }
  }

  if (!sigla || !/[A-Z]/.test(sigla[0])) {
    sigla = 'C' + sigla;
  }
  while (sigla.length < 3) {
    sigla += 'C';
  }

  return sigla.slice(0, 6);
}

function palabrasSignificativas(razonSocial: string): string[] {
  const texto = (razonSocial ?? '')
    .normalize('NFD')
    .replace(/\p{M}/gu, '')
    .toUpperCase()
    .replaceAll('.', '')
    .replace(/[^A-Z0-9]+/g, ' ')
    .trim();
  const todas = texto ? texto.split(' ') : [];
  const palabras = todas.filter((p) => !FORMAS_JURIDICAS.has(p) && !PALABRAS_VACIAS.has(p));

  // Solo formas jurídicas o palabras vacías: se usan tal cual, para no inventar una sigla de la nada.
  return palabras.length || !texto ? palabras : todas;
}

/**
 * Si unas siglas son las de esa base, con o sin desempate: «CDN» y «CDN2» vienen de «CDN»; «CDNX», no.
 * Copia de {@code ClientAcronym.vieneDe}: la edición la usa para avisar de que las siglas cambiarán al
 * guardar, lo mismo que el servidor decide (2026-12-09).
 */
export function vieneDe(sigla: string | undefined, base: string): boolean {
  if (!sigla) return false;
  if (sigla === base) return true;

  for (let corte = sigla.length - 1; corte > 0 && /\d/.test(sigla[corte]); corte--) {
    const numero = Number(sigla.slice(corte));
    if (numero >= 2 && conDesempate(base, numero) === sigla) return true;
  }

  return false;
}

function conDesempate(base: string, numero: number): string {
  if (numero <= 1) return base;
  const sufijo = String(numero);
  const espacio = 6 - sufijo.length;

  return (base.length > espacio ? base.slice(0, espacio) : base) + sufijo;
}

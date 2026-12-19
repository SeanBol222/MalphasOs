/**
 * Convertir una incertidumbre entre unidades de una misma magnitud (2026-12-19, decisiones E2 y E4 del
 * diseño): un certificado de masas declara la U en mg y el patrón se usa en g o en kg.
 *
 * <p>La cuenta es exacta, en enteros escalados (BigInt) y no en coma flotante: 0,1 + 0,2 no es 0,3 en
 * un double, y una U es lo que se firma. Lo que no cabe en seis decimales se redondea hacia arriba: una
 * incertidumbre más chica que la verdadera es la que no se puede declarar.
 */

/** Una unidad que se puede convertir: su magnitud y cuánto vale en la unidad base de esa magnitud. */
export interface UnidadConvertible {
  readonly codigoMagnitud?: string;
  readonly factorConversion?: number | null;
}

/** Los decimales con que se guarda una U: los de numeric(14,6). */
const DECIMALES = 6;

/** Si de una se puede pasar a la otra: la misma magnitud, y las dos con factor. */
export function sonConvertibles(
  origen: UnidadConvertible | undefined,
  destino: UnidadConvertible | undefined,
): boolean {
  return (
    !!origen?.codigoMagnitud &&
    origen.codigoMagnitud === destino?.codigoMagnitud &&
    !!origen.factorConversion &&
    !!destino.factorConversion
  );
}

/** Un decimal escrito —«17», «0,017», «0.5»— como entero y su escala; nulo si no es un número sin signo. */
function escalado(texto: string): { entero: bigint; escala: number } | null {
  const partes = /^(\d+)(?:[.,](\d+))?$/.exec(texto.trim());
  if (!partes) {
    return null;
  }
  const decimales = partes[2] ?? '';

  return { entero: BigInt(partes[1] + decimales), escala: decimales.length };
}

/**
 * Un factor, que llega como número de JSON —133.322387415—, como entero y su escala, leído de su texto
 * decimal más corto: el que escribió el servidor, sin los dígitos del binario de por medio. toFixed(12)
 * los cambiaba en factores de quince cifras, como 9077.98267254417, que salía 9077.982672544171. Admite
 * el exponente con que JavaScript escribe los muy chicos o muy grandes («1e-7»).
 */
function escaladoDeNumero(numero: number): { entero: bigint; escala: number } {
  const [mantisa, exponente = '0'] = String(numero).toLowerCase().split('e');
  const base = escalado(mantisa)!;
  const desplazamiento = Number(exponente);

  return desplazamiento >= base.escala
    ? { entero: base.entero * 10n ** BigInt(desplazamiento - base.escala), escala: 0 }
    : { entero: base.entero, escala: base.escala - desplazamiento };
}

/**
 * {@code texto} en la unidad de {@code factorOrigen}, pasado a la de {@code factorDestino}: valor × origen ÷
 * destino, con seis decimales como mucho, redondeando hacia arriba, y con coma. Nulo si {@code texto} no es
 * un número.
 */
export function convertirDecimal(
  texto: string,
  factorOrigen: number,
  factorDestino: number,
): { texto: string; redondeada: boolean } | null {
  const valor = escalado(texto);
  if (!valor || !(factorOrigen > 0) || !(factorDestino > 0)) {
    return null;
  }
  const origen = escaladoDeNumero(factorOrigen);
  const destino = escaladoDeNumero(factorDestino);
  // (valor / 10^a) × (origen / 10^b) ÷ (destino / 10^c), llevado a millonésimas.
  const numerador = valor.entero * origen.entero * 10n ** BigInt(DECIMALES + destino.escala);
  const denominador = 10n ** BigInt(valor.escala + origen.escala) * destino.entero;
  const cociente = numerador / denominador;
  const redondeada = numerador % denominador !== 0n;
  const millonesimas = redondeada ? cociente + 1n : cociente;

  return { texto: aTexto(millonesimas), redondeada };
}

/** «0,017» de 17000 millonésimas: sin ceros de más a la derecha. */
function aTexto(millonesimas: bigint): string {
  const digitos = millonesimas.toString().padStart(DECIMALES + 1, '0');
  const entera = digitos.slice(0, -DECIMALES);
  const decimal = digitos.slice(-DECIMALES).replace(/0+$/, '');

  return decimal ? `${entera},${decimal}` : entera;
}

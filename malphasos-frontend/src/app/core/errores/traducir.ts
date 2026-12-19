import { HttpErrorResponse } from '@angular/common/http';
import {
  CATALOGO_CLIENT,
  CATALOGO_COMPANY,
  CATALOGO_EQUIPMENT,
  CATALOGO_LOCATION,
  CATALOGO_PERSON,
  CATALOGO_SERVICE_REPORT,
  CATALOGO_WORK_ORDER,
  MENSAJE_DE_RESPALDO,
} from './catalogos';

/** La forma en que todos los modulos del backend devuelven un error. */
interface ErrorDelApi {
  readonly code?: string;
  readonly details?: readonly string[];
}

/**
 * Convierte un fallo de HTTP en una frase.
 *
 * <p>Prioriza el codigo del catalogo sobre el mensaje del servidor a proposito: el mensaje viene en
 * ingles y describe el fallo para quien programa —"Invalid client data"—, no para quien rellena un
 * formulario.
 *
 * <p>Un fallo sin codigo tampoco se queda mudo: puede ser la red, un 500 o un proxy por medio, y en
 * todos esos casos hay que decir algo. Devolver la cadena vacia dejaria una pantalla que falla sin
 * explicar nada.
 */
export function traducirError(fallo: unknown): string {
  if (!(fallo instanceof HttpErrorResponse)) {
    return MENSAJE_DE_RESPALDO;
  }

  const codigo = (fallo.error as ErrorDelApi | null)?.code;

  return (
    (codigo &&
      (CATALOGO_CLIENT[codigo] ??
        CATALOGO_LOCATION[codigo] ??
        CATALOGO_EQUIPMENT[codigo] ??
        CATALOGO_WORK_ORDER[codigo] ??
        CATALOGO_SERVICE_REPORT[codigo] ??
        CATALOGO_PERSON[codigo] ??
        CATALOGO_COMPANY[codigo])) ||
    MENSAJE_DE_RESPALDO
  );
}

/**
 * Los detalles que el backend adjunta, si los hay.
 *
 * <p>Traen la causa concreta —que campo, que valor— y sirven para el bloque de detalle de un
 * formulario. Van aparte del mensaje porque el mensaje tiene que valer por si solo.
 */
export function detallesDe(fallo: unknown): readonly string[] {
  if (!(fallo instanceof HttpErrorResponse)) {
    return [];
  }

  return (fallo.error as ErrorDelApi | null)?.details ?? [];
}

/**
 * El código de error del API de un fallo de HTTP —{@code ERR_CLIENT_012}—, o la cadena vacía si no es un
 * fallo del API o no trae código (la red, un proxy).
 */
export function codigoDe(fallo: unknown): string {
  return fallo instanceof HttpErrorResponse
    ? ((fallo.error as ErrorDelApi | null)?.code ?? '')
    : '';
}

/**
 * Las respuestas con que el servidor dice que no a lo mandado después de leerlo: datos inválidos, algo que no
 * existe, una regla que no se cumple. Gemela de la de la captura de la calibración.
 */
const DECISIONES_DEL_SERVIDOR: readonly number[] = [400, 404, 409, 422];

/**
 * Si el servidor recibió lo mandado y decidió que no: solo entonces se puede afirmar que no hizo nada. Sin
 * red (estado 0), con un 408, un 429 o un 5xx —también los de un proxy— no se sabe si llegó a hacerlo.
 */
export function rechazadoPorElServidor(fallo: unknown): boolean {
  return fallo instanceof HttpErrorResponse && DECISIONES_DEL_SERVIDOR.includes(fallo.status);
}

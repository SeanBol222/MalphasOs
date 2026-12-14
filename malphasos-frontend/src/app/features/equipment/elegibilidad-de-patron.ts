import { Incertidumbre, Patron } from '../../core/api/tipos';

/** Por qué un patrón no llega a un parámetro de calibración; nulo si llega. */
export type MotivoDeNoLlegada = 'RETIRADO' | 'VENCIDO' | 'SIN_U' | null;

/** Lo que el catálogo dice de un patrón para calibrar en una unidad. */
export interface LlegadaDelPatron {
  /** La U que su certificado declara en esa unidad, llegue o no: se enseña aunque esté vencido. */
  readonly incertidumbre?: Incertidumbre;
  readonly motivo: MotivoDeNoLlegada;
}

/**
 * Si un patrón llega a un parámetro de calibración de esa unidad: activo, con el certificado vigente hoy y
 * con su U declarada en la unidad del parámetro. Es la regla del servidor
 * ({@code ReferenceStandard.incertidumbreParaCalibrarEl}), la que decide qué patrones copia la orden a los
 * reportes y cuáles admite un parámetro.
 *
 * <p>Vive aquí una sola vez (2026-12-14) porque la usan dos pantallas —la ventana de patrones de la captura
 * y los patrones de una orden de calibración—, y copiarla las haría divergir.
 *
 * <p>Los motivos van en este orden: retirado, vencido, sin U. <b>Un certificado sin fecha cuenta como
 * vencido</b>, igual que en el servidor, y uno que vence hoy sigue vigente.
 *
 * @param hoyIso «2026-12-14», en la zona de quien mira (ver {@code fechaIso})
 */
export function llegadaDelPatron(
  patron: Patron,
  idUnidad: string | undefined,
  hoyIso: string,
): LlegadaDelPatron {
  const incertidumbre = patron.incertidumbres?.find((u) => u.idUnidad === idUnidad);
  const vence = patron.vencimientoCertificado;

  let motivo: MotivoDeNoLlegada = null;
  if (!patron.estadoActivo) {
    motivo = 'RETIRADO';
  } else if (!vence || vence < hoyIso) {
    motivo = 'VENCIDO';
  } else if (!incertidumbre) {
    motivo = 'SIN_U';
  }

  return incertidumbre ? { incertidumbre, motivo } : { motivo };
}

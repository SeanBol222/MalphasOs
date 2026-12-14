import { TipoDeEquipo } from '../../../core/api/tipos';

/**
 * Si un tipo de equipo de la orden pide patrones (2026-11-22, pedido por el usuario): solo los que el
 * catálogo declara con alguna verificación metrológica. Un agitador vórtex o un analizador que no se
 * verifican no tienen contra qué medirse, y ofrecerles patrones solo alarga la lista.
 *
 * <p>Uno sin verificación que aun así lleve patrones elegidos —se le quitaron después— sigue saliendo,
 * para poder quitárselos. Y uno que el catálogo no trae no se da por no verificable: no se sabe.
 *
 * <p>Y desde el 2026-12-14 también uno que se calibra en la orden: el servidor manda los parámetros de su
 * plantilla solo en una orden de calibración cuyo tipo la tiene declarada, y con ellos pide patrones
 * aunque no tenga ninguna verificación.
 */
export function pidePatrones(
  tipo: TipoDeEquipo | undefined,
  elegidos: readonly string[] | undefined,
  parametros?: readonly unknown[],
): boolean {
  return !tipo || !!tipo.verificaciones?.length || !!elegidos?.length || !!parametros?.length;
}

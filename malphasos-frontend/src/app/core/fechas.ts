import { InjectionToken } from '@angular/core';

/**
 * Fechas de calendario en la zona de quien mira, sin pasar por Greenwich.
 *
 * <p>La hoja de vida ya cayo dos veces en lo mismo: {@code toISOString()} da la fecha de Greenwich, y
 * en Bogota desde las siete de la noche es manana; y construir un {@code Date} desde «2026-10-06» lo
 * interpreta como medianoche de Greenwich, que en Bogota es el dia anterior. Aqui todo se construye
 * con el constructor local y se escribe a mano.
 */

/**
 * El dia de hoy, inyectable para que las pruebas lo fijen. Una agenda que depende del reloj sin poder
 * fijarlo solo se puede probar el dia en que se escribio la prueba.
 */
export const HOY = new InjectionToken<() => Date>('HOY', {
  providedIn: 'root',
  factory: () => () => new Date(),
});

/** «2026-10-06», en la zona local. */
export function fechaIso(fecha: Date): string {
  const mes = String(fecha.getMonth() + 1).padStart(2, '0');
  const dia = String(fecha.getDate()).padStart(2, '0');

  return `${fecha.getFullYear()}-${mes}-${dia}`;
}

/** El dia de «2026-10-06», a medianoche local y no de Greenwich. */
export function desdeIso(iso: string): Date {
  const [anio, mes, dia] = iso.split('-').map(Number);

  return new Date(anio!, mes! - 1, dia!);
}

export function sumarDias(fecha: Date, dias: number): Date {
  return new Date(fecha.getFullYear(), fecha.getMonth(), fecha.getDate() + dias);
}

/** El lunes de la semana de esa fecha: en Colombia la semana empieza en lunes. */
export function lunesDe(fecha: Date): Date {
  // getDay() da 0 para el domingo: se lleva al final de la semana y no al principio.
  return sumarDias(fecha, -((fecha.getDay() + 6) % 7));
}

/** «12 mar 2026»: el dia, sin la hora, y con el mes en letras para que no se confunda dia y mes. */
export function fechaCorta(fecha: string | null | undefined): string {
  if (!fecha) {
    return '—';
  }

  // Solo la parte de la fecha: con hora y zona, un servicio cerrado de noche saldria al dia siguiente.
  const [anio, mes, dia] = fecha.slice(0, 10).split('-').map(Number);

  return new Intl.DateTimeFormat('es-CO', { day: '2-digit', month: 'short', year: 'numeric' })
    .format(new Date(anio, mes - 1, dia))
    .replace('.', '')
    .replace(/ de /g, ' ');
}

/**
 * «19 dic 2026» de un instante del servidor —«2026-12-20T01:30:00Z»—, en la zona de quien mira: los
 * diez primeros caracteres son el día en Greenwich, y algo subido en Bogotá a las ocho y media de la noche
 * saldría con la fecha del día siguiente.
 */
export function fechaCortaDeInstante(instante: string | null | undefined): string {
  const fecha = instante ? new Date(instante) : null;

  return fecha && !Number.isNaN(fecha.getTime()) ? fechaCorta(fechaIso(fecha)) : '—';
}

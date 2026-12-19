import { fechaCorta, fechaCortaDeInstante } from './fechas';

/** Las fechas de calendario en la zona de quien mira. */
describe('Las fechas', () => {
  /** Corre la prueba con el reloj en {@code zona} y lo deja como estaba. */
  function enLaZona(zona: string, prueba: () => void): void {
    const antes = process.env['TZ'];
    process.env['TZ'] = zona;
    try {
      prueba();
    } finally {
      if (antes === undefined) {
        delete process.env['TZ'];
      } else {
        process.env['TZ'] = antes;
      }
    }
  }

  it('una fecha de calendario es la que dice, sin zona', () => {
    enLaZona('America/Bogota', () => expect(fechaCorta('2026-12-20')).toBe('20 dic 2026'));
  });

  it('un instante subido de noche en Bogotá es de ese día, no del siguiente en Greenwich', () => {
    enLaZona('America/Bogota', () => {
      expect(fechaCortaDeInstante('2026-12-20T01:30:00Z')).toBe('19 dic 2026');
    });
    enLaZona('UTC', () => {
      expect(fechaCortaDeInstante('2026-12-20T01:30:00Z')).toBe('20 dic 2026');
    });
  });

  it('sin instante, o con uno que no lo es, la raya', () => {
    expect(fechaCortaDeInstante(null)).toBe('—');
    expect(fechaCortaDeInstante('ayer')).toBe('—');
  });
});

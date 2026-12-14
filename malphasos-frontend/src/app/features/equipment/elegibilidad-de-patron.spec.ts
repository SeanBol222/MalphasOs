import { Patron } from '../../core/api/tipos';
import { llegadaDelPatron } from './elegibilidad-de-patron';

const HOY = '2026-12-14';

/** Un termómetro vigente con su U en °C: el que llega. */
function patron(cambios: Partial<Patron> = {}): Patron {
  return {
    id: 'pat1',
    nombre: 'Termómetro digital',
    estadoActivo: true,
    vencimientoCertificado: '2027-08-03',
    incertidumbres: [{ idUnidad: 'u-c', incertidumbre: 0.3, factorCobertura: 2 }],
    ...cambios,
  };
}

/** La regla del servidor para que un patrón llegue a un parámetro: activo, vigente hoy y con U en su unidad. */
describe('Si un patrón llega a un parámetro de calibración', () => {
  it('llega el activo, vigente y con U en la unidad, y trae esa U', () => {
    expect(llegadaDelPatron(patron(), 'u-c', HOY)).toEqual({
      incertidumbre: { idUnidad: 'u-c', incertidumbre: 0.3, factorCobertura: 2 },
      motivo: null,
    });
  });

  it('uno que vence exactamente hoy sigue vigente', () => {
    expect(llegadaDelPatron(patron({ vencimientoCertificado: HOY }), 'u-c', HOY).motivo).toBeNull();
  });

  it('uno que venció ayer no llega, aunque traiga su U', () => {
    const llegada = llegadaDelPatron(patron({ vencimientoCertificado: '2026-12-13' }), 'u-c', HOY);

    expect(llegada.motivo).toBe('VENCIDO');
    expect(llegada.incertidumbre?.incertidumbre).toBe(0.3);
  });

  it('uno sin fecha de vencimiento cuenta como vencido', () => {
    expect(llegadaDelPatron(patron({ vencimientoCertificado: undefined }), 'u-c', HOY).motivo).toBe(
      'VENCIDO',
    );
  });

  it('uno vigente sin U en la unidad del parámetro no llega', () => {
    const llegada = llegadaDelPatron(patron(), 'u-hr', HOY);

    expect(llegada).toEqual({ motivo: 'SIN_U' });
  });

  it('retirado va antes que vencido, y vencido antes que sin U', () => {
    expect(
      llegadaDelPatron(
        patron({ estadoActivo: false, vencimientoCertificado: '2020-01-01' }),
        'u-hr',
        HOY,
      ).motivo,
    ).toBe('RETIRADO');
    expect(
      llegadaDelPatron(patron({ vencimientoCertificado: '2020-01-01' }), 'u-hr', HOY).motivo,
    ).toBe('VENCIDO');
  });
});

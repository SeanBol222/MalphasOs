import {
  algunPatronVencido,
  lecturasDeLaVerificacion,
  lecturasEsperadas,
  patronVencido,
  ReporteDeServicio,
  TipoDeEquipo,
  verificacionesSinPatron,
} from './tipos';

describe('La vigencia de un patrón (2026-10-14)', () => {
  const patron = (vencimiento: string) => ({
    id: 'p',
    nombre: 'Pesas',
    serie: 'S',
    certificado: 'C',
    vencimiento,
  });

  it('el último día todavía vale: vence al terminar, como en el servidor', () => {
    expect(patronVencido(patron('2026-10-14'), '2026-10-14')).toBe(false);
  });

  it('al día siguiente ya no', () => {
    expect(patronVencido(patron('2026-10-14'), '2026-10-15')).toBe(true);
  });

  it('sin patrón no hay nada vencido: que falte es otra regla', () => {
    expect(patronVencido(null, '2026-10-15')).toBe(false);
  });
});

describe('Los patrones de un reporte al cerrar (V30, 2026-10-16)', () => {
  const lectura = (idVerificacion: string) => ({ idVerificacion, secuencia: 1 });
  const usado = (idVerificacion: string, vencimiento = '2099-01-01') => ({
    idVerificacion,
    id: 'p',
    nombre: 'Pesas',
    serie: 'S',
    certificado: 'C',
    vencimiento,
  });

  it('cada verificación medida necesita el suyo, y una medida dos veces se cuenta una', () => {
    const reporte = {
      lecturas: [lectura('temperatura'), lectura('temperatura'), lectura('humedad')],
      patrones: [usado('temperatura')],
    };

    expect(verificacionesSinPatron(reporte)).toEqual(['humedad']);
  });

  it('un patrón en una verificación sin lecturas no hace falta, ni sobra', () => {
    expect(verificacionesSinPatron({ lecturas: [], patrones: [usado('humedad')] })).toEqual([]);
    expect(verificacionesSinPatron(undefined)).toEqual([]);
  });

  it('basta uno vencido para que no se cierre, sea de la verificación que sea', () => {
    const reporte = { patrones: [usado('temperatura'), usado('humedad', '2026-10-15')] };

    expect(algunPatronVencido(reporte, '2026-10-15')).toBe(false);
    expect(algunPatronVencido(reporte, '2026-10-16')).toBe(true);
  });
});

describe('Una lectura por punto (2026-12-14)', () => {
  // El oximetro: el simulador pasa por 85, 95, 98 y 98 %SpO2. Cuatro puntos, cuatro lecturas.
  const OXIMETRO = {
    id: 'oxi',
    verificaciones: [
      {
        id: 'spo2',
        modalidad: 'PATRON_CONSTANTE',
        puntos: [
          { id: 'p85', valor: 85 },
          { id: 'p95', valor: 95 },
          { id: 'p98a', valor: 98 },
          { id: 'p98b', valor: 98 },
        ],
      },
      { id: 'tomas', modalidad: 'PATRON_EQUIPO_VARIABLE', puntos: [] },
    ],
  } as TipoDeEquipo;
  const lectura = (idPuntoVerificacion: string | undefined, secuencia = 1) => ({
    idVerificacion: idPuntoVerificacion ? 'spo2' : 'tomas',
    idPuntoVerificacion,
    secuencia,
  });
  const reporte = (lecturas: object[]) =>
    ({ estado: 'BORRADOR', resultado: 'OPERATIVO', lecturas }) as ReporteDeServicio;

  it('un tipo pide una lectura por punto, también cuando dos puntos valen lo mismo', () => {
    expect(lecturasEsperadas(OXIMETRO)).toBe(4);
  });

  it('el panel cuenta los puntos por identificador: el primer 98 no llena el segundo', () => {
    const cuenta = lecturasDeLaVerificacion(
      reporte([lectura('p85'), lectura('p95'), lectura('p98a'), lectura(undefined)]),
      OXIMETRO,
    );

    // Cuatro puntos más la verificación por tomas, que pide al menos una.
    expect(cuenta).toEqual({ tomadas: 4, esperadas: 5 });
  });

  it('una segunda lectura en un punto, de un reporte de antes, no compensa otro vacío', () => {
    const cuenta = lecturasDeLaVerificacion(
      reporte([lectura('p85'), lectura('p85', 2), lectura('p95'), lectura('p98a')]),
      OXIMETRO,
    );

    expect(cuenta).toEqual({ tomadas: 3, esperadas: 5 });
  });
});

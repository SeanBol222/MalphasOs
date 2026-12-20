import { convertirDecimal, sonConvertibles } from './conversion-de-unidades';

/** Los factores de V78, con datos inventados: mg, g y kg de la masa; mmHg y kPa de la presión. */
const MG = { codigoMagnitud: 'masa', factorConversion: 0.001 };
const G = { codigoMagnitud: 'masa', factorConversion: 1 };
const KG = { codigoMagnitud: 'masa', factorConversion: 1000 };
const MMHG = { codigoMagnitud: 'presion', factorConversion: 133.322387415 };
const KPA = { codigoMagnitud: 'presion', factorConversion: 1000 };
const PSI = { codigoMagnitud: 'presion', factorConversion: 6894.757293168 };
const CELSIUS = { codigoMagnitud: 'temperatura', factorConversion: null };
const KELVIN = { codigoMagnitud: 'temperatura', factorConversion: null };

describe('Convertir una incertidumbre entre unidades', () => {
  it('de mg a g y de g a kg, exacto', () => {
    expect(convertirDecimal('17', MG.factorConversion, G.factorConversion)).toEqual({
      texto: '0,017',
      redondeada: false,
    });
    expect(convertirDecimal('0,5', G.factorConversion, KG.factorConversion)).toEqual({
      texto: '0,0005',
      redondeada: false,
    });
    expect(convertirDecimal('2.5', KG.factorConversion, MG.factorConversion)).toEqual({
      texto: '2500000',
      redondeada: false,
    });
  });

  it('sin coma flotante: 0,3 mg son 0,0003 g, no 0,00030000000000000003', () => {
    expect(convertirDecimal('0,3', MG.factorConversion, G.factorConversion)?.texto).toBe('0,0003');
  });

  it('lo que no cabe en seis decimales se redondea hacia arriba, y lo dice', () => {
    expect(convertirDecimal('1', G.factorConversion, KG.factorConversion)).toEqual({
      texto: '0,001',
      redondeada: false,
    });
    expect(convertirDecimal('0,0001', G.factorConversion, KG.factorConversion)).toEqual({
      texto: '0,000001',
      redondeada: true,
    });
    expect(convertirDecimal('1', MMHG.factorConversion, KPA.factorConversion)).toEqual({
      texto: '0,133323',
      redondeada: true,
    });
  });

  it('mmHg a kPa y psi a kPa, con los factores de V78 como llegan en el JSON (cuentas hechas a mano)', () => {
    // 2,5 × 133,322387415 ÷ 1000 = 0,3333059685375 → hacia arriba, 0,333306.
    expect(convertirDecimal('2,5', MMHG.factorConversion, KPA.factorConversion)).toEqual({
      texto: '0,333306',
      redondeada: true,
    });
    // 1 × 6894,757293168 ÷ 1000 = 6,894757293168 → 6,894758.
    expect(convertirDecimal('1', PSI.factorConversion, KPA.factorConversion)).toEqual({
      texto: '6,894758',
      redondeada: true,
    });
    // 0,5 × 6894,757293168 ÷ 1000 = 3,447378646584 → 3,447379.
    expect(convertirDecimal('0,5', PSI.factorConversion, KPA.factorConversion)?.texto).toBe(
      '3,447379',
    );
    // 1000 psi en kPa: 6894,757293168 → 6894,757294; y 1 kPa en psi: 1000 ÷ 6894,757293168 =
    // 0,14503773773… → 0,145038.
    expect(convertirDecimal('1000', PSI.factorConversion, KPA.factorConversion)?.texto).toBe(
      '6894,757294',
    );
    expect(convertirDecimal('1', KPA.factorConversion, PSI.factorConversion)?.texto).toBe(
      '0,145038',
    );
  });

  it('el factor se lee de su texto decimal, no del binario: sin dígitos que el servidor no mandó', () => {
    // 1.000.000 × 9077,98267254417 = 9.077.982.672,54417, exacto; con toFixed(12) salía …,544171.
    expect(convertirDecimal('1000000', 9077.98267254417, 1)).toEqual({
      texto: '9077982672,54417',
      redondeada: false,
    });
    // Un factor que JavaScript escribe con exponente.
    expect(convertirDecimal('3', 1e-7, 1)).toEqual({ texto: '0,000001', redondeada: true });
    expect(convertirDecimal('30', 1e-7, 1)).toEqual({ texto: '0,000003', redondeada: false });
  });

  it('lo que no es un número no se convierte', () => {
    expect(convertirDecimal('', MG.factorConversion, G.factorConversion)).toBeNull();
    expect(convertirDecimal('1e3', MG.factorConversion, G.factorConversion)).toBeNull();
  });

  it('solo dentro de una magnitud y con los dos factores', () => {
    expect(sonConvertibles(MG, KG)).toBe(true);
    expect(sonConvertibles(MG, MMHG)).toBe(false);
    expect(sonConvertibles(CELSIUS, KELVIN)).toBe(false);
    expect(sonConvertibles(MG, { codigoMagnitud: 'masa', factorConversion: null })).toBe(false);
    expect(sonConvertibles(undefined, G)).toBe(false);
  });

  describe('casos límite (QA, ronda completa 2)', () => {
    it('sin factor en la unidad de origen tampoco se convierte, aunque la de destino lo tenga', () => {
      expect(sonConvertibles({ codigoMagnitud: 'masa', factorConversion: null }, KG)).toBe(false);
      expect(sonConvertibles({ codigoMagnitud: 'masa', factorConversion: 0 }, KG)).toBe(false);
    });

    it('dos unidades sin magnitud no son de la misma magnitud, aunque las dos tengan factor', () => {
      expect(sonConvertibles({ factorConversion: 1 }, { factorConversion: 1000 })).toBe(false);
    });

    it('la misma magnitud se compara de verdad: masa y presión no se convierten, con factor las dos', () => {
      expect(sonConvertibles(KG, KPA)).toBe(false);
      expect(sonConvertibles(KPA, KG)).toBe(false);
    });

    it('lo escrito con espacios alrededor se lee igual', () => {
      expect(convertirDecimal('  17 ', MG.factorConversion, G.factorConversion)).toEqual({
        texto: '0,017',
        redondeada: false,
      });
    });

    it('un factor cero o negativo no convierte: no sale un cero ni un error', () => {
      expect(convertirDecimal('1', 0, G.factorConversion)).toBeNull();
      expect(convertirDecimal('1', G.factorConversion, 0)).toBeNull();
      expect(convertirDecimal('1', -1, G.factorConversion)).toBeNull();
      expect(convertirDecimal('1', G.factorConversion, -1000)).toBeNull();
    });

    it('un factor tan grande que JavaScript lo escribe con exponente positivo se lee entero', () => {
      // String(1e21) es «1e+21»: 1 × 10^21 ÷ 1, sin redondeo.
      expect(convertirDecimal('1', 1e21, 1)).toEqual({
        texto: '1000000000000000000000',
        redondeada: false,
      });
      // 2 ÷ 2,5e21 = 8e-22: no cabe en seis decimales, sube a la millonésima.
      expect(convertirDecimal('2', 1, 2.5e21)).toEqual({ texto: '0,000001', redondeada: true });
    });
  });

  // La misma tabla, literal, que UnitConversionProposalQaTest del servidor: si los dos lados dejan de
  // escribir el mismo número, falla al menos uno.
  it.each([
    ['1,7', MG, KG, '0,000002', true],
    ['2,5', MMHG, KPA, '0,333306', true],
    ['1', KPA, PSI, '0,145038', true],
    ['0,17', G, KG, '0,00017', false],
    ['83', MG, G, '0,083', false],
  ] as const)('%s con factor %o en la de %o es «%s» (la tabla del servidor)', (u, desde, hacia, texto, redondeada) => {
    expect(convertirDecimal(u, desde.factorConversion!, hacia.factorConversion!)).toEqual({
      texto,
      redondeada,
    });
  });
});

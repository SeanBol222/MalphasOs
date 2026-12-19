import { convertirDecimal, sonConvertibles } from './conversion-de-unidades';

/** Los factores de V78, con datos inventados: mg, g y kg de la masa; mmHg y kPa de la presión. */
const MG = { codigoMagnitud: 'masa', factorConversion: 0.001 };
const G = { codigoMagnitud: 'masa', factorConversion: 1 };
const KG = { codigoMagnitud: 'masa', factorConversion: 1000 };
const MMHG = { codigoMagnitud: 'presion', factorConversion: 133.322387415 };
const KPA = { codigoMagnitud: 'presion', factorConversion: 1000 };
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
});

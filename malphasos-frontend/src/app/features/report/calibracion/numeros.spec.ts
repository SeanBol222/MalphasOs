import { conComa, conSigno, decimalesDe, enCasilla, leerNumero } from './numeros';

describe('Los números de una calibración', () => {
  it('lee la coma decimal, el punto y el menos tipográfico', () => {
    expect(leerNumero('19,7').valor).toBe(19.7);
    expect(leerNumero('19.7').valor).toBe(19.7);
    expect(leerNumero('−0,5').valor).toBe(-0.5);
    expect(leerNumero(' 20 ').valor).toBe(20);
  });

  it('vacío no es un error: es una lectura que no se ha tomado', () => {
    expect(leerNumero('')).toEqual({ valor: null, error: null });
    expect(leerNumero(null)).toEqual({ valor: null, error: null });
  });

  it('rechaza lo que no es un número antes de mandarlo', () => {
    for (const malo of ['abc', '1.234,5', '1e3', '19,7,1', '--2']) {
      expect(leerNumero(malo).error, malo).toBe('Escriba un número, con coma decimal: 19,7');
    }
  });

  it('rechaza más de 15 cifras: JSON las redondearía sin avisar y la escala llegaría a 18', () => {
    expect(leerNumero('20,1234567890123').error).toBeNull();
    expect(leerNumero('20,12345678901234').error).toBe('Demasiadas cifras: hasta 15');
    expect(leerNumero('20,123456789012345678').valor).toBeNull();
  });

  it('pone en la casilla lo que el servidor tiene, con coma y sin agrupar miles', () => {
    expect(enCasilla(19.7)).toBe('19,7');
    expect(enCasilla(1500)).toBe('1500');
    expect(enCasilla(null)).toBe('');
  });

  it('enseña los decimales del informe aunque JSON pierda los ceros: «0,30» llega como 0.3', () => {
    // La U se imprime con dos cifras significativas: 0.3 era «0,30», y son dos decimales.
    expect(decimalesDe(0.3)).toBe(2);
    expect(conComa(0.3, decimalesDe(0.3))).toBe('0,30');
    expect(decimalesDe(0.31)).toBe(2);
    expect(decimalesDe(1.2)).toBe(1);
    expect(decimalesDe(12)).toBe(0);
  });

  it('los decimales de la U son los que el servidor imprime en cualquier magnitud (GumCalculator.printed)', () => {
    // La U se redondea hacia arriba a dos cifras y sin exponente: 9,96 da 10 y 123 da 130, sin decimales;
    // 0,0996 da «0,10», que JSON trae como 0.1; 0,996 da «1,0», que llega como 1.
    expect(decimalesDe(10)).toBe(0);
    expect(decimalesDe(130)).toBe(0);
    expect(decimalesDe(0.1)).toBe(2);
    expect(decimalesDe(1)).toBe(1);
    expect(decimalesDe(0.0012)).toBe(4);
    expect(conComa(0.1, decimalesDe(0.1))).toBe('0,10');
    expect(conComa(1, decimalesDe(1))).toBe('1,0');
    // La media y el error van al último decimal de la U: con U «1,0», un error de 0 es «0,0».
    expect(conSigno(0, decimalesDe(1))).toBe('0,0');
    expect(conSigno(-0.04, 1)).toBe('0,0');
  });

  it('un error lleva su signo a la vista, y el menos es el tipográfico', () => {
    expect(conSigno(0.9, 1)).toBe('+0,9');
    expect(conSigno(-0.4, 1)).toBe('−0,4');
    expect(conSigno(0, 1)).toBe('0,0');
    expect(conComa(undefined)).toBe('—');
  });
});

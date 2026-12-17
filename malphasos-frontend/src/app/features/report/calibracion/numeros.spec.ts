import {
  bloquePegado,
  conComa,
  conResolucion,
  conSigno,
  decimalesDeLaResolucion,
  enCasilla,
  impreso,
  leerNumero,
} from './numeros';

describe('Los números de una calibración', () => {
  it('lee la coma decimal, el punto y el menos tipográfico', () => {
    expect(leerNumero('19,7').valor).toBe(19.7);
    expect(leerNumero('19.7').valor).toBe(19.7);
    expect(leerNumero('−0,5').valor).toBe(-0.5);
    expect(leerNumero(' 20 ').valor).toBe(20);
  });

  it('un espacio dentro de lo escrito no lo estropea: «19, 7» es 19,7', () => {
    expect(leerNumero('19, 7')).toEqual({ valor: 19.7, error: null });
    expect(leerNumero('− 0,5')).toEqual({ valor: -0.5, error: null });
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

  it('lo impreso es el texto del servidor con coma, sin redondear ni rellenar nada', () => {
    // El servidor ya manda los ceros que el informe imprime: «0.30», «1.0», «130».
    expect(impreso('0.30')).toBe('0,30');
    expect(impreso('1.0')).toBe('1,0');
    expect(impreso('130')).toBe('130');
    expect(impreso('0.0012')).toBe('0,0012');
    expect(impreso(undefined)).toBe('—');
    expect(impreso('')).toBe('—');
    expect(enCasilla(undefined)).toBe('');
    // La media y el error al último decimal de la U: con U «1,0», un error de cero es «0,0».
    expect(conSigno('0.0')).toBe('0,0');
  });

  it('un error lleva su signo a la vista, y el menos es el tipográfico', () => {
    expect(conSigno('0.9')).toBe('+0,9');
    expect(conSigno('-0.4')).toBe('−0,4');
    expect(conSigno('0.0')).toBe('0,0');
    expect(conComa(undefined)).toBe('—');
  });

  it('un número para leerlo lleva la coma y el menos tipográfico, y un cero negativo no lleva signo', () => {
    expect(conComa(0.3)).toBe('0,3');
    expect(conComa(-0.5)).toBe('−0,5');
    expect(conComa(-0)).toBe('0');
  });

  it('compone el signo como el contrato lo dice: el servidor manda un guion ASCII en los negativos y nada más', () => {
    // Un error que redondea a cero llega sin signo y se queda sin él, con los decimales de U.
    expect(conSigno('0.00')).toBe('0,00');
    expect(conSigno('-0.03')).toBe('−0,03');
    expect(conSigno('0.40')).toBe('+0,40');
    // La media no lleva «+», pero un negativo sí el menos tipográfico, no el guion.
    expect(impreso('-20.48')).toBe('−20,48');
    expect(impreso('20.48')).toBe('20,48');
  });

  it('los decimales de la resolución se cuentan en el número que la dice', () => {
    expect(decimalesDeLaResolucion(0.1)).toBe(1);
    expect(decimalesDeLaResolucion(0.05)).toBe(2);
    expect(decimalesDeLaResolucion(1)).toBe(0);
    expect(decimalesDeLaResolucion(10)).toBe(0);
    // Por debajo de una millonésima, JavaScript escribe el número en notación científica: «1e-7», «2.5e-7».
    expect(decimalesDeLaResolucion(0.0000001)).toBe(7);
    expect(decimalesDeLaResolucion(0.00000025)).toBe(8);
    expect(decimalesDeLaResolucion(null)).toBe(0);
    expect(decimalesDeLaResolucion(undefined)).toBe(0);
    expect(decimalesDeLaResolucion(0)).toBe(0);
    expect(decimalesDeLaResolucion(-0.1)).toBe(0);
  });

  it('una referencia se lee con al menos los decimales de la resolución y el menos tipográfico', () => {
    expect(conResolucion(60, 1)).toBe('60,0');
    // El nominal de un congelador: el menos tipográfico, como en lo impreso.
    expect(conResolucion(-20, 1)).toBe('−20,0');
    expect(conResolucion(16.05, 1)).toBe('16,05');
    expect(conResolucion(5, 0)).toBe('5');
    expect(conResolucion(null, 1)).toBe('—');
    expect(conResolucion(undefined, 2)).toBe('—');
  });

  it('lo pegado de una hoja de cálculo: un renglón por toma y una celda por columna', () => {
    // Dos columnas, con el salto de Windows y el renglón vacío del final.
    expect(bloquePegado('18,0\t19,0\r\n18,1\t19,1\r\n\r\n')).toEqual([
      ['18,0', '19,0'],
      ['18,1', '19,1'],
    ]);
    // Una columna.
    expect(bloquePegado('22,0\n22,1\n')).toEqual([['22,0'], ['22,1']]);
    // Una celda vacía en medio se queda vacía: no se corre la columna.
    expect(bloquePegado('\t19,0\n18,1\t19,1')).toEqual([
      ['', '19,0'],
      ['18,1', '19,1'],
    ]);
    // Y un renglón vacío en medio se queda, con una y con dos columnas: es una toma que no se anotó. Solo se
    // quitan los del final.
    expect(bloquePegado('18,0\t19,0\n\t\n18,2\t19,2\n\n')).toEqual([
      ['18,0', '19,0'],
      ['', ''],
      ['18,2', '19,2'],
    ]);
    expect(bloquePegado('22,0\r\n\r\n22,2\r\n')).toEqual([['22,0'], [''], ['22,2']]);
    // Una celda con un espacio dentro sigue siendo una celda: solo el tabulador separa columnas.
    expect(bloquePegado('19, 7\t20,1')).toEqual([['19, 7', '20,1']]);
    expect(bloquePegado('')).toEqual([]);
    expect(bloquePegado(null)).toEqual([]);
  });
});

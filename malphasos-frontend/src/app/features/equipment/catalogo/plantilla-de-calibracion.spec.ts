import {
  aPeticion,
  enEdicion,
  escritoPeroInvalido,
  leerDecimal,
  MAXIMO_DE_PARAMETROS,
  MAXIMO_DE_PUNTOS,
  ParametroEnEdicion,
  PlantillaEnEdicion,
  problemasDe,
  PruebaEnEdicion,
  resumenDePrueba,
  textoDecimal,
} from './plantilla-de-calibracion';
import { PLANTILLA } from '../../../../testing/plantilla-de-calibracion';

/**
 * Las reglas puras de la plantilla de calibracion, sin montar nada: los topes, los limites decimales y las
 * comprobaciones que la pantalla solo ejerce de refilon.
 */
const punto = (valor = '10', emp = '0,5') => ({ valor, posicion: '', emp, empInterpolado: false });

const prueba = (parte: Partial<PruebaEnEdicion> = {}): PruebaEnEdicion => ({
  forma: 'EXACTITUD',
  repeticiones: '1',
  carga: '',
  puntos: [punto()],
  ...parte,
});

const parametro = (
  nombre: string,
  parte: Partial<ParametroEnEdicion> = {},
): ParametroEnEdicion => ({
  id: null,
  nombre,
  idUnidad: 'u1',
  resolucionEnCero: false,
  pruebas: [prueba()],
  ...parte,
});

const plantilla = (...parametros: ParametroEnEdicion[]): PlantillaEnEdicion => ({
  metodo: 'Comparacion directa',
  parametros,
});

describe('Reglas de la plantilla de calibracion', () => {
  describe('numeros', () => {
    it('acepta coma o punto, y rechaza lo que la base no guardaria', () => {
      expect(leerDecimal('1,5')).toBe(1.5);
      expect(leerDecimal('1.5')).toBe(1.5);
      expect(leerDecimal(' 0,123456 ')).toBe(0.123456);
      expect(leerDecimal('12345678')).toBe(12345678);
      expect(leerDecimal('123456789')).toBeNull();
      expect(leerDecimal('1,1234567')).toBeNull();
      expect(leerDecimal('1,')).toBeNull();
      expect(leerDecimal(',5')).toBeNull();
      expect(leerDecimal('1.234,5')).toBeNull();
      expect(leerDecimal('1e3')).toBeNull();
      expect(leerDecimal('')).toBeNull();
      expect(leerDecimal('-1')).toBeNull();
    });

    it('con signo acepta el negativo, con los mismos limites', () => {
      expect(leerDecimal('-0,5', true)).toBe(-0.5);
      expect(leerDecimal('-12345678', true)).toBe(-12345678);
      expect(leerDecimal('-123456789', true)).toBeNull();
      expect(leerDecimal('-1,1234567', true)).toBeNull();
      expect(leerDecimal('--1', true)).toBeNull();
    });

    it('se lee con coma y un campo en blanco no se marca', () => {
      expect(textoDecimal(0.5)).toBe('0,5');
      expect(textoDecimal(null)).toBe('');
      expect(escritoPeroInvalido('  ')).toBe(false);
      expect(escritoPeroInvalido('x')).toBe(true);
      expect(escritoPeroInvalido('-1', true)).toBe(false);
    });
  });

  describe('topes', () => {
    it('con mas de cincuenta parametros se dice, y con cincuenta no', () => {
      const cincuenta = Array.from({ length: MAXIMO_DE_PARAMETROS }, (_, i) => parametro(`P${i}`));

      expect(problemasDe(plantilla(...cincuenta))).toEqual([]);
      expect(problemasDe(plantilla(...cincuenta, parametro('Otro')))).toContain(
        'Una plantilla tiene como mucho 50 parámetros.',
      );
    });

    it('con mas de doscientos puntos se dice, y con doscientos no', () => {
      const lleno = (n: number) =>
        plantilla(
          parametro('T', {
            pruebas: [prueba({ puntos: Array.from({ length: n }, () => punto()) })],
          }),
        );

      expect(problemasDe(lleno(MAXIMO_DE_PUNTOS))).toEqual([]);
      expect(problemasDe(lleno(MAXIMO_DE_PUNTOS + 1)).join(' ')).toContain(
        'tiene como mucho 200 puntos',
      );
    });

    it('una prueba sin puntos y un parametro sin pruebas se dicen', () => {
      expect(
        problemasDe(plantilla(parametro('T', { pruebas: [prueba({ puntos: [] })] }))).join(' '),
      ).toContain('necesita al menos un punto');
      expect(problemasDe(plantilla(parametro('T', { pruebas: [] }))).join(' ')).toContain(
        'necesita al menos una prueba',
      );
    });
  });

  describe('repetibilidad', () => {
    const con = (repeticiones: string) =>
      problemasDe(
        plantilla(parametro('T', { pruebas: [prueba({ forma: 'REPETIBILIDAD', repeticiones })] })),
      );

    it('2 y 30 pasan, 1 y 31 no', () => {
      expect(con('2')).toEqual([]);
      expect(con('30')).toEqual([]);
      expect(con('1').join(' ')).toContain('lee entre 2 y 30');
      expect(con('31').join(' ')).toContain('lee entre 2 y 30');
    });

    it('lo que no es un entero no pasa, aunque Number() lo leyera', () => {
      for (const malo of ['2,5', '2.5', '1e1', '', ' ', '-5', '0x10']) {
        expect(con(malo).join(' '), malo).toContain('lee entre 2 y 30');
      }
      expect(con(' 10 ')).toEqual([]);
    });

    it('en las demas formas las lecturas no se miran', () => {
      expect(
        problemasDe(plantilla(parametro('T', { pruebas: [prueba({ repeticiones: '99' })] }))),
      ).toEqual([]);
    });
  });

  describe('posiciones', () => {
    const posiciones = (puntos: { posicion: string; emp?: string }[], carga = '60') =>
      problemasDe(
        plantilla(
          parametro('M', {
            pruebas: [
              prueba({
                forma: 'POSICIONES',
                carga,
                puntos: puntos.map((p) => ({ ...punto('', p.emp ?? '1'), posicion: p.posicion })),
              }),
            ],
          }),
        ),
      );

    it('una posicion sin nombre se dice, y con nombre en blanco tampoco cuenta', () => {
      expect(posiciones([{ posicion: 'Centro' }, { posicion: '' }]).join(' ')).toContain(
        'la posición 2 necesita su nombre',
      );
      expect(posiciones([{ posicion: 'Centro' }, { posicion: '   ' }]).join(' ')).toContain(
        'la posición 2 necesita su nombre',
      );
    });

    it('un nombre repetido se dice sin distinguir mayusculas, y uno de 61 caracteres es largo', () => {
      expect(posiciones([{ posicion: 'Centro' }, { posicion: 'CENTRO' }]).join(' ')).toContain(
        'la posición «CENTRO» está dos veces',
      );
      expect(posiciones([{ posicion: 'a'.repeat(60) }, { posicion: 'b' }])).toEqual([]);
      expect(posiciones([{ posicion: 'a'.repeat(61) }, { posicion: 'b' }]).join(' ')).toContain(
        'demasiado largo',
      );
    });

    it('la carga con coma vale, la de cero o con letras no', () => {
      expect(posiciones([{ posicion: 'a' }, { posicion: 'b' }], '0,5')).toEqual([]);
      expect(posiciones([{ posicion: 'a' }, { posicion: 'b' }], '0').join(' ')).toContain(
        'carga mayor que cero',
      );
      expect(posiciones([{ posicion: 'a' }, { posicion: 'b' }], 'x').join(' ')).toContain(
        'carga mayor que cero',
      );
    });

    it('el valor nominal no se pide en una prueba de posiciones', () => {
      expect(posiciones([{ posicion: 'a' }, { posicion: 'b' }])).toEqual([]);
    });
  });

  describe('nominal y EMP', () => {
    const con = (valor: string, emp: string) =>
      problemasDe(
        plantilla(parametro('T', { pruebas: [prueba({ puntos: [punto(valor, emp)] })] })),
      ).join(' ');

    it('con el nominal obligatorio, un nominal en blanco o ilegible se dice; el negativo vale', () => {
      expect(con('', '0,5')).toContain('necesita un valor nominal válido');
      expect(con('abc', '0,5')).toContain('necesita un valor nominal válido');
      expect(con('-5,5', '0,5')).toBe('');
    });

    it('el EMP en blanco, en cero, con ceros decimales o negativo se dice', () => {
      for (const malo of ['', '0', '0,000000', '-0,5']) {
        expect(con('1', malo), malo).toContain('necesita un EMP mayor que cero');
      }
      expect(con('1', '0,000001')).toBe('');
    });
  });

  describe('nombres y unidad', () => {
    it('un parametro sin unidad o sin nombre se dice', () => {
      expect(problemasDe(plantilla(parametro('T', { idUnidad: '' }))).join(' ')).toContain(
        'necesita su unidad',
      );
      expect(problemasDe(plantilla(parametro('  '))).join(' ')).toContain('necesita su nombre');
    });

    it('un nombre de 80 caracteres vale y de 81 no; los blancos de los lados no cuentan', () => {
      expect(problemasDe(plantilla(parametro('a'.repeat(80))))).toEqual([]);
      expect(problemasDe(plantilla(parametro('a'.repeat(81)))).join(' ')).toContain(
        'como mucho 80 caracteres',
      );
      expect(problemasDe(plantilla(parametro('T'), parametro(' t ')))).toContain(
        'Dos parámetros se llaman «t».',
      );
    });

    it('el metodo de 2000 caracteres vale y de 2001 no', () => {
      expect(problemasDe({ ...plantilla(parametro('T')), metodo: 'a'.repeat(2000) })).toEqual([]);
      expect(
        problemasDe({ ...plantilla(parametro('T')), metodo: 'a'.repeat(2001) }).join(' '),
      ).toContain('como mucho 2000');
    });
  });

  describe('la peticion', () => {
    it('lo guardado, escrito y vuelto a enviar, queda igual', () => {
      const parametros = PLANTILLA.parametros.map((p) => enEdicion(p as never));
      const enviada = aPeticion({ metodo: PLANTILLA.metodo, parametros });

      expect(problemasDe({ metodo: PLANTILLA.metodo, parametros })).toEqual([]);
      expect(enviada.parametros?.[0].pruebas?.[0].puntos?.map((p) => p.emp)).toEqual([
        0.5, 0.5, 0.75,
      ]);
      expect(enviada.parametros?.[1].pruebas?.[0].carga).toBe(60);
    });

    it('sin parametros no viaja el metodo', () => {
      expect(aPeticion({ metodo: 'algo', parametros: [] }).metodo).toBeUndefined();
    });
  });

  describe('el resumen de una prueba plegada', () => {
    it('dice el rango nominal y el EMP, como la maqueta', () => {
      const exactitud = prueba({
        puntos: [punto('40', '3'), punto('55', '3'), punto('70', '3')],
      });

      expect(resumenDePrueba(exactitud, '%HR')).toBe(
        'Exactitud · 3 puntos · 40 a 70 %HR · EMP ±3 %HR',
      );
    });

    it('con un solo nominal no dice un rango, y sin nominales no lo dice', () => {
      expect(resumenDePrueba(prueba({ puntos: [punto('25', '0,3')] }), '°C')).toBe(
        'Exactitud · 1 punto · 25 °C · EMP ±0,3 °C',
      );
      expect(resumenDePrueba(prueba({ puntos: [punto('', '0,3')] }), '°C')).toBe(
        'Exactitud · 1 punto · EMP ±0,3 °C',
      );
    });

    it('la repetibilidad dice sus lecturas, y las posiciones no tienen nominal', () => {
      expect(
        resumenDePrueba(
          prueba({ forma: 'REPETIBILIDAD', repeticiones: '10', puntos: [punto('25', '0,3')] }),
          '°C',
        ),
      ).toBe('Repetibilidad · 1 punto × 10 lecturas · 25 °C · EMP ±0,3 °C');
      expect(
        resumenDePrueba(
          prueba({ forma: 'POSICIONES', carga: '60', puntos: [punto('', '1'), punto('', '1')] }),
          'kg',
        ),
      ).toBe('Posiciones · 2 posiciones · carga 60 kg · EMP ±1 kg');
    });
  });
});

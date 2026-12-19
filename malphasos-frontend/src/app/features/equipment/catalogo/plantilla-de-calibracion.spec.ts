import { TestBed } from '@angular/core/testing';
import { FormBuilder } from '@angular/forms';
import {
  aPeticion,
  enEdicion,
  escritoPeroInvalido,
  estructuraInicial,
  familia,
  FAMILIAS,
  grupoDePrueba,
  leerDecimal,
  leerFactor,
  LIMITES_GENERALES,
  limitesDeRepetibilidad,
  MAXIMO_DE_PARAMETROS,
  MAXIMO_DE_PUNTOS,
  mismoNombre,
  parametroDeTermometria,
  ParametroEnEdicion,
  PlantillaEnEdicion,
  plantillaEnEdicion,
  problemaDelNumero,
  problemasDe,
  PruebaEnEdicion,
  reglaDelAlcance,
  repeticionesValidas,
  resumenDePrueba,
  textoDecimal,
  unidadesDe,
} from './plantilla-de-calibracion';
import { BASCULA, TERMOHIGROMETRO } from '../../../../testing/plantilla-de-calibracion';

/**
 * Las reglas puras de la plantilla de calibracion, sin montar nada: los topes, los limites decimales y las
 * comprobaciones que la pantalla solo ejerce de refilon.
 */
const punto = (valor = '10', emp = '0,5') => ({ valor, posicion: '', emp, empInterpolado: false });

// Con «EMP distinto por punto»: las reglas de cada punto, como antes del EMP del parámetro.
const prueba = (parte: Partial<PruebaEnEdicion> = {}): PruebaEnEdicion => ({
  forma: 'EXACTITUD',
  repeticiones: '1',
  carga: '',
  empPorPunto: true,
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
  emp: '',
  pruebas: [prueba()],
  ...parte,
});

const plantilla = (...parametros: ParametroEnEdicion[]): PlantillaEnEdicion => ({
  nombre: 'Termohigrómetro',
  metodo: 'Comparacion directa',
  parametros,
});

/** Las unidades del catálogo metrológico, como las da `unidadesConMagnitud`. */
const UNIDADES = [
  { id: 'c', simbolo: '°C', magnitud: 'Temperatura', codigoMagnitud: 'temperatura' },
  { id: 'hr', simbolo: '%HR', magnitud: 'Humedad relativa', codigoMagnitud: 'humedad_relativa' },
  { id: 'g', simbolo: 'g', magnitud: 'Masa', codigoMagnitud: 'masa' },
  { id: 'kg', simbolo: 'kg', magnitud: 'Masa', codigoMagnitud: 'masa' },
  { id: 'mmhg', simbolo: 'mmHg', magnitud: 'Presión', codigoMagnitud: 'presion' },
];

describe('Reglas de la plantilla de calibracion', () => {
  describe('numeros', () => {
    it('el factor k: dos cifras enteras y dos decimales como mucho, con coma o punto', () => {
      expect(leerFactor('2')).toBe(2);
      expect(leerFactor(' 2,25 ')).toBe(2.25);
      expect(leerFactor('99.99')).toBe(99.99);
      expect(leerFactor('100')).toBeNull();
      expect(leerFactor('2,125')).toBeNull();
      expect(leerFactor('')).toBeNull();
      expect(leerFactor('-2')).toBeNull();
    });

    it('dice por qué un número no cabe: vacío, no es un número, cifras enteras o decimales', () => {
      expect(problemaDelNumero('  ', 8, 6)).toBe('vacio');
      expect(problemaDelNumero('1e3', 8, 6)).toBe('no-es-numero');
      expect(problemaDelNumero('-1', 8, 6)).toBe('no-es-numero');
      expect(problemaDelNumero('123456789', 8, 6)).toBe('enteras');
      expect(problemaDelNumero('1,1234567', 8, 6)).toBe('decimales');
      expect(problemaDelNumero('12345678,123456', 8, 6)).toBeNull();
    });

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
        'Una calibración tiene como mucho 50 parámetros.',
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

  describe('los límites de la repetibilidad por familia (2026-12-15)', () => {
    const repetibilidad = (repeticiones: string, puntos = 3) =>
      prueba({
        forma: 'REPETIBILIDAD',
        repeticiones,
        puntos: Array.from({ length: puntos }, () => punto()),
      });
    const masa = (...pruebas: PruebaEnEdicion[]) => plantilla(parametro('Masa', { pruebas }));

    it('en balanzas, 5 y 10 lecturas pasan, 4 y 11 no', () => {
      expect(problemasDe(masa(repetibilidad('5')), 'BALANZAS')).toEqual([]);
      expect(problemasDe(masa(repetibilidad('10')), 'BALANZAS')).toEqual([]);
      for (const malo of ['4', '11']) {
        expect(problemasDe(masa(repetibilidad(malo)), 'BALANZAS'), malo).toEqual([
          'La prueba de repetibilidad de «Masa» lee entre 5 y 10 veces por punto.',
        ]);
      }
    });

    it('en balanzas, 3 puntos pasan y 4 no, sin recortar nada', () => {
      const cuatro = masa(repetibilidad('10', 4));

      expect(problemasDe(masa(repetibilidad('10', 3)), 'BALANZAS')).toEqual([]);
      expect(problemasDe(cuatro, 'BALANZAS')).toEqual([
        'La prueba de repetibilidad de «Masa» tiene como mucho 3 puntos.',
      ]);
      expect(cuatro.parametros[0].pruebas[0].puntos.length).toBe(4);
    });

    it('en balanzas, la exactitud con 4 puntos sigue valiendo: el tope es solo de la repetibilidad', () => {
      const exactitud = prueba({ puntos: Array.from({ length: 4 }, () => punto()) });

      expect(problemasDe(masa(exactitud, repetibilidad('10')), 'BALANZAS')).toEqual([]);
    });

    it('en termometría, los mismos que en balanzas: de 5 a 10 lecturas y hasta 3 puntos (lote C)', () => {
      const temperatura = (...pruebas: PruebaEnEdicion[]) =>
        plantilla(parametro('Temperatura', { pruebas }));

      expect(problemasDe(temperatura(repetibilidad('5')), 'TERMOMETRIA')).toEqual([]);
      expect(problemasDe(temperatura(repetibilidad('10', 3)), 'TERMOMETRIA')).toEqual([]);
      for (const malo of ['4', '11']) {
        expect(problemasDe(temperatura(repetibilidad(malo)), 'TERMOMETRIA'), malo).toEqual([
          'La prueba de repetibilidad de «Temperatura» lee entre 5 y 10 veces por punto.',
        ]);
      }
      expect(problemasDe(temperatura(repetibilidad('10', 4)), 'TERMOMETRIA')).toEqual([
        'La prueba de repetibilidad de «Temperatura» tiene como mucho 3 puntos.',
      ]);
    });

    it('sin familia siguen los topes generales: 2 a 30 lecturas y 200 puntos', () => {
      expect(problemasDe(masa(repetibilidad('2', 4)), null)).toEqual([]);
      expect(problemasDe(masa(repetibilidad('30', 200)), null)).toEqual([]);
      expect(problemasDe(masa(repetibilidad('31')), null).join(' ')).toContain('lee entre 2 y 30');
      expect(problemasDe(masa(repetibilidad('10', 201)), null).join(' ')).toContain(
        'tiene como mucho 200 puntos',
      );
    });

    it('cada familia dice los suyos, y una desconocida los generales', () => {
      expect(limitesDeRepetibilidad('BALANZAS')).toEqual({ minimo: 5, maximo: 10, puntos: 3 });
      expect(limitesDeRepetibilidad('TERMOMETRIA')).toEqual({ minimo: 5, maximo: 10, puntos: 3 });
      expect(limitesDeRepetibilidad('OTRA')).toBe(LIMITES_GENERALES);
      expect(limitesDeRepetibilidad(null)).toEqual({ minimo: 2, maximo: 30, puntos: 200 });
      expect(repeticionesValidas('4', limitesDeRepetibilidad('BALANZAS'))).toBe(false);
      expect(repeticionesValidas('4')).toBe(true);
    });

    it('la balanza nueva nace dentro de sus límites: 3 puntos y 10 lecturas', () => {
      const nueva = estructuraInicial('BALANZAS', 'Báscula', unidadesDe('BALANZAS', UNIDADES));

      expect(problemasDe(nueva, 'BALANZAS').filter((p) => p.includes('repetibilidad'))).toEqual([]);
    });

    it('la termometría dice su informe: por comparación contra el patrón', () => {
      expect(FAMILIAS.find((f) => f.codigo === 'TERMOMETRIA')?.informe).toBe(
        'Informe por comparación contra el patrón',
      );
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

    it('un nominal en blanco es un punto libre y vale; el ilegible se dice; el negativo vale', () => {
      expect(con('', '0,5')).toBe('');
      expect(con('   ', '0,5')).toBe('');
      expect(con('abc', '0,5')).toContain('el punto 1 necesita un valor nominal válido');
      expect(con('1,1234567', '0,5')).toContain('necesita un valor nominal válido');
      expect(con('-5,5', '0,5')).toBe('');
    });

    it('un punto libre sigue necesitando su EMP', () => {
      expect(con('', '')).toContain('necesita un EMP mayor que cero');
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
      const termometria = plantillaEnEdicion(TERMOHIGROMETRO as never);
      const balanza = plantillaEnEdicion(BASCULA as never);
      const enviada = aPeticion(termometria);

      expect(problemasDe(termometria, 'TERMOMETRIA')).toEqual([]);
      expect(problemasDe(balanza, 'BALANZAS')).toEqual([]);
      expect(enviada.nombre).toBe('Termohigrómetro');
      expect(enviada.parametros?.[0].pruebas?.[0].puntos?.map((p) => p.emp)).toEqual([
        0.5, 0.5, 0.75,
      ]);
      expect(enviada.parametros?.[0].pruebas?.[1].puntos?.map((p) => p.emp)).toEqual([0.5]);
      expect(enviada.parametros?.[1].pruebas?.[0].puntos?.map((p) => p.emp)).toEqual([
        3, 3, 3, 3, 3,
      ]);
      expect(aPeticion(balanza).parametros?.[0].pruebas?.[1].carga).toBe(60);
    });

    it('un punto libre viaja sin valor —ni cero, ni nulo—, junto a los que llevan nominal', () => {
      const mezcla = plantilla(
        parametro('T', {
          pruebas: [
            prueba({ puntos: [punto('', '3'), punto('25', '3'), punto('  ', '3')] }),
            prueba({ forma: 'REPETIBILIDAD', repeticiones: '10', puntos: [punto('', '3')] }),
          ],
        }),
      );

      expect(problemasDe(mezcla)).toEqual([]);

      // Lo que sale por la red: JSON, donde un campo indefinido no existe.
      const enviada = JSON.parse(JSON.stringify(aPeticion(mezcla)));
      const [exactitud, repetibilidad] = enviada.parametros[0].pruebas;

      expect(exactitud.puntos).toEqual([
        { emp: 3, empInterpolado: false },
        { valor: 25, emp: 3, empInterpolado: false },
        { emp: 3, empInterpolado: false },
      ]);
      expect(repetibilidad.puntos).toEqual([{ emp: 3, empInterpolado: false }]);
    });

    it('un punto guardado sin nominal se lee en blanco y se vuelve a enviar sin valor', () => {
      const guardado = {
        id: 'p1',
        nombre: 'Temperatura',
        idUnidad: 'u1',
        resolucionEnCero: false,
        pruebas: [
          {
            forma: 'EXACTITUD',
            repeticiones: 1,
            puntos: [
              { valor: null, emp: 3, empInterpolado: false },
              { emp: 3, empInterpolado: false },
              { valor: 40, emp: 3, empInterpolado: false },
            ],
          },
        ],
      };
      const enEdicionDelGuardado = enEdicion(guardado as never);

      expect(enEdicionDelGuardado.pruebas[0].puntos.map((p) => p.valor)).toEqual(['', '', '40']);

      const enviada = aPeticion(plantilla(enEdicionDelGuardado));

      expect(enviada.parametros?.[0].id).toBe('p1');
      expect(enviada.parametros?.[0].pruebas?.[0].puntos?.map((p) => p.valor)).toEqual([
        undefined,
        undefined,
        40,
      ]);
    });

    it('las posiciones siguen sin valor y con su nombre, aunque el nominal sea opcional', () => {
      const posiciones = plantilla(
        parametro('M', {
          pruebas: [
            prueba({
              forma: 'POSICIONES',
              carga: '60',
              puntos: [
                { ...punto('', '1'), posicion: ' Centro ' },
                { ...punto('', '1'), posicion: '' },
              ],
            }),
          ],
        }),
      );

      expect(problemasDe(posiciones).join(' ')).toContain('la posición 2 necesita su nombre');

      posiciones.parametros[0].pruebas[0].puntos[1].posicion = 'Atrás';

      expect(problemasDe(posiciones)).toEqual([]);
      expect(aPeticion(posiciones).parametros?.[0].pruebas?.[0].puntos).toEqual([
        { valor: undefined, posicion: 'Centro', emp: 1, empInterpolado: false },
        { valor: undefined, posicion: 'Atrás', emp: 1, empInterpolado: false },
      ]);
    });

    it('sin parámetros no se guarda: una lista vacía ya no retira (V75)', () => {
      expect(problemasDe({ nombre: 'X', metodo: 'algo', parametros: [] })).toContain(
        'Una calibración necesita al menos un parámetro.',
      );
    });

    it('el nombre de la calibración es obligatorio, viaja recortado y tiene como mucho 120', () => {
      expect(problemasDe({ ...plantilla(parametro('T')), nombre: '  ' })).toContain(
        'Escriba el nombre de la calibración.',
      );
      expect(problemasDe({ ...plantilla(parametro('T')), nombre: 'a'.repeat(120) })).toEqual([]);
      expect(
        problemasDe({ ...plantilla(parametro('T')), nombre: 'a'.repeat(121) }).join(' '),
      ).toContain('como mucho 120 caracteres');
      expect(aPeticion({ ...plantilla(parametro('T')), nombre: ' Gramera ' }).nombre).toBe(
        'Gramera',
      );
    });

    it('sin método no se guarda, aunque tenga parámetros', () => {
      expect(problemasDe({ ...plantilla(parametro('T')), metodo: ' ' }).join(' ')).toContain(
        'Escriba el método de calibración',
      );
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
      expect(resumenDePrueba(prueba({ puntos: [punto('abc', '0,3')] }), '°C')).toBe(
        'Exactitud · 1 punto · EMP ±0,3 °C',
      );
    });

    it('con todos los puntos libres lo dice la cuenta, sin rango', () => {
      expect(
        resumenDePrueba(prueba({ puntos: [punto('', '3'), punto('', '3'), punto('', '3')] }), '°C'),
      ).toBe('Exactitud · 3 puntos libres · EMP ±3 °C');
      expect(
        resumenDePrueba(
          prueba({ forma: 'REPETIBILIDAD', repeticiones: '10', puntos: [punto('', '3')] }),
          '°C',
        ),
      ).toBe('Repetibilidad · 1 punto libre × 10 lecturas · EMP ±3 °C');
    });

    it('con puntos libres y con nominal, el rango es el de los nominales y se cuentan los libres', () => {
      expect(
        resumenDePrueba(
          prueba({ puntos: [punto('40', '3'), punto('', '3'), punto('70', '3'), punto('', '3')] }),
          '%HR',
        ),
      ).toBe('Exactitud · 4 puntos · 40 a 70 %HR · 2 libres · EMP ±3 %HR');
      expect(
        resumenDePrueba(prueba({ puntos: [punto('25', '0,3'), punto('', '0,3')] }), '°C'),
      ).toBe('Exactitud · 2 puntos · 25 °C · 1 libre · EMP ±0,3 °C');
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

  describe('el EMP del parámetro (2026-12-14, decidido por el usuario)', () => {
    const conGlobal = (emp: string, ...pruebas: PruebaEnEdicion[]) =>
      plantilla(parametro('M', { emp, pruebas }));

    it('al guardar se escribe en cada punto y cada posición de las pruebas que no lo cambian', () => {
      const enviada = aPeticion(
        conGlobal(
          '1,5',
          prueba({ empPorPunto: false, puntos: [punto('40', ''), punto('80', '9')] }),
          prueba({
            forma: 'POSICIONES',
            carga: '60',
            empPorPunto: false,
            puntos: [
              { ...punto('', ''), posicion: 'Centro' },
              { ...punto('', ''), posicion: 'Atrás' },
            ],
          }),
        ),
      );

      expect(enviada.parametros[0].pruebas[0].puntos.map((p) => p.emp)).toEqual([1.5, 1.5]);
      expect(enviada.parametros[0].pruebas[1].puntos.map((p) => p.emp)).toEqual([1.5, 1.5]);
    });

    it('una prueba con «EMP distinto por punto» manda el de cada punto', () => {
      const enviada = aPeticion(
        conGlobal(
          '1',
          prueba({ empPorPunto: true, puntos: [punto('40', '1'), punto('120', '2')] }),
        ),
      );

      expect(enviada.parametros[0].pruebas[0].puntos.map((p) => p.emp)).toEqual([1, 2]);
    });

    it('es obligatorio y mayor que cero en cuanto una prueba lo usa', () => {
      for (const malo of ['', '0', 'x']) {
        expect(
          problemasDe(conGlobal(malo, prueba({ empPorPunto: false }))).join(' '),
          malo,
        ).toContain('«M» necesita su EMP, mayor que cero.');
      }
      expect(problemasDe(conGlobal('0,5', prueba({ empPorPunto: false })))).toEqual([]);
    });

    it('sin «EMP distinto por punto» el EMP de cada punto no se mira', () => {
      expect(
        problemasDe(conGlobal('1', prueba({ empPorPunto: false, puntos: [punto('40', '')] }))),
      ).toEqual([]);
    });

    it('al abrir lo guardado sale el más repetido, y la prueba con alguno distinto se abre por punto', () => {
      const temperatura = enEdicion(TERMOHIGROMETRO.parametros[0] as never);
      const humedad = enEdicion(TERMOHIGROMETRO.parametros[1] as never);

      expect(temperatura.emp).toBe('0,5');
      expect(temperatura.pruebas.map((p) => p.empPorPunto)).toEqual([true, false]);
      expect(humedad.emp).toBe('3');
      expect(humedad.pruebas.map((p) => p.empPorPunto)).toEqual([false]);
    });

    it('el resumen de una prueba plegada dice el EMP del parámetro si no lo cambia', () => {
      expect(
        resumenDePrueba(prueba({ empPorPunto: false, puntos: [punto('25', '')] }), '°C', '0,3'),
      ).toBe('Exactitud · 1 punto · 25 °C · EMP ±0,3 °C');
    });
  });

  describe('las familias (V75)', () => {
    it('son dos, fijas: balanzas con «Masa» y posiciones, termometría con nombre libre y sin plato', () => {
      expect(FAMILIAS.map((f) => [f.codigo, f.nombre])).toEqual([
        ['BALANZAS', 'Balanzas, básculas y grameras'],
        ['TERMOMETRIA', 'Termohigrómetros y termómetros'],
      ]);
      expect(FAMILIAS.map((f) => [f.parametroFijo, f.admitePosiciones])).toEqual([
        ['Masa', true],
        [null, false],
      ]);
    });

    it('una prueba nueva nace con un punto; las posiciones, con las que les pasen', () => {
      const fb = TestBed.inject(FormBuilder).nonNullable;

      expect(grupoDePrueba(fb, 'EXACTITUD').controls.puntos.length).toBe(1);
      expect(grupoDePrueba(fb, 'REPETIBILIDAD').controls.puntos.length).toBe(1);
      expect(grupoDePrueba(fb, 'POSICIONES', { puntos: [{}, {}] }).controls.puntos.length).toBe(2);
    });

    it('con dos EMP que se repiten lo mismo, el del parámetro es el primero, y la prueba va por punto', () => {
      const editado = enEdicion({
        id: 'p1',
        nombre: 'Temperatura',
        idUnidad: 'celsius',
        pruebas: [
          {
            forma: 'EXACTITUD',
            repeticiones: 1,
            puntos: [
              { valor: 10, emp: 1, empInterpolado: true },
              { valor: 20, emp: 2 },
            ],
          },
        ],
      });

      expect(editado.emp).toBe('1');
      expect(editado.pruebas[0].puntos.map((p) => p.empInterpolado)).toEqual([true, false]);
      expect(editado.pruebas[0].empPorPunto).toBe(true);
    });

    it('una unidad sin identificador no da un parámetro: se guardaría sin unidad', () => {
      expect(
        parametroDeTermometria(
          { simbolo: '°C', magnitud: 'Temperatura', codigoMagnitud: 'temperatura' } as never,
          [],
        ),
      ).toBeNull();
    });

    it('el EMP del parámetro es el más repetido entre los puntos que lo tienen, sin contar los vacíos', () => {
      const editado = enEdicion({
        id: 'p1',
        nombre: 'Temperatura',
        idUnidad: 'celsius',
        pruebas: [
          {
            forma: 'EXACTITUD',
            repeticiones: 1,
            puntos: [{ valor: 10 }, { valor: 20, emp: null }, { valor: 30, emp: 0.5 }],
          },
        ],
      } as never);

      expect(editado.emp).toBe('0,5');
    });

    it('la humedad relativa se llama así aunque su magnitud diga otra cosa, y el nombre se recorta', () => {
      const humedad = {
        id: 'hr',
        simbolo: '%HR',
        magnitud: 'Humedad',
        codigoMagnitud: 'humedad_relativa',
      };
      expect(parametroDeTermometria(humedad, [])?.nombre).toBe('Humedad relativa');

      const larga = {
        id: 'x',
        simbolo: 'x',
        magnitud: 'M'.repeat(90),
        codigoMagnitud: 'temperatura',
      };
      expect(parametroDeTermometria(larga, [])?.nombre).toHaveLength(80);
    });

    it('una repetibilidad nueva pide 10 lecturas; las demás, una', () => {
      const fb = TestBed.inject(FormBuilder).nonNullable;

      expect(grupoDePrueba(fb, 'REPETIBILIDAD').controls.repeticiones.value).toBe('10');
      expect(grupoDePrueba(fb, 'EXACTITUD').controls.repeticiones.value).toBe('1');
    });

    it('en balanzas «Masa» es el único parámetro: dos ya no valen, aunque se llamen igual', () => {
      const dos = plantilla(parametro('Masa', { emp: '1' }), parametro('Masa', { emp: '1' }));

      expect(problemasDe(dos, 'BALANZAS')).toContain(
        'En balanzas, básculas y grameras el único parámetro es «Masa».',
      );
    });

    it('dos parámetros con el mismo nombre en otra caja también se repiten', () => {
      expect(problemasDe(plantilla(parametro('temperatura'), parametro('Temperatura')))).toContain(
        'Dos parámetros se llaman «Temperatura».',
      );
    });

    it('la petición recorta el método, y fuera de su prueba no lleva repeticiones, carga ni posición', () => {
      const peticion = aPeticion({
        ...plantilla(
          parametro('Temperatura', {
            pruebas: [
              prueba({
                repeticiones: '3',
                carga: '5',
                puntos: [{ ...punto(), posicion: 'Centro' }],
              }),
            ],
          }),
        ),
        metodo: '  Comparación directa  ',
      });
      const [exactitud] = peticion.parametros![0].pruebas!;

      expect(peticion.metodo).toBe('Comparación directa');
      expect(exactitud.repeticiones).toBe(1);
      expect(exactitud.carga).toBeUndefined();
      expect(exactitud.puntos![0].posicion).toBeUndefined();

      // Y al revés: una posición no lleva valor nominal, aunque se haya escrito.
      const posiciones = aPeticion(
        plantilla(
          parametro('Masa', {
            pruebas: [
              prueba({
                forma: 'POSICIONES',
                carga: '5',
                puntos: [{ ...punto('10'), posicion: 'Centro' }],
              }),
            ],
          }),
        ),
      ).parametros![0].pruebas![0];
      expect(posiciones.puntos![0].valor).toBeUndefined();
      expect(posiciones.puntos![0].posicion).toBe('Centro');
    });

    it('una prueba de posiciones con una sola posición pide dos', () => {
      const una = plantilla(
        parametro('Masa', {
          pruebas: [
            prueba({
              forma: 'POSICIONES',
              carga: '5',
              puntos: [{ ...punto(''), posicion: 'Centro' }],
            }),
          ],
        }),
      );

      expect(problemasDe(una)).toContain(
        'La prueba de posiciones de «Masa» necesita al menos 2 posiciones.',
      );
    });

    it('el resumen dice el rango de los EMP de cada punto', () => {
      expect(
        resumenDePrueba(prueba({ puntos: [punto('10', '0,5'), punto('20', '1')] }), '°C'),
      ).toContain('EMP ±0,5 a ±1 °C');
    });

    it('la regla del alcance no se dibuja con todo en cero', () => {
      expect(reglaDelAlcance([0, 0])).toBeNull();
    });

    it('una familia que no se conoce se trata como termometría, la que no dibuja plato', () => {
      expect(familia('OTRA').codigo).toBe('TERMOMETRIA');
      expect(familia(null).codigo).toBe('TERMOMETRIA');
      expect(familia('BALANZAS').codigo).toBe('BALANZAS');
    });

    it('la termometría nace en °C aunque el catálogo dé antes otra unidad de temperatura', () => {
      const unidades = [
        { id: 'kelvin', simbolo: 'K', magnitud: 'Temperatura', codigoMagnitud: 'temperatura' },
        { id: 'celsius', simbolo: '°C', magnitud: 'Temperatura', codigoMagnitud: 'temperatura' },
      ];

      expect(estructuraInicial('TERMOMETRIA', 'Termómetro', unidades).parametros[0].idUnidad).toBe(
        'celsius',
      );
    });

    it('dos nombres vacíos no son el mismo nombre: no hay calibración repetida sin nombre', () => {
      expect(mismoNombre('', '')).toBe(false);
      expect(mismoNombre('  ', null)).toBe(false);
      expect(mismoNombre(' Báscula ', 'báscula')).toBe(true);
    });

    it('cada una ofrece solo las unidades de sus magnitudes', () => {
      expect(unidadesDe('BALANZAS', UNIDADES).map((u) => u.simbolo)).toEqual(['g', 'kg']);
      expect(unidadesDe('TERMOMETRIA', UNIDADES).map((u) => u.simbolo)).toEqual(['°C', '%HR']);
    });

    it('una balanza nace con Masa en kg, la resolución en cero, cinco puntos, las cinco posiciones y la repetibilidad', () => {
      const nace = estructuraInicial(
        'BALANZAS',
        'Báscula de piso',
        unidadesDe('BALANZAS', UNIDADES),
      );
      const [masa] = nace.parametros;

      expect(nace.nombre).toBe('Báscula de piso');
      expect(nace.parametros).toHaveLength(1);
      expect(masa.nombre).toBe('Masa');
      expect(masa.idUnidad).toBe('kg');
      expect(masa.resolucionEnCero).toBe(true);
      expect(masa.pruebas.map((p) => [p.forma, p.puntos.length, p.repeticiones])).toEqual([
        ['EXACTITUD', 5, '1'],
        ['POSICIONES', 5, '1'],
        ['REPETIBILIDAD', 3, '10'],
      ]);
      expect(masa.pruebas[1].carga).toBe('');
      expect(masa.pruebas[1].puntos.map((p) => p.posicion)).toEqual([
        'Centro',
        'Adelante, izquierda',
        'Atrás, izquierda',
        'Atrás, derecha',
        'Adelante, derecha',
      ]);
      expect(masa.pruebas[0].puntos.every((p) => p.valor === '')).toBe(true);
    });

    it('un termómetro nace con Temperatura en °C y cinco puntos libres', () => {
      const nace = estructuraInicial('TERMOMETRIA', 'IR', unidadesDe('TERMOMETRIA', UNIDADES));
      const [temperatura] = nace.parametros;

      expect(temperatura.nombre).toBe('Temperatura');
      expect(temperatura.idUnidad).toBe('c');
      expect(temperatura.resolucionEnCero).toBe(false);
      expect(temperatura.pruebas.map((p) => [p.forma, p.puntos.length])).toEqual([
        ['EXACTITUD', 5],
      ]);
      expect(temperatura.pruebas[0].puntos.every((p) => p.valor === '')).toBe(true);
    });

    it('al añadir en termometría, %HR nace «Humedad relativa» y °C «Temperatura», o «Temperatura 2» si ya hay una', () => {
      const [c, hr] = unidadesDe('TERMOMETRIA', UNIDADES);

      expect(parametroDeTermometria(hr, ['Temperatura'])!.nombre).toBe('Humedad relativa');
      expect(parametroDeTermometria(c, [])!.nombre).toBe('Temperatura');
      expect(parametroDeTermometria(c, ['Temperatura'])!.nombre).toBe('Temperatura 2');
      expect(parametroDeTermometria(c, ['temperatura', 'Temperatura 2'])!.nombre).toBe(
        'Temperatura 3',
      );
      expect(parametroDeTermometria(hr, [])!.pruebas[0].puntos).toHaveLength(5);
    });

    it('en balanzas, dos parámetros o uno que no se llama «Masa» no se guardan', () => {
      const masa = parametro('Masa', { emp: '1' });

      expect(problemasDe(plantilla(masa), 'BALANZAS')).toEqual([]);
      expect(problemasDe(plantilla(parametro('Peso')), 'BALANZAS').join(' ')).toContain(
        'el único parámetro es «Masa»',
      );
      expect(problemasDe(plantilla(masa, parametro('Otra')), 'BALANZAS').join(' ')).toContain(
        'el único parámetro es «Masa»',
      );
    });

    it('en termometría la prueba de posiciones no se guarda', () => {
      const conPlato = plantilla(
        parametro('T', {
          pruebas: [
            prueba({
              forma: 'POSICIONES',
              carga: '1',
              puntos: [
                { ...punto(), posicion: 'a' },
                { ...punto(), posicion: 'b' },
              ],
            }),
          ],
        }),
      );

      expect(problemasDe(conPlato, 'TERMOMETRIA').join(' ')).toContain(
        'no lleva prueba de posiciones',
      );
      expect(problemasDe(conPlato, 'BALANZAS').join(' ')).not.toContain('posiciones.');
    });
  });

  describe('la regla del alcance (maqueta «Cal-A-Editor»)', () => {
    it('con 40 a 120 kg va de 0 a 150, rotulada cada 50 y con una marca cada 10', () => {
      const regla = reglaDelAlcance([40, 60, 80, 100, 120])!;

      expect(regla.tope).toBe(150);
      expect(regla.rotulos).toEqual([0, 50, 100, 150]);
      expect(regla.marcas).toHaveLength(16);
      expect(regla.marcas[1]).toBe(10);
      expect(regla.marcas[15]).toBe(150);
      expect(regla.puntos.map((p) => p.numero)).toEqual([1, 2, 3, 4, 5]);
    });

    it('el tope es tres veces un número redondo —1, 2 o 5 × 10ⁿ— que llega al más alto', () => {
      expect(reglaDelAlcance([100, 5000])!.tope).toBe(6000);
      expect(reglaDelAlcance([30])!.tope).toBe(30);
      expect(reglaDelAlcance([31])!.tope).toBe(60);
      expect(reglaDelAlcance([0.5])!.tope).toBe(0.6);
      expect(reglaDelAlcance([0.5])!.rotulos).toEqual([0, 0.2, 0.4, 0.6]);
    });

    it('sin puntos con valor —todos libres— no se pinta; los libres no se dibujan', () => {
      expect(reglaDelAlcance([null, null, null])).toBeNull();
      expect(reglaDelAlcance([])).toBeNull();
      expect(reglaDelAlcance([null, 20, null])!.puntos).toEqual([{ numero: 2, valor: 20 }]);
    });

    it('con un nominal negativo no se pinta: una regla desde 0 no lo puede poner en su sitio', () => {
      expect(reglaDelAlcance([-20, 0, 20])).toBeNull();
    });
  });
});

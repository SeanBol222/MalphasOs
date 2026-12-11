import { ComponentFixture } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import {
  ID_CELSIUS,
  ID_TIPO,
  MAGNITUDES,
  PATRONES,
  UNIDADES,
  URL_MAGNITUDES,
  URL_PATRONES,
  URL_TIPOS,
  URL_UNIDADES_DE,
  TIPOS,
} from './catalogo';
import { responderA } from './pantalla';

/**
 * La plantilla de calibración de un tipo (V70, 2026-12-10), tan rica como el contrato: dos parámetros, tres
 * formas de prueba, la carga de las posiciones, un EMP interpolado, un patrón con incertidumbre en una
 * unidad y otro sin ninguna. Un doble más pobre que el contrato esconde justo lo que falta.
 */

export const URL_PLANTILLA = `${URL_TIPOS}/${ID_TIPO}/calibration-template`;
/** Los patrones admitidos de cada parámetro de la plantilla de un tipo: la ruta que lee también la captura. */
export const urlPatronesDeParametros = (idTipo: string) =>
  `${URL_TIPOS}/${idTipo}/calibration-template/reference-standards`;
export const URL_PATRONES_DE_PARAMETROS = urlPatronesDeParametros(ID_TIPO);
export const URL_ASIGNAR_A_PARAMETRO = (idParametro: string) =>
  `${URL_TIPOS}/${ID_TIPO}/calibration-parameters/${idParametro}/reference-standards`;
export const URL_INCERTIDUMBRES = (idPatron: string) => `${URL_PATRONES}/${idPatron}/uncertainties`;

export const ID_MASA = 'mag-masa';
export const ID_KG = 'uni-kg';

export const MAGNITUDES_DE_CALIBRACION = [
  ...MAGNITUDES,
  { id: ID_MASA, codigo: 'masa', nombre: 'Masa' },
];

export const UNIDADES_DE_CALIBRACION: Readonly<
  Record<string, { id: string; simbolo: string; nombre: string }[]>
> = {
  ...UNIDADES,
  [ID_MASA]: [{ id: ID_KG, simbolo: 'kg', nombre: 'kilogramo' }],
};

export const ID_PARAMETRO_TEMPERATURA = 'par-temperatura';
export const ID_PARAMETRO_MASA = 'par-masa';

export const PLANTILLA = {
  idTipoEquipo: ID_TIPO,
  metodo: 'Comparación directa frente a un patrón calibrado por un laboratorio acreditado.',
  parametros: [
    {
      id: ID_PARAMETRO_TEMPERATURA,
      nombre: 'Temperatura',
      idUnidad: ID_CELSIUS,
      orden: 1,
      resolucionEnCero: false,
      pruebas: [
        {
          id: 'pru-exactitud',
          forma: 'EXACTITUD',
          repeticiones: 1,
          puntos: [
            { id: 'pun1', orden: 1, valor: 10, emp: 0.5, empInterpolado: false },
            { id: 'pun2', orden: 2, valor: 20, emp: 0.5, empInterpolado: false },
            { id: 'pun3', orden: 3, valor: 30, emp: 0.75, empInterpolado: true },
          ],
        },
        {
          id: 'pru-repetibilidad',
          forma: 'REPETIBILIDAD',
          repeticiones: 10,
          puntos: [{ id: 'pun4', orden: 1, valor: 25, emp: 0.3, empInterpolado: false }],
        },
      ],
    },
    {
      id: ID_PARAMETRO_MASA,
      nombre: 'Masa',
      idUnidad: ID_KG,
      orden: 2,
      resolucionEnCero: true,
      pruebas: [
        {
          id: 'pru-posiciones',
          forma: 'POSICIONES',
          repeticiones: 1,
          carga: 60,
          puntos: [
            { id: 'pos1', orden: 1, posicion: 'Centro', emp: 1, empInterpolado: false },
            {
              id: 'pos2',
              orden: 2,
              posicion: 'Adelante, izquierda',
              emp: 1,
              empInterpolado: false,
            },
          ],
        },
      ],
    },
  ],
};

/** Un tipo que no se calibra: el servidor responde 200 con la plantilla vacía, sin método. */
export const PLANTILLA_VACIA = { idTipoEquipo: ID_TIPO, parametros: [] };

export const PATRONES_DE_PARAMETROS = [
  { idParametro: ID_PARAMETRO_TEMPERATURA, patrones: ['pat2'] },
  { idParametro: ID_PARAMETRO_MASA, patrones: [] },
];

/** Los patrones del catálogo, con lo que su certificado declara: pat1 en kg, pat2 en °C, pat3 nada. */
export const PATRONES_CON_INCERTIDUMBRE = PATRONES.map((patron) => ({
  ...patron,
  incertidumbres:
    patron.id === 'pat1'
      ? [{ idUnidad: ID_KG, incertidumbre: 0.002, factorCobertura: 2 }]
      : patron.id === 'pat2'
        ? [{ idUnidad: ID_CELSIUS, incertidumbre: 0.3, factorCobertura: 2 }]
        : [],
}));

/**
 * Responde, una a una, a las consultas que abre la página de la plantilla de un tipo: el tipo, la
 * plantilla, los patrones de cada parámetro, el catálogo de patrones y las unidades por magnitud.
 */
export async function abrirLaPlantilla(
  fixture: ComponentFixture<unknown>,
  http: HttpTestingController,
  plantilla: object = PLANTILLA,
  admitidos: object[] = PATRONES_DE_PARAMETROS,
): Promise<void> {
  fixture.detectChanges();
  await responderA(fixture, http, `${URL_TIPOS}/${ID_TIPO}`, TIPOS[0]);
  await responderA(fixture, http, URL_PLANTILLA, plantilla);
  await responderA(fixture, http, URL_PATRONES_DE_PARAMETROS, admitidos);
  await responderA(fixture, http, URL_PATRONES, PATRONES_CON_INCERTIDUMBRE);
  await responderALasUnidades(fixture, http);
}

/** Las magnitudes y, cuando llegan, las unidades de cada una. */
export async function responderALasUnidades(
  fixture: ComponentFixture<unknown>,
  http: HttpTestingController,
): Promise<void> {
  await responderA(fixture, http, URL_MAGNITUDES, MAGNITUDES_DE_CALIBRACION);
  for (const magnitud of MAGNITUDES_DE_CALIBRACION) {
    await responderA(
      fixture,
      http,
      URL_UNIDADES_DE(magnitud.id),
      UNIDADES_DE_CALIBRACION[magnitud.id],
    );
  }
}

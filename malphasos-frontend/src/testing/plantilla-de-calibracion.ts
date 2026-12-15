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
} from './catalogo';
import { responderA } from './pantalla';

/**
 * Las calibraciones del catálogo (V70; compartidas desde V75, 2026-12-14), tan ricas como el contrato del
 * diseño: una de cada familia, con dos parámetros en termometría, las tres formas de prueba en balanzas, la
 * carga de las posiciones, un EMP interpolado, un punto con un EMP distinto, un patrón con incertidumbre en
 * una unidad y otro sin ninguna. Un doble más pobre que el contrato esconde justo lo que falta.
 */

const API = 'http://localhost:8081/v1/api';

export const URL_CALIBRACIONES = `${API}/calibration-templates`;
export const urlCalibracionDelCatalogo = (id: string) => `${URL_CALIBRACIONES}/${id}`;
export const URL_TIPOS_PARA_CALIBRAR = `${URL_CALIBRACIONES}/equipment-types`;
export const urlPatronesDeLaCalibracion = (id: string) =>
  `${URL_CALIBRACIONES}/${id}/reference-standards`;
export const urlAsignarAParametro = (idCalibracion: string, idParametro: string) =>
  `${URL_CALIBRACIONES}/${idCalibracion}/parameters/${idParametro}/reference-standards`;

/** La calibración de un tipo: la ruta que se conserva, la que leen el reporte y la edición del tipo. */
export const urlPlantillaDelTipo = (idTipo: string) =>
  `${URL_TIPOS}/${idTipo}/calibration-template`;
export const URL_PLANTILLA = urlPlantillaDelTipo(ID_TIPO);
/** Los patrones admitidos de cada parámetro de la calibración de un tipo: la ruta que lee la captura. */
export const urlPatronesDeParametros = (idTipo: string) =>
  `${URL_TIPOS}/${idTipo}/calibration-template/reference-standards`;
export const URL_PATRONES_DE_PARAMETROS = urlPatronesDeParametros(ID_TIPO);
export const URL_INCERTIDUMBRES = (idPatron: string) => `${URL_PATRONES}/${idPatron}/uncertainties`;

export const ID_MASA = 'mag-masa';
export const ID_KG = 'uni-kg';
export const ID_G = 'uni-g';
export const ID_HUMEDAD = 'mag-humedad';
export const ID_HR = 'uni-hr';

export const MAGNITUDES_DE_CALIBRACION = [
  ...MAGNITUDES,
  { id: ID_MASA, codigo: 'masa', nombre: 'Masa' },
  { id: ID_HUMEDAD, codigo: 'humedad_relativa', nombre: 'Humedad relativa' },
];

export const UNIDADES_DE_CALIBRACION: Readonly<
  Record<string, { id: string; simbolo: string; nombre: string }[]>
> = {
  ...UNIDADES,
  [ID_MASA]: [
    { id: ID_G, simbolo: 'g', nombre: 'gramo' },
    { id: ID_KG, simbolo: 'kg', nombre: 'kilogramo' },
  ],
  [ID_HUMEDAD]: [{ id: ID_HR, simbolo: '%HR', nombre: 'por ciento de humedad relativa' }],
};

// --- Termometría ------------------------------------------------------------------------------

export const ID_TERMOHIGROMETRO = 'cal-termohigrometro';
export const ID_PARAMETRO_TEMPERATURA = 'par-temperatura';
export const ID_PARAMETRO_HUMEDAD = 'par-humedad';

/**
 * Temperatura con exactitud —un punto con un EMP distinto: su prueba se abre por punto— y repetibilidad,
 * y humedad relativa con cinco puntos libres. Dos tipos asociados.
 */
export const TERMOHIGROMETRO = {
  id: ID_TERMOHIGROMETRO,
  nombre: 'Termohigrómetro',
  familia: 'TERMOMETRIA',
  activa: true,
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
          puntos: [{ id: 'pun4', orden: 1, valor: 25, emp: 0.5, empInterpolado: false }],
        },
      ],
    },
    {
      id: ID_PARAMETRO_HUMEDAD,
      nombre: 'Humedad relativa',
      idUnidad: ID_HR,
      orden: 2,
      resolucionEnCero: false,
      pruebas: [
        {
          id: 'pru-humedad',
          forma: 'EXACTITUD',
          repeticiones: 1,
          puntos: [1, 2, 3, 4, 5].map((orden) => ({
            id: `hum${orden}`,
            orden,
            emp: 3,
            empInterpolado: false,
          })),
        },
      ],
    },
  ],
  tipos: [
    { id: ID_TIPO, nombre: 'Termohigrómetro digital', activo: true },
    { id: 't-analogo', nombre: 'Termohigrómetro análogo', activo: true },
  ],
};

// --- Balanzas ---------------------------------------------------------------------------------

export const ID_BASCULA = 'cal-bascula';
export const ID_PARAMETRO_MASA = 'par-masa';

/** «Masa» en kg con las tres pruebas, la resolución también en cero y el mismo EMP en todo. */
export const BASCULA = {
  id: ID_BASCULA,
  nombre: 'Báscula de piso, 40 a 120 kg',
  familia: 'BALANZAS',
  activa: true,
  metodo: 'Comparación directa contra pesas patrón.',
  parametros: [
    {
      id: ID_PARAMETRO_MASA,
      nombre: 'Masa',
      idUnidad: ID_KG,
      orden: 1,
      resolucionEnCero: true,
      pruebas: [
        {
          id: 'pru-masa-exactitud',
          forma: 'EXACTITUD',
          repeticiones: 1,
          puntos: [40, 60, 80, 100, 120].map((valor, i) => ({
            id: `mx${i + 1}`,
            orden: i + 1,
            valor,
            emp: 1,
            empInterpolado: false,
          })),
        },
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
        {
          id: 'pru-masa-repetibilidad',
          forma: 'REPETIBILIDAD',
          repeticiones: 10,
          puntos: [40, 80, 120].map((valor, i) => ({
            id: `mr${i + 1}`,
            orden: i + 1,
            valor,
            emp: 1,
            empInterpolado: false,
          })),
        },
      ],
    },
  ],
  tipos: [{ id: 't-bascula', nombre: 'Báscula digital de piso', activo: true }],
};

/** La de un tipo que no se calibra: el servidor responde 200 con la «sin declarar». */
export const SIN_DECLARAR = {
  id: null,
  nombre: null,
  familia: null,
  activa: false,
  metodo: null,
  parametros: [],
  tipos: [],
};

/** La lista: vigentes, por familia y nombre. */
export const RESUMENES = [
  {
    id: ID_BASCULA,
    nombre: 'Báscula de piso, 40 a 120 kg',
    familia: 'BALANZAS',
    parametros: [{ nombre: 'Masa', unidad: 'kg' }],
    tipos: [{ id: 't-bascula', nombre: 'Báscula digital de piso' }],
    patrones: 3,
  },
  {
    id: 'cal-gramera',
    nombre: 'Gramera, 100 a 5000 g',
    familia: 'BALANZAS',
    parametros: [{ nombre: 'Masa', unidad: 'g' }],
    tipos: [
      { id: 't-gramera-e', nombre: 'Balanza gramera electrónica' },
      { id: 't-gramera-m', nombre: 'Balanza gramera mecánica' },
    ],
    patrones: 0,
  },
  {
    id: ID_TERMOHIGROMETRO,
    nombre: 'Termohigrómetro',
    familia: 'TERMOMETRIA',
    parametros: [
      { nombre: 'Temperatura', unidad: '°C' },
      { nombre: 'Humedad relativa', unidad: '%HR' },
    ],
    tipos: [
      { id: ID_TIPO, nombre: 'Termohigrómetro digital' },
      { id: 't-analogo', nombre: 'Termohigrómetro análogo' },
    ],
    patrones: 1,
  },
  {
    id: 'cal-infrarrojo',
    nombre: 'Termómetro infrarrojo',
    familia: 'TERMOMETRIA',
    parametros: [{ nombre: 'Temperatura', unidad: '°C' }],
    tipos: [],
    patrones: 1,
  },
];

/**
 * Los tipos vigentes para asociar, con su situación: en esta, en otra, en ninguna, y uno con borradores
 * abiertos con datos que no se puede mover.
 */
export const TIPOS_PARA_CALIBRAR = [
  {
    id: 't-bascula',
    nombre: 'Báscula digital de piso',
    calibracion: { id: ID_BASCULA, nombre: 'Báscula de piso, 40 a 120 kg' },
    borradoresAbiertos: 0,
  },
  { id: 't-plataforma', nombre: 'Báscula de plataforma', calibracion: null, borradoresAbiertos: 0 },
  { id: 't-gancho', nombre: 'Báscula de gancho', calibracion: null, borradoresAbiertos: 0 },
  // Uno es el nombre entero del otro a medio escribir: escribir «termometro» no puede elegir el primero.
  { id: 't-termometro', nombre: 'Termómetro', calibracion: null, borradoresAbiertos: 0 },
  {
    id: 't-infrarrojo',
    nombre: 'Termómetro infrarrojo',
    calibracion: null,
    borradoresAbiertos: 0,
  },
  {
    id: 't-analoga',
    nombre: 'Báscula análoga de piso',
    calibracion: { id: 'cal-analoga', nombre: 'Báscula análoga de piso, 20 a 120 kg' },
    borradoresAbiertos: 0,
  },
  {
    id: 't-bebe',
    nombre: 'Báscula pesa bebé digital',
    calibracion: { id: 'cal-bebe', nombre: 'Pesa bebé, 0 a 20 kg' },
    borradoresAbiertos: 2,
  },
  {
    id: 't-gramera-e',
    nombre: 'Balanza gramera electrónica',
    calibracion: { id: 'cal-gramera', nombre: 'Gramera, 100 a 5000 g' },
    borradoresAbiertos: 0,
  },
  // Los dos del termohigrómetro: el digital con un borrador abierto con datos, que no sale.
  {
    id: ID_TIPO,
    nombre: 'Termohigrómetro digital',
    calibracion: { id: ID_TERMOHIGROMETRO, nombre: 'Termohigrómetro' },
    borradoresAbiertos: 1,
  },
  {
    id: 't-analogo',
    nombre: 'Termohigrómetro análogo',
    calibracion: { id: ID_TERMOHIGROMETRO, nombre: 'Termohigrómetro' },
    borradoresAbiertos: 0,
  },
];

export const PATRONES_DE_LA_TERMOMETRIA = [
  { idParametro: ID_PARAMETRO_TEMPERATURA, patrones: ['pat2'] },
  { idParametro: ID_PARAMETRO_HUMEDAD, patrones: [] },
];

export const PATRONES_DE_LA_BASCULA = [{ idParametro: ID_PARAMETRO_MASA, patrones: ['pat1'] }];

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
 * Responde, una a una, a las consultas que abre el editor de una calibración guardada: la calibración, los
 * patrones de cada parámetro, el catálogo de patrones, las unidades por magnitud y los tipos vigentes con
 * su situación.
 */
export async function abrirLaCalibracion(
  fixture: ComponentFixture<unknown>,
  http: HttpTestingController,
  calibracion: { id: string | null } & object = TERMOHIGROMETRO,
  admitidos: object[] = PATRONES_DE_LA_TERMOMETRIA,
  tiposParaCalibrar: object[] = TIPOS_PARA_CALIBRAR,
): Promise<void> {
  fixture.detectChanges();
  await responderA(fixture, http, urlCalibracionDelCatalogo(calibracion.id!), calibracion);
  await responderA(fixture, http, urlPatronesDeLaCalibracion(calibracion.id!), admitidos);
  await responderA(fixture, http, URL_PATRONES, PATRONES_CON_INCERTIDUMBRE);
  await responderALasUnidades(fixture, http);
  await responderA(fixture, http, URL_TIPOS_PARA_CALIBRAR, tiposParaCalibrar);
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

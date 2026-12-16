import { Calibracion, ParametroDeCalibracion, PatronDeCalibracion } from '../app/core/api/tipos';
import { PuntoConTomas } from '../app/features/report/calibracion/calibracion-api';
import { URL_REPORTES } from './reportes';

/**
 * Las calibraciones de las pruebas (lote 3, 2026-12-11), tan ricas como el contrato: puntos libres, puntos
 * con valor nominal y posiciones; un punto de repetibilidad completo y otro a medias; uno no conforme y uno
 * conforme con «*». Un doble más pobre que el contrato esconde justo lo que falta, y es la lección que este
 * proyecto ya pagó con el nombre del modelo.
 *
 * <p>Los valores impresos son el texto exacto que el servidor imprime, con sus ceros: «0.30», y la pantalla
 * enseña «±0,30» sin hacer ninguna cuenta.
 */

export const urlCalibracion = (id: string) => `${URL_REPORTES}/${id}/calibration`;
export const urlCondiciones = (id: string) => `${urlCalibracion(id)}/conditions`;
export const urlParametro = (id: string, idParametro: string) =>
  `${urlCalibracion(id)}/parameters/${idParametro}`;
export const urlPatronesDelParametro = (id: string, idParametro: string) =>
  `${urlParametro(id, idParametro)}/reference-standards`;

export const ID_TEMPERATURA_CAL = 'par-t';
export const ID_HUMEDAD_CAL = 'par-h';
export const ID_MASA_CAL = 'par-m';

export const PATRON_TA218B: PatronDeCalibracion = {
  id: 'pat-ta218b',
  desdeOrden: true,
  copiado: '2026-12-11',
  nombre: 'Termohigrómetro TA218B',
  marca: 'THERMO METER',
  serie: '11060',
  certificado: 'CC 485407',
  vencimiento: '2099-11-10',
  codigoInterno: '3181',
  incertidumbre: 0.3,
  factorCobertura: 2,
  uTipica: 0.15,
  vigente: true,
  otraUnidad: false,
};

/** Un resultado del servidor; lo impreso, como el texto exacto del informe. */
function resultado(
  conforme: boolean,
  marcado: boolean,
  impreso: {
    media: string;
    mediaPatron?: string;
    error: string;
    desviacion?: string;
    uExpandida: string;
  },
) {
  return {
    media: Number(impreso.media),
    error: Number(impreso.error),
    desviacion: impreso.desviacion === undefined ? undefined : Number(impreso.desviacion),
    lecturas: 1,
    uRepetibilidad: 0,
    uPatron: 0.15,
    uResolucion: 0.0289,
    uResolucionEnCero: 0,
    uCombinada: 0.153,
    uExpandida: Number(impreso.uExpandida),
    conforme,
    marcado,
    impreso,
  };
}

/**
 * La repetibilidad de la temperatura, con el patrón en cada toma (lote C, 2026-12-15): R1 con sus tres tomas
 * completas y juzgado por el servidor, R2 con dos de tres. Van aparte porque el contrato generado todavía no
 * trae `lecturasPatron` ni `mediaPatron`.
 */
export const REPETIBILIDAD_POR_TOMA: PuntoConTomas[] = [
  {
    id: 'pt-r1',
    orden: 1,
    emp: 3,
    empInterpolado: false,
    referencia: 18.03,
    lecturasPatron: [
      { secuencia: 1, valor: 18 },
      { secuencia: 2, valor: 18 },
      { secuencia: 3, valor: 18.1 },
    ],
    lecturas: [
      { secuencia: 1, valor: 19 },
      { secuencia: 2, valor: 19.1 },
      { secuencia: 3, valor: 19 },
    ],
    completo: true,
    // «Conforme *»: |E| ≤ EMP, pero |E| + U lo pasa. La U se imprime «0.30», con su cero.
    resultado: resultado(true, true, {
      media: '19.03',
      mediaPatron: '18.03',
      error: '1.00',
      desviacion: '0.10',
      uExpandida: '0.30',
    }),
  },
  {
    id: 'pt-r2',
    orden: 2,
    emp: 3,
    empInterpolado: false,
    lecturasPatron: [
      { secuencia: 1, valor: 21 },
      { secuencia: 2, valor: 21.1 },
    ],
    lecturas: [
      { secuencia: 1, valor: 22.1 },
      { secuencia: 2, valor: 22 },
    ],
    completo: false,
  },
];

/** La temperatura de un termohigrómetro: puntos libres, en exactitud y en repetibilidad. */
export const TEMPERATURA: ParametroDeCalibracion = {
  id: ID_TEMPERATURA_CAL,
  nombre: 'Temperatura',
  idUnidad: 'uni-celsius',
  unidad: '°C',
  resolucionEnCero: false,
  resolucion: 0.1,
  resolucionAnterior: 0.1,
  obsoleto: false,
  patrones: [PATRON_TA218B],
  pruebas: [
    {
      id: 'pr-tx',
      forma: 'EXACTITUD',
      repeticiones: 1,
      puntos: [
        {
          id: 'pt-x1',
          orden: 1,
          emp: 3,
          empInterpolado: false,
          lecturaPatron: 15.2,
          referencia: 15.2,
          lecturas: [{ secuencia: 1, valor: 16.1 }],
          completo: true,
          resultado: resultado(true, false, { media: '16.10', error: '0.90', uExpandida: '0.31' }),
        },
        {
          id: 'pt-x2',
          orden: 2,
          emp: 3,
          empInterpolado: false,
          lecturaPatron: 21.4,
          referencia: 21.4,
          lecturas: [{ secuencia: 1, valor: 25.5 }],
          completo: true,
          resultado: resultado(false, false, { media: '25.50', error: '4.10', uExpandida: '0.31' }),
        },
        {
          id: 'pt-x3',
          orden: 3,
          emp: 3,
          empInterpolado: false,
          lecturas: [],
          completo: false,
        },
      ],
    },
    {
      id: 'pr-tr',
      forma: 'REPETIBILIDAD',
      repeticiones: 3,
      puntos: REPETIBILIDAD_POR_TOMA,
    },
  ],
};

/** La humedad: puntos con valor nominal y un EMP distinto en cada uno; sin resolución ni patrón todavía. */
export const HUMEDAD: ParametroDeCalibracion = {
  id: ID_HUMEDAD_CAL,
  nombre: 'Humedad relativa',
  idUnidad: 'uni-hr',
  unidad: '%HR',
  resolucionEnCero: false,
  resolucionAnterior: 1,
  obsoleto: false,
  patrones: [],
  pruebas: [
    {
      id: 'pr-hx',
      forma: 'EXACTITUD',
      repeticiones: 1,
      puntos: [
        {
          id: 'ph-1',
          orden: 1,
          valor: 30,
          emp: 3,
          empInterpolado: false,
          referencia: 30,
          lecturas: [],
          completo: false,
        },
        {
          id: 'ph-2',
          orden: 2,
          valor: 60,
          emp: 5,
          empInterpolado: true,
          referencia: 60,
          lecturas: [],
          completo: false,
        },
      ],
    },
  ],
};

/** La masa de una báscula: la prueba de posiciones, con su carga, y una exactitud con nominales. */
export const MASA: ParametroDeCalibracion = {
  id: ID_MASA_CAL,
  nombre: 'Masa',
  idUnidad: 'uni-kg',
  unidad: 'kg',
  resolucionEnCero: true,
  resolucion: 0.1,
  obsoleto: false,
  patrones: [],
  pruebas: [
    {
      id: 'pr-mx',
      forma: 'EXACTITUD',
      repeticiones: 1,
      puntos: [
        {
          id: 'pm-x1',
          orden: 1,
          valor: 5,
          emp: 1,
          empInterpolado: false,
          referencia: 5,
          lecturas: [{ secuencia: 1, valor: 5 }],
          completo: true,
          resultado: resultado(true, false, { media: '5.00', error: '0.00', uExpandida: '0.12' }),
        },
      ],
    },
    {
      id: 'pr-mp',
      forma: 'POSICIONES',
      repeticiones: 1,
      carga: 60,
      puntos: [
        {
          id: 'pm-p1',
          orden: 1,
          posicion: 'Centro',
          emp: 1,
          empInterpolado: false,
          referencia: 60,
          lecturas: [{ secuencia: 1, valor: 60.5 }],
          completo: true,
          resultado: resultado(true, false, { media: '60.50', error: '0.50', uExpandida: '0.12' }),
        },
        {
          id: 'pm-p2',
          orden: 2,
          posicion: 'Adelante, izquierda',
          emp: 1,
          empInterpolado: false,
          referencia: 60,
          lecturas: [],
          completo: false,
        },
      ],
    },
  ],
};

/** Un termohigrómetro a medio calibrar: le falta la humedad final, lecturas y la humedad entera. */
export function calibracion(cambios: Partial<Calibracion> = {}): Calibracion {
  return {
    idReporte: 'r1',
    estado: 'BORRADOR',
    congelado: false,
    metodo: 'Comparación directa',
    reglaDecision: 'ACEPTACION_SIMPLE',
    calculo: 'GUM-1',
    condiciones: { temperaturaInicial: 19.7, temperaturaFinal: 19.9, humedadInicial: 55 },
    completo: false,
    faltantes: [
      'Condiciones ambientales: falta la humedad final',
      '«Temperatura»: faltan lecturas en 2 de 5 puntos',
      '«Humedad relativa»: falta la resolución del equipo',
      '«Humedad relativa»: falta elegir un patrón',
    ],
    avance: { puntosCompletos: 3, puntosTotales: 7 },
    obsoletos: 0,
    huerfanos: 0,
    hayNoConforme: true,
    parametros: [TEMPERATURA, HUMEDAD],
    ...cambios,
  };
}

/** Lo que el catálogo admite para cada parámetro del termohigrómetro. */
export const ADMITIDOS_DE_CALIBRACION = [
  {
    idParametro: ID_TEMPERATURA_CAL,
    patrones: ['pat-ta218b', 'pat-sdl200', 'pat-vencido', 'pat-sin-u'],
  },
  { idParametro: ID_HUMEDAD_CAL, patrones: ['pat-ta218b'] },
];

/** El catálogo de patrones, con su U por unidad: uno elegible, uno vencido y uno sin U en °C. */
export const PATRONES_DE_CALIBRACION = [
  {
    id: 'pat-ta218b',
    nombre: 'Termohigrómetro TA218B',
    marca: 'THERMO METER',
    serie: '11060',
    codigoInterno: '3181',
    certificado: 'CC 485407',
    vencimientoCertificado: '2099-11-10',
    estadoActivo: true,
    incertidumbres: [
      { idUnidad: 'uni-celsius', incertidumbre: 0.3, factorCobertura: 2 },
      { idUnidad: 'uni-hr', incertidumbre: 2, factorCobertura: 2 },
    ],
  },
  {
    id: 'pat-sdl200',
    nombre: 'Termómetro 4 canales SDL200',
    marca: 'EXTECH',
    serie: 'H374636',
    codigoInterno: '3052',
    certificado: 'CC 521365',
    vencimientoCertificado: '2099-08-03',
    estadoActivo: true,
    incertidumbres: [{ idUnidad: 'uni-celsius', incertidumbre: 0.2, factorCobertura: 2 }],
  },
  {
    id: 'pat-vencido',
    nombre: 'Termómetro vencido',
    serie: 'T-9',
    certificado: 'CC 457790',
    vencimientoCertificado: '2000-06-04',
    estadoActivo: true,
    incertidumbres: [{ idUnidad: 'uni-celsius', incertidumbre: 0.3, factorCobertura: 2 }],
  },
  {
    id: 'pat-sin-u',
    nombre: 'Termohigrómetro HTC-2',
    serie: '0091',
    certificado: 'CC 499120',
    vencimientoCertificado: '2099-02-02',
    estadoActivo: true,
    incertidumbres: [],
  },
];

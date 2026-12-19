import { FormControl, FormGroup, NonNullableFormBuilder } from '@angular/forms';
import { FormArray } from '@angular/forms';
import {
  FamiliaDeCalibracion,
  NuevaPlantillaDeCalibracion,
  ParametroDePlantilla,
  Patron,
  PlantillaDeCalibracion,
} from '../../../core/api/tipos';

/**
 * Lo que el editor de una calibración sabe de ella (V70, compartida desde V75): la forma del formulario,
 * la estructura con la que nace cada familia, cómo se arma desde lo guardado, qué reglas del servidor se
 * reflejan aquí y cómo se convierte en la petición.
 *
 * <p>Vive aparte del componente porque son reglas puras, y una regla pura se prueba sin montar nada. Todo
 * número se escribe como texto —con coma o con punto—: un campo numérico del navegador se come lo que el
 * servidor sí aceptaría y dice mal lo que no.
 */

export type Forma = 'EXACTITUD' | 'POSICIONES' | 'REPETIBILIDAD';

/** El orden en que se imprimen, que es el que el servidor devuelve. */
export const FORMAS: readonly Forma[] = ['EXACTITUD', 'POSICIONES', 'REPETIBILIDAD'];

export const NOMBRE_DE_FORMA: Readonly<Record<Forma, string>> = {
  EXACTITUD: 'Exactitud',
  POSICIONES: 'Posiciones',
  REPETIBILIDAD: 'Repetibilidad',
};

/** Qué es cada forma de prueba, en una línea: lo que dicen los botones de «Añadir prueba». */
export const DESCRIPCION_DE_FORMA: Readonly<Record<Forma, string>> = {
  EXACTITUD: 'Una lectura en cada punto, contra su valor nominal o la lectura del patrón',
  POSICIONES: 'Una carga en posiciones con nombre, como la excentricidad',
  REPETIBILIDAD: 'Varias lecturas en cada punto: promedio, desviación e incertidumbre',
};

/** Los topes del agregado: la pantalla no deja escribir lo que el servidor rechazaría. */
export const MAXIMO_DE_PARAMETROS = 50;
export const MAXIMO_DE_PUNTOS = 200;
export const MINIMO_DE_POSICIONES = 2;
export const REPETICIONES_MINIMAS = 2;
export const REPETICIONES_MAXIMAS = 30;
export const LARGO_DEL_METODO = 2000;
/** El nombre de un parámetro. */
export const LARGO_DEL_NOMBRE = 80;
/** El nombre de la calibración, que la distingue de las demás de su familia. */
export const LARGO_DEL_NOMBRE_DE_LA_CALIBRACION = 120;

/**
 * Dos nombres son el mismo sin distinguir mayúsculas ni los espacios de los extremos, y nada más: es la
 * regla del servidor (diseño, regla 3). «Báscula de piso» y «Bascula de piso» son dos nombres, y avisar
 * de uno con el otro bloquearía lo que el servidor acepta.
 */
export function mismoNombre(a: string | null | undefined, b: string | null | undefined): boolean {
  const plano = (texto: string | null | undefined) => (texto ?? '').trim().toLowerCase();

  return !!plano(a) && plano(a) === plano(b);
}
export const LARGO_DE_LA_POSICION = 60;

// --- Las familias (V75, 2026-12-14) -------------------------------------------------------------

/**
 * Cuántas veces se lee cada punto de la repetibilidad y cuántos puntos lleva como mucho. Sin familia, o en
 * una que no los acota, los topes generales del agregado.
 */
export interface LimitesDeRepetibilidad {
  readonly minimo: number;
  readonly maximo: number;
  readonly puntos: number;
}

export const LIMITES_GENERALES: LimitesDeRepetibilidad = {
  minimo: REPETICIONES_MINIMAS,
  maximo: REPETICIONES_MAXIMAS,
  puntos: MAXIMO_DE_PUNTOS,
};

/**
 * Los de una familia cuyo informe pone la repetibilidad en columnas, un punto por columna: de 5 a 10 lecturas
 * y hasta 3 puntos, los mismos que `CalibrationFamily` en el servidor para las balanzas y la termometría.
 */
const LIMITES_DE_COLUMNAS: LimitesDeRepetibilidad = { minimo: 5, maximo: 10, puntos: 3 };

export interface Familia {
  readonly codigo: FamiliaDeCalibracion;
  /** Como se lee en pantalla. */
  readonly nombre: string;
  /** Lo que dice la cabecera de la familia en la lista: cómo es su informe. */
  readonly informe: string;
  /** Con qué nace, dicho en la ventana «Nueva calibración». */
  readonly nace: string;
  /** Los códigos de las magnitudes de sus parámetros (`magnitud.n_codigo_magnitud`): solo esas unidades. */
  readonly magnitudes: readonly string[];
  /** Si admite la prueba de posiciones: solo las balanzas tienen plato. */
  readonly admitePosiciones: boolean;
  /** El nombre único y fijo de su parámetro, o nulo si el nombre es libre y caben varios. */
  readonly parametroFijo: string | null;
  /** Los límites de su repetibilidad, los mismos que `CalibrationFamily` en el servidor. */
  readonly repetibilidad: LimitesDeRepetibilidad;
}

/**
 * Las dos familias, fijas en el código como en el servidor (D1). Los demás equipos no tienen familia y no
 * se calibran en el sistema.
 */
export const FAMILIAS: readonly Familia[] = [
  {
    codigo: 'BALANZAS',
    nombre: 'Balanzas, básculas y grameras',
    informe: 'Informe con el plato de las posiciones y la repetibilidad en columnas',
    nace: 'Nace con Masa: exactitud, cinco posiciones del plato y repetibilidad. Su informe lleva el dibujo del plato.',
    magnitudes: ['masa'],
    admitePosiciones: true,
    parametroFijo: 'Masa',
    // EURAMET cg-18 (5.1) pide al menos una carga y cinco repeticiones; con tres puntos el informe cabe
    // siempre en el diseño de columnas (decidido por el usuario el 2026-12-15).
    repetibilidad: LIMITES_DE_COLUMNAS,
  },
  {
    codigo: 'TERMOMETRIA',
    nombre: 'Termohigrómetros y termómetros',
    informe: 'Informe por comparación contra el patrón',
    nace: 'Nace con Temperatura por comparación contra el patrón. La humedad relativa se añade con un clic.',
    magnitudes: ['temperatura', 'humedad_relativa'],
    admitePosiciones: false,
    parametroFijo: null,
    // Los mismos que las balanzas (decidido el 2026-12-15): las tomas de cada punto van en columnas, con el
    // patrón una vez arriba; con más de tres puntos o de diez tomas no caben en una hoja.
    repetibilidad: LIMITES_DE_COLUMNAS,
  },
];

export function familia(codigo: FamiliaDeCalibracion | string | null | undefined): Familia {
  return FAMILIAS.find((f) => f.codigo === codigo) ?? FAMILIAS[1];
}

/** Los límites de la repetibilidad de una familia; sin una conocida, los generales. */
export function limitesDeRepetibilidad(
  codigo: FamiliaDeCalibracion | string | null | undefined,
): LimitesDeRepetibilidad {
  return FAMILIAS.find((f) => f.codigo === codigo)?.repetibilidad ?? LIMITES_GENERALES;
}

/** Cuántos puntos admite una prueba: los de la familia en la repetibilidad, el tope general en el resto. */
export function topeDePuntos(forma: Forma, limites: LimitesDeRepetibilidad): number {
  return forma === 'REPETIBILIDAD' ? limites.puntos : MAXIMO_DE_PUNTOS;
}

/** Las posiciones con las que nace la prueba de una balanza, en el orden en que se numeran en el plato. */
export const POSICIONES_INICIALES: readonly string[] = [
  'Centro',
  'Adelante, izquierda',
  'Atrás, izquierda',
  'Atrás, derecha',
  'Adelante, derecha',
];

/** Una unidad, como la estructura inicial la necesita: su identificador, su símbolo y su magnitud. */
export interface UnidadDeFamilia {
  readonly id?: string;
  readonly simbolo?: string;
  readonly magnitud: string;
  readonly codigoMagnitud: string;
}

/** Las unidades que una familia ofrece: las de sus magnitudes, y ninguna más. */
export function unidadesDe<U extends UnidadDeFamilia>(
  codigo: FamiliaDeCalibracion,
  unidades: readonly U[],
): U[] {
  const magnitudes = familia(codigo).magnitudes;

  return unidades.filter((u) => magnitudes.includes(u.codigoMagnitud));
}

function unidadPreferida<U extends UnidadDeFamilia>(
  unidades: readonly U[],
  codigoMagnitud: string,
  simbolo: string,
): U | undefined {
  const deLaMagnitud = unidades.filter((u) => u.codigoMagnitud === codigoMagnitud);

  return deLaMagnitud.find((u) => u.simbolo === simbolo) ?? deLaMagnitud[0];
}

const vacios = (n: number): PuntoEnEdicion[] =>
  Array.from({ length: n }, () => ({ valor: '', posicion: '', emp: '', empInterpolado: false }));

/**
 * La calibración con la que nace cada familia (E8): un formulario sin guardar, que el servidor solo valida.
 *
 * <p>Balanzas: «Masa» en kg con la resolución también en cero; exactitud con cinco puntos vacíos, las cinco
 * posiciones del plato con la carga por escribir y la repetibilidad con diez lecturas en tres puntos.
 * Termometría: «Temperatura» en °C con cinco puntos libres, por comparación contra el patrón.
 */
export function estructuraInicial(
  codigo: FamiliaDeCalibracion,
  nombre: string,
  unidades: readonly UnidadDeFamilia[],
): PlantillaEnEdicion {
  if (codigo === 'BALANZAS') {
    return {
      nombre,
      metodo: '',
      parametros: [
        {
          id: null,
          nombre: 'Masa',
          idUnidad: unidadPreferida(unidades, 'masa', 'kg')?.id ?? '',
          resolucionEnCero: true,
          emp: '',
          pruebas: [
            {
              forma: 'EXACTITUD',
              repeticiones: '1',
              carga: '',
              empPorPunto: false,
              puntos: vacios(5),
            },
            {
              forma: 'POSICIONES',
              repeticiones: '1',
              carga: '',
              empPorPunto: false,
              puntos: POSICIONES_INICIALES.map((posicion) => ({
                valor: '',
                posicion,
                emp: '',
                empInterpolado: false,
              })),
            },
            {
              forma: 'REPETIBILIDAD',
              repeticiones: '10',
              carga: '',
              empPorPunto: false,
              puntos: vacios(3),
            },
          ],
        },
      ],
    };
  }

  return {
    nombre,
    metodo: '',
    parametros: [
      parametroDeTermometria(unidadPreferida(unidades, 'temperatura', '°C'), []) ?? {
        id: null,
        nombre: 'Temperatura',
        idUnidad: '',
        resolucionEnCero: false,
        emp: '',
        pruebas: [
          {
            forma: 'EXACTITUD',
            repeticiones: '1',
            carga: '',
            empPorPunto: false,
            puntos: vacios(5),
          },
        ],
      },
    ],
  };
}

/**
 * Un parámetro nuevo de termometría, con la unidad elegida en «Añadir parámetro»: «Humedad relativa» si es
 * de humedad, «Temperatura» si es de temperatura —«Temperatura 2» si ya hay uno con ese nombre—, y cinco
 * puntos libres. El nombre se puede cambiar después.
 */
export function parametroDeTermometria(
  unidad: UnidadDeFamilia | undefined,
  nombresQueHay: readonly string[],
): ParametroEnEdicion | null {
  if (!unidad?.id) {
    return null;
  }
  const base = unidad.codigoMagnitud === 'humedad_relativa' ? 'Humedad relativa' : unidad.magnitud;
  const usados = new Set(nombresQueHay.map((n) => n.trim().toLowerCase()));
  let nombre = base;

  for (let n = 2; usados.has(nombre.toLowerCase()); n += 1) {
    nombre = `${base} ${n}`;
  }

  return {
    id: null,
    nombre: nombre.slice(0, LARGO_DEL_NOMBRE),
    idUnidad: unidad.id,
    resolucionEnCero: false,
    emp: '',
    pruebas: [
      { forma: 'EXACTITUD', repeticiones: '1', carga: '', empPorPunto: false, puntos: vacios(5) },
    ],
  };
}

// --- Números -----------------------------------------------------------------------------------

/** Hasta ocho cifras enteras y seis decimales, que es lo que la base guarda. */
const DECIMAL = /^\d{1,8}(?:[.,]\d{1,6})?$/;
const DECIMAL_CON_SIGNO = /^-?\d{1,8}(?:[.,]\d{1,6})?$/;

/** Un número escrito, o nulo si está en blanco o no es uno que el servidor guardaría. */
export function leerDecimal(texto: string, conSigno = false): number | null {
  const limpio = texto.trim();

  if (!(conSigno ? DECIMAL_CON_SIGNO : DECIMAL).test(limpio)) {
    return null;
  }

  return Number(limpio.replace(',', '.'));
}

/** El factor de cobertura k: como mucho dos cifras enteras y dos decimales, que es lo que la base guarda. */
const FACTOR = /^\d{1,2}(?:[.,]\d{1,2})?$/;

/**
 * Un factor k escrito, o nulo si está en blanco o no es uno que el servidor guardaría. Que no baje de 1 lo
 * comprueba quien lo usa, para decirlo aparte.
 */
export function leerFactor(texto: string): number | null {
  const limpio = texto.trim();

  return FACTOR.test(limpio) ? Number(limpio.replace(',', '.')) : null;
}

/**
 * Por qué un número escrito no cabe en {@code enteras} cifras enteras y {@code decimales} decimales; nulo si
 * cabe. Sirve para decir qué está mal, no solo que lo está.
 */
export function problemaDelNumero(
  texto: string,
  enteras: number,
  decimales: number,
): 'vacio' | 'no-es-numero' | 'enteras' | 'decimales' | null {
  const limpio = texto.trim();
  if (!limpio) {
    return 'vacio';
  }
  const partes = /^(\d+)(?:[.,](\d+))?$/.exec(limpio);
  if (!partes) {
    return 'no-es-numero';
  }
  if (partes[1].length > enteras) {
    return 'enteras';
  }

  return (partes[2] ?? '').length > decimales ? 'decimales' : null;
}

/** Un número tal como se lee en la pantalla: con coma. */
export function textoDecimal(valor: number | null | undefined): string {
  return valor === null || valor === undefined ? '' : String(valor).replace('.', ',');
}

/**
 * Las lecturas de la repetibilidad: un entero, entre el mínimo y el máximo que el servidor admite —los de la
 * familia, o los generales—.
 */
export function repeticionesValidas(
  texto: string,
  limites: LimitesDeRepetibilidad = LIMITES_GENERALES,
): boolean {
  const limpio = texto.trim();

  return (
    /^\d+$/.test(limpio) && Number(limpio) >= limites.minimo && Number(limpio) <= limites.maximo
  );
}

/** Si lo escrito no está en blanco y, aun así, no es un número válido: se marca el campo. */
export function escritoPeroInvalido(texto: string, conSigno = false): boolean {
  return texto.trim() !== '' && leerDecimal(texto, conSigno) === null;
}

// --- El formulario -----------------------------------------------------------------------------

export interface PuntoEnEdicion {
  valor: string;
  posicion: string;
  emp: string;
  empInterpolado: boolean;
}

export interface PruebaEnEdicion {
  forma: Forma;
  repeticiones: string;
  carga: string;
  /**
   * Si esta prueba lleva un EMP propio en cada punto —«EMP distinto por punto»—, en vez del EMP del
   * parámetro (2026-12-14). Es el caso raro: OIML R 76 lo define por tramos de carga.
   */
  empPorPunto: boolean;
  puntos: PuntoEnEdicion[];
}

export interface ParametroEnEdicion {
  /** Nulo mientras el parámetro no se ha guardado. */
  id: string | null;
  nombre: string;
  idUnidad: string;
  resolucionEnCero: boolean;
  /**
   * El EMP del parámetro (2026-12-14, decidido por el usuario): uno solo en pantalla, que al guardar se
   * escribe en cada punto y cada posición de las pruebas que no lo cambian por punto. El contrato y el
   * esquema no cambian: el EMP sigue siendo de cada punto.
   */
  emp: string;
  pruebas: PruebaEnEdicion[];
}

export interface PlantillaEnEdicion {
  nombre: string;
  metodo: string;
  parametros: ParametroEnEdicion[];
}

export type GrupoDePunto = FormGroup<{
  valor: FormControl<string>;
  posicion: FormControl<string>;
  emp: FormControl<string>;
  empInterpolado: FormControl<boolean>;
}>;

export type GrupoDePrueba = FormGroup<{
  forma: FormControl<Forma>;
  repeticiones: FormControl<string>;
  carga: FormControl<string>;
  empPorPunto: FormControl<boolean>;
  puntos: FormArray<GrupoDePunto>;
}>;

export type GrupoDeParametro = FormGroup<{
  id: FormControl<string | null>;
  nombre: FormControl<string>;
  idUnidad: FormControl<string>;
  resolucionEnCero: FormControl<boolean>;
  emp: FormControl<string>;
  pruebas: FormArray<GrupoDePrueba>;
}>;

export type GrupoDePlantilla = FormGroup<{
  nombre: FormControl<string>;
  metodo: FormControl<string>;
  parametros: FormArray<GrupoDeParametro>;
}>;

export function grupoDePunto(
  fb: NonNullableFormBuilder,
  punto?: Partial<PuntoEnEdicion>,
): GrupoDePunto {
  return fb.group({
    valor: fb.control(punto?.valor ?? ''),
    posicion: fb.control(punto?.posicion ?? ''),
    emp: fb.control(punto?.emp ?? ''),
    empInterpolado: fb.control(punto?.empInterpolado ?? false),
  });
}

export function grupoDePrueba(
  fb: NonNullableFormBuilder,
  forma: Forma,
  datos?: Partial<Omit<PruebaEnEdicion, 'forma' | 'puntos'>> & {
    puntos?: Partial<PuntoEnEdicion>[];
  },
): GrupoDePrueba {
  return fb.group({
    forma: fb.control<Forma>(forma),
    repeticiones: fb.control(datos?.repeticiones ?? (forma === 'REPETIBILIDAD' ? '10' : '1')),
    carga: fb.control(datos?.carga ?? ''),
    empPorPunto: fb.control(datos?.empPorPunto ?? false),
    puntos: fb.array((datos?.puntos?.length ? datos.puntos : [{}]).map((p) => grupoDePunto(fb, p))),
  });
}

export function grupoDeParametro(
  fb: NonNullableFormBuilder,
  datos: Pick<ParametroEnEdicion, 'nombre' | 'idUnidad'> & Partial<ParametroEnEdicion>,
): GrupoDeParametro {
  return fb.group({
    id: fb.control<string | null>(datos.id ?? null),
    nombre: fb.control(datos.nombre),
    idUnidad: fb.control(datos.idUnidad),
    resolucionEnCero: fb.control(datos.resolucionEnCero ?? false),
    emp: fb.control(datos.emp ?? ''),
    pruebas: fb.array(
      (datos.pruebas ?? [grupoVacio('EXACTITUD')]).map((p) => grupoDePrueba(fb, p.forma, p)),
    ),
  });
}

function grupoVacio(forma: Forma): PruebaEnEdicion {
  return {
    forma,
    repeticiones: forma === 'REPETIBILIDAD' ? '10' : '1',
    carga: '',
    empPorPunto: false,
    puntos: [],
  };
}

/**
 * El EMP del parámetro, sacado de lo guardado: el que más se repite entre sus puntos y posiciones —a igual
 * cuenta, el primero—. Una prueba con algún punto distinto se abre por punto, para no perder lo que tiene.
 */
function empMasRepetido(parametro: ParametroDePlantilla): number | null {
  const cuentas = new Map<number, number>();

  for (const prueba of parametro.pruebas ?? []) {
    for (const punto of prueba.puntos ?? []) {
      if (punto.emp !== undefined && punto.emp !== null) {
        cuentas.set(punto.emp, (cuentas.get(punto.emp) ?? 0) + 1);
      }
    }
  }
  let elegido: number | null = null;
  let veces = 0;

  for (const [emp, cuantas] of cuentas) {
    if (cuantas > veces) {
      elegido = emp;
      veces = cuantas;
    }
  }

  return elegido;
}

/** Un parámetro tal como lo guardó el servidor, en la forma del formulario. */
export function enEdicion(parametro: ParametroDePlantilla): ParametroEnEdicion {
  const global = empMasRepetido(parametro);

  return {
    id: parametro.id ?? null,
    nombre: parametro.nombre ?? '',
    idUnidad: parametro.idUnidad ?? '',
    resolucionEnCero: !!parametro.resolucionEnCero,
    emp: textoDecimal(global),
    pruebas: (parametro.pruebas ?? []).map((prueba) => ({
      forma: prueba.forma as Forma,
      repeticiones: String(prueba.repeticiones ?? 1),
      carga: textoDecimal(prueba.carga),
      empPorPunto: (prueba.puntos ?? []).some((punto) => (punto.emp ?? null) !== global),
      puntos: (prueba.puntos ?? []).map((punto) => ({
        valor: textoDecimal(punto.valor),
        posicion: punto.posicion ?? '',
        emp: textoDecimal(punto.emp),
        empInterpolado: !!punto.empInterpolado,
      })),
    })),
  };
}

/** Lo guardado, en la forma del formulario. */
export function plantillaEnEdicion(
  plantilla: PlantillaDeCalibracion | undefined,
): PlantillaEnEdicion {
  return {
    nombre: plantilla?.nombre ?? '',
    metodo: plantilla?.metodo ?? '',
    parametros: (plantilla?.parametros ?? []).map(enEdicion),
  };
}

/**
 * El formulario entero, desde lo guardado o desde la estructura con la que nace una familia. Los
 * parámetros se rehacen: se llama al llegar lo guardado y cuando la respuesta de un guardado ya no es la
 * misma lista.
 */
export function llenar(
  fb: NonNullableFormBuilder,
  formulario: GrupoDePlantilla,
  plantilla: PlantillaEnEdicion,
): void {
  formulario.controls.nombre.setValue(plantilla.nombre);
  formulario.controls.metodo.setValue(plantilla.metodo);
  formulario.controls.parametros.clear();
  for (const parametro of plantilla.parametros) {
    formulario.controls.parametros.push(grupoDeParametro(fb, parametro));
  }
}

// --- Las reglas del servidor, dichas antes de enviar -------------------------------------------

/**
 * Lo que falta o sobra para que el servidor acepte la calibración, en frases. Lista vacía: se puede guardar.
 *
 * <p>Son las reglas de `CalibrationTemplate`: un nombre, el método, al menos un parámetro, nombres de
 * parámetro distintos, de una a tres pruebas de formas distintas, lecturas de la repetibilidad entre 2 y
 * 30 y hasta 200 puntos —en balanzas, entre 5 y 10 y hasta 3 puntos—, carga mayor que cero y al menos dos posiciones con nombre en la prueba de posiciones, un nominal
 * legible donde se escriba —en blanco, el punto es libre— y un EMP mayor que cero en cada punto: el del
 * parámetro, o el propio en una prueba que lo cambia por punto. Y las de la familia (V75): en balanzas un
 * solo parámetro, «Masa»; las posiciones, solo en balanzas.
 */
export function problemasDe(
  plantilla: PlantillaEnEdicion,
  codigo: FamiliaDeCalibracion | null = null,
): string[] {
  const problemas: string[] = [];
  const parametros = plantilla.parametros;
  const nombre = plantilla.nombre.trim();
  const deLaFamilia = codigo ? familia(codigo) : null;
  const limites = limitesDeRepetibilidad(codigo);

  if (!nombre) {
    problemas.push('Escriba el nombre de la calibración.');
  } else if (nombre.length > LARGO_DEL_NOMBRE_DE_LA_CALIBRACION) {
    problemas.push(
      `El nombre de la calibración tiene como mucho ${LARGO_DEL_NOMBRE_DE_LA_CALIBRACION} caracteres.`,
    );
  }
  if (!plantilla.metodo.trim()) {
    problemas.push('Escriba el método de calibración: el informe lo imprime en su portada.');
  }
  if (plantilla.metodo.trim().length > LARGO_DEL_METODO) {
    problemas.push(`El método tiene como mucho ${LARGO_DEL_METODO} caracteres.`);
  }
  if (!parametros.length) {
    problemas.push('Una calibración necesita al menos un parámetro.');
  }
  if (parametros.length > MAXIMO_DE_PARAMETROS) {
    problemas.push(`Una calibración tiene como mucho ${MAXIMO_DE_PARAMETROS} parámetros.`);
  }
  if (deLaFamilia?.parametroFijo) {
    const fijo = deLaFamilia.parametroFijo;

    if (parametros.length > 1 || parametros.some((p) => p.nombre.trim() !== fijo)) {
      problemas.push(`En ${deLaFamilia.nombre.toLowerCase()} el único parámetro es «${fijo}».`);
    }
  }

  const nombres = new Set<string>();

  parametros.forEach((parametro, i) => {
    const nombre = parametro.nombre.trim();
    const dicho = nombre ? `«${nombre}»` : `El parámetro ${i + 1}`;

    if (!nombre) {
      problemas.push(`El parámetro ${i + 1} necesita su nombre.`);
    } else if (nombre.length > LARGO_DEL_NOMBRE) {
      problemas.push(`El nombre de ${dicho} tiene como mucho ${LARGO_DEL_NOMBRE} caracteres.`);
    } else if (nombres.has(nombre.toLowerCase())) {
      problemas.push(`Dos parámetros se llaman «${nombre}».`);
    }
    nombres.add(nombre.toLowerCase());

    if (!parametro.idUnidad) {
      problemas.push(`${dicho} necesita su unidad.`);
    }
    if (!parametro.pruebas.length) {
      problemas.push(`${dicho} necesita al menos una prueba.`);
    }
    // El EMP del parámetro hace falta en cuanto alguna prueba lo usa, que es lo de siempre.
    if (parametro.pruebas.some((prueba) => !prueba.empPorPunto)) {
      const emp = leerDecimal(parametro.emp);

      if (emp === null || emp <= 0) {
        problemas.push(`${dicho} necesita su EMP, mayor que cero.`);
      }
    }

    for (const prueba of parametro.pruebas) {
      if (prueba.forma === 'POSICIONES' && deLaFamilia && !deLaFamilia.admitePosiciones) {
        problemas.push(`${deLaFamilia.nombre} no lleva prueba de posiciones.`);
      }
      problemas.push(...problemasDeLaPrueba(dicho, prueba, limites));
    }
  });

  return problemas;
}

function problemasDeLaPrueba(
  parametro: string,
  prueba: PruebaEnEdicion,
  limites: LimitesDeRepetibilidad,
): string[] {
  const problemas: string[] = [];
  const de = `La prueba de ${NOMBRE_DE_FORMA[prueba.forma].toLowerCase()} de ${parametro}`;
  const tope = topeDePuntos(prueba.forma, limites);

  if (!prueba.puntos.length) {
    problemas.push(`${de} necesita al menos un punto.`);
  }
  // Una que ya pase del tope se ve entera y se dice: no se recorta nada.
  if (prueba.puntos.length > tope) {
    problemas.push(`${de} tiene como mucho ${tope} puntos.`);
  }

  if (prueba.forma === 'REPETIBILIDAD') {
    if (!repeticionesValidas(prueba.repeticiones, limites)) {
      problemas.push(`${de} lee entre ${limites.minimo} y ${limites.maximo} veces por punto.`);
    }
  }

  if (prueba.forma === 'POSICIONES') {
    const carga = leerDecimal(prueba.carga);

    if (carga === null || carga <= 0) {
      problemas.push(`${de} necesita una carga mayor que cero.`);
    }
    if (prueba.puntos.length < MINIMO_DE_POSICIONES) {
      problemas.push(`${de} necesita al menos ${MINIMO_DE_POSICIONES} posiciones.`);
    }
  }

  const posiciones = new Set<string>();

  prueba.puntos.forEach((punto, i) => {
    const numero = i + 1;

    if (prueba.forma === 'POSICIONES') {
      const posicion = punto.posicion.trim();

      if (!posicion) {
        problemas.push(`${de}: la posición ${numero} necesita su nombre.`);
      } else if (posicion.length > LARGO_DE_LA_POSICION) {
        problemas.push(`${de}: el nombre de la posición ${numero} es demasiado largo.`);
      } else if (posiciones.has(posicion.toLowerCase())) {
        problemas.push(`${de}: la posición «${posicion}» está dos veces.`);
      }
      posiciones.add(posicion.toLowerCase());
    } else if (escritoPeroInvalido(punto.valor, true)) {
      // El nominal es opcional desde V71: en blanco, el punto es libre y se toma con lo que haya en el
      // momento, contra el patrón. Solo tiene sentido cuando el patrón genera el valor —un simulador, unas
      // pesas, el volumen de una pipeta—. Escrito, tiene que ser un número.
      problemas.push(`${de}: el punto ${numero} necesita un valor nominal válido.`);
    }

    // Sin «EMP distinto por punto», el del punto no se mira: al guardar se escribe el del parámetro.
    if (prueba.empPorPunto) {
      const emp = leerDecimal(punto.emp);

      if (emp === null || emp <= 0) {
        problemas.push(`${de}: el punto ${numero} necesita un EMP mayor que cero.`);
      }
    }
  });

  return problemas;
}

/**
 * La petición, desde lo escrito. Solo se llama con la calibración ya válida. El EMP del parámetro se
 * escribe en cada punto y cada posición de las pruebas que no lo cambian por punto.
 */
export function aPeticion(plantilla: PlantillaEnEdicion): NuevaPlantillaDeCalibracion {
  return {
    nombre: plantilla.nombre.trim(),
    metodo: plantilla.metodo.trim(),
    parametros: plantilla.parametros.map((parametro) => {
      const empDelParametro = leerDecimal(parametro.emp) ?? undefined;

      return {
        id: parametro.id ?? undefined,
        nombre: parametro.nombre.trim(),
        idUnidad: parametro.idUnidad,
        resolucionEnCero: parametro.resolucionEnCero,
        pruebas: parametro.pruebas.map((prueba) => {
          const posiciones = prueba.forma === 'POSICIONES';

          return {
            forma: prueba.forma,
            repeticiones: prueba.forma === 'REPETIBILIDAD' ? Number(prueba.repeticiones) : 1,
            carga: posiciones ? (leerDecimal(prueba.carga) ?? undefined) : undefined,
            puntos: prueba.puntos.map((punto) => ({
              valor: posiciones ? undefined : (leerDecimal(punto.valor, true) ?? undefined),
              posicion: posiciones ? punto.posicion.trim() : undefined,
              emp: prueba.empPorPunto ? (leerDecimal(punto.emp) ?? undefined) : empDelParametro,
              empInterpolado: punto.empInterpolado,
            })),
          };
        }),
      };
    }),
  };
}

/**
 * Una línea que dice qué lleva una prueba, para un parámetro plegado. Sin «EMP distinto por punto», el
 * EMP que se dice es el del parámetro.
 */
export function resumenDePrueba(
  prueba: PruebaEnEdicion,
  simbolo: string,
  empDelParametro = '',
): string {
  const cuantos = prueba.puntos.length;
  // Un punto sin nominal es libre; si lo son todos, lo dice la cuenta y no hay rango que decir.
  const libres =
    prueba.forma === 'POSICIONES' ? 0 : prueba.puntos.filter((p) => !p.valor.trim()).length;
  const todosLibres = cuantos > 0 && libres === cuantos;
  const partes = [
    NOMBRE_DE_FORMA[prueba.forma],
    `${cuantos} ${prueba.forma === 'POSICIONES' ? (cuantos === 1 ? 'posición' : 'posiciones') : cuantos === 1 ? 'punto' : 'puntos'}${todosLibres ? (cuantos === 1 ? ' libre' : ' libres') : ''}`,
  ];

  if (prueba.forma === 'REPETIBILIDAD') {
    partes[1] += ` × ${prueba.repeticiones} lecturas`;
  }
  if (prueba.forma === 'POSICIONES' && leerDecimal(prueba.carga) !== null) {
    partes.push(`carga ${prueba.carga.trim()} ${simbolo}`);
  }

  const nominales = prueba.puntos
    .map((p) => leerDecimal(p.valor, true))
    .filter((v): v is number => v !== null);

  if (prueba.forma !== 'POSICIONES' && nominales.length) {
    const menor = Math.min(...nominales);
    const mayor = Math.max(...nominales);

    partes.push(
      `${textoDecimal(menor)}${mayor !== menor ? ` a ${textoDecimal(mayor)}` : ''} ${simbolo}`,
    );
    if (libres) {
      partes.push(`${libres} ${libres === 1 ? 'libre' : 'libres'}`);
    }
  }

  const emps = (
    prueba.empPorPunto
      ? prueba.puntos.map((p) => p.emp)
      : prueba.puntos.length
        ? [empDelParametro]
        : []
  )
    .map((emp) => leerDecimal(emp))
    .filter((v): v is number => v !== null);

  if (emps.length) {
    const menor = Math.min(...emps);
    const mayor = Math.max(...emps);

    partes.push(
      `EMP ±${textoDecimal(menor)}${mayor !== menor ? ` a ±${textoDecimal(mayor)}` : ''} ${simbolo}`,
    );
  }

  return partes.join(' · ');
}

// --- La regla del alcance (2026-12-14, maqueta «Cal-A-Editor») ---------------------------------

/** Lo que la regla dibuja: de 0 al tope, con sus marcas, sus rótulos y cada punto sobre su valor. */
export interface ReglaDelAlcance {
  readonly tope: number;
  /** Las marcas, cada quinta parte de un tercio del tope: de 0 al tope. */
  readonly marcas: readonly number[];
  /** Los rótulos: 0, un tercio, dos tercios y el tope. */
  readonly rotulos: readonly number[];
  /** Cada punto con valor, con su número en la prueba. */
  readonly puntos: readonly { readonly numero: number; readonly valor: number }[];
}

/** Un número sin el ruido de la coma flotante: 3 × 0,2 es 0,6 y no 0,6000000000000001. */
const limpio = (valor: number): number => Number(valor.toPrecision(12));

/**
 * Dónde cae cada punto de una prueba, de 0 al punto más alto redondeado hacia arriba. **Es solo dibujo**:
 * no es el alcance del equipo y no se guarda.
 *
 * <p>El tope es tres veces un número redondo —1, 2 o 5 × 10ⁿ—, el menor que llega al nominal más alto: con
 * 120 kg, 150; con 5000 g, 6000. Se rotula en 0, ⅓, ⅔ y el tope, y lleva una marca cada quinta parte de un
 * rótulo, como la maqueta. Nula sin puntos con valor —todos libres, en termometría por comparación— o con
 * algún nominal negativo, que una regla desde 0 no puede poner en su sitio.
 */
export function reglaDelAlcance(valores: readonly (number | null)[]): ReglaDelAlcance | null {
  const puntos = valores
    .map((valor, i) => ({ numero: i + 1, valor }))
    .filter((p): p is { numero: number; valor: number } => p.valor !== null);

  if (!puntos.length || puntos.some((p) => p.valor < 0)) {
    return null;
  }
  const mayor = Math.max(...puntos.map((p) => p.valor));

  if (mayor <= 0) {
    return null;
  }
  const tercio = redondoHaciaArriba(mayor / 3);
  const tope = limpio(tercio * 3);

  return {
    tope,
    marcas: Array.from({ length: 16 }, (_, k) => limpio((tercio / 5) * k)),
    rotulos: [0, tercio, limpio(tercio * 2), tope],
    puntos,
  };
}

/** El menor 1, 2 o 5 × 10ⁿ que no es menor que `valor`. */
function redondoHaciaArriba(valor: number): number {
  const potencia = 10 ** Math.floor(Math.log10(valor));

  for (const paso of [1, 2, 5, 10]) {
    if (limpio(paso * potencia) >= valor) {
      return limpio(paso * potencia);
    }
  }

  return limpio(10 * potencia);
}

/**
 * La incertidumbre que el certificado de un patrón declara en una unidad, como se lee en pantalla —«U 0,3 °C
 * (k = 2)»—, o nulo si no declara ninguna en esa unidad. Sin ella el ingeniero no podrá elegirlo para calibrar.
 */
export function incertidumbreEn(patron: Patron, idUnidad: string, simbolo: string): string | null {
  const declarada = (patron.incertidumbres ?? []).find((u) => u.idUnidad === idUnidad);

  return declarada
    ? `U ${textoDecimal(declarada.incertidumbre)} ${simbolo} (k = ${textoDecimal(declarada.factorCobertura)})`
    : null;
}

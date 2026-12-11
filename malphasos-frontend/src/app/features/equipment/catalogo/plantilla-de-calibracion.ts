import { FormControl, FormGroup, NonNullableFormBuilder } from '@angular/forms';
import { FormArray } from '@angular/forms';
import {
  NuevaPlantillaDeCalibracion,
  ParametroDePlantilla,
  Patron,
  PlantillaDeCalibracion,
} from '../../../core/api/tipos';

/**
 * Lo que la pantalla de la plantilla de calibración de un tipo sabe de la plantilla (V70, 2026-12-10):
 * la forma del formulario, cómo se arma desde lo guardado, qué reglas del servidor se reflejan aquí y cómo
 * se convierte en la petición.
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
  EXACTITUD: 'Una lectura en cada punto, contra su valor nominal',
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
export const LARGO_DEL_NOMBRE = 80;
export const LARGO_DE_LA_POSICION = 60;

/**
 * Si el valor nominal de un punto de exactitud o de repetibilidad es obligatorio.
 *
 * <p>No lo es desde V71: un punto sin nominal es «libre» y se toma con lo que haya en el momento, contra el
 * patrón —un termohigrómetro, un termómetro de nevera—. El nominal solo tiene sentido cuando el patrón genera
 * el valor: un simulador, unas pesas, el volumen de una pipeta.
 */
export const NOMINAL_OBLIGATORIO = false;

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

/** Un número tal como se lee en la pantalla: con coma. */
export function textoDecimal(valor: number | null | undefined): string {
  return valor === null || valor === undefined ? '' : String(valor).replace('.', ',');
}

/** Las lecturas de la repetibilidad: un entero, entre el mínimo y el máximo que el servidor admite. */
export function repeticionesValidas(texto: string): boolean {
  const limpio = texto.trim();

  return (
    /^\d+$/.test(limpio) &&
    Number(limpio) >= REPETICIONES_MINIMAS &&
    Number(limpio) <= REPETICIONES_MAXIMAS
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
  puntos: PuntoEnEdicion[];
}

export interface ParametroEnEdicion {
  /** Nulo mientras el parámetro no se ha guardado. */
  id: string | null;
  nombre: string;
  idUnidad: string;
  resolucionEnCero: boolean;
  pruebas: PruebaEnEdicion[];
}

export interface PlantillaEnEdicion {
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
  puntos: FormArray<GrupoDePunto>;
}>;

export type GrupoDeParametro = FormGroup<{
  id: FormControl<string | null>;
  nombre: FormControl<string>;
  idUnidad: FormControl<string>;
  resolucionEnCero: FormControl<boolean>;
  pruebas: FormArray<GrupoDePrueba>;
}>;

export type GrupoDePlantilla = FormGroup<{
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
    pruebas: fb.array(
      (datos.pruebas ?? [grupoVacio('EXACTITUD')]).map((p) => grupoDePrueba(fb, p.forma, p)),
    ),
  });
}

function grupoVacio(forma: Forma): PruebaEnEdicion {
  return { forma, repeticiones: forma === 'REPETIBILIDAD' ? '10' : '1', carga: '', puntos: [] };
}

/** Un parámetro tal como lo guardó el servidor, en la forma del formulario. */
export function enEdicion(parametro: ParametroDePlantilla): ParametroEnEdicion {
  return {
    id: parametro.id ?? null,
    nombre: parametro.nombre ?? '',
    idUnidad: parametro.idUnidad ?? '',
    resolucionEnCero: !!parametro.resolucionEnCero,
    pruebas: (parametro.pruebas ?? []).map((prueba) => ({
      forma: prueba.forma as Forma,
      repeticiones: String(prueba.repeticiones ?? 1),
      carga: textoDecimal(prueba.carga),
      puntos: (prueba.puntos ?? []).map((punto) => ({
        valor: textoDecimal(punto.valor),
        posicion: punto.posicion ?? '',
        emp: textoDecimal(punto.emp),
        empInterpolado: !!punto.empInterpolado,
      })),
    })),
  };
}

/** El formulario entero, desde lo guardado. */
export function llenar(
  fb: NonNullableFormBuilder,
  formulario: GrupoDePlantilla,
  plantilla: PlantillaDeCalibracion | undefined,
): void {
  formulario.controls.metodo.setValue(plantilla?.metodo ?? '');
  formulario.controls.parametros.clear();
  for (const parametro of plantilla?.parametros ?? []) {
    formulario.controls.parametros.push(grupoDeParametro(fb, enEdicion(parametro)));
  }
}

// --- Las reglas del servidor, dichas antes de enviar -------------------------------------------

/**
 * Lo que falta o sobra para que el servidor acepte la plantilla, en frases. Lista vacía: se puede guardar.
 *
 * <p>Son las reglas de `CalibrationTemplate`: método si hay parámetros, nombres distintos, de una a tres
 * pruebas de formas distintas, lecturas de la repetibilidad entre 2 y 30, carga mayor que cero y al menos
 * dos posiciones con nombre en la prueba de posiciones, y un EMP mayor que cero en cada punto.
 */
export function problemasDe(plantilla: PlantillaEnEdicion): string[] {
  const problemas: string[] = [];
  const parametros = plantilla.parametros;

  if (parametros.length && !plantilla.metodo.trim()) {
    problemas.push('Escriba el método de calibración: el informe lo imprime en su portada.');
  }
  if (plantilla.metodo.trim().length > LARGO_DEL_METODO) {
    problemas.push(`El método tiene como mucho ${LARGO_DEL_METODO} caracteres.`);
  }
  if (parametros.length > MAXIMO_DE_PARAMETROS) {
    problemas.push(`Una plantilla tiene como mucho ${MAXIMO_DE_PARAMETROS} parámetros.`);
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

    for (const prueba of parametro.pruebas) {
      problemas.push(...problemasDeLaPrueba(dicho, prueba));
    }
  });

  return problemas;
}

function problemasDeLaPrueba(parametro: string, prueba: PruebaEnEdicion): string[] {
  const problemas: string[] = [];
  const de = `La prueba de ${NOMBRE_DE_FORMA[prueba.forma].toLowerCase()} de ${parametro}`;

  if (!prueba.puntos.length) {
    problemas.push(`${de} necesita al menos un punto.`);
  }
  if (prueba.puntos.length > MAXIMO_DE_PUNTOS) {
    problemas.push(`${de} tiene como mucho ${MAXIMO_DE_PUNTOS} puntos.`);
  }

  if (prueba.forma === 'REPETIBILIDAD') {
    if (!repeticionesValidas(prueba.repeticiones)) {
      problemas.push(
        `${de} lee entre ${REPETICIONES_MINIMAS} y ${REPETICIONES_MAXIMAS} veces por punto.`,
      );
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
    } else if (NOMINAL_OBLIGATORIO || punto.valor.trim() !== '') {
      if (leerDecimal(punto.valor, true) === null) {
        problemas.push(`${de}: el punto ${numero} necesita un valor nominal válido.`);
      }
    }

    const emp = leerDecimal(punto.emp);

    if (emp === null || emp <= 0) {
      problemas.push(`${de}: el punto ${numero} necesita un EMP mayor que cero.`);
    }
  });

  return problemas;
}

/** La petición, desde lo escrito. Solo se llama con la plantilla ya válida. */
export function aPeticion(plantilla: PlantillaEnEdicion): NuevaPlantillaDeCalibracion {
  return {
    metodo: plantilla.parametros.length ? plantilla.metodo.trim() : undefined,
    parametros: plantilla.parametros.map((parametro) => ({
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
            emp: leerDecimal(punto.emp) ?? undefined,
            empInterpolado: punto.empInterpolado,
          })),
        };
      }),
    })),
  };
}

/** Una línea que dice qué lleva una prueba, para un parámetro plegado. */
export function resumenDePrueba(prueba: PruebaEnEdicion, simbolo: string): string {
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

  const emps = prueba.puntos.map((p) => leerDecimal(p.emp)).filter((v): v is number => v !== null);

  if (emps.length) {
    const menor = Math.min(...emps);
    const mayor = Math.max(...emps);

    partes.push(
      `EMP ±${textoDecimal(menor)}${mayor !== menor ? ` a ±${textoDecimal(mayor)}` : ''} ${simbolo}`,
    );
  }

  return partes.join(' · ');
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

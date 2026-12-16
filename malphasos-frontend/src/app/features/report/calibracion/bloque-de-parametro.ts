import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  input,
  linkedSignal,
  output,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import {
  FormArray,
  FormBuilder,
  FormControl,
  FormGroup,
  FormRecord,
  ReactiveFormsModule,
} from '@angular/forms';
import {
  Calibracion,
  LecturasDeParametro,
  ParametroDeCalibracion,
  PatronDeCalibracion,
  PruebaDeCalibracion,
  PuntoDeCalibracion,
  PuntoMedido,
} from '../../../core/api/tipos';
import { traducirError, detallesDe } from '../../../core/errores/traducir';
import { fechaCorta } from '../../../core/fechas';
import { normalizar } from '../../../core/texto';
import { CalibracionApi } from './calibracion-api';
import { EstadoDeGuardado, injectEstadoDeGuardado } from './estado-de-guardado';
import {
  bloquePegado,
  conComa,
  conResolucion,
  conSigno,
  decimalesDeLaResolucion,
  enCasilla,
  impreso as textoImpreso,
  leerNumero,
} from './numeros';

/**
 * Lo que se escribe de un punto: la lectura del patrón, una sola, en un punto libre de la exactitud; las del
 * patrón en cada toma, en uno libre de la repetibilidad —tantas como lecturas, vacías en los demás—; y las del
 * equipo.
 */
type GrupoDePunto = FormGroup<{
  patron: FormControl<string>;
  patrones: FormArray<FormControl<string>>;
  lecturas: FormArray<FormControl<string>>;
}>;

/**
 * Si el patrón se lee en cada toma (lote C, 2026-12-15): en un punto libre de la repetibilidad. Es la regla
 * del servidor —`admitePatronPorToma`—, y en ese punto el servidor rechaza la lectura única del patrón.
 *
 * <p>Salvo en un reporte cerrado antes del cambio, como en el servidor (`CalibrationEvaluator.porToma`): si el
 * punto guarda la lectura única y ninguna por toma, se calculó y se firmó contra ella, y así se enseña.
 */
function patronPorToma(
  forma: string | undefined,
  punto: PuntoDeCalibracion,
  cerrado: boolean,
): boolean {
  return (
    forma === 'REPETIBILIDAD' &&
    (punto.valor === null || punto.valor === undefined) &&
    !(cerrado && cerradoConLaLecturaUnica(punto))
  );
}

/** Si un punto guarda la lectura única del patrón y ninguna de cada toma: lo de antes del lote C. */
function cerradoConLaLecturaUnica(punto: PuntoDeCalibracion): boolean {
  return (
    punto.lecturaPatron !== null &&
    punto.lecturaPatron !== undefined &&
    !punto.lecturasPatron?.length
  );
}

/** Un punto como lo pinta la tabla: su nombre corto, qué columna del patrón lleva y su resultado. */
export interface PuntoEnPantalla {
  readonly punto: PuntoDeCalibracion;
  /** «X1», «R2» o el número de la posición. */
  readonly nombre: string;
  /**
   * Si es un punto libre (V71): sin valor nominal y fuera de la prueba de posiciones. Solo entonces se
   * escribe la lectura del patrón; en los demás la referencia es el nominal o la carga, y el servidor
   * rechaza con un 400 una lectura del patrón que se le mande.
   */
  readonly libre: boolean;
  /**
   * Si el patrón se lee en cada toma, al lado del equipo: un punto libre de la repetibilidad (lote C). Entonces
   * no lleva la lectura única del patrón, que es solo de la exactitud.
   */
  readonly porToma: boolean;
  /**
   * Lo que se compara, en texto, cuando no se escribe: la referencia que da el servidor —el nominal o la
   * carga—, con los decimales de la resolución.
   */
  readonly referenciaFija: string;
  /**
   * En un reporte cerrado antes del lote C, la lectura única del patrón de un punto libre de la repetibilidad,
   * contra la que se calculó: se lee, como el nominal. Vacía en los demás.
   */
  readonly patronDeAntes: string;
  readonly emp: string;
}

export interface PruebaEnPantalla {
  readonly prueba: PruebaDeCalibracion;
  readonly forma: 'EXACTITUD' | 'REPETIBILIDAD' | 'POSICIONES';
  readonly titulo: string;
  readonly repeticiones: number;
  readonly puntos: readonly PuntoEnPantalla[];
  readonly hayLibres: boolean;
  /** Si todos sus puntos son libres; con libres y nominales mezclados la columna se llama «Referencia». */
  readonly todosLibres: boolean;
  /**
   * Si se pinta un cuadro por punto, con el patrón y el equipo en cada toma: una repetibilidad con algún punto
   * libre (lote C, maqueta aprobada el 2026-12-15). Sin ninguno, la tabla de siempre.
   */
  readonly enCuadros: boolean;
}

/** Lo que dice la columna «Resultado» de un punto, y con qué peso se pinta. */
export interface VeredictoDePunto {
  readonly texto: string;
  readonly estado: 'conforme' | 'no-conforme' | 'pendiente';
}

const EN_LETRAS = [
  '',
  'una',
  'dos',
  'tres',
  'cuatro',
  'cinco',
  'seis',
  'siete',
  'ocho',
  'nueve',
  'diez',
];

/** Dónde cae cada posición en el plato visto desde arriba, con el frente abajo, en píxeles. */
const BORDE = 20;
const MEDIO = 98;
const LEJOS = 176;

/**
 * Un parámetro de la plantilla de calibración —Temperatura, Humedad relativa, Masa— con su patrón, la
 * resolución del equipo y sus pruebas (lote 3, 2026-12-11, maqueta aprobada por el usuario).
 *
 * <p><b>Lo que va en la columna del patrón lo dice el punto</b> (V71): en una posición, la carga de la
 * prueba, fija; en un punto con valor nominal, el nominal, fijo; y solo en un punto libre la lectura del
 * patrón —en la exactitud una casilla por punto; en la repetibilidad, desde el lote C (2026-12-15), una en cada
 * toma, al lado de la del equipo—. Una casilla donde no cabe una lectura del patrón sería invitar a mandar lo
 * que el servidor rechaza.
 *
 * <p><b>Una repetibilidad con algún punto libre se pinta en cuadros</b>, uno por punto, como en la maqueta del
 * termohigrómetro: cada toma con su patrón y su equipo, y debajo lo que el servidor imprime. El foco recorre
 * un punto entero, toma a toma, antes que el siguiente. Un punto con valor nominal en la misma prueba tiene su
 * cuadro con una sola casilla por toma. Sin puntos libres, la tabla de siempre, un punto por columna.
 *
 * <p><b>No calcula nada.</b> El error, la desviación, la incertidumbre y la conformidad de cada punto los da
 * el servidor al guardar, y la pantalla enseña lo que el informe imprime. En la repetibilidad la media, E, s y
 * U se quedan en «—» hasta que el servidor da el resultado, que es con todas las lecturas y la referencia:
 * decidido por el usuario el 2026-12-11, no se enseña un número distinto del que se firma.
 *
 * <p><b>Se guarda sola</b> al salir de cada casilla, como la tabla de verificación: se manda el parámetro
 * entero, que sustituye al anterior: la resolución sola también, y borrar todas las lecturas manda la tabla
 * vacía. Ningún dato es obligatorio para guardar, pero el servidor no registra nada sin la resolución del
 * equipo, así que sin ella se avisa y no se manda.
 *
 * <p><b>Una prueba que llega terminada se pliega en una línea</b> —«✓ Exactitud · 5 de 5 conformes … Ver»—,
 * como en la maqueta de la báscula: lo que se mira en la captura es lo que falta.
 *
 * <p><b>El formulario se rehace sin crear controles nuevos</b>: tras cada guardado llega la calibración
 * recalculada y las casillas que ya existen cambian de valor; solo se añaden o quitan las que la plantilla
 * añadió o quitó. Y el estado —editable o no— se vuelve a aplicar al rehacerlo, porque un control añadido a
 * un formulario desactivado nace activo.
 */
@Component({
  selector: 'app-bloque-de-parametro',
  imports: [ReactiveFormsModule],
  templateUrl: './bloque-de-parametro.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BloqueDeParametro {
  readonly idReporte = input.required<string>();
  readonly parametro = input.required<ParametroDeCalibracion>();
  /** El número del bloque en la ficha: 3, 4… */
  readonly numero = input.required<number>();
  readonly editable = input(false);
  /**
   * Si el reporte está cerrado: lo dice la calibración (`FINALIZADO`), no `editable`, que también es falso para
   * quien solo puede leer un borrador.
   */
  readonly cerrado = input(false);
  /** Si empieza desplegado: lo decide la captura, que ve todos los parámetros. */
  readonly desplegadoAlEmpezar = input(true);

  /** Pide la ventana para elegir los patrones de este parámetro. */
  readonly elegirPatrones = output<void>();

  /**
   * Lo que el servidor tiene de este parámetro: lo que llega de la ficha y, antes, la respuesta de cada
   * guardado. Es de lo que el bloque se pinta y se rehace.
   *
   * <p>No basta con la entrada. La respuesta del guardado entra en la caché antes de que la mutación avise, pero
   * la consulta se entera un tic después, y al apagarse {@link EstadoDeGuardado.pendiente} el bloque se rehacía
   * en ese tic con la calibración de antes: «31,0» pasaba a vacía y luego a «31», y «0,010» acababa en «0,01».
   * Con la respuesta aquí, se rehace con lo guardado, y lo escrito que vale lo mismo se queda como se escribió.
   */
  protected readonly enElServidor = linkedSignal(() => this.parametro());

  private readonly fb = inject(FormBuilder);
  protected readonly registro = inject(CalibracionApi).registrarParametro();

  private readonly abiertoAMano = signal(false);
  protected readonly desplegado = computed(
    () => this.desplegadoAlEmpezar() || this.abiertoAMano() || !this.editable(),
  );

  private readonly tituloDelBloque = viewChild.required<ElementRef<HTMLElement>>('tituloDelBloque');

  /** Lo despliega, y el foco va a su título: el botón «Abrir» desaparece al desplegarlo. */
  protected abrir(): void {
    this.abiertoAMano.set(true);
    this.tituloDelBloque().nativeElement.focus();
  }

  // --- El formulario -----------------------------------------------------------

  protected readonly formulario = this.fb.group({
    resolucion: this.fb.nonNullable.control(''),
    puntos: this.fb.record<GrupoDePunto>({}),
  });

  private get grupos(): FormRecord<GrupoDePunto> {
    return this.formulario.controls.puntos;
  }

  /** Lo escrito como señal: un formulario reactivo no lo es. Y una vuelta más cada vez que se rehace. */
  private readonly escrito = toSignal(this.formulario.valueChanges);
  private readonly rehecho = signal(0);
  /**
   * Una vuelta más cada vez que se sale de una casilla cambiada: es cuando se revisa lo escrito. Revisarlo a
   * cada tecla anunciaba «no es un número» por el lector de pantalla mientras se escribía «19,» camino de
   * «19,7».
   */
  private readonly revisado = signal(0);

  protected patronDe(idPunto: string): FormControl<string> {
    return this.grupos.controls[idPunto]?.controls.patron ?? this.fb.nonNullable.control('');
  }

  /** La lectura del patrón en una toma de un punto libre de la repetibilidad. */
  protected patronDeToma(idPunto: string, indice: number): FormControl<string> {
    return (
      this.grupos.controls[idPunto]?.controls.patrones.at(indice) ?? this.fb.nonNullable.control('')
    );
  }

  protected lecturaDe(idPunto: string, indice: number): FormControl<string> {
    return (
      this.grupos.controls[idPunto]?.controls.lecturas.at(indice) ?? this.fb.nonNullable.control('')
    );
  }

  // --- Lo que se pinta -----------------------------------------------------------

  protected readonly nombre = computed(() => this.enElServidor().nombre ?? '');
  protected readonly unidad = computed(() => this.enElServidor().unidad ?? '');
  protected readonly idDelBloque = computed(() => `parametro-${this.enElServidor().id}`);

  /**
   * Con cuántos decimales se escriben las lecturas, el nominal y la carga: los de la resolución del equipo
   * (decidido el 2026-12-11). Con 0,1 una lectura de 19 se lee «19,0», como la escribió quien la tomó.
   */
  protected readonly decimales = computed(() =>
    decimalesDeLaResolucion(
      this.enElServidor().resolucion ?? this.enElServidor().resolucionAnterior,
    ),
  );

  protected readonly conResolucion = conResolucion;

  protected readonly pruebas = computed<readonly PruebaEnPantalla[]>(() =>
    (this.enElServidor().pruebas ?? []).map((prueba) => {
      const forma = (prueba.forma ?? 'EXACTITUD') as PruebaEnPantalla['forma'];
      const repeticiones = Math.max(1, prueba.repeticiones ?? 1);
      const puntos = (prueba.puntos ?? []).map((punto, indice) =>
        this.enPantalla(prueba, forma, punto, indice),
      );
      const enCuadros = puntos.some((punto) => punto.porToma);

      return {
        prueba,
        forma,
        titulo: enCuadros
          ? `Repetibilidad · ${puntos.length} ${puntos.length === 1 ? 'punto' : 'puntos'}, ${repeticiones} tomas por punto`
          : this.tituloDe(forma, repeticiones),
        repeticiones,
        puntos,
        hayLibres: puntos.some((punto) => punto.libre),
        todosLibres: puntos.length > 0 && puntos.every((punto) => punto.libre),
        enCuadros,
      };
    }),
  );

  private enPantalla(
    prueba: PruebaDeCalibracion,
    forma: PruebaEnPantalla['forma'],
    punto: PuntoDeCalibracion,
    indice: number,
  ): PuntoEnPantalla {
    const posiciones = forma === 'POSICIONES';
    const libre = !posiciones && (punto.valor === null || punto.valor === undefined);

    return {
      punto,
      porToma: !posiciones && patronPorToma(forma, punto, this.cerrado()),
      nombre: posiciones
        ? String(indice + 1)
        : `${forma === 'REPETIBILIDAD' ? 'R' : 'X'}${indice + 1}`,
      libre,
      referenciaFija: libre ? '' : conResolucion(punto.referencia, this.decimales()),
      patronDeAntes:
        forma === 'REPETIBILIDAD' && libre && !patronPorToma(forma, punto, this.cerrado())
          ? conResolucion(punto.lecturaPatron, this.decimales())
          : '',
      emp: `±${conComa(punto.emp)}${punto.empInterpolado ? ' †' : ''}`,
    };
  }

  private tituloDe(forma: PruebaEnPantalla['forma'], repeticiones: number): string {
    if (forma === 'POSICIONES') {
      return 'Posiciones · excentricidad';
    }
    const cuantas =
      repeticiones === 1
        ? 'una lectura por punto'
        : `${EN_LETRAS[repeticiones] ?? repeticiones} lecturas por punto`;

    return `${forma === 'REPETIBILIDAD' ? 'Repetibilidad' : 'Exactitud'} · ${cuantas}`;
  }

  /** «EMP ±3 °C en todos los puntos», o que cambia de un punto a otro y va en cada uno. */
  protected readonly resumenDelEmp = computed(() => {
    const emps = new Set(
      this.pruebas().flatMap((prueba) => prueba.puntos.map((punto) => punto.emp)),
    );
    const enCero = this.enElServidor().resolucionEnCero ? ' · resolución también en cero' : '';

    if (emps.size === 1) {
      return `EMP ${[...emps][0]} ${this.unidad()} en todos los puntos${enCero}`;
    }

    return emps.size ? `EMP distinto en cada punto${enCero}` : '';
  });

  protected readonly empUniforme = computed(
    () => new Set(this.pruebas().flatMap((p) => p.puntos.map((punto) => punto.emp))).size <= 1,
  );

  /** Cuántas lecturas del equipo pide el parámetro entero: lo que el bloque plegado dice. */
  protected readonly lecturasPedidas = computed(() =>
    this.pruebas().reduce((suma, prueba) => suma + prueba.puntos.length * prueba.repeticiones, 0),
  );

  /**
   * Las lecturas del equipo escritas en una prueba, o en todo el parámetro. Contar no es calcular. Donde el
   * patrón se lee en cada toma, una toma cuenta cuando tiene las dos lecturas, la del patrón y la del equipo.
   */
  protected escritasEn(prueba?: PruebaEnPantalla): number {
    return (prueba ? [prueba] : this.pruebas()).reduce(
      (suma, una) =>
        suma + una.puntos.reduce((deLaPrueba, punto) => deLaPrueba + this.escritasDe(punto), 0),
      0,
    );
  }

  /** Las lecturas escritas de un punto; o sus tomas con las dos lecturas, si el patrón se lee en cada una. */
  protected escritasDe(punto: PuntoEnPantalla): number {
    this.escrito();
    this.rehecho();
    const grupo = this.grupos.controls[punto.punto.id!];
    if (!grupo) {
      return 0;
    }
    const escrita = (control: FormControl<string> | undefined) =>
      !!control && leerNumero(control.value).valor !== null;

    return grupo.controls.lecturas.controls.filter(
      (control, indice) =>
        escrita(control) && (!punto.porToma || escrita(grupo.controls.patrones.at(indice))),
    ).length;
  }

  /** Lo que la plantilla pide de cada prueba, para el bloque plegado: «exactitud en 5 puntos». */
  protected readonly descripcion = computed(() => {
    const partes = this.pruebas().map((prueba) => {
      const n = prueba.puntos.length;
      if (prueba.forma === 'POSICIONES') {
        return `posiciones en ${n} ${n === 1 ? 'lugar' : 'lugares'}`;
      }
      const nombre = prueba.forma === 'REPETIBILIDAD' ? 'repetibilidad' : 'exactitud';

      return prueba.repeticiones > 1
        ? `${nombre} en ${n} ${n === 1 ? 'punto' : 'puntos'} × ${prueba.repeticiones}`
        : `${nombre} en ${n} ${n === 1 ? 'punto' : 'puntos'}`;
    });
    const texto = partes.join(', ').replace(/, ([^,]*)$/, ' y $1');

    return texto ? `${texto.charAt(0).toUpperCase()}${texto.slice(1)}.` : '';
  });

  /** Los conformes de una prueba, según el servidor. */
  protected conformesEn(prueba: PruebaEnPantalla): number {
    return prueba.puntos.filter((punto) => punto.punto.resultado?.conforme).length;
  }

  // --- Las pruebas terminadas, plegadas en una línea ---------------------------

  /**
   * Las pruebas que se vieron sin poder plegarse en algún momento desde que se abrió la ficha —sin terminar o
   * con un punto no conforme—. Una prueba que se termina o se corrige mientras se escribe no se pliega bajo
   * los dedos: solo las que ya llegaron terminadas y conformes.
   */
  private readonly vistasDesplegadas = signal<ReadonlySet<string>>(new Set());
  /** Si se pidió ver las pruebas terminadas, con «Ver». */
  protected readonly verTerminadas = signal(false);

  /** Terminada: el servidor juzgó todos sus puntos. */
  private terminada(prueba: PruebaEnPantalla): boolean {
    return prueba.puntos.length > 0 && prueba.puntos.every((punto) => !!punto.punto.resultado);
  }

  /** Terminada y con todos sus puntos conformes: lo único que puede plegarse. */
  private terminadaYConforme(prueba: PruebaEnPantalla): boolean {
    return (
      this.terminada(prueba) && prueba.puntos.every((punto) => punto.punto.resultado?.conforme)
    );
  }

  /**
   * Las que se pliegan en una línea, como en la maqueta de la báscula: «✓ Exactitud · 5 de 5 conformes». Solo
   * en un borrador —un reporte cerrado se lee entero—, solo las que llegaron terminadas, y nunca una con un
   * punto no conforme, que es justo lo que hay que mirar; ni la que se corrige después, mientras se escribe.
   */
  protected readonly plegables = computed(() =>
    this.editable()
      ? this.pruebas().filter(
          (prueba) =>
            this.terminadaYConforme(prueba) && !this.vistasDesplegadas().has(prueba.prueba.id!),
        )
      : [],
  );

  protected plegada(prueba: PruebaEnPantalla): boolean {
    return !this.verTerminadas() && this.plegables().includes(prueba);
  }

  /** Lo que dice la línea de una prueba terminada: lo mismo que su contador. */
  protected resumenDe(prueba: PruebaEnPantalla): string {
    const total = prueba.puntos.length * prueba.repeticiones;
    if (prueba.forma === 'EXACTITUD') {
      return `${this.conformesEn(prueba)} de ${prueba.puntos.length} conformes`;
    }

    return prueba.forma === 'POSICIONES'
      ? `${this.escritasEn(prueba)} de ${total} posiciones`
      : `${this.escritasEn(prueba)} de ${total} ${prueba.enCuadros ? 'tomas' : 'lecturas'}`;
  }

  protected nombreDe(prueba: PruebaEnPantalla): string {
    return prueba.titulo.split(' · ')[0];
  }

  // --- Los patrones -----------------------------------------------------------

  protected readonly patrones = computed(() => this.enElServidor().patrones ?? []);

  /** «Cert. CC 485407 · vence 10 nov 2026 · U 0,3 °C (k = 2)». */
  protected fichaDe(patron: PatronDeCalibracion): string {
    const partes = [
      patron.certificado ? `Cert. ${patron.certificado}` : '',
      patron.vencimiento ? `vence ${fechaCorta(patron.vencimiento)}` : '',
      patron.incertidumbre !== null && patron.incertidumbre !== undefined
        ? `U ${conComa(patron.incertidumbre)} ${this.unidad()} (k = ${conComa(patron.factorCobertura ?? 2)})`
        : '',
    ];

    return partes.filter(Boolean).join(' · ');
  }

  // --- La resolución -----------------------------------------------------------

  /** Si lo que hay en la casilla es la resolución de la calibración anterior: se dice, y se puede cambiar. */
  protected readonly resolucionSugerida = computed(() => {
    this.escrito();
    this.rehecho();
    const anterior = this.enElServidor().resolucionAnterior;

    return (
      anterior !== null &&
      anterior !== undefined &&
      leerNumero(this.formulario.controls.resolucion.value).valor === anterior
    );
  });

  // --- El resultado de cada punto ----------------------------------------------

  /**
   * Lo que dice la columna «Resultado»: el veredicto del servidor, con «*» si está marcado —su error más la
   * incertidumbre pasa del EMP—, o por qué todavía no hay veredicto.
   */
  protected veredicto(prueba: PruebaEnPantalla, punto: PuntoEnPantalla): VeredictoDePunto {
    const resultado = punto.punto.resultado;
    const parametro = this.enElServidor();

    if (resultado) {
      if (!resultado.conforme) {
        return { texto: 'No conforme', estado: 'no-conforme' };
      }

      return { texto: resultado.marcado ? 'Conforme *' : 'Conforme', estado: 'conforme' };
    }
    if (parametro.obsoleto) {
      return { texto: 'Por volver a enviar', estado: 'pendiente' };
    }

    const tomadas = this.tomadasEnElServidor(punto);
    const faltan = prueba.repeticiones - tomadas;
    if (faltan > 0 && prueba.enCuadros) {
      return {
        texto: faltan === 1 ? 'Falta 1 toma' : `Faltan ${faltan} tomas`,
        estado: 'pendiente',
      };
    }
    if (faltan > 0) {
      return {
        texto: prueba.repeticiones === 1 ? 'Falta' : `Faltan ${faltan}`,
        estado: 'pendiente',
      };
    }
    if (
      punto.libre &&
      !punto.porToma &&
      (punto.punto.lecturaPatron === null || punto.punto.lecturaPatron === undefined)
    ) {
      return { texto: 'Falta el patrón', estado: 'pendiente' };
    }
    if (parametro.resolucion === null || parametro.resolucion === undefined) {
      return { texto: 'Falta la resolución', estado: 'pendiente' };
    }

    return { texto: 'Sin patrón elegido', estado: 'pendiente' };
  }

  /**
   * Las lecturas que el servidor guarda de un punto; donde el patrón se lee en cada toma, las tomas que tienen
   * las dos —la misma secuencia en las dos listas—.
   */
  private tomadasEnElServidor(punto: PuntoEnPantalla): number {
    const lecturas = punto.punto.lecturas ?? [];
    if (!punto.porToma) {
      return lecturas.length;
    }
    const delPatron = new Set((punto.punto.lecturasPatron ?? []).map((l) => l.secuencia));

    return lecturas.filter((lectura) => delPatron.has(lectura.secuencia)).length;
  }

  /**
   * La lectura única del patrón que un borrador de antes guarda en un punto que ahora la lee en cada toma: se
   * enseña para poder pasarla a mano, porque no se reparte entre las tomas —sería inventar— y el servidor ya no
   * la admite ahí, así que el siguiente guardado no la lleva. Nula si no hay.
   */
  protected lecturaUnicaDeAntes(punto: PuntoEnPantalla): string | null {
    const lectura = punto.punto.lecturaPatron;

    return punto.porToma && lectura !== null && lectura !== undefined
      ? conResolucion(lectura, this.decimales())
      : null;
  }

  /**
   * Por qué no se puede mandar todavía el parámetro de un borrador de antes, o nulo si se puede: algún punto
   * enseña la lectura única del patrón y no tiene ninguna toma del patrón escrita. El parámetro viaja entero y
   * sustituye al guardado, y el servidor ya no admite la lectura única en la repetibilidad, así que cualquier
   * envío —«Volver a enviar» o el guardado al salir de otra casilla— la borraría antes de que nadie la copie.
   */
  protected readonly sinCopiarLaLecturaUnica = computed(() => {
    this.escrito();
    this.rehecho();
    const nombres = this.pruebas()
      .flatMap((prueba) => prueba.puntos)
      .filter(
        (punto) =>
          this.lecturaUnicaDeAntes(punto) !== null &&
          !(this.grupos.controls[punto.punto.id!]?.controls.patrones.controls ?? []).some(
            (control) => leerNumero(control.value).valor !== null,
          ),
      )
      .map((punto) => punto.nombre);

    if (!nombres.length) {
      return null;
    }
    const cuales =
      nombres.length === 1
        ? `del punto ${nombres[0]}`
        : `de los puntos ${nombres.slice(0, -1).join(', ')} y ${nombres[nombres.length - 1]}`;

    return `Antes de enviar, anote en las tomas la lectura única del patrón ${cuales}: al enviar el parámetro se borra.`;
  });

  /**
   * Lo que el informe imprime de un punto: el texto exacto que manda el servidor —la U a dos cifras, la media y
   * el error al último decimal de la U, la desviación a dos cifras—, con coma. «—» mientras no hay resultado.
   * Donde el patrón se lee en cada toma, también su media, a la posición de la U como la del equipo.
   */
  protected impreso(punto: PuntoEnPantalla) {
    const impreso = punto.punto.resultado?.impreso;
    if (!impreso) {
      return { media: '—', mediaPatron: '—', error: '—', desviacion: '—', u: '—' };
    }

    return {
      media: textoImpreso(impreso.media),
      mediaPatron: textoImpreso(impreso.mediaPatron),
      error: conSigno(impreso.error),
      desviacion: textoImpreso(impreso.desviacion),
      u: impreso.uExpandida ? `±${textoImpreso(impreso.uExpandida)}` : '—',
    };
  }

  // --- Los nombres para el lector de pantalla ----------------------------------

  protected etiquetaDelPatron(punto: PuntoEnPantalla): string {
    return `Lectura del patrón en el punto ${punto.nombre} de ${this.nombre()}`;
  }

  /** «Patrón, toma 3 del punto R1 de Temperatura». */
  protected etiquetaDelPatronEnToma(punto: PuntoEnPantalla, indice: number): string {
    return `Patrón, toma ${indice + 1} del punto ${punto.nombre} de ${this.nombre()}`;
  }

  protected etiquetaDeLectura(
    prueba: PruebaEnPantalla,
    punto: PuntoEnPantalla,
    indice: number,
  ): string {
    if (prueba.enCuadros) {
      return `Equipo, toma ${indice + 1} del punto ${punto.nombre} de ${this.nombre()}`;
    }
    if (prueba.forma === 'POSICIONES') {
      return prueba.repeticiones === 1
        ? `Indicación en la posición ${punto.nombre} de ${this.nombre()}`
        : `Indicación ${indice + 1} en la posición ${punto.nombre} de ${this.nombre()}`;
    }
    if (prueba.forma === 'EXACTITUD' && prueba.repeticiones === 1) {
      return `Lectura del equipo en el punto ${punto.nombre} de ${this.nombre()}`;
    }

    return `Lectura ${indice + 1} del punto ${punto.nombre} de ${this.nombre()}`;
  }

  protected readonly indices = (n: number) => Array.from({ length: n }, (_, i) => i);

  // --- El plato de la báscula --------------------------------------------------

  /**
   * Dónde va cada posición en el plato, por su nombre: «Centro», «Adelante, izquierda»… Si alguna no se deja
   * situar, no se dibuja el plato: un dibujo con una posición en el sitio equivocado confunde más que la
   * tabla sola.
   */
  protected plato(prueba: PruebaEnPantalla) {
    const lugares = prueba.puntos.map((punto) => this.lugar(punto.punto.posicion ?? ''));
    if (!lugares.length || lugares.some((lugar) => !lugar)) {
      return null;
    }
    const siguiente = prueba.puntos.findIndex(
      (punto) => (punto.punto.lecturas?.length ?? 0) < prueba.repeticiones,
    );

    return {
      puntos: prueba.puntos.map((punto, indice) => ({
        nombre: punto.nombre,
        ...lugares[indice]!,
        siguiente: indice === siguiente,
      })),
      descripcion:
        siguiente < 0
          ? 'Plato visto desde arriba; todas las posiciones están tomadas'
          : `Plato visto desde arriba; la posición ${prueba.puntos[siguiente].nombre} está pendiente`,
    };
  }

  private lugar(nombre: string): { x: number; y: number } | null {
    const texto = normalizar(nombre);
    const y = /adelante|frente|delante/.test(texto)
      ? LEJOS
      : /atras|fondo/.test(texto)
        ? BORDE
        : null;
    const x = /izquierda/.test(texto) ? BORDE : /derecha/.test(texto) ? LEJOS : null;

    if (x === null && y === null) {
      return /centro/.test(texto) ? { x: MEDIO, y: MEDIO } : null;
    }

    return { x: x ?? MEDIO, y: y ?? MEDIO };
  }

  // --- Guardar -------------------------------------------------------------------

  /** Lo que impide mandar el parámetro, en palabras. Nulo si no hay nada que decir. */
  protected readonly aviso = signal<string | null>(null);
  protected readonly guardado = signal(false);

  /**
   * Si hay algo escrito sin guardar —también una casilla mal escrita o sin la resolución—, si el último guardado
   * no llegó y si se ofrece «Volver a guardar». Las reglas, en {@link EstadoDeGuardado}.
   */
  protected readonly estado = injectEstadoDeGuardado({
    editable: this.editable,
    enVuelo: this.registro.isPending,
    titulo: () => this.tituloDelBloque().nativeElement,
    boton: () => this.botonVolverAGuardar()?.nativeElement,
  });

  /** El «Volver a guardar» del aviso, si está a la vista. */
  private readonly botonVolverAGuardar = viewChild<ElementRef<HTMLElement>>('botonVolverAGuardar');

  /**
   * Las casillas que no son un número, por su nombre accesible: se listan debajo de la tabla. Se revisan al
   * salir de la casilla, no a cada tecla.
   */
  protected readonly casillasMalEscritas = computed(() => {
    this.revisado();
    this.rehecho();
    const malas: { etiqueta: string; error: string; control: FormControl<string> }[] = [];
    const resolucion = leerNumero(this.formulario.controls.resolucion.value);

    if (resolucion.error) {
      malas.push({
        etiqueta: `Resolución del equipo de ${this.nombre()}`,
        error: resolucion.error,
        control: this.formulario.controls.resolucion,
      });
    }
    for (const prueba of this.pruebas()) {
      for (const punto of prueba.puntos) {
        const grupo = this.grupos.controls[punto.punto.id!];
        if (!grupo) {
          continue;
        }
        const patron = leerNumero(grupo.controls.patron.value);
        if (punto.libre && !punto.porToma && patron.error) {
          malas.push({
            etiqueta: this.etiquetaDelPatron(punto),
            error: patron.error,
            control: grupo.controls.patron,
          });
        }
        grupo.controls.lecturas.controls.forEach((control, indice) => {
          // En el orden en que se recorren las casillas: el patrón de la toma antes que el equipo.
          const delPatron = grupo.controls.patrones.at(indice);
          const patronLeido = delPatron ? leerNumero(delPatron.value) : null;
          if (punto.porToma && delPatron && patronLeido?.error) {
            malas.push({
              etiqueta: this.etiquetaDelPatronEnToma(punto, indice),
              error: patronLeido.error,
              control: delPatron,
            });
          }
          const leida = leerNumero(control.value);
          if (leida.error) {
            malas.push({
              etiqueta: this.etiquetaDeLectura(prueba, punto, indice),
              error: leida.error,
              control,
            });
          }
        });
      }
    }

    return malas;
  });

  protected malEscrita(control: FormControl<string>): boolean {
    return this.casillasMalEscritas().some((mala) => mala.control === control);
  }

  protected readonly hayError = computed(() => this.registro.isError());

  /** Lo vuelve a mandar como al salir de una casilla: con la misma revisión, que sin resolución no manda nada. */
  protected volverAGuardar(): void {
    if (this.sinCopiarLaLecturaUnica()) {
      return;
    }
    this.estado.volverAGuardar(() => {
      this.formulario.markAsDirty();

      return this.mandar();
    });
  }
  protected readonly mensajeDeError = computed(() => traducirError(this.registro.error()));
  protected readonly detalles = computed(() => detallesDe(this.registro.error()));

  constructor() {
    // Se rehace con lo que el servidor tiene, mientras nadie esté escribiendo: sin la guarda, la respuesta de
    // un guardado pisaría lo que se teclea en la casilla siguiente.
    effect(() => {
      const parametro = this.enElServidor();

      if (this.estado.pendiente()) {
        return;
      }

      untracked(() => this.rehacer(parametro));
    });

    // Lo que se teclea o se pega; rehacer y cambiar de estado no emiten.
    this.formulario.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => this.estado.escrito());

    effect(() => this.aplicarEstado(this.editable()));

    effect(() => {
      const desplegadas = this.pruebas()
        .filter((prueba) => !this.terminadaYConforme(prueba))
        .map((prueba) => prueba.prueba.id!);

      untracked(() => {
        if (desplegadas.some((id) => !this.vistasDesplegadas().has(id))) {
          this.vistasDesplegadas.update((vistas) => new Set([...vistas, ...desplegadas]));
        }
      });
    });
  }

  /**
   * Pega una columna desde el portapapeles, hacia abajo desde la casilla en que se pega: lo que la maqueta
   * promete para la repetibilidad, donde se toman diez lecturas seguidas. Una fila pegada con tabuladores
   * también llena hacia abajo. Un solo valor se pega como siempre.
   *
   * <p>Con la regla de {@link bloquePegado}: los renglones vacíos del final se quitan, y uno en medio —o una
   * celda en blanco— deja su lectura como estaba, sin correr las de debajo a la suya.
   */
  protected pegar(evento: ClipboardEvent, idPunto: string, desde: number): void {
    const valores = bloquePegado(evento.clipboardData?.getData('text')).flat();

    if (valores.length < 2 || !this.editable()) {
      return;
    }
    evento.preventDefault();

    const lecturas = this.grupos.controls[idPunto]?.controls.lecturas;
    valores.forEach((valor, k) => {
      if (valor) {
        lecturas?.at(desde + k)?.setValue(valor);
      }
    });
    this.formulario.markAsDirty();
    this.guardar();
  }

  /**
   * Pega en un cuadro de tomas desde una hoja de cálculo (lote C): un bloque de dos columnas, pegado en la
   * casilla «Patrón», llena el patrón y el equipo de cada toma desde la de la casilla hacia abajo; uno de una
   * columna, la columna de la casilla. Un solo valor se pega como siempre. Lo que no cabe en las tomas del punto
   * se descarta, y una celda en blanco —un renglón vacío en medio, una toma sin el patrón— deja su casilla como
   * estaba: las de debajo no se corren.
   *
   * <p>Dos columnas pegadas en «Equipo» no pegan nada: la primera iría al patrón, a la izquierda de donde se
   * pegó, y lo sobrescribiría sin que nadie lo viera venir. Se dice desde dónde hacerlo.
   */
  protected pegarTomas(
    evento: ClipboardEvent,
    idPunto: string,
    desde: number,
    columna: 'patron' | 'equipo',
  ): void {
    const filas = bloquePegado(evento.clipboardData?.getData('text'));
    const dosColumnas = filas.some((fila) => fila.length > 1);

    if ((filas.length < 2 && !dosColumnas) || !this.editable()) {
      return;
    }
    evento.preventDefault();
    if (dosColumnas && columna === 'equipo') {
      this.aviso.set(
        'Para pegar el patrón y el equipo a la vez, hágalo desde la casilla «Patrón».',
      );
      return;
    }

    const grupo = this.grupos.controls[idPunto];
    const poner = (control: FormControl<string> | undefined, celda: string | undefined) => {
      if (control && celda) {
        control.setValue(celda);
      }
    };
    filas.forEach((fila, k) => {
      const patron = grupo?.controls.patrones.at(desde + k);
      const equipo = grupo?.controls.lecturas.at(desde + k);
      if (dosColumnas) {
        poner(patron, fila[0]);
        poner(equipo, fila[1]);
      } else {
        poner(columna === 'patron' ? patron : equipo, fila[0]);
      }
    });
    this.formulario.markAsDirty();
    this.guardar();
  }

  /**
   * Manda el parámetro entero si hay algo que mandar y se puede. Lo que lo impide se dice en {@link aviso};
   * el servidor lo rechazaría igual, pero con un 400.
   */
  guardar(): void {
    this.mandar();
  }

  /** {@link guardar}, diciendo si mandó algo. */
  private mandar(): boolean {
    this.revisado.update((n) => n + 1);
    if (!this.editable() || !this.formulario.dirty) {
      return false;
    }
    this.estado.escrito();

    const armado = this.armar();
    this.aviso.set(armado.aviso);
    if (!armado.lecturas) {
      // Con un aviso, lo escrito se puede mandar en cuanto se corrija, y el de volver a guardar sigue valiendo.
      // Sin él, no hay nada que mandar.
      if (!armado.aviso) {
        this.nadaQueMandar();
      }
      return false;
    }

    this.guardado.set(false);
    this.registro.mutate(
      { id: this.idReporte(), idParametro: this.parametro().id!, lecturas: armado.lecturas },
      // Lo escrito se queda sucio tras un fallo que el servidor no decidió: lo vuelve a mandar la siguiente
      // salida de una casilla cambiada o «Volver a guardar».
      this.estado.alMandar(
        () => JSON.stringify(this.formulario.getRawValue()),
        (calibracion: Calibracion) => {
          const delServidor = calibracion.parametros?.find((p) => p.id === this.parametro().id);
          if (delServidor) {
            this.enElServidor.set(delServidor);
          }
        },
        // Solo se da por guardado si nadie cambió nada mientras tanto: si no, eso sigue pendiente.
        () => {
          this.formulario.markAsPristine();
          this.guardado.set(true);
        },
      ),
    );

    return true;
  }

  /**
   * No hay nada que mandar, y nada que decir de lo que se mandó antes: lo escrito deja de estar pendiente y el
   * error del último guardado se olvida —sin eso el aviso de abajo pasaba a «No se pudo completar la
   * operación», sin nada que reintentar—. El bloque se rehace con lo que el servidor tiene. Con un guardado
   * en vuelo no se toca nada: olvidar la mutación dejaría su respuesta sin nadie que la atienda.
   */
  private nadaQueMandar(): void {
    if (!this.registro.isPending()) {
      this.formulario.markAsPristine();
      this.registro.reset();
    }
    this.estado.nadaQueMandar();
  }

  /** Lo que se manda, o por qué no. */
  private armar(): { lecturas?: LecturasDeParametro; aviso: string | null } {
    if (this.casillasMalEscritas().length) {
      return { aviso: 'Hay casillas que no son un número: corríjalas para guardar.' };
    }
    const sinCopiar = this.sinCopiarLaLecturaUnica();
    if (sinCopiar) {
      return { aviso: sinCopiar };
    }

    const puntos: PuntoMedido[] = [];
    for (const prueba of this.pruebas()) {
      for (const punto of prueba.puntos) {
        const grupo = this.grupos.controls[punto.punto.id!];
        if (!grupo) {
          continue;
        }
        const lecturas = grupo.controls.lecturas.controls.flatMap((control, indice) => {
          const valor = leerNumero(control.value).valor;

          return valor === null ? [] : [{ secuencia: indice + 1, valor }];
        });
        // La lectura única del patrón solo de un punto libre de la exactitud, y las de cada toma solo de uno
        // libre de la repetibilidad: en cualquier otro el servidor responde 400.
        const lecturaPatron =
          punto.libre && !punto.porToma ? leerNumero(grupo.controls.patron.value).valor : null;
        const lecturasPatron = punto.porToma
          ? grupo.controls.patrones.controls.flatMap((control, indice) => {
              const valor = leerNumero(control.value).valor;

              return valor === null ? [] : [{ secuencia: indice + 1, valor }];
            })
          : [];

        if (lecturas.length || lecturaPatron !== null || lecturasPatron.length) {
          puntos.push({
            idPunto: punto.punto.id!,
            ...(lecturaPatron !== null ? { lecturaPatron } : {}),
            ...(lecturasPatron.length ? { lecturasPatron } : {}),
            ...(lecturas.length ? { lecturas } : {}),
          });
        }
      }
    }

    const resolucion = leerNumero(this.formulario.controls.resolucion.value).valor;

    // Sin ningún punto se manda igual: la resolución sola se guarda, y una tabla vacía borra las lecturas
    // que hubiera —también las del patrón—. Lo que el servidor no admite es que falte también la resolución.
    if (resolucion === null) {
      return {
        aviso: puntos.length
          ? 'Para guardar las lecturas hace falta la resolución del equipo.'
          : this.teniaLecturas()
            ? 'Para borrar las lecturas hace falta la resolución del equipo.'
            : null,
      };
    }
    if (resolucion <= 0) {
      return { aviso: 'La resolución del equipo tiene que ser mayor que cero.' };
    }

    return { lecturas: { resolucion, puntos }, aviso: null };
  }

  /** Si el servidor guarda alguna lectura de este parámetro, del equipo o del patrón. */
  private teniaLecturas(): boolean {
    return this.pruebas().some((prueba) =>
      prueba.puntos.some(
        (punto) =>
          !!punto.punto.lecturas?.length ||
          !!punto.punto.lecturasPatron?.length ||
          (punto.punto.lecturaPatron !== null && punto.punto.lecturaPatron !== undefined),
      ),
    );
  }

  /** Los decimales con que se rehízo el bloque la última vez: si la resolución los cambia, se reescriben. */
  private decimalesPuestos: number | null = null;

  /**
   * Pone en el formulario lo que el servidor tiene. Reutiliza los controles que ya existen y solo cambia sus
   * valores; y si el número escrito es el mismo que el guardado, deja el texto como se escribió —«19,0» no se
   * vuelve «19» al guardarse—. Lo que llega del servidor se escribe con los decimales de la resolución, así que
   * «19,0» se sigue leyendo «19,0» al recargar y en un reporte cerrado.
   *
   * <p>Salvo si la resolución cambió de decimales —de 0,1 a 0,01—: entonces las lecturas que se ven se reescriben
   * con los nuevos, «19,0» pasa a «19,00». Nunca la que se está tecleando: mientras haya algo escrito sin
   * confirmar, el bloque no se rehace.
   */
  private rehacer(parametro: ParametroDeCalibracion): void {
    const decimales = untracked(() => this.decimales());
    const otrosDecimales = this.decimalesPuestos !== null && this.decimalesPuestos !== decimales;
    this.decimalesPuestos = decimales;
    const poner = (
      control: FormControl<string>,
      valor: number | null | undefined,
      minimo = 0,
      reescribir = false,
    ) => {
      const guardado = valor ?? null;
      if (
        reescribir ||
        leerNumero(control.value).valor !== guardado ||
        leerNumero(control.value).error
      ) {
        control.setValue(enCasilla(guardado, minimo), { emitEvent: false });
      }
    };

    poner(
      this.formulario.controls.resolucion,
      parametro.resolucion ?? parametro.resolucionAnterior ?? null,
    );

    const vigentes = new Set<string>();
    for (const prueba of parametro.pruebas ?? []) {
      const repeticiones = Math.max(1, prueba.repeticiones ?? 1);

      for (const punto of prueba.puntos ?? []) {
        const id = punto.id!;
        vigentes.add(id);
        const porToma = patronPorToma(
          prueba.forma,
          punto,
          untracked(() => this.cerrado()),
        );

        let grupo = this.grupos.controls[id];
        if (!grupo) {
          grupo = this.fb.group({
            patron: this.fb.nonNullable.control(''),
            patrones: this.fb.array<FormControl<string>>([]),
            lecturas: this.fb.array<FormControl<string>>([]),
          });
          this.grupos.addControl(id, grupo, { emitEvent: false });
        }

        // Donde el patrón se lee en cada toma, la lectura única de un borrador de antes no va en ninguna
        // casilla: no se reparte entre las tomas, y el servidor ya no la admite ahí.
        poner(
          grupo.controls.patron,
          porToma ? null : punto.lecturaPatron,
          decimales,
          otrosDecimales,
        );

        const tomas = (
          lista: FormArray<FormControl<string>>,
          cuantas: number,
          guardadas: readonly { secuencia?: number; valor?: number }[] | undefined,
        ) => {
          while (lista.length > cuantas) {
            lista.removeAt(lista.length - 1, { emitEvent: false });
          }
          while (lista.length < cuantas) {
            lista.push(this.fb.nonNullable.control(''), { emitEvent: false });
          }
          lista.controls.forEach((control, indice) =>
            poner(
              control,
              guardadas?.find((l) => l.secuencia === indice + 1)?.valor,
              decimales,
              otrosDecimales,
            ),
          );
        };
        tomas(grupo.controls.patrones, porToma ? repeticiones : 0, punto.lecturasPatron);
        tomas(grupo.controls.lecturas, repeticiones, punto.lecturas);
      }
    }

    for (const id of Object.keys(this.grupos.controls)) {
      if (!vigentes.has(id)) {
        this.grupos.removeControl(id, { emitEvent: false });
      }
    }

    this.formulario.markAsPristine();
    this.aplicarEstado(this.editable());
    this.rehecho.update((n) => n + 1);
  }

  private aplicarEstado(editable: boolean): void {
    if (editable) {
      this.formulario.enable({ emitEvent: false });
    } else {
      this.formulario.disable({ emitEvent: false });
    }
  }
}

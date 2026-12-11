import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { PlantillaDeCalibracionApi } from '../plantilla-de-calibracion-api';
import { CatalogoApi } from '../catalogo-api';
import { detallesDe, traducirError } from '../../../core/errores/traducir';
import { Patron, PlantillaDeCalibracion } from '../../../core/api/tipos';
import { PatronesDelParametro } from './patrones-del-parametro';
import {
  aPeticion,
  DESCRIPCION_DE_FORMA,
  escritoPeroInvalido,
  Forma,
  FORMAS,
  GrupoDeParametro,
  GrupoDePlantilla,
  GrupoDePrueba,
  grupoDeParametro,
  grupoDePrueba,
  grupoDePunto,
  incertidumbreEn,
  LARGO_DE_LA_POSICION,
  LARGO_DEL_METODO,
  LARGO_DEL_NOMBRE,
  llenar,
  MAXIMO_DE_PARAMETROS,
  MAXIMO_DE_PUNTOS,
  NOMBRE_DE_FORMA,
  NOMINAL_OBLIGATORIO,
  PlantillaEnEdicion,
  problemasDe,
  REPETICIONES_MAXIMAS,
  REPETICIONES_MINIMAS,
  repeticionesValidas,
  resumenDePrueba,
} from './plantilla-de-calibracion';

/** Las posiciones del plato que dibuja el recuadro, en el orden en que se numeran. */
const POSICIONES_DEL_PLATO: readonly { izquierda: number; arriba: number }[] = [
  { izquierda: 83, arriba: 83 },
  { izquierda: 16, arriba: 150 },
  { izquierda: 16, arriba: 16 },
  { izquierda: 150, arriba: 16 },
  { izquierda: 150, arriba: 150 },
];

/**
 * La plantilla de calibración de un tipo de equipo (V70, 2026-12-10): qué parámetros mide la calibración,
 * qué pruebas lleva cada uno, en qué puntos, con qué error máximo permitido y con qué patrones.
 *
 * <p>Página propia y no un bloque de la edición del tipo, como los patrones de la verificación: la plantilla
 * es un agregado aparte, con su ruta, y se guarda entera. Lo que se envía es lo que queda, de modo que un
 * parámetro quitado de la lista se retira, y una lista vacía retira la plantilla.
 *
 * <p><b>El servidor es la autoridad y la pantalla refleja sus reglas</b> —los topes, una prueba de cada forma
 * por parámetro, las lecturas de la repetibilidad entre 2 y 30— para que lo inválido no se pueda ni
 * escribir, y dice qué falta antes de guardar. Dos efectos de cambiar la <b>unidad</b> de un parámetro ya
 * guardado se avisan, porque el servidor los aplica en silencio: rehace sus pruebas y quita sus patrones.
 *
 * <p>Guardar no sale de la página: los patrones admitidos de un parámetro nuevo solo se pueden elegir cuando
 * el servidor le ha dado identificador, y la respuesta vuelve a llenar el formulario con ellos.
 */
@Component({
  selector: 'app-calibracion-del-tipo',
  imports: [ReactiveFormsModule, RouterLink, PatronesDelParametro],
  templateUrl: './calibracion-del-tipo.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CalibracionDelTipo {
  readonly id = input.required<string>();

  private readonly fb = inject(NonNullableFormBuilder);
  private readonly router = inject(Router);
  private readonly api = inject(PlantillaDeCalibracionApi);
  private readonly catalogo = inject(CatalogoApi);

  protected readonly tipo = this.catalogo.detalleTipo(this.id);
  protected readonly plantilla = this.api.plantilla(this.id);
  protected readonly patronesAdmitidos = this.api.patronesDeParametros(this.id);
  protected readonly patrones = this.catalogo.listarPatrones();
  protected readonly unidades = this.catalogo.unidadesConMagnitud();
  protected readonly guardado = this.api.declarar();

  protected readonly formulario: GrupoDePlantilla = this.fb.group({
    metodo: this.fb.control(''),
    parametros: this.fb.array<GrupoDeParametro>([]),
  });

  /** Lo escrito, como datos: de aquí salen lo que falta, los resúmenes y lo que se envía. */
  protected readonly escrito = toSignal(
    this.formulario.valueChanges.pipe(
      map(() => this.formulario.getRawValue() as PlantillaEnEdicion),
    ),
    { initialValue: this.formulario.getRawValue() as PlantillaEnEdicion },
  );

  protected readonly problemas = computed(() => problemasDe(this.escrito()));

  /** El mensaje del servidor, con su causa cuando la trae, o la confirmación de que se guardó. */
  protected readonly fallo = signal('');
  protected readonly detalles = signal<readonly string[]>([]);
  protected readonly confirmacion = signal('');

  /** Ya se guardó en esta visita: lo escrito está a salvo, y salir deja de ser «cancelar». */
  protected readonly yaGuardo = signal(false);

  /** Los parámetros desplegados. Al llegar, solo el primero. */
  protected readonly desplegados = signal<ReadonlySet<GrupoDeParametro>>(new Set());

  /** Lo último que el servidor dijo de la plantilla: contra esto se compara la unidad de cada parámetro. */
  private readonly vigente = signal<PlantillaDeCalibracion | undefined>(undefined);

  /** La unidad elegida en «Añadir parámetro». */
  protected readonly unidadNueva = signal('');

  /**
   * Lo guardado ya está en el formulario. Se llena una vez, con lo que el servidor dijo; guardar no lo
   * rehace, solo le pone los identificadores que el servidor dio.
   */
  private readonly llenado = signal(false);

  protected readonly NOMINAL_OBLIGATORIO = NOMINAL_OBLIGATORIO;
  protected readonly FORMAS = FORMAS;
  protected readonly NOMBRE_DE_FORMA = NOMBRE_DE_FORMA;
  protected readonly DESCRIPCION_DE_FORMA = DESCRIPCION_DE_FORMA;
  protected readonly MAXIMO_DE_PARAMETROS = MAXIMO_DE_PARAMETROS;
  protected readonly MAXIMO_DE_PUNTOS = MAXIMO_DE_PUNTOS;
  protected readonly REPETICIONES_MINIMAS = REPETICIONES_MINIMAS;
  protected readonly REPETICIONES_MAXIMAS = REPETICIONES_MAXIMAS;
  protected readonly LARGO_DEL_METODO = LARGO_DEL_METODO;
  protected readonly LARGO_DEL_NOMBRE = LARGO_DEL_NOMBRE;
  protected readonly LARGO_DE_LA_POSICION = LARGO_DE_LA_POSICION;
  protected readonly POSICIONES_DEL_PLATO = POSICIONES_DEL_PLATO;
  protected readonly repeticionesValidas = repeticionesValidas;

  constructor() {
    effect(() => {
      const guardada = this.plantilla.data();

      if (guardada && !this.llenado()) {
        this.llenado.set(true);
        this.rellenar(guardada);
      }
    });
  }

  protected readonly cargando = computed(
    () => this.tipo.isPending() || this.plantilla.isPending() || this.unidades.isPending(),
  );

  /**
   * Lo guardado llegó y está en el formulario. Guardar exige esto: la plantilla se envía entera, y un
   * formulario en blanco porque la carga falló retiraría la plantilla de verdad.
   */
  protected readonly listo = computed(
    () => this.tipo.isSuccess() && this.plantilla.isSuccess() && this.llenado(),
  );

  /** La plantilla no se pudo traer y nunca llegó al formulario: se dice, y no se enseña uno vacío. */
  protected readonly fallaLaCarga = computed(
    () => !this.llenado() && (this.tipo.isError() || this.plantilla.isError()),
  );

  /** Los patrones del catálogo y los admitidos de cada parámetro llegaron: sin ellos no se eligen patrones. */
  protected readonly patronesListos = computed(
    () => this.patronesAdmitidos.isSuccess() && this.patrones.isSuccess(),
  );

  protected readonly errorDePatrones = computed(() => {
    const error = this.patronesAdmitidos.error() ?? this.patrones.error();

    return error ? traducirError(error) : '';
  });

  protected readonly mensajeDeError = computed(() => {
    const error = this.tipo.error() ?? this.plantilla.error() ?? this.unidades.error();

    return error ? traducirError(error) : '';
  });

  /**
   * Los grupos de los parámetros. Una función y no un `computed`: los controles de un `FormArray` no son una
   * señal, y un `computed` sobre ellos no se recalcularía nunca. Lee `escrito()` para que la vista se
   * repinte al añadir o quitar uno.
   */
  protected parametros(): GrupoDeParametro[] {
    this.escrito();

    return this.formulario.controls.parametros.controls;
  }

  /** Cuántos parámetros hay: lo que lee el tope. Depende de lo escrito para recalcularse al añadir. */
  protected readonly cuantos = computed(() => this.escrito().parametros.length);

  /**
   * Cuántas cosas faltan, dicho para quien lee con voz. Es lo único que se anuncia: la lista cambia en
   * cada tecla y leerla entera cada vez sería ruido; este texto solo cambia cuando cambia la cuenta.
   */
  protected readonly avisoDeFaltas = computed(() => {
    const faltan = this.problemas().length;

    return faltan
      ? `Para guardar falta${faltan === 1 ? '' : 'n'} ${faltan} ${faltan === 1 ? 'cosa' : 'cosas'}.`
      : 'Todo listo para guardar.';
  });

  protected readonly puedeGuardar = computed(
    () =>
      this.listo() && !this.guardado.isPending() && !this.problemas().length && !this.cargando(),
  );

  /** Las unidades por magnitud, para el desplegable: «°C · Temperatura». */
  protected readonly unidadesOfrecidas = computed(() => this.unidades.data() ?? []);

  /** Los patrones admitidos de cada parámetro guardado, por su identificador. */
  protected readonly admitidosPorParametro = computed(
    () =>
      new Map(
        (this.patronesAdmitidos.data() ?? []).map(
          (a) => [a.idParametro!, a.patrones ?? []] as const,
        ),
      ),
  );

  protected admitidosDe(parametro: GrupoDeParametro): readonly string[] {
    const id = parametro.controls.id.value;

    return (id && this.admitidosPorParametro().get(id)) || [];
  }

  /** La unidad que el servidor tiene guardada para un parámetro, o nulo si es nuevo. */
  private unidadGuardada(parametro: GrupoDeParametro): string | null {
    const id = parametro.controls.id.value;

    return this.vigente()?.parametros?.find((guardado) => guardado.id === id)?.idUnidad ?? null;
  }

  protected unidadCambiada(parametro: GrupoDeParametro): boolean {
    const guardada = this.unidadGuardada(parametro);

    return !!guardada && guardada !== parametro.controls.idUnidad.value;
  }

  protected simboloDe(idUnidad: string): string {
    return this.unidadesOfrecidas().find((u) => u.id === idUnidad)?.simbolo ?? '';
  }

  protected etiquetaDeUnidad(unidad: { simbolo?: string; magnitud: string }): string {
    return `${unidad.simbolo} · ${unidad.magnitud}`;
  }

  /** Si lo escrito para este punto pide un número y no lo es, el campo se marca. */
  protected marcado(texto: string, conSigno = false): boolean {
    return escritoPeroInvalido(texto, conSigno);
  }

  /** Qué lleva cada prueba, para un parámetro plegado. Lee lo escrito: se recalcula al teclear. */
  protected resumenDe(indice: number): string[] {
    const parametro = this.escrito().parametros[indice];

    if (!parametro) {
      return [];
    }
    const simbolo = this.simboloDe(parametro.idUnidad);

    return parametro.pruebas.map((prueba) => resumenDePrueba(prueba, simbolo));
  }

  /**
   * Con qué patrones se calibra un parámetro plegado, y qué incertidumbre declara cada uno en su unidad.
   * Nulo si no se sabe todavía —el parámetro no está guardado o los listados no llegaron—: no se dice
   * «ninguno» de lo que no se pudo consultar.
   */
  protected resumenDePatrones(parametro: GrupoDeParametro): string[] | null {
    if (!parametro.controls.id.value || !this.patronesListos()) {
      return null;
    }
    const porId = new Map((this.patrones.data() ?? []).map((p) => [p.id, p]));
    const idUnidad = parametro.controls.idUnidad.value;
    const simbolo = this.simboloDe(idUnidad);

    return this.admitidosDe(parametro)
      .map((id) => porId.get(id))
      .filter((p): p is Patron => !!p)
      .map(
        (p) =>
          `${p.nombre}${p.estadoActivo ? '' : ' (retirado)'} · ${incertidumbreEn(p, idUnidad, simbolo) ?? `sin incertidumbre en ${simbolo}`}`,
      );
  }

  // --- Desplegar -----------------------------------------------------------------------------

  protected abierto(parametro: GrupoDeParametro): boolean {
    return this.desplegados().has(parametro);
  }

  protected alternarParametro(parametro: GrupoDeParametro): void {
    this.desplegados.update((actual) => {
      const nuevo = new Set(actual);

      if (!nuevo.delete(parametro)) {
        nuevo.add(parametro);
      }

      return nuevo;
    });
  }

  // --- Parámetros ----------------------------------------------------------------------------

  protected anadirParametro(): void {
    const unidad = this.unidadesOfrecidas().find((u) => u.id === this.unidadNueva());

    if (!unidad || this.parametros().length >= MAXIMO_DE_PARAMETROS) {
      return;
    }

    const nuevo = grupoDeParametro(this.fb, {
      nombre: unidad.magnitud.slice(0, LARGO_DEL_NOMBRE),
      idUnidad: unidad.id!,
    });

    this.formulario.controls.parametros.push(nuevo);
    this.desplegados.update((actual) => new Set(actual).add(nuevo));
    this.unidadNueva.set('');
  }

  protected quitarParametro(indice: number): void {
    this.formulario.controls.parametros.removeAt(indice);
  }

  // --- Pruebas -------------------------------------------------------------------------------

  protected formasQueFaltan(parametro: GrupoDeParametro): Forma[] {
    const tiene = new Set(parametro.controls.pruebas.controls.map((p) => p.controls.forma.value));

    return FORMAS.filter((forma) => !tiene.has(forma));
  }

  protected anadirPrueba(parametro: GrupoDeParametro, forma: Forma): void {
    const prueba =
      forma === 'POSICIONES'
        ? grupoDePrueba(this.fb, forma, { puntos: [{}, {}] })
        : grupoDePrueba(this.fb, forma);
    const pruebas = parametro.controls.pruebas;
    // En el orden en que se imprimen, sea cual sea el orden en que se añadieron.
    const despues = pruebas.controls.filter(
      (otra) => FORMAS.indexOf(otra.controls.forma.value) < FORMAS.indexOf(forma),
    ).length;

    pruebas.insert(despues, prueba);
  }

  protected quitarPrueba(parametro: GrupoDeParametro, indice: number): void {
    parametro.controls.pruebas.removeAt(indice);
  }

  // --- Puntos --------------------------------------------------------------------------------

  protected anadirPunto(prueba: GrupoDePrueba): void {
    if (prueba.controls.puntos.length >= MAXIMO_DE_PUNTOS) {
      return;
    }
    prueba.controls.puntos.push(grupoDePunto(this.fb));
  }

  protected quitarPunto(prueba: GrupoDePrueba, indice: number): void {
    prueba.controls.puntos.removeAt(indice);
  }

  /** «X1», «R1»: como el informe nombra los puntos de cada prueba. */
  protected nombreDelPunto(forma: Forma, indice: number): string {
    return `${forma === 'REPETIBILIDAD' ? 'R' : 'X'}${indice + 1}`;
  }

  // --- Guardar -------------------------------------------------------------------------------

  protected async guardar(): Promise<void> {
    if (!this.puedeGuardar()) {
      return;
    }

    this.fallo.set('');
    this.detalles.set([]);
    this.confirmacion.set('');
    try {
      const respuesta = await this.guardado.mutateAsync({
        id: this.id(),
        plantilla: aPeticion(this.formulario.getRawValue() as PlantillaEnEdicion),
      });

      this.aplicarRespuesta(respuesta);
      this.confirmacion.set('Plantilla guardada.');
      this.yaGuardo.set(true);
    } catch (error) {
      this.fallo.set(traducirError(error));
      this.detalles.set(detallesDe(error));
    }
  }

  protected cancelar(): void {
    void this.router.navigate(['/catalogo']);
  }

  /**
   * Lo que el servidor devolvió al guardar, sin rehacer el formulario: quien escribe sigue donde estaba, con
   * sus paneles abiertos y su foco. Solo cambia lo que el servidor decide —el identificador de cada
   * parámetro, que es lo que abre la elección de sus patrones— y lo vigente contra lo que se compara la
   * unidad. Si la respuesta no es la misma lista de parámetros, por nombre y en orden, el formulario se rehace.
   */
  private aplicarRespuesta(respuesta: PlantillaDeCalibracion): void {
    const grupos = this.formulario.controls.parametros.controls;
    const guardados = respuesta.parametros ?? [];
    const coincide =
      guardados.length > 0 &&
      guardados.length === grupos.length &&
      guardados.every(
        (guardado, i) => (guardado.nombre ?? '') === grupos[i].controls.nombre.value.trim(),
      );

    if (!coincide) {
      this.rellenar(respuesta);

      return;
    }
    guardados.forEach((guardado, i) => grupos[i].controls.id.setValue(guardado.id ?? null));
    this.vigente.set(respuesta);
  }

  /** El formulario desde lo guardado; el primer parámetro desplegado, los demás plegados. */
  private rellenar(guardada: PlantillaDeCalibracion | undefined): void {
    this.vigente.set(guardada);
    llenar(this.fb, this.formulario, guardada);
    const primero = this.formulario.controls.parametros.controls[0];

    this.desplegados.set(new Set(primero ? [primero] : []));
  }
}

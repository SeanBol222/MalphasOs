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
import { TextFieldModule } from '@angular/cdk/text-field';
import { Router, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { PlantillaDeCalibracionApi } from '../plantilla-de-calibracion-api';
import { CatalogoApi } from '../catalogo-api';
import { detallesDe, traducirError } from '../../../core/errores/traducir';
import { FamiliaDeCalibracion, Patron, PlantillaDeCalibracion } from '../../../core/api/tipos';
import { PatronesDelParametro } from './patrones-del-parametro';
import { TiposDeLaCalibracion } from './tipos-de-la-calibracion';
import { VentanaDuplicarCalibracion } from './ventana-duplicar-calibracion';
import {
  aPeticion,
  DESCRIPCION_DE_FORMA,
  escritoPeroInvalido,
  estructuraInicial,
  familia,
  FAMILIAS,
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
  LARGO_DEL_NOMBRE_DE_LA_CALIBRACION,
  leerDecimal,
  limitesDeRepetibilidad,
  llenar,
  MAXIMO_DE_PARAMETROS,
  NOMBRE_DE_FORMA,
  parametroDeTermometria,
  PlantillaEnEdicion,
  plantillaEnEdicion,
  problemasDe,
  reglaDelAlcance,
  ReglaDelAlcance,
  repeticionesValidas,
  resumenDePrueba,
  textoDecimal,
  topeDePuntos,
  unidadesDe,
} from './plantilla-de-calibracion';

/**
 * Las posiciones del plato que se dibujan, en el orden en que se numeran, en las coordenadas del dibujo
 * (`viewBox` 260 × 292, maqueta «Cal-A-Editor»): el centro, adelante a la izquierda, atrás a la izquierda,
 * atrás a la derecha y adelante a la derecha. Una sexta posición está en la lista y no en el dibujo.
 */
const POSICIONES_DEL_PLATO: readonly { x: number; y: number }[] = [
  { x: 130, y: 130 },
  { x: 52, y: 208 },
  { x: 52, y: 52 },
  { x: 208, y: 52 },
  { x: 208, y: 208 },
];

/** El ancho útil de la regla del alcance, en las coordenadas de su dibujo (560 × 110). */
const REGLA_DESDE = 16;
const REGLA_HASTA = 544;

/** La calibración nueva, sin guardar: su ruta es la de una guardada con esta palabra en vez del id. */
export const NUEVA = 'nueva';

/**
 * El editor de una calibración (V70, compartida desde V75, maqueta «Cal-A-Editor» del 2026-12-14): su
 * nombre, su familia —fija—, el método, y qué parámetros mide, qué pruebas lleva cada uno, en qué puntos,
 * con qué error máximo permitido y con qué patrones.
 *
 * <p><b>Una ruta para la nueva y la guardada</b>, `/catalogo/calibraciones/:id`, con `nueva` en lugar del
 * identificador para la que todavía no existe —con `?familia=` y `?nombre=` de la ventana «Nueva
 * calibración»—. Al crearla se cambia la dirección por la suya y el router conserva este componente: quien
 * escribe sigue donde estaba, y los patrones de cada parámetro se pueden elegir desde ese momento.
 *
 * <p><b>La familia manda</b> (E4, E4b): en balanzas el parámetro es siempre «Masa», con candado, y no se
 * añaden otros; en termometría el nombre es libre, caben varios y no hay prueba de posiciones; cada familia
 * ofrece solo las unidades de sus magnitudes. La estructura con la que nace cada una la arma
 * {@link estructuraInicial}: es un formulario sin guardar, y el servidor solo valida.
 *
 * <p><b>Un EMP por parámetro</b> (decidido por el usuario el 2026-12-14): al guardar se escribe en cada
 * punto y posición, salvo en las pruebas con «EMP distinto por punto», que abren su columna.
 *
 * <p>El servidor es la autoridad y la pantalla refleja sus reglas para que lo inválido no se pueda ni
 * escribir, y dice qué falta antes de guardar. Cambiar la unidad de un parámetro guardado se avisa, porque
 * el servidor rehace sus pruebas y quita sus patrones en silencio.
 */
@Component({
  selector: 'app-calibracion',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    TextFieldModule,
    PatronesDelParametro,
    TiposDeLaCalibracion,
    VentanaDuplicarCalibracion,
  ],
  templateUrl: './calibracion.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EditorDeCalibracion {
  /** El de la calibración, o {@link NUEVA}. */
  readonly id = input.required<string>();
  /** Al crear, la familia elegida en la ventana: viene en la dirección. */
  readonly familia = input<string | undefined>(undefined);
  /** Al crear, el nombre escrito en la ventana. */
  readonly nombre = input<string | undefined>(undefined);

  private readonly fb = inject(NonNullableFormBuilder);
  private readonly router = inject(Router);
  private readonly api = inject(PlantillaDeCalibracionApi);
  private readonly catalogo = inject(CatalogoApi);

  protected readonly esNueva = computed(() => this.id() === NUEVA);

  /** El identificador con el que se pide al servidor; nulo mientras la calibración no existe. */
  protected readonly idGuardada = computed(() => (this.esNueva() ? null : this.id() || null));

  protected readonly calibracion = this.api.calibracion(this.idGuardada);
  protected readonly patronesAdmitidos = this.api.patronesDeLaCalibracion(this.idGuardada);
  /** Los tipos vigentes con sus borradores abiertos: de aquí sale la línea de lo que cambia al guardar. */
  private readonly paraCalibrar = this.api.tiposParaCalibrar(() => !!this.idGuardada());
  protected readonly patrones = this.catalogo.listarPatrones();
  protected readonly unidades = this.catalogo.unidadesConMagnitud();
  protected readonly creacion = this.api.crear();
  protected readonly guardado = this.api.declarar();
  protected readonly retiro = this.api.retirar();

  /** Se pulsó «Retirar calibración» y se espera el «Sí». */
  protected readonly confirmandoRetiro = signal(false);

  /** La ventana «Duplicar», y lo que tenía el foco al abrirla para devolvérselo. */
  protected readonly duplicando = signal(false);
  private devolverFocoA: HTMLElement | null = null;

  protected readonly formulario: GrupoDePlantilla = this.fb.group({
    nombre: this.fb.control(''),
    metodo: this.fb.control(''),
    parametros: this.fb.array<GrupoDeParametro>([]),
  });

  /** Lo escrito, como datos: de aquí salen lo que falta, los resúmenes, la regla y lo que se envía. */
  protected readonly escrito = toSignal(
    this.formulario.valueChanges.pipe(
      map(() => this.formulario.getRawValue() as PlantillaEnEdicion),
    ),
    { initialValue: this.formulario.getRawValue() as PlantillaEnEdicion },
  );

  /**
   * La familia: la de la dirección al crear, la guardada después. Nula si la dirección trae una que no
   * existe —se llegó escribiéndola a mano— o mientras no ha llegado la calibración.
   */
  protected readonly codigoFamilia = computed<FamiliaDeCalibracion | null>(() => {
    if (this.esNueva()) {
      const pedida = this.familia();

      return FAMILIAS.some((f) => f.codigo === pedida) ? (pedida as FamiliaDeCalibracion) : null;
    }

    return this.calibracion.data()?.familia ?? this.familiaCreada();
  });

  protected readonly deLaFamilia = computed(() => familia(this.codigoFamilia()));

  /**
   * Cuántas lecturas y cuántos puntos admite la repetibilidad (2026-12-15): en balanzas de 5 a 10 lecturas y
   * hasta 3 puntos; en termometría, los topes generales. Se recalcula al pasar de una calibración a otra.
   */
  protected readonly limites = computed(() => limitesDeRepetibilidad(this.codigoFamilia()));

  /** La familia con la que se creó en esta visita: la dirección ya no la dice. */
  private readonly familiaCreada = signal<FamiliaDeCalibracion | null>(null);

  protected readonly problemas = computed(() => problemasDe(this.escrito(), this.codigoFamilia()));

  /** El mensaje del servidor, con su causa cuando la trae, o la confirmación de que se guardó. */
  protected readonly fallo = signal('');
  protected readonly detalles = signal<readonly string[]>([]);
  protected readonly confirmacion = signal('');

  /** Ya se guardó en esta visita: lo escrito está a salvo, y salir deja de ser «cancelar». */
  protected readonly yaGuardo = signal(false);

  /** Los parámetros desplegados, cuando hay más de uno. Al llegar, solo el primero. */
  protected readonly desplegados = signal<ReadonlySet<GrupoDeParametro>>(new Set());

  /** Lo último que el servidor dijo: contra esto se compara la unidad de cada parámetro. */
  private readonly vigente = signal<PlantillaDeCalibracion | undefined>(undefined);

  /** La unidad elegida en «Añadir parámetro». */
  protected readonly unidadNueva = signal('');

  /**
   * Las direcciones cuyo contenido ya está en el formulario. Se llena una vez por calibración; guardar no
   * lo rehace, solo le pone los identificadores que el servidor dio. Al crear, la nueva y la creada son la
   * misma: la dirección cambia y lo escrito se queda. Abrir otra —la copia que «Duplicar» acaba de crear,
   * con el router reutilizando este componente— la llena de nuevo.
   */
  private readonly llenadoPara = signal<ReadonlySet<string>>(new Set());

  protected readonly llenado = computed(() => this.llenadoPara().has(this.id()));

  protected readonly FORMAS = FORMAS;
  protected readonly NOMBRE_DE_FORMA = NOMBRE_DE_FORMA;
  protected readonly DESCRIPCION_DE_FORMA = DESCRIPCION_DE_FORMA;
  protected readonly MAXIMO_DE_PARAMETROS = MAXIMO_DE_PARAMETROS;
  protected readonly LARGO_DEL_METODO = LARGO_DEL_METODO;
  protected readonly LARGO_DEL_NOMBRE = LARGO_DEL_NOMBRE;
  protected readonly LARGO_DEL_NOMBRE_DE_LA_CALIBRACION = LARGO_DEL_NOMBRE_DE_LA_CALIBRACION;
  protected readonly LARGO_DE_LA_POSICION = LARGO_DE_LA_POSICION;
  protected readonly POSICIONES_DEL_PLATO = POSICIONES_DEL_PLATO;
  protected readonly REGLA_DESDE = REGLA_DESDE;
  protected readonly REGLA_HASTA = REGLA_HASTA;

  /** Las lecturas escritas están dentro de los límites de la familia. */
  protected lecturasValidas(prueba: GrupoDePrueba): boolean {
    return repeticionesValidas(prueba.controls.repeticiones.value, this.limites());
  }

  /** Cuántos puntos admite esta prueba: los de la familia en la repetibilidad, 200 en las demás. */
  protected topeDe(prueba: GrupoDePrueba): number {
    return topeDePuntos(prueba.controls.forma.value, this.limites());
  }

  /** La prueba llegó a su tope de puntos: «Añadir punto» se apaga. */
  protected llena(prueba: GrupoDePrueba): boolean {
    return prueba.controls.puntos.length >= this.topeDe(prueba);
  }

  constructor() {
    effect(() => {
      if (this.llenado()) {
        return;
      }
      if (this.esNueva()) {
        const codigo = this.codigoFamilia();
        const unidades = this.unidades.data();

        if (codigo && unidades) {
          this.empezarDeNuevo();
          this.rellenar(
            estructuraInicial(codigo, (this.nombre() ?? '').trim(), unidadesDe(codigo, unidades)),
            undefined,
          );
        }

        return;
      }
      const guardada = this.calibracion.data();

      // La de esta dirección y no la que la consulta tenía de la anterior.
      if (guardada && guardada.id === this.id()) {
        this.empezarDeNuevo();
        this.rellenar(plantillaEnEdicion(guardada), guardada);
      }
    });
  }

  /** Lo que valía para la calibración de antes —sus avisos y su «ya guardó»— no vale para esta. */
  private empezarDeNuevo(): void {
    this.llenadoPara.set(new Set([this.id()]));
    this.fallo.set('');
    this.detalles.set([]);
    this.confirmacion.set('');
    this.yaGuardo.set(false);
    this.confirmandoRetiro.set(false);
    this.duplicando.set(false);
  }

  protected readonly cargando = computed(
    () =>
      (!this.esNueva() && this.calibracion.isPending()) ||
      (this.esNueva() && !!this.codigoFamilia() && this.unidades.isPending()),
  );

  /** Una calibración retirada se puede mirar, no cambiar: el servidor rechaza el cambio (400). */
  protected readonly retirada = computed(
    () => !this.esNueva() && this.calibracion.data()?.activa === false,
  );

  /** Lo de la calibración llegó y está en el formulario. Guardar exige esto. */
  protected readonly listo = computed(
    () => this.llenado() && (this.esNueva() || this.calibracion.isSuccess()),
  );

  /** No se pudo traer y nunca llegó al formulario: se dice, y no se enseña uno vacío. */
  protected readonly fallaLaCarga = computed(
    () => !this.llenado() && !this.esNueva() && this.calibracion.isError(),
  );

  /** La dirección de una nueva trae una familia que no existe: no hay con qué empezar. */
  protected readonly sinFamilia = computed(() => this.esNueva() && !this.codigoFamilia());

  /** Los patrones del catálogo y los admitidos de cada parámetro llegaron: sin ellos no se eligen patrones. */
  protected readonly patronesListos = computed(
    () => this.patronesAdmitidos.isSuccess() && this.patrones.isSuccess(),
  );

  protected readonly errorDePatrones = computed(() => {
    const error = this.patronesAdmitidos.error() ?? this.patrones.error();

    return error ? traducirError(error) : '';
  });

  protected readonly mensajeDeError = computed(() => {
    const error = this.calibracion.error() ?? this.unidades.error();

    return error ? traducirError(error) : '';
  });

  /** El nombre en el título y en la ruta: el escrito, o el guardado mientras no se ha escrito nada. */
  protected readonly titulo = computed(
    () =>
      this.escrito().nombre.trim() ||
      this.calibracion.data()?.nombre ||
      (this.esNueva() ? 'Nueva calibración' : 'Calibración'),
  );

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

  /** Cuántos caracteres lleva el método, para su contador. */
  protected readonly largoDelMetodo = computed(() => this.escrito().metodo.length);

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

  protected readonly enviando = computed(
    () => this.guardado.isPending() || this.creacion.isPending(),
  );

  // Sin las unidades no se guarda: un selector al que le falta la unidad del parámetro la escondería.
  protected readonly puedeGuardar = computed(
    () =>
      this.listo() &&
      this.unidades.isSuccess() &&
      !this.retirada() &&
      !this.enviando() &&
      !this.problemas().length &&
      !this.cargando(),
  );

  /**
   * Lo que cambia al guardar (maqueta «Cal-A-Editor»): los tipos guardados y sus borradores abiertos, que
   * se pintan con la calibración nueva. Los cerrados no cambian: cada informe guarda la suya. Nulo en una
   * nueva, que todavía no tiene tipos, y mientras no se sabe.
   */
  protected readonly impacto = computed(() => {
    const tipos = this.calibracion.data()?.tipos;
    const vigentes = this.paraCalibrar.data();

    if (!this.idGuardada() || !tipos || !vigentes) {
      return null;
    }
    const abiertos = new Map(vigentes.map((t) => [t.id, t.borradoresAbiertos ?? 0]));
    const reportes = tipos.reduce((suma, t) => suma + (abiertos.get(t.id) ?? 0), 0);

    return {
      tipos:
        tipos.length === 1
          ? '1 tipo de equipo'
          : `${tipos.length ? tipos.length : 'ningún'} ${tipos.length ? 'tipos' : 'tipo'} de equipo`,
      reportes:
        reportes === 0
          ? 'ningún reporte abierto'
          : `${reportes} ${reportes === 1 ? 'reporte abierto' : 'reportes abiertos'}`,
    };
  });

  /** Solo las unidades de la familia. */
  protected readonly unidadesOfrecidas = computed(() =>
    this.codigoFamilia() ? unidadesDe(this.codigoFamilia()!, this.unidades.data() ?? []) : [],
  );

  /**
   * La regla del alcance de cada prueba, por parámetro y por prueba: se recalcula con lo escrito. Nula en
   * las posiciones, y donde no hay ningún nominal que dibujar.
   */
  protected readonly reglas = computed<(ReglaDelAlcance | null)[][]>(() =>
    this.escrito().parametros.map((parametro) =>
      parametro.pruebas.map((prueba) =>
        prueba.forma === 'POSICIONES'
          ? null
          : reglaDelAlcance(prueba.puntos.map((punto) => leerDecimal(punto.valor, true))),
      ),
    ),
  );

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

  /** «kg» en balanzas, que mide una sola magnitud; «°C · Temperatura» en termometría, que mide dos. */
  protected etiquetaDeUnidad(unidad: { simbolo?: string; magnitud: string }): string {
    return this.deLaFamilia().magnitudes.length > 1
      ? `${unidad.simbolo} · ${unidad.magnitud}`
      : (unidad.simbolo ?? '');
  }

  /** Si lo escrito para este punto pide un número y no lo es, el campo se marca. */
  protected marcado(texto: string, conSigno = false): boolean {
    return escritoPeroInvalido(texto, conSigno);
  }

  /** Dónde cae un valor en la regla, en las coordenadas de su dibujo. */
  protected xDe(regla: ReglaDelAlcance, valor: number): number {
    return REGLA_DESDE + (valor / regla.tope) * (REGLA_HASTA - REGLA_DESDE);
  }

  protected texto(valor: number): string {
    return textoDecimal(valor);
  }

  /** Lo que la regla dice a quien no la ve: el tramo y los valores de los puntos. */
  protected descripcionDeLaRegla(regla: ReglaDelAlcance, simbolo: string): string {
    return `Los puntos sobre el alcance, de 0 a ${textoDecimal(regla.tope)} ${simbolo}: ${regla.puntos
      .map((p) => textoDecimal(p.valor))
      .join(', ')}`;
  }

  /** Lo que el plato dice a quien no lo ve: cuántas posiciones tiene, y si alguna no se dibuja. */
  protected descripcionDelPlato(prueba: GrupoDePrueba): string {
    const cuantas = prueba.controls.puntos.length;

    return cuantas > POSICIONES_DEL_PLATO.length
      ? `Plato visto desde arriba: se dibujan las primeras ${POSICIONES_DEL_PLATO.length} de ${cuantas} posiciones`
      : `Plato visto desde arriba con ${cuantas} posiciones`;
  }

  /** Qué lleva cada prueba, para un parámetro plegado. Lee lo escrito: se recalcula al teclear. */
  protected resumenDe(indice: number): string[] {
    const parametro = this.escrito().parametros[indice];

    if (!parametro) {
      return [];
    }
    const simbolo = this.simboloDe(parametro.idUnidad);

    return parametro.pruebas.map((prueba) => resumenDePrueba(prueba, simbolo, parametro.emp));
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

  /** Con un solo parámetro no hay nada que plegar: está siempre abierto. */
  protected abierto(parametro: GrupoDeParametro): boolean {
    return this.cuantos() <= 1 || this.desplegados().has(parametro);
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

  /** Solo en termometría: en balanzas el único parámetro es «Masa». */
  protected anadirParametro(): void {
    const unidad = this.unidadesOfrecidas().find((u) => u.id === this.unidadNueva());

    if (
      !unidad ||
      this.deLaFamilia().parametroFijo ||
      this.parametros().length >= MAXIMO_DE_PARAMETROS
    ) {
      return;
    }
    const datos = parametroDeTermometria(
      unidad,
      this.parametros().map((p) => p.controls.nombre.value),
    );

    if (!datos) {
      return;
    }
    const nuevo = grupoDeParametro(this.fb, datos);

    this.formulario.controls.parametros.push(nuevo);
    this.desplegados.update((actual) => new Set(actual).add(nuevo));
    this.unidadNueva.set('');
  }

  protected quitarParametro(indice: number): void {
    if (this.cuantos() <= 1) {
      return;
    }
    this.formulario.controls.parametros.removeAt(indice);
  }

  // --- Pruebas -------------------------------------------------------------------------------

  /** Las formas que le faltan a un parámetro, entre las que su familia admite. */
  protected formasQueFaltan(parametro: GrupoDeParametro): Forma[] {
    const tiene = new Set(parametro.controls.pruebas.controls.map((p) => p.controls.forma.value));

    return this.formasDeLaFamilia().filter((forma) => !tiene.has(forma));
  }

  /** Sin «Posiciones» en termometría: no hay plato. */
  protected formasDeLaFamilia(): Forma[] {
    return FORMAS.filter((forma) => forma !== 'POSICIONES' || this.deLaFamilia().admitePosiciones);
  }

  protected anadirPrueba(parametro: GrupoDeParametro, forma: Forma): void {
    if (!this.formasQueFaltan(parametro).includes(forma)) {
      return;
    }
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

  /**
   * «EMP distinto por punto»: abre la columna del EMP de esta prueba, con el del parámetro puesto en los
   * puntos que no tienen ninguno, o la cierra y la prueba vuelve a usar el del parámetro.
   */
  protected alternarEmpPorPunto(parametro: GrupoDeParametro, prueba: GrupoDePrueba): void {
    const abrir = !prueba.controls.empPorPunto.value;

    // Al abrir, cada punto parte del EMP que el parámetro tiene ahora, no del que se guardó: mientras la
    // prueba no lo cambiaba, el de sus puntos era el del parámetro, también el que se acaba de escribir.
    if (abrir) {
      const delParametro = parametro.controls.emp.value;

      for (const punto of prueba.controls.puntos.controls) {
        punto.controls.emp.setValue(delParametro);
      }
    }
    prueba.controls.empPorPunto.setValue(abrir);
  }

  // --- Puntos --------------------------------------------------------------------------------

  protected anadirPunto(parametro: GrupoDeParametro, prueba: GrupoDePrueba): void {
    if (this.llena(prueba)) {
      return;
    }
    prueba.controls.puntos.push(
      grupoDePunto(this.fb, {
        emp: prueba.controls.empPorPunto.value ? parametro.controls.emp.value : '',
      }),
    );
  }

  protected quitarPunto(prueba: GrupoDePrueba, indice: number): void {
    prueba.controls.puntos.removeAt(indice);
  }

  /** El nombre que el informe le da a un punto: X1 en exactitud, R1 en repetibilidad. */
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
    const peticion = aPeticion(this.formulario.getRawValue() as PlantillaEnEdicion);

    try {
      if (this.esNueva()) {
        const codigo = this.codigoFamilia()!;
        const creada = await this.creacion.mutateAsync({ ...peticion, familia: codigo });

        this.aplicarRespuesta(creada);
        this.familiaCreada.set(codigo);
        // La creada es la misma que se está escribiendo: la dirección nueva no rehace el formulario.
        this.llenadoPara.update((ids) => new Set([...ids, creada.id!]));
        this.confirmacion.set('Calibración creada.');
        this.yaGuardo.set(true);
        // La dirección pasa a ser la suya: recargar o volver atrás abre esta y no otra nueva.
        await this.router.navigate(['/catalogo/calibraciones', creada.id], { replaceUrl: true });

        return;
      }
      const respuesta = await this.guardado.mutateAsync({ id: this.id(), plantilla: peticion });

      this.aplicarRespuesta(respuesta);
      this.confirmacion.set('Calibración guardada.');
      this.yaGuardo.set(true);
    } catch (error) {
      this.fallo.set(traducirError(error));
      this.detalles.set(detallesDe(error));
    }
  }

  /** Retira la calibración (DELETE) y vuelve a la lista: sus tipos dejan de calibrarse con ella. */
  protected async retirar(): Promise<void> {
    const id = this.idGuardada();

    if (!id) {
      return;
    }
    this.fallo.set('');
    this.detalles.set([]);
    try {
      await this.retiro.mutateAsync(id);
      await this.router.navigate(['/catalogo/calibraciones']);
    } catch (error) {
      this.confirmandoRetiro.set(false);
      this.fallo.set(traducirError(error));
      this.detalles.set(detallesDe(error));
    }
  }

  protected abrirDuplicar(): void {
    const activo = document.activeElement;

    this.devolverFocoA = activo instanceof HTMLElement && activo !== document.body ? activo : null;
    this.duplicando.set(true);
  }

  /** Cierra «Duplicar» y devuelve el foco a quien la abrió, si sigue en la página. */
  protected cerrarDuplicar(): void {
    this.duplicando.set(false);
    const destino = this.devolverFocoA?.isConnected ? this.devolverFocoA : null;

    this.devolverFocoA = null;
    destino?.focus();
  }

  protected cancelar(): void {
    void this.router.navigate(['/catalogo/calibraciones']);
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
      this.rellenar(plantillaEnEdicion(respuesta), respuesta);

      return;
    }
    guardados.forEach((guardado, i) => grupos[i].controls.id.setValue(guardado.id ?? null));
    this.vigente.set(respuesta);
  }

  /** El formulario desde lo guardado; el primer parámetro desplegado, los demás plegados. */
  private rellenar(
    enForma: PlantillaEnEdicion,
    guardada: PlantillaDeCalibracion | undefined,
  ): void {
    this.vigente.set(guardada);
    llenar(this.fb, this.formulario, enForma);
    const primero = this.formulario.controls.parametros.controls[0];

    this.desplegados.set(new Set(primero ? [primero] : []));
    // El router reutiliza el editor al pasar de una retirada a una vigente: lo apagado se vuelve a encender.
    if (this.retirada()) {
      this.formulario.disable();
    } else {
      this.formulario.enable();
    }
  }
}

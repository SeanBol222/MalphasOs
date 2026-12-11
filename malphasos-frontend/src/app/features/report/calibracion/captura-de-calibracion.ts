import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
  signal,
  untracked,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, FormControl, ReactiveFormsModule } from '@angular/forms';
import {
  Calibracion,
  CondicionesAmbientales,
  ParametroDeCalibracion,
} from '../../../core/api/tipos';
import { detallesDe, traducirError } from '../../../core/errores/traducir';
import { CatalogoApi } from '../../equipment/catalogo-api';
import { BloqueDeParametro } from './bloque-de-parametro';
import { CalibracionApi, rechazadoPorElServidor } from './calibracion-api';
import { enCasilla, leerNumero } from './numeros';
import { VentanaDePatrones } from './ventana-de-patrones';

type Condicion = keyof CondicionesAmbientales;

/** Las cinco condiciones, en el orden de la maqueta, con su etiqueta y su unidad. */
export const CONDICIONES: readonly { clave: Condicion; etiqueta: string; humedad?: boolean }[] = [
  { clave: 'temperaturaInicial', etiqueta: 'Temperatura inicial (°C)' },
  { clave: 'temperaturaFinal', etiqueta: 'Temperatura final (°C)' },
  { clave: 'humedadInicial', etiqueta: 'Humedad inicial (%HR)', humedad: true },
  { clave: 'humedadFinal', etiqueta: 'Humedad final (%HR)', humedad: true },
  { clave: 'presion', etiqueta: 'Presión (hPa)' },
];

/**
 * Lo que un reporte de calibración pide entre lo que se encontró y cómo queda el equipo: las condiciones
 * ambientales y un bloque por parámetro de la plantilla (lote 3, 2026-12-11, maqueta «Captura» aprobada por
 * el usuario). Ocupa el sitio de la tabla de verificación, que un reporte de calibración no tiene: desde que
 * nace, el servidor le rechaza las lecturas de verificación (ERR_SERVICE_REPORT_012).
 *
 * <p>Recibe la calibración de la ficha, que la consulta para su panel de cierre: una sola consulta para las
 * dos, porque las dos cuelgan de la misma clave.
 *
 * <p><b>Las condiciones se guardan solas</b>, como el resto de la captura, al salir de cada casilla, y van
 * todas juntas: la que no se manda es la que no se ha tomado. Ninguna es obligatoria para guardar; las cuatro
 * primeras lo son para cerrar, también fuera de servicio, y lo dice el panel.
 */
@Component({
  selector: 'app-captura-de-calibracion',
  imports: [BloqueDeParametro, ReactiveFormsModule, VentanaDePatrones],
  templateUrl: './captura-de-calibracion.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CapturaDeCalibracion {
  readonly idReporte = input.required<string>();
  readonly calibracion = input.required<Calibracion>();
  /** El tipo del equipo: de él dice el catálogo qué patrones admite cada parámetro. */
  readonly idTipo = input<string>('');
  readonly editable = input(false);
  /** El número del bloque de las condiciones; los parámetros siguen. */
  readonly primerNumero = input(2);

  private readonly fb = inject(FormBuilder);
  private readonly catalogo = inject(CatalogoApi);
  protected readonly registro = inject(CalibracionApi).registrarCondiciones();

  protected readonly CONDICIONES = CONDICIONES;

  protected readonly parametros = computed(() => this.calibracion().parametros ?? []);

  /**
   * Si un parámetro empieza desplegado: el primero, y los que ya tienen algo escrito. Los demás se pliegan,
   * como la humedad de la maqueta, y se abren con «Abrir».
   */
  protected desplegadoAlEmpezar(parametro: ParametroDeCalibracion, indice: number): boolean {
    return (
      indice === 0 ||
      (parametro.resolucion !== null && parametro.resolucion !== undefined) ||
      (parametro.pruebas ?? []).some((prueba) =>
        (prueba.puntos ?? []).some(
          (punto) =>
            !!punto.lecturas?.length ||
            (punto.lecturaPatron !== null && punto.lecturaPatron !== undefined),
        ),
      )
    );
  }

  // --- Los patrones de cada parámetro --------------------------------------------

  /** Solo en un borrador: en uno cerrado no se elige nada y no hace falta preguntar. */
  private readonly admitidosPorParametro = this.catalogo.patronesDeCalibracion(
    computed(() => (this.editable() ? this.idTipo() : '')),
  );
  private readonly catalogoDePatrones = this.catalogo.listarPatrones(
    computed(() => this.editable()),
  );

  protected readonly patrones = computed(() => this.catalogoDePatrones.data() ?? []);

  protected admitidosEn(idParametro: string): readonly string[] {
    return (
      (this.admitidosPorParametro.data() ?? []).find((p) => p.idParametro === idParametro)
        ?.patrones ?? []
    );
  }

  /** El parámetro cuya ventana de patrones está abierta, y el botón al que vuelve el foco. */
  protected readonly eligiendoPara = signal<ParametroDeCalibracion | null>(null);
  private devolverFocoA: HTMLElement | null = null;

  protected abrirPatrones(parametro: ParametroDeCalibracion): void {
    this.devolverFocoA = document.activeElement as HTMLElement | null;
    this.eligiendoPara.set(parametro);
  }

  protected cerrarPatrones(): void {
    this.eligiendoPara.set(null);
    this.devolverFocoA?.focus();
  }

  /** El parámetro de la ventana, al día: tras elegir, la calibración llega con sus patrones nuevos. */
  protected readonly parametroEnLaVentana = computed(() => {
    const abierto = this.eligiendoPara();

    return abierto ? (this.parametros().find((p) => p.id === abierto.id) ?? abierto) : null;
  });

  // --- Las condiciones ambientales -----------------------------------------------

  protected readonly condiciones = this.fb.nonNullable.group({
    temperaturaInicial: '',
    temperaturaFinal: '',
    humedadInicial: '',
    humedadFinal: '',
    presion: '',
  });

  /** Una vuelta más al salir de una casilla cambiada, que es cuando se revisa, y otra al rehacerse. */
  private readonly revisadas = signal(0);
  private readonly rehecho = signal(0);

  protected control(clave: Condicion): FormControl<string> {
    return this.condiciones.controls[clave];
  }

  /**
   * Lo que está mal escrito en cada condición, en palabras: al salir de la casilla, no a cada tecla, que el
   * lector de pantalla no diga «no es un número» a mitad de escribirlo.
   */
  protected readonly errores = computed(() => {
    this.revisadas();
    this.rehecho();
    const errores: Partial<Record<Condicion, string>> = {};

    for (const { clave, humedad } of CONDICIONES) {
      const leido = leerNumero(this.condiciones.controls[clave].value);
      if (leido.error) {
        errores[clave] = leido.error;
      } else if (humedad && leido.valor !== null && (leido.valor < 0 || leido.valor > 100)) {
        errores[clave] = 'La humedad relativa va de 0 a 100';
      }
    }

    return errores;
  });

  protected readonly guardadas = signal(false);

  /**
   * Si hay alguna condición escrita que el servidor todavía no tiene. Una señal, y no
   * {@code condiciones.dirty}, que no lo es: como en el bloque de un parámetro, tras un rechazo —un 400, 404,
   * 409 o 422— sin nada escrito mientras tanto las condiciones vuelven a rehacerse con lo que llega del
   * servidor; sin red, con un 5xx o con un 401 o un 429, no.
   */
  private readonly pendientes = signal(false);

  /**
   * Las condiciones que el servidor tiene: las de la ficha y, antes, las de la respuesta de cada guardado. Como
   * en el bloque de un parámetro, la consulta se entera de la respuesta un tic después de que la mutación avise,
   * y rehacerse en ese tic con las de antes vaciaba la casilla recién guardada y la volvía a escribir.
   */
  private readonly condicionesGuardadas = linkedSignal(() => this.calibracion().condiciones);
  protected readonly mensajeDeError = computed(() => traducirError(this.registro.error()));
  protected readonly detalles = computed(() => detallesDe(this.registro.error()));

  /**
   * Si el último guardado de las condiciones falló sin que el servidor decidiera nada —sin red, un 5xx, un 401,
   * un 429—, hasta que uno salga bien o el servidor lo rechace. Aparte del error de la mutación, que se vacía al mandar
   * otra vez: el aviso sigue a la vista, con su botón desactivado, mientras el reintento va.
   */
  private readonly falloSinDecidir = signal(false);

  /**
   * Si se ofrece «Volver a guardar», como en el bloque de un parámetro: salir de una casilla sin cambiarla no
   * manda nada, y en una red que se cae hace falta una forma explícita de reintentar. Solo tras un fallo que el
   * servidor no decidió y con algo todavía sin guardar.
   */
  protected readonly puedeVolverAGuardar = computed(
    () => this.editable() && this.falloSinDecidir() && this.pendientes(),
  );

  /** Las vuelve a mandar como al salir de una casilla: con la misma revisión, que no manda nada mal escrito. */
  protected volverAGuardar(): void {
    this.condiciones.markAsDirty();
    this.guardarCondiciones();
  }

  constructor() {
    effect(() => {
      const guardadas = this.condicionesGuardadas();

      if (this.pendientes()) {
        return;
      }

      untracked(() => {
        for (const { clave } of CONDICIONES) {
          const control = this.condiciones.controls[clave];
          const valor = guardadas?.[clave] ?? null;
          // El mismo número escrito de otra forma —«19,70»— se deja como se escribió.
          if (leerNumero(control.value).valor !== valor || leerNumero(control.value).error) {
            control.setValue(enCasilla(valor), { emitEvent: false });
          }
        }
        this.condiciones.markAsPristine();
        this.aplicarEstado(this.editable());
        this.rehecho.update((n) => n + 1);
      });
    });

    effect(() => this.aplicarEstado(this.editable()));

    this.condiciones.valueChanges
      .pipe(takeUntilDestroyed())
      .subscribe(() => this.pendientes.set(true));
  }

  /** Las manda todas si se tocaron y están bien escritas. */
  protected guardarCondiciones(): void {
    this.revisadas.update((n) => n + 1);
    if (!this.editable() || !this.condiciones.dirty || Object.keys(this.errores()).length) {
      return;
    }

    const condiciones: CondicionesAmbientales = {};
    for (const { clave } of CONDICIONES) {
      const valor = leerNumero(this.condiciones.controls[clave].value).valor;
      if (valor !== null) {
        condiciones[clave] = valor;
      }
    }

    const enviado = JSON.stringify(this.condiciones.getRawValue());
    const nadaMasEscrito = () => JSON.stringify(this.condiciones.getRawValue()) === enviado;
    this.guardadas.set(false);
    this.registro.mutate(
      { id: this.idReporte(), condiciones },
      {
        onSuccess: (calibracion: Calibracion) => {
          this.falloSinDecidir.set(false);
          this.condicionesGuardadas.set(calibracion.condiciones);
          if (nadaMasEscrito()) {
            this.condiciones.markAsPristine();
            this.guardadas.set(true);
            this.pendientes.set(false);
          }
        },
        // Como en el bloque de un parámetro: se rehacen con lo guardado solo tras un rechazo del servidor y sin
        // nada escrito mientras tanto. Sin red, con un 5xx o un 429 lo escrito se queda para volver a mandarlo.
        onError: (fallo) => {
          this.falloSinDecidir.set(!rechazadoPorElServidor(fallo));
          if (rechazadoPorElServidor(fallo) && nadaMasEscrito()) {
            this.pendientes.set(false);
          }
        },
      },
    );
  }

  private aplicarEstado(editable: boolean): void {
    if (editable) {
      this.condiciones.enable({ emitEvent: false });
    } else {
      this.condiciones.disable({ emitEvent: false });
    }
  }
}

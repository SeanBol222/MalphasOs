import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  input,
  linkedSignal,
  signal,
  untracked,
  viewChild,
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
import { PlantillaDeCalibracionApi } from '../../equipment/plantilla-de-calibracion-api';
import { BloqueDeParametro } from './bloque-de-parametro';
import { CalibracionApi } from './calibracion-api';
import { EstadoDeGuardado, injectEstadoDeGuardado } from './estado-de-guardado';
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
  private readonly plantilla = inject(PlantillaDeCalibracionApi);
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

  /**
   * Solo en un borrador: en uno cerrado no se elige nada y no hace falta preguntar. Es la misma consulta que
   * la plantilla del tipo en el catálogo, con su clave: lo que allí se asigna caduca lo que aquí se ofrece.
   */
  private readonly admitidosPorParametro = this.plantilla.patronesDeParametros(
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
   * Si hay alguna condición escrita sin guardar, si el último guardado no llegó y si se ofrece «Volver a
   * guardar»: las mismas reglas que en el bloque de un parámetro, en {@link EstadoDeGuardado}.
   */
  protected readonly estado = injectEstadoDeGuardado({
    editable: this.editable,
    enVuelo: this.registro.isPending,
    titulo: () => this.tituloDeCondiciones()?.nativeElement,
    boton: () => this.botonVolverAGuardar()?.nativeElement,
  });

  /** El título de las condiciones: adonde va el foco si el botón de volver a guardar desaparece. */
  private readonly tituloDeCondiciones = viewChild<ElementRef<HTMLElement>>('tituloDeCondiciones');
  /** El «Volver a guardar» del aviso de las condiciones, si está a la vista. */
  private readonly botonVolverAGuardar = viewChild<ElementRef<HTMLElement>>('botonVolverAGuardar');

  /**
   * Las condiciones que el servidor tiene: las de la ficha y, antes, las de la respuesta de cada guardado. Como
   * en el bloque de un parámetro, la consulta se entera de la respuesta un tic después de que la mutación avise,
   * y rehacerse en ese tic con las de antes vaciaba la casilla recién guardada y la volvía a escribir.
   */
  private readonly condicionesGuardadas = linkedSignal(() => this.calibracion().condiciones);
  protected readonly mensajeDeError = computed(() => traducirError(this.registro.error()));
  protected readonly detalles = computed(() => detallesDe(this.registro.error()));

  /** Las vuelve a mandar como al salir de una casilla: con la misma revisión, que no manda nada mal escrito. */
  protected volverAGuardar(): void {
    this.estado.volverAGuardar(() => {
      this.condiciones.markAsDirty();

      return this.mandarCondiciones();
    });
  }

  constructor() {
    effect(() => {
      const guardadas = this.condicionesGuardadas();

      if (this.estado.pendiente()) {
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

    this.condiciones.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => this.estado.escrito());
  }

  /** Las manda todas si se tocaron y están bien escritas. */
  protected guardarCondiciones(): void {
    this.mandarCondiciones();
  }

  /** {@link guardarCondiciones}, diciendo si mandó algo. */
  private mandarCondiciones(): boolean {
    this.revisadas.update((n) => n + 1);
    if (!this.editable() || !this.condiciones.dirty || Object.keys(this.errores()).length) {
      return false;
    }

    const condiciones: CondicionesAmbientales = {};
    for (const { clave } of CONDICIONES) {
      const valor = leerNumero(this.condiciones.controls[clave].value).valor;
      if (valor !== null) {
        condiciones[clave] = valor;
      }
    }

    this.guardadas.set(false);
    this.registro.mutate(
      { id: this.idReporte(), condiciones },
      this.estado.alMandar(
        () => JSON.stringify(this.condiciones.getRawValue()),
        (calibracion: Calibracion) => this.condicionesGuardadas.set(calibracion.condiciones),
        () => {
          this.condiciones.markAsPristine();
          this.guardadas.set(true);
        },
      ),
    );

    return true;
  }

  private aplicarEstado(editable: boolean): void {
    if (editable) {
      this.condiciones.enable({ emitEvent: false });
    } else {
      this.condiciones.disable({ emitEvent: false });
    }
  }
}

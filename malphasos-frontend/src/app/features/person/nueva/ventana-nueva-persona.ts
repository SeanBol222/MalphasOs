import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  input,
  output,
  viewChild,
} from '@angular/core';
import { ClaseDeAlta, NuevaPersona, RECETAS_DE_ALTA } from './nueva-persona';
import { Icono } from '../../../shared/icono/icono';

/**
 * Las tres altas de persona en una ventana sobre la lista (2026-12-18, cambio 4 de la revisión antes de
 * producción, maquetas «Alta-Supervisor», «Alta-Estados» y «Alta-Movil»), como «Nuevo cliente» sobre la
 * suya: el fondo oscurecido, el encabezado blanco con el filo rojo, Escape o la equis la cierran y el foco
 * vuelve a quien la abrió —eso lo hace quien la abre—. En un teléfono ocupa la pantalla.
 *
 * <p>El formulario es el de la página, {@link NuevaPersona} con {@code enVentana}. Las páginas siguen en
 * {@code /personas/nueva/*}, por si alguien las tiene guardadas.
 *
 * <p><b>Se abre también desde la ficha de un cliente</b>, para registrar a un supervisor con el cliente ya
 * puesto: basta pasarle {@code cliente}. (Lo conecta la ficha del cliente, en su propio lote.)
 *
 * <p>Cerrarla suelta la contraseña generada, si se estaba enseñando: se va con el formulario.
 */
@Component({
  selector: 'app-ventana-nueva-persona',
  imports: [NuevaPersona, Icono],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 px-2 pt-6 pb-2 text-ink md:py-4">
      <div
        class="flex max-h-full w-full max-w-[45rem] flex-col self-start border-t-4 border-accent-700 bg-white max-md:h-full"
        role="dialog"
        aria-modal="true"
        aria-labelledby="nueva-persona-titulo"
        (keydown.escape)="alEscape($event)"
        data-nueva-persona
      >
        <div
          class="flex items-start justify-between gap-2 border-b border-neutral-300 py-2 pr-1 pl-3 max-md:pl-2"
        >
          <div>
            <p class="text-xs font-bold tracking-[0.14em] text-accent-700 uppercase">Personas</p>
            <h2
              id="nueva-persona-titulo"
              class="mt-0.5 text-[1.75rem] leading-tight font-extrabold max-md:text-[1.375rem]"
            >
              {{ titulo() }}
            </h2>
          </div>
          <button
            #cerrarBoton
            class="flex h-tactil w-tactil shrink-0 items-center justify-center focus-visible:outline-2 focus-visible:outline-accent"
            type="button"
            aria-label="Cerrar"
            data-cerrar
            [attr.aria-disabled]="ocupada() || null"
            (click)="cerrarSiSePuede()"
          >
            <svg icono="x"></svg>
          </button>
        </div>

        <div class="flex min-h-0 flex-1 flex-col">
          <app-nueva-persona
            class="flex min-h-0 flex-1 flex-col"
            [clase]="clase()"
            [cliente]="cliente()"
            [enVentana]="true"
            (cancelado)="cerrar.emit()"
            (terminado)="cerrar.emit()"
          />
        </div>
      </div>
    </div>
  `,
})
export class VentanaNuevaPersona {
  /** Qué alta: ingeniero, administrador o supervisor. */
  readonly clase = input.required<ClaseDeAlta>();

  /** El cliente ya puesto, al registrar a un supervisor desde la ficha de ese cliente. */
  readonly cliente = input<string>();

  readonly cerrar = output<void>();

  protected readonly titulo = computed(() => RECETAS_DE_ALTA[this.clase()].titulo);

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');
  private readonly formulario = viewChild(NuevaPersona);

  /**
   * Registrando: el servidor ya está creando la cuenta. Cerrar ahora destruiría el formulario antes de que
   * llegue la contraseña y de nombrar al supervisor, así que ni la equis ni Escape cierran (revisión,
   * 2026-12-18).
   */
  protected readonly ocupada = computed(() => this.formulario()?.enCurso() ?? false);

  constructor() {
    afterNextRender(() => this.cerrarBoton().nativeElement.focus());
  }

  /**
   * Escape cierra la ventana, salvo si cierra antes una lista de sugerencias abierta —la del cliente—: el
   * buscador la cierra con la misma tecla y no la detiene, y cerrar la ventana entera con ella perdería lo
   * escrito.
   */
  protected alEscape(evento: Event): void {
    const desde = evento.target as HTMLElement | null;

    if (desde?.getAttribute('aria-expanded') === 'true') {
      return;
    }

    // Con la contraseña a la vista, Escape no: se cierra con la equis o con «Listo», a propósito.
    if (this.formulario()?.ensenaContrasena()) {
      return;
    }

    this.cerrarSiSePuede();
  }

  /** La equis y Escape: cierran, salvo mientras registra. */
  protected cerrarSiSePuede(): void {
    if (this.ocupada()) {
      return;
    }

    this.cerrar.emit();
  }
}

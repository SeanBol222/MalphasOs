import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  afterNextRender,
  computed,
  input,
  output,
  viewChild,
} from '@angular/core';
import { CdkTrapFocus } from '@angular/cdk/a11y';
import { EditarSede } from './editar-sede';

/**
 * «Editar sede» en una ventana sobre su ficha (2026-12-18, cambio 11 de la revisión antes de producción,
 * maqueta «Sede-Editar»), como «Editar cliente» sobre la suya: el fondo oscurecido, Escape o la equis la
 * cierran y el foco vuelve a quien la abrió —eso lo hace la ficha—. Guardar también la cierra: la ficha se
 * queda debajo y se refresca sola.
 *
 * <p>Mientras guarda no se cierra: lo que se está mandando no se puede retirar, y cerrar en medio dejaría
 * sin decir si se guardó.
 *
 * <p>El formulario es el de la página, {@link EditarSede} con {@code enVentana}. La página sigue existiendo
 * en {@code /sedes/:id/editar}, por si alguien la tiene guardada.
 */
@Component({
  selector: 'app-ventana-editar-sede',
  imports: [CdkTrapFocus, EditarSede],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 px-2 pt-6 pb-2 text-ink md:py-4">
      <div
        class="flex max-h-full w-full max-w-[45rem] flex-col self-start border-t-4 border-accent-700 bg-white max-md:h-full"
        role="dialog"
        aria-modal="true"
        aria-labelledby="editar-sede-titulo"
        cdkTrapFocus
        (keydown.escape)="intentarCerrar()"
        data-editar-sede
      >
        <div
          class="flex items-start justify-between gap-2 border-b border-neutral-300 py-2 pr-1 pl-3"
        >
          <div class="min-w-0">
            <p
              class="text-xs font-bold tracking-[0.14em] [overflow-wrap:anywhere] text-accent-700 uppercase"
              data-del-cliente
            >
              {{ delCliente() }}
            </p>
            <h2
              id="editar-sede-titulo"
              class="mt-0.5 text-[1.75rem] leading-tight font-extrabold max-md:text-[1.375rem]"
            >
              Editar sede
            </h2>
          </div>
          <button
            #cerrarBoton
            class="flex h-tactil w-tactil shrink-0 items-center justify-center focus-visible:outline-2 focus-visible:outline-accent"
            type="button"
            aria-label="Cerrar"
            data-cerrar
            [attr.aria-disabled]="ocupada() || null"
            (click)="intentarCerrar()"
          >
            <svg
              width="20"
              height="20"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              stroke-width="2"
              aria-hidden="true"
            >
              <path d="M6 6l12 12M18 6L6 18" />
            </svg>
          </button>
        </div>

        <div class="flex min-h-0 flex-1 flex-col">
          <app-editar-sede
            class="flex min-h-0 flex-1 flex-col"
            [id]="id()"
            [enVentana]="true"
            (cancelado)="intentarCerrar()"
            (guardado)="guardada.emit()"
          />
        </div>
      </div>
    </div>
  `,
})
export class VentanaEditarSede {
  /** La sede, por su identificador. */
  readonly id = input.required<string>();
  /** Lo que dice encima del título, de qué cliente es: la ficha queda tapada. */
  readonly delCliente = input('');
  readonly cerrar = output<void>();
  /** Se guardó: quien la abrió la cierra. */
  readonly guardada = output<void>();

  private readonly formulario = viewChild(EditarSede);
  /** Si está guardando: entonces ni Escape, ni la equis, ni «Cancelar» la cierran. */
  protected readonly ocupada = computed(() => this.formulario()?.enviando() ?? false);

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  constructor() {
    afterNextRender(() => this.cerrarBoton().nativeElement.focus());
  }

  protected intentarCerrar(): void {
    if (!this.ocupada()) {
      this.cerrar.emit();
    }
  }
}

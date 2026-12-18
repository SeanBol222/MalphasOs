import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  afterNextRender,
  input,
  output,
  viewChild,
} from '@angular/core';
import { NuevaSede } from '../sede/nueva-sede';

/**
 * «Nueva sede» en una ventana sobre la ficha del cliente (2026-12-09, diseño aprobado por el usuario), como
 * «Nuevo cliente» sobre el listado: el fondo oscurecido, Escape o la equis la cierran y el foco vuelve a
 * quien la abrió —eso lo hace la ficha—. Guardar lleva a la ficha de la sede, y con la ruta se va la
 * ventana.
 *
 * <p>El formulario es el de la página, {@link NuevaSede} con {@code enVentana}. La página sigue existiendo
 * en {@code /clientes/:id/sedes/nueva}, por si alguien la tiene guardada.
 */
@Component({
  selector: 'app-ventana-nueva-sede',
  imports: [NuevaSede],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 px-2 pt-6 pb-2 text-ink md:py-4">
      <div
        class="flex max-h-full w-full max-w-[45rem] flex-col self-start border-t-4 border-accent-700 bg-white max-md:h-full"
        role="dialog"
        aria-modal="true"
        aria-labelledby="nueva-sede-titulo"
        (keydown.escape)="cerrar.emit()"
        data-nueva-sede
      >
        <div
          class="flex items-start justify-between gap-2 border-b border-neutral-300 py-2 pr-1 pl-3"
        >
          <div>
            <p
              class="text-xs font-bold tracking-[0.14em] text-accent-700 uppercase"
              data-del-cliente
            >
              {{ delCliente() }}
            </p>
            <h2
              id="nueva-sede-titulo"
              class="mt-0.5 text-[1.75rem] leading-tight font-extrabold max-md:text-[1.375rem]"
            >
              Nueva sede
            </h2>
          </div>
          <button
            #cerrarBoton
            class="flex h-tactil w-tactil shrink-0 items-center justify-center focus-visible:outline-2 focus-visible:outline-accent"
            type="button"
            aria-label="Cerrar"
            data-cerrar
            (click)="cerrar.emit()"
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

        <div class="flex min-h-0 flex-1 flex-col overflow-y-auto">
          <app-nueva-sede
            class="flex flex-1 flex-col"
            [id]="id()"
            [enVentana]="true"
            (cancelado)="cerrar.emit()"
          />
        </div>
      </div>
    </div>
  `,
})
export class VentanaNuevaSede {
  /** El cliente, por su identificador. */
  readonly id = input.required<string>();
  /** Lo que dice encima del título, quién es el cliente: la ficha queda tapada. */
  readonly delCliente = input('');
  readonly cerrar = output<void>();

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  constructor() {
    afterNextRender(() => this.cerrarBoton().nativeElement.focus());
  }
}

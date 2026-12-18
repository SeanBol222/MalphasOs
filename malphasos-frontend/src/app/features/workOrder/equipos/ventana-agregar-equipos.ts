import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  afterNextRender,
  input,
  output,
  viewChild,
} from '@angular/core';
import { CdkTrapFocus } from '@angular/cdk/a11y';
import { AgregarEquipos } from './agregar-equipos';

/**
 * «Añadir equipos» en una ventana sobre la ficha de la orden (2026-12-09, diseño aprobado por el usuario),
 * como «Programar orden», «Nuevo cliente» y «Registrar equipo»: el fondo oscurecido, Escape o la equis la
 * cierran y el foco vuelve a quien la abrió —eso lo hace la ficha—. Arriba dice de qué orden, cliente y
 * sede son los equipos, porque la ficha queda tapada. Con Tab el foco no sale de ella (2026-12-14): sin
 * eso se llegaba a la ficha de debajo y se podía abrir otra ventana encima.
 *
 * <p>Lo de dentro es la página, {@link AgregarEquipos} con {@code enVentana}. La página sigue existiendo en
 * {@code /ordenes/:id/equipos}, para un enlace guardado.
 */
@Component({
  selector: 'app-ventana-agregar-equipos',
  imports: [CdkTrapFocus, AgregarEquipos],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 px-2 pt-6 pb-2 text-ink md:py-4">
      <div
        class="flex h-full w-full max-w-[52rem] flex-col border-t-4 border-accent-700 bg-white"
        role="dialog"
        aria-modal="true"
        aria-labelledby="agregar-equipos-titulo"
        cdkTrapFocus
        (keydown.escape)="cerrar.emit()"
        data-agregar-equipos
      >
        <div
          class="flex items-start justify-between gap-2 border-b border-neutral-300 py-2 pr-1 pl-3"
        >
          <div class="min-w-0">
            <p
              class="text-xs font-bold tracking-[0.14em] text-accent-700 uppercase"
              data-de-la-orden
            >
              {{ deLaOrden() }}
            </p>
            <h2
              id="agregar-equipos-titulo"
              class="mt-0.5 text-[1.75rem] leading-tight font-extrabold max-md:text-[1.375rem]"
            >
              Añadir equipos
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
          <app-agregar-equipos
            class="flex flex-1 flex-col"
            [id]="id()"
            [enVentana]="true"
            (cancelado)="cerrar.emit()"
            (agregados)="cerrar.emit()"
          />
        </div>
      </div>
    </div>
  `,
})
export class VentanaAgregarEquipos {
  readonly id = input.required<string>();
  /** «Orden N.º 4F2A9C · Clínica del Norte · Sede Norte»: lo pone la ficha, que ya lo tiene. */
  readonly deLaOrden = input('');
  readonly cerrar = output<void>();

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  constructor() {
    afterNextRender(() => this.cerrarBoton().nativeElement.focus());
  }
}

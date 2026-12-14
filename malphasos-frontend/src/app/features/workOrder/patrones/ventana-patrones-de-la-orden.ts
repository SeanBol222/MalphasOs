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
import { PatronesDeLaOrden } from './patrones-de-la-orden';

/**
 * «Elegir patrones» en una ventana sobre la ficha de la orden (2026-12-14, pedido por el usuario), con el
 * mismo marco que «Añadir equipos»: el fondo oscurecido, Escape, la equis o «Cerrar» la cierran y el foco
 * vuelve a quien la abrió —eso lo hace la ficha—, y no sale de ella con Tab. Arriba dice de qué orden,
 * cliente y sede son los patrones, porque la ficha queda tapada.
 *
 * <p>Lo de dentro es la página, {@link PatronesDeLaOrden} con {@code enVentana}. Guardar un tipo no la
 * cierra. Es más ancha en una orden de calibración, porque sus bloques miden hasta 64rem; el ancho va por
 * {@code [class]} con la cadena entera, porque Angular parte {@code [class.max-w-[68rem]]} en los corchetes.
 *
 * <p>Mide lo que su contenido, como la de la captura de la calibración, y en un teléfono ocupa el alto
 * entero. El pie de «Cerrar» queda al fondo por construcción: del diálogo a la raíz de la página hay una
 * cadena de {@code flex-col} con {@code flex-1}, sin un {@code min-h-full} contra un padre sin alto. Lo que
 * se desplaza lleva el fondo de papel de la página, para que los bloques blancos se distingan, y un relleno
 * de desplazamiento del alto del pie (unos 5rem: dos de relleno, el botón y el borde), para que el pie fijo
 * no tape lo que tiene el foco.
 */
@Component({
  selector: 'app-ventana-patrones-de-la-orden',
  imports: [CdkTrapFocus, PatronesDeLaOrden],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 px-2 pt-6 pb-2 text-ink md:py-4">
      <div
        [class]="
          'flex max-h-full w-full flex-col self-start border-t-4 border-accent-700 bg-white max-md:h-full ' +
          (ancha() ? 'max-w-[68rem]' : 'max-w-[52rem]')
        "
        role="dialog"
        aria-modal="true"
        aria-labelledby="patrones-de-la-orden-titulo"
        cdkTrapFocus
        (keydown.escape)="cerrar.emit()"
        data-patrones-de-la-orden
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
              id="patrones-de-la-orden-titulo"
              class="mt-0.5 text-[1.75rem] leading-tight font-extrabold max-md:text-[1.375rem]"
            >
              Patrones de la orden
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

        <div
          class="flex min-h-0 flex-1 scroll-pb-[5rem] flex-col overflow-y-auto bg-paper"
          data-desplazable
        >
          <app-patrones-de-la-orden
            class="flex flex-1 flex-col"
            [id]="id()"
            [enVentana]="true"
            (cerrado)="cerrar.emit()"
          />
        </div>
      </div>
    </div>
  `,
})
export class VentanaPatronesDeLaOrden {
  readonly id = input.required<string>();
  /** «Orden N.º 49F3CB · Hospital Central · Sede Norte»: lo pone la ficha, que ya lo tiene. */
  readonly deLaOrden = input('');
  /** Una orden de calibración: sus bloques necesitan más ancho. */
  readonly ancha = input(false);
  readonly cerrar = output<void>();

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  constructor() {
    afterNextRender(() => this.cerrarBoton().nativeElement.focus());
  }
}

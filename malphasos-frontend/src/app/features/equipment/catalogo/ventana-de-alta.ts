import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  afterNextRender,
  input,
  output,
  viewChild,
} from '@angular/core';

/**
 * La ventana en la que se da de alta una pieza del catálogo (2026-12-06, diseño aprobado por el usuario),
 * como «Registrar equipo», «Nuevo cliente» o «Programar orden»: el fondo oscurecido, Escape o la equis la
 * cierran. Lo de dentro es el formulario de cada pieza, que se proyecta tal cual: hasta ese día iba encima
 * de la lista. Lo que se proyecte con el atributo {@code acciones} va en la cabecera, junto a la equis.
 */
@Component({
  selector: 'app-ventana-de-alta',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 px-2 pt-6 pb-2 text-ink md:py-4">
      <div
        class="flex max-h-full w-full flex-col self-start border-t-4 border-accent-700 bg-white max-md:h-full"
        [class]="ancha() ? 'max-w-[60rem]' : 'max-w-[40rem]'"
        role="dialog"
        aria-modal="true"
        aria-labelledby="alta-titulo"
        (keydown.escape)="cerrar.emit()"
        data-ventana-de-alta
      >
        <div
          class="flex items-start justify-between gap-2 border-b border-neutral-300 py-2 pr-1 pl-3"
        >
          <div>
            <p class="text-xs font-bold tracking-[0.14em] text-accent-700 uppercase">Catálogo</p>
            <h2
              id="alta-titulo"
              class="mt-0.5 text-[1.75rem] leading-tight font-extrabold max-md:text-[1.375rem]"
            >
              {{ titulo() }}
            </h2>
          </div>
          <!--
            Lo que la pieza ponga junto a la equis —«Retirar», en la edición de un tipo—, con una raya
            que lo separa de ella (2026-12-06).
          -->
          <div class="flex shrink-0 items-center gap-1">
            <ng-content select="[acciones]" />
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
        </div>

        <div class="flex min-h-0 flex-1 flex-col overflow-y-auto p-3">
          <ng-content />
        </div>
      </div>
    </div>
  `,
})
export class VentanaDeAlta {
  readonly titulo = input.required<string>();
  /** Para un formulario en dos columnas, como el de los modelos o los patrones. */
  readonly ancha = input(false);
  readonly cerrar = output<void>();

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  constructor() {
    afterNextRender(() => this.cerrarBoton().nativeElement.focus());
  }
}

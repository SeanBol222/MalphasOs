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
import { NuevoEquipo } from '../area/nuevo-equipo';

/**
 * «Registrar equipo» en una ventana sobre el listado (2026-12-06, diseño aprobado por el usuario), como las de
 * la hoja de vida: el fondo oscurecido, Escape o la equis la cierran y el foco vuelve a quien la abrió —eso lo
 * hace el listado—.
 *
 * <p>El formulario es el de la página, {@link NuevoEquipo} con {@code enVentana}: duplicarlo sería la vía
 * directa a que uno de los dos se quedara sin un arreglo. La página sigue existiendo para entrar desde un área.
 *
 * <p><b>Desde el 2026-12-18 se abre también con el área dada</b> (cambio 13, maqueta «Sede-Registrar»), desde
 * la fila de un área en la ficha de su sede y desde la ficha del área: cliente, sede y área salen con candado.
 * Y mientras registra no se cierra, ni con Escape ni con la equis: el equipo puede quedar registrado.
 */
@Component({
  selector: 'app-ventana-registrar-equipo',
  imports: [NuevoEquipo],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 px-2 pt-6 pb-2 text-ink md:py-4">
      <div
        class="flex max-h-full w-full max-w-[56rem] flex-col self-start border-t-4 border-accent-700 bg-white max-md:h-full"
        role="dialog"
        aria-modal="true"
        aria-labelledby="registrar-titulo"
        (keydown.escape)="intentarCerrar()"
        data-registrar
      >
        <div
          class="flex items-start justify-between gap-2 border-b border-neutral-300 py-2 pr-1 pl-3"
        >
          <div class="min-w-0">
            <p
              class="text-xs font-bold tracking-[0.14em] [overflow-wrap:anywhere] text-accent-700 uppercase"
              data-de-donde
            >
              {{ deDonde() }}
            </p>
            <h2
              id="registrar-titulo"
              class="mt-0.5 text-[1.75rem] leading-tight font-extrabold max-md:text-[1.375rem]"
            >
              Registrar equipo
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
          <app-nuevo-equipo
            class="flex min-h-0 flex-1 flex-col"
            [id]="idArea()"
            [enVentana]="true"
            (registrado)="registrado.emit()"
            (cancelado)="intentarCerrar()"
          />
        </div>
      </div>
    </div>
  `,
})
export class VentanaRegistrarEquipo {
  /** El área en la que se instala, si viene dada; vacía, se elige cliente, sede y área. */
  readonly idArea = input('');
  /** Lo que dice encima del título: «Equipos» desde el listado, el área y su sede desde ellas. */
  readonly deDonde = input('Equipos');
  readonly cerrar = output<void>();
  readonly registrado = output<void>();

  private readonly formulario = viewChild(NuevoEquipo);
  /** Si está registrando: entonces ni Escape, ni la equis, ni «Cancelar» la cierran. */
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

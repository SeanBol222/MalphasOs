import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  afterNextRender,
  computed,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { CdkTrapFocus } from '@angular/cdk/a11y';
import { toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { AreaApi } from '../area-api';
import { detallesDe, traducirError } from '../../../core/errores/traducir';
import { Icono } from '../../../shared/icono/icono';

/**
 * «Renombrar» un área en una ventana pequeña sobre la ficha de la sede (2026-12-18, cambio 13, maqueta
 * «Sede-Renombrar»). Hasta entonces la fila del área se cambiaba por un campo ahí mismo.
 *
 * <p>El marco es el de las demás ventanas: el foco empieza en la cruz y queda dentro, Escape o la equis la
 * cierran y el foco vuelve a quien la abrió —eso lo hace la ficha—. Guardar la cierra; mientras guarda no se
 * cierra, y el botón trabaja con {@code aria-disabled} para no soltar el foco.
 *
 * <p>Dice cómo se llama hoy y que sus equipos se quedan: renombrar no mueve nada, y quien renombra un área
 * con equipos suele preguntárselo.
 */
@Component({
  selector: 'app-ventana-renombrar-area',
  imports: [CdkTrapFocus, Icono, ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 px-2 pt-6 pb-2 text-ink md:py-4">
      <div
        class="flex max-h-full w-full max-w-[35rem] flex-col self-start border-t-4 border-accent-700 bg-white"
        role="dialog"
        aria-modal="true"
        aria-labelledby="renombrar-area-titulo"
        cdkTrapFocus
        (keydown.escape)="intentarCerrar()"
        data-renombrar-area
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
              id="renombrar-area-titulo"
              class="mt-0.5 text-[1.75rem] leading-tight font-extrabold max-md:text-[1.375rem]"
            >
              Renombrar área
            </h2>
          </div>
          <button
            #cerrarBoton
            class="flex h-tactil w-tactil shrink-0 items-center justify-center focus-visible:outline-2 focus-visible:outline-accent"
            type="button"
            aria-label="Cerrar"
            data-cerrar
            [attr.aria-disabled]="cambio.isPending() || null"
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
          <form
            class="flex min-h-0 flex-1 flex-col"
            [formGroup]="formulario"
            (ngSubmit)="guardar()"
            novalidate
          >
            <div class="min-h-0 flex-1 overflow-y-auto p-3">
              <label class="block font-semibold" for="nombre-del-area"
                >Nombre del área <span class="text-accent-700" aria-hidden="true">*</span></label
              >
              <input
                id="nombre-del-area"
                class="campo mt-1 min-h-tactil w-full"
                formControlName="nombre"
                maxlength="50"
                aria-required="true"
                [attr.aria-invalid]="malo() || null"
                [attr.aria-describedby]="
                  malo() ? 'nombre-del-area-error ayuda-del-nombre' : 'ayuda-del-nombre'
                "
              />
              @if (malo()) {
                <p class="mt-1 font-semibold text-accent-700" id="nombre-del-area-error">
                  El nombre del área es obligatorio y no pasa de 50 caracteres.
                </p>
              }
              <p
                class="mt-1 text-sm [overflow-wrap:anywhere] text-neutral-700"
                id="ayuda-del-nombre"
                data-ayuda
              >
                Hasta 50 caracteres. Hoy se llama <b class="text-ink">{{ nombre() }}</b
                >.
                @if (equipos() === 1) {
                  Su equipo y su hoja de vida siguen en el área, con el nombre nuevo.
                } @else if (equipos()) {
                  Sus {{ equipos() }} equipos y sus hojas de vida siguen en el área, con el nombre
                  nuevo.
                }
              </p>
            </div>

            <!-- Lo que el servidor rechaza, fuera de lo que se desplaza y justo encima del pie. -->
            @if (fallo()) {
              <div
                class="max-h-[35dvh] shrink-0 overflow-y-auto border-l-2 border-accent-700 bg-accent-100 px-3 py-1.5"
                role="alert"
                data-fallo
              >
                <p class="font-semibold">{{ fallo() }}</p>
                @for (detalle of detalles(); track detalle) {
                  <p class="text-sm">{{ detalle }}</p>
                }
              </div>
            }

            <div class="pie-de-ventana flex flex-wrap justify-end">
              <button
                class="boton-claro min-h-tactil"
                type="button"
                [attr.aria-disabled]="cambio.isPending() || null"
                (click)="intentarCerrar()"
              >
                <svg icono="x"></svg>
                Cancelar
              </button>
              <button
                class="boton-fuerte min-h-tactil"
                type="submit"
                [attr.aria-disabled]="cambio.isPending() || null"
              >
                <svg icono="disquete"></svg>
                {{ cambio.isPending() ? 'Guardando…' : 'Guardar cambios' }}
              </button>
            </div>
          </form>
        </div>
      </div>
    </div>
  `,
})
export class VentanaRenombrarArea {
  /** El área, por su identificador. */
  readonly id = input.required<string>();
  /** Cómo se llama hoy: llega puesto en el campo. */
  readonly nombre = input.required<string>();
  /** Cuántos equipos tiene, si se sabe: para decir que se quedan. */
  readonly equipos = input<number | null>(null);
  /** Lo que dice encima del título: la sede y el cliente, que la ventana tapa. */
  readonly deDonde = input('');
  readonly cerrar = output<void>();
  /** Se guardó el nombre nuevo: quien la abrió la cierra. */
  readonly renombrada = output<void>();

  protected readonly cambio = inject(AreaApi).editar();

  protected readonly formulario = inject(NonNullableFormBuilder).group({
    nombre: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(50)]],
  });

  /** Un formulario reactivo no es una señal: su estado entra por {@code statusChanges}. */
  private readonly estado = toSignal(this.formulario.statusChanges, {
    initialValue: this.formulario.status,
  });
  private readonly intentado = signal(false);
  protected readonly malo = computed(() => this.intentado() && this.estado() === 'INVALID');
  protected readonly fallo = computed(() =>
    this.cambio.isError() ? traducirError(this.cambio.error()) : '',
  );
  protected readonly detalles = computed(() => detallesDe(this.cambio.error()));

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  constructor() {
    afterNextRender(() => {
      this.formulario.controls.nombre.setValue(this.nombre());
      this.cerrarBoton().nativeElement.focus();
    });
  }

  protected intentarCerrar(): void {
    if (!this.cambio.isPending()) {
      this.cerrar.emit();
    }
  }

  protected guardar(): void {
    if (this.cambio.isPending()) {
      return;
    }
    this.intentado.set(true);

    if (this.formulario.invalid) {
      return;
    }

    this.cambio.mutate(
      { id: this.id(), cambio: { nombre: this.formulario.controls.nombre.value.trim() } },
      { onSuccess: () => this.renombrada.emit() },
    );
  }
}

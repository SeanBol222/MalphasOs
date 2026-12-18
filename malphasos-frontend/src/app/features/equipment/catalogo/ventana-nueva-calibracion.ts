import {
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  afterNextRender,
  inject,
  input,
  output,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { CdkTrapFocus } from '@angular/cdk/a11y';
import { Router } from '@angular/router';
import { map } from 'rxjs';
import {
  FAMILIAS,
  LARGO_DEL_NOMBRE_DE_LA_CALIBRACION,
  mismoNombre,
} from './plantilla-de-calibracion';
import { Icono } from '../../../shared/icono/icono';

/**
 * «Nueva calibración» (V75, maqueta «Cal-A-Nueva» del 2026-12-14): el nombre y la familia, que no cambia
 * después porque decide el diseño del informe. «Continuar» no guarda nada: abre el editor con la estructura
 * con la que nace esa familia, y lo guarda «Guardar calibración».
 *
 * <p>El marco es el de «Añadir equipos»: el foco queda dentro, Escape cierra, al abrir el foco va a la cruz
 * y al cerrar vuelve a quien abrió la ventana —eso lo hace la lista, que sabe qué tenía el foco—.
 */
@Component({
  selector: 'app-ventana-nueva-calibracion',
  imports: [Icono, CdkTrapFocus, ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 px-2 pt-6 pb-2 text-ink md:py-4">
      <div
        class="flex max-h-full w-full max-w-[45rem] flex-col self-start border-t-4 border-accent-700 bg-white"
        role="dialog"
        aria-modal="true"
        aria-labelledby="nueva-calibracion-titulo"
        cdkTrapFocus
        (keydown.escape)="cerrar.emit()"
        data-ventana-nueva
      >
        <div class="flex items-start justify-between gap-2 py-2 pr-1 pl-3">
          <h2
            id="nueva-calibracion-titulo"
            class="mt-0.5 text-[1.75rem] leading-tight font-extrabold max-md:text-[1.375rem]"
          >
            Nueva calibración
          </h2>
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

        <form
          class="flex min-h-0 flex-1 flex-col"
          [formGroup]="formulario"
          (ngSubmit)="continuar()"
          novalidate
        >
          <div class="min-h-0 flex-1 overflow-y-auto px-3 pb-3">
            <p class="text-sm text-neutral-700">
              Los campos con <span class="text-accent-700" aria-hidden="true">*</span> son
              obligatorios.
            </p>

            <label class="mt-1.5 block text-sm font-semibold" for="nuevaCalibracionNombre"
              >Nombre <span class="text-accent-700" aria-hidden="true">*</span></label
            >
            <input
              id="nuevaCalibracionNombre"
              class="campo mt-0.5 min-h-tactil w-full"
              formControlName="nombre"
              aria-required="true"
              aria-describedby="nueva-calibracion-ayuda"
              [attr.maxlength]="LARGO_DEL_NOMBRE_DE_LA_CALIBRACION"
            />
            <p class="mt-0.5 text-sm text-neutral-700" id="nueva-calibracion-ayuda">
              Con el alcance, para distinguirla de las demás de su familia.
            </p>
            @if (repetido()) {
              <p class="mt-0.5 text-sm font-semibold" role="status" data-repetido>
                Ya hay una calibración vigente con ese nombre. Elija otro.
              </p>
            }

            <p class="mt-2 text-sm font-semibold" id="familia-nueva">
              Familia <span class="text-accent-700" aria-hidden="true">*</span>
            </p>
            <!--
              Dos recuadros que se ponen en tinta al elegirlos, como «Resolución también en cero»: siguen siendo
              botones de radio —las flechas cambian de uno a otro— y el foco se dibuja en el recuadro.
            -->
            <div
              class="mt-0.5 flex flex-col gap-1"
              role="radiogroup"
              aria-labelledby="familia-nueva"
              aria-describedby="familia-nueva-aviso"
              aria-required="true"
            >
              @for (familia of FAMILIAS; track familia.codigo) {
                <label
                  class="block cursor-pointer border-2 border-ink px-2 py-1.5 has-[:checked]:bg-ink has-[:checked]:text-white has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-accent"
                  [attr.data-familia]="familia.codigo"
                >
                  <input
                    class="sr-only"
                    type="radio"
                    formControlName="familia"
                    [value]="familia.codigo"
                  />
                  <b class="block text-lg">{{ familia.nombre }}</b>
                  <span class="block text-sm">{{ familia.nace }}</span>
                </label>
              }
            </div>
            <p class="mt-1 text-sm" id="familia-nueva-aviso">
              <b>La familia no se puede cambiar después</b>: decide el diseño del informe.
            </p>
          </div>

          <!--
            El pie de tinta de todas las ventanas (2026-12-17), abajo a la vista aunque el formulario se
            desplace: el aviso a la izquierda y los botones a la derecha, «Cancelar» antes que el principal.
          -->
          <div class="pie-de-ventana flex flex-wrap items-center justify-between">
            <span class="text-sm">Nada se guarda hasta «Guardar calibración».</span>
            <div class="flex flex-wrap">
              <button class="boton-claro min-h-tactil" type="button" (click)="cerrar.emit()">
                <svg icono="x"></svg>
                Cancelar
              </button>
              <button
                class="boton-fuerte min-h-tactil"
                type="submit"
                [disabled]="!puedeContinuar()"
              >
                <svg icono="flecha"></svg>
                Continuar
              </button>
            </div>
          </div>
        </form>
      </div>
    </div>
  `,
})
export class VentanaNuevaCalibracion {
  /** Los nombres de las vigentes, para avisar antes de seguir. */
  readonly existentes = input<readonly (string | null | undefined)[]>([]);
  readonly cerrar = output<void>();

  private readonly fb = inject(NonNullableFormBuilder);
  private readonly router = inject(Router);

  protected readonly formulario = this.fb.group({
    nombre: this.fb.control(''),
    familia: this.fb.control(''),
  });
  private readonly escrito = toSignal(
    this.formulario.valueChanges.pipe(map(() => this.formulario.getRawValue())),
    { initialValue: this.formulario.getRawValue() },
  );

  protected readonly FAMILIAS = FAMILIAS;
  protected readonly LARGO_DEL_NOMBRE_DE_LA_CALIBRACION = LARGO_DEL_NOMBRE_DE_LA_CALIBRACION;

  protected readonly repetido = computed(() =>
    this.existentes().some((otro) => mismoNombre(otro, this.escrito().nombre)),
  );

  protected readonly puedeContinuar = computed(
    () =>
      !!this.escrito().nombre.trim() &&
      this.escrito().nombre.trim().length <= LARGO_DEL_NOMBRE_DE_LA_CALIBRACION &&
      FAMILIAS.some((f) => f.codigo === this.escrito().familia) &&
      !this.repetido(),
  );

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  constructor() {
    afterNextRender(() => this.cerrarBoton().nativeElement.focus());
  }

  protected async continuar(): Promise<void> {
    if (!this.puedeContinuar()) {
      return;
    }
    const { nombre, familia } = this.escrito();

    this.cerrar.emit();
    await this.router.navigate(['/catalogo/calibraciones', 'nueva'], {
      queryParams: { familia, nombre: nombre.trim() },
    });
  }
}

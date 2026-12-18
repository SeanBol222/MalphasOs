import {
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  afterNextRender,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { CdkTrapFocus } from '@angular/cdk/a11y';
import { Router } from '@angular/router';
import { PlantillaDeCalibracionApi } from '../plantilla-de-calibracion-api';
import { detallesDe, traducirError } from '../../../core/errores/traducir';
import { LARGO_DEL_NOMBRE_DE_LA_CALIBRACION, mismoNombre } from './plantilla-de-calibracion';
import { Icono } from '../../../shared/icono/icono';

/**
 * «Duplicar» una calibración (V75, maqueta «Cal-A-Duplicar» del 2026-12-14): pide el nombre de la copia,
 * dice qué se copia y qué no, y al crearla la abre. Sirve para las calibraciones de la misma familia que
 * solo cambian en los puntos —una báscula de 120 kg y otra de 20 kg—.
 *
 * <p>El marco es el de «Añadir equipos»: el foco queda dentro (`cdkTrapFocus`), Escape cierra, al abrir el
 * foco va a la cruz y al cerrar vuelve a quien abrió la ventana —eso lo hace quien la abre, que es quien
 * sabe qué tenía el foco—.
 *
 * <p>Se copia lo guardado, no lo que esté escrito sin guardar en el editor: la copia la hace el servidor.
 */
@Component({
  selector: 'app-ventana-duplicar-calibracion',
  imports: [Icono, CdkTrapFocus, ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 px-2 pt-6 pb-2 text-ink md:py-4">
      <div
        class="flex max-h-full w-full max-w-[40rem] flex-col self-start border-t-4 border-accent-700 bg-white"
        role="dialog"
        aria-modal="true"
        aria-labelledby="duplicar-titulo"
        cdkTrapFocus
        (keydown.escape)="cerrar.emit()"
        data-ventana-duplicar
      >
        <div class="flex items-start justify-between gap-2 py-2 pr-1 pl-3">
          <h2
            id="duplicar-titulo"
            class="mt-0.5 min-w-0 text-[1.75rem] leading-tight font-extrabold max-md:text-[1.375rem]"
          >
            Duplicar «{{ nombre() }}»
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
          (ngSubmit)="duplicar()"
          novalidate
        >
          <div class="min-h-0 flex-1 overflow-y-auto px-3 pb-3">
            <label class="block text-sm font-semibold" for="nombreDeLaCopia"
              >Nombre de la copia <span class="text-accent-700" aria-hidden="true">*</span></label
            >
            <input
              id="nombreDeLaCopia"
              class="campo mt-0.5 min-h-tactil w-full"
              formControlName="nombre"
              aria-required="true"
              [attr.maxlength]="LARGO_DEL_NOMBRE_DE_LA_CALIBRACION"
              [attr.aria-describedby]="repetido() ? 'copia-repetida' : null"
            />
            @if (repetido()) {
              <p class="mt-0.5 text-sm font-semibold" id="copia-repetida" data-repetido>
                Ya hay una calibración vigente con ese nombre. Elija otro.
              </p>
            }

            <div class="mt-2 bg-[#f1f1f1] p-1.5 text-sm" data-que-se-copia>
              <p>
                <b>Se copia:</b> la familia, el método, los parámetros, las pruebas, los puntos con
                su EMP y los patrones admitidos.
              </p>
              <p>
                <b>No se copia:</b> los tipos de equipo. La copia nace sin ninguno y se le asocian
                después.
              </p>
            </div>
          </div>

          <!-- Lo que el servidor rechaza, fuera de lo que se desplaza y justo encima del pie (2026-12-18). -->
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

          <!--
            El pie de tinta de todas las ventanas (2026-12-17), abajo a la vista aunque el formulario se
            desplace, con «Cancelar» antes que el principal.
          -->
          <div class="pie-de-ventana flex flex-wrap justify-end">
            <button class="boton-claro min-h-tactil" type="button" (click)="cerrar.emit()">
              <svg icono="x"></svg>
              Cancelar
            </button>
            <button class="boton-fuerte min-h-tactil" type="submit" [disabled]="!puedeDuplicar()">
              <svg icono="copiar"></svg>
              {{ copia.isPending() ? 'Duplicando…' : 'Duplicar y abrir la copia' }}
            </button>
          </div>
        </form>
      </div>
    </div>
  `,
})
export class VentanaDuplicarCalibracion {
  /** La calibración que se copia. */
  readonly id = input.required<string>();
  /** Su nombre, para el título. */
  readonly nombre = input.required<string>();
  /** Los nombres de las vigentes, para avisar antes de enviar. Sin ellos lo dice el servidor (409). */
  readonly existentes = input<readonly (string | null | undefined)[]>([]);
  readonly cerrar = output<void>();

  private readonly fb = inject(NonNullableFormBuilder);
  private readonly router = inject(Router);
  protected readonly copia = inject(PlantillaDeCalibracionApi).duplicar();

  protected readonly formulario = this.fb.group({ nombre: this.fb.control('') });
  private readonly escrito = toSignal(this.formulario.controls.nombre.valueChanges, {
    initialValue: '',
  });

  protected readonly fallo = signal('');
  protected readonly detalles = signal<readonly string[]>([]);
  protected readonly LARGO_DEL_NOMBRE_DE_LA_CALIBRACION = LARGO_DEL_NOMBRE_DE_LA_CALIBRACION;

  protected readonly repetido = computed(() =>
    this.existentes().some((otro) => mismoNombre(otro, this.escrito())),
  );

  protected readonly puedeDuplicar = computed(
    () => !!this.escrito().trim() && !this.repetido() && !this.copia.isPending(),
  );

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  constructor() {
    // El nombre de la copia se propone, para cambiarlo: dos calibraciones vigentes no se llaman igual.
    afterNextRender(() => {
      this.formulario.controls.nombre.setValue(`${this.nombre()} (copia)`);
      this.cerrarBoton().nativeElement.focus();
    });
  }

  protected async duplicar(): Promise<void> {
    if (!this.puedeDuplicar()) {
      return;
    }
    this.fallo.set('');
    this.detalles.set([]);
    try {
      const creada = await this.copia.mutateAsync({
        id: this.id(),
        copia: { nombre: this.escrito().trim() },
      });

      this.cerrar.emit();
      await this.router.navigate(['/catalogo/calibraciones', creada.id]);
    } catch (error) {
      this.fallo.set(traducirError(error));
      this.detalles.set(detallesDe(error));
    }
  }
}

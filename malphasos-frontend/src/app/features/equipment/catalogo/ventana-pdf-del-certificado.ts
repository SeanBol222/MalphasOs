import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  input,
  OnDestroy,
  output,
  viewChild,
} from '@angular/core';
import { CdkTrapFocus } from '@angular/cdk/a11y';
import { traducirError } from '../../../core/errores/traducir';
import { Icono } from '../../../shared/icono/icono';
import { VisorPdf } from '../../../shared/visor-pdf/visor-pdf';
import { CertificadoApi } from '../certificado-api';

/**
 * Un PDF guardado del certificado de un patrón, a la vista (2026-12-19): el vigente, con «Ver» en «Su
 * calibración», o el de un certificado anterior. Sobre la ventana del patrón, con el marco de las demás y
 * el visor de la hoja de vida: el del navegador en un ordenador, las hojas dibujadas en un teléfono.
 *
 * <p>Se dibuja siempre con pdf.js, también en un ordenador: un certificado lo manda un laboratorio, y el
 * visor del navegador ejecutaría el JavaScript que trajera (hallazgo de QA, 2026-12-19).
 *
 * <p>El PDF se pide al abrirla, por su huella, y no queda en la caché al cerrarla: un certificado puede
 * pesar 20 MB. La dirección local la crea la ventana y la libera al cerrarse. «Descargar» guarda el que ya
 * llegó, sin pedirlo otra vez.
 */
@Component({
  selector: 'app-ventana-pdf-del-certificado',
  imports: [CdkTrapFocus, Icono, VisorPdf],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 px-2 py-4 text-ink">
      <div
        class="flex h-full w-full max-w-[64rem] flex-col border-t-4 border-accent-700 bg-white"
        role="dialog"
        aria-modal="true"
        aria-labelledby="pdf-certificado-titulo"
        cdkTrapFocus
        (keydown.escape)="cerrar.emit()"
        data-pdf-del-certificado
      >
        <div
          class="flex items-start justify-between gap-2 border-b border-neutral-300 py-2 pr-1 pl-3"
        >
          <div class="min-w-0">
            <p
              class="text-xs font-bold tracking-[0.14em] text-accent-700 uppercase [overflow-wrap:anywhere]"
            >
              {{ contexto() }}
            </p>
            <h2
              id="pdf-certificado-titulo"
              class="mt-0.5 text-[1.75rem] leading-tight font-extrabold [overflow-wrap:anywhere] max-md:text-[1.375rem]"
            >
              {{ nombre() }}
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
            <svg icono="x"></svg>
          </button>
        </div>

        <div class="min-h-0 flex-1 overflow-y-auto bg-neutral-700">
          @if (pdf.isPending()) {
            <p class="p-3 text-paper" role="status">Trayendo el PDF…</p>
          } @else if (pdf.isError()) {
            <div class="m-3 border-l-2 border-accent-700 bg-accent-100 p-2" role="alert">
              <p class="font-semibold">{{ mensajeDeError() }}</p>
            </div>
          } @else if (direccion(); as direccion) {
            <app-visor-pdf
              class="block h-full"
              [direccion]="direccion"
              [titulo]="'Certificado ' + nombre() + ', en PDF'"
              [enVentana]="true"
              [dibujarSiempre]="true"
              siFalla="Use «Descargar» para abrirlo."
            />
          }
        </div>

        <div class="pie-de-ventana flex justify-end">
          <button class="boton-claro min-h-tactil" type="button" (click)="cerrar.emit()">
            <svg icono="x"></svg>
            Cerrar
          </button>
          @if (pdf.data(); as documento) {
            <a
              class="boton-fuerte min-h-tactil no-underline"
              [href]="direccion()"
              [attr.download]="documento.nombre"
              data-descargar
            >
              <svg icono="descargar"></svg>
              Descargar
            </a>
          }
        </div>
      </div>
    </div>
  `,
})
export class VentanaPdfDelCertificado implements OnDestroy {
  readonly idPatron = input.required<string>();
  readonly huella = input.required<string>();
  /** El nombre con que se subió, mientras llega el que dice el servidor. */
  readonly nombre = input.required<string>();
  /** Lo que va encima del título: de qué patrón y de qué certificado. */
  readonly contexto = input.required<string>();
  readonly cerrar = output<void>();

  protected readonly pdf = inject(CertificadoApi).pdf(this.idPatron, this.huella);
  protected readonly mensajeDeError = computed(() => traducirError(this.pdf.error()));

  protected readonly direccion = computed(() => {
    const documento = this.pdf.data();

    return documento ? URL.createObjectURL(documento.pdf) : null;
  });
  private anterior: string | null = null;

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  constructor() {
    effect(() => {
      const direccion = this.direccion();
      this.liberar();
      this.anterior = direccion;
    });
    afterNextRender(() => this.cerrarBoton().nativeElement.focus());
  }

  ngOnDestroy(): void {
    this.liberar();
  }

  private liberar(): void {
    if (this.anterior) {
      URL.revokeObjectURL(this.anterior);
      this.anterior = null;
    }
  }
}

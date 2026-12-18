import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  OnDestroy,
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  output,
  viewChild,
} from '@angular/core';
import { traducirError } from '../../../core/errores/traducir';
import { VisorPdf } from '../../../shared/visor-pdf/visor-pdf';
import { ReporteApi } from '../reporte-api';
import { Icono } from '../../../shared/icono/icono';

/**
 * El informe técnico en PDF, en una ventana sobre el reporte (2026-12-06, pedido por el usuario): la misma
 * forma que la de la hoja de vida, {@code VentanaDelDocumento}. El PDF se pide al abrirla: el reporte crea
 * este componente solo entonces.
 *
 * <p>El documento lo pinta {@link VisorPdf}: en un ordenador, el visor del navegador, que ya trae página, zoom
 * e imprimir; en un teléfono, las hojas dibujadas con pdf.js. «Exportar PDF» va en la cabecera en el
 * escritorio y abajo, a todo el ancho, en un teléfono.
 *
 * <p>En un reporte de calibración es el informe de calibración, que reemplaza al técnico (2026-12-11).
 *
 * <p>Los dos avisos de la página —reporte en borrador e informe congelado tarde— van encima del documento:
 * son para quien lo mira, no parte de lo que se entrega. La dirección {@code blob:} la crea la ventana y la
 * libera al cerrarse.
 */
@Component({
  selector: 'app-ventana-del-informe',
  imports: [Icono, VisorPdf],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 px-2 py-4 text-ink md:py-4">
      <div
        class="flex h-full w-full max-w-[64rem] flex-col border-t-4 border-accent-700 bg-white"
        role="dialog"
        aria-modal="true"
        aria-labelledby="informe-titulo"
        (keydown.escape)="cerrar.emit()"
        data-documento
      >
        <div class="flex items-start justify-between gap-2 border-b border-neutral-300 p-3 pb-2">
          <div>
            <p class="text-xs font-bold tracking-[0.14em] text-accent-700 uppercase">
              {{ subtitulo() }}
            </p>
            <h2 id="informe-titulo" class="mt-0.5 text-[1.75rem] leading-tight font-extrabold">
              {{ titulo() }}
            </h2>
          </div>
          <div class="flex items-center gap-1">
            @if (pdf.data(); as informe) {
              <a
                class="boton-primario flex min-h-tactil items-center gap-1 max-md:hidden"
                [href]="direccion()"
                [attr.download]="informe.nombre"
                data-exportar
              >
                <svg
                  width="16"
                  height="16"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="2"
                  aria-hidden="true"
                >
                  <path d="M12 4v11M7 10l5 5 5-5M5 20h14" />
                </svg>
                Exportar PDF
              </a>
            }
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

        @if (esBorrador()) {
          <div
            class="border-b border-accent-700 bg-accent-100 px-3 py-1.5 font-semibold"
            role="status"
            data-borrador
          >
            Este reporte está en borrador: el informe todavía puede cambiar, y no es el que se
            entrega.
          </div>
        }
        @if (tardio()) {
          <!-- Decidido por el usuario el 2026-10-17, y dicho fuera del PDF, como en la página. -->
          <div
            class="border-b border-accent-700 bg-accent-100 px-3 py-1.5 font-semibold"
            role="status"
            data-tardio
          >
            Este informe se congeló después de cerrarse el reporte: los datos del equipo, del
            cliente y de la empresa son los del día en que se congeló, no necesariamente los del día
            del servicio.
          </div>
        }

        <div class="min-h-0 flex-1 overflow-y-auto bg-neutral-700">
          @if (pdf.isPending()) {
            <p class="p-3 text-paper" role="status">Preparando el PDF…</p>
          } @else if (pdf.isError()) {
            <div class="m-3 border-l-2 border-accent-700 bg-accent-100 p-2" role="alert">
              <p class="font-semibold">{{ mensajeDeError() }}</p>
            </div>
          } @else if (direccion(); as direccion) {
            <app-visor-pdf
              class="block h-full"
              [direccion]="direccion"
              [titulo]="titulo()"
              [enVentana]="true"
            />
          }
        </div>

        <!--
          En un teléfono, exportar va abajo, a todo el ancho, a mano con el pulgar, en el pie de tinta de todas
          las ventanas (2026-12-17). En un ordenador no hay pie: el botón va en la cabecera.
        -->
        @if (pdf.data(); as informe) {
          <div class="pie-de-ventana md:hidden">
            <a
              class="boton-fuerte flex min-h-tactil w-full items-center justify-center gap-1"
              [href]="direccion()"
              [attr.download]="informe.nombre"
              data-exportar-movil
            >
              <svg icono="descargar"></svg>
              Exportar PDF
            </a>
          </div>
        }
      </div>
    </div>
  `,
})
export class VentanaDelInforme implements OnDestroy {
  readonly id = input.required<string>();
  /** Lo que va sobre el título: el equipo y el número del reporte, como en su ficha. */
  readonly subtitulo = input('');
  readonly cerrar = output<void>();

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  private readonly api = inject(ReporteApi);
  protected readonly pdf = this.api.pdf(this.id);
  private readonly reporte = this.api.detalle(this.id);
  private readonly informe = this.api.informe(this.id);

  protected readonly esBorrador = computed(
    () => !!this.reporte.data() && this.reporte.data()?.estado !== 'FINALIZADO',
  );
  protected readonly tardio = computed(() => !!this.informe.data()?.tardio);
  /**
   * El de calibración en un reporte de calibración, que el servidor marca con {@code calibracion} (2026-12-11).
   * Mientras el reporte no llega, «Informe en PDF» a secas: es también el nombre de la ventana para un lector de
   * pantalla, y adelantar «técnico» lo cambiaba en uno de calibración.
   */
  protected readonly titulo = computed(() => {
    const datos = this.reporte.data();
    if (!datos) {
      return 'Informe en PDF';
    }

    return datos.calibracion ? 'Informe de calibración en PDF' : 'Informe técnico en PDF';
  });
  protected readonly mensajeDeError = computed(() => traducirError(this.pdf.error()));

  /** La dirección local del PDF descargado: la usan el visor y el botón de exportar. */
  protected readonly direccion = computed(() => {
    const pdf = this.pdf.data();

    return pdf ? URL.createObjectURL(pdf.pdf) : null;
  });

  private anterior: string | null = null;

  constructor() {
    // Cada PDF nuevo deja libre la memoria del anterior.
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

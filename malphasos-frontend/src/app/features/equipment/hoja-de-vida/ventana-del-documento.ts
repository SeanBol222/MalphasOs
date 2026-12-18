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
import { HojaDeVida } from '../../../core/api/tipos';
import { traducirError } from '../../../core/errores/traducir';
import { VisorPdf } from '../../../shared/visor-pdf/visor-pdf';
import { EquipoApi } from '../equipo-api';
import { Icono } from '../../../shared/icono/icono';

/**
 * La hoja de vida en PDF, en una ventana sobre la ficha (2026-12-05, diseño aprobado por el usuario), como la
 * de editar y la de los reportes. El PDF se pide al abrirla: la ficha crea este componente solo entonces.
 *
 * <p>El documento lo pinta {@link VisorPdf}, igual que en su página: en un ordenador, el visor del navegador,
 * que ya trae página, zoom e imprimir —por eso la ventana no añade una barra propia—; en un teléfono, las hojas
 * dibujadas con pdf.js, que se acercan con los dedos. «Exportar PDF» va en la cabecera en el escritorio y abajo,
 * a todo el ancho, en un teléfono.
 *
 * <p>La dirección {@code blob:} la crea la ventana y la libera al cerrarse, como hacía la página.
 */
@Component({
  selector: 'app-ventana-del-documento',
  imports: [Icono, VisorPdf],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 px-2 py-4 text-ink md:py-4">
      <div
        class="flex h-full w-full max-w-[64rem] flex-col border-t-4 border-accent-700 bg-white"
        role="dialog"
        aria-modal="true"
        aria-labelledby="documento-titulo"
        (keydown.escape)="cerrar.emit()"
        data-documento
      >
        <div class="flex items-start justify-between gap-2 border-b border-neutral-300 p-3 pb-2">
          <div>
            <p class="text-xs font-bold tracking-[0.14em] text-accent-700 uppercase">
              {{ subtitulo() }}
            </p>
            <h2 id="documento-titulo" class="mt-0.5 text-[1.75rem] leading-tight font-extrabold">
              Hoja de vida en PDF
            </h2>
          </div>
          <div class="flex items-center gap-1">
            @if (pdf.data(); as hoja) {
              <a
                class="boton-primario flex min-h-tactil items-center gap-1 max-md:hidden"
                [href]="direccion()"
                [attr.download]="hoja.nombre"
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
              titulo="Hoja de vida del equipo en PDF"
              [enVentana]="true"
            />
          }
        </div>

        <!--
          En un teléfono, exportar va abajo, a todo el ancho, a mano con el pulgar, en el pie de tinta de todas
          las ventanas (2026-12-17). En un ordenador no hay pie: el botón va en la cabecera.
        -->
        @if (pdf.data(); as hoja) {
          <div class="pie-de-ventana md:hidden">
            <a
              class="boton-fuerte flex min-h-tactil w-full items-center justify-center gap-1"
              [href]="direccion()"
              [attr.download]="hoja.nombre"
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
export class VentanaDelDocumento implements OnDestroy {
  readonly id = input.required<string>();
  readonly hoja = input.required<HojaDeVida>();
  readonly cerrar = output<void>();

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  protected readonly pdf = inject(EquipoApi).hojaDeVidaEnPdf(this.id);
  protected readonly mensajeDeError = computed(() => traducirError(this.pdf.error()));

  protected readonly subtitulo = computed(() => {
    const hoja = this.hoja();

    return [
      hoja.tecnica?.tipoEquipo,
      hoja.identificacion?.numeroHojaVida,
      hoja.identificacion?.codigoInterno,
    ]
      .filter(Boolean)
      .join(' · ');
  });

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

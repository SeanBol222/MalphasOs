import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  OnDestroy,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { traducirError } from '../../../core/errores/traducir';
import { EquipoApi } from '../equipo-api';
import { VisorPdf } from '../../../shared/visor-pdf/visor-pdf';

/**
 * La hoja de vida en PDF (2026-12-05): lo que compone y convierte el servidor, a la vista y con su botón
 * para exportarlo. Es lo que se entrega.
 *
 * <p>Hasta ese día era la pantalla de la hoja de vida misma: se abría el equipo y aparecía el PDF. Ahora la
 * pantalla es una ficha con los datos —como la del reporte— y el documento se abre desde ella con «Ver
 * documento», igual que el informe técnico desde su reporte. Ver {@link HojaDeVida}.
 */
@Component({
  selector: 'app-documento-hoja-de-vida',
  imports: [RouterLink, VisorPdf],
  template: `
    <div class="flex flex-wrap items-center gap-2">
      <!-- Más grande que un título de sección: 2 rem (2026-12-05, pedido por el usuario). -->
      <h2 class="titulo-seccion text-[2rem]">Hoja de vida</h2>
      @if (pdf.data(); as hoja) {
        <a
          class="boton-primario ml-auto flex min-h-tactil items-center"
          data-exportar
          [href]="direccion()"
          [attr.download]="hoja.nombre"
          >Exportar PDF</a
        >
      }
      <a class="font-semibold underline" [routerLink]="['/equipos', id(), 'hoja-de-vida']"
        >Volver a la hoja de vida</a
      >
    </div>

    @if (pdf.isPending()) {
      <p class="mt-3 text-neutral-700" role="status">Preparando el PDF…</p>
    } @else if (pdf.isError()) {
      <div class="mt-3 border-l-2 border-accent-700 bg-accent-100 p-2" role="alert">
        <p class="font-semibold">{{ mensajeDeError() }}</p>
      </div>
    } @else if (direccion(); as direccion) {
      <app-visor-pdf [direccion]="direccion" titulo="Hoja de vida del equipo en PDF" />
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DocumentoHojaDeVida implements OnDestroy {
  readonly id = input.required<string>();

  protected readonly pdf = inject(EquipoApi).hojaDeVidaEnPdf(this.id);
  protected readonly mensajeDeError = computed(() => traducirError(this.pdf.error()));

  /** La dirección local del PDF descargado: la usan el visor y el botón de exportar. */
  protected readonly direccion = computed(() => {
    const hoja = this.pdf.data();

    return hoja ? URL.createObjectURL(hoja.pdf) : null;
  });

  private anterior: string | null = null;

  constructor() {
    // Cada PDF nuevo —se cerró un reporte y la hoja se recargó— deja libre la memoria del anterior.
    effect(() => {
      const direccion = this.direccion();
      this.liberar();
      this.anterior = direccion;
    });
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

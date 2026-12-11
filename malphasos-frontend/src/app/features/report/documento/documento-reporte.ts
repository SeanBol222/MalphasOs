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
import { ReporteApi } from '../reporte-api';
import { traducirError } from '../../../core/errores/traducir';
import { VisorPdf } from '../../../shared/visor-pdf/visor-pdf';

/**
 * El informe de un reporte (RF-17): el PDF que compone y convierte el servidor, a la vista y con su botón
 * para exportarlo (2026-10-17).
 *
 * <p>Hasta ese día esta pantalla pintaba el documento entero —plantilla, hoja de estilos, QR y gráfica— y
 * el PDF salía del navegador al imprimir. Con el PDF en el servidor el diseño vive en un solo sitio, la
 * plantilla del backend; dos copias se habrían desviado, como ya pasó con las reglas de cierre antes de
 * reflejarlas. Aquí quedan los avisos que no son parte del documento entregado.
 */
@Component({
  selector: 'app-documento-reporte',
  imports: [RouterLink, VisorPdf],
  template: `
    <div class="flex flex-wrap items-center gap-2">
      <!-- Más grande que un título de sección: 2 rem, como la hoja de vida (2026-12-05, pedido por el usuario). -->
      <h2 class="titulo-seccion text-[2rem]">{{ titulo() }}</h2>
      @if (pdf.data(); as informe) {
        <a
          class="boton-primario ml-auto flex min-h-tactil items-center"
          data-exportar
          [href]="direccion()"
          [attr.download]="informe.nombre"
          >Exportar PDF</a
        >
      }
      <a class="font-semibold underline" [routerLink]="['/reportes', id()]">Volver al reporte</a>
    </div>

    @if (esBorrador()) {
      <p class="mt-2 border-l-2 border-accent-700 bg-accent-100 p-2 font-semibold" role="status">
        Este reporte está en borrador: el informe todavía puede cambiar, y no es el que se entrega.
      </p>
    }
    @if (tardio()) {
      <!--
        Decidido por el usuario el 2026-10-17: un reporte cerrado antes de que el informe se congelara se
        congeló después, con los datos de ese día, y se dice. Fuera del PDF: es un aviso para quien lo
        mira, no una parte del documento entregado.
      -->
      <p
        class="mt-2 border-l-2 border-accent-700 bg-accent-100 p-2 font-semibold"
        role="status"
        data-tardio
      >
        Este informe se congeló después de cerrarse el reporte: los datos del equipo, del cliente y
        de la empresa son los del día en que se congeló, no necesariamente los del día del servicio.
      </p>
    }

    @if (pdf.isPending()) {
      <p class="mt-3 text-neutral-700" role="status">Preparando el PDF…</p>
    } @else if (pdf.isError()) {
      <div class="mt-3 border-l-2 border-accent-700 bg-accent-100 p-2" role="alert">
        <p class="font-semibold">{{ mensajeDeError() }}</p>
      </div>
    } @else if (direccion(); as direccion) {
      <app-visor-pdf [direccion]="direccion" [titulo]="titulo() + ' en PDF'" />
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DocumentoReporte implements OnDestroy {
  readonly id = input.required<string>();

  private readonly api = inject(ReporteApi);

  protected readonly pdf = this.api.pdf(this.id);
  private readonly reporte = this.api.detalle(this.id);
  private readonly informe = this.api.informe(this.id);

  protected readonly esBorrador = computed(
    () => !!this.reporte.data() && this.reporte.data()?.estado !== 'FINALIZADO',
  );
  protected readonly tardio = computed(() => !!this.informe.data()?.tardio);
  /**
   * El de calibración reemplaza al técnico en un reporte de calibración (2026-12-11): el servidor lo marca con
   * {@code calibracion}, con la misma regla con que decide qué PDF entrega. Mientras el reporte no llega, «Informe»
   * a secas: adelantar «técnico» lo cambiaba a la vista en uno de calibración.
   */
  protected readonly titulo = computed(() => {
    const datos = this.reporte.data();
    if (!datos) {
      return 'Informe';
    }

    return datos.calibracion ? 'Informe de calibración' : 'Informe técnico';
  });
  protected readonly mensajeDeError = computed(() => traducirError(this.pdf.error()));

  /** La dirección local del PDF descargado: la usan el visor y el botón de exportar. */
  protected readonly direccion = computed(() => {
    const informe = this.pdf.data();

    return informe ? URL.createObjectURL(informe.pdf) : null;
  });

  private anterior: string | null = null;

  constructor() {
    // Cada PDF nuevo —el reporte cambió y se recargó— deja libre la memoria del anterior.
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

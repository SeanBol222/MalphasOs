import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  afterNextRender,
  computed,
  inject,
  input,
  output,
  viewChild,
} from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { CdkTrapFocus } from '@angular/cdk/a11y';
import { ReporteApi } from '../../report/reporte-api';
import { QuienRecibe, SupervisorQueRecibe } from '../../report/entrega/quien-recibe';
import { AlcanceDeFirma } from '../../../core/api/tipos';
import { detallesDe, traducirError } from '../../../core/errores/traducir';

/** Un reporte cerrado que la firma va a cubrir, como lo lista la ventana. */
export interface ReporteParaFirmar {
  readonly id: string;
  readonly equipo: string;
  readonly numero: string;
  readonly resultado: string;
}

const TITULO: Readonly<Record<AlcanceDeFirma, string>> = {
  REPORTE: 'Firmar el recibido del reporte',
  AREA: 'Firmar el recibido del área',
  ORDEN: 'Firmar el recibido de la orden',
};

/**
 * La ventana donde quien recibe firma el recibido, desde la ficha de la orden (maquetas «Orden-VentanaFirma»
 * y «Orden-MovilFirma», aprobadas el 2026-12-15): la misma para un reporte, un área o la orden entera (D1).
 * Dice qué reportes cubre la firma, quién recibe —un supervisor del cliente u otra persona (D5)— y el trazo.
 *
 * <p><b>Lo que se firma lo dice la ficha</b>, con la lista de reportes de la orden y no con lo que deje ver
 * el buscador: la ventana recibe la lista ya hecha y la enseña. Solo se firma lo cerrado (D2), y el servidor
 * firma con el alcance todos los del área o de la orden que aún no tengan firma: los mismos de la lista.
 *
 * <p><b>Si otra persona se adelantó</b> —sustituyó, reabrió o firmó alguno mientras tanto— el servidor
 * responde 409 sin firmar ninguno. La ventana lo explica con su motivo, conserva lo escrito y el trazo, y la
 * lista se pone al día sola, porque {@link ReporteApi.firmarRecibido} recarga los reportes.
 */
@Component({
  selector: 'app-ventana-de-firma',
  imports: [CdkTrapFocus, QuienRecibe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 p-1 text-ink md:px-2 md:py-4">
      <div
        class="flex max-h-full w-full max-w-[47.5rem] flex-col self-start border-t-4 border-accent-700 bg-white max-md:h-full"
        role="dialog"
        aria-modal="true"
        aria-labelledby="firma-titulo"
        cdkTrapFocus
        (keydown.escape)="cerrar.emit()"
        data-ventana-de-firma
      >
        <div class="flex items-start justify-between gap-2 py-2 pr-1 pl-2 md:pl-3">
          <div class="min-w-0">
            <p
              class="text-xs font-extrabold tracking-[0.14em] text-accent-700 uppercase"
              data-antetitulo
            >
              {{ antetitulo() }}
            </p>
            <h2
              id="firma-titulo"
              class="mt-0.5 text-[1.375rem] leading-tight font-black max-md:text-xl"
            >
              {{ titulo() }}
            </h2>
          </div>
          <button
            #cerrarBoton
            class="flex h-tactil w-tactil shrink-0 items-center justify-center"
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

        <div class="min-h-0 flex-1 overflow-y-auto px-2 pb-2 md:px-3">
          @if (reportes().length) {
            <p class="mt-0.5" data-cuantos>
              {{ reportes().length === 1 ? 'La firma para' : 'Una sola firma para' }}
              <strong>{{ cuantos() }}</strong
              >:
            </p>
            <ul class="mt-1 border border-neutral-300 text-sm" data-reportes-a-firmar>
              @for (reporte of reportes(); track reporte.id) {
                <li
                  class="flex gap-1.5 border-t border-neutral-200 px-1.5 py-1 first:border-t-0 max-md:flex-col max-md:gap-0"
                >
                  <strong class="flex-1">{{ reporte.equipo }}</strong>
                  <span class="text-neutral-700 tabular-nums">
                    N.º {{ reporte.numero
                    }}<span class="md:hidden"> · {{ reporte.resultado }}</span>
                  </span>
                  <span class="font-bold max-md:hidden">{{ reporte.resultado }}</span>
                </li>
              }
            </ul>
          } @else {
            <p class="mt-1 font-semibold" role="status" data-nada-que-firmar>
              Ya no queda ningún reporte cerrado por firmar aquí.
            </p>
          }

          <app-quien-recibe
            [supervisores]="supervisores()"
            [porDefecto]="supervisorPorDefecto()"
            [desactivado]="firma.isPending()"
          />

          <p class="mt-1.5 text-sm text-neutral-700">
            La firma sale en el informe de cada equipo. Una firma no se cambia.
          </p>

          @if (error(); as fallo) {
            <div class="mt-1.5 border-l-2 border-accent-700 bg-accent-100 p-1.5" role="alert">
              <p class="font-semibold">{{ fallo.mensaje }}</p>
              @if (fallo.motivo) {
                <p class="text-sm" data-motivo>{{ fallo.motivo }}</p>
              }
            </div>
          }
        </div>

        <div
          class="flex justify-end gap-1 px-2 pt-1 pb-2 max-md:border-t max-md:border-neutral-300 max-md:pt-1.5 md:px-3"
        >
          <button
            class="boton-secundario min-h-tactil max-md:flex-1"
            type="button"
            (click)="cerrar.emit()"
          >
            Cancelar
          </button>
          <button
            class="boton-primario min-h-tactil max-md:flex-[2]"
            type="button"
            data-confirmar-firma
            [disabled]="firma.isPending() || !reportes().length"
            (click)="firmar()"
          >
            {{ firma.isPending() ? 'Firmando…' : textoDelBoton() }}
          </button>
        </div>
      </div>
    </div>
  `,
})
export class VentanaDeFirma {
  /** A cuántos reportes va la firma (RF-21): el pedido, los del área o los de la orden. */
  readonly alcance = input.required<AlcanceDeFirma>();
  /** «Orden N.º 5D31F0 · Urgencias»: la ficha queda tapada, y esto dice de qué orden y de qué parte. */
  readonly antetitulo = input('');
  /** Los reportes cerrados sin firma que cubre: los calcula la ficha con la lista de la orden. */
  readonly reportes = input.required<readonly ReporteParaFirmar[]>();
  readonly supervisores = input<readonly SupervisorQueRecibe[]>([]);
  /** El supervisor de la orden, que sale elegido al abrir. */
  readonly supervisorPorDefecto = input<string | null | undefined>(null);

  readonly cerrar = output<void>();
  /** Cuántos reportes firmó el servidor. */
  readonly firmados = output<number>();

  protected readonly firma = inject(ReporteApi).firmarRecibido();

  protected readonly titulo = computed(() => TITULO[this.alcance()]);
  protected readonly cuantos = computed(() =>
    this.reportes().length === 1
      ? '1 reporte cerrado'
      : `${this.reportes().length} reportes cerrados`,
  );
  protected readonly textoDelBoton = computed(() =>
    this.reportes().length === 1
      ? 'Firmar el reporte'
      : `Firmar los ${this.reportes().length} reportes`,
  );

  /**
   * El fallo, con su motivo: en un 409 el servidor dice en el primer detalle cuántos faltan por cerrar o qué
   * reporte ya tenía firma, y eso es lo que hay que leer.
   */
  protected readonly error = computed(() => {
    const fallo = this.firma.error();

    if (!fallo) {
      return null;
    }
    if (fallo instanceof HttpErrorResponse && fallo.status === 409) {
      return {
        mensaje:
          'No se firmó ninguno: otra persona cambió alguno de estos reportes mientras usted firmaba. La lista ya está al día; revísela y vuelva a firmar. Lo escrito y la firma se conservan.',
        motivo: detallesDe(fallo)[0] ?? '',
      };
    }

    return { mensaje: traducirError(fallo), motivo: detallesDe(fallo)[0] ?? '' };
  });

  private readonly quienRecibe = viewChild.required(QuienRecibe);
  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  constructor() {
    afterNextRender(() => this.cerrarBoton().nativeElement.focus());
  }

  protected firmar(): void {
    const quien = this.quienRecibe().leer();
    const primero = this.reportes()[0];

    if (!quien || !primero) {
      return;
    }

    // Con alcance de área u orden, el servidor firma todos los del alcance a partir de uno de ellos.
    this.firma.mutate(
      { id: primero.id, firma: { ...quien, alcance: this.alcance() } },
      { onSuccess: (reportes) => this.firmados.emit(reportes.length) },
    );
  }
}

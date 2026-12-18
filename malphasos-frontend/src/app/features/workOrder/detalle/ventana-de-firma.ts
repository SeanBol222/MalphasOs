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
import { HttpErrorResponse } from '@angular/common/http';
import { CdkTrapFocus } from '@angular/cdk/a11y';
import { ReporteApi } from '../../report/reporte-api';
import { QuienEscrito, QuienRecibe, SupervisorQueRecibe } from '../../report/entrega/quien-recibe';
import { AlcanceDeFirma } from '../../../core/api/tipos';
import { detallesDe, traducirError } from '../../../core/errores/traducir';
import { Icono } from '../../../shared/icono/icono';

/** Un reporte cerrado que la firma va a cubrir, como lo lista la ventana. */
export interface ReporteParaFirmar {
  readonly id: string;
  readonly equipo: string;
  readonly numero: string;
  readonly resultado: string;
  /** Quien recibe tal como se escribió en el reporte antes del 2026-12-15, si se escribió. */
  readonly recibe?: QuienEscrito | null;
}

/**
 * Lo escrito como quien recibe en todos los reportes de la lista, si es lo mismo en todos (R7): la ventana
 * arranca con ello en «Otra persona». Si alguno no lo tiene, o difiere, nada.
 */
export function escritoEnTodos(reportes: readonly ReporteParaFirmar[]): QuienEscrito | null {
  const clave = (r: QuienEscrito | null | undefined) =>
    r?.nombre?.trim()
      ? JSON.stringify([r.nombre.trim(), r.cedula?.trim() ?? '', r.cargo?.trim() ?? ''])
      : '';
  const primera = clave(reportes[0]?.recibe);

  return primera && reportes.every((r) => clave(r.recibe) === primera)
    ? (reportes[0].recibe ?? null)
    : null;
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
  imports: [Icono, CdkTrapFocus, QuienRecibe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 p-1 text-ink md:px-2 md:py-4">
      <div
        class="flex max-h-full w-full max-w-[47.5rem] flex-col self-start border-t-4 border-accent-700 bg-white max-md:h-full"
        role="dialog"
        aria-modal="true"
        aria-labelledby="firma-titulo"
        cdkTrapFocus
        (keydown.escape)="salir()"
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
            [attr.aria-disabled]="ocupada() || null"
            (click)="salir()"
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
            [escrito]="escrito()"
            [desactivado]="ocupada()"
          />

          <p class="mt-1.5 text-sm text-neutral-700">
            La firma sale en el informe de cada equipo. Una firma no se cambia.
          </p>

          @if (porCerrar()) {
            <!-- R4: tras recargar, si algo del alcance volvió a borrador, no se ofrece el mismo 409. -->
            <p
              id="firma-falta-cerrar"
              class="mt-1.5 border-l-2 border-ink bg-neutral-100 p-1.5 text-sm font-semibold"
              data-falta-cerrar
            >
              {{
                porCerrar() === 1
                  ? 'Falta cerrar 1 reporte'
                  : 'Falta cerrar ' + porCerrar() + ' reportes'
              }}
              {{ alcance() === 'AREA' ? 'en esta área' : 'en esta orden' }}: no se puede firmar
              hasta que {{ porCerrar() === 1 ? 'se cierre' : 'se cierren' }}.
            </p>
          }
        </div>

        <!--
          Lo que el servidor rechaza va justo encima del pie, fuera de lo que se desplaza, con un tope de
          alto y su propio desplazamiento: al final de lo que se desplaza no se veía sin bajar (QA,
          2026-12-18), y con muchos detalles no puede sacar el pie de la pantalla.
        -->
        @if (error(); as fallo) {
          <div
            class="max-h-[35dvh] shrink-0 overflow-y-auto border-l-2 border-accent-700 bg-accent-100 px-3 py-1.5"
            role="alert"
            data-error-de-firma
          >
            <p class="font-semibold">{{ fallo.mensaje }}</p>
            @if (fallo.motivo) {
              <p class="text-sm" data-motivo>{{ fallo.motivo }}</p>
            }
          </div>
        }

        <!-- El pie de tinta de todas las ventanas (2026-12-17). -->
        <div class="pie-de-ventana flex justify-end">
          <button
            class="boton-claro min-h-tactil"
            type="button"
            [attr.aria-disabled]="ocupada() || null"
            (click)="salir()"
          >
            <svg icono="x"></svg>
            Cancelar
          </button>
          <button
            class="boton-fuerte min-h-tactil"
            type="button"
            data-confirmar-firma
            [disabled]="ocupada() || !reportes().length || porCerrar() > 0"
            [attr.aria-describedby]="porCerrar() ? 'firma-falta-cerrar' : null"
            (click)="firmar()"
          >
            <svg icono="firmar"></svg>
            {{ ocupada() ? 'Firmando…' : textoDelBoton() }}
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
  /**
   * Cuántos reportes activos de su alcance están sin cerrar, contados por la ficha (R4). Tras un 409 la lista
   * se recarga: si ahora falta cerrar alguno, el botón se apaga y dice por qué.
   */
  readonly porCerrar = input(0);

  readonly cerrar = output<void>();
  /** Cuántos reportes firmó el servidor. */
  readonly firmados = output<number>();

  protected readonly firma = inject(ReporteApi).firmarRecibido();
  /**
   * Si hay una firma en vuelo. Se pone a mano al pulsar, porque el estado de la mutación llega un tic
   * después: un Escape inmediato cerraría la ventana con la petición viva (R6).
   */
  private readonly enVuelo = signal(false);
  protected readonly ocupada = computed(() => this.enVuelo() || this.firma.isPending());

  protected readonly titulo = computed(() => TITULO[this.alcance()]);
  /** Lo escrito como quien recibe, si es lo mismo en todos los reportes de la lista (R7). */
  protected readonly escrito = computed(() => escritoEnTodos(this.reportes()));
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

  /** R6: con la firma en vuelo no se cierra: Escape, la equis y Cancelar esperan a la respuesta. */
  protected salir(): void {
    if (!this.ocupada()) {
      this.cerrar.emit();
    }
  }

  protected firmar(): void {
    const quien = this.quienRecibe().leer();
    const reportes = this.reportes();
    const primero = reportes[0];

    if (!quien || !primero || this.porCerrar() > 0) {
      return;
    }

    // R2: con un área o la orden va la lista exacta de lo que la ventana enseña; el servidor firma esos o
    // ninguno. Con un reporte, solo el de la ruta.
    const alcance = this.alcance();
    this.enVuelo.set(true);
    this.firma.mutate(
      {
        id: primero.id,
        firma: {
          ...quien,
          alcance,
          ...(alcance === 'REPORTE' ? {} : { idsReportes: reportes.map((r) => r.id) }),
        },
      },
      {
        onSuccess: (firmados) => this.firmados.emit(firmados.length),
        onSettled: () => this.enVuelo.set(false),
      },
    );
  }
}

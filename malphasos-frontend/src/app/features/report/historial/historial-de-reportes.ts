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
import { RouterLink } from '@angular/router';
import {
  ETIQUETA_DE_RESULTADO,
  ETIQUETA_DE_TIPO_DE_SERVICIO,
  HojaDeVida,
} from '../../../core/api/tipos';
import { traducirError } from '../../../core/errores/traducir';
import { fechaCorta } from '../../../core/fechas';
import { OrdenApi } from '../../workOrder/orden-api';
import { ReporteApi } from '../reporte-api';

type Estado = 'cerrado' | 'curso' | 'retirado';
type Filtro = 'todos' | Estado;

interface Fila {
  readonly id: string;
  readonly fecha: string;
  readonly dia: string;
  readonly mes: string;
  readonly anio: string;
  readonly estado: Estado;
  readonly sello: string;
  readonly accion: string;
  readonly numero: string;
  readonly numeroOrden: string;
  readonly ingeniero: string;
  readonly servicio: string;
  readonly resultadoClave: string;
  readonly resultado: string;
  readonly lecturas: string;
}

const FILTROS: readonly { valor: Filtro; etiqueta: string }[] = [
  { valor: 'todos', etiqueta: 'Todos' },
  { valor: 'cerrado', etiqueta: 'Cerrados' },
  { valor: 'curso', etiqueta: 'En curso' },
  { valor: 'retirado', etiqueta: 'Retirados' },
];

const SELLO: Readonly<Record<Estado, string>> = {
  cerrado: 'Cerrado',
  curso: 'En curso',
  retirado: 'Retirado',
};

/**
 * Los reportes de servicio de un equipo, en una ventana sobre su hoja de vida (2026-12-05, diseño aprobado
 * por el usuario): un resumen con los conteos y el último servicio, un filtro por estado y la lista agrupada
 * por año.
 *
 * <p>No es el historial de la hoja de vida, que cuenta solo los servicios cerrados: aquí salen también los
 * que están en curso y los retirados, porque retirar un reporte no reescribe lo que pasó. Se distinguen por
 * el borde y el peso, no por colores nuevos: lleno el cerrado, punteado el que está en curso, gris y con la
 * fecha tachada el retirado.
 *
 * <p>La fecha es la del cierre; la de uno en curso, la programada de su orden, que es lo único que se sabe de
 * un trabajo sin terminar. Las consultas nacen con la ventana: la hoja de vida no las paga mientras está
 * cerrada, porque la ficha crea este componente solo al abrirla.
 */
@Component({
  selector: 'app-historial-de-reportes',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div
      class="fixed inset-0 z-50 flex items-start justify-center bg-ink/75 px-2 py-6 text-ink"
      data-ventana-fondo
    >
      <div
        class="flex max-h-full w-full max-w-[60rem] flex-col border-t-4 border-accent-700 bg-white"
        role="dialog"
        aria-modal="true"
        aria-labelledby="historial-titulo"
        (keydown.escape)="cerrar.emit()"
        data-historial
      >
        <div class="flex items-start justify-between gap-2 border-b border-neutral-300 p-3 pb-2">
          <div>
            <p class="text-xs font-bold tracking-[0.14em] text-accent-700 uppercase">
              {{ subtitulo() }}
            </p>
            <h2 id="historial-titulo" class="mt-0.5 text-[1.75rem] leading-tight font-extrabold">
              Historial de reportes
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

        <div class="flex flex-col gap-2.5 overflow-y-auto p-3">
          @if (reportes.isPending()) {
            <p class="text-neutral-700" role="status">Cargando el historial…</p>
          } @else if (reportes.isError()) {
            <div class="border-l-2 border-accent-700 bg-accent-100 p-2" role="alert">
              <p class="font-semibold">{{ mensajeDeError() }}</p>
            </div>
          } @else if (!filas().length) {
            <p class="text-neutral-700" data-sin-reportes>
              Este equipo no tiene reportes todavía. Se le abre uno desde la orden de trabajo en la
              que se interviene.
            </p>
          } @else {
            <dl class="grid grid-cols-2 border border-neutral-300 md:grid-cols-5" data-resumen>
              <div class="bg-ink p-2 text-paper max-md:col-span-2 md:order-last">
                <dt class="text-xs tracking-[0.08em] text-accent-400 uppercase">Último servicio</dt>
                <dd class="mt-0.5 text-xl font-extrabold" data-ultimo>
                  {{ ultimo()?.fecha ?? 'Ninguno cerrado' }}
                </dd>
                @if (ultimo(); as servicio) {
                  <dd class="text-sm text-neutral-400">
                    {{ servicio.servicio || '—' }} · {{ servicio.resultado || 'Sin resultado' }}
                  </dd>
                }
              </div>
              @for (conteo of conteos(); track conteo.etiqueta) {
                <div class="border-neutral-200 p-2 md:border-r">
                  <dt class="text-xs tracking-[0.08em] text-neutral-700 uppercase">
                    {{ conteo.etiqueta }}
                  </dt>
                  <dd class="mt-0.5 text-[2rem] leading-none font-extrabold tabular-nums">
                    {{ conteo.valor }}
                  </dd>
                </div>
              }
            </dl>

            <div
              class="-mx-3 flex gap-1 overflow-x-auto px-3"
              role="group"
              aria-label="Filtrar por estado"
              data-filtros
            >
              @for (opcion of filtros(); track opcion.valor) {
                <button
                  class="min-h-tactil flex-none border px-1.5 font-semibold"
                  [class.border-2]="filtro() === opcion.valor"
                  [class.border-ink]="filtro() === opcion.valor"
                  [class.bg-ink]="filtro() === opcion.valor"
                  [class.text-white]="filtro() === opcion.valor"
                  [class.border-neutral-600]="filtro() !== opcion.valor"
                  type="button"
                  [attr.aria-pressed]="filtro() === opcion.valor"
                  (click)="filtro.set(opcion.valor)"
                >
                  {{ opcion.etiqueta }} · {{ opcion.cuantos }}
                </button>
              }
            </div>

            @for (grupo of porAnio(); track grupo.anio) {
              <section [attr.aria-label]="grupo.anio" data-anio>
                <h3
                  class="border border-neutral-300 bg-neutral-100 px-2 py-1 text-sm font-bold tracking-[0.14em] text-neutral-700"
                >
                  {{ grupo.anio }}
                </h3>
                <ul>
                  @for (fila of grupo.filas; track fila.id) {
                    <li
                      class="grid grid-cols-[4.5rem_minmax(0,1fr)] gap-x-2 gap-y-1 border-x border-b border-neutral-300 p-2 md:grid-cols-[4.5rem_minmax(0,1fr)_11rem_9rem_8rem] md:items-center"
                      [class.border-l-4]="fila.estado !== 'retirado'"
                      [class.border-l-ink]="fila.estado === 'cerrado'"
                      [class.border-dashed]="fila.estado === 'curso'"
                      [class.bg-neutral-100]="fila.estado === 'retirado'"
                      [class.text-neutral-700]="fila.estado === 'retirado'"
                      [attr.data-estado]="fila.estado"
                      data-reporte
                    >
                      <div class="text-center">
                        <p
                          class="text-[2rem] leading-none font-extrabold"
                          [class.line-through]="fila.estado === 'retirado'"
                        >
                          {{ fila.dia }}
                        </p>
                        <p class="text-sm text-neutral-700 uppercase">
                          {{ fila.mes }}
                          @if (fila.estado === 'curso') {
                            · prog.
                          }
                        </p>
                      </div>
                      <div>
                        <p class="font-bold">
                          {{ fila.servicio || 'Servicio' }}
                          <span class="font-normal text-neutral-700">
                            @if (fila.numeroOrden) {
                              · Orden {{ fila.numeroOrden }}
                            }
                            @if (fila.numero && fila.estado === 'cerrado') {
                              · Informe {{ fila.numero }}
                            }
                          </span>
                        </p>
                        @if (fila.ingeniero) {
                          <p class="text-sm text-neutral-700">{{ fila.ingeniero }}</p>
                        }
                      </div>
                      <p
                        class="flex items-center gap-0.5 max-md:col-start-2"
                        [class.font-bold]="fila.estado !== 'retirado'"
                      >
                        @switch (fila.resultadoClave) {
                          @case ('OPERATIVO') {
                            <span
                              class="inline-block h-[0.625rem] w-[0.625rem] flex-none bg-ink"
                              aria-hidden="true"
                            ></span>
                          }
                          @case ('OPERATIVO_CON_RESTRICCIONES') {
                            <span
                              class="inline-block h-[0.625rem] w-[0.625rem] flex-none border-2 border-ink bg-[linear-gradient(135deg,var(--color-ink)_50%,white_50%)]"
                              aria-hidden="true"
                            ></span>
                          }
                          @case ('FUERA_DE_SERVICIO') {
                            <span
                              class="inline-block h-[0.625rem] w-[0.625rem] flex-none border-2 border-accent-700"
                              aria-hidden="true"
                            ></span>
                          }
                        }
                        {{ fila.resultado || 'Sin resultado' }}
                      </p>
                      <p class="text-neutral-700 max-md:col-start-2">{{ fila.lecturas }}</p>
                      <div
                        class="flex items-center justify-between gap-1 max-md:col-start-2 md:flex-col md:items-end"
                      >
                        <span
                          class="px-1 text-sm"
                          [class.border-2]="fila.estado !== 'retirado'"
                          [class.border-ink]="fila.estado !== 'retirado'"
                          [class.border-dashed]="fila.estado === 'curso'"
                          [class.font-bold]="fila.estado !== 'retirado'"
                          [class.border]="fila.estado === 'retirado'"
                          [class.border-neutral-500]="fila.estado === 'retirado'"
                          >{{ fila.sello }}</span
                        >
                        <a
                          class="inline-flex min-h-tactil items-center font-semibold underline"
                          [routerLink]="['/reportes', fila.id]"
                          >{{ fila.accion }} ›</a
                        >
                      </div>
                    </li>
                  }
                </ul>
              </section>
            } @empty {
              <p class="text-neutral-700" data-sin-filtrados>No hay reportes con ese estado.</p>
            }

            <p class="text-sm text-neutral-700">
              Del más reciente al más antiguo. La fecha es la del cierre; la de uno en curso, la
              programada de su orden.
            </p>
          }
        </div>
      </div>
    </div>
  `,
})
export class HistorialDeReportes {
  readonly id = input.required<string>();
  readonly hoja = input.required<HojaDeVida>();
  readonly cerrar = output<void>();

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  protected readonly reportes = inject(ReporteApi).porEquipo(this.id);
  private readonly ordenes = inject(OrdenApi).listar();

  protected readonly filtro = signal<Filtro>('todos');
  protected readonly mensajeDeError = computed(() => traducirError(this.reportes.error()));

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

  protected readonly filas = computed<Fila[]>(() => {
    const ordenes = new Map((this.ordenes.data() ?? []).map((orden) => [orden.id, orden]));

    return (this.reportes.data() ?? [])
      .map((reporte) => {
        const orden = ordenes.get(reporte.idOrdenTrabajo);
        const fecha = reporte.finalizado?.slice(0, 10) ?? orden?.fechaMantenimiento ?? '';
        const estado: Estado = !reporte.estadoActivo
          ? 'retirado'
          : reporte.finalizado
            ? 'cerrado'
            : 'curso';
        const [dia, mes, anio] = fecha ? fechaCorta(fecha).split(' ') : ['—', '', ''];
        const lecturas = reporte.lecturas?.length ?? 0;

        return {
          id: reporte.id!,
          fecha,
          dia,
          mes,
          anio: anio || 'Sin fecha',
          estado,
          sello: SELLO[estado],
          accion: estado === 'cerrado' ? 'Ver informe' : estado === 'curso' ? 'Abrir' : 'Ver',
          numero: reporte.numero ?? '',
          numeroOrden: orden?.numero ?? '',
          ingeniero: orden?.nombreIngeniero ?? '',
          servicio: orden?.tipoServicio ? ETIQUETA_DE_TIPO_DE_SERVICIO[orden.tipoServicio] : '',
          resultadoClave: reporte.resultado ?? '',
          resultado: reporte.resultado ? ETIQUETA_DE_RESULTADO[reporte.resultado] : '',
          lecturas:
            lecturas === 0 ? 'Sin lecturas' : lecturas === 1 ? '1 lectura' : `${lecturas} lecturas`,
        };
      })
      .sort((uno, otro) => (otro.fecha || '').localeCompare(uno.fecha || ''));
  });

  protected readonly conteos = computed(() => {
    const filas = this.filas();
    const de = (estado: Estado) => filas.filter((fila) => fila.estado === estado).length;

    return [
      { etiqueta: 'Reportes', valor: filas.length },
      { etiqueta: 'Cerrados', valor: de('cerrado') },
      { etiqueta: 'En curso', valor: de('curso') },
      { etiqueta: 'Retirados', valor: de('retirado') },
    ];
  });

  protected readonly filtros = computed(() =>
    FILTROS.map((opcion) => ({
      ...opcion,
      cuantos:
        opcion.valor === 'todos'
          ? this.filas().length
          : this.filas().filter((fila) => fila.estado === opcion.valor).length,
    })),
  );

  /** El servicio cerrado más reciente que sigue vigente: el que cuenta la hoja de vida. */
  protected readonly ultimo = computed(() => {
    const fila = this.filas().find((una) => una.estado === 'cerrado');

    return fila ? { ...fila, fecha: fechaCorta(fila.fecha) } : null;
  });

  protected readonly porAnio = computed(() => {
    const filtro = this.filtro();
    const grupos: { anio: string; filas: Fila[] }[] = [];

    for (const fila of this.filas()) {
      if (filtro !== 'todos' && fila.estado !== filtro) {
        continue;
      }
      const grupo = grupos.find((uno) => uno.anio === fila.anio);
      if (grupo) {
        grupo.filas.push(fila);
      } else {
        grupos.push({ anio: fila.anio, filas: [fila] });
      }
    }

    return grupos;
  });

  constructor() {
    // El foco entra en la ventana, en su botón de cerrar: lo primero que hay y lo que más se usa.
    afterNextRender(() => this.cerrarBoton().nativeElement.focus());
  }
}

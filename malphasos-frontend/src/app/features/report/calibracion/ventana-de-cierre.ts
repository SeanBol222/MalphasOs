import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  afterNextRender,
  computed,
  input,
  output,
  viewChild,
} from '@angular/core';
import { CdkTrapFocus } from '@angular/cdk/a11y';
import { Calibracion, ReporteDeServicio } from '../../../core/api/tipos';
import { Icono } from '../../../shared/icono/icono';

/** Lo que el informe imprime del resultado: se guardan tres valores y se imprimen dos. */
const APTITUD: Readonly<Record<string, string>> = {
  OPERATIVO: 'Apto para el servicio',
  OPERATIVO_CON_RESTRICCIONES: 'Apto para el servicio',
  FUERA_DE_SERVICIO: 'No apto para el servicio',
};

/** Cuántos puntos tienen veredicto, cuántos son conformes y cuántos van con «*», contados del servidor. */
export function resumenDeConformidad(calibracion: Calibracion | undefined) {
  const parametros = calibracion?.parametros ?? [];
  let juzgados = 0;
  let conformes = 0;
  let marcados = 0;
  const conMarca = new Set<string>();

  for (const parametro of parametros) {
    for (const prueba of parametro.pruebas ?? []) {
      for (const punto of prueba.puntos ?? []) {
        const resultado = punto.resultado;
        if (!resultado) {
          continue;
        }
        juzgados += 1;
        if (resultado.conforme) {
          conformes += 1;
        }
        if (resultado.conforme && resultado.marcado) {
          marcados += 1;
          conMarca.add((parametro.nombre ?? '').toLowerCase());
        }
      }
    }
  }

  return {
    juzgados,
    conformes,
    noConformes: juzgados - conformes,
    marcados,
    conMarca: [...conMarca],
  };
}

/**
 * Lo que la ventana resume de un reporte que no es de calibración: el protocolo o el texto de lo que se hizo, y
 * la verificación si se midió. Se cuenta de lo guardado, que es lo que se cierra.
 */
export function resumenDelReporte(reporte: ReporteDeServicio | undefined) {
  const pasos = reporte?.pasos ?? [];
  const lecturas = reporte?.lecturas ?? [];
  const patrones = new Set((reporte?.patrones ?? []).map((p) => p.id ?? p.codigoInterno));
  const fuera = lecturas.filter((lectura) => lectura.conforme === false).length;
  const conformes = lecturas.filter((lectura) => lectura.conforme === true).length;

  return {
    pasos: pasos.length,
    marcados: pasos.filter((paso) => paso.estado !== 'PENDIENTE').length,
    hechos: pasos.filter((paso) => paso.estado === 'HECHO').length,
    noAplica: pasos.filter((paso) => paso.estado === 'NO_APLICA').length,
    trabajo: reporte?.procedimientos?.trim() ?? '',
    tomadas: lecturas.length,
    // Una lectura sin tolerancia no tiene veredicto: no cuenta ni como conforme ni como fuera de ella, y
    // contarla como conforme diría «6 de 6 conformes» de algo que nadie juzgó.
    juzgadas: conformes + fuera,
    conformes,
    sinTolerancia: lecturas.length - conformes - fuera,
    fueraDeTolerancia: fuera,
    patrones: patrones.size,
  };
}

/**
 * La ventana que cierra un reporte, de los tres tipos (maqueta «Orden-CerrarReporte», aprobada el 2026-12-15;
 * la de calibración, «Ventana · cerrar y firmar», el 2026-12-11): un resumen de lo que se congela y la
 * confirmación. Hasta el 2026-12-15 el preventivo y el correctivo se confirmaban en el panel oscuro.
 *
 * <p>Tres datos: el resultado, con lo que imprime el informe; el protocolo —pasos marcados, hechos y no
 * aplica— o, sin protocolo, el trabajo realizado o los procedimientos; y la verificación, si se midió:
 * conformes de las que tienen veredicto, y cuántas no tienen tolerancia declarada. Una calibración enseña los suyos: puntos conformes y marcados con «*». Los avisos —una
 * lectura fuera de tolerancia, un punto marcado— se repiten aquí, porque la ficha queda detrás.
 *
 * <p><b>No pide la firma de quien recibe</b> (D3): solo se firma un reporte cerrado, y se firma en la orden
 * —uno, un área o la orden entera—. La ventana lo dice, para que nadie cierre esperando firmar.
 */
@Component({
  selector: 'app-ventana-de-cierre',
  imports: [Icono, CdkTrapFocus],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 px-2 pt-6 pb-2 text-ink md:py-4">
      <div
        class="flex max-h-full w-full max-w-[47.5rem] flex-col self-start border-t-4 border-accent-700 bg-white max-md:h-full"
        role="dialog"
        aria-modal="true"
        aria-labelledby="cierre-titulo"
        cdkTrapFocus
        (keydown.escape)="salir()"
        data-ventana-de-cierre
      >
        <div class="flex items-start justify-between gap-2 py-2 pr-1 pl-3">
          <div>
            <p class="text-xs font-bold tracking-[0.14em] text-accent-700 uppercase">
              {{ antetitulo() }}
            </p>
            <h2 id="cierre-titulo" class="mt-0.5 text-[1.375rem] leading-tight font-black">
              {{ esCalibracion() ? 'Cerrar la calibración' : 'Cerrar el reporte' }}
            </h2>
          </div>
          <button
            #cerrarBoton
            class="flex h-tactil w-tactil shrink-0 items-center justify-center focus-visible:outline-2 focus-visible:outline-accent"
            type="button"
            aria-label="Cerrar"
            data-cerrar
            [attr.aria-disabled]="enviando() || null"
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

        <div class="min-h-0 flex-1 overflow-y-auto px-3 pb-3">
          @if (esCalibracion()) {
            <dl class="grid border border-neutral-300 md:grid-cols-3" data-resumen-del-cierre>
              <div class="border-neutral-300 px-2 py-1.5 max-md:border-b md:border-r">
                <dt class="text-xs text-neutral-700">Resultado</dt>
                <dd class="text-lg font-black">{{ etiquetaDelResultado() }}</dd>
                <dd class="text-xs text-neutral-700">El informe imprime «{{ aptitud() }}»</dd>
              </div>
              <div class="border-neutral-300 px-2 py-1.5 max-md:border-b md:border-r">
                <dt class="text-xs text-neutral-700">Puntos conformes</dt>
                <dd class="text-lg font-black" data-conformes>
                  {{ resumen().conformes }} de {{ resumen().juzgados }}
                </dd>
              </div>
              <div class="px-2 py-1.5">
                <dt class="text-xs text-neutral-700">Marcados con *</dt>
                <dd class="text-lg font-black" data-marcados>
                  {{ resumen().marcados }}
                  @if (resumen().conMarca.length) {
                    · {{ resumen().conMarca.join(', ') }}
                  }
                </dd>
              </div>
            </dl>
            @if (resumen().marcados) {
              <p
                class="mt-1.5 border-l-2 border-accent-700 bg-accent-100 p-1.5 text-sm"
                data-aviso-marcados
              >
                {{
                  resumen().marcados === 1
                    ? 'Un punto es conforme, pero su error más la incertidumbre pasa del EMP. El informe lo marca con *.'
                    : resumen().marcados +
                      ' puntos son conformes, pero su error más la incertidumbre pasa del EMP. El informe los marca con *.'
                }}
              </p>
            }
          } @else {
            <dl
              class="grid divide-neutral-300 border border-neutral-300 max-md:divide-y md:divide-x"
              [class]="delReporte().tomadas ? 'md:grid-cols-3' : 'md:grid-cols-2'"
              data-resumen-del-cierre
            >
              <div class="px-2 py-1.5">
                <dt class="text-xs text-neutral-700">Resultado</dt>
                <dd class="text-lg font-black">{{ etiquetaDelResultado() }}</dd>
                <dd class="text-xs text-neutral-700">El informe imprime «{{ aptitud() }}»</dd>
              </div>
              @if (delReporte().pasos) {
                <div class="px-2 py-1.5" data-protocolo>
                  <dt class="text-xs text-neutral-700">Protocolo</dt>
                  <dd class="text-lg font-black">
                    {{ delReporte().marcados }} de {{ delReporte().pasos }} pasos
                  </dd>
                  <dd class="text-xs text-neutral-700">
                    {{ delReporte().hechos }} {{ delReporte().hechos === 1 ? 'hecho' : 'hechos' }} ·
                    {{ delReporte().noAplica }} no aplica
                  </dd>
                </div>
              } @else {
                <div class="min-w-0 px-2 py-1.5" data-trabajo>
                  <dt class="text-xs text-neutral-700">
                    {{ esCorrectivo() ? 'Trabajo realizado' : 'Procedimientos' }}
                  </dt>
                  <dd class="line-clamp-3 text-sm font-semibold">{{ delReporte().trabajo }}</dd>
                </div>
              }
              @if (delReporte().tomadas) {
                <div class="px-2 py-1.5" data-verificacion>
                  <dt class="text-xs text-neutral-700">Verificación</dt>
                  <dd class="text-lg font-black" data-conformes>
                    @if (delReporte().juzgadas) {
                      {{ delReporte().conformes }} de {{ delReporte().juzgadas }} conformes
                    } @else {
                      {{
                        delReporte().tomadas === 1
                          ? '1 lectura'
                          : delReporte().tomadas + ' lecturas'
                      }}
                    }
                  </dd>
                  @if (delReporte().juzgadas && delReporte().sinTolerancia) {
                    <dd class="text-xs text-neutral-700" data-sin-tolerancia>
                      {{ delReporte().sinTolerancia }} sin tolerancia declarada
                    </dd>
                  }
                  @if (delReporte().patrones) {
                    <dd class="text-xs text-neutral-700">
                      Contra
                      {{
                        delReporte().patrones === 1
                          ? '1 patrón vigente'
                          : delReporte().patrones + ' patrones vigentes'
                      }}
                    </dd>
                  }
                </div>
              }
            </dl>
            @if (delReporte().fueraDeTolerancia) {
              <p
                class="mt-1.5 border-l-2 border-accent-700 bg-accent-100 p-1.5 text-sm"
                data-aviso-fuera-de-tolerancia
              >
                {{
                  delReporte().fueraDeTolerancia === 1
                    ? 'Una lectura quedó fuera de tolerancia.'
                    : delReporte().fueraDeTolerancia + ' lecturas quedaron fuera de tolerancia.'
                }}
                El informe las imprime como no conformes.
              </p>
            }
          }

          <p class="mt-2 text-sm text-neutral-700">
            @if (esCalibracion()) {
              Al cerrar, el informe se congela con las lecturas, el patrón y su certificado de hoy,
              y se genera el PDF. Ya no se podrá editar: para corregirlo se sustituye por otro.
            } @else {
              Al cerrar, el informe se congela con lo guardado, se genera el PDF y la intervención
              entra en la hoja de vida del equipo. Ya no se podrá editar: para corregirlo se
              sustituye por otro.
            }
          </p>
          <p
            class="mt-1.5 border-l-2 border-ink bg-neutral-100 p-1.5 text-sm"
            data-firma-en-la-orden
          >
            La firma de quien recibe se pide después, en la orden: de este reporte, de toda el área
            o de toda la orden.
          </p>
        </div>

        <!--
          Lo que el servidor rechaza va justo encima del pie, fuera de lo que se desplaza: con una
          calibración larga, en un teléfono, al final de lo que se desplaza nadie lo vería al pulsar
          «Cerrar» (revisión de código, 2026-12-18).
        -->
        @if (error()) {
          <div
            class="max-h-[35dvh] shrink-0 overflow-y-auto border-l-2 border-accent-700 bg-accent-100 px-3 py-1.5"
            role="alert"
            data-error-del-cierre
          >
            <p class="font-semibold">{{ error() }}</p>
            @for (detalle of detalles(); track detalle) {
              <p class="text-sm">{{ detalle }}</p>
            }
          </div>
        }

        <!-- El pie de tinta de todas las ventanas (2026-12-17), fuera de lo que se desplaza. -->
        <div class="pie-de-ventana flex flex-wrap justify-end">
          <button
            class="boton-claro min-h-tactil"
            type="button"
            [attr.aria-disabled]="enviando() || null"
            (click)="salir()"
          >
            <svg icono="x"></svg>
            Volver a revisar
          </button>
          <button
            class="boton-fuerte min-h-tactil"
            type="button"
            data-confirmar-cierre
            [disabled]="enviando()"
            (click)="confirmar.emit()"
          >
            <svg icono="candado"></svg>
            {{
              enviando()
                ? 'Cerrando…'
                : esCalibracion()
                  ? 'Cerrar la calibración'
                  : 'Cerrar el reporte'
            }}
          </button>
        </div>
      </div>
    </div>
  `,
})
export class VentanaDeCierre {
  /** Una calibración enseña sus puntos; los otros dos tipos, el protocolo o el trabajo y la verificación. */
  readonly esCalibracion = input(false);
  readonly calibracion = input<Calibracion | undefined>(undefined);
  /** El reporte tal como está guardado: de él sale el resumen de un preventivo o un correctivo. */
  readonly reporte = input<ReporteDeServicio | undefined>(undefined);
  /** Sin protocolo, un correctivo cuenta el «trabajo realizado»; los demás, los procedimientos. */
  readonly esCorrectivo = input(false);
  readonly antetitulo = input('');
  readonly resultado = input<string | undefined>(undefined);
  readonly etiquetaDelResultado = input('');
  readonly enviando = input(false);
  /** Por qué no se pudo cerrar, si el servidor lo rechazó: la ficha queda detrás y no se ve. */
  readonly error = input<string | null>(null);
  readonly detalles = input<readonly string[]>([]);
  readonly cerrar = output<void>();
  readonly confirmar = output<void>();

  protected readonly resumen = computed(() => resumenDeConformidad(this.calibracion()));
  protected readonly delReporte = computed(() => resumenDelReporte(this.reporte()));
  protected readonly aptitud = computed(() => APTITUD[this.resultado() ?? ''] ?? '');

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  constructor() {
    afterNextRender(() => this.cerrarBoton().nativeElement.focus());
  }

  /** Con el cierre en vuelo no se sale: Escape, la equis y «Volver a revisar» esperan a la respuesta (R6). */
  protected salir(): void {
    if (!this.enviando()) {
      this.cerrar.emit();
    }
  }
}

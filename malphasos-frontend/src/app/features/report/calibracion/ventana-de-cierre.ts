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
import { Calibracion } from '../../../core/api/tipos';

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
 * La ventana que cierra una calibración (maqueta «Ventana · cerrar y firmar», aprobada el 2026-12-11): lo que
 * se va a firmar —el resultado, cuántos puntos son conformes y cuántos van con «*»—, quién recibe y su firma,
 * y la confirmación.
 *
 * <p><b>Quién recibe y su firma son la pieza de siempre</b>, proyectada aquí: firmar sigue siendo su propio
 * botón, porque se puede firmar antes o después de cerrar —muchas veces el equipo se entrega después— y una
 * firma no se deshace. Lo que esta ventana añade es decir qué se congela antes de congelarlo, y avisar si
 * todavía no ha firmado nadie.
 */
@Component({
  selector: 'app-ventana-de-cierre',
  imports: [CdkTrapFocus],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 px-2 pt-6 pb-2 text-ink md:py-4">
      <div
        class="flex max-h-full w-full max-w-[47.5rem] flex-col self-start border-t-4 border-accent-700 bg-white max-md:h-full"
        role="dialog"
        aria-modal="true"
        aria-labelledby="cierre-titulo"
        cdkTrapFocus
        (keydown.escape)="cerrar.emit()"
        data-ventana-de-cierre
      >
        <div class="flex items-start justify-between gap-2 py-2 pr-1 pl-3">
          <div>
            <p class="text-xs font-bold tracking-[0.14em] text-accent-700 uppercase">
              {{ antetitulo() }}
            </p>
            <h2 id="cierre-titulo" class="mt-0.5 text-[1.375rem] leading-tight font-black">
              Cerrar la calibración
            </h2>
          </div>
          <button
            #cerrarBoton
            class="flex h-tactil w-tactil shrink-0 items-center justify-center focus-visible:outline-2 focus-visible:outline-accent"
            type="button"
            aria-label="Cerrar"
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

        <div class="min-h-0 flex-1 overflow-y-auto px-3 pb-3">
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
                  ? 'Un punto es conforme, pero su error más la incertidumbre pasa del EMP.'
                  : resumen().marcados +
                    ' puntos son conformes, pero su error más la incertidumbre pasa del EMP.'
              }}
              El informe los marca con *.
            </p>
          }

          <ng-content />

          @if (!firmado()) {
            <p
              id="cierre-sin-firma"
              class="mt-2 border-l-2 border-accent-700 bg-accent-100 p-1.5 text-sm font-semibold"
              data-aviso-sin-firma
            >
              Quien recibe todavía no ha firmado, y cerrar no firma por él. Si recibe ahora, que
              firme arriba antes de cerrar; si no, puede firmar después desde la ficha del reporte.
            </p>
          }

          @if (error()) {
            <div class="mt-2 border-l-2 border-accent-700 bg-accent-100 p-1.5" role="alert">
              <p class="font-semibold">{{ error() }}</p>
              @for (detalle of detalles(); track detalle) {
                <p class="text-sm">{{ detalle }}</p>
              }
            </div>
          }

          <p class="mt-2 text-sm text-neutral-700">
            Al cerrar, el informe se congela con las lecturas, el patrón y su certificado de hoy, y
            se genera el PDF. Ya no se podrá editar: para corregirlo se sustituye por otro.
          </p>
          <div class="mt-2 flex flex-wrap justify-end gap-1">
            <button class="boton-secundario min-h-tactil" type="button" (click)="cerrar.emit()">
              Volver a revisar
            </button>
            <button
              class="boton-primario min-h-tactil"
              type="button"
              data-confirmar-cierre
              [disabled]="enviando()"
              [attr.aria-describedby]="firmado() ? null : 'cierre-sin-firma'"
              (click)="confirmar.emit()"
            >
              {{ enviando() ? 'Cerrando…' : 'Cerrar la calibración' }}
            </button>
          </div>
        </div>
      </div>
    </div>
  `,
})
export class VentanaDeCierre {
  readonly calibracion = input<Calibracion | undefined>(undefined);
  readonly antetitulo = input('');
  readonly resultado = input<string | undefined>(undefined);
  readonly etiquetaDelResultado = input('');
  readonly enviando = input(false);
  /** Por qué no se pudo cerrar, si el servidor lo rechazó: la ficha queda detrás y no se ve. */
  readonly error = input<string | null>(null);
  readonly detalles = input<readonly string[]>([]);
  /**
   * Si quien recibe ya firmó. Firmar y cerrar son dos operaciones —se firma antes o después, y muchas veces el
   * equipo se entrega otro día— (decidido por el usuario el 2026-12-11), así que la ventana avisa cuando falta
   * la firma: que nadie cierre creyendo que con eso también firmó.
   */
  readonly firmado = input(false);
  readonly cerrar = output<void>();
  readonly confirmar = output<void>();

  protected readonly resumen = computed(() => resumenDeConformidad(this.calibracion()));
  protected readonly aptitud = computed(() => APTITUD[this.resultado() ?? ''] ?? '');

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  constructor() {
    afterNextRender(() => this.cerrarBoton().nativeElement.focus());
  }
}

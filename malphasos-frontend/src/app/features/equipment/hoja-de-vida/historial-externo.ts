import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { NuevaIntervencionExterna } from '../../../core/api/tipos';
import { traducirError } from '../../../core/errores/traducir';
import { fechaCorta, fechaIso, HOY } from '../../../core/fechas';
import { EquipoApi } from '../equipo-api';

const TIPOS = [
  { valor: 'PREVENTIVO', etiqueta: 'Preventivo' },
  { valor: 'CORRECTIVO', etiqueta: 'Correctivo' },
  { valor: 'CALIBRACION', etiqueta: 'Calibración' },
  { valor: 'VERIFICACION_METROLOGICA', etiqueta: 'Verificación metrológica' },
  { valor: 'OTRO', etiqueta: 'Otro' },
] as const;

const RESULTADOS = [
  { valor: '', etiqueta: 'No se sabe' },
  { valor: 'OPERATIVO', etiqueta: 'Operativo' },
  { valor: 'OPERATIVO_CON_RESTRICCIONES', etiqueta: 'Con restricciones' },
  { valor: 'FUERA_DE_SERVICIO', etiqueta: 'Fuera de servicio' },
] as const;

const ETIQUETA_DE_TIPO: Record<string, string> = Object.fromEntries(
  TIPOS.map((t) => [t.valor, t.etiqueta]),
);
const ETIQUETA_DE_RESULTADO: Record<string, string> = Object.fromEntries(
  RESULTADOS.map((r) => [r.valor, r.etiqueta]),
);

/**
 * Lo que otras empresas le hicieron al equipo (V61, 2026-11-23): un mantenimiento, una calibración u otra
 * cosa que no hizo esta empresa. Entra en el historial de la hoja de vida por su fecha, y cuenta para el
 * último servicio.
 *
 * <p>Decidido por el usuario: <b>rápido de meter</b> —cuándo, qué tipo, qué se hizo y qué empresa—, con el
 * resultado y el certificado opcionales, sin adjunto. Lo anotan ingenieros, administradores y el supervisor
 * del cliente, que a veces es quien contrata la calibración; el servidor limita al supervisor a sus equipos.
 * Una mal anotada se retira y se anota otra: no se edita.
 *
 * <p>Desde el 2026-12-05 vive en la columna oscura de la ficha de la hoja de vida: el tipo es una lista que se
 * despliega y el estado en que quedó el equipo, una cuadrícula de dos por dos.
 */
@Component({
  selector: 'app-historial-externo',
  // En un teléfono, sin caja propia: lo que despliega pasa a la columna, sin el hueco del título oculto.
  host: { class: 'max-md:contents' },
  imports: [ReactiveFormsModule],
  template: `
    <section
      class="border-t border-neutral-800 pt-2.5 max-md:contents"
      aria-labelledby="hv-externas"
      data-historial-externo
    >
      <!-- En un teléfono se abre desde la fila de la ficha (2026-12-05): aquí solo lo que despliega. -->
      <h3
        id="hv-externas"
        class="text-xs font-bold tracking-[0.14em] text-accent-400 uppercase max-md:sr-only"
      >
        Historia adicional
      </h3>
      <p class="mt-1 text-sm text-neutral-300 max-md:hidden">
        Mantenimientos, calibraciones y demás que no hizo esta empresa. Entran en el historial de la
        hoja de vida por su fecha.
      </p>

      @if (!abierto()) {
        <button
          class="mt-1.5 flex min-h-tactil w-full items-center justify-center gap-1 border border-paper font-semibold max-md:hidden focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent"
          type="button"
          data-anadir
          (click)="abrir()"
        >
          <svg
            width="18"
            height="18"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            stroke-width="2"
            aria-hidden="true"
          >
            <path d="M12 5v14M5 12h14" />
          </svg>
          Agregar al historial
        </button>
      }

      @if (abierto()) {
        <form
          class="mt-2 flex flex-col gap-2 border border-neutral-600 bg-brand-black p-2 max-md:mt-0"
          [formGroup]="formulario"
          (ngSubmit)="guardar()"
        >
          <p class="text-sm text-neutral-400">Los campos con * son obligatorios.</p>

          <div class="flex flex-col gap-0.5">
            <label class="font-semibold" for="externa-fecha">Fecha en que se hizo *</label>
            <input
              id="externa-fecha"
              [class]="campo"
              type="date"
              aria-required="true"
              [max]="hoy()"
              formControlName="realizada"
            />
          </div>

          <div class="flex flex-col gap-0.5">
            <label class="font-semibold" for="externa-tipo">Tipo de servicio *</label>
            <select
              id="externa-tipo"
              [class]="campo"
              aria-required="true"
              formControlName="tipoServicio"
            >
              <option value="">Elija el tipo…</option>
              @for (tipo of TIPOS; track tipo.valor) {
                <option [value]="tipo.valor">{{ tipo.etiqueta }}</option>
              }
            </select>
          </div>

          <!-- Con «Otro», qué fue: una inspección, una actualización de software (V66, 2026-12-05). -->
          @if (esOtro()) {
            <div class="flex flex-col gap-0.5">
              <label class="font-semibold" for="externa-otro">¿Qué tipo de servicio? *</label>
              <input
                id="externa-otro"
                [class]="campo"
                maxlength="80"
                aria-required="true"
                placeholder="Por ejemplo: prueba de seguridad eléctrica"
                formControlName="tipoOtro"
              />
            </div>
          }

          <div class="flex flex-col gap-0.5">
            <label class="font-semibold" for="externa-descripcion">Qué se hizo *</label>
            <textarea
              id="externa-descripcion"
              [class]="campo + ' py-1'"
              rows="3"
              maxlength="500"
              aria-required="true"
              formControlName="descripcion"
            ></textarea>
          </div>

          <div class="flex flex-col gap-0.5">
            <label class="font-semibold" for="externa-empresa">Empresa que lo hizo *</label>
            <input
              id="externa-empresa"
              [class]="campo"
              maxlength="120"
              aria-required="true"
              formControlName="empresa"
            />
          </div>

          <fieldset>
            <legend class="font-semibold">Estado operativo del equipo</legend>
            <div class="mt-0.5 grid grid-cols-2 gap-1">
              @for (resultado of RESULTADOS; track resultado.valor) {
                <label [class]="recuadro">
                  <input
                    class="sr-only"
                    type="radio"
                    formControlName="resultado"
                    [value]="resultado.valor"
                  />
                  {{ resultado.etiqueta }}
                </label>
              }
            </div>
          </fieldset>

          <div class="flex flex-col gap-0.5">
            <label class="font-semibold" for="externa-documento"
              >N.º del certificado o informe</label
            >
            <input
              id="externa-documento"
              [class]="campo"
              maxlength="80"
              formControlName="documento"
            />
          </div>

          @if (intentado() && falta()) {
            <p class="font-semibold text-accent-400" role="alert">{{ falta() }}</p>
          }
          @if (anotar.error(); as fallo) {
            <p class="border-l-2 border-accent bg-ink p-1.5" role="alert">
              {{ mensaje(fallo) }}
            </p>
          }

          <div class="grid grid-cols-2 gap-1">
            <button
              class="min-h-tactil bg-accent-700 font-bold text-white hover:bg-accent-800 disabled:bg-neutral-700"
              type="submit"
              [disabled]="anotar.isPending()"
            >
              {{ anotar.isPending() ? 'Guardando…' : 'Guardar' }}
            </button>
            <button
              class="min-h-tactil border border-paper font-semibold"
              type="button"
              (click)="cerrar()"
            >
              Cancelar
            </button>
          </div>
        </form>
      }

      @if (externas.data(); as lista) {
        @if (lista.length) {
          <ul class="mt-2 border-t border-neutral-800 max-md:mt-0">
            @for (externa of lista; track externa.id) {
              <li
                class="flex items-start gap-1.5 border-b border-neutral-800 py-1.5"
                [attr.data-externa]="externa.id"
              >
                <div class="min-w-0 flex-1">
                  <p class="text-sm font-bold">
                    {{ fecha(externa.realizada) }} ·
                    {{ externa.tipoOtro ?? tipo(externa.tipoServicio) }} ·
                    {{ externa.empresa }}
                  </p>
                  <p class="text-sm">{{ externa.descripcion }}</p>
                  <p class="text-sm text-neutral-400">
                    {{ resultado(externa.resultado) }}
                    @if (externa.documento) {
                      · {{ externa.documento }}
                    }
                  </p>
                </div>
                <div class="flex flex-wrap justify-end gap-1">
                  @if (porRetirar() === externa.id) {
                    <button
                      class="min-h-tactil bg-accent-700 px-1.5 text-sm font-bold text-white"
                      type="button"
                      [disabled]="retirar.isPending()"
                      (click)="confirmarRetiro(externa.id!)"
                    >
                      Retirar
                    </button>
                    <button
                      class="min-h-tactil border border-paper px-1.5 text-sm"
                      type="button"
                      (click)="porRetirar.set(null)"
                    >
                      Cancelar
                    </button>
                  } @else {
                    <button
                      class="min-h-tactil px-1 text-sm underline"
                      type="button"
                      [attr.aria-label]="'Retirar la de ' + fecha(externa.realizada)"
                      (click)="porRetirar.set(externa.id!)"
                    >
                      Retirar
                    </button>
                  }
                </div>
              </li>
            }
          </ul>
        } @else if (!abierto()) {
          <p class="mt-1.5 text-sm text-neutral-400 max-md:mt-0" data-sin-externas>
            No hay nada anotado de otras empresas.
          </p>
        }
      }
      @if (retirar.error(); as fallo) {
        <p class="mt-1.5 border-l-2 border-accent bg-brand-black p-1.5 max-md:mt-0" role="alert">
          {{ mensaje(fallo) }}
        </p>
      }
    </section>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class HistorialExterno {
  readonly id = input.required<string>();

  protected readonly TIPOS = TIPOS;
  protected readonly RESULTADOS = RESULTADOS;
  /**
   * Un recuadro entero que se pone en papel al elegirlo, sin el circulito: el del reporte, en la columna
   * oscura de la hoja de vida (2026-12-05). Los cuatro forman una cuadrícula de dos por dos.
   */
  protected readonly recuadro =
    'flex min-h-tactil cursor-pointer items-center justify-center border border-paper px-1 text-center text-sm font-medium has-[:checked]:bg-paper has-[:checked]:font-extrabold has-[:checked]:text-ink has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-accent';

  /** Un campo sobre la tinta: la fecha y la lista se pintan oscuras con {@code color-scheme}. */
  protected readonly campo =
    'min-h-tactil w-full border border-neutral-500 bg-ink px-1 text-paper [color-scheme:dark] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent';

  private readonly api = inject(EquipoApi);
  private readonly ahora = inject(HOY);
  private readonly fb = inject(FormBuilder);

  protected readonly externas = this.api.intervencionesExternas(this.id, signal(true));
  protected readonly anotar = this.api.anotarIntervencionExterna();
  protected readonly retirar = this.api.retirarIntervencionExterna();

  /** Pública: la fila de la ficha la lee para decir si el formulario está desplegado. */
  readonly abierto = signal(false);
  protected readonly intentado = signal(false);
  protected readonly porRetirar = signal<string | null>(null);
  protected readonly hoy = computed(() => fechaIso(this.ahora()));

  protected readonly formulario = this.fb.nonNullable.group({
    realizada: ['', Validators.required],
    tipoServicio: ['', Validators.required],
    tipoOtro: ['', Validators.maxLength(80)],
    descripcion: ['', [Validators.required, Validators.maxLength(500)]],
    empresa: ['', [Validators.required, Validators.maxLength(120)]],
    resultado: [''],
    documento: ['', Validators.maxLength(80)],
  });
  private readonly valores = toSignal(this.formulario.valueChanges, {
    initialValue: this.formulario.getRawValue(),
  });

  /** Si se eligió «Otro»: entonces se pide qué fue. */
  protected readonly esOtro = computed(() => this.valores().tipoServicio === 'OTRO');

  /** Lo primero que falta, dicho como se pide. */
  protected readonly falta = computed(() => {
    const v = this.valores();
    if (!v.realizada) {
      return 'Falta la fecha en que se hizo.';
    }
    if (v.realizada > this.hoy()) {
      return 'La fecha no puede ser futura.';
    }
    if (!v.tipoServicio) {
      return 'Elija el tipo de servicio.';
    }
    if (v.tipoServicio === 'OTRO' && !v.tipoOtro?.trim()) {
      return 'Falta qué tipo de servicio fue.';
    }
    if (!v.descripcion?.trim()) {
      return 'Falta qué se hizo.';
    }
    if (!v.empresa?.trim()) {
      return 'Falta la empresa que lo hizo.';
    }
    return '';
  });

  /** Pública: en un teléfono la abre el botón «Historia» de la fila de la ficha (2026-12-05). */
  abrir(): void {
    this.formulario.reset({
      realizada: this.hoy(),
      tipoServicio: '',
      tipoOtro: '',
      descripcion: '',
      empresa: '',
      resultado: '',
      documento: '',
    });
    this.intentado.set(false);
    this.anotar.reset();
    this.abierto.set(true);
  }

  /** El botón «Historia» de la fila de la ficha abre el formulario, y si ya está abierto lo cierra. */
  alternar(): void {
    if (this.abierto()) {
      this.cerrar();
    } else {
      this.abrir();
    }
  }

  protected cerrar(): void {
    this.abierto.set(false);
  }

  protected guardar(): void {
    this.intentado.set(true);
    if (this.formulario.invalid || this.falta()) {
      return;
    }
    const v = this.formulario.getRawValue();
    const intervencion: NuevaIntervencionExterna = {
      realizada: v.realizada,
      tipoServicio: v.tipoServicio,
      // Solo con «Otro»: el servidor rechaza qué fue en los demás tipos.
      tipoOtro: v.tipoServicio === 'OTRO' ? v.tipoOtro.trim() : undefined,
      descripcion: v.descripcion.trim(),
      empresa: v.empresa.trim(),
      resultado: v.resultado || undefined,
      documento: v.documento.trim() || undefined,
    };
    this.anotar.mutate({ id: this.id(), intervencion }, { onSuccess: () => this.cerrar() });
  }

  protected confirmarRetiro(idIntervencion: string): void {
    this.retirar.mutate(
      { id: this.id(), idIntervencion },
      { onSuccess: () => this.porRetirar.set(null) },
    );
  }

  protected fecha(iso: string | undefined): string {
    return fechaCorta(iso);
  }

  protected tipo(valor: string | undefined): string {
    return ETIQUETA_DE_TIPO[valor ?? ''] ?? valor ?? '';
  }

  protected resultado(valor: string | null | undefined): string {
    return valor ? ETIQUETA_DE_RESULTADO[valor] : 'Resultado no anotado';
  }

  protected mensaje(fallo: unknown): string {
    return traducirError(fallo);
  }
}

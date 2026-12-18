import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import {
  AbstractControl,
  FormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { toSignal } from '@angular/core/rxjs-interop';
import { map } from 'rxjs';
import { CambioDeEquipoDeCliente, HojaDeVida } from '../../../core/api/tipos';
import { traducirError } from '../../../core/errores/traducir';
import { HOY, fechaIso } from '../../../core/fechas';
import { cascadaDeModelo } from '../cascada-de-modelo';
import { EquipoApi } from '../equipo-api';

/** Como el servidor: la serie que se pone al registrar sin ella empieza así, y nadie más la escribe. */
const PREFIJO_PROVISIONAL = 'p:';

function esProvisional(serie: string | undefined): boolean {
  return !!serie && serie.toLowerCase().startsWith(PREFIJO_PROVISIONAL);
}

/**
 * Corrige los datos de un equipo del cliente desde su hoja de vida (2026-12-05, diseño aprobado por el
 * usuario): la placa de inventario, el proveedor y la fecha y el valor de compra, y la serie real de uno que
 * se registró con la provisional.
 *
 * <p>Lo que dice qué máquina es —marca, modelo, serie real y UUID— <b>se corrige solo mientras nada cite al
 * equipo</b> (2026-12-05, decidido por el usuario): ningún reporte, ninguna foto, ninguna intervención de la
 * historia adicional, ni retirada. La ventana lo pregunta al servidor al abrirse, y no antes: la hoja de vida
 * no paga esa consulta. Si se puede, tipo, marca y modelo se eligen como en el alta y la serie se escribe;
 * vacía, queda la provisional. Si no, se muestra con un candado y lo que la bloquea.
 *
 * <p><b>El servidor no borra todo lo que se deja vacío</b>: la placa y el proveedor sí se vacían, pero la fecha
 * y el valor de compra, una vez anotados, se corrigen y no se borran. La ventana lo dice en cada campo y no
 * deja guardar uno de esos dos vacío, para no dar a entender que se borró.
 *
 * <p>Es una ventana sobre la ficha, sin el elemento {@code dialog} nativo: el corredor de pruebas no tiene
 * {@code showModal}. Escape la cierra y el foco vuelve al botón que la abrió.
 */
@Component({
  selector: 'app-editar-datos-del-equipo',
  // En un teléfono su botón se oculta y la abre la fila de la ficha: sin caja, no deja hueco.
  host: { class: 'max-md:contents' },
  imports: [ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <button
      #abridor
      class="flex min-h-tactil w-full items-center justify-center gap-1 border-2 border-accent-400 font-bold text-paper hover:bg-neutral-900 max-md:hidden focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent"
      type="button"
      data-editar-equipo
      (click)="abrir()"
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
        <path d="M4 20h4L19 9l-4-4L4 16z" />
        <path d="M13.5 6.5l4 4" />
      </svg>
      Editar datos del equipo
    </button>

    @if (abierto()) {
      <div
        class="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-ink/75 px-2 py-6 text-ink"
        data-ventana-fondo
      >
        <div
          class="w-full max-w-[40rem] border-t-4 border-accent-700 bg-white"
          role="dialog"
          aria-modal="true"
          aria-labelledby="editar-equipo-titulo"
          (keydown.escape)="cerrar()"
          data-ventana
        >
          <div class="flex items-start justify-between gap-2 border-b border-neutral-300 p-3 pb-2">
            <div>
              <p class="text-xs font-bold tracking-[0.14em] text-accent-700 uppercase">
                {{ subtitulo() }}
              </p>
              <h2
                id="editar-equipo-titulo"
                class="mt-0.5 text-[1.75rem] leading-tight font-extrabold"
              >
                Editar datos del equipo
              </h2>
            </div>
            <button
              class="flex h-tactil w-tactil shrink-0 items-center justify-center focus-visible:outline-2 focus-visible:outline-accent"
              type="button"
              aria-label="Cerrar"
              data-cerrar
              (click)="cerrar()"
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

          <form [formGroup]="formulario" (ngSubmit)="guardar()" novalidate>
            <div class="flex flex-col gap-2.5 p-3">
              @if (uso.isPending()) {
                <div
                  class="border border-neutral-200 bg-neutral-100 p-2"
                  role="status"
                  data-comprobando
                >
                  <p class="text-xs font-bold tracking-[0.08em] uppercase text-neutral-700">
                    Identificación del equipo
                  </p>
                  <p class="mt-0.5 text-sm text-neutral-700">Comprobando si se puede corregir…</p>
                </div>
              } @else if (corregible()) {
                <div class="flex flex-col gap-2 border-2 border-ink p-2" data-corregible>
                  <div>
                    <p class="text-xs font-bold tracking-[0.08em] uppercase">
                      Identificación del equipo · corregir
                    </p>
                    <p class="mt-0.5 text-sm text-neutral-700">
                      Este equipo todavía no tiene reportes, foto ni historia adicional: nada lo
                      cita, así que el modelo y la serie se pueden corregir.
                    </p>
                  </div>
                  @if (!cascada.listo()) {
                    <p class="text-sm text-neutral-700" role="status">Cargando el catálogo…</p>
                  } @else {
                    <div class="grid gap-1.5 sm:grid-cols-3">
                      <div class="flex flex-col gap-0.5">
                        <label class="font-semibold" for="editar-tipo">Tipo de equipo *</label>
                        <select
                          id="editar-tipo"
                          class="campo min-h-tactil w-full"
                          formControlName="idTipo"
                          aria-required="true"
                          (change)="tipoCambio()"
                        >
                          <option value="">Elige el tipo</option>
                          @for (tipo of cascada.tiposOfrecidos(); track tipo.id) {
                            <option [value]="tipo.id">{{ tipo.nombre }}</option>
                          }
                        </select>
                      </div>
                      <div class="flex flex-col gap-0.5">
                        <label class="font-semibold" for="editar-marca">Marca *</label>
                        <select
                          id="editar-marca"
                          class="campo min-h-tactil w-full"
                          formControlName="idMarca"
                          aria-required="true"
                          (change)="marcaCambio()"
                        >
                          <option value="">Elige la marca</option>
                          @for (marca of cascada.marcasOfrecidas(); track marca.id) {
                            <option [value]="marca.id">{{ marca.nombre }}</option>
                          }
                        </select>
                      </div>
                      <div class="flex flex-col gap-0.5">
                        <label class="font-semibold" for="editar-modelo">Modelo *</label>
                        <select
                          id="editar-modelo"
                          class="campo min-h-tactil w-full"
                          formControlName="idModelo"
                          aria-required="true"
                          [attr.aria-invalid]="faltaModelo() || null"
                        >
                          <option value="">Elige el modelo</option>
                          @for (modelo of cascada.modelosOfrecidos(); track modelo.id) {
                            <option [value]="modelo.id">{{ modelo.etiqueta }}</option>
                          }
                        </select>
                      </div>
                    </div>
                    @if (faltaModelo()) {
                      <p class="text-sm font-semibold text-accent-700" data-falta-modelo>
                        Elige el modelo: un equipo siempre tiene uno.
                      </p>
                    }
                    <p class="text-sm text-neutral-700">
                      Antes: <span class="font-bold text-ink">{{ marcaYModelo() }}</span
                      >. Se elige como al registrarlo: tipo, marca y modelo.
                    </p>
                  }
                  <div class="grid gap-1.5 sm:grid-cols-2">
                    <div class="flex flex-col gap-0.5">
                      <label class="font-semibold" for="editar-serie">Serie</label>
                      <input
                        id="editar-serie"
                        class="campo min-h-tactil w-full"
                        formControlName="serie"
                        maxlength="50"
                        [attr.aria-invalid]="malo('serie') || null"
                        aria-describedby="editar-serie-ayuda"
                      />
                      <span id="editar-serie-ayuda" class="text-sm text-neutral-700">
                        Vacía, queda la provisional
                        <span class="font-bold text-ink" data-provisional>{{
                          provisionalSiVacia()
                        }}</span
                        >.
                      </span>
                      @if (malo('serie')) {
                        <p class="text-sm font-semibold text-accent-700">
                          Una serie no puede empezar por «P:»: así empiezan las provisionales.
                        </p>
                      }
                    </div>
                    <div class="flex flex-col gap-0.5">
                      <p class="font-semibold">UUID</p>
                      <p
                        class="flex min-h-tactil items-center font-bold text-accent-700 tabular-nums"
                      >
                        {{ uuid() }}
                      </p>
                    </div>
                  </div>
                </div>
              } @else {
                <div
                  class="flex flex-col gap-1.5 border border-neutral-200 bg-neutral-100 p-2"
                  data-bloqueado
                >
                  <div class="flex items-center gap-1">
                    <svg
                      class="block shrink-0"
                      width="16"
                      height="16"
                      viewBox="0 0 24 24"
                      fill="none"
                      stroke="currentColor"
                      stroke-width="2"
                      aria-hidden="true"
                    >
                      <rect x="5" y="11" width="14" height="10" />
                      <path d="M8 11V7a4 4 0 0 1 8 0v4" />
                    </svg>
                    <p
                      class="text-xs font-bold tracking-[0.08em] uppercase leading-4 text-neutral-700"
                    >
                      Identificación del equipo
                    </p>
                  </div>
                  <dl class="grid gap-1.5 sm:grid-cols-3">
                    <div>
                      <dt class="text-xs text-neutral-700">Marca y modelo</dt>
                      <dd class="font-bold">{{ marcaYModelo() }}</dd>
                    </div>
                    @if (!provisional()) {
                      <div>
                        <dt class="text-xs text-neutral-700">Serie</dt>
                        <dd class="font-bold" data-serie>{{ serie() }}</dd>
                      </div>
                    }
                    <div>
                      <dt class="text-xs text-neutral-700">UUID</dt>
                      <dd class="font-bold text-accent-700 tabular-nums">{{ uuid() }}</dd>
                    </div>
                  </dl>
                  <div class="border-t border-neutral-300 pt-1.5">
                    @if (uso.isError()) {
                      <p class="text-sm text-neutral-700" data-sin-comprobar>
                        No se pudo comprobar si el modelo y la serie se pueden corregir.
                      </p>
                    } @else {
                      <p class="font-semibold">Ya lo citan otros registros:</p>
                      <ul class="mt-0.5 list-disc pl-2.5 text-neutral-800" data-bloqueos>
                        @for (bloqueo of bloqueos(); track bloqueo) {
                          <li>{{ bloqueo }}</li>
                        }
                      </ul>
                      <p class="mt-1 text-sm text-neutral-700">
                        Si el modelo o la serie están mal, da de baja este equipo y regístralo de
                        nuevo.
                      </p>
                    }
                  </div>
                </div>

                @if (provisional()) {
                  <div class="flex flex-col gap-0.5 border-2 border-dashed border-accent-700 p-2">
                    <p class="text-xs font-bold tracking-[0.08em] text-accent-700 uppercase">
                      Serie provisional · {{ serie() }}
                    </p>
                    <label class="font-semibold" for="editar-serie">Serie de la placa</label>
                    <input
                      id="editar-serie"
                      class="campo min-h-tactil w-full"
                      formControlName="serie"
                      maxlength="50"
                      placeholder="Como la dice la placa del equipo"
                      [attr.aria-invalid]="malo('serie') || null"
                      aria-describedby="editar-serie-ayuda"
                    />
                    <span id="editar-serie-ayuda" class="text-sm text-neutral-700">
                      Se registró sin serie. Escríbela una sola vez: una serie real ya no se cambia.
                      Si todavía no la tienes, déjala vacía.
                    </span>
                    @if (malo('serie')) {
                      <p class="text-sm font-semibold text-accent-700">
                        Una serie no puede empezar por «P:»: así empiezan las provisionales.
                      </p>
                    }
                  </div>
                }
              }

              <div class="grid gap-2 sm:grid-cols-2">
                <div class="flex flex-col gap-0.5">
                  <label class="font-semibold" for="editar-placa">Placa de inventario</label>
                  <input
                    #placa
                    id="editar-placa"
                    class="campo min-h-tactil w-full"
                    formControlName="numeroInventario"
                    maxlength="50"
                    aria-describedby="editar-placa-ayuda"
                  />
                  <span id="editar-placa-ayuda" class="text-sm text-neutral-700">
                    La etiqueta que el cliente le puso. Vacía, queda sin placa.
                  </span>
                </div>
                <div class="flex flex-col gap-0.5">
                  <label class="font-semibold" for="editar-proveedor">Proveedor</label>
                  <input
                    id="editar-proveedor"
                    class="campo min-h-tactil w-full"
                    formControlName="proveedor"
                    maxlength="100"
                    aria-describedby="editar-proveedor-ayuda"
                  />
                  <span id="editar-proveedor-ayuda" class="text-sm text-neutral-700">
                    Quién le vendió esta máquina. Vacío, queda sin proveedor.
                  </span>
                </div>
                <div class="flex flex-col gap-0.5">
                  <label class="font-semibold" for="editar-fecha">Fecha de compra</label>
                  <input
                    id="editar-fecha"
                    class="campo min-h-tactil w-full"
                    type="date"
                    formControlName="fechaCompra"
                    [max]="hoy()"
                    [attr.aria-invalid]="malo('fechaCompra') || null"
                    aria-describedby="editar-fecha-ayuda"
                  />
                  <span id="editar-fecha-ayuda" class="text-sm text-neutral-700">
                    No puede ser posterior a hoy. Una vez anotada se corrige, pero no se borra.
                  </span>
                  @if (malo('fechaCompra')) {
                    <p class="text-sm font-semibold text-accent-700" data-error-fecha>
                      {{ errorDeFecha() }}
                    </p>
                  }
                </div>
                <div class="flex flex-col gap-0.5">
                  <label class="font-semibold" for="editar-valor">Valor de compra (COP)</label>
                  <input
                    id="editar-valor"
                    class="campo min-h-tactil w-full"
                    type="number"
                    min="0"
                    step="1"
                    inputmode="numeric"
                    formControlName="valorCompra"
                    [attr.aria-invalid]="malo('valorCompra') || null"
                    aria-describedby="editar-valor-ayuda"
                  />
                  <span id="editar-valor-ayuda" class="text-sm text-neutral-700">
                    En pesos, sin decimales. Una vez anotado se corrige, pero no se borra.
                  </span>
                  @if (malo('valorCompra')) {
                    <p class="text-sm font-semibold text-accent-700" data-error-valor>
                      {{ errorDeValor() }}
                    </p>
                  }
                </div>
              </div>

              @if (guardado.isError() || correccion.isError()) {
                <div class="border-l-2 border-accent-700 bg-accent-100 p-2" role="alert">
                  <p class="font-semibold">{{ mensajeDeError() }}</p>
                </div>
              }
            </div>

            <!-- El pie de tinta de todas las ventanas (2026-12-17). -->
            <div class="pie-de-ventana flex flex-wrap justify-end gap-1.5">
              <button
                class="boton-claro min-h-tactil"
                type="button"
                data-cancelar
                (click)="cerrar()"
              >
                Cancelar
              </button>
              <button
                class="boton-fuerte min-h-tactil"
                type="submit"
                [disabled]="enviando() || uso.isPending()"
                data-guardar
              >
                <svg
                  width="18"
                  height="18"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="2"
                  aria-hidden="true"
                  data-disquete
                >
                  <path d="M5 4h11l3 3v13H5zM8 4v5h7M8 20v-6h8v6" />
                </svg>
                {{ enviando() ? 'Guardando…' : 'Guardar cambios' }}
              </button>
            </div>
          </form>
        </div>
      </div>
    }
  `,
})
export class EditarDatosDelEquipo {
  readonly id = input.required<string>();
  readonly hoja = input.required<HojaDeVida>();

  private readonly ahora = inject(HOY);
  private readonly injector = inject(Injector);
  private readonly abridor = viewChild.required<ElementRef<HTMLButtonElement>>('abridor');
  private readonly placa = viewChild<ElementRef<HTMLInputElement>>('placa');

  private readonly api = inject(EquipoApi);
  protected readonly guardado = this.api.editar();
  protected readonly correccion = this.api.corregirIdentidad();
  protected readonly abierto = signal(false);
  /** Qué cita al equipo: se pregunta al abrir la ventana, y solo entonces (2026-12-05). */
  protected readonly uso = this.api.usoDe(this.id, this.abierto);
  protected readonly corregible = computed(() => this.uso.data()?.corregible === true);
  protected readonly faltaModelo = signal(false);
  /** Para precargar tipo, marca y modelo una sola vez por apertura, cuando llegan el uso y el catálogo. */
  private precargado = false;
  /** Lo que tenía el foco al abrir, para devolvérselo al cerrar. */
  private devolverA: HTMLElement | null = null;
  /**
   * Si la fecha y el valor de compra ya estaban anotados al abrir: entonces no se pueden dejar vacíos. Se toma
   * al abrir y no de la entrada, porque los validadores corren al crear el formulario, antes de que llegue.
   */
  private anotado = { fecha: false, valor: false };
  protected readonly hoy = computed(() => fechaIso(this.ahora()));

  private readonly identificacion = computed(() => this.hoja().identificacion ?? {});
  protected readonly serie = computed(() => this.identificacion().serie ?? '—');
  protected readonly provisional = computed(() => esProvisional(this.identificacion().serie));
  protected readonly uuid = computed(() => this.identificacion().codigoInterno || '—');
  protected readonly marcaYModelo = computed(() => {
    const tecnica = this.hoja().tecnica ?? {};

    return [tecnica.marca, tecnica.modelo].filter(Boolean).join(' · ') || '—';
  });
  protected readonly subtitulo = computed(() =>
    [this.hoja().tecnica?.tipoEquipo, this.identificacion().numeroHojaVida]
      .filter(Boolean)
      .join(' · '),
  );
  protected readonly mensajeDeError = computed(() =>
    traducirError(this.correccion.error() ?? this.guardado.error()),
  );
  protected readonly enviando = computed(
    () => this.guardado.isPending() || this.correccion.isPending(),
  );

  /** Lo que impide corregir el modelo y la serie, con su cuenta. */
  protected readonly bloqueos = computed(() => {
    const uso = this.uso.data();
    if (!uso) {
      return [];
    }
    const lista: string[] = [];
    const reportes = uso.reportes ?? 0;
    const externas = uso.intervencionesExternas ?? 0;
    if (reportes) {
      lista.push(reportes === 1 ? '1 reporte de servicio' : `${reportes} reportes de servicio`);
    }
    if (uso.foto) {
      lista.push('la foto del equipo');
    }
    if (externas) {
      lista.push(
        externas === 1
          ? '1 intervención de la historia adicional'
          : `${externas} intervenciones de la historia adicional`,
      );
    }

    return lista;
  });

  /** La serie que queda si se deja vacía: la provisional que tiene, o la que le pondrá el servidor. */
  protected readonly provisionalSiVacia = computed(() =>
    this.provisional() ? this.serie() : `P:${this.id().slice(0, 6)}`,
  );

  protected readonly formulario = inject(FormBuilder).nonNullable.group({
    serie: ['', [Validators.maxLength(50), (c: AbstractControl) => this.serieValida(c)]],
    numeroInventario: ['', Validators.maxLength(50)],
    proveedor: ['', Validators.maxLength(100)],
    fechaCompra: ['', (c: AbstractControl) => this.fechaValida(c)],
    valorCompra: [null as number | null, (c: AbstractControl) => this.valorValido(c)],
    // Solo cuentan si el equipo es corregible; tipo y marca acotan el modelo y no viajan.
    idTipo: [''],
    idMarca: [''],
    idModelo: [''],
  });

  /** Los formularios reactivos no son señales: sin esto, la cascada no se recalcularía. */
  private readonly valores = toSignal(
    this.formulario.valueChanges.pipe(map(() => this.formulario.getRawValue())),
    { initialValue: this.formulario.getRawValue() },
  );

  /** Tipo, marca y modelo como en el alta. Sus consultas esperan a que el equipo resulte corregible. */
  protected readonly cascada = cascadaDeModelo(
    computed(() => ({ idTipo: this.valores().idTipo, idMarca: this.valores().idMarca })),
    this.corregible,
  );

  constructor() {
    effect(() => {
      if (!this.corregible() || !this.cascada.listo() || this.precargado) {
        return;
      }
      const idModelo = this.uso.data()?.idModelo ?? '';
      const tipoYMarca = this.cascada.tipoYMarcaDe(idModelo);
      this.precargado = true;
      this.formulario.patchValue({
        idTipo: tipoYMarca?.idTipo ?? '',
        idMarca: tipoYMarca?.idMarca ?? '',
        idModelo: tipoYMarca ? idModelo : '',
        serie: this.provisional() ? '' : (this.identificacion().serie ?? ''),
      });
    });
  }

  /** Al cambiar de tipo, la marca y el modelo dejan de valer; al cambiar de marca, el modelo. */
  protected tipoCambio(): void {
    this.formulario.patchValue({ idMarca: '', idModelo: '' });
  }

  protected marcaCambio(): void {
    this.formulario.patchValue({ idModelo: '' });
  }

  /** Pública: en un teléfono la abre el botón «Editar» de la fila de la ficha (2026-12-05). */
  abrir(): void {
    // Lo que tenía el foco, si era algo: el botón de la fila en un teléfono. Si no, el de la columna.
    const activo = document.activeElement;
    this.devolverA = activo instanceof HTMLElement && activo !== document.body ? activo : null;
    const datos = this.identificacion();
    this.anotado = { fecha: !!datos.fechaCompra, valor: datos.valorCompra != null };
    this.precargado = false;
    this.faltaModelo.set(false);
    this.guardado.reset();
    this.correccion.reset();
    this.formulario.reset({
      serie: '',
      numeroInventario: datos.numeroInventario ?? '',
      proveedor: datos.proveedor ?? '',
      fechaCompra: datos.fechaCompra ?? '',
      valorCompra: datos.valorCompra ?? null,
      idTipo: '',
      idMarca: '',
      idModelo: '',
    });
    this.abierto.set(true);
    // El foco va a la placa: es lo primero que siempre está, sepa o no todavía si se corrige el modelo.
    afterNextRender(() => this.placa()?.nativeElement.focus(), {
      injector: this.injector,
    });
  }

  protected cerrar(): void {
    this.abierto.set(false);
    // El foco vuelve a quien la abrió: el botón de la columna, o el de la fila en un teléfono.
    (this.devolverA ?? this.abridor().nativeElement).focus();
  }

  protected malo(campo: string): boolean {
    const control = this.formulario.get(campo);

    return !!control && control.invalid && control.touched;
  }

  protected errorDeFecha(): string {
    return this.formulario.controls.fechaCompra.hasError('futura')
      ? 'Un equipo no se compró en el futuro.'
      : 'La fecha de compra ya anotada se corrige, pero no se borra.';
  }

  protected errorDeValor(): string {
    return this.formulario.controls.valorCompra.hasError('borrado')
      ? 'El valor de compra ya anotado se corrige, pero no se borra.'
      : 'El valor es en pesos enteros y no puede ser negativo.';
  }

  protected async guardar(): Promise<void> {
    if (this.formulario.invalid) {
      this.formulario.markAllAsTouched();

      return;
    }

    const datos = this.formulario.getRawValue();
    const corregible = this.corregible();
    this.faltaModelo.set(corregible && !datos.idModelo);
    if (this.faltaModelo()) {
      return;
    }
    // La placa y el proveedor viajan siempre: vacíos, el servidor los vacía. La fecha y el valor solo si
    // hay: vacíos significarían «déjalo como está», y eso ya lo impiden los validadores.
    const cambio: CambioDeEquipoDeCliente = {
      numeroInventario: datos.numeroInventario.trim(),
      proveedor: datos.proveedor.trim(),
    };
    if (datos.fechaCompra) {
      cambio.fechaCompra = datos.fechaCompra;
    }
    if (datos.valorCompra !== null) {
      cambio.valorCompra = datos.valorCompra;
    }
    // Sin corrección, la serie solo viaja para reemplazar la provisional; con ella, va en la identidad.
    if (!corregible && this.provisional() && datos.serie.trim()) {
      cambio.serie = datos.serie.trim();
    }

    const id = this.id();
    try {
      // Primero la identidad: si el servidor la rechaza —la serie ya la tiene otro—, no se guarda nada más.
      if (corregible && this.cambiaLaIdentidad(datos.idModelo, datos.serie.trim())) {
        await this.correccion.mutateAsync({
          id,
          identidad: { idModelo: datos.idModelo, serie: datos.serie.trim() || undefined },
        });
      }
      await this.guardado.mutateAsync({ id, cambio });
      this.cerrar();
    } catch {
      // El aviso de la ventana lo dice: las dos mutaciones guardan su error.
    }
  }

  /** Si el modelo o la serie elegidos no son los que el equipo ya tiene. */
  private cambiaLaIdentidad(idModelo: string, serie: string): boolean {
    const serieActual = this.provisional() ? '' : (this.identificacion().serie ?? '');

    return idModelo !== this.uso.data()?.idModelo || serie !== serieActual;
  }

  private serieValida(control: AbstractControl): ValidationErrors | null {
    const valor = String(control.value ?? '').trim();

    return esProvisional(valor) ? { provisional: true } : null;
  }

  private fechaValida(control: AbstractControl): ValidationErrors | null {
    const valor = String(control.value ?? '');
    if (!valor) {
      return this.anotado.fecha ? { borrada: true } : null;
    }

    return valor > this.hoy() ? { futura: true } : null;
  }

  private valorValido(control: AbstractControl): ValidationErrors | null {
    const valor = control.value as number | null;
    if (valor === null) {
      return this.anotado.valor ? { borrado: true } : null;
    }

    return Number.isInteger(valor) && valor >= 0 ? null : { invalido: true };
  }
}

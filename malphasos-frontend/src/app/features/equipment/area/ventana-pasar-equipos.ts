import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { CdkTrapFocus } from '@angular/cdk/a11y';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { AreaApi } from '../../client/area-api';
import { ClienteApi } from '../../client/cliente-api';
import { SedeApi } from '../../client/sede-api';
import { EquipoApi, TrasladoEnTandas } from '../equipo-api';
import { codigoDe, rechazadoPorElServidor, traducirError } from '../../../core/errores/traducir';
import { Buscador, opcionesDe } from '../../../shared/buscador/buscador';
import { Icono } from '../../../shared/icono/icono';

/** Por qué no pasó un equipo, en palabras, por el código que manda el servidor (en inglés su mensaje). */
const MOTIVO_DEL_RECHAZO: Readonly<Record<string, string>> = {
  ERR_EQUIPMENT_006: 'ya no existe',
  ERR_EQUIPMENT_010: 'es de otro cliente',
  ERR_EQUIPMENT_021: 'está en una orden sin ejecutar',
};

/** Lo que se dice cuando no se sabe si el servidor hizo el traslado: la lista ya se pidió de nuevo. */
const SE_ACTUALIZO_LA_LISTA = 'se actualizó la lista; revísela antes de volver a intentarlo.';

/** Un equipo que no pasó: cómo se reconoce y por qué. */
export interface EquipoQueNoPaso {
  readonly uid: string;
  readonly nombre: string;
  readonly motivo: string;
}

/** Lo que la ficha dice al terminar, cuando la ventana ya se cerró (maqueta «Area-Pasar-Resultado»). */
export interface ResultadoDePasar {
  readonly origen: string;
  readonly destino: string;
  readonly pasaron: number;
  /** Los equipos activos que siguen en el área de origen. */
  readonly quedan: number;
  /** Si el área de origen sigue abierta: solo entonces «ya se puede cerrar» tiene sentido. */
  readonly origenAbierta: boolean;
  readonly rechazados: readonly EquipoQueNoPaso[];
  /** Si una tanda que no era la primera falló: cuántos no se llegaron a mandar y por qué. */
  readonly noEnviados: number;
  /** Los de una tanda que falló sin que el servidor decidiera: pudieron pasar o no (2026-12-18). */
  readonly sinConfirmar: number;
  readonly fallo: string;
}

/**
 * El resultado en frases, como lo dicen la ficha de la sede y la del área al terminar: el titular («32 equipos
 * pasaron de Urgencias a Consulta externa.»), lo que queda en el origen, cada rechazado con su porqué y, si una
 * tanda no llegó a mandarse, cuántos y por qué.
 */
export function frasesDelResultado(resultado: ResultadoDePasar): {
  readonly titular: string;
  readonly queda: string;
  readonly rechazos: readonly string[];
  readonly incompleto: string;
  readonly sinConfirmar: string;
} {
  const { origen, destino, pasaron, quedan } = resultado;
  const titular =
    pasaron === 0
      ? `Ningún equipo pasó de ${origen} a ${destino}.`
      : pasaron === 1
        ? `1 equipo pasó de ${origen} a ${destino}.`
        : `${pasaron} equipos pasaron de ${origen} a ${destino}.`;
  let queda: string;
  if (resultado.sinConfirmar > 0) {
    // Lo que queda depende de lo que no se pudo confirmar: no se afirma.
    queda = '';
  } else if (quedan > 0) {
    queda = quedan === 1 ? `En ${origen} queda 1.` : `En ${origen} quedan ${quedan}.`;
  } else if (resultado.origenAbierta) {
    queda = `${origen} quedó sin equipos: ya se puede cerrar.`;
  } else {
    queda = `${origen} quedó sin equipos.`;
  }
  const rechazos = resultado.rechazados.map(
    (rechazo) => `${rechazo.uid} · ${rechazo.nombre}: ${rechazo.motivo}.`,
  );
  const noEnviados =
    resultado.noEnviados === 1
      ? '1 equipo no se llegó a mandar.'
      : `${resultado.noEnviados} equipos no se llegaron a mandar.`;
  const incompleto = resultado.noEnviados ? `${noEnviados} ${resultado.fallo}`.trim() : '';

  const sinConfirmar =
    resultado.sinConfirmar === 1
      ? `De 1 equipo no se pudo confirmar si pasó: ${SE_ACTUALIZO_LA_LISTA}`
      : resultado.sinConfirmar
        ? `De ${resultado.sinConfirmar} equipos no se pudo confirmar si pasaron: ${SE_ACTUALIZO_LA_LISTA}`
        : '';

  return { titular, queda, rechazos, incompleto, sinConfirmar };
}

/**
 * «Pasar equipos a otra área» (2026-12-18, cambio 16, maquetas «Area-Pasar» y «Area-Pasar-Movil»). Un área
 * con equipos activos no se cierra (cambio 15), y ninguna pantalla dejaba sacarlos: esta ventana elige
 * cuáles —vienen todos elegidos— y a qué área abierta del mismo cliente van, que puede ser de otra sede.
 *
 * <p>Se abre desde el aviso de «Cerrar» un área con equipos, desde la fila de un área cerrada con equipos y
 * desde la ficha de un área; solo con {@code equipment.assign}, que es lo que pide el servidor. El servidor
 * responde equipo por equipo: los que pasaron y los que no, con su código; la ventana se cierra y la ficha
 * dice cuántos pasaron, cuáles no y por qué, y si el área quedó vacía.
 *
 * <p>Los equipos salen del listado del área ({@code /service-areas/{id}/equipments}), con sus nombres del
 * listado de equipos; las sedes y sus áreas, del resumen de las del cliente ({@code /headquarters/summary}).
 * El área de origen no se ofrece como destino.
 *
 * <p>El marco es el de las demás ventanas: el foco empieza en la cruz y queda dentro, Escape o la equis la
 * cierran y el foco vuelve a quien la abrió —eso lo hace quien la abre—; mientras pasa no se cierra.
 */
@Component({
  selector: 'app-ventana-pasar-equipos',
  imports: [Buscador, CdkTrapFocus, Icono, ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 px-2 pt-6 pb-2 text-ink md:py-4">
      <div
        class="flex max-h-full w-full max-w-[53.75rem] flex-col self-start border-t-4 border-accent-700 bg-white max-md:h-full"
        role="dialog"
        aria-modal="true"
        aria-labelledby="pasar-titulo"
        cdkTrapFocus
        (keydown.escape)="intentarCerrar()"
        data-pasar-equipos
      >
        <div
          class="flex items-start justify-between gap-2 border-b border-neutral-300 py-2 pr-1 pl-3"
        >
          <div class="min-w-0">
            <p
              class="text-xs font-bold tracking-[0.14em] [overflow-wrap:anywhere] text-accent-700 uppercase"
              data-de-donde
            >
              {{ deDonde() }}
            </p>
            <h2
              id="pasar-titulo"
              class="mt-0.5 text-[1.75rem] leading-tight font-extrabold max-md:text-[1.375rem]"
            >
              Pasar equipos a otra área
            </h2>
          </div>
          <button
            #cerrarBoton
            class="flex h-tactil w-tactil shrink-0 items-center justify-center focus-visible:outline-2 focus-visible:outline-accent"
            type="button"
            aria-label="Cerrar"
            data-cerrar
            [attr.aria-disabled]="traslado.isPending() || null"
            (click)="intentarCerrar()"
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

        <div class="flex min-h-0 flex-1 flex-col">
          <form
            class="flex min-h-0 flex-1 flex-col"
            [formGroup]="destino"
            (ngSubmit)="pasar()"
            novalidate
          >
            <div class="@container min-h-0 flex-1 overflow-y-auto">
              <section
                class="border-b border-neutral-300 px-3 pt-2 pb-2.5 max-md:px-2"
                aria-labelledby="bloque-que-equipos"
              >
                <div class="mb-2 flex items-center gap-1.5">
                  <span
                    class="flex size-[28px] shrink-0 items-center justify-center bg-ink text-sm font-bold text-white"
                    aria-hidden="true"
                    >1</span
                  >
                  <h3 class="titulo-seccion" id="bloque-que-equipos">Qué equipos</h3>
                </div>

                @if (equipos.isPending()) {
                  <p class="text-neutral-700" role="status">Cargando los equipos…</p>
                } @else if (equipos.isError()) {
                  <!-- No es «no tiene equipos»: no se sabe cuáles tiene (2026-12-18). -->
                  <div
                    class="flex flex-wrap items-center gap-1 border-l-2 border-accent-700 bg-accent-100 px-2 py-1"
                    role="alert"
                    data-sin-lista
                  >
                    <p class="min-w-0 flex-1 font-semibold">
                      No se pudieron cargar los equipos del área. {{ falloDeLaLista() }}
                    </p>
                    <button
                      class="boton-plano min-h-tactil"
                      type="button"
                      (click)="equipos.refetch()"
                    >
                      <svg icono="repetir"></svg>
                      Reintentar
                    </button>
                  </div>
                } @else if (!activos().length) {
                  <p class="text-neutral-700" data-sin-equipos>
                    Esta área no tiene equipos activos que pasar.
                  </p>
                } @else {
                  <div class="mb-1.5 flex flex-wrap items-center justify-between gap-1">
                    <p class="font-bold" aria-live="polite" data-cuenta>
                      <span class="tabular-nums">{{ vigentes().size }}</span> de
                      <span class="tabular-nums">{{ activos().length }}</span> elegidos
                    </p>
                    <span class="-mr-1.5 inline-flex flex-wrap gap-0.5">
                      <button
                        class="boton-plano min-h-tactil"
                        type="button"
                        (click)="elegirTodos()"
                      >
                        <svg icono="mas"></svg>
                        Elegir todos
                      </button>
                      <button
                        class="boton-plano min-h-tactil"
                        type="button"
                        (click)="quitarTodos()"
                      >
                        <svg icono="x"></svg>
                        Quitar todos
                      </button>
                    </span>
                  </div>

                  <!--
                    Cada fila es una caja que se marca entera: un cuadro lleno o vacío, sin chulo. La casilla
                    de verdad está dentro, oculta, para el teclado y el lector de pantalla. La fila es
                    «relative» para que esa casilla, que es absoluta, se ancle a ella y no a la capa fija de
                    la ventana: así, al llegar con el tabulador a una fila bajo el pliegue, la lista se desliza.
                  -->
                  <ul class="flex flex-col gap-0.75" aria-label="Equipos del área">
                    @for (equipo of filas(); track equipo.id) {
                      <li>
                        <label
                          class="relative flex min-h-tactil cursor-pointer items-center gap-1.5 border border-l-4 px-1.5 py-0.5 has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-accent"
                          [class]="
                            equipo.elegido
                              ? 'border-ink bg-white'
                              : 'border-neutral-300 bg-neutral-100 text-neutral-700'
                          "
                          [attr.data-equipo]="equipo.id"
                        >
                          <input
                            class="sr-only"
                            type="checkbox"
                            [checked]="equipo.elegido"
                            (change)="alternar(equipo.id)"
                          />
                          <span
                            class="size-[18px] shrink-0 border-2 border-ink"
                            [class]="equipo.elegido ? 'bg-ink' : 'bg-white'"
                            aria-hidden="true"
                            data-cuadro
                          ></span>
                          <span
                            class="flex min-w-0 flex-1 flex-wrap items-baseline gap-x-1 @min-[36rem]:grid @min-[36rem]:grid-cols-[76px_minmax(0,1.1fr)_minmax(0,1.3fr)_90px] @min-[36rem]:items-center @min-[36rem]:gap-x-[14px]"
                          >
                            <b
                              class="text-[13px] text-accent-700 tabular-nums @min-[36rem]:text-base"
                              data-uid
                              >{{ equipo.uid }}</b
                            >
                            <span
                              class="basis-full [overflow-wrap:anywhere] @max-[36rem]:order-first"
                              [class]="equipo.elegido ? 'font-bold' : 'font-medium'"
                              >{{ equipo.tipo }}</span
                            >
                            <span class="text-sm [overflow-wrap:anywhere] @max-[36rem]:hidden">{{
                              equipo.marcaYModelo
                            }}</span>
                            <span class="text-[13px] @min-[36rem]:hidden" aria-hidden="true"
                              >·</span
                            >
                            <span
                              class="text-[13px] [overflow-wrap:anywhere] tabular-nums @min-[36rem]:text-right @min-[36rem]:text-sm"
                              >{{ equipo.serie }}</span
                            >
                          </span>
                        </label>
                      </li>
                    }
                  </ul>
                }
              </section>

              <section class="px-3 pt-2 pb-2.5 max-md:px-2" aria-labelledby="bloque-a-donde">
                <div class="mb-2 flex items-center gap-1.5">
                  <span
                    class="flex size-[28px] shrink-0 items-center justify-center bg-ink text-sm font-bold text-white"
                    aria-hidden="true"
                    >2</span
                  >
                  <h3 class="titulo-seccion" id="bloque-a-donde">A dónde van</h3>
                </div>

                <div class="grid gap-x-2 gap-y-1.5 @min-[36rem]:grid-cols-2">
                  <div class="min-w-0">
                    <app-buscador
                      formControlName="idSede"
                      campo="sedeDestino"
                      etiqueta="Sede"
                      historial="sede-destino"
                      [opciones]="opcionesDeSede()"
                      [todasAlAbrir]="true"
                      [lupa]="true"
                    />
                  </div>
                  <div class="min-w-0">
                    <app-buscador
                      formControlName="idArea"
                      campo="areaDestino"
                      etiqueta="Área de destino"
                      historial="area-destino"
                      [opciones]="opcionesDeArea()"
                      [todasAlAbrir]="true"
                      [lupa]="true"
                    />
                  </div>
                </div>
                @if (sinAreasEnLaSede()) {
                  <p class="mt-1 text-sm font-semibold" data-sede-sin-areas>
                    Esta sede no tiene otras áreas abiertas. Elija otra sede.
                  </p>
                }
                <p class="mt-1 text-sm [overflow-wrap:anywhere] text-neutral-700">
                  Solo se ofrecen las áreas abiertas de
                  <b class="text-ink">{{ nombreDelCliente() || 'este cliente' }}</b
                  >. Un equipo no cambia de cliente.
                </p>
              </section>
            </div>

            <!-- Lo que el servidor rechaza entero, fuera de lo que se desplaza y justo encima del pie. -->
            @if (fallo()) {
              <div
                class="max-h-[35dvh] shrink-0 overflow-y-auto border-l-2 border-accent-700 bg-accent-100 px-3 py-1.5"
                role="alert"
                data-fallo
              >
                <p class="font-semibold">{{ fallo() }}</p>
              </div>
            }

            <div class="pie-de-ventana flex flex-wrap justify-end">
              <button
                class="boton-claro min-h-tactil"
                type="button"
                [attr.aria-disabled]="traslado.isPending() || null"
                (click)="intentarCerrar()"
              >
                <svg icono="x"></svg>
                Cancelar
              </button>
              <button
                class="boton-fuerte min-h-tactil"
                type="submit"
                [attr.aria-disabled]="!puedePasar() || null"
              >
                <svg icono="pasar"></svg>
                {{ rotuloDelBoton() }}
              </button>
            </div>
          </form>
        </div>
      </div>
    </div>
  `,
})
export class VentanaPasarEquipos {
  /** El área de la que salen los equipos. */
  readonly idArea = input.required<string>();
  readonly cerrar = output<void>();
  /** Pasaron, todos o algunos: la ventana ya terminó y quien la abrió lo dice. */
  readonly pasados = output<ResultadoDePasar>();

  private readonly equipoApi = inject(EquipoApi);
  protected readonly traslado = this.equipoApi.pasarEquipos();

  private readonly area = inject(AreaApi).detalle(this.idArea);
  private readonly sedeApi = inject(SedeApi);
  private readonly idSedeDeOrigen = computed(() => this.area.data()?.idSede ?? '');
  private readonly sedeDeOrigen = this.sedeApi.detalle(this.idSedeDeOrigen);
  private readonly idCliente = computed(() => this.sedeDeOrigen.data()?.idCliente ?? '');
  private readonly cliente = inject(ClienteApi).detalle(this.idCliente);
  private readonly sedes = this.sedeApi.resumen(
    this.idCliente,
    computed(() => !!this.idCliente()),
  );

  protected readonly equipos = this.equipoApi.listarDe(this.idArea);
  protected readonly falloDeLaLista = computed(() =>
    this.equipos.isError() ? traducirError(this.equipos.error()) : '',
  );
  /** Solo los activos: los dados de baja no cuentan para cerrar el área y no se ofrecen. */
  protected readonly activos = computed(() =>
    (this.equipos.data() ?? []).filter((equipo) => equipo.estadoActivo && !!equipo.id),
  );
  /** Sus nombres —tipo, marca, modelo y serie— vienen del listado de equipos, pedido por identificador. */
  private readonly nombres = this.equipoApi.resumenDe(
    computed(() => this.activos().map((equipo) => equipo.id!)),
  );

  protected readonly nombreDelCliente = computed(() => this.cliente.data()?.razonSocial ?? '');
  protected readonly deDonde = computed(() =>
    [this.area.data()?.nombre, this.sedeDeOrigen.data()?.nombre].filter(Boolean).join(' · '),
  );

  /** Los elegidos. Al llegar los equipos se eligen todos, una vez. */
  protected readonly elegidos = signal<ReadonlySet<string>>(new Set());
  private iniciada = false;

  /**
   * Los elegidos que siguen en la lista (2026-12-18). La lista se refresca con la ventana abierta —el traslado
   * caduca los equipos, y otro usuario puede dar uno de baja—, y un elegido que ya no está no cuenta: ni en
   * «N de M elegidos», ni en el botón, ni en lo que se manda.
   */
  protected readonly vigentes = computed(() => {
    const elegidos = this.elegidos();

    return new Set(
      this.activos()
        .map((equipo) => equipo.id!)
        .filter((id) => elegidos.has(id)),
    );
  });

  protected readonly filas = computed(() => {
    const nombres = new Map((this.nombres.data()?.filas ?? []).map((fila) => [fila.id, fila]));
    const elegidos = this.elegidos();

    return this.activos().map((equipo) => {
      const fila = nombres.get(equipo.id);

      return {
        id: equipo.id!,
        uid: equipo.codigoInterno ?? equipo.id!.slice(0, 6).toUpperCase(),
        tipo: fila?.tipoEquipo ?? 'Equipo',
        marcaYModelo: [fila?.marca, fila?.modelo].filter(Boolean).join(' · '),
        serie: equipo.serie ?? fila?.serie ?? '',
        elegido: elegidos.has(equipo.id!),
      };
    });
  });

  protected readonly destino = inject(NonNullableFormBuilder).group({ idSede: [''], idArea: [''] });
  private readonly elegido = toSignal(this.destino.valueChanges, {
    initialValue: this.destino.getRawValue(),
  });

  /** Las sedes abiertas del cliente. */
  private readonly sedesAbiertas = computed(() =>
    (this.sedes.data() ?? []).filter((sede) => sede.abierta),
  );
  protected readonly opcionesDeSede = computed(() => opcionesDe(this.sedesAbiertas()));
  /** Las áreas abiertas de la sede elegida, sin la de origen. */
  private readonly areasDeLaSede = computed(() =>
    (this.sedesAbiertas().find((sede) => sede.id === this.elegido().idSede)?.areas ?? []).filter(
      (area) => area.abierta && area.id !== this.idArea(),
    ),
  );
  protected readonly opcionesDeArea = computed(() => opcionesDe(this.areasDeLaSede()));
  protected readonly sinAreasEnLaSede = computed(
    () => this.sedes.isSuccess() && !!this.elegido().idSede && !this.areasDeLaSede().length,
  );

  protected readonly puedePasar = computed(
    () =>
      this.vigentes().size > 0 &&
      !!this.elegido().idArea &&
      this.opcionesDeArea().some((area) => area.id === this.elegido().idArea) &&
      !this.traslado.isPending(),
  );
  protected readonly rotuloDelBoton = computed(() => {
    if (this.traslado.isPending()) {
      return 'Pasando…';
    }
    const cuantos = this.vigentes().size;

    // Sin ninguno elegido el botón está apagado, y «Pasar 0 equipos» no dice nada (QA, 2026-12-18).
    if (cuantos === 0) {
      return 'Pasar equipos';
    }

    return cuantos === 1 ? 'Pasar 1 equipo' : `Pasar ${cuantos} equipos`;
  });

  /**
   * Por qué falló el traslado entero. Un 400 {@code ERR_EQUIPMENT_007} es un destino cerrado o una lista que el
   * servidor no acepta: se dice lo primero solo si el área ya no se ofrece cuando el resumen de las sedes se
   * refresca —el traslado lo caduca—; mientras tanto, o si sigue abierta, lo segundo.
   */
  private readonly rechazo = signal<{ readonly error: unknown; readonly idArea: string } | null>(
    null,
  );
  protected readonly fallo = computed(() => {
    const rechazo = this.rechazo();

    return rechazo ? this.porQueNoPasoNinguno(rechazo.error, rechazo.idArea) : '';
  });

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  constructor() {
    afterNextRender(() => this.cerrarBoton().nativeElement.focus());

    effect(() => {
      const activos = this.activos();

      if (!this.iniciada && this.equipos.isSuccess()) {
        this.iniciada = true;
        this.elegidos.set(new Set(activos.map((equipo) => equipo.id!)));
      }
    });

    // La sede de origen viene puesta si está abierta: lo más común es pasarlos a otra área de la misma.
    effect(() => {
      const origen = this.idSedeDeOrigen();
      const abierta = this.sedesAbiertas().some((sede) => sede.id === origen);

      if (abierta && !this.destino.controls.idSede.value && this.destino.pristine) {
        this.destino.controls.idSede.setValue(origen);
      }
    });

    // Otra sede, otra lista de áreas: la elegida deja de valer.
    this.destino.controls.idSede.valueChanges
      .pipe(takeUntilDestroyed(inject(DestroyRef)))
      .subscribe(() => this.destino.controls.idArea.setValue(''));
  }

  protected alternar(id: string): void {
    const elegidos = new Set(this.elegidos());

    if (elegidos.has(id)) {
      elegidos.delete(id);
    } else {
      elegidos.add(id);
    }
    this.elegidos.set(elegidos);
  }

  protected elegirTodos(): void {
    this.elegidos.set(new Set(this.activos().map((equipo) => equipo.id!)));
  }

  protected quitarTodos(): void {
    this.elegidos.set(new Set());
  }

  protected intentarCerrar(): void {
    if (!this.traslado.isPending()) {
      this.cerrar.emit();
    }
  }

  protected async pasar(): Promise<void> {
    // El botón se apaga con aria-disabled, que no impide pulsarlo ni enviar con Intro: la guarda está aquí.
    if (!this.puedePasar()) {
      return;
    }
    const idAreaDestino = this.elegido().idArea ?? '';
    const destino = this.opcionesDeArea().find((area) => area.id === idAreaDestino)?.etiqueta ?? '';
    // En el orden de la lista, no en el de los clics; y nunca una lista vacía.
    const idsEquipos = [...this.vigentes()];
    if (!idsEquipos.length) {
      return;
    }
    this.rechazo.set(null);
    // Cuántos activos había al mandar: la lista puede refrescarse mientras tanto, y lo que queda se cuenta
    // contra lo que había, o daría negativo y diría «quedó sin equipos» sin serlo (2026-12-18).
    const activosAlMandar = this.activos().length;

    let respuesta: TrasladoEnTandas;
    try {
      respuesta = await this.traslado.mutateAsync({ idAreaDestino, idsEquipos });
    } catch (error) {
      this.rechazo.set({ error, idArea: idAreaDestino });

      return;
    }

    const filas = new Map(this.filas().map((fila) => [fila.id, fila]));
    this.pasados.emit({
      origen: this.area.data()?.nombre ?? '',
      destino,
      pasaron: respuesta.trasladados.length,
      quedan: Math.max(0, activosAlMandar - respuesta.trasladados.length),
      origenAbierta: !!this.area.data()?.estadoActivo,
      rechazados: respuesta.rechazados.map((rechazo) => {
        const fila = filas.get(rechazo.idEquipo);

        return {
          uid: fila?.uid ?? rechazo.idEquipo.slice(0, 6).toUpperCase(),
          nombre: fila?.tipo ?? 'Equipo',
          motivo: MOTIVO_DEL_RECHAZO[rechazo.codigo] ?? 'no se pudo pasar',
        };
      }),
      noEnviados: respuesta.noEnviados.length,
      sinConfirmar: respuesta.sinConfirmar.length,
      fallo: respuesta.fallo ? traducirError(respuesta.fallo) : '',
    });
  }

  /**
   * La primera tanda falló. Si el servidor decidió (400, 404, 409, 422), no pasó ninguno: el destino no
   * existe o ya no está abierto, casi siempre. Si no —sin red, un 408, un 429, un 5xx—, no se sabe: pudo
   * hacerlo sin que llegara la respuesta, y la lista ya se pidió de nuevo (2026-12-18).
   */
  private porQueNoPasoNinguno(error: unknown, idArea: string): string {
    if (!rechazadoPorElServidor(error)) {
      return `No se pudo confirmar si pasaron: ${SE_ACTUALIZO_LA_LISTA}`;
    }
    const codigo = codigoDe(error);

    if (codigo === 'ERR_EQUIPMENT_009') {
      return 'No pasó ningún equipo: el área de destino ya no existe. Elija otra.';
    }
    if (codigo === 'ERR_EQUIPMENT_007') {
      const sigueAbierta = this.opcionesDeArea().some((area) => area.id === idArea);

      return sigueAbierta
        ? 'No pasó ningún equipo: el servidor no aceptó la lista. Revise los equipos elegidos y vuelva a intentarlo.'
        : 'No pasó ningún equipo: el área de destino ya no está abierta. Elija otra.';
    }

    return `No pasó ningún equipo. ${traducirError(error)}`;
  }
}

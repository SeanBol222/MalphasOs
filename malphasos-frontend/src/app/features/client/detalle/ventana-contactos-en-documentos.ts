import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { CdkTrapFocus } from '@angular/cdk/a11y';
import { ClienteApi } from '../cliente-api';
import { Contacto } from '../../../core/api/tipos';
import { detallesDe, traducirError } from '../../../core/errores/traducir';
import { Icono } from '../../../shared/icono/icono';

/** Como mucho, cuántos de cada clase salen en los documentos. Lo comprueba también el servidor (V76). */
export const MAXIMO_EN_DOCUMENTOS = 2;

/** Las dos clases de contacto, con su nombre en plural y en singular. */
type Clase = 'telefonos' | 'correos';

const NOMBRE: Readonly<Record<Clase, { titulo: string; uno: string; varios: string }>> = {
  telefonos: { titulo: 'Teléfonos', uno: 'teléfono', varios: 'teléfonos' },
  correos: { titulo: 'Correos', uno: 'correo', varios: 'correos' },
};

/**
 * «Contactos en los documentos» (2026-12-18, cambio 9 de la revisión antes de producción, maquetas
 * «Contactos», «Contactos-Estados» y «Contactos-Movil»): qué dos teléfonos y qué dos correos del cliente
 * salen impresos. La elección es del cliente y vale para todos sus documentos, también los informes ya
 * cerrados; si nadie escoge una clase, salen los dos primeros registrados de esa clase (V76).
 *
 * <p>Se abre desde la franja «En los documentos» de la ficha del cliente y desde la hoja de vida de
 * cualquiera de sus equipos; solo quien tiene {@code client.write}, que es lo que el servidor exige.
 *
 * <p><b>Cada contacto es una caja entera</b> que se marca con un cuadro lleno o vacío, sin chulo. Con dos
 * de una clase marcados, los demás de esa clase se apagan diciendo por qué: no se deja llegar a un error
 * del servidor que la pantalla puede evitar. Los retirados no se ofrecen.
 *
 * <p>El marco es el de las demás ventanas: el foco queda dentro, al abrir va a la equis y al cerrar vuelve a
 * quien la abrió —eso lo hace quien la abre—. Escape y la equis la cierran, salvo mientras guarda.
 */
@Component({
  selector: 'app-ventana-contactos-en-documentos',
  imports: [CdkTrapFocus, Icono],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed inset-0 z-50 flex justify-center bg-ink/75 px-2 pt-6 pb-2 text-ink md:py-4">
      <div
        class="flex max-h-full w-full max-w-[47.5rem] flex-col self-start border-t-4 border-accent-700 bg-white max-md:h-full"
        role="dialog"
        aria-modal="true"
        aria-labelledby="contactos-titulo"
        aria-describedby="contactos-regla"
        cdkTrapFocus
        (keydown.escape)="cerrarSiSePuede()"
        data-contactos-en-documentos
      >
        <div
          class="flex items-start justify-between gap-2 border-b border-neutral-300 py-2 pr-1 pl-3 max-md:pl-2"
        >
          <div class="min-w-0">
            <p
              class="text-xs font-bold tracking-[0.14em] text-accent-700 uppercase [overflow-wrap:anywhere]"
              data-del-cliente
            >
              Cliente · {{ cliente.data()?.razonSocial ?? '…' }}
            </p>
            <h2
              id="contactos-titulo"
              class="mt-0.5 text-[1.75rem] leading-tight font-extrabold max-md:text-[1.375rem]"
            >
              Contactos en los documentos
            </h2>
          </div>
          <button
            #cerrarBoton
            class="flex h-tactil w-tactil shrink-0 items-center justify-center focus-visible:outline-2 focus-visible:outline-accent"
            type="button"
            aria-label="Cerrar"
            data-cerrar
            [attr.aria-disabled]="guardado.isPending() || null"
            (click)="cerrarSiSePuede()"
          >
            <svg icono="x"></svg>
          </button>
        </div>

        <div
          class="@container flex min-h-0 flex-1 flex-col gap-2 overflow-y-auto px-3 pt-2 pb-2.5 max-md:px-2"
        >
          <p class="text-[0.9375rem] text-neutral-700" id="contactos-regla" data-regla>
            Escoja qué teléfonos y qué correos de este cliente salen impresos:
            <b class="text-ink">máximo dos y dos</b>. La elección vale para todos sus documentos
            —las hojas de vida de todos sus equipos y sus informes—, también para los informes ya
            cerrados, que se imprimen con los contactos de hoy.
          </p>

          @if (cliente.isPending()) {
            <p class="text-neutral-700" role="status">Cargando los contactos…</p>
          } @else if (cliente.isError()) {
            <div class="border-l-2 border-accent-700 bg-accent-100 p-2" role="alert">
              <p class="font-semibold">{{ errorDelCliente() }}</p>
            </div>
          } @else {
            <div class="grid gap-x-3 gap-y-2.5 @xl:grid-cols-2">
              @for (bloque of bloques(); track bloque.clase) {
                <!-- Un grupo con nombre y no un fieldset: su leyenda no se deja maquetar en una fila. -->
                <div
                  class="min-w-0"
                  role="group"
                  [attr.aria-labelledby]="'grupo-' + bloque.clase"
                  [attr.data-clase]="bloque.clase"
                >
                  <p
                    class="mb-1 flex items-baseline justify-between gap-1.5"
                    [id]="'grupo-' + bloque.clase"
                  >
                    <span
                      class="text-xs font-extrabold tracking-[0.12em] text-neutral-700 uppercase"
                      >{{ bloque.titulo }}</span
                    >&ngsp;<!--
                      Una línea de estado: al marcar el segundo, el lector oye «2 de 2» y que los demás
                      se apagan; no está dentro de ningún aviso.
                    --><span class="text-[0.8125rem] font-bold" role="status" data-cuenta
                      ><span aria-hidden="true">{{ bloque.cuenta }}</span
                      ><span class="sr-only">{{ bloque.cuentaHablada }}</span></span
                    >
                  </p>

                  @if (bloque.contactos.length) {
                    <ul class="flex flex-col gap-0.75">
                      @for (contacto of bloque.contactos; track contacto.id) {
                        <li>
                          <!--
                            relative: la casilla sr-only se ancla a la caja y no a la capa fija de la
                            ventana, así que enfocarla con el teclado trae la caja a la vista.
                          -->
                          <label
                            class="group relative flex min-h-[3.25rem] cursor-pointer items-center gap-1.5 border border-neutral-500 bg-white px-1.75 py-0.75 has-[:checked]:border-2 has-[:checked]:border-ink has-[:checked]:bg-ink has-[:checked]:text-white has-aria-disabled:cursor-not-allowed has-aria-disabled:border-dashed has-aria-disabled:border-neutral-400 has-aria-disabled:bg-neutral-100 has-aria-disabled:text-neutral-700 has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-accent"
                            [attr.data-contacto]="contacto.id"
                          >
                            <input
                              class="sr-only"
                              type="checkbox"
                              [checked]="contacto.marcado"
                              [attr.aria-disabled]="contacto.apagado || null"
                              [attr.aria-describedby]="
                                contacto.apagado ? 'lleno-' + bloque.clase : null
                              "
                              (click)="noMarcarSiApagada(contacto.apagado, $event)"
                              (change)="alternar(bloque.clase, contacto.id)"
                            />
                            <!-- El cuadro: lleno si sale, vacío si no. Sin chulo, a pedido del usuario. -->
                            <span
                              class="size-[1.375rem] shrink-0 border-2 border-ink group-has-[:checked]:border-white group-has-[:checked]:bg-white group-has-aria-disabled:border-neutral-400"
                              aria-hidden="true"
                              data-cuadro
                            ></span>
                            <span class="min-w-0 flex-1">
                              <span
                                class="block font-bold tabular-nums [overflow-wrap:anywhere]"
                                data-valor
                                >{{ contacto.valor }}</span
                              >&ngsp;<span
                                class="block text-[0.8125rem] text-neutral-700 group-has-[:checked]:text-neutral-300"
                                data-nota
                                >{{ contacto.nota }}</span
                              >
                            </span>
                          </label>
                        </li>
                      }
                    </ul>
                  }

                  <p class="mt-1 text-[0.8125rem] text-neutral-700" data-explicacion>
                    {{ bloque.explicacion }}
                  </p>
                  @if (bloque.sobran) {
                    <p
                      class="text-[0.8125rem] font-semibold"
                      [id]="'lleno-' + bloque.clase"
                      data-sobran
                    >
                      Hay {{ bloque.sobran + 2 }} escogidos y salen como mucho dos: quite
                      {{ bloque.sobran === 1 ? 'uno' : bloque.sobran }} antes de guardar.
                    </p>
                  } @else if (bloque.lleno) {
                    <p
                      class="text-[0.8125rem] font-semibold text-neutral-700"
                      [id]="'lleno-' + bloque.clase"
                      data-lleno
                    >
                      Para escoger otro, quite antes uno.
                    </p>
                  }
                </div>
              }
            </div>
          }
        </div>

        <!-- Lo que el servidor rechaza, fuera de lo que se desplaza y justo encima del pie. -->
        @if (fallo()) {
          <div
            class="max-h-[35dvh] shrink-0 overflow-y-auto border-l-2 border-accent-700 bg-accent-100 px-3 py-1.5"
            role="alert"
            data-fallo
          >
            <p class="font-semibold">{{ fallo() }}</p>
            @for (detalle of detalles(); track detalle) {
              <p class="text-sm">{{ detalle }}</p>
            }
          </div>
        }

        <div class="pie-de-ventana flex justify-end">
          <button class="boton-claro min-h-tactil" type="button" (click)="cerrarSiSePuede()">
            <svg icono="x"></svg>
            Cancelar
          </button>
          <!--
            Apagado sin cambios, como en la maqueta; aria-disabled y no disabled, para que el foco no se
            pierda al pulsarlo mientras guarda.
          -->
          <button
            class="boton-fuerte min-h-tactil"
            type="button"
            [attr.aria-disabled]="!puedeGuardar() || null"
            data-guardar
            (click)="guardar()"
          >
            <svg icono="disquete"></svg>
            {{ guardado.isPending() ? 'Guardando…' : 'Guardar' }}
          </button>
        </div>
      </div>
    </div>
  `,
})
export class VentanaContactosEnDocumentos {
  /** El cliente cuyos contactos se escogen. */
  readonly idCliente = input.required<string>();
  readonly cerrar = output<void>();

  private readonly api = inject(ClienteApi);
  protected readonly cliente = this.api.detalle(this.idCliente);
  protected readonly guardado = this.api.escogerContactos();

  protected readonly errorDelCliente = computed(() => traducirError(this.cliente.error()));

  /** Solo los vigentes, en el orden del servidor, que es el de registro (V72 y V76). */
  private readonly vigentes = computed(() => {
    const datos = this.cliente.data();
    const vigente = (contacto: Contacto) => contacto.estadoActivo !== false && !!contacto.id;

    return {
      telefonos: (datos?.telefonos ?? []).filter(vigente),
      correos: (datos?.correos ?? []).filter(vigente),
    } satisfies Record<Clase, Contacto[]>;
  });

  /** Lo guardado: los que alguien escogió. Sin ninguno de una clase, nadie la escogió. */
  private readonly guardados = computed(() => {
    const marcados = (contactos: Contacto[]) =>
      contactos.filter((contacto) => contacto.enDocumentos).map((contacto) => contacto.id!);

    return {
      telefonos: marcados(this.vigentes().telefonos),
      correos: marcados(this.vigentes().correos),
    } satisfies Record<Clase, string[]>;
  });

  /**
   * Lo que se marca en la ventana, por clase; nulo mientras no se toque, y entonces vale lo guardado. Así,
   * si el cliente se vuelve a pedir con la ventana abierta, lo marcado a mano no se pierde.
   */
  private readonly marcados = signal<Record<Clase, readonly string[] | null>>({
    telefonos: null,
    correos: null,
  });

  /**
   * Lo que cuenta como escogido: lo marcado a mano o, sin tocar, lo guardado, y en los dos casos solo lo
   * vigente. Si otro usuario retira un contacto marcado con la ventana abierta, la consulta se rehace sin él
   * y deja de ocupar un cupo: no queda un «2 de 2» con una sola caja marcada y las demás apagadas.
   */
  private readonly elegidos = computed(() => {
    const vigentes = this.vigentes();
    const soloVigentes = (clase: Clase, ids: readonly string[]) =>
      ids.filter((id) => vigentes[clase].some((contacto) => contacto.id === id));

    return {
      telefonos: soloVigentes('telefonos', this.marcados().telefonos ?? this.guardados().telefonos),
      correos: soloVigentes('correos', this.marcados().correos ?? this.guardados().correos),
    } satisfies Record<Clase, readonly string[]>;
  });

  protected readonly bloques = computed(() =>
    (['telefonos', 'correos'] as const).map((clase) =>
      bloque(clase, this.vigentes()[clase], this.elegidos()[clase]),
    ),
  );

  /** Si lo marcado difiere de lo guardado en alguna clase: sin cambios no hay nada que guardar. */
  private readonly cambiado = computed(() =>
    (['telefonos', 'correos'] as const).some(
      (clase) => !mismos(this.elegidos()[clase], this.guardados()[clase]),
    ),
  );

  /**
   * Si alguna clase lleva más de dos escogidos. Solo puede venir de lo guardado —dos elecciones a la vez,
   * deuda anotada en V76—: guardar así reenviaría los tres y el servidor respondería 400. Se dice en la
   * clase y no se guarda hasta dejar dos.
   */
  private readonly sobran = computed(() =>
    (['telefonos', 'correos'] as const).some(
      (clase) => this.elegidos()[clase].length > MAXIMO_EN_DOCUMENTOS,
    ),
  );

  protected readonly puedeGuardar = computed(
    () => !!this.cliente.data() && this.cambiado() && !this.sobran() && !this.guardado.isPending(),
  );

  protected readonly fallo = signal('');
  protected readonly detalles = signal<readonly string[]>([]);

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  constructor() {
    afterNextRender(() => this.cerrarBoton().nativeElement.focus());
  }

  /**
   * Una caja apagada sigue alcanzable —aria-disabled, no disabled—, así que su clic no puede cambiarla. Es
   * un método y no una expresión en la plantilla: un manejador que devuelve {@code false} hace que Angular
   * cancele el clic también en las cajas que no están apagadas.
   */
  protected noMarcarSiApagada(apagada: boolean, evento: Event): void {
    if (apagada) {
      evento.preventDefault();
    }
  }

  protected alternar(clase: Clase, id: string): void {
    const actuales = this.elegidos()[clase];
    const siguientes = actuales.includes(id)
      ? actuales.filter((otro) => otro !== id)
      : actuales.length < MAXIMO_EN_DOCUMENTOS
        ? [...actuales, id]
        : actuales;

    this.marcados.update((antes) => ({ ...antes, [clase]: siguientes }));
  }

  protected async guardar(): Promise<void> {
    if (!this.puedeGuardar()) {
      return;
    }
    this.fallo.set('');
    this.detalles.set([]);

    // En el orden de registro, no en el de los clics: es el orden en que se imprimen.
    const enOrden = (clase: Clase) =>
      this.vigentes()
        [clase].map((contacto) => contacto.id!)
        .filter((id) => this.elegidos()[clase].includes(id));

    try {
      await this.guardado.mutateAsync({
        id: this.idCliente(),
        contactos: { idsTelefonos: enOrden('telefonos'), idsCorreos: enOrden('correos') },
      });
      this.cerrar.emit();
    } catch (error) {
      this.fallo.set(traducirError(error));
      this.detalles.set(detallesDe(error));
    }
  }

  /** La equis, «Cancelar» y Escape: cierran, salvo mientras guarda. */
  protected cerrarSiSePuede(): void {
    if (this.guardado.isPending()) {
      return;
    }

    this.cerrar.emit();
  }
}

/** Lo que la ventana pinta de una clase: sus contactos, cuántos van y por qué sale lo que sale. */
function bloque(clase: Clase, contactos: readonly Contacto[], elegidos: readonly string[]) {
  const nombre = NOMBRE[clase];
  const total = contactos.length;
  const cuantos = elegidos.length;
  const lleno = cuantos >= MAXIMO_EN_DOCUMENTOS && total > MAXIMO_EN_DOCUMENTOS;
  const sobran = Math.max(cuantos - MAXIMO_EN_DOCUMENTOS, 0);
  /** Cuántos escogidos, de cuántos pueden salir: «1 de 2», «1 de 1»; o que no se ha escogido ninguno. */
  const cuenta = !total
    ? ''
    : cuantos
      ? `${cuantos} de ${Math.min(MAXIMO_EN_DOCUMENTOS, total)}`
      : 'Sin escoger';

  return {
    clase,
    titulo: nombre.titulo,
    /** Cuántos hay que quitar antes de guardar, si lo guardado trae más de dos. */
    sobran,
    cuenta,
    lleno,
    /** Lo que oye el lector de pantalla en la línea de estado: la cuenta y, si se llenó, por qué. */
    cuentaHablada: lleno && cuantos ? `${cuenta}. Para escoger otro, quite antes uno.` : cuenta,
    explicacion: explicacion(nombre, total, cuantos),
    contactos: contactos.map((contacto, indice) => {
      const marcado = elegidos.includes(contacto.id!);
      const posicion = `Registrado ${indice + 1}.º`;

      return {
        id: contacto.id!,
        valor: contacto.valor ?? '',
        marcado,
        apagado: lleno && !marcado,
        nota:
          total === 1
            ? `${posicion} · el único`
            : !cuantos && indice < MAXIMO_EN_DOCUMENTOS
              ? `${posicion} · sale si no se escoge`
              : posicion,
      };
    }),
  };
}

/** Qué sale de esa clase con lo marcado, por qué, y cómo volver a lo de siempre. */
function explicacion(nombre: (typeof NOMBRE)[Clase], total: number, cuantos: number): string {
  if (!total) {
    return `No tiene ${nombre.varios} registrados: no sale ninguno.`;
  }
  if (total === 1) {
    return `Tiene un solo ${nombre.uno}: ese es el que sale.`;
  }
  if (!cuantos) {
    return 'Nadie ha escogido: salen los dos primeros registrados.';
  }

  return `Salen los escogidos. Para volver a los dos primeros registrados, desmarque todos.`;
}

function mismos(unos: readonly string[], otros: readonly string[]): boolean {
  return unos.length === otros.length && unos.every((id) => otros.includes(id));
}

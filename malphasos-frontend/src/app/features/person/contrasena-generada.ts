import {
  afterNextRender,
  afterRenderEffect,
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  Injector,
  input,
  linkedSignal,
  viewChild,
} from '@angular/core';
import { Icono } from '../../shared/icono/icono';

/**
 * La contraseña temporal que acaba de generar el servidor, enseñada una vez con «Copiar» (2026-12-18,
 * cambio 2 de la revisión antes de producción, maquetas «Persona-Estados» y «Alta-Estados»).
 *
 * <p>Va sobre la franja de tinta de quien la usa —el acceso de la ficha, el final de un alta—: un recuadro
 * blanco con la contraseña y los botones, y debajo lo que hay que hacer con ella.
 *
 * <p><b>No la guarda nadie más que la señal de quien la pinta</b>: esta pieza la recibe como entrada y no la
 * escribe en ningún sitio —ni en la consola, ni en el almacenamiento, ni en la dirección—. Cuando quien la
 * pinta la suelta, al cerrar la ventana o al salir de la ficha, desaparece.
 *
 * <p><b>Nace tapada</b> (decisión del usuario, 2026-12-18): en su lugar, puntos del mismo largo, para que
 * el recuadro no salte al destaparla, y el texto real no está en el DOM —ni en un atributo ni en un
 * elemento escondido— hasta pulsar «Mostrar», que pasa a decir «Ocultar». El lector de pantalla oye que
 * hay una contraseña oculta y no la lee; destapada, la lee. Cada contraseña nueva vuelve a nacer tapada.
 *
 * <p>«Copiar» usa el portapapeles y funciona tapada: copia el valor real sin pintarlo. Si el navegador no lo
 * deja —sin permiso, en una página sin HTTPS, como por la red local—, la destapa, la deja seleccionada
 * para copiarla a mano y lo dice en la línea de estado, que va junto al recuadro y nunca dentro de un
 * aviso.
 *
 * <p>Con {@code translate="no"}: el traductor del navegador no debe tocarla —cambiaría letras o la
 * mandaría a su servicio— (revisión, 2026-12-18).
 */
@Component({
  selector: 'app-contrasena-generada',
  imports: [Icono],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div
      class="mt-2 flex flex-wrap items-center gap-x-1 gap-y-1 bg-white px-2 py-1.5 text-ink"
      data-contrasena-generada
    >
      <div class="min-w-0 flex-[999_1_12.5rem]">
        <p class="text-[0.6875rem] font-bold tracking-[0.1em] text-neutral-700 uppercase">
          Contraseña temporal
        </p>
        <!--
          Por grupos (QA, 2026-12-18): cada grupo con el guion que lo cierra es un bloque que no se parte,
          así que la línea solo se corta después de un guion, nunca dentro de un grupo. Tapada, cada grupo
          de puntos mide lo que mediría el suyo de letras —se mide en un lienzo, fuera del DOM—, y el
          recuadro tiene las mismas líneas tapado y destapado.
        -->
        @if (visible()) {
          <p
            #texto
            class="mt-0.5 text-[1.375rem] font-extrabold tracking-[0.04em] tabular-nums select-all"
            data-contrasena
            translate="no"
          >
            @for (grupo of grupos(); track $index; let ultimo = $last) {
              <span class="inline-block max-w-full [overflow-wrap:anywhere]">{{ grupo }}</span>
              @if (!ultimo) {
                <wbr />
              }
            }
          </p>
        } @else {
          <!-- Tapada: puntos del mismo largo para el ojo, y para el lector solo que está oculta. -->
          <p
            #puntos
            class="mt-0.5 text-[1.375rem] font-extrabold tracking-[0.04em] tabular-nums"
            data-contrasena-oculta
            translate="no"
          >
            <span aria-hidden="true">
              @for (grupo of grupos(); track $index; let ultimo = $last) {
                <span class="inline-block max-w-full overflow-hidden" data-grupo-de-puntos>{{
                  '•'.repeat(grupo.length)
                }}</span>
                @if (!ultimo) {
                  <wbr />
                }
              }
            </span>
            <span class="sr-only">Contraseña oculta</span>
          </p>
        }
      </div>
      <button class="boton-plano min-h-tactil" type="button" data-mostrar (click)="alternar()">
        <svg [icono]="visible() ? 'ojo-tachado' : 'ojo'"></svg>
        {{ visible() ? 'Ocultar' : 'Mostrar' }}
      </button>
      <button class="boton-suave min-h-tactil" type="button" data-copiar (click)="copiar()">
        <svg icono="copiar"></svg>
        Copiar
      </button>
    </div>
    <p class="mt-1 text-sm font-semibold text-paper" role="status" data-copiado>{{ estado() }}</p>
    <p class="mt-1 text-sm text-neutral-300">
      <b class="text-paper">Désela ahora: no se vuelve a mostrar.</b> Al entrar con ella tendrá que
      elegir una nueva.
    </p>
  `,
})
export class ContrasenaGenerada {
  /** La contraseña, tal como la devolvió el servidor. */
  readonly contrasena = input.required<string>();

  /** A la vista o tapada. Cada contraseña nueva nace tapada. */
  protected readonly visible = linkedSignal(() => {
    this.contrasena();

    return false;
  });

  /** Lo que dice la línea de estado; con una contraseña nueva, nada. */
  protected readonly estado = linkedSignal(() => {
    this.contrasena();

    return '';
  });

  /**
   * La contraseña en grupos, cada uno con el guion que lo cierra: «Abcd-Efgh-Jkmn-Pqrs» da «Abcd-»,
   * «Efgh-», «Jkmn-» y «Pqrs». Solo se parte entre grupos. Sin guiones, un solo grupo.
   */
  protected readonly grupos = computed(() => this.contrasena().match(/[^-]*-|[^-]+$/g) ?? []);

  private readonly puntos = viewChild<ElementRef<HTMLElement>>('puntos');
  private lienzo: CanvasRenderingContext2D | null | undefined;

  private readonly texto = viewChild<ElementRef<HTMLElement>>('texto');
  private readonly injector = inject(Injector);

  constructor() {
    // Tapada, cada grupo de puntos toma el ancho de su grupo de letras, para que el recuadro no salte.
    afterRenderEffect(() => this.igualarPuntos(this.puntos()?.nativeElement, this.grupos()));
  }

  protected alternar(): void {
    this.visible.update((visible) => !visible);
  }

  protected async copiar(): Promise<void> {
    try {
      // Sin portapapeles (una página sin HTTPS, un navegador viejo) cae en el mismo camino que un rechazo.
      await navigator.clipboard.writeText(this.contrasena());
      this.estado.set('Copiada.');
    } catch {
      // Para copiarla a mano tiene que estar a la vista: se destapa y, ya pintada, se selecciona.
      this.visible.set(true);
      afterNextRender(() => this.seleccionar(), { injector: this.injector });
      this.estado.set('No se pudo copiar: quedó a la vista y seleccionada, cópiela a mano.');
    }
  }

  /**
   * Da a cada grupo de puntos el ancho que tendría su grupo de letras, con la letra y el espaciado del
   * propio párrafo. Se mide en un lienzo que no está en el DOM: la contraseña no se pinta en ningún sitio.
   * Sin lienzo (el entorno de pruebas) los puntos se quedan con su ancho.
   */
  private igualarPuntos(parrafo: HTMLElement | undefined, grupos: readonly string[]): void {
    if (!parrafo) {
      return;
    }

    if (this.lienzo === undefined) {
      this.lienzo = document.createElement('canvas').getContext('2d');
    }
    const lienzo = this.lienzo;

    if (!lienzo) {
      return;
    }

    const estilo = getComputedStyle(parrafo);
    lienzo.font = `${estilo.fontWeight} ${estilo.fontSize} ${estilo.fontFamily}`;
    lienzo.letterSpacing = estilo.letterSpacing === 'normal' ? '0px' : estilo.letterSpacing;

    parrafo.querySelectorAll<HTMLElement>('[data-grupo-de-puntos]').forEach((puntos, i) => {
      puntos.style.width = `${Math.ceil(lienzo.measureText(grupos[i] ?? '').width)}px`;
    });
  }

  private seleccionar(): void {
    const texto = this.texto()?.nativeElement;
    const seleccion = window.getSelection();

    if (!texto || !seleccion) {
      return;
    }

    seleccion.removeAllRanges();
    seleccion.selectAllChildren(texto);
  }
}

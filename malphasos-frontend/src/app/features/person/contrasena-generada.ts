import {
  afterNextRender,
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
        @if (visible()) {
          <p
            #texto
            class="mt-0.5 text-[1.375rem] font-extrabold tracking-[0.04em] break-all tabular-nums select-all"
            data-contrasena
            translate="no"
            [textContent]="contrasena()"
          ></p>
        } @else {
          <!-- Tapada: puntos del mismo largo para el ojo, y para el lector solo que está oculta. -->
          <p
            class="mt-0.5 text-[1.375rem] font-extrabold tracking-[0.04em] break-all tabular-nums"
            data-contrasena-oculta
            translate="no"
          >
            <span aria-hidden="true">{{ puntos() }}</span>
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

  /** Lo que se ve tapada: tantos puntos como caracteres, para que el recuadro no cambie de ancho. */
  protected readonly puntos = computed(() => '•'.repeat(this.contrasena().length));

  private readonly texto = viewChild<ElementRef<HTMLElement>>('texto');
  private readonly injector = inject(Injector);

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

import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { Icono } from '../../shared/icono/icono';

/**
 * La contraseña temporal que acaba de generar el servidor, enseñada una vez con «Copiar» (2026-12-18,
 * cambio 2 de la revisión antes de producción, maquetas «Persona-Estados» y «Alta-Estados»).
 *
 * <p>Va sobre la franja de tinta de quien la usa —el acceso de la ficha, el final de un alta—: un recuadro
 * blanco con la contraseña y el botón, y debajo lo que hay que hacer con ella.
 *
 * <p><b>No la guarda nadie más que la señal de quien la pinta</b>: esta pieza la recibe como entrada y no la
 * escribe en ningún sitio —ni en la consola, ni en el almacenamiento, ni en la dirección—. Cuando quien la
 * pinta la suelta, al cerrar la ventana o al salir de la ficha, desaparece.
 *
 * <p>«Copiar» usa el portapapeles. Si el navegador no lo deja —sin permiso, en una página sin HTTPS—, deja
 * la contraseña seleccionada para copiarla a mano y lo dice en la línea de estado, que va junto al
 * recuadro y nunca dentro de un aviso.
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
      class="mt-2 flex flex-wrap items-center gap-x-2 gap-y-1 bg-white px-2 py-1.5 text-ink"
      data-contrasena-generada
    >
      <div class="min-w-0 flex-[999_1_12.5rem]">
        <p class="text-[0.6875rem] font-bold tracking-[0.1em] text-neutral-700 uppercase">
          Contraseña temporal
        </p>
        <p
          #texto
          class="mt-0.5 text-[1.375rem] font-extrabold tracking-[0.04em] break-all tabular-nums select-all"
          data-contrasena
          translate="no"
          [textContent]="contrasena()"
        ></p>
      </div>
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

  protected readonly estado = signal('');

  private readonly texto = viewChild.required<ElementRef<HTMLElement>>('texto');

  protected async copiar(): Promise<void> {
    try {
      // Sin portapapeles (una página sin HTTPS, un navegador viejo) cae en el mismo camino que un rechazo.
      await navigator.clipboard.writeText(this.contrasena());
      this.estado.set('Copiada.');
    } catch {
      this.seleccionar();
      this.estado.set('No se pudo copiar: quedó seleccionada para copiarla a mano.');
    }
  }

  private seleccionar(): void {
    const seleccion = window.getSelection();

    seleccion?.removeAllRanges();
    seleccion?.selectAllChildren(this.texto().nativeElement);
  }
}

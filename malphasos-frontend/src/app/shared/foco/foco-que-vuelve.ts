import { ElementRef, Injector, afterNextRender, inject } from '@angular/core';

/**
 * El foco de una ventana que se abre sobre una pantalla: recuerda quién lo tenía al abrirla y se lo devuelve
 * al cerrarla (WCAG 2.4.3). Si quien la abrió ya no está —o no va a seguir estando, como «Pasar equipos a
 * otra área» cuando el área quedó vacía—, lo lleva a {@code siNo}, dentro de la pantalla.
 *
 * <p>Se crea en un campo del componente, que es donde hay contexto de inyección:
 * {@code private readonly foco = new FocoQueVuelve();}.
 */
export class FocoQueVuelve {
  private readonly injector = inject(Injector);
  private readonly anfitrion = inject<ElementRef<HTMLElement>>(ElementRef);
  private quien: HTMLElement | null = null;

  /** Lo que tiene el foco ahora, para devolvérselo después. */
  recordar(): void {
    const activo = document.activeElement;
    this.quien = activo instanceof HTMLElement && activo !== document.body ? activo : null;
  }

  /**
   * Devuelve el foco cuando la pantalla se haya pintado: a quien lo tenía si {@code quienSigue} y sigue en la
   * página; si no, al primero de {@code siNo} que exista dentro de la pantalla, en ese orden.
   */
  devolver(quienSigue = true, siNo: string | readonly string[] = '[data-resultado]'): void {
    const alternativas = typeof siNo === 'string' ? [siNo] : siNo;
    const quien = this.quien;
    this.quien = null;
    afterNextRender(
      () => {
        if (quienSigue && quien?.isConnected) {
          quien.focus();
        } else {
          const raiz = this.anfitrion.nativeElement;
          alternativas
            .map((selector) => raiz.querySelector<HTMLElement>(selector))
            .find((elemento) => !!elemento)
            ?.focus();
        }
      },
      { injector: this.injector },
    );
  }
}

import { afterNextRender, DestroyRef, Directive, ElementRef, inject, output } from '@angular/core';

/**
 * Avisa cuando su elemento está a punto de entrar en pantalla: es el scroll infinito (2026-12-04).
 *
 * <p>Se pone en lo que va al final de una lista que se pinta por tandas —en la de órdenes, el botón «Ver
 * 15 más»— y la lista añade la siguiente al oír {@code appAlLlegar}. El aviso llega con 400 px de
 * adelanto, para que la tanda nueva esté pintada antes de que se vea el final.
 *
 * <p><b>El elemento sigue siendo un botón que se pulsa</b>: sin {@code IntersectionObserver} —un
 * navegador viejo, o el entorno de pruebas— la directiva no hace nada y la lista se recorre pulsándolo,
 * igual que quien navega con el teclado o con un lector de pantalla.
 */
@Directive({ selector: '[appAlLlegar]' })
export class AlLlegar {
  readonly appAlLlegar = output<void>();

  constructor() {
    const elemento = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
    const destroyRef = inject(DestroyRef);

    afterNextRender(() => {
      if (typeof IntersectionObserver === 'undefined') {
        return;
      }

      let vivo = true;
      const observador = new IntersectionObserver(
        (entradas) => {
          if (!entradas.some((entrada) => entrada.isIntersecting)) {
            return;
          }

          this.appAlLlegar.emit();
          // Solo avisa al entrar: si con la tanda nueva sigue a la vista —una pantalla alta—, no volvería
          // a avisar. Observarlo de nuevo, ya pintada la tanda, da un aviso con su estado de ahora.
          observador.unobserve(elemento);
          setTimeout(() => vivo && observador.observe(elemento));
        },
        { rootMargin: '0px 0px 400px 0px' },
      );
      observador.observe(elemento);
      destroyRef.onDestroy(() => {
        vivo = false;
        observador.disconnect();
      });
    });
  }
}

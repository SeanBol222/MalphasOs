import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { ResultadoDePasar, frasesDelResultado } from './ventana-pasar-equipos';

/**
 * Lo que dice una ficha al terminar algo sobre sus áreas —sobre todo, al pasar equipos a otra área (maqueta
 * «Area-Pasar-Resultado»)—. La usan la ficha de la sede y la del área.
 *
 * <p>Es una línea de estado ({@code role="status"}) que existe siempre y nace vacía, para que el lector de
 * pantalla anuncie lo que entre (WCAG 4.1.3), y nunca va dentro de un aviso de error. Lo dicho lleva
 * {@code tabindex="-1"} y {@code data-resultado}: ahí va el foco si el botón que abrió la ventana se fue.
 */
@Component({
  selector: 'app-resultado-de-pasar',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div role="status">
      @if (frases(); as dicho) {
        <div
          class="border border-l-4 border-neutral-300 border-l-ink bg-white px-2 py-1.5 [overflow-wrap:anywhere]"
          tabindex="-1"
          data-resultado
        >
          <p>
            <b>{{ dicho.titular }}</b> {{ dicho.queda }}
          </p>
          @if (dicho.rechazos.length) {
            <p class="mt-1 font-semibold">
              {{ dicho.rechazos.length === 1 ? 'No pasó:' : 'No pasaron:' }}
            </p>
            <ul class="list-disc pl-3">
              @for (rechazo of dicho.rechazos; track $index) {
                <li>{{ rechazo }}</li>
              }
            </ul>
          }
          @if (dicho.sinConfirmar) {
            <p class="mt-1 font-semibold" data-sin-confirmar>{{ dicho.sinConfirmar }}</p>
          }
          @if (dicho.incompleto) {
            <p class="mt-1 font-semibold">{{ dicho.incompleto }}</p>
          }
        </div>
      } @else if (mensaje()) {
        <p
          class="border border-l-4 border-neutral-300 border-l-ink bg-white px-2 py-1.5 [overflow-wrap:anywhere]"
          tabindex="-1"
          data-resultado
        >
          {{ mensaje() }}
        </p>
      }
    </div>
  `,
})
export class ResultadoDePasarEquipos {
  /** Lo que respondió el traslado, si lo último fue pasar equipos. */
  readonly resultado = input<ResultadoDePasar | null>(null);
  /** O una frase suelta, si lo último fue otra cosa: «Se cerró el área Almacén.» */
  readonly mensaje = input('');

  protected readonly frases = computed(() => {
    const resultado = this.resultado();

    return resultado ? frasesDelResultado(resultado) : null;
  });
}

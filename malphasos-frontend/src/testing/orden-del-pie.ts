import { expect } from 'vitest';

/**
 * Lo que el pie de tinta (2026-12-17, cambio 5) no debía cambiar y jsdom no deja ver solo: a qué botón
 * envía Intro y en qué orden llega el tabulador. jsdom no hace el envío implícito de un formulario ni
 * mueve el foco con el tabulador, así que se comprueba lo que el navegador usa para decidirlo: el primer
 * botón de enviar del formulario y el orden del documento.
 */

const CONTROLES =
  'a[href], button, input:not([type="hidden"]), select, textarea, [tabindex]:not([tabindex="-1"])';

/**
 * El botón con el que Intro en un campo envía el formulario: el primero de enviar en el orden del
 * documento (HTML, «implicit submission»). Si está apagado, Intro no envía.
 */
export function botonPorDefecto(formulario: HTMLFormElement): HTMLElement | null {
  return (
    [...formulario.elements].find(
      (control): control is HTMLElement =>
        (control instanceof HTMLButtonElement && control.type === 'submit') ||
        (control instanceof HTMLInputElement && ['submit', 'image'].includes(control.type)),
    ) ?? null
  );
}

/** Los controles de {@code dentro} en el orden en que los recorre el tabulador. */
export function ordenDeTabulacion(dentro: ParentNode): HTMLElement[] {
  const controles = [...dentro.querySelectorAll<HTMLElement>(CONTROLES)].filter(
    (control) => control.getAttribute('tabindex') !== '-1',
  );

  // Con un tabindex positivo el orden deja de ser el del documento, y esta cuenta no valdría.
  expect(controles.filter((control) => Number(control.getAttribute('tabindex')) > 0)).toEqual([]);

  return controles;
}

/**
 * Que el tabulador pase por {@code campo} antes que por los botones del pie y que esos botones sean
 * los últimos de la ventana, en el orden de {@code botones}.
 */
export function esperarCampoYLuegoElPie(
  dentro: ParentNode,
  campo: HTMLElement,
  botones: HTMLElement[],
): void {
  const orden = ordenDeTabulacion(dentro);

  const texto = (control: HTMLElement) => control.textContent?.replace(/\s+/g, ' ').trim();

  expect(orden.indexOf(campo)).toBeGreaterThan(-1);
  // Por texto, para que el fallo diga qué quedó al final; y por identidad, que es lo que cuenta.
  expect(orden.slice(-botones.length).map(texto)).toEqual(botones.map(texto));
  expect(orden.slice(-botones.length).every((control, i) => control === botones[i])).toBe(true);
  expect(orden.indexOf(campo)).toBeLessThan(orden.indexOf(botones[0]));
}

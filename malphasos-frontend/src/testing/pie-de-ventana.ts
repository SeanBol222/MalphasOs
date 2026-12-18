import { expect } from 'vitest';

/**
 * Lo que las pruebas de cada ventana comprueban de su pie (2026-12-17, cambio 5 de la revisión antes de
 * producción): la franja de abajo con los botones finales va en tinta, el principal en rojo y los demás
 * claros, y «Guardar» lleva el disquete.
 *
 * <p>Fija las clases, no las medidas: jsdom no calcula colores ni tamaños, y que el resultado se vea como
 * la maqueta se mira en el navegador.
 */

/** El botón o enlace cuyo texto es exactamente {@code texto}, dentro de {@code dentro}. */
export function botonDe(dentro: ParentNode, texto: string): HTMLElement {
  const boton = [...dentro.querySelectorAll<HTMLElement>('button, a')].find(
    (control) => control.textContent?.replace(/\s+/g, ' ').trim() === texto,
  );

  if (!boton) {
    throw new Error(`No hay ningún botón «${texto}»`);
  }

  return boton;
}

/**
 * El pie de tinta que contiene al botón {@code principal}; falla si el botón no está en uno, o si algo
 * puede estropear la tinta: una utilidad de fondo, de color de letra o de borde en el propio pie gana a
 * la clase común —las utilidades van después en la cascada— y el pie saldría, por ejemplo, blanco con la
 * letra clara sin que la clase lo dijera. Lo mismo un color escrito a mano en lo que acompaña a los
 * botones: el color lo pone la clase, medido.
 */
export function pieDeTinta(dentro: ParentNode, principal: string): HTMLElement {
  const pie = botonDe(dentro, principal).closest<HTMLElement>('.pie-de-ventana');

  if (!pie) {
    throw new Error(`«${principal}» no está en un pie de tinta`);
  }

  const pisan = [...pie.classList].filter((clase) =>
    /^([\w-]+:)*(bg|text|border)(-|$)/.test(clase),
  );
  expect(pisan, 'el pie no lleva utilidades de fondo, letra ni borde').toEqual([]);

  const acompanan = [...pie.querySelectorAll<HTMLElement>('*')].filter(
    (el) => !el.closest('button, a') && !(el instanceof SVGElement),
  );
  for (const el of acompanan) {
    const colores = [...el.classList].filter((clase) =>
      /^([\w-]+:)*(bg|text)-(ink|paper|white|black|neutral-\d+|accent(-\d+)?)$/.test(clase),
    );
    expect(colores, `«${el.textContent?.trim()}» no lleva color escrito a mano`).toEqual([]);
  }

  return pie;
}

/**
 * Comprueba un pie de tinta: {@code principal} es el fuerte, en rojo; {@code claros} son claros; y si
 * {@code disquete}, el principal lleva el icono del disquete (y si no, no lo lleva).
 */
export function esperarPieDeTinta(
  dentro: ParentNode,
  {
    principal,
    claros,
    disquete = false,
  }: { principal: string; claros: string[]; disquete?: boolean },
): HTMLElement {
  const pie = pieDeTinta(dentro, principal);
  const fuerte = botonDe(pie, principal);

  expect(fuerte.classList).toContain('boton-fuerte');
  expect(fuerte.classList).not.toContain('boton-primario');
  // Un solo botón rojo a la vez (R25).
  expect(pie.querySelectorAll('.boton-fuerte, .boton-primario')).toHaveLength(1);
  expect(fuerte.querySelector('[data-icono="disquete"]') !== null).toBe(disquete);

  for (const texto of claros) {
    const claro = botonDe(pie, texto);

    expect(claro.classList).toContain('boton-claro');
    expect(claro.classList).not.toContain('boton-secundario');
  }

  // Sobre la tinta no queda ninguno de los botones pensados para el blanco.
  expect(
    pie.querySelector('.boton-secundario, .boton-primario, .boton-suave, .boton-plano'),
  ).toBeNull();

  return pie;
}

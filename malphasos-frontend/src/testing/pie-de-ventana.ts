import { expect } from 'vitest';
import { NombreDeIcono } from '../app/shared/icono/icono';

/**
 * Lo que las pruebas de cada ventana comprueban de su pie (2026-12-17, cambio 5 de la revisión antes de
 * producción): la franja de abajo con los botones finales va en tinta, el principal en rojo y los demás
 * claros, y «Guardar» lleva el disquete.
 *
 * <p>Fija las clases, no las medidas: jsdom no calcula colores ni tamaños, y que el resultado se vea como
 * la maqueta se mira en el navegador.
 *
 * <p>Desde el 2026-12-18 (decisión del usuario) cada botón del pie lleva su icono a la izquierda del texto,
 * como en las maquetas: decorativo, de modo que el nombre que lee un lector de pantalla sigue siendo el
 * texto del botón. Nunca un chulo.
 */

/** Lo que reparte el ancho de los botones de un grupo: una rejilla o un reparto entre los hijos. */
const REPARTO_DE_GRUPO = /^([\w-]+:)*(grid|grid-cols-.+|\[&>\*\]:.+)$/;

/** Lo que reparte el ancho de un botón: crecer, encoger, una base o una fracción del ancho. */
const REPARTO_DE_BOTON =
  /^([\w-]+:)*(flex-(\d+|auto|initial|none|\[.+\])|grow(-.+)?|shrink(-.+)?|basis-.+|w-(\d+\/\d+|\[.+\]|\d+))$/;

/** Las utilidades de letra que no son de color: tamaño, alineación, corte y ajuste. */
const LETRA_SIN_COLOR =
  /^text-(xs|sm|base|lg|\d*xl|left|center|right|justify|start|end|wrap|nowrap|balance|pretty|ellipsis|clip|\[\d[\d.]*(px|rem|em)\])$/;

/** Una utilidad que pone un color de fondo o de letra, de cualquier paleta o arbitrario. */
function esColorEscrito(clase: string): boolean {
  const sinVariante = clase.replace(/^([\w-]+:)*/, '');

  if (sinVariante.startsWith('bg-')) {
    return true;
  }

  return sinVariante.startsWith('text-') && !LETRA_SIN_COLOR.test(sinVariante);
}

/** Lo que se desplaza, con cualquiera de las utilidades que lo hacen. */
const SE_DESPLAZA = '.overflow-auto, .overflow-y-auto, .overflow-scroll, .overflow-y-scroll';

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

  // En un teléfono el reparto lo pone la clase —«Cancelar» con su ancho, el principal con el resto, y
  // nunca un rótulo en dos líneas—: un reparto escrito a mano, con cualquier variante, lo pisaría (QA y
  // revisión, 2026-12-18). Un botón solo puede ir a todo el ancho (w-full), que es lo que ya hace.
  const grupos = [pie, ...pie.querySelectorAll<HTMLElement>(':scope > div')];
  const botones = [...pie.querySelectorAll<HTMLElement>('button, a')];
  const repartos = [
    ...grupos.flatMap((el) => [...el.classList].filter((c) => REPARTO_DE_GRUPO.test(c))),
    ...botones.flatMap((el) => [...el.classList].filter((c) => REPARTO_DE_BOTON.test(c))),
  ];
  expect(repartos, 'el reparto de los botones lo pone .pie-de-ventana').toEqual([]);

  // Ningún color escrito a mano en el pie, en lo que acompaña a los botones ni en los botones: cualquier
  // utilidad de fondo, y de letra salvo las de tamaño, alineación y corte.
  const pintados = [...pie.querySelectorAll<HTMLElement>('*')].filter(
    (el) => !(el instanceof SVGElement),
  );
  for (const el of pintados) {
    const colores = [...el.classList].filter((clase) => esColorEscrito(clase));
    expect(colores, `«${el.textContent?.trim()}» no lleva color escrito a mano`).toEqual([]);
  }

  return pie;
}

/**
 * Comprueba un pie de tinta: {@code principal} es el fuerte, en rojo; {@code claros} son claros; si
 * {@code disquete}, el principal lleva el icono del disquete (y si no, no lo lleva); y cada botón, el
 * icono que dice {@code iconos}, obligatorio: un pie nuevo no puede olvidarlos.
 */
export function esperarPieDeTinta(
  dentro: ParentNode,
  {
    principal,
    claros,
    disquete = false,
    iconos,
  }: {
    principal: string;
    claros: string[];
    disquete?: boolean;
    /** El icono de cada botón del pie, por su texto exacto: todos los del pie, ni uno más. */
    iconos: Record<string, NombreDeIcono>;
  },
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
  esperarIconos(pie, iconos);

  return pie;
}

/**
 * Cada botón del pie empieza por el icono que se le pide, y no hay ninguno sin él: la lista nombra a todos
 * los del pie por su texto exacto. El icono es decorativo —oculto al lector de pantalla, sin título— y
 * el botón no tiene más nombre que su texto.
 */
export function esperarIconos(pie: HTMLElement, iconos: Record<string, NombreDeIcono>): void {
  const botones = [...pie.querySelectorAll<HTMLElement>('button, a')];
  const texto = (boton: HTMLElement) => boton.textContent?.replace(/\s+/g, ' ').trim() ?? '';

  expect(botones.map(texto).sort(), 'la lista nombra todos los botones del pie').toEqual(
    Object.keys(iconos).sort(),
  );
  for (const boton of botones) {
    const icono = boton.firstElementChild;

    expect(icono?.tagName.toLowerCase(), `«${texto(boton)}» empieza por su icono`).toBe('svg');
    expect(icono!.getAttribute('data-icono'), `el icono de «${texto(boton)}»`).toBe(
      iconos[texto(boton)],
    );
    // El tamaño y el data-icono los pone la pieza común: si faltan, el componente no la importó y el
    // <svg icono="…"> se quedó en un SVG vacío, cosa que la plantilla no avisa sin strictTemplates.
    expect(icono!.getAttribute('viewBox'), `«${texto(boton)}»: ¿falta Icono en los imports?`).toBe(
      '0 0 24 24',
    );
    expect(icono!.getAttribute('aria-hidden')).toBe('true');
    expect(icono!.querySelector('title')).toBeNull();
    expect(boton.querySelectorAll('svg')).toHaveLength(1);
    // El nombre accesible es el texto: nada lo sustituye ni lo amplía.
    expect(boton.hasAttribute('aria-label'), `«${texto(boton)}» sin aria-label`).toBe(false);
    expect(boton.hasAttribute('aria-labelledby')).toBe(false);
  }
}

/**
 * El pie queda al fondo de la ventana aunque lo de dentro sea poco, y fuera de lo que se desplaza.
 *
 * <p>Dos hallazgos de QA lo explican. El 2026-12-18, en «Añadir equipos» el pie colgaba a media altura con
 * una franja blanca debajo: un {@code min-h-full} contra un padre sin alto no vale nada, y lo que lo
 * sostiene es una cadena de {@code flex-col} con {@code flex-1} y {@code min-h-0}. Y ese mismo día, con
 * el contenido largo, el pie pegado ({@code sticky}) dentro de lo que se desplaza se quedaba 15 px corto
 * por la derecha y la barra de desplazamiento corría blanca a su lado. Así que lo que se desplaza es un
 * hermano del pie, que crece, y el pie va fuera, sin pegarse: como en las ventanas del reporte.
 *
 * <p>La cadena va desde el padre del pie hasta {@code hasta}, sin incluirlo: la raíz del componente cuando
 * el formulario se monta solo, o, sin él, el diálogo.
 */
export function esperarPieAlFondo(pie: HTMLElement, hasta?: Element): void {
  const padre = pie.parentElement!;

  expect(padre.closest(SE_DESPLAZA), 'el pie no está dentro de lo que se desplaza').toBeNull();
  expect(pie.classList.contains('sticky'), 'el pie no va pegado').toBe(false);

  const cuerpo = [...padre.children].find(
    (hermano) => hermano !== pie && hermano.matches(SE_DESPLAZA),
  );
  expect(cuerpo, 'lo que se desplaza es un hermano del pie').toBeDefined();
  expect(cuerpo!.classList).toContain('flex-1');
  expect(cuerpo!.classList).toContain('min-h-0');
  expect(cuerpo!.querySelector('.pie-de-ventana')).toBeNull();

  const tope = hasta ?? pie.closest('[role="dialog"]');
  expect(tope, 'la cadena llega a la ventana').not.toBeNull();
  for (let el: HTMLElement | null = padre; el && el !== tope; el = el.parentElement) {
    const quien = `<${el.tagName.toLowerCase()} class="${el.className}">`;

    for (const clase of ['flex', 'flex-col', 'flex-1', 'min-h-0']) {
      expect(el.classList.contains(clase), `${quien} lleva ${clase}`).toBe(true);
    }
    expect(el.matches(SE_DESPLAZA), `${quien} no se desplaza`).toBe(false);
  }
}

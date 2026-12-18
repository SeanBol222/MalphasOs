import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

/**
 * El sistema de diseño, contrastado contra el Manual de Marca.
 *
 * <p>Es el equivalente de {@code RealmAuthorityContractTest} del backend: un
 * invariante estructural, no un caso. Allí se comparaba el vocabulario del
 * código con el del realm; aquí se comparan los tokens con lo que el manual
 * declara, y sus contrastes con lo que WCAG AA exige.
 *
 * <p><b>Esta prueba habría encontrado sola el defecto del botón.</b> El manual
 * describe la acción principal como «relleno acento»; con el acento de marca
 * la etiqueta da 3,76:1 y no alcanza AA. Se descubrió midiendo a mano al
 * escribir la declaración de diseño. A partir de aquí lo dice la batería.
 */

const TOKENS = leerTokens();

/** Los hexadecimales que el Manual de Marca v1.0 declara, apartado 05 — Color. */
const MANUAL = {
  ink: '#201e1d',
  paper: '#f3f2f2',
  'brand-black': '#2d2b2b',
  accent: '#ec3013',
  'accent-700': '#ae1800',
} as const;

/** Umbrales de WCAG 2.1 AA. */
const AA_TEXTO = 4.5;
const AA_NO_TEXTO = 3;

describe('Sistema de diseño', () => {
  describe('Los tokens dicen lo que el manual de marca dice', () => {
    it.each(Object.entries(MANUAL))('%s vale %s', (nombre, hex) => {
      expect(TOKENS[`--color-${nombre}`]).toBe(hex);
    });

    it('el paso 600 del acento y el acento de marca son el mismo color', () => {
      // No son dos decisiones: el acento ES un paso de su propia escala.
      expect(TOKENS['--color-accent-600']).toBe(TOKENS['--color-accent']);
    });

    it('el paso 900 de la neutra y el negro de marca son el mismo color', () => {
      expect(TOKENS['--color-neutral-900']).toBe(TOKENS['--color-brand-black']);
    });
  });

  describe('Contraste, que es lo que el manual no podía comprobar solo', () => {
    it('el texto sobre papel cumple AA con holgura', () => {
      expect(contraste(TOKENS['--color-ink'], TOKENS['--color-paper'])).toBeGreaterThanOrEqual(
        AA_TEXTO,
      );
    });

    it('el texto en acento cumple AA usando el paso 700, que es para lo que existe', () => {
      expect(
        contraste(TOKENS['--color-accent-700'], TOKENS['--color-paper']),
      ).toBeGreaterThanOrEqual(AA_TEXTO);
    });

    it('la etiqueta de la accion principal cumple AA sobre el relleno del paso 700', () => {
      // El caso que el manual no nombra. Es el control mas repetido de la
      // aplicacion: si esto se rompe, la aplicacion entera deja de ser AA.
      expect(contraste(TOKENS['--color-paper'], TOKENS['--color-accent-700'])).toBeGreaterThanOrEqual(
        AA_TEXTO,
      );
    });

    it('el acento de marca sirve para bordes y foco, que es donde el manual lo pone', () => {
      // Umbral de elemento no textual: 3,0.
      expect(contraste(TOKENS['--color-accent'], TOKENS['--color-paper'])).toBeGreaterThanOrEqual(
        AA_NO_TEXTO,
      );
    });

    it('y NO sirve para texto, que es la razon de que el paso 700 exista', () => {
      // Prueba a la inversa, y es deliberada: fija el *motivo* de una regla,
      // no solo la regla. Si alguien aclarara u oscureciera el acento de marca
      // hasta que pasara AA, esta prueba caeria avisando de que la separacion
      // entre accent y accent-700 ya no tiene razon de ser.
      expect(contraste(TOKENS['--color-accent'], TOKENS['--color-paper'])).toBeLessThan(AA_TEXTO);
    });
  });

  describe('Las piezas comunes de las pantallas (2026-10-10)', () => {
    const regla = (clase: string) => {
      const css = leerHojaDeEstilos();
      // Con la sangria de primer nivel: `.tabla` aparece tambien anidada dentro de `.superficie`.
      const inicio = css.indexOf(`\n  .${clase} {`);

      expect(inicio, `la clase .${clase} existe`).toBeGreaterThan(-1);

      return css.slice(inicio, css.indexOf('\n  }\n', inicio));
    };

    it('el botón principal se rellena con accent-700 y no con el acento de marca', () => {
      // Es la misma decision que el contraste de arriba, ahora en un solo sitio: hasta el 2026-10-10
      // se escribia en 47 botones, y uno con bg-accent no lo habria detectado nadie.
      expect(regla('boton-primario')).toContain('var(--color-accent-700)');
      expect(regla('boton-primario')).not.toMatch(/var\(--color-accent\)/);
    });

    it('las cabeceras de tabla se leen sobre su fondo con AA', () => {
      expect(regla('tabla')).toContain('color: var(--color-neutral-700)');
      expect(regla('tabla')).toContain('background-color: var(--color-neutral-100)');
      expect(
        contraste(TOKENS['--color-neutral-700'], TOKENS['--color-neutral-100']),
      ).toBeGreaterThanOrEqual(AA_TEXTO);
    });

    it('el texto de un botón desactivado se sigue leyendo', () => {
      // WCAG exime a los controles desactivados, pero un boton ilegible no dice por que no se puede
      // pulsar. Con neutral-700 daba 4,4:1; con neutral-800 pasa.
      expect(regla('boton-primario')).toContain('color: var(--color-neutral-800)');
      expect(
        contraste(TOKENS['--color-neutral-800'], TOKENS['--color-neutral-300']),
      ).toBeGreaterThanOrEqual(AA_TEXTO);
    });

    it('el botón secundario desactivado no cambia al pasar el ratón: tampoco con aria-disabled', () => {
      // «Volver a guardar» se marca aria-disabled y no disabled mientras va, para no perder el foco: un
      // hover que lo iluminara invitaría a pulsar lo que no hace nada.
      expect(regla('boton-secundario')).toContain(
        "&:hover:not(:disabled, [aria-disabled='true']) {",
      );
      expect(regla('boton-secundario')).not.toMatch(/&:hover\s*\{/);
    });

    it('los botones de la ficha de la orden: el fuerte en accent-700, y apagados sin fondo pero legibles (D4)', () => {
      const css = leerHojaDeEstilos();
      const inicio = css.indexOf('\n  .boton-suave,\n');
      const comun = css.slice(inicio, css.indexOf('\n  }\n', inicio));

      expect(inicio, 'la regla común de los tres existe').toBeGreaterThan(-1);
      expect(comun).toContain('border: 0;');
      // Apagado no lleva fondo: solo el icono y el texto en gris, que se sigue leyendo sobre blanco.
      expect(comun).toContain('background-color: transparent;');
      expect(comun).toContain('color: var(--color-neutral-700);');
      expect(contraste(TOKENS['--color-neutral-700'], '#ffffff')).toBeGreaterThanOrEqual(AA_TEXTO);
      expect(regla('boton-fuerte')).toContain('var(--color-accent-700)');
      expect(regla('boton-fuerte')).not.toMatch(/var\(--color-accent\)/);
      for (const clase of ['boton-suave', 'boton-plano', 'boton-fuerte']) {
        expect(regla(clase)).toContain("&:hover:not(:disabled, [aria-disabled='true']) {");
      }
    });

    it('el pie de las ventanas es de tinta, y lo que va en él se lee con AA (cambio 5)', () => {
      expect(regla('pie-de-ventana')).toContain('background-color: var(--color-ink);');
      expect(regla('pie-de-ventana')).toContain('color: var(--color-paper);');
      // El claro: letra de papel sobre la tinta, 14,9:1.
      expect(regla('boton-claro')).toContain('color: var(--color-paper);');
      expect(regla('boton-claro')).toContain('background-color: transparent;');
      expect(contraste(TOKENS['--color-paper'], TOKENS['--color-ink'])).toBeGreaterThanOrEqual(
        AA_TEXTO,
      );
      // El rojo del principal sostiene su letra blanca también aquí: el relleno es el mismo.
      expect(contraste('#ffffff', TOKENS['--color-accent-700'])).toBeGreaterThanOrEqual(AA_TEXTO);
    });

    it('un botón apagado en el pie se sigue leyendo sobre la tinta, y con el gris de siempre no', () => {
      // Sobre blanco el apagado es neutral-700; sobre la tinta da 2,55:1, y por eso el pie lo cambia.
      expect(regla('pie-de-ventana')).toContain('color: var(--color-neutral-500);');
      expect(regla('boton-claro')).toContain('color: var(--color-neutral-500);');
      expect(
        contraste(TOKENS['--color-neutral-500'], TOKENS['--color-ink']),
      ).toBeGreaterThanOrEqual(AA_TEXTO);
      expect(contraste(TOKENS['--color-neutral-700'], TOKENS['--color-ink'])).toBeLessThan(
        AA_NO_TEXTO,
      );
    });

    it('lo que acompaña a los botones en el pie se lee con AA, y el gris y el rojo de siempre no', () => {
      // La leyenda de los obligatorios, la cuenta de lo marcado, un aviso: neutral-400, 8,27:1.
      expect(regla('pie-de-ventana')).toContain('color: var(--color-neutral-400);');
      expect(
        contraste(TOKENS['--color-neutral-400'], TOKENS['--color-ink']),
      ).toBeGreaterThanOrEqual(AA_TEXTO);
      // El asterisco: accent-500, 5,26:1. El accent-700 de las etiquetas da 2,32:1 sobre la tinta.
      expect(regla('pie-de-ventana')).toContain('color: var(--color-accent-500);');
      expect(contraste(TOKENS['--color-accent-500'], TOKENS['--color-ink'])).toBeGreaterThanOrEqual(
        AA_TEXTO,
      );
      expect(contraste(TOKENS['--color-accent-700'], TOKENS['--color-ink'])).toBeLessThan(
        AA_NO_TEXTO,
      );
    });

    it('un solo hueco entre los botones del pie, el de la maqueta: 8 px', () => {
      expect(regla('pie-de-ventana')).toContain('gap: 0.5rem;');
    });

    it('en el pie ningún rótulo se parte, y en un teléfono el principal toma lo que «Cancelar» deja', () => {
      // A 360 px las dos mitades dejaban 136 px por botón y «Guardar cambios» pasaba a dos líneas (QA).
      const pie = regla('pie-de-ventana');
      expect(pie).toContain('white-space: nowrap;');
      // Y ninguno se sale de la ventana: como mucho, el ancho de la fila.
      expect(pie).toMatch(
        /white-space: nowrap;\s*min-width: 0;\s*max-width: 100%;\s*overflow: hidden;/,
      );
      expect(pie).toContain('@media (width < 48rem)');
      expect(pie).toContain('flex-wrap: wrap;');
      expect(pie).toMatch(/& \.boton-claro \{\s*flex: 0 0 auto;/);
      // El grupo de los botones toma la fila entera, también donde la plantilla no lo dice.
      expect(pie).toMatch(/& > div \{\s*flex: 1 1 100%;\s*justify-content: flex-end;/);
      expect(pie).toMatch(/& \.boton-fuerte,[^{]*:only-child \{\s*flex: 1 0 auto;/);
    });

    it('el apagado del pie cubre también al botón que se apaga con aria-disabled (QA, 2026-12-18)', () => {
      // Un botón que no debe perder el foco mientras trabaja se apaga con aria-disabled y no con
      // disabled (WCAG 2.4.3), como «Volver a revisar» al cerrar un reporte. Sin esta parte del
      // selector, un fuerte apagado así en el pie caería en el gris de siempre, neutral-700: 2,55:1.
      expect(regla('pie-de-ventana')).toContain(
        "& :is(.boton-fuerte, .boton-claro):is(:disabled, [aria-disabled='true']) {",
      );
    });

    it('el foco en acento se ve sobre la tinta del pie', () => {
      expect(contraste(TOKENS['--color-accent'], TOKENS['--color-ink'])).toBeGreaterThanOrEqual(
        AA_NO_TEXTO,
      );
    });

    it('ninguna pieza común fija el área táctil: se escribe en cada control', () => {
      // Si min-height viviera dentro de .boton-primario, las pruebas que buscan min-h-tactil en
      // cada control dejarian de demostrar nada.
      for (const clase of [
        'boton-primario',
        'boton-secundario',
        'boton-suave',
        'boton-plano',
        'boton-fuerte',
        'boton-claro',
        'campo',
      ]) {
        expect(regla(clase)).not.toContain('min-height');
      }
    });
  });

  describe('Forma', () => {
    it('el espaciado base son 8 px, de modo que la escala no puede expresar 4', () => {
      // El manual manda multiplos de 8. Con la base en 0.5rem, p-1 son 8 px:
      // los 4 px dejan de ser escribibles con la escala.
      expect(TOKENS['--spacing']).toBe('0.5rem');
    });

    it('el area tactil minima son 44 px', () => {
      expect(TOKENS['--spacing-tactil']).toBe('2.75rem');
    });

    it('los radios de Tailwind quedan anulados: el manual exige radio cero', () => {
      const css = leerHojaDeEstilos();
      expect(css).toMatch(/--radius-\*:\s*initial/);
    });

    it('la familia tipografica es Archivo, con las sustitutas que el manual nombra', () => {
      const familia = TOKENS['--font-sans'];
      expect(familia).toContain('Archivo');
      expect(familia.indexOf('Helvetica Neue')).toBeLessThan(familia.indexOf('Arial'));
    });
  });
});

// ---------------------------------------------------------------------------

function leerHojaDeEstilos(): string {
  // Desde la raiz del proyecto y no desde import.meta.url: la prueba se
  // empaqueta antes de correr, y ahi esa URL apunta al bundle, no al fuente.
  return readFileSync(resolve(process.cwd(), 'src/styles.css'), 'utf8');
}

/** Los pares `--token: valor;` del bloque `@theme` de la hoja de estilos. */
function leerTokens(): Record<string, string> {
  const css = leerHojaDeEstilos();
  const bloque = css.slice(css.indexOf('@theme'), css.indexOf('@layer base'));
  const tokens: Record<string, string> = {};

  for (const [, nombre, valor] of bloque.matchAll(/(--[\w-]+):\s*([^;]+);/g)) {
    tokens[nombre] = valor.trim();
  }

  return tokens;
}

/** Relación de contraste de WCAG 2.1 entre dos colores hexadecimales. */
function contraste(a: string, b: string): number {
  const [alta, baja] = [luminancia(a), luminancia(b)].sort((x, y) => y - x);

  return (alta + 0.05) / (baja + 0.05);
}

/** Luminancia relativa, según la definición de WCAG 2.1. */
function luminancia(hex: string): number {
  const canales = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255);
  const [r, g, b] = canales.map((c) => (c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4));

  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

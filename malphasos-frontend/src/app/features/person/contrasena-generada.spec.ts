import { ComponentFixture, TestBed } from '@angular/core/testing';
import { asentar } from '../../../testing/pantalla';
import { vigilarAlmacenes } from '../../../testing/almacenes-vigilados';
import { ContrasenaGenerada } from './contrasena-generada';

/** Una contraseña de prueba, con la forma de las que genera el servidor. No es de nadie. */
const CONTRASENA = 'Abcd-Efgh-Jkmn-Pqrs';
const OTRA = 'Wxyz-Tuvw-Qrst-Mnop';

/**
 * La contraseña temporal recién generada (2026-12-18, cambio 2): nace tapada, «Mostrar» la destapa y
 * «Copiar» funciona tapada. El portapapeles se sustituye en cada prueba y se devuelve el de verdad en
 * {@code finally}.
 */
describe('La contraseña temporal generada', () => {
  let fixture: ComponentFixture<ContrasenaGenerada>;

  const raiz = () => fixture.nativeElement as HTMLElement;
  const estado = () => raiz().querySelector('[role="status"]')?.textContent?.trim();
  const mostrar = () => raiz().querySelector<HTMLButtonElement>('[data-mostrar]')!;
  const visible = () => raiz().querySelector('[data-contrasena]');

  /** Todo lo que el DOM dice de la pieza: el texto y cada atributo de cada elemento. */
  function todoElDom(): string {
    const elementos = [raiz(), ...raiz().querySelectorAll('*')];

    return [
      raiz().textContent ?? '',
      raiz().innerHTML,
      ...elementos.flatMap((el) => [...el.attributes].map((a) => `${a.name}=${a.value}`)),
    ].join('\n');
  }

  function montar(contrasena = CONTRASENA): void {
    fixture = TestBed.createComponent(ContrasenaGenerada);
    fixture.componentRef.setInput('contrasena', contrasena);
    fixture.detectChanges();
  }

  /** Pone un portapapeles falso mientras corre {@code prueba} y deja el que había. */
  async function conPortapapeles(
    portapapeles: Partial<Clipboard> | undefined,
    prueba: () => Promise<void>,
  ): Promise<void> {
    const antes = Object.getOwnPropertyDescriptor(navigator, 'clipboard');

    Object.defineProperty(navigator, 'clipboard', { value: portapapeles, configurable: true });
    try {
      await prueba();
    } finally {
      if (antes) {
        Object.defineProperty(navigator, 'clipboard', antes);
      } else {
        delete (navigator as { clipboard?: unknown }).clipboard;
      }
      window.getSelection()?.removeAllRanges();
    }
  }

  async function copiar(): Promise<void> {
    raiz().querySelector<HTMLButtonElement>('[data-copiar]')!.click();
    await asentar(fixture);
  }

  async function alternar(): Promise<void> {
    mostrar().click();
    await asentar(fixture);
  }

  it('nace tapada: la contraseña no está en ningún sitio del DOM, ni en el texto ni en un atributo', () => {
    montar();

    expect(todoElDom()).not.toContain(CONTRASENA);
    expect(visible()).toBeNull();
    // Puntos del mismo largo, para que el recuadro no salte al destaparla.
    expect(raiz().querySelector('[data-contrasena-oculta] [aria-hidden="true"]')?.textContent).toBe(
      '•'.repeat(CONTRASENA.length),
    );
    expect(mostrar().textContent?.trim()).toBe('Mostrar');
    expect(mostrar().querySelector('[data-icono]')?.getAttribute('data-icono')).toBe('ojo');
  });

  it('tapada, el lector oye que hay una contraseña oculta y no los puntos', () => {
    montar();

    const oculta = raiz().querySelector('[data-contrasena-oculta]')!;
    expect(oculta.querySelector('.sr-only')?.textContent?.trim()).toBe('Contraseña oculta');
    expect(oculta.querySelector('[aria-hidden="true"]')?.textContent).toMatch(/^•+$/);
    expect(oculta.getAttribute('translate')).toBe('no');
  });

  it('«Mostrar» la pinta y pasa a decir «Ocultar»; «Ocultar» la quita otra vez del DOM', async () => {
    montar();

    await alternar();
    expect(visible()?.textContent).toBe(CONTRASENA);
    expect(visible()?.getAttribute('translate')).toBe('no');
    expect(mostrar().textContent?.trim()).toBe('Ocultar');
    expect(mostrar().querySelector('[data-icono]')?.getAttribute('data-icono')).toBe('ojo-tachado');

    await alternar();
    expect(todoElDom()).not.toContain(CONTRASENA);
    expect(mostrar().textContent?.trim()).toBe('Mostrar');
  });

  it('solo se parte después de un guion: cada grupo es un bloque que no se corta', async () => {
    // A 320 px se veía «Abcd-Efgh-Jkmn-P» / «qrs» (QA, 2026-12-18).
    montar();
    await alternar();

    const grupos = [...visible()!.querySelectorAll(':scope > span')];
    expect(grupos.map((g) => g.textContent)).toEqual(['Abcd-', 'Efgh-', 'Jkmn-', 'Pqrs']);
    for (const grupo of grupos) {
      expect(grupo.classList).toContain('inline-block');
    }
    // Entre grupos, y solo ahí, se puede partir.
    expect(visible()!.querySelectorAll('wbr')).toHaveLength(3);
    expect(visible()!.className).not.toContain('break-all');
    expect(visible()!.textContent).toBe(CONTRASENA);
  });

  it('tapada, nada de la página depende de qué letras tiene: solo de su largo (revisión, 2026-12-18)', () => {
    // Un ancho medido de las letras reales dejaba en el DOM una pista de cuáles eran anchas o angostas.
    const tapada = (contrasena: string) => {
      montar(contrasena);
      const html = raiz().querySelector('[data-contrasena-generada]')!.outerHTML;
      fixture.destroy();

      return html;
    };

    // Con un lienzo que sí mide —la W ancha, la i angosta—, por si algo volviera a medir el valor.
    const original = HTMLCanvasElement.prototype.getContext;
    HTMLCanvasElement.prototype.getContext = (() => ({
      font: '',
      letterSpacing: '',
      measureText: (texto: string) => ({
        width: [...texto].reduce(
          (suma, c) => suma + ('Wm'.includes(c) ? 20 : 'il'.includes(c) ? 4 : 10),
          0,
        ),
      }),
    })) as unknown as typeof original;

    try {
      expect(tapada('Abcd-Efgh-Jkmn-Pqrs')).toBe(tapada('WWWW-iiii-mmmm-llll'));
    } finally {
      HTMLCanvasElement.prototype.getContext = original;
    }
  });

  it('en letra de ancho fijo, tapada y destapada, con los puntos en los mismos grupos', async () => {
    // Cada carácter ocupa lo mismo que un punto: las dos parten en las mismas líneas sin medir nada.
    montar();

    const oculta = raiz().querySelector<HTMLElement>('[data-contrasena-oculta]')!;
    const puntos = [...oculta.querySelectorAll<HTMLElement>('[data-grupo-de-puntos]')];
    expect(oculta.classList).toContain('font-mono');
    expect(puntos.map((p) => p.textContent?.trim())).toEqual(['•••••', '•••••', '•••••', '••••']);
    expect(puntos.every((p) => !p.hasAttribute('style'))).toBe(true);
    expect(oculta.querySelectorAll('wbr')).toHaveLength(3);
    expect(oculta.className).not.toContain('break-all');

    await alternar();
    expect(visible()!.classList).toContain('font-mono');
  });

  it('una contraseña nueva vuelve a nacer tapada', async () => {
    montar();
    await alternar();

    fixture.componentRef.setInput('contrasena', OTRA);
    await asentar(fixture);

    expect(todoElDom()).not.toContain(OTRA);
    expect(todoElDom()).not.toContain(CONTRASENA);
    expect(mostrar().textContent?.trim()).toBe('Mostrar');
  });

  it('«Copiar» tapada manda el valor real al portapapeles sin destaparla', async () => {
    const escribir = vi.fn().mockResolvedValue(undefined);

    await conPortapapeles({ writeText: escribir }, async () => {
      montar();
      await copiar();

      expect(escribir).toHaveBeenCalledWith(CONTRASENA);
      expect(estado()).toBe('Copiada.');
      expect(todoElDom()).not.toContain(CONTRASENA);
    });
  });

  it('si el navegador no deja copiar, la destapa, la deja seleccionada y lo dice', async () => {
    await conPortapapeles(
      { writeText: vi.fn().mockRejectedValue(new Error('NotAllowedError')) },
      async () => {
        montar();
        await copiar();

        expect(visible()?.textContent).toBe(CONTRASENA);
        expect(window.getSelection()?.toString()).toBe(CONTRASENA);
        expect(estado()).toBe(
          'No se pudo copiar: quedó a la vista y seleccionada, cópiela a mano.',
        );
      },
    );
  });

  it('sin portapapeles —una página sin HTTPS— también la destapa y la deja seleccionada', async () => {
    await conPortapapeles(undefined, async () => {
      montar();
      await copiar();

      expect(window.getSelection()?.toString()).toBe(CONTRASENA);
    });
  });

  it('dice que no se vuelve a mostrar, y la línea de estado nace vacía', () => {
    montar();

    expect(raiz().textContent).toContain('Désela ahora: no se vuelve a mostrar.');
    // La línea de estado está desde el principio, vacía, para que el lector anuncie lo que entre.
    expect(estado()).toBe('');
  });

  it('no la escribe en la consola', async () => {
    const consola = [
      vi.spyOn(console, 'log'),
      vi.spyOn(console, 'info'),
      vi.spyOn(console, 'warn'),
      vi.spyOn(console, 'error'),
      vi.spyOn(console, 'debug'),
    ];

    try {
      await conPortapapeles(undefined, async () => {
        montar();
        await copiar();
      });

      for (const espia of consola) {
        expect(JSON.stringify(espia.mock.calls)).not.toContain(CONTRASENA);
      }
    } finally {
      consola.forEach((espia) => espia.mockRestore());
    }
  });

  it('ni cuando se copia bien ni cuando el navegador lo rechaza, ni en el almacenamiento (R4, QA)', async () => {
    // La prueba de arriba recorre solo el camino sin portapapeles: un registro en el camino que copia
    // bien sobrevivía.
    const consola = [
      vi.spyOn(console, 'log'),
      vi.spyOn(console, 'info'),
      vi.spyOn(console, 'warn'),
      vi.spyOn(console, 'error'),
      vi.spyOn(console, 'debug'),
    ];
    const almacenes = vigilarAlmacenes();

    try {
      await conPortapapeles({ writeText: vi.fn().mockResolvedValue(undefined) }, async () => {
        montar();
        await copiar();
        expect(estado()).toBe('Copiada.');
      });
      await conPortapapeles(
        { writeText: vi.fn().mockRejectedValue(new Error('NotAllowedError')) },
        async () => {
          montar();
          await copiar();
        },
      );

      for (const espia of consola) {
        expect(JSON.stringify(espia.mock.calls)).not.toContain(CONTRASENA);
      }
      expect(almacenes.escrito()).not.toContain(CONTRASENA);
    } finally {
      almacenes.quitar();
      consola.forEach((espia) => espia.mockRestore());
    }
  });
});

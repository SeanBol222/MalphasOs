import { ComponentFixture, TestBed } from '@angular/core/testing';
import { asentar } from '../../../testing/pantalla';
import { ContrasenaGenerada } from './contrasena-generada';

/** Una contraseña de prueba, con la forma de las que genera el servidor. No es de nadie. */
const CONTRASENA = 'Abcd-Efgh-Jkmn-Pqrs';

/**
 * La contraseña temporal recién generada, con «Copiar» (2026-12-18, cambio 2). El portapapeles se
 * sustituye en cada prueba y se devuelve el de verdad en {@code finally}.
 */
describe('La contraseña temporal generada', () => {
  let fixture: ComponentFixture<ContrasenaGenerada>;

  const raiz = () => fixture.nativeElement as HTMLElement;
  const estado = () => raiz().querySelector('[role="status"]')?.textContent?.trim();

  function montar(): void {
    fixture = TestBed.createComponent(ContrasenaGenerada);
    fixture.componentRef.setInput('contrasena', CONTRASENA);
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

  it('enseña la contraseña tal cual, y que no se vuelve a mostrar', () => {
    montar();

    expect(raiz().querySelector('[data-contrasena]')?.textContent).toBe(CONTRASENA);
    expect(raiz().textContent).toContain('Désela ahora: no se vuelve a mostrar.');
    // La línea de estado está desde el principio, vacía, para que el lector anuncie lo que entre.
    expect(estado()).toBe('');
  });

  it('el traductor del navegador no la toca', () => {
    montar();

    expect(raiz().querySelector('[data-contrasena]')!.getAttribute('translate')).toBe('no');
  });

  it('«Copiar» la pone en el portapapeles y lo dice en la línea de estado', async () => {
    const escribir = vi.fn().mockResolvedValue(undefined);

    await conPortapapeles({ writeText: escribir }, async () => {
      montar();
      await copiar();

      expect(escribir).toHaveBeenCalledWith(CONTRASENA);
      expect(estado()).toBe('Copiada.');
    });
  });

  it('si el navegador no deja copiar, la deja seleccionada y lo dice', async () => {
    await conPortapapeles(
      { writeText: vi.fn().mockRejectedValue(new Error('NotAllowedError')) },
      async () => {
        montar();
        await copiar();

        expect(window.getSelection()?.toString()).toBe(CONTRASENA);
        expect(estado()).toBe('No se pudo copiar: quedó seleccionada para copiarla a mano.');
      },
    );
  });

  it('sin portapapeles —una página sin HTTPS— también la deja seleccionada', async () => {
    await conPortapapeles(undefined, async () => {
      montar();
      await copiar();

      expect(window.getSelection()?.toString()).toBe(CONTRASENA);
    });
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
});

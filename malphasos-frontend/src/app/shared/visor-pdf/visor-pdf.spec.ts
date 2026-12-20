import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { TestBed } from '@angular/core/testing';
import { asentar } from '../../../testing/pantalla';
import { DIBUJAR_PDF, DibujarPdf, VER_PDF_EN_EL_NAVEGADOR, VisorPdf } from './visor-pdf';

/**
 * El visor del PDF (2026-11-28): en un ordenador el del navegador, en un teléfono las hojas dibujadas con
 * pdf.js. pdf.js necesita un lienzo, que el entorno de pruebas no tiene: aquí se sustituye por un doble y
 * se fija qué camino se toma, con qué y qué se dice mientras.
 */
describe('El visor del PDF', () => {
  function montar(enNavegador: boolean, dibujar: DibujarPdf) {
    TestBed.configureTestingModule({
      providers: [
        { provide: VER_PDF_EN_EL_NAVEGADOR, useValue: enNavegador },
        { provide: DIBUJAR_PDF, useValue: dibujar },
      ],
    });
    const fixture = TestBed.createComponent(VisorPdf);
    fixture.componentRef.setInput('direccion', 'blob:prueba/1');
    fixture.componentRef.setInput('titulo', 'Hoja de vida del equipo en PDF');

    return fixture;
  }

  it('en un ordenador usa el visor del navegador y no dibuja nada', async () => {
    const dibujar = vi.fn<DibujarPdf>();
    const fixture = montar(true, dibujar);
    await asentar(fixture);

    const marco = fixture.nativeElement.querySelector('iframe[data-visor]') as HTMLIFrameElement;
    expect(marco.getAttribute('src')).toBe('blob:prueba/1');
    expect(marco.title).toBe('Hoja de vida del equipo en PDF');
    expect(dibujar).not.toHaveBeenCalled();
  });

  it('en un teléfono dibuja las hojas en la página, sin marco', async () => {
    let terminar!: (hojas: number) => void;
    const dibujar = vi.fn<DibujarPdf>(() => new Promise((listo) => (terminar = listo)));
    const fixture = montar(false, dibujar);
    await asentar(fixture);

    const raiz = fixture.nativeElement as HTMLElement;
    expect(raiz.querySelector('iframe')).toBeNull();
    const hojas = raiz.querySelector('[data-visor-hojas]') as HTMLElement;
    expect(dibujar).toHaveBeenCalledExactlyOnceWith('blob:prueba/1', hojas);
    expect(hojas.getAttribute('aria-label')).toBe('Hoja de vida del equipo en PDF');
    expect(raiz.querySelector('[role="status"]')?.textContent).toContain('Mostrando el PDF');

    terminar(3);
    await asentar(fixture);
    expect(raiz.querySelector('[role="status"]')).toBeNull();
    expect(raiz.querySelector('[role="alert"]')).toBeNull();
  });

  it('si no se puede dibujar, lo dice y manda a exportarlo', async () => {
    const fixture = montar(false, () => Promise.reject(new Error('PDF dañado')));
    await asentar(fixture);

    const aviso = (fixture.nativeElement as HTMLElement).querySelector('[role="alert"]');
    expect(aviso?.textContent).toContain('Use «Exportar PDF» para abrirlo');
  });

  describe('ir a una hoja (2026-12-19, apagado por defecto)', () => {
    it('sin pedirlo, la dirección del visor del navegador es la misma de siempre', async () => {
      const fixture = montar(true, vi.fn<DibujarPdf>());
      await asentar(fixture);

      const marco = fixture.nativeElement.querySelector('iframe[data-visor]') as HTMLIFrameElement;
      expect(marco.getAttribute('src')).toBe('blob:prueba/1');
    });

    it('en un ordenador, la hoja va en la dirección como #page=', async () => {
      const fixture = montar(true, vi.fn<DibujarPdf>());
      fixture.componentRef.setInput('irAHoja', { numero: 2 });
      await asentar(fixture);

      const marco = fixture.nativeElement.querySelector('iframe[data-visor]') as HTMLIFrameElement;
      expect(marco.getAttribute('src')).toBe('blob:prueba/1#page=2');
    });

    it('en un teléfono, trae a la vista la hoja pedida cuando ya está dibujada, y otra vez si se vuelve a pedir', async () => {
      const llevadas: string[] = [];
      const dibujar = vi.fn<DibujarPdf>(async (_direccion, contenedor) => {
        for (const numero of [1, 2, 3]) {
          const hoja = document.createElement('canvas');
          hoja.dataset['hoja'] = String(numero);
          hoja.scrollIntoView = () => llevadas.push(hoja.dataset['hoja']!);
          contenedor.append(hoja);
        }

        return 3;
      });
      const fixture = montar(false, dibujar);
      fixture.componentRef.setInput('irAHoja', { numero: 2 });
      await asentar(fixture);

      expect(llevadas).toEqual(['2']);

      fixture.componentRef.setInput('irAHoja', { numero: 2 });
      await asentar(fixture);
      expect(llevadas).toEqual(['2', '2']);
    });
  });

  describe('dibujarlo siempre, para un PDF de terceros (2026-12-19, apagado por defecto)', () => {
    /** Dibuja tres hojas y anota a cuáles se llevó la vista. */
    function tresHojas(llevadas: string[]): DibujarPdf {
      return async (_direccion, contenedor) => {
        for (const numero of [1, 2, 3]) {
          const hoja = document.createElement('canvas');
          hoja.dataset['hoja'] = String(numero);
          hoja.scrollIntoView = () => llevadas.push(hoja.dataset['hoja']!);
          contenedor.append(hoja);
        }

        return 3;
      };
    }

    it('en un ordenador también lo dibuja con pdf.js, sin el visor del navegador, que ejecutaría sus scripts', async () => {
      const dibujar = vi.fn(tresHojas([]));
      const fixture = montar(true, dibujar);
      fixture.componentRef.setInput('dibujarSiempre', true);
      await asentar(fixture);

      const raiz = fixture.nativeElement as HTMLElement;
      expect(raiz.querySelector('iframe')).toBeNull();
      expect(dibujar).toHaveBeenCalledOnce();
      expect(raiz.querySelectorAll('[data-visor-hojas] canvas')).toHaveLength(3);
    });

    it('y en un ordenador lleva a la hoja pedida, también la segunda vez que se pide la misma', async () => {
      const llevadas: string[] = [];
      const fixture = montar(true, tresHojas(llevadas));
      fixture.componentRef.setInput('dibujarSiempre', true);
      fixture.componentRef.setInput('irAHoja', { numero: 2 });
      await asentar(fixture);
      fixture.componentRef.setInput('irAHoja', { numero: 2 });
      await asentar(fixture);

      expect(llevadas).toEqual(['2', '2']);
    });

    it('si no se puede dibujar, dice qué botón usar en esa pantalla', async () => {
      const fixture = montar(true, () => Promise.reject(new Error('dañado')));
      fixture.componentRef.setInput('dibujarSiempre', true);
      fixture.componentRef.setInput('siFalla', 'Use «Descargar» para abrirlo.');
      await asentar(fixture);

      expect(
        (fixture.nativeElement as HTMLElement).querySelector('[role="alert"]')?.textContent,
      ).toContain('No se pudo mostrar el PDF aquí. Use «Descargar» para abrirlo.');
    });

    describe('acercar y alejar', () => {
      /** Tres hojas de 900 px de alto, una cada 1000 px; anota a cuáles se llevó la vista. */
      function hojasConAltura(llevadas: string[]): DibujarPdf {
        return async (_direccion, contenedor) => {
          contenedor.replaceChildren();
          for (const numero of [1, 2, 3]) {
            const hoja = document.createElement('canvas');
            hoja.dataset['hoja'] = String(numero);
            Object.defineProperty(hoja, 'offsetTop', { value: (numero - 1) * 1000 });
            Object.defineProperty(hoja, 'offsetHeight', { value: 900 });
            hoja.scrollIntoView = () => llevadas.push(hoja.dataset['hoja']!);
            contenedor.append(hoja);
          }

          return 3;
        };
      }

      function montarConZoom(dibujar: DibujarPdf) {
        const fixture = montar(true, dibujar);
        fixture.componentRef.setInput('dibujarSiempre', true);

        return fixture;
      }

      const boton = (raiz: HTMLElement, nombre: string) =>
        raiz.querySelector<HTMLButtonElement>(`[aria-label="${nombre}"]`)!;

      it('sin dibujarlo siempre no hay barra: las demás pantallas quedan iguales', async () => {
        const fixture = montar(
          false,
          vi.fn<DibujarPdf>(async () => 1),
        );
        await asentar(fixture);

        expect((fixture.nativeElement as HTMLElement).querySelector('[data-zoom]')).toBeNull();
      });

      it('del 100 % al 200 %, redibujando a la escala nueva, con los extremos apagados sin perder el foco', async () => {
        const dibujar = vi.fn(hojasConAltura([]));
        const fixture = montarConZoom(dibujar);
        await asentar(fixture);
        const raiz = fixture.nativeElement as HTMLElement;
        const nivel = () => raiz.querySelector('[data-nivel]')?.textContent?.trim();

        expect(nivel()).toBe('100 %');
        expect(dibujar).toHaveBeenLastCalledWith('blob:prueba/1', expect.any(HTMLElement), 1);
        expect(boton(raiz, 'Alejar').getAttribute('aria-disabled')).toBe('true');
        expect(boton(raiz, 'Alejar').querySelector('[data-icono="menos"]')).not.toBeNull();
        expect(boton(raiz, 'Acercar').querySelector('[data-icono="mas"]')).not.toBeNull();

        const acercar = boton(raiz, 'Acercar');
        acercar.focus();
        for (const esperado of ['125 %', '150 %', '200 %']) {
          acercar.click();
          await asentar(fixture);
          expect(nivel()).toBe(esperado);
        }
        expect(dibujar.mock.calls.map((llamada) => llamada[2])).toEqual([1, 1.25, 1.5, 2]);
        expect(acercar.getAttribute('aria-disabled')).toBe('true');
        expect(document.activeElement).toBe(acercar);

        // En el extremo no hace nada.
        acercar.click();
        await asentar(fixture);
        expect(nivel()).toBe('200 %');
        expect(dibujar).toHaveBeenCalledTimes(4);

        boton(raiz, 'Alejar').click();
        await asentar(fixture);
        expect(nivel()).toBe('150 %');
        expect(boton(raiz, 'Alejar').hasAttribute('aria-disabled')).toBe(false);
      });

      it('en el 100 % «Alejar» no hace nada: ni baja del primer nivel ni vuelve a dibujar', async () => {
        const dibujar = vi.fn(hojasConAltura([]));
        const fixture = montarConZoom(dibujar);
        await asentar(fixture);
        const raiz = fixture.nativeElement as HTMLElement;

        boton(raiz, 'Alejar').click();
        await asentar(fixture);

        expect(raiz.querySelector('[data-nivel]')?.textContent?.trim()).toBe('100 %');
        expect(dibujar).toHaveBeenCalledTimes(1);
      });

      it('la hoja que se estaba mirando sigue a la vista al acercar', async () => {
        const llevadas: string[] = [];
        const fixture = montarConZoom(hojasConAltura(llevadas));
        await asentar(fixture);
        const raiz = fixture.nativeElement as HTMLElement;
        const contenedor = raiz.querySelector<HTMLElement>('[data-visor-hojas]')!;
        contenedor.scrollTop = 1500;

        boton(raiz, 'Acercar').click();
        await asentar(fixture);

        expect(llevadas).toEqual(['2']);
      });

      it('«Ver en el PDF» lleva a la hoja también con el zoom puesto, y acercar no vuelve a llevar a ella', async () => {
        const llevadas: string[] = [];
        const fixture = montarConZoom(hojasConAltura(llevadas));
        fixture.componentRef.setInput('irAHoja', { numero: 3 });
        await asentar(fixture);
        const raiz = fixture.nativeElement as HTMLElement;
        expect(llevadas).toEqual(['3']);

        // Al acercar se conserva la hoja a la vista (aquí la primera: el doble no desplaza nada).
        boton(raiz, 'Acercar').click();
        await asentar(fixture);
        expect(llevadas).toEqual(['3', '1']);

        fixture.componentRef.setInput('irAHoja', { numero: 3 });
        await asentar(fixture);
        expect(llevadas).toEqual(['3', '1', '3']);
      });

      it('las hojas se desplazan en su propio contenedor, en las dos direcciones', async () => {
        const fixture = montarConZoom(hojasConAltura([]));
        await asentar(fixture);
        const contenedor = (fixture.nativeElement as HTMLElement).querySelector(
          '[data-visor-hojas]',
        )!;

        expect(contenedor.className.split(/\s+/)).toEqual(
          expect.arrayContaining(['overflow-auto', 'min-h-0', 'flex-1', 'items-start']),
        );
        expect(contenedor.parentElement!.className.split(/\s+/)).toEqual(
          expect.arrayContaining(['flex', 'h-full', 'min-h-0', 'flex-col']),
        );
      });
    });

    it('pdf.js se usa sin su visor ni su caja de scripts: nada que ejecute el JavaScript de un PDF', () => {
      const fuente = readFileSync(
        resolve(process.cwd(), 'src/app/shared/visor-pdf/visor-pdf.ts'),
        'utf8',
      );
      const configuracion = readFileSync(resolve(process.cwd(), 'angular.json'), 'utf8');

      expect(fuente).toContain("import('pdfjs-dist')");
      for (const pieza of ['pdf_viewer', 'enableScripting', 'sandbox', 'enableXfa: true']) {
        expect(fuente.replace(/\/\*[\s\S]*?\*\//g, ''), pieza).not.toContain(pieza);
        expect(configuracion, pieza).not.toContain(pieza);
      }
    });
  });

  describe('ir a una hoja: casos límite (QA, ronda completa 2)', () => {
    /** Dibuja tres hojas después de una espera, como pdf.js, y anota a cuáles se llevó la vista. */
    function tresHojasTarde(llevadas: string[]): DibujarPdf {
      return async (_direccion, contenedor) => {
        await Promise.resolve();
        contenedor.replaceChildren();
        for (const numero of [1, 2, 3]) {
          const hoja = document.createElement('canvas');
          hoja.dataset['hoja'] = String(numero);
          hoja.scrollIntoView = () => llevadas.push(hoja.dataset['hoja']!);
          contenedor.append(hoja);
        }

        return 3;
      };
    }

    it('la hoja pedida mientras dibuja se trae a la vista cuando el dibujo termina', async () => {
      const llevadas: string[] = [];
      const fixture = montar(false, tresHojasTarde(llevadas));
      fixture.componentRef.setInput('irAHoja', { numero: 2 });
      await asentar(fixture);

      expect(llevadas).toEqual(['2']);
    });

    it('con otro PDF, la misma hoja pedida se vuelve a traer a la vista en el nuevo', async () => {
      const llevadas: string[] = [];
      const fixture = montar(false, tresHojasTarde(llevadas));
      fixture.componentRef.setInput('irAHoja', { numero: 3 });
      await asentar(fixture);
      expect(llevadas).toEqual(['3']);

      fixture.componentRef.setInput('direccion', 'blob:prueba/2');
      await asentar(fixture);

      expect(llevadas).toEqual(['3', '3']);
    });
  });

  it('un PDF nuevo se vuelve a dibujar, y el dibujo viejo que termina tarde no lo pisa', async () => {
    const pendientes: { resolver: () => void; rechazar: () => void }[] = [];
    const dibujar = vi.fn<DibujarPdf>(
      () =>
        new Promise((resolver, rechazar) =>
          pendientes.push({ resolver: () => resolver(1), rechazar: () => rechazar(new Error()) }),
        ),
    );
    const fixture = montar(false, dibujar);
    await asentar(fixture);
    fixture.componentRef.setInput('direccion', 'blob:prueba/2');
    await asentar(fixture);

    expect(dibujar).toHaveBeenCalledTimes(2);
    expect(dibujar.mock.calls[1][0]).toBe('blob:prueba/2');
    pendientes[1].resolver();
    pendientes[0].rechazar();
    await asentar(fixture);
    expect((fixture.nativeElement as HTMLElement).querySelector('[role="alert"]')).toBeNull();
  });
});

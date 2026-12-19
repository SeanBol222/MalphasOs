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

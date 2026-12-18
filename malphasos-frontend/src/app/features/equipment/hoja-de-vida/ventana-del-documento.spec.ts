import { QueryClient } from '@tanstack/angular-query-experimental';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { asentar } from '../../../../testing/pantalla';
import { esperarIconos } from '../../../../testing/pie-de-ventana';
import { HojaDeVida } from '../../../core/api/tipos';
import { VentanaDelDocumento } from './ventana-del-documento';

const ID = 'e1';
const URL_PDF = `http://localhost:8081/v1/api/client-equipments/${ID}/life-sheet/pdf`;
const PDF = new Blob(['%PDF-1.7'], { type: 'application/pdf' });
const HOJA: HojaDeVida = {
  identificacion: { idEquipoCliente: ID, numeroHojaVida: 'HV-ISI-0001', codigoInterno: 'DFBAEC' },
  tecnica: { tipoEquipo: 'Oftalmoscopio' },
  fabricante: {},
  servicioTecnico: [],
};

/** La hoja de vida en PDF, en una ventana sobre la ficha (2026-12-05). */
describe('Ventana del documento de la hoja de vida', () => {
  let fixture: ComponentFixture<VentanaDelDocumento>;
  let http: HttpTestingController;
  let liberadas: string[];
  let cerrada: boolean;
  const { createObjectURL, revokeObjectURL } = URL;

  beforeEach(() => {
    // jsdom no implementa las direcciones blob:.
    liberadas = [];
    URL.createObjectURL = () => 'blob:prueba/1';
    URL.revokeObjectURL = (direccion: string) => liberadas.push(direccion);

    TestBed.configureTestingModule({ providers: [...proveerApiSimulado()] });
    fixture = TestBed.createComponent(VentanaDelDocumento);
    fixture.componentRef.setInput('id', ID);
    fixture.componentRef.setInput('hoja', HOJA);
    cerrada = false;
    fixture.componentInstance.cerrar.subscribe(() => (cerrada = true));
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    // En finally: si verify() lanza, el doble no se queda puesto para el archivo siguiente.
    try {
      http.verify();
    } finally {
      URL.createObjectURL = createObjectURL;
      URL.revokeObjectURL = revokeObjectURL;
    }
  });

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = (el: Element | null) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();

  async function abrir(): Promise<void> {
    fixture.detectChanges();
    await asentar(fixture);
    http.expectOne(URL_PDF).flush(PDF, {
      headers: { 'Content-Disposition': 'inline; filename="hoja-de-vida-HV-ISI-0001.pdf"' },
    });
    await asentar(fixture);
  }

  it('es una ventana con el equipo en el encabezado, y el foco entra en su botón de cerrar', async () => {
    await abrir();

    const ventana = raiz().querySelector('[role="dialog"]')!;
    expect(ventana.getAttribute('aria-modal')).toBe('true');
    expect(texto(ventana.querySelector('p'))).toBe('Oftalmoscopio · HV-ISI-0001 · DFBAEC');
    expect(texto(ventana.querySelector('h2'))).toBe('Hoja de vida en PDF');
    expect(document.activeElement).toBe(raiz().querySelector('[data-cerrar]'));
  });

  it('pide el PDF al abrirse y lo muestra en el visor, que llena la ventana', async () => {
    await abrir();

    const visor = raiz().querySelector('[data-visor]')!;
    expect(visor.getAttribute('src')).toBe('blob:prueba/1');
    expect(visor.classList).toContain('h-full');
  });

  it('exporta con el nombre que da el servidor, arriba en el escritorio y abajo en un teléfono', async () => {
    await abrir();

    for (const selector of ['[data-exportar]', '[data-exportar-movil]']) {
      const enlace = raiz().querySelector(selector)!;
      expect(enlace.getAttribute('href')).toBe('blob:prueba/1');
      expect(enlace.getAttribute('download')).toBe('hoja-de-vida-HV-ISI-0001.pdf');
    }
  });

  it('en un teléfono exporta desde un pie de tinta, en rojo; arriba, en el escritorio, no cambia', async () => {
    await abrir();

    const movil = raiz().querySelector('[data-exportar-movil]')!;
    expect(movil.classList).toContain('boton-fuerte');
    expect(movil.parentElement!.classList).toContain('pie-de-ventana');
    expect(movil.parentElement!.classList).toContain('md:hidden');
    esperarIconos(movil.parentElement as HTMLElement, { 'Exportar PDF': 'descargar' });
    const escritorio = raiz().querySelector('[data-exportar]')!;
    expect(escritorio.classList).toContain('boton-primario');
    expect(escritorio.closest('.pie-de-ventana')).toBeNull();
  });

  it('Escape y la equis la cierran, y al cerrarse libera el PDF', async () => {
    await abrir();

    raiz()
      .querySelector('[role="dialog"]')!
      .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    expect(cerrada).toBe(true);
    cerrada = false;
    raiz().querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
    expect(cerrada).toBe(true);

    fixture.destroy();
    expect(liberadas).toEqual(['blob:prueba/1']);
  });

  it('si el PDF vuelve a llegar, libera la dirección del anterior sin esperar a cerrar', async () => {
    await abrir();
    expect(liberadas).toEqual([]);
    URL.createObjectURL = () => 'blob:prueba/2';

    void TestBed.inject(QueryClient).invalidateQueries();
    await asentar(fixture);
    http.match(URL_PDF).forEach((p) => p.flush(new Blob(['%PDF-1.7 otra'])));
    await asentar(fixture);

    expect(liberadas).toEqual(['blob:prueba/1']);
    expect(raiz().querySelector('[data-visor]')!.getAttribute('src')).toBe('blob:prueba/2');
  });

  it('si el PDF no se pudo generar lo dice, sin exportar', async () => {
    fixture.detectChanges();
    await asentar(fixture);
    http
      .expectOne(URL_PDF)
      .flush(
        new Blob([JSON.stringify({ code: 'ERR_EQUIPMENT_020' })], { type: 'application/json' }),
        {
          status: 503,
          statusText: 'Service Unavailable',
        },
      );
    await asentar(fixture);

    expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
    expect(raiz().querySelector('[data-exportar]')).toBeNull();
  });
});

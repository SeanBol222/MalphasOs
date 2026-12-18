import { QueryClient } from '@tanstack/angular-query-experimental';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar } from '../../../../testing/pantalla';
import { esperarIconos } from '../../../../testing/pie-de-ventana';
import { ID_REPORTE, reporte, urlReporte } from '../../../../testing/reportes';
import { InformeDeReporte, ReporteDeServicio } from '../../../core/api/tipos';
import { VentanaDelInforme } from './ventana-del-informe';

const URL_PDF = `${urlReporte(ID_REPORTE)}/pdf`;
const PDF = new Blob(['%PDF-1.7'], { type: 'application/pdf' });

/** El informe técnico en PDF, en una ventana sobre el reporte, como el de la hoja de vida (2026-12-06). */
describe('Ventana del informe técnico', () => {
  let fixture: ComponentFixture<VentanaDelInforme>;
  let http: HttpTestingController;
  let liberadas: string[];
  let cerrada: boolean;
  const { createObjectURL, revokeObjectURL } = URL;

  beforeEach(() => {
    // jsdom no implementa las direcciones blob:.
    liberadas = [];
    URL.createObjectURL = () => 'blob:prueba/1';
    URL.revokeObjectURL = (direccion: string) => liberadas.push(direccion);

    TestBed.configureTestingModule({
      providers: [...proveerApiSimulado(), ...proveerSesionFalsa({ autoridades: ['report.read'] })],
    });
    fixture = TestBed.createComponent(VentanaDelInforme);
    fixture.componentRef.setInput('id', ID_REPORTE);
    fixture.componentRef.setInput('subtitulo', 'SN-4421 · N.º 1DC6F5');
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

  async function abrir(
    datos: Partial<ReporteDeServicio> = {},
    informe: Partial<InformeDeReporte> = {},
  ): Promise<void> {
    fixture.detectChanges();
    await asentar(fixture);
    http.expectOne(URL_PDF).flush(PDF, {
      headers: { 'Content-Disposition': 'inline; filename="informe-1DC6F5.pdf"' },
    });
    http.expectOne(urlReporte(ID_REPORTE)).flush(reporte(datos));
    http.expectOne(`${urlReporte(ID_REPORTE)}/document`).flush({ tardio: false, ...informe });
    await asentar(fixture);
  }

  it('es una ventana con el equipo y el número encima, y el foco entra en su botón de cerrar', async () => {
    await abrir();

    const ventana = raiz().querySelector('[role="dialog"]')!;
    expect(ventana.getAttribute('aria-modal')).toBe('true');
    expect(texto(ventana.querySelector('p'))).toBe('SN-4421 · N.º 1DC6F5');
    expect(texto(ventana.querySelector('h2'))).toBe('Informe técnico en PDF');
    expect(document.activeElement).toBe(raiz().querySelector('[data-cerrar]'));
  });

  it('en un reporte de calibración es el informe de calibración, en el título y en el visor', async () => {
    await abrir({ calibracion: true });

    expect(texto(raiz().querySelector('h2'))).toBe('Informe de calibración en PDF');
    expect(raiz().querySelector('[data-visor]')!.getAttribute('title')).toBe(
      'Informe de calibración en PDF',
    );
    expect(texto(raiz())).not.toContain('técnico');
  });

  it('en uno técnico, el visor se titula como la ventana', async () => {
    await abrir();

    expect(raiz().querySelector('[data-visor]')!.getAttribute('title')).toBe(
      'Informe técnico en PDF',
    );
  });

  it('mientras el reporte no llega, la ventana se llama «Informe en PDF», sin adelantar si es técnico', async () => {
    fixture.detectChanges();
    await asentar(fixture);

    const ventana = raiz().querySelector('[role="dialog"]')!;
    const nombre = () => texto(raiz().querySelector(`#${ventana.getAttribute('aria-labelledby')}`));
    expect(nombre()).toBe('Informe en PDF');

    // El PDF puede llegar antes que el reporte: el visor tampoco adelanta nada.
    http.expectOne(URL_PDF).flush(PDF);
    await asentar(fixture);
    expect(nombre()).toBe('Informe en PDF');
    expect(raiz().querySelector('iframe[data-visor]')!.getAttribute('title')).toBe(
      'Informe en PDF',
    );
    expect(texto(raiz())).not.toContain('técnico');
    // Ni dice que es un borrador antes de saberlo.
    expect(raiz().querySelector('[data-borrador]')).toBeNull();

    http.expectOne(urlReporte(ID_REPORTE)).flush(reporte({ calibracion: true }));
    http.expectOne(`${urlReporte(ID_REPORTE)}/document`).flush({ tardio: false });
    await asentar(fixture);
    expect(nombre()).toBe('Informe de calibración en PDF');
  });

  it('si el PDF vuelve a llegar, libera la dirección del anterior sin esperar a cerrar', async () => {
    await abrir();
    expect(liberadas).toEqual([]);
    URL.createObjectURL = () => 'blob:prueba/2';

    void TestBed.inject(QueryClient).invalidateQueries();
    await asentar(fixture);
    http.match(URL_PDF).forEach((p) => p.flush(PDF));
    http.match(urlReporte(ID_REPORTE)).forEach((p) => p.flush(reporte()));
    http.match(`${urlReporte(ID_REPORTE)}/document`).forEach((p) => p.flush({ tardio: false }));
    await asentar(fixture);

    expect(liberadas).toEqual(['blob:prueba/1']);
  });

  it('pide el PDF al abrirse y lo muestra en el visor, que llena la ventana', async () => {
    await abrir();

    const visor = raiz().querySelector('[data-visor]')!;
    expect(visor.getAttribute('src')).toBe('blob:prueba/1');
    expect(visor.classList).toContain('h-full');
  });

  it('«Exportar PDF» va en la cabecera y, para un teléfono, abajo, con el nombre del servidor', async () => {
    await abrir();

    for (const selector of ['[data-exportar]', '[data-exportar-movil]']) {
      const exportar = raiz().querySelector(selector)!;
      expect(exportar.getAttribute('href')).toBe('blob:prueba/1');
      expect(exportar.getAttribute('download')).toBe('informe-1DC6F5.pdf');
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

  it('un borrador lo avisa encima del documento, y uno cerrado no', async () => {
    await abrir();
    expect(raiz().querySelector('[data-borrador]')).not.toBeNull();
  });

  it('cerrado y congelado tarde, dice lo segundo y no lo primero', async () => {
    await abrir({ estado: 'FINALIZADO', finalizado: '2026-10-01T09:00:00' }, { tardio: true });

    expect(raiz().querySelector('[data-borrador]')).toBeNull();
    expect(texto(raiz().querySelector('[data-tardio]'))).toContain(
      'se congeló después de cerrarse el reporte',
    );
  });

  it('la equis y Escape la cierran, y al irse libera la memoria del PDF', async () => {
    await abrir();

    raiz().querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
    expect(cerrada).toBe(true);
    cerrada = false;
    raiz()
      .querySelector('[role="dialog"]')!
      .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    expect(cerrada).toBe(true);

    fixture.destroy();
    expect(liberadas).toEqual(['blob:prueba/1']);
  });
});

import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { asentar } from '../../../../testing/pantalla';
import { esperarPieDeTinta } from '../../../../testing/pie-de-ventana';
import {
  DIBUJAR_PDF,
  DibujarPdf,
  VER_PDF_EN_EL_NAVEGADOR,
} from '../../../shared/visor-pdf/visor-pdf';
import { VentanaPdfDelCertificado } from './ventana-pdf-del-certificado';

const HUELLA = 'f'.repeat(64);
const URL_PDF = `http://localhost:8081/v1/api/reference-standards/p1/certificates/${HUELLA}`;

/** El PDF guardado del certificado de un patrón, a la vista (2026-12-19). Datos inventados. */
describe('La ventana del PDF de un certificado', () => {
  let fixture: ComponentFixture<VentanaPdfDelCertificado>;
  let http: HttpTestingController;
  let cerrada: number;
  let liberadas: string[];
  let dibujadas: string[];
  const dibujar: DibujarPdf = async (direccion, contenedor) => {
    dibujadas.push(direccion);
    contenedor.append(document.createElement('canvas'));

    return 1;
  };
  const { createObjectURL, revokeObjectURL } = URL;

  beforeEach(async () => {
    liberadas = [];
    dibujadas = [];
    URL.createObjectURL = () => 'blob:prueba/1';
    URL.revokeObjectURL = (direccion: string) => liberadas.push(direccion);
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        // Un ordenador: el visor del navegador estaría disponible, y aun así el certificado se dibuja.
        { provide: VER_PDF_EN_EL_NAVEGADOR, useValue: true },
        { provide: DIBUJAR_PDF, useValue: dibujar },
      ],
    });
    fixture = TestBed.createComponent(VentanaPdfDelCertificado);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('idPatron', 'p1');
    fixture.componentRef.setInput('huella', HUELLA);
    fixture.componentRef.setInput('nombre', 'LE-2025-0398.pdf');
    fixture.componentRef.setInput(
      'contexto',
      'Termohigrómetro de ejemplo · Certificado LE-2025-0398',
    );
    cerrada = 0;
    fixture.componentInstance.cerrar.subscribe(() => (cerrada += 1));
    await asentar(fixture);
  });

  afterEach(() => {
    try {
      http.verify();
    } finally {
      URL.createObjectURL = createObjectURL;
      URL.revokeObjectURL = revokeObjectURL;
    }
  });

  const raiz = () => fixture.nativeElement as HTMLElement;

  it('el foco queda atrapado en la ventana: las dos anclas de la trampa la rodean (QA)', async () => {
    const dialogo = raiz().querySelector('[role="dialog"]')!;
    const anclas = raiz().querySelectorAll('.cdk-focus-trap-anchor');

    expect(anclas).toHaveLength(2);
    expect(anclas[0].nextElementSibling).toBe(dialogo);
    expect(anclas[1].previousElementSibling).toBe(dialogo);
    http.expectOne(() => true).flush(new Blob(['%PDF-1.7']));
    await asentar(fixture);
  });

  it('pide el PDF por su huella, lo muestra y lo descarga sin pedirlo otra vez', async () => {
    expect(raiz().querySelector('[role="status"]')?.textContent).toContain('Trayendo el PDF');
    http.expectOne(URL_PDF).flush(new Blob(['%PDF-1.7']), {
      headers: { 'Content-Disposition': 'inline; filename="LE-2025-0398.pdf"' },
    });
    await asentar(fixture);

    // Con pdf.js también en un ordenador: un certificado de un laboratorio no ejecuta sus scripts.
    expect(raiz().querySelector('iframe')).toBeNull();
    expect(dibujadas).toEqual(['blob:prueba/1']);
    const descargar = raiz().querySelector<HTMLAnchorElement>('[data-descargar]')!;
    expect(descargar.getAttribute('href')).toBe('blob:prueba/1');
    expect(descargar.getAttribute('download')).toBe('LE-2025-0398.pdf');
    esperarPieDeTinta(raiz(), {
      principal: 'Descargar',
      claros: ['Cerrar'],
      iconos: { Cerrar: 'x', Descargar: 'descargar' },
    });
    expect(document.activeElement).toBe(raiz().querySelector('[data-cerrar]'));

    fixture.destroy();
    expect(liberadas).toEqual(['blob:prueba/1']);
  });

  it('si el patrón ya no existe, lo dice antes que nada (404 ERR_EQUIPMENT_017)', async () => {
    http.expectOne(URL_PDF).flush(new Blob([JSON.stringify({ code: 'ERR_EQUIPMENT_017' })]), {
      status: 404,
      statusText: 'Not Found',
    });
    await asentar(fixture);

    expect(raiz().querySelector('[role="alert"]')?.textContent).toContain(
      'Ese equipo patrón no existe.',
    );
  });

  it('si el PDF no es de ese patrón, lo dice con el mensaje del catálogo', async () => {
    http.expectOne(URL_PDF).flush(new Blob([JSON.stringify({ code: 'ERR_EQUIPMENT_039' })]), {
      status: 404,
      statusText: 'Not Found',
    });
    await asentar(fixture);

    expect(raiz().querySelector('[role="alert"]')?.textContent).toContain(
      'Ese PDF no es de este patrón.',
    );
    expect(raiz().querySelector('[data-descargar]')).toBeNull();

    raiz()
      .querySelector('[role="dialog"]')!
      .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    expect(cerrada).toBe(1);
  });
});

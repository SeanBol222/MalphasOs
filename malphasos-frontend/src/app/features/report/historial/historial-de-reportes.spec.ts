import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { asentar } from '../../../../testing/pantalla';
import { HojaDeVida } from '../../../core/api/tipos';
import { HistorialDeReportes } from './historial-de-reportes';

const ID = 'e1';
const URL_REPORTES = 'http://localhost:8081/v1/api/reports';
const URL_ORDENES = 'http://localhost:8081/v1/api/work-orders';

const HOJA: HojaDeVida = {
  identificacion: { idEquipoCliente: ID, numeroHojaVida: 'HV-ISI-0001', codigoInterno: 'DFBAEC' },
  tecnica: { tipoEquipo: 'Oftalmoscopio' },
  fabricante: {},
  servicioTecnico: [],
};

const ORDENES = [
  {
    id: 'o1',
    numero: '4F2A9C',
    tipoServicio: 'PREVENTIVO',
    fechaMantenimiento: '2022-12-01',
    nombreIngeniero: 'Robinzon Gonzalez',
  },
  { id: 'o2', numero: '7C21B0', tipoServicio: 'PREVENTIVO', fechaMantenimiento: '2026-03-10' },
  { id: 'o3', numero: '1A0D33', tipoServicio: 'CORRECTIVO', fechaMantenimiento: '2022-04-01' },
];

/** Uno cerrado, uno en curso y uno retirado: los tres estados que distingue la ventana. */
const REPORTES = [
  {
    id: 'r1',
    numero: '9935EE',
    idOrdenTrabajo: 'o1',
    estado: 'FINALIZADO',
    estadoActivo: true,
    finalizado: '2022-12-06T09:00:00',
    resultado: 'OPERATIVO',
    lecturas: [{}, {}, {}, {}],
  },
  { id: 'r2', idOrdenTrabajo: 'o2', estado: 'BORRADOR', estadoActivo: true, lecturas: [] },
  {
    id: 'r3',
    idOrdenTrabajo: 'o3',
    estado: 'FINALIZADO',
    estadoActivo: false,
    finalizado: '2022-04-14T09:00:00',
    resultado: 'FUERA_DE_SERVICIO',
    lecturas: [{}],
  },
];

/** Los reportes de un equipo, en una ventana sobre su hoja de vida (2026-12-05). */
describe('Historial de reportes, en una ventana', () => {
  let fixture: ComponentFixture<HistorialDeReportes>;
  let http: HttpTestingController;
  let cerrada: boolean;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), ...proveerApiSimulado()] });
    fixture = TestBed.createComponent(HistorialDeReportes);
    fixture.componentRef.setInput('id', ID);
    fixture.componentRef.setInput('hoja', HOJA);
    cerrada = false;
    fixture.componentInstance.cerrar.subscribe(() => (cerrada = true));
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = (el: Element | null) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();

  async function abrir(reportes: object[] = REPORTES): Promise<void> {
    fixture.detectChanges();
    await asentar(fixture);
    const peticion = http.expectOne((p) => p.url === URL_REPORTES);
    expect(peticion.request.params.get('idEquipoCliente')).toBe(ID);
    peticion.flush(reportes);
    http.expectOne(URL_ORDENES).flush(ORDENES);
    await asentar(fixture);
  }

  it('es una ventana con el equipo en el encabezado, y el foco entra en su botón de cerrar', async () => {
    await abrir();

    const ventana = raiz().querySelector('[role="dialog"]')!;
    expect(ventana.getAttribute('aria-modal')).toBe('true');
    expect(texto(ventana.querySelector('p'))).toBe('Oftalmoscopio · HV-ISI-0001 · DFBAEC');
    expect(document.activeElement).toBe(raiz().querySelector('[data-cerrar]'));
  });

  it('el resumen cuenta cada estado y dice el último servicio cerrado vigente', async () => {
    await abrir();

    const resumen = [...raiz().querySelectorAll('[data-resumen] dd')].map((dd) => texto(dd));
    expect(resumen).toEqual(['06 dic 2022', 'Preventivo · Operativo', '3', '1', '1', '1']);
  });

  it('agrupa por año, del más reciente al más antiguo, y distingue los tres estados', async () => {
    await abrir();

    const anios = [...raiz().querySelectorAll('[data-anio] h3')].map((h) => texto(h));
    expect(anios).toEqual(['2026', '2022']);
    const estados = [...raiz().querySelectorAll('[data-reporte]')].map((li) =>
      li.getAttribute('data-estado'),
    );
    expect(estados).toEqual(['curso', 'cerrado', 'retirado']);

    const [curso, cerrado, retirado] = [...raiz().querySelectorAll('[data-reporte]')];
    // El de en curso cae a la fecha programada de su orden, y lo dice.
    expect(texto(curso)).toContain('10 mar · prog.');
    expect(texto(cerrado)).toContain('Preventivo · Orden 4F2A9C · Informe 9935EE');
    expect(texto(cerrado)).toContain('Robinzon Gonzalez');
    expect(texto(cerrado)).toContain('4 lecturas');
    expect(texto(cerrado.querySelector('a'))).toBe('Ver informe ›');
    expect(cerrado.querySelector('a')!.getAttribute('href')).toBe('/reportes/r1');
    expect(retirado.querySelector('.line-through')).not.toBeNull();
    expect(texto(retirado)).toContain('Retirado');
  });

  it('un borrador de una orden sin fecha va en «Sin fecha»', async () => {
    await abrir([
      {
        id: 'r9',
        idOrdenTrabajo: 'o-desconocida',
        estado: 'BORRADOR',
        estadoActivo: true,
        lecturas: [],
      },
    ]);

    expect(texto(raiz())).toContain('Sin fecha');
  });

  it('cada reporte dice cuántas lecturas tiene, en singular y sin ninguna', async () => {
    await abrir();

    expect(texto(raiz())).toContain('Sin lecturas');
    expect(texto(raiz())).toMatch(/1 lectura(?!s)/);
    expect(texto(raiz())).toContain('4 lecturas');
  });

  it('los conteos cuentan cada estado por su lado', async () => {
    await abrir([
      ...REPORTES,
      { ...(REPORTES[0] as object), id: 'r4', finalizado: '2023-01-06T09:00:00' },
    ]);

    const conteos = [...raiz().querySelectorAll('dl div')].map((d) => texto(d));
    expect(conteos).toContain('Cerrados 2');
    expect(conteos).toContain('En curso 1');
  });

  it('el filtro deja ver solo un estado, con cuántos hay de cada uno', async () => {
    await abrir();

    const botones = [...raiz().querySelectorAll<HTMLButtonElement>('[data-filtros] button')];
    expect(botones.map((b) => texto(b))).toEqual([
      'Todos · 3',
      'Cerrados · 1',
      'En curso · 1',
      'Retirados · 1',
    ]);
    botones[3].click();
    await asentar(fixture);

    expect(botones[3].getAttribute('aria-pressed')).toBe('true');
    expect(
      [...raiz().querySelectorAll('[data-reporte]')].map((li) => li.getAttribute('data-estado')),
    ).toEqual(['retirado']);
  });

  it('sin reportes lo dice, sin resumen ni filtro', async () => {
    await abrir([]);

    expect(raiz().querySelector('[data-sin-reportes]')).not.toBeNull();
    expect(raiz().querySelector('[data-resumen]')).toBeNull();
  });

  it('Escape y la equis la cierran', async () => {
    await abrir();

    raiz()
      .querySelector('[role="dialog"]')!
      .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    expect(cerrada).toBe(true);

    cerrada = false;
    raiz().querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
    expect(cerrada).toBe(true);
  });
});

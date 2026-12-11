import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar, responderA } from '../../../../testing/pantalla';
import {
  CLIENTES,
  EQUIPOS,
  ID_ORDEN,
  ID_SEDE,
  orden,
  PERSONAS,
  SEDE,
  URL_CLIENTES,
  URL_EQUIPOS_DE_CLIENTE,
  URL_ORDENES,
  URL_PERSONAS,
  urlSede,
} from '../../../../testing/ordenes';
import {
  EQUIPOS as EQUIPOS_DE_CATALOGO,
  MODELOS,
  TIPOS,
  URL_EQUIPOS as URL_EQUIPOS_DE_CATALOGO,
  URL_MODELOS,
  URL_PATRONES,
  URL_TIPOS,
} from '../../../../testing/catalogo';
import {
  ADMITIDOS_DE_CALIBRACION,
  calibracion,
  PATRONES_DE_CALIBRACION,
  urlCalibracion,
} from '../../../../testing/calibracion';
import { reporte, urlReporte, ID_REPORTE } from '../../../../testing/reportes';
import { urlPatronesDeParametros } from '../../../../testing/plantilla-de-calibracion';
import { DetalleReporte } from './detalle-reporte';

@Component({ selector: 'app-orden-falsa', template: '' })
class OrdenFalsa {}

/** Las autoridades del grupo `clients` del realm: el supervisor del cliente lee, no escribe. */
const SUPERVISOR = [
  'client.read',
  'equipment-history.write',
  'equipment.read',
  'report.read',
  'service-area.read',
  'work-order.approve',
  'work-order.read',
];

const URL_ADMITIDOS = urlPatronesDeParametros(TIPOS[0].id);

/**
 * Un reporte de calibración en borrador visto por quien no tiene `report.write` (QA del lote 3,
 * 2026-12-11): el supervisor del cliente sigue la calibración, pero no la escribe, no elige patrones ni la
 * cierra, y la pantalla no le pide al catálogo lo que solo sirve para elegirlos.
 */
describe('Ficha de un reporte de calibración, para quien solo lee', () => {
  let fixture: ComponentFixture<DetalleReporte>;
  let http: HttpTestingController;
  let pedidas: Map<string, number>;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades: SUPERVISOR }),
        provideRouter([{ path: 'ordenes/:id', component: OrdenFalsa }]),
      ],
    });
    fixture = TestBed.createComponent(DetalleReporte);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('id', ID_REPORTE);
    pedidas = new Map();
  });

  const raiz = () => fixture.nativeElement as HTMLElement;

  async function abrir(): Promise<void> {
    const datos = reporte({ calibracion: true });
    const cuerpos: [string, object][] = [
      [urlCalibracion(ID_REPORTE), calibracion()],
      [URL_EQUIPOS_DE_CLIENTE, EQUIPOS],
      [URL_MODELOS, MODELOS],
      [URL_EQUIPOS_DE_CATALOGO, EQUIPOS_DE_CATALOGO],
      [URL_TIPOS, TIPOS],
      [URL_PATRONES, PATRONES_DE_CALIBRACION],
      [URL_ADMITIDOS, ADMITIDOS_DE_CALIBRACION],
      [
        `${URL_ORDENES}/${ID_ORDEN}`,
        orden({ estadoEjecucion: 'EN_EJECUCION', tipoServicio: 'CALIBRACION' }),
      ],
      [URL_CLIENTES, CLIENTES],
      [URL_PERSONAS, PERSONAS],
      [urlSede(ID_SEDE), SEDE],
    ];

    fixture.detectChanges();
    await responderA(fixture, http, urlReporte(ID_REPORTE), datos);
    for (let vuelta = 0; vuelta < 5; vuelta += 1) {
      for (const [url, cuerpo] of cuerpos) {
        const pendientes = http.match(url);
        pedidas.set(url, (pedidas.get(url) ?? 0) + pendientes.length);
        pendientes.forEach((peticion) => peticion.flush(cuerpo));
      }
      await asentar(fixture);
    }
  }

  it('ve la captura y los resultados del servidor, sin una sola casilla que escribir', async () => {
    await abrir();

    const casillas = [
      ...raiz().querySelectorAll<HTMLInputElement>(
        '[data-condiciones] input, app-bloque-de-parametro input',
      ),
    ];
    expect(casillas.length).toBeGreaterThan(0);
    expect(casillas.every((casilla) => casilla.disabled)).toBe(true);
    expect(
      [...raiz().querySelectorAll<HTMLInputElement>('input[type="radio"][name="resultado"]')].every(
        (radio) => radio.disabled,
      ),
    ).toBe(true);
    // Lo que el servidor juzgó se ve igual: «Conforme *» en la repetibilidad de la temperatura.
    expect(raiz().textContent).toContain('Conforme *');
  });

  it('no elige patrones ni cierra, y no le pide al catálogo lo que solo sirve para elegir', async () => {
    await abrir();

    expect(raiz().querySelector('[data-cambiar-patron]')).toBeNull();
    expect(raiz().querySelector('[data-cerrar-calibracion]')).toBeNull();
    expect(pedidas.get(urlCalibracion(ID_REPORTE))).toBe(1);
    // Sin report.write no se elige: preguntar al catálogo sería tráfico de más.
    expect(pedidas.get(URL_ADMITIDOS) ?? 0).toBe(0);
    expect(pedidas.get(URL_PATRONES) ?? 0).toBe(0);
  });

  afterEach(() => http.verify());
});

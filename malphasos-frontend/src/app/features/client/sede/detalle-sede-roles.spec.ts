import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar } from '../../../../testing/pantalla';
import { DetalleSede } from './detalle-sede';

/**
 * La ficha de una sede con las autoridades exactas de cada grupo del realm (docker/keycloak/import), no con
 * listas armadas para cada prueba: el ingeniero registra y pasa equipos pero no toca la sede ni sus áreas, el
 * supervisor del cliente solo lee, y el administrador y el SuperUsuario lo hacen todo —el primero con su
 * lista y también con solo {@code admin.full}, que es lo que la sesión expande—. Datos inventados.
 */
const API = 'http://localhost:8081/v1/api';
const ID = 's1';
const ID_CLIENTE = '11111111-1111-1111-1111-111111111111';
const ID_CIUDAD = '22222222-2222-2222-2222-222222222222';

const SEDE = {
  id: ID,
  nombre: 'Sede Norte',
  idCliente: ID_CLIENTE,
  idCiudad: ID_CIUDAD,
  calle: '100',
  carrera: '15',
  numero: '20-30',
  estadoActivo: true,
};
// Abierta con equipos, abierta vacía, cerrada con equipos y cerrada vacía.
const AREAS = [
  { id: 'a1', nombre: 'Urgencias', idSede: ID, estadoActivo: true },
  { id: 'a2', nombre: 'Laboratorio', idSede: ID, estadoActivo: true },
  { id: 'a3', nombre: 'Almacén', idSede: ID, estadoActivo: false },
  { id: 'a4', nombre: 'Bodega', idSede: ID, estadoActivo: false },
];
const CONTEOS = [
  { idArea: 'a1', idSede: ID, idCliente: ID_CLIENTE, equipos: 34, fueraDeServicio: 0 },
  { idArea: 'a3', idSede: ID, idCliente: ID_CLIENTE, equipos: 11, fueraDeServicio: 0 },
];
const ORDENES = [
  {
    id: 'o1',
    idSede: ID,
    estadoActivo: true,
    estadoEjecucion: 'CREADA',
    fechaMantenimiento: '2026-12-20',
    tipoServicio: 'PREVENTIVO',
    equipos: [{ idEquipo: 'e1' }],
  },
];

const ADMINS = [
  'admin.full',
  'client.delete',
  'client.read',
  'client.write',
  'company.read',
  'company.write',
  'equipment.assign',
  'equipment.read',
  'equipment.write',
  'location.read',
  'location.write',
  'person.read',
  'person.write',
  'report.read',
  'report.write',
  'service-area.read',
  'service-area.write',
  'work-order.assign',
  'work-order.read',
  'work-order.write',
  'work-order.approve',
  'equipment-history.write',
];
const ENGINEERS = [
  'client.read',
  'equipment.assign',
  'equipment.read',
  'equipment.write',
  'location.read',
  'person.read',
  'report.read',
  'report.write',
  'service-area.read',
  'work-order.assign',
  'work-order.read',
  'work-order.write',
  'work-order.approve',
  'equipment-history.write',
];
const CLIENTS = [
  'service-area.read',
  'client.read',
  'work-order.read',
  'equipment.read',
  'report.read',
  'work-order.approve',
  'equipment-history.write',
];

describe('Ficha de una sede con cada grupo del realm', () => {
  let fixture: ComponentFixture<DetalleSede>;
  let http: HttpTestingController;

  const raiz = () => fixture.nativeElement as HTMLElement;
  const limpio = (el: Element | null | undefined) =>
    el?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  const botonesDe = (selector: string) =>
    [...raiz().querySelectorAll(`${selector} button, ${selector} a`)].map((b) => limpio(b));
  const acciones = (id: string) => botonesDe(`[data-acciones="${id}"]`);

  /** Responde a todo lo que la ficha pida, por su dirección, hasta que deje de pedir. */
  async function abrirCon(autoridades: readonly string[]): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades }),
        provideRouter([]),
      ],
    });
    fixture = TestBed.createComponent(DetalleSede);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('id', ID);
    fixture.detectChanges();
    for (let vuelta = 0; vuelta < 4; vuelta += 1) {
      await asentar(fixture);
      for (const peticion of http.match(() => true)) {
        const url = peticion.request.url;
        if (url === `${API}/headquarters/${ID}`) peticion.flush(SEDE);
        else if (url === `${API}/headquarters/${ID}/service-areas`) peticion.flush(AREAS);
        else if (url === `${API}/clients/${ID_CLIENTE}`)
          peticion.flush({ id: ID_CLIENTE, razonSocial: 'Hospital Central', estadoActivo: true });
        else if (url === `${API}/cities`)
          peticion.flush([{ id: ID_CIUDAD, nombre: 'Bogotá', idPais: 'co', estadoActivo: true }]);
        else if (url === `${API}/client-equipments/summary`) peticion.flush(CONTEOS);
        else if (url === `${API}/work-orders`) peticion.flush(ORDENES);
        else throw new Error(`Petición inesperada: ${peticion.request.method} ${url}`);
      }
    }
    await asentar(fixture);
  }

  afterEach(() => {
    try {
      http.verify();
    } finally {
      TestBed.resetTestingModule();
    }
  });

  for (const [rol, autoridades] of [
    ['el administrador (su grupo)', ADMINS],
    ['el administrador con solo admin.full', ['admin.full']],
    ['el SuperUsuario', ['super.admin.full']],
  ] as const) {
    it(`${rol} lo ve todo: editar y cerrar la sede, nueva área, y en cada área lo que le toca`, async () => {
      await abrirCon(autoridades);

      expect(botonesDe('[data-acciones-de-la-sede]')).toEqual([
        'Editar sede',
        'Nueva orden aquí',
        'Cerrar sede',
      ]);
      expect(raiz().querySelector('[data-nueva-area]')).not.toBeNull();
      expect(acciones('a1')).toEqual(['Registrar equipo', 'Renombrar', 'Cerrar']);
      expect(acciones('a2')).toEqual(['Registrar equipo', 'Renombrar', 'Cerrar']);
      expect(acciones('a3')).toEqual(['Pasar equipos a otra área']);
      expect(acciones('a4')).toEqual([]);
      expect(raiz().querySelector('[data-caja="equipos"]')).not.toBeNull();
      expect(raiz().querySelector('[data-caja="ordenes"]')).not.toBeNull();
    });
  }

  it('el ingeniero registra y pasa equipos y programa órdenes, pero no toca la sede ni sus áreas', async () => {
    await abrirCon(ENGINEERS);

    expect(botonesDe('[data-acciones-de-la-sede]')).toEqual(['Nueva orden aquí']);
    expect(raiz().querySelector('[data-nueva-area]')).toBeNull();
    expect(acciones('a1')).toEqual(['Registrar equipo']);
    expect(acciones('a2')).toEqual(['Registrar equipo']);
    // El área cerrada con equipos: puede sacarlos, que es lo que el servidor le deja (equipment.assign).
    expect(acciones('a3')).toEqual(['Pasar equipos a otra área']);
    expect(acciones('a4')).toEqual([]);
    expect(raiz().querySelector('[data-caja="equipos"]')).not.toBeNull();
    expect(raiz().querySelector('[data-caja="ordenes"]')).not.toBeNull();
  });

  it('el supervisor del cliente solo lee: ningún botón en la cabecera ni en las áreas', async () => {
    await abrirCon(CLIENTS);

    expect(botonesDe('[data-acciones-de-la-sede]')).toEqual([]);
    expect(raiz().querySelector('[data-nueva-area]')).toBeNull();
    for (const id of ['a1', 'a2', 'a3', 'a4']) {
      expect(acciones(id)).toEqual([]);
    }
    // Lee los equipos y las órdenes: las cajas y la franja están, sin nada que hacer en ellas.
    expect(raiz().querySelector('[data-caja="equipos"]')).not.toBeNull();
    expect(raiz().querySelector('section[aria-labelledby="ordenes-sede"]')).not.toBeNull();
    // El aviso del área cerrada con equipos sí lo lee: es un dato, no una acción.
    expect(limpio(raiz().querySelector('[data-aviso-de="a3"]'))).toContain(
      'Esta área se cerró con 11 equipos adentro.',
    );
  });
});

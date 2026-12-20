import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import {
  asentar,
  atenderRefresco,
  elegirEnBuscador,
  responderA,
} from '../../../../testing/pantalla';
import { instalarAlmacenamiento } from '../../../../testing/almacenamiento';
import { botonDe } from '../../../../testing/pie-de-ventana';
import { DetalleSede } from './detalle-sede';
import { ResultadoDePasar, VentanaPasarEquipos } from '../../equipment/area/ventana-pasar-equipos';
import { EquipoApi } from '../../equipment/equipo-api';

const API = 'http://localhost:8081/v1/api';
const ID = 's1';
const ID_CLIENTE = '11111111-1111-1111-1111-111111111111';
const ID_CIUDAD = '22222222-2222-2222-2222-222222222222';

const URL = `${API}/headquarters/${ID}`;
const URL_CIUDADES = `${API}/cities`;
const URL_AREAS = `${URL}/service-areas`;
const URL_AREA = `${API}/service-areas`;
const URL_CLIENTE = `${API}/clients/${ID_CLIENTE}`;
const URL_CONTEOS = `${API}/client-equipments/summary`;
const URL_ORDENES = `${API}/work-orders`;
const CLIENTE = { id: ID_CLIENTE, razonSocial: 'Hospital Central', estadoActivo: true };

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

const CIUDADES = [{ id: ID_CIUDAD, nombre: 'Bogotá', idPais: 'co', estadoActivo: true }];

// Datos inventados: un área abierta con equipos, una cerrada vacía, una abierta vacía y una cerrada con
// equipos, como la que hay en desarrollo con 11.
const AREAS = [
  { id: 'a1', nombre: 'Urgencias', idSede: ID, estadoActivo: true },
  { id: 'a2', nombre: 'Bodega vieja', idSede: ID, estadoActivo: false },
  { id: 'a3', nombre: 'Almacén', idSede: ID, estadoActivo: true },
  { id: 'a4', nombre: 'Rayos X', idSede: ID, estadoActivo: false },
];
const CONTEOS = [
  { idArea: 'a1', idSede: ID, idCliente: ID_CLIENTE, equipos: 34, fueraDeServicio: 0 },
  { idArea: 'a4', idSede: ID, idCliente: ID_CLIENTE, equipos: 11, fueraDeServicio: 1 },
  // De otra sede del mismo cliente: no cuenta en esta.
  { idArea: 'otra', idSede: 'otra', idCliente: ID_CLIENTE, equipos: 7, fueraDeServicio: 0 },
];
const ORDENES = [
  {
    id: 'o1',
    idSede: ID,
    estadoActivo: true,
    estadoEjecucion: 'EN_EJECUCION',
    fechaMantenimiento: '2026-10-06',
    tipoServicio: 'PREVENTIVO',
    equipos: [{ idEquipo: 'e1' }, { idEquipo: 'e2' }],
  },
  {
    id: 'o2',
    idSede: ID,
    estadoActivo: true,
    estadoEjecucion: 'EJECUTADA',
    fechaMantenimiento: '2026-09-01',
  },
  {
    id: 'o3',
    idSede: ID,
    estadoActivo: false,
    estadoEjecucion: 'CREADA',
    fechaMantenimiento: '2026-11-01',
  },
  {
    id: 'o4',
    idSede: 'otra',
    estadoActivo: true,
    estadoEjecucion: 'CREADA',
    fechaMantenimiento: '2026-11-01',
  },
];

/** Lo que un administrador trae y hace visible toda la pantalla, sin equipos ni órdenes. */
const AUTORIDADES = [
  'client.read',
  'client.write',
  // Las áreas se editan con la suya desde el 2026-10-26, como en el servidor.
  'service-area.write',
  'location.read',
];
const TODO = [
  ...AUTORIDADES,
  'equipment.read',
  'equipment.assign',
  'work-order.read',
  'work-order.write',
];

@Component({ selector: 'app-ficha-cliente-falsa', template: '' })
class FichaClienteFalsa {}

describe('Ficha de una sede', () => {
  let fixture: ComponentFixture<DetalleSede>;
  let http: HttpTestingController;

  function montar(autoridades: readonly string[] = AUTORIDADES): void {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades }),
        provideRouter([{ path: 'clientes/:id', component: FichaClienteFalsa }]),
      ],
    });
    fixture = TestBed.createComponent(DetalleSede);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('id', ID);
  }

  beforeEach(() => montar());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';
  const limpio = (el: Element | null | undefined) =>
    el?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  const fila = (id: string) => raiz().querySelector<HTMLElement>(`[data-area="${id}"]`)!;
  const acciones = (id: string) => raiz().querySelector<HTMLElement>(`[data-acciones="${id}"]`)!;
  const avisoDe = (id: string) => raiz().querySelector<HTMLElement>(`[data-aviso-de="${id}"]`);
  const cabecera = () => raiz().querySelector<HTMLElement>('[data-acciones-de-la-sede]')!;
  const botonesDe = (dentro: Element) =>
    [...dentro.querySelectorAll('button, a')].map((b) => limpio(b));
  /** Fuera de las ventanas: lo que se ve en la ficha. */
  const rojosDeLaFicha = () =>
    [...raiz().querySelectorAll('.boton-fuerte, .boton-primario')].filter(
      (b) => !b.closest('[role="dialog"]'),
    );

  async function abrir(
    sede: object = SEDE,
    opciones?: { status: number; statusText: string },
  ): Promise<void> {
    fixture.detectChanges();
    await responderA(fixture, http, URL, sede, opciones);
    await responderA(fixture, http, URL_CIUDADES, CIUDADES);
    // Las areas se piden siempre, tambien cuando la sede falla: son dos consultas independientes y
    // la de las areas sale al construir la pantalla, no al llegar la sede.
    await responderA(fixture, http, URL_AREAS, AREAS);
    // El cliente de la sede, para la línea de arriba: se pide cuando la sede llega.
    http.match(URL_CLIENTE).forEach((p) => p.flush(CLIENTE));
    await asentar(fixture);
  }

  /** Con equipos y órdenes: los conteos se piden por el cliente de la sede, que llega con ella. */
  async function abrirConTodo(autoridades: readonly string[] = TODO): Promise<void> {
    TestBed.resetTestingModule();
    montar(autoridades);
    await abrir();
    const conteos = http.match((r) => r.url === URL_CONTEOS);
    expect(conteos.map((r) => r.request.params.get('idCliente'))).toEqual([ID_CLIENTE]);
    conteos.forEach((p) => p.flush(CONTEOS));
    http.match(URL_ORDENES).forEach((p) => p.flush(ORDENES));
    await asentar(fixture);
  }

  /** Pulsa con el foco puesto, como una persona: el foco tiene que volver a él al cerrar. */
  function pulsar(boton: HTMLElement): void {
    boton.focus();
    boton.click();
    fixture.detectChanges();
  }

  /**
   * Responde a lo que piden las ventanas al abrirse —el área, sus equipos, el catálogo—: estas pruebas
   * miran la ficha, y lo de dentro de cada ventana tiene las suyas.
   */
  async function atenderVentana(): Promise<void> {
    for (let vuelta = 0; vuelta < 3; vuelta += 1) {
      await asentar(fixture);
      for (const peticion of http.match((r) => r.method === 'GET')) {
        const url = peticion.request.url;
        if (/\/service-areas\/[^/]+$/.test(url)) {
          peticion.flush({ ...AREAS[0], id: url.split('/').pop() });
        } else if (url === URL) {
          peticion.flush(SEDE);
        } else if (url === URL_CLIENTE) {
          peticion.flush(CLIENTE);
        } else if (url === URL_CIUDADES) {
          peticion.flush(CIUDADES);
        } else {
          peticion.flush([]);
        }
      }
    }
    await asentar(fixture);
  }

  afterEach(() => {
    // El nombre del cliente se pide cuando llega la sede y casi ninguna prueba lo mira: se responde
    // aqui para no repetirlo en cada una. Lo que si importa de el tiene su propia prueba.
    http.match(URL_CLIENTE).forEach((p) => p.flush(CLIENTE));
    http.verify();
  });

  it('ensena el nombre, la ciudad en palabras y la direccion legible', async () => {
    await abrir();

    expect(texto()).toContain('Sede Norte');
    expect(texto()).toContain('Bogotá');
    expect(texto()).toContain('Calle 100');
    expect(texto()).toContain('Carrera 15');
    // El identificador de la ciudad no se ve: un UUID en pantalla es una fuga de la base de datos.
    expect(texto()).not.toContain(ID_CIUDAD);
  });

  it('si el catalogo de ciudades no se pudo consultar, lo dice en vez de dejarlo en blanco', async () => {
    fixture.detectChanges();
    await responderA(fixture, http, URL, SEDE);
    await responderA(
      fixture,
      http,
      URL_CIUDADES,
      { code: 'ERR_LOCATION_002' },
      {
        status: 403,
        statusText: 'Forbidden',
      },
    );
    await responderA(fixture, http, URL_AREAS, AREAS);
    http.match(URL_CLIENTE).forEach((p) => p.flush(CLIENTE));
    await asentar(fixture);

    expect(texto()).toContain('No disponible');
  });

  it('vuelve al cliente del que es, con la flecha de volver', async () => {
    await abrir();

    const volver = [...raiz().querySelectorAll('a')].find(
      (a) => limpio(a) === 'Volver al cliente',
    )!;
    expect(volver.getAttribute('href')).toBe(`/clientes/${ID_CLIENTE}`);
    expect(volver.querySelector('[data-icono="volver"]')).not.toBeNull();
  });

  it('nombra al cliente arriba, enlazado a su ficha', async () => {
    await abrir();

    const enlace = raiz().querySelector('header p a');
    expect(enlace?.textContent?.trim()).toBe('Hospital Central');
    expect(enlace?.getAttribute('href')).toBe(`/clientes/${ID_CLIENTE}`);
  });

  it('el estado se dice en palabras, con el mismo color abierta y cerrada', async () => {
    await abrir({ ...SEDE, estadoActivo: false });
    const cerrada = raiz().querySelector('header p')!;

    expect(cerrada.textContent).toContain('Sede cerrada');
    const clases = cerrada.className;
    http.match(URL_CLIENTE).forEach((p) => p.flush(CLIENTE));
    TestBed.resetTestingModule();
    montar();
    await abrir();
    expect(raiz().querySelector('header p')!.className).toBe(clases);
  });

  it('ya no tiene encargados (V53): ni sección, ni columna, ni los pide', async () => {
    // Quien responde por el cliente es su supervisor, en todas sus sedes, y se nombra en su ficha.
    await abrir();

    expect(raiz().querySelector('section[aria-labelledby="encargados"]')).toBeNull();
    expect(texto()).not.toContain('Encargado');
    expect(http.match((r) => r.url.includes('/managers'))).toHaveLength(0);
  });

  it('un fallo del API se ensena traducido, con el codigo real de la sede', async () => {
    await abrir(
      { code: 'ERR_CLIENT_002', message: 'Headquarter not found', details: [] },
      { status: 404, statusText: 'Not Found' },
    );

    const aviso = raiz().querySelector('[role="alert"]');

    expect(aviso?.textContent).toContain('Esa sede no existe');
    expect(aviso?.textContent).not.toContain('not found');
  });

  describe('La cabecera (maqueta «Sede», 2026-12-17)', () => {
    it('lleva el filo negro y tres cajas: áreas abiertas, equipos instalados y órdenes abiertas', async () => {
      await abrirConTodo();

      expect(raiz().querySelector('header')!.className.split(' ')).toEqual(
        expect.arrayContaining(['border-t-4', 'border-t-ink']),
      );
      const caja = (nombre: string) => limpio(raiz().querySelector(`[data-caja="${nombre}"] dd`));
      // Dos áreas abiertas de cuatro; 34 + 11 equipos de esta sede, no los 7 de otra; una orden abierta.
      expect(caja('areas')).toBe('2');
      expect(caja('equipos')).toBe('45');
      expect(caja('ordenes')).toBe('1');
    });

    it('sin equipment.read ni work-order.read solo queda la caja de las áreas', async () => {
      await abrir();

      expect(raiz().querySelectorAll('[data-caja]')).toHaveLength(1);
      expect(raiz().querySelector('[data-caja="areas"]')).not.toBeNull();
    });

    it('un solo rojo, «Editar sede»; «Nueva orden aquí» y «Cerrar sede» son planos, con su icono', async () => {
      await abrirConTodo();

      expect(rojosDeLaFicha().map((b) => limpio(b))).toEqual(['Editar sede']);
      const iconos = [...cabecera().querySelectorAll('button, a')].map((b) => [
        limpio(b),
        b.querySelector('svg')?.getAttribute('data-icono'),
      ]);
      expect(iconos).toEqual([
        ['Editar sede', 'lapiz'],
        ['Nueva orden aquí', 'mas'],
        ['Cerrar sede', 'x'],
      ]);
      expect(botonDe(cabecera(), 'Nueva orden aquí').classList).toContain('boton-plano');
      expect(botonDe(cabecera(), 'Cerrar sede').classList).toContain('boton-plano');
    });

    it('«Nueva orden aquí» lleva al alta con el cliente y la sede puestos', async () => {
      await abrirConTodo();

      expect(botonDe(cabecera(), 'Nueva orden aquí').getAttribute('href')).toBe(
        `/ordenes/nueva?cliente=${ID_CLIENTE}&sede=${ID}`,
      );
    });
  });

  describe('«Editar sede» es una ventana sobre la ficha (cambio 11)', () => {
    it('abre la ventana con el cliente encima del título, y al cerrarla el foco vuelve al botón', async () => {
      await abrir();
      const editar = botonDe(cabecera(), 'Editar sede');
      pulsar(editar);
      await atenderVentana();

      const ventana = raiz().querySelector('[data-editar-sede][role="dialog"]')!;
      expect(limpio(ventana.querySelector('[data-del-cliente]'))).toBe('Hospital Central');
      // La página sigue existiendo para un enlace guardado, pero la ficha ya no lleva a ella.
      expect(raiz().querySelector(`a[href="/sedes/${ID}/editar"]`)).toBeNull();

      ventana.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      await asentar(fixture);

      expect(raiz().querySelector('[role="dialog"]')).toBeNull();
      expect(document.activeElement).toBe(botonDe(cabecera(), 'Editar sede'));
    });
  });

  describe('Cerrar una sede no es un clic', () => {
    it('el primer clic pide confirmacion, avisa de la consecuencia real y el rojo pasa a confirmar', async () => {
      await abrir();
      pulsar(botonDe(cabecera(), 'Cerrar sede'));
      await asentar(fixture);

      http.expectNone({ method: 'DELETE', url: URL });
      // La consecuencia no es cosmetica: el backend no deja abrir areas en una sede cerrada.
      expect(texto()).toContain('no se pueden abrir áreas');
      expect(rojosDeLaFicha().map((b) => limpio(b))).toEqual(['Confirmar cierre']);
      expect(botonDe(cabecera(), 'Editar sede').classList).toContain('boton-suave');
      expect(document.activeElement).toBe(botonDe(cabecera(), 'Confirmar cierre'));
    });

    it('cancelar devuelve el foco a «Cerrar sede» y el rojo a «Editar sede»', async () => {
      await abrir();
      pulsar(botonDe(cabecera(), 'Cerrar sede'));
      pulsar(botonDe(cabecera(), 'Cancelar'));
      await asentar(fixture);

      expect(document.activeElement).toBe(botonDe(cabecera(), 'Cerrar sede'));
      expect(rojosDeLaFicha().map((b) => limpio(b))).toEqual(['Editar sede']);
    });

    it('confirmar cierra y vuelve a la ficha del cliente', async () => {
      await abrir();
      pulsar(botonDe(cabecera(), 'Cerrar sede'));
      pulsar(botonDe(cabecera(), 'Confirmar cierre'));
      await asentar(fixture);

      http.expectOne({ method: 'DELETE', url: URL }).flush(null);
      await asentar(fixture);
      await atenderRefresco(fixture, http, URL, SEDE);
      await atenderRefresco(fixture, http, URL_AREAS, AREAS);
      // Cerrar una sede caduca también su cliente, que esta ficha nombra desde el rediseño.
      await atenderRefresco(fixture, http, URL_CLIENTE, CLIENTE);
      await asentar(fixture);

      expect(TestBed.inject(Router).url).toBe(`/clientes/${ID_CLIENTE}`);
    });

    it('una sede ya cerrada no ofrece cerrarse otra vez', async () => {
      await abrir({ ...SEDE, estadoActivo: false });

      expect(botonesDe(cabecera())).not.toContain('Cerrar sede');
    });
  });

  describe('Sus areas de servicio', () => {
    it('las lista: la cerrada lo dice, en gris', async () => {
      await abrir();

      expect(limpio(fila('a1').querySelector('td'))).toBe('Urgencias');
      expect(limpio(fila('a2').querySelector('td'))).toBe('Bodega vieja Cerrada');
      expect(fila('a2').querySelector('a')!.classList).toContain('text-neutral-700');
    });

    it('en lo estrecho la tabla pasa a tarjetas, medido por el contenido y no por la pantalla', async () => {
      await abrir();

      expect(raiz().querySelector('.\\@container')).not.toBeNull();
      const tabla = raiz().querySelector('table')!;
      expect(tabla.classList).toContain('@max-[40rem]:block');
      expect(tabla.getAttribute('role')).toBe('table');
      expect(fila('a1').getAttribute('role')).toBe('row');
      expect(fila('a1').classList).toContain('@max-[40rem]:flex');
      // Ningún nombre largo sin espacios se sale de su caja.
      expect(fila('a1').querySelector('a')!.classList).toContain('[overflow-wrap:anywhere]');
    });

    it('cada acción es un botón plano con su icono, y ninguno es rojo', async () => {
      await abrirConTodo();

      const iconos = [...acciones('a1').querySelectorAll('button')].map((b) => [
        limpio(b),
        b.querySelector('svg')?.getAttribute('data-icono'),
        b.classList.contains('boton-plano'),
      ]);
      expect(iconos).toEqual([
        ['Registrar equipo', 'mas', true],
        ['Renombrar', 'lapiz', true],
        ['Cerrar', 'x', true],
      ]);
      // Cada uno dice de qué área es, para quien no ve la fila.
      expect(botonDe(acciones('a1'), 'Cerrar').getAttribute('aria-label')).toBe('Cerrar Urgencias');
    });

    it('cada área dice sus equipos activos', async () => {
      await abrirConTodo();

      expect(limpio(fila('a1').querySelector('[data-equipos] b'))).toBe('34');
      expect(limpio(fila('a3').querySelector('[data-equipos] b'))).toBe('0');
    });

    describe('«Nueva área» es un botón con desplegable (cambio 12)', () => {
      const nuevaArea = () => raiz().querySelector<HTMLElement>('[data-nueva-area]')!;
      const campo = () => raiz().querySelector<HTMLInputElement>('#areaNueva');

      it('el campo no está a la vista hasta pulsarlo; al pulsarlo se despliega y el foco va a él', async () => {
        await abrir();

        expect(campo()).toBeNull();
        expect(nuevaArea().getAttribute('aria-expanded')).toBe('false');
        // Solo apunta al panel cuando el panel existe (2026-12-18).
        expect(nuevaArea().hasAttribute('aria-controls')).toBe(false);

        pulsar(nuevaArea());
        await asentar(fixture);

        expect(nuevaArea().getAttribute('aria-expanded')).toBe('true');
        expect(nuevaArea().getAttribute('aria-controls')).toBe('nueva-area');
        expect(raiz().querySelector('#nueva-area')).not.toBeNull();
        expect(document.activeElement).toBe(campo());
        expect(campo()!.getAttribute('aria-required')).toBe('true');
        // El rojo pasa a «Añadir área».
        expect(rojosDeLaFicha().map((b) => limpio(b))).toEqual(['Añadir área']);
      });

      it('añadir un área manda el nombre, recoge el campo, lo dice y devuelve el foco', async () => {
        await abrir();
        pulsar(nuevaArea());
        campo()!.value = 'Quirófanos';
        campo()!.dispatchEvent(new Event('input'));
        fixture.detectChanges();
        pulsar(botonDe(raiz().querySelector('#nueva-area')!, 'Añadir área'));
        await asentar(fixture);

        const alta = http.expectOne({ method: 'POST', url: URL_AREAS });

        expect(alta.request.body).toEqual({ nombre: 'Quirófanos' });
        alta.flush({ id: 'a5' });
        await asentar(fixture);
        await atenderRefresco(fixture, http, URL, SEDE);
        await atenderRefresco(fixture, http, URL_AREAS, AREAS);

        expect(campo()).toBeNull();
        expect(limpio(raiz().querySelector('[role="status"]'))).toBe(
          'Se añadió el área Quirófanos.',
        );
        expect(document.activeElement).toBe(nuevaArea());
      });

      it('un área sin nombre, o de espacios, no llega al servidor', async () => {
        await abrir();
        pulsar(nuevaArea());
        campo()!.value = '   ';
        campo()!.dispatchEvent(new Event('input'));
        fixture.detectChanges();
        pulsar(botonDe(raiz().querySelector('#nueva-area')!, 'Añadir área'));
        await asentar(fixture);

        http.expectNone({ method: 'POST', url: URL_AREAS });
        expect(texto()).toContain('El nombre del área es obligatorio');
        expect(campo()!.getAttribute('aria-invalid')).toBe('true');
      });

      it('«Cancelar» y Escape lo recogen y el foco vuelve a «Nueva área»', async () => {
        await abrir();
        pulsar(nuevaArea());
        pulsar(botonDe(raiz().querySelector('#nueva-area')!, 'Cancelar'));
        await asentar(fixture);

        expect(campo()).toBeNull();
        expect(document.activeElement).toBe(nuevaArea());

        pulsar(nuevaArea());
        await asentar(fixture);
        campo()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
        await asentar(fixture);
        expect(campo()).toBeNull();
        expect(nuevaArea().getAttribute('aria-expanded')).toBe('false');
      });

      it('en una sede cerrada no se ofrece, porque el backend lo rechaza', async () => {
        // No es una limitacion de la pantalla: la regla es del servidor, y ofrecer el formulario
        // prometeria algo que el servidor niega.
        await abrir({ ...SEDE, estadoActivo: false });

        expect(raiz().querySelector('[data-nueva-area]')).toBeNull();
        expect(texto()).toContain('no se pueden abrir áreas nuevas');
      });
    });

    it('«Renombrar» abre su ventana con el nombre de hoy, y al cerrarla el foco vuelve', async () => {
      await abrirConTodo();
      const renombrar = botonDe(acciones('a1'), 'Renombrar');
      pulsar(renombrar);
      await atenderVentana();

      const ventana = raiz().querySelector('[data-renombrar-area]')!;
      expect(ventana.querySelector<HTMLInputElement>('#nombre-del-area')!.value).toBe('Urgencias');
      expect(limpio(ventana.querySelector('[data-de-donde]'))).toBe(
        'Sede Norte · Hospital Central',
      );
      expect(limpio(ventana.querySelector('[data-ayuda]'))).toContain('Sus 34 equipos');

      botonDe(ventana, 'Cancelar').click();
      await asentar(fixture);
      expect(raiz().querySelector('[data-renombrar-area]')).toBeNull();
      expect(document.activeElement).toBe(botonDe(acciones('a1'), 'Renombrar'));
    });

    it('«Registrar equipo» abre la ventana de Equipos con el área dada, y solo en las abiertas', async () => {
      await abrirConTodo();

      expect(botonesDe(acciones('a3'))).toContain('Registrar equipo');
      expect(botonesDe(acciones('a2'))).not.toContain('Registrar equipo');
      // La página sigue para un enlace guardado, pero la ficha ya no lleva a ella.
      expect(raiz().querySelector('a[href="/areas/a1/equipos/nuevo"]')).toBeNull();

      pulsar(botonDe(acciones('a1'), 'Registrar equipo'));
      await atenderVentana();

      const ventana = raiz().querySelector('[data-registrar][role="dialog"]')!;
      expect(limpio(ventana.querySelector('[data-de-donde]'))).toBe('Urgencias · Sede Norte');
      expect(ventana.querySelector('[data-donde-con-candado]')).not.toBeNull();

      botonDe(ventana, 'Cancelar').click();
      await asentar(fixture);
      expect(document.activeElement).toBe(botonDe(acciones('a1'), 'Registrar equipo'));
    });

    describe('«Cerrar» un área, en sus tres casos (cambios 12 y 15)', () => {
      it('con equipos no llama a cerrar: dice por qué en su fila y ofrece pasarlos', async () => {
        await abrirConTodo();
        pulsar(botonDe(acciones('a1'), 'Cerrar'));
        await asentar(fixture);

        http.expectNone({ method: 'DELETE', url: `${URL_AREA}/a1` });
        expect(limpio(avisoDe('a1'))).toBe(
          'No se puede cerrar Urgencias: tiene 34 equipos. Páselos primero a otra área. Un equipo en un área cerrada no puede entrar en órdenes nuevas.',
        );
        expect(botonesDe(acciones('a1'))).toEqual(['Pasar equipos a otra área', 'Entendido']);
        expect(botonDe(acciones('a1'), 'Pasar equipos a otra área').classList).toContain(
          'boton-fuerte',
        );
        expect(
          botonDe(acciones('a1'), 'Pasar equipos a otra área')
            .querySelector('[data-icono]')!
            .getAttribute('data-icono'),
        ).toBe('pasar');
        expect(rojosDeLaFicha().map((b) => limpio(b))).toEqual(['Pasar equipos a otra área']);
        expect(document.activeElement).toBe(botonDe(acciones('a1'), 'Pasar equipos a otra área'));
        // Para quien no ve la fila, el botón dice de qué área (2026-12-18).
        expect(
          botonDe(acciones('a1'), 'Pasar equipos a otra área').getAttribute('aria-label'),
        ).toBe('Pasar equipos a otra área, desde Urgencias');
      });

      it('«Entendido» lo quita y el foco vuelve a «Cerrar»', async () => {
        await abrirConTodo();
        pulsar(botonDe(acciones('a1'), 'Cerrar'));
        pulsar(botonDe(acciones('a1'), 'Entendido'));
        await asentar(fixture);

        expect(avisoDe('a1')).toBeNull();
        expect(document.activeElement).toBe(botonDe(acciones('a1'), 'Cerrar'));
      });

      it('sin equipment.assign el aviso solo deja «Entendido», sin rojo', async () => {
        await abrirConTodo(TODO.filter((a) => a !== 'equipment.assign'));
        pulsar(botonDe(acciones('a1'), 'Cerrar'));
        await asentar(fixture);

        expect(botonesDe(acciones('a1'))).toEqual(['Entendido']);
        expect(rojosDeLaFicha().map((b) => limpio(b))).toEqual(['Editar sede']);
      });

      it('sin equipos pide confirmar en su fila, y dice que no se puede volver a abrir', async () => {
        await abrirConTodo();
        pulsar(botonDe(acciones('a3'), 'Cerrar'));
        await asentar(fixture);

        http.expectNone({ method: 'DELETE', url: `${URL_AREA}/a3` });
        expect(limpio(avisoDe('a3'))).toBe(
          '¿Cerrar el área Almacén? No se puede volver a abrir. No tiene equipos.',
        );
        expect(botonesDe(acciones('a3'))).toEqual(['Confirmar cierre', 'Cancelar']);
        expect(rojosDeLaFicha().map((b) => limpio(b))).toEqual(['Confirmar cierre']);
        expect(document.activeElement).toBe(botonDe(acciones('a3'), 'Confirmar cierre'));
      });

      it('confirmado, la cierra, lo dice y caduca la sede, sus áreas y los equipos', async () => {
        await abrirConTodo();
        pulsar(botonDe(acciones('a3'), 'Cerrar'));
        pulsar(botonDe(acciones('a3'), 'Confirmar cierre'));
        await asentar(fixture);

        http.expectOne({ method: 'DELETE', url: `${URL_AREA}/a3` }).flush(null);
        await asentar(fixture);
        await atenderRefresco(fixture, http, URL, SEDE);
        await atenderRefresco(fixture, http, URL_AREAS, AREAS);
        await atenderRefresco(fixture, http, `${URL_CONTEOS}?idCliente=${ID_CLIENTE}`, CONTEOS);
        await atenderRefresco(fixture, http, URL_ORDENES, ORDENES);

        expect(avisoDe('a3')).toBeNull();
        expect(limpio(raiz().querySelector('[role="status"]'))).toBe('Se cerró el área Almacén.');
      });

      it('sin saber cuántos equipos tiene (sin equipment.read) pide confirmar, sin decir que no tiene', async () => {
        await abrir();
        pulsar(botonDe(acciones('a1'), 'Cerrar'));
        await asentar(fixture);

        expect(limpio(avisoDe('a1'))).toBe(
          '¿Cerrar el área Urgencias? No se puede volver a abrir.',
        );
        pulsar(botonDe(acciones('a1'), 'Cancelar'));
      });

      it('si aun así el servidor responde que tiene equipos (409), dice lo mismo que el primer caso', async () => {
        await abrirConTodo();
        pulsar(botonDe(acciones('a3'), 'Cerrar'));
        pulsar(botonDe(acciones('a3'), 'Confirmar cierre'));
        await asentar(fixture);

        http
          .expectOne({ method: 'DELETE', url: `${URL_AREA}/a3` })
          .flush(
            { code: 'ERR_CLIENT_012', message: 'The service area still has active equipment' },
            { status: 409, statusText: 'Conflict' },
          );
        await asentar(fixture);
        // Los conteos eran viejos: se piden otra vez, y ahora tiene uno.
        await atenderRefresco(fixture, http, `${URL_CONTEOS}?idCliente=${ID_CLIENTE}`, [
          ...CONTEOS,
          { idArea: 'a3', idSede: ID, idCliente: ID_CLIENTE, equipos: 1, fueraDeServicio: 0 },
        ]);

        expect(limpio(avisoDe('a3'))).toContain('No se puede cerrar Almacén: tiene 1 equipo.');
        expect(botonesDe(acciones('a3'))).toEqual(['Pasar equipos a otra área', 'Entendido']);
        // No es un error de la pantalla: el aviso está en la fila, no arriba.
        expect(raiz().querySelector('[role="alert"]')).toBeNull();
      });

      it('otro fallo al cerrar se dice en la fila donde se confirmó, no arriba de la página', async () => {
        await abrirConTodo();
        pulsar(botonDe(acciones('a3'), 'Cerrar'));
        pulsar(botonDe(acciones('a3'), 'Confirmar cierre'));
        await asentar(fixture);
        http
          .expectOne({ method: 'DELETE', url: `${URL_AREA}/a3` })
          .flush({ code: 'ERR_CLIENT_003' }, { status: 404, statusText: 'Not Found' });
        await asentar(fixture);

        const fallo = avisoDe('a3')!.querySelector('[data-fallo-al-cerrar]')!;
        expect(fallo.getAttribute('role')).toBe('alert');
        expect(limpio(fallo)).toBe('Esa área de servicio no existe o fue cerrada.');
        expect(raiz().querySelectorAll('[role="alert"]')).toHaveLength(1);
        expect(botonesDe(acciones('a3'))).toEqual(['Confirmar cierre', 'Cancelar']);
      });

      it('un área cerrada con equipos dice por qué y solo ofrece pasarlos', async () => {
        await abrirConTodo();
        // El recuadro ocupa la fila entera, sin la medida de lectura de los párrafos (QA, 2026-12-18).
        expect(avisoDe('a4')!.querySelector('p')!.classList).toContain('max-w-none');

        expect(limpio(avisoDe('a4'))).toBe(
          'Esta área se cerró con 11 equipos adentro. Mientras sigan aquí no pueden entrar en órdenes nuevas.',
        );
        expect(botonesDe(acciones('a4'))).toEqual(['Pasar equipos a otra área']);
        expect(botonDe(acciones('a4'), 'Pasar equipos a otra área').classList).toContain(
          'boton-plano',
        );
        // Una cerrada vacía no dice nada y no ofrece ninguna acción: ni se vuelve a cerrar ni se renombra.
        expect(avisoDe('a2')).toBeNull();
        expect(botonesDe(acciones('a2'))).toEqual([]);
      });
    });

    describe('«Pasar equipos a otra área» (cambio 16)', () => {
      it('si pasaron sin confirmarlo (504) y se cancela la ventana, el aviso de «tiene equipos» se va (QA, 2026-12-18)', async () => {
        const desinstalar = instalarAlmacenamiento();
        try {
          const UNO = [{ id: 'e1', codigoInterno: 'E1AAAA', serie: 'SN-1', estadoActivo: true }];
          const RESUMEN = [
            {
              id: ID,
              nombre: 'Sede Norte',
              idCliente: ID_CLIENTE,
              abierta: true,
              areas: [
                { id: 'a1', nombre: 'Urgencias', abierta: true },
                { id: 'a3', nombre: 'Almacén', abierta: true },
              ],
            },
          ];
          // Tras el traslado los recuentos ya no le dan ninguno a Urgencias.
          let conteos: object[] = CONTEOS;
          let equiposDeUrgencias: object[] = UNO;
          const responderTodo = async () => {
            for (let vuelta = 0; vuelta < 4; vuelta += 1) {
              await asentar(fixture);
              for (const p of http.match((r) => r.method === 'GET')) {
                const url = p.request.url;
                if (url === `${URL_AREA}/a1`) p.flush(AREAS[0]);
                else if (url === `${URL_AREA}/a1/equipments`) p.flush(equiposDeUrgencias);
                else if (url === URL) p.flush(SEDE);
                else if (url === URL_AREAS) p.flush(AREAS);
                else if (url === URL_CLIENTE) p.flush(CLIENTE);
                else if (url === URL_CONTEOS) p.flush(conteos);
                else if (url === URL_ORDENES) p.flush(ORDENES);
                else if (url === `${API}/headquarters/summary`) p.flush(RESUMEN);
                else if (url === `${API}/client-equipments/overview`) p.flush({ filas: [] });
                else throw new Error(`Petición inesperada: ${url}`);
              }
            }
            await asentar(fixture);
          };

          await abrirConTodo();
          // Cerrar un área con equipos: el aviso, con su botón rojo.
          pulsar(botonDe(acciones('a1'), 'Cerrar'));
          await asentar(fixture);
          expect(limpio(avisoDe('a1'))).toContain('No se puede cerrar Urgencias');
          pulsar(botonDe(acciones('a1'), 'Pasar equipos a otra área'));
          await responderTodo();

          // En la ventana: el destino y «Pasar 1 equipo».
          await elegirEnBuscador(fixture, 'areaDestino', 'Almacén');
          await asentar(fixture);
          const ventana = raiz().querySelector<HTMLElement>('[data-pasar-equipos]')!;
          ventana.querySelector('form')!.dispatchEvent(new Event('submit'));
          await asentar(fixture);

          // El servidor los pasa, pero la respuesta no llega: un 504 del proxy.
          http
            .expectOne({ method: 'PATCH', url: `${API}/client-equipments/service-area/a3` })
            .flush(null, { status: 504, statusText: 'Gateway Timeout' });
          conteos = CONTEOS.filter((conteo) => conteo.idArea !== 'a1');
          equiposDeUrgencias = [];
          await responderTodo();
          expect(limpio(ventana.querySelector('[role="alert"]'))).toContain(
            'No se pudo confirmar si pasaron',
          );

          // Se cancela la ventana.
          botonDe(ventana, 'Cancelar').click();
          await responderTodo();

          expect(raiz().querySelector('[data-pasar-equipos]')).toBeNull();
          expect(limpio(fila('a1').querySelector('[data-equipos] b'))).toBe('0');
          expect(avisoDe('a1')).toBeNull();
          expect(botonesDe(acciones('a1'))).toEqual(['Registrar equipo', 'Renombrar', 'Cerrar']);
          expect(rojosDeLaFicha().map((b) => limpio(b))).toEqual(['Editar sede']);
          expect(document.activeElement).toBe(botonDe(acciones('a1'), 'Cerrar'));
        } finally {
          desinstalar();
        }
      });

      it('si los recuentos se refrescan con la ventana abierta y ya no tiene equipos, el aviso también se va', async () => {
        await abrirConTodo();
        pulsar(botonDe(acciones('a1'), 'Cerrar'));
        pulsar(botonDe(acciones('a1'), 'Pasar equipos a otra área'));
        await atenderVentana();

        void TestBed.inject(QueryClient).invalidateQueries({ queryKey: EquipoApi.CLAVE_RESUMEN });
        await asentar(fixture);
        await atenderRefresco(
          fixture,
          http,
          `${URL_CONTEOS}?idCliente=${ID_CLIENTE}`,
          CONTEOS.filter((conteo) => conteo.idArea !== 'a1'),
        );
        expect(avisoDe('a1')).toBeNull();

        raiz()
          .querySelector('[data-pasar-equipos]')!
          .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
        await asentar(fixture);
        // El botón que la abrió ya no está: el foco va a «Cerrar» de la fila, no al body.
        expect(document.activeElement).toBe(botonDe(acciones('a1'), 'Cerrar'));
      });

      it('sin ventana abierta y con el foco en el aviso, si el área se queda sin equipos el foco pasa a «Cerrar»', async () => {
        await abrirConTodo();
        pulsar(botonDe(acciones('a1'), 'Cerrar'));
        // El foco queda en el aviso, en «Entendido»; otro usuario saca los equipos y los recuentos se refrescan.
        botonDe(acciones('a1'), 'Entendido').focus();

        void TestBed.inject(QueryClient).invalidateQueries({ queryKey: EquipoApi.CLAVE_RESUMEN });
        await asentar(fixture);
        await atenderRefresco(
          fixture,
          http,
          `${URL_CONTEOS}?idCliente=${ID_CLIENTE}`,
          CONTEOS.filter((conteo) => conteo.idArea !== 'a1'),
        );
        await asentar(fixture);

        expect(avisoDe('a1')).toBeNull();
        // El botón que tenía el foco se fue con el aviso: el foco no se pierde en el body.
        expect(document.activeElement).toBe(botonDe(acciones('a1'), 'Cerrar'));
      });

      it('desde el aviso de «Cerrar» abre la ventana del área, y al terminar la ficha dice qué pasó', async () => {
        await abrirConTodo();
        pulsar(botonDe(acciones('a1'), 'Cerrar'));
        pulsar(botonDe(acciones('a1'), 'Pasar equipos a otra área'));
        await atenderVentana();

        const ventana = fixture.debugElement.query(By.directive(VentanaPasarEquipos));
        expect(ventana.componentInstance.idArea()).toBe('a1');

        ventana.componentInstance.pasados.emit({
          origen: 'Urgencias',
          destino: 'Consulta externa',
          pasaron: 32,
          quedan: 2,
          origenAbierta: true,
          rechazados: [
            { uid: '7D6E5F', nombre: 'Tensiómetro', motivo: 'está en una orden sin ejecutar' },
          ],
          noEnviados: 0,
          sinConfirmar: 0,
          fallo: '',
        });
        await asentar(fixture);

        expect(raiz().querySelector('[data-pasar-equipos]')).toBeNull();
        expect(avisoDe('a1')).toBeNull();
        const estado = raiz().querySelector('[role="status"]')!;
        expect(limpio(estado)).toBe(
          '32 equipos pasaron de Urgencias a Consulta externa. En Urgencias quedan 2. No pasó: 7D6E5F · Tensiómetro: está en una orden sin ejecutar.',
        );
        // El botón que la abrió se fue con el aviso: el foco va a lo que la ficha dice.
        expect(document.activeElement).toBe(estado.querySelector('[data-resultado]'));
        // Una línea de estado, nunca dentro de un aviso de error.
        expect(estado.closest('[role="alert"]')).toBeNull();
      });

      describe('El foco al terminar, se refresquen los recuentos antes o después de cerrar', () => {
        const SACADOS: ResultadoDePasar = {
          origen: 'Rayos X',
          destino: 'Urgencias',
          pasaron: 11,
          quedan: 0,
          origenAbierta: false,
          rechazados: [],
          noEnviados: 0,
          sinConfirmar: 0,
          fallo: '',
        };
        const sinRayosX = CONTEOS.filter((conteo) => conteo.idArea !== 'a4');
        const pasarDeRayosX = () => botonDe(acciones('a4'), 'Pasar equipos a otra área');

        async function abrirLaVentanaDeRayosX(): Promise<void> {
          await abrirConTodo();
          pulsar(pasarDeRayosX());
          await atenderVentana();
        }

        /** Lo que hace el traslado al terminar: los recuentos se piden de nuevo. */
        async function refrescarRecuentos(conteos: object): Promise<void> {
          void TestBed.inject(QueryClient).invalidateQueries({
            queryKey: EquipoApi.CLAVE_RESUMEN,
          });
          await asentar(fixture);
          await atenderRefresco(fixture, http, `${URL_CONTEOS}?idCliente=${ID_CLIENTE}`, conteos);
        }

        function terminar(resultado: ResultadoDePasar): void {
          fixture.debugElement
            .query(By.directive(VentanaPasarEquipos))
            .componentInstance.pasados.emit(resultado);
        }

        const resultado = () => raiz().querySelector('[data-resultado]');

        it('sin equipos que queden, cerrando primero: el foco va a la línea de resultado y se queda', async () => {
          await abrirLaVentanaDeRayosX();
          terminar(SACADOS);
          await asentar(fixture);

          expect(document.activeElement).toBe(resultado());
          await refrescarRecuentos(sinRayosX);

          expect(raiz().querySelector('[data-acciones="a4"] button')).toBeNull();
          expect(document.activeElement).toBe(resultado());
        });

        it('sin equipos que queden, refrescando primero: también a la línea de resultado', async () => {
          await abrirLaVentanaDeRayosX();
          await refrescarRecuentos(sinRayosX);
          expect(raiz().querySelector('[data-acciones="a4"] button')).toBeNull();

          terminar(SACADOS);
          await asentar(fixture);

          expect(document.activeElement).toBe(resultado());
          expect(document.activeElement).not.toBe(document.body);
        });

        it('si quedan equipos el botón sigue, y el foco vuelve a él en los dos órdenes', async () => {
          const quedanDos = sinRayosX.concat({ ...CONTEOS[1], equipos: 2 });
          await abrirLaVentanaDeRayosX();
          terminar({ ...SACADOS, pasaron: 9, quedan: 2 });
          await asentar(fixture);
          await refrescarRecuentos(quedanDos);

          expect(document.activeElement).toBe(pasarDeRayosX());

          pulsar(pasarDeRayosX());
          await atenderVentana();
          await refrescarRecuentos(quedanDos);
          terminar({ ...SACADOS, pasaron: 0, quedan: 2 });
          await asentar(fixture);

          expect(document.activeElement).toBe(pasarDeRayosX());
        });
      });

      it('desde un área cerrada con equipos también, y sin equipment.assign no se ofrece', async () => {
        await abrirConTodo();
        pulsar(botonDe(acciones('a4'), 'Pasar equipos a otra área'));
        await atenderVentana();

        expect(
          fixture.debugElement.query(By.directive(VentanaPasarEquipos)).componentInstance.idArea(),
        ).toBe('a4');
        raiz()
          .querySelector('[data-pasar-equipos]')!
          .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
        await asentar(fixture);
        expect(document.activeElement).toBe(botonDe(acciones('a4'), 'Pasar equipos a otra área'));

        http.match(URL_CLIENTE).forEach((p) => p.flush(CLIENTE));
        TestBed.resetTestingModule();
        await abrirConTodo(TODO.filter((a) => a !== 'equipment.assign'));
        expect(botonesDe(acciones('a4'))).toEqual([]);
        expect(avisoDe('a4')).not.toBeNull();
      });
    });
  });

  describe('Las órdenes de esta sede, en la franja oscura', () => {
    it('lista las abiertas de esta sede: ni ejecutadas, ni anuladas, ni de otra', async () => {
      await abrirConTodo();

      const franja = raiz().querySelector('section[aria-labelledby="ordenes-sede"]')!;
      expect(franja.classList).toContain('bg-ink');
      expect([...franja.querySelectorAll('a')].map((a) => a.getAttribute('href'))).toEqual([
        '/ordenes/o1',
      ]);
      expect(limpio(franja.querySelector('a'))).toBe(
        'En ejecución · 06 oct 2026 Preventivo · 2 equipos',
      );
    });

    it('sin work-order.* ni equipment.* no pide ni pinta órdenes, conteos ni el alta', async () => {
      await abrir();

      expect(http.match(URL_ORDENES)).toHaveLength(0);
      expect(http.match((r) => r.url === URL_CONTEOS)).toHaveLength(0);
      expect(raiz().querySelector('section[aria-labelledby="ordenes-sede"]')).toBeNull();
      expect(texto()).not.toContain('Nueva orden aquí');
      expect(texto()).not.toContain('Registrar equipo');
    });
  });

  describe('Quien solo lee, como el supervisor del cliente (2026-10-26)', () => {
    // No se le ofrece lo que el servidor le rechazaría: la sede pide client.write, y sus áreas,
    // service-area.write.
    const botones = () => [...raiz().querySelectorAll('button')].map((b) => limpio(b));

    async function abrirCon(autoridades: readonly string[], sede: object = SEDE): Promise<void> {
      TestBed.resetTestingModule();
      montar(autoridades);
      fixture.detectChanges();
      await responderA(fixture, http, URL, sede);
      await responderA(fixture, http, URL_AREAS, AREAS);
      http.match(URL_CLIENTE).forEach((p) => p.flush(CLIENTE));
      await asentar(fixture);
    }

    it('no tiene Editar ni Cerrar sede', async () => {
      await abrirCon(['client.read']);

      expect(botones()).not.toContain('Editar sede');
      expect(botones()).not.toContain('Cerrar sede');
    });

    it('ve las áreas y no las toca: ni renombrar, ni cerrar, ni añadir', async () => {
      await abrirCon(['client.read']);

      expect(texto()).toContain(AREAS[0].nombre);
      expect(botones()).not.toContain('Renombrar');
      expect(botones()).not.toContain('Cerrar');
      expect(botones()).not.toContain('Nueva área');
    });

    it('en una sede cerrada no le explica por qué no puede abrir áreas: no podría de todos modos', async () => {
      await abrirCon(['client.read'], { ...SEDE, estadoActivo: false });

      expect(texto()).not.toContain('no se pueden abrir áreas nuevas');
    });

    it('un área cerrada no se renombra desde la ficha, tenga o no equipos (2026-12-18)', async () => {
      await abrirCon(['client.read', 'service-area.write']);

      expect(botonesDe(acciones('a2'))).toEqual([]);
      expect(botonesDe(acciones('a4'))).toEqual([]);
      expect(botonesDe(acciones('a1'))).toContain('Renombrar');
    });

    it('quien edita las áreas sin editar la sede toca las áreas y no la sede', async () => {
      await abrirCon(['client.read', 'service-area.write']);

      expect(botones()).toContain('Renombrar');
      expect(botones()).toContain('Nueva área');
      expect(botones()).not.toContain('Editar sede');
      expect(botones()).not.toContain('Cerrar sede');
    });
  });

  describe('casos límite al cerrar y añadir áreas (QA, ronda completa 2)', () => {
    it('si los recuentos no llegan, «Cerrar» no afirma que el área no tiene equipos', async () => {
      TestBed.resetTestingModule();
      montar(TODO);
      await abrir();
      http
        .match((r) => r.url === URL_CONTEOS)
        .forEach((p) => p.flush(null, { status: 500, statusText: 'Server Error' }));
      http.match(URL_ORDENES).forEach((p) => p.flush(ORDENES));
      await asentar(fixture);

      pulsar(botonDe(acciones('a3'), 'Cerrar'));
      await asentar(fixture);

      expect(limpio(avisoDe('a3'))).toBe('¿Cerrar el área Almacén? No se puede volver a abrir.');
    });

    it('«Añadir área» dos veces mientras guarda la manda una sola', async () => {
      await abrir();
      pulsar(raiz().querySelector<HTMLElement>('[data-nueva-area]')!);
      const campo = raiz().querySelector<HTMLInputElement>('#areaNueva')!;
      campo.value = 'Quirófanos';
      campo.dispatchEvent(new Event('input'));
      fixture.detectChanges();
      const anadir = botonDe(raiz().querySelector('#nueva-area')!, 'Añadir área');
      pulsar(anadir);
      await asentar(fixture);
      expect(anadir.getAttribute('aria-disabled')).toBe('true');
      pulsar(anadir);
      await asentar(fixture);

      http.expectOne({ method: 'POST', url: URL_AREAS }).flush({ id: 'a5' });
      await asentar(fixture);
      await atenderRefresco(fixture, http, URL, SEDE);
      await atenderRefresco(fixture, http, URL_AREAS, AREAS);
    });

    it('«Confirmar cierre» dos veces mientras cierra lo manda una sola', async () => {
      await abrirConTodo();
      pulsar(botonDe(acciones('a3'), 'Cerrar'));
      const confirmar = botonDe(acciones('a3'), 'Confirmar cierre');
      pulsar(confirmar);
      await asentar(fixture);
      pulsar(confirmar);
      await asentar(fixture);

      http.expectOne({ method: 'DELETE', url: `${URL_AREA}/a3` }).flush(null);
      await asentar(fixture);
      await atenderRefresco(fixture, http, URL, SEDE);
      await atenderRefresco(fixture, http, URL_AREAS, AREAS);
      await atenderRefresco(fixture, http, `${URL_CONTEOS}?idCliente=${ID_CLIENTE}`, CONTEOS);
      await atenderRefresco(fixture, http, URL_ORDENES, ORDENES);
    });

    it('tras cerrar un área, pasar equipos de otra dice solo lo que pasó, no el cierre de antes', async () => {
      await abrirConTodo();
      pulsar(botonDe(acciones('a3'), 'Cerrar'));
      pulsar(botonDe(acciones('a3'), 'Confirmar cierre'));
      await asentar(fixture);
      http.expectOne({ method: 'DELETE', url: `${URL_AREA}/a3` }).flush(null);
      await asentar(fixture);
      await atenderRefresco(fixture, http, URL, SEDE);
      await atenderRefresco(fixture, http, URL_AREAS, AREAS);
      await atenderRefresco(fixture, http, `${URL_CONTEOS}?idCliente=${ID_CLIENTE}`, CONTEOS);
      await atenderRefresco(fixture, http, URL_ORDENES, ORDENES);
      expect(limpio(raiz().querySelector('[role="status"]'))).toBe('Se cerró el área Almacén.');

      pulsar(botonDe(acciones('a1'), 'Cerrar'));
      pulsar(botonDe(acciones('a1'), 'Pasar equipos a otra área'));
      await atenderVentana();
      fixture.debugElement.query(By.directive(VentanaPasarEquipos)).componentInstance.pasados.emit({
        origen: 'Urgencias',
        destino: 'Consulta externa',
        pasaron: 34,
        quedan: 0,
        origenAbierta: true,
        rechazados: [],
        noEnviados: 0,
        sinConfirmar: 0,
        fallo: '',
      });
      await asentar(fixture);

      expect(limpio(raiz().querySelector('[role="status"]'))).not.toContain('Se cerró');
      http.match(() => true).forEach((p) => p.flush([]));
    });

    it('tras un 409 de «tiene equipos», volver a pedir el cierre no arrastra ese fallo como error', async () => {
      await abrir();
      pulsar(botonDe(acciones('a3'), 'Cerrar'));
      pulsar(botonDe(acciones('a3'), 'Confirmar cierre'));
      await asentar(fixture);
      http
        .expectOne({ method: 'DELETE', url: `${URL_AREA}/a3` })
        .flush({ code: 'ERR_CLIENT_012' }, { status: 409, statusText: 'Conflict' });
      await asentar(fixture);
      http.match(() => true).forEach((p) => p.flush(p.request.url === URL_AREAS ? AREAS : SEDE));
      await asentar(fixture);

      for (const nombre of ['Entendido', 'Cancelar']) {
        const boton = [...acciones('a3').querySelectorAll('button')].find(
          (b) => limpio(b) === nombre,
        );
        boton?.click();
      }
      await asentar(fixture);
      pulsar(botonDe(acciones('a3'), 'Cerrar'));
      await asentar(fixture);

      expect(avisoDe('a3')?.querySelector('[data-fallo-al-cerrar]') ?? null).toBeNull();
      expect(raiz().querySelector('[role="alert"]')).toBeNull();
    });
  });
});

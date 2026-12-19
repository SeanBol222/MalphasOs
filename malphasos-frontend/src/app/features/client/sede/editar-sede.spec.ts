import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import {
  asentar,
  atenderRefresco,
  escribirEnBuscador,
  responderA,
  sugerenciasDe,
} from '../../../../testing/pantalla';
import {
  botonDe,
  esperarPieAlFondo,
  esperarPieDeTinta,
  pieDeTinta,
} from '../../../../testing/pie-de-ventana';
import { esperarCampoYLuegoElPie } from '../../../../testing/orden-del-pie';
import { EditarSede } from './editar-sede';

const ID = 's1';
const ID_CIUDAD = '22222222-2222-2222-2222-222222222222';
const OTRA_CIUDAD = '33333333-3333-3333-3333-333333333333';

const URL = `http://localhost:8081/v1/api/headquarters/${ID}`;
const URL_CIUDADES = 'http://localhost:8081/v1/api/cities';

const SEDE = {
  id: ID,
  nombre: 'Sede Norte',
  idCliente: '11111111-1111-1111-1111-111111111111',
  idCiudad: ID_CIUDAD,
  calle: '100',
  carrera: '15',
  numero: '20-30',
  estadoActivo: true,
};

const CIUDADES = [
  { id: ID_CIUDAD, nombre: 'Bogotá', idPais: 'co', estadoActivo: true },
  { id: OTRA_CIUDAD, nombre: 'Lima', idPais: 'pe', estadoActivo: true },
];

@Component({ selector: 'app-ficha-sede-falsa', template: '' })
class FichaSedeFalsa {}

describe('Edicion de una sede', () => {
  let fixture: ComponentFixture<EditarSede>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        provideRouter([{ path: 'sedes/:id', component: FichaSedeFalsa }]),
      ],
    });
    fixture = TestBed.createComponent(EditarSede);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('id', ID);
  });

  const raiz = () => fixture.nativeElement as HTMLElement;

  async function abrir(): Promise<void> {
    fixture.detectChanges();
    await responderA(fixture, http, URL, SEDE);
    await responderA(fixture, http, URL_CIUDADES, CIUDADES);
  }

  function escribir(id: string, valor: string): void {
    const campo = raiz().querySelector<HTMLInputElement | HTMLSelectElement>(`#${id}`)!;
    campo.value = valor;
    campo.dispatchEvent(new Event(campo instanceof HTMLSelectElement ? 'change' : 'input'));
    fixture.detectChanges();
  }

  async function enviar(): Promise<void> {
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await asentar(fixture);
  }

  it('llega con los datos de la sede ya puestos', async () => {
    await abrir();

    expect(raiz().querySelector<HTMLInputElement>('#nombre')!.value).toBe('Sede Norte');
    expect(raiz().querySelector<HTMLInputElement>('#idCiudad')!.value).toBe('Bogotá');
    expect(raiz().querySelector<HTMLInputElement>('#calle')!.value).toBe('100');
  });

  it('busca en todas las ciudades y no solo en las del pais: corregir una mal elegida es el caso', async () => {
    // Al dar de alta se recortan por el pais del cliente; aqui el cliente no se consulta, y recortar
    // con un dato que no se tiene esconderia justo la ciudad correcta.
    await abrir();
    await escribirEnBuscador(fixture, 'idCiudad', 'li');

    expect(sugerenciasDe(fixture, 'idCiudad')).toEqual(['Lima']);
  });

  it('manda un PATCH con los cinco campos que el contrato admite', async () => {
    await abrir();
    escribir('nombre', 'Sede Principal');
    await enviar();

    const peticion = http.expectOne({ method: 'PATCH', url: URL });

    expect(peticion.request.body).toEqual({
      nombre: 'Sede Principal',
      idCiudad: ID_CIUDAD,
      calle: '100',
      carrera: '15',
      numero: '20-30',
    });
    peticion.flush(SEDE);
    await asentar(fixture);
    await atenderRefresco(fixture, http, URL, SEDE);
  });

  it('al guardar vuelve a la ficha de la sede', async () => {
    await abrir();
    escribir('nombre', 'Sede Principal');
    await enviar();
    http.expectOne({ method: 'PATCH', url: URL }).flush(SEDE);
    await asentar(fixture);
    await atenderRefresco(fixture, http, URL, SEDE);

    expect(TestBed.inject(Router).url).toBe(`/sedes/${ID}`);
  });

  it('un nombre vacio no llega al servidor', async () => {
    await abrir();
    escribir('nombre', '');
    await enviar();

    http.expectNone({ method: 'PATCH', url: URL });
  });

  it('un nombre de solo espacios tampoco, y lo dice (2026-12-18)', async () => {
    await abrir();
    escribir('nombre', '   ');
    await enviar();

    http.expectNone({ method: 'PATCH', url: URL });
    expect(raiz().querySelector('#nombre')!.getAttribute('aria-invalid')).toBe('true');
    expect(raiz().textContent).toContain('El nombre es obligatorio');
  });

  describe('En la ventana sobre la ficha de la sede (2026-12-18, cambio 11)', () => {
    beforeEach(() => fixture.componentRef.setInput('enVentana', true));

    it('no pone su título y trae los dos bloques de la maqueta', async () => {
      await abrir();

      expect(raiz().querySelector('h1')).toBeNull();
      expect([...raiz().querySelectorAll('h2')].map((h) => h.textContent?.trim())).toEqual([
        'Cómo se llama',
        'Dónde queda',
      ]);
    });

    it('el pie es de tinta: «Cancelar» claro y «Guardar cambios» en rojo con el disquete', async () => {
      await abrir();

      esperarPieDeTinta(raiz(), {
        principal: 'Guardar cambios',
        claros: ['Cancelar'],
        disquete: true,
        iconos: { Cancelar: 'x', 'Guardar cambios': 'disquete' },
      });
      esperarPieAlFondo(pieDeTinta(raiz(), 'Guardar cambios'), raiz());
      esperarCampoYLuegoElPie(raiz(), raiz().querySelector<HTMLElement>('#numero')!, [
        botonDe(raiz(), 'Cancelar'),
        botonDe(raiz(), 'Guardar cambios'),
      ]);
    });

    it('«Cancelar» avisa en vez de enlazar', async () => {
      let cancelado = 0;
      fixture.componentInstance.cancelado.subscribe(() => (cancelado += 1));
      await abrir();

      expect(raiz().querySelector('form a')).toBeNull();
      botonDe(raiz(), 'Cancelar').click();
      expect(cancelado).toBe(1);
    });

    it('al guardar avisa y no navega: la ficha queda debajo', async () => {
      let guardado = 0;
      fixture.componentInstance.guardado.subscribe(() => (guardado += 1));
      await abrir();
      escribir('nombre', 'Sede Principal');
      await enviar();
      http.expectOne({ method: 'PATCH', url: URL }).flush(SEDE);
      await asentar(fixture);
      await atenderRefresco(fixture, http, URL, SEDE);

      expect(guardado).toBe(1);
      expect(TestBed.inject(Router).url).toBe('/');
    });

    it('mientras guarda, el botón trabaja sin soltar el foco, no manda dos veces y «Cancelar» no la cierra', async () => {
      let cancelado = 0;
      fixture.componentInstance.cancelado.subscribe(() => (cancelado += 1));
      await abrir();
      await enviar();
      const guardar = botonDe(raiz(), 'Guardando…');

      expect(guardar.getAttribute('aria-disabled')).toBe('true');
      expect(guardar.hasAttribute('disabled')).toBe(false);
      await enviar();
      botonDe(raiz(), 'Cancelar').click();
      expect(cancelado).toBe(0);
      expect(botonDe(raiz(), 'Cancelar').getAttribute('aria-disabled')).toBe('true');

      http.expectOne({ method: 'PATCH', url: URL }).flush(SEDE);
      await asentar(fixture);
      await atenderRefresco(fixture, http, URL, SEDE);
    });

    it('lo que el servidor rechaza sale entre el formulario y el pie, fuera de lo que se desplaza', async () => {
      await abrir();
      await enviar();
      http
        .expectOne({ method: 'PATCH', url: URL })
        .flush({ code: 'ERR_CLIENT_006', details: [] }, { status: 404, statusText: 'Not Found' });
      await asentar(fixture);

      const aviso = raiz().querySelector<HTMLElement>('[role="alert"]')!;
      expect(aviso.textContent).toContain('Esa ciudad no existe.');
      expect(aviso.nextElementSibling).toBe(pieDeTinta(raiz(), 'Guardar cambios'));
      expect(aviso.className.split(' ')).toEqual(
        expect.arrayContaining(['max-h-[35dvh]', 'overflow-y-auto', 'shrink-0']),
      );
    });
  });

  it('en la página «Guardar cambios» lleva también el disquete (D17)', async () => {
    await abrir();

    expect(raiz().querySelector('.pie-de-ventana')).toBeNull();
    expect(botonDe(raiz(), 'Guardar cambios').classList).toContain('boton-primario');
    expect(
      botonDe(raiz(), 'Guardar cambios').querySelector('[data-icono="disquete"]'),
    ).not.toBeNull();
  });

  afterEach(() => http.verify());
});

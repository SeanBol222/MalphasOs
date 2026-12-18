import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import {
  asentar,
  elegirEnBuscador,
  escribirEnBuscador,
  responderA,
  sugerenciasDe,
} from '../../../../testing/pantalla';
import { instalarAlmacenamiento } from '../../../../testing/almacenamiento';
import {
  botonDe,
  esperarPieAlFondo,
  esperarPieDeTinta,
  pieDeTinta,
} from '../../../../testing/pie-de-ventana';
import { NuevaSede } from './nueva-sede';

const ID_CLIENTE = '11111111-1111-1111-1111-111111111111';
const COLOMBIA = '22222222-2222-2222-2222-222222222222';
const PERU = '33333333-3333-3333-3333-333333333333';

const URL_CLIENTE = `http://localhost:8081/v1/api/clients/${ID_CLIENTE}`;
const URL_SEDES = `${URL_CLIENTE}/headquarters`;
const URL_CIUDADES = 'http://localhost:8081/v1/api/cities';
const URL_PAISES = 'http://localhost:8081/v1/api/countries';

const CLIENTE = { id: ID_CLIENTE, razonSocial: 'Hospital Central', idPais: COLOMBIA };

const CIUDADES = [
  { id: 'c1', nombre: 'Bogotá', idPais: COLOMBIA, estadoActivo: true },
  { id: 'c2', nombre: 'Medellín', idPais: COLOMBIA, estadoActivo: true },
  { id: 'c3', nombre: 'Lima', idPais: PERU, estadoActivo: true },
];

const PAISES = [
  { id: COLOMBIA, nombre: 'Colombia', codigoIso: 'CO', estadoActivo: true },
  { id: PERU, nombre: 'Perú', codigoIso: 'PE', estadoActivo: true },
];

@Component({ selector: 'app-ficha-sede-falsa', template: '' })
class FichaSedeFalsa {}

describe('Alta de una sede', () => {
  let fixture: ComponentFixture<NuevaSede>;
  let http: HttpTestingController;

  let desinstalarAlmacenamiento: () => void;

  beforeEach(() => {
    desinstalarAlmacenamiento = instalarAlmacenamiento();
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        provideRouter([{ path: 'sedes/:id', component: FichaSedeFalsa }]),
      ],
    });
    fixture = TestBed.createComponent(NuevaSede);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('id', ID_CLIENTE);
  });

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';

  async function abrir(cliente: object = CLIENTE, ciudades: object = CIUDADES): Promise<void> {
    fixture.detectChanges();
    await responderA(fixture, http, URL_CLIENTE, cliente);
    await responderA(fixture, http, URL_CIUDADES, ciudades);
    await responderA(fixture, http, URL_PAISES, PAISES);
  }

  function escribir(id: string, valor: string): void {
    const campo = raiz().querySelector<HTMLInputElement | HTMLSelectElement>(`#${id}`)!;
    campo.value = valor;
    campo.dispatchEvent(new Event(campo instanceof HTMLSelectElement ? 'change' : 'input'));
    fixture.detectChanges();
  }

  async function rellenarValido(): Promise<void> {
    escribir('nombre', 'Sede Norte');
    await elegirEnBuscador(fixture, 'idCiudad', 'Bogotá');
    escribir('calle', '100');
    escribir('carrera', '15');
    escribir('numero', '20-30');
  }

  async function enviar(): Promise<void> {
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await asentar(fixture);
  }

  /**
   * Lo que el buscador ofrece al escribir algo.
   *
   * <p>Se escribe en vez de abrir el campo a secas: sin texto solo se ofrece el historial, que en una
   * prueba recien montada esta vacio a proposito.
   */
  async function ofrecidasAlEscribir(texto: string): Promise<string[]> {
    await escribirEnBuscador(fixture, 'idCiudad', texto);

    return sugerenciasDe(fixture, 'idCiudad');
  }

  it('dice de que cliente es la sede', async () => {
    await abrir();

    expect(texto()).toContain('Hospital Central');
  });

  it('busca solo entre las ciudades del pais del cliente', async () => {
    // Es lo que evita el error que nadie detecta hasta que un ingeniero viaja: abrir una sede de un
    // cliente colombiano en Lima porque las tres ciudades estaban en el mismo catalogo.
    await abrir();

    // 'lim' y no 'li': Medellín contiene «li», y buscar por trozos es justo lo que se quiere.
    expect(await ofrecidasAlEscribir('lim')).toEqual([]);
    expect(await ofrecidasAlEscribir('me')).toEqual(['Medellín']);
  });

  it('si el cliente no tiene pais, busca en todas: no hay con que recortar', async () => {
    await abrir({ ...CLIENTE, idPais: undefined });

    expect(await ofrecidasAlEscribir('lim')).toEqual(['Lima']);
  });

  it('si el pais del cliente no tiene ciudades registradas, lo dice', async () => {
    // Un desplegable con una sola opcion vacia no explica nada, y el usuario no puede adivinar que
    // lo que falta esta en otro sitio.
    await abrir({ ...CLIENTE, idPais: PERU }, [CIUDADES[0], CIUDADES[1]]);

    expect(texto()).toContain('No hay ciudades registradas');
  });

  it('manda exactamente lo que el contrato declara', async () => {
    await abrir();
    await rellenarValido();
    await enviar();

    const peticion = http.expectOne({ method: 'POST', url: URL_SEDES });

    expect(peticion.request.body).toEqual({
      nombre: 'Sede Norte',
      idCiudad: 'c1',
      calle: '100',
      carrera: '15',
      numero: '20-30',
    });
    peticion.flush({ id: 's1' });
    await asentar(fixture);
    http.match(() => true).forEach((p) => p.flush([]));
    await asentar(fixture);
  });

  it('sin ciudad elegida no llega al servidor, y lo dice', async () => {
    await abrir();
    escribir('nombre', 'Sede Norte');
    escribir('calle', '100');
    escribir('carrera', '15');
    escribir('numero', '20-30');
    await enviar();

    http.expectNone({ method: 'POST', url: URL_SEDES });
    expect(texto()).toContain('Elija la ciudad de la sede');
  });

  it('sin direccion completa tampoco, y se dice una vez y no tres', async () => {
    await abrir();
    escribir('nombre', 'Sede Norte');
    escribir('idCiudad', 'c1');
    await enviar();

    http.expectNone({ method: 'POST', url: URL_SEDES });
    expect(texto()).toContain('La dirección necesita calle, carrera y número');
  });

  it('al guardar, lleva a la ficha de la sede creada', async () => {
    await abrir();
    await rellenarValido();
    await enviar();
    http.expectOne({ method: 'POST', url: URL_SEDES }).flush({ id: 's1' });
    await asentar(fixture);
    http.match(() => true).forEach((p) => p.flush([]));
    await asentar(fixture);

    expect(TestBed.inject(Router).url).toBe('/sedes/s1');
  });

  describe('Como la ventana sobre la ficha del cliente (2026-12-09)', () => {
    it('dice a qué país se recortan las ciudades', async () => {
      await abrir();

      expect(raiz().querySelector('[data-recorte]')?.textContent).toContain(
        'Solo ciudades de Colombia, el país del cliente.',
      );
    });

    it('sin país del cliente no dice recorte, porque no lo hay', async () => {
      await abrir({ ...CLIENTE, idPais: undefined });

      expect(raiz().querySelector('[data-recorte]')).toBeNull();
    });

    it('enseña cómo queda la dirección cuando tiene las tres partes, y no antes', async () => {
      await abrir();
      const direccion = () => raiz().querySelector('[data-direccion]')?.textContent ?? '';

      escribir('calle', '77 C');
      escribir('carrera', '100 B');
      expect(direccion()).not.toContain('Quedará como');

      escribir('numero', ' 46 ');
      expect(direccion()).toContain('Quedará como Calle 77 C · Carrera 100 B · N.º 46.');
    });

    it('en la ventana no pone su título, y cancelar avisa en vez de navegar', async () => {
      fixture.componentRef.setInput('enVentana', true);
      let cancelado = false;
      fixture.componentInstance.cancelado.subscribe(() => (cancelado = true));
      await abrir();

      expect(raiz().querySelector('h1')).toBeNull();
      expect(raiz().querySelector('form a')).toBeNull();
      const cancelar = [...raiz().querySelectorAll('button')].find(
        (b) => b.textContent?.trim() === 'Cancelar',
      )!;
      cancelar.click();

      expect(cancelado).toBe(true);
    });

    it('en la ventana el pie es de tinta: «Cancelar» claro y «Guardar sede» en rojo con el disquete', async () => {
      fixture.componentRef.setInput('enVentana', true);
      await abrir();

      esperarPieDeTinta(raiz(), {
        principal: 'Guardar sede',
        claros: ['Cancelar'],
        disquete: true,
        iconos: {
          Cancelar: 'x',
          'Guardar sede': 'disquete',
        },
      });
      esperarPieAlFondo(pieDeTinta(raiz(), 'Guardar sede'), raiz());
    });

    it('en la página el pie es el de siempre, y «Guardar» lleva también el disquete (D17)', async () => {
      await abrir();

      expect(raiz().querySelector('.pie-de-ventana')).toBeNull();
      expect(botonDe(raiz(), 'Guardar sede').classList).toContain('boton-primario');
      // Con el disquete delante: un botón con icono en la página es flex, o el SVG, que el preflight
      // pone en bloque, sale en su propia línea encima del texto (revisión, 2026-12-18).
      expect(botonDe(raiz(), 'Guardar sede').className.split(' ')).toEqual(
        expect.arrayContaining(['flex', 'items-center', 'gap-1']),
      );
      expect(
        botonDe(raiz(), 'Guardar sede').querySelector('[data-icono="disquete"]'),
      ).not.toBeNull();
    });

    it('en la ventana, guardar también lleva a la ficha de la sede', async () => {
      fixture.componentRef.setInput('enVentana', true);
      await abrir();
      await rellenarValido();
      await enviar();
      http.expectOne({ method: 'POST', url: URL_SEDES }).flush({ id: 's1' });
      await asentar(fixture);
      http.match(() => true).forEach((p) => p.flush([]));
      await asentar(fixture);

      expect(TestBed.inject(Router).url).toBe('/sedes/s1');
    });
  });

  describe('Lo que WCAG exige y no se ve', () => {
    it('cada campo tiene su etiqueta asociada', async () => {
      await abrir();

      for (const id of ['nombre', 'idCiudad', 'calle', 'carrera', 'numero']) {
        expect(raiz().querySelector(`label[for="${id}"]`)).toBeTruthy();
      }
    });

    it('los controles respetan el area tactil minima', async () => {
      await abrir();

      for (const control of raiz().querySelectorAll('input, select, button, form a')) {
        expect(control.className).toContain('min-h-tactil');
      }
    });
  });

  afterEach(() => {
    // En finally a proposito: si verify() lanza por una peticion abierta, sin esto el doble de
    // localStorage se queda instalado y el fichero SIGUIENTE hereda lo que este guardo. Es la variante
    // con contaminacion del fallo que este proyecto ya pago -- un fallo en afterEach se lee como
    // ochenta y seis -- y asi el rojo se queda donde ocurrio.
    try {
      http.verify();
    } finally {
      desinstalarAlmacenamiento();
    }
  });
});

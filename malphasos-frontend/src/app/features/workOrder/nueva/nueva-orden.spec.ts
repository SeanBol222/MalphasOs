import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { instalarAlmacenamiento } from '../../../../testing/almacenamiento';
import { asentar, elegirEnBuscador, responderA } from '../../../../testing/pantalla';
import {
  botonDe,
  esperarPieAlFondo,
  esperarPieDeTinta,
  pieDeTinta,
} from '../../../../testing/pie-de-ventana';
import {
  CLIENTES,
  ID_CLIENTE,
  ID_ORDEN,
  ID_SEDE,
  SEDE,
  URL_CLIENTES,
  URL_ORDENES,
  urlAreasDeSede,
} from '../../../../testing/ordenes';
import { NuevaOrden } from './nueva-orden';

const URL_SEDES_DEL_CLIENTE = `http://localhost:8081/v1/api/clients/${ID_CLIENTE}/headquarters`;

@Component({ selector: 'app-ficha-falsa', template: '' })
class FichaFalsa {}

describe('Programar una orden de trabajo', () => {
  let fixture: ComponentFixture<NuevaOrden>;
  let http: HttpTestingController;
  let desinstalarAlmacenamiento: () => void;

  beforeEach(() => {
    desinstalarAlmacenamiento = instalarAlmacenamiento();
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        provideRouter([{ path: 'ordenes/:id', component: FichaFalsa }]),
      ],
    });
    fixture = TestBed.createComponent(NuevaOrden);
    http = TestBed.inject(HttpTestingController);
  });

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';

  async function abrir(): Promise<void> {
    fixture.detectChanges();
    await responderA(fixture, http, URL_CLIENTES, CLIENTES);
  }

  function escribir(id: string, valor: string): void {
    const campo = raiz().querySelector<HTMLInputElement | HTMLSelectElement>(`#${id}`)!;
    campo.value = valor;
    campo.dispatchEvent(new Event(campo instanceof HTMLSelectElement ? 'change' : 'input'));
    fixture.detectChanges();
  }

  async function elegirClienteYSede(): Promise<void> {
    await elegirEnBuscador(fixture, 'idCliente', 'Hospital Central');
    await asentar(fixture);
    await responderA(fixture, http, URL_SEDES_DEL_CLIENTE, [
      SEDE,
      { id: 's9', nombre: 'Sede cerrada', idCliente: ID_CLIENTE, estadoActivo: false },
    ]);
    escribir('idSede', ID_SEDE);
  }

  async function enviar(): Promise<void> {
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await asentar(fixture);
  }

  it('llega con el cliente y la sede de la ruta ya puestos, y la sede no se borra', async () => {
    // «Nueva orden aquí», desde la ficha de una sede (2026-10-11). El efecto que limpia la sede al
    // cambiar de cliente la borraba en la primera versión: veía el cliente puesto como un cambio.
    fixture.componentRef.setInput('cliente', ID_CLIENTE);
    fixture.componentRef.setInput('sede', ID_SEDE);
    await abrir();
    await responderA(fixture, http, URL_SEDES_DEL_CLIENTE, [SEDE]);
    await asentar(fixture);

    expect(raiz().querySelector<HTMLSelectElement>('#idSede')?.value).toBe(ID_SEDE);
    expect(raiz().querySelector<HTMLInputElement>('#idCliente')?.value).toBe('Hospital Central');
  });

  it('anuncia el próximo mantenimiento, y un 31 cae en el último día del mes (2026-12-06)', async () => {
    await abrir();

    escribir('fechaMantenimiento', '2026-08-31');
    escribir('periodicidad', 'TRIMESTRAL');
    expect(raiz().querySelector('[data-proximo]')?.textContent).toContain('30 nov 2026');

    escribir('periodicidad', 'ANUAL');
    expect(raiz().querySelector('[data-proximo]')?.textContent).toContain('31 ago 2027');
  });

  it('dice que los equipos se añaden después, en la ficha', async () => {
    // Es lo que el API ofrece y lo que ocurre de verdad: se acuerda la visita y luego se decide sobre
    // qué se trabaja. Sin decirlo, alguien los busca en este formulario.
    await abrir();

    expect(texto()).toContain('se le añaden los equipos sobre los que se trabaja');
  });

  it('la sede no se consulta hasta elegir cliente, y solo ofrece las abiertas', async () => {
    await abrir();

    http.expectNone(URL_SEDES_DEL_CLIENTE);

    await elegirClienteYSede();

    const opciones = [...raiz().querySelectorAll<HTMLOptionElement>('#idSede option')];

    expect(opciones.map((o) => o.textContent?.trim())).toEqual(['Elija una sede', 'Sede Norte']);
  });

  it('manda lo que el contrato declara, y nada más', async () => {
    await abrir();
    await elegirClienteYSede();
    escribir('fechaMantenimiento', '2026-11-20');
    escribir('tipoServicio', 'CALIBRACION');
    escribir('periodicidad', 'ANUAL');
    await enviar();

    const alta = http.expectOne({ method: 'POST', url: URL_ORDENES });

    expect(alta.request.body).toEqual({
      idCliente: ID_CLIENTE,
      idSede: ID_SEDE,
      fechaMantenimiento: '2026-11-20',
      tipoServicio: 'CALIBRACION',
      periodicidad: 'ANUAL',
      garantia: false,
    });
    alta.flush({ id: ID_ORDEN });
    await asentar(fixture);
    http.match(() => true).forEach((p) => p.flush([]));
    await asentar(fixture);
  });

  describe('El supervisor del cliente (V63, 2026-12-03)', () => {
    const CON_DOS = [
      {
        ...CLIENTES[0],
        supervisores: [
          ...CLIENTES[0].supervisores,
          { idPersona: 'p9', nombre: 'Marta Gil', cargo: 'Jefa de enfermería' },
        ],
      },
    ];

    async function llenarConDos(): Promise<void> {
      fixture.detectChanges();
      await responderA(fixture, http, URL_CLIENTES, CON_DOS);
      await elegirClienteYSede();
      escribir('fechaMantenimiento', '2026-11-20');
    }

    it('con uno, lo dice y no pregunta: el servidor lo pone', async () => {
      await abrir();
      await elegirClienteYSede();

      expect(raiz().querySelector('[data-supervisor-unico]')?.textContent).toContain('Luis Peña');
      expect(raiz().querySelector('#idSupervisor')).toBeNull();
    });

    it('con varios, sin escoger no llega al servidor y dice qué falta', async () => {
      await llenarConDos();
      await enviar();

      http.expectNone({ method: 'POST', url: URL_ORDENES });
      expect(texto()).toContain('elija el de esta orden');
    });

    it('con varios, el escogido viaja con la orden', async () => {
      await llenarConDos();
      escribir('idSupervisor', 'p9');
      await enviar();

      const alta = http.expectOne({ method: 'POST', url: URL_ORDENES });
      expect(alta.request.body.idSupervisor).toBe('p9');
      alta.flush({ id: ID_ORDEN });
      await asentar(fixture);
      http.match(() => true).forEach((p) => p.flush([]));
      await asentar(fixture);
    });
  });

  it('la garantía solo se ofrece para un correctivo, y viaja marcada', async () => {
    // Decidido el 2026-10-16: es una marca del correctivo, no un tipo de servicio.
    await abrir();
    expect(raiz().querySelector('#garantia')).toBeNull();

    await elegirClienteYSede();
    escribir('fechaMantenimiento', '2026-11-20');
    escribir('tipoServicio', 'CORRECTIVO');
    raiz().querySelector<HTMLInputElement>('#garantia')!.click();
    fixture.detectChanges();
    await enviar();

    const alta = http.expectOne({ method: 'POST', url: URL_ORDENES });
    expect(alta.request.body.garantia).toBe(true);
    alta.flush({ id: ID_ORDEN });
    await asentar(fixture);
    http.match(() => true).forEach((p) => p.flush([]));
    await asentar(fixture);
  });

  it('la garantía explica qué significa, y la casilla la anuncia', async () => {
    // Pedido el 2026-12-09: la casilla sola no decía qué es estar en garantía.
    await abrir();
    expect(raiz().querySelector('[data-garantia-ayuda]')).toBeNull();
    await elegirClienteYSede();
    escribir('tipoServicio', 'CORRECTIVO');

    const ayuda = raiz().querySelector('[data-garantia-ayuda]')!;
    expect(ayuda.textContent).toContain('cubre la garantía de un servicio anterior');
    expect(ayuda.textContent).toContain('no se edita después');
    expect(raiz().querySelector('#garantia')!.getAttribute('aria-describedby')).toBe(ayuda.id);
  });

  it('marcada y cambiado el tipo, la garantía no viaja: un preventivo no la admite', async () => {
    await abrir();
    await elegirClienteYSede();
    escribir('fechaMantenimiento', '2026-11-20');
    escribir('tipoServicio', 'CORRECTIVO');
    raiz().querySelector<HTMLInputElement>('#garantia')!.click();
    escribir('tipoServicio', 'PREVENTIVO');
    expect(raiz().querySelector('#garantia')).toBeNull();
    await enviar();

    const alta = http.expectOne({ method: 'POST', url: URL_ORDENES });
    expect(alta.request.body.garantia).toBe(false);
    alta.flush({ id: ID_ORDEN });
    await asentar(fixture);
    http.match(() => true).forEach((p) => p.flush([]));
    await asentar(fixture);
  });

  describe('El pie (2026-12-17, cambio 5)', () => {
    it('en la ventana es de tinta: «Cancelar» claro y «Programar» en rojo, sin disquete', async () => {
      fixture.componentRef.setInput('enVentana', true);
      await abrir();

      esperarPieDeTinta(raiz(), {
        principal: 'Programar',
        claros: ['Cancelar'],
        iconos: {
          Cancelar: 'x',
          Programar: 'mas',
        },
      });
      esperarPieAlFondo(pieDeTinta(raiz(), 'Programar'), raiz());
    });

    it('en la página es el de siempre', async () => {
      await abrir();

      expect(raiz().querySelector('.pie-de-ventana')).toBeNull();
      expect(botonDe(raiz(), 'Programar').classList).toContain('boton-primario');
      expect(botonDe(raiz(), 'Programar').querySelector('svg')).toBeNull();
    });
  });

  describe('Un correctivo no lleva periodicidad (V69, 2026-12-09)', () => {
    it('al elegir correctivo, la periodicidad y el próximo desaparecen, y se dice por qué', async () => {
      await abrir();
      await elegirClienteYSede();
      escribir('fechaMantenimiento', '2026-11-20');
      expect(raiz().querySelector('#periodicidad')).not.toBeNull();
      expect(raiz().querySelector('[data-proximo]')).not.toBeNull();

      escribir('tipoServicio', 'CORRECTIVO');

      expect(raiz().querySelector('#periodicidad')).toBeNull();
      expect(raiz().querySelector('[data-proximo]')).toBeNull();
      expect(raiz().querySelector('[data-sin-periodicidad]')?.textContent).toContain(
        'Un correctivo no se repite',
      );
    });

    it('un correctivo viaja sin periodicidad', async () => {
      await abrir();
      await elegirClienteYSede();
      escribir('fechaMantenimiento', '2026-11-20');
      escribir('tipoServicio', 'CORRECTIVO');
      await enviar();

      const alta = http.expectOne({ method: 'POST', url: URL_ORDENES });
      expect(alta.request.body).not.toHaveProperty('periodicidad');
      expect(alta.request.body.tipoServicio).toBe('CORRECTIVO');
      alta.flush({ id: ID_ORDEN });
      await asentar(fixture);
      http.match(() => true).forEach((p) => p.flush([]));
      await asentar(fixture);
    });

    it('cambiado a otro tipo, la periodicidad reaparece y viaja', async () => {
      await abrir();
      await elegirClienteYSede();
      escribir('fechaMantenimiento', '2026-11-20');
      escribir('tipoServicio', 'CORRECTIVO');
      escribir('tipoServicio', 'CALIBRACION');
      escribir('periodicidad', 'ANUAL');
      await enviar();

      const alta = http.expectOne({ method: 'POST', url: URL_ORDENES });
      expect(alta.request.body.periodicidad).toBe('ANUAL');
      alta.flush({ id: ID_ORDEN });
      await asentar(fixture);
      http.match(() => true).forEach((p) => p.flush([]));
      await asentar(fixture);
    });
  });

  it('cambiar de cliente borra la sede: sería la sede de otro', async () => {
    // Se intentó primero con (change) en el campo del cliente, que es un buscador y no lo emite: el
    // manejador no se llamaba nunca y quedaba puesta la sede del cliente anterior.
    await abrir();
    await elegirClienteYSede();

    expect(raiz().querySelector<HTMLSelectElement>('#idSede')!.value).toBe(ID_SEDE);

    const cliente = raiz().querySelector<HTMLInputElement>('#idCliente')!;
    cliente.value = '';
    cliente.dispatchEvent(new Event('input'));
    await asentar(fixture);

    expect(raiz().querySelector<HTMLSelectElement>('#idSede')!.value).toBe('');
  });

  it('sin cliente, sede o fecha no llega al servidor', async () => {
    await abrir();
    await enviar();

    http.expectNone({ method: 'POST', url: URL_ORDENES });
    expect(texto()).toContain('Elija el cliente');
    expect(texto()).toContain('Elija la sede');
    expect(texto()).toContain('Indique la fecha');
  });

  it('al programar, lleva a la ficha de la orden', async () => {
    await abrir();
    await elegirClienteYSede();
    escribir('fechaMantenimiento', '2026-11-20');
    await enviar();
    http.expectOne({ method: 'POST', url: URL_ORDENES }).flush({ id: ID_ORDEN });
    await asentar(fixture);
    http.match(() => true).forEach((p) => p.flush([]));
    await asentar(fixture);

    expect(TestBed.inject(Router).url).toBe(`/ordenes/${ID_ORDEN}`);
  });

  it('un fallo del API se enseña traducido, con el código real del módulo', async () => {
    await abrir();
    await elegirClienteYSede();
    escribir('fechaMantenimiento', '2026-11-20');
    await enviar();
    http
      .expectOne({ method: 'POST', url: URL_ORDENES })
      .flush(
        { code: 'ERR_WORK_ORDER_005', message: 'Headquarter not found', details: [] },
        { status: 404, statusText: 'Not Found' },
      );
    await asentar(fixture);

    expect(raiz().querySelector('[role="alert"]')?.textContent).toContain('Esa sede no existe');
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

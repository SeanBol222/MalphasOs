import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { HttpTestingController } from '@angular/common/http/testing';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { provideRouter, Router } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { instalarAlmacenamiento } from '../../../../testing/almacenamiento';
import { asentar, elegirEnBuscador, responderA } from '../../../../testing/pantalla';
import { esperarPieAlFondo } from '../../../../testing/pie-de-ventana';
import {
  CLIENTES,
  ID_AREA,
  ID_EQUIPO,
  ID_INGENIERO,
  ID_ORDEN,
  ID_SEDE,
  orden,
  PERSONAS,
  SEDE,
  URL_CLIENTES,
  URL_ORDENES,
  URL_PERSONAS,
  urlSede,
} from '../../../../testing/ordenes';
import { ID_REPORTE, reporte, urlReporte, urlReportesDeOrden } from '../../../../testing/reportes';
import {
  ID_PATRON,
  ID_TIPO,
  PATRONES,
  TIPOS,
  URL_PATRONES,
  URL_TIPOS,
} from '../../../../testing/catalogo';
import { LienzoDeFirma } from '../../../shared/lienzo-de-firma/lienzo-de-firma';
import { ReporteApi } from '../../report/reporte-api';
import { DetalleOrden } from './detalle-orden';
import { VentanaPatronesDeLaOrden } from '../patrones/ventana-patrones-de-la-orden';

const URL = `${URL_ORDENES}/${ID_ORDEN}`;
const API = 'http://localhost:8081/v1/api';
const URL_RESUMEN = `${API}/client-equipments/overview`;

/**
 * Lo que el listado de equipos sabe de los equipos de prueba, pedidos por identificador. El tercero, en la
 * misma área que el primero, solo lo usan las órdenes que lo llevan: la ficha cruza por identificador.
 */
const RESUMEN = {
  total: 3,
  pagina: 0,
  tamano: 100,
  filas: [
    {
      id: ID_EQUIPO,
      numeroHojaVida: 'HV-HCE-0001',
      serie: 'SN-0001',
      tipoEquipo: 'Monitor',
      marca: 'Mindray',
      modelo: 'iMEC 10',
      estadoActivo: true,
      idAreaServicio: ID_AREA,
      areaServicio: 'Urgencias',
    },
    {
      id: 'ec2',
      numeroHojaVida: 'HV-HCE-0002',
      serie: 'SN-0002',
      tipoEquipo: 'Balanza',
      marca: 'Kern',
      modelo: 'PCB',
      estadoActivo: false,
      idAreaServicio: 'a3',
      areaServicio: 'Laboratorio',
    },
    {
      id: 'ec3',
      numeroHojaVida: 'HV-HCE-0003',
      serie: 'SN-0003',
      tipoEquipo: 'Desfibrilador',
      marca: 'Zoll',
      modelo: 'AED Plus',
      estadoActivo: true,
      idAreaServicio: ID_AREA,
      areaServicio: 'Urgencias',
    },
  ],
};

/** Todas las autoridades que esta pantalla mira: un administrador. */
const TODAS = [
  'work-order.read',
  'work-order.write',
  'work-order.assign',
  'person.read',
  // Los reportes cuelgan de la orden y se abren desde aquí: report.write es del módulo de reportes,
  // no de este, y el realm se la da a ingenieros y administradores.
  'report.read',
  'report.write',
];

@Component({ selector: 'app-listado-falso', template: '' })
class ListadoFalso {}

describe('Ficha de una orden de trabajo', () => {
  let fixture: ComponentFixture<DetalleOrden>;
  let http: HttpTestingController;
  let desinstalarAlmacenamiento: () => void;

  /** La lista de personas solo se pide con person.read: el supervisor del cliente no lo tiene. */
  let leePersonas = true;

  function montar(autoridades: readonly string[] = TODAS, identificador?: string): void {
    leePersonas = autoridades.includes('person.read');
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades, identificador }),
        provideRouter([{ path: 'ordenes', component: ListadoFalso }]),
      ],
    });
    fixture = TestBed.createComponent(DetalleOrden);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('id', ID_ORDEN);
  }

  beforeEach(() => {
    desinstalarAlmacenamiento = instalarAlmacenamiento();
    montar();
  });

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';

  /**
   * Abre la ficha y responde a las consultas que necesita para poner nombres.
   *
   * <p>Desde el 2026-10-11 los equipos del alcance salen del listado de equipos pedido por sus
   * identificadores —una petición, con tipo, modelo, hoja de vida y área—, en lugar de la lista entera
   * más una petición por área.
   */
  async function abrir(datos: object = orden(), reportes: readonly object[] = []): Promise<void> {
    fixture.detectChanges();
    await responderA(fixture, http, URL, datos);
    await responderA(fixture, http, URL_CLIENTES, CLIENTES);
    if (leePersonas) {
      await responderA(fixture, http, URL_PERSONAS, PERSONAS);
    }
    http.match(urlReportesDeOrden(ID_ORDEN)).forEach((peticion) => peticion.flush(reportes));
    http.match(urlSede(ID_SEDE)).forEach((peticion) => peticion.flush(SEDE));
    await asentar(fixture);
    http.match((peticion) => peticion.url === URL_RESUMEN).forEach((p) => p.flush(RESUMEN));
    await asentar(fixture);
    // Una orden ejecutada pregunta por su aprobación (V54); sin aprobar, el servidor responde 204.
    http
      .match(`${URL}/approval`)
      .forEach((p) => p.flush(null, { status: 204, statusText: 'No Content' }));
    await asentar(fixture);
  }

  function pulsar(etiqueta: string): void {
    const boton = [...raiz().querySelectorAll('button')].find((b) =>
      (b.textContent ?? '').includes(etiqueta),
    );

    if (!boton) {
      throw new Error(`No hay ningun boton que diga "${etiqueta}"`);
    }

    boton.click();
    fixture.detectChanges();
  }

  it('enseña los datos con el cliente, la sede y el servicio en palabras', async () => {
    await abrir();

    expect(texto()).toContain('Hospital Central');
    expect(texto()).toContain('Sede Norte');
    expect(texto()).toContain('Preventivo · Trimestral');
    expect(texto()).toContain('Creada');
  });

  it('la cabecera dice el número de la orden, el que imprime el informe', async () => {
    await abrir();

    expect(raiz().querySelector('[data-numero-orden]')?.textContent?.trim()).toBe(
      'Orden N.º 4F2A9C',
    );
  });

  it('un correctivo en garantía lo dice junto al servicio', async () => {
    await abrir(orden({ tipoServicio: 'CORRECTIVO', garantia: true }));

    expect(texto()).toContain('Correctivo en garantía · Trimestral');
  });

  describe('«Añadir equipos» se abre en una ventana sobre la ficha (2026-12-09)', () => {
    const ventana = () => raiz().querySelector('[data-agregar-equipos]');

    /** Lo que pide lo de dentro de la ventana —la orden y las áreas de su sede—, respondido. */
    async function responderALaVentana(): Promise<void> {
      for (let vuelta = 0; vuelta < 3; vuelta++) {
        http.match(URL).forEach((p) => p.flush(orden()));
        http.match(() => true).forEach((p) => p.flush([]));
        await asentar(fixture);
      }
    }

    it('el botón abre la ventana, que dice de qué orden, cliente y sede son los equipos', async () => {
      await abrir();

      expect(ventana()).toBeNull();
      pulsar('Añadir equipos');
      await responderALaVentana();

      expect(ventana()).not.toBeNull();
      expect(ventana()!.getAttribute('role')).toBe('dialog');
      expect(ventana()!.querySelector('[data-de-la-orden]')?.textContent?.trim()).toMatch(
        /^Orden N\.º 4F2A9C · .+ · .+$/,
      );
      expect(TestBed.inject(Router).url).not.toContain('/equipos');
    });

    it('el foco no sale de la ventana con Tab (2026-12-14)', async () => {
      await abrir();
      pulsar('Añadir equipos');
      await responderALaVentana();

      // cdkTrapFocus rodea la ventana con sus dos anclas, que devuelven el foco dentro.
      expect(ventana()!.previousElementSibling?.classList).toContain('cdk-focus-trap-anchor');
      expect(ventana()!.nextElementSibling?.classList).toContain('cdk-focus-trap-anchor');
    });

    it('la equis la cierra y el foco vuelve al botón que la abrió', async () => {
      await abrir();
      const boton = raiz().querySelector<HTMLButtonElement>('[data-anadir-equipos]')!;
      boton.focus();
      boton.click();
      fixture.detectChanges();
      await responderALaVentana();

      ventana()!.querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
      fixture.detectChanges();

      expect(ventana()).toBeNull();
      expect(document.activeElement).toBe(boton);
    });

    it('Escape también la cierra', async () => {
      await abrir();
      pulsar('Añadir equipos');
      await responderALaVentana();

      ventana()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      fixture.detectChanges();

      expect(ventana()).toBeNull();
    });
  });

  describe('El estado se avanza, no se edita', () => {
    it('una orden creada solo ofrece iniciarla', async () => {
      // Un desplegable de estados invitaria a saltarse el orden, y el backend responderia «el estado
      // no lo permite» a algo que la pantalla habia ofrecido.
      await abrir(orden({ estadoEjecucion: 'CREADA' }));

      const botones = [...raiz().querySelectorAll('button')].map((b) => b.textContent?.trim());

      expect(botones).toContain('Iniciar trabajo');
      expect(botones).not.toContain('Marcar como ejecutada');
    });

    it('iniciar llama a su propia ruta', async () => {
      await abrir();
      pulsar('Iniciar trabajo');
      await asentar(fixture);

      http
        .expectOne({ method: 'PATCH', url: `${URL}/start` })
        .flush(orden({ estadoEjecucion: 'EN_EJECUCION' }));
      await asentar(fixture);
      http.match(() => true).forEach((p) => p.flush([]));
      await asentar(fixture);
    });

    it('una orden en ejecución solo ofrece cerrarla', async () => {
      await abrir(orden({ estadoEjecucion: 'EN_EJECUCION' }));

      const botones = [...raiz().querySelectorAll('button')].map((b) => b.textContent?.trim());

      expect(botones).toContain('Marcar como ejecutada');
      expect(botones).not.toContain('Iniciar trabajo');
    });

    it('una orden ejecutada no ofrece ninguna de las dos', async () => {
      await abrir(orden({ estadoEjecucion: 'EJECUTADA' }));

      const botones = [...raiz().querySelectorAll('button')].map((b) => b.textContent?.trim());

      expect(botones).not.toContain('Iniciar trabajo');
      expect(botones).not.toContain('Marcar como ejecutada');
    });

    it('los botones de la cabecera van con icono y sin borde; en rojo lo que avanza la orden (D4)', async () => {
      await abrir(orden({ estadoEjecucion: 'CREADA' }));

      const anadir = raiz().querySelector<HTMLButtonElement>('[data-anadir-equipos]')!;
      const iniciar = [...raiz().querySelectorAll('button')].find(
        (b) => b.textContent?.trim() === 'Iniciar trabajo',
      )!;
      expect(anadir.classList).toContain('boton-suave');
      expect(anadir.classList).not.toContain('boton-secundario');
      expect(iniciar.classList).toContain('boton-fuerte');
      for (const boton of [anadir, iniciar]) {
        expect(boton.querySelector('svg[aria-hidden="true"]')).not.toBeNull();
        expect(boton.classList).toContain('min-h-tactil');
      }
    });

    it('ejecutar llama a su propia ruta', async () => {
      await abrir(orden({ estadoEjecucion: 'EN_EJECUCION' }));
      pulsar('Marcar como ejecutada');
      await asentar(fixture);

      http
        .expectOne({ method: 'PATCH', url: `${URL}/execute` })
        .flush(orden({ estadoEjecucion: 'EJECUTADA' }));
      await asentar(fixture);
      http.match(() => true).forEach((p) => p.flush([]));
      await asentar(fixture);
    });

    describe('ejecutar exige todos los reportes cerrados (2026-10-14)', () => {
      const DOS = [
        { idEquipoCliente: ID_EQUIPO, idReporteServicio: ID_REPORTE },
        { idEquipoCliente: 'ec2', idReporteServicio: 'r2' },
      ];
      const boton = () =>
        [...raiz().querySelectorAll('button')].find(
          (b) => b.textContent?.trim() === 'Marcar como ejecutada',
        ) as HTMLButtonElement;

      it('con un reporte en borrador el botón se desactiva y dice cuántos faltan', async () => {
        await abrir(orden({ estadoEjecucion: 'EN_EJECUCION', equipos: DOS }), [
          reporte({ idEquipoCliente: ID_EQUIPO, estado: 'FINALIZADO', resultado: 'OPERATIVO' }),
          reporte({ id: 'r2', idEquipoCliente: 'ec2', estado: 'BORRADOR' }),
        ]);

        expect(boton().disabled).toBe(true);
        expect(boton().getAttribute('aria-describedby')).toBe('por-que-no-se-ejecuta');
        expect(raiz().querySelector('#por-que-no-se-ejecuta')?.textContent).toContain(
          'falta cerrar el reporte de 1 equipo',
        );
      });

      it('con todos cerrados se puede ejecutar y no hay aviso', async () => {
        await abrir(orden({ estadoEjecucion: 'EN_EJECUCION', equipos: DOS }), [
          reporte({ idEquipoCliente: ID_EQUIPO, estado: 'FINALIZADO', resultado: 'OPERATIVO' }),
          reporte({
            id: 'r2',
            idEquipoCliente: 'ec2',
            estado: 'FINALIZADO',
            resultado: 'OPERATIVO',
          }),
        ]);

        expect(boton().disabled).toBe(false);
        expect(raiz().querySelector('#por-que-no-se-ejecuta')).toBeNull();
      });

      it('si el servidor responde que faltan reportes, se lee traducido', async () => {
        await abrir(orden({ estadoEjecucion: 'EN_EJECUCION' }));
        pulsar('Marcar como ejecutada');
        await asentar(fixture);

        http
          .expectOne({ method: 'PATCH', url: `${URL}/execute` })
          .flush(
            { code: 'ERR_WORK_ORDER_009', message: 'x', details: [] },
            { status: 409, statusText: 'Conflict' },
          );
        await asentar(fixture);

        expect(raiz().querySelector('[role="alert"]')?.textContent).toContain(
          'Cierre el reporte de cada equipo',
        );
      });
    });

    it('si el backend dice que el estado no lo permite, se lee traducido', async () => {
      await abrir();
      pulsar('Iniciar trabajo');
      await asentar(fixture);
      http.expectOne({ method: 'PATCH', url: `${URL}/start` }).flush(
        {
          code: 'ERR_WORK_ORDER_003',
          message: 'Work order state does not allow it',
          details: [],
        },
        { status: 409, statusText: 'Conflict' },
      );
      await asentar(fixture);

      expect(raiz().querySelector('[role="alert"]')?.textContent).toContain(
        'El estado de la orden no permite',
      );
    });

    it('si falta el ingeniero, lo dice y dice qué hacer, no que el estado no lo permite', async () => {
      // 2026-10-26: el código de estado le decía a una orden creada que una orden se inicia creada.
      await abrir();
      pulsar('Iniciar trabajo');
      await asentar(fixture);
      http.expectOne({ method: 'PATCH', url: `${URL}/start` }).flush(
        {
          code: 'ERR_WORK_ORDER_010',
          message: 'Work order has no engineer assigned',
          details: [],
        },
        { status: 409, statusText: 'Conflict' },
      );
      await asentar(fixture);

      const alerta = raiz().querySelector('[role="alert"]')?.textContent ?? '';
      expect(alerta).toContain('no tiene un ingeniero asignado');
      expect(alerta).not.toContain('El estado de la orden');
    });

    it('si faltan equipos, lo dice', async () => {
      await abrir();
      pulsar('Iniciar trabajo');
      await asentar(fixture);
      http
        .expectOne({ method: 'PATCH', url: `${URL}/start` })
        .flush(
          { code: 'ERR_WORK_ORDER_011', message: 'Work order has no equipment', details: [] },
          { status: 409, statusText: 'Conflict' },
        );
      await asentar(fixture);

      expect(raiz().querySelector('[role="alert"]')?.textContent).toContain(
        'La orden no tiene equipos',
      );
    });
  });

  describe('Anular no es un clic', () => {
    it('el primer clic pide confirmación y dice que no se borra nada', async () => {
      await abrir();
      pulsar('Anular');

      http.expectNone({ method: 'DELETE', url: URL });
      expect(texto()).toContain('No se borra nada');
    });

    it('confirmar anula y vuelve al listado', async () => {
      await abrir();
      pulsar('Anular');
      pulsar('Confirmar anulación');
      await asentar(fixture);

      http.expectOne({ method: 'DELETE', url: URL }).flush(null);
      await asentar(fixture);
      http.match(() => true).forEach((p) => p.flush([]));
      await asentar(fixture);

      expect(TestBed.inject(Router).url).toBe('/ordenes');
    });
  });

  describe('El ingeniero', () => {
    it('sin asignar lo dice, porque la orden está programada y nadie la ejecuta', async () => {
      await abrir();

      expect(texto()).toContain('Sin asignar');
    });

    it('asignado se enseña por su nombre, no por su identificador', async () => {
      await abrir(orden({ idIngeniero: ID_INGENIERO }));

      expect(texto()).toContain('Ana Ruiz');
      expect(texto()).not.toContain(ID_INGENIERO);
    });

    it('solo ofrece ingenieros: un supervisor del cliente no ejecuta mantenimientos', async () => {
      await abrir();
      pulsar('Asignar un ingeniero');
      await asentar(fixture);

      const campo = raiz().querySelector<HTMLInputElement>('#idIngeniero')!;
      campo.dispatchEvent(new Event('focus'));
      campo.value = 'a';
      campo.dispatchEvent(new Event('input'));
      fixture.detectChanges();
      await asentar(fixture);

      const opciones = [...raiz().querySelectorAll('#idIngeniero-lista [role="option"]')].map((o) =>
        o.textContent?.trim(),
      );

      expect(opciones).toContain('Ana Ruiz');
      expect(opciones).not.toContain('Luis Peña');
    });

    it('asignar usa la ruta del ingeniero, con su identificador en el camino', async () => {
      await abrir();
      pulsar('Asignar un ingeniero');
      await asentar(fixture);
      await elegirEnBuscador(fixture, 'idIngeniero', 'Ana Ruiz');
      pulsar('Asignar');
      await asentar(fixture);

      http
        .expectOne({ method: 'PATCH', url: `${URL}/engineer/${ID_INGENIERO}` })
        .flush(orden({ idIngeniero: ID_INGENIERO }));
      await asentar(fixture);
      http.match(() => true).forEach((p) => p.flush([]));
      await asentar(fixture);
    });

    it('sin work-order.assign no se ofrece asignar, aunque se pueda editar el resto', async () => {
      // La separacion es del backend: repartir trabajo no es lo mismo que alterarlo.
      TestBed.resetTestingModule();
      montar(['work-order.read', 'work-order.write', 'person.read']);
      await abrir();

      expect(
        [...raiz().querySelectorAll('button')].map((b) => b.textContent?.trim()),
      ).not.toContain('Asignar un ingeniero');
      // Y lo demas sigue disponible.
      expect([...raiz().querySelectorAll('button')].map((b) => b.textContent?.trim())).toContain(
        'Iniciar trabajo',
      );
    });
  });

  describe('La cabecera', () => {
    it('dice cliente y sede en el título, y la fecha programada en palabras', async () => {
      await abrir();

      expect(raiz().querySelector('h1')?.textContent?.trim()).toBe('Hospital Central — Sede Norte');
      expect(texto()).toContain('Programada para el 15 oct 2026');
    });

    it('la línea de estado marca el paso actual', async () => {
      await abrir(orden({ estadoEjecucion: 'EN_EJECUCION' }));

      const actual = raiz().querySelector('[aria-current="step"]');
      expect(actual?.textContent?.trim()).toBe('2 · En ejecución');
      expect(raiz().querySelectorAll('ol[aria-label="Estado de la orden"] li').length).toBe(3);
    });

    it('una orden anulada lo dice en lugar de la línea de estado', async () => {
      await abrir(orden({ estadoActivo: false }));

      expect(raiz().querySelector('[aria-current="step"]')).toBeNull();
      expect(texto()).toContain('Anulada. Su historia queda intacta');
    });
  });

  describe('El supervisor de la orden (V63, 2026-12-03)', () => {
    const seccion = () => raiz().querySelector('section[aria-labelledby="supervisor"]');
    /** El cliente de las pruebas con una segunda supervisora. */
    const conDos = [
      {
        ...CLIENTES[0],
        supervisores: [
          ...CLIENTES[0].supervisores,
          { idPersona: 'p9', nombre: 'Marta Gil', cargo: 'Jefa de enfermería' },
        ],
      },
    ];

    async function abrirConDos(laOrden: object): Promise<void> {
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read']);
      fixture.detectChanges();
      await responderA(fixture, http, URL, laOrden);
      http.match(URL_CLIENTES).forEach((p) => p.flush(conDos));
      await asentar(fixture);
      http.match(() => true).forEach((p) => p.flush([]));
      await asentar(fixture);
    }

    it('enseña solo el de la orden, con su cargo, y no a los demás del cliente', async () => {
      await abrirConDos(orden({ idSupervisor: 'p2' }));

      expect(seccion()?.textContent).toContain('Supervisor del cliente');
      expect(seccion()?.querySelectorAll('[data-supervisor]')).toHaveLength(1);
      expect(seccion()?.textContent).toContain('Luis Peña');
      expect(seccion()?.textContent).toContain('Ingeniero biomédico');
      expect(seccion()?.textContent).not.toContain('Marta Gil');
    });

    it('sin escoger entre varios, lo dice; y escogerlo manda quién a la orden', async () => {
      await abrirConDos(orden());

      expect(seccion()?.querySelector('[data-sin-supervisor]')?.textContent).toContain(
        'tiene 2 supervisores',
      );
      seccion()!.querySelector<HTMLButtonElement>('[data-cambiar-supervisor]')!.click();
      fixture.detectChanges();
      const select = raiz().querySelector<HTMLSelectElement>('#supervisorDeLaOrden')!;
      select.value = 'p9';
      select.dispatchEvent(new Event('change'));
      fixture.detectChanges();
      raiz().querySelector<HTMLButtonElement>('[data-guardar-supervisor]')!.click();
      await asentar(fixture);

      const peticion = http.expectOne({ method: 'PATCH', url: `${URL}/supervisor/p9` });
      peticion.flush(orden({ idSupervisor: 'p9' }));
      await asentar(fixture);
      http.match(() => true).forEach((p) => p.flush([]));
      await asentar(fixture);
    });

    it('una ejecutada que ya lo tiene no ofrece cambiarlo: sus informes ya lo imprimieron', async () => {
      await abrirConDos(orden({ idSupervisor: 'p2', estadoEjecucion: 'EJECUTADA' }));

      expect(seccion()?.textContent).toContain('Luis Peña');
      expect(seccion()?.querySelector('[data-cambiar-supervisor]')).toBeNull();
    });

    it('con un solo supervisor que ya es el suyo, no hay a quién cambiarlo', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read']);
      await abrir(orden({ idSupervisor: 'p2' }));

      expect(seccion()?.querySelector('[data-cambiar-supervisor]')).toBeNull();
    });

    it('sin supervisores lo dice: nadie podría aprobar la orden', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read']);
      fixture.detectChanges();
      await responderA(fixture, http, URL, orden());
      http.match(URL_CLIENTES).forEach((p) => p.flush([{ ...CLIENTES[0], supervisores: [] }]));
      await asentar(fixture);
      http.match(() => true).forEach((p) => p.flush([]));
      await asentar(fixture);

      expect(seccion()?.textContent).toContain('nadie puede aprobar esta orden');
    });

    it('sin client.read y sin supervisor en la orden no se ve la sección', async () => {
      await abrir();

      expect(seccion()).toBeNull();
    });
  });

  describe('La aprobación del supervisor (V54)', () => {
    const SUPERVISOR = 'p2';
    const PNG = 'data:image/png;base64,iVBORw0KGgo=';
    const ejecutada = () =>
      orden({
        estadoEjecucion: 'EJECUTADA',
        idSupervisor: SUPERVISOR,
        equipos: [{ idEquipoCliente: ID_EQUIPO, idReporteServicio: ID_REPORTE }],
      });
    const bloque = () => raiz().querySelector('[data-aprobacion]');

    function dibujar(): void {
      fixture.debugElement.query(By.directive(LienzoDeFirma)).componentInstance.cambio.emit(PNG);
      fixture.detectChanges();
    }

    it('sin ejecutar no hay bloque ni se pregunta por la aprobación', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read', 'work-order.approve']);
      await abrir();

      expect(bloque()).toBeNull();
      expect(http.match(`${URL}/approval`)).toHaveLength(0);
    });

    it('ejecutada y sin aprobar: por aprobar, con «Firmar aquí» para el supervisor de la orden, sin elegir quién', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read', 'work-order.approve']);
      await abrir(ejecutada());

      expect(bloque()?.textContent?.replace(/\s+/g, ' ')).toContain(
        'la revisa y la aprueba Luis Peña',
      );
      expect(raiz().querySelector('[data-aprobar-en-sitio]')).not.toBeNull();
      expect(raiz().querySelector('[data-quien-aprueba]')?.textContent).toContain('Luis Peña');
      expect(raiz().querySelector('#supervisorQueAprueba')).toBeNull();
      expect(raiz().querySelector('[data-aprobar-con-mi-firma]')).toBeNull();
    });

    it('una ejecutada sin supervisor no ofrece firmar: hay que escogerlo antes (V63)', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read', 'work-order.approve']);
      await abrir(orden({ estadoEjecucion: 'EJECUTADA' }));

      expect(raiz().querySelector('[data-aprobar-en-sitio]')).toBeNull();
      expect(bloque()?.querySelector('[data-aprobar-sin-supervisor]')?.textContent).toContain(
        'escójalo arriba',
      );
    });

    it('sin firma no se aprueba, y dice qué falta', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read', 'work-order.approve']);
      await abrir(ejecutada());

      raiz().querySelector<HTMLButtonElement>('[data-boton-aprobar]')!.click();
      await asentar(fixture);
      const aprobaciones = http.match((r) => r.method === 'POST' && r.url.endsWith('/approval'));
      http
        .match(() => true)
        .forEach((p) => p.flush(null, { status: 204, statusText: 'No Content' }));
      await asentar(fixture);
      expect(aprobaciones).toHaveLength(0);
      expect(bloque()?.textContent).toContain('tiene que dibujar su firma');
    });

    it('sin marcar «también recibe», aprobar no firma el recibido de ningún reporte', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read', 'work-order.approve']);
      await abrir(ejecutada(), [reporte({ estado: 'FINALIZADO' })]);
      dibujar();

      raiz().querySelector<HTMLButtonElement>('[data-boton-aprobar]')!.click();
      await asentar(fixture);
      http
        .expectOne({ method: 'POST', url: `${URL}/approval` })
        .flush({ idSupervisor: SUPERVISOR });
      await asentar(fixture);
      const recibido = http.match((r) => r.url.endsWith('/receipt-signature'));
      http
        .match(() => true)
        .forEach((p) => p.flush(null, { status: 204, statusText: 'No Content' }));
      await asentar(fixture);

      expect(recibido).toHaveLength(0);
    });

    it('aprobar en sitio manda el supervisor y su firma; con «también recibe», firma el recibido como él', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read', 'work-order.approve']);
      await abrir(ejecutada(), [reporte({ estado: 'FINALIZADO' })]);
      dibujar();
      raiz().querySelector<HTMLInputElement>('[data-tambien-recibe]')!.click();
      fixture.detectChanges();

      raiz().querySelector<HTMLButtonElement>('[data-boton-aprobar]')!.click();
      await asentar(fixture);

      // Se responde antes de comparar: una petición que queda abierta tumba en afterEach las pruebas siguientes.
      const aprobacion = http.expectOne({ method: 'POST', url: `${URL}/approval` });
      aprobacion.flush({
        idSupervisor: SUPERVISOR,
        desdeSuCuenta: false,
        aprobada: '2026-11-02T10:00:00',
      });
      await asentar(fixture);
      const recibido = http.match({
        method: 'PATCH',
        url: `${urlReporte(ID_REPORTE)}/receipt-signature`,
      });
      recibido.forEach((p) => p.flush([]));
      await asentar(fixture);
      http
        .match(() => true)
        .forEach((p) => p.flush(null, { status: 204, statusText: 'No Content' }));
      await asentar(fixture);

      expect(aprobacion.request.body).toEqual({ idSupervisor: SUPERVISOR, imagen: PNG });
      // Nombra los reportes cerrados que firma (R2 y R3, 2026-12-15).
      expect(recibido.map((p) => p.request.body)).toEqual([
        { idPersonaRecibe: SUPERVISOR, imagen: PNG, alcance: 'ORDEN', idsReportes: [ID_REPORTE] },
      ]);
      // El reporte de la ruta está en la lista, o el servidor responde 400.
      expect(recibido[0].request.url).toBe(`${urlReporte(ID_REPORTE)}/receipt-signature`);
    });

    it('con un reporte sustituido en borrador, no ofrece firmar el recibido y dice por qué (R3)', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read', 'work-order.approve']);
      await abrir(ejecutada(), [
        reporte({ estado: 'FINALIZADO' }),
        reporte({ id: 'r9', estado: 'BORRADOR' }),
      ]);

      expect(raiz().querySelector('[data-tambien-recibe]')).toBeNull();
      expect(raiz().querySelector('[data-sin-tambien-recibe]')?.textContent).toContain(
        'se sustituyó y está en borrador',
      );
    });

    it('si la firma del recibido falla tras aprobar, lo dice junto al botón (R3)', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read', 'work-order.approve']);
      await abrir(ejecutada(), [reporte({ estado: 'FINALIZADO' })]);
      dibujar();
      raiz().querySelector<HTMLInputElement>('[data-tambien-recibe]')!.click();
      fixture.detectChanges();
      raiz().querySelector<HTMLButtonElement>('[data-boton-aprobar]')!.click();
      await asentar(fixture);

      http.expectOne({ method: 'POST', url: `${URL}/approval` }).flush({
        idSupervisor: SUPERVISOR,
        desdeSuCuenta: false,
        aprobada: '2026-11-02T10:00:00',
      });
      await asentar(fixture);
      http
        .expectOne({ method: 'PATCH', url: `${urlReporte(ID_REPORTE)}/receipt-signature` })
        .flush(
          { code: 'ERR_SERVICE_REPORT_003', details: ['La lista de reportes cambió'] },
          { status: 409, statusText: 'Conflict' },
        );
      await asentar(fixture);

      const aviso = raiz().querySelector('[data-error-al-aprobar]');
      expect(aviso?.textContent).toContain('La orden quedó aprobada, pero no se firmó el recibido');
      expect(aviso?.textContent).toContain('La lista de reportes cambió');
      http
        .match(() => true)
        .forEach((p) => p.flush(null, { status: 204, statusText: 'No Content' }));
      await asentar(fixture);
    });

    it('un borrador retirado no impide firmar el recibido al aprobar', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read', 'work-order.approve']);
      await abrir(ejecutada(), [
        reporte({ estado: 'FINALIZADO' }),
        reporte({ id: 'r9', estado: 'BORRADOR', estadoActivo: false }),
      ]);

      expect(raiz().querySelector('[data-tambien-recibe]')).not.toBeNull();
      expect(raiz().querySelector('[data-sin-tambien-recibe]')).toBeNull();
    });

    it('con todo lo cerrado ya firmado, un borrador no se ofrece como recibido por firmar', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read', 'work-order.approve']);
      await abrir(ejecutada(), [
        reporte({ estado: 'FINALIZADO', firmadoRecibe: '2026-12-15T11:00:00Z' }),
        reporte({ id: 'r9', estado: 'BORRADOR' }),
      ]);

      expect(raiz().querySelector('[data-tambien-recibe]')).toBeNull();
      expect(raiz().querySelector('[data-sin-tambien-recibe]')).toBeNull();
    });

    it('«también recibe» nombra todos los cerrados que faltan por firmar, no solo el de la ruta (R2)', async () => {
      // Con ORDEN el servidor exige la lista entera de los que faltan: con uno solo responde 409, y la orden
      // quedaría aprobada sin el recibido.
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read', 'work-order.approve']);
      await abrir(ejecutada(), [
        reporte({ estado: 'FINALIZADO' }),
        reporte({ id: 'r2', idEquipoCliente: 'ec2', estado: 'FINALIZADO' }),
        reporte({
          id: 'r3',
          idEquipoCliente: 'ec3',
          estado: 'FINALIZADO',
          firmadoRecibe: '2026-12-15T11:00:00Z',
        }),
        reporte({ id: 'r4', idEquipoCliente: 'ec4', estado: 'FINALIZADO', estadoActivo: false }),
      ]);
      dibujar();
      raiz().querySelector<HTMLInputElement>('[data-tambien-recibe]')!.click();
      fixture.detectChanges();
      raiz().querySelector<HTMLButtonElement>('[data-boton-aprobar]')!.click();
      await asentar(fixture);

      http.expectOne({ method: 'POST', url: `${URL}/approval` }).flush({
        idSupervisor: SUPERVISOR,
        desdeSuCuenta: false,
        aprobada: '2026-11-02T10:00:00',
      });
      await asentar(fixture);
      const recibido = http.match((r) => r.url.endsWith('/receipt-signature'));
      recibido.forEach((p) => p.flush([]));
      await asentar(fixture);
      http
        .match(() => true)
        .forEach((p) => p.flush(null, { status: 204, statusText: 'No Content' }));
      await asentar(fixture);

      expect(recibido).toHaveLength(1);
      expect(recibido[0].request.url).toBe(`${urlReporte(ID_REPORTE)}/receipt-signature`);
      expect(recibido[0].request.body.idsReportes).toEqual([ID_REPORTE, 'r2']);
    });

    it('si un reporte se sustituye después de marcar «también recibe», aprobar no firma el recibido (R3)', async () => {
      // La casilla desaparece con la lista recargada, pero lo marcado sigue marcado: es aprobarEnSitio quien
      // no manda una firma de la orden que el servidor rechazaría por el borrador nuevo.
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read', 'work-order.approve']);
      await abrir(ejecutada(), [
        reporte({ estado: 'FINALIZADO' }),
        reporte({ id: 'r2', idEquipoCliente: 'ec2', estado: 'FINALIZADO' }),
      ]);
      dibujar();
      raiz().querySelector<HTMLInputElement>('[data-tambien-recibe]')!.click();
      fixture.detectChanges();

      // Queda uno cerrado sin firma: sin la guarda, se mandaría la firma de la orden con él solo.
      TestBed.inject(QueryClient).setQueryData(ReporteApi.claveDeOrden(ID_ORDEN), [
        reporte({ estado: 'FINALIZADO' }),
        reporte({ id: 'r2', idEquipoCliente: 'ec2', estado: 'FINALIZADO', estadoActivo: false }),
        reporte({ id: 'r9', idEquipoCliente: 'ec2', estado: 'BORRADOR' }),
      ]);
      await asentar(fixture);
      expect(raiz().querySelector('[data-tambien-recibe]')).toBeNull();

      raiz().querySelector<HTMLButtonElement>('[data-boton-aprobar]')!.click();
      await asentar(fixture);
      http.expectOne({ method: 'POST', url: `${URL}/approval` }).flush({
        idSupervisor: SUPERVISOR,
        desdeSuCuenta: false,
        aprobada: '2026-11-02T10:00:00',
      });
      await asentar(fixture);
      const recibido = http.match((r) => r.url.endsWith('/receipt-signature'));
      recibido.forEach((p) => p.flush([]));
      http
        .match(() => true)
        .forEach((p) => p.flush(null, { status: 204, statusText: 'No Content' }));
      await asentar(fixture);

      expect(recibido).toHaveLength(0);
    });

    it('si la sesión es del supervisor, aprueba con su firma guardada', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read', 'work-order.approve'], SUPERVISOR);
      await abrir(ejecutada());

      expect(raiz().querySelector('[data-aprobar-en-sitio]')).toBeNull();
      raiz().querySelector<HTMLButtonElement>('[data-aprobar-con-mi-firma]')!.click();
      await asentar(fixture);

      http
        .expectOne({ method: 'POST', url: `${URL}/approval/mine` })
        .flush({ idSupervisor: SUPERVISOR });
      await asentar(fixture);
      http
        .match(() => true)
        .forEach((p) => p.flush(null, { status: 204, statusText: 'No Content' }));
      await asentar(fixture);
    });

    it('otro supervisor del mismo cliente no la aprueba desde su cuenta: es de otro (V63)', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read', 'work-order.approve'], 'p9');
      fixture.detectChanges();
      await responderA(fixture, http, URL, ejecutada());
      // p9 también supervisa al cliente, pero la orden es de p2.
      http.match(URL_CLIENTES).forEach((p) =>
        p.flush([
          {
            ...CLIENTES[0],
            supervisores: [...CLIENTES[0].supervisores, { idPersona: 'p9', nombre: 'Marta Gil' }],
          },
        ]),
      );
      await asentar(fixture);
      http
        .match(() => true)
        .forEach((p) => p.flush(null, { status: 204, statusText: 'No Content' }));
      await asentar(fixture);

      expect(raiz().querySelector('[data-aprobar-con-mi-firma]')).toBeNull();
      expect(raiz().querySelector('[data-quien-aprueba]')?.textContent).toContain('Luis Peña');
    });

    describe('el supervisor, desde su cuenta (2026-11-02)', () => {
      // Lo que tiene de verdad el grupo clients: sin person.read, que respondería 403.
      const SUPERVISORA = ['work-order.read', 'client.read', 'report.read', 'work-order.approve'];
      const URL_FIRMA = `${API}/persons/me/signature`;

      async function abrirComoSupervisora(firma: object | null): Promise<void> {
        TestBed.resetTestingModule();
        montar(SUPERVISORA, SUPERVISOR);
        await abrir(ejecutada());
        if (firma) {
          await responderA(fixture, http, URL_FIRMA, firma);
        } else {
          await responderA(
            fixture,
            http,
            URL_FIRMA,
            { code: 'ERR_PERSON_003' },
            {
              status: 404,
              statusText: 'Not Found',
            },
          );
        }
      }

      it('aprobada, nombra a quien aprobó aunque no pueda leer personas: el nombre viene con el cliente', async () => {
        // Lo que vio el usuario el 2026-11-02: «Aprobada por Nombre no disponible».
        TestBed.resetTestingModule();
        montar(SUPERVISORA, SUPERVISOR);
        fixture.detectChanges();
        await responderA(fixture, http, URL, ejecutada());
        await responderA(fixture, http, URL_CLIENTES, CLIENTES);
        await responderA(fixture, http, `${URL}/approval`, {
          idSupervisor: SUPERVISOR,
          desdeSuCuenta: false,
          aprobada: '2026-11-02T10:00:00',
        });
        http.match(() => true).forEach((p) => p.flush([]));
        await asentar(fixture);

        expect(bloque()?.textContent?.replace(/\s+/g, ' ')).toContain(
          'Aprobada por Luis Peña (Ingeniero biomédico), en sitio',
        );
        expect(bloque()?.textContent).not.toContain('no disponible');
      });

      it('no pide la lista de personas, que no puede leer', async () => {
        await abrirComoSupervisora({ imagen: PNG });

        http.expectNone(URL_PERSONAS);
      });

      it('sin firma guardada no ofrece aprobar: dice que la guarde primero', async () => {
        await abrirComoSupervisora(null);

        expect(raiz().querySelector('[data-aprobar-con-mi-firma]')).toBeNull();
        expect(bloque()?.querySelector('[data-sin-firma]')?.textContent).toContain(
          'guarde antes su firma',
        );
      });

      it('con firma guardada ofrece aprobar, y no pide que la guarde', async () => {
        await abrirComoSupervisora({ imagen: PNG });

        expect(raiz().querySelector('[data-aprobar-con-mi-firma]')).not.toBeNull();
        expect(bloque()?.querySelector('[data-sin-firma]')).toBeNull();
      });

      it('si el servidor rechaza la aprobación, lo dice junto al botón y no arriba de la página', async () => {
        await abrirComoSupervisora({ imagen: PNG });
        raiz().querySelector<HTMLButtonElement>('[data-aprobar-con-mi-firma]')!.click();
        await asentar(fixture);

        http
          .expectOne({ method: 'POST', url: `${URL}/approval/mine` })
          .flush(
            { code: 'ERR_WORK_ORDER_013', message: 'No saved signature' },
            { status: 409, statusText: 'Conflict' },
          );
        await asentar(fixture);

        expect(bloque()?.querySelector('[data-error-al-aprobar]')?.textContent).toContain(
          'Todavía no ha guardado su firma',
        );
        expect(raiz().querySelectorAll('[role="alert"]')).toHaveLength(1);
      });
    });

    it('aprobada: lista para facturar, con quién, su cargo, la forma y la fecha', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'client.read', 'work-order.approve']);
      fixture.detectChanges();
      await responderA(fixture, http, URL, ejecutada());
      await responderA(fixture, http, URL_CLIENTES, CLIENTES);
      await responderA(fixture, http, URL_PERSONAS, PERSONAS);
      await responderA(fixture, http, `${URL}/approval`, {
        idSupervisor: SUPERVISOR,
        desdeSuCuenta: true,
        aprobada: '2026-11-02T10:00:00',
      });
      http.match(() => true).forEach((p) => p.flush([]));
      await asentar(fixture);

      expect(bloque()?.textContent).toContain('Lista para facturar');
      expect(bloque()?.textContent?.replace(/\s+/g, ' ')).toContain(
        'Aprobada por Luis Peña (Ingeniero biomédico), desde su cuenta, el',
      );
      expect(raiz().querySelector('[data-boton-aprobar]')).toBeNull();
    });
  });

  describe('El alcance', () => {
    it('sin equipos dice cuál es el límite de lo que se puede añadir', async () => {
      await abrir();

      expect(texto()).toContain('áreas de su propia sede');
    });

    it('cada equipo se enseña por lo que es, su hoja de vida y su serie, bajo su área', async () => {
      await abrir(
        orden({ equipos: [{ idEquipoCliente: ID_EQUIPO, idReporteServicio: ID_REPORTE }] }),
      );

      const fila = raiz().querySelector(`[data-equipo="${ID_EQUIPO}"]`)!;
      expect(fila.textContent).toContain('Monitor Mindray iMEC 10');
      expect(fila.textContent).toContain('HV-HCE-0001 · Serie SN-0001');
      expect(fila.closest('section')?.querySelector('h3')?.textContent?.trim()).toBe('Urgencias');
      expect(texto()).not.toContain(ID_EQUIPO);
    });

    it('pide sus equipos al listado por identificador, en una sola petición', async () => {
      fixture.detectChanges();
      await responderA(
        fixture,
        http,
        URL,
        orden({
          equipos: [
            { idEquipoCliente: 'ec2', idReporteServicio: 'r2' },
            { idEquipoCliente: ID_EQUIPO, idReporteServicio: ID_REPORTE },
          ],
        }),
      );
      await asentar(fixture);

      const peticiones = http.match((peticion) => peticion.url === URL_RESUMEN);
      expect(peticiones.length).toBe(1);
      expect(peticiones[0].request.params.get('ids')).toBe(`${ID_EQUIPO},ec2`);
      peticiones[0].flush(RESUMEN);
      http.match(() => true).forEach((p) => p.flush([]));
      await asentar(fixture);
    });

    it('agrupa por área, dice cuántos tienen el reporte cerrado y marca el dado de baja', async () => {
      await abrir(
        orden({
          estadoEjecucion: 'EN_EJECUCION',
          equipos: [
            { idEquipoCliente: ID_EQUIPO, idReporteServicio: ID_REPORTE },
            { idEquipoCliente: 'ec2', idReporteServicio: 'r2' },
          ],
        }),
        [reporte({ idEquipoCliente: ID_EQUIPO, estado: 'FINALIZADO', resultado: 'OPERATIVO' })],
      );

      const areas = [...raiz().querySelectorAll('h3')].map((h) => h.textContent?.trim());
      expect(areas).toEqual(['Laboratorio', 'Urgencias']);
      expect(texto()).toContain('1 de 2 con reporte cerrado');
      expect(raiz().querySelector('[role="progressbar"]')?.getAttribute('aria-valuenow')).toBe(
        '50',
      );
      expect(raiz().querySelector('[data-equipo="ec2"]')?.textContent).toContain('Dado de baja');
    });

    it('quitar un equipo llama al sub-recurso con su identificador', async () => {
      await abrir(
        orden({ equipos: [{ idEquipoCliente: ID_EQUIPO, idReporteServicio: ID_REPORTE }] }),
      );
      pulsar('Quitar');
      await asentar(fixture);

      http.expectOne({ method: 'DELETE', url: `${URL}/equipments/${ID_EQUIPO}` }).flush(null);
      await asentar(fixture);
      // Sacar el equipo retira su borrador (V50): los reportes de la orden también se vuelven a pedir.
      expect(http.match(urlReportesDeOrden(ID_ORDEN)).length).toBeGreaterThan(0);
      http.match(() => true).forEach((p) => p.flush([]));
      await asentar(fixture);
    });

    it('cada equipo enseña su reporte con el estado en que va', async () => {
      await abrir(
        orden({
          estadoEjecucion: 'EN_EJECUCION',
          equipos: [{ idEquipoCliente: ID_EQUIPO, idReporteServicio: ID_REPORTE }],
        }),
        [reporte({ idEquipoCliente: ID_EQUIPO, estado: 'FINALIZADO' })],
      );

      const fila = raiz().querySelector(`[data-equipo="${ID_EQUIPO}"]`)!;
      const enlace = fila.querySelector('a');
      expect(fila.textContent).toContain('Cerrado');
      expect(enlace?.textContent?.trim()).toBe('Ver');
      expect(enlace?.getAttribute('href')).toBe(`/reportes/${ID_REPORTE}`);
      // Lo cerrado ya no pide nada: «Ver», sin fondo ni borde y con su icono (D4, 2026-12-15).
      expect(enlace?.classList).toContain('boton-plano');
      expect(enlace?.classList).not.toContain('boton-primario');
      expect(enlace?.querySelector('svg[aria-hidden="true"]')).not.toBeNull();
      // Su nombre accesible dice de qué equipo es, y empieza por lo que se lee.
      expect(enlace?.getAttribute('aria-label')).toBe('Ver el reporte de Monitor Mindray iMEC 10');
      expect(enlace?.classList).toContain('min-h-tactil');
    });

    it('un borrador se continúa, no se abre otro', async () => {
      await abrir(
        orden({
          estadoEjecucion: 'EN_EJECUCION',
          equipos: [{ idEquipoCliente: ID_EQUIPO, idReporteServicio: ID_REPORTE }],
        }),
        [reporte({ idEquipoCliente: ID_EQUIPO, estado: 'BORRADOR' })],
      );

      const fila = raiz().querySelector(`[data-equipo="${ID_EQUIPO}"]`)!;
      expect(fila.querySelector('a')?.textContent?.trim()).toBe('Continuar');
      // En rojo, con el relleno del botón principal: es lo que queda por hacer (2026-12-03).
      expect(fila.querySelector('a')?.classList).toContain('boton-primario');
      expect(fila.querySelector('a')?.classList).not.toContain('boton-plano');
      expect(fila.querySelector('a')?.hasAttribute('data-continuar')).toBe(true);
      expect(fila.querySelector('a')?.getAttribute('aria-label')).toBe(
        'Continuar el reporte de Monitor Mindray iMEC 10',
      );
      // Con el cuadro vacío: se llena al cerrar (maqueta «Orden-Firmas», 2026-12-15).
      const estado = fila.querySelector('[data-estado-del-reporte]')!;
      expect(estado.textContent?.trim()).toBe('Borrador');
      expect(estado.querySelector('[aria-hidden="true"]')?.classList).toContain('bg-transparent');
    });

    it('ningún reporte se abre desde aquí: el borrador nace al añadir el equipo (V50)', async () => {
      await abrir(
        orden({
          estadoEjecucion: 'EN_EJECUCION',
          equipos: [{ idEquipoCliente: ID_EQUIPO, idReporteServicio: ID_REPORTE }],
        }),
      );

      expect(
        [...raiz().querySelectorAll('button')].map((b) => b.textContent?.trim()),
      ).not.toContain('Abrir reporte');
      // La orden dice cuál es su reporte aunque la consulta de reportes no lo haya traído todavía.
      expect(raiz().querySelector(`[data-equipo="${ID_EQUIPO}"] a`)?.getAttribute('href')).toBe(
        `/reportes/${ID_REPORTE}`,
      );
    });

    it('con la orden todavía creada el borrador se ve, y dice por qué no se llena', async () => {
      // Es la regla del servidor: un reporte cuenta lo que se hizo, y en una orden sin empezar no se ha
      // hecho nada. El borrador ya existe desde que se añadió el equipo; lo que espera es poder escribirse.
      await abrir(
        orden({ equipos: [{ idEquipoCliente: ID_EQUIPO, idReporteServicio: ID_REPORTE }] }),
        [reporte({ idEquipoCliente: ID_EQUIPO, estado: 'BORRADOR' })],
      );

      expect(raiz().querySelector(`[data-equipo="${ID_EQUIPO}"] a`)?.textContent?.trim()).toBe(
        'Ver borrador',
      );
      // Sin empezar no hay nada que continuar: tampoco va en rojo.
      expect(raiz().querySelector(`[data-equipo="${ID_EQUIPO}"] a`)?.classList).not.toContain(
        'boton-primario',
      );
      expect(texto()).toContain('Los reportes se llenan cuando la orden empieza');
    });

    it('un equipo con el reporte cerrado no se quita de la orden: su reporte se sustituye', async () => {
      await abrir(
        orden({
          estadoEjecucion: 'EN_EJECUCION',
          equipos: [{ idEquipoCliente: ID_EQUIPO, idReporteServicio: ID_REPORTE }],
        }),
        [reporte({ idEquipoCliente: ID_EQUIPO, estado: 'FINALIZADO', resultado: 'OPERATIVO' })],
      );

      expect(
        [...raiz().querySelectorAll(`[data-equipo="${ID_EQUIPO}"] button`)].map((b) =>
          b.textContent?.trim(),
        ),
      ).not.toContain('Quitar');
    });

    it('una orden anulada no ofrece tocar su alcance', async () => {
      await abrir(
        orden({
          estadoActivo: false,
          equipos: [{ idEquipoCliente: ID_EQUIPO, idReporteServicio: ID_REPORTE }],
        }),
      );

      expect(
        [...raiz().querySelectorAll('button')].map((b) => b.textContent?.trim()),
      ).not.toContain('Quitar');
      expect(
        [...raiz().querySelectorAll('a, button')].map((e) => e.textContent?.trim()),
      ).not.toContain('Añadir equipos');
    });
  });

  describe('La firma de quien recibe, desde la orden (2026-12-15)', () => {
    const PNG = 'data:image/png;base64,iVBORw0KGgo=';
    const TRES = [
      { idEquipoCliente: ID_EQUIPO, idReporteServicio: ID_REPORTE },
      { idEquipoCliente: 'ec2', idReporteServicio: 'r2' },
      { idEquipoCliente: 'ec3', idReporteServicio: 'r3' },
    ];
    const enEjecucion = (cambios: object = {}) =>
      orden({ estadoEjecucion: 'EN_EJECUCION', idSupervisor: 'p2', equipos: TRES, ...cambios });
    /** Un reporte cerrado, con su número y su resultado, y firmado si se pide. */
    const cerrado = (id: string, idEquipoCliente: string, firmadoRecibe?: string) =>
      reporte({
        id,
        idEquipoCliente,
        numero: id.toUpperCase() + '0000',
        estado: 'FINALIZADO',
        resultado: 'OPERATIVO',
        firmadoRecibe,
      });
    const FIRMADO = '2026-12-15T11:00:00Z';

    const franja = () => raiz().querySelector('[data-firmas]');
    const ventana = () => raiz().querySelector('[data-ventana-de-firma]');
    const area = (nombre: string) =>
      [...raiz().querySelectorAll('section[aria-label]')].find(
        (s) => s.getAttribute('aria-label') === nombre,
      )!;
    const fila = (id: string) => raiz().querySelector(`[data-equipo="${id}"]`)!;
    const plano = (e: Element | null | undefined) =>
      (e?.textContent ?? '').replace(/\s+/g, ' ').trim();

    function dibujar(): void {
      fixture.debugElement
        .query(By.css('[data-ventana-de-firma]'))
        .query(By.directive(LienzoDeFirma))
        .componentInstance.cambio.emit(PNG);
      fixture.detectChanges();
    }

    /** Responde a todo lo que la firma deja caducado: la orden, sus reportes y sus equipos. */
    async function atenderRecarga(laOrden: object, reportes: readonly object[]): Promise<void> {
      for (let vuelta = 0; vuelta < 5; vuelta += 1) {
        http.match(URL).forEach((p) => p.flush(laOrden));
        http.match(urlReportesDeOrden(ID_ORDEN)).forEach((p) => p.flush(reportes));
        http.match((p) => p.url === URL_RESUMEN).forEach((p) => p.flush(RESUMEN));
        http.match(URL_CLIENTES).forEach((p) => p.flush(CLIENTES));
        http.match(URL_PERSONAS).forEach((p) => p.flush(PERSONAS));
        http.match(urlSede(ID_SEDE)).forEach((p) => p.flush(SEDE));
        await asentar(fixture);
      }
    }

    it('la franja cuenta los firmados y, con uno sin cerrar, apaga «Firmar orden» diciendo por qué', async () => {
      await abrir(enEjecucion(), [
        cerrado(ID_REPORTE, ID_EQUIPO, FIRMADO),
        cerrado('r2', 'ec2'),
        reporte({ id: 'r3', idEquipoCliente: 'ec3', estado: 'BORRADOR' }),
      ]);

      expect(plano(franja()?.querySelector('[data-firmas-cuenta]'))).toBe(
        '1 de 3 reportes firmados',
      );
      expect(plano(franja()?.querySelector('[data-firmas-falta]'))).toBe(
        'Falta cerrar 1 reporte para poder firmar la orden.',
      );
      const firmarOrden = raiz().querySelector<HTMLButtonElement>('[data-firmar-orden]')!;
      expect(firmarOrden.disabled).toBe(true);
      expect(plano(firmarOrden)).toBe('Firmar orden');
      expect(firmarOrden.getAttribute('aria-describedby')).toBe('por-que-no-se-firma-la-orden');
      expect(firmarOrden.classList).toContain('boton-fuerte');
      expect(firmarOrden.classList).toContain('min-h-tactil');
    });

    it('cada área dice lo suyo: la que tiene un borrador se apaga, la que tiene cerrados se firma', async () => {
      await abrir(enEjecucion(), [
        cerrado(ID_REPORTE, ID_EQUIPO, FIRMADO),
        cerrado('r2', 'ec2'),
        reporte({ id: 'r3', idEquipoCliente: 'ec3', estado: 'BORRADOR' }),
      ]);

      const urgencias = area('Urgencias');
      expect(plano(urgencias.querySelector('[data-firma-area]'))).toBe('Falta cerrar 1 reporte');
      const apagado = urgencias.querySelector<HTMLButtonElement>('[data-firmar-area]')!;
      expect(apagado.disabled).toBe(true);
      expect(apagado.getAttribute('aria-describedby')).toBe(
        urgencias.querySelector('[data-firma-area]')!.id,
      );

      const laboratorio = area('Laboratorio');
      expect(plano(laboratorio.querySelector('[data-firma-area]'))).toBe('1 por firmar');
      const firmar = laboratorio.querySelector<HTMLButtonElement>('[data-firmar-area]')!;
      expect(firmar.disabled).toBe(false);
      expect(plano(firmar)).toBe('Firmar el área (1)');
      // Su nombre accesible dice qué área, y empieza por lo que se lee.
      expect(firmar.getAttribute('aria-label')).toBe('Firmar el área (1): Laboratorio');
      // El nombre del área sigue siendo su título, sin lo demás.
      expect(laboratorio.querySelector('h3')?.textContent?.trim()).toBe('Laboratorio');
    });

    it('cada fila dice su estado: firmado con su fecha, cerrado por firmar con «Firmar» y «Ver», o borrador', async () => {
      await abrir(enEjecucion(), [
        cerrado(ID_REPORTE, ID_EQUIPO, FIRMADO),
        cerrado('r2', 'ec2'),
        reporte({ id: 'r3', idEquipoCliente: 'ec3', estado: 'BORRADOR' }),
      ]);

      expect(plano(fila(ID_EQUIPO).querySelector('[data-estado-del-reporte]'))).toBe(
        '✓ Firmado · 15 dic 2026',
      );
      // Lo firmado ya no pide nada: pesa lo normal, y lo que falta pesa más.
      expect(fila(ID_EQUIPO).querySelector('[data-estado-del-reporte]')!.classList).toContain(
        'font-normal',
      );
      expect(fila(ID_EQUIPO).querySelector('[data-firmar-reporte]')).toBeNull();

      const porFirmar = fila('ec2').querySelector('[data-estado-del-reporte]')!;
      expect(plano(porFirmar)).toBe('Cerrado · por firmar');
      expect(porFirmar.classList).toContain('font-bold');
      const firmar = fila('ec2').querySelector<HTMLButtonElement>('[data-firmar-reporte]')!;
      expect(firmar.classList).toContain('boton-suave');
      expect(firmar.classList).toContain('min-h-tactil');
      expect(firmar.getAttribute('aria-label')).toBe('Firmar el recibido de Balanza Kern PCB');
      expect(fila('ec2').querySelector('[data-ver-reporte]')).not.toBeNull();

      expect(plano(fila('ec3').querySelector('[data-estado-del-reporte]'))).toBe('Borrador');
      expect(fila('ec3').querySelector('[data-firmar-reporte]')).toBeNull();
    });

    it('firmar un área lleva solo los reportes de esa área, aunque otra también tenga por firmar', async () => {
      await abrir(enEjecucion(), [
        cerrado(ID_REPORTE, ID_EQUIPO),
        cerrado('r2', 'ec2'),
        cerrado('r3', 'ec3'),
      ]);
      area('Urgencias').querySelector<HTMLButtonElement>('[data-firmar-area]')!.click();
      await asentar(fixture);

      expect(ventana()!.querySelectorAll('[data-reportes-a-firmar] li')).toHaveLength(2);
      expect(plano(ventana()?.querySelector('[data-reportes-a-firmar]'))).not.toContain(
        'Balanza Kern PCB',
      );
    });

    it('firmar un reporte lleva solo ese reporte, y su ventana no pide cerrar los demás', async () => {
      await abrir(enEjecucion(), [
        cerrado(ID_REPORTE, ID_EQUIPO),
        cerrado('r2', 'ec2'),
        reporte({ id: 'r3', idEquipoCliente: 'ec3', estado: 'BORRADOR' }),
      ]);
      fila('ec2').querySelector<HTMLButtonElement>('[data-firmar-reporte]')!.click();
      await asentar(fixture);

      expect(ventana()!.querySelectorAll('[data-reportes-a-firmar] li')).toHaveLength(1);
      expect(ventana()!.querySelector('[data-falta-cerrar]')).toBeNull();
    });

    it('firmar la orden la nombra con su sede, y tras firmar uno lo dice en singular hasta abrir otra', async () => {
      await abrir(enEjecucion(), [
        cerrado(ID_REPORTE, ID_EQUIPO),
        cerrado('r2', 'ec2'),
        cerrado('r3', 'ec3'),
      ]);
      raiz().querySelector<HTMLButtonElement>('[data-firmar-orden]')!.click();
      await asentar(fixture);
      expect(plano(ventana()?.querySelector('[data-antetitulo]'))).toBe(
        `Orden N.º 4F2A9C · ${SEDE.nombre}`,
      );
      ventana()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      await asentar(fixture);

      fila(ID_EQUIPO).querySelector<HTMLButtonElement>('[data-firmar-reporte]')!.click();
      await asentar(fixture);
      dibujar();
      ventana()!.querySelector<HTMLButtonElement>('[data-confirmar-firma]')!.click();
      await asentar(fixture);
      http
        .expectOne(`${urlReporte(ID_REPORTE)}/receipt-signature`)
        .flush([cerrado(ID_REPORTE, ID_EQUIPO, FIRMADO)]);
      const ahora = [
        cerrado(ID_REPORTE, ID_EQUIPO, FIRMADO),
        cerrado('r2', 'ec2'),
        cerrado('r3', 'ec3'),
      ];
      await atenderRecarga(enEjecucion(), ahora);
      expect(plano(raiz().querySelector('[data-firma-hecha]'))).toBe(
        'Quien recibe firmó 1 reporte.',
      );

      fila('ec2').querySelector<HTMLButtonElement>('[data-firmar-reporte]')!.click();
      await asentar(fixture);
      expect(plano(raiz().querySelector('[data-firma-hecha]'))).toBe('');
    });

    it('si al firmar un área otra persona reabre uno de sus reportes, la ventana dice que falta cerrarlo en esta área', async () => {
      await abrir(enEjecucion(), [
        cerrado(ID_REPORTE, ID_EQUIPO),
        cerrado('r2', 'ec2'),
        cerrado('r3', 'ec3'),
      ]);
      area('Urgencias').querySelector<HTMLButtonElement>('[data-firmar-area]')!.click();
      await asentar(fixture);
      dibujar();
      ventana()!.querySelector<HTMLButtonElement>('[data-confirmar-firma]')!.click();
      await asentar(fixture);
      http
        .expectOne((p) => p.url.endsWith('/receipt-signature'))
        .flush(
          { code: 'ERR_SERVICE_REPORT_003', details: [] },
          { status: 409, statusText: 'Conflict' },
        );
      await asentar(fixture);

      const ahora = [
        cerrado(ID_REPORTE, ID_EQUIPO),
        cerrado('r2', 'ec2'),
        reporte({ id: 'r3', idEquipoCliente: 'ec3', estado: 'BORRADOR' }),
      ];
      http.match(urlReportesDeOrden(ID_ORDEN)).forEach((p) => p.flush(ahora));
      await atenderRecarga(enEjecucion(), ahora);

      expect(plano(ventana()!.querySelector('#firma-falta-cerrar'))).toBe(
        'Falta cerrar 1 reporte en esta área: no se puede firmar hasta que se cierre.',
      );
      expect(ventana()!.querySelector<HTMLButtonElement>('[data-confirmar-firma]')!.disabled).toBe(
        true,
      );
    });

    it('una orden en ejecución sin equipos no tiene franja de firmas', async () => {
      await abrir(enEjecucion({ equipos: [] }), []);

      expect(franja()).toBeNull();
    });

    it('con todo firmado dice «✓ 3 de 3», sin botón de orden ni de área', async () => {
      await abrir(enEjecucion(), [
        cerrado(ID_REPORTE, ID_EQUIPO, FIRMADO),
        cerrado('r2', 'ec2', FIRMADO),
        cerrado('r3', 'ec3', FIRMADO),
      ]);

      expect(plano(franja()?.querySelector('[data-firmas-cuenta]'))).toBe(
        '✓ 3 de 3 reportes firmados',
      );
      expect(raiz().querySelector('[data-firmar-orden]')).toBeNull();
      expect(raiz().querySelector('[data-firmar-area]')).toBeNull();
      expect(plano(area('Urgencias').querySelector('[data-firma-area]'))).toBe('✓ Área firmada');
    });

    it('un borrador de antes que ya tiene firma cuenta como sin cerrar, como en el servidor', async () => {
      await abrir(enEjecucion(), [
        cerrado(ID_REPORTE, ID_EQUIPO),
        cerrado('r2', 'ec2'),
        reporte({ id: 'r3', idEquipoCliente: 'ec3', estado: 'BORRADOR', firmadoRecibe: FIRMADO }),
      ]);

      expect(plano(franja()?.querySelector('[data-firmas-cuenta]'))).toBe(
        '0 de 3 reportes firmados',
      );
      expect(raiz().querySelector<HTMLButtonElement>('[data-firmar-orden]')!.disabled).toBe(true);
      expect(plano(area('Urgencias').querySelector('[data-firma-area]'))).toBe(
        'Falta cerrar 1 reporte',
      );
      expect(plano(fila('ec3').querySelector('[data-estado-del-reporte]'))).toBe('Borrador');
    });

    it('firmar un área abre la ventana con sus reportes y el supervisor de la orden, y manda el alcance', async () => {
      const reportes = [
        cerrado(ID_REPORTE, ID_EQUIPO),
        cerrado('r2', 'ec2', FIRMADO),
        cerrado('r3', 'ec3'),
      ];
      await abrir(enEjecucion(), reportes);
      const boton = area('Urgencias').querySelector<HTMLButtonElement>('[data-firmar-area]')!;
      boton.focus();
      boton.click();
      await asentar(fixture);

      expect(ventana()?.getAttribute('role')).toBe('dialog');
      expect(ventana()?.getAttribute('aria-modal')).toBe('true');
      expect(plano(ventana()?.querySelector('h2'))).toBe('Firmar el recibido del área');
      expect(plano(ventana()?.querySelector('[data-antetitulo]'))).toBe(
        'Orden N.º 4F2A9C · Urgencias',
      );
      expect(plano(ventana()?.querySelector('[data-cuantos]'))).toBe(
        'Una sola firma para 2 reportes cerrados:',
      );
      const lista = [...ventana()!.querySelectorAll('[data-reportes-a-firmar] li')];
      expect(lista.map((li) => plano(li.querySelector('strong')))).toEqual([
        'Desfibrilador Zoll AED Plus',
        'Monitor Mindray iMEC 10',
      ]);
      expect(plano(lista[0])).toContain('N.º R30000');
      expect(plano(lista[0])).toContain('Operativo');
      expect(document.activeElement).toBe(ventana()?.querySelector('[data-cerrar]'));
      // Sale elegido el supervisor de la orden: su nombre, cédula y cargo vienen de su ficha.
      expect(ventana()?.querySelector<HTMLSelectElement>('[data-quien-recibe]')?.value).toBe('p2');
      expect(ventana()?.querySelector('[data-de-su-ficha]')).not.toBeNull();

      dibujar();
      ventana()!.querySelector<HTMLButtonElement>('[data-confirmar-firma]')!.click();
      await asentar(fixture);

      const peticion = http.expectOne({
        method: 'PATCH',
        url: `${urlReporte('r3')}/receipt-signature`,
      });
      // Los reportes exactos que la ventana enseña, en su orden (R2).
      expect(peticion.request.body).toEqual({
        idPersonaRecibe: 'p2',
        imagen: PNG,
        alcance: 'AREA',
        idsReportes: ['r3', ID_REPORTE],
      });
      // El de la ruta va en la lista: sin él, el servidor responde 400.
      expect(peticion.request.body.idsReportes).toContain('r3');
      peticion.flush([cerrado('r3', 'ec3', FIRMADO), cerrado(ID_REPORTE, ID_EQUIPO, FIRMADO)]);
      await asentar(fixture);

      expect(ventana()).toBeNull();
      // El botón desaparece con la lista recargada: el foco va a la franja, junto a lo que se firmó.
      expect(document.activeElement).toBe(raiz().querySelector('#firmas-titulo'));
      expect(plano(raiz().querySelector('[data-firma-hecha]'))).toBe(
        'Quien recibe firmó 2 reportes con una sola firma.',
      );
      // Firmar deja caducados los reportes y la orden: se vuelven a pedir.
      const firmados = reportes.map((r) => ({ ...r, firmadoRecibe: FIRMADO }));
      const recargados = http.match(urlReportesDeOrden(ID_ORDEN));
      const orden_ = http.match(URL);
      expect(recargados.length).toBeGreaterThan(0);
      expect(orden_.length).toBeGreaterThan(0);
      recargados.forEach((p) => p.flush(firmados));
      orden_.forEach((p) => p.flush(enEjecucion()));
      await atenderRecarga(enEjecucion(), firmados);

      expect(plano(area('Urgencias').querySelector('[data-firma-area]'))).toBe('✓ Área firmada');
      expect(document.activeElement).toBe(raiz().querySelector('#firmas-titulo'));
    });

    it('otra persona: pide el nombre, y firma un reporte con lo escrito', async () => {
      await abrir(enEjecucion(), [cerrado(ID_REPORTE, ID_EQUIPO), cerrado('r2', 'ec2', FIRMADO)]);
      fila(ID_EQUIPO).querySelector<HTMLButtonElement>('[data-firmar-reporte]')!.click();
      await asentar(fixture);

      expect(plano(ventana()?.querySelector('h2'))).toBe('Firmar el recibido del reporte');
      expect(plano(ventana()?.querySelector('[data-antetitulo]'))).toBe(
        'Orden N.º 4F2A9C · Monitor Mindray iMEC 10',
      );
      const persona = ventana()!.querySelector<HTMLSelectElement>('[data-quien-recibe]')!;
      persona.value = '';
      persona.dispatchEvent(new Event('change'));
      fixture.detectChanges();

      const nombre = ventana()!.querySelector<HTMLInputElement>('#recibe-nombre')!;
      expect(nombre.getAttribute('aria-required')).toBe('true');
      dibujar();
      ventana()!.querySelector<HTMLButtonElement>('[data-confirmar-firma]')!.click();
      fixture.detectChanges();
      expect(ventana()?.querySelector('[data-falta-nombre]')?.getAttribute('role')).toBe('alert');
      http.expectNone(`${urlReporte(ID_REPORTE)}/receipt-signature`);

      // Unos espacios no son un nombre; en cuanto hay uno, el aviso se va sin volver a pulsar «Firmar».
      nombre.value = '   ';
      nombre.dispatchEvent(new Event('input'));
      fixture.detectChanges();
      expect(ventana()?.querySelector('[data-falta-nombre]')).not.toBeNull();
      nombre.value = 'A';
      nombre.dispatchEvent(new Event('input'));
      fixture.detectChanges();
      expect(ventana()?.querySelector('[data-falta-nombre]')).toBeNull();
      expect(nombre.getAttribute('aria-invalid')).toBeNull();

      for (const [id, valor] of [
        ['#recibe-nombre', 'Ana Pérez'],
        ['#recibe-cedula', '1000000000'],
        ['#recibe-cargo', 'Jefe de enfermería'],
      ]) {
        const campo = ventana()!.querySelector<HTMLInputElement>(id)!;
        campo.value = valor;
        campo.dispatchEvent(new Event('input'));
      }
      fixture.detectChanges();
      expect(plano(ventana()?.querySelector('[data-confirmar-firma]'))).toBe('Firmar el reporte');
      ventana()!.querySelector<HTMLButtonElement>('[data-confirmar-firma]')!.click();
      await asentar(fixture);

      const peticion = http.expectOne(`${urlReporte(ID_REPORTE)}/receipt-signature`);
      expect(peticion.request.body).toEqual({
        nombre: 'Ana Pérez',
        cedula: '1000000000',
        cargo: 'Jefe de enfermería',
        imagen: PNG,
        alcance: 'REPORTE',
      });
      peticion.flush([cerrado(ID_REPORTE, ID_EQUIPO, FIRMADO)]);
      await atenderRecarga(enEjecucion(), [
        cerrado(ID_REPORTE, ID_EQUIPO, FIRMADO),
        cerrado('r2', 'ec2', FIRMADO),
      ]);
    });

    it('sin trazo no se firma, y lo dice', async () => {
      await abrir(enEjecucion(), [cerrado(ID_REPORTE, ID_EQUIPO), cerrado('r2', 'ec2', FIRMADO)]);
      fila(ID_EQUIPO).querySelector<HTMLButtonElement>('[data-firmar-reporte]')!.click();
      await asentar(fixture);

      ventana()!.querySelector<HTMLButtonElement>('[data-confirmar-firma]')!.click();
      fixture.detectChanges();

      expect(ventana()?.querySelector('[data-falta-trazo]')?.textContent).toContain(
        'Dibuje la firma',
      );
      http.expectNone(`${urlReporte(ID_REPORTE)}/receipt-signature`);
    });

    it('lo que se firma lo dice la lista de la orden, no el filtro del buscador', async () => {
      await abrir(enEjecucion(), [
        cerrado(ID_REPORTE, ID_EQUIPO),
        cerrado('r2', 'ec2'),
        cerrado('r3', 'ec3'),
      ]);
      raiz().querySelector<HTMLButtonElement>('[data-lupa]')!.click();
      fixture.detectChanges();
      const buscar = raiz().querySelector<HTMLInputElement>('#buscarEnLaOrden')!;
      buscar.value = 'Zoll';
      buscar.dispatchEvent(new Event('input'));
      fixture.detectChanges();
      expect(raiz().querySelector(`[data-equipo="${ID_EQUIPO}"]`)).toBeNull();

      // La cabecera del área y la franja cuentan el área y la orden enteras.
      expect(plano(area('Urgencias').querySelector('[data-firma-area]'))).toBe('2 por firmar');
      expect(plano(raiz().querySelector('[data-firmar-orden]'))).toBe('Firmar orden (3)');
      raiz().querySelector<HTMLButtonElement>('[data-firmar-orden]')!.click();
      await asentar(fixture);

      expect(plano(ventana()?.querySelector('h2'))).toBe('Firmar el recibido de la orden');
      expect(ventana()!.querySelectorAll('[data-reportes-a-firmar] li')).toHaveLength(3);
      expect(plano(ventana()?.querySelector('[data-confirmar-firma]'))).toBe(
        'Firmar los 3 reportes',
      );

      // Con la orden van todos los que faltan por firmar, también los que el filtro esconde: el servidor
      // rechaza una lista que no sea esa. Si aun así cambió por debajo, su 409 se enseña como los demás.
      dibujar();
      ventana()!.querySelector<HTMLButtonElement>('[data-confirmar-firma]')!.click();
      await asentar(fixture);
      const peticion = http.expectOne(`${urlReporte('r2')}/receipt-signature`);
      expect(peticion.request.body.alcance).toBe('ORDEN');
      expect([...peticion.request.body.idsReportes].sort()).toEqual(['r1', 'r2', 'r3']);
      peticion.flush(
        {
          code: 'ERR_SERVICE_REPORT_003',
          details: ['La lista de reportes cambio: vuelva a abrir la ventana'],
        },
        { status: 409, statusText: 'Conflict' },
      );
      await asentar(fixture);
      const todos = [cerrado(ID_REPORTE, ID_EQUIPO), cerrado('r2', 'ec2'), cerrado('r3', 'ec3')];
      http.match(urlReportesDeOrden(ID_ORDEN)).forEach((p) => p.flush(todos));
      await atenderRecarga(enEjecucion(), todos);

      const alerta = ventana()!.querySelector<HTMLElement>('[role="alert"]')!;
      expect(alerta.textContent).toContain('No se firmó ninguno');
      expect(alerta.querySelector('[data-motivo]')?.textContent).toContain(
        'La lista de reportes cambio',
      );
      // A la vista sin desplazar: fuera de lo que se desplaza, justo encima del pie, con tope de alto y
      // sin una línea de estado dentro (QA, 2026-12-18).
      expect(alerta.hasAttribute('data-error-de-firma')).toBe(true);
      expect(alerta.parentElement!.closest('.overflow-y-auto')).toBeNull();
      expect(alerta.nextElementSibling!.classList).toContain('pie-de-ventana');
      expect(alerta.className.split(' ')).toEqual(
        expect.arrayContaining(['max-h-[35dvh]', 'overflow-y-auto', 'shrink-0']),
      );
      expect(alerta.querySelector('[role="status"]')).toBeNull();
    });

    it('si otra persona se adelantó, lo explica con el motivo, conserva lo escrito y refresca la lista', async () => {
      await abrir(enEjecucion(), [
        cerrado(ID_REPORTE, ID_EQUIPO),
        cerrado('r2', 'ec2'),
        cerrado('r3', 'ec3'),
      ]);
      raiz().querySelector<HTMLButtonElement>('[data-firmar-orden]')!.click();
      await asentar(fixture);
      const persona = ventana()!.querySelector<HTMLSelectElement>('[data-quien-recibe]')!;
      persona.value = '';
      persona.dispatchEvent(new Event('change'));
      fixture.detectChanges();
      const nombre = ventana()!.querySelector<HTMLInputElement>('#recibe-nombre')!;
      nombre.value = 'Ana Pérez';
      nombre.dispatchEvent(new Event('input'));
      dibujar();
      ventana()!.querySelector<HTMLButtonElement>('[data-confirmar-firma]')!.click();
      await asentar(fixture);

      const peticion = http.expectOne({
        method: 'PATCH',
        url: `${urlReporte('r2')}/receipt-signature`,
      });
      // Los tres que enseña, en su orden: el servidor firma esos o ninguno (R2).
      expect(peticion.request.body.alcance).toBe('ORDEN');
      expect(peticion.request.body.idsReportes).toEqual(['r2', 'r3', ID_REPORTE]);
      expect(peticion.request.body.idsReportes).toContain('r2');
      peticion.flush(
        {
          code: 'ERR_SERVICE_REPORT_003',
          details: ['Faltan 1 reportes por cerrar en la orden: Balanza Kern PCB'],
        },
        { status: 409, statusText: 'Conflict' },
      );
      await asentar(fixture);

      // Otra persona sustituyó la balanza mientras tanto: su reporte vuelve a ser un borrador.
      const ahora = [
        cerrado(ID_REPORTE, ID_EQUIPO),
        reporte({ id: 'r2', idEquipoCliente: 'ec2', estado: 'BORRADOR' }),
        cerrado('r3', 'ec3'),
      ];
      const recargados = http.match(urlReportesDeOrden(ID_ORDEN));
      expect(recargados.length).toBeGreaterThan(0);
      recargados.forEach((p) => p.flush(ahora));
      await atenderRecarga(enEjecucion(), ahora);

      const alerta = ventana()!.querySelector('[role="alert"]')!;
      expect(alerta.textContent).toContain('otra persona cambió alguno de estos reportes');
      expect(alerta.querySelector('[data-motivo]')?.textContent).toContain(
        'Faltan 1 reportes por cerrar en la orden',
      );
      expect(ventana()!.querySelector<HTMLInputElement>('#recibe-nombre')!.value).toBe('Ana Pérez');
      // Con la respuesta ya llegada, la ventana vuelve a poder cerrarse.
      expect(ventana()!.querySelector('[data-cerrar]')?.getAttribute('aria-disabled')).toBeNull();
      // La lista y el botón de la orden ya dicen lo de ahora.
      expect(ventana()!.querySelectorAll('[data-reportes-a-firmar] li')).toHaveLength(2);
      expect(raiz().querySelector<HTMLButtonElement>('[data-firmar-orden]')!.disabled).toBe(true);
      // Y la ventana no ofrece repetir el mismo 409: ahora falta cerrar uno, y lo dice (R4).
      const confirmar = ventana()!.querySelector<HTMLButtonElement>('[data-confirmar-firma]')!;
      expect(confirmar.disabled).toBe(true);
      expect(confirmar.getAttribute('aria-describedby')).toBe('firma-falta-cerrar');
      expect(plano(ventana()!.querySelector('#firma-falta-cerrar'))).toBe(
        'Falta cerrar 1 reporte en esta orden: no se puede firmar hasta que se cierre.',
      );
    });

    it('mientras se firma, Escape, la equis y Cancelar no cierran la ventana (R6)', async () => {
      await abrir(enEjecucion(), [cerrado(ID_REPORTE, ID_EQUIPO), cerrado('r2', 'ec2', FIRMADO)]);
      fila(ID_EQUIPO).querySelector<HTMLButtonElement>('[data-firmar-reporte]')!.click();
      await asentar(fixture);
      dibujar();
      ventana()!.querySelector<HTMLButtonElement>('[data-confirmar-firma]')!.click();
      fixture.detectChanges();

      ventana()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      ventana()!.querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
      [...ventana()!.querySelectorAll('button')]
        .find((b) => b.textContent?.trim() === 'Cancelar')!
        .click();
      fixture.detectChanges();
      expect(ventana()).not.toBeNull();
      expect(ventana()!.querySelector('[data-cerrar]')?.getAttribute('aria-disabled')).toBe('true');
      expect(ventana()!.querySelector<HTMLButtonElement>('[data-confirmar-firma]')!.disabled).toBe(
        true,
      );
      // Y tampoco un tic después, con la petición ya enviada.
      await asentar(fixture);
      ventana()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      fixture.detectChanges();
      expect(ventana()).not.toBeNull();

      http
        .expectOne(`${urlReporte(ID_REPORTE)}/receipt-signature`)
        .flush([cerrado(ID_REPORTE, ID_EQUIPO, FIRMADO)]);
      await atenderRecarga(enEjecucion(), [
        cerrado(ID_REPORTE, ID_EQUIPO, FIRMADO),
        cerrado('r2', 'ec2', FIRMADO),
      ]);
      expect(ventana()).toBeNull();
    });

    it('lo escrito antes como quien recibe, igual en todos, arranca en «Otra persona» (R7)', async () => {
      const escrito = { nombre: 'Ana Pérez', cedula: '1000000000', cargo: 'Jefe de enfermería' };
      await abrir(enEjecucion(), [
        { ...cerrado(ID_REPORTE, ID_EQUIPO), recibe: escrito },
        cerrado('r2', 'ec2', FIRMADO),
        { ...cerrado('r3', 'ec3'), recibe: { ...escrito } },
      ]);
      area('Urgencias').querySelector<HTMLButtonElement>('[data-firmar-area]')!.click();
      await asentar(fixture);

      expect(ventana()!.querySelector<HTMLSelectElement>('[data-quien-recibe]')!.value).toBe('');
      expect(ventana()!.querySelector<HTMLInputElement>('#recibe-nombre')!.value).toBe('Ana Pérez');
      expect(ventana()!.querySelector<HTMLInputElement>('#recibe-cedula')!.value).toBe(
        '1000000000',
      );
      expect(ventana()!.querySelector<HTMLInputElement>('#recibe-cargo')!.value).toBe(
        'Jefe de enfermería',
      );
    });

    it('si lo escrito antes difiere entre los reportes, arranca en el supervisor de la orden (R7)', async () => {
      await abrir(enEjecucion(), [
        { ...cerrado(ID_REPORTE, ID_EQUIPO), recibe: { nombre: 'Ana Pérez' } },
        cerrado('r2', 'ec2', FIRMADO),
        { ...cerrado('r3', 'ec3'), recibe: { nombre: 'Otra' } },
      ]);
      area('Urgencias').querySelector<HTMLButtonElement>('[data-firmar-area]')!.click();
      await asentar(fixture);

      expect(ventana()!.querySelector<HTMLSelectElement>('[data-quien-recibe]')!.value).toBe('p2');
    });

    it('el grupo «Área no disponible» no ofrece firmar el área (R5)', async () => {
      // Un equipo que el listado no conoce: la ficha no sabe en qué área está.
      await abrir(enEjecucion({ equipos: [{ idEquipoCliente: 'ec9', idReporteServicio: 'r9' }] }), [
        cerrado('r9', 'ec9'),
      ]);

      const grupo = area('Área no disponible');
      expect(plano(grupo.querySelector('[data-firma-area]'))).toBe('1 por firmar');
      expect(grupo.querySelector('[data-firmar-area]')).toBeNull();
      // Se firma igual, por la orden o por el reporte.
      expect(raiz().querySelector('[data-firmar-orden]')).not.toBeNull();
      expect(grupo.querySelector('[data-firmar-reporte]')).not.toBeNull();
    });

    it('Escape cierra la ventana y el foco vuelve al botón que la abrió', async () => {
      await abrir(enEjecucion(), [cerrado(ID_REPORTE, ID_EQUIPO), cerrado('r2', 'ec2', FIRMADO)]);
      const boton = fila(ID_EQUIPO).querySelector<HTMLButtonElement>('[data-firmar-reporte]')!;
      boton.focus();
      boton.click();
      await asentar(fixture);

      ventana()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      fixture.detectChanges();

      expect(ventana()).toBeNull();
      expect(document.activeElement).toBe(boton);
    });

    it('una orden anulada no enseña ningún botón de firmar', async () => {
      await abrir(enEjecucion({ estadoActivo: false }), [
        cerrado(ID_REPORTE, ID_EQUIPO),
        cerrado('r2', 'ec2'),
        cerrado('r3', 'ec3'),
      ]);

      expect(
        raiz().querySelector('[data-firmar-orden], [data-firmar-area], [data-firmar-reporte]'),
      ).toBeNull();
    });

    it('sin report.write no se ofrece firmar, aunque se lea todo', async () => {
      TestBed.resetTestingModule();
      montar(TODAS.filter((a) => a !== 'report.write'));
      await abrir(enEjecucion(), [
        cerrado(ID_REPORTE, ID_EQUIPO),
        cerrado('r2', 'ec2'),
        cerrado('r3', 'ec3'),
      ]);

      expect(plano(franja()?.querySelector('[data-firmas-cuenta]'))).toBe(
        '0 de 3 reportes firmados',
      );
      expect(
        raiz().querySelector('[data-firmar-orden], [data-firmar-area], [data-firmar-reporte]'),
      ).toBeNull();
    });

    it('una orden sin empezar no tiene franja de firmas', async () => {
      await abrir(orden({ equipos: TRES }));

      expect(franja()).toBeNull();
    });
  });

  describe('La explicación junto a la lupa, según el estado (2026-12-03)', () => {
    const explicacion = () => raiz().querySelector('[data-explicacion]')?.textContent?.trim() ?? '';
    // La explicación va sobre los equipos: sin ninguno, la sección dice otra cosa.
    const CON_UN_EQUIPO = [{ idEquipoCliente: ID_EQUIPO, idReporteServicio: ID_REPORTE }];

    it('en ejecución dice que cada reporte se continúa y se cierra', async () => {
      await abrir(orden({ estadoEjecucion: 'EN_EJECUCION', equipos: CON_UN_EQUIPO }));

      expect(explicacion()).toContain('pulse «Continuar» para llenarlo');
    });

    it('ejecutada dice que sus reportes están cerrados y cómo se corrige uno', async () => {
      await abrir(orden({ estadoEjecucion: 'EJECUTADA', equipos: CON_UN_EQUIPO }));

      expect(explicacion()).toContain('sus reportes, cerrados');
      expect(explicacion()).toContain('sustitúyalo');
    });

    it('anulada dice que sus reportes abiertos ya no se llenan', async () => {
      await abrir(
        orden({ estadoEjecucion: 'EN_EJECUCION', estadoActivo: false, equipos: CON_UN_EQUIPO }),
      );

      expect(explicacion()).toContain('La orden está anulada');
    });

    it('anulada bloquea el reporte abierto: sin color y diciendo «Anulado»', async () => {
      await abrir(
        orden({ estadoEjecucion: 'EN_EJECUCION', estadoActivo: false, equipos: CON_UN_EQUIPO }),
        [reporte({ idEquipoCliente: ID_EQUIPO, estado: 'BORRADOR' })],
      );

      const fila = raiz().querySelector(`[data-equipo="${ID_EQUIPO}"]`)!;
      const anulado = fila.querySelector<HTMLButtonElement>('[data-anulado]')!;
      expect(anulado.textContent?.trim()).toBe('Anulado');
      expect(anulado.disabled).toBe(true);
      expect(anulado.classList).not.toContain('boton-primario');
      expect(fila.querySelector('a')).toBeNull();
      expect(fila.querySelector('[data-continuar]')).toBeNull();
    });

    it('anulada no ofrece ejecutarla, ni dice qué falta para hacerlo, ni cambiar de ingeniero', async () => {
      await abrir(
        orden({
          estadoEjecucion: 'EN_EJECUCION',
          estadoActivo: false,
          idIngeniero: ID_INGENIERO,
          equipos: CON_UN_EQUIPO,
        }),
        [reporte({ idEquipoCliente: ID_EQUIPO, estado: 'BORRADOR' })],
      );

      expect(texto()).not.toContain('Marcar como ejecutada');
      expect(texto()).not.toContain('Para darla por ejecutada');
      expect(texto()).not.toContain('Cambiar de ingeniero');
    });

    it('anulada, el reporte cerrado se sigue pudiendo ver', async () => {
      await abrir(
        orden({ estadoEjecucion: 'EN_EJECUCION', estadoActivo: false, equipos: CON_UN_EQUIPO }),
        [reporte({ idEquipoCliente: ID_EQUIPO, estado: 'FINALIZADO' })],
      );

      const fila = raiz().querySelector(`[data-equipo="${ID_EQUIPO}"]`)!;
      expect(fila.querySelector('a')?.textContent?.trim()).toBe('Ver');
      expect(fila.querySelector('[data-anulado]')).toBeNull();
    });
  });

  describe('El buscador de equipos de la orden (2026-12-03)', () => {
    const conDosEquipos = () =>
      orden({
        equipos: [
          { idEquipoCliente: ID_EQUIPO, idReporteServicio: ID_REPORTE },
          { idEquipoCliente: 'ec2', idReporteServicio: 'r2' },
        ],
      });

    const areas = () => [...raiz().querySelectorAll('h3')].map((h) => h.textContent?.trim());
    const equipos = () =>
      [...raiz().querySelectorAll('[data-equipo]')].map((e) => e.getAttribute('data-equipo'));

    const lupa = () => raiz().querySelector<HTMLButtonElement>('[data-lupa]')!;

    function buscar(textoBuscado: string): void {
      if (!raiz().querySelector('#buscarEnLaOrden')) {
        lupa().click();
        fixture.detectChanges();
      }

      const campo = raiz().querySelector<HTMLInputElement>('#buscarEnLaOrden')!;
      campo.value = textoBuscado;
      campo.dispatchEvent(new Event('input'));
      fixture.detectChanges();
    }

    it('por el nombre del área enseña el área entera, sin distinguir tildes ni mayúsculas', async () => {
      await abrir(conDosEquipos());
      buscar('URGÉNCIAS');

      expect(areas()).toEqual(['Urgencias']);
      expect(equipos()).toEqual([ID_EQUIPO]);
    });

    it('encuentra un equipo por su tipo, su marca, su serie o su hoja de vida', async () => {
      await abrir(conDosEquipos());

      for (const [buscado, esperado] of [
        ['balanza', 'ec2'],
        ['mindray', ID_EQUIPO],
        ['sn-0002', 'ec2'],
        ['hv-hce-0001', ID_EQUIPO],
      ]) {
        buscar(buscado);
        expect(equipos()).toEqual([esperado]);
      }
    });

    it('borrar lo buscado devuelve todo, y el avance sigue siendo de la orden entera', async () => {
      await abrir(conDosEquipos());
      buscar('kern');

      expect(areas()).toEqual(['Laboratorio']);
      expect(texto()).toContain('0 de 2 con reporte cerrado');

      buscar('');

      expect(areas()).toEqual(['Laboratorio', 'Urgencias']);
    });

    it('el buscador está plegado tras la lupa, y desplegarlo pone el cursor en él', async () => {
      await abrir(conDosEquipos());

      expect(raiz().querySelector('#buscarEnLaOrden')).toBeNull();
      expect(lupa().getAttribute('aria-expanded')).toBe('false');

      lupa().click();
      fixture.detectChanges();
      await asentar(fixture);

      expect(lupa().getAttribute('aria-expanded')).toBe('true');
      expect(document.activeElement).toBe(raiz().querySelector('#buscarEnLaOrden'));
    });

    it('la lupa va a la derecha de la explicación de los reportes', async () => {
      await abrir(conDosEquipos());

      expect(lupa().parentElement?.textContent).toContain('Los reportes se llenan cuando');
    });

    it('cerrar el buscador borra lo buscado y vuelve a enseñarlo todo', async () => {
      await abrir(conDosEquipos());
      buscar('kern');

      expect(areas()).toEqual(['Laboratorio']);

      lupa().click();
      fixture.detectChanges();

      expect(raiz().querySelector('#buscarEnLaOrden')).toBeNull();
      expect(areas()).toEqual(['Laboratorio', 'Urgencias']);
    });

    it('si nada coincide lo dice', async () => {
      await abrir(conDosEquipos());
      buscar('desfibrilador');

      expect(equipos()).toEqual([]);
      expect(texto()).toContain('Ningún área ni equipo de esta orden coincide con «desfibrilador»');
    });
  });

  describe('Los informes de la orden en un ZIP (2026-10-31)', () => {
    const DOS = [
      { idEquipoCliente: ID_EQUIPO, idReporteServicio: ID_REPORTE },
      { idEquipoCliente: 'ec2', idReporteServicio: 'r2' },
    ];
    const URL_ZIP = `${API}/reports/archive?idOrdenTrabajo=${ID_ORDEN}`;
    const boton = () => raiz().querySelector<HTMLButtonElement>('[data-descargar-informes]');
    const cerrado = (id: string, idEquipoCliente: string) =>
      reporte({ id, idEquipoCliente, estado: 'FINALIZADO', resultado: 'OPERATIVO' });

    it('con algún reporte en borrador no se ofrece', async () => {
      await abrir(orden({ estadoEjecucion: 'EN_EJECUCION', equipos: DOS }), [
        cerrado(ID_REPORTE, ID_EQUIPO),
        reporte({ id: 'r2', idEquipoCliente: 'ec2', estado: 'BORRADOR' }),
      ]);

      expect(boton()).toBeNull();
    });

    it('una orden sin equipos no tiene informes que descargar', async () => {
      await abrir(orden({ estadoEjecucion: 'EN_EJECUCION', equipos: [] }));

      expect(boton()).toBeNull();
    });

    it('con todos cerrados se ofrece aunque no se pueda escribir, y guarda el ZIP con el nombre del servidor', async () => {
      TestBed.resetTestingModule();
      montar(['work-order.read', 'report.read']);
      const { createObjectURL, revokeObjectURL } = globalThis.URL; // URL es aquí la de la orden
      const guardados: { href: string; download: string }[] = [];
      const click = HTMLAnchorElement.prototype.click;
      globalThis.URL.createObjectURL = () => 'blob:prueba/1';
      globalThis.URL.revokeObjectURL = () => undefined;
      HTMLAnchorElement.prototype.click = function (this: HTMLAnchorElement) {
        guardados.push({ href: this.href, download: this.download });
      };
      try {
        await abrir(orden({ estadoEjecucion: 'EN_EJECUCION', equipos: DOS }), [
          cerrado(ID_REPORTE, ID_EQUIPO),
          cerrado('r2', 'ec2'),
        ]);

        boton()!.click();
        await asentar(fixture);
        expect(boton()!.textContent).toContain('Preparando los informes');
        http.expectOne(URL_ZIP).flush(new Blob(['PK'], { type: 'application/zip' }), {
          headers: { 'Content-Disposition': 'attachment; filename="informes-orden-ABC123.zip"' },
        });
        await asentar(fixture);

        expect(guardados).toEqual([
          { href: 'blob:prueba/1', download: 'informes-orden-ABC123.zip' },
        ]);
      } finally {
        globalThis.URL.createObjectURL = createObjectURL;
        globalThis.URL.revokeObjectURL = revokeObjectURL;
        HTMLAnchorElement.prototype.click = click;
      }
    });

    it('el resumen y el cronograma no tienen botón propio: van dentro del ZIP', async () => {
      await abrir(orden({ estadoEjecucion: 'EJECUTADA', equipos: DOS }), [
        cerrado(ID_REPORTE, ID_EQUIPO),
        cerrado('r2', 'ec2'),
      ]);

      expect(boton()).not.toBeNull();
      const textos = [...raiz().querySelectorAll('button')].map((b) => b.textContent?.trim());
      expect(textos.filter((t) => t?.startsWith('Descargar'))).toEqual([
        'Descargar informes (ZIP)',
      ]);
    });

    it('si el conversor no responde, lo dice con el mensaje del catálogo', async () => {
      await abrir(orden({ estadoEjecucion: 'EJECUTADA', equipos: DOS }), [
        cerrado(ID_REPORTE, ID_EQUIPO),
        cerrado('r2', 'ec2'),
      ]);

      boton()!.click();
      await asentar(fixture);
      http.expectOne(URL_ZIP).flush(
        new Blob([JSON.stringify({ code: 'ERR_SERVICE_REPORT_010', message: 'x', details: [] })], {
          type: 'application/json',
        }),
        { status: 503, statusText: 'Service Unavailable' },
      );
      await asentar(fixture);

      expect(raiz().querySelector('[role="alert"]')?.textContent).toContain(
        'No se pudo generar el PDF del informe',
      );
    });
  });

  describe('Los patrones de la visita (V60)', () => {
    it('salen con equipment.read, que es lo que los nombra, y sin ella no', async () => {
      await abrir();
      expect(raiz().querySelector('[data-patrones-visita]')).toBeNull();

      TestBed.resetTestingModule();
      montar([...TODAS, 'equipment.read']);
      await abrir();
      http.match(() => true).forEach((p) => p.flush([]));
      await asentar(fixture);

      expect(raiz().querySelector('[data-patrones-visita]')).not.toBeNull();
      expect(texto()).toContain('Elegir patrones');
    });
  });

  describe('«Elegir patrones» se abre en una ventana sobre la ficha (2026-12-14)', () => {
    const ventana = () => raiz().querySelector<HTMLElement>('[data-patrones-de-la-orden]');
    const botonElegir = () =>
      raiz().querySelector<HTMLButtonElement>('button[data-elegir-patrones]');

    /** Con equipment.read, que es lo que pinta el resumen de los patrones. */
    async function abrirConPatrones(datos: object = orden()): Promise<void> {
      TestBed.resetTestingModule();
      montar([...TODAS, 'equipment.read']);
      await abrir(datos);
      http.match(() => true).forEach((p) => p.flush([]));
      await asentar(fixture);
    }

    /** Lo que pide lo de dentro de la ventana —la orden, sus patrones y el catálogo—, respondido. */
    async function responderALaVentana(datos: object = orden()): Promise<void> {
      for (let vuelta = 0; vuelta < 3; vuelta++) {
        http.match(URL).forEach((p) => p.flush(datos));
        http.match(() => true).forEach((p) => p.flush([]));
        await asentar(fixture);
      }
    }

    async function abrirLaVentana(datos: object = orden()): Promise<HTMLButtonElement> {
      const boton = botonElegir()!;
      boton.focus();
      boton.click();
      fixture.detectChanges();
      await responderALaVentana(datos);
      return boton;
    }

    it('el botón abre la ventana, que dice de qué orden, cliente y sede son los patrones', async () => {
      await abrirConPatrones();

      expect(ventana()).toBeNull();
      await abrirLaVentana();

      expect(ventana()).not.toBeNull();
      expect(ventana()!.getAttribute('role')).toBe('dialog');
      expect(ventana()!.getAttribute('aria-modal')).toBe('true');
      expect(ventana()!.querySelector('[data-de-la-orden]')?.textContent?.trim()).toMatch(
        /^Orden N\.º 4F2A9C · .+ · .+$/,
      );
      expect(ventana()!.querySelector('h2')?.textContent?.trim()).toBe('Patrones de la orden');
      expect(ventana()!.querySelector('h1')).toBeNull();
      expect(TestBed.inject(Router).url).not.toContain('/patrones');
    });

    it('al abrirse el foco va a la equis, y no sale de la ventana con Tab', async () => {
      await abrirConPatrones();
      await abrirLaVentana();

      expect(document.activeElement).toBe(ventana()!.querySelector('[data-cerrar]'));
      // cdkTrapFocus rodea la ventana con sus dos anclas, que devuelven el foco dentro.
      expect(ventana()!.previousElementSibling?.classList).toContain('cdk-focus-trap-anchor');
      expect(ventana()!.nextElementSibling?.classList).toContain('cdk-focus-trap-anchor');
    });

    it('la equis la cierra y el foco vuelve al botón que la abrió', async () => {
      await abrirConPatrones();
      const boton = await abrirLaVentana();

      ventana()!.querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
      fixture.detectChanges();

      expect(ventana()).toBeNull();
      expect(document.activeElement).toBe(boton);
    });

    it('Escape también la cierra, y el foco vuelve al botón', async () => {
      await abrirConPatrones();
      const boton = await abrirLaVentana();

      ventana()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      fixture.detectChanges();

      expect(ventana()).toBeNull();
      expect(document.activeElement).toBe(boton);
    });

    it('«Cerrar» al pie también la cierra, y el foco vuelve al botón', async () => {
      await abrirConPatrones();
      const boton = await abrirLaVentana();

      ventana()!.querySelector<HTMLButtonElement>('[data-cerrar-ventana]')!.click();
      fixture.detectChanges();

      expect(ventana()).toBeNull();
      expect(document.activeElement).toBe(boton);
    });

    it('si la orden se ejecuta con la ventana abierta y el botón desaparece, el foco va al título de la ficha', async () => {
      await abrirConPatrones();
      const boton = await abrirLaVentana(orden({ estadoEjecucion: 'EJECUTADA' }));
      http
        .match(`${URL}/approval`)
        .forEach((p) => p.flush(null, { status: 204, statusText: 'No Content' }));
      await asentar(fixture);

      expect(boton.isConnected).toBe(false);
      expect(botonElegir()).toBeNull();

      ventana()!.querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
      fixture.detectChanges();

      const titulo = raiz().querySelector('h1')!;
      expect(ventana()).toBeNull();
      expect(titulo.getAttribute('tabindex')).toBe('-1');
      expect(document.activeElement).toBe(titulo);
      expect(document.activeElement).not.toBe(document.body);
    });

    it('si al abrirla nadie tenía el foco, al cerrarla va al título de la ficha', async () => {
      await abrirConPatrones();
      (document.activeElement as HTMLElement | null)?.blur();
      // Sin enfocarlo antes: Safari y Firefox en macOS no enfocan un botón al pulsarlo.
      botonElegir()!.click();
      fixture.detectChanges();
      await responderALaVentana();

      ventana()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      fixture.detectChanges();

      expect(ventana()).toBeNull();
      expect(document.activeElement).toBe(raiz().querySelector('h1'));
    });

    it('mide lo que su contenido, con lo desplazable sobre papel y el pie al fondo (2026-12-14)', async () => {
      await abrirConPatrones();
      await abrirLaVentana();

      const clases = ventana()!.className.split(' ');
      expect(clases).toEqual(expect.arrayContaining(['max-h-full', 'self-start', 'max-md:h-full']));
      expect(clases).not.toContain('h-full');

      // Lo que se desplaza es el cuerpo de la página, sobre papel; el pie de tinta queda fuera, debajo, y
      // la cadena de flex-col con flex-1 y min-h-0 lo lleva al fondo (2026-12-18).
      const desplazable = ventana()!.querySelector<HTMLElement>('[data-desplazable]')!;
      expect(desplazable.className.split(' ')).toEqual(
        expect.arrayContaining(['overflow-y-auto', 'min-h-0', 'flex-1']),
      );
      expect(desplazable.closest('.bg-paper')).not.toBeNull();
      const pie = ventana()!.querySelector<HTMLElement>('[data-cerrar-ventana]')!.parentElement!;
      expect(pie.classList).toContain('pie-de-ventana');
      expect(pie.parentElement).toBe(desplazable.parentElement);
      esperarPieAlFondo(pie);
    });

    it('es más ancha en una orden de calibración, por sus bloques', async () => {
      await abrirConPatrones();
      await abrirLaVentana();

      expect(ventana()!.className).toContain('max-w-[52rem]');
      expect(ventana()!.className).not.toContain('max-w-[68rem]');

      const calibracion = orden({ tipoServicio: 'CALIBRACION' });
      await abrirConPatrones(calibracion);
      await abrirLaVentana(calibracion);

      expect(ventana()!.className).toContain('max-w-[68rem]');
      expect(ventana()!.className).not.toContain('max-w-[52rem]');
    });

    it('sin work-order.write no hay botón', async () => {
      TestBed.resetTestingModule();
      montar(['work-order.read', 'person.read', 'equipment.read']);
      await abrir();
      http.match(() => true).forEach((p) => p.flush([]));
      await asentar(fixture);

      expect(raiz().querySelector('[data-patrones-visita]')).not.toBeNull();
      expect(botonElegir()).toBeNull();
    });

    it('con la orden ejecutada no hay botón', async () => {
      await abrirConPatrones(orden({ estadoEjecucion: 'EJECUTADA' }));

      expect(raiz().querySelector('[data-patrones-visita]')).not.toBeNull();
      expect(botonElegir()).toBeNull();
    });
  });

  /**
   * Bordes de la ventana de «Elegir patrones» que la prueba del constructor no recorre (QA, 2026-12-14):
   * guardar dentro y ver el resumen de la ficha al cerrar, cerrarla mientras carga o con un error, y las
   * dos ventanas de la ficha devolviendo el foco cada una a su botón, ahora que comparten el ayudante.
   */
  describe('La ventana de «Elegir patrones», de punta a punta', () => {
    const URL_PATRONES_DE_LA_ORDEN = `${URL}/reference-standards`;
    const URL_CATALOGO_DEL_TIPO = `${URL_TIPOS}/${ID_TIPO}/reference-standards`;
    const URL_ASIGNAR = `${URL}/equipment-types/${ID_TIPO}/reference-standards`;
    const PESAS = `${PATRONES[0].nombre} · serie ${PATRONES[0].serie}`;

    const ventana = () => raiz().querySelector<HTMLElement>('[data-patrones-de-la-orden]');
    const botonElegir = () =>
      raiz().querySelector<HTMLButtonElement>('button[data-elegir-patrones]');
    const resumen = () => raiz().querySelector<HTMLElement>('[data-patrones-visita]')!;
    const resumenDelTipo = () =>
      (resumen().querySelector(`[data-tipo="${ID_TIPO}"] dd`)?.textContent ?? '')
        .replace(/\s+/g, ' ')
        .trim();

    /** Responde por dirección; lo que no está en la tabla, con una lista vacía. */
    async function responder(tabla: Readonly<Record<string, object>>): Promise<void> {
      for (let vuelta = 0; vuelta < 4; vuelta++) {
        http.match(() => true).forEach((p) => p.flush(tabla[p.request.url] ?? []));
        await asentar(fixture);
      }
    }

    /** La orden con un tensiómetro sin patrones elegidos, con el resumen pintado. */
    function tabla(elegidos: string[] = []): Record<string, object> {
      return {
        [URL]: orden(),
        [URL_PATRONES_DE_LA_ORDEN]: [{ idTipoEquipo: ID_TIPO, patrones: elegidos }],
        [URL_TIPOS]: TIPOS,
        [URL_PATRONES]: PATRONES,
        [URL_CATALOGO_DEL_TIPO]: [{ idVerificacion: 'v1', patrones: [ID_PATRON] }],
      };
    }

    async function abrirLaFicha(): Promise<void> {
      TestBed.resetTestingModule();
      montar([...TODAS, 'equipment.read']);
      await abrir();
      await responder(tabla());
    }

    async function pulsarYResponder(boton: HTMLButtonElement, datos = tabla()): Promise<void> {
      boton.focus();
      boton.click();
      fixture.detectChanges();
      await responder(datos);
    }

    it('guardar un tipo no cierra la ventana, y al cerrarla el resumen de la ficha ya dice lo guardado', async () => {
      await abrirLaFicha();
      expect(resumenDelTipo()).toBe('Ninguno elegido');

      const boton = botonElegir()!;
      await pulsarYResponder(boton);
      const casilla = ventana()!.querySelector<HTMLInputElement>(
        `li[data-patron="${ID_PATRON}"] input[type=checkbox]`,
      )!;
      casilla.click();
      await asentar(fixture);
      const guardar = [...ventana()!.querySelectorAll('button')].find((b) =>
        b.textContent?.includes('Guardar'),
      )!;
      guardar.click();
      await asentar(fixture);

      const peticion = http.expectOne({ method: 'PATCH', url: URL_ASIGNAR });
      expect(peticion.request.body).toEqual({ patrones: [ID_PATRON] });
      peticion.flush({ idTipoEquipo: ID_TIPO, patrones: [ID_PATRON] });
      await asentar(fixture);
      // Lo que la invalidación vuelve a pedir, con lo que el servidor ya tiene guardado.
      await responder(tabla([ID_PATRON]));

      expect(ventana()).not.toBeNull();

      ventana()!.querySelector<HTMLButtonElement>('[data-cerrar-ventana]')!.click();
      fixture.detectChanges();
      await asentar(fixture);

      expect(ventana()).toBeNull();
      expect(resumenDelTipo()).toBe(PESAS);
      expect(document.activeElement).toBe(boton);
    });

    it('mientras carga se puede cerrar desde el pie, y el foco vuelve al botón', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'equipment.read']);
      await abrir();
      // El resumen sigue pidiendo sus patrones: la ventana, que lee la misma consulta, está cargando.
      const boton = botonElegir()!;
      boton.focus();
      boton.click();
      await asentar(fixture);

      expect(ventana()!.querySelector('[role=status]')?.textContent).toContain('Cargando patrones');
      ventana()!.querySelector<HTMLButtonElement>('[data-cerrar-ventana]')!.click();
      fixture.detectChanges();

      expect(ventana()).toBeNull();
      expect(document.activeElement).toBe(boton);
      await responder(tabla());
    });

    it('si no se pudieron leer los patrones, la ventana lo dice y se puede cerrar desde el pie', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'equipment.read']);
      await abrir();
      http
        .match(URL_PATRONES_DE_LA_ORDEN)
        .forEach((p) => p.flush(null, { status: 500, statusText: 'Server Error' }));
      await responder(tabla());

      // Al montarse, la ventana vuelve a pedir la consulta que falló, y vuelve a fallar.
      const boton = botonElegir()!;
      boton.focus();
      boton.click();
      await asentar(fixture);
      http
        .match(URL_PATRONES_DE_LA_ORDEN)
        .forEach((p) => p.flush(null, { status: 500, statusText: 'Server Error' }));
      await responder(tabla());

      expect(ventana()!.querySelector('[role=alert]')).not.toBeNull();
      ventana()!.querySelector<HTMLButtonElement>('[data-cerrar-ventana]')!.click();
      fixture.detectChanges();

      expect(ventana()).toBeNull();
      expect(document.activeElement).toBe(boton);
    });

    it('«Añadir equipos» y después «Elegir patrones»: cada ventana devuelve el foco a su propio botón', async () => {
      await abrirLaFicha();
      const anadir = raiz().querySelector<HTMLButtonElement>('[data-anadir-equipos]')!;
      const elegir = botonElegir()!;

      await pulsarYResponder(anadir);
      const equipos = raiz().querySelector<HTMLElement>('[data-agregar-equipos]')!;
      equipos.querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
      fixture.detectChanges();
      expect(raiz().querySelector('[data-agregar-equipos]')).toBeNull();
      expect(document.activeElement).toBe(anadir);

      await pulsarYResponder(elegir);
      ventana()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      fixture.detectChanges();
      expect(ventana()).toBeNull();
      expect(document.activeElement).toBe(elegir);

      // Y al revés, para que ninguna de las dos se quede con el botón de la otra.
      await pulsarYResponder(anadir);
      raiz()
        .querySelector<HTMLElement>('[data-agregar-equipos]')!
        .querySelector<HTMLButtonElement>('[data-cerrar]')!
        .click();
      fixture.detectChanges();
      expect(document.activeElement).toBe(anadir);
    });

    it('la ventana es modal y su título es el que la nombra', async () => {
      await abrirLaFicha();
      await pulsarYResponder(botonElegir()!);

      const titulo = document.getElementById(ventana()!.getAttribute('aria-labelledby')!);
      expect(titulo).not.toBeNull();
      expect(ventana()!.contains(titulo)).toBe(true);
      expect(titulo!.tagName).toBe('H2');
      expect(titulo!.textContent?.trim()).toBe('Patrones de la orden');
    });

    it('Escape desde una casilla de un bloque cierra la ventana una sola vez', async () => {
      await abrirLaFicha();
      const boton = botonElegir()!;
      await pulsarYResponder(boton);
      let cierres = 0;
      fixture.debugElement
        .query(By.directive(VentanaPatronesDeLaOrden))
        .componentInstance.cerrar.subscribe(() => cierres++);

      const casilla = ventana()!.querySelector<HTMLInputElement>(
        `li[data-patron="${ID_PATRON}"] input[type=checkbox]`,
      )!;
      casilla.focus();
      casilla.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      fixture.detectChanges();

      expect(cierres).toBe(1);
      expect(ventana()).toBeNull();
      expect(document.activeElement).toBe(boton);
    });

    it('«Añadir equipos» también devuelve el foco al título si al abrirla nadie lo tenía (C1)', async () => {
      await abrirLaFicha();
      (document.activeElement as HTMLElement | null)?.blur();
      // Sin enfocarlo antes: Safari y Firefox en macOS no enfocan un botón al pulsarlo.
      raiz().querySelector<HTMLButtonElement>('[data-anadir-equipos]')!.click();
      fixture.detectChanges();
      await responder(tabla());

      raiz()
        .querySelector<HTMLElement>('[data-agregar-equipos]')!
        .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      fixture.detectChanges();

      expect(raiz().querySelector('[data-agregar-equipos]')).toBeNull();
      expect(document.activeElement).toBe(raiz().querySelector('h1'));
    });

    it('bajo la cabecera, una columna flexible que llega al fondo; lo que se desplaza, junto al pie (C3)', async () => {
      await abrirLaFicha();
      await pulsarYResponder(botonElegir()!);

      // Desde el 2026-12-18 lo que se desplaza es el cuerpo de la página, no la columna de la ventana:
      // el pie queda fuera y la barra de desplazamiento no corre a su lado.
      const columna = ventana()!.lastElementChild!;
      expect(columna.className.split(' ')).toEqual(
        expect.arrayContaining(['flex', 'flex-col', 'flex-1', 'min-h-0']),
      );
      expect(columna.classList).not.toContain('overflow-y-auto');
      expect(columna.querySelector('[data-desplazable]')!.classList).toContain('overflow-y-auto');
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

  describe('Una orden ejecutada se lee de su documento (V49)', () => {
    /** Con nombres distintos de los vivos: si la ficha leyera en vivo, la prueba lo vería. */
    function documento(cambios: object = {}) {
      return {
        version: 1,
        numero: '4F2A9C',
        tipoServicio: 'PREVENTIVO',
        garantia: false,
        periodicidad: 'TRIMESTRAL',
        fechaMantenimiento: '2026-10-15',
        fechaEjecucion: '2026-10-20',
        cliente: { nombre: 'Clínica del día', documento: '900' },
        sede: { nombre: 'Sede del día', direccion: 'Calle 1 # 2 - 3', ciudad: 'Bogotá' },
        ingeniero: 'Ingeniera del día',
        equipos: [
          {
            id: ID_EQUIPO,
            area: 'Área de entonces',
            tipo: 'Monitor',
            marca: 'Mindray',
            modelo: 'iMEC 10',
            serie: 'SN-0001',
            numeroHojaVida: 'HV-HCE-0001',
            numeroReporte: 'AAA111',
          },
        ],
        ...cambios,
      };
    }

    function ejecutada(cambios: object = {}, tardio = false) {
      return {
        ...orden({
          estadoEjecucion: 'EJECUTADA',
          idIngeniero: ID_INGENIERO,
          equipos: [{ idEquipoCliente: ID_EQUIPO, idReporteServicio: ID_REPORTE }],
        }),
        documento: documento(cambios),
        documentoTardio: tardio,
      };
    }

    it('cliente, sede, ingeniero y el área de cada equipo son los del día en que se ejecutó', async () => {
      await abrir(ejecutada(), [
        reporte({ idEquipoCliente: ID_EQUIPO, estado: 'FINALIZADO', numero: 'AAA111' }),
      ]);

      expect(texto()).toContain('Clínica del día — Sede del día');
      expect(texto()).toContain('Ingeniera del día');
      const grupo = raiz().querySelector('[aria-label="Área de entonces"]');
      expect(grupo?.textContent).toContain('Monitor Mindray iMEC 10');
      // El área viva del listado de equipos es «Urgencias»: no se usa.
      expect(raiz().querySelector('[aria-label="Urgencias"]')).toBeNull();
      expect(raiz().querySelector('[data-congelada]')?.textContent).toContain(
        'Congelada al ejecutarse',
      );
      expect(texto()).not.toContain('se sustituyó');
    });

    it('áreas y equipos van en orden alfabético, aunque el documento los traiga en otro', async () => {
      // 2026-11-20, pedido por el usuario. El documento llega ordenado por hoja de vida; la ficha los
      // lee por lo que son, sin que la tilde mande «Área de partos» al final.
      const equipo = (id: string, area: string, tipo: string, serie: string) => ({
        id,
        area,
        tipo,
        marca: 'Kern',
        modelo: 'PCB',
        serie,
        numeroHojaVida: `HV-${id}`,
      });
      await abrir(
        ejecutada({
          equipos: [
            equipo('e1', 'Urgencias', 'Tensiómetro', 'S1'),
            equipo('e2', 'Urgencias', 'báscula', 'S2'),
            equipo('e3', 'Área de partos', 'Monitor', 'S3'),
            equipo('e4', 'Urgencias', 'Báscula', 'S0'),
          ],
        }),
      );

      expect([...raiz().querySelectorAll('h3')].map((h) => h.textContent?.trim())).toEqual([
        'Área de partos',
        'Urgencias',
      ]);
      expect(
        [...raiz().querySelectorAll('[aria-label="Urgencias"] [data-equipo]')].map((e) =>
          e.getAttribute('data-equipo'),
        ),
        // Las dos básculas empatan -la mayúscula no cuenta- y las desempata su hoja de vida.
      ).toEqual(['e2', 'e4', 'e1']);
    });

    it('si su reporte se sustituyó después, lo dice y enlaza al vigente', async () => {
      await abrir(ejecutada(), [
        reporte({ idEquipoCliente: ID_EQUIPO, estado: 'BORRADOR', numero: 'BBB222' }),
      ]);

      const fila = raiz().querySelector(`[data-equipo="${ID_EQUIPO}"]`)!;
      expect(fila.textContent).toContain('Su reporte se sustituyó después de ejecutarla');
      expect(fila.querySelector('a')?.getAttribute('href')).toBe(`/reportes/${ID_REPORTE}`);
    });

    it('una congelada después lo dice, para que nadie la lea como la del día', async () => {
      await abrir(ejecutada({ fechaEjecucion: null }, true), [
        reporte({ idEquipoCliente: ID_EQUIPO, estado: 'FINALIZADO', numero: 'AAA111' }),
      ]);

      expect(raiz().querySelector('[data-congelada]')?.textContent).toContain(
        'Congelada después de ejecutarse',
      );
    });

    it('una orden sin ejecutar no dice que esté congelada', async () => {
      await abrir(orden({ estadoEjecucion: 'EN_EJECUCION' }));

      expect(raiz().querySelector('[data-congelada]')).toBeNull();
    });
  });
});

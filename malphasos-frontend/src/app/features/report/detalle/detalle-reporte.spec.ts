import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar, responderA } from '../../../../testing/pantalla';
import {
  CLIENTES,
  EQUIPOS,
  ID_INGENIERO,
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
  // El catalogo llama EQUIPOS a los del catalogo y ordenes.ts a las unidades del cliente: son dos cosas
  // distintas con el mismo nombre, que es la ambiguedad del dominio anotada en el wiki. Se renombran
  // aqui para que la prueba no la herede.
  EQUIPOS as EQUIPOS_DE_CATALOGO,
  MODELOS,
  TIPOS,
  URL_EQUIPOS as URL_EQUIPOS_DE_CATALOGO,
  URL_MODELOS,
  URL_PATRONES,
  PATRONES,
  ID_PATRON,
  URL_TIPOS,
} from '../../../../testing/catalogo';
import {
  ID_REPORTE,
  INGRESO,
  reporte,
  reporteCerrable,
  urlCerrarReporte,
  urlReporte,
} from '../../../../testing/reportes';
import { ReporteApi } from '../reporte-api';
import { DetalleReporte } from './detalle-reporte';

const TODAS = [
  'report.read',
  'report.write',
  'equipment.read',
  // Lo que RF-11 autocompleta se consulta de verdad, asi que la pantalla necesita leer esos modulos.
  'work-order.read',
  'client.read',
  'person.read',
];

@Component({ selector: 'app-orden-falsa', template: '' })
class OrdenFalsa {}

/**
 * La orden en la que se escribe un reporte: empezada. Desde V50 el borrador nace al añadir el equipo,
 * aunque la orden no haya empezado, y no se escribe hasta que empiece.
 */
const EMPEZADA = orden({ estadoEjecucion: 'EN_EJECUCION' });

describe('Ficha de un reporte de servicio', () => {
  let fixture: ComponentFixture<DetalleReporte>;
  let http: HttpTestingController;

  /**
   * Los tipos que responde el catálogo. Por defecto el del equipo no se verifica: desde el 2026-12-06 el
   * panel cuenta la verificación metrológica, y las pruebas de las demás reglas no hablan de lecturas.
   * Las de la verificación ponen el tipo que sí se verifica.
   */
  const TIPOS_SIN_VERIFICACION = TIPOS.map((tipo) => ({ ...tipo, verificaciones: [] }));
  let tiposServidos: object = TIPOS_SIN_VERIFICACION;

  function montar(autoridades: readonly string[] = TODAS): void {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades }),
        provideRouter([
          { path: 'ordenes/:id', component: OrdenFalsa },
          { path: 'ordenes', component: OrdenFalsa },
        ]),
      ],
    });
    fixture = TestBed.createComponent(DetalleReporte);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('id', ID_REPORTE);
  }

  /**
   * Se monta antes de cada prueba, y el caso «sin autoridad» rehace el TestBed.
   *
   * <p>Montar dentro de la prueba en vez de aquí no funciona, y conviene saber por qué: el entorno de
   * pruebas de Angular reinicia el TestBed en un {@code beforeEach} propio, de modo que la primera
   * prueba monta bien y la segunda encuentra el módulo ya instanciado. Para cambiar de autoridades hay
   * que reiniciarlo a mano, que es lo que hace la prueba de abajo.
   */
  beforeEach(() => {
    tiposServidos = TIPOS_SIN_VERIFICACION;
    montar();
  });

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';
  const campo = (id: string) => raiz().querySelector<HTMLTextAreaElement>(`#${id}`)!;
  /** Las tres opciones del resultado: desde el 2026-10-10 son radios y no un desplegable. */
  const opcionesDeResultado = () =>
    [...raiz().querySelectorAll<HTMLInputElement>('input[type="radio"][name="resultado"]')];
  const resultadoElegido = () => opcionesDeResultado().find((opcion) => opcion.checked)?.value;

  /**
   * Abre la ficha y responde a sus cinco consultas.
   *
   * <p>Son cinco porque la tabla de verificación tiene que averiguar cómo se verifica el equipo, y eso
   * son cuatro eslabones del catálogo: unidad → modelo → equipo del catálogo → tipo. El backend camina
   * la misma cadena por la misma razón — ninguna tabla intermedia guarda un atajo hacia el tipo.
   */
  /** Lo que el catálogo admite en cada verificación del tipo (V60): aquí, todos los patrones en todas. */
  const URL_PATRONES_DEL_TIPO = `${URL_TIPOS}/${TIPOS[0].id}/reference-standards`;
  const ADMITIDOS = TIPOS[0].verificaciones.map((v) => ({
    idVerificacion: v.id,
    patrones: PATRONES.map((p) => p.id),
  }));

  async function abrir(datos: object = reporte(), laOrden: object = EMPEZADA): Promise<void> {
    fixture.detectChanges();
    await responderA(fixture, http, urlReporte(ID_REPORTE), datos);
    http.match(URL_EQUIPOS_DE_CLIENTE).forEach((peticion) => peticion.flush(EQUIPOS));
    http.match(URL_MODELOS).forEach((peticion) => peticion.flush(MODELOS));
    http.match(URL_EQUIPOS_DE_CATALOGO).forEach((peticion) => peticion.flush(EQUIPOS_DE_CATALOGO));
    http.match(URL_TIPOS).forEach((peticion) => peticion.flush(tiposServidos));
    http.match(URL_PATRONES).forEach((peticion) => peticion.flush(PATRONES));
    // Y lo que RF-11 autocompleta: la orden, su cliente con sus supervisores, su sede y las personas.
    http.match(`${URL_ORDENES}/${ID_ORDEN}`).forEach((peticion) => peticion.flush(laOrden));
    http.match(URL_CLIENTES).forEach((peticion) => peticion.flush(CLIENTES));
    http.match(URL_PERSONAS).forEach((peticion) => peticion.flush(PERSONAS));
    await asentar(fixture);
    http.match(urlSede(ID_SEDE)).forEach((peticion) => peticion.flush(SEDE));
    http.match(URL_PATRONES_DEL_TIPO).forEach((peticion) => peticion.flush(ADMITIDOS));
    await asentar(fixture);
  }

  /**
   * Responde a lo que quede abierto tras una escritura, hasta que no quede nada.
   *
   * <p>Se drena en vueltas y no de una pasada: la recarga que provoca invalidar la caché no sale en el
   * mismo tic que la escritura, de modo que un único {@code match} encuentra la lista vacía y el
   * {@code verify()} del final falla por una petición que llegó después. Cada cuerpo se elige por la
   * URL, porque responder cualquier cosa a cualquier consulta rompe la pantalla por otro lado.
   */
  async function atenderTodo(datos: object = reporte()): Promise<void> {
    const cuerpos: [string, object][] = [
      [urlReporte(ID_REPORTE), datos],
      [URL_EQUIPOS_DE_CLIENTE, EQUIPOS],
      [URL_MODELOS, MODELOS],
      [URL_EQUIPOS_DE_CATALOGO, EQUIPOS_DE_CATALOGO],
      [URL_TIPOS, tiposServidos],
      [URL_PATRONES, PATRONES],
      [`${URL_ORDENES}/${ID_ORDEN}`, EMPEZADA],
      [URL_CLIENTES, CLIENTES],
      [URL_PERSONAS, PERSONAS],
      [urlSede(ID_SEDE), SEDE],
      [URL_PATRONES_DEL_TIPO, ADMITIDOS],
    ];

    // Se dan todas las vueltas, sin salir en la primera que no encuentre nada: la recarga tarda en
    // aparecer, asi que una vuelta vacia no significa que no vaya a llegar. Salir antes dejaba una
    // peticion abierta, el verify() de la prueba lanzaba desde afterEach, y eso impedia que Angular
    // desmontara el TestBed: la prueba siguiente fallaba con «el modulo ya esta instanciado» y las diez
    // siguientes con ella. Un solo fallo real se leia como once.
    for (let vuelta = 0; vuelta < 5; vuelta += 1) {
      for (const [url, cuerpo] of cuerpos) {
        http.match(url).forEach((peticion) => peticion.flush(cuerpo));
      }

      await asentar(fixture);
    }
  }

  function pulsar(etiqueta: string): void {
    // Texto exacto y no includes: la tabla de verificacion tiene su propio boton de guardar, y desde
    // que va encima del del reporte un includes pulsaba ese. Es la trampa de CONVENCIONES.md.
    const boton = [...raiz().querySelectorAll('button')].find(
      (b) => (b.textContent ?? '').trim() === etiqueta,
    );

    if (!boton) {
      throw new Error(`No hay ningun boton que diga "${etiqueta}"`);
    }

    boton.click();
    fixture.detectChanges();
  }

  function escribir(id: string, valor: string): void {
    const control = campo(id);
    control.value = valor;
    control.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  afterEach(() => http?.verify());

  it('enseña de qué equipo habla y en qué estado está', async () => {
    await abrir();

    // La serie sale de la lista de equipos: el reporte solo trae el identificador.
    expect(texto()).toContain('SN-0001');
    expect(texto()).toContain('Borrador');
  });

  it('autocompleta cliente, sede, servicio y responsables desde la orden (RF-11)', async () => {
    await abrir();

    expect(texto()).toContain('Hospital Central');
    expect(texto()).toContain('Sede Norte');
    expect(texto()).toContain('Preventivo · Trimestral');
    expect(texto()).toContain('2026-10-15');
    // Sin escoger en la orden no se nombra a ninguno, aunque el cliente tenga (V63).
    expect(raiz().querySelector('[data-supervisor]')?.textContent).toContain(
      'Sin escoger en la orden',
    );
  });

  it('el supervisor es el de la orden, no todos los del cliente (V63, 2026-12-03)', async () => {
    await abrir(reporte(), { ...EMPEZADA, idSupervisor: 'p2', nombreSupervisor: 'Luis Peña' });

    expect(raiz().querySelector('[data-supervisor]')?.textContent?.trim()).toContain('Luis Peña');
    expect(raiz().querySelector('[data-supervisor]')?.textContent).not.toContain('·');
  });

  it('lo autocompletado no tiene ningún campo que editar (RNF-07)', async () => {
    // Con el tipo que se verifica: la tabla aporta su control para elegir el patrón.
    tiposServidos = TIPOS;
    await abrir();

    // Cuatro areas de texto y tres radios: son los cinco campos de RF-15 —el quinto, el resultado, son
    // los radios desde el 2026-10-10; antes era un desplegable— y ni uno mas. Si algun dato de la orden llegara como campo editable, aqui
    // saldria un control de sobra. Los numericos de la verificacion no cuentan: son lecturas, no datos
    // autocompletados.
    // Desde el 2026-10-14 se dicen por su nombre y no se cuentan: el correctivo trajo campos nuevos, y
    // con un número cualquier campo de sobra que cuadrara la cuenta pasaría.
    expect([...raiz().querySelectorAll('textarea')].map((t) => t.id)).toEqual([
      'fallaReportada',
      'diagnostico',
      'procedimientos',
      'repuestos',
      'observaciones',
    ]);
    // Los unicos desplegables son los de los patrones, uno por verificacion (V30), y no son un dato de
    // la orden: los elige quien mide. Quién recibe se elige en la orden desde el 2026-12-15.
    expect([...raiz().querySelectorAll('select')].map((s) => s.id)).toEqual(['patron-nuevo-ver1']);
    expect(opcionesDeResultado()).toHaveLength(3);
    // Los de texto son los del propio reporte desde V31 (2026-10-16): las observaciones del ingreso.
    // Ninguno trae un dato de la orden.
    expect(
      [...raiz().querySelectorAll('input')].filter((i) => i.type === 'text').map((i) => i.id),
    ).toEqual(['ingreso-fisico-observacion', 'ingreso-operativo-observacion']);
  });

  it('el título dice el tipo de equipo, y debajo la serie y el código interno (2026-12-06)', async () => {
    tiposServidos = TIPOS;
    await abrir();

    expect(raiz().querySelector('h1')!.textContent?.trim()).toBe(`Reporte de ${TIPOS[0].nombre}`);
    expect(raiz().querySelector('[data-subtitulo]')!.textContent).toContain('Serie');
  });

  it('el sello de un borrador dice cuánto lleva de lo exigido, lo mismo que el panel (2026-12-06)', async () => {
    // Con el ingreso y sin procedimientos ni resultado: uno de tres.
    await abrir(reporte({ ...INGRESO }));

    const sello = raiz().querySelector('[data-sello]')!.textContent!.replace(/\s+/g, ' ').trim();
    expect(sello).toBe('Borrador · 33 % de lo exigido');
    expect(raiz().querySelector('aside')!.textContent).toContain('33 %');
  });

  it('el bloque de tinta también abre el documento, como en la hoja de vida (2026-12-06)', async () => {
    await abrir();
    const boton = raiz().querySelector<HTMLButtonElement>('aside [data-ver-documento-columna]')!;
    expect(boton.textContent?.trim()).toBe('Ver documento');

    boton.focus();
    boton.click();
    fixture.detectChanges();
    await asentar(fixture);
    http
      .match((p) => p.url.endsWith('/pdf'))
      .forEach((peticion) => peticion.flush(new Blob(), { status: 500, statusText: 'Error' }));
    http
      .match((p) => p.url.endsWith('/document'))
      .forEach((peticion) => peticion.flush({ tardio: false }));
    http
      .match((p) => p.url === urlReporte(ID_REPORTE))
      .forEach((peticion) => peticion.flush(reporte()));
    await asentar(fixture);
    expect(raiz().querySelector('[data-documento]')).not.toBeNull();

    raiz().querySelector<HTMLButtonElement>('[data-documento] [data-cerrar]')!.click();
    fixture.detectChanges();
    await asentar(fixture);
    expect(document.activeElement).toBe(boton);
  });

  it('enseña el número del reporte: los seis primeros caracteres de su id (2026-10-16)', async () => {
    await abrir(reporte({ numero: '1DC6F5' }));

    expect(raiz().querySelector('[data-numero]')!.textContent).toContain('N.º 1DC6F5');
  });

  it('abre su documento en una ventana sobre el reporte, y al cerrarla el foco vuelve al botón (2026-12-06)', async () => {
    await abrir();
    const boton = raiz().querySelector<HTMLButtonElement>('[data-ver-documento]')!;
    expect(boton.textContent?.trim()).toBe('Ver documento');
    expect(boton.className).toContain('boton-primario');
    expect(raiz().querySelector('[data-documento]')).toBeNull();

    boton.focus();
    boton.click();
    fixture.detectChanges();
    await asentar(fixture);
    // Lo que pide la ventana —el PDF y el informe— no es lo que se prueba aquí: el PDF falla, para no
    // tener que fingir una dirección blob:.
    http
      .match((p) => p.url.endsWith('/pdf'))
      .forEach((peticion) => peticion.flush(new Blob(), { status: 500, statusText: 'Error' }));
    http
      .match((p) => p.url.endsWith('/document'))
      .forEach((peticion) => peticion.flush({ tardio: false }));
    // Y vuelve a pedir el reporte, para sus avisos: el mismo.
    http
      .match((p) => p.url === urlReporte(ID_REPORTE))
      .forEach((peticion) => peticion.flush(reporte()));
    await asentar(fixture);
    expect(raiz().querySelector('[data-documento]')).not.toBeNull();

    raiz().querySelector<HTMLButtonElement>('[data-documento] [data-cerrar]')!.click();
    fixture.detectChanges();
    await asentar(fixture);
    expect(raiz().querySelector('[data-documento]')).toBeNull();
    expect(document.activeElement).toBe(boton);
  });

  it('vuelve a su orden desde la cabecera, sin bajar al pie (2026-10-31)', async () => {
    await abrir();

    const enlace = raiz().querySelector<HTMLAnchorElement>('[data-volver-a-la-orden]');
    expect(enlace?.textContent?.trim()).toBe('Volver a la orden');
    expect(enlace?.getAttribute('href')).toBe(`/ordenes/${ID_ORDEN}`);
  });

  it('una orden sin ingeniero lo dice, en vez de dejar el hueco en blanco', async () => {
    await abrir();

    expect(texto()).toContain('Sin asignar en la orden');
  });

  it('vuelca en el formulario los cinco campos que el servidor tiene', async () => {
    await abrir(
      reporte({
        fallaReportada: 'No enciende',
        diagnostico: 'Fuente quemada',
        procedimientos: 'Cambio de fuente',
        observaciones: 'Queda en prueba',
        resultado: 'OPERATIVO_CON_RESTRICCIONES',
      }),
    );

    expect(campo('fallaReportada').value).toBe('No enciende');
    expect(campo('diagnostico').value).toBe('Fuente quemada');
    expect(campo('procedimientos').value).toBe('Cambio de fuente');
    expect(campo('observaciones').value).toBe('Queda en prueba');
    expect(resultadoElegido()).toBe('OPERATIVO_CON_RESTRICCIONES');
  });

  it('guardar manda los cinco campos tal como se ven', async () => {
    await abrir();
    escribir('fallaReportada', 'No enciende');
    escribir('procedimientos', 'Cambio de fuente');

    pulsar('Guardar');
    await asentar(fixture);

    const peticion = http.expectOne(urlReporte(ID_REPORTE));
    expect(peticion.request.method).toBe('PATCH');
    expect(peticion.request.body.fallaReportada).toBe('No enciende');
    expect(peticion.request.body.procedimientos).toBe('Cambio de fuente');
    peticion.flush(reporte({ fallaReportada: 'No enciende', procedimientos: 'Cambio de fuente' }));
    await atenderTodo();
  });

  describe('El correctivo (2026-10-14)', () => {
    const CORRECTIVO = orden({ estadoEjecucion: 'EN_EJECUCION', tipoServicio: 'CORRECTIVO' });
    const botonCerrar = () =>
      [...raiz().querySelectorAll('button')].find(
        (b) => b.textContent?.trim() === 'Cerrar reporte',
      ) as HTMLButtonElement;

    it('pide la falla y el diagnóstico sin hacerlos obligatorios, y ofrece la causa', async () => {
      // Fueron obligatorios del 2026-10-14 al 2026-10-27: el usuario los quito.
      await abrir(reporte(), CORRECTIVO);

      expect(campo('fallaReportada').getAttribute('aria-required')).toBeNull();
      expect(campo('diagnostico').getAttribute('aria-required')).toBeNull();
      expect(raiz().querySelector('#causa')).not.toBeNull();
      expect(raiz().querySelector('label[for="procedimientos"]')?.textContent).toContain(
        'Trabajo realizado',
      );
    });

    it('un preventivo no los exige ni ofrece la causa', async () => {
      await abrir();

      expect(campo('fallaReportada').getAttribute('aria-required')).toBeNull();
      expect(raiz().querySelector('#causa')).toBeNull();
    });

    it('sin falla ni diagnóstico se puede cerrar, con trabajo y resultado (2026-10-27)', async () => {
      await abrir(reporteCerrable(), CORRECTIVO);

      expect(botonCerrar().disabled).toBe(false);
    });

    it('la lista de lo que falta no pide la falla ni el diagnóstico', async () => {
      await abrir(reporte(), CORRECTIVO);

      expect(texto()).not.toContain('la falla reportada, el');
      expect(texto()).toContain('hacen falta las verificaciones al ingreso, el trabajo realizado');
      expect([...raiz().querySelectorAll('li')].map((li) => li.textContent?.trim())).not.toContain(
        'Diagnóstico',
      );
    });

    it('con falla y diagnóstico guardados se puede cerrar', async () => {
      await abrir(
        reporteCerrable({ fallaReportada: 'No enciende', diagnostico: 'Fusible abierto' }),
        CORRECTIVO,
      );

      expect(botonCerrar().disabled).toBe(false);
    });

    it('guardar manda la causa y los repuestos', async () => {
      await abrir(reporte(), CORRECTIVO);
      escribir('causa', 'Sobretensión');
      escribir('repuestos', 'Fusible 2 A');

      pulsar('Guardar');
      await asentar(fixture);

      const peticion = http.expectOne(urlReporte(ID_REPORTE));
      expect(peticion.request.body.causa).toBe('Sobretensión');
      expect(peticion.request.body.repuestos).toBe('Fusible 2 A');
      peticion.flush(reporte({ causa: 'Sobretensión', repuestos: 'Fusible 2 A' }));
      await atenderTodo();
    });
  });

  it('un campo que se vacía se manda vacío, porque vaciarlo es borrarlo', async () => {
    // El backend distingue el nulo -«no lo cambies»- del blanco -«bórralo»-, y este formulario muestra
    // todo lo que hay: vaciar una casilla en pantalla significa borrar el dato.
    await abrir(reporte({ fallaReportada: 'No enciende' }));
    escribir('fallaReportada', '');

    pulsar('Guardar');
    await asentar(fixture);

    const peticion = http.expectOne(urlReporte(ID_REPORTE));
    expect(peticion.request.body.fallaReportada).toBe('');
    peticion.flush(reporte());
    await atenderTodo();
  });

  it('sin resultado elegido no se manda la cadena vacía, que no es un valor del catálogo', async () => {
    await abrir();
    escribir('procedimientos', 'Limpieza');

    pulsar('Guardar');
    await asentar(fixture);

    const peticion = http.expectOne(urlReporte(ID_REPORTE));
    expect(peticion.request.body.resultado).toBeUndefined();
    peticion.flush(reporte({ procedimientos: 'Limpieza' }));
    await atenderTodo();
  });

  it('elegir el resultado con su opción lo manda al guardar', async () => {
    await abrir();
    const fuera = opcionesDeResultado().find((opcion) => opcion.value === 'FUERA_DE_SERVICIO')!;
    fuera.click();
    fixture.detectChanges();

    pulsar('Guardar');
    await asentar(fixture);

    const peticion = http.expectOne(urlReporte(ID_REPORTE));
    expect(peticion.request.body.resultado).toBe('FUERA_DE_SERVICIO');
    peticion.flush(reporte({ resultado: 'FUERA_DE_SERVICIO' }));
    await atenderTodo();
  });

  describe('La lista de verificación del protocolo (2026-10-11)', () => {
    const PASOS = [
      { orden: 1, idProtocolo: 'pr1', nombre: 'Limpieza', descripcion: 'Paño.', indicacion: 'Con guantes', estado: 'PENDIENTE' as const },
      { orden: 2, idProtocolo: 'pr2', nombre: 'Batería', descripcion: 'Revisar la carga.', estado: 'PENDIENTE' as const },
    ];
    const conPasos = (cambios: object = {}) => reporte({ pasos: PASOS, ...cambios });
    const casilla = (orden: number) =>
      raiz().querySelector<HTMLButtonElement>(`li[data-paso="${orden}"] button[role="checkbox"]`)!;
    const panel = () => raiz().querySelector('aside')!.textContent ?? '';

    /**
     * Responde el PATCH de un paso con el reporte entero, como hace el servidor. Desde V51 la ruta nombra el
     * protocolo del paso, no su posición: aquí el de la posición N es «prN».
     */
    async function responderPaso(orden: number, devuelto: object): Promise<{ estado: string; nota?: string }> {
      const peticion = http.expectOne({
        method: 'PATCH',
        url: `${urlReporte(ID_REPORTE)}/steps/pr${orden}`,
      });
      const cuerpo = peticion.request.body;
      peticion.flush(devuelto);
      await asentar(fixture);

      return cuerpo;
    }

    it('pinta los pasos en orden con su indicación, y el texto pasa a trabajo adicional sin asterisco', async () => {
      await abrir(conPasos());

      expect(
        [...raiz().querySelectorAll('li[data-paso]')].map((li) => li.getAttribute('data-paso')),
      ).toEqual(['1', '2']);
      expect(texto()).toContain('Para este tipo: Con guantes');
      expect(raiz().querySelector('label[for="procedimientos"]')!.textContent).toContain('Trabajo adicional');
      expect(campo('procedimientos').getAttribute('aria-required')).toBeNull();
    });

    it('pulsar la casilla marca el paso al momento, sin pasar por guardar ni recargar', async () => {
      await abrir(conPasos());
      casilla(1).click();
      await asentar(fixture);

      expect(await responderPaso(1, conPasos({ pasos: [{ ...PASOS[0], estado: 'HECHO' }, PASOS[1]] }))).toEqual({
        estado: 'HECHO',
      });
      // La respuesta se pone en la cache: no hay una recarga del reporte detras.
      expect(http.match(urlReporte(ID_REPORTE))).toHaveLength(0);
      expect(casilla(1).getAttribute('aria-checked')).toBe('true');
    });

    it('volver a pulsarla lo deja pendiente otra vez', async () => {
      await abrir(conPasos({ pasos: [{ ...PASOS[0], estado: 'HECHO' }, PASOS[1]] }));
      casilla(1).click();
      await asentar(fixture);

      expect((await responderPaso(1, conPasos())).estado).toBe('PENDIENTE');
    });

    describe('Sin casilla: la fila se pulsa entera (2026-12-03)', () => {
      const fila = (orden: number) => raiz().querySelector<HTMLElement>(`li[data-paso="${orden}"]`)!;
      const noAplica = (orden: number) =>
        fila(orden).querySelector<HTMLButtonElement>('button[aria-label$=": no aplica"]')!;

      it('no hay recuadro de casilla: lo que se pulsa es la fila con el nombre del paso', async () => {
        await abrir(conPasos());

        expect(casilla(1).textContent).toContain('Limpieza');
        expect(casilla(1).textContent).toContain('Paño.');
        expect(fila(1).querySelector('svg')).toBeNull();
      });

      it('hecho pone la fila entera en negro y bloquea «No aplica»', async () => {
        await abrir(conPasos({ pasos: [{ ...PASOS[0], estado: 'HECHO' }, PASOS[1]] }));

        expect(fila(1).classList).toContain('bg-ink');
        expect(fila(1).classList).toContain('text-white');
        // Nada gris sobre negro: no se leeria.
        expect(fila(1).querySelector('.text-neutral-700')).toBeNull();
        expect(fila(1).textContent).toContain('— hecho');
        expect(noAplica(1).disabled).toBe(true);

        expect(fila(2).classList).not.toContain('bg-ink');
        expect(noAplica(2).disabled).toBe(false);
      });

      it('«no aplica» pone en negro solo su botón y bloquea la fila', async () => {
        await abrir(conPasos({ pasos: [{ ...PASOS[0], estado: 'NO_APLICA', nota: 'No tiene' }, PASOS[1]] }));

        expect(fila(1).classList).not.toContain('bg-ink');
        expect(noAplica(1).classList).toContain('bg-ink');
        expect(noAplica(1).classList).toContain('text-white');
        expect(noAplica(1).getAttribute('aria-pressed')).toBe('true');
        expect(noAplica(1).disabled).toBe(false);
        expect(casilla(1).disabled).toBe(true);
        expect(fila(1).textContent).toContain('— no aplica');

        expect(noAplica(2).classList).not.toContain('bg-ink');
      });

      it('volver a pulsar «No aplica» deja el paso pendiente, sin pedir nota', async () => {
        await abrir(conPasos({ pasos: [{ ...PASOS[0], estado: 'NO_APLICA', nota: 'No tiene' }, PASOS[1]] }));
        noAplica(1).click();
        await asentar(fixture);

        expect(await responderPaso(1, conPasos())).toEqual({ estado: 'PENDIENTE' });
      });
    });

    it('«no aplica» pide la nota y no deja marcarlo sin ella', async () => {
      await abrir(conPasos());
      pulsar('No aplica');
      await asentar(fixture);

      const marcar = [...raiz().querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Marcar no aplica')!;
      expect(marcar.disabled).toBe(true);

      const nota = raiz().querySelector<HTMLInputElement>('#nota-pr1')!;
      nota.value = ' El equipo no tiene batería ';
      nota.dispatchEvent(new Event('input'));
      await asentar(fixture);
      marcar.click();
      await asentar(fixture);

      expect(
        await responderPaso(
          1,
          conPasos({ pasos: [{ ...PASOS[0], estado: 'NO_APLICA', nota: 'El equipo no tiene batería' }, PASOS[1]] }),
        ),
      ).toEqual({ estado: 'NO_APLICA', nota: 'El equipo no tiene batería' });
      expect(texto()).toContain('no aplica');
      expect(texto()).toContain('Nota: El equipo no tiene batería');
    });

    it('el panel cuenta los pasos, y con todos marcados y resultado se cierra sin trabajo adicional', async () => {
      await abrir(conPasos({ ...INGRESO, resultado: 'OPERATIVO' }));

      expect(panel()).toContain('Protocolo: 0 de 2 pasos');
      // El avance cuenta lo marcado del protocolo, no solo si esta completo: aqui ningun paso, y el
      // ingreso y el resultado listos, son dos de tres.
      expect(panel()).toContain('67 %');
      const cerrar = () =>
        [...raiz().querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Cerrar reporte')!;
      expect(cerrar().disabled).toBe(true);
    });

    it('el avance cuenta los pasos marcados, no solo el protocolo completo', async () => {
      // Con dos de tres pasos el panel decia 0 %: un requisito incompleto contaba como nada. Este caso
      // es el que separa las dos formulas, porque con cero pasos marcados las dos dan lo mismo.
      await abrir(
        conPasos({ ...INGRESO, resultado: 'OPERATIVO', pasos: [{ ...PASOS[0], estado: 'HECHO' }, PASOS[1]] }),
      );

      // Ingreso y resultado enteros, el protocolo a medias: dos y medio de tres.
      expect(panel()).toContain('83 %');
    });

    it('con todos los pasos marcados, sin texto escrito, deja cerrar', async () => {
      // Es la regla de V22: con pasos el texto es opcional. Antes de ella este reporte no se cerraba.
      await abrir(
        conPasos({
          ...INGRESO,
          resultado: 'OPERATIVO',
          pasos: [
            { ...PASOS[0], estado: 'HECHO' },
            { ...PASOS[1], estado: 'NO_APLICA', nota: 'No tiene' },
          ],
        }),
      );

      expect(panel()).toContain('Protocolo: 2 de 2 pasos');
      expect(panel()).toContain('100 %');
      const cerrar = [...raiz().querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Cerrar reporte')!;
      expect(cerrar.disabled).toBe(false);
    });

    it('un reporte cerrado no deja marcar ni ofrece «no aplica»', async () => {
      await abrir(
        conPasos({
          estado: 'FINALIZADO',
          resultado: 'OPERATIVO',
          finalizado: '2026-10-11T10:00:00',
          pasos: [{ ...PASOS[0], estado: 'HECHO' }, { ...PASOS[1], estado: 'HECHO' }],
        }),
      );

      expect(casilla(1).disabled).toBe(true);
      expect([...raiz().querySelectorAll('button')].some((b) => b.textContent?.trim() === 'No aplica')).toBe(false);
    });
  });

  describe('El panel de cierre', () => {
    const panel = () => raiz().querySelector('aside')!.textContent ?? '';

    it('cuenta lo que falta de lo que el servidor exige, y lo dice en palabras', async () => {
      await abrir(reporte({ procedimientos: 'Limpieza' }));

      // Uno de tres: el ingreso y el resultado faltan.
      expect(panel()).toContain('33 %');
      expect(panel()).toContain('Verificaciones al ingreso');
      expect(panel()).toContain('Procedimientos');
      expect(panel()).toContain('(listo)');
      expect(panel()).toContain('(falta)');
    });

    it('sin las verificaciones al ingreso no deja cerrar, aunque tenga todo lo demás', async () => {
      // 2026-10-16, con el diseño único del informe: el servidor lo rechazaría.
      await abrir(reporteCerrable({ ingresoFisico: undefined, ingresoOperativo: undefined }));

      expect(panel()).toContain('67 %');
      const cerrar = [...raiz().querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Cerrar reporte')!;
      expect(cerrar.disabled).toBe(true);
    });

    it('con lo exigido guardado llega al 100 % y deja cerrar', async () => {
      await abrir(reporteCerrable());

      expect(panel()).toContain('100 %');
      expect(panel()).not.toContain('(falta)');
    });

    it('cuenta lo guardado y no lo escrito: cerrar opera sobre lo que el servidor tiene', async () => {
      // Escribir los procedimientos sin guardar no acerca el cierre: el servidor no los tiene.
      await abrir();
      escribir('procedimientos', 'Limpieza');
      // Una recarga del reporte hace que el panel se recalcule: sin ella la prueba pasaria igual
      // leyendo lo escrito, porque el formulario no es una senal. Lo destapo una mutacion.
      // La recarga trae otro diagnostico y sigue sin procedimientos: con datos iguales TanStack conserva
      // la misma referencia y el panel ni se recalcularia.
      void TestBed.inject(QueryClient).invalidateQueries({ queryKey: ReporteApi.CLAVE });
      await atenderTodo(reporte({ diagnostico: 'Revisado por otra persona' }));

      // Ni un requisito listo. Se comprueba asi y no buscando «0 %», porque «50 %» tambien lo contiene:
      // la primera version de esta prueba pasaba con el defecto dentro.
      expect(panel()).not.toContain('(listo)');
      expect(texto()).toContain('Hay cambios sin guardar');
    });

    it('un reporte cerrado no enseña la cuenta, dice que está cerrado', async () => {
      await abrir(reporteCerrable({ estado: 'FINALIZADO', finalizado: '2026-09-27T10:00:00' }));

      expect(panel()).toContain('Reporte cerrado');
      expect(panel()).not.toContain('%');
    });
  });

  describe('La verificación metrológica cuenta en el panel (2026-12-06)', () => {
    // Pedido por el usuario: el panel decía 100 % sin una sola lectura, y el servidor no dejaba cerrar.
    // El tensiómetro de prueba se verifica aquí en tres puntos, 100, 150 y 100 mmHg, con una lectura
    // en cada uno (2026-12-14: antes era un punto con tres lecturas). Dos valen lo mismo, y son dos.
    const panel = () => (raiz().querySelector('aside')!.textContent ?? '').replace(/\s+/g, ' ');
    const botonDeCierre = () =>
      [...raiz().querySelectorAll('button')].find((b) =>
        (b.textContent ?? '').includes('Cerrar reporte'),
      )!;
    const TRES_PUNTOS = TIPOS.map((tipo) => ({
      ...tipo,
      verificaciones: tipo.verificaciones.map((v) => ({
        ...v,
        puntos: [
          { id: 'pv1', valor: 100 },
          { id: 'pv2', valor: 150 },
          { id: 'pv3', valor: 100 },
        ],
      })),
    }));
    const lectura = (idPunto: string, secuencia = 1) => ({
      id: `l-${idPunto}-${secuencia}`,
      idVerificacion: 'ver1',
      idPuntoVerificacion: idPunto,
      secuencia,
      valorPatron: 100,
      valorEquipo: 100,
      unidad: 'mmHg',
    });
    const patron = {
      idVerificacion: 'ver1',
      id: ID_PATRON,
      nombre: 'Juego de pesas clase F1',
      serie: 'KF1-2024-118',
      certificado: 'CAL-2026-0412',
      vencimiento: '2099-04-30',
    };

    beforeEach(() => (tiposServidos = TRES_PUNTOS));

    it('sin lecturas no llega al 100 %, dice cuántas faltan y no deja cerrar', async () => {
      await abrir(reporteCerrable());

      expect(panel()).toContain('Verificación metrológica: 0 de 3 lecturas');
      expect(panel()).not.toContain('100 %');
      expect(botonDeCierre().disabled).toBe(true);
    });

    it('cuenta las que tiene, y las que sobran en un punto no compensan', async () => {
      // Una segunda lectura en pv1 —un reporte cerrado antes del 2026-12-14— no llena pv3, aunque
      // pv3 valga lo mismo que pv1.
      await abrir(
        reporteCerrable({
          lecturas: [lectura('pv1'), lectura('pv1', 2), lectura('pv2')],
          patrones: [patron],
        }),
      );

      expect(panel()).toContain('Verificación metrológica: 2 de 3 lecturas');
      expect(botonDeCierre().disabled).toBe(true);
    });

    it('con todas las lecturas y su patrón llega al 100 % y deja cerrar', async () => {
      await abrir(
        reporteCerrable({
          lecturas: [lectura('pv1'), lectura('pv2'), lectura('pv3')],
          patrones: [patron],
        }),
      );

      expect(panel()).toContain('Verificación metrológica: 3 de 3 lecturas');
      expect(panel()).toContain('100 %');
      expect(botonDeCierre().disabled).toBe(false);
    });

    it('con pasos del protocolo, las lecturas que faltan también restan del avance', async () => {
      const pasos = [
        {
          orden: 1,
          idProtocolo: 'p1',
          nombre: 'Limpieza',
          descripcion: 'D',
          estado: 'HECHO' as const,
        },
      ];
      await abrir(
        reporteCerrable({ pasos, lecturas: [lectura('pv1'), lectura('pv2')], patrones: [patron] }),
      );

      // Ingreso, pasos, resultado y patrón listos, y dos de tres lecturas: (4 + 2/3) / 5.
      expect(panel()).toContain('93 %');
    });

    it('un equipo fuera de servicio no la exige: no se le toman lecturas a uno que no enciende', async () => {
      await abrir(reporteCerrable({ resultado: 'FUERA_DE_SERVICIO' }));

      expect(panel()).not.toContain('Verificación metrológica');
      expect(panel()).toContain('100 %');
    });

    it('con patrón y equipo variables basta una lectura', async () => {
      tiposServidos = TIPOS.map((tipo) => ({
        ...tipo,
        verificaciones: tipo.verificaciones.map((v) => ({
          ...v,
          modalidad: 'PATRON_EQUIPO_VARIABLE',
          puntos: [],
        })),
      }));
      await abrir(
        reporteCerrable({
          lecturas: [{ ...lectura('pv1'), idPuntoVerificacion: undefined }],
          patrones: [patron],
        }),
      );

      expect(panel()).toMatch(/Verificación metrológica: 1 de 1 lectura(?!s)/);
      expect(botonDeCierre().disabled).toBe(false);
    });
  });

  describe('El patrón y la conformidad (2026-10-14)', () => {
    const panel = () => raiz().querySelector('aside')!.textContent ?? '';
    const botonDeCierre = () =>
      [...raiz().querySelectorAll('button')].find((b) =>
        (b.textContent ?? '').includes('Cerrar reporte'),
      )!;

    /** Una lectura guardada, conforme o no, con su tolerancia de ±0,5. */
    const lectura = (conforme: boolean) => ({
      id: conforme ? 'l1' : 'l2',
      idVerificacion: 'ver1',
      idPuntoVerificacion: 'pv1',
      secuencia: conforme ? 1 : 2,
      valorPatron: 100,
      valorEquipo: conforme ? 100.2 : 100.7,
      unidad: 'mmHg',
      tolerancia: 0.5,
      error: conforme ? 0.2 : 0.7,
      conforme,
    });

    const vigente = {
      idVerificacion: 'ver1',
      id: ID_PATRON,
      nombre: 'Juego de pesas clase F1',
      serie: 'KF1-2024-118',
      certificado: 'CAL-2026-0412',
      vencimiento: '2099-04-30',
    };

    it('sin lecturas no pide patrón: no hay nada que comparar contra él', async () => {
      await abrir(reporteCerrable());

      expect(panel()).not.toContain('Patrón vigente');
      expect(botonDeCierre().disabled).toBe(false);
    });

    it('con lecturas y sin patrón no deja cerrar, y lo cuenta como lo que falta', async () => {
      await abrir(reporteCerrable({ lecturas: [lectura(true)] }));

      expect(panel()).toContain('Patrón vigente');
      expect(panel()).toContain('(falta)');
      expect(panel()).not.toContain('100 %');
      expect(botonDeCierre().disabled).toBe(true);
    });

    it('con un patrón vencido tampoco, aunque haya otro vigente en la misma verificación', async () => {
      await abrir(
        reporteCerrable({
          lecturas: [lectura(true)],
          patrones: [vigente, { ...vigente, id: 'pat2', vencimiento: '2000-01-31' }],
        }),
      );

      expect(panel()).toContain('(falta)');
      expect(botonDeCierre().disabled).toBe(true);
    });

    it('un patrón puesto en otra verificación no cuenta para la que se midió', async () => {
      await abrir(
        reporteCerrable({ lecturas: [lectura(true)], patrones: [{ ...vigente, idVerificacion: 'ver2' }] }),
      );

      expect(panel()).toContain('Patrón vigente en cada verificación medida');
      expect(panel()).toContain('(falta)');
      expect(botonDeCierre().disabled).toBe(true);
    });

    it('con un patrón vigente sí', async () => {
      await abrir(reporteCerrable({ lecturas: [lectura(true)], patrones: [vigente] }));

      expect(panel()).toContain('100 %');
      expect(panel()).not.toContain('(falta)');
      expect(botonDeCierre().disabled).toBe(false);
    });

    it('con pasos del protocolo, el patrón también cuenta en el avance', async () => {
      const pasos = [
        {
          orden: 1,
          idProtocolo: 'p1',
          nombre: 'Limpieza',
          descripcion: 'D',
          estado: 'HECHO' as const,
        },
      ];
      await abrir(reporte({ ...INGRESO, pasos, resultado: 'OPERATIVO', lecturas: [lectura(true)] }));

      // Ingreso, pasos y resultado listos, el patrón no: tres de cuatro partes.
      expect(panel()).toContain('75 %');
    });

    it('operativo con una lectura fuera de tolerancia lo advierte, sin impedirlo', async () => {
      await abrir(reporteCerrable({ lecturas: [lectura(true), lectura(false)], patrones: [vigente] }));

      const aviso = raiz().querySelector('[data-aviso-conformidad]')!;
      expect(aviso.textContent).toContain('Una lectura quedó fuera de tolerancia');
      expect(botonDeCierre().disabled).toBe(false);
    });

    it('con restricciones, o con todo conforme, no hay aviso', async () => {
      await abrir(
        reporteCerrable({
          lecturas: [lectura(false)],
          patrones: [vigente],
          resultado: 'OPERATIVO_CON_RESTRICCIONES',
        }),
      );
      expect(raiz().querySelector('[data-aviso-conformidad]')).toBeNull();
    });

    it('una lectura sin tolerancia no cuenta como fuera de ella: no se sabe', async () => {
      await abrir(
        reporteCerrable({
          lecturas: [{ ...lectura(true), tolerancia: undefined, conforme: undefined }],
          patrones: [vigente],
        }),
      );

      expect(raiz().querySelector('[data-aviso-conformidad]')).toBeNull();
    });

    it('todo conforme y operativo tampoco avisa', async () => {
      await abrir(reporteCerrable({ lecturas: [lectura(true)], patrones: [vigente] }));

      expect(raiz().querySelector('[data-aviso-conformidad]')).toBeNull();
    });
  });

  it('no deja cerrar sin procedimientos ni resultado, que es lo que el servidor exige', async () => {
    await abrir();

    const cerrar = [...raiz().querySelectorAll('button')].find((b) =>
      (b.textContent ?? '').includes('Cerrar reporte'),
    )!;
    expect(cerrar.disabled).toBe(true);
    expect(texto()).toContain(
      'Para cerrarlo hacen falta las verificaciones al ingreso, los procedimientos y el resultado',
    );
  });

  describe('Cerrar en una ventana, la misma para los tres tipos (2026-12-15)', () => {
    const ventana = () => raiz().querySelector('[data-ventana-de-cierre]');
    const plano = (e: Element | null | undefined) =>
      (e?.textContent ?? '').replace(/\s+/g, ' ').trim();
    const LECTURAS = [true, false].map((conforme, i) => ({
      idVerificacion: 'ver1',
      idPuntoVerificacion: 'pv1',
      secuencia: i + 1,
      valorPatron: 100,
      valorEquipo: conforme ? 100.2 : 100.7,
      unidad: 'mmHg',
      tolerancia: 0.5,
      error: conforme ? 0.2 : 0.7,
      conforme,
    }));
    const PATRON = {
      idVerificacion: 'ver1',
      id: ID_PATRON,
      nombre: 'Juego de pesas clase F1',
      vencimiento: '2099-04-30',
    };

    it('con lo exigido, «Cerrar reporte» abre la ventana con el resumen y avisa de que no se podrá modificar', async () => {
      await abrir(reporteCerrable());
      const abrirla = raiz().querySelector<HTMLButtonElement>('[data-cerrar-reporte]')!;
      abrirla.focus();
      abrirla.click();
      fixture.detectChanges();
      await asentar(fixture);

      expect(ventana()?.getAttribute('role')).toBe('dialog');
      expect(plano(ventana()?.querySelector('h2'))).toBe('Cerrar el reporte');
      expect(plano(ventana()?.querySelector('[data-resumen-del-cierre]'))).toContain('Operativo');
      expect(plano(ventana()?.querySelector('[data-resumen-del-cierre]'))).toContain(
        'El informe imprime «Apto para el servicio»',
      );
      // Sin protocolo, lo que se hizo lo cuentan los procedimientos; sin lecturas, no hay
      // verificación.
      expect(plano(ventana()?.querySelector('[data-trabajo]'))).toBe(
        'Procedimientos Limpieza y calibracion',
      );
      expect(ventana()?.querySelector('[data-verificacion]')).toBeNull();
      expect(plano(ventana())).toContain('Ya no se podrá editar: para corregirlo se sustituye');
      expect(plano(ventana())).toContain('La firma de quien recibe se pide después, en la orden');
      // El panel oscuro ya no confirma nada: no queda el viejo «Confirmar cierre».
      expect(
        [...raiz().querySelectorAll('button')].map((b) => (b.textContent ?? '').trim()),
      ).not.toContain('Confirmar cierre');
      expect(document.activeElement?.getAttribute('aria-label')).toBe('Cerrar');

      pulsar('Cerrar el reporte');
      await asentar(fixture);

      const peticion = http.expectOne(urlCerrarReporte(ID_REPORTE));
      expect(peticion.request.method).toBe('PATCH');
      peticion.flush(reporteCerrable({ estado: 'FINALIZADO', finalizado: '2026-09-27T10:00:00' }));
      await asentar(fixture);
      await atenderTodo(
        reporteCerrable({ estado: 'FINALIZADO', finalizado: '2026-09-27T10:00:00' }),
      );

      expect(ventana()).toBeNull();
      // El botón que la abrió ya no existe en un reporte cerrado: el foco va al título.
      expect(document.activeElement).toBe(raiz().querySelector('h1'));
    });

    it('un preventivo con protocolo dice cuántos pasos, hechos y no aplica', async () => {
      await abrir(
        reporteCerrable({
          procedimientos: '',
          pasos: [
            { orden: 1, idProtocolo: 'pr1', nombre: 'Limpieza', estado: 'HECHO' },
            { orden: 2, idProtocolo: 'pr2', nombre: 'Batería', estado: 'HECHO' },
            {
              orden: 3,
              idProtocolo: 'pr3',
              nombre: 'Rueda',
              estado: 'NO_APLICA',
              nota: 'No tiene',
            },
          ],
        }),
      );
      pulsar('Cerrar reporte');
      await asentar(fixture);

      expect(plano(ventana()?.querySelector('[data-protocolo]'))).toBe(
        'Protocolo 3 de 3 pasos 2 hechos · 1 no aplica',
      );
      expect(ventana()?.querySelector('[data-trabajo]')).toBeNull();
    });

    it('un correctivo sin protocolo dice el trabajo realizado', async () => {
      await abrir(
        reporteCerrable(),
        orden({ estadoEjecucion: 'EN_EJECUCION', tipoServicio: 'CORRECTIVO' }),
      );
      pulsar('Cerrar reporte');
      await asentar(fixture);

      expect(plano(ventana()?.querySelector('[data-trabajo] dt'))).toBe('Trabajo realizado');
    });

    it('con lecturas dice cuántas son conformes, contra cuántos patrones, y avisa de la que está fuera', async () => {
      await abrir(
        reporteCerrable({
          resultado: 'OPERATIVO_CON_RESTRICCIONES',
          lecturas: LECTURAS,
          patrones: [PATRON],
        }),
      );
      pulsar('Cerrar reporte');
      await asentar(fixture);

      expect(plano(ventana()?.querySelector('[data-verificacion]'))).toBe(
        'Verificación 1 de 2 conformes Contra 1 patrón vigente',
      );
      expect(plano(ventana()?.querySelector('[data-aviso-fuera-de-tolerancia]'))).toBe(
        'Una lectura quedó fuera de tolerancia. El informe las imprime como no conformes.',
      );
    });

    it('una lectura sin tolerancia no cuenta como conforme: se dice aparte', async () => {
      const sinTolerancia = {
        ...LECTURAS[0],
        secuencia: 3,
        tolerancia: undefined,
        conforme: undefined,
      };
      await abrir(
        reporteCerrable({
          resultado: 'OPERATIVO_CON_RESTRICCIONES',
          lecturas: [...LECTURAS, sinTolerancia],
          patrones: [PATRON],
        }),
      );
      pulsar('Cerrar reporte');
      await asentar(fixture);

      expect(plano(ventana()?.querySelector('[data-conformes]'))).toBe('1 de 2 conformes');
      expect(plano(ventana()?.querySelector('[data-sin-tolerancia]'))).toBe(
        '1 sin tolerancia declarada',
      );
    });

    it('si ninguna lectura tiene tolerancia, dice cuántas son y no habla de conformes', async () => {
      const sinTolerancia = LECTURAS.map((l) => ({
        ...l,
        tolerancia: undefined,
        conforme: undefined,
      }));
      await abrir(reporteCerrable({ lecturas: sinTolerancia, patrones: [PATRON] }));
      pulsar('Cerrar reporte');
      await asentar(fixture);

      expect(plano(ventana()?.querySelector('[data-conformes]'))).toBe('2 lecturas');
      expect(plano(ventana()?.querySelector('[data-verificacion]'))).not.toContain('conforme');
      expect(ventana()?.querySelector('[data-sin-tolerancia]')).toBeNull();
    });

    it('Escape la cierra sin cerrar nada, y el foco vuelve al botón', async () => {
      await abrir(reporteCerrable());
      const abrirla = raiz().querySelector<HTMLButtonElement>('[data-cerrar-reporte]')!;
      abrirla.focus();
      abrirla.click();
      fixture.detectChanges();

      ventana()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      fixture.detectChanges();

      expect(ventana()).toBeNull();
      expect(document.activeElement).toBe(abrirla);
      http.expectNone(urlCerrarReporte(ID_REPORTE));
    });

    it('mientras se cierra, Escape, la equis y «Volver a revisar» no la cierran (R6)', async () => {
      await abrir(reporteCerrable());
      pulsar('Cerrar reporte');
      pulsar('Cerrar el reporte');
      await asentar(fixture);

      ventana()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      ventana()!.querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
      pulsar('Volver a revisar');
      expect(ventana()).not.toBeNull();
      expect(ventana()!.querySelector('[data-cerrar]')?.getAttribute('aria-disabled')).toBe('true');

      const cerrado = reporteCerrable({ estado: 'FINALIZADO', finalizado: '2026-09-27T10:00:00' });
      http.expectOne(urlCerrarReporte(ID_REPORTE)).flush(cerrado);
      await atenderTodo(cerrado);
      expect(ventana()).toBeNull();
    });

    it('apagado, el botón dice por qué con lo que falta', async () => {
      await abrir();

      const boton = raiz().querySelector<HTMLButtonElement>('[data-cerrar-reporte]')!;
      expect(boton.disabled).toBe(true);
      const motivo = raiz().querySelector(`#${boton.getAttribute('aria-describedby')}`);
      expect(motivo?.textContent).toContain('Para cerrarlo hacen falta');
    });
  });

  it('cerrar un reporte deja caducados la hoja de vida y el listado de equipos, porque el servidor les anota el servicio', async () => {
    // El servidor escribe la intervención solo al cerrar; la pantalla tiene que enterarse. Sin esto, la
    // hoja de vida que ya estuviera en caché seguiría diciendo «sin intervenciones» hasta recargar.
    const cache = TestBed.inject(QueryClient);
    // El cliente de pruebas tiene gcTime 0, que borra al instante una consulta sin observadores: sin
    // esto, la hoja de vida sembrada desaparecía antes del cierre y la prueba fallaba por la caché de
    // pruebas, no por el código. La primera versión cayó justo ahí.
    cache.setQueryDefaults(['hoja-de-vida'], { gcTime: Infinity });
    cache.setQueryData(['hoja-de-vida', 'cualquier-equipo'], { servicioTecnico: [] });
    // Y el listado de equipos, que desde el 2026-10-11 enseña el último servicio de cada uno.
    const RESUMEN = ['equipos-de-cliente', 'resumen', { pagina: 0, tamano: 25 }];
    cache.setQueryDefaults(['equipos-de-cliente'], { gcTime: Infinity });
    cache.setQueryData(RESUMEN, { filas: [], total: 0 });
    await abrir(reporteCerrable());

    pulsar('Cerrar reporte');
    pulsar('Cerrar el reporte');
    await asentar(fixture);

    http
      .expectOne(urlCerrarReporte(ID_REPORTE))
      .flush(reporteCerrable({ estado: 'FINALIZADO', finalizado: '2026-09-27T10:00:00' }));
    await asentar(fixture);
    await atenderTodo(reporteCerrable());

    expect(cache.getQueryState(['hoja-de-vida', 'cualquier-equipo'])?.isInvalidated).toBe(true);
    expect(cache.getQueryState(RESUMEN)?.isInvalidated).toBe(true);
  });

  it('un reporte cerrado se lee pero no se escribe, y dice cómo corregirlo', async () => {
    await abrir(
      reporteCerrable({ estado: 'FINALIZADO', finalizado: '2026-09-27T10:00:00' }),
    );

    expect(campo('procedimientos').disabled).toBe(true);
    expect(opcionesDeResultado().every((opcion) => opcion.disabled)).toBe(true);
    expect(texto()).toContain('Para corregirlo se sustituye');
    expect(texto()).toContain('cerrado el 2026-09-27');
    expect(
      [...raiz().querySelectorAll('button')].some((b) =>
        (b.textContent ?? '').includes('Cerrar reporte'),
      ),
    ).toBe(false);
  });

  describe('La firma de quien recibe se da en la orden (2026-12-15)', () => {
    const recibido = () => raiz().querySelector('[data-recibido]');

    it('un borrador no tiene lienzo ni campos de quién recibe', async () => {
      await abrir(reporteCerrable());

      expect(raiz().querySelector('app-lienzo-de-firma')).toBeNull();
      expect(raiz().querySelector('#recibe-nombre')).toBeNull();
      expect(recibido()).toBeNull();
    });

    it('cerrado y sin firma lo dice, con el camino a la orden', async () => {
      await abrir(reporteCerrable({ estado: 'FINALIZADO', finalizado: '2026-12-15T10:00:00' }));

      expect(recibido()?.textContent).toContain('Falta la firma de quien recibe.');
      expect(raiz().querySelector('[data-firmar-en-la-orden]')?.getAttribute('href')).toBe(
        `/ordenes/${ID_ORDEN}`,
      );
    });

    it('firmado por un supervisor, dice quién con su cargo y cuándo', async () => {
      await abrir(
        reporteCerrable({
          estado: 'FINALIZADO',
          finalizado: '2026-12-15T10:00:00',
          firmadoRecibe: '2026-12-15T11:00:00Z',
          idPersonaRecibe: 'p2',
        }),
      );

      expect(recibido()?.textContent).toContain(
        'Firmó el recibido Luis Peña (Ingeniero biomédico) el 15 dic 2026',
      );
      expect(raiz().querySelector('[data-firmar-en-la-orden]')).toBeNull();
    });

    it('firmado por otra persona, dice el nombre que se escribió', async () => {
      await abrir(
        reporteCerrable({
          estado: 'FINALIZADO',
          finalizado: '2026-12-15T10:00:00',
          firmadoRecibe: '2026-12-15T11:00:00Z',
          recibe: { nombre: 'Ana Pérez', cargo: 'Jefe de enfermería' },
        }),
      );

      expect(recibido()?.textContent).toContain(
        'Firmó el recibido Ana Pérez (Jefe de enfermería) el 15 dic 2026',
      );
    });
  });

  it('un reporte retirado tampoco se escribe', async () => {
    await abrir(reporte({ estadoActivo: false }));

    expect(campo('procedimientos').disabled).toBe(true);
    expect(texto()).toContain('Retirado');
  });

  it('quitar un borrador de la orden avisa de que el equipo sale de ella y vuelve a la orden (V50)', async () => {
    const router = TestBed.inject(Router);
    const viaje = vi.spyOn(router, 'navigate');
    await abrir();

    pulsar('Quitar de la orden');
    expect(texto()).toContain('El equipo sale de la orden');
    expect(texto()).toContain('No se borra nada');

    pulsar('Confirmar');
    await asentar(fixture);

    const peticion = http.expectOne(urlReporte(ID_REPORTE));
    expect(peticion.request.method).toBe('DELETE');
    peticion.flush(null);
    await asentar(fixture);

    expect(viaje).toHaveBeenCalledWith(['/ordenes', ID_ORDEN]);
    // Con el borrador salió el equipo de la orden: la orden también se vuelve a pedir (V50).
    expect(http.match(`${URL_ORDENES}/${ID_ORDEN}`).length).toBeGreaterThan(0);
    await atenderTodo();
  });

  describe('Un reporte es lo que pone a su equipo en la orden (V50)', () => {
    const botones = () =>
      [...raiz().querySelectorAll('button')].map((b) => (b.textContent ?? '').trim());

    it('un borrador de una orden sin empezar no se escribe, y dice cuándo se podrá', async () => {
      await abrir(reporte(), orden());

      expect(campo('procedimientos').disabled).toBe(true);
      expect(raiz().querySelector('[data-sin-empezar]')?.textContent).toContain(
        'se llena cuando empiece el trabajo',
      );
      // Pero sí se quita de la orden: es como se saca el equipo antes de empezar.
      expect(botones()).toContain('Quitar de la orden');
    });

    it('un cerrado no se quita de la orden: se sustituye', async () => {
      await abrir(reporteCerrable({ estado: 'FINALIZADO', finalizado: '2026-09-27T10:00:00' }));

      expect(botones()).not.toContain('Quitar de la orden');
      expect(botones()).toContain('Sustituir');
    });

    it('un borrador de una orden ejecutada tampoco sale de ella, aunque se escriba', async () => {
      await abrir(reporte(), orden({ estadoEjecucion: 'EJECUTADA' }));

      expect(botones()).not.toContain('Quitar de la orden');
      expect(campo('procedimientos').disabled).toBe(false);
    });

    it('sustituir pide confirmación, lo pide a su ruta y lleva al borrador nuevo', async () => {
      const router = TestBed.inject(Router);
      const viaje = vi.spyOn(router, 'navigate');
      await abrir(reporteCerrable({ estado: 'FINALIZADO', finalizado: '2026-09-27T10:00:00' }));

      pulsar('Sustituir');
      expect(texto()).toContain('se abre un borrador para el mismo equipo');
      pulsar('Confirmar sustitución');
      await asentar(fixture);

      const peticion = http.expectOne(`${urlReporte(ID_REPORTE)}/replace`);
      expect(peticion.request.method).toBe('POST');
      peticion.flush(reporte({ id: 'r-nuevo' }));
      await asentar(fixture);

      expect(viaje).toHaveBeenCalledWith(['/reportes', 'r-nuevo']);
      // El equipo tiene otro reporte en la orden: la orden se vuelve a pedir.
      expect(http.match(`${URL_ORDENES}/${ID_ORDEN}`).length).toBeGreaterThan(0);
      await atenderTodo();
    });
  });

  it('sin report.write se lee y no se ofrece ninguna escritura', async () => {
    TestBed.resetTestingModule();
    montar(['report.read', 'equipment.read']);
    await abrir(reporteCerrable());

    expect(campo('procedimientos').disabled).toBe(true);
    // «Ver documento» es un botón desde el 2026-12-06 —en el encabezado y en el bloque de tinta—, y leer
    // el informe no es escribir.
    expect(
      [...raiz().querySelectorAll('button')].map((b) => (b.textContent ?? '').trim()),
    ).toEqual(['Ver documento', 'Ver documento']);
  });

  it('nombra al ingeniero y a los supervisores con lo que trae el API, sin la lista de personas (2026-11-02)', async () => {
    // El supervisor que firmó el recibido se nombra con lo que trae el cliente (desde el 2026-12-15 es
    // donde sale: quién recibe ya no se elige en el reporte).
    await abrir(
      reporte({ estado: 'FINALIZADO', firmadoRecibe: '2026-12-15T11:00:00Z', idPersonaRecibe: 'p2' }),
      orden({ estadoEjecucion: 'EN_EJECUCION', idIngeniero: ID_INGENIERO }),
    );

    expect(raiz().textContent).toContain('Ana Ruiz');
    expect(raiz().querySelector('[data-recibido]')?.textContent).toContain('Luis Peña');
  });

  it('si quien firmó el recibido es un supervisor que la ficha no conoce, lo dice sin nombre', async () => {
    await abrir(
      reporte({
        estado: 'FINALIZADO',
        firmadoRecibe: '2026-12-15T11:00:00Z',
        idPersonaRecibe: 'p-desconocida',
      }),
      orden({ estadoEjecucion: 'EN_EJECUCION', idIngeniero: ID_INGENIERO }),
    );

    expect(raiz().querySelector('[data-recibido]')?.textContent).toContain(
      'Firmó el recibido un supervisor del cliente el',
    );
  });

  it('el supervisor del cliente lo lee sin pedir la lista de personas, que respondería 403', async () => {
    // Lo que tiene de verdad el grupo clients (2026-11-02): sin person.read.
    TestBed.resetTestingModule();
    montar(['report.read', 'equipment.read', 'work-order.read', 'client.read']);
    // Sin abrir(): responde a /persons si alguien lo pide, y esta prueba es justo sobre que no se pida.
    fixture.detectChanges();
    await responderA(fixture, http, urlReporte(ID_REPORTE), reporteCerrable());

    http.expectNone(URL_PERSONAS);
    await atenderTodo(reporteCerrable());
  });

  it('un 409 al cerrar se explica en la ventana con el mensaje del catálogo, no con el del servidor', async () => {
    await abrir(reporteCerrable());
    pulsar('Cerrar reporte');
    pulsar('Cerrar el reporte');
    await asentar(fixture);

    http.expectOne(urlCerrarReporte(ID_REPORTE)).flush(
      { code: 'ERR_SERVICE_REPORT_003', message: 'Service report state does not allow it' },
      { status: 409, statusText: 'Conflict' },
    );
    await asentar(fixture);

    const alerta = raiz().querySelector('[data-ventana-de-cierre] [role="alert"]');
    expect(alerta?.textContent).toContain('la verificación completa');
    expect(texto()).not.toContain('Service report state');
  });

  it('una recarga de la caché no pisa lo que se está escribiendo', async () => {
    // Sin la guarda del efecto, cada recarga devolvería el formulario al valor del servidor mientras
    // alguien teclea. Es el mismo defecto que ya apareció editando un cliente.
    //
    // La recarga se provoca invalidando la caché, que es exactamente lo que hace cualquier escritura
    // del módulo. La primera versión de esta prueba se limitaba a llamar a `http.match`, y pasaba en
    // vacío: sin invalidar no hay peticion pendiente que responder, así que el efecto no volvía a
    // correr y la prueba no ejercía nada. Lo delató una mutación -quitar la guarda y verla seguir
    // verde-, que es el tercer caso de este patrón en el proyecto.
    await abrir();
    escribir('diagnostico', 'Lo estoy escribiendo');

    void TestBed.inject(QueryClient).invalidateQueries({ queryKey: ReporteApi.CLAVE });
    await responderA(
      fixture,
      http,
      urlReporte(ID_REPORTE),
      reporte({ diagnostico: 'Lo que tiene el servidor' }),
    );

    expect(campo('diagnostico').value).toBe('Lo estoy escribiendo');
  });
});

import { Component } from '@angular/core';
import { QueryClient } from '@tanstack/angular-query-experimental';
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
  HUMEDAD,
  ID_HUMEDAD_CAL,
  ID_TEMPERATURA_CAL,
  PATRONES_DE_CALIBRACION,
  TEMPERATURA,
  urlCalibracion,
  urlCondiciones,
  urlParametro,
} from '../../../../testing/calibracion';
import {
  ID_REPORTE,
  INGRESO,
  reporte,
  urlCerrarReporte,
  urlReporte,
} from '../../../../testing/reportes';
import {
  urlAsignarAParametro,
  urlCalibracionDelCatalogo,
  urlPatronesDeParametros,
} from '../../../../testing/plantilla-de-calibracion';
import { Calibracion, ReporteDeServicio } from '../../../core/api/tipos';
import { PlantillaDeCalibracionApi } from '../../equipment/plantilla-de-calibracion-api';
import { CalibracionApi } from '../calibracion/calibracion-api';
import { ReporteApi } from '../reporte-api';
import { DetalleReporte } from './detalle-reporte';

const TODAS = [
  'report.read',
  'report.write',
  'equipment.read',
  'work-order.read',
  'client.read',
  'person.read',
];

@Component({ selector: 'app-orden-falsa', template: '' })
class OrdenFalsa {}

/** Una orden de calibración empezada: es la que hace de su reporte una calibración. */
const DE_CALIBRACION = orden({ estadoEjecucion: 'EN_EJECUCION', tipoServicio: 'CALIBRACION' });

/** Un reporte de calibración, como lo marca el servidor. */
const deCalibracion = (cambios: Partial<ReporteDeServicio> = {}) =>
  reporte({ calibracion: true, ...cambios });

/** Lo que el catálogo admite en cada parámetro de la plantilla del tipo del equipo. */
const URL_ADMITIDOS = urlPatronesDeParametros(TIPOS[0].id);

/** Una calibración que el servidor da por completa, sin nada fuera del EMP. */
const COMPLETA = calibracion({ completo: true, faltantes: [], hayNoConforme: false });

/**
 * La ficha de un reporte de calibración (lote 3, 2026-12-11): la captura ocupa el sitio de la tabla de
 * verificación, el resultado sabe de la conformidad que da el servidor y el cierre pasa por su ventana.
 */
describe('Ficha de un reporte de calibración', () => {
  let fixture: ComponentFixture<DetalleReporte>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades: TODAS }),
        provideRouter([{ path: 'ordenes/:id', component: OrdenFalsa }]),
      ],
    });
    fixture = TestBed.createComponent(DetalleReporte);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('id', ID_REPORTE);
  });

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';
  const radio = (valor: string) =>
    raiz().querySelector<HTMLInputElement>(
      `input[type="radio"][name="resultado"][value="${valor}"]`,
    )!;
  const boton = (etiqueta: string) =>
    [...raiz().querySelectorAll<HTMLButtonElement>('button')].find(
      (b) => (b.textContent ?? '').trim() === etiqueta,
    );

  /**
   * Lo que va diciendo una casilla, tic a tic, mientras la respuesta de un guardado llega a la pantalla con los
   * tiempos de verdad de TanStack: la caché avisa a la consulta en un tic posterior al de la mutación.
   */
  async function valoresTicATic(casilla: HTMLInputElement): Promise<string[]> {
    const vistos: string[] = [];
    for (let vuelta = 0; vuelta < 20; vuelta += 1) {
      fixture.detectChanges();
      vistos.push(casilla.value);
      await new Promise((seguir) => setTimeout(seguir, 0));
    }
    fixture.detectChanges();
    vistos.push(casilla.value);

    return vistos;
  }

  let servidos: { reporte: object; calibracion: Calibracion; orden: object };
  /** Cuántas veces se pidió cada dirección: responder lo que no se debió pedir no basta para verlo. */
  let pedidas: Map<string, number>;

  /** Responde a todo lo que la ficha pide, en vueltas, hasta que no quede nada abierto. */
  async function atenderTodo(): Promise<void> {
    for (let vuelta = 0; vuelta < 5; vuelta += 1) {
      const cuerpos: [string, object][] = [
        [urlReporte(ID_REPORTE), servidos.reporte],
        [urlCalibracion(ID_REPORTE), servidos.calibracion],
        [URL_EQUIPOS_DE_CLIENTE, EQUIPOS],
        [URL_MODELOS, MODELOS],
        [URL_EQUIPOS_DE_CATALOGO, EQUIPOS_DE_CATALOGO],
        [URL_TIPOS, TIPOS],
        [URL_PATRONES, PATRONES_DE_CALIBRACION],
        [URL_ADMITIDOS, ADMITIDOS_DE_CALIBRACION],
        // La tabla de verificación de un reporte de antes pregunta lo que admite cada verificación (V60).
        [`${URL_TIPOS}/${TIPOS[0].id}/reference-standards`, []],
        [`${URL_ORDENES}/${ID_ORDEN}`, servidos.orden],
        [URL_CLIENTES, CLIENTES],
        [URL_PERSONAS, PERSONAS],
        [urlSede(ID_SEDE), SEDE],
      ];
      for (const [url, cuerpo] of cuerpos) {
        const pendientes = http.match(url);
        pedidas.set(url, (pedidas.get(url) ?? 0) + pendientes.length);
        pendientes.forEach((peticion) => peticion.flush(cuerpo));
      }
      await asentar(fixture);
    }
  }

  async function abrir(
    datos: object = deCalibracion(),
    laCalibracion: Calibracion = calibracion(),
    laOrden: object = DE_CALIBRACION,
  ): Promise<void> {
    servidos = { reporte: datos, calibracion: laCalibracion, orden: laOrden };
    pedidas = new Map();
    fixture.detectChanges();
    await responderA(fixture, http, urlReporte(ID_REPORTE), datos);
    await atenderTodo();
  }

  it('enseña la captura de la calibración en vez de la tabla de verificación y de los pasos', async () => {
    await abrir();

    expect(raiz().querySelector('h1')?.textContent).toContain('Calibración de');
    expect(texto()).toContain('Condiciones ambientales');
    expect(raiz().querySelector('[data-parametro="par-t"]')).not.toBeNull();
    expect(raiz().querySelector('[data-parametro="par-h"]')).not.toBeNull();
    expect(raiz().querySelector('app-tabla-de-verificacion')).toBeNull();
    expect(raiz().querySelector('#seccion-hecho')).toBeNull();
    expect(boton('Ver informe')).toBeDefined();
    // Las condiciones que ya se tomaron, con coma decimal.
    expect(raiz().querySelector<HTMLInputElement>('#condicion-temperaturaInicial')?.value).toBe(
      '19,7',
    );
  });

  it('un reporte de antes, sin la marca, sigue con su tabla y no pide la calibración', async () => {
    await abrir(reporte(), calibracion(), orden({ estadoEjecucion: 'EN_EJECUCION' }));

    expect(raiz().querySelector('app-tabla-de-verificacion')).not.toBeNull();
    expect(texto()).not.toContain('Condiciones ambientales');
    // Si la hubiera pedido, atenderTodo() la habría respondido sin que nada fallara: se cuenta.
    http.expectNone(urlCalibracion(ID_REPORTE));
    expect(pedidas.get(urlCalibracion(ID_REPORTE)) ?? 0).toBe(0);
  });

  it('las condiciones se guardan solas y van todas juntas', async () => {
    await abrir();
    const final = raiz().querySelector<HTMLInputElement>('#condicion-humedadFinal')!;

    final.value = '57,5';
    final.dispatchEvent(new Event('input'));
    final.dispatchEvent(new Event('change', { bubbles: true }));
    await asentar(fixture);

    const peticion = http.expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) });
    expect(peticion.request.body).toEqual({
      temperaturaInicial: 19.7,
      temperaturaFinal: 19.9,
      humedadInicial: 55,
      humedadFinal: 57.5,
    });
    peticion.flush(calibracion());
    await atenderTodo();
  });

  it('una condición guardada se queda como se escribió, sin pasar por lo que había antes', async () => {
    await abrir();
    const final = raiz().querySelector<HTMLInputElement>('#condicion-humedadFinal')!;

    final.value = '57,50';
    final.dispatchEvent(new Event('input'));
    final.dispatchEvent(new Event('change', { bubbles: true }));
    await asentar(fixture);
    const guardada = calibracion({
      condiciones: { ...calibracion().condiciones, humedadFinal: 57.5 },
    });
    servidos.calibracion = guardada;
    http.expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) }).flush(guardada);

    // Ni un tic con la humedad vacía de antes, ni «57,5» después: el mismo número, como se escribió.
    const vistos = await valoresTicATic(final);
    await atenderTodo();
    expect(new Set(vistos)).toEqual(new Set(['57,50']));
    expect(final.value).toBe('57,50');
  });

  it('las condiciones que el servidor rechaza vuelven a enseñar lo guardado, con el error', async () => {
    await abrir();
    const final = raiz().querySelector<HTMLInputElement>('#condicion-humedadFinal')!;

    final.value = '57,5';
    final.dispatchEvent(new Event('input'));
    final.dispatchEvent(new Event('change', { bubbles: true }));
    await asentar(fixture);
    http
      .expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) })
      .flush({ codigo: 'ERR_VALIDATION' }, { status: 400, statusText: 'Bad Request' });
    await atenderTodo();

    expect(final.value).toBe('');
    expect(raiz().querySelector('[data-condiciones] [role="alert"]')).not.toBeNull();
  });

  it('un rechazo de las condiciones no borra la que se está tecleando', async () => {
    await abrir();
    const final = raiz().querySelector<HTMLInputElement>('#condicion-humedadFinal')!;
    const presion = raiz().querySelector<HTMLInputElement>('#condicion-presion')!;

    final.value = '57,5';
    final.dispatchEvent(new Event('input'));
    final.dispatchEvent(new Event('change', { bubbles: true }));
    await asentar(fixture);
    // Se teclea la presión sin salir de la casilla, mientras el guardado está en vuelo.
    presion.value = '752';
    presion.dispatchEvent(new Event('input'));
    await asentar(fixture);
    http
      .expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) })
      .flush({ codigo: 'ERR_VALIDATION' }, { status: 400, statusText: 'Bad Request' });
    await atenderTodo();

    expect(presion.value).toBe('752');
    expect(raiz().querySelector('[data-condiciones] [role="alert"]')).not.toBeNull();
  });

  describe('si las condiciones no llegan al servidor —la red, un 500—, lo escrito se queda', () => {
    const fallos: [string, (peticion: ReturnType<HttpTestingController['expectOne']>) => void][] = [
      ['sin red', (peticion) => peticion.error(new ProgressEvent('error'))],
      [
        'un 500',
        (peticion) => peticion.flush(null, { status: 500, statusText: 'Internal Server Error' }),
      ],
      // Un 401 —la sesión caducó— o un 429 —demasiadas peticiones— no juzgan lo mandado.
      ['un 401', (peticion) => peticion.flush(null, { status: 401, statusText: 'Unauthorized' })],
      [
        'un 429',
        (peticion) => peticion.flush(null, { status: 429, statusText: 'Too Many Requests' }),
      ],
    ];

    for (const [nombre, fallar] of fallos) {
      it(`${nombre}: no vuelven a lo guardado, dicen el error y la siguiente salida las manda`, async () => {
        await abrir();
        const final = raiz().querySelector<HTMLInputElement>('#condicion-humedadFinal')!;
        const presion = raiz().querySelector<HTMLInputElement>('#condicion-presion')!;

        final.value = '57,5';
        final.dispatchEvent(new Event('input'));
        final.dispatchEvent(new Event('change', { bubbles: true }));
        await asentar(fixture);
        fallar(http.expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) }));
        await atenderTodo();

        expect(final.value).toBe('57,5');
        expect(raiz().querySelector('[data-condiciones] [role="alert"]')).not.toBeNull();

        presion.value = '752';
        presion.dispatchEvent(new Event('input'));
        presion.dispatchEvent(new Event('change', { bubbles: true }));
        await asentar(fixture);
        const reintento = http.expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) });
        expect(reintento.request.body).toEqual({
          temperaturaInicial: 19.7,
          temperaturaFinal: 19.9,
          humedadInicial: 55,
          humedadFinal: 57.5,
          presion: 752,
        });
        reintento.flush(calibracion());
        await atenderTodo();
      });
    }
  });

  describe('«Volver a guardar» las condiciones, tras un fallo que el servidor no decidió', () => {
    const alerta = () => raiz().querySelector('[data-condiciones] [role="alert"]');
    const volverAGuardar = () =>
      raiz().querySelector<HTMLButtonElement>(
        '[data-condiciones] [role="alert"] button[data-volver-a-guardar]',
      );
    async function cambiarHumedadFinal(): Promise<void> {
      const final = raiz().querySelector<HTMLInputElement>('#condicion-humedadFinal')!;
      final.value = '57,5';
      final.dispatchEvent(new Event('input'));
      final.dispatchEvent(new Event('change', { bubbles: true }));
      await asentar(fixture);
    }
    const SIN_RED =
      'No se pudo guardar: no hay conexión o el servidor falló. Lo escrito sigue aquí, sin guardar.';
    const fallos: [
      string,
      (peticion: ReturnType<HttpTestingController['expectOne']>) => void,
      string,
    ][] = [
      ['sin red', (peticion) => peticion.error(new ProgressEvent('error')), SIN_RED],
      [
        'un 500',
        (peticion) => peticion.flush(null, { status: 500, statusText: 'Internal Server Error' }),
        SIN_RED,
      ],
      // Un 401 —la sesión caducó—, un 408 o un 429 —demasiadas peticiones— no juzgan lo mandado. El 401 se
      // dice aparte: reintentar sirve si la sesión ya se renovó, y si no hay que volver a entrar.
      [
        'un 401',
        (peticion) => peticion.flush(null, { status: 401, statusText: 'Unauthorized' }),
        'Su sesión expiró: vuelva a iniciar sesión; lo escrito sigue aquí, sin guardar.',
      ],
      [
        'un 408',
        (peticion) => peticion.flush(null, { status: 408, statusText: 'Request Timeout' }),
        SIN_RED,
      ],
      [
        'un 429',
        (peticion) => peticion.flush(null, { status: 429, statusText: 'Too Many Requests' }),
        SIN_RED,
      ],
    ];

    for (const [nombre, fallar, aviso] of fallos) {
      it(`${nombre}: el aviso lo ofrece, manda lo mismo sin salir de ninguna casilla y al guardarse desaparece`, async () => {
        await abrir();
        await cambiarHumedadFinal();
        const primero = http.expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) });
        const mandado = primero.request.body;
        fallar(primero);
        await atenderTodo();

        expect(alerta()?.querySelector('p')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(aviso);
        expect(volverAGuardar()?.textContent?.trim()).toBe('Volver a guardar');

        volverAGuardar()!.click();
        await asentar(fixture);
        const reintento = http.expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) });
        expect(reintento.request.body).toEqual(mandado);
        // Mientras va, el aviso sigue y el botón no se puede volver a pulsar.
        expect(volverAGuardar()?.getAttribute('aria-disabled')).toBe('true');

        reintento.flush(calibracion());
        await atenderTodo();
        expect(alerta()).toBeNull();
        expect(volverAGuardar()).toBeNull();
      });
    }

    it('el botón no suelta el foco mientras va, y lo que se dice en cada intento se anuncia', async () => {
      const estadoDelReintento = () =>
        raiz()
          .querySelector(
            '[data-condiciones] [role="alert"] + [role="status"][data-estado-del-reintento]',
          )
          ?.textContent?.trim();
      await abrir();
      await cambiarHumedadFinal();
      http
        .expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) })
        .error(new ProgressEvent('error'));
      await atenderTodo();
      // Al lado del aviso y no dentro: un estado dentro de un aviso atómico se releería con él.
      expect(estadoDelReintento()).toBe('');
      expect(alerta()?.querySelector('[role="status"]')).toBeNull();

      const boton = volverAGuardar()!;
      boton.focus();
      boton.click();
      await asentar(fixture);
      expect(boton.disabled).toBe(false);
      expect(document.activeElement).toBe(boton);
      expect(estadoDelReintento()).toBe('Guardando…');
      // El «Guardando…» de debajo de las condiciones calla: lo dice el aviso, una sola vez.
      expect(
        [...raiz().querySelectorAll('[data-condiciones] [role="status"]')].filter(
          (estado) => estado.textContent?.trim() === 'Guardando…',
        ).length,
      ).toBe(1);

      // Un segundo clic mientras va no manda nada; el fallo sí se dice.
      boton.click();
      await asentar(fixture);
      http
        .expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) })
        .error(new ProgressEvent('error'));
      await atenderTodo();
      expect(estadoDelReintento()).toBe('Sigue sin guardarse.');
      expect(document.activeElement).toBe(boton);

      // Y al guardarse el aviso se va con el botón: el foco va al título de las condiciones.
      boton.click();
      await asentar(fixture);
      http.expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) }).flush(calibracion());
      await atenderTodo();
      expect(alerta()).toBeNull();
      expect(document.activeElement).toBe(raiz().querySelector('#seccion-condiciones'));
    });

    it('un 403 dice que no hay permiso, sin ofrecer volver a guardar: lo escrito se queda', async () => {
      await abrir();
      await cambiarHumedadFinal();
      http
        .expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) })
        .flush(null, { status: 403, statusText: 'Forbidden' });
      await atenderTodo();

      expect(alerta()?.querySelector('p')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
        'No tiene permiso para guardar estas condiciones.',
      );
      expect(raiz().querySelector('[data-condiciones] button[data-volver-a-guardar]')).toBeNull();
      expect(raiz().querySelector<HTMLInputElement>('#condicion-humedadFinal')!.value).toBe('57,5');
    });

    it('tras un rechazo del servidor —un 400— no se ofrece, aunque quede algo sin guardar', async () => {
      await abrir();
      await cambiarHumedadFinal();
      // Se teclea la presión mientras el guardado va: queda algo pendiente tras el rechazo.
      const presion = raiz().querySelector<HTMLInputElement>('#condicion-presion')!;
      presion.value = '752';
      presion.dispatchEvent(new Event('input'));
      await asentar(fixture);
      http
        .expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) })
        .flush({ codigo: 'ERR_VALIDATION' }, { status: 400, statusText: 'Bad Request' });
      await atenderTodo();

      expect(presion.value).toBe('752');
      expect(alerta()).not.toBeNull();
      expect(raiz().querySelector('[data-condiciones] button[data-volver-a-guardar]')).toBeNull();
    });

    it('con una condición mal escrita no manda nada, como al salir de una casilla', async () => {
      await abrir();
      await cambiarHumedadFinal();
      http
        .expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) })
        .error(new ProgressEvent('error'));
      await atenderTodo();
      const presion = raiz().querySelector<HTMLInputElement>('#condicion-presion')!;
      presion.value = 'abc';
      presion.dispatchEvent(new Event('input'));
      await asentar(fixture);

      volverAGuardar()!.click();
      await asentar(fixture);

      http.expectNone({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) });
    });

    it('un «Volver a guardar» que no manda nada no se recuerda: el guardado siguiente no mueve el foco', async () => {
      await abrir();
      await cambiarHumedadFinal();
      http
        .expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) })
        .error(new ProgressEvent('error'));
      await atenderTodo();
      const presion = raiz().querySelector<HTMLInputElement>('#condicion-presion')!;
      presion.value = 'abc';
      presion.dispatchEvent(new Event('input'));
      await asentar(fixture);

      // Con la presión mal escrita, el botón pulsado desde el teclado no manda nada.
      const boton = volverAGuardar()!;
      boton.focus();
      boton.click();
      await asentar(fixture);
      http.expectNone({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) });

      // Se corrige, se sale de la casilla y el foco queda fuera de todo: el guardado sale bien.
      presion.focus();
      presion.value = '752';
      presion.dispatchEvent(new Event('input'));
      presion.dispatchEvent(new Event('change', { bubbles: true }));
      presion.blur();
      await asentar(fixture);
      http.expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) }).flush(calibracion());
      await atenderTodo();

      // El botón se fue, pero no lo pulsó este guardado: el foco no se lleva a ningún sitio.
      expect(volverAGuardar()).toBeNull();
      expect(document.activeElement).toBe(document.body);
    });

    it('el aviso dice qué pasó y el botón dice qué vuelve a guardar', async () => {
      await abrir();
      await cambiarHumedadFinal();
      http
        .expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) })
        .error(new ProgressEvent('error'));
      await atenderTodo();

      expect(alerta()?.querySelector('p')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
        'No se pudo guardar: no hay conexión o el servidor falló. Lo escrito sigue aquí, sin guardar.',
      );
      expect(volverAGuardar()?.getAttribute('aria-label')).toBe(
        'Volver a guardar las condiciones ambientales',
      );
    });

    it('un guardado que sale bien quita el botón aunque quede una condición tecleada sin guardar', async () => {
      await abrir();
      await cambiarHumedadFinal();
      http
        .expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) })
        .error(new ProgressEvent('error'));
      await atenderTodo();

      volverAGuardar()!.click();
      await asentar(fixture);
      // Se teclea la presión sin salir de la casilla mientras el reintento va.
      const presion = raiz().querySelector<HTMLInputElement>('#condicion-presion')!;
      presion.value = '752';
      presion.dispatchEvent(new Event('input'));
      await asentar(fixture);
      http.expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) }).flush(calibracion());
      await atenderTodo();

      expect(volverAGuardar()).toBeNull();
      expect(alerta()).toBeNull();
      expect(presion.value).toBe('752');
    });

    it('si el reporte se cierra entretanto, no se ofrece', async () => {
      await abrir();
      await cambiarHumedadFinal();
      http
        .expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) })
        .error(new ProgressEvent('error'));
      await atenderTodo();
      expect(volverAGuardar()).not.toBeNull();

      // Otra pestaña lo cierra, y la ficha lo vuelve a pedir.
      servidos.reporte = deCalibracion({
        ...INGRESO,
        estado: 'FINALIZADO',
        procedimientos: 'Limpieza',
        resultado: 'OPERATIVO',
      });
      void TestBed.inject(QueryClient).invalidateQueries({
        queryKey: ReporteApi.claveDetalle(ID_REPORTE),
      });
      await atenderTodo();

      expect(raiz().querySelector('[data-condiciones] button[data-volver-a-guardar]')).toBeNull();
      expect(raiz().querySelector<HTMLInputElement>('#condicion-humedadFinal')!.disabled).toBe(
        true,
      );
    });

    it('un 400 tras un fallo de red: el botón se va y las condiciones vuelven a lo guardado', async () => {
      await abrir();
      await cambiarHumedadFinal();
      http
        .expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) })
        .error(new ProgressEvent('error'));
      await atenderTodo();

      volverAGuardar()!.click();
      await asentar(fixture);
      http
        .expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) })
        .flush({ codigo: 'ERR_VALIDATION' }, { status: 400, statusText: 'Bad Request' });
      await atenderTodo();

      expect(volverAGuardar()).toBeNull();
      expect(alerta()).not.toBeNull();
      expect(alerta()?.textContent).not.toContain('Lo escrito sigue aquí');
      expect(raiz().querySelector<HTMLInputElement>('#condicion-humedadFinal')!.value).toBe('');
    });

    it('un 400 tras un fallo de red, con una condición tecleada entretanto, tampoco lo ofrece', async () => {
      await abrir();
      await cambiarHumedadFinal();
      http
        .expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) })
        .error(new ProgressEvent('error'));
      await atenderTodo();

      volverAGuardar()!.click();
      await asentar(fixture);
      const presion = raiz().querySelector<HTMLInputElement>('#condicion-presion')!;
      presion.value = '752';
      presion.dispatchEvent(new Event('input'));
      await asentar(fixture);
      http
        .expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) })
        .flush({ codigo: 'ERR_VALIDATION' }, { status: 400, statusText: 'Bad Request' });
      await atenderTodo();

      expect(presion.value).toBe('752');
      expect(volverAGuardar()).toBeNull();
      expect(alerta()?.textContent).not.toContain('Lo escrito sigue aquí');
    });
  });

  describe('los parámetros dentro de la ficha: guardar y volver a guardar', () => {
    /** La humedad ya con resolución: así empieza desplegada, junto a la temperatura. */
    const CON_DOS = calibracion({ parametros: [TEMPERATURA, { ...HUMEDAD, resolucion: 1 }] });
    const boton = (idParametro: string) =>
      raiz().querySelector<HTMLButtonElement>(
        `[data-parametro="${idParametro}"] button[data-volver-a-guardar]`,
      );
    const lectura = (nombre: string) =>
      raiz().querySelector<HTMLInputElement>(`input[aria-label="${nombre}"]`)!;
    async function escribir(casilla: HTMLInputElement, valor: string): Promise<void> {
      casilla.value = valor;
      casilla.dispatchEvent(new Event('input'));
      casilla.dispatchEvent(new Event('change', { bubbles: true }));
      await asentar(fixture);
    }

    it('un parámetro que no es el primero empieza desplegado si ya tiene lecturas o la lectura del patrón', async () => {
      const [x1, x2] = HUMEDAD.pruebas![0].puntos!;
      const conLectura = (punto: typeof x1) =>
        calibracion({
          parametros: [
            TEMPERATURA,
            {
              ...HUMEDAD,
              resolucion: undefined,
              resolucionAnterior: undefined,
              pruebas: [{ ...HUMEDAD.pruebas![0], puntos: [punto, x2] }],
            },
          ],
        });
      const abrirHumedad = () =>
        raiz().querySelector('button[aria-label="Abrir Humedad relativa"]');

      await abrir(deCalibracion(), conLectura({ ...x1, lecturas: [{ secuencia: 1, valor: 31 }] }));
      expect(abrirHumedad()).toBeNull();
    });

    it('un parámetro que no es el primero empieza desplegado si solo tiene la lectura del patrón', async () => {
      const [x1, x2] = HUMEDAD.pruebas![0].puntos!;
      await abrir(
        deCalibracion(),
        calibracion({
          parametros: [
            TEMPERATURA,
            {
              ...HUMEDAD,
              resolucion: undefined,
              resolucionAnterior: undefined,
              pruebas: [{ ...HUMEDAD.pruebas![0], puntos: [{ ...x1, lecturaPatron: 29.6 }, x2] }],
            },
          ],
        }),
      );

      expect(raiz().querySelector('button[aria-label="Abrir Humedad relativa"]')).toBeNull();
    });

    it('cada uno reintenta solo lo suyo, y el otro sigue ofreciéndolo', async () => {
      await abrir(deCalibracion(), CON_DOS);
      await escribir(lectura('Lectura del equipo en el punto X3 de Temperatura'), '20,0');
      http
        .expectOne({ method: 'PATCH', url: urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL) })
        .error(new ProgressEvent('error'));
      await atenderTodo();
      await escribir(lectura('Lectura del equipo en el punto X1 de Humedad relativa'), '31');
      http
        .expectOne({ method: 'PATCH', url: urlParametro(ID_REPORTE, ID_HUMEDAD_CAL) })
        .flush(null, { status: 503, statusText: 'Service Unavailable' });
      await atenderTodo();

      expect(boton(ID_TEMPERATURA_CAL)?.getAttribute('aria-label')).toBe(
        'Volver a guardar las lecturas de Temperatura',
      );
      expect(boton(ID_HUMEDAD_CAL)?.getAttribute('aria-label')).toBe(
        'Volver a guardar las lecturas de Humedad relativa',
      );

      boton(ID_HUMEDAD_CAL)!.click();
      await asentar(fixture);
      http.expectNone(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL));
      const humedad = http.expectOne({
        method: 'PATCH',
        url: urlParametro(ID_REPORTE, ID_HUMEDAD_CAL),
      });
      expect(humedad.request.body).toEqual({
        resolucion: 1,
        puntos: [{ idPunto: 'ph-1', lecturas: [{ secuencia: 1, valor: 31 }] }],
      });
      // Solo el botón del que va se desactiva.
      expect(boton(ID_HUMEDAD_CAL)?.getAttribute('aria-disabled')).toBe('true');
      expect(boton(ID_TEMPERATURA_CAL)?.hasAttribute('aria-disabled')).toBe(false);
      humedad.flush(CON_DOS);
      await atenderTodo();

      expect(boton(ID_HUMEDAD_CAL)).toBeNull();
      expect(boton(ID_TEMPERATURA_CAL)).not.toBeNull();
      expect(lectura('Lectura del equipo en el punto X3 de Temperatura').value).toBe('20,0');

      boton(ID_TEMPERATURA_CAL)!.click();
      await asentar(fixture);
      http.expectNone(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));
      http
        .expectOne({ method: 'PATCH', url: urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL) })
        .flush(CON_DOS);
      await atenderTodo();
      expect(boton(ID_TEMPERATURA_CAL)).toBeNull();
    });

    it('un 409 —otra pestaña cerró el reporte— vuelve a pedirlo, y la captura pasa a ser de solo lectura', async () => {
      await abrir(deCalibracion(), CON_DOS);
      await escribir(lectura('Lectura del equipo en el punto X1 de Humedad relativa'), '31');
      // Lo que el servidor tiene ya: el reporte cerrado, con su calibración congelada.
      servidos.reporte = deCalibracion({
        ...INGRESO,
        estado: 'FINALIZADO',
        procedimientos: 'Limpieza',
        resultado: 'OPERATIVO',
      });
      servidos.calibracion = { ...CON_DOS, estado: 'FINALIZADO', congelado: true };
      pedidas = new Map();
      http
        .expectOne({ method: 'PATCH', url: urlParametro(ID_REPORTE, ID_HUMEDAD_CAL) })
        .flush({ codigo: 'ERR_SERVICE_REPORT_003' }, { status: 409, statusText: 'Conflict' });
      await atenderTodo();

      expect(pedidas.get(urlReporte(ID_REPORTE))).toBe(1);
      const casillas = [
        ...raiz().querySelectorAll<HTMLInputElement>(
          '[data-condiciones] input, app-bloque-de-parametro input',
        ),
      ];
      expect(casillas.length).toBeGreaterThan(0);
      expect(casillas.every((casilla) => casilla.disabled)).toBe(true);
    });

    it('un 404 —la plantilla quitó el parámetro— vuelve a pedir la calibración, y el bloque se va', async () => {
      await abrir(deCalibracion(), CON_DOS);
      await escribir(lectura('Lectura del equipo en el punto X1 de Humedad relativa'), '31');
      servidos.calibracion = calibracion({ parametros: [TEMPERATURA] });
      pedidas = new Map();
      http
        .expectOne({ method: 'PATCH', url: urlParametro(ID_REPORTE, ID_HUMEDAD_CAL) })
        .flush({ codigo: 'ERR_SERVICE_REPORT_001' }, { status: 404, statusText: 'Not Found' });
      await atenderTodo();

      expect(pedidas.get(urlCalibracion(ID_REPORTE))).toBe(1);
      expect(raiz().querySelector(`[data-parametro="${ID_HUMEDAD_CAL}"]`)).toBeNull();
      expect(raiz().querySelector(`[data-parametro="${ID_TEMPERATURA_CAL}"]`)).not.toBeNull();
    });

    it('una recarga vieja en vuelo durante el reintento no devuelve el bloque a lo de antes', async () => {
      await abrir(deCalibracion(), CON_DOS);
      const x3 = lectura('Lectura del equipo en el punto X3 de Temperatura');
      await escribir(x3, '20,0');
      http
        .expectOne({ method: 'PATCH', url: urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL) })
        .error(new ProgressEvent('error'));
      await atenderTodo();

      // Algo caduca la calibración —volver a la pestaña— y la recarga sale antes que el reintento.
      void TestBed.inject(QueryClient).invalidateQueries({
        queryKey: CalibracionApi.clave(ID_REPORTE),
      });
      await asentar(fixture);
      const vieja = http.expectOne({ method: 'GET', url: urlCalibracion(ID_REPORTE) });

      boton(ID_TEMPERATURA_CAL)!.click();
      await asentar(fixture);
      const [x1, x2, x3Plantilla] = TEMPERATURA.pruebas![0].puntos!;
      const conX3 = calibracion({
        parametros: [
          {
            ...TEMPERATURA,
            pruebas: [
              {
                ...TEMPERATURA.pruebas![0],
                puntos: [x1, x2, { ...x3Plantilla, lecturas: [{ secuencia: 1, valor: 20 }] }],
              },
              TEMPERATURA.pruebas![1],
            ],
          },
          { ...HUMEDAD, resolucion: 1 },
        ],
      });
      servidos.calibracion = conX3;
      http
        .expectOne({ method: 'PATCH', url: urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL) })
        .flush(conX3);
      await asentar(fixture);
      // La recarga vieja llega después: trae la calibración sin la lectura.
      vieja.flush(CON_DOS);
      await atenderTodo();

      expect(x3.value).toBe('20,0');
      expect(boton(ID_TEMPERATURA_CAL)).toBeNull();
    });

    it('una lectura guardada se queda como se escribió, sin pasar por lo que había antes', async () => {
      await abrir(deCalibracion(), CON_DOS);
      const x1 = lectura('Lectura del equipo en el punto X1 de Humedad relativa');
      await escribir(x1, '31,0');
      const peticion = http.expectOne({
        method: 'PATCH',
        url: urlParametro(ID_REPORTE, ID_HUMEDAD_CAL),
      });
      expect(peticion.request.body.puntos).toEqual([
        { idPunto: 'ph-1', lecturas: [{ secuencia: 1, valor: 31 }] },
      ]);
      const [ph1, ph2] = HUMEDAD.pruebas![0].puntos!;
      const con31 = calibracion({
        parametros: [
          TEMPERATURA,
          {
            ...HUMEDAD,
            resolucion: 1,
            pruebas: [
              {
                ...HUMEDAD.pruebas![0],
                puntos: [{ ...ph1, lecturas: [{ secuencia: 1, valor: 31 }] }, ph2],
              },
            ],
          },
        ],
      });
      servidos.calibracion = con31;
      peticion.flush(con31);

      // El servidor guardó 31, que es lo escrito: «31,0» se queda, como «19,0» no se vuelve «19» al guardarse.
      // Nunca la casilla vacía de la calibración de antes, ni un «31» que la reescribe.
      const vistos = await valoresTicATic(x1);
      await atenderTodo();
      expect(new Set(vistos)).toEqual(new Set(['31,0']));
      expect(x1.value).toBe('31,0');
    });

    it('cambiar la resolución reescribe con sus decimales las lecturas que se ven', async () => {
      await abrir(deCalibracion(), CON_DOS);
      const resolucion = raiz().querySelector<HTMLInputElement>(
        `#parametro-${ID_TEMPERATURA_CAL}-resolucion`,
      )!;
      await escribir(resolucion, '0,010');
      const peticion = http.expectOne({
        method: 'PATCH',
        url: urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL),
      });
      expect(peticion.request.body.resolucion).toBe(0.01);
      const conCentesimas = calibracion({
        parametros: [
          { ...TEMPERATURA, resolucion: 0.01 },
          { ...HUMEDAD, resolucion: 1 },
        ],
      });
      servidos.calibracion = conCentesimas;
      peticion.flush(conCentesimas);
      await atenderTodo();

      expect(lectura('Equipo, toma 1 del punto R1 de Temperatura').value).toBe('19,00');
      expect(lectura('Lectura del patrón en el punto X1 de Temperatura').value).toBe('15,20');
      // Y la resolución, el mismo número que se escribió, se queda como se escribió.
      expect(resolucion.value).toBe('0,010');
    });

    it('tras guardar, la calibración más nueva de otra pestaña se sigue: el bloque no se queda en la respuesta', async () => {
      await abrir(deCalibracion(), CON_DOS);
      const x1 = lectura('Lectura del equipo en el punto X1 de Humedad relativa');
      await escribir(x1, '31,0');
      const [ph1, ph2] = HUMEDAD.pruebas![0].puntos!;
      const humedadCon = (lecturasX2: { secuencia: number; valor: number }[]) =>
        calibracion({
          parametros: [
            TEMPERATURA,
            {
              ...HUMEDAD,
              resolucion: 1,
              pruebas: [
                {
                  ...HUMEDAD.pruebas![0],
                  puntos: [
                    { ...ph1, lecturas: [{ secuencia: 1, valor: 31 }] },
                    { ...ph2, lecturas: lecturasX2 },
                  ],
                },
              ],
            },
          ],
        });
      servidos.calibracion = humedadCon([]);
      http
        .expectOne({ method: 'PATCH', url: urlParametro(ID_REPORTE, ID_HUMEDAD_CAL) })
        .flush(servidos.calibracion);
      await atenderTodo();
      expect(x1.value).toBe('31,0');

      // Otra pestaña guarda X2, y al volver a esta la calibración se pide otra vez.
      servidos.calibracion = humedadCon([{ secuencia: 1, valor: 62 }]);
      void TestBed.inject(QueryClient).invalidateQueries({
        queryKey: CalibracionApi.clave(ID_REPORTE),
      });
      await atenderTodo();

      expect(lectura('Lectura del equipo en el punto X2 de Humedad relativa').value).toBe('62');
      expect(x1.value).toBe('31,0');
    });
  });

  it('tras guardar las condiciones, las más nuevas de otra pestaña se siguen', async () => {
    await abrir();
    const final = raiz().querySelector<HTMLInputElement>('#condicion-humedadFinal')!;
    final.value = '57,50';
    final.dispatchEvent(new Event('input'));
    final.dispatchEvent(new Event('change', { bubbles: true }));
    await asentar(fixture);
    const guardada = calibracion({
      condiciones: { ...calibracion().condiciones, humedadFinal: 57.5 },
    });
    servidos.calibracion = guardada;
    http.expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) }).flush(guardada);
    await atenderTodo();
    expect(final.value).toBe('57,50');

    // Otra pestaña corrige la temperatura inicial; al volver, la calibración se pide otra vez.
    servidos.calibracion = calibracion({
      condiciones: { ...guardada.condiciones, temperaturaInicial: 20.1 },
    });
    void TestBed.inject(QueryClient).invalidateQueries({
      queryKey: CalibracionApi.clave(ID_REPORTE),
    });
    await atenderTodo();

    expect(raiz().querySelector<HTMLInputElement>('#condicion-temperaturaInicial')?.value).toBe(
      '20,1',
    );
    expect(final.value).toBe('57,50');
  });

  it('una humedad fuera de 0 a 100 se señala y no se manda', async () => {
    await abrir();
    const final = raiz().querySelector<HTMLInputElement>('#condicion-humedadFinal')!;

    final.value = '157';
    final.dispatchEvent(new Event('input'));
    final.dispatchEvent(new Event('change', { bubbles: true }));
    await asentar(fixture);

    http.expectNone(urlCondiciones(ID_REPORTE));
    expect(final.getAttribute('aria-invalid')).toBe('true');
    expect(final.getAttribute('aria-describedby')).toBe('error-humedadFinal');
    expect(texto()).toContain('La humedad relativa va de 0 a 100');
  });

  it('«Cómo queda el equipo» se numera después del último parámetro', async () => {
    await abrir(
      deCalibracion(),
      calibracion({ parametros: [TEMPERATURA, { ...HUMEDAD, resolucion: 1 }] }),
    );
    const titulo = [...raiz().querySelectorAll('h2')].find((h) =>
      h.textContent?.includes('Cómo queda el equipo'),
    )!;

    expect(titulo.querySelector('span[aria-hidden="true"]')?.textContent?.trim()).toBe('5');
  });

  it('las condiciones se rotulan con su unidad, y guardadas lo dicen', async () => {
    await abrir();
    expect(raiz().querySelector('label[for="condicion-presion"]')?.textContent?.trim()).toBe(
      'Presión (hPa)',
    );

    const presion = raiz().querySelector<HTMLInputElement>('#condicion-presion')!;
    presion.value = '752';
    presion.dispatchEvent(new Event('input'));
    presion.dispatchEvent(new Event('change', { bubbles: true }));
    await asentar(fixture);
    http.expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) }).flush(calibracion());
    await atenderTodo();

    expect(raiz().querySelector('[data-condiciones] [role="status"]')?.textContent?.trim()).toBe(
      'Guardadas.',
    );
  });

  it('cada parámetro se numera después de las condiciones', async () => {
    await abrir(
      deCalibracion(),
      calibracion({ parametros: [TEMPERATURA, { ...HUMEDAD, resolucion: 1 }] }),
    );
    const numero = (id: string) =>
      raiz().querySelector(`#parametro-${id} span[aria-hidden="true"]`)?.textContent?.trim();
    const condiciones = raiz()
      .querySelector('#seccion-condiciones span[aria-hidden="true"]')
      ?.textContent?.trim();

    expect([condiciones, numero(ID_TEMPERATURA_CAL), numero(ID_HUMEDAD_CAL)]).toEqual([
      '2',
      '3',
      '4',
    ]);
  });

  it('una humedad negativa se señala, y una de exactamente 100 se manda', async () => {
    await abrir();
    const final = raiz().querySelector<HTMLInputElement>('#condicion-humedadFinal')!;

    final.value = '-1';
    final.dispatchEvent(new Event('input'));
    final.dispatchEvent(new Event('change', { bubbles: true }));
    await asentar(fixture);
    http.expectNone(urlCondiciones(ID_REPORTE));
    expect(texto()).toContain('La humedad relativa va de 0 a 100');

    final.value = '100';
    final.dispatchEvent(new Event('input'));
    final.dispatchEvent(new Event('change', { bubbles: true }));
    await asentar(fixture);
    const peticion = http.expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) });
    expect(peticion.request.body.humedadFinal).toBe(100);
    expect(texto()).not.toContain('La humedad relativa va de 0 a 100');
    peticion.flush(calibracion());
    await atenderTodo();
  });

  describe('la ventana de los patrones de un parámetro', () => {
    const ventana = () => raiz().querySelector<HTMLElement>('[data-ventana-de-patrones]');
    /** La humedad con resolución, para que empiece desplegada y su botón se vea. */
    const conHumedad = (cambios: Partial<typeof HUMEDAD> = {}) =>
      calibracion({ parametros: [TEMPERATURA, { ...HUMEDAD, resolucion: 1, ...cambios }] });
    const elegirPara = (nombre: string) =>
      raiz().querySelector<HTMLButtonElement>(
        `button[aria-label="Elegir el patrón de ${nombre}"]`,
      )!;

    it('ofrece los que el catálogo admite para ese parámetro, no los de otro', async () => {
      await abrir(deCalibracion(), conHumedad());
      elegirPara('Humedad relativa').click();
      await atenderTodo();

      expect(
        [...ventana()!.querySelectorAll('[data-opcion]')].map((o) => o.getAttribute('data-opcion')),
      ).toEqual(['pat-ta218b']);
    });

    it('al cerrarla, el foco vuelve al botón que la abrió', async () => {
      await abrir(deCalibracion(), conHumedad());
      const boton = elegirPara('Humedad relativa');
      boton.focus();
      boton.click();
      await atenderTodo();

      ventana()!.querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
      await asentar(fixture);

      expect(ventana()).toBeNull();
      expect(document.activeElement).toBe(boton);
    });

    it('abierta, sigue a la calibración: si llega con el patrón ya puesto, sale marcado', async () => {
      await abrir(deCalibracion(), conHumedad());
      elegirPara('Humedad relativa').click();
      await atenderTodo();
      expect(
        ventana()!.querySelector<HTMLInputElement>('[data-opcion="pat-ta218b"] input')!.checked,
      ).toBe(false);

      // Otra pestaña le pone el patrón: la calibración que llega ya lo trae.
      servidos = {
        ...servidos,
        calibracion: conHumedad({ patrones: [TEMPERATURA.patrones![0]] }),
      };
      void TestBed.inject(QueryClient).invalidateQueries({
        queryKey: CalibracionApi.clave(ID_REPORTE),
      });
      await atenderTodo();

      expect(
        ventana()!.querySelector<HTMLInputElement>('[data-opcion="pat-ta218b"] input')!.checked,
      ).toBe(true);
    });
  });

  it('el primer parámetro empieza desplegado aunque no tenga nada', async () => {
    await abrir(
      deCalibracion(),
      calibracion({
        parametros: [
          { ...HUMEDAD, resolucion: undefined, resolucionAnterior: undefined },
          TEMPERATURA,
        ],
      }),
    );

    expect(raiz().querySelector('button[aria-label="Abrir Humedad relativa"]')).toBeNull();
  });

  it('una condición mal escrita se señala al salir de la casilla, no a cada tecla', async () => {
    await abrir();
    const final = raiz().querySelector<HTMLInputElement>('#condicion-humedadFinal')!;

    final.value = '57,';
    final.dispatchEvent(new Event('input'));
    await asentar(fixture);
    expect(final.hasAttribute('aria-invalid')).toBe(false);
    expect(texto()).not.toContain('Escriba un número');

    final.dispatchEvent(new Event('change', { bubbles: true }));
    await asentar(fixture);
    expect(final.getAttribute('aria-invalid')).toBe('true');
    expect(texto()).toContain('Escriba un número');
    http.expectNone(urlCondiciones(ID_REPORTE));
  });

  describe('cómo queda el equipo', () => {
    it('con un punto fuera del EMP, «Operativo» no se puede elegir, y se dice antes de pulsar', async () => {
      await abrir();

      expect(radio('OPERATIVO').disabled).toBe(true);
      expect(radio('OPERATIVO_CON_RESTRICCIONES').disabled).toBe(false);
      expect(radio('FUERA_DE_SERVICIO').disabled).toBe(false);
      expect(raiz().querySelector('[data-aviso-operativo]')?.textContent).toContain(
        'Un punto quedó fuera del error máximo permitido',
      );
      expect(radio('OPERATIVO').getAttribute('aria-describedby')).toBe('operativo-vetado');
    });

    it('sin puntos fuera del EMP, «Operativo» se elige como los otros', async () => {
      await abrir(deCalibracion(), COMPLETA);

      expect(radio('OPERATIVO').disabled).toBe(false);
      expect(raiz().querySelector('[data-aviso-operativo]')).toBeNull();
    });

    it('fuera de servicio dice qué deja de pedir y qué sigue pidiendo, y se guarda', async () => {
      await abrir();

      radio('FUERA_DE_SERVICIO').click();
      await asentar(fixture);

      expect(raiz().querySelector('[data-aviso-fuera-de-servicio]')?.textContent).toContain(
        'Sí pide las cuatro condiciones ambientales y un patrón vigente en cada parámetro.',
      );

      boton('Guardar')!.click();
      await asentar(fixture);
      const peticion = http.expectOne({ method: 'PATCH', url: urlReporte(ID_REPORTE) });
      expect(peticion.request.body.resultado).toBe('FUERA_DE_SERVICIO');
      servidos.reporte = deCalibracion({ resultado: 'FUERA_DE_SERVICIO' });
      peticion.flush(servidos.reporte);
      await atenderTodo();

      expect(radio('FUERA_DE_SERVICIO').checked).toBe(true);
    });

    it('los procedimientos se piden aquí: sin protocolo, el servidor los exige para cerrar', async () => {
      await abrir();

      const procedimientos = raiz().querySelector('#procedimientos');
      expect(procedimientos?.getAttribute('aria-required')).toBe('true');
    });
  });

  describe('para cerrar', () => {
    describe('el avance de una calibración', () => {
      const avance = () => /(\d+) % de lo exigido/.exec(texto())?.[1];

      it('cuenta la calibración por sus puntos completos', async () => {
        await abrir(deCalibracion({ ...INGRESO }));

        // Ingreso listo, sin procedimientos ni resultado, y 3 de 7 puntos: (1 + 3/7) / 4.
        expect(avance()).toBe('36');
      });

      it('completa cuenta entera aunque falte lo del reporte', async () => {
        await abrir(deCalibracion({ ...INGRESO }), COMPLETA);

        expect(avance()).toBe('50');
      });

      it('con todos los puntos y algo que el servidor aún pide, no dice 100: se queda en 99', async () => {
        await abrir(
          deCalibracion({ ...INGRESO, procedimientos: 'Limpieza', resultado: 'OPERATIVO' }),
          calibracion({
            completo: false,
            avance: { puntosCompletos: 7, puntosTotales: 7 },
            faltantes: ['Condiciones ambientales: falta la humedad final'],
          }),
        );

        expect(avance()).toBe('99');
      });
    });

    it('sin la calibración no se cierra: falta «Calibración»', async () => {
      const listo = deCalibracion({
        ...INGRESO,
        procedimientos: 'Limpieza',
        resultado: 'OPERATIVO',
      });
      servidos = { reporte: listo, calibracion: COMPLETA, orden: DE_CALIBRACION };
      pedidas = new Map();
      fixture.detectChanges();
      await responderA(fixture, http, urlReporte(ID_REPORTE), listo);
      // La calibración no llega: el servidor falla.
      await asentar(fixture);
      http
        .match(urlCalibracion(ID_REPORTE))
        .forEach((p) => p.flush(null, { status: 500, statusText: 'Internal Server Error' }));
      servidos = { ...servidos, calibracion: undefined as unknown as typeof COMPLETA };
      await atenderTodo();

      expect(raiz().querySelector<HTMLButtonElement>('[data-cerrar-calibracion]')?.disabled).toBe(
        true,
      );
      // Y lo dice: la calibración no se pudo leer.
      expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
    });

    it('lo que falta es la lista del servidor, y el botón espera', async () => {
      await abrir();

      expect(texto()).toContain('Para cerrar la calibración');
      for (const falta of calibracion().faltantes!) {
        expect(texto()).toContain(falta);
      }
      expect(raiz().querySelector<HTMLButtonElement>('[data-cerrar-calibracion]')?.disabled).toBe(
        true,
      );
    });

    it('con todo, la ventana dice qué se firma y cierra', async () => {
      const listo = deCalibracion({
        ...INGRESO,
        procedimientos: 'Limpieza',
        resultado: 'OPERATIVO_CON_RESTRICCIONES',
      });
      // Completa, pero con un punto marcado y otro no conforme: lo que la ventana tiene que contar.
      await abrir(listo, { ...COMPLETA, hayNoConforme: true });

      expect(texto()).toContain('Calibración completa');
      raiz().querySelector<HTMLButtonElement>('[data-cerrar-calibracion]')!.click();
      await atenderTodo();

      const ventana = raiz().querySelector('[data-ventana-de-cierre]')!;
      expect(ventana.textContent).toContain('El informe imprime «Apto para el servicio»');
      expect(ventana.querySelector('[data-conformes]')?.textContent?.trim()).toBe('2 de 3');
      expect(ventana.querySelector('[data-marcados]')?.textContent).toContain('1');
      expect(ventana.querySelector('[data-marcados]')?.textContent).toContain('temperatura');
      expect(
        ventana.querySelector('[data-aviso-marcados]')?.textContent?.replace(/\s+/g, ' ').trim(),
      ).toBe(
        'Un punto es conforme, pero su error más la incertidumbre pasa del EMP. El informe lo marca con *.',
      );
      // Cerrar no pide la firma de quien recibe: se firma después, en la orden (2026-12-15).
      expect(ventana.querySelector('app-lienzo-de-firma')).toBeNull();
      expect(ventana.querySelector('[data-firma-en-la-orden]')?.textContent).toContain(
        'La firma de quien recibe se pide después, en la orden',
      );

      ventana.querySelector<HTMLButtonElement>('[data-confirmar-cierre]')!.click();
      await asentar(fixture);
      const cierre = http.expectOne({ method: 'PATCH', url: urlCerrarReporte(ID_REPORTE) });
      servidos.reporte = { ...listo, estado: 'FINALIZADO' };
      cierre.flush(servidos.reporte);
      await atenderTodo();

      expect(raiz().querySelector('[data-ventana-de-cierre]')).toBeNull();
    });

    it('con varios puntos marcados, el aviso de la ventana habla en plural', async () => {
      const todosMarcados = {
        ...COMPLETA,
        parametros: COMPLETA.parametros!.map((parametro) => ({
          ...parametro,
          pruebas: parametro.pruebas!.map((prueba) => ({
            ...prueba,
            puntos: prueba.puntos!.map((punto) => ({
              ...punto,
              resultado: punto.resultado && { ...punto.resultado, conforme: true, marcado: true },
            })),
          })),
        })),
      };
      await abrir(
        deCalibracion({ ...INGRESO, procedimientos: 'Limpieza', resultado: 'OPERATIVO' }),
        todosMarcados,
      );
      raiz().querySelector<HTMLButtonElement>('[data-cerrar-calibracion]')!.click();
      await atenderTodo();

      expect(
        raiz().querySelector('[data-aviso-marcados]')?.textContent?.replace(/\s+/g, ' ').trim(),
      ).toMatch(
        /^[2-9] puntos son conformes, pero su error más la incertidumbre pasa del EMP\. El informe los marca con \*\.$/,
      );
    });

    it.each([
      ['Verificaciones al ingreso', { procedimientos: 'Limpieza', resultado: 'OPERATIVO' }],
      ['Procedimientos', { ...INGRESO, procedimientos: '   ', resultado: 'OPERATIVO' }],
      ['Resultado', { ...INGRESO, procedimientos: 'Limpieza' }],
    ] as const)(
      'con la calibración completa, sin «%s» el panel lo pide y el botón espera',
      async (falta, datos) => {
        await abrir(deCalibracion(datos as Partial<ReporteDeServicio>), COMPLETA);

        const pendientes = [...raiz().querySelectorAll('li')]
          .filter((li) => li.textContent?.includes('(falta)'))
          .map((li) => (li.textContent ?? '').replace('○', '').replace('(falta)', '').trim());
        expect(pendientes).toEqual([falta]);
        expect(texto()).toContain('Calibración completa');
        expect(raiz().querySelector<HTMLButtonElement>('[data-cerrar-calibracion]')?.disabled).toBe(
          true,
        );
      },
    );

    it('si el servidor no deja cerrar, la ventana dice el porqué del cierre, no el de otro guardado', async () => {
      const listo = deCalibracion({
        ...INGRESO,
        procedimientos: 'Limpieza',
        resultado: 'OPERATIVO',
      });
      await abrir(listo, COMPLETA);

      // Un guardado anterior de la ficha falló: su error no es el del cierre.
      radio('OPERATIVO_CON_RESTRICCIONES').click();
      await asentar(fixture);
      boton('Guardar')!.click();
      await asentar(fixture);
      http
        .expectOne({ method: 'PATCH', url: urlReporte(ID_REPORTE) })
        .flush(
          { code: 'ERR_SERVICE_REPORT_002', details: ['El resultado no vale'] },
          { status: 400, statusText: 'Bad Request' },
        );
      await atenderTodo();

      raiz().querySelector<HTMLButtonElement>('[data-cerrar-calibracion]')!.click();
      await atenderTodo();
      raiz().querySelector<HTMLButtonElement>('[data-confirmar-cierre]')!.click();
      await asentar(fixture);
      http
        .expectOne({ method: 'PATCH', url: urlCerrarReporte(ID_REPORTE) })
        .flush(
          { code: 'ERR_SERVICE_REPORT_003', details: ['Falta la humedad final'] },
          { status: 409, statusText: 'Conflict' },
        );
      await atenderTodo();

      const alerta = raiz().querySelector('[data-ventana-de-cierre] [role="alert"]')!;
      expect(alerta.textContent).toContain('Ahora no se puede');
      expect(alerta.textContent).toContain('Falta la humedad final');
      expect(alerta.textContent).not.toContain('Revise los datos del reporte.');
      expect(alerta.textContent).not.toContain('El resultado no vale');

      // Al volver a revisar y abrirla otra vez, el porqué del intento anterior ya no está.
      boton('Volver a revisar')!.click();
      await atenderTodo();
      raiz().querySelector<HTMLButtonElement>('[data-cerrar-calibracion]')!.click();
      await atenderTodo();
      expect(raiz().querySelector('[data-ventana-de-cierre] [role="alert"]')).toBeNull();
    });

    it('la ventana guarda el foco, y tras cerrar el foco va al título: el botón ya no existe', async () => {
      const listo = deCalibracion({
        ...INGRESO,
        procedimientos: 'Limpieza',
        resultado: 'OPERATIVO',
      });
      await abrir(listo, COMPLETA);
      const abrirla = raiz().querySelector<HTMLButtonElement>('[data-cerrar-calibracion]')!;
      abrirla.focus();
      abrirla.click();
      await atenderTodo();

      const dialogo = raiz().querySelector('[data-ventana-de-cierre]')!;
      expect(dialogo.previousElementSibling?.classList).toContain('cdk-focus-trap-anchor');

      dialogo.querySelector<HTMLButtonElement>('[data-confirmar-cierre]')!.click();
      await asentar(fixture);
      servidos.reporte = { ...listo, estado: 'FINALIZADO' };
      http
        .expectOne({ method: 'PATCH', url: urlCerrarReporte(ID_REPORTE) })
        .flush(servidos.reporte);
      await atenderTodo();

      expect(raiz().querySelector('[data-cerrar-calibracion]')).toBeNull();
      expect(document.activeElement).toBe(raiz().querySelector('h1'));
    });

    it('«Volver a revisar» cierra la ventana sin cerrar nada', async () => {
      await abrir(
        deCalibracion({ ...INGRESO, procedimientos: 'Limpieza', resultado: 'OPERATIVO' }),
        COMPLETA,
      );
      raiz().querySelector<HTMLButtonElement>('[data-cerrar-calibracion]')!.click();
      await atenderTodo();

      boton('Volver a revisar')!.click();
      await asentar(fixture);

      expect(raiz().querySelector('[data-ventana-de-cierre]')).toBeNull();
      http.expectNone(urlCerrarReporte(ID_REPORTE));
    });
  });

  it('el título dice el código del equipo del reporte, no el de otro de la lista', async () => {
    servidos = { reporte: deCalibracion(), calibracion: calibracion(), orden: DE_CALIBRACION };
    pedidas = new Map();
    fixture.detectChanges();
    await responderA(fixture, http, urlReporte(ID_REPORTE), deCalibracion());
    await asentar(fixture);
    http.match(URL_EQUIPOS_DE_CLIENTE).forEach((p) =>
      p.flush([
        { ...EQUIPOS[0], id: 'otro-equipo', codigoInterno: 'ZZZ999' },
        { ...EQUIPOS[0], codigoInterno: 'ABC123' },
      ]),
    );
    await atenderTodo();

    expect(texto()).toContain('ABC123');
    expect(texto()).not.toContain('ZZZ999');
  });

  it('«Ver informe» abre la ventana con el equipo y el número del reporte', async () => {
    await abrir(deCalibracion({ numero: 'A1B2C3' }));
    boton('Ver informe')!.click();
    await asentar(fixture);

    expect(raiz().querySelector('[role="dialog"]')?.textContent).toContain('N.º A1B2C3');
    // El PDF que la ventana pide no hace falta aquí.
    http.match((p) => p.responseType === 'blob').forEach((p) => p.flush(new Blob(['%PDF'])));
    http.match((p) => p.url.endsWith('/document')).forEach((p) => p.flush({}));
    await atenderTodo();
  });

  it('elegir cómo queda el equipo deja cambios sin guardar', async () => {
    await abrir();
    radio('OPERATIVO_CON_RESTRICCIONES').click();
    await asentar(fixture);

    expect(texto()).toContain('Hay cambios sin guardar.');
  });

  it('fuera de servicio, una calibración a medias no suma al avance', async () => {
    await abrir(deCalibracion({ ...INGRESO, resultado: 'FUERA_DE_SERVICIO' }));

    // Ingreso y resultado, sin procedimientos, y la calibración no cuenta: (1 + 0 + 1 + 0) / 4.
    expect(/(\d+) % de lo exigido/.exec(texto())?.[1]).toBe('50');
  });

  it('con solo la estructura física revisada, lo que se encontró no se pliega ni se da por completo', async () => {
    await abrir(deCalibracion({ ingresoFisico: { estado: 'CONFORME' } }));

    expect(raiz().querySelector('[data-ingreso-plegado]')).toBeNull();
    expect(texto()).not.toContain('✓ completo');
  });

  it('lo que se encontró, plegado, cuenta los accesorios: «Sin accesorios» o «1 accesorio»', async () => {
    await abrir(deCalibracion({ ...INGRESO }));
    expect(raiz().querySelector('[data-ingreso-plegado]')?.textContent).toContain('Sin accesorios');

    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades: TODAS }),
        provideRouter([{ path: 'ordenes/:id', component: OrdenFalsa }]),
      ],
    });
    fixture = TestBed.createComponent(DetalleReporte);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('id', ID_REPORTE);
    await abrir(
      deCalibracion({
        ...INGRESO,
        accesorios: [{ nombre: 'Cable de poder' }] as ReporteDeServicio['accesorios'],
      }),
    );
    expect(raiz().querySelector('[data-ingreso-plegado]')?.textContent).toMatch(/1 accesorio(?!s)/);
  });

  it('lo que se encontró, plegado, se despliega con un botón que lo dice y lleva el foco a su título', async () => {
    await abrir(deCalibracion({ ...INGRESO }));
    const desplegar = raiz().querySelector<HTMLButtonElement>('[data-abrir-ingreso]')!;

    expect(desplegar.getAttribute('aria-expanded')).toBe('false');
    desplegar.focus();
    desplegar.click();
    await atenderTodo();

    expect(raiz().querySelector('[data-ingreso-plegado]')).toBeNull();
    expect(document.activeElement).toBe(raiz().querySelector('#seccion-encontrado'));
  });

  it('cerrado, la captura entera es de solo lectura', async () => {
    await abrir(
      deCalibracion({
        ...INGRESO,
        estado: 'FINALIZADO',
        procedimientos: 'Limpieza',
        resultado: 'OPERATIVO',
      }),
      { ...COMPLETA, estado: 'FINALIZADO', congelado: true },
    );

    const casillas = [
      ...raiz().querySelectorAll<HTMLInputElement>(
        '[data-condiciones] input, app-bloque-de-parametro input',
      ),
    ];
    expect(casillas.length).toBeGreaterThan(0);
    expect(casillas.every((casilla) => casilla.disabled)).toBe(true);
    expect(raiz().querySelector('[data-cambiar-patron]')).toBeNull();
    expect(raiz().querySelector('[data-cerrar-calibracion]')).toBeNull();
  });

  it('asignar en el catálogo los patrones de un parámetro vuelve a pedir los que la captura ofrece', async () => {
    await abrir();
    expect(pedidas.get(URL_ADMITIDOS)).toBe(1);

    // La calibración del tipo, en el catálogo (V75: por su propio recurso), con la captura abierta: la
    // escritura invalida todo el prefijo, y con él lo que la captura lee por tipo.
    const asignar = TestBed.runInInjectionContext(() =>
      TestBed.inject(PlantillaDeCalibracionApi).asignarPatrones(),
    );
    const hecho = asignar.mutateAsync({
      id: 'cal-termohigrometro',
      idParametro: ID_HUMEDAD_CAL,
      asignacion: { patrones: ['pat-ta218b', 'pat-sdl200'] },
    });
    await asentar(fixture);
    http
      .expectOne(urlAsignarAParametro('cal-termohigrometro', ID_HUMEDAD_CAL))
      .flush({ idParametro: ID_HUMEDAD_CAL, patrones: ['pat-ta218b', 'pat-sdl200'] });
    await hecho;
    await atenderTodo();

    expect(pedidas.get(URL_ADMITIDOS)).toBe(2);
  });

  it('guardar en el catálogo la calibración del tipo vuelve a pedir la calibración del borrador abierto', async () => {
    await abrir();
    expect(pedidas.get(urlCalibracion(ID_REPORTE))).toBe(1);
    expect(raiz().querySelector('[data-parametro="par-h"]')).not.toBeNull();

    // El catálogo quita la humedad de la plantilla: la calibración que el servidor da ya no la trae.
    servidos = { ...servidos, calibracion: calibracion({ parametros: [TEMPERATURA] }) };
    const declarar = TestBed.runInInjectionContext(() =>
      TestBed.inject(PlantillaDeCalibracionApi).declarar(),
    );
    const hecho = declarar.mutateAsync({
      id: 'cal-termohigrometro',
      plantilla: { nombre: 'Termohigrómetro', metodo: 'Comparación directa', parametros: [] },
    });
    await asentar(fixture);
    http
      .expectOne({ method: 'PATCH', url: urlCalibracionDelCatalogo('cal-termohigrometro') })
      .flush({ id: 'cal-termohigrometro', nombre: 'Termohigrómetro', parametros: [] });
    await hecho;
    await atenderTodo();

    expect(pedidas.get(urlCalibracion(ID_REPORTE))).toBe(2);
    expect(raiz().querySelector('[data-parametro="par-h"]')).toBeNull();
    expect(raiz().querySelector('[data-parametro="par-t"]')).not.toBeNull();
  });

  afterEach(() => http.verify());
});

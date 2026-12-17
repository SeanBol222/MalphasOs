import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { HttpTestingController } from '@angular/common/http/testing';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { proveerApiSimulado } from '../../../../testing/entorno';
import {
  calibracion,
  ID_TEMPERATURA_CAL,
  urlCalibracion,
  urlCondiciones,
  urlParametro,
  urlPatronesDelParametro,
} from '../../../../testing/calibracion';
import { ID_REPORTE, urlCerrarReporte } from '../../../../testing/reportes';
import { ReporteApi } from '../reporte-api';
import { CalibracionApi, rechazadoPorElServidor } from './calibracion-api';

describe('Puerta al API de la calibración de un reporte', () => {
  let http: HttpTestingController;
  let cache: QueryClient;
  let api: CalibracionApi;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: proveerApiSimulado() });
    http = TestBed.inject(HttpTestingController);
    cache = TestBed.inject(QueryClient);
    api = TestBed.inject(CalibracionApi);
  });

  async function asentar(): Promise<void> {
    for (let i = 0; i < 20; i += 1) {
      await new Promise((seguir) => setTimeout(seguir, 0));
    }
  }

  /** Siembra el reporte y su calibración en la caché, con observadores para que no se recojan. */
  function sembrar() {
    for (const clave of [ReporteApi.claveDetalle(ID_REPORTE), CalibracionApi.clave(ID_REPORTE)]) {
      cache.setQueryDefaults(clave, { gcTime: Infinity });
    }
    cache.setQueryData(ReporteApi.claveDetalle(ID_REPORTE), { id: ID_REPORTE });
    cache.setQueryData(CalibracionApi.clave(ID_REPORTE), calibracion());
  }

  const caducado = (clave: readonly unknown[]) => cache.getQueryState(clave)?.isInvalidated;

  it('no pide la calibración de un reporte que no lo es: el servidor respondería 409', async () => {
    const habilitada = signal(false);
    const vista = TestBed.runInInjectionContext(() => api.vista(signal(ID_REPORTE), habilitada));

    await asentar();
    http.expectNone(urlCalibracion(ID_REPORTE));

    habilitada.set(true);
    await asentar();
    http.expectOne({ method: 'GET', url: urlCalibracion(ID_REPORTE) }).flush(calibracion());
    await asentar();

    expect(vista.data()?.parametros).toHaveLength(2);
  });

  it('las condiciones van todas juntas, y la respuesta se queda en la caché tal cual', async () => {
    sembrar();
    const registro = TestBed.runInInjectionContext(() => api.registrarCondiciones());

    registro.mutate({
      id: ID_REPORTE,
      condiciones: { temperaturaInicial: 19.7, humedadInicial: 55 },
    });
    await asentar();
    const peticion = http.expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) });
    expect(peticion.request.body).toEqual({ temperaturaInicial: 19.7, humedadInicial: 55 });
    peticion.flush(calibracion({ completo: true }));
    await asentar();

    expect(
      cache.getQueryData<{ completo: boolean }>(CalibracionApi.clave(ID_REPORTE))?.completo,
    ).toBe(true);
    // El reporte —su informe, su PDF— se caduca; la calibración, que acaba de llegar, no.
    expect(caducado(ReporteApi.claveDetalle(ID_REPORTE))).toBe(true);
    expect(caducado(CalibracionApi.clave(ID_REPORTE))).toBe(false);
  });

  it('guardar caduca solo lo de ese reporte: otro reporte y las demás consultas se quedan', async () => {
    sembrar();
    const otro = ReporteApi.claveDetalle('otro-reporte');
    const ajena = ['ordenes', 'lista'];
    for (const clave of [otro, ajena]) {
      cache.setQueryDefaults(clave, { gcTime: Infinity });
      cache.setQueryData(clave, { id: 'x' });
    }
    const registro = TestBed.runInInjectionContext(() => api.registrarCondiciones());

    registro.mutate({ id: ID_REPORTE, condiciones: { temperaturaInicial: 19.7 } });
    await asentar();
    http.expectOne({ method: 'PATCH', url: urlCondiciones(ID_REPORTE) }).flush(calibracion());
    await asentar();

    expect(caducado(ReporteApi.claveDetalle(ID_REPORTE))).toBe(true);
    expect(caducado(otro)).toBe(false);
    expect(caducado(ajena)).toBe(false);
  });

  it('las lecturas de un parámetro van a su ruta, con la tabla entera', async () => {
    sembrar();
    const registro = TestBed.runInInjectionContext(() => api.registrarParametro());
    const lecturas = {
      resolucion: 0.1,
      puntos: [
        { idPunto: 'pt-x1', lecturaPatron: 15.2, lecturas: [{ secuencia: 1, valor: 16.1 }] },
      ],
    };

    registro.mutate({ id: ID_REPORTE, idParametro: ID_TEMPERATURA_CAL, lecturas });
    await asentar();
    const peticion = http.expectOne({
      method: 'PATCH',
      url: urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL),
    });
    expect(peticion.request.body).toEqual(lecturas);
    peticion.flush(calibracion({ hayNoConforme: false }));
    await asentar();

    expect(
      cache.getQueryData<{ hayNoConforme: boolean }>(CalibracionApi.clave(ID_REPORTE))
        ?.hayNoConforme,
    ).toBe(false);
    expect(caducado(ReporteApi.claveDetalle(ID_REPORTE))).toBe(true);
  });

  it('elegir un patrón lo manda por su identificador; quitarlo, sin cuerpo, vuelve a pedir la calibración', async () => {
    sembrar();
    const { uso, retiro } = TestBed.runInInjectionContext(() => ({
      uso: api.usarPatron(),
      retiro: api.quitarPatron(),
    }));
    const patron = { id: ID_REPORTE, idParametro: ID_TEMPERATURA_CAL, idEquipoPatron: 'pat-x' };

    uso.mutate(patron);
    await asentar();
    const alta = http.expectOne({
      method: 'POST',
      url: urlPatronesDelParametro(ID_REPORTE, ID_TEMPERATURA_CAL),
    });
    expect(alta.request.body).toEqual({ idEquipoPatron: 'pat-x' });
    alta.flush(calibracion());
    await asentar();

    retiro.mutate(patron);
    await asentar();
    http
      .expectOne({
        method: 'DELETE',
        url: `${urlPatronesDelParametro(ID_REPORTE, ID_TEMPERATURA_CAL)}/pat-x`,
      })
      .flush(null, { status: 204, statusText: 'No Content' });
    await asentar();

    // El 204 no trae la calibración: queda caducada para que la pantalla la vuelva a pedir.
    expect(caducado(CalibracionApi.clave(ID_REPORTE))).toBe(true);
    expect(caducado(ReporteApi.claveDetalle(ID_REPORTE))).toBe(true);
  });

  it('las escrituras van en fila: la segunda no sale hasta que la primera responde', async () => {
    sembrar();
    const { condiciones, parametro } = TestBed.runInInjectionContext(() => ({
      condiciones: api.registrarCondiciones(),
      parametro: api.registrarParametro(),
    }));

    condiciones.mutate({ id: ID_REPORTE, condiciones: {} });
    parametro.mutate({
      id: ID_REPORTE,
      idParametro: ID_TEMPERATURA_CAL,
      lecturas: {
        resolucion: 0.1,
        puntos: [{ idPunto: 'pt-x1', lecturas: [{ secuencia: 1, valor: 1 }] }],
      },
    });
    await asentar();

    const primera = http.expectOne(urlCondiciones(ID_REPORTE));
    http.expectNone(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL));
    primera.flush(calibracion());
    await asentar();
    http.expectOne(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL)).flush(calibracion());
    await asentar();
  });

  it('cerrar el reporte caduca también su calibración: su clave cuelga de la del reporte', async () => {
    sembrar();
    const cierre = TestBed.runInInjectionContext(() => TestBed.inject(ReporteApi).cerrar());

    cierre.mutate(ID_REPORTE);
    await asentar();
    http
      .expectOne({ method: 'PATCH', url: urlCerrarReporte(ID_REPORTE) })
      .flush({ id: ID_REPORTE, estado: 'FINALIZADO' });
    await asentar();

    // La calibración de un reporte cerrado sale de lo congelado: la de la caché ya no vale.
    expect(caducado(CalibracionApi.clave(ID_REPORTE))).toBe(true);
  });

  it('una escritura que falla no detiene la fila: la siguiente sale igual', async () => {
    sembrar();
    const { condiciones, parametro } = TestBed.runInInjectionContext(() => ({
      condiciones: api.registrarCondiciones(),
      parametro: api.registrarParametro(),
    }));

    condiciones.mutate({ id: ID_REPORTE, condiciones: { humedadInicial: 55 } });
    parametro.mutate({
      id: ID_REPORTE,
      idParametro: ID_TEMPERATURA_CAL,
      lecturas: {
        resolucion: 0.1,
        puntos: [{ idPunto: 'pt-x1', lecturas: [{ secuencia: 1, valor: 1 }] }],
      },
    });
    await asentar();

    http
      .expectOne(urlCondiciones(ID_REPORTE))
      .flush({ codigo: 'ERR_SERVICE_REPORT_003' }, { status: 409, statusText: 'Conflict' });
    await asentar();
    http.expectOne(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL)).flush(calibracion());
    await asentar();

    expect(condiciones.isError()).toBe(true);
    expect(parametro.isSuccess()).toBe(true);
  });

  it('una escritura que falla no toca la calibración de la caché ni caduca el reporte', async () => {
    sembrar();
    const registro = TestBed.runInInjectionContext(() => api.registrarParametro());
    const antes = cache.getQueryData(CalibracionApi.clave(ID_REPORTE));

    registro.mutate({
      id: ID_REPORTE,
      idParametro: ID_TEMPERATURA_CAL,
      lecturas: { resolucion: 0.1, puntos: [] },
    });
    await asentar();
    http
      .expectOne(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL))
      .flush({ codigo: 'ERR_VALIDATION' }, { status: 400, statusText: 'Bad Request' });
    await asentar();

    expect(cache.getQueryData(CalibracionApi.clave(ID_REPORTE))).toBe(antes);
    expect(caducado(ReporteApi.claveDetalle(ID_REPORTE))).toBe(false);
  });

  describe('un 404 o un 409 dicen que lo que la pantalla tiene ya no vale', () => {
    const escrituras: { nombre: string; url: string; escribir: () => void }[] = [
      {
        nombre: 'las condiciones',
        url: urlCondiciones(ID_REPORTE),
        escribir: () =>
          TestBed.runInInjectionContext(() => api.registrarCondiciones()).mutate({
            id: ID_REPORTE,
            condiciones: { temperaturaInicial: 20 },
          }),
      },
      {
        nombre: 'un parámetro',
        url: urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL),
        escribir: () =>
          TestBed.runInInjectionContext(() => api.registrarParametro()).mutate({
            id: ID_REPORTE,
            idParametro: ID_TEMPERATURA_CAL,
            lecturas: { resolucion: 0.1, puntos: [] },
          }),
      },
      {
        nombre: 'un patrón elegido',
        url: urlPatronesDelParametro(ID_REPORTE, ID_TEMPERATURA_CAL),
        escribir: () =>
          TestBed.runInInjectionContext(() => api.usarPatron()).mutate({
            id: ID_REPORTE,
            idParametro: ID_TEMPERATURA_CAL,
            idEquipoPatron: 'pat-x',
          }),
      },
      {
        nombre: 'un patrón quitado',
        url: `${urlPatronesDelParametro(ID_REPORTE, ID_TEMPERATURA_CAL)}/pat-x`,
        escribir: () =>
          TestBed.runInInjectionContext(() => api.quitarPatron()).mutate({
            id: ID_REPORTE,
            idParametro: ID_TEMPERATURA_CAL,
            idEquipoPatron: 'pat-x',
          }),
      },
    ];

    for (const escritura of escrituras) {
      for (const [status, statusText] of [
        [404, 'Not Found'],
        [409, 'Conflict'],
      ] as const) {
        it(`un ${status} al guardar ${escritura.nombre} caduca el reporte entero, con su calibración`, async () => {
          sembrar();
          escritura.escribir();
          await asentar();
          http
            .expectOne(escritura.url)
            .flush({ codigo: 'ERR_SERVICE_REPORT_003' }, { status, statusText });
          await asentar();

          expect(caducado(ReporteApi.claveDetalle(ID_REPORTE))).toBe(true);
          expect(caducado(CalibracionApi.clave(ID_REPORTE))).toBe(true);
        });
      }
    }

    it('un 403 o un 500 no: el servidor no dijo nada de lo que la pantalla tiene', async () => {
      for (const [status, statusText] of [
        [403, 'Forbidden'],
        [500, 'Internal Server Error'],
      ] as const) {
        sembrar();
        escrituras[1].escribir();
        await asentar();
        http.expectOne(escrituras[1].url).flush(null, { status, statusText });
        await asentar();

        expect(caducado(ReporteApi.claveDetalle(ID_REPORTE)), String(status)).toBe(false);
        expect(caducado(CalibracionApi.clave(ID_REPORTE)), String(status)).toBe(false);
      }
    });
  });

  describe('qué fallo es una decisión del servidor sobre lo mandado', () => {
    const fallo = (status: number) => new HttpErrorResponse({ status });

    it('datos inválidos, algo que no existe o una regla que no se cumple: 400, 404, 409 y 422', () => {
      for (const status of [400, 404, 409, 422]) {
        expect(rechazadoPorElServidor(fallo(status)), String(status)).toBe(true);
      }
    });

    it('la sesión, el permiso, la espera o la prisa no juzgan lo escrito: 401, 403, 408 y 429', () => {
      for (const status of [401, 403, 408, 429]) {
        expect(rechazadoPorElServidor(fallo(status)), String(status)).toBe(false);
      }
    });

    it('sin red, con un 5xx o con algo que no es una respuesta, tampoco', () => {
      for (const status of [0, 500, 502, 503]) {
        expect(rechazadoPorElServidor(fallo(status)), String(status)).toBe(false);
      }
      expect(rechazadoPorElServidor(new Error('se cayó'))).toBe(false);
    });
  });

  describe('una lectura vieja en vuelo no pisa lo que una escritura acaba de dejar', () => {
    const escrituras = [
      {
        nombre: 'las condiciones',
        url: urlCondiciones(ID_REPORTE),
        escribir: () => {
          const m = TestBed.runInInjectionContext(() => api.registrarCondiciones());
          m.mutate({ id: ID_REPORTE, condiciones: { temperaturaInicial: 20 } });
        },
      },
      {
        nombre: 'un parámetro',
        url: urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL),
        escribir: () => {
          const m = TestBed.runInInjectionContext(() => api.registrarParametro());
          m.mutate({
            id: ID_REPORTE,
            idParametro: ID_TEMPERATURA_CAL,
            lecturas: { resolucion: 0.1, puntos: [] },
          });
        },
      },
      {
        nombre: 'un patrón',
        url: urlPatronesDelParametro(ID_REPORTE, ID_TEMPERATURA_CAL),
        escribir: () => {
          const m = TestBed.runInInjectionContext(() => api.usarPatron());
          m.mutate({ id: ID_REPORTE, idParametro: ID_TEMPERATURA_CAL, idEquipoPatron: 'pat-x' });
        },
      },
    ];

    for (const escritura of escrituras) {
      it(`al guardar ${escritura.nombre}, se cancela la recarga que estaba en vuelo`, async () => {
        const vista = TestBed.runInInjectionContext(() =>
          api.vista(signal(ID_REPORTE), signal(true)),
        );
        await asentar();
        http.expectOne({ method: 'GET', url: urlCalibracion(ID_REPORTE) }).flush(calibracion());
        await asentar();

        // Una recarga sale antes del guardado y su respuesta, con lo de antes, llega después.
        void cache.invalidateQueries({ queryKey: CalibracionApi.clave(ID_REPORTE) });
        await asentar();
        const vieja = http.expectOne({ method: 'GET', url: urlCalibracion(ID_REPORTE) });

        escritura.escribir();
        await asentar();
        http.expectOne(escritura.url).flush(calibracion({ metodo: 'Lo recién guardado' }));
        await asentar();
        vieja.flush(calibracion({ metodo: 'Lo de antes' }));
        await asentar();

        expect(vista.data()?.metodo).toBe('Lo recién guardado');
        expect(
          cache.getQueryData<{ metodo: string }>(CalibracionApi.clave(ID_REPORTE))?.metodo,
        ).toBe('Lo recién guardado');
      });
    }
  });

  afterEach(() => http.verify());
});

import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { proveerApiSimulado } from '../../../testing/entorno';
import { CatalogoApi } from './catalogo-api';
import { EquipoApi } from './equipo-api';
import { PersonaApi } from '../person/persona-api';
import { AreaApi } from '../client/area-api';
import { SedeApi } from '../client/sede-api';

/**
 * Lo que la ronda completa del 2026-12-17 encontró sin prueba en las puertas al API de los equipos y del
 * catálogo: qué deja caducado corregir la identidad de un equipo y qué filtros viajan.
 */
describe('Puerta al API de los equipos y del catálogo', () => {
  let http: HttpTestingController;
  let cache: QueryClient;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: proveerApiSimulado() });
    http = TestBed.inject(HttpTestingController);
    cache = TestBed.inject(QueryClient);
  });

  afterEach(() => http.verify());

  async function asentar(): Promise<void> {
    for (let i = 0; i < 20; i += 1) {
      await new Promise((seguir) => setTimeout(seguir, 0));
    }
  }

  it('corregir la identidad de un equipo deja caducada su hoja de vida', async () => {
    const hoja = [...EquipoApi.CLAVE_HOJA_DE_VIDA, 'e1'];
    cache.setQueryDefaults(hoja, { gcTime: Infinity });
    cache.setQueryData(hoja, {});
    const correccion = TestBed.runInInjectionContext(() =>
      TestBed.inject(EquipoApi).corregirIdentidad(),
    );

    const hecho = correccion.mutateAsync({ id: 'e1', identidad: { idModelo: 'm1' } });
    await asentar();
    http.expectOne((p) => p.method === 'PATCH' && p.url.endsWith('/e1/identity')).flush({});
    await hecho;
    await asentar();

    expect(cache.getQueryState(hoja)?.isInvalidated).toBe(true);
  });

  it('quitar la foto de un equipo deja caducada su hoja de vida', async () => {
    const hoja = [...EquipoApi.CLAVE_HOJA_DE_VIDA, 'e1'];
    cache.setQueryDefaults(hoja, { gcTime: Infinity });
    cache.setQueryData(hoja, {});
    const quitar = TestBed.runInInjectionContext(() => TestBed.inject(EquipoApi).quitarFoto());

    const hecho = quitar.mutateAsync('e1');
    await asentar();
    http.expectOne((p) => p.method === 'DELETE' && p.url.endsWith('/e1/photo')).flush(null);
    await hecho;
    await asentar();

    expect(cache.getQueryState(hoja)?.isInvalidated).toBe(true);
  });

  it('el detalle de un patrón no se pide sin su identificador', async () => {
    TestBed.runInInjectionContext(() => TestBed.inject(CatalogoApi).detallePatron(signal('')));
    await asentar();

    http.expectNone((p) => p.url.includes('/reference-standards/'));
  });

  it('el resumen de personas no depende del orden en que se marcan los tipos', async () => {
    TestBed.runInInjectionContext(() => {
      const api = TestBed.inject(PersonaApi);
      api.resumen(signal({ tipos: ['SUPERVISOR', 'ADMIN'], tamano: 15 } as never));
      api.resumen(signal({ tipos: ['ADMIN', 'SUPERVISOR'], tamano: 15 } as never));
    });
    await asentar();

    // Una sola petición: las dos consultas son la misma clave.
    http.expectOne((p) => p.url.endsWith('/persons/overview')).flush({ total: 0, filas: [] });
    await asentar();
  });

  it('el recuento de equipos lleva el filtro de los dados de baja', async () => {
    TestBed.runInInjectionContext(() =>
      TestBed.inject(EquipoApi).recuento(signal({ dadosDeBaja: true })),
    );
    await asentar();

    const peticion = http.expectOne((p) => p.url.endsWith('/client-equipments/overview'));
    expect(peticion.request.params.get('dadosDeBaja')).toBe('true');
    peticion.flush({ total: 3, filas: [] });
    await asentar();
  });

  it('en el catálogo, un texto vacío no viaja como filtro', async () => {
    TestBed.runInInjectionContext(() =>
      TestBed.inject(CatalogoApi).resumenDeTipos(
        signal({ q: '', tamano: 15, orden: 'nombre' } as never),
      ),
    );
    await asentar();

    const peticion = http.expectOne((p) => p.url.endsWith('/equipment-types/overview'));
    expect(peticion.request.params.has('q')).toBe(false);
    peticion.flush({ total: 0, filas: [] });
    await asentar();
  });

  describe('Pasar equipos a otra área (2026-12-18, cambio 16)', () => {
    const URL_TRASLADO = 'http://localhost:8081/v1/api/client-equipments/service-area/destino';
    const ids = (cuantos: number) => Array.from({ length: cuantos }, (_, i) => `e${i}`);

    function pasar() {
      return TestBed.runInInjectionContext(() => TestBed.inject(EquipoApi).pasarEquipos());
    }

    it('manda los equipos al área de destino y devuelve lo que pasó y lo rechazado', async () => {
      const hecho = pasar().mutateAsync({ idAreaDestino: 'destino', idsEquipos: ['e1', 'e2'] });
      await asentar();
      const peticion = http.expectOne({ method: 'PATCH', url: URL_TRASLADO });
      expect(peticion.request.body).toEqual({ idsEquipos: ['e1', 'e2'] });
      peticion.flush({
        trasladados: ['e1'],
        rechazados: [{ idEquipo: 'e2', codigo: 'ERR_EQUIPMENT_021', mensaje: 'In an open order' }],
      });

      expect(await hecho).toEqual({
        trasladados: ['e1'],
        rechazados: [{ idEquipo: 'e2', codigo: 'ERR_EQUIPMENT_021', mensaje: 'In an open order' }],
        noEnviados: [],
        sinConfirmar: [],
        fallo: null,
      });
    });

    it('con más de 500 los parte en tandas de 500 y suma las respuestas', async () => {
      const todos = ids(1001);
      const hecho = pasar().mutateAsync({ idAreaDestino: 'destino', idsEquipos: todos });
      const tandas: string[][] = [];

      for (let vuelta = 0; vuelta < 3; vuelta += 1) {
        await asentar();
        const peticion = http.expectOne({ method: 'PATCH', url: URL_TRASLADO });
        const enviados = peticion.request.body.idsEquipos as string[];
        tandas.push(enviados);
        peticion.flush({
          trasladados: enviados.slice(1),
          rechazados: [{ idEquipo: enviados[0], codigo: 'ERR_EQUIPMENT_006', mensaje: 'Gone' }],
        });
      }
      const resultado = await hecho;

      expect(tandas.map((tanda) => tanda.length)).toEqual([500, 500, 1]);
      expect(tandas.flat()).toEqual(todos);
      expect(resultado.trasladados).toHaveLength(998);
      expect(resultado.rechazados.map((r) => r.idEquipo)).toEqual(['e0', 'e500', 'e1000']);
    });

    it('si falla la primera tanda no pasó nada, y la mutación falla con ese error', async () => {
      const hecho = pasar().mutateAsync({ idAreaDestino: 'destino', idsEquipos: ids(2) });
      await asentar();
      http
        .expectOne({ method: 'PATCH', url: URL_TRASLADO })
        .flush({ code: 'ERR_EQUIPMENT_007' }, { status: 400, statusText: 'Bad Request' });

      await expect(hecho).rejects.toMatchObject({ status: 400 });
    });

    it('si falla una tanda que no es la primera, dice lo que pasó y lo que no se llegó a mandar', async () => {
      const todos = ids(600);
      const hecho = pasar().mutateAsync({ idAreaDestino: 'destino', idsEquipos: todos });
      await asentar();
      http
        .expectOne({ method: 'PATCH', url: URL_TRASLADO })
        .flush({ trasladados: todos.slice(0, 500), rechazados: [] });
      await asentar();
      http
        .expectOne({ method: 'PATCH', url: URL_TRASLADO })
        .flush({ code: 'ERR_EQUIPMENT_007' }, { status: 400, statusText: 'Bad Request' });
      const resultado = await hecho;

      expect(resultado.trasladados).toHaveLength(500);
      expect(resultado.noEnviados).toEqual(todos.slice(500));
      expect(resultado.fallo).toMatchObject({ status: 400 });
    });

    it('una tanda posterior que falla sin respuesta del servidor queda sin confirmar, no sin mandar', async () => {
      const todos = ids(501);
      const hecho = pasar().mutateAsync({ idAreaDestino: 'destino', idsEquipos: todos });
      await asentar();
      http
        .expectOne({ method: 'PATCH', url: URL_TRASLADO })
        .flush({ trasladados: todos.slice(0, 500), rechazados: [] });
      await asentar();
      http
        .expectOne({ method: 'PATCH', url: URL_TRASLADO })
        .error(new ProgressEvent('error'), { status: 0, statusText: '' });
      const resultado = await hecho;

      expect(resultado.trasladados).toHaveLength(500);
      expect(resultado.sinConfirmar).toEqual(['e500']);
      expect(resultado.noEnviados).toEqual([]);
    });

    it('con un 504 en medio, esa tanda queda sin confirmar y las siguientes sin mandar', async () => {
      const todos = ids(1001);
      const hecho = pasar().mutateAsync({ idAreaDestino: 'destino', idsEquipos: todos });
      await asentar();
      http
        .expectOne({ method: 'PATCH', url: URL_TRASLADO })
        .flush({ trasladados: todos.slice(0, 500), rechazados: [] });
      await asentar();
      http
        .expectOne({ method: 'PATCH', url: URL_TRASLADO })
        .flush(null, { status: 504, statusText: 'Gateway Timeout' });
      const resultado = await hecho;

      expect(resultado.sinConfirmar).toEqual(todos.slice(500, 1000));
      expect(resultado.noEnviados).toEqual(['e1000']);
    });

    it('caduca la sede y sus áreas, los equipos y su hoja de vida', async () => {
      const claves = [
        [...SedeApi.CLAVE, 's1', 'areas'],
        [...EquipoApi.CLAVE_RESUMEN, 'por-area', 'c1'],
        [...EquipoApi.CLAVE, 'a1'],
        [...EquipoApi.CLAVE_HOJA_DE_VIDA, 'e1', 'datos'],
      ];
      for (const clave of claves) {
        cache.setQueryDefaults(clave, { gcTime: Infinity });
        cache.setQueryData(clave, {});
      }

      const hecho = pasar().mutateAsync({ idAreaDestino: 'destino', idsEquipos: ['e1'] });
      await asentar();
      http
        .expectOne({ method: 'PATCH', url: URL_TRASLADO })
        .flush({ trasladados: ['e1'], rechazados: [] });
      await hecho;
      await asentar();

      for (const clave of claves) {
        expect(cache.getQueryState(clave)?.isInvalidated, clave.join('/')).toBe(true);
      }
    });
  });

  describe('Cerrar un área (2026-12-18, cambio 15)', () => {
    const URL_AREA = 'http://localhost:8081/v1/api/service-areas/a1';

    function cerrar() {
      return TestBed.runInInjectionContext(() => TestBed.inject(AreaApi).cerrar());
    }

    it('cerrada, caduca la sede, los equipos y su hoja de vida', async () => {
      const claves = [
        [...SedeApi.CLAVE, 's1', 'areas'],
        [...EquipoApi.CLAVE, 'a1'],
        [...EquipoApi.CLAVE_HOJA_DE_VIDA, 'e1', 'datos'],
      ];
      for (const clave of claves) {
        cache.setQueryDefaults(clave, { gcTime: Infinity });
        cache.setQueryData(clave, {});
      }

      const hecho = cerrar().mutateAsync('a1');
      await asentar();
      http.expectOne({ method: 'DELETE', url: URL_AREA }).flush(null);
      await hecho;
      await asentar();

      for (const clave of claves) {
        expect(cache.getQueryState(clave)?.isInvalidated, clave.join('/')).toBe(true);
      }
    });

    it('con equipos (409 ERR_CLIENT_012) vuelve a pedir los conteos y la lista del área, que eran viejos', async () => {
      const conteos = [...EquipoApi.CLAVE_RESUMEN, 'por-area', 'c1'];
      const lista = EquipoApi.claveDeArea('a1');
      for (const clave of [conteos, lista]) {
        cache.setQueryDefaults(clave, { gcTime: Infinity });
        cache.setQueryData(clave, []);
      }

      const hecho = cerrar().mutateAsync('a1');
      await asentar();
      http
        .expectOne({ method: 'DELETE', url: URL_AREA })
        .flush({ code: 'ERR_CLIENT_012' }, { status: 409, statusText: 'Conflict' });

      await expect(hecho).rejects.toMatchObject({ status: 409 });
      await asentar();
      expect(cache.getQueryState(conteos)?.isInvalidated).toBe(true);
      expect(cache.getQueryState(lista)?.isInvalidated).toBe(true);
    });

    it('renombrar un área caduca también los equipos y su hoja de vida, que dicen su nombre', async () => {
      const claves = [
        [...SedeApi.CLAVE, 's1', 'areas'],
        [...EquipoApi.CLAVE_RESUMEN, 'por-area', 'c1'],
        [...EquipoApi.CLAVE_HOJA_DE_VIDA, 'e1', 'datos'],
      ];
      for (const clave of claves) {
        cache.setQueryDefaults(clave, { gcTime: Infinity });
        cache.setQueryData(clave, {});
      }
      const renombrar = TestBed.runInInjectionContext(() => TestBed.inject(AreaApi).editar());

      const hecho = renombrar.mutateAsync({ id: 'a1', cambio: { nombre: 'Urgencias adultos' } });
      await asentar();
      http.expectOne({ method: 'PATCH', url: URL_AREA }).flush({ id: 'a1' });
      await hecho;
      await asentar();

      for (const clave of claves) {
        expect(cache.getQueryState(clave)?.isInvalidated, clave.join('/')).toBe(true);
      }
    });

    it('sabe distinguir el 409 de «tiene equipos» de cualquier otro fallo', async () => {
      const { HttpErrorResponse } = await import('@angular/common/http');
      const con = (status: number, code: string) =>
        new HttpErrorResponse({ status, error: { code } });

      expect(AreaApi.tieneEquipos(con(409, 'ERR_CLIENT_012'))).toBe(true);
      expect(AreaApi.tieneEquipos(con(409, 'ERR_CLIENT_003'))).toBe(false);
      expect(AreaApi.tieneEquipos(con(404, 'ERR_CLIENT_012'))).toBe(false);
      expect(AreaApi.tieneEquipos(new Error('red'))).toBe(false);
    });
  });
});

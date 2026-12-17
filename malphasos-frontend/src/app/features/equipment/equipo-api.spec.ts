import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { proveerApiSimulado } from '../../../testing/entorno';
import { CatalogoApi } from './catalogo-api';
import { EquipoApi } from './equipo-api';
import { PersonaApi } from '../person/persona-api';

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
});

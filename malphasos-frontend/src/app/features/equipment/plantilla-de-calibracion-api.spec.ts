import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { proveerApiSimulado } from '../../../testing/entorno';
import { ID_REPORTE } from '../../../testing/reportes';
import { CalibracionApi } from '../report/calibracion/calibracion-api';
import { PlantillaDeCalibracionApi } from './plantilla-de-calibracion-api';

/**
 * Qué deja caducado cada escritura de las calibraciones del catálogo. Lo dejó sin prueba propia la ronda
 * completa del 2026-12-17: las pantallas lo ejercían de refilón y quitar una invalidación no rompía nada.
 */
describe('Puerta al API de las calibraciones del catálogo: lo que cada escritura caduca', () => {
  let http: HttpTestingController;
  let cache: QueryClient;
  let api: PlantillaDeCalibracionApi;

  const LISTA = [...PlantillaDeCalibracionApi.CLAVE, 'lista'];
  const DEL_REPORTE = CalibracionApi.clave(ID_REPORTE);

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: proveerApiSimulado() });
    http = TestBed.inject(HttpTestingController);
    cache = TestBed.inject(QueryClient);
    api = TestBed.inject(PlantillaDeCalibracionApi);
    for (const clave of [LISTA, DEL_REPORTE]) {
      cache.setQueryDefaults(clave, { gcTime: Infinity });
      cache.setQueryData(clave, {});
    }
  });

  afterEach(() => http.verify());

  async function asentar(): Promise<void> {
    for (let i = 0; i < 10; i += 1) {
      await new Promise((seguir) => setTimeout(seguir, 0));
    }
  }

  const caducado = (clave: readonly unknown[]) => cache.getQueryState(clave)?.isInvalidated;

  async function escribir(
    mutar: () => Promise<unknown>,
    metodo: string,
    final: string,
  ): Promise<void> {
    const hecho = mutar();
    await asentar();
    http.expectOne((p) => p.method === metodo && p.url.endsWith(final)).flush({ id: 'c1' });
    await hecho;
    await asentar();
  }

  it('crear caduca la lista del catálogo, no la calibración de los reportes', async () => {
    const crear = TestBed.runInInjectionContext(() => api.crear());
    await escribir(
      () => crear.mutateAsync({ nombre: 'X', metodo: 'M', familia: 'BALANZAS', parametros: [] }),
      'POST',
      '/calibration-templates',
    );

    expect(caducado(LISTA)).toBe(true);
    expect(caducado(DEL_REPORTE)).toBe(false);
  });

  it('guardar caduca la lista y la calibración de los reportes abiertos', async () => {
    const declarar = TestBed.runInInjectionContext(() => api.declarar());
    await escribir(
      () =>
        declarar.mutateAsync({ id: 'c1', plantilla: { nombre: 'X', metodo: 'M', parametros: [] } }),
      'PATCH',
      '/calibration-templates/c1',
    );

    expect(caducado(LISTA)).toBe(true);
    expect(caducado(DEL_REPORTE)).toBe(true);
  });

  it('retirar caduca la lista y la calibración de los reportes abiertos', async () => {
    const retirar = TestBed.runInInjectionContext(() => api.retirar());
    await escribir(() => retirar.mutateAsync('c1'), 'DELETE', '/calibration-templates/c1');

    expect(caducado(LISTA)).toBe(true);
    expect(caducado(DEL_REPORTE)).toBe(true);
  });

  it('duplicar caduca la lista, en su dirección de copias', async () => {
    const duplicar = TestBed.runInInjectionContext(() => api.duplicar());
    await escribir(
      () => duplicar.mutateAsync({ id: 'c1', copia: { nombre: 'Y' } }),
      'POST',
      '/calibration-templates/c1/copies',
    );

    expect(caducado(LISTA)).toBe(true);
    expect(caducado(DEL_REPORTE)).toBe(false);
  });

  it('asignar tipos deja la respuesta en la caché y caduca la lista y los reportes', async () => {
    cache.setQueryDefaults([...PlantillaDeCalibracionApi.CLAVE, 'calibraciones', 'c1'], {
      gcTime: Infinity,
    });
    const asignar = TestBed.runInInjectionContext(() => api.asignarTipos());
    await escribir(
      () => asignar.mutateAsync({ id: 'c1', asignacion: { tipos: ['t1'] } }),
      'PATCH',
      '/calibration-templates/c1/equipment-types',
    );

    expect(cache.getQueryData([...PlantillaDeCalibracionApi.CLAVE, 'calibraciones', 'c1'])).toEqual(
      {
        id: 'c1',
      },
    );
    expect(caducado(LISTA)).toBe(true);
    expect(caducado(DEL_REPORTE)).toBe(true);
  });

  it('asignar los patrones de un parámetro caduca la lista, no los reportes', async () => {
    const asignar = TestBed.runInInjectionContext(() => api.asignarPatrones());
    await escribir(
      () => asignar.mutateAsync({ id: 'c1', idParametro: 'p1', asignacion: { patrones: [] } }),
      'PATCH',
      '/calibration-templates/c1/parameters/p1/reference-standards',
    );

    expect(caducado(LISTA)).toBe(true);
    expect(caducado(DEL_REPORTE)).toBe(false);
  });
});

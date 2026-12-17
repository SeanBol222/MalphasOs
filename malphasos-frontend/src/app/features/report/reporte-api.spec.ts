import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { proveerApiSimulado } from '../../../testing/entorno';
import { ReporteApi } from './reporte-api';

/**
 * La firma del recibido desde la orden: un 409 es que otra persona se adelantó, y se recarga la orden para
 * enseñar la lista de ahora; otro fallo no dice nada de la lista. Lo dejó sin prueba la ronda completa del
 * 2026-12-17.
 */
describe('Puerta al API de reportes: qué recarga un fallo al firmar el recibido', () => {
  let http: HttpTestingController;
  let cache: QueryClient;
  const ORDENES = ['ordenes', 'o1'];

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: proveerApiSimulado() });
    http = TestBed.inject(HttpTestingController);
    cache = TestBed.inject(QueryClient);
    cache.setQueryDefaults(ORDENES, { gcTime: Infinity });
    cache.setQueryData(ORDENES, {});
  });

  afterEach(() => http.verify());

  async function firmarYFallar(status: number, statusText: string): Promise<void> {
    const firma = TestBed.runInInjectionContext(() => TestBed.inject(ReporteApi).firmarRecibido());
    firma.mutate({
      id: 'r1',
      firma: { alcance: 'REPORTE', idPersonaRecibe: 'p1', imagen: 'data:image/png;base64,AA==' },
    });
    for (let i = 0; i < 10; i += 1) {
      await new Promise((seguir) => setTimeout(seguir, 0));
    }
    http
      .expectOne((p) => p.url.endsWith('/r1/receipt-signature'))
      .flush(null, { status, statusText });
    for (let i = 0; i < 10; i += 1) {
      await new Promise((seguir) => setTimeout(seguir, 0));
    }
  }

  it('con un 409 recarga la orden', async () => {
    await firmarYFallar(409, 'Conflict');

    expect(cache.getQueryState(ORDENES)?.isInvalidated).toBe(true);
  });

  it('con un 500 no la recarga: el servidor no dijo nada de la lista', async () => {
    await firmarYFallar(500, 'Internal Server Error');

    expect(cache.getQueryState(ORDENES)?.isInvalidated).toBe(false);
  });
});

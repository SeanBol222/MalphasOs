import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { proveerApiSimulado } from '../../../testing/entorno';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { PersonaApi } from '../person/persona-api';
import { ClienteApi } from './cliente-api';

const URL = 'http://localhost:8081/v1/api/clients';

describe('Puerta al API de clientes', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: proveerApiSimulado() });
    http = TestBed.inject(HttpTestingController);
  });

  async function asentar(): Promise<void> {
    for (let i = 0; i < 20; i += 1) {
      await new Promise((seguir) => setTimeout(seguir, 0));
    }
  }

  it('dar de alta un cliente vuelve a pedir la lista', async () => {
    // Es lo unico que impide el defecto clasico: creas un cliente, vuelves al listado y no esta
    // porque la cache sigue teniendo la lista de antes. Sin esta prueba, quitar la invalidacion
    // no rompia nada.
    const { lista, alta } = TestBed.runInInjectionContext(() => {
      const api = TestBed.inject(ClienteApi);

      return { lista: api.listar(), alta: api.crear() };
    });

    await asentar();
    http.expectOne({ method: 'GET', url: URL }).flush([]);
    await asentar();
    expect(lista.data()).toEqual([]);

    alta.mutate({ razonSocial: 'Hospital', tipoIdentificacion: 'CC', documento: '1' });
    await asentar();
    http.expectOne({ method: 'POST', url: URL }).flush({ id: '1' });
    await asentar();

    // La segunda peticion es la que demuestra que la lista se invalido.
    http.expectOne({ method: 'GET', url: URL }).flush([{ id: '1', razonSocial: 'Hospital' }]);
    await asentar();

    expect(lista.data()).toHaveLength(1);
  });

  it('dar de alta un cliente caduca también el resumen de personas, que dice sus clientes', async () => {
    const cache = TestBed.inject(QueryClient);
    const resumen = [...PersonaApi.CLAVE_RESUMEN, {}];
    cache.setQueryDefaults(resumen, { gcTime: Infinity });
    cache.setQueryData(resumen, {});
    const alta = TestBed.runInInjectionContext(() => TestBed.inject(ClienteApi).crear());

    alta.mutate({ razonSocial: 'Hospital', tipoIdentificacion: 'CC', documento: '1' });
    await asentar();
    http.expectOne({ method: 'POST', url: URL }).flush({ id: '1' });
    await asentar();

    expect(cache.getQueryState(resumen)?.isInvalidated).toBe(true);
  });

  describe('Escoger los contactos de los documentos (V76)', () => {
    const ID = 'cl-1';
    const CONTACTOS = { idsTelefonos: ['t2'], idsCorreos: [] };

    it('manda las dos listas a document-contacts, también la vacía', async () => {
      const escoger = TestBed.runInInjectionContext(() =>
        TestBed.inject(ClienteApi).escogerContactos(),
      );

      escoger.mutate({ id: ID, contactos: CONTACTOS });
      await asentar();
      const peticion = http.expectOne({ method: 'PATCH', url: `${URL}/${ID}/document-contacts` });

      expect(peticion.request.body).toEqual({ idsTelefonos: ['t2'], idsCorreos: [] });
      peticion.flush({ id: ID });
      await asentar();
    });

    it('caduca el cliente, la hoja de vida de sus equipos y el documento de sus informes', async () => {
      const cache = TestBed.inject(QueryClient);
      const sembrada = [
        ['clientes', ID],
        ['hoja-de-vida', 'eq-1', 'datos'],
        ['hoja-de-vida', 'eq-1', 'pdf'],
        ['reportes', 'r-1', 'informe'],
        ['reportes', 'r-1', 'pdf'],
        // Lo que el informe no imprime no se vuelve a pedir: el reporte mismo y su avance.
        ['reportes', 'r-1'],
        ['reportes', 'avance'],
      ];
      for (const clave of sembrada) {
        cache.setQueryDefaults(clave, { gcTime: Infinity });
        cache.setQueryData(clave, {});
      }
      const escoger = TestBed.runInInjectionContext(() =>
        TestBed.inject(ClienteApi).escogerContactos(),
      );

      escoger.mutate({ id: ID, contactos: CONTACTOS });
      await asentar();
      http.expectOne({ method: 'PATCH', url: `${URL}/${ID}/document-contacts` }).flush({ id: ID });
      await asentar();

      const caducada = (clave: unknown[]) => cache.getQueryState(clave)?.isInvalidated;
      expect(sembrada.slice(0, 5).map(caducada)).toEqual([true, true, true, true, true]);
      expect(sembrada.slice(5).map(caducada)).toEqual([false, false]);
    });
  });

  describe('Añadir o retirar un contacto cambia lo que se imprime (V76)', () => {
    const ID = 'cl-1';
    const IMPRESOS = [
      ['hoja-de-vida', 'eq-1', 'datos'],
      ['hoja-de-vida', 'eq-1', 'pdf'],
      ['reportes', 'r-1', 'informe'],
      ['reportes', 'r-1', 'pdf'],
    ];

    function sembrar(): QueryClient {
      const cache = TestBed.inject(QueryClient);
      for (const clave of IMPRESOS) {
        cache.setQueryDefaults(clave, { gcTime: Infinity });
        cache.setQueryData(clave, {});
      }

      return cache;
    }

    /** Cada operación de contacto: cómo se manda y qué petición sale. */
    const casos: [string, (api: ClienteApi) => void, string, string][] = [
      [
        'añadir un correo',
        (api) => api.agregarCorreo().mutate({ id: ID, valor: 'a@ejemplo.test' }),
        'POST',
        `${URL}/${ID}/emails`,
      ],
      [
        'añadir un teléfono',
        (api) => api.agregarTelefono().mutate({ id: ID, valor: '601 000 0001' }),
        'POST',
        `${URL}/${ID}/phones`,
      ],
      [
        'retirar un correo',
        (api) => api.quitarCorreo().mutate({ id: ID, idContacto: 'c1' }),
        'DELETE',
        `${URL}/${ID}/emails/c1`,
      ],
      [
        'retirar un teléfono',
        (api) => api.quitarTelefono().mutate({ id: ID, idContacto: 't1' }),
        'DELETE',
        `${URL}/${ID}/phones/t1`,
      ],
    ];

    for (const [nombre, mandar, verbo, url] of casos) {
      it(`${nombre} caduca la hoja de vida y el documento de los informes`, async () => {
        const cache = sembrar();
        TestBed.runInInjectionContext(() => mandar(TestBed.inject(ClienteApi)));
        await asentar();
        http.expectOne({ method: verbo, url }).flush(verbo === 'POST' ? { id: ID } : null);
        await asentar();

        expect(IMPRESOS.map((clave) => cache.getQueryState(clave)?.isInvalidated)).toEqual([
          true,
          true,
          true,
          true,
        ]);
      });
    }
  });

  afterEach(() => http.verify());
});

import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { HttpTestingController } from '@angular/common/http/testing';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { proveerApiSimulado } from '../../../testing/entorno';
import { CertificadoApi, esCorte, segundosDeEspera } from './certificado-api';
import { ConfirmacionDeCertificado, LecturaDeCertificado } from '../../core/api/tipos';

const URL = 'http://localhost:8081/v1/api/reference-standards';

/** Un PDF inventado: solo la cabecera, que es lo único que la prueba necesita. */
const ARCHIVO = new File(['%PDF-1.7 de prueba'], 'certificado-TH-0000-2026.pdf', {
  type: 'application/pdf',
});

const LECTURA: LecturaDeCertificado = {
  id: 'lec1',
  estado: 'SUBIDA',
  motivo: null,
  archivo: { huella: 'a'.repeat(64), nombre: ARCHIVO.name, paginas: 3, tamanoBytes: 18 },
  propuesta: null,
};

const CONFIRMACION: ConfirmacionDeCertificado = {
  idLectura: 'lec1',
  certificado: 'LE-2026-0412',
  empresaCalibradora: null,
  fechaCalibracion: null,
  vencimientoCertificado: '2027-11-12',
  rango: null,
  resolucion: null,
  incertidumbres: [],
  serieConfirmada: false,
};

/** La puerta al API del certificado de un patrón (2026-12-19): qué pide, con qué forma y qué caduca. */
describe('Puerta al API del certificado de un patrón', () => {
  let http: HttpTestingController;
  let cache: QueryClient;
  let api: CertificadoApi;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: proveerApiSimulado() });
    http = TestBed.inject(HttpTestingController);
    cache = TestBed.inject(QueryClient);
    api = TestBed.inject(CertificadoApi);
  });

  afterEach(() => http.verify());

  async function asentar(): Promise<void> {
    for (let i = 0; i < 10; i += 1) {
      await new Promise((seguir) => setTimeout(seguir, 0));
    }
  }

  it('pregunta si hay lectura solo cuando se le enciende', async () => {
    const encendida = signal(false);
    const consulta = TestBed.runInInjectionContext(() => api.disponibilidad(encendida));
    await asentar();
    http.expectNone(`${URL}/certificate-reading`);

    encendida.set(true);
    TestBed.tick();
    await asentar();
    http
      .expectOne(`${URL}/certificate-reading`)
      .flush({ lecturaDisponible: true, maximoBytes: 20971520, maximoPaginas: 30 });
    await asentar();

    expect(consulta.data()?.lecturaDisponible).toBe(true);
  });

  it('sube el PDF en la parte «archivo» y pide leerlo con leer=true', async () => {
    const subir = TestBed.runInInjectionContext(() => api.subir());
    const hecho = subir.mutateAsync({
      idPatron: 'p1',
      archivo: ARCHIVO,
      leer: true,
      senal: new AbortController().signal,
    });
    await asentar();

    const peticion = http.expectOne((p) => p.url === `${URL}/p1/certificate-readings`);
    expect(peticion.request.method).toBe('POST');
    expect(peticion.request.params.get('leer')).toBe('true');
    const cuerpo = peticion.request.body as FormData;
    expect(cuerpo).toBeInstanceOf(FormData);
    expect([...cuerpo.keys()]).toEqual(['archivo']);
    expect((cuerpo.get('archivo') as File).name).toBe('certificado-TH-0000-2026.pdf');
    peticion.flush(LECTURA, { status: 201, statusText: 'Created' });

    await expect(hecho).resolves.toEqual(LECTURA);
  });

  it('sin clave, sube el PDF sin leerlo: leer=false', async () => {
    const subir = TestBed.runInInjectionContext(() => api.subir());
    const hecho = subir.mutateAsync({
      idPatron: 'p1',
      archivo: ARCHIVO,
      leer: false,
      senal: new AbortController().signal,
    });
    await asentar();

    const peticion = http.expectOne((p) => p.url === `${URL}/p1/certificate-readings`);
    expect(peticion.request.params.get('leer')).toBe('false');
    peticion.flush(LECTURA);
    await hecho;
  });

  it('«Dejar de leer» corta la petición en el navegador y la promesa dice que fue un corte', async () => {
    const subir = TestBed.runInInjectionContext(() => api.subir());
    const corte = new AbortController();
    const hecho = subir.mutateAsync({
      idPatron: 'p1',
      archivo: ARCHIVO,
      leer: true,
      senal: corte.signal,
    });
    await asentar();
    const peticion = http.expectOne(`${URL}/p1/certificate-readings?leer=true`);

    corte.abort();

    expect(peticion.cancelled).toBe(true);
    const fallo = await hecho.catch((error: unknown) => error);
    expect(esCorte(fallo)).toBe(true);
  });

  it('confirmar manda el cuerpo tal cual y caduca el catálogo y la hoja de vida, no los PDF', async () => {
    const claves = [
      ['catalogo', 'patrones'],
      ['hoja-de-vida', 'e1'],
      [...CertificadoApi.CLAVE, 'disponibilidad'],
    ];
    for (const clave of claves) {
      cache.setQueryDefaults(clave, { gcTime: Infinity });
      cache.setQueryData(clave, {});
    }
    const confirmar = TestBed.runInInjectionContext(() => api.confirmar());
    const hecho = confirmar.mutateAsync({ idPatron: 'p1', confirmacion: CONFIRMACION });
    await asentar();

    const peticion = http.expectOne(`${URL}/p1/certificates`);
    expect(peticion.request.method).toBe('POST');
    expect(peticion.request.body).toEqual(CONFIRMACION);
    peticion.flush({ id: 'p1' });
    await hecho;
    await asentar();

    const caducado = (clave: readonly unknown[]) => cache.getQueryState(clave)?.isInvalidated;
    expect(caducado(['catalogo', 'patrones'])).toBe(true);
    expect(caducado(['hoja-de-vida', 'e1'])).toBe(true);
    expect(caducado([...CertificadoApi.CLAVE, 'disponibilidad'])).toBe(false);
  });

  describe('lo que confirmar deja en la caché del patrón', () => {
    const LISTA = ['catalogo', 'patrones'];
    const DETALLE = ['catalogo', 'patrones', 'p1'];

    beforeEach(() => {
      for (const clave of [LISTA, DETALLE]) {
        cache.setQueryDefaults(clave, { gcTime: Infinity });
      }
      cache.setQueryData(LISTA, [
        { id: 'p1', certificado: 'LE-2025-0398' },
        { id: 'p2', certificado: 'OTRO' },
      ]);
      cache.setQueryData(DETALLE, { id: 'p1', certificado: 'LE-2025-0398' });
    });

    async function confirmarCon(
      cuerpo: object | null,
      opciones?: { status: number; statusText: string },
    ): Promise<void> {
      const confirmar = TestBed.runInInjectionContext(() => api.confirmar());
      const hecho = confirmar
        .mutateAsync({ idPatron: 'p1', confirmacion: CONFIRMACION })
        .catch(() => undefined);
      await asentar();
      http.expectOne(`${URL}/p1/certificates`).flush(cuerpo, opciones);
      await hecho;
      await asentar();
    }

    const caducado = (clave: readonly unknown[]) => cache.getQueryState(clave)?.isInvalidated;

    it('al guardar, la respuesta queda en la lista y en el detalle, aunque la recarga falle después', async () => {
      await confirmarCon({ id: 'p1', certificado: 'LE-2026-0412' });

      expect(cache.getQueryData(LISTA)).toEqual([
        { id: 'p1', certificado: 'LE-2026-0412' },
        { id: 'p2', certificado: 'OTRO' },
      ]);
      expect(cache.getQueryData(DETALLE)).toEqual({ id: 'p1', certificado: 'LE-2026-0412' });
      expect(caducado(LISTA)).toBe(true);
    });

    it.each([
      ['sin respuesta', null, { status: 0, statusText: 'Unknown' }],
      ['con un 502', null, { status: 502, statusText: 'Bad Gateway' }],
      [
        'con 037, ya guardada',
        { code: 'ERR_EQUIPMENT_037' },
        { status: 409, statusText: 'Conflict' },
      ],
    ])('%s no se sabe cómo quedó el patrón: lo caduca', async (_, cuerpo, opciones) => {
      await confirmarCon(cuerpo, opciones);

      expect(caducado(LISTA)).toBe(true);
      expect(caducado(DETALLE)).toBe(true);
      expect(cache.getQueryData(DETALLE)).toEqual({ id: 'p1', certificado: 'LE-2025-0398' });
    });

    it('una decisión del servidor (400) no cambió nada: no caduca', async () => {
      await confirmarCon({ code: 'ERR_EQUIPMENT_007' }, { status: 400, statusText: 'Bad Request' });

      expect(caducado(LISTA)).toBe(false);
    });

    it('recargar el patrón lo pide al servidor aunque esté en la caché', async () => {
      const recarga = api.recargarPatron('p1');
      await asentar();
      http.expectOne(`${URL}/p1`).flush({ id: 'p1', certificado: 'LE-2026-0412' });

      await expect(recarga).resolves.toEqual({ id: 'p1', certificado: 'LE-2026-0412' });
      expect(cache.getQueryData(DETALLE)).toEqual({ id: 'p1', certificado: 'LE-2026-0412' });
    });
  });

  it('trae un PDF guardado por su huella, como binario, con el nombre que dice el servidor', async () => {
    const huella = 'b'.repeat(64);
    const consulta = TestBed.runInInjectionContext(() => api.pdf(signal('p1'), signal(huella)));
    await asentar();

    const peticion = http.expectOne(`${URL}/p1/certificates/${huella}`);
    expect(peticion.request.responseType).toBe('blob');
    peticion.flush(new Blob(['%PDF-1.7']), {
      headers: { 'Content-Disposition': 'inline; filename="LE-2025-0398.pdf"' },
    });
    await asentar();

    expect(consulta.data()?.nombre).toBe('LE-2025-0398.pdf');
    expect(consulta.data()?.pdf).toBeInstanceOf(Blob);
  });

  it('subir y confirmar no dejan en la caché el archivo ni lo confirmado; un PDF fallido no se repite', async () => {
    const subir = TestBed.runInInjectionContext(() => api.subir());
    const confirmar = TestBed.runInInjectionContext(() => api.confirmar());
    TestBed.runInInjectionContext(() => api.pdf(signal('p1'), signal('d'.repeat(64))));
    const subido = subir.mutateAsync({
      idPatron: 'p1',
      archivo: ARCHIVO,
      leer: false,
      senal: new AbortController().signal,
    });
    const confirmado = confirmar.mutateAsync({ idPatron: 'p1', confirmacion: CONFIRMACION });
    await asentar();
    http.expectOne(`${URL}/p1/certificate-readings?leer=false`).flush(LECTURA);
    http.expectOne(`${URL}/p1/certificates`).flush({ id: 'p1' });
    http.expectOne(`${URL}/p1/certificates/${'d'.repeat(64)}`).flush(new Blob(['%PDF-1.7']));
    await Promise.all([subido, confirmado]);

    // Las opciones de cada una: la batería quita los reintentos de todo, así que no se ven repitiendo.
    expect(
      cache
        .getMutationCache()
        .getAll()
        .map((mutacion) => mutacion.options.gcTime),
    ).toEqual([0, 0]);
    expect(
      cache
        .getQueryCache()
        .find({ queryKey: [...CertificadoApi.CLAVE, 'p1', 'pdf', 'd'.repeat(64)] })?.options.retry,
    ).toBe(false);
  });

  it('un PDF que no es del patrón responde con el código del catálogo, no un error genérico', async () => {
    const huella = 'c'.repeat(64);
    const consulta = TestBed.runInInjectionContext(() => api.pdf(signal('p1'), signal(huella)));
    await asentar();

    http
      .expectOne(`${URL}/p1/certificates/${huella}`)
      .flush(new Blob([JSON.stringify({ code: 'ERR_EQUIPMENT_039' })]), {
        status: 404,
        statusText: 'Not Found',
      });
    await asentar();

    expect((consulta.error() as HttpErrorResponse).error).toEqual({ code: 'ERR_EQUIPMENT_039' });
  });

  describe('casos límite (QA, ronda completa 2)', () => {
    it('solo un AbortError es un corte: otra DOMException es un fallo que hay que decir', () => {
      expect(esCorte(new DOMException('cortada', 'AbortError'))).toBe(true);
      expect(esCorte(new DOMException('sin permiso', 'NotAllowedError'))).toBe(false);
      expect(esCorte(new Error('AbortError'))).toBe(false);
    });

    it('con la señal ya cortada no sube nada y la promesa dice que fue un corte', async () => {
      const subir = TestBed.runInInjectionContext(() => api.subir());
      const corte = new AbortController();
      corte.abort();

      const fallo = await subir
        .mutateAsync({ idPatron: 'p1', archivo: ARCHIVO, leer: true, senal: corte.signal })
        .catch((error: unknown) => error);

      expect(esCorte(fallo)).toBe(true);
      http.expectNone(`${URL}/p1/certificate-readings?leer=true`);
    });

    it('el PDF no se pide sin huella, aunque haya patrón', async () => {
      const huella = signal('');
      TestBed.runInInjectionContext(() => api.pdf(signal('p1'), huella));
      await asentar();

      http.expectNone((p) => p.url.startsWith(`${URL}/p1/certificates/`));
      huella.set('e'.repeat(64));
      await asentar();
      http.expectOne(`${URL}/p1/certificates/${'e'.repeat(64)}`).flush(new Blob(['%PDF-1.7']));
      await asentar();
    });

    it('el PDF no se queda en la caché aunque la aplicación guarde las consultas cinco minutos', async () => {
      // La batería pone gcTime: 0 a todo; aquí el de la aplicación, para ver el que pone la consulta.
      cache.setDefaultOptions({
        ...cache.getDefaultOptions(),
        queries: { ...cache.getDefaultOptions().queries, gcTime: 5 * 60_000 },
      });
      const huella = 'f'.repeat(64);
      TestBed.runInInjectionContext(() => api.pdf(signal('p1'), signal(huella)));
      await asentar();
      http.expectOne(`${URL}/p1/certificates/${huella}`).flush(new Blob(['%PDF-1.7']));
      await asentar();

      expect(
        cache.getQueryCache().find({ queryKey: [...CertificadoApi.CLAVE, 'p1', 'pdf', huella] })
          ?.options.gcTime,
      ).toBe(0);
    });
  });

  describe('cuánto esperar tras un 429', () => {
    const conEspera = (valor: string | null, status = 429) =>
      new HttpErrorResponse({
        status,
        headers: valor === null ? new HttpHeaders() : new HttpHeaders({ 'Retry-After': valor }),
      });

    it('en segundos', () => {
      expect(segundosDeEspera(conEspera('1200'))).toBe(1200);
    });

    it('como fecha HTTP, contada desde ahora', () => {
      const ahora = new Date('2026-12-19T15:00:00Z');

      expect(segundosDeEspera(conEspera('Sat, 19 Dec 2026 15:10:00 GMT'), ahora)).toBe(600);
    });

    it('también en un 503: el PDF no se pudo revisar ahora (040)', () => {
      expect(segundosDeEspera(conEspera('20', 503))).toBe(20);
    });

    it('una fecha HTTP que ya pasó es esperar cero, no un número negativo', () => {
      const ahora = new Date('2026-12-19T15:00:00Z');

      expect(segundosDeEspera(conEspera('Sat, 19 Dec 2026 14:50:00 GMT'), ahora)).toBe(0);
    });

    it('sin cabecera, o si no es un 429 ni un 503, no lo sabe', () => {
      expect(segundosDeEspera(conEspera(null))).toBeNull();
      expect(segundosDeEspera(conEspera('60', 500))).toBeNull();
      expect(segundosDeEspera(conEspera('60', 502))).toBeNull();
    });
  });
});

import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar } from '../../../../testing/pantalla';
import { ESPERA_DEL_BUSCADOR_MS, ListaClientes, TAMANO_DE_TANDA } from './lista-clientes';

const API = 'http://localhost:8081/v1/api';
const URL_RESUMEN = `${API}/clients/overview`;

const FILAS = [
  {
    id: 'c1',
    razonSocial: 'Clínica del Norte',
    sigla: 'CDN',
    documento: '900123456',
    tipoIdentificacion: 'NIT_JURIDICO',
    estadoActivo: true,
    ciudades: ['Bogotá', 'Chía'],
    sedes: 2,
    equipos: 9,
    // De noche en Bogota: pasar por Date en UTC lo corre al dia siguiente.
    ultimoServicio: '2026-10-06T21:30:00',
  },
  {
    id: 'c2',
    razonSocial: 'Hospital San Rafael',
    sigla: 'HSR',
    documento: '860015888',
    tipoIdentificacion: 'NIT_JURIDICO',
    estadoActivo: true,
    ciudades: [],
    sedes: 1,
    equipos: 0,
  },
];

const TOTALES = { clientes: 2, sedes: 3, equipos: 9 };

const pagina = (
  filas: object[] = FILAS,
  total = filas.length,
  numero = 0,
  totales: object = TOTALES,
) => ({ filas, total, pagina: numero, tamano: TAMANO_DE_TANDA, totales });

/** Una tanda llena de clientes con identificadores propios, desde el número dado. */
const tanda = (desde: number, cuantos = TAMANO_DE_TANDA) =>
  Array.from({ length: cuantos }, (_, i) => ({
    ...FILAS[0],
    id: `c-${desde + i}`,
    razonSocial: `Cliente ${String(desde + i + 1).padStart(3, '0')}`,
  }));

describe('Listado de clientes', () => {
  let fixture: ComponentFixture<ListaClientes>;
  let http: HttpTestingController;

  function montar(autoridades: readonly string[] = ['client.read', 'equipment.read']): void {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades }),
        provideRouter([]),
      ],
    });
    fixture = TestBed.createComponent(ListaClientes);
    http = TestBed.inject(HttpTestingController);
  }

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent?.replace(/\s+/g, ' ') ?? '';
  const filas = () => [...raiz().querySelectorAll<HTMLTableRowElement>('tbody tr')];
  const celdas = (fila: HTMLTableRowElement) =>
    [...fila.querySelectorAll('td')].map((td) => td.textContent?.replace(/\s+/g, ' ').trim());
  const boton = (etiqueta: string) =>
    [...raiz().querySelectorAll('button')].find((b) => b.textContent?.trim() === etiqueta)!;
  const verMas = () => raiz().querySelector<HTMLButtonElement>('[data-ver-mas]');
  const pintadas = () => raiz().querySelector('[data-pintadas]')?.textContent?.trim();
  const delResumen = (peticion: { url: string }) => peticion.url === URL_RESUMEN;

  /** Responde la consulta del listado que esté pendiente y devuelve sus parámetros. */
  async function responder(
    cuerpo: object = pagina(),
    opciones?: { status: number; statusText: string },
  ): Promise<Record<string, string>> {
    let peticion: TestRequest | undefined;
    for (let intento = 0; intento < 20 && !peticion; intento += 1) {
      fixture.detectChanges();
      peticion = http.match(delResumen).at(-1);
      if (!peticion) {
        await new Promise((r) => setTimeout(r));
      }
    }
    if (!peticion) {
      throw new Error('La pantalla no pidió el listado');
    }
    const parametros = Object.fromEntries(
      peticion.request.params.keys().map((clave) => [clave, peticion!.request.params.get(clave)!]),
    );
    if (opciones) {
      peticion.flush(cuerpo, opciones);
    } else {
      peticion.flush(cuerpo);
    }
    await asentar(fixture);

    return parametros;
  }

  async function escribir(buscado: string): Promise<void> {
    const entrada = raiz().querySelector<HTMLInputElement>('#buscarClientes')!;
    entrada.value = buscado;
    entrada.dispatchEvent(new Event('input'));
    await new Promise((r) => setTimeout(r, ESPERA_DEL_BUSCADOR_MS + 50));
  }

  it('mientras carga lo dice, y lo dice a un lector de pantalla', () => {
    montar();
    fixture.detectChanges();

    expect(raiz().querySelector('[role="status"]')?.textContent).toContain('Cargando');
    http.match(() => true).forEach((p) => p.flush(pagina()));
  });

  it('pide una sola cosa, el listado contado por el servidor, de quince en quince (2026-12-04)', async () => {
    montar();
    expect(await responder()).toEqual({ tamano: '15', pagina: '0' });

    // Ni los clientes enteros, ni las sedes con sus áreas, ni los equipos por área, ni las ciudades:
    // http.verify() delataría cualquier otra petición.
    expect(TAMANO_DE_TANDA).toBe(15);
  });

  it('una fila por cliente, tal como llega, con sus sedes, ciudades, equipos y último servicio', async () => {
    montar();
    await responder();

    expect(filas().map((f) => f.getAttribute('data-cliente'))).toEqual(['c1', 'c2']);
    expect(celdas(filas()[0])).toEqual([
      'CDN Clínica del Norte',
      '900123456 NIT jurídico',
      'Bogotá · Chía',
      '2',
      '9',
      '06 oct 2026',
    ]);
    // Sin ciudades, equipos ni servicios, raya y ceros, no huecos.
    expect(celdas(filas()[1]).slice(2)).toEqual(['—', '1', '0', '—']);
  });

  it('la cabecera resume los totales del servidor, que no cambian con la búsqueda', async () => {
    montar();
    await responder(pagina(FILAS, 2, 0, { clientes: 108, sedes: 184, equipos: 3006 }));

    expect(texto()).toContain('108 clientes activos · 184 sedes · 3006 equipos instalados');
  });

  it('la sigla sale en su caja al lado del nombre, que enlaza a la ficha', async () => {
    montar();
    await responder();

    const primera = filas()[0];
    expect(primera.querySelector('[aria-hidden="true"]')?.textContent?.trim()).toBe('CDN');
    expect(primera.querySelector('a')?.getAttribute('href')).toBe('/clientes/c1');
  });

  it('el buscador espera a que se deje de escribir y manda el texto al servidor', async () => {
    montar();
    await responder();

    await escribir(' clínica ');
    expect((await responder(pagina([FILAS[0]])))['q']).toBe('clínica');
    expect(filas().map((f) => f.getAttribute('data-cliente'))).toEqual(['c1']);

    await escribir('zzz');
    await responder(pagina([]));
    expect(texto()).toContain('Ningún cliente activo coincide');
  });

  it('«Retirados» pide los retirados, y se marca pulsado', async () => {
    montar();
    await responder();
    boton('Retirados').click();

    expect((await responder())['retirados']).toBe('true');
    expect(boton('Retirados').getAttribute('aria-pressed')).toBe('true');
    expect(boton('Activos').getAttribute('aria-pressed')).toBe('false');
  });

  it('sin equipment.read no pinta las columnas ni el total de equipos; las ciudades sí', async () => {
    montar(['client.read']);
    await responder(
      pagina(
        FILAS.map((f) => ({ ...f, equipos: undefined, ultimoServicio: undefined })),
        2,
        0,
        { clientes: 2, sedes: 3 },
      ),
    );

    const cabeceras = [...raiz().querySelectorAll('th')].map((th) => th.textContent?.trim());
    expect(cabeceras).toEqual(['Cliente', 'Documento', 'Ciudades', 'Sedes']);
    expect(texto()).toContain('2 clientes activos · 3 sedes');
    expect(texto()).not.toContain('equipos instalados');
  });

  it('sin clientes no enseña una tabla vacía, sino que dice por dónde empezar', async () => {
    montar(['client.read', 'client.write', 'equipment.read']);
    await responder(pagina([], 0, 0, { clientes: 0, sedes: 0, equipos: 0 }));

    expect(raiz().querySelector('table')).toBeNull();
    expect(texto()).toContain('Empiece dando de alta el primero');
    expect(texto()).toContain('Nuevo cliente');
  });

  describe('Quien solo consulta, como el representante de un cliente (2026-10-26)', () => {
    it('no tiene «Nuevo cliente», que el servidor le rechazaría', async () => {
      montar(['client.read', 'equipment.read']);
      await responder(pagina([], 0, 0, { clientes: 0, sedes: 0, equipos: 0 }));

      expect(raiz().querySelector('a[href="/clientes/nuevo"]')).toBeNull();
    });

    it('sin clientes le dice que espere a que le asignen uno, no que dé de alta el primero', async () => {
      montar(['client.read', 'equipment.read']);
      await responder(pagina([], 0, 0, { clientes: 0, sedes: 0, equipos: 0 }));

      expect(texto()).toContain('Todavía no tiene ningún cliente asignado');
      expect(texto()).not.toContain('Empiece dando de alta');
    });
  });

  describe('Por tandas (2026-12-04)', () => {
    it('«Ver más» pide al servidor la tanda siguiente, que se suma a la anterior', async () => {
      montar();
      await responder(pagina(tanda(0), 40));
      expect(filas()).toHaveLength(15);
      expect(pintadas()).toBe('15 de 40');

      verMas()!.click();
      expect((await responder(pagina(tanda(15), 40, 1)))['pagina']).toBe('1');
      expect(filas()).toHaveLength(30);
      expect(filas()[0].textContent).toContain('Cliente 001');
      expect(verMas()!.textContent?.trim()).toBe('Ver 10 más');

      verMas()!.click();
      await responder(pagina(tanda(30, 10), 40, 2));
      expect(pintadas()).toBe('40 de 40');
      expect(verMas()).toBeNull();
    });

    it('mientras llega una tanda no la pide otra vez', async () => {
      montar();
      await responder(pagina(tanda(0), 40));

      verMas()!.click();
      fixture.detectChanges();
      verMas()!.click();
      fixture.detectChanges();

      expect(http.match(delResumen)).toHaveLength(1);
    });

    it('una lista que acaba justo al final de una tanda no ofrece una más, vacía', async () => {
      montar();
      await responder(pagina(tanda(0), 15));

      expect(pintadas()).toBe('15 de 15');
      expect(verMas()).toBeNull();
    });

    it('buscar empieza otra lista desde su primera tanda', async () => {
      montar();
      await responder(pagina(tanda(0), 40));
      verMas()!.click();
      await responder(pagina(tanda(15), 40, 1));

      await escribir('cliente');
      const parametros = await responder(pagina(tanda(100), 20));

      expect(parametros['pagina']).toBe('0');
      expect(filas()).toHaveLength(15);
    });
  });

  it('un fallo del API se enseña traducido, con el código real del backend', async () => {
    montar();
    await responder(
      { code: 'ERR_CLIENT_001', message: 'x', details: [] },
      { status: 404, statusText: 'Not Found' },
    );

    expect(raiz().querySelector('[role="alert"]')?.textContent).toContain('Ese cliente no existe');
  });
});

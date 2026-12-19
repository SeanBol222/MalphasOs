import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar, responderA } from '../../../../testing/pantalla';
import { instalarAlmacenamiento } from '../../../../testing/almacenamiento';
import { ESPERA_DEL_BUSCADOR_MS, ListaClientes, TAMANO_DE_TANDA } from './lista-clientes';

const API = 'http://localhost:8081/v1/api';
const URL_RESUMEN = `${API}/clients/overview`;
const URL_CIUDADES = `${API}/cities`;
const URL_PERSONAS = `${API}/persons`;
const URL_PAISES = `${API}/countries`;

const FILAS = [
  {
    id: 'c1',
    razonSocial: 'Clínica de ejemplo uno',
    sigla: 'CDN',
    documento: '900000000-1',
    tipoIdentificacion: 'NIT_JURIDICO',
    estadoActivo: true,
    ciudades: ['Bogotá', 'Chía'],
    sedes: 2,
    equipos: 9,
    fueraDeServicio: 0,
    // De noche en Bogota: pasar por Date en UTC lo corre al dia siguiente.
    ultimoServicio: '2026-10-06T21:30:00',
  },
  {
    id: 'c2',
    razonSocial: 'Clínica de ejemplo dos',
    sigla: 'CED',
    documento: '900000000-2',
    tipoIdentificacion: 'NIT_JURIDICO',
    estadoActivo: true,
    ciudades: [],
    sedes: 1,
    equipos: 0,
    fueraDeServicio: 0,
  },
];

const SITUACIONES = { todos: 2, fueraDeServicio: 0, sinServicioUnAnio: 1, sinEquipos: 1 };

const CIUDADES = [
  { id: 'ci1', nombre: 'Bogotá' },
  { id: 'ci2', nombre: 'Chía' },
];

const PERSONAS = [
  {
    identificador: 'p1',
    primerNombre: 'Ana',
    primerApellido: 'Ruiz',
    tipoPersona: 'SUPERVISOR',
    estadoActivo: true,
  },
  {
    identificador: 'p2',
    primerNombre: 'Luis',
    primerApellido: 'Mora',
    tipoPersona: 'ENGINEER',
    estadoActivo: true,
  },
  {
    identificador: 'p3',
    primerNombre: 'Eva',
    primerApellido: 'Sanz',
    tipoPersona: 'SUPERVISOR',
    estadoActivo: false,
  },
];

const TOTALES = { clientes: 2, sedes: 3, equipos: 9 };

const pagina = (
  filas: object[] = FILAS,
  total = filas.length,
  numero = 0,
  totales: object = TOTALES,
) => ({ filas, total, pagina: numero, tamano: TAMANO_DE_TANDA, totales, situaciones: SITUACIONES });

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
  let desinstalarAlmacenamiento: () => void;

  // El historial de los buscadores del panel vive en localStorage, que el corredor no tiene.
  beforeEach(() => (desinstalarAlmacenamiento = instalarAlmacenamiento()));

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

  afterEach(() => {
    try {
      http.verify();
    } finally {
      desinstalarAlmacenamiento();
    }
  });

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
      'CDN Clínica de ejemplo uno',
      '900000000-1 NIT jurídico',
      'Bogotá · Chía',
      '2',
      '9 Todos en servicio',
      '06 oct 2026',
      // La flecha del final, que dice que la fila se abre (2026-12-18).
      '',
    ]);
    // Sin ciudades, equipos ni servicios, raya y ceros, no huecos.
    expect(celdas(filas()[1]).slice(2)).toEqual(['—', '1', '0 Sin equipos', '—', '']);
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
    expect(texto()).toContain('Ningún cliente activo cumple estos filtros');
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
    expect(cabeceras).toEqual(['Cliente', 'Documento', 'Ciudades', 'Sedes', 'Abrir']);
    expect(texto()).toContain('2 clientes activos · 3 sedes');
    expect(texto()).not.toContain('equipos instalados');
  });

  it('sin equipment.read no dice los equipos aunque el servidor los cuente, y un cliente va en singular', async () => {
    montar(['client.read']);
    await responder(pagina(FILAS, 2, 0, { clientes: 1, sedes: 1, equipos: 9 }));

    expect(texto()).toContain('1 cliente activo · 1 sede');
    expect(texto()).not.toContain('equipos instalados');
  });

  it('cada recuadro de situación dice su número', async () => {
    montar();
    await responder();

    const numeros = Object.fromEntries(
      [...raiz().querySelectorAll('[data-situacion]')].map((r) => [
        r.getAttribute('data-situacion'),
        r.textContent?.replace(/\D+/g, ' ').trim(),
      ]),
    );
    expect(numeros['FUERA_DE_SERVICIO']).not.toBe(numeros['TODOS']);
  });

  it('filtrando por situación sin resultados no invita a dar de alta el primero', async () => {
    montar(['client.read', 'client.write', 'equipment.read']);
    await responder();
    raiz().querySelector<HTMLElement>('[data-situacion="SIN_EQUIPOS"]')!.click();
    await responder(pagina([], 0, 0, { clientes: 0, sedes: 0, equipos: 0 }));

    expect(texto()).not.toContain('Empiece dando de alta el primero');

    // «Quitar los filtros» quita también la situación.
    boton('Quitar los filtros').click();
    expect((await responder())['situacion']).toBeUndefined();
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

      expect(raiz().querySelector('[data-nuevo-cliente]')).toBeNull();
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

  describe('Recuadros, filtros y la ventana, como en Equipos (2026-12-06)', () => {
    const recuadro = (situacion: string) =>
      raiz().querySelector<HTMLButtonElement>(`[data-situacion="${situacion}"]`)!;

    async function escribirEn(id: string, escrito: string): Promise<void> {
      const campo = raiz().querySelector<HTMLInputElement>(`#${id}`)!;
      campo.value = escrito;
      campo.dispatchEvent(new Event('input'));
      await asentar(fixture);
    }

    async function elegir(id: string, escrito: string): Promise<void> {
      await escribirEn(id, escrito);
      raiz()
        .querySelector(`#${id}-lista [role="option"]`)!
        .dispatchEvent(new MouseEvent('mousedown'));
      await asentar(fixture);
    }

    it('los recuadros dicen cuántos hay de cada situación, y pulsar uno la pide y se marca', async () => {
      montar();
      await responder(pagina(FILAS, 2, 0, TOTALES));

      expect(recuadro('TODOS').getAttribute('aria-label')).toBe('Todos: 2');
      expect(recuadro('SIN_SERVICIO_UN_ANIO').getAttribute('aria-label')).toBe(
        'Sin servicio en un año: 1',
      );

      recuadro('SIN_EQUIPOS').click();
      expect((await responder(pagina([FILAS[1]])))['situacion']).toBe('SIN_EQUIPOS');
      expect(recuadro('SIN_EQUIPOS').getAttribute('aria-pressed')).toBe('true');
      expect(recuadro('TODOS').getAttribute('aria-pressed')).toBe('false');

      recuadro('TODOS').click();
      expect((await responder())['situacion']).toBeUndefined();
    });

    it('un cliente con equipos fuera de servicio lo dice en negrita bajo su número, sin color nuevo', async () => {
      montar();
      await responder(pagina([{ ...FILAS[0], fueraDeServicio: 3 }], 1));

      // Por peso y no por color, como en la maqueta «Clientes-Lista» (2026-12-18).
      const aviso = filas()[0].querySelectorAll('td')[4].querySelectorAll('span')[1];
      expect(aviso.textContent?.trim()).toBe('3 fuera de servicio');
      expect(aviso.classList).toContain('font-bold');
      expect(aviso.className).not.toContain('text-accent');
    });

    it('sin equipment.read no hay recuadros', async () => {
      montar(['client.read']);
      await responder(pagina(FILAS, 2, 0, { clientes: 2, sedes: 3 }));

      expect(raiz().querySelector('[data-situacion]')).toBeNull();
    });

    it('ciudad y supervisor se piden al abrir el panel, y solo a quien puede leerlos', async () => {
      montar(['client.read', 'equipment.read']);
      await responder();
      raiz().querySelector<HTMLButtonElement>('[data-filtros]')!.click();
      await asentar(fixture);

      http.expectNone(URL_CIUDADES);
      http.expectNone(URL_PERSONAS);
      expect(raiz().querySelector('#filtroCiudad')).toBeNull();
      expect(raiz().querySelector('#filtroSupervisor')).toBeNull();
    });

    it('las ciudades se ofrecen por nombre, aunque lleguen en otro orden', async () => {
      montar(['client.read', 'equipment.read', 'location.read', 'person.read']);
      await responder();
      raiz().querySelector<HTMLButtonElement>('[data-filtros]')!.click();
      await responderA(fixture, http, URL_CIUDADES, [
        { id: 'ci7', nombre: 'Popayán' },
        { id: 'ci8', nombre: 'Cartago' },
        { id: 'ci1', nombre: 'Bogotá' },
      ]);
      await responderA(fixture, http, URL_PERSONAS, PERSONAS);

      await escribirEn('filtroCiudad', 'o');
      const ofrecidas = [...raiz().querySelectorAll('#filtroCiudad-lista [role="option"]')].map(
        (o) => o.textContent?.trim(),
      );
      expect(ofrecidas).toEqual(['Bogotá', 'Cartago', 'Popayán']);
    });

    it('elegir ciudad y supervisor los manda por identificador y los pone en fichas que se quitan', async () => {
      montar(['client.read', 'equipment.read', 'location.read', 'person.read']);
      await responder();

      // Hasta abrir el panel no se piden las listas.
      http.expectNone(URL_CIUDADES);
      raiz().querySelector<HTMLButtonElement>('[data-filtros]')!.click();
      await responderA(fixture, http, URL_CIUDADES, CIUDADES);
      await responderA(fixture, http, URL_PERSONAS, PERSONAS);

      await elegir('filtroCiudad', 'bogo');
      expect((await responder())['idCiudad']).toBe('ci1');

      // Solo los supervisores activos: ni el ingeniero ni la retirada.
      await escribirEn('filtroSupervisor', 'a');
      const ofrecidos = [...raiz().querySelectorAll('#filtroSupervisor-lista [role="option"]')].map(
        (o) => o.textContent?.trim(),
      );
      expect(ofrecidos).toEqual(['Ana Ruiz']);
      raiz()
        .querySelector('#filtroSupervisor-lista [role="option"]')!
        .dispatchEvent(new MouseEvent('mousedown'));
      await asentar(fixture);
      const parametros = await responder();
      expect(parametros['idSupervisor']).toBe('p1');
      expect(parametros['idCiudad']).toBe('ci1');

      const fichas = [...raiz().querySelectorAll('[data-ficha]')].map((f) => f.textContent?.trim());
      expect(fichas).toEqual(['Ciudad: Bogotá', 'Supervisor: Ana Ruiz']);

      raiz().querySelector<HTMLButtonElement>('[data-ficha="ciudad"]')!.click();
      const sinCiudad = await responder();
      expect(sinCiudad['idCiudad']).toBeUndefined();
      expect(sinCiudad['idSupervisor']).toBe('p1');

      raiz().querySelector<HTMLButtonElement>('[data-ficha="supervisor"]')!.click();
      expect((await responder())['idSupervisor']).toBeUndefined();

      // «Retirados» también se dice en una ficha.
      boton('Retirados').click();
      await responder();
      expect(
        [...raiz().querySelectorAll('[data-ficha]')].map((f) => f.textContent?.trim()),
      ).toEqual(['Clientes: retirados']);
    });

    it('«Nuevo cliente» abre la ventana con el formulario, que dice la sigla, y Escape la cierra', async () => {
      montar(['client.read', 'client.write', 'equipment.read']);
      await responder();

      const abrir = raiz().querySelector<HTMLButtonElement>('[data-nuevo-cliente]')!;
      abrir.focus();
      abrir.click();
      await responderA(fixture, http, URL_PAISES, []);

      const ventana = raiz().querySelector<HTMLElement>('[role="dialog"]')!;
      expect(ventana.textContent).toContain('Nuevo cliente');
      const razon = ventana.querySelector<HTMLInputElement>('#razonSocial')!;
      razon.value = 'Clínica Dermatológica del Norte S.A.S.';
      razon.dispatchEvent(new Event('input'));
      await asentar(fixture);
      expect(ventana.querySelector('[data-sigla]')?.textContent).toContain('Su sigla será CDN');

      ventana.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
      await asentar(fixture);
      expect(raiz().querySelector('[role="dialog"]')).toBeNull();
      expect(document.activeElement).toBe(abrir);
    });
  });

  describe('La forma nueva (2026-12-18, cambio 14)', () => {
    const RETIRADO = {
      ...FILAS[0],
      id: 'c9',
      razonSocial: 'Consultorio antiguo de ejemplo',
      sigla: 'CAE',
      estadoActivo: false,
    };

    it('«Nuevo cliente» es rojo, con su icono, y es el único rojo de la lista', async () => {
      montar(['client.read', 'client.write', 'equipment.read']);
      await responder();

      const nuevo = raiz().querySelector<HTMLButtonElement>('[data-nuevo-cliente]')!;
      expect(nuevo.textContent?.trim()).toBe('Nuevo cliente');
      expect(nuevo.classList).toContain('boton-fuerte');
      expect(nuevo.firstElementChild?.getAttribute('data-icono')).toBe('mas');
      expect(raiz().querySelectorAll('.boton-fuerte, .boton-primario')).toHaveLength(1);
    });

    it('cada fila acaba en una flecha que abre la ficha, escondida al lector: el enlace es el nombre', async () => {
      montar();
      await responder();

      const flecha = filas()[0].querySelector<HTMLAnchorElement>('[data-flecha]')!;
      expect(flecha.getAttribute('href')).toBe('/clientes/c1');
      expect(flecha.getAttribute('aria-hidden')).toBe('true');
      expect(flecha.getAttribute('tabindex')).toBe('-1');
      expect(flecha.querySelector('[data-icono="flecha"]')).not.toBeNull();
    });

    it('un cliente retirado va en gris y dice «Retirado», en la fila y en su tarjeta', async () => {
      montar();
      await responder(pagina([FILAS[0], RETIRADO], 2));

      const [activo, retirado] = filas();
      expect(retirado.classList).toContain('text-neutral-700');
      expect(activo.classList).not.toContain('text-neutral-700');
      expect(retirado.querySelector('[data-retirado]')?.textContent?.trim()).toBe('Retirado');
      expect(activo.querySelector('[data-retirado]')).toBeNull();

      const tarjeta = raiz().querySelector('[data-tarjeta="c9"]')!;
      expect(tarjeta.querySelector('[data-retirado]')?.textContent?.trim()).toBe('Retirado');
      expect(tarjeta.className).toContain('border-l-neutral-400');
      expect(raiz().querySelector('[data-tarjeta="c1"]')!.className).toContain('border-l-ink');
    });

    it('«Ver más» es plano y con su icono', async () => {
      montar();
      await responder(pagina(tanda(0), 40));

      expect(verMas()!.classList).toContain('boton-plano');
      expect(verMas()!.firstElementChild?.getAttribute('data-icono')).toBe('mas');
    });

    it('tabla o tarjetas lo decide el ancho de la lista, no el de la pantalla, y nada desliza la página', async () => {
      montar();
      await responder();

      const lista = raiz().querySelector('[data-ancho-de-la-lista]')!;
      expect(lista.classList).toContain('@container');
      expect(raiz().querySelector('[data-envoltorio-de-la-tabla]')!.className).toBe(
        'hidden overflow-x-auto @4xl:block',
      );
      expect(raiz().querySelector('[data-tarjeta]')!.closest('ul')!.classList).toContain(
        '@4xl:hidden',
      );
      // Si un valor muy largo la desliza de lado, se puede deslizar también con el teclado.
      const envoltorio = raiz().querySelector('[data-envoltorio-de-la-tabla]')!;
      expect(envoltorio.getAttribute('role')).toBe('region');
      expect(envoltorio.getAttribute('tabindex')).toBe('0');
      expect(envoltorio.getAttribute('aria-label')).toBe(
        'Clientes registrados, se desplaza de lado',
      );
      // Ninguna clase de pantalla decide la forma de la lista.
      expect(lista.innerHTML).not.toMatch(/\b(max-)?md:hidden/);
    });

    it('una tarjeta dice equipos y sedes, y a la derecha los fuera de servicio o el último servicio', async () => {
      montar();
      await responder(pagina([{ ...FILAS[0], fueraDeServicio: 2 }, FILAS[1]], 2));

      const texto = (id: string) =>
        raiz().querySelector(`[data-tarjeta="${id}"]`)?.textContent?.replace(/\s+/g, ' ').trim();
      expect(texto('c1')).toBe(
        'CDN Clínica de ejemplo uno 900000000-1 · Bogotá · Chía 9 equipos · 2 sedes 2 fuera de servicio',
      );
      expect(texto('c2')).toBe('CED Clínica de ejemplo dos 900000000-2 · — 0 equipos · 1 sede —');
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

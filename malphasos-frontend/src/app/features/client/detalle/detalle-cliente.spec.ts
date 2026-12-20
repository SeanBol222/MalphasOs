import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { DetalleCliente } from './detalle-cliente';

const ID = '11111111-1111-1111-1111-111111111111';
const URL = `http://localhost:8081/v1/api/clients/${ID}`;
const URL_PAISES = 'http://localhost:8081/v1/api/countries';
const URL_SEDES = `${URL}/headquarters`;
const API = 'http://localhost:8081/v1/api';
const URL_RESUMEN_SEDES = `${API}/headquarters/summary`;
const URL_CONTEOS = `${API}/client-equipments/summary`;
const URL_PERSONAS = `${API}/persons`;
const URL_CIUDADES = `${API}/cities`;

/** Lo que dice el resumen de sedes: la cerrada no cuenta en las cifras. */
const RESUMEN_SEDES = [
  {
    id: 's1',
    nombre: 'Sede Norte',
    idCliente: ID,
    idCiudad: 'ci1',
    abierta: true,
    areas: [
      { id: 'a1', nombre: 'Urgencias', abierta: true },
      { id: 'a2', nombre: 'Laboratorio', abierta: true },
      { id: 'a3', nombre: 'Bodega', abierta: false },
    ],
  },
  {
    id: 's2',
    nombre: 'Sede Vieja',
    idCliente: ID,
    abierta: false,
    areas: [{ id: 'a4', nombre: 'Vieja', abierta: true }],
  },
];
const CONTEOS = [
  {
    idArea: 'a1',
    idSede: 's1',
    idCliente: ID,
    equipos: 5,
    fueraDeServicio: 1,
    ultimoServicio: '2026-10-06T21:30:00',
  },
  { idArea: 'a2', idSede: 's1', idCliente: ID, equipos: 3, fueraDeServicio: 0 },
];

/** Un identificador de verdad, no un alias corto: es lo que el usuario NO debe ver en pantalla. */
const ID_PAIS = '22222222-2222-2222-2222-222222222222';

const CLIENTE = {
  id: ID,
  razonSocial: 'Hospital Central',
  documento: '900000000-1',
  tipoIdentificacion: 'NIT_JURIDICO',
  idPais: ID_PAIS,
  estadoActivo: true,
  correos: [{ id: 'c1', valor: 'contacto@clinica-ejemplo.test', estadoActivo: true }],
  telefonos: [{ id: 't1', valor: '6010000001', estadoActivo: true }],
  // El nombre viene con el cliente (2026-11-02); p2 no tiene ficha, y el servidor no lo nombra.
  supervisores: [
    { idPersona: 'p1', nombre: 'Carolina Vélez', cargo: 'Ingeniera biomédica' },
    { idPersona: 'p2' },
  ],
};

const PAISES = [{ id: ID_PAIS, nombre: 'Colombia', codigoIso: 'CO', estadoActivo: true }];

// La cerrada primero: la ficha pone las abiertas delante, y con el orden ya bueno no se notaría.
const SEDES = [
  {
    id: 's2',
    nombre: 'Sede Vieja',
    idCliente: ID,
    calle: '1',
    carrera: '2',
    numero: '3',
    estadoActivo: false,
  },
  {
    id: 's1',
    nombre: 'Sede Norte',
    idCliente: ID,
    idCiudad: 'ci1',
    calle: '10',
    carrera: '20',
    numero: '30',
    estadoActivo: true,
  },
];

@Component({ selector: 'app-listado-falso', template: '' })
class ListadoFalso {}

describe('Ficha de un cliente', () => {
  let fixture: ComponentFixture<DetalleCliente>;
  let http: HttpTestingController;
  /** Los países solo se piden con location.read: el supervisor del cliente no lo tiene (2026-11-02). */
  let leePaises = true;

  /**
   * client.* y location.read, que es lo que tiene quien administra: lo que piden las demás autoridades
   * se prueba aparte, en «Las cifras».
   */
  function montar(
    autoridades: readonly string[] = [
      'client.read',
      'client.write',
      'client.delete',
      'location.read',
    ],
  ): void {
    leePaises = autoridades.includes('location.read');
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades }),
        provideRouter([{ path: 'clientes', component: ListadoFalso }]),
      ],
    });
    fixture = TestBed.createComponent(DetalleCliente);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('id', ID);
  }

  beforeEach(() => montar());

  /** Responde lo que la invalidacion de una escritura vuelve a pedir: la ficha, sus sedes y el resumen. */
  async function atenderRecargas(): Promise<void> {
    http.match(URL).forEach((p) => p.flush(CLIENTE));
    http.match(URL_SEDES).forEach((p) => p.flush(SEDES));
    http.match((r) => r.url === URL_RESUMEN_SEDES).forEach((p) => p.flush(RESUMEN_SEDES));
    await asentar();
  }

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';

  /**
   * Deja pasar tics hasta que las senales lleguen al DOM.
   *
   * <p><b>Sin {@code whenStable()} a proposito.</b> La aplicacion es zoneless y una peticion HTTP sin
   * responder cuenta como tarea pendiente, de modo que esperar la estabilidad mientras hay una en
   * vuelo no termina nunca: la prueba agota su tiempo en vez de fallar diciendo algo. Un tic vacio
   * basta para que las promesas de la consulta se resuelvan.
   */
  async function asentar(): Promise<void> {
    for (let i = 0; i < 20; i += 1) {
      fixture.detectChanges();
      await new Promise((seguir) => setTimeout(seguir, 0));
    }
    fixture.detectChanges();
  }

  /** Abre la pantalla y responde a sus dos consultas: el cliente y el catálogo de países. */
  async function abrir(
    cliente: object = CLIENTE,
    opciones?: { status: number; statusText: string },
  ): Promise<void> {
    fixture.detectChanges();
    await responder(URL, cliente, opciones);
    if (leePaises) {
      await responder(URL_PAISES, PAISES);
    }
    await responder(URL_SEDES, SEDES);
    http.match((r) => r.url === URL_RESUMEN_SEDES).forEach((p) => p.flush(RESUMEN_SEDES));
    await asentar();
  }

  async function responder(
    url: string,
    cuerpo: object,
    opciones?: { status: number; statusText: string },
  ): Promise<void> {
    for (let intento = 0; intento < 20; intento += 1) {
      fixture.detectChanges();
      const pendientes = http.match(url);
      if (pendientes.length) {
        if (opciones) {
          pendientes[0].flush(cuerpo, opciones);
        } else {
          pendientes[0].flush(cuerpo);
        }
        await asentar();

        return;
      }
      await new Promise((seguir) => setTimeout(seguir, 0));
    }

    throw new Error(`La pantalla no pidio ${url}`);
  }

  function pulsar(etiqueta: string): void {
    // Texto exacto: «Añadir» no es «Añadir correo», ni «Retirar» el «Retirar» de otra sección.
    const boton = [...raiz().querySelectorAll('button')].find(
      (b) => b.textContent?.replace(/\s+/g, ' ').trim() === etiqueta,
    );

    if (!boton) {
      throw new Error(`No hay ningun boton que diga "${etiqueta}"`);
    }

    boton.click();
    fixture.detectChanges();
  }

  it('mientras carga lo dice, y lo dice a un lector de pantalla', () => {
    fixture.detectChanges();
    http.expectOne(URL);
    http.match(URL_PAISES).forEach((p) => p.flush(PAISES));
    http.match(URL_SEDES).forEach((p) => p.flush(SEDES));
    http.match((r) => r.url === URL_RESUMEN_SEDES).forEach((p) => p.flush(RESUMEN_SEDES));

    expect(raiz().querySelector('[role="status"]')).toBeTruthy();
  });

  it('ensena los datos del cliente, con el tipo de documento y el pais en palabras', async () => {
    await abrir();

    expect(texto()).toContain('Hospital Central');
    expect(texto()).toContain('900000000-1');
    // El contrato da codigos —NIT_JURIDICO, un UUID de pais—; las palabras las pone el frontend.
    expect(texto()).toContain('NIT jurídico');
    expect(texto()).toContain('Colombia');
    // Y el identificador no se ve: un UUID en pantalla es una fuga de la base de datos.
    expect(texto()).not.toContain(ID_PAIS);
  });

  it('un cliente sin pais no ensena un identificador ni una linea vacia', async () => {
    await abrir({ ...CLIENTE, idPais: undefined });

    expect(texto()).toContain('Sin especificar');
  });

  it('si el catalogo de paises no se pudo consultar, no dice que el cliente no tiene pais', async () => {
    // Hasta el 2026-11-02 era el caso del grupo clients, que no tiene location.read y recibia 403; ahora
    // ese grupo no lo pide. Sigue valiendo para un fallo cualquiera: decir «sin especificar» seria afirmar
    // algo falso sobre el cliente.
    fixture.detectChanges();
    await responder(URL, CLIENTE);
    await responder(
      URL_PAISES,
      { code: 'ERR_LOCATION_001' },
      { status: 403, statusText: 'Forbidden' },
    );
    await responder(URL_SEDES, SEDES);
    await atenderRecargas();

    expect(texto()).toContain('No disponible');
    expect(texto()).not.toContain('Sin especificar');
  });

  it('ensena sus correos y telefonos', async () => {
    await abrir();

    expect(texto()).toContain('contacto@clinica-ejemplo.test');
    expect(texto()).toContain('6010000001');
  });

  describe('Los contactos retirados', () => {
    // El servidor los devuelve con estadoActivo en falso; hasta el 2026-12-11 la ficha los pintaba con
    // su «Quitar», como si siguieran vigentes.
    const CON_RETIRADOS = {
      ...CLIENTE,
      correos: [
        { id: 'c0', valor: 'viejo@clinica-ejemplo.test', estadoActivo: false },
        { id: 'c1', valor: 'contacto@clinica-ejemplo.test', estadoActivo: true },
      ],
      telefonos: [
        { id: 't0', valor: '6010000009', estadoActivo: false },
        { id: 't1', valor: '6010000001', estadoActivo: true },
      ],
    };

    const quitar = () =>
      [...raiz().querySelectorAll('[data-correos] button, [data-telefonos] button')].map(
        (b) => b.getAttribute('aria-label') ?? '',
      );

    it('no se ven ni se ofrecen para quitar: ni correos ni teléfonos', async () => {
      await abrir(CON_RETIRADOS);

      expect(texto()).not.toContain('viejo@clinica-ejemplo.test');
      expect(texto()).not.toContain('6010000009');
      expect(texto()).toContain('contacto@clinica-ejemplo.test');
      expect(texto()).toContain('6010000001');
      expect(quitar()).toEqual(['Retirar contacto@clinica-ejemplo.test', 'Retirar 6010000001']);
    });

    it('si todos están retirados, la ficha dice que no hay ninguno', async () => {
      await abrir({
        ...CLIENTE,
        correos: [{ id: 'c0', valor: 'viejo@clinica-ejemplo.test', estadoActivo: false }],
        telefonos: [{ id: 't0', valor: '6010000009', estadoActivo: false }],
      });

      expect(texto()).toContain('Sin correos registrados.');
      expect(texto()).toContain('Sin teléfonos registrados.');
      expect(quitar()).toEqual([]);
    });
  });

  describe('Lo que sale en los documentos (V72, V76)', () => {
    // Datos inventados. Los teléfonos los escogió alguien —t1 y t3, con enDocumentos—; los correos no, y
    // salen los dos primeros vigentes, que dice el servidor: el primero está retirado, así que si la ficha
    // contara posiciones marcaría c0.
    const CON_ELECCION = {
      ...CLIENTE,
      telefonos: [
        { id: 't1', valor: '601 000 0001', estadoActivo: true, enDocumentos: true },
        { id: 't2', valor: '601 000 0002', estadoActivo: true, enDocumentos: false },
        { id: 't3', valor: '300 000 0003', estadoActivo: true, enDocumentos: true },
      ],
      telefonosEnDocumentos: ['t1', 't3'],
      correos: [
        { id: 'c0', valor: 'viejo@clinica-ejemplo.test', estadoActivo: false },
        { id: 'c1', valor: 'contacto@clinica-ejemplo.test', estadoActivo: true },
        { id: 'c2', valor: 'compras@clinica-ejemplo.test', estadoActivo: true },
        { id: 'c3', valor: 'gerencia@clinica-ejemplo.test', estadoActivo: true },
      ],
      correosEnDocumentos: ['c1', 'c2'],
    };

    const franja = () => raiz().querySelector<HTMLElement>('[data-en-documentos]')!;
    const linea = (dato: string) =>
      franja().querySelector(`[data-${dato}]`)?.textContent?.replace(/\s+/g, ' ').trim();
    const salen = () =>
      [...raiz().querySelectorAll('[data-sale]')].map((s) =>
        s.closest('[data-contacto]')?.getAttribute('data-contacto'),
      );
    const valor = (id: string) =>
      raiz().querySelector(`[data-contacto="${id}"] [data-valor]`) as HTMLElement;

    it('la franja dice los teléfonos y los correos que se imprimen, los que dice el servidor, y por qué', async () => {
      await abrir(CON_ELECCION);

      expect(linea('telefonos-en-documentos')).toBe('601 000 0001 · 300 000 0003');
      expect(linea('correos-en-documentos')).toBe(
        'contacto@clinica-ejemplo.test · compras@clinica-ejemplo.test',
      );
      expect(linea('por-que')).toBe(
        'Los teléfonos los escogió alguien; de los correos salen los dos primeros registrados. Es lo que sale impreso en sus hojas de vida e informes.',
      );
    });

    it('si nadie escogió ninguna clase lo dice, y un cliente sin teléfonos no deja la línea vacía', async () => {
      await abrir({
        ...CON_ELECCION,
        telefonos: [],
        telefonosEnDocumentos: [],
      });

      expect(linea('telefonos-en-documentos')).toBe('Sin teléfonos');
      expect(linea('por-que')).toContain(
        'Nadie los ha escogido: salen los dos primeros registrados.',
      );
    });

    it('si solo se escogieron los correos, o las dos clases, el porqué lo dice por clase (QA)', async () => {
      // Las dos ramas que faltaban del porqué: con los correos escogidos y los teléfonos sin escoger la
      // frase es la simétrica, y con las dos escogidas, una sola. Lo escogido lo dice enDocumentos de los
      // vigentes; lo que sale, la lista del servidor.
      const soloCorreos = {
        ...CON_ELECCION,
        telefonos: CON_ELECCION.telefonos.map((t) => ({ ...t, enDocumentos: false })),
        telefonosEnDocumentos: ['t1', 't2'],
        correos: CON_ELECCION.correos.map((c) => ({ ...c, enDocumentos: c.id === 'c3' })),
        correosEnDocumentos: ['c3'],
      };
      await abrir(soloCorreos);

      expect(linea('telefonos-en-documentos')).toBe('601 000 0001 · 601 000 0002');
      expect(linea('correos-en-documentos')).toBe('gerencia@clinica-ejemplo.test');
      expect(linea('por-que')).toBe(
        'Los correos los escogió alguien; de los teléfonos salen los dos primeros registrados. Es lo que sale impreso en sus hojas de vida e informes.',
      );

      TestBed.resetTestingModule();
      montar();
      await abrir({
        ...soloCorreos,
        telefonos: CON_ELECCION.telefonos,
        telefonosEnDocumentos: ['t1', 't3'],
      });

      expect(linea('por-que')).toBe(
        'Los escogió alguien. Es lo que sale impreso en sus hojas de vida e informes.',
      );
    });

    it('en Contacto, cada uno que sale lo dice debajo en palabras y va en negrita, sin otro color', async () => {
      await abrir(CON_ELECCION);

      expect(salen()).toEqual(['c1', 'c2', 't1', 't3']);
      expect(raiz().querySelector('[data-sale]')?.textContent?.trim()).toBe(
        'Sale en los documentos',
      );
      expect(valor('c1').className).toContain('font-bold');
      expect(valor('c3').className).not.toContain('font-bold');
      const sinPeso = (el: HTMLElement) =>
        el.className
          .split(/\s+/)
          .filter((c) => c !== 'font-bold')
          .join(' ');
      expect(sinPeso(valor('c1'))).toBe(sinPeso(valor('c3')));
      expect(texto()).not.toContain('viejo@clinica-ejemplo.test');
    });

    it('un correo larguísimo se parte dentro de su fila, y la franja también lo parte', async () => {
      await abrir(CON_ELECCION);

      expect(valor('c1').className).toContain('[overflow-wrap:anywhere]');
      expect(valor('c1').parentElement!.className).toContain('min-w-0');
      expect(franja().querySelector('[data-correos-en-documentos]')!.className).toContain(
        '[overflow-wrap:anywhere]',
      );
    });

    it('quien edita el cliente escoge desde la franja: se abre la ventana, y al cerrarla el foco vuelve', async () => {
      await abrir(CON_ELECCION);
      const escoger = franja().querySelector<HTMLButtonElement>('[data-escoger-contactos]')!;

      expect(escoger.textContent?.trim()).toBe('Escoger contactos');
      expect(escoger.classList).toContain('boton-claro');
      escoger.focus();
      escoger.click();
      await asentar();
      http.match(URL).forEach((p) => p.flush(CON_ELECCION));
      await asentar();

      const ventana = raiz().querySelector<HTMLElement>('[data-contactos-en-documentos]')!;
      expect(ventana.getAttribute('role')).toBe('dialog');
      expect(ventana.querySelector('[data-del-cliente]')?.textContent?.trim()).toBe(
        'Cliente · Hospital Central',
      );

      ventana.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
      await asentar();

      expect(raiz().querySelector('[data-contactos-en-documentos]')).toBeNull();
      expect(document.activeElement).toBe(escoger);
    });

    it('quien solo lee ve qué sale, sin el botón de escoger', async () => {
      TestBed.resetTestingModule();
      montar(['client.read']);
      fixture.detectChanges();
      await responder(URL, CON_ELECCION);
      await responder(URL_SEDES, SEDES);
      http.match((r) => r.url === URL_RESUMEN_SEDES).forEach((p) => p.flush(RESUMEN_SEDES));
      await asentar();

      expect(linea('telefonos-en-documentos')).toBe('601 000 0001 · 300 000 0003');
      expect(franja().querySelector('[data-escoger-contactos]')).toBeNull();
    });
  });

  describe('Un solo rojo y los botones nuevos (cambio 10)', () => {
    const CON_TODO = [
      'client.read',
      'client.write',
      'client.delete',
      'person.read',
      'person.write',
      'location.read',
    ];

    async function abrirConTodo(): Promise<void> {
      TestBed.resetTestingModule();
      montar(CON_TODO);
      await abrir();
      http.match(URL_PERSONAS).forEach((p) => p.flush([]));
      await asentar();
    }

    const rojos = () =>
      [...raiz().querySelectorAll('.boton-fuerte, .boton-primario')].map((b) =>
        b.textContent?.replace(/\s+/g, ' ').trim(),
      );

    it('el único rojo es «Editar cliente»; «Nueva sede» y «Registrar» van planos, sin fondo', async () => {
      await abrirConTodo();

      expect(rojos()).toEqual(['Editar cliente']);
      expect(raiz().querySelector('[data-nueva-sede-abrir]')!.classList).toContain('boton-plano');
      expect(raiz().querySelector('[data-registrar-supervisor]')!.classList).toContain(
        'boton-plano',
      );
      // Ninguno de los botones de antes, blanco con borde o rojo de relleno.
      expect(raiz().querySelector('.boton-secundario, .boton-primario')).toBeNull();
    });

    it('cada botón empieza por su icono, y ninguno es un chulo', async () => {
      await abrirConTodo();

      for (const boton of raiz().querySelectorAll<HTMLButtonElement>('button')) {
        const icono = boton.firstElementChild;
        expect(icono?.getAttribute('data-icono'), boton.textContent?.trim()).toBeTruthy();
      }
    });

    it('los botones de la cabecera no parten su rótulo: si no caben, bajan de fila enteros', async () => {
      await abrirConTodo();

      const acciones = () => [
        ...raiz().querySelectorAll<HTMLButtonElement>('[data-acciones] button'),
      ];
      expect(raiz().querySelector('[data-acciones]')!.className).toContain('flex-wrap');
      for (const boton of acciones()) {
        expect(boton.className, boton.textContent?.trim()).toContain('whitespace-nowrap');
      }
      pulsar('Retirar');
      await asentar();
      expect(acciones().map((b) => b.textContent?.trim())).toEqual([
        'Editar cliente',
        'Confirmar retiro',
        'Cancelar',
      ]);
      for (const boton of acciones()) {
        expect(boton.className, boton.textContent?.trim()).toContain('whitespace-nowrap');
      }
    });

    it('al pedir confirmar el retiro, el rojo pasa a «Confirmar retiro» y el foco va a él', async () => {
      await abrirConTodo();
      pulsar('Retirar');
      await asentar();

      expect(rojos()).toEqual(['Confirmar retiro']);
      expect(raiz().querySelector('[data-editar-cliente-abrir]')!.classList).toContain(
        'boton-suave',
      );
      expect(document.activeElement).toBe(raiz().querySelector('[data-confirmar-retiro]'));

      pulsar('Cancelar');
      await asentar();
      expect(rojos()).toEqual(['Editar cliente']);
      expect(document.activeElement).toBe(raiz().querySelector('[data-retirar-cliente]'));
    });

    it('al añadir un teléfono, el rojo pasa a «Añadir»', async () => {
      await abrirConTodo();
      raiz().querySelector<HTMLButtonElement>('[data-anadir-telefono]')!.click();
      await asentar();

      expect(rojos()).toEqual(['Añadir']);
    });
  });

  describe('Registrar un supervisor abre el alta sobre la ficha (cambio 4)', () => {
    const CREDENCIALES = {
      persona: { identificador: 'p9', primerNombre: 'Ada', primerApellido: 'Ejemplo' },
      nombreUsuario: 'aejemplo',
      passwordTemporal: 'Abcd-Efgh-Jkmn-Pqrs',
    };
    const CON_EL_NUEVO = {
      ...CLIENTE,
      supervisores: [...CLIENTE.supervisores, { idPersona: 'p9', nombre: 'Ada Ejemplo' }],
    };

    function escribirEn(id: string, valor: string): void {
      const campo = raiz().querySelector<HTMLInputElement>(`#${id}`)!;
      campo.value = valor;
      campo.dispatchEvent(new Event('input'));
      fixture.detectChanges();
    }

    /** Lo que la ficha vuelve a pedir tras nombrar: el cliente ya con el supervisor nuevo. */
    async function atenderTodo(cliente: object): Promise<void> {
      for (let i = 0; i < 4; i += 1) {
        http.match(URL).forEach((p) => p.flush(cliente));
        http.match(URL_SEDES).forEach((p) => p.flush(SEDES));
        http.match((r) => r.url === URL_RESUMEN_SEDES).forEach((p) => p.flush(RESUMEN_SEDES));
        http.match(URL_PAISES).forEach((p) => p.flush(PAISES));
        http.match((r) => r.url.startsWith(URL_PERSONAS)).forEach((p) => p.flush([]));
        await asentar();
      }
    }

    it('con el cliente ya puesto; al terminar la ficha nombra al supervisor nuevo y el foco vuelve', async () => {
      TestBed.resetTestingModule();
      montar(['client.read', 'client.write', 'person.read', 'person.write', 'location.read']);
      await abrir();
      await atenderTodo(CLIENTE);

      const registrar = raiz().querySelector<HTMLButtonElement>('[data-registrar-supervisor]')!;
      expect(registrar.textContent?.trim()).toBe('Registrar');
      registrar.focus();
      registrar.click();
      await atenderTodo(CLIENTE);

      const ventana = raiz().querySelector<HTMLElement>('[data-nueva-persona]')!;
      expect(ventana.getAttribute('role')).toBe('dialog');
      expect(ventana.querySelector('[data-cliente-puesto]')?.textContent?.trim()).toBe(
        'Hospital Central',
      );
      // Una ventana sobre la ficha, no una página: la dirección no cambió.
      expect(TestBed.inject(Router).url).toBe('/');

      escribirEn('cedula', '1000000009');
      escribirEn('primerNombre', 'Ada');
      escribirEn('primerApellido', 'Ejemplo');
      escribirEn('nombreUsuario', 'aejemplo');
      escribirEn('correo-0', 'ada@clinica-ejemplo.test');
      await asentar();
      ventana.querySelector('form')!.dispatchEvent(new Event('submit'));
      await asentar();

      http.expectOne({ method: 'POST', url: `${URL_PERSONAS}/supervisors` }).flush(CREDENCIALES);
      await asentar();
      http.expectOne({ method: 'POST', url: `${URL}/supervisors/p9` }).flush(CON_EL_NUEVO);
      await atenderTodo(CON_EL_NUEVO);

      [...ventana.querySelectorAll<HTMLButtonElement>('button')]
        .find((b) => b.textContent?.trim() === 'Listo')!
        .click();
      await asentar();

      expect(raiz().querySelector('[data-nueva-persona]')).toBeNull();
      expect(
        [...raiz().querySelectorAll('[data-supervisor]')].map((li) =>
          li.textContent?.replace(/\s+/g, ' ').trim(),
        ),
      ).toContain('Ada Ejemplo Sin cargo Cargo Retirar');
      expect(document.activeElement).toBe(registrar);
    });

    /**
     * Revisión de seguridad (QA, 2026-12-18): cerrada la ventana del alta abierta desde la ficha, la
     * contraseña generada no queda ni en la ficha ni en la caché de consultas y mutaciones. Nace tapada,
     * así que se destapa antes para comprobar que estuvo.
     */
    async function hastaLaContrasenaDestapada(): Promise<HTMLElement> {
      TestBed.resetTestingModule();
      montar(['client.read', 'client.write', 'person.read', 'person.write', 'location.read']);
      await abrir();
      await atenderTodo(CLIENTE);
      raiz().querySelector<HTMLButtonElement>('[data-registrar-supervisor]')!.click();
      await atenderTodo(CLIENTE);
      const ventana = raiz().querySelector<HTMLElement>('[data-nueva-persona]')!;
      escribirEn('cedula', '1000000009');
      escribirEn('primerNombre', 'Ada');
      escribirEn('primerApellido', 'Ejemplo');
      escribirEn('nombreUsuario', 'aejemplo');
      escribirEn('correo-0', 'ada@clinica-ejemplo.test');
      await asentar();
      ventana.querySelector('form')!.dispatchEvent(new Event('submit'));
      await asentar();
      http.expectOne({ method: 'POST', url: `${URL_PERSONAS}/supervisors` }).flush(CREDENCIALES);
      await asentar();
      http.expectOne({ method: 'POST', url: `${URL}/supervisors/p9` }).flush(CON_EL_NUEVO);
      await atenderTodo(CON_EL_NUEVO);

      expect(raiz().innerHTML).not.toContain(CREDENCIALES.passwordTemporal);
      const mostrar = ventana.querySelector<HTMLButtonElement>('[data-mostrar]')!;
      expect(mostrar.textContent?.trim()).toBe('Mostrar');
      mostrar.click();
      await asentar();
      expect(texto()).toContain(CREDENCIALES.passwordTemporal);

      return ventana;
    }

    /** Las consultas y las mutaciones de la caché, serializadas. */
    function enLaCache(): string {
      const cliente = TestBed.inject(QueryClient);

      return JSON.stringify([
        cliente
          .getQueryCache()
          .getAll()
          .map((consulta) => consulta.state),
        cliente
          .getMutationCache()
          .getAll()
          .map((mutacion) => mutacion.state),
      ]);
    }

    it('tras «Listo», la contraseña no queda en la ficha ni en la caché (QA, seguridad)', async () => {
      const ventana = await hastaLaContrasenaDestapada();

      [...ventana.querySelectorAll<HTMLButtonElement>('button')]
        .find((b) => b.textContent?.trim() === 'Listo')!
        .click();
      await atenderTodo(CON_EL_NUEVO);

      expect(raiz().querySelector('[data-nueva-persona]')).toBeNull();
      expect(raiz().innerHTML).not.toContain(CREDENCIALES.passwordTemporal);
      expect(enLaCache()).not.toContain(CREDENCIALES.passwordTemporal);
      // La caché sí guardó lo de esta alta: no es que esté vacía.
      expect(enLaCache()).toContain('Ada Ejemplo');
    });

    it('tras la equis, tampoco (QA, seguridad)', async () => {
      const ventana = await hastaLaContrasenaDestapada();

      ventana.querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
      await atenderTodo(CON_EL_NUEVO);

      expect(raiz().querySelector('[data-nueva-persona]')).toBeNull();
      expect(raiz().innerHTML).not.toContain(CREDENCIALES.passwordTemporal);
      expect(enLaCache()).not.toContain(CREDENCIALES.passwordTemporal);
      expect(enLaCache()).toContain('Ada Ejemplo');
    });
  });

  it('anadir un correo manda el cuerpo que el contrato declara y refresca la ficha', async () => {
    await abrir();
    raiz().querySelector<HTMLButtonElement>('[data-anadir-correo]')!.click();
    await asentar();

    const campo = raiz().querySelector<HTMLInputElement>('#correoNuevo')!;
    campo.value = 'nuevo@clinica-ejemplo.test';
    campo.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    pulsar('Añadir');
    await asentar();

    const alta = http.expectOne({ method: 'POST', url: `${URL}/emails` });

    expect(alta.request.body).toEqual({ valor: 'nuevo@clinica-ejemplo.test' });
    alta.flush(CLIENTE);
    await asentar();

    // La segunda consulta es la que demuestra que la ficha se invalido: sin ella, el correo recien
    // anadido no apareceria hasta recargar la pagina.
    http.expectOne({ method: 'GET', url: URL }).flush(CLIENTE);
    await asentar();
    // La invalidacion alcanza tambien a las sedes, porque su clave cuelga de la del cliente.
    await atenderRecargas();

    // El formulario se cierra y el foco vuelve a «Añadir correo».
    expect(raiz().querySelector('#correoNuevo')).toBeNull();
    expect(document.activeElement).toBe(raiz().querySelector('[data-anadir-correo]'));
  });

  it('si mientras se añade un correo se abre otra cosa, la respuesta no la cierra', async () => {
    await abrir();
    raiz().querySelector<HTMLButtonElement>('[data-anadir-correo]')!.click();
    await asentar();
    const campo = raiz().querySelector<HTMLInputElement>('#correoNuevo')!;
    campo.value = 'nuevo@clinica-ejemplo.test';
    campo.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    pulsar('Añadir');
    await asentar();
    const alta = http.expectOne({ method: 'POST', url: `${URL}/emails` });

    // Mientras dice «Añadiendo…», se pide retirar al cliente.
    raiz().querySelector<HTMLButtonElement>('[data-retirar-cliente]')!.click();
    await asentar();
    alta.flush(CLIENTE);
    await asentar();
    http.match(URL).forEach((p) => p.flush(CLIENTE));
    await atenderRecargas();

    expect(raiz().querySelector('[data-confirmar-retiro]')).not.toBeNull();
    expect(texto()).toContain('No se borra nada');
  });

  it('un correo mal escrito no llega al servidor', async () => {
    await abrir();
    raiz().querySelector<HTMLButtonElement>('[data-anadir-correo]')!.click();
    await asentar();

    const campo = raiz().querySelector<HTMLInputElement>('#correoNuevo')!;
    campo.value = 'no-es-un-correo';
    campo.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    pulsar('Añadir');
    await asentar();

    http.expectNone({ method: 'POST', url: `${URL}/emails` });
    expect(texto()).toContain('nombre@dominio');
  });

  it('retirar un telefono llama al sub-recurso con su identificador', async () => {
    await abrir();

    raiz().querySelector<HTMLButtonElement>('button[aria-label="Retirar 6010000001"]')!.click();
    await asentar();

    http.expectOne({ method: 'DELETE', url: `${URL}/phones/t1` }).flush(null);
    await asentar();
    http.expectOne({ method: 'GET', url: URL }).flush(CLIENTE);
    await atenderRecargas();
  });

  describe('Retirar no es un clic', () => {
    it('el primer clic pide confirmacion y no manda nada', async () => {
      await abrir();
      pulsar('Retirar');

      http.expectNone({ method: 'DELETE', url: URL });
      // Y dice lo que va a pasar de verdad: el cliente no se borra.
      expect(texto()).toContain('No se borra nada');
    });

    it('confirmar retira y vuelve al listado', async () => {
      await abrir();
      pulsar('Retirar');
      pulsar('Confirmar retiro');
      await asentar();

      http.expectOne({ method: 'DELETE', url: URL }).flush(null);
      await asentar();
      await atenderRecargas();

      expect(TestBed.inject(Router).url).toBe('/clientes');
    });

    it('un cliente ya retirado no ofrece retirarse otra vez', async () => {
      await abrir({ ...CLIENTE, estadoActivo: false });

      expect(raiz().querySelector('[data-retirar-cliente]')).toBeNull();
    });
  });

  describe('Quien solo lee, como el supervisor del cliente (2026-10-26)', () => {
    // No se le ofrece lo que el servidor le rechazaría: editar y el contacto piden client.write, y
    // retirar, client.delete.
    async function abrirSoloLectura(sedes: object = SEDES): Promise<void> {
      TestBed.resetTestingModule();
      montar(['client.read']);
      fixture.detectChanges();
      await responder(URL, CLIENTE);
      await responder(URL_SEDES, sedes);
      http.match((r) => r.url === URL_RESUMEN_SEDES).forEach((p) => p.flush(RESUMEN_SEDES));
      await asentar();
    }

    const botones = () => [...raiz().querySelectorAll('button')].map((b) => b.textContent?.trim());

    it('no pide el catálogo de países, que no puede leer: respondería 403', async () => {
      await abrirSoloLectura();

      http.expectNone(URL_PAISES);
      expect(texto()).toContain('Hospital Central');
    });

    it('no tiene Editar, Retirar ni Nueva sede', async () => {
      await abrirSoloLectura();

      expect(raiz().querySelector(`a[href="/clientes/${ID}/editar"]`)).toBeNull();
      expect(raiz().querySelector(`a[href="/clientes/${ID}/sedes/nueva"]`)).toBeNull();
      expect(botones()).not.toContain('Retirar');
    });

    it('ve el contacto y no lo toca: ni quitar ni añadir', async () => {
      await abrirSoloLectura();

      expect(texto()).toContain('contacto@clinica-ejemplo.test');
      expect(texto()).toContain('6010000001');
      expect(botones()).not.toContain('Retirar');
      expect(botones()).not.toContain('Añadir correo');
      expect(botones()).not.toContain('Añadir teléfono');
      expect(raiz().querySelector('#correoNuevo')).toBeNull();
      expect(raiz().querySelector('#telefonoNuevo')).toBeNull();
    });

    it('sin sedes no le pide que abra la primera', async () => {
      await abrirSoloLectura([]);

      expect(texto()).toContain('todavía no tiene sedes registradas');
      expect(texto()).not.toContain('Abra la primera');
    });

    it('quien edita sin poder retirar ve Editar y no Retirar', async () => {
      TestBed.resetTestingModule();
      montar(['client.read', 'client.write']);
      await abrir();

      expect(raiz().querySelector('[data-editar-cliente-abrir]')).not.toBeNull();
      expect(raiz().querySelector('[data-retirar-cliente]')).toBeNull();
    });
  });

  describe('Editar y Nueva sede, en ventanas sobre la ficha (2026-12-09)', () => {
    /** Lo que la ventana pide: la ficha de nuevo, si acaso, y los catálogos, que aquí bastan vacíos. */
    async function responderALaVentana(): Promise<void> {
      for (let i = 0; i < 5; i += 1) {
        http.match(URL).forEach((p) => p.flush({ ...CLIENTE, sigla: 'HCE' }));
        http.match(URL_PAISES).forEach((p) => p.flush(PAISES));
        http.match(() => true).forEach((p) => p.flush([]));
        await asentar();
      }
    }

    const ventana = (cual: string) => raiz().querySelector<HTMLElement>(`[role="dialog"][${cual}]`);

    it('Editar abre la ventana con el cliente y sus siglas arriba, sin navegar', async () => {
      await abrir({ ...CLIENTE, sigla: 'HCE' });
      raiz().querySelector<HTMLButtonElement>('[data-editar-cliente-abrir]')!.click();
      await responderALaVentana();

      expect(ventana('data-editar-cliente')).not.toBeNull();
      expect(
        ventana('data-editar-cliente')!.querySelector('[data-del-cliente]')?.textContent?.trim(),
      ).toBe('Hospital Central · HCE');
      expect(ventana('data-editar-cliente')!.querySelector('h2')?.textContent).toContain(
        'Editar cliente',
      );
    });

    it('la equis la cierra y el foco vuelve al botón que la abrió', async () => {
      await abrir();
      const abrirla = raiz().querySelector<HTMLButtonElement>('[data-editar-cliente-abrir]')!;
      abrirla.focus();
      abrirla.click();
      await responderALaVentana();

      ventana('data-editar-cliente')!.querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
      await asentar();

      expect(ventana('data-editar-cliente')).toBeNull();
      expect(document.activeElement).toBe(abrirla);
    });

    it('Nueva sede abre su ventana, y Escape la cierra', async () => {
      await abrir();
      raiz().querySelector<HTMLButtonElement>('[data-nueva-sede-abrir]')!.click();
      await responderALaVentana();

      expect(ventana('data-nueva-sede')?.querySelector('h2')?.textContent).toContain('Nueva sede');
      expect(ventana('data-nueva-sede')!.querySelector('#nombre')).not.toBeNull();

      ventana('data-nueva-sede')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
      await asentar();

      expect(ventana('data-nueva-sede')).toBeNull();
    });
  });

  describe('Sus sedes', () => {
    it('las lista, cada una enlazada a su ficha', async () => {
      await abrir();

      const enlaces = [...raiz().querySelectorAll('a')].map((a) => a.getAttribute('href'));

      expect(texto()).toContain('Sede Norte');
      expect(enlaces).toContain('/sedes/s1');
    });

    it('el estado de una sede tambien se distingue por peso, no por color', async () => {
      await abrir();

      const estados = [...raiz().querySelectorAll('[data-sede] span')];
      const abierta = estados.find((e) => e.textContent?.trim() === 'Abierta')!;
      const cerrada = estados.find((e) => e.textContent?.trim() === 'Cerrada')!;

      // Desde el rediseño pesa lo que hay que mirar: la cerrada, que es la excepción.
      expect(cerrada.className).toContain('font-bold');
      expect(abierta.className).not.toContain('font-bold');
      expect(cerrada.className).not.toContain('text-accent');
    });

    it('cada tarjeta dice la dirección y cuántas áreas abiertas tiene, y van primero las abiertas', async () => {
      await abrir();

      const tarjetas = [...raiz().querySelectorAll('[data-sede]')];
      expect(tarjetas.map((t) => t.getAttribute('data-sede'))).toEqual(['s1', 's2']);
      expect(tarjetas[0].textContent).toContain('Calle 10 · Carrera 20 · N.º 30');
      expect(tarjetas[0].textContent?.replace(/\s+/g, ' ')).toContain('2 áreas');
    });

    it('sin sedes dice por donde empezar y para que sirven', async () => {
      fixture.detectChanges();
      await responder(URL, CLIENTE);
      await responder(URL_PAISES, PAISES);
      await responder(URL_SEDES, []);
      await atenderRecargas();

      expect(texto()).toContain('Abra la primera');
    });
  });

  it('un fallo del API se ensena traducido, con el codigo real del backend', async () => {
    await abrir(
      { code: 'ERR_CLIENT_001', message: 'Client not found', details: [] },
      { status: 404, statusText: 'Not Found' },
    );

    const aviso = raiz().querySelector('[role="alert"]');

    expect(aviso?.textContent).toContain('Ese cliente no existe');
    expect(aviso?.textContent).not.toContain('not found');
  });

  describe('Lo que WCAG exige y no se ve', () => {
    it('los dos campos de contacto tienen etiqueta asociada, y se marcan obligatorios', async () => {
      await abrir();

      for (const [boton, id] of [
        ['data-anadir-correo', 'correoNuevo'],
        ['data-anadir-telefono', 'telefonoNuevo'],
      ]) {
        raiz().querySelector<HTMLButtonElement>(`[${boton}]`)!.click();
        await asentar();
        expect(raiz().querySelector(`label[for="${id}"]`)?.textContent).toContain('*');
        expect(raiz().querySelector(`#${id}`)?.getAttribute('aria-required')).toBe('true');
        // Y el foco entra en el campo al abrirlo.
        expect(document.activeElement?.id).toBe(id);
      }
    });

    it('los controles respetan el area tactil minima', async () => {
      await abrir();

      for (const control of raiz().querySelectorAll('input, select, button')) {
        expect(control.className).toContain('min-h-tactil');
      }
    });

    it('el estado se dice en palabras, con el mismo color para activo y retirado', async () => {
      await abrir({ ...CLIENTE, estadoActivo: false });
      const retirado = raiz().querySelector('header p')!;

      expect(retirado.textContent).toContain('Cliente retirado');
      // La línea de arriba va en el rojo de la marca en los dos estados: el color no distingue.
      const clases = retirado.className;
      TestBed.resetTestingModule();
      montar();
      await abrir();
      expect(raiz().querySelector('header p')!.className).toBe(clases);
    });
  });

  describe('Las cifras, con las autoridades que las abren', () => {
    const TODAS = [
      'client.read',
      'client.write',
      'equipment.read',
      'person.read',
      'person.write',
      'location.read',
    ];

    async function abrirConTodo(): Promise<void> {
      TestBed.resetTestingModule();
      montar(TODAS);
      await abrir();
      await asentar();
      const conteos = http.match((r) => r.url === URL_CONTEOS);
      expect(conteos.map((r) => r.request.params.get('idCliente'))).toEqual([ID]);
      conteos.forEach((p) => p.flush(CONTEOS));
      http
        .match(URL_PERSONAS)
        .forEach((p) =>
          p.flush([{ identificador: 'p1', primerNombre: 'Carolina', primerApellido: 'Vélez' }]),
        );
      http.match(URL_CIUDADES).forEach((p) => p.flush([{ id: 'ci1', nombre: 'Bogotá' }]));
      await asentar();
    }

    const cifra = (etiqueta: string) =>
      [...raiz().querySelectorAll('dt')]
        .find((dt) => dt.textContent?.trim() === etiqueta)
        ?.nextElementSibling?.textContent?.trim();

    it('cuenta sedes y áreas abiertas, equipos y fuera de servicio, sin la sede cerrada', async () => {
      await abrirConTodo();

      expect(cifra('Sedes abiertas')).toBe('1');
      expect(cifra('Áreas de servicio')).toBe('2');
      expect(cifra('Equipos instalados')).toBe('8');
      expect(cifra('Fuera de servicio')).toBe('1');
      expect(raiz().querySelector('[data-sede="s1"]')?.textContent).toContain('Bogotá');
    });

    it('pide los conteos de este cliente y nombra a los supervisores que encuentra, con su cargo', async () => {
      await abrirConTodo();

      const supervisores = [...raiz().querySelectorAll('[data-supervisor]')].map((li) =>
        li.textContent?.replace(/\s+/g, ' ').trim(),
      );
      // Al otro el servidor no lo nombra —no tiene ficha—: no se inventa su nombre, y sin cargo se dice.
      expect(supervisores[0]).toContain('Carolina Vélez Ingeniera biomédica');
      expect(supervisores[1]).toContain('Supervisor Sin cargo');
      // «Registrar» abre el alta de un supervisor sobre la ficha (2026-12-18).
      expect(raiz().querySelector('[data-registrar-supervisor]')).not.toBeNull();
    });

    it('sin equipment.read ni person.read no pide ni pinta lo que no puede leer', async () => {
      await abrir();

      expect(cifra('Equipos instalados')).toBeUndefined();
      expect(http.match((r) => r.url === URL_CONTEOS)).toHaveLength(0);
      expect(http.match(URL_PERSONAS)).toHaveLength(0);
      expect(raiz().querySelector('[data-registrar-supervisor]')).toBeNull();
    });
  });

  describe('Sus supervisores, que ven lo del cliente y aprueban sus órdenes (V53)', () => {
    const PERSONAS = [
      {
        identificador: 'p1',
        primerNombre: 'Carolina',
        primerApellido: 'Vélez',
        tipoPersona: 'SUPERVISOR',
        estadoActivo: true,
      },
      {
        identificador: 'p3',
        primerNombre: 'Andrés',
        primerApellido: 'Mora',
        tipoPersona: 'SUPERVISOR',
        estadoActivo: true,
      },
      {
        identificador: 'p4',
        primerNombre: 'Iván',
        primerApellido: 'Ruiz',
        tipoPersona: 'ENGINEER',
        estadoActivo: true,
      },
      {
        identificador: 'p5',
        primerNombre: 'Lucía',
        primerApellido: 'Paz',
        tipoPersona: 'SUPERVISOR',
        estadoActivo: false,
      },
    ];
    const QUIEN_NOMBRA = ['client.read', 'client.write', 'person.read', 'location.read'];

    async function abrirCon(autoridades: readonly string[]): Promise<void> {
      TestBed.resetTestingModule();
      montar(autoridades);
      await abrir();
      http.match(URL_PERSONAS).forEach((p) => p.flush(PERSONAS));
      await asentar();
    }

    const opciones = () =>
      [...raiz().querySelectorAll<HTMLOptionElement>('#supervisorElegido option')]
        .filter((o) => o.value)
        .map((o) => o.textContent?.trim());

    function escribirEn(id: string, valor: string): void {
      const campo = raiz().querySelector<HTMLInputElement>(`#${id}`)!;
      campo.value = valor;
      campo.dispatchEvent(new Event('input'));
      fixture.detectChanges();
    }

    it('ofrece nombrar solo a supervisores activos que aún no lo son: un ingeniero aprobaría su trabajo', async () => {
      await abrirCon(QUIEN_NOMBRA);

      expect(opciones()).toEqual(['Andrés Mora']);
    });

    it('en una fila estrecha los botones bajan juntos y el nombre no se parte a mitad de palabra', async () => {
      await abrirCon(QUIEN_NOMBRA);

      const fila = raiz().querySelector('[data-supervisor] [data-fila-supervisor]')!;
      expect(fila.className).toContain('flex-wrap');
      // El nombre tiene base propia: con menos sitio al lado de los botones, los botones bajan.
      const nombre = fila.querySelector('[data-nombre-y-cargo]')!;
      expect(nombre.className).toContain('flex-[1_1_7rem]');
      expect(nombre.className).toContain('min-w-0');
      expect(nombre.className).not.toMatch(/(^|\s)flex-1(\s|$)/);
      expect(fila.querySelector('[data-cargo]')!.className).toContain('[overflow-wrap:anywhere]');
      // Los dos botones van juntos, a la derecha, y no se encogen.
      const botones = fila.querySelector('[data-acciones-supervisor]')!;
      expect(botones.className).toContain('ml-auto');
      expect(botones.className).toContain('shrink-0');
      expect([...botones.querySelectorAll('button')].map((b) => b.textContent?.trim())).toEqual([
        'Cargo',
        'Retirar',
      ]);
    });

    it('nombrar manda la persona elegida y su cargo al sub-recurso del cliente', async () => {
      await abrirCon(QUIEN_NOMBRA);
      const select = raiz().querySelector<HTMLSelectElement>('#supervisorElegido')!;
      select.value = 'p3';
      select.dispatchEvent(new Event('change'));
      escribirEn('cargoNuevo', 'Médico propietario');

      pulsar('Nombrar');
      await asentar();

      const peticion = http.expectOne(`${URL}/supervisors/p3`);
      expect(peticion.request.method).toBe('POST');
      expect(peticion.request.body).toEqual({ cargo: 'Médico propietario' });
      peticion.flush(CLIENTE);
      await asentar();
      // La ficha se vuelve a pedir: sin eso, el cambio no se veria hasta recargar.
      http.expectOne({ method: 'GET', url: URL }).flush(CLIENTE);
      await atenderRecargas();
    });

    it('sin cargo, lo manda nulo y no en blanco', async () => {
      await abrirCon(QUIEN_NOMBRA);
      const select = raiz().querySelector<HTMLSelectElement>('#supervisorElegido')!;
      select.value = 'p3';
      select.dispatchEvent(new Event('change'));
      escribirEn('cargoNuevo', '   ');

      pulsar('Nombrar');
      await asentar();

      const peticion = http.expectOne(`${URL}/supervisors/p3`);
      expect(peticion.request.body).toEqual({ cargo: null });
      peticion.flush(CLIENTE);
      await asentar();
      http.expectOne({ method: 'GET', url: URL }).flush(CLIENTE);
      await atenderRecargas();
    });

    it('sin elegir a nadie no se nombra', async () => {
      await abrirCon(QUIEN_NOMBRA);

      pulsar('Nombrar');
      await asentar();

      expect(http.match((r) => r.url.includes('/supervisors/'))).toHaveLength(0);
    });

    it('cambiar el cargo de uno manda un PATCH a su sub-recurso', async () => {
      await abrirCon(QUIEN_NOMBRA);

      raiz()
        .querySelector<HTMLButtonElement>(
          'button[aria-label="Cambiar el cargo de Carolina Vélez"]',
        )!
        .click();
      fixture.detectChanges();
      const campo = raiz().querySelector<HTMLInputElement>('#cargo-p1')!;
      expect(campo.value).toBe('Ingeniera biomédica');
      escribirEn('cargo-p1', 'Jefa de biomédica');
      pulsar('Guardar');
      await asentar();

      const peticion = http.expectOne(`${URL}/supervisors/p1`);
      expect(peticion.request.method).toBe('PATCH');
      expect(peticion.request.body).toEqual({ cargo: 'Jefa de biomédica' });
      peticion.flush(CLIENTE);
      await asentar();
      http.expectOne({ method: 'GET', url: URL }).flush(CLIENTE);
      await atenderRecargas();
    });

    it('si mientras se guarda un cargo se abre el de otro, la respuesta no cierra el otro (QA)', async () => {
      // La prueba del correo cubre cerrarSiSigueAbierto('correo'); la del cargo, que además mira de quién
      // es el campo abierto, no la ejercía: devolverle «() => this.cerrar()» dejaba la batería en verde.
      await abrirCon(QUIEN_NOMBRA);
      raiz().querySelector<HTMLButtonElement>('[data-cambiar-cargo="p1"]')!.click();
      fixture.detectChanges();
      escribirEn('cargo-p1', 'Jefa de biomédica');
      pulsar('Guardar');
      await asentar();
      const peticion = http.expectOne(`${URL}/supervisors/p1`);

      raiz().querySelector<HTMLButtonElement>('[data-cambiar-cargo="p2"]')!.click();
      await asentar();
      peticion.flush(CLIENTE);
      await asentar();
      http.match(URL).forEach((p) => p.flush(CLIENTE));
      await atenderRecargas();

      expect(raiz().querySelector('#cargo-p2')).not.toBeNull();
      expect(raiz().querySelector('#cargo-p1')).toBeNull();
    });

    it('retirar a uno llama al sub-recurso con su identificador', async () => {
      await abrirCon(QUIEN_NOMBRA);

      const boton = raiz().querySelector<HTMLButtonElement>(
        'button[aria-label="Retirar a Carolina Vélez como supervisor"]',
      )!;
      boton.click();
      await asentar();

      const peticion = http.expectOne(`${URL}/supervisors/p1`);
      expect(peticion.request.method).toBe('DELETE');
      peticion.flush({ ...CLIENTE, supervisores: [{ idPersona: 'p2' }] });
      await asentar();
      // La ficha se vuelve a pedir: sin eso, el cambio no se veria hasta recargar.
      http.expectOne({ method: 'GET', url: URL }).flush(CLIENTE);
      await atenderRecargas();
    });

    it('sin supervisores dice que sus órdenes no se pueden aprobar', async () => {
      TestBed.resetTestingModule();
      montar(QUIEN_NOMBRA);
      await abrir({ ...CLIENTE, supervisores: [] });
      http.match(URL_PERSONAS).forEach((p) => p.flush(PERSONAS));
      await asentar();

      expect(texto()).toContain('sus órdenes no se pueden aprobar hasta nombrar uno');
    });

    it('sin client.write los ve y no los toca', async () => {
      await abrirCon(['client.read', 'person.read', 'person.write']);

      expect(texto()).toContain('Carolina Vélez');
      expect(raiz().querySelector('#supervisorElegido')).toBeNull();
      expect(raiz().querySelector('button[aria-label^="Retirar a"]')).toBeNull();
      expect(raiz().querySelector('button[aria-label^="Cambiar el cargo"]')).toBeNull();
      // Registrar uno nuevo sin poder nombrarlo dejaría una cuenta que no ve nada.
      expect(raiz().querySelector('[data-registrar-supervisor]')).toBeNull();
    });
  });

  // Con location.read la ficha nombra también la ciudad de cada sede; las pruebas que no van de eso no
  // tienen por qué responderla.
  afterEach(() => {
    http.match(URL_CIUDADES).forEach((p) => p.flush([]));
    http.verify();
  });

  describe('un segundo clic mientras la primera petición sigue en curso (QA, ronda completa 2)', () => {
    async function escribirYAnadir(
      boton: string,
      campo: string,
      valor: string,
    ): Promise<HTMLButtonElement> {
      raiz().querySelector<HTMLButtonElement>(boton)!.click();
      await asentar();
      const entrada = raiz().querySelector<HTMLInputElement>(campo)!;
      entrada.value = valor;
      entrada.dispatchEvent(new Event('input'));
      fixture.detectChanges();
      const anadir = raiz().querySelector<HTMLButtonElement>('form button[type="submit"]')!;
      anadir.click();
      await asentar();
      expect(anadir.getAttribute('aria-disabled')).toBe('true');
      anadir.click();
      await asentar();

      return anadir;
    }

    it('«Añadir» un correo dos veces lo manda una sola', async () => {
      await abrir();
      await escribirYAnadir('[data-anadir-correo]', '#correoNuevo', 'nuevo@clinica-ejemplo.test');

      http.expectOne({ method: 'POST', url: `${URL}/emails` }).flush(CLIENTE);
      await asentar();
      await atenderRecargas();
    });

    it('«Añadir» un teléfono dos veces lo manda una sola', async () => {
      await abrir();
      await escribirYAnadir('[data-anadir-telefono]', '#telefonoNuevo', '6010000009');

      http.expectOne({ method: 'POST', url: `${URL}/phones` }).flush(CLIENTE);
      await asentar();
      await atenderRecargas();
    });

    it('«Confirmar retiro» dos veces retira una sola', async () => {
      await abrir();
      pulsar('Retirar');
      await asentar();
      const confirmar = raiz().querySelector<HTMLButtonElement>('[data-confirmar-retiro]')!;
      confirmar.click();
      await asentar();
      expect(confirmar.getAttribute('aria-disabled')).toBe('true');
      confirmar.click();
      await asentar();

      http.expectOne({ method: 'DELETE', url: URL }).flush(null);
      await asentar();
      await atenderRecargas();
    });
  });
});

import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar } from '../../../../testing/pantalla';
import { ESPERA_DEL_BUSCADOR_MS, ListaPersonas, TAMANO_DE_TANDA } from './lista-personas';

/**
 * El listado de personas. No tenía prueba propia hasta el rediseño del 2026-10-11: lo cubrían de
 * refilón las de las altas. Desde el 2026-12-04 la página la arma el servidor y llega por tandas.
 */
const API = 'http://localhost:8081/v1/api';
const URL_RESUMEN = `${API}/persons/overview`;

const FILAS = [
  {
    identificador: 'p1',
    primerNombre: 'Laura',
    primerApellido: 'Méndez',
    cedula: '1018456321',
    tipoPersona: 'ADMIN',
    estadoActivo: true,
    correo: 'laura@empresa.example',
    clientes: [],
  },
  {
    identificador: 'p2',
    primerNombre: 'Alan',
    primerApellido: 'Turing',
    cedula: '7778889990',
    tipoPersona: 'ENGINEER',
    estadoActivo: false,
    clientes: [],
  },
  {
    identificador: 'p3',
    primerNombre: 'Carolina',
    primerApellido: 'Vélez',
    cedula: '52887412',
    tipoPersona: 'SUPERVISOR',
    estadoActivo: true,
    clientes: [{ idCliente: 'c1', razonSocial: 'Clínica del Norte' }],
  },
  {
    identificador: 'p4',
    primerNombre: 'Marta',
    primerApellido: 'Ríos',
    cedula: '39774102',
    tipoPersona: 'SUPERVISOR',
    estadoActivo: true,
    clientes: [],
  },
  // Supervisa a dos clientes, con cargos distintos (V53).
  {
    identificador: 'p7',
    primerNombre: 'Andrés',
    primerApellido: 'Pardo',
    cedula: '1020774512',
    tipoPersona: 'SUPERVISOR',
    estadoActivo: true,
    clientes: [
      { idCliente: 'c1', razonSocial: 'Clínica del Norte', cargo: 'Ingeniero biomédico' },
      { idCliente: 'c2', razonSocial: 'Consultorio Sur', cargo: 'Asesor' },
    ],
  },
];

const POR_TIPO = { ENGINEER: 1, ADMIN: 1, SUPER_ADMIN: 1, SUPERVISOR: 4 };

const pagina = (
  filas: object[] = FILAS,
  total = filas.length,
  numero = 0,
  porTipo: object = POR_TIPO,
) => ({ filas, total, pagina: numero, tamano: TAMANO_DE_TANDA, porTipo });

/** Una tanda llena de personas con identificadores propios, desde el número dado. */
const tanda = (desde: number, cuantas = TAMANO_DE_TANDA) =>
  Array.from({ length: cuantas }, (_, i) => ({
    ...FILAS[3],
    identificador: `p-${desde + i}`,
    primerNombre: `Persona ${String(desde + i + 1).padStart(3, '0')}`,
  }));

/** Un administrador: ve todo y registra a la gente del cliente, no a la de la casa. */
const ADMIN = ['person.read', 'person.write', 'client.read'];

describe('Listado de personas', () => {
  let fixture: ComponentFixture<ListaPersonas>;
  let http: HttpTestingController;

  function montar(autoridades: readonly string[] = ADMIN): void {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades }),
        provideRouter([]),
      ],
    });
    fixture = TestBed.createComponent(ListaPersonas);
    http = TestBed.inject(HttpTestingController);
  }

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent?.replace(/\s+/g, ' ') ?? '';
  const fila = (id: string) => raiz().querySelector<HTMLTableRowElement>(`[data-persona="${id}"]`);
  const tarjeta = (id: string) => raiz().querySelector<HTMLElement>(`[data-tarjeta="${id}"]`);
  const celdas = (id: string) =>
    [...(fila(id)?.querySelectorAll('td') ?? [])].map((td) =>
      td.textContent?.replace(/\s+/g, ' ').trim(),
    );
  const ids = () =>
    [...raiz().querySelectorAll('[data-persona]')].map((f) => f.getAttribute('data-persona'));
  const boton = (empieza: string) =>
    [...raiz().querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith(empieza))!;
  const verMas = () => raiz().querySelector<HTMLButtonElement>('[data-ver-mas]');
  const pintadas = () => raiz().querySelector('[data-pintadas]')?.textContent?.trim();
  const delResumen = (peticion: { url: string }) => peticion.url === URL_RESUMEN;

  /** Responde la consulta del listado que esté pendiente y devuelve sus parámetros. */
  async function responder(cuerpo: object = pagina()): Promise<Record<string, string[]>> {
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
      peticion.request.params
        .keys()
        .map((clave) => [clave, peticion!.request.params.getAll(clave)!]),
    );
    peticion.flush(cuerpo);
    await asentar(fixture);

    return parametros;
  }

  async function escribir(buscado: string): Promise<void> {
    const entrada = raiz().querySelector<HTMLInputElement>('#buscarPersonas')!;
    entrada.value = buscado;
    entrada.dispatchEvent(new Event('input'));
    await new Promise((r) => setTimeout(r, ESPERA_DEL_BUSCADOR_MS + 50));
  }

  it('pide una sola cosa, el listado armado por el servidor, de quince en quince (2026-12-04)', async () => {
    montar();
    expect(await responder()).toEqual({ tamano: ['15'], pagina: ['0'] });

    // Ni las personas enteras ni los clientes enteros: http.verify() delataría cualquier otra petición.
    expect(TAMANO_DE_TANDA).toBe(15);
  });

  it('cada persona con sus iniciales, su correo, su función y su cliente', async () => {
    montar();
    await responder();

    expect(celdas('p1')).toEqual([
      'LM Laura Méndez laura@empresa.example',
      '1018456321',
      'Administrador',
      'De la casa',
      'Activa',
      '',
    ]);
    expect(celdas('p3').slice(2, 4)).toEqual(['Supervisor del cliente', 'Clínica del Norte']);
    // Desde V53 toda persona tiene cuenta: la columna que lo decía salió.
    expect(texto()).not.toContain('Sin cuenta');
  });

  it('un supervisor de dos clientes los dice los dos, cada uno con su cargo', async () => {
    montar();
    await responder();

    expect(celdas('p7')[3]).toBe(
      'Clínica del Norte (Ingeniero biomédico) · Consultorio Sur (Asesor)',
    );
    // Un supervisor sin nombrar en ningún cliente no se inventa uno.
    expect(celdas('p4')[3]).toBe('—');
  });

  it('las iniciales van en mayúscula aunque el nombre llegue en minúscula', async () => {
    montar();
    await responder(pagina([{ ...FILAS[0], primerNombre: 'laura', primerApellido: 'méndez' }]));

    expect(celdas('p1')[0]).toMatch(/^LM /);
  });

  it('las iniciales de la casa van en tinta y las del cliente en papel', async () => {
    montar();
    await responder();

    expect(fila('p1')!.querySelector('[aria-hidden="true"]')!.className).toContain('bg-ink');
    expect(fila('p3')!.querySelector('[aria-hidden="true"]')!.className).toContain(
      'bg-neutral-200',
    );
  });

  it('el estado se marca por peso: la retirada no pesa', async () => {
    montar();
    await responder();

    expect(fila('p1')!.querySelector('td:nth-last-child(2)')!.className).toContain('font-bold');
    expect(fila('p2')!.querySelector('td:nth-last-child(2)')!.className).not.toContain('font-bold');
  });

  describe('La forma de Equipos (2026-12-18)', () => {
    it('cada fila lleva una flecha que abre la persona, oculta al lector: el enlace es el nombre', async () => {
      montar();
      await responder();

      const flecha = fila('p1')!.querySelector('td:last-child a')!;
      expect(flecha.getAttribute('href')).toBe('/personas/p1');
      expect(flecha.getAttribute('aria-hidden')).toBe('true');
      expect(flecha.getAttribute('tabindex')).toBe('-1');
      expect(flecha.querySelector('[data-icono="flecha"]')).not.toBeNull();
    });

    it('tabla o tarjetas lo decide el ancho de la lista, no el de la pantalla, y la página no se desliza', async () => {
      // A 768-950 px, con el menú lateral, la tabla no cabía y la página se corría de lado (QA, 2026-12-18).
      montar();
      await responder();

      const tabla = raiz().querySelector('table')!;
      const envoltorio = tabla.parentElement!;
      expect(envoltorio.hasAttribute('data-envoltorio-de-la-tabla')).toBe(true);
      expect([...envoltorio.classList]).toEqual(
        expect.arrayContaining(['hidden', '@2xl:block', 'overflow-x-auto']),
      );
      expect(envoltorio.closest('.\\@container')).not.toBeNull();
      expect(tarjeta('p1')!.closest('ul')!.closest('.\\@container')).toBe(
        envoltorio.closest('.\\@container'),
      );
      // Nada decide por el ancho de la pantalla.
      expect(tabla.className).not.toMatch(/(^|\s)(max-)?md:hidden/);
      expect(tarjeta('p1')!.closest('ul')!.className).not.toMatch(/(^|\s)(max-)?md:hidden/);
    });

    it('una persona retirada va en gris, en la tabla y en su tarjeta', async () => {
      montar();
      await responder();

      expect(fila('p2')!.className).toContain('text-neutral-700');
      expect(fila('p1')!.className).not.toContain('text-neutral-700');
      expect(tarjeta('p2')!.querySelector('a')!.className).toContain('text-neutral-700');
      expect(tarjeta('p1')!.querySelector('a')!.className).not.toContain('text-neutral-700');
    });

    it('los recuadros se reparten por el ancho de la lista, y el rótulo no parte la palabra', async () => {
      // «ADMINISTRADORES» se salía de su recuadro a 320 px y entre 768 y 950 (QA, 2026-12-18).
      montar();
      await responder();

      const grupo = raiz().querySelector('[role="group"][aria-label="Ver solo"]')!;
      expect([...grupo.classList]).toEqual(
        expect.arrayContaining(['grid-cols-2', '@2xl:grid-cols-4']),
      );
      expect(grupo.closest('[data-ancho-de-la-lista]')).not.toBeNull();
      const rotulo = boton('Administradores').querySelector('span')!;
      expect([...rotulo.classList]).toEqual(
        expect.arrayContaining([
          'whitespace-nowrap',
          'text-[0.625rem]',
          'tracking-[0.04em]',
          '@md:text-[0.6875rem]',
          '@md:tracking-[0.12em]',
        ]),
      );
      // Nada de esto decide por el ancho de la pantalla.
      for (const el of [grupo, ...grupo.querySelectorAll('*')]) {
        expect(el.className.toString()).not.toMatch(/(^|\s)(max-)?md:/);
      }
    });

    it('el recuadro elegido va en tinta', async () => {
      montar();
      await responder();

      expect(boton('Todas').className).toContain('bg-ink');
      expect(boton('Ingenieros').className).not.toContain('bg-ink');
    });

    it('en un teléfono, una tarjeta por persona que la abre entera, con su función y su cliente', async () => {
      montar();
      await responder();

      const supervisora = tarjeta('p3')!;
      expect(supervisora.querySelector('a')!.getAttribute('href')).toBe('/personas/p3');
      expect(supervisora.textContent?.replace(/\s+/g, ' ').trim()).toBe(
        'CV Carolina Vélez Supervisor del cliente · Clínica del Norte 52887412 Activa',
      );
      // La tabla se esconde en un teléfono y las tarjetas en el escritorio: no conviven a la vista.
      expect(supervisora.parentElement!.classList).toContain('@2xl:hidden');
    });

    it('la gente de la casa lleva el filo de tinta en su tarjeta, la del cliente no', async () => {
      montar();
      await responder();

      expect(tarjeta('p1')!.querySelector('a')!.className).toContain('border-l-ink');
      expect(tarjeta('p3')!.querySelector('a')!.className).not.toContain('border-l-ink');
    });

    it('«Registrar persona» y «Ver más» llevan el formato nuevo, con icono', async () => {
      montar();
      await responder(pagina(tanda(0), 40));

      expect(boton('Registrar persona').className).toContain('boton-fuerte');
      expect(boton('Registrar persona').firstElementChild?.getAttribute('data-icono')).toBe('mas');
      expect(verMas()!.className).toContain('boton-plano');
      expect(verMas()!.firstElementChild?.getAttribute('data-icono')).toBe('mas');
    });
  });

  describe('Filtrar', () => {
    it('cada botón dice cuántas hay, y el super usuario cuenta como administrador', async () => {
      montar();
      await responder();

      expect(
        [...raiz().querySelectorAll('[role="group"] button')].map((b) =>
          b.textContent?.replace(/\s+/g, ' ').trim(),
        ),
      ).toEqual(['Todas 7', 'Ingenieros 1', 'Administradores 2', 'Supervisores 4']);
    });

    it('elegir una función la pide al servidor, y se marca pulsada', async () => {
      montar();
      await responder();
      boton('Supervisores').click();

      expect((await responder(pagina([FILAS[2]])))['tipo']).toEqual(['SUPERVISOR']);
      expect(ids()).toEqual(['p3']);
      expect(boton('Supervisores').getAttribute('aria-pressed')).toBe('true');
    });

    it('los administradores piden a los dos de la casa', async () => {
      montar();
      await responder();
      boton('Administradores').click();

      expect((await responder(pagina([FILAS[0]])))['tipo']).toEqual(['ADMIN', 'SUPER_ADMIN']);
    });

    it('escribir letra a letra hace una sola petición, la del texto entero', async () => {
      montar();
      await responder();

      const entrada = raiz().querySelector<HTMLInputElement>('#buscarPersonas')!;
      for (const parcial of ['v', 've', 'vel']) {
        entrada.value = parcial;
        entrada.dispatchEvent(new Event('input'));
        fixture.detectChanges();
      }
      await new Promise((r) => setTimeout(r, ESPERA_DEL_BUSCADOR_MS + 50));
      fixture.detectChanges();

      const pedidas = http.match(delResumen);
      expect(pedidas.map((p) => p.request.params.get('q'))).toEqual(['vel']);
      pedidas.forEach((p) => p.flush(pagina([FILAS[2]])));
    });

    it('el buscador espera a que se deje de escribir y manda el texto al servidor', async () => {
      montar();
      await responder();

      await escribir(' velez ');
      expect((await responder(pagina([FILAS[2]])))['q']).toEqual(['velez']);
      expect(ids()).toEqual(['p3']);

      await escribir('zzz');
      await responder(pagina([]));
      expect(texto()).toContain('No hay personas que coincidan');
    });
  });

  describe('Por tandas (2026-12-04)', () => {
    it('«Ver más» pide al servidor la tanda siguiente, que se suma a la anterior', async () => {
      montar();
      await responder(pagina(tanda(0), 40));
      expect(ids()).toHaveLength(15);
      expect(pintadas()).toBe('15 de 40 personas');

      verMas()!.click();
      expect((await responder(pagina(tanda(15), 40, 1)))['pagina']).toEqual(['1']);
      expect(ids()).toHaveLength(30);
      expect(ids()[0]).toBe('p-0');
      expect(verMas()!.textContent?.trim()).toBe('Ver 10 más');

      verMas()!.click();
      await responder(pagina(tanda(30, 10), 40, 2));
      expect(pintadas()).toBe('40 de 40 personas');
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

      expect(pintadas()).toBe('15 de 15 personas');
      expect(verMas()).toBeNull();
    });

    it('filtrar empieza otra lista desde su primera tanda', async () => {
      montar();
      await responder(pagina(tanda(0), 40));
      verMas()!.click();
      await responder(pagina(tanda(15), 40, 1));

      boton('Ingenieros').click();
      const parametros = await responder(pagina(tanda(100), 20));

      expect(parametros['pagina']).toEqual(['0']);
      expect(ids()).toHaveLength(15);
    });
  });

  describe('Registrar persona', () => {
    const opciones = () =>
      [...raiz().querySelectorAll('#altas-de-personas button')].map((b) => b.textContent?.trim());
    const ventana = () => raiz().querySelector<HTMLElement>('[data-nueva-persona]');

    async function elegir(opcion: string): Promise<void> {
      boton('Registrar persona').click();
      await asentar(fixture);
      [...raiz().querySelectorAll<HTMLButtonElement>('#altas-de-personas button')]
        .find((b) => b.textContent?.trim() === opcion)!
        .click();
      await asentar(fixture);
    }

    it('despliega las altas que la escalera permite: un administrador, solo las del cliente', async () => {
      montar();
      await responder();
      expect(raiz().querySelector('#altas-de-personas')).toBeNull();

      boton('Registrar persona').click();
      await asentar(fixture);

      expect(boton('Registrar persona').getAttribute('aria-expanded')).toBe('true');
      expect(opciones()).toEqual(['Supervisor']);
    });

    it('el menú abre hacia dentro de la pantalla: botón a la derecha, menú anclado a su borde derecho', async () => {
      // A 360 px el menú quedaba cortado por la izquierda («iero», «nistrador»): QA, 2026-12-18.
      montar();
      await responder();
      boton('Registrar persona').click();
      await asentar(fixture);

      expect(raiz().querySelector('[data-menu-altas]')!.classList).toContain('ml-auto');
      expect([...raiz().querySelector('#altas-de-personas')!.classList]).toEqual(
        expect.arrayContaining(['absolute', 'right-0', 'max-w-[calc(100vw-2rem)]']),
      );
    });

    it('con super.person.write ofrece también las de la casa', async () => {
      montar([...ADMIN, 'super.person.write']);
      await responder();
      boton('Registrar persona').click();
      await asentar(fixture);

      expect(opciones()).toEqual(['Ingeniero', 'Administrador', 'Supervisor']);
    });

    it('sin person.write no ofrece la del cliente, aunque ofrezca las de la casa (QA)', async () => {
      // Cada grupo del menú sigue a su propia autoridad: el del cliente no se pinta por estar el otro.
      montar(['person.read', 'client.read', 'super.person.write']);
      await responder();
      boton('Registrar persona').click();
      await asentar(fixture);

      expect(opciones()).toEqual(['Ingeniero', 'Administrador']);
      expect(raiz().querySelector('#altas-de-personas')?.textContent).not.toContain('Del cliente');
    });

    it('cada alta se abre en una ventana sobre la lista, no en otra página (2026-12-18)', async () => {
      montar([...ADMIN, 'super.person.write']);
      await responder();

      await elegir('Ingeniero');

      expect(ventana()?.getAttribute('role')).toBe('dialog');
      expect(ventana()?.getAttribute('aria-modal')).toBe('true');
      expect(ventana()?.querySelector('h2')?.textContent?.trim()).toBe('Registrar ingeniero');
      // El menú se cierra, y la lista sigue detrás.
      expect(raiz().querySelector('#altas-de-personas')).toBeNull();
      expect(fila('p1')).not.toBeNull();
      // El foco entra en la ventana.
      expect(document.activeElement?.getAttribute('aria-label')).toBe('Cerrar');
    });

    it('la equis la cierra y el foco vuelve a «Registrar persona»', async () => {
      montar();
      await responder();
      await elegir('Supervisor');

      ventana()!.querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
      await asentar(fixture);

      expect(ventana()).toBeNull();
      expect(document.activeElement).toBe(boton('Registrar persona'));
    });

    it('Escape la cierra, y «Cancelar» también', async () => {
      montar();
      await responder();
      await elegir('Supervisor');

      ventana()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      await asentar(fixture);
      expect(ventana()).toBeNull();

      await elegir('Supervisor');
      [...ventana()!.querySelectorAll<HTMLButtonElement>('.pie-de-ventana button')]
        .find((b) => b.textContent?.trim() === 'Cancelar')!
        .click();
      await asentar(fixture);
      expect(ventana()).toBeNull();
      expect(document.activeElement).toBe(boton('Registrar persona'));
    });

    it('Escape cierra el menú', async () => {
      montar();
      await responder();
      boton('Registrar persona').click();
      await asentar(fixture);
      boton('Registrar persona').dispatchEvent(
        new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }),
      );
      await asentar(fixture);

      expect(raiz().querySelector('#altas-de-personas')).toBeNull();
    });

    it('sin ninguna de las dos autoridades no hay botón', async () => {
      montar(['person.read']);
      await responder();

      expect(texto()).not.toContain('Registrar persona');
    });
  });

  it('sin client.read no pinta la columna de clientes', async () => {
    montar(['person.read']);
    await responder(pagina(FILAS.map((f) => ({ ...f, clientes: undefined }))));

    expect([...raiz().querySelectorAll('th')].map((th) => th.textContent?.trim())).not.toContain(
      'Cliente',
    );
  });

  it('un fallo del API se enseña traducido', async () => {
    montar();
    let peticion: TestRequest | undefined;
    for (let intento = 0; intento < 20 && !peticion; intento += 1) {
      fixture.detectChanges();
      peticion = http.match(delResumen).at(-1);
      if (!peticion) await new Promise((r) => setTimeout(r));
    }
    peticion!.flush(null, { status: 500, statusText: 'Server Error' });
    await asentar(fixture);
    // El cliente de pruebas reintenta una vez si así se configuró: se responde lo que quede.
    http
      .match(delResumen)
      .forEach((p) => p.flush(null, { status: 500, statusText: 'Server Error' }));
    await asentar(fixture);

    expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
  });
});

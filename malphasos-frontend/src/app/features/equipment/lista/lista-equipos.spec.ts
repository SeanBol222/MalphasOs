import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar, responderA } from '../../../../testing/pantalla';
import { ID_TIPO, TIPOS, URL_TIPOS } from '../../../../testing/catalogo';
import { instalarAlmacenamiento } from '../../../../testing/almacenamiento';
import { ESPERA_DEL_BUSCADOR_MS, ListaEquipos, TAMANO_DE_PAGINA } from './lista-equipos';

const API = 'http://localhost:8081/v1/api';
const URL_RESUMEN = `${API}/client-equipments/overview`;
const URL_CLIENTES = `${API}/clients`;

const CLIENTES = [
  { id: 'c1', razonSocial: 'Clínica del Norte', estadoActivo: true },
  { id: 'c2', razonSocial: 'Hospital San Rafael', estadoActivo: true },
];

const FILAS = [
  {
    id: 'ec1',
    numeroHojaVida: 'HV-CDN-0001',
    serie: 'WB1240337',
    idTipoEquipo: ID_TIPO,
    tipoEquipo: 'Balanza',
    marca: 'Kern',
    modelo: 'PCB 3500-2',
    estadoActivo: true,
    idAreaServicio: 'a1',
    areaServicio: 'Laboratorio',
    sede: 'Sede principal',
    cliente: 'Clínica del Norte',
    // De noche en Bogota: pasar por Date en UTC lo corre al dia siguiente.
    ultimoServicio: '2026-10-06T21:30:00',
    resultado: 'OPERATIVO',
  },
  {
    id: 'ec2',
    numeroHojaVida: 'HV-LAN-0008',
    serie: '0004712-01',
    tipoEquipo: 'Centrífuga',
    marca: 'Hettich',
    modelo: 'EBA 200',
    estadoActivo: true,
    idAreaServicio: 'a2',
    areaServicio: 'Hematología',
    sede: 'Planta Chía',
    cliente: 'Laboratorio Andino',
    ultimoServicio: '2026-09-12T10:00:00',
    resultado: 'FUERA_DE_SERVICIO',
  },
  {
    id: 'ec3',
    numeroHojaVida: 'HV-HSR-0042',
    serie: 'FL-0A112584',
    tipoEquipo: 'Monitor',
    marca: 'Mindray',
    modelo: 'uMEC10',
    estadoActivo: true,
    idAreaServicio: 'a3',
    areaServicio: 'Urgencias',
    sede: 'Torre A',
    cliente: 'Hospital San Rafael',
  },
];

/** Una tanda llena de equipos con identificadores propios, desde el número dado. */
const tanda = (desde: number, cuantos = TAMANO_DE_PAGINA) =>
  Array.from({ length: cuantos }, (_, i) => ({
    ...FILAS[0],
    id: `ec-${desde + i}`,
    numeroHojaVida: `HV-CDN-${String(desde + i + 1).padStart(4, '0')}`,
  }));

const pagina = (filas: object[] = FILAS, total = filas.length, numero = 0) => ({
  filas,
  total,
  pagina: numero,
  tamano: TAMANO_DE_PAGINA,
});

describe('Listado de equipos', () => {
  let fixture: ComponentFixture<ListaEquipos>;
  let http: HttpTestingController;
  let desinstalarAlmacenamiento: () => void;

  // El historial de cliente y tipo vive en localStorage, que el corredor no tiene.
  beforeEach(() => (desinstalarAlmacenamiento = instalarAlmacenamiento()));

  function montar(
    autoridades: readonly string[] = ['equipment.read', 'equipment.assign', 'client.read'],
  ): void {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades }),
        provideRouter([]),
      ],
    });
    fixture = TestBed.createComponent(ListaEquipos);
    http = TestBed.inject(HttpTestingController);
  }

  afterEach(() => {
    try {
      // Los recuentos de los recuadros que nadie respondió: no son lo que se prueba aquí.
      http.match(delRecuento).forEach((peticion) => peticion.flush(pagina([], 0)));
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
    [...raiz().querySelectorAll('button')].find(
      (b) => b.textContent?.trim() === etiqueta,
    ) as HTMLButtonElement;

  /** El listado, y no los recuentos de los recuadros, que piden lo mismo con tamaño 1. */
  const delResumen = (peticion: { url: string; params: { get(clave: string): string | null } }) =>
    peticion.url === URL_RESUMEN && peticion.params.get('tamano') !== '1';
  const delRecuento = (peticion: { url: string; params: { get(clave: string): string | null } }) =>
    peticion.url === URL_RESUMEN && peticion.params.get('tamano') === '1';

  /** Responde la consulta del listado que este pendiente y devuelve sus parametros. */
  async function responderResumen(cuerpo: object = pagina()): Promise<Record<string, string>> {
    let peticion: TestRequest | undefined;
    for (let intento = 0; intento < 20 && !peticion; intento += 1) {
      fixture.detectChanges();
      peticion = http.match(delResumen).at(-1);
      if (!peticion) {
        await new Promise((r) => setTimeout(r));
      }
    }
    if (!peticion) {
      throw new Error('La pantalla no pidio el listado');
    }
    const parametros = Object.fromEntries(
      peticion.request.params.keys().map((clave) => [clave, peticion!.request.params.get(clave)!]),
    );
    peticion.flush(cuerpo);
    await asentar(fixture);

    return parametros;
  }

  async function abrir(cuerpo: object = pagina()): Promise<Record<string, string>> {
    fixture.detectChanges();
    const parametros = await responderResumen(cuerpo);
    await responderA(fixture, http, URL_CLIENTES, CLIENTES);
    await responderA(fixture, http, URL_TIPOS, TIPOS);

    return parametros;
  }

  /** Escribe en el buscador del filtro y elige la primera sugerencia, como con el ratón. */
  async function elegir(id: string, escrito: string): Promise<void> {
    await escribirEn(id, escrito);
    sugerencias(id)[0].dispatchEvent(new MouseEvent('mousedown'));
    await asentar(fixture);
  }

  async function escribirEn(id: string, escrito: string): Promise<void> {
    const campo = raiz().querySelector<HTMLInputElement>(`#${id}`)!;
    campo.value = escrito;
    campo.dispatchEvent(new Event('input'));
    await asentar(fixture);
  }

  const sugerencias = (id: string) => [
    ...raiz().querySelectorAll<HTMLLIElement>(`#${id}-lista [role="option"]`),
  ];
  const textosDe = (id: string) => sugerencias(id).map((o) => o.textContent?.trim());

  async function pulsar(etiqueta: string): Promise<void> {
    boton(etiqueta).click();
    await asentar(fixture);
  }

  /** Pulsa lo que casa con el selector: los recuadros llevan su número dentro, y el texto no basta. */
  async function tocar(selector: string): Promise<void> {
    raiz().querySelector<HTMLElement>(selector)!.click();
    await asentar(fixture);
  }

  const FUERA = '[data-estado="FUERA_DE_SERVICIO"]';

  describe('Lo que pinta', () => {
    beforeEach(() => montar());

    it('pide la primera página sin filtros, en una sola petición', async () => {
      const parametros = await abrir();

      expect(parametros).toEqual({ pagina: '0', tamano: String(TAMANO_DE_PAGINA) });
    });

    it('una fila por equipo, con la hoja de vida primero y el equipo, la serie y dónde está', async () => {
      await abrir();

      expect(filas().length).toBe(3);
      expect(celdas(filas()[0])).toEqual([
        'HV-CDN-0001',
        'Balanza Kern · PCB 3500-2',
        'WB1240337',
        'Clínica del Norte Sede principal · Laboratorio',
        '06 oct 2026',
        'Operativo',
      ]);
    });

    it('la fecha es la del día del servicio, aunque se cerrara de noche', async () => {
      await abrir();

      expect(celdas(filas()[0])[4]).toBe('06 oct 2026');
    });

    it('el resultado se marca por peso tipográfico, más pesado cuanto más grave', async () => {
      await abrir();

      const resultado = (i: number) => filas()[i].querySelector('td:last-child > span')!;
      expect(resultado(0).classList).toContain('font-medium');
      expect(resultado(1).classList).toContain('font-extrabold');
      expect(resultado(1).textContent).toContain('Fuera de servicio');
    });

    it('un equipo dado de baja lo dice en su fila y en su tarjeta', async () => {
      await abrir(pagina([{ ...FILAS[0], estadoActivo: false }]));

      expect(filas()[0].textContent).toContain('Dado de baja');
      expect(raiz().querySelector('ul')!.textContent).toContain('· Dado de baja');
    });

    it('un equipo sin servicios lo dice, con la raya en la fecha', async () => {
      await abrir();

      expect(celdas(filas()[2]).slice(4)).toEqual(['—', 'Sin servicios']);
    });

    it('la hoja de vida, el historial y el área son enlaces', async () => {
      await abrir();

      const enlaces = [...filas()[0].querySelectorAll('a')].map((a) => a.getAttribute('href'));
      expect(enlaces).toEqual(['/equipos/ec1/hoja-de-vida', '/areas/a1', '/equipos/ec1/historial']);
    });

    it('sin equipos y sin filtros lo explica, sin tabla', async () => {
      await abrir(pagina([]));

      expect(raiz().querySelector('table')).toBeNull();
      expect(texto()).toContain('Todavía no hay equipos registrados');
    });

    it('con uno solo el recuento va en singular', async () => {
      await abrir(pagina([FILAS[0]]));

      // Solo el recuento: el titulo oculto de la tabla dice «Equipos instalados».
      expect(raiz().querySelector('[aria-live="polite"]')?.textContent?.trim()).toBe(
        '1 equipo instalado',
      );
    });

    it('cuenta los equipos que hay, no los traídos', async () => {
      await abrir(pagina(tanda(0), 312));

      expect(texto()).toContain('312 equipos instalados');
      expect(texto()).not.toContain('con estos filtros');
      expect(texto()).toContain(`${TAMANO_DE_PAGINA} de 312`);
    });
  });

  describe('Los filtros van al servidor', () => {
    beforeEach(() => montar());

    it('el buscador espera a que se deje de escribir y manda el texto', async () => {
      await abrir();
      const entrada = raiz().querySelector<HTMLInputElement>('#buscarEquipos')!;
      entrada.value = 'bal';
      entrada.dispatchEvent(new Event('input'));
      entrada.value = 'balanza ';
      entrada.dispatchEvent(new Event('input'));
      await asentar(fixture);

      // Antes de la espera no ha salido nada: una peticion por palabra, no por tecla.
      expect(http.match(delResumen).length).toBe(0);

      await new Promise((r) => setTimeout(r, ESPERA_DEL_BUSCADOR_MS + 50));
      const parametros = await responderResumen();

      expect(parametros['q']).toBe('balanza');
    });

    it('el cliente y el tipo se mandan por su identificador', async () => {
      await abrir();

      await elegir('filtroCliente', 'san rafael');
      expect((await responderResumen())['idCliente']).toBe('c2');

      await elegir('filtroTipo', 'tensio');
      const parametros = await responderResumen();
      expect(parametros['idCliente']).toBe('c2');
      expect(parametros['idTipoEquipo']).toBe(ID_TIPO);
    });

    it('«Fuera de servicio» filtra por el resultado del último servicio y se marca pulsado', async () => {
      await abrir();
      await tocar(FUERA);

      expect((await responderResumen())['resultado']).toBe('FUERA_DE_SERVICIO');
      expect(raiz().querySelector(FUERA)!.getAttribute('aria-pressed')).toBe('true');
    });

    it('«Dados de baja» pide los dados de baja, y el recuento lo dice', async () => {
      await abrir();
      await tocar('[data-de-baja]');

      expect((await responderResumen(pagina([FILAS[0]], 1)))['dadosDeBaja']).toBe('true');
      expect(texto()).toContain('1 equipo dado de baja con estos filtros');
    });

    it('sin resultados con filtros, ofrece quitarlos y quitarlos vuelve a pedir sin ellos', async () => {
      await abrir();
      await tocar(FUERA);
      await responderResumen(pagina([]));

      expect(texto()).toContain('Ningún equipo cumple estos filtros');
      await pulsar('Quitar los filtros');

      expect(await responderResumen()).toEqual({ pagina: '0', tamano: String(TAMANO_DE_PAGINA) });
    });

    it('el filtro de cliente los ordena alfabéticamente, sin distinguir tildes ni mayúsculas (2026-12-03)', async () => {
      fixture.detectChanges();
      await responderResumen();
      await responderA(fixture, http, URL_CLIENTES, [
        { ...CLIENTES[0], id: 'c1', razonSocial: 'Subred Sur' },
        { ...CLIENTES[0], id: 'c2', razonSocial: 'clínica Modelia' },
        { ...CLIENTES[0], id: 'c3', razonSocial: 'Árbol de la Vida IPS' },
        { ...CLIENTES[0], id: 'c4', razonSocial: 'Hospital Central' },
      ]);
      await responderA(fixture, http, URL_TIPOS, TIPOS);

      // Todos llevan una «e»: escribirla los ofrece a los cuatro, en orden.
      await escribirEn('filtroCliente', 'e');
      expect(textosDe('filtroCliente')).toEqual([
        'Árbol de la Vida IPS',
        'clínica Modelia',
        'Hospital Central',
        'Subred Sur',
      ]);
    });

    it('el filtro de tipo los ordena alfabéticamente, sin distinguir tildes ni mayúsculas (2026-12-03)', async () => {
      fixture.detectChanges();
      await responderResumen();
      await responderA(fixture, http, URL_CLIENTES, CLIENTES);
      await responderA(fixture, http, URL_TIPOS, [
        { ...TIPOS[0], id: 't1', nombre: 'Termómetro' },
        { ...TIPOS[0], id: 't2', nombre: 'autoclave' },
        { ...TIPOS[0], id: 't3', nombre: 'Electrocardiógrafo' },
        { ...TIPOS[0], id: 't4', nombre: 'Báscula de piso' },
      ]);

      await escribirEn('filtroTipo', 'e');
      expect(textosDe('filtroTipo')).toEqual([
        'autoclave',
        'Báscula de piso',
        'Electrocardiógrafo',
        'Termómetro',
      ]);
    });

    it('cliente y tipo son buscadores: solo valen opciones existentes y recuerdan lo elegido (2026-12-06)', async () => {
      await abrir();

      // Sin historial no se explica nada: el texto de fondo ya dice qué es vacío.
      raiz().querySelector<HTMLInputElement>('#filtroTipo')!.dispatchEvent(new Event('focus'));
      await asentar(fixture);
      expect(texto()).not.toContain('Escriba para buscar');

      // Un texto que no es ningún cliente no filtra: no se pide nada con él.
      await escribirEn('filtroCliente', 'Wakanda');
      expect(texto()).toContain('No hay ninguna opción con ese nombre');
      http.expectNone(delResumen);

      await elegir('filtroCliente', 'norte');
      expect((await responderResumen())['idCliente']).toBe('c1');

      // Vaciar el campo es «todos los clientes».
      await escribirEn('filtroCliente', '');
      expect((await responderResumen())['idCliente']).toBeUndefined();

      // Sin escribir nada, ofrece el último elegido.
      raiz().querySelector<HTMLInputElement>('#filtroCliente')!.dispatchEvent(new Event('focus'));
      await asentar(fixture);
      expect(textosDe('filtroCliente')).toEqual(['Clínica del Norte']);
      expect(raiz().querySelector('#filtroCliente')!.getAttribute('placeholder')).toBe(
        'Todos los clientes',
      );
    });

    it('sin client.read no ofrece el filtro de cliente ni pide la lista de clientes', async () => {
      TestBed.resetTestingModule();
      montar(['equipment.read']);
      fixture.detectChanges();
      await responderResumen();
      await responderA(fixture, http, URL_TIPOS, TIPOS);

      expect(raiz().querySelector('#filtroCliente')).toBeNull();
      http.expectNone(URL_CLIENTES);
    });
  });

  describe('Por tandas (2026-12-04)', () => {
    beforeEach(() => montar());

    const verMas = () => raiz().querySelector<HTMLButtonElement>('[data-ver-mas]');
    const pintadas = () => raiz().querySelector('[data-pintadas]')?.textContent?.trim();

    it('trae quince y «Ver más» pide al servidor la tanda siguiente, que se suma', async () => {
      expect((await abrir(pagina(tanda(0), 40)))['tamano']).toBe(String(TAMANO_DE_PAGINA));
      expect(TAMANO_DE_PAGINA).toBe(15);
      expect(filas()).toHaveLength(15);
      expect(pintadas()).toBe('15 de 40');

      verMas()!.click();
      expect((await responderResumen(pagina(tanda(15), 40, 1)))['pagina']).toBe('1');
      expect(filas()).toHaveLength(30);
      // La primera tanda sigue a la vista: se suma, no se sustituye.
      expect(filas()[0].textContent).toContain('HV-CDN-0001');
      // La última dice cuántas quedan, no quince.
      expect(verMas()!.textContent?.trim()).toBe('Ver 10 más');

      verMas()!.click();
      expect((await responderResumen(pagina(tanda(30, 10), 40, 2)))['pagina']).toBe('2');
      expect(filas()).toHaveLength(40);
      expect(pintadas()).toBe('40 de 40');
      expect(verMas()).toBeNull();
    });

    it('mientras llega una tanda no la pide otra vez: el aviso de llegar al final puede repetirse', async () => {
      await abrir(pagina(tanda(0), 40));

      verMas()!.click();
      fixture.detectChanges();
      verMas()!.click();
      fixture.detectChanges();

      expect(http.match(delResumen)).toHaveLength(1);
    });

    it('mientras llega una tanda, «Ver más» se apaga y dice que carga', async () => {
      await abrir(pagina(tanda(0), 40));

      verMas()!.click();
      await asentar(fixture);

      const apagado = verMas()!.disabled;
      const rotulo = verMas()!.textContent?.trim();
      // Se responde antes de comprobar: una petición abierta tumbaría las pruebas siguientes.
      await responderResumen(pagina(tanda(15), 40, 1));

      expect(apagado).toBe(true);
      expect(rotulo).toBe('Cargando…');
      expect(verMas()!.disabled).toBe(false);
    });

    it('si cabe todo en una tanda no ofrece más', async () => {
      await abrir(pagina(FILAS, 3));

      expect(pintadas()).toBe('3 de 3');
      expect(verMas()).toBeNull();
    });

    it('una lista que acaba justo al final de una tanda no ofrece una más, vacía', async () => {
      await abrir(pagina(tanda(0), 15));

      expect(pintadas()).toBe('15 de 15');
      expect(verMas()).toBeNull();
    });

    it('cambiar un filtro empieza otra lista desde su primera tanda', async () => {
      await abrir(pagina(tanda(0), 40));
      verMas()!.click();
      await responderResumen(pagina(tanda(15), 40, 1));
      expect(filas()).toHaveLength(30);

      await tocar(FUERA);
      const parametros = await responderResumen(pagina(tanda(100), 20));

      expect(parametros['pagina']).toBe('0');
      expect(filas()).toHaveLength(15);
      expect(pintadas()).toBe('15 de 20');
    });
  });

  describe('Los recuadros y el panel de filtros (2026-12-06)', () => {
    beforeEach(() => montar());

    const numero = (estado: string) =>
      raiz().querySelector(`[data-estado="${estado}"]`)?.textContent?.replace(/\s+/g, ' ').trim();

    it('cada estado dice cuántos hay, pedido con tamaño 1 y los mismos filtros; «Todos» es el total del listado', async () => {
      await abrir(pagina(FILAS, 312));
      const recuentos = http.match(delRecuento);
      expect(recuentos.map((p) => p.request.params.get('resultado')).sort()).toEqual([
        'FUERA_DE_SERVICIO',
        'OPERATIVO',
        'OPERATIVO_CON_RESTRICCIONES',
      ]);
      const totales: Record<string, number> = {
        OPERATIVO: 280,
        OPERATIVO_CON_RESTRICCIONES: 9,
        FUERA_DE_SERVICIO: 4,
      };
      recuentos.forEach((p) => p.flush(pagina([], totales[p.request.params.get('resultado')!])));
      await asentar(fixture);

      expect(numero('TODOS')).toBe('Todos 312');
      expect(numero('OPERATIVO')).toBe('Operativos 280');
      expect(numero('OPERATIVO_CON_RESTRICCIONES')).toBe('Con restricciones 9');
      expect(numero('FUERA_DE_SERVICIO')).toBe('Fuera de servicio 4');
      expect(raiz().querySelector('[data-estado="TODOS"]')!.getAttribute('aria-pressed')).toBe(
        'true',
      );
    });

    it('solo al filtrar por estado pide «Todos» aparte, sin el resultado', async () => {
      await abrir();
      expect(http.match(delRecuento)).toHaveLength(3);

      await tocar(FUERA);
      await responderResumen();
      const todos = http.match(delRecuento).filter((p) => !p.request.params.has('resultado'));
      expect(todos).toHaveLength(1);
      todos[0].flush(pagina([], 50));
      await asentar(fixture);

      expect(numero('TODOS')).toBe('Todos 50');
    });

    it('el botón «Filtros» abre el panel y, pulsado otra vez, lo cierra', async () => {
      await abrir();
      const filtros = raiz().querySelector<HTMLButtonElement>('[data-filtros]')!;
      const panel = () => raiz().querySelector('#panel-filtros')!;
      expect(filtros.getAttribute('aria-expanded')).toBe('false');
      expect(panel().classList).toContain('hidden');

      await tocar('[data-filtros]');
      expect(filtros.getAttribute('aria-expanded')).toBe('true');
      expect(panel().classList).not.toContain('hidden');

      await tocar('[data-filtros]');
      expect(filtros.getAttribute('aria-expanded')).toBe('false');
      expect(panel().classList).toContain('hidden');
    });

    it('lo puesto sale en fichas, cuenta en el botón y la equis de una ficha quita solo ese filtro', async () => {
      await abrir();
      await elegir('filtroCliente', 'san rafael');
      await responderResumen();
      await tocar('[data-de-baja]');
      await responderResumen();

      const fichas = [...raiz().querySelectorAll('[data-ficha]')].map((f) => f.textContent?.trim());
      expect(fichas).toEqual(['Cliente: Hospital San Rafael', 'Equipos: de baja']);
      expect(raiz().querySelector('[data-filtros]')!.getAttribute('aria-label')).toBe(
        'Filtros: 2 puestos',
      );

      await tocar('[data-ficha="cliente"]');
      const parametros = await responderResumen();
      expect(parametros['idCliente']).toBeUndefined();
      expect(parametros['dadosDeBaja']).toBe('true');
    });

    it('sin nada puesto, no hay fichas a la vista ni número en el botón', async () => {
      await abrir();

      expect(raiz().querySelector('[data-ficha]')).toBeNull();
      expect(raiz().querySelector('[data-filtros]')!.getAttribute('aria-label')).toBe('Filtros');
    });

    it('en un teléfono, una tarjeta por equipo que lleva a su hoja de vida, con el UUID destacado', async () => {
      await abrir();
      const tarjeta = raiz().querySelector('[data-tarjeta="ec1"]')!;

      expect(tarjeta.getAttribute('href')).toBe('/equipos/ec1/hoja-de-vida');
      expect(tarjeta.textContent).toContain('0001');
      expect(tarjeta.textContent).toContain('Serie WB1240337');
    });
  });

  describe('Permisos', () => {
    it('sin equipment.assign no ofrece registrar', async () => {
      montar(['equipment.read', 'client.read']);
      await abrir();

      expect(texto()).not.toContain('Registrar equipo');
    });

    it('con equipment.assign abre el alta en una ventana, y cerrarla devuelve el foco (2026-12-06)', async () => {
      montar();
      await abrir();
      const registrar = raiz().querySelector<HTMLButtonElement>('[data-registrar-equipo]')!;
      registrar.focus();
      registrar.click();
      await asentar(fixture);

      const ventana = raiz().querySelector('[role="dialog"]')!;
      expect(ventana.getAttribute('aria-modal')).toBe('true');
      expect(ventana.textContent).toContain('Registrar equipo');
      // El formulario es el de la página: el área se elige en él.
      expect(ventana.querySelector('#idAreaElegida')).not.toBeNull();

      ventana.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
      await asentar(fixture);
      expect(raiz().querySelector('[role="dialog"]')).toBeNull();
      expect(document.activeElement).toBe(registrar);
      // Lo que el formulario pidió al abrirse —clientes y catálogo— no es lo que se prueba aquí.
      http.match(() => true).forEach((peticion) => peticion.flush([]));
    });
  });
});

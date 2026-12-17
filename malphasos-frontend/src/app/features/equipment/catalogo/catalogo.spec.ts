import { fechaIso } from '../../../core/fechas';
import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar } from '../../../../testing/pantalla';
import { rutasDeNavegacion } from '../../../core/navegacion';

/**
 * El catálogo dejó de ser una página con cinco secciones y pasó a ser cinco páginas.
 *
 * <p>Se prueba navegando de verdad, con {@code RouterTestingHarness} y las rutas reales: lo que hay que
 * comprobar es que cada pieza <b>tiene su propia dirección</b> y que solo se ve una. Montando el
 * componente a mano no se vería ninguna, porque su contenido lo pone el router.
 */
describe('Catálogo de equipos', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  async function abrir(url: string): Promise<HTMLElement> {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades: ['equipment.read', 'equipment.write'] }),
        provideRouter(rutasDeNavegacion),
      ],
    });
    harness = await RouterTestingHarness.create();
    http = TestBed.inject(HttpTestingController);
    await harness.navigateByUrl(url);
    harness.detectChanges();
    await asentar(harness.fixture);
    // Cada pieza pide lo suyo; aqui lo que se prueba es la estructura, no los datos.
    http.match(() => true).forEach((peticion) => peticion.flush([]));
    await asentar(harness.fixture);

    return harness.fixture.nativeElement as HTMLElement;
  }

  const texto = (raiz: HTMLElement) => raiz.textContent ?? '';

  it('entrar en el catálogo lleva a la primera pieza, no a una página vacía', async () => {
    const raiz = await abrir('/catalogo');

    // La primera es «Tipos de equipo», no «Marcas»: ver la nota del orden en navegacion.ts.
    expect(TestBed.inject((await import('@angular/router')).Router).url).toBe('/catalogo/tipos');
    expect(texto(raiz)).toContain('Tipos de equipo');
  });

  it('se titula como las demás pantallas, y las piezas son recuadros que en un teléfono se deslizan (2026-12-06)', async () => {
    const raiz = await abrir('/catalogo/tipos');

    expect(raiz.querySelector('h1')!.textContent?.trim()).toBe('Catálogo');
    expect(texto(raiz)).toContain('Configuración común a todos los clientes');
    // El tamaño y la fila que se desliza los decide el CSS con el ancho de la pantalla, que el entorno
    // de pruebas no tiene: lo que se fija es que las clases estén puestas.
    const fila = raiz.querySelector('nav[aria-label="Piezas del catálogo"]')!;
    expect(fila.classList).toContain('overflow-x-auto');
    expect(fila.querySelector('ul')!.classList).toContain('flex-nowrap');
    // En escritorio, una franja de ocho: las calibraciones entraron el 2026-12-14.
    expect(fila.querySelector('ul')!.classList).toContain('md:grid-cols-8');
  });

  it('cada pieza tiene su propia dirección', async () => {
    const raiz = await abrir('/catalogo/fabricantes');

    expect(texto(raiz)).toContain('Fabricantes');
  });

  it('solo se ve una pieza a la vez: es para lo que se hizo el cambio', async () => {
    // Antes las cinco compartian pagina y con treinta marcas llegar a los fabricantes eran cuatro
    // pantallas de desplazamiento.
    const raiz = await abrir('/catalogo/fabricantes');

    expect(raiz.querySelectorAll('section')).toHaveLength(1);
    expect(texto(raiz)).not.toContain('Añadir una marca');
    expect(texto(raiz)).not.toContain('Crear modelo');
  });

  it('la subnavegación ofrece las ocho, y marca la actual con aria-current', async () => {
    const raiz = await abrir('/catalogo/modelos');
    const enlaces = [...raiz.querySelectorAll('nav[aria-label="Piezas del catálogo"] a')];

    // La etiqueta es el primer renglón desde el 2026-12-06, como en los recuadros de las demás pantallas.
    expect(enlaces.map((a) => a.querySelector('span')?.textContent?.trim())).toEqual([
      'Tipos de equipo',
      'Marcas',
      'Fabricantes',
      'Tipo y marca',
      'Modelos',
      // Los protocolos, del 2026-10-10: la sexta pieza.
      'Protocolos',
      // Los equipos patrón, del 2026-10-14: la séptima.
      'Patrones',
      // Las calibraciones, del 2026-12-14 (V75): la octava.
      'Calibraciones',
    ]);
    // El subrayado en acento no le dice nada a quien no ve la pantalla.
    expect(raiz.querySelector('nav a[aria-current="page"] span')?.textContent?.trim()).toBe(
      'Modelos',
    );
  });

  it('cada pestaña dice cuántas vigentes hay de su pieza, con una sola petición de siete números (2026-12-04)', async () => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        // Entrar al catálogo exige equipment.write desde el 2026-10-26: es de quien lo administra.
        ...proveerSesionFalsa({ autoridades: ['equipment.read', 'equipment.write'] }),
        provideRouter(rutasDeNavegacion),
      ],
    });
    harness = await RouterTestingHarness.create();
    http = TestBed.inject(HttpTestingController);
    await harness.navigateByUrl('/catalogo/marcas');
    harness.detectChanges();
    await asentar(harness.fixture);

    // La cabecera ya no pide las listas: solo la pieza abierta pide la suya.
    expect(http.match((r) => r.url.endsWith('/models') || r.url.endsWith('/equipments'))).toEqual(
      [],
    );
    http
      .match((r) => r.url.endsWith('/catalog/counts'))
      .forEach((p) =>
        p.flush({
          tipos: 247,
          marcas: 534,
          fabricantes: 530,
          equipos: 880,
          modelos: 1442,
          protocolos: 452,
          patrones: 15,
        }),
      );
    // Las calibraciones no las cuenta el servidor: las cuenta su lista, que es corta (2026-12-14).
    http
      .match((r) => r.url.endsWith('/calibration-templates'))
      .forEach((p) => p.flush([{ id: 'c1' }, { id: 'c2' }, { id: 'c3' }]));
    http.match(() => true).forEach((peticion) => peticion.flush([]));
    await asentar(harness.fixture);
    const raiz = harness.fixture.nativeElement as HTMLElement;
    const cifras = [...raiz.querySelectorAll('nav[aria-label="Piezas del catálogo"] a')].map((a) =>
      a.querySelector('span:nth-child(2)')?.textContent?.trim(),
    );

    expect(cifras).toEqual(['247', '534', '530', '880', '1442', '452', '15', '3']);
  });

  it('si los conteos no llegan, las pestañas no inventan un cero', async () => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades: ['equipment.read', 'equipment.write'] }),
        provideRouter(rutasDeNavegacion),
      ],
    });
    harness = await RouterTestingHarness.create();
    http = TestBed.inject(HttpTestingController);
    await harness.navigateByUrl('/catalogo/marcas');
    harness.detectChanges();
    await asentar(harness.fixture);
    http
      .match((r) => r.url.endsWith('/catalog/counts'))
      .forEach((p) => p.flush(null, { status: 500, statusText: 'Server Error' }));
    http
      .match((r) => r.url.endsWith('/calibration-templates'))
      .forEach((p) => p.flush(null, { status: 500, statusText: 'Server Error' }));
    http.match(() => true).forEach((peticion) => peticion.flush([]));
    await asentar(harness.fixture);
    const raiz = harness.fixture.nativeElement as HTMLElement;
    const cifras = [...raiz.querySelectorAll('nav[aria-label="Piezas del catálogo"] a')].map(
      (a) => a.querySelector('span:nth-child(2)')?.textContent?.trim() ?? '',
    );

    // Sin dato, la pestaña pone su marca de espera y no un número.
    expect(cifras.slice(0, 7).every((c) => !/\d/.test(c))).toBe(true);
  });

  it('las calibraciones son una pieza más, con su lista por familia y su alta arriba a la derecha (2026-12-14)', async () => {
    const raiz = await abrir('/catalogo/calibraciones');

    expect(raiz.querySelector('nav a[aria-current="page"] span')?.textContent?.trim()).toBe(
      'Calibraciones',
    );
    expect(raiz.querySelector<HTMLElement>('[data-alta]')!.textContent?.trim()).toBe(
      'Nueva calibración',
    );
    expect(raiz.querySelector('[data-familia="BALANZAS"]')).not.toBeNull();
  });

  it('desde una pieza se salta a otra sin volver al menú', async () => {
    const raiz = await abrir('/catalogo/marcas');
    const enlaces = [...raiz.querySelectorAll('nav[aria-label="Piezas del catálogo"] a')];

    expect(enlaces.map((a) => a.getAttribute('href'))).toContain('/catalogo/fabricantes');
  });

  it('el botón de alta de la pieza abierta va arriba a la derecha del catálogo (2026-12-06)', async () => {
    const raiz = await abrir('/catalogo/marcas');

    const alta = raiz.querySelector<HTMLElement>('[data-alta]')!;
    expect(alta.textContent?.trim()).toBe('Nueva marca');
    // Y no se repite en la cabecera de la pieza.
    expect(
      [...raiz.querySelectorAll('section button')].map((b) => b.textContent?.trim()),
    ).not.toContain('Nueva marca');
  });

  it('el recuadro de los patrones dice cuántos están vencidos, en rojo (2026-12-06)', async () => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades: ['equipment.read', 'equipment.write'] }),
        provideRouter(rutasDeNavegacion),
      ],
    });
    harness = await RouterTestingHarness.create();
    http = TestBed.inject(HttpTestingController);
    await harness.navigateByUrl('/catalogo/marcas');
    harness.detectChanges();
    await asentar(harness.fixture);
    const hoy = fechaIso(new Date());
    http
      .match((r) => r.url.endsWith('/reference-standards'))
      .forEach((p) =>
        p.flush([
          { id: 'p1', nombre: 'Viejo', estadoActivo: true, vencimientoCertificado: '2020-01-01' },
          { id: 'p2', nombre: 'Otro', estadoActivo: true, vencimientoCertificado: '2021-05-01' },
          { id: 'p3', nombre: 'Nuevo', estadoActivo: true, vencimientoCertificado: '2999-01-01' },
          // Retirado: no cuenta aunque esté vencido.
          { id: 'p4', nombre: 'Fuera', estadoActivo: false, vencimientoCertificado: '2020-01-01' },
          // Vence hoy: todavía vale.
          { id: 'p5', nombre: 'Justo', estadoActivo: true, vencimientoCertificado: hoy },
        ]),
      );
    http.match(() => true).forEach((peticion) => peticion.flush([]));
    await asentar(harness.fixture);
    const raiz = harness.fixture.nativeElement as HTMLElement;

    const vencidos = raiz.querySelector('[data-vencidos]')!;
    expect(vencidos.textContent?.trim()).toBe('2 vencidos');
    expect(vencidos.className).toContain('text-accent-700');
  });

  afterEach(() => http.verify());
});

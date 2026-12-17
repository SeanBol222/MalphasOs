import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar, responderA } from '../../../../testing/pantalla';
import {
  ID_CLIENTE,
  ID_INGENIERO,
  ID_SEDE,
  orden,
  PERSONAS,
  URL_CLIENTES,
  URL_ORDENES,
  URL_PERSONAS,
  urlSede,
} from '../../../../testing/ordenes';
import { URL_REPORTES } from '../../../../testing/reportes';
import { ListaOrdenes } from './lista-ordenes';

const URL_AVANCE = `${URL_REPORTES}/progress`;
const TODAS = ['work-order.read', 'work-order.write', 'person.read', 'report.read'];

/** Dos equipos, para que el avance tenga de qué contar. */
const DOS_EQUIPOS = [
  { idEquipoCliente: 'ec1', idReporteServicio: 'r1' },
  { idEquipoCliente: 'ec2', idReporteServicio: 'r2' },
];

describe('Listado de órdenes de trabajo', () => {
  let fixture: ComponentFixture<ListaOrdenes>;
  let http: HttpTestingController;

  function montar(autoridades: readonly string[] = TODAS): void {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades }),
        provideRouter([]),
      ],
    });
    fixture = TestBed.createComponent(ListaOrdenes);
    http = TestBed.inject(HttpTestingController);
  }

  beforeEach(() => montar());
  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';
  const filas = () => [...raiz().querySelectorAll('tbody tr')];
  const celda = (fila: Element, atributo: string) =>
    (fila.querySelector(`[${atributo}]`)?.textContent ?? '').replace(/\s+/g, ' ').trim();

  async function abrir(ordenes: object[], avance: object[] = []): Promise<void> {
    fixture.detectChanges();
    await responderA(fixture, http, URL_ORDENES, ordenes);
    http.match(URL_PERSONAS).forEach((p) => p.flush(PERSONAS));
    http.match(URL_AVANCE).forEach((p) => p.flush(avance));
    await asentar(fixture);
  }

  function pulsar(etiqueta: string): void {
    [...raiz().querySelectorAll('button')]
      .find((b) => (b.textContent ?? '').trim().startsWith(etiqueta))!
      .click();
    fixture.detectChanges();
  }

  /**
   * Cliente e ingeniero son buscadores desde el 2026-12-06: se escribe y se elige la sugerencia con ese
   * nombre, como con el ratón.
   */
  function elegir(id: string, nombre: string): void {
    const campo = raiz().querySelector<HTMLInputElement>(`#${id}`)!;
    campo.value = nombre;
    campo.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    sugerencias(id)
      .find((o) => o.textContent?.trim() === nombre)!
      .dispatchEvent(new MouseEvent('mousedown'));
    fixture.detectChanges();
  }

  /** Lo que ofrece el buscador al escribir: los que casan con lo escrito. */
  function ofrecidos(id: string, escrito: string): string[] {
    const campo = raiz().querySelector<HTMLInputElement>(`#${id}`)!;
    campo.value = escrito;
    campo.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    const textos = sugerencias(id).map((o) => o.textContent?.trim() ?? '');
    campo.value = '';
    campo.dispatchEvent(new Event('input'));
    fixture.detectChanges();

    return textos;
  }

  const sugerencias = (id: string) => [
    ...raiz().querySelectorAll<HTMLElement>(`#${id}-lista [role="option"]`),
  ];

  /** Lo que dice un recuadro: «Por hacer: 2». */
  const cuenta = (etiqueta: string) =>
    [...raiz().querySelectorAll('[data-filtro]')]
      .map((b) => b.getAttribute('aria-label') ?? '')
      .find((l) => l.startsWith(etiqueta + ':'));

  it('pinta cada orden con la fecha, el día, el cliente y la sede en palabras', async () => {
    await abrir([orden()]);

    const fila = filas()[0].textContent ?? '';
    expect(fila).toContain('15 oct 2026');
    expect(fila).toContain('jueves');
    expect(fila).toContain('Hospital Central');
    expect(fila).toContain('Sede Norte');
    expect(fila).toContain('Preventivo');
    expect(fila).toContain('Trimestral');
  });

  it('abre en «Por hacer»: las creadas y las que están en ejecución, de la más próxima a la más lejana', async () => {
    await abrir([
      orden({ id: 'o3', fechaMantenimiento: '2026-10-20' }),
      orden({ id: 'o1', fechaMantenimiento: '2026-10-10', estadoEjecucion: 'EN_EJECUCION' }),
      orden({ id: 'o2', fechaMantenimiento: '2026-10-01', estadoEjecucion: 'EJECUTADA' }),
      orden({ id: 'o4', fechaMantenimiento: '2026-10-05', estadoActivo: false }),
    ]);

    expect(filas().map((f) => f.getAttribute('data-orden'))).toEqual(['o1', 'o3']);
    expect(cuenta('Por hacer')).toBe('Por hacer: 2');
    expect(cuenta('Ejecutadas')).toBe('Ejecutadas: 1');
    // Las anuladas se ven desde el panel desde el 2026-12-06: «Todas» son las vigentes.
    expect(cuenta('Todas')).toBe('Todas: 3');
  });

  it('las hechas van de la más reciente hacia atrás', async () => {
    await abrir([
      orden({ id: 'o1', fechaMantenimiento: '2026-09-01', estadoEjecucion: 'EJECUTADA' }),
      orden({ id: 'o2', fechaMantenimiento: '2026-10-01', estadoEjecucion: 'EJECUTADA' }),
    ]);

    pulsar('Ejecutadas');

    expect(filas().map((f) => f.getAttribute('data-orden'))).toEqual(['o2', 'o1']);
  });

  it('una anulada solo sale con «Anuladas» del panel, y dice que está anulada', async () => {
    await abrir([orden({ id: 'o1', estadoActivo: false, estadoEjecucion: 'EN_EJECUCION' })]);

    expect(filas()).toHaveLength(0);
    expect(texto()).toContain('No hay órdenes que coincidan');

    pulsar('Anuladas');
    expect(celda(filas()[0], 'data-estado')).toBe('Anulada');
    expect(cuenta('Todas')).toBe('Todas: 1');
    expect([...raiz().querySelectorAll('[data-ficha]')].map((f) => f.textContent?.trim())).toEqual([
      'Órdenes: anuladas',
    ]);
  });

  it('una anulada que ya se había ejecutado cuenta como anulada, no como ejecutada', async () => {
    await abrir([orden({ id: 'o1', estadoActivo: false, estadoEjecucion: 'EJECUTADA' })]);

    expect(cuenta('Ejecutadas')).toBe('Ejecutadas: 0');
    pulsar('Anuladas');
    expect(cuenta('Ejecutadas')).toBe('Ejecutadas: 1');
    expect(celda(filas()[0], 'data-estado')).toBe('Anulada');
  });

  it('nunca dice más cerrados que equipos: un equipo quitado de la orden no cuenta', async () => {
    await abrir(
      [orden({ id: 'o1', estadoEjecucion: 'EN_EJECUCION', equipos: DOS_EQUIPOS })],
      [{ idOrdenTrabajo: 'o1', cerrados: 3, abiertos: 0 }],
    );

    expect(filas()[0].querySelector('[data-reportes]')!.textContent).toContain('2 de 2 cerrados');
  });

  it('el avance cuenta los cerrados contra los equipos de la orden', async () => {
    await abrir(
      [orden({ id: 'o1', estadoEjecucion: 'EN_EJECUCION', equipos: DOS_EQUIPOS })],
      [{ idOrdenTrabajo: 'o1', cerrados: 1, abiertos: 1 }],
    );

    expect(celda(filas()[0], 'data-reportes')).toBe('1 de 2 cerrados');
    const barra = filas()[0].querySelector<HTMLElement>('[data-reportes] .bg-ink')!;
    expect(barra.style.width).toBe('50%');
  });

  it('una orden en ejecución sin reportes es cero de N, no «sin datos»', async () => {
    await abrir([orden({ id: 'o1', estadoEjecucion: 'EN_EJECUCION', equipos: DOS_EQUIPOS })]);

    expect(celda(filas()[0], 'data-reportes')).toBe('0 de 2 cerrados');
  });

  it('una creada dice que no ha empezado, y una sin equipos lo dice con peso', async () => {
    await abrir([
      orden({ id: 'o1', fechaMantenimiento: '2026-10-01', equipos: DOS_EQUIPOS }),
      orden({ id: 'o2', fechaMantenimiento: '2026-10-02' }),
    ]);

    expect(celda(filas()[0], 'data-reportes')).toBe('Sin empezar · 2 equipos');
    expect(filas()[0].querySelector('[data-reportes] .bg-ink')).toBeNull();
    expect(celda(filas()[1], 'data-reportes')).toBe('Sin equipos');
    expect(filas()[1].querySelector('[data-reportes] span')!.className).toContain('font-bold');
  });

  it('el estado se distingue por peso tipográfico y no por color (el rojo es del número y de lo que falta)', async () => {
    await abrir([
      orden({ id: 'o1', fechaMantenimiento: '2026-10-01', estadoEjecucion: 'EN_EJECUCION' }),
      orden({ id: 'o2', fechaMantenimiento: '2026-10-02' }),
    ]);

    const [enEjecucion, creada] = filas().map((f) => f.querySelector('[data-estado]')!);
    expect(enEjecucion.textContent).toContain('En ejecución');
    expect(enEjecucion.className).toContain('font-extrabold');
    expect(creada.textContent).toContain('Creada');
    expect(creada.className).toContain('font-bold');
    expect(
      filas().every((f) => !f.querySelector('[data-estado]')!.innerHTML.includes('text-accent')),
    ).toBe(true);
  });

  it('dice quién la hace, y «Sin asignar» pesa', async () => {
    await abrir([
      orden({ id: 'o1', fechaMantenimiento: '2026-10-01', idIngeniero: ID_INGENIERO }),
      orden({ id: 'o2', fechaMantenimiento: '2026-10-02' }),
    ]);

    expect(celda(filas()[0], 'data-ingeniero')).toBe('Ana Ruiz');
    expect(filas()[0].querySelector('[data-ingeniero]')!.className).not.toContain('font-bold');
    expect(celda(filas()[1], 'data-ingeniero')).toBe('Sin asignar');
    // Pesa y, desde el 2026-12-06, en rojo: nadie la va a hacer.
    expect(filas()[1].querySelector('[data-ingeniero]')!.className).toContain('font-extrabold');
    expect(filas()[1].querySelector('[data-ingeniero]')!.className).toContain('text-accent-700');
  });

  it('filtra por ingeniero, y «Sin asignar» es un valor del filtro', async () => {
    await abrir([
      orden({ id: 'o1', fechaMantenimiento: '2026-10-01', idIngeniero: ID_INGENIERO }),
      orden({ id: 'o2', fechaMantenimiento: '2026-10-02' }),
    ]);

    elegir('filtroIngeniero', 'Ana Ruiz');
    expect(filas().map((f) => f.getAttribute('data-orden'))).toEqual(['o1']);
    // Los recuentos siguen al filtro: dicen lo que se veria al pulsar cada boton.
    expect(cuenta('Por hacer')).toBe('Por hacer: 1');

    elegir('filtroIngeniero', 'Sin asignar');
    expect(filas().map((f) => f.getAttribute('data-orden'))).toEqual(['o2']);
  });

  it('dos ingenieros con el mismo nombre se distinguen por la cédula en el filtro', async () => {
    const homonimo = { ...PERSONAS[0], identificador: 'p9', cedula: '999' };
    fixture.detectChanges();
    await responderA(fixture, http, URL_ORDENES, [
      orden({ id: 'o1', fechaMantenimiento: '2026-10-01', idIngeniero: ID_INGENIERO }),
      // El nombre lo manda el servidor con la orden; la cédula, la lista de personas.
      {
        ...orden({ id: 'o2', fechaMantenimiento: '2026-10-02', idIngeniero: 'p9' }),
        nombreIngeniero: 'Ana Ruiz',
      },
    ]);
    http.match(URL_PERSONAS).forEach((p) => p.flush([...PERSONAS, homonimo]));
    http.match(URL_AVANCE).forEach((p) => p.flush([]));
    await asentar(fixture);

    expect(ofrecidos('filtroIngeniero', 'a')).toEqual([
      'Sin asignar',
      'Ana Ruiz · 123',
      'Ana Ruiz · 999',
    ]);
  });

  it('filtra por cliente, y solo ofrece los que tienen órdenes', async () => {
    await abrir([
      orden({ id: 'o1', fechaMantenimiento: '2026-10-01' }),
      {
        ...orden({ id: 'o2', fechaMantenimiento: '2026-10-02' }),
        idCliente: 'otro',
        nombreCliente: 'Clínica del Sur',
      },
    ]);

    // Por nombre, con el que trae cada orden.
    expect(ofrecidos('filtroCliente', 'l')).toEqual(['Clínica del Sur', 'Hospital Central']);

    elegir('filtroCliente', 'Hospital Central');
    expect(filas().map((f) => f.getAttribute('data-orden'))).toEqual(['o1']);
  });

  it('busca por cliente o por sede, sin tildes ni mayúsculas', async () => {
    await abrir([orden({ id: 'o1' })]);
    const buscador = raiz().querySelector<HTMLInputElement>('#buscarOrdenes')!;

    buscador.value = 'sede norte';
    buscador.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(filas()).toHaveLength(1);

    buscador.value = 'clinica';
    buscador.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(filas()).toHaveLength(0);
  });

  it('sin person.read no pide personas ni pinta la columna del ingeniero', async () => {
    TestBed.resetTestingModule();
    montar(['work-order.read', 'report.read']);
    fixture.detectChanges();
    // Se comprueba antes de responder nada: el ayudante drena las listas y lo ocultaria.
    expect(http.match(URL_PERSONAS)).toHaveLength(0);
    await abrir([orden()]);

    expect(raiz().querySelector('[data-ingeniero]')).toBeNull();
    expect(raiz().querySelector('#filtroIngeniero')).toBeNull();
    // Tampoco en la tarjeta del teléfono, que pinta la orden por su lado.
    expect(raiz().querySelector('[data-tarjeta]')!.textContent).not.toMatch(
      /Sin asignar|No disponible|Ruiz/,
    );
  });

  it('sin report.read no pide el avance', async () => {
    TestBed.resetTestingModule();
    montar(['work-order.read']);
    fixture.detectChanges();

    expect(http.match(URL_AVANCE)).toHaveLength(0);
    await abrir([orden()]);
  });

  it('no pide los clientes ni cada sede: los nombres vienen con la orden (2026-12-04)', async () => {
    await abrir([orden()]);

    // Antes eran todos los clientes y una petición por sede, unas 165 para 2811 órdenes.
    expect(http.match(URL_CLIENTES)).toHaveLength(0);
    expect(http.match(urlSede(ID_SEDE))).toHaveLength(0);
    expect(filas()[0].textContent).toContain('Hospital Central');
    expect(filas()[0].textContent).toContain('Sede Norte');
  });

  /** Cuarenta órdenes por hacer, un día cada una, para que la tabla tenga tres tandas. */
  const cuarenta = () =>
    Array.from({ length: 40 }, (_, i) =>
      orden({
        id: `o${i}`,
        fechaMantenimiento: `2026-10-${String((i % 28) + 1).padStart(2, '0')}`,
      }),
    );
  const verMas = () => raiz().querySelector<HTMLButtonElement>('[data-ver-mas]');
  const pintadas = () =>
    (raiz().querySelector('[data-pintadas]')?.textContent ?? '').replace(/\s+/g, ' ').trim();

  it('pinta las órdenes de quince en quince, y «Ver más» pinta la tanda siguiente (2026-12-04)', async () => {
    await abrir(cuarenta());

    expect(filas()).toHaveLength(15);
    expect(pintadas()).toBe('15 de 40 órdenes');
    // Los recuentos y filtros siguen sobre todas: lo que se reparte es el dibujo.
    expect(cuenta('Por hacer')).toBe('Por hacer: 40');

    verMas()!.click();
    fixture.detectChanges();
    expect(filas()).toHaveLength(30);
    // La última tanda dice cuántas quedan, no quince.
    expect(verMas()!.textContent?.trim()).toBe('Ver 10 más');

    verMas()!.click();
    fixture.detectChanges();
    expect(filas()).toHaveLength(40);
    expect(pintadas()).toBe('40 de 40 órdenes');
    expect(verMas()).toBeNull();
  });

  it('cambiar de filtro, de cliente o de orden vuelve a la primera tanda', async () => {
    await abrir(cuarenta().map((o) => ({ ...o, estadoEjecucion: 'EJECUTADA' })));
    const masUna = () => {
      verMas()!.click();
      fixture.detectChanges();
      expect(filas()).toHaveLength(30);
    };
    const ordenarPor = (columna: string) => {
      raiz().querySelector<HTMLButtonElement>(`[data-ordenar="${columna}"]`)!.click();
      fixture.detectChanges();
    };

    pulsar('Todas');
    // Con una columna elegida el orden ya no depende del filtro: si no, cambiar de filtro cambiaría
    // también el orden por defecto, y la prueba pasaría por el orden aunque el filtro no contara.
    ordenarPor('cliente');
    masUna();
    pulsar('Ejecutadas');
    expect(filas()).toHaveLength(15);

    masUna();
    elegir('filtroCliente', 'Hospital Central');
    expect(filas()).toHaveLength(15);

    masUna();
    ordenarPor('fecha');
    expect(filas()).toHaveLength(15);
  });

  describe('Recuadros, número, panel y ventana, como Equipos y Clientes (2026-12-06)', () => {
    it('«Sin ingeniero» cuenta las que están por hacer sin nadie, y filtra al pulsarlo', async () => {
      await abrir([
        orden({ id: 'o1', fechaMantenimiento: '2026-10-01', idIngeniero: ID_INGENIERO }),
        orden({ id: 'o2', fechaMantenimiento: '2026-10-02' }),
        orden({ id: 'o3', fechaMantenimiento: '2026-10-03', estadoEjecucion: 'EJECUTADA' }),
      ]);

      expect(cuenta('Sin ingeniero')).toBe('Sin ingeniero: 1');
      pulsar('Sin ingeniero');
      expect(filas().map((f) => f.getAttribute('data-orden'))).toEqual(['o2']);
      expect(
        raiz().querySelector('[data-filtro="SIN_INGENIERO"]')!.getAttribute('aria-pressed'),
      ).toBe('true');
    });

    it('cada fila empieza por su número, que enlaza a la orden; y el buscador lo encuentra', async () => {
      await abrir([
        { ...orden({ id: 'o1', fechaMantenimiento: '2026-10-01' }), numero: '4F2A9C' },
        { ...orden({ id: 'o2', fechaMantenimiento: '2026-10-02' }), numero: 'B71E03' },
      ]);

      const enlace = filas()[0].querySelector('td a')!;
      expect(enlace.textContent?.trim()).toBe('4F2A9C');
      expect(enlace.getAttribute('href')).toBe('/ordenes/o1');

      const buscador = raiz().querySelector<HTMLInputElement>('#buscarOrdenes')!;
      buscador.value = 'b71e';
      buscador.dispatchEvent(new Event('input'));
      fixture.detectChanges();
      expect(filas().map((f) => f.getAttribute('data-orden'))).toEqual(['o2']);
    });

    it('el servicio del panel filtra, sale en una ficha y la ficha lo quita', async () => {
      await abrir([
        orden({ id: 'o1', fechaMantenimiento: '2026-10-01' }),
        { ...orden({ id: 'o2', fechaMantenimiento: '2026-10-02' }), tipoServicio: 'CALIBRACION' },
      ]);

      raiz().querySelector<HTMLButtonElement>('[data-servicio="CALIBRACION"]')!.click();
      fixture.detectChanges();
      expect(filas().map((f) => f.getAttribute('data-orden'))).toEqual(['o2']);
      expect(cuenta('Todas')).toBe('Todas: 1');

      raiz().querySelector<HTMLButtonElement>('[data-ficha="servicio"]')!.click();
      fixture.detectChanges();
      expect(filas()).toHaveLength(2);
    });

    it('«Programar orden» abre la ventana con el formulario, y Escape la cierra', async () => {
      await abrir([orden()]);

      const abrirla = raiz().querySelector<HTMLButtonElement>('[data-programar-orden]')!;
      abrirla.focus();
      abrirla.click();
      fixture.detectChanges();
      // El formulario pide los clientes para su buscador.
      http.match(URL_CLIENTES).forEach((p) => p.flush([]));
      await asentar(fixture);

      const ventana = raiz().querySelector<HTMLElement>('[role="dialog"]')!;
      expect(ventana.textContent).toContain('Para quién');
      ventana.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
      fixture.detectChanges();
      expect(raiz().querySelector('[role="dialog"]')).toBeNull();
      expect(document.activeElement).toBe(abrirla);
    });
  });

  it('sin órdenes explica cómo se programa una', async () => {
    await abrir([]);

    expect(raiz().querySelector('table')).toBeNull();
    expect(texto()).toContain('se programa para un cliente y una de sus sedes');
  });

  it('sin work-order.write no se ofrece programar', async () => {
    TestBed.resetTestingModule();
    montar(['work-order.read']);
    await abrir([orden()]);

    expect(raiz().querySelector('[data-programar-orden]')).toBeNull();
  });

  describe('Lo que falta por aprobar (V54)', () => {
    const URL_POR_APROBAR = `${URL_ORDENES}/pending-approval`;
    /** Desde cuándo se aprueba: lo dice el servidor por su configuración (2026-11-22). */
    const URL_INICIO = `${URL_ORDENES}/approval-start`;
    const EJECUTADAS = [
      orden({ id: 'o1', fechaMantenimiento: '2026-11-03', estadoEjecucion: 'EJECUTADA' }),
      orden({ id: 'o2', fechaMantenimiento: '2026-11-04', estadoEjecucion: 'EJECUTADA' }),
      orden({ id: 'o3', fechaMantenimiento: '2026-11-05' }),
    ];

    async function abrirConAprobacion(pendientes: object[]): Promise<void> {
      TestBed.resetTestingModule();
      montar([...TODAS, 'work-order.approve']);
      fixture.detectChanges();
      await responderA(fixture, http, URL_POR_APROBAR, pendientes);
      await responderA(fixture, http, URL_INICIO, { desde: '2026-11-02' });
      await abrir(EJECUTADAS);
    }

    it('«Por aprobar» filtra las ejecutadas que el servidor da por pendientes', async () => {
      await abrirConAprobacion([EJECUTADAS[1]]);

      expect(cuenta('Por aprobar')).toBe('Por aprobar: 1');
      pulsar('Por aprobar');
      expect(filas().map((f) => f.getAttribute('data-orden'))).toEqual(['o2']);
    });

    it('una ejecutada dice si está aprobada, y lo pendiente pesa', async () => {
      await abrirConAprobacion([EJECUTADAS[1]]);
      pulsar('Ejecutadas');

      const [o2, o1] = filas();
      expect(o2.getAttribute('data-orden')).toBe('o2');
      expect(celda(o2, 'data-aprobacion')).toBe('Por aprobar');
      expect(o2.querySelector('[data-aprobacion]')!.className).toContain('font-extrabold');
      expect(celda(o1, 'data-aprobacion')).toBe('Aprobada');
      expect(o1.querySelector('[data-aprobacion]')!.className).not.toContain('font-extrabold');
      // Y la tarjeta del teléfono lo dice igual.
      expect(raiz().querySelector('[data-tarjeta="o2"]')!.textContent).toContain('Por aprobar');
      expect(raiz().querySelector('[data-tarjeta="o1"]')!.textContent).toContain('Aprobada');
    });

    it('una del historial, ejecutada antes del corte del servidor, no se dice aprobada', async () => {
      // El servidor ya no la da por pendiente; sin el corte, la pantalla la llamaría «Aprobada».
      const vieja = orden({
        id: 'vieja',
        fechaMantenimiento: '2026-10-01',
        estadoEjecucion: 'EJECUTADA',
      });
      TestBed.resetTestingModule();
      montar([...TODAS, 'work-order.approve']);
      fixture.detectChanges();
      await responderA(fixture, http, URL_POR_APROBAR, [EJECUTADAS[1]]);
      await responderA(fixture, http, URL_INICIO, { desde: '2026-11-02' });
      await abrir([...EJECUTADAS, vieja]);

      expect(cuenta('Por aprobar')).toBe('Por aprobar: 1');
      pulsar('Ejecutadas');
      const historica = filas().find((f) => f.getAttribute('data-orden') === 'vieja')!;
      expect(historica.querySelector('[data-aprobacion]')).toBeNull();
    });

    it('una orden sin ejecutar no dice nada de aprobación', async () => {
      await abrirConAprobacion([]);

      expect(filas().map((f) => f.getAttribute('data-orden'))).toEqual(['o3']);
      expect(filas()[0].querySelector('[data-aprobacion]')).toBeNull();
    });

    it('sin corte en el servidor, toda ejecutada fuera de las pendientes está aprobada', async () => {
      const vieja = orden({
        id: 'vieja',
        fechaMantenimiento: '2026-10-01',
        estadoEjecucion: 'EJECUTADA',
      });
      TestBed.resetTestingModule();
      montar([...TODAS, 'work-order.approve']);
      fixture.detectChanges();
      await responderA(fixture, http, URL_POR_APROBAR, []);
      await responderA(fixture, http, URL_INICIO, { desde: null });
      await abrir([vieja]);
      pulsar('Ejecutadas');

      expect(celda(filas()[0], 'data-aprobacion')).toBe('Aprobada');
    });

    it('si no se pudo saber qué falta, no da ninguna por aprobada', async () => {
      TestBed.resetTestingModule();
      montar([...TODAS, 'work-order.approve']);
      fixture.detectChanges();
      await responderA(fixture, http, URL_INICIO, { desde: '2026-11-02' });
      http
        .expectOne(URL_POR_APROBAR)
        .flush(null, { status: 500, statusText: 'Internal Server Error' });
      await abrir(EJECUTADAS);
      pulsar('Ejecutadas');

      expect(raiz().querySelector('[data-aprobacion]')).toBeNull();
    });

    it('sin work-order.approve no hay filtro ni se pregunta', async () => {
      await abrir(EJECUTADAS);

      http.expectNone(URL_POR_APROBAR);
      http.expectNone(URL_INICIO);
      expect(texto()).not.toContain('Por aprobar');
      pulsar('Ejecutadas');
      expect(raiz().querySelector('[data-aprobacion]')).toBeNull();
    });
  });

  describe('Cada columna se ordena, en los dos sentidos (2026-10-27)', () => {
    const ids = () => filas().map((f) => f.getAttribute('data-orden'));
    const cabecera = (columna: string) =>
      raiz().querySelector<HTMLButtonElement>(`[data-ordenar="${columna}"]`)!;
    const ordenarPor = (columna: string) => {
      cabecera(columna).click();
      fixture.detectChanges();
    };
    const ariaSort = (columna: string) =>
      cabecera(columna).closest('th')!.getAttribute('aria-sort');

    it('la fecha se invierte al pulsarla, y la flecha y aria-sort lo dicen', async () => {
      await abrir([
        orden({ id: 'o1', fechaMantenimiento: '2026-10-10' }),
        orden({ id: 'o2', fechaMantenimiento: '2026-10-20' }),
      ]);
      // Sin pulsar nada, lo que falta va de lo más próximo a lo más lejano.
      expect(ids()).toEqual(['o1', 'o2']);
      expect(ariaSort('fecha')).toBe('ascending');
      expect(cabecera('fecha').textContent).toContain('▲');

      ordenarPor('fecha');

      expect(ids()).toEqual(['o2', 'o1']);
      expect(ariaSort('fecha')).toBe('descending');
      expect(cabecera('fecha').textContent).toContain('▼');
      expect(ariaSort('estado')).toBe('none');
      expect(cabecera('estado').textContent).toContain('↕');
    });

    it('el estado va de lo que pide trabajo a lo hecho, y al revés', async () => {
      await abrir([
        orden({ id: 'hecha', fechaMantenimiento: '2026-10-02', estadoEjecucion: 'EJECUTADA' }),
        orden({ id: 'creada', fechaMantenimiento: '2026-10-03' }),
        orden({
          id: 'en-curso',
          fechaMantenimiento: '2026-10-04',
          estadoEjecucion: 'EN_EJECUCION',
        }),
      ]);
      pulsar('Todas');

      ordenarPor('estado');
      expect(ids()).toEqual(['creada', 'en-curso', 'hecha']);

      ordenarPor('estado');
      expect(ids()).toEqual(['hecha', 'en-curso', 'creada']);
    });

    it('el ingeniero, de la A a la Z, con «Sin asignar» al final', async () => {
      await abrir([
        orden({ id: 'sin', fechaMantenimiento: '2026-10-01' }),
        orden({ id: 'con', fechaMantenimiento: '2026-10-02', idIngeniero: ID_INGENIERO }),
      ]);

      ordenarPor('ingeniero');
      expect(ids()).toEqual(['con', 'sin']);

      ordenarPor('ingeniero');
      expect(ids()).toEqual(['sin', 'con']);
    });

    it('los reportes, del menor avance al mayor', async () => {
      await abrir(
        [
          orden({
            id: 'mitad',
            fechaMantenimiento: '2026-10-01',
            estadoEjecucion: 'EN_EJECUCION',
            equipos: DOS_EQUIPOS,
          }),
          orden({
            id: 'nada',
            fechaMantenimiento: '2026-10-02',
            estadoEjecucion: 'EN_EJECUCION',
            equipos: DOS_EQUIPOS,
          }),
          orden({
            id: 'todo',
            fechaMantenimiento: '2026-10-03',
            estadoEjecucion: 'EN_EJECUCION',
            equipos: DOS_EQUIPOS,
          }),
        ],
        [
          { idOrdenTrabajo: 'mitad', cerrados: 1 },
          { idOrdenTrabajo: 'todo', cerrados: 2 },
        ],
      );

      ordenarPor('reportes');
      expect(ids()).toEqual(['nada', 'mitad', 'todo']);
    });

    it('a igualdad, por fecha: dos del mismo cliente salen de la más antigua a la más reciente', async () => {
      await abrir([
        orden({ id: 'tarde', fechaMantenimiento: '2026-10-20' }),
        orden({ id: 'pronto', fechaMantenimiento: '2026-10-10' }),
      ]);

      ordenarPor('cliente');
      expect(ids()).toEqual(['pronto', 'tarde']);
      // Invertir el cliente no invierte el desempate.
      ordenarPor('cliente');
      expect(ids()).toEqual(['pronto', 'tarde']);
    });

    it('el orden elegido se mantiene al cambiar de filtro', async () => {
      await abrir([
        orden({ id: 'o1', fechaMantenimiento: '2026-09-01', estadoEjecucion: 'EJECUTADA' }),
        orden({ id: 'o2', fechaMantenimiento: '2026-10-01', estadoEjecucion: 'EJECUTADA' }),
        // Una por hacer, para que la tabla de «Por hacer» tenga cabeceras que pulsar.
        orden({ id: 'o3', fechaMantenimiento: '2026-11-01' }),
      ]);
      ordenarPor('fecha');
      ordenarPor('fecha');
      expect(ariaSort('fecha')).toBe('ascending');

      pulsar('Ejecutadas');
      expect(ids()).toEqual(['o1', 'o2']);
    });
  });
});

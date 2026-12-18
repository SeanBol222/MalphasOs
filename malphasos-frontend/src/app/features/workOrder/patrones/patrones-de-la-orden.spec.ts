import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { asentar } from '../../../../testing/pantalla';
import { esperarIconos, esperarPieAlFondo, pieDeTinta } from '../../../../testing/pie-de-ventana';
import {
  ID_PATRON,
  ID_TIPO,
  PATRONES,
  TIPOS,
  URL_PATRONES,
  URL_TIPOS,
} from '../../../../testing/catalogo';
import { ID_ORDEN, orden, URL_EQUIPOS_DE_CLIENTE, URL_ORDENES } from '../../../../testing/ordenes';
import { HOY } from '../../../core/fechas';
import { routes } from '../../../app.routes';
import { PatronesDeLaOrden } from './patrones-de-la-orden';

const URL_ORDEN = `${URL_ORDENES}/${ID_ORDEN}`;
const URL_PATRONES_DE_LA_ORDEN = `${URL_ORDEN}/reference-standards`;
const URL_CATALOGO_DEL_TIPO = `${URL_TIPOS}/${ID_TIPO}/reference-standards`;
const URL_ASIGNAR = `${URL_ORDEN}/equipment-types/${ID_TIPO}/reference-standards`;

/** Una segunda pesa vigente: una báscula se verifica con las de 5, 10 y 20 kg a la vez. */
const OTRA_PESA = {
  id: 'pat4',
  nombre: 'Pesa de 20 kg',
  serie: 'P-20',
  certificado: 'CAL-2026-20',
  vencimientoCertificado: '2099-06-30',
  estadoActivo: true,
};

const URL_RESUMEN_DE_EQUIPOS = `${URL_EQUIPOS_DE_CLIENTE}/overview`;

/** Una báscula que se calibra: su plantilla mide masa en kg, y no tiene ninguna verificación. */
const BASCULA = { id: 'bascula', nombre: 'Báscula digital de piso', verificaciones: [] };
const VORTEX = { id: 'vortex', nombre: 'Agitador vórtex', verificaciones: [] };
const FONENDOSCOPIO = { id: 'fono', nombre: 'Fonendoscopio', verificaciones: [] };
const PESA_CON_U = {
  id: 'pat-kg',
  nombre: 'Juego de pesas de 10 kg',
  serie: 'P-10',
  certificado: 'CAL-2026-10',
  vencimientoCertificado: '2099-03-06',
  estadoActivo: true,
  incertidumbres: [{ idUnidad: 'u-kg', incertidumbre: 0.00017, factorCobertura: 2 }],
};
const MASA = {
  idParametro: 'par-masa',
  nombre: 'Masa',
  idUnidad: 'u-kg',
  unidad: 'kg',
  admitidos: [PESA_CON_U.id],
};

/**
 * Los patrones que la orden lleva por tipo de equipo (V60, 2026-11-19): decidido por el usuario que la
 * orden los elija y cada reporte del tipo los reciba. Los datos traen un vigente, uno vencido, uno
 * retirado y, aquí, otra pesa vigente.
 */
describe('Patrones de la orden', () => {
  let fixture: ComponentFixture<PatronesDeLaOrden>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        provideRouter([]),
        { provide: HOY, useValue: () => new Date(2026, 10, 19) },
      ],
    });
    fixture = TestBed.createComponent(PatronesDeLaOrden);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('id', ID_ORDEN);
  });

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => (raiz().textContent ?? '').replace(/\s+/g, ' ');
  const nombres = () =>
    [...raiz().querySelectorAll('li[data-patron] span.block:first-child')].map((n) =>
      n.textContent?.trim(),
    );
  const casilla = (idPatron: string) =>
    raiz().querySelector<HTMLInputElement>(`li[data-patron="${idPatron}"] input[type=checkbox]`)!;
  const guardar = () =>
    [...raiz().querySelectorAll('button')].find((b) => b.textContent?.includes('Guardar')) as
      HTMLButtonElement | undefined;

  async function abrir({
    laOrden = orden({ estadoEjecucion: 'EN_EJECUCION' }) as object,
    elegidos = [] as string[],
    admitidos = [ID_PATRON, 'pat2', 'pat3', OTRA_PESA.id] as string[],
    tipos = [{ idTipoEquipo: ID_TIPO, patrones: elegidos }] as object[],
  } = {}): Promise<void> {
    fixture.detectChanges();
    await asentar(fixture);
    http.match(URL_ORDEN).forEach((p) => p.flush(laOrden));
    http.match(URL_PATRONES_DE_LA_ORDEN).forEach((p) => p.flush(tipos));
    http.match(URL_TIPOS).forEach((p) => p.flush(TIPOS));
    http.match(URL_PATRONES).forEach((p) => p.flush([...PATRONES, OTRA_PESA]));
    await asentar(fixture);
    http
      .match(URL_CATALOGO_DEL_TIPO)
      .forEach((p) => p.flush([{ idVerificacion: 'v1', patrones: admitidos }]));
    await asentar(fixture);
  }

  it('ofrece por tipo los vigentes que el catalogo admite, y no el vencido ni el retirado', async () => {
    await abrir();

    expect(texto()).toContain('Tensiómetro');
    expect(nombres()).toEqual(['Juego de pesas clase F1', 'Pesa de 20 kg']);
    expect(texto()).toContain('ninguno elegido');
  });

  it('se eligen varios para el tipo, y guardarlo manda la lista entera de ese tipo', async () => {
    await abrir();

    casilla(ID_PATRON).click();
    casilla(OTRA_PESA.id).click();
    await asentar(fixture);
    expect(texto()).toContain('2 elegidos');
    guardar()!.click();
    await asentar(fixture);

    const peticion = http.expectOne(URL_ASIGNAR);
    expect(peticion.request.method).toBe('PATCH');
    expect(peticion.request.body).toEqual({ patrones: [ID_PATRON, OTRA_PESA.id] });
    peticion.flush({ idTipoEquipo: ID_TIPO, patrones: [ID_PATRON, OTRA_PESA.id] });
    await asentar(fixture);
    // Guardar caduca la orden y sus reportes: lo que se vuelva a pedir se responde con lo guardado.
    http
      .match(URL_PATRONES_DE_LA_ORDEN)
      .forEach((p) => p.flush([{ idTipoEquipo: ID_TIPO, patrones: [ID_PATRON, OTRA_PESA.id] }]));
    http.match(URL_ORDEN).forEach((p) => p.flush(orden({ estadoEjecucion: 'EN_EJECUCION' })));
    await asentar(fixture);

    expect(texto()).toContain('Guardado. Ya llegó a los reportes abiertos.');
  });

  it('elegir un patrón oscurece su fila entera, y quitarlo la devuelve (2026-12-03)', async () => {
    await abrir();
    const fila = (id: string) => casilla(id).closest('label')!;

    expect(fila(ID_PATRON).classList).not.toContain('bg-ink');

    casilla(ID_PATRON).click();
    await asentar(fixture);

    expect(fila(ID_PATRON).classList).toContain('bg-ink');
    expect(fila(ID_PATRON).classList).toContain('text-white');
    expect(fila(OTRA_PESA.id).classList).not.toContain('bg-ink');
    // La casilla no se ve, pero sigue ahi para el teclado y el lector de pantalla.
    expect(casilla(ID_PATRON).classList).toContain('sr-only');

    casilla(ID_PATRON).click();
    await asentar(fixture);

    expect(fila(ID_PATRON).classList).not.toContain('bg-ink');
  });

  it('una orden que no es de calibración no pide el resumen de sus equipos: no lo pinta', async () => {
    await abrir({
      laOrden: orden({
        estadoEjecucion: 'EN_EJECUCION',
        equipos: [{ idEquipoCliente: 'ec1', idReporteServicio: 'r1' }],
      }),
    });

    http.expectNone((r) => r.url === URL_RESUMEN_DE_EQUIPOS);
  });

  it('sin cambios no deja guardar', async () => {
    await abrir({ elegidos: [ID_PATRON] });

    expect(casilla(ID_PATRON).checked).toBe(true);
    expect(guardar()!.disabled).toBe(true);
  });

  it('un elegido retirado o que el catalogo ya no admite se ve marcado, para poder quitarlo', async () => {
    await abrir({ elegidos: ['pat3'], admitidos: [ID_PATRON] });

    // La otra pesa esta vigente, pero el catalogo no la admite para el tipo: no se ofrece.
    expect(nombres()).toEqual(['Barómetro retirado', 'Juego de pesas clase F1']);
    const fila = raiz().querySelector('li[data-patron="pat3"]')!.textContent ?? '';
    expect(casilla('pat3').checked).toBe(true);
    expect(fila).toContain('Retirado');
    expect(fila).toContain('Ya no está en el catálogo del tipo');
  });

  it('si el catalogo no declara ninguno para el tipo, lo dice y manda alli', async () => {
    await abrir({ admitidos: [] });

    expect(raiz().querySelector('[data-sin-catalogo]')?.textContent).toContain(
      'Catálogo › Tipos › «Patrones»',
    );
  });

  it('una orden ejecutada los ensena sin dejar cambiarlos', async () => {
    await abrir({ laOrden: orden({ estadoEjecucion: 'EJECUTADA' }), elegidos: [ID_PATRON] });

    expect(raiz().querySelector('[data-no-editable]')).not.toBeNull();
    expect(casilla(ID_PATRON).disabled).toBe(true);
    expect(guardar()).toBeUndefined();
  });

  it('no ofrece elegir para un tipo sin verificación metrológica (2026-11-22)', async () => {
    fixture.detectChanges();
    await asentar(fixture);
    http.match(URL_ORDEN).forEach((p) => p.flush(orden({ estadoEjecucion: 'EN_EJECUCION' })));
    http
      .match(URL_PATRONES_DE_LA_ORDEN)
      .forEach((p) => p.flush([{ idTipoEquipo: 'vortex', patrones: [] }]));
    http
      .match(URL_TIPOS)
      .forEach((p) =>
        p.flush([...TIPOS, { id: 'vortex', nombre: 'Agitador vórtex', verificaciones: [] }]),
      );
    http.match(URL_PATRONES).forEach((p) => p.flush(PATRONES));
    await asentar(fixture);

    expect(texto()).not.toContain('Agitador vórtex');
    expect(raiz().querySelector('[data-sin-verificables]')).not.toBeNull();
    // Ni siquiera se pregunta al catálogo qué patrones admite.
    http.expectNone(`${URL_TIPOS}/vortex/reference-standards`);
  });

  it('una orden sin equipos no tiene tipos para los que elegir', async () => {
    await abrir({ tipos: [] });

    expect(texto()).toContain('La orden no tiene equipos todavía');
  });

  it('si el servidor rechaza la lista, dice por que y no da nada por guardado', async () => {
    await abrir();

    casilla(ID_PATRON).click();
    await asentar(fixture);
    guardar()!.click();
    await asentar(fixture);
    http
      .expectOne(URL_ASIGNAR)
      .flush(
        { code: 'ERR_WORK_ORDER_003', message: 'x', details: ['ya ejecutada'] },
        { status: 409, statusText: 'Conflict' },
      );
    await asentar(fixture);

    expect(raiz().querySelector('[role=alert]')).not.toBeNull();
    expect(texto()).not.toContain('Guardado.');
  });

  it('dice bajo el título el tipo de servicio, el cliente, la sede y la fecha', async () => {
    await abrir();

    expect(raiz().querySelector('[data-subtitulo]')?.textContent?.trim()).toBe(
      'Preventivo · Hospital Central · Sede Norte · 15 oct 2026',
    );
    expect(texto()).toContain('Cada reporte de ese tipo los recibe en las verificaciones');
    expect(raiz().querySelector('[data-sin-bloque]')).toBeNull();
  });

  it('como página, lleva su título y vuelve a la orden con un enlace, sin pie de ventana', async () => {
    await abrir();

    expect(raiz().querySelector('h1')?.textContent).toContain('Patrones de la orden');
    expect(
      raiz()
        .querySelector('a[href="/ordenes/' + ID_ORDEN + '"]')
        ?.textContent?.trim(),
    ).toBe('Volver a la orden');
    expect(raiz().querySelector('[data-cerrar-ventana]')).toBeNull();
  });

  /** En una ventana sobre la ficha de la orden (2026-12-14, pedido por el usuario), como «Añadir equipos». */
  describe('en una ventana sobre la ficha', () => {
    const cerrarVentana = () =>
      raiz().querySelector<HTMLButtonElement>('button[data-cerrar-ventana]');

    beforeEach(() => fixture.componentRef.setInput('enVentana', true));

    it('no lleva título ni subtítulo, que los dice la ventana, y conserva la explicación', async () => {
      await abrir();

      expect(raiz().querySelector('h1')).toBeNull();
      expect(raiz().querySelector('[data-subtitulo]')).toBeNull();
      expect(texto()).toContain('Los patrones que el ingeniero lleva a la visita');
      expect(nombres()).toEqual(['Juego de pesas clase F1', 'Pesa de 20 kg']);
    });

    it('el pie es de tinta y «Cerrar» va claro: no es una acción principal, y no hay rojo (2026-12-17)', async () => {
      await abrir();

      const pie = pieDeTinta(raiz(), 'Cerrar');

      expect(cerrarVentana()!.classList).toContain('boton-claro');
      expect(pie.querySelector('.boton-fuerte, .boton-primario, .boton-secundario')).toBeNull();
      esperarIconos(pie, { Cerrar: 'x' });
      // Fuera de lo que se desplaza, al fondo (2026-12-18).
      esperarPieAlFondo(pie, raiz());
    });

    it('en lugar de volver a la orden, «Cerrar» al pie avisa de que se cierra', async () => {
      await abrir();
      let cerrados = 0;
      fixture.componentInstance.cerrado.subscribe(() => cerrados++);

      expect(texto()).not.toContain('Volver a la orden');
      expect(raiz().querySelector('a[href="/ordenes/' + ID_ORDEN + '"]')).toBeNull();
      expect(cerrarVentana()?.textContent?.trim()).toBe('Cerrar');
      expect(cerrarVentana()?.type).toBe('button');

      cerrarVentana()!.click();
      expect(cerrados).toBe(1);
    });

    it('guardar un tipo no la cierra', async () => {
      await abrir();
      let cerrados = 0;
      fixture.componentInstance.cerrado.subscribe(() => cerrados++);

      casilla(ID_PATRON).click();
      await asentar(fixture);
      guardar()!.click();
      await asentar(fixture);
      http.expectOne(URL_ASIGNAR).flush({ idTipoEquipo: ID_TIPO, patrones: [ID_PATRON] });
      await asentar(fixture);
      http
        .match(URL_PATRONES_DE_LA_ORDEN)
        .forEach((p) => p.flush([{ idTipoEquipo: ID_TIPO, patrones: [ID_PATRON] }]));
      http.match(URL_ORDEN).forEach((p) => p.flush(orden({ estadoEjecucion: 'EN_EJECUCION' })));
      await asentar(fixture);

      expect(cerrados).toBe(0);
      expect(cerrarVentana()).not.toBeNull();
    });

    it('el contenido arranca con su relleno, y la explicación sin margen propio (2026-12-14)', async () => {
      await abrir();

      const explicacion = [...raiz().querySelectorAll('p')].find((p) =>
        p.textContent?.includes('Los patrones que el ingeniero lleva a la visita'),
      )!;
      expect(explicacion.classList).toContain('max-w-[720px]');
      expect(explicacion.classList).not.toContain('mt-1');
      // Desde el 2026-12-18 ese contenido es lo que se desplaza: el pie queda fuera, debajo.
      expect([...explicacion.parentElement!.classList].sort()).toEqual(
        ['min-h-0', 'flex-1', 'overflow-y-auto', 'px-3', 'pt-1.5', 'pb-3'].sort(),
      );
    });

    it('se puede cerrar mientras carga', async () => {
      fixture.detectChanges();
      await asentar(fixture);

      expect(raiz().querySelector('[role=status]')?.textContent).toContain('Cargando patrones');
      expect(cerrarVentana()).not.toBeNull();

      http.match(URL_ORDEN).forEach((p) => p.flush(orden({ estadoEjecucion: 'EN_EJECUCION' })));
      http.match(URL_PATRONES_DE_LA_ORDEN).forEach((p) => p.flush([]));
      http.match(URL_TIPOS).forEach((p) => p.flush(TIPOS));
      http.match(URL_PATRONES).forEach((p) => p.flush(PATRONES));
      await asentar(fixture);
    });

    it('se puede cerrar si la orden no se pudo leer', async () => {
      fixture.detectChanges();
      await asentar(fixture);
      http
        .match(URL_ORDEN)
        .forEach((p) =>
          p.flush(
            { code: 'ERR_WORK_ORDER_001', message: 'x', details: [] },
            { status: 404, statusText: 'Not Found' },
          ),
        );
      http.match(URL_PATRONES_DE_LA_ORDEN).forEach((p) => p.flush([]));
      http.match(URL_TIPOS).forEach((p) => p.flush(TIPOS));
      http.match(URL_PATRONES).forEach((p) => p.flush(PATRONES));
      await asentar(fixture);

      expect(raiz().querySelector('[role=alert]')).not.toBeNull();
      expect(cerrarVentana()).not.toBeNull();
    });
  });

  /** Una orden de calibración (maqueta «Orden», aprobada el 2026-12-14). */
  describe('en una orden de calibración', () => {
    const CALIBRACION = orden({
      tipoServicio: 'CALIBRACION',
      estadoEjecucion: 'EN_EJECUCION',
      equipos: [
        { idEquipoCliente: '1d560d2c-0000', idReporteServicio: 'r1' },
        { idEquipoCliente: 'c41d5400-0000', idReporteServicio: 'r2' },
      ],
    });
    const bloqueCalibrado = () => raiz().querySelector<HTMLElement>('[data-calibrado]');

    async function abrirCalibracion({
      laOrden = CALIBRACION as object,
      tipos = [
        { idTipoEquipo: BASCULA.id, patrones: [], parametros: [MASA] },
        { idTipoEquipo: ID_TIPO, patrones: [], parametros: [] },
        { idTipoEquipo: VORTEX.id, patrones: [], parametros: [] },
        { idTipoEquipo: FONENDOSCOPIO.id, patrones: [], parametros: [] },
      ] as object[],
      equipos = { status: 200, cuerpo: null as object | null },
    } = {}): Promise<void> {
      fixture.detectChanges();
      await asentar(fixture);
      http.match(URL_ORDEN).forEach((p) => p.flush(laOrden));
      http.match(URL_PATRONES_DE_LA_ORDEN).forEach((p) => p.flush(tipos));
      http.match(URL_TIPOS).forEach((p) => p.flush([...TIPOS, BASCULA, VORTEX, FONENDOSCOPIO]));
      http.match(URL_PATRONES).forEach((p) => p.flush([...PATRONES, PESA_CON_U]));
      await asentar(fixture);
      http
        .match(URL_CATALOGO_DEL_TIPO)
        .forEach((p) => p.flush([{ idVerificacion: 'v1', patrones: [ID_PATRON] }]));
      http
        .match((r) => r.url === URL_RESUMEN_DE_EQUIPOS)
        .forEach((p) =>
          equipos.status === 200
            ? p.flush(
                equipos.cuerpo ?? {
                  filas: [
                    {
                      id: '1d560d2c-0000',
                      idTipoEquipo: BASCULA.id,
                      marca: 'Kern',
                      modelo: 'EOB 150K',
                      serie: 'B-0042',
                    },
                    { id: 'c41d5400-0000', idTipoEquipo: ID_TIPO, marca: 'Riester', serie: 'R-7' },
                  ],
                },
              )
            : p.flush({ code: 'ERR', message: 'x' }, { status: 500, statusText: 'Error' }),
        );
      await asentar(fixture);
    }

    /** La explicación de una calibración, con las clases que tenga. */
    const explicacionDeCalibracion = () =>
      [...raiz().querySelectorAll('p')].find((p) =>
        p.textContent?.includes('Con qué patrones va el ingeniero a esta visita'),
      )!;

    it('como página, la explicación conserva su ancho y su margen (2026-12-14)', async () => {
      await abrirCalibracion();

      expect([...explicacionDeCalibracion().classList].sort()).toEqual(
        ['max-w-[820px]', 'mt-1.5', 'text-neutral-700'].sort(),
      );
    });

    it('en la ventana, la explicación conserva su ancho y pierde el margen (2026-12-14)', async () => {
      fixture.componentRef.setInput('enVentana', true);
      await abrirCalibracion();

      expect([...explicacionDeCalibracion().classList].sort()).toEqual(
        ['max-w-[820px]', 'text-neutral-700'].sort(),
      );
    });

    it('explica la calibración y da a un tipo con plantilla su propio bloque, con su equipo y sus parámetros', async () => {
      await abrirCalibracion();

      expect(raiz().querySelector('[data-subtitulo]')?.textContent?.trim()).toBe(
        'Calibración · Hospital Central · Sede Norte · 15 oct 2026',
      );
      expect(texto()).toContain(
        'Con qué patrones va el ingeniero a esta visita, por tipo de equipo.',
      );
      expect(texto()).not.toContain('Cada reporte de ese tipo los recibe en las verificaciones');

      // La báscula no tiene ninguna verificación: pide patrones porque se calibra.
      const bloque = bloqueCalibrado()!;
      expect(bloque.getAttribute('data-tipo')).toBe(BASCULA.id);
      expect(
        bloque.querySelector('[data-cabecera]')?.textContent?.replace(/\s+/g, ' ').trim(),
      ).toBe('1D560D · Kern EOB 150K · Serie B-0042');
      expect(bloque.querySelector('label[data-patron="pat-kg"]')?.textContent).toContain(
        'Masa · U 0,00017 kg (k = 2)',
      );
      expect(bloque.querySelector('[data-parametro="par-masa"]')?.textContent).toContain(
        'Sin patrón elegido',
      );
    });

    it('un tipo sin plantilla sigue con el bloque de hoy, precedido del aviso', async () => {
      await abrirCalibracion();

      const sinPlantilla = raiz().querySelector('[data-sin-plantilla]')!;
      expect(sinPlantilla.textContent).toContain('Tensiómetro');
      expect(sinPlantilla.textContent?.replace(/\s+/g, ' ')).toContain(
        'Este tipo no tiene calibración: sus reportes siguen la verificación metrológica.',
      );
      expect(sinPlantilla.querySelector(`li[data-patron="${ID_PATRON}"]`)).not.toBeNull();
    });

    it('nombra al final los tipos que ni se calibran ni se verifican, y sin ninguno no dice nada', async () => {
      await abrirCalibracion();

      expect(raiz().querySelector('[data-sin-bloque]')?.textContent?.trim()).toBe(
        'No se calibran ni se verifican: Agitador vórtex, Fonendoscopio.',
      );
    });

    it('sin tipos que no pidan patrones no hay línea final', async () => {
      await abrirCalibracion({
        tipos: [{ idTipoEquipo: BASCULA.id, patrones: [], parametros: [MASA] }],
      });

      expect(bloqueCalibrado()).not.toBeNull();
      expect(raiz().querySelector('[data-sin-bloque]')).toBeNull();
    });

    it('si el resumen de los equipos falla, el bloque sale sin su cabecera y sin error', async () => {
      await abrirCalibracion({ equipos: { status: 500, cuerpo: null } });

      expect(bloqueCalibrado()).not.toBeNull();
      expect(bloqueCalibrado()!.querySelector('[data-cabecera]')).toBeNull();
      expect(raiz().querySelector('[role=alert]')).toBeNull();
    });

    it('si el resumen de los equipos no trae ninguno del tipo, su cabecera sale sin equipo y sin error', async () => {
      await abrirCalibracion({
        equipos: {
          status: 200,
          cuerpo: { filas: [{ id: 'c41d5400-0000', idTipoEquipo: ID_TIPO, marca: 'Riester' }] },
        },
      });

      expect(bloqueCalibrado()).not.toBeNull();
      expect(bloqueCalibrado()!.querySelector('[data-cabecera]')).toBeNull();
      expect(raiz().querySelector('[role=alert]')).toBeNull();
    });

    it('con varios equipos del tipo, la cabecera dice cuántos', async () => {
      await abrirCalibracion({
        equipos: {
          status: 200,
          cuerpo: {
            filas: [
              { id: '1d560d2c-0000', idTipoEquipo: BASCULA.id, marca: 'Kern' },
              { id: '2e670e3d-0000', idTipoEquipo: BASCULA.id, marca: 'Kern' },
            ],
          },
        },
      });

      expect(
        bloqueCalibrado()!
          .querySelector('[data-cabecera]')
          ?.textContent?.replace(/\s+/g, ' ')
          .trim(),
      ).toBe('2 equipos en la orden');
    });

    it('si ningún tipo tiene bloque, no dice lo de la verificación y nombra los tipos al final', async () => {
      await abrirCalibracion({
        // Llegan en desorden: la línea los nombra por nombre.
        tipos: [
          { idTipoEquipo: FONENDOSCOPIO.id, patrones: [], parametros: [] },
          { idTipoEquipo: VORTEX.id, patrones: [], parametros: [] },
        ],
      });

      expect(bloqueCalibrado()).toBeNull();
      expect(raiz().querySelector('[data-sin-verificables]')).toBeNull();
      expect(texto()).not.toContain('La orden no tiene equipos todavía');
      expect(raiz().querySelector('[data-sin-bloque]')?.textContent?.trim()).toBe(
        'No se calibran ni se verifican: Agitador vórtex, Fonendoscopio.',
      );
    });

    it('anulada, se ve sin poder cambiarse', async () => {
      await abrirCalibracion({
        laOrden: { ...CALIBRACION, estadoActivo: false },
        tipos: [{ idTipoEquipo: BASCULA.id, patrones: [PESA_CON_U.id], parametros: [MASA] }],
      });

      expect(raiz().querySelector('[data-no-editable]')).not.toBeNull();
      expect(
        bloqueCalibrado()!.querySelector<HTMLInputElement>('label[data-patron="pat-kg"] input')!
          .disabled,
      ).toBe(true);
      expect(guardar()).toBeUndefined();
    });

    it('un tipo sin plantilla ni verificaciones pero con patrones elegidos sale en el bloque de hoy, para quitarlos', async () => {
      await abrirCalibracion({
        // Llegan con la báscula primero: los bloques van por nombre del tipo.
        tipos: [
          { idTipoEquipo: BASCULA.id, patrones: [], parametros: [MASA] },
          { idTipoEquipo: VORTEX.id, patrones: [ID_PATRON], parametros: [] },
        ],
      });
      http
        .match(`${URL_TIPOS}/${VORTEX.id}/reference-standards`)
        .forEach((p) => p.flush([{ idVerificacion: 'v1', patrones: [ID_PATRON] }]));
      await asentar(fixture);

      const sinPlantilla = raiz().querySelector('[data-sin-plantilla]')!;
      expect(sinPlantilla.textContent).toContain('Agitador vórtex');
      expect(raiz().querySelector('[data-sin-bloque]')).toBeNull();
      expect(
        sinPlantilla.compareDocumentPosition(bloqueCalibrado()!) & Node.DOCUMENT_POSITION_FOLLOWING,
      ).toBeTruthy();
    });

    it('guardar en el bloque de un tipo que se calibra va a la ruta de ese tipo', async () => {
      await abrirCalibracion({
        tipos: [{ idTipoEquipo: BASCULA.id, patrones: [], parametros: [MASA] }],
      });

      bloqueCalibrado()!
        .querySelector<HTMLInputElement>('label[data-patron="pat-kg"] input')!
        .click();
      await asentar(fixture);
      [...bloqueCalibrado()!.querySelectorAll('button')]
        .find((b) => b.textContent?.includes('Guardar'))!
        .click();
      await asentar(fixture);

      const peticion = http.expectOne(
        `${URL_ORDEN}/equipment-types/${BASCULA.id}/reference-standards`,
      );
      expect(peticion.request.body).toEqual({ patrones: ['pat-kg'] });
      peticion.flush({ idTipoEquipo: BASCULA.id, patrones: ['pat-kg'], parametros: [MASA] });
      await asentar(fixture);
      http
        .match(URL_PATRONES_DE_LA_ORDEN)
        .forEach((p) =>
          p.flush([{ idTipoEquipo: BASCULA.id, patrones: ['pat-kg'], parametros: [MASA] }]),
        );
      http.match(URL_ORDEN).forEach((p) => p.flush(CALIBRACION));
      await asentar(fixture);

      expect(
        bloqueCalibrado()!.querySelector('[data-parametro="par-masa"]')?.textContent,
      ).toContain('Juego de pesas de 10 kg');
    });

    it('ejecutada, se ve sin poder cambiarse', async () => {
      await abrirCalibracion({
        laOrden: { ...CALIBRACION, estadoEjecucion: 'EJECUTADA' },
        tipos: [{ idTipoEquipo: BASCULA.id, patrones: [PESA_CON_U.id], parametros: [MASA] }],
      });

      expect(raiz().querySelector('[data-no-editable]')).not.toBeNull();
      const casillaCalibrada = bloqueCalibrado()!.querySelector<HTMLInputElement>(
        'label[data-patron="pat-kg"] input',
      )!;
      expect(casillaCalibrada.checked).toBe(true);
      expect(casillaCalibrada.disabled).toBe(true);
      expect(guardar()).toBeUndefined();
    });
  });
});

/**
 * La ventana de la ficha no sustituye a la página (2026-12-14, D3): sigue en su ruta, para un enlace
 * guardado, con la misma guarda.
 */
describe('La página suelta de los patrones de la orden', () => {
  it('sigue en /ordenes/:id/patrones para un enlace guardado', async () => {
    const ruta = routes
      .find((r) => r.path === '')
      ?.children?.find((r) => r.path === 'ordenes/:id/patrones');

    expect(ruta).toBeDefined();
    expect(ruta!.canActivate?.length).toBe(1);
    expect(await ruta!.loadComponent!()).toBe(PatronesDeLaOrden);
  });
});

import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { asentar } from '../../../../testing/pantalla';
import { ID_ORDEN, URL_ORDENES } from '../../../../testing/ordenes';
import { HOY } from '../../../core/fechas';
import { Patron } from '../../../core/api/tipos';
import { ParametroDeLaOrden, PatronesDeUnTipoCalibrado } from './patrones-de-un-tipo-calibrado';

const ID_TIPO = 'tipo-th';
const URL_ASIGNAR = `${URL_ORDENES}/${ID_ORDEN}/equipment-types/${ID_TIPO}/reference-standards`;

/** El termohigrómetro de la maqueta: temperatura en °C y humedad en %HR. */
const TEMPERATURA: ParametroDeLaOrden = {
  idParametro: 'par-t',
  nombre: 'Temperatura',
  idUnidad: 'u-c',
  unidad: '°C',
  admitidos: ['pat-sdl200', 'pat-ta218b', 'pat-ea25', 'pat-hoy'],
};
const HUMEDAD: ParametroDeLaOrden = {
  idParametro: 'par-h',
  nombre: 'Humedad relativa',
  idUnidad: 'u-hr',
  unidad: '%HR',
  admitidos: ['pat-ta218b', 'pat-ea25'],
};

/** Hoy es el 14 de diciembre de 2026 en todas las pruebas. */
const PATRONES: Patron[] = [
  {
    id: 'pat-sdl200',
    nombre: 'TERMOMETRO DIGITAL CUATRO CANALES',
    marca: 'EXTECH',
    modelo: 'SDL200',
    serie: 'T-4C-0107',
    codigoInterno: '0107',
    certificado: 'CAL-2026-107',
    vencimientoCertificado: '2027-08-03',
    estadoActivo: true,
    incertidumbres: [{ idUnidad: 'u-c', incertidumbre: 0.3 }],
  },
  {
    // Vigente, con U en °C y sin U en %HR: llega a la temperatura y no a la humedad.
    id: 'pat-ta218b',
    nombre: 'TERMOHIGROMETRO',
    marca: 'Acme',
    modelo: 'TH-2',
    serie: 'TH2-0011',
    certificado: 'CAL-2026-011',
    vencimientoCertificado: '2027-11-10',
    estadoActivo: true,
    incertidumbres: [{ idUnidad: 'u-c', incertidumbre: 0.25, factorCobertura: 2.1 }],
  },
  {
    id: 'pat-ea25',
    nombre: 'TERMOHIGROMETRO DIGITAL CON SONDA',
    marca: 'EXTECH',
    serie: 'TS-0099',
    certificado: 'CAL-2024-099',
    vencimientoCertificado: '2025-02-01',
    estadoActivo: true,
    incertidumbres: [],
  },
  {
    // Vence exactamente hoy: sigue vigente. Sin U en °C: se marca, y no llega.
    id: 'pat-hoy',
    nombre: 'ANEMOMETRO',
    serie: 'A-1',
    vencimientoCertificado: '2026-12-14',
    estadoActivo: true,
    incertidumbres: [{ idUnidad: 'u-hr', incertidumbre: 1.5 }],
  },
  {
    // Lo admite el catálogo para verificar el tipo, y ningún parámetro: no se ofrece.
    id: 'pat-solo-verificacion',
    nombre: 'BAROMETRO',
    vencimientoCertificado: '2027-01-01',
    estadoActivo: true,
  },
];

/**
 * Los patrones de un tipo que se calibra en la orden (maqueta «Orden», aprobada el 2026-12-14): se eligen
 * por tipo, y se ve con lo marcado en pantalla a qué parámetro llega cada uno.
 */
describe('Patrones de un tipo que se calibra en la orden', () => {
  let fixture: ComponentFixture<PatronesDeUnTipoCalibrado>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        provideRouter([]),
        { provide: HOY, useValue: () => new Date(2026, 11, 14) },
      ],
    });
    fixture = TestBed.createComponent(PatronesDeUnTipoCalibrado);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = (nodo: Element | null = raiz()) => (nodo?.textContent ?? '').replace(/\s+/g, ' ');
  const fila = (id: string) => raiz().querySelector<HTMLElement>(`label[data-patron="${id}"]`)!;
  const casilla = (id: string) => fila(id).querySelector<HTMLInputElement>('input')!;
  const nombres = () =>
    [...raiz().querySelectorAll('label[data-patron] b.block')].map((b) => b.textContent?.trim());
  const parametro = (id: string) => texto(raiz().querySelector(`[data-parametro="${id}"]`));
  const guardar = () =>
    [...raiz().querySelectorAll('button')].find((b) => b.textContent?.includes('Guard'));
  const estado = () => texto(raiz().querySelector('[role=status]')).trim();
  /** El botón no se desactiva —perdería el foco—: lo dice con aria-disabled. */
  const desactivado = () => guardar()!.getAttribute('aria-disabled') === 'true';

  async function abrir({
    guardados = [] as string[],
    parametros = [TEMPERATURA, HUMEDAD],
    equipos = [] as object[],
    editable = true,
    patrones = PATRONES,
  } = {}): Promise<void> {
    fixture.componentRef.setInput('idOrden', ID_ORDEN);
    fixture.componentRef.setInput('idTipo', ID_TIPO);
    fixture.componentRef.setInput('nombre', 'Termohigrómetro digital');
    fixture.componentRef.setInput('guardados', guardados);
    fixture.componentRef.setInput('parametros', parametros);
    fixture.componentRef.setInput('patrones', patrones);
    fixture.componentRef.setInput('equipos', equipos);
    fixture.componentRef.setInput('editable', editable);
    await asentar(fixture);
  }

  async function alternar(id: string): Promise<void> {
    casilla(id).click();
    await asentar(fixture);
  }

  it('ofrece los que admite algún parámetro, los marcables primero, y no uno admitido solo para verificar', async () => {
    await abrir();

    expect(nombres()).toEqual([
      'ANEMOMETRO',
      'TERMOHIGROMETRO',
      'TERMOMETRO DIGITAL CUATRO CANALES',
      'TERMOHIGROMETRO DIGITAL CON SONDA',
    ]);
    expect(texto(fila('pat-sdl200'))).toContain(
      'EXTECH · SDL200 · Serie T-4C-0107 · Código 0107 · Cert. CAL-2026-107 · vence 03 ago 2027',
    );
    expect(texto(fila('pat-ea25'))).toContain('venció el 01 feb 2025');
  });

  it('dice su U en cada parámetro que lo admite, con k = 2 si no la declara, y sin motivo si llega a uno', async () => {
    await abrir();

    const u = texto(fila('pat-ta218b').querySelector('[data-u]'));
    expect(u).toContain('Temperatura · U 0,25 °C (k = 2,1)');
    expect(u).toContain('Humedad relativa · sin U registrada para %HR');
    expect(fila('pat-ta218b').querySelector('[data-motivo]')).toBeNull();
    expect(texto(fila('pat-sdl200'))).toContain('Temperatura · U 0,3 °C (k = 2)');
    // La casilla se describe con su columna de U.
    const descrita = casilla('pat-ta218b').getAttribute('aria-describedby')!;
    expect(raiz().querySelector(`#${descrita}`)).toBe(fila('pat-ta218b').querySelector('[data-u]'));
  });

  it('el vencido se enseña y no se puede marcar; el que vence hoy sí', async () => {
    await abrir();

    expect(casilla('pat-ea25').disabled).toBe(true);
    expect(fila('pat-ea25').classList).toContain('border-dashed');
    expect(fila('pat-ea25').classList).toContain('cursor-not-allowed');
    expect(texto(fila('pat-ea25').querySelector('[data-motivo]'))).toContain('Certificado vencido');
    expect(casilla('pat-hoy').disabled).toBe(false);
  });

  it('uno vigente sin U en la unidad de sus parámetros se marca, con el aviso y el enlace para registrarla', async () => {
    await abrir();

    const motivo = fila('pat-hoy').querySelector('[data-motivo]')!;
    expect(texto(motivo)).toContain('No llega a los reportes: sin U registrada para °C');
    expect(motivo.querySelector('a')?.getAttribute('href')).toBe(
      '/catalogo/patrones/pat-hoy/incertidumbres',
    );

    await alternar('pat-hoy');
    expect(casilla('pat-hoy').checked).toBe(true);
    expect(fila('pat-hoy').classList).toContain('bg-ink');
  });

  it('el resumen de los parámetros responde a lo marcado, sin guardar', async () => {
    await abrir();

    expect(parametro('par-t')).toContain('Temperatura · °C');
    expect(parametro('par-t')).toContain('Sin patrón elegido');
    // Ningún candidato tiene U en %HR y está vigente: el reporte no podrá cerrarse.
    expect(parametro('par-h')).toContain(
      'Ningún patrón vigente y con U en %HR: el reporte no se podrá cerrar.',
    );

    await alternar('pat-sdl200');
    expect(parametro('par-t')).toContain('TERMOMETRO DIGITAL CUATRO CANALES');
    expect(parametro('par-t')).not.toContain('mayor U/k');

    await alternar('pat-ta218b');
    expect(parametro('par-t')).toContain(
      'TERMOHIGROMETRO, TERMOMETRO DIGITAL CUATRO CANALES. Con varios patrones, la incertidumbre del parámetro se calcula con el de mayor U/k.',
    );

    // Marcado sin U en °C no cuenta como llegado.
    await alternar('pat-sdl200');
    await alternar('pat-ta218b');
    await alternar('pat-hoy');
    expect(parametro('par-t')).toContain('Sin patrón elegido');
  });

  it('un elegido que ya no está en el catálogo o que ningún parámetro admite se ve marcado, y una vez quitado no vuelve', async () => {
    await abrir({ guardados: ['pat-borrado', 'pat-solo-verificacion'] });

    expect(casilla('pat-borrado').checked).toBe(true);
    expect(texto(fila('pat-borrado'))).toContain('Ya no está en el catálogo');
    expect(texto(fila('pat-solo-verificacion'))).toContain(
      'No llega a ningún parámetro de la calibración',
    );
    expect(casilla('pat-solo-verificacion').disabled).toBe(false);

    await alternar('pat-solo-verificacion');
    expect(casilla('pat-solo-verificacion').checked).toBe(false);
    expect(casilla('pat-solo-verificacion').disabled).toBe(true);
  });

  it('guarda la lista entera del tipo, rehace lo marcado con la respuesta y lo dice hasta tocar otra casilla', async () => {
    await abrir({ guardados: ['pat-sdl200'] });

    expect(desactivado()).toBe(true);
    // Sin cambios, pulsarlo no manda nada.
    guardar()!.click();
    await asentar(fixture);
    http.expectNone(URL_ASIGNAR);

    await alternar('pat-ta218b');
    expect(desactivado()).toBe(false);
    expect(guardar()!.textContent?.trim()).toBe('Guardar los patrones');
    guardar()!.focus();
    guardar()!.click();
    await asentar(fixture);

    expect(guardar()!.textContent?.trim()).toBe('Guardando…');
    expect(desactivado()).toBe(true);
    // Mientras va, no se manda otra vez.
    guardar()!.click();
    await asentar(fixture);
    const peticion = http.expectOne(URL_ASIGNAR);
    expect(peticion.request.method).toBe('PATCH');
    expect(peticion.request.body).toEqual({ patrones: ['pat-sdl200', 'pat-ta218b'] });
    // El servidor manda lo que fijó: es lo que queda marcado.
    peticion.flush({ idTipoEquipo: ID_TIPO, patrones: ['pat-ta218b'] });
    await asentar(fixture);

    expect(estado()).toBe(
      'Guardado. Los añadidos ya llegaron a los parámetros de los reportes abiertos.',
    );
    expect(raiz().querySelector('[data-estado]')!.classList).toContain('mt-1.5');
    expect(casilla('pat-sdl200').checked).toBe(false);
    expect(casilla('pat-ta218b').checked).toBe(true);
    expect(desactivado()).toBe(true);
    // aria-disabled y no disabled: el botón conserva el foco tras guardar (WCAG 2.4.3).
    expect(guardar()!.disabled).toBe(false);
    expect(document.activeElement).toBe(guardar());

    await alternar('pat-hoy');
    expect(estado()).toBe('');
    expect(raiz().querySelector('[data-estado]')!.classList).not.toContain('mt-1.5');
  });

  it('si el servidor cambia lo guardado y no hay nada sin guardar, lo marcado lo sigue', async () => {
    await abrir({ guardados: [] });

    fixture.componentRef.setInput('guardados', ['pat-sdl200']);
    await asentar(fixture);

    expect(casilla('pat-sdl200').checked).toBe(true);
    expect(desactivado()).toBe(true);
  });

  it('si el servidor cambia lo guardado, no pisa lo marcado sin guardar', async () => {
    await abrir({ guardados: [] });
    await alternar('pat-ta218b');

    fixture.componentRef.setInput('guardados', ['pat-sdl200']);
    await asentar(fixture);

    expect(casilla('pat-ta218b').checked).toBe(true);
    expect(casilla('pat-sdl200').checked).toBe(false);
    expect(desactivado()).toBe(false);
  });

  it('la columna de U describe la casilla y no entra en su nombre', async () => {
    await abrir();

    const u = fila('pat-sdl200').querySelector('[data-u]')!;
    expect(u.getAttribute('aria-hidden')).toBe('true');
    expect(casilla('pat-sdl200').getAttribute('aria-describedby')).toBe(u.id);
  });

  it('si el servidor rechaza la lista, lo dice y conserva lo marcado', async () => {
    await abrir();

    await alternar('pat-sdl200');
    guardar()!.click();
    await asentar(fixture);
    http
      .expectOne(URL_ASIGNAR)
      .flush(
        { code: 'ERR_WORK_ORDER_003', message: 'x', details: [] },
        { status: 409, statusText: 'Conflict' },
      );
    await asentar(fixture);

    expect(raiz().querySelector('[role=alert]')).not.toBeNull();
    expect(estado()).toBe('');
    expect(casilla('pat-sdl200').checked).toBe(true);
  });

  it('en una orden ejecutada o anulada se ve sin poder cambiarse', async () => {
    await abrir({ guardados: ['pat-sdl200'], editable: false });

    expect(casilla('pat-sdl200').checked).toBe(true);
    expect(casilla('pat-sdl200').disabled).toBe(true);
    expect(casilla('pat-ta218b').disabled).toBe(true);
    expect(guardar()).toBeUndefined();
    expect(texto()).toContain('cada reporte abierto lo actualiza en su ventana de patrones');
  });

  it('la cabecera dice el equipo de la orden, o cuántos hay, y nada si no llegaron', async () => {
    await abrir({
      equipos: [
        {
          id: '1d560d2c-aaaa',
          marca: 'Kern',
          modelo: 'EOB 150K',
          serie: 'B-0042',
          idTipoEquipo: ID_TIPO,
        },
      ],
    });
    const cabecera = () => raiz().querySelector('[data-cabecera]');

    expect(texto(cabecera()).trim()).toBe('1D560D · Kern EOB 150K · Serie B-0042');
    expect(cabecera()!.querySelector('.text-accent-700')?.textContent).toBe('1D560D');

    fixture.componentRef.setInput('equipos', [{ id: 'e1' }, { id: 'e2' }, { id: 'e3' }]);
    await asentar(fixture);
    expect(texto(cabecera()).trim()).toBe('3 equipos en la orden');

    fixture.componentRef.setInput('equipos', []);
    await asentar(fixture);
    expect(cabecera()).toBeNull();
  });
  /**
   * Casos límite que añadió QA (2026-12-14): retirado, vencido ya elegido, varias unidades sin U, y el
   * resumen con un patrón que tiene U en un parámetro y no en el otro.
   */
  describe('casos límite', () => {
    /** Retirado, con U en °C y %HR y certificado vigente: lo único que le falta es estar activo. */
    const RETIRADO = {
      id: 'pat-retirado',
      nombre: 'HIGROMETRO RETIRADO',
      serie: 'R-1',
      vencimientoCertificado: '2027-05-01',
      estadoActivo: false,
      incertidumbres: [
        { idUnidad: 'u-c', incertidumbre: 0.2 },
        { idUnidad: 'u-hr', incertidumbre: 1.2 },
      ],
    } satisfies Patron;
    /** Retirado y además vencido: el motivo es el primero, «Retirado». */
    const RETIRADO_Y_VENCIDO = {
      id: 'pat-retirado-vencido',
      nombre: 'PSICROMETRO',
      vencimientoCertificado: '2024-01-01',
      estadoActivo: false,
      incertidumbres: [{ idUnidad: 'u-c', incertidumbre: 0.4 }],
    } satisfies Patron;
    /** Retirado y que ningún parámetro admite: el motivo es «No llega a ningún parámetro». */
    const RETIRADO_SIN_PARAMETRO = {
      id: 'pat-retirado-sin-parametro',
      nombre: 'BAROMETRO RETIRADO',
      vencimientoCertificado: '2027-05-01',
      estadoActivo: false,
    } satisfies Patron;
    /** Vigente, admitido en los dos parámetros, sin ninguna U. */
    const SIN_NINGUNA_U = {
      id: 'pat-sin-u',
      nombre: 'DATALOGGER',
      vencimientoCertificado: '2027-05-01',
      estadoActivo: true,
      incertidumbres: [],
    } satisfies Patron;
    const TODOS = [
      ...PATRONES,
      RETIRADO,
      RETIRADO_Y_VENCIDO,
      RETIRADO_SIN_PARAMETRO,
      SIN_NINGUNA_U,
    ];
    const CON_LOS_NUEVOS = [
      {
        ...TEMPERATURA,
        admitidos: [
          ...TEMPERATURA.admitidos!,
          RETIRADO.id,
          RETIRADO_Y_VENCIDO.id,
          SIN_NINGUNA_U.id,
        ],
      },
      { ...HUMEDAD, admitidos: [...HUMEDAD.admitidos!, RETIRADO.id, SIN_NINGUNA_U.id] },
    ];

    it('un retirado se enseña con su motivo y no se puede marcar', async () => {
      await abrir({ parametros: CON_LOS_NUEVOS, patrones: TODOS });

      expect(texto(fila(RETIRADO.id).querySelector('[data-motivo]')).trim()).toBe('Retirado');
      expect(casilla(RETIRADO.id).disabled).toBe(true);
      expect(fila(RETIRADO.id).classList).toContain('border-dashed');
      expect(fila(RETIRADO.id).classList).toContain('cursor-not-allowed');
      // Retirado va antes que vencido.
      expect(texto(fila(RETIRADO_Y_VENCIDO.id).querySelector('[data-motivo]')).trim()).toBe(
        'Retirado',
      );
      // Va con los que no se pueden marcar, al final.
      expect(nombres().indexOf('HIGROMETRO RETIRADO')).toBeGreaterThan(
        nombres().indexOf('TERMOMETRO DIGITAL CUATRO CANALES'),
      );
    });

    it('un retirado ya elegido se puede quitar, y una vez quitado no vuelve a marcarse', async () => {
      await abrir({ guardados: [RETIRADO.id], parametros: CON_LOS_NUEVOS, patrones: TODOS });

      expect(casilla(RETIRADO.id).checked).toBe(true);
      expect(casilla(RETIRADO.id).disabled).toBe(false);
      expect(texto(fila(RETIRADO.id))).toContain('Retirado');
      // Marcado y con U en las dos unidades, no llega a ninguna: el resumen no lo cuenta.
      expect(parametro('par-t')).not.toContain('HIGROMETRO RETIRADO');
      expect(parametro('par-t')).toContain('Sin patrón elegido');
      expect(parametro('par-h')).not.toContain('HIGROMETRO RETIRADO');

      await alternar(RETIRADO.id);
      expect(casilla(RETIRADO.id).checked).toBe(false);
      expect(casilla(RETIRADO.id).disabled).toBe(true);
      expect(desactivado()).toBe(false);
    });

    it('un vencido ya elegido se puede quitar, y una vez quitado no vuelve a marcarse', async () => {
      await abrir({ guardados: ['pat-ea25'] });

      expect(casilla('pat-ea25').checked).toBe(true);
      expect(casilla('pat-ea25').disabled).toBe(false);
      expect(texto(fila('pat-ea25'))).toContain('Certificado vencido');

      await alternar('pat-ea25');
      expect(casilla('pat-ea25').checked).toBe(false);
      expect(casilla('pat-ea25').disabled).toBe(true);
      expect(fila('pat-ea25').classList).toContain('border-dashed');
    });

    it('uno elegido que ya no está en el catálogo se puede quitar, y no vuelve', async () => {
      await abrir({ guardados: ['pat-borrado'] });

      expect(casilla('pat-borrado').disabled).toBe(false);
      await alternar('pat-borrado');
      expect(casilla('pat-borrado').checked).toBe(false);
      expect(casilla('pat-borrado').disabled).toBe(true);
    });

    it('uno elegido que ya no está en el catálogo aunque un parámetro aún lo admita no se vuelve a marcar', async () => {
      await abrir({
        guardados: ['pat-borrado'],
        parametros: [{ ...TEMPERATURA, admitidos: [...TEMPERATURA.admitidos!, 'pat-borrado'] }],
      });

      expect(texto(fila('pat-borrado').querySelector('[data-motivo]')).trim()).toBe(
        'Ya no está en el catálogo',
      );
      expect(casilla('pat-borrado').checked).toBe(true);
      await alternar('pat-borrado');
      expect(casilla('pat-borrado').disabled).toBe(true);
    });

    it('con dos equipos del tipo, la cabecera dice cuántos', async () => {
      await abrir({ equipos: [{ id: 'e1' }, { id: 'e2' }] });

      expect(texto(raiz().querySelector('[data-cabecera]')).trim()).toBe('2 equipos en la orden');
    });

    it('elegido, retirado y sin parámetro que lo admita: dice que no llega a ningún parámetro', async () => {
      await abrir({
        guardados: [RETIRADO_SIN_PARAMETRO.id],
        parametros: CON_LOS_NUEVOS,
        patrones: TODOS,
      });

      expect(texto(fila(RETIRADO_SIN_PARAMETRO.id).querySelector('[data-motivo]')).trim()).toBe(
        'No llega a ningún parámetro de la calibración',
      );
    });

    it('sin U en ninguna de sus dos unidades, el motivo las nombra a las dos', async () => {
      await abrir({ parametros: CON_LOS_NUEVOS, patrones: TODOS });

      const motivo = texto(fila(SIN_NINGUNA_U.id).querySelector('[data-motivo]'));
      expect(motivo).toContain('No llega a los reportes: sin U registrada para °C y %HR');
      expect(casilla(SIN_NINGUNA_U.id).disabled).toBe(false);
      const u = texto(fila(SIN_NINGUNA_U.id).querySelector('[data-u]'));
      expect(u).toContain('Temperatura · sin U registrada para °C');
      expect(u).toContain('Humedad relativa · sin U registrada para %HR');
    });

    it('con U en un parámetro y no en el otro, el resumen lo cuenta solo donde llega', async () => {
      await abrir();

      await alternar('pat-ta218b');
      expect(parametro('par-t')).toContain('TERMOHIGROMETRO');
      expect(parametro('par-t')).not.toContain('Sin patrón elegido');
      expect(parametro('par-h')).not.toContain('TERMOHIGROMETRO');
      expect(parametro('par-h')).toContain(
        'Ningún patrón vigente y con U en %HR: el reporte no se podrá cerrar.',
      );
      expect(
        raiz().querySelector('[data-parametro="par-h"] [data-no-se-podra-cerrar]'),
      ).not.toBeNull();
    });

    it('tras un fallo al guardar, lo marcado sigue ahí y se puede volver a intentar', async () => {
      await abrir({ guardados: ['pat-sdl200'] });

      await alternar('pat-sdl200');
      await alternar('pat-ta218b');
      guardar()!.click();
      await asentar(fixture);
      http
        .expectOne(URL_ASIGNAR)
        .flush({ code: 'ERR', message: 'x', details: [] }, { status: 500, statusText: 'Error' });
      await asentar(fixture);

      expect(raiz().querySelector('[role=alert]')).not.toBeNull();
      expect(casilla('pat-sdl200').checked).toBe(false);
      expect(casilla('pat-ta218b').checked).toBe(true);
      expect(parametro('par-t')).toContain('TERMOHIGROMETRO');
      expect(desactivado()).toBe(false);
    });

    it('marcar y volver a desmarcar no deja cambios por guardar', async () => {
      await abrir({ guardados: ['pat-sdl200'] });

      await alternar('pat-ta218b');
      expect(desactivado()).toBe(false);
      await alternar('pat-ta218b');
      expect(desactivado()).toBe(true);
    });

    it('en una orden que no se edita, un elegido que no se puede marcar tampoco se puede quitar', async () => {
      await abrir({ guardados: ['pat-ea25'], editable: false });

      expect(casilla('pat-ea25').checked).toBe(true);
      expect(casilla('pat-ea25').disabled).toBe(true);
    });
  });
});

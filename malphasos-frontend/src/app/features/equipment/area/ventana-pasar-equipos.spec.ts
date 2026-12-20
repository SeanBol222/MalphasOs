import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpRequest } from '@angular/common/http';
import { HttpTestingController } from '@angular/common/http/testing';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { EquipoApi } from '../equipo-api';
import { instalarAlmacenamiento } from '../../../../testing/almacenamiento';
import {
  asentar,
  elegirEnBuscador,
  escribirEnBuscador,
  sugerenciasDe,
} from '../../../../testing/pantalla';
import {
  botonDe,
  esperarPieAlFondo,
  esperarPieDeTinta,
  pieDeTinta,
} from '../../../../testing/pie-de-ventana';
import { frasesDelResultado, ResultadoDePasar, VentanaPasarEquipos } from './ventana-pasar-equipos';

const API = 'http://localhost:8081/v1/api';
const URL_TRASLADO = `${API}/client-equipments/service-area/a2`;

// Datos inventados, como los de la maqueta.
const AREA = { id: 'a1', nombre: 'Urgencias', idSede: 's1', estadoActivo: true };
const SEDE = { id: 's1', nombre: 'Sede principal', idCliente: 'c1', estadoActivo: true };
const CLIENTE = { id: 'c1', razonSocial: 'Clínica de ejemplo S.A.S.', estadoActivo: true };
const SEDES = [
  {
    id: 's1',
    nombre: 'Sede principal',
    idCliente: 'c1',
    abierta: true,
    areas: [
      { id: 'a1', nombre: 'Urgencias', abierta: true },
      { id: 'a2', nombre: 'Consulta externa', abierta: true },
      { id: 'a3', nombre: 'Rayos X', abierta: false },
    ],
  },
  {
    id: 's2',
    nombre: 'Sede norte',
    idCliente: 'c1',
    abierta: true,
    areas: [{ id: 'a4', nombre: 'Laboratorio', abierta: true }],
  },
  {
    id: 's3',
    nombre: 'Sede vieja',
    idCliente: 'c1',
    abierta: false,
    areas: [{ id: 'a5', nombre: 'Bodega', abierta: true }],
  },
];
const EQUIPOS = [
  { id: 'e1aaaa-1', codigoInterno: 'A1B2C3', serie: 'SN-0001', estadoActivo: true },
  { id: 'e2bbbb-2', codigoInterno: 'D4E5F6', serie: 'SN-0002', estadoActivo: true },
  { id: 'e3cccc-3', codigoInterno: '0A9B8C', serie: 'P:0A9B8C', estadoActivo: true },
  { id: 'e4dddd-4', codigoInterno: '7D6E5F', serie: 'SN-0004', estadoActivo: false },
];
const NOMBRES = {
  filas: [
    { id: 'e1aaaa-1', tipoEquipo: 'Desfibrilador', marca: 'Marca A', modelo: 'Modelo 000' },
    { id: 'e2bbbb-2', tipoEquipo: 'Monitor de signos vitales', marca: 'Marca B', modelo: 'M100' },
    { id: 'e3cccc-3', tipoEquipo: 'Bomba de infusión', marca: 'Marca C', modelo: 'M200' },
  ],
  pagina: 0,
  tamano: 3,
  total: 3,
};

/** «Pasar equipos a otra área» (2026-12-18, cambio 16, maquetas «Area-Pasar» y «Area-Pasar-Movil»). */
describe('Ventana de pasar equipos a otra área', () => {
  let fixture: ComponentFixture<VentanaPasarEquipos>;
  let http: HttpTestingController;
  let desinstalarAlmacenamiento: () => void;
  let cerrada: number;
  let resultados: ResultadoDePasar[];

  beforeEach(() => {
    desinstalarAlmacenamiento = instalarAlmacenamiento();
    TestBed.configureTestingModule({ providers: proveerApiSimulado() });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(VentanaPasarEquipos);
    fixture.componentRef.setInput('idArea', 'a1');
    cerrada = 0;
    resultados = [];
    fixture.componentInstance.cerrar.subscribe(() => (cerrada += 1));
    fixture.componentInstance.pasados.subscribe((r) => resultados.push(r));
  });

  afterEach(() => {
    try {
      http.verify();
    } finally {
      desinstalarAlmacenamiento();
    }
  });

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = (el: Element | null) => el?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  const fila = (id: string) => raiz().querySelector<HTMLElement>(`[data-equipo="${id}"]`)!;
  const pasarBoton = () => pieDeTinta(raiz(), botonPasar()).querySelector('.boton-fuerte')!;
  const botonPasar = () => texto(raiz().querySelector('.pie-de-ventana .boton-fuerte'));

  /** Responde a la primera petición que case y deja asentar. */
  async function responder(casa: (p: HttpRequest<unknown>) => boolean, cuerpo: unknown) {
    for (let vuelta = 0; vuelta < 20; vuelta += 1) {
      fixture.detectChanges();
      const pendientes = http.match(casa);
      if (pendientes.length) {
        pendientes.forEach((p) => p.flush(cuerpo as object));
        await asentar(fixture);

        return;
      }
      await new Promise((seguir) => setTimeout(seguir, 0));
    }
    throw new Error('La ventana no pidió lo esperado');
  }

  async function abrir(equipos: object[] = EQUIPOS, nombres: object = NOMBRES): Promise<void> {
    fixture.detectChanges();
    await responder((p) => p.url === `${API}/service-areas/a1`, AREA);
    await responder((p) => p.url === `${API}/service-areas/a1/equipments`, equipos);
    await responder((p) => p.url === `${API}/headquarters/s1`, SEDE);
    await responder((p) => p.url === `${API}/clients/c1`, CLIENTE);
    await responder(
      (p) => p.url === `${API}/headquarters/summary` && p.params.get('idCliente') === 'c1',
      SEDES,
    );
    await responder(
      (p) =>
        p.url === `${API}/client-equipments/overview` &&
        (equipos !== EQUIPOS || p.params.get('ids') === 'e1aaaa-1,e2bbbb-2,e3cccc-3'),
      nombres,
    );
  }

  /**
   * Lo que se vuelve a pedir tras el traslado, que caduca la sede, sus áreas y los equipos: cada petición con
   * la forma de su respuesta, no un comodín.
   */
  async function atenderRecargas(
    equipos: object[] = EQUIPOS,
    sedes: object[] = SEDES,
  ): Promise<void> {
    for (let vuelta = 0; vuelta < 3; vuelta += 1) {
      await asentar(fixture);
      for (const peticion of http.match(() => true)) {
        const { url } = peticion.request;
        if (url === `${API}/service-areas/a1`) {
          peticion.flush(AREA);
        } else if (url === `${API}/service-areas/a1/equipments`) {
          peticion.flush(equipos);
        } else if (url === `${API}/headquarters/s1`) {
          peticion.flush(SEDE);
        } else if (url === `${API}/clients/c1`) {
          peticion.flush(CLIENTE);
        } else if (url === `${API}/headquarters/summary`) {
          peticion.flush(sedes);
        } else if (url === `${API}/client-equipments/overview`) {
          peticion.flush(NOMBRES);
        } else {
          throw new Error(`Petición inesperada: ${peticion.request.method} ${url}`);
        }
      }
    }
    await asentar(fixture);
  }

  async function elegirDestino(): Promise<void> {
    await elegirEnBuscador(fixture, 'areaDestino', 'Consulta externa');
    await asentar(fixture);
  }

  async function enviar(): Promise<void> {
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await asentar(fixture);
  }

  it('dice de qué área y sede salen, y trae elegidos todos los activos: los de baja no salen', async () => {
    await abrir();

    expect(texto(raiz().querySelector('[data-de-donde]'))).toBe('Urgencias · Sede principal');
    expect(texto(raiz().querySelector('[data-cuenta]'))).toBe('3 de 3 elegidos');
    expect(raiz().querySelectorAll('[data-equipo]')).toHaveLength(3);
    expect(fila('e4dddd-4')).toBeNull();
    for (const id of ['e1aaaa-1', 'e2bbbb-2', 'e3cccc-3']) {
      expect(fila(id).querySelector<HTMLInputElement>('input[type="checkbox"]')!.checked).toBe(
        true,
      );
      expect(fila(id).querySelector('[data-cuadro]')!.classList).toContain('bg-ink');
    }
  });

  it('cada fila dice el UID en rojo, el tipo, la marca y el modelo y la serie', async () => {
    await abrir();

    const uid = fila('e1aaaa-1').querySelector('[data-uid]')!;
    expect(texto(uid)).toBe('A1B2C3');
    expect(uid.classList).toContain('text-accent-700');
    expect(texto(fila('e1aaaa-1'))).toContain('Desfibrilador');
    expect(texto(fila('e1aaaa-1'))).toContain('Marca A · Modelo 000');
    expect(texto(fila('e1aaaa-1'))).toContain('SN-0001');
    // Un cuadro y no un chulo.
    expect(fila('e1aaaa-1').querySelector('svg')).toBeNull();
    // La casilla oculta se ancla a su fila: al enfocarla, la lista la trae a la vista (2026-12-18).
    expect(fila('e1aaaa-1').classList).toContain('relative');
    expect(fila('e1aaaa-1').querySelector('input')!.classList).toContain('sr-only');
  });

  it('una fila se quita y se vuelve a poner, y la cuenta y el botón lo siguen', async () => {
    await abrir();
    fila('e2bbbb-2').querySelector<HTMLInputElement>('input')!.click();
    fixture.detectChanges();

    expect(texto(raiz().querySelector('[data-cuenta]'))).toBe('2 de 3 elegidos');
    expect(fila('e2bbbb-2').querySelector('[data-cuadro]')!.classList).toContain('bg-white');
    expect(fila('e2bbbb-2').classList).toContain('bg-neutral-100');
    expect(botonPasar()).toBe('Pasar 2 equipos');

    botonDe(raiz(), 'Quitar todos').click();
    fixture.detectChanges();
    expect(texto(raiz().querySelector('[data-cuenta]'))).toBe('0 de 3 elegidos');
    expect(botonPasar()).toBe('Pasar equipos');
    expect(pasarBoton().getAttribute('aria-disabled')).toBe('true');

    botonDe(raiz(), 'Elegir todos').click();
    fixture.detectChanges();
    expect(texto(raiz().querySelector('[data-cuenta]'))).toBe('3 de 3 elegidos');
  });

  it('el destino viene con la sede de origen y ofrece sus áreas abiertas, sin la de origen', async () => {
    await abrir();

    expect(raiz().querySelector<HTMLInputElement>('#sedeDestino')!.value).toBe('Sede principal');
    await escribirEnBuscador(fixture, 'areaDestino', '');
    expect(sugerenciasDe(fixture, 'areaDestino')).toEqual(['Consulta externa']);
  });

  it('solo ofrece sedes abiertas del cliente, y otra sede trae sus áreas y borra el área elegida', async () => {
    await abrir();
    await elegirDestino();
    await escribirEnBuscador(fixture, 'sedeDestino', '');
    expect(sugerenciasDe(fixture, 'sedeDestino')).toEqual(['Sede principal', 'Sede norte']);

    await elegirEnBuscador(fixture, 'sedeDestino', 'Sede norte');
    await asentar(fixture);

    expect(raiz().querySelector<HTMLInputElement>('#areaDestino')!.value).toBe('');
    await escribirEnBuscador(fixture, 'areaDestino', '');
    expect(sugerenciasDe(fixture, 'areaDestino')).toEqual(['Laboratorio']);
  });

  it('el botón se apaga sin destino y con cero elegidos, y apagado no manda nada', async () => {
    await abrir();

    expect(pasarBoton().getAttribute('aria-disabled')).toBe('true');
    await enviar();
    http.expectNone({ method: 'PATCH', url: URL_TRASLADO });

    await elegirDestino();
    expect(pasarBoton().hasAttribute('aria-disabled')).toBe(false);

    botonDe(raiz(), 'Quitar todos').click();
    fixture.detectChanges();
    expect(pasarBoton().getAttribute('aria-disabled')).toBe('true');
    await enviar();
    http.expectNone({ method: 'PATCH', url: URL_TRASLADO });
  });

  it('pasa los elegidos, en el orden de la lista, y dice cuántos pasaron, cuántos quedan y cuáles no', async () => {
    await abrir();
    fila('e2bbbb-2').querySelector<HTMLInputElement>('input')!.click();
    fixture.detectChanges();
    await elegirDestino();
    await enviar();

    const peticion = http.expectOne({ method: 'PATCH', url: URL_TRASLADO });
    expect(peticion.request.body).toEqual({ idsEquipos: ['e1aaaa-1', 'e3cccc-3'] });
    peticion.flush({
      trasladados: ['e1aaaa-1'],
      rechazados: [
        { idEquipo: 'e3cccc-3', codigo: 'ERR_EQUIPMENT_021', mensaje: 'In an open order' },
      ],
    });
    await atenderRecargas();

    expect(resultados).toEqual([
      {
        origen: 'Urgencias',
        destino: 'Consulta externa',
        pasaron: 1,
        quedan: 2,
        origenAbierta: true,
        rechazados: [
          { uid: '0A9B8C', nombre: 'Bomba de infusión', motivo: 'está en una orden sin ejecutar' },
        ],
        noEnviados: 0,
        sinConfirmar: 0,
        fallo: '',
      },
    ]);
  });

  it('traduce el porqué de cada rechazo por su código, no por el mensaje en inglés', async () => {
    await abrir();
    await elegirDestino();
    await enviar();
    http.expectOne({ method: 'PATCH', url: URL_TRASLADO }).flush({
      trasladados: [],
      rechazados: [
        { idEquipo: 'e1aaaa-1', codigo: 'ERR_EQUIPMENT_006', mensaje: 'Not found' },
        { idEquipo: 'e2bbbb-2', codigo: 'ERR_EQUIPMENT_010', mensaje: 'Other client' },
      ],
    });
    await atenderRecargas();

    expect(resultados[0].rechazados.map((r) => r.motivo)).toEqual([
      'ya no existe',
      'es de otro cliente',
    ]);
    expect(resultados[0].pasaron).toBe(0);
    expect(resultados[0].quedan).toBe(3);
  });

  it('si el destino se cerró entre tanto no pasó ninguno: lo dice encima del pie y sigue abierta', async () => {
    await abrir();
    await elegirDestino();
    await enviar();
    http
      .expectOne({ method: 'PATCH', url: URL_TRASLADO })
      .flush({ code: 'ERR_EQUIPMENT_007' }, { status: 400, statusText: 'Bad Request' });
    // El resumen refrescado ya no ofrece «Consulta externa»: se cerró entre tanto. Cada recarga, con su forma.
    await atenderRecargas(
      EQUIPOS,
      SEDES.map((sede) => ({
        ...sede,
        areas: sede.areas.map((area) => (area.id === 'a2' ? { ...area, abierta: false } : area)),
      })),
    );

    const aviso = raiz().querySelector<HTMLElement>('[role="alert"]')!;
    expect(texto(aviso)).toBe(
      'No pasó ningún equipo: el área de destino ya no está abierta. Elija otra.',
    );
    expect(aviso.nextElementSibling).toBe(raiz().querySelector('.pie-de-ventana'));
    expect(aviso.className.split(' ')).toEqual(
      expect.arrayContaining(['max-h-[35dvh]', 'overflow-y-auto', 'shrink-0']),
    );
    expect(resultados).toEqual([]);
    expect(cerrada).toBe(0);
  });

  it('si el área de destino ya no existe (404 ERR_EQUIPMENT_009), lo dice encima del pie y sigue abierta', async () => {
    await abrir();
    await elegirDestino();
    await enviar();
    http
      .expectOne({ method: 'PATCH', url: URL_TRASLADO })
      .flush({ code: 'ERR_EQUIPMENT_009' }, { status: 404, statusText: 'Not Found' });
    // El resumen refrescado ya no trae «Consulta externa».
    await atenderRecargas(
      EQUIPOS,
      SEDES.map((sede) => ({ ...sede, areas: sede.areas.filter((area) => area.id !== 'a2') })),
    );

    const aviso = raiz().querySelector<HTMLElement>('[role="alert"]')!;
    expect(texto(aviso)).toBe(
      'No pasó ningún equipo: el área de destino ya no existe. Elija otra.',
    );
    expect(aviso.nextElementSibling).toBe(raiz().querySelector('.pie-de-ventana'));
    expect(resultados).toEqual([]);
    expect(cerrada).toBe(0);
  });

  describe('Los elegidos siguen a la lista cuando se refresca (2026-12-18)', () => {
    async function refrescarLista(equipos: object[]): Promise<void> {
      void TestBed.inject(QueryClient).invalidateQueries({ queryKey: EquipoApi.CLAVE });
      await atenderRecargas(equipos);
    }

    it('un elegido que ya no está no cuenta en la cuenta, en el botón ni en lo que se manda', async () => {
      await abrir();
      await elegirDestino();
      await refrescarLista(EQUIPOS.filter((equipo) => equipo.id !== 'e2bbbb-2'));

      expect(texto(raiz().querySelector('[data-cuenta]'))).toBe('2 de 2 elegidos');
      expect(botonPasar()).toBe('Pasar 2 equipos');
      await enviar();
      const traslado = http.expectOne({ method: 'PATCH', url: URL_TRASLADO });
      expect(traslado.request.body).toEqual({ idsEquipos: ['e1aaaa-1', 'e3cccc-3'] });
      traslado.flush({ trasladados: ['e1aaaa-1', 'e3cccc-3'], rechazados: [] });
      await atenderRecargas();
      expect(resultados[0].pasaron).toBe(2);
    });

    it('si la lista se queda sin activos, el botón se apaga y nunca se manda una lista vacía', async () => {
      await abrir();
      await elegirDestino();
      await refrescarLista([EQUIPOS[3]]);

      expect(raiz().querySelector('[data-sin-equipos]')).not.toBeNull();
      expect(pasarBoton().getAttribute('aria-disabled')).toBe('true');
      expect(botonPasar()).toBe('Pasar equipos');
      await enviar();
      http.expectNone({ method: 'PATCH', url: URL_TRASLADO });
    });

    it('lo que queda se cuenta contra lo que había al mandar, aunque la lista se refresque entre tanto', async () => {
      await abrir();
      await elegirDestino();
      botonDe(raiz(), 'Quitar todos').click();
      fixture.detectChanges();
      fila('e1aaaa-1').querySelector<HTMLInputElement>('input')!.click();
      fixture.detectChanges();
      await enviar();
      const traslado = http.expectOne({ method: 'PATCH', url: URL_TRASLADO });
      // Mientras tanto la lista se refresca y ya no trae el que se está pasando ni otro.
      await refrescarLista([EQUIPOS[2]]);
      traslado.flush({ trasladados: ['e1aaaa-1'], rechazados: [] });
      await atenderRecargas();

      // Había 3 activos al mandar y pasó 1: quedan 2, no «1 − 1 = 0, ya se puede cerrar».
      expect(resultados[0].quedan).toBe(2);
    });

    it('un 400 ERR_EQUIPMENT_007 con el destino aún abierto no se explica como destino cerrado', async () => {
      await abrir();
      await elegirDestino();
      await enviar();
      http
        .expectOne({ method: 'PATCH', url: URL_TRASLADO })
        .flush({ code: 'ERR_EQUIPMENT_007' }, { status: 400, statusText: 'Bad Request' });
      // El resumen refrescado sigue ofreciendo «Consulta externa»: no se cerró.
      await atenderRecargas();

      expect(texto(raiz().querySelector('[role="alert"]'))).toBe(
        'No pasó ningún equipo: el servidor no aceptó la lista. Revise los equipos elegidos y vuelva a intentarlo.',
      );
    });
  });

  describe('Lo que no decidió el servidor no se da por hecho (2026-12-18)', () => {
    const NO_CONFIRMADO =
      'No se pudo confirmar si pasaron: se actualizó la lista; revísela antes de volver a intentarlo.';

    for (const [caso, cuerpo, opciones] of [
      ['sin red (estado 0)', new ProgressEvent('error'), { status: 0, statusText: '' }],
      ['con un 504 del proxy', null, { status: 504, statusText: 'Gateway Timeout' }],
    ] as const) {
      it(`si la primera tanda falla ${caso}, no dice que no pasó ninguno, y sigue abierta`, async () => {
        await abrir();
        await elegirDestino();
        await enviar();
        const traslado = http.expectOne({ method: 'PATCH', url: URL_TRASLADO });
        if (cuerpo instanceof ProgressEvent) {
          traslado.error(cuerpo, opciones);
        } else {
          traslado.flush(cuerpo, opciones);
        }
        await atenderRecargas();

        expect(texto(raiz().querySelector('[role="alert"]'))).toBe(NO_CONFIRMADO);
        expect(texto(raiz())).not.toContain('No pasó ningún equipo');
        expect(resultados).toEqual([]);
        expect(cerrada).toBe(0);
      });
    }

    it('con 501 elegidos y la segunda tanda sin red, esa tanda queda sin confirmar, no sin mandar', async () => {
      const muchos = Array.from({ length: 501 }, (_, i) => ({
        id: `m${String(i).padStart(4, '0')}`,
        codigoInterno: `M${String(i).padStart(5, '0')}`,
        serie: `SN-${i}`,
        estadoActivo: true,
      }));
      await abrir(muchos, { filas: [], pagina: 0, tamano: 0, total: 0 });
      expect(botonPasar()).toBe('Pasar 501 equipos');
      await elegirDestino();
      await enviar();

      const primera = http.expectOne({ method: 'PATCH', url: URL_TRASLADO });
      expect(primera.request.body.idsEquipos).toHaveLength(500);
      primera.flush({ trasladados: primera.request.body.idsEquipos, rechazados: [] });
      await asentar(fixture);
      const segunda = http.expectOne({ method: 'PATCH', url: URL_TRASLADO });
      expect(segunda.request.body.idsEquipos).toEqual(['m0500']);
      segunda.error(new ProgressEvent('error'), { status: 0, statusText: '' });
      await atenderRecargas(muchos);

      expect(resultados).toHaveLength(1);
      expect(resultados[0]).toMatchObject({ pasaron: 500, sinConfirmar: 1, noEnviados: 0 });
    });
  });

  it('el pie es de tinta: «Cancelar» claro y «Pasar N equipos» en rojo, cada uno con su icono', async () => {
    await abrir();

    esperarPieDeTinta(raiz(), {
      principal: 'Pasar 3 equipos',
      claros: ['Cancelar'],
      iconos: { Cancelar: 'x', 'Pasar 3 equipos': 'pasar' },
    });
    esperarPieAlFondo(pieDeTinta(raiz(), 'Pasar 3 equipos'));
    botonDe(raiz(), 'Cancelar').click();
    expect(cerrada).toBe(1);
  });

  it('Escape con la lista de un buscador abierta cierra la lista, no la ventana (2026-12-18)', async () => {
    await abrir();
    await escribirEnBuscador(fixture, 'areaDestino', '');
    const campo = raiz().querySelector<HTMLInputElement>('#areaDestino')!;
    expect(campo.getAttribute('aria-expanded')).toBe('true');

    campo.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    fixture.detectChanges();
    expect(cerrada).toBe(0);
    expect(campo.getAttribute('aria-expanded')).toBe('false');

    campo.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    expect(cerrada).toBe(1);
  });

  it('un solo equipo se dice en singular', async () => {
    await abrir();
    botonDe(raiz(), 'Quitar todos').click();
    fixture.detectChanges();
    fila('e1aaaa-1').querySelector<HTMLInputElement>('input')!.click();
    fixture.detectChanges();

    expect(botonPasar()).toBe('Pasar 1 equipo');
  });

  it('mientras pasa no se cierra ni manda dos veces', async () => {
    await abrir();
    await elegirDestino();
    await enviar();
    const traslado = http.expectOne({ method: 'PATCH', url: URL_TRASLADO });

    expect(botonPasar()).toBe('Pasando…');
    await enviar();
    // El segundo envío no salió: la única petición es la que ya está en vuelo.
    http.expectNone({ method: 'PATCH', url: URL_TRASLADO });
    raiz()
      .querySelector('[role="dialog"]')!
      .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    raiz().querySelector<HTMLElement>('[data-cerrar]')!.click();
    botonDe(raiz(), 'Cancelar').click();
    expect(cerrada).toBe(0);
    // «Cancelar» dice también que no sirve ahora, como la equis.
    expect(botonDe(raiz(), 'Cancelar').getAttribute('aria-disabled')).toBe('true');

    traslado.flush({ trasladados: ['e1aaaa-1', 'e2bbbb-2', 'e3cccc-3'], rechazados: [] });
    await atenderRecargas([]);
    expect(resultados).toHaveLength(1);
    expect(resultados[0].quedan).toBe(0);
  });

  it('si la lista de equipos no carga, lo dice y ofrece reintentar: no es «no tiene equipos»', async () => {
    fixture.detectChanges();
    await responder((p) => p.url === `${API}/service-areas/a1`, AREA);
    for (let vuelta = 0; vuelta < 20; vuelta += 1) {
      fixture.detectChanges();
      const lista = http.match(`${API}/service-areas/a1/equipments`);
      if (lista.length) {
        lista[0].flush(null, { status: 503, statusText: 'Service Unavailable' });
        break;
      }
      await asentar(fixture);
    }
    await responder((p) => p.url === `${API}/headquarters/s1`, SEDE);
    await responder((p) => p.url === `${API}/clients/c1`, CLIENTE);
    await responder((p) => p.url === `${API}/headquarters/summary`, SEDES);

    const aviso = raiz().querySelector('[data-sin-lista]')!;
    expect(aviso.getAttribute('role')).toBe('alert');
    expect(texto(aviso)).toContain('No se pudieron cargar los equipos del área.');
    // Y por qué, traducido: un 503 sin código es el mensaje de respaldo (QA, 2026-12-18).
    expect(texto(aviso)).toContain('No se pudo completar la operación. Intente de nuevo.');
    expect(raiz().querySelector('[data-sin-equipos]')).toBeNull();
    expect(pasarBoton().getAttribute('aria-disabled')).toBe('true');

    botonDe(aviso, 'Reintentar').click();
    await responder((p) => p.url === `${API}/service-areas/a1/equipments`, EQUIPOS);
    await responder((p) => p.url === `${API}/client-equipments/overview`, NOMBRES);

    expect(raiz().querySelector('[data-sin-lista]')).toBeNull();
    expect(texto(raiz().querySelector('[data-cuenta]'))).toBe('3 de 3 elegidos');
  });

  it('un área sin equipos activos lo dice, y no hay nada que pasar', async () => {
    fixture.detectChanges();
    await responder((p) => p.url === `${API}/service-areas/a1`, AREA);
    await responder((p) => p.url === `${API}/service-areas/a1/equipments`, [EQUIPOS[3]]);
    await responder((p) => p.url === `${API}/headquarters/s1`, SEDE);
    await responder((p) => p.url === `${API}/clients/c1`, CLIENTE);
    await responder((p) => p.url === `${API}/headquarters/summary`, SEDES);

    expect(raiz().querySelector('[data-sin-equipos]')).not.toBeNull();
    expect(pasarBoton().getAttribute('aria-disabled')).toBe('true');
  });

  describe('casos límite (QA, ronda completa 2)', () => {
    /** Como abrir(), con el área de origen y las sedes que se den. */
    async function abrirCon(area: object, sedes: object[]): Promise<void> {
      fixture.detectChanges();
      await responder((p) => p.url === `${API}/service-areas/a1`, area);
      await responder((p) => p.url === `${API}/service-areas/a1/equipments`, EQUIPOS);
      await responder((p) => p.url === `${API}/headquarters/s1`, SEDE);
      await responder((p) => p.url === `${API}/clients/c1`, CLIENTE);
      await responder((p) => p.url === `${API}/headquarters/summary`, sedes);
      await responder((p) => p.url === `${API}/client-equipments/overview`, NOMBRES);
    }
    const casilla = (id: string) => fila(id).querySelector<HTMLInputElement>('input')!;

    it('mientras pasa, la equis se apaga con aria-disabled', async () => {
      await abrir();
      expect(raiz().querySelector('[data-cerrar]')!.getAttribute('aria-disabled')).toBeNull();
      await elegirDestino();
      await enviar();

      expect(raiz().querySelector('[data-cerrar]')!.getAttribute('aria-disabled')).toBe('true');
      http
        .expectOne({ method: 'PATCH', url: URL_TRASLADO })
        .flush({ trasladados: ['e1aaaa-1', 'e2bbbb-2', 'e3cccc-3'], rechazados: [] });
      await atenderRecargas([]);
    });

    it('una sede sin otras áreas abiertas lo dice', async () => {
      const soloElOrigen = [
        { ...SEDES[0], areas: [SEDES[0].areas[0], SEDES[0].areas[2]] },
        SEDES[1],
      ];
      await abrirCon(AREA, soloElOrigen);

      expect(texto(raiz().querySelector('[data-sede-sin-areas]'))).toBe(
        'Esta sede no tiene otras áreas abiertas. Elija otra sede.',
      );
    });

    it('lo que se quitó de la lista no vuelve a marcarse cuando la lista se refresca', async () => {
      await abrir();
      casilla('e2bbbb-2').click();
      await asentar(fixture);
      expect(casilla('e2bbbb-2').checked).toBe(false);

      // La lista vuelve distinta (otro registró un equipo): con la misma, la caché ni avisaría.
      void TestBed.inject(QueryClient).invalidateQueries();
      await atenderRecargas([
        ...EQUIPOS,
        { id: 'e5eeee-5', codigoInterno: 'E5E5E5', serie: 'SN-0005', estadoActivo: true },
      ]);

      expect(casilla('e2bbbb-2').checked).toBe(false);
      expect(casilla('e1aaaa-1').checked).toBe(true);
    });

    it('cambiar de sede y volver a la de antes no recupera el área que se había elegido', async () => {
      await abrir();
      await elegirDestino();
      await elegirEnBuscador(fixture, 'sedeDestino', 'Sede norte');
      await asentar(fixture);
      await elegirEnBuscador(fixture, 'sedeDestino', 'Sede principal');
      await asentar(fixture);

      expect(raiz().querySelector<HTMLInputElement>('#areaDestino')!.value).toBe('');
      expect(pasarBoton().getAttribute('aria-disabled')).toBe('true');
    });

    it('si el área elegida se cierra mientras tanto, deja de valer como destino', async () => {
      await abrir();
      await elegirDestino();
      expect(pasarBoton().getAttribute('aria-disabled')).toBeNull();

      void TestBed.inject(QueryClient).invalidateQueries();
      await atenderRecargas(EQUIPOS, [
        {
          ...SEDES[0],
          areas: SEDES[0].areas.map((a) => (a.id === 'a2' ? { ...a, abierta: false } : a)),
        },
        ...SEDES.slice(1),
      ]);

      expect(pasarBoton().getAttribute('aria-disabled')).toBe('true');
      await enviar();
      http.expectNone({ method: 'PATCH', url: URL_TRASLADO });
    });

    it('si el área de origen ya estaba cerrada, el resultado no la da por abierta', async () => {
      await abrirCon({ ...AREA, estadoActivo: false }, SEDES);
      await elegirDestino();
      await enviar();
      http
        .expectOne({ method: 'PATCH', url: URL_TRASLADO })
        .flush({ trasladados: ['e1aaaa-1', 'e2bbbb-2', 'e3cccc-3'], rechazados: [] });
      await atenderRecargas([]);

      expect(resultados[0].origenAbierta).toBe(false);
    });
  });
});

/** Lo que dicen la ficha de la sede y la del área al terminar (maqueta «Area-Pasar-Resultado»). */
describe('El resultado de pasar equipos, en frases', () => {
  const base: ResultadoDePasar = {
    origen: 'Urgencias',
    destino: 'Consulta externa',
    pasaron: 32,
    quedan: 2,
    origenAbierta: true,
    rechazados: [],
    noEnviados: 0,
    sinConfirmar: 0,
    fallo: '',
  };

  it('dice cuántos pasaron y cuántos quedan, como la maqueta', () => {
    expect(frasesDelResultado(base)).toEqual({
      titular: '32 equipos pasaron de Urgencias a Consulta externa.',
      queda: 'En Urgencias quedan 2.',
      rechazos: [],
      incompleto: '',
      sinConfirmar: '',
    });
  });

  it('si el área quedó vacía y sigue abierta, dice que ya se puede cerrar', () => {
    expect(frasesDelResultado({ ...base, pasaron: 34, quedan: 0 }).queda).toBe(
      'Urgencias quedó sin equipos: ya se puede cerrar.',
    );
  });

  it('una que ya estaba cerrada no se puede volver a cerrar: solo dice que quedó vacía', () => {
    expect(frasesDelResultado({ ...base, quedan: 0, origenAbierta: false }).queda).toBe(
      'Urgencias quedó sin equipos.',
    );
  });

  it('en singular con uno, y «ningún» con cero', () => {
    expect(frasesDelResultado({ ...base, pasaron: 1, quedan: 1 })).toMatchObject({
      titular: '1 equipo pasó de Urgencias a Consulta externa.',
      queda: 'En Urgencias queda 1.',
    });
    expect(frasesDelResultado({ ...base, pasaron: 0 }).titular).toBe(
      'Ningún equipo pasó de Urgencias a Consulta externa.',
    );
  });

  it('cada rechazado con su UID, su tipo y su porqué; y lo que no se llegó a mandar', () => {
    const frases = frasesDelResultado({
      ...base,
      rechazados: [
        { uid: '7D6E5F', nombre: 'Tensiómetro', motivo: 'está en una orden sin ejecutar' },
      ],
      noEnviados: 3,
      fallo: 'Revise los datos del equipo.',
    });

    expect(frases.rechazos).toEqual(['7D6E5F · Tensiómetro: está en una orden sin ejecutar.']);
    expect(frases.incompleto).toBe(
      '3 equipos no se llegaron a mandar. Revise los datos del equipo.',
    );
    expect(frasesDelResultado({ ...base, noEnviados: 1, fallo: '' }).incompleto).toBe(
      '1 equipo no se llegó a mandar.',
    );
  });

  it('lo que no se pudo confirmar se dice, y entonces no afirma lo que queda (2026-12-18)', () => {
    const uno = frasesDelResultado({ ...base, quedan: 1, sinConfirmar: 1 });
    expect(uno.sinConfirmar).toBe(
      'De 1 equipo no se pudo confirmar si pasó: se actualizó la lista; revísela antes de volver a intentarlo.',
    );
    expect(uno.queda).toBe('');

    expect(frasesDelResultado({ ...base, quedan: 0, sinConfirmar: 7 }).sinConfirmar).toBe(
      'De 7 equipos no se pudo confirmar si pasaron: se actualizó la lista; revísela antes de volver a intentarlo.',
    );
    expect(frasesDelResultado({ ...base, quedan: 0, sinConfirmar: 7 }).queda).toBe('');
    expect(frasesDelResultado(base).sinConfirmar).toBe('');
  });
});

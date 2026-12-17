import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { asentar, responderA } from '../../../../testing/pantalla';
import { ID_CELSIUS, URL_MAGNITUDES, URL_UNIDADES_DE } from '../../../../testing/catalogo';
import {
  abrirLaCalibracion,
  BASCULA,
  ID_BASCULA,
  ID_HR,
  ID_HUMEDAD,
  ID_KG,
  ID_PARAMETRO_TEMPERATURA,
  ID_TERMOHIGROMETRO,
  MAGNITUDES_DE_CALIBRACION,
  PATRONES_DE_LA_BASCULA,
  responderALasUnidades,
  TERMOHIGROMETRO,
  TIPOS_PARA_CALIBRAR,
  UNIDADES_DE_CALIBRACION,
  URL_TIPOS_PARA_CALIBRAR,
  urlAsignarAParametro,
  urlCalibracionDelCatalogo,
  urlPatronesDeLaCalibracion,
} from '../../../../testing/plantilla-de-calibracion';
import { URL_PATRONES } from '../../../../testing/catalogo';
import { EditorDeCalibracion } from './calibracion';

/** La calibración guardada de estas pruebas y sus dos rutas de lectura. */
const PLANTILLA = TERMOHIGROMETRO;
const URL_PLANTILLA = urlCalibracionDelCatalogo(ID_TERMOHIGROMETRO);
const URL_PATRONES_DE_PARAMETROS = urlPatronesDeLaCalibracion(ID_TERMOHIGROMETRO);
const URL_ASIGNAR_A_PARAMETRO = (idParametro: string) =>
  urlAsignarAParametro(ID_TERMOHIGROMETRO, idParametro);

@Component({ selector: 'app-catalogo-falso', template: '' })
class CatalogoFalso {}

/**
 * Lo que la bateria de la plantilla de calibracion no ejercia, hallado por mutacion (QA, 2026-12-10): el
 * tope de puntos, la recarga de la cache al guardar, el rellenado con la respuesta, el envio con el boton
 * apagado, la coma o el punto en un EMP, un 409 y que todo lo que se pulsa sea un boton. Desde V75
 * (2026-12-14) sobre una calibración compartida, por su propio recurso.
 */
describe('Editor de una calibración: guardas', () => {
  let fixture: ComponentFixture<EditorDeCalibracion>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        provideRouter([{ path: 'catalogo', component: CatalogoFalso }]),
      ],
    });
    fixture = TestBed.createComponent(EditorDeCalibracion);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('id', ID_TERMOHIGROMETRO);
  });

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const parametro = (i: number) => raiz().querySelector<HTMLElement>(`[data-parametro="${i}"]`)!;
  const campo = (etiqueta: string, dentro: ParentNode = raiz()) =>
    dentro.querySelector<HTMLInputElement>(`[aria-label="${etiqueta}"]`)!;
  const boton = (texto: string, dentro: ParentNode = raiz()) =>
    [...dentro.querySelectorAll('button')].find(
      (b) => b.textContent?.replace(/\s+/g, ' ').trim() === texto,
    ) as HTMLButtonElement;
  const guardar = () => boton('Guardar calibración');
  const problemas = () => raiz().querySelector('[data-problemas]')?.textContent ?? '';
  // Los metodos protegidos se llaman a traves de este molde: la prueba ejerce la guarda del componente, no
  // la del boton que ya la repite en el HTML.
  const interno = () =>
    fixture.componentInstance as unknown as {
      anadirParametro(): void;
      anadirPunto(parametro: unknown, prueba: unknown): void;
      guardar(): Promise<void>;
      unidadNueva: { set(valor: string): void };
      formulario: {
        controls: {
          parametros: {
            length: number;
            controls: {
              controls: { pruebas: { controls: { controls: { puntos: { length: number } } }[] } };
            }[];
          };
        };
      };
    };

  async function escribir(el: HTMLInputElement | HTMLTextAreaElement, valor: string) {
    el.value = valor;
    el.dispatchEvent(new Event('input'));
    await asentar(fixture);
  }

  async function pulsar(el: HTMLElement) {
    el.click();
    await asentar(fixture);
  }

  /** Atiende en rondas lo que una escritura vuelve a pedir, y dice cuantas peticiones salieron por url. */
  async function recargas(respuestas: Record<string, object>) {
    const salieron: Record<string, number> = {};

    for (let ronda = 0; ronda < 5; ronda += 1) {
      await asentar(fixture);
      // Toda escritura caduca el prefijo de las calibraciones, y con él los tipos vigentes.
      http.match(URL_TIPOS_PARA_CALIBRAR).forEach((p) => p.flush(TIPOS_PARA_CALIBRAR));
      for (const [url, cuerpo] of Object.entries(respuestas)) {
        const pendientes = http.match(url);

        salieron[url] = (salieron[url] ?? 0) + pendientes.length;
        pendientes.forEach((p) => p.flush(cuerpo));
      }
    }
    await asentar(fixture);

    return salieron;
  }

  const conPuntos = (cuantos: number) => ({
    ...PLANTILLA,
    parametros: [
      {
        ...PLANTILLA.parametros[0],
        pruebas: [
          {
            ...PLANTILLA.parametros[0].pruebas[0],
            puntos: Array.from({ length: cuantos }, (_, i) => ({
              id: `p${i}`,
              orden: i + 1,
              valor: i + 1,
              emp: 0.5,
              empInterpolado: false,
            })),
          },
        ],
      },
    ],
  });

  describe('una carga que falla no deja guardar', () => {
    const FALLO = { status: 500, statusText: 'Server Error' };
    const responderElResto = async () => {
      for (let ronda = 0; ronda < 3; ronda += 1) {
        await asentar(fixture);
        http.match(() => true).forEach((p) => p.flush([]));
      }
      await asentar(fixture);
    };

    it('si la calibración no llega no se pinta un formulario vacio ni se puede enviar', async () => {
      fixture.detectChanges();
      await responderA(fixture, http, URL_PLANTILLA, { code: 'x' }, FALLO);

      await responderElResto();

      expect(raiz().querySelector('form')).toBeNull();
      expect(raiz().querySelector('[data-sin-cargar]')).not.toBeNull();
      expect(raiz().querySelector('[role="alert"]')).not.toBeNull();

      // Ni por dentro: la guarda es del componente, no solo del boton que ya no esta.
      await interno().guardar();
      http.expectNone({ method: 'PATCH', url: URL_PLANTILLA });
    });

    it('si las unidades no llegan, aunque la calibración si, guardar sigue apagado y no envia', async () => {
      fixture.detectChanges();
      await responderA(fixture, http, URL_PLANTILLA, PLANTILLA);
      await responderA(fixture, http, URL_MAGNITUDES, { code: 'x' }, FALLO);
      await responderElResto();

      expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
      expect(guardar().disabled).toBe(true);
      await interno().guardar();
      http.expectNone({ method: 'PATCH', url: URL_PLANTILLA });
    });
  });

  describe('los patrones admitidos que no llegaron', () => {
    const FALLO = { status: 500, statusText: 'Server Error' };

    async function abrirCon(admitidos: { cuerpo: object; opciones?: typeof FALLO }) {
      fixture.detectChanges();
      await responderA(fixture, http, URL_PLANTILLA, PLANTILLA);
      await responderA(
        fixture,
        http,
        URL_PATRONES_DE_PARAMETROS,
        admitidos.cuerpo,
        admitidos.opciones,
      );
      await responderA(fixture, http, URL_PATRONES, []);
      await responderA(fixture, http, URL_MAGNITUDES, []);
      await responderA(fixture, http, URL_TIPOS_PARA_CALIBRAR, TIPOS_PARA_CALIBRAR);
    }

    it('un error no se lee como «ningun patron admitido» ni deja cambiarlos', async () => {
      await abrirCon({ cuerpo: { code: 'x' }, opciones: FALLO });

      const bloque = parametro(0).querySelector('[data-patrones-admitidos]')!;

      expect(bloque.querySelector('[data-sin-patrones]')).toBeNull();
      expect(bloque.querySelector('[data-error-patrones]')).not.toBeNull();
      expect(bloque.querySelector<HTMLButtonElement>('[data-cambiar-patrones]')!.disabled).toBe(
        true,
      );
    });

    it('mientras llegan se dice que cargan y el boton espera', async () => {
      fixture.detectChanges();
      await responderA(fixture, http, URL_PLANTILLA, PLANTILLA);
      await responderA(fixture, http, URL_PATRONES, []);
      await responderA(fixture, http, URL_MAGNITUDES, []);
      await responderA(fixture, http, URL_TIPOS_PARA_CALIBRAR, TIPOS_PARA_CALIBRAR);

      const bloque = parametro(0).querySelector('[data-patrones-admitidos]')!;

      expect(bloque.querySelector('[data-cargando-patrones]')).not.toBeNull();
      expect(bloque.querySelector('[data-sin-patrones]')).toBeNull();
      expect(bloque.querySelector<HTMLButtonElement>('[data-cambiar-patrones]')!.disabled).toBe(
        true,
      );
      http.match(URL_PATRONES_DE_PARAMETROS).forEach((p) => p.flush([]));
      await asentar(fixture);
    });

    it('con los dos listados el boton se enciende', async () => {
      await abrirCon({ cuerpo: [] });

      expect(
        parametro(0).querySelector<HTMLButtonElement>('[data-cambiar-patrones]')!.disabled,
      ).toBe(false);
    });
  });

  describe('la lista para elegir patrones', () => {
    const patron = (i: number, extra: object = {}) => ({
      id: `p${String(i).padStart(3, '0')}`,
      nombre: `Patron ${String(i).padStart(3, '0')}`,
      serie: `S${i}`,
      estadoActivo: true,
      incertidumbres: [],
      ...extra,
    });

    async function abrirConListados(patrones: object[], admitidos: string[]) {
      fixture.detectChanges();
      await responderA(fixture, http, URL_PLANTILLA, PLANTILLA);
      await responderA(fixture, http, URL_PATRONES_DE_PARAMETROS, [
        { idParametro: ID_PARAMETRO_TEMPERATURA, patrones: admitidos },
      ]);
      await responderA(fixture, http, URL_PATRONES, patrones);
      await responderALasUnidades(fixture, http);
      await responderA(fixture, http, URL_TIPOS_PARA_CALIBRAR, TIPOS_PARA_CALIBRAR);
      await pulsar(parametro(0).querySelector<HTMLElement>('[data-cambiar-patrones]')!);
    }

    const ids = () =>
      [...parametro(0).querySelectorAll('li[data-patron]')].map((li) =>
        li.getAttribute('data-patron'),
      );

    it('primero los elegidos, luego los que declaran incertidumbre en la unidad y por ultimo el resto', async () => {
      const conU = [{ idUnidad: ID_CELSIUS, incertidumbre: 0.3, factorCobertura: 2 }];

      await abrirConListados(
        [
          patron(1),
          patron(2, { incertidumbres: conU }),
          patron(3, {
            incertidumbres: [{ idUnidad: ID_KG, incertidumbre: 1, factorCobertura: 2 }],
          }),
          patron(4, { incertidumbres: conU }),
          patron(5),
        ],
        ['p005'],
      );

      // p005 esta elegido, aunque no declare nada; p002 y p004 sirven en °C; p001 y p003 no.
      expect(ids()).toEqual(['p005', 'p002', 'p004', 'p001', 'p003']);
    });

    const filtrar = async (texto: string) => {
      await escribir(parametro(0).querySelector<HTMLInputElement>('input[type="search"]')!, texto);
    };
    const guardarPatrones = () =>
      parametro(0).querySelector<HTMLButtonElement>('[data-guardar-patrones]')!;

    it('plegada, resume solo los admitidos', async () => {
      fixture.detectChanges();
      await responderA(fixture, http, URL_PLANTILLA, PLANTILLA);
      await responderA(fixture, http, URL_PATRONES_DE_PARAMETROS, [
        { idParametro: ID_PARAMETRO_TEMPERATURA, patrones: ['p002'] },
      ]);
      await responderA(fixture, http, URL_PATRONES, [patron(1), patron(2), patron(3)]);
      await responderALasUnidades(fixture, http);
      await responderA(fixture, http, URL_TIPOS_PARA_CALIBRAR, TIPOS_PARA_CALIBRAR);

      const admitidos = [...parametro(0).querySelectorAll('[data-admitido]')];
      expect(admitidos).toHaveLength(1);
      expect(admitidos[0].textContent).toContain('Patron 002');
    });

    it('un retirado solo se ofrece si ya estaba elegido, y un elegido se ve aunque no case', async () => {
      await abrirConListados(
        [patron(1), patron(2, { estadoActivo: false }), patron(3, { estadoActivo: false })],
        ['p003'],
      );
      expect(ids()).toEqual(['p003', 'p001']);

      await filtrar('patron 001');
      expect(ids()).toEqual(['p003', 'p001']);
    });

    it('busca por la serie y sin tildes', async () => {
      await abrirConListados(
        [patron(1, { nombre: 'Termómetro de vidrio' }), patron(2, { serie: 'ZX-77' })],
        [],
      );

      await filtrar('termometro');
      expect(ids()).toEqual(['p001']);

      await filtrar('zx-77');
      expect(ids()).toEqual(['p002']);
    });

    it('guardar espera a que haya un cambio, también quitar uno', async () => {
      await abrirConListados([patron(1), patron(2)], ['p001', 'p002']);
      expect(guardarPatrones().disabled).toBe(true);

      await pulsar(parametro(0).querySelector<HTMLInputElement>('li[data-patron="p002"] input')!);
      expect(guardarPatrones().disabled).toBe(false);
    });

    it('con cien elegidos no deja marcar otro, y lo dice', async () => {
      const todos = Array.from({ length: 101 }, (_, i) => patron(i));

      await abrirConListados(
        todos,
        todos.slice(0, 99).map((p) => p.id),
      );
      const casilla = (id: string) =>
        parametro(0).querySelector<HTMLInputElement>(`li[data-patron="${id}"] input`)!;

      expect(parametro(0).querySelector('[data-tope-de-patrones]')).toBeNull();
      await pulsar(casilla('p099'));
      expect(parametro(0).querySelector('[data-tope-de-patrones]')).not.toBeNull();
      expect(casilla('p100').disabled).toBe(true);
      // Un elegido siempre se puede quitar.
      expect(casilla('p099').disabled).toBe(false);
      await pulsar(casilla('p099'));
      expect(casilla('p100').disabled).toBe(false);
    });
  });

  describe('las unidades de una magnitud que no llegan', () => {
    it('se dice el error y no se ofrecen unos selectores a los que les falta una magnitud', async () => {
      fixture.detectChanges();
      await responderA(fixture, http, URL_PLANTILLA, PLANTILLA);
      await responderA(fixture, http, URL_PATRONES_DE_PARAMETROS, []);
      await responderA(fixture, http, URL_PATRONES, []);
      await responderA(fixture, http, URL_MAGNITUDES, MAGNITUDES_DE_CALIBRACION);
      for (const magnitud of MAGNITUDES_DE_CALIBRACION) {
        if (magnitud.id === ID_HUMEDAD) {
          await responderA(
            fixture,
            http,
            URL_UNIDADES_DE(magnitud.id),
            { code: 'ERR_EQUIPMENT_011' },
            { status: 404, statusText: 'Not Found' },
          );
        } else {
          await responderA(
            fixture,
            http,
            URL_UNIDADES_DE(magnitud.id),
            UNIDADES_DE_CALIBRACION[magnitud.id],
          );
        }
      }
      await responderA(fixture, http, URL_TIPOS_PARA_CALIBRAR, TIPOS_PARA_CALIBRAR);

      // El error que se dice es el del servidor, no uno genérico de haber leído una respuesta que no llegó.
      expect(raiz().querySelector('[role="alert"]')?.textContent).toContain(
        'Esa magnitud no existe en el catálogo metrológico.',
      );
      // Sin las unidades no se puede guardar: un parametro con la unidad que no se ofrece se perderia.
      expect(raiz().querySelector<HTMLSelectElement>('#unidadNueva')!.options.length).toBe(1);
      expect(guardar().disabled).toBe(true);
    });
  });

  describe('tope de doscientos puntos', () => {
    it('con doscientos el boton de añadir punto se apaga y el componente no añade otro', async () => {
      await abrirLaCalibracion(fixture, http, conPuntos(200), []);

      const anadir = parametro(0).querySelector<HTMLButtonElement>('[data-anadir-punto]')!;

      expect(anadir.disabled).toBe(true);
      const delParametro = interno().formulario.controls.parametros.controls[0];

      interno().anadirPunto(delParametro, delParametro.controls.pruebas.controls[0]);
      await asentar(fixture);
      expect(
        interno().formulario.controls.parametros.controls[0].controls.pruebas.controls[0].controls
          .puntos.length,
      ).toBe(200);
    });

    it('con 199 todavia se puede añadir uno', async () => {
      await abrirLaCalibracion(fixture, http, conPuntos(199), []);

      const anadir = parametro(0).querySelector<HTMLButtonElement>('[data-anadir-punto]')!;

      expect(anadir.disabled).toBe(false);
      await pulsar(anadir);
      expect(parametro(0).querySelector<HTMLButtonElement>('[data-anadir-punto]')!.disabled).toBe(
        true,
      );
    });

    it('una plantilla que ya trae 201 no se puede guardar', async () => {
      await abrirLaCalibracion(fixture, http, conPuntos(201), []);

      expect(guardar().disabled).toBe(true);
      expect(problemas()).toContain('tiene como mucho 200 puntos');
    });
  });

  it('el componente no añade el parametro 51 aunque se le pida por dentro', async () => {
    const cincuenta = {
      ...PLANTILLA,
      parametros: Array.from({ length: 50 }, (_, i) => ({
        ...PLANTILLA.parametros[0],
        id: `par-${i}`,
        nombre: `Parámetro ${i}`,
      })),
    };

    await abrirLaCalibracion(fixture, http, cincuenta, []);
    interno().unidadNueva.set(ID_CELSIUS);
    interno().anadirParametro();
    await asentar(fixture);

    expect(interno().formulario.controls.parametros.length).toBe(50);
  });

  describe('guardar', () => {
    it('recarga la plantilla y los patrones, y no las unidades, que viven fuera del catalogo', async () => {
      await abrirLaCalibracion(fixture, http);
      await pulsar(guardar());
      http.expectOne({ method: 'PATCH', url: URL_PLANTILLA }).flush(PLANTILLA);

      const salieron = await recargas({
        [URL_PLANTILLA]: PLANTILLA,
        [URL_PATRONES_DE_PARAMETROS]: [],
        [URL_MAGNITUDES]: [],
      });

      expect(salieron[URL_PLANTILLA]).toBeGreaterThanOrEqual(1);
      expect(salieron[URL_PATRONES_DE_PARAMETROS]).toBeGreaterThanOrEqual(1);
      expect(salieron[URL_MAGNITUDES]).toBe(0);
    });

    it('asignar patrones a un parametro recarga la plantilla y los patrones admitidos', async () => {
      await abrirLaCalibracion(fixture, http);
      await pulsar(parametro(0).querySelector<HTMLElement>('[data-cambiar-patrones]')!);
      await pulsar(
        parametro(0).querySelector<HTMLElement>(
          '[data-panel-patrones] input[type="checkbox"]:not(:checked)',
        )!,
      );
      await pulsar(parametro(0).querySelector<HTMLElement>('[data-guardar-patrones]')!);
      http
        .expectOne({ method: 'PATCH', url: URL_ASIGNAR_A_PARAMETRO(ID_PARAMETRO_TEMPERATURA) })
        .flush({ idParametro: ID_PARAMETRO_TEMPERATURA, patrones: ['pat1', 'pat2'] });

      const salieron = await recargas({
        [URL_PLANTILLA]: PLANTILLA,
        [URL_PATRONES_DE_PARAMETROS]: [],
      });

      expect(salieron[URL_PLANTILLA]).toBeGreaterThanOrEqual(1);
      expect(salieron[URL_PATRONES_DE_PARAMETROS]).toBeGreaterThanOrEqual(1);
    });

    it('la respuesta le da su identificador a un parametro nuevo sin rehacer el formulario', async () => {
      await abrirLaCalibracion(fixture, http);
      const selector = raiz().querySelector<HTMLSelectElement>('#unidadNueva')!;

      selector.value = ID_HR;
      selector.dispatchEvent(new Event('change'));
      await asentar(fixture);
      await pulsar(boton('Añadir'));
      await escribir(raiz().querySelector<HTMLInputElement>('#nombre-2')!, 'Humedad 2');
      await escribir(raiz().querySelector<HTMLInputElement>('#emp-2')!, '3');
      expect(parametro(2).querySelector('[data-cambiar-patrones]')).toBeNull();
      await pulsar(guardar());

      const guardada = {
        ...PLANTILLA,
        parametros: [
          ...PLANTILLA.parametros,
          { ...PLANTILLA.parametros[1], id: 'par-nuevo', nombre: 'Humedad 2', orden: 3 },
        ],
      };

      http.expectOne({ method: 'PATCH', url: URL_PLANTILLA }).flush(guardada);
      await recargas({ [URL_PLANTILLA]: guardada, [URL_PATRONES_DE_PARAMETROS]: [] });

      // Sigue desplegado, como lo dejo quien escribia: la respuesta solo le puso su identificador.
      expect(parametro(2).querySelector('[data-cambiar-patrones]')).not.toBeNull();
      expect(raiz().querySelector('[data-confirmacion]')!.textContent).toContain(
        'Calibración guardada',
      );
    });

    it('guardar no rehace el formulario: los campos, los paneles abiertos y lo plegado siguen donde estaban', async () => {
      await abrirLaCalibracion(fixture, http);
      const emp = campo('EMP del punto X1', parametro(0));

      await escribir(emp, '0,6');
      await pulsar(guardar());
      http.expectOne({ method: 'PATCH', url: URL_PLANTILLA }).flush(PLANTILLA);
      await recargas({ [URL_PLANTILLA]: PLANTILLA, [URL_PATRONES_DE_PARAMETROS]: [] });

      // El mismo nodo, no uno nuevo con el mismo valor: el foco y la seleccion no se pierden.
      expect(campo('EMP del punto X1', parametro(0))).toBe(emp);
      expect(emp.value).toBe('0,6');
      expect(parametro(0).querySelector('[data-resumen]')).toBeNull();
      expect(parametro(1).querySelector('[data-resumen]')).not.toBeNull();
    });

    it('si la respuesta no es la misma lista de parametros, el formulario se rehace', async () => {
      await abrirLaCalibracion(fixture, http);
      await pulsar(guardar());

      const otra = { ...PLANTILLA, parametros: [PLANTILLA.parametros[0]] };

      http.expectOne({ method: 'PATCH', url: URL_PLANTILLA }).flush(otra);
      await recargas({ [URL_PLANTILLA]: otra, [URL_PATRONES_DE_PARAMETROS]: [] });

      expect(raiz().querySelectorAll('[data-parametro]').length).toBe(1);
    });

    it('con el boton apagado, enviar el formulario no manda nada', async () => {
      await abrirLaCalibracion(fixture, http);
      await escribir(raiz().querySelector<HTMLTextAreaElement>('#metodo')!, '');
      expect(guardar().disabled).toBe(true);

      raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
      await asentar(fixture);

      http.expectNone({ method: 'PATCH', url: URL_PLANTILLA });
      expect(raiz().querySelector('[data-confirmacion]')).toBeNull();
    });

    it('un 409 con detalles se dice con el mensaje de respaldo y deja guardar de nuevo', async () => {
      await abrirLaCalibracion(fixture, http);
      await escribir(campo('EMP del punto X1', parametro(0)), '0,9');
      await pulsar(guardar());

      http.expectOne({ method: 'PATCH', url: URL_PLANTILLA }).flush(
        {
          code: 'ERR_EQUIPMENT_999',
          message: 'Conflict',
          details: ['El tipo cambió mientras editaba'],
        },
        { status: 409, statusText: 'Conflict' },
      );
      await asentar(fixture);

      const fallo = raiz().querySelector('[data-fallo]')!;

      expect(fallo.textContent).toContain('El tipo cambió mientras editaba');
      expect(campo('EMP del punto X1', parametro(0)).value).toBe('0,9');
      expect(guardar().disabled).toBe(false);

      // Y el segundo intento sale, y al funcionar borra el aviso.
      await pulsar(guardar());
      http.expectOne({ method: 'PATCH', url: URL_PLANTILLA }).flush(PLANTILLA);
      await recargas({ [URL_PLANTILLA]: PLANTILLA, [URL_PATRONES_DE_PARAMETROS]: [] });
      expect(raiz().querySelector('[data-fallo]')).toBeNull();
    });

    it('un fallo de red sin cuerpo tambien deja el formulario editable', async () => {
      await abrirLaCalibracion(fixture, http);
      await pulsar(guardar());
      http.expectOne({ method: 'PATCH', url: URL_PLANTILLA }).error(new ProgressEvent('error'));
      await asentar(fixture);

      expect(raiz().querySelector('[data-fallo]')!.textContent?.trim()).not.toBe('');
      expect(guardar().disabled).toBe(false);
    });

    it('un EMP con punto decimal tambien se manda como numero, y uno con dos separadores no se acepta', async () => {
      await abrirLaCalibracion(fixture, http);
      await escribir(campo('EMP del punto X1', parametro(0)), '1.234,5');
      expect(guardar().disabled).toBe(true);
      await escribir(campo('EMP del punto X1', parametro(0)), '0.25');
      await pulsar(guardar());

      const peticion = http.expectOne({ method: 'PATCH', url: URL_PLANTILLA });

      expect(peticion.request.body.parametros[0].pruebas[0].puntos[0].emp).toBe(0.25);
      peticion.flush(PLANTILLA);
      await recargas({ [URL_PLANTILLA]: PLANTILLA, [URL_PATRONES_DE_PARAMETROS]: [] });
    });
  });

  describe('teclado', () => {
    it('todo elemento que se pulsa en las tres plantillas es un boton, no un div con clic', () => {
      for (const archivo of [
        'calibracion.html',
        'patrones-del-parametro.html',
        'incertidumbres-del-patron.html',
      ]) {
        const fuente = readFileSync(
          resolve(process.cwd(), 'src/app/features/equipment/catalogo', archivo),
          'utf8',
        );
        const etiquetas = fuente.match(/<[a-z-]+\b[^<>]*\(click\)=[^<>]*>/g) ?? [];

        expect(etiquetas.length, archivo).toBeGreaterThan(0);
        for (const etiqueta of etiquetas) {
          expect(etiqueta.startsWith('<button'), `${archivo}: ${etiqueta.slice(0, 60)}`).toBe(true);
        }
      }
    });

    it('el plato dice cuantas posiciones tiene y cambia al añadir una', async () => {
      fixture.componentRef.setInput('id', ID_BASCULA);
      await abrirLaCalibracion(fixture, http, BASCULA, PATRONES_DE_LA_BASCULA);

      const posiciones = () => parametro(0).querySelector('[data-prueba="POSICIONES"]')!;
      const plato = () => posiciones().querySelector('[role="img"]')!;

      expect(plato().getAttribute('aria-label')).toBe('Plato visto desde arriba con 2 posiciones');
      await pulsar(posiciones().querySelector<HTMLElement>('[data-anadir-punto]')!);
      expect(plato().getAttribute('aria-label')).toBe('Plato visto desde arriba con 3 posiciones');
    });

    it('cada boton de quitar dice cual quita, para quien lo oye', async () => {
      await abrirLaCalibracion(fixture, http);

      for (const quitar of raiz().querySelectorAll(
        '[data-quitar-parametro], [data-quitar-prueba]',
      )) {
        expect((quitar.getAttribute('aria-label') ?? '').length, quitar.outerHTML).toBeGreaterThan(
          0,
        );
      }
    });
  });
});

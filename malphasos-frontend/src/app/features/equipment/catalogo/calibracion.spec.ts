import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { asentar, responderA } from '../../../../testing/pantalla';
import { instalarAlmacenamiento } from '../../../../testing/almacenamiento';
import { ID_CELSIUS, URL_PATRONES } from '../../../../testing/catalogo';
import {
  abrirLaCalibracion,
  BASCULA,
  ID_BASCULA,
  ID_G,
  ID_HR,
  ID_KG,
  ID_PARAMETRO_TEMPERATURA,
  ID_TERMOHIGROMETRO,
  PATRONES_CON_INCERTIDUMBRE,
  PATRONES_DE_LA_BASCULA,
  responderALasUnidades,
  TERMOHIGROMETRO,
  TIPOS_PARA_CALIBRAR,
  URL_CALIBRACIONES,
  URL_TIPOS_PARA_CALIBRAR,
  urlAsignarAParametro,
  urlCalibracionDelCatalogo,
  urlPatronesDeLaCalibracion,
} from '../../../../testing/plantilla-de-calibracion';
import { EditorDeCalibracion } from './calibracion';

@Component({ selector: 'app-pagina-falsa', template: '' })
class PaginaFalsa {}

/**
 * El editor de una calibración (V70; compartida desde V75, maqueta «Cal-A-Editor» del 2026-12-14): su
 * nombre, la familia fija, el método, un EMP por parámetro, las pruebas con sus puntos, la regla del
 * alcance, el plato, los patrones de cada parámetro y lo que cada familia deja hacer. Se pinta desde dobles
 * tan ricos como el contrato del diseño y se prueba contra sus rutas.
 */
describe('Editor de una calibración', () => {
  let fixture: ComponentFixture<EditorDeCalibracion>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        provideRouter([
          { path: 'catalogo/calibraciones', component: PaginaFalsa },
          { path: 'catalogo/calibraciones/:id', component: PaginaFalsa },
        ]),
      ],
    });
    fixture = TestBed.createComponent(EditorDeCalibracion);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const parametro = (i: number) => raiz().querySelector<HTMLElement>(`[data-parametro="${i}"]`)!;
  const prueba = (forma: string, dentro: ParentNode = parametro(0)) =>
    dentro.querySelector<HTMLElement>(`[data-prueba="${forma}"]`)!;
  const campo = (etiqueta: string, dentro: ParentNode = raiz()) =>
    dentro.querySelector<HTMLInputElement>(`[aria-label="${etiqueta}"]`)!;
  const boton = (texto: string, dentro: ParentNode = raiz()) =>
    [...dentro.querySelectorAll('button')].find(
      (b) => b.textContent?.replace(/\s+/g, ' ').trim() === texto,
    ) as HTMLButtonElement;
  const guardar = () => boton('Guardar calibración');
  const problemas = () => raiz().querySelector('[data-problemas]')?.textContent ?? '';
  const opciones = (selector: string) =>
    [...raiz().querySelectorAll<HTMLOptionElement>(`${selector} option`)].map((o) =>
      o.textContent!.trim(),
    );

  async function escribir(el: HTMLInputElement | HTMLTextAreaElement, valor: string) {
    el.value = valor;
    el.dispatchEvent(new Event('input'));
    await asentar(fixture);
  }

  async function pulsar(el: HTMLElement) {
    el.click();
    await asentar(fixture);
  }

  async function elegir(el: HTMLSelectElement, valor: string) {
    el.value = valor;
    el.dispatchEvent(new Event('change'));
    await asentar(fixture);
  }

  /** Abre una guardada: la calibración, sus patrones, el catálogo de patrones y las unidades. */
  async function abrir(
    calibracion: { id: string } & Record<string, unknown> = TERMOHIGROMETRO,
    admitidos: object[] | undefined = undefined,
  ) {
    fixture.componentRef.setInput('id', calibracion.id);
    await abrirLaCalibracion(fixture, http, calibracion, admitidos);
  }

  /** Abre una nueva, como la deja la ventana «Nueva calibración»: sin pedir ninguna calibración. */
  async function abrirNueva(familia: string, nombre = 'Báscula de piso') {
    fixture.componentRef.setInput('id', 'nueva');
    fixture.componentRef.setInput('familia', familia);
    fixture.componentRef.setInput('nombre', nombre);
    fixture.detectChanges();
    await responderA(fixture, http, URL_PATRONES, PATRONES_CON_INCERTIDUMBRE);
    await responderALasUnidades(fixture, http);
  }

  /** Lo que una escritura vuelve a pedir al caducar el prefijo de las calibraciones. */
  async function atenderRecargas(calibracion: { id: string } & object = TERMOHIGROMETRO) {
    for (let ronda = 0; ronda < 3; ronda += 1) {
      await asentar(fixture);
      http.match(urlCalibracionDelCatalogo(calibracion.id)).forEach((p) => p.flush(calibracion));
      http.match(urlPatronesDeLaCalibracion(calibracion.id)).forEach((p) => p.flush([]));
      http.match(URL_TIPOS_PARA_CALIBRAR).forEach((p) => p.flush(TIPOS_PARA_CALIBRAR));
    }
    await asentar(fixture);
  }

  describe('lo que pinta una guardada', () => {
    it('el nombre, la familia fija con su candado, el método y los parámetros con el primero desplegado', async () => {
      await abrir();

      expect(raiz().querySelector('h1')!.textContent).toContain('Termohigrómetro');
      expect(raiz().querySelector('[data-insignia-familia]')!.textContent).toContain(
        'Termohigrómetros y termómetros',
      );
      expect(raiz().querySelector<HTMLInputElement>('#nombreCalibracion')!.value).toBe(
        'Termohigrómetro',
      );
      // La familia no es un campo: no se puede cambiar.
      const familia = raiz().querySelector('[data-familia]')!;

      expect(familia.querySelector('input, select')).toBeNull();
      expect(familia.querySelector('svg')).not.toBeNull();
      expect(raiz().textContent).toContain('No cambia: decide el diseño del informe.');
      expect(raiz().querySelector<HTMLTextAreaElement>('#metodo')!.value).toContain(
        'Comparación directa',
      );
      expect(parametro(0).textContent).toContain('Parámetro 1 · Temperatura');
      expect(parametro(0).textContent).toContain('· °C');
      expect(campo('Valor nominal del punto X2 (opcional)', parametro(0)).value).toBe('20');
      expect(parametro(1).querySelector('[data-resumen]')!.textContent).toContain(
        'Exactitud · 5 puntos libres',
      );
    });

    it('el método crece con el texto desde dos líneas, sin barra, y su contador va enlazado al campo', async () => {
      await abrir();
      const metodo = raiz().querySelector<HTMLTextAreaElement>('#metodo')!;
      const contador = raiz().querySelector('[data-contador]')!;

      expect(metodo.hasAttribute('cdktextareaautosize')).toBe(true);
      expect(metodo.getAttribute('cdkautosizeminrows')).toBe('2');
      expect(metodo.className).toContain('resize-none');
      expect(metodo.className).toContain('overflow-hidden');
      // El CDK pone de alto solo el del texto: sin esta caja, el relleno se come la última línea.
      expect(metodo.classList).toContain('box-content');
      expect(metodo.classList).not.toContain('w-full');
      // Un párrafo no pasa de 70ch: sin esto, el contador quedaba a media pantalla y no a la derecha.
      expect(contador.classList).toContain('max-w-none');
      expect(metodo.getAttribute('aria-describedby')).toBe(contador.id);
      expect(contador.textContent!.trim()).toBe(
        `${TERMOHIGROMETRO.metodo.length} de 2000 caracteres`,
      );
      await escribir(metodo, 'Doce letras');
      expect(contador.textContent!.trim()).toBe('11 de 2000 caracteres');
    });

    it('lo obligatorio se marca con asterisco y aria-required', async () => {
      await abrir();

      for (const id of ['#nombreCalibracion', '#metodo', '#nombre-0', '#unidad-0', '#emp-0']) {
        expect(raiz().querySelector(id)!.getAttribute('aria-required'), id).toBe('true');
      }
      expect(raiz().textContent).toContain('son obligatorios');
    });

    it('el asterisco de las cabeceras de una tabla no se lee', async () => {
      await abrir(BASCULA, PATRONES_DE_LA_BASCULA);
      await pulsar(boton('EMP distinto por posición'));

      const cabeceras = raiz().querySelectorAll('th');

      expect(cabeceras.length).toBeGreaterThan(0);
      for (const th of cabeceras) {
        const copia = th.cloneNode(true) as HTMLElement;

        copia.querySelectorAll('[aria-hidden="true"]').forEach((e) => e.remove());
        expect(copia.textContent, th.outerHTML).not.toContain('*');
      }
    });
  });

  describe('un EMP por parámetro (decidido por el usuario el 2026-12-14)', () => {
    it('sale el más repetido; la prueba con algún punto distinto abre su columna y la otra no', async () => {
      await abrir();

      expect(raiz().querySelector<HTMLInputElement>('#emp-0')!.value).toBe('0,5');
      expect(prueba('EXACTITUD').querySelector('[data-columna-emp]')).not.toBeNull();
      expect(campo('EMP del punto X3', prueba('EXACTITUD')).value).toBe('0,75');
      expect(prueba('REPETIBILIDAD').querySelector('[data-columna-emp]')).toBeNull();
      expect(campo('EMP del punto R1', prueba('REPETIBILIDAD'))).toBeNull();
    });

    it('«EMP distinto por punto» abre la columna con el del parámetro, y cerrarla vuelve a usarlo', async () => {
      await abrir();
      await escribir(raiz().querySelector<HTMLInputElement>('#emp-0')!, '0,4');
      const alternar =
        prueba('REPETIBILIDAD').querySelector<HTMLButtonElement>('[data-emp-por-punto]')!;

      // El rótulo dice lo que hará el botón, y cambia con él: sin aria-pressed, que con un rótulo que
      // cambia se leería «Mismo EMP en todos los puntos, presionado» y diría lo contrario.
      expect(alternar.textContent!.trim()).toBe('EMP distinto por punto');
      expect(alternar.hasAttribute('aria-pressed')).toBe(false);
      await pulsar(alternar);
      expect(alternar.textContent!.trim()).toBe('Mismo EMP en todos los puntos');
      expect(alternar.hasAttribute('aria-pressed')).toBe(false);
      // El punto tenía 0,5 guardado, el del parámetro de entonces: al abrir enseña el de ahora.
      expect(campo('EMP del punto R1', prueba('REPETIBILIDAD')).value).toBe('0,4');
      await pulsar(boton('+ Añadir punto', prueba('REPETIBILIDAD')));
      expect(campo('EMP del punto R2', prueba('REPETIBILIDAD')).value).toBe('0,4');

      await pulsar(alternar);
      expect(prueba('REPETIBILIDAD').querySelector('[data-columna-emp]')).toBeNull();
    });

    it('al guardar, el del parámetro va a cada punto de las pruebas que no lo cambian', async () => {
      await abrir();
      await escribir(raiz().querySelector<HTMLInputElement>('#emp-0')!, '0,4');
      await pulsar(guardar());

      const peticion = http.expectOne({
        method: 'PATCH',
        url: urlCalibracionDelCatalogo(ID_TERMOHIGROMETRO),
      });
      const [exactitud, repetibilidad] = peticion.request.body.parametros[0].pruebas;

      expect(exactitud.puntos.map((p: { emp: number }) => p.emp)).toEqual([0.5, 0.5, 0.75]);
      expect(repetibilidad.puntos.map((p: { emp: number }) => p.emp)).toEqual([0.4]);
      peticion.flush(TERMOHIGROMETRO);
      await atenderRecargas();
    });

    it('sin el EMP del parámetro no se guarda, y se dice', async () => {
      await abrir();
      await escribir(raiz().querySelector<HTMLInputElement>('#emp-0')!, '');

      expect(guardar().disabled).toBe(true);
      expect(problemas()).toContain('«Temperatura» necesita su EMP, mayor que cero.');
      expect(raiz().querySelector('#emp-0')!.getAttribute('aria-describedby')).toBe('emp-ayuda-0');
    });
  });

  describe('la regla del alcance', () => {
    it('dibuja los puntos con nominal de 0 al más alto redondeado, y lo dice a quien no la ve', async () => {
      await abrir();
      const regla = prueba('EXACTITUD').querySelector('[data-regla]')!;

      expect(regla.querySelector('svg')!.getAttribute('aria-label')).toBe(
        'Los puntos sobre el alcance, de 0 a 30 °C: 10, 20, 30',
      );
      expect(regla.querySelectorAll('circle').length).toBe(3);
      // Cada punto en su sitio, de 16 a 544: 10, 20 y 30 de 30.
      expect([...regla.querySelectorAll('circle')].map((c) => c.getAttribute('cx'))).toEqual([
        '192',
        '368',
        '544',
      ]);
      expect(regla.textContent).toContain('No es el alcance del equipo.');
    });

    it('se rehace al escribir, y no se dibuja si todos los puntos son libres', async () => {
      await abrir();
      await escribir(campo('Valor nominal del punto X3 (opcional)', parametro(0)), '120');
      expect(
        prueba('EXACTITUD').querySelector('[data-regla] svg')!.getAttribute('aria-label'),
      ).toBe('Los puntos sobre el alcance, de 0 a 150 °C: 10, 20, 120');

      // La humedad relativa tiene sus cinco puntos libres: no hay nada que poner en la regla.
      await pulsar(parametro(1).querySelector<HTMLElement>('[data-desplegar]')!);
      expect(prueba('EXACTITUD', parametro(1)).querySelector('[data-regla]')).toBeNull();
    });
  });

  describe('termometría', () => {
    it('ofrece solo las unidades de temperatura y humedad, y nunca una prueba de posiciones', async () => {
      await abrir();

      expect(opciones('#unidad-0')).toEqual(['°C · Temperatura', '%HR · Humedad relativa']);
      expect(opciones('#unidadNueva')).toEqual([
        'Elija la unidad…',
        '°C · Temperatura',
        '%HR · Humedad relativa',
      ]);
      expect(raiz().querySelector('button[data-forma="POSICIONES"]')).toBeNull();
      expect(parametro(0).querySelector('[data-plato]')).toBeNull();
    });

    it('un parámetro nuevo nace con el nombre de su magnitud, sin repetir uno que ya está', async () => {
      await abrir();
      await elegir(raiz().querySelector<HTMLSelectElement>('#unidadNueva')!, ID_CELSIUS);
      await pulsar(boton('Añadir'));
      await elegir(raiz().querySelector<HTMLSelectElement>('#unidadNueva')!, ID_HR);
      await pulsar(boton('Añadir'));

      expect(raiz().querySelector<HTMLInputElement>('#nombre-2')!.value).toBe('Temperatura 2');
      expect(raiz().querySelector<HTMLInputElement>('#nombre-3')!.value).toBe('Humedad relativa 2');
      expect(prueba('EXACTITUD', parametro(3)).querySelectorAll('tbody tr').length).toBe(5);
    });

    it('el nombre de cada parámetro se escribe, y con varios se pliegan y se quitan', async () => {
      await abrir();

      expect(raiz().querySelector('#nombre-0')!.tagName).toBe('INPUT');
      expect(raiz().querySelectorAll('[data-desplegar]').length).toBe(2);
      await pulsar(raiz().querySelectorAll<HTMLElement>('[data-quitar-parametro]')[1]);
      // Con uno solo no hay nada que plegar ni que quitar: una calibración tiene al menos un parámetro.
      expect(raiz().querySelectorAll('[data-desplegar]').length).toBe(0);
      expect(raiz().querySelector('[data-quitar-parametro]')).toBeNull();
    });
  });

  describe('balanzas', () => {
    it('«Masa» con candado y sin «Añadir parámetro», solo unidades de masa, y el plato con su lista', async () => {
      await abrir(BASCULA, PATRONES_DE_LA_BASCULA);

      expect(parametro(0).querySelector('h2')!.textContent!.replace(/\s+/g, ' ')).toContain(
        'Parámetro · Masa · kg',
      );
      expect(raiz().querySelector('#nombre-0')).toBeNull();
      expect(parametro(0).querySelector('[data-nombre-fijo]')!.textContent).toContain('Masa');
      expect(raiz().querySelector('[data-anadir-parametro-bloque]')).toBeNull();
      expect(raiz().querySelector('[data-quitar-parametro]')).toBeNull();
      expect(opciones('#unidad-0')).toEqual(['g', 'kg']);
      expect(parametro(0).querySelector('[data-nota-familia]')!.textContent).toContain(
        'el parámetro es siempre Masa',
      );

      const plato = prueba('POSICIONES').querySelector('[data-plato] svg')!;

      expect(plato.getAttribute('aria-label')).toBe('Plato visto desde arriba con 2 posiciones');
      expect(plato.querySelectorAll('circle').length).toBe(2);
      expect(prueba('POSICIONES').textContent).toContain('FRENTE');
      expect(campo('Carga en kg', prueba('POSICIONES')).value).toBe('60');
      expect(campo('Nombre de la posición 2', prueba('POSICIONES')).value).toBe(
        'Adelante, izquierda',
      );
    });

    it('el plato dibuja cinco posiciones y dice cuando hay más de las que dibuja', async () => {
      await abrir(BASCULA, PATRONES_DE_LA_BASCULA);
      const anadir = () => boton('+ Añadir posición', prueba('POSICIONES'));
      const plato = () =>
        prueba('POSICIONES').querySelector('[data-plato] svg')!.getAttribute('aria-label');

      for (let i = 0; i < 3; i += 1) {
        await pulsar(anadir());
      }
      expect(plato()).toBe('Plato visto desde arriba con 5 posiciones');
      await pulsar(anadir());
      expect(plato()).toBe('Plato visto desde arriba: se dibujan las primeras 5 de 6 posiciones');
      expect(prueba('POSICIONES').querySelectorAll('[data-plato] circle').length).toBe(5);
    });

    it('guardar manda «Masa» con su EMP en cada punto y cada posición, y la carga', async () => {
      await abrir(BASCULA, PATRONES_DE_LA_BASCULA);
      await escribir(raiz().querySelector<HTMLInputElement>('#emp-0')!, '2');
      await pulsar(guardar());

      const peticion = http.expectOne({
        method: 'PATCH',
        url: urlCalibracionDelCatalogo(ID_BASCULA),
      });
      const [masa] = peticion.request.body.parametros;

      expect(peticion.request.body.nombre).toBe('Báscula de piso, 40 a 120 kg');
      expect(masa.nombre).toBe('Masa');
      expect(masa.resolucionEnCero).toBe(true);
      expect(masa.pruebas[1].carga).toBe(60);
      for (const p of masa.pruebas) {
        expect(
          p.puntos.every((punto: { emp: number }) => punto.emp === 2),
          p.forma,
        ).toBe(true);
      }
      peticion.flush(BASCULA);
      await atenderRecargas(BASCULA);
    });
  });

  describe('los límites de la repetibilidad (2026-12-15)', () => {
    const lecturas = () => campo('Lecturas por punto', prueba('REPETIBILIDAD'));
    const ayuda = () => prueba('REPETIBILIDAD').querySelector('[data-ayuda-lecturas]')!;
    const anadir = (forma = 'REPETIBILIDAD') =>
      prueba(forma).querySelector<HTMLButtonElement>('[data-anadir-punto]')!;
    const tope = (forma = 'REPETIBILIDAD') => prueba(forma).querySelector('[data-tope-de-puntos]');

    /** Pasa al editor otra calibración, como lo hace el router al conservar el componente. */
    async function pasarA(calibracion: { id: string } & object) {
      fixture.componentRef.setInput('id', calibracion.id);
      await responderA(fixture, http, urlCalibracionDelCatalogo(calibracion.id), calibracion);
      await responderA(fixture, http, urlPatronesDeLaCalibracion(calibracion.id), []);
      await atenderRecargas(calibracion);
    }

    it('en balanzas las lecturas van de 5 a 10: 4 y 11 se marcan y no se guardan, 5 y 10 sí', async () => {
      await abrir(BASCULA, PATRONES_DE_LA_BASCULA);

      expect(ayuda().textContent!.trim()).toBe('Entre 5 y 10');
      expect(lecturas().getAttribute('aria-describedby')).toBe(ayuda().id);
      expect(lecturas().getAttribute('aria-invalid')).toBe('false');

      for (const malo of ['4', '11']) {
        await escribir(lecturas(), malo);
        expect(lecturas().getAttribute('aria-invalid'), malo).toBe('true');
        expect(problemas(), malo).toContain(
          'La prueba de repetibilidad de «Masa» lee entre 5 y 10 veces por punto.',
        );
        expect(guardar().disabled, malo).toBe(true);
      }
      for (const bueno of ['5', '10']) {
        await escribir(lecturas(), bueno);
        expect(lecturas().getAttribute('aria-invalid'), bueno).toBe('false');
        expect(problemas(), bueno).not.toContain('veces por punto');
        expect(guardar().disabled, bueno).toBe(false);
      }
    });

    it('en balanzas con 3 puntos «Añadir punto» se apaga y dice el máximo; con 2 se enciende', async () => {
      await abrir(BASCULA, PATRONES_DE_LA_BASCULA);

      expect(anadir().disabled).toBe(true);
      expect(tope()!.textContent!.trim()).toBe('Máximo 3 puntos');
      expect(anadir().getAttribute('aria-describedby')).toBe(tope()!.id);
      // El tope es solo de la repetibilidad: la exactitud, con cinco, sigue añadiendo.
      expect(anadir('EXACTITUD').disabled).toBe(false);
      expect(tope('EXACTITUD')).toBeNull();

      await pulsar(boton('Quitar', prueba('REPETIBILIDAD').querySelector('tbody tr')!));
      expect(anadir().disabled).toBe(false);
      expect(tope()).toBeNull();
      expect(anadir().hasAttribute('aria-describedby')).toBe(false);

      await pulsar(anadir());
      expect(prueba('REPETIBILIDAD').querySelectorAll('tbody tr').length).toBe(3);
      expect(anadir().disabled).toBe(true);
    });

    it('una balanza que ya trae 4 puntos se ve entera y dice el problema', async () => {
      const masa = BASCULA.parametros[0];
      const repetibilidad = masa.pruebas[2];
      const conCuatro = {
        ...BASCULA,
        parametros: [
          {
            ...masa,
            pruebas: [
              masa.pruebas[0],
              masa.pruebas[1],
              {
                ...repetibilidad,
                puntos: [...repetibilidad.puntos, { ...repetibilidad.puntos[0], id: 'mr4' }],
              },
            ],
          },
        ],
      };

      await abrir(conCuatro, PATRONES_DE_LA_BASCULA);

      expect(prueba('REPETIBILIDAD').querySelectorAll('tbody tr').length).toBe(4);
      expect(anadir().disabled).toBe(true);
      expect(tope()!.textContent!.trim()).toBe('Máximo 3 puntos');
      expect(problemas()).toContain(
        'La prueba de repetibilidad de «Masa» tiene como mucho 3 puntos.',
      );
      expect(guardar().disabled).toBe(true);
    });

    it('una balanza nueva nace dentro: 3 puntos, 10 lecturas y «Añadir punto» en su tope', async () => {
      await abrirNueva('BALANZAS');

      expect(prueba('REPETIBILIDAD').querySelectorAll('tbody tr').length).toBe(3);
      expect(lecturas().value).toBe('10');
      expect(lecturas().getAttribute('aria-invalid')).toBe('false');
      expect(ayuda().textContent!.trim()).toBe('Entre 5 y 10');
      expect(anadir().disabled).toBe(true);
      expect(problemas()).not.toContain('repetibilidad');
    });

    it('en termometría, los mismos que en la balanza: entre 5 y 10 lecturas y hasta 3 puntos (lote C)', async () => {
      await abrir(TERMOHIGROMETRO);

      expect(ayuda().textContent!.trim()).toBe('Entre 5 y 10');
      // Trae un solo punto de repetibilidad: caben dos más.
      expect(anadir().disabled).toBe(false);
      expect(tope()).toBeNull();
      await escribir(lecturas(), '4');
      expect(lecturas().getAttribute('aria-invalid')).toBe('true');
      expect(problemas()).toContain('lee entre 5 y 10 veces por punto');

      await escribir(lecturas(), '10');
      await pulsar(anadir());
      await pulsar(anadir());
      expect(prueba('REPETIBILIDAD').querySelectorAll('tbody tr').length).toBe(3);
      expect(anadir().disabled).toBe(true);
      expect(tope()!.textContent!.trim()).toBe('Máximo 3 puntos');
    });

    it('de balanzas a termometría en el mismo editor, los límites se vuelven a leer de la termometría', async () => {
      await abrir(BASCULA, PATRONES_DE_LA_BASCULA);

      expect(ayuda().textContent!.trim()).toBe('Entre 5 y 10');
      expect(anadir().disabled).toBe(true);

      await pasarA(TERMOHIGROMETRO);

      // Desde el 2026-12-15 la termometría tiene los límites de la balanza; lo que cambia es el tope de puntos,
      // que se rehace con los de la calibración nueva: trae uno y caben dos más.
      expect(ayuda().textContent!.trim()).toBe('Entre 5 y 10');
      expect(anadir().disabled).toBe(false);
      expect(tope()).toBeNull();
      await escribir(lecturas(), '4');
      expect(lecturas().getAttribute('aria-invalid')).toBe('true');
      await escribir(lecturas(), '10');
      expect(lecturas().getAttribute('aria-invalid')).toBe('false');
      expect(problemas()).not.toContain('veces por punto');
      await escribir(lecturas(), '11');
      expect(lecturas().getAttribute('aria-invalid')).toBe('true');
    });
  });

  describe('una calibración nueva', () => {
    it('el nombre que trae de la ventana llega recortado', async () => {
      await abrirNueva('BALANZAS', '  Báscula de piso  ');

      expect(raiz().querySelector<HTMLInputElement>('#nombreCalibracion')!.value).toBe(
        'Báscula de piso',
      );
    });

    it('una balanza nace con Masa en kg, la resolución en cero, cinco puntos, las cinco posiciones y la repetibilidad', async () => {
      await abrirNueva('BALANZAS');

      expect(raiz().querySelector<HTMLInputElement>('#nombreCalibracion')!.value).toBe(
        'Báscula de piso',
      );
      expect(raiz().querySelector<HTMLSelectElement>('#unidad-0')!.value).toBe(ID_KG);
      expect(
        parametro(0).querySelector<HTMLInputElement>('[data-resolucion-en-cero] input')!.checked,
      ).toBe(true);
      expect(prueba('EXACTITUD').querySelectorAll('tbody tr').length).toBe(5);
      expect(
        [...prueba('POSICIONES').querySelectorAll<HTMLInputElement>('tbody input')].map(
          (i) => i.value,
        ),
      ).toEqual([
        'Centro',
        'Adelante, izquierda',
        'Atrás, izquierda',
        'Atrás, derecha',
        'Adelante, derecha',
      ]);
      expect(campo('Lecturas por punto', prueba('REPETIBILIDAD')).value).toBe('10');
      // Sin guardar no se eligen patrones, y no se pidió ninguna calibración.
      expect(parametro(0).querySelector('[data-cambiar-patrones]')).toBeNull();
      expect(raiz().textContent).toContain('Guarde la calibración para elegir los patrones');
    });

    it('un termómetro nace con Temperatura en °C, cinco puntos libres y sin regla', async () => {
      await abrirNueva('TERMOMETRIA', 'Termómetro infrarrojo');

      expect(raiz().querySelector<HTMLInputElement>('#nombre-0')!.value).toBe('Temperatura');
      expect(raiz().querySelector<HTMLSelectElement>('#unidad-0')!.value).toBe(ID_CELSIUS);
      expect(prueba('EXACTITUD').querySelectorAll('tbody tr').length).toBe(5);
      expect(prueba('EXACTITUD').querySelector('[data-regla]')).toBeNull();
      expect(raiz().querySelector('[data-prueba="POSICIONES"]')).toBeNull();
    });

    it('mientras se crea, el botón dice «Guardando…» y no se puede volver a pulsar', async () => {
      await abrirNueva('BALANZAS');
      await escribir(raiz().querySelector<HTMLTextAreaElement>('#metodo')!, 'Contra pesas patrón');
      await escribir(raiz().querySelector<HTMLInputElement>('#emp-0')!, '1');
      await escribir(campo('Carga en kg', prueba('POSICIONES')), '60');
      await pulsar(guardar());

      const peticion = http.expectOne({ method: 'POST', url: URL_CALIBRACIONES });
      const enviando = raiz().querySelector<HTMLButtonElement>('button[type="submit"]')!;
      expect(enviando.textContent?.trim()).toBe('Guardando…');
      expect(enviando.disabled).toBe(true);
      peticion.flush({ ...BASCULA, familia: undefined });
      await asentar(fixture);

      await atenderRecargas(BASCULA);

      // La ruta pasa a ser la suya: lo que llega de ella no rehace el formulario ni borra la confirmación.
      fixture.componentRef.setInput('id', ID_BASCULA);
      await atenderRecargas(BASCULA);
      expect(raiz().querySelector('[data-confirmacion]')?.textContent).toContain(
        'Calibración creada.',
      );
    });

    it('guardar la crea con su familia y la dirección pasa a ser la suya', async () => {
      await abrirNueva('BALANZAS');

      expect(guardar().disabled).toBe(true);
      await escribir(raiz().querySelector<HTMLTextAreaElement>('#metodo')!, 'Contra pesas patrón');
      await escribir(raiz().querySelector<HTMLInputElement>('#emp-0')!, '1');
      await escribir(campo('Carga en kg', prueba('POSICIONES')), '60');
      expect(problemas()).toBe('');
      await pulsar(guardar());

      const peticion = http.expectOne({ method: 'POST', url: URL_CALIBRACIONES });
      const cuerpo = peticion.request.body;

      expect(cuerpo.familia).toBe('BALANZAS');
      expect(cuerpo.nombre).toBe('Báscula de piso');
      expect(cuerpo.metodo).toBe('Contra pesas patrón');
      expect(cuerpo.parametros[0].nombre).toBe('Masa');
      expect(cuerpo.parametros[0].pruebas.map((p: { forma: string }) => p.forma)).toEqual([
        'EXACTITUD',
        'POSICIONES',
        'REPETIBILIDAD',
      ]);
      peticion.flush(BASCULA);
      await asentar(fixture);

      expect(TestBed.inject(Router).url).toBe(`/catalogo/calibraciones/${ID_BASCULA}`);
      expect(raiz().querySelector('[data-confirmacion]')!.textContent).toContain(
        'Calibración creada.',
      );
    });

    it('una dirección con una familia que no existe no pinta formulario', async () => {
      await abrirNueva('PRESION');

      expect(raiz().querySelector('form')).toBeNull();
      expect(raiz().querySelector('[data-sin-familia]')).not.toBeNull();
    });

    it('cambiar la unidad a gramos en una nueva no avisa de nada: no hay nada guardado que rehacer', async () => {
      await abrirNueva('BALANZAS');
      await elegir(raiz().querySelector<HTMLSelectElement>('#unidad-0')!, ID_G);

      expect(parametro(0).querySelector('h2')!.textContent).toContain('· g');
      expect(parametro(0).querySelector('[data-aviso-unidad]')).toBeNull();
    });
  });

  it('con una sola cosa por arreglar, el aviso la cuenta en singular', async () => {
    await abrir();
    expect(raiz().textContent).toContain('Todo listo para guardar.');

    await escribir(raiz().querySelector<HTMLTextAreaElement>('#metodo')!, '');

    expect(raiz().textContent).toContain('Para guardar falta 1 cosa.');
  });

  describe('lo que se pliega, el título y la unidad del parámetro nuevo', () => {
    it('al pasar a otra calibración, la confirmación de la anterior se va', async () => {
      await abrir();
      await pulsar(guardar());
      http
        .expectOne({ method: 'PATCH', url: urlCalibracionDelCatalogo(ID_TERMOHIGROMETRO) })
        .flush(TERMOHIGROMETRO);
      await atenderRecargas();
      expect(raiz().querySelector('[data-confirmacion]')).not.toBeNull();

      fixture.componentRef.setInput('id', ID_BASCULA);
      await asentar(fixture);
      await responderA(fixture, http, urlCalibracionDelCatalogo(ID_BASCULA), BASCULA);
      await responderA(fixture, http, urlPatronesDeLaCalibracion(ID_BASCULA), []);
      await atenderRecargas(BASCULA);

      expect(raiz().querySelector('[data-confirmacion]')).toBeNull();
    });

    it('el título es el nombre que se escribe', async () => {
      await abrir();
      await escribir(
        raiz().querySelector<HTMLInputElement>('#nombreCalibracion')!,
        'Termómetro de pared',
      );

      expect(raiz().querySelector('h1')?.textContent?.trim()).toBe('Termómetro de pared');
    });

    it('«Desplegar» y otra vez «Plegar» vuelven a plegar el parámetro', async () => {
      await abrir();
      const desplegar = parametro(1).querySelector<HTMLButtonElement>('[data-desplegar]')!;
      await pulsar(desplegar);
      expect(desplegar.textContent?.trim()).toBe('Plegar');

      await pulsar(desplegar);
      expect(desplegar.textContent?.trim()).toBe('Desplegar');
    });

    it('al quitar el otro, el que queda se ve desplegado aunque estuviera plegado', async () => {
      await abrir();
      expect(prueba('EXACTITUD', parametro(1))).toBeNull();

      await pulsar(parametro(0).querySelector<HTMLButtonElement>('[data-quitar-parametro]')!);

      expect(prueba('EXACTITUD', parametro(0))).not.toBeNull();
    });

    it('añadir un parámetro deja otra vez sin elegir la unidad del siguiente', async () => {
      await abrir();
      const unidad = raiz().querySelector<HTMLSelectElement>('#unidadNueva')!;
      await elegir(unidad, ID_HR);
      await pulsar(raiz().querySelector<HTMLButtonElement>('[data-anadir-parametro]')!);

      expect(unidad.value).toBe('');
    });

    it('plegado, un parámetro sin guardar no dice nada de patrones', async () => {
      await abrir();
      await elegir(raiz().querySelector<HTMLSelectElement>('#unidadNueva')!, ID_HR);
      await pulsar(raiz().querySelector<HTMLButtonElement>('[data-anadir-parametro]')!);
      await pulsar(parametro(2).querySelector<HTMLButtonElement>('[data-desplegar]')!);

      expect(parametro(2).querySelector('[data-resumen-patrones]')).toBeNull();
      expect(parametro(1).querySelector('[data-resumen-patrones]')).not.toBeNull();
    });

    it('plegado, un patrón retirado se dice retirado', async () => {
      const [, humedad] = TERMOHIGROMETRO.parametros as { id: string }[];
      fixture.componentRef.setInput('id', ID_TERMOHIGROMETRO);
      fixture.detectChanges();
      await responderA(
        fixture,
        http,
        urlCalibracionDelCatalogo(ID_TERMOHIGROMETRO),
        TERMOHIGROMETRO,
      );
      await responderA(fixture, http, urlPatronesDeLaCalibracion(ID_TERMOHIGROMETRO), [
        { idParametro: humedad.id, patrones: ['pat1'] },
      ]);
      await responderA(
        fixture,
        http,
        URL_PATRONES,
        PATRONES_CON_INCERTIDUMBRE.map((p) =>
          p.id === 'pat1' ? { ...p, estadoActivo: false } : p,
        ),
      );
      await responderALasUnidades(fixture, http);
      await responderA(fixture, http, URL_TIPOS_PARA_CALIBRAR, TIPOS_PARA_CALIBRAR);

      expect(parametro(1).querySelector('[data-resumen-patrones]')?.textContent).toContain(
        'Juego de pesas clase F1 (retirado)',
      );
    });
  });

  describe('las pruebas que se añaden y los controles que se bloquean', () => {
    const formas = (selector: string, dentro: ParentNode) =>
      [...dentro.querySelectorAll(selector)].map((e) =>
        e.getAttribute(selector.includes('data-forma') ? 'data-forma' : 'data-prueba'),
      );

    it('solo se ofrecen las pruebas que faltan, y en termometría nunca posiciones', async () => {
      await abrir();
      const presentes = formas('[data-prueba]', parametro(0));
      const ofrecidas = formas('button[data-forma]', parametro(0));

      expect(ofrecidas.filter((f) => presentes.includes(f))).toEqual([]);
      expect(ofrecidas).not.toContain('POSICIONES');
    });

    it('un parámetro con una sola prueba no la deja quitar', async () => {
      await abrir();
      await pulsar(parametro(1).querySelector<HTMLButtonElement>('[data-desplegar]')!);

      expect(parametro(1).querySelectorAll('[data-prueba]').length).toBe(1);
      expect(parametro(1).querySelector('[data-quitar-prueba]')).toBeNull();
    });

    it('con las tres pruebas, no se ofrece añadir ninguna', async () => {
      await abrir(BASCULA, PATRONES_DE_LA_BASCULA);

      expect(parametro(0).querySelector('[data-anadir-prueba]')).toBeNull();
    });

    it('unas posiciones quitadas vuelven con dos posiciones y en su sitio, entre exactitud y repetibilidad', async () => {
      await abrir(BASCULA, PATRONES_DE_LA_BASCULA);
      await pulsar(
        parametro(0).querySelector<HTMLButtonElement>(
          'button[aria-label="Quitar la prueba de posiciones"]',
        )!,
      );
      await pulsar(
        parametro(0).querySelector<HTMLButtonElement>('button[data-forma="POSICIONES"]')!,
      );

      expect(formas('[data-prueba]', parametro(0))).toEqual([
        'EXACTITUD',
        'POSICIONES',
        'REPETIBILIDAD',
      ]);
      expect(prueba('POSICIONES').querySelectorAll('tbody tr').length).toBe(2);
    });

    it('una repetibilidad de balanza con sus tres puntos no deja añadir otro', async () => {
      await abrir(BASCULA, PATRONES_DE_LA_BASCULA);

      expect(
        prueba('REPETIBILIDAD').querySelector<HTMLButtonElement>('[data-anadir-punto]')!.disabled,
      ).toBe(true);
    });

    it('unas posiciones con sus 200 no dejan añadir otra', async () => {
      const [masa] = BASCULA.parametros as { pruebas: { forma: string; puntos: object[] }[] }[];
      const [exactitud, posiciones, ...otras] = masa.pruebas;
      const llenas = {
        ...posiciones,
        puntos: Array.from({ length: 200 }, (_, i) => ({
          ...posiciones.puntos[0],
          posicion: `Posición ${i + 1}`,
        })),
      };
      await abrir(
        { ...BASCULA, parametros: [{ ...masa, pruebas: [exactitud, llenas, ...otras] }] },
        PATRONES_DE_LA_BASCULA,
      );

      expect(
        prueba('POSICIONES').querySelector<HTMLButtonElement>('[data-anadir-punto]')!.disabled,
      ).toBe(true);
    });

    it('sin unidad elegida no se puede añadir un parámetro', async () => {
      await abrir();

      expect(raiz().querySelector<HTMLButtonElement>('[data-anadir-parametro]')!.disabled).toBe(
        true,
      );
    });

    it('el nombre no deja escribir más de 120 caracteres, y en balanzas no se habla de puntos libres', async () => {
      await abrir(BASCULA, PATRONES_DE_LA_BASCULA);

      expect(
        raiz().querySelector<HTMLInputElement>('#nombreCalibracion')!.getAttribute('maxlength'),
      ).toBe('120');
      expect(prueba('EXACTITUD').textContent).not.toContain('Sin nominal, el punto es libre');
    });

    it('retirada, sus tipos de equipo no se pueden guardar', async () => {
      await abrir({ ...TERMOHIGROMETRO, activa: false });
      expect(raiz().querySelector('[data-quitar-parametro]')).toBeNull();

      expect(raiz().querySelector('[data-guardar-tipos]')).toBeNull();
      // Ni ofrece añadir uno: el buscador es de una calibración vigente.
      expect(raiz().querySelector('#anadirTipo')).toBeNull();
    });

    it('si retirarla falla, la pregunta se cierra y dice por qué', async () => {
      await abrir();
      await pulsar(boton('Retirar calibración'));
      await pulsar(boton('Sí, retirar'));
      // Mientras va, no se puede pulsar otra vez.
      expect(boton('Sí, retirar').disabled).toBe(true);
      http
        .expectOne({ method: 'DELETE', url: urlCalibracionDelCatalogo(ID_TERMOHIGROMETRO) })
        .flush({ code: 'ERR_EQUIPMENT_029' }, { status: 409, statusText: 'Conflict' });
      await asentar(fixture);

      expect(boton('Sí, retirar')).toBeUndefined();
      expect(boton('Retirar calibración')).toBeTruthy();
    });
  });

  describe('lo que trae la respuesta de guardar', () => {
    it('si el servidor devuelve otros nombres, el formulario se rehace con los suyos', async () => {
      await abrir();
      await pulsar(guardar());
      const [temperatura, ...resto] = TERMOHIGROMETRO.parametros as object[];
      http
        .expectOne({ method: 'PATCH', url: urlCalibracionDelCatalogo(ID_TERMOHIGROMETRO) })
        .flush({
          ...TERMOHIGROMETRO,
          parametros: [{ ...temperatura, nombre: 'Temperatura ambiente' }, ...resto],
        });
      await atenderRecargas();

      expect(raiz().querySelector<HTMLInputElement>('#nombre-0')?.value).toBe(
        'Temperatura ambiente',
      );
    });

    it('tras guardar con otra unidad, el aviso de unidad cambiada se va', async () => {
      await abrir();
      await elegir(raiz().querySelector<HTMLSelectElement>('#unidad-0')!, ID_HR);
      expect(parametro(0).querySelector('[data-aviso-unidad]')).not.toBeNull();
      await pulsar(guardar());
      const [temperatura, ...resto] = TERMOHIGROMETRO.parametros as object[];
      http
        .expectOne({ method: 'PATCH', url: urlCalibracionDelCatalogo(ID_TERMOHIGROMETRO) })
        .flush({ ...TERMOHIGROMETRO, parametros: [{ ...temperatura, idUnidad: ID_HR }, ...resto] });
      await atenderRecargas();

      expect(parametro(0).querySelector('[data-aviso-unidad]')).toBeNull();
    });
  });

  describe('guardar una guardada', () => {
    it('manda nombre, método y parámetros, lo confirma y «Cancelar» pasa a «Volver»', async () => {
      await abrir();
      await escribir(
        raiz().querySelector<HTMLInputElement>('#nombreCalibracion')!,
        ' Termohigrómetro digital ',
      );
      await pulsar(guardar());

      const peticion = http.expectOne({
        method: 'PATCH',
        url: urlCalibracionDelCatalogo(ID_TERMOHIGROMETRO),
      });

      expect(peticion.request.body.nombre).toBe('Termohigrómetro digital');
      expect(peticion.request.body.metodo).toContain('Comparación directa');
      expect(peticion.request.body.parametros.map((p: { id: string }) => p.id)).toEqual([
        ID_PARAMETRO_TEMPERATURA,
        'par-humedad',
      ]);
      expect(peticion.request.body.familia).toBeUndefined();
      peticion.flush(TERMOHIGROMETRO);
      await atenderRecargas();

      expect(raiz().querySelector('[data-confirmacion]')!.textContent).toContain(
        'Calibración guardada.',
      );
      expect(boton('Volver')).toBeTruthy();
      expect(boton('Cancelar')).toBeUndefined();
    });

    it('un nombre repetido se dice con el mensaje del servidor y conserva lo escrito', async () => {
      await abrir();
      await escribir(raiz().querySelector<HTMLInputElement>('#nombreCalibracion')!, 'Gramera');
      await pulsar(guardar());

      http
        .expectOne({ method: 'PATCH', url: urlCalibracionDelCatalogo(ID_TERMOHIGROMETRO) })
        .flush(
          { code: 'ERR_EQUIPMENT_028', message: 'x', details: [] },
          { status: 409, statusText: 'Conflict' },
        );
      await asentar(fixture);

      const fallo = raiz().querySelector('[data-fallo]')!;

      expect(fallo.getAttribute('role')).toBe('alert');
      expect(fallo.textContent).toContain('Ya hay una calibración vigente con ese nombre');
      expect(raiz().querySelector<HTMLInputElement>('#nombreCalibracion')!.value).toBe('Gramera');
      expect(guardar().disabled).toBe(false);
    });

    it('cambiar la unidad de un parámetro guardado avisa que se rehacen sus pruebas y no deja elegir patrones', async () => {
      await abrir();
      await elegir(raiz().querySelector<HTMLSelectElement>('#unidad-0')!, ID_HR);

      const aviso = parametro(0).querySelector('[data-aviso-unidad]')!;

      expect(aviso.getAttribute('role')).toBe('status');
      expect(aviso.textContent).toContain('se rehacen');
      expect(parametro(0).querySelector('[data-cambiar-patrones]')).toBeNull();
      await elegir(raiz().querySelector<HTMLSelectElement>('#unidad-0')!, ID_CELSIUS);
      expect(parametro(0).querySelector('[data-aviso-unidad]')).toBeNull();
    });
  });

  describe('los patrones de un parámetro', () => {
    it('cada parámetro enseña los que admite él, no los de otro', async () => {
      const [, humedad] = TERMOHIGROMETRO.parametros as { id: string }[];
      await abrir(TERMOHIGROMETRO, [{ idParametro: humedad.id, patrones: ['pat1'] }]);

      expect(parametro(0).querySelector('[data-patrones-admitidos]')?.textContent).toContain(
        'Ningún patrón admitido',
      );
      expect(parametro(1).textContent).toContain(
        'Juego de pesas clase F1 · sin incertidumbre en %HR',
      );
    });

    it('«Elegir patrones» abre la lista y guarda la del parámetro en su calibración', async () => {
      await abrir();
      const elegirPatrones =
        parametro(0).querySelector<HTMLButtonElement>('[data-cambiar-patrones]')!;

      expect(elegirPatrones.textContent!.trim()).toBe('Elegir patrones');
      expect(elegirPatrones.className).toContain('boton-secundario');
      expect(parametro(0).querySelector('[data-patrones-admitidos]')!.textContent).toContain(
        'U 0,3 °C (k = 2)',
      );
      await pulsar(elegirPatrones);
      await pulsar(parametro(0).querySelector<HTMLElement>('li[data-patron="pat1"] input')!);
      await pulsar(parametro(0).querySelector<HTMLElement>('[data-guardar-patrones]')!);

      const peticion = http.expectOne({
        method: 'PATCH',
        url: urlAsignarAParametro(ID_TERMOHIGROMETRO, ID_PARAMETRO_TEMPERATURA),
      });

      expect([...peticion.request.body.patrones].sort()).toEqual(['pat1', 'pat2']);
      peticion.flush({ idParametro: ID_PARAMETRO_TEMPERATURA, patrones: ['pat1', 'pat2'] });
      await atenderRecargas();

      // Guardada, la lista se cierra.
      expect(parametro(0).querySelector('[data-guardar-patrones]')).toBeNull();
    });
  });

  describe('los tipos de equipo (maquetas «Cal-A-Editor» y «Cal-A-Buscador»)', () => {
    const bloque = () => raiz().querySelector<HTMLElement>('[data-tipos]')!;
    const tipo = (id: string) => bloque().querySelector<HTMLElement>(`[data-tipo="${id}"]`);
    const buscador = () => raiz().querySelector<HTMLInputElement>('#anadirTipo')!;
    const opcionesDelBuscador = () =>
      [...raiz().querySelectorAll<HTMLElement>('#anadirTipo-lista [role="option"]')].map((o) =>
        o.textContent!.replace(/\s+/g, ' ').trim(),
      );
    const guardarTipos = () => bloque().querySelector<HTMLButtonElement>('[data-guardar-tipos]')!;
    const estado = () => bloque().querySelector('[data-estado-tipos]')!.textContent!.trim();

    async function buscar(texto: string) {
      buscador().dispatchEvent(new Event('focus'));
      await escribir(buscador(), texto);
    }

    async function elegirTipo(nombre: string) {
      const opcion = [
        ...raiz().querySelectorAll<HTMLElement>('#anadirTipo-lista [role="option"]'),
      ].find((o) => o.textContent!.includes(nombre))!;

      opcion.dispatchEvent(new MouseEvent('mousedown'));
      await asentar(fixture);
    }

    it('un tipo retirado se dice retirado, y uno que el catálogo no da lleva «—» en sus reportes', async () => {
      await abrir({
        ...TERMOHIGROMETRO,
        tipos: [
          ...(TERMOHIGROMETRO.tipos as object[]),
          { id: 't-viejo', nombre: 'Termómetro de mercurio', activo: false },
        ],
      });

      expect(tipo('t-viejo')!.textContent).toContain('(retirado)');
      expect(tipo('t-viejo')!.textContent).toContain('—');
    });

    it('añadir y quitar el añadido deja sin cambios; elegir vacía el buscador', async () => {
      await abrir();
      await buscar('termómetro');
      await elegirTipo('Termómetro');
      expect(buscador().value).toBe('');
      expect(estado()).toBe('Un tipo por guardar.');

      await pulsar(tipo('t-termometro')!.querySelector<HTMLButtonElement>('[data-quitar-tipo]')!);

      expect(tipo('t-termometro')).toBeNull();
      expect(estado()).toBe('Sin cambios por guardar.');
    });

    it('uno guardado que se quita vuelve al elegirlo, y el buscador lo dice', async () => {
      await abrir();
      await pulsar(tipo('t-analogo')!.querySelector<HTMLButtonElement>('[data-quitar-tipo]')!);
      expect(estado()).toBe('Un tipo por guardar.');

      await buscar('análogo');
      expect(opcionesDelBuscador().join(' | ')).toContain('quitado sin guardar: vuelve a esta');
      await elegirTipo('Termohigrómetro análogo');

      expect(tipo('t-analogo')!.querySelector('[data-por-guardar]')).toBeNull();
      expect(estado()).toBe('Sin cambios por guardar.');
    });

    it('guardar manda la lista y deja sin cambios', async () => {
      await abrir();
      await pulsar(tipo('t-analogo')!.querySelector<HTMLButtonElement>('[data-quitar-tipo]')!);
      await pulsar(guardarTipos());

      const peticion = http.expectOne({ method: 'PATCH' });
      expect(peticion.request.body).toEqual({ tipos: ['t1'] });
      peticion.flush({ ...TERMOHIGROMETRO, tipos: [(TERMOHIGROMETRO.tipos as object[])[0]] });
      await atenderRecargas();

      // Lo pendiente se vació: dice que se guardaron, y no queda nada que guardar.
      expect(estado()).toBe('Tipos guardados.');
      expect(guardarTipos().disabled).toBe(true);
    });

    it('un tipo con un solo reporte abierto lo dice en singular en el buscador', async () => {
      fixture.componentRef.setInput('id', ID_TERMOHIGROMETRO);
      await abrirLaCalibracion(fixture, http, TERMOHIGROMETRO, undefined, [
        ...TIPOS_PARA_CALIBRAR,
        { id: 't-uno', nombre: 'Termómetro de punzón', calibracion: null, borradoresAbiertos: 1 },
      ]);
      await buscar('punzón');

      expect(opcionesDelBuscador().join(' | ')).toContain('tiene 1 reporte de calibración abierto');
    });

    it('sin el catálogo de tipos no se guarda, aunque haya un tipo quitado', async () => {
      fixture.componentRef.setInput('id', ID_TERMOHIGROMETRO);
      fixture.detectChanges();
      await responderA(
        fixture,
        http,
        urlCalibracionDelCatalogo(ID_TERMOHIGROMETRO),
        TERMOHIGROMETRO,
      );
      await responderA(fixture, http, urlPatronesDeLaCalibracion(ID_TERMOHIGROMETRO), []);
      await responderA(fixture, http, URL_PATRONES, PATRONES_CON_INCERTIDUMBRE);
      await responderALasUnidades(fixture, http);
      http
        .expectOne(URL_TIPOS_PARA_CALIBRAR)
        .flush(null, { status: 500, statusText: 'Internal Server Error' });
      await asentar(fixture);

      await pulsar(tipo('t-analogo')!.querySelector<HTMLButtonElement>('[data-quitar-tipo]')!);

      expect(estado()).toBe('Un tipo por guardar.');
      expect(guardarTipos().disabled).toBe(true);
    });

    it('lista los guardados con sus reportes abiertos, y el que tiene alguno no sale', async () => {
      await abrir();

      expect(tipo('t1')!.textContent).toContain('Termohigrómetro digital');
      expect(tipo('t1')!.textContent).toContain('1');
      expect(tipo('t-analogo')!.textContent).toContain('Ninguno');
      // Apagado con aria-disabled y no con disabled: recibe el foco y su explicación se lee.
      const atado = tipo('t1')!.querySelector<HTMLButtonElement>('[data-quitar-tipo]')!;
      const libre = tipo('t-analogo')!.querySelector<HTMLButtonElement>('[data-quitar-tipo]')!;

      expect(atado.disabled).toBe(false);
      expect(atado.getAttribute('aria-disabled')).toBe('true');
      atado.focus();
      expect(document.activeElement).toBe(atado);
      expect(
        raiz().querySelector(`#${atado.getAttribute('aria-describedby')}`)!.textContent,
      ).toContain('no sale hasta cerrarlos o vaciarlos');
      expect(libre.hasAttribute('aria-disabled')).toBe(false);
      expect(libre.hasAttribute('aria-describedby')).toBe(false);

      // Pulsarlo no lo quita.
      await pulsar(atado);
      expect(tipo('t1')).not.toBeNull();
      expect(estado()).toBe('Sin cambios por guardar.');
      expect(guardarTipos().disabled).toBe(true);
    });

    it('el buscador en reposo está vacío, dice dónde busca y lleva la lupa', async () => {
      await abrir();

      expect(buscador().value).toBe('');
      expect(buscador().placeholder).toBe('Escriba el nombre de un tipo de equipo');
      expect(raiz().querySelector('[data-ayuda]')!.textContent!.trim()).toBe(
        `Busca sin tildes y sin mayúsculas entre los ${TIPOS_PARA_CALIBRAR.length} tipos de equipo.`,
      );
      expect(raiz().querySelector('[data-lupa]')).not.toBeNull();
    });

    it('al escribir ofrece los que coinciden con su situación, menos los que ya están', async () => {
      await abrir();
      await buscar('bascula');

      expect(opcionesDelBuscador()).toEqual([
        'Báscula digital de piso · hoy en «Báscula de piso, 40 a 120 kg»: se movería aquí',
        'Báscula de plataforma · sin calibración',
        'Báscula de gancho · sin calibración',
        'Báscula análoga de piso · hoy en «Báscula análoga de piso, 20 a 120 kg»: se movería aquí',
        'Báscula pesa bebé digital · tiene 2 reportes de calibración abiertos: no se puede mover hasta cerrarlos o vaciarlos',
      ]);
      await buscar('termohigrometro');
      expect(opcionesDelBuscador()).toEqual([]);
    });

    it('elegir uno lo añade «Por guardar», vacía el buscador y cuenta lo que falta', async () => {
      await abrir();
      await buscar('plataforma');
      await elegirTipo('Báscula de plataforma');

      expect(tipo('t-plataforma')!.querySelector('[data-por-guardar]')!.textContent!.trim()).toBe(
        'Por guardar',
      );
      expect(buscador().value).toBe('');
      expect(estado()).toBe('Un tipo por guardar.');
      expect(guardarTipos().disabled).toBe(false);

      await pulsar(tipo('t-analogo')!.querySelector<HTMLElement>('[data-quitar-tipo]')!);
      expect(tipo('t-analogo')).toBeNull();
      expect(estado()).toBe('2 tipos por guardar.');
    });

    it('escribir el nombre entero de uno camino de otro no lo añade: solo elegir añade', async () => {
      await abrir();
      await buscar('termometro');

      expect(tipo('t-termometro')).toBeNull();
      expect(buscador().value).toBe('termometro');
      expect(estado()).toBe('Sin cambios por guardar.');

      await buscar('termometro infrarrojo');
      expect(tipo('t-termometro')).toBeNull();
      await elegirTipo('Termómetro infrarrojo');
      expect(tipo('t-infrarrojo')!.querySelector('[data-por-guardar]')).not.toBeNull();
      expect(buscador().value).toBe('');
    });

    it('Enter sobre la opción resaltada también añade', async () => {
      await abrir();
      await buscar('gancho');
      buscador().dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true }));
      await asentar(fixture);
      buscador().dispatchEvent(
        new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true }),
      );
      await asentar(fixture);

      expect(tipo('t-gancho')!.querySelector('[data-por-guardar]')).not.toBeNull();
      expect(buscador().value).toBe('');
    });

    it('en reposo ofrece lo usado hace poco en este campo, con su rótulo', async () => {
      // Solo este campo lo pide (rotularRecientes): sin la entrada, la lista sería la de siempre y nada
      // diría que son los usados hace poco.
      const desinstalar = instalarAlmacenamiento();

      try {
        localStorage.setItem(
          'malphasos.historial.tipos-de-una-calibracion',
          JSON.stringify(['t-gancho']),
        );
        await abrir();
        buscador().dispatchEvent(new Event('focus'));
        await asentar(fixture);

        expect(raiz().querySelector('#anadirTipo-lista')!.getAttribute('aria-label')).toBe(
          'Usados hace poco',
        );
        expect(opcionesDelBuscador()).toEqual(['Báscula de gancho · sin calibración']);
      } finally {
        desinstalar();
      }
    });

    it('uno con reportes abiertos se ve apagado y no se añade', async () => {
      await abrir();
      await buscar('bebe');
      await elegirTipo('Báscula pesa bebé digital');

      expect(tipo('t-bebe')).toBeNull();
      expect(estado()).toBe('Sin cambios por guardar.');
    });

    it('«Guardar tipos» manda la lista entera y no toca la calibración', async () => {
      await abrir();
      await buscar('gancho');
      await elegirTipo('Báscula de gancho');
      await pulsar(guardarTipos());

      const peticion = http.expectOne({
        method: 'PATCH',
        url: `${urlCalibracionDelCatalogo(ID_TERMOHIGROMETRO)}/equipment-types`,
      });

      expect(peticion.request.body).toEqual({ tipos: ['t1', 't-analogo', 't-gancho'] });
      http.expectNone({ method: 'PATCH', url: urlCalibracionDelCatalogo(ID_TERMOHIGROMETRO) });
      const conGancho = {
        ...TERMOHIGROMETRO,
        tipos: [
          ...TERMOHIGROMETRO.tipos,
          { id: 't-gancho', nombre: 'Báscula de gancho', activo: true },
        ],
      };

      peticion.flush(conGancho);
      await atenderRecargas(conGancho);

      expect(tipo('t-gancho')!.querySelector('[data-por-guardar]')).toBeNull();
      expect(estado()).toBe('Tipos guardados.');
    });

    it('tras «Guardar tipos» las filas no parpadean mientras vuelve la consulta', async () => {
      await abrir();
      await buscar('gancho');
      await elegirTipo('Báscula de gancho');
      await pulsar(tipo('t-analogo')!.querySelector<HTMLElement>('[data-quitar-tipo]')!);
      await pulsar(guardarTipos());
      const conGancho = {
        ...TERMOHIGROMETRO,
        tipos: [
          TERMOHIGROMETRO.tipos[0],
          { id: 't-gancho', nombre: 'Báscula de gancho', activo: true },
        ],
      };

      http
        .expectOne({
          method: 'PATCH',
          url: `${urlCalibracionDelCatalogo(ID_TERMOHIGROMETRO)}/equipment-types`,
        })
        .flush(conGancho);
      await asentar(fixture);

      // La recarga de la calibración sigue en vuelo: lo que se ve es la respuesta del PATCH.
      const recarga = http.match(urlCalibracionDelCatalogo(ID_TERMOHIGROMETRO));

      expect(recarga.length).toBe(1);
      expect(tipo('t-gancho')).not.toBeNull();
      expect(tipo('t-gancho')!.querySelector('[data-por-guardar]')).toBeNull();
      expect(tipo('t-analogo')).toBeNull();
      recarga[0].flush(conGancho);
      await atenderRecargas(conGancho);
    });

    it('un tipo con reportes abiertos que el servidor rechaza se dice, y lo añadido sigue por guardar', async () => {
      await abrir();
      await buscar('gancho');
      await elegirTipo('Báscula de gancho');
      await pulsar(guardarTipos());
      http
        .expectOne({
          method: 'PATCH',
          url: `${urlCalibracionDelCatalogo(ID_TERMOHIGROMETRO)}/equipment-types`,
        })
        .flush(
          { code: 'ERR_EQUIPMENT_029', message: 'x', details: ['Báscula de gancho: 1 reporte'] },
          { status: 409, statusText: 'Conflict' },
        );
      await asentar(fixture);

      const fallo = bloque().querySelector('[data-fallo-tipos]')!;

      expect(fallo.getAttribute('role')).toBe('alert');
      expect(fallo.textContent).toContain('no puede entrar, salir ni moverse');
      expect(tipo('t-gancho')!.querySelector('[data-por-guardar]')).not.toBeNull();
    });

    it('Enter en el buscador no guarda la calibración', async () => {
      await abrir();
      await buscar('gancho');
      const enter = new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true });

      buscador().dispatchEvent(enter);
      await asentar(fixture);

      expect(enter.defaultPrevented).toBe(true);
      http.expectNone({ method: 'PATCH' });
    });

    it('una nueva sin guardar todavía no tiene tipos que asociar', async () => {
      await abrirNueva('BALANZAS');

      expect(raiz().querySelector('[data-tipos]')).toBeNull();
      expect(raiz().querySelector('[data-tipos-sin-guardar]')!.textContent).toContain(
        'Guarde la calibración para asociarle los tipos de equipo',
      );
      http.expectNone(URL_TIPOS_PARA_CALIBRAR);
    });
  });

  describe('lo que cambia al guardar', () => {
    it('dice para cuántos tipos y cuántos reportes abiertos', async () => {
      await abrir();

      expect(raiz().querySelector('[data-impacto]')!.textContent!.replace(/\s+/g, ' ').trim()).toBe(
        'Al guardar cambia para 2 tipos de equipo y 1 reporte abierto.',
      );
    });

    it('con un solo tipo y sin reportes, como en la maqueta', async () => {
      await abrir(BASCULA, PATRONES_DE_LA_BASCULA);

      expect(raiz().querySelector('[data-impacto]')!.textContent!.replace(/\s+/g, ' ').trim()).toBe(
        'Al guardar cambia para 1 tipo de equipo y ningún reporte abierto.',
      );
    });

    it('una nueva no lo dice: no tiene tipos', async () => {
      await abrirNueva('TERMOMETRIA', 'Termómetro');

      expect(raiz().querySelector('[data-impacto]')).toBeNull();
    });
  });

  describe('duplicar', () => {
    it('copia la guardada, la abre y el editor se llena con la copia', async () => {
      await abrir();
      const duplicar = raiz().querySelector<HTMLButtonElement>('[data-duplicar]')!;

      duplicar.focus();
      await pulsar(duplicar);
      const ventana = raiz().querySelector<HTMLElement>('[data-ventana-duplicar]')!;

      expect(ventana.querySelector('h2')!.textContent!.trim()).toBe('Duplicar «Termohigrómetro»');
      await escribir(ventana.querySelector<HTMLInputElement>('#nombreDeLaCopia')!, 'Termómetro');
      await pulsar(boton('Duplicar y abrir la copia'));

      const copia = { ...TERMOHIGROMETRO, id: 'cal-copia', nombre: 'Termómetro', tipos: [] };

      http
        .expectOne({ method: 'POST', url: `${URL_CALIBRACIONES}/${ID_TERMOHIGROMETRO}/copies` })
        .flush(copia);
      await atenderRecargas();
      expect(TestBed.inject(Router).url).toBe('/catalogo/calibraciones/cal-copia');
      // El foco vuelve a «Duplicar», que sigue en la página.
      expect(raiz().querySelector('[data-ventana-duplicar]')).toBeNull();
      expect(document.activeElement).toBe(duplicar);

      // El router reutiliza el editor y le cambia el identificador: se llena con la copia.
      fixture.componentRef.setInput('id', 'cal-copia');
      await responderA(fixture, http, urlCalibracionDelCatalogo('cal-copia'), copia);
      await responderA(fixture, http, urlPatronesDeLaCalibracion('cal-copia'), []);
      // El bloque de los tipos se vuelve a montar con la copia y vuelve a pedir los vigentes.
      await atenderRecargas(copia);

      expect(raiz().querySelector<HTMLInputElement>('#nombreCalibracion')!.value).toBe(
        'Termómetro',
      );
      expect(raiz().querySelector('h1')!.textContent).toContain('Termómetro');
    });

    it('una nueva sin guardar no se duplica: no hay nada en el servidor que copiar', async () => {
      await abrirNueva('BALANZAS');

      expect(raiz().querySelector('[data-duplicar]')).toBeNull();
      expect(boton('Retirar calibración')).toBeUndefined();
    });
  });

  describe('retirar', () => {
    it('pide confirmación, retira con DELETE y vuelve a la lista', async () => {
      await abrir();
      await pulsar(boton('Retirar calibración'));

      expect(raiz().querySelector('[data-aviso-retiro]')).not.toBeNull();
      http.expectNone({ method: 'DELETE' });
      await pulsar(boton('Sí, retirar'));

      http
        .expectOne({ method: 'DELETE', url: urlCalibracionDelCatalogo(ID_TERMOHIGROMETRO) })
        .flush(null, { status: 204, statusText: 'No Content' });
      await atenderRecargas();

      expect(TestBed.inject(Router).url).toBe('/catalogo/calibraciones');
    });

    it('«No» deja la calibración como estaba', async () => {
      await abrir();
      await pulsar(boton('Retirar calibración'));
      await pulsar(boton('No'));

      expect(boton('Retirar calibración')).toBeTruthy();
      http.expectNone({ method: 'DELETE' });
    });

    it('una retirada se mira y no se cambia: sin guardar ni retirar, y con los campos apagados', async () => {
      await abrir({ ...TERMOHIGROMETRO, activa: false });

      expect(raiz().querySelector('[data-retirada]')!.textContent).toContain('está retirada');
      expect(guardar()).toBeUndefined();
      expect(boton('Retirar calibración')).toBeUndefined();
      expect(raiz().querySelector<HTMLInputElement>('#nombreCalibracion')!.disabled).toBe(true);
      expect(raiz().querySelector<HTMLTextAreaElement>('#metodo')!.disabled).toBe(true);
      expect(raiz().querySelector('[data-anadir-parametro-bloque]')).toBeNull();
    });

    it('al pasar de una retirada a una vigente, el editor reutilizado vuelve a dejar escribir', async () => {
      const retirada = { ...TERMOHIGROMETRO, id: 'cal-retirada', activa: false, tipos: [] };

      fixture.componentRef.setInput('id', retirada.id);
      await abrirLaCalibracion(fixture, http, retirada);
      expect(raiz().querySelector<HTMLInputElement>('#nombreCalibracion')!.disabled).toBe(true);

      // Atrás o adelante en el navegador: el router cambia el identificador y conserva el componente.
      fixture.componentRef.setInput('id', ID_TERMOHIGROMETRO);
      await responderA(
        fixture,
        http,
        urlCalibracionDelCatalogo(ID_TERMOHIGROMETRO),
        TERMOHIGROMETRO,
      );
      await responderA(fixture, http, urlPatronesDeLaCalibracion(ID_TERMOHIGROMETRO), []);
      await atenderRecargas();

      expect(raiz().querySelector<HTMLInputElement>('#nombreCalibracion')!.disabled).toBe(false);
      expect(raiz().querySelector<HTMLTextAreaElement>('#metodo')!.disabled).toBe(false);
      expect(guardar()).toBeDefined();
    });
  });

  describe('las rutas', () => {
    const rutas = () => readFileSync(resolve(process.cwd(), 'src/app/app.routes.ts'), 'utf8');
    const bloque = (ruta: string) => {
      const desde = rutas().slice(rutas().indexOf(`path: '${ruta}'`));

      return desde.slice(0, desde.indexOf('},'));
    };

    it('el editor exige equipment.write, la que el backend pide para escribir una calibración', () => {
      expect(bloque('catalogo/calibraciones/:id')).toContain(
        "requiereAutoridad('equipment.write')",
      );
    });

    it('la ruta vieja de la calibración de un tipo lleva a la lista', () => {
      expect(bloque('catalogo/tipos/:id/calibracion')).toContain(
        "redirectTo: 'catalogo/calibraciones'",
      );
    });
  });
});

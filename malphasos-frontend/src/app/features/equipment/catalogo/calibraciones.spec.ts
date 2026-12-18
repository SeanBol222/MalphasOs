import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { asentar, responderA } from '../../../../testing/pantalla';
import {
  esperarPieAlFondo,
  esperarPieDeTinta,
  pieDeTinta,
} from '../../../../testing/pie-de-ventana';
import { botonPorDefecto, esperarCampoYLuegoElPie } from '../../../../testing/orden-del-pie';
import {
  ID_BASCULA,
  RESUMENES,
  URL_CALIBRACIONES,
} from '../../../../testing/plantilla-de-calibracion';
import { AccionDelCatalogo } from './accion-del-catalogo';
import { Calibraciones } from './calibraciones';

@Component({ selector: 'app-pagina-falsa', template: '' })
class PaginaFalsa {}

const URL_CONTEOS = 'http://localhost:8081/v1/api/catalog/counts';

/**
 * Catálogo › Calibraciones (V75, maquetas «Cal-A-Lista», «Cal-A-Nueva» y «Cal-A-Duplicar» del
 * 2026-12-14): la lista por familia, el alta en una ventana que no guarda nada y «Duplicar» en otra, con
 * el marco de «Añadir equipos». Montada sola, sin el Catálogo: el botón de alta lo pinta ella.
 */
describe('Calibraciones', () => {
  let fixture: ComponentFixture<Calibraciones>;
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
    fixture = TestBed.createComponent(Calibraciones);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const fila = (id: string) => raiz().querySelector<HTMLElement>(`[data-calibracion="${id}"]`)!;
  const boton = (texto: string, dentro: ParentNode = raiz()) =>
    [...dentro.querySelectorAll('button')].find(
      (b) => b.textContent?.replace(/\s+/g, ' ').trim() === texto,
    ) as HTMLButtonElement;
  const dialogo = () => raiz().querySelector<HTMLElement>('[role="dialog"]');

  async function abrir(lista: object[] = RESUMENES) {
    fixture.detectChanges();
    await responderA(fixture, http, URL_CALIBRACIONES, lista);
    await responderA(fixture, http, URL_CONTEOS, { tipos: 247 });
  }

  async function pulsar(el: HTMLElement) {
    el.click();
    await asentar(fixture);
  }

  async function escribir(el: HTMLInputElement, valor: string) {
    el.value = valor;
    el.dispatchEvent(new Event('input'));
    await asentar(fixture);
  }

  describe('la lista', () => {
    it('va por familia, cada una con el informe que saca, y en su orden', async () => {
      await abrir();

      const familias = [...raiz().querySelectorAll('[data-familia]')];

      expect(familias.map((f) => f.querySelector('h3')!.textContent!.trim())).toEqual([
        'Balanzas, básculas y grameras',
        'Termohigrómetros y termómetros',
      ]);
      expect(familias[0].textContent).toContain(
        'Informe con el plato de las posiciones y la repetibilidad en columnas',
      );
      expect(familias[1].textContent).toContain('Informe por comparación contra el patrón');
      expect(familias[0].querySelectorAll('tbody tr').length).toBe(2);
      expect(familias[1].querySelectorAll('tbody tr').length).toBe(2);
    });

    it('cada fila dice sus parámetros, sus tipos y sus patrones; «Sin patrones» en rojo', async () => {
      await abrir();

      expect(fila(ID_BASCULA).textContent).toContain('Masa · kg');
      expect(fila(ID_BASCULA).textContent).toContain('Báscula digital de piso');
      // En una balanza los patrones son pesas.
      expect(fila(ID_BASCULA).textContent).toContain('3 pesas');
      expect(fila('cal-termohigrometro').textContent).toContain('Humedad relativa · %HR');
      expect(fila('cal-termohigrometro').textContent).toContain('1 patrón');
      const sinPatrones = fila('cal-gramera').querySelector('[data-sin-patrones]')!;

      expect(sinPatrones.textContent!.trim()).toBe('Sin patrones');
      expect(sinPatrones.className).toContain('text-accent-700');
      expect(fila('cal-infrarrojo').querySelector('[data-sin-tipos]')!.textContent!.trim()).toBe(
        'Ningún tipo todavía',
      );
    });

    it('«Editar» es un enlace en negrita al editor y «Duplicar» un botón normal, como en Protocolos', async () => {
      await abrir();

      const editar = fila(ID_BASCULA).querySelector<HTMLAnchorElement>('[data-editar]')!;
      const duplicar = fila(ID_BASCULA).querySelector<HTMLButtonElement>('[data-duplicar]')!;

      expect(editar.tagName).toBe('A');
      expect(editar.getAttribute('href')).toBe(`/catalogo/calibraciones/${ID_BASCULA}`);
      expect(editar.className).toContain('font-semibold');
      expect(editar.className).toContain('underline');
      expect(duplicar.tagName).toBe('BUTTON');
      expect(duplicar.className).not.toContain('font-semibold');
      expect(duplicar.className).toContain('underline');
      expect(duplicar.getAttribute('aria-label')).toBe('Duplicar Báscula de piso, 40 a 120 kg');
    });

    it('el pie dice cuántas calibraciones hay y cuántos tipos de cuántos se calibran', async () => {
      await abrir();

      expect(raiz().querySelector('[data-pie]')!.textContent!.trim()).toBe(
        '4 calibraciones · 5 de 247 tipos de equipo se calibran',
      );
    });

    it('sin el conteo de tipos, el pie dice solo cuántas calibraciones hay', async () => {
      fixture.detectChanges();
      await responderA(fixture, http, URL_CALIBRACIONES, RESUMENES);
      http.expectOne(URL_CONTEOS).flush(null, { status: 500, statusText: 'Server Error' });
      await asentar(fixture);

      expect(raiz().querySelector('[data-pie]')!.textContent!.trim()).toBe('4 calibraciones');
    });

    it('con una sola calibración de balanzas y una pesa, lo dice en singular', async () => {
      const [balanza] = RESUMENES.filter((c) => c.familia === 'BALANZAS');
      await abrir([{ ...balanza, patrones: 1 }]);

      expect(raiz().querySelector('[data-pie]')!.textContent!.trim()).toMatch(/^1 calibración ·/);
      expect(raiz().textContent).toMatch(/1 pesa(?!s)/);
    });

    it('duplicar pide un nombre propio, no vacío ni repetido, y lo manda recortado', async () => {
      await abrir();
      const [primera] = RESUMENES;
      const duplicarla = [...raiz().querySelectorAll<HTMLButtonElement>('button')].find(
        (b) => b.textContent?.trim() === 'Duplicar',
      )!;
      await pulsar(duplicarla);
      const casilla = raiz().querySelector<HTMLInputElement>('#nombreDeLaCopia')!;
      const duplicar = () =>
        [...raiz().querySelectorAll<HTMLButtonElement>('[data-ventana-duplicar] button')].find(
          (b) => b.textContent?.trim() === 'Duplicar y abrir la copia',
        )!;

      await escribir(casilla, '   ');
      expect(duplicar().disabled).toBe(true);
      await escribir(casilla, ` ${RESUMENES[1].nombre} `);
      expect(duplicar().disabled).toBe(true);

      await escribir(casilla, '  Copia nueva  ');
      await pulsar(duplicar());
      const peticion = http.expectOne((p) => p.method === 'POST' && p.url.endsWith('/copies'));
      expect(peticion.request.url).toContain(`/${primera.id}/copies`);
      expect(peticion.request.body).toEqual({ nombre: 'Copia nueva' });
      peticion.flush({ ...primera, id: 'cal-copia' });
      await asentar(fixture);
      http.match(URL_CALIBRACIONES).forEach((p) => p.flush(RESUMENES));
      await asentar(fixture);
    });

    it('la ventana de duplicar lleva el pie de tinta: «Cancelar» claro y duplicar en rojo (2026-12-17)', async () => {
      await abrir();
      await pulsar(
        [...raiz().querySelectorAll<HTMLButtonElement>('button')].find(
          (b) => b.textContent?.trim() === 'Duplicar',
        )!,
      );

      esperarPieDeTinta(raiz().querySelector('[data-ventana-duplicar]')!, {
        principal: 'Duplicar y abrir la copia',
        claros: ['Cancelar'],
        iconos: {
          Cancelar: 'x',
          'Duplicar y abrir la copia': 'copiar',
        },
      });
      esperarPieAlFondo(
        pieDeTinta(raiz().querySelector('[data-ventana-duplicar]')!, 'Duplicar y abrir la copia'),
      );
    });

    it('una familia sin calibraciones lo dice', async () => {
      await abrir(RESUMENES.filter((c) => c.familia === 'TERMOMETRIA'));

      expect(
        raiz().querySelector('[data-familia="BALANZAS"] [data-familia-vacia]')!.textContent,
      ).toContain('Ninguna calibración de esta familia todavía.');
    });

    it('si la lista no llega se dice, y no se pinta una lista vacía', async () => {
      fixture.detectChanges();
      await responderA(
        fixture,
        http,
        URL_CALIBRACIONES,
        { code: 'x' },
        {
          status: 500,
          statusText: 'Server Error',
        },
      );
      await responderA(fixture, http, URL_CONTEOS, { tipos: 247 });

      expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
      expect(raiz().querySelector('[data-familia]')).toBeNull();
    });
  });

  describe('«Nueva calibración»', () => {
    async function abrirLaVentana() {
      await abrir();
      const nueva = raiz().querySelector<HTMLButtonElement>('[data-nueva]')!;

      nueva.focus();
      await pulsar(nueva);

      return nueva;
    }

    const nombre = () => raiz().querySelector<HTMLInputElement>('#nuevaCalibracionNombre')!;
    const familia = (codigo: string) =>
      raiz().querySelector<HTMLInputElement>(`[data-familia="${codigo}"] input[type="radio"]`)!;

    it('es una ventana con el foco atrapado, que empieza en la cruz', async () => {
      await abrirLaVentana();

      expect(dialogo()!.getAttribute('aria-modal')).toBe('true');
      expect(dialogo()!.hasAttribute('cdktrapfocus')).toBe(true);
      expect(dialogo()!.getAttribute('aria-labelledby')).toBe('nueva-calibracion-titulo');
      expect(document.activeElement).toBe(dialogo()!.querySelector('[data-cerrar]'));
    });

    it('Escape la cierra y el foco vuelve al botón que la abrió', async () => {
      const nueva = await abrirLaVentana();

      dialogo()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      await asentar(fixture);

      expect(dialogo()).toBeNull();
      expect(document.activeElement).toBe(nueva);
    });

    it('pide nombre y familia, las dos con su asterisco, y dice que la familia no cambia', async () => {
      await abrirLaVentana();

      expect(nombre().getAttribute('aria-required')).toBe('true');
      expect(dialogo()!.querySelector('[role="radiogroup"]')!.getAttribute('aria-required')).toBe(
        'true',
      );
      expect(dialogo()!.textContent).toContain('La familia no se puede cambiar después');
      expect(dialogo()!.textContent).toContain('Nada se guarda hasta «Guardar calibración».');
      expect(boton('Continuar').disabled).toBe(true);

      await escribir(nombre(), 'Báscula de piso, 40 a 120 kg (2)');
      expect(boton('Continuar').disabled).toBe(true);
      await pulsar(familia('BALANZAS'));
      expect(boton('Continuar').disabled).toBe(false);
    });

    it('el pie es de tinta: el aviso en claro, «Cancelar» claro y «Continuar» en rojo (2026-12-17)', async () => {
      await abrirLaVentana();

      const pie = esperarPieDeTinta(dialogo()!, {
        principal: 'Continuar',
        claros: ['Cancelar'],
        iconos: {
          Cancelar: 'x',
          Continuar: 'flecha',
        },
      });
      esperarPieAlFondo(pieDeTinta(dialogo()!, 'Continuar'));

      expect(pie.textContent).toContain('Nada se guarda hasta «Guardar calibración».');
      expect(pie.querySelector(':scope > span')!.textContent).toContain('Nada se guarda');
      // Apagado hasta tener nombre y familia: en el gris que se lee sobre la tinta.
      expect(boton('Continuar').disabled).toBe(true);
    });

    it('«Continuar» pasó al final y sigue siendo el que envía Intro; el tabulador va del nombre a «Cancelar» y luego a «Continuar» (QA, 2026-12-18)', async () => {
      await abrirLaVentana();
      await escribir(nombre(), 'Báscula de piso, 40 a 120 kg (2)');
      await pulsar(familia('BALANZAS'));

      expect(nombre().form).not.toBeNull();
      expect(botonPorDefecto(nombre().form!)).toBe(boton('Continuar'));
      expect(boton('Continuar').disabled).toBe(false);
      esperarCampoYLuegoElPie(dialogo()!, nombre(), [boton('Cancelar'), boton('Continuar')]);
    });

    it('cada familia dice con qué nace, y la elegida se pone en tinta', async () => {
      await abrirLaVentana();

      const balanzas = dialogo()!.querySelector<HTMLElement>('[data-familia="BALANZAS"]')!;

      expect(balanzas.textContent).toContain('Nace con Masa');
      expect(balanzas.className).toContain('has-[:checked]:bg-ink');
      expect(dialogo()!.querySelector('[data-familia="TERMOMETRIA"]')!.textContent).toContain(
        'La humedad relativa se añade con un clic.',
      );
    });

    it('un nombre que ya tiene otra vigente se avisa sin distinguir mayúsculas ni espacios', async () => {
      await abrirLaVentana();
      await pulsar(familia('TERMOMETRIA'));
      await escribir(nombre(), ' TERMOHIGRÓMETRO ');

      expect(dialogo()!.querySelector('[data-repetido]')!.textContent).toContain(
        'Ya hay una calibración vigente con ese nombre',
      );
      expect(boton('Continuar').disabled).toBe(true);
    });

    it('sin nombre no se continúa, aunque la familia esté elegida', async () => {
      await abrirLaVentana();
      await pulsar(familia('TERMOMETRIA'));
      await escribir(nombre(), '   ');

      expect(boton('Continuar').disabled).toBe(true);
    });

    it('las tildes sí distinguen, como en el servidor: sin la suya es otro nombre', async () => {
      await abrirLaVentana();
      await pulsar(familia('TERMOMETRIA'));
      await escribir(nombre(), 'Termohigrometro');

      expect(dialogo()!.querySelector('[data-repetido]')).toBeNull();
      expect(boton('Continuar').disabled).toBe(false);
    });

    it('«Continuar» no guarda nada: abre el editor con la familia y el nombre', async () => {
      await abrirLaVentana();
      await escribir(nombre(), ' Báscula de gancho ');
      await pulsar(familia('BALANZAS'));
      await pulsar(boton('Continuar'));

      http.expectNone({ method: 'POST' });
      expect(TestBed.inject(Router).url).toBe(
        '/catalogo/calibraciones/nueva?familia=BALANZAS&nombre=B%C3%A1scula%20de%20gancho',
      );
    });
  });

  describe('«Duplicar»', () => {
    async function abrirLaVentana() {
      await abrir();
      const duplicar = fila(ID_BASCULA).querySelector<HTMLButtonElement>('[data-duplicar]')!;

      duplicar.focus();
      await pulsar(duplicar);

      return duplicar;
    }

    const nombre = () => raiz().querySelector<HTMLInputElement>('#nombreDeLaCopia')!;

    it('se titula con la original, propone un nombre y dice qué se copia y qué no', async () => {
      await abrirLaVentana();

      expect(dialogo()!.querySelector('h2')!.textContent!.trim()).toBe(
        'Duplicar «Báscula de piso, 40 a 120 kg»',
      );
      expect(nombre().value).toBe('Báscula de piso, 40 a 120 kg (copia)');
      expect(nombre().getAttribute('aria-required')).toBe('true');
      const copia = dialogo()!.querySelector('[data-que-se-copia]')!.textContent!;

      expect(copia).toContain('Se copia: la familia, el método, los parámetros');
      expect(copia).toContain('No se copia: los tipos de equipo.');
      expect(dialogo()!.hasAttribute('cdktrapfocus')).toBe(true);
      expect(document.activeElement).toBe(dialogo()!.querySelector('[data-cerrar]'));
    });

    it('crea la copia en el servidor y la abre', async () => {
      await abrirLaVentana();
      await escribir(nombre(), 'Báscula análoga de piso, 20 a 120 kg');
      await pulsar(boton('Duplicar y abrir la copia'));

      const peticion = http.expectOne({
        method: 'POST',
        url: `${URL_CALIBRACIONES}/${ID_BASCULA}/copies`,
      });

      expect(peticion.request.body).toEqual({ nombre: 'Báscula análoga de piso, 20 a 120 kg' });
      peticion.flush({ id: 'cal-copia', nombre: 'Báscula análoga de piso, 20 a 120 kg' });
      await asentar(fixture);
      http.match(URL_CALIBRACIONES).forEach((p) => p.flush(RESUMENES));
      await asentar(fixture);

      expect(TestBed.inject(Router).url).toBe('/catalogo/calibraciones/cal-copia');
    });

    it('un nombre repetido que el servidor rechaza se dice y la ventana sigue abierta', async () => {
      await abrirLaVentana();
      await escribir(nombre(), 'Otra báscula');
      await pulsar(boton('Duplicar y abrir la copia'));
      http
        .expectOne({ method: 'POST', url: `${URL_CALIBRACIONES}/${ID_BASCULA}/copies` })
        .flush(
          { code: 'ERR_EQUIPMENT_028', message: 'x', details: [] },
          { status: 409, statusText: 'Conflict' },
        );
      await asentar(fixture);

      const fallo = dialogo()!.querySelector<HTMLElement>('[data-fallo]')!;
      expect(fallo.textContent).toContain('Ya hay una calibración vigente con ese nombre');
      // Encima del pie, fuera de lo que se desplaza, con un tope de alto y su propio desplazamiento:
      // con muchos detalles no saca el pie de la pantalla (2026-12-18).
      expect(fallo.parentElement!.closest('.overflow-y-auto')).toBeNull();
      expect(fallo.nextElementSibling!.classList).toContain('pie-de-ventana');
      expect(fallo.className.split(' ')).toEqual(
        expect.arrayContaining(['max-h-[35dvh]', 'overflow-y-auto', 'shrink-0']),
      );
    });

    it('«Duplicar y abrir la copia» pasó al final y sigue siendo el que envía Intro; el tabulador va del nombre a «Cancelar» y luego a él (QA, 2026-12-18)', async () => {
      await abrirLaVentana();
      await escribir(nombre(), 'Báscula análoga de piso, 20 a 120 kg');
      const principal = boton('Duplicar y abrir la copia');

      expect(botonPorDefecto(nombre().form!)).toBe(principal);
      esperarCampoYLuegoElPie(dialogo()!, nombre(), [boton('Cancelar'), principal]);

      nombre().form!.requestSubmit();
      await asentar(fixture);
      http
        .expectOne({ method: 'POST', url: `${URL_CALIBRACIONES}/${ID_BASCULA}/copies` })
        .flush({ id: 'cal-copia', nombre: 'Báscula análoga de piso, 20 a 120 kg' });
      await asentar(fixture);
      http.match(URL_CALIBRACIONES).forEach((p) => p.flush(RESUMENES));
      await asentar(fixture);
    });

    it('«Cancelar» la cierra sin copiar y devuelve el foco a «Duplicar»', async () => {
      const duplicar = await abrirLaVentana();

      await pulsar(boton('Cancelar'));

      expect(dialogo()).toBeNull();
      expect(document.activeElement).toBe(duplicar);
      http.expectNone({ method: 'POST' });
    });
  });
});

describe('Calibraciones dentro del Catálogo', () => {
  it('pone «Nueva calibración» arriba, que abre la ventana, y la quita al salir', async () => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        provideRouter([{ path: 'catalogo/calibraciones/:id', component: PaginaFalsa }]),
        AccionDelCatalogo,
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    const accion = TestBed.inject(AccionDelCatalogo);
    const fixture = TestBed.createComponent(Calibraciones);
    fixture.detectChanges();
    await responderA(fixture, http, URL_CALIBRACIONES, RESUMENES);
    await responderA(fixture, http, URL_CONTEOS, { tipos: 247 });

    expect(accion.accion()?.etiqueta).toBe('Nueva calibración');
    accion.accion()!.pulsar();
    await asentar(fixture);
    expect((fixture.nativeElement as HTMLElement).querySelector('[role="dialog"]')).not.toBeNull();

    fixture.destroy();
    expect(accion.accion()).toBeNull();
    http.verify();
  });
});

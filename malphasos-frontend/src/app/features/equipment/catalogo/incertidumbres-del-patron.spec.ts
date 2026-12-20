import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { asentar, responderA } from '../../../../testing/pantalla';
import { ID_CELSIUS, URL_PATRONES } from '../../../../testing/catalogo';
import {
  ID_KG,
  PATRONES_CON_INCERTIDUMBRE,
  responderALasUnidades,
  URL_INCERTIDUMBRES,
} from '../../../../testing/plantilla-de-calibracion';
import { IncertidumbresDelPatron } from './incertidumbres-del-patron';

@Component({ selector: 'app-patrones-falso', template: '' })
class PatronesFalso {}

/**
 * La incertidumbre del certificado de un equipo patrón (V70, 2026-12-10), una por unidad. Los datos de
 * prueba traen pat1 con U en kg, pat2 con U en °C, y pat3 retirado y sin ninguna.
 */
describe('Incertidumbres de un equipo patron', () => {
  let fixture: ComponentFixture<IncertidumbresDelPatron>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        provideRouter([{ path: 'catalogo/patrones', component: PatronesFalso }]),
      ],
    });
    fixture = TestBed.createComponent(IncertidumbresDelPatron);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const campo = (etiqueta: string) =>
    raiz().querySelector<HTMLInputElement>(`[aria-label="${etiqueta}"]`)!;
  const boton = (texto: string) =>
    [...raiz().querySelectorAll('button')].find(
      (b) => b.textContent?.replace(/\s+/g, ' ').trim() === texto,
    ) as HTMLButtonElement;
  const guardar = () => boton('Guardar');
  const problemas = () => raiz().querySelector('[data-problemas]')?.textContent ?? '';
  const filas = () => raiz().querySelectorAll('[data-incertidumbre]');

  async function abrir(id: string, patrones: object[] = PATRONES_CON_INCERTIDUMBRE) {
    fixture.componentRef.setInput('id', id);
    fixture.detectChanges();
    const patron = patrones.find((p) => (p as { id: string }).id === id);

    // El servidor responde por ese patron, no por toda la lista; si no existe, 404.
    await responderA(
      fixture,
      http,
      `${URL_PATRONES}/${id}`,
      patron ?? { code: 'ERR_EQUIPMENT_017' },
      patron ? undefined : { status: 404, statusText: 'Not Found' },
    );
    await responderALasUnidades(fixture, http);
  }

  async function escribir(el: HTMLInputElement, valor: string) {
    el.value = valor;
    el.dispatchEvent(new Event('input'));
    await asentar(fixture);
  }

  async function elegirUnidad(valor: string) {
    const selector = raiz().querySelector<HTMLSelectElement>('#unidadNueva')!;

    selector.value = valor;
    selector.dispatchEvent(new Event('change'));
    await asentar(fixture);
  }

  /** Atiende las recargas del catálogo que dispara una escritura, en rondas, como las demás pantallas. */
  async function atenderRecargas() {
    for (let ronda = 0; ronda < 3; ronda += 1) {
      await asentar(fixture);
      http.match(`${URL_PATRONES}/pat1`).forEach((p) => p.flush(PATRONES_CON_INCERTIDUMBRE[0]));
    }
    await asentar(fixture);
  }

  it('pinta el patron, su certificado y lo que declara, con coma decimal', async () => {
    await abrir('pat1');

    expect(raiz().querySelector('h1')!.textContent).toBe('Juego de pesas clase F1');
    const ficha = raiz().querySelector('[data-ficha]')!.textContent!;

    expect(ficha).toContain('Kern');
    expect(ficha).toContain('Serie KF1-2024-118');
    expect(ficha).toContain('Certificado CAL-2026-0412');
    expect(ficha).toContain('vence el 30 abr 2099');
    expect(filas().length).toBe(1);
    expect(campo('U en kg').value).toBe('0,002');
    expect(campo('k en kg').value).toBe('2');
    expect(filas()[0].textContent).toContain('Masa');
  });

  it('el aviso de que sin incertidumbre no se calibra va en el recuadro rojo claro de la maqueta', async () => {
    await abrir('pat1');

    const aviso = raiz().querySelector<HTMLElement>('[data-aviso-sin-incertidumbre]')!;

    expect(aviso.textContent).toContain('Sin incertidumbre, un patrón no sirve para calibrar');
    expect(aviso.className).toContain('bg-accent-100');
    expect(aviso.className).toContain('border-accent-700');
  });

  it('el asterisco de las cabeceras no se lee, y la lista de lo que falta no es un aviso vivo', async () => {
    await abrir('pat1');
    for (const th of raiz().querySelectorAll('th')) {
      const copia = th.cloneNode(true) as HTMLElement;

      copia.querySelectorAll('[aria-hidden="true"]').forEach((e) => e.remove());
      expect(copia.textContent, th.outerHTML).not.toContain('*');
    }

    await escribir(campo('U en kg'), '0');
    expect(raiz().querySelector('[data-problemas]')!.getAttribute('role')).toBeNull();
    expect(raiz().querySelector('[data-aviso-de-faltas]')!.textContent).toContain(
      'Para guardar falta 1 cosa.',
    );
  });

  it('lo obligatorio se marca con asterisco y aria-required', async () => {
    await abrir('pat1');

    expect(campo('U en kg').getAttribute('aria-required')).toBe('true');
    expect(campo('k en kg').getAttribute('aria-required')).toBe('true');
    expect(raiz().querySelector('thead')!.textContent).toContain('*');
    expect(raiz().textContent).toContain('son obligatorios');
  });

  it('explica en que unidad se escribe la U y que cambiar el certificado las borra', async () => {
    await abrir('pat1');

    expect(raiz().textContent).toContain('si el certificado de una pesa da 2 g y se usa en kg');
    expect(raiz().textContent).toContain('estas incertidumbres se borran');
  });

  it('una unidad no se ofrece dos veces: la que ya tiene fila no esta entre las opciones', async () => {
    await abrir('pat1');
    const opciones = [...raiz().querySelectorAll('#unidadNueva option')].map((o) =>
      o.textContent?.trim(),
    );

    expect(opciones).not.toContain('kg · Masa');
    expect(opciones).toContain('°C · Temperatura');
  });

  it('añadir una unidad crea su fila con k = 2, y se guarda la lista entera', async () => {
    await abrir('pat1');
    expect(boton('Añadir').disabled).toBe(true);

    await elegirUnidad(ID_CELSIUS);
    boton('Añadir').click();
    await asentar(fixture);

    expect(campo('k en °C').value).toBe('2');
    // Sin la U de la fila nueva todavia no se guarda.
    expect(guardar().disabled).toBe(true);
    expect(problemas()).toContain('La incertidumbre U en °C');

    await escribir(campo('U en °C'), '0,3');
    guardar().click();
    await asentar(fixture);

    const peticion = http.expectOne({ method: 'PATCH', url: URL_INCERTIDUMBRES('pat1') });

    expect(peticion.request.body).toEqual({
      incertidumbres: [
        { idUnidad: ID_KG, incertidumbre: 0.002, factorCobertura: 2 },
        { idUnidad: ID_CELSIUS, incertidumbre: 0.3, factorCobertura: 2 },
      ],
    });
    peticion.flush(PATRONES_CON_INCERTIDUMBRE[0]);
    await atenderRecargas();

    expect(TestBed.inject(Router).url).toBe('/catalogo/patrones');
  });

  it('un k con coma decimal viaja como el número que dice, no como NaN (QA)', async () => {
    await abrir('pat1');
    await elegirUnidad(ID_CELSIUS);
    boton('Añadir').click();
    await asentar(fixture);
    await escribir(campo('U en °C'), '0,3');
    await escribir(campo('k en °C'), '2,25');
    guardar().click();
    await asentar(fixture);

    const peticion = http.expectOne({ method: 'PATCH', url: URL_INCERTIDUMBRES('pat1') });
    expect(peticion.request.body.incertidumbres[1]).toEqual({
      idUnidad: ID_CELSIUS,
      incertidumbre: 0.3,
      factorCobertura: 2.25,
    });
    peticion.flush(PATRONES_CON_INCERTIDUMBRE[0]);
    await atenderRecargas();
  });

  it('quitar la unica unidad y guardar manda la lista vacia, que las quita todas', async () => {
    await abrir('pat1');
    (raiz().querySelector('[aria-label="Quitar kg"]') as HTMLButtonElement).click();
    await asentar(fixture);

    expect(raiz().querySelector('[data-sin-incertidumbres]')).not.toBeNull();
    guardar().click();
    await asentar(fixture);

    const peticion = http.expectOne({ method: 'PATCH', url: URL_INCERTIDUMBRES('pat1') });

    expect(peticion.request.body).toEqual({ incertidumbres: [] });
    peticion.flush({ ...PATRONES_CON_INCERTIDUMBRE[0], incertidumbres: [] });
    await atenderRecargas();
  });

  it('una U en cero, un k menor que 1 o con tres decimales no se aceptan', async () => {
    await abrir('pat1');

    for (const malo of ['0', '-1', 'x', '0,1234567']) {
      await escribir(campo('U en kg'), malo);
      expect(guardar().disabled, `U ${malo}`).toBe(true);
    }
    await escribir(campo('U en kg'), '0,002');
    expect(guardar().disabled).toBe(false);

    for (const malo of ['0,5', '0', '2,555', '100']) {
      await escribir(campo('k en kg'), malo);
      expect(guardar().disabled, `k ${malo}`).toBe(true);
    }
    await escribir(campo('k en kg'), '2,45');
    expect(guardar().disabled).toBe(false);
  });

  it('un patron sin incertidumbres lo dice, y se guarda sin nada', async () => {
    await abrir('pat2', [
      { ...PATRONES_CON_INCERTIDUMBRE[1], incertidumbres: [] },
      ...PATRONES_CON_INCERTIDUMBRE,
    ]);

    expect(raiz().querySelector('[data-sin-incertidumbres]')).not.toBeNull();
    expect(raiz().textContent).toContain('Sin incertidumbre, un patrón no sirve para calibrar');
  });

  it('un patron retirado se ve, pero no se toca', async () => {
    await abrir('pat3');

    expect(raiz().querySelector('[data-retirado]')!.textContent).toContain('retirado');
    expect(raiz().querySelector('#unidadNueva')).toBeNull();
    expect(guardar().disabled).toBe(true);
  });

  it('un retirado con incertidumbres declaradas las muestra sin poder cambiarlas', async () => {
    await abrir('pat3', [
      {
        ...PATRONES_CON_INCERTIDUMBRE[2],
        incertidumbres: [{ idUnidad: ID_KG, incertidumbre: 0.5, factorCobertura: 2 }],
      },
    ]);

    expect(campo('U en kg').value).toBe('0,5');
    expect(campo('U en kg').disabled).toBe(true);
    expect(raiz().querySelector('[aria-label="Quitar kg"]')).toBeNull();
    expect(guardar().disabled).toBe(true);
  });

  it('un patron que no existe lo dice', async () => {
    await abrir('no-existe');

    expect(raiz().querySelector('[data-no-existe]')).not.toBeNull();
  });

  it('un fallo al traer el patron se dice como fallo, no como «no existe»', async () => {
    fixture.componentRef.setInput('id', 'pat1');
    fixture.detectChanges();
    await responderA(
      fixture,
      http,
      `${URL_PATRONES}/pat1`,
      { code: 'x' },
      { status: 500, statusText: 'Server Error' },
    );
    await responderALasUnidades(fixture, http);

    expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
    expect(raiz().querySelector('[data-no-existe]')).toBeNull();
    expect(raiz().querySelector('form')).toBeNull();
  });

  it('un 404 dice que no existe y no repite el error', async () => {
    await abrir('no-existe');

    expect(raiz().querySelector('[data-no-existe]')).not.toBeNull();
    expect(raiz().querySelector('[role="alert"]')).toBeNull();
  });

  describe('lo que dice el servidor cuando la consulta se repite', () => {
    const otraU = { ...PATRONES_CON_INCERTIDUMBRE[0] };

    beforeEach(() => {
      otraU.incertidumbres = [{ idUnidad: ID_KG, incertidumbre: 0.009, factorCobertura: 2 }];
    });

    async function repetir() {
      void TestBed.inject(QueryClient).invalidateQueries({ queryKey: ['catalogo'] });
      await asentar(fixture);
      http.match(`${URL_PATRONES}/pat1`).forEach((p) => p.flush(otraU));
      await asentar(fixture);
    }

    it('si nadie ha escrito, las filas se rellenan con lo nuevo', async () => {
      await abrir('pat1');
      expect(campo('U en kg').value).toBe('0,002');

      await repetir();
      expect(campo('U en kg').value).toBe('0,009');
    });

    it('si ya se escribio, lo escrito manda', async () => {
      await abrir('pat1');
      await escribir(campo('U en kg'), '0,5');

      await repetir();
      expect(campo('U en kg').value).toBe('0,5');
    });
  });

  it('un rechazo del servidor se dice, con su causa, y deja lo escrito', async () => {
    await abrir('pat1');
    await escribir(campo('U en kg'), '0,5');
    guardar().click();
    await asentar(fixture);

    http.expectOne({ method: 'PATCH', url: URL_INCERTIDUMBRES('pat1') }).flush(
      {
        code: 'ERR_EQUIPMENT_007',
        message: 'Invalid equipment data',
        details: [
          'El equipo patrón «Juego de pesas clase F1» está retirado: no se le declaran incertidumbres',
        ],
      },
      { status: 400, statusText: 'Bad Request' },
    );
    await asentar(fixture);

    const fallo = raiz().querySelector('[data-fallo]')!;

    expect(fallo.getAttribute('role')).toBe('alert');
    expect(fallo.textContent).toContain('Revise los datos del equipo.');
    expect(fallo.textContent).toContain('está retirado');
    expect(campo('U en kg').value).toBe('0,5');
    expect(TestBed.inject(Router).url).toBe('/');
  });

  it('un patron que ya no existe en el servidor se traduce', async () => {
    await abrir('pat1');
    guardar().click();
    await asentar(fixture);

    http
      .expectOne({ method: 'PATCH', url: URL_INCERTIDUMBRES('pat1') })
      .flush(
        { code: 'ERR_EQUIPMENT_017', message: 'x', details: ['x'] },
        { status: 404, statusText: 'Not Found' },
      );
    await asentar(fixture);

    expect(raiz().querySelector('[data-fallo]')!.textContent).toContain(
      'Ese equipo patrón no existe.',
    );
  });

  it('la pagina exige equipment.write, la que el backend pide para declarar incertidumbres', () => {
    // Mismo criterio que autoridades.spec: se lee el fuente de las rutas, y esa otra prueba comprueba que
    // la autoridad exista en el realm.
    const rutas = readFileSync(resolve(process.cwd(), 'src/app/app.routes.ts'), 'utf8');
    const bloque = rutas.slice(rutas.indexOf("path: 'catalogo/patrones/:id/incertidumbres'"));

    expect(bloque.slice(0, bloque.indexOf('},'))).toContain("requiereAutoridad('equipment.write')");
  });
});

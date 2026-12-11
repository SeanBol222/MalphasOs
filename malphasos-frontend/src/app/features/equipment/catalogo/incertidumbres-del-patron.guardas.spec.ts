import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { asentar, responderA } from '../../../../testing/pantalla';
import {
  ID_CELSIUS,
  URL_MAGNITUDES,
  URL_PATRONES,
  URL_UNIDADES_DE,
} from '../../../../testing/catalogo';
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
 * Lo que la bateria de las incertidumbres no ejercia, hallado por mutacion (QA, 2026-12-10): el tope de
 * cincuenta, la recarga del catalogo al guardar, el punto como decimal, un 409 y las guardas del componente
 * de un patron retirado.
 */
describe('Incertidumbres de un equipo patron: guardas', () => {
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
  const interno = () =>
    fixture.componentInstance as unknown as {
      anadir(): void;
      unidadNueva: { set(valor: string): void };
      filas: { length: number };
    };

  async function abrir(id: string, patrones: object[] = PATRONES_CON_INCERTIDUMBRE) {
    fixture.componentRef.setInput('id', id);
    fixture.detectChanges();
    await responderA(
      fixture,
      http,
      `${URL_PATRONES}/${id}`,
      patrones.find((p) => (p as { id: string }).id === id)!,
    );
    await responderALasUnidades(fixture, http);
  }

  async function escribir(el: HTMLInputElement, valor: string) {
    el.value = valor;
    el.dispatchEvent(new Event('input'));
    await asentar(fixture);
  }

  async function recargas(urls: string[]) {
    const salieron: Record<string, number> = {};

    for (let ronda = 0; ronda < 5; ronda += 1) {
      await asentar(fixture);
      for (const url of urls) {
        const pendientes = http.match(url);

        salieron[url] = (salieron[url] ?? 0) + pendientes.length;
        pendientes.forEach((p) =>
          p.flush(PATRONES_CON_INCERTIDUMBRE.find((q) => url.endsWith(`/${q.id}`)) ?? []),
        );
      }
    }
    await asentar(fixture);

    return salieron;
  }

  it('al guardar se recarga el patron y no las unidades', async () => {
    await abrir('pat1');
    guardar().click();
    await asentar(fixture);
    http
      .expectOne({ method: 'PATCH', url: URL_INCERTIDUMBRES('pat1') })
      .flush(PATRONES_CON_INCERTIDUMBRE[0]);

    const salieron = await recargas([`${URL_PATRONES}/pat1`, URL_MAGNITUDES]);

    expect(salieron[`${URL_PATRONES}/pat1`]).toBeGreaterThanOrEqual(1);
    expect(salieron[URL_MAGNITUDES]).toBe(0);
    expect(TestBed.inject(Router).url).toBe('/catalogo/patrones');
  });

  it('acepta U con punto y k con coma, y los manda como numeros', async () => {
    await abrir('pat1');
    await escribir(campo('U en kg'), '0.004');
    await escribir(campo('k en kg'), '2,5');
    guardar().click();
    await asentar(fixture);

    const peticion = http.expectOne({ method: 'PATCH', url: URL_INCERTIDUMBRES('pat1') });

    expect(peticion.request.body).toEqual({
      incertidumbres: [{ idUnidad: ID_KG, incertidumbre: 0.004, factorCobertura: 2.5 }],
    });
    peticion.flush(PATRONES_CON_INCERTIDUMBRE[0]);
    await recargas([`${URL_PATRONES}/pat1`]);
  });

  it('un k de 99,99 vale, uno de 1 vale y uno de 100 no', async () => {
    await abrir('pat1');
    for (const [k, vale] of [
      ['99,99', true],
      ['1', true],
      ['1,00', true],
      ['100', false],
      ['0,99', false],
    ] as const) {
      await escribir(campo('k en kg'), k);
      expect(guardar().disabled, `k ${k}`).toBe(!vale);
    }
  });

  it('un 409 con detalles se dice y deja lo escrito y guardar de nuevo', async () => {
    await abrir('pat1');
    await escribir(campo('U en kg'), '0,5');
    guardar().click();
    await asentar(fixture);
    http
      .expectOne({ method: 'PATCH', url: URL_INCERTIDUMBRES('pat1') })
      .flush(
        { code: 'ERR_EQUIPMENT_999', message: 'Conflict', details: ['El certificado cambió'] },
        { status: 409, statusText: 'Conflict' },
      );
    await asentar(fixture);

    expect(raiz().querySelector('[data-fallo]')!.textContent).toContain('El certificado cambió');
    expect(campo('U en kg').value).toBe('0,5');
    expect(guardar().disabled).toBe(false);
    expect(TestBed.inject(Router).url).toBe('/');
  });

  describe('tope de cincuenta incertidumbres', () => {
    const unidades = Array.from({ length: 52 }, (_, i) => ({
      id: `u${i}`,
      simbolo: `s${i}`,
      nombre: `n${i}`,
    }));
    const patron = (cuantas: number) => ({
      ...PATRONES_CON_INCERTIDUMBRE[0],
      incertidumbres: unidades
        .slice(0, cuantas)
        .map((u) => ({ idUnidad: u.id, incertidumbre: 0.5, factorCobertura: 2 })),
    });

    async function abrirConMuchas(cuantas: number) {
      fixture.componentRef.setInput('id', 'pat1');
      fixture.detectChanges();
      await responderA(fixture, http, `${URL_PATRONES}/pat1`, patron(cuantas));
      await responderA(fixture, http, URL_MAGNITUDES, [{ id: 'm', codigo: 'm', nombre: 'Mag' }]);
      await responderA(fixture, http, URL_UNIDADES_DE('m'), unidades);
    }

    it('con cincuenta el boton se apaga, se dice y el componente no añade otra', async () => {
      await abrirConMuchas(50);
      interno().unidadNueva.set('u50');
      await asentar(fixture);

      expect(boton('Añadir').disabled).toBe(true);
      expect(raiz().textContent).toContain('como mucho 50 incertidumbres');
      interno().anadir();
      expect(interno().filas.length).toBe(50);
    });

    it('con cuarenta y nueve todavia se puede añadir una', async () => {
      await abrirConMuchas(49);
      interno().unidadNueva.set('u50');
      await asentar(fixture);

      expect(boton('Añadir').disabled).toBe(false);
      interno().anadir();
      expect(interno().filas.length).toBe(50);
    });
  });

  it('un patron retirado no añade filas ni aunque se le pida por dentro, ni envia el formulario', async () => {
    await abrir('pat3');
    interno().unidadNueva.set(ID_CELSIUS);
    interno().anadir();
    await asentar(fixture);

    expect(interno().filas.length).toBe(0);
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await asentar(fixture);
    http.expectNone({ method: 'PATCH', url: URL_INCERTIDUMBRES('pat3') });
  });
});

import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../testing/entorno';
import { asentar } from '../../../testing/pantalla';
import { InformeDeCarga } from '../../core/api/tipos';
import { ImportarDatos } from './importar-datos';

const URL = 'http://localhost:8081/v1/api/data-loads';
const VALIDACION = `${URL}/validation`;

const VALIDA: InformeDeCarga = {
  valida: true,
  errores: [],
  avisos: [],
  resumen: [{ seccion: 'equipos', nuevos: 3, existentes: 1 }],
};
const CON_ERRORES: InformeDeCarga = {
  valida: false,
  errores: [{ archivo: '2-cliente.json', ruta: '/equipos/0', mensaje: 'Falta el modelo' }],
  avisos: [],
  resumen: [],
};

type Estado =
  | 'sin archivos'
  | 'con archivos'
  | 'validando'
  | 'con errores'
  | 'validada'
  | 'confirmando'
  | 'aplicando'
  | 'aplicada'
  | 'rechazada (422)'
  | 'fallo del servidor al validar'
  | 'fallo del servidor al aplicar';

const ESTADOS: readonly Estado[] = [
  'sin archivos',
  'con archivos',
  'validando',
  'con errores',
  'validada',
  'confirmando',
  'aplicando',
  'aplicada',
  'rechazada (422)',
  'fallo del servidor al validar',
  'fallo del servidor al aplicar',
];

/**
 * Lo que el rediseño de Importar datos (2026-12-18, cambio 7) no podía cambiar, escrito sin nombrar nada de
 * la pantalla nueva para que corra igual contra la de antes (QA la corrió contra las dos): en cada estado,
 * qué peticiones salen al pulsar cada botón habilitado, que aplicar solo sale de la confirmación, y que un
 * botón apagado no hace nada ni con el ratón ni con el teclado.
 */
describe('Importar datos: lo que el rediseño no cambia', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [...proveerApiSimulado(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  const botones = (f: ComponentFixture<ImportarDatos>) => [
    ...(f.nativeElement as HTMLElement).querySelectorAll<HTMLButtonElement>('button'),
  ];
  const textoDe = (b: Element) => b.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  const pulsar = async (f: ComponentFixture<ImportarDatos>, texto: string) => {
    const boton = botones(f).find((b) => textoDe(b) === texto && !b.disabled);
    if (!boton) {
      throw new Error(`No hay un botón habilitado «${texto}»`);
    }
    boton.click();
    await asentar(f);
  };
  const peticiones = (): TestRequest[] => http.match(() => true);
  const firma = (p: TestRequest) => `${p.request.method} ${p.request.url}`;

  /** Lleva una pantalla nueva al estado; deja abierta la petición de «validando» y de «aplicando». */
  async function llevarA(estado: Estado): Promise<ComponentFixture<ImportarDatos>> {
    const f = TestBed.createComponent(ImportarDatos);
    f.detectChanges();
    await asentar(f);
    if (estado === 'sin archivos') {
      return f;
    }
    const entrada = (f.nativeElement as HTMLElement).querySelector<HTMLInputElement>(
      '#importar-archivo',
    )!;
    Object.defineProperty(entrada, 'files', {
      value: [new File(['{}'], '1-catalogo.json', { type: 'application/json' })],
      configurable: true,
    });
    entrada.dispatchEvent(new Event('change'));
    await asentar(f);
    if (estado === 'con archivos') {
      return f;
    }
    await pulsar(f, 'Validar');
    if (estado === 'validando') {
      return f;
    }
    const validacion = http.expectOne({ method: 'POST', url: VALIDACION });
    if (estado === 'fallo del servidor al validar') {
      validacion.flush(null, { status: 500, statusText: 'Internal Server Error' });
      await asentar(f);
      return f;
    }
    validacion.flush(estado === 'con errores' ? CON_ERRORES : VALIDA);
    await asentar(f);
    if (estado === 'con errores' || estado === 'validada') {
      return f;
    }
    await pulsar(f, 'Aplicar');
    if (estado === 'confirmando') {
      return f;
    }
    await pulsar(f, 'Confirmar y aplicar');
    if (estado === 'aplicando') {
      return f;
    }
    const aplicacion = http.expectOne({ method: 'POST', url: URL });
    if (estado === 'rechazada (422)') {
      aplicacion.flush(CON_ERRORES, { status: 422, statusText: 'Unprocessable Content' });
    } else if (estado === 'fallo del servidor al aplicar') {
      aplicacion.flush(null, { status: 502, statusText: 'Bad Gateway' });
    } else {
      aplicacion.flush(VALIDA);
    }
    await asentar(f);
    // La carga aplicada invalida toda la caché; aquí no hay consultas que la recojan.
    return f;
  }

  function cerrar(f: ComponentFixture<ImportarDatos>): void {
    peticiones().forEach((p) => p.flush(VALIDA));
    f.destroy();
  }

  for (const estado of ESTADOS) {
    it(`${estado}: aplicar solo sale de «Confirmar y aplicar», con la confirmación a la vista`, async () => {
      const explorar = await llevarA(estado);
      const cuantos = botones(explorar).length;
      const enConfirmacion =
        (explorar.nativeElement as HTMLElement).querySelector('[data-confirmacion]') !== null;
      cerrar(explorar);
      let aplico = false;

      for (let i = 0; i < cuantos; i += 1) {
        const f = await llevarA(estado);
        // match() retira las que devuelve: lo que quede abierto después de pulsar es lo nuevo.
        const antes = peticiones();
        const boton = botones(f)[i];
        if (boton.disabled) {
          antes.forEach((p) => p.flush(VALIDA));
          cerrar(f);
          continue;
        }
        const texto = textoDe(boton);
        boton.click();
        await asentar(f);
        const nuevas = peticiones();
        nuevas.forEach((p) => antes.push(p));

        if (nuevas.map(firma).includes(`POST ${URL}`)) {
          aplico = true;
          expect({ estado, texto, enConfirmacion }).toEqual({
            estado,
            texto: 'Confirmar y aplicar',
            enConfirmacion: true,
          });
        }
        for (const n of nuevas.map(firma)) {
          expect([`POST ${URL}`, `POST ${VALIDACION}`]).toContain(n);
        }
        antes.forEach((p) => p.flush(VALIDA));
        cerrar(f);
      }

      // Que la exploración vea algo: desde la confirmación, aplicar sí sale.
      expect(aplico).toBe(estado === 'confirmando');
    });

    it(`${estado}: un botón apagado no hace nada, ni con el ratón ni con Intro ni con Espacio`, async () => {
      const f = await llevarA(estado);
      // match() retira las que devuelve: después de pulsar no debe quedar ninguna abierta.
      const abiertas = peticiones();
      const apagados = botones(f).filter((b) => b.disabled);

      for (const boton of apagados) {
        // Apagado de verdad, con el atributo: aria-disabled dejaría pulsarlo.
        expect(boton.hasAttribute('disabled')).toBe(true);
        boton.focus();
        expect(document.activeElement).not.toBe(boton);
        boton.click();
        for (const tecla of ['Enter', ' ']) {
          boton.dispatchEvent(new KeyboardEvent('keydown', { key: tecla, bubbles: true }));
          boton.dispatchEvent(new KeyboardEvent('keyup', { key: tecla, bubbles: true }));
        }
        await asentar(f);
      }

      expect(peticiones().map(firma)).toEqual([]);
      abiertas.forEach((p) => p.flush(VALIDA));
      cerrar(f);
    });
  }

  for (const estado of ['validando', 'aplicando'] as const) {
    it(`${estado}: no se pueden elegir ni quitar archivos`, async () => {
      const f = await llevarA(estado);
      const raiz = f.nativeElement as HTMLElement;

      expect(raiz.querySelector<HTMLInputElement>('#importar-archivo')!.disabled).toBe(true);
      const quitar = botones(f).filter((b) => b.getAttribute('aria-label')?.startsWith('Quitar '));
      expect(quitar.length).toBe(1);
      expect(quitar.every((b) => b.disabled)).toBe(true);
      cerrar(f);
    });
  }

  it('validar manda los archivos elegidos, uno por parte «archivos», como antes', async () => {
    const f = await llevarA('con archivos');
    await pulsar(f, 'Validar');
    const validacion = http.expectOne({ method: 'POST', url: VALIDACION });
    const datos = validacion.request.body as FormData;

    expect([...datos.keys()]).toEqual(['archivos']);
    expect((datos.get('archivos') as File).name).toBe('1-catalogo.json');
    validacion.flush(VALIDA);
    await asentar(f);
    await pulsar(f, 'Aplicar');
    await pulsar(f, 'Confirmar y aplicar');
    const aplicacion = http.expectOne({ method: 'POST', url: URL });

    expect([...(aplicacion.request.body as FormData).keys()]).toEqual(['archivos']);
    cerrar(f);
  });
});

import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../testing/entorno';
import { asentar } from '../../../testing/pantalla';
import { InformeDeCarga } from '../../core/api/tipos';
import {
  barraEnPalabras,
  ImportarDatos,
  nombreDeSeccion,
  porArchivo,
  tramosDe,
} from './importar-datos';

const URL = 'http://localhost:8081/v1/api/data-loads';

/** Un informe inventado: la carga real no entra en las pruebas. */
const VALIDA: InformeDeCarga = {
  valida: true,
  errores: [],
  avisos: [{ mensaje: '2 equipos entran sin serie y recibirán una provisional' }],
  resumen: [
    { seccion: 'tiposEquipo', nuevos: 3, existentes: 0 },
    { seccion: 'ordenes', nuevos: 4, existentes: 1 },
  ],
};
const CON_ERRORES: InformeDeCarga = {
  valida: false,
  errores: [
    {
      archivo: '2-cliente.json',
      ruta: '/equipos/0/modelo',
      mensaje: 'La ref «mod-1» no está declarada en ningún archivo de esta carga',
    },
  ],
  avisos: [],
  resumen: [],
};

const json = (nombre: string) => new File(['{}'], nombre, { type: 'application/json' });

/** Importar datos (2026-11-08): validar sin escribir y aplicar, todo o nada, solo el SuperUsuario. */
describe('Importar datos', () => {
  let fixture: ComponentFixture<ImportarDatos>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [...proveerApiSimulado(), provideRouter([])] });
    fixture = TestBed.createComponent(ImportarDatos);
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const boton = (texto: string) =>
    [...raiz().querySelectorAll('button')].find((b) => b.textContent?.trim() === texto) as
      HTMLButtonElement | undefined;
  const texto = (selector: string) =>
    raiz().querySelector(selector)?.textContent?.replace(/\s+/g, ' ').trim() ?? '';

  async function elegir(...nombres: (string | File)[]): Promise<File[]> {
    const archivos = nombres.map((n) => (typeof n === 'string' ? json(n) : n));
    const entrada = raiz().querySelector<HTMLInputElement>('#importar-archivo')!;
    Object.defineProperty(entrada, 'files', { value: archivos, configurable: true });
    entrada.dispatchEvent(new Event('change'));
    await asentar(fixture);
    return archivos;
  }

  async function validar(informe: InformeDeCarga): Promise<void> {
    boton('Validar')!.click();
    await asentar(fixture);
    http.expectOne({ method: 'POST', url: `${URL}/validation` }).flush(informe);
    await asentar(fixture);
  }

  it('sin archivos no se puede validar, y no hay informe ni nada que aplicar', () => {
    expect(boton('Validar')!.disabled).toBe(true);
    expect(raiz().querySelector('[data-informe]')).toBeNull();
    expect(boton('Aplicar')).toBeUndefined();
  });

  it('valida los archivos elegidos y lee el informe: veredicto, avisos y resumen por sección', async () => {
    await elegir('1-catalogo.json', '2-cliente.json');
    expect(texto('[data-archivos]')).toContain('2-cliente.json');

    boton('Validar')!.click();
    await asentar(fixture);
    const peticion = http.expectOne({ method: 'POST', url: `${URL}/validation` });
    expect((peticion.request.body as FormData).getAll('archivos')).toHaveLength(2);
    peticion.flush(VALIDA);
    await asentar(fixture);

    expect(texto('[data-veredicto]')).toBe('Válida');
    expect(texto('[data-explicacion]')).toBe('Se puede aplicar.');
    expect(texto('[data-avisos]')).toContain('La carga entera');
    expect(texto('[data-resumen]')).toContain('Tipos de equipo');
    expect(texto('[data-resumen]')).toContain('Órdenes de trabajo');
    expect(boton('Aplicar')).toBeDefined();
  });

  it('con errores dice dónde está cada uno y no ofrece aplicar', async () => {
    await elegir('2-cliente.json');
    await validar(CON_ERRORES);

    expect(texto('[data-veredicto]')).toBe('Con errores');
    expect(texto('[data-explicacion]')).toBe('Corrija los archivos y vuelva a validar.');
    expect(texto('[data-errores] [data-grupo]')).toBe('2-cliente.json (1)');
    expect(texto('[data-errores]')).toContain('/equipos/0/modelo');
    // Se ve, apagado, para que se sepa qué falta; no se puede pulsar.
    expect(boton('Aplicar')!.disabled).toBe(true);
  });

  it('aplicar pide confirmación, y al confirmar aplica y lo dice', async () => {
    await elegir('1-catalogo.json');
    await validar(VALIDA);

    boton('Aplicar')!.click();
    await asentar(fixture);
    expect(raiz().querySelector('[data-confirmacion]')).not.toBeNull();
    http.expectNone({ method: 'POST', url: URL });

    boton('Confirmar y aplicar')!.click();
    await asentar(fixture);
    http.expectOne({ method: 'POST', url: URL }).flush(VALIDA);
    await asentar(fixture);

    expect(texto('[data-veredicto]')).toBe('Aplicada');
    expect(texto('[data-explicacion]')).toBe('Los datos ya están en MalphasOS.');
    expect(texto('[data-resumen] thead')).toContain('Entraron');
    expect(boton('Aplicar')).toBeUndefined();
  });

  it('aplicar con errores no llega al servidor aunque se llame sin el botón', async () => {
    await elegir('2-cliente.json');
    await validar(CON_ERRORES);

    fixture.componentInstance['aplicar']();
    await asentar(fixture);

    http.expectNone({ method: 'POST', url: URL });
    expect(texto('[data-veredicto]')).toBe('Con errores');
  });

  it('cancelar la confirmación no aplica nada', async () => {
    await elegir('1-catalogo.json');
    await validar(VALIDA);

    boton('Aplicar')!.click();
    await asentar(fixture);
    boton('Cancelar')!.click();
    await asentar(fixture);

    http.expectNone({ method: 'POST', url: URL });
    expect(boton('Aplicar')).toBeDefined();
  });

  it('añadir otro archivo tras validar obliga a validar otra vez', async () => {
    await elegir('1-catalogo.json');
    await validar(VALIDA);

    await elegir('2-cliente.json');

    expect(raiz().querySelector('[data-informe]')).toBeNull();
    expect(boton('Aplicar')).toBeUndefined();
  });

  it('un rechazo al aplicar se lee como informe: no escribió nada y dice por qué', async () => {
    await elegir('1-catalogo.json');
    await validar(VALIDA);
    boton('Aplicar')!.click();
    await asentar(fixture);
    boton('Confirmar y aplicar')!.click();
    await asentar(fixture);

    http
      .expectOne({ method: 'POST', url: URL })
      .flush(CON_ERRORES, { status: 422, statusText: 'Unprocessable Content' });
    await asentar(fixture);

    expect(texto('[data-veredicto]')).toBe('Rechazada');
    expect(texto('[data-explicacion]')).toBe('MalphasOS rechazó la carga y no escribió nada.');
    expect(texto('[data-errores]')).toContain('/equipos/0/modelo');
    expect(boton('Aplicar')!.disabled).toBe(true);
    expect(raiz().querySelector('[role="alert"]')).toBeNull();
  });

  it('si aplicar falla sin informe, se avisa y vuelve a pedir confirmación antes de reintentar', async () => {
    await elegir('1-catalogo.json');
    await validar(VALIDA);
    boton('Aplicar')!.click();
    await asentar(fixture);
    boton('Confirmar y aplicar')!.click();
    await asentar(fixture);

    http
      .expectOne({ method: 'POST', url: URL })
      .flush(null, { status: 502, statusText: 'Bad Gateway' });
    await asentar(fixture);

    expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
    expect(boton('Confirmar y aplicar')).toBeUndefined();
    expect(boton('Aplicar')).toBeDefined();
  });

  it('añadir suma a lo ya elegido sin quitarlo: el catálogo y el par del cliente viven en carpetas distintas', async () => {
    await elegir('1-catalogo.json');
    await elegir('2-cliente.json', '3-historial.json');

    const nombres = [...raiz().querySelectorAll('[data-archivos] [data-nombre]')].map((s) =>
      s.textContent?.trim(),
    );
    expect(nombres).toEqual(['1-catalogo.json', '2-cliente.json', '3-historial.json']);
    expect(raiz().querySelector('label:has(#importar-archivo)')?.textContent?.trim()).toBe(
      'Añadir archivos',
    );

    boton('Validar')!.click();
    await asentar(fixture);
    const peticion = http.expectOne({ method: 'POST', url: `${URL}/validation` });
    expect((peticion.request.body as FormData).getAll('archivos')).toHaveLength(3);
    peticion.flush(VALIDA);
    await asentar(fixture);
  });

  it('el mismo archivo elegido dos veces no se repite', async () => {
    const catalogo = json('1-catalogo.json');
    await elegir(catalogo);
    await elegir(catalogo);

    expect(raiz().querySelectorAll('[data-archivos] li')).toHaveLength(1);
  });

  it('quitar un archivo lo saca de la lista, y el informe que había deja de valer', async () => {
    await elegir('1-catalogo.json', '2-cliente.json');
    await validar(VALIDA);

    raiz().querySelector<HTMLButtonElement>('[aria-label="Quitar 2-cliente.json"]')!.click();
    await asentar(fixture);

    expect(texto('[data-archivos]')).not.toContain('2-cliente.json');
    expect(texto('[data-archivos]')).toContain('1-catalogo.json');
    expect(raiz().querySelector('[data-informe]')).toBeNull();
    expect(boton('Aplicar')).toBeUndefined();
  });

  it('quitar el último vuelve a decir que no hay archivos', async () => {
    await elegir('1-catalogo.json');
    raiz().querySelector<HTMLButtonElement>('[aria-label="Quitar 1-catalogo.json"]')!.click();
    await asentar(fixture);

    expect(raiz().querySelector('[data-archivos]')).toBeNull();
    expect(boton('Validar')!.disabled).toBe(true);
  });

  it('el ZIP del conversor se elige como un archivo más, y se valida solo', async () => {
    const zip = new File(['PK'], 'carga.zip', { type: 'application/zip' });
    expect(raiz().querySelector('#importar-archivo')!.getAttribute('accept')).toContain('.zip');
    await elegir(zip);

    expect(boton('Validar')!.disabled).toBe(false);
    await validar(VALIDA);
    expect(texto('[data-explicacion]')).toBe('Se puede aplicar.');
  });

  it('los errores de una carga entera se agrupan por archivo, cada uno con cuántos tiene', async () => {
    await elegir('carga.zip');
    await validar({
      valida: false,
      errores: [
        { archivo: 'clientes/fana/historial.json', ruta: '/ordenes/0/ingeniero', mensaje: 'a' },
        { archivo: 'clientes/servimed/cliente.json', ruta: '/equipos/3/serie', mensaje: 'b' },
        { archivo: 'clientes/fana/historial.json', ruta: '/ordenes/9/sede', mensaje: 'c' },
        { mensaje: 'd' },
      ],
      avisos: [],
      resumen: [],
    });

    expect(
      [...raiz().querySelectorAll('[data-errores] [data-grupo]')].map((g) => g.textContent?.trim()),
    ).toEqual([
      'clientes/fana/historial.json (2)',
      'clientes/servimed/cliente.json (1)',
      'La carga entera (1)',
    ]);
  });

  it('un fallo que no es un informe se avisa como error', async () => {
    await elegir('1-catalogo.json');
    boton('Validar')!.click();
    await asentar(fixture);
    http
      .expectOne({ method: 'POST', url: `${URL}/validation` })
      .flush({ code: 'ERR' }, { status: 403, statusText: 'Forbidden' });
    await asentar(fixture);

    expect(texto('[role="alert"]')).toBe('No se pudo completar la operación. Intente de nuevo.');
  });

  /**
   * La forma nueva (2026-12-18, cambio 7 de la revisión antes de producción): los tres pasos en la
   * cabecera y el panel «Estado de la carga» con su barra de tres tramos y el botón que toca. Solo
   * cambia cómo se ve: los momentos de la carga son los de antes.
   */
  describe('el estado de la carga', () => {
    const panel = () => raiz().querySelector<HTMLElement>('[data-estado-de-la-carga]')!;
    const pasoActual = () =>
      raiz().querySelector('[data-pasos] [aria-current="step"]')?.textContent?.trim();
    const tramos = () =>
      [...raiz().querySelectorAll('[data-tramos] [data-tramo]')].map((t) =>
        t.getAttribute('data-tramo'),
      );
    const rojos = () =>
      [...panel().querySelectorAll<HTMLButtonElement>('.boton-fuerte')]
        .filter((b) => !(b instanceof HTMLButtonElement) || !b.disabled)
        .map((b) => b.textContent?.replace(/\s+/g, ' ').trim());
    const iconoDe = (texto: string) =>
      [...panel().querySelectorAll<HTMLElement>('button, a')]
        .find((b) => b.textContent?.replace(/\s+/g, ' ').trim() === texto)
        ?.firstElementChild?.getAttribute('data-icono');

    it('sin archivos: paso 1, el primer tramo en curso y «Validar» apagado, con la lupa', () => {
      expect(texto('[data-veredicto]')).toBe('Sin validar');
      expect(pasoActual()).toBe('1 · Elegir archivos');
      expect(tramos()).toEqual(['en-curso', 'pendiente', 'pendiente']);
      expect(texto('[data-paso]')).toBe('Paso 1 de 3. Falta elegir los archivos.');
      expect(boton('Validar')!.disabled).toBe(true);
      expect(iconoDe('Validar')).toBe('lupa');
      expect(rojos()).toEqual([]);
    });

    it('el «·» de cada paso no se lee en voz alta', () => {
      const pasos = [...raiz().querySelectorAll('[data-pasos] li')];

      expect(pasos).toHaveLength(3);
      for (const paso of pasos) {
        const separador = [...paso.querySelectorAll('span')].find(
          (span) => span.textContent?.trim() === '·',
        );
        expect(separador?.getAttribute('aria-hidden')).toBe('true');
      }
    });

    it('con archivos: paso 2, y «Validar» es el único rojo', async () => {
      await elegir('1-catalogo.json');

      expect(pasoActual()).toBe('2 · Validar');
      expect(tramos()).toEqual(['hecho', 'en-curso', 'pendiente']);
      expect(texto('[data-paso]')).toBe('Paso 2 de 3. Falta validar.');
      expect(rojos()).toEqual(['Validar']);
    });

    it('validando: lo dice y no deja volver a pulsar', async () => {
      await elegir('1-catalogo.json');
      boton('Validar')!.click();
      await asentar(fixture);

      expect(texto('[data-veredicto]')).toBe('Validando…');
      expect(boton('Validando…')!.disabled).toBe(true);

      http.expectOne({ method: 'POST', url: `${URL}/validation` }).flush(VALIDA);
      await asentar(fixture);
    });

    it('con errores: el tramo de validar en error, cuántos hay, y «Volver a validar» en rojo', async () => {
      await elegir('2-cliente.json');
      await validar(CON_ERRORES);

      expect(tramos()).toEqual(['hecho', 'error', 'pendiente']);
      expect(texto('[data-paso]')).toBe('Paso 2 de 3. Hay 1 error.');
      expect(rojos()).toEqual(['Volver a validar']);
      expect(iconoDe('Volver a validar')).toBe('repetir');
      expect(iconoDe('Aplicar')).toBe('bandeja');
    });

    it('no válida sin ningún error listado no dice «Hay 0 errores.»', async () => {
      await elegir('2-cliente.json');
      await validar({ valida: false, errores: [], avisos: [], resumen: [] });

      expect(texto('[data-veredicto]')).toBe('Con errores');
      expect(texto('[data-paso]')).toBe('Paso 2 de 3. No se puede aplicar.');
      expect(boton('Aplicar')!.disabled).toBe(true);
    });

    it('válida: paso 3, «Aplicar» con la bandeja en rojo y «Volver a validar» claro', async () => {
      await elegir('1-catalogo.json');
      await validar(VALIDA);

      expect(pasoActual()).toBe('3 · Aplicar');
      expect(tramos()).toEqual(['hecho', 'hecho', 'en-curso']);
      expect(texto('[data-paso]')).toBe('Paso 3 de 3. Falta aplicar.');
      expect(rojos()).toEqual(['Aplicar']);
      expect(iconoDe('Aplicar')).toBe('bandeja');
      expect(boton('Volver a validar')!.classList).toContain('boton-claro');

      boton('Volver a validar')!.click();
      await asentar(fixture);
      http.expectOne({ method: 'POST', url: `${URL}/validation` }).flush(VALIDA);
      await asentar(fixture);
    });

    it('al confirmar dice cuánto entra, y «Cancelar» lleva la X', async () => {
      await elegir('1-catalogo.json');
      await validar(VALIDA);
      boton('Aplicar')!.click();
      await asentar(fixture);

      expect(texto('[data-explicacion]')).toBe('Entran 7 registros nuevos.');
      expect(texto('[data-paso]')).toBe('Paso 3 de 3. Falta confirmar.');
      expect(rojos()).toEqual(['Confirmar y aplicar']);
      expect(iconoDe('Confirmar y aplicar')).toBe('bandeja');
      expect(iconoDe('Cancelar')).toBe('x');
    });

    it('aplicando: el botón se apaga y pide no cerrar la página', async () => {
      await elegir('1-catalogo.json');
      await validar(VALIDA);
      boton('Aplicar')!.click();
      await asentar(fixture);
      boton('Confirmar y aplicar')!.click();
      await asentar(fixture);

      expect(texto('[data-veredicto]')).toBe('Aplicando…');
      expect(boton('Aplicando…')!.disabled).toBe(true);
      expect(texto('[data-paso]')).toBe('Paso 3 de 3. Aplicando: no cierre la página.');
      expect(rojos()).toEqual([]);

      http.expectOne({ method: 'POST', url: URL }).flush(VALIDA);
      await asentar(fixture);
    });

    it('aplicada: los tres tramos hechos, «Ir a Clientes» y «Importar otra carga», que empieza de cero', async () => {
      await elegir('1-catalogo.json');
      await validar(VALIDA);
      boton('Aplicar')!.click();
      await asentar(fixture);
      boton('Confirmar y aplicar')!.click();
      await asentar(fixture);
      http.expectOne({ method: 'POST', url: URL }).flush(VALIDA);
      await asentar(fixture);

      expect(pasoActual()).toBeUndefined();
      expect(tramos()).toEqual(['hecho', 'hecho', 'hecho']);
      expect(texto('[data-paso]')).toBe('Los tres pasos, hechos.');
      expect(texto('[data-nota]')).toContain('Entraron 7 registros nuevos.');
      const irAClientes = panel().querySelector<HTMLAnchorElement>('a.boton-fuerte')!;
      expect(irAClientes.textContent?.trim()).toBe('Ir a Clientes');
      expect(irAClientes.getAttribute('href')).toBe('/clientes');
      expect(iconoDe('Ir a Clientes')).toBe('ir');
      expect(iconoDe('Importar otra carga')).toBe('mas');

      boton('Importar otra carga')!.click();
      await asentar(fixture);

      expect(texto('[data-veredicto]')).toBe('Sin validar');
      expect(raiz().querySelector('[data-archivos]')).toBeNull();
      expect(raiz().querySelector('[data-informe]')).toBeNull();
      expect(pasoActual()).toBe('1 · Elegir archivos');
    });

    it('la barra dice en palabras lo que dibuja, para el lector de pantalla', async () => {
      await elegir('2-cliente.json');
      await validar(CON_ERRORES);

      const barra = raiz().querySelector('[data-tramos]')!;
      expect(barra.getAttribute('role')).toBe('img');
      expect(barra.getAttribute('aria-label')).toBe(
        'Avance de la carga: elegir archivos, hecho; validar, con errores; aplicar, pendiente.',
      );
    });

    it('un fallo del servidor se avisa en el panel, y la línea de estado va junto al aviso, no dentro', async () => {
      await elegir('1-catalogo.json');
      boton('Validar')!.click();
      await asentar(fixture);
      http
        .expectOne({ method: 'POST', url: `${URL}/validation` })
        .flush(null, { status: 500, statusText: 'Internal Server Error' });
      await asentar(fixture);

      const aviso = panel().querySelector('[role="alert"]')!;
      expect(aviso).not.toBeNull();
      expect(aviso.querySelector('[role="status"]')).toBeNull();
      expect(aviso.closest('[role="status"]')).toBeNull();
      // La carga sigue donde estaba: se puede volver a validar.
      expect(boton('Validar')!.disabled).toBe(false);
    });

    it('un solo registro nuevo se dice en singular (QA)', async () => {
      await elegir('1-catalogo.json');
      await validar({ ...VALIDA, resumen: [{ seccion: 'tiposEquipo', nuevos: 1, existentes: 0 }] });
      boton('Aplicar')!.click();
      await asentar(fixture);

      expect(texto('[data-explicacion]')).toContain('1 registro nuevo.');
    });

    describe('el verbo concuerda con la cuenta', () => {
      const conNuevos = (nuevos: number): InformeDeCarga => ({
        ...VALIDA,
        resumen: [{ seccion: 'tiposEquipo', nuevos, existentes: 0 }],
      });

      const confirmar = async (informe: InformeDeCarga) => {
        await elegir('1-catalogo.json');
        await validar(informe);
        boton('Aplicar')!.click();
        await asentar(fixture);
      };

      const aplicar = async (informe: InformeDeCarga) => {
        await confirmar(informe);
        boton('Confirmar y aplicar')!.click();
        await asentar(fixture);
        http.expectOne({ method: 'POST', url: URL }).flush(informe);
        await asentar(fixture);
      };

      it('al confirmar uno: «Entra 1 registro nuevo.»', async () => {
        await confirmar(conNuevos(1));

        expect(texto('[data-explicacion]')).toBe('Entra 1 registro nuevo.');
      });

      it('aplicado uno: «Entró 1 registro nuevo.»', async () => {
        await aplicar(conNuevos(1));

        expect(texto('[data-nota]')).toBe(
          'Entró 1 registro nuevo. El resumen queda a la vista hasta salir de la página.',
        );
      });

      for (const nuevos of [0, 2]) {
        it(`${nuevos} siguen en plural, al confirmar y aplicados`, async () => {
          await confirmar(conNuevos(nuevos));
          expect(texto('[data-explicacion]')).toBe(`Entran ${nuevos} registros nuevos.`);

          boton('Confirmar y aplicar')!.click();
          await asentar(fixture);
          http.expectOne({ method: 'POST', url: URL }).flush(conNuevos(nuevos));
          await asentar(fixture);

          expect(texto('[data-nota]')).toBe(
            `Entraron ${nuevos} registros nuevos. El resumen queda a la vista hasta salir de la página.`,
          );
        });
      }
    });

    it('el foco pasa al botón nuevo cuando el pulsado desaparece, y nunca se queda en la página', async () => {
      const activo = () => document.activeElement as HTMLElement;
      await elegir('1-catalogo.json');
      boton('Validar')!.click();
      await asentar(fixture);
      http.expectOne({ method: 'POST', url: `${URL}/validation` }).flush(VALIDA);
      await asentar(fixture);
      expect(activo()).toBe(boton('Aplicar'));

      boton('Aplicar')!.click();
      await asentar(fixture);
      expect(activo()).toBe(boton('Confirmar y aplicar'));

      boton('Cancelar')!.click();
      await asentar(fixture);
      expect(activo()).toBe(boton('Aplicar'));

      boton('Volver a validar')!.click();
      await asentar(fixture);
      http.expectOne({ method: 'POST', url: `${URL}/validation` }).flush(CON_ERRORES);
      await asentar(fixture);
      expect(activo()).toBe(boton('Volver a validar'));

      boton('Volver a validar')!.click();
      await asentar(fixture);
      http.expectOne({ method: 'POST', url: `${URL}/validation` }).flush(VALIDA);
      await asentar(fixture);
      boton('Aplicar')!.click();
      await asentar(fixture);
      boton('Confirmar y aplicar')!.click();
      await asentar(fixture);
      http.expectOne({ method: 'POST', url: URL }).flush(VALIDA);
      await asentar(fixture);
      expect(activo().textContent?.trim()).toBe('Ir a Clientes');
      expect(activo().tagName).toBe('A');

      boton('Importar otra carga')!.click();
      await asentar(fixture);
      expect(activo()).toBe(raiz().querySelector('#importar-archivo'));
    });

    it('ningún botón lleva el chulo', async () => {
      await elegir('1-catalogo.json');
      await validar(VALIDA);

      for (const svg of raiz().querySelectorAll('svg')) {
        expect(svg.getAttribute('data-icono')).not.toBe('chulo');
        for (const trazo of svg.querySelectorAll('path')) {
          expect(trazo.getAttribute('d')).not.toMatch(/^M5 12l5 5/);
        }
      }
    });
  });

  describe('el informe en cuatro recuadros', () => {
    const total = (cual: string) => texto(`[data-total="${cual}"]`);

    it('suma lo que entra y lo que ya estaba, y cuenta avisos y errores', async () => {
      await elegir('1-catalogo.json');
      await validar({
        ...VALIDA,
        resumen: [
          { seccion: 'equipos', nuevos: 3032, existentes: 0 },
          { seccion: 'reportes', nuevos: 10178, existentes: 2 },
        ],
      });

      expect(total('nuevos')).toBe('13.210');
      expect(total('existentes')).toBe('2');
      expect(total('avisos')).toBe('1');
      expect(total('errores')).toBe('0');
      expect(texto('[data-resumen] tbody')).toContain('10.178');
    });

    it('van en fila solo si caben en el bloque, y si no en dos por dos; seis cifras no se salen', async () => {
      await elegir('1-catalogo.json');
      await validar({
        ...VALIDA,
        resumen: [{ seccion: 'reportes', nuevos: 999999, existentes: 0 }],
      });

      // jsdom no mide: se fija que la rejilla la decide el ancho del bloque (consulta de contenedor) y no
      // el de la pantalla, y que cada cifra puede encoger y partir.
      const totales = raiz().querySelector<HTMLElement>('[data-totales]')!;
      expect(totales.parentElement!.classList).toContain('@container');
      expect(totales.classList).toContain('grid-cols-2');
      expect(totales.classList).toContain('@min-[40rem]:grid-cols-4');
      expect([...totales.classList].filter((c) => /^(max-)?md:/.test(c))).toEqual([]);
      expect(totales.classList).toContain('[&>div]:min-w-0');
      expect(total('nuevos')).toBe('999.999');
      for (const cifra of totales.querySelectorAll('dd')) {
        expect(cifra.classList).toContain('wrap-anywhere');
        expect(cifra.classList).toContain('text-xl');
        expect([...cifra.classList].filter((c) => /^(max-)?md:/.test(c))).toEqual([]);
      }
    });

    it('con errores y sin resumen, lo que entra queda en raya y los errores en rojo', async () => {
      await elegir('2-cliente.json');
      await validar(CON_ERRORES);

      expect(total('nuevos')).toBe('—');
      expect(total('existentes')).toBe('—');
      expect(total('errores')).toBe('1');
      expect(raiz().querySelector('[data-total="errores"]')!.classList).toContain(
        'text-accent-700',
      );
    });

    it('cada archivo elegido dice su tamaño', async () => {
      await elegir(new File([new Uint8Array(2048)], 'carga.zip', { type: 'application/zip' }));

      expect(texto('[data-archivos] [data-tamano]')).toBe('2 KB');
      const quitar = raiz().querySelector('[aria-label="Quitar carga.zip"]')!;
      expect(quitar.firstElementChild?.getAttribute('data-icono')).toBe('x');
      expect(
        raiz()
          .querySelector('label:has(#importar-archivo)')!
          .firstElementChild?.getAttribute('data-icono'),
      ).toBe('subir');
    });
  });

  /** Casos que QA añadió al rediseño (2026-12-18). */
  describe('bordes del panel y de los recuadros', () => {
    const total = (cual: string) => raiz().querySelector(`[data-total="${cual}"]`)!;
    const rotulo = (cual: string) => total(cual).previousElementSibling!;

    it('con cero errores ni el número ni su rótulo van en rojo', async () => {
      await elegir('1-catalogo.json');
      await validar(VALIDA);

      expect(total('errores').textContent?.trim()).toBe('0');
      expect(total('errores').classList).not.toContain('text-accent-700');
      expect(rotulo('errores').classList).not.toContain('text-accent-700');
      expect(rotulo('errores').classList).toContain('text-neutral-700');
    });

    it('con errores, el rótulo «Errores» también va en rojo', async () => {
      await elegir('2-cliente.json');
      await validar(CON_ERRORES);

      expect(rotulo('errores').classList).toContain('text-accent-700');
      expect(rotulo('errores').classList).not.toContain('text-neutral-700');
    });

    it('la barra dice en palabras el paso real en cada momento', async () => {
      const barra = () => raiz().querySelector('[data-tramos]')!.getAttribute('aria-label');

      expect(barra()).toBe(
        'Avance de la carga: elegir archivos, en curso; validar, pendiente; aplicar, pendiente.',
      );
      await elegir('1-catalogo.json');
      expect(barra()).toBe(
        'Avance de la carga: elegir archivos, hecho; validar, en curso; aplicar, pendiente.',
      );
      await validar(VALIDA);
      expect(barra()).toBe(
        'Avance de la carga: elegir archivos, hecho; validar, hecho; aplicar, en curso.',
      );
      boton('Aplicar')!.click();
      await asentar(fixture);
      boton('Confirmar y aplicar')!.click();
      await asentar(fixture);
      expect(barra()).toBe(
        'Avance de la carga: elegir archivos, hecho; validar, hecho; aplicar, en curso.',
      );
      http
        .expectOne({ method: 'POST', url: URL })
        .flush(CON_ERRORES, { status: 422, statusText: 'Unprocessable Content' });
      await asentar(fixture);
      expect(barra()).toBe(
        'Avance de la carga: elegir archivos, hecho; validar, hecho; aplicar, con errores.',
      );
      expect(texto('[data-paso]')).toBe('Paso 3 de 3. Hay 1 error.');
    });

    it('el paso de la cabecera sigue al momento: validar mientras valida, aplicar mientras aplica', async () => {
      const paso = () =>
        raiz().querySelector('[data-pasos] [aria-current="step"]')?.textContent?.trim();
      await elegir('1-catalogo.json');
      boton('Validar')!.click();
      await asentar(fixture);
      expect(paso()).toBe('2 · Validar');
      expect(texto('[data-paso]')).toBe('Paso 2 de 3. Validando los archivos.');
      http.expectOne({ method: 'POST', url: `${URL}/validation` }).flush(VALIDA);
      await asentar(fixture);
      boton('Aplicar')!.click();
      await asentar(fixture);
      expect(paso()).toBe('3 · Aplicar');
      boton('Confirmar y aplicar')!.click();
      await asentar(fixture);
      expect(paso()).toBe('3 · Aplicar');
      http.expectOne({ method: 'POST', url: URL }).flush(VALIDA);
      await asentar(fixture);
    });

    it('un fallo del servidor al validar deja la carga con sus archivos: paso 2 y sin informe', async () => {
      await elegir('1-catalogo.json');
      boton('Validar')!.click();
      await asentar(fixture);
      http
        .expectOne({ method: 'POST', url: `${URL}/validation` })
        .flush(null, { status: 500, statusText: 'Internal Server Error' });
      await asentar(fixture);

      expect(raiz().querySelector('[data-estado-de-la-carga]')!.getAttribute('data-momento')).toBe(
        'con-archivos',
      );
      expect(texto('[data-veredicto]')).toBe('Sin validar');
      expect(raiz().querySelector('[data-informe]')).toBeNull();
      expect(boton('Aplicar')).toBeUndefined();
    });

    it('«Importar otra carga» lo reinicia todo: otra validación empieza sin confirmar ni aplicar', async () => {
      await elegir('1-catalogo.json');
      await validar(VALIDA);
      boton('Aplicar')!.click();
      await asentar(fixture);
      boton('Confirmar y aplicar')!.click();
      await asentar(fixture);
      http.expectOne({ method: 'POST', url: URL }).flush(VALIDA);
      await asentar(fixture);
      boton('Importar otra carga')!.click();
      await asentar(fixture);

      expect(texto('[data-paso]')).toBe('Paso 1 de 3. Falta elegir los archivos.');
      expect(boton('Validar')!.disabled).toBe(true);
      await elegir('1-catalogo.json');
      expect(texto('[data-archivos]')).toContain('1-catalogo.json');
      await validar(VALIDA);
      // Vuelve a pedir confirmación: lo de la carga anterior no se hereda.
      expect(raiz().querySelector('[data-confirmacion]')).toBeNull();
      expect(texto('[data-veredicto]')).toBe('Válida');
      expect(texto('[data-informe] h2')).toContain('Informe de la validación');
    });
  });
});

describe('Cómo se nombra cada cosa del informe', () => {
  it('una sección conocida por su nombre, y una desconocida tal cual', () => {
    expect(nombreDeSeccion('tiposEquipo')).toBe('Tipos de equipo');
    expect(nombreDeSeccion('facturas')).toBe('facturas');
  });

  it('los problemas se agrupan por archivo en el orden en que aparece cada uno; sin archivo, los de la carga', () => {
    const grupos = porArchivo([
      { archivo: 'b.json', mensaje: '1' },
      { mensaje: '2' },
      { archivo: 'a.json', mensaje: '3' },
      { archivo: 'b.json', mensaje: '4' },
    ]);

    expect(grupos.map((g) => [g.archivo, g.problemas.map((p) => p.mensaje)])).toEqual([
      ['b.json', ['1', '4']],
      [undefined, ['2']],
      ['a.json', ['3']],
    ]);
    expect(porArchivo(undefined)).toEqual([]);
  });

  it('los tramos de cada momento: los anteriores hechos, el suyo en curso o con errores', () => {
    expect(tramosDe('sin-archivos')).toEqual(['en-curso', 'pendiente', 'pendiente']);
    expect(tramosDe('validando')).toEqual(['hecho', 'en-curso', 'pendiente']);
    expect(tramosDe('con-errores')).toEqual(['hecho', 'error', 'pendiente']);
    expect(tramosDe('confirmando')).toEqual(['hecho', 'hecho', 'en-curso']);
    expect(tramosDe('rechazada')).toEqual(['hecho', 'hecho', 'error']);
    expect(tramosDe('aplicada')).toEqual(['hecho', 'hecho', 'hecho']);
    expect(tramosDe('con-archivos')).toEqual(['hecho', 'en-curso', 'pendiente']);
    expect(tramosDe('valida')).toEqual(['hecho', 'hecho', 'en-curso']);
    expect(tramosDe('aplicando')).toEqual(['hecho', 'hecho', 'en-curso']);
    expect(barraEnPalabras(tramosDe('rechazada'))).toBe(
      'Avance de la carga: elegir archivos, hecho; validar, hecho; aplicar, con errores.',
    );
    expect(barraEnPalabras(tramosDe('aplicada'))).toBe(
      'Avance de la carga: elegir archivos, hecho; validar, hecho; aplicar, hecho.',
    );
  });
});

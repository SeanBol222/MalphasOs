import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar } from '../../../../testing/pantalla';
import {
  calibracion,
  HUMEDAD,
  ID_HUMEDAD_CAL,
  ID_MASA_CAL,
  ID_TEMPERATURA_CAL,
  MASA,
  TEMPERATURA,
  urlParametro,
} from '../../../../testing/calibracion';
import { ID_REPORTE } from '../../../../testing/reportes';
import { ParametroDeCalibracion } from '../../../core/api/tipos';
import { BloqueDeParametro } from './bloque-de-parametro';

describe('Un parámetro de la calibración en la ficha del reporte', () => {
  let fixture: ComponentFixture<BloqueDeParametro>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades: ['report.write'] }),
      ],
    });
    fixture = TestBed.createComponent(BloqueDeParametro);
    http = TestBed.inject(HttpTestingController);
  });

  async function montar(
    parametro: ParametroDeCalibracion,
    { editable = true, desplegado = true } = {},
  ): Promise<void> {
    fixture.componentRef.setInput('idReporte', ID_REPORTE);
    fixture.componentRef.setInput('parametro', parametro);
    fixture.componentRef.setInput('numero', 3);
    fixture.componentRef.setInput('editable', editable);
    fixture.componentRef.setInput('desplegadoAlEmpezar', desplegado);
    await asentar(fixture);
  }

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';
  const casilla = (nombre: string) => {
    const encontrada = raiz().querySelector<HTMLInputElement>(`input[aria-label="${nombre}"]`);
    if (!encontrada) {
      throw new Error(`No hay ninguna casilla que se llame «${nombre}»`);
    }

    return encontrada;
  };
  const casillas = () => [...raiz().querySelectorAll<HTMLInputElement>('input')];
  const fila = (nombre: string) => raiz().querySelector<HTMLElement>(`tr[data-punto="${nombre}"]`)!;

  /** Escribe y sale de la casilla: es al salir cuando se guarda. */
  async function escribir(control: HTMLInputElement, valor: string): Promise<void> {
    control.value = valor;
    control.dispatchEvent(new Event('input'));
    control.dispatchEvent(new Event('change', { bubbles: true }));
    await asentar(fixture);
  }

  describe('qué va en la columna del patrón (V71)', () => {
    it('en un punto libre, una casilla «Lectura del patrón» por punto', async () => {
      await montar(TEMPERATURA);

      expect(casilla('Lectura del patrón en el punto X1 de Temperatura').value).toBe('15,2');
      expect(casilla('Lectura del patrón en el punto X3 de Temperatura').value).toBe('');
      // En la repetibilidad, una fila encima de las lecturas: una casilla por punto, no por lectura.
      expect(casilla('Lectura del patrón en el punto R1 de Temperatura').value).toBe('18');
      expect(raiz().querySelectorAll('[data-lectura-patron]')).toHaveLength(5);
    });

    it('en un punto con valor nominal, el nominal fijo y ninguna casilla del patrón', async () => {
      await montar(HUMEDAD);

      expect(raiz().querySelectorAll('[data-lectura-patron]')).toHaveLength(0);
      expect(fila('X1').querySelector('[data-referencia-fija]')?.textContent?.trim()).toBe('30');
      expect(fila('X2').querySelector('[data-referencia-fija]')?.textContent?.trim()).toBe('60');
      expect(texto()).toContain('Valor nominal');
    });

    it('en las posiciones, la carga de la prueba, fija en cada una', async () => {
      await montar(MASA);

      expect(texto()).toContain('Carga en todas las posiciones: 60 kg');
      const posiciones = raiz().querySelector('[data-prueba="POSICIONES"]')!;
      expect(posiciones.querySelectorAll('[data-lectura-patron]')).toHaveLength(0);
      expect(
        [...posiciones.querySelectorAll('[data-referencia-fija]')].map((c) =>
          c.textContent?.trim(),
        ),
      ).toEqual(['60', '60']);
      expect(casilla('Indicación en la posición 2 de Masa').value).toBe('');
    });
  });

  describe('lo que se manda', () => {
    it('de un punto libre, su lectura del patrón y sus lecturas', async () => {
      await montar(TEMPERATURA);

      await escribir(casilla('Lectura del patrón en el punto X3 de Temperatura'), '25,3');
      await escribir(casilla('Lectura del equipo en el punto X3 de Temperatura'), '25,9');

      // La primera salida ya manda: es el parámetro entero, que sustituye al anterior.
      // La segunda espera en fila a que responda la primera.
      const ultima = http.expectOne({
        method: 'PATCH',
        url: urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL),
      });
      expect(ultima.request.body.resolucion).toBe(0.1);
      expect(ultima.request.body.puntos).toContainEqual({ idPunto: 'pt-x3', lecturaPatron: 25.3 });
      expect(ultima.request.body.puntos).toContainEqual({
        idPunto: 'pt-r1',
        lecturaPatron: 18,
        lecturas: [
          { secuencia: 1, valor: 19 },
          { secuencia: 2, valor: 19.1 },
          { secuencia: 3, valor: 19 },
        ],
      });
      ultima.flush(calibracion());
      await asentar(fixture);
      const segunda = http.expectOne({
        method: 'PATCH',
        url: urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL),
      });
      expect(segunda.request.body.puntos).toContainEqual({
        idPunto: 'pt-x3',
        lecturaPatron: 25.3,
        lecturas: [{ secuencia: 1, valor: 25.9 }],
      });
      segunda.flush(calibracion());
      await asentar(fixture);
    });

    it('de un punto nominal nunca manda lectura del patrón: el servidor respondería 400', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });

      await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '31');

      const peticion = http.expectOne({
        method: 'PATCH',
        url: urlParametro(ID_REPORTE, ID_HUMEDAD_CAL),
      });
      expect(peticion.request.body).toEqual({
        resolucion: 1,
        puntos: [{ idPunto: 'ph-1', lecturas: [{ secuencia: 1, valor: 31 }] }],
      });
      peticion.flush(calibracion());
      await asentar(fixture);
    });

    it('de una posición tampoco: su referencia es la carga de la plantilla', async () => {
      await montar(MASA);

      await escribir(casilla('Indicación en la posición 2 de Masa'), '59,8');

      const peticion = http.expectOne({
        method: 'PATCH',
        url: urlParametro(ID_REPORTE, ID_MASA_CAL),
      });
      expect(peticion.request.body.puntos).toContainEqual({
        idPunto: 'pm-p2',
        lecturas: [{ secuencia: 1, valor: 59.8 }],
      });
      expect(
        (peticion.request.body.puntos as { lecturaPatron?: number }[]).every(
          (punto) => punto.lecturaPatron === undefined,
        ),
      ).toBe(true);
      peticion.flush(calibracion());
      await asentar(fixture);
    });

    it('la resolución de la calibración anterior viene puesta, y se dice', async () => {
      await montar(HUMEDAD);

      expect(
        raiz().querySelector<HTMLInputElement>(`#parametro-${ID_HUMEDAD_CAL}-resolucion`)?.value,
      ).toBe('1');
      expect(raiz().querySelector('[data-sugerida]')?.textContent).toContain(
        'Igual que en su calibración anterior',
      );
    });

    it('sin la resolución no manda nada y dice por qué', async () => {
      await montar({ ...HUMEDAD, resolucionAnterior: undefined });

      await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '31');

      http.expectNone(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));
      expect(raiz().querySelector('[data-aviso]')?.textContent).toContain(
        'Para guardar las lecturas hace falta la resolución del equipo.',
      );
    });

    it('lo que no es un número se señala por su nombre y no se manda', async () => {
      await montar(TEMPERATURA);
      const mala = casilla('Lectura 2 del punto R2 de Temperatura');

      await escribir(mala, '22,1,0');

      http.expectNone(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL));
      expect(mala.getAttribute('aria-invalid')).toBe('true');
      expect(raiz().querySelector('[data-mal-escritas]')?.getAttribute('role')).toBe('alert');
      expect(raiz().querySelector('[data-mal-escritas]')?.textContent).toContain(
        'Lectura 2 del punto R2 de Temperatura: Escriba un número, con coma decimal: 19,7',
      );
    });

    it('pegar una columna llena las lecturas hacia abajo y la manda', async () => {
      await montar(TEMPERATURA);
      const primera = casilla('Lectura 1 del punto R2 de Temperatura');
      const pegado = new Event('paste', { bubbles: true, cancelable: true });
      Object.defineProperty(pegado, 'clipboardData', {
        value: { getData: () => '22,0\n22,1\n21,9\n' },
      });

      primera.dispatchEvent(pegado);
      await asentar(fixture);

      const peticion = http.expectOne({
        method: 'PATCH',
        url: urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL),
      });
      expect(peticion.request.body.puntos).toContainEqual({
        idPunto: 'pt-r2',
        lecturaPatron: 21,
        lecturas: [
          { secuencia: 1, valor: 22 },
          { secuencia: 2, valor: 22.1 },
          { secuencia: 3, valor: 21.9 },
        ],
      });
      peticion.flush(calibracion());
      await asentar(fixture);
    });

    it('tras guardar se rehace sobre los mismos controles: lo que se escribe después cuenta', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '31');
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).flush(calibracion());
      await asentar(fixture);

      // Llega la calibración recalculada, como la pasa la captura tras cada guardado.
      const guardada = {
        ...HUMEDAD,
        resolucion: 1,
        pruebas: [
          {
            ...HUMEDAD.pruebas![0],
            puntos: [
              { ...HUMEDAD.pruebas![0].puntos![0], lecturas: [{ secuencia: 1, valor: 31 }] },
              HUMEDAD.pruebas![0].puntos![1],
            ],
          },
        ],
      };
      fixture.componentRef.setInput('parametro', guardada);
      await asentar(fixture);
      await escribir(casilla('Lectura del equipo en el punto X2 de Humedad relativa'), '61');

      const peticion = http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));
      expect(peticion.request.body.puntos).toEqual([
        { idPunto: 'ph-1', lecturas: [{ secuencia: 1, valor: 31 }] },
        { idPunto: 'ph-2', lecturas: [{ secuencia: 1, valor: 61 }] },
      ]);
      peticion.flush(calibracion());
      await asentar(fixture);
    });
  });

  describe('lo que se enseña del servidor, sin calcular nada', () => {
    it('la repetibilidad dice «—» hasta que el servidor da el resultado', async () => {
      await montar(TEMPERATURA);
      const repetibilidad = raiz().querySelector('[data-prueba="REPETIBILIDAD"]')!;
      const columna = (atributo: string) =>
        [...repetibilidad.querySelectorAll(`[${atributo}]`)].map((c) => c.textContent?.trim());

      // R1 está completo y el servidor lo juzgó; R2 tiene dos de tres lecturas.
      expect(columna('data-media')).toEqual(['19,03', '—']);
      expect(columna('data-error')).toEqual(['+1,03', '—']);
      expect(columna('data-desviacion')).toEqual(['0,058', '—']);
      // «0,30» llega como 0.3: se vuelve a poner el cero que el informe imprime.
      expect(columna('data-u')).toEqual(['±0,30', '—']);
      expect(columna('data-resultado')).toEqual(['Conforme *', 'Faltan 1']);
    });

    it('un punto no conforme se dice en rojo y con más peso', async () => {
      await montar(TEMPERATURA);
      const resultado = fila('X2').querySelector('[data-resultado]')!;

      expect(resultado.textContent?.trim()).toBe('No conforme');
      expect(resultado.classList).toContain('text-accent-700');
      expect(resultado.classList).toContain('font-black');
      expect(fila('X1').querySelector('[data-resultado]')?.textContent?.trim()).toBe('Conforme');
      expect(fila('X2').querySelector('[data-error]')?.textContent?.trim()).toBe('+4,10');
    });

    it('el EMP va en cada punto cuando cambia, con † si es interpolado', async () => {
      await montar(HUMEDAD);

      expect(texto()).toContain('EMP distinto en cada punto');
      expect(fila('X2').textContent).toContain('±5 †');
    });

    it('el plato de la báscula dibuja las posiciones y marca la que sigue', async () => {
      await montar(MASA);

      expect(raiz().querySelector('[data-plato]')?.getAttribute('aria-label')).toBe(
        'Plato visto desde arriba; la posición 2 está pendiente',
      );
    });
  });

  describe('de solo lectura', () => {
    it('cerrado, ninguna casilla se puede escribir, tampoco después de rehacerse', async () => {
      await montar(TEMPERATURA, { editable: false });

      expect(casillas().length).toBeGreaterThan(0);
      expect(casillas().every((c) => c.disabled)).toBe(true);
      expect(raiz().querySelector('[data-cambiar-patron]')).toBeNull();

      // Llega otra vez la calibración —recargada, con un punto más—: el control nuevo nace desactivado.
      const conOtroPunto = {
        ...TEMPERATURA,
        pruebas: [
          {
            ...TEMPERATURA.pruebas![0],
            puntos: [
              ...TEMPERATURA.pruebas![0].puntos!,
              { id: 'pt-x4', orden: 4, emp: 3, lecturas: [] },
            ],
          },
          TEMPERATURA.pruebas![1],
        ],
      };
      fixture.componentRef.setInput('parametro', conOtroPunto);
      await asentar(fixture);

      expect(casilla('Lectura del equipo en el punto X4 de Temperatura').disabled).toBe(true);
      expect(casillas().every((c) => c.disabled)).toBe(true);
    });
  });

  it('cada casilla tiene un nombre propio para el lector de pantalla', async () => {
    for (const parametro of [TEMPERATURA, HUMEDAD, MASA]) {
      fixture.componentRef.setInput('parametro', parametro);
      await montar(parametro);
      const nombres = casillas().map(
        (c) =>
          c.getAttribute('aria-label') ??
          raiz().querySelector(`label[for="${c.id}"]`)?.textContent?.trim(),
      );

      expect(nombres.every(Boolean)).toBe(true);
      expect(new Set(nombres).size).toBe(nombres.length);
    }
  });

  it('plegado mientras no se empieza: dice cuánto pide y se abre', async () => {
    await montar({ ...HUMEDAD, resolucionAnterior: undefined }, { desplegado: false });

    expect(texto()).toContain('Sin empezar · 0 de 2 lecturas');
    expect(texto()).toContain('Exactitud en 2 puntos.');
    expect(casillas()).toHaveLength(0);

    raiz().querySelector<HTMLButtonElement>('button[aria-label="Abrir Humedad relativa"]')!.click();
    await asentar(fixture);

    expect(casillas().length).toBeGreaterThan(0);
  });

  it('un parámetro cuya plantilla cambió pide volver a enviarlo', async () => {
    await montar({ ...TEMPERATURA, obsoleto: true });

    expect(texto()).toContain('La plantilla de este parámetro cambió');
    expect(
      [...raiz().querySelectorAll('button')].some(
        (b) => b.textContent?.trim() === 'Volver a enviar',
      ),
    ).toBe(true);
  });

  afterEach(() => http.verify());
});

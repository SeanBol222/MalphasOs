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
  REPETIBILIDAD_DE_TEMPERATURA,
  TEMPERATURA,
  urlParametro,
} from '../../../../testing/calibracion';
import { ID_REPORTE } from '../../../../testing/reportes';
import { ParametroDeCalibracion, PuntoDeCalibracion } from '../../../core/api/tipos';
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
    it('en un punto libre, una casilla «Lectura del patrón» por punto, en la exactitud y en la repetibilidad', async () => {
      await montar(TEMPERATURA);

      expect(casilla('Lectura del patrón en el punto X1 de Temperatura').value).toBe('15,2');
      expect(casilla('Lectura del patrón en el punto X3 de Temperatura').value).toBe('');
      expect(casilla('Lectura del patrón en el punto R1 de Temperatura').value).toBe('16,2');
      // Una por punto, nunca una por toma: tres de la exactitud y dos de la repetibilidad.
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

      // Con los decimales de la resolución, 0,1 kg, como en la maqueta de la báscula.
      expect(texto()).toContain('Carga en todas las posiciones: 60,0 kg');
      const posiciones = raiz().querySelector('[data-prueba="POSICIONES"]')!;
      expect(posiciones.querySelectorAll('[data-lectura-patron]')).toHaveLength(0);
      expect(
        [...posiciones.querySelectorAll('[data-referencia-fija]')].map((c) =>
          c.textContent?.trim(),
        ),
      ).toEqual(['60,0', '60,0']);
      expect(casilla('Indicación en la posición 2 de Masa').value).toBe('');
    });
  });

  describe('con los decimales de la resolución', () => {
    it('una lectura de 19 con resolución 0,1 se lee «19,0», editable y cerrado', async () => {
      await montar(TEMPERATURA);
      expect(casilla('Equipo, toma 1 del punto R1 de Temperatura').value).toBe('19,0');
      expect(casilla('Equipo, toma 2 del punto R1 de Temperatura').value).toBe('19,1');

      fixture.componentRef.setInput('editable', false);
      fixture.componentRef.setInput('parametro', { ...TEMPERATURA });
      await asentar(fixture);
      expect(casilla('Equipo, toma 1 del punto R1 de Temperatura').value).toBe('19,0');
    });

    it('al cambiar la resolución, las lecturas que se ven toman sus decimales', async () => {
      await montar(TEMPERATURA);
      const resolucion = raiz().querySelector<HTMLInputElement>(
        `#parametro-${ID_TEMPERATURA_CAL}-resolucion`,
      )!;
      await escribir(resolucion, '0,01');
      // El servidor responde con lo que guardó: la resolución nueva.
      http
        .expectOne(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL))
        .flush(calibracion({ parametros: [{ ...TEMPERATURA, resolucion: 0.01 }, HUMEDAD] }));
      await asentar(fixture);

      // Llega la calibración con la resolución nueva, como la pasa la captura tras guardar.
      fixture.componentRef.setInput('parametro', { ...TEMPERATURA, resolucion: 0.01 });
      await asentar(fixture);

      expect(casilla('Equipo, toma 1 del punto R1 de Temperatura').value).toBe('19,00');
      expect(casilla('Lectura del patrón en el punto R1 de Temperatura').value).toBe('16,20');
      expect(casilla('Lectura del patrón en el punto X1 de Temperatura').value).toBe('15,20');
      expect(resolucion.value).toBe('0,01');

      // Y de vuelta a 0,1, sin perder ninguno de los decimales que se escribieron.
      fixture.componentRef.setInput('parametro', { ...TEMPERATURA });
      await asentar(fixture);
      expect(casilla('Equipo, toma 1 del punto R1 de Temperatura').value).toBe('19,0');
    });

    it('al cambiar la resolución, la casilla que se está tecleando se queda como se escribe', async () => {
      await montar(TEMPERATURA);
      const lectura = casilla('Equipo, toma 1 del punto R1 de Temperatura');
      lectura.value = '19';
      lectura.dispatchEvent(new Event('input'));
      await asentar(fixture);

      fixture.componentRef.setInput('parametro', { ...TEMPERATURA, resolucion: 0.01 });
      await asentar(fixture);

      expect(lectura.value).toBe('19');
    });

    it('al cambiar la resolución, su casilla se queda como se escribió', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      const resolucion = raiz().querySelector<HTMLInputElement>(
        `#parametro-${ID_HUMEDAD_CAL}-resolucion`,
      )!;
      await escribir(resolucion, '0,10');
      // El servidor responde con lo que guardó, y el bloque se rehace con eso; después llega lo mismo por la
      // captura, como tras cada guardado.
      http
        .expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL))
        .flush(calibracion({ parametros: [TEMPERATURA, { ...HUMEDAD, resolucion: 0.1 }] }));
      await asentar(fixture);
      expect(resolucion.value).toBe('0,10');
      fixture.componentRef.setInput('parametro', { ...HUMEDAD, resolucion: 0.1 });
      await asentar(fixture);

      // De 1 a 0,1: las lecturas toman un decimal, pero la resolución es el número que se escribió.

      expect(resolucion.value).toBe('0,10');
    });

    it('si la resolución no cambia, una lectura escrita con más ceros se queda como se escribió', async () => {
      await montar(TEMPERATURA);
      const lectura = casilla('Equipo, toma 1 del punto R1 de Temperatura');
      await escribir(lectura, '19,00');
      http.expectOne(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL)).flush(calibracion());
      await asentar(fixture);

      fixture.componentRef.setInput('parametro', { ...TEMPERATURA });
      await asentar(fixture);

      // Reescribirla con los decimales de la resolución solo toca si estos cambian: «19,00» no pasa a «19,0».
      expect(lectura.value).toBe('19,00');
    });

    it('una lectura con más decimales que la resolución no pierde ninguno', async () => {
      const [x1, ...resto] = TEMPERATURA.pruebas![0].puntos!;
      await montar({
        ...TEMPERATURA,
        pruebas: [
          {
            ...TEMPERATURA.pruebas![0],
            puntos: [{ ...x1, lecturas: [{ secuencia: 1, valor: 16.05 }] }, ...resto],
          },
          TEMPERATURA.pruebas![1],
        ],
      });

      expect(casilla('Lectura del equipo en el punto X1 de Temperatura').value).toBe('16,05');
    });

    it('la referencia fija es la que da el servidor, no el nominal de la plantilla', async () => {
      const [h1, h2] = HUMEDAD.pruebas![0].puntos!;
      await montar({
        ...HUMEDAD,
        resolucion: 0.1,
        pruebas: [{ ...HUMEDAD.pruebas![0], puntos: [{ ...h1, referencia: 29.5 }, h2] }],
      });

      expect(fila('X1').querySelector('[data-referencia-fija]')?.textContent?.trim()).toBe('29,5');
      expect(fila('X2').querySelector('[data-referencia-fija]')?.textContent?.trim()).toBe('60,0');
    });
  });

  it('una exactitud con puntos libres y nominales llama «Referencia» a la columna y dice cuál es nominal', async () => {
    const [h1, h2] = HUMEDAD.pruebas![0].puntos!;
    await montar({
      ...HUMEDAD,
      resolucion: 1,
      pruebas: [
        {
          ...HUMEDAD.pruebas![0],
          puntos: [{ ...h1, valor: undefined, referencia: undefined }, h2],
        },
      ],
    });
    const cabecera = [...raiz().querySelectorAll('[data-prueba="EXACTITUD"] th[scope="col"]')].map(
      (th) => th.textContent?.trim(),
    );

    expect(cabecera).toContain('Referencia');
    expect(cabecera).not.toContain('Valor nominal');
    expect(cabecera).not.toContain('Lectura del patrón');
    expect(casilla('Lectura del patrón en el punto X1 de Humedad relativa')).toBeDefined();
    expect(
      fila('X2').querySelector('[data-referencia-fija]')?.textContent?.replace(/\s+/g, ' ').trim(),
    ).toBe('nominal 60');
  });

  describe('en un teléfono, cada punto de la exactitud va en dos líneas (2026-12-17)', () => {
    const clases = (elemento: Element | null | undefined) => elemento?.className.split(/\s+/) ?? [];
    const celdaDe = (punto: string, marca: string) =>
      fila(punto).querySelector(`[${marca}]`)?.closest('td');
    const rotulos = (prueba: string) =>
      [...raiz().querySelectorAll(`[data-prueba="${prueba}"] [data-rotulos-movil] span`)].map(
        (rotulo) => rotulo.textContent?.replace(/\s+/g, ' ').trim(),
      );

    it('la fila se parte sola, y las casillas dejan su ancho fijo para repartirse el renglón', async () => {
      await montar(TEMPERATURA);

      expect(clases(fila('X1'))).toEqual(
        expect.arrayContaining(['max-sm:flex', 'max-sm:flex-wrap']),
      );
      for (const marca of ['data-lectura-patron', 'data-lectura']) {
        const celda = clases(celdaDe('X1', marca));
        // El ancho de 144 px es solo de la tabla: en un teléfono dejaba 46 px y «100,05» se veía «100,0».
        expect(celda).toContain('sm:w-[9rem]');
        expect(celda).not.toContain('w-[9rem]');
        expect(celda).toEqual(
          expect.arrayContaining(['max-sm:order-5', 'max-sm:grow', 'max-sm:basis-1/2']),
        );
      }
      // El nombre llena la línea y empuja el error y el resultado a la derecha, sin encogerse (ver abajo).
      expect(clases(fila('X1').querySelector('th'))).toContain('max-sm:grow');
      // Y el salto de línea va justo detrás del resultado, antes de las casillas.
      expect(clases(fila('X1'))).toEqual(
        expect.arrayContaining([
          'max-sm:after:order-4',
          'max-sm:after:basis-full',
          "max-sm:after:content-['']",
        ]),
      );
      expect(clases(fila('X1').querySelector('[data-error]'))).toContain('max-sm:order-3');
      expect(clases(fila('X1').querySelector('[data-resultado]'))).toContain('max-sm:order-4');
    });

    it('la cabecera de la tabla no se ve y los rótulos van una vez, con su unidad', async () => {
      await montar(TEMPERATURA);

      const exactitud = raiz().querySelector('[data-prueba="EXACTITUD"]')!;
      expect(clases(exactitud.querySelector('thead'))).toContain('max-sm:sr-only');
      expect(rotulos('EXACTITUD')).toEqual(['Lectura del patrón (°C)', 'Lectura del equipo (°C)']);
      const linea = exactitud.querySelector('[data-rotulos-movil]')!;
      expect(clases(linea)).toContain('sm:hidden');
      // Cada casilla ya dice qué es: la línea es para quien mira, y no se lee dos veces.
      expect(linea.getAttribute('aria-hidden')).toBe('true');
    });

    /*
     * jsdom no mide ni arma el árbol de accesibilidad: esto fija las clases y la forma de la tabla. Que el lector
     * de pantalla diga la columna de cada celda a 360 px se mira en un navegador.
     */
    it('en un teléfono la cabecera se queda para el lector de pantalla, con una columna por celda', async () => {
      await montar(HUMEDAD);

      const exactitud = raiz().querySelector('[data-prueba="EXACTITUD"] table')!;
      const cabecera = exactitud.querySelector('thead')!;
      // Sin ella, el error y el nominal se leían sin decir qué son: se esconde a la vista, no al lector.
      expect(clases(cabecera)).toContain('max-sm:sr-only');
      for (const elemento of [cabecera, ...cabecera.querySelectorAll('*')]) {
        expect(clases(elemento)).not.toContain('max-sm:hidden');
        expect(clases(elemento)).not.toContain('hidden');
        expect(elemento.getAttribute('aria-hidden')).toBeNull();
      }
      const columnas = [...cabecera.querySelectorAll('th')];
      expect(columnas.map((th) => th.textContent?.trim())).toEqual([
        'Punto',
        'Valor nominal',
        'EMP',
        'Lectura del equipo',
        'Error',
        'Resultado',
      ]);
      expect(columnas.every((th) => th.getAttribute('scope') === 'col')).toBe(true);
      // Las celdas no se copian para el teléfono: cada fila tiene una por columna, en el orden de la cabecera.
      for (const filaDeLaTabla of exactitud.querySelectorAll('tbody tr')) {
        expect(filaDeLaTabla.querySelectorAll(':scope > th, :scope > td')).toHaveLength(
          columnas.length,
        );
      }
    });

    /*
     * El punto es un ::before, que no admite aria-hidden: su equivalente es el texto alternativo vacío de
     * `content` («'· ' / ''»). jsdom no pinta seudoelementos; que el lector no lo diga se mira en un navegador.
     */
    it('el «·» entre el error y el resultado se ve en un teléfono y el lector de pantalla no lo dice', async () => {
      await montar(TEMPERATURA);

      for (const punto of ['X1', 'X2']) {
        const resultado = clases(fila(punto).querySelector('[data-resultado]'));
        expect(resultado).toContain("max-sm:before:content-['·_'/_'']");
        // Sin el texto alternativo, «punto medio» se leía en voz alta entre el error y «Conforme».
        expect(resultado).not.toContain("max-sm:before:content-['·_']");
        // Y no es texto de la celda: el resultado se lee tal cual.
        expect(fila(punto).querySelector('[data-resultado]')?.textContent).not.toContain('·');
      }
    });

    it('en las posiciones, el «·» entre el número y la posición tampoco se lee', async () => {
      await montar(MASA);

      const filas = [...raiz().querySelectorAll('[data-prueba="POSICIONES"] tbody tr')];
      expect(filas.length).toBeGreaterThan(0);
      for (const filaDeLaTabla of filas) {
        const posicion = filaDeLaTabla.querySelector('td')!;
        expect(clases(posicion)).toContain("max-sm:before:content-['·_'/_'']");
        // Sin el texto alternativo, «punto medio» se leía entre el número y el nombre de la posición.
        expect(clases(posicion)).not.toContain("max-sm:before:content-['·_']");
        expect(posicion.textContent).not.toContain('·');
      }
    });

    it('en las posiciones también se queda la cabecera para el lector de pantalla', async () => {
      await montar(MASA);

      const tabla = raiz().querySelector('[data-prueba="POSICIONES"] table')!;
      const cabecera = tabla.querySelector('thead')!;
      expect(clases(cabecera)).toContain('max-sm:sr-only');
      expect(clases(cabecera)).not.toContain('max-sm:hidden');
      expect([...cabecera.querySelectorAll('th')].map((th) => th.textContent?.trim())).toEqual([
        'N.º',
        'Posición',
        'Carga',
        'Indicación',
        'Error',
        'Resultado',
      ]);
      // En un teléfono la carga no está en las filas (la dice el párrafo de encima de la tabla), y su cabecera
      // tampoco: cada celda que queda va bajo su columna, sin una de más que corra las demás.
      const enTelefono = (celdas: Iterable<Element>) =>
        [...celdas].filter((celda) => !clases(celda).includes('max-sm:hidden'));
      const columnas = enTelefono(cabecera.querySelectorAll('th'));
      expect(columnas.map((th) => th.textContent?.trim())).toEqual([
        'N.º',
        'Posición',
        'Indicación',
        'Error',
        'Resultado',
      ]);
      const filas = [...tabla.querySelectorAll('tbody tr')];
      expect(filas.length).toBeGreaterThan(0);
      for (const filaDeLaTabla of filas) {
        expect(enTelefono(filaDeLaTabla.querySelectorAll(':scope > th, :scope > td'))).toHaveLength(
          columnas.length,
        );
      }
    });

    /*
     * QA, 2026-12-19: medido en Chromium a 360 px, el lector recibe cada celda de las posiciones bajo su cabecera.
     * Eso se sostiene si la cabecera que se esconde en un teléfono es la de la misma columna que la celda que se
     * esconde, y si cada cabecera dice que es de columna, como en la exactitud.
     */
    it('en las posiciones, cada cabecera es de columna y se esconde en un teléfono junto con su celda', async () => {
      await montar(MASA);

      const tabla = raiz().querySelector('[data-prueba="POSICIONES"] table')!;
      const cabeceras = [...tabla.querySelectorAll('thead th')];
      expect(cabeceras.map((th) => th.getAttribute('scope'))).toEqual(cabeceras.map(() => 'col'));
      const escondida = (celda: Element) => clases(celda).includes('max-sm:hidden');
      const filas = [...tabla.querySelectorAll('tbody tr')];
      expect(filas.length).toBeGreaterThan(0);
      for (const filaDeLaTabla of filas) {
        const celdas = [...filaDeLaTabla.querySelectorAll(':scope > th, :scope > td')];
        expect(celdas.map(escondida)).toEqual(cabeceras.map(escondida));
        expect(celdas[0].getAttribute('scope')).toBe('row');
      }
    });

    it('con valores nominales, el nominal va en su recuadro al lado de la casilla', async () => {
      await montar(HUMEDAD);

      expect(rotulos('EXACTITUD')).toEqual(['Valor nominal (%HR)', 'Lectura del equipo (%HR)']);
      const nominal = fila('X1').querySelector('[data-referencia-fija]')!;
      expect(clases(nominal)).toEqual(
        expect.arrayContaining(['max-sm:order-5', 'max-sm:grow', 'max-sm:basis-1/2']),
      );
      expect(clases(nominal.firstElementChild)).toEqual(
        expect.arrayContaining(['max-sm:min-h-tactil', 'max-sm:border', 'max-sm:bg-neutral-100']),
      );
    });

    it('en las posiciones hay una sola casilla, la carga se esconde y la posición va con su número', async () => {
      await montar(MASA);

      expect(rotulos('POSICIONES')).toEqual(['Indicación (kg)']);
      const posiciones = raiz().querySelector('[data-prueba="POSICIONES"]')!;
      const primera = posiciones.querySelector('tbody tr')!;
      // La carga es la misma en todas y ya la dice la línea de arriba.
      expect(clases(primera.querySelector('[data-referencia-fija]'))).toContain('max-sm:hidden');
      expect(clases(primera.querySelectorAll('td')[0])).toEqual(
        expect.arrayContaining([
          'max-sm:order-1',
          'max-sm:flex-1',
          'max-sm:font-bold',
          "max-sm:before:content-['·_'/_'']",
        ]),
      );
      // El número no crece ni se encoge: la que llena la línea, y la que cede, es la posición.
      const numero = clases(primera.querySelector('th'));
      expect(numero).toContain('max-sm:shrink-0');
      expect(numero).not.toContain('max-sm:flex-1');
      expect(numero).not.toContain('max-sm:grow');
    });

    it('con el EMP de cada punto, el nombre no se encoge y, si la línea no cabe, el resultado baja a la derecha', async () => {
      await montar(HUMEDAD);

      // Cediendo hasta menos que su texto, a 360 px «X1» se montaba sobre «EMP».
      const nombre = clases(fila('X2').querySelector('th'));
      expect(nombre).toContain('max-sm:shrink-0');
      expect(nombre).not.toContain('max-sm:min-w-0');
      expect(nombre).not.toContain('max-sm:flex-1');
      // Sin encogerse, un nombre más largo que la pantalla se saldría de ella: como mucho, la línea entera.
      expect(nombre).toContain('max-sm:max-w-full');
      // Lo que baja es el resultado, y se queda a la derecha, donde estaba.
      expect(clases(fila('X2').querySelector('[data-resultado]'))).toContain('max-sm:ml-auto');
    });

    it('«Conforme *» no se parte en dos líneas en un teléfono, y desde 640 px sí puede, como antes', async () => {
      await montar(TEMPERATURA);

      const resultado = clases(fila('X1').querySelector('[data-resultado]'));
      expect(resultado).toContain('max-sm:whitespace-nowrap');
      // En todos los anchos ensanchaba su columna: a 820 px la casilla de la lectura cortaba «100,05».
      expect(resultado).not.toContain('whitespace-nowrap');
    });

    /*
     * Lo que se le prometió al usuario: desde 640 px la tabla es la de antes de `79636d1d`. Las clases de cada
     * elemento de la tabla, quitando las de teléfono (`max-sm:`) y leyendo las de `sm:` sin prefijo, tienen que
     * ser exactamente las que tenía entonces; las de abajo están copiadas de esa plantilla, elemento por elemento.
     * Así una clase nueva sin prefijo, una que falte o una de `sm:` que cambie el escritorio la hacen fallar.
     */
    describe('desde 640 px la tabla es la de antes', () => {
      const desdeSm = (elemento: Element) =>
        [...elemento.classList]
          .filter((clase) => !clase.startsWith('max-sm:'))
          .map((clase) => clase.replace(/^sm:/, ''))
          .sort();
      const tablaDe = (prueba: string) => {
        const tabla = raiz().querySelector(`[data-prueba="${prueba}"] table`)!;
        return [tabla, ...tabla.querySelectorAll('thead, tbody, tr, th, td')].map(
          (elemento) => `${elemento.tagName.toLowerCase()}: ${desdeSm(elemento).join(' ')}`,
        );
      };
      const CABECERA = 'th: border-b-2 border-ink px-0.5 py-0.5';
      const CABECERA_DERECHA = 'th: border-b-2 border-ink px-0.5 py-0.5 text-right';
      const FILA = 'tr: border-b border-neutral-300';
      const NOMBRE = 'th: font-bold px-0.5 py-0.5 text-left';
      const CASILLA = 'td: px-0.5 py-0.5 w-[9rem]';
      const NUMERO = 'td: px-0.5 py-0.5 tabular-nums text-right';
      const ERROR = 'td: font-bold px-0.5 py-0.5 tabular-nums text-right';

      it('una exactitud con un punto libre, uno nominal y el EMP de cada punto', async () => {
        const [h1, h2] = HUMEDAD.pruebas![0].puntos!;
        await montar({
          ...HUMEDAD,
          resolucion: 1,
          pruebas: [
            {
              ...HUMEDAD.pruebas![0],
              puntos: [{ ...h1, valor: undefined, referencia: undefined }, h2],
            },
          ],
        });

        // Ninguno tiene lecturas: los dos resultados están pendientes, en gris (lo pone su propio enlace).
        const pendiente = 'td: px-0.5 py-0.5 text-neutral-700 text-right';
        expect(tablaDe('EXACTITUD')).toEqual([
          'table: border-collapse text-sm w-full',
          'thead: ',
          'tr: font-bold text-left text-neutral-700 text-xs',
          CABECERA,
          ...Array(5).fill(CABECERA_DERECHA), // Referencia, EMP, Lectura del equipo, Error, Resultado
          'tbody: ',
          FILA,
          NOMBRE,
          CASILLA, // la lectura del patrón
          NUMERO, // el EMP
          CASILLA,
          ERROR,
          pendiente,
          FILA,
          NOMBRE,
          NUMERO, // el nominal
          NUMERO,
          CASILLA,
          ERROR,
          pendiente,
        ]);
      });

      it('las posiciones de una balanza', async () => {
        await montar(MASA);

        expect(tablaDe('POSICIONES')).toEqual([
          'table: border-collapse text-sm w-full',
          'thead: ',
          'tr: font-bold text-left text-neutral-700 text-xs',
          CABECERA, // N.º
          CABECERA, // Posición
          ...Array(4).fill(CABECERA_DERECHA), // Carga, Indicación, Error, Resultado
          'tbody: ',
          FILA,
          NOMBRE,
          'td: px-0.5 py-0.5', // la posición
          NUMERO, // la carga
          CASILLA,
          ERROR,
          'td: font-bold px-0.5 py-0.5 text-right', // conforme
          FILA,
          NOMBRE,
          'td: px-0.5 py-0.5',
          NUMERO,
          CASILLA,
          ERROR,
          'td: px-0.5 py-0.5 text-neutral-700 text-right', // pendiente
        ]);
      });

      /*
       * Las dos de arriba miran solo las celdas, y con resultados pendientes o conformes: una clase sin prefijo
       * dentro de una celda (en la casilla, en el nominal) o puesta solo a un «No conforme» no las hacía fallar,
       * y las dos cambian la tabla desde 640 px. Esta mira todo lo que hay dentro del cuerpo de la tabla.
       */
      it('también por dentro de las celdas, y con un resultado no conforme', async () => {
        const resultado = (conforme: boolean, marcado: boolean, error: string) => ({
          media: 0,
          error: Number(error),
          lecturas: 1,
          uRepetibilidad: 0,
          uPatron: 0.15,
          uResolucion: 0.0289,
          uResolucionEnCero: 0,
          uCombinada: 0.153,
          uExpandida: 0.3,
          conforme,
          marcado,
          impreso: { media: '100.05', error, uExpandida: '0.30' },
        });
        const [x1, x2] = TEMPERATURA.pruebas![0].puntos!;
        await montar({
          ...TEMPERATURA,
          pruebas: [
            {
              ...TEMPERATURA.pruebas![0],
              puntos: [
                {
                  ...x1,
                  emp: 0.5,
                  empInterpolado: true,
                  resultado: resultado(false, false, '-12.3'),
                },
                {
                  ...x2,
                  lecturaPatron: undefined,
                  valor: 21.4,
                  referencia: 21.4,
                  resultado: resultado(true, true, '0.4'),
                },
              ],
            },
          ],
        });

        const cuerpo = raiz().querySelector('[data-prueba="EXACTITUD"] tbody')!;
        // Las clases del estado de un formulario (ng-pristine…) las pone Angular, no la plantilla.
        const dentro = [...cuerpo.querySelectorAll('*')].map(
          (elemento) =>
            `${elemento.tagName.toLowerCase()}: ${desdeSm(elemento)
              .filter((clase) => !clase.startsWith('ng-'))
              .join(' ')}`,
        );
        const CAMPO = 'input: campo min-h-tactil px-1 tabular-nums text-right w-full';
        expect(dentro).toEqual([
          FILA,
          NOMBRE,
          CASILLA, // la lectura del patrón…
          CAMPO, // …y su casilla, alineada a la derecha
          NUMERO, // el EMP
          CASILLA,
          'div: flex gap-0.5',
          CAMPO, // la lectura del equipo
          ERROR,
          'td: font-black px-0.5 py-0.5 text-accent-700 text-right', // No conforme
          FILA,
          NOMBRE,
          NUMERO, // la referencia fija…
          // …con el recuadro del teléfono, que no estaba antes de `79636d1d` y desde 640 px no lleva ninguna clase
          // (en Chromium la tabla mide lo mismo con él y sin él)
          'span: ',
          'span: text-neutral-700', // «nominal»
          NUMERO,
          CASILLA,
          'div: flex gap-0.5',
          CAMPO,
          ERROR,
          'td: font-bold px-0.5 py-0.5 text-right', // Conforme *
        ]);
      });
    });

    it('con puntos libres y nominales mezclados, el rótulo es «Referencia» y cada punto lleva lo suyo a la izquierda', async () => {
      const [h1, h2] = HUMEDAD.pruebas![0].puntos!;
      await montar({
        ...HUMEDAD,
        resolucion: 1,
        pruebas: [
          {
            ...HUMEDAD.pruebas![0],
            puntos: [{ ...h1, valor: undefined, referencia: undefined }, h2],
          },
        ],
      });

      // Es lo que dice la cabecera de la tabla en escritorio: ni «Lectura del patrón» ni «Valor nominal».
      expect(rotulos('EXACTITUD')).toEqual(['Referencia (%HR)', 'Lectura del equipo (%HR)']);
      expect(clases(celdaDe('X1', 'data-lectura-patron'))).toEqual(
        expect.arrayContaining(['max-sm:order-5', 'max-sm:basis-1/2']),
      );
      const nominal = fila('X2').querySelector('[data-referencia-fija]')!;
      expect(clases(nominal)).toEqual(
        expect.arrayContaining(['max-sm:order-5', 'max-sm:basis-1/2']),
      );
      // El recuadro gris dice que es un nominal: debajo de «Referencia», sin eso no se distingue.
      expect(nominal.firstElementChild?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
        'nominal 60',
      );
    });

    it('con un EMP distinto en cada punto, el EMP va en la línea del nombre y dice que lo es', async () => {
      await montar(HUMEDAD);

      const emp = [...fila('X2').querySelectorAll('td')].find(
        (celda) => celda.textContent?.trim() === '±5 †',
      );
      // Sin la cabecera, «±5 †» suelto no se entiende: «EMP » lo pone delante, y va antes del error.
      expect(clases(emp)).toEqual(
        expect.arrayContaining(['max-sm:order-2', "max-sm:before:content-['EMP_']"]),
      );
    });

    /*
     * jsdom no mide. Estas clases se midieron en un Chromium sin cabeza (QA, 2026-12-17, a 320, 360, 393 y 639 px),
     * quitándolas una a una: cada una mueve o cambia algo en pantalla y ninguna otra prueba se enteraba. Que el
     * resultado sea el de la maqueta se mira en un navegador; esto solo impide que una se pierda sin que nadie lo vea.
     */
    it('las clases de teléfono que se midieron en un navegador siguen en su sitio', async () => {
      await montar(HUMEDAD);

      expect(clases(fila('X1'))).toEqual(
        expect.arrayContaining(['max-sm:items-center', 'max-sm:py-0.5']),
      );
      expect(clases(raiz().querySelector('[data-prueba="EXACTITUD"] tbody'))).toContain(
        'max-sm:block',
      );
      // El recuadro gris del nominal, alto como una casilla y con el número a la derecha, como lo escrito.
      expect(clases(fila('X1').querySelector('[data-referencia-fija]')?.firstElementChild)).toEqual(
        [
          'max-sm:flex',
          'max-sm:min-h-tactil',
          'max-sm:items-center',
          'max-sm:justify-end',
          'max-sm:gap-0.5',
          'max-sm:border',
          'max-sm:border-neutral-300',
          'max-sm:bg-neutral-100',
          'max-sm:px-1',
        ],
      );
      const emp = [...fila('X1').querySelectorAll('td')].find(
        (celda) => celda.textContent?.trim() === '±3',
      );
      expect(clases(emp)).toContain('max-sm:text-neutral-700');
      // El «· » que separa el resultado del error, en gris y sin negrita aunque el resultado la lleve.
      expect(clases(fila('X1').querySelector('[data-resultado]'))).toEqual(
        expect.arrayContaining([
          'max-sm:pl-0',
          'max-sm:before:font-normal',
          'max-sm:before:text-neutral-700',
          "max-sm:before:content-['·_'/_'']",
        ]),
      );
      // La línea de los rótulos, con el filete de la cabecera que sustituye, y cada rótulo sobre su casilla.
      const linea = raiz().querySelector('[data-prueba="EXACTITUD"] [data-rotulos-movil]')!;
      // Sin «max-w-none», de 584 a 639 px el tope de 70 caracteres de todo párrafo la dejaba en 500 px y los
      // rótulos quedaban corridos; con «items-end», el que ocupa una línea va abajo, junto a su casilla, como el
      // que ocupa dos.
      expect(clases(linea).sort()).toEqual([
        'border-b-2',
        'border-ink',
        'flex',
        'font-bold',
        'items-end',
        'max-w-none',
        'pb-0.5',
        'sm:hidden',
        'text-neutral-700',
        'text-right',
        'text-xs',
      ]);
      const [patron, equipo] = [...linea.children];
      expect(clases(patron)).toEqual(expect.arrayContaining(['basis-1/2', 'px-0.5']));
      expect(clases(equipo)).toEqual(expect.arrayContaining(['grow', 'basis-1/2', 'px-0.5']));
    });

    it('un nombre de posición largo se parte dentro de su sitio, sin empujar el error y el resultado', async () => {
      await montar(MASA);

      const posicion = clases(raiz().querySelector('[data-prueba="POSICIONES"] tbody tr td'));
      expect(posicion).toContain('max-sm:min-w-0');
      // Cediendo, un nombre sin espacios se salía de su celda: se parte también por letras.
      expect(posicion).toContain('max-sm:break-words');
    });

    it('un reporte cerrado se acomoda igual: los rótulos encima y cada punto en dos líneas', async () => {
      await montar(TEMPERATURA, { editable: false });

      expect(rotulos('EXACTITUD')).toEqual(['Lectura del patrón (°C)', 'Lectura del equipo (°C)']);
      expect(clases(fila('X1'))).toEqual(
        expect.arrayContaining(['max-sm:flex', 'max-sm:flex-wrap', 'max-sm:after:order-4']),
      );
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
        lecturaPatron: 16.2,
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

    it('con una resolución distinta de la anterior no se dice «Igual que en su calibración anterior»', async () => {
      await montar({ ...HUMEDAD, resolucion: 0.5 });

      expect(
        raiz().querySelector<HTMLInputElement>(`#parametro-${ID_HUMEDAD_CAL}-resolucion`)?.value,
      ).toBe('0,5');
      expect(raiz().querySelector('[data-sugerida]')).toBeNull();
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
      const mala = casilla('Equipo, toma 2 del punto R2 de Temperatura');

      await escribir(mala, '22,1,0');

      http.expectNone(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL));
      expect(mala.getAttribute('aria-invalid')).toBe('true');
      expect(raiz().querySelector('[data-mal-escritas]')?.getAttribute('role')).toBe('alert');
      expect(raiz().querySelector('[data-mal-escritas]')?.textContent).toContain(
        'Equipo, toma 2 del punto R2 de Temperatura: Escriba un número, con coma decimal: 19,7',
      );
    });

    it('pegar una columna llena las lecturas hacia abajo y la manda', async () => {
      await montar(TEMPERATURA);
      const primera = casilla('Equipo, toma 1 del punto R2 de Temperatura');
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

      // R1 está completo y el servidor lo juzgó; R2 tiene dos de tres tomas.
      expect(columna('data-media')).toEqual(['19,03', '—']);
      expect(columna('data-error')).toEqual(['+2,83', '—']);
      expect(columna('data-desviacion')).toEqual(['0,058', '—']);
      // El servidor manda «0.30» con su cero: la pantalla solo cambia el punto por la coma.
      expect(columna('data-u')).toEqual(['±0,30', '—']);
      expect(columna('data-resultado')).toEqual(['Conforme *', 'Falta 1 toma']);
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
      // Cada posición se sitúa por su nombre: el centro en medio y «Adelante, izquierda» abajo a la izquierda.
      const lugares = [...raiz().querySelectorAll<HTMLElement>('[data-plato] span')].map((p) => [
        p.textContent?.trim(),
        p.style.left,
        p.style.top,
      ]);
      expect(lugares).toEqual([
        ['1', '98px', '98px'],
        ['2', '20px', '176px'],
      ]);
    });

    it('las cinco posiciones de la báscula quedan cada una en su sitio del plato', async () => {
      const posiciones = MASA.pruebas![1];
      const [p1, p2] = posiciones.puntos!;
      const nombres = [
        'Centro',
        'Adelante, izquierda',
        'Atrás, izquierda',
        'Atrás, derecha',
        'Adelante, derecha',
      ];
      await montar({
        ...MASA,
        pruebas: [
          MASA.pruebas![0],
          {
            ...posiciones,
            puntos: nombres.map((posicion, i) => ({
              ...(i === 0 ? p1 : p2),
              id: `pm-p${i + 1}`,
              posicion,
            })),
          },
          ...MASA.pruebas!.slice(2),
        ],
      });

      const lugares = [...raiz().querySelectorAll<HTMLElement>('[data-plato] span')].map(
        (p) => `${p.style.left} ${p.style.top}`,
      );
      expect(lugares).toEqual([
        '98px 98px',
        '20px 176px',
        '20px 20px',
        '176px 20px',
        '176px 176px',
      ]);
    });

    it('si el nombre de una posición no se deja situar, no se dibuja el plato', async () => {
      const posiciones = MASA.pruebas![1];
      const [p1, p2] = posiciones.puntos!;
      await montar({
        ...MASA,
        pruebas: [
          MASA.pruebas![0],
          { ...posiciones, puntos: [p1, { ...p2, posicion: 'Esquina rara' }] },
          ...MASA.pruebas!.slice(2),
        ],
      });

      expect(raiz().querySelector('[data-plato]')).toBeNull();
      expect(raiz().querySelector('[data-prueba="POSICIONES"]')).not.toBeNull();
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

  it('cerrado no se pliega aunque no se haya empezado: un reporte cerrado se lee entero', async () => {
    await montar(
      { ...HUMEDAD, resolucionAnterior: undefined },
      { editable: false, desplegado: false },
    );

    expect(raiz().querySelector('button[aria-label="Abrir Humedad relativa"]')).toBeNull();
    expect(casillas().length).toBeGreaterThan(0);
  });

  it('«Abrir» dice que está plegado, y al desplegar el foco va al título del parámetro', async () => {
    await montar({ ...HUMEDAD, resolucionAnterior: undefined }, { desplegado: false });
    const abrir = raiz().querySelector<HTMLButtonElement>(
      'button[aria-label="Abrir Humedad relativa"]',
    )!;

    expect(abrir.getAttribute('aria-expanded')).toBe('false');
    abrir.focus();
    abrir.click();
    await asentar(fixture);

    expect(document.activeElement).toBe(raiz().querySelector(`#parametro-${ID_HUMEDAD_CAL}`));
  });

  describe('las pruebas terminadas, en una línea (maqueta de la báscula)', () => {
    const exactitud = () => raiz().querySelector('[data-prueba="EXACTITUD"]');
    const ver = () => raiz().querySelector<HTMLButtonElement>('[data-ver-terminadas]')!;

    it('una prueba que llega terminada y conforme se pliega, y «Ver» la despliega', async () => {
      await montar(MASA);

      expect(
        raiz().querySelector('[data-terminadas]')?.textContent?.replace(/\s+/g, ' '),
      ).toContain('✓ Exactitud · 1 de 1 conformes');
      expect(exactitud()).toBeNull();
      // La que falta sigue a la vista.
      expect(raiz().querySelector('[data-prueba="POSICIONES"]')).not.toBeNull();
      expect(ver().getAttribute('aria-expanded')).toBe('false');
      expect(ver().textContent?.trim()).toBe('Ver');

      ver().click();
      await asentar(fixture);

      expect(exactitud()).not.toBeNull();
      expect(ver().getAttribute('aria-expanded')).toBe('true');
      expect(ver().textContent?.trim()).toBe('Ocultar');
    });

    it('en un reporte cerrado no se pliega nada: se lee entero', async () => {
      await montar(MASA, { editable: false });

      expect(raiz().querySelector('[data-terminadas]')).toBeNull();
      expect(exactitud()).not.toBeNull();
    });

    it('una prueba terminada con un punto no conforme no se pliega', async () => {
      const [x1] = MASA.pruebas![0].puntos!;
      await montar({
        ...MASA,
        pruebas: [
          {
            ...MASA.pruebas![0],
            puntos: [{ ...x1, resultado: { ...x1.resultado!, conforme: false } }],
          },
          MASA.pruebas![1],
        ],
      });

      expect(raiz().querySelector('[data-terminadas]')).toBeNull();
      expect(exactitud()).not.toBeNull();
    });

    it('una prueba que se termina mientras se escribe no se pliega bajo los dedos', async () => {
      const [x1] = MASA.pruebas![0].puntos!;
      const sinTerminar = {
        ...MASA,
        pruebas: [
          { ...MASA.pruebas![0], puntos: [{ ...x1, lecturas: [], resultado: undefined }] },
          MASA.pruebas![1],
        ],
      };
      await montar(sinTerminar);
      expect(exactitud()).not.toBeNull();

      // Llega del servidor terminada, tras guardar su lectura.
      fixture.componentRef.setInput('parametro', MASA);
      await asentar(fixture);

      expect(raiz().querySelector('[data-terminadas]')).toBeNull();
      expect(exactitud()).not.toBeNull();
    });

    it('una prueba que llega con un punto no conforme y se corrige no se pliega bajo los dedos', async () => {
      const [x1] = MASA.pruebas![0].puntos!;
      await montar({
        ...MASA,
        pruebas: [
          {
            ...MASA.pruebas![0],
            puntos: [{ ...x1, resultado: { ...x1.resultado!, conforme: false } }],
          },
          MASA.pruebas![1],
        ],
      });
      expect(exactitud()).not.toBeNull();

      // Se corrige la lectura y el servidor la juzga conforme: la prueba sigue a la vista.
      fixture.componentRef.setInput('parametro', MASA);
      await asentar(fixture);

      expect(raiz().querySelector('[data-terminadas]')).toBeNull();
      expect(exactitud()).not.toBeNull();
    });

    it('una prueba a medio juzgar se cuenta como sin terminar: al completarse no se pliega bajo los dedos', async () => {
      // Las posiciones de MASA llegan con una juzgada y conforme y otra sin lecturas: no está terminada,
      // aunque todo lo juzgado sea conforme. Si se completa mientras se escribe, sigue a la vista.
      const [p1, p2] = MASA.pruebas![1].puntos!;
      await montar(MASA);
      const posiciones = () => raiz().querySelector('[data-prueba="POSICIONES"]');
      expect(posiciones()).not.toBeNull();

      fixture.componentRef.setInput('parametro', {
        ...MASA,
        pruebas: [
          MASA.pruebas![0],
          {
            ...MASA.pruebas![1],
            puntos: [
              p1,
              {
                ...p2,
                lecturas: [{ secuencia: 1, valor: 60.2 }],
                completo: true,
                resultado: p1.resultado,
              },
            ],
          },
        ],
      });
      await asentar(fixture);

      expect(posiciones()).not.toBeNull();
      expect(
        raiz().querySelector('[data-terminadas]')?.textContent?.replace(/\s+/g, ' '),
      ).not.toContain('Posiciones');
    });

    it('unas posiciones que llegan terminadas y conformes se resumen en posiciones, no en conformes', async () => {
      const [p1, p2] = MASA.pruebas![1].puntos!;
      await montar({
        ...MASA,
        pruebas: [
          MASA.pruebas![0],
          {
            ...MASA.pruebas![1],
            puntos: [
              p1,
              {
                ...p2,
                lecturas: [{ secuencia: 1, valor: 60.2 }],
                completo: true,
                resultado: p1.resultado,
              },
            ],
          },
        ],
      });

      const linea = raiz().querySelector('[data-terminadas]')?.textContent?.replace(/\s+/g, ' ');
      expect(linea).toContain('✓ Exactitud · 1 de 1 conformes');
      expect(linea).toContain('Posiciones · 2 de 2 posiciones');
      expect(raiz().querySelector('[data-prueba="POSICIONES"]')).toBeNull();
    });
  });

  it('un parámetro cuya plantilla cambió pide volver a enviarlo', async () => {
    await montar({ ...TEMPERATURA, obsoleto: true });

    // Habla solo de la calibración del catálogo: es lo único que deja obsoleto un parámetro.
    expect(texto()).toContain(
      'La calibración del catálogo cambió para este parámetro después de tomar sus lecturas.',
    );
    expect(
      [...raiz().querySelectorAll('button')].some(
        (b) => b.textContent?.trim() === 'Volver a enviar',
      ),
    ).toBe(true);
  });

  describe('lo que se manda, en los bordes', () => {
    it('al volver a enviar un parámetro obsoleto, un punto que dejó de ser libre no lleva la lectura del patrón vieja', async () => {
      // La plantilla le puso valor nominal a un punto que era libre: el reporte aún guarda lo que marcó el
      // patrón entonces. Mandarlo otra vez sería un 400: en un punto con nominal el servidor la rechaza.
      const [x1, x2] = HUMEDAD.pruebas![0].puntos!;
      await montar({
        ...HUMEDAD,
        resolucion: 1,
        obsoleto: true,
        pruebas: [
          {
            ...HUMEDAD.pruebas![0],
            puntos: [{ ...x1, lecturaPatron: 29.6, lecturas: [{ secuencia: 1, valor: 31 }] }, x2],
          },
        ],
      });

      [...raiz().querySelectorAll<HTMLButtonElement>('button')]
        .find((b) => b.textContent?.trim() === 'Volver a enviar')!
        .click();
      await asentar(fixture);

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

    it('«Volver a enviar» y «Volver a guardar» nunca a la vez: tras un fallo de red, solo el del aviso', async () => {
      await montar({ ...HUMEDAD, resolucion: 1, obsoleto: true });
      const volverAEnviar = () =>
        raiz().querySelector<HTMLButtonElement>('button[data-volver-a-enviar]');
      const volverAGuardar = () =>
        raiz().querySelector<HTMLButtonElement>('[role="alert"] button[data-volver-a-guardar]');
      const botones = () =>
        [...raiz().querySelectorAll<HTMLButtonElement>('button')].filter((b) =>
          ['Volver a enviar', 'Volver a guardar'].includes(b.textContent?.trim() ?? ''),
        );

      const enviar = volverAEnviar()!;
      enviar.focus();
      enviar.click();
      await asentar(fixture);
      // Manda lo mismo que «Volver a guardar»: con la misma guarda, un segundo clic en vuelo no manda nada.
      expect(enviar.getAttribute('aria-disabled')).toBe('true');
      enviar.click();
      await asentar(fixture);
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
      await asentar(fixture);

      expect(botones().map((b) => b.textContent?.trim())).toEqual(['Volver a guardar']);
      expect(volverAEnviar()).toBeNull();
      // El botón pulsado se fue y el del aviso hace lo mismo: el foco va a él, no al vacío ni al título.
      expect(document.activeElement).toBe(volverAGuardar());

      volverAGuardar()!.click();
      await asentar(fixture);
      http
        .expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL))
        .flush(calibracion({ parametros: [TEMPERATURA, { ...HUMEDAD, resolucion: 1 }] }));
      await asentar(fixture);
      expect(botones()).toEqual([]);
      expect(texto()).not.toContain('La calibración del catálogo cambió para este parámetro');
    });

    it('si se borra todo mientras un guardado va de camino, su respuesta no vuelve a poner lo borrado', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      const x1 = casilla('Lectura del equipo en el punto X1 de Humedad relativa');
      await escribir(x1, '31');
      const enCamino = http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));

      // Mientras va, se borran la resolución y la lectura: no hay nada que mandar, y lo pendiente sigue.
      const resolucion = raiz().querySelector<HTMLInputElement>(
        `#parametro-${ID_HUMEDAD_CAL}-resolucion`,
      )!;
      resolucion.value = '';
      resolucion.dispatchEvent(new Event('input'));
      await escribir(x1, '');
      http.expectNone(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));

      // Llega la respuesta del guardado de antes, con la lectura y la resolución que ya no se ven.
      const [puntoX1, puntoX2] = HUMEDAD.pruebas![0].puntos!;
      const guardado: ParametroDeCalibracion = {
        ...HUMEDAD,
        resolucion: 1,
        pruebas: [
          {
            ...HUMEDAD.pruebas![0],
            puntos: [{ ...puntoX1, lecturas: [{ secuencia: 1, valor: 31 }] }, puntoX2],
          },
        ],
      };
      enCamino.flush(calibracion({ parametros: [TEMPERATURA, guardado] }));
      await asentar(fixture);

      expect(x1.value).toBe('');
      expect(resolucion.value).toBe('');

      // Y tampoco cuando la captura le pasa el parámetro recién guardado, como hace al llegar la respuesta.
      fixture.componentRef.setInput('parametro', guardado);
      await asentar(fixture);
      expect(x1.value).toBe('');
      expect(resolucion.value).toBe('');
    });

    it('si se borra todo mientras un guardado va de camino y el servidor lo rechaza, el rechazo se dice', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      const x1 = casilla('Lectura del equipo en el punto X1 de Humedad relativa');
      await escribir(x1, '31');
      const enCamino = http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));

      const resolucion = raiz().querySelector<HTMLInputElement>(
        `#parametro-${ID_HUMEDAD_CAL}-resolucion`,
      )!;
      resolucion.value = '';
      resolucion.dispatchEvent(new Event('input'));
      await escribir(x1, '');
      http.expectNone(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));

      enCamino.flush(
        { codigo: 'ERR_SERVICE_REPORT_002', mensaje: 'Lectura inválida' },
        { status: 400, statusText: 'Bad Request' },
      );
      await asentar(fixture);

      expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
    });

    it('una resolución de cero no se manda: el servidor la exige mayor que cero', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });

      await escribir(
        raiz().querySelector<HTMLInputElement>(`#parametro-${ID_HUMEDAD_CAL}-resolucion`)!,
        '0',
      );
      await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '31');

      http.expectNone(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));
      expect(raiz().querySelector('[data-aviso]')?.textContent).toContain(
        'La resolución del equipo tiene que ser mayor que cero.',
      );
    });

    it('borrar todas las lecturas de un parámetro manda la tabla vacía, con su resolución', async () => {
      // Decidido el 2026-12-11: el servidor admite la tabla vacía y borra con ella las lecturas del parámetro,
      // también las del patrón; lo que no admite es que falte además la resolución.
      const [x1, x2] = HUMEDAD.pruebas![0].puntos!;
      await montar({
        ...HUMEDAD,
        resolucion: 1,
        pruebas: [
          {
            ...HUMEDAD.pruebas![0],
            puntos: [{ ...x1, lecturas: [{ secuencia: 1, valor: 31 }] }, x2],
          },
        ],
      });

      await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '');

      const peticion = http.expectOne({
        method: 'PATCH',
        url: urlParametro(ID_REPORTE, ID_HUMEDAD_CAL),
      });
      expect(peticion.request.body).toEqual({ resolucion: 1, puntos: [] });
      peticion.flush(calibracion());
      await asentar(fixture);
    });

    it('la resolución sola también se guarda, sin esperar a la primera lectura', async () => {
      await montar({ ...HUMEDAD, resolucionAnterior: undefined });

      await escribir(
        raiz().querySelector<HTMLInputElement>(`#parametro-${ID_HUMEDAD_CAL}-resolucion`)!,
        '0,5',
      );

      const peticion = http.expectOne({
        method: 'PATCH',
        url: urlParametro(ID_REPORTE, ID_HUMEDAD_CAL),
      });
      expect(peticion.request.body).toEqual({ resolucion: 0.5, puntos: [] });
      peticion.flush(calibracion());
      await asentar(fixture);
    });

    it('sin la resolución no se pueden borrar las lecturas: no manda nada y dice por qué', async () => {
      const [x1, x2] = HUMEDAD.pruebas![0].puntos!;
      await montar({
        ...HUMEDAD,
        resolucion: 1,
        pruebas: [
          {
            ...HUMEDAD.pruebas![0],
            puntos: [{ ...x1, lecturas: [{ secuencia: 1, valor: 31 }] }, x2],
          },
        ],
      });

      await escribir(
        raiz().querySelector<HTMLInputElement>(`#parametro-${ID_HUMEDAD_CAL}-resolucion`)!,
        '',
      );
      await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '');

      http.expectNone(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));
      expect(raiz().querySelector('[data-aviso]')?.textContent).toContain(
        'Para borrar las lecturas hace falta la resolución del equipo.',
      );
    });

    it('sin la resolución tampoco se borra una lectura del patrón sola: también es algo guardado', async () => {
      const exactitud = TEMPERATURA.pruebas![0];
      await montar({
        ...TEMPERATURA,
        // Sin resultado: con uno conforme, la prueba terminada llegaría plegada.
        pruebas: [
          {
            ...exactitud,
            puntos: [{ ...exactitud.puntos![0], lecturas: [], resultado: undefined }],
          },
        ],
      });
      expect(casilla('Lectura del patrón en el punto X1 de Temperatura').value).toBe('15,2');

      const resolucion = raiz().querySelector<HTMLInputElement>(
        `#parametro-${ID_TEMPERATURA_CAL}-resolucion`,
      )!;
      resolucion.value = '';
      resolucion.dispatchEvent(new Event('input'));
      await escribir(casilla('Lectura del patrón en el punto X1 de Temperatura'), '');

      http.expectNone(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL));
      expect(raiz().querySelector('[data-aviso]')?.textContent?.trim()).toBe(
        'Para borrar las lecturas hace falta la resolución del equipo.',
      );
    });

    it('borrar las lecturas de un punto manda los demás sin él: la tabla entera sustituye a la anterior', async () => {
      await montar(MASA);

      await escribir(casilla('Indicación en la posición 1 de Masa'), '');

      const peticion = http.expectOne({
        method: 'PATCH',
        url: urlParametro(ID_REPORTE, ID_MASA_CAL),
      });
      expect(peticion.request.body).toEqual({
        resolucion: 0.1,
        puntos: [{ idPunto: 'pm-x1', lecturas: [{ secuencia: 1, valor: 5 }] }],
      });
      peticion.flush(calibracion());
      await asentar(fixture);
    });

    it('pegar desde una casilla del medio llena hacia abajo desde ella, sin el pegado del navegador', async () => {
      await montar(TEMPERATURA);
      const segunda = casilla('Equipo, toma 2 del punto R2 de Temperatura');
      const pegado = new Event('paste', { bubbles: true, cancelable: true });
      // Tres valores y solo quedan dos casillas: el que sobra no se escribe en ninguna parte.
      Object.defineProperty(pegado, 'clipboardData', {
        value: { getData: () => '21,8\r\n21,9\r\n21,7' },
      });

      segunda.dispatchEvent(pegado);
      await asentar(fixture);

      // Sin esto el navegador pegaría además las tres líneas, juntas, en la casilla.
      expect(pegado.defaultPrevented).toBe(true);
      const peticion = http.expectOne({
        method: 'PATCH',
        url: urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL),
      });
      expect(peticion.request.body.puntos).toContainEqual({
        idPunto: 'pt-r2',
        lecturaPatron: 21,
        lecturas: [
          { secuencia: 1, valor: 22.1 },
          { secuencia: 2, valor: 21.8 },
          { secuencia: 3, valor: 21.9 },
        ],
      });
      peticion.flush(calibracion());
      await asentar(fixture);
    });

    it('un solo valor se pega como siempre: no se intercepta', async () => {
      await montar(TEMPERATURA);
      const pegado = new Event('paste', { bubbles: true, cancelable: true });
      Object.defineProperty(pegado, 'clipboardData', { value: { getData: () => '21,8' } });

      casilla('Equipo, toma 3 del punto R2 de Temperatura').dispatchEvent(pegado);
      await asentar(fixture);

      expect(pegado.defaultPrevented).toBe(false);
      http.expectNone(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL));
    });
  });

  describe('las casillas mal escritas', () => {
    it('una lectura del patrón mal escrita deja de contar si su punto pasa a tener nominal', async () => {
      await montar(TEMPERATURA);
      await escribir(casilla('Lectura del patrón en el punto X3 de Temperatura'), 'abc');
      http.expectNone(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL));
      expect(raiz().querySelector('[data-mal-escritas]')?.textContent).toContain(
        'Lectura del patrón en el punto X3 de Temperatura',
      );

      // La plantilla le pone valor nominal: la casilla del patrón ya no se ve, y no puede impedir guardar.
      const exactitud = TEMPERATURA.pruebas![0];
      const [x1, x2, x3] = exactitud.puntos!;
      fixture.componentRef.setInput('parametro', {
        ...TEMPERATURA,
        obsoleto: true,
        pruebas: [
          { ...exactitud, puntos: [x1, x2, { ...x3, valor: 30, referencia: 30 }] },
          TEMPERATURA.pruebas![1],
        ],
      });
      await asentar(fixture);

      expect(raiz().querySelector('[data-mal-escritas]')).toBeNull();
    });

    it('en la exactitud, la lectura del equipo, la del patrón y la resolución también se marcan y se listan', async () => {
      await montar(TEMPERATURA);
      const lectura = casilla('Lectura del equipo en el punto X3 de Temperatura');
      const patron = casilla('Lectura del patrón en el punto X3 de Temperatura');
      const resolucion = raiz().querySelector<HTMLInputElement>(
        `#parametro-${ID_TEMPERATURA_CAL}-resolucion`,
      )!;

      await escribir(lectura, 'abc');
      await escribir(patron, '1e3');
      await escribir(resolucion, '0,1,1');

      http.expectNone(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL));
      for (const mala of [lectura, patron, resolucion]) {
        expect(mala.getAttribute('aria-invalid')).toBe('true');
      }
      // Una bien escrita no lleva la marca.
      expect(
        casilla('Lectura del equipo en el punto X1 de Temperatura').hasAttribute('aria-invalid'),
      ).toBe(false);
      const lista = raiz().querySelector('[data-mal-escritas]')!;
      expect(lista.getAttribute('role')).toBe('alert');
      expect(lista.textContent).toContain('Lectura del equipo en el punto X3 de Temperatura:');
      expect(lista.textContent).toContain('Lectura del patrón en el punto X3 de Temperatura:');
      expect(lista.textContent).toContain('Resolución del equipo de Temperatura:');
      expect(raiz().querySelector('[data-aviso]')?.textContent).toContain(
        'Hay casillas que no son un número',
      );
    });

    it('se revisan al salir de la casilla, no a cada tecla', async () => {
      await montar(TEMPERATURA);
      const lectura = casilla('Lectura del equipo en el punto X3 de Temperatura');

      // «25,» camino de «25,9»: mientras se escribe no se anuncia nada.
      lectura.value = '25,';
      lectura.dispatchEvent(new Event('input'));
      await asentar(fixture);
      expect(raiz().querySelector('[data-mal-escritas]')).toBeNull();
      expect(lectura.hasAttribute('aria-invalid')).toBe(false);

      lectura.dispatchEvent(new Event('change', { bubbles: true }));
      await asentar(fixture);
      expect(raiz().querySelector('[data-mal-escritas]')?.textContent).toContain(
        'Lectura del equipo en el punto X3 de Temperatura:',
      );
      expect(lectura.getAttribute('aria-invalid')).toBe('true');
      http.expectNone(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL));
    });

    it('más de quince cifras no se manda: JSON las redondearía en silencio', async () => {
      await montar(TEMPERATURA);
      const lectura = casilla('Lectura del equipo en el punto X3 de Temperatura');

      await escribir(lectura, '25,12345678901234');

      http.expectNone(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL));
      expect(lectura.getAttribute('aria-invalid')).toBe('true');
      expect(raiz().querySelector('[data-mal-escritas]')?.textContent).toContain(
        'Demasiadas cifras: hasta 15',
      );
    });
  });

  it('tras un rechazo del servidor, el bloque se vuelve a rehacer con lo que llega', async () => {
    await montar({ ...HUMEDAD, resolucion: 1 });
    await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '31');
    http
      .expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL))
      .flush({ codigo: 'ERR_VALIDATION' }, { status: 400, statusText: 'Bad Request' });
    await asentar(fixture);

    // Lo rechazado no se guardó: la casilla enseña lo que el servidor tiene, y el error sigue a la vista.
    expect(casilla('Lectura del equipo en el punto X1 de Humedad relativa').value).toBe('');
    expect(raiz().querySelector('[role="alert"]')).not.toBeNull();

    // Y lo que llega después —otra pestaña, otro guardado— lo rehace, aunque el formulario se ensució.
    const [x1, x2] = HUMEDAD.pruebas![0].puntos!;
    fixture.componentRef.setInput('parametro', {
      ...HUMEDAD,
      resolucion: 1,
      pruebas: [
        {
          ...HUMEDAD.pruebas![0],
          puntos: [{ ...x1, lecturas: [{ secuencia: 1, valor: 29 }] }, x2],
        },
      ],
    });
    await asentar(fixture);

    expect(casilla('Lectura del equipo en el punto X1 de Humedad relativa').value).toBe('29');
  });

  it('un rechazo del servidor no borra lo que se está tecleando en otra casilla', async () => {
    await montar({ ...HUMEDAD, resolucion: 1 });
    const x2 = casilla('Lectura del equipo en el punto X2 de Humedad relativa');
    await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '31');
    // Se teclea en la casilla siguiente sin salir de ella, mientras el primer guardado está en vuelo.
    x2.value = '61';
    x2.dispatchEvent(new Event('input'));
    await asentar(fixture);

    http
      .expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL))
      .flush({ codigo: 'ERR_VALIDATION' }, { status: 400, statusText: 'Bad Request' });
    await asentar(fixture);

    expect(x2.value).toBe('61');
    expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
  });

  describe('si el guardado no llega al servidor —la red, un 500—, lo escrito se queda', () => {
    const fallos: [string, (peticion: ReturnType<HttpTestingController['expectOne']>) => void][] = [
      ['sin red', (peticion) => peticion.error(new ProgressEvent('error'))],
      [
        'un 500',
        (peticion) => peticion.flush(null, { status: 500, statusText: 'Internal Server Error' }),
      ],
      // Un 401 —la sesión caducó— o un 429 —demasiadas peticiones— no juzgan lo mandado.
      ['un 401', (peticion) => peticion.flush(null, { status: 401, statusText: 'Unauthorized' })],
      [
        'un 429',
        (peticion) => peticion.flush(null, { status: 429, statusText: 'Too Many Requests' }),
      ],
    ];

    for (const [nombre, fallar] of fallos) {
      it(`${nombre}: no vuelve a lo guardado, dice el error y la siguiente salida lo manda`, async () => {
        await montar({ ...HUMEDAD, resolucion: 1 });
        const x1 = casilla('Lectura del equipo en el punto X1 de Humedad relativa');
        await escribir(x1, '31');
        fallar(http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)));
        await asentar(fixture);

        // El servidor no decidió nada: lo tecleado no se cambia por lo que tenía.
        expect(x1.value).toBe('31');
        expect(raiz().querySelector('[role="alert"]')).not.toBeNull();

        // Y la calibración que llegue entretanto —otro parámetro, otra pestaña— tampoco lo pisa.
        fixture.componentRef.setInput('parametro', { ...HUMEDAD, resolucion: 1 });
        await asentar(fixture);
        expect(x1.value).toBe('31');

        await escribir(casilla('Lectura del equipo en el punto X2 de Humedad relativa'), '61');
        const reintento = http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));
        expect(reintento.request.body.puntos).toEqual([
          { idPunto: 'ph-1', lecturas: [{ secuencia: 1, valor: 31 }] },
          { idPunto: 'ph-2', lecturas: [{ secuencia: 1, valor: 61 }] },
        ]);
        reintento.flush(calibracion());
        await asentar(fixture);
      });
    }
  });

  describe('«Volver a guardar», tras un fallo que el servidor no decidió', () => {
    const volverAGuardar = () =>
      raiz().querySelector<HTMLButtonElement>('[role="alert"] button[data-volver-a-guardar]');
    const SIN_RED =
      'No se pudo guardar: no hay conexión o el servidor falló. Lo escrito sigue aquí, sin guardar.';
    const fallos: [
      string,
      (peticion: ReturnType<HttpTestingController['expectOne']>) => void,
      string,
    ][] = [
      ['sin red', (peticion) => peticion.error(new ProgressEvent('error')), SIN_RED],
      [
        'un 500',
        (peticion) => peticion.flush(null, { status: 500, statusText: 'Internal Server Error' }),
        SIN_RED,
      ],
      // Un 401 —la sesión caducó—, un 408 o un 429 —demasiadas peticiones— no juzgan lo mandado. El 401 se
      // dice aparte: reintentar sirve si la sesión ya se renovó, y si no hay que volver a entrar.
      [
        'un 401',
        (peticion) => peticion.flush(null, { status: 401, statusText: 'Unauthorized' }),
        'Su sesión expiró: vuelva a iniciar sesión; lo escrito sigue aquí, sin guardar.',
      ],
      [
        'un 408',
        (peticion) => peticion.flush(null, { status: 408, statusText: 'Request Timeout' }),
        SIN_RED,
      ],
      [
        'un 429',
        (peticion) => peticion.flush(null, { status: 429, statusText: 'Too Many Requests' }),
        SIN_RED,
      ],
    ];

    for (const [nombre, fallar, aviso] of fallos) {
      it(`${nombre}: el aviso lo ofrece, manda lo mismo sin salir de ninguna casilla y al guardarse desaparece`, async () => {
        await montar({ ...HUMEDAD, resolucion: 1 });
        await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '31');
        const primero = http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));
        const mandado = primero.request.body;
        fallar(primero);
        await asentar(fixture);

        expect(
          raiz().querySelector('[role="alert"] p')?.textContent?.replace(/\s+/g, ' ').trim(),
        ).toBe(aviso);
        expect(volverAGuardar()?.textContent?.trim()).toBe('Volver a guardar');

        volverAGuardar()!.click();
        await asentar(fixture);
        const reintento = http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));
        expect(reintento.request.method).toBe('PATCH');
        expect(reintento.request.body).toEqual(mandado);
        // Mientras va, el aviso sigue y el botón no se puede volver a pulsar.
        expect(volverAGuardar()?.getAttribute('aria-disabled')).toBe('true');

        reintento.flush(calibracion());
        await asentar(fixture);
        expect(raiz().querySelector('[role="alert"]')).toBeNull();
        expect(volverAGuardar()).toBeNull();
      });
    }

    describe('el foco y lo que se dice en cada intento', () => {
      const titulo = () => raiz().querySelector<HTMLElement>(`#parametro-${ID_HUMEDAD_CAL}`);
      const estadoDelReintento = () =>
        raiz()
          .querySelector('[role="alert"] + [role="status"][data-estado-del-reintento]')
          ?.textContent?.trim();

      /** Un primer guardado que no llega, y el botón pulsado desde el teclado: con el foco en él. */
      async function pulsarTrasUnFallo(): Promise<HTMLButtonElement> {
        await montar({ ...HUMEDAD, resolucion: 1 });
        await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '31');
        http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
        await asentar(fixture);
        // La línea de estado está a la vista antes de decir nada, al lado del aviso y no dentro: un estado
        // dentro de un aviso atómico hace que NVDA o JAWS lo relean entero.
        expect(estadoDelReintento()).toBe('');
        expect(raiz().querySelector('[role="alert"] [role="status"]')).toBeNull();
        const boton = volverAGuardar()!;
        boton.focus();
        boton.click();
        await asentar(fixture);

        return boton;
      }

      it('mientras va, el botón no suelta el foco ni manda otra vez, y dice «Guardando…»', async () => {
        const boton = await pulsarTrasUnFallo();

        // aria-disabled y no disabled: un botón desactivado pierde el foco y el teclado se queda en el vacío.
        expect(boton.disabled).toBe(false);
        expect(boton.getAttribute('aria-disabled')).toBe('true');
        expect(document.activeElement).toBe(boton);
        expect(estadoDelReintento()).toBe('Guardando…');

        boton.click();
        await asentar(fixture);
        // Uno solo en vuelo: el segundo clic no mandó nada.
        http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).flush(calibracion());
        await asentar(fixture);
      });

      it('si sale bien, el aviso se va y el foco va al título del parámetro', async () => {
        await pulsarTrasUnFallo();
        http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).flush(calibracion());
        await asentar(fixture);

        expect(volverAGuardar()).toBeNull();
        expect(document.activeElement).toBe(titulo());
      });

      it('si el servidor lo rechaza, el botón se va y el foco va al título', async () => {
        await pulsarTrasUnFallo();
        http
          .expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL))
          .flush({ codigo: 'ERR_VALIDATION' }, { status: 400, statusText: 'Bad Request' });
        await asentar(fixture);

        expect(volverAGuardar()).toBeNull();
        expect(document.activeElement).toBe(titulo());
      });

      it('si vuelve a fallar, dice «Sigue sin guardarse.» y el foco se queda en el botón', async () => {
        const boton = await pulsarTrasUnFallo();
        http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
        await asentar(fixture);

        expect(estadoDelReintento()).toBe('Sigue sin guardarse.');
        expect(volverAGuardar()).toBe(boton);
        expect(boton.hasAttribute('aria-disabled')).toBe(false);
        expect(document.activeElement).toBe(boton);

        // Y el siguiente intento vuelve a decirse.
        boton.click();
        await asentar(fixture);
        expect(estadoDelReintento()).toBe('Guardando…');
        http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).flush(calibracion());
        await asentar(fixture);
      });

      for (const pulsar of [false, true]) {
        it(`con el tabulador desde una casilla cambiada hasta el botón${pulsar ? ', pulsado mientras va,' : ''} y el guardado que lanzó esa salida sale bien: el foco va al título`, async () => {
          await montar({ ...HUMEDAD, resolucion: 1 });
          await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '31');
          http
            .expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL))
            .error(new ProgressEvent('error'));
          await asentar(fixture);

          // Se corrige X2 y se sale con el tabulador: la salida manda el guardado y el foco cae en el botón.
          const x2 = casilla('Lectura del equipo en el punto X2 de Humedad relativa');
          x2.focus();
          x2.value = '61';
          x2.dispatchEvent(new Event('input'));
          x2.dispatchEvent(new Event('change', { bubbles: true }));
          volverAGuardar()!.focus();
          await asentar(fixture);
          if (pulsar) {
            // Con el guardado en vuelo el botón no hace nada: tampoco se recuerda como pulsado.
            volverAGuardar()!.click();
            await asentar(fixture);
          }

          http
            .expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL))
            .flush(calibracion({ parametros: [TEMPERATURA, { ...HUMEDAD, resolucion: 1 }] }));
          await asentar(fixture);

          expect(volverAGuardar()).toBeNull();
          expect(document.activeElement).toBe(titulo());
        });
      }

      it('si quien lo pulsó ya está en otra casilla, el foco no se le quita', async () => {
        await pulsarTrasUnFallo();
        const x2 = casilla('Lectura del equipo en el punto X2 de Humedad relativa');
        x2.focus();
        http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).flush(calibracion());
        await asentar(fixture);

        expect(document.activeElement).toBe(x2);
      });
    });

    it('un 403 dice que no hay permiso, sin ofrecer volver a guardar ni volver a enviar: lo escrito se queda', async () => {
      await montar({ ...HUMEDAD, resolucion: 1, obsoleto: true });
      const x1 = casilla('Lectura del equipo en el punto X1 de Humedad relativa');
      await escribir(x1, '31');
      http
        .expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL))
        .flush(null, { status: 403, statusText: 'Forbidden' });
      await asentar(fixture);

      expect(
        raiz().querySelector('[role="alert"] p')?.textContent?.replace(/\s+/g, ' ').trim(),
      ).toBe('No tiene permiso para guardar estas lecturas.');
      // Sin permiso, mandar otra vez daría otro 403.
      expect(raiz().querySelector('button[data-volver-a-guardar]')).toBeNull();
      expect(raiz().querySelector('button[data-volver-a-enviar]')).toBeNull();
      expect(x1.value).toBe('31');
    });

    it('tras un rechazo del servidor —un 400— no se ofrece, aunque quede algo sin guardar', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '31');
      // Se teclea en otra casilla mientras el guardado va: queda algo pendiente tras el rechazo.
      const x2 = casilla('Lectura del equipo en el punto X2 de Humedad relativa');
      x2.value = '61';
      x2.dispatchEvent(new Event('input'));
      await asentar(fixture);
      http
        .expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL))
        .flush({ codigo: 'ERR_VALIDATION' }, { status: 400, statusText: 'Bad Request' });
      await asentar(fixture);

      expect(x2.value).toBe('61');
      expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
      expect(raiz().querySelector('button[data-volver-a-guardar]')).toBeNull();
    });

    it('sin la resolución no manda nada, como al salir de una casilla', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '31');
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
      await asentar(fixture);
      // Se borra la resolución sin salir de la casilla: lo que hay ahora no se puede mandar.
      const resolucion = raiz().querySelector<HTMLInputElement>(
        `#parametro-${ID_HUMEDAD_CAL}-resolucion`,
      )!;
      resolucion.value = '';
      resolucion.dispatchEvent(new Event('input'));
      await asentar(fixture);

      volverAGuardar()!.click();
      await asentar(fixture);

      http.expectNone(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));
      expect(texto()).toContain('Para guardar las lecturas hace falta la resolución del equipo.');
      // Con lo que falta dicho, lo escrito sigue sin guardar y el botón sigue ofreciéndose.
      expect(volverAGuardar()).not.toBeNull();
    });

    it('un «Volver a guardar» que no manda nada no se recuerda: el guardado siguiente no mueve el foco', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '31');
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
      await asentar(fixture);
      const resolucion = raiz().querySelector<HTMLInputElement>(
        `#parametro-${ID_HUMEDAD_CAL}-resolucion`,
      )!;
      resolucion.value = '';
      resolucion.dispatchEvent(new Event('input'));
      await asentar(fixture);

      // Sin la resolución, el botón pulsado desde el teclado no manda nada.
      const boton = volverAGuardar()!;
      boton.focus();
      boton.click();
      await asentar(fixture);
      http.expectNone(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));

      // Se escribe la resolución, se sale de la casilla y el foco queda fuera de todo: el guardado sale bien.
      resolucion.focus();
      await escribir(resolucion, '1');
      resolucion.blur();
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).flush(calibracion());
      await asentar(fixture);

      // El botón se fue, pero no lo pulsó este guardado: el foco no se lleva a ningún sitio.
      expect(volverAGuardar()).toBeNull();
      expect(document.activeElement).toBe(document.body);
    });

    it('con todo borrado —la resolución y las lecturas— no hay nada que mandar: el aviso se va', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      const x1 = casilla('Lectura del equipo en el punto X1 de Humedad relativa');
      await escribir(x1, '31');
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
      await asentar(fixture);
      // Se borra lo tecleado y la resolución sin salir de las casillas: queda una tabla vacía.
      const resolucion = raiz().querySelector<HTMLInputElement>(
        `#parametro-${ID_HUMEDAD_CAL}-resolucion`,
      )!;
      for (const control of [x1, resolucion]) {
        control.value = '';
        control.dispatchEvent(new Event('input'));
      }
      await asentar(fixture);

      const boton = volverAGuardar()!;
      boton.focus();
      boton.click();
      await asentar(fixture);

      // El servidor no tiene lecturas de este parámetro, y una tabla vacía sin resolución no se manda.
      http.expectNone(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));
      expect(volverAGuardar()).toBeNull();
      expect(texto()).not.toContain('Lo escrito sigue aquí');
      expect(document.activeElement).toBe(raiz().querySelector(`#parametro-${ID_HUMEDAD_CAL}`));

      // Nada queda pendiente: ni el error de antes —sin nada que reintentar— ni la casilla vacía de una
      // resolución que el servidor sigue guardando.
      expect(raiz().querySelector('[role="alert"]')).toBeNull();
      expect(resolucion.value).toBe('1');

      // Y el bloque vuelve a seguir al servidor: lo que otra pestaña guarde se enseña.
      const [puntoX1, puntoX2] = HUMEDAD.pruebas![0].puntos!;
      fixture.componentRef.setInput('parametro', {
        ...HUMEDAD,
        resolucion: 1,
        pruebas: [
          {
            ...HUMEDAD.pruebas![0],
            puntos: [{ ...puntoX1, lecturas: [{ secuencia: 1, valor: 31 }] }, puntoX2],
          },
        ],
      });
      await asentar(fixture);
      expect(x1.value).toBe('31');
    });

    it('tras quedarse sin nada que mandar, lo que se escriba después no resucita el aviso de antes', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      const x1 = casilla('Lectura del equipo en el punto X1 de Humedad relativa');
      await escribir(x1, '31');
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
      await asentar(fixture);
      expect(volverAGuardar()).not.toBeNull();

      // Se borra todo —lecturas y resolución— y se sale de la casilla: no queda nada que mandar.
      const resolucion = raiz().querySelector<HTMLInputElement>(
        `#parametro-${ID_HUMEDAD_CAL}-resolucion`,
      )!;
      resolucion.value = '';
      resolucion.dispatchEvent(new Event('input'));
      await escribir(x1, '');
      http.expectNone(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));
      expect(raiz().querySelector('[role="alert"]')).toBeNull();

      // Lo que se teclea después, sin salir todavía de la casilla, no trae de vuelta el fallo de red de antes.
      x1.value = '32';
      x1.dispatchEvent(new Event('input'));
      await asentar(fixture);
      expect(raiz().querySelector('[role="alert"]')).toBeNull();
      expect(texto()).not.toContain('Lo escrito sigue aquí');
    });

    it('el aviso dice qué pasó y el botón nombra el parámetro para el lector de pantalla', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '31');
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
      await asentar(fixture);

      expect(
        raiz().querySelector('[role="alert"] p')?.textContent?.replace(/\s+/g, ' ').trim(),
      ).toBe(
        'No se pudo guardar: no hay conexión o el servidor falló. Lo escrito sigue aquí, sin guardar.',
      );
      expect(volverAGuardar()?.getAttribute('aria-label')).toBe(
        'Volver a guardar las lecturas de Humedad relativa',
      );
    });

    it('un guardado que sale bien quita el botón aunque quede algo tecleado sin guardar', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '31');
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
      await asentar(fixture);

      volverAGuardar()!.click();
      await asentar(fixture);
      // Mientras el reintento va, se teclea en otra casilla sin salir de ella: queda algo pendiente.
      const x2 = casilla('Lectura del equipo en el punto X2 de Humedad relativa');
      x2.value = '61';
      x2.dispatchEvent(new Event('input'));
      await asentar(fixture);
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).flush(calibracion());
      await asentar(fixture);

      // El último guardado llegó: no hay fallo que reintentar, y lo tecleado se manda al salir de la casilla.
      expect(volverAGuardar()).toBeNull();
      expect(raiz().querySelector('[role="alert"]')).toBeNull();
      expect(x2.value).toBe('61');
    });

    it('si el reporte deja de ser editable, no se ofrece y lo escrito se queda', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      const x1 = casilla('Lectura del equipo en el punto X1 de Humedad relativa');
      await escribir(x1, '31');
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
      await asentar(fixture);
      expect(volverAGuardar()).not.toBeNull();

      fixture.componentRef.setInput('editable', false);
      await asentar(fixture);

      expect(raiz().querySelector('button[data-volver-a-guardar]')).toBeNull();
      expect(x1.disabled).toBe(true);
    });

    it('un 400 tras un fallo de red: el botón se va y el bloque vuelve a lo guardado, con el porqué', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      const x1 = casilla('Lectura del equipo en el punto X1 de Humedad relativa');
      await escribir(x1, '31');
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
      await asentar(fixture);

      volverAGuardar()!.click();
      await asentar(fixture);
      http
        .expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL))
        .flush({ codigo: 'ERR_VALIDATION' }, { status: 400, statusText: 'Bad Request' });
      await asentar(fixture);

      // El servidor decidió: lo que tiene es lo que vale, y mandarlo otra vez daría lo mismo.
      expect(raiz().querySelector('button[data-volver-a-guardar]')).toBeNull();
      expect(raiz().querySelector('[role="alert"]')?.textContent).not.toContain(
        'Lo escrito sigue aquí',
      );
      expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
      expect(x1.value).toBe('');
    });

    it('un 400 tras un fallo de red, con algo tecleado entretanto, tampoco lo ofrece', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '31');
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
      await asentar(fixture);

      volverAGuardar()!.click();
      await asentar(fixture);
      // Mientras el reintento va se teclea en otra casilla: tras el rechazo queda algo sin guardar.
      const x2 = casilla('Lectura del equipo en el punto X2 de Humedad relativa');
      x2.value = '61';
      x2.dispatchEvent(new Event('input'));
      await asentar(fixture);
      http
        .expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL))
        .flush({ codigo: 'ERR_VALIDATION' }, { status: 400, statusText: 'Bad Request' });
      await asentar(fixture);

      // El último fallo lo decidió el servidor: el fallo de red de antes ya no cuenta.
      expect(x2.value).toBe('61');
      expect(raiz().querySelector('button[data-volver-a-guardar]')).toBeNull();
      expect(raiz().querySelector('[role="alert"]')?.textContent).not.toContain(
        'Lo escrito sigue aquí',
      );
    });

    it('sin red al borrar todas las lecturas, la casilla sigue vacía y el reintento manda la tabla vacía', async () => {
      const [x1, x2] = HUMEDAD.pruebas![0].puntos!;
      await montar({
        ...HUMEDAD,
        resolucion: 1,
        pruebas: [
          {
            ...HUMEDAD.pruebas![0],
            puntos: [{ ...x1, lecturas: [{ secuencia: 1, valor: 31 }] }, x2],
          },
        ],
      });
      const lectura = casilla('Lectura del equipo en el punto X1 de Humedad relativa');
      await escribir(lectura, '');
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
      await asentar(fixture);

      // El servidor no borró nada, pero lo que se quería es borrarla: no vuelve el 31.
      expect(lectura.value).toBe('');

      volverAGuardar()!.click();
      await asentar(fixture);
      const reintento = http.expectOne({
        method: 'PATCH',
        url: urlParametro(ID_REPORTE, ID_HUMEDAD_CAL),
      });
      expect(reintento.request.body).toEqual({ resolucion: 1, puntos: [] });
      reintento.flush(calibracion());
      await asentar(fixture);
    });
  });

  it('mientras hay algo escrito sin confirmar, lo que llega del servidor no lo pisa', async () => {
    await montar({ ...HUMEDAD, resolucion: 1 });
    const x2 = casilla('Lectura del equipo en el punto X2 de Humedad relativa');
    await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '31');
    // Se teclea en la casilla siguiente sin salir de ella, mientras el primer guardado está en vuelo.
    x2.value = '61';
    x2.dispatchEvent(new Event('input'));
    await asentar(fixture);

    http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).flush(calibracion());
    await asentar(fixture);
    fixture.componentRef.setInput('parametro', { ...HUMEDAD, resolucion: 1 });
    await asentar(fixture);

    expect(x2.value).toBe('61');
  });

  it('rehacerse cambia los valores de los mismos controles, no crea otros', async () => {
    await montar({ ...HUMEDAD, resolucion: 1 });
    const bloque = fixture.componentInstance;
    const antes = {
      lectura: bloque['lecturaDe']('ph-1', 0),
      patron: bloque['patronDe']('ph-1'),
      otra: bloque['lecturaDe']('ph-2', 0),
    };

    const [x1, x2] = HUMEDAD.pruebas![0].puntos!;
    fixture.componentRef.setInput('parametro', {
      ...HUMEDAD,
      resolucion: 1,
      pruebas: [
        {
          ...HUMEDAD.pruebas![0],
          puntos: [{ ...x1, lecturas: [{ secuencia: 1, valor: 31 }] }, x2],
        },
      ],
    });
    await asentar(fixture);

    expect(bloque['lecturaDe']('ph-1', 0)).toBe(antes.lectura);
    expect(bloque['patronDe']('ph-1')).toBe(antes.patron);
    expect(bloque['lecturaDe']('ph-2', 0)).toBe(antes.otra);
    expect(antes.lectura.value).toBe('31');
    expect(casilla('Lectura del equipo en el punto X1 de Humedad relativa').value).toBe('31');
  });

  it('la desviación se enseña con las dos cifras que el servidor imprime, con su cero', async () => {
    // s = 0,0496 se imprime «0,050» (dos cifras significativas), y el servidor lo manda así: «0.050».
    const r1 = TEMPERATURA.pruebas![1].puntos![0];
    await montar({
      ...TEMPERATURA,
      pruebas: [
        TEMPERATURA.pruebas![0],
        {
          ...TEMPERATURA.pruebas![1],
          puntos: [
            {
              ...r1,
              resultado: {
                ...r1.resultado!,
                desviacion: 0.0496,
                impreso: { ...r1.resultado!.impreso!, desviacion: '0.050' },
              },
            },
            TEMPERATURA.pruebas![1].puntos![1],
          ],
        },
      ],
    });

    const repetibilidad = raiz().querySelector('[data-prueba="REPETIBILIDAD"]')!;
    expect(repetibilidad.querySelector('[data-desviacion]')?.textContent?.trim()).toBe('0,050');
  });

  it('un resultado impreso sin U dice «—» en la columna de la U, no «±»', async () => {
    const r1 = TEMPERATURA.pruebas![1].puntos![0];
    await montar({
      ...TEMPERATURA,
      pruebas: [
        TEMPERATURA.pruebas![0],
        {
          ...TEMPERATURA.pruebas![1],
          puntos: [
            {
              ...r1,
              resultado: {
                ...r1.resultado!,
                impreso: { ...r1.resultado!.impreso!, uExpandida: undefined },
              },
            },
            TEMPERATURA.pruebas![1].puntos![1],
          ],
        },
      ],
    });

    const repetibilidad = raiz().querySelector('[data-prueba="REPETIBILIDAD"]')!;
    expect(repetibilidad.querySelector('[data-u]')?.textContent?.trim()).toBe('—');
  });

  it('sin resolución guardada, los decimales salen de la del servicio anterior', async () => {
    // La resolución que se propone en la casilla es la anterior, y con ella se escriben la carga y el nominal.
    await montar({ ...MASA, resolucion: undefined, resolucionAnterior: 0.1 });

    expect(texto()).toContain('Carga en todas las posiciones: 60,0 kg');
  });

  it('cerrarse con una casilla a medio escribir también lo desactiva todo, aunque no llegue otra calibración', async () => {
    await montar(TEMPERATURA);
    // Una casilla mal escrita deja el formulario sucio: con él sucio, la calibración que llega no lo rehace.
    await escribir(casilla('Lectura del equipo en el punto X3 de Temperatura'), 'abc');
    http.expectNone(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL));

    fixture.componentRef.setInput('editable', false);
    await asentar(fixture);

    expect(casillas().length).toBeGreaterThan(0);
    expect(casillas().every((c) => c.disabled)).toBe(true);
  });

  describe('lo que llega del servidor después de guardar, y dos guardados seguidos', () => {
    const X1 = 'Lectura del equipo en el punto X1 de Humedad relativa';
    const X2 = 'Lectura del equipo en el punto X2 de Humedad relativa';
    const volverAGuardar = () =>
      raiz().querySelector<HTMLButtonElement>('[role="alert"] button[data-volver-a-guardar]');
    /** La humedad con resolución 1 y las lecturas que el servidor tenga de X1 y X2. */
    const humedadCon = (x1: number | null, x2: number | null = null): ParametroDeCalibracion => {
      const [p1, p2] = HUMEDAD.pruebas![0].puntos!;
      const lecturas = (valor: number | null) => (valor === null ? [] : [{ secuencia: 1, valor }]);

      return {
        ...HUMEDAD,
        resolucion: 1,
        pruebas: [
          {
            ...HUMEDAD.pruebas![0],
            puntos: [
              { ...p1, lecturas: lecturas(x1) },
              { ...p2, lecturas: lecturas(x2) },
            ],
          },
        ],
      };
    };

    it('tras guardar, una calibración más nueva —otra pestaña— se sigue: el bloque no se queda en la respuesta', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      const x1 = casilla(X1);
      await escribir(x1, '31,0');
      http
        .expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL))
        .flush(calibracion({ parametros: [TEMPERATURA, humedadCon(31)] }));
      await asentar(fixture);
      expect(x1.value).toBe('31,0');

      // Otra pestaña guardó X2: la ficha vuelve a pedir la calibración y trae lo nuevo.
      fixture.componentRef.setInput('parametro', humedadCon(31, 62));
      await asentar(fixture);
      expect(casilla(X2).value).toBe('62');
      // Lo que vale lo mismo se queda como se escribió.
      expect(x1.value).toBe('31,0');

      // Y si la otra pestaña cambia X1, también se sigue.
      fixture.componentRef.setInput('parametro', humedadCon(33, 62));
      await asentar(fixture);
      expect(x1.value).toBe('33');
    });

    it('un 404 —el reporte se retiró entretanto— lo decide el servidor: vuelve a lo guardado y no ofrece volver a guardar', async () => {
      await montar(humedadCon(30));
      const x1 = casilla(X1);
      await escribir(x1, '31');
      http
        .expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL))
        .flush({ code: 'ERR_SERVICE_REPORT_001' }, { status: 404, statusText: 'Not Found' });
      await asentar(fixture);

      expect(volverAGuardar()).toBeNull();
      expect(x1.value).toBe('30');
      expect(raiz().querySelector('[role="alert"]')?.textContent?.trim()).toBe(
        'Ese reporte no existe o fue retirado.',
      );
    });

    it('dos guardados seguidos: si el primero no llega y el segundo sí, no queda nada que reintentar', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      await escribir(casilla(X1), '31');
      await escribir(casilla(X2), '61');
      // Van en fila: el segundo no sale hasta que el primero responde.
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
      await asentar(fixture);
      const segundo = http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));
      expect(segundo.request.body).toEqual({
        resolucion: 1,
        puntos: [
          { idPunto: 'ph-1', lecturas: [{ secuencia: 1, valor: 31 }] },
          { idPunto: 'ph-2', lecturas: [{ secuencia: 1, valor: 61 }] },
        ],
      });
      // El fallo del primero ya no cuenta: el segundo lleva lo mismo y está en vuelo.
      expect(volverAGuardar()).toBeNull();

      segundo.flush(calibracion({ parametros: [TEMPERATURA, humedadCon(31, 61)] }));
      await asentar(fixture);
      expect(raiz().querySelector('[role="alert"]')).toBeNull();
      expect(texto()).toContain('Guardado.');
    });

    it('dos guardados seguidos: si el primero llega y el segundo no, el reintento manda las dos lecturas', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      const x2 = casilla(X2);
      await escribir(casilla(X1), '31');
      await escribir(x2, '61');
      http
        .expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL))
        .flush(calibracion({ parametros: [TEMPERATURA, humedadCon(31)] }));
      await asentar(fixture);
      // La respuesta del primero, sin X2, no borra lo que va en el segundo.
      expect(x2.value).toBe('61');
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
      await asentar(fixture);

      expect(x2.value).toBe('61');
      volverAGuardar()!.click();
      await asentar(fixture);
      const reintento = http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));
      expect(reintento.request.body).toEqual({
        resolucion: 1,
        puntos: [
          { idPunto: 'ph-1', lecturas: [{ secuencia: 1, valor: 31 }] },
          { idPunto: 'ph-2', lecturas: [{ secuencia: 1, valor: 61 }] },
        ],
      });
      reintento.flush(calibracion({ parametros: [TEMPERATURA, humedadCon(31, 61)] }));
      await asentar(fixture);
      expect(volverAGuardar()).toBeNull();
    });

    it('tras un reintento fallido y un guardado bueno, el fallo siguiente empieza sin «Sigue sin guardarse.»', async () => {
      const estadoDelReintento = () =>
        raiz().querySelector('[data-estado-del-reintento]')?.textContent?.trim();
      await montar({ ...HUMEDAD, resolucion: 1 });
      await escribir(casilla(X1), '31');
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
      await asentar(fixture);
      volverAGuardar()!.click();
      await asentar(fixture);
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
      await asentar(fixture);
      expect(estadoDelReintento()).toBe('Sigue sin guardarse.');

      // Salir de una casilla cambiada también es un guardado, y se dice mientras va.
      await escribir(casilla(X2), '61');
      expect(estadoDelReintento()).toBe('Guardando…');
      http
        .expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL))
        .flush(calibracion({ parametros: [TEMPERATURA, humedadCon(31, 61)] }));
      await asentar(fixture);
      expect(volverAGuardar()).toBeNull();

      // Un fallo nuevo es el primero: se ofrece otra vez, sin arrastrar lo de antes.
      await escribir(casilla(X2), '62');
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
      await asentar(fixture);
      expect(volverAGuardar()).not.toBeNull();
      expect(estadoDelReintento()).toBe('');
    });

    it('«Volver a guardar» está dentro del formulario y no lo envía', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });
      await escribir(casilla(X1), '31');
      http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).error(new ProgressEvent('error'));
      await asentar(fixture);
      const formulario = raiz().querySelector('form')!;
      let enviado = 0;
      formulario.addEventListener('submit', () => (enviado += 1));

      const boton = volverAGuardar()!;
      expect(formulario.contains(boton)).toBe(true);
      boton.click();
      await asentar(fixture);

      // Un botón de envío dispararía también el envío implícito al pulsar Intro en cualquier casilla.
      expect(enviado).toBe(0);
      http
        .expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL))
        .flush(calibracion({ parametros: [TEMPERATURA, humedadCon(31)] }));
      await asentar(fixture);
    });
  });

  describe('el patrón una vez por punto (maqueta del termohigrómetro aprobada el 2026-12-16)', () => {
    const [r1, r2] = REPETIBILIDAD_DE_TEMPERATURA;
    const conRepetibilidad = (
      puntos: PuntoDeCalibracion[],
      cambios: Partial<ParametroDeCalibracion> = {},
      repeticiones = 3,
    ): ParametroDeCalibracion => ({
      ...TEMPERATURA,
      ...cambios,
      pruebas: [TEMPERATURA.pruebas![0], { ...TEMPERATURA.pruebas![1], repeticiones, puntos }],
    });
    const repetibilidad = () => raiz().querySelector<HTMLElement>('[data-prueba="REPETIBILIDAD"]')!;
    const cuadro = (nombre: string) =>
      raiz().querySelector<HTMLElement>(`[data-cuadro="${nombre}"]`)!;
    const tomas = (nombre: string) => cuadro(nombre).querySelector('[data-tomas]')!;
    const contador = () => repetibilidad().querySelector('[data-contador]')!.textContent!.trim();
    const enCuadro = (nombre: string, atributo: string) =>
      cuadro(nombre).querySelector(`[${atributo}]`)!.textContent!.trim();
    const patron = (punto: string) =>
      casilla(`Lectura del patrón en el punto ${punto} de Temperatura`);
    const equipo = (toma: number, punto: string) =>
      casilla(`Equipo, toma ${toma} del punto ${punto} de Temperatura`);

    /** Escribe sin salir de la casilla: no se guarda todavía. */
    async function teclear(control: HTMLInputElement, valor: string): Promise<void> {
      control.value = valor;
      control.dispatchEvent(new Event('input'));
      await asentar(fixture);
    }

    function pegarEn(control: HTMLInputElement, texto: string): Event {
      const pegado = new Event('paste', { bubbles: true, cancelable: true });
      Object.defineProperty(pegado, 'clipboardData', { value: { getData: () => texto } });
      control.dispatchEvent(pegado);

      return pegado;
    }

    async function loQueSeManda() {
      const peticion = http.expectOne({
        method: 'PATCH',
        url: urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL),
      });
      const puntos = peticion.request.body.puntos as { idPunto: string }[];
      peticion.flush(calibracion());
      await asentar(fixture);

      return (id: string) => puntos.find((punto) => punto.idPunto === id);
    }

    it('un cuadro por punto con el patrón arriba, una casilla del equipo por toma, y el foco un punto entero', async () => {
      await montar(TEMPERATURA);

      const tablas = [...repetibilidad().querySelectorAll('table')];
      expect(tablas.map((tabla) => tabla.getAttribute('aria-label'))).toEqual([
        'Punto R1 de Temperatura',
        'Punto R2 de Temperatura',
      ]);
      expect(
        [...tablas[0].querySelectorAll('thead th')].map((th) => th.textContent!.trim()),
      ).toEqual(['Toma', 'Equipo']);
      expect(repetibilidad().textContent).toContain('Repetibilidad · 2 puntos, 3 tomas por punto');
      expect(cuadro('R1').querySelector('label')!.textContent).toContain('Lectura del patrón');
      // El orden del foco es el del DOM: el patrón, sus tomas, y luego el punto siguiente.
      expect(
        [...repetibilidad().querySelectorAll('input')]
          .slice(0, 6)
          .map((c) => c.getAttribute('aria-label')),
      ).toEqual([
        'Lectura del patrón en el punto R1 de Temperatura',
        'Equipo, toma 1 del punto R1 de Temperatura',
        'Equipo, toma 2 del punto R1 de Temperatura',
        'Equipo, toma 3 del punto R1 de Temperatura',
        'Lectura del patrón en el punto R2 de Temperatura',
        'Equipo, toma 1 del punto R2 de Temperatura',
      ]);
      expect(patron('R2').value).toBe('21,0');
      expect(equipo(2, 'R1').value).toBe('19,1');
      expect(cuadro('R1').querySelectorAll('[data-lectura-patron]')).toHaveLength(1);
      expect([...repetibilidad().querySelectorAll('input')].every((c) => !c.disabled)).toBe(true);
    });

    it('el avance cuenta las lecturas del equipo: «✓ 3 de 3» en negrita, y el patrón no cuenta', async () => {
      await montar(TEMPERATURA);

      expect(tomas('R1').textContent!.replace(/\s+/g, ' ').trim()).toBe('✓ 3 de 3');
      expect(tomas('R1').classList).toContain('font-bold');
      expect(tomas('R2').textContent!.trim()).toBe('2 de 3');
      expect(tomas('R2').classList).not.toContain('font-bold');
      expect(contador()).toBe('5 de 6 tomas');

      await teclear(patron('R2'), '');
      expect(tomas('R2').textContent!.trim()).toBe('2 de 3');

      await teclear(equipo(3, 'R2'), '22,1');
      expect(tomas('R2').textContent!.replace(/\s+/g, ' ').trim()).toBe('✓ 3 de 3');
      expect(contador()).toBe('6 de 6 tomas');
    });

    it('debajo, lo que imprime el servidor: la media del equipo, E, s, U y el resultado', async () => {
      await montar(TEMPERATURA);

      const filas = [...cuadro('R1').querySelectorAll('tbody th')].map((th) =>
        th.textContent!.trim(),
      );
      expect(filas.slice(-5)).toEqual([
        'Media del equipo',
        'Error (E)',
        'Desviación (s)',
        'U (k = 2)',
        'Resultado',
      ]);
      // Los rótulos de los números toman dos de las tres columnas: en la de «Toma» sola se partían en dos
      // líneas. «Resultado» es corto y cede el ancho a su texto, que llega a «Faltan 10 tomas».
      const anchos = [...cuadro('R1').querySelectorAll<HTMLTableRowElement>('table tr')].map(
        (fila) => [...fila.cells].map((celda) => celda.colSpan),
      );
      expect(anchos.slice(-5, -1)).toEqual(Array(4).fill([2, 1]));
      expect(anchos.slice(0, -5)).toEqual(Array(anchos.length - 5).fill([1, 2]));
      expect(anchos.at(-1)).toEqual([1, 2]);
      expect(enCuadro('R1', 'data-media')).toBe('19,03');
      expect(enCuadro('R1', 'data-error')).toBe('+2,83');
      expect(enCuadro('R1', 'data-desviacion')).toBe('0,058');
      expect(enCuadro('R1', 'data-u')).toBe('±0,30');
      expect(enCuadro('R1', 'data-resultado')).toBe('Conforme *');
      // Hasta que el punto esté completo, «—», y por qué no hay resultado.
      expect(enCuadro('R2', 'data-error')).toBe('—');
      expect(enCuadro('R2', 'data-resultado')).toBe('Falta 1 toma');
    });

    it('sin el patrón el resultado dice «Falta el patrón», también con todas las tomas; sin nada, «Sin empezar»', async () => {
      const sinPatron = {
        ...r1,
        lecturaPatron: undefined,
        referencia: undefined,
        resultado: undefined,
      };
      const aMedias = { ...r2, lecturaPatron: undefined, referencia: undefined };
      const vacio: PuntoDeCalibracion = {
        ...r2,
        id: 'pt-r3',
        orden: 3,
        lecturaPatron: undefined,
        referencia: undefined,
        lecturas: [],
      };
      await montar(conRepetibilidad([sinPatron, aMedias, vacio]));

      expect(enCuadro('R1', 'data-resultado')).toBe('Falta el patrón');
      expect(enCuadro('R2', 'data-resultado')).toBe('Falta el patrón');
      expect(enCuadro('R3', 'data-resultado')).toBe('Sin empezar');
      // El avance sigue siendo de las tomas del equipo.
      expect(tomas('R1').textContent!.replace(/\s+/g, ' ').trim()).toBe('✓ 3 de 3');
    });

    it('manda la lectura del patrón una vez por punto con sus lecturas, también con huecos, y nunca una por toma', async () => {
      await montar(TEMPERATURA);

      // R1: sin la toma 2, un hueco en medio. R2: el patrón cambiado.
      await teclear(equipo(2, 'R1'), '');
      await teclear(patron('R2'), '21,2');
      await escribir(patron('R2'), '21,2');
      const punto = await loQueSeManda();

      expect(punto('pt-r1')).toEqual({
        idPunto: 'pt-r1',
        lecturaPatron: 16.2,
        lecturas: [
          { secuencia: 1, valor: 19 },
          { secuencia: 3, valor: 19 },
        ],
      });
      expect(punto('pt-r2')).toEqual({
        idPunto: 'pt-r2',
        lecturaPatron: 21.2,
        lecturas: [
          { secuencia: 1, valor: 22.1 },
          { secuencia: 2, valor: 22 },
        ],
      });
    });

    it('solo el patrón también se guarda, con su signo si es negativo; y solo las lecturas, sin el patrón', async () => {
      await montar(
        conRepetibilidad([
          { ...r1, lecturaPatron: undefined, referencia: undefined, resultado: undefined },
          { ...r2, lecturaPatron: undefined, referencia: undefined, lecturas: [] },
        ]),
      );

      await escribir(patron('R2'), '−20,3');
      const punto = await loQueSeManda();

      expect(punto('pt-r2')).toEqual({ idPunto: 'pt-r2', lecturaPatron: -20.3 });
      expect(punto('pt-r1')).toEqual({
        idPunto: 'pt-r1',
        lecturas: [
          { secuencia: 1, valor: 19 },
          { secuencia: 2, valor: 19.1 },
          { secuencia: 3, valor: 19 },
        ],
      });
    });

    it('lo pegado con más columnas solo usa la primera, y nunca escribe en el patrón', async () => {
      await montar(TEMPERATURA);

      // Dos columnas desde una hoja de cálculo —el patrón y el equipo—: la del patrón no va a ninguna parte.
      const pegado = pegarEn(equipo(1, 'R2'), '22,4\t21,0\n22,5\t21,1\n22,6\t21,2\n');
      await asentar(fixture);

      expect(pegado.defaultPrevented).toBe(true);
      const punto = await loQueSeManda();
      expect(punto('pt-r2')).toEqual({
        idPunto: 'pt-r2',
        lecturaPatron: 21,
        lecturas: [
          { secuencia: 1, valor: 22.4 },
          { secuencia: 2, valor: 22.5 },
          { secuencia: 3, valor: 22.6 },
        ],
      });
      expect(patron('R2').value).toBe('21,0');
    });

    it('una sola fila con varias columnas tampoco se pega entera en la casilla: solo su primera celda', async () => {
      await montar(TEMPERATURA);

      const pegado = pegarEn(equipo(3, 'R2'), '22,2\t21,0');
      await asentar(fixture);

      expect(pegado.defaultPrevented).toBe(true);
      const punto = await loQueSeManda();
      expect(punto('pt-r2')).toEqual({
        idPunto: 'pt-r2',
        lecturaPatron: 21,
        lecturas: [
          { secuencia: 1, valor: 22.1 },
          { secuencia: 2, valor: 22 },
          { secuencia: 3, valor: 22.2 },
        ],
      });
    });

    it('un renglón vacío en medio deja su toma como estaba: no corre las de debajo', async () => {
      await montar(TEMPERATURA);

      pegarEn(equipo(1, 'R2'), '22,4\r\n\r\n22,6\r\n');
      await asentar(fixture);

      const punto = await loQueSeManda();
      expect(punto('pt-r2')).toEqual({
        idPunto: 'pt-r2',
        lecturaPatron: 21,
        lecturas: [
          { secuencia: 1, valor: 22.4 },
          { secuencia: 2, valor: 22 },
          { secuencia: 3, valor: 22.6 },
        ],
      });
    });

    it('pegar en la casilla del patrón es un pegado normal', async () => {
      await montar(TEMPERATURA);

      const pegado = pegarEn(patron('R2'), '20,8\n20,9\n21,0');
      await asentar(fixture);

      expect(pegado.defaultPrevented).toBe(false);
      http.expectNone(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL));
      expect([1, 2, 3].map((toma) => equipo(toma, 'R2').value)).toEqual(['22,1', '22,0', '']);
    });

    it('un solo valor, con el salto del final, se pega como siempre', async () => {
      await montar(TEMPERATURA);

      const pegado = pegarEn(equipo(3, 'R2'), '22,6\r\n');
      await asentar(fixture);

      expect(pegado.defaultPrevented).toBe(false);
      http.expectNone(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL));
    });

    describe('el pegado de la tabla sencilla, con la misma regla', () => {
      const nominales = () =>
        conRepetibilidad([
          { ...r1, valor: 18, referencia: 18, lecturaPatron: undefined },
          { ...r2, valor: 21, referencia: 21, lecturaPatron: undefined },
        ]);
      const lectura = (n: number, punto: string) =>
        casilla(`Lectura ${n} del punto ${punto} de Temperatura`);

      it('en la tabla sencilla, un renglón vacío en medio deja su lectura como estaba', async () => {
        await montar(nominales());

        const pegado = pegarEn(lectura(1, 'R2'), '22,4\r\n\r\n22,6\r\n');
        await asentar(fixture);

        expect(pegado.defaultPrevented).toBe(true);
        const punto = await loQueSeManda();
        expect(punto('pt-r2')).toEqual({
          idPunto: 'pt-r2',
          lecturas: [
            { secuencia: 1, valor: 22.4 },
            { secuencia: 2, valor: 22 },
            { secuencia: 3, valor: 22.6 },
          ],
        });
      });

      it('en la tabla sencilla, pegar desde la segunda lectura llena desde ella, no desde la primera', async () => {
        await montar(nominales());

        pegarEn(lectura(2, 'R2'), '22,4\n22,5\n');
        await asentar(fixture);

        const punto = await loQueSeManda();
        expect(punto('pt-r2')).toEqual({
          idPunto: 'pt-r2',
          lecturas: [
            { secuencia: 1, valor: 22.1 },
            { secuencia: 2, valor: 22.4 },
            { secuencia: 3, valor: 22.5 },
          ],
        });
      });

      it('en la tabla sencilla, un solo valor se pega como siempre: no se intercepta', async () => {
        await montar(nominales());

        const pegado = pegarEn(lectura(3, 'R2'), '22,6');
        await asentar(fixture);

        expect(pegado.defaultPrevented).toBe(false);
        http.expectNone(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL));
      });

      it('una toma que falta en medio se queda vacía: cada lectura va a la casilla de su número', async () => {
        await montar(
          conRepetibilidad([
            { ...r1, valor: 18, referencia: 18, lecturaPatron: undefined },
            {
              ...r2,
              valor: 21,
              referencia: 21,
              lecturaPatron: undefined,
              lecturas: [
                { secuencia: 1, valor: 22.1 },
                { secuencia: 3, valor: 22.3 },
              ],
            },
          ]),
        );

        expect(lectura(1, 'R2').value).toBe('22,1');
        expect(lectura(2, 'R2').value).toBe('');
        expect(lectura(3, 'R2').value).toBe('22,3');
      });

      it('si la calibración pasa a pedir menos lecturas, al volver a enviar no viaja la que sobra', async () => {
        await montar(nominales());
        fixture.componentRef.setInput(
          'parametro',
          conRepetibilidad(
            [
              { ...r1, valor: 18, referencia: 18, lecturaPatron: undefined, resultado: undefined },
              { ...r2, valor: 21, referencia: 21, lecturaPatron: undefined },
            ],
            { obsoleto: true },
            2,
          ),
        );
        await asentar(fixture);
        expect(
          raiz().querySelector('input[aria-label="Lectura 3 del punto R1 de Temperatura"]'),
        ).toBeNull();

        raiz().querySelector<HTMLButtonElement>('[data-volver-a-enviar]')!.click();
        await asentar(fixture);

        // El servidor respondería 400 a una secuencia mayor que las lecturas que pide la prueba.
        const punto = await loQueSeManda();
        expect(punto('pt-r1')).toEqual({
          idPunto: 'pt-r1',
          lecturas: [
            { secuencia: 1, valor: 19 },
            { secuencia: 2, valor: 19.1 },
          ],
        });
      });

      it('en la tabla sencilla, una fila pegada con tabuladores sigue llenando hacia abajo', async () => {
        await montar(nominales());

        pegarEn(lectura(1, 'R2'), '22,4\t22,5\t22,6\n');
        await asentar(fixture);

        const punto = await loQueSeManda();
        expect(punto('pt-r2')).toEqual({
          idPunto: 'pt-r2',
          lecturas: [
            { secuencia: 1, valor: 22.4 },
            { secuencia: 2, valor: 22.5 },
            { secuencia: 3, valor: 22.6 },
          ],
        });
      });
    });

    it('con un punto nominal en la misma prueba, su cuadro no lleva la casilla del patrón y dice «nominal 20,0»', async () => {
      const nominal: PuntoDeCalibracion = {
        ...r2,
        valor: 20,
        referencia: 20,
        lecturaPatron: undefined,
        lecturas: [{ secuencia: 1, valor: 20.4 }],
      };
      await montar(conRepetibilidad([r1, nominal]));

      expect(cuadro('R2').textContent).toContain('nominal 20,0');
      expect(cuadro('R2').querySelector('[data-lectura-patron]')).toBeNull();
      expect(cuadro('R2').querySelectorAll('input')).toHaveLength(3);
      expect(tomas('R2').textContent!.trim()).toBe('1 de 3');
      expect(enCuadro('R2', 'data-resultado')).toBe('Faltan 2 tomas');
      expect(repetibilidad().textContent).toContain(
        'Un punto con valor nominal se compara contra él.',
      );

      await escribir(equipo(2, 'R2'), '20,5');
      const punto = await loQueSeManda();
      // Un punto nominal no lleva lectura del patrón: el servidor respondería 400.
      expect(punto('pt-r2')).toEqual({
        idPunto: 'pt-r2',
        lecturas: [
          { secuencia: 1, valor: 20.4 },
          { secuencia: 2, valor: 20.5 },
        ],
      });
    });

    it('sin puntos libres, la tabla de siempre: un punto por columna y sin cuadros', async () => {
      await montar(
        conRepetibilidad([
          { ...r1, valor: 18, referencia: 18, lecturaPatron: undefined },
          { ...r2, valor: 21, referencia: 21, lecturaPatron: undefined },
        ]),
      );

      expect(raiz().querySelectorAll('[data-cuadro]')).toHaveLength(0);
      expect(repetibilidad().querySelectorAll('[data-lectura-patron]')).toHaveLength(0);
      expect(repetibilidad().textContent).toContain('Repetibilidad · tres lecturas por punto');
      expect(casilla('Lectura 1 del punto R1 de Temperatura').value).toBe('19,0');
      expect(contador()).toBe('5 de 6 lecturas');
    });

    it('obsoleto, cada cuadro está por volver a enviar, y se vuelve a enviar con el patrón de cada punto', async () => {
      await montar(conRepetibilidad([{ ...r1, resultado: undefined }, r2], { obsoleto: true }));

      expect(enCuadro('R1', 'data-resultado')).toBe('Por volver a enviar');
      raiz().querySelector<HTMLButtonElement>('[data-volver-a-enviar]')!.click();
      await asentar(fixture);

      const punto = await loQueSeManda();
      expect(punto('pt-r1')).toEqual({
        idPunto: 'pt-r1',
        lecturaPatron: 16.2,
        lecturas: [
          { secuencia: 1, valor: 19 },
          { secuencia: 2, valor: 19.1 },
          { secuencia: 3, valor: 19 },
        ],
      });
    });

    it('un patrón mal escrito se marca, se lista por su nombre y no se manda', async () => {
      await montar(TEMPERATURA);
      const mala = patron('R2');

      await escribir(mala, '21,,1');

      http.expectNone(urlParametro(ID_REPORTE, ID_TEMPERATURA_CAL));
      expect(mala.getAttribute('aria-invalid')).toBe('true');
      expect(raiz().querySelector('[data-mal-escritas]')?.textContent).toContain(
        'Lectura del patrón en el punto R2 de Temperatura: Escriba un número, con coma decimal: 19,7',
      );
    });

    it('cerrado, los cuadros se leen en casillas que no se escriben, y rehacerse usa los mismos controles', async () => {
      await montar(TEMPERATURA, { editable: false });
      const bloque = fixture.componentInstance;
      const antes = [bloque['patronDe']('pt-r2'), bloque['lecturaDe']('pt-r2', 2)];

      fixture.componentRef.setInput(
        'parametro',
        conRepetibilidad([
          r1,
          {
            ...r2,
            lecturaPatron: 21.2,
            lecturas: [...r2.lecturas!, { secuencia: 3, valor: 22.2 }],
          },
        ]),
      );
      await asentar(fixture);

      expect(bloque['patronDe']('pt-r2')).toBe(antes[0]);
      expect(bloque['lecturaDe']('pt-r2', 2)).toBe(antes[1]);
      expect(patron('R2').value).toBe('21,2');
      expect(raiz().querySelectorAll('[data-cuadro]')).toHaveLength(2);
      expect([...repetibilidad().querySelectorAll('input')].every((c) => c.disabled)).toBe(true);
      expect(tomas('R2').textContent!.replace(/\s+/g, ' ').trim()).toBe('✓ 3 de 3');
    });

    it('con diez tomas, «7 de 10» hasta tenerlas todas', async () => {
      const diez = (n: number) =>
        Array.from({ length: n }, (_, i) => ({ secuencia: i + 1, valor: 18 + i / 10 }));
      await montar(conRepetibilidad([{ ...r2, lecturas: diez(7), resultado: undefined }], {}, 10));

      expect(cuadro('R1').querySelectorAll('tbody tr')).toHaveLength(10 + 5);
      expect(tomas('R1').textContent!.trim()).toBe('7 de 10');
      expect(contador()).toBe('7 de 10 tomas');
      expect(enCuadro('R1', 'data-resultado')).toBe('Faltan 3 tomas');
    });

    it('lo tecleado que no es un número no cuenta como toma escrita', async () => {
      await montar(conRepetibilidad([{ ...r2, resultado: undefined }]));
      expect(tomas('R1').textContent!.trim()).toBe('2 de 3');

      const tercera = casilla('Equipo, toma 3 del punto R1 de Temperatura');
      tercera.value = 'abc';
      tercera.dispatchEvent(new Event('input'));
      await asentar(fixture);

      expect(tomas('R1').textContent!.trim()).toBe('2 de 3');
    });

    it('terminada y conforme, se pliega en una línea que cuenta tomas, no lecturas', async () => {
      await montar(conRepetibilidad([r1]));

      expect(
        raiz().querySelector('[data-terminadas]')?.textContent?.replace(/\s+/g, ' '),
      ).toContain('✓ Repetibilidad · 3 de 3 tomas');
    });

    it('un cuadro de un punto libre no dice «nominal»: su referencia es la lectura del patrón', async () => {
      // Con un EMP distinto en cada punto, cada cuadro dice el suyo: ahí cabría el «nominal».
      await montar(conRepetibilidad([r1, { ...r2, emp: 2 }]));

      expect(cuadro('R2').textContent).toContain('±2');
      expect(cuadro('R1').textContent).not.toContain('nominal');
      expect(cuadro('R2').textContent).not.toContain('nominal');
    });

    it('con un solo punto, el título lo dice en singular', async () => {
      await montar(conRepetibilidad([r2]));

      expect(repetibilidad().textContent).toContain('Repetibilidad · 1 punto, 3 tomas por punto');
    });

    it('con la lectura del patrón y ninguna toma todavía no es «Sin empezar»: faltan las tomas', async () => {
      await montar(conRepetibilidad([{ ...r2, lecturas: [], resultado: undefined }]));

      expect(enCuadro('R1', 'data-resultado')).toBe('Faltan 3 tomas');
    });
  });

  it('con el mismo EMP en todos los puntos, la cabecera lo dice una vez', async () => {
    await montar(TEMPERATURA);

    expect(raiz().querySelector('[data-emp]')?.textContent?.trim()).toBe(
      'EMP ±3 °C en todos los puntos',
    );
  });

  it('el patrón usado se dice con su certificado, su vencimiento y su U', async () => {
    await montar(TEMPERATURA);

    expect(texto()).toContain('Cert. CC 485407 · vence 10 nov 2099 · U 0,3 °C (k = 2)');
  });

  it('un patrón copiado en otra unidad lo dice: hay que elegirlo otra vez', async () => {
    await montar({ ...TEMPERATURA, patrones: [{ ...TEMPERATURA.patrones![0], otraUnidad: true }] });

    expect(raiz().querySelector('[data-patron]')?.textContent).toContain(
      'Se copió en otra unidad: hay que elegirlo otra vez',
    );
  });

  it('el factor k del patrón es el suyo, no siempre 2', async () => {
    await montar({
      ...TEMPERATURA,
      patrones: [{ ...TEMPERATURA.patrones![0], factorCobertura: 2.5 }],
    });

    expect(texto()).toContain('U 0,3 °C (k = 2,5)');
  });

  it('tras guardar, un aviso nuevo sustituye al «Guardado.»', async () => {
    await montar({ ...HUMEDAD, resolucion: 1 });
    await escribir(casilla('Lectura del equipo en el punto X1 de Humedad relativa'), '31');
    const [x1, x2] = HUMEDAD.pruebas![0].puntos!;
    http.expectOne(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL)).flush(
      calibracion({
        parametros: [
          TEMPERATURA,
          {
            ...HUMEDAD,
            resolucion: 1,
            pruebas: [
              {
                ...HUMEDAD.pruebas![0],
                puntos: [{ ...x1, lecturas: [{ secuencia: 1, valor: 31 }] }, x2],
              },
            ],
          },
        ],
      }),
    );
    await asentar(fixture);
    expect(texto()).toContain('Guardado.');

    await escribir(
      raiz().querySelector<HTMLInputElement>(`#parametro-${ID_HUMEDAD_CAL}-resolucion`)!,
      '',
    );

    http.expectNone(urlParametro(ID_REPORTE, ID_HUMEDAD_CAL));
    expect(raiz().querySelector('[data-aviso]')?.textContent?.trim()).toBe(
      'Para guardar las lecturas hace falta la resolución del equipo.',
    );
    expect(texto()).not.toContain('Guardado.');
  });

  it('cerrado y obsoleto, no se ofrece «Volver a enviar»', async () => {
    await montar({ ...HUMEDAD, resolucion: 1, obsoleto: true }, { editable: false });

    expect(raiz().querySelector('[data-volver-a-enviar]')).toBeNull();
  });

  it('con la resolución también en cero, la cabecera del EMP lo dice', async () => {
    await montar({ ...TEMPERATURA, resolucionEnCero: true });

    expect(raiz().querySelector('[data-emp]')?.textContent?.trim()).toBe(
      'EMP ±3 °C en todos los puntos · resolución también en cero',
    );
  });

  it('con un EMP único no hay columna de EMP, y la exactitud dice «una lectura por punto»', async () => {
    await montar(TEMPERATURA);
    const exactitud = raiz().querySelector<HTMLElement>('[data-prueba="EXACTITUD"]')!;

    expect(exactitud.textContent).toContain('Exactitud · una lectura por punto');
    expect([...exactitud.querySelectorAll('th')].map((th) => th.textContent?.trim())).not.toContain(
      'EMP',
    );
  });

  it('plegado, la descripción junta las pruebas con «y»', async () => {
    await montar(TEMPERATURA, { desplegado: false });

    expect(texto()).toContain('Exactitud en 3 puntos y repetibilidad en 2 puntos × 3.');
  });

  describe('qué dice el resultado de un punto que el servidor aún no juzgó', () => {
    const resultadoDe = (punto: string) =>
      fila(punto).querySelector('[data-resultado]')?.textContent?.trim();

    it('con una lectura por punto y sin tomarla, «Falta»', async () => {
      await montar({ ...HUMEDAD, resolucion: 1 });

      expect(resultadoDe('X1')).toBe('Falta');
    });

    it('con la lectura y sin la resolución del equipo, «Falta la resolución»', async () => {
      const [x1, x2] = HUMEDAD.pruebas![0].puntos!;
      await montar({
        ...HUMEDAD,
        resolucion: undefined,
        resolucionAnterior: undefined,
        pruebas: [
          {
            ...HUMEDAD.pruebas![0],
            puntos: [{ ...x1, lecturas: [{ secuencia: 1, valor: 31 }] }, x2],
          },
        ],
      });

      expect(resultadoDe('X1')).toBe('Falta la resolución');
    });

    it('en un punto libre con su lectura y sin la del patrón, «Falta el patrón»', async () => {
      const exactitud = TEMPERATURA.pruebas![0];
      const [x1, x2, x3] = exactitud.puntos!;
      await montar({
        ...TEMPERATURA,
        pruebas: [
          { ...exactitud, puntos: [x1, x2, { ...x3, lecturas: [{ secuencia: 1, valor: 20 }] }] },
          TEMPERATURA.pruebas![1],
        ],
      });

      expect(resultadoDe('X3')).toBe('Falta el patrón');
    });
  });

  afterEach(() => http.verify());
});

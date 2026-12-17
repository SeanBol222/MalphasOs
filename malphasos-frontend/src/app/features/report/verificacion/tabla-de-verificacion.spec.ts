import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar } from '../../../../testing/pantalla';
import { EQUIPOS, ID_EQUIPO } from '../../../../testing/ordenes';
import {
  EQUIPOS as EQUIPOS_DE_CATALOGO,
  ID_CELSIUS,
  ID_TEMPERATURA,
  ID_TIPO,
  ID_PATRON,
  ID_VERIFICACION,
  MODELOS,
  TIPOS,
  URL_EQUIPOS as URL_EQUIPOS_DE_CATALOGO,
  URL_MODELOS,
  URL_PATRONES,
  PATRONES,
  URL_TIPOS,
} from '../../../../testing/catalogo';
import { ID_REPORTE, URL_REPORTES, urlVerificacion } from '../../../../testing/reportes';
import { LecturaDeVerificacion, PatronesDeVerificacion } from '../../../core/api/tipos';
import { TablaDeVerificacion } from './tabla-de-verificacion';

const URL_EQUIPOS_DE_CLIENTE = 'http://localhost:8081/v1/api/client-equipments';

/** Con qué patrones se mide cada verificación del tipo de ejemplo, según el catálogo (V60). */
const URL_PATRONES_DEL_TIPO = `${URL_TIPOS}/${ID_TIPO}/reference-standards`;

/** Lo que el catálogo dice por defecto: toda verificación del tipo admite todos los patrones. */
const todosAdmitidos = (tipos: readonly object[]): PatronesDeVerificacion[] =>
  ((tipos[0] as { verificaciones?: { id?: string }[] })?.verificaciones ?? []).map((v) => ({
    idVerificacion: v.id,
    patrones: PATRONES.map((p) => p.id),
  }));

/** El punto que la verificacion del tipo de ejemplo declara: 100 mmHg, con su lectura. */
const ID_PUNTO = 'pv1';

/**
 * El tipo de ejemplo verificado en estos valores, en este orden: los puntos se llaman pv1, pv2… por
 * su posición. Desde el 2026-12-14 un valor puede repetirse y en cada punto se toma una lectura.
 */
const conPuntos = (...valores: number[]) => [
  {
    ...TIPOS[0],
    verificaciones: [
      {
        ...TIPOS[0].verificaciones[0],
        puntos: valores.map((valor, i) => ({ id: `pv${i + 1}`, valor })),
      },
    ],
  },
];

/** La misma verificacion con patron y equipo variables: sin cantidad y sin puntos. */
const VARIABLE = {
  id: ID_VERIFICACION,
  magnitudId: 'mag-presion',
  magnitud: 'Presión',
  unidadId: 'uni-mmhg',
  unidad: 'mmHg',
  unidadNombre: 'milímetro de mercurio',
  modalidad: 'PATRON_EQUIPO_VARIABLE',
  puntos: [],
};

/** Una segunda verificacion, de temperatura: es lo que hace de un tipo un termohigrometro. */
const ID_VERIFICACION_TEMPERATURA = 'ver2';
const DE_TEMPERATURA = {
  id: ID_VERIFICACION_TEMPERATURA,
  magnitudId: ID_TEMPERATURA,
  magnitud: 'Temperatura',
  unidadId: ID_CELSIUS,
  unidad: '°C',
  unidadNombre: 'grado Celsius',
  modalidad: 'EQUIPO_CONSTANTE',
  puntos: [{ id: 'pv-t', valor: 37 }],
};

describe('Tabla de verificación de un reporte', () => {
  let fixture: ComponentFixture<TablaDeVerificacion>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [...proveerApiSimulado(), ...proveerSesionFalsa({ autoridades: ['report.write'] })],
    });
    fixture = TestBed.createComponent(TablaDeVerificacion);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('idReporte', ID_REPORTE);
    fixture.componentRef.setInput('idEquipoCliente', ID_EQUIPO);
    fixture.componentRef.setInput('editable', true);
  });

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';
  const filas = () => [...raiz().querySelectorAll('tbody tr')];
  /**
   * La casilla del patrón o del equipo de la fila i, en el orden en que se ven. Por posición y no por
   * id: desde el 2026-12-14 el id lleva el identificador del punto, porque dos puntos pueden valer lo
   * mismo y no pueden compartirlo.
   */
  const patron = (i: number) =>
    raiz().querySelectorAll<HTMLInputElement>('input[id^="patron-"]')[i]!;
  const equipo = (i: number) =>
    raiz().querySelectorAll<HTMLInputElement>('input[id^="equipo-"]')[i]!;
  /**
   * Lo que dice la columna «Nº» de cada fila, con la palabra que la precede en la tarjeta del
   * teléfono —«Punto» o «Lectura»—, que en una pantalla ancha se oculta con CSS.
   */
  const numeros = () =>
    [...raiz().querySelectorAll('[data-numero]')].map((celda) =>
      (celda.textContent ?? '').replace(/\s+/g, ' ').trim(),
    );
  /** El nombre accesible de una casilla: el texto de la etiqueta que la nombra por su id. */
  const etiquetaDe = (control: HTMLInputElement) =>
    (raiz().querySelector(`label[for="${control.id}"]`)?.textContent ?? '')
      .replace(/\s+/g, ' ')
      .trim();

  /**
   * Responde a los cuatro eslabones de la cadena del catálogo.
   *
   * <p>Cuatro consultas para saber cómo se verifica un equipo: unidad → modelo → equipo del catálogo →
   * tipo. No es un exceso de esta pantalla, es la forma de la cadena — el backend camina la misma.
   */
  async function abrir(
    lecturas: readonly LecturaDeVerificacion[] = [],
    tipos: readonly object[] = TIPOS,
    admitidos: PatronesDeVerificacion[] = todosAdmitidos(tipos),
  ): Promise<void> {
    fixture.componentRef.setInput('lecturas', lecturas);
    fixture.detectChanges();
    await asentar(fixture);

    http.match(URL_EQUIPOS_DE_CLIENTE).forEach((p) => p.flush(EQUIPOS));
    http.match(URL_MODELOS).forEach((p) => p.flush(MODELOS));
    http.match(URL_EQUIPOS_DE_CATALOGO).forEach((p) => p.flush(EQUIPOS_DE_CATALOGO));
    http.match(URL_TIPOS).forEach((p) => p.flush(tipos));
    http.match(URL_PATRONES).forEach((p) => p.flush(PATRONES));
    await asentar(fixture);
    // Con el tipo ya conocido, lo que su catálogo admite en cada verificación.
    http.match(URL_PATRONES_DEL_TIPO).forEach((p) => p.flush(admitidos));
    await asentar(fixture);
  }

  function escribir(control: HTMLInputElement, valor: string): void {
    control.value = valor;
    control.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  /** Sale de la casilla: el change que el navegador manda al confirmarla, y que guarda la tabla. */
  async function confirmar(control: HTMLInputElement): Promise<void> {
    control.dispatchEvent(new Event('change', { bubbles: true }));
    fixture.detectChanges();
    await asentar(fixture);
  }

  const estado = () => raiz().querySelector('[data-estado-guardado]')?.textContent?.trim();

  function pulsar(etiqueta: string): void {
    const boton = [...raiz().querySelectorAll('button')].find((b) =>
      (b.textContent ?? '').includes(etiqueta),
    );

    if (!boton) {
      throw new Error(`No hay ningun boton que diga "${etiqueta}"`);
    }

    boton.click();
    fixture.detectChanges();
  }

  it('la tabla la dicta el tipo: una casilla por punto, una lectura en cada uno', async () => {
    // Ni una más ni una menos. Una lectura en un punto que el tipo no declara la rechaza el servidor:
    // la pantalla no la ofrece.
    await abrir([], conPuntos(50, 100, 150));

    expect(filas()).toHaveLength(3);
    // La unidad va en la cabecera del bloque, una sola vez, no repetida en cada fila.
    expect(texto()).toContain('Presión (mmHg)');
    // Y la cabecera ya no dice cuántas lecturas por punto (2026-12-14): es una.
    expect(texto()).not.toContain('lecturas por punto');
  });

  it('prellena lo que ya se midió', async () => {
    await abrir(
      [
        {
          id: 'd1',
          idVerificacion: ID_VERIFICACION,
          idPuntoVerificacion: 'pv2',
          secuencia: 1,
          valorPatron: 100,
          valorEquipo: 99.4,
          unidad: 'mmHg',
        },
      ],
      conPuntos(50, 100, 150),
    );

    expect(patron(1).value).toBe('100');
    expect(equipo(1).value).toBe('99.4');
    // Las otras dos no tienen lectura del equipo: la tabla no se inventa lo que nadie midió.
    expect(equipo(0).value).toBe('');
    expect(equipo(2).value).toBe('');
  });

  it('con patrón constante, el patrón de cada fila nace con el valor del punto (2026-10-27)', async () => {
    // Lo reportó el usuario: se veía el punto, 100, y la casilla del patrón estaba en blanco. Con
    // patrón constante la pesa patrón ES el punto, y había que copiarlo a mano en cada fila.
    await abrir([], conPuntos(100, 100, 100));

    expect([0, 1, 2].map((i) => patron(i).value)).toEqual(['100', '100', '100']);
    expect([0, 1, 2].map((i) => equipo(i).value)).toEqual(['', '', '']);
    // Rellenarla no es un cambio de quien mide: no se guarda nada por eso.
    http.expectNone(urlVerificacion(ID_REPORTE));
  });

  it('con equipo constante, lo que nace con el valor del punto es el equipo', async () => {
    await abrir([], [{ ...TIPOS[0], verificaciones: [DE_TEMPERATURA] }]);

    expect(equipo(0).value).toBe('37');
    expect(patron(0).value).toBe('');
  });

  it('con patrón y equipo variables no hay punto, y nada nace relleno', async () => {
    await abrir([], [{ ...TIPOS[0], verificaciones: [VARIABLE] }]);

    expect(patron(0).value).toBe('');
    expect(equipo(0).value).toBe('');
  });

  it('se guarda sola al salir de una casilla, sin botón (2026-10-27)', async () => {
    await abrir();

    expect(
      [...raiz().querySelectorAll('button')].some((b) =>
        (b.textContent ?? '').includes('Guardar verificación'),
      ),
    ).toBe(false);

    escribir(equipo(0), '101.2');
    await confirmar(equipo(0));

    http.expectOne(urlVerificacion(ID_REPORTE)).flush({ id: ID_REPORTE, lecturas: [] });
    await asentar(fixture);
    expect(estado()).toBe('Guardado.');
  });

  it('guardar manda la verificacion, el punto y el número de cada lectura, y no la unidad', async () => {
    // La unidad la pone el servidor desde la verificacion. Mandarla permitiría escribir «°C» en una
    // verificacion medida en mmHg, y el reporte saldría impreso con una unidad que nadie midió.
    await abrir();
    escribir(patron(0), '100');
    escribir(equipo(0), '101.2');
    await confirmar(equipo(0));

    const peticion = http.expectOne(urlVerificacion(ID_REPORTE));
    expect(peticion.request.method).toBe('PATCH');
    expect(peticion.request.body.lecturas).toEqual([
      {
        idVerificacion: ID_VERIFICACION,
        idPuntoVerificacion: ID_PUNTO,
        secuencia: 1,
        valorPatron: 100,
        valorEquipo: 101.2,
      },
    ]);
    peticion.flush({ id: ID_REPORTE, lecturas: [] });
    await asentar(fixture);
  });

  it('una casilla a medias no se manda: el servidor exige las dos lecturas', async () => {
    // Con patrón y equipo variables, para que nada nazca relleno.
    await abrir([], [{ ...TIPOS[0], verificaciones: [VARIABLE] }]);
    escribir(patron(0), '100');
    await confirmar(patron(0));

    http.expectNone(urlVerificacion(ID_REPORTE));
    expect(estado()).toBe('Se guardará sola en cuanto una fila tenga las dos lecturas.');
  });

  it('tras guardarse una fila y recargarse la tabla, la siguiente sigue calculando el error', async () => {
    // Lo reportó el usuario el 2026-10-27: al rehacerse la tabla con lo guardado se creaban casillas
    // nuevas, y lo que se escribía en la siguiente fila iba a una que ya no contaba. Error y conformidad
    // se quedaban en «—».
    await abrir(
      [],
      [
        {
          ...TIPOS[0],
          verificaciones: [{ ...conPuntos(100, 150)[0].verificaciones[0], tolerancia: 0.5 }],
        },
      ],
    );
    escribir(equipo(0), '100.2');
    await confirmar(equipo(0));
    http.expectOne(urlVerificacion(ID_REPORTE)).flush({ id: ID_REPORTE, lecturas: [] });
    await asentar(fixture);
    // La ficha recarga el reporte y le pasa a la tabla las lecturas guardadas.
    fixture.componentRef.setInput('lecturas', [
      {
        id: 'd1',
        idVerificacion: ID_VERIFICACION,
        idPuntoVerificacion: ID_PUNTO,
        secuencia: 1,
        valorPatron: 100,
        valorEquipo: 100.2,
        unidad: 'mmHg',
        tolerancia: 0.5,
      },
    ]);
    await asentar(fixture);

    escribir(equipo(1), '151');
    await asentar(fixture);

    const errores = [...raiz().querySelectorAll('[data-error]')].map((e) => e.textContent?.trim());
    const conformes = [...raiz().querySelectorAll('[data-conforme]')].map((e) =>
      e.textContent?.trim(),
    );
    expect(errores.slice(0, 2)).toEqual(['+0,2', '+1']);
    expect(conformes.slice(0, 2)).toEqual(['Sí', 'No']);

    // Y lo escrito llega al guardado.
    await confirmar(equipo(1));
    const segundo = http.expectOne(urlVerificacion(ID_REPORTE));
    expect(segundo.request.body.lecturas).toHaveLength(2);
    segundo.flush({ id: ID_REPORTE, lecturas: [] });
    await asentar(fixture);
  });

  it('si al recargarse hay menos filas, las casillas que sobran se van', async () => {
    // Con patrón y equipo variables las filas son las lecturas tomadas: si se guardaron menos, la
    // tabla encoge, y una casilla de más se mandaría sin fila que la explique.
    const lectura = (secuencia: number) => ({
      id: `d${secuencia}`,
      idVerificacion: ID_VERIFICACION,
      secuencia,
      valorPatron: 1,
      valorEquipo: 1.1,
      unidad: 'mmHg',
    });
    await abrir([lectura(1), lectura(2)], [{ ...TIPOS[0], verificaciones: [VARIABLE] }]);
    expect(filas()).toHaveLength(2);

    fixture.componentRef.setInput('lecturas', [lectura(1)]);
    await asentar(fixture);
    expect(filas()).toHaveLength(1);

    escribir(equipo(0), '1.2');
    await confirmar(equipo(0));
    const peticion = http.expectOne(urlVerificacion(ID_REPORTE));
    expect(peticion.request.body.lecturas).toEqual([
      { idVerificacion: ID_VERIFICACION, secuencia: 1, valorPatron: 1, valorEquipo: 1.2 },
    ]);
    peticion.flush({ id: ID_REPORTE, lecturas: [] });
    await asentar(fixture);
  });

  it('un cambio mientras se guarda otro se manda después, y no a la vez', async () => {
    await abrir([], conPuntos(100, 150));
    escribir(equipo(0), '101');
    await confirmar(equipo(0));
    escribir(equipo(1), '99');
    await confirmar(equipo(1));

    const primero = http.expectOne(urlVerificacion(ID_REPORTE));
    expect(primero.request.body.lecturas).toHaveLength(1);
    primero.flush({ id: ID_REPORTE, lecturas: [] });
    await asentar(fixture);

    const segundo = http.expectOne(urlVerificacion(ID_REPORTE));
    expect(segundo.request.body.lecturas).toHaveLength(2);
    segundo.flush({ id: ID_REPORTE, lecturas: [] });
    await asentar(fixture);
    expect(estado()).toBe('Guardado.');
  });

  it('un tipo que no se verifica no tiene tabla, y lo dice con su nombre', async () => {
    await abrir([], [{ ...TIPOS[0], verificaciones: [], verificable: false }]);

    expect(texto()).toContain('no se les hace verificación metrológica');
    expect(filas()).toHaveLength(0);
  });

  it('con patrón y equipo variables no hay puntos, no se escribe unidad, y se añaden lecturas', async () => {
    await abrir([], [{ ...TIPOS[0], verificaciones: [VARIABLE] }]);

    expect(filas()).toHaveLength(1);
    expect(texto()).toContain('Patrón y equipo variables');
    // Sin puntos no hay cantidad fijada: cuantas tomar lo decide quien mide.
    expect(texto()).not.toContain('lecturas por punto');
    // Y la unidad YA NO SE TECLEA ni en este caso: la declara la verificacion. Era el unico sitio
    // donde venia de fuera, y permitia imprimir una unidad que nadie midio.
    expect(raiz().querySelector('#unidad-0')).toBeNull();
    expect(texto()).toContain('Presión (mmHg)');

    pulsar('Añadir lectura');
    expect(filas()).toHaveLength(2);
  });

  it('un termohigrometro tiene una tabla por magnitud, cada una con su unidad', async () => {
    // Es el caso que forzo el cambio del 2026-10-03: antes habia una tabla y una modalidad para todo
    // el aparato, de modo que esto habia que registrarlo como dos tipos de equipo.
    await abrir([], [{ ...TIPOS[0], verificaciones: [...TIPOS[0].verificaciones, DE_TEMPERATURA] }]);

    expect(texto()).toContain('Presión (mmHg)');
    expect(texto()).toContain('Temperatura (°C)');
    // Un punto de presion y uno de temperatura, con una lectura cada uno.
    expect(filas()).toHaveLength(2);
    expect(raiz().querySelectorAll('table')).toHaveLength(2);
  });

  it('las lecturas de una magnitud no se cuelan en la tabla de la otra', async () => {
    // Con dos verificaciones variables, las dos dejan el punto nulo: sin casar por verificacion, la
    // lectura de presion habria prellenado la casilla de temperatura.
    await abrir(
      [
        {
          id: 'd1',
          idVerificacion: ID_VERIFICACION,
          secuencia: 1,
          valorPatron: 1,
          valorEquipo: 1.1,
          unidad: 'mmHg',
        },
      ],
      [{ ...TIPOS[0], verificaciones: [VARIABLE, { ...DE_TEMPERATURA, modalidad: 'PATRON_EQUIPO_VARIABLE', puntos: [] }] }],
    );

    expect(patron(0).value).toBe('1');
    // La de temperatura sigue vacia: no es la misma medida aunque las dos vayan sin punto.
    expect(patron(1).value).toBe('');
  });

  it('con modalidad variable la lectura viaja sin punto, pero con su verificacion', async () => {
    // La verificacion es obligatoria justamente aqui: sin punto, es lo unico que dice que se midio.
    await abrir([], [{ ...TIPOS[0], verificaciones: [VARIABLE] }]);
    escribir(patron(0), '1');
    escribir(equipo(0), '1.1');
    await confirmar(equipo(0));

    const peticion = http.expectOne(urlVerificacion(ID_REPORTE));
    expect(peticion.request.body.lecturas).toEqual([
      {
        idVerificacion: ID_VERIFICACION,
        idPuntoVerificacion: undefined,
        secuencia: 1,
        valorPatron: 1,
        valorEquipo: 1.1,
      },
    ]);
    peticion.flush({ id: ID_REPORTE, lecturas: [] });
    await asentar(fixture);
  });

  it('un reporte que no se puede editar enseña las lecturas y no deja tocarlas', async () => {
    fixture.componentRef.setInput('editable', false);
    await abrir([
      {
        id: 'd1',
        idVerificacion: ID_VERIFICACION,
        idPuntoVerificacion: ID_PUNTO,
        secuencia: 1,
        valorPatron: 100,
        valorEquipo: 101,
        unidad: 'mmHg',
      },
    ]);

    expect(patron(0).value).toBe('100');
    expect(patron(0).disabled).toBe(true);
    expect(
      [...raiz().querySelectorAll('button')].map((b) => (b.textContent ?? '').trim()),
    ).toEqual([]);
  });

  describe('Una lectura por punto, y los puntos en orden (2026-12-14)', () => {
    it('80, 40, 80 y 140 son cuatro filas, en el orden del tipo y sin reordenar por valor', async () => {
      await abrir([], conPuntos(80, 40, 80, 140));

      expect(filas().map((fila) => fila.querySelector('td')!.textContent!.trim())).toEqual([
        '80',
        '40',
        '80',
        '140',
      ]);
      // Con patrón constante, cada casilla del patrón nace con el valor de su punto.
      expect([0, 1, 2, 3].map((i) => patron(i).value)).toEqual(['80', '40', '80', '140']);
    });

    it('dos puntos con el mismo valor no comparten id y se distinguen por su posición', async () => {
      await abrir([], conPuntos(85, 95, 98, 98));

      const ids = [...raiz().querySelectorAll('tbody input')].map((control) => control.id);
      expect(new Set(ids).size).toBe(8);
      // Cada etiqueta nombra a su casilla y a ninguna otra.
      for (const id of ids) {
        expect(raiz().querySelectorAll(`label[for="${id}"]`)).toHaveLength(1);
      }
      expect(etiquetaDe(equipo(2))).toBe('Valor del equipo de Presión en el punto 3: 98 mmHg');
      expect(etiquetaDe(equipo(3))).toBe('Valor del equipo de Presión en el punto 4: 98 mmHg');
      expect(etiquetaDe(patron(3))).toBe('Valor del patrón de Presión en el punto 4: 98 mmHg');
    });

    it('las filas de dos 98 no comparten clave en el @for: Angular no avisa de claves repetidas', async () => {
      // QA, 2026-12-14. Con el valor como clave del @for, las dos filas 98 chocan: Angular lo avisa
      // (NG0955) y puede reutilizar la fila de un punto para el otro al rehacer la tabla.
      const avisos = vi.spyOn(console, 'warn').mockImplementation(() => undefined);
      try {
        await abrir([], conPuntos(85, 95, 98, 98));

        expect(avisos.mock.calls.flat().map(String).filter((aviso) => aviso.includes('NG0955'))).toEqual([]);
      } finally {
        avisos.mockRestore();
      }
    });

    it('la columna «Nº» dice la posición del punto, para que dos 98 se distingan a la vista', async () => {
      // La lectura de un punto es siempre la 1: con el número de lectura, las cuatro filas dirían 1.
      await abrir([], conPuntos(85, 95, 98, 98));

      expect(numeros()).toEqual(['Punto 1', 'Punto 2', 'Punto 3', 'Punto 4']);
    });

    it('en las tomas la columna «Nº» sigue diciendo el número de la toma', async () => {
      const toma = (secuencia: number) => ({
        id: `d${secuencia}`,
        idVerificacion: ID_VERIFICACION,
        secuencia,
        valorPatron: 1,
        valorEquipo: 1.1,
        unidad: 'mmHg',
      });
      await abrir([toma(1), toma(2)], [{ ...TIPOS[0], verificaciones: [VARIABLE] }]);

      expect(numeros()).toEqual(['Lectura 1', 'Lectura 2']);
      pulsar('Añadir lectura');
      expect(numeros()).toEqual(['Lectura 1', 'Lectura 2', 'Lectura 3']);
    });

    it('cada 98 guarda su lectura en su punto, las dos con el número 1', async () => {
      await abrir([], conPuntos(85, 95, 98, 98));
      escribir(equipo(2), '97.8');
      escribir(equipo(3), '98.1');
      await confirmar(equipo(3));

      const peticion = http.expectOne(urlVerificacion(ID_REPORTE));
      expect(peticion.request.body.lecturas).toEqual([
        {
          idVerificacion: ID_VERIFICACION,
          idPuntoVerificacion: 'pv3',
          secuencia: 1,
          valorPatron: 98,
          valorEquipo: 97.8,
        },
        {
          idVerificacion: ID_VERIFICACION,
          idPuntoVerificacion: 'pv4',
          secuencia: 1,
          valorPatron: 98,
          valorEquipo: 98.1,
        },
      ]);
      peticion.flush({ id: ID_REPORTE, lecturas: [] });
      await asentar(fixture);
    });

    it('un reporte cerrado de antes, con dos lecturas en un punto, las sigue enseñando las dos', async () => {
      fixture.componentRef.setInput('editable', false);
      const medida = (secuencia: number, valorEquipo: number) => ({
        id: `d${secuencia}`,
        idVerificacion: ID_VERIFICACION,
        idPuntoVerificacion: 'pv3',
        secuencia,
        valorPatron: 98,
        valorEquipo,
        unidad: 'mmHg',
      });
      await abrir([medida(1, 97.9), medida(2, 98.2)], conPuntos(85, 95, 98));

      // Tres puntos y una lectura de más en el tercero: cuatro filas, la segunda justo después.
      expect(filas()).toHaveLength(4);
      expect([2, 3].map((i) => equipo(i).value)).toEqual(['97.9', '98.2']);
      // Bajo su punto, con la posición del punto y su número de lectura.
      expect(numeros()).toEqual(['Punto 1', 'Punto 2', 'Punto 3', 'Punto 3 · lectura 2']);
      expect(etiquetaDe(equipo(2))).toBe('Valor del equipo de Presión en el punto 3: 98 mmHg');
      expect(etiquetaDe(equipo(3))).toBe(
        'Valor del equipo de Presión en el punto 3: 98 mmHg, lectura 2',
      );
    });

    it('las lecturas de más de un punto salen por su número, aunque lleguen desordenadas', async () => {
      fixture.componentRef.setInput('editable', false);
      const medida = (secuencia: number, valorEquipo: number) => ({
        id: `d${secuencia}`,
        idVerificacion: ID_VERIFICACION,
        idPuntoVerificacion: 'pv3',
        secuencia,
        valorPatron: 98,
        valorEquipo,
        unidad: 'mmHg',
      });
      await abrir([medida(3, 98.4), medida(1, 97.9), medida(2, 98.2)], conPuntos(85, 95, 98));

      expect(numeros()).toEqual([
        'Punto 1',
        'Punto 2',
        'Punto 3',
        'Punto 3 · lectura 2',
        'Punto 3 · lectura 3',
      ]);
      expect([2, 3, 4].map((i) => equipo(i).value)).toEqual(['97.9', '98.2', '98.4']);
    });

    it('en un borrador, una segunda lectura en un punto ni se pinta ni se envía', async () => {
      // El servidor la rechazaría en cada guardado, y tras V74 ningún borrador la tiene: si llegara
      // una, el punto se queda con su lectura 1 y la tabla se sigue pudiendo guardar.
      const medida = (secuencia: number, valorEquipo: number) => ({
        id: `d${secuencia}`,
        idVerificacion: ID_VERIFICACION,
        idPuntoVerificacion: 'pv3',
        secuencia,
        valorPatron: 98,
        valorEquipo,
        unidad: 'mmHg',
      });
      await abrir([medida(1, 97.9), medida(2, 98.2)], conPuntos(85, 95, 98));

      expect(filas()).toHaveLength(3);
      expect(numeros()).toEqual(['Punto 1', 'Punto 2', 'Punto 3']);
      expect(equipo(2).value).toBe('97.9');

      escribir(equipo(2), '98');
      await confirmar(equipo(2));

      const peticion = http.expectOne(urlVerificacion(ID_REPORTE));
      expect(peticion.request.body.lecturas).toEqual([
        {
          idVerificacion: ID_VERIFICACION,
          idPuntoVerificacion: 'pv3',
          secuencia: 1,
          valorPatron: 98,
          valorEquipo: 98,
        },
      ]);
      peticion.flush({ id: ID_REPORTE, lecturas: [] });
      await asentar(fixture);
    });

    it('sin punto fijo la etiqueta dice el número de la lectura', async () => {
      await abrir([], [{ ...TIPOS[0], verificaciones: [VARIABLE] }]);

      expect(etiquetaDe(patron(0))).toBe('Valor del patrón de Presión sin punto fijo, lectura 1');
    });
  });

  it('si la cadena del catálogo no llega, lo dice sin confundirlo con «no se verifica»', async () => {
    // Son dos cosas distintas: que el tipo no exija verificación, y que no se haya podido averiguar
    // cuál es su tipo. La segunda es un fallo que hay que ver, no una característica del equipo.
    await abrir([], []);

    expect(texto()).toContain('No se pudo averiguar el tipo');
    expect(texto()).not.toContain('no se les hace verificación');
  });

  it('no consulta el tipo dos veces por casilla: las cuatro listas van en caché', async () => {
    await abrir();

    // Cuatro consultas para toda la tabla, no cuatro por fila. Si alguna se pidiera por casilla, esto
    // encontraria peticiones pendientes y el verify() del final fallaria.
    expect(http.match(URL_TIPOS)).toHaveLength(0);
    expect(http.match(URL_MODELOS)).toHaveLength(0);
  });

  describe('Los patrones de cada verificación (V30), el error y la conformidad (2026-10-14)', () => {
    /** El tipo de ejemplo con tolerancia: ±0,5 mmHg. */
    const conTolerancia = (tolerancia: number | undefined) => [
      { ...TIPOS[0], verificaciones: [{ ...TIPOS[0].verificaciones[0], tolerancia }] },
    ];

    /** Un patrón puesto en una verificación, como lo copió el reporte. */
    const usado = (idVerificacion: string, extra: object = {}) => ({
      idVerificacion,
      id: ID_PATRON,
      nombre: 'Juego de pesas clase F1',
      marca: 'Kern',
      serie: 'KF1-2024-118',
      certificado: 'CAL-2026-0412',
      vencimiento: '2099-04-30',
      ...extra,
    });
    const VENCIDO = {
      id: 'pat2',
      nombre: 'Termómetro vencido',
      marca: undefined,
      serie: 'T-9',
      certificado: 'CAL-2010-1',
      vencimiento: '2000-01-31',
    };
    const RUTA_PATRONES = `${URL_REPORTES}/${ID_REPORTE}/verifications/${ID_VERIFICACION}/reference-standards`;

    const desplegable = (idVerificacion = ID_VERIFICACION) =>
      raiz().querySelector<HTMLSelectElement>(`#patron-nuevo-${idVerificacion}`);
    const opciones = (idVerificacion = ID_VERIFICACION) =>
      [...(desplegable(idVerificacion)?.querySelectorAll('option') ?? [])].map((o) =>
        (o.textContent ?? '').trim(),
      );
    const bloque = (idVerificacion = ID_VERIFICACION) =>
      (raiz().querySelector(`[data-patrones="${idVerificacion}"]`)?.textContent ?? '').replace(/\s+/g, ' ');
    const celda = (atributo: string, fila: number) =>
      (filas()[fila].querySelector(`[${atributo}]`)?.textContent ?? '').trim();

    it('ofrece solo los patrones vigentes y sin retirar', async () => {
      await abrir();

      expect(opciones()).toEqual([
        'Elija un patrón vigente',
        'Juego de pesas clase F1 · serie KF1-2024-118',
      ]);
    });

    it('elegir uno lo pone en su verificación al momento, y el desplegable vuelve a empezar', async () => {
      await abrir();

      desplegable()!.value = ID_PATRON;
      desplegable()!.dispatchEvent(new Event('change'));
      await asentar(fixture);

      const peticion = http.expectOne(RUTA_PATRONES);
      expect(peticion.request.method).toBe('POST');
      expect(peticion.request.body).toEqual({ idEquipoPatron: ID_PATRON });
      expect(desplegable()!.value).toBe('');
      peticion.flush({ id: ID_REPORTE, lecturas: [], patrones: [usado(ID_VERIFICACION)] });
      await asentar(fixture);
    });

    it('el que ya está en la verificación no se ofrece otra vez', async () => {
      fixture.componentRef.setInput('patrones', [usado(ID_VERIFICACION)]);
      await abrir();

      expect(opciones()).toEqual(['No quedan patrones vigentes por añadir']);
    });

    it('el puesto se ve con su certificado y su vencimiento, y quitarlo va por su ruta', async () => {
      fixture.componentRef.setInput('patrones', [usado(ID_VERIFICACION)]);
      await abrir();

      expect(bloque()).toContain('Juego de pesas clase F1 · Kern · serie KF1-2024-118');
      expect(bloque()).toContain('certificado CAL-2026-0412 · vence el 30 abr 2099');
      expect(texto()).not.toContain('vencido el reporte no se puede cerrar');

      [...raiz().querySelectorAll('button')]
        .find((b) => b.getAttribute('aria-label') === 'Quitar Juego de pesas clase F1 de Presión')!
        .click();
      await asentar(fixture);

      const peticion = http.expectOne(`${RUTA_PATRONES}/${ID_PATRON}`);
      expect(peticion.request.method).toBe('DELETE');
      peticion.flush(null, { status: 204, statusText: 'No Content' });
      await asentar(fixture);
    });

    it('uno vencido se ve vencido, y avisa de que así no se cierra', async () => {
      fixture.componentRef.setInput('patrones', [usado(ID_VERIFICACION, VENCIDO)]);
      await abrir();

      expect(bloque()).toContain('venció el');
      expect(texto()).toContain(
        'Con el certificado de Termómetro vencido vencido el reporte no se puede cerrar',
      );
    });

    it('con lecturas guardadas y sin patrón avisa de que hace falta uno; sin lecturas, no', async () => {
      const lecturas = [
        {
          id: 'd1',
          idVerificacion: ID_VERIFICACION,
          idPuntoVerificacion: ID_PUNTO,
          secuencia: 1,
          valorPatron: 100,
          valorEquipo: 100.3,
          unidad: 'mmHg',
        },
      ];
      await abrir(lecturas);
      expect(bloque()).toContain('necesitan al menos un patrón');

      fixture.componentRef.setInput('lecturas', []);
      await asentar(fixture);
      expect(bloque()).not.toContain('necesitan al menos un patrón');
    });

    it('cada verificación tiene sus propios patrones', async () => {
      const verificacion = TIPOS[0].verificaciones[0];
      const conDos = [
        {
          ...TIPOS[0],
          verificaciones: [
            verificacion,
            { ...verificacion, id: 'ver2', magnitud: 'Temperatura', unidad: '°C' },
          ],
        },
      ];
      fixture.componentRef.setInput('patrones', [usado('ver2')]);
      await abrir([], conDos);

      // Lo puesto, no lo ofrecido: el desplegable de la primera sí lo ofrece, porque ella no lo tiene.
      const puestosEn = (id: string) =>
        raiz().querySelectorAll(`[data-patrones="${id}"] [data-patron-usado]`).length;
      expect(puestosEn(ID_VERIFICACION)).toBe(0);
      expect(puestosEn('ver2')).toBe(1);
      expect(opciones()).toContain('Juego de pesas clase F1 · serie KF1-2024-118');
      expect(bloque('ver2')).toContain('Patrones de Temperatura');
      expect(bloque('ver2')).toContain('Juego de pesas clase F1');
      expect(opciones('ver2')).toEqual(['No quedan patrones vigentes por añadir']);
    });

    it('ofrece solo los que el catálogo admite para cada verificación, y dice si no admite ninguno', async () => {
      // V60: el servidor rechaza un patrón que el catálogo no declara para esa verificación.
      const verificacion = TIPOS[0].verificaciones[0];
      const conTres = [
        {
          ...TIPOS[0],
          verificaciones: [
            verificacion,
            { ...verificacion, id: 'ver2', magnitud: 'Temperatura', unidad: '°C' },
            { ...verificacion, id: 'ver3', magnitud: 'Humedad', unidad: '%HR' },
          ],
        },
      ];
      await abrir([], conTres, [
        { idVerificacion: ID_VERIFICACION, patrones: [ID_PATRON] },
        { idVerificacion: 'ver2', patrones: [] },
        // Solo el retirado: no se ofrece, pero el catálogo sí declara uno.
        { idVerificacion: 'ver3', patrones: ['pat3'] },
      ]);

      expect(opciones()).toContain('Juego de pesas clase F1 · serie KF1-2024-118');
      expect(opciones('ver2')).toEqual(['No quedan patrones vigentes por añadir']);
      expect(opciones('ver3')).toEqual(['No quedan patrones vigentes por añadir']);

      const avisa = (id: string) =>
        !!raiz().querySelector(`[data-patrones="${id}"] [data-sin-patrones-en-catalogo]`);
      expect(avisa(ID_VERIFICACION)).toBe(false);
      expect(avisa('ver2')).toBe(true);
      expect(bloque('ver2')).toContain('Catálogo › Tipos › «Patrones»');
      expect(avisa('ver3')).toBe(false);
    });

    it('dice el error y si es conforme mientras se escribe, con el borde dentro', async () => {
      // 50,7 − 50,2 en coma flotante es 0,5000000000000071: con una comparacion ingenua el borde
      // saldria «No». El servidor cuenta en decimal y diria «Sí».
      await abrir([], conTolerancia(0.5));
      expect(texto()).toContain('tolerancia ±0,5 mmHg');

      escribir(patron(0), '50.2');
      escribir(equipo(0), '50.7');
      expect(celda('data-error', 0)).toBe('+0,5');
      expect(celda('data-conforme', 0)).toBe('Sí');

      escribir(equipo(0), '50.7001');
      expect(celda('data-conforme', 0)).toBe('No');

      escribir(equipo(0), '49.6');
      expect(celda('data-error', 0)).toBe('-0,6');
      expect(celda('data-conforme', 0)).toBe('No');
    });

    it('sin los dos valores no hay error, y sin tolerancia no se dice si es conforme', async () => {
      await abrir([], conTolerancia(undefined));
      expect(texto()).toContain('sin tolerancia');

      escribir(patron(0), '100');
      expect(celda('data-error', 0)).toBe('—');

      escribir(equipo(0), '140');
      expect(celda('data-error', 0)).toBe('+40');
      expect(celda('data-conforme', 0)).toBe('—');
    });

    it('un reporte cerrado se juzga con la tolerancia guardada en la lectura, no con la de hoy', async () => {
      // El tipo dice ±0,5 hoy, pero la lectura se tomo con ±0,2: con 0,3 de error fue no conforme y lo
      // sigue siendo.
      fixture.componentRef.setInput('editable', false);
      await abrir(
        [
          {
            id: 'd1',
            idVerificacion: ID_VERIFICACION,
            idPuntoVerificacion: ID_PUNTO,
            secuencia: 1,
            valorPatron: 100,
            valorEquipo: 100.3,
            unidad: 'mmHg',
            tolerancia: 0.2,
          },
        ],
        conTolerancia(0.5),
      );

      expect(celda('data-conforme', 0)).toBe('No');
      expect(desplegable()).toBeNull();
      expect(raiz().querySelector('[aria-label^="Quitar"]')).toBeNull();
      expect(texto()).toContain('No se registró contra qué patrón se midió');
    });
  });
});

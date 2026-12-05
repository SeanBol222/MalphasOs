import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar, responderA } from '../../../../testing/pantalla';
import {
  ID_MMHG,
  ID_PRESION,
  ID_TIPO,
  MAGNITUDES,
  TIPOS,
  UNIDADES,
  URL_MAGNITUDES,
  URL_TIPOS,
  URL_UNIDADES_DE,
  buscarConLaLupa,
} from '../../../../testing/catalogo';
import { ESPERA_DEL_BUSCADOR_MS, TAMANO_DE_TANDA, TiposDeEquipo } from './tipos';

describe('Tipos de equipo', () => {
  let fixture: ComponentFixture<TiposDeEquipo>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades: ['equipment.read', 'equipment.write'] }),
        provideRouter([]),
      ],
    });
    fixture = TestBed.createComponent(TiposDeEquipo);
    http = TestBed.inject(HttpTestingController);
  });

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';

  const URL_RESUMEN = `${URL_TIPOS}/overview`;
  const delResumen = (peticion: { url: string }) => peticion.url === URL_RESUMEN;

  /** Una fila del listado como la arma el servidor: el tipo de prueba tiene dos pasos y un modelo. */
  const fila = (tipo: object = TIPOS[0], extra: object = {}) => ({
    tipo,
    modelos: 1,
    pasos: 2,
    primerPaso: 'Limpieza y desinfección',
    ...extra,
  });

  const pagina = (filas: object[] = [fila()], total = filas.length, numero = 0) => ({
    filas,
    total,
    pagina: numero,
    tamano: TAMANO_DE_TANDA,
  });

  /** Una tanda llena de tipos con identificadores propios, desde el número dado. */
  const tanda = (desde: number, cuantos = TAMANO_DE_TANDA) =>
    Array.from({ length: cuantos }, (_, i) =>
      fila({ ...TIPOS[0], id: `t-${desde + i}`, nombre: `Tipo ${desde + i}` }),
    );

  /** Responde la consulta del listado que esté pendiente y devuelve sus parámetros. */
  async function responder(cuerpo: object = pagina()): Promise<Record<string, string>> {
    let peticion: TestRequest | undefined;
    for (let intento = 0; intento < 20 && !peticion; intento += 1) {
      fixture.detectChanges();
      peticion = http.match(delResumen).at(-1);
      if (!peticion) {
        await new Promise((r) => setTimeout(r));
      }
    }
    if (!peticion) {
      throw new Error('La pantalla no pidió el listado');
    }
    const parametros = Object.fromEntries(
      peticion.request.params.keys().map((clave) => [clave, peticion!.request.params.get(clave)!]),
    );
    peticion.flush(cuerpo);
    await asentar(fixture);

    return parametros;
  }

  async function abrir(cuerpo: object = pagina()): Promise<Record<string, string>> {
    fixture.detectChanges();
    return responder(cuerpo);
  }

  /** Lo que una escritura del catálogo vuelve a pedir: el listado cuelga de la clave de los tipos. */
  async function atenderRecargas(): Promise<void> {
    http.match(delResumen).forEach((peticion) => peticion.flush(pagina()));
    await asentar(fixture);
  }

  const celdas = () =>
    [...raiz().querySelectorAll(`[data-tipo="${ID_TIPO}"] td`)].map((td) =>
      td.textContent?.replace(/\s+/g, ' ').trim(),
    );

  function pulsar(etiqueta: string): void {
    const boton = [...raiz().querySelectorAll('button')].find(
      (b) => b.textContent?.trim() === etiqueta,
    )!;
    boton.click();
    fixture.detectChanges();
  }

  describe('retirar pregunta antes (2026-11-20)', () => {
    // Se pidio tras retirar uno por accidente: ninguna pantalla devuelve un tipo retirado.
    it('«Retirar» no retira: pregunta, y «Cancelar» lo deja como estaba', async () => {
      await abrir();
      pulsar('Retirar');
      await asentar(fixture);

      http.expectNone({ method: 'DELETE', url: `${URL_TIPOS}/${ID_TIPO}` });
      // Sin el nombre del tipo: ya esta en la misma fila (2026-11-20, pedido por el usuario).
      expect(texto()).toContain('¿Seguro que quiere retirar?');
      // Mientras pregunta, la fila solo enseña la pregunta: sin Editar, Verificación ni Patrones.
      const acciones = () =>
        [
          ...raiz().querySelectorAll(`[data-tipo="${ID_TIPO}"] td[data-acciones] :is(a, button)`),
        ].map((b) => b.textContent?.trim());
      expect(acciones()).toEqual(['Retirar', 'Cancelar']);

      pulsar('Cancelar');
      expect(texto()).not.toContain('¿Seguro que quiere retirar');
      expect(acciones()).toEqual(['Editar', 'Verificación', 'Patrones', 'Retirar']);
    });

    it('el «Retirar» de la pregunta lo retira, y la pregunta se cierra', async () => {
      await abrir();
      pulsar('Retirar');
      raiz().querySelector<HTMLButtonElement>('[data-confirmar-retiro]')!.click();
      fixture.detectChanges();
      await asentar(fixture);

      http.expectOne({ method: 'DELETE', url: `${URL_TIPOS}/${ID_TIPO}` }).flush(null);
      await asentar(fixture);
      // La recarga trae el tipo otra vez: si la pregunta se va es porque se cerró.
      await atenderRecargas();

      expect(raiz().querySelector(`[data-tipo="${ID_TIPO}"]`)).not.toBeNull();
      expect(texto()).not.toContain('¿Seguro que quiere retirar');
    });
  });

  it('ensena que se le mide y en que unidad, no «la» modalidad', async () => {
    // Un termohigrometro tiene dos modalidades: una sola etiqueta tendria que mentir sobre una.
    await abrir();

    expect(texto()).toContain('Presión (mmHg)');
    expect(texto()).not.toContain('PATRON_CONSTANTE');
  });

  it('declarar las verificaciones usa su ruta propia, y manda la lista entera', async () => {
    // El backend le dio ruta aparte porque decide como se verifica el equipo. Si esto se fuera al
    // PATCH general, el cambio se perderia en silencio: ese cuerpo no admite el campo.
    await abrir();
    pulsar('Verificación');
    // El bloque se crea en este ciclo y su efecto -el que lo abre con lo ya guardado- corre en el
    // siguiente: sin dejar pasar un tic, se leeria el desplegable antes de que nadie lo rellene.
    await asentar(fixture);
    await responderA(fixture, http, URL_MAGNITUDES, MAGNITUDES);

    for (const magnitud of Object.keys(UNIDADES)) {
      for (const peticion of http.match(URL_UNIDADES_DE(magnitud))) {
        peticion.flush(UNIDADES[magnitud]);
      }
    }

    await asentar(fixture);

    // Llega con lo que el tipo ya tiene puesto: reconfigurar no empieza de cero.
    expect(raiz().querySelector<HTMLSelectElement>('#magnitud-1')!.value).toBe(ID_PRESION);
    expect(raiz().querySelector<HTMLSelectElement>('#unidad-1')!.value).toBe(ID_MMHG);
    expect(raiz().querySelector<HTMLSelectElement>('#modalidad-1')!.value).toBe('PATRON_CONSTANTE');
    expect(raiz().querySelector<HTMLInputElement>('#cantidad-1')!.value).toBe('3');
    expect(raiz().querySelector<HTMLInputElement>('#valor-1-0')!.value).toBe('100');

    const cantidad = raiz().querySelector<HTMLInputElement>('#cantidad-1')!;
    cantidad.value = '5';
    cantidad.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    pulsar('Guardar');
    await asentar(fixture);

    const cambio = http.expectOne({
      method: 'PATCH',
      url: `${URL_TIPOS}/${ID_TIPO}/verifications`,
    });

    expect(cambio.request.body).toEqual({
      verificaciones: [
        {
          magnitudId: ID_PRESION,
          unidadId: ID_MMHG,
          modalidad: 'PATRON_CONSTANTE',
          cantidadDatos: 5,
          puntos: [{ valor: 100 }],
        },
      ],
    });
    cambio.flush({ id: ID_TIPO });
    await asentar(fixture);
    await atenderRecargas();
  });

  it('la tolerancia se ve en el resumen y sobrevive a reconfigurar otra cosa', async () => {
    // 2026-10-14. Si el panel no la recogiera de lo guardado, cambiar las lecturas por punto la
    // borraria sin que nadie lo pidiera.
    const conTolerancia = [
      { ...TIPOS[0], verificaciones: [{ ...TIPOS[0].verificaciones[0], tolerancia: 0.5 }] },
    ];
    await abrir(pagina([fila(conTolerancia[0])]));

    expect(texto()).toContain('Presión (mmHg, ±0,5)');

    pulsar('Verificación');
    await asentar(fixture);
    await responderA(fixture, http, URL_MAGNITUDES, MAGNITUDES);
    for (const magnitud of Object.keys(UNIDADES)) {
      for (const peticion of http.match(URL_UNIDADES_DE(magnitud))) {
        peticion.flush(UNIDADES[magnitud]);
      }
    }
    await asentar(fixture);

    const cantidad = raiz().querySelector<HTMLInputElement>('#cantidad-1')!;
    cantidad.value = '5';
    cantidad.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    pulsar('Guardar');
    await asentar(fixture);

    const cambio = http.expectOne({
      method: 'PATCH',
      url: `${URL_TIPOS}/${ID_TIPO}/verifications`,
    });

    expect(cambio.request.body.verificaciones[0].tolerancia).toBe(0.5);
    cambio.flush({ id: ID_TIPO });
    await asentar(fixture);
    await atenderRecargas();
  });

  it('pide una sola cosa, el listado armado por el servidor, de quince en quince (2026-12-04)', async () => {
    // Ni los tipos enteros, ni los modelos, ni los equipos del catálogo, ni los protocolos con su
    // texto: http.verify() delataría cualquier otra petición.
    expect(await abrir()).toEqual({ tamano: '15', orden: 'asc', pagina: '0' });
  });

  it('dice cuántos pasos tiene su protocolo y cuál va primero, y cuántos modelos vigentes tiene', async () => {
    await abrir(pagina([fila(TIPOS[0], { modelos: 2 })]));

    expect(celdas().slice(2, 4)).toEqual(['2 pasos 1. Limpieza y desinfección', '2']);
  });

  it('un tipo sin protocolo lo dice, y dice qué pasa entonces', async () => {
    await abrir(pagina([fila(TIPOS[0], { pasos: 0, primerPaso: undefined })]));

    expect(celdas()[2]).toBe('Sin protocolo Los preventivos se llenan con texto libre');
  });

  it('un tipo sin verificaciones lo dice, en vez de dejar el hueco en blanco', async () => {
    // Antes se decia con «Sin definir» a partir de una modalidad nula. Ahora es la ausencia de filas.
    await abrir(pagina([fila({ ...TIPOS[0], verificaciones: [], verificable: false })]));

    expect(texto()).toContain('Sin verificación');
  });

  it('el alta y la edicion tienen pagina propia: la ficha tecnica no cabe en una linea', async () => {
    await abrir();

    const enlaces = [...raiz().querySelectorAll('a')].map((a) => a.getAttribute('href'));

    expect(enlaces).toContain('/catalogo/tipos/nuevo');
    expect(enlaces).toContain(`/catalogo/tipos/${ID_TIPO}/editar`);
  });

  it('sin ningún tipo registrado lo dice, en vez de una tabla vacía', async () => {
    await abrir(pagina([], 0));

    expect(texto()).toContain('Todavía no hay tipos de equipo registrados.');
  });

  describe('el buscador', () => {
    const nombres = () =>
      [...raiz().querySelectorAll('tr[data-tipo] td:first-child span:first-child')].map((s) =>
        s.textContent!.trim(),
      );

    /** Escribe en la lupa y deja pasar la espera del buscador. */
    async function buscar(valor: string): Promise<void> {
      await buscarConLaLupa(fixture, 'filtroTipos', valor);
      await new Promise((r) => setTimeout(r, ESPERA_DEL_BUSCADOR_MS + 50));
    }

    it('espera a que se deje de escribir y manda el texto al servidor', async () => {
      await abrir();

      await buscar(' temperatura ');
      const parametros = await responder(
        pagina([fila({ ...TIPOS[0], id: 't2', nombre: 'Termohigrómetro' })]),
      );

      expect(parametros['q']).toBe('temperatura');
      expect(parametros['pagina']).toBe('0');
      expect(nombres()).toEqual(['Termohigrómetro']);
    });

    it('escribir letra a letra hace una sola petición, la del texto entero', async () => {
      await abrir();

      await buscarConLaLupa(fixture, 'filtroTipos', 't');
      await buscarConLaLupa(fixture, 'filtroTipos', 'te');
      await buscarConLaLupa(fixture, 'filtroTipos', 'ter');
      await new Promise((r) => setTimeout(r, ESPERA_DEL_BUSCADOR_MS + 50));
      fixture.detectChanges();

      const pedidas = http.match(delResumen);
      expect(pedidas.map((p) => p.request.params.get('q'))).toEqual(['ter']);
      pedidas.forEach((p) => p.flush(pagina()));
    });

    it('si nada coincide, lo dice con lo buscado', async () => {
      await abrir();

      await buscar('desfibrilador');
      await responder(pagina([], 0));

      expect(nombres()).toEqual([]);
      expect(texto()).toContain('Ningún tipo coincide con «desfibrilador»');
    });

    it('la cabecera pide el orden inverso al servidor, y otra pulsación lo devuelve de la A a la Z', async () => {
      await abrir();
      const cabecera = () => raiz().querySelector<HTMLElement>('th[aria-sort]')!;
      const ordenar = () => raiz().querySelector<HTMLButtonElement>('[data-ordenar]')!.click();

      expect(cabecera().getAttribute('aria-sort')).toBe('ascending');

      ordenar();
      expect((await responder())['orden']).toBe('desc');
      expect(cabecera().getAttribute('aria-sort')).toBe('descending');

      ordenar();
      // La de la A a la Z ya está en caché: si se vuelve a pedir, es para refrescarla.
      fixture.detectChanges();
      await asentar(fixture);
      http.match(delResumen).forEach((p) => p.flush(pagina()));
      await asentar(fixture);
      expect(cabecera().getAttribute('aria-sort')).toBe('ascending');
    });

    it('el orden elegido se mantiene al buscar', async () => {
      await abrir();
      raiz().querySelector<HTMLButtonElement>('[data-ordenar]')!.click();
      await responder();

      await buscar('electronica');
      const parametros = await responder();

      expect(parametros).toEqual({ q: 'electronica', orden: 'desc', tamano: '15', pagina: '0' });
    });
  });

  describe('Por tandas (2026-12-04)', () => {
    const verMas = () => raiz().querySelector<HTMLButtonElement>('[data-ver-mas]');
    const pintadas = () => raiz().querySelector('[data-pintadas]')?.textContent?.trim();
    const filas = () => raiz().querySelectorAll('tr[data-tipo]');

    it('«Ver más» pide al servidor la tanda siguiente, que se suma a la anterior', async () => {
      await abrir(pagina(tanda(0), 40));
      expect(filas()).toHaveLength(15);
      expect(pintadas()).toBe('15 de 40');

      verMas()!.click();
      expect((await responder(pagina(tanda(15), 40, 1)))['pagina']).toBe('1');
      expect(filas()).toHaveLength(30);
      expect(verMas()!.textContent?.trim()).toBe('Ver 10 más');

      verMas()!.click();
      await responder(pagina(tanda(30, 10), 40, 2));
      expect(pintadas()).toBe('40 de 40');
      expect(verMas()).toBeNull();
    });

    it('mientras llega una tanda no la pide otra vez', async () => {
      await abrir(pagina(tanda(0), 40));

      verMas()!.click();
      fixture.detectChanges();
      verMas()!.click();
      fixture.detectChanges();

      expect(http.match(delResumen)).toHaveLength(1);
    });

    it('una lista que acaba justo al final de una tanda no ofrece una más, vacía', async () => {
      await abrir(pagina(tanda(0), 15));

      expect(pintadas()).toBe('15 de 15');
      expect(verMas()).toBeNull();
    });

    it('cambiar el orden empieza otra lista desde su primera tanda', async () => {
      await abrir(pagina(tanda(0), 40));
      verMas()!.click();
      await responder(pagina(tanda(15), 40, 1));

      raiz().querySelector<HTMLButtonElement>('[data-ordenar]')!.click();
      const parametros = await responder(pagina(tanda(100), 40));

      expect(parametros['pagina']).toBe('0');
      expect(filas()).toHaveLength(15);
    });
  });

  afterEach(() => http.verify());
});

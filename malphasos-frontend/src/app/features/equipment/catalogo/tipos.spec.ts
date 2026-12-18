import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar } from '../../../../testing/pantalla';
import { esperarPieAlFondo, pieDeTinta } from '../../../../testing/pie-de-ventana';
import { ID_TIPO, TIPOS, URL_TIPOS, buscarConLaLupa } from '../../../../testing/catalogo';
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

  it('ensena que se le mide y en que unidad, no «la» modalidad', async () => {
    // Un termohigrometro tiene dos modalidades: una sola etiqueta tendria que mentir sobre una.
    await abrir();

    expect(texto()).toContain('Presión (mmHg)');
    expect(texto()).not.toContain('PATRON_CONSTANTE');
  });

  it('la tolerancia se ve en el resumen', async () => {
    // 2026-10-14. Que sobreviva a reconfigurar otra cosa lo prueba la edición, donde se cambia.
    await abrir(
      pagina([
        fila({ ...TIPOS[0], verificaciones: [{ ...TIPOS[0].verificaciones[0], tolerancia: 0.5 }] }),
      ]),
    );

    expect(texto()).toContain('Presión (mmHg, ±0,5)');
  });

  it('la fila no tiene acciones: la verificación, los patrones y retirar van en la ventana del tipo (2026-12-06)', async () => {
    // Pedido por el usuario: todo se hace desde la ventana que abre el nombre. «Retirar» va en su
    // cabecera, junto a la equis, y la pregunta sustituye al pie de la edición.
    await abrir();

    expect(raiz().querySelector('td[data-acciones]')).toBeNull();
    expect(raiz().querySelector('[data-retirar]')).toBeNull();

    raiz().querySelector<HTMLButtonElement>('[data-nombre]')!.click();
    await asentar(fixture);
    http.match(() => true).forEach((peticion) => peticion.flush([]));
    await asentar(fixture);

    const ventana = raiz().querySelector<HTMLElement>('[role="dialog"]')!;
    const retirar = ventana.querySelector<HTMLButtonElement>('[data-retirar]')!;
    expect(retirar.getAttribute('aria-pressed')).toBe('false');
    expect(ventana.querySelector('[data-confirmar-retiro]')).toBeNull();

    retirar.click();
    fixture.detectChanges();
    await asentar(fixture);

    expect(retirar.getAttribute('aria-pressed')).toBe('true');
    expect(ventana.querySelector('[data-confirmar-retiro]')).not.toBeNull();
    // Preguntar no retira.
    http.expectNone({ method: 'DELETE', url: `${URL_TIPOS}/${ID_TIPO}` });
  });

  it('pide una sola cosa, el listado armado por el servidor, de quince en quince (2026-12-04)', async () => {
    // Ni los tipos enteros, ni los modelos, ni los equipos del catálogo, ni los protocolos con su
    // texto: http.verify() delataría cualquier otra petición.
    expect(await abrir()).toEqual({ tamano: '15', orden: 'asc', pagina: '0', retirados: 'false' });
  });

  it('dice cuántos protocolos tiene, sin el primero, y cuántos modelos vigentes tiene (2026-12-06)', async () => {
    await abrir(pagina([fila(TIPOS[0], { modelos: 2 })]));

    expect(celdas().slice(2, 4)).toEqual(['2 protocolos', '2']);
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

  it('el alta y la edición se abren en una ventana sobre la lista, y Escape la cierra (2026-12-06)', async () => {
    await abrir();
    const ventana = () => raiz().querySelector<HTMLElement>('[role="dialog"]');
    // Lo que pida el formulario de la ventana no es lo que se prueba aquí.
    const responderLoDemas = async () => {
      http.match(() => true).forEach((peticion) => peticion.flush([]));
      await asentar(fixture);
    };

    [...raiz().querySelectorAll('button')]
      .find((b) => b.textContent?.trim() === 'Nuevo tipo')!
      .click();
    await asentar(fixture);
    await responderLoDemas();
    expect(ventana()?.querySelector('h2')?.textContent?.trim()).toBe('Nuevo tipo de equipo');
    // El pie llega al fondo de la ventana aunque el formulario sea corto (2026-12-18).
    esperarPieAlFondo(pieDeTinta(ventana()!, 'Crear tipo'));
    ventana()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    await asentar(fixture);
    expect(ventana()).toBeNull();

    raiz().querySelector<HTMLButtonElement>('[data-nombre]')!.click();
    await asentar(fixture);
    await responderLoDemas();
    expect(ventana()?.querySelector('h2')?.textContent?.trim()).toBe('Editar tipo de equipo');
    expect(ventana()!.querySelector('app-editar-tipo')!.className.split(' ')).toEqual(
      expect.arrayContaining(['flex', 'flex-1', 'flex-col']),
    );
    ventana()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    await asentar(fixture);
    expect(ventana()).toBeNull();
  });

  it('sin ningún tipo registrado lo dice, en vez de una tabla vacía', async () => {
    await abrir(pagina([], 0));

    expect(texto()).toContain('Todavía no hay tipos de equipo registrados.');
  });

  describe('el buscador', () => {
    const nombres = () =>
      // El nombre es un enlace para quien escribe desde el 2026-12-06.
      [...raiz().querySelectorAll('tr[data-tipo] [data-nombre]')].map((s) => s.textContent!.trim());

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

      expect(parametros).toEqual({
        q: 'electronica',
        orden: 'desc',
        tamano: '15',
        pagina: '0',
        retirados: 'false',
      });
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

  describe('El panel de filtros y lo que falta (2026-12-06)', () => {
    const segmento = (clave: string) =>
      raiz().querySelector<HTMLButtonElement>(`[data-segmento="${clave}"]`)!;

    it('verificación, protocolo y retirados viajan al servidor y salen en fichas', async () => {
      await abrir();

      segmento('Verificación:Sin').click();
      expect((await responder())['conVerificacion']).toBe('false');
      segmento('Protocolo:Con').click();
      expect((await responder())['conProtocolo']).toBe('true');
      segmento('Tipos:Retirados').click();
      expect((await responder())['retirados']).toBe('true');

      expect(
        [...raiz().querySelectorAll('[data-ficha]')].map((f) => f.textContent?.trim()),
      ).toEqual(['Sin verificación', 'Con protocolo', 'Tipos: retirados']);

      raiz().querySelector<HTMLButtonElement>('[data-ficha="protocolo"]')!.click();
      expect((await responder())['conProtocolo']).toBeUndefined();
    });

    it('sin protocolo lo dice en rojo; sin verificación, en negro y sin negrita', async () => {
      await abrir(pagina([fila({ ...TIPOS[0], verificaciones: [] }, { pasos: 0 })]));

      const celdas = [...raiz().querySelectorAll('tr[data-tipo] td')];
      expect(celdas[1].innerHTML).not.toContain('text-accent-700');
      expect(celdas[1].innerHTML).not.toContain('font-extrabold');
      expect(celdas[2].querySelector('span')!.className).toContain('text-accent-700');
    });

    it('lo que se verifica va en rojo y en negrita, con su modalidad debajo (2026-12-06)', async () => {
      await abrir();

      const verificacion = raiz().querySelector('tr[data-tipo] [data-verificacion]')!;
      expect(verificacion.querySelector('span')!.className).toContain('text-accent-700');
      expect(verificacion.querySelector('span')!.className).toContain('font-extrabold');
      expect(verificacion.querySelector('[data-modalidad]')!.textContent?.trim()).toBe(
        'Patrón constante',
      );
    });

    it('un tipo con dos verificaciones dice la modalidad de cada una', async () => {
      // Un termohigrometro: la temperatura contra un patrón fijo y la humedad, variable.
      const humedad = {
        ...TIPOS[0].verificaciones[0],
        id: 'ver2',
        magnitud: 'Humedad relativa',
        unidad: '%HR',
        modalidad: 'PATRON_EQUIPO_VARIABLE',
      };
      await abrir(
        pagina([fila({ ...TIPOS[0], verificaciones: [TIPOS[0].verificaciones[0], humedad] })]),
      );

      const modalidades = [...raiz().querySelectorAll('tr[data-tipo] [data-modalidad]')].map((m) =>
        m.textContent?.trim(),
      );
      expect(modalidades).toEqual(['Patrón constante', 'Patrón y equipo variables']);
      expect(texto()).toContain('Humedad relativa (%HR)');
    });
  });
});

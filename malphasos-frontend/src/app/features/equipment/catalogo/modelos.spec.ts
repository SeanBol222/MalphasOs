import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar, elegirEnBuscador, escribirEnBuscador } from '../../../../testing/pantalla';
import {
  esperarPieAlFondo,
  esperarPieDeTinta,
  pieDeTinta,
} from '../../../../testing/pie-de-ventana';
import { instalarAlmacenamiento } from '../../../../testing/almacenamiento';
import {
  MARCAS,
  MODELOS,
  ID_EQUIPO,
  ID_FABRICANTE,
  ID_TIPO,
  responderAlCatalogo,
  FABRICANTES,
  TIPOS,
  URL_EQUIPOS,
  URL_FABRICANTES,
  URL_MARCAS,
  URL_TIPOS,
  URL_MODELOS,
  buscarConLaLupa,
} from '../../../../testing/catalogo';
import { ESPERA_DEL_BUSCADOR_MS, Modelos, TAMANO_DE_TANDA } from './modelos';

describe('Modelos del catalogo', () => {
  let fixture: ComponentFixture<Modelos>;
  let http: HttpTestingController;
  let desinstalarAlmacenamiento: () => void;

  beforeEach(() => {
    // Los campos que predicen guardan lo ya elegido en localStorage.
    desinstalarAlmacenamiento = instalarAlmacenamiento();
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades: ['equipment.read', 'equipment.write'] }),
        provideRouter([]),
      ],
    });
    fixture = TestBed.createComponent(Modelos);
    http = TestBed.inject(HttpTestingController);
  });

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';

  const URL_RESUMEN = `${URL_MODELOS}/overview`;
  const delResumen = (peticion: { url: string }) => peticion.url === URL_RESUMEN;

  /** Una fila como la arma el servidor: con su tipo, su marca y su fabricante por nombre. */
  const fila = (extra: object = {}) => ({
    id: MODELOS[0].id,
    nombre: 'Connex Spot',
    idEquipo: ID_EQUIPO,
    tipo: 'Tensiómetro',
    marca: 'Welch Allyn',
    idFabricante: ID_FABRICANTE,
    fabricante: 'Medtronic',
    invima: 'INV-1',
    estadoActivo: true,
    ...extra,
  });

  const pagina = (filas: object[] = [fila()], total = filas.length, numero = 0) => ({
    filas,
    total,
    pagina: numero,
    tamano: TAMANO_DE_TANDA,
  });

  /** Una tanda llena de modelos con identificadores propios, desde el número dado. */
  const tanda = (desde: number, cuantos = TAMANO_DE_TANDA) =>
    Array.from({ length: cuantos }, (_, i) =>
      fila({ id: `mo-${desde + i}`, nombre: `Modelo ${String(desde + i).padStart(4, '0')}` }),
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

  /** Abre el alta y responde las cuatro listas que pide para sus buscadores. */
  async function abrirElAlta(datos: Parameters<typeof responderAlCatalogo>[2] = {}): Promise<void> {
    pulsar('Nuevo modelo');
    await responderAlCatalogo(fixture, http, datos);
  }

  function escribir(id: string, valor: string): void {
    const campo = raiz().querySelector<HTMLInputElement | HTMLSelectElement>(`#${id}`)!;
    campo.value = valor;
    campo.dispatchEvent(new Event(campo instanceof HTMLSelectElement ? 'change' : 'input'));
    fixture.detectChanges();
  }

  function pulsar(etiqueta: string): void {
    [...raiz().querySelectorAll('button')].find((b) => b.textContent?.trim() === etiqueta)!.click();
    fixture.detectChanges();
  }

  /** Una marca que todavia no fabrica ningun tipo, y un segundo tipo que no tiene ninguna marca. */
  const CON_OMRON = [...MARCAS, { id: 'm3', nombre: 'Omron', estadoActivo: true }];
  const CON_BASCULA = [...TIPOS, { ...TIPOS[0], id: 't2', nombre: 'Báscula' }];

  /** Tipo, marca y fabricante se escriben y se eligen de lo que casa, desde el 2026-11-20. */
  const elegir = (campo: string, etiqueta: string) => elegirEnBuscador(fixture, campo, etiqueta);

  /** Lo que el campo de la marca sugiere al escribir «n», que tienen Welch Allyn y Omron. */
  async function marcasSugeridas(): Promise<(string | undefined)[]> {
    await escribirEnBuscador(fixture, 'marcaDelModelo', 'n');

    return [...raiz().querySelectorAll('#marcaDelModelo-lista [role="option"]')].map((o) =>
      o.textContent?.trim(),
    );
  }

  /** Lo que una escritura del catalogo vuelve a pedir: todo cuelga de la misma clave. */
  async function atenderRecargas(): Promise<void> {
    await asentar(fixture);
    http.match(delResumen).forEach((p) => p.flush(pagina()));
    http.match(() => true).forEach((p) => p.flush([]));
    await asentar(fixture);
  }

  async function enviar(): Promise<void> {
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await asentar(fixture);
  }

  describe('retirar pregunta antes (2026-11-20)', () => {
    // Se pidio tras retirar uno por accidente: ninguna pantalla devuelve un modelo retirado.
    it('«Retirar» no retira: pregunta, y «Cancelar» lo deja como estaba', async () => {
      await abrir();
      pulsar('Retirar');
      await asentar(fixture);

      http.expectNone({ method: 'DELETE', url: `${URL_MODELOS}/${MODELOS[0].id}` });
      expect(texto()).toContain('¿Seguro que quiere retirar?');
      // Mientras pregunta, la fila solo enseña la pregunta: la ficha técnica se oculta.
      expect(texto()).not.toContain('Ficha técnica');

      pulsar('Cancelar');
      expect(texto()).not.toContain('¿Seguro que quiere retirar');
      expect(texto()).toContain('Retirar');
    });

    it('el «Retirar» de la pregunta lo retira, y la pregunta se cierra', async () => {
      await abrir();
      pulsar('Retirar');
      raiz().querySelector<HTMLButtonElement>('[data-confirmar-retiro]')!.click();
      fixture.detectChanges();
      await asentar(fixture);

      http.expectOne({ method: 'DELETE', url: `${URL_MODELOS}/${MODELOS[0].id}` }).flush(null);
      await asentar(fixture);
      // La recarga trae el modelo otra vez: si la pregunta se va es porque se cerró, no porque la
      // lista llegó vacía.
      await atenderRecargas();

      expect(raiz().querySelector('tbody tr')).not.toBeNull();
      expect(texto()).not.toContain('¿Seguro que quiere retirar');
    });
  });

  it('cada modelo enlaza a su ficha tecnica, que tiene pagina propia', async () => {
    // Voltaje, amperaje y el resto de la placa son del modelo desde el 2026-10-05, y se llenan ahi.
    await abrir();

    const enlace = [...raiz().querySelectorAll('a')].find(
      (a) => a.textContent?.trim() === 'Ficha técnica',
    );
    expect(enlace?.getAttribute('href')).toBe(`/catalogo/modelos/${MODELOS[0].id}/ficha`);
  });

  it('dice en una linea que es: lo que se instala en un cliente', async () => {
    // Es la causa mas probable de que el alta de un equipo aparezca sin opciones. La frase se acorto el
    // 2026-11-20, pedido por el usuario: la cabecera lleva una linea.
    await abrir();

    expect(texto()).toContain('Lo que se instala en un cliente.');
  });

  it('pide una sola cosa, el listado con los nombres puestos, de quince en quince (2026-12-04)', async () => {
    // Ni los modelos enteros, ni los equipos, ni los tipos, ni las marcas, ni los fabricantes:
    // http.verify() delataría cualquier otra petición. Las listas del alta esperan a que se abra.
    expect(await abrir()).toEqual({ tamano: '15', orden: 'asc', pagina: '0', retirados: 'false' });
  });

  it('una fila trae del servidor su tipo, su marca, su fabricante y su INVIMA', async () => {
    await abrir();

    const celdas = [...raiz().querySelectorAll('tbody tr:first-child td')].map((td) =>
      td.textContent!.trim(),
    );

    expect(celdas.slice(0, 4)).toEqual([
      'Connex Spot',
      'Tensiómetro · Welch Allyn',
      'Medtronic',
      'INV-1',
    ]);
  });

  it('el formulario no esta a la vista: se abre con «Nuevo modelo» y se cierra con «Cancelar»', async () => {
    await abrir();
    expect(raiz().querySelector('form')).toBeNull();

    await abrirElAlta();
    expect(raiz().querySelector('form')).not.toBeNull();
    // En una ventana desde el 2026-12-06, que dice qué se está creando.
    expect(raiz().querySelector('[role="dialog"] h2')?.textContent?.trim()).toBe('Nuevo modelo');

    pulsar('Cancelar');
    expect(raiz().querySelector('form')).toBeNull();
  });

  it('el pie es de tinta, con la leyenda de los obligatorios legible sobre él (2026-12-17)', async () => {
    await abrir();
    await abrirElAlta();

    const pie = esperarPieDeTinta(raiz().querySelector('[role="dialog"]')!, {
      principal: 'Crear modelo',
      claros: ['Cancelar'],
      iconos: {
        Cancelar: 'x',
        'Crear modelo': 'mas',
      },
    });
    esperarPieAlFondo(pieDeTinta(raiz().querySelector('[role="dialog"]')!, 'Crear modelo'));

    // Hija directa del pie: el gris claro y el asterisco los pone .pie-de-ventana.
    expect(pie.querySelector(':scope > p')!.textContent).toContain('son obligatorios');
    expect(pie.querySelector(':scope > p > span[aria-hidden="true"]')!.textContent).toBe('*');
  });

  it('el alta va en dos bloques numerados, qué es y el modelo, con los botones al pie (2026-12-06)', async () => {
    await abrir();
    await abrirElAlta();
    const clasificacion = raiz().querySelector('[data-columna="clasificacion"]')!;
    const modelo = raiz().querySelector('[data-columna="modelo"]')!;

    expect(clasificacion.contains(modelo)).toBe(false);
    expect(clasificacion.querySelector('h3')?.textContent?.trim()).toBe('Qué es');
    expect(modelo.querySelector('h3')?.textContent?.trim()).toBe('El modelo');
    for (const id of ['tipoDelModelo', 'marcaDelModelo', 'fabricanteDelModelo']) {
      expect(clasificacion.querySelector(`#${id}`)).not.toBeNull();
    }
    for (const id of ['nombreDelModelo', 'invimaDelModelo']) {
      expect(modelo.querySelector(`#${id}`)).not.toBeNull();
    }
    // Lo que falta se registra en su pieza: aquí no se crea, y se dice.
    expect(clasificacion.textContent).toContain('se registra primero en su pieza del catálogo');
    expect(
      [...raiz().querySelectorAll('[data-botones] button')].map((b) => b.textContent?.trim()),
    ).toEqual(['Cancelar', 'Crear modelo']);
  });

  it('la marca espera al tipo, y despues ofrece primero las que ya fabrican ese tipo', async () => {
    await abrir();
    await abrirElAlta({ marcas: CON_OMRON });

    expect(raiz().querySelector<HTMLInputElement>('#marcaDelModelo')!.disabled).toBe(true);

    await elegir('tipoDelModelo', 'Tensiómetro');

    expect(raiz().querySelector<HTMLInputElement>('#marcaDelModelo')!.disabled).toBe(false);
    // Welch Allyn ya fabrica tensiometros: va antes que Omron aunque el alfabeto diga lo contrario. La
    // retirada no se ofrece: el backend rechaza una referencia retirada.
    expect(await marcasSugeridas()).toEqual(['Welch Allyn', 'Omron']);
  });

  it('al hacer clic sin escribir, cada campo ofrece su lista entera', async () => {
    await abrir();
    await abrirElAlta({ marcas: CON_OMRON, tipos: CON_BASCULA });
    const ofrecidas = (campo: string) =>
      [...raiz().querySelectorAll(`#${campo}-lista [role="option"]`)].map((o) =>
        o.textContent?.trim(),
      );

    await escribirEnBuscador(fixture, 'tipoDelModelo', '');
    expect(ofrecidas('tipoDelModelo')).toEqual(['Báscula', 'Tensiómetro']);

    await elegir('tipoDelModelo', 'Tensiómetro');
    await escribirEnBuscador(fixture, 'marcaDelModelo', '');
    // Entera, y con la que ya fabrica tensiometros primero.
    expect(ofrecidas('marcaDelModelo')).toEqual(['Welch Allyn', 'Omron']);

    await escribirEnBuscador(fixture, 'fabricanteDelModelo', '');
    expect(ofrecidas('fabricanteDelModelo')).toEqual(['Medtronic']);
  });

  it('las asociadas son las del tipo elegido, no las de cualquiera', async () => {
    await abrir();
    await abrirElAlta({ marcas: CON_OMRON, tipos: CON_BASCULA });
    await elegir('tipoDelModelo', 'Báscula');

    // Ninguna fabrica basculas: el orden es solo el alfabetico.
    expect(await marcasSugeridas()).toEqual(['Omron', 'Welch Allyn']);
  });

  it('cambiar de tipo suelta la marca elegida', async () => {
    await abrir();
    await abrirElAlta({ tipos: CON_BASCULA });
    await elegir('tipoDelModelo', 'Tensiómetro');
    await elegir('marcaDelModelo', 'Welch Allyn');
    await elegir('tipoDelModelo', 'Báscula');

    expect(raiz().querySelector<HTMLInputElement>('#marcaDelModelo')!.value).toBe('');
  });

  it('cambiar de tipo borra tambien una marca escrita a medias, sin elegir', async () => {
    await abrir();
    await abrirElAlta({ tipos: CON_BASCULA });
    await elegir('tipoDelModelo', 'Tensiómetro');
    await escribirEnBuscador(fixture, 'marcaDelModelo', 'wel');
    await elegir('tipoDelModelo', 'Báscula');

    expect(raiz().querySelector<HTMLInputElement>('#marcaDelModelo')!.value).toBe('');
  });

  it('borrar el tipo desactiva otra vez la marca', async () => {
    await abrir();
    await abrirElAlta();
    await elegir('tipoDelModelo', 'Tensiómetro');
    await escribirEnBuscador(fixture, 'tipoDelModelo', '');

    expect(raiz().querySelector<HTMLInputElement>('#marcaDelModelo')!.disabled).toBe(true);
  });

  it('sin nombre no llega al servidor', async () => {
    // La validacion del formulario corre antes: es lo que evita un 400 que nadie sabria leer.
    await abrir();
    await abrirElAlta();
    await elegir('tipoDelModelo', 'Tensiómetro');
    await elegir('marcaDelModelo', 'Welch Allyn');
    await elegir('fabricanteDelModelo', 'Medtronic');
    await enviar();

    http.expectNone({ method: 'POST', url: URL_MODELOS });
    http.expectNone({ method: 'POST', url: URL_EQUIPOS });
  });

  it('con una marca ya asociada reutiliza la combinacion y manda los cuatro campos', async () => {
    await abrir();
    await abrirElAlta();
    await elegir('tipoDelModelo', 'Tensiómetro');
    await elegir('marcaDelModelo', 'Welch Allyn');
    await elegir('fabricanteDelModelo', 'Medtronic');
    escribir('nombreDelModelo', 'IdeaPad 3');
    escribir('invimaDelModelo', 'INV-2');
    await enviar();

    // Ninguna combinacion nueva: ya existia y otra igual seria un duplicado.
    http.expectNone({ method: 'POST', url: URL_EQUIPOS });
    const alta = http.expectOne({ method: 'POST', url: URL_MODELOS });

    expect(alta.request.body).toEqual({
      nombre: 'IdeaPad 3',
      idEquipo: ID_EQUIPO,
      idFabricante: ID_FABRICANTE,
      invima: 'INV-2',
    });
    alta.flush({ id: 'mo2' });
    await atenderRecargas();
    expect(raiz().querySelector('form')).toBeNull();
  });

  it('con una marca sin asociar crea antes la combinacion, y el modelo cuelga de ella', async () => {
    await abrir();
    await abrirElAlta({ marcas: CON_OMRON });
    await elegir('tipoDelModelo', 'Tensiómetro');
    await elegir('marcaDelModelo', 'Omron');
    await elegir('fabricanteDelModelo', 'Medtronic');
    escribir('nombreDelModelo', 'HEM-7120');
    await enviar();

    const combinacion = http.expectOne({ method: 'POST', url: URL_EQUIPOS });
    expect(combinacion.request.body).toEqual({ idTipoEquipo: ID_TIPO, idMarca: 'm3' });
    combinacion.flush({ id: 'e-nuevo' });
    await asentar(fixture);

    const alta = http.expectOne({ method: 'POST', url: URL_MODELOS });
    // Sin INVIMA la clave no viaja: un modelo sin registro sanitario es normal mientras se tramita.
    expect(alta.request.body).toEqual({
      nombre: 'HEM-7120',
      idEquipo: 'e-nuevo',
      idFabricante: ID_FABRICANTE,
    });
    alta.flush({ id: 'mo3' });
    await atenderRecargas();
  });

  it('si el alta falla, lo dice y el formulario sigue abierto con lo escrito', async () => {
    await abrir();
    await abrirElAlta();
    await elegir('tipoDelModelo', 'Tensiómetro');
    await elegir('marcaDelModelo', 'Welch Allyn');
    await elegir('fabricanteDelModelo', 'Medtronic');
    escribir('nombreDelModelo', 'IdeaPad 3');
    await enviar();

    http
      .expectOne({ method: 'POST', url: URL_MODELOS })
      .flush({ codigo: 'X' }, { status: 409, statusText: 'Conflict' });
    await asentar(fixture);

    expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
    expect(raiz().querySelector<HTMLInputElement>('#nombreDelModelo')!.value).toBe('IdeaPad 3');
  });

  it('sin nada elegido no llega al servidor y dice que falta', async () => {
    await abrir();
    await abrirElAlta();
    await enviar();

    http.expectNone({ method: 'POST', url: URL_MODELOS });
    expect(texto()).toContain('Elija el tipo, la marca y el fabricante');
  });

  it('crear espera a que lleguen las listas del alta: sin los equipos no sabe si la combinación existe', async () => {
    await abrir();
    pulsar('Nuevo modelo');
    await asentar(fixture);

    const crear = [...raiz().querySelectorAll<HTMLButtonElement>('form button')].find(
      (b) => b.type === 'submit',
    )!;
    expect(crear.disabled).toBe(true);
    expect(crear.textContent?.trim()).toBe('Cargando el catálogo…');

    await responderAlCatalogo(fixture, http);
    expect(crear.disabled).toBe(false);
    expect(crear.textContent?.trim()).toBe('Crear modelo');
  });

  it('con todo elegido pero sin los equipos todavía, enviar no crea nada: podría duplicar la combinación', async () => {
    await abrir();
    pulsar('Nuevo modelo');
    await asentar(fixture);
    // Llegan las tres listas con que se elige, y la de los equipos no.
    http.match(URL_TIPOS).forEach((p) => p.flush(TIPOS));
    http.match(URL_MARCAS).forEach((p) => p.flush(MARCAS));
    http.match(URL_FABRICANTES).forEach((p) => p.flush(FABRICANTES));
    await asentar(fixture);

    await elegir('tipoDelModelo', 'Tensiómetro');
    await elegir('marcaDelModelo', 'Welch Allyn');
    await elegir('fabricanteDelModelo', 'Medtronic');
    escribir('nombreDelModelo', 'IdeaPad 3');
    await enviar();

    http.expectNone({ method: 'POST', url: URL_EQUIPOS });
    http.expectNone({ method: 'POST', url: URL_MODELOS });
    http.match(URL_EQUIPOS).forEach((p) => p.flush([]));
    await asentar(fixture);
  });

  it('un modelo retirado lo dice, y sin INVIMA lo dice en rojo (2026-12-06)', async () => {
    await abrir(pagina([fila({ estadoActivo: false, invima: undefined })]));

    const celdas = [...raiz().querySelectorAll('tbody tr:first-child td')].map((td) =>
      td.textContent!.trim(),
    );
    expect(celdas[0]).toBe('Connex Spot · Retirado');
    expect(celdas[3]).toBe('Sin INVIMA');
    expect(raiz().querySelector('tbody tr:first-child td:nth-child(4)')!.className).toContain(
      'text-accent-700',
    );
  });

  it('sin ningún modelo registrado lo dice, en vez de una tabla vacía', async () => {
    await abrir(pagina([], 0));

    expect(texto()).toContain('Todavía no hay modelos');
  });

  describe('el buscador', () => {
    /** Escribe en la lupa y deja pasar la espera del buscador. */
    async function buscar(valor: string): Promise<void> {
      await buscarConLaLupa(fixture, 'filtroModelos', valor);
      await new Promise((r) => setTimeout(r, ESPERA_DEL_BUSCADOR_MS + 50));
    }

    it('espera a que se deje de escribir y manda el texto al servidor', async () => {
      await abrir();

      await buscar(' tensiometro omron ');
      const parametros = await responder();

      expect(parametros['q']).toBe('tensiometro omron');
      expect(parametros['pagina']).toBe('0');
    });

    it('escribir letra a letra hace una sola petición, la del texto entero', async () => {
      await abrir();

      await buscarConLaLupa(fixture, 'filtroModelos', 'a');
      await buscarConLaLupa(fixture, 'filtroModelos', 'ac');
      await buscarConLaLupa(fixture, 'filtroModelos', 'acc');
      await new Promise((r) => setTimeout(r, ESPERA_DEL_BUSCADOR_MS + 50));
      fixture.detectChanges();

      const pedidas = http.match(delResumen);
      expect(pedidas.map((p) => p.request.params.get('q'))).toEqual(['acc']);
      pedidas.forEach((p) => p.flush(pagina()));
    });

    it('si nada coincide, lo dice con lo buscado', async () => {
      await abrir();

      await buscar('desfibrilador');
      await responder(pagina([], 0));

      expect(raiz().querySelector('tbody tr')).toBeNull();
      expect(texto()).toContain('Ningún modelo coincide con «desfibrilador»');
    });

    it('la cabecera pide el orden inverso al servidor, y el orden se mantiene al buscar', async () => {
      await abrir();

      raiz().querySelector<HTMLButtonElement>('[data-ordenar]')!.click();
      expect((await responder())['orden']).toBe('desc');

      await buscar('inv-77');
      expect(await responder()).toEqual({
        q: 'inv-77',
        orden: 'desc',
        tamano: '15',
        pagina: '0',
        // Los activos, salvo que el panel pida los retirados (2026-12-06).
        retirados: 'false',
      });
    });

    it('en un telefono, encima de las tarjetas, dice cuantos hay en total', async () => {
      await abrir(pagina(tanda(0), 1442));

      expect(raiz().querySelector('[data-cuantos]')!.textContent!.trim()).toBe('1442 resultados');
    });
  });

  describe('Por tandas (2026-12-04)', () => {
    const verMas = () => raiz().querySelector<HTMLButtonElement>('[data-ver-mas]');
    const pintadas = () => raiz().querySelector('[data-pintadas]')?.textContent?.trim();
    const filas = () => raiz().querySelectorAll('tbody tr[data-modelo]');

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

  afterEach(() => {
    // En finally: si verify() lanza, el doble de localStorage no debe pasar al fichero siguiente.
    try {
      http.verify();
    } finally {
      desinstalarAlmacenamiento();
    }
  });

  describe('El panel de filtros (2026-12-06)', () => {
    const segmento = (clave: string) =>
      raiz().querySelector<HTMLButtonElement>(`[data-segmento="${clave}"]`)!;

    it('las listas de sus buscadores se piden al abrirlo, no antes', async () => {
      await abrir();
      http.expectNone(URL_TIPOS);

      raiz().querySelector<HTMLButtonElement>('[data-filtros]')!.click();
      await responderAlCatalogo(fixture, http);
      expect(raiz().querySelector('#filtroTipoDeModelos')).not.toBeNull();
    });

    const elegirEn = async (campo: string, texto: string) => {
      const control = raiz().querySelector<HTMLInputElement>(`#${campo}`)!;
      control.dispatchEvent(new Event('focus'));
      control.value = texto;
      control.dispatchEvent(new Event('input'));
      fixture.detectChanges();
      return [...raiz().querySelectorAll<HTMLElement>(`#${campo}-lista [role="option"]`)];
    };

    it('la marca solo ofrece las vigentes, y el fabricante viaja al servidor', async () => {
      await abrir();
      raiz().querySelector<HTMLButtonElement>('[data-filtros]')!.click();
      await responderAlCatalogo(fixture, http);

      const marcas = await elegirEn('filtroMarcaDeModelos', 'marca');
      expect(marcas.map((o) => o.textContent?.trim())).not.toContain('Marca retirada');

      const [medtronic] = await elegirEn('filtroFabricanteDeModelos', 'medtronic');
      medtronic.dispatchEvent(new MouseEvent('mousedown'));
      expect((await responder())['idFabricante']).toBe(ID_FABRICANTE);
    });

    it('tipo, INVIMA y retirados viajan al servidor, salen en fichas y la ficha los quita', async () => {
      await abrir();
      raiz().querySelector<HTMLButtonElement>('[data-filtros]')!.click();
      await responderAlCatalogo(fixture, http);

      const campo = raiz().querySelector<HTMLInputElement>('#filtroTipoDeModelos')!;
      campo.value = 'Tensiómetro';
      campo.dispatchEvent(new Event('input'));
      fixture.detectChanges();
      raiz()
        .querySelector('#filtroTipoDeModelos-lista [role="option"]')!
        .dispatchEvent(new MouseEvent('mousedown'));
      expect((await responder())['idTipo']).toBe(ID_TIPO);

      segmento('INVIMA:Sin registro').click();
      expect((await responder())['conInvima']).toBe('false');

      segmento('Modelos:Retirados').click();
      const parametros = await responder();
      expect(parametros['retirados']).toBe('true');
      expect(parametros['idTipo']).toBe(ID_TIPO);

      const fichas = [...raiz().querySelectorAll('[data-ficha]')].map((f) => f.textContent?.trim());
      expect(fichas).toEqual(['Tipo: Tensiómetro', 'INVIMA: sin registro', 'Modelos: retirados']);

      raiz().querySelector<HTMLButtonElement>('[data-ficha="invima"]')!.click();
      expect((await responder())['conInvima']).toBeUndefined();
    });
  });
});

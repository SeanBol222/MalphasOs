import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar, elegirEnBuscador, escribirEnBuscador } from '../../../../testing/pantalla';
import {
  botonDe,
  esperarPieAlFondo,
  esperarPieDeTinta,
  pieDeTinta,
} from '../../../../testing/pie-de-ventana';
import { botonPorDefecto, esperarCampoYLuegoElPie } from '../../../../testing/orden-del-pie';
import { instalarAlmacenamiento } from '../../../../testing/almacenamiento';
import {
  EQUIPOS,
  ID_MARCA,
  ID_TIPO,
  MARCAS,
  TIPOS,
  URL_EQUIPOS,
  URL_MARCAS,
  URL_TIPOS,
  buscarConLaLupa,
} from '../../../../testing/catalogo';
import { ESPERA_DEL_BUSCADOR_MS, EquiposDeCatalogo, TAMANO_DE_TANDA } from './equipos';

describe('Equipos del catalogo', () => {
  let fixture: ComponentFixture<EquiposDeCatalogo>;
  let http: HttpTestingController;

  let desinstalarAlmacenamiento: () => void;

  const URL_RESUMEN = `${URL_EQUIPOS}/overview`;
  const delResumen = (peticion: { url: string }) => peticion.url === URL_RESUMEN;

  /** Una fila como la arma el servidor: con el nombre de su tipo y de su marca. */
  const fila = (extra: object = {}) => ({
    id: EQUIPOS[0].id,
    idTipoEquipo: ID_TIPO,
    tipo: 'Tensiómetro',
    idMarca: ID_MARCA,
    marca: 'Welch Allyn',
    estadoActivo: true,
    ...extra,
  });

  const pagina = (filas: object[] = [fila()], total = filas.length, numero = 0) => ({
    filas,
    total,
    pagina: numero,
    tamano: TAMANO_DE_TANDA,
  });

  /** Una tanda llena de equipos con identificadores propios, desde el número dado. */
  const tanda = (desde: number, cuantos = TAMANO_DE_TANDA) =>
    Array.from({ length: cuantos }, (_, i) =>
      fila({ id: `e-${desde + i}`, tipo: `Tipo ${String(desde + i).padStart(3, '0')}` }),
    );

  function montar(autoridades: readonly string[] = ['equipment.read', 'equipment.write']): void {
    TestBed.configureTestingModule({
      providers: [...proveerApiSimulado(), ...proveerSesionFalsa({ autoridades })],
    });
    fixture = TestBed.createComponent(EquiposDeCatalogo);
    http = TestBed.inject(HttpTestingController);
  }

  beforeEach(() => {
    // Los campos que predicen guardan lo ya elegido en localStorage.
    desinstalarAlmacenamiento = instalarAlmacenamiento();
    montar();
  });

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';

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

  function pulsar(etiqueta: string): void {
    [...raiz().querySelectorAll('button')].find((b) => b.textContent?.trim() === etiqueta)!.click();
    fixture.detectChanges();
  }

  /** Abre el alta y responde lo que pide para sus buscadores: los tipos y las marcas. */
  async function abrirElAlta(marcas: object = MARCAS): Promise<void> {
    pulsar('Nueva combinación');
    await asentar(fixture);
    http.match(URL_TIPOS).forEach((p) => p.flush(TIPOS));
    http.match(URL_MARCAS).forEach((p) => p.flush(marcas));
    await asentar(fixture);
  }

  /** Lo que una escritura del catálogo vuelve a pedir. */
  async function atenderRecargas(): Promise<void> {
    http.match(delResumen).forEach((p) => p.flush(pagina()));
    http.match(URL_TIPOS).forEach((p) => p.flush(TIPOS));
    http.match(URL_MARCAS).forEach((p) => p.flush(MARCAS));
    await asentar(fixture);
  }

  it('dice en una linea que es: que marcas hacen cada tipo', async () => {
    // La descripcion se acorto el 2026-11-20, pedido por el usuario: la cabecera lleva una linea.
    await abrir();

    expect(texto()).toContain('Qué marcas hacen cada tipo.');
  });

  it('pide una sola cosa, el listado con los nombres puestos, de quince en quince (2026-12-04)', async () => {
    // Ni los equipos sin nombres, ni los tipos enteros, ni las marcas: http.verify() delataría
    // cualquier otra petición. Los tipos y las marcas esperan a que se abra el alta.
    expect(await abrir()).toEqual({ tamano: '15', orden: 'asc', pagina: '0', retirados: 'false' });

    expect(texto()).toContain('Tensiómetro');
    expect(texto()).toContain('Welch Allyn');
    // Ningun identificador en pantalla.
    expect(texto()).not.toContain(ID_TIPO);
    expect(texto()).not.toContain(ID_MARCA);
  });

  it('un equipo retirado lo dice, y pesa menos', async () => {
    await abrir(pagina([fila({ estadoActivo: false })]));

    const primera = raiz().querySelector('tbody td')!;
    expect(primera.textContent).toContain('Tensiómetro · Retirado');
    expect(primera.className).not.toContain('font-bold');
  });

  it('sin ningún equipo registrado lo dice, en vez de una tabla vacía', async () => {
    await abrir(pagina([], 0));

    expect(texto()).toContain('Todavía no hay combinaciones');
  });

  it('el formulario no esta a la vista: se abre con «Nueva combinación» y se cierra con «Cancelar»', async () => {
    await abrir();
    expect(raiz().querySelector('form')).toBeNull();

    await abrirElAlta();
    expect(raiz().querySelector('form')).not.toBeNull();
    // En una ventana desde el 2026-12-06, que dice qué se está creando.
    expect(raiz().querySelector('[role="dialog"] h2')?.textContent?.trim()).toBe(
      'Nueva combinación de tipo y marca',
    );

    pulsar('Cancelar');
    expect(raiz().querySelector('form')).toBeNull();
  });

  it('el alta lleva el pie de tinta, dentro del formulario: «Cancelar» claro y «Combinar» en rojo (2026-12-17)', async () => {
    await abrir();
    await abrirElAlta();

    const pie = esperarPieDeTinta(raiz().querySelector('[role="dialog"]')!, {
      principal: 'Combinar',
      claros: ['Cancelar'],
      iconos: {
        Cancelar: 'x',
        Combinar: 'mas',
      },
    });
    esperarPieAlFondo(pieDeTinta(raiz().querySelector('[role="dialog"]')!, 'Combinar'));

    expect(pie.closest('form')).not.toBeNull();
  });

  it('con el pie abajo, Intro en un campo sigue enviando con «Combinar», y el tabulador va de los campos a «Cancelar» y luego a «Combinar» (QA, 2026-12-18)', async () => {
    await abrir();
    await abrirElAlta();
    const ventana = raiz().querySelector<HTMLElement>('[role="dialog"]')!;
    const marca = ventana.querySelector<HTMLInputElement>('#marcaDelEquipo')!;

    expect(marca.form).not.toBeNull();
    expect(botonPorDefecto(marca.form!)).toBe(botonDe(ventana, 'Combinar'));
    esperarCampoYLuegoElPie(ventana, marca, [
      botonDe(ventana, 'Cancelar'),
      botonDe(ventana, 'Combinar'),
    ]);
  });

  it('tipo y marca ofrecen su lista entera al hacer clic, solo con lo activo', async () => {
    // Desde el 2026-11-20 son campos que predicen y se recorren al abrirlos, como en el alta de un
    // modelo. El backend rechaza una referencia retirada, así que la retirada no se ofrece.
    await abrir();
    await abrirElAlta([...MARCAS, { id: 'm3', nombre: 'Omron', estadoActivo: true }]);
    const ofrecidas = (campo: string) =>
      [...raiz().querySelectorAll(`#${campo}-lista [role="option"]`)].map((o) =>
        o.textContent?.trim(),
      );

    await escribirEnBuscador(fixture, 'tipoDelEquipo', '');
    expect(ofrecidas('tipoDelEquipo')).toEqual(['Tensiómetro']);

    await escribirEnBuscador(fixture, 'marcaDelEquipo', '');
    expect(ofrecidas('marcaDelEquipo')).toEqual(['Omron', 'Welch Allyn']);

    await escribirEnBuscador(fixture, 'marcaDelEquipo', 'we');
    expect(ofrecidas('marcaDelEquipo')).toEqual(['Welch Allyn']);
  });

  it('combinar manda los dos identificadores y nada mas, y cierra el formulario', async () => {
    await abrir();
    await abrirElAlta();
    await elegirEnBuscador(fixture, 'tipoDelEquipo', 'Tensiómetro');
    await elegirEnBuscador(fixture, 'marcaDelEquipo', 'Welch Allyn');
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await asentar(fixture);

    const alta = http.expectOne({ method: 'POST', url: URL_EQUIPOS });

    expect(alta.request.body).toEqual({ idTipoEquipo: ID_TIPO, idMarca: ID_MARCA });
    alta.flush({ id: 'e2' });
    await asentar(fixture);
    // La escritura invalida el catalogo entero, el listado incluido.
    await atenderRecargas();
    expect(raiz().querySelector('form')).toBeNull();
  });

  it('sin permiso de escritura no hay boton para crear', async () => {
    TestBed.resetTestingModule();
    montar(['equipment.read']);
    await abrir();

    expect(texto()).not.toContain('Nueva combinación');
  });

  it('sin elegir las dos piezas no llega al servidor', async () => {
    await abrir();
    await abrirElAlta();
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await asentar(fixture);

    http.expectNone({ method: 'POST', url: URL_EQUIPOS });
    expect(texto()).toContain('Elija un tipo y una marca');
  });

  it('retirar pregunta antes, y solo el «Retirar» de la pregunta retira (2026-11-20)', async () => {
    await abrir();
    pulsar('Retirar');
    await asentar(fixture);
    http.expectNone({ method: 'DELETE', url: `${URL_EQUIPOS}/${EQUIPOS[0].id}` });
    expect(texto()).toContain('¿Seguro que quiere retirar?');

    pulsar('Cancelar');
    expect(texto()).not.toContain('¿Seguro que quiere retirar');

    pulsar('Retirar');
    raiz().querySelector<HTMLButtonElement>('[data-confirmar-retiro]')!.click();
    fixture.detectChanges();
    await asentar(fixture);
    http.expectOne({ method: 'DELETE', url: `${URL_EQUIPOS}/${EQUIPOS[0].id}` }).flush(null);
    await asentar(fixture);
    await atenderRecargas();
    // La recarga trae la combinación otra vez: si la pregunta se va es porque se cerró.
    expect(raiz().querySelector('tbody tr')).not.toBeNull();
    expect(texto()).not.toContain('¿Seguro que quiere retirar');
  });

  describe('el buscador', () => {
    /** Escribe en la lupa y deja pasar la espera del buscador. */
    async function buscar(valor: string): Promise<void> {
      await buscarConLaLupa(fixture, 'filtroEquipos', valor);
      await new Promise((r) => setTimeout(r, ESPERA_DEL_BUSCADOR_MS + 50));
    }

    it('espera a que se deje de escribir y manda el texto al servidor', async () => {
      await abrir();

      await buscar(' tensiometro welch ');
      const parametros = await responder();

      expect(parametros['q']).toBe('tensiometro welch');
      expect(parametros['pagina']).toBe('0');
    });

    it('escribir letra a letra hace una sola petición, la del texto entero', async () => {
      await abrir();

      await buscarConLaLupa(fixture, 'filtroEquipos', 'b');
      await buscarConLaLupa(fixture, 'filtroEquipos', 'ba');
      await buscarConLaLupa(fixture, 'filtroEquipos', 'bas');
      await new Promise((r) => setTimeout(r, ESPERA_DEL_BUSCADOR_MS + 50));
      fixture.detectChanges();

      const pedidas = http.match(delResumen);
      expect(pedidas.map((p) => p.request.params.get('q'))).toEqual(['bas']);
      pedidas.forEach((p) => p.flush(pagina()));
    });

    it('si nada coincide, lo dice con lo buscado', async () => {
      await abrir();

      await buscar('desfibrilador');
      await responder(pagina([], 0));

      expect(raiz().querySelector('tbody tr')).toBeNull();
      expect(texto()).toContain('Ningún equipo coincide con «desfibrilador»');
    });

    it('la cabecera pide el orden inverso al servidor, y el orden se mantiene al buscar', async () => {
      await abrir();

      raiz().querySelector<HTMLButtonElement>('[data-ordenar]')!.click();
      expect((await responder())['orden']).toBe('desc');

      await buscar('omron');
      expect(await responder()).toEqual({
        q: 'omron',
        orden: 'desc',
        tamano: '15',
        pagina: '0',
        retirados: 'false',
      });
    });

    it('en un telefono, encima de las tarjetas, dice cuantos hay en total', async () => {
      await abrir(pagina(tanda(0), 880));

      expect(raiz().querySelector('[data-cuantos]')!.textContent!.trim()).toBe('880 resultados');
    });
  });

  describe('Por tandas (2026-12-04)', () => {
    const verMas = () => raiz().querySelector<HTMLButtonElement>('[data-ver-mas]');
    const pintadas = () => raiz().querySelector('[data-pintadas]')?.textContent?.trim();
    const filas = () => raiz().querySelectorAll('tbody tr[data-equipo]');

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

  it('la marca y el tipo del panel viajan al servidor, y la ficha del tipo lo quita', async () => {
    await abrir();
    raiz().querySelector<HTMLButtonElement>('[data-filtros]')!.click();
    await asentar(fixture);
    http.match(URL_TIPOS).forEach((p) => p.flush(TIPOS));
    http.match(URL_MARCAS).forEach((p) => p.flush(MARCAS));
    await asentar(fixture);
    const elegirEn = async (campo: string, texto: string) => {
      const control = raiz().querySelector<HTMLInputElement>(`#${campo}`)!;
      control.dispatchEvent(new Event('focus'));
      control.value = texto;
      control.dispatchEvent(new Event('input'));
      fixture.detectChanges();
      raiz()
        .querySelector(`#${campo}-lista [role="option"]`)!
        .dispatchEvent(new MouseEvent('mousedown'));
      return responder();
    };

    expect((await elegirEn('filtroMarcaDeEquipos', 'welch'))['idMarca']).toBe(ID_MARCA);
    expect((await elegirEn('filtroTipoDeEquipos', 'tensi'))['idTipo']).toBe(ID_TIPO);

    raiz().querySelector<HTMLButtonElement>('[data-ficha="tipo"]')!.click();
    const sinTipo = await responder();
    expect(sinTipo['idTipo']).toBeUndefined();
    expect(sinTipo['idMarca']).toBe(ID_MARCA);
  });

  it('el panel de filtros manda los retirados al servidor y lo dice en una ficha (2026-12-06)', async () => {
    await abrir();

    raiz().querySelector<HTMLButtonElement>('[data-segmento="Combinaciones:Retirados"]')!.click();
    expect((await responder())['retirados']).toBe('true');
    expect([...raiz().querySelectorAll('[data-ficha]')].map((f) => f.textContent?.trim())).toEqual([
      'Combinaciones: retiradas',
    ]);
  });
});

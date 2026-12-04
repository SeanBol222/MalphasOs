import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { asentar, responderA } from '../../../../testing/pantalla';
import {
  EQUIPOS,
  ID_FABRICANTE,
  ID_MARCA,
  ID_TIPO,
  MARCAS,
  responderAlCatalogo,
  URL_EQUIPOS,
  URL_FABRICANTES,
  URL_MARCAS,
  URL_MODELOS,
  URL_TIPOS,
} from '../../../../testing/catalogo';
import { ModeloCreado, PanelDeModelo } from './panel-de-modelo';

const URL_PAISES = 'http://localhost:8081/v1/api/countries';

/** Recoge lo que el panel emite, que es lo que el formulario padre haria con ello. */
@Component({
  selector: 'app-padre-falso',
  imports: [PanelDeModelo],
  template: `<app-panel-de-modelo
    [tipoInicial]="tipo()"
    [marcaInicial]="marca()"
    (creado)="recibido.set($event)"
  />`,
})
class PadreFalso {
  readonly recibido = signal<ModeloCreado | null>(null);
  /** Lo que el formulario de alta ya tuviera elegido al abrir el panel. */
  readonly tipo = signal('');
  readonly marca = signal('');
}

describe('Panel para crear un modelo sin salir del alta', () => {
  let fixture: ComponentFixture<PadreFalso>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: proveerApiSimulado() });
    fixture = TestBed.createComponent(PadreFalso);
    http = TestBed.inject(HttpTestingController);
  });

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';

  async function abrir(datos: Parameters<typeof responderAlCatalogo>[2] = {}): Promise<void> {
    await responderAlCatalogo(fixture, http, datos);
    await responderA(fixture, http, URL_PAISES, []);
  }

  function escribir(id: string, valor: string): void {
    const campo = raiz().querySelector<HTMLInputElement | HTMLSelectElement>(`#${id}`)!;
    campo.value = valor;
    campo.dispatchEvent(new Event(campo instanceof HTMLSelectElement ? 'change' : 'input'));
    fixture.detectChanges();
  }

  /** El tipo lo pone el formulario de arriba: el panel no lo elige (2026-12-03). */
  function elegirTipoArriba(idTipo: string): void {
    fixture.componentInstance.tipo.set(idTipo);
    fixture.detectChanges();
  }

  const tipoDelPanel = () => raiz().querySelector('[data-tipo-del-panel]')!.textContent?.trim();

  /** Un botón por su nombre accesible: el «+» de la marca y del fabricante lo llevan (2026-12-03). */
  function pulsarBoton(nombre: string): void {
    raiz().querySelector<HTMLButtonElement>(`button[aria-label="${nombre}"]`)!.click();
    fixture.detectChanges();
  }

  function pulsarCrear(): void {
    [...raiz().querySelectorAll('button')]
      .find((b) => (b.textContent ?? '').includes('Crear modelo'))!
      .click();
    fixture.detectChanges();
  }

  it('se abre con el tipo y la marca que ya se habian elegido en el formulario', async () => {
    // Quien elige «Tensiometro» y «Welch Allyn» y no encuentra su modelo no deberia tener que volver
    // a elegirlos.
    fixture.componentInstance.tipo.set(ID_TIPO);
    fixture.componentInstance.marca.set(ID_MARCA);
    await abrir();

    expect(tipoDelPanel()).toBe('Tensiómetro');
    expect(raiz().querySelector<HTMLSelectElement>('#idMarca')!.value).toBe(ID_MARCA);
  });

  it('el tipo no se elige en el panel: es el de arriba, y lo sigue si cambia (2026-12-03)', async () => {
    await abrir();

    expect(raiz().querySelector('#idTipo')).toBeNull();
    expect(tipoDelPanel()).toBe('Elija primero el tipo de equipo en el formulario.');

    elegirTipoArriba(ID_TIPO);
    expect(tipoDelPanel()).toBe('Tensiómetro');
  });

  it('sin nada elegido en el formulario se abre en blanco', async () => {
    await abrir();

    expect(tipoDelPanel()).toBe('Elija primero el tipo de equipo en el formulario.');
    expect(raiz().querySelector<HTMLSelectElement>('#idMarca')!.value).toBe('');
  });

  it('las marcas van en dos grupos: las de ese tipo y las demás; sin tipo, todas juntas (2026-12-03)', async () => {
    await abrir({
      marcas: [
        ...MARCAS,
        { id: 'm3', nombre: 'Philips', estadoActivo: true },
        { id: 'm4', nombre: 'adc', estadoActivo: true },
      ],
    });
    const grupos = () =>
      [...raiz().querySelectorAll<HTMLOptGroupElement>('#idMarca optgroup')].map((grupo) => [
        grupo.label,
        ...[...grupo.querySelectorAll('option')].map((o) => o.textContent?.trim()),
      ]);

    // Sin tipo no hay con qué agrupar: todas juntas, por nombre, y la retirada no sale.
    expect(grupos()).toEqual([]);
    expect([...raiz().querySelectorAll('#idMarca option')].map((o) => o.textContent?.trim())).toEqual([
      'Elija una marca',
      'adc',
      'Philips',
      'Welch Allyn',
    ]);

    // Welch Allyn hace tensiómetros (la combinación del catálogo de prueba); Philips y adc, todavía no.
    elegirTipoArriba(ID_TIPO);
    expect(grupos()).toEqual([
      ['Marcas de este tipo', 'Welch Allyn'],
      ['Otras marcas', 'adc', 'Philips'],
    ]);
  });

  it('la marca y el fabricante nuevos se crean con un «+», no desde su desplegable (2026-12-03)', async () => {
    await abrir();

    const opcionesDe = (id: string) =>
      [...raiz().querySelectorAll<HTMLOptionElement>(`#${id} option`)].map((o) => o.value);
    expect(opcionesDe('idMarca')).not.toContain('nuevo');
    expect(opcionesDe('idFabricante')).not.toContain('nuevo');

    // El «+» cambia el desplegable por el nombre, y el «×» vuelve a la lista.
    pulsarBoton('Crear una marca nueva');
    expect(raiz().querySelector('#idMarca')).toBeNull();
    expect(raiz().querySelector('label[for="nombreDeMarca"]')!.textContent).toContain('Nombre de la marca nueva');
    pulsarBoton('Elegir una marca existente');
    expect(raiz().querySelector('#idMarca')).toBeTruthy();
    expect(raiz().querySelector('#nombreDeMarca')).toBeNull();

    pulsarBoton('Crear un fabricante nuevo');
    expect(raiz().querySelector('#idFabricante')).toBeNull();
    expect(raiz().querySelector('#nombreDeFabricante')).toBeTruthy();
  });

  it('con las tres piezas existentes, reutiliza la combinacion y solo crea el modelo', async () => {
    // La combinacion de tipo y marca ya existe en el catalogo: crear otra igual dejaria dos entradas
    // identicas y ningun modo de saber cual usar.
    await abrir();
    elegirTipoArriba(ID_TIPO);
    escribir('idMarca', ID_MARCA);
    escribir('idFabricante', ID_FABRICANTE);
    escribir('nombreDeModelo', 'IdeaPad 3');
    pulsarCrear();
    await asentar(fixture);

    http.expectNone({ method: 'POST', url: URL_TIPOS });
    http.expectNone({ method: 'POST', url: URL_MARCAS });
    http.expectNone({ method: 'POST', url: URL_FABRICANTES });
    http.expectNone({ method: 'POST', url: URL_EQUIPOS });

    const alta = http.expectOne({ method: 'POST', url: URL_MODELOS });

    expect(alta.request.body).toEqual({
      nombre: 'IdeaPad 3',
      idEquipo: EQUIPOS[0].id,
      idFabricante: ID_FABRICANTE,
    });
    alta.flush({ id: 'mo9' });
    await asentar(fixture);
    http.match(() => true).forEach((p) => p.flush([]));
    await asentar(fixture);

    // Y el padre se queda con el modelo nuevo: es lo que se vino a hacer.
    // Devuelve tambien el tipo y la marca: la cascada del formulario tiene que quedar coherente con
    // lo creado, o el desplegable del modelo no lo ofreceria.
    expect(fixture.componentInstance.recibido()).toEqual({
      idModelo: 'mo9',
      idTipo: ID_TIPO,
      idMarca: ID_MARCA,
    });
  });

  it('si la combinacion de tipo y marca no existe, la crea antes del modelo', async () => {
    await abrir({ equipos: [] });
    elegirTipoArriba(ID_TIPO);
    escribir('idMarca', ID_MARCA);
    escribir('idFabricante', ID_FABRICANTE);
    escribir('nombreDeModelo', 'IdeaPad 3');
    pulsarCrear();
    await asentar(fixture);

    const equipo = http.expectOne({ method: 'POST', url: URL_EQUIPOS });

    expect(equipo.request.body).toEqual({ idTipoEquipo: ID_TIPO, idMarca: ID_MARCA });
    equipo.flush({ id: 'e9' });
    await asentar(fixture);

    const alta = http.expectOne({ method: 'POST', url: URL_MODELOS });

    expect(alta.request.body).toEqual({
      nombre: 'IdeaPad 3',
      idEquipo: 'e9',
      idFabricante: ID_FABRICANTE,
    });
    alta.flush({ id: 'mo9' });
    await asentar(fixture);
    http.match(() => true).forEach((p) => p.flush([]));
    await asentar(fixture);
  });

  it('crea las piezas nuevas en orden y encadena sus identificadores', async () => {
    // El orden no es casual: cada paso necesita el identificador del anterior, asi que van en serie.
    await abrir({ equipos: [] });
    elegirTipoArriba(ID_TIPO);
    pulsarBoton('Crear una marca nueva');
    escribir('nombreDeMarca', 'Philips');
    pulsarBoton('Crear un fabricante nuevo');
    escribir('nombreDeModelo', 'IdeaPad 3');
    escribir('nombreDeFabricante', 'Philips Healthcare');
    pulsarCrear();
    await asentar(fixture);

    // El tipo no se crea aquí: es el de arriba (2026-12-03).
    http.expectNone({ method: 'POST', url: URL_TIPOS });
    http.expectOne({ method: 'POST', url: URL_MARCAS }).flush({ id: 'm9' });
    await asentar(fixture);

    const fabricante = http.expectOne({ method: 'POST', url: URL_FABRICANTES });

    // Sin pais elegido la clave no viaja, igual que en el resto de la aplicacion.
    expect(fabricante.request.body).toEqual({ nombre: 'Philips Healthcare' });
    fabricante.flush({ id: 'f9' });
    await asentar(fixture);

    const equipo = http.expectOne({ method: 'POST', url: URL_EQUIPOS });

    expect(equipo.request.body).toEqual({ idTipoEquipo: ID_TIPO, idMarca: 'm9' });
    equipo.flush({ id: 'e9' });
    await asentar(fixture);

    const modelo = http.expectOne({ method: 'POST', url: URL_MODELOS });

    expect(modelo.request.body).toEqual({
      nombre: 'IdeaPad 3',
      idEquipo: 'e9',
      idFabricante: 'f9',
    });
    modelo.flush({ id: 'mo9' });
    await asentar(fixture);
    http.match(() => true).forEach((p) => p.flush([]));
    await asentar(fixture);

    // Con las piezas nuevas, la marca que vuelve es la recien creada; el tipo, el de arriba.
    expect(fixture.componentInstance.recibido()).toEqual({ idModelo: 'mo9', idTipo: ID_TIPO, idMarca: 'm9' });
  });

  it('avisa de que las piezas nuevas quedan creadas para todos', async () => {
    await abrir();
    pulsarBoton('Crear una marca nueva');

    expect(texto()).toContain('Se creará también una marca');
    expect(texto()).toContain('Queda en el catálogo');
  });

  it('sin tipo arriba no manda nada, y lo pide', async () => {
    await abrir();
    escribir('idMarca', ID_MARCA);
    escribir('idFabricante', ID_FABRICANTE);
    escribir('nombreDeModelo', 'IdeaPad 3');
    pulsarCrear();
    await asentar(fixture);

    http.expectNone({ method: 'POST', url: URL_MODELOS });
    expect(texto()).toContain('Elija el tipo de equipo en el formulario');
  });

  it('si falla un paso, lo dice y avisa de que lo anterior ya esta creado', async () => {
    // Son cinco llamadas sin transaccion: reintentar a ciegas acaba con la misma marca tres veces.
    await abrir({ equipos: [] });
    elegirTipoArriba(ID_TIPO);
    pulsarBoton('Crear una marca nueva');
    escribir('nombreDeMarca', 'Philips');
    escribir('idFabricante', ID_FABRICANTE);
    escribir('nombreDeModelo', 'IdeaPad 3');
    pulsarCrear();
    await asentar(fixture);

    http.expectOne({ method: 'POST', url: URL_MARCAS }).flush({ id: 'm9' });
    await asentar(fixture);
    http.expectOne({ method: 'POST', url: URL_EQUIPOS }).flush(
      { code: 'ERR_EQUIPMENT_007', message: 'Invalid equipment data', details: [] },
      { status: 400, statusText: 'Bad Request' },
    );
    await asentar(fixture);

    const aviso = raiz().querySelector('[role="alert"]');

    expect(aviso?.textContent).toContain('Revise los datos del equipo');
    expect(aviso?.textContent).toContain('sigue creado');
    // Y no se emite nada: el padre no debe quedarse con un modelo que no existe.
    expect(fixture.componentInstance.recibido()).toBeNull();
    http.match(() => true).forEach((p) => p.flush([]));
    await asentar(fixture);
  });

  afterEach(() => http.verify());
});

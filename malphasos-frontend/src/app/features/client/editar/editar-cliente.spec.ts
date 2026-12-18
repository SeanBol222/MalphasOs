import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import {
  botonDe,
  esperarPieAlFondo,
  esperarPieDeTinta,
  pieDeTinta,
} from '../../../../testing/pie-de-ventana';
import { EditarCliente } from './editar-cliente';

const ID = '11111111-1111-1111-1111-111111111111';
const ID_PAIS = '22222222-2222-2222-2222-222222222222';
const URL = `http://localhost:8081/v1/api/clients/${ID}`;
const URL_PAISES = 'http://localhost:8081/v1/api/countries';

const CLIENTE = {
  id: ID,
  razonSocial: 'Hospital Central',
  sigla: 'HCE',
  documento: '900123456',
  tipoIdentificacion: 'NIT_JURIDICO',
  idPais: ID_PAIS,
  estadoActivo: true,
};

const PAISES = [
  { id: ID_PAIS, nombre: 'Colombia', codigoIso: 'CO', estadoActivo: true },
  { id: '33333333-3333-3333-3333-333333333333', nombre: 'Perú', codigoIso: 'PE', estadoActivo: true },
];

@Component({ selector: 'app-ficha-falsa', template: '' })
class FichaFalsa {}

describe('Edicion de un cliente', () => {
  let fixture: ComponentFixture<EditarCliente>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        provideRouter([{ path: 'clientes/:id', component: FichaFalsa }]),
      ],
    });
    fixture = TestBed.createComponent(EditarCliente);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('id', ID);
  });

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';

  async function asentar(): Promise<void> {
    for (let i = 0; i < 20; i += 1) {
      fixture.detectChanges();
      await new Promise((seguir) => setTimeout(seguir, 0));
    }
    fixture.detectChanges();
  }

  async function abrir(cliente: object = CLIENTE): Promise<void> {
    fixture.detectChanges();
    await responder(URL, cliente);
    await responder(URL_PAISES, PAISES);
  }

  async function responder(url: string, cuerpo: object): Promise<void> {
    for (let intento = 0; intento < 20; intento += 1) {
      fixture.detectChanges();
      const pendientes = http.match(url);
      if (pendientes.length) {
        pendientes[0].flush(cuerpo);
        await asentar();

        return;
      }
      await new Promise((seguir) => setTimeout(seguir, 0));
    }

    throw new Error(`La pantalla no pidio ${url}`);
  }

  function escribir(id: string, valor: string): void {
    const campo = raiz().querySelector<HTMLInputElement | HTMLSelectElement>(`#${id}`)!;
    campo.value = valor;
    campo.dispatchEvent(new Event(campo instanceof HTMLSelectElement ? 'change' : 'input'));
    fixture.detectChanges();
  }

  async function enviar(): Promise<void> {
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await asentar();
  }

  it('llega con los datos del cliente ya puestos', async () => {
    // Un formulario de edicion vacio obligaria a teclear de nuevo lo que ya esta guardado, y quien
    // solo queria corregir una letra acabaria borrando el resto.
    await abrir();

    expect(raiz().querySelector<HTMLInputElement>('#razonSocial')!.value).toBe('Hospital Central');
    // El campo de busqueda ensena el NOMBRE y guarda el identificador: si ensenara el UUID, quien
    // edita no sabria que pais tiene puesto.
    expect(raiz().querySelector<HTMLInputElement>('#idPais')!.value).toBe('Colombia');
  });

  it('enseña las siglas en un cuadro, sin campo para escribirlas', async () => {
    // Se recalculan solas al cambiar la razón social (2026-12-09): un campo diría que se pueden editar.
    await abrir();

    expect(raiz().querySelector('[data-siglas]')?.textContent).toContain('HCE');
    expect(raiz().querySelector('[data-siglas] input')).toBeNull();
    expect(raiz().querySelector('#sigla')).toBeNull();
  });

  it('no ofrece el documento, porque el backend no admite cambiarlo', async () => {
    await abrir();

    expect(raiz().querySelector('#documento')).toBeNull();
    // Y lo dice, con el documento a la vista, en vez de dejar al usuario buscandolo.
    expect(raiz().querySelector('[data-documento]')?.textContent).toContain('900123456');
    expect(texto()).toContain('no se editan');
  });

  it('manda un PATCH con lo que el contrato admite, y nada mas', async () => {
    await abrir();
    escribir('razonSocial', 'Hospital del Norte');
    await enviar();

    const peticion = http.expectOne({ method: 'PATCH', url: URL });

    expect(peticion.request.body).toEqual({
      razonSocial: 'Hospital del Norte',
      idPais: ID_PAIS,
    });
    peticion.flush(CLIENTE);
    await asentar();
    http.match(URL).forEach((p) => p.flush(CLIENTE));
    await asentar();
  });

  it('avisa de que las siglas se recalcularán si la razón social nueva da otras', async () => {
    await abrir();
    const aviso = () => raiz().querySelector('[data-siglas-cambiaran]');

    expect(aviso()).toBeNull();
    escribir('razonSocial', 'Clínica Dermatológica del Norte');
    expect(aviso()?.textContent).toContain('Las siglas se recalcularán al guardar');
  });

  it('sin cambiar la razón social no avisa, aunque sus siglas no salgan de ella', async () => {
    await abrir({ ...CLIENTE, sigla: 'ZZZ' });

    expect(raiz().querySelector('[data-siglas-cambiaran]')).toBeNull();
  });

  it('con la razón social borrada no avisa de siglas: aún no hay nombre del que sacarlas', async () => {
    await abrir();
    escribir('razonSocial', '   ');

    expect(raiz().querySelector('[data-siglas-cambiaran]')).toBeNull();
  });

  it('no avisa si la razón social nueva da las mismas siglas, con o sin número', async () => {
    // Corregir una tilde no cambia las siglas: el servidor conserva las que salen de la misma base.
    await abrir({ ...CLIENTE, razonSocial: 'Clinica Dermatologica del Norte', sigla: 'CDN2' });

    escribir('razonSocial', 'Clínica Dermatológica del Norte');

    expect(raiz().querySelector('[data-siglas-cambiaran]')).toBeNull();
  });

  it('guardar no llama a ninguna ruta de siglas: las recalcula el servidor', async () => {
    await abrir();
    escribir('razonSocial', 'Clínica Dermatológica del Norte');
    await enviar();

    http.expectOne({ method: 'PATCH', url: URL }).flush({ ...CLIENTE, sigla: 'CDN' });
    await asentar();
    http.match(URL).forEach((p) => p.flush(CLIENTE));
    await asentar();
    http.expectNone(`${URL}/acronym`);
  });

  it('en la ventana no pone su título, y guardar avisa en vez de navegar', async () => {
    fixture.componentRef.setInput('enVentana', true);
    let guardado = false;
    fixture.componentInstance.guardado.subscribe(() => (guardado = true));
    await abrir();

    expect(raiz().querySelector('h1')).toBeNull();
    escribir('razonSocial', 'Hospital del Norte');
    await enviar();
    http.expectOne({ method: 'PATCH', url: URL }).flush(CLIENTE);
    await asentar();
    http.match(URL).forEach((p) => p.flush(CLIENTE));
    await asentar();

    expect(guardado).toBe(true);
    expect(TestBed.inject(Router).url).not.toBe(`/clientes/${ID}`);
  });

  it('en la ventana, cancelar avisa y no hay enlace que navegue', async () => {
    fixture.componentRef.setInput('enVentana', true);
    let cancelado = false;
    fixture.componentInstance.cancelado.subscribe(() => (cancelado = true));
    await abrir();

    expect(raiz().querySelector('form a')).toBeNull();
    [...raiz().querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Cancelar')!.click();

    expect(cancelado).toBe(true);
  });

  it('en la ventana el pie es de tinta: «Cancelar» claro y «Guardar cambios» en rojo con el disquete', async () => {
    fixture.componentRef.setInput('enVentana', true);
    await abrir();

    esperarPieDeTinta(raiz(), {
      principal: 'Guardar cambios',
      claros: ['Cancelar'],
      disquete: true,
      iconos: {
        Cancelar: 'x',
        'Guardar cambios': 'disquete',
      },
    });
    esperarPieAlFondo(pieDeTinta(raiz(), 'Guardar cambios'), raiz());
  });

  it('en la página el pie es el de siempre, y «Guardar» lleva también el disquete (D17)', async () => {
    await abrir();

    expect(raiz().querySelector('.pie-de-ventana')).toBeNull();
    expect(botonDe(raiz(), 'Guardar cambios').classList).toContain('boton-primario');
    // Con el disquete delante: un botón con icono en la página es flex, o el SVG, que el preflight
    // pone en bloque, sale en su propia línea encima del texto (revisión, 2026-12-18).
    expect(botonDe(raiz(), 'Guardar cambios').className.split(' ')).toEqual(
      expect.arrayContaining(['flex', 'items-center', 'gap-1']),
    );
    expect(
      botonDe(raiz(), 'Guardar cambios').querySelector('[data-icono="disquete"]'),
    ).not.toBeNull();
  });

  it('sin pais, la clave no viaja', async () => {
    await abrir({ ...CLIENTE, idPais: undefined });
    escribir('razonSocial', 'Hospital del Norte');
    await enviar();

    const peticion = http.expectOne({ method: 'PATCH', url: URL });

    expect(peticion.request.body).not.toHaveProperty('idPais');
    peticion.flush(CLIENTE);
    await asentar();
    http.match(URL).forEach((p) => p.flush(CLIENTE));
    await asentar();
  });

  it('una razon social vacia no llega al servidor', async () => {
    await abrir();
    escribir('razonSocial', '');
    await enviar();

    http.expectNone({ method: 'PATCH', url: URL });
    expect(texto()).toContain('La razón social es obligatoria');
  });

  it('al guardar vuelve a la ficha del cliente', async () => {
    await abrir();
    escribir('razonSocial', 'Hospital del Norte');
    await enviar();
    http.expectOne({ method: 'PATCH', url: URL }).flush(CLIENTE);
    await asentar();
    http.match(URL).forEach((p) => p.flush(CLIENTE));
    await asentar();

    expect(TestBed.inject(Router).url).toBe(`/clientes/${ID}`);
  });

  it('un fallo del servidor se ensena traducido y no borra lo escrito', async () => {
    await abrir();
    escribir('razonSocial', 'Hospital del Norte');
    await enviar();
    http.expectOne({ method: 'PATCH', url: URL }).flush(
      { code: 'ERR_CLIENT_005', message: 'Invalid client data', details: ['Razón social inválida'] },
      { status: 400, statusText: 'Bad Request' },
    );
    await asentar();

    const aviso = raiz().querySelector('[role="alert"]');

    expect(aviso?.textContent).toContain('Revise los datos del formulario');
    expect(aviso?.textContent).toContain('Razón social inválida');
    expect(raiz().querySelector<HTMLInputElement>('#razonSocial')!.value).toBe('Hospital del Norte');
  });

  afterEach(() => http.verify());
});

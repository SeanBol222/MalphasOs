import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { asentar } from '../../../../testing/pantalla';
import { HojaDeVida } from '../../../core/api/tipos';
import { HOY } from '../../../core/fechas';
import { EditarDatosDelEquipo } from './editar-datos-del-equipo';

const ID = 'e1';
const URL = `http://localhost:8081/v1/api/client-equipments/${ID}`;

const HOJA: HojaDeVida = {
  identificacion: {
    idEquipoCliente: ID,
    numeroHojaVida: 'HV-CLI-0042',
    serie: 'SN-2041-7788',
    numeroInventario: 'INV-00318',
    codigoInterno: '7A3E91',
    proveedor: 'Proveedor de Ejemplo S.A.S.',
    fechaCompra: '2019-02-12',
    valorCompra: 12500000,
    estadoActivo: true,
  },
  tecnica: { tipoEquipo: 'Monitor de signos vitales', marca: 'Marca de ejemplo', modelo: 'MX-300' },
  fabricante: {},
  servicioTecnico: [],
};

/** Corregir los datos de un equipo desde su hoja de vida (2026-12-05). */
describe('Editar datos del equipo', () => {
  let fixture: ComponentFixture<EditarDatosDelEquipo>;
  let http: HttpTestingController;

  function montar(hoja: HojaDeVida = HOJA): void {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        { provide: HOY, useValue: () => new Date(2026, 11, 5, 22) },
      ],
    });
    fixture = TestBed.createComponent(EditarDatosDelEquipo);
    fixture.componentRef.setInput('id', ID);
    fixture.componentRef.setInput('hoja', hoja);
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
  }

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const ventana = () => raiz().querySelector<HTMLElement>('[data-ventana]');
  const texto = (el: Element | null) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
  const campo = (id: string) => raiz().querySelector<HTMLInputElement>(`#${id}`)!;

  async function abrir(): Promise<void> {
    raiz().querySelector<HTMLButtonElement>('[data-editar-equipo]')!.click();
    await asentar(fixture);
  }

  async function escribir(id: string, valor: string): Promise<void> {
    const control = campo(id);
    control.value = valor;
    control.dispatchEvent(new Event('input'));
    await asentar(fixture);
  }

  async function guardar(): Promise<void> {
    raiz().querySelector<HTMLButtonElement>('[data-guardar]')!.click();
    await asentar(fixture);
  }

  it('la ventana no está hasta que se pulsa el botón', async () => {
    montar();
    expect(ventana()).toBeNull();

    await abrir();

    expect(ventana()).not.toBeNull();
    expect(ventana()!.getAttribute('role')).toBe('dialog');
    expect(ventana()!.getAttribute('aria-modal')).toBe('true');
  });

  it('se abre con los datos actuales, y lo que dice qué máquina es no se puede escribir', async () => {
    montar();
    await abrir();

    expect(campo('editar-placa').value).toBe('INV-00318');
    expect(campo('editar-proveedor').value).toBe('Proveedor de Ejemplo S.A.S.');
    expect(campo('editar-fecha').value).toBe('2019-02-12');
    expect(campo('editar-valor').value).toBe('12500000');
    expect(texto(ventana())).toContain('Marca de ejemplo · MX-300');
    expect(texto(raiz().querySelector('[data-serie]'))).toBe('SN-2041-7788');
    // Una serie real no tiene campo: no se corrige.
    expect(raiz().querySelector('#editar-serie')).toBeNull();
  });

  it('el foco entra en el primer campo al abrir', async () => {
    montar();
    await abrir();

    expect(document.activeElement).toBe(campo('editar-placa'));
  });

  it('guarda lo corregido, vacía la placa si se deja vacía, y cierra', async () => {
    montar();
    await abrir();
    await escribir('editar-placa', '   ');
    await escribir('editar-proveedor', '  Otro proveedor  ');
    await escribir('editar-valor', '9800000');
    await guardar();

    const peticion = http.expectOne({ method: 'PATCH', url: URL });
    // La placa vacía viaja vacía, que es como el servidor la borra; la serie real no viaja.
    expect(peticion.request.body).toEqual({
      numeroInventario: '',
      proveedor: 'Otro proveedor',
      fechaCompra: '2019-02-12',
      valorCompra: 9800000,
    });
    peticion.flush({ id: ID });
    await asentar(fixture);

    expect(ventana()).toBeNull();
    expect(document.activeElement).toBe(raiz().querySelector('[data-editar-equipo]'));
  });

  it('la fecha y el valor ya anotados no se pueden dejar vacíos: el servidor no los borra', async () => {
    montar();
    await abrir();
    await escribir('editar-fecha', '');
    await escribir('editar-valor', '');
    await guardar();

    http.expectNone({ method: 'PATCH', url: URL });
    expect(texto(raiz().querySelector('[data-error-fecha]'))).toBe(
      'La fecha de compra ya anotada se corrige, pero no se borra.',
    );
    expect(texto(raiz().querySelector('[data-error-valor]'))).toBe(
      'El valor de compra ya anotado se corrige, pero no se borra.',
    );
  });

  it('sin fecha ni valor anotados, dejarlos vacíos es no mandarlos', async () => {
    montar({
      ...HOJA,
      identificacion: { ...HOJA.identificacion, fechaCompra: undefined, valorCompra: undefined },
    });
    await abrir();
    await guardar();

    const peticion = http.expectOne({ method: 'PATCH', url: URL });
    expect(peticion.request.body).toEqual({
      numeroInventario: 'INV-00318',
      proveedor: 'Proveedor de Ejemplo S.A.S.',
    });
    peticion.flush({ id: ID });
    await asentar(fixture);
  });

  it('un equipo no se compró en el futuro, ni costó un valor negativo', async () => {
    montar();
    await abrir();
    await escribir('editar-fecha', '2026-12-06');
    await escribir('editar-valor', '-5');
    await guardar();

    http.expectNone({ method: 'PATCH', url: URL });
    expect(texto(raiz().querySelector('[data-error-fecha]'))).toBe(
      'Un equipo no se compró en el futuro.',
    );
    expect(texto(raiz().querySelector('[data-error-valor]'))).toBe(
      'El valor es en pesos enteros y no puede ser negativo.',
    );
  });

  it('con serie provisional pide la de la placa, y la manda recortada', async () => {
    montar({ ...HOJA, identificacion: { ...HOJA.identificacion, serie: 'P:7A3E91' } });
    await abrir();

    expect(texto(ventana())).toContain('Serie provisional · P:7A3E91');
    expect(document.activeElement).toBe(campo('editar-serie'));
    await escribir('editar-serie', '  SN-9001  ');
    await guardar();

    const peticion = http.expectOne({ method: 'PATCH', url: URL });
    expect(peticion.request.body.serie).toBe('SN-9001');
    peticion.flush({ id: ID });
    await asentar(fixture);
  });

  it('una serie que empieza por «P:» no se acepta, y vacía se queda la provisional', async () => {
    montar({ ...HOJA, identificacion: { ...HOJA.identificacion, serie: 'P:7A3E91' } });
    await abrir();
    await escribir('editar-serie', 'p:123');
    await guardar();

    http.expectNone({ method: 'PATCH', url: URL });
    expect(texto(ventana())).toContain('Una serie no puede empezar por «P:»');

    await escribir('editar-serie', '');
    await guardar();
    const peticion = http.expectOne({ method: 'PATCH', url: URL });
    expect('serie' in peticion.request.body).toBe(false);
    peticion.flush({ id: ID });
    await asentar(fixture);
  });

  it('cancelar, la equis y Escape cierran sin mandar nada', async () => {
    montar();
    await abrir();
    raiz().querySelector<HTMLButtonElement>('[data-cancelar]')!.click();
    await asentar(fixture);
    expect(ventana()).toBeNull();

    await abrir();
    raiz().querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
    await asentar(fixture);
    expect(ventana()).toBeNull();

    await abrir();
    ventana()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    await asentar(fixture);
    expect(ventana()).toBeNull();
    http.expectNone({ method: 'PATCH', url: URL });
  });

  it('si el servidor lo rechaza, la ventana sigue abierta y lo dice', async () => {
    montar();
    await abrir();
    await guardar();

    http
      .expectOne({ method: 'PATCH', url: URL })
      .flush(
        { code: 'ERR_EQUIPMENT_001', message: 'Datos inválidos' },
        { status: 400, statusText: 'Bad Request' },
      );
    await asentar(fixture);

    expect(ventana()).not.toBeNull();
    expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
  });

  it('al volver a abrir, lo escrito y no guardado se descarta', async () => {
    montar();
    await abrir();
    await escribir('editar-placa', 'X-1');
    raiz().querySelector<HTMLButtonElement>('[data-cancelar]')!.click();
    await asentar(fixture);

    await abrir();

    expect(campo('editar-placa').value).toBe('INV-00318');
  });
});

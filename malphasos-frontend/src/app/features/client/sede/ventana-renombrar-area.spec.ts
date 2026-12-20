import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { asentar } from '../../../../testing/pantalla';
import {
  botonDe,
  esperarPieAlFondo,
  esperarPieDeTinta,
  pieDeTinta,
} from '../../../../testing/pie-de-ventana';
import { esperarCampoYLuegoElPie } from '../../../../testing/orden-del-pie';
import { VentanaRenombrarArea } from './ventana-renombrar-area';

const URL_AREA = 'http://localhost:8081/v1/api/service-areas/a1';

/** «Renombrar» un área en una ventana pequeña (2026-12-18, cambio 13, maqueta «Sede-Renombrar»). */
describe('Ventana de renombrar un área', () => {
  let fixture: ComponentFixture<VentanaRenombrarArea>;
  let http: HttpTestingController;
  let cerrada: number;
  let renombrada: number;

  async function abrir(equipos: number | null = 34): Promise<void> {
    TestBed.configureTestingModule({ providers: proveerApiSimulado() });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(VentanaRenombrarArea);
    fixture.componentRef.setInput('id', 'a1');
    fixture.componentRef.setInput('nombre', 'Urgencias');
    fixture.componentRef.setInput('equipos', equipos);
    fixture.componentRef.setInput('deDonde', 'Sede principal · Clínica de ejemplo S.A.S.');
    cerrada = 0;
    renombrada = 0;
    fixture.componentInstance.cerrar.subscribe(() => (cerrada += 1));
    fixture.componentInstance.renombrada.subscribe(() => (renombrada += 1));
    fixture.detectChanges();
    await asentar(fixture);
  }

  const raiz = () => fixture.nativeElement as HTMLElement;
  const campo = () => raiz().querySelector<HTMLInputElement>('#nombre-del-area')!;

  function escribir(valor: string): void {
    campo().value = valor;
    campo().dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  async function guardar(): Promise<void> {
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await asentar(fixture);
  }

  afterEach(() => http.verify());

  it('llega con el nombre de hoy puesto, y dice que sus equipos se quedan', async () => {
    await abrir();

    expect(campo().value).toBe('Urgencias');
    expect(campo().getAttribute('aria-required')).toBe('true');
    expect(raiz().querySelector('[data-de-donde]')?.textContent?.trim()).toBe(
      'Sede principal · Clínica de ejemplo S.A.S.',
    );
    expect(raiz().querySelector('[data-ayuda]')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
      'Hasta 50 caracteres. Hoy se llama Urgencias. Sus 34 equipos y sus hojas de vida siguen en el área, con el nombre nuevo.',
    );
  });

  it('sin saber cuántos equipos tiene, no inventa la cuenta', async () => {
    await abrir(null);

    expect(raiz().querySelector('[data-ayuda]')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
      'Hasta 50 caracteres. Hoy se llama Urgencias.',
    );
  });

  it('manda el nombre nuevo a la ruta del área y avisa de que se renombró', async () => {
    await abrir();
    escribir('Urgencias adultos');
    await guardar();

    const cambio = http.expectOne({ method: 'PATCH', url: URL_AREA });
    expect(cambio.request.body).toEqual({ nombre: 'Urgencias adultos' });
    cambio.flush({ id: 'a1' });
    await asentar(fixture);

    expect(renombrada).toBe(1);
  });

  it('el nombre viaja sin los espacios de alrededor (QA)', async () => {
    await abrir();
    escribir('  Urgencias adultos  ');
    await guardar();

    const cambio = http.expectOne({ method: 'PATCH', url: URL_AREA });
    expect(cambio.request.body).toEqual({ nombre: 'Urgencias adultos' });
    cambio.flush({ id: 'a1' });
    await asentar(fixture);
  });

  it('un nombre de 51 caracteres no llega al servidor; uno de 50 sí (QA)', async () => {
    await abrir();
    escribir('A'.repeat(51));
    await guardar();
    http.expectNone({ method: 'PATCH', url: URL_AREA });

    escribir('A'.repeat(50));
    await guardar();
    http.expectOne({ method: 'PATCH', url: URL_AREA }).flush({ id: 'a1' });
    await asentar(fixture);
  });

  it('un nombre vacío o de espacios no llega al servidor, y lo dice', async () => {
    await abrir();
    escribir('   ');
    await guardar();

    http.expectNone({ method: 'PATCH', url: URL_AREA });
    expect(campo().getAttribute('aria-invalid')).toBe('true');
    expect(raiz().textContent).toContain('El nombre del área es obligatorio');
  });

  it('el pie es de tinta: «Cancelar» claro con la X y «Guardar cambios» en rojo con el disquete', async () => {
    await abrir();

    esperarPieDeTinta(raiz(), {
      principal: 'Guardar cambios',
      claros: ['Cancelar'],
      disquete: true,
      iconos: { Cancelar: 'x', 'Guardar cambios': 'disquete' },
    });
    esperarPieAlFondo(pieDeTinta(raiz(), 'Guardar cambios'));
    // Dentro del formulario: el atrapa-foco pone sus dos anclas fuera de él, al principio y al final.
    esperarCampoYLuegoElPie(raiz().querySelector('form')!, campo(), [
      botonDe(raiz(), 'Cancelar'),
      botonDe(raiz(), 'Guardar cambios'),
    ]);
    botonDe(raiz(), 'Cancelar').click();
    expect(cerrada).toBe(1);
  });

  it('mientras guarda no se cierra ni manda dos veces, y el botón no suelta el foco', async () => {
    await abrir();
    await guardar();
    const guardando = http.expectOne({ method: 'PATCH', url: URL_AREA });

    expect(botonDe(raiz(), 'Guardando…').getAttribute('aria-disabled')).toBe('true');
    expect(botonDe(raiz(), 'Guardando…').hasAttribute('disabled')).toBe(false);
    await guardar();
    raiz()
      .querySelector('[role="dialog"]')!
      .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    botonDe(raiz(), 'Cancelar').click();
    expect(cerrada).toBe(0);
    expect(botonDe(raiz(), 'Cancelar').getAttribute('aria-disabled')).toBe('true');

    guardando.flush({ id: 'a1' });
    await asentar(fixture);
  });

  it('lo que el servidor rechaza sale entre el cuerpo y el pie, y la ventana sigue abierta', async () => {
    await abrir();
    await guardar();
    http
      .expectOne({ method: 'PATCH', url: URL_AREA })
      .flush({ code: 'ERR_CLIENT_003', details: [] }, { status: 404, statusText: 'Not Found' });
    await asentar(fixture);

    const aviso = raiz().querySelector<HTMLElement>('[role="alert"]')!;
    expect(aviso.textContent).toContain('Esa área de servicio no existe o fue cerrada.');
    expect(aviso.nextElementSibling).toBe(pieDeTinta(raiz(), 'Guardar cambios'));
    expect(aviso.className.split(' ')).toEqual(
      expect.arrayContaining(['max-h-[35dvh]', 'overflow-y-auto', 'shrink-0']),
    );
    expect(renombrada).toBe(0);
  });
});

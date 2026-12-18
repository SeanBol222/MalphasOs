import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar } from '../../../../testing/pantalla';
import { esperarPieAlFondo, pieDeTinta } from '../../../../testing/pie-de-ventana';
import { ClaseDeAlta } from './nueva-persona';
import { VentanaNuevaPersona } from './ventana-nueva-persona';

const ID_CLIENTE = '33333333-3333-3333-3333-333333333333';
const URL_CLIENTE = `http://localhost:8081/v1/api/clients/${ID_CLIENTE}`;

/** Las tres altas en una ventana sobre la lista (2026-12-18, cambio 4). */
describe('La ventana de un alta de persona', () => {
  let fixture: ComponentFixture<VentanaNuevaPersona>;
  let http: HttpTestingController;
  let cerrada: ReturnType<typeof vi.fn<() => void>>;

  function montar(clase: ClaseDeAlta, cliente?: string): void {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({
          autoridades: ['super.person.write', 'person.write', 'client.read', 'client.write'],
        }),
        provideRouter([]),
      ],
    });
    fixture = TestBed.createComponent(VentanaNuevaPersona);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('clase', clase);
    if (cliente) {
      fixture.componentRef.setInput('cliente', cliente);
    }
    cerrada = vi.fn<() => void>();
    fixture.componentInstance.cerrar.subscribe(cerrada);
    fixture.detectChanges();
  }

  afterEach(() => http?.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const dialogo = () => raiz().querySelector<HTMLElement>('[role="dialog"]')!;

  it('es un diálogo modal con el título de su alta, y el foco entra por la equis', async () => {
    montar('administrador');
    await asentar(fixture);

    expect(dialogo().getAttribute('aria-modal')).toBe('true');
    const titulo = raiz().querySelector(`#${dialogo().getAttribute('aria-labelledby')}`);
    expect(titulo?.textContent?.trim()).toBe('Registrar administrador');
    expect(document.activeElement?.getAttribute('aria-label')).toBe('Cerrar');
  });

  it('lleva el filo rojo arriba y, en un teléfono, ocupa la pantalla', () => {
    montar('ingeniero');

    expect([...dialogo().classList]).toEqual(
      expect.arrayContaining(['border-t-4', 'border-accent-700', 'max-md:h-full']),
    );
  });

  it('el pie de tinta queda al fondo de la ventana', async () => {
    montar('ingeniero');
    await asentar(fixture);

    esperarPieAlFondo(pieDeTinta(raiz(), 'Registrar ingeniero'));
  });

  it('la equis y Escape la cierran', () => {
    montar('ingeniero');

    raiz().querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
    dialogo().dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));

    expect(cerrada).toHaveBeenCalledTimes(2);
  });

  it('Escape en una lista de sugerencias abierta no cierra la ventana: cierra la lista', () => {
    montar('ingeniero');
    const desplegado = document.createElement('input');
    desplegado.setAttribute('aria-expanded', 'true');
    dialogo().appendChild(desplegado);

    desplegado.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));

    expect(cerrada).not.toHaveBeenCalled();
  });

  it('con un cliente ya puesto —desde su ficha— el supervisor nace con él, con candado', async () => {
    montar('supervisor', ID_CLIENTE);
    await asentar(fixture);
    http.expectOne(URL_CLIENTE).flush({ id: ID_CLIENTE, razonSocial: 'Hospital Central' });
    await asentar(fixture);

    expect(raiz().querySelector('[data-cliente-puesto]')?.textContent?.trim()).toBe(
      'Hospital Central',
    );
    expect(raiz().querySelector('#clienteElegido')).toBeNull();
  });
});

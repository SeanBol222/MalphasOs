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
const URL_PERSONAS = 'http://localhost:8081/v1/api/persons';

/** Lo que responde un alta: la persona, su usuario y una contraseña de prueba, que no es de nadie. */
const CREDENCIALES = {
  persona: { identificador: 'p9', primerNombre: 'Grace', primerApellido: 'Hopper' },
  nombreUsuario: 'ghopper',
  passwordTemporal: 'Abcd-Efgh-Jkmn-Pqrs',
};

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

  function escribir(id: string, valor: string): void {
    const control = raiz().querySelector<HTMLInputElement>(`#${id}`)!;
    control.value = valor;
    control.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  function escape(): void {
    dialogo().dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    fixture.detectChanges();
  }

  function pulsarEnElPie(texto: string): HTMLButtonElement {
    const boton = [...raiz().querySelectorAll<HTMLButtonElement>('.pie-de-ventana button')].find(
      (b) => b.textContent?.trim() === texto,
    )!;
    boton.click();
    fixture.detectChanges();

    return boton;
  }

  /** Un supervisor con su cliente ya puesto, enviado y con el alta en vuelo, sin responder. */
  async function registrarSupervisorSinResponder(): Promise<void> {
    montar('supervisor', ID_CLIENTE);
    await asentar(fixture);
    http.expectOne(URL_CLIENTE).flush({ id: ID_CLIENTE, razonSocial: 'Hospital Central' });
    await asentar(fixture);
    escribir('cedula', '1010101010');
    escribir('primerNombre', 'Grace');
    escribir('primerApellido', 'Hopper');
    escribir('nombreUsuario', 'ghopper');
    escribir('correo-0', 'grace@armada.mil');
    await asentar(fixture);
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await asentar(fixture);
  }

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

  describe('Mientras registra no se cierra (revisión, 2026-12-18)', () => {
    it('ni Escape, ni la equis, ni «Cancelar»; al responder, se nombra y se ve la contraseña', async () => {
      await registrarSupervisorSinResponder();
      const alta = http.expectOne(`${URL_PERSONAS}/supervisors`);

      escape();
      raiz().querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
      const cancelar = pulsarEnElPie('Cancelar');

      expect(cerrada).not.toHaveBeenCalled();
      expect(cancelar.getAttribute('aria-disabled')).toBe('true');
      expect(raiz().querySelector('[data-cerrar]')!.getAttribute('aria-disabled')).toBe('true');

      alta.flush(CREDENCIALES);
      await asentar(fixture);
      // El nombramiento también está en vuelo: la equis sigue sin cerrar.
      raiz().querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
      expect(cerrada).not.toHaveBeenCalled();

      const nombramiento = http.expectOne(`${URL_CLIENTE}/supervisors/p9`);
      expect(nombramiento.request.method).toBe('POST');
      nombramiento.flush({ id: ID_CLIENTE });
      await asentar(fixture);
      http
        .match(URL_CLIENTE)
        .forEach((p) => p.flush({ id: ID_CLIENTE, razonSocial: 'Hospital Central' }));
      await asentar(fixture);

      expect(raiz().querySelector('[data-registrada]')?.textContent).toContain('ghopper');
      expect(raiz().querySelector('[data-contrasena-generada]')).not.toBeNull();
      expect(cerrada).not.toHaveBeenCalled();
      expect(raiz().querySelector('[data-cerrar]')!.hasAttribute('aria-disabled')).toBe(false);
    });
  });

  it('con la contraseña a la vista, Escape no la cierra; la equis y «Listo» sí', async () => {
    await registrarSupervisorSinResponder();
    http.expectOne(`${URL_PERSONAS}/supervisors`).flush(CREDENCIALES);
    await asentar(fixture);
    http.expectOne(`${URL_CLIENTE}/supervisors/p9`).flush({ id: ID_CLIENTE });
    await asentar(fixture);
    http
      .match(URL_CLIENTE)
      .forEach((p) => p.flush({ id: ID_CLIENTE, razonSocial: 'Hospital Central' }));
    await asentar(fixture);

    escape();
    expect(cerrada).not.toHaveBeenCalled();
    expect(raiz().querySelector('[data-contrasena-generada]')).not.toBeNull();

    raiz().querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
    expect(cerrada).toHaveBeenCalledTimes(1);

    [...raiz().querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.trim() === 'Listo')!
      .click();
    expect(cerrada).toHaveBeenCalledTimes(2);
  });
});

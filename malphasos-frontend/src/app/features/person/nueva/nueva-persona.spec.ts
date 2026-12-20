import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import {
  asentar,
  elegirEnBuscador,
  escribirEnBuscador,
  sugerenciasDe,
} from '../../../../testing/pantalla';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { vigilarAlmacenes } from '../../../../testing/almacenes-vigilados';
import { botonDe, esperarPieAlFondo, esperarPieDeTinta } from '../../../../testing/pie-de-ventana';
import { botonPorDefecto, esperarCampoYLuegoElPie } from '../../../../testing/orden-del-pie';
import { ClaseDeAlta, NuevaPersona } from './nueva-persona';

const URL = 'http://localhost:8081/v1/api/persons';
const ID_CLIENTE = '33333333-3333-3333-3333-333333333333';
const URL_CLIENTE = `http://localhost:8081/v1/api/clients/${ID_CLIENTE}`;
const URL_CLIENTES = 'http://localhost:8081/v1/api/clients';

const CLIENTES = [
  { id: 'c-retirado', razonSocial: 'Clínica Cerrada', estadoActivo: false },
  { id: ID_CLIENTE, razonSocial: 'Hospital Central', estadoActivo: true },
  { id: 'c-otro', razonSocial: 'Laboratorio Sur', estadoActivo: true },
];

/** Lo que responde un alta desde el 2026-12-18: la persona, su usuario y la contraseña generada. */
const CREDENCIALES = {
  persona: { identificador: 'p9', primerNombre: 'Grace', primerApellido: 'Hopper' },
  nombreUsuario: 'ghopper',
  passwordTemporal: 'Abcd-Efgh-Jkmn-Pqrs',
};

@Component({ selector: 'app-listado-falso', template: '' })
class ListadoFalso {}

describe('Alta de una persona', () => {
  let fixture: ComponentFixture<NuevaPersona>;
  let http: HttpTestingController;

  function montar(
    clase: ClaseDeAlta,
    cliente?: string,
    autoridades: readonly string[] = ['super.person.write', 'person.write'],
    enVentana = false,
  ): void {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades }),
        provideRouter([
          { path: 'personas', component: ListadoFalso },
          { path: 'clientes/:id', component: ListadoFalso },
        ]),
      ],
    });
    fixture = TestBed.createComponent(NuevaPersona);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('clase', clase);
    if (cliente) {
      fixture.componentRef.setInput('cliente', cliente);
    }
    fixture.componentRef.setInput('enVentana', enVentana);
    fixture.detectChanges();
  }

  afterEach(() => http?.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';
  const campo = (id: string) => raiz().querySelector<HTMLInputElement>(`#${id}`);

  /** La contraseña, destapándola con «Mostrar»: desde el 2026-12-18 nace tapada. */
  function contrasenaDestapada(): string | undefined {
    const mostrar = raiz().querySelector<HTMLButtonElement>('[data-mostrar]');

    if (mostrar?.textContent?.trim() === 'Mostrar') {
      mostrar.click();
      fixture.detectChanges();
    }

    return raiz().querySelector('[data-contrasena]')?.textContent?.trim();
  }

  function escribir(id: string, valor: string): void {
    const control = campo(id)!;
    control.value = valor;
    control.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  function elegir(id: string, valor: string): void {
    const control = raiz().querySelector<HTMLSelectElement>(`#${id}`)!;
    control.value = valor;
    control.dispatchEvent(new Event('change'));
    fixture.detectChanges();
  }

  /** «Listo», al final de un alta: cierra lo que enseña la contraseña. */
  function listo(): void {
    [...raiz().querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Listo')!.click();
    fixture.detectChanges();
  }

  function enviar(): void {
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
  }

  /** Lo mínimo que cualquiera de las tres altas necesita, sin la cuenta. */
  function rellenarLoComun(): void {
    escribir('cedula', '1010101010');
    escribir('primerNombre', 'Grace');
    escribir('primerApellido', 'Hopper');
  }

  it('las tres altas piden cuenta, también la del supervisor (V53): ninguna puerta deja a nadie sin usuario', () => {
    for (const clase of ['ingeniero', 'administrador', 'supervisor'] as const) {
      TestBed.resetTestingModule();
      montar(clase);

      expect(campo('nombreUsuario'), clase).not.toBeNull();
      // La contraseña no se escribe desde el 2026-12-18: la genera el servidor.
      expect(raiz().querySelector('input[type="password"]'), clase).toBeNull();
      // Y ninguna ofrece elegir el tipo: lo dice la ruta.
      expect(raiz().querySelectorAll('select'), clase).toHaveLength(0);
    }
  });

  it('el alta de un ingeniero va a su propia ruta y no manda el tipo en el cuerpo', async () => {
    // El tipo lo dice la ruta. Si viajara en el cuerpo, se podría pedir «ingeniero» y mandar «ADMIN».
    montar('ingeniero');
    rellenarLoComun();
    escribir('nombreUsuario', 'ghopper');
    escribir('correo-0', 'grace@armada.mil');

    enviar();
    await asentar(fixture);

    const peticion = http.expectOne(`${URL}/engineers`);
    expect(peticion.request.method).toBe('POST');
    expect(peticion.request.body.tipoPersona).toBeUndefined();
    expect(peticion.request.body.nombreUsuario).toBe('ghopper');
    expect(peticion.request.body.emailPersonList).toEqual([{ correoPersona: 'grace@armada.mil' }]);
    expect(peticion.request.body.password).toBeUndefined();
    peticion.flush(CREDENCIALES);
    await asentar(fixture);
  });

  it('sin correo no se registra a alguien con cuenta: con él se crea el usuario', async () => {
    montar('administrador');
    rellenarLoComun();
    escribir('nombreUsuario', 'jefe');

    enviar();
    await asentar(fixture);

    // Ni una peticion: el formulario se detiene antes.
    http.expectNone(`${URL}/admins`);
  });

  it('los campos opcionales vacíos se mandan ausentes, no en blanco', async () => {
    // Una cadena vacía no es «no tiene segundo nombre», es un segundo nombre en blanco.
    montar('supervisor');
    rellenarLoComun();
    escribir('nombreUsuario', 'ghopper');
    escribir('correo-0', 'grace@armada.mil');

    enviar();
    await asentar(fixture);

    const peticion = http.expectOne(`${URL}/supervisors`);
    expect(peticion.request.body.segundoNombre).toBeUndefined();
    expect(peticion.request.body.segundoApellido).toBeUndefined();
    expect(peticion.request.body.phonePersonList).toEqual([]);
    peticion.flush(CREDENCIALES);
    await asentar(fixture);
  });

  it('el alta de un ingeniero no ofrece cliente ni cargo: solo supervisa la gente del cliente', async () => {
    montar('ingeniero', undefined, [
      'super.person.write',
      'person.write',
      'client.read',
      'client.write',
    ]);
    fixture.detectChanges();

    expect(raiz().querySelector('#clienteElegido')).toBeNull();
    expect(campo('cargo')).toBeNull();
    http.expectNone(URL_CLIENTES);
  });

  it('un nombre de usuario repetido se explica con el mensaje del catálogo', async () => {
    // Es un error de Keycloak, no del dato: se arregla cambiando el nombre, y el mensaje lo dice.
    montar('ingeniero');
    rellenarLoComun();
    escribir('nombreUsuario', 'ghopper');
    escribir('correo-0', 'grace@armada.mil');
    enviar();
    await asentar(fixture);

    http
      .expectOne(`${URL}/engineers`)
      .flush(
        { code: 'ERR_KEYCLOAK_001', message: 'Keycloak user already exists' },
        { status: 409, statusText: 'Conflict' },
      );
    await asentar(fixture);

    expect(texto()).toContain('ya existe en el sistema de acceso');
    expect(texto()).not.toContain('Keycloak user already exists');
  });

  it('al registrar enseña una vez el usuario y la contraseña generada, y «Listo» vuelve al listado', async () => {
    montar('administrador');
    const viaje = vi.spyOn(TestBed.inject(Router), 'navigate');
    rellenarLoComun();
    escribir('nombreUsuario', 'jefe');
    escribir('correo-0', 'jefe@casa.local');
    enviar();
    await asentar(fixture);

    http.expectOne(`${URL}/admins`).flush(CREDENCIALES);
    await asentar(fixture);

    // No se va sola: la contraseña solo se enseña aquí, una vez.
    expect(viaje).not.toHaveBeenCalled();
    // Nace tapada: hasta «Mostrar» no está en el DOM.
    expect(raiz().innerHTML).not.toContain('Abcd-Efgh-Jkmn-Pqrs');
    expect(contrasenaDestapada()).toBe('Abcd-Efgh-Jkmn-Pqrs');
    expect(texto()).toContain('ghopper');
    expect(raiz().querySelector('form')).toBeNull();

    listo();

    expect(viaje).toHaveBeenCalledWith(['/personas']);
    expect(raiz().querySelector('[data-contrasena-generada]')).toBeNull();
  });

  describe('Un supervisor se registra para un cliente', () => {
    // Sin nombrarlo, su cuenta entra y no ve nada: el filtrado por dueño lo acota a sus clientes.
    function rellenarConCuenta(): void {
      rellenarLoComun();
      escribir('nombreUsuario', 'ghopper');
      escribir('correo-0', 'grace@armada.mil');
    }

    it('entrando desde la ficha dice de qué cliente, lo nombra al crearlo y vuelve a la ficha', async () => {
      montar('supervisor', ID_CLIENTE);
      const viaje = vi.spyOn(TestBed.inject(Router), 'navigate');
      await asentar(fixture);
      http.expectOne(URL_CLIENTE).flush({ id: ID_CLIENTE, razonSocial: 'Hospital Central' });
      await asentar(fixture);

      expect(texto()).toContain('Se nombrará supervisor de Hospital Central');

      rellenarConCuenta();
      escribir('cargo', '  Ingeniero biomédico ');
      enviar();
      await asentar(fixture);
      http.expectOne(`${URL}/supervisors`).flush(CREDENCIALES);
      await asentar(fixture);

      // Hasta que no se nombra no se sale: salir antes dejaba la cuenta sin nada que ver.
      expect(viaje).not.toHaveBeenCalled();
      const nombramiento = http.expectOne(`${URL_CLIENTE}/supervisors/p9`);
      expect(nombramiento.request.method).toBe('POST');
      // El cargo viaja con el nombramiento, recortado: es como sale en los documentos.
      expect(nombramiento.request.body).toEqual({ cargo: 'Ingeniero biomédico' });
      nombramiento.flush({ id: ID_CLIENTE, supervisores: [{ idPersona: 'p9' }] });
      await asentar(fixture);
      // Nombrar invalida la ficha del cliente, y la mutación espera a tenerla antes de resolverse.
      http
        .match(URL_CLIENTE)
        .forEach((p) => p.flush({ id: ID_CLIENTE, razonSocial: 'Hospital Central' }));
      await asentar(fixture);
      listo();

      expect(viaje).toHaveBeenCalledWith(['/clientes', ID_CLIENTE]);
    });

    it('si no se pudo nombrar, dice que la persona ya existe y no deja registrarla otra vez', async () => {
      // Son dos llamadas sin transacción: reenviar el formulario crearía a la misma persona dos veces.
      montar('supervisor', ID_CLIENTE);
      const viaje = vi.spyOn(TestBed.inject(Router), 'navigate');
      await asentar(fixture);
      http.expectOne(URL_CLIENTE).flush({ id: ID_CLIENTE, razonSocial: 'Hospital Central' });
      rellenarConCuenta();
      enviar();
      await asentar(fixture);
      http.expectOne(`${URL}/supervisors`).flush(CREDENCIALES);
      await asentar(fixture);

      http
        .expectOne(`${URL_CLIENTE}/supervisors/p9`)
        .flush({ code: 'ERR_CLIENT_001' }, { status: 500, statusText: 'Server Error' });
      await asentar(fixture);

      expect(texto()).toContain('La persona quedó registrada');
      expect(viaje).not.toHaveBeenCalled();
      expect(raiz().querySelector('button[type="submit"]')).toBeNull();
      // Ya tiene cuenta: su contraseña se enseña igual, o se perdería.
      expect(contrasenaDestapada()).toBe('Abcd-Efgh-Jkmn-Pqrs');
      expect(
        raiz().querySelector(`a[href="/clientes/${ID_CLIENTE}"]`),
        'enlaza la ficha para nombrarla desde ahí',
      ).not.toBeNull();
    });

    it('sin cliente en la ruta se registra como siempre y vuelve al listado', async () => {
      montar('supervisor');
      const viaje = vi.spyOn(TestBed.inject(Router), 'navigate');
      rellenarConCuenta();
      enviar();
      await asentar(fixture);

      http.expectOne(`${URL}/supervisors`).flush(CREDENCIALES);
      await asentar(fixture);

      http.expectNone((r) => r.url.includes('/clients/'));
      listo();
      expect(viaje).toHaveBeenCalledWith(['/personas']);
    });

    it('el cliente de la ruta no cuenta en otra alta: a un ingeniero no se le nombra supervisor', async () => {
      montar('ingeniero', ID_CLIENTE);
      rellenarConCuenta();
      enviar();
      await asentar(fixture);

      http.expectOne(`${URL}/engineers`).flush(CREDENCIALES);
      await asentar(fixture);

      http.expectNone((r) => r.url.includes('/clients/'));
      expect(texto()).not.toContain('Se nombrará supervisor');
    });
  });

  describe('El supervisor elige su cliente desde el listado (2026-10-26)', () => {
    const QUIEN_NOMBRA = ['person.write', 'client.read', 'client.write'];

    it('elegido, se le nombra al crearlo y se vuelve a la ficha del cliente', async () => {
      montar('supervisor', undefined, QUIEN_NOMBRA);
      const viaje = vi.spyOn(TestBed.inject(Router), 'navigate');
      await asentar(fixture);
      http.expectOne(URL_CLIENTES).flush(CLIENTES);
      await asentar(fixture);

      // Se predice escribiendo, y un cliente retirado no admite supervisores nuevos.
      await escribirEnBuscador(fixture, 'clienteElegido', 'a');
      expect(sugerenciasDe(fixture, 'clienteElegido')).toEqual([
        'Hospital Central',
        'Laboratorio Sur',
      ]);

      rellenarLoComun();
      escribir('nombreUsuario', 'ghopper');
      escribir('correo-0', 'grace@armada.mil');
      await elegirEnBuscador(fixture, 'clienteElegido', 'Hospital Central');
      enviar();
      await asentar(fixture);
      http.expectOne(`${URL}/supervisors`).flush(CREDENCIALES);
      await asentar(fixture);

      http.expectOne(`${URL_CLIENTE}/supervisors/p9`).flush({ id: ID_CLIENTE });
      await asentar(fixture);
      http.match(URL_CLIENTES).forEach((p) => p.flush(CLIENTES));
      await asentar(fixture);
      listo();

      expect(viaje).toHaveBeenCalledWith(['/clientes', ID_CLIENTE]);
    });

    it('un cliente que no existe se dice y no deja registrar: no se guarda sin él a escondidas', async () => {
      montar('supervisor', undefined, QUIEN_NOMBRA);
      await asentar(fixture);
      http.expectOne(URL_CLIENTES).flush(CLIENTES);
      await asentar(fixture);
      rellenarLoComun();
      escribir('nombreUsuario', 'ghopper');
      escribir('correo-0', 'grace@armada.mil');
      await escribirEnBuscador(fixture, 'clienteElegido', 'Hospital Inventado');
      enviar();
      await asentar(fixture);

      expect(texto()).toContain('No hay ninguna opción con ese nombre');
      http.expectNone(`${URL}/supervisors`);
    });

    it('sin elegir, se registra sin nombrar y vuelve al listado', async () => {
      montar('supervisor', undefined, QUIEN_NOMBRA);
      const viaje = vi.spyOn(TestBed.inject(Router), 'navigate');
      await asentar(fixture);
      http.expectOne(URL_CLIENTES).flush(CLIENTES);
      rellenarLoComun();
      escribir('nombreUsuario', 'ghopper');
      escribir('correo-0', 'grace@armada.mil');
      enviar();
      await asentar(fixture);
      http.expectOne(`${URL}/supervisors`).flush(CREDENCIALES);
      await asentar(fixture);

      http.expectNone((r) => r.url.includes('/supervisors/'));
      listo();
      expect(viaje).toHaveBeenCalledWith(['/personas']);
    });

    it('quien no puede nombrar no ve el selector, ni se piden los clientes', async () => {
      montar('supervisor', undefined, ['person.write', 'client.read']);
      await asentar(fixture);

      expect(raiz().querySelector('#clienteElegido')).toBeNull();
      http.expectNone(URL_CLIENTES);
    });
  });
  describe('En bloques numerados, con el estado de cada uno (2026-12-18)', () => {
    const bloques = () =>
      [...raiz().querySelectorAll('section')].map((bloque) =>
        [
          bloque.querySelector('[aria-hidden="true"]')?.textContent?.trim(),
          bloque.querySelector('h3')?.textContent?.trim(),
          bloque.querySelector('[data-estado-bloque]')?.textContent?.trim(),
        ].join(' · '),
      );
    const registrarBoton = () => raiz().querySelector<HTMLButtonElement>('[data-registrar]')!;

    function rellenarTodo(): void {
      rellenarLoComun();
      escribir('nombreUsuario', 'ghopper');
      escribir('correo-0', 'grace@armada.mil');
    }

    it('cada bloque dice a la derecha lo que le falta, y «Completo» cuando está', async () => {
      montar('ingeniero');
      await asentar(fixture);

      expect(bloques()).toEqual([
        '1 · Quién es · Faltan la cédula, el primer nombre y el primer apellido',
        '2 · Cuenta de acceso · Falta el nombre de usuario',
        '3 · Contacto · Falta un correo',
      ]);

      escribir('cedula', '1010101010');
      escribir('primerNombre', 'Grace');
      await asentar(fixture);
      expect(bloques()[0]).toBe('1 · Quién es · Falta el primer apellido');

      rellenarTodo();
      await asentar(fixture);
      expect(bloques()).toEqual([
        '1 · Quién es · Completo',
        '2 · Cuenta de acceso · Completo',
        '3 · Contacto · Completo',
      ]);
    });

    it('lo que falta va en rojo; «Completo», no', async () => {
      montar('ingeniero');
      await asentar(fixture);
      const estado = (i: number) =>
        raiz().querySelectorAll('section')[i].querySelector('[data-estado-bloque]')!;

      expect(estado(1).className).toContain('text-accent-700');
      escribir('nombreUsuario', 'ghopper');
      await asentar(fixture);
      expect(estado(1).className).not.toContain('text-accent-700');
    });

    it('un correo mal escrito lo dice su bloque', async () => {
      montar('ingeniero');
      escribir('correo-0', 'esto-no-es-un-correo');
      await asentar(fixture);

      expect(bloques()[2]).toBe('3 · Contacto · Un correo está mal escrito');
    });

    it('el supervisor con su cliente lleva cuatro: el del cliente es opcional', async () => {
      montar('supervisor', ID_CLIENTE);
      await asentar(fixture);
      http.expectOne(URL_CLIENTE).flush({ id: ID_CLIENTE, razonSocial: 'Hospital Central' });
      await asentar(fixture);

      expect(bloques().map((b) => b.split(' · ').slice(0, 2).join(' · '))).toEqual([
        '1 · Quién es',
        '2 · Cliente y cargo',
        '3 · Cuenta de acceso',
        '4 · Contacto',
      ]);
      expect(bloques()[1]).toBe('2 · Cliente y cargo · Opcional');
    });

    it('el cliente ya puesto se ve con candado y no se elige', async () => {
      montar('supervisor', ID_CLIENTE, ['person.write', 'client.read', 'client.write']);
      await asentar(fixture);
      http.expectOne(URL_CLIENTE).flush({ id: ID_CLIENTE, razonSocial: 'Hospital Central' });
      await asentar(fixture);

      const puesto = raiz().querySelector('[data-cliente-puesto]')!;
      expect(puesto.textContent?.trim()).toBe('Hospital Central');
      expect(puesto.querySelector('[data-icono="candado"]')).not.toBeNull();
      expect(raiz().querySelector('#clienteElegido')).toBeNull();
      http.expectNone(URL_CLIENTES);
    });

    it('el botón final se apaga hasta tener lo obligatorio', async () => {
      montar('ingeniero');
      await asentar(fixture);
      expect(registrarBoton().disabled).toBe(true);

      rellenarLoComun();
      escribir('nombreUsuario', 'ghopper');
      await asentar(fixture);
      expect(registrarBoton().disabled, 'aún sin correo').toBe(true);

      escribir('correo-0', 'grace@armada.mil');
      await asentar(fixture);
      expect(registrarBoton().disabled).toBe(false);
      expect(registrarBoton().textContent?.trim()).toBe('Registrar ingeniero');

      escribir('correo-0', 'mal');
      await asentar(fixture);
      expect(registrarBoton().disabled, 'con el correo mal escrito').toBe(true);
    });

    it('la contraseña no se escribe: un recuadro con candado dice que la genera el sistema', () => {
      montar('administrador');

      const recuadro = raiz().querySelector('[data-contrasena-del-sistema]')!;
      expect(recuadro.textContent?.trim()).toBe('La genera el sistema al registrar');
      expect(recuadro.querySelector('[data-icono="candado"]')).not.toBeNull();
      expect(raiz().querySelector('input[type="password"]')).toBeNull();
    });

    it('lo obligatorio lleva su asterisco y aria-required', () => {
      montar('ingeniero');

      for (const id of ['cedula', 'primerNombre', 'primerApellido', 'nombreUsuario', 'correo-0']) {
        expect(campo(id)!.getAttribute('aria-required'), id).toBe('true');
      }
      expect(campo('segundoNombre')!.hasAttribute('aria-required')).toBe(false);
    });

    it('«Registrar otra persona» vacía el formulario y olvida la contraseña', async () => {
      montar('ingeniero');
      rellenarTodo();
      enviar();
      await asentar(fixture);
      http.expectOne(`${URL}/engineers`).flush(CREDENCIALES);
      await asentar(fixture);

      [...raiz().querySelectorAll('button')]
        .find((b) => b.textContent?.trim() === 'Registrar otra persona')!
        .click();
      await asentar(fixture);

      expect(raiz().querySelector('[data-contrasena-generada]')).toBeNull();
      expect(texto()).not.toContain('Abcd-Efgh-Jkmn-Pqrs');
      expect(campo('cedula')!.value).toBe('');
      expect(campo('nombreUsuario')!.value).toBe('');
      expect(registrarBoton().disabled).toBe(true);
    });

    it('la contraseña del alta no se guarda en el navegador ni viaja en la dirección al terminar (R4, QA)', async () => {
      const almacenes = vigilarAlmacenes();

      try {
        // El supervisor nombrado en su cliente es el camino que navega al terminar, a la ficha del cliente.
        montar('supervisor', ID_CLIENTE);
        await asentar(fixture);
        http.expectOne(URL_CLIENTE).flush({ id: ID_CLIENTE, razonSocial: 'Hospital Central' });
        await asentar(fixture);
        const viaje = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
        rellenarTodo();
        enviar();
        await asentar(fixture);
        http.expectOne(`${URL}/supervisors`).flush(CREDENCIALES);
        await asentar(fixture);
        http.expectOne(`${URL_CLIENTE}/supervisors/p9`).flush({});
        await asentar(fixture);
        http
          .match(URL_CLIENTE)
          .forEach((p) => p.flush({ id: ID_CLIENTE, razonSocial: 'Hospital Central' }));
        await asentar(fixture);

        expect(contrasenaDestapada()).toBe('Abcd-Efgh-Jkmn-Pqrs');
        expect(almacenes.escrito()).not.toContain('Abcd-Efgh-Jkmn-Pqrs');

        listo();

        expect(viaje).toHaveBeenCalledWith(['/clientes', ID_CLIENTE]);
        expect(JSON.stringify(viaje.mock.calls)).not.toContain('Abcd');
        expect(almacenes.escrito()).not.toContain('Abcd-Efgh-Jkmn-Pqrs');
      } finally {
        almacenes.quitar();
      }
    });

    it('la contraseña del alta no se queda en la caché de mutaciones (R4)', async () => {
      montar('ingeniero');
      rellenarTodo();
      enviar();
      await asentar(fixture);
      http.expectOne(`${URL}/engineers`).flush(CREDENCIALES);
      await asentar(fixture);

      const guardadas = TestBed.inject(QueryClient)
        .getMutationCache()
        .getAll()
        .map((mutacion) => JSON.stringify(mutacion.state.data ?? null));
      expect(guardadas.filter((dato) => dato.includes('Abcd-Efgh-Jkmn-Pqrs'))).toEqual([]);
      expect(contrasenaDestapada()).toBe('Abcd-Efgh-Jkmn-Pqrs');
    });
  });

  describe('Dentro de una ventana (2026-12-18)', () => {
    function montarEnVentana(clase: ClaseDeAlta = 'supervisor'): void {
      montar(clase, undefined, ['super.person.write', 'person.write'], true);
    }

    it('el botón del pie también se apaga hasta tener lo obligatorio (QA)', async () => {
      // La prueba de los bloques mira la página; el pie de la ventana es otro botón, y quitarle el
      // apagado no rompía nada.
      montarEnVentana('ingeniero');
      await asentar(fixture);
      const boton = () =>
        raiz().querySelector<HTMLButtonElement>('.pie-de-ventana [data-registrar]')!;
      expect(boton().disabled).toBe(true);

      rellenarLoComun();
      escribir('nombreUsuario', 'ghopper');
      await asentar(fixture);
      expect(boton().disabled, 'aún sin correo').toBe(true);

      escribir('correo-0', 'grace@armada.mil');
      await asentar(fixture);
      expect(boton().disabled).toBe(false);
    });

    it('el pie es de tinta: «Cancelar» claro y el principal en rojo, cada uno con su icono', async () => {
      montarEnVentana();
      await asentar(fixture);

      const pie = esperarPieDeTinta(raiz(), {
        principal: 'Registrar supervisor',
        claros: ['Cancelar'],
        iconos: { Cancelar: 'x', 'Registrar supervisor': 'mas' },
      });
      esperarPieAlFondo(pie, raiz());
    });

    it('el tabulador pasa por los campos antes que por el pie, e Intro registra', async () => {
      montarEnVentana('ingeniero');
      await asentar(fixture);

      esperarCampoYLuegoElPie(raiz(), campo('cedula')!, [
        botonDe(raiz(), 'Cancelar'),
        botonDe(raiz(), 'Registrar ingeniero'),
      ]);
      expect(botonPorDefecto(raiz().querySelector('form')!)).toBe(
        botonDe(raiz(), 'Registrar ingeniero'),
      );
    });

    it('sin título propio: lo pone la ventana', () => {
      montarEnVentana();

      expect(raiz().querySelector('h1')).toBeNull();
    });

    it('«Cancelar» avisa a quien la abrió', async () => {
      montarEnVentana();
      const cancelado = vi.fn();
      fixture.componentInstance.cancelado.subscribe(cancelado);

      botonDe(raiz(), 'Cancelar').click();

      expect(cancelado).toHaveBeenCalledTimes(1);
    });

    it('mientras da de alta a un ingeniero, «Cancelar» no la cierra ni corta el alta (QA)', async () => {
      montarEnVentana('ingeniero');
      const cancelado = vi.fn();
      fixture.componentInstance.cancelado.subscribe(cancelado);
      rellenarLoComun();
      escribir('nombreUsuario', 'ghopper');
      escribir('correo-0', 'grace@armada.mil');
      enviar();
      await asentar(fixture);

      botonDe(raiz(), 'Cancelar').click();
      await asentar(fixture);

      expect(cancelado).not.toHaveBeenCalled();
      http
        .expectOne(`${URL}/engineers`)
        .flush({ code: 'ERR_KEYCLOAK_001' }, { status: 409, statusText: 'Conflict' });
      await asentar(fixture);
    });

    it('lo que rechaza el servidor va justo encima del pie, fuera de lo que se desplaza', async () => {
      montarEnVentana('ingeniero');
      rellenarLoComun();
      escribir('nombreUsuario', 'ghopper');
      escribir('correo-0', 'grace@armada.mil');
      enviar();
      await asentar(fixture);
      http
        .expectOne(`${URL}/engineers`)
        .flush(
          { code: 'ERR_KEYCLOAK_001', message: 'Keycloak user already exists' },
          { status: 409, statusText: 'Conflict' },
        );
      await asentar(fixture);

      const aviso = raiz().querySelector<HTMLElement>('[role="alert"]')!;
      expect(aviso.nextElementSibling?.classList).toContain('pie-de-ventana');
      expect([...aviso.classList]).toEqual(
        expect.arrayContaining(['max-h-[35dvh]', 'overflow-y-auto', 'shrink-0']),
      );
      expect(aviso.closest('.overflow-y-auto:not([role="alert"])')).toBeNull();
    });

    it('al registrar, la misma ventana enseña el usuario y la contraseña, y «Listo» la cierra', async () => {
      montarEnVentana('ingeniero');
      const terminado = vi.fn();
      fixture.componentInstance.terminado.subscribe(terminado);
      const viaje = vi.spyOn(TestBed.inject(Router), 'navigate');
      rellenarLoComun();
      escribir('nombreUsuario', 'ghopper');
      escribir('correo-0', 'grace@armada.mil');
      enviar();
      await asentar(fixture);
      http.expectOne(`${URL}/engineers`).flush(CREDENCIALES);
      await asentar(fixture);

      const registrada = raiz().querySelector('[data-registrada]')!;
      expect(registrada.textContent).toContain('Ingeniero registrado');
      expect(registrada.textContent).toContain('Grace Hopper');
      expect(registrada.textContent).toContain('ghopper');
      expect(contrasenaDestapada()).toBe('Abcd-Efgh-Jkmn-Pqrs');
      expect(raiz().querySelector('form')).toBeNull();
      // El foco va al nombre de quien quedó registrado.
      expect(document.activeElement?.hasAttribute('data-registrada-nombre')).toBe(true);
      // Un usuario largo parte dentro de su línea (QA, 2026-12-18).
      expect(registrada.querySelector('[data-entra-como]')!.classList).toContain(
        '[overflow-wrap:anywhere]',
      );
      // Un solo rojo: «Listo».
      expect(
        [...raiz().querySelectorAll('.boton-fuerte')].map((b) => b.textContent?.trim()),
      ).toEqual(['Listo']);

      listo();

      expect(terminado).toHaveBeenCalledTimes(1);
      expect(viaje).not.toHaveBeenCalled();
      expect(raiz().querySelector('[data-contrasena-generada]')).toBeNull();
    });
  });
  describe('«Listo» y «Registrar otra persona» esperan al nombramiento (revisión, 2026-12-18)', () => {
    const pulsarTexto = (texto: string) => {
      const boton = [...raiz().querySelectorAll<HTMLButtonElement>('button')].find(
        (b) => b.textContent?.trim() === texto,
      )!;
      boton.click();
      fixture.detectChanges();

      return boton;
    };

    /** Un supervisor de Hospital Central: el alta respondida y el nombramiento en vuelo. */
    async function altaConNombramientoEnVuelo(enVentana = false) {
      montar('supervisor', ID_CLIENTE, ['super.person.write', 'person.write'], enVentana);
      await asentar(fixture);
      http.expectOne(URL_CLIENTE).flush({ id: ID_CLIENTE, razonSocial: 'Hospital Central' });
      await asentar(fixture);
      rellenarLoComun();
      escribir('nombreUsuario', 'ghopper');
      escribir('correo-0', 'grace@armada.mil');
      enviar();
      await asentar(fixture);
      http.expectOne(`${URL}/supervisors`).flush(CREDENCIALES);
      await asentar(fixture);

      return http.expectOne(`${URL_CLIENTE}/supervisors/p9`);
    }

    it('en la página, «Listo» antes de que vuelva no navega, y después lleva al cliente', async () => {
      const nombramiento = await altaConNombramientoEnVuelo();
      const viaje = vi.spyOn(TestBed.inject(Router), 'navigate');

      const boton = pulsarTexto('Listo');

      expect(boton.getAttribute('aria-disabled')).toBe('true');
      expect(viaje).not.toHaveBeenCalled();
      expect(raiz().querySelector('[data-nombrando]')?.textContent?.trim()).toBe(
        'Nombrándolo supervisor de Hospital Central: espere un momento.',
      );

      nombramiento.flush({ id: ID_CLIENTE });
      await asentar(fixture);
      http
        .match(URL_CLIENTE)
        .forEach((p) => p.flush({ id: ID_CLIENTE, razonSocial: 'Hospital Central' }));
      await asentar(fixture);
      expect(raiz().querySelector('[data-nombrando]')?.textContent?.trim()).toBe('');
      pulsarTexto('Listo');

      expect(viaje).toHaveBeenCalledWith(['/clientes', ID_CLIENTE]);
    });

    it('en la ventana, «Listo» antes de que falle no la cierra, y el aviso del fallo se ve', async () => {
      const nombramiento = await altaConNombramientoEnVuelo(true);
      const terminado = vi.fn();
      fixture.componentInstance.terminado.subscribe(terminado);

      pulsarTexto('Listo');
      nombramiento.flush({ code: 'ERR_CLIENT_001' }, { status: 500, statusText: 'Server Error' });
      await asentar(fixture);

      expect(terminado).not.toHaveBeenCalled();
      expect(texto()).toContain('La persona quedó registrada, pero no se pudo nombrar');
      expect(raiz().querySelector('[data-contrasena-generada]')).not.toBeNull();
    });

    it('«Registrar otra persona» antes de que falle no hace nada, y el fallo no pasa a la siguiente alta', async () => {
      const nombramiento = await altaConNombramientoEnVuelo();

      pulsarTexto('Registrar otra persona');
      expect(raiz().querySelector('form')).toBeNull();

      nombramiento.flush({ code: 'ERR_CLIENT_001' }, { status: 500, statusText: 'Server Error' });
      await asentar(fixture);
      expect(texto()).toContain('La persona quedó registrada, pero no se pudo nombrar');

      pulsarTexto('Registrar otra persona');
      await asentar(fixture);
      expect(raiz().querySelector('form')).not.toBeNull();
      expect(texto()).not.toContain('no se pudo nombrar');

      // La siguiente alta sale bien: ningún aviso falso de la anterior.
      rellenarLoComun();
      escribir('nombreUsuario', 'ahopper');
      escribir('correo-0', 'otra@armada.mil');
      enviar();
      await asentar(fixture);
      http.expectOne(`${URL}/supervisors`).flush(CREDENCIALES);
      await asentar(fixture);
      http.expectOne(`${URL_CLIENTE}/supervisors/p9`).flush({ id: ID_CLIENTE });
      await asentar(fixture);
      http
        .match(URL_CLIENTE)
        .forEach((p) => p.flush({ id: ID_CLIENTE, razonSocial: 'Hospital Central' }));
      await asentar(fixture);

      expect(texto()).not.toContain('no se pudo nombrar');
      expect(raiz().querySelector('[data-registrada]')).not.toBeNull();
    });
  });

  describe('La lista de clientes en la ventana (QA, 2026-12-18)', () => {
    const QUIEN_NOMBRA = ['person.write', 'client.read', 'client.write'];

    /** Rectángulos falsos: el cuerpo enseña de 0 a 400, y la lista acaba en 520. */
    async function abrirLaLista(campoArriba: number): Promise<HTMLElement> {
      montar('supervisor', undefined, QUIEN_NOMBRA, true);
      await asentar(fixture);
      http.expectOne(URL_CLIENTES).flush(CLIENTES);
      await asentar(fixture);
      const cuerpo = raiz().querySelector<HTMLElement>('[data-cuerpo]')!;
      const rect = (el: Element) => {
        if (el === cuerpo) return { top: 0, bottom: 400 };
        if (el.id === 'clienteElegido-lista') return { top: 330, bottom: 520 - cuerpo.scrollTop };
        if (el.id === 'clienteElegido') return { top: campoArriba, bottom: campoArriba + 44 };
        return { top: 0, bottom: 0 };
      };
      const espia = vi
        .spyOn(HTMLElement.prototype, 'getBoundingClientRect')
        .mockImplementation(function (this: HTMLElement) {
          return rect(this) as DOMRect;
        });

      try {
        await escribirEnBuscador(fixture, 'clienteElegido', 'a');
        // En el navegador el «input» de escribir sube hasta el envoltorio; el de la prueba, no.
        raiz()
          .querySelector('#clienteElegido')!
          .dispatchEvent(new Event('input', { bubbles: true }));
        await asentar(fixture);
      } finally {
        espia.mockRestore();
      }

      return cuerpo;
    }

    it('al abrirse, el cuerpo se desliza lo justo para que la lista se vea entera', async () => {
      const cuerpo = await abrirLaLista(300);

      expect(sugerenciasDe(fixture, 'clienteElegido').length).toBeGreaterThan(0);
      // Sobraban 120 px por debajo, y el campo estaba a 300 del borde de arriba: se desliza 120.
      expect(cuerpo.scrollTop).toBe(120);
    });

    it('sin subir el campo por encima del borde de arriba', async () => {
      const cuerpo = await abrirLaLista(50);

      expect(cuerpo.scrollTop).toBe(50);
    });
  });
});

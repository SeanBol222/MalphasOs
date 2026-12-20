import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar, responderA } from '../../../../testing/pantalla';
import { vigilarAlmacenes } from '../../../../testing/almacenes-vigilados';
import { CuentaDePersona, Persona } from '../../../core/api/tipos';
import { DetallePersona } from './detalle-persona';

const URL = 'http://localhost:8081/v1/api/persons';
const ID = 'p1';

@Component({ selector: 'app-listado-falso', template: '' })
class ListadoFalso {}

/** Una persona del tipo que se pida, con los contactos que se pidan. */
function persona(cambios: Partial<Persona> = {}): Persona {
  return {
    identificador: ID,
    cedula: '1010101010',
    primerNombre: 'Grace',
    primerApellido: 'Hopper',
    tipoPersona: 'SUPERVISOR',
    estadoActivo: true,
    emailPersonList: [],
    phonePersonList: [],
    ...cambios,
  };
}

describe('Ficha de una persona', () => {
  let fixture: ComponentFixture<DetallePersona>;
  let http: HttpTestingController;

  function montar(autoridades: readonly string[]): void {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades }),
        provideRouter([{ path: 'personas', component: ListadoFalso }]),
      ],
    });
    fixture = TestBed.createComponent(DetallePersona);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('id', ID);
  }

  beforeEach(() => montar(['person.read', 'person.write', 'super.person.write']));

  // Toda escritura sobre la persona recarga también su cuenta, que cuelga de la ficha en la caché. Las
  // pruebas que no van de la cuenta no tienen por qué responderla: se contesta aquí, y verify() sigue
  // vigilando todo lo demás.
  afterEach(() => {
    http?.match(`${URL}/${ID}/account`).forEach((p) => p.flush({ tieneCuenta: true }));
    http?.verify();
  });

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';
  const botones = () =>
    [...raiz().querySelectorAll('button')].map((b) => (b.textContent ?? '').trim());

  /** La ficha y su cuenta, que son dos consultas: la cuenta vive en Keycloak, no en la base. */
  async function abrir(
    datos: Persona = persona(),
    cuenta: CuentaDePersona = { tieneCuenta: true, nombreUsuario: 'grace' },
  ): Promise<void> {
    fixture.detectChanges();
    await responderA(fixture, http, `${URL}/${ID}`, datos);
    await responderA(fixture, http, `${URL}/${ID}/account`, cuenta);
  }

  /** La contraseña, destapándola con «Mostrar»: desde el 2026-12-18 nace tapada. */
  function contrasenaDestapada(): string | undefined {
    const mostrar = raiz().querySelector<HTMLButtonElement>('[data-mostrar]');

    if (mostrar?.textContent?.trim() === 'Mostrar') {
      mostrar.click();
      fixture.detectChanges();
    }

    return raiz().querySelector('[data-contrasena]')?.textContent?.trim();
  }

  function pulsar(etiqueta: string, dentro: ParentNode = raiz()): void {
    const boton = [...dentro.querySelectorAll('button')].find(
      (b) => (b.textContent ?? '').trim() === etiqueta,
    );

    if (!boton) {
      throw new Error(
        `No hay ningun boton que diga exactamente "${etiqueta}". Hay: ` +
          [...dentro.querySelectorAll('button')]
            .map((b) => `"${(b.textContent ?? '').trim()}"`)
            .join(', '),
      );
    }

    (boton as HTMLButtonElement).click();
    fixture.detectChanges();
  }

  /**
   * La seccion cuyo titulo coincide, para poder pulsar DENTRO de ella.
   *
   * <p>Hace falta porque hay tres botones «Retirar» en la pantalla —el de la persona, el de un correo y
   * el de un telefono— y dos que empiezan por «Añadir». La primera version de estas pruebas buscaba por
   * texto parcial en toda la pagina y <b>pulsaba el equivocado</b>: pedia retirar un correo y retiraba
   * a la persona. Lo delataron dos pruebas que esperaban una peticion que nunca salia.
   */
  function seccion(titulo: string): HTMLElement {
    const encontrada = [...raiz().querySelectorAll('section')].find((s) =>
      (s.querySelector('h2')?.textContent ?? '').includes(titulo),
    );

    if (!encontrada) {
      throw new Error(`No hay ninguna seccion titulada "${titulo}"`);
    }

    return encontrada as HTMLElement;
  }

  function escribir(id: string, valor: string): void {
    const control = raiz().querySelector<HTMLInputElement>(`#${id}`)!;
    control.value = valor;
    control.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  it('enseña el nombre, la cédula, la función y el estado', async () => {
    await abrir();

    expect(texto()).toContain('Grace Hopper');
    expect(texto()).toContain('1010101010');
    expect(texto()).toContain('Supervisor del cliente');
    expect(texto()).toContain('Activa');
  });

  it('solo pinta los correos y teléfonos vigentes', async () => {
    // Un contacto retirado se queda en la base; pintarlo como vigente seria mentir sobre a quien se
    // puede llamar.
    await abrir(
      persona({
        emailPersonList: [
          { idCorreoPersona: 'c1', correoPersona: 'vive@hospital.co', estadoActivo: true },
          { idCorreoPersona: 'c2', correoPersona: 'retirado@hospital.co', estadoActivo: false },
        ],
      }),
    );

    expect(texto()).toContain('vive@hospital.co');
    expect(texto()).not.toContain('retirado@hospital.co');
  });

  it('con person.write se puede tocar a alguien del cliente', async () => {
    TestBed.resetTestingModule();
    montar(['person.read', 'person.write']);
    await abrir(persona({ tipoPersona: 'SUPERVISOR' }));

    expect(botones()).toContain('Editar datos');
    expect(botones()).toContain('Retirar');
  });

  it('pero no a un ingeniero: eso está un escalón por encima', async () => {
    // Es la escalera del backend, que decide por el TIPO de la fila y no por la ruta. Con person.write
    // se puede con la gente del cliente y no con la de la casa.
    TestBed.resetTestingModule();
    montar(['person.read', 'person.write']);
    await abrir(persona({ tipoPersona: 'ENGINEER' }));

    expect(botones()).not.toContain('Editar datos');
    expect(botones()).not.toContain('Retirar');
    expect(texto()).toContain('un escalón por encima');
  });

  it('con super.person.write sí se puede con un ingeniero', async () => {
    TestBed.resetTestingModule();
    montar(['person.read', 'super.person.write']);
    await abrir(persona({ tipoPersona: 'ENGINEER' }));

    expect(botones()).toContain('Editar datos');
  });

  it('el formulario no ofrece cambiar la función, y dice por qué', async () => {
    // Cambiarla no mueve la cuenta de grupo en Keycloak: quien dejara de ser ingeniero conservaria sus
    // permisos. Ofrecer el campo seria ofrecer una accion que el servidor no completa.
    await abrir();
    pulsar('Editar datos');

    expect(raiz().querySelectorAll('select')).toHaveLength(0);
    expect(texto()).toContain('no movería la cuenta de grupo');
  });

  it('guardar manda la persona entera, incluido el tipo que no se tocó', async () => {
    // Es un PUT: lo que no viaje se pierde. El tipo va tal como estaba.
    await abrir(persona({ tipoPersona: 'ENGINEER' }));
    pulsar('Editar datos');
    escribir('primerNombre', 'Grace Brewster');

    pulsar('Guardar');
    await asentar(fixture);

    const peticion = http.expectOne(`${URL}/${ID}`);
    expect(peticion.request.method).toBe('PUT');
    expect(peticion.request.body.primerNombre).toBe('Grace Brewster');
    expect(peticion.request.body.cedula).toBe('1010101010');
    expect(peticion.request.body.tipoPersona).toBe('ENGINEER');
    peticion.flush(persona());
    await asentar(fixture);
    http.match(`${URL}/${ID}`).forEach((p) => p.flush(persona()));
    await asentar(fixture);
  });

  it('retirar avisa de que la sesión abierta sigue valiendo unos minutos', async () => {
    // El backend deshabilita la cuenta, pero un token ya emitido abre el API hasta que caduca. Dar a
    // entender que el acceso se corta en el acto seria falso.
    await abrir();
    pulsar('Retirar');

    expect(texto()).toContain('seguirá valiendo unos minutos');
  });

  it('al retirar vuelve al listado', async () => {
    const viaje = vi.spyOn(TestBed.inject(Router), 'navigate');
    await abrir();
    pulsar('Retirar');
    pulsar('Confirmar retiro');
    await asentar(fixture);

    const peticion = http.expectOne(`${URL}/${ID}`);
    expect(peticion.request.method).toBe('DELETE');
    peticion.flush(null);
    await asentar(fixture);

    expect(viaje).toHaveBeenCalledWith(['/personas']);
    http.match(`${URL}/${ID}`).forEach((p) => p.flush(persona()));
    await asentar(fixture);
  });

  describe('La distribución B (2026-12-18)', () => {
    const cajas = () =>
      [...raiz().querySelectorAll('[data-cajas] > div')].map((caja) => [
        caja.querySelector('dt')?.textContent?.trim(),
        caja.querySelector('dd')?.textContent?.trim(),
      ]);
    const rojos = () =>
      [...raiz().querySelectorAll('.boton-fuerte, .boton-primario')].map((b) =>
        b.textContent?.trim(),
      );
    const conCorreo = () =>
      persona({
        tipoPersona: 'ENGINEER',
        emailPersonList: [
          { idCorreoPersona: 'c1', correoPersona: 'grace@armada.mil', estadoActivo: true },
        ],
      });

    it('la cabecera lleva la función encima del nombre y cuatro cajas: estado, función, cédula y usuario', async () => {
      await abrir(persona({ tipoPersona: 'ENGINEER' }));

      expect(raiz().querySelector('header')?.textContent).toContain('Persona · Ingeniero');
      expect(raiz().querySelector('h1')?.textContent?.trim()).toBe('Grace Hopper');
      expect(cajas()).toEqual([
        ['Estado', 'Activa'],
        ['Función', 'Ingeniero'],
        ['Cédula', '1010101010'],
        ['Usuario', 'grace'],
      ]);
    });

    it('sin cuenta, la caja del usuario lo dice', async () => {
      await abrir(persona(), { tieneCuenta: false });

      expect(cajas()[3]).toEqual(['Usuario', 'Sin cuenta']);
    });

    it('un solo botón rojo a la vez, abra lo que se abra (R25)', async () => {
      await abrir(conCorreo());
      expect(rojos()).toEqual(['Editar datos']);

      const casos: [string, ParentNode | undefined, string][] = [
        ['Retirar', raiz().querySelector('[data-acciones]')!, 'Confirmar retiro'],
        ['Restablecer contraseña', undefined, 'Generar contraseña'],
        ['Añadir correo', seccion('Correos'), 'Añadir'],
        ['Añadir teléfono', seccion('Teléfonos'), 'Añadir'],
        ['Editar datos', undefined, 'Guardar'],
      ];
      for (const [abre, dentro, rojo] of casos) {
        pulsar(abre, dentro);
        await asentar(fixture);

        expect(rojos(), abre).toEqual([rojo]);
        // Mientras otra cosa pide confirmar, «Editar datos» pasa a suave, sin rojo.
        if (abre !== 'Editar datos') {
          expect(raiz().querySelector('[data-editar]')!.className, abre).toContain('boton-suave');
        }
      }
    });

    it('abrir una cosa cierra la que estaba abierta', async () => {
      await abrir(conCorreo());
      pulsar('Añadir correo', seccion('Correos'));
      pulsar('Restablecer contraseña');
      await asentar(fixture);

      expect(raiz().querySelector('#correoNuevo')).toBeNull();
      expect(botones()).toContain('Generar contraseña');
    });

    it('mientras se editan los datos, «Retirar» se apaga', async () => {
      await abrir();
      pulsar('Editar datos');

      expect(raiz().querySelector<HTMLButtonElement>('[data-retirar]')!.disabled).toBe(true);
      expect(botones()).not.toContain('Editar datos');
    });

    it('cada botón lleva su icono, «Guardar» el disquete, y ninguno un chulo', async () => {
      await abrir(conCorreo());
      const icono = (texto: string) =>
        [...raiz().querySelectorAll('button, a')]
          .find((b) => b.textContent?.trim() === texto)
          ?.firstElementChild?.getAttribute('data-icono');

      expect(icono('Editar datos')).toBe('lapiz');
      expect(icono('Retirar')).toBe('retirar-persona');
      expect(icono('Restablecer contraseña')).toBe('llave');
      expect(icono('Añadir correo')).toBe('mas');
      expect(icono('Volver al listado')).toBe('volver');

      pulsar('Editar datos');
      expect(icono('Guardar')).toBe('disquete');
      expect(icono('Cancelar')).toBe('x');
      expect(raiz().querySelector('path[d^="M5 12l5 5"]')).toBeNull();
    });

    it('una persona retirada lleva «Reactivar» en rojo y ninguna franja de acceso', async () => {
      await abrir(persona({ estadoActivo: false }));

      expect(rojos()).toEqual(['Reactivar']);
      expect(cajas()[0]).toEqual(['Estado', 'Retirada']);
      expect(raiz().querySelector('section[aria-labelledby="titulo-acceso"]')).toBeNull();
    });

    it('la franja de acceso dice con qué usuario y con qué correo entra', async () => {
      await abrir(
        persona({
          emailPersonList: [
            {
              idCorreoPersona: 'c1',
              correoPersona: 'grace@armada.mil',
              estadoActivo: true,
              principal: true,
            },
          ],
        }),
      );
      const franja = raiz().querySelector('section[aria-labelledby="titulo-acceso"]')!;

      expect(franja.className).toContain('bg-ink');
      expect(franja.textContent).toContain('Entra como grace');
      expect(franja.textContent).toContain('Correo de la cuenta: grace@armada.mil');
    });

    it('«Añadir correo» y «Añadir teléfono» no parten: si no caben junto al título, bajan enteros', async () => {
      // «Añadir teléfono» pasaba a dos líneas a 320 px (QA, 2026-12-18).
      await abrir();

      for (const titulo of ['Correos', 'Teléfonos']) {
        const cabecera = seccion(titulo).querySelector('[data-cabecera-de-contactos]')!;
        expect(cabecera.classList, titulo).toContain('flex-wrap');
        expect(cabecera.querySelector('button')!.classList, titulo).toContain('whitespace-nowrap');
      }
    });

    it('un nombre de usuario largo parte dentro de su caja, en la franja y en lo generado', async () => {
      // Con 35 caracteres se salía 34 px a 320, y uno larguísimo sacaba el botón de la vista (QA).
      const largo = 'usuario.de.nombre.larguisimo.sin.espacios.en.ningun.sitio';
      await abrir(persona({ tipoPersona: 'ENGINEER' }), {
        tieneCuenta: true,
        nombreUsuario: largo,
      });
      const franja = raiz().querySelector('section[aria-labelledby="titulo-acceso"]')!;

      expect(franja.querySelector('[data-usuario]')!.classList).toContain(
        '[overflow-wrap:anywhere]',
      );
      expect(franja.querySelector('div')!.classList).toContain('min-w-0');

      pulsar('Restablecer contraseña');
      pulsar('Generar contraseña');
      await asentar(fixture);
      http
        .expectOne(`${URL}/${ID}/password`)
        .flush({ nombreUsuario: largo, passwordTemporal: 'Abcd-Efgh-Jkmn-Pqrs' });
      await asentar(fixture);

      const linea = franja.querySelector('[data-entra-como]')!;
      expect(linea.textContent).toContain(largo);
      expect(linea.classList).toContain('[overflow-wrap:anywhere]');
    });

    it('al abrir algo el foco va a lo primero de ello, y al cancelar vuelve al botón que lo abrió', async () => {
      await abrir(conCorreo());

      pulsar('Restablecer contraseña');
      await asentar(fixture);
      expect(document.activeElement?.textContent?.trim()).toBe('Generar contraseña');

      pulsar('Cancelar', raiz().querySelector('section[aria-labelledby="titulo-acceso"]')!);
      await asentar(fixture);
      expect(document.activeElement?.textContent?.trim()).toBe('Restablecer contraseña');

      pulsar('Añadir correo', seccion('Correos'));
      await asentar(fixture);
      expect(document.activeElement?.id).toBe('correoNuevo');
    });
  });

  describe('El editor se cierra limpio (revisión, 2026-12-18)', () => {
    type ConFormulario = {
      formulario: { controls: { primerNombre: unknown }; dirty: boolean };
    };
    const formulario = () => (fixture.componentInstance as unknown as ConFormulario).formulario;
    const primerNombre = () => raiz().querySelector<HTMLInputElement>('#primerNombre');

    it('abrir otra cosa con algo escrito lo descarta, y la ficha sigue volcando lo del servidor', async () => {
      await abrir(persona({ tipoPersona: 'ENGINEER' }));
      const control = formulario().controls.primerNombre;
      pulsar('Editar datos');
      escribir('primerNombre', 'Escrito sin guardar');

      pulsar('Añadir correo', seccion('Correos'));
      await asentar(fixture);

      expect(primerNombre()).toBeNull();
      expect(formulario().dirty).toBe(false);
      // Los mismos controles, con otros valores: el formulario no se rehace.
      expect(formulario().controls.primerNombre).toBe(control);

      // El servidor cambia el nombre: la ficha lo recoge, porque el formulario no quedó sucio.
      void TestBed.inject(QueryClient).invalidateQueries({ queryKey: ['personas'] });
      await responderA(
        fixture,
        http,
        `${URL}/${ID}`,
        persona({ tipoPersona: 'ENGINEER', primerNombre: 'Grace Brewster' }),
      );
      pulsar('Editar datos');
      await asentar(fixture);

      expect(primerNombre()!.value).toBe('Grace Brewster');
    });

    it('«Cancelar» también lo deja como lo tiene el servidor', async () => {
      await abrir();
      pulsar('Editar datos');
      escribir('primerNombre', 'Escrito sin guardar');

      pulsar('Cancelar');
      pulsar('Editar datos');
      await asentar(fixture);

      expect(primerNombre()!.value).toBe('Grace');
      expect(formulario().dirty).toBe(false);
    });

    it('al pasar a otra persona en la misma ficha se cierra, y no lleva lo escrito de la anterior', async () => {
      await abrir();
      const control = formulario().controls.primerNombre;
      pulsar('Editar datos');
      escribir('primerNombre', 'Escrito sin guardar');

      fixture.componentRef.setInput('id', 'p2');
      await responderA(
        fixture,
        http,
        `${URL}/p2`,
        persona({ identificador: 'p2', primerNombre: 'Ada', primerApellido: 'Lovelace' }),
      );
      await responderA(fixture, http, `${URL}/p2/account`, { tieneCuenta: true });

      expect(primerNombre(), 'el editor no sigue abierto').toBeNull();
      pulsar('Editar datos');
      await asentar(fixture);
      expect(primerNombre()!.value).toBe('Ada');
      expect(formulario().controls.primerNombre).toBe(control);
    });

    it('escrito en una persona y sin guardar, «Guardar» en la siguiente no manda nada de la anterior (QA)', async () => {
      // De extremo a extremo: el router reutiliza la ficha, y un PUT manda la persona entera.
      await abrir(persona({ cedula: '1010101010' }));
      pulsar('Editar datos');
      escribir('cedula', '9999999999');
      escribir('primerNombre', 'Escrito sin guardar');

      fixture.componentRef.setInput('id', 'p2');
      await responderA(
        fixture,
        http,
        `${URL}/p2`,
        persona({
          identificador: 'p2',
          cedula: '2020202020',
          primerNombre: 'Ada',
          primerApellido: 'Lovelace',
        }),
      );
      await responderA(fixture, http, `${URL}/p2/account`, { tieneCuenta: true });

      // Abierto o no el editor, se llega a «Guardar» como lo haría quien usa la ficha.
      if (!botones().includes('Guardar')) {
        pulsar('Editar datos');
      }
      raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
      fixture.detectChanges();
      await asentar(fixture);

      expect(http.match((r) => r.method === 'PUT' && r.url === `${URL}/${ID}`)).toEqual([]);
      const guardado = http.expectOne((r) => r.method === 'PUT' && r.url === `${URL}/p2`);
      expect(guardado.request.body).toMatchObject({
        cedula: '2020202020',
        primerNombre: 'Ada',
        primerApellido: 'Lovelace',
      });
      expect(JSON.stringify(guardado.request.body)).not.toContain('Escrito sin guardar');
      expect(JSON.stringify(guardado.request.body)).not.toContain('9999999999');
      guardado.flush(persona({ identificador: 'p2', primerNombre: 'Ada' }));
      await asentar(fixture);
      http.match(`${URL}/p2`).forEach((p) => p.flush(persona({ identificador: 'p2' })));
      http.match(`${URL}/p2/account`).forEach((p) => p.flush({ tieneCuenta: true }));
    });
  });

  describe('Correos y teléfonos', () => {
    const CON_CONTACTOS = persona({
      emailPersonList: [
        { idCorreoPersona: 'c1', correoPersona: 'grace@armada.mil', estadoActivo: true },
      ],
      phonePersonList: [
        { idTelefonoPersona: 't1', telefonoPersona: '3001234567', estadoActivo: true },
      ],
    });

    it('añadir un correo llama a su sub-recurso, no al cuerpo de la persona', async () => {
      // El API no admite mandar la lista completa: cada contacto es su propia llamada.
      await abrir(CON_CONTACTOS);
      pulsar('Añadir correo', seccion('Correos'));
      escribir('correoNuevo', 'grace@yale.edu');

      pulsar('Añadir', seccion('Correos'));
      await asentar(fixture);

      const peticion = http.expectOne(`${URL}/${ID}/emails`);
      expect(peticion.request.method).toBe('POST');
      expect(peticion.request.body).toEqual({ correoPersona: 'grace@yale.edu' });
      peticion.flush({ idCorreoPersona: 'c2' });
      await asentar(fixture);
      http.match(`${URL}/${ID}`).forEach((p) => p.flush(CON_CONTACTOS));
      await asentar(fixture);
    });

    it('un correo mal escrito no llega al servidor', async () => {
      await abrir(CON_CONTACTOS);
      pulsar('Añadir correo', seccion('Correos'));
      escribir('correoNuevo', 'esto-no-es-un-correo');

      pulsar('Añadir', seccion('Correos'));
      await asentar(fixture);

      http.expectNone(`${URL}/${ID}/emails`);
    });

    it('retirar un correo manda su identificador, y no borra la fila', async () => {
      await abrir(CON_CONTACTOS);

      // Acotado a la seccion: el «Retirar» de la persona es otro boton con el mismo texto.
      pulsar('Retirar', seccion('Correos'));
      await asentar(fixture);

      const peticion = http.expectOne(`${URL}/${ID}/emails/c1`);
      expect(peticion.request.method).toBe('DELETE');
      peticion.flush(null);
      await asentar(fixture);
      http.match(`${URL}/${ID}`).forEach((p) => p.flush(CON_CONTACTOS));
      await asentar(fixture);
    });

    it('añadir un teléfono va a la ruta de teléfonos', async () => {
      await abrir(CON_CONTACTOS);
      pulsar('Añadir teléfono', seccion('Teléfonos'));
      escribir('telefonoNuevo', '3109876543');

      pulsar('Añadir', seccion('Teléfonos'));
      await asentar(fixture);

      const peticion = http.expectOne(`${URL}/${ID}/phones`);
      expect(peticion.request.body).toEqual({ telefonoPersona: '3109876543' });
      peticion.flush({ idTelefonoPersona: 't2' });
      await asentar(fixture);
      http.match(`${URL}/${ID}`).forEach((p) => p.flush(CON_CONTACTOS));
      await asentar(fixture);
    });

    it('sin permiso sobre esta persona no se ofrece tocar sus contactos', async () => {
      TestBed.resetTestingModule();
      montar(['person.read', 'person.write']);
      await abrir(
        persona({
          tipoPersona: 'ENGINEER',
          emailPersonList: [
            { idCorreoPersona: 'c1', correoPersona: 'grace@armada.mil', estadoActivo: true },
          ],
        }),
      );

      // El correo se ve -es informacion-, pero no hay con que tocarlo.
      expect(texto()).toContain('grace@armada.mil');
      expect(botones()).not.toContain('Añadir correo');
      expect(botones()).not.toContain('Retirar');
    });
  });

  it('una persona retirada no se edita: solo se ofrece reactivarla (2026-11-22)', async () => {
    await abrir(persona({ estadoActivo: false }));

    expect(botones()).toEqual(['Reactivar']);
    expect(texto()).toContain('Retirada');
  });

  it('reactivar la pide al servidor y se queda en la ficha, que vuelve a ofrecer editarla', async () => {
    const viaje = vi.spyOn(TestBed.inject(Router), 'navigate');
    await abrir(persona({ estadoActivo: false }));
    pulsar('Reactivar');
    await asentar(fixture);

    const peticion = http.expectOne(`${URL}/${ID}/reactivation`);
    expect(peticion.request.method).toBe('PATCH');
    peticion.flush(persona());
    await asentar(fixture);
    http.match(`${URL}/${ID}`).forEach((p) => p.flush(persona()));
    http.match(`${URL}/${ID}/account`).forEach((p) => p.flush({ tieneCuenta: true }));
    await asentar(fixture);

    expect(viaje).not.toHaveBeenCalled();
    expect(botones()).toContain('Editar datos');
  });

  it('reactivar sigue la escalera: sin el escalón de un ingeniero no se ofrece', async () => {
    TestBed.resetTestingModule();
    montar(['person.read', 'person.write']);
    await abrir(persona({ tipoPersona: 'ENGINEER', estadoActivo: false }));

    expect(botones()).not.toContain('Reactivar');
  });

  describe('El correo de la cuenta (V40)', () => {
    // Con él se puede entrar y a él van los avisos de Keycloak: es el único que viaja a la cuenta.
    const CON_CUENTA = persona({
      tipoPersona: 'ENGINEER',
      emailPersonList: [
        {
          idCorreoPersona: 'c1',
          correoPersona: 'grace@armada.mil',
          estadoActivo: true,
          principal: true,
        },
        {
          idCorreoPersona: 'c2',
          correoPersona: 'grace@casa.mil',
          estadoActivo: true,
          principal: false,
        },
      ],
    });

    const filaDe = (correo: string) =>
      [...seccion('Correos').querySelectorAll('li')].find((li) =>
        li.textContent?.includes(correo),
      )!;
    const botonesDe = (correo: string) =>
      [...filaDe(correo).querySelectorAll('button')].map((b) => (b.textContent ?? '').trim());

    it('lo dice en palabras, y no se ofrece retirarlo', async () => {
      await abrir(CON_CUENTA);

      expect(filaDe('grace@armada.mil').hasAttribute('data-correo-de-cuenta')).toBe(true);
      expect(filaDe('grace@armada.mil').textContent).toContain('Correo de la cuenta');
      expect(botonesDe('grace@armada.mil')).toEqual([]);
      expect(filaDe('grace@armada.mil').textContent).toContain('elija antes otro para la cuenta');
    });

    it('los demás se pueden usar para la cuenta o retirar', async () => {
      await abrir(CON_CUENTA);

      expect(botonesDe('grace@casa.mil')).toEqual(['Usar para la cuenta', 'Retirar']);
    });

    it('usar otro para la cuenta es un PATCH sobre su sub-recurso', async () => {
      await abrir(CON_CUENTA);

      pulsar('Usar para la cuenta', filaDe('grace@casa.mil'));
      await asentar(fixture);

      const peticion = http.expectOne(`${URL}/${ID}/emails/c2/primary`);
      expect(peticion.request.method).toBe('PATCH');
      peticion.flush(CON_CUENTA);
      await asentar(fixture);
      http.match(`${URL}/${ID}`).forEach((p) => p.flush(CON_CUENTA));
      await asentar(fixture);
    });

    it('si otra cuenta ya usa ese correo, lo explica', async () => {
      await abrir(CON_CUENTA);

      pulsar('Usar para la cuenta', filaDe('grace@casa.mil'));
      await asentar(fixture);
      http
        .expectOne(`${URL}/${ID}/emails/c2/primary`)
        .flush(
          { code: 'ERR_KEYCLOAK_005', message: 'Another account already uses that email' },
          { status: 409, statusText: 'Conflict' },
        );
      await asentar(fixture);

      expect(raiz().querySelector('[role="alert"]')?.textContent).toContain(
        'Otra cuenta ya usa ese correo',
      );
    });

    it('a un supervisor también se le ofrece: desde V53 toda persona tiene cuenta', async () => {
      await abrir({ ...CON_CUENTA, tipoPersona: 'SUPERVISOR' });

      expect(botonesDe('grace@casa.mil')).toEqual(['Usar para la cuenta', 'Retirar']);
    });
  });

  describe('Restablecer la contraseña (2026-10-17)', () => {
    // Sin servidor de correo, es como se resuelve una contraseña olvidada. Desde el 2026-12-18 la genera
    // el servidor y la ficha la enseña una vez.
    const INGENIERA = persona({ tipoPersona: 'ENGINEER' });
    const acceso = () => raiz().querySelector('section[aria-labelledby="titulo-acceso"]');
    const contrasena = () => contrasenaDestapada();
    const hayContrasena = () => raiz().querySelector('[data-contrasena-generada]') !== null;

    async function generar(): Promise<void> {
      pulsar('Restablecer contraseña');
      pulsar('Generar contraseña');
      await asentar(fixture);
    }

    it('pide confirmar antes, y dice que la de hoy deja de servir y se cierran sus sesiones', async () => {
      await abrir(INGENIERA);
      pulsar('Restablecer contraseña');

      expect(acceso()?.textContent).toContain('La que tiene hoy deja de servir');
      expect(acceso()?.textContent).toContain('se cierran las sesiones que tenga abiertas');
      http.expectNone(`${URL}/${ID}/password`);
    });

    it('cancelar no pide nada', async () => {
      await abrir(INGENIERA);
      pulsar('Restablecer contraseña');
      pulsar('Cancelar', acceso()!);
      await asentar(fixture);

      http.expectNone(`${URL}/${ID}/password`);
      expect(botones()).toContain('Restablecer contraseña');
    });

    it('la pide sin cuerpo y enseña una vez el usuario y la contraseña que generó el servidor', async () => {
      await abrir(INGENIERA);

      await generar();

      const peticion = http.expectOne(`${URL}/${ID}/password`);
      expect(peticion.request.method).toBe('PATCH');
      expect(peticion.request.body).toBeNull();
      peticion.flush({ nombreUsuario: 'ghopper', passwordTemporal: 'Abcd-Efgh-Jkmn-Pqrs' });
      await asentar(fixture);

      // Nace tapada: hasta «Mostrar» no está en el DOM; el usuario sí se ve.
      expect(raiz().innerHTML).not.toContain('Abcd-Efgh-Jkmn-Pqrs');
      expect(contrasena()).toBe('Abcd-Efgh-Jkmn-Pqrs');
      expect(acceso()?.textContent).toContain('ghopper');
      expect(acceso()?.textContent).toContain('no se vuelve a mostrar');
      expect(document.activeElement?.hasAttribute('data-credenciales')).toBe(true);
      expect(botones()).not.toContain('Restablecer contraseña');
    });

    it('«Generar contraseña» pulsado otra vez mientras la genera no pide otra (QA)', async () => {
      await abrir(INGENIERA);
      await generar();
      pulsar('Generándola…');
      await asentar(fixture);

      const [peticion, ...otras] = http.match(`${URL}/${ID}/password`);
      expect(otras).toHaveLength(0);
      peticion.flush({ nombreUsuario: 'ghopper', passwordTemporal: 'Abcd-Efgh-Jkmn-Pqrs' });
      await asentar(fixture);
    });

    it('la contraseña no se queda en la caché de mutaciones: solo en la ficha (R4)', async () => {
      await abrir(INGENIERA);
      await generar();
      http
        .expectOne(`${URL}/${ID}/password`)
        .flush({ nombreUsuario: 'ghopper', passwordTemporal: 'Abcd-Efgh-Jkmn-Pqrs' });
      await asentar(fixture);

      const guardadas = TestBed.inject(QueryClient)
        .getMutationCache()
        .getAll()
        .map((mutacion) => JSON.stringify(mutacion.state.data ?? null));
      expect(guardadas.filter((dato) => dato.includes('Abcd-Efgh-Jkmn-Pqrs'))).toEqual([]);
      expect(contrasena()).toBe('Abcd-Efgh-Jkmn-Pqrs');
    });

    it('al pasar a otra persona en la misma ficha la contraseña de la anterior se va', async () => {
      // El router reutiliza la ficha al cambiar de persona: lo generado para una no pasa a la otra.
      await abrir(INGENIERA);
      await generar();
      http
        .expectOne(`${URL}/${ID}/password`)
        .flush({ nombreUsuario: 'ghopper', passwordTemporal: 'Abcd-Efgh-Jkmn-Pqrs' });
      await asentar(fixture);

      fixture.componentRef.setInput('id', 'p2');
      await responderA(fixture, http, `${URL}/p2`, persona({ identificador: 'p2' }));
      await responderA(fixture, http, `${URL}/p2/account`, { tieneCuenta: true });

      expect(hayContrasena()).toBe(false);
      expect(texto()).not.toContain('Abcd-Efgh-Jkmn-Pqrs');
    });

    it('al volver a la primera persona en la misma ficha, la contraseña no reaparece (R4, QA)', async () => {
      // Ida y vuelta sin salir de la ficha: el filtro por persona de lo que se pinta no basta, porque
      // al volver la persona vuelve a ser la misma. Lo generado tiene que haberse soltado al irse.
      await abrir(INGENIERA);
      await generar();
      http
        .expectOne(`${URL}/${ID}/password`)
        .flush({ nombreUsuario: 'ghopper', passwordTemporal: 'Abcd-Efgh-Jkmn-Pqrs' });
      await asentar(fixture);
      expect(contrasena()).toBe('Abcd-Efgh-Jkmn-Pqrs');

      fixture.componentRef.setInput('id', 'p2');
      await responderA(fixture, http, `${URL}/p2`, persona({ identificador: 'p2' }));
      await responderA(fixture, http, `${URL}/p2/account`, { tieneCuenta: true });

      fixture.componentRef.setInput('id', ID);
      await asentar(fixture);
      http.match(`${URL}/${ID}`).forEach((p) => p.flush(INGENIERA));
      await asentar(fixture);

      expect(contrasena()).toBeUndefined();
      expect(texto()).not.toContain('Abcd-Efgh-Jkmn-Pqrs');
      expect(botones()).toContain('Restablecer contraseña');
    });

    it('no la escribe en el almacenamiento del navegador ni en la dirección (R4, QA)', async () => {
      const almacenes = vigilarAlmacenes();

      try {
        await abrir(INGENIERA);
        await generar();
        http
          .expectOne(`${URL}/${ID}/password`)
          .flush({ nombreUsuario: 'ghopper', passwordTemporal: 'Abcd-Efgh-Jkmn-Pqrs' });
        await asentar(fixture);

        expect(contrasena()).toBe('Abcd-Efgh-Jkmn-Pqrs');
        expect(almacenes.escrito()).not.toContain('Abcd-Efgh-Jkmn-Pqrs');
        expect(TestBed.inject(Router).url).not.toContain('Abcd');
      } finally {
        almacenes.quitar();
      }
    });

    it('si el servidor no puede, lo explica y no enseña ninguna', async () => {
      await abrir(INGENIERA);
      await generar();

      http
        .expectOne(`${URL}/${ID}/password`)
        .flush(
          { code: 'ERR_KEYCLOAK_006', message: 'The password does not meet the policy' },
          { status: 400, statusText: 'Bad Request' },
        );
      await asentar(fixture);

      expect(raiz().querySelector('[role="alert"]')?.textContent).toContain(
        'rechazó la contraseña',
      );
      expect(hayContrasena()).toBe(false);
    });

    it('a una persona retirada tampoco: su cuenta está deshabilitada', async () => {
      await abrir(persona({ tipoPersona: 'ENGINEER', estadoActivo: false }));

      expect(acceso()).toBeNull();
    });

    it('sin el escalón que pide esta persona no se ofrece', async () => {
      // Restablecerla es tomar su cuenta: la misma escalera que editarla.
      TestBed.resetTestingModule();
      montar(['person.read', 'person.write']);
      await abrir(INGENIERA);

      expect(acceso()).toBeNull();
    });
  });

  describe('Dar acceso a quien no tiene cuenta (2026-11-02)', () => {
    // Las fichas que eran encargados hasta V53: supervisores sin cuenta, que no pueden entrar.
    const SIN_CUENTA: CuentaDePersona = { tieneCuenta: false };
    const CON_CORREO = persona({
      emailPersonList: [
        { idCorreoPersona: 'c1', correoPersona: 'grace@hospital.co', estadoActivo: true },
      ],
    });
    const acceso = () => raiz().querySelector('section[aria-labelledby="titulo-acceso"]')!;

    async function crearCuenta(usuario: string): Promise<void> {
      pulsar('Dar acceso', acceso());
      escribir('nombreUsuarioNuevo', usuario);
      pulsar('Crear la cuenta', acceso());
      await asentar(fixture);
    }

    it('«Crear la cuenta» pulsado otra vez mientras la crea no la pide dos veces (QA)', async () => {
      await abrir(CON_CORREO, SIN_CUENTA);
      await crearCuenta('ghopper');
      pulsar('Creándola…', acceso());
      await asentar(fixture);

      const [peticion, ...otras] = http.match((r) => r.method !== 'GET');
      expect(otras).toHaveLength(0);
      // Un rechazo: la prueba mira cuántas salieron, no lo que pasa después de crearla.
      peticion.flush({ code: 'ERR_PERSON_001' }, { status: 409, statusText: 'Conflict' });
      await asentar(fixture);
    });

    it('dice que no tiene cuenta, ofrece dársela y no ofrece restablecer una contraseña que no existe', async () => {
      await abrir(CON_CORREO, SIN_CUENTA);

      expect(acceso().querySelector('[data-sin-cuenta]')).not.toBeNull();
      expect(acceso().querySelector('[data-correo-nuevo]')?.textContent).toContain(
        'grace@hospital.co',
      );
      expect(botones()).toContain('Dar acceso');
      expect(botones()).not.toContain('Restablecer contraseña');
    });

    it('si la ficha ya marca un correo de la cuenta, dice que entrará con ese', async () => {
      // Es el que el servidor manda a Keycloak: el marcado, aunque no sea el primero de la lista.
      await abrir(
        persona({
          emailPersonList: [
            { idCorreoPersona: 'c1', correoPersona: 'primero@hospital.co', estadoActivo: true },
            {
              idCorreoPersona: 'c2',
              correoPersona: 'marcado@hospital.co',
              estadoActivo: true,
              principal: true,
            },
          ],
        }),
        SIN_CUENTA,
      );

      expect(acceso().querySelector('[data-correo-nuevo]')?.textContent).toContain(
        'marcado@hospital.co',
      );
    });

    it('con cuenta dice con qué usuario entra y no ofrece darla', async () => {
      await abrir(CON_CORREO, { tieneCuenta: true, nombreUsuario: 'ghopper' });

      expect(acceso().querySelector('[data-usuario]')?.textContent).toContain('ghopper');
      expect(acceso().querySelector('[data-sin-cuenta]')).toBeNull();
      expect(botones()).not.toContain('Dar acceso');
      expect(botones()).toContain('Restablecer contraseña');
    });

    it('sin correos no se ofrece, y dice que hace falta uno', async () => {
      await abrir(persona(), SIN_CUENTA);

      expect(botones()).not.toContain('Dar acceso');
      expect(acceso().textContent).toContain('Añada antes un correo');
    });

    it('crea la cuenta y lleva a la ficha con su identificador nuevo, sin dejar la vieja en el historial', async () => {
      await abrir(CON_CORREO, SIN_CUENTA);
      const router = TestBed.inject(Router);
      const navegar = vi.spyOn(router, 'navigate').mockResolvedValue(true);

      await crearCuenta('  ghopper ');

      const peticion = http.expectOne(`${URL}/${ID}/account`);
      expect(peticion.request.method).toBe('POST');
      // Sin contraseña desde el 2026-12-18: la genera el servidor.
      expect(peticion.request.body).toEqual({ nombreUsuario: 'ghopper' });
      peticion.flush({
        persona: persona({ identificador: 'p-nuevo' }),
        nombreUsuario: 'ghopper',
        passwordTemporal: 'Abcd-Efgh-Jkmn-Pqrs',
      });
      await asentar(fixture);
      http.match(`${URL}/${ID}`).forEach((p) => p.flush(CON_CORREO));
      await asentar(fixture);

      expect(navegar).toHaveBeenCalledWith(['/personas', 'p-nuevo'], { replaceUrl: true });
      expect(raiz().querySelector('#nombreUsuarioNuevo')).toBeNull();
    });

    it('la contraseña de la cuenta nueva no se queda en la caché de mutaciones (R4, QA)', async () => {
      // La de restablecer ya tenía su prueba; la de «Dar acceso» sobrevivía a quitarle gcTime y reset().
      await abrir(CON_CORREO, SIN_CUENTA);
      vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      await crearCuenta('ghopper');
      http.expectOne(`${URL}/${ID}/account`).flush({
        persona: persona({ identificador: 'p-nuevo' }),
        nombreUsuario: 'ghopper',
        passwordTemporal: 'Abcd-Efgh-Jkmn-Pqrs',
      });
      await asentar(fixture);
      http.match(`${URL}/${ID}`).forEach((p) => p.flush(CON_CORREO));
      await asentar(fixture);

      const guardadas = TestBed.inject(QueryClient)
        .getMutationCache()
        .getAll()
        .map((mutacion) => JSON.stringify(mutacion.state.data ?? null));
      expect(guardadas.filter((dato) => dato.includes('Abcd-Efgh-Jkmn-Pqrs'))).toEqual([]);
    });

    it('la contraseña de la cuenta nueva no viaja en la dirección ni se guarda en el navegador (R4, QA)', async () => {
      const almacenes = vigilarAlmacenes();

      try {
        await abrir(CON_CORREO, SIN_CUENTA);
        const navegar = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
        await crearCuenta('ghopper');
        http.expectOne(`${URL}/${ID}/account`).flush({
          persona: persona({ identificador: 'p-nuevo' }),
          nombreUsuario: 'ghopper',
          passwordTemporal: 'Abcd-Efgh-Jkmn-Pqrs',
        });
        await asentar(fixture);
        http.match(`${URL}/${ID}`).forEach((p) => p.flush(CON_CORREO));
        await asentar(fixture);

        expect(navegar).toHaveBeenCalledTimes(1);
        expect(JSON.stringify(navegar.mock.calls)).not.toContain('Abcd');
        expect(almacenes.escrito()).not.toContain('Abcd-Efgh-Jkmn-Pqrs');
      } finally {
        almacenes.quitar();
      }
    });

    it('la ficha con el identificador nuevo enseña el usuario y la contraseña generada', async () => {
      // El router reutiliza la ficha con el identificador nuevo: lo generado tiene que llegar a ella.
      await abrir(CON_CORREO, SIN_CUENTA);
      vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      await crearCuenta('ghopper');
      http.expectOne(`${URL}/${ID}/account`).flush({
        persona: persona({ identificador: 'p-nuevo' }),
        nombreUsuario: 'ghopper',
        passwordTemporal: 'Abcd-Efgh-Jkmn-Pqrs',
      });
      await asentar(fixture);
      http.match(`${URL}/${ID}`).forEach((p) => p.flush(CON_CORREO));

      fixture.componentRef.setInput('id', 'p-nuevo');
      await responderA(fixture, http, `${URL}/p-nuevo`, {
        ...CON_CORREO,
        identificador: 'p-nuevo',
      });
      await responderA(fixture, http, `${URL}/p-nuevo/account`, {
        tieneCuenta: true,
        nombreUsuario: 'ghopper',
      });

      expect(acceso().textContent).toContain('Cuenta creada');
      expect(acceso().textContent).toContain('ghopper');
      // «Crear la cuenta» ya no está: el foco va a lo que enseña la contraseña (revisión, 2026-12-18).
      expect(document.activeElement?.hasAttribute('data-credenciales')).toBe(true);
      expect(contrasenaDestapada()).toBe('Abcd-Efgh-Jkmn-Pqrs');
      http.match(`${URL}/p-nuevo/account`).forEach((p) => p.flush({ tieneCuenta: true }));
    });

    it('sin usuario no llega al servidor', async () => {
      await abrir(CON_CORREO, SIN_CUENTA);

      await crearCuenta('');

      http.expectNone((r) => r.method === 'POST');
      expect(acceso().textContent).toContain('Escriba un usuario');
    });

    it('si el usuario ya existe en el sistema de acceso, lo explica', async () => {
      await abrir(CON_CORREO, SIN_CUENTA);
      await crearCuenta('ghopper');

      http
        .expectOne((r) => r.method === 'POST')
        .flush(
          { code: 'ERR_KEYCLOAK_001', message: 'Keycloak user already exists' },
          { status: 409, statusText: 'Conflict' },
        );
      await asentar(fixture);

      expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
      expect(raiz().querySelector('#nombreUsuarioNuevo')).not.toBeNull();
    });

    it('sin el escalón que pide esta persona no se ofrece', async () => {
      TestBed.resetTestingModule();
      montar(['person.read', 'person.write']);
      await abrir(persona({ ...CON_CORREO, tipoPersona: 'ENGINEER' }), SIN_CUENTA);

      expect(botones()).not.toContain('Dar acceso');
    });
  });
});

import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  Injector,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormArray, FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { scan } from 'rxjs';
import { nombreCompleto, PersonaApi } from '../persona-api';
import { ClienteApi } from '../../client/cliente-api';
import { Sesion } from '../../../core/auth/sesion';
import { Buscador, Opcion } from '../../../shared/buscador/buscador';
import { Icono } from '../../../shared/icono/icono';
import { ContrasenaGenerada } from '../contrasena-generada';
import { CredencialesDePersona } from '../../../core/api/tipos';
import { detallesDe, traducirError } from '../../../core/errores/traducir';

/** Las tres altas que el API ofrece, cada una con su puerta y su autoridad. */
export type ClaseDeAlta = 'ingeniero' | 'administrador' | 'supervisor';

export interface RecetaDeAlta {
  readonly titulo: string;
  readonly explicacion: string;
  /** El botón final, que dice qué se registra. */
  readonly boton: string;
  /** Lo que dice el final del alta, sobre el nombre. */
  readonly registrada: string;
  /** El segmento de la ruta del API. */
  readonly oficio: 'admins' | 'engineers' | 'supervisors';
  readonly autoridad: string;
}

/** Lo que cambia de una clase de alta a otra. Lo leen la página y la ventana, que pone el título. */
export const RECETAS_DE_ALTA: Readonly<Record<ClaseDeAlta, RecetaDeAlta>> = {
  ingeniero: {
    titulo: 'Registrar ingeniero',
    explicacion: 'Alguien de la empresa que ejecuta mantenimientos. Se le crea cuenta de acceso.',
    boton: 'Registrar ingeniero',
    registrada: 'Ingeniero registrado',
    oficio: 'engineers',
    autoridad: 'super.person.write',
  },
  administrador: {
    titulo: 'Registrar administrador',
    explicacion:
      'Administra el sistema entero. Se le crea cuenta de acceso con todos los permisos de recurso.',
    boton: 'Registrar administrador',
    registrada: 'Administrador registrado',
    oficio: 'admins',
    autoridad: 'super.person.write',
  },
  supervisor: {
    titulo: 'Registrar supervisor del cliente',
    explicacion:
      'La persona del cliente que revisa y aprueba el trabajo. Se le crea cuenta de acceso para consultar lo de los clientes que supervise.',
    boton: 'Registrar supervisor',
    registrada: 'Supervisor registrado',
    oficio: 'supervisors',
    autoridad: 'person.write',
  },
};

/**
 * El alta de una persona, que son tres altas distintas en una sola pantalla.
 *
 * <p><b>El API tiene tres puertas y eso no es ruido.</b> Las tres crean la persona <i>y su cuenta</i>
 * en Keycloak —ingeniero, administrador, supervisor del cliente—, y en las tres <b>el tipo lo dice la
 * ruta, no el cuerpo</b>, así que no hay forma de pedir «un ingeniero» y mandar «administrador» en un
 * campo. La regla es del backend; esta pantalla la refleja. Hasta V53 (2026-11-01) eran cuatro: la del
 * representante del cliente y una sin cuenta para los encargados, que se juntaron en el supervisor.
 *
 * <p><b>Por eso no hay un selector de tipo.</b> Sería el campo que invita a lo que el servidor va a
 * rechazar. Lo que hay son tres entradas desde el listado, cada una a lo suyo.
 *
 * <p><b>Un alta toca dos sistemas sin transacción que los envuelva</b>, y se nota en los errores: «ese
 * nombre de usuario ya existe» se arregla cambiándolo, y «no se pudo contactar con el sistema de
 * acceso» no se arregla tocando el formulario. El catálogo de errores los distingue, así que aquí basta
 * con enseñar lo que traduce.
 *
 * <p><b>Un supervisor se registra para un cliente.</b> Abierta con el cliente ya puesto —la ruta trae
 * {@code ?cliente=}, o la ventana lo recibe desde la ficha del cliente—, se dice de cuál; desde el
 * listado se elige, sin obligar (2026-10-26, pedido por el usuario). Creada la persona, se la nombra
 * supervisora de ese cliente con el cargo escrito: sin eso la cuenta entra y no ve nada, porque el
 * filtrado por dueño acota sus lecturas a los clientes que supervisa. Son dos llamadas sin transacción, y
 * si la segunda falla la persona ya existe: se dice así y se enlaza la ficha del cliente, en lugar de
 * dejar el formulario listo para crearla otra vez.
 *
 * <p><b>Desde el 2026-12-18 la contraseña temporal la genera el servidor</b> (cambio 2 de la revisión
 * antes de producción): nadie la escribe, y al registrar se enseña una vez, con el usuario, en el mismo
 * sitio del formulario. Vive solo en una señal: la mutación la suelta al llegar.
 *
 * <p><b>Y es una ventana sobre la lista</b> (cambio 4, maquetas «Alta-Supervisor», «Alta-Estados» y
 * «Alta-Movil»): con {@code enVentana} el título lo pone la ventana, el cuerpo se desplaza y los botones
 * van en el pie de tinta. Los campos van en bloques numerados —quién es, cliente y cargo (solo el
 * supervisor), cuenta de acceso, contacto— y cada bloque dice a la derecha si está «Completo», si es
 * «Opcional» o lo que le falta; el botón final se apaga hasta tener lo obligatorio. Las tres direcciones
 * de las altas siguen sirviendo para un enlace guardado: ahí el mismo formulario es la página.
 */
@Component({
  selector: 'app-nueva-persona',
  imports: [ReactiveFormsModule, RouterLink, NgTemplateOutlet, Buscador, ContrasenaGenerada, Icono],
  templateUrl: './nueva-persona.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NuevaPersona {
  /** Lo pone la ruta, no el usuario: cada clase de alta tiene su propia dirección. */
  readonly clase = input.required<ClaseDeAlta>();

  /** El cliente que supervisará, si se abrió desde su ficha. En la página llega por `?cliente=`. */
  readonly cliente = input<string>();

  /** Dentro de una ventana: sin título propio, con el cuerpo que se desplaza y el pie de tinta. */
  readonly enVentana = input(false);

  /** «Cancelar» en la ventana: quien la abrió la cierra. */
  readonly cancelado = output<void>();

  /** «Listo» en la ventana, tras enseñar la contraseña: quien la abrió la cierra. */
  readonly terminado = output<void>();

  private readonly api = inject(PersonaApi);
  private readonly clientes = inject(ClienteApi);
  private readonly sesion = inject(Sesion);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder);
  private readonly anfitrion = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  private readonly cuerpo = viewChild<ElementRef<HTMLElement>>('cuerpo');

  protected readonly receta = computed(() => RECETAS_DE_ALTA[this.clase()]);

  protected readonly altaDeIngeniero = this.api.registrarConCuenta('engineers');
  protected readonly altaDeAdministrador = this.api.registrarConCuenta('admins');
  protected readonly altaDeSupervisor = this.api.registrarConCuenta('supervisors');
  protected readonly nombramiento = this.clientes.nombrarSupervisor();

  /** El cliente ya puesto, que solo cuenta en el alta de un supervisor. */
  protected readonly clienteDeLaRuta = computed(() =>
    this.clase() === 'supervisor' ? (this.cliente() ?? '') : '',
  );
  protected readonly clienteDelAlta = this.clientes.detalle(this.clienteDeLaRuta);

  /** Un supervisor elige su cliente si no lo trae la ruta y quien lo registra puede nombrarlo. */
  protected readonly eligeCliente = computed(
    () =>
      this.clase() === 'supervisor' &&
      !this.clienteDeLaRuta() &&
      this.sesion.puede('client.read') &&
      this.sesion.puede('client.write'),
  );

  /** El bloque «Cliente y cargo»: solo el supervisor, y solo si hay cliente puesto o se puede elegir. */
  protected readonly llevaCliente = computed(() => !!this.clienteDeLaRuta() || this.eligeCliente());

  /** La persona ya existe y falta nombrarla: el formulario no debe volver a enviarse. */
  protected readonly pendiente = signal(false);

  /**
   * Quién quedó registrado, con el usuario y la contraseña temporal que generó el servidor (2026-12-18).
   * Se enseña una vez: vive solo en esta señal —la mutación la suelta al llegar— y se va con el componente
   * o con «Registrar otra persona».
   */
  protected readonly registrada = signal<Registrada | null>(null);

  /**
   * Se está enseñando la contraseña. La ventana no se cierra entonces con Escape: un Escape por reflejo
   * la perdería y obligaría a restablecerla desde la ficha. La equis y «Listo» sí (revisión, 2026-12-18).
   */
  readonly ensenaContrasena = computed(() => this.registrada() !== null);

  protected readonly formulario = this.fb.nonNullable.group({
    cedula: ['', [Validators.required, Validators.maxLength(10)]],
    primerNombre: ['', Validators.required],
    segundoNombre: '',
    primerApellido: ['', Validators.required],
    segundoApellido: '',
    nombreUsuario: ['', Validators.required],
    // Vacío, el alta no nombra en ningún cliente.
    clienteElegido: '',
    cargo: ['', Validators.maxLength(80)],
    correos: this.fb.array([this.correoVacio(true)]),
    telefonos: this.fb.array([] as ReturnType<NuevaPersona['telefonoVacio']>[]),
  });

  /** Lo escrito, como señal: un formulario reactivo no lo es. */
  private readonly valores = toSignal(this.formulario.valueChanges, {
    initialValue: this.formulario.getRawValue(),
  });

  /**
   * Cuenta los cambios del formulario —valor, validez, lo tocado—, para que lo que dependa de su estado
   * se recalcule: el buscador del cliente cambia la validez sin cambiar el valor.
   */
  private readonly cambios = toSignal(this.formulario.events.pipe(scan((n) => n + 1, 0)), {
    initialValue: 0,
  });

  /** Para qué cliente es el alta de un supervisor: el de la ruta, o el elegido. */
  protected readonly idCliente = computed(
    () =>
      this.clienteDeLaRuta() || (this.eligeCliente() ? (this.valores().clienteElegido ?? '') : ''),
  );

  /** El cargo solo tiene sentido si hay en qué cliente nombrarlo. */
  protected readonly pideCargo = computed(
    () => this.clase() === 'supervisor' && !!this.idCliente(),
  );

  private readonly listaDeClientes = this.clientes.listar(this.eligeCliente);

  /** Solo lo vigente: un cliente retirado no admite a nadie nuevo. */
  protected readonly opcionesDeCliente = computed<readonly Opcion[]>(() =>
    (this.listaDeClientes.data() ?? [])
      .filter((c) => c.estadoActivo !== false && !!c.id && !!c.razonSocial)
      .map((c) => ({ id: c.id!, etiqueta: c.razonSocial! })),
  );

  /** El nombre del cliente del alta, ya puesto o elegido: para decir en cuál se la está nombrando. */
  protected readonly nombreDelCliente = computed(() => {
    const id = this.idCliente();

    return (
      this.clienteDelAlta.data()?.razonSocial ??
      this.opcionesDeCliente().find((opcion) => opcion.id === id)?.etiqueta ??
      'su cliente'
    );
  });

  /** El nombre del cliente en el que quedó nombrada, para decirlo al terminar. */
  protected readonly clienteNombrado = computed(() => {
    const id = this.registrada()?.nombradoEn;

    if (!id) {
      return '';
    }

    return (
      this.clienteDelAlta.data()?.razonSocial ??
      this.opcionesDeCliente().find((opcion) => opcion.id === id)?.etiqueta ??
      ''
    );
  });

  protected get correos(): FormArray {
    return this.formulario.get('correos') as FormArray;
  }

  protected get telefonos(): FormArray {
    return this.formulario.get('telefonos') as FormArray;
  }

  /**
   * Lo que dice cada bloque a la derecha de su título: «Completo», «Opcional» o lo que le falta, que va en
   * rojo. Es lo que explica por qué el botón final está apagado.
   */
  protected readonly estados = computed(() => {
    this.cambios();
    const c = this.formulario.controls;
    const falta = (control: { value: string }) => !control.value.trim();

    const quien = [
      falta(c.cedula) ? 'la cédula' : '',
      falta(c.primerNombre) ? 'el primer nombre' : '',
      falta(c.primerApellido) ? 'el primer apellido' : '',
    ].filter(Boolean);
    const correos = this.correos.controls.map((grupo) => grupo.get('correoPersona')!);

    return {
      quien: lista(quien),
      cliente: c.clienteElegido.invalid ? 'Elija un cliente de la lista' : null,
      cuenta: falta(c.nombreUsuario) ? 'Falta el nombre de usuario' : null,
      contacto: !(correos[0]?.value ?? '').trim()
        ? 'Falta un correo'
        : correos.some((correo) => correo.invalid)
          ? 'Un correo está mal escrito'
          : null,
    };
  });

  /** Todo lo obligatorio está: solo entonces se enciende el botón final. */
  protected readonly completo = computed(() => {
    this.cambios();

    return this.formulario.valid;
  });

  /**
   * Registrando o nombrando en el cliente. Lo lee también la ventana: mientras tanto no se cierra, porque
   * el servidor ya está creando la cuenta, y cerrar perdería la contraseña y dejaría sin nombrar al
   * supervisor (revisión, 2026-12-18).
   */
  readonly enCurso = computed(
    () =>
      this.altaDeIngeniero.isPending() ||
      this.altaDeAdministrador.isPending() ||
      this.altaDeSupervisor.isPending() ||
      this.nombramiento.isPending(),
  );

  protected readonly hayError = computed(
    () =>
      this.altaDeIngeniero.isError() ||
      this.altaDeAdministrador.isError() ||
      this.altaDeSupervisor.isError(),
  );
  protected readonly mensajeDeError = computed(() => traducirError(this.fallo()));
  protected readonly detalles = computed(() => detallesDe(this.fallo()));

  /** «Cancelar» en la ventana; mientras registra no hace nada, y el botón lo dice con aria-disabled. */
  protected cancelar(): void {
    if (this.enCurso()) {
      return;
    }

    this.cancelado.emit();
  }

  protected anadirCorreo(): void {
    this.correos.push(this.correoVacio(false));
  }

  protected anadirTelefono(): void {
    this.telefonos.push(this.telefonoVacio());
  }

  protected quitar(cual: 'correos' | 'telefonos', indice: number): void {
    (cual === 'correos' ? this.correos : this.telefonos).removeAt(indice);

    // El primer correo es el de la cuenta, y es obligatorio: si se quitó el que lo era, lo es el nuevo.
    if (cual === 'correos') {
      const primero = this.correos.at(0)?.get('correoPersona');

      primero?.setValidators([Validators.required, Validators.email]);
      primero?.updateValueAndValidity();
    }
  }

  protected registrar(): void {
    if (this.enCurso()) {
      return;
    }

    if (this.formulario.invalid) {
      this.formulario.markAllAsTouched();

      return;
    }

    const v = this.formulario.getRawValue();
    const alta = {
      cedula: v.cedula.trim(),
      primerNombre: v.primerNombre.trim(),
      // Los opcionales se mandan ausentes y no vacios: una cadena vacia no es «no tiene segundo
      // nombre», es un segundo nombre en blanco.
      segundoNombre: v.segundoNombre.trim() || undefined,
      primerApellido: v.primerApellido.trim(),
      segundoApellido: v.segundoApellido.trim() || undefined,
      nombreUsuario: v.nombreUsuario.trim(),
      emailPersonList: v.correos
        .map((c) => (c.correoPersona ?? '').trim())
        .filter(Boolean)
        .map((correoPersona) => ({ correoPersona })),
      phonePersonList: v.telefonos
        .map((t) => (t.telefonoPersona ?? '').trim())
        .filter(Boolean)
        .map((telefonoPersona) => ({ telefonoPersona })),
    };

    switch (this.clase()) {
      case 'ingeniero':
        this.altaDeIngeniero.mutate(alta, {
          onSuccess: (respuesta) => this.apuntar(respuesta, this.altaDeIngeniero),
        });
        break;
      case 'administrador':
        this.altaDeAdministrador.mutate(alta, {
          onSuccess: (respuesta) => this.apuntar(respuesta, this.altaDeAdministrador),
        });
        break;
      case 'supervisor':
        this.altaDeSupervisor.mutate(alta, {
          onSuccess: (respuesta) => {
            this.apuntar(respuesta, this.altaDeSupervisor);
            this.nombrarEnSuCliente(respuesta.persona?.identificador);
          },
        });
        break;
    }
  }

  /**
   * «Listo»: suelta la contraseña y, en la ventana, la cierra; en la página, va a la ficha del cliente si
   * se la nombró en uno, si no al listado.
   */
  protected terminar(): void {
    // Hasta que vuelva el nombramiento no se sabe adónde ir ni si hay que avisar de que falló.
    if (this.nombramiento.isPending()) {
      return;
    }

    const nombradoEn = this.registrada()?.nombradoEn;

    this.registrada.set(null);

    if (this.enVentana()) {
      this.terminado.emit();

      return;
    }

    void this.router.navigate(nombradoEn ? ['/clientes', nombradoEn] : ['/personas']);
  }

  /** «Registrar otra persona»: el formulario vacío, de la misma clase, y la contraseña olvidada. */
  protected otraPersona(): void {
    if (this.nombramiento.isPending()) {
      return;
    }

    // El nombramiento anterior no debe avisar de nada sobre el formulario nuevo.
    this.nombramiento.reset();
    this.registrada.set(null);
    this.pendiente.set(false);
    this.telefonos.clear();
    while (this.correos.length > 1) {
      this.correos.removeAt(1);
    }
    this.formulario.reset();
    this.enfocar('#cedula');
  }

  /**
   * Copia lo que devolvió el alta a la señal y suelta la mutación, que lo guardaría cinco minutos: la
   * contraseña no queda en ningún otro sitio.
   */
  private apuntar(respuesta: CredencialesDePersona, mutacion: { reset: () => void }): void {
    this.registrada.set({
      nombre: respuesta.persona ? nombreCompleto(respuesta.persona) : '',
      usuario: respuesta.nombreUsuario ?? '',
      contrasena: respuesta.passwordTemporal ?? '',
      nombradoEn: null,
    });
    mutacion.reset();
    // El formulario se va y en su sitio sale lo registrado: el foco, a su nombre.
    this.enfocar('[data-registrada-nombre]');
  }

  /**
   * Nombra a la persona recién creada supervisora del cliente de la ruta o del elegido, con su cargo.
   * Si no se puede, la persona ya existe: se dice así, junto a su contraseña, que no se puede perder.
   */
  private nombrarEnSuCliente(idPersona: string | undefined): void {
    const idCliente = this.idCliente();

    if (!idCliente || !idPersona) {
      return;
    }

    this.nombramiento.mutate(
      { id: idCliente, idPersona, cargo: this.formulario.controls.cargo.value },
      {
        onSuccess: () => this.registrada.update((r) => (r ? { ...r, nombradoEn: idCliente } : r)),
        onError: () => this.pendiente.set(true),
      },
    );
  }

  /**
   * En la ventana, la lista de sugerencias del cliente cuelga del campo dentro del cuerpo que se desliza,
   * y su parte de abajo quedaba bajo el pie: se veían 7 de 10 clientes a 1440×900 y 2 a 320×640 (QA,
   * 2026-12-18). Al abrirse o cambiar, el cuerpo se desliza lo justo para enseñarla entera, sin subir el
   * campo por encima del borde de arriba; si aun así no cabe, la lista se desliza por dentro.
   */
  protected mostrarSugerencias(): void {
    if (!this.enVentana()) {
      return;
    }

    afterNextRender(
      () => {
        const cuerpo = this.cuerpo()?.nativeElement;
        const lista = cuerpo?.querySelector<HTMLElement>('#clienteElegido-lista');
        const campo = cuerpo?.querySelector<HTMLElement>('#clienteElegido');

        if (!cuerpo || !lista || !campo) {
          return;
        }

        const visto = cuerpo.getBoundingClientRect();
        const sobra = lista.getBoundingClientRect().bottom - visto.bottom;
        const hastaArriba = campo.getBoundingClientRect().top - visto.top;

        if (sobra > 0 && hastaArriba > 0) {
          cuerpo.scrollTop += Math.min(sobra, hastaArriba);
        }
      },
      { injector: this.injector },
    );
  }

  /** Lleva el foco a {@code selector} en cuanto la plantilla lo pinte. */
  private enfocar(selector: string): void {
    afterNextRender(
      () => this.anfitrion.nativeElement.querySelector<HTMLElement>(selector)?.focus(),
      { injector: this.injector },
    );
  }

  private fallo(): unknown {
    return (
      this.altaDeIngeniero.error() ??
      this.altaDeAdministrador.error() ??
      this.altaDeSupervisor.error()
    );
  }

  /** El primer correo es obligatorio: con él se crea el usuario, lo exige el contrato. */
  private correoVacio(primero: boolean) {
    return this.fb.nonNullable.group({
      correoPersona: ['', primero ? [Validators.required, Validators.email] : Validators.email],
    });
  }

  private telefonoVacio() {
    return this.fb.nonNullable.group({ telefonoPersona: '' });
  }
}

/** «Completo», o lo que falta: «Falta la cédula», «Faltan la cédula y el primer nombre». */
function lista(faltan: readonly string[]): string | null {
  if (!faltan.length) {
    return null;
  }

  const juntas =
    faltan.length === 1
      ? faltan[0]
      : `${faltan.slice(0, -1).join(', ')} y ${faltan[faltan.length - 1]}`;

  return `${faltan.length === 1 ? 'Falta' : 'Faltan'} ${juntas}`;
}

/** Lo que se enseña al terminar un alta: una vez, y se olvida. */
interface Registrada {
  readonly nombre: string;
  readonly usuario: string;
  readonly contrasena: string;
  /** El cliente en el que se la nombró supervisora, si se la nombró. */
  readonly nombradoEn: string | null;
}

import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  Injector,
  input,
  signal,
  untracked,
} from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ContrasenaGenerada } from '../contrasena-generada';
import { Icono } from '../../../shared/icono/icono';
import { nombreCompleto, PersonaApi } from '../persona-api';
import { Sesion } from '../../../core/auth/sesion';
import {
  ETIQUETA_DE_TIPO_DE_PERSONA,
  exigeEscalonDeArriba,
  Persona,
  TipoDePersona,
} from '../../../core/api/tipos';
import { detallesDe, traducirError } from '../../../core/errores/traducir';

/**
 * La ficha de una persona: sus datos, sus contactos, su edición y su baja.
 *
 * <p><b>Se edita aquí mismo y no en una pantalla aparte</b>, al contrario que un cliente o una sede, y
 * la razón no es de gusto: <b>el permiso depende de la fila</b>. Tocar a alguien de la casa —ingeniero o
 * administrador— exige {@code super.person.write}, y a alguien del cliente, {@code person.write}; lo
 * decide el tipo de esa persona concreta. Una ruta aparte tendría que declarar una autoridad fija
 * <i>antes</i> de saber a quién va a cargar, y adivinaría. Aquí la persona ya está cargada cuando hay
 * que decidir, que es la misma razón por la que el backend resuelve esto en un bean y no en la
 * anotación.
 *
 * <p><b>El tipo se ve y no se cambia</b>, y es una decisión consciente: cambiarlo <b>no mueve al
 * usuario de grupo en Keycloak</b>, de modo que quien deja de ser ingeniero conserva sus permisos. Es
 * una deuda conocida y heredada; ofrecer el campo sería ofrecer una acción cuya consecuencia el
 * servidor no completa. La ficha lo dice en voz alta en lugar de esconderlo.
 *
 * <p><b>Los correos y los teléfonos se gestionan aquí mismo</b>, y cada uno es una llamada suelta a su
 * sub-recurso: el API no admite mandar la lista completa. Retirar uno <b>no lo borra</b>, apaga su
 * estado; la ficha solo pinta los vigentes.
 *
 * <p><b>Desde el 2026-12-18 con la distribución B</b> (cambio 1 de la revisión antes de producción,
 * maquetas «Persona-B», «Persona-B-Movil» y «Persona-Estados»), como la ficha de la orden: una cabecera con
 * el nombre, las acciones y cuatro cajas —estado, función, cédula y usuario—, una franja de tinta para el
 * acceso y los correos y los teléfonos lado a lado. Los botones, sin borde y con icono, y un solo rojo a
 * la vez. Los datos, las acciones y los permisos son los de antes.
 *
 * <p><b>La edición es un `PUT` que manda la persona entera</b> —{@code person} se migró antes de que la
 * convención de solo `PATCH` se fijara—, así que el formulario envía también lo que no se tocó. Los
 * correos y los teléfonos no viajan en ese cuerpo: son sub-recursos con sus propias rutas.
 */
@Component({
  selector: 'app-detalle-persona',
  imports: [ReactiveFormsModule, RouterLink, ContrasenaGenerada, Icono],
  templateUrl: './detalle-persona.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DetallePersona {
  readonly id = input.required<string>();

  private readonly api = inject(PersonaApi);
  private readonly sesion = inject(Sesion);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder);
  private readonly anfitrion = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  protected readonly persona = this.api.detalle(this.id);

  protected readonly edicion = this.api.editar();
  protected readonly baja = this.api.retirar();
  protected readonly reactivacion = this.api.reactivar();

  /**
   * Lo que está abierto en la ficha, si hay algo (2026-12-18, distribución B): editar los datos, confirmar
   * el retiro, confirmar el restablecimiento, dar acceso o añadir un correo o un teléfono.
   *
   * <p>Uno solo a la vez, porque cada uno trae su botón rojo y la ficha no lleva más que uno (R25): abrir
   * uno cierra el que hubiera. Mientras algo está abierto, «Editar datos» pasa de rojo a suave.
   */
  protected readonly abierto = signal<Abierto>(null);

  /**
   * Si esta sesión puede escribir sobre <b>esta</b> persona.
   *
   * <p>Es la escalera del backend, con la misma tabla: la gente de la casa un escalón por encima de la
   * del cliente. Y el administrador la cruza entera por la expansión de {@code admin.full}… salvo el
   * escalón de arriba, que es justo lo que el prefijo {@code super.} marca.
   */
  protected readonly puedeEscribir = computed(() => {
    const tipo = this.persona.data()?.tipoPersona;

    if (!tipo) {
      return false;
    }

    return this.sesion.puede(
      exigeEscalonDeArriba(tipo) ? 'super.person.write' : 'person.write',
    );
  });

  protected readonly nombre = computed(() => {
    const datos = this.persona.data();

    return datos ? nombreCompleto(datos) : '';
  });

  protected readonly funciones = computed(() => {
    const tipo = this.persona.data()?.tipoPersona as TipoDePersona | undefined;

    return tipo ? ETIQUETA_DE_TIPO_DE_PERSONA[tipo] : '';
  });

  /** Solo los activos: un correo retirado se queda en la base y no se pinta como vigente. */
  protected readonly correos = computed(() =>
    (this.persona.data()?.emailPersonList ?? []).filter((correo) => correo.estadoActivo),
  );
  protected readonly telefonos = computed(() =>
    (this.persona.data()?.phonePersonList ?? []).filter((telefono) => telefono.estadoActivo),
  );

  // --- Contactos ---------------------------------------------------------------

  protected readonly altaDeCorreo = this.api.anadirCorreo();
  protected readonly bajaDeCorreo = this.api.retirarCorreo();
  protected readonly correoDeCuenta = this.api.usarCorreoParaLaCuenta();

  // --- La cuenta: restablecer la contraseña -------------------------------------

  /**
   * Desde el 2026-12-18 la contraseña temporal la genera el servidor: restablecer pide confirmar, porque
   * la de hoy deja de servir y se cierran las sesiones abiertas de la cuenta, y después la enseña una vez.
   */
  protected readonly restablecimiento = this.api.restablecerContrasena();

  /**
   * La contraseña que el servidor acaba de generar, con la persona a la que pertenece (R4, 2026-12-18).
   *
   * <p>Vive aquí y en ningún otro sitio: la mutación la suelta en cuanto llega y no la guarda en caché. Se
   * va al salir de la ficha, porque se va el componente, y al pasar a otra persona sin salir, porque el
   * router reutiliza esta ficha y la de otra persona no debe heredarla. «Dar acceso» cambia el
   * identificador de la persona, así que se apunta con el nuevo.
   */
  protected readonly credenciales = signal<Credenciales | null>(null);
  /** Las últimas a las que se llevó el foco: se enfoca una vez, no en cada recarga de la ficha. */
  private credencialesEnfocadas: Credenciales | null = null;
  protected readonly credencialesDeEsta = computed(() => {
    const credenciales = this.credenciales();

    return credenciales?.idPersona === this.id() ? credenciales : null;
  });

  // --- La cuenta: darla a quien no la tiene (2026-11-02) ---------------------------

  /**
   * Las fichas que eran encargados hasta V53 son supervisores sin cuenta: no pueden entrar ni aprobar
   * desde la suya. Mientras no se sepa, la sección se comporta como si la tuviera.
   */
  protected readonly cuenta = this.api.cuenta(this.id);
  protected readonly sinCuenta = computed(() => this.cuenta.data()?.tieneCuenta === false);

  protected readonly acceso = this.api.darAcceso();

  /** El correo con el que entra hoy: el marcado como de la cuenta. */
  protected readonly correoDeLaCuenta = computed(
    () => this.correos().find((correo) => correo.principal)?.correoPersona,
  );

  /** El correo con el que entrará: el de la cuenta si la ficha marca uno, si no el primero vigente. */
  protected readonly correoDeLaCuentaNueva = computed(
    () => (this.correos().find((correo) => correo.principal) ?? this.correos()[0])?.correoPersona,
  );

  protected readonly formularioDeCuentaNueva = this.fb.nonNullable.group({
    nombreUsuario: ['', Validators.required],
  });

  protected readonly altaDeTelefono = this.api.anadirTelefono();
  protected readonly bajaDeTelefono = this.api.retirarTelefono();

  protected readonly contactoNuevo = this.fb.nonNullable.group({
    correo: ['', Validators.email],
    telefono: '',
  });

  protected readonly formulario = this.fb.nonNullable.group({
    cedula: ['', [Validators.required, Validators.maxLength(10)]],
    primerNombre: ['', Validators.required],
    segundoNombre: '',
    primerApellido: ['', Validators.required],
    segundoApellido: '',
  });

  protected readonly hayError = computed(
    () =>
      this.persona.isError() ||
      this.edicion.isError() ||
      this.baja.isError() ||
      this.reactivacion.isError() ||
      this.altaDeCorreo.isError() ||
      this.bajaDeCorreo.isError() ||
      this.correoDeCuenta.isError() ||
      this.restablecimiento.isError() ||
      this.acceso.isError() ||
      this.altaDeTelefono.isError() ||
      this.bajaDeTelefono.isError(),
  );
  protected readonly mensajeDeError = computed(() =>
    traducirError(
      this.persona.error() ??
        this.edicion.error() ??
        this.baja.error() ??
        this.reactivacion.error() ??
        this.altaDeCorreo.error() ??
        this.bajaDeCorreo.error() ??
        this.correoDeCuenta.error() ??
        this.restablecimiento.error() ??
        this.acceso.error() ??
        this.altaDeTelefono.error() ??
        this.bajaDeTelefono.error(),
    ),
  );
  protected readonly detalles = computed(() => detallesDe(this.edicion.error()));

  constructor() {
    // Otra persona en la misma ficha: lo generado para la anterior no se queda a la vista.
    effect(() => {
      const id = this.id();

      untracked(() => {
        if (this.credenciales() && this.credenciales()!.idPersona !== id) {
          this.credenciales.set(null);
        }
        // Y nada de lo que estuviera abierto pasa a la otra persona, tampoco lo escrito en el editor.
        if (this.abierto() !== null) {
          this.abierto.set(null);
        }
        this.devolverFormulario();
      });
    });

    // Lo generado, en cuanto se pinta: el botón que lo pidió ya no está («Generar contraseña», «Crear la
    // cuenta»), así que el foco va a lo que lo enseña y el lector lo lee. Tras «Dar acceso» eso pasa
    // cuando la navegación al identificador nuevo termina y llega su ficha (revisión, 2026-12-18).
    effect(() => {
      const nuevas = this.credencialesDeEsta();

      if (!nuevas || !this.persona.data() || nuevas === this.credencialesEnfocadas) {
        return;
      }

      this.credencialesEnfocadas = nuevas;
      untracked(() => this.enfocar('[data-credenciales]'));
    });

    // Vuelca lo que el servidor tiene, y solo mientras nadie haya escrito: cada recarga de la cache
    // -y hay una tras cada guardado- pisaria lo que la persona esta tecleando.
    effect(() => {
      const datos = this.persona.data();

      if (!datos || this.formulario.dirty) {
        return;
      }

      this.formulario.patchValue(valoresDe(datos), { emitEvent: false });
    });
  }

  protected guardar(): void {
    const datos = this.persona.data();

    // El botón va con aria-disabled mientras guarda, para no perder el foco: no basta para no reenviar.
    if (this.edicion.isPending()) {
      return;
    }

    if (this.formulario.invalid || !datos) {
      this.formulario.markAllAsTouched();

      return;
    }

    const v = this.formulario.getRawValue();

    this.edicion.mutate(
      {
        id: this.id(),
        cambio: {
          cedula: v.cedula.trim(),
          primerNombre: v.primerNombre.trim(),
          segundoNombre: v.segundoNombre.trim() || undefined,
          primerApellido: v.primerApellido.trim(),
          segundoApellido: v.segundoApellido.trim() || undefined,
          // El tipo viaja TAL CUAL esta: el contrato lo exige en el cuerpo y esta pantalla no lo
          // ofrece para cambiar, porque cambiarlo no mueve al usuario de grupo en Keycloak.
          tipoPersona: datos.tipoPersona!,
        },
      },
      {
        onSuccess: () => {
          this.formulario.markAsPristine();
          this.abierto.set(null);
        },
      },
    );
  }

  protected anadirCorreo(): void {
    if (this.altaDeCorreo.isPending()) {
      return;
    }

    const correo = this.contactoNuevo.controls.correo.value.trim();

    if (!correo || this.contactoNuevo.controls.correo.invalid) {
      this.contactoNuevo.controls.correo.markAsTouched();

      return;
    }

    this.altaDeCorreo.mutate(
      { idPersona: this.id(), contacto: { correoPersona: correo } },
      { onSuccess: () => this.cerrarContacto() },
    );
  }

  protected anadirTelefono(): void {
    if (this.altaDeTelefono.isPending()) {
      return;
    }

    const telefono = this.contactoNuevo.controls.telefono.value.trim();

    if (!telefono) {
      return;
    }

    this.altaDeTelefono.mutate(
      { idPersona: this.id(), contacto: { telefonoPersona: telefono } },
      { onSuccess: () => this.cerrarContacto() },
    );
  }

  protected retirarCorreo(idContacto: string): void {
    this.bajaDeCorreo.mutate({ idPersona: this.id(), idContacto });
  }

  /** Abre {@code que} y cierra lo que hubiera abierto: un solo rojo a la vez. */
  protected abrir(que: Exclude<Abierto, null>): void {
    // Abrir otra cosa cierra el editor: lo escrito sin guardar se descarta.
    if (this.abierto() === 'editar' && que !== 'editar') {
      this.devolverFormulario();
    }
    if (que === 'correo' || que === 'telefono') {
      this.contactoNuevo.reset();
    }
    if (que === 'acceso') {
      this.formularioDeCuentaNueva.reset();
      this.acceso.reset();
    }
    if (que === 'restablecer') {
      this.restablecimiento.reset();
    }
    this.abierto.set(que);
    // El botón que lo abrió desaparece o se apaga: el foco va a lo primero de lo que se abrió.
    this.enfocar(PRIMERO_DE[que]);
  }

  /** Cierra lo abierto y devuelve el foco al botón que lo abrió. */
  protected cerrar(): void {
    const que = this.abierto();

    this.abierto.set(null);
    if (que === 'editar') {
      this.devolverFormulario();
    }
    if (que) {
      this.enfocar(QUIEN_ABRE[que]);
    }
  }

  /**
   * Deja el formulario de edición con lo que el servidor tiene y sin tocar, al cerrarse sin guardar por
   * cualquier camino (revisión, 2026-12-18). Si se quedara sucio, el efecto que vuelca lo del servidor
   * dejaría de hacerlo, y en la ficha de otra persona un «Guardar» mandaría los nombres de la anterior.
   * Cambia los valores de los controles que hay; no crea controles nuevos.
   */
  private devolverFormulario(): void {
    this.formulario.reset(valoresDe(this.persona.data()));
  }

  /** Lleva el foco a {@code selector} en cuanto la plantilla lo pinte. */
  private enfocar(selector: string): void {
    afterNextRender(
      () => this.anfitrion.nativeElement.querySelector<HTMLElement>(selector)?.focus(),
      { injector: this.injector },
    );
  }

  /** Pide al servidor una contraseña nueva y la enseña una vez. */
  protected restablecer(): void {
    if (this.restablecimiento.isPending()) {
      return;
    }

    const idPersona = this.id();

    this.restablecimiento.mutate(idPersona, {
      onSuccess: (respuesta) => {
        this.abierto.set(null);
        this.credenciales.set({
          idPersona,
          usuario: respuesta.nombreUsuario ?? '',
          contrasena: respuesta.passwordTemporal ?? '',
          motivo: 'restablecida',
        });
        // La mutación la soltaría a los cinco minutos; así se va ya, y solo queda en la señal.
        this.restablecimiento.reset();
      },
    });
  }

  /**
   * Crea la cuenta y lleva a la ficha con su identificador nuevo: el viejo deja de existir, porque el
   * de una persona es el de su usuario y Keycloak no deja elegirlo. Sustituye la entrada del historial
   * para que «atrás» no vuelva a una ficha que ya no está.
   */
  protected darAcceso(): void {
    if (this.formularioDeCuentaNueva.invalid) {
      this.formularioDeCuentaNueva.markAllAsTouched();

      return;
    }

    if (this.acceso.isPending()) {
      return;
    }

    const v = this.formularioDeCuentaNueva.getRawValue();

    this.acceso.mutate(
      { idPersona: this.id(), acceso: { nombreUsuario: v.nombreUsuario.trim() } },
      {
        onSuccess: (respuesta) => {
          // La persona llega anidada desde el 2026-12-18, junto al usuario y la contraseña generada.
          const idNuevo = respuesta.persona?.identificador ?? this.id();

          this.abierto.set(null);
          this.formularioDeCuentaNueva.reset();
          this.credenciales.set({
            idPersona: idNuevo,
            usuario: respuesta.nombreUsuario ?? '',
            contrasena: respuesta.passwordTemporal ?? '',
            motivo: 'acceso',
          });
          this.acceso.reset();
          void this.router.navigate(['/personas', idNuevo], { replaceUrl: true });
        },
      },
    );
  }

  protected usarParaLaCuenta(idContacto: string): void {
    this.correoDeCuenta.mutate({ idPersona: this.id(), idContacto });
  }

  protected retirarTelefono(idContacto: string): void {
    this.bajaDeTelefono.mutate({ idPersona: this.id(), idContacto });
  }

  private cerrarContacto(): void {
    this.contactoNuevo.reset();
    this.abierto.set(null);
  }

  /** Se queda en la ficha: la consulta se recarga y aparecen otra vez los botones de editar. */
  protected reactivar(): void {
    if (this.reactivacion.isPending()) {
      return;
    }

    this.reactivacion.mutate(this.id());
  }

  protected retirar(): void {
    if (this.baja.isPending()) {
      return;
    }

    this.baja.mutate(this.id(), {
      // Se vuelve al listado: quedarse en la ficha de alguien retirado invita a seguir tocandola.
      onSuccess: () => void this.router.navigate(['/personas']),
    });
  }
}

/** Lo que el formulario de edición muestra de una persona; sin persona, todo vacío. */
function valoresDe(datos: Persona | undefined) {
  return {
    cedula: datos?.cedula ?? '',
    primerNombre: datos?.primerNombre ?? '',
    segundoNombre: datos?.segundoNombre ?? '',
    primerApellido: datos?.primerApellido ?? '',
    segundoApellido: datos?.segundoApellido ?? '',
  };
}

/** Lo que puede estar abierto en la ficha: uno a la vez. */
type Abierto = 'editar' | 'retirar' | 'restablecer' | 'acceso' | 'correo' | 'telefono' | null;

/** Lo primero de cada cosa que se abre, que es donde va el foco al abrirla. */
const PRIMERO_DE: Readonly<Record<Exclude<Abierto, null>, string>> = {
  editar: '#cedula',
  retirar: '[data-confirmar-retiro]',
  restablecer: '[data-generar]',
  acceso: '#nombreUsuarioNuevo',
  correo: '#correoNuevo',
  telefono: '#telefonoNuevo',
};

/** El botón que abre cada cosa, que es adonde vuelve el foco al cerrarla. */
const QUIEN_ABRE: Readonly<Record<Exclude<Abierto, null>, string>> = {
  editar: '[data-editar]',
  retirar: '[data-retirar]',
  restablecer: '[data-restablecer]',
  acceso: '[data-dar-acceso]',
  correo: '[data-anadir-correo]',
  telefono: '[data-anadir-telefono]',
};

/** Lo que el servidor acaba de generar para una persona: se enseña una vez y se olvida. */
interface Credenciales {
  readonly idPersona: string;
  readonly usuario: string;
  readonly contrasena: string;
  /** Si se restableció la de una cuenta que ya existía o se dio una cuenta nueva. */
  readonly motivo: 'restablecida' | 'acceso';
}

import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable, Signal } from '@angular/core';
import {
  injectInfiniteQuery,
  injectMutation,
  injectQuery,
  injectQueryClient,
  keepPreviousData,
} from '@tanstack/angular-query-experimental';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  AccesoNuevo,
  CambioDePersona,
  ConsultaDePersonas,
  ContrasenaRestablecida,
  CredencialesDePersona,
  CuentaDePersona,
  NuevoUsuario,
  Persona,
  ResumenDePersonas,
} from '../../core/api/tipos';

/**
 * La unica puerta al modulo de personas.
 *
 * <p><b>Tres altas y no una, y eso no es ruido del API: son tres hechos distintos.</b> Las tres crean
 * la persona y su cuenta en Keycloak, por lo que exigen correo y nombre de usuario; la contrasena
 * inicial la genera el servidor (2026-12-18). El tipo no viaja en el cuerpo: lo dice la ruta, de modo que no se puede pedir «un
 * ingeniero» y mandar «ADMIN» en el campo. Hasta V53 (2026-11-01) habia una cuarta, sin cuenta, para
 * los encargados del cliente.
 *
 * <p><b>Y quien puede usar cada una depende de QUE es esa persona</b>, que es la escalera de usuarios
 * del backend: la gente de la casa —ingenieros y administradores— exige {@code super.person.write}, y
 * la del cliente {@code person.write}. Las pantallas no autorizan, ocultan: el servidor comprueba
 * igual, pero ofrecer un boton que va a dar 403 es ofrecer algo que no existe.
 *
 * <p><b>La edicion es PUT y no PATCH</b>, al contrario que el resto del API. No es un despiste de esta
 * clase: {@code person} se migro antes de que la convencion se fijara y conserva tres PUT del sistema
 * original. Esta anotado como deuda; aqui se refleja lo que el contrato publica, no lo que deberia
 * publicar. La consecuencia practica importa: <b>un PUT manda la persona entera</b>, asi que un campo
 * que se deje fuera se borra.
 */
@Injectable({ providedIn: 'root' })
export class PersonaApi {
  private readonly http = inject(HttpClient);
  private readonly queryClient = injectQueryClient();

  private readonly url = `${environment.api}/v1/api/persons`;

  static readonly CLAVE = ['personas'] as const;

  /** El listado armado en el servidor: cuelga de {@code CLAVE}, y lo recarga cualquier escritura de aquí. */
  static readonly CLAVE_RESUMEN = [...PersonaApi.CLAVE, 'resumen'] as const;

  static claveDetalle(id: string) {
    return [...PersonaApi.CLAVE, id] as const;
  }

  /** Admite una senal que la apaga, como {@code ClienteApi.listar}: no todos tienen {@code person.read}. */
  listar(habilitada?: Signal<boolean>) {
    return injectQuery(() => ({
      queryKey: PersonaApi.CLAVE,
      queryFn: () => firstValueFrom(this.http.get<Persona[]>(this.url)),
      enabled: habilitada ? habilitada() : true,
    }));
  }

  /**
   * El listado de personas, de quince en quince, buscado y filtrado en el servidor (2026-12-04).
   *
   * <p>Una consulta infinita: cada página se pide al llegar al final de la anterior, y otra búsqueda u
   * otro filtro empiezan otra lista. Mientras llega la primera página de otra búsqueda se queda la
   * anterior.
   */
  resumen(consulta: Signal<ConsultaDePersonas>) {
    return injectInfiniteQuery(() => {
      const { q, tipos, tamano } = consulta();
      const filtros: Record<string, string | number | readonly string[]> = { tamano };
      if (q) filtros['q'] = q;
      if (tipos.length) filtros['tipo'] = [...tipos].sort();

      return {
        queryKey: [...PersonaApi.CLAVE_RESUMEN, filtros],
        queryFn: ({ pageParam }: { pageParam: number }) =>
          firstValueFrom(
            this.http.get<ResumenDePersonas>(`${this.url}/overview`, {
              params: { ...filtros, pagina: pageParam },
            }),
          ),
        initialPageParam: 0,
        // La siguiente, mientras queden: la última página dice cuántas hay en total.
        getNextPageParam: (ultima: ResumenDePersonas) => {
          const pagina = ultima.pagina ?? 0;
          return (pagina + 1) * (ultima.tamano ?? tamano) < (ultima.total ?? 0)
            ? pagina + 1
            : undefined;
        },
        placeholderData: keepPreviousData,
      };
    });
  }

  /**
   * Los datos de quien tiene la sesión, por {@code /persons/me}: un supervisor no tiene
   * {@code person.read} y no podría leerse por su identificador. <b>Nulo si la cuenta no tiene ficha</b>
   * —el SuperUsuario, creado a mano en Keycloak—, que es un estado y no un fallo.
   */
  yo(habilitada?: Signal<boolean>) {
    return injectQuery(() => ({
      queryKey: [...PersonaApi.CLAVE, 'yo'] as const,
      queryFn: () =>
        firstValueFrom(this.http.get<Persona>(`${this.url}/me`)).catch((fallo: unknown) => {
          if (fallo instanceof HttpErrorResponse && fallo.status === 404) {
            return null;
          }
          throw fallo;
        }),
      enabled: habilitada ? habilitada() : true,
    }));
  }

  detalle(id: Signal<string>) {
    return injectQuery(() => ({
      queryKey: PersonaApi.claveDetalle(id()),
      queryFn: () => firstValueFrom(this.http.get<Persona>(`${this.url}/${id()}`)),
      enabled: !!id(),
    }));
  }

  /**
   * Las tres altas, todas con cuenta. El tipo lo pone la ruta, no el cuerpo.
   *
   * <p>Tocan dos sistemas —la base y Keycloak— <b>sin transaccion que los envuelva</b>. El backend lo
   * resuelve en un orden concreto y, si el segundo paso falla, intenta deshacer el primero; cuando no
   * puede, lo deja escrito en su registro. Por eso los errores de Keycloak tienen mensaje propio en el
   * catalogo: no dicen que el formulario este mal.
   */
  registrarConCuenta(oficio: 'admins' | 'engineers' | 'supervisors') {
    return injectMutation(() => ({
      mutationFn: (usuario: NuevoUsuario) =>
        firstValueFrom(this.http.post<CredencialesDePersona>(`${this.url}/${oficio}`, usuario)),
      onSuccess: () => this.invalidar(),
      ...SIN_GUARDAR_LA_CONTRASENA,
    }));
  }

  /** Manda la persona entera: es un PUT, y lo que no viaje se pierde. */
  editar() {
    return injectMutation(() => ({
      mutationFn: ({ id, cambio }: { id: string; cambio: CambioDePersona }) =>
        firstValueFrom(this.http.put<Persona>(`${this.url}/${id}`, cambio)),
      onSuccess: () => this.invalidar(),
    }));
  }

  /**
   * Retira a la persona.
   *
   * <p>Se llama retirar y no borrar porque es lo que hace: la fila queda con su historia. Y hace una
   * cosa mas que conviene saber —<b>deshabilita su cuenta de Keycloak</b>—, con un limite:
   * <b>los tokens ya emitidos siguen valiendo hasta que caducan</b>, 300 s en el realm de desarrollo.
   * Retirar a alguien no lo echa de la sesion que ya tiene abierta.
   */
  retirar() {
    return injectMutation(() => ({
      mutationFn: (id: string) => firstValueFrom(this.http.delete<void>(`${this.url}/${id}`)),
      onSuccess: () => this.invalidar(),
    }));
  }

  /**
   * Vuelve a activar a una persona retirada (2026-11-22, pedido por el usuario), y a su cuenta de
   * Keycloak si la tiene, con la contraseña de antes. Es lo contrario de {@link retirar}.
   */
  reactivar() {
    return injectMutation(() => ({
      mutationFn: (id: string) =>
        firstValueFrom(this.http.patch<Persona>(`${this.url}/${id}/reactivation`, null)),
      onSuccess: () => this.invalidar(),
    }));
  }

  // --- Correos y telefonos: sub-recursos con sus propias rutas -----------------

  /**
   * Las seis operaciones de contacto, que son dos juegos de tres y se comportan igual.
   *
   * <p>Se generan en vez de escribirse seis veces porque lo unico que cambia es el segmento de la ruta
   * y el nombre del campo. Cada una invalida la persona entera: un correo no tiene consulta propia, vive
   * dentro de la ficha.
   *
   * <p><b>Un contacto no se borra, se retira</b> —{@code DELETE} apaga su estado y la fila se queda—,
   * como todo en este proyecto. La ficha solo pinta los vigentes.
   */
  anadirCorreo() {
    return this.anadirContacto<{ correoPersona: string }>('emails');
  }

  editarCorreo() {
    return this.editarContacto<{ correoPersona: string }>('emails');
  }

  retirarCorreo() {
    return this.retirarContacto('emails');
  }

  /**
   * Hace de un correo el de la cuenta de Keycloak (V40, 2026-10-17): con él se puede entrar y a él van
   * los avisos. El servidor lo lleva a Keycloak antes de guardarlo, y responde 409 si otra cuenta ya
   * lo usa.
   */
  usarCorreoParaLaCuenta() {
    return injectMutation(() => ({
      mutationFn: ({ idPersona, idContacto }: { idPersona: string; idContacto: string }) =>
        firstValueFrom(
          this.http.patch<Persona>(`${this.url}/${idPersona}/emails/${idContacto}/primary`, null),
        ),
      onSuccess: () => this.invalidar(),
    }));
  }

  /**
   * Pone una contraseña temporal en la cuenta de la persona (2026-10-17): al entrar con ella, Keycloak
   * le obliga a cambiarla. Es como se resuelve una contraseña olvidada sin servidor de correo. No toca
   * la ficha, así que no invalida nada.
   *
   * <p><b>Desde el 2026-12-18 la genera el servidor</b>: la petición va sin cuerpo y la respuesta trae el
   * usuario y la contraseña, que la pantalla enseña una vez. Y cierra las sesiones que la cuenta tenga
   * abiertas: si no puede cerrarlas, falla y no la devuelve.
   */
  restablecerContrasena() {
    return injectMutation(() => ({
      mutationFn: (idPersona: string) =>
        firstValueFrom(
          this.http.patch<ContrasenaRestablecida>(`${this.url}/${idPersona}/password`, null),
        ),
      ...SIN_GUARDAR_LA_CONTRASENA,
    }));
  }

  /**
   * Si la persona tiene cuenta (2026-11-02). Cuelga de su ficha, así que cualquier escritura sobre la
   * persona la recarga también.
   */
  cuenta(id: Signal<string>) {
    return injectQuery(() => ({
      queryKey: [...PersonaApi.claveDetalle(id()), 'cuenta'] as const,
      queryFn: () => firstValueFrom(this.http.get<CuentaDePersona>(`${this.url}/${id()}/account`)),
      enabled: !!id(),
    }));
  }

  /**
   * Da cuenta a una ficha que no la tiene (2026-11-02), con una contraseña temporal que desde el
   * 2026-12-18 genera el servidor. <b>El identificador de la persona cambia</b> al del usuario que crea
   * Keycloak, que no deja elegirlo: la respuesta trae la persona con el nuevo —anidada, en
   * {@code persona}—, y la ficha vieja deja de existir con ese nombre.
   */
  darAcceso() {
    return injectMutation(() => ({
      mutationFn: ({ idPersona, acceso }: { idPersona: string; acceso: AccesoNuevo }) =>
        firstValueFrom(
          this.http.post<CredencialesDePersona>(`${this.url}/${idPersona}/account`, acceso),
        ),
      onSuccess: () => this.invalidar(),
      ...SIN_GUARDAR_LA_CONTRASENA,
    }));
  }

  anadirTelefono() {
    return this.anadirContacto<{ telefonoPersona: string }>('phones');
  }

  editarTelefono() {
    return this.editarContacto<{ telefonoPersona: string }>('phones');
  }

  retirarTelefono() {
    return this.retirarContacto('phones');
  }

  private anadirContacto<C>(recurso: 'emails' | 'phones') {
    return injectMutation(() => ({
      mutationFn: ({ idPersona, contacto }: { idPersona: string; contacto: C }) =>
        firstValueFrom(this.http.post<unknown>(`${this.url}/${idPersona}/${recurso}`, contacto)),
      onSuccess: () => this.invalidar(),
    }));
  }

  /** Tambien PUT, como la propia persona, y por el mismo motivo historico. */
  private editarContacto<C>(recurso: 'emails' | 'phones') {
    return injectMutation(() => ({
      mutationFn: ({
        idPersona,
        idContacto,
        contacto,
      }: {
        idPersona: string;
        idContacto: string;
        contacto: C;
      }) =>
        firstValueFrom(
          this.http.put<unknown>(`${this.url}/${idPersona}/${recurso}/${idContacto}`, contacto),
        ),
      onSuccess: () => this.invalidar(),
    }));
  }

  private retirarContacto(recurso: 'emails' | 'phones') {
    return injectMutation(() => ({
      mutationFn: ({ idPersona, idContacto }: { idPersona: string; idContacto: string }) =>
        firstValueFrom(this.http.delete<void>(`${this.url}/${idPersona}/${recurso}/${idContacto}`)),
      onSuccess: () => this.invalidar(),
    }));
  }

  /**
   * Recarga lo que cambio, sin esperarlo.
   *
   * <p>Invalida por PREFIJO, de modo que alcanza el listado y la ficha de una vez: las claves son
   * jerarquicas y {@code claveDetalle} cuelga de {@code CLAVE}. Sin eso, anadir un correo recargaria el
   * listado y dejaria la ficha —que es donde se esta mirando— con el dato viejo.
   *
   * <p>Y se lanza sin esperarla, como en los otros tres servicios con cadenas: TanStack aguarda la
   * promesa de {@code onSuccess} antes de resolver la mutacion, y eso frena cada paso de un alta con
   * varios contactos con una recarga que no necesita.
   */
  private invalidar(): void {
    void this.queryClient.invalidateQueries({ queryKey: PersonaApi.CLAVE });
  }
}

/**
 * Las tres operaciones que devuelven una contraseña temporal no la dejan en la caché de mutaciones
 * (2026-12-18): con {@code gcTime: 0}, en cuanto la pantalla la copia a su señal y suelta la mutación, se
 * va. Por defecto TanStack la guardaría cinco minutos después de cerrar la pantalla.
 */
const SIN_GUARDAR_LA_CONTRASENA = { gcTime: 0 } as const;

/** El nombre completo de una persona, tal como se escribe en un documento. */
export function nombreCompleto(persona: Persona): string {
  return [
    persona.primerNombre,
    persona.segundoNombre,
    persona.primerApellido,
    persona.segundoApellido,
  ]
    .filter(Boolean)
    .join(' ');
}

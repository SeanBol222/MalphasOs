import { HttpClient } from '@angular/common/http';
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
import { PersonaApi } from '../person/persona-api';
import { ReporteApi } from '../report/reporte-api';
import {
  CambioDeCliente,
  Cliente,
  ConsultaDeClientes,
  ContactosEnDocumentos,
  NuevoCliente,
  ResumenDeClientes,
} from '../../core/api/tipos';

/**
 * La unica puerta al servidor para el agregado cliente.
 *
 * <p><b>Ningun componente llama al API directamente.</b> Aqui, y solo aqui, vive TanStack Query,
 * cuyo adaptador de Angular se distribuye con el sufijo {@code experimental} en el nombre del
 * paquete. Si su API cambia entre versiones, lo que se toca son estos servicios y no cada pantalla.
 *
 * <p>Es el espejo de un puerto de entrada del backend: lo que alli es
 * {@code ClientServicePort}, aqui es esto. <b>Un servicio por agregado y no uno por modulo</b>: el
 * modulo {@code client} tiene tres —cliente, sede y area de servicio; eran cuatro con el encargado
 * hasta V53— y el backend tambien los separa asi, en {@code application/services/<agregado>/}. Un
 * unico servicio para los tres seria el archivo mas grande del frontend y no correspoderia con nada del otro lado.
 *
 * <p><b>Toda escritura invalida {@code ['clientes']}</b>, y eso alcanza tambien al detalle y a las
 * sedes, porque TanStack Query invalida por prefijo de clave. Es deliberado: una clave jerarquica
 * ahorra tener que acordarse de invalidar cada pantalla que mira el mismo dato, que es el defecto
 * clasico de dos vistas de las que solo una se entera.
 */
@Injectable({ providedIn: 'root' })
export class ClienteApi {
  private readonly http = inject(HttpClient);
  private readonly queryClient = injectQueryClient();

  private readonly url = `${environment.api}/v1/api/clients`;

  /** Clave de cache de la lista. Se declara una vez para que invalidar no dependa de recordarla. */
  static readonly CLAVE_LISTA = ['clientes'] as const;

  /** La clave del detalle cuelga de la de la lista, para que invalidar la lista lo alcance. */
  static claveDetalle(id: string) {
    return [...ClienteApi.CLAVE_LISTA, id] as const;
  }

  /**
   * La lista de clientes.
   *
   * <p>Admite una senal que la apaga, y no es un adorno: el alta de un equipo la usa para su primer
   * desplegable, pero cuando se entra ya sabiendo el area esa lista no se ensena y pedirla seria una
   * consulta entera para nada.
   */
  listar(habilitada?: Signal<boolean>) {
    return injectQuery(() => ({
      queryKey: ClienteApi.CLAVE_LISTA,
      queryFn: () => firstValueFrom(this.http.get<Cliente[]>(this.url)),
      enabled: habilitada ? habilitada() : true,
    }));
  }

  /**
   * El listado de clientes, buscado, contado y paginado en el servidor y pedido por tandas (2026-12-04):
   * la primera página al abrir y la siguiente con {@code fetchNextPage()}. Hasta ese día la pantalla
   * pedía los clientes enteros, las sedes con sus áreas, los equipos de cada área y las 1350 ciudades.
   *
   * <p>Cuelga de {@link CLAVE_LISTA}, así que lo recarga cualquier escritura de un cliente o de una sede,
   * que ya invalidan ese prefijo. Mientras llega la primera página de otra búsqueda se queda la anterior.
   */
  resumen(consulta: Signal<ConsultaDeClientes>) {
    return injectInfiniteQuery(() => {
      const { q, retirados, idCiudad, idSupervisor, situacion, tamano } = consulta();
      const filtros: Record<string, string | number | boolean> = { tamano };
      if (q) filtros['q'] = q;
      if (retirados) filtros['retirados'] = true;
      if (idCiudad) filtros['idCiudad'] = idCiudad;
      if (idSupervisor) filtros['idSupervisor'] = idSupervisor;
      if (situacion) filtros['situacion'] = situacion;

      return {
        queryKey: [...ClienteApi.CLAVE_LISTA, 'resumen', filtros],
        queryFn: ({ pageParam }: { pageParam: number }) =>
          firstValueFrom(
            this.http.get<ResumenDeClientes>(`${this.url}/overview`, {
              params: { ...filtros, pagina: pageParam },
            }),
          ),
        initialPageParam: 0,
        // La siguiente, mientras queden: la última página dice cuántas hay en total.
        getNextPageParam: (ultima: ResumenDeClientes) => {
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
   * Un cliente por su identificador.
   *
   * <p>Recibe una senal y no una cadena: el identificador viene de la ruta, y si la ruta cambia sin
   * destruir el componente —de un cliente a otro— una cadena fija dejaria la pantalla mostrando el
   * anterior.
   */
  detalle(id: Signal<string>) {
    return injectQuery(() => ({
      queryKey: ClienteApi.claveDetalle(id()),
      queryFn: () => firstValueFrom(this.http.get<Cliente>(`${this.url}/${id()}`)),
      // Vacio mientras quien lo pide no sabe aun de que cliente se trata —la ficha de una sede, hasta
      // que llega la sede—: sin esto se pediria /clients/ a secas, que es el listado y no una ficha.
      enabled: !!id(),
    }));
  }

  /**
   * Da de alta un cliente e invalida la lista.
   *
   * <p>Invalidar no es un detalle: sin eso, volver al listado tras crear muestra la cache vieja y
   * el cliente recien creado no aparece. Es el defecto clasico de dos pantallas que miran la misma
   * lista y solo una se entera.
   */
  crear() {
    return injectMutation(() => ({
      mutationFn: (cliente: NuevoCliente) =>
        firstValueFrom(this.http.post<Cliente>(this.url, cliente)),
      onSuccess: () => this.invalidar(),
    }));
  }

  editar() {
    return injectMutation(() => ({
      mutationFn: ({ id, cambio }: { id: string; cambio: CambioDeCliente }) =>
        firstValueFrom(this.http.patch<Cliente>(`${this.url}/${id}`, cambio)),
      onSuccess: () => this.invalidar(),
    }));
  }

  /**
   * Retira al cliente.
   *
   * <p>Se llama retirar y no borrar porque el backend no borra: marca el estado en falso y el
   * cliente sigue en el listado, distinguido por peso tipografico. Llamarlo «eliminar» en pantalla
   * prometeria algo que no ocurre.
   */
  retirar() {
    return injectMutation(() => ({
      mutationFn: (id: string) => firstValueFrom(this.http.delete<void>(`${this.url}/${id}`)),
      onSuccess: () => this.invalidar(),
    }));
  }

  /**
   * Nombra a una persona supervisora del cliente, con su cargo (V53, 2026-11-01).
   *
   * <p>No es un dato de la ficha y nada mas: es lo que decide <b>que ve</b> esa persona al entrar, y
   * quien aprueba las ordenes del cliente. El filtrado por dueño acota sus lecturas a los clientes que
   * supervisa, de modo que un supervisor sin nombrar entra y no ve nada. Nombrar de nuevo a quien ya lo
   * es le cambia el cargo.
   */
  nombrarSupervisor() {
    return injectMutation(() => ({
      mutationFn: ({ id, idPersona, cargo }: { id: string; idPersona: string; cargo?: string }) =>
        firstValueFrom(
          this.http.post<Cliente>(`${this.url}/${id}/supervisors/${idPersona}`, {
            cargo: cargo?.trim() || null,
          }),
        ),
      onSuccess: () => this.invalidar(),
    }));
  }

  /** Cambia el cargo con que se nombra a quien ya supervisa al cliente. Vacío, sin cargo. */
  cambiarCargoDeSupervisor() {
    return injectMutation(() => ({
      mutationFn: ({ id, idPersona, cargo }: { id: string; idPersona: string; cargo: string }) =>
        firstValueFrom(
          this.http.patch<Cliente>(`${this.url}/${id}/supervisors/${idPersona}`, {
            cargo: cargo.trim() || null,
          }),
        ),
      onSuccess: () => this.invalidar(),
    }));
  }

  /** Le quita a la persona la vista de este cliente; su cuenta y sus otros clientes siguen igual. */
  retirarSupervisor() {
    return injectMutation(() => ({
      mutationFn: ({ id, idPersona }: { id: string; idPersona: string }) =>
        firstValueFrom(this.http.delete<Cliente>(`${this.url}/${id}/supervisors/${idPersona}`)),
      onSuccess: () => this.invalidar(),
    }));
  }

  /**
   * Escoge qué teléfonos y qué correos del cliente salen en sus documentos, como mucho dos de cada clase
   * (V76, 2026-12-18). Reemplaza la elección entera; una lista vacía es que nadie escoge esa clase, y
   * vuelven a salir los dos primeros vigentes.
   *
   * <p>La elección vale para todo lo que el cliente imprime, también los informes ya cerrados, así que
   * guardar caduca, además del cliente, <b>la hoja de vida</b> de sus equipos —la ficha y el PDF— y <b>el
   * documento de un informe</b> —su vista y su PDF—: con la caché de antes la pantalla seguiría enseñando
   * los contactos viejos. Lo del cliente se espera, para que la pantalla que lo pidió lo vea al cerrar la
   * ventana; lo demás se lanza sin esperar, porque son PDF que solo se vuelven a pedir si están abiertos.
   */
  escogerContactos() {
    return injectMutation(() => ({
      mutationFn: ({ id, contactos }: { id: string; contactos: ContactosEnDocumentos }) =>
        firstValueFrom(this.http.patch<Cliente>(`${this.url}/${id}/document-contacts`, contactos)),
      onSuccess: () => {
        this.invalidarDocumentos();

        return this.invalidar();
      },
    }));
  }

  agregarCorreo() {
    return this.altaDeContacto('emails');
  }

  quitarCorreo() {
    return this.bajaDeContacto('emails');
  }

  agregarTelefono() {
    return this.altaDeContacto('phones');
  }

  quitarTelefono() {
    return this.bajaDeContacto('phones');
  }

  /**
   * Correos y telefonos se manejan igual porque el backend los expone igual: mismo cuerpo, mismas
   * dos operaciones, sub-recurso distinto. Escribir las cuatro a mano invitaria a que una se
   * desviara de las otras sin motivo.
   */
  private altaDeContacto(recurso: 'emails' | 'phones') {
    return injectMutation(() => ({
      mutationFn: ({ id, valor }: { id: string; valor: string }) =>
        firstValueFrom(this.http.post<Cliente>(`${this.url}/${id}/${recurso}`, { valor })),
      onSuccess: () => {
        this.invalidarDocumentos();

        return this.invalidar();
      },
    }));
  }

  private bajaDeContacto(recurso: 'emails' | 'phones') {
    return injectMutation(() => ({
      mutationFn: ({ id, idContacto }: { id: string; idContacto: string }) =>
        firstValueFrom(this.http.delete<void>(`${this.url}/${id}/${recurso}/${idContacto}`)),
      onSuccess: () => {
        this.invalidarDocumentos();

        return this.invalidar();
      },
    }));
  }

  /**
   * Caduca lo que imprime los contactos del cliente: la hoja de vida de sus equipos —la ficha y el PDF— y
   * el documento de sus informes —su vista y su PDF— (V76). No solo al escoger: añadir o retirar un
   * contacto puede cambiar lo que sale, porque retirar uno escogido le quita la marca y, sin elección,
   * salen los dos primeros vigentes. Se lanza sin esperar: son PDF que solo se vuelven a pedir si están
   * abiertos.
   */
  private invalidarDocumentos(): void {
    // Con la clave escrita y no con EquipoApi: equipo-api ya importa este módulo por SedeApi.
    void this.queryClient.invalidateQueries({ queryKey: ['hoja-de-vida'] });
    void this.queryClient.invalidateQueries({
      predicate: ({ queryKey }) =>
        queryKey[0] === ReporteApi.CLAVE[0] && (queryKey[2] === 'informe' || queryKey[2] === 'pdf'),
    });
  }

  /**
   * Recarga los listados de clientes, y el de personas, que dice qué clientes supervisa cada una: nombrar,
   * relevar o renombrar un cliente lo cambia (2026-12-04).
   */
  private invalidar() {
    return Promise.all([
      this.queryClient.invalidateQueries({ queryKey: ClienteApi.CLAVE_LISTA }),
      this.queryClient.invalidateQueries({ queryKey: PersonaApi.CLAVE_RESUMEN }),
    ]);
  }
}

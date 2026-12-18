import { HttpClient } from '@angular/common/http';
import { inject, Injectable, Signal } from '@angular/core';
import {
  injectMutation,
  injectQuery,
  injectQueryClient,
} from '@tanstack/angular-query-experimental';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../environments/environment';
import { CambioDeSede, NuevaSede, ResumenDeSede, Sede } from '../../core/api/tipos';
import { ClienteApi } from './cliente-api';

/**
 * La unica puerta al servidor para el agregado sede.
 *
 * <p>Va aparte de {@link ClienteApi} porque son dos agregados, igual que en el backend, donde
 * {@code HeadquarterService} es una clase distinta de {@code ClientService}.
 *
 * <p><b>Las rutas no son simetricas y eso es del backend, no de aqui</b>: las sedes de un cliente se
 * consultan y se crean bajo {@code /clients/{id}/headquarters}, porque una sede no existe sin su
 * cliente; pero una vez creada se lee, se edita y se cierra en {@code /headquarters/{id}}, porque su
 * identificador ya la determina. Repetir el cliente en esas tres rutas seria informacion que el
 * servidor ya tiene y una ocasion de que las dos partes no coincidan.
 *
 * <p>Toda escritura invalida las dos ramas de la cache: la del cliente —de la que cuelga su lista de
 * sedes— y la de las sedes. Cerrar una sede cambia lo que se ve en las dos pantallas.
 */
@Injectable({ providedIn: 'root' })
export class SedeApi {
  private readonly http = inject(HttpClient);
  private readonly queryClient = injectQueryClient();

  private readonly urlClientes = `${environment.api}/v1/api/clients`;
  private readonly url = `${environment.api}/v1/api/headquarters`;

  static readonly CLAVE = ['sedes'] as const;

  static claveDeCliente(idCliente: string) {
    return [...ClienteApi.claveDetalle(idCliente), 'sedes'] as const;
  }

  static claveDetalle(id: string) {
    return [...SedeApi.CLAVE, id] as const;
  }

  /**
   * Las sedes con sus areas, de todos los clientes o de uno (2026-10-11): lo que los listados del
   * rediseño cuentan. Cuelga de {@link CLAVE}, asi que abrir o cerrar una sede o un area lo recarga.
   */
  resumen(idCliente?: Signal<string>, habilitada?: Signal<boolean>) {
    return injectQuery(() => {
      const id = idCliente?.() ?? '';

      return {
        queryKey: [...SedeApi.CLAVE, 'resumen', id || 'todas'],
        queryFn: () =>
          firstValueFrom(
            this.http.get<ResumenDeSede[]>(`${environment.api}/v1/api/headquarters/summary`, {
              params: id ? { idCliente: id } : {},
            }),
          ),
        enabled: habilitada ? habilitada() : true,
      };
    });
  }

  listarDe(idCliente: Signal<string>) {
    return injectQuery(() => ({
      queryKey: SedeApi.claveDeCliente(idCliente()),
      queryFn: () =>
        firstValueFrom(this.http.get<Sede[]>(`${this.urlClientes}/${idCliente()}/headquarters`)),
      // Igual que en las areas: sin cliente elegido no hay nada que pedir.
      enabled: !!idCliente(),
    }));
  }

  /**
   * Varias sedes por sus identificadores, en una sola entrada de cache.
   *
   * <p>Misma forma y mismo motivo que {@code AreaApi.variasPorId}: el API no publica un listado global de
   * sedes ni una consulta por lote, solo las de un cliente y el detalle por identificador. El listado de
   * ordenes de trabajo necesita el nombre de la sede de cada fila y lo unico que trae la orden es el
   * identificador. Queda anotado como deuda: es la tercera respuesta que devuelve identificadores sin
   * nombres.
   */
  variasPorId(ids: Signal<readonly string[]>) {
    return injectQuery(() => ({
      queryKey: [...SedeApi.CLAVE, 'sedes-por-id', [...ids()].sort().join(',')],
      queryFn: () =>
        Promise.all(ids().map((id) => firstValueFrom(this.http.get<Sede>(`${this.url}/${id}`)))),
      enabled: ids().length > 0,
    }));
  }

  detalle(id: Signal<string>) {
    return injectQuery(() => ({
      queryKey: SedeApi.claveDetalle(id()),
      queryFn: () => firstValueFrom(this.http.get<Sede>(`${this.url}/${id()}`)),
      // Vacío mientras quien la pide no sabe aún de qué sede se trata —el alta de un equipo en un área,
      // hasta que llega el área—: sin esto se pediría /headquarters/ a secas.
      enabled: !!id(),
    }));
  }

  crear() {
    return injectMutation(() => ({
      mutationFn: ({ idCliente, sede }: { idCliente: string; sede: NuevaSede }) =>
        firstValueFrom(this.http.post<Sede>(`${this.urlClientes}/${idCliente}/headquarters`, sede)),
      onSuccess: () => this.invalidar(),
    }));
  }

  editar() {
    return injectMutation(() => ({
      mutationFn: ({ id, cambio }: { id: string; cambio: CambioDeSede }) =>
        firstValueFrom(this.http.patch<Sede>(`${this.url}/${id}`, cambio)),
      onSuccess: () => this.invalidar(),
    }));
  }

  /**
   * Cierra la sede.
   *
   * <p>Se llama cerrar y no borrar porque es lo que ocurre: la sede queda inactiva con su historia
   * intacta. El backend ademas no deja abrir areas en una sede cerrada, asi que cerrarla es una
   * decision con consecuencias, no una limpieza.
   */
  cerrar() {
    return injectMutation(() => ({
      mutationFn: (id: string) => firstValueFrom(this.http.delete<void>(`${this.url}/${id}`)),
      onSuccess: () => this.invalidar(),
    }));
  }

  private async invalidar(): Promise<void> {
    await Promise.all([
      this.queryClient.invalidateQueries({ queryKey: ClienteApi.CLAVE_LISTA }),
      this.queryClient.invalidateQueries({ queryKey: SedeApi.CLAVE }),
    ]);
  }
}

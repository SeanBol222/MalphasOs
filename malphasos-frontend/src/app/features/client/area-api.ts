import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable, Signal } from '@angular/core';
import {
  injectMutation,
  injectQuery,
  injectQueryClient,
} from '@tanstack/angular-query-experimental';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../environments/environment';
import { AreaDeServicio, CambioDeArea, NuevaArea } from '../../core/api/tipos';
import { SedeApi } from './sede-api';
import { codigoDe } from '../../core/errores/traducir';
import { EquipoApi } from '../equipment/equipo-api';

/**
 * La unica puerta al servidor para el agregado area de servicio.
 *
 * <p>Un area es lo que da sentido a todo lo anterior: <b>los equipos no cuelgan del cliente ni de la
 * sede, sino del area</b>, y una orden de trabajo solo puede tocar equipos de areas de su propia
 * sede. Sin esta pantalla no hay donde registrar un equipo.
 *
 * <p>Mismo reparto de rutas que en las sedes, y por el mismo motivo: bajo la sede para listar y
 * crear, por su propio identificador para editar y cerrar.
 */
@Injectable({ providedIn: 'root' })
export class AreaApi {
  private readonly http = inject(HttpClient);
  private readonly queryClient = injectQueryClient();

  private readonly urlSedes = `${environment.api}/v1/api/headquarters`;
  private readonly url = `${environment.api}/v1/api/service-areas`;

  static claveDeSede(idSede: string) {
    return [...SedeApi.claveDetalle(idSede), 'areas'] as const;
  }

  listarDe(idSede: Signal<string>) {
    return injectQuery(() => ({
      queryKey: AreaApi.claveDeSede(idSede()),
      queryFn: () =>
        firstValueFrom(
          this.http.get<AreaDeServicio[]>(`${this.urlSedes}/${idSede()}/service-areas`),
        ),
      // Sin sede elegida no se consulta nada: la usan formularios encadenados, donde el primer
      // desplegable esta vacio hasta que alguien elige. Sin esto se pediria /headquarters//...
      enabled: !!idSede(),
    }));
  }

  /**
   * Un area por su identificador.
   *
   * <p>La necesita la pantalla de equipos de un area, que llega por la ruta del area y no desde su
   * sede: sin esto habria que traerse la lista de la sede para sacar un nombre.
   */
  detalle(id: Signal<string>) {
    return injectQuery(() => ({
      queryKey: [...SedeApi.CLAVE, 'area', id()],
      queryFn: () => firstValueFrom(this.http.get<AreaDeServicio>(`${this.url}/${id()}`)),
      // Vacio mientras el alta de un equipo no sepa todavia en que area se instala: sin esto se
      // pediria /service-areas/ a secas, que no es la ficha de nada.
      enabled: !!id(),
    }));
  }

  crear() {
    return injectMutation(() => ({
      mutationFn: ({ idSede, area }: { idSede: string; area: NuevaArea }) =>
        firstValueFrom(
          this.http.post<AreaDeServicio>(`${this.urlSedes}/${idSede}/service-areas`, area),
        ),
      onSuccess: () => this.invalidar(),
    }));
  }

  /**
   * Renombra el área. Caduca también los equipos y su hoja de vida, que muestran el nombre del área: la
   * ventana de renombrar dice que siguen en el área «con el nombre nuevo», y tiene que ser verdad sin recargar
   * la página (2026-12-18).
   */
  editar() {
    return injectMutation(() => ({
      mutationFn: ({ id, cambio }: { id: string; cambio: CambioDeArea }) =>
        firstValueFrom(this.http.patch<AreaDeServicio>(`${this.url}/${id}`, cambio)),
      onSuccess: () => {
        void this.queryClient.invalidateQueries({ queryKey: EquipoApi.CLAVE });
        void this.queryClient.invalidateQueries({ queryKey: EquipoApi.CLAVE_HOJA_DE_VIDA });

        return this.invalidar();
      },
    }));
  }

  /**
   * Cierra el área. Desde el 2026-12-18 (cambio 15) el servidor no cierra una con equipos activos: 409
   * {@code ERR_CLIENT_012}. La pantalla ya no lo intenta si sabe que tiene equipos, pero otro usuario puede
   * registrar uno entre tanto; entonces los conteos que creía la pantalla eran viejos y se piden de nuevo.
   *
   * <p>Cerrarla caduca además los equipos y su hoja de vida, que dicen en qué área está cada uno.
   */
  cerrar() {
    return injectMutation(() => ({
      mutationFn: (id: string) => firstValueFrom(this.http.delete<void>(`${this.url}/${id}`)),
      onSuccess: () => {
        void this.queryClient.invalidateQueries({ queryKey: EquipoApi.CLAVE });
        void this.queryClient.invalidateQueries({ queryKey: EquipoApi.CLAVE_HOJA_DE_VIDA });

        return this.invalidar();
      },
      onError: (fallo: unknown) => {
        // Los conteos y la lista de equipos del área: la ventana de pasarlos, que se abre desde ese aviso,
        // tiene que traer el equipo recién registrado (2026-12-18).
        if (AreaApi.tieneEquipos(fallo)) {
          void this.queryClient.invalidateQueries({ queryKey: EquipoApi.CLAVE });
        }
      },
    }));
  }

  /** Si el servidor no cerró el área porque tiene equipos activos: 409 {@code ERR_CLIENT_012}. */
  static tieneEquipos(fallo: unknown): boolean {
    return (
      fallo instanceof HttpErrorResponse &&
      fallo.status === 409 &&
      codigoDe(fallo) === 'ERR_CLIENT_012'
    );
  }

  /**
   * Invalida la rama de las sedes, de la que cuelgan las areas.
   *
   * <p>No hace falta tocar la del cliente: la lista de sedes de un cliente no dice nada de sus areas.
   * Invalidar mas de lo necesario costaria consultas que no traen ninguna informacion nueva.
   */
  private invalidar() {
    return this.queryClient.invalidateQueries({ queryKey: SedeApi.CLAVE });
  }
}

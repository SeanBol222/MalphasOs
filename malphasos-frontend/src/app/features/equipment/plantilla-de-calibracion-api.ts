import { HttpClient } from '@angular/common/http';
import { inject, Injectable, Signal } from '@angular/core';
import {
  injectMutation,
  injectQuery,
  injectQueryClient,
} from '@tanstack/angular-query-experimental';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  AsignacionDePatronesDeParametro,
  NuevaPlantillaDeCalibracion,
  PatronesDeParametro,
  PlantillaDeCalibracion,
} from '../../core/api/tipos';

/**
 * La unica puerta al servidor para la plantilla de calibracion de un tipo de equipo (V70).
 *
 * <p>Un servicio aparte del catalogo: la plantilla es su propio agregado, con su propia ruta
 * (`/equipment-types/{id}/calibration-template`), y sus claves cuelgan de `['calibracion', idTipo, ...]`
 * para invalidarse por prefijo sin arrastrar al resto del catalogo.
 *
 * <p>Los patrones admitidos de cada parametro se piden aparte de la plantilla porque el servidor los
 * guarda aparte: cuelgan del parametro que ya existe. Y al cambiar la unidad de un parametro el servidor
 * los quita, de modo que guardar la plantilla invalida los dos.
 *
 * <p><b>La captura de un reporte de calibración lee la misma consulta</b>, {@link patronesDeParametros},
 * para ofrecer los patrones de cada parámetro: una sola clave para la misma ruta, de modo que asignar los
 * patrones de un parámetro o cambiar su unidad en el catálogo caduca también lo que la captura ofrece.
 */
@Injectable({ providedIn: 'root' })
export class PlantillaDeCalibracionApi {
  private readonly http = inject(HttpClient);
  private readonly queryClient = injectQueryClient();

  private readonly api = `${environment.api}/v1/api`;

  static readonly CLAVE = ['calibracion'] as const;

  /** La plantilla de un tipo. Un tipo que no se calibra responde 200 con una plantilla vacia. */
  plantilla(id: Signal<string>) {
    return injectQuery(() => ({
      queryKey: [...PlantillaDeCalibracionApi.CLAVE, id(), 'plantilla'],
      queryFn: () =>
        firstValueFrom(
          this.http.get<PlantillaDeCalibracion>(
            `${this.api}/equipment-types/${id()}/calibration-template`,
          ),
        ),
      enabled: !!id(),
    }));
  }

  /** La plantilla entera: lo que se envia es lo que queda. Una lista de parametros vacia la retira. */
  declarar() {
    return injectMutation(() => ({
      mutationFn: ({ id, plantilla }: { id: string; plantilla: NuevaPlantillaDeCalibracion }) =>
        firstValueFrom(
          this.http.patch<PlantillaDeCalibracion>(
            `${this.api}/equipment-types/${id}/calibration-template`,
            plantilla,
          ),
        ),
      onSuccess: (_respuesta, { id }) => this.invalidar(id),
    }));
  }

  /** Los patrones admitidos de cada parametro vigente, uno por parametro aunque no tenga ninguno. */
  patronesDeParametros(id: Signal<string>) {
    return injectQuery(() => ({
      queryKey: [...PlantillaDeCalibracionApi.CLAVE, id(), 'patrones'],
      queryFn: () =>
        firstValueFrom(
          this.http.get<PatronesDeParametro[]>(
            `${this.api}/equipment-types/${id()}/calibration-template/reference-standards`,
          ),
        ),
      enabled: !!id(),
    }));
  }

  /** Fija los patrones de un parametro: la lista entera. Vacia, los quita todos. */
  asignarPatrones() {
    return injectMutation(() => ({
      mutationFn: ({
        id,
        idParametro,
        asignacion,
      }: {
        id: string;
        idParametro: string;
        asignacion: AsignacionDePatronesDeParametro;
      }) =>
        firstValueFrom(
          this.http.patch<PatronesDeParametro>(
            `${this.api}/equipment-types/${id}/calibration-parameters/${idParametro}/reference-standards`,
            asignacion,
          ),
        ),
      onSuccess: (_respuesta, { id }) => this.invalidar(id),
    }));
  }

  /** Solo lo de ese tipo: guardar la plantilla de uno no recarga las de los demas. */
  private invalidar(idTipo: string): void {
    // Sin `return`, como en el catalogo: la recarga ocurre igual y no bloquea a quien escribio.
    void this.queryClient.invalidateQueries({
      queryKey: [...PlantillaDeCalibracionApi.CLAVE, idTipo],
    });
  }
}

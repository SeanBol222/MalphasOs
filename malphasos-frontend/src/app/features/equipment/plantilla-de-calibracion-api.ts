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
import { CalibracionApi } from '../report/calibracion/calibracion-api';

/**
 * La única puerta al servidor para la plantilla de calibración de un tipo de equipo (V70).
 *
 * <p>Un servicio aparte del catálogo: la plantilla es su propio agregado, con su propia ruta
 * (`/equipment-types/{id}/calibration-template`), y sus claves cuelgan de
 * `['plantilla-de-calibracion', idTipo, ...]` para invalidarse por prefijo sin arrastrar al resto del
 * catálogo, y sin poder confundirse nunca con las de un reporte, cuya calibración cuelga de
 * `['reportes', id, 'calibracion']`.
 *
 * <p>Los patrones admitidos de cada parámetro se piden aparte de la plantilla porque el servidor los
 * guarda aparte: cuelgan del parámetro que ya existe. Y al cambiar la unidad de un parámetro el servidor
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

  static readonly CLAVE = ['plantilla-de-calibracion'] as const;

  /** La plantilla de un tipo. Un tipo que no se calibra responde 200 con una plantilla vacía. */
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

  /** La plantilla entera: lo que se envía es lo que queda. Una lista de parámetros vacía la retira. */
  declarar() {
    return injectMutation(() => ({
      mutationFn: ({ id, plantilla }: { id: string; plantilla: NuevaPlantillaDeCalibracion }) =>
        firstValueFrom(
          this.http.patch<PlantillaDeCalibracion>(
            `${this.api}/equipment-types/${id}/calibration-template`,
            plantilla,
          ),
        ),
      onSuccess: (_respuesta, { id }) => {
        this.invalidar(id);
        this.caducarLasCalibraciones();
      },
    }));
  }

  /** Los patrones admitidos de cada parámetro vigente, uno por parámetro aunque no tenga ninguno. */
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

  /** Fija los patrones de un parámetro: la lista entera. Vacía, los quita todos. */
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

  /**
   * La calibración de cada reporte trae dentro los parámetros, las unidades y los puntos de la plantilla de su
   * tipo, y un borrador abierto en los 30 s de frescura se pintaría con los de antes: el primer guardado
   * fallaría contra un parámetro o un punto que ya no existe y se perdería lo escrito. La clave no dice de qué
   * tipo es el reporte, así que caducan todas; solo se vuelven a pedir las que alguien está mirando.
   *
   * <p>Asignar los patrones de un parámetro no lo necesita: cambia lo que se ofrece, que es
   * {@link patronesDeParametros}, y no lo que el borrador ya eligió, que el servidor copió al elegirlo.
   */
  private caducarLasCalibraciones(): void {
    void this.queryClient.invalidateQueries({
      predicate: (consulta) => CalibracionApi.esClaveDeCalibracion(consulta.queryKey),
    });
  }

  /** Solo lo de ese tipo: guardar la plantilla de uno no recarga las de los demás. */
  private invalidar(idTipo: string): void {
    // Sin `return`, como en el catálogo: la recarga ocurre igual y no bloquea a quien escribió.
    void this.queryClient.invalidateQueries({
      queryKey: [...PlantillaDeCalibracionApi.CLAVE, idTipo],
    });
  }
}

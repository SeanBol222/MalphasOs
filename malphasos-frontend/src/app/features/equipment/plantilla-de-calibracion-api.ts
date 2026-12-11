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
  Magnitud,
  NuevaPlantillaDeCalibracion,
  PatronesDeParametro,
  PlantillaDeCalibracion,
  UnidadDeMedida,
} from '../../core/api/tipos';

/** Una unidad con el nombre de su magnitud: lo que un desplegable de unidades necesita para decirla. */
export interface UnidadConMagnitud extends UnidadDeMedida {
  readonly magnitud: string;
}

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
      onSuccess: () => this.invalidar(),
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
      onSuccess: () => this.invalidar(),
    }));
  }

  /**
   * Todas las unidades del catalogo metrologico, cada una con su magnitud.
   *
   * <p>El servidor sirve las unidades por magnitud, y un parametro de calibracion se elige por su
   * unidad —«°C · Temperatura»—: se piden las magnitudes y luego las unidades de cada una, una sola vez.
   * Son datos sembrados que nadie edita, y la clave vive fuera de `catalogo` para que ninguna
   * escritura del catalogo la recargue.
   */
  unidades() {
    return injectQuery(() => ({
      queryKey: ['metrologia', 'unidades'],
      queryFn: async (): Promise<UnidadConMagnitud[]> => {
        const magnitudes = await firstValueFrom(
          this.http.get<Magnitud[]>(`${this.api}/magnitudes`),
        );
        const porMagnitud = await Promise.all(
          magnitudes.map(async (magnitud) =>
            (
              await firstValueFrom(
                this.http.get<UnidadDeMedida[]>(`${this.api}/magnitudes/${magnitud.id}/units`),
              )
            ).map((unidad) => ({ ...unidad, magnitud: magnitud.nombre ?? '' })),
          ),
        );

        return porMagnitud.flat();
      },
      staleTime: Infinity,
    }));
  }

  private invalidar(): void {
    // Sin `return`, como en el catalogo: la recarga ocurre igual y no bloquea a quien escribio.
    void this.queryClient.invalidateQueries({ queryKey: PlantillaDeCalibracionApi.CLAVE });
  }
}

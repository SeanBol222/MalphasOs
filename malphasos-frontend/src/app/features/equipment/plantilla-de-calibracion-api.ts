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
  AsignacionDeTiposDeCalibracion,
  CopiaDeCalibracion,
  NuevaCalibracion,
  NuevaPlantillaDeCalibracion,
  PatronesDeParametro,
  PlantillaDeCalibracion,
  ResumenDeCalibracion,
  TipoParaCalibrar,
} from '../../core/api/tipos';
import { CalibracionApi } from '../report/calibracion/calibracion-api';

/**
 * La única puerta al servidor para las calibraciones del catálogo (V70, compartidas desde V75).
 *
 * <p>Desde el 2026-12-14 una calibración se define una vez y se le asocian los tipos de equipo que se
 * calibran así: tiene su propio recurso, `/calibration-templates`. Las lecturas <b>por tipo</b> se quedan
 * —{@link plantilla} y {@link patronesDeParametros}—, porque el reporte, la orden y la captura conocen el
 * tipo y no la calibración.
 *
 * <p>Todas las claves cuelgan de `['plantilla-de-calibracion', ...]`, y <b>toda escritura invalida el
 * prefijo entero</b>: guardar una calibración cambia lo que leen sus tipos, y asociar un tipo cambia la
 * calibración de la que sale. Son pocas consultas y solo se vuelven a pedir las que alguien mira. No se
 * pueden confundir con las de un reporte, cuya calibración cuelga de `['reportes', id, 'calibracion']`.
 *
 * <p><b>La captura de un reporte de calibración lee {@link patronesDeParametros}</b>, la de su tipo: asignar
 * en el catálogo los patrones de un parámetro caduca también lo que la captura ofrece.
 */
@Injectable({ providedIn: 'root' })
export class PlantillaDeCalibracionApi {
  private readonly http = inject(HttpClient);
  private readonly queryClient = injectQueryClient();

  private readonly api = `${environment.api}/v1/api`;

  static readonly CLAVE = ['plantilla-de-calibracion'] as const;

  // --- Las calibraciones --------------------------------------------------------------------------

  /** Las vigentes, por familia y nombre. */
  lista() {
    return injectQuery(() => ({
      queryKey: [...PlantillaDeCalibracionApi.CLAVE, 'lista'],
      queryFn: () =>
        firstValueFrom(this.http.get<ResumenDeCalibracion[]>(`${this.api}/calibration-templates`)),
    }));
  }

  /** Una calibración, también retirada. Sin identificador —una nueva sin guardar— no se pide. */
  calibracion(id: Signal<string | null>) {
    return injectQuery(() => ({
      queryKey: [...PlantillaDeCalibracionApi.CLAVE, 'calibraciones', id()],
      queryFn: () =>
        firstValueFrom(
          this.http.get<PlantillaDeCalibracion>(`${this.api}/calibration-templates/${id()}`),
        ),
      enabled: !!id(),
    }));
  }

  /** La crea entera, con su familia, que ya no cambia. */
  crear() {
    return injectMutation(() => ({
      mutationFn: (calibracion: NuevaCalibracion) =>
        firstValueFrom(
          this.http.post<PlantillaDeCalibracion>(`${this.api}/calibration-templates`, calibracion),
        ),
      onSuccess: () => this.invalidar(),
    }));
  }

  /** La calibración entera: lo que se envía es lo que queda. Ya no se retira con una lista vacía. */
  declarar() {
    return injectMutation(() => ({
      mutationFn: ({ id, plantilla }: { id: string; plantilla: NuevaPlantillaDeCalibracion }) =>
        firstValueFrom(
          this.http.patch<PlantillaDeCalibracion>(
            `${this.api}/calibration-templates/${id}`,
            plantilla,
          ),
        ),
      onSuccess: () => {
        this.invalidar();
        this.caducarLasCalibraciones();
      },
    }));
  }

  /** La retira: sus tipos quedan sin calibrar. El servidor lo impide con borradores con datos (409). */
  retirar() {
    return injectMutation(() => ({
      mutationFn: (id: string) =>
        firstValueFrom(this.http.delete<void>(`${this.api}/calibration-templates/${id}`)),
      onSuccess: () => {
        this.invalidar();
        this.caducarLasCalibraciones();
      },
    }));
  }

  /** Otra calibración igual, sin tipos: para cambiarle los puntos. */
  duplicar() {
    return injectMutation(() => ({
      mutationFn: ({ id, copia }: { id: string; copia: CopiaDeCalibracion }) =>
        firstValueFrom(
          this.http.post<PlantillaDeCalibracion>(
            `${this.api}/calibration-templates/${id}/copies`,
            copia,
          ),
        ),
      onSuccess: () => this.invalidar(),
    }));
  }

  // --- Sus tipos ----------------------------------------------------------------------------------

  /**
   * Los tipos vigentes, con la calibración en la que está cada uno y sus borradores abiertos con datos.
   * Pide `equipment.write`: cuenta reportes de todos los clientes.
   */
  tiposParaCalibrar(activa: () => boolean = () => true) {
    return injectQuery(() => ({
      queryKey: [...PlantillaDeCalibracionApi.CLAVE, 'tipos'],
      // Solo con una calibración guardada: una nueva todavía no tiene tipos que asociar.
      enabled: activa(),
      queryFn: () =>
        firstValueFrom(
          this.http.get<TipoParaCalibrar[]>(`${this.api}/calibration-templates/equipment-types`),
        ),
    }));
  }

  /** La lista entera de los tipos de una calibración. Uno que estaba en otra se mueve. */
  asignarTipos() {
    return injectMutation(() => ({
      mutationFn: ({
        id,
        asignacion,
      }: {
        id: string;
        asignacion: AsignacionDeTiposDeCalibracion;
      }) =>
        firstValueFrom(
          this.http.patch<PlantillaDeCalibracion>(
            `${this.api}/calibration-templates/${id}/equipment-types`,
            asignacion,
          ),
        ),
      // La respuesta entra en la caché de la calibración antes de recargar: el bloque de tipos limpia lo
      // que tenía por guardar al resolverse, y sin esto pintaría los tipos de antes hasta que la consulta
      // volviera —lo añadido desaparecía y lo quitado reaparecía un momento—.
      onSuccess: (guardada, { id }) => {
        this.queryClient.setQueryData(
          [...PlantillaDeCalibracionApi.CLAVE, 'calibraciones', id],
          guardada,
        );
        this.invalidar();
        this.caducarLasCalibraciones();
      },
    }));
  }

  // --- Por tipo: lo que leen el reporte, la orden, la captura y la edición del tipo ---------------

  /** La calibración de un tipo. Uno que no se calibra responde 200 con la «sin declarar» (`id` nulo). */
  plantilla(idTipo: Signal<string>, activa: () => boolean = () => true) {
    return injectQuery(() => ({
      queryKey: [...PlantillaDeCalibracionApi.CLAVE, idTipo(), 'plantilla'],
      queryFn: () =>
        firstValueFrom(
          this.http.get<PlantillaDeCalibracion>(
            `${this.api}/equipment-types/${idTipo()}/calibration-template`,
          ),
        ),
      enabled: !!idTipo() && activa(),
    }));
  }

  /** Los patrones admitidos de cada parámetro de la calibración de un tipo; `[]` si no se calibra. */
  patronesDeParametros(idTipo: Signal<string>) {
    return injectQuery(() => ({
      queryKey: [...PlantillaDeCalibracionApi.CLAVE, idTipo(), 'patrones'],
      queryFn: () =>
        firstValueFrom(
          this.http.get<PatronesDeParametro[]>(
            `${this.api}/equipment-types/${idTipo()}/calibration-template/reference-standards`,
          ),
        ),
      enabled: !!idTipo(),
    }));
  }

  // --- Los patrones de cada parámetro -------------------------------------------------------------

  /** Los patrones admitidos de cada parámetro vigente de una calibración, uno por parámetro. */
  patronesDeLaCalibracion(id: Signal<string | null>) {
    return injectQuery(() => ({
      queryKey: [...PlantillaDeCalibracionApi.CLAVE, 'calibraciones', id(), 'patrones'],
      queryFn: () =>
        firstValueFrom(
          this.http.get<PatronesDeParametro[]>(
            `${this.api}/calibration-templates/${id()}/reference-standards`,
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
        /** El de la calibración. */
        id: string;
        idParametro: string;
        asignacion: AsignacionDePatronesDeParametro;
      }) =>
        firstValueFrom(
          this.http.patch<PatronesDeParametro>(
            `${this.api}/calibration-templates/${id}/parameters/${idParametro}/reference-standards`,
            asignacion,
          ),
        ),
      // Sin caducar las calibraciones de los reportes, como hasta hoy: cambia lo que se ofrece, que es
      // patronesDeParametros, y no lo que un borrador ya eligió, que el servidor copió al elegirlo.
      onSuccess: () => this.invalidar(),
    }));
  }

  /**
   * La calibración de cada reporte trae dentro los parámetros, las unidades y los puntos de la calibración
   * de su tipo, y un borrador abierto en los 30 s de frescura se pintaría con los de antes: el primer
   * guardado fallaría contra un parámetro o un punto que ya no existe y se perdería lo escrito. La clave no
   * dice de qué tipo es el reporte, así que caducan todas; solo se vuelven a pedir las que alguien mira.
   */
  private caducarLasCalibraciones(): void {
    void this.queryClient.invalidateQueries({
      predicate: (consulta) => CalibracionApi.esClaveDeCalibracion(consulta.queryKey),
    });
  }

  /** Todo el prefijo: una calibración, su lista, sus tipos y lo que cada tipo lee de ella. */
  private invalidar(): void {
    // Sin `return`, como en el catálogo: la recarga ocurre igual y no bloquea a quien escribió.
    void this.queryClient.invalidateQueries({ queryKey: PlantillaDeCalibracionApi.CLAVE });
  }
}

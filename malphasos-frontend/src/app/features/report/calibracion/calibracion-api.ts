import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable, Signal } from '@angular/core';
import {
  injectMutation,
  injectQuery,
  injectQueryClient,
} from '@tanstack/angular-query-experimental';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../../environments/environment';
import {
  Calibracion,
  CondicionesAmbientales,
  LecturasDeParametro,
  PuntoDeCalibracion,
  PuntoMedido,
  ResultadoDePunto,
} from '../../../core/api/tipos';
import { ReporteApi } from '../reporte-api';

// --- El patrón en cada toma (lote C, 2026-12-15): el contrato del diseño, escrito a mano -------------------
//
// PROVISIONAL: el backend se construye a la vez, y hasta que vuelque `contracts/openapi/reports.json` estos
// tipos dicen lo que el diseño fija para `/reports/{id}/calibration`. Al regenerar con `npm run
// contrato:reports` se cambian por los generados y se borra este bloque.

/** Una lectura de una toma: la del patrón y la del equipo de una toma llevan la misma `secuencia`. */
export interface LecturaDeToma {
  readonly secuencia?: number;
  readonly valor?: number;
}

/**
 * Lo que el informe imprime de un punto, con la media del patrón: texto, a la posición de la U como la del
 * equipo, y nula donde el patrón no se lee en cada toma.
 */
export type ImpresoConPatron = NonNullable<ResultadoDePunto['impreso']> & {
  readonly mediaPatron?: string | null;
};

/**
 * Un punto de la calibración con las lecturas del patrón de cada toma: siempre presentes, vacías si no hay.
 * Solo se llenan en un punto libre de la repetibilidad.
 */
export type PuntoConTomas = PuntoDeCalibracion & {
  readonly lecturasPatron?: LecturaDeToma[];
  readonly resultado?: ResultadoDePunto & { readonly impreso?: ImpresoConPatron };
};

/**
 * Lo que se manda de un punto: en uno libre de la repetibilidad, las lecturas del patrón de cada toma, con las
 * reglas de las del equipo. El servidor responde 400 `ERR_SERVICE_REPORT_002` si van en otro punto, si
 * `lecturaPatron` va en uno de repetibilidad o si una secuencia pasa de las repeticiones.
 */
export type PuntoMedidoConTomas = PuntoMedido & {
  lecturasPatron?: { secuencia: number; valor: number }[];
};

// --- Fin del contrato escrito a mano ----------------------------------------------------------------------

/**
 * Las respuestas con que el servidor dice que no a lo mandado después de leerlo: datos inválidos, algo que no
 * existe, una regla que no se cumple. No todo 4xx es eso: un 401 —la sesión caducó—, un 403, un 408 o un 429
 * —demasiadas peticiones— no juzgan lo escrito, y mandarlo otra vez puede salir bien.
 */
const DECISIONES_DEL_SERVIDOR: readonly number[] = [400, 404, 409, 422];

/**
 * Si el servidor recibió lo mandado y lo rechazó por lo que dice: entonces lo que tiene es lo que vale, y la
 * captura puede volver a enseñarlo. Sin red, con un 5xx o con un 4xx que no juzga lo mandado —401, 403, 408,
 * 429— no decidió nada, y lo escrito se queda en pantalla para mandarlo otra vez: rehacer con lo guardado
 * perdería lecturas que quizá ya no se pueden volver a tomar.
 */
export function rechazadoPorElServidor(fallo: unknown): boolean {
  return fallo instanceof HttpErrorResponse && DECISIONES_DEL_SERVIDOR.includes(fallo.status);
}

/**
 * Las decisiones del servidor que dicen que lo que la pantalla tiene del reporte ya no es lo que es: no existe
 * —se retiró, o la plantilla quitó el parámetro— o su estado no deja escribir —otra pestaña lo cerró—.
 */
const LA_PANTALLA_CADUCO: readonly number[] = [404, 409];

/** Qué patrón, en qué parámetro de qué reporte. */
export interface PatronDeParametro {
  readonly id: string;
  readonly idParametro: string;
  readonly idEquipoPatron: string;
}

/** Las condiciones ambientales de un reporte. */
export interface CondicionesDeReporte {
  readonly id: string;
  readonly condiciones: CondicionesAmbientales;
}

/** La resolución y las lecturas de un parámetro de un reporte. */
export interface LecturasDeReporte {
  readonly id: string;
  readonly idParametro: string;
  readonly lecturas: LecturasDeParametro;
}

/**
 * La única puerta al servidor para la calibración de un reporte (lote 3, 2026-12-11).
 *
 * <p><b>Va aparte de {@link ReporteApi} por lo mismo que en el servidor</b>: la calibración tiene su propio
 * adaptador y su propio servicio, cuelga de {@code /reports/{id}/calibration} y responde otra cosa —la
 * calibración recalculada y no el reporte—. Sigue siendo del agregado del reporte, y por eso su clave cuelga
 * de la del reporte: todo lo que caduca el reporte —cerrarlo, sustituirlo— caduca también su calibración.
 *
 * <p><b>Cada escritura devuelve la calibración recalculada, y se pone en la caché tal cual</b>: es lo que la
 * pantalla necesita para enseñar el resultado del punto que se acaba de guardar, y pedirla otra vez sería
 * una vuelta de más. El resto del reporte —su informe, su PDF— sí se caduca, porque imprime lo que cambió.
 *
 * <p><b>Un 404 o un 409 caducan el reporte entero, con su calibración.</b> El servidor dice que lo que la
 * pantalla tiene ya no vale —el reporte se cerró en otra pestaña, la plantilla quitó un parámetro—, y la
 * captura se rehace con lo que tiene en la caché: sin caducarlo, se rehacía con lo mismo que acaba de ser
 * rechazado, editable y con el parámetro que ya no existe.
 *
 * <p><b>Las escrituras van en fila, una detrás de otra.</b> La captura se guarda sola al salir de cada
 * casilla, y las condiciones y dos parámetros pueden salir casi a la vez; si la respuesta de la primera
 * llegara después que la de la segunda, la caché se quedaría con una calibración vieja. En fila, la última
 * respuesta es siempre la más nueva.
 */
@Injectable({ providedIn: 'root' })
export class CalibracionApi {
  private readonly http = inject(HttpClient);
  private readonly queryClient = injectQueryClient();

  private readonly url = `${environment.api}/v1/api/reports`;

  /** La última escritura en vuelo: la siguiente espera a que termine, salga bien o mal. */
  private cola: Promise<unknown> = Promise.resolve();

  static clave(id: string) {
    return [...ReporteApi.claveDetalle(id), 'calibracion'] as const;
  }

  /**
   * Si una clave es la calibración de algún reporte, sea cual sea: para caducarlas todas desde fuera sin
   * deletrear su forma. Lo usa el catálogo al guardar una plantilla, que cambia los parámetros, las unidades y
   * los puntos que la calibración de un borrador trae dentro.
   */
  static esClaveDeCalibracion(clave: readonly unknown[]): boolean {
    const id = clave[ReporteApi.CLAVE.length];

    return (
      typeof id === 'string' &&
      CalibracionApi.clave(id).every((parte, indice) => clave[indice] === parte)
    );
  }

  /**
   * La calibración de un reporte, solo si lo es: a uno que no lo es el servidor responde 409, y quien llama
   * lo sabe por la marca {@code calibracion} del reporte.
   */
  vista(id: Signal<string>, habilitada: Signal<boolean>) {
    return injectQuery(() => ({
      queryKey: CalibracionApi.clave(id()),
      queryFn: () => firstValueFrom(this.http.get<Calibracion>(`${this.url}/${id()}/calibration`)),
      enabled: !!id() && habilitada(),
    }));
  }

  /** Las condiciones ambientales, todas juntas: la que no va es la que no se ha tomado. */
  registrarCondiciones() {
    return injectMutation(() => ({
      mutationFn: ({ id, condiciones }: CondicionesDeReporte) =>
        this.enFila(() =>
          firstValueFrom(
            this.http.patch<Calibracion>(`${this.url}/${id}/calibration/conditions`, condiciones),
          ),
        ),
      onSuccess: (calibracion: Calibracion, { id }: CondicionesDeReporte) =>
        this.alDia(id, calibracion),
      onError: (fallo: unknown, { id }: CondicionesDeReporte) => this.alFallar(id, fallo),
    }));
  }

  /** La resolución y las lecturas de un parámetro: la tabla entera, que sustituye a la anterior. */
  registrarParametro() {
    return injectMutation(() => ({
      mutationFn: ({ id, idParametro, lecturas }: LecturasDeReporte) =>
        this.enFila(() =>
          firstValueFrom(
            this.http.patch<Calibracion>(
              `${this.url}/${id}/calibration/parameters/${idParametro}`,
              lecturas,
            ),
          ),
        ),
      onSuccess: (calibracion: Calibracion, { id }: LecturasDeReporte) =>
        this.alDia(id, calibracion),
      onError: (fallo: unknown, { id }: LecturasDeReporte) => this.alFallar(id, fallo),
    }));
  }

  /** Pone un patrón en un parámetro: el servidor copia su ficha y la U y la k de su certificado. */
  usarPatron() {
    return injectMutation(() => ({
      mutationFn: ({ id, idParametro, idEquipoPatron }: PatronDeParametro) =>
        this.enFila(() =>
          firstValueFrom(
            this.http.post<Calibracion>(
              `${this.url}/${id}/calibration/parameters/${idParametro}/reference-standards`,
              { idEquipoPatron },
            ),
          ),
        ),
      onSuccess: (calibracion: Calibracion, { id }: PatronDeParametro) =>
        this.alDia(id, calibracion),
      onError: (fallo: unknown, { id }: PatronDeParametro) => this.alFallar(id, fallo),
    }));
  }

  /** Quita un patrón de un parámetro. Responde 204 sin cuerpo: aquí sí se vuelve a pedir la calibración. */
  quitarPatron() {
    return injectMutation(() => ({
      mutationFn: ({ id, idParametro, idEquipoPatron }: PatronDeParametro) =>
        this.enFila(() =>
          firstValueFrom(
            this.http.delete<void>(
              `${this.url}/${id}/calibration/parameters/${idParametro}/reference-standards/${idEquipoPatron}`,
            ),
          ),
        ),
      onSuccess: (_: void, { id }: PatronDeParametro) => {
        void this.queryClient.invalidateQueries({ queryKey: CalibracionApi.clave(id) });
        this.caducarElReporte(id);
      },
      onError: (fallo: unknown, { id }: PatronDeParametro) => this.alFallar(id, fallo),
    }));
  }

  private enFila<T>(escritura: () => Promise<T>): Promise<T> {
    const esta = this.cola.then(escritura, escritura);
    this.cola = esta.catch(() => undefined);

    return esta;
  }

  /**
   * La respuesta ya es la calibración entera: a la caché, y lo demás del reporte, caducado.
   *
   * <p><b>Antes se cancela la lectura que esté en vuelo.</b> Una recarga pedida antes del guardado —al volver a
   * la pestaña, al caducar el reporte— trae la calibración de antes, y si llegara después de esta respuesta la
   * pisaría: el bloque se rehace con los valores viejos y el siguiente guardado los devuelve al servidor. La
   * espera es parte de la mutación, que no termina hasta que la caché tiene lo nuevo.
   */
  private async alDia(id: string, calibracion: Calibracion): Promise<void> {
    await this.queryClient.cancelQueries({ queryKey: CalibracionApi.clave(id) });
    this.queryClient.setQueryData(CalibracionApi.clave(id), calibracion);
    this.caducarElReporte(id);
  }

  /**
   * Tras un 404 o un 409, el reporte entero —su calibración cuelga de su clave— se vuelve a pedir, sin
   * esperar: lo que la pantalla tiene es justo lo que el servidor acaba de rechazar. Con cualquier otro fallo
   * no se toca nada: o el servidor no decidió, o lo rechazado es lo escrito y no lo que se tiene.
   */
  private alFallar(id: string, fallo: unknown): void {
    if (fallo instanceof HttpErrorResponse && LA_PANTALLA_CADUCO.includes(fallo.status)) {
      void this.queryClient.invalidateQueries({ queryKey: ReporteApi.claveDetalle(id) });
    }
  }

  /**
   * Caduca el reporte —su ficha, su informe, su PDF— <b>sin</b> su calibración, que se acaba de poner al
   * día: caducarla la volvería a pedir para nada. Sin esperar la recarga, como {@code ReporteApi}.
   */
  private caducarElReporte(id: string): void {
    const delReporte = ReporteApi.claveDetalle(id);

    void this.queryClient.invalidateQueries({
      predicate: (consulta) =>
        delReporte.every((parte, indice) => consulta.queryKey[indice] === parte) &&
        consulta.queryKey[delReporte.length] !== 'calibracion',
    });
  }
}

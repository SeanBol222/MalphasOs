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
  AprobacionDeOrden,
  AsignacionDePatronesDeLaOrden,
  NuevaOrdenDeTrabajo,
  OrdenDeTrabajo,
  PatronesDeLaOrden,
} from '../../core/api/tipos';

/**
 * La unica puerta al servidor para las ordenes de trabajo.
 *
 * <p><b>Nueve operaciones y ninguna es «editar la orden».</b> Eso no es una carencia del API: una orden
 * no se edita, se le hacen cosas. Se programa, se le asignan equipos, se le asigna un ingeniero, se
 * inicia, se ejecuta y se anula. Cada una es una ruta propia porque el backend comprueba en cada una
 * que el estado la permita — una orden ejecutada no se puede volver a iniciar.
 *
 * <p><b>El estado no se manda, se pide la transicion.</b> Si esto fuera un campo editable, el frontend
 * podria poner «EJECUTADA» en una orden que nadie empezo, y el servidor tendria que adivinar la
 * intencion. Con {@code start} y {@code execute} la intencion es la operacion.
 *
 * <p>Asignar el ingeniero exige {@code work-order.assign} y no {@code work-order.write}, y esa
 * separacion es deliberada en el backend: <b>repartir trabajo no es lo mismo que alterarlo</b>. Hay una
 * prueba alli que impide que otra operacion se cuele en esa autoridad.
 */
@Injectable({ providedIn: 'root' })
export class OrdenApi {
  private readonly http = inject(HttpClient);
  private readonly queryClient = injectQueryClient();

  private readonly url = `${environment.api}/v1/api/work-orders`;

  static readonly CLAVE = ['ordenes'] as const;

  static claveDetalle(id: string) {
    return [...OrdenApi.CLAVE, id] as const;
  }

  /** Admite una senal que la apaga: la ficha de una sede la pide solo con {@code work-order.read}. */
  listar(habilitada?: Signal<boolean>) {
    return injectQuery(() => ({
      queryKey: OrdenApi.CLAVE,
      queryFn: () => firstValueFrom(this.http.get<OrdenDeTrabajo[]>(this.url)),
      enabled: habilitada ? habilitada() : true,
    }));
  }

  /**
   * Las ordenes de un periodo, ordenadas por fecha: la agenda del inicio. Con ingeniero, solo las
   * suyas.
   *
   * <p>La clave cuelga de {@code ['ordenes']}, asi que programar, iniciar o anular una orden refresca
   * tambien la agenda sin que nadie lo pida: la invalidacion es por prefijo.
   */
  periodo(desde: Signal<string>, hasta: Signal<string>, idIngeniero: Signal<string | null>) {
    return injectQuery(() => ({
      queryKey: [...OrdenApi.CLAVE, 'periodo', desde(), hasta(), idIngeniero() ?? 'todas'] as const,
      queryFn: () =>
        firstValueFrom(
          this.http.get<OrdenDeTrabajo[]>(this.url, {
            params: {
              desde: desde(),
              hasta: hasta(),
              ...(idIngeniero() ? { idIngeniero: idIngeniero()! } : {}),
            },
          }),
        ),
    }));
  }

  detalle(id: Signal<string>) {
    return injectQuery(() => ({
      queryKey: OrdenApi.claveDetalle(id()),
      queryFn: () => firstValueFrom(this.http.get<OrdenDeTrabajo>(`${this.url}/${id()}`)),
      enabled: !!id(),
    }));
  }

  programar() {
    return injectMutation(() => ({
      mutationFn: (orden: NuevaOrdenDeTrabajo) =>
        firstValueFrom(this.http.post<OrdenDeTrabajo>(this.url, orden)),
      onSuccess: () => this.invalidar(),
    }));
  }

  /**
   * Suma un equipo a la orden, y con él su reporte en borrador (V50): un equipo está en una orden si y
   * solo si tiene en ella un reporte activo.
   *
   * <p>Uno por llamada, porque es lo que el API ofrece. La pantalla que permite elegir varios los manda
   * en serie y cuenta lo que entro: ver {@code AgregarEquipos}.
   */
  agregarEquipo() {
    return injectMutation(() => ({
      mutationFn: ({ id, idEquipoCliente }: { id: string; idEquipoCliente: string }) =>
        firstValueFrom(
          this.http.post<OrdenDeTrabajo>(`${this.url}/${id}/equipments`, { idEquipoCliente }),
        ),
      onSuccess: () => this.invalidarConLosReportes(),
    }));
  }

  /** Saca un equipo de la orden retirando su borrador (V50). Uno con el reporte cerrado no sale. */
  quitarEquipo() {
    return injectMutation(() => ({
      mutationFn: ({ id, idEquipoCliente }: { id: string; idEquipoCliente: string }) =>
        firstValueFrom(this.http.delete<void>(`${this.url}/${id}/equipments/${idEquipoCliente}`)),
      onSuccess: () => this.invalidarConLosReportes(),
    }));
  }

  asignarIngeniero() {
    return injectMutation(() => ({
      mutationFn: ({ id, idIngeniero }: { id: string; idIngeniero: string }) =>
        firstValueFrom(
          this.http.patch<OrdenDeTrabajo>(`${this.url}/${id}/engineer/${idIngeniero}`, {}),
        ),
      onSuccess: () => this.invalidar(),
    }));
  }

  /**
   * Deja la orden a cargo de un supervisor del cliente (V63): el único que la aprueba y el que imprime su
   * informe. Caduca también los reportes, porque un borrador lee de la orden a quién imprime.
   */
  encargarSupervisor() {
    return injectMutation(() => ({
      mutationFn: ({ id, idSupervisor }: { id: string; idSupervisor: string }) =>
        firstValueFrom(
          this.http.patch<OrdenDeTrabajo>(`${this.url}/${id}/supervisor/${idSupervisor}`, {}),
        ),
      onSuccess: () => this.invalidarConLosReportes(),
    }));
  }

  iniciar() {
    return this.transicion('start');
  }

  ejecutar() {
    return this.transicion('execute');
  }

  /**
   * Anula la orden.
   *
   * <p>Se llama anular y no borrar porque es lo que ocurre: queda inactiva con su historia. El listado
   * la sigue mostrando, distinguida por peso tipografico.
   */
  anular() {
    return injectMutation(() => ({
      mutationFn: (id: string) => firstValueFrom(this.http.delete<void>(`${this.url}/${id}`)),
      onSuccess: () => this.invalidar(),
    }));
  }

  /**
   * La aprobación vigente de la orden, o nula si no la tiene (V54): el servidor responde 204, que aquí es
   * un estado y no un fallo. Solo tiene sentido con la orden ejecutada, y por eso la apaga una señal.
   */
  aprobacion(id: Signal<string>, habilitada: Signal<boolean>) {
    return injectQuery(() => ({
      queryKey: [...OrdenApi.claveDetalle(id()), 'aprobacion'] as const,
      queryFn: () =>
        firstValueFrom(
          this.http.get<AprobacionDeOrden | null>(`${this.url}/${id()}/approval`),
        ).then((aprobacion) => aprobacion ?? null),
      enabled: !!id() && habilitada(),
    }));
  }

  /** Aprueba en sitio: el supervisor dibuja su firma en esta sesión, que es la de quien lo registra. */
  aprobarEnSitio() {
    return injectMutation(() => ({
      mutationFn: ({
        id,
        idSupervisor,
        imagen,
      }: {
        id: string;
        idSupervisor: string;
        imagen: string;
      }) =>
        firstValueFrom(
          this.http.post<AprobacionDeOrden>(`${this.url}/${id}/approval`, { idSupervisor, imagen }),
        ),
      onSuccess: () => this.invalidar(),
    }));
  }

  /** Aprueba el propio supervisor, desde su cuenta y con la firma que guardó. */
  aprobarDesdeMiCuenta() {
    return injectMutation(() => ({
      mutationFn: (id: string) =>
        firstValueFrom(this.http.post<AprobacionDeOrden>(`${this.url}/${id}/approval/mine`, {})),
      onSuccess: () => this.invalidar(),
    }));
  }

  /** Las órdenes ejecutadas sin aprobar al alcance de quien pregunta: a un supervisor, las que están a su cargo (V63). */
  porAprobar(habilitada?: Signal<boolean>) {
    return injectQuery(() => ({
      queryKey: [...OrdenApi.CLAVE, 'por-aprobar'] as const,
      queryFn: () =>
        firstValueFrom(this.http.get<OrdenDeTrabajo[]>(`${this.url}/pending-approval`)),
      enabled: habilitada ? habilitada() : true,
    }));
  }

  /**
   * Desde qué día una ejecutada espera aprobación (2026-11-22): lo decide la configuración del servidor, y
   * lo ejecutado antes —el historial cargado— no la espera. Nulo si no hay corte. No cambia mientras el
   * servidor corre, así que se pide una vez, y fuera de la clave de las órdenes para que ninguna escritura
   * lo vuelva a pedir.
   */
  inicioDeLaAprobacion(habilitada?: Signal<boolean>) {
    return injectQuery(() => ({
      queryKey: ['aprobacion', 'desde'] as const,
      queryFn: () =>
        firstValueFrom(this.http.get<{ desde?: string | null }>(`${this.url}/approval-start`)).then(
          (respuesta) => respuesta.desde ?? null,
        ),
      staleTime: Infinity,
      enabled: habilitada ? habilitada() : true,
    }));
  }

  /** Las dos transiciones son la misma llamada con otro nombre: el estado lo decide el servidor. */
  private transicion(paso: 'start' | 'execute') {
    return injectMutation(() => ({
      mutationFn: (id: string) =>
        firstValueFrom(this.http.patch<OrdenDeTrabajo>(`${this.url}/${id}/${paso}`, {})),
      onSuccess: () => this.invalidar(),
    }));
  }

  /**
   * Recarga lo que cambio, <b>sin esperarlo</b>.
   *
   * <p>TanStack aguarda la promesa que devuelve {@code onSuccess} antes de resolver la mutacion, de modo
   * que devolverla encadena cada alta con una recarga completa de la orden. Se nota justo donde importa:
   * anadir veinte equipos son veinte llamadas en serie, y cada una esperaria un viaje de ida y vuelta que
   * no necesita. Lo delato la prueba de esta pantalla, que se quedaba esperando la segunda alta.
   *
   * <p>Es la segunda vez que este proyecto lo paga —la primera fue {@code CatalogoApi} con el panel que
   * crea un modelo—, asi que conviene saberlo antes de escribir el tercer servicio con una cadena.
   */
  /** Los patrones que la orden lleva por tipo de equipo (V60): uno por tipo de la orden, vacío si ninguno. */
  patrones(id: Signal<string>) {
    return injectQuery(() => ({
      queryKey: [...OrdenApi.claveDetalle(id()), 'patrones'] as const,
      queryFn: () =>
        firstValueFrom(
          this.http.get<PatronesDeLaOrden[]>(`${this.url}/${id()}/reference-standards`),
        ),
      enabled: !!id(),
    }));
  }

  /**
   * Fija los patrones de un tipo en la orden: la lista entera. Llegan a los borradores de ese tipo, así
   * que caducan también los reportes.
   */
  asignarPatrones() {
    return injectMutation(() => ({
      mutationFn: ({
        id,
        idTipoEquipo,
        asignacion,
      }: {
        id: string;
        idTipoEquipo: string;
        asignacion: AsignacionDePatronesDeLaOrden;
      }) =>
        firstValueFrom(
          this.http.patch<PatronesDeLaOrden>(
            `${this.url}/${id}/equipment-types/${idTipoEquipo}/reference-standards`,
            asignacion,
          ),
        ),
      onSuccess: () => this.invalidarConLosReportes(),
    }));
  }

  private invalidar(): void {
    void this.queryClient.invalidateQueries({ queryKey: OrdenApi.CLAVE });
  }

  /**
   * Añadir o quitar un equipo abre o retira su reporte (V50), así que caducan también los reportes. La
   * clave se escribe aquí y no se importa de {@code ReporteApi}, que ya importa esta clase.
   */
  private invalidarConLosReportes(): void {
    this.invalidar();
    void this.queryClient.invalidateQueries({ queryKey: ['reportes'] });
  }
}

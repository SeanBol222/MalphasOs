import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { debounceTime, distinctUntilChanged, map } from 'rxjs';
import { CatalogoApi } from '../catalogo-api';
import { CabeceraDePieza } from './cabecera-de-pieza';
import { OrdenMovil } from './orden-movil';
import { ColumnaOrdenable, Sentido, invertido } from './columna-ordenable';
import { Sesion } from '../../../core/auth/sesion';
import {
  ConsultaDeTipos,
  ETIQUETA_DE_MODALIDAD,
  ModalidadDeVerificacion,
  TipoDeEquipo,
} from '../../../core/api/tipos';
import { ConfiguracionDeVerificacion, Verificacion } from './verificacion';
import { VerificacionEnCurso } from './panel-de-verificacion';
import { traducirError } from '../../../core/errores/traducir';
import { AlLlegar } from '../../../shared/al-llegar/al-llegar';

/** Cuántos tipos trae cada tanda: los primeros al abrir y otros tantos al bajar (2026-12-04). */
export const TAMANO_DE_TANDA = 15;

/** Lo que espera el buscador antes de preguntar: una petición por palabra, no por tecla. */
export const ESPERA_DEL_BUSCADOR_MS = 300;

/**
 * Los tipos de equipo: que clase de aparato es, con su ficha tecnica.
 *
 * <p><b>Desde el 2026-12-04 la lista la arma el servidor</b>, {@code GET /equipment-types/overview}: hasta
 * ese día se pedían los tipos, los 1442 modelos, los 880 equipos del catálogo y los protocolos de cada
 * tipo con su texto entero —cerca de un mega— para contar modelos y pasos aquí, y se pintaban los 247
 * de golpe. Ahora llegan de quince en quince al bajar, ya contados, y la búsqueda y el orden van al
 * servidor.
 *
 * <p>Es la unica pieza del catalogo que no cabe en una linea —definicion tecnica, recomendaciones de
 * cuidado, tecnologia, uso y limpieza—, asi que su alta y su edicion tienen
 * pagina propia y aqui solo se listan.
 *
 * <p><b>La modalidad de verificacion si se cambia desde aqui</b>, porque el backend le dio ruta propia
 * y no la incluyo en la edicion general: decide como se verifica el equipo, y cambiarla es una
 * decision, no rellenar un campo.
 *
 * <p>Y con ella viajan <b>cuantas lecturas se toman y en que valores</b>, desde el 2026-09-27: son los
 * datos que hacen falta para llenar el reporte, y el backend los recibe juntos porque por separado
 * existiria el instante en que un tipo dice verificarse contra un patron constante sin decir contra
 * que valor.
 */
@Component({
  selector: 'app-tipos-de-equipo',
  imports: [RouterLink, Verificacion, CabeceraDePieza, ColumnaOrdenable, OrdenMovil, AlLlegar],
  templateUrl: './tipos.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TiposDeEquipo {
  private readonly api = inject(CatalogoApi);
  private readonly sesion = inject(Sesion);

  /** El sentido del orden por nombre: de la A a la Z por defecto, y la cabecera lo invierte. */
  protected readonly sentido = signal<Sentido>('asc');

  protected invertirOrden(): void {
    this.sentido.update(invertido);
  }

  /** Lo escrito en la lupa de la cabecera. */
  protected readonly busqueda = signal('');

  /** Lo buscado, cuando se deja de escribir: una petición por palabra, no por tecla. */
  private readonly buscado = toSignal(
    toObservable(this.busqueda).pipe(
      debounceTime(ESPERA_DEL_BUSCADOR_MS),
      map((valor) => valor.trim()),
      distinctUntilChanged(),
    ),
    { initialValue: '' },
  );

  /**
   * Los tipos, de {@link TAMANO_DE_TANDA} en {@link TAMANO_DE_TANDA}, buscados y ordenados en el
   * servidor (2026-12-04). Cada palabra puede caer en el nombre, en la tecnologia o en lo que se le
   * mide: «temperatura» encuentra el termohigrometro y la nevera aunque ninguno lo lleve en el nombre.
   */
  private readonly consulta = computed<ConsultaDeTipos>(() => ({
    q: this.buscado() || undefined,
    orden: this.sentido(),
    tamano: TAMANO_DE_TANDA,
  }));

  protected readonly listado = this.api.resumenDeTipos(this.consulta);

  private readonly ultima = computed(() => this.listado.data()?.pages.at(-1));

  /**
   * Las tandas traídas, una detrás de otra: cada tipo con lo que la tabla del rediseño (2026-10-11)
   * dice de él además de su nombre —cuántos modelos vigentes tiene y su protocolo preventivo, cuántos
   * pasos y cuál va primero—, contado en el servidor. Sin protocolo, el reporte preventivo se llena a
   * mano.
   */
  protected readonly filas = computed(() =>
    (this.listado.data()?.pages ?? [])
      .flatMap((pagina) => pagina.filas ?? [])
      .filter((fila) => !!fila.tipo)
      .map((fila) => ({
        tipo: fila.tipo!,
        modelos: fila.modelos ?? 0,
        pasos: fila.pasos ?? 0,
        primero: fila.primerPaso ? `1. ${fila.primerPaso}` : '',
      })),
  );
  protected readonly total = computed(() => this.ultima()?.total ?? 0);

  /** «30 de 247»: cuántos hay a la vista. */
  protected readonly rango = computed(() => `${this.filas().length} de ${this.total()}`);
  protected readonly faltan = computed(() => Math.max(this.total() - this.filas().length, 0));
  protected readonly TAMANO_DE_TANDA = TAMANO_DE_TANDA;

  /** Sin buscar y sin ningún tipo: no es que la búsqueda no encuentre, es que no hay tipos. */
  protected readonly sinTipos = computed(() => !this.buscado() && this.ultima()?.total === 0);

  /**
   * La tanda siguiente, si queda alguna. El aviso de llegar al final puede repetirse antes de que la
   * consulta diga que ya está pidiendo: {@code cancelRefetch: false} hace que las repetidas no hagan nada.
   */
  protected verMas(): void {
    if (this.listado.hasNextPage()) {
      void this.listado.fetchNextPage({ cancelRefetch: false });
    }
  }

  protected readonly baja = this.api.retirarTipo();

  /**
   * El tipo cuyo retiro se esta confirmando (2026-11-20, pedido por el usuario tras retirar uno por
   * accidente): «Retirar» pregunta antes, y solo «Sí, retirar» lo hace. Ninguna pantalla lo devuelve.
   */
  protected readonly confirmandoRetiro = signal<string | null>(null);
  protected readonly cambioDeVerificaciones = this.api.declararVerificaciones();

  protected readonly puedeEscribir = computed(() => this.sesion.puede('equipment.write'));

  protected readonly etiquetas = ETIQUETA_DE_MODALIDAD;

  /** El tipo cuya verificacion se esta configurando, si hay alguno. */
  protected readonly cambiando = signal<string | null>(null);

  /** Lo que el bloque de verificacion tiene puesto ahora mismo. */
  protected readonly configuracion = signal<ConfiguracionDeVerificacion>({
    verificaciones: [],
    valida: true,
  });

  /** Lo que ya estaba guardado, para que los paneles abran con ello puesto. */
  protected readonly configuracionGuardada = signal<readonly VerificacionEnCurso[] | null>(null);

  private readonly bloqueDeVerificacion = viewChild(Verificacion);

  protected readonly hayError = computed(
    () => this.listado.isError() || this.baja.isError() || this.cambioDeVerificaciones.isError(),
  );
  protected readonly mensajeDeError = computed(() =>
    traducirError(this.listado.error() ?? this.baja.error() ?? this.cambioDeVerificaciones.error()),
  );

  protected etiquetaDeModalidad(modalidad: ModalidadDeVerificacion | undefined): string {
    return modalidad ? ETIQUETA_DE_MODALIDAD[modalidad] : 'Sin definir';
  }

  /**
   * Lo que se verifica, resumido en una linea: «Temperatura (°C, ±0,5) · Humedad relativa (%HR)». La
   * tolerancia solo aparece si se declaro.
   */
  protected resumenDeVerificaciones(tipo: TipoDeEquipo): string {
    return (tipo.verificaciones ?? [])
      .map((verificacion) =>
        verificacion.tolerancia === undefined || verificacion.tolerancia === null
          ? `${verificacion.magnitud} (${verificacion.unidad})`
          : `${verificacion.magnitud} (${verificacion.unidad}, ±${verificacion.tolerancia.toLocaleString('es-CO')})`,
      )
      .join(' · ');
  }

  protected empezarACambiar(tipo: TipoDeEquipo): void {
    // Los paneles abren con lo que el tipo ya tiene: reconfigurar no deberia empezar de cero.
    //
    // El contrato declara opcional cada campo de la respuesta -springdoc no marca nada como
    // requerido-, asi que una verificacion incompleta se descarta en vez de afirmar que trae lo que
    // no trae.
    this.configuracionGuardada.set(
      (tipo.verificaciones ?? [])
        .filter((verificacion) => !!verificacion.magnitudId && !!verificacion.unidadId)
        .map((verificacion) => ({
          magnitudId: verificacion.magnitudId!,
          unidadId: verificacion.unidadId!,
          modalidad: verificacion.modalidad ?? null,
          cantidadDatos: verificacion.cantidadDatos ?? null,
          puntos: (verificacion.puntos ?? [])
            .filter((punto) => punto.valor !== undefined)
            .map((punto) => punto.valor!),
          tolerancia: verificacion.tolerancia ?? null,
          valida: true,
        })),
    );
    this.cambiando.set(tipo.id!);
  }

  protected declararVerificaciones(id: string): void {
    const configuracion = this.configuracion();

    if (!configuracion.valida) {
      this.bloqueDeVerificacion()?.marcarIntento();

      return;
    }

    this.cambioDeVerificaciones.mutate(
      { id, verificaciones: [...configuracion.verificaciones] },
      { onSuccess: () => this.cambiando.set(null) },
    );
  }

  protected retirar(id: string): void {
    this.baja.mutate(id, { onSettled: () => this.confirmandoRetiro.set(null) });
  }
}

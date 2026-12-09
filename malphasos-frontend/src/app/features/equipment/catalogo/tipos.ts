import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Buscador } from '../../../shared/buscador/buscador';
import { ACTIVOS_O_RETIRADOS, Segmentos, todosConSin } from './segmentos';
import { tecnologiasAutorizadas } from './tecnologias';
import { VentanaDeAlta } from './ventana-de-alta';
import { NuevoTipo } from './nuevo-tipo';
import { EditarTipo } from './editar-tipo';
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

type VerificacionDeTipo = NonNullable<TipoDeEquipo['verificaciones']>[number];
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
  imports: [
    ReactiveFormsModule,
    CabeceraDePieza,
    ColumnaOrdenable,
    OrdenMovil,
    AlLlegar,
    Buscador,
    Segmentos,
    VentanaDeAlta,
    NuevoTipo,
    EditarTipo,
  ],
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

  /** Las ventanas de alta y de edición (2026-12-06): el tipo que se edita, o nulo. */
  protected readonly creando = signal(false);
  protected readonly editando = signal<string | null>(null);

  /**
   * Los filtros del panel (2026-12-06, diseño aprobado por el usuario): la tecnología, si se verifica, si
   * tiene protocolo y los activos o los retirados. Los aplica el servidor. Las tecnologías salen de los
   * tipos registrados, que se piden al abrir el panel.
   */
  protected readonly panelUsado = signal(false);
  private readonly todosLosTipos = this.api.listarTipos(this.panelUsado);
  protected readonly opcionesDeTecnologia = computed(() =>
    tecnologiasAutorizadas(this.todosLosTipos.data()),
  );
  protected readonly filtroTecnologia = new FormControl('', { nonNullable: true });
  private readonly tecnologia = toSignal(this.filtroTecnologia.valueChanges, { initialValue: '' });
  protected readonly conVerificacion = signal<boolean | null>(null);
  protected readonly conProtocolo = signal<boolean | null>(null);
  protected readonly retirados = signal(false);
  protected readonly OPCIONES_DE_VERIFICACION = todosConSin('Con', 'Sin');
  protected readonly OPCIONES_DE_PROTOCOLO = todosConSin('Con', 'Sin');
  protected readonly ACTIVOS_O_RETIRADOS = ACTIVOS_O_RETIRADOS;

  /** Lo que el panel tiene puesto, una ficha por filtro. */
  protected readonly fichas = computed(() => {
    const fichas: { clave: string; etiqueta: string }[] = [];
    if (this.tecnologia()) {
      fichas.push({ clave: 'tecnologia', etiqueta: `Tecnología: ${this.tecnologia()}` });
    }
    if (this.conVerificacion() !== null) {
      fichas.push({
        clave: 'verificacion',
        etiqueta: this.conVerificacion() ? 'Con verificación' : 'Sin verificación',
      });
    }
    if (this.conProtocolo() !== null) {
      fichas.push({
        clave: 'protocolo',
        etiqueta: this.conProtocolo() ? 'Con protocolo' : 'Sin protocolo',
      });
    }
    if (this.retirados()) {
      fichas.push({ clave: 'retirados', etiqueta: 'Tipos: retirados' });
    }

    return fichas;
  });

  protected quitar(clave: string): void {
    if (clave === 'tecnologia') this.filtroTecnologia.setValue('');
    if (clave === 'verificacion') this.conVerificacion.set(null);
    if (clave === 'protocolo') this.conProtocolo.set(null);
    if (clave === 'retirados') this.retirados.set(false);
  }

  protected quitarTodos(): void {
    for (const clave of ['tecnologia', 'verificacion', 'protocolo', 'retirados']) {
      this.quitar(clave);
    }
  }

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
    tecnologia: this.tecnologia() || undefined,
    conVerificacion: this.conVerificacion() ?? undefined,
    conProtocolo: this.conProtocolo() ?? undefined,
    retirados: this.retirados(),
    tamano: TAMANO_DE_TANDA,
  }));

  protected readonly listado = this.api.resumenDeTipos(this.consulta);

  private readonly ultima = computed(() => this.listado.data()?.pages.at(-1));

  /**
   * Las tandas traídas, una detrás de otra: cada tipo con lo que la tabla del rediseño (2026-10-11)
   * dice de él además de su nombre —cuántos modelos vigentes tiene y cuántos protocolos tiene su
   * preventivo; el primero dejó de decirse el 2026-12-06—, contado en el servidor. Sin protocolo, el
   * reporte preventivo se llena a mano.
   */
  protected readonly filas = computed(() =>
    (this.listado.data()?.pages ?? [])
      .flatMap((pagina) => pagina.filas ?? [])
      .filter((fila) => !!fila.tipo)
      .map((fila) => ({
        tipo: fila.tipo!,
        modelos: fila.modelos ?? 0,
        pasos: fila.pasos ?? 0,
      })),
  );
  protected readonly total = computed(() => this.ultima()?.total ?? 0);

  /** «30 de 247»: cuántos hay a la vista. */
  protected readonly rango = computed(() => `${this.filas().length} de ${this.total()}`);
  protected readonly faltan = computed(() => Math.max(this.total() - this.filas().length, 0));
  protected readonly TAMANO_DE_TANDA = TAMANO_DE_TANDA;

  /** Sin buscar y sin ningún tipo: no es que la búsqueda no encuentre, es que no hay tipos. */
  protected readonly sinTipos = computed(
    () => !this.buscado() && !this.fichas().length && this.ultima()?.total === 0,
  );

  /**
   * La tanda siguiente, si queda alguna. El aviso de llegar al final puede repetirse antes de que la
   * consulta diga que ya está pidiendo: {@code cancelRefetch: false} hace que las repetidas no hagan nada.
   */
  protected verMas(): void {
    if (this.listado.hasNextPage()) {
      void this.listado.fetchNextPage({ cancelRefetch: false });
    }
  }

  protected readonly puedeEscribir = computed(() => this.sesion.puede('equipment.write'));

  protected readonly etiquetas = ETIQUETA_DE_MODALIDAD;

  protected readonly hayError = computed(() => this.listado.isError());
  protected readonly mensajeDeError = computed(() => traducirError(this.listado.error()));

  protected etiquetaDeModalidad(modalidad: ModalidadDeVerificacion | undefined): string {
    return modalidad ? ETIQUETA_DE_MODALIDAD[modalidad] : 'Sin definir';
  }

  /**
   * Una verificación en una línea: «Temperatura (°C, ±0,5)». La tolerancia solo aparece si se declaró.
   * Desde el 2026-12-06 va una por verificación, con su modalidad debajo; antes se unían con « · ».
   */
  protected resumenDe(verificacion: VerificacionDeTipo): string {
    return verificacion.tolerancia === undefined || verificacion.tolerancia === null
      ? `${verificacion.magnitud} (${verificacion.unidad})`
      : `${verificacion.magnitud} (${verificacion.unidad}, ±${verificacion.tolerancia.toLocaleString('es-CO')})`;
  }
}

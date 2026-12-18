import { ChangeDetectionStrategy, Component, computed, inject, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CatalogoApi } from '../../equipment/catalogo-api';
import { EquipoApi } from '../../equipment/equipo-api';
import { OrdenApi } from '../orden-api';
import { traducirError } from '../../../core/errores/traducir';
import { fechaCorta } from '../../../core/fechas';
import { ETIQUETA_DE_TIPO_DE_SERVICIO, FilaDeResumenDeEquipos } from '../../../core/api/tipos';
import { PatronesDeUnTipo } from './patrones-de-un-tipo';
import { ParametroDeLaOrden, PatronesDeUnTipoCalibrado } from './patrones-de-un-tipo-calibrado';
import { pidePatrones } from './se-verifica';
import { Icono } from '../../../shared/icono/icono';

/** Un tipo de la orden con su bloque: el de hoy, o el de un tipo que se calibra. */
interface Bloque {
  readonly idTipo: string;
  readonly nombre: string;
  readonly guardados: readonly string[];
  /** Los parámetros de su plantilla; vacío si no se calibra en la orden. */
  readonly parametros: readonly ParametroDeLaOrden[];
}

/**
 * Los patrones que la orden lleva a su visita, por tipo de equipo (V60, 2026-11-19).
 *
 * <p>Decidido por el usuario: la orden elige los suyos por tipo, para repartir dos del mismo uso entre dos
 * tipos —las pesas de 5 kg para las pesa bebé y las de 20 kg para las de piso—, y cada reporte de ese tipo
 * los recibe. Se cambian hasta ejecutarla. Si el catálogo admite para un tipo un solo patrón vigente, la
 * orden ya lo trae puesto al llegar aquí.
 *
 * <p><b>En una orden de calibración</b> (2026-12-14, maqueta «Orden» aprobada), un tipo cuya entrada trae
 * los parámetros de su plantilla usa su propio bloque: lo que cuenta son los patrones de esos parámetros, y
 * el bloque dice a cuál llega cada uno. Lo decide el servidor —orden de calibración y plantilla declarada—,
 * y aquí no se recalcula. Los demás tipos conservan el bloque de hoy.
 *
 * <p><b>En una ventana sobre la ficha de la orden</b> desde el 2026-12-14 (pedido por el usuario), con
 * {@code enVentana}, como «Añadir equipos»: sin el título ni el subtítulo, que la ventana ya dice, y con un
 * pie que la cierra en lugar del enlace de vuelta. Guardar un bloque no la cierra, porque puede haber varios
 * tipos. La página sigue existiendo en {@code /ordenes/:id/patrones}, para un enlace guardado.
 */
@Component({
  selector: 'app-patrones-de-la-orden',
  imports: [Icono, RouterLink, PatronesDeUnTipo, PatronesDeUnTipoCalibrado],
  templateUrl: './patrones-de-la-orden.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PatronesDeLaOrden {
  readonly id = input.required<string>();
  /** Dentro de la ventana de la ficha: sin título propio y con «Cerrar» al pie. */
  readonly enVentana = input(false);
  readonly cerrado = output<void>();

  private readonly ordenes = inject(OrdenApi);
  private readonly catalogo = inject(CatalogoApi);
  private readonly equiposApi = inject(EquipoApi);

  protected readonly orden = this.ordenes.detalle(this.id);
  protected readonly porTipo = this.ordenes.patrones(this.id);
  private readonly tipos = this.catalogo.listarTipos();
  protected readonly patrones = this.catalogo.listarPatrones();

  protected readonly cargando = computed(
    () =>
      this.orden.isPending() ||
      this.porTipo.isPending() ||
      this.tipos.isPending() ||
      this.patrones.isPending(),
  );

  protected readonly mensajeDeError = computed(() => {
    const error =
      this.orden.error() ?? this.porTipo.error() ?? this.tipos.error() ?? this.patrones.error();
    return error ? traducirError(error) : '';
  });

  protected readonly deCalibracion = computed(
    () => this.orden.data()?.tipoServicio === 'CALIBRACION',
  );

  /** «Calibración · Hospital Central · Sede Norte · 03 dic 2026». */
  protected readonly subtitulo = computed(() => {
    const orden = this.orden.data();
    if (!orden) {
      return '';
    }

    return [
      orden.tipoServicio ? ETIQUETA_DE_TIPO_DE_SERVICIO[orden.tipoServicio] : '',
      orden.nombreCliente,
      orden.nombreSede,
      orden.fechaMantenimiento ? fechaCorta(orden.fechaMantenimiento) : '',
    ]
      .filter(Boolean)
      .join(' · ');
  });

  /** Mientras no se ejecuta, se cambian: lo mismo que comprueba el servidor. */
  protected readonly editable = computed(
    () => this.orden.data()?.estadoEjecucion !== 'EJECUTADA' && !!this.orden.data()?.estadoActivo,
  );

  private readonly nombresDeTipos = computed(
    () => new Map((this.tipos.data() ?? []).map((t) => [t.id, t])),
  );

  /**
   * Un bloque por tipo de la orden que pide patrones, por nombre: los que no se verifican ni se calibran,
   * no.
   */
  protected readonly bloques = computed<readonly Bloque[]>(() => {
    const tipos = this.nombresDeTipos();

    return (this.porTipo.data() ?? [])
      .filter((tipo) => pidePatrones(tipos.get(tipo.idTipoEquipo), tipo.patrones, tipo.parametros))
      .map((tipo) => ({
        idTipo: tipo.idTipoEquipo!,
        nombre: tipos.get(tipo.idTipoEquipo)?.nombre ?? 'Tipo de equipo',
        guardados: tipo.patrones ?? [],
        parametros: tipo.parametros ?? [],
      }))
      .sort((a, b) => a.nombre.localeCompare(b.nombre, 'es'));
  });

  /** En una orden de calibración, los tipos de la orden sin bloque, por nombre: se dicen al final. */
  protected readonly sinBloque = computed(() => {
    if (!this.deCalibracion()) {
      return [];
    }
    const tipos = this.nombresDeTipos();
    const conBloque = new Set(this.bloques().map((bloque) => bloque.idTipo));

    return (this.porTipo.data() ?? [])
      .filter((tipo) => !conBloque.has(tipo.idTipoEquipo!))
      .map((tipo) => tipos.get(tipo.idTipoEquipo)?.nombre ?? 'Tipo de equipo')
      .sort((a, b) => a.localeCompare(b, 'es'));
  });

  /**
   * Los equipos de la orden, para la cabecera de cada tipo que se calibra. Solo se piden si hay alguno: los
   * bloques de hoy no los enseñan. Si no llegan, la cabecera sale sin ellos y nada más espera.
   */
  private readonly idsDeEquipos = computed(() =>
    this.bloques().some((bloque) => bloque.parametros.length)
      ? (this.orden.data()?.equipos ?? []).map((e) => e.idEquipoCliente!).filter(Boolean)
      : [],
  );
  private readonly resumenDeEquipos = this.equiposApi.resumenDe(this.idsDeEquipos);

  protected readonly equiposPorTipo = computed(() => {
    const porTipo = new Map<string, FilaDeResumenDeEquipos[]>();
    for (const fila of this.resumenDeEquipos.data()?.filas ?? []) {
      const suyos = porTipo.get(fila.idTipoEquipo ?? '') ?? [];
      porTipo.set(fila.idTipoEquipo ?? '', [...suyos, fila]);
    }

    return porTipo;
  });

  /** Tiene equipos, pero ninguno de un tipo que se verifique. */
  protected readonly sinVerificables = computed(
    () => !!this.porTipo.data()?.length && !this.bloques().length,
  );
}

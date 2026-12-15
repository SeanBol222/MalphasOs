import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  linkedSignal,
  signal,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { OrdenApi } from '../orden-api';
import { traducirError } from '../../../core/errores/traducir';
import { fechaCorta, fechaIso, HOY } from '../../../core/fechas';
import { FilaDeResumenDeEquipos, PatronesDeLaOrden, Patron } from '../../../core/api/tipos';
import { llegadaDelPatron } from '../../equipment/elegibilidad-de-patron';
import { conComa } from '../../report/calibracion/numeros';

/** Un parámetro de la plantilla del tipo, como lo manda la orden. */
export type ParametroDeLaOrden = NonNullable<PatronesDeLaOrden['parametros']>[number];

/** Lo que la columna de la derecha dice de un patrón en un parámetro que lo admite. */
interface LineaDeU {
  readonly parametro: string;
  /** «0,3 °C», o nulo si su certificado no declara U en la unidad del parámetro. */
  readonly u: string | null;
  readonly k: string;
  readonly unidad: string;
}

/** Un patrón tal como se ofrece para el tipo. */
interface Candidato {
  readonly id: string;
  readonly nombre: string;
  readonly ficha: string;
  readonly lineas: readonly LineaDeU[];
  /** Por qué no llega a los reportes, uno solo; nulo si llega a algún parámetro. */
  readonly motivo: string | null;
  /** Si el motivo es la U que falta: se enlaza a donde se registra. */
  readonly faltaLaU: boolean;
  /** Activo y vigente, tenga U o no: lo único que se puede marcar de nuevo. */
  readonly marcable: boolean;
}

/** Lo que el resumen dice de un parámetro de la plantilla con lo marcado en pantalla. */
interface ResumenDeParametro {
  readonly id: string;
  readonly nombre: string;
  readonly unidad: string;
  /** Los marcados que llegan a él, por nombre. */
  readonly llegan: readonly string[];
  /** Si algún candidato llegaría, aunque no esté marcado. */
  readonly alguienLlegaria: boolean;
}

/**
 * Los patrones que la orden lleva para un tipo que se calibra (maqueta «Orden», lienzo «Informe de
 * calibración», aprobada el 2026-12-14).
 *
 * <p><b>La elección sigue siendo por tipo de equipo</b> (decidido por el usuario el 2026-12-11): el
 * ingeniero carga una maleta por tipo. Los parámetros de la plantilla son una lectura: cada reporte recibe
 * en cada parámetro los elegidos que el catálogo admite para él, activos, vigentes y con su U en la unidad
 * del parámetro. El resumen de arriba lo dice con lo marcado en pantalla, antes de guardar.
 *
 * <p>Se ofrecen los que admite algún parámetro, y además los ya elegidos aunque ninguno los admita o ya no
 * estén en el catálogo, para poder quitarlos: un patrón admitido solo para verificar no llega a ningún
 * parámetro y ofrecerlo engañaría. Se marca solo el activo y vigente; el que no tiene U se puede marcar,
 * con el aviso de que no llega, para que se vea dónde arreglarlo.
 */
@Component({
  selector: 'app-patrones-de-un-tipo-calibrado',
  imports: [RouterLink],
  templateUrl: './patrones-de-un-tipo-calibrado.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PatronesDeUnTipoCalibrado {
  readonly idOrden = input.required<string>();
  readonly idTipo = input.required<string>();
  readonly nombre = input.required<string>();
  /** Los equipos de este tipo en la orden, para la cabecera; vacío si el resumen no llegó. */
  readonly equipos = input<readonly FilaDeResumenDeEquipos[]>([]);
  /** Los que la orden lleva hoy para el tipo, como los guardó el servidor. */
  readonly guardados = input.required<readonly string[]>();
  /** Los parámetros de la plantilla, en su orden, con los patrones que admite cada uno. */
  readonly parametros = input.required<readonly ParametroDeLaOrden[]>();
  /** El catálogo de patrones de la empresa, con sus incertidumbres por unidad. */
  readonly patrones = input.required<readonly Patron[]>();
  readonly editable = input(true);

  private readonly hoy = fechaIso(inject(HOY)());
  protected readonly asignacion = inject(OrdenApi).asignarPatrones();

  /** Lo último que el servidor dio por guardado: la entrada, o la respuesta del guardado. */
  private readonly base = linkedSignal(() => this.guardados());

  /**
   * Lo marcado en pantalla. Sigue a lo guardado mientras no haya nada sin guardar: si otra pestaña u otra
   * persona cambia la orden, o el servidor pone solo el único patrón válido, la casilla se marca sola y no
   * queda un cambio que nadie hizo —guardarlo lo quitaría de la orden y de los reportes abiertos—. Lo
   * marcado a mano y sin guardar no se pisa.
   */
  protected readonly elegidos = linkedSignal<readonly string[], readonly string[]>({
    source: this.base,
    computation: (base, previo) =>
      previo && distintos(previo.source, previo.value) ? previo.value : [...base],
  });
  protected readonly fallo = signal('');
  protected readonly guardadoAhora = signal(false);

  /** «1D560D · Kern EOB 150K · Serie B-0042», o «3 equipos en la orden». */
  protected readonly cabecera = computed(() => {
    const equipos = this.equipos();

    if (equipos.length > 1) {
      return { varios: `${equipos.length} equipos en la orden` };
    }
    const equipo = equipos[0];
    if (!equipo?.id) {
      return null;
    }

    return {
      uid: equipo.id.slice(0, 6).toUpperCase(),
      resto: [
        [equipo.marca, equipo.modelo].filter(Boolean).join(' '),
        equipo.serie ? `Serie ${equipo.serie}` : '',
      ]
        .filter(Boolean)
        .join(' · '),
    };
  });

  private readonly porId = computed(() => new Map(this.patrones().map((p) => [p.id!, p])));

  protected readonly marcados = computed(() => new Set(this.elegidos()));

  protected readonly candidatos = computed<readonly Candidato[]>(() => {
    const parametros = this.parametros();
    const ids = new Set([
      ...parametros.flatMap((p) => p.admitidos ?? []),
      ...this.guardados(),
      ...this.elegidos(),
    ]);

    return [...ids]
      .map((id) => this.candidato(id))
      .sort(
        (a, b) =>
          Number(!a.marcable) - Number(!b.marcable) || a.nombre.localeCompare(b.nombre, 'es'),
      );
  });

  private candidato(id: string): Candidato {
    const patron = this.porId().get(id);
    const suyos = this.parametros().filter((p) => p.admitidos?.includes(id));
    const llegadas = suyos.map((parametro) => ({
      parametro,
      llegada: patron ? llegadaDelPatron(patron, parametro.idUnidad, this.hoy) : null,
    }));

    const lineas = llegadas.map(({ parametro, llegada }) => ({
      parametro: parametro.nombre ?? '',
      unidad: parametro.unidad ?? '',
      u: llegada?.incertidumbre ? conComa(llegada.incertidumbre.incertidumbre) : null,
      k: conComa(llegada?.incertidumbre?.factorCobertura ?? 2),
    }));

    const vence = patron?.vencimientoCertificado;
    const ficha = [
      patron?.marca,
      patron?.modelo,
      patron?.serie ? `Serie ${patron.serie}` : '',
      patron?.codigoInterno ? `Código ${patron.codigoInterno}` : '',
      patron?.certificado ? `Cert. ${patron.certificado}` : '',
      vence ? `${vence < this.hoy ? 'venció el' : 'vence'} ${fechaCorta(vence)}` : '',
    ]
      .filter(Boolean)
      .join(' · ');

    // Retirado y vencido no dependen de la unidad: lo dice cualquiera de sus parámetros.
    const primera = llegadas[0]?.llegada?.motivo;
    const sinU = llegadas.filter(({ llegada }) => llegada?.motivo === 'SIN_U');
    let motivo: string | null = null;
    let faltaLaU = false;
    if (!patron) {
      motivo = 'Ya no está en el catálogo';
    } else if (!suyos.length) {
      motivo = 'No llega a ningún parámetro de la calibración';
    } else if (primera === 'RETIRADO') {
      motivo = 'Retirado';
    } else if (primera === 'VENCIDO') {
      motivo = 'Certificado vencido';
    } else if (sinU.length === llegadas.length) {
      const unidades = [...new Set(sinU.map(({ parametro }) => parametro.unidad ?? ''))];
      motivo = `No llega a los reportes: sin U registrada para ${enLista(unidades)}`;
      faltaLaU = true;
    }

    return {
      id,
      nombre: patron?.nombre ?? 'Patrón',
      ficha,
      lineas,
      motivo,
      faltaLaU,
      marcable: !!patron && !!suyos.length && primera !== 'RETIRADO' && primera !== 'VENCIDO',
    };
  }

  /** Uno marcable siempre; uno que no lo es, solo para quitarlo mientras está marcado. */
  protected sePuedeTocar(candidato: Candidato): boolean {
    return candidato.marcable || this.marcados().has(candidato.id);
  }

  protected readonly resumen = computed<readonly ResumenDeParametro[]>(() => {
    const marcados = this.marcados();
    const porId = this.porId();
    const llega = (id: string, parametro: ParametroDeLaOrden) => {
      const patron = porId.get(id);
      return !!patron && llegadaDelPatron(patron, parametro.idUnidad, this.hoy).motivo === null;
    };

    return this.parametros().map((parametro) => {
      const admitidos = parametro.admitidos ?? [];

      return {
        id: parametro.idParametro ?? parametro.nombre ?? '',
        nombre: parametro.nombre ?? '',
        unidad: parametro.unidad ?? '',
        llegan: admitidos
          .filter((id) => marcados.has(id) && llega(id, parametro))
          .map((id) => porId.get(id)?.nombre ?? 'Patrón')
          .sort((a, b) => a.localeCompare(b, 'es')),
        alguienLlegaria: admitidos.some((id) => llega(id, parametro)),
      };
    });
  });

  protected readonly hayCambios = computed(() => distintos(this.base(), this.elegidos()));

  protected alternar(idPatron: string): void {
    this.guardadoAhora.set(false);
    this.elegidos.update((suyos) =>
      suyos.includes(idPatron) ? suyos.filter((id) => id !== idPatron) : [...suyos, idPatron],
    );
  }

  protected async guardar(): Promise<void> {
    // El botón no se desactiva —perdería el foco—: dice aria-disabled, y aquí se ignora el clic.
    if (this.asignacion.isPending() || !this.hayCambios()) {
      return;
    }
    this.fallo.set('');
    this.guardadoAhora.set(false);
    try {
      const fijados = await this.asignacion.mutateAsync({
        id: this.idOrden(),
        idTipoEquipo: this.idTipo(),
        asignacion: { patrones: [...this.elegidos()] },
      });
      // Primero lo guardado y después lo marcado: lo marcado ya no difiere de su base y vuelve a seguirla.
      this.base.set([...(fijados.patrones ?? [])]);
      this.elegidos.set([...(fijados.patrones ?? [])]);
      this.guardadoAhora.set(true);
    } catch (error) {
      this.fallo.set(traducirError(error));
    }
  }
}

/** Si dos listas de identificadores no tienen los mismos, sin mirar el orden. */
function distintos(antes: readonly string[], ahora: readonly string[]): boolean {
  const conjunto = new Set(antes);

  return conjunto.size !== ahora.length || ahora.some((id) => !conjunto.has(id));
}

/** «°C», «°C y %HR», «°C, %HR y hPa». */
function enLista(textos: readonly string[]): string {
  return new Intl.ListFormat('es', { type: 'conjunction' }).format(textos);
}

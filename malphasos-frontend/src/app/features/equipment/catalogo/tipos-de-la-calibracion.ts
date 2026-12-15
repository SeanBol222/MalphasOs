import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { PlantillaDeCalibracionApi } from '../plantilla-de-calibracion-api';
import { detallesDe, traducirError } from '../../../core/errores/traducir';
import { TipoDeLaCalibracion, TipoParaCalibrar } from '../../../core/api/tipos';
import { Buscador, Opcion } from '../../../shared/buscador/buscador';

/** Una fila de la tabla: un tipo guardado o uno añadido sin guardar. */
interface FilaDeTipo {
  readonly id: string;
  readonly nombre: string;
  readonly porGuardar: boolean;
  readonly retirado: boolean;
  /** Los borradores de calibración abiertos con datos; nulo si no se sabe. */
  readonly abiertos: number | null;
}

/**
 * Los tipos de equipo que se calibran con una calibración (V75, maquetas «Cal-A-Editor» y «Cal-A-Buscador»
 * del 2026-12-14): un bloque del editor con su propio guardado, «Guardar tipos», aparte de «Guardar
 * calibración». Un tipo está en una sola: elegir uno que está en otra lo mueve aquí al guardar.
 *
 * <p>Se añade con el buscador, que en reposo está vacío, al entrar sin escribir ofrece lo usado hace poco y
 * al escribir las coincidencias, cada una con su situación —«sin calibración», «hoy en «X»: se movería
 * aquí»—. Lo añadido y sin guardar lleva la marca «Por guardar», y la línea de estado dice cuántos faltan.
 *
 * <p>Un tipo con reportes de calibración abiertos con datos no entra, no sale y no se mueve hasta cerrarlos
 * o vaciarlos (`ERR_EQUIPMENT_029`): se ve en el buscador, apagado y diciendo por qué, y su «Quitar» está
 * apagado. La pantalla refleja la regla; el servidor la decide.
 */
@Component({
  selector: 'app-tipos-de-la-calibracion',
  imports: [Buscador, ReactiveFormsModule],
  templateUrl: './tipos-de-la-calibracion.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TiposDeLaCalibracion {
  /** La calibración, ya guardada. */
  readonly idCalibracion = input.required<string>();
  /** Los tipos que el servidor tiene asociados. */
  readonly tipos = input.required<readonly TipoDeLaCalibracion[]>();
  /** Una calibración retirada se mira y no se cambia. */
  readonly soloLectura = input(false);

  private readonly api = inject(PlantillaDeCalibracionApi);
  protected readonly paraCalibrar = this.api.tiposParaCalibrar();
  protected readonly asignacion = this.api.asignarTipos();

  /** Lo añadido sin guardar, en el orden en que se añadió. */
  private readonly anadidos = signal<readonly string[]>([]);
  /** Los guardados que se quitaron sin guardar. */
  private readonly quitados = signal<ReadonlySet<string>>(new Set());

  protected readonly fallo = signal('');
  protected readonly detalles = signal<readonly string[]>([]);
  protected readonly confirmacion = signal('');

  /** El campo del buscador: elegir un tipo lo añade y lo vacía. */
  protected readonly buscador = new FormControl('', { nonNullable: true });

  private readonly porId = computed(
    () => new Map((this.paraCalibrar.data() ?? []).map((t) => [t.id!, t] as const)),
  );

  protected readonly filas = computed<FilaDeTipo[]>(() => {
    const porId = this.porId();
    const guardados = this.tipos()
      .filter((t) => !!t.id && !this.quitados().has(t.id))
      .map((t) => ({
        id: t.id!,
        nombre: t.nombre ?? '',
        porGuardar: false,
        retirado: t.activo === false,
        abiertos: porId.get(t.id!)?.borradoresAbiertos ?? null,
      }));
    const nuevos = this.anadidos().map((id) => ({
      id,
      nombre: porId.get(id)?.nombre ?? '',
      porGuardar: true,
      retirado: false,
      abiertos: porId.get(id)?.borradoresAbiertos ?? null,
    }));

    return [...guardados, ...nuevos];
  });

  /** Cuántos cambian al guardar: los añadidos y los quitados. */
  protected readonly cambios = computed(() => this.anadidos().length + this.quitados().size);

  protected readonly estado = computed(() => {
    const cuantos = this.cambios();

    if (!cuantos) {
      return 'Sin cambios por guardar.';
    }

    return cuantos === 1 ? 'Un tipo por guardar.' : `${cuantos} tipos por guardar.`;
  });

  /**
   * Lo que el buscador ofrece: todos los tipos vigentes menos los que ya están en la tabla, cada uno con su
   * situación. Un tipo con borradores abiertos con datos se ofrece apagado.
   */
  protected readonly opciones = computed<readonly Opcion[]>(() => {
    const enLaTabla = new Set(this.filas().map((f) => f.id));

    return (this.paraCalibrar.data() ?? [])
      .filter((t) => !!t.id && !!t.nombre && !enLaTabla.has(t.id))
      .map((t) => this.opcionDe(t));
  });

  /** «Busca sin tildes y sin mayúsculas entre los 247 tipos de equipo.» */
  protected readonly ayuda = computed(() => {
    const total = this.paraCalibrar.data()?.length;

    return total === undefined
      ? ''
      : `Busca sin tildes y sin mayúsculas entre los ${total} tipos de equipo.`;
  });

  protected readonly errorDeCarga = computed(() =>
    this.paraCalibrar.error() ? traducirError(this.paraCalibrar.error()) : '',
  );

  protected readonly puedeGuardar = computed(
    () =>
      !this.soloLectura() &&
      this.cambios() > 0 &&
      !this.asignacion.isPending() &&
      this.paraCalibrar.isSuccess(),
  );

  constructor() {
    // Elegir en el buscador añade y deja el campo vacío para el siguiente: es una acción, no un estado.
    this.buscador.valueChanges.pipe(takeUntilDestroyed()).subscribe((id) => {
      if (id) {
        this.anadir(id);
        this.buscador.setValue('', { emitEvent: false });
      }
    });
  }

  /** Hay un tipo que no puede salir: se dice por qué, una vez, bajo la tabla. */
  protected readonly algunoSeQueda = computed(
    () => !this.soloLectura() && this.filas().some((fila) => !this.sePuedeQuitar(fila)),
  );

  /** Un tipo con reportes abiertos no sale, salvo el que se añadió y todavía no está guardado. */
  protected sePuedeQuitar(fila: FilaDeTipo): boolean {
    return !this.soloLectura() && (fila.porGuardar || !fila.abiertos);
  }

  protected abiertosDe(fila: FilaDeTipo): string {
    if (fila.abiertos === null) {
      return '—';
    }

    return fila.abiertos ? String(fila.abiertos) : 'Ninguno';
  }

  protected quitar(fila: FilaDeTipo): void {
    if (!this.sePuedeQuitar(fila)) {
      return;
    }
    this.confirmacion.set('');
    if (fila.porGuardar) {
      this.anadidos.update((ids) => ids.filter((id) => id !== fila.id));
    } else {
      this.quitados.update((ids) => new Set(ids).add(fila.id));
    }
  }

  protected async guardar(): Promise<void> {
    if (!this.puedeGuardar()) {
      return;
    }
    this.fallo.set('');
    this.detalles.set([]);
    this.confirmacion.set('');
    try {
      await this.asignacion.mutateAsync({
        id: this.idCalibracion(),
        asignacion: { tipos: this.filas().map((f) => f.id) },
      });
      this.anadidos.set([]);
      this.quitados.set(new Set());
      this.confirmacion.set('Tipos guardados.');
    } catch (error) {
      this.fallo.set(traducirError(error));
      this.detalles.set(detallesDe(error));
    }
  }

  private anadir(id: string): void {
    this.confirmacion.set('');
    const tipo = this.porId().get(id);

    if (!tipo || (tipo.borradoresAbiertos ?? 0) > 0) {
      return;
    }
    // Uno guardado que se había quitado vuelve sin más: no es un cambio.
    if (this.quitados().has(id)) {
      this.quitados.update((ids) => {
        const quedan = new Set(ids);

        quedan.delete(id);

        return quedan;
      });

      return;
    }
    if (!this.anadidos().includes(id)) {
      this.anadidos.update((ids) => [...ids, id]);
    }
  }

  private opcionDe(tipo: TipoParaCalibrar): Opcion {
    const abiertos = tipo.borradoresAbiertos ?? 0;

    if (abiertos > 0) {
      return {
        id: tipo.id!,
        etiqueta: tipo.nombre!,
        desactivada: true,
        detalle: `tiene ${abiertos} ${abiertos === 1 ? 'reporte de calibración abierto' : 'reportes de calibración abiertos'}: no se puede mover hasta cerrarlos o vaciarlos`,
      };
    }
    if (tipo.calibracion?.id === this.idCalibracion()) {
      return {
        id: tipo.id!,
        etiqueta: tipo.nombre!,
        detalle: 'quitado sin guardar: vuelve a esta',
      };
    }
    if (tipo.calibracion) {
      return {
        id: tipo.id!,
        etiqueta: tipo.nombre!,
        detalle: `hoy en «${tipo.calibracion.nombre}»: `,
        detalleFuerte: 'se movería aquí',
      };
    }

    return { id: tipo.id!, etiqueta: tipo.nombre!, detalle: 'sin calibración' };
  }
}

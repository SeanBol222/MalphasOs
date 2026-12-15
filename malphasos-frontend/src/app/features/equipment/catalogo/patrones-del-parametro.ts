import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { PlantillaDeCalibracionApi } from '../plantilla-de-calibracion-api';
import { traducirError } from '../../../core/errores/traducir';
import { normalizar } from '../../../core/texto';
import { Patron } from '../../../core/api/tipos';
import { incertidumbreEn } from './plantilla-de-calibracion';

/** Lo que el servidor admite por parámetro: más de cien patrones se rechazan, y mejor no dejarlos elegir. */
export const MAXIMO_DE_PATRONES = 100;

/**
 * Con qué equipos patrón se calibra un parámetro de una calibración (V70; compartida desde V75).
 *
 * <p>Un bloque dentro del parámetro, con su propia operación: el servidor guarda los patrones aparte de la
 * calibración, colgados del parámetro que ya existe. Por eso un parámetro que todavía no se ha guardado no los
 * puede elegir —se dice— y uno cuya unidad cambió tampoco: al guardar la plantilla el servidor se los quita,
 * porque eran de la unidad anterior.
 *
 * <p>Se ofrecen los patrones vigentes y, además, los retirados que ya estaban elegidos, marcados: así se
 * pueden quitar. Cada uno dice si declara incertidumbre en la unidad del parámetro, que es lo que el informe
 * de calibración usa; sin ella el ingeniero no podrá elegirlo para calibrar, pero se puede admitir de todos
 * modos, y registrar su U después.
 */
@Component({
  selector: 'app-patrones-del-parametro',
  templateUrl: './patrones-del-parametro.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PatronesDelParametro {
  /** El de la calibración; nulo mientras no se ha guardado. */
  readonly idCalibracion = input.required<string | null>();
  /** Nulo mientras el parámetro no se ha guardado. */
  readonly idParametro = input.required<string | null>();
  readonly idUnidad = input.required<string>();
  readonly simbolo = input.required<string>();
  /** Si la unidad escrita ya no es la guardada: al guardar, el servidor quita los patrones. */
  readonly unidadCambiada = input(false);
  /** Todos los patrones del catálogo. */
  readonly patrones = input.required<readonly Patron[]>();
  /** Los identificadores admitidos hoy, vigentes y retirados. */
  readonly admitidos = input.required<readonly string[]>();
  /**
   * Los dos listados —los patrones del catálogo y los admitidos hoy— llegaron. Sin ellos no se puede elegir:
   * la lista que se envía es la entera, y una admitida que no llegó se quitaría sin que nadie lo pidiera.
   */
  readonly listos = input(true);
  /** Por qué no llegaron, ya dicho en español; vacío si no falló nada. «No tiene» no es «no se pudo consultar». */
  readonly errorDeCarga = input('');

  private readonly api = inject(PlantillaDeCalibracionApi);
  protected readonly asignacion = this.api.asignarPatrones();

  protected readonly cambiando = signal(false);
  protected readonly elegidos = signal<readonly string[]>([]);
  protected readonly filtro = signal('');
  protected readonly fallo = signal('');

  protected readonly resumen = computed(() => {
    const porId = new Map(this.patrones().map((p) => [p.id, p]));

    return this.admitidos()
      .map((id) => porId.get(id))
      .filter((p): p is Patron => !!p)
      .map((patron) => this.describir(patron));
  });

  protected readonly candidatos = computed(() => {
    const buscado = normalizar(this.filtro().trim());
    const suyos = new Set(this.elegidos());

    return this.patrones()
      .filter((p) => suyos.has(p.id!) || (p.estadoActivo && this.casa(p, buscado)))
      .map((patron) => ({ ...this.describir(patron), elegido: suyos.has(patron.id!) }))
      .sort(
        (a, b) =>
          // Los elegidos primero; luego los que sirven para calibrar en esta unidad, que son los que
          // alguien viene a buscar; y por nombre.
          Number(b.elegido) - Number(a.elegido) ||
          Number(!!b.incertidumbre) - Number(!!a.incertidumbre) ||
          (a.patron.nombre ?? '').localeCompare(b.patron.nombre ?? ''),
      );
  });

  /** Ya hay el máximo elegido: los demás no se pueden marcar hasta quitar alguno. */
  protected readonly lleno = computed(() => this.elegidos().length >= MAXIMO_DE_PATRONES);

  protected readonly MAXIMO_DE_PATRONES = MAXIMO_DE_PATRONES;

  protected readonly hayCambios = computed(() => {
    const antes = new Set(this.admitidos());
    const ahora = this.elegidos();

    return antes.size !== ahora.length || ahora.some((id) => !antes.has(id));
  });

  protected abrir(): void {
    if (!this.listos()) {
      return;
    }
    this.elegidos.set([...this.admitidos()]);
    this.filtro.set('');
    this.fallo.set('');
    this.cambiando.set(true);
  }

  protected alternar(id: string): void {
    if (!this.elegidos().includes(id) && this.lleno()) {
      return;
    }
    this.elegidos.update((lista) =>
      lista.includes(id) ? lista.filter((otro) => otro !== id) : [...lista, id],
    );
  }

  protected async guardar(): Promise<void> {
    this.fallo.set('');
    try {
      await this.asignacion.mutateAsync({
        id: this.idCalibracion()!,
        idParametro: this.idParametro()!,
        asignacion: { patrones: [...this.elegidos()] },
      });
      this.cambiando.set(false);
    } catch (error) {
      this.fallo.set(traducirError(error));
    }
  }

  /** Un patrón y lo que declara en la unidad de este parámetro. */
  private describir(patron: Patron) {
    return {
      patron,
      retirado: !patron.estadoActivo,
      incertidumbre: incertidumbreEn(patron, this.idUnidad(), this.simbolo()),
    };
  }

  private casa(patron: Patron, buscado: string): boolean {
    return (
      !buscado ||
      [patron.nombre, patron.marca, patron.modelo, patron.serie, patron.codigoInterno].some(
        (campo) => !!campo && normalizar(campo).includes(buscado),
      )
    );
  }
}

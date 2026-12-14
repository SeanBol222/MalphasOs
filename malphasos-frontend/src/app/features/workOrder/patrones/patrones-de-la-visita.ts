import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CatalogoApi } from '../../equipment/catalogo-api';
import { OrdenApi } from '../orden-api';
import { pidePatrones } from './se-verifica';

/**
 * Lo que la orden lleva a la visita, en su ficha (V60): por tipo de equipo, los nombres de sus patrones,
 * y el enlace para cambiarlos mientras no se ejecute. Es lo que el ingeniero mira antes de salir.
 */
@Component({
  selector: 'app-patrones-de-la-visita',
  imports: [RouterLink],
  templateUrl: './patrones-de-la-visita.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PatronesDeLaVisita {
  readonly idOrden = input.required<string>();
  /** Si quien mira puede cambiarlos ahora: con work-order.write y la orden sin ejecutar. */
  readonly cambiables = input(false);

  private readonly catalogo = inject(CatalogoApi);
  protected readonly porTipo = inject(OrdenApi).patrones(this.idOrden);
  private readonly tipos = this.catalogo.listarTipos();
  private readonly patrones = this.catalogo.listarPatrones();

  protected readonly cargando = computed(
    () => this.porTipo.isPending() || this.tipos.isPending() || this.patrones.isPending(),
  );

  protected readonly filas = computed(() => {
    const tipos = new Map((this.tipos.data() ?? []).map((t) => [t.id, t]));
    const patrones = new Map(
      (this.patrones.data() ?? []).map((p) => [p.id, `${p.nombre} · serie ${p.serie}`]),
    );

    // Los tipos que ni se verifican ni se calibran no llevan patrones, y no se listan (2026-11-22). Uno
    // que solo se calibra sí, como en la página de los patrones (2026-12-14).
    return (this.porTipo.data() ?? [])
      .filter((tipo) => pidePatrones(tipos.get(tipo.idTipoEquipo), tipo.patrones, tipo.parametros))
      .map((tipo) => ({
        idTipo: tipo.idTipoEquipo!,
        tipo: tipos.get(tipo.idTipoEquipo)?.nombre ?? 'Tipo de equipo',
        patrones: (tipo.patrones ?? [])
          .map((id) => patrones.get(id) ?? 'Patrón')
          .sort((a, b) => a.localeCompare(b, 'es')),
      }))
      .sort((a, b) => a.tipo.localeCompare(b.tipo, 'es'));
  });

  /** Tiene equipos, pero ninguno de un tipo que se verifique. */
  protected readonly sinVerificables = computed(
    () => !!this.porTipo.data()?.length && !this.filas().length,
  );
}

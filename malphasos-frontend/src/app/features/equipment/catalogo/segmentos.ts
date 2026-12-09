import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';

/** Una opción de un grupo de botones: lo que vale y lo que dice. */
export interface Segmento<T> {
  readonly valor: T;
  readonly etiqueta: string;
}

/**
 * Un filtro del panel del catálogo como un grupo de botones que se excluyen (2026-12-06), el de «Activos ·
 * Retirados» o «Todos · Con · Sin»: el mismo de Equipos, Clientes y Órdenes, con su rótulo en mayúsculas.
 * Cada botón lleva su borde entero y se solapa un píxel con el de al lado, y en un teléfono, con más de tres,
 * van de dos en dos.
 */
@Component({
  selector: 'app-segmentos',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex min-w-0 flex-[1_1_14rem] flex-col gap-0.5' },
  template: `
    <span class="text-xs font-bold tracking-[0.08em] text-neutral-700 uppercase">{{
      etiqueta()
    }}</span>
    <div
      class="grid grid-cols-[repeat(var(--columnas),minmax(0,1fr))] pt-px pl-px"
      [class.max-md:grid-cols-2]="opciones().length > 3"
      [style.--columnas]="opciones().length"
      role="group"
      [attr.aria-label]="etiqueta()"
    >
      @for (opcion of opciones(); track opcion.etiqueta) {
        <button
          type="button"
          class="-mt-px -ml-px min-h-tactil border border-ink px-0.5"
          [class]="
            opcion.valor === valor() ? 'bg-ink font-bold text-white' : 'bg-white font-semibold'
          "
          [attr.aria-pressed]="opcion.valor === valor()"
          [attr.data-segmento]="etiqueta() + ':' + opcion.etiqueta"
          (click)="cambia.emit(opcion.valor)"
        >
          {{ opcion.etiqueta }}
        </button>
      }
    </div>
  `,
})
export class Segmentos<T> {
  readonly etiqueta = input.required<string>();
  readonly opciones = input.required<readonly Segmento<T>[]>();
  readonly valor = input.required<T>();
  readonly cambia = output<T>();
}

/** Las de siempre: los activos o los retirados de una pieza. */
export const ACTIVOS_O_RETIRADOS: readonly Segmento<boolean>[] = [
  { valor: false, etiqueta: 'Activos' },
  { valor: true, etiqueta: 'Retirados' },
];

/** Todos, los que tienen algo o los que no: «Con» y «Sin» los dice cada pieza. */
export function todosConSin(con: string, sin: string): readonly Segmento<boolean | null>[] {
  return [
    { valor: null, etiqueta: 'Todos' },
    { valor: true, etiqueta: con },
    { valor: false, etiqueta: sin },
  ];
}

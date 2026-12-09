import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  effect,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { AccionDelCatalogo } from './accion-del-catalogo';
import { RouterLink } from '@angular/router';

/**
 * La fila de arriba de cada pieza del catalogo.
 *
 * <p><b>Desde el 2026-12-06</b> (diseño aprobado por el usuario) es la de Equipos, Clientes y Órdenes: el
 * buscador grande, siempre a la vista, y a su lado el botón «Filtros», que despliega el panel de la pieza
 * —lo que cada una proyecta con el atributo {@code filtros}— con sus fichas al pie. Hasta ese día era un
 * título con una lupa que abría un cuadro pequeño. El título y la descripción quedan para el lector de
 * pantalla: lo que se ve lo dice el recuadro de la pieza, arriba.
 *
 * <p>Lo escrito sale por {@link busqueda}; filtrar es cosa de cada pieza, porque cada una busca en datos
 * distintos. Las fichas las da la pieza, que sabe qué tiene puesto, y quitarlas también.
 *
 * <p>El boton de alta navega si se le da {@link enlace} —el tipo tiene pagina propia— y si no avisa por
 * {@link nuevo}. Va arriba a la derecha del Catálogo, en {@link AccionDelCatalogo}; montada sola, sin
 * Catálogo, lo pinta aquí. Sin {@link boton} no se pinta: quien solo lee el catalogo no da de alta.
 */
@Component({
  selector: 'app-cabecera-de-pieza',
  imports: [RouterLink, NgTemplateOutlet],
  templateUrl: './cabecera-de-pieza.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CabeceraDePieza {
  private readonly accion = inject(AccionDelCatalogo, { optional: true });

  readonly titulo = input.required<string>();
  readonly descripcion = input.required<string>();
  /** El identificador del cuadro de texto: cada pieza el suyo, para su etiqueta y sus pruebas. */
  readonly campo = input.required<string>();
  /** En que datos se busca, dicho dentro del cuadro. */
  readonly pista = input('');
  /** La etiqueta del boton de alta, o nulo si quien mira no puede dar de alta. */
  readonly boton = input<string | null>(null);
  /** La ruta a la que lleva el boton, si el alta tiene pagina propia. */
  readonly enlace = input<string | null>(null);
  /** Si la pieza tiene panel de filtros: sin él no hay botón «Filtros». */
  readonly conFiltros = input(false);
  /** Lo que el panel tiene puesto, una ficha por filtro. */
  readonly fichas = input<readonly { clave: string; etiqueta: string }[]>([]);

  readonly busqueda = output<string>();
  readonly nuevo = output<void>();
  /** Quitar un filtro, por la clave de su ficha. */
  readonly quitar = output<string>();
  /** Quitar todos los del panel. */
  readonly quitarTodos = output<void>();
  /** El panel se abrió o se cerró: la pieza pide entonces las listas de sus buscadores. */
  readonly panel = output<boolean>();

  protected readonly filtrosAbiertos = signal(false);

  /** Si el botón de alta va en el Catálogo y no aquí. */
  protected readonly botonFuera = !!this.accion;

  constructor() {
    if (this.accion) {
      const accion = this.accion;
      effect(() => {
        const etiqueta = this.boton();
        accion.accion.set(
          etiqueta ? { etiqueta, enlace: this.enlace(), pulsar: () => this.nuevo.emit() } : null,
        );
      });
      inject(DestroyRef).onDestroy(() => accion.accion.set(null));
    }
  }

  protected alternarFiltros(): void {
    this.filtrosAbiertos.update((abiertos) => !abiertos);
    this.panel.emit(this.filtrosAbiertos());
  }

  protected escribir(evento: Event): void {
    this.busqueda.emit((evento.target as HTMLInputElement).value);
  }
}

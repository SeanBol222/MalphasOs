import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { NAVEGACION } from '../../../core/navegacion';
import { CatalogoApi } from '../catalogo-api';

/**
 * El sitio donde viven las cinco piezas del catalogo, con una a la vista cada vez.
 *
 * <p><b>Antes eran las cinco en la misma pagina</b>, una debajo de otra, y con treinta marcas
 * registradas llegar a los fabricantes eran cuatro pantallas de desplazamiento. Ahora cada pieza tiene
 * su propia ruta —{@code /catalogo/marcas}, {@code /catalogo/fabricantes}—, de modo que se puede
 * enlazar, recargar y volver con el boton de atras, tres cosas que unas pestanas con estado interno no
 * dan.
 *
 * <p>La subnavegacion se deriva de {@link NAVEGACION}, la misma lista de la que salen el menu y las
 * rutas: escribirla aparte seria una segunda lista que se desincroniza, y este proyecto ya tiene
 * precedentes anotados de eso.
 *
 * <p>Entrar en {@code /catalogo} redirige a la primera, porque una pagina que solo tiene un menu no es
 * una pagina.
 *
 * <p><b>Desde el rediseño del 2026-10-11 cada pestaña dice cuántos hay</b> —la maqueta «A-Catalogo»—.
 * Se cuentan solo las vigentes: lo retirado no está en el catálogo de hoy. Hasta el 2026-12-04 esta
 * pantalla pedía las siete listas enteras —unos 1,7 MB, con los 1442 modelos— para contarlas aquí, con
 * el argumento de que cada pieza las encontraba luego en caché; desde ese día los cuenta el servidor,
 * {@code GET /catalog/counts}, en una petición de siete números, y cada pieza pide solo lo suyo.
 */
@Component({
  selector: 'app-catalogo',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './catalogo.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Catalogo {
  /** Las cinco piezas, tal como las declara la navegacion. */
  protected readonly piezas =
    NAVEGACION.find((entrada) => entrada.ruta === 'catalogo')?.hijos ?? [];

  private readonly conteos = inject(CatalogoApi).conteos();

  /** Cuántas vigentes hay de cada pieza, por su ruta. Vacío mientras los conteos no han llegado. */
  protected readonly cuantos = computed(() => {
    const conteos = this.conteos.data() as Record<string, number | undefined> | undefined;

    return Object.fromEntries(
      this.piezas.map((pieza) => [
        pieza.ruta,
        conteos?.[pieza.ruta] === undefined ? '' : String(conteos[pieza.ruta]),
      ]),
    ) as Record<string, string>;
  });
}

import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { NAVEGACION } from '../../../core/navegacion';
import { CatalogoApi } from '../catalogo-api';
import { fechaIso, HOY } from '../../../core/fechas';
import { AccionDelCatalogo } from './accion-del-catalogo';
import { PlantillaDeCalibracionApi } from '../plantilla-de-calibracion-api';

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
  // El botón «Nuevo…» de la pieza abierta: lo pone su cabecera y lo pinta este (2026-12-06).
  providers: [AccionDelCatalogo],
  templateUrl: './catalogo.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Catalogo {
  /** Las cinco piezas, tal como las declara la navegacion. */
  protected readonly piezas =
    NAVEGACION.find((entrada) => entrada.ruta === 'catalogo')?.hijos ?? [];

  private readonly api = inject(CatalogoApi);
  private readonly conteos = this.api.conteos();
  protected readonly accion = inject(AccionDelCatalogo).accion;

  /**
   * Los patrones vencidos, que su recuadro dice en rojo (2026-12-06, pedido por el usuario): un servicio con
   * un patrón vencido no se cierra, y verlo sin entrar es la razón de decirlo. Son una docena, y la pieza
   * los pide igual: es la misma consulta.
   */
  private readonly patrones = this.api.listarPatrones();
  private readonly hoy = inject(HOY);
  protected readonly vencidos = computed(() => {
    const hoy = fechaIso(this.hoy());

    return (this.patrones.data() ?? []).filter(
      (p) => p.estadoActivo && !!p.vencimientoCertificado && p.vencimientoCertificado < hoy,
    ).length;
  });

  /**
   * Las calibraciones vigentes (V75, 2026-12-14): `/catalog/counts` no las cuenta, y el diseño del lote no
   * lo cambia; las cuenta su propia lista, que es corta —una por familia de equipos— y que la pieza pide
   * igual. Si algún día el servidor las cuenta, manda su número.
   */
  private readonly calibraciones = inject(PlantillaDeCalibracionApi).lista();

  /** Cuántas vigentes hay de cada pieza, por su ruta. Vacío mientras los conteos no han llegado. */
  protected readonly cuantos = computed(() => {
    const calibraciones = this.calibraciones.data();
    const conteos = {
      ...(calibraciones ? { calibraciones: calibraciones.length } : {}),
      ...(this.conteos.data() as Record<string, number | undefined> | undefined),
    } as Record<string, number | undefined>;

    return Object.fromEntries(
      this.piezas.map((pieza) => [
        pieza.ruta,
        conteos?.[pieza.ruta] === undefined ? '' : String(conteos[pieza.ruta]),
      ]),
    ) as Record<string, string>;
  });
}

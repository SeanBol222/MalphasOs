import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  signal,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { PlantillaDeCalibracionApi } from '../plantilla-de-calibracion-api';
import { CatalogoApi } from '../catalogo-api';
import { traducirError } from '../../../core/errores/traducir';
import { ResumenDeCalibracion } from '../../../core/api/tipos';
import { AccionDelCatalogo } from './accion-del-catalogo';
import { FAMILIAS } from './plantilla-de-calibracion';
import { VentanaNuevaCalibracion } from './ventana-nueva-calibracion';
import { VentanaDuplicarCalibracion } from './ventana-duplicar-calibracion';

/**
 * Catálogo › Calibraciones (V75, maqueta «Cal-A-Lista» del 2026-12-14): las calibraciones vigentes por
 * familia, con sus parámetros, los tipos que se calibran con cada una y cuántos patrones admiten. Cada
 * calibración se define una vez y se le asocian los tipos; un tipo que no está en ninguna no se calibra.
 *
 * <p>Las acciones de cada fila son enlaces de texto —«Editar» en negrita y «Duplicar» normal—, como en
 * Protocolos: elegido por el usuario. «Nueva calibración» va arriba a la derecha del Catálogo, como el alta
 * de las demás piezas; montada sola, sin Catálogo, la pinta esta pantalla.
 *
 * <p>Solo la ve quien administra el catálogo (`equipment.write`), como sus hermanas: el menú la oculta y la
 * ruta la cierra.
 */
@Component({
  selector: 'app-calibraciones',
  imports: [RouterLink, VentanaNuevaCalibracion, VentanaDuplicarCalibracion],
  templateUrl: './calibraciones.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Calibraciones {
  private readonly api = inject(PlantillaDeCalibracionApi);
  private readonly accion = inject(AccionDelCatalogo, { optional: true });

  protected readonly lista = this.api.lista();
  /** Cuántos tipos vigentes hay: el número del pie. Es la consulta de los recuadros del Catálogo. */
  private readonly conteos = inject(CatalogoApi).conteos();

  /** «Nueva calibración» va en el Catálogo; sin él, aquí. */
  protected readonly botonFuera = !!this.accion;

  protected readonly creando = signal(false);
  protected readonly duplicando = signal<ResumenDeCalibracion | null>(null);
  private devolverFocoA: HTMLElement | null = null;

  protected readonly mensajeDeError = computed(() =>
    this.lista.error() ? traducirError(this.lista.error()) : '',
  );

  /** Las dos familias, en su orden, cada una con sus calibraciones. Una familia sin ninguna se dice. */
  protected readonly porFamilia = computed(() =>
    FAMILIAS.map((familia) => ({
      familia,
      calibraciones: (this.lista.data() ?? []).filter((c) => c.familia === familia.codigo),
    })),
  );

  /** Los nombres de las vigentes: las ventanas avisan antes de repetir uno. */
  protected readonly nombres = computed(() => (this.lista.data() ?? []).map((c) => c.nombre));

  /** El pie: cuántas calibraciones, y cuántos tipos de cuántos se calibran. */
  protected readonly pie = computed(() => {
    const lista = this.lista.data() ?? [];
    const calibrados = new Set(lista.flatMap((c) => (c.tipos ?? []).map((t) => t.id))).size;
    const total = this.conteos.data()?.tipos;
    const cuantas = `${lista.length} ${lista.length === 1 ? 'calibración' : 'calibraciones'}`;

    return total === undefined
      ? cuantas
      : `${cuantas} · ${calibrados} de ${total} tipos de equipo se calibran`;
  });

  constructor() {
    if (this.accion) {
      const accion = this.accion;

      accion.accion.set({
        etiqueta: 'Nueva calibración',
        enlace: null,
        pulsar: () => this.abrirNueva(),
      });
      inject(DestroyRef).onDestroy(() => accion.accion.set(null));
    }
  }

  /** «3 pesas» en una balanza, «1 patrón» en lo demás; «Sin patrones» en rojo, que es lo que falta. */
  protected patrones(calibracion: ResumenDeCalibracion): string {
    const cuantos = calibracion.patrones ?? 0;

    if (calibracion.familia === 'BALANZAS') {
      return `${cuantos} ${cuantos === 1 ? 'pesa' : 'pesas'}`;
    }

    return `${cuantos} ${cuantos === 1 ? 'patrón' : 'patrones'}`;
  }

  protected abrirNueva(): void {
    this.recordarFoco();
    this.creando.set(true);
  }

  protected cerrarNueva(): void {
    this.creando.set(false);
    this.devolverFoco();
  }

  protected abrirDuplicar(calibracion: ResumenDeCalibracion): void {
    this.recordarFoco();
    this.duplicando.set(calibracion);
  }

  protected cerrarDuplicar(): void {
    this.duplicando.set(null);
    this.devolverFoco();
  }

  /** Lo que tiene el foco al abrir una ventana, para devolvérselo al cerrarla. */
  private recordarFoco(): void {
    const activo = document.activeElement;

    this.devolverFocoA = activo instanceof HTMLElement && activo !== document.body ? activo : null;
  }

  private devolverFoco(): void {
    const destino = this.devolverFocoA?.isConnected ? this.devolverFocoA : null;

    this.devolverFocoA = null;
    destino?.focus();
  }
}

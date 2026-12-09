import { Injectable, signal } from '@angular/core';

/** El botón de alta de la pieza que se está viendo: su etiqueta y adónde lleva o qué hace. */
export interface AccionDeAlta {
  readonly etiqueta: string;
  readonly enlace: string | null;
  readonly pulsar: () => void;
}

/**
 * El botón «Nuevo…» de la pieza abierta, arriba a la derecha del Catálogo (2026-12-06, diseño aprobado por
 * el usuario), como «Registrar equipo» o «Nuevo cliente» en sus pantallas.
 *
 * <p>Lo pone la cabecera de cada pieza, que es la que sabe qué se da de alta y si quien mira puede, y lo
 * pinta el Catálogo. Lo provee el propio Catálogo: una pieza montada sola —en sus pruebas— no lo
 * encuentra y pinta el botón en su cabecera, como antes.
 */
@Injectable()
export class AccionDelCatalogo {
  readonly accion = signal<AccionDeAlta | null>(null);
}

import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/**
 * Los trazos de los iconos de botón, por su nombre (2026-12-18). Donde la aplicación ya tenía un dibujo
 * para la acción se reutiliza ese mismo: la X de cerrar, el más de las altas, la firma y la descarga de la
 * ficha de la orden, el candado de lo congelado en el reporte, la flecha de ir a algo y la salida de la
 * ventana del usuario. El disquete, la llave y las dos hojas se dibujaron para los pies de las ventanas.
 * Nunca un chulo: al usuario no le gusta en los botones.
 */
export const TRAZOS = {
  x: ['M6 6l12 12M18 6L6 18'],
  mas: ['M12 5v14M5 12h14'],
  // El lápiz de «Cambiar logo» en Administración › Empresa (2026-12-18): la firma sin su raya.
  lapiz: ['M4 20l1-5L16 4l4 4L9 19z'],
  disquete: ['M5 4h11l3 3v13H5zM8 4v5h7M8 20v-6h8v6'],
  firmar: ['M4 20l1-5L16 4l4 4L9 19z', 'M4 20h16'],
  candado: ['M5 11h14v10H5zM8 11V7a4 4 0 0 1 8 0v4'],
  flecha: ['M9 6l6 6-6 6'],
  copiar: ['M9 9h11v11H9zM15 9V4H4v11h5'],
  descargar: ['M12 4v11M7 11l5 5 5-5M5 20h14'],
  llave: ['M4 15a4 4 0 1 0 8 0a4 4 0 1 0-8 0', 'M10.8 12.2L20 3M17 6l2 2M14 9l2 2'],
  salir: ['M15 4h4v16h-4M10 8l-4 4 4 4M6 12h11'],
  // Los de Personas (2026-12-18, maquetas «Persona-B» y «Personas-Lista»): retirar a una persona, usar un
  // correo para su cuenta, volver al listado y abrir el menú de las altas. Editarla lleva el «lapiz» y
  // reactivarla, «repetir»: un nombre por dibujo, y el nombre dice la forma, no la acción.
  'retirar-persona': [
    'M5.5 7a4 4 0 1 0 8 0a4 4 0 1 0-8 0',
    'M3 21v-1a6 6 0 0 1 6-6h1a6 6 0 0 1 6 6v1M16 8h6',
  ],
  cuenta: ['M8 7a4 4 0 1 0 8 0a4 4 0 1 0-8 0', 'M4 21v-1a6 6 0 0 1 6-6h4a6 6 0 0 1 6 6v1'],
  volver: ['M19 12H5M11 6l-6 6 6 6'],
  desplegar: ['M6 9l6 6 6-6'],
  // Destapar y tapar la contraseña generada (2026-12-18, decisión del usuario).
  ojo: ['M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12z', 'M9 12a3 3 0 1 0 6 0a3 3 0 1 0-6 0'],
  'ojo-tachado': [
    'M2 12s3.5-7 10-7c2 0 3.7.6 5.1 1.5M22 12s-3.5 7-10 7c-2 0-3.7-.6-5.1-1.5',
    'M9.9 9.9a3 3 0 0 0 4.2 4.2',
    'M3 3l18 18',
  ],
  // Los de Administración › Importar datos (2026-12-18, cambio 7): cada acción con el suyo, y ninguno un
  // chulo. La lupa valida, la flecha que entra en la bandeja aplica, las dos flechas en círculo vuelven a
  // validar; la flecha que sale de la raya elige archivos, y la hoja con la esquina doblada es un archivo.
  lupa: ['M4 11a7 7 0 1 0 14 0a7 7 0 1 0-14 0', 'M20 20l-4-4'],
  bandeja: ['M12 3v11M8 10l4 4 4-4M4 15v5h16v-5'],
  repetir: ['M4 12a8 8 0 0 1 14-5.3L20 9M20 4v5h-5M20 12a8 8 0 0 1-14 5.3L4 15M4 20v-5h5'],
  subir: ['M12 16V5M7 9l5-5 5 5M5 20h14'],
  archivo: ['M6 3h8l4 4v14H6zM14 3v4h4'],
  // «Ir a Clientes» al terminar una carga: una flecha con asta, como en la maqueta; el galón «flecha»
  // es el de abrir algo de una lista.
  ir: ['M5 12h14M13 6l6 6-6 6'],
  // El de la ficha de una sede (2026-12-18, cambio 16): la flecha con asta que sale de una raya, «Pasar
  // equipos a otra área». No es «ir»: lleva la raya de donde salen. «Nueva área» usa el «desplegar» de
  // Personas —abierto, el mismo girado— y «Volver al cliente», su «volver»: un nombre por dibujo.
  pasar: ['M4 12h14M13 6l6 6-6 6M4 5v14'],
  // El de leer el certificado de un patrón (2026-12-19, maqueta «La ventana del patrón»): las cuatro
  // esquinas de un encuadre con una raya en medio, como un escáner. «Leer un certificado nuevo» y «Leer
  // certificado» lo llevan; subirlo sin leerlo lleva «subir».
  esquinas: ['M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4M7 12h10'],
  // «Alejar» en el visor de un certificado (2026-12-19): la raya del «mas» sin su asta. «Acercar» lleva el
  // «mas».
  menos: ['M5 12h14'],
} as const;

export type NombreDeIcono = keyof typeof TRAZOS;

/**
 * El icono de un botón: {@code <svg icono="disquete"></svg>} delante del texto. Es decorativo —oculto al
 * lector de pantalla, sin título—, de modo que el nombre del botón sigue siendo su texto; lo pone aquí y
 * no cada plantilla. Del tamaño y el trazo de los botones de la ficha de la orden, en el color del texto.
 *
 * <p>Lo usan los pies de las ventanas, los «Guardar» con disquete y las pantallas rediseñadas desde el
 * 2026-12-18 (Importar datos, por ejemplo): los iconos de las pantallas anteriores siguen escritos en su
 * plantilla.
 *
 * <p>El proyecto no compila las plantillas con {@code strictTemplates}, así que nada avisa de dos errores:
 * <ul>
 *   <li>un nombre mal escrito, {@code icono="disquet"}: lo caza la pieza, que lanza un error con el nombre
 *       en vez de pintar un cuadro vacío;
 *   <li>olvidar {@code Icono} en los {@code imports} del componente: el {@code <svg icono="…">} se queda
 *       como un SVG cualquiera, sin tamaño, sin trazos y sin {@code aria-hidden}, y la pieza no llega a
 *       existir para quejarse. Lo delata la prueba del pie, porque {@code esperarIconos} exige el
 *       {@code data-icono} que solo pone la pieza: toda ventana nueva con iconos necesita esa prueba.
 * </ul>
 */
@Component({
  selector: 'svg[icono]',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    width: '18',
    height: '18',
    viewBox: '0 0 24 24',
    fill: 'none',
    stroke: 'currentColor',
    'stroke-width': '2',
    'aria-hidden': 'true',
    focusable: 'false',
    '[attr.data-icono]': 'icono()',
  },
  template: `
    @for (trazo of trazos(); track $index) {
      <svg:path [attr.d]="trazo" />
    }
  `,
})
export class Icono {
  readonly icono = input.required<NombreDeIcono>();

  protected readonly trazos = computed(() => {
    const nombre = this.icono();

    if (!Object.hasOwn(TRAZOS, nombre)) {
      throw new Error(
        `No hay ningún icono «${nombre}». Los que hay: ${Object.keys(TRAZOS).join(', ')}.`,
      );
    }

    return TRAZOS[nombre];
  });
}

import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  Injector,
  signal,
  untracked,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { traducirError } from '../../core/errores/traducir';
import { tamanoDeArchivo } from '../../core/archivos';
import { InformeDeCarga, ProblemaDeCarga } from '../../core/api/tipos';
import { Icono } from '../../shared/icono/icono';
import { CargaApi } from './carga-api';

/** Cómo se llama en pantalla cada sección del resumen; la clave es la del formato. */
const SECCIONES: Readonly<Record<string, string>> = {
  marcas: 'Marcas',
  fabricantes: 'Fabricantes',
  protocolos: 'Protocolos',
  tiposEquipo: 'Tipos de equipo',
  modelos: 'Modelos',
  patrones: 'Patrones',
  personas: 'Personas',
  firmas: 'Firmas',
  clientes: 'Clientes',
  sedes: 'Sedes',
  areas: 'Áreas',
  equipos: 'Equipos',
  ordenes: 'Órdenes de trabajo',
  reportes: 'Reportes',
};

export function nombreDeSeccion(seccion: string | undefined): string {
  return (seccion && SECCIONES[seccion]) ?? seccion ?? '';
}

/** Los números de la pantalla, como se escriben aquí: «13.210», «8,4». */
const NUMERO = new Intl.NumberFormat('es-CO', { maximumFractionDigits: 1 });

export function numero(valor: number): string {
  return NUMERO.format(valor);
}

/**
 * En qué momento está la carga (2026-12-18, cambio 7): los mismos estados de antes —sin archivos, con
 * archivos, validando, con errores, válida, confirmando, aplicando, aplicada y rechazada al aplicar—, con
 * un nombre para que el panel «Estado de la carga» los pinte. Un fallo del servidor no es un momento: deja
 * la carga donde estaba y se avisa aparte.
 */
export type MomentoDeLaCarga =
  | 'sin-archivos'
  | 'con-archivos'
  | 'validando'
  | 'con-errores'
  | 'valida'
  | 'confirmando'
  | 'aplicando'
  | 'aplicada'
  | 'rechazada';

/** Cómo va cada uno de los tres pasos —elegir, validar, aplicar— en la barra de tramos. */
export type EstadoDeTramo = 'hecho' | 'en-curso' | 'error' | 'pendiente';

/** Los tres pasos de la carga, con el nombre que lleva cada uno en la cabecera y en la barra. */
export const PASOS = ['Elegir archivos', 'Validar', 'Aplicar'] as const;

/** En qué paso está cada momento; la carga aplicada ya no está en ninguno. */
const PASO: Readonly<Record<MomentoDeLaCarga, 1 | 2 | 3 | null>> = {
  'sin-archivos': 1,
  'con-archivos': 2,
  validando: 2,
  'con-errores': 2,
  valida: 3,
  confirmando: 3,
  aplicando: 3,
  aplicada: null,
  rechazada: 3,
};

/** Los tramos de la barra en un momento: los anteriores, hechos; el suyo, en curso o con errores. */
export function tramosDe(momento: MomentoDeLaCarga): EstadoDeTramo[] {
  const paso = PASO[momento];
  const conErrores = momento === 'con-errores' || momento === 'rechazada';

  return PASOS.map((_, indice) => {
    if (paso === null || indice < paso - 1) {
      return 'hecho';
    }
    if (indice === paso - 1) {
      return conErrores ? 'error' : 'en-curso';
    }

    return 'pendiente';
  });
}

const ESTADO_DE_TRAMO: Readonly<Record<EstadoDeTramo, string>> = {
  hecho: 'hecho',
  'en-curso': 'en curso',
  error: 'con errores',
  pendiente: 'pendiente',
};

/** Lo mismo que la barra dice con colores, en palabras, para el lector de pantalla. */
export function barraEnPalabras(tramos: readonly EstadoDeTramo[]): string {
  return `Avance de la carga: ${PASOS.map(
    (paso, indice) => `${paso.toLowerCase()}, ${ESTADO_DE_TRAMO[tramos[indice]]}`,
  ).join('; ')}.`;
}

/** Los problemas de un archivo, o de la carga entera si el archivo es nulo. */
export interface ProblemasDeUnArchivo {
  readonly archivo: string | undefined;
  readonly problemas: readonly ProblemaDeCarga[];
}

/**
 * Los problemas agrupados por archivo, en el orden en que aparece cada uno (2026-11-16): una carga entera
 * son decenas de archivos, y una lista plana mezcla los de un cliente con los de otro.
 */
export function porArchivo(
  problemas: readonly ProblemaDeCarga[] | undefined,
): ProblemasDeUnArchivo[] {
  const grupos = new Map<string | undefined, ProblemaDeCarga[]>();
  for (const problema of problemas ?? []) {
    const archivo = problema.archivo || undefined;
    grupos.set(archivo, [...(grupos.get(archivo) ?? []), problema]);
  }
  return [...grupos].map(([archivo, deEse]) => ({ archivo, problemas: deEse }));
}

/**
 * Importar datos de otro sistema (2026-11-08), solo para el SuperUsuario: los archivos del formato
 * {@code malphasos-carga/1} que publica {@code contracts/carga/}. Desde el 2026-11-16, lo normal es un
 * solo ZIP con todo, el que escribe el conversor; los JSON sueltos siguen valiendo, y cuántos caben lo
 * dice el servidor.
 *
 * <p><b>Validar no escribe nada, y aplicar exige haber validado esos mismos archivos sin errores.</b>
 * Elegir otros borra el informe, de modo que hay que volver a validar: el botón de aplicar responde a lo
 * que se ve en el informe. El servidor vuelve a validar al aplicar, de modo que esto no protege nada: evita
 * aplicar a ciegas.
 *
 * <p>Aplicar es todo o nada y pide confirmación en la propia pantalla, como el retiro de un cliente.
 *
 * <p>Desde el 2026-12-18 (cambio 7 de la revisión antes de producción, maquetas «Importar»,
 * «Importar-Estados» e «Importar-Movil») la pantalla lleva en la cabecera los tres pasos, y a la derecha,
 * en tinta, el panel «Estado de la carga»: el veredicto, una barra de tres tramos con una frase de lo que
 * sigue y el botón que toca, cada uno con su icono. Al terminar ofrece ir a Clientes o importar otra carga.
 * Solo cambia cómo se ve: lo que hace cada botón, las peticiones y los textos de aviso son los de antes.
 */
@Component({
  selector: 'app-importar-datos',
  imports: [RouterLink, Icono],
  templateUrl: './importar-datos.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ImportarDatos {
  private readonly api = inject(CargaApi);
  private readonly anfitrion: ElementRef<HTMLElement> = inject(ElementRef);
  private readonly inyector = inject(Injector);

  /**
   * Adónde va el foco cuando un botón del panel se reemplaza por otro (revisión de código, 2026-12-18): el
   * pulsado desaparece y el foco caía al principio de la página (WCAG 2.4.3). Va al botón principal del
   * momento nuevo —o, al importar otra carga, al selector de archivos— en cuanto la carga deja de
   * validar o aplicar: mientras tanto el botón está apagado y no puede tenerlo.
   */
  private readonly focoPedido = signal<'principal' | 'archivos' | null>(null);

  protected readonly validacion = this.api.validar();
  protected readonly aplicacion = this.api.aplicar();

  protected readonly archivos = signal<readonly File[]>([]);
  protected readonly confirmando = signal(false);

  /** El último informe que hay que leer: el de aplicar si se aplicó, y si no el de validar. */
  protected readonly informe = computed<InformeDeCarga | undefined>(
    () => this.aplicacion.data() ?? this.validacion.data(),
  );
  protected readonly aplicada = computed(() => this.aplicacion.data()?.valida === true);
  protected readonly rechazada = computed(() => this.aplicacion.data()?.valida === false);

  protected readonly puedeValidar = computed(
    () =>
      this.archivos().length > 0 && !this.validacion.isPending() && !this.aplicacion.isPending(),
  );
  protected readonly puedeAplicar = computed(
    () =>
      this.validacion.data()?.valida === true &&
      !this.aplicacion.data() &&
      !this.aplicacion.isPending(),
  );

  protected readonly erroresPorArchivo = computed(() => porArchivo(this.informe()?.errores));
  protected readonly avisosPorArchivo = computed(() => porArchivo(this.informe()?.avisos));

  protected readonly hayError = computed(
    () => this.validacion.isError() || this.aplicacion.isError(),
  );
  protected readonly mensajeDeError = computed(() =>
    traducirError(this.validacion.error() ?? this.aplicacion.error()),
  );

  protected readonly nombreDeSeccion = nombreDeSeccion;
  protected readonly numero = numero;
  protected readonly tamanoDeArchivo = tamanoDeArchivo;
  protected readonly pasos = PASOS;

  /** El momento de la carga, del que sale todo lo que pinta el panel y la cabecera. */
  protected readonly momento = computed<MomentoDeLaCarga>(() => {
    if (this.aplicacion.isPending()) {
      return 'aplicando';
    }
    if (this.aplicada()) {
      return 'aplicada';
    }
    if (this.rechazada()) {
      return 'rechazada';
    }
    if (this.validacion.isPending()) {
      return 'validando';
    }
    const validada = this.validacion.data();
    if (validada) {
      if (!validada.valida) {
        return 'con-errores';
      }

      return this.confirmando() ? 'confirmando' : 'valida';
    }

    return this.archivos().length ? 'con-archivos' : 'sin-archivos';
  });

  /** El paso en curso, del 1 al 3, o nulo cuando ya se aplicó: la cabecera lo marca en rojo. */
  protected readonly pasoEnCurso = computed(() => PASO[this.momento()]);
  protected readonly tramos = computed(() => tramosDe(this.momento()));
  protected readonly barraEnPalabras = computed(() => barraEnPalabras(this.tramos()));

  /** Los cuatro recuadros del informe: cuántos registros entran, cuántos ya estaban, avisos y errores. */
  protected readonly totales = computed(() => {
    const informe = this.informe();
    const resumen = informe?.resumen ?? [];
    const suma = (de: (fila: (typeof resumen)[number]) => number | undefined) =>
      resumen.length ? resumen.reduce((total, fila) => total + (de(fila) ?? 0), 0) : null;

    return {
      nuevos: suma((fila) => fila.nuevos),
      existentes: suma((fila) => fila.existentes),
      avisos: informe?.avisos?.length ?? 0,
      errores: informe?.errores?.length ?? 0,
    };
  });

  /**
   * Los errores, en palabras: «Hay 2 errores.». Si el servidor dice que no vale sin listar ninguno, no
   * se inventa un «Hay 0 errores.»: se dice lo que sí es cierto.
   */
  protected readonly hayErrores = computed(() => {
    const cuantos = this.totales().errores;
    if (cuantos === 0) {
      return 'No se puede aplicar.';
    }

    return `Hay ${numero(cuantos)} ${cuantos === 1 ? 'error' : 'errores'}.`;
  });

  /** Lo que entra, en palabras: «13.210 registros nuevos». */
  protected readonly registrosNuevos = computed(() => {
    const cuantos = this.totales().nuevos ?? 0;

    return `${numero(cuantos)} ${cuantos === 1 ? 'registro nuevo' : 'registros nuevos'}`;
  });

  /**
   * La frase entera, con el verbo concordando con la cuenta: «Entra 1 registro nuevo.» al confirmar,
   * «Entraron 13.210 registros nuevos.» ya aplicada. El número gramatical lo decide aquí una sola
   * fuente, no la plantilla.
   */
  protected readonly entranRegistrosNuevos = computed(() => {
    const uno = (this.totales().nuevos ?? 0) === 1;
    const verbo = this.aplicada() ? (uno ? 'Entró' : 'Entraron') : uno ? 'Entra' : 'Entran';

    return `${verbo} ${this.registrosNuevos()}.`;
  });

  constructor() {
    this.enfocarCuandoToque();
  }

  /**
   * Lo elegido se suma a lo que ya había (2026-11-08): el catálogo y el par de cada cliente viven en
   * carpetas distintas, y el diálogo del navegador elige de una sola. El mismo archivo dos veces no se
   * repite. El campo se vacía después, para que volver a elegir el que se acaba de quitar dispare otra vez.
   */
  protected elegir(evento: Event): void {
    const campo = evento.target as HTMLInputElement;
    const nuevos = [...(campo.files ?? [])].filter(
      (archivo) => !this.archivos().some((ya) => mismoArchivo(ya, archivo)),
    );
    campo.value = '';
    if (nuevos.length) {
      this.cambiarArchivos([...this.archivos(), ...nuevos]);
    }
  }

  protected quitar(indice: number): void {
    this.cambiarArchivos(this.archivos().filter((_, i) => i !== indice));
  }

  /** Otros archivos son otra carga: el informe de antes ya no dice nada de ella. */
  private cambiarArchivos(archivos: readonly File[]): void {
    this.archivos.set(archivos);
    this.confirmando.set(false);
    this.validacion.reset();
    this.aplicacion.reset();
  }

  protected validar(): void {
    const archivos = this.archivos();
    this.confirmando.set(false);
    this.aplicacion.reset();
    this.validacion.mutate(archivos, { onSettled: () => this.focoPedido.set('principal') });
  }

  protected pedirConfirmacion(): void {
    this.confirmando.set(true);
    this.focoPedido.set('principal');
  }

  protected cancelarConfirmacion(): void {
    this.confirmando.set(false);
    this.focoPedido.set('principal');
  }

  protected aplicar(): void {
    // El botón ya está apagado cuando no toca; esto es la defensa por si alguien lo llama igual.
    if (!this.puedeAplicar()) {
      return;
    }
    this.confirmando.set(false);
    this.aplicacion.mutate(this.archivos(), {
      onSettled: () => this.focoPedido.set('principal'),
    });
  }

  /** Al terminar, otra carga desde cero: sin archivos y sin el informe de la anterior. */
  protected importarOtra(): void {
    this.cambiarArchivos([]);
    this.focoPedido.set('archivos');
  }

  /** El pedido de foco se cumple cuando el panel ya pinta el momento nuevo, no antes. */
  private enfocarCuandoToque(): void {
    effect(() => {
      const pedido = this.focoPedido();
      const momento = this.momento();
      if (!pedido || momento === 'validando' || momento === 'aplicando') {
        return;
      }
      untracked(() => this.focoPedido.set(null));
      afterNextRender(
        () => {
          const raiz = this.anfitrion.nativeElement;
          const destino =
            pedido === 'archivos'
              ? raiz.querySelector<HTMLElement>('#importar-archivo')
              : raiz.querySelector<HTMLElement>(
                  '[data-acciones] .boton-fuerte:not(:disabled):not([aria-disabled="true"])',
                );
          destino?.focus();
        },
        { injector: this.inyector },
      );
    });
  }
}

/** El navegador no da la ruta: el mismo archivo es el mismo nombre, tamaño y fecha de modificación. */
function mismoArchivo(a: File, b: File): boolean {
  return a.name === b.name && a.size === b.size && a.lastModified === b.lastModified;
}

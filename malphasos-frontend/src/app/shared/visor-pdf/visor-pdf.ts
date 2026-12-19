import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  InjectionToken,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { Icono } from '../icono/icono';

/**
 * Si el navegador muestra un PDF dentro de la página. En un ordenador sí, con su barra para acercar e
 * imprimir. En un teléfono no (2026-11-28, visto por el usuario): Chrome en Android pinta el nombre del
 * archivo y un botón «Abrir» que no abre nada, porque el PDF es una dirección `blob:` que solo vive en esta
 * página; y Safari en el iPhone enseña la primera hoja. Se decide por lo que el navegador declara y por el
 * puntero: uno táctil sin ratón es un teléfono o una tableta. Si no declara nada se confía en él, que es lo
 * que se hacía hasta hoy.
 */
export const VER_PDF_EN_EL_NAVEGADOR = new InjectionToken<boolean>('VER_PDF_EN_EL_NAVEGADOR', {
  providedIn: 'root',
  factory: () => {
    if (typeof navigator === 'undefined') {
      return true;
    }
    if (navigator.pdfViewerEnabled === false) {
      return false;
    }
    const tactil =
      typeof matchMedia === 'function' && matchMedia('(pointer: coarse) and (hover: none)').matches;

    return !tactil;
  },
});

/**
 * Dibuja cada hoja de un PDF en un lienzo dentro de {@code contenedor}, al ancho del contenedor, y dice
 * cuántas hojas tiene. Es pdf.js, la librería del visor de Firefox, que se descarga solo la primera vez que
 * se usa: en un ordenador no se descarga nunca. Con {@code escala} —solo el visor con acercar y alejar—,
 * cada hoja va al ancho útil del contenedor por esa escala, dibujada a esa escala para que se lea nítida, y
 * más ancha que el contenedor si hace falta.
 */
export type DibujarPdf = (
  direccion: string,
  contenedor: HTMLElement,
  escala?: number,
) => Promise<number>;

/** Los niveles de acercar y alejar: del ancho del contenedor al doble. */
export const NIVELES_DE_ZOOM = [1, 1.25, 1.5, 2] as const;

export const DIBUJAR_PDF = new InjectionToken<DibujarPdf>('DIBUJAR_PDF', {
  providedIn: 'root',
  factory: () => dibujarConPdfJs,
});

/**
 * Sin el visor de pdf.js (pdf_viewer) ni su caja de scripts: solo el documento y el lienzo de cada hoja. Así
 * pdf.js no ejecuta el JavaScript que traiga un PDF —eso lo haría el visor con enableScripting y su sandbox,
 * que aquí no se cargan—, y por eso los certificados de terceros se dibujan siempre por aquí.
 */
async function dibujarConPdfJs(
  direccion: string,
  contenedor: HTMLElement,
  escala?: number,
): Promise<number> {
  const pdfjs = await import('pdfjs-dist');
  // Copiado de node_modules a /pdfjs por angular.json: se sirve del mismo origen.
  pdfjs.GlobalWorkerOptions.workerSrc = '/pdfjs/pdf.worker.min.mjs';
  const carga = pdfjs.getDocument({ url: direccion });
  const documento = await carga.promise;
  try {
    contenedor.replaceChildren();
    // Nítido en una pantalla densa sin pasarse de memoria: un teléfono tiene 3 píxeles por punto.
    const densidad = Math.min(window.devicePixelRatio || 1, 2);
    // Sin escala, como siempre: al ancho del contenedor y estirada por CSS. Con escala, al ancho útil —sin
    // el relleno, para que al 100 % no sobresalga— por la escala, y con ese ancho fijo. Los píxeles por
    // punto no pasan de 3: treinta hojas al 200 % en una pantalla densa se comerían la memoria.
    const ancho =
      escala === undefined ? contenedor.clientWidth || 360 : anchoUtil(contenedor) * escala;
    const pixeles = escala === undefined ? densidad : Math.min(densidad * escala, 3) / escala;
    for (let numero = 1; numero <= documento.numPages; numero++) {
      const hoja = await documento.getPage(numero);
      const original = hoja.getViewport({ scale: 1 });
      const vista = hoja.getViewport({ scale: (ancho / original.width) * pixeles });
      const lienzo = document.createElement('canvas');
      lienzo.width = Math.floor(vista.width);
      lienzo.height = Math.floor(vista.height);
      if (escala === undefined) {
        lienzo.className = 'block w-full bg-white shadow-sm';
      } else {
        lienzo.className = 'block max-w-none shrink-0 bg-white shadow-sm';
        lienzo.style.width = `${Math.floor(ancho)}px`;
      }
      lienzo.setAttribute('role', 'img');
      lienzo.setAttribute('aria-label', `Hoja ${numero} de ${documento.numPages}`);
      // Para ir a una hoja con {@link VisorPdf.irAHoja}.
      lienzo.dataset['hoja'] = String(numero);
      contenedor.append(lienzo);
      await hoja.render({ canvas: lienzo, viewport: vista }).promise;
    }

    return documento.numPages;
  } finally {
    await carga.destroy();
  }
}

/** El ancho de dentro de un contenedor, sin su relleno. */
function anchoUtil(contenedor: HTMLElement): number {
  const estilo = getComputedStyle(contenedor);
  const relleno = parseFloat(estilo.paddingLeft || '0') + parseFloat(estilo.paddingRight || '0');

  return Math.max((contenedor.clientWidth || 360) - relleno, 120);
}

/**
 * Un PDF a la vista, el de la hoja de vida o el del informe. En un ordenador, el visor del navegador; en
 * un teléfono, las hojas dibujadas una debajo de otra. Recibe la dirección local que la pantalla ya creó
 * para exportarlo, y no la libera: es de la pantalla.
 */
@Component({
  selector: 'app-visor-pdf',
  imports: [Icono],
  template: `
    @if (dibujarSiempre()) {
      <!--
        El de un certificado (2026-12-19): siempre dibujado, con acercar y alejar. Las hojas se desplazan en
        su propio contenedor, en las dos direcciones, y la ventana nunca de lado.
      -->
      <div class="flex h-full min-h-0 flex-col">
        <div
          class="flex shrink-0 items-center justify-end gap-0.5 bg-ink px-1 text-paper"
          data-zoom
        >
          <button
            class="flex size-tactil items-center justify-center hover:bg-neutral-800 aria-disabled:cursor-not-allowed aria-disabled:text-neutral-500 aria-disabled:hover:bg-transparent"
            type="button"
            aria-label="Alejar"
            [attr.aria-disabled]="nivel() === 0 || null"
            data-alejar
            (click)="cambiarZoom(-1)"
          >
            <svg icono="menos"></svg>
          </button>
          <span
            class="min-w-[3.5rem] text-center text-sm font-bold tabular-nums"
            aria-live="polite"
            data-nivel
            >{{ porcentaje() }}</span
          >
          <button
            class="flex size-tactil items-center justify-center hover:bg-neutral-800 aria-disabled:cursor-not-allowed aria-disabled:text-neutral-500 aria-disabled:hover:bg-transparent"
            type="button"
            aria-label="Acercar"
            [attr.aria-disabled]="nivel() === niveles.length - 1 || null"
            data-acercar
            (click)="cambiarZoom(1)"
          >
            <svg icono="mas"></svg>
          </button>
        </div>
        @if (estado() === 'dibujando') {
          <p class="shrink-0 px-2 py-1 text-paper" role="status">Mostrando el PDF…</p>
        } @else if (estado() === 'fallo') {
          <div
            class="m-1 shrink-0 border-l-2 border-accent-700 bg-accent-100 p-2 text-ink"
            role="alert"
          >
            <p class="font-semibold">No se pudo mostrar el PDF aquí. {{ siFalla() }}</p>
          </div>
        }
        <div
          #hojas
          class="relative flex min-h-0 flex-1 flex-col items-start gap-2 overflow-auto bg-neutral-700 p-1"
          role="document"
          [attr.aria-label]="titulo()"
          tabindex="0"
          data-visor-hojas
        ></div>
      </div>
    } @else if (enNavegador()) {
      <iframe
        class="block w-full bg-white"
        [class]="enVentana() ? 'h-full' : 'mt-3 h-[80vh] border border-neutral-300'"
        [title]="titulo()"
        data-visor
        [src]="segura()"
      ></iframe>
    } @else {
      @if (estado() === 'dibujando') {
        <p class="mt-3 text-neutral-700" role="status">Mostrando el PDF…</p>
      } @else if (estado() === 'fallo') {
        <div class="mt-3 border-l-2 border-accent-700 bg-accent-100 p-2" role="alert">
          <p class="font-semibold">No se pudo mostrar el PDF aquí. {{ siFalla() }}</p>
        </div>
      }
      <div
        #hojas
        class="flex flex-col gap-2 p-1"
        [class]="enVentana() ? 'bg-neutral-700' : 'mt-3 border border-neutral-300 bg-neutral-200'"
        role="document"
        [attr.aria-label]="titulo()"
        data-visor-hojas
      ></div>
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VisorPdf {
  readonly direccion = input.required<string>();
  readonly titulo = input.required<string>();
  /**
   * Dentro de una ventana (2026-12-05): el visor la llena, sin el margen ni el borde de cuando va suelto en
   * una página, y las hojas sobre gris oscuro, como en un visor de documentos.
   */
  readonly enVentana = input(false);
  /**
   * La hoja a la que llevar el visor (2026-12-19, «Ver en el PDF» al revisar lo leído de un certificado).
   * Apagada por defecto: las demás pantallas no la ponen y quedan idénticas. Es un objeto y no un número
   * para que pedir otra vez la misma hoja, tras desplazarse, vuelva a llevar a ella en un teléfono. En el
   * visor del navegador va como {@code #page=} en la dirección, que es lo que entienden los de Chrome y
   * Firefox.
   */
  readonly irAHoja = input<{ readonly numero: number } | null>(null);
  /**
   * Dibujarlo siempre con pdf.js, también en un ordenador (2026-12-19, hallazgo de QA). El visor del
   * navegador ejecuta el JavaScript que traiga el PDF, y en un iframe del mismo origen sin sandbox: vale para
   * lo que genera el servidor —la hoja de vida, el informe—, no para un certificado que manda un
   * laboratorio. Apagado por defecto: las demás pantallas siguen con el visor del navegador.
   */
  readonly dibujarSiempre = input(false);
  /** Los niveles de acercar y alejar, con {@link dibujarSiempre}: el índice en {@link NIVELES_DE_ZOOM}. */
  protected readonly niveles = NIVELES_DE_ZOOM;
  protected readonly nivel = signal(0);
  protected readonly porcentaje = computed(
    () => `${Math.round(NIVELES_DE_ZOOM[this.nivel()] * 100)} %`,
  );

  /** Qué hacer si no se puede dibujar: cada pantalla nombra su botón. */
  readonly siFalla = input('Use «Exportar PDF» para abrirlo.');

  private readonly navegadorPuede = inject(VER_PDF_EN_EL_NAVEGADOR);
  protected readonly enNavegador = computed(() => this.navegadorPuede && !this.dibujarSiempre());
  private readonly dibujar = inject(DIBUJAR_PDF);
  private readonly sanitizer = inject(DomSanitizer);
  private readonly hojas = viewChild<ElementRef<HTMLElement>>('hojas');

  protected readonly estado = signal<'dibujando' | 'listo' | 'fallo'>('dibujando');

  /** Una dirección blob: creada por la pantalla, no un dato del servidor: es lo único que se marca seguro. */
  protected readonly segura = computed<SafeResourceUrl>(() => {
    const hoja = this.irAHoja();

    return this.sanitizer.bypassSecurityTrustResourceUrl(
      hoja ? `${this.direccion()}#page=${hoja.numero}` : this.direccion(),
    );
  });

  /** Cada dibujo lleva su turno: si llega otro PDF mientras se dibuja uno, el viejo no pinta encima. */
  private turno = 0;
  /** El PDF ya dibujado: si se vuelve a dibujar el mismo es por el zoom, y la hoja a la vista se conserva. */
  private dibujado: string | null = null;
  /** La última hoja pedida que ya se trajo a la vista: volver a dibujar no vuelve a llevar a ella. */
  private hojaLlevada: { readonly numero: number } | null = null;

  constructor() {
    effect(() => {
      const contenedor = this.hojas()?.nativeElement;
      const direccion = this.direccion();
      const conZoom = this.dibujarSiempre();
      const escala = NIVELES_DE_ZOOM[this.nivel()];
      if (this.enNavegador() || !contenedor) {
        return;
      }
      const mio = ++this.turno;
      // Al acercar o alejar el mismo PDF, la hoja que se estaba mirando sigue a la vista.
      const aConservar =
        conZoom && this.dibujado === direccion ? this.hojaALaVista(contenedor) : null;
      if (this.dibujado !== direccion) {
        this.hojaLlevada = null;
      }
      this.estado.set('dibujando');
      const dibujo = conZoom
        ? this.dibujar(direccion, contenedor, escala)
        : this.dibujar(direccion, contenedor);
      dibujo.then(
        () => {
          if (mio !== this.turno) {
            return;
          }
          this.dibujado = direccion;
          this.estado.set('listo');
          if (aConservar) {
            this.llevarA(contenedor, aConservar);
          }
        },
        () => mio === this.turno && this.estado.set('fallo'),
      );
    });

    // La hoja pedida se trae a la vista cuando ya está dibujada; una vez por pedido.
    effect(() => {
      const hoja = this.irAHoja();
      const contenedor = this.hojas()?.nativeElement;
      if (!hoja || !contenedor || this.enNavegador() || this.estado() !== 'listo') {
        return;
      }
      if (hoja !== this.hojaLlevada) {
        this.hojaLlevada = hoja;
        this.llevarA(contenedor, hoja.numero);
      }
    });
  }

  /** Acercar o alejar un nivel; en los extremos no hace nada, y el botón lo dice con aria-disabled. */
  protected cambiarZoom(paso: 1 | -1): void {
    const siguiente = this.nivel() + paso;
    if (siguiente >= 0 && siguiente < NIVELES_DE_ZOOM.length) {
      this.nivel.set(siguiente);
    }
  }

  /** La primera hoja que asoma en lo que se ve del contenedor. */
  private hojaALaVista(contenedor: HTMLElement): number | null {
    const arriba = contenedor.scrollTop;
    const hojas = [...contenedor.querySelectorAll<HTMLElement>('[data-hoja]')];
    const visible = hojas.find((hoja) => hoja.offsetTop + hoja.offsetHeight > arriba) ?? hojas[0];

    return visible ? Number(visible.dataset['hoja']) : null;
  }

  private llevarA(contenedor: HTMLElement, numero: number): void {
    contenedor
      .querySelector<HTMLElement>(`[data-hoja="${numero}"]`)
      ?.scrollIntoView?.({ block: 'start' });
  }
}

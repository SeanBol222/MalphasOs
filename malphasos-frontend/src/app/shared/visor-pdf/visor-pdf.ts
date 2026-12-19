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
 * se usa: en un ordenador no se descarga nunca.
 */
export type DibujarPdf = (direccion: string, contenedor: HTMLElement) => Promise<number>;

export const DIBUJAR_PDF = new InjectionToken<DibujarPdf>('DIBUJAR_PDF', {
  providedIn: 'root',
  factory: () => dibujarConPdfJs,
});

/**
 * Sin el visor de pdf.js (pdf_viewer) ni su caja de scripts: solo el documento y el lienzo de cada hoja. Así
 * pdf.js no ejecuta el JavaScript que traiga un PDF —eso lo haría el visor con enableScripting y su sandbox,
 * que aquí no se cargan—, y por eso los certificados de terceros se dibujan siempre por aquí.
 */
async function dibujarConPdfJs(direccion: string, contenedor: HTMLElement): Promise<number> {
  const pdfjs = await import('pdfjs-dist');
  // Copiado de node_modules a /pdfjs por angular.json: se sirve del mismo origen.
  pdfjs.GlobalWorkerOptions.workerSrc = '/pdfjs/pdf.worker.min.mjs';
  const carga = pdfjs.getDocument({ url: direccion });
  const documento = await carga.promise;
  try {
    contenedor.replaceChildren();
    // Nítido en una pantalla densa sin pasarse de memoria: un teléfono tiene 3 píxeles por punto.
    const densidad = Math.min(window.devicePixelRatio || 1, 2);
    const ancho = contenedor.clientWidth || 360;
    for (let numero = 1; numero <= documento.numPages; numero++) {
      const hoja = await documento.getPage(numero);
      const original = hoja.getViewport({ scale: 1 });
      const vista = hoja.getViewport({ scale: (ancho / original.width) * densidad });
      const lienzo = document.createElement('canvas');
      lienzo.width = Math.floor(vista.width);
      lienzo.height = Math.floor(vista.height);
      lienzo.className = 'block w-full bg-white shadow-sm';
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

/**
 * Un PDF a la vista, el de la hoja de vida o el del informe. En un ordenador, el visor del navegador; en
 * un teléfono, las hojas dibujadas una debajo de otra. Recibe la dirección local que la pantalla ya creó
 * para exportarlo, y no la libera: es de la pantalla.
 */
@Component({
  selector: 'app-visor-pdf',
  template: `
    @if (enNavegador()) {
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

  constructor() {
    effect(() => {
      const contenedor = this.hojas()?.nativeElement;
      const direccion = this.direccion();
      if (this.enNavegador() || !contenedor) {
        return;
      }
      const mio = ++this.turno;
      this.estado.set('dibujando');
      this.dibujar(direccion, contenedor).then(
        () => mio === this.turno && this.estado.set('listo'),
        () => mio === this.turno && this.estado.set('fallo'),
      );
    });

    // En un teléfono, la hoja pedida se trae a la vista cuando ya está dibujada.
    effect(() => {
      const hoja = this.irAHoja();
      if (!hoja || this.enNavegador() || this.estado() !== 'listo') {
        return;
      }
      this.hojas()
        ?.nativeElement.querySelector<HTMLElement>(`[data-hoja="${hoja.numero}"]`)
        ?.scrollIntoView?.({ block: 'start' });
    });
  }
}

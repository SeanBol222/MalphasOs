import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { Sesion } from '../../../core/auth/sesion';
import { traducirError } from '../../../core/errores/traducir';
import { EncuadreDeFoto } from '../../../shared/foto/encuadre-de-foto';
import { REDUCIR_FOTO } from '../../../shared/foto/reducir-foto';
import { EquipoApi } from '../equipo-api';

/**
 * La foto del equipo (V58, 2026-11-08), en la columna de la ficha de la hoja de vida desde el 2026-12-05.
 *
 * <p>La pone quien tiene {@code equipment.write} —el ingeniero, en campo, con la cámara del teléfono—,
 * eligiéndola, soltándola o pegándola. Antes de subirla se encuadra en un recuadro cuadrado —se mueve y se
 * acerca—, el navegador la deja en PNG de 400 px, y la hoja de vida se recarga sola con ella. Quien solo lee
 * la ve, sin botones.
 *
 * <p><b>Mientras se arrastra una foto encima</b>, el bloque entero se aclara y dice «Suelte la foto aquí»
 * (2026-12-05, pedido por el usuario): se suelta en cualquier parte del bloque, no solo en el recuadro, que
 * es un blanco más fácil de acertar.
 */
@Component({
  selector: 'app-foto-del-equipo',
  imports: [EncuadreDeFoto],
  template: `
    <section
      class="border-t border-neutral-800 pt-2.5 max-md:contents"
      aria-labelledby="hv-foto"
      data-foto
      (dragover)="arrastrarEncima($event)"
      (dragleave)="salir($event)"
      (drop)="soltar($event)"
    >
      <!-- En un teléfono la foto va junto al estado y se elige desde la fila de la ficha (2026-12-05). -->
      <h3
        id="hv-foto"
        class="text-xs font-bold tracking-[0.14em] text-accent-400 uppercase max-md:sr-only"
      >
        Foto del equipo
      </h3>

      @if (encima()) {
        <div
          class="mt-1.5 flex min-h-[132px] flex-col items-center justify-center gap-0.5 border-2 border-paper bg-neutral-700 p-1.5 text-center text-white"
          role="status"
          data-soltar
        >
          <svg
            width="28"
            height="28"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            stroke-width="2"
            aria-hidden="true"
          >
            <path d="M12 4v11M7 10l5 5 5-5M5 20h14" />
          </svg>
          <span class="text-lg font-extrabold">Suelte la foto aquí</span>
          <span class="text-sm">Se encuadra antes de guardarla</span>
        </div>
      } @else {
        <div class="mt-1.5 flex items-center gap-2 max-md:hidden">
          @if (foto(); as imagen) {
            <img
              class="h-[112px] w-[112px] flex-none border border-neutral-700 object-cover"
              [src]="imagen"
              alt="Foto del equipo"
            />
          } @else {
            <div
              class="flex h-[112px] w-[112px] flex-none items-center justify-center border-2 border-dashed border-neutral-600 text-sm text-neutral-400"
              data-sin-foto
            >
              Sin foto
            </div>
          }
          <p class="text-sm text-neutral-300">
            @if (puedeCambiarFoto()) {
              Elíjala, arrástrela hasta aquí o péguela con Ctrl+V. Sale en la hoja de vida impresa.
            } @else {
              La que sale en la hoja de vida impresa.
            }
          </p>
        </div>
      }

      @if (puedeCambiarFoto()) {
        <!--
          El selector va fuera de la fila: en un teléfono la fila se oculta si no hay «Quitar», y el
          botón «Foto» de la ficha lo abre por su etiqueta. Uno oculto no lo abriría en todos los
          navegadores; uno sr-only sí.
        -->
        <input
          id="hv-foto-archivo"
          class="sr-only"
          type="file"
          accept="image/*"
          capture="environment"
          [disabled]="ocupado()"
          (change)="elegirFoto($event)"
        />
        <div class="mt-1.5 flex flex-wrap items-center gap-1.5 max-md:not-has-[button]:hidden">
          <label
            class="flex min-h-tactil flex-1 cursor-pointer items-center justify-center gap-1 border border-paper px-1.5 font-semibold max-md:hidden has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-accent"
            for="hv-foto-archivo"
          >
            <svg
              width="18"
              height="18"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              stroke-width="2"
              aria-hidden="true"
            >
              <path d="M4 7h3l2-3h6l2 3h3v13H4z" />
              <circle cx="12" cy="13" r="4" />
            </svg>
            {{ foto() ? 'Cambiar foto' : 'Agregar foto' }}
          </label>
          @if (foto()) {
            <button
              class="min-h-tactil px-1 underline"
              type="button"
              [disabled]="ocupado()"
              (click)="quitarFoto()"
            >
              Quitar
            </button>
          }
        </div>
        @if (ocupado()) {
          <p class="mt-1 text-neutral-300" role="status">
            {{ reduciendo() ? 'Reduciendo la foto…' : 'Guardando…' }}
          </p>
        }
        @if (errorDeFoto(); as mensaje) {
          <p class="mt-1 border-l-2 border-accent bg-brand-black p-1.5" role="alert">
            {{ mensaje }}
          </p>
        }
      }
    </section>

    @if (porEncuadrar(); as archivo) {
      <app-encuadre-de-foto
        [archivo]="archivo"
        (listo)="encuadrada($event)"
        (cancelado)="porEncuadrar.set(null)"
        (fallo)="noSeLeyo()"
      />
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
  // Pegar vale en toda la pantalla: no hay otro sitio donde pegar en ella.
  host: { '(window:paste)': 'pegar($event)', class: 'max-md:contents' },
})
export class FotoDelEquipo {
  readonly id = input.required<string>();
  /** La foto como {@code data:} URI, o nula: viene en la hoja de vida. */
  readonly foto = input<string | null | undefined>(null);

  private readonly api = inject(EquipoApi);
  private readonly reducir = inject(REDUCIR_FOTO);
  private readonly sesion = inject(Sesion);

  protected readonly puedeCambiarFoto = computed(() => this.sesion.puede('equipment.write'));
  private readonly puesta = this.api.ponerFoto();
  private readonly quitada = this.api.quitarFoto();
  protected readonly reduciendo = signal(false);
  /** Lo que se dice cuando lo elegido no se puede usar: no es una imagen, o no se pudo leer. */
  private readonly aviso = signal<string | null>(null);
  /** Si se está arrastrando algo encima del bloque. */
  protected readonly encima = signal(false);
  /** La foto elegida, mientras se encuadra: todavía no se ha subido nada. */
  protected readonly porEncuadrar = signal<File | null>(null);
  protected readonly ocupado = computed(
    () =>
      !!this.porEncuadrar() ||
      this.reduciendo() ||
      this.puesta.isPending() ||
      this.quitada.isPending(),
  );
  protected readonly errorDeFoto = computed(() => {
    const aviso = this.aviso();
    if (aviso) {
      return aviso;
    }
    const fallo = this.puesta.error() ?? this.quitada.error();
    return fallo ? traducirError(fallo) : null;
  });

  protected elegirFoto(evento: Event): void {
    const campo = evento.target as HTMLInputElement;
    const archivo = campo.files?.[0];
    // vacío, para que elegir otra vez la misma foto dispare de nuevo
    campo.value = '';
    if (archivo) {
      this.subir(archivo);
    }
  }

  /** Sin esto el navegador abre el archivo soltado en lugar de dejarlo aquí. */
  protected arrastrarEncima(evento: DragEvent): void {
    if (!this.puedeCambiarFoto()) {
      return;
    }
    evento.preventDefault();
    this.encima.set(true);
  }

  /** Salir hacia un hijo del bloque no es salir del bloque: el aviso no parpadea al cruzarlo. */
  protected salir(evento: DragEvent): void {
    const bloque = evento.currentTarget as HTMLElement | null;
    const hacia = evento.relatedTarget as Node | null;
    if (bloque && hacia && bloque.contains(hacia)) {
      return;
    }
    this.encima.set(false);
  }

  protected soltar(evento: DragEvent): void {
    if (!this.puedeCambiarFoto()) {
      return;
    }
    evento.preventDefault();
    this.encima.set(false);
    const archivo = evento.dataTransfer?.files?.[0];
    if (archivo && !this.ocupado()) {
      this.subir(archivo);
    }
  }

  /**
   * Ctrl+V con una imagen en el portapapeles —una captura, una foto copiada— la pone como foto. Un pegado
   * sin imagen no se toca: sigue su camino.
   */
  protected pegar(evento: ClipboardEvent): void {
    if (!this.puedeCambiarFoto() || this.ocupado()) {
      return;
    }
    const imagen = [...(evento.clipboardData?.files ?? [])].find((f) =>
      f.type.startsWith('image/'),
    );
    if (imagen) {
      evento.preventDefault();
      this.subir(imagen);
    }
  }

  /** Lo elegido, soltado o pegado se encuadra antes de subirlo; lo que no es una imagen, ni eso. */
  private subir(archivo: File): void {
    this.puesta.reset();
    this.quitada.reset();
    if (!archivo.type.startsWith('image/')) {
      this.aviso.set('Eso no es una imagen. Elija una foto.');
      return;
    }
    this.aviso.set(null);
    this.porEncuadrar.set(archivo);
  }

  /**
   * El recuadro ya encuadrado, en PNG de 400 px: pasa todavía por la reducción, que solo actúa si por algo
   * pasara del máximo del servidor.
   */
  protected async encuadrada(recorte: Blob): Promise<void> {
    this.porEncuadrar.set(null);
    this.reduciendo.set(true);
    let png: Blob;
    try {
      png = await this.reducir(recorte);
    } catch {
      this.noSeLeyo();
      return;
    } finally {
      this.reduciendo.set(false);
    }
    this.puesta.mutate({ id: this.id(), png });
  }

  protected noSeLeyo(): void {
    this.porEncuadrar.set(null);
    this.aviso.set('No se pudo leer la foto. Elija una imagen.');
  }

  protected quitarFoto(): void {
    this.aviso.set(null);
    this.puesta.reset();
    this.quitada.mutate(this.id());
  }
}

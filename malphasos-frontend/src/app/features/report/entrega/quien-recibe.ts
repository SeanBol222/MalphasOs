import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  signal,
} from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { FirmaDeRecibido } from '../../../core/api/tipos';
import { LienzoDeFirma } from '../../../shared/lienzo-de-firma/lienzo-de-firma';

/** Un supervisor del cliente tal como lo ofrece la lista de quién recibe. */
export interface SupervisorQueRecibe {
  readonly id: string;
  readonly nombre: string;
  readonly cargo?: string | null;
}

/** Quien recibe tal como se escribía a mano en un reporte (V31), sin ficha en el sistema. */
export interface QuienEscrito {
  readonly nombre?: string | null;
  readonly cedula?: string | null;
  readonly cargo?: string | null;
}

/** Quién firma y su trazo: lo que se manda al firmar, sin el alcance, que lo pone la ventana. */
export type QuienFirma = Omit<FirmaDeRecibido, 'alcance'>;

/**
 * Quién recibe y su firma (RF-18): la pieza que era el bloque «A quién se entrega» del reporte y que desde el
 * 2026-12-15 vive en la ventana de firmar de la orden, porque el recibido se firma allí y no en cada reporte.
 *
 * <p><b>Quien recibe puede ser un supervisor del cliente</b> (V55), como el médico dueño de un consultorio,
 * que recibe y aprueba a la vez: se elige de la lista y su nombre, su cédula y su cargo salen de su ficha.
 * Si no está registrado se escriben nombre, cédula y cargo; solo el nombre es obligatorio, y no se crea una
 * persona (D5). Sin nombre no se sabe quién firmó, y sin trazo no hay firma: {@link leer} no devuelve nada
 * hasta tener los dos, y dice qué falta.
 *
 * <p>Ya no registra nada por su cuenta: hasta el 2026-12-15 lo escrito se guardaba solo en el borrador
 * ({@code PATCH /reports/{id}/handover}), y quien recibe queda dicho ahora al firmar.
 */
@Component({
  selector: 'app-quien-recibe',
  imports: [ReactiveFormsModule, LienzoDeFirma],
  templateUrl: './quien-recibe.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class QuienRecibe {
  /** Los supervisores del cliente, con su nombre y su cargo: cualquiera de ellos puede recibir. */
  readonly supervisores = input<readonly SupervisorQueRecibe[]>([]);
  /** El que sale elegido al abrir —el de la orden—; sin él, el primero. */
  readonly porDefecto = input<string | null | undefined>(null);
  /**
   * Lo que ya se había escrito como quien recibe en los reportes de antes del 2026-12-15, si es lo mismo en
   * todos (R7): entonces se arranca en «Otra persona» con esos datos, en vez de en el supervisor.
   */
  readonly escrito = input<QuienEscrito | null>(null);
  /** Mientras se firma no se cambia nada: lo que se ve es lo que se mandó. */
  readonly desactivado = input(false);

  private readonly fb = inject(FormBuilder);

  protected readonly formulario = this.fb.nonNullable.group({ nombre: '', cedula: '', cargo: '' });
  /** Quién firma: el identificador de un supervisor, o vacío si se escriben sus datos. */
  protected readonly persona = this.fb.nonNullable.control('');
  private readonly elegida = toSignal(this.persona.valueChanges, { initialValue: '' });

  /** El supervisor elegido, o nulo si quien recibe se escribe a mano. */
  protected readonly supervisorElegido = computed(
    () => this.supervisores().find((s) => s.id === this.elegida()) ?? null,
  );

  protected readonly faltaNombre = signal(false);
  protected readonly faltaTrazo = signal(false);
  private readonly trazo = signal<string | null>(null);

  constructor() {
    // Elige al de la orden en cuanto llegan los supervisores, mientras nadie haya tocado la lista; o, si ya
    // estaba escrito quién recibe, «Otra persona» con esos datos.
    effect(() => {
      const supervisores = this.supervisores();
      const escrito = this.escrito();
      if (this.persona.dirty) {
        return;
      }
      if (escrito?.nombre?.trim()) {
        this.persona.setValue('');
        if (!this.formulario.dirty) {
          this.formulario.setValue({
            nombre: escrito.nombre.trim(),
            cedula: escrito.cedula?.trim() ?? '',
            cargo: escrito.cargo?.trim() ?? '',
          });
        }
        return;
      }
      const preferido = supervisores.find((s) => s.id === this.porDefecto()) ?? supervisores[0];
      this.persona.setValue(preferido?.id ?? '');
    });

    // El aviso se va en cuanto hay nombre, como el del trazo al dibujar, y no al volver a pulsar «Firmar».
    this.formulario.controls.nombre.valueChanges.pipe(takeUntilDestroyed()).subscribe((nombre) => {
      if (nombre.trim()) {
        this.faltaNombre.set(false);
      }
    });

    effect(() => {
      if (this.desactivado()) {
        this.formulario.disable({ emitEvent: false });
        this.persona.disable({ emitEvent: false });
      } else {
        this.formulario.enable({ emitEvent: false });
        this.persona.enable({ emitEvent: false });
      }
    });
  }

  protected alDibujar(imagen: string | null): void {
    this.trazo.set(imagen);
    if (imagen) {
      this.faltaTrazo.set(false);
    }
  }

  /** Lo que se manda al firmar, o nulo si falta el nombre o el trazo, que entonces se avisan. */
  leer(): QuienFirma | null {
    const supervisor = this.supervisorElegido();
    const { nombre, cedula, cargo } = this.formulario.getRawValue();
    const imagen = this.trazo();
    const sinNombre = !supervisor && !nombre.trim();

    this.faltaNombre.set(sinNombre);
    this.faltaTrazo.set(!imagen);
    if (sinNombre || !imagen) {
      return null;
    }

    const texto = (t: string) => t.trim() || undefined;

    // Un supervisor firma como persona registrada: lo escrito a mano no viaja, y el servidor lo descarta.
    return supervisor
      ? { idPersonaRecibe: supervisor.id, imagen }
      : { nombre: nombre.trim(), cedula: texto(cedula), cargo: texto(cargo), imagen };
  }
}

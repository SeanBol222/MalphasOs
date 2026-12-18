import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  output,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ClienteApi } from '../cliente-api';
import { UbicacionApi } from '../../location/ubicacion-api';
import { detallesDe, traducirError } from '../../../core/errores/traducir';
import { Buscador, opcionesDe } from '../../../shared/buscador/buscador';
import { siglaBase, vieneDe } from '../sigla';
import { Icono } from '../../../shared/icono/icono';

/**
 * Edicion de un cliente.
 *
 * <p><b>Razon social y pais</b>, porque es lo unico que el backend acepta cambiar: el documento y su
 * tipo son la llave natural del cliente y no se editan. Ofrecerlos deshabilitados sugeriria que alguien
 * con mas permisos podria; no es el caso, y no existe esa operacion.
 *
 * <p><b>Las siglas se ven y no se escriben</b> (2026-12-09, decidido por el usuario): el servidor las
 * recalcula cuando cambia la razon social, y la pantalla avisa antes de guardar si van a cambiar. Cuales
 * quedan exactamente no lo dice, porque el desempate con un numero solo lo sabe el servidor.
 *
 * <p><b>Desde el 2026-12-09 tambien vive en una ventana</b> sobre la ficha del cliente —{@code enVentana}—:
 * pone ella el titulo, y cancelar o guardar la cierran. La pagina sigue en {@code /clientes/:id/editar}.
 */
@Component({
  selector: 'app-editar-cliente',
  imports: [Icono, ReactiveFormsModule, RouterLink, Buscador],
  templateUrl: './editar-cliente.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EditarCliente {
  readonly id = input.required<string>();
  /** Dentro de la ventana de la ficha: sin titulo propio, y cancelar o guardar avisan en vez de navegar. */
  readonly enVentana = input(false);
  /** Se cancelo sin guardar. Solo en la ventana. */
  readonly cancelado = output<void>();
  /** Se guardo. Solo en la ventana: la ficha se refresca sola, por la invalidacion de la cache. */
  readonly guardado = output<void>();

  private readonly api = inject(ClienteApi);
  private readonly router = inject(Router);

  protected readonly cliente = this.api.detalle(this.id);
  private readonly paises = inject(UbicacionApi).listarPaises();

  protected readonly opcionesDePais = computed(() => opcionesDe(this.paises.data()));
  protected readonly cambio = this.api.editar();

  protected readonly formulario = inject(FormBuilder).nonNullable.group({
    razonSocial: ['', [Validators.required, Validators.maxLength(50)]],
    idPais: [''],
  });

  private readonly razonSocial = toSignal(this.formulario.controls.razonSocial.valueChanges, {
    initialValue: '',
  });

  /**
   * Si al guardar cambiaran las siglas: la razon social es otra y su base no es la de las siglas que
   * tiene. Con la misma base se quedan, con su numero, como decide el servidor.
   */
  protected readonly siglasCambiaran = computed(() => {
    const datos = this.cliente.data();
    const nueva = this.razonSocial().trim();

    return (
      !!datos && !!nueva && nueva !== datos.razonSocial && !vieneDe(datos.sigla, siglaBase(nueva))
    );
  });

  constructor() {
    // El formulario se rellena cuando el cliente llega, no antes: la consulta es asincrona y al
    // construir la pantalla todavia no hay datos. Y solo si el usuario no ha escrito nada, para no
    // pisar lo que acaba de teclear si la consulta se refresca por detras.
    effect(() => {
      const datos = this.cliente.data();

      if (datos && this.formulario.pristine) {
        this.formulario.setValue({
          razonSocial: datos.razonSocial ?? '',
          idPais: datos.idPais ?? '',
        });
      }
    });
  }

  protected readonly enviando = computed(() => this.cambio.isPending());
  private readonly error = computed(() => this.cambio.error() ?? this.cliente.error());
  protected readonly mensajeDeError = computed(() =>
    this.error() ? traducirError(this.error()) : '',
  );
  protected readonly detalles = computed(() => detallesDe(this.error()));

  protected malo(campo: string): boolean {
    const control = this.formulario.get(campo);

    return !!control && control.invalid && control.touched;
  }

  protected enviar(): void {
    if (this.formulario.invalid) {
      this.formulario.markAllAsTouched();

      return;
    }

    const { razonSocial, idPais } = this.formulario.getRawValue();

    // Igual que en el alta: una cadena vacia no es un identificador. Aqui ademas quitar el pais de
    // un cliente que lo tenia no es lo que este formulario ofrece, y mandar "" lo intentaria.
    this.cambio.mutate(
      { id: this.id(), cambio: idPais ? { razonSocial, idPais } : { razonSocial } },
      {
        onSuccess: () =>
          this.enVentana()
            ? this.guardado.emit()
            : void this.router.navigate(['/clientes', this.id()]),
      },
    );
  }
}

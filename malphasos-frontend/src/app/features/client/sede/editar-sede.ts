import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  output,
} from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { SedeApi } from '../sede-api';
import { UbicacionApi } from '../../location/ubicacion-api';
import { detallesDe, traducirError } from '../../../core/errores/traducir';
import { Buscador, opcionesDe } from '../../../shared/buscador/buscador';
import { Icono } from '../../../shared/icono/icono';

/**
 * Edicion de una sede: su nombre, su ciudad y su direccion.
 *
 * <p>Aqui la ciudad <b>no se recorta por pais</b>, al contrario que en el alta, y es a proposito: el
 * cliente no se consulta en esta pantalla y recortar con un dato que no se tiene esconderia la ciudad
 * correcta. Corregir una ciudad mal elegida es justo lo que se viene a hacer aqui. Se busca escribiendo,
 * que con 1.350 ciudades en el catalogo es la unica forma usable.
 *
 * <p><b>Desde el 2026-12-18 vive tambien en una ventana</b> sobre la ficha de la sede —{@code enVentana}, cambio
 * 11 de la revision antes de produccion—: pone ella el titulo, y cancelar y guardar avisan en vez de navegar.
 * La pagina sigue en {@code /sedes/:id/editar}, para un enlace guardado.
 */
@Component({
  selector: 'app-editar-sede',
  imports: [Icono, ReactiveFormsModule, RouterLink, Buscador],
  templateUrl: './editar-sede.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EditarSede {
  readonly id = input.required<string>();
  /** Dentro de la ventana de la ficha: sin titulo propio, y cancelar y guardar avisan en vez de navegar. */
  readonly enVentana = input(false);
  /** Se cancelo sin guardar. Solo en la ventana. */
  readonly cancelado = output<void>();
  /** Se guardo. Solo en la ventana: la ficha que queda debajo se refresca sola. */
  readonly guardado = output<void>();

  private readonly api = inject(SedeApi);
  private readonly router = inject(Router);

  protected readonly sede = this.api.detalle(this.id);
  private readonly ciudades = inject(UbicacionApi).listarCiudades();

  /** Aqui sin recortar por pais: ver la nota de la clase. */
  protected readonly opcionesDeCiudad = computed(() => opcionesDe(this.ciudades.data()));
  protected readonly cambio = this.api.editar();

  protected readonly formulario = inject(FormBuilder).nonNullable.group({
    // Validators.required deja pasar los espacios: un nombre de solo espacios no es un nombre (2026-12-18).
    nombre: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(50)]],
    idCiudad: ['', Validators.required],
    calle: ['', Validators.required],
    carrera: ['', Validators.required],
    numero: ['', Validators.required],
  });

  constructor() {
    effect(() => {
      const datos = this.sede.data();

      if (datos && this.formulario.pristine) {
        this.formulario.setValue({
          nombre: datos.nombre ?? '',
          idCiudad: datos.idCiudad ?? '',
          calle: datos.calle ?? '',
          carrera: datos.carrera ?? '',
          numero: datos.numero ?? '',
        });
      }
    });
  }

  /** Publico para la ventana, que no se cierra mientras se guarda. */
  readonly enviando = computed(() => this.cambio.isPending());
  protected readonly mensajeDeError = computed(() =>
    this.cambio.isError() || this.sede.isError()
      ? traducirError(this.cambio.error() ?? this.sede.error())
      : '',
  );
  protected readonly detalles = computed(() => detallesDe(this.cambio.error()));

  protected malo(campo: string): boolean {
    const control = this.formulario.get(campo);

    return !!control && control.invalid && control.touched;
  }

  protected cancelar(): void {
    if (!this.enviando()) {
      this.cancelado.emit();
    }
  }

  protected enviar(): void {
    // El botón trabaja con aria-disabled, que no impide pulsarlo: la guarda está aquí.
    if (this.enviando()) {
      return;
    }

    if (this.formulario.invalid) {
      this.formulario.markAllAsTouched();

      return;
    }

    this.cambio.mutate(
      { id: this.id(), cambio: this.formulario.getRawValue() },
      {
        onSuccess: () => {
          if (this.enVentana()) {
            this.guardado.emit();
          } else {
            void this.router.navigate(['/sedes', this.id()]);
          }
        },
      },
    );
  }
}

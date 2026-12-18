import { ChangeDetectionStrategy, Component, computed, inject, input, output } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ClienteApi } from '../cliente-api';
import { SedeApi } from '../sede-api';
import { UbicacionApi } from '../../location/ubicacion-api';
import { detallesDe, traducirError } from '../../../core/errores/traducir';
import { Buscador, opcionesDe } from '../../../shared/buscador/buscador';
import { Icono } from '../../../shared/icono/icono';

/**
 * Alta de una sede de un cliente.
 *
 * <p><b>La ciudad se busca escribiendo, y lo que se busca esta recortado al pais del cliente.</b> Es
 * obligatoria en el contrato, de modo que sin buscador esta pantalla exigiria teclear un UUID. Y el
 * recorte no es cosmetico: el catalogo trae 1.103 municipios de Colombia y la capital de cada otro
 * pais, y una sede en la ciudad equivocada es un error que nadie detecta hasta que un ingeniero viaja.
 *
 * <p>Si el cliente no tiene pais —el contrato lo permite— se ofrecen todas, porque no hay con que
 * recortar. Es la unica lectura posible de «no se sabe».
 *
 * <p><b>Desde el 2026-12-09 tambien vive en una ventana</b> sobre la ficha del cliente —{@code enVentana}—:
 * pone ella el titulo y cancelar la cierra. Guardar lleva a la ficha de la sede en los dos casos, donde se
 * le añaden las areas, y con la ruta se va la ventana. Y dice como queda la direccion mientras se escribe.
 */
@Component({
  selector: 'app-nueva-sede',
  imports: [Icono, ReactiveFormsModule, RouterLink, Buscador],
  templateUrl: './nueva-sede.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NuevaSede {
  /** El cliente al que se le abre la sede. Viene de la ruta. */
  readonly id = input.required<string>();
  /** Dentro de la ventana de la ficha: sin titulo propio, y cancelar avisa en vez de navegar. */
  readonly enVentana = input(false);
  /** Se cancelo sin guardar. Solo en la ventana. */
  readonly cancelado = output<void>();

  private readonly router = inject(Router);
  private readonly ubicacion = inject(UbicacionApi);

  protected readonly cliente = inject(ClienteApi).detalle(this.id);
  protected readonly alta = inject(SedeApi).crear();
  private readonly ciudades = this.ubicacion.listarCiudades();
  private readonly paises = this.ubicacion.listarPaises();

  /** El nombre del pais del cliente, para decir a que se recortan las ciudades; vacio si no tiene. */
  protected readonly paisDelCliente = computed(() => {
    const id = this.cliente.data()?.idPais;

    return id ? (this.paises.data()?.find((pais) => pais.id === id)?.nombre ?? '') : '';
  });

  protected readonly formulario = inject(FormBuilder).nonNullable.group({
    nombre: ['', [Validators.required, Validators.maxLength(50)]],
    idCiudad: ['', Validators.required],
    calle: ['', Validators.required],
    carrera: ['', Validators.required],
    numero: ['', Validators.required],
  });

  private readonly direccionEscrita = toSignal(this.formulario.valueChanges, {
    initialValue: this.formulario.getRawValue(),
  });

  /**
   * La direccion como la ensenan la ficha del cliente y la de la sede, mientras se escribe; vacia hasta
   * tener las tres partes.
   */
  protected readonly direccion = computed(() => {
    const { calle, carrera, numero } = this.direccionEscrita();
    const partes = [calle, carrera, numero].map((parte) => (parte ?? '').trim());

    return partes.every(Boolean)
      ? `Calle ${partes[0]} · Carrera ${partes[1]} · N.º ${partes[2]}`
      : '';
  });

  /** Las ciudades que se ofrecen: las del pais del cliente, o todas si no tiene pais. */
  protected readonly ciudadesOfrecidas = computed(() => {
    const todas = this.ciudades.data() ?? [];
    const pais = this.cliente.data()?.idPais;

    return pais ? todas.filter((ciudad) => ciudad.idPais === pais) : todas;
  });

  /** Lo que el buscador ofrece: las ciudades del pais del cliente, ya en forma de opcion. */
  protected readonly opcionesDeCiudad = computed(() => opcionesDe(this.ciudadesOfrecidas()));

  /** Que el recorte deje la lista vacia no es lo mismo que que el catalogo no haya cargado. */
  protected readonly sinCiudadesDelPais = computed(
    () => this.ciudades.isSuccess() && this.ciudadesOfrecidas().length === 0,
  );

  protected readonly enviando = computed(() => this.alta.isPending());
  protected readonly mensajeDeError = computed(() =>
    this.alta.isError() ? traducirError(this.alta.error()) : '',
  );
  protected readonly detalles = computed(() => detallesDe(this.alta.error()));

  protected malo(campo: string): boolean {
    const control = this.formulario.get(campo);

    return !!control && control.invalid && control.touched;
  }

  protected enviar(): void {
    if (this.formulario.invalid) {
      this.formulario.markAllAsTouched();

      return;
    }

    this.alta.mutate(
      { idCliente: this.id(), sede: this.formulario.getRawValue() },
      { onSuccess: (sede) => void this.router.navigate(['/sedes', sede.id]) },
    );
  }
}

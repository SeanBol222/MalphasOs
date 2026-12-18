import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  input,
  signal,
} from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AreaApi } from '../../client/area-api';
import { CatalogoApi } from '../catalogo-api';
import { EquipoApi } from '../equipo-api';
import { Sesion } from '../../../core/auth/sesion';
import { traducirError } from '../../../core/errores/traducir';
import { Icono } from '../../../shared/icono/icono';
import { VentanaRegistrarEquipo } from '../lista/ventana-registrar-equipo';
import { ResultadoDePasar, VentanaPasarEquipos, frasesDelResultado } from './ventana-pasar-equipos';

/**
 * Un area de servicio con los equipos instalados en ella.
 *
 * <p>Vive en {@code features/equipment} y no en {@code features/client} aunque el area sea del modulo
 * de clientes, porque <b>lo que esta pantalla hace es gestionar equipos</b>: el area es el contexto.
 * Lo que se lee del area —su nombre y si esta abierta— cabe en una consulta.
 *
 * <p>Es el final de la cadena del catalogo y el sitio donde una orden de trabajo encontrara equipos que
 * tocar: una orden solo puede incluir equipos de areas de su propia sede.
 *
 * <p><b>Y es donde se pone la serie real</b> a un equipo que se registro sin ella (2026-11-03): el servidor
 * le dio una provisional, y quien lee la placa la cambia aqui. Solo la provisional se cambia: lo dice el
 * servidor en {@code serieProvisional}, y la pantalla no repite la regla.
 *
 * <p><b>Desde el 2026-12-18</b> (cambios 13 y 16) «Registrar equipo» abre la ventana de Equipos con esta área
 * dada, y «Pasar equipos a otra área» abre la ventana que los saca a otra del mismo cliente; al terminar, la
 * ficha dice cuántos pasaron. El resto de la pantalla no se rediseñó.
 */
@Component({
  selector: 'app-detalle-area',
  imports: [Icono, RouterLink, ReactiveFormsModule, VentanaPasarEquipos, VentanaRegistrarEquipo],
  templateUrl: './detalle-area.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DetalleArea {
  readonly id = input.required<string>();

  private readonly api = inject(EquipoApi);
  private readonly sesion = inject(Sesion);
  private readonly catalogo = inject(CatalogoApi);

  protected readonly area = inject(AreaApi).detalle(this.id);
  private readonly equipos = this.api.listarDe(this.id);
  protected readonly baja = this.api.darDeBaja();
  protected readonly edicion = this.api.editar();

  private readonly modelos = this.catalogo.listarModelos();
  private readonly equiposDeCatalogo = this.catalogo.listarEquipos();
  private readonly tipos = this.catalogo.listarTipos();
  private readonly marcas = this.catalogo.listarMarcas();

  protected readonly puedeRegistrar = computed(() => this.sesion.puede('equipment.assign'));
  protected readonly puedeEditar = computed(() => this.sesion.puede('equipment.write'));

  /** El equipo cuya baja se esta confirmando. Dar de baja no es un clic. */
  protected readonly confirmandoBaja = signal<string | null>(null);

  /** El equipo al que se le esta poniendo la serie real, en lugar de la provisional. */
  protected readonly poniendoSerie = signal<string | null>(null);
  // Validators.required deja pasar los espacios: tres espacios no son una serie, y el servidor los
  // tomaria por «sin cambio».
  protected readonly serieReal = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.pattern(/\S/), Validators.maxLength(50)],
  });

  protected readonly cargando = computed(() => this.equipos.isPending());

  /** Si tiene equipos activos: solo entonces hay algo que pasar a otra área. */
  protected readonly hayActivos = computed(() =>
    (this.equipos.data() ?? []).some((equipo) => equipo.estadoActivo),
  );

  /** La ventana abierta sobre la ficha, si hay una, y lo que tenía el foco al abrirla. */
  protected readonly ventana = signal<'registrar' | 'pasar' | null>(null);
  private devolverFocoA: HTMLElement | null = null;
  private readonly injector = inject(Injector);
  private readonly anfitrion = inject<ElementRef<HTMLElement>>(ElementRef);

  /** Lo que la ficha dice al terminar de pasar equipos (role="status"). */
  protected readonly frases = signal<ReturnType<typeof frasesDelResultado> | null>(null);

  /**
   * Cada equipo con su modelo en palabras: «tipo · marca · fabricante».
   *
   * <p>Cuatro listas del catalogo para componer una etiqueta, porque {@code ClientEquipmentResponse}
   * solo trae {@code idModelo}. La serie es lo que identifica la maquina y va delante.
   */
  protected readonly filas = computed(() => {
    const tipos = new Map((this.tipos.data() ?? []).map((t) => [t.id, t.nombre]));
    const marcas = new Map((this.marcas.data() ?? []).map((m) => [m.id, m.nombre]));
    const equipos = new Map(
      (this.equiposDeCatalogo.data() ?? []).map((equipo) => [
        equipo.id,
        `${tipos.get(equipo.idTipoEquipo!) ?? 'Tipo no disponible'} · ${
          marcas.get(equipo.idMarca!) ?? 'Marca no disponible'
        }`,
      ]),
    );
    const modelos = new Map(
      (this.modelos.data() ?? []).map((modelo) => [
        modelo.id,
        equipos.get(modelo.idEquipo!) ?? 'Modelo no disponible',
      ]),
    );

    return (this.equipos.data() ?? []).map((equipo) => ({
      id: equipo.id!,
      serie: equipo.serie,
      serieProvisional: equipo.serieProvisional,
      numeroInventario: equipo.numeroInventario,
      fechaCompra: equipo.fechaCompra,
      estadoActivo: equipo.estadoActivo,
      modelo: modelos.get(equipo.idModelo!) ?? 'Modelo no disponible',
    }));
  });

  protected readonly hayError = computed(
    () => this.area.isError() || this.equipos.isError() || this.baja.isError() || this.edicion.isError(),
  );
  protected readonly mensajeDeError = computed(() =>
    traducirError(this.area.error() ?? this.equipos.error() ?? this.baja.error() ?? this.edicion.error()),
  );

  protected empezarSerie(id: string): void {
    this.serieReal.reset();
    this.edicion.reset();
    this.poniendoSerie.set(id);
  }

  protected guardarSerie(id: string): void {
    const serie = this.serieReal.value.trim();
    if (this.serieReal.invalid) {
      this.serieReal.markAsTouched();

      return;
    }

    this.edicion.mutate({ id, cambio: { serie } }, { onSuccess: () => this.poniendoSerie.set(null) });
  }

  protected abrir(ventana: 'registrar' | 'pasar'): void {
    const activo = document.activeElement;
    this.devolverFocoA = activo instanceof HTMLElement && activo !== document.body ? activo : null;
    this.ventana.set(ventana);
  }

  /**
   * Cierra la ventana y devuelve el foco a quien la abrió; si ya no está, o no va a seguir estando, a lo que
   * la ficha dice del resultado.
   *
   * <p>Tras pasar equipos, «Pasar equipos a otra área» solo existe mientras el área tenga alguno. Si no quedó
   * ninguno ({@code quienAbrioSigue} en falso), el botón se irá cuando los recuentos se refresquen, que puede
   * ser antes o después de cerrar: el destino se decide por lo que respondió el servidor y no por lo que hay
   * en la página en ese instante, o el foco acabaría en el {@code body} (2026-12-18).
   */
  protected cerrarVentana(quienAbrioSigue = true): void {
    this.ventana.set(null);
    const volver = this.devolverFocoA;
    this.devolverFocoA = null;
    afterNextRender(
      () => {
        if (quienAbrioSigue && volver?.isConnected) {
          volver.focus();
        } else {
          this.anfitrion.nativeElement.querySelector<HTMLElement>('[data-resultado]')?.focus();
        }
      },
      { injector: this.injector },
    );
  }

  protected alPasar(resultado: ResultadoDePasar): void {
    this.frases.set(frasesDelResultado(resultado));
    this.cerrarVentana(resultado.quedan > 0);
  }

  protected darDeBaja(id: string): void {
    this.baja.mutate(id, { onSuccess: () => this.confirmandoBaja.set(null) });
  }
}

import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AreaApi } from '../area-api';
import { ClienteApi } from '../cliente-api';
import { EquipoApi } from '../../equipment/equipo-api';
import { OrdenApi } from '../../workOrder/orden-api';
import { fechaCorta } from '../../../core/fechas';
import { SedeApi } from '../sede-api';
import { Sesion } from '../../../core/auth/sesion';
import { UbicacionApi } from '../../location/ubicacion-api';
import { traducirError } from '../../../core/errores/traducir';
import { ETIQUETA_DE_TIPO_DE_SERVICIO } from '../../../core/api/tipos';
import { Icono } from '../../../shared/icono/icono';
import { VentanaEditarSede } from './ventana-editar-sede';
import { VentanaRenombrarArea } from './ventana-renombrar-area';
import { VentanaRegistrarEquipo } from '../../equipment/lista/ventana-registrar-equipo';
import { ResultadoDePasar, VentanaPasarEquipos } from '../../equipment/area/ventana-pasar-equipos';
import { ResultadoDePasarEquipos } from '../../equipment/area/resultado-de-pasar';
import { FocoQueVuelve } from '../../../shared/foco/foco-que-vuelve';

/** Un área como fila de la tabla. {@code equipos} es nulo si no se sabe: sin {@code equipment.read}. */
export interface FilaDeArea {
  readonly id: string;
  readonly nombre: string;
  readonly abierta: boolean;
  readonly equipos: number | null;
}

/** Las ventanas que se abren sobre la ficha; una a la vez. */
type Ventana =
  | { readonly tipo: 'editar' }
  | { readonly tipo: 'renombrar' | 'registrar' | 'pasar'; readonly area: FilaDeArea };

/**
 * Lo que una fila de área está pidiendo: confirmar su cierre, o decir que no se cierra porque tiene equipos.
 */
interface AvisoDeArea {
  readonly id: string;
  readonly caso: 'confirmar' | 'con-equipos';
  /**
   * El sello de los conteos de equipos cuando se puso el aviso. «Tiene equipos» se retira cuando un conteo
   * más nuevo dice que no le queda ninguno; uno de antes, no: tras un 409 el conteo viejo dice cero mientras
   * llega el nuevo.
   */
  readonly conteoVisto: number;
}

/**
 * Una sede con sus datos, y desde donde se la edita o se la cierra.
 *
 * <p>Se llega desde la ficha de su cliente, y se vuelve a ella: {@code idCliente} viene en la
 * respuesta, de modo que la ruta no tiene que arrastrarlo. Repetirlo en la URL seria un segundo sitio
 * donde el dato puede no coincidir.
 *
 * <p>Aqui viven tambien <b>sus areas de servicio</b>, que es donde cuelgan los equipos. Se manejan en
 * esta misma pantalla y no en una propia porque un area es un nombre y nada mas: un formulario de una
 * sola linea no merece una pagina, y verlas junto a la sede es como se trabaja con ellas.
 *
 * <p><b>Rehecha el 2026-10-11 con el rediseño</b> —la maqueta «A-Sede»—: las áreas son una tabla con
 * sus equipos, y a un lado las órdenes abiertas en la sede. «Nueva orden aquí» lleva al alta con el
 * cliente y la sede ya puestos.
 *
 * <p><b>Hasta V53 (2026-11-01) tenía además sus encargados</b>, los de la sede y los de cada área, con
 * una columna en la tabla y una sección para ponerlos al frente. Salieron con ellos: quien responde
 * por el cliente es su supervisor, en todas sus sedes, y se nombra en la ficha del cliente.
 *
 * <p><b>Y rehecha otra vez el 2026-12-18</b> (cambios 11, 12, 13, 15 y 16 de la revisión antes de producción,
 * maquetas «Sede», «Sede-Movil», «Sede-Estados», «Area-Cerrar» y «Area-Pasar-Resultado»): cabecera con filo
 * negro y tres cajas, un solo rojo a la vez —«Editar sede», salvo que otra cosa pida confirmar—, la franja
 * oscura de las órdenes, y las áreas con botones planos con icono, en tarjetas cuando el contenido es
 * estrecho. «Editar sede», «Renombrar», «Registrar equipo» y «Pasar equipos a otra área» son ventanas sobre
 * la ficha; «Nueva área» despliega su campo; y «Cerrar» un área tiene tres casos: con equipos no se intenta
 * —dice por qué y ofrece pasarlos—, sin equipos pide confirmar, y si el servidor responde que tiene
 * equipos (otro usuario registró uno entre tanto) dice lo mismo que el primero.
 */
@Component({
  selector: 'app-detalle-sede',
  imports: [
    Icono,
    ReactiveFormsModule,
    ResultadoDePasarEquipos,
    RouterLink,
    VentanaEditarSede,
    VentanaPasarEquipos,
    VentanaRegistrarEquipo,
    VentanaRenombrarArea,
  ],
  templateUrl: './detalle-sede.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DetalleSede {
  readonly id = input.required<string>();

  private readonly api = inject(SedeApi);
  private readonly sesion = inject(Sesion);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  private readonly anfitrion = inject<ElementRef<HTMLElement>>(ElementRef);

  protected readonly sede = this.api.detalle(this.id);
  private readonly ciudades = inject(UbicacionApi).listarCiudades(
    computed(() => this.sesion.puede('location.read')),
  );

  private readonly idCliente = computed(() => this.sede.data()?.idCliente ?? '');
  private readonly cliente = inject(ClienteApi).detalle(this.idCliente);
  protected readonly nombreDelCliente = computed(() => this.cliente.data()?.razonSocial ?? '');

  /**
   * Quien edita la sede y quien edita sus áreas, con la autoridad que el servidor exige a cada cosa:
   * la sede la protege la del cliente, y las áreas tienen la suya. El supervisor de un cliente solo
   * lee, y no se le ofrece lo que el servidor le rechazaría (2026-10-26, pedido por el usuario).
   */
  protected readonly editaSede = computed(() => this.sesion.puede('client.write'));
  protected readonly editaAreas = computed(() => this.sesion.puede('service-area.write'));
  protected readonly veEquipos = computed(() => this.sesion.puede('equipment.read'));
  /** Registrar equipos y pasarlos a otra área: la misma autoridad en el servidor. */
  protected readonly registraEquipos = computed(() => this.sesion.puede('equipment.assign'));
  protected readonly veOrdenes = computed(() => this.sesion.puede('work-order.read'));
  protected readonly programaOrdenes = computed(() => this.sesion.puede('work-order.write'));
  private readonly conteos = inject(EquipoApi).conteoPorArea(
    this.idCliente,
    computed(() => this.veEquipos() && !!this.idCliente()),
  );
  private readonly ordenes = inject(OrdenApi).listar(this.veOrdenes);

  protected readonly cierre = this.api.cerrar();

  private readonly areaApi = inject(AreaApi);
  protected readonly areas = this.areaApi.listarDe(this.id);
  protected readonly altaDeArea = this.areaApi.crear();
  protected readonly cierreDeArea = this.areaApi.cerrar();

  protected readonly areaNueva = inject(FormBuilder).nonNullable.control('', [
    Validators.required,
    Validators.pattern(/\S/),
    Validators.maxLength(50),
  ]);
  private readonly estadoDelAreaNueva = toSignal(this.areaNueva.statusChanges, {
    initialValue: this.areaNueva.status,
  });
  private readonly intentoDeArea = signal(false);
  protected readonly areaNuevaMala = computed(
    () => this.intentoDeArea() && this.estadoDelAreaNueva() === 'INVALID',
  );

  /** Lo que está abierto en la ficha: el campo de «Nueva área», el cierre de la sede o el aviso de un área. */
  protected readonly desplegandoArea = signal(false);
  protected readonly confirmandoCierre = signal(false);
  protected readonly avisoDeArea = signal<AvisoDeArea | null>(null);

  /** La ventana abierta sobre la ficha, si hay una, y lo que tenía el foco al abrirla. */
  protected readonly ventana = signal<Ventana | null>(null);
  private readonly foco = new FocoQueVuelve();

  /** Lo que la ficha dice al terminar de pasar equipos (role="status"). */
  protected readonly resultado = signal<ResultadoDePasar | null>(null);
  /** Lo que la ficha dice al terminar una acción sin ventana: «Se cerró el área Almacén.» */
  protected readonly hecho = signal('');

  /**
   * Un solo rojo a la vez (R25): «Editar sede» lo es mientras nada más pide confirmar. Si se despliega
   * «Nueva área», se confirma el cierre de la sede o un área avisa con su botón rojo, el rojo es de eso.
   */
  protected readonly rojoEnCabecera = computed(() => {
    const aviso = this.avisoDeArea();
    const avisoConRojo = !!aviso && (aviso.caso === 'confirmar' || this.registraEquipos());

    return !this.desplegandoArea() && !this.confirmandoCierre() && !avisoConRojo;
  });

  protected readonly hayError = computed(
    () => this.sede.isError() || this.cierre.isError() || this.areas.isError(),
  );
  protected readonly mensajeDeError = computed(() =>
    traducirError(this.sede.error() ?? this.cierre.error() ?? this.areas.error()),
  );
  /**
   * Un fallo al cerrar un área que no es «tiene equipos» —ese tiene su propio aviso— se dice en la fila donde
   * se confirmó, no arriba de la página, lejos del botón (2026-12-18).
   */
  protected readonly falloAlCerrarArea = computed(() =>
    this.cierreDeArea.isError() && !AreaApi.tieneEquipos(this.cierreDeArea.error())
      ? traducirError(this.cierreDeArea.error())
      : '',
  );
  protected readonly falloDelAlta = computed(() =>
    this.altaDeArea.isError() ? traducirError(this.altaDeArea.error()) : '',
  );

  /**
   * La ciudad en palabras, distinguiendo «no tiene» de «no se pudo resolver».
   *
   * <p>Mismo motivo que en la ficha del cliente: sin {@code location.read} el catalogo responde 403,
   * y una sede siempre tiene ciudad —el contrato la exige—, asi que «sin determinar» solo puede ser
   * un dato que no llego.
   */
  protected readonly ciudad = computed(() => {
    const id = this.sede.data()?.idCiudad;

    if (!id) {
      return 'Sin determinar';
    }

    return this.ciudades.data()?.find((c) => c.id === id)?.nombre ?? 'No disponible';
  });

  /**
   * Las áreas como filas de la tabla, con cuántos equipos activos tienen. Sin {@code equipment.read} no se
   * sabe —nulo—, y entonces «Cerrar» pide confirmar y el servidor dice si tiene equipos.
   */
  protected readonly filasDeAreas = computed((): FilaDeArea[] => {
    const equipos = new Map((this.conteos.data() ?? []).map((c) => [c.idArea, c.equipos ?? 0]));
    const sabe = this.veEquipos() && this.conteos.isSuccess();

    return (this.areas.data() ?? []).map((area) => ({
      id: area.id!,
      nombre: area.nombre ?? '',
      abierta: !!area.estadoActivo,
      equipos: sabe ? (equipos.get(area.id) ?? 0) : null,
    }));
  });

  /**
   * Las cajas de la cabecera: áreas abiertas, equipos activos instalados en la sede —en todas sus áreas,
   * también las cerradas, porque esos equipos siguen instalados en ella— y órdenes abiertas.
   */
  protected readonly areasAbiertas = computed(
    () => this.filasDeAreas().filter((area) => area.abierta).length,
  );
  protected readonly equiposInstalados = computed(() =>
    (this.conteos.data() ?? [])
      .filter((conteo) => this.filasDeAreas().some((area) => area.id === conteo.idArea))
      .reduce((suma, conteo) => suma + (conteo.equipos ?? 0), 0),
  );

  /** Las órdenes de esta sede que siguen abiertas: ni ejecutadas ni anuladas. */
  protected readonly ordenesAbiertas = computed(() =>
    (this.ordenes.data() ?? [])
      .filter(
        (orden) =>
          orden.idSede === this.id() && orden.estadoActivo && orden.estadoEjecucion !== 'EJECUTADA',
      )
      .sort((a, b) => (a.fechaMantenimiento ?? '').localeCompare(b.fechaMantenimiento ?? ''))
      .map((orden) => ({
        id: orden.id!,
        fecha: fechaCorta(orden.fechaMantenimiento),
        enEjecucion: orden.estadoEjecucion === 'EN_EJECUCION',
        detalle: [
          orden.tipoServicio ? ETIQUETA_DE_TIPO_DE_SERVICIO[orden.tipoServicio] : '',
          orden.equipos
            ? `${orden.equipos.length} ${orden.equipos.length === 1 ? 'equipo' : 'equipos'}`
            : '',
        ]
          .filter(Boolean)
          .join(' · '),
      })),
  );

  /** La direccion tal como se lee en Colombia: calle, carrera y numero, en ese orden. */
  protected readonly direccion = computed(() => {
    const datos = this.sede.data();

    return datos ? `Calle ${datos.calle} · Carrera ${datos.carrera} · N.º ${datos.numero}` : '';
  });

  /** Encima del título de las ventanas de un área: la sede y el cliente, que la ventana tapa. */
  protected readonly sedeYCliente = computed(() =>
    [this.sede.data()?.nombre, this.nombreDelCliente()].filter(Boolean).join(' · '),
  );

  /** Cuántos equipos, en palabras: «1 equipo», «34 equipos». */
  protected equiposEnPalabras(cuantos: number): string {
    return cuantos === 1 ? '1 equipo' : `${cuantos} equipos`;
  }

  // --- Lo que se abre en la ficha: uno a la vez ---------------------------------------------------

  private cerrarLoAbierto(): void {
    this.desplegandoArea.set(false);
    this.confirmandoCierre.set(false);
    this.avisoDeArea.set(null);
  }

  /** Lleva el foco a lo que cumpla {@code selector} cuando la ficha se haya pintado. */
  private enfocar(selector: string): void {
    afterNextRender(
      () => this.anfitrion.nativeElement.querySelector<HTMLElement>(selector)?.focus(),
      { injector: this.injector },
    );
  }

  protected alternarNuevaArea(): void {
    if (this.desplegandoArea()) {
      this.cancelarNuevaArea();

      return;
    }
    this.cerrarLoAbierto();
    this.areaNueva.reset();
    this.intentoDeArea.set(false);
    this.altaDeArea.reset();
    this.desplegandoArea.set(true);
    this.enfocar('#areaNueva');
  }

  protected cancelarNuevaArea(): void {
    this.desplegandoArea.set(false);
    this.enfocar('[data-nueva-area]');
  }

  protected agregarArea(): void {
    if (this.altaDeArea.isPending()) {
      return;
    }
    this.intentoDeArea.set(true);

    if (this.areaNueva.invalid) {
      return;
    }

    const nombre = this.areaNueva.value.trim();
    this.altaDeArea.mutate(
      { idSede: this.id(), area: { nombre } },
      {
        onSuccess: () => {
          this.areaNueva.reset();
          this.intentoDeArea.set(false);
          this.desplegandoArea.set(false);
          this.resultado.set(null);
          this.hecho.set(`Se añadió el área ${nombre}.`);
          this.enfocar('[data-nueva-area]');
        },
      },
    );
  }

  protected pedirCierreDeSede(): void {
    this.cerrarLoAbierto();
    this.confirmandoCierre.set(true);
    this.enfocar('[data-confirmar-cierre-sede]');
  }

  protected cancelarCierreDeSede(): void {
    this.confirmandoCierre.set(false);
    this.enfocar('[data-cerrar-sede]');
  }

  protected cerrar(): void {
    if (this.cierre.isPending()) {
      return;
    }
    this.cierre.mutate(this.id(), {
      onSuccess: () => {
        const idCliente = this.sede.data()?.idCliente;

        // Se vuelve a la ficha del cliente si se sabe cual es; si la respuesta no lo trajo, al
        // listado. Nunca se queda en la ficha de una sede que se acaba de cerrar.
        void this.router.navigate(idCliente ? ['/clientes', idCliente] : ['/clientes']);
      },
    });
  }

  /**
   * «Cerrar» un área. Con equipos no se intenta: el servidor lo rechazaría (cambio 15), y la fila dice por
   * qué y ofrece pasarlos. Sin equipos —o sin saber cuántos tiene— pide confirmar, porque no se puede
   * volver a abrir.
   */
  protected pedirCierreDeArea(area: FilaDeArea): void {
    this.cerrarLoAbierto();
    this.cierreDeArea.reset();
    this.avisoDeArea.set({
      id: area.id,
      caso: area.equipos ? 'con-equipos' : 'confirmar',
      conteoVisto: this.conteos.dataUpdatedAt(),
    });
    this.enfocar(`[data-acciones="${area.id}"] button`);
  }

  protected cancelarAvisoDeArea(area: FilaDeArea): void {
    this.avisoDeArea.set(null);
    this.enfocar(`[data-acciones="${area.id}"] [data-cerrar-area]`);
  }

  protected confirmarCierreDeArea(area: FilaDeArea): void {
    if (this.cierreDeArea.isPending()) {
      return;
    }
    this.cierreDeArea.mutate(area.id, {
      onSuccess: () => {
        this.avisoDeArea.set(null);
        this.resultado.set(null);
        this.hecho.set(`Se cerró el área ${area.nombre}.`);
        this.enfocar(`[data-area="${area.id}"] a`);
      },
      onError: (fallo) => {
        // Otro usuario registró un equipo entre tanto: lo mismo que si se hubiera sabido.
        if (AreaApi.tieneEquipos(fallo)) {
          this.avisoDeArea.set({
            id: area.id,
            caso: 'con-equipos',
            conteoVisto: this.conteos.dataUpdatedAt(),
          });
          this.enfocar(`[data-acciones="${area.id}"] button`);
        }
      },
    });
  }

  /**
   * «Tiene equipos» sale de los equipos activos de hoy del área (QA, 2026-12-18): si un conteo llegado después
   * de ponerlo dice que ya no tiene ninguno —se pasaron aunque el servidor no lo confirmara, se cerró la
   * ventana por cualquier camino—, el aviso y su botón rojo se van. Si el foco estaba en ellos, va a «Cerrar»
   * de esa fila, que vuelve a estar.
   */
  private readonly retirarAvisoSinEquipos = effect(() => {
    const aviso = this.avisoDeArea();

    if (aviso?.caso !== 'con-equipos' || this.conteos.isFetching()) {
      return;
    }
    if (this.conteos.dataUpdatedAt() === aviso.conteoVisto) {
      return;
    }
    const area = this.filasDeAreas().find((fila) => fila.id === aviso.id);

    if (area && area.equipos === 0) {
      const enElAviso = this.anfitrion.nativeElement
        .querySelector(`[data-acciones="${aviso.id}"]`)
        ?.contains(document.activeElement);
      this.avisoDeArea.set(null);
      if (enElAviso) {
        this.enfocar(`[data-acciones="${aviso.id}"] [data-cerrar-area]`);
      }
    }
  });

  /** El aviso de la fila, si es de esta área. */
  protected avisoDe(area: FilaDeArea): AvisoDeArea | null {
    const aviso = this.avisoDeArea();

    return aviso?.id === area.id ? aviso : null;
  }

  /** Un área cerrada con equipos adentro: los equipos no entran en órdenes nuevas hasta que salgan. */
  protected cerradaConEquipos(area: FilaDeArea): boolean {
    return !area.abierta && !!area.equipos;
  }

  // --- Las ventanas ------------------------------------------------------------------------------

  protected abrir(ventana: Ventana): void {
    this.foco.recordar();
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
    const abierta = this.ventana();
    this.ventana.set(null);
    // Si quien la abrió ya no está —el aviso de «tiene equipos» se fue porque ya no los tiene—, lo dicho
    // del resultado; si no hay nada dicho, «Cerrar» de esa fila, o su nombre en un área cerrada (QA,
    // 2026-12-18): nunca el body.
    const deLaFila =
      abierta && abierta.tipo !== 'editar'
        ? [
            `[data-acciones="${abierta.area.id}"] [data-cerrar-area]`,
            `[data-area="${abierta.area.id}"] a`,
          ]
        : [];
    this.foco.devolver(quienAbrioSigue, ['[data-resultado]', ...deLaFila]);
  }

  protected alPasar(resultado: ResultadoDePasar): void {
    this.avisoDeArea.set(null);
    this.hecho.set('');
    this.resultado.set(resultado);
    this.cerrarVentana(resultado.quedan > 0);
  }
}

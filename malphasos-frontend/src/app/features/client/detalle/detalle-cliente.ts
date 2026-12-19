import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  Injector,
  input,
  signal,
} from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ClienteApi } from '../cliente-api';
import { SedeApi } from '../sede-api';
import { UbicacionApi } from '../../location/ubicacion-api';
import { EquipoApi } from '../../equipment/equipo-api';
import { nombreCompleto, PersonaApi } from '../../person/persona-api';
import { VentanaNuevaPersona } from '../../person/nueva/ventana-nueva-persona';
import { Sesion } from '../../../core/auth/sesion';
import { fechaCorta } from '../../../core/fechas';
import { conteoDe, contar } from '../conteos';
import { Contacto, ETIQUETA_DE_IDENTIFICACION, TipoIdentificacion } from '../../../core/api/tipos';
import { detallesDe, traducirError } from '../../../core/errores/traducir';
import { Icono } from '../../../shared/icono/icono';
import { VentanaEditarCliente } from './ventana-editar-cliente';
import { VentanaNuevaSede } from './ventana-nueva-sede';
import { VentanaContactosEnDocumentos } from './ventana-contactos-en-documentos';

/**
 * Un cliente con todo lo suyo: sus datos, sus correos y sus telefonos.
 *
 * <p>Es la pantalla que faltaba para que el listado sirviera de algo: hasta ahora se podia crear un
 * cliente y verlo en una fila, y nada mas. Cierra la otra mitad de RF-08.
 *
 * <p>Y sus sedes, que es por donde se entra a las areas de servicio y a los equipos: la ficha del
 * cliente es la raiz de todo lo que cuelga de el.
 *
 * <p><b>Rehecha el 2026-10-11 con el rediseño</b> —la maqueta «A-Cliente»— y <b>otra vez el
 * 2026-12-18</b> (cambio 10 de la revisión antes de producción, maquetas «Cliente» y «Cliente-Movil»),
 * como la ficha de una persona: cabecera con filo de tinta y cuatro cajas de cifras; la franja de tinta
 * «En los documentos», con los teléfonos y correos que se imprimen y «Escoger contactos» (cambio 9); las
 * sedes en tarjetas, y los supervisores y el contacto con botones sin borde y con icono. Un solo rojo a la
 * vez: «Editar cliente», hasta que algo de la ficha se abre y el rojo pasa a eso. No cambia datos ni
 * permisos.
 *
 * <p>Las cifras salen de los dos resúmenes del servidor, sumados en {@link contar}.
 *
 * <p><b>El identificador entra por la ruta como una senal de entrada</b>, no leyendo el snapshot del
 * router. Asi, navegar de un cliente a otro sin destruir el componente vuelve a consultar en vez de
 * quedarse mostrando el anterior.
 */
@Component({
  selector: 'app-detalle-cliente',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    NgTemplateOutlet,
    Icono,
    VentanaEditarCliente,
    VentanaNuevaSede,
    VentanaContactosEnDocumentos,
    VentanaNuevaPersona,
  ],
  templateUrl: './detalle-cliente.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DetalleCliente {
  /** Lo inyecta el router con `withComponentInputBinding`; el nombre debe coincidir con el de la ruta. */
  readonly id = input.required<string>();

  private readonly api = inject(ClienteApi);
  private readonly router = inject(Router);
  private readonly anfitrion = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  protected readonly cliente = this.api.detalle(this.id);

  /**
   * La ventana abierta sobre la ficha, si hay una: «Editar cliente» y «Nueva sede» (2026-12-09),
   * «Escoger contactos» y el alta de un supervisor con el cliente ya puesto (2026-12-18).
   */
  protected readonly ventana = signal<Ventana>(null);
  private devolverFocoA: HTMLElement | null = null;

  /** Lo que la ventana dice arriba, porque tapa la ficha: de qué cliente se trata, con sus siglas. */
  protected readonly delCliente = computed(() => {
    const datos = this.cliente.data();

    return [datos?.razonSocial, datos?.sigla].filter(Boolean).join(' · ');
  });

  protected abrirVentana(cual: Exclude<Ventana, null>): void {
    const activo = document.activeElement;
    this.devolverFocoA = activo instanceof HTMLElement && activo !== document.body ? activo : null;
    this.ventana.set(cual);
  }

  protected cerrarVentana(): void {
    this.ventana.set(null);
    this.devolverFocoA?.focus();
  }
  protected readonly sedes = inject(SedeApi).listarDe(this.id);
  private readonly sesion = inject(Sesion);
  /** Sin {@code location.read} —el supervisor del cliente— no se piden: responderían 403 (2026-11-02). */
  private readonly paises = inject(UbicacionApi).listarPaises(
    computed(() => this.sesion.puede('location.read')),
  );

  /**
   * Quien edita el cliente y quien lo retira, con la autoridad que el servidor exige a cada cosa. El
   * supervisor de un cliente solo lee: no se le ofrece lo que el servidor le rechazaría
   * (2026-10-26, pedido por el usuario). Escoger los contactos de los documentos es editar el cliente
   * (V76): {@code client.write}.
   */
  protected readonly editaCliente = computed(() => this.sesion.puede('client.write'));
  protected readonly retiraCliente = computed(() => this.sesion.puede('client.delete'));
  protected readonly veEquipos = computed(() => this.sesion.puede('equipment.read'));
  protected readonly vePersonas = computed(() => this.sesion.puede('person.read'));
  protected readonly registraPersonas = computed(() => this.sesion.puede('person.write'));
  private readonly resumenDeSedes = inject(SedeApi).resumen(this.id);
  private readonly equipos = inject(EquipoApi).conteoPorArea(this.id, this.veEquipos);
  private readonly ciudades = inject(UbicacionApi).listarCiudades(
    computed(() => this.sesion.puede('location.read')),
  );
  private readonly personas = inject(PersonaApi).listar(this.vePersonas);

  /**
   * Las cajas de la cabecera: las mismas cifras de antes. Los equipos, solo para quien puede leerlos.
   */
  protected readonly cajas = computed(() => {
    const cifras = conteoDe(
      contar(this.resumenDeSedes.data() ?? [], this.equipos.data() ?? [], 'idCliente'),
      this.id(),
    );
    const cajas = [
      { etiqueta: 'Sedes abiertas', valor: cifras.sedes },
      { etiqueta: 'Áreas de servicio', valor: cifras.areas },
    ];

    return this.veEquipos()
      ? [
          ...cajas,
          { etiqueta: 'Equipos instalados', valor: cifras.equipos },
          { etiqueta: 'Fuera de servicio', valor: cifras.fueraDeServicio },
        ]
      : cajas;
  });

  /**
   * Los filos entre cajas. Con cuatro, en una fila desde 42rem de cabecera y de dos en dos por debajo:
   * a la izquierda de la segunda de cada fila y encima de la segunda fila. Con dos, siempre de dos en dos.
   */
  protected readonly FILOS_DE_CUATRO =
    '@max-2xl:[&:nth-child(even)]:border-l @max-2xl:[&:nth-child(n+3)]:border-t @2xl:[&:not(:first-child)]:border-l';
  protected readonly FILOS_DE_DOS = '[&:nth-child(even)]:border-l';

  /** Las sedes como tarjetas: dirección, ciudad, áreas abiertas y equipos en servicio. */
  protected readonly tarjetas = computed(() => {
    const porSede = contar(this.resumenDeSedes.data() ?? [], this.equipos.data() ?? [], 'id');
    const ciudades = new Map((this.ciudades.data() ?? []).map((c) => [c.id, c.nombre]));
    const resumen = new Map((this.resumenDeSedes.data() ?? []).map((s) => [s.id, s]));

    return (this.sedes.data() ?? [])
      .slice()
      .sort((a, b) => Number(b.estadoActivo) - Number(a.estadoActivo))
      .map((sede) => {
        const conteo = conteoDe(porSede, sede.id);

        return {
          id: sede.id!,
          nombre: sede.nombre ?? '',
          abierta: !!sede.estadoActivo,
          direccion: `Calle ${sede.calle} · Carrera ${sede.carrera} · N.º ${sede.numero}`,
          ciudad: ciudades.get(sede.idCiudad ?? '') ?? '',
          // Una sede cerrada no cuenta en las cifras, pero su tarjeta sí dice cuántas áreas tenía.
          areas: sede.estadoActivo
            ? conteo.areas
            : (resumen.get(sede.id)?.areas ?? []).filter((a) => a.abierta).length,
          equipos: conteo.equipos,
          ultimoServicio: fechaCorta(conteo.ultimoServicio),
        };
      });
  });

  /**
   * Los supervisores con nombre y cargo, que vienen con el cliente (2026-11-02). Son quienes entran
   * a ver lo de este cliente y aprueban sus órdenes (V53, 2026-11-01): hasta entonces eran los
   * representantes, que solo entraban a ver.
   */
  protected readonly supervisores = computed(() => {
    // El nombre viene con el cliente (2026-11-02): su propio supervisor lo lee sin person.read.
    return (this.cliente.data()?.supervisores ?? []).map((supervisor) => ({
      id: supervisor.idPersona ?? '',
      nombre: supervisor.nombre ?? 'Supervisor',
      cargo: supervisor.cargo ?? null,
    }));
  });

  /**
   * Los correos y los teléfonos vigentes, que son los únicos que se pueden retirar, cada uno diciendo si
   * sale en los documentos.
   *
   * <p>El servidor devuelve también los retirados, con {@code estadoActivo} en falso, y la ficha los
   * pintaba igual que a los demás: un correo quitado seguía en la lista y quitarlo otra vez no hacía nada
   * visible (2026-12-11). Un contacto retirado no le dice nada a quien mira la ficha.
   *
   * <p>Los que salen los dice el servidor —{@code correosEnDocumentos} y {@code telefonosEnDocumentos}:
   * los escogidos o, si nadie escogió esa clase, los dos primeros vigentes (V72, V76)— y no se deducen
   * aquí, para que la ficha no pueda contradecir a los documentos.
   */
  protected readonly correos = computed(() =>
    conSalida(this.cliente.data()?.correos, this.cliente.data()?.correosEnDocumentos),
  );
  protected readonly telefonos = computed(() =>
    conSalida(this.cliente.data()?.telefonos, this.cliente.data()?.telefonosEnDocumentos),
  );

  /**
   * La franja «En los documentos»: lo que se imprime hoy de cada clase y por qué. Alguien escogió una
   * clase si alguno de sus vigentes trae {@code enDocumentos}.
   */
  protected readonly enDocumentos = computed(() => {
    const valores = (contactos: readonly ConSalida[]) =>
      contactos.filter((contacto) => contacto.sale).map((contacto) => contacto.valor ?? '');
    const escogio = (contactos: readonly ConSalida[]) =>
      contactos.some((contacto) => contacto.enDocumentos);
    const telefonos = escogio(this.telefonos());
    const correos = escogio(this.correos());

    return {
      telefonos: valores(this.telefonos()).join(' · ') || 'Sin teléfonos',
      correos: valores(this.correos()).join(' · ') || 'Sin correos',
      porque:
        telefonos && correos
          ? 'Los escogió alguien.'
          : telefonos
            ? 'Los teléfonos los escogió alguien; de los correos salen los dos primeros registrados.'
            : correos
              ? 'Los correos los escogió alguien; de los teléfonos salen los dos primeros registrados.'
              : 'Nadie los ha escogido: salen los dos primeros registrados.',
    };
  });

  /**
   * Quién puede cambiar los supervisores: hace falta escribir sobre el cliente y poder leer personas,
   * porque nombrar es elegir a alguien de una lista.
   */
  protected readonly nombraSupervisores = computed(
    () => this.sesion.puede('client.write') && this.vePersonas(),
  );

  /**
   * A quién se puede nombrar: los supervisores activos que aún no lo son de este cliente. El servidor
   * rechaza a cualquier otro tipo —un ingeniero aprobaría su propio trabajo—, así que ofrecerlo solo
   * llevaría a un error.
   */
  protected readonly candidatos = computed(() => {
    const ya = new Set(this.supervisores().map((s) => s.id));

    return (this.personas.data() ?? [])
      .filter(
        (p) =>
          p.tipoPersona === 'SUPERVISOR' &&
          p.estadoActivo !== false &&
          !!p.identificador &&
          !ya.has(p.identificador),
      )
      .map((p) => ({ id: p.identificador!, nombre: nombreCompleto(p) }))
      .sort((a, b) => a.nombre.localeCompare(b.nombre, 'es'));
  });

  protected readonly nombramiento = this.api.nombrarSupervisor();
  protected readonly cambioDeCargo = this.api.cambiarCargoDeSupervisor();
  protected readonly retiroDeSupervisor = this.api.retirarSupervisor();
  protected readonly supervisorElegido = inject(FormBuilder).nonNullable.control('', [
    Validators.required,
  ]);
  protected readonly cargoNuevo = inject(FormBuilder).nonNullable.control('', [
    Validators.maxLength(80),
  ]);

  /**
   * Lo que está abierto en la ficha, si hay algo (2026-12-18, como en la ficha de una persona): confirmar
   * el retiro, añadir un correo o un teléfono, o cambiar el cargo de un supervisor. Uno a la vez: abrir
   * uno cierra el que hubiera. Mientras algo está abierto, «Editar cliente» pasa de rojo a suave.
   */
  protected readonly abierto = signal<Abierto>(null);

  /** De quién se está cambiando el cargo, o nulo. Uno a la vez: el campo es uno solo. */
  protected readonly editandoCargoDe = signal<string | null>(null);
  protected readonly cargoEditado = inject(FormBuilder).nonNullable.control('', [
    Validators.maxLength(80),
  ]);

  protected readonly baja = this.api.retirar();
  protected readonly altaDeCorreo = this.api.agregarCorreo();
  protected readonly bajaDeCorreo = this.api.quitarCorreo();
  protected readonly altaDeTelefono = this.api.agregarTelefono();
  protected readonly bajaDeTelefono = this.api.quitarTelefono();

  /** El formulario de un contacto nuevo. Uno por tipo: escribir un correo no pisa un telefono. */
  protected readonly correoNuevo = inject(FormBuilder).nonNullable.control('', [
    Validators.required,
    Validators.email,
  ]);
  protected readonly telefonoNuevo = inject(FormBuilder).nonNullable.control('', [
    Validators.required,
  ]);

  protected readonly mensajeDeError = computed(() =>
    traducirError(
      this.cliente.error() ??
        this.baja.error() ??
        this.nombramiento.error() ??
        this.cambioDeCargo.error() ??
        this.retiroDeSupervisor.error() ??
        this.altaDeCorreo.error() ??
        this.bajaDeCorreo.error() ??
        this.altaDeTelefono.error() ??
        this.bajaDeTelefono.error(),
    ),
  );

  /** Hay algo que decir solo si algo fallo de verdad. */
  protected readonly hayError = computed(
    () =>
      this.cliente.isError() ||
      this.baja.isError() ||
      this.nombramiento.isError() ||
      this.cambioDeCargo.isError() ||
      this.retiroDeSupervisor.isError() ||
      this.altaDeCorreo.isError() ||
      this.bajaDeCorreo.isError() ||
      this.altaDeTelefono.isError() ||
      this.bajaDeTelefono.isError(),
  );

  protected readonly detalles = computed(() =>
    detallesDe(this.altaDeCorreo.error() ?? this.altaDeTelefono.error() ?? this.cliente.error()),
  );

  /**
   * El pais en palabras, distinguiendo <b>«no tiene» de «no se pudo resolver»</b>.
   *
   * <p>Las dos cosas se veian igual y no son lo mismo: el grupo {@code clients} no tiene
   * {@code location.read}, de modo que para esos usuarios el catalogo responde 403 y decir «sin
   * especificar» seria afirmar que el cliente no tiene pais cuando si lo tiene.
   */
  protected readonly pais = computed(() => {
    const id = this.cliente.data()?.idPais;

    if (!id) {
      return 'Sin especificar';
    }

    return this.paises.data()?.find((p) => p.id === id)?.nombre ?? 'No disponible';
  });

  protected etiqueta(tipo: TipoIdentificacion | undefined): string {
    return tipo ? ETIQUETA_DE_IDENTIFICACION[tipo] : '';
  }

  /** Abre {@code que} y cierra lo que hubiera abierto: un solo rojo a la vez. */
  protected abrir(que: Exclude<Abierto, null>): void {
    if (que === 'correo') {
      this.correoNuevo.reset();
    }
    if (que === 'telefono') {
      this.telefonoNuevo.reset();
    }
    if (que !== 'cargo') {
      this.editandoCargoDe.set(null);
    }
    this.abierto.set(que);
    // El botón que lo abrió desaparece o se apaga: el foco va a lo primero de lo que se abrió.
    this.enfocar(PRIMERO_DE[que]);
  }

  /** Cierra lo abierto y devuelve el foco al botón que lo abrió. */
  protected cerrar(): void {
    const que = this.abierto();
    const deQuien = this.editandoCargoDe();

    this.abierto.set(null);
    this.editandoCargoDe.set(null);
    if (que === 'cargo' && deQuien) {
      this.enfocar(`[data-cambiar-cargo="${deQuien}"]`);
    } else if (que && que !== 'cargo') {
      this.enfocar(QUIEN_ABRE[que]);
    }
  }

  /**
   * Al llegar la respuesta de un guardado, cierra lo que lo mandó solo si sigue abierto: mientras decía
   * «Añadiendo…» se pudo abrir otra cosa —confirmar el retiro del cliente, otro cargo— y cerrarla sería
   * cerrar lo que el usuario está mirando.
   */
  private cerrarSiSigueAbierto(que: Exclude<Abierto, null>, deQuien?: string): void {
    if (this.abierto() === que && (!deQuien || this.editandoCargoDe() === deQuien)) {
      this.cerrar();
    }
  }

  protected agregarCorreo(): void {
    if (this.altaDeCorreo.isPending()) {
      return;
    }
    if (this.correoNuevo.invalid) {
      this.correoNuevo.markAsTouched();

      return;
    }

    this.altaDeCorreo.mutate(
      { id: this.id(), valor: this.correoNuevo.value },
      { onSuccess: () => this.cerrarSiSigueAbierto('correo') },
    );
  }

  protected agregarTelefono(): void {
    if (this.altaDeTelefono.isPending()) {
      return;
    }
    if (this.telefonoNuevo.invalid) {
      this.telefonoNuevo.markAsTouched();

      return;
    }

    this.altaDeTelefono.mutate(
      { id: this.id(), valor: this.telefonoNuevo.value },
      { onSuccess: () => this.cerrarSiSigueAbierto('telefono') },
    );
  }

  protected nombrar(): void {
    if (this.supervisorElegido.invalid || this.cargoNuevo.invalid) {
      this.supervisorElegido.markAsTouched();
      this.cargoNuevo.markAsTouched();

      return;
    }

    this.nombramiento.mutate(
      { id: this.id(), idPersona: this.supervisorElegido.value, cargo: this.cargoNuevo.value },
      {
        onSuccess: () => {
          this.supervisorElegido.reset();
          this.cargoNuevo.reset();
        },
      },
    );
  }

  protected editarCargo(supervisor: { id: string; cargo: string | null }): void {
    this.cargoEditado.setValue(supervisor.cargo ?? '');
    this.editandoCargoDe.set(supervisor.id);
    this.abierto.set('cargo');
    this.enfocar(PRIMERO_DE.cargo);
  }

  protected guardarCargo(): void {
    const idPersona = this.editandoCargoDe();
    if (!idPersona || this.cargoEditado.invalid || this.cambioDeCargo.isPending()) {
      return;
    }

    this.cambioDeCargo.mutate(
      { id: this.id(), idPersona, cargo: this.cargoEditado.value },
      { onSuccess: () => this.cerrarSiSigueAbierto('cargo', idPersona) },
    );
  }

  protected retirarSupervisor(idPersona: string): void {
    this.retiroDeSupervisor.mutate({ id: this.id(), idPersona });
  }

  protected quitarCorreo(idContacto: string): void {
    this.bajaDeCorreo.mutate({ id: this.id(), idContacto });
  }

  protected quitarTelefono(idContacto: string): void {
    this.bajaDeTelefono.mutate({ id: this.id(), idContacto });
  }

  protected retirar(): void {
    if (this.baja.isPending()) {
      return;
    }
    this.baja.mutate(this.id(), {
      // Se vuelve al listado: quedarse en la ficha de alguien a quien se acaba de retirar invita a
      // seguir editandolo.
      onSuccess: () => void this.router.navigate(['/clientes']),
    });
  }

  /** Lleva el foco a {@code selector} en cuanto la plantilla lo pinte. */
  private enfocar(selector: string): void {
    afterNextRender(
      () => this.anfitrion.nativeElement.querySelector<HTMLElement>(selector)?.focus(),
      { injector: this.injector },
    );
  }
}

/** Las ventanas que se abren sobre la ficha. */
type Ventana = 'editar' | 'sede' | 'contactos' | 'supervisor' | null;

/** Lo que puede estar abierto en la ficha misma: uno a la vez. */
type Abierto = 'retirar' | 'correo' | 'telefono' | 'cargo' | null;

/** Lo primero de cada cosa que se abre, que es donde va el foco al abrirla. */
const PRIMERO_DE: Readonly<Record<Exclude<Abierto, null>, string>> = {
  retirar: '[data-confirmar-retiro]',
  correo: '#correoNuevo',
  telefono: '#telefonoNuevo',
  cargo: '[data-cargo-editado]',
};

/** El botón que abre cada cosa, que es adonde vuelve el foco al cerrarla. */
const QUIEN_ABRE: Readonly<Record<Exclude<Abierto, null | 'cargo'>, string>> = {
  retirar: '[data-retirar-cliente]',
  correo: '[data-anadir-correo]',
  telefono: '[data-anadir-telefono]',
};

/** Un contacto vigente, con si sale hoy en los documentos. */
type ConSalida = Contacto & { readonly sale: boolean };

function conSalida(
  contactos: readonly Contacto[] | undefined,
  enDocumentos: readonly string[] | undefined,
): ConSalida[] {
  const salen = new Set(enDocumentos ?? []);

  return (contactos ?? [])
    .filter((contacto) => contacto.estadoActivo !== false)
    .map((contacto) => ({ ...contacto, sale: salen.has(contacto.id ?? '') }));
}

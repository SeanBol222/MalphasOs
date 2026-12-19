import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { debounceTime, distinctUntilChanged, map } from 'rxjs';
import { ClienteApi } from '../cliente-api';
import { Sesion } from '../../../core/auth/sesion';
import {
  ConsultaDeClientes,
  ETIQUETA_DE_IDENTIFICACION,
  FilaDeResumenDeClientes,
  SituacionDeCliente,
} from '../../../core/api/tipos';
import { traducirError } from '../../../core/errores/traducir';
import { fechaCorta } from '../../../core/fechas';
import { AlLlegar } from '../../../shared/al-llegar/al-llegar';
import { Buscador, Opcion, opcionesDe } from '../../../shared/buscador/buscador';
import { UbicacionApi } from '../../location/ubicacion-api';
import { nombreCompleto, PersonaApi } from '../../person/persona-api';
import { VentanaNuevoCliente } from './ventana-nuevo-cliente';
import { Icono } from '../../../shared/icono/icono';

/** Cuántos clientes trae cada tanda: los primeros al abrir y otros tantos al bajar (2026-12-04). */
export const TAMANO_DE_TANDA = 15;

/** Lo que espera el buscador antes de preguntar: una petición por palabra, no por tecla. */
export const ESPERA_DEL_BUSCADOR_MS = 300;

/**
 * Los clientes registrados, con lo que tienen: sedes, ciudades, equipos y el último servicio. Cierra la
 * mitad de lectura de RF-08.
 *
 * <p><b>Rehecha el 2026-10-11 con el rediseño</b> —la maqueta «A-Clientes»— y <b>otra vez el
 * 2026-12-04</b>: hasta entonces pedía los clientes enteros con sus contactos, las sedes con todas sus
 * áreas, los equipos de cada área y las 1350 ciudades, y lo sumaba aquí. Ahora lo cuenta el servidor
 * —{@code GET /clients/overview}—, que además busca y pagina, y la lista se recorre bajando, de
 * {@link TAMANO_DE_TANDA} en {@link TAMANO_DE_TANDA}, como Equipos.
 *
 * <p><b>Y como Equipos desde el 2026-12-06</b> (diseño aprobado por el usuario): recuadros que dicen
 * cuántos clientes tienen equipos fuera de servicio, cuántos llevan un año sin servicio y cuántos no
 * tienen equipos, y filtran al pulsarlos; el buscador grande con un panel de filtros —ciudad, supervisor,
 * activos o retirados— cuyas fichas se quitan una a una; tarjetas en un teléfono, y «Nuevo cliente» en
 * una ventana. Los números de los recuadros vienen en la misma respuesta del listado.
 *
 * <p>Los equipos los cuenta el servidor solo para quien puede leerlos, y sin {@code equipment.read} ni sus
 * columnas ni los recuadros salen. Las listas de ciudades y de supervisores se piden al abrir el panel por
 * primera vez, y solo a quien puede leerlas.
 */
@Component({
  selector: 'app-lista-clientes',
  imports: [
    RouterLink,
    ReactiveFormsModule,
    AlLlegar,
    NgTemplateOutlet,
    Buscador,
    VentanaNuevoCliente,
    Icono,
  ],
  templateUrl: './lista-clientes.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ListaClientes {
  private readonly sesion = inject(Sesion);

  /**
   * Quien da de alta clientes, que no es quien solo los consulta: el supervisor de un cliente ve
   * el suyo y no tiene un «Nuevo cliente» que el servidor le rechazaría (2026-10-26).
   */
  protected readonly creaClientes = computed(() => this.sesion.puede('client.write'));
  protected readonly veEquipos = computed(() => this.sesion.puede('equipment.read'));
  protected readonly filtraPorCiudad = computed(() => this.sesion.puede('location.read'));
  protected readonly filtraPorSupervisor = computed(() => this.sesion.puede('person.read'));

  protected readonly buscador = new FormControl('', { nonNullable: true });
  protected readonly ciudad = new FormControl('', { nonNullable: true });
  protected readonly supervisor = new FormControl('', { nonNullable: true });

  private readonly texto = toSignal(
    this.buscador.valueChanges.pipe(
      debounceTime(ESPERA_DEL_BUSCADOR_MS),
      map((valor) => valor.trim()),
      distinctUntilChanged(),
    ),
    { initialValue: '' },
  );
  private readonly idCiudad = toSignal(this.ciudad.valueChanges, { initialValue: '' });
  private readonly idSupervisor = toSignal(this.supervisor.valueChanges, { initialValue: '' });
  protected readonly retirados = signal(false);

  /** El recuadro elegido; ninguno es «Todos». */
  protected readonly situacion = signal<SituacionDeCliente | null>(null);

  private readonly consulta = computed<ConsultaDeClientes>(() => ({
    q: this.texto() || undefined,
    retirados: this.retirados() || undefined,
    idCiudad: this.idCiudad() || undefined,
    idSupervisor: this.idSupervisor() || undefined,
    situacion: this.situacion() ?? undefined,
    tamano: TAMANO_DE_TANDA,
  }));

  protected readonly listado = inject(ClienteApi).resumen(this.consulta);

  private readonly ultima = computed(() => this.listado.data()?.pages.at(-1));

  /**
   * Los recuadros. Sus números vienen con el listado y no cambian al elegir uno: dicen cuántos clientes
   * hay de cada situación con la búsqueda y los filtros puestos.
   */
  protected readonly recuadros = computed(() => {
    const cuantos = this.ultima()?.situaciones;

    return [
      { situacion: null, etiqueta: 'Todos', corta: 'Todos', numero: cuantos?.todos },
      {
        situacion: 'FUERA_DE_SERVICIO',
        etiqueta: 'Con equipos fuera de servicio',
        corta: 'Fuera de servicio',
        numero: cuantos?.fueraDeServicio,
      },
      {
        situacion: 'SIN_SERVICIO_UN_ANIO',
        etiqueta: 'Sin servicio en un año',
        corta: 'Sin servicio 1 año',
        numero: cuantos?.sinServicioUnAnio,
      },
      {
        situacion: 'SIN_EQUIPOS',
        etiqueta: 'Sin equipos',
        corta: 'Sin equipos',
        numero: cuantos?.sinEquipos,
      },
    ] as const;
  });

  /** Si el panel de filtros está desplegado, y si se abrió alguna vez: entonces se piden sus listas. */
  protected readonly filtrosAbiertos = signal(false);
  private readonly panelUsado = signal(false);

  private readonly ciudades = inject(UbicacionApi).listarCiudades(
    computed(() => this.filtraPorCiudad() && this.panelUsado()),
  );
  private readonly personas = inject(PersonaApi).listar(
    computed(() => this.filtraPorSupervisor() && this.panelUsado()),
  );

  protected readonly opcionesDeCiudad = computed(() => ordenadas(opcionesDe(this.ciudades.data())));

  /** Los supervisores activos: el API publica las personas, no «los supervisores». */
  protected readonly opcionesDeSupervisor = computed<readonly Opcion[]>(() =>
    ordenadas(
      (this.personas.data() ?? [])
        .filter((persona) => persona.tipoPersona === 'SUPERVISOR' && persona.estadoActivo)
        .map((persona) => ({ id: persona.identificador!, etiqueta: nombreCompleto(persona) })),
    ),
  );

  /** Las tandas traídas, una detrás de otra. */
  protected readonly filas = computed(() =>
    (this.listado.data()?.pages ?? []).flatMap((pagina) => pagina.filas ?? []).map(aFila),
  );
  protected readonly total = computed(() => this.ultima()?.total ?? 0);

  /** «30 de 108»: cuántos hay a la vista. */
  protected readonly rango = computed(() => `${this.filas().length} de ${this.total()}`);
  protected readonly faltan = computed(() => Math.max(this.total() - this.filas().length, 0));
  protected readonly TAMANO_DE_TANDA = TAMANO_DE_TANDA;

  protected readonly filtrando = computed(
    () =>
      !!(this.texto() || this.idCiudad() || this.idSupervisor()) ||
      this.situacion() !== null ||
      this.retirados(),
  );

  /**
   * Sin ningún cliente activo que ver, y sin buscar: no es que la búsqueda no encuentre, es que no hay
   * clientes, o que a esta cuenta no le han asignado ninguno.
   */
  protected readonly sinClientes = computed(
    () => !this.filtrando() && this.ultima()?.totales?.clientes === 0,
  );

  /** «108 clientes activos · 184 sedes · 3006 equipos instalados», de todos los que se pueden ver. */
  protected readonly resumen = computed(() => {
    const totales = this.ultima()?.totales;
    const clientes = totales?.clientes ?? 0;
    const sedes = totales?.sedes ?? 0;
    const partes = [
      `${clientes} ${clientes === 1 ? 'cliente activo' : 'clientes activos'}`,
      `${sedes} ${sedes === 1 ? 'sede' : 'sedes'}`,
    ];
    if (this.veEquipos() && totales?.equipos != null) {
      const equipos = totales.equipos;
      partes.push(`${equipos} ${equipos === 1 ? 'equipo instalado' : 'equipos instalados'}`);
    }

    return partes.join(' · ');
  });

  /** Las fichas de lo que el panel tiene puesto, cada una con lo que la quita. */
  protected readonly fichas = computed(() => {
    const fichas: { clave: string; etiqueta: string }[] = [];
    if (this.idCiudad()) {
      const ciudad = this.opcionesDeCiudad().find((c) => c.id === this.idCiudad());
      fichas.push({ clave: 'ciudad', etiqueta: `Ciudad: ${ciudad?.etiqueta ?? '…'}` });
    }
    if (this.idSupervisor()) {
      const persona = this.opcionesDeSupervisor().find((p) => p.id === this.idSupervisor());
      fichas.push({ clave: 'supervisor', etiqueta: `Supervisor: ${persona?.etiqueta ?? '…'}` });
    }
    if (this.retirados()) {
      fichas.push({ clave: 'retirados', etiqueta: 'Clientes: retirados' });
    }

    return fichas;
  });

  protected readonly mensajeDeError = computed(() => traducirError(this.listado.error()));

  // Cambiar un filtro empieza otra lista desde su primera tanda sin que nada lo pida: cada búsqueda es
  // una consulta aparte, con sus propias tandas.

  protected elegirSituacion(situacion: SituacionDeCliente | null): void {
    this.situacion.set(situacion);
  }

  protected verRetirados(si: boolean): void {
    this.retirados.set(si);
  }

  protected alternarFiltros(): void {
    this.panelUsado.set(true);
    this.filtrosAbiertos.update((abiertos) => !abiertos);
  }

  protected quitar(clave: string): void {
    if (clave === 'ciudad') this.ciudad.setValue('');
    if (clave === 'supervisor') this.supervisor.setValue('');
    if (clave === 'retirados') this.retirados.set(false);
  }

  /** Quita lo del panel: ciudad, supervisor y los retirados. El buscador y el recuadro se quedan. */
  protected quitarFiltros(): void {
    this.ciudad.setValue('');
    this.supervisor.setValue('');
    this.retirados.set(false);
  }

  protected limpiar(): void {
    this.buscador.setValue('');
    this.quitarFiltros();
    this.situacion.set(null);
  }

  /** La ventana de «Nuevo cliente», y lo que tenía el foco al abrirla para devolvérselo. */
  protected readonly creando = signal(false);
  private devolverFocoA: HTMLElement | null = null;

  protected abrirAlta(): void {
    const activo = document.activeElement;
    this.devolverFocoA = activo instanceof HTMLElement && activo !== document.body ? activo : null;
    this.creando.set(true);
  }

  protected cerrarAlta(): void {
    this.creando.set(false);
    this.devolverFocoA?.focus();
  }

  /**
   * La tanda siguiente, si queda alguna. El aviso de llegar al final puede repetirse antes de que la
   * consulta diga que ya está pidiendo: {@code cancelRefetch: false} hace que las repetidas no hagan nada.
   */
  protected verMas(): void {
    if (this.listado.hasNextPage()) {
      void this.listado.fetchNextPage({ cancelRefetch: false });
    }
  }
}

/** Por nombre, sin distinguir tildes ni mayúsculas. */
function ordenadas(opciones: readonly Opcion[]): readonly Opcion[] {
  return [...opciones].sort((a, b) =>
    a.etiqueta.localeCompare(b.etiqueta, 'es', { sensitivity: 'base' }),
  );
}

function aFila(cliente: FilaDeResumenDeClientes) {
  const equipos = cliente.equipos ?? 0;
  const fuera = cliente.fueraDeServicio ?? 0;

  return {
    id: cliente.id!,
    /** Un retirado va en gris, con la palabra «Retirado»: solo aparecen pidiendo los retirados. */
    activo: cliente.estadoActivo !== false,
    sigla: cliente.sigla ?? '',
    razonSocial: cliente.razonSocial ?? '',
    documento: cliente.documento ?? '',
    tipoDocumento: cliente.tipoIdentificacion
      ? ETIQUETA_DE_IDENTIFICACION[cliente.tipoIdentificacion]
      : '',
    ciudades: (cliente.ciudades ?? []).join(' · ') || '—',
    sedes: cliente.sedes ?? 0,
    equipos,
    fuera,
    /** Lo que dice debajo del número de equipos: en negrita si hay alguno fuera de servicio. */
    estadoDeEquipos: fuera
      ? `${fuera} fuera de servicio`
      : equipos
        ? 'Todos en servicio'
        : 'Sin equipos',
    ultimoServicio: fechaCorta(cliente.ultimoServicio),
  };
}

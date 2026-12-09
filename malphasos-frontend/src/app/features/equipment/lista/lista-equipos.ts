import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { VentanaRegistrarEquipo } from './ventana-registrar-equipo';
import { NgTemplateOutlet } from '@angular/common';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { debounceTime, distinctUntilChanged, map } from 'rxjs';
import { ClienteApi } from '../../client/cliente-api';
import { Buscador, Opcion, opcionesDe } from '../../../shared/buscador/buscador';
import { CatalogoApi } from '../catalogo-api';
import { EquipoApi } from '../equipo-api';
import { Sesion } from '../../../core/auth/sesion';
import { AlLlegar } from '../../../shared/al-llegar/al-llegar';
import { traducirError } from '../../../core/errores/traducir';
import { fechaCorta } from '../../../core/fechas';
import {
  ConsultaDeEquipos,
  ETIQUETA_DE_RESULTADO,
  FilaDeResumenDeEquipos,
  ResultadoDeServicio,
} from '../../../core/api/tipos';

/**
 * Cuántas filas trae cada tanda: la primera al abrir y otra cada vez que se llega al final (2026-12-04).
 * Hasta ese día eran páginas de 25 con «Anterior» y «Siguiente».
 */
export const TAMANO_DE_PAGINA = 15;

/** Lo que espera el buscador antes de preguntar: una peticion por palabra, no por tecla. */
export const ESPERA_DEL_BUSCADOR_MS = 300;

/**
 * Todos los equipos instalados, con donde estan y como quedaron en su ultimo servicio.
 *
 * <p><b>Rehecho el 2026-10-11 con el rediseño</b> —la maqueta «A-Equipos»—. Hasta entonces la pantalla
 * pedia la lista entera de unidades y la cruzaba con cuatro listas del catalogo y una peticion por
 * area, y aun asi no podia decir cuando fue el ultimo servicio ni como quedo el equipo. Ahora lo
 * compila el servidor —{@code GET /client-equipments/overview}—, que ademas filtra y pagina: con
 * trescientos equipos, filtrar en el navegador era bajarlos todos.
 *
 * <p>El estado de cada equipo se distingue <b>por peso tipografico y un cuadro de tinta</b>, no por
 * colores nuevos: es la regla del manual de marca.
 *
 * <p><b>Se recorre bajando</b> (2026-12-04), como la lista de órdenes: llega una tanda de
 * {@link TAMANO_DE_PAGINA} y, al acercarse al final, se pide la siguiente al servidor. Aquí sí se pide por
 * tandas, y no solo se pinta, porque el servidor ya filtra, busca y cuenta: no hay nada que llevarle.
 *
 * <p><b>Rehecha el 2026-12-06 sobre la maqueta aprobada por el usuario</b>, sin tocar el servidor: arriba, un
 * recuadro por estado —Todos, Operativos, Con restricciones y Fuera de servicio— que dice cuántos hay y filtra
 * al pulsarlo; debajo, el buscador y un botón «Filtros» que despliega cliente, tipo y Activos · De baja, con
 * las fichas de lo puesto. Los números salen del mismo listado con tamaño 1, uno por estado
 * ({@link EquipoApi.recuento}); «Sin servicios» no tiene recuadro porque el servidor no sabe filtrarlo, y
 * activos y de baja no se listan juntos por lo mismo. «Registrar equipo» abre una ventana encima.
 */
@Component({
  selector: 'app-lista-equipos',
  imports: [
    RouterLink,
    ReactiveFormsModule,
    AlLlegar,
    NgTemplateOutlet,
    VentanaRegistrarEquipo,
    Buscador,
  ],
  templateUrl: './lista-equipos.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ListaEquipos {
  private readonly sesion = inject(Sesion);

  protected readonly buscador = new FormControl('', { nonNullable: true });
  protected readonly cliente = new FormControl('', { nonNullable: true });
  protected readonly tipo = new FormControl('', { nonNullable: true });

  private readonly texto = toSignal(
    this.buscador.valueChanges.pipe(
      debounceTime(ESPERA_DEL_BUSCADOR_MS),
      map((valor) => valor.trim()),
      distinctUntilChanged(),
    ),
    { initialValue: '' },
  );
  private readonly idCliente = toSignal(this.cliente.valueChanges, { initialValue: '' });
  private readonly idTipo = toSignal(this.tipo.valueChanges, { initialValue: '' });

  /** El recuadro de estado elegido; ninguno es «Todos». */
  protected readonly estado = signal<ResultadoDeServicio | null>(null);
  protected readonly dadosDeBaja = signal(false);

  /** Los filtros sin el estado: de ellos salen los números de los recuadros. */
  private readonly filtros = computed(() => ({
    q: this.texto() || undefined,
    idCliente: this.idCliente() || undefined,
    idTipoEquipo: this.idTipo() || undefined,
    dadosDeBaja: this.dadosDeBaja() || undefined,
  }));

  private readonly consulta = computed<ConsultaDeEquipos>(() => ({
    ...this.filtros(),
    resultado: this.estado() ?? undefined,
    tamano: TAMANO_DE_PAGINA,
  }));

  private readonly equipoApi = inject(EquipoApi);
  protected readonly resumen = this.equipoApi.resumen(this.consulta);

  /**
   * Cuántos hay de cada estado con los demás filtros puestos: tres peticiones de tamaño 1. «Todos» sale del
   * propio listado mientras no se filtra por estado, y solo entonces hace falta pedirlo aparte.
   */
  private readonly recuentoDe = (resultado: ResultadoDeServicio) =>
    this.equipoApi.recuento(computed(() => ({ ...this.filtros(), resultado })));
  private readonly operativos = this.recuentoDe('OPERATIVO');
  private readonly conRestricciones = this.recuentoDe('OPERATIVO_CON_RESTRICCIONES');
  private readonly fueraDeServicio = this.recuentoDe('FUERA_DE_SERVICIO');
  private readonly todos = this.equipoApi.recuento(
    this.filtros,
    computed(() => this.estado() !== null),
  );

  protected readonly recuadros = computed(() => {
    const todos =
      this.estado() === null ? this.resumen.data()?.pages.at(-1)?.total : this.todos.data();

    return [
      { estado: null, etiqueta: 'Todos', numero: todos },
      { estado: 'OPERATIVO', etiqueta: 'Operativos', numero: this.operativos.data() },
      {
        estado: 'OPERATIVO_CON_RESTRICCIONES',
        etiqueta: 'Con restricciones',
        numero: this.conRestricciones.data(),
      },
      {
        estado: 'FUERA_DE_SERVICIO',
        etiqueta: 'Fuera de servicio',
        numero: this.fueraDeServicio.data(),
      },
    ] as const;
  });

  /** Si el panel de filtros está desplegado: el mismo botón lo abre y lo cierra. */
  protected readonly filtrosAbiertos = signal(false);

  /**
   * El filtro por cliente solo se ofrece a quien puede leer clientes: un supervisor ve los suyos y
   * el filtro le sobraria, y pedir la lista sin permiso seria un 403 para nada.
   */
  protected readonly puedeFiltrarPorCliente = computed(() => this.sesion.puede('client.read'));
  protected readonly clientes = inject(ClienteApi).listar(this.puedeFiltrarPorCliente);
  protected readonly tipos = inject(CatalogoApi).listarTipos();

  /**
   * Los clientes y los tipos de los filtros en orden alfabético, sin distinguir tildes ni mayúsculas
   * (2026-12-03, pedido por el usuario): el API los da en el orden en que se crearon. Desde el
   * 2026-12-06 son las opciones de un buscador y no de un desplegable, y el orden es el de sus
   * sugerencias al escribir.
   */
  protected readonly opcionesDeCliente = computed(() =>
    ordenadas(
      (this.clientes.data() ?? [])
        .filter((c) => !!c.id && !!c.razonSocial)
        .map((c) => ({ id: c.id!, etiqueta: c.razonSocial! })),
    ),
  );
  protected readonly opcionesDeTipo = computed(() => ordenadas(opcionesDe(this.tipos.data())));

  protected readonly puedeRegistrar = computed(() => this.sesion.puede('equipment.assign'));

  /** Las tandas traídas, una detrás de otra. */
  protected readonly filas = computed(() =>
    (this.resumen.data()?.pages ?? []).flatMap((pagina) => pagina.filas ?? []).map(aFila),
  );
  protected readonly total = computed(() => this.resumen.data()?.pages.at(-1)?.total ?? 0);

  /** «312 equipos instalados», «1 equipo dado de baja»: el participio concuerda con el número. */
  protected readonly recuento = computed(() => {
    const total = this.total();
    const uno = total === 1;
    const estado = this.dadosDeBaja()
      ? uno
        ? 'dado de baja'
        : 'dados de baja'
      : uno
        ? 'instalado'
        : 'instalados';

    return `${total} ${uno ? 'equipo' : 'equipos'} ${estado}${this.filtrando() ? ' con estos filtros' : ''}`;
  });

  /** «30 de 312»: cuántas hay a la vista. */
  protected readonly rango = computed(() => `${this.filas().length} de ${this.total()}`);

  /** Las que quedan por traer; la siguiente tanda trae como mucho {@link TAMANO_DE_PAGINA}. */
  protected readonly faltan = computed(() => Math.max(this.total() - this.filas().length, 0));
  protected readonly TAMANO_DE_PAGINA = TAMANO_DE_PAGINA;

  protected readonly filtrando = computed(
    () =>
      !!(this.texto() || this.idCliente() || this.idTipo()) ||
      this.estado() !== null ||
      this.dadosDeBaja(),
  );

  /** Las fichas de lo que el panel tiene puesto, cada una con lo que la quita. */
  protected readonly fichas = computed(() => {
    const fichas: { clave: string; etiqueta: string }[] = [];
    const cliente = this.clientes.data()?.find((c) => c.id === this.idCliente());
    const tipo = this.tipos.data()?.find((t) => t.id === this.idTipo());
    if (this.idCliente()) {
      fichas.push({ clave: 'cliente', etiqueta: `Cliente: ${cliente?.razonSocial ?? '…'}` });
    }
    if (this.idTipo()) {
      fichas.push({ clave: 'tipo', etiqueta: `Tipo: ${tipo?.nombre ?? '…'}` });
    }
    if (this.dadosDeBaja()) {
      fichas.push({ clave: 'baja', etiqueta: 'Equipos: de baja' });
    }

    return fichas;
  });

  protected readonly hayError = computed(() => this.resumen.isError());
  protected readonly mensajeDeError = computed(() => traducirError(this.resumen.error()));

  // Cambiar un filtro empieza otra lista desde su primera tanda sin que nada lo pida: cada búsqueda es
  // una consulta aparte, con sus propias tandas.

  protected elegirEstado(estado: ResultadoDeServicio | null): void {
    this.estado.set(estado);
  }

  protected verDadosDeBaja(deBaja: boolean): void {
    this.dadosDeBaja.set(deBaja);
  }

  protected alternarFiltros(): void {
    this.filtrosAbiertos.update((abiertos) => !abiertos);
  }

  protected quitar(clave: string): void {
    if (clave === 'cliente') this.cliente.setValue('');
    if (clave === 'tipo') this.tipo.setValue('');
    if (clave === 'baja') this.dadosDeBaja.set(false);
  }

  /** Quita lo del panel: cliente, tipo y los de baja. El buscador y el estado se quedan. */
  protected quitarFiltros(): void {
    this.cliente.setValue('');
    this.tipo.setValue('');
    this.dadosDeBaja.set(false);
  }

  /** La ventana de registrar, y lo que tenía el foco al abrirla para devolvérselo. */
  protected readonly registrando = signal(false);
  private devolverFocoA: HTMLElement | null = null;

  protected abrirRegistro(): void {
    const activo = document.activeElement;
    this.devolverFocoA = activo instanceof HTMLElement && activo !== document.body ? activo : null;
    this.registrando.set(true);
  }

  protected cerrarRegistro(): void {
    this.registrando.set(false);
    this.devolverFocoA?.focus();
  }

  /**
   * La tanda siguiente, si queda alguna. El aviso de llegar al final puede repetirse antes de que la
   * consulta diga que ya está pidiendo, y por defecto cada llamada cancelaría la anterior y saldría otra
   * petición por la misma página: {@code cancelRefetch: false} hace que las repetidas no hagan nada.
   */
  protected verMas(): void {
    if (this.resumen.hasNextPage()) {
      void this.resumen.fetchNextPage({ cancelRefetch: false });
    }
  }

  protected limpiar(): void {
    this.buscador.setValue('');
    this.cliente.setValue('');
    this.tipo.setValue('');
    this.estado.set(null);
    this.dadosDeBaja.set(false);
  }
}

/** Por nombre, sin distinguir tildes ni mayúsculas. */
function ordenadas(opciones: readonly Opcion[]): readonly Opcion[] {
  return [...opciones].sort((a, b) =>
    a.etiqueta.localeCompare(b.etiqueta, 'es', { sensitivity: 'base' }),
  );
}

/** Como se pinta el resultado: peso tipografico y un cuadro, del mas leve al mas grave. */
const ASPECTO_DEL_RESULTADO: Readonly<
  Record<ResultadoDeServicio | 'NINGUNO', { peso: string; cuadro: string }>
> = {
  NINGUNO: { peso: 'font-normal', cuadro: 'bg-transparent' },
  OPERATIVO: { peso: 'font-medium', cuadro: 'bg-transparent' },
  OPERATIVO_CON_RESTRICCIONES: { peso: 'font-bold', cuadro: 'bg-neutral-500' },
  FUERA_DE_SERVICIO: { peso: 'font-extrabold', cuadro: 'bg-ink' },
};

function aFila(fila: FilaDeResumenDeEquipos) {
  const resultado = fila.resultado ?? 'NINGUNO';

  return {
    id: fila.id!,
    numeroHojaVida: fila.numeroHojaVida || '—',
    // «HV-ISI-DFBAEC»: el comienzo en gris y el UUID del equipo destacado (V68).
    prefijo: (fila.numeroHojaVida ?? '').replace(/[^-]*$/, ''),
    uid: fila.numeroHojaVida ? fila.numeroHojaVida.replace(/^.*-/, '') : '—',
    tipo: fila.tipoEquipo ?? '',
    modelo: [fila.marca, fila.modelo].filter(Boolean).join(' · '),
    serie: fila.serie ?? '',
    cliente: fila.cliente ?? 'Cliente no disponible',
    lugar: [fila.sede, fila.areaServicio].filter(Boolean).join(' · '),
    idArea: fila.idAreaServicio,
    ultimoServicio: fechaCorta(fila.ultimoServicio),
    resultado: fila.resultado ? ETIQUETA_DE_RESULTADO[fila.resultado] : 'Sin servicios',
    ...ASPECTO_DEL_RESULTADO[resultado],
    deBaja: !fila.estadoActivo,
    // El borde de la tarjeta del teléfono: rojo si está fuera de servicio, gris sin servicios.
    borde:
      resultado === 'FUERA_DE_SERVICIO'
        ? 'border-l-accent-700'
        : resultado === 'NINGUNO'
          ? 'border-l-neutral-300'
          : 'border-l-ink',
  };
}

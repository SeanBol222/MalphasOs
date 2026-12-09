import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  linkedSignal,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { NgTemplateOutlet } from '@angular/common';
import { Buscador, Opcion } from '../../../shared/buscador/buscador';
import { VentanaProgramarOrden } from './ventana-programar-orden';
import { PersonaApi } from '../../person/persona-api';
import { ReporteApi } from '../../report/reporte-api';
import { OrdenApi } from '../orden-api';
import { Sesion } from '../../../core/auth/sesion';
import {
  ETIQUETA_DE_ESTADO,
  ETIQUETA_DE_PERIODICIDAD,
  ETIQUETA_DE_TIPO_DE_SERVICIO,
  OrdenDeTrabajo,
  TIPOS_DE_SERVICIO,
  TipoDeServicio,
} from '../../../core/api/tipos';
import { desdeIso, fechaCorta } from '../../../core/fechas';
import { normalizar } from '../../../core/texto';
import { traducirError } from '../../../core/errores/traducir';
import { esperaAprobacion } from '../aprobacion';
import { AlLlegar } from '../../../shared/al-llegar/al-llegar';

/** Cuántas filas se pintan de una vez: las primeras al abrir y otras tantas al bajar (2026-12-04). */
export const TANDA = 15;

/** Lo que filtra cada recuadro. */
type Filtro = 'TODAS' | 'POR_HACER' | 'SIN_INGENIERO' | 'POR_APROBAR' | 'EJECUTADAS';

/**
 * Los recuadros, desde el 2026-12-06 (diseño aprobado por el usuario): eran botones con su cuenta, y
 * «Anuladas» era uno más. Ahora las anuladas se ven desde el panel de filtros, y entra «Sin ingeniero»,
 * en rojo: una orden por hacer que nadie va a hacer. Lo que cuentan es lo que pasa los demás filtros.
 */
const FILTROS: readonly { clave: Filtro; etiqueta: string }[] = [
  { clave: 'TODAS', etiqueta: 'Todas' },
  { clave: 'POR_HACER', etiqueta: 'Por hacer' },
  { clave: 'SIN_INGENIERO', etiqueta: 'Sin ingeniero' },
  // V54 (2026-11-02): las ejecutadas que el supervisor del cliente aún no aprueba. Solo para quien aprueba.
  { clave: 'POR_APROBAR', etiqueta: 'Por aprobar' },
  { clave: 'EJECUTADAS', etiqueta: 'Ejecutadas' },
];

/**
 * «Por hacer» junta las creadas y las que están en ejecución: lo que todavía pide trabajo. «Sin
 * ingeniero», las de esas que no tienen a nadie. «Por aprobar» lo dice el servidor, que sabe cuáles
 * tienen aprobación: aquí solo se cruza la lista. Que estén anuladas o no lo decide el panel, antes.
 */
function cumple(orden: OrdenDeTrabajo, filtro: Filtro, porAprobar: ReadonlySet<string>): boolean {
  switch (filtro) {
    case 'POR_APROBAR':
      return porAprobar.has(orden.id!);
    case 'TODAS':
      return true;
    case 'EJECUTADAS':
      return orden.estadoEjecucion === 'EJECUTADA';
    case 'POR_HACER':
      return orden.estadoEjecucion !== 'EJECUTADA';
    case 'SIN_INGENIERO':
      return orden.estadoEjecucion !== 'EJECUTADA' && !orden.idIngeniero;
  }
}

const DIA_DE_LA_SEMANA = new Intl.DateTimeFormat('es-CO', { weekday: 'long' });

/** Las columnas por las que se puede ordenar la tabla (2026-10-27). */
export type Columna =
  'numero' | 'fecha' | 'cliente' | 'servicio' | 'ingeniero' | 'reportes' | 'estado';

/** Ascendente o descendente. */
export type Sentido = 'asc' | 'desc';

/** El orden del estado cuando se ordena por él: lo que pide trabajo primero, lo anulado al final. */
const RANGO_DE_ESTADO: Readonly<Record<string, number>> = {
  CREADA: 0,
  EN_EJECUCION: 1,
  EJECUTADA: 2,
  ANULADA: 3,
};

/**
 * Las órdenes de trabajo: lo que hay que hacer, lo que se está haciendo y lo que falta para darlo por
 * hecho.
 *
 * <p><b>Rehecha el 2026-10-16 sobre la maqueta «A-Órdenes»</b>, aprobada ese día. Abre en «Por hacer»
 * —creadas y en ejecución—, que es la pregunta con la que se llega, y las ordena de la más próxima a la
 * más lejana; las ya hechas o anuladas, de la más reciente hacia atrás.
 *
 * <p><b>Cada fila dice cuánto falta para ejecutarla</b>: «3 de 5 cerrados». Desde el 2026-10-14 una
 * orden no se ejecuta con reportes abiertos, y esa columna es la misma cuenta. La compila el servidor
 * en una consulta para todas —{@code GET /reports/progress}—, porque pedir los reportes orden por orden
 * eran N consultas para pintar una tabla.
 *
 * <p><b>Cada columna se puede ordenar, en los dos sentidos</b> (2026-10-27, pedido por el usuario):
 * pulsar su cabecera ordena por ella y volver a pulsarla invierte el sentido, con una flecha que lo
 * dice. Mientras no se pulse ninguna rige el orden de arriba, por fecha. Se ordena aquí y no en el
 * servidor porque la lista ya está entera aquí, y los filtros también se aplican aquí.
 *
 * <p>Cliente, sede e ingeniero llegan con su nombre dentro de cada orden (2026-12-04). Las personas se
 * piden solo para el filtro de ingeniero, que distingue por la cédula a dos que se llaman igual. El
 * ingeniero exige {@code person.read}, que el grupo de clientes no tiene: sin él la columna y su filtro
 * no se pintan, en lugar de pintarse vacíos.
 *
 * <p><b>Se pinta por tandas de {@link TANDA}</b> (2026-12-04): las primeras al abrir y la siguiente al
 * acercarse al final, con un botón «Ver más» que hace lo mismo al pulsarlo. Los datos llegan enteros en
 * una petición, de modo que filtros, cuentas, buscador y orden siguen sobre todas las órdenes; lo que se
 * reparte es el dibujo.
 */
@Component({
  selector: 'app-lista-ordenes',
  imports: [
    RouterLink,
    ReactiveFormsModule,
    AlLlegar,
    NgTemplateOutlet,
    Buscador,
    VentanaProgramarOrden,
  ],
  templateUrl: './lista-ordenes.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ListaOrdenes {
  private readonly sesion = inject(Sesion);

  protected readonly ordenes = inject(OrdenApi).listar();

  protected readonly veIngenieros = computed(() => this.sesion.puede('person.read'));
  private readonly leeReportes = computed(() => this.sesion.puede('report.read'));
  private readonly personas = inject(PersonaApi).listar(this.veIngenieros);
  private readonly avance = inject(ReporteApi).avancePorOrden(this.leeReportes);

  protected readonly puedeProgramar = computed(() => this.sesion.puede('work-order.write'));

  /**
   * Quien aprueba ve cuáles faltan por aprobar (V54, 2026-11-02): el filtro y, en la columna de estado,
   * si una ejecutada está aprobada. Las que faltan las da el servidor en una consulta, ya acotadas a lo
   * que la sesión ve; una ejecutada que no está en esa lista está aprobada. Las del historial, ejecutadas
   * antes de que se usara la aprobación, ni se cuentan por aprobar ni se dicen aprobadas: no lo están, y
   * nadie va a aprobarlas (2026-11-22, decidido por el usuario). El corte lo da el servidor, que ya deja
   * fuera de las pendientes lo de antes; aquí solo sirve para no llamarlo «Aprobada».
   */
  protected readonly aprueba = computed(() => this.sesion.puede('work-order.approve'));
  private readonly pendientes = inject(OrdenApi).porAprobar(this.aprueba);
  private readonly inicio = inject(OrdenApi).inicioDeLaAprobacion(this.aprueba);
  private readonly porAprobar = computed(
    () => new Set((this.pendientes.data() ?? []).map((orden) => orden.id!)),
  );

  protected readonly filtros = computed(() =>
    FILTROS.filter((f) => f.clave !== 'POR_APROBAR' || this.aprueba()),
  );
  protected readonly filtro = signal<Filtro>('POR_HACER');

  /** El orden que eligió quien mira, o nulo mientras no haya pulsado ninguna cabecera. */
  private readonly ordenElegido = signal<{ columna: Columna; sentido: Sentido } | null>(null);

  /**
   * El orden que rige: el elegido, o por fecha con el sentido del filtro —lo que falta, de lo más
   * próximo a lo más lejano; lo hecho, de lo más reciente hacia atrás—.
   */
  protected readonly orden = computed(
    () =>
      this.ordenElegido() ?? {
        columna: 'fecha' as Columna,
        sentido: (this.filtro() === 'POR_HACER' || this.filtro() === 'SIN_INGENIERO'
          ? 'asc'
          : 'desc') as Sentido,
      },
  );

  /** Pulsar la columna por la que ya se ordena invierte el sentido; otra, la pone ascendente. */
  protected ordenarPor(columna: Columna): void {
    const actual = this.orden();

    this.ordenElegido.set(
      actual.columna === columna
        ? { columna, sentido: actual.sentido === 'asc' ? 'desc' : 'asc' }
        : { columna, sentido: 'asc' },
    );
  }

  /** Las cabeceras de la tabla, en orden; la del ingeniero solo para quien puede leer personas. */
  protected readonly cabeceras = computed(() =>
    (
      [
        { columna: 'numero', etiqueta: 'Orden' },
        { columna: 'fecha', etiqueta: 'Fecha' },
        { columna: 'cliente', etiqueta: 'Cliente y sede' },
        { columna: 'servicio', etiqueta: 'Servicio' },
        { columna: 'ingeniero', etiqueta: 'Ingeniero' },
        { columna: 'reportes', etiqueta: 'Reportes' },
        { columna: 'estado', etiqueta: 'Estado' },
      ] as const
    ).filter((cabecera) => cabecera.columna !== 'ingeniero' || this.veIngenieros()),
  );

  /** Lo que la cabecera dice a un lector de pantalla: el orden se anuncia, no solo se dibuja. */
  protected ariaSort(columna: Columna): 'ascending' | 'descending' | 'none' {
    const actual = this.orden();

    return actual.columna !== columna
      ? 'none'
      : actual.sentido === 'asc'
        ? 'ascending'
        : 'descending';
  }
  protected readonly buscador = new FormControl('', { nonNullable: true });
  protected readonly cliente = new FormControl('', { nonNullable: true });
  protected readonly ingeniero = new FormControl('', { nonNullable: true });
  private readonly texto = toSignal(this.buscador.valueChanges, { initialValue: '' });
  private readonly idCliente = toSignal(this.cliente.valueChanges, { initialValue: '' });
  private readonly idIngeniero = toSignal(this.ingeniero.valueChanges, { initialValue: '' });

  /** El tipo de servicio del panel; nulo es «Todos». */
  protected readonly servicio = signal<TipoDeServicio | null>(null);
  protected readonly tiposDeServicio = TIPOS_DE_SERVICIO;
  protected readonly etiquetasDeServicio = ETIQUETA_DE_TIPO_DE_SERVICIO;

  /** Las anuladas o las vigentes: un par de botones del panel desde el 2026-12-06, y no un recuadro. */
  protected readonly anuladas = signal(false);

  /** Si el panel de filtros está desplegado: el mismo botón lo abre y lo cierra. */
  protected readonly filtrosAbiertos = signal(false);

  /** Valor del filtro de ingeniero que pide las órdenes sin nadie asignado. */
  protected readonly SIN_ASIGNAR = 'sin-asignar';

  /**
   * Los nombres los trae cada orden desde el 2026-12-04: antes se pedían todos los clientes y cada sede
   * por separado —unas 165 peticiones para 2811 órdenes— solo para nombrarlos.
   */
  private readonly nombresDeClientes = computed(() =>
    this.nombresDe((orden) => [orden.idCliente, orden.nombreCliente]),
  );
  private readonly nombresDeSedes = computed(() =>
    this.nombresDe((orden) => [orden.idSede, orden.nombreSede]),
  );
  private readonly nombresDePersonas = computed(() =>
    this.nombresDe((orden) => [orden.idIngeniero, orden.nombreIngeniero]),
  );

  /** Los clientes que tienen alguna orden, por nombre: ofrecer los demás sería ofrecer una lista vacía. */
  protected readonly opcionesDeCliente = computed<readonly Opcion[]>(() =>
    this.opciones(
      (this.ordenes.data() ?? []).map((o) => o.idCliente),
      this.nombresDeClientes(),
    ).map((o) => ({ id: o.id, etiqueta: o.nombre })),
  );

  /**
   * Los ingenieros que tienen alguna orden. Dos personas pueden llamarse igual —en desarrollo hay dos
   * «Alan Turing», una retirada— y entonces la opción lleva la cédula, o el filtro ofrecería dos
   * nombres idénticos sin forma de saber cuál es cuál.
   */
  protected readonly opcionesDeIngeniero = computed(() => {
    const cedulas = new Map(
      (this.personas.data() ?? []).map((p) => [p.identificador!, p.cedula ?? '']),
    );
    const opciones = this.opciones(
      (this.ordenes.data() ?? []).map((o) => o.idIngeniero),
      this.nombresDePersonas(),
    );
    const repetidos = new Set(
      opciones.map((o) => o.nombre).filter((nombre, i, todos) => todos.indexOf(nombre) !== i),
    );

    // «Sin asignar» es un valor más del buscador, el primero (2026-12-06).
    return [
      { id: this.SIN_ASIGNAR, etiqueta: 'Sin asignar' },
      ...opciones.map((o) => ({
        id: o.id,
        etiqueta: repetidos.has(o.nombre) ? `${o.nombre} · ${cedulas.get(o.id)}` : o.nombre,
      })),
    ] satisfies readonly Opcion[];
  });

  /**
   * Las órdenes que pasan el buscador y el panel —cliente, ingeniero, servicio y anuladas o vigentes—; el
   * recuadro se aplica después. El buscador mira también el número de la orden desde el 2026-12-06.
   */
  private readonly candidatas = computed(() => {
    const buscado = normalizar(this.texto());
    const idCliente = this.idCliente();
    const idIngeniero = this.idIngeniero();
    const servicio = this.servicio();
    const anuladas = this.anuladas();
    const clientes = this.nombresDeClientes();
    const sedes = this.nombresDeSedes();

    return (this.ordenes.data() ?? []).filter(
      (orden) =>
        !orden.estadoActivo === anuladas &&
        (!servicio || orden.tipoServicio === servicio) &&
        (!idCliente || orden.idCliente === idCliente) &&
        (!idIngeniero ||
          (idIngeniero === this.SIN_ASIGNAR
            ? !orden.idIngeniero
            : orden.idIngeniero === idIngeniero)) &&
        (!buscado ||
          normalizar(orden.numero ?? '').includes(buscado) ||
          normalizar(clientes.get(orden.idCliente!) ?? '').includes(buscado) ||
          normalizar(sedes.get(orden.idSede!) ?? '').includes(buscado)),
    );
  });

  /** Cuántas hay en cada botón, con los demás filtros puestos: es lo que se vería al pulsarlo. */
  protected readonly cuantas = computed(
    () =>
      Object.fromEntries(
        FILTROS.map((f) => [
          f.clave,
          this.candidatas().filter((o) => cumple(o, f.clave, this.porAprobar())).length,
        ]),
      ) as Record<Filtro, number>,
  );

  protected readonly filas = computed(() => {
    const filtro = this.filtro();
    const avance = new Map((this.avance.data() ?? []).map((a) => [a.idOrdenTrabajo!, a]));
    const clientes = this.nombresDeClientes();
    const sedes = this.nombresDeSedes();
    const personas = this.nombresDePersonas();
    const porAprobar = this.porAprobar();
    const desde = this.inicio.data();
    // Sin la lista de pendientes ni el corte no se sabe, y entonces no se dice: una ejecutada no se da por
    // aprobada.
    const conAprobacion = this.aprueba() && this.pendientes.isSuccess() && this.inicio.isSuccess();

    return this.candidatas()
      .filter((orden) => cumple(orden, filtro, porAprobar))
      .map((orden) => {
        const equipos = orden.equipos?.length ?? 0;
        const cerrados = Math.min(Number(avance.get(orden.id!)?.cerrados ?? 0), equipos);
        const estado = orden.estadoEjecucion;

        return {
          id: orden.id!,
          numero: orden.numero ?? '',
          fecha: fechaCorta(orden.fechaMantenimiento),
          dia: orden.fechaMantenimiento
            ? DIA_DE_LA_SEMANA.format(desdeIso(orden.fechaMantenimiento))
            : '',
          cliente: clientes.get(orden.idCliente!) ?? 'Cliente no disponible',
          sede: sedes.get(orden.idSede!) ?? 'Sede no disponible',
          servicio: orden.tipoServicio ? ETIQUETA_DE_TIPO_DE_SERVICIO[orden.tipoServicio] : '',
          cada: orden.periodicidad ? ETIQUETA_DE_PERIODICIDAD[orden.periodicidad] : '',
          ingeniero: orden.idIngeniero
            ? (personas.get(orden.idIngeniero) ?? 'No disponible')
            : 'Sin asignar',
          sinIngeniero: !orden.idIngeniero,
          reportes:
            equipos === 0
              ? 'Sin equipos'
              : estado === 'CREADA'
                ? `Sin empezar · ${equipos} ${equipos === 1 ? 'equipo' : 'equipos'}`
                : `${cerrados} de ${equipos} cerrados`,
          sinEquipos: equipos === 0,
          avance: equipos ? Math.round((cerrados / equipos) * 100) : 0,
          // La barra solo dice algo cuando la orden ha empezado: antes, todo es cero por definicion.
          conBarra: equipos > 0 && estado !== 'CREADA',
          estado: orden.estadoActivo ? (estado ? ETIQUETA_DE_ESTADO[estado] : '') : 'Anulada',
          aprobacion:
            conAprobacion &&
            orden.estadoActivo &&
            estado === 'EJECUTADA' &&
            esperaAprobacion(orden, desde)
              ? porAprobar.has(orden.id!)
                ? 'Por aprobar'
                : 'Aprobada'
              : '',
          // El manual: los estados por peso, no por colores nuevos. Lo que pide trabajo pesa mas.
          peso: !orden.estadoActivo
            ? 'font-normal'
            : estado === 'EN_EJECUCION'
              ? 'font-extrabold'
              : estado === 'CREADA'
                ? 'font-bold'
                : 'font-normal',
          // Las claves con que se ordena: lo que se ve, no el identificador.
          clave: {
            numero: orden.numero ?? '',
            fecha: orden.fechaMantenimiento ?? '',
            cliente: `${clientes.get(orden.idCliente!) ?? ''} ${sedes.get(orden.idSede!) ?? ''}`,
            servicio: `${orden.tipoServicio ? ETIQUETA_DE_TIPO_DE_SERVICIO[orden.tipoServicio] : ''} ${orden.periodicidad ? ETIQUETA_DE_PERIODICIDAD[orden.periodicidad] : ''}`,
            // Sin asignar va al final de la A a la Z: no es un nombre.
            ingeniero: orden.idIngeniero ? (personas.get(orden.idIngeniero) ?? '') : '\uffff',
            // El avance; una orden sin equipos, antes que cualquiera con ellos.
            reportes: equipos ? cerrados / equipos : -1,
            estado: RANGO_DE_ESTADO[orden.estadoActivo ? (estado ?? '') : 'ANULADA'] ?? 0,
          },
        };
      })
      .sort((a, b) => this.comparar(a.clave, b.clave));
  });

  /** Compara dos filas por la columna elegida y, a igualdad, por fecha, más antigua primero. */
  private comparar(
    a: Record<Columna, string | number>,
    b: Record<Columna, string | number>,
  ): number {
    const { columna, sentido } = this.orden();
    const valor = (x: string | number, y: string | number) =>
      typeof x === 'number' && typeof y === 'number'
        ? x - y
        : String(x).localeCompare(String(y), 'es', { sensitivity: 'base' });
    const diferencia = valor(a[columna], b[columna]);

    if (diferencia !== 0) {
      return sentido === 'asc' ? diferencia : -diferencia;
    }

    return columna === 'fecha' ? 0 : String(a.fecha).localeCompare(String(b.fecha));
  }

  /**
   * Cuántas filas se pintan (2026-12-04): una tanda al abrir, y otra cada vez que se llega al final. Con
   * 2811 órdenes, pintarlas todas al pulsar «Todas» era lo que se notaba. Vuelve a una tanda al cambiar
   * un filtro o el orden, que es empezar otra lista; no cuando se refrescan los datos por detrás.
   */
  protected readonly cuantasSePintan = linkedSignal({
    source: () => ({
      filtro: this.filtro(),
      orden: this.orden(),
      texto: this.texto(),
      cliente: this.idCliente(),
      ingeniero: this.idIngeniero(),
      servicio: this.servicio(),
      anuladas: this.anuladas(),
    }),
    computation: () => TANDA,
  });

  protected readonly filasPintadas = computed(() => this.filas().slice(0, this.cuantasSePintan()));

  /** Las que quedan por pintar; la siguiente tanda pinta como mucho {@link TANDA}. */
  protected readonly faltan = computed(() => this.filas().length - this.filasPintadas().length);

  protected readonly TANDA = TANDA;

  protected verMas(): void {
    if (this.faltan() > 0) {
      this.cuantasSePintan.update((cuantas) => cuantas + TANDA);
    }
  }

  /** Las fichas de lo que el panel tiene puesto, cada una con lo que la quita. */
  protected readonly fichas = computed(() => {
    const fichas: { clave: string; etiqueta: string }[] = [];
    if (this.idCliente()) {
      fichas.push({
        clave: 'cliente',
        etiqueta: `Cliente: ${this.nombresDeClientes().get(this.idCliente()) ?? '…'}`,
      });
    }
    if (this.idIngeniero()) {
      const ingeniero = this.opcionesDeIngeniero().find((o) => o.id === this.idIngeniero());
      fichas.push({ clave: 'ingeniero', etiqueta: `Ingeniero: ${ingeniero?.etiqueta ?? '…'}` });
    }
    const servicio = this.servicio();
    if (servicio) {
      fichas.push({
        clave: 'servicio',
        etiqueta: `Servicio: ${ETIQUETA_DE_TIPO_DE_SERVICIO[servicio]}`,
      });
    }
    if (this.anuladas()) {
      fichas.push({ clave: 'anuladas', etiqueta: 'Órdenes: anuladas' });
    }

    return fichas;
  });

  protected alternarFiltros(): void {
    this.filtrosAbiertos.update((abiertas) => !abiertas);
  }

  protected elegirServicio(servicio: TipoDeServicio | null): void {
    this.servicio.set(servicio);
  }

  /** Pasar a las anuladas empieza por todas: «Por hacer» de las anuladas no es una pregunta que se haga. */
  protected verAnuladas(si: boolean): void {
    this.anuladas.set(si);
    this.filtro.set(si ? 'TODAS' : 'POR_HACER');
  }

  protected quitar(clave: string): void {
    if (clave === 'cliente') this.cliente.setValue('');
    if (clave === 'ingeniero') this.ingeniero.setValue('');
    if (clave === 'servicio') this.servicio.set(null);
    if (clave === 'anuladas') this.verAnuladas(false);
  }

  /** Quita lo del panel. El buscador y el recuadro se quedan. */
  protected quitarFiltros(): void {
    this.cliente.setValue('');
    this.ingeniero.setValue('');
    this.servicio.set(null);
    if (this.anuladas()) this.verAnuladas(false);
  }

  /** La ventana de «Programar orden», y lo que tenía el foco al abrirla para devolvérselo. */
  protected readonly programando = signal(false);
  private devolverFocoA: HTMLElement | null = null;

  protected abrirProgramar(): void {
    const activo = document.activeElement;
    this.devolverFocoA = activo instanceof HTMLElement && activo !== document.body ? activo : null;
    this.programando.set(true);
  }

  protected cerrarProgramar(): void {
    this.programando.set(false);
    this.devolverFocoA?.focus();
  }

  protected readonly hayError = computed(() => this.ordenes.isError());
  protected readonly mensajeDeError = computed(() => traducirError(this.ordenes.error()));

  /** Identificador y nombre de lo que traen las órdenes, sin repetir. */
  private nombresDe(
    par: (orden: OrdenDeTrabajo) => [string | undefined, string | undefined],
  ): Map<string, string> {
    const nombres = new Map<string, string>();

    for (const orden of this.ordenes.data() ?? []) {
      const [id, nombre] = par(orden);

      if (id && nombre && !nombres.has(id)) {
        nombres.set(id, nombre);
      }
    }

    return nombres;
  }

  private opciones(
    ids: readonly (string | undefined)[],
    nombres: ReadonlyMap<string, string>,
  ): { id: string; nombre: string }[] {
    return [...new Set(ids.filter((id): id is string => !!id))]
      .map((id) => ({ id, nombre: nombres.get(id) ?? 'No disponible' }))
      .sort((a, b) => a.nombre.localeCompare(b.nombre, 'es'));
  }
}

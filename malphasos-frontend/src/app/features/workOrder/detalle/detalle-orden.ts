import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ClienteApi } from '../../client/cliente-api';
import { SedeApi } from '../../client/sede-api';
import { EquipoApi } from '../../equipment/equipo-api';
import { OrdenApi } from '../orden-api';
import { ReporteApi } from '../../report/reporte-api';
import { FirmaApi } from '../../person/firma-api';
import { nombreCompleto, PersonaApi } from '../../person/persona-api';
import { Sesion } from '../../../core/auth/sesion';
import {
  ETIQUETA_DE_ESTADO,
  ETIQUETA_DE_PERIODICIDAD,
  ETIQUETA_DE_RESULTADO,
  ETIQUETA_DE_TIPO_DE_SERVICIO,
  AlcanceDeFirma,
  EstadoDeEjecucion,
  ESTADOS_DE_EJECUCION,
  FilaDeResumenDeEquipos,
  ReporteDeServicio,
} from '../../../core/api/tipos';
import { fechaCorta } from '../../../core/fechas';
import { Buscador, Opcion } from '../../../shared/buscador/buscador';
import { detallesDe, traducirError } from '../../../core/errores/traducir';
import { normalizar } from '../../../core/texto';
import { guardarArchivo } from '../../../core/api/pdf';
import { LienzoDeFirma } from '../../../shared/lienzo-de-firma/lienzo-de-firma';
import { QuienEscrito, SupervisorQueRecibe } from '../../report/entrega/quien-recibe';
import { ReporteParaFirmar, VentanaDeFirma } from './ventana-de-firma';
import { PatronesDeLaVisita } from '../patrones/patrones-de-la-visita';
import { VentanaAgregarEquipos } from '../equipos/ventana-agregar-equipos';
import { VentanaPatronesDeLaOrden } from '../patrones/ventana-patrones-de-la-orden';

/**
 * Una orden de trabajo: sus datos, su alcance y su ciclo de vida.
 *
 * <p><b>El estado no se edita, se avanza.</b> Hay dos botones —iniciar y ejecutar— y cada uno aparece
 * solo cuando el estado lo permite, porque el backend comprueba lo mismo y responde «el estado no lo
 * permite» a lo demás. Un desplegable de estados invitaría a saltarse el orden.
 *
 * <p><b>Asignar el ingeniero exige otra autoridad</b> que el resto: {@code work-order.assign}, no
 * {@code work-order.write}. Es del backend y la separación es buena — repartir trabajo no es lo mismo que
 * alterarlo—, así que el selector solo se ve con ella.
 *
 * <p><b>Rehecha el 2026-10-11 con el rediseño</b> —la maqueta «A-Orden»—: cabecera con la línea de
 * estado, los equipos agrupados por área con su avance, y a un lado los datos, el ingeniero y el
 * supervisor de la orden —hasta V63, todos los del cliente; hasta V53, los encargados del sitio—. Cada equipo del alcance llega como
 * identificador, y lo que se sabe de él —tipo, modelo, hoja de vida, serie y área— sale del listado de
 * equipos pedido por esos identificadores, en una petición. Hasta ese día se cruzaba la lista entera de equipos con una petición por área.
 *
 * <p><b>Una orden ejecutada se lee de su documento</b> (2026-10-28, {@code V49}): cliente, sede, ingeniero
 * y cada equipo con su área, como eran el día que se ejecutó. Lo único que sigue en vivo es el estado de
 * cada reporte, porque un reporte cerrado se puede sustituir después, y la ficha lo avisa.
 */
@Component({
  selector: 'app-detalle-orden',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    Buscador,
    LienzoDeFirma,
    PatronesDeLaVisita,
    VentanaAgregarEquipos,
    VentanaDeFirma,
    VentanaPatronesDeLaOrden,
  ],
  templateUrl: './detalle-orden.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DetalleOrden {
  readonly id = input.required<string>();

  private readonly api = inject(OrdenApi);
  private readonly sesion = inject(Sesion);
  private readonly router = inject(Router);

  protected readonly orden = this.api.detalle(this.id);

  /** Lo que la orden era al ejecutarse. Sin él, todo se lee en vivo. */
  protected readonly documento = computed(() => this.orden.data()?.documento ?? undefined);

  /** «Congelada al ejecutarse el 28 oct 2026», o que se congeló después, con los datos de entonces. */
  protected readonly congelada = computed(() => {
    const documento = this.documento();

    if (!documento) {
      return '';
    }

    return this.orden.data()?.documentoTardio || !documento.fechaEjecucion
      ? 'Congelada después de ejecutarse, con los datos del día en que se actualizó el sistema.'
      : `Congelada al ejecutarse el ${fechaCorta(documento.fechaEjecucion)}: dice lo que era ese día.`;
  });

  protected readonly inicio = this.api.iniciar();
  protected readonly ejecucion = this.api.ejecutar();
  protected readonly anulacion = this.api.anular();
  protected readonly bajaDeEquipo = this.api.quitarEquipo();
  protected readonly asignacion = this.api.asignarIngeniero();

  private readonly clientes = inject(ClienteApi).listar();
  private readonly idsDelAlcance = computed(() =>
    (this.orden.data()?.equipos ?? []).map((equipo) => equipo.idEquipoCliente!).filter(Boolean),
  );
  private readonly resumen = inject(EquipoApi).resumenDe(this.idsDelAlcance);
  private readonly sedes = inject(SedeApi).variasPorId(
    computed(() => {
      const sede = this.orden.data()?.idSede;

      return sede ? [sede] : [];
    }),
  );
  /** Sin {@code person.read} —el supervisor del cliente— no se piden: responderían 403 (2026-11-02). */
  private readonly personas = inject(PersonaApi).listar(
    computed(() => this.sesion.puede('person.read')),
  );

  /** Los supervisores del cliente se ven con {@code client.read}: vienen en la ficha del cliente. */
  protected readonly puedeVerSupervisores = computed(() => this.sesion.puede('client.read'));

  /**
   * Los patrones de la visita (V60) se nombran con el catálogo de equipos, que pide equipment.read: sin
   * ella el resumen no se pinta, en vez de pintar identificadores.
   */
  protected readonly puedeLeerEquipos = computed(() => this.sesion.puede('equipment.read'));

  private readonly reporteApi = inject(ReporteApi);
  private readonly reportes = this.reporteApi.porOrden(this.id);
  protected readonly descarga = this.reporteApi.informesDeOrden();

  protected readonly puedeEscribir = computed(() => this.sesion.puede('work-order.write'));
  protected readonly puedeAsignar = computed(() => this.sesion.puede('work-order.assign'));

  /**
   * Un reporte cuenta lo que se hizo, y en una orden sin empezar no se ha hecho nada: desde V50 el
   * borrador de cada equipo nace al añadirlo, pero el servidor no deja escribir en él hasta que la orden
   * empieza. Aquí se avisa, para que nadie lo descubra con un 409.
   */
  protected readonly sinEmpezar = computed(
    () => this.orden.data()?.estadoEjecucion === 'CREADA' && !!this.orden.data()?.estadoActivo,
  );

  /** Mientras no se ha ejecutado, sus equipos se añaden y se quitan. */
  protected readonly cambiaDeEquipos = computed(
    () => this.orden.data()?.estadoEjecucion !== 'EJECUTADA' && !!this.orden.data()?.estadoActivo,
  );

  protected readonly confirmandoAnulacion = signal(false);
  protected readonly asignando = signal(false);

  /**
   * La ventana de «Añadir equipos» (2026-12-09, diseño aprobado por el usuario), y lo que tenía el foco
   * al abrirla para devolvérselo. Era una página aparte.
   */
  protected readonly agregandoEquipos = signal(false);
  private devolverFocoA: HTMLElement | null = null;

  protected abrirAgregarEquipos(): void {
    this.recordarFoco();
    this.agregandoEquipos.set(true);
  }

  protected cerrarAgregarEquipos(): void {
    this.agregandoEquipos.set(false);
    this.devolverFoco();
  }

  /**
   * La ventana de «Elegir patrones» (2026-12-14, pedido por el usuario), con el mismo marco y la misma
   * vuelta del foco que la de «Añadir equipos». Era la página {@code /ordenes/:id/patrones}, que sigue.
   */
  protected readonly eligiendoPatrones = signal(false);

  protected abrirPatrones(): void {
    this.recordarFoco();
    this.eligiendoPatrones.set(true);
  }

  protected cerrarPatrones(): void {
    this.eligiendoPatrones.set(false);
    this.devolverFoco();
  }

  /** Lo que tiene el foco al abrir una ventana, para devolvérselo al cerrarla. */
  private recordarFoco(): void {
    const activo = document.activeElement;
    this.devolverFocoA = activo instanceof HTMLElement && activo !== document.body ? activo : null;
  }

  /** El título de la ficha: adonde vuelve el foco si quien abrió la ventana ya no está. */
  private readonly titulo = viewChild<ElementRef<HTMLHeadingElement>>('titulo');

  /**
   * Devuelve el foco a quien abrió la ventana, si sigue en la página; si no, al título de la ficha
   * (2026-12-14). El botón desaparece si la orden se ejecuta o se anula con la ventana abierta, y hay
   * navegadores —Safari y Firefox en macOS— que no enfocan un botón al pulsarlo, de modo que no queda nadie
   * guardado: en los dos casos el foco caería en el cuerpo de la página.
   */
  private devolverFoco(): void {
    const destino = this.devolverFocoA?.isConnected
      ? this.devolverFocoA
      : this.titulo()?.nativeElement;
    this.devolverFocoA = null;
    destino?.focus();
  }

  /** Una orden de calibración: sus bloques de patrones piden la ventana más ancha. */
  protected readonly deCalibracion = computed(
    () => this.orden.data()?.tipoServicio === 'CALIBRACION',
  );

  /**
   * Lo que las dos ventanas dicen arriba, porque tapan la ficha: de qué orden, cliente y sede son los
   * equipos o los patrones.
   */
  protected readonly deLaOrden = computed(
    () => `Orden N.º ${this.orden.data()?.numero ?? ''} · ${this.cliente()} · ${this.sede()}`,
  );

  /**
   * El ingeniero elegido en el buscador.
   *
   * <p>Un {@code FormControl} y no una senal porque el buscador es un {@code ControlValueAccessor}: se
   * comunica por el control, no por una salida. Se intento con {@code (cambio)} y no existia — el
   * compilador de plantillas lo dijo, no {@code tsc}.
   */
  protected readonly ingenieroElegido = new FormControl('', { nonNullable: true });

  protected readonly cliente = computed(() => {
    const congelado = this.documento()?.cliente?.nombre;

    if (congelado) {
      return congelado;
    }

    const id = this.orden.data()?.idCliente;

    return (
      (this.clientes.data() ?? []).find((cliente) => cliente.id === id)?.razonSocial ??
      'No disponible'
    );
  });

  protected readonly sede = computed(
    () => this.documento()?.sede?.nombre ?? (this.sedes.data() ?? [])[0]?.nombre ?? 'No disponible',
  );

  protected readonly estado = computed(() => {
    const estado = this.orden.data()?.estadoEjecucion;

    return estado ? ETIQUETA_DE_ESTADO[estado] : '';
  });

  protected readonly servicio = computed(() => {
    const datos = this.orden.data();
    const etiqueta = datos?.tipoServicio ? ETIQUETA_DE_TIPO_DE_SERVICIO[datos.tipoServicio] : '';
    // La garantía es una marca del correctivo (2026-10-16): «Correctivo en garantía».
    const tipo = datos?.garantia ? `${etiqueta} en garantía` : etiqueta;
    const cada = datos?.periodicidad ? ETIQUETA_DE_PERIODICIDAD[datos.periodicidad] : '';

    return cada ? `${tipo} · ${cada}` : tipo;
  });

  /**
   * Solo se puede iniciar una orden creada, y ejecutar una en ejecución; las dos, activas. Lo mismo
   * comprueba el backend. Ejecutar no miraba si estaba anulada, y una anulada en ejecución ofrecía
   * «Marcar como ejecutada» y el aviso de lo que faltaba para hacerlo (2026-12-03).
   */
  protected readonly puedeIniciar = computed(
    () => this.orden.data()?.estadoEjecucion === 'CREADA' && !!this.orden.data()?.estadoActivo,
  );
  protected readonly puedeEjecutar = computed(
    () =>
      this.orden.data()?.estadoEjecucion === 'EN_EJECUCION' && !!this.orden.data()?.estadoActivo,
  );

  /**
   * Cuántos equipos no tienen aún su reporte cerrado. El servidor no deja ejecutar la orden mientras
   * queden (2026-10-14), así que el botón se desactiva y lo dice, en vez de ofrecer un 409.
   */
  protected readonly reportesPendientes = computed(() => this.totalDeEquipos() - this.cerrados());

  /**
   * Los informes se descargan juntos, con el resumen y el cronograma de la orden, cuando todos los equipos
   * tienen su reporte cerrado (2026-10-31), con la orden ejecutada o no: lo mismo exige el servidor.
   */
  protected readonly puedeDescargarInformes = computed(
    () => this.totalDeEquipos() > 0 && this.reportesPendientes() === 0,
  );

  /** El ingeniero asignado, con nombre. Sin él, la orden está programada y no repartida. */
  protected readonly ingeniero = computed(() => {
    const congelado = this.documento()?.ingeniero;

    if (congelado) {
      return congelado;
    }

    if (!this.orden.data()?.idIngeniero) {
      return '';
    }

    // El nombre viene con la orden (2026-11-02): quien la lee no siempre puede leer personas.
    return this.orden.data()?.nombreIngeniero ?? 'No disponible';
  });

  /**
   * Los ingenieros a los que se puede repartir el trabajo.
   *
   * <p>Se filtran por tipo de persona: el API no publica «los ingenieros», publica las personas. Es la
   * misma ausencia de siempre, y aquí se nota porque una lista de todas las personas incluiría a los
   * supervisores del cliente, que no ejecutan mantenimientos.
   */
  protected readonly opcionesDeIngeniero = computed<readonly Opcion[]>(() =>
    (this.personas.data() ?? [])
      .filter((persona) => persona.tipoPersona === 'ENGINEER' && persona.estadoActivo)
      .map((persona) => ({ id: persona.identificador!, etiqueta: nombreCompleto(persona) })),
  );

  /** Los pasos del estado, en orden: la línea de la cabecera. */
  protected readonly pasos = computed(() => {
    const actual = this.orden.data()?.estadoEjecucion;
    const indice = ESTADOS_DE_EJECUCION.indexOf(actual as EstadoDeEjecucion);

    return ESTADOS_DE_EJECUCION.map((estado, i) => ({
      etiqueta: `${i + 1} · ${ETIQUETA_DE_ESTADO[estado]}`,
      hecho: i < indice,
      actual: i === indice,
    }));
  });

  protected readonly programada = computed(() => fechaCorta(this.orden.data()?.fechaMantenimiento));

  /**
   * El alcance, agrupado por área: qué equipos toca esta orden, qué es cada uno y cómo va su reporte.
   *
   * <p>El reporte que cuenta es <b>el vivo</b>: la consulta trae también los retirados, porque el API
   * devuelve el historial completo de la orden. Desde V50 cada equipo de una orden viva tiene el suyo
   * —es lo que lo pone en ella— y la orden lo dice; el estado se lee de la consulta de reportes.
   *
   * <p>El área de cada equipo es la de hoy, del listado de equipos: mientras la orden no se ejecuta, sus
   * equipos no se trasladan. La de una orden ejecutada está en su documento.
   *
   * <p><b>Áreas y equipos van en orden alfabético</b> (2026-11-20, pedido por el usuario), también en
   * una orden ejecutada: el equipo por lo que es —tipo, marca y modelo— y, a igualdad, por su hoja de
   * vida y su serie. El documento impreso conserva el orden del servidor.
   */
  protected readonly grupos = computed(() => {
    const resumen = new Map((this.resumen.data()?.filas ?? []).map((fila) => [fila.id, fila]));
    const reportes = new Map(
      (this.reportes.data() ?? [])
        .filter((reporte) => reporte.estadoActivo)
        .map((reporte) => [reporte.idEquipoCliente, reporte]),
    );
    const grupos = new Map<string, { area: string; equipos: EquipoDelAlcance[] }>();
    const documento = this.documento();

    if (documento) {
      // Ya ordenados por el servidor: área, hoja de vida y serie.
      for (const equipo of documento.equipos ?? []) {
        const reporte = reportes.get(equipo.id);
        const area = equipo.area ?? AREA_NO_DISPONIBLE;
        const grupo = grupos.get(area) ?? { area, equipos: [] };
        // Se puede sustituir un reporte cerrado después de ejecutar (decidido el 2026-10-28): el
        // documento conserva el número de entonces, y la ficha dice que ya no es el vigente.
        const sustituido =
          !!equipo.numeroReporte && !!reporte?.numero && reporte.numero !== equipo.numeroReporte;

        grupo.equipos.push({
          id: equipo.id!,
          nombre: [equipo.tipo, equipo.marca, equipo.modelo].filter(Boolean).join(' '),
          detalle: [
            equipo.numeroHojaVida,
            equipo.serie ? `Serie ${equipo.serie}` : '',
            sustituido ? 'Su reporte se sustituyó después de ejecutarla' : '',
          ]
            .filter(Boolean)
            .join(' · '),
          deBaja: false,
          idReporte: reporte?.id,
          ...delReporte(reporte),
        });
        grupos.set(area, grupo);
      }

      return alfabeticos([...grupos.values()]);
    }

    for (const equipo of this.orden.data()?.equipos ?? []) {
      const fila = resumen.get(equipo.idEquipoCliente!);
      const reporte = reportes.get(equipo.idEquipoCliente!);
      const clave = fila?.idAreaServicio ?? '';
      const grupo = grupos.get(clave) ?? {
        area: fila?.areaServicio ?? AREA_NO_DISPONIBLE,
        equipos: [],
      };

      grupo.equipos.push({
        id: equipo.idEquipoCliente!,
        ...describir(fila),
        idReporte: equipo.idReporteServicio ?? reporte?.id,
        ...delReporte(reporte),
      });
      grupos.set(clave, grupo);
    }

    return alfabeticos([...grupos.values()]);
  });

  /** Lo escrito en el buscador de equipos de la orden. */
  protected readonly busqueda = signal('');
  /** El buscador se despliega con la lupa; cerrado no ocupa sitio. */
  protected readonly buscadorAbierto = signal(false);
  private readonly campoDeBusqueda = viewChild<ElementRef<HTMLInputElement>>('campoDeBusqueda');

  /** Al desplegarse, el cursor va al campo: quien pulsa la lupa es para escribir. */
  private readonly enfocarAlAbrir = effect(() => this.campoDeBusqueda()?.nativeElement.focus());

  /** Cerrar el buscador borra lo buscado: un filtro que no se ve no puede seguir escondiendo equipos. */
  protected alternarBuscador(): void {
    if (this.buscadorAbierto()) {
      this.busqueda.set('');
    }

    this.buscadorAbierto.update((abierto) => !abierto);
  }

  /**
   * Lo que el buscador deja ver (2026-12-03, pedido por el usuario): en una orden con cientos de
   * equipos, encontrar uno por su área, su tipo, su marca, su serie o su hoja de vida. Si lo buscado está
   * en el nombre del área, el área sale entera; si no, solo los equipos que lo llevan. Sin distinguir
   * tildes ni mayúsculas. Solo esconde: el avance y los conteos siguen siendo de la orden entera.
   */
  protected readonly gruposVisibles = computed(() => {
    const buscado = normalizar(this.busqueda());

    if (!buscado) {
      return this.grupos();
    }

    return this.grupos()
      .map((grupo) =>
        normalizar(grupo.area).includes(buscado)
          ? grupo
          : {
              ...grupo,
              equipos: grupo.equipos.filter((equipo) =>
                normalizar(`${equipo.nombre} ${equipo.detalle}`).includes(buscado),
              ),
            },
      )
      .filter((grupo) => grupo.equipos.length > 0);
  });

  protected readonly totalDeEquipos = computed(
    () => this.documento()?.equipos?.length ?? this.orden.data()?.equipos?.length ?? 0,
  );
  protected readonly cerrados = computed(
    () =>
      this.grupos()
        .flatMap((grupo) => grupo.equipos)
        .filter((equipo) => equipo.cerrado).length,
  );
  protected readonly avance = computed(() =>
    this.totalDeEquipos() ? Math.round((this.cerrados() / this.totalDeEquipos()) * 100) : 0,
  );

  // ---------------------------------------------------------------------------
  // La firma de quien recibe, desde la orden (2026-12-15, maqueta «Orden-Firmas»)
  // ---------------------------------------------------------------------------

  /**
   * Quien recibe firma en la orden, no en cada reporte (D1): un reporte, un área o la orden entera, y solo
   * lo cerrado (D2). Una orden anulada, o una cuenta sin {@code report.write}, no enseña ningún botón de
   * firmar; el servidor tampoco lo dejaría.
   */
  protected readonly puedeFirmar = computed(
    () => this.sesion.puede('report.write') && !!this.orden.data()?.estadoActivo,
  );

  /** La franja y los conteos por área, desde que la orden empieza: antes no hay nada cerrado. */
  protected readonly muestraFirmas = computed(
    () => this.totalDeEquipos() > 0 && this.orden.data()?.estadoEjecucion !== 'CREADA',
  );

  /**
   * Cuántos hay firmados, por firmar y por cerrar en toda la orden. Cuenta la lista de la orden, no lo que
   * deje ver el buscador: filtrar no cambia qué se firma. Un borrador de antes que ya tiene firma cuenta como
   * por cerrar, como en el servidor: bloquea su área y la orden hasta cerrarse, y entonces sale firmado.
   */
  protected readonly firmas = computed(() =>
    contarFirmas(this.grupos().flatMap((grupo) => grupo.equipos)),
  );

  /** Lo mismo por área, con el nombre del área como clave: el buscador puede esconder parte de ella. */
  protected readonly firmasPorArea = computed(
    () => new Map(this.grupos().map((grupo) => [grupo.area, contarFirmas(grupo.equipos)])),
  );

  protected readonly fecha = fechaCorta;
  protected readonly cuantosReportes = (n: number) => (n === 1 ? '1 reporte' : `${n} reportes`);

  /** Qué se está firmando: la orden, un área por su nombre o un equipo por su identificador. */
  protected readonly firmando = signal<{ alcance: AlcanceDeFirma; clave: string } | null>(null);
  /** Lo que dice la franja tras firmar: cuántos reportes cubrió la firma. */
  protected readonly firmaHecha = signal('');

  /** Los reportes que cubre la firma que se está dando, de la lista de la orden y vivos. */
  protected readonly reportesParaFirmar = computed<ReporteParaFirmar[]>(() => {
    const firmando = this.firmando();
    if (!firmando) {
      return [];
    }
    const grupos = this.grupos();
    const equipos =
      firmando.alcance === 'ORDEN'
        ? grupos.flatMap((grupo) => grupo.equipos)
        : firmando.alcance === 'AREA'
          ? (grupos.find((grupo) => grupo.area === firmando.clave)?.equipos ?? [])
          : grupos.flatMap((grupo) => grupo.equipos).filter((e) => e.id === firmando.clave);

    return equipos.filter(porFirmar).map((equipo) => ({
      id: equipo.idReporte!,
      equipo: equipo.nombre,
      numero: equipo.numeroReporte ?? '',
      resultado: equipo.resultado ? ETIQUETA_DE_RESULTADO[equipo.resultado] : '',
      recibe: equipo.recibe,
    }));
  });

  /**
   * Cuántos faltan por cerrar en el alcance de la firma abierta (R4): la ventana apaga su botón si tras un
   * 409 la lista recargada trae alguno, en vez de repetir el mismo 409.
   */
  protected readonly porCerrarEnLaFirma = computed(() => {
    const firmando = this.firmando();
    if (!firmando || firmando.alcance === 'REPORTE') {
      return 0;
    }

    return firmando.alcance === 'ORDEN'
      ? this.firmas().porCerrar
      : (this.firmasPorArea().get(firmando.clave)?.porCerrar ?? 0);
  });

  /** Ese grupo no es un área: no lleva «Firmar el área» (R5). */
  protected readonly areaNoDisponible = AREA_NO_DISPONIBLE;

  /** «Orden N.º 5D31F0 · Urgencias», con el área, el equipo o la sede. */
  protected readonly antetituloDeLaFirma = computed(() => {
    const firmando = this.firmando();
    const numero = `Orden N.º ${this.orden.data()?.numero ?? ''}`;
    if (!firmando) {
      return numero;
    }
    if (firmando.alcance === 'ORDEN') {
      return `${numero} · ${this.sede()}`;
    }
    if (firmando.alcance === 'AREA') {
      return `${numero} · ${firmando.clave}`;
    }
    const equipo = this.grupos()
      .flatMap((grupo) => grupo.equipos)
      .find((e) => e.id === firmando.clave);

    return `${numero} · ${equipo?.nombre ?? ''}`;
  });

  /** Cualquier supervisor del cliente puede recibir, no solo el de la orden (V55). */
  protected readonly supervisoresQueReciben = computed<SupervisorQueRecibe[]>(() =>
    this.supervisoresDelCliente().filter((supervisor) => !!supervisor.id),
  );

  protected abrirFirma(alcance: AlcanceDeFirma, clave = ''): void {
    this.recordarFoco();
    this.firmaHecha.set('');
    this.firmando.set({ alcance, clave });
  }

  protected cerrarFirma(): void {
    this.firmando.set(null);
    this.devolverFoco();
  }

  /** El título de la franja de firmas: adonde va el foco tras firmar, junto a lo que se firmó. */
  private readonly tituloDeFirmas = viewChild<ElementRef<HTMLHeadingElement>>('tituloDeFirmas');

  /**
   * Tras firmar, el foco va a la franja y no al botón que abrió la ventana: ese botón desaparece en cuanto
   * llega la lista recargada —el reporte o el área ya están firmados—, y el foco caería en el vacío.
   */
  protected alFirmar(cuantos: number): void {
    this.firmaHecha.set(
      cuantos === 1
        ? 'Quien recibe firmó 1 reporte.'
        : `Quien recibe firmó ${cuantos} reportes con una sola firma.`,
    );
    this.firmando.set(null);
    this.devolverFocoA = null;
    this.tituloDeFirmas()?.nativeElement.focus();
  }

  /**
   * Quién supervisa al cliente de la orden, con su cargo: quien la revisa y la aprueba (V53,
   * 2026-11-01). Hasta entonces la ficha mostraba a los encargados de la sede y de las áreas que la
   * orden tocaba, que salieron con V53.
   */
  protected readonly supervisoresDelCliente = computed(() => {
    const idCliente = this.orden.data()?.idCliente;
    const cliente = (this.clientes.data() ?? []).find((c) => c.id === idCliente);

    // El nombre viene con el cliente (2026-11-02): el supervisor que lee su orden no tiene person.read.
    return (cliente?.supervisores ?? []).map(({ idPersona, nombre, cargo }) => ({
      id: idPersona ?? '',
      nombre: nombre ?? 'Nombre no disponible',
      cargo: cargo ?? null,
    }));
  });

  /**
   * El supervisor de la orden (V63, 2026-12-03): el único que la aprueba y el que imprime su informe, y no
   * todos los del cliente. El nombre viene con la orden; el cargo, con el cliente, si se puede leer.
   */
  protected readonly supervisorDeLaOrden = computed(() => {
    const orden = this.orden.data();

    if (!orden?.idSupervisor) {
      return null;
    }

    const delCliente = this.supervisoresDelCliente().find((s) => s.id === orden.idSupervisor);

    return {
      id: orden.idSupervisor,
      nombre: orden.nombreSupervisor ?? delCliente?.nombre ?? 'Nombre no disponible',
      cargo: delCliente?.cargo ?? null,
    };
  });

  /**
   * Se cambia mientras la orden no esté ejecutada, y una ejecutada sin supervisor lo recibe una vez —la
   * misma regla del servidor—. Y solo si hay a quién más poner.
   */
  protected readonly puedeCambiarSupervisor = computed(() => {
    const orden = this.orden.data();
    const actual = this.supervisorDeLaOrden();

    return (
      this.puedeEscribir() &&
      !!orden?.estadoActivo &&
      (orden.estadoEjecucion !== 'EJECUTADA' || !actual) &&
      this.supervisoresDelCliente().some((s) => s.id !== actual?.id)
    );
  });

  protected readonly cambiandoSupervisor = signal(false);
  protected readonly supervisorElegido = new FormControl('', { nonNullable: true });
  protected readonly encargo = this.api.encargarSupervisor();

  protected encargar(): void {
    const idSupervisor = this.supervisorElegido.value;

    if (!idSupervisor) {
      return;
    }

    this.encargo.mutate(
      { id: this.id(), idSupervisor },
      { onSuccess: () => this.cambiandoSupervisor.set(false) },
    );
  }

  protected readonly hayError = computed(
    () =>
      this.encargo.isError() ||
      this.orden.isError() ||
      this.inicio.isError() ||
      this.ejecucion.isError() ||
      this.anulacion.isError() ||
      this.bajaDeEquipo.isError() ||
      this.asignacion.isError() ||
      this.descarga.isError(),
  );
  protected readonly mensajeDeError = computed(() =>
    traducirError(
      this.encargo.error() ??
        this.orden.error() ??
        this.inicio.error() ??
        this.ejecucion.error() ??
        this.anulacion.error() ??
        this.bajaDeEquipo.error() ??
        this.asignacion.error() ??
        this.descarga.error(),
    ),
  );

  // ---------------------------------------------------------------------------
  // La aprobación del supervisor (V54 y V55, 2026-11-02)
  // ---------------------------------------------------------------------------

  /** Se aprueba el trabajo terminado: la orden ejecutada y activa. Antes, el bloque no aparece. */
  protected readonly ejecutada = computed(
    () => this.orden.data()?.estadoEjecucion === 'EJECUTADA' && !!this.orden.data()?.estadoActivo,
  );
  protected readonly aprobacion = this.api.aprobacion(this.id, this.ejecutada);

  /** Aprobar pide {@code work-order.approve}: el supervisor desde su cuenta, el ingeniero o el administrador en sitio. */
  protected readonly aprueba = computed(() => this.sesion.puede('work-order.approve'));

  /**
   * Si quien tiene la sesión es el supervisor de la orden: entonces aprueba con su firma guardada. Otro
   * supervisor del mismo cliente no la aprueba (V63).
   */
  protected readonly soySupervisor = computed(
    () =>
      !!this.supervisorDeLaOrden() &&
      this.supervisorDeLaOrden()?.id === this.sesion.identificador(),
  );

  /**
   * La firma guardada del supervisor que tiene la sesión, que es con la que aprueba desde su cuenta. Sin
   * ella el servidor responde 409, así que se dice antes y no se ofrece el botón (2026-11-02).
   */
  private readonly miFirma = inject(FirmaApi).consultar(this.soySupervisor);
  protected readonly sinFirmaGuardada = computed(
    () => this.miFirma.isSuccess() && this.miFirma.data() === null,
  );

  protected readonly aprobacionEnSitio = this.api.aprobarEnSitio();
  protected readonly aprobacionDesdeMiCuenta = this.api.aprobarDesdeMiCuenta();
  protected readonly firmaDelRecibido = this.reporteApi.firmarRecibido();

  protected readonly tambienRecibe = new FormControl(false, { nonNullable: true });
  protected readonly trazoDeAprobacion = signal<string | null>(null);
  protected readonly faltaParaAprobar = signal('');

  /**
   * El fallo de aprobar, junto al bloque de la aprobación y no arriba de la página: desde el botón, un
   * aviso que queda fuera de la pantalla se lee como que no pasó nada (2026-11-02). Y el de la firma del
   * recibido que va detrás (R3, 2026-12-15): la orden ya quedó aprobada, y hasta entonces ese fallo no se
   * decía en ningún sitio.
   */
  protected readonly errorAlAprobar = computed(() => {
    const fallo = this.aprobacionEnSitio.error() ?? this.aprobacionDesdeMiCuenta.error();
    if (fallo) {
      return traducirError(fallo);
    }
    const delRecibido = this.firmaDelRecibido.error();

    return delRecibido
      ? `La orden quedó aprobada, pero no se firmó el recibido: ${detallesDe(delRecibido)[0] ?? traducirError(delRecibido)} Fírmelo en «Firma de quien recibe», arriba.`
      : '';
  });

  /**
   * Los reportes cerrados y activos sin la firma de quien recibe: los que «también firma el recibido»
   * firmaría (R3). Solo lo cerrado se firma desde el 2026-12-15.
   */
  protected readonly sinRecibido = computed(() =>
    (this.reportes.data() ?? []).filter(
      (r) => r.estadoActivo !== false && r.estado === 'FINALIZADO' && !r.firmadoRecibe,
    ),
  );

  /**
   * Los borradores activos de una orden ejecutada: un reporte sustituido después. Con uno, el servidor no
   * firma la orden, así que la casilla no se ofrece y se dice por qué (R3).
   */
  protected readonly borradoresVivos = computed(
    () =>
      (this.reportes.data() ?? []).filter(
        (r) => r.estadoActivo !== false && r.estado === 'BORRADOR',
      ).length,
  );

  protected readonly aprobando = computed(
    () =>
      this.aprobacionEnSitio.isPending() ||
      this.aprobacionDesdeMiCuenta.isPending() ||
      this.firmaDelRecibido.isPending(),
  );

  /** «Aprobada por Dora Gómez (Médica propietaria), desde su cuenta, el 2 nov 2026». */
  protected readonly aprobada = computed(() => {
    const aprobacion = this.aprobacion.data();

    if (!aprobacion) {
      return null;
    }

    const supervisor =
      this.supervisoresDelCliente().find((s) => s.id === aprobacion.idSupervisor) ??
      (this.supervisorDeLaOrden()?.id === aprobacion.idSupervisor
        ? this.supervisorDeLaOrden()
        : null);

    return {
      quien: supervisor?.nombre ?? 'el supervisor del cliente',
      cargo: supervisor?.cargo ?? null,
      forma: aprobacion.desdeSuCuenta ? 'desde su cuenta' : 'en sitio',
      cuando: fechaCorta(aprobacion.aprobada?.slice(0, 10)),
    };
  });

  protected alDibujarLaAprobacion(imagen: string | null): void {
    this.trazoDeAprobacion.set(imagen);
  }

  /**
   * Aprueba en sitio, y si se pidió firma también el recibido de los reportes cerrados que aún no lo
   * tengan, con la misma firma y como persona registrada (V55), nombrándolos uno a uno (R2). Son dos
   * llamadas sin transacción: si la segunda falla, la orden queda aprobada y el aviso junto al botón lo
   * dice; el recibido se firma después en la franja «Firma de quien recibe» de esta ficha.
   */
  protected aprobarEnSitio(): void {
    // Aprueba el supervisor de la orden, y solo él (V63): no se elige aquí.
    const idSupervisor = this.supervisorDeLaOrden()?.id;
    const imagen = this.trazoDeAprobacion();

    if (!idSupervisor) {
      this.faltaParaAprobar.set('La orden no tiene supervisor: escójalo antes de aprobarla.');
      return;
    }
    if (!imagen) {
      this.faltaParaAprobar.set('El supervisor tiene que dibujar su firma.');
      return;
    }
    this.faltaParaAprobar.set('');

    const sinRecibido =
      this.tambienRecibe.value && !this.borradoresVivos() ? this.sinRecibido() : [];
    this.aprobacionEnSitio.mutate(
      { id: this.id(), idSupervisor, imagen },
      {
        onSuccess: () => {
          if (sinRecibido.length) {
            this.firmaDelRecibido.mutate({
              id: sinRecibido[0].id!,
              firma: {
                idPersonaRecibe: idSupervisor,
                imagen,
                alcance: 'ORDEN',
                idsReportes: sinRecibido.map((r) => r.id!),
              },
            });
          }
        },
      },
    );
  }

  protected aprobarConMiFirma(): void {
    this.aprobacionDesdeMiCuenta.mutate(this.id());
  }

  protected descargarInformes(): void {
    this.descarga.mutate(this.id(), { onSuccess: guardarArchivo });
  }

  protected iniciar(): void {
    this.inicio.mutate(this.id());
  }

  protected ejecutar(): void {
    this.ejecucion.mutate(this.id());
  }

  protected anular(): void {
    this.anulacion.mutate(this.id(), {
      // Se vuelve al listado: quedarse en una orden anulada invita a seguir tocándola.
      onSuccess: () => void this.router.navigate(['/ordenes']),
    });
  }

  protected quitarEquipo(idEquipoCliente: string): void {
    this.bajaDeEquipo.mutate({ id: this.id(), idEquipoCliente });
  }

  protected asignar(): void {
    const idIngeniero = this.ingenieroElegido.value;

    if (!idIngeniero) {
      return;
    }

    this.asignacion.mutate(
      { id: this.id(), idIngeniero },
      { onSuccess: () => this.asignando.set(false) },
    );
  }
}

interface EquipoDelAlcance {
  readonly id: string;
  readonly nombre: string;
  readonly detalle: string;
  readonly idReporte?: string;
  readonly reporte: string;
  readonly peso: string;
  readonly cuadro: string;
  readonly cerrado: boolean;
  readonly deBaja: boolean;
  /** Cuándo firmó quien recibe; nulo mientras no firme (V39). */
  readonly firmado?: string | null;
  readonly numeroReporte?: string;
  readonly resultado?: keyof typeof ETIQUETA_DE_RESULTADO;
  /** Quien recibe escrito a mano en el reporte antes del 2026-12-15, si se escribió (R7). */
  readonly recibe?: QuienEscrito | null;
}

/** El grupo de los equipos cuya área no se pudo saber: no es un área, y no se firma como tal (R5). */
const AREA_NO_DISPONIBLE = 'Área no disponible';

/** Un reporte cerrado que falta por firmar. Un borrador nunca, aunque traiga una firma de antes. */
function porFirmar(equipo: EquipoDelAlcance): boolean {
  return !!equipo.idReporte && equipo.cerrado && !equipo.firmado;
}

/** Firmados, por firmar y por cerrar: lo que dicen la franja y la cabecera de cada área. */
function contarFirmas(equipos: readonly EquipoDelAlcance[]) {
  const firmados = equipos.filter((e) => e.cerrado && !!e.firmado).length;
  const pendientes = equipos.filter(porFirmar).length;

  return {
    total: equipos.length,
    firmados,
    porFirmar: pendientes,
    porCerrar: equipos.filter((e) => !e.cerrado).length,
  };
}

/** Lo que la fila necesita de su reporte vivo: estado, número, resultado y firma. */
function delReporte(reporte: ReporteDeServicio | undefined) {
  return {
    numeroReporte: reporte?.numero,
    resultado: reporte?.resultado,
    firmado: reporte?.firmadoRecibe ?? null,
    recibe: reporte?.recibe ?? null,
    ...estadoDelReporte(reporte?.estado, !!reporte?.firmadoRecibe),
  };
}

/** «Balanza Kern PCB 3500-2» y «HV-CDN-7A3E91 · Serie WB1240337». */
function describir(fila: FilaDeResumenDeEquipos | undefined) {
  if (!fila) {
    return { nombre: 'Equipo no disponible', detalle: '', deBaja: false };
  }

  return {
    nombre: [fila.tipoEquipo, fila.marca, fila.modelo].filter(Boolean).join(' '),
    detalle: [fila.numeroHojaVida, fila.serie ? `Serie ${fila.serie}` : '']
      .filter(Boolean)
      .join(' · '),
    deBaja: !fila.estadoActivo,
  };
}

/**
 * Cómo va el reporte de un equipo, con el peso y el cuadro de la maqueta «Orden-Firmas» (2026-12-15): pesa lo
 * que espera a alguien —el cerrado por firmar—, y el cuadro se llena al cerrar. Un borrador con una firma de
 * antes sigue siendo un borrador: se continúa y se cierra.
 */
function estadoDelReporte(estado: string | undefined, firmado: boolean) {
  if (estado === 'FINALIZADO') {
    return firmado
      ? { reporte: 'Firmado', peso: 'font-normal', cuadro: 'bg-ink', cerrado: true }
      : {
          reporte: 'Cerrado · por firmar',
          peso: 'font-bold',
          cuadro: 'bg-ink',
          cerrado: true,
        };
  }
  if (estado === 'BORRADOR') {
    return { reporte: 'Borrador', peso: 'font-normal', cuadro: 'bg-transparent', cerrado: false };
  }

  return { reporte: 'Sin reporte', peso: 'font-medium', cuadro: 'bg-transparent', cerrado: false };
}

/** Sin distinguir tildes ni mayúsculas, y «Consultorio 2» antes que «Consultorio 10». */
const ALFABETICO = new Intl.Collator('es', { sensitivity: 'base', numeric: true });

/** Las áreas por su nombre, y dentro de cada una los equipos por lo que son y luego por su serie. */
function alfabeticos(
  grupos: { area: string; equipos: EquipoDelAlcance[] }[],
): { area: string; equipos: EquipoDelAlcance[] }[] {
  return grupos
    .map((grupo) => ({
      ...grupo,
      equipos: [...grupo.equipos].sort(
        (a, b) =>
          ALFABETICO.compare(a.nombre, b.nombre) || ALFABETICO.compare(a.detalle, b.detalle),
      ),
    }))
    .sort((a, b) => ALFABETICO.compare(a.area, b.area));
}

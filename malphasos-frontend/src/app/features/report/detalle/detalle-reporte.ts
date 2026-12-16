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
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ClienteApi } from '../../client/cliente-api';
import { SedeApi } from '../../client/sede-api';
import { EquipoApi } from '../../equipment/equipo-api';
import { OrdenApi } from '../../workOrder/orden-api';
import { ReporteApi } from '../reporte-api';
import { TablaDeVerificacion } from '../verificacion/tabla-de-verificacion';
import { VentanaDelInforme } from '../documento/ventana-del-informe';
import { tipoDelEquipo } from '../tipo-del-equipo';
import { RecepcionDelEquipo } from '../recepcion/recepcion-del-equipo';
import { SupervisorQueRecibe } from '../entrega/quien-recibe';
import { CalibracionApi } from '../calibracion/calibracion-api';
import { CapturaDeCalibracion } from '../calibracion/captura-de-calibracion';
import { resumenDeConformidad, VentanaDeCierre } from '../calibracion/ventana-de-cierre';
import { Sesion } from '../../../core/auth/sesion';
import {
  EstadoDePaso,
  ETIQUETA_DE_ESTADO_AL_INGRESO,
  ETIQUETA_DE_ESTADO_DE_REPORTE,
  ETIQUETA_DE_PERIODICIDAD,
  ETIQUETA_DE_RESULTADO,
  ETIQUETA_DE_TIPO_DE_SERVICIO,
  PasoDeReporte,
  algunPatronVencido,
  verificacionesSinPatron,
  RESULTADOS_DE_SERVICIO,
  ResultadoDeServicio,
  sePuedeCerrar,
  lecturasDeLaVerificacion,
} from '../../../core/api/tipos';
import { fechaCorta, fechaIso, HOY } from '../../../core/fechas';
import { detallesDe, traducirError } from '../../../core/errores/traducir';

/**
 * Un reporte de servicio: qué se encontró, qué se hizo y cómo quedó el equipo.
 *
 * <p><b>Ningún campo es obligatorio para guardar, y dos lo son para cerrar.</b> Es deliberado y es lo
 * que hace el backend: el reporte se abre vacío al llegar al equipo y se llena a trozos mientras se
 * trabaja. Procedimientos y resultado se exigen al cerrarlo, no al escribir.
 *
 * <p><b>Cerrar es una operación, no un campo.</b> No hay desplegable de estado: hay un botón que
 * aparece cuando se puede usar, igual que iniciar y ejecutar en una orden. Y va con confirmación,
 * porque desde ahí el reporte ya no cambia — corregirlo es sustituirlo, que es justo lo que dice el
 * aviso. Desde V50 «Sustituir» lo retira y abre el borrador del mismo equipo en un solo paso, y retirar
 * un borrador es quitar su equipo de la orden.
 *
 * <p><b>Los datos que vienen de la orden no se escriben: se muestran.</b> Cliente, sede, responsables y
 * tipo de servicio salen de la orden de trabajo, que es literalmente lo que RF-11 pide —«autocompletar
 * a partir de la información registrada en la orden»— y lo que RNF-07 exige al decir que lo
 * autocompletado no se pueda editar: aquí no hay control que editar, hay una lista de datos. La única
 * fuente sigue siendo la orden, de modo que no pueden discrepar.
 *
 * <p><b>La verificación metrológica va en su propio bloque</b> y no entre los cinco campos, porque no es
 * un campo: es una tabla que el tipo del equipo dicta y que se guarda por separado, con su propia
 * llamada. Ver {@link TablaDeVerificacion}.
 *
 * <p><b>Un campo que se deja vacío se borra</b>, y eso también es del backend: manda lo que el
 * formulario muestra, de modo que vaciar una casilla en pantalla vacía el dato. La alternativa
 * —distinguir «no lo toqué» de «lo borré»— exigiría comparar contra el original en cada tecla para
 * mandar solo lo cambiado, y en un formulario que muestra todo lo que hay no tiene sentido.
 */
@Component({
  selector: 'app-detalle-reporte',
  imports: [
    CapturaDeCalibracion,
    ReactiveFormsModule,
    RecepcionDelEquipo,
    RouterLink,
    TablaDeVerificacion,
    VentanaDelInforme,
    VentanaDeCierre,
  ],
  templateUrl: './detalle-reporte.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DetalleReporte {
  readonly id = input.required<string>();

  private readonly api = inject(ReporteApi);
  private readonly sesion = inject(Sesion);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder);

  protected readonly reporte = this.api.detalle(this.id);

  // --- La calibración (lote 3, 2026-12-11) ------------------------------------------

  /**
   * Si el reporte es de calibración: lo dice el servidor con la marca {@code calibracion}, con la misma regla
   * con que rechaza sus lecturas de verificación —un borrador de una orden de calibración cuyo tipo tiene
   * plantilla lo es desde que nace—. Entonces la ficha enseña la captura de la calibración en el sitio de la
   * tabla de verificación. Los reportes de antes, con lecturas de verificación, siguen como estaban.
   */
  protected readonly esCalibracion = computed(() => !!this.reporte.data()?.calibracion);

  /** La calibración, recalculada por el servidor; la captura y el panel de cierre la leen de aquí. */
  protected readonly calibracion = inject(CalibracionApi).vista(this.id, this.esCalibracion);

  /** El tipo del equipo: de él dice el catálogo qué patrones admite cada parámetro. */
  protected readonly idTipo = computed(() => this.tipoDelReporte.tipo()?.id ?? '');

  /** El número del bloque «Cómo queda el equipo»: detrás de las condiciones y de cada parámetro. */
  protected readonly numeroDelResultado = computed(() =>
    this.esCalibracion() ? 3 + (this.calibracion.data()?.parametros?.length ?? 0) : 4,
  );

  /**
   * El resultado que se ve elegido. En un reporte de calibración los tres recuadros no van atados al
   * formulario con {@code formControlName}, porque uno de ellos se desactiva solo —«Operativo» con un punto
   * fuera del EMP— y la directiva de radio activa y desactiva los tres a la vez.
   */
  protected readonly resultadoEnPantalla = signal<string>('');

  protected elegirResultado(resultado: ResultadoDeServicio): void {
    const control = this.formulario.controls.resultado;

    control.setValue(resultado);
    control.markAsDirty();
    this.resultadoEnPantalla.set(resultado);
  }

  /** Los puntos con veredicto, los conformes y los marcados con «*», según el servidor. */
  protected readonly conformidad = computed(() => resumenDeConformidad(this.calibracion.data()));

  /**
   * Si «Operativo» se puede elegir: no con un punto fuera del EMP (D7). El servidor no deja cerrar así, y la
   * pantalla lo dice antes de que se pulse.
   */
  protected readonly operativoVetado = computed(
    () => this.esCalibracion() && !!this.calibracion.data()?.hayNoConforme,
  );

  /** Lo que se encontró, plegado en una línea cuando las dos verificaciones al ingreso están hechas. */
  protected readonly ingresoAbierto = signal(false);
  protected readonly resumenDelIngreso = computed(() => {
    const datos = this.reporte.data();
    if (!datos?.ingresoFisico?.estado || !datos.ingresoOperativo?.estado) {
      return '';
    }
    const accesorios = datos.accesorios?.length ?? 0;

    return [
      `Estructura física: ${ETIQUETA_DE_ESTADO_AL_INGRESO[datos.ingresoFisico.estado].toLowerCase()}`,
      `Estado operativo: ${ETIQUETA_DE_ESTADO_AL_INGRESO[datos.ingresoOperativo.estado].toLowerCase()}`,
      accesorios
        ? `${accesorios} ${accesorios === 1 ? 'accesorio' : 'accesorios'}`
        : 'Sin accesorios',
    ].join(' · ');
  });

  /** Lo que falta para cerrar una calibración: lo del reporte, y lo que el servidor dice de la calibración. */
  private readonly requisitosDeCalibracion = computed(() => {
    const datos = this.reporte.data();
    const calibracion = this.calibracion.data();
    const delReporte = [
      this.requisitoDelIngreso(),
      { texto: 'Procedimientos', hecho: !!datos?.procedimientos?.trim() },
      { texto: 'Resultado', hecho: !!datos?.resultado },
    ];

    if (!calibracion) {
      return [...delReporte, { texto: 'Calibración', hecho: false }];
    }
    if (calibracion.completo) {
      return [...delReporte, { texto: 'Calibración completa', hecho: true }];
    }

    return [
      ...delReporte,
      ...(calibracion.faltantes ?? []).map((falta) => ({ texto: falta, hecho: false })),
    ];
  });

  /**
   * La ventana del informe en PDF (2026-12-06, pedido por el usuario), como la de la hoja de vida. Se abre
   * desde el encabezado o desde el bloque de tinta, y al cerrarse el foco vuelve al botón que la abrió.
   */
  protected readonly documentoAbierto = signal(false);
  private devolverFocoA: HTMLElement | null = null;

  protected abrirDocumento(): void {
    this.devolverFocoA = document.activeElement as HTMLElement | null;
    this.documentoAbierto.set(true);
  }
  protected readonly subtituloDelDocumento = computed(() => {
    const numero = this.reporte.data()?.numero;

    return [this.equipo(), numero ? `N.º ${numero}` : ''].filter(Boolean).join(' · ');
  });

  protected cerrarDocumento(): void {
    this.documentoAbierto.set(false);
    this.devolverFocoA?.focus();
  }

  protected readonly guardado = this.api.llenar();
  protected readonly cierre = this.api.cerrar();
  protected readonly retiro = this.api.retirar();
  protected readonly sustitucion = this.api.sustituir();
  protected readonly marca = this.api.marcarPaso();

  // --- Los pasos del protocolo (RF-13, desde el 2026-10-10) ---------------------

  /** Los pasos del protocolo, en su orden. Vacia en un correctivo o en un reporte anterior a ellos. */
  protected readonly pasos = computed(() => this.reporte.data()?.pasos ?? []);

  /**
   * El paso al que se le esta escribiendo la nota de «no aplica», por su protocolo, y lo escrito. Desde V51
   * un paso se nombra por su protocolo: su posicion es la del catalogo, y un paso que el tipo ya no tiene
   * no la tiene.
   */
  protected readonly notaEnCurso = signal<{ idProtocolo: string; texto: string } | null>(null);

  /**
   * Sin casilla desde el 2026-12-03, pedido por el usuario: la fila entera alterna entre hecho y
   * pendiente, y bloquea «No aplica» mientras esta hecha; un «no aplica» bloquea la fila hasta deshacerlo.
   */
  protected alternarHecho(paso: PasoDeReporte): void {
    this.marcar(paso.idProtocolo!, paso.estado === 'HECHO' ? 'PENDIENTE' : 'HECHO');
  }

  /** Un paso pendiente pide la nota antes de quedar en «no aplica»; uno que ya lo esta vuelve a pendiente. */
  protected alternarNoAplica(paso: PasoDeReporte): void {
    if (paso.estado === 'NO_APLICA') {
      this.marcar(paso.idProtocolo!, 'PENDIENTE');
    } else {
      this.notaEnCurso.set({ idProtocolo: paso.idProtocolo!, texto: paso.nota ?? '' });
    }
  }

  /**
   * «No aplica» sin nota no llega al servidor, que tambien lo rechazaria: saltarse un paso del
   * protocolo queda justificado, decidido por el usuario el 2026-10-10.
   */
  protected confirmarNoAplica(): void {
    const enCurso = this.notaEnCurso();

    if (!enCurso || !enCurso.texto.trim()) {
      return;
    }

    this.marcar(enCurso.idProtocolo, 'NO_APLICA', enCurso.texto.trim(), () =>
      this.notaEnCurso.set(null),
    );
  }

  private marcar(
    idProtocolo: string,
    estado: EstadoDePaso,
    nota?: string,
    alTerminar?: () => void,
  ): void {
    this.marca.mutate(
      { id: this.id(), idProtocolo, marca: { estado, ...(nota ? { nota } : {}) } },
      { onSuccess: () => alTerminar?.() },
    );
  }

  private readonly equipos = inject(EquipoApi).listarTodos();

  // --- Lo que se autocompleta desde la orden (RF-11) ---------------------------

  private readonly orden = inject(OrdenApi).detalle(
    computed(() => this.reporte.data()?.idOrdenTrabajo ?? ''),
  );
  private readonly clientes = inject(ClienteApi).listar();
  private readonly sedes = inject(SedeApi).variasPorId(
    computed(() => {
      const sede = this.orden.data()?.idSede;

      return sede ? [sede] : [];
    }),
  );

  protected readonly puedeEscribir = computed(() => this.sesion.puede('report.write'));

  protected readonly confirmandoCierre = signal(false);
  protected readonly confirmandoRetiro = signal(false);
  protected readonly confirmandoSustitucion = signal(false);

  protected readonly RESULTADOS = RESULTADOS_DE_SERVICIO;
  protected readonly etiquetaDeResultado = ETIQUETA_DE_RESULTADO;

  protected readonly formulario = this.fb.nonNullable.group({
    fallaReportada: '',
    diagnostico: '',
    procedimientos: '',
    observaciones: '',
    causa: '',
    repuestos: '',
    resultado: '',
  });

  /**
   * Si la orden todavía no ha empezado (V50): el borrador nace al añadir el equipo, y el servidor no deja
   * escribir en él hasta que la orden empiece, porque un reporte cuenta lo que se hizo.
   */
  protected readonly ordenSinEmpezar = computed(
    () => this.orden.data()?.estadoEjecucion === 'CREADA',
  );

  /** Mientras la orden no se ha ejecutado, un borrador se puede quitar de ella con su equipo. */
  protected readonly seQuitaDeLaOrden = computed(
    () => this.orden.data()?.estadoEjecucion !== 'EJECUTADA' && !!this.orden.data()?.estadoActivo,
  );

  /**
   * Un reporte cerrado o retirado no se toca, y el formulario lo refleja desactivándose. Tampoco uno de
   * una orden sin empezar o cancelada, que es lo que el servidor rechaza en cada escritura (V50).
   *
   * <p>Se desactiva en vez de esconderse porque lo escrito sigue siendo lo que hay que leer: un reporte
   * finalizado es el documento que se entregó.
   */
  protected readonly editable = computed(
    () =>
      this.puedeEscribir() &&
      this.reporte.data()?.estado === 'BORRADOR' &&
      !!this.reporte.data()?.estadoActivo &&
      !!this.orden.data()?.estadoActivo &&
      !this.ordenSinEmpezar(),
  );

  /**
   * Si es un correctivo, que lo dice la orden y no el reporte (2026-10-14). Cambia qué se pregunta:
   * aparece la causa, y los textos de ayuda hablan de la falla. La falla y el diagnóstico fueron
   * obligatorios para cerrar hasta el 2026-10-27, cuando el usuario los quitó.
   */
  protected readonly esCorrectivo = computed(
    () => this.orden.data()?.tipoServicio === 'CORRECTIVO',
  );

  private readonly hoy = fechaIso(inject(HOY)());

  /**
   * Las lecturas que el tipo del equipo exige y las que hay guardadas, o nulo si no se exigen
   * (2026-12-06). Hasta ese día el panel dejaba la verificación fuera, y decía 100 % sin una lectura.
   */
  private readonly tipoDelReporte = tipoDelEquipo(() => this.reporte.data()?.idEquipoCliente);
  protected readonly lecturasExigidas = computed(() =>
    lecturasDeLaVerificacion(this.reporte.data(), this.tipoDelReporte.tipo()),
  );
  private readonly requisitoDeLaVerificacion = computed(() => {
    const lecturas = this.lecturasExigidas();
    if (!lecturas) {
      return [];
    }
    const palabra = lecturas.esperadas === 1 ? 'lectura' : 'lecturas';

    return [
      {
        texto: `Verificación metrológica: ${lecturas.tomadas} de ${lecturas.esperadas} ${palabra}`,
        hecho: lecturas.tomadas === lecturas.esperadas,
      },
    ];
  });

  /** Lo que el servidor exige para cerrar, verificación incluida desde el 2026-12-06. */
  protected readonly cerrable = computed(() =>
    this.esCalibracion()
      ? this.requisitosDeCalibracion().every((requisito) => requisito.hecho)
      : sePuedeCerrar(this.reporte.data(), this.hoy) &&
        this.requisitoDeLaVerificacion().every((requisito) => requisito.hecho),
  );

  /** Las lecturas guardadas que se salen de su tolerancia. Las que no tienen tolerancia no cuentan. */
  protected readonly noConformes = computed(
    () =>
      (this.reporte.data()?.lecturas ?? []).filter((lectura) => lectura.conforme === false).length,
  );

  /**
   * El requisito de los patrones, solo si hay lecturas guardadas: sin ellas no hay nada que comparar
   * contra ellos, y el servidor tampoco lo pide (2026-10-14). Desde V30, uno por verificación medida y
   * ninguno vencido.
   */
  private readonly requisitoDelPatron = computed(() => {
    const datos = this.reporte.data();

    if (!datos?.lecturas?.length) {
      return [];
    }

    return [
      {
        texto: 'Patrón vigente en cada verificación medida',
        hecho: !verificacionesSinPatron(datos).length && !algunPatronVencido(datos, this.hoy),
      },
    ];
  });

  /** Las dos verificaciones al ingreso: todo reporte las exige para cerrar desde el 2026-10-16. */
  private readonly requisitoDelIngreso = computed(() => {
    const datos = this.reporte.data();

    return {
      texto: 'Verificaciones al ingreso',
      hecho: !!datos?.ingresoFisico && !!datos?.ingresoOperativo,
    };
  });

  /**
   * Lo que el servidor exige para cerrar, con lo que ya esta guardado: es lo que pinta el panel de la
   * derecha. Se mira lo guardado y no lo escrito, igual que {@link cerrable}, porque cerrar opera
   * sobre lo que el servidor tiene; lo escrito sin guardar lo avisa el formulario aparte.
   *
   * <p>La verificacion metrologica esta en la lista desde el 2026-12-06, pedido por el usuario: fuera de
   * ella, el panel decia 100 % de algo que el servidor no deja cerrar. Su regla se repite en
   * {@link lecturasDeLaVerificacion}, gemela de la del servidor.
   */
  protected readonly requisitos = computed(() => {
    if (this.esCalibracion()) {
      return this.requisitosDeCalibracion();
    }

    const datos = this.reporte.data();

    const pasos = datos?.pasos ?? [];

    // Con pasos, lo que se hizo lo dicen ellos y el texto es opcional; sin pasos, el texto. Es la misma
    // regla que sePuedeCerrar y que el servidor.
    if (pasos.length) {
      const marcados = pasos.filter((paso) => paso.estado !== 'PENDIENTE').length;

      return [
        this.requisitoDelIngreso(),
        {
          texto: `Protocolo: ${marcados} de ${pasos.length} pasos`,
          hecho: marcados === pasos.length,
        },
        { texto: 'Resultado', hecho: !!datos?.resultado },
        ...this.requisitoDeLaVerificacion(),
        ...this.requisitoDelPatron(),
      ];
    }

    if (this.esCorrectivo()) {
      return [
        this.requisitoDelIngreso(),
        { texto: 'Trabajo realizado', hecho: !!datos?.procedimientos?.trim() },
        { texto: 'Resultado', hecho: !!datos?.resultado },
        ...this.requisitoDeLaVerificacion(),
        ...this.requisitoDelPatron(),
      ];
    }

    return [
      this.requisitoDelIngreso(),
      { texto: 'Procedimientos', hecho: !!datos?.procedimientos?.trim() },
      { texto: 'Resultado', hecho: !!datos?.resultado },
      ...this.requisitoDeLaVerificacion(),
      ...this.requisitoDelPatron(),
    ];
  });

  /**
   * Cuanto falta, en porcentaje. Con pasos, el protocolo cuenta por lo que va marcado y no solo cuando
   * esta completo: con dos de tres pasos marcados el panel decia 0 %, y eso no es lo que se ha hecho.
   */
  protected readonly avance = computed(() => {
    if (this.esCalibracion()) {
      return this.avanceDeCalibracion();
    }

    const pasos = this.pasos();
    const resultado = this.reporte.data()?.resultado ? 1 : 0;

    if (pasos.length) {
      const marcados = pasos.filter((paso) => paso.estado !== 'PENDIENTE').length;
      // El patron, si hace falta, cuenta como una parte mas: sin el, el panel diria 100 % de algo
      // que el servidor no deja cerrar.
      const partes = [
        this.requisitoDelIngreso().hecho ? 1 : 0,
        marcados / pasos.length,
        resultado,
        // La verificación, por las lecturas que ya tiene: como el protocolo, cuenta lo hecho.
        ...(this.lecturasExigidas()
          ? [this.lecturasExigidas()!.tomadas / this.lecturasExigidas()!.esperadas]
          : []),
        ...this.requisitoDelPatron().map((requisito) => (requisito.hecho ? 1 : 0)),
      ];

      return Math.round((partes.reduce((suma, parte) => suma + parte, 0) / partes.length) * 100);
    }

    const requisitos = this.requisitos();

    return Math.round((requisitos.filter((r) => r.hecho).length / requisitos.length) * 100);
  });

  /**
   * El avance de una calibración: las verificaciones al ingreso, los procedimientos, el resultado y la
   * calibración, que cuenta por sus puntos completos —fuera de servicio no se toman lecturas, y cuenta entera
   * o nada—. No pasa de 99 mientras quede algo, para no decir 100 % de algo que el servidor no deja cerrar.
   */
  private readonly avanceDeCalibracion = computed(() => {
    const datos = this.reporte.data();
    const calibracion = this.calibracion.data();
    const puntos = calibracion?.avance?.puntosTotales ?? 0;
    const deLaCalibracion = calibracion?.completo
      ? 1
      : datos?.resultado === 'FUERA_DE_SERVICIO' || !puntos
        ? 0
        : (calibracion?.avance?.puntosCompletos ?? 0) / puntos;
    const partes = [
      this.requisitoDelIngreso().hecho ? 1 : 0,
      datos?.procedimientos?.trim() ? 1 : 0,
      datos?.resultado ? 1 : 0,
      deLaCalibracion,
    ];
    const avance = Math.round(
      (partes.reduce((suma, parte) => suma + parte, 0) / partes.length) * 100,
    );

    return this.cerrable() ? 100 : Math.min(avance, 99);
  });

  /** Una linea que dice que significa cada resultado, debajo de su nombre. */
  protected readonly ayudaDeResultado: Readonly<Record<string, string>> = {
    OPERATIVO: 'Funciona sin limitaciones',
    OPERATIVO_CON_RESTRICCIONES: 'Funciona, con salvedades que van en observaciones',
    FUERA_DE_SERVICIO: 'No debe usarse',
  };

  protected readonly estado = computed(() => {
    const datos = this.reporte.data();

    if (!datos) {
      return '';
    }
    if (!datos.estadoActivo) {
      return 'Retirado';
    }

    return datos.estado ? ETIQUETA_DE_ESTADO_DE_REPORTE[datos.estado] : '';
  });

  /**
   * El título dice el tipo de equipo, como la hoja de vida (2026-12-06, pedido por el usuario): hasta ese
   * día decía la serie, que ahora va debajo. Mientras la cadena del catálogo llega, la serie.
   */
  protected readonly tipoDeEquipo = computed(
    () => this.tipoDelReporte.tipo()?.nombre ?? this.equipo(),
  );

  /** El código interno —el comienzo del identificador, desde V64—, en rojo junto a la serie. */
  protected readonly codigoInterno = computed(() => {
    const id = this.reporte.data()?.idEquipoCliente;

    return (this.equipos.data() ?? []).find((equipo) => equipo.id === id)?.codigoInterno ?? '';
  });

  /** La serie del equipo del que habla el reporte. El API devuelve el identificador y nada más. */
  protected readonly equipo = computed(() => {
    const id = this.reporte.data()?.idEquipoCliente;

    return (
      (this.equipos.data() ?? []).find((equipo) => equipo.id === id)?.serie ??
      'Equipo no disponible'
    );
  });

  /**
   * Los cinco datos que la orden aporta, resueltos a palabras.
   *
   * <p>Se resuelven aquí y no se copian en el reporte: la orden los congeló al crearse y este bloque los
   * lee. Cada nombre cuesta un cruce contra una lista, que es la ausencia ya anotada — ninguna respuesta
   * del API trae nombres.
   */
  protected readonly cliente = computed(() => {
    const id = this.orden.data()?.idCliente;

    return (
      (this.clientes.data() ?? []).find((cliente) => cliente.id === id)?.razonSocial ??
      'No disponible'
    );
  });

  protected readonly sede = computed(() => (this.sedes.data() ?? [])[0]?.nombre ?? 'No disponible');

  protected readonly servicio = computed(() => {
    const datos = this.orden.data();
    const tipo = datos?.tipoServicio ? ETIQUETA_DE_TIPO_DE_SERVICIO[datos.tipoServicio] : '';
    const cada = datos?.periodicidad ? ETIQUETA_DE_PERIODICIDAD[datos.periodicidad] : '';

    return cada ? `${tipo} · ${cada}` : tipo;
  });

  protected readonly fechaProgramada = computed(() => this.orden.data()?.fechaMantenimiento ?? '');

  /** El ingeniero que ejecuta. Sin él la orden está programada y no repartida, y el reporte lo dice. */
  protected readonly ingeniero = computed(() => {
    if (!this.orden.data()?.idIngeniero) {
      return '';
    }

    return this.orden.data()?.nombreIngeniero ?? 'No disponible';
  });

  /**
   * El supervisor de la orden, por nombre: quien revisa y aprueba este servicio y el que imprime el informe
   * (V63, 2026-12-03). Hasta entonces salían todos los del cliente unidos por «·»; hasta V53, el encargado
   * de la sede.
   */
  protected readonly supervisor = computed(() => {
    const orden = this.orden.data();

    return orden?.idSupervisor ? (orden.nombreSupervisor ?? 'No disponible') : '';
  });

  /** Si el cliente tiene supervisores, para decir que falta escoger el de la orden y no que no hay. */
  protected readonly clienteConSupervisores = computed(() => {
    const idCliente = this.orden.data()?.idCliente;

    return !!(this.clientes.data() ?? []).find((c) => c.id === idCliente)?.supervisores?.length;
  });

  /**
   * Todos los supervisores del cliente, con su identificador y su cargo: de ellos sale el nombre de quien
   * firmó el recibido como persona registrada (V55).
   */
  protected readonly supervisoresQueReciben = computed<SupervisorQueRecibe[]>(() => {
    const idCliente = this.orden.data()?.idCliente;
    const cliente = (this.clientes.data() ?? []).find((c) => c.id === idCliente);

    return (cliente?.supervisores ?? [])
      .filter((supervisor) => !!supervisor.idPersona)
      .map((supervisor) => ({
        id: supervisor.idPersona!,
        nombre: supervisor.nombre ?? 'No disponible',
        cargo: supervisor.cargo ?? null,
      }));
  });

  /** «Luis Peña (Ingeniero biomédico)», del texto escrito o de la ficha del supervisor que firmó. */
  protected readonly quienRecibio = computed(() => {
    const datos = this.reporte.data();
    const supervisor = this.supervisoresQueReciben().find((s) => s.id === datos?.idPersonaRecibe);
    const nombre = supervisor?.nombre ?? datos?.recibe?.nombre;
    const cargo = supervisor ? supervisor.cargo : datos?.recibe?.cargo;

    if (!nombre) {
      return datos?.idPersonaRecibe ? 'un supervisor del cliente' : 'quien recibe';
    }

    return cargo ? `${nombre} (${cargo})` : nombre;
  });

  protected readonly fechaCorta = (fecha: string) => fechaCorta(fecha.slice(0, 10));

  protected readonly hayError = computed(
    () =>
      this.reporte.isError() ||
      this.guardado.isError() ||
      this.cierre.isError() ||
      this.retiro.isError() ||
      this.sustitucion.isError() ||
      this.marca.isError() ||
      this.calibracion.isError(),
  );
  protected readonly mensajeDeError = computed(() =>
    traducirError(
      this.reporte.error() ??
        this.guardado.error() ??
        this.cierre.error() ??
        this.retiro.error() ??
        this.sustitucion.error() ??
        this.marca.error() ??
        this.calibracion.error(),
    ),
  );
  protected readonly detalles = computed(() =>
    detallesDe(this.guardado.error() ?? this.cierre.error()),
  );

  /**
   * Por qué no se pudo cerrar, solo del cierre: la ventana tapa la ficha, y el mensaje general de la ficha
   * daría primero el error de un guardado anterior que ya no viene al caso.
   */
  protected readonly errorDelCierre = computed(() =>
    this.cierre.isError() ? traducirError(this.cierre.error()) : null,
  );
  protected readonly detallesDelCierre = computed(() => detallesDe(this.cierre.error()));

  constructor() {
    /**
     * Vuelca en el formulario lo que el servidor tiene.
     *
     * <p>Solo mientras nadie haya escrito: sin la guarda, cada recarga de la caché —y hay una después de
     * cada guardado— pisaría lo que la persona está tecleando. Es el mismo problema que la edición de un
     * cliente, resuelto igual.
     */
    effect(() => {
      const datos = this.reporte.data();

      if (!datos || this.formulario.dirty) {
        return;
      }

      this.formulario.patchValue(
        {
          fallaReportada: datos.fallaReportada ?? '',
          diagnostico: datos.diagnostico ?? '',
          procedimientos: datos.procedimientos ?? '',
          observaciones: datos.observaciones ?? '',
          causa: datos.causa ?? '',
          repuestos: datos.repuestos ?? '',
          resultado: datos.resultado ?? '',
        },
        { emitEvent: false },
      );
      this.resultadoEnPantalla.set(datos.resultado ?? '');
    });

    // El formulario se desactiva cuando el reporte deja de ser un borrador. Un control desactivado no
    // se puede tocar ni con el teclado, que es lo que hace falta: esconderlo perderia el contenido.
    effect(() => {
      if (this.editable()) {
        this.formulario.enable({ emitEvent: false });
      } else {
        this.formulario.disable({ emitEvent: false });
      }
    });
  }

  protected guardar(): void {
    const valores = this.formulario.getRawValue();

    this.guardado.mutate(
      {
        id: this.id(),
        datos: {
          fallaReportada: valores.fallaReportada,
          diagnostico: valores.diagnostico,
          procedimientos: valores.procedimientos,
          observaciones: valores.observaciones,
          causa: valores.causa,
          repuestos: valores.repuestos,
          // Sin resultado se manda ausente, no vacio: la cadena vacia no es un valor del catalogo y el
          // servidor la rechazaria. Un resultado puesto por error se sustituye, no se quita.
          resultado: valores.resultado
            ? (valores.resultado as NonNullable<(typeof RESULTADOS_DE_SERVICIO)[number]>)
            : undefined,
        },
      },
      { onSuccess: () => this.formulario.markAsPristine() },
    );
  }

  /**
   * El título del reporte: adonde va el foco cuando lo que lo tenía desaparece —el botón de cerrar, que un
   * reporte cerrado ya no tiene, o el de desplegar el ingreso—, para que el teclado no se quede en el vacío.
   */
  private readonly titulo = viewChild<ElementRef<HTMLElement>>('tituloDelReporte');
  private readonly ingreso = viewChild<ElementRef<HTMLElement>>('tituloDelIngreso');

  protected cerrar(): void {
    this.cierre.mutate(this.id(), {
      onSuccess: () => {
        this.confirmandoCierre.set(false);
        // El botón que abrió la ventana ya no existe en un reporte cerrado: el foco va al título.
        this.titulo()?.nativeElement.focus();
      },
    });
  }

  /** Despliega lo que se encontró, y el foco va a su título: el botón que lo abrió desaparece. */
  protected abrirIngreso(): void {
    this.ingresoAbierto.set(true);
    this.ingreso()?.nativeElement.focus();
  }

  /** La ventana de cierre, la misma para los tres tipos, y el botón al que vuelve el foco al cerrarla. */
  private focoTrasElCierre: HTMLElement | null = null;

  protected abrirCierre(): void {
    this.focoTrasElCierre = document.activeElement as HTMLElement | null;
    this.cierre.reset();
    this.confirmandoCierre.set(true);
  }

  protected cancelarCierre(): void {
    this.confirmandoCierre.set(false);
    this.focoTrasElCierre?.focus();
  }

  protected retirar(): void {
    const idOrden = this.reporte.data()?.idOrdenTrabajo;

    this.retiro.mutate(this.id(), {
      // Se vuelve a la orden: con el borrador, el equipo salio de ella (V50).
      onSuccess: () => void this.router.navigate(idOrden ? ['/ordenes', idOrden] : ['/ordenes']),
    });
  }

  /** Sustituye el reporte cerrado y lleva al borrador nuevo: lo que sigue es llenarlo. */
  protected sustituir(): void {
    this.sustitucion.mutate(this.id(), {
      onSuccess: (borrador) => {
        this.confirmandoSustitucion.set(false);
        void this.router.navigate(['/reportes', borrador.id]);
      },
    });
  }
}

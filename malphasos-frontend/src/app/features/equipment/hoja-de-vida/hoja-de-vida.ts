import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { Sesion } from '../../../core/auth/sesion';
import { traducirError } from '../../../core/errores/traducir';
import { fechaCorta } from '../../../core/fechas';
import { EquipoApi } from '../equipo-api';
import { EditarDatosDelEquipo } from './editar-datos-del-equipo';
import { FotoDelEquipo } from './foto-del-equipo';
import { HistorialExterno } from './historial-externo';
import { HistorialDeReportes } from '../../report/historial/historial-de-reportes';
import { VentanaDelDocumento } from './ventana-del-documento';
import { VentanaContactosEnDocumentos } from '../../client/detalle/ventana-contactos-en-documentos';
import { Icono } from '../../../shared/icono/icono';

const RIESGO: Readonly<Record<string, string>> = { I: 'I', IIA: 'IIa', IIB: 'IIb', III: 'III' };

const TIPO: Readonly<Record<string, string>> = {
  PREVENTIVO: 'Preventivo',
  CORRECTIVO: 'Correctivo',
  CALIBRACION: 'Calibración',
  VERIFICACION_METROLOGICA: 'Verificación metrológica',
  OTRO: 'Otro',
};

const RESULTADO: Readonly<Record<string, string>> = {
  OPERATIVO: 'Operativo',
  OPERATIVO_CON_RESTRICCIONES: 'Con restricciones',
  FUERA_DE_SERVICIO: 'Fuera de servicio',
};

/** Un número de la ficha técnica con su unidad, en castellano: 0,5 A y no 0.5 A. */
function conUnidad(valor: number | undefined, unidad: string): string | null {
  return valor === undefined || valor === null
    ? null
    : `${valor.toLocaleString('es-CO')} ${unidad}`;
}

/** Dos datos en una casilla, «110 V · 0,5 A»; sin ninguno, la raya. */
function juntos(...partes: (string | null | undefined)[]): string {
  const hay = partes.filter((parte): parte is string => !!parte);

  return hay.length ? hay.join(' · ') : '—';
}

/**
 * La hoja de vida de un equipo instalado (RF-22), como ficha (2026-12-05, pedido por el usuario sobre una
 * maqueta que aprobó): lo que dice la hoja, con el diseño del reporte —una franja de solo lectura arriba,
 * bloques numerados a la izquierda y una columna oscura a la derecha— y un botón, «Ver documento», que abre
 * el PDF. Hasta ese día la pantalla era el PDF mismo; ahora el documento vive en su página,
 * {@link DocumentoHojaDeVida}, como el informe técnico de un reporte.
 *
 * <p><b>Es un documento, no un formulario</b>: cada dato se corrige donde vive, que es la decisión tomada
 * sobre RF-24. Salvo dos cosas que se ponen aquí porque aquí se ven: <b>la foto</b> (V58), en
 * {@link FotoDelEquipo}, y <b>lo que hicieron otras empresas</b> (V61), en {@link HistorialExterno}, que
 * entra en el historial por su fecha.
 *
 * <p>La maqueta tenía cinco cosas que el servidor todavía no daba. El tipo «Verificación metrológica» y el
 * texto libre de «Otro» entraron con V66, el rango y la resolución del modelo con V67, y el próximo servicio
 * el 2026-12-05, sin migración: sale del último preventivo y la periodicidad de su orden.
 */
@Component({
  selector: 'app-hoja-de-vida',
  imports: [
    RouterLink,
    FotoDelEquipo,
    HistorialExterno,
    EditarDatosDelEquipo,
    HistorialDeReportes,
    VentanaDelDocumento,
    VentanaContactosEnDocumentos,
    Icono,
  ],
  templateUrl: './hoja-de-vida.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class HojaDeVida {
  readonly id = input.required<string>();

  private readonly sesion = inject(Sesion);
  /**
   * Quien anota lo que hicieron otras empresas (V61): ingenieros, administradores y el supervisor del
   * cliente, que no edita nada más del equipo.
   */
  protected readonly anotaHistorial = computed(() => this.sesion.puede('equipment-history.write'));
  /**
   * Quien corrige los datos del equipo (2026-12-05): placa, proveedor, compra y la serie real de uno con la
   * provisional. Lo exige el servidor con equipment.write.
   */
  protected readonly editaEquipo = computed(() => this.sesion.puede('equipment.write'));
  /** Los reportes del equipo se abren con report.read, que el historial de la ficha enlaza. */
  protected readonly leeReportes = computed(() => this.sesion.puede('report.read'));

  /**
   * Quien escoge qué teléfonos y correos del cliente salen en sus documentos (V76, 2026-12-18): es editar
   * el cliente, {@code client.write}. Los demás ven la línea «En los documentos», sin el botón.
   */
  protected readonly escogeContactos = computed(() => this.sesion.puede('client.write'));

  private readonly equipos = inject(EquipoApi);
  protected readonly hoja = this.equipos.hojaDeVida(this.id);
  protected readonly mensajeDeError = computed(() => traducirError(this.hoja.error()));

  private readonly identificacion = computed(() => this.hoja.data()?.identificacion ?? {});
  private readonly tecnica = computed(() => this.hoja.data()?.tecnica ?? {});
  private readonly ficha = computed(() => this.tecnica().fichaTecnica ?? {});

  protected readonly numero = computed(() => this.identificacion().numeroHojaVida ?? null);
  protected readonly tipo = computed(() => this.tecnica().tipoEquipo ?? 'equipo');
  protected readonly foto = computed(() => this.identificacion().foto ?? null);
  protected readonly retirado = computed(() => this.identificacion().estadoActivo === false);

  /**
   * Lo que el cliente imprime en esta hoja y en sus informes: como mucho dos teléfonos y dos correos, los
   * que alguien escogió o, si nadie, los dos primeros registrados. Lo decide el servidor (V76), que ya los
   * manda así en la hoja.
   */
  protected readonly enDocumentos = computed(() => {
    const i = this.identificacion();

    return {
      telefonos: (i.telefonosCliente ?? []).join(' · ') || 'Sin teléfonos',
      correos: (i.correosCliente ?? []).join(' · ') || 'Sin correos',
    };
  });

  /**
   * El cliente del equipo, para abrir la ventana de sus contactos: la hoja de vida no trae su identificador
   * y la fila del listado de equipos sí. Solo se pide a quien puede escoger.
   */
  private readonly filaDelEquipo = this.equipos.resumenDe(
    computed(() => (this.escogeContactos() ? [this.id()] : [])),
  );
  protected readonly idCliente = computed(
    () =>
      this.filaDelEquipo.data()?.filas?.find((fila) => fila.id === this.id())?.idCliente ?? null,
  );

  /**
   * Si no se pudo saber de qué cliente es el equipo: la consulta falló, o respondió sin él. Sin esto el
   * botón se quedaba apagado para siempre y sin decir por qué (revisión, 2026-12-18).
   */
  protected readonly sinCliente = computed(
    () =>
      this.escogeContactos() &&
      !this.filaDelEquipo.isFetching() &&
      (this.filaDelEquipo.isError() || (this.filaDelEquipo.isSuccess() && !this.idCliente())),
  );

  protected reintentarCliente(): void {
    if (!this.filaDelEquipo.isFetching()) {
      void this.filaDelEquipo.refetch();
    }
  }

  /** La franja de arriba: de quién es y dónde está. */
  protected readonly dondeSeEncuentra = computed(() => {
    const i = this.identificacion();

    return [
      { etiqueta: 'Cliente', valor: i.cliente || '—' },
      { etiqueta: 'Sede', valor: juntos(i.sede, i.ciudadSede) },
      { etiqueta: 'Área', valor: i.areaServicio || '—' },
      { etiqueta: 'Supervisor', valor: i.responsables?.length ? i.responsables.join(', ') : '—' },
      { etiqueta: 'Riesgo', valor: RIESGO[this.ficha().riesgo ?? ''] ?? '—' },
    ];
  });

  protected readonly identificacionDelEquipo = computed(() => {
    const i = this.identificacion();
    const t = this.tecnica();
    const fabricante = this.hoja.data()?.fabricante;

    return [
      { etiqueta: 'Tipo', valor: t.tipoEquipo || '—' },
      { etiqueta: 'Marca · Modelo', valor: juntos(t.marca, t.modelo) },
      { etiqueta: 'Serie', valor: i.serie || '—' },
      { etiqueta: 'Placa · UUID', valor: juntos(i.numeroInventario, i.codigoInterno) },
      { etiqueta: 'Registro INVIMA', valor: t.registroInvima || '—' },
      {
        etiqueta: 'Fabricante · País de origen',
        valor: juntos(fabricante?.nombre, fabricante?.pais),
      },
      { etiqueta: 'Fecha de compra', valor: fechaCorta(i.fechaCompra) },
    ];
  });

  protected readonly definicion = computed(() => this.tecnica().definicionTecnica || null);

  protected readonly caracteristicas = computed(() => {
    const t = this.tecnica();
    const f = this.ficha();

    return [
      { etiqueta: 'Tecnología', valor: t.tecnologiaPredominante || '—' },
      { etiqueta: 'Uso', valor: t.uso || '—' },
      { etiqueta: 'Alimentación', valor: f.alimentacion || '—' },
      {
        etiqueta: 'Voltaje · Corriente',
        valor: juntos(conUnidad(f.voltaje, 'V'), conUnidad(f.amperaje, 'A')),
      },
      {
        etiqueta: 'Potencia · Frecuencia',
        valor: juntos(conUnidad(f.potencia, 'W'), conUnidad(f.frecuencia, 'Hz')),
      },
      // V67: del modelo, en texto con su unidad.
      { etiqueta: 'Rango', valor: f.rango || '—' },
      { etiqueta: 'Resolución', valor: f.resolucion || '—' },
    ];
  });

  protected readonly especificas = computed(() => this.ficha().caracteristicas || null);

  /** Los pasos del preventivo, por prioridad: el servidor ya los ordena, y aquí se asegura. */
  protected readonly protocolo = computed(() =>
    [...(this.tecnica().protocoloPreventivo ?? [])].sort(
      (a, b) => (a.prioridad ?? 0) - (b.prioridad ?? 0),
    ),
  );

  /** Los cuidados, uno por renglón: se escriben así en el tipo de equipo. */
  protected readonly cuidados = computed(() =>
    (this.tecnica().recomendacionesCuidado ?? '')
      .split('\n')
      .map((renglon) => renglon.replace(/^[-•·*]\s*/, '').trim())
      .filter(Boolean),
  );

  protected readonly limpieza = computed(() => this.tecnica().limpiezaCotidiana || null);

  protected readonly historial = computed(() =>
    (this.hoja.data()?.servicioTecnico ?? []).map((linea) => ({
      clave: linea.idReporteServicio ?? linea.idIntervencionExterna ?? linea.fecha,
      fecha: fechaCorta(linea.fecha),
      // Una externa de tipo Otro que dice qué fue se nombra por lo que fue (V66).
      tipo: linea.tipoOtro ?? TIPO[linea.tipoServicio ?? ''] ?? linea.tipoServicio ?? '—',
      externa: linea.origen === 'EXTERNA',
      descripcion: linea.descripcion || '—',
      responsable: linea.responsable ?? null,
      idReporte: linea.idReporteServicio ?? null,
      numeroReporte: linea.numeroReporte ?? null,
      empresa: linea.empresaExterna ?? null,
      documento: linea.documento ?? null,
      resultado: linea.resultado ?? null,
      etiquetaDeResultado: RESULTADO[linea.resultado ?? ''] ?? 'Sin anotar',
    })),
  );

  /** El último servicio es el primero del historial: viene de lo más reciente a lo más antiguo. */
  private readonly ultimo = computed(() => this.historial()[0] ?? null);

  protected readonly estado = computed(() => {
    if (this.retirado()) {
      return 'Retirado';
    }
    const ultimo = this.ultimo();

    return ultimo?.resultado ? RESULTADO[ultimo.resultado] : 'Sin servicios';
  });

  protected readonly fechaDelUltimo = computed(() => this.ultimo()?.fecha ?? '—');

  /**
   * El último preventivo más la periodicidad de su orden, calculado por el servidor con la regla del informe
   * (2026-12-05). Un equipo retirado ya no tiene próximo servicio.
   */
  protected readonly proximoServicio = computed(() => {
    const fecha = this.hoja.data()?.proximoServicio;

    return fecha && !this.retirado() ? fechaCorta(fecha) : '—';
  });
  protected readonly intervenciones = computed(() => this.historial().length);
  protected readonly uuid = computed(() => this.identificacion().codigoInterno || '—');

  // --- En un teléfono (2026-12-05) ---

  protected readonly marcaYModelo = computed(
    () => [this.tecnica().marca, this.tecnica().modelo].filter(Boolean).join(' · ') || '—',
  );

  /** Las piezas que la fila de tres botones abre desde fuera. */
  protected readonly editar = viewChild(EditarDatosDelEquipo);
  protected readonly historia = viewChild(HistorialExterno);

  /** Qué botones lleva la fila: los mismos permisos que las piezas que abren. */
  protected readonly accionesEnFila = computed(() =>
    [
      this.editaEquipo() && !this.retirado() && 'editar',
      this.editaEquipo() && 'foto',
      this.anotaHistorial() && 'historia',
    ].filter(Boolean),
  );

  /**
   * Las secciones que están plegadas en un teléfono. Empiezan cerradas las dos que menos se consultan;
   * en el escritorio no se pliega nada.
   */
  private readonly plegadas = signal(new Set(['hv-tecnicas', 'hv-protocolo']));

  protected plegada(id: string): boolean {
    return this.plegadas().has(id);
  }

  protected alternar(id: string): void {
    this.plegadas.update((actuales) => {
      const nuevas = new Set(actuales);
      if (!nuevas.delete(id)) {
        nuevas.add(id);
      }
      return nuevas;
    });
  }

  /** La ventana del PDF de la hoja de vida (2026-12-05). */
  protected readonly documentoAbierto = signal(false);

  protected abrirDocumento(): void {
    this.recordarFoco();
    this.documentoAbierto.set(true);
  }

  protected cerrarDocumento(): void {
    this.documentoAbierto.set(false);
    this.devolverFocoA?.focus();
  }

  private recordarFoco(): void {
    const activo = document.activeElement;
    this.devolverFocoA = activo instanceof HTMLElement && activo !== document.body ? activo : null;
  }

  /** La ventana de los contactos del cliente en los documentos (V76, 2026-12-18). */
  protected readonly contactosAbiertos = signal(false);

  protected abrirContactos(): void {
    if (!this.idCliente()) {
      return;
    }
    this.recordarFoco();
    this.contactosAbiertos.set(true);
  }

  protected cerrarContactos(): void {
    this.contactosAbiertos.set(false);
    this.devolverFocoA?.focus();
  }

  /** La ventana de los reportes del equipo, y lo que tenía el foco al abrirla para devolvérselo. */
  protected readonly historialAbierto = signal(false);
  private devolverFocoA: HTMLElement | null = null;

  protected abrirHistorial(): void {
    this.recordarFoco();
    this.historialAbierto.set(true);
  }

  protected cerrarHistorial(): void {
    this.historialAbierto.set(false);
    this.devolverFocoA?.focus();
  }

  /** En un teléfono el historial enseña las tres más recientes, y el resto al pedirlo. */
  protected readonly TARJETAS_A_LA_VISTA = 3;
  protected readonly todoElHistorial = signal(false);
  protected readonly historialVisible = computed(() =>
    this.todoElHistorial() ? this.historial() : this.historial().slice(0, this.TARJETAS_A_LA_VISTA),
  );
}

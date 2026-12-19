import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  AbstractControl,
  FormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { RouterLink } from '@angular/router';
import { CatalogoApi } from '../catalogo-api';
import { Sesion } from '../../../core/auth/sesion';
import { traducirError } from '../../../core/errores/traducir';
import { fechaCorta, fechaCortaDeInstante, fechaIso, HOY } from '../../../core/fechas';
import { Patron } from '../../../core/api/tipos';
import { normalizar } from '../../../core/texto';
import { CabeceraDePieza } from './cabecera-de-pieza';
import { ACTIVOS_O_RETIRADOS, Segmento, Segmentos } from './segmentos';
import { VentanaDeAlta } from './ventana-de-alta';
import { OrdenMovil } from './orden-movil';
import { ColumnaOrdenable, Sentido, compararEn, invertido } from './columna-ordenable';
import { Icono } from '../../../shared/icono/icono';
import { FocoQueVuelve } from '../../../shared/foco/foco-que-vuelve';
import { CertificadoApi } from '../certificado-api';
import { VentanaLeerCertificado } from './ventana-leer-certificado';
import { tamanoDeArchivo } from '../../../core/archivos';
import { VentanaPdfDelCertificado } from './ventana-pdf-del-certificado';

/** Un PDF guardado del patrón, el vigente o el de un certificado anterior: lo que hace falta para verlo. */
type ArchivoGuardado = { readonly huella?: string; readonly nombre?: string };

/** Cuántos días antes del vencimiento se avisa. Es el umbral de RF-41, que todavía no se construye. */
export const DIAS_DE_AVISO = 30;

/**
 * La calibración no puede ser posterior al vencimiento del certificado que produjo: es la regla del
 * servidor, y aquí se comprueba antes para decirlo junto al campo. Con fechas ISO la comparación de
 * textos es la de fechas.
 */
export function calibracionAntesDelVencimiento(grupo: AbstractControl): ValidationErrors | null {
  const { fechaCalibracion, vencimientoCertificado } = grupo.getRawValue();

  return fechaCalibracion && vencimientoCertificado && fechaCalibracion > vencimientoCertificado
    ? { calibracionPosterior: true }
    : null;
}

/** Días entre dos fechas ISO, contados en calendario: sin horas, para que la zona no corra un día. */
function diasEntre(desde: string, hasta: string): number {
  const dia = (iso: string) => {
    const [anio, mes, d] = iso.split('-').map(Number);

    return Date.UTC(anio, mes - 1, d);
  };

  return Math.round((dia(hasta) - dia(desde)) / 86_400_000);
}

/** Cuántas empresas calibradoras se sugieren a la vez. */
export const SUGERENCIAS_DE_EMPRESA = 5;

/** Lo que se escribe en un campo opcional: recortado, y en blanco es que falta. */
const opcional = (valor: string) => valor.trim() || undefined;

/**
 * El catálogo de equipos patrón (2026-10-14): los aparatos de referencia de la empresa, contra los que
 * se toman las lecturas de una verificación.
 *
 * <p>Decidido por el usuario: los patrones son un catálogo, no texto en cada reporte, y un reporte con un
 * patrón vencido el día del servicio no se cierra. Por eso lo que más se mira aquí es el vencimiento: la
 * lista lo dice en cada fila, y pesa más cuanto más urge —vencido, por vencer en treinta días—.
 *
 * <p>Corregir un patrón o renovar su certificado no cambia los reportes que ya lo usaron: copiaron lo que
 * tenía ese día.
 *
 * <p>Desde el 2026-10-16 lleva su ficha completa —modelo, código interno, rango, resolución, fecha de
 * calibración y empresa calibradora—, que es lo que los informes impresos dicen de cada patrón en su
 * tabla de trazabilidad. Todo opcional.
 */
@Component({
  selector: 'app-patrones',
  imports: [
    Icono,
    ReactiveFormsModule,
    CabeceraDePieza,
    ColumnaOrdenable,
    OrdenMovil,
    RouterLink,
    Segmentos,
    VentanaDeAlta,
    VentanaLeerCertificado,
    VentanaPdfDelCertificado,
  ],
  templateUrl: './patrones.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Patrones {
  private readonly api = inject(CatalogoApi);
  private readonly formBuilder = inject(FormBuilder);
  private readonly sesion = inject(Sesion);
  private readonly hoy = inject(HOY);

  protected readonly patrones = this.api.listarPatrones();
  protected readonly alta = this.api.crearPatron();
  protected readonly cambio = this.api.editarPatron();
  protected readonly baja = this.api.retirarPatron();

  protected readonly puedeEscribir = computed(() => this.sesion.puede('equipment.write'));

  /** Lo escrito en la lupa de la cabecera. */
  protected readonly busqueda = signal('');

  /**
   * Los filtros del panel (2026-12-06, diseño aprobado por el usuario): se aplican aquí, sobre la lista
   * entera, que ya llega completa. El estado del certificado se calcula con la fecha de hoy; nulo es
   * «Todos».
   */
  protected readonly retirados = signal(false);
  protected readonly ACTIVOS_O_RETIRADOS = ACTIVOS_O_RETIRADOS;
  protected readonly certificado = signal<string | null>(null);
  protected readonly OPCIONES_DE_CERTIFICADO: readonly Segmento<string | null>[] = [
    { valor: null, etiqueta: 'Todos' },
    { valor: 'Vigente', etiqueta: 'Vigentes' },
    { valor: 'Por vencer', etiqueta: 'Por vencer' },
    { valor: 'Vencido', etiqueta: 'Vencidos' },
  ];

  /** Lo que el panel tiene puesto, una ficha por filtro. */
  protected readonly fichas = computed(() => {
    const fichas: { clave: string; etiqueta: string }[] = [];
    if (this.certificado()) {
      fichas.push({
        clave: 'certificado',
        etiqueta: `Certificado: ${this.certificado()!.toLowerCase()}`,
      });
    }
    if (this.retirados()) {
      fichas.push({ clave: 'retirados', etiqueta: 'Patrones: retirados' });
    }

    return fichas;
  });

  protected quitar(clave: string): void {
    if (clave === 'certificado') this.certificado.set(null);
    if (clave === 'retirados') this.retirados.set(false);
  }

  protected quitarTodos(): void {
    for (const clave of ['certificado', 'retirados']) {
      this.quitar(clave);
    }
  }

  /** El sentido del orden por nombre: de la A a la Z por defecto, y la cabecera lo invierte. */
  protected readonly sentido = signal<Sentido>('asc');

  protected invertirOrden(): void {
    this.sentido.update(invertido);
  }

  /**
   * Los que casan con lo buscado —nombre, marca, modelo, serie, codigo o certificado—, por nombre en el
   * orden elegido. Hasta el 2026-11-20 iban los vigentes primero y, entre ellos, los que vencen antes;
   * desde entonces el catalogo entero ordena por su primera columna, decidido por el usuario, y lo que
   * urge se sigue viendo por el peso de «Vencido» y «Por vencer».
   */
  protected readonly filas = computed(() => {
    const hoy = fechaIso(this.hoy());
    const aviso = fechaIso(new Date(this.hoy().getTime() + DIAS_DE_AVISO * 86_400_000));
    const palabras = normalizar(this.busqueda()).split(' ').filter(Boolean);

    return [...(this.patrones.data() ?? [])]
      .filter((patron) => {
        // Los activos o los retirados, según el panel (2026-12-06).
        if (!!patron.estadoActivo === this.retirados()) {
          return false;
        }
        const texto = normalizar(
          [
            patron.nombre,
            patron.marca,
            patron.modelo,
            patron.serie,
            patron.codigoInterno,
            patron.certificado,
          ]
            .filter(Boolean)
            .join(' '),
        );

        return palabras.every((palabra) => texto.includes(palabra));
      })
      .sort((a, b) => compararEn(this.sentido(), a.nombre, b.nombre))
      .map((patron) => {
        const vence = patron.vencimientoCertificado ?? '';
        const vencido = !!vence && vence < hoy;
        const porVencer = !vencido && !!vence && vence <= aviso;

        return {
          patron,
          marcaYModelo: [patron.marca, patron.modelo].filter(Boolean).join(' ') || 'Sin marca',
          vence: fechaCorta(vence),
          estadoDelCertificado: vencido ? 'Vencido' : porVencer ? 'Por vencer' : 'Vigente',
          // Lo que urge pesa más y, desde el 2026-12-06, va en rojo, como lo que falta en las demás piezas.
          peso: vencido
            ? 'font-extrabold text-accent-700'
            : porVencer
              ? 'font-bold text-accent-700'
              : 'font-normal',
        };
      })
      // El certificado del panel (2026-12-06): se decide con la fecha de hoy, así que se filtra aquí.
      .filter((fila) => !this.certificado() || fila.estadoDelCertificado === this.certificado());
  });

  protected readonly formulario = this.formBuilder.nonNullable.group(
    {
      nombre: ['', [Validators.required, Validators.maxLength(120)]],
      marca: ['', [Validators.maxLength(80)]],
      modelo: ['', [Validators.maxLength(80)]],
      serie: ['', [Validators.required, Validators.maxLength(60)]],
      codigoInterno: ['', [Validators.maxLength(40)]],
      rango: ['', [Validators.maxLength(120)]],
      resolucion: ['', [Validators.maxLength(80)]],
      certificado: ['', [Validators.required, Validators.maxLength(80)]],
      empresaCalibradora: ['', [Validators.maxLength(120)]],
      fechaCalibracion: [''],
      vencimientoCertificado: ['', Validators.required],
    },
    { validators: calibracionAntesDelVencimiento },
  );

  /** Lo escrito, como señal: el estado del vencimiento y las sugerencias dependen de ello. */
  private readonly valores = toSignal(this.formulario.valueChanges, {
    initialValue: this.formulario.getRawValue(),
  });

  /** El patrón que se está corrigiendo, o nulo si el formulario es de alta. */
  protected readonly editado = signal<Patron | null>(null);
  protected readonly editando = computed(() => this.editado()?.id ?? null);

  // --- El certificado en PDF y su lectura (2026-12-19, maqueta «La ventana del patrón») ----------------

  private readonly certificados = inject(CertificadoApi);
  private readonly foco = new FocoQueVuelve();

  /**
   * Subir y leer un certificado es de administradores; ver su PDF, también de ingenieros (D9 del diseño):
   * {@code equipment.write}, que abre esta ventana, lo tienen los dos.
   */
  protected readonly puedeLeerCertificado = computed(() =>
    this.sesion.puede('equipment-certificate.write'),
  );
  protected readonly puedeVerCertificado = computed(() =>
    this.sesion.puede('equipment-certificate.read'),
  );

  /** Si el servidor puede leer certificados: lo pregunta solo quien puede subir uno, al abrir un patrón. */
  protected readonly disponibilidad = this.certificados.disponibilidad(
    computed(() => this.puedeLeerCertificado() && !!this.editado()),
  );
  protected readonly lecturaDisponible = computed(
    () => !!this.disponibilidad.data()?.lecturaDisponible,
  );

  /** El patrón abierto, con su PDF vigente y sus certificados anteriores. */
  protected readonly conCertificado = computed(() => this.editado());
  protected readonly anteriores = computed(
    () => this.conCertificado()?.certificadosAnteriores ?? [],
  );

  protected readonly descarga = this.certificados.descargar();
  protected readonly errorDeDescarga = computed(() =>
    this.descarga.isError() ? traducirError(this.descarga.error()) : '',
  );

  protected readonly leyendoCertificado = signal(false);
  protected readonly pdfAbierto = signal<{
    huella: string;
    nombre: string;
    contexto: string;
  } | null>(null);

  /** Las unidades, para decir las incertidumbres de hoy; solo si el patrón abierto declara alguna. */
  private readonly unidades = this.api.unidadesConMagnitud(
    computed(() => !!this.editado()?.incertidumbres?.length),
  );

  /** «°C: U 0,3 (k = 2) · %HR: U 1,8 (k = 2)», como en la maqueta. */
  protected readonly resumenDeIncertidumbres = computed(() =>
    (this.editado()?.incertidumbres ?? [])
      .map((u) => {
        const simbolo = this.unidades.data()?.find((unidad) => unidad.id === u.idUnidad)?.simbolo;
        const numero = (n: number | undefined) => String(n ?? '').replace('.', ',');

        return `${simbolo ?? '…'}: U ${numero(u.incertidumbre)} (k = ${numero(u.factorCobertura)})`;
      })
      .join(' · '),
  );

  protected readonly tamanoDeArchivo = tamanoDeArchivo;

  /** «3 páginas · 412 KB · subido el 14 nov 2025 por Ana Admin», con lo que el contrato traiga. */
  protected readonly datosDelPdf = computed(() => {
    const pdf = this.editado()?.certificadoPdf;
    if (!pdf) {
      return '';
    }

    return [
      pdf.paginas ? `${pdf.paginas} ${pdf.paginas === 1 ? 'página' : 'páginas'}` : '',
      pdf.tamanoBytes ? tamanoDeArchivo(pdf.tamanoBytes) : '',
      pdf.subido
        ? `subido el ${fechaCortaDeInstante(pdf.subido)}${pdf.subidoPor ? ` por ${pdf.subidoPor}` : ''}`
        : '',
    ]
      .filter(Boolean)
      .join(' · ');
  });
  protected readonly fechaCorta = fechaCorta;

  /** Mientras el formulario tiene cambios sin guardar, no se sube un certificado: al volver se perderían. */
  protected abrirLectura(): void {
    if (this.formulario.dirty || this.disponibilidad.isPending()) {
      return;
    }
    this.foco.recordar();
    this.leyendoCertificado.set(true);
  }

  /**
   * Una confirmación de la que no se sabe cómo terminó (sin red, 5xx) o que el servidor dice ya hecha (037):
   * el formulario puede tener el certificado de antes, y «Guardar cambios» lo devolvería al servidor,
   * archivando el recién confirmado y borrando sus incertidumbres. Hasta volver a pedir el patrón, no se
   * guarda.
   */
  protected readonly porRecargar = signal(false);
  protected readonly recargaFallida = signal(false);

  protected alQuedarIncierto(): void {
    this.porRecargar.set(true);
  }

  protected cerrarLectura(): void {
    this.leyendoCertificado.set(false);
    if (this.porRecargar()) {
      void this.recargar(this.editado()!.id!);
    }
    this.foco.devolver(true, '[data-leer-certificado]');
  }

  /** Lo guardado cambia el patrón: el formulario se rehace con él, para no volver a mandar lo de antes. */
  protected alGuardarCertificado(patron: Patron): void {
    this.porRecargar.set(false);
    this.empezarAEditar(patron);
  }

  /** «Ver el PDF» del paso 3: la ventana de leer se cierra y se abre la del PDF que acaba de quedar. */
  protected verPdfVigente(): void {
    const patron = this.conCertificado();
    this.leyendoCertificado.set(false);
    if (patron?.certificadoPdf) {
      this.pdfAbierto.set(this.aLaVista(patron.certificadoPdf, patron.certificado ?? ''));
    } else {
      this.foco.devolver(true, '[data-leer-certificado]');
    }
  }

  protected verPdf(archivo: ArchivoGuardado, certificado: string): void {
    this.foco.recordar();
    this.pdfAbierto.set(this.aLaVista(archivo, certificado));
  }

  protected cerrarPdf(): void {
    this.pdfAbierto.set(null);
    this.foco.devolver(true, '[data-leer-certificado]');
  }

  protected descargarPdf(archivo: ArchivoGuardado): void {
    if (this.descarga.isPending()) {
      return;
    }
    this.descarga.mutate({
      idPatron: this.editado()!.id!,
      huella: archivo.huella ?? '',
      nombre: archivo.nombre ?? '',
    });
  }

  private aLaVista(archivo: ArchivoGuardado, certificado: string) {
    return {
      huella: archivo.huella ?? '',
      nombre: archivo.nombre ?? '',
      contexto: [this.editado()?.nombre, certificado && `Certificado ${certificado}`]
        .filter(Boolean)
        .join(' · '),
    };
  }

  /** «Lo que mide», plegado como lo opcional de las demás altas (2026-12-06). */
  protected readonly mideAbierto = signal(false);
  protected readonly resumenDeLoQueMide = computed(() => {
    const { rango, resolucion } = this.valores();

    return [rango?.trim(), resolucion?.trim()].filter(Boolean).join(' · ') || 'Rango y resolución';
  });

  /**
   * Lo que dice el vencimiento escrito, con la fecha de hoy (2026-12-06, diseño aprobado por el
   * usuario). Urge si está vencido o vence en {@link DIAS_DE_AVISO} días o menos, los mismos umbrales
   * que la columna «Vence» de la lista.
   */
  protected readonly estadoDelVencimiento = computed(() => {
    const vence = this.valores().vencimientoCertificado;
    if (!vence) {
      return null;
    }
    const dias = diasEntre(fechaIso(this.hoy()), vence);
    const plural = (n: number, una: string, varias: string) => `${n} ${n === 1 ? una : varias}`;

    if (dias < 0) {
      return {
        urge: true,
        titulo: `Vencido hace ${plural(-dias, 'día', 'días')}.`,
        detalle: 'No se ofrece en reportes nuevos hasta renovarlo.',
      };
    }
    if (dias <= DIAS_DE_AVISO) {
      return {
        urge: true,
        titulo: dias === 0 ? 'Vence hoy.' : `Vence en ${plural(dias, 'día', 'días')}.`,
        detalle: 'Renuévelo pronto: vencido, no se ofrece en los reportes.',
      };
    }
    const meses = Math.floor(dias / 30.44);

    return {
      urge: false,
      titulo: `Vigente por ${meses >= 2 ? plural(meses, 'mes', 'meses') : plural(dias, 'día', 'días')}.`,
      detalle: `Vence el ${fechaCorta(vence)}.`,
    };
  });

  /**
   * Las empresas que ya calibraron otros patrones, sin repetir, que casan con lo escrito (2026-12-06,
   * pedido por el usuario). Se escribe cualquier otra: es una sugerencia, no una lista cerrada. Lo ya
   * escrito entero no se vuelve a ofrecer.
   */
  protected readonly empresaEnfocada = signal(false);
  private readonly empresasUsadas = computed(() => {
    const vistas = new Map<string, string>();
    for (const patron of this.patrones.data() ?? []) {
      const empresa = patron.empresaCalibradora?.trim();
      if (empresa && !vistas.has(normalizar(empresa))) {
        vistas.set(normalizar(empresa), empresa);
      }
    }

    return [...vistas.values()].sort((a, b) => a.localeCompare(b, 'es'));
  });
  protected readonly sugerenciasDeEmpresa = computed(() => {
    if (!this.empresaEnfocada()) {
      return [];
    }
    const escrito = normalizar(this.valores().empresaCalibradora ?? '');
    const palabras = escrito.split(' ').filter(Boolean);

    return this.empresasUsadas()
      .filter((empresa) => normalizar(empresa) !== escrito)
      .filter((empresa) => palabras.every((palabra) => normalizar(empresa).includes(palabra)))
      .slice(0, SUGERENCIAS_DE_EMPRESA);
  });

  protected elegirEmpresa(empresa: string): void {
    this.formulario.controls.empresaCalibradora.setValue(empresa);
    this.formulario.controls.empresaCalibradora.markAsDirty();
    this.empresaEnfocada.set(false);
  }

  /**
   * Renovar el certificado (2026-12-06, pedido por el usuario): vacía el certificado y sus dos fechas
   * para escribir los del nuevo. La empresa se queda: suele ser la misma. Los reportes ya cerrados
   * copiaron el anterior y no cambian.
   */
  protected renovarCertificado(): void {
    const { certificado, fechaCalibracion, vencimientoCertificado } = this.formulario.controls;
    certificado.setValue('');
    fechaCalibracion.setValue('');
    vencimientoCertificado.setValue('');
    this.formulario.markAsDirty();
    document.getElementById('patronCertificado')?.focus();
  }

  /**
   * El formulario se abre con «Nuevo patrón» o al corregir uno, encima de la tabla, y se cierra al
   * guardar o al cancelar.
   */
  private readonly altaAbierta = signal(false);
  protected readonly abierto = computed(() => this.altaAbierta() || !!this.editando());

  protected abrir(): void {
    this.formulario.reset();
    this.editado.set(null);
    this.mideAbierto.set(false);
    this.altaAbierta.set(true);
  }

  /**
   * Retirar, desde la ventana del patrón desde el 2026-12-06 (pedido por el usuario): el botón va junto
   * a la equis y su pregunta sustituye al pie. Ninguna pantalla devuelve un patrón retirado.
   */
  protected readonly confirmandoRetiro = signal(false);

  protected readonly hayError = computed(
    () => this.patrones.isError() || this.alta.isError() || this.cambio.isError() || this.baja.isError(),
  );
  protected readonly mensajeDeError = computed(() =>
    traducirError(this.patrones.error() ?? this.alta.error() ?? this.cambio.error() ?? this.baja.error()),
  );

  /** Los cuatro obligatorios, aparte de la regla de fechas, que tiene su propio mensaje. */
  protected faltaAlgoObligatorio(): boolean {
    const { nombre, serie, certificado, vencimientoCertificado } = this.formulario.controls;

    return (
      this.formulario.touched &&
      [nombre, serie, certificado, vencimientoCertificado].some((control) => control.invalid)
    );
  }

  protected empezarAEditar(patron: Patron): void {
    this.formulario.setValue({
      nombre: patron.nombre ?? '',
      marca: patron.marca ?? '',
      modelo: patron.modelo ?? '',
      serie: patron.serie ?? '',
      codigoInterno: patron.codigoInterno ?? '',
      rango: patron.rango ?? '',
      resolucion: patron.resolucion ?? '',
      certificado: patron.certificado ?? '',
      empresaCalibradora: patron.empresaCalibradora ?? '',
      fechaCalibracion: patron.fechaCalibracion ?? '',
      vencimientoCertificado: patron.vencimientoCertificado ?? '',
    });
    this.editado.set(patron);
    this.confirmandoRetiro.set(false);
    this.mideAbierto.set(false);
    this.descarga.reset();
  }

  private async recargar(id: string): Promise<void> {
    this.recargaFallida.set(false);
    try {
      const patron = await this.certificados.recargarPatron(id);
      if (this.editado()?.id === id) {
        this.porRecargar.set(false);
        this.empezarAEditar(patron);
      }
    } catch {
      this.recargaFallida.set(true);
    }
  }

  protected cancelar(): void {
    this.porRecargar.set(false);
    this.recargaFallida.set(false);
    this.formulario.reset();
    this.leyendoCertificado.set(false);
    this.pdfAbierto.set(null);
    this.editado.set(null);
    this.confirmandoRetiro.set(false);
    this.altaAbierta.set(false);
  }

  protected guardar(): void {
    if (this.porRecargar()) {
      return;
    }
    if (this.formulario.invalid) {
      this.formulario.markAllAsTouched();

      return;
    }

    const valores = this.formulario.getRawValue();
    const datos = {
      nombre: valores.nombre.trim(),
      marca: opcional(valores.marca),
      modelo: opcional(valores.modelo),
      serie: valores.serie.trim(),
      codigoInterno: opcional(valores.codigoInterno),
      rango: opcional(valores.rango),
      resolucion: opcional(valores.resolucion),
      certificado: valores.certificado.trim(),
      empresaCalibradora: opcional(valores.empresaCalibradora),
      fechaCalibracion: valores.fechaCalibracion || undefined,
      vencimientoCertificado: valores.vencimientoCertificado,
    };
    const id = this.editando();
    const alTerminar = { onSuccess: () => this.cancelar() };

    if (id) {
      this.cambio.mutate({ id, cambio: datos }, alTerminar);
    } else {
      this.alta.mutate(datos, alTerminar);
    }
  }

  protected retirar(id: string): void {
    this.baja.mutate(id, { onSuccess: () => this.cancelar() });
  }
}

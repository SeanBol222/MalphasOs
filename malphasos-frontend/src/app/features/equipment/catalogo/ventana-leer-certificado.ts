import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  Injector,
  input,
  OnDestroy,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { CdkTrapFocus } from '@angular/cdk/a11y';
import {
  FormBuilder,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { CatalogoApi } from '../catalogo-api';
import { CertificadoApi, esCorte, segundosDeEspera } from '../certificado-api';
import {
  FechaLeida,
  IncertidumbreLeida,
  LecturaDeCertificado,
  Patron,
  PropuestaDeCertificado,
  TextoLeido,
} from '../../../core/api/tipos';
import { codigoDe, rechazadoPorElServidor, traducirError } from '../../../core/errores/traducir';
import { fechaCorta } from '../../../core/fechas';
import { tamanoDeArchivo } from '../../../core/archivos';
import { convertirDecimal, sonConvertibles } from '../conversion-de-unidades';
import { Icono } from '../../../shared/icono/icono';
import { VisorPdf } from '../../../shared/visor-pdf/visor-pdf';
import {
  leerDecimal,
  leerFactor,
  problemaDelNumero,
  textoDecimal,
} from './plantilla-de-calibracion';

/** El tope de un PDF, el del contrato: lo mismo comprueba el servidor. */
export const MAXIMO_BYTES = 20 * 1024 * 1024;

type Paso = 'subir' | 'leyendo' | 'fallo' | 'revisar' | 'guardado';

type Clave =
  | 'certificado'
  | 'empresaCalibradora'
  | 'fechaCalibracion'
  | 'vencimientoCertificado'
  | 'rango'
  | 'resolucion';

/**
 * Los datos que son del instrumento y no del certificado: si la lectura no los encuentra, se conserva lo de
 * hoy del patrón (decisión del arquitecto, 2026-12-19). La empresa y la fecha de calibración son de cada
 * certificado y se quedan vacías.
 */
const DEL_INSTRUMENTO: readonly Clave[] = ['rango', 'resolucion'];

/** Los datos del certificado, en el orden de la maqueta. */
const CAMPOS: readonly {
  clave: Clave;
  etiqueta: string;
  /** Cómo se nombra en «Faltan…»: «revisar la resolución». */
  nombre: string;
  obligatorio: boolean;
  fecha: boolean;
  maximo: number | null;
}[] = [
  {
    clave: 'certificado',
    etiqueta: 'Certificado de calibración',
    nombre: 'el certificado',
    obligatorio: true,
    fecha: false,
    maximo: 80,
  },
  {
    clave: 'empresaCalibradora',
    etiqueta: 'Empresa calibradora',
    nombre: 'la empresa calibradora',
    obligatorio: false,
    fecha: false,
    maximo: 120,
  },
  {
    clave: 'fechaCalibracion',
    etiqueta: 'Calibrado el',
    nombre: 'la fecha de calibración',
    obligatorio: false,
    fecha: true,
    maximo: null,
  },
  {
    clave: 'vencimientoCertificado',
    etiqueta: 'Vence el',
    nombre: 'el vencimiento',
    obligatorio: true,
    fecha: true,
    maximo: null,
  },
  {
    clave: 'rango',
    etiqueta: 'Rango',
    nombre: 'el rango',
    obligatorio: false,
    fecha: false,
    maximo: 120,
  },
  {
    clave: 'resolucion',
    etiqueta: 'Resolución',
    nombre: 'la resolución',
    obligatorio: false,
    fecha: false,
    maximo: 80,
  },
];

/** Una fila de incertidumbre en el formulario: se escribe como texto, con coma o con punto. */
type FilaDeIncertidumbre = FormGroup<{
  idUnidad: FormControl<string>;
  incertidumbre: FormControl<string>;
  factorCobertura: FormControl<string>;
}>;

/** De dónde viene una fila: leída del certificado, declarada hoy en el patrón o añadida a mano. */
interface OrigenDeFila {
  /** Única mientras la ventana vive: para el `track` y los identificadores de sus campos. */
  readonly clave: number;
  readonly leida: IncertidumbreLeida | null;
  readonly deHoy: boolean;
  readonly inicial: { idUnidad: string; incertidumbre: string; factorCobertura: string };
}

/**
 * Qué está mal en la U o en el k escritos, en palabras para la línea de estado; nulo si nada. Los topes son
 * los del servidor: la U, hasta 8 cifras enteras y 6 decimales y mayor que cero; el k, hasta 2 y 2, desde 1.
 */
function problemaDeU(texto: string, nombre: string): string | null {
  switch (problemaDelNumero(texto, 8, 6)) {
    case 'vacio':
      return `escribir la U de ${nombre}`;
    case 'no-es-numero':
      return `escribir la U de ${nombre} como un número`;
    case 'enteras':
      return `la U de ${nombre} tiene como mucho 8 cifras enteras`;
    case 'decimales':
      return `la U de ${nombre} tiene como mucho 6 decimales`;
  }

  return (leerDecimal(texto) ?? 0) > 0 ? null : `la U de ${nombre} tiene que ser mayor que cero`;
}

function problemaDeK(texto: string, nombre: string): string | null {
  switch (problemaDelNumero(texto, 2, 2)) {
    case 'vacio':
      return `escribir el k de ${nombre}`;
    case 'no-es-numero':
      return `escribir el k de ${nombre} como un número`;
    case 'enteras':
      return `el k de ${nombre} tiene como mucho 2 cifras enteras`;
    case 'decimales':
      return `el k de ${nombre} tiene como mucho 2 decimales`;
  }

  return (leerFactor(texto) ?? 0) >= 1 ? null : `el k de ${nombre} es desde 1`;
}

/**
 * Los dos «datos inválidos» con que el servidor puede rechazar lo confirmado: el de la validación de la
 * petición (un campo que falta o se pasa de largo) y el del módulo (una regla del dominio: U ≤ 0, k < 1,
 * una unidad repetida, la calibración después del vencimiento). Los dos son 400, una decisión del
 * servidor, y dicen poco por sí solos: la ventana los explica con lo que se puede revisar.
 */
const DATOS_NO_ACEPTADOS: readonly string[] = ['ERR_INVALID_DATA_002', 'ERR_EQUIPMENT_007'];

/** «en unos 20 segundos», «en unos 2 minutos», o «en un momento» si el servidor no lo dijo. */
function cuandoReintentar(segundos: number | null): string {
  if (segundos === null || segundos <= 0) {
    return 'en un momento';
  }
  if (segundos < 60) {
    return `en unos ${segundos} segundos`;
  }
  const minutos = Math.round(segundos / 60);

  return minutos === 1 ? 'en un minuto' : `en unos ${minutos} minutos`;
}

const FECHA_ISO = /^\d{4}-\d{2}-\d{2}$/;

/** «a», «a y b», «a, b y c». */
function enumerar(cosas: readonly string[]): string {
  return cosas.length <= 1
    ? (cosas[0] ?? '')
    : `${cosas.slice(0, -1).join(', ')} y ${cosas[cosas.length - 1]}`;
}

/**
 * Leer el certificado de un patrón (2026-12-19, maquetas «Paso 1», «Paso 2», «Teléfono · revisar lo leído»
 * y «Los estados», aprobadas por el usuario): se sube el PDF, el servidor lo guarda con el patrón y, si
 * tiene clave, lo lee con IA y propone los datos; una persona los revisa contra el PDF y guarda.
 *
 * <p><b>Nada se guarda en el patrón hasta «Guardar».</b> El PDF sí queda en el servidor al subirlo, aunque
 * la lectura falle (D11 del diseño), para poder escribir los datos a mano mirándolo. Sin clave, la ventana
 * se llama «Subir el PDF del certificado», no promete leer nada y dice que nada sale del servidor.
 *
 * <p>Lo que la IA propone se pinta como texto, nunca como HTML: interpolado en la plantilla o como valor de
 * un campo. Lo dudoso va marcado «REVISE» y no deja guardar hasta editarlo o marcar que se comparó; el
 * vencimiento nunca se propone. El PDF que se ve al revisar es el archivo escogido, sin volver a pedirlo,
 * y su dirección local se libera al cambiar de archivo o al cerrar.
 *
 * <p>Mientras sube o guarda, la ventana no se cierra: ni la equis, ni Escape, ni «Cancelar». «Dejar de
 * leer» corta la petición. Al revisar, la mitad del PDF y la de los datos van lado a lado si caben en la
 * ventana, medida por su contenedor; si no, «Datos | PDF» alterna entre las dos.
 */
@Component({
  selector: 'app-ventana-leer-certificado',
  imports: [CdkTrapFocus, Icono, ReactiveFormsModule, VisorPdf],
  templateUrl: './ventana-leer-certificado.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VentanaLeerCertificado implements OnDestroy {
  readonly patron = input.required<Patron>();
  /** Si el servidor tiene clave para leer certificados: sin ella, solo se sube el PDF. */
  readonly lecturaDisponible = input.required<boolean>();

  readonly cerrar = output<void>();
  /** El patrón como quedó al guardar: quien abrió la ventana rehace con él lo que muestra. */
  readonly guardado = output<Patron>();
  /** «Ver el PDF» del paso 3: quien abrió la ventana la cierra y abre el visor del PDF vigente. */
  readonly verPdf = output<void>();
  /**
   * Guardar falló sin saberse si el servidor lo hizo (sin red, 5xx) o diciendo que ya estaba hecho (037):
   * quien abrió la ventana tiene que volver a pedir el patrón antes de dejar guardar nada encima.
   */
  readonly incierto = output<void>();

  private readonly certificados = inject(CertificadoApi);
  private readonly formBuilder = inject(FormBuilder);
  private readonly injector = inject(Injector);

  protected readonly subida = this.certificados.subir();
  protected readonly confirmacion = this.certificados.confirmar();

  protected readonly paso = signal<Paso>('subir');
  /** Al revisar, si se escribe a mano: tras subir sin leer, o tras una lectura fallida. */
  protected readonly aMano = signal(false);
  protected readonly lectura = signal<LecturaDeCertificado | null>(null);

  protected readonly unidades = inject(CatalogoApi).unidadesConMagnitud(
    computed(() => this.paso() === 'revisar' || this.paso() === 'guardado'),
  );

  protected readonly errorDeUnidades = computed(() => traducirError(this.unidades.error()));

  protected readonly tamanoDeArchivo = tamanoDeArchivo;
  protected readonly fechaCorta = fechaCorta;

  // --- Paso 1: el archivo -------------------------------------------------------------------------

  protected readonly archivo = signal<File | null>(null);
  /** Lo que se dice del archivo escogido antes de enviarlo (un error), o tras dejar de leer (no lo es). */
  protected readonly avisoDelArchivo = signal<{ texto: string; error: boolean } | null>(null);
  protected readonly falloDeSubida = signal<unknown>(null);
  private corte: AbortController | null = null;

  /** La dirección local del archivo escogido, para el visor del paso 2: el mismo archivo, sin pedirlo. */
  protected readonly direccion = computed(() => {
    const archivo = this.archivo();

    // Con el tipo fijo: el que declara el navegador para el archivo escogido no se cree, y el visor lo
    // mostraría como lo que dijera.
    return archivo ? URL.createObjectURL(new Blob([archivo], { type: 'application/pdf' })) : null;
  });
  private direccionAnterior: string | null = null;

  protected readonly mensajeDeSubida = computed(() => {
    const fallo = this.falloDeSubida();
    if (!fallo) {
      return '';
    }
    const mensaje = traducirError(fallo);
    if (fallo instanceof HttpErrorResponse && fallo.status === 429) {
      const segundos = segundosDeEspera(fallo);
      const minutos = segundos === null ? null : Math.max(1, Math.ceil(segundos / 60));

      return `${mensaje} Vuelva a intentarlo ${
        minutos === null ? 'más tarde' : `en ${minutos === 1 ? '1 minuto' : `${minutos} minutos`}`
      }: el archivo sigue aquí.`;
    }
    // La revisión del PDF no se pudo hacer ahora (cola llena, espera acabada): no es el archivo, que se
    // queda para volver a intentarlo con el mismo, cuando diga Retry-After.
    if (codigoDe(fallo) === 'ERR_EQUIPMENT_040') {
      return `${mensaje} Vuelva a intentarlo ${cuandoReintentar(segundosDeEspera(fallo))}. El archivo sigue aquí.`;
    }

    return this.reintentable() ? `${mensaje} El archivo sigue aquí.` : mensaje;
  });

  /** El servidor ya no lee (034): el aviso ofrece subir el PDF sin leerlo. */
  protected readonly sinClave = computed(
    () => codigoDe(this.falloDeSubida()) === 'ERR_EQUIPMENT_034',
  );

  /** Si lo que falló puede no haber llegado al servidor (sin red, 408, 429, 5xx): se ofrece reintentar. */
  protected readonly reintentable = computed(() => {
    const fallo = this.falloDeSubida();

    return (
      !!fallo &&
      !rechazadoPorElServidor(fallo) &&
      !(fallo instanceof HttpErrorResponse && fallo.status === 413)
    );
  });

  // --- Paso 2: revisar -----------------------------------------------------------------------------

  protected readonly formulario = this.formBuilder.nonNullable.group({
    certificado: ['', [Validators.required, Validators.maxLength(80)]],
    empresaCalibradora: ['', Validators.maxLength(120)],
    fechaCalibracion: [''],
    vencimientoCertificado: [''],
    rango: ['', Validators.maxLength(120)],
    resolucion: ['', Validators.maxLength(80)],
    serieConfirmada: [false],
    incertidumbres: this.formBuilder.array<FilaDeIncertidumbre>([]),
  });

  /** Lo escrito, como señal: lo que falta para guardar depende de ello. */
  private readonly valores = toSignal(this.formulario.valueChanges, {
    initialValue: this.formulario.getRawValue(),
  });

  /** Lo que el formulario tenía al abrir el paso 2: un dato dudoso cambiado ya está revisado. */
  private readonly iniciales = signal<Record<Clave, string>>({
    certificado: '',
    empresaCalibradora: '',
    fechaCalibracion: '',
    vencimientoCertificado: '',
    rango: '',
    resolucion: '',
  });

  /** De dónde viene cada fila del formulario de incertidumbres, en el mismo orden. */
  protected readonly filas = signal<readonly OrigenDeFila[]>([]);
  private siguienteFila = 0;

  /** Los dudosos marcados «Ya la comparé y está bien»: un dato por su clave, una fila por la suya. */
  protected readonly comparados = signal<ReadonlySet<string>>(new Set());

  /** La hoja a la que llevar el visor con «Ver en el PDF». */
  protected readonly irAHoja = signal<{ readonly numero: number } | null>(null);
  /** En un contenedor estrecho, qué mitad se ve. */
  protected readonly vista = signal<'datos' | 'pdf'>('datos');

  protected readonly propuesta = computed<PropuestaDeCertificado | null>(() =>
    this.aMano() ? null : (this.lectura()?.propuesta ?? null),
  );

  /** Si hay que confirmar que el certificado es de este patrón: solo en una propuesta cuya serie no casa. */
  protected readonly serieNoCoincide = computed(() => {
    const propuesta = this.propuesta();

    // Sin serie leída, no casa: es lo que decide el servidor, que entonces exige confirmarla.
    return !!propuesta && !propuesta.serie?.coincide;
  });

  /** Lo que se pinta de cada dato: qué se leyó, de qué página, qué había antes y si hay que revisarlo. */
  protected readonly datos = computed(() => {
    const propuesta = this.propuesta();
    const patron = this.patron();
    const valores = this.valores();
    const iniciales = this.iniciales();

    return CAMPOS.map((campo) => {
      const leido: TextoLeido | FechaLeida | null =
        propuesta && campo.clave !== 'vencimientoCertificado'
          ? (propuesta[campo.clave] ?? null)
          : null;
      const hoy = (patron[campo.clave] ?? '').trim();
      const escrito = (valores[campo.clave] ?? '').trim();
      const revise = !!leido?.dudoso;
      const editado = escrito !== (iniciales[campo.clave] ?? '').trim();

      return {
        ...campo,
        id: `certificado-${campo.clave}`,
        leido,
        antes: hoy ? (campo.fecha ? fechaCorta(hoy) : hoy) : 'sin dato',
        igualQueAntes: !!leido?.valor && leido.valor.trim() === hoy,
        revise,
        resuelto: !revise || editado || this.comparados().has(campo.clave),
        /** En una propuesta, el dato que no vino: el vencimiento siempre. */
        noVino: !!propuesta && !leido?.valor && !revise,
        /** No vino y es del instrumento: se conserva lo de hoy, si había algo. */
        seConserva:
          !!propuesta && !leido?.valor && !revise && DEL_INSTRUMENTO.includes(campo.clave) && !!hoy,
        vacio: !escrito,
      };
    });
  });

  /** Las incertidumbres de hoy, para decir qué había antes. */
  protected readonly incertidumbresDeHoy = computed(() =>
    (this.patron().incertidumbres ?? [])
      .map(
        (u) =>
          `${[this.simboloDe(u.idUnidad ?? ''), textoDecimal(u.incertidumbre)].filter(Boolean).join(' ')}${
            u.factorCobertura ? ` (k = ${textoDecimal(u.factorCobertura)})` : ''
          }`,
      )
      .join(' · '),
  );

  /** Lo que se pinta de cada fila de incertidumbre, con su estado. */
  protected readonly filasPintadas = computed(() => {
    const valores = this.valores().incertidumbres ?? [];
    const usadas = valores.map((fila) => fila.idUnidad ?? '');

    return this.filas().map((origen, indice) => {
      const valor = valores[indice] ?? { idUnidad: '', incertidumbre: '', factorCobertura: '' };
      // El símbolo de la unidad de la fila, solo si se conoce. Nunca la del certificado (unidadLeida): en
      // una fila convertida, «mg» junto a 0,083 g haría leer un número mil veces equivocado.
      const simbolo = valor.idUnidad ? this.simboloDe(valor.idUnidad) : '';
      const nombre = simbolo || `la fila ${indice + 1}`;
      // Lo dudoso de una fila es su U: escoger la unidad no la revisa, ni la U que cambia al convertirla
      // (C8). La revisa cambiar de verdad a mano la U —contra lo que tenía antes de escribirla, la de
      // partida o su conversión— o el k —contra el propuesto—, o marcar que se comparó. Volver a escribir
      // lo mismo no es revisar.
      const editada =
        !!this.origenesDeU().get(origen.clave)?.aMano ||
        (valor.factorCobertura ?? '').trim() !== origen.inicial.factorCobertura;
      const revise = !!origen.leida?.dudoso;
      const leida = origen.leida;
      const propuesta = this.unidadDe(origen.inicial.idUnidad);

      return {
        origen,
        /** De cuántos puntos salió la U propuesta; vacío si no hubo número que proponer. */
        puntos:
          !leida || leida.incertidumbre === null || leida.incertidumbre === undefined
            ? ''
            : `${(leida.puntosLeidos ?? 0) > 1 ? `La mayor de ${leida.puntosLeidos} puntos` : 'Un solo punto'}${
                leida.punto ? `: punto ${leida.punto}` : ''
              }`,
        indice,
        simbolo,
        nombre,
        /** Sin unidad propuesta: la fila no se leyó con una del catálogo o se añadió a mano. */
        escogeUnidad: !origen.inicial.idUnidad,
        // Con una unidad propuesta, solo ella y las que se convierten a ella (la misma magnitud, las dos
        // con factor): cambiar °C por °F dejaría 0,3 °C guardado como 0,3 °F, una U un 45 % más chica, y
        // nada lo diría. Sin unidad propuesta, todas: no hay número que traicionar. Nunca la de otra fila.
        opciones: (this.unidades.data() ?? []).filter(
          (unidad) =>
            unidad.id === valor.idUnidad ||
            (!usadas.includes(unidad.id!) &&
              (!origen.inicial.idUnidad ||
                unidad.id === origen.inicial.idUnidad ||
                sonConvertibles(propuesta, unidad))),
        ),
        /** «Convertida desde 17 mg», si la U se convirtió al cambiar la unidad. */
        convertidaDesde: this.convertidas().get(origen.clave) ?? '',
        revise,
        resuelta: !revise || editada || this.comparados().has(`fila-${origen.clave}`),
        sinUnidad: !valor.idUnidad,
        problemaDeU: problemaDeU(valor.incertidumbre ?? '', nombre),
        problemaDeK: problemaDeK(valor.factorCobertura ?? '', nombre),
        repetida: !!valor.idUnidad && usadas.indexOf(valor.idUnidad) !== indice,
      };
    });
  });

  /** Lo que falta para guardar, en palabras: la línea de estado lo dice entero (R19). */
  protected readonly faltan = computed(() => {
    const valores = this.valores();
    const faltan: string[] = [];
    const vence = valores.vencimientoCertificado ?? '';
    const calibrado = valores.fechaCalibracion ?? '';

    if (!(valores.certificado ?? '').trim()) {
      faltan.push('escribir el número del certificado');
    }
    if (!FECHA_ISO.test(vence)) {
      faltan.push('escribir el vencimiento');
    } else if (FECHA_ISO.test(calibrado) && vence < calibrado) {
      faltan.push('corregir el vencimiento, que es anterior a la calibración');
    }
    for (const dato of this.datos()) {
      if (!dato.resuelto) {
        faltan.push(`revisar ${dato.nombre}`);
      }
    }
    // Sin el símbolo de una unidad propuesta no se puede revisar su número: no se guarda hasta tenerlo.
    const sinSimbolo = this.filasPintadas().find((fila) => !fila.escogeUnidad && !fila.simbolo);
    if (sinSimbolo) {
      faltan.push(
        this.unidades.isPending()
          ? 'esperar a que carguen las unidades de medida'
          : this.unidades.isError()
            ? 'volver a traer las unidades de medida, que no se pudieron cargar'
            : `escribir de nuevo ${sinSimbolo.nombre}: su unidad no está en el catálogo`,
      );
    }
    for (const fila of this.filasPintadas()) {
      if (fila.sinUnidad) {
        faltan.push(
          fila.origen.leida?.unidadLeida
            ? `escoger la unidad de «${fila.origen.leida.unidadLeida}»`
            : `escoger la unidad de ${fila.nombre}`,
        );
      } else if (fila.repetida) {
        faltan.push(`quitar una de las dos filas de ${fila.nombre}`);
      }
      for (const problema of [fila.problemaDeU, fila.problemaDeK]) {
        if (problema) {
          faltan.push(problema);
        }
      }
      if (!fila.resuelta) {
        faltan.push(`revisar la U de ${fila.nombre}`);
      }
    }
    if (this.serieNoCoincide() && !valores.serieConfirmada) {
      faltan.push('confirmar que el certificado es de este patrón');
    }

    return faltan;
  });

  protected readonly lineaDeEstado = computed(() => {
    const faltan = this.faltan();

    if (!faltan.length) {
      return 'Todo listo para guardar.';
    }

    return faltan.length === 1
      ? `Falta 1 cosa para guardar: ${faltan[0]}.`
      : `Faltan ${faltan.length} cosas para guardar: ${enumerar(faltan)}.`;
  });

  protected readonly puedeGuardar = computed(
    () => !this.faltan().length && !this.confirmacion.isPending(),
  );

  protected readonly falloAlGuardar = signal<unknown>(null);
  protected readonly mensajeAlGuardar = computed(() => {
    const fallo = this.falloAlGuardar();
    if (!fallo) {
      return '';
    }

    if (DATOS_NO_ACEPTADOS.includes(codigoDe(fallo))) {
      return 'El servidor no aceptó los datos del certificado. Revise que la calibración no sea posterior al vencimiento, que cada U sea mayor que cero con k desde 1 y una sola por unidad, y que ningún dato sea demasiado largo.';
    }

    return rechazadoPorElServidor(fallo)
      ? traducirError(fallo)
      : `${traducirError(fallo)} Lo escrito sigue aquí: vuelva a pulsar «Guardar».`;
  });

  // --- Paso 3: guardado ----------------------------------------------------------------------------

  protected readonly resumen = signal<{
    certificado: string;
    vence: string;
    incertidumbres: string;
    /** Si se renovó: el número cambió. */
    renovado: boolean;
    /** El número del que salió al renovar; nulo si se completó el mismo, o si el patrón no lo tenía. */
    anterior: string | null;
    anteriorConPdf: boolean;
  } | null>(null);

  // --- La ventana ------------------------------------------------------------------------------------

  /** Si hay una petición suya en curso: entonces no se cierra. */
  protected readonly ocupada = computed(
    () => this.subida.isPending() || this.confirmacion.isPending(),
  );

  /** «Patrón · nombre · serie», con lo que haya. */
  protected readonly delPatron = computed(() =>
    ['Patrón', this.patron().nombre, this.patron().serie].filter(Boolean).join(' · '),
  );

  /** La página a la vista y cuántas tiene el PDF, con lo que se sepa. */
  protected readonly paginaALaVista = computed(() => {
    const paginas = this.lectura()?.archivo?.paginas;
    const hoja = this.irAHoja();

    if (hoja) {
      return paginas ? `Página ${hoja.numero} de ${paginas}` : `Página ${hoja.numero}`;
    }

    return paginas ? `${paginas} ${paginas === 1 ? 'página' : 'páginas'}` : '';
  });

  protected readonly titulo = computed(() =>
    this.lecturaDisponible() ? 'Leer el certificado' : 'Subir el PDF del certificado',
  );

  protected readonly pasoActual = computed(() =>
    this.paso() === 'revisar' ? 2 : this.paso() === 'guardado' ? 3 : 1,
  );

  protected readonly pasos = computed(() => [
    'Subir el PDF',
    this.aMano() || !this.lecturaDisponible() ? 'Escribir los datos' : 'Revisar lo leído',
    'Guardar',
  ]);

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');
  private readonly dialogo = viewChild.required<ElementRef<HTMLElement>>('dialogo');

  constructor() {
    afterNextRender(() => this.cerrarBoton().nativeElement.focus());

    // Cada archivo nuevo deja libre la memoria del anterior.
    effect(() => {
      const direccion = this.direccion();
      this.liberar();
      this.direccionAnterior = direccion;
    });

    // Al cambiar de paso, lo que se pulsó puede desaparecer: el foco va a lo principal del paso nuevo.
    let primero = true;
    effect(() => {
      this.paso();
      if (primero) {
        primero = false;

        return;
      }
      afterNextRender(
        () =>
          this.dialogo().nativeElement.querySelector<HTMLElement>('[data-foco-del-paso]')?.focus(),
        { injector: this.injector },
      );
    });
  }

  ngOnDestroy(): void {
    // Al cerrar no queda el archivo en memoria (R24): ni su dirección, ni la petición.
    this.corte?.abort();
    this.liberar();
    this.archivo.set(null);
    this.lectura.set(null);
  }

  // --- Acciones del paso 1 ---------------------------------------------------------------------------

  protected alEscoger(evento: Event): void {
    const entrada = evento.target as HTMLInputElement;
    this.escoger(entrada.files?.[0]);
    // Para que escoger el mismo archivo otra vez vuelva a avisar.
    entrada.value = '';
  }

  protected alSoltar(evento: DragEvent): void {
    evento.preventDefault();
    const enSuCaja = (evento.target as Element | null)?.closest?.('[data-soltar], [data-archivo]');
    if (enSuCaja && this.paso() === 'subir' && !this.ocupada()) {
      this.escoger(evento.dataTransfer?.files?.[0]);
    }
  }

  /** Solo un PDF y hasta 20 MB, comprobado antes de enviar (R16); el servidor lo vuelve a comprobar. */
  protected escoger(archivo: File | undefined): void {
    if (!archivo) {
      return;
    }
    this.falloDeSubida.set(null);
    this.avisoDelArchivo.set(null);
    const error = (texto: string) => this.avisoDelArchivo.set({ texto, error: true });

    if (archivo.type !== 'application/pdf' && !/\.pdf$/i.test(archivo.name)) {
      error('Ese archivo no es un PDF: escoja el PDF del certificado.');
    } else if (!archivo.size) {
      error('Ese archivo está vacío: escoja el PDF del certificado.');
    } else if (archivo.size > MAXIMO_BYTES) {
      error('El PDF pasa de 20 MB: escoja uno más liviano.');
    } else {
      this.archivo.set(archivo);
    }
  }

  /** Sube el archivo, y si {@code leer}, lo lee. */
  protected async enviar(leer: boolean): Promise<void> {
    const archivo = this.archivo();
    if (!archivo || this.ocupada()) {
      return;
    }
    this.falloDeSubida.set(null);
    this.avisoDelArchivo.set(null);
    const corte = new AbortController();
    this.corte = corte;
    this.paso.set('leyendo');

    try {
      const lectura = await this.subida.mutateAsync({
        idPatron: this.patron().id!,
        archivo,
        leer,
        senal: corte.signal,
      });
      this.lectura.set(lectura);
      if (lectura.estado === 'PROPUESTA' && lectura.propuesta) {
        this.revisar(false);
      } else if (lectura.estado === 'SUBIDA') {
        this.revisar(true);
      } else {
        this.paso.set('fallo');
      }
    } catch (fallo) {
      this.paso.set('subir');
      if (esCorte(fallo)) {
        this.avisoDelArchivo.set({
          texto: `Se dejó de ${leer ? 'leer' : 'subir'}. El archivo sigue aquí: puede volver a intentarlo.`,
          error: false,
        });
      } else {
        this.falloDeSubida.set(fallo);
        // Al servidor le quitaron la clave después de preguntarle: se le vuelve a preguntar.
        if (codigoDe(fallo) === 'ERR_EQUIPMENT_034') {
          this.certificados.olvidarDisponibilidad();
        }
        // Un archivo que el servidor no acepta no se vuelve a ofrecer: hay que escoger otro.
        if (
          ['ERR_EQUIPMENT_031', 'ERR_EQUIPMENT_032', 'ERR_EQUIPMENT_033'].includes(codigoDe(fallo))
        ) {
          this.archivo.set(null);
        }
      }
    } finally {
      if (this.corte === corte) {
        this.corte = null;
      }
    }
  }

  protected dejarDeLeer(): void {
    this.corte?.abort();
  }

  /** «Escoger otro PDF»: vuelve al paso 1 sin archivo. */
  protected escogerOtro(): void {
    if (this.ocupada()) {
      return;
    }
    this.archivo.set(null);
    this.lectura.set(null);
    this.falloDeSubida.set(null);
    this.avisoDelArchivo.set(null);
    this.paso.set('subir');
  }

  /** «Atrás»: vuelve al paso 1 con el mismo archivo; lo leído se descarta. */
  protected atras(): void {
    if (this.ocupada()) {
      return;
    }
    this.lectura.set(null);
    this.falloAlGuardar.set(null);
    this.paso.set('subir');
  }

  // --- Acciones del paso 2 ---------------------------------------------------------------------------

  /**
   * Abre el paso 2. Con la propuesta, lo leído; a mano, los datos de hoy del patrón, sin marcas de página
   * (R20). El vencimiento nunca se propone: a mano se queda el de hoy.
   */
  protected revisar(aMano: boolean): void {
    const patron = this.patron();
    const propuesta = aMano ? null : (this.lectura()?.propuesta ?? null);
    const valor = (clave: Exclude<Clave, 'vencimientoCertificado'>) => {
      if (!propuesta) {
        return patron[clave] ?? '';
      }
      const leido = propuesta[clave];
      const noVino = !leido?.valor && !leido?.dudoso;

      return (
        leido?.valor ?? (noVino && DEL_INSTRUMENTO.includes(clave) ? (patron[clave] ?? '') : '')
      );
    };
    const iniciales: Record<Clave, string> = {
      certificado: valor('certificado'),
      empresaCalibradora: valor('empresaCalibradora'),
      fechaCalibracion: valor('fechaCalibracion'),
      vencimientoCertificado: propuesta ? '' : (patron.vencimientoCertificado ?? ''),
      rango: valor('rango'),
      resolucion: valor('resolucion'),
    };

    const filas: OrigenDeFila[] = propuesta
      ? (propuesta.incertidumbres ?? []).map((leida) =>
          this.origen(leida, false, {
            idUnidad: leida.idUnidad ?? '',
            incertidumbre: textoDecimal(leida.incertidumbre),
            factorCobertura: textoDecimal(leida.factorCobertura),
          }),
        )
      : (patron.incertidumbres ?? []).map((hoy) =>
          this.origen(null, true, {
            idUnidad: hoy.idUnidad ?? '',
            incertidumbre: textoDecimal(hoy.incertidumbre),
            factorCobertura: textoDecimal(hoy.factorCobertura),
          }),
        );

    const arreglo = this.formulario.controls.incertidumbres;
    arreglo.clear({ emitEvent: false });
    for (const fila of filas) {
      arreglo.push(this.fila(fila.inicial), { emitEvent: false });
    }
    this.filas.set(filas);
    this.iniciales.set(iniciales);
    this.comparados.set(new Set());
    this.origenesDeU.set(new Map());
    this.uPuesta.set(new Map());
    this.convertidas.set(new Map());
    this.formulario.reset({ ...iniciales, serieConfirmada: false });
    this.formulario.controls.incertidumbres.setValue(filas.map((fila) => fila.inicial));

    this.aMano.set(aMano);
    this.irAHoja.set(null);
    this.vista.set('datos');
    this.falloAlGuardar.set(null);
    this.paso.set('revisar');
  }

  protected verEnElPdf(pagina: number | null | undefined): void {
    if (pagina) {
      this.irAHoja.set({ numero: pagina });
    }
    this.vista.set('pdf');
  }

  protected alternarComparado(clave: string): void {
    this.comparados.update((antes) => {
      const despues = new Set(antes);
      if (despues.has(clave)) {
        despues.delete(clave);
      } else {
        despues.add(clave);
      }

      return despues;
    });
  }

  protected anadirFila(): void {
    const inicial = { idUnidad: '', incertidumbre: '', factorCobertura: '2' };
    this.filas.update((filas) => [...filas, this.origen(null, false, inicial)]);
    this.formulario.controls.incertidumbres.push(this.fila(inicial));
  }

  /**
   * La U de cada fila desde la que se convierte (C9): lo leído, o lo último escrito a mano, con su unidad.
   * Se convierte siempre desde ahí y nunca en cadena, de modo que ir de mg a g, a kg y volver a mg devuelve
   * el número de partida. Sin entrada, la fila parte de su valor inicial.
   */
  private readonly origenesDeU = signal<
    ReadonlyMap<number, { texto: string; idUnidad: string; aMano: boolean }>
  >(new Map());
  /**
   * La U que puso la pantalla en cada fila —la inicial o la de su última conversión—: escribir a mano solo
   * revisa si deja otra distinta. Sin entrada, la inicial.
   */
  private readonly uPuesta = signal<ReadonlyMap<number, string>>(new Map());

  /** La nota de cada fila convertida: «Convertida desde 17 mg». */
  private readonly convertidas = signal<ReadonlyMap<number, string>>(new Map());

  /**
   * Cambiar la unidad de una fila (C7): si la de partida y la nueva son de la misma magnitud y las dos tienen
   * factor, la U se convierte desde la de partida, y la fila lo dice; si no, la U no cambia.
   */
  protected alCambiarUnidad(indice: number, idDestino: string): void {
    const fila = this.filas()[indice];
    if (!fila) {
      return;
    }
    const partida = this.origenesDeU().get(fila.clave) ?? {
      texto: fila.inicial.incertidumbre,
      idUnidad: fila.inicial.idUnidad,
      aMano: false,
    };
    const u = this.formulario.controls.incertidumbres.at(indice).controls.incertidumbre;
    const origen = this.unidadDe(partida.idUnidad);
    const destino = this.unidadDe(idDestino);
    let nota = '';

    if (idDestino === partida.idUnidad) {
      this.ponerU(fila.clave, u, partida.texto);
    } else if (sonConvertibles(origen, destino)) {
      const convertida = convertirDecimal(
        partida.texto,
        origen!.factorConversion!,
        destino!.factorConversion!,
      );
      if (convertida) {
        this.ponerU(fila.clave, u, convertida.texto);
        nota = `Convertida desde ${partida.texto} ${origen!.simbolo}${
          convertida.redondeada ? ', redondeada hacia arriba' : ''
        }`;
      }
    } else {
      // Entre unidades que no se convierten, la U vuelve a la de partida: no se queda una conversión
      // anterior bajo una unidad a la que nunca se convirtió.
      this.ponerU(fila.clave, u, partida.texto);
    }
    this.convertidas.update((antes) => {
      const despues = new Map(antes);
      if (nota) {
        despues.set(fila.clave, nota);
      } else {
        despues.delete(fila.clave);
      }

      return despues;
    });
  }

  /** Pone la U desde la pantalla, y la recuerda: es contra la que se mide si después se edita a mano. */
  private ponerU(clave: number, control: FormControl<string>, texto: string): void {
    control.setValue(texto);
    this.uPuesta.update((antes) => new Map(antes).set(clave, texto));
  }

  /** Escribir la U a mano la hace la nueva de partida, en la unidad de ahora, y quita la nota. */
  protected alEscribirU(indice: number): void {
    const fila = this.filas()[indice];
    const valores = this.formulario.controls.incertidumbres.at(indice)?.getRawValue();
    if (!fila || !valores) {
      return;
    }
    const texto = valores.incertidumbre.trim();
    const puesta = this.uPuesta().get(fila.clave) ?? fila.inicial.incertidumbre;
    this.origenesDeU.update((antes) =>
      new Map(antes).set(fila.clave, {
        texto,
        idUnidad: valores.idUnidad,
        aMano: texto !== puesta.trim(),
      }),
    );
    this.convertidas.update((antes) => {
      const despues = new Map(antes);
      despues.delete(fila.clave);

      return despues;
    });
  }

  protected quitarFila(indice: number): void {
    this.filas.update((filas) => filas.filter((_, i) => i !== indice));
    this.formulario.controls.incertidumbres.removeAt(indice);
  }

  protected async guardar(): Promise<void> {
    if (!this.puedeGuardar()) {
      return;
    }
    this.falloAlGuardar.set(null);
    const valores = this.formulario.getRawValue();
    const antes = this.patron();
    const opcional = (texto: string) => texto.trim() || null;
    const incertidumbres = valores.incertidumbres.map((fila) => ({
      idUnidad: fila.idUnidad,
      incertidumbre: leerDecimal(fila.incertidumbre)!,
      factorCobertura: leerFactor(fila.factorCobertura)!,
    }));

    try {
      const patron = await this.confirmacion.mutateAsync({
        idPatron: antes.id!,
        confirmacion: {
          idLectura: this.lectura()!.id!,
          certificado: valores.certificado.trim(),
          empresaCalibradora: opcional(valores.empresaCalibradora),
          fechaCalibracion: valores.fechaCalibracion || null,
          vencimientoCertificado: valores.vencimientoCertificado,
          rango: opcional(valores.rango),
          resolucion: opcional(valores.resolucion),
          incertidumbres,
          serieConfirmada: this.serieNoCoincide() && valores.serieConfirmada,
        },
      });
      const renovado = valores.certificado.trim() !== (antes.certificado ?? '').trim();
      this.resumen.set({
        certificado: valores.certificado.trim(),
        vence: fechaCorta(valores.vencimientoCertificado),
        incertidumbres: this.resumenDeIncertidumbres(incertidumbres),
        renovado,
        anterior: renovado ? antes.certificado?.trim() || null : null,
        anteriorConPdf: !!antes.certificadoPdf,
      });
      this.paso.set('guardado');
      this.guardado.emit(patron);
    } catch (fallo) {
      this.falloAlGuardar.set(fallo);
      if (codigoDe(fallo) === 'ERR_EQUIPMENT_037' || !rechazadoPorElServidor(fallo)) {
        this.incierto.emit();
      }
    }
  }

  /** La equis, «Cancelar» y Escape: cierran, salvo con una petición en curso (R17). */
  protected cerrarSiSePuede(): void {
    if (this.ocupada()) {
      return;
    }
    this.cerrar.emit();
  }

  // --- Ayudas ------------------------------------------------------------------------------------------

  protected simboloDe(idUnidad: string): string {
    return this.unidadDe(idUnidad)?.simbolo ?? '';
  }

  private unidadDe(idUnidad: string) {
    return idUnidad ? this.unidades.data()?.find((unidad) => unidad.id === idUnidad) : undefined;
  }

  /** «°C 0,3 · %HR 1,8 (k = 2)»; con k distintos, cada una con el suyo. */
  private resumenDeIncertidumbres(
    filas: readonly { idUnidad: string; incertidumbre: number; factorCobertura: number }[],
  ): string {
    if (!filas.length) {
      return 'Sin incertidumbres declaradas.';
    }
    const mismoK = filas.every((fila) => fila.factorCobertura === filas[0].factorCobertura);
    const partes = filas.map(
      (fila) =>
        `${this.simboloDe(fila.idUnidad)} ${textoDecimal(fila.incertidumbre)}${
          mismoK ? '' : ` (k = ${textoDecimal(fila.factorCobertura)})`
        }`,
    );

    return `Incertidumbres: ${partes.join(' · ')}${
      mismoK ? ` (k = ${textoDecimal(filas[0].factorCobertura)})` : ''
    }.`;
  }

  private origen(
    leida: IncertidumbreLeida | null,
    deHoy: boolean,
    inicial: OrigenDeFila['inicial'],
  ): OrigenDeFila {
    return { clave: this.siguienteFila++, leida, deHoy, inicial };
  }

  private fila(inicial: OrigenDeFila['inicial']): FilaDeIncertidumbre {
    return this.formBuilder.nonNullable.group({
      idUnidad: [inicial.idUnidad],
      incertidumbre: [inicial.incertidumbre],
      factorCobertura: [inicial.factorCobertura],
    });
  }

  private liberar(): void {
    if (this.direccionAnterior) {
      URL.revokeObjectURL(this.direccionAnterior);
      this.direccionAnterior = null;
    }
  }
}

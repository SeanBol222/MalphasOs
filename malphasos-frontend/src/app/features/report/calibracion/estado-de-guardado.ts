import {
  afterNextRender,
  computed,
  DOCUMENT,
  inject,
  Injector,
  Signal,
  signal,
} from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { rechazadoPorElServidor } from './calibracion-api';

/**
 * Qué fallo, de los que el servidor no decidió, dejó lo escrito sin guardar: la sesión caducó (401), no hay
 * permiso (403) o cualquier otro —sin red, un 5xx, un 408 o un 429—. Cada uno se dice de otra forma.
 */
export type FalloSinDecidir = 'sesion' | 'permiso' | 'red';

function queFallo(fallo: unknown): FalloSinDecidir {
  if (fallo instanceof HttpErrorResponse) {
    if (fallo.status === 401) {
      return 'sesion';
    }
    if (fallo.status === 403) {
      return 'permiso';
    }
  }

  return 'red';
}

/** Lo que el estado necesita saber de quien lo usa. */
export interface OpcionesDelGuardado {
  /** Si se puede escribir: en un reporte cerrado no se ofrece nada. */
  readonly editable: Signal<boolean>;
  /** Si hay un guardado en vuelo: el de la mutación del trozo. */
  readonly enVuelo: Signal<boolean>;
  /** Adonde va el foco si el botón pulsado desaparece: el título del trozo, con {@code tabindex="-1"}. */
  readonly titulo: () => HTMLElement | undefined;
  /** El «Volver a guardar» del aviso, mientras está en la pantalla. */
  readonly boton: () => HTMLElement | undefined;
}

/** Lo que una mutación hace con la respuesta de un guardado, en la forma que espera {@code mutate}. */
export interface AlResponder<T> {
  readonly onSuccess: (respuesta: T) => void;
  readonly onError: (fallo: unknown) => void;
}

/**
 * Cómo va el guardado de un trozo de la captura que se guarda solo al salir de cada casilla: las condiciones
 * ambientales o un parámetro. Los dos lo llevaban copiado línea a línea, y las reglas son las mismas.
 *
 * <p><b>{@link pendiente}: si hay algo escrito que el servidor todavía no tiene</b> —tecleado, mandándose o sin
 * poder mandarse—. Mientras lo haya, lo que llega del servidor no rehace el formulario. Es una señal y no
 * {@code dirty}, que no lo es: el efecto que rehace no se enteraba de que el formulario volvía a estar limpio, y
 * uno que se quedaba sucio tras un 400 ya no se rehacía con nada de lo que llegara después. Se apaga cuando el
 * servidor confirma lo mandado, o lo rechaza por lo que dice —ver {@link rechazadoPorElServidor}—, en los dos
 * casos sin que se haya escrito nada más: entonces vuelve a enseñarse lo que de verdad está guardado. Sin red,
 * con un 5xx o con un 401 o un 429 no se apaga: el servidor no decidió nada, y lo escrito se queda para
 * mandarlo otra vez.
 *
 * <p><b>{@link fallo}: qué fallo que el servidor no decidió dejó algo sin guardar</b>, para que el aviso lo
 * diga: sin red o con un 5xx, que lo escrito sigue aquí; con un 401, que la sesión expiró; con un 403, que no
 * hay permiso. Se guarda aparte del error de la mutación, que se vacía al mandar otra vez: el aviso tiene que
 * seguir a la vista mientras el reintento va.
 *
 * <p><b>{@link puedeVolverAGuardar}: si se ofrece «Volver a guardar».</b> En el campo la red se cae, y salir de
 * una casilla sin cambiarla no manda nada, así que sin el botón la única forma de reintentar era tocar una
 * lectura. Solo tras un fallo que el servidor no decidió —tras un 400 o un 409 mandar lo mismo daría lo mismo—
 * y con algo todavía sin guardar. Tampoco tras un 403: sin permiso, mandar otra vez da otro 403. Tras un 401
 * sí: la sesión se renueva sola, y si ya se renovó el reintento sale bien; volver a entrar no se ofrece,
 * porque lleva a Keycloak y lo escrito se perdería.
 *
 * <p><b>El botón no se desactiva mientras el reintento va: se marca {@code aria-disabled} y no hace nada.</b> Un
 * botón {@code disabled} pierde el foco, y el teclado se quedaba en el vacío. Y si el botón pulsado desaparece
 * —el guardado salió bien, o el servidor lo rechazó—, el foco va al título del trozo, como al desplegar un
 * parámetro: sin eso caía en {@code body}. Al lado del aviso, {@link estadoDelReintento} dice cada intento al
 * lector de pantalla —«Guardando…», y «Sigue sin guardarse.» si vuelve a fallar—: un aviso que no cambia no se
 * vuelve a leer, y un reintento fallido era mudo.
 *
 * <p>Se crea con {@link injectEstadoDeGuardado}, en el inicializador de un componente.
 */
export class EstadoDeGuardado {
  readonly pendiente = signal(false);
  private readonly falloSinDecidir = signal<FalloSinDecidir | null>(null);
  /** Si el último guardado volvió a fallar sin decidir nada, cuando ya se ofrecía volver a guardar. */
  private readonly sigueSinGuardarse = signal(false);

  /** El fallo que el aviso dice, mientras quede algo sin guardar en un trozo que se puede escribir. */
  readonly fallo = computed(() =>
    this.opciones.editable() && this.pendiente() ? this.falloSinDecidir() : null,
  );

  readonly puedeVolverAGuardar = computed(() => {
    const fallo = this.fallo();

    return fallo === 'red' || fallo === 'sesion';
  });

  /** Lo que dice la línea de estado del aviso: vacía si no hay nada que decir. */
  readonly estadoDelReintento = computed(() =>
    this.opciones.enVuelo() ? 'Guardando…' : this.sigueSinGuardarse() ? 'Sigue sin guardarse.' : '',
  );

  /** El botón con que se pidió volver a guardar, mientras ese guardado no termina. */
  private pulsado: HTMLElement | null = null;

  /** No se llama a mano: lo crea {@link injectEstadoDeGuardado} con el inyector del componente. */
  constructor(
    private readonly opciones: OpcionesDelGuardado,
    private readonly injector: Injector,
    private readonly documento: Document,
  ) {}

  /**
   * «Volver a guardar», o «Volver a enviar»: manda con {@code guardar} lo que hay escrito. Mientras otro
   * guardado va no hace nada —el botón está marcado {@code aria-disabled}—, y guarda qué botón tenía el foco
   * para devolverlo al título si desaparece.
   *
   * <p>{@code guardar} dice si mandó algo. Si no —una casilla mal escrita, falta la resolución—, no hay
   * respuesta que esperar y el botón se olvida: recordado, el siguiente guardado de una casilla movía al
   * título el foco que quien escribe había dejado en otro sitio.
   */
  volverAGuardar(guardar: () => boolean): void {
    if (this.opciones.enVuelo()) {
      return;
    }
    const activo = this.documento.activeElement;
    this.pulsado = activo instanceof HTMLElement && activo !== this.documento.body ? activo : null;
    if (!guardar()) {
      this.pulsado = null;
    }
  }

  /**
   * Lo escrito no dice nada que mandar: ni resolución ni ninguna lectura, en un parámetro que el servidor
   * tiene sin lecturas. El fallo de antes deja de importar —volver a guardar no mandaría nada— y el aviso se
   * va: decir «Lo escrito sigue aquí, sin guardar» de una tabla vacía, con un botón que no hace nada, era
   * falso. Si lo pidió el botón, el foco va al título, como cuando se guarda.
   *
   * <p><b>Y no queda nada pendiente</b>, así que el trozo vuelve a seguir al servidor: se rehace con lo que
   * tiene —la resolución que se borró de la casilla vuelve, porque el servidor la sigue guardando— y lo que
   * llegue de otra pestaña se enseña. Pendiente para siempre, el trozo se quedaba en la tabla vacía, y la
   * siguiente tecla mandaba una tabla sin las lecturas que otro había guardado. Salvo con un guardado en
   * vuelo: su respuesta decide, como siempre.
   */
  nadaQueMandar(): void {
    this.falloSinDecidir.set(null);
    this.sigueSinGuardarse.set(false);
    if (!this.opciones.enVuelo()) {
      this.pendiente.set(false);
    }
    this.cuidarElFoco();
  }

  /** Se escribió algo que el servidor no tiene: lo que se teclea, se pega o se va a mandar. */
  escrito(): void {
    this.pendiente.set(true);
  }

  /**
   * Lo que se hace con la respuesta de lo que se acaba de mandar. {@code foto} es lo escrito, en texto: si al
   * volver ya no es lo que salió, lo nuevo sigue pendiente y no se da nada por guardado. Una respuesta buena
   * se entrega siempre a {@code alResponder} —es lo que el servidor tiene—, y {@code alGuardarse} solo cuando
   * no se escribió nada más.
   *
   * <p>Tras un fallo que el servidor no decidió lo escrito se queda, y lo vuelve a mandar la siguiente salida de
   * una casilla cambiada o «Volver a guardar».
   */
  alMandar<T>(
    foto: () => string,
    alResponder: (respuesta: T) => void,
    alGuardarse: () => void,
  ): AlResponder<T> {
    const enviado = foto();
    const nadaMasEscrito = () => foto() === enviado;

    return {
      onSuccess: (respuesta) => {
        this.falloSinDecidir.set(null);
        this.sigueSinGuardarse.set(false);
        alResponder(respuesta);
        if (nadaMasEscrito()) {
          alGuardarse();
          this.pendiente.set(false);
        }
        this.cuidarElFoco();
      },
      onError: (fallo) => {
        const decidido = rechazadoPorElServidor(fallo);
        this.sigueSinGuardarse.set(!decidido && this.falloSinDecidir() !== null);
        this.falloSinDecidir.set(decidido ? null : queFallo(fallo));
        if (decidido && nadaMasEscrito()) {
          this.pendiente.set(false);
        }
        this.cuidarElFoco();
      },
    };
  }

  /**
   * Si el botón pulsado ya no está en la pantalla cuando esta se pinta, y el foco se quedó en el vacío —en él o
   * en {@code body}—, lo lleva al «Volver a guardar» del aviso si lo hay, y si no al título. Si quien lo pulsó
   * ya está en otra casilla, no se lo quita.
   *
   * <p><b>Cuenta como pulsado el «Volver a guardar» que tiene el foco al llegar la respuesta</b>, aunque no se
   * pulsara: quien sale de una casilla cambiada con el tabulador cae en él mientras el guardado que lanzó esa
   * salida va, y si sale bien el botón se va con el aviso. Sin esto el foco caía en {@code body}.
   *
   * <p><b>Tras un «Volver a enviar» que vuelve a fallar sin decidir nada</b>, su botón se va y el aviso trae
   * el suyo, que hace lo mismo: el foco va a ese, y quien usa el teclado puede reintentar sin buscarlo.
   */
  private cuidarElFoco(): void {
    const activo = this.documento.activeElement;
    const enElBoton =
      activo instanceof HTMLElement && activo === this.opciones.boton() ? activo : null;
    const pulsado = this.pulsado ?? enElBoton;
    this.pulsado = null;
    if (!pulsado) {
      return;
    }

    afterNextRender(
      () => {
        const ahora = this.documento.activeElement;
        if (
          !pulsado.isConnected &&
          (ahora === null || ahora === this.documento.body || ahora === pulsado)
        ) {
          (this.opciones.boton() ?? this.opciones.titulo())?.focus();
        }
      },
      { injector: this.injector },
    );
  }
}

/**
 * El estado del guardado de un trozo de la captura, creado en el inicializador de un componente, como
 * {@code injectQuery}: toma de él el inyector con que devuelve el foco tras pintarse y el documento en que lo
 * busca. Con {@code new} y un {@code inject} dentro, el contexto de inyección era una dependencia que el tipo
 * no declaraba.
 */
export function injectEstadoDeGuardado(opciones: OpcionesDelGuardado): EstadoDeGuardado {
  return new EstadoDeGuardado(opciones, inject(Injector), inject(DOCUMENT));
}

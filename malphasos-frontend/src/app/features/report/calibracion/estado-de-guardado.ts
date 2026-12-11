import { computed, Signal, signal } from '@angular/core';
import { rechazadoPorElServidor } from './calibracion-api';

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
 * <p><b>{@link puedeVolverAGuardar}: si se ofrece «Volver a guardar».</b> En el campo la red se cae, y salir de
 * una casilla sin cambiarla no manda nada, así que sin el botón la única forma de reintentar era tocar una
 * lectura. Solo tras un fallo que el servidor no decidió —tras un 400 o un 409 mandar lo mismo daría lo mismo—
 * y con algo todavía sin guardar. El fallo se guarda aparte del error de la mutación, que se vacía al mandar
 * otra vez: el aviso tiene que seguir a la vista mientras el reintento va.
 */
export class EstadoDeGuardado {
  readonly pendiente = signal(false);
  private readonly falloSinDecidir = signal(false);

  readonly puedeVolverAGuardar = computed(
    () => this.editable() && this.falloSinDecidir() && this.pendiente(),
  );

  constructor(private readonly editable: Signal<boolean>) {}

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
        this.falloSinDecidir.set(false);
        alResponder(respuesta);
        if (nadaMasEscrito()) {
          alGuardarse();
          this.pendiente.set(false);
        }
      },
      onError: (fallo) => {
        const decidido = rechazadoPorElServidor(fallo);
        this.falloSinDecidir.set(!decidido);
        if (decidido && nadaMasEscrito()) {
          this.pendiente.set(false);
        }
      },
    };
  }
}

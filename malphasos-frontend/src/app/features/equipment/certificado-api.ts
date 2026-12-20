import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable, Signal } from '@angular/core';
import {
  injectMutation,
  injectQuery,
  injectQueryClient,
} from '@tanstack/angular-query-experimental';
import { firstValueFrom, Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  ConfirmacionDeCertificado,
  DisponibilidadDeLectura,
  LecturaDeCertificado,
  Patron,
} from '../../core/api/tipos';
import { guardarArchivo, pedirArchivo, pedirPdf } from '../../core/api/pdf';
import { codigoDe, rechazadoPorElServidor } from '../../core/errores/traducir';
import { CatalogoApi } from './catalogo-api';

/** Si un fallo es la petición cortada con «Dejar de leer», que no es un error que haya que decir. */
export function esCorte(fallo: unknown): boolean {
  return fallo instanceof DOMException && fallo.name === 'AbortError';
}

/**
 * Cuántos segundos pide esperar un 429 o un 503 en su {@code Retry-After}, o nulo si no lo dice. Admite los dos
 * formatos de la cabecera: segundos o una fecha HTTP.
 */
export function segundosDeEspera(fallo: unknown, ahora: Date = new Date()): number | null {
  // El tope de lecturas por hora (429) y una revisión que no se pudo hacer ahora (503 040) lo dicen.
  if (!(fallo instanceof HttpErrorResponse) || ![429, 503].includes(fallo.status)) {
    return null;
  }
  const cabecera = fallo.headers?.get('Retry-After')?.trim();
  if (!cabecera) {
    return null;
  }
  if (/^\d+$/.test(cabecera)) {
    return Number(cabecera);
  }
  const fecha = Date.parse(cabecera);

  return Number.isNaN(fecha) ? null : Math.max(0, Math.ceil((fecha - ahora.getTime()) / 1000));
}

/**
 * La puerta al servidor para el certificado de un patrón (2026-12-19): si el servidor puede leerlo, subir
 * el PDF y leerlo, confirmar lo revisado y traer un PDF guardado.
 *
 * <p>Sus claves cuelgan de {@code ['certificado-de-patron']}, fuera de {@code ['catalogo']}: toda escritura
 * del catálogo invalida ese prefijo, y con la disponibilidad o un PDF dentro, guardar una marca los volvería
 * a pedir. Un PDF se pide por su huella, que no cambia nunca.
 *
 * <p>Confirmar cambia el patrón, de modo que invalida lo mismo que guardar un patrón desde el catálogo. Y
 * además deja la respuesta en la lista y en el detalle: si la recarga de la lista falla o tarda, la ventana
 * del patrón se volvería a abrir con el certificado de antes, y «Guardar cambios» lo devolvería al servidor,
 * deshaciendo la renovación.
 */
@Injectable({ providedIn: 'root' })
export class CertificadoApi {
  private readonly http = inject(HttpClient);
  private readonly queryClient = injectQueryClient();

  private readonly api = `${environment.api}/v1/api/reference-standards`;

  static readonly CLAVE = ['certificado-de-patron'] as const;

  /**
   * Si el servidor tiene clave para leer certificados. Solo la pide quien puede subir uno, y solo con un
   * patrón abierto: la apaga {@code habilitada}.
   */
  disponibilidad(habilitada: Signal<boolean>) {
    return injectQuery(() => ({
      queryKey: [...CertificadoApi.CLAVE, 'disponibilidad'],
      queryFn: () =>
        firstValueFrom(this.http.get<DisponibilidadDeLectura>(`${this.api}/certificate-reading`)),
      enabled: habilitada(),
      // La clave la pone quien instala, y no cambia mientras el servidor corre.
      staleTime: 5 * 60_000,
    }));
  }

  /**
   * Olvida si el servidor lee: cuando responde 034 es que le quitaron la clave después de preguntarlo, y la
   * respuesta de antes sigue en la caché.
   */
  olvidarDisponibilidad(): void {
    void this.queryClient.invalidateQueries({
      queryKey: [...CertificadoApi.CLAVE, 'disponibilidad'],
    });
  }

  /**
   * Sube el PDF y, con {@code leer}, lo lee: la respuesta llega cuando la lectura termina, que puede tardar
   * un minuto. {@code senal} la corta («Dejar de leer»): la promesa se rechaza con un {@code AbortError}.
   */
  subir() {
    return injectMutation(() => ({
      mutationFn: ({
        idPatron,
        archivo,
        leer,
        senal,
      }: {
        idPatron: string;
        archivo: File;
        leer: boolean;
        senal: AbortSignal;
      }) => {
        const cuerpo = new FormData();
        cuerpo.append('archivo', archivo, archivo.name);

        return conSenal(
          this.http.post<LecturaDeCertificado>(
            `${this.api}/${idPatron}/certificate-readings`,
            cuerpo,
            { params: { leer: String(leer) } },
          ),
          senal,
        );
      },
      // El archivo escogido va en las variables: al cerrar la ventana no se queda en la caché.
      gcTime: 0,
    }));
  }

  /** Guarda lo revisado: completa el certificado vigente o lo renueva, según el número. */
  confirmar() {
    return injectMutation(() => ({
      mutationFn: ({
        idPatron,
        confirmacion,
      }: {
        idPatron: string;
        confirmacion: ConfirmacionDeCertificado;
      }) =>
        firstValueFrom(
          this.http.post<Patron>(`${this.api}/${idPatron}/certificates`, confirmacion),
        ),
      // Tampoco lo confirmado se queda en la caché al cerrar.
      gcTime: 0,
      onSuccess: (patron, { idPatron }) => {
        this.queryClient.setQueryData<Patron[]>([...CatalogoApi.CLAVE, 'patrones'], (lista) =>
          Array.isArray(lista)
            ? lista.map((otro) => (otro.id === idPatron ? patron : otro))
            : lista,
        );
        this.queryClient.setQueryData([...CatalogoApi.CLAVE, 'patrones', idPatron], patron);
        this.caducarElPatron();
      },
      // Sin respuesta (sin red, 5xx) no se sabe si se guardó, y 037 dice que ya se guardó: lo que la
      // pantalla tiene del patrón puede ser viejo.
      onError: (fallo) => {
        if (codigoDe(fallo) === 'ERR_EQUIPMENT_037' || !rechazadoPorElServidor(fallo)) {
          this.caducarElPatron();
        }
      },
    }));
  }

  /**
   * El patrón como está hoy en el servidor, sin caché: tras una confirmación de la que no se sabe cómo
   * terminó, la ventana del patrón se rehace con él antes de dejar guardar nada.
   */
  recargarPatron(idPatron: string): Promise<Patron> {
    return this.queryClient.fetchQuery({
      queryKey: [...CatalogoApi.CLAVE, 'patrones', idPatron],
      queryFn: () => firstValueFrom(this.http.get<Patron>(`${this.api}/${idPatron}`)),
      staleTime: 0,
    });
  }

  /** Lo mismo que guardar un patrón desde el catálogo, y sin esperarlo: ver CatalogoApi. */
  private caducarElPatron(): void {
    void this.queryClient.invalidateQueries({ queryKey: CatalogoApi.CLAVE });
    void this.queryClient.invalidateQueries({ queryKey: ['hoja-de-vida'] });
  }

  /**
   * Un PDF guardado del patrón, el vigente o el de un certificado anterior, para verlo. No se queda en la
   * caché al cerrar el visor: un certificado puede pesar 20 MB.
   */
  pdf(idPatron: Signal<string>, huella: Signal<string>) {
    return injectQuery(() => ({
      queryKey: [...CertificadoApi.CLAVE, idPatron(), 'pdf', huella()],
      queryFn: () => pedirPdf(this.http, this.urlDelPdf(idPatron(), huella()), 'certificado.pdf'),
      enabled: !!idPatron() && !!huella(),
      gcTime: 0,
      // Un 403 o un 404 no cambian al repetirlos, y cada intento puede bajar 20 MB.
      retry: false,
      staleTime: Infinity,
    }));
  }

  /** Descarga un PDF guardado del patrón al equipo, con el nombre que dice el servidor. */
  descargar() {
    return injectMutation(() => ({
      mutationFn: async ({
        idPatron,
        huella,
        nombre,
      }: {
        idPatron: string;
        huella: string;
        nombre: string;
      }) => guardarArchivo(await pedirArchivo(this.http, this.urlDelPdf(idPatron, huella), nombre)),
    }));
  }

  private urlDelPdf(idPatron: string, huella: string): string {
    return `${this.api}/${idPatron}/certificates/${huella}`;
  }
}

/**
 * La primera respuesta de {@code peticion}, que se cancela si {@code senal} se corta: al desuscribirse,
 * HttpClient aborta la petición en el navegador.
 */
function conSenal<T>(peticion: Observable<T>, senal: AbortSignal): Promise<T> {
  return new Promise<T>((resolver, rechazar) => {
    const corte = () => new DOMException('Se dejó de leer el certificado.', 'AbortError');
    if (senal.aborted) {
      rechazar(corte());

      return;
    }
    const suscripcion = peticion.subscribe({
      next: (valor) => {
        senal.removeEventListener('abort', alCortar);
        resolver(valor);
      },
      error: (fallo) => {
        senal.removeEventListener('abort', alCortar);
        rechazar(fallo);
      },
    });
    function alCortar() {
      suscripcion.unsubscribe();
      rechazar(corte());
    }
    senal.addEventListener('abort', alCortar, { once: true });
  });
}

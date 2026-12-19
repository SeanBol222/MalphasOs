import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable, Signal } from '@angular/core';
import {
  injectMutation,
  injectQuery,
  injectQueryClient,
} from '@tanstack/angular-query-experimental';
import { firstValueFrom, Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Patron } from '../../core/api/tipos';
import { guardarArchivo, pedirArchivo, pedirPdf } from '../../core/api/pdf';
import { CatalogoApi } from './catalogo-api';

// --- Contrato del API, escrito a mano ---------------------------------------------------------------
//
// Copiado del diseño «Leer el certificado de un patrón con IA» (2026-12-19, «Contrato del API»), con sus
// nombres, tipos y nulos, porque el servidor se construye a la vez y todavía no volcó su contrato. Cuando
// vuelque `contracts/openapi/equipment.json` y se regenere `equipment.contrato.ts`, estos tipos se cambian
// por los generados y cada diferencia se anota: no se absorbe en silencio.

/** Si el servidor tiene clave para leer certificados, y los topes de un PDF. */
export interface DisponibilidadDeLectura {
  readonly lecturaDisponible: boolean;
  readonly maximoBytes: number;
  readonly maximoPaginas: number;
}

/** Un dato leído del certificado: su valor, la página de la que salió y si la lectura es dudosa. */
export interface Leido<T> {
  readonly valor: T | null;
  readonly pagina: number | null;
  readonly dudoso: boolean;
}

/** SUBIDA: se guardó sin leer. FALLIDA: la IA no pudo, y {@link LecturaDeCertificado.motivo} dice por qué. */
export type EstadoDeLectura = 'SUBIDA' | 'PROPUESTA' | 'FALLIDA';

export type MotivoDeFallo = 'NO_ES_CERTIFICADO' | 'SERVICIO_NO_RESPONDE' | 'RESPUESTA_INVALIDA';

/** El PDF guardado, por su huella SHA-256. */
export interface ArchivoDeCertificado {
  readonly huella: string;
  readonly nombre: string;
  readonly paginas: number;
  readonly tamanoBytes: number;
}

/** La incertidumbre propuesta de una unidad: la mayor de los puntos de esa unidad que se leyeron. */
export interface IncertidumbreLeida {
  /** Nulo: la unidad leída no está en el catálogo. */
  readonly idUnidad: string | null;
  /** Como aparece en el certificado. */
  readonly unidadLeida: string;
  /** Nula si no se pudo decidir, como cuando todos los puntos vienen en porcentaje de la lectura. */
  readonly incertidumbre: number | null;
  readonly factorCobertura: number | null;
  readonly pagina: number | null;
  /** El punto del que salió, «40 °C». */
  readonly punto: string | null;
  readonly puntosLeidos: number;
  readonly dudoso: boolean;
  readonly nota: string | null;
}

/** Lo que la IA propone: nada se guarda hasta confirmarlo. El vencimiento nunca se propone. */
export interface PropuestaDeCertificado {
  readonly serie: {
    readonly valor: string | null;
    readonly pagina: number | null;
    readonly coincide: boolean;
  };
  readonly certificado: Leido<string>;
  readonly empresaCalibradora: Leido<string>;
  /** Fecha ISO, «2026-11-12». */
  readonly fechaCalibracion: Leido<string>;
  readonly rango: Leido<string>;
  readonly resolucion: Leido<string>;
  readonly incertidumbres: readonly IncertidumbreLeida[];
}

/** Respuesta 201 de subir un PDF: `POST /reference-standards/{id}/certificate-readings`. */
export interface LecturaDeCertificado {
  /** La lectura, que se cita al confirmar. */
  readonly id: string;
  readonly estado: EstadoDeLectura;
  /** Solo en FALLIDA. */
  readonly motivo: MotivoDeFallo | null;
  readonly archivo: ArchivoDeCertificado;
  /** Solo en PROPUESTA. */
  readonly propuesta: PropuestaDeCertificado | null;
}

/** Cuerpo de `POST /reference-standards/{id}/certificates`. */
export interface ConfirmacionDeCertificado {
  readonly idLectura: string;
  /** Obligatorio, hasta 80. */
  readonly certificado: string;
  /** Hasta 120. */
  readonly empresaCalibradora: string | null;
  /** ISO; no posterior al vencimiento. */
  readonly fechaCalibracion: string | null;
  readonly vencimientoCertificado: string;
  /** Hasta 120. */
  readonly rango: string | null;
  /** Hasta 80. */
  readonly resolucion: string | null;
  /** Puede ir vacía, no faltar. */
  readonly incertidumbres: readonly {
    readonly idUnidad: string;
    readonly incertidumbre: number;
    readonly factorCobertura: number;
  }[];
  /** Obligatorio en true cuando la serie leída no coincide. */
  readonly serieConfirmada: boolean;
}

/** El PDF del certificado vigente, en `ReferenceStandardResponse.certificadoPdf`. */
export interface PdfDelCertificado extends ArchivoDeCertificado {
  /** Instante ISO. */
  readonly subido: string;
  /** El nombre de quien lo subió; nulo: el SuperUsuario. */
  readonly subidoPor: string | null;
}

/** Un certificado que se renovó, en `ReferenceStandardResponse.certificadosAnteriores`. */
export interface CertificadoAnterior {
  readonly id: string;
  readonly certificado: string;
  readonly empresaCalibradora: string | null;
  readonly fechaCalibracion: string | null;
  readonly vencimiento: string;
  /** Instante ISO. */
  readonly reemplazado: string;
  readonly pdf: ArchivoDeCertificado | null;
}

/** `ReferenceStandardResponse` con los dos campos que gana con la lectura de certificados. */
export type PatronConCertificado = Patron & {
  readonly certificadoPdf?: PdfDelCertificado | null;
  /** El más reciente primero. */
  readonly certificadosAnteriores?: readonly CertificadoAnterior[];
};

// --- Fin del contrato escrito a mano -----------------------------------------------------------------

/** Si un fallo es la petición cortada con «Dejar de leer», que no es un error que haya que decir. */
export function esCorte(fallo: unknown): boolean {
  return fallo instanceof DOMException && fallo.name === 'AbortError';
}

/**
 * Cuántos segundos pide esperar un 429 en su {@code Retry-After}, o nulo si no lo dice. Admite los dos
 * formatos de la cabecera: segundos o una fecha HTTP.
 */
export function segundosDeEspera(fallo: unknown, ahora: Date = new Date()): number | null {
  if (!(fallo instanceof HttpErrorResponse) || fallo.status !== 429) {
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
 * <p>Confirmar cambia el patrón, de modo que invalida lo mismo que guardar un patrón desde el catálogo.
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
          this.http.post<PatronConCertificado>(
            `${this.api}/${idPatron}/certificates`,
            confirmacion,
          ),
        ),
      onSuccess: () => {
        // Lo mismo que guardar un patrón desde el catálogo, y sin esperarlo: ver CatalogoApi.
        void this.queryClient.invalidateQueries({ queryKey: CatalogoApi.CLAVE });
        void this.queryClient.invalidateQueries({ queryKey: ['hoja-de-vida'] });
      },
    }));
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

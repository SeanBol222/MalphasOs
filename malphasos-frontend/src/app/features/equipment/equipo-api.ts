import { HttpClient } from '@angular/common/http';
import { inject, Injectable, Signal, signal } from '@angular/core';
import {
  injectInfiniteQuery,
  injectMutation,
  injectQuery,
  injectQueryClient,
  keepPreviousData,
} from '@tanstack/angular-query-experimental';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../environments/environment';
import { DocumentoEnPdf, pedirPdf } from '../../core/api/pdf';
import {
  CambioDeEquipoDeCliente,
  IdentidadDeEquipo,
  UsoDeEquipo,
  ConsultaDeEquipos,
  EquipoDeCliente,
  EquiposDeArea,
  FotoDeEquipo,
  HojaDeVida,
  IntervencionExterna,
  NuevaIntervencionExterna,
  NuevoEquipoDeCliente,
  ResumenDeEquipos,
  ResultadoDelTraslado,
} from '../../core/api/tipos';
import { SedeApi } from '../client/sede-api';
import { rechazadoPorElServidor } from '../../core/errores/traducir';

/**
 * La unica puerta al servidor para los equipos instalados en un area.
 *
 * <p>Es el final de la cadena del catalogo: aqui un modelo deja de ser una entrada de catalogo y pasa
 * a ser <b>una maquina concreta</b>, con su serie, su numero de inventario y su fecha de compra. Es
 * tambien lo que una orden de trabajo toca.
 *
 * <p><b>El alta exige {@code equipment.assign} y no {@code equipment.write}</b>, y esa diferencia es
 * del backend: instalar un equipo en un area es repartir algo a alguien, no editar un catalogo. La
 * misma autoridad protege el traslado.
 *
 * <p>Las claves cuelgan de la de las sedes —{@code ['sedes', idSede, 'areas', idArea, 'equipos']}—,
 * de modo que lo que invalida una sede alcanza a sus equipos. Se pide el area, no la sede, porque es
 * del area de donde cuelgan.
 */
@Injectable({ providedIn: 'root' })
export class EquipoApi {
  private readonly http = inject(HttpClient);
  private readonly queryClient = injectQueryClient();

  private readonly api = `${environment.api}/v1/api`;

  static readonly CLAVE = ['equipos-de-cliente'] as const;

  /**
   * La hoja de vida va fuera de {@link CLAVE} a proposito: su cuarta seccion cambia cuando se cierra un
   * reporte, que es una escritura de otro modulo. {@code ReporteApi} invalida este prefijo al cerrar,
   * y no tendria por que conocer las claves de los equipos.
   */
  static readonly CLAVE_HOJA_DE_VIDA = ['hoja-de-vida'] as const;

  /**
   * El listado del rediseño cuelga de {@link CLAVE}, de modo que dar de alta o de baja un equipo lo
   * recarga. Cerrar un reporte cambia su ultimo servicio, y por eso {@code ReporteApi} lo invalida
   * tambien, igual que la hoja de vida.
   */
  static readonly CLAVE_RESUMEN = [...EquipoApi.CLAVE, 'resumen'] as const;

  static claveDeArea(idArea: string) {
    return [...EquipoApi.CLAVE, idArea] as const;
  }

  /**
   * Todos los equipos de cliente registrados.
   *
   * <p>Sin filtros de consulta, porque el API no los ofrece. Lo que <b>si</b> filtra desde el
   * 2026-10-04 es el servidor, por dueno: un supervisor del cliente recibe solo los equipos de sus
   * clientes. (Este comentario decia que la ausencia de filtros era «la misma que el filtrado por
   * dueno»: cierto hasta ese dia.) Con miles de equipos seguira haciendo falta paginacion.
   */
  listarTodos() {
    return injectQuery(() => ({
      queryKey: EquipoApi.CLAVE,
      queryFn: () =>
        firstValueFrom(this.http.get<EquipoDeCliente[]>(`${this.api}/client-equipments`)),
    }));
  }

  /**
   * La hoja de vida en PDF, compuesta y convertida en el servidor (2026-10-18). Cuelga de la clave de la
   * hoja de vida: lo que la caduca —cerrar un reporte, corregir el catálogo— caduca también su PDF.
   */
  hojaDeVidaEnPdf(id: Signal<string>) {
    return injectQuery(() => ({
      queryKey: [...EquipoApi.CLAVE_HOJA_DE_VIDA, id(), 'pdf'],
      queryFn: (): Promise<DocumentoEnPdf> =>
        pedirPdf(
          this.http,
          `${this.api}/client-equipments/${id()}/life-sheet/pdf`,
          'hoja-de-vida.pdf',
        ),
      enabled: !!id(),
    }));
  }

  /**
   * La hoja de vida como datos (2026-12-05): lo que pinta la ficha del equipo. Cuelga de la clave de la
   * hoja de vida, como su PDF, de modo que cerrar un reporte, corregir el catálogo, poner la foto o anotar
   * lo que hizo otra empresa la recargan. La foto (V58) viaja dentro, como {@code data:} URI.
   */
  hojaDeVida(id: Signal<string>) {
    return injectQuery(() => ({
      queryKey: [...EquipoApi.CLAVE_HOJA_DE_VIDA, id(), 'datos'],
      queryFn: () =>
        firstValueFrom(
          this.http.get<HojaDeVida>(`${this.api}/client-equipments/${id()}/life-sheet`),
        ),
      enabled: !!id(),
    }));
  }

  /**
   * Qué cita al equipo (2026-12-05): de eso depende si su modelo y su serie se corrigen. Lo pide la ventana
   * de edición al abrirse, y no la hoja de vida: con {@code abierta} en falso no hay petición. Sin caché
   * entre aperturas —{@code gcTime: 0}—: lo que importa es lo que hay al abrir, no lo de la vez anterior.
   */
  usoDe(id: Signal<string>, abierta: Signal<boolean>) {
    return injectQuery(() => ({
      // Clave propia, fuera de CLAVE: guardar invalida CLAVE y, con la ventana abierta, volvería a pedirla
      // y la mutación esperaría esa recarga para terminar. Se pide de nuevo en cada apertura.
      queryKey: ['uso-de-equipo', id()],
      queryFn: () =>
        firstValueFrom(this.http.get<UsoDeEquipo>(`${this.api}/client-equipments/${id()}/usage`)),
      enabled: !!id() && abierta(),
      gcTime: 0,
    }));
  }

  /**
   * Corrige el modelo y la serie de un equipo que nada cita (2026-12-05). Caduca el listado y la hoja de
   * vida, que muestran los dos.
   */
  corregirIdentidad() {
    return injectMutation(() => ({
      mutationFn: ({ id, identidad }: { id: string; identidad: IdentidadDeEquipo }) =>
        firstValueFrom(
          this.http.patch<EquipoDeCliente>(
            `${this.api}/client-equipments/${id}/identity`,
            identidad,
          ),
        ),
      onSuccess: () => Promise.all([this.invalidar(), this.invalidarHojaDeVida()]),
    }));
  }

  /** Pone o cambia la foto: un PNG ya reducido, en el campo {@code archivo}. */
  ponerFoto() {
    return injectMutation(() => ({
      mutationFn: ({ id, png }: { id: string; png: Blob }) => {
        const formulario = new FormData();
        formulario.append('archivo', png, 'foto.png');

        return firstValueFrom(
          this.http.patch<FotoDeEquipo>(`${this.api}/client-equipments/${id}/photo`, formulario),
        );
      },
      onSuccess: () => this.invalidarHojaDeVida(),
    }));
  }

  /**
   * Lo que otras empresas le hicieron al equipo (V61, 2026-11-23), de lo más reciente a lo más antiguo.
   * Cuelga de la clave de la hoja de vida: anotar o retirar una caduca también su PDF.
   */
  intervencionesExternas(id: Signal<string>, activa: Signal<boolean>) {
    return injectQuery(() => ({
      queryKey: [...EquipoApi.CLAVE_HOJA_DE_VIDA, id(), 'externas'],
      queryFn: () =>
        firstValueFrom(
          this.http.get<IntervencionExterna[]>(
            `${this.api}/client-equipments/${id()}/external-interventions`,
          ),
        ),
      enabled: !!id() && activa(),
    }));
  }

  /**
   * Anota una. Cambia el último servicio del equipo, así que caduca también el listado, además de la
   * hoja de vida.
   */
  anotarIntervencionExterna() {
    return injectMutation(() => ({
      mutationFn: ({ id, intervencion }: { id: string; intervencion: NuevaIntervencionExterna }) =>
        firstValueFrom(
          this.http.post<IntervencionExterna>(
            `${this.api}/client-equipments/${id}/external-interventions`,
            intervencion,
          ),
        ),
      onSuccess: () => this.invalidarHistorial(),
    }));
  }

  /** La retira: no se borra, deja de contar. */
  retirarIntervencionExterna() {
    return injectMutation(() => ({
      mutationFn: ({ id, idIntervencion }: { id: string; idIntervencion: string }) =>
        firstValueFrom(
          this.http.delete<void>(
            `${this.api}/client-equipments/${id}/external-interventions/${idIntervencion}`,
          ),
        ),
      onSuccess: () => this.invalidarHistorial(),
    }));
  }

  quitarFoto() {
    return injectMutation(() => ({
      mutationFn: (id: string) =>
        firstValueFrom(this.http.delete<void>(`${this.api}/client-equipments/${id}/photo`)),
      onSuccess: () => this.invalidarHojaDeVida(),
    }));
  }

  listarDe(idArea: Signal<string>) {
    return injectQuery(() => ({
      queryKey: EquipoApi.claveDeArea(idArea()),
      queryFn: () =>
        firstValueFrom(
          this.http.get<EquipoDeCliente[]>(`${this.api}/service-areas/${idArea()}/equipments`),
        ),
    }));
  }

  registrar() {
    return injectMutation(() => ({
      mutationFn: ({ idArea, equipo }: { idArea: string; equipo: NuevoEquipoDeCliente }) =>
        firstValueFrom(
          this.http.post<EquipoDeCliente>(`${this.api}/service-areas/${idArea}/equipments`, equipo),
        ),
      onSuccess: () => this.invalidar(),
    }));
  }

  /**
   * Corrige los datos administrativos de un equipo: inventario, proveedor, fecha y valor de compra, y la
   * serie real de uno que tenía la provisional.
   *
   * <p>Una serie real y el modelo no se editan, y no es un olvido del contrato: la serie identifica a la
   * maquina y el modelo dice que maquina es. Cambiar cualquiera de los dos seria decir que esta fila
   * describe otro equipo, no corregir este.
   *
   * <p>Caduca tambien la hoja de vida, que imprime esos datos y desde el 2026-12-05 es donde se corrigen.
   */
  editar() {
    return injectMutation(() => ({
      mutationFn: ({ id, cambio }: { id: string; cambio: CambioDeEquipoDeCliente }) =>
        firstValueFrom(
          this.http.patch<EquipoDeCliente>(`${this.api}/client-equipments/${id}`, cambio),
        ),
      onSuccess: () => Promise.all([this.invalidar(), this.invalidarHojaDeVida()]),
    }));
  }

  /**
   * El listado de equipos, filtrado y paginado en el servidor (2026-10-11), pedido por tandas: la primera
   * página al abrir y la siguiente con {@code siguiente()} (2026-12-04). Cada página es una petición, y
   * las ya traídas se quedan: es el scroll infinito de la pantalla.
   *
   * <p>Mientras llega la primera página de otra búsqueda se queda la anterior a la vista: escribir en el
   * buscador no debe vaciar la tabla en cada tecla.
   */
  resumen(consulta: Signal<ConsultaDeEquipos>) {
    return injectInfiniteQuery(() => {
      const { q, idCliente, idTipoEquipo, resultado, dadosDeBaja, tamano } = consulta();
      const filtros: Record<string, string | number | boolean> = { tamano };
      if (q) filtros['q'] = q;
      if (idCliente) filtros['idCliente'] = idCliente;
      if (idTipoEquipo) filtros['idTipoEquipo'] = idTipoEquipo;
      if (resultado) filtros['resultado'] = resultado;
      if (dadosDeBaja) filtros['dadosDeBaja'] = true;

      return {
        queryKey: [...EquipoApi.CLAVE_RESUMEN, filtros],
        queryFn: ({ pageParam }: { pageParam: number }) =>
          firstValueFrom(
            this.http.get<ResumenDeEquipos>(`${this.api}/client-equipments/overview`, {
              params: { ...filtros, pagina: pageParam },
            }),
          ),
        initialPageParam: 0,
        // La siguiente, mientras queden: la última página dice cuántas hay en total.
        getNextPageParam: (ultima: ResumenDeEquipos) => {
          const pagina = ultima.pagina ?? 0;
          return (pagina + 1) * (ultima.tamano ?? tamano) < (ultima.total ?? 0)
            ? pagina + 1
            : undefined;
        },
        placeholderData: keepPreviousData,
      };
    });
  }

  /**
   * Cuántos equipos cumplen estos filtros, sin traer ninguno: el mismo listado con tamaño 1, del que solo se
   * lee el total (2026-12-06). Lo usan los recuadros de estado de Equipos, uno por resultado, sin añadir nada
   * al servidor. Cuelga de {@link CLAVE_RESUMEN}, así que dar de alta o de baja un equipo lo pone al día.
   */
  recuento(
    consulta: Signal<Omit<ConsultaDeEquipos, 'tamano'>>,
    activa: Signal<boolean> = signal(true),
  ) {
    return injectQuery(() => {
      const { q, idCliente, idTipoEquipo, resultado, dadosDeBaja } = consulta();
      const filtros: Record<string, string | number | boolean> = { tamano: 1 };
      if (q) filtros['q'] = q;
      if (idCliente) filtros['idCliente'] = idCliente;
      if (idTipoEquipo) filtros['idTipoEquipo'] = idTipoEquipo;
      if (resultado) filtros['resultado'] = resultado;
      if (dadosDeBaja) filtros['dadosDeBaja'] = true;

      return {
        queryKey: [...EquipoApi.CLAVE_RESUMEN, 'recuento', filtros],
        queryFn: () =>
          firstValueFrom(
            this.http.get<ResumenDeEquipos>(`${this.api}/client-equipments/overview`, {
              params: filtros,
            }),
          ).then((pagina) => pagina.total ?? 0),
        enabled: activa(),
        placeholderData: keepPreviousData,
      };
    });
  }

  /**
   * Estos equipos y ningun otro, con todo lo que el listado sabe de cada uno: lo pide la ficha de una
   * orden para su alcance. El servidor no filtra por baja cuando se piden por identificador —un equipo
   * dado de baja sigue en la orden en la que entro—.
   *
   * <p><b>En tandas de {@code 100}</b>, el maximo de una pagina, y reunidas en una sola respuesta. Hasta el
   * 2026-10-27 iba en una peticion, y una orden o una sede con mas de cien equipos se quedaba sin los
   * datos de los que pasaban de cien; lo destapo pedirlos para elegir los equipos de una sede entera.
   */
  resumenDe(ids: Signal<readonly string[]>) {
    return injectQuery(() => {
      const ordenados = [...ids()].sort();

      return {
        queryKey: [...EquipoApi.CLAVE_RESUMEN, { ids: ordenados }],
        queryFn: async (): Promise<ResumenDeEquipos> => {
          const tandas: string[][] = [];
          for (let i = 0; i < ordenados.length; i += EquipoApi.POR_PAGINA) {
            tandas.push(ordenados.slice(i, i + EquipoApi.POR_PAGINA));
          }
          const paginas = await Promise.all(
            tandas.map((tanda) =>
              firstValueFrom(
                this.http.get<ResumenDeEquipos>(`${this.api}/client-equipments/overview`, {
                  params: { ids: tanda.join(','), tamano: EquipoApi.POR_PAGINA },
                }),
              ),
            ),
          );
          const filas = paginas.flatMap((pagina) => pagina.filas ?? []);

          return { filas, pagina: 0, tamano: filas.length, total: filas.length };
        },
        enabled: ordenados.length > 0,
      };
    });
  }

  /** El maximo de filas que el listado del servidor entrega por pagina. */
  static readonly POR_PAGINA = 100;

  /**
   * Los equipos en servicio contados por area, de todo el alcance o de un cliente (2026-10-11). Cuelga
   * de {@link CLAVE_RESUMEN}: dar de alta un equipo o cerrar un reporte lo recarga.
   *
   * <p>Admite una senal que la apaga: lo piden pantallas de clientes, y quien lee clientes no siempre
   * puede leer equipos.
   */
  conteoPorArea(idCliente?: Signal<string>, habilitada?: Signal<boolean>) {
    return injectQuery(() => {
      const id = idCliente?.() ?? '';

      return {
        queryKey: [...EquipoApi.CLAVE_RESUMEN, 'por-area', id || 'todos'],
        queryFn: () =>
          firstValueFrom(
            this.http.get<EquiposDeArea[]>(`${this.api}/client-equipments/summary`, {
              params: id ? { idCliente: id } : {},
            }),
          ),
        enabled: habilitada ? habilitada() : true,
      };
    });
  }

  /** Cuántos equipos acepta el servidor en un traslado: de 1 a 500. */
  static readonly TANDA_DEL_TRASLADO = 500;

  /**
   * Pasa equipos a otra área (2026-12-18, cambio 16): {@code PATCH /client-equipments/service-area/{id}}, que
   * responde equipo por equipo —los que pasaron y los que no, con su código—. Solo los del mismo cliente y a
   * un área abierta: lo decide el servidor.
   *
   * <p>El servidor acepta hasta 500 por llamada; con más, van en tandas y se suman. Si falla la primera, la
   * mutación falla con ese error. Si falla una de las siguientes, las anteriores ya pasaron, y la respuesta lo
   * dice. Y no todo fallo es un «no» (2026-12-18): solo 400, 404, 409 y 422 son una decisión del servidor, y
   * entonces esa tanda y las que siguen van en {@code noEnviados}; sin red, con un 408, un 429 o un 5xx el
   * servidor pudo haber hecho el traslado sin que llegara la respuesta, y esa tanda va en
   * {@code sinConfirmar} —las siguientes, que sí no se mandaron, en {@code noEnviados}—.
   *
   * <p>Pasar equipos cambia lo que cuentan la sede, sus áreas, los listados de equipos y la hoja de vida de
   * cada uno. Se caduca todo sin esperar: la ventana se cierra con la respuesta y la ficha se pone al día
   * detrás.
   */
  pasarEquipos() {
    return injectMutation(() => ({
      mutationFn: ({
        idAreaDestino,
        idsEquipos,
      }: {
        idAreaDestino: string;
        idsEquipos: string[];
      }) => this.trasladarEnTandas(idAreaDestino, idsEquipos),
      onSettled: () => {
        void this.queryClient.invalidateQueries({ queryKey: EquipoApi.CLAVE });
        void this.queryClient.invalidateQueries({ queryKey: SedeApi.CLAVE });
        void this.queryClient.invalidateQueries({ queryKey: EquipoApi.CLAVE_HOJA_DE_VIDA });
      },
    }));
  }

  private async trasladarEnTandas(
    idAreaDestino: string,
    idsEquipos: readonly string[],
  ): Promise<TrasladoEnTandas> {
    const resultado: TrasladoEnTandas = {
      trasladados: [],
      rechazados: [],
      noEnviados: [],
      sinConfirmar: [],
      fallo: null,
    };

    for (let desde = 0; desde < idsEquipos.length; desde += EquipoApi.TANDA_DEL_TRASLADO) {
      const tanda = idsEquipos.slice(desde, desde + EquipoApi.TANDA_DEL_TRASLADO);

      try {
        const respuesta = await firstValueFrom(
          this.http.patch<ResultadoDelTraslado>(
            `${this.api}/client-equipments/service-area/${idAreaDestino}`,
            { idsEquipos: tanda },
          ),
        );
        resultado.trasladados.push(...(respuesta.trasladados ?? []));
        resultado.rechazados.push(...(respuesta.rechazados ?? []));
      } catch (fallo) {
        if (desde === 0) {
          throw fallo;
        }
        const siguiente = desde + EquipoApi.TANDA_DEL_TRASLADO;
        if (rechazadoPorElServidor(fallo)) {
          resultado.noEnviados.push(...idsEquipos.slice(desde));
        } else {
          resultado.sinConfirmar.push(...tanda);
          resultado.noEnviados.push(...idsEquipos.slice(siguiente));
        }
        resultado.fallo = fallo;

        break;
      }
    }

    return resultado;
  }

  /** Da de baja el equipo. Como todo aqui, queda inactivo con su historia intacta. */
  darDeBaja() {
    return injectMutation(() => ({
      mutationFn: (id: string) =>
        firstValueFrom(this.http.delete<void>(`${this.api}/client-equipments/${id}`)),
      onSuccess: () => this.invalidar(),
    }));
  }

  /** Sin esperar el listado: la hoja de vida es lo que está a la vista. */
  private async invalidarHistorial(): Promise<void> {
    void this.queryClient.invalidateQueries({ queryKey: EquipoApi.CLAVE });
    await this.invalidarHojaDeVida();
  }

  private async invalidarHojaDeVida(): Promise<void> {
    await this.queryClient.invalidateQueries({ queryKey: EquipoApi.CLAVE_HOJA_DE_VIDA });
  }

  private async invalidar(): Promise<void> {
    await Promise.all([
      this.queryClient.invalidateQueries({ queryKey: EquipoApi.CLAVE }),
      // Las areas viven bajo la sede, y cuantos equipos tiene un area es algo que esa rama muestra.
      this.queryClient.invalidateQueries({ queryKey: SedeApi.CLAVE }),
    ]);
  }
}

/**
 * Lo que respondió el traslado, sumado entre tandas: los que pasaron, los rechazados con su código, y, si una
 * tanda que no era la primera falló, los que no se llegaron a mandar, los que no se sabe si pasaron —la tanda
 * que falló sin que el servidor decidiera— y el fallo.
 */
export interface TrasladoEnTandas {
  readonly trasladados: string[];
  readonly rechazados: NonNullable<ResultadoDelTraslado['rechazados']>;
  readonly noEnviados: string[];
  readonly sinConfirmar: string[];
  fallo: unknown;
}

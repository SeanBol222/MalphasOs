import { HttpClient } from '@angular/common/http';
import { inject, Injectable, Signal } from '@angular/core';
import {
  injectInfiniteQuery,
  injectMutation,
  injectQuery,
  injectQueryClient,
  keepPreviousData,
} from '@tanstack/angular-query-experimental';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  AsignacionDePatrones,
  AsignacionDeProtocolos,
  CambioDeTipoDeEquipo,
  ConsultaDeEquiposDelCatalogo,
  ConsultaDeModelos,
  ConsultaDeTipos,
  ConteosDelCatalogo,
  EquipoDeCatalogo,
  Fabricante,
  FichaTecnica,
  Magnitud,
  Marca,
  Modelo,
  NuevaVerificacionDeTipo,
  NuevoEquipoDeCatalogo,
  NuevoFabricante,
  NuevoModelo,
  NuevoNombre,
  NuevasIncertidumbres,
  NuevoPatron,
  NuevoProtocolo,
  Patron,
  PatronesDeVerificacion,
  NuevoTipoDeEquipo,
  Protocolo,
  ProtocoloAsignado,
  ProtocolosDeTipo,
  ResumenDeEquiposDelCatalogo,
  ResumenDeModelos,
  ResumenDeTipos,
  TipoDeEquipo,
  UnidadDeMedida,
} from '../../core/api/tipos';

/** Una unidad con el nombre de su magnitud: lo que un desplegable de unidades necesita para decirla. */
export interface UnidadConMagnitud extends UnidadDeMedida {
  readonly magnitud: string;
  /**
   * El código estable de su magnitud —«masa», «temperatura»—: con él una calibración ofrece solo las
   * unidades de su familia (V75), sin depender de cómo se escriba el nombre.
   */
  readonly codigoMagnitud: string;
}

/**
 * La unica puerta al servidor para el catalogo de equipos: sus cinco piezas.
 *
 * <p><b>Por que cinco y no una.</b> El catalogo no describe «un equipo», describe la cadena por la
 * que se llega a uno: una <b>marca</b> y un <b>tipo</b> se combinan en un <b>equipo</b> —«tensiometro
 * Welch Allyn»—, y ese equipo con un <b>fabricante</b> forma un <b>modelo</b>, que es lo que se
 * instala en un area. Separarlas es lo que permite que dos clientes compartan el mismo modelo sin
 * duplicar nada, y es del esquema: son cinco tablas.
 *
 * <p>Van en un solo servicio, al contrario que los agregados de {@code client}, y es a proposito: las
 * cinco se consultan juntas en cada pantalla del catalogo, porque ninguna respuesta trae nombres y
 * todas hay que cruzarlas para pintar una fila legible. Repartirlas en cinco servicios obligaria a
 * inyectar los cinco en cada sitio.
 *
 * <p>Toda escritura invalida el catalogo entero. Es barato —son listas cortas— y evita razonar sobre
 * que pieza depende de cual: crear una marca cambia lo que puede elegirse al crear un equipo.
 *
 * <p><b>Y la invalidacion no se espera</b>, al contrario que en el resto de los servicios. TanStack
 * aguarda la promesa que devuelve {@code onSuccess} antes de resolver la mutacion, de modo que
 * devolverla encadenaba cada alta con la recarga completa del catalogo: el panel que crea un modelo con
 * sus piezas hace cinco llamadas en serie, y cada una se quedaba esperando cuatro consultas que no
 * necesitaba. Se descubrio porque la prueba de ese panel se colgaba en el segundo paso.
 */
@Injectable({ providedIn: 'root' })
export class CatalogoApi {
  private readonly http = inject(HttpClient);
  private readonly queryClient = injectQueryClient();

  private readonly api = `${environment.api}/v1/api`;

  static readonly CLAVE = ['catalogo'] as const;

  private static clave(pieza: string) {
    return [...CatalogoApi.CLAVE, pieza] as const;
  }

  // --- Marcas ---------------------------------------------------------------

  /** Admite una señal que la apaga: el alta de un equipo del catálogo las pide solo al abrirse. */
  listarMarcas(habilitada?: Signal<boolean>) {
    return this.listar<Marca>('marcas', 'brands', habilitada);
  }

  crearMarca() {
    return this.crear<Marca, NuevoNombre>('brands');
  }

  renombrarMarca() {
    return this.editar<Marca, NuevoNombre>('brands');
  }

  retirarMarca() {
    return this.retirar('brands');
  }

  // --- Tipos de equipo ------------------------------------------------------

  /** Admite una señal que la apaga: el alta de un equipo del catálogo los pide solo al abrirse. */
  listarTipos(habilitada?: Signal<boolean>) {
    return this.listar<TipoDeEquipo>('tipos', 'equipment-types', habilitada);
  }

  /**
   * El listado de tipos, de quince en quince, buscado y ordenado en el servidor, con sus modelos y su
   * protocolo contados (2026-12-04). Cuelga de la clave de los tipos, así que toda escritura del catálogo
   * lo recarga.
   */
  resumenDeTipos(consulta: Signal<ConsultaDeTipos>) {
    return injectInfiniteQuery(() => {
      const { orden, tamano, ...resto } = consulta();
      const filtros: Record<string, string | number> = { tamano, orden, ...definidos(resto) };

      return {
        queryKey: [...CatalogoApi.clave('tipos'), 'resumen', filtros],
        queryFn: ({ pageParam }: { pageParam: number }) =>
          firstValueFrom(
            this.http.get<ResumenDeTipos>(`${this.api}/equipment-types/overview`, {
              params: { ...filtros, pagina: pageParam },
            }),
          ),
        initialPageParam: 0,
        // La siguiente, mientras queden: la última página dice cuántos hay en total.
        getNextPageParam: (ultima: ResumenDeTipos) => {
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
   * Cuántas piezas vigentes hay de cada clase, para las pestañas: una petición con siete números, en vez
   * de las siete listas enteras (2026-12-04).
   */
  conteos() {
    return injectQuery(() => ({
      queryKey: CatalogoApi.clave('conteos'),
      queryFn: () =>
        firstValueFrom(this.http.get<ConteosDelCatalogo>(`${this.api}/catalog/counts`)),
    }));
  }

  /** Un tipo por su identificador, para la pantalla de edicion. */
  detalleTipo(id: Signal<string>) {
    return injectQuery(() => ({
      queryKey: [...CatalogoApi.clave('tipos'), id()],
      queryFn: () =>
        firstValueFrom(this.http.get<TipoDeEquipo>(`${this.api}/equipment-types/${id()}`)),
    }));
  }

  crearTipo() {
    return this.crear<TipoDeEquipo, NuevoTipoDeEquipo>('equipment-types');
  }

  editarTipo() {
    return this.editar<TipoDeEquipo, CambioDeTipoDeEquipo>('equipment-types');
  }

  retirarTipo() {
    return this.retirar('equipment-types');
  }

  /**
   * Declara que se verifica en un tipo: una magnitud por verificacion, con su unidad, su modalidad y
   * en que valores, en orden y con repetidos si hace falta. (Decia tambien «cuantas lecturas por
   * punto»: salio el 2026-12-14, y desde entonces en cada punto se toma una.)
   *
   * <p>Tiene ruta propia y no entra en la edicion general porque no es un dato mas: decide como se
   * verifica el equipo, y el backend la separo para que cambiarla sea una decision explicita.
   *
   * <p><b>Se manda la lista entera</b>, y el backend lo exige asi: por separado existiria el instante
   * en que un tipo dice verificar temperatura contra un patron constante sin decir contra que valor.
   * Una lista vacia significa que el tipo deja de verificarse, y las verificaciones anteriores quedan
   * retiradas, no borradas -- con ellas se firmaron reportes.
   *
   * <p>La ruta se llamaba `/verification-mode` y recibia una sola modalidad. Desde el 2026-10-03 es
   * `/verifications` y recibe la lista: un termohigrometro se verifica en dos magnitudes.
   */
  declararVerificaciones() {
    return injectMutation(() => ({
      mutationFn: ({
        id,
        verificaciones,
      }: {
        id: string;
        verificaciones: readonly NuevaVerificacionDeTipo[];
      }) =>
        firstValueFrom(
          this.http.patch<TipoDeEquipo>(`${this.api}/equipment-types/${id}/verifications`, {
            verificaciones,
          }),
        ),
      onSuccess: () => this.invalidar(),
    }));
  }

  // --- Catalogo metrologico -------------------------------------------------

  /**
   * Las magnitudes que se pueden verificar.
   *
   * <p>Se consulta una vez y se queda en cache: son datos de referencia sembrados que nadie edita, asi
   * que no hay nada que invalidar. El `staleTime` infinito lo dice explicitamente en vez de dejar que
   * TanStack Query recargue por costumbre.
   *
   * <p><b>La clave vive FUERA del prefijo `catalogo`</b>, y no es cosmetica: toda escritura de este
   * servicio invalida `['catalogo']` entero, de modo que con la clave dentro cada alta de una marca
   * habria vuelto a pedir las veinte magnitudes y sus unidades. Lo delato una prueba que acabo con dos
   * peticiones abiertas despues de guardar.
   */
  listarMagnitudes() {
    return injectQuery(() => this.opcionesDeMagnitudes());
  }

  /**
   * Las unidades de una magnitud.
   *
   * <p>Por magnitud y no todas de golpe, porque es lo que la pantalla necesita: elegida la magnitud, se
   * ofrecen solo sus unidades. El servidor responde 404 si la magnitud no existe, para que una lista
   * vacia no se confunda con una magnitud sin unidades.
   */
  listarUnidades(magnitudId: () => string | undefined) {
    return injectQuery(() => ({
      ...this.opcionesDeUnidades(magnitudId() ?? ''),
      enabled: !!magnitudId(),
    }));
  }

  /**
   * Todas las unidades del catalogo metrologico, cada una con el nombre de su magnitud: lo que un
   * desplegable de calibracion necesita —«°C · Temperatura»— para elegir un parametro por su unidad.
   *
   * <p><b>Se arma con las cachés que ya existen</b>, la de magnitudes y la de las unidades de cada una, con
   * `ensureQueryData`: lo que otra pantalla ya pidio no se vuelve a pedir, y lo que esta pide queda para
   * ellas. Antes eran las mismas peticiones en una clave aparte.
   *
   * <p><b>Si una magnitud falla, falla la consulta</b> y lo dice, en vez de ofrecer unos selectores a los que
   * les faltan las unidades de esa magnitud sin que nadie lo note. Al reintentar, las magnitudes que ya
   * llegaron salen de la cache y solo se vuelve a pedir la que fallo.
   */
  unidadesConMagnitud(habilitada?: Signal<boolean>) {
    return injectQuery(() => ({
      // Sin señal, siempre encendida: la calibración del catálogo y las incertidumbres de un patrón las
      // necesitan al abrirse. La ventana de un patrón la apaga si no declara incertidumbres, porque solo las
      // pide para nombrarlas; la de leer un certificado, hasta llegar a revisar lo leído.
      enabled: habilitada ? habilitada() : true,
      queryKey: ['metrologia', 'unidades'],
      queryFn: async (): Promise<UnidadConMagnitud[]> => {
        const magnitudes = await this.queryClient.ensureQueryData(this.opcionesDeMagnitudes());
        const respuestas = await Promise.allSettled(
          magnitudes.map((magnitud) =>
            this.queryClient.ensureQueryData(this.opcionesDeUnidades(magnitud.id!)),
          ),
        );
        const fallida = respuestas.find((r): r is PromiseRejectedResult => r.status === 'rejected');

        if (fallida) {
          throw fallida.reason;
        }

        return respuestas.flatMap((respuesta, i) =>
          (respuesta as PromiseFulfilledResult<UnidadDeMedida[]>).value.map((unidad) => ({
            ...unidad,
            magnitud: magnitudes[i].nombre ?? '',
            codigoMagnitud: magnitudes[i].codigo ?? '',
          })),
        );
      },
      staleTime: Infinity,
    }));
  }

  private opcionesDeMagnitudes() {
    return {
      queryKey: ['metrologia', 'magnitudes'],
      queryFn: () => firstValueFrom(this.http.get<Magnitud[]>(`${this.api}/magnitudes`)),
      staleTime: Infinity,
    };
  }

  private opcionesDeUnidades(magnitudId: string) {
    return {
      queryKey: ['metrologia', 'magnitudes', magnitudId, 'unidades'],
      queryFn: () =>
        firstValueFrom(
          this.http.get<UnidadDeMedida[]>(`${this.api}/magnitudes/${magnitudId}/units`),
        ),
      staleTime: Infinity,
    };
  }

  // --- Fabricantes ----------------------------------------------------------

  /** Admite una señal que la apaga: el alta de un modelo los pide solo al abrirse. */
  listarFabricantes(habilitada?: Signal<boolean>) {
    return this.listar<Fabricante>('fabricantes', 'manufacturers', habilitada);
  }

  crearFabricante() {
    return this.crear<Fabricante, NuevoFabricante>('manufacturers');
  }

  editarFabricante() {
    return this.editar<Fabricante, NuevoFabricante>('manufacturers');
  }

  retirarFabricante() {
    return this.retirar('manufacturers');
  }

  // --- Equipos del catalogo: tipo x marca -----------------------------------

  /** Admite una señal que la apaga: el alta de un modelo los pide solo al abrirse. */
  listarEquipos(habilitada?: Signal<boolean>) {
    return this.listar<EquipoDeCatalogo>('equipos', 'equipments', habilitada);
  }

  /**
   * Los equipos del catálogo, de quince en quince, con el nombre de su tipo y de su marca, buscados y
   * ordenados en el servidor (2026-12-04). Cuelga de la clave de los equipos, así que toda escritura
   * del catálogo lo recarga.
   */
  resumenDeEquipos(consulta: Signal<ConsultaDeEquiposDelCatalogo>) {
    return injectInfiniteQuery(() => {
      const { orden, tamano, ...resto } = consulta();
      const filtros: Record<string, string | number> = { tamano, orden, ...definidos(resto) };

      return {
        queryKey: [...CatalogoApi.clave('equipos'), 'resumen', filtros],
        queryFn: ({ pageParam }: { pageParam: number }) =>
          firstValueFrom(
            this.http.get<ResumenDeEquiposDelCatalogo>(`${this.api}/equipments/overview`, {
              params: { ...filtros, pagina: pageParam },
            }),
          ),
        initialPageParam: 0,
        // La siguiente, mientras queden: la última página dice cuántos hay en total.
        getNextPageParam: (ultima: ResumenDeEquiposDelCatalogo) => {
          const pagina = ultima.pagina ?? 0;
          return (pagina + 1) * (ultima.tamano ?? tamano) < (ultima.total ?? 0)
            ? pagina + 1
            : undefined;
        },
        placeholderData: keepPreviousData,
      };
    });
  }

  crearEquipo() {
    return this.crear<EquipoDeCatalogo, NuevoEquipoDeCatalogo>('equipments');
  }

  retirarEquipo() {
    return this.retirar('equipments');
  }

  // --- Modelos: equipo x fabricante -----------------------------------------

  listarModelos(habilitada?: Signal<boolean>) {
    return this.listar<Modelo>('modelos', 'models', habilitada);
  }

  /**
   * Los modelos del catálogo, de quince en quince, con su tipo, su marca y su fabricante por nombre,
   * buscados y ordenados en el servidor (2026-12-04). Cuelga de la clave de los modelos, así que toda
   * escritura del catálogo lo recarga.
   */
  resumenDeModelos(consulta: Signal<ConsultaDeModelos>) {
    return injectInfiniteQuery(() => {
      const { orden, tamano, ...resto } = consulta();
      const filtros: Record<string, string | number> = { tamano, orden, ...definidos(resto) };

      return {
        queryKey: [...CatalogoApi.clave('modelos'), 'resumen', filtros],
        queryFn: ({ pageParam }: { pageParam: number }) =>
          firstValueFrom(
            this.http.get<ResumenDeModelos>(`${this.api}/models/overview`, {
              params: { ...filtros, pagina: pageParam },
            }),
          ),
        initialPageParam: 0,
        // La siguiente, mientras queden: la última página dice cuántos hay en total.
        getNextPageParam: (ultima: ResumenDeModelos) => {
          const pagina = ultima.pagina ?? 0;
          return (pagina + 1) * (ultima.tamano ?? tamano) < (ultima.total ?? 0)
            ? pagina + 1
            : undefined;
        },
        placeholderData: keepPreviousData,
      };
    });
  }

  crearModelo() {
    return this.crear<Modelo, NuevoModelo>('models');
  }

  retirarModelo() {
    return this.retirar('models');
  }

  /** Un modelo por su identificador, para la pantalla de su ficha tecnica. */
  detalleModelo(id: Signal<string>) {
    return injectQuery(() => ({
      queryKey: [...CatalogoApi.clave('modelos'), id()],
      queryFn: () => firstValueFrom(this.http.get<Modelo>(`${this.api}/models/${id()}`)),
    }));
  }

  /**
   * Reemplaza la ficha tecnica entera: lo que no viaje queda vacio en el servidor. Tiene ruta propia,
   * como el nombre y el INVIMA.
   */
  describirModelo() {
    return injectMutation(() => ({
      mutationFn: ({ id, ficha }: { id: string; ficha: FichaTecnica }) =>
        firstValueFrom(this.http.patch<Modelo>(`${this.api}/models/${id}/technical-sheet`, ficha)),
      onSuccess: () => this.invalidar(),
    }));
  }

  /** El registro INVIMA de un modelo, que tambien tiene ruta propia en el backend. */
  anotarInvima() {
    return injectMutation(() => ({
      mutationFn: ({ id, invima }: { id: string; invima: string }) =>
        firstValueFrom(this.http.patch<Modelo>(`${this.api}/models/${id}/invima`, { invima })),
      onSuccess: () => this.invalidar(),
    }));
  }

  // --- Protocolos de mantenimiento ------------------------------------------

  listarProtocolos() {
    return this.listar<Protocolo>('protocolos', 'protocols');
  }

  crearProtocolo() {
    return this.crear<Protocolo, NuevoProtocolo>('protocols');
  }

  editarProtocolo() {
    return this.editar<Protocolo, NuevoProtocolo>('protocols');
  }

  retirarProtocolo() {
    return this.retirar('protocols');
  }

  /** Los equipos patrón de la empresa (2026-10-14), vigentes y retirados, por nombre. */
  listarPatrones(habilitada?: Signal<boolean>) {
    return this.listar<Patron>('patrones', 'reference-standards', habilitada);
  }

  /**
   * Un equipo patron por su identificador, con lo que declara su certificado. Se pide uno y no la lista:
   * la lista de cientos de patrones solo se pide para elegir, y la pagina de las incertidumbres lee el que
   * va a editar, fresco.
   */
  detallePatron(id: Signal<string>) {
    return injectQuery(() => ({
      queryKey: [...CatalogoApi.clave('patrones'), id()],
      queryFn: () =>
        firstValueFrom(this.http.get<Patron>(`${this.api}/reference-standards/${id()}`)),
      enabled: !!id(),
    }));
  }

  crearPatron() {
    return this.crear<Patron, NuevoPatron>('reference-standards');
  }

  /** Corregir o renovar el certificado: van los cinco campos. */
  editarPatron() {
    return this.editar<Patron, NuevoPatron>('reference-standards');
  }

  retirarPatron() {
    return this.retirar('reference-standards');
  }

  /**
   * Las incertidumbres que declara el certificado de un patrón (V70): la lista entera, una por unidad.
   * Vacía, las quita todas. Cambiar el número del certificado, con `editarPatron`, las borra.
   */
  declararIncertidumbres() {
    return injectMutation(() => ({
      mutationFn: ({ id, cuerpo }: { id: string; cuerpo: NuevasIncertidumbres }) =>
        firstValueFrom(
          this.http.patch<Patron>(`${this.api}/reference-standards/${id}/uncertainties`, cuerpo),
        ),
      onSuccess: () => this.invalidar(),
    }));
  }

  /** Los protocolos de un tipo, en orden de prioridad. Vacio sin identificador: el alta aun no lo tiene. */
  /**
   * Los protocolos de todos los tipos a la vez, para el listado de tipos (2026-10-11): una petición en
   * lugar de una por tipo. Cuelga del catálogo, así que asignar o retirar protocolos lo recarga.
   */
  protocolosPorTipo() {
    return injectQuery(() => ({
      queryKey: [...CatalogoApi.clave('protocolos'), 'por-tipo'],
      queryFn: () =>
        firstValueFrom(this.http.get<ProtocolosDeTipo[]>(`${this.api}/protocols/by-type`)),
    }));
  }

  protocolosDeTipo(id: Signal<string>) {
    return injectQuery(() => ({
      queryKey: [...CatalogoApi.clave('tipos'), id(), 'protocolos'],
      queryFn: () =>
        firstValueFrom(
          this.http.get<ProtocoloAsignado[]>(`${this.api}/equipment-types/${id()}/protocols`),
        ),
      enabled: !!id(),
    }));
  }

  /**
   * Fija los protocolos de un tipo: la lista entera, en el orden de su prioridad. No se manda ninguna
   * prioridad; el servidor la deriva de la posicion, para que no pueda llegar un hueco ni una repetida.
   */
  asignarProtocolos() {
    return injectMutation(() => ({
      mutationFn: ({ id, asignacion }: { id: string; asignacion: AsignacionDeProtocolos }) =>
        firstValueFrom(
          this.http.patch<ProtocoloAsignado[]>(
            `${this.api}/equipment-types/${id}/protocols`,
            asignacion,
          ),
        ),
      onSuccess: () => this.invalidar(),
    }));
  }

  /** Los patrones de cada verificación vigente de un tipo (V60), una entrada por verificación. */
  patronesDeVerificaciones(id: Signal<string>) {
    return injectQuery(() => ({
      queryKey: [...CatalogoApi.clave('tipos'), id(), 'patrones'],
      queryFn: () =>
        firstValueFrom(
          this.http.get<PatronesDeVerificacion[]>(
            `${this.api}/equipment-types/${id()}/reference-standards`,
          ),
        ),
      enabled: !!id(),
    }));
  }

  /** Fija los patrones de una verificación: la lista entera. Vacía, los quita todos. */
  asignarPatrones() {
    return injectMutation(() => ({
      mutationFn: ({
        id,
        idVerificacion,
        asignacion,
      }: {
        id: string;
        idVerificacion: string;
        asignacion: AsignacionDePatrones;
      }) =>
        firstValueFrom(
          this.http.patch<PatronesDeVerificacion>(
            `${this.api}/equipment-types/${id}/verifications/${idVerificacion}/reference-standards`,
            asignacion,
          ),
        ),
      onSuccess: () => this.invalidar(),
    }));
  }

  // --- Las cinco piezas se manejan igual ------------------------------------

  private listar<T>(pieza: string, recurso: string, habilitada?: Signal<boolean>) {
    return injectQuery(() => ({
      queryKey: CatalogoApi.clave(pieza),
      queryFn: () => firstValueFrom(this.http.get<T[]>(`${this.api}/${recurso}`)),
      enabled: habilitada ? habilitada() : true,
    }));
  }

  private crear<T, C>(recurso: string) {
    return injectMutation(() => ({
      mutationFn: (cuerpo: C) =>
        firstValueFrom(this.http.post<T>(`${this.api}/${recurso}`, cuerpo)),
      onSuccess: () => this.invalidar(),
    }));
  }

  private editar<T, C>(recurso: string) {
    return injectMutation(() => ({
      mutationFn: ({ id, cambio }: { id: string; cambio: C }) =>
        firstValueFrom(this.http.patch<T>(`${this.api}/${recurso}/${id}`, cambio)),
      onSuccess: () => this.invalidar(),
    }));
  }

  private retirar(recurso: string) {
    return injectMutation(() => ({
      mutationFn: (id: string) =>
        firstValueFrom(this.http.delete<void>(`${this.api}/${recurso}/${id}`)),
      onSuccess: () => this.invalidar(),
    }));
  }

  private invalidar(): void {
    // Sin `return`: ver la nota de la clase. La recarga ocurre igual, pero no bloquea a quien escribio.
    void this.queryClient.invalidateQueries({ queryKey: CatalogoApi.CLAVE });
    // La hoja de vida imprime el uso del tipo y la ficha del modelo: una escritura del catalogo la deja
    // vieja. Solo se recargan las que esten abiertas, que casi nunca es ninguna.
    void this.queryClient.invalidateQueries({ queryKey: ['hoja-de-vida'] });
  }
}

/**
 * Los filtros que llevan valor, como parámetros (2026-12-06): un texto vacío o un filtro sin poner no
 * viajan, y un sí o un no van como «true» o «false», que es como los lee el servidor.
 */
function definidos(filtros: Record<string, string | boolean | undefined>): Record<string, string> {
  return Object.fromEntries(
    Object.entries(filtros)
      .filter(([, valor]) => valor !== undefined && valor !== '')
      .map(([clave, valor]) => [clave, String(valor)]),
  );
}

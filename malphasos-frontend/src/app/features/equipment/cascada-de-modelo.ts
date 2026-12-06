import { Signal, computed, inject } from '@angular/core';
import { Modelo } from '../../core/api/tipos';
import { CatalogoApi } from './catalogo-api';

/** Lo elegido en los dos primeros desplegables: acotan el tercero. */
export interface EleccionDeModelo {
  readonly idTipo: string;
  readonly idMarca: string;
}

export interface Opcion {
  readonly id: string;
  readonly nombre: string;
}

/**
 * El modelo de un equipo se elige de lo general a lo concreto: tipo, marca y modelo (2026-10-04). Vivía en
 * el alta de un equipo; el 2026-12-05 se sacó aquí para que la corrección del modelo, desde la hoja de vida,
 * ofrezca exactamente las mismas listas.
 *
 * <p>Solo se ofrecen las marcas que tienen algún modelo activo de ese tipo: una sin modelos llevaría a una
 * lista vacía. Y cada modelo lleva su fabricante al lado, que es lo que distingue dos que se llamen igual.
 *
 * <p>Se llama en un contexto de inyección. Con {@code habilitada}, las cinco consultas del catálogo esperan a
 * que haga falta: la hoja de vida no las pide hasta que se abre la ventana y el equipo resulta corregible.
 */
export function cascadaDeModelo(eleccion: Signal<EleccionDeModelo>, habilitada?: Signal<boolean>) {
  const catalogo = inject(CatalogoApi);
  const modelos = catalogo.listarModelos(habilitada);
  const equipos = catalogo.listarEquipos(habilitada);
  const tipos = catalogo.listarTipos(habilitada);
  const marcas = catalogo.listarMarcas(habilitada);
  const fabricantes = catalogo.listarFabricantes(habilitada);

  /** Los modelos activos, agrupados por la combinación de tipo y marca de la que cuelgan. */
  const modelosPorEquipo = computed(() => {
    const grupos = new Map<string, Modelo[]>();

    for (const modelo of modelos.data() ?? []) {
      if (!modelo.estadoActivo || !modelo.idEquipo) {
        continue;
      }
      grupos.set(modelo.idEquipo, [...(grupos.get(modelo.idEquipo) ?? []), modelo]);
    }

    return grupos;
  });

  /** Los tipos activos, por nombre: es lo primero que se sabe de un aparato. */
  const tiposOfrecidos = computed<Opcion[]>(() =>
    (tipos.data() ?? [])
      .filter((tipo) => tipo.estadoActivo)
      .map((tipo) => ({ id: tipo.id!, nombre: tipo.nombre ?? '' }))
      .sort((uno, otro) => uno.nombre.localeCompare(otro.nombre, 'es')),
  );

  const marcasOfrecidas = computed<Opcion[]>(() => {
    const idTipo = eleccion().idTipo;

    if (!idTipo) {
      return [];
    }

    const nombres = new Map(
      (marcas.data() ?? []).filter((m) => m.estadoActivo).map((m) => [m.id!, m.nombre ?? '']),
    );

    return (equipos.data() ?? [])
      .filter(
        (equipo) =>
          equipo.estadoActivo &&
          equipo.idTipoEquipo === idTipo &&
          nombres.has(equipo.idMarca!) &&
          (modelosPorEquipo().get(equipo.id!)?.length ?? 0) > 0,
      )
      .map((equipo) => ({ id: equipo.idMarca!, nombre: nombres.get(equipo.idMarca!) ?? '' }))
      .sort((una, otra) => una.nombre.localeCompare(otra.nombre, 'es'));
  });

  const modelosOfrecidos = computed(() => {
    const { idTipo, idMarca } = eleccion();
    const equipo = (equipos.data() ?? []).find(
      (e) => e.estadoActivo && e.idTipoEquipo === idTipo && e.idMarca === idMarca,
    );

    if (!equipo) {
      return [];
    }

    const porId = new Map((fabricantes.data() ?? []).map((f) => [f.id, f.nombre]));

    return (modelosPorEquipo().get(equipo.id!) ?? [])
      .map((modelo) => ({
        id: modelo.id!,
        etiqueta: `${modelo.nombre ?? 'Sin nombre'} · ${
          porId.get(modelo.idFabricante!) ?? 'Fabricante no disponible'
        }`,
      }))
      .sort((uno, otro) => uno.etiqueta.localeCompare(otro.etiqueta, 'es'));
  });

  /** Se eligió un tipo del que el catálogo no tiene ningún modelo todavía. */
  const tipoSinModelos = computed(
    () => !!eleccion().idTipo && modelos.isSuccess() && marcasOfrecidas().length === 0,
  );

  /** Que no haya modelos es distinto de que no hayan llegado todavía. */
  const sinModelos = computed(() => modelos.isSuccess() && modelosPorEquipo().size === 0);

  /** Si ya llegaron las cinco listas: antes, las opciones estarían a medias. */
  const listo = computed(
    () =>
      modelos.isSuccess() &&
      equipos.isSuccess() &&
      tipos.isSuccess() &&
      marcas.isSuccess() &&
      fabricantes.isSuccess(),
  );

  /** El tipo y la marca de un modelo, para dejar los desplegables en el que un equipo ya tiene. */
  function tipoYMarcaDe(idModelo: string | undefined): EleccionDeModelo | null {
    const modelo = (modelos.data() ?? []).find((m) => m.id === idModelo);
    const equipo = (equipos.data() ?? []).find((e) => e.id === modelo?.idEquipo);

    return equipo ? { idTipo: equipo.idTipoEquipo ?? '', idMarca: equipo.idMarca ?? '' } : null;
  }

  return {
    tiposOfrecidos,
    marcasOfrecidas,
    modelosOfrecidos,
    tipoSinModelos,
    sinModelos,
    listo,
    tipoYMarcaDe,
  };
}

import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { debounceTime, distinctUntilChanged, map } from 'rxjs';
import { ClienteApi } from '../cliente-api';
import { Sesion } from '../../../core/auth/sesion';
import {
  ConsultaDeClientes,
  ETIQUETA_DE_IDENTIFICACION,
  FilaDeResumenDeClientes,
} from '../../../core/api/tipos';
import { traducirError } from '../../../core/errores/traducir';
import { fechaCorta } from '../../../core/fechas';
import { AlLlegar } from '../../../shared/al-llegar/al-llegar';

/** Cuántos clientes trae cada tanda: los primeros al abrir y otros tantos al bajar (2026-12-04). */
export const TAMANO_DE_TANDA = 15;

/** Lo que espera el buscador antes de preguntar: una petición por palabra, no por tecla. */
export const ESPERA_DEL_BUSCADOR_MS = 300;

/**
 * Los clientes registrados, con lo que tienen: sedes, ciudades, equipos y el último servicio. Cierra la
 * mitad de lectura de RF-08.
 *
 * <p><b>Rehecha el 2026-10-11 con el rediseño</b> —la maqueta «A-Clientes»— y <b>otra vez el
 * 2026-12-04</b>: hasta entonces pedía los clientes enteros con sus contactos, las sedes con todas sus
 * áreas, los equipos de cada área y las 1350 ciudades, y lo sumaba aquí. Ahora lo cuenta el servidor
 * —{@code GET /clients/overview}—, que además busca y pagina, y la lista se recorre bajando, de
 * {@link TAMANO_DE_TANDA} en {@link TAMANO_DE_TANDA}, como Equipos.
 *
 * <p>Los equipos los cuenta el servidor solo para quien puede leerlos, y sin {@code equipment.read} sus
 * columnas no salen. Las ciudades vienen con nombre, así que ya no dependen de {@code location.read}.
 */
@Component({
  selector: 'app-lista-clientes',
  imports: [RouterLink, ReactiveFormsModule, AlLlegar],
  templateUrl: './lista-clientes.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ListaClientes {
  private readonly sesion = inject(Sesion);

  /**
   * Quien da de alta clientes, que no es quien solo los consulta: el supervisor de un cliente ve
   * el suyo y no tiene un «Nuevo cliente» que el servidor le rechazaría (2026-10-26).
   */
  protected readonly creaClientes = computed(() => this.sesion.puede('client.write'));
  protected readonly veEquipos = computed(() => this.sesion.puede('equipment.read'));

  protected readonly buscador = new FormControl('', { nonNullable: true });
  private readonly texto = toSignal(
    this.buscador.valueChanges.pipe(
      debounceTime(ESPERA_DEL_BUSCADOR_MS),
      map((valor) => valor.trim()),
      distinctUntilChanged(),
    ),
    { initialValue: '' },
  );
  protected readonly retirados = signal(false);

  private readonly consulta = computed<ConsultaDeClientes>(() => ({
    q: this.texto() || undefined,
    retirados: this.retirados() || undefined,
    tamano: TAMANO_DE_TANDA,
  }));

  protected readonly listado = inject(ClienteApi).resumen(this.consulta);

  private readonly ultima = computed(() => this.listado.data()?.pages.at(-1));

  /** Las tandas traídas, una detrás de otra. */
  protected readonly filas = computed(() =>
    (this.listado.data()?.pages ?? []).flatMap((pagina) => pagina.filas ?? []).map(aFila),
  );
  protected readonly total = computed(() => this.ultima()?.total ?? 0);

  /** «30 de 108»: cuántos hay a la vista. */
  protected readonly rango = computed(() => `${this.filas().length} de ${this.total()}`);
  protected readonly faltan = computed(() => Math.max(this.total() - this.filas().length, 0));
  protected readonly TAMANO_DE_TANDA = TAMANO_DE_TANDA;

  /**
   * Sin ningún cliente activo que ver, y sin buscar: no es que la búsqueda no encuentre, es que no hay
   * clientes, o que a esta cuenta no le han asignado ninguno.
   */
  protected readonly sinClientes = computed(
    () => !this.texto() && !this.retirados() && this.ultima()?.totales?.clientes === 0,
  );

  /** «108 clientes activos · 184 sedes · 3006 equipos instalados», de todos los que se pueden ver. */
  protected readonly resumen = computed(() => {
    const totales = this.ultima()?.totales;
    const clientes = totales?.clientes ?? 0;
    const sedes = totales?.sedes ?? 0;
    const partes = [
      `${clientes} ${clientes === 1 ? 'cliente activo' : 'clientes activos'}`,
      `${sedes} ${sedes === 1 ? 'sede' : 'sedes'}`,
    ];
    if (this.veEquipos() && totales?.equipos != null) {
      const equipos = totales.equipos;
      partes.push(`${equipos} ${equipos === 1 ? 'equipo instalado' : 'equipos instalados'}`);
    }

    return partes.join(' · ');
  });

  protected readonly mensajeDeError = computed(() => traducirError(this.listado.error()));

  protected verRetirados(si: boolean): void {
    this.retirados.set(si);
  }

  /**
   * La tanda siguiente, si queda alguna. El aviso de llegar al final puede repetirse antes de que la
   * consulta diga que ya está pidiendo: {@code cancelRefetch: false} hace que las repetidas no hagan nada.
   */
  protected verMas(): void {
    if (this.listado.hasNextPage()) {
      void this.listado.fetchNextPage({ cancelRefetch: false });
    }
  }
}

function aFila(cliente: FilaDeResumenDeClientes) {
  return {
    id: cliente.id!,
    sigla: cliente.sigla ?? '',
    razonSocial: cliente.razonSocial ?? '',
    documento: cliente.documento ?? '',
    tipoDocumento: cliente.tipoIdentificacion
      ? ETIQUETA_DE_IDENTIFICACION[cliente.tipoIdentificacion]
      : '',
    ciudades: (cliente.ciudades ?? []).join(' · ') || '—',
    sedes: cliente.sedes ?? 0,
    equipos: cliente.equipos ?? 0,
    ultimoServicio: fechaCorta(cliente.ultimoServicio),
  };
}

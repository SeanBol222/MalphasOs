import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { ACTIVOS_O_RETIRADOS, Segmentos } from './segmentos';
import { VentanaDeAlta } from './ventana-de-alta';
import { debounceTime, distinctUntilChanged, map } from 'rxjs';
import { CatalogoApi } from '../catalogo-api';
import { CabeceraDePieza } from './cabecera-de-pieza';
import { OrdenMovil } from './orden-movil';
import { Buscador, Opcion, opcionesDe } from '../../../shared/buscador/buscador';
import { ColumnaOrdenable, Sentido, invertido } from './columna-ordenable';
import { Sesion } from '../../../core/auth/sesion';
import { traducirError } from '../../../core/errores/traducir';
import { ConsultaDeEquiposDelCatalogo } from '../../../core/api/tipos';
import { AlLlegar } from '../../../shared/al-llegar/al-llegar';
import { Icono } from '../../../shared/icono/icono';

/** Cuántos equipos trae cada tanda: los primeros al abrir y otros tantos al bajar (2026-12-04). */
export const TAMANO_DE_TANDA = 15;

/** Lo que espera el buscador antes de preguntar: una petición por palabra, no por tecla. */
export const ESPERA_DEL_BUSCADOR_MS = 300;

/**
 * Los equipos del catalogo: la combinacion de un <b>tipo</b> con una <b>marca</b>.
 *
 * <p>Es el eslabon que mas cuesta entender, porque «equipo» aqui no es una maquina: es «tensiometro
 * Welch Allyn» como categoria. La maquina concreta —con su serie— es el equipo de un cliente, y se
 * registra en un area. Esta pantalla lo dice en voz alta para que nadie busque aqui su tensiometro.
 *
 * <p>La respuesta solo traía identificadores, de modo que cada fila se componía cruzando las listas de
 * tipos y marcas: los 247 tipos enteros, con su ficha técnica, para quedarse con el nombre. <b>Desde el
 * 2026-12-04 los nombres los pone el servidor</b> —{@code GET /equipments/overview}—, que además busca,
 * ordena y pagina, y la lista se recorre bajando, de {@link TAMANO_DE_TANDA} en {@link TAMANO_DE_TANDA}.
 * Los tipos y las marcas se piden solo al abrir «Nueva combinación», que los necesita para sus buscadores.
 */
/** Una copia de las opciones en orden alfabetico, en castellano. */
function alfabetico(opciones: readonly Opcion[]): readonly Opcion[] {
  return [...opciones].sort((a, b) => a.etiqueta.localeCompare(b.etiqueta, 'es'));
}

@Component({
  selector: 'app-equipos-de-catalogo',
  imports: [
    Icono,
    ReactiveFormsModule,
    CabeceraDePieza,
    ColumnaOrdenable,
    OrdenMovil,
    Buscador,
    AlLlegar,
    Segmentos,
    VentanaDeAlta,
  ],
  templateUrl: './equipos.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EquiposDeCatalogo {
  private readonly api = inject(CatalogoApi);
  private readonly sesion = inject(Sesion);

  /** El alta abierta: solo entonces se piden los tipos y las marcas para sus buscadores. */
  protected readonly abierto = signal(false);
  /** Se abrió el panel de filtros alguna vez: sus buscadores necesitan las mismas listas (2026-12-06). */
  protected readonly panelUsado = signal(false);
  private readonly conListas = computed(() => this.abierto() || this.panelUsado());
  protected readonly tipos = this.api.listarTipos(this.conListas);
  protected readonly marcas = this.api.listarMarcas(this.conListas);

  /** Los filtros del panel (2026-12-06): tipo y marca con buscadores, y activos o retirados. */
  protected readonly filtroTipo = new FormControl('', { nonNullable: true });
  protected readonly filtroMarca = new FormControl('', { nonNullable: true });
  private readonly idTipoFiltrado = toSignal(this.filtroTipo.valueChanges, { initialValue: '' });
  private readonly idMarcaFiltrada = toSignal(this.filtroMarca.valueChanges, { initialValue: '' });
  protected readonly retirados = signal(false);
  protected readonly ACTIVOS_O_RETIRADOS = ACTIVOS_O_RETIRADOS;

  /** Lo que el panel tiene puesto, una ficha por filtro. */
  protected readonly fichas = computed(() => {
    const fichas: { clave: string; etiqueta: string }[] = [];
    const nombre = (opciones: readonly Opcion[], id: string) =>
      opciones.find((o) => o.id === id)?.etiqueta ?? '…';
    if (this.idTipoFiltrado()) {
      fichas.push({
        clave: 'tipo',
        etiqueta: `Tipo: ${nombre(this.opcionesDeTipo(), this.idTipoFiltrado())}`,
      });
    }
    if (this.idMarcaFiltrada()) {
      fichas.push({
        clave: 'marca',
        etiqueta: `Marca: ${nombre(this.opcionesDeMarca(), this.idMarcaFiltrada())}`,
      });
    }
    if (this.retirados()) {
      fichas.push({ clave: 'retirados', etiqueta: 'Combinaciones: retiradas' });
    }

    return fichas;
  });

  protected quitar(clave: string): void {
    if (clave === 'tipo') this.filtroTipo.setValue('');
    if (clave === 'marca') this.filtroMarca.setValue('');
    if (clave === 'retirados') this.retirados.set(false);
  }

  protected quitarTodos(): void {
    for (const clave of ['tipo', 'marca', 'retirados']) {
      this.quitar(clave);
    }
  }
  protected readonly alta = this.api.crearEquipo();
  protected readonly baja = this.api.retirarEquipo();

  /** El equipo del catálogo cuyo retiro se esta confirmando: «Retirar» pregunta antes (2026-11-20). */
  protected readonly confirmandoRetiro = signal<string | null>(null);

  protected readonly puedeEscribir = computed(() => this.sesion.puede('equipment.write'));

  private readonly formBuilder = inject(FormBuilder);

  protected readonly formulario = this.formBuilder.nonNullable.group({
    idTipoEquipo: ['', Validators.required],
    idMarca: ['', Validators.required],
  });

  /** Lo escrito en la lupa de la cabecera. */
  protected readonly busqueda = signal('');

  /** Lo buscado, cuando se deja de escribir: una petición por palabra, no por tecla. */
  private readonly buscado = toSignal(
    toObservable(this.busqueda).pipe(
      debounceTime(ESPERA_DEL_BUSCADOR_MS),
      map((valor) => valor.trim()),
      distinctUntilChanged(),
    ),
    { initialValue: '' },
  );

  /** El sentido del orden por tipo, y dentro del tipo por marca: de la A a la Z por defecto. */
  protected readonly sentido = signal<Sentido>('asc');

  protected invertirOrden(): void {
    this.sentido.update(invertido);
  }

  /**
   * Los equipos, de {@link TAMANO_DE_TANDA} en {@link TAMANO_DE_TANDA}, con los nombres de su tipo y su
   * marca, buscados y ordenados en el servidor (2026-12-04). Cada palabra puede caer en el tipo o en la
   * marca.
   */
  private readonly consulta = computed<ConsultaDeEquiposDelCatalogo>(() => ({
    q: this.buscado() || undefined,
    orden: this.sentido(),
    idTipo: this.idTipoFiltrado() || undefined,
    idMarca: this.idMarcaFiltrada() || undefined,
    retirados: this.retirados(),
    tamano: TAMANO_DE_TANDA,
  }));

  protected readonly listado = this.api.resumenDeEquipos(this.consulta);

  private readonly ultima = computed(() => this.listado.data()?.pages.at(-1));

  protected readonly cargando = computed(() => this.listado.isPending());

  /** Las tandas traídas, una detrás de otra. */
  protected readonly filas = computed(() =>
    (this.listado.data()?.pages ?? [])
      .flatMap((pagina) => pagina.filas ?? [])
      .map((equipo) => ({
        id: equipo.id!,
        estadoActivo: !!equipo.estadoActivo,
        tipo: equipo.tipo ?? '',
        marca: equipo.marca ?? '',
      })),
  );
  protected readonly total = computed(() => this.ultima()?.total ?? 0);

  /** «30 de 880»: cuántos hay a la vista. */
  protected readonly rango = computed(() => `${this.filas().length} de ${this.total()}`);
  protected readonly faltan = computed(() => Math.max(this.total() - this.filas().length, 0));
  protected readonly TAMANO_DE_TANDA = TAMANO_DE_TANDA;

  /** Sin buscar y sin ningún equipo: no es que la búsqueda no encuentre, es que no hay. */
  protected readonly sinEquipos = computed(
    () => !this.buscado() && !this.fichas().length && this.ultima()?.total === 0,
  );

  /**
   * La tanda siguiente, si queda alguna. El aviso de llegar al final puede repetirse antes de que la
   * consulta diga que ya está pidiendo: {@code cancelRefetch: false} hace que las repetidas no hagan nada.
   */
  protected verMas(): void {
    if (this.listado.hasNextPage()) {
      void this.listado.fetchNextPage({ cancelRefetch: false });
    }
  }

  protected readonly opcionesDeTipo = computed(() => alfabetico(opcionesDe(this.tiposActivos())));
  protected readonly opcionesDeMarca = computed(() => alfabetico(opcionesDe(this.marcasActivas())));

  protected readonly tiposActivos = computed(() =>
    (this.tipos.data() ?? []).filter((t) => t.estadoActivo),
  );
  protected readonly marcasActivas = computed(() =>
    (this.marcas.data() ?? []).filter((m) => m.estadoActivo),
  );

  protected readonly hayError = computed(
    () => this.listado.isError() || this.alta.isError() || this.baja.isError(),
  );
  protected readonly mensajeDeError = computed(() =>
    traducirError(this.listado.error() ?? this.alta.error() ?? this.baja.error()),
  );

  protected agregar(): void {
    if (this.formulario.invalid) {
      this.formulario.markAllAsTouched();

      return;
    }

    this.alta.mutate(this.formulario.getRawValue(), {
      onSuccess: () => this.cancelar(),
    });
  }

  protected abrir(): void {
    this.formulario.reset();
    this.abierto.set(true);
  }

  protected cancelar(): void {
    this.formulario.reset();
    this.abierto.set(false);
  }

  protected retirar(id: string): void {
    this.baja.mutate(id, { onSettled: () => this.confirmandoRetiro.set(null) });
  }
}

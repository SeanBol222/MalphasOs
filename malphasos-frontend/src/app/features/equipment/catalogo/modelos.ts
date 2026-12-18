import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { debounceTime, distinctUntilChanged, map } from 'rxjs';
import { CatalogoApi } from '../catalogo-api';
import { Sesion } from '../../../core/auth/sesion';
import { traducirError } from '../../../core/errores/traducir';
import { CabeceraDePieza } from './cabecera-de-pieza';
import { ACTIVOS_O_RETIRADOS, Segmentos, todosConSin } from './segmentos';
import { VentanaDeAlta } from './ventana-de-alta';
import { OrdenMovil } from './orden-movil';
import { Buscador, Opcion, opcionesDe } from '../../../shared/buscador/buscador';
import { ColumnaOrdenable, Sentido, invertido } from './columna-ordenable';
import { ConsultaDeModelos } from '../../../core/api/tipos';
import { AlLlegar } from '../../../shared/al-llegar/al-llegar';
import { Icono } from '../../../shared/icono/icono';

/** Cuántos modelos trae cada tanda: los primeros al abrir y otros tantos al bajar (2026-12-04). */
export const TAMANO_DE_TANDA = 15;

/** Lo que espera el buscador antes de preguntar: una petición por palabra, no por tecla. */
export const ESPERA_DEL_BUSCADOR_MS = 300;

/**
 * Los modelos: un equipo del catalogo mas un fabricante, con su registro INVIMA.
 *
 * <p><b>Es el ultimo eslabon, y el unico que se puede instalar en un area.</b> Si no hay modelos, no
 * se puede registrar ningun equipo de cliente, y esa es la causa mas probable de que el formulario de
 * alta aparezca sin opciones.
 *
 * <p><b>El alta se recorre como se piensa, no como se guarda</b> (2026-11-19, pedido por el usuario):
 * primero el tipo, despues la marca —las que ya fabrican ese tipo arriba, el resto debajo— y al final
 * el modelo. La combinacion de tipo y marca, el equipo del catalogo, se busca y si no existe se crea al
 * guardar, igual que en el alta de un equipo: elegirla de una lista con todas las combinaciones no
 * servia en cuanto hubo cientos.
 *
 * <p>Cada fila se componía cruzando cinco listas —modelos, equipos, tipos, marcas y fabricantes—,
 * porque la respuesta solo traía identificadores: más de un mega, con los 1442 modelos enteros y los 247
 * tipos con su ficha. <b>Desde el 2026-12-04 la fila la arma el servidor</b> —{@code GET
 * /models/overview}—, que además busca, ordena y pagina, y la lista se recorre bajando, de
 * {@link TAMANO_DE_TANDA} en {@link TAMANO_DE_TANDA}. Las cuatro listas del alta se piden solo al abrir
 * «Nuevo modelo», y crear espera a que lleguen.
 */
@Component({
  selector: 'app-modelos',
  imports: [
    Icono,
    ReactiveFormsModule,
    RouterLink,
    CabeceraDePieza,
    ColumnaOrdenable,
    Buscador,
    OrdenMovil,
    AlLlegar,
    Segmentos,
    VentanaDeAlta,
  ],
  templateUrl: './modelos.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Modelos {
  private readonly api = inject(CatalogoApi);
  private readonly sesion = inject(Sesion);

  /** El alta abierta: solo entonces se piden las cuatro listas que sus buscadores necesitan. */
  protected readonly abierto = signal(false);
  /** Se abrió el panel de filtros alguna vez: sus buscadores necesitan las mismas listas (2026-12-06). */
  protected readonly panelUsado = signal(false);
  private readonly conListas = computed(() => this.abierto() || this.panelUsado());
  private readonly equipos = this.api.listarEquipos(this.abierto);
  private readonly tipos = this.api.listarTipos(this.conListas);
  private readonly marcas = this.api.listarMarcas(this.conListas);
  protected readonly fabricantes = this.api.listarFabricantes(this.conListas);

  /**
   * Los filtros del panel (2026-12-06, diseño aprobado por el usuario): tipo, marca y fabricante con
   * buscadores, si tiene registro INVIMA y los activos o los retirados. Los aplica el servidor.
   */
  protected readonly filtroTipo = new FormControl('', { nonNullable: true });
  protected readonly filtroMarca = new FormControl('', { nonNullable: true });
  protected readonly filtroFabricante = new FormControl('', { nonNullable: true });
  private readonly idTipoFiltrado = toSignal(this.filtroTipo.valueChanges, { initialValue: '' });
  private readonly idMarcaFiltrada = toSignal(this.filtroMarca.valueChanges, { initialValue: '' });
  private readonly idFabricanteFiltrado = toSignal(this.filtroFabricante.valueChanges, {
    initialValue: '',
  });
  protected readonly conInvima = signal<boolean | null>(null);
  protected readonly retirados = signal(false);
  protected readonly OPCIONES_DE_INVIMA = todosConSin('Con registro', 'Sin registro');
  protected readonly ACTIVOS_O_RETIRADOS = ACTIVOS_O_RETIRADOS;

  /** Todas las marcas activas, para el filtro: el del alta las ordena según el tipo elegido. */
  protected readonly opcionesDeTodasLasMarcas = computed(() =>
    opcionesDe(
      (this.marcas.data() ?? [])
        .filter((m) => m.estadoActivo)
        .sort((a, b) => (a.nombre ?? '').localeCompare(b.nombre ?? '', 'es')),
    ),
  );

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
        etiqueta: `Marca: ${nombre(this.opcionesDeTodasLasMarcas(), this.idMarcaFiltrada())}`,
      });
    }
    if (this.idFabricanteFiltrado()) {
      fichas.push({
        clave: 'fabricante',
        etiqueta: `Fabricante: ${nombre(this.opcionesDeFabricante(), this.idFabricanteFiltrado())}`,
      });
    }
    if (this.conInvima() !== null) {
      fichas.push({
        clave: 'invima',
        etiqueta: this.conInvima() ? 'INVIMA: con registro' : 'INVIMA: sin registro',
      });
    }
    if (this.retirados()) {
      fichas.push({ clave: 'retirados', etiqueta: 'Modelos: retirados' });
    }

    return fichas;
  });

  protected quitar(clave: string): void {
    if (clave === 'tipo') this.filtroTipo.setValue('');
    if (clave === 'marca') this.filtroMarca.setValue('');
    if (clave === 'fabricante') this.filtroFabricante.setValue('');
    if (clave === 'invima') this.conInvima.set(null);
    if (clave === 'retirados') this.retirados.set(false);
  }

  protected quitarTodos(): void {
    for (const clave of ['tipo', 'marca', 'fabricante', 'invima', 'retirados']) {
      this.quitar(clave);
    }
  }

  /**
   * Si llegaron las cuatro listas del alta. Hasta entonces no se crea: sin los equipos no se sabe si la
   * combinación de tipo y marca ya existe, y crearla otra vez la rechazaría el servidor.
   */
  protected readonly listasDelAlta = computed(
    () =>
      this.equipos.isSuccess() &&
      this.tipos.isSuccess() &&
      this.marcas.isSuccess() &&
      this.fabricantes.isSuccess(),
  );
  protected readonly alta = this.api.crearModelo();
  private readonly altaDeEquipo = this.api.crearEquipo();
  protected readonly baja = this.api.retirarModelo();

  /**
   * El modelo cuyo retiro se esta confirmando (2026-11-20, pedido por el usuario tras retirar uno por
   * accidente): «Retirar» pregunta antes, y solo «Sí, retirar» lo hace. Ninguna pantalla lo devuelve.
   */
  protected readonly confirmandoRetiro = signal<string | null>(null);

  protected readonly puedeEscribir = computed(() => this.sesion.puede('equipment.write'));

  /** Mientras se encadenan las dos altas: la combinacion, si falta, y el modelo. */
  protected readonly creando = signal(false);
  private readonly fallo = signal<unknown>(null);

  protected readonly formulario = inject(FormBuilder).nonNullable.group({
    // El nombre es obligatorio y el INVIMA no, y la asimetria es del backend: un modelo sin registro
    // sanitario es un estado normal mientras se tramita, y un modelo sin nombre no es nada.
    nombre: ['', [Validators.required, Validators.maxLength(50)]],
    idTipo: ['', Validators.required],
    // Desactivada hasta que haya tipo: sin el, no se sabe cuales son las asociadas.
    idMarca: [{ value: '', disabled: true }, Validators.required],
    idFabricante: ['', Validators.required],
    invima: ['', Validators.maxLength(50)],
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

  /** El sentido del orden por nombre: de la A a la Z por defecto, y la cabecera lo invierte. */
  protected readonly sentido = signal<Sentido>('asc');

  protected invertirOrden(): void {
    this.sentido.update(invertido);
  }

  /**
   * Los modelos, de {@link TAMANO_DE_TANDA} en {@link TAMANO_DE_TANDA}, con su tipo, su marca y su
   * fabricante por nombre, buscados y ordenados en el servidor (2026-12-04). Cada palabra puede caer en
   * el nombre, el tipo, la marca, el fabricante o el INVIMA.
   */
  private readonly consulta = computed<ConsultaDeModelos>(() => ({
    q: this.buscado() || undefined,
    orden: this.sentido(),
    idTipo: this.idTipoFiltrado() || undefined,
    idMarca: this.idMarcaFiltrada() || undefined,
    idFabricante: this.idFabricanteFiltrado() || undefined,
    conInvima: this.conInvima() ?? undefined,
    retirados: this.retirados(),
    tamano: TAMANO_DE_TANDA,
  }));

  protected readonly listado = this.api.resumenDeModelos(this.consulta);

  private readonly ultima = computed(() => this.listado.data()?.pages.at(-1));

  protected readonly cargando = computed(() => this.listado.isPending());

  /** Las tandas traídas, una detrás de otra. */
  protected readonly filas = computed(() =>
    (this.listado.data()?.pages ?? [])
      .flatMap((pagina) => pagina.filas ?? [])
      .map((modelo) => ({
        id: modelo.id!,
        estadoActivo: !!modelo.estadoActivo,
        nombre: modelo.nombre ?? '',
        equipo: `${modelo.tipo ?? ''} · ${modelo.marca ?? ''}`,
        fabricante: modelo.fabricante ?? '',
        invima: modelo.invima,
      })),
  );
  protected readonly total = computed(() => this.ultima()?.total ?? 0);

  /** «30 de 1442»: cuántos hay a la vista. */
  protected readonly rango = computed(() => `${this.filas().length} de ${this.total()}`);
  protected readonly faltan = computed(() => Math.max(this.total() - this.filas().length, 0));
  protected readonly TAMANO_DE_TANDA = TAMANO_DE_TANDA;

  /** Sin buscar y sin ningún modelo: no es que la búsqueda no encuentre, es que no hay. */
  protected readonly sinModelos = computed(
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

  private readonly idTipo = toSignal(this.formulario.controls.idTipo.valueChanges, {
    initialValue: '',
  });

  /** Solo piezas activas: el backend rechaza una referencia retirada. */
  protected readonly tiposActivos = computed(() =>
    (this.tipos.data() ?? [])
      .filter((t) => t.estadoActivo)
      .sort((a, b) => (a.nombre ?? '').localeCompare(b.nombre ?? '', 'es')),
  );

  /**
   * Las marcas activas partidas en dos: las que ya tienen una combinacion vigente con el tipo elegido
   * y las demas. Elegir una de las demas crea la combinacion al guardar.
   */
  protected readonly marcasDelTipo = computed(() => {
    const idTipo = this.idTipo();
    const asociadas = new Set(
      (this.equipos.data() ?? [])
        .filter((equipo) => equipo.estadoActivo && equipo.idTipoEquipo === idTipo)
        .map((equipo) => equipo.idMarca),
    );
    const activas = (this.marcas.data() ?? [])
      .filter((m) => m.estadoActivo)
      .sort((a, b) => (a.nombre ?? '').localeCompare(b.nombre ?? '', 'es'));

    return {
      asociadas: activas.filter((m) => asociadas.has(m.id)),
      otras: activas.filter((m) => !asociadas.has(m.id)),
    };
  });
  /**
   * Tipo, marca y fabricante se escriben y se eligen de lo que casa, sin tildes ni mayusculas
   * (2026-11-20, pedido por el usuario): con cientos de marcas, un desplegable obligaba a recorrerlo. Las
   * marcas que ya fabrican el tipo elegido van primero en las sugerencias.
   */
  protected readonly opcionesDeTipo = computed(() => opcionesDe(this.tiposActivos()));
  protected readonly opcionesDeMarca = computed<readonly Opcion[]>(() => {
    const { asociadas, otras } = this.marcasDelTipo();

    return opcionesDe([...asociadas, ...otras]);
  });
  protected readonly opcionesDeFabricante = computed(() => opcionesDe(this.fabricantesActivos()));

  protected readonly fabricantesActivos = computed(() =>
    (this.fabricantes.data() ?? []).filter((f) => f.estadoActivo),
  );

  protected readonly hayError = computed(
    () => this.listado.isError() || !!this.fallo() || this.baja.isError(),
  );
  protected readonly mensajeDeError = computed(() =>
    traducirError(this.listado.error() ?? this.fallo() ?? this.baja.error()),
  );

  constructor() {
    // Otra marca puede no fabricar el tipo nuevo: la elegida se suelta al cambiar de tipo, y sin tipo
    // la marca no se puede elegir.
    this.formulario.controls.idTipo.valueChanges.pipe(takeUntilDestroyed()).subscribe((idTipo) => {
      const marca = this.formulario.controls.idMarca;
      marca.reset();
      if (idTipo) {
        marca.enable({ emitEvent: false });
      } else {
        marca.disable({ emitEvent: false });
      }
    });
  }

  protected abrir(): void {
    this.formulario.reset();
    this.fallo.set(null);
    this.abierto.set(true);
  }

  protected cancelar(): void {
    this.formulario.reset();
    this.abierto.set(false);
  }

  /**
   * Busca la combinacion de tipo y marca y la crea si no existe, y despues el modelo. Van en serie
   * porque el modelo necesita el identificador de la combinacion.
   */
  protected async agregar(): Promise<void> {
    if (!this.listasDelAlta()) {
      return;
    }

    if (this.formulario.invalid) {
      this.formulario.markAllAsTouched();

      return;
    }

    const { nombre, idTipo, idMarca, idFabricante, invima } = this.formulario.getRawValue();

    this.creando.set(true);
    this.fallo.set(null);

    try {
      // La combinacion existente se reutiliza: otra igual dejaria dos entradas identicas en el
      // catalogo y ningun modo de saber cual usar.
      const existente = (this.equipos.data() ?? []).find(
        (equipo) =>
          equipo.idTipoEquipo === idTipo && equipo.idMarca === idMarca && equipo.estadoActivo,
      );
      const idEquipo =
        existente?.id ??
        (await this.altaDeEquipo.mutateAsync({ idTipoEquipo: idTipo, idMarca })).id!;

      // El INVIMA es opcional y una cadena vacia no es un registro sanitario: no se manda.
      await this.alta.mutateAsync(
        invima ? { nombre, idEquipo, idFabricante, invima } : { nombre, idEquipo, idFabricante },
      );

      this.cancelar();
    } catch (fallo) {
      this.fallo.set(fallo);
    } finally {
      this.creando.set(false);
    }
  }

  protected retirar(id: string): void {
    this.baja.mutate(id, { onSettled: () => this.confirmandoRetiro.set(null) });
  }
}

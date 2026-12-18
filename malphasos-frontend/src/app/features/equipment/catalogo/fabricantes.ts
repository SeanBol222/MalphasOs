import { toSignal } from '@angular/core/rxjs-interop';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  linkedSignal,
  signal,
} from '@angular/core';
import { FormBuilder, FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { CatalogoApi } from '../catalogo-api';
import { UbicacionApi } from '../../location/ubicacion-api';
import { Sesion } from '../../../core/auth/sesion';
import { traducirError } from '../../../core/errores/traducir';
import { normalizar } from '../../../core/texto';
import { CabeceraDePieza } from './cabecera-de-pieza';
import { ACTIVOS_O_RETIRADOS, Segmentos } from './segmentos';
import { VentanaDeAlta } from './ventana-de-alta';
import { OrdenMovil } from './orden-movil';
import { ColumnaOrdenable, Sentido, compararEn, invertido } from './columna-ordenable';
import { Buscador, opcionesDe } from '../../../shared/buscador/buscador';
import { AlLlegar } from '../../../shared/al-llegar/al-llegar';
import { Icono } from '../../../shared/icono/icono';

/** Cuántos fabricantes se pintan de una vez: los primeros al abrir y otros tantos al bajar (2026-12-04). */
export const TANDA = 15;

/**
 * Los fabricantes del catalogo, con su pais de origen.
 *
 * <p>El pais se elige de una lista: el contrato lo pide como identificador y un campo de texto
 * obligaria a teclear un UUID. Es opcional, igual que en el cliente, porque de algunos fabricantes
 * solo se conoce el nombre.
 *
 * <p><b>Fabricante y marca no son lo mismo</b>, y es la confusion mas probable de esta pantalla: la
 * marca es la linea comercial del equipo y el fabricante es quien lo produce, que puede ser otra
 * empresa y en otro pais. El esquema los separa y el modelo los junta.
 *
 * <p><b>Se pinta por tandas de {@link TANDA}</b> (2026-12-04), como Marcas: son 534 y se pintaban todos
 * con sus botones al abrir. La lista sigue llegando entera —la comparte el alta de un modelo—, de modo
 * que buscar y ordenar siguen siendo inmediatos. Y el pais de cada fila sale de un mapa armado una vez,
 * no de recorrer los 249 paises por cada fila al filtrar y otra vez al pintar.
 */
@Component({
  selector: 'app-fabricantes',
  imports: [
    Icono,
    ReactiveFormsModule,
    Buscador,
    CabeceraDePieza,
    ColumnaOrdenable,
    OrdenMovil,
    AlLlegar,
    Segmentos,
    VentanaDeAlta,
  ],
  templateUrl: './fabricantes.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Fabricantes {
  private readonly api = inject(CatalogoApi);
  private readonly sesion = inject(Sesion);

  protected readonly fabricantes = this.api.listarFabricantes();
  private readonly paises = inject(UbicacionApi).listarPaises();

  protected readonly opcionesDePais = computed(() => opcionesDe(this.paises.data()));
  protected readonly alta = this.api.crearFabricante();
  protected readonly baja = this.api.retirarFabricante();

  /** El fabricante cuyo retiro se esta confirmando: «Retirar» pregunta antes (2026-11-20). */
  protected readonly confirmandoRetiro = signal<string | null>(null);
  protected readonly cambio = this.api.editarFabricante();

  /**
   * El fabricante que se esta renombrando, en su propia fila, como las marcas (2026-11-20, pedido por el
   * usuario). Solo viaja el nombre: el pais se queda como estaba.
   */
  protected readonly renombrando = signal<string | null>(null);
  protected readonly nombreEditado = inject(FormBuilder).nonNullable.control('', [
    Validators.required,
    Validators.maxLength(50),
  ]);

  protected readonly puedeEscribir = computed(() => this.sesion.puede('equipment.write'));

  protected readonly formulario = inject(FormBuilder).nonNullable.group({
    nombre: ['', [Validators.required, Validators.maxLength(50)]],
    idPais: [''],
  });

  /** El alta se abre con «Nuevo fabricante» y se cierra al anadir o al cancelar. */
  protected readonly abierto = signal(false);

  /** Lo escrito en la lupa de la cabecera. */
  protected readonly busqueda = signal('');

  /**
   * Los filtros del panel (2026-12-06, diseño aprobado por el usuario): se aplican aquí, sobre la lista
   * entera, que ya llega completa.
   */
  protected readonly retirados = signal(false);
  protected readonly ACTIVOS_O_RETIRADOS = ACTIVOS_O_RETIRADOS;
  protected readonly filtroPais = new FormControl('', { nonNullable: true });
  private readonly idPais = toSignal(this.filtroPais.valueChanges, { initialValue: '' });

  /** Lo que el panel tiene puesto, una ficha por filtro. */
  protected readonly fichas = computed(() => {
    const fichas: { clave: string; etiqueta: string }[] = [];
    if (this.idPais()) {
      fichas.push({ clave: 'pais', etiqueta: `País: ${this.pais(this.idPais())}` });
    }
    if (this.retirados()) {
      fichas.push({ clave: 'retirados', etiqueta: 'Fabricantes: retirados' });
    }

    return fichas;
  });

  protected quitar(clave: string): void {
    if (clave === 'pais') this.filtroPais.setValue('');
    if (clave === 'retirados') this.retirados.set(false);
  }

  protected quitarTodos(): void {
    for (const clave of ['pais', 'retirados']) {
      this.quitar(clave);
    }
  }

  /** El sentido del orden por nombre: de la A a la Z por defecto, y la cabecera lo invierte. */
  protected readonly sentido = signal<Sentido>('asc');

  /** Los fabricantes que casan con lo buscado —en el nombre o en el pais—, en el orden elegido. */
  protected readonly visibles = computed(() => {
    const palabras = normalizar(this.busqueda()).split(' ').filter(Boolean);

    return (this.fabricantes.data() ?? [])
      .filter((fabricante) => {
        // Los activos o los retirados, según el panel (2026-12-06).
        if (!!fabricante.estadoActivo === this.retirados()) {
          return false;
        }
        if (this.idPais() && fabricante.idPais !== this.idPais()) {
          return false;
        }
        const texto = normalizar(`${fabricante.nombre ?? ''} ${this.pais(fabricante.idPais)}`);

        return palabras.every((palabra) => texto.includes(palabra));
      })
      .sort((a, b) => compararEn(this.sentido(), a.nombre, b.nombre));
  });

  /** Cuántos se pintan: vuelve a una tanda cuando cambia lo buscado o el orden. */
  protected readonly cuantosSePintan = linkedSignal({
    source: () => ({ busqueda: this.busqueda(), sentido: this.sentido(), fichas: this.fichas() }),
    computation: () => TANDA,
  });

  protected readonly pintados = computed(() => this.visibles().slice(0, this.cuantosSePintan()));

  /** Los que quedan por pintar; la siguiente tanda pinta como mucho {@link TANDA}. */
  protected readonly faltan = computed(() => this.visibles().length - this.pintados().length);

  protected readonly TANDA = TANDA;

  protected verMas(): void {
    if (this.faltan() > 0) {
      this.cuantosSePintan.update((cuantos) => cuantos + TANDA);
    }
  }

  protected invertirOrden(): void {
    this.sentido.update(invertido);
  }

  protected abrir(): void {
    this.formulario.reset();
    this.abierto.set(true);
  }

  protected cancelar(): void {
    this.formulario.reset();
    this.abierto.set(false);
  }

  protected readonly hayError = computed(
    () =>
      this.fabricantes.isError() ||
      this.alta.isError() ||
      this.cambio.isError() ||
      this.baja.isError(),
  );
  protected readonly mensajeDeError = computed(() =>
    traducirError(
      this.fabricantes.error() ?? this.alta.error() ?? this.cambio.error() ?? this.baja.error(),
    ),
  );

  protected empezarARenombrar(id: string, nombre: string | undefined): void {
    this.nombreEditado.setValue(nombre ?? '');
    this.renombrando.set(id);
  }

  protected renombrar(id: string): void {
    if (this.nombreEditado.invalid) {
      this.nombreEditado.markAsTouched();

      return;
    }

    this.cambio.mutate(
      { id, cambio: { nombre: this.nombreEditado.value.trim() } },
      { onSuccess: () => this.renombrando.set(null) },
    );
  }

  /** Los paises por su identificador, armado una vez por cada vez que llega el catalogo. */
  private readonly nombreDePais = computed(
    () => new Map((this.paises.data() ?? []).map((p) => [p.id, p.nombre ?? ''])),
  );

  /** El pais de cada fabricante, en palabras. Sin catalogo no se inventa: se dice que no esta. */
  protected pais(idPais: string | undefined): string {
    if (!idPais) {
      return 'Sin especificar';
    }

    return this.nombreDePais().get(idPais) || 'No disponible';
  }

  protected agregar(): void {
    if (this.formulario.invalid) {
      this.formulario.markAllAsTouched();

      return;
    }

    const { nombre, idPais } = this.formulario.getRawValue();

    this.alta.mutate(idPais ? { nombre, idPais } : { nombre }, {
      onSuccess: () => this.cancelar(),
    });
  }

  protected retirar(id: string): void {
    this.baja.mutate(id, { onSettled: () => this.confirmandoRetiro.set(null) });
  }
}

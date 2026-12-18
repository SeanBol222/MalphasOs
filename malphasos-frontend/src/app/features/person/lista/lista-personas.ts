import {
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { debounceTime, distinctUntilChanged, map } from 'rxjs';
import { nombreCompleto, PersonaApi } from '../persona-api';
import { Sesion } from '../../../core/auth/sesion';
import {
  ConsultaDePersonas,
  ETIQUETA_DE_TIPO_DE_PERSONA,
  exigeEscalonDeArriba,
  FilaDeResumenDePersonas,
  TipoDePersona,
} from '../../../core/api/tipos';
import { traducirError } from '../../../core/errores/traducir';
import { AlLlegar } from '../../../shared/al-llegar/al-llegar';
import { Icono } from '../../../shared/icono/icono';
import { ClaseDeAlta } from '../nueva/nueva-persona';
import { VentanaNuevaPersona } from '../nueva/ventana-nueva-persona';

/** Cuántas personas trae cada tanda: las primeras al abrir y otras tantas al bajar (2026-12-04). */
export const TAMANO_DE_TANDA = 15;

/** Lo que espera el buscador antes de preguntar: una petición por palabra, no por tecla. */
export const ESPERA_DEL_BUSCADOR_MS = 300;

/**
 * La gente que el sistema conoce: la de la casa y la del cliente.
 *
 * <p><b>Es la primera pantalla de este módulo</b>, que tenía catorce operaciones en el API y ninguna
 * vista: hasta hoy un usuario solo se podía dar de alta con `curl`. Los requisitos de usuarios contaban
 * como implementados porque el backend los satisface por completo, y esa cuenta era correcta y a la vez
 * dejaba el producto sin forma de usarlos.
 *
 * <p><b>Desde V53 (2026-11-01) toda persona tiene cuenta</b>: la columna de acceso decía si entraba al
 * sistema, porque un encargado del cliente podía existir sin ella, y salió con los encargados.
 *
 * <p><b>Rehecha el 2026-10-11 con el rediseño</b> —la maqueta «A-Personas»—: un solo «Registrar
 * persona» que despliega las altas por la escalera de permisos, filtros con cuántos hay de cada
 * función, buscador, y una columna «Cliente» que dice de quién es cada supervisor, con el cargo con que
 * se le nombró en cada cliente.
 *
 * <p><b>Y otra vez el 2026-12-04</b>: hasta entonces pedía las personas enteras, con sus correos y
 * teléfonos, y los clientes enteros, con sus contactos y supervisores, solo para cruzar de quién es cada
 * supervisor; y buscaba, filtraba y contaba aquí. Ahora lo hace el servidor —{@code GET
 * /persons/overview}—, que manda cada fila armada, y la lista se recorre bajando, de
 * {@link TAMANO_DE_TANDA} en {@link TAMANO_DE_TANDA}, como Clientes. (Este comentario decía que el
 * filtro era del navegador porque el API no lo admitía: cierto hasta ese día.)
 *
 * <p><b>Y con la forma de Equipos el 2026-12-18</b> (cambio 3 de la revisión antes de producción): los
 * filtros son recuadros con su cuenta que filtran al pulsarlos, cada fila lleva una flecha, la gente
 * retirada va en gris y en un teléfono son tarjetas en vez de la tabla que se deslizaba de lado (pedida el
 * 2026-11-22; el usuario aprobó el cambio). Los datos de cada fila, la búsqueda y las tandas no cambian.
 */
@Component({
  selector: 'app-lista-personas',
  imports: [RouterLink, ReactiveFormsModule, AlLlegar, Icono, VentanaNuevaPersona],
  templateUrl: './lista-personas.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ListaPersonas {
  private readonly sesion = inject(Sesion);

  /** Los clientes de cada persona los dice el servidor solo a quien puede leerlos. */
  protected readonly veClientes = computed(() => this.sesion.puede('client.read'));

  /** Quién puede dar de alta a quién: la escalera del backend, reflejada. */
  protected readonly puedeAltaDeLaCasa = computed(() => this.sesion.puede('super.person.write'));
  protected readonly puedeAltaDelCliente = computed(() => this.sesion.puede('person.write'));
  protected readonly menuAbierto = signal(false);

  /** El alta abierta en su ventana, si hay alguna (2026-12-18). */
  protected readonly alta = signal<ClaseDeAlta | null>(null);
  private readonly registrarPersona = viewChild<ElementRef<HTMLButtonElement>>('registrarPersona');

  /** Abre el alta en su ventana sobre la lista; el menú se cierra. */
  protected abrirAlta(clase: ClaseDeAlta): void {
    this.menuAbierto.set(false);
    this.alta.set(clase);
  }

  /**
   * Cierra la ventana y devuelve el foco a «Registrar persona», que es lo que la abrió: la opción del
   * menú ya no existe. La lista se recarga sola, porque el alta la invalida.
   */
  protected cerrarAlta(): void {
    this.alta.set(null);
    this.registrarPersona()?.nativeElement.focus();
  }

  protected readonly FILTROS = FILTROS;
  protected readonly filtro = signal<Filtro>('TODAS');
  protected readonly buscador = new FormControl('', { nonNullable: true });
  private readonly texto = toSignal(
    this.buscador.valueChanges.pipe(
      debounceTime(ESPERA_DEL_BUSCADOR_MS),
      map((valor) => valor.trim()),
      distinctUntilChanged(),
    ),
    { initialValue: '' },
  );

  private readonly consulta = computed<ConsultaDePersonas>(() => ({
    q: this.texto() || undefined,
    tipos: FILTROS.find((f) => f.clave === this.filtro())!.tipos,
    tamano: TAMANO_DE_TANDA,
  }));

  protected readonly listado = inject(PersonaApi).resumen(this.consulta);

  private readonly ultima = computed(() => this.listado.data()?.pages.at(-1));

  /** Cuántas personas hay de cada función, para los botones del filtro: no cambia con la búsqueda. */
  protected readonly cuantas = computed(() => {
    const porTipo = this.ultima()?.porTipo ?? {};

    return Object.fromEntries(
      FILTROS.map((f) => [
        f.clave,
        (f.tipos.length ? f.tipos : Object.keys(porTipo)).reduce(
          (suma, tipo) => suma + (porTipo[tipo] ?? 0),
          0,
        ),
      ]),
    ) as Record<Filtro, number>;
  });

  /** Las tandas traídas, una detrás de otra. */
  protected readonly filas = computed(() =>
    (this.listado.data()?.pages ?? []).flatMap((pagina) => pagina.filas ?? []).map(aFila),
  );
  protected readonly total = computed(() => this.ultima()?.total ?? 0);

  /** «30 de 157»: cuántas hay a la vista. */
  protected readonly rango = computed(() => `${this.filas().length} de ${this.total()}`);
  protected readonly faltan = computed(() => Math.max(this.total() - this.filas().length, 0));
  protected readonly TAMANO_DE_TANDA = TAMANO_DE_TANDA;

  protected readonly mensajeDeError = computed(() => traducirError(this.listado.error()));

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

/** Los botones del filtro: la escalera de la casa junta al super usuario con los administradores. */
type Filtro = 'TODAS' | 'INGENIEROS' | 'ADMINISTRADORES' | 'SUPERVISORES';

const FILTROS: readonly { clave: Filtro; etiqueta: string; tipos: readonly TipoDePersona[] }[] = [
  { clave: 'TODAS', etiqueta: 'Todas', tipos: [] },
  { clave: 'INGENIEROS', etiqueta: 'Ingenieros', tipos: ['ENGINEER'] },
  { clave: 'ADMINISTRADORES', etiqueta: 'Administradores', tipos: ['ADMIN', 'SUPER_ADMIN'] },
  { clave: 'SUPERVISORES', etiqueta: 'Supervisores', tipos: ['SUPERVISOR'] },
];

function aFila(persona: FilaDeResumenDePersonas) {
  const deLaCasa = exigeEscalonDeArriba(persona.tipoPersona);

  return {
    id: persona.identificador!,
    nombre: nombreCompleto(persona),
    iniciales: [persona.primerNombre, persona.primerApellido]
      .map((parte) => (parte ?? '').trim().charAt(0).toUpperCase())
      .join(''),
    deLaCasa,
    correo: persona.correo ?? '',
    cedula: persona.cedula ?? '—',
    oficios: persona.tipoPersona
      ? ETIQUETA_DE_TIPO_DE_PERSONA[persona.tipoPersona as TipoDePersona]
      : '',
    cliente: deLaCasa
      ? 'De la casa'
      : (persona.clientes ?? [])
          .map(({ razonSocial, cargo }) => (cargo ? `${razonSocial} (${cargo})` : razonSocial))
          .join(' · ') || '—',
    estadoActivo: !!persona.estadoActivo,
  };
}

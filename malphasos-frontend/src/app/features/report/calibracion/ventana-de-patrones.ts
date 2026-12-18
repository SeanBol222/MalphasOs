import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  afterNextRender,
  computed,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { CdkTrapFocus } from '@angular/cdk/a11y';
import { ParametroDeCalibracion, Patron } from '../../../core/api/tipos';
import { detallesDe, traducirError } from '../../../core/errores/traducir';
import { fechaCorta, fechaIso, HOY } from '../../../core/fechas';
import { llegadaDelPatron } from '../../equipment/elegibilidad-de-patron';
import { CalibracionApi } from './calibracion-api';
import { conComa } from './numeros';
import { Icono } from '../../../shared/icono/icono';

/** Un patrón como lo ofrece la ventana: qué es, su U en la unidad del parámetro y si se puede elegir. */
export interface OpcionDePatron {
  readonly id: string;
  readonly nombre: string;
  readonly ficha: string;
  /** «0,3 °C (k = 2)», o «—» si su certificado no declara U en esa unidad. */
  readonly u: string;
  /** Por qué no se puede elegir; nulo si se puede. */
  readonly motivo: string | null;
  /**
   * Por qué la copia que tiene el reporte ya no es la del catálogo —vencida, otro certificado, otra U—; nulo si
   * está al día o si no hay copia. Elegirlo otra vez la renueva.
   */
  readonly actualizar: string | null;
}

/**
 * La ventana para elegir con qué patrones se calibra un parámetro (maqueta «Ventana · elegir el patrón»,
 * aprobada el 2026-12-11).
 *
 * <p><b>Ofrece los que el catálogo admite para ese parámetro</b> —los demás el servidor los rechaza— y deja
 * elegir solo los que están activos, vigentes hoy y declaran su U en la unidad del parámetro: sin U no hay
 * incertidumbre que calcular. Los otros se enseñan con el motivo, para que se sepa dónde arreglarlo.
 *
 * <p><b>Se pueden elegir varios</b>, aunque la maqueta dibuje uno: la báscula se calibra con un juego de pesas,
 * y el servidor admite varios por parámetro y decide la incertidumbre con el de mayor U/k. Cada uno es una
 * casilla entera que se pone en tinta, como en el resto de la aplicación.
 *
 * <p><b>Una copia que ya no es la del catálogo se actualiza</b> (decidido el 2026-12-11): el reporte guarda la
 * ficha, la U y la k del patrón del día en que se eligió, y si después su copia venció o el catálogo tiene otro
 * certificado u otra U, dejarlo marcado cuenta como ponerlo otra vez —«Actualizar»—: el servidor vuelve a
 * copiarlo. Sin eso la ventana decía «nada que cambiar» con una copia vencida dentro.
 */
@Component({
  selector: 'app-ventana-de-patrones',
  imports: [Icono, CdkTrapFocus],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './ventana-de-patrones.html',
})
export class VentanaDePatrones {
  readonly idReporte = input.required<string>();
  readonly parametro = input.required<ParametroDeCalibracion>();
  /** Los identificadores que el catálogo admite para este parámetro. */
  readonly admitidos = input<readonly string[]>([]);
  /** El catálogo de patrones, con sus incertidumbres por unidad. */
  readonly catalogo = input<readonly Patron[]>([]);
  readonly cerrar = output<void>();

  private readonly api = inject(CalibracionApi);
  protected readonly uso = this.api.usarPatron();
  protected readonly retiro = this.api.quitarPatron();
  private readonly hoy = fechaIso(inject(HOY)());

  private readonly cerrarBoton = viewChild.required<ElementRef<HTMLButtonElement>>('cerrarBoton');

  /** Los que tiene el parámetro ahora y cuentan: uno copiado en otra unidad hay que volver a elegirlo. */
  private readonly puestos = computed(
    () =>
      new Set(
        (this.parametro().patrones ?? [])
          .filter((patron) => !patron.otraUnidad)
          .map((patron) => patron.id!),
      ),
  );

  private readonly elegidosAMano = signal<ReadonlySet<string> | null>(null);
  protected readonly elegidos = computed(() => this.elegidosAMano() ?? this.puestos());

  protected readonly enviando = signal(false);
  protected readonly fallo = signal<unknown>(null);

  protected readonly unidad = computed(() => this.parametro().unidad ?? '');

  protected readonly opciones = computed<readonly OpcionDePatron[]>(() => {
    const porId = new Map(this.catalogo().map((patron) => [patron.id!, patron]));
    const copiados = this.parametro().patrones ?? [];
    // Los admitidos, y además los que el reporte ya tiene aunque el catálogo ya no los admita: se pueden quitar.
    const ids = [...new Set([...this.admitidos(), ...copiados.map((copia) => copia.id!)])];

    return ids
      .map((id) => {
        const patron = porId.get(id);
        const copia = copiados.find((c) => c.id === id);
        const vence = patron?.vencimientoCertificado ?? copia?.vencimiento;
        // La regla compartida con los patrones de la orden. El vencimiento es el que enseña la
        // ficha, que cae a la copia del reporte si el catálogo no trae fecha.
        const llegada = patron
          ? llegadaDelPatron(
              { ...patron, vencimientoCertificado: vence },
              this.parametro().idUnidad,
              this.hoy,
            )
          : null;
        const declarada = llegada?.incertidumbre;
        const ficha = [
          patron?.marca ?? copia?.marca,
          (patron?.serie ?? copia?.serie) ? `Serie ${patron?.serie ?? copia?.serie}` : '',
          (patron?.codigoInterno ?? copia?.codigoInterno)
            ? `Código ${patron?.codigoInterno ?? copia?.codigoInterno}`
            : '',
          (patron?.certificado ?? copia?.certificado)
            ? `Cert. ${patron?.certificado ?? copia?.certificado}`
            : '',
          vence ? `${vence < this.hoy ? 'venció el' : 'vence'} ${fechaCorta(vence)}` : '',
        ]
          .filter(Boolean)
          .join(' · ');

        let motivo: string | null = null;
        let actualizar: string | null = null;
        if (!patron) {
          motivo = 'Ya no está en el catálogo';
        } else if (!this.admitidos().includes(id)) {
          motivo = 'El catálogo ya no lo admite para este parámetro';
        } else if (llegada?.motivo === 'RETIRADO') {
          motivo = 'Retirado';
        } else if (llegada?.motivo === 'VENCIDO') {
          motivo = 'Certificado vencido';
        } else if (llegada?.motivo === 'SIN_U') {
          motivo = `Sin U registrada para ${this.unidad()} · Registrarla en Catálogo › Patrones`;
        }

        if (!motivo && copia && patron && declarada) {
          if (!copia.vigente) {
            actualizar = 'La copia del reporte está vencida';
          } else if (
            copia.certificado !== patron.certificado ||
            copia.vencimiento !== patron.vencimientoCertificado
          ) {
            actualizar = 'El catálogo tiene otro certificado';
          } else if (
            copia.incertidumbre !== declarada.incertidumbre ||
            (copia.factorCobertura ?? 2) !== (declarada.factorCobertura ?? 2)
          ) {
            actualizar = 'El catálogo tiene otra U';
          }
        }

        return {
          id,
          nombre: patron?.nombre ?? copia?.nombre ?? 'Patrón',
          ficha,
          u: declarada
            ? `${conComa(declarada.incertidumbre)} ${this.unidad()} (k = ${conComa(declarada.factorCobertura ?? 2)})`
            : '—',
          motivo,
          actualizar,
        };
      })
      .sort(
        (a, b) => Number(!!a.motivo) - Number(!!b.motivo) || a.nombre.localeCompare(b.nombre, 'es'),
      );
  });

  /**
   * Si una casilla se puede tocar: una elegible siempre; una que no lo es, solo para quitarla si ya
   * estaba puesta.
   */
  protected sePuedeTocar(opcion: OpcionDePatron): boolean {
    return !opcion.motivo || this.puestos().has(opcion.id) || this.elegidos().has(opcion.id);
  }

  protected alternar(id: string): void {
    const siguiente = new Set(this.elegidos());
    if (siguiente.has(id)) {
      siguiente.delete(id);
    } else {
      siguiente.add(id);
    }
    this.elegidosAMano.set(siguiente);
  }

  /** Los elegidos cuya copia hay que renovar: ponerlos otra vez es lo que la actualiza. */
  private readonly porActualizar = computed(
    () =>
      new Set(
        this.opciones()
          .filter((opcion) => opcion.actualizar && this.puestos().has(opcion.id))
          .map((opcion) => opcion.id),
      ),
  );

  /**
   * Lo que hay que poner y lo que hay que quitar para llegar a lo elegido. Se pone lo elegido que el reporte no
   * tiene y lo elegido cuya copia ya no es la del catálogo.
   */
  private readonly cambios = computed(() => {
    const elegidos = this.elegidos();
    const todos = (this.parametro().patrones ?? []).map((patron) => patron.id!);

    return {
      poner: [...elegidos].filter((id) => !this.puestos().has(id) || this.porActualizar().has(id)),
      quitar: todos.filter((id) => !elegidos.has(id)),
    };
  });

  protected readonly hayCambios = computed(
    () => this.cambios().poner.length > 0 || this.cambios().quitar.length > 0,
  );

  /** Si el elegido está en el reporte con una copia vieja: se dice junto a él, «Actualizar». */
  protected seActualiza(opcion: OpcionDePatron): boolean {
    return this.porActualizar().has(opcion.id) && this.elegidos().has(opcion.id);
  }

  protected readonly textoDelBoton = computed(() => {
    const cuantos = this.elegidos().size;
    const { poner, quitar } = this.cambios();

    if (!cuantos) {
      return 'Quitar los patrones';
    }
    if (!quitar.length && poner.length && poner.every((id) => this.porActualizar().has(id))) {
      return poner.length === 1
        ? 'Actualizar el patrón'
        : `Actualizar los ${poner.length} patrones`;
    }

    return cuantos === 1 ? 'Usar este patrón' : `Usar estos ${cuantos} patrones`;
  });

  protected readonly mensajeDeError = computed(() => traducirError(this.fallo()));
  protected readonly detalles = computed(() => detallesDe(this.fallo()));

  constructor() {
    afterNextRender(() => this.cerrarBoton().nativeElement.focus());
  }

  /** Pone y quita, uno detrás de otro, y cierra si todo salió bien. */
  protected async aplicar(): Promise<void> {
    const { poner, quitar } = this.cambios();
    const id = this.idReporte();
    const idParametro = this.parametro().id!;

    this.enviando.set(true);
    this.fallo.set(null);
    try {
      for (const idEquipoPatron of poner) {
        await this.uso.mutateAsync({ id, idParametro, idEquipoPatron });
      }
      for (const idEquipoPatron of quitar) {
        await this.retiro.mutateAsync({ id, idParametro, idEquipoPatron });
      }
      this.cerrar.emit();
    } catch (fallo) {
      this.fallo.set(fallo);
    } finally {
      this.enviando.set(false);
    }
  }
}

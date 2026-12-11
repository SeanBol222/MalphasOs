import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  FormArray,
  FormControl,
  FormGroup,
  NonNullableFormBuilder,
  ReactiveFormsModule,
} from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Router, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { CatalogoApi } from '../catalogo-api';
import { detallesDe, traducirError } from '../../../core/errores/traducir';
import { fechaCorta } from '../../../core/fechas';
import { Patron } from '../../../core/api/tipos';
import { leerDecimal, textoDecimal } from './plantilla-de-calibracion';

/** Un certificado declara una incertidumbre por unidad, y son pocas: el tope del servidor. */
export const MAXIMO_DE_INCERTIDUMBRES = 50;

/** El factor de cobertura que casi todo certificado declara, y el que el servidor da si no se escribe. */
const FACTOR_USUAL = '2';

/** El factor k tiene como mucho dos cifras enteras y dos decimales, y no baja de 1. */
const FACTOR = /^\d{1,2}(?:[.,]\d{1,2})?$/;

type FilaDeIncertidumbre = FormGroup<{
  idUnidad: FormControl<string>;
  incertidumbre: FormControl<string>;
  factorCobertura: FormControl<string>;
}>;

interface FilaEscrita {
  idUnidad: string;
  incertidumbre: string;
  factorCobertura: string;
}

/**
 * La incertidumbre del certificado de un equipo patrón, una por unidad (V70, 2026-12-10).
 *
 * <p>Es lo que el informe de calibración usa en su presupuesto: la incertidumbre expandida U y su factor de
 * cobertura k, tal como los declara el certificado. <b>Se escribe en la unidad en que se usa el patrón</b>:
 * si el certificado de una pesa da 2 g y se usa en kg, se escribe 0,002 kg —la pantalla lo dice porque el
 * servidor no puede saberlo—.
 *
 * <p>Se manda la lista entera y la lista vacía las quita todas. Cambiar el número del certificado, desde la
 * edición del patrón, las borra: eran de aquel certificado. Un patrón retirado no declara ninguna —decidido
 * por el usuario— y se ve sin poder tocarlo.
 *
 * <p>Sin incertidumbre en una unidad un patrón se sigue usando en las verificaciones del preventivo, pero el
 * ingeniero no lo podrá elegir para calibrar en esa unidad.
 */
@Component({
  selector: 'app-incertidumbres-del-patron',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './incertidumbres-del-patron.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class IncertidumbresDelPatron {
  readonly id = input.required<string>();

  private readonly fb = inject(NonNullableFormBuilder);
  private readonly router = inject(Router);
  private readonly catalogo = inject(CatalogoApi);

  protected readonly detalle = this.catalogo.detallePatron(this.id);
  protected readonly unidades = this.catalogo.unidadesConMagnitud();
  protected readonly guardado = this.catalogo.declararIncertidumbres();

  protected readonly filas: FormArray<FilaDeIncertidumbre> = this.fb.array<FilaDeIncertidumbre>([]);

  private readonly escritas = toSignal(
    this.filas.valueChanges.pipe(map(() => this.filas.getRawValue() as FilaEscrita[])),
    { initialValue: [] as FilaEscrita[] },
  );

  protected readonly unidadNueva = signal('');
  protected readonly fallo = signal('');
  protected readonly detalles = signal<readonly string[]>([]);

  /** Ya se llenó una vez desde el servidor. */
  private llenado = false;

  protected readonly patron = computed<Patron | undefined>(() => this.detalle.data());

  protected readonly cargando = computed(
    () => this.detalle.isPending() || this.unidades.isPending(),
  );

  /** El servidor dice que ese patrón no existe: 404. Cualquier otro fallo es «no se pudo consultar». */
  protected readonly noExiste = computed(() => {
    const error = this.detalle.error();

    return error instanceof HttpErrorResponse && error.status === 404;
  });

  /** Un patrón retirado no declara incertidumbres. */
  protected readonly bloqueado = computed(() => this.patron()?.estadoActivo === false);

  /** Por qué no se pudo traer, salvo que el patrón no exista: eso lo dice su propio aviso, no los dos. */
  protected readonly mensajeDeError = computed(() => {
    const error = (this.noExiste() ? null : this.detalle.error()) ?? this.unidades.error();

    return error ? traducirError(error) : '';
  });

  /** «THERMO METER · Serie 11060 · Código 3181 · Certificado CC 485407 · vence el 10 nov 2026». */
  protected readonly ficha = computed(() => {
    const p = this.patron();

    if (!p) {
      return '';
    }

    return [
      [p.marca, p.modelo].filter(Boolean).join(' '),
      p.serie ? `Serie ${p.serie}` : '',
      p.codigoInterno ? `Código ${p.codigoInterno}` : '',
      p.certificado ? `Certificado ${p.certificado}` : '',
      p.vencimientoCertificado ? `vence el ${fechaCorta(p.vencimientoCertificado)}` : '',
    ]
      .filter(Boolean)
      .join(' · ');
  });

  /** Las unidades que todavía no tienen su fila: una incertidumbre por unidad. */
  protected readonly unidadesLibres = computed(() => {
    const usadas = new Set(this.escritas().map((fila) => fila.idUnidad));

    return (this.unidades.data() ?? []).filter((u) => !usadas.has(u.id!));
  });

  protected readonly lleno = computed(() => this.escritas().length >= MAXIMO_DE_INCERTIDUMBRES);

  /** Qué falta para guardar, en frases. */
  protected readonly problemas = computed(() => {
    const problemas: string[] = [];

    this.escritas().forEach((fila) => {
      const simbolo = this.simboloDe(fila.idUnidad);
      const u = leerDecimal(fila.incertidumbre);
      const k = FACTOR.test(fila.factorCobertura.trim())
        ? Number(fila.factorCobertura.trim().replace(',', '.'))
        : null;

      if (u === null || u <= 0) {
        problemas.push(`La incertidumbre U en ${simbolo} es un número mayor que cero.`);
      }
      if (k === null || k < 1) {
        problemas.push(
          `El factor k en ${simbolo} es un número desde 1, con dos decimales como mucho.`,
        );
      }
    });

    return problemas;
  });

  /** Cuántas cosas faltan, para quien lee con voz: solo cambia —y solo se anuncia— cuando cambia la cuenta. */
  protected readonly avisoDeFaltas = computed(() => {
    const faltan = this.problemas().length;

    return faltan
      ? `Para guardar falta${faltan === 1 ? '' : 'n'} ${faltan} ${faltan === 1 ? 'cosa' : 'cosas'}.`
      : 'Todo listo para guardar.';
  });

  protected readonly puedeGuardar = computed(
    () =>
      !this.guardado.isPending() &&
      !this.bloqueado() &&
      !this.problemas().length &&
      !this.cargando(),
  );

  constructor() {
    // Lo que el servidor tiene, no lo que quedó en la caché: con el patrón ya visto, la caché responde al
    // instante y la consulta vuelve a salir. Mientras sale no se llena, y al llegar se rellena si nadie ha
    // tocado todavía las filas; una vez que se escribe, lo escrito manda.
    effect(() => {
      const patron = this.patron();

      if (!patron || this.detalle.isFetching()) {
        return;
      }
      if (this.llenado && this.filas.dirty) {
        return;
      }
      this.llenado = true;
      this.llenar(patron);
      // Un patron retirado no declara incertidumbres: se ven, y no se tocan.
      if (patron.estadoActivo === false) {
        this.filas.disable();
      }
    });
  }

  protected simboloDe(idUnidad: string): string {
    return this.unidades.data()?.find((u) => u.id === idUnidad)?.simbolo ?? '';
  }

  protected magnitudDe(idUnidad: string): string {
    return this.unidades.data()?.find((u) => u.id === idUnidad)?.magnitud ?? '';
  }

  protected anadir(): void {
    const id = this.unidadNueva();

    if (!id || this.lleno() || this.bloqueado()) {
      return;
    }
    this.filas.markAsDirty();
    this.filas.push(this.fila({ idUnidad: id, incertidumbre: '', factorCobertura: FACTOR_USUAL }));
    this.unidadNueva.set('');
  }

  protected quitar(indice: number): void {
    this.filas.markAsDirty();
    this.filas.removeAt(indice);
  }

  protected async guardar(): Promise<void> {
    if (!this.puedeGuardar()) {
      return;
    }

    this.fallo.set('');
    this.detalles.set([]);
    try {
      await this.guardado.mutateAsync({
        id: this.id(),
        cuerpo: {
          incertidumbres: this.escritas().map((fila) => ({
            idUnidad: fila.idUnidad,
            incertidumbre: leerDecimal(fila.incertidumbre)!,
            factorCobertura: Number(fila.factorCobertura.trim().replace(',', '.')),
          })),
        },
      });
      void this.router.navigate(['/catalogo/patrones']);
    } catch (error) {
      this.fallo.set(traducirError(error));
      this.detalles.set(detallesDe(error));
    }
  }

  protected cancelar(): void {
    void this.router.navigate(['/catalogo/patrones']);
  }

  private llenar(patron: Patron): void {
    this.filas.clear();
    for (const incertidumbre of patron.incertidumbres ?? []) {
      this.filas.push(
        this.fila({
          idUnidad: incertidumbre.idUnidad!,
          incertidumbre: textoDecimal(incertidumbre.incertidumbre),
          factorCobertura: textoDecimal(incertidumbre.factorCobertura),
        }),
      );
    }
  }

  private fila(datos: FilaEscrita): FilaDeIncertidumbre {
    return this.fb.group({
      idUnidad: this.fb.control(datos.idUnidad),
      incertidumbre: this.fb.control(datos.incertidumbre),
      factorCobertura: this.fb.control(datos.factorCobertura),
    });
  }
}

import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { AreaApi } from '../../client/area-api';
import { ClienteApi } from '../../client/cliente-api';
import { SedeApi } from '../../client/sede-api';
import { cascadaDeModelo } from '../cascada-de-modelo';
import { EquipoApi } from '../equipo-api';
import { detallesDe, traducirError } from '../../../core/errores/traducir';
import { ModeloCreado, PanelDeModelo } from './panel-de-modelo';
import { Icono } from '../../../shared/icono/icono';

/**
 * Registro de un equipo en un area de servicio: el final de la cadena del catalogo.
 *
 * <p>Aqui un modelo deja de ser una entrada de catalogo y pasa a ser <b>una maquina concreta</b>. Lo
 * unico obligatorio es el modelo: el inventario, la fecha y el valor de compra pueden faltar, porque un
 * equipo se registra cuando llega y esos datos aparecen despues. <b>La serie tambien</b>, desde el
 * 2026-11-03: una maquina sin serie legible recibe del servidor una provisional, {@code P:} y el
 * comienzo de su identificador, que se cambia por la real desde el area.
 *
 * <p><b>Se entra por dos caminos y la pantalla es la misma</b>, decidido el 2026-09-26:
 *
 * <ul>
 *   <li>Desde un area —{@code /areas/:id/equipos/nuevo}—, y entonces el area ya esta fijada.
 *   <li>Desde el listado de equipos —{@code /equipos/nuevo}—, y entonces se elige cliente, sede y area
 *       en tres desplegables encadenados, porque quien llega ahi no viene navegando desde un cliente.
 * </ul>
 *
 * <p>Duplicar el formulario habria sido la via directa a que uno de los dos se quedara sin un arreglo. <b>Y
 * desde el 2026-12-06 hay un tercero</b>: la ventana que abre «Registrar equipo» sobre el listado
 * —{@code enVentana}—, que pone ella el título y recibe el aviso de registrado o cancelado en vez de navegar.
 * <b>Y desde el 2026-12-18 la ventana se abre también con el área dada</b>, desde la ficha de una sede o de
 * un área: entonces cliente, sede y área salen con candado en vez de preguntarse.
 *
 * <p><b>El modelo se elige de lo general a lo concreto: tipo, marca y modelo</b>, decidido el
 * 2026-10-04. Antes era una sola lista de modelos etiquetada «tipo · marca · fabricante», y eso tenia
 * dos problemas: quien registra un equipo no sabe de memoria como se llama cada modelo, y la etiqueta
 * <b>no llevaba el nombre del modelo</b> —que existe desde V11—, de modo que dos modelos de la misma
 * marca y el mismo tipo salian como dos opciones identicas. El tecnico tiene el aparato delante:
 * sabe que es un monitor, lee la marca en la carcasa, y entonces el nombre del modelo ya es una lista
 * corta.
 *
 * <p><b>El modelo se puede crear aqui mismo</b>, con lo que le falte al catalogo. Obligar a salir,
 * recorrer cuatro pantallas y volver a empezar era la forma segura de que alguien registrara el equipo
 * con un modelo parecido pero equivocado. Ver {@link PanelDeModelo}.
 */
@Component({
  selector: 'app-nuevo-equipo',
  imports: [Icono, ReactiveFormsModule, RouterLink, PanelDeModelo],
  templateUrl: './nuevo-equipo.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NuevoEquipo {
  /**
   * El area en la que se instala, cuando se entra desde ella.
   *
   * <p>Vacio al entrar desde el listado de equipos: se elige en el formulario. El nombre es {@code id}
   * porque es el parametro de la ruta y {@code withComponentInputBinding} los empareja por nombre.
   */
  readonly id = input<string>('');

  /** Dentro de la ventana del listado: sin título propio, y al terminar avisa en vez de navegar. */
  readonly enVentana = input(false);
  /** El equipo quedó registrado, con el área en la que se instaló. Solo en la ventana. */
  readonly registrado = output<string>();
  /** Se canceló sin registrar. Solo en la ventana. */
  readonly cancelado = output<void>();

  private readonly router = inject(Router);
  private readonly formBuilder = inject(FormBuilder);

  protected readonly formulario = this.formBuilder.nonNullable.group({
    idCliente: [''],
    idSede: [''],
    idAreaElegida: [''],
    // Tipo y marca no viajan al servidor: solo acotan la lista del modelo, que es lo que se registra.
    // Se llaman «elegido» y no idTipo/idMarca porque el panel de crear modelo, que se abre dentro de
    // este formulario, ya tiene campos con esos identificadores: dos elementos con el mismo id en la
    // misma pagina dejan a las etiquetas sin saber a cual apuntan.
    idTipoElegido: [''],
    idMarcaElegida: [''],
    idModelo: ['', Validators.required],
    serie: ['', Validators.maxLength(50)],
    numeroInventario: ['', Validators.maxLength(50)],
    fechaCompra: [''],
    valorCompra: [null as number | null],
    proveedor: ['', Validators.maxLength(100)],
  });

  /** Los formularios reactivos no son senales; sin esto, ningun calculado volveria a evaluarse. */
  protected readonly valores = toSignal(
    this.formulario.valueChanges.pipe(map(() => this.formulario.getRawValue())),
    { initialValue: this.formulario.getRawValue() },
  );

  /** Si el area viene dada, no se pregunta por ella ni por su cliente. */
  protected readonly areaFijada = computed(() => !!this.id());

  /** El area de destino: la de la ruta, o la elegida en los desplegables. */
  private readonly idArea = computed(() => this.id() || this.valores().idAreaElegida);

  protected readonly area = inject(AreaApi).detalle(this.idArea);
  protected readonly alta = inject(EquipoApi).registrar();

  // Los tres desplegables encadenados. Cada consulta espera a que la anterior tenga eleccion: sin el
  // `enabled` de los servicios se pediria /clients//headquarters con un identificador vacio.
  protected readonly clientes = inject(ClienteApi).listar(computed(() => !this.areaFijada()));
  protected readonly sedes = inject(SedeApi).listarDe(computed(() => this.valores().idCliente));
  protected readonly areas = inject(AreaApi).listarDe(computed(() => this.valores().idSede));

  /** Si el panel de creacion de modelo esta abierto. */
  protected readonly creandoModelo = signal(false);

  /**
   * Tipo, marca y modelo, encadenados. La logica vive en {@link cascadaDeModelo} desde el 2026-12-05,
   * compartida con la correccion del modelo desde la hoja de vida.
   */
  private readonly cascada = cascadaDeModelo(
    computed(() => ({
      idTipo: this.valores().idTipoElegido,
      idMarca: this.valores().idMarcaElegida,
    })),
  );
  protected readonly tiposOfrecidos = this.cascada.tiposOfrecidos;
  protected readonly marcasOfrecidas = this.cascada.marcasOfrecidas;
  protected readonly modelosOfrecidos = this.cascada.modelosOfrecidos;
  protected readonly tipoSinModelos = this.cascada.tipoSinModelos;
  protected readonly sinModelos = this.cascada.sinModelos;

  /** Solo se ofrecen sedes y areas abiertas: el backend rechaza una referencia cerrada. */
  protected readonly sedesAbiertas = computed(() =>
    (this.sedes.data() ?? []).filter((sede) => sede.estadoActivo),
  );
  protected readonly areasAbiertas = computed(() =>
    (this.areas.data() ?? []).filter((area) => area.estadoActivo),
  );

  /** Público para la ventana, que no se cierra mientras registra. */
  readonly enviando = computed(() => this.alta.isPending());
  protected readonly mensajeDeError = computed(() =>
    this.alta.isError() ? traducirError(this.alta.error()) : '',
  );
  protected readonly detalles = computed(() => detallesDe(this.alta.error()));

  /**
   * Con el área dada y en la ventana (2026-12-18, cambio 13), el primer bloque dice dónde se instala con
   * candados en vez de preguntarlo: quien la abre desde un área no tiene que elegirla, pero sí ver dónde va.
   */
  protected readonly dondeConCandado = computed(() => this.areaFijada() && this.enVentana());

  /** Los bloques van numerados; el primero, dónde se instala, no existe en la página con el área dada. */
  protected readonly numeroDe = (bloque: number) =>
    this.areaFijada() && !this.enVentana() ? bloque - 1 : bloque;

  // La sede y el cliente del área dada, solo para nombrarlos en los candados: en la página no se piden.
  private readonly sedeFijada = inject(SedeApi).detalle(
    computed(() => (this.dondeConCandado() ? (this.area.data()?.idSede ?? '') : '')),
  );
  private readonly clienteFijado = inject(ClienteApi).detalle(
    computed(() => this.sedeFijada.data()?.idCliente ?? ''),
  );

  /** Cliente, sede y área, con lo que se sepa de cada uno mientras llega. */
  protected readonly datosConCandado = computed(() => [
    { etiqueta: 'Cliente', valor: this.clienteFijado.data()?.razonSocial ?? '…' },
    { etiqueta: 'Sede', valor: this.sedeFijada.data()?.nombre ?? '…' },
    { etiqueta: 'Área de servicio', valor: this.area.data()?.nombre ?? '…' },
  ]);

  protected malo(campo: string): boolean {
    const control = this.formulario.get(campo);

    return !!control && control.invalid && control.touched;
  }

  /** Falta el destino cuando se entro por el listado y no se ha elegido area. */
  protected readonly sinDestino = computed(() => !this.areaFijada() && !this.valores().idAreaElegida);

  /** Al cambiar de cliente o de sede, lo elegido debajo deja de valer. */
  protected clienteCambio(): void {
    this.formulario.patchValue({ idSede: '', idAreaElegida: '' });
  }

  protected sedeCambio(): void {
    this.formulario.patchValue({ idAreaElegida: '' });
  }

  /** Al cambiar de tipo, la marca y el modelo elegidos dejan de valer; al cambiar de marca, el modelo. */
  protected tipoCambio(): void {
    this.formulario.patchValue({ idMarcaElegida: '', idModelo: '' });
  }

  /** «Cancelar» de la ventana: mientras registra no la cierra, porque el equipo puede quedar registrado. */
  protected cancelar(): void {
    if (!this.enviando()) {
      this.cancelado.emit();
    }
  }

  protected marcaCambio(): void {
    this.formulario.patchValue({ idModelo: '' });
  }

  /**
   * El modelo recien creado en el panel queda elegido, con su tipo y su marca: es lo que se vino a
   * hacer, y la cascada tiene que quedar coherente con el, o el desplegable del modelo no lo ofreceria.
   */
  protected usarModelo(creado: ModeloCreado): void {
    this.formulario.patchValue({
      idTipoElegido: creado.idTipo,
      idMarcaElegida: creado.idMarca,
      idModelo: creado.idModelo,
    });
    this.creandoModelo.set(false);
  }

  protected enviar(): void {
    if (this.enviando()) {
      return;
    }

    if (this.formulario.invalid || this.sinDestino()) {
      this.formulario.markAllAsTouched();

      return;
    }

    const datos = this.formulario.getRawValue();

    // Los opcionales vacios no viajan: una cadena vacia no es un numero de inventario y una fecha
    // vacia no es una fecha de compra.
    this.alta.mutate(
      {
        idArea: this.idArea(),
        equipo: {
          idModelo: datos.idModelo,
          ...(datos.serie.trim() ? { serie: datos.serie.trim() } : {}),
          ...(datos.numeroInventario ? { numeroInventario: datos.numeroInventario } : {}),
          ...(datos.fechaCompra ? { fechaCompra: datos.fechaCompra } : {}),
          ...(datos.valorCompra === null ? {} : { valorCompra: datos.valorCompra }),
          ...(datos.proveedor.trim() ? { proveedor: datos.proveedor.trim() } : {}),
        },
      },
      {
        onSuccess: () => {
          if (this.enVentana()) {
            this.registrado.emit(this.idArea());
          } else {
            void this.router.navigate(['/areas', this.idArea()]);
          }
        },
      },
    );
  }
}

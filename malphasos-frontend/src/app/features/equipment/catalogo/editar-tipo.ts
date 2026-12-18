import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { CatalogoApi } from '../catalogo-api';
import { PlantillaDeCalibracionApi } from '../plantilla-de-calibracion-api';
import { FAMILIAS } from './plantilla-de-calibracion';
import { detallesDe, traducirError } from '../../../core/errores/traducir';
import { Buscador } from '../../../shared/buscador/buscador';
import { tecnologiasAutorizadas } from './tecnologias';
import { ProtocolosDelTipo } from './protocolos-del-tipo';
import { ConfiguracionDeVerificacion, Verificacion } from './verificacion';
import { VerificacionEnCurso } from './panel-de-verificacion';
import { AsignacionDeProtocolos } from '../../../core/api/tipos';
import { Icono } from '../../../shared/icono/icono';

/**
 * Edicion de un tipo de equipo.
 *
 * <p><b>Sin la modalidad de verificacion</b>, y no es un olvido: el backend la dejo fuera de
 * {@code EquipmentTypeUpdateRequest} y le dio ruta propia. Se cambia desde la lista del catalogo, que
 * es donde esta la operacion que le corresponde.
 */
@Component({
  selector: 'app-editar-tipo',
  imports: [Icono, ReactiveFormsModule, RouterLink, Buscador, ProtocolosDelTipo, Verificacion],
  templateUrl: './editar-tipo.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EditarTipo {
  readonly id = input.required<string>();

  /**
   * En la ventana de la lista de tipos (2026-12-06, pedido por el usuario): sin título propio, y al
   * terminar —guardado o cancelado— avisa en vez de navegar.
   */
  readonly enVentana = input(false);
  readonly terminado = output<void>();

  /** El protocolo, contraíble (2026-12-06, pedido por el usuario) y abierto al llegar. */
  protected readonly protocoloAbierto = signal(true);

  /** El uso y la limpieza, plegados como en el alta: se pueden completar después. */
  protected readonly fichaAbierta = signal(false);

  /**
   * La verificación, dentro de la ventana desde el 2026-12-06 (pedido por el usuario): hasta ese día se
   * cambiaba con un botón de la lista, en un panel bajo la fila. Plegada al abrir, y se guarda con
   * «Guardar cambios», detrás de los datos del tipo. Solo se manda si se abrió: el bloque arranca vacío
   * hasta que le llega lo guardado, y mandarlo sin haberlo mirado podría borrarlo.
   */
  protected readonly verificacionAbierta = signal(false);
  protected readonly verificacionTocada = signal(false);
  protected readonly verificacion = signal<ConfiguracionDeVerificacion>({
    verificaciones: [],
    valida: true,
  });
  private readonly bloqueDeVerificacion = viewChild(Verificacion);
  // inject() y no this.api: este campo va antes que el de la API, y aún no existiría.
  protected readonly cambioDeVerificaciones = inject(CatalogoApi).declararVerificaciones();

  /**
   * Retirar el tipo, también desde la ventana (2026-12-06): el botón va junto a la equis y la pregunta
   * sustituye al pie. Ninguna pantalla devuelve un tipo retirado, por eso se pregunta.
   */
  readonly confirmandoRetiro = signal(false);
  protected readonly baja = inject(CatalogoApi).retirarTipo();

  private readonly api = inject(CatalogoApi);
  private readonly router = inject(Router);

  protected readonly tipo = this.api.detalleTipo(this.id);

  /**
   * Con qué calibración se calibra (V75, maqueta «Cal-A-Tipo», 2026-12-14): una fila que no se pliega ni se
   * guarda aquí, porque la calibración es compartida y se edita en Catálogo › Calibraciones. Solo en un tipo
   * vigente, como el botón de antes; uno que no se calibra responde la «sin declarar», con `id` nulo.
   */
  protected readonly calibracionDelTipo = inject(PlantillaDeCalibracionApi).plantilla(
    this.id,
    () => !!this.tipo.data()?.estadoActivo,
  );

  protected readonly calibracion = computed(() => {
    const guardada = this.calibracionDelTipo.data();

    if (!guardada?.id) {
      return null;
    }

    return {
      id: guardada.id,
      nombre: guardada.nombre ?? '',
      familia: FAMILIAS.find((f) => f.codigo === guardada.familia)?.nombre ?? '',
    };
  });

  /** Lo que el tipo verifica hoy, para que el bloque abra con ello puesto. */
  protected readonly verificacionGuardada = computed<readonly VerificacionEnCurso[] | null>(() => {
    const datos = this.tipo.data();
    if (!datos) {
      return null;
    }

    // El contrato declara opcional cada campo: una verificación incompleta se descarta en vez de
    // afirmar que trae lo que no trae.
    return (datos.verificaciones ?? [])
      .filter((v) => !!v.magnitudId && !!v.unidadId)
      .map((v) => ({
        magnitudId: v.magnitudId!,
        unidadId: v.unidadId!,
        modalidad: v.modalidad ?? null,
        // En el orden en que los devuelve el servidor, que es el declarado: no se ordenan por valor.
        puntos: (v.puntos ?? []).filter((p) => p.valor !== undefined).map((p) => p.valor!),
        tolerancia: v.tolerancia ?? null,
        valida: true,
      }));
  });

  /** Lo que se verifica, dicho en la cabecera del bloque para que se vea aun plegado. */
  protected readonly resumenDeVerificacion = computed(() => {
    const cuantas = this.verificacionTocada()
      ? this.verificacion().verificaciones.length
      : (this.tipo.data()?.verificaciones?.length ?? 0);

    return cuantas ? `${cuantas} ${cuantas === 1 ? 'magnitud' : 'magnitudes'}` : 'Sin verificación';
  });

  /** Los patrones de cada verificación se eligen en su página, si el tipo se verifica y está activo. */
  protected readonly conPatrones = computed(
    () => !!this.tipo.data()?.estadoActivo && !!this.tipo.data()?.verificaciones?.length,
  );

  /** Cuántos protocolos tiene, dicho en la cabecera del bloque para que se vea aun contraído. */
  protected readonly resumenDeProtocolo = computed(() => {
    const cuantos =
      this.protocolos()?.protocolos?.length ?? this.protocolosActuales.data()?.length ?? 0;

    return cuantos
      ? `${cuantos} ${cuantos === 1 ? 'protocolo' : 'protocolos'}`
      : 'Sin protocolo';
  });

  protected alternarVerificacion(): void {
    this.verificacionAbierta.update((abierta) => !abierta);
    this.verificacionTocada.set(true);
  }

  /** «Retirar» de la cabecera: la pregunta va en el pie, y pulsarlo otra vez la quita. */
  pedirRetiro(): void {
    this.confirmandoRetiro.update((pidiendo) => !pidiendo);
  }

  protected retirar(): void {
    this.baja.mutate(this.id(), {
      onSuccess: () => this.salir(),
      onSettled: () => this.confirmandoRetiro.set(false),
    });
  }

  /** Las mismas autorizadas que en el alta, y por el mismo motivo. */
  protected readonly tecnologias = computed(() => tecnologiasAutorizadas(this.tipos.data()));

  private readonly tipos = this.api.listarTipos();
  protected readonly cambio = this.api.editarTipo();

  /** Los protocolos que el tipo tiene hoy, para empezar la lista. */
  protected readonly protocolosActuales = this.api.protocolosDeTipo(this.id);
  protected readonly asignacion = this.api.asignarProtocolos();

  /** La lista tal como esta en pantalla. Se guarda despues del tipo, con el mismo boton. */
  protected readonly protocolos = signal<AsignacionDeProtocolos | null>(null);

  protected readonly formulario = inject(FormBuilder).nonNullable.group({
    nombre: ['', [Validators.required, Validators.maxLength(50)]],
    tecnologiaPredominante: ['', [Validators.required, Validators.maxLength(50)]],
    definicionTecnica: ['', [Validators.required, Validators.maxLength(250)]],
    recomendacionesCuidado: ['', [Validators.required, Validators.maxLength(250)]],
    uso: ['', Validators.maxLength(250)],
    limpiezaCotidiana: ['', Validators.maxLength(250)],
  });

  constructor() {
    effect(() => {
      const datos = this.tipo.data();

      if (datos && this.formulario.pristine) {
        this.formulario.setValue({
          nombre: datos.nombre ?? '',
          tecnologiaPredominante: datos.tecnologiaPredominante ?? '',
          definicionTecnica: datos.definicionTecnica ?? '',
          recomendacionesCuidado: datos.recomendacionesCuidado ?? '',
          uso: datos.uso ?? '',
          limpiezaCotidiana: datos.limpiezaCotidiana ?? '',
        });
      }
    });
  }

  protected readonly enviando = computed(
    () =>
      this.cambio.isPending() ||
      this.asignacion.isPending() ||
      this.cambioDeVerificaciones.isPending() ||
      this.baja.isPending(),
  );
  protected readonly mensajeDeError = computed(() => {
    if (this.baja.isError()) {
      return traducirError(this.baja.error());
    }
    if (this.cambioDeVerificaciones.isError()) {
      return `Los datos del tipo se guardaron, pero su verificación no: ${traducirError(this.cambioDeVerificaciones.error())}`;
    }
    if (this.asignacion.isError()) {
      return `Los datos del tipo se guardaron, pero sus protocolos no: ${traducirError(this.asignacion.error())}`;
    }

    return this.cambio.isError() || this.tipo.isError()
      ? traducirError(this.cambio.error() ?? this.tipo.error())
      : '';
  });
  protected readonly detalles = computed(() => detallesDe(this.cambio.error()));

  protected malo(campo: string): boolean {
    const control = this.formulario.get(campo);

    return !!control && control.invalid && control.touched;
  }

  protected enviar(): void {
    if (this.formulario.invalid) {
      this.formulario.markAllAsTouched();

      return;
    }

    // Una verificación a medias no se guarda: se abre su bloque y se dice qué falta.
    if (this.verificacionTocada() && !this.verificacion().valida) {
      this.verificacionAbierta.set(true);
      this.bloqueDeVerificacion()?.marcarIntento();

      return;
    }

    const datos = this.formulario.getRawValue();

    this.cambio.mutate(
      {
        id: this.id(),
        cambio: {
          nombre: datos.nombre,
          tecnologiaPredominante: datos.tecnologiaPredominante,
          definicionTecnica: datos.definicionTecnica,
          recomendacionesCuidado: datos.recomendacionesCuidado,
          // Se mandan siempre, vacios incluidos: para el backend un blanco es «vaciar», y es la unica
          // forma de quitar un uso que ya no aplica.
          uso: datos.uso,
          limpiezaCotidiana: datos.limpiezaCotidiana,
        },
      },
      { onSuccess: () => this.guardarVerificacion() },
    );
  }

  /** Detrás de los datos del tipo, la verificación, si se abrió. */
  private guardarVerificacion(): void {
    if (!this.verificacionTocada()) {
      this.guardarProtocolos();

      return;
    }

    this.cambioDeVerificaciones.mutate(
      { id: this.id(), verificaciones: [...this.verificacion().verificaciones] },
      { onSuccess: () => this.guardarProtocolos() },
    );
  }

  /**
   * Se manda siempre que la lista se haya cargado, aunque nadie la tocara: reordenar sin cambiar nada
   * mas es una edicion, y el servidor no emite nada si lo que llega es lo que ya habia.
   */
  private guardarProtocolos(): void {
    const asignacion = this.protocolos();

    if (!asignacion || !this.protocolosActuales.isSuccess()) {
      this.salir();

      return;
    }

    this.asignacion.mutate(
      { id: this.id(), asignacion },
      { onSuccess: () => this.salir() },
    );
  }

  /** Vuelve a la lista: en la ventana, avisando; en la página, navegando. */
  protected salir(): void {
    if (this.enVentana()) {
      this.terminado.emit();
    } else {
      void this.router.navigate(['/catalogo']);
    }
  }
}

import {
  afterEveryRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  DOCUMENT,
  effect,
  ElementRef,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Sesion } from '../../core/auth/sesion';
import { traducirError } from '../../core/errores/traducir';
import { Empresa as DatosGuardados } from '../../core/api/tipos';
import { Buscador, opcionesDe } from '../../shared/buscador/buscador';
import { Icono } from '../../shared/icono/icono';
import { UbicacionApi } from '../location/ubicacion-api';
import { EmpresaApi } from './empresa-api';

/** Lo que se escribe en un campo opcional: recortado, y en blanco es que falta. */
const opcional = (valor: string) => valor.trim() || undefined;

/** Los teléfonos fijos se escriben en un campo, separados por comas: casi nunca son más de dos. */
export const MAXIMO_TELEFONOS = 5;

export function telefonosDe(texto: string): string[] {
  return texto
    .split(',')
    .map((telefono) => telefono.trim())
    .filter(Boolean);
}

/** Lo que la hoja de vida imprime de la empresa, ya compuesto: cada campo es una línea del papel. */
export interface MembreteImpreso {
  readonly nombre: string;
  readonly logo: string | null;
  /** La dirección y la ciudad, separadas por coma. */
  readonly direccion: string;
  /** Los fijos y, al final, «Móvil » y el celular, separados por « · ». */
  readonly telefonos: string;
  readonly correo: string;
}

/** Los datos de la empresa tal como quedarían guardados, con la ciudad ya por su nombre. */
export interface DatosDelMembrete {
  readonly nombre?: string | null;
  readonly logo?: string | null;
  readonly direccion?: string | null;
  readonly ciudad?: string | null;
  readonly telefonos?: readonly string[] | null;
  readonly movil?: string | null;
  readonly correo?: string | null;
}

const conTexto = (parte: string | null | undefined): parte is string =>
  !!parte && parte.trim() !== '';

/**
 * El membrete de la hoja de vida, compuesto como lo compone el servidor (2026-12-18, decisión del usuario:
 * la vista «igual al papel»). <b>Es gemela de {@code LifeSheetPrintComposer.membrete}</b>, en
 * {@code malphasos/.../equipment/application/services/lifeSheet/}: si una cambia, cambia la otra. El
 * NIT no está: ningún documento lo imprime.
 */
export function membreteDeLaHojaDeVida(datos: DatosDelMembrete): MembreteImpreso {
  const telefonos = [...(datos.telefonos ?? [])];
  if (conTexto(datos.movil)) {
    telefonos.push(`Móvil ${datos.movil}`);
  }

  return {
    nombre: datos.nombre ?? '',
    logo: datos.logo ?? null,
    direccion: [datos.direccion, datos.ciudad].filter(conTexto).join(', '),
    telefonos: telefonos.join(' · '),
    correo: datos.correo ?? '',
  };
}

/**
 * La empresa que presta el servicio (2026-10-17): el membrete de la hoja de vida y del informe, que un
 * administrador edita aquí, logo incluido.
 *
 * <p>Decidido por el usuario: hasta ese día los datos vivían en un archivo del servidor y solo cambiaban
 * reiniciando. El archivo siembra ahora el primer arranque y desde ahí manda lo que se guarde aquí. Un
 * informe ya cerrado no cambia: copia el membrete al cerrarse.
 *
 * <p>Sin empresa configurada —una instalación nueva sin archivo— el formulario sale vacío y lo dice: los
 * documentos se imprimen sin membrete hasta que alguien la guarde. El logo se pone después de guardar
 * los datos, porque el servidor lo cuelga de la empresa.
 *
 * <p>La ciudad sale del catálogo desde el 2026-10-27 (V44), con el buscador de las sedes: era texto
 * libre, y «Bogota» y «Bogotá D.C.» eran dos ciudades que nada comprobaba.
 *
 * <p>Desde el 2026-12-11 (V73) el informe de calibración tiene su propia aclaración: la del proceso habla de
 * un mantenimiento, y en un informe de calibración es justo el texto que está mal.
 *
 * <p>Desde el 2026-12-18 (cambio 6 de la revisión antes de producción, maquetas «Empresa» y «Empresa-Movil»)
 * el formulario va en cuatro bloques numerados, con el logo en el primero, y «Guardar cambios» en un panel
 * de tinta a la derecha; en un teléfono, en un pie de tinta fijo. Solo cambia cómo se ve: los campos, sus
 * límites, los permisos y lo que se manda al servidor son los de antes.
 */
@Component({
  selector: 'app-empresa',
  imports: [ReactiveFormsModule, Buscador, Icono],
  templateUrl: './empresa.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Empresa {
  private readonly api = inject(EmpresaApi);
  private readonly formBuilder = inject(FormBuilder);
  private readonly sesion = inject(Sesion);
  private readonly anfitrion: ElementRef<HTMLElement> = inject(ElementRef);
  private readonly documento = inject(DOCUMENT);
  /** El relleno que se dejó por última vez para el pie fijo, para no reescribirlo en cada pintada. */
  private rellenoDelPie = '';

  protected readonly empresa = this.api.consultar();
  private readonly ciudades = inject(UbicacionApi).listarCiudades();
  protected readonly opcionesDeCiudad = computed(() => opcionesDe(this.ciudades.data()));
  protected readonly guardado = this.api.guardar();
  protected readonly subida = this.api.subirLogo();
  protected readonly retiroDelLogo = this.api.quitarLogo();

  protected readonly puedeEscribir = computed(() => this.sesion.puede('company.write'));
  protected readonly configurada = computed(() => !!this.empresa.data());

  /**
   * Si lo guardado llegó, aunque sea «sin configurar» (nulo). Si la consulta falló, el formulario sale
   * vacío, y guardarlo mandaría vacío todo lo que no se escribió, pisando lo guardado: no se deja.
   */
  protected readonly cargada = computed(() => this.empresa.data() !== undefined);

  /** Se avisa al guardar con éxito; se borra en cuanto se vuelve a escribir. */
  protected readonly guardadoConExito = signal(false);

  /**
   * Se pulsó «Guardar cambios» con algo mal escrito (revisión de código, 2026-12-18): el botón está
   * siempre a la vista y los mensajes van junto a cada campo, de modo que sin esto, con la página
   * deslizada, nada cambiaba junto al botón. Se borra en cuanto se vuelve a escribir.
   */
  protected readonly noGuardado = signal(false);

  protected readonly formulario = this.formBuilder.nonNullable.group({
    // Con required solo, un nombre de espacios pasaba: el servidor lo rechazaría con un 400.
    nombre: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(160)]],
    nit: ['', [Validators.maxLength(30)]],
    direccion: ['', [Validators.maxLength(200)]],
    idCiudad: [''],
    telefonos: [''],
    movil: ['', [Validators.maxLength(30)]],
    correo: ['', [Validators.maxLength(120)]],
    garantia: ['', [Validators.maxLength(2000)]],
    aclaracion: ['', [Validators.maxLength(2000)]],
    // La del informe de calibración (V73): va en lugar de la de arriba, que habla de un mantenimiento.
    aclaracionCalibracion: ['', [Validators.maxLength(2000)]],
    codigoHojaDeVida: ['', [Validators.maxLength(40)]],
    codigoInforme: ['', [Validators.maxLength(40)]],
  });

  /**
   * Lo escrito, como señal: un formulario reactivo no lo es, y un computed sobre getRawValue() no se
   * recalcularía nunca. Llenar el formulario con lo guardado no emite —ver {@link llenar}—, así que eso
   * se cuenta aparte, en {@code llenado}.
   */
  private readonly escrito = toSignal(this.formulario.valueChanges);
  private readonly llenado = signal(0);
  protected readonly valores = computed(() => {
    this.escrito();
    this.llenado();

    return this.formulario.getRawValue();
  });

  /**
   * Si alguien escribió algo desde que se llenó el formulario ({@code dirty}): no compara con lo
   * guardado, de modo que escribir y volver a dejar lo de antes sigue contando como cambio.
   */
  protected readonly cambiosSinGuardar = computed(() => {
    this.valores();

    return this.formulario.dirty;
  });

  /**
   * El membrete que pinta el panel (cambio 6): lo que hay escrito en este momento, sin pasar por el
   * servidor, compuesto como lo imprime la hoja de vida —los valores como quedarían guardados: recortados
   * y sin los vacíos—.
   */
  protected readonly membrete = computed(() => {
    const valores = this.valores();
    const ciudad = this.opcionesDeCiudad().find((opcion) => opcion.id === valores.idCiudad);

    return membreteDeLaHojaDeVida({
      nombre: valores.nombre.trim(),
      logo: this.empresa.data()?.logo,
      direccion: opcional(valores.direccion),
      ciudad: ciudad?.etiqueta,
      telefonos: telefonosDe(valores.telefonos),
      movil: opcional(valores.movil),
      correo: opcional(valores.correo),
    });
  });

  protected readonly hayError = computed(
    () =>
      this.empresa.isError() ||
      this.guardado.isError() ||
      this.subida.isError() ||
      this.retiroDelLogo.isError(),
  );
  protected readonly mensajeDeError = computed(() =>
    traducirError(
      this.empresa.error() ??
        this.guardado.error() ??
        this.subida.error() ??
        this.retiroDelLogo.error(),
    ),
  );

  constructor() {
    // Lo guardado llena el formulario cada vez que llega, salvo si se está escribiendo encima: una
    // recarga en segundo plano no puede borrar lo que alguien tiene a medio corregir.
    effect(() => {
      const datos = this.empresa.data();
      if (datos && !this.formulario.dirty) {
        this.llenar(datos);
      }
    });
    effect(() => {
      if (this.puedeEscribir()) {
        this.formulario.enable();
      } else {
        this.formulario.disable();
      }
    });
    this.dejarSitioAlPieFijo();

    // Lo que se escribe después ya no está guardado, ni es el intento de antes: los dos avisos se van.
    // Lee lo escrito como señal, la misma que la vista del membrete, en vez de suscribirse otra vez.
    effect(() => {
      this.escrito();
      untracked(() => {
        this.guardadoConExito.set(false);
        this.noGuardado.set(false);
      });
    });
  }

  /**
   * Mientras «Guardar cambios» va en un pie fijo, la página deja debajo su alto (QA, 2026-12-18): un
   * relleno al pie del contenido, para que lo último no quede tapado, y el de desplazamiento de la página,
   * para que al tabular el campo enfocado quede entero por encima. Chrome no desliza un elemento que ya
   * toca la ventana, así que un margen en el campo no servía: tiene que ser la página. El alto se mide —72
   * px, y más del doble con el aviso de un fallo— después de cada pintada y al cambiar el ancho, y se
   * quita al salir de la pantalla.
   */
  private dejarSitioAlPieFijo(): void {
    const ventana = this.documento.defaultView;
    const medir = () => this.medirElPie();
    afterEveryRender({ read: medir });
    ventana?.addEventListener('resize', medir);
    inject(DestroyRef).onDestroy(() => {
      ventana?.removeEventListener('resize', medir);
      this.ponerRellenoDelPie('');
    });
  }

  /**
   * Mientras el pie es fijo, lo que recibe el foco se trae a la vista entero (QA, 2026-12-18): Chrome solo
   * desliza un elemento enfocado si no está ya en parte a la vista, y esa comprobación ignora el relleno
   * de desplazamiento, de modo que un área de texto alta asomando por encima del pie quedaba en parte
   * debajo. Con «nearest» no se mueve nada si ya se ve entero, y sí respeta el relleno que deja el pie.
   * Sin pie fijo no hace nada.
   */
  protected alEnfocar(evento: FocusEvent): void {
    if (!this.rellenoDelPie || !(evento.target instanceof HTMLElement)) {
      return;
    }
    evento.target.scrollIntoView?.({ block: 'nearest' });
  }

  private medirElPie(): void {
    const pie = this.anfitrion.nativeElement.querySelector<HTMLElement>('[data-guardar]');
    const fijo = !!pie && getComputedStyle(pie).position === 'fixed';
    const alto = fijo ? Math.ceil(pie.getBoundingClientRect().height) : 0;
    this.ponerRellenoDelPie(alto ? `${alto + 8}px` : '');
  }

  private ponerRellenoDelPie(relleno: string): void {
    if (relleno === this.rellenoDelPie) {
      return;
    }
    this.rellenoDelPie = relleno;
    this.documento.documentElement.style.scrollPaddingBottom = relleno;
    const contenido = this.anfitrion.nativeElement.querySelector<HTMLElement>(':scope > section');
    if (contenido) {
      contenido.style.paddingBottom = relleno;
    }
  }

  protected demasiadosTelefonos(): boolean {
    return telefonosDe(this.formulario.controls.telefonos.value).length > MAXIMO_TELEFONOS;
  }

  /** Cuántos caracteres lleva un texto largo, para su contador: «98 de 2000». */
  protected largo(campo: 'garantia' | 'aclaracion' | 'aclaracionCalibracion'): number {
    return this.valores()[campo].length;
  }

  protected guardar(): void {
    if (!this.cargada()) {
      return;
    }
    if (this.formulario.invalid || this.demasiadosTelefonos()) {
      this.formulario.markAllAsTouched();
      this.noGuardado.set(true);
      this.enfocarElPrimeroMal();

      return;
    }

    const valores = this.formulario.getRawValue();
    this.guardado.mutate(
      {
        nombre: valores.nombre.trim(),
        nit: opcional(valores.nit),
        direccion: opcional(valores.direccion),
        idCiudad: valores.idCiudad || undefined,
        telefonos: telefonosDe(valores.telefonos),
        movil: opcional(valores.movil),
        correo: opcional(valores.correo),
        garantia: opcional(valores.garantia),
        aclaracion: opcional(valores.aclaracion),
        aclaracionCalibracion: opcional(valores.aclaracionCalibracion),
        codigoHojaDeVida: opcional(valores.codigoHojaDeVida),
        codigoInforme: opcional(valores.codigoInforme),
      },
      {
        onSuccess: (guardada) => {
          this.llenar(guardada);
          this.guardadoConExito.set(true);
        },
      },
    );
  }

  /** El foco al primer campo que impide guardar, en el orden del formulario: ahí está su mensaje. */
  private enfocarElPrimeroMal(): void {
    const campos = Object.entries(this.formulario.controls);
    const malo = campos.find(
      ([nombre, control]) =>
        control.invalid || (nombre === 'telefonos' && this.demasiadosTelefonos()),
    );
    this.anfitrion.nativeElement.querySelector<HTMLElement>(`#empresa-${malo?.[0]}`)?.focus();
  }

  /**
   * Quitado el logo, su botón desaparece y el foco caería al principio de la página: va al que lo sube
   * de nuevo, que es el mismo selector de archivos con otro rótulo.
   */
  protected quitarLogo(): void {
    this.retiroDelLogo.mutate(undefined, {
      onSuccess: () =>
        this.anfitrion.nativeElement.querySelector<HTMLElement>('#empresa-archivo')?.focus(),
    });
  }

  protected elegirLogo(evento: Event): void {
    const campo = evento.target as HTMLInputElement;
    const archivo = campo.files?.[0];
    if (archivo) {
      this.subida.mutate(archivo, { onSettled: () => (campo.value = '') });
    }
  }

  /**
   * Sin emitir: el aviso de «guardado» lo borra lo que alguien escribe, no la recarga que sigue a guardar
   * —que rellena el formulario con lo mismo que se acaba de guardar—. Emitiendo, el aviso duraba lo que
   * tardaba esa recarga, y en el navegador no llegaba a verse.
   */
  private llenar(datos: DatosGuardados): void {
    this.formulario.reset(
      {
        nombre: datos.nombre ?? '',
        nit: datos.nit ?? '',
        direccion: datos.direccion ?? '',
        idCiudad: datos.idCiudad ?? '',
        telefonos: (datos.telefonos ?? []).join(', '),
        movil: datos.movil ?? '',
        correo: datos.correo ?? '',
        garantia: datos.garantia ?? '',
        aclaracion: datos.aclaracion ?? '',
        aclaracionCalibracion: datos.aclaracionCalibracion ?? '',
        codigoHojaDeVida: datos.codigoHojaDeVida ?? '',
        codigoInforme: datos.codigoInforme ?? '',
      },
      { emitEvent: false },
    );
    this.llenado.update((veces) => veces + 1);
  }
}

import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { Component, input, output } from '@angular/core';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar } from '../../../../testing/pantalla';
import { EncuadreDeFoto } from '../../../shared/foto/encuadre-de-foto';
import { REDUCIR_FOTO } from '../../../shared/foto/reducir-foto';
import { FotoDelEquipo } from './foto-del-equipo';

const ID = 'e1';
const URL_FOTO = `http://localhost:8081/v1/api/client-equipments/${ID}/photo`;
const FOTO = 'data:image/png;base64,iVBORw0KGgo=';
const REDUCIDA = new Blob(['png reducido'], { type: 'image/png' });

/** Lo que el recorte devuelve en las pruebas: el encuadre real necesita un lienzo, que jsdom no tiene. */
const RECORTE = new Blob(['recorte cuadrado'], { type: 'image/png' });

/** El encuadre, sustituido: dice qué foto le llegó y guarda, cancela o falla a voluntad. */
@Component({
  selector: 'app-encuadre-de-foto',
  template: `
    <div data-encuadre [attr.data-archivo]="archivo().name">
      <button type="button" (click)="listo.emit(recorte)">Guardar encuadre</button>
      <button type="button" (click)="cancelado.emit()">Cancelar encuadre</button>
      <button type="button" (click)="fallo.emit()">Fallar encuadre</button>
    </div>
  `,
})
class EncuadreFalso {
  readonly archivo = input.required<File>();
  readonly listo = output<Blob>();
  readonly cancelado = output<void>();
  readonly fallo = output<void>();
  protected readonly recorte = RECORTE;
}

/**
 * La foto del equipo (V58, 2026-11-08): se pone, se cambia y se quita, en la columna de la ficha de la hoja
 * de vida desde el 2026-12-05. La foto le llega de la hoja de vida; que la hoja se recargue al ponerla lo
 * prueba la ficha.
 */
describe('Foto del equipo', () => {
  let fixture: ComponentFixture<FotoDelEquipo>;
  let http: HttpTestingController;
  let reducidas: Blob[];
  let reducir: (archivo: Blob) => Promise<Blob>;

  function montar(
    foto: string | null = null,
    autoridades: readonly string[] = ['equipment.read', 'equipment.write'],
  ): void {
    reducidas = [];
    reducir = async (archivo) => {
      reducidas.push(archivo);
      return REDUCIDA;
    };
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades }),
        { provide: REDUCIR_FOTO, useValue: (archivo: Blob) => reducir(archivo) },
      ],
    });
    TestBed.overrideComponent(FotoDelEquipo, {
      remove: { imports: [EncuadreDeFoto] },
      add: { imports: [EncuadreFalso] },
    });
    fixture = TestBed.createComponent(FotoDelEquipo);
    fixture.componentRef.setInput('id', ID);
    fixture.componentRef.setInput('foto', foto);
    http = TestBed.inject(HttpTestingController);
  }

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const bloque = () => raiz().querySelector<HTMLElement>('[data-foto]')!;
  const boton = (texto: string) =>
    [...raiz().querySelectorAll('button')].find((b) => b.textContent?.trim() === texto);
  const encuadre = () => raiz().querySelector<HTMLElement>('[data-encuadre]');
  const soltarAqui = () => raiz().querySelector<HTMLElement>('[data-soltar]');

  async function abrir(): Promise<void> {
    fixture.detectChanges();
    await asentar(fixture);
  }

  /** Guarda el encuadre abierto: lo que se sube es su recorte. */
  async function guardarEncuadre(): Promise<void> {
    boton('Guardar encuadre')!.click();
    await asentar(fixture);
  }

  async function elegir(archivo: File): Promise<void> {
    const entrada = raiz().querySelector<HTMLInputElement>('#hv-foto-archivo')!;
    Object.defineProperty(entrada, 'files', { value: [archivo], configurable: true });
    entrada.dispatchEvent(new Event('change'));
    await asentar(fixture);
  }

  /** jsdom no implementa DataTransfer: el evento lleva sus archivos puestos a mano. */
  function evento(
    tipo: string,
    propiedad: 'dataTransfer' | 'clipboardData',
    archivos: File[],
  ): Event {
    const e = new Event(tipo, { bubbles: true, cancelable: true });
    Object.defineProperty(e, propiedad, { value: { files: archivos } });
    return e;
  }

  it('quien solo lee ve la foto, sin botones para cambiarla', async () => {
    montar(FOTO, ['equipment.read']);
    await abrir();

    expect(bloque().querySelector('img')!.getAttribute('src')).toBe(FOTO);
    expect(raiz().querySelector('#hv-foto-archivo')).toBeNull();
    expect(boton('Quitar')).toBeUndefined();
  });

  it('quien solo lee no la cambia soltando una encima: ni siquiera se aclara', async () => {
    montar(null, ['equipment.read']);
    await abrir();

    const encima = evento('dragover', 'dataTransfer', []);
    bloque().dispatchEvent(encima);
    await asentar(fixture);

    expect(encima.defaultPrevented).toBe(false);
    expect(soltarAqui()).toBeNull();
  });

  it('sin foto lo dice y ofrece agregarla, con la cámara en un teléfono', async () => {
    montar();
    await abrir();

    expect(bloque().querySelector('[data-sin-foto]')).not.toBeNull();
    expect(bloque().querySelector('label')!.textContent?.trim()).toBe('Agregar foto');
    const entrada = raiz().querySelector<HTMLInputElement>('#hv-foto-archivo')!;
    expect(entrada.getAttribute('accept')).toBe('image/*');
    expect(entrada.getAttribute('capture')).toBe('environment');
    expect(boton('Quitar')).toBeUndefined();
  });

  it('con foto la muestra y ofrece cambiarla o quitarla', async () => {
    montar(FOTO);
    await abrir();

    expect(bloque().querySelector('img')!.getAttribute('src')).toBe(FOTO);
    expect(bloque().querySelector('label')!.textContent?.trim()).toBe('Cambiar foto');
    expect(boton('Quitar')).toBeDefined();
  });

  it('la foto elegida se encuadra primero, y no se sube nada hasta guardar el encuadre', async () => {
    montar();
    await abrir();

    await elegir(new File(['foto de 4 MB'], 'IMG_0001.jpg', { type: 'image/jpeg' }));

    expect(encuadre()!.dataset['archivo']).toBe('IMG_0001.jpg');
    http.expectNone({ method: 'PATCH', url: URL_FOTO });
    expect(reducidas).toEqual([]);
    expect(raiz().querySelector<HTMLInputElement>('#hv-foto-archivo')!.disabled).toBe(true);
  });

  it('cancelar el encuadre no sube nada y deja la foto como estaba', async () => {
    montar(FOTO);
    await abrir();

    await elegir(new File(['otra'], 'otra.jpg', { type: 'image/jpeg' }));
    boton('Cancelar encuadre')!.click();
    await asentar(fixture);

    expect(encuadre()).toBeNull();
    expect(reducidas).toEqual([]);
    http.expectNone({ method: 'PATCH', url: URL_FOTO });
    expect(bloque().querySelector('img')!.getAttribute('src')).toBe(FOTO);
  });

  it('si el encuadre no puede leer la imagen, lo dice y no sube nada', async () => {
    montar();
    await abrir();

    await elegir(new File(['dañada'], 'foto.jpg', { type: 'image/jpeg' }));
    boton('Fallar encuadre')!.click();
    await asentar(fixture);

    expect(encuadre()).toBeNull();
    expect(bloque().querySelector('[role="alert"]')!.textContent?.trim()).toBe(
      'No se pudo leer la foto. Elija una imagen.',
    );
    http.expectNone({ method: 'PATCH', url: URL_FOTO });
  });

  it('al guardar el encuadre se reduce su recorte y se sube, no la foto original', async () => {
    montar();
    await abrir();
    const original = new File(['foto de 4 MB'], 'IMG_0001.jpg', { type: 'image/jpeg' });

    await elegir(original);
    await guardarEncuadre();

    expect(encuadre()).toBeNull();
    expect(reducidas).toEqual([RECORTE]);
    const subida = http.expectOne({ method: 'PATCH', url: URL_FOTO });
    const enviado = (subida.request.body as FormData).get('archivo') as File;
    expect(enviado.size).toBe(REDUCIDA.size);
    expect(enviado.type).toBe('image/png');
    expect(enviado.name).toBe('foto.png');
    subida.flush({ imagen: FOTO, actualizada: '2026-11-08T10:00:00' });
    await asentar(fixture);
  });

  it('quitarla la borra', async () => {
    montar(FOTO);
    await abrir();

    boton('Quitar')!.click();
    await asentar(fixture);
    http
      .expectOne({ method: 'DELETE', url: URL_FOTO })
      .flush(null, { status: 204, statusText: 'No Content' });
    await asentar(fixture);
  });

  it('si la imagen no se puede leer lo dice y no sube nada', async () => {
    montar();
    await abrir();
    reducir = async () => {
      throw new Error('no es una imagen');
    };

    await elegir(new File(['dañada'], 'foto.jpg', { type: 'image/jpeg' }));
    await guardarEncuadre();

    expect(bloque().querySelector('[role="alert"]')!.textContent?.trim()).toBe(
      'No se pudo leer la foto. Elija una imagen.',
    );
    http.expectNone({ method: 'PATCH', url: URL_FOTO });
  });

  it('lo que no es una imagen ni se intenta reducir: lo dice y no sube nada', async () => {
    montar();
    await abrir();

    await elegir(new File(['texto'], 'notas.txt', { type: 'text/plain' }));

    expect(reducidas).toEqual([]);
    expect(bloque().querySelector('[role="alert"]')!.textContent?.trim()).toBe(
      'Eso no es una imagen. Elija una foto.',
    );
    http.expectNone({ method: 'PATCH', url: URL_FOTO });
  });

  it('con una foto arrastrada encima el bloque se aclara y pide soltarla; al soltarla, se encuadra', async () => {
    montar();
    await abrir();
    const foto = new File(['foto'], 'arrastrada.jpg', { type: 'image/jpeg' });

    const encima = evento('dragover', 'dataTransfer', [foto]);
    bloque().dispatchEvent(encima);
    await asentar(fixture);
    expect(encima.defaultPrevented).toBe(true);
    expect(soltarAqui()!.textContent).toContain('Suelte la foto aquí');
    expect(bloque().querySelector('[data-sin-foto]')).toBeNull();

    const suelta = evento('drop', 'dataTransfer', [foto]);
    bloque().dispatchEvent(suelta);
    await asentar(fixture);

    expect(suelta.defaultPrevented).toBe(true);
    expect(soltarAqui()).toBeNull();
    expect(encuadre()!.dataset['archivo']).toBe('arrastrada.jpg');
    await guardarEncuadre();
    expect(reducidas).toEqual([RECORTE]);
    http.expectOne({ method: 'PATCH', url: URL_FOTO }).flush({ imagen: FOTO });
    await asentar(fixture);
  });

  it('sacar la foto del bloque sin soltarla quita el aviso; pasar sobre lo de dentro, no', async () => {
    montar();
    await abrir();
    bloque().dispatchEvent(evento('dragover', 'dataTransfer', []));
    await asentar(fixture);

    const haciaDentro = evento('dragleave', 'dataTransfer', []);
    Object.defineProperty(haciaDentro, 'relatedTarget', { value: soltarAqui() });
    bloque().dispatchEvent(haciaDentro);
    await asentar(fixture);
    expect(soltarAqui()).not.toBeNull();

    const haciaFuera = evento('dragleave', 'dataTransfer', []);
    Object.defineProperty(haciaFuera, 'relatedTarget', { value: document.body });
    bloque().dispatchEvent(haciaFuera);
    await asentar(fixture);
    expect(soltarAqui()).toBeNull();
  });

  it('Ctrl+V con una imagen en el portapapeles la pone como foto', async () => {
    montar();
    await abrir();
    const captura = new File(['captura'], 'image.png', { type: 'image/png' });

    const pegado = evento('paste', 'clipboardData', [captura]);
    window.dispatchEvent(pegado);
    await asentar(fixture);

    expect(pegado.defaultPrevented).toBe(true);
    expect(encuadre()!.dataset['archivo']).toBe('image.png');
    await guardarEncuadre();
    expect(reducidas).toEqual([RECORTE]);
    http.expectOne({ method: 'PATCH', url: URL_FOTO }).flush({ imagen: FOTO });
    await asentar(fixture);
  });

  it('un pegado sin imagen no se toca: sigue su camino', async () => {
    montar();
    await abrir();

    const pegado = evento('paste', 'clipboardData', []);
    window.dispatchEvent(pegado);
    await asentar(fixture);

    expect(pegado.defaultPrevented).toBe(false);
    expect(reducidas).toEqual([]);
  });

  it('con el encuadre abierto, pegar otra imagen no lo reemplaza', async () => {
    montar();
    await abrir();
    await elegir(new File(['primera'], 'primera.jpg', { type: 'image/jpeg' }));

    window.dispatchEvent(
      evento('paste', 'clipboardData', [new File(['otra'], 'otra.png', { type: 'image/png' })]),
    );
    await asentar(fixture);

    expect(encuadre()!.dataset['archivo']).toBe('primera.jpg');
  });

  it('mientras se encuadra una foto, soltar otra no la sustituye; mientras sube, no se elige otra', async () => {
    montar();
    await abrir();
    await elegir(new File(['una'], 'primera.jpg', { type: 'image/jpeg' }));
    bloque().dispatchEvent(
      evento('drop', 'dataTransfer', [new File(['otra'], 'segunda.jpg', { type: 'image/jpeg' })]),
    );
    await asentar(fixture);
    expect(encuadre()!.dataset['archivo']).toBe('primera.jpg');

    await guardarEncuadre();
    const subida = http.expectOne({ method: 'PATCH', url: URL_FOTO });
    expect(bloque().querySelector<HTMLInputElement>('input[type="file"]')!.disabled).toBe(true);
    subida.flush({ imagen: FOTO });
    await asentar(fixture);
  });

  it('sin equipment.write, soltar una foto no hace nada', async () => {
    montar(undefined, ['equipment.read']);
    await abrir();
    const suelta = evento('drop', 'dataTransfer', [
      new File(['foto'], 'arrastrada.jpg', { type: 'image/jpeg' }),
    ]);
    bloque().dispatchEvent(suelta);
    await asentar(fixture);

    expect(suelta.defaultPrevented).toBe(false);
    expect(encuadre()).toBeNull();
  });

  it('quitar la foto borra el aviso de un archivo que no era imagen', async () => {
    montar(FOTO);
    await abrir();
    await elegir(new File(['texto'], 'notas.txt', { type: 'text/plain' }));
    expect(bloque().querySelector('[role="alert"]')).not.toBeNull();

    [...bloque().querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.trim() === 'Quitar')!
      .click();
    await asentar(fixture);

    expect(bloque().querySelector('[role="alert"]')).toBeNull();
    http.expectOne({ method: 'DELETE', url: URL_FOTO }).flush(null);
    await asentar(fixture);
  });

  it('pegar un archivo que no es una imagen tampoco se toca, ni avisa de nada', async () => {
    montar();
    await abrir();

    const pegado = evento('paste', 'clipboardData', [
      new File(['notas'], 'notas.txt', { type: 'text/plain' }),
    ]);
    window.dispatchEvent(pegado);
    await asentar(fixture);

    expect(pegado.defaultPrevented).toBe(false);
    expect(bloque().querySelector('[role="alert"]')).toBeNull();
  });

  it('quien solo lee no pone una foto pegándola', async () => {
    montar(null, ['equipment.read']);
    await abrir();

    window.dispatchEvent(
      evento('paste', 'clipboardData', [new File(['x'], 'a.png', { type: 'image/png' })]),
    );
    await asentar(fixture);

    expect(reducidas).toEqual([]);
    http.expectNone({ method: 'PATCH', url: URL_FOTO });
  });

  it('si el servidor la rechaza, lo avisa', async () => {
    montar();
    await abrir();

    await elegir(new File(['x'], 'foto.png', { type: 'image/png' }));
    await guardarEncuadre();
    http
      .expectOne({ method: 'PATCH', url: URL_FOTO })
      .flush({ code: 'ERR_EQUIPMENT_007' }, { status: 400, statusText: 'Bad Request' });
    await asentar(fixture);

    expect(bloque().querySelector('[role="alert"]')).not.toBeNull();
  });
});

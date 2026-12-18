import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { asentar, responderA } from '../../../../testing/pantalla';
import { instalarAlmacenamiento } from '../../../../testing/almacenamiento';
import {
  botonDe,
  esperarPieAlFondo,
  esperarPieDeTinta,
  pieDeTinta,
} from '../../../../testing/pie-de-ventana';
import {
  ID_MMHG,
  ID_PRESION,
  ID_TIPO,
  MAGNITUDES,
  TIPOS,
  UNIDADES,
  URL_MAGNITUDES,
  URL_PROTOCOLOS,
  URL_PROTOCOLOS_DE_TIPO,
  URL_TIPOS,
  URL_UNIDADES_DE,
} from '../../../../testing/catalogo';
import {
  BASCULA,
  SIN_DECLARAR,
  urlPlantillaDelTipo,
} from '../../../../testing/plantilla-de-calibracion';
import { EditarTipo } from './editar-tipo';

const URL = `${URL_TIPOS}/${ID_TIPO}`;

@Component({ selector: 'app-catalogo-falso', template: '' })
class CatalogoFalso {}

describe('Edicion de un tipo de equipo', () => {
  let fixture: ComponentFixture<EditarTipo>;
  let http: HttpTestingController;

  let desinstalarAlmacenamiento: () => void;

  beforeEach(() => {
    desinstalarAlmacenamiento = instalarAlmacenamiento();
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        provideRouter([{ path: 'catalogo', component: CatalogoFalso }]),
      ],
    });
    fixture = TestBed.createComponent(EditarTipo);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('id', ID_TIPO);
  });

  const raiz = () => fixture.nativeElement as HTMLElement;

  /** Si abrir pidió la calibración del tipo: abrir la responde, y un expectNone de después ya no la vería. */
  let pidioLaCalibracion = false;

  async function abrir(tipo: object = TIPOS[0], calibracion: object = SIN_DECLARAR): Promise<void> {
    fixture.detectChanges();
    await responderA(fixture, http, URL, tipo);
    // Y la lista de tipos, de la que salen las sugerencias de tecnología.
    await responderA(fixture, http, URL_TIPOS, TIPOS);
    // Desde el 2026-10-10: los protocolos que el tipo tiene, y el catalogo para agregar otros.
    await responderA(fixture, http, URL_PROTOCOLOS_DE_TIPO(ID_TIPO), []);
    await responderA(fixture, http, URL_PROTOCOLOS, []);
    // Desde V75 (2026-12-14): con qué calibración se calibra, solo si el tipo está vigente.
    await asentar(fixture);
    const pedidas = http.match(urlPlantillaDelTipo(ID_TIPO));

    pidioLaCalibracion = pedidas.length > 0;
    pedidas.forEach((p) => p.flush(calibracion));
    await asentar(fixture);
  }

  it('llega con la ficha tecnica ya puesta', async () => {
    await abrir();

    expect(raiz().querySelector<HTMLInputElement>('#nombre')!.value).toBe('Tensiómetro');
    expect(raiz().querySelector<HTMLTextAreaElement>('#definicionTecnica')!.value).toBe(
      'Mide presión arterial',
    );
  });

  it('la verificación va plegada, con su resumen, y no pide el catálogo de magnitudes hasta abrirla (2026-12-06)', async () => {
    await abrir();

    const seccion = raiz().querySelector<HTMLButtonElement>('[data-seccion="verificacion"]')!;
    expect(seccion.getAttribute('aria-expanded')).toBe('false');
    expect(seccion.textContent).toMatch(/1 magnitud(?!es)/);
    expect(raiz().querySelector('#magnitud-1')).toBeNull();
    http.expectNone(URL_MAGNITUDES);
  });

  function pulsar(etiqueta: string): void {
    [...raiz().querySelectorAll('button')].find((b) => b.textContent?.trim() === etiqueta)!.click();
    fixture.detectChanges();
  }

  /** Abre el bloque de verificación y responde al catálogo de magnitudes y unidades que pide. */
  async function abrirVerificacion(): Promise<void> {
    raiz().querySelector<HTMLButtonElement>('[data-seccion="verificacion"]')!.click();
    fixture.detectChanges();
    // El bloque se crea en este ciclo y su efecto -el que lo abre con lo ya guardado- corre en el
    // siguiente: sin dejar pasar un tic, se leeria el desplegable antes de que nadie lo rellene.
    await asentar(fixture);
    await responderA(fixture, http, URL_MAGNITUDES, MAGNITUDES);
    for (const magnitud of Object.keys(UNIDADES)) {
      for (const peticion of http.match(URL_UNIDADES_DE(magnitud))) {
        peticion.flush(UNIDADES[magnitud]);
      }
    }
    await asentar(fixture);
  }

  /** Guarda y responde a lo que sale detrás del PATCH del tipo; devuelve el cuerpo de las verificaciones. */
  async function guardar(): Promise<{ verificaciones: { tolerancia?: number }[] }> {
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await asentar(fixture);
    http.expectOne({ method: 'PATCH', url: URL }).flush(TIPOS[0]);
    await asentar(fixture);

    // La verificación usa su ruta propia: el PATCH general no admite el campo, y el cambio se perderia
    // en silencio.
    const cambio = http.expectOne({ method: 'PATCH', url: `${URL}/verifications` });
    const cuerpo = cambio.request.body;
    cambio.flush({ id: ID_TIPO });
    await asentar(fixture);
    http.expectOne({ method: 'PATCH', url: URL_PROTOCOLOS_DE_TIPO(ID_TIPO) }).flush([]);
    for (let ronda = 0; ronda < 2; ronda += 1) {
      await asentar(fixture);
      http.match(() => true).forEach((p) => p.flush([]));
    }
    await asentar(fixture);

    return cuerpo;
  }

  function escribirEn(selector: string, valor: string): void {
    const control = raiz().querySelector<HTMLInputElement>(selector)!;
    control.value = valor;
    control.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  /** Añade un segundo punto con el mismo valor que el primero: desde el 2026-12-14 es otro punto. */
  function repetirElPunto(): void {
    escribirEn('#cuantos-1', '2');
    escribirEn('#valor-1-1', '100');
  }

  it('la verificación abre con lo guardado y se manda con «Guardar cambios», por su ruta propia', async () => {
    await abrir();
    await abrirVerificacion();

    // Llega con lo que el tipo ya tiene puesto: reconfigurar no empieza de cero.
    expect(raiz().querySelector<HTMLSelectElement>('#magnitud-1')!.value).toBe(ID_PRESION);
    expect(raiz().querySelector<HTMLSelectElement>('#unidad-1')!.value).toBe(ID_MMHG);
    expect(raiz().querySelector<HTMLSelectElement>('#modalidad-1')!.value).toBe('PATRON_CONSTANTE');
    expect(raiz().querySelector<HTMLInputElement>('#valor-1-0')!.value).toBe('100');
    // Sin «Lecturas por punto» desde el 2026-12-14: en cada punto se toma una.
    expect(raiz().querySelector('#cantidad-1')).toBeNull();

    repetirElPunto();

    expect(await guardar()).toEqual({
      verificaciones: [
        {
          magnitudId: ID_PRESION,
          unidadId: ID_MMHG,
          modalidad: 'PATRON_CONSTANTE',
          puntos: [{ valor: 100 }, { valor: 100 }],
        },
      ],
    });
    expect(TestBed.inject(Router).url).toBe('/catalogo');
  });

  it('la tolerancia sobrevive a reconfigurar otra cosa', async () => {
    // 2026-10-14. Si el bloque no la recogiera de lo guardado, cambiar los puntos la borraria sin
    // que nadie lo pidiera.
    await abrir({
      ...TIPOS[0],
      verificaciones: [{ ...TIPOS[0].verificaciones[0], tolerancia: 0.5 }],
    });
    await abrirVerificacion();
    repetirElPunto();

    expect((await guardar()).verificaciones[0].tolerancia).toBe(0.5);
  });

  it('los puntos abren y se reenvían en el orden del servidor, no por valor (2026-12-14)', async () => {
    // El orden es el que declara el catalogo: el reporte recorre 80, 40, 80 y 140 en ese orden.
    await abrir({
      ...TIPOS[0],
      verificaciones: [
        {
          ...TIPOS[0].verificaciones[0],
          puntos: [
            { id: 'p1', valor: 80 },
            { id: 'p2', valor: 40 },
            { id: 'p3', valor: 80 },
            { id: 'p4', valor: 140 },
          ],
        },
      ],
    });
    await abrirVerificacion();

    const escritos = [0, 1, 2, 3].map(
      (i) => raiz().querySelector<HTMLInputElement>(`#valor-1-${i}`)!.value,
    );
    expect(escritos).toEqual(['80', '40', '80', '140']);

    // Abrir el bloque basta para que se reenvíe: sin tocar nada, tiene que volver como llegó.
    const cuerpo = (await guardar()) as { verificaciones: { puntos?: { valor: number }[] }[] };

    expect(cuerpo.verificaciones[0].puntos).toEqual([
      { valor: 80 },
      { valor: 40 },
      { valor: 80 },
      { valor: 140 },
    ]);
  });

  it('una verificación a medias no se guarda: falta el valor de un punto', async () => {
    await abrir();
    await abrirVerificacion();
    escribirEn('#cuantos-1', '2');

    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await asentar(fixture);

    http.expectNone({ method: 'PATCH', url: URL });
    http.expectNone({ method: 'PATCH', url: `${URL}/verifications` });
  });

  it('un tipo retirado no ofrece elegir los patrones de su verificación', async () => {
    await abrir({ ...TIPOS[0], estadoActivo: false });
    await abrirVerificacion();

    expect(raiz().querySelector('[data-patrones]')).toBeNull();
  });

  it('en una ventana, guardar avisa a quien la abrió en vez de navegar', async () => {
    fixture.componentRef.setInput('enVentana', true);
    let terminado = 0;
    fixture.componentInstance.terminado.subscribe(() => (terminado += 1));
    await abrir();

    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await asentar(fixture);
    http.expectOne({ method: 'PATCH', url: URL }).flush(TIPOS[0]);
    for (let ronda = 0; ronda < 3; ronda += 1) {
      await asentar(fixture);
      http.match(() => true).forEach((p) => p.flush([]));
    }
    await asentar(fixture);

    expect(terminado).toBe(1);
    expect(TestBed.inject(Router).url).not.toBe('/catalogo');
  });

  it('en una ventana el pie es de tinta: «Cancelar» claro y «Guardar cambios» con el disquete (2026-12-17)', async () => {
    fixture.componentRef.setInput('enVentana', true);
    await abrir();

    esperarPieDeTinta(raiz(), {
      principal: 'Guardar cambios',
      claros: ['Cancelar'],
      disquete: true,
      iconos: {
        Cancelar: 'x',
        'Guardar cambios': 'disquete',
      },
    });
    esperarPieAlFondo(pieDeTinta(raiz(), 'Guardar cambios'), raiz());
  });

  it('en la página el pie es el de siempre, y «Guardar» lleva también el disquete (D17)', async () => {
    await abrir();

    expect(raiz().querySelector('.pie-de-ventana')).toBeNull();
    expect(botonDe(raiz(), 'Guardar cambios').classList).toContain('boton-primario');
    // Con el disquete delante: un botón con icono en la página es flex, o el SVG, que el preflight
    // pone en bloque, sale en su propia línea encima del texto (revisión, 2026-12-18).
    expect(botonDe(raiz(), 'Guardar cambios').className.split(' ')).toEqual(
      expect.arrayContaining(['flex', 'items-center', 'gap-1']),
    );
    expect(
      botonDe(raiz(), 'Guardar cambios').querySelector('[data-icono="disquete"]'),
    ).not.toBeNull();
  });

  it('ofrece los patrones del tipo desde su verificación', async () => {
    await abrir();
    await abrirVerificacion();

    expect(raiz().querySelector('[data-patrones]')!.getAttribute('href')).toBe(
      `/catalogo/tipos/${ID_TIPO}/patrones`,
    );
  });

  describe('la fila «4 · Calibración» (V75, maqueta «Cal-A-Tipo», 2026-12-14)', () => {
    const fila = () => raiz().querySelector<HTMLElement>('[data-fila-calibracion]');
    const numeros = () =>
      [...raiz().querySelectorAll('.bg-ink.text-white')].map((n) => n.textContent!.trim());

    it('va entre Verificación y «Uso y limpieza», que pasa a ser la 5', async () => {
      await abrir();

      expect(numeros()).toEqual(['1', '2', '3', '4', '5']);
      expect(fila()!.textContent).toContain('Calibración');
      const despues = raiz().querySelector('[data-seccion="ficha"]')!;
      expect(despues.textContent).toContain('5');
      expect(
        fila()!.compareDocumentPosition(despues) & Node.DOCUMENT_POSITION_FOLLOWING,
      ).toBeTruthy();
    });

    it('dice con qué calibración se calibra, enlazada a su página, y su familia', async () => {
      await abrir(TIPOS[0], BASCULA);

      expect(fila()!.textContent).toContain('Se calibra con');
      expect(fila()!.querySelector('[data-calibracion]')!.getAttribute('href')).toBe(
        `/catalogo/calibraciones/${BASCULA.id}`,
      );
      expect(fila()!.querySelector('[data-calibracion]')!.textContent).toContain(BASCULA.nombre);
      expect(fila()!.querySelector('[data-familia-del-tipo]')!.textContent!.trim()).toBe(
        'Balanzas, básculas y grameras',
      );
    });

    it('uno que no se calibra lo dice y lleva a Calibraciones', async () => {
      await abrir();

      expect(fila()!.querySelector('[data-sin-calibracion]')!.textContent).toBe(
        'No se calibra en el sistema',
      );
      expect(fila()!.querySelector('[data-ir-a-calibraciones]')!.getAttribute('href')).toBe(
        '/catalogo/calibraciones',
      );
    });

    it('no se pliega: no es un botón ni tiene panel', async () => {
      await abrir(TIPOS[0], BASCULA);

      expect(fila()!.querySelector('button')).toBeNull();
      expect(fila()!.querySelector('[aria-expanded]')).toBeNull();
    });

    it('ya no hay botón de calibración dentro de Verificación', async () => {
      await abrir(TIPOS[0], BASCULA);
      await abrirVerificacion();

      expect(raiz().querySelector('#seccionVerificacion [data-calibracion]')).toBeNull();
    });

    it('un tipo retirado no la pide ni la pinta, y «Uso y limpieza» sigue a Verificación con el 4', async () => {
      await abrir({ ...TIPOS[0], estadoActivo: false });

      expect(fila()).toBeNull();
      expect(numeros()).toEqual(['1', '2', '3', '4']);
      expect(pidioLaCalibracion).toBe(false);
      http.expectNone(urlPlantillaDelTipo(ID_TIPO));
    });
  });

  describe('retirar pregunta antes, en el pie (2026-12-06)', () => {
    // Se pidio tras retirar uno por accidente (2026-11-20): ninguna pantalla devuelve un tipo retirado.
    it('«Retirar» no retira: la pregunta sustituye al pie, y «No, volver» lo deja como estaba', async () => {
      await abrir();
      pulsar('Retirar');
      await asentar(fixture);

      http.expectNone({ method: 'DELETE', url: URL });
      expect(raiz().querySelector('[data-confirmar-retiro]')!.textContent).toContain(
        '¿Retirar el tipo «Tensiómetro»?',
      );
      expect(raiz().querySelector('[data-botones]')).toBeNull();

      pulsar('No, volver');
      expect(raiz().querySelector('[data-confirmar-retiro]')).toBeNull();
      expect(raiz().querySelector('[data-botones]')).not.toBeNull();
    });

    it('en una ventana la pregunta sustituye al pie de tinta, con un solo rojo, y «No, volver» devuelve el pie de tinta (QA, 2026-12-18)', async () => {
      fixture.componentRef.setInput('enVentana', true);
      await abrir();
      // En la ventana, «Retirar» lo pone la lista junto a la equis y llama a esto.
      fixture.componentInstance.pedirRetiro();
      fixture.detectChanges();

      const franja = raiz().querySelector<HTMLElement>('[data-confirmar-retiro]')!;
      expect(franja.classList).toContain('bg-accent-100');
      // Como el pie, fuera de lo que se desplaza: siempre a la vista (desde 841f431c).
      expect(franja.closest('.overflow-y-auto')).toBeNull();
      expect(raiz().querySelector('.overflow-y-auto')).not.toBeNull();
      expect(raiz().querySelector('.pie-de-ventana')).toBeNull();
      expect(franja.querySelectorAll('.boton-primario, .boton-fuerte')).toHaveLength(1);

      pulsar('No, volver');

      expect(raiz().querySelector('[data-confirmar-retiro]')).toBeNull();
      esperarPieDeTinta(raiz(), {
        principal: 'Guardar cambios',
        claros: ['Cancelar'],
        disquete: true,
        iconos: { Cancelar: 'x', 'Guardar cambios': 'disquete' },
      });
    });

    it('si retirarlo falla, la pregunta se cierra', async () => {
      await abrir();
      pulsar('Retirar');
      pulsar('Sí, retirar');
      await asentar(fixture);

      http
        .expectOne({ method: 'DELETE', url: URL })
        .flush({ code: 'ERR_EQUIPMENT_001' }, { status: 409, statusText: 'Conflict' });
      await asentar(fixture);

      expect(raiz().querySelector('[data-confirmar-retiro]')).toBeNull();
    });

    it('«Sí, retirar» lo retira y vuelve a la lista', async () => {
      await abrir();
      pulsar('Retirar');
      pulsar('Sí, retirar');
      await asentar(fixture);

      http.expectOne({ method: 'DELETE', url: URL }).flush(null);
      for (let ronda = 0; ronda < 2; ronda += 1) {
        await asentar(fixture);
        http.match(() => true).forEach((p) => p.flush([]));
      }
      await asentar(fixture);

      expect(TestBed.inject(Router).url).toBe('/catalogo');
    });
  });

  it('el protocolo llega abierto, se contrae, y contraído dice cuántos protocolos tiene (2026-12-06)', async () => {
    await abrir();
    const seccion = raiz().querySelector<HTMLButtonElement>('[data-seccion="protocolo"]')!;
    const contenido = raiz().querySelector<HTMLElement>('#seccionProtocolo')!;

    expect(seccion.getAttribute('aria-expanded')).toBe('true');
    expect(contenido.hidden).toBe(false);

    seccion.click();
    fixture.detectChanges();

    expect(seccion.getAttribute('aria-expanded')).toBe('false');
    expect(contenido.hidden).toBe(true);
    // Oculto y no quitado: la lista sigue montada, y con ella lo que se guardará.
    expect(contenido.querySelector('app-protocolos-del-tipo')).not.toBeNull();
    expect(seccion.textContent).toContain('Sin protocolo');
  });

  it('manda un PATCH con los campos que el contrato admite', async () => {
    await abrir();
    const campo = raiz().querySelector<HTMLInputElement>('#nombre')!;
    campo.value = 'Tensiómetro digital';
    campo.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    raiz().querySelector('form')!.dispatchEvent(new Event('submit'));
    await asentar(fixture);

    const cambio = http.expectOne({ method: 'PATCH', url: URL });

    expect(cambio.request.body).toEqual({
      nombre: 'Tensiómetro digital',
      tecnologiaPredominante: 'Electrónica',
      definicionTecnica: 'Mide presión arterial',
      recomendacionesCuidado: 'No golpear',
      // Viajan siempre, vacios incluidos: para el backend un blanco es «vaciar», y es la unica forma
      // de quitar un uso que ya no aplica.
      uso: '',
      limpiezaCotidiana: '',
    });
    expect(cambio.request.body).not.toHaveProperty('verificaciones');
    expect(cambio.request.body).not.toHaveProperty('voltaje');
    cambio.flush(TIPOS[0]);
    await asentar(fixture);

    // Y despues, con el mismo boton, los protocolos: se mandan aunque nadie los tocara, porque
    // reordenar sin cambiar nada mas tambien es una edicion. Aqui el tipo no tiene ninguno.
    const protocolos = http.expectOne({ method: 'PATCH', url: URL_PROTOCOLOS_DE_TIPO(ID_TIPO) });
    expect(protocolos.request.body).toEqual({ protocolos: [] });
    protocolos.flush([]);

    // Dos rondas: cada escritura invalida el catalogo y su recarga sale un tic despues.
    for (let ronda = 0; ronda < 2; ronda += 1) {
      await asentar(fixture);
      http.match(() => true).forEach((p) => p.flush([]));
    }
    await asentar(fixture);

    expect(TestBed.inject(Router).url).toBe('/catalogo');
  });

  afterEach(() => {
    // En finally a proposito: si verify() lanza por una peticion abierta, sin esto el doble de
    // localStorage se queda instalado y el fichero SIGUIENTE hereda lo que este guardo. Es la variante
    // con contaminacion del fallo que este proyecto ya pago -- un fallo en afterEach se lee como
    // ochenta y seis -- y asi el rojo se queda donde ocurrio.
    try {
      http.verify();
    } finally {
      desinstalarAlmacenamiento();
    }
  });
});

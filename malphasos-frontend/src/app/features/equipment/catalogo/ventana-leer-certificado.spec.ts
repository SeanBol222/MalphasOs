import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { asentar, responderA } from '../../../../testing/pantalla';
import {
  botonDe,
  esperarIconos,
  esperarPieAlFondo,
  esperarPieDeTinta,
} from '../../../../testing/pie-de-ventana';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { ID_CELSIUS, URL_MAGNITUDES, URL_UNIDADES_DE } from '../../../../testing/catalogo';
import { ID_HR, responderALasUnidades } from '../../../../testing/plantilla-de-calibracion';
import {
  DIBUJAR_PDF,
  DibujarPdf,
  VER_PDF_EN_EL_NAVEGADOR,
} from '../../../shared/visor-pdf/visor-pdf';
import { LecturaDeCertificado, Patron, PropuestaDeCertificado } from '../../../core/api/tipos';
import { VentanaLeerCertificado } from './ventana-leer-certificado';

const API = 'http://localhost:8081/v1/api/reference-standards';
const URL_LEER = `${API}/p1/certificate-readings?leer=true`;
const URL_SUBIR = `${API}/p1/certificate-readings?leer=false`;
const URL_CONFIRMAR = `${API}/p1/certificates`;

/** Todo inventado: ningún laboratorio, cliente ni certificado de verdad. */
const PATRON: Patron = {
  id: 'p1',
  nombre: 'Termohigrómetro de ejemplo',
  serie: 'TH-0000',
  certificado: 'LE-2025-0398',
  empresaCalibradora: 'Laboratorio de ejemplo',
  fechaCalibracion: '2025-11-12',
  vencimientoCertificado: '2026-11-12',
  rango: '10 °C a 50 °C · 20 %HR a 90 %HR',
  resolucion: '0,1 °C · 0,1 %HR',
  incertidumbres: [],
  estadoActivo: true,
  certificadoPdf: {
    huella: 'f'.repeat(64),
    nombre: 'LE-2025-0398.pdf',
    paginas: 3,
    tamanoBytes: 421888,
    subido: '2025-11-14T15:00:00Z',
    subidoPor: 'Ana Admin',
  },
  certificadosAnteriores: [],
};

const PROPUESTA: PropuestaDeCertificado = {
  serie: { valor: 'TH-0000', pagina: 1, coincide: true },
  certificado: { valor: 'LE-2026-0412', pagina: 1, dudoso: false },
  empresaCalibradora: { valor: 'Laboratorio de ejemplo S.A.S.', pagina: 1, dudoso: false },
  fechaCalibracion: { valor: '2026-11-12', pagina: 1, dudoso: false },
  rango: { valor: '10 °C a 50 °C · 20 %HR a 90 %HR', pagina: 1, dudoso: false },
  resolucion: { valor: '0,1 °C · 0,1 %HR', pagina: 1, dudoso: true },
  incertidumbres: [
    {
      idUnidad: ID_CELSIUS,
      unidadLeida: '°C',
      incertidumbre: 0.3,
      factorCobertura: 2,
      pagina: 2,
      punto: '40 °C',
      puntosLeidos: 5,
      dudoso: false,
      nota: null,
    },
    {
      idUnidad: ID_HR,
      unidadLeida: '%HR',
      incertidumbre: 1.8,
      factorCobertura: 2,
      pagina: 2,
      punto: '80 %HR',
      puntosLeidos: 4,
      dudoso: false,
      nota: null,
    },
  ],
};

const lectura = (cambios: Partial<LecturaDeCertificado> = {}): LecturaDeCertificado => ({
  id: 'lec1',
  estado: 'PROPUESTA',
  motivo: null,
  archivo: {
    huella: 'a'.repeat(64),
    nombre: 'certificado-TH-0000-2026.pdf',
    paginas: 3,
    tamanoBytes: 448512,
  },
  propuesta: PROPUESTA,
  ...cambios,
});

const pdf = (nombre = 'certificado-TH-0000-2026.pdf', tamano = 448512) => {
  const archivo = new File(['%PDF-1.7 de prueba'], nombre, { type: 'application/pdf' });
  Object.defineProperty(archivo, 'size', { value: tamano });

  return archivo;
};

const CREADO = { status: 201, statusText: 'Created' };

describe('La ventana «Leer el certificado» de un patrón', () => {
  let fixture: ComponentFixture<VentanaLeerCertificado>;
  let http: HttpTestingController;
  let cerrada: number;
  let guardados: Patron[];
  let pdfsVistos: number;
  let inciertos: number;
  let creadas: string[];
  let liberadas: string[];
  let blobs: Blob[];
  /** Las hojas que se trajeron a la vista, y con qué se dibujó: pdf.js no corre en el entorno de pruebas. */
  let llevadas: string[];
  let dibujadas: string[];
  const dibujar: DibujarPdf = async (direccion, contenedor) => {
    dibujadas.push(direccion);
    for (const numero of [1, 2, 3]) {
      const hoja = document.createElement('canvas');
      hoja.dataset['hoja'] = String(numero);
      hoja.scrollIntoView = () => llevadas.push(hoja.dataset['hoja']!);
      contenedor.append(hoja);
    }

    return 3;
  };
  const { createObjectURL, revokeObjectURL } = URL;

  beforeEach(() => {
    creadas = [];
    liberadas = [];
    blobs = [];
    llevadas = [];
    dibujadas = [];
    URL.createObjectURL = (blob: Blob | MediaSource) => {
      blobs.push(blob as Blob);
      const direccion = `blob:prueba/${creadas.length + 1}`;
      creadas.push(direccion);

      return direccion;
    };
    URL.revokeObjectURL = (direccion: string) => liberadas.push(direccion);
  });

  afterEach(() => {
    try {
      http?.verify();
    } finally {
      URL.createObjectURL = createObjectURL;
      URL.revokeObjectURL = revokeObjectURL;
    }
  });

  async function abrir(lecturaDisponible = true, patron: Patron = PATRON) {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        // Un ordenador: el visor del navegador estaría disponible, y aun así el certificado se dibuja.
        { provide: VER_PDF_EN_EL_NAVEGADOR, useValue: true },
        { provide: DIBUJAR_PDF, useValue: dibujar },
      ],
    });
    fixture = TestBed.createComponent(VentanaLeerCertificado);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('patron', patron);
    fixture.componentRef.setInput('lecturaDisponible', lecturaDisponible);
    cerrada = 0;
    guardados = [];
    pdfsVistos = 0;
    inciertos = 0;
    fixture.componentInstance.incierto.subscribe(() => (inciertos += 1));
    fixture.componentInstance.cerrar.subscribe(() => (cerrada += 1));
    fixture.componentInstance.guardado.subscribe((patron) => guardados.push(patron));
    fixture.componentInstance.verPdf.subscribe(() => (pdfsVistos += 1));
    await asentar(fixture);
  }

  const raiz = () => fixture.nativeElement as HTMLElement;
  const dialogo = () => raiz().querySelector<HTMLElement>('[role="dialog"]')!;
  const texto = (el: Element | null | undefined) => el?.textContent?.replace(/\s+/g, ' ').trim();
  const campo = (clave: string) => raiz().querySelector<HTMLInputElement>(`#certificado-${clave}`)!;
  const nota = (clave: string) => texto(raiz().querySelector(`#certificado-${clave}-nota`));
  const estado = () => texto(raiz().querySelector('[data-faltan]'));
  const guardar = () => raiz().querySelector<HTMLButtonElement>('[data-guardar]')!;

  async function pulsar(textoDelBoton: string): Promise<void> {
    botonDe(dialogo(), textoDelBoton).click();
    await asentar(fixture);
  }

  async function escribir(id: string, valor: string): Promise<void> {
    const entrada = raiz().querySelector<HTMLInputElement | HTMLSelectElement>(`#${id}`)!;
    entrada.value = valor;
    entrada.dispatchEvent(new Event(entrada instanceof HTMLSelectElement ? 'change' : 'input'));
    await asentar(fixture);
  }

  async function escoger(archivo: File): Promise<void> {
    const entrada = raiz().querySelector<HTMLInputElement>('#certificado-archivo')!;
    Object.defineProperty(entrada, 'files', { value: [archivo], configurable: true });
    entrada.dispatchEvent(new Event('change'));
    await asentar(fixture);
  }

  async function marcar(dentro: Element): Promise<void> {
    const casilla = dentro.querySelector<HTMLInputElement>('input[type="checkbox"]')!;
    casilla.click();
    await asentar(fixture);
  }

  /** Escoge el PDF, lo lee y responde con {@code respuesta}; si llega al paso 2, responde las unidades. */
  async function leer(
    respuesta: LecturaDeCertificado = lectura(),
    unidades: () => Promise<void> = () => responderALasUnidades(fixture, http),
  ): Promise<void> {
    await escoger(pdf());
    await pulsar('Leer certificado');
    await responderA(fixture, http, URL_LEER, respuesta, CREADO);
    if (respuesta.estado !== 'FALLIDA') {
      await unidades();
    }
  }

  /** Unidades con su factor de V78, inventadas: masa en g, presión en Pa, temperatura sin factor. */
  const MAGNITUDES_CON_FACTOR = [
    { id: 'mag-masa', codigo: 'masa', nombre: 'Masa' },
    { id: 'mag-temperatura', codigo: 'temperatura', nombre: 'Temperatura' },
  ];
  const UNIDADES_CON_FACTOR: Record<string, object[]> = {
    'mag-masa': [
      { id: 'u-mg', simbolo: 'mg', nombre: 'miligramo', factorConversion: 0.001 },
      { id: 'u-g', simbolo: 'g', nombre: 'gramo', factorConversion: 1 },
      { id: 'u-kg', simbolo: 'kg', nombre: 'kilogramo', factorConversion: 1000 },
      // De la masa y sin factor: no se convierte a ninguna.
      { id: 'u-lb', simbolo: 'lb', nombre: 'libra', factorConversion: null },
    ],
    'mag-temperatura': [
      { id: 'u-c', simbolo: '°C', nombre: 'grado Celsius', factorConversion: null },
      { id: 'u-k', simbolo: 'K', nombre: 'kelvin', factorConversion: null },
    ],
  };
  const conFactores = async () => {
    await responderA(fixture, http, URL_MAGNITUDES, MAGNITUDES_CON_FACTOR);
    for (const magnitud of MAGNITUDES_CON_FACTOR) {
      await responderA(
        fixture,
        http,
        URL_UNIDADES_DE(magnitud.id),
        UNIDADES_CON_FACTOR[magnitud.id],
      );
    }
  };

  /** Una propuesta de una sola fila, en {@code idUnidad} y con {@code u}, sin nada más que revisar. */
  const unaFila = (idUnidad: string, u: number, cambios: Record<string, unknown> = {}) =>
    lectura({
      propuesta: {
        ...PROPUESTA,
        resolucion: { valor: '0,1 °C', pagina: 1, dudoso: false },
        incertidumbres: [
          {
            ...PROPUESTA.incertidumbres![0],
            idUnidad,
            unidadLeida: 'mg',
            incertidumbre: u,
            ...cambios,
          },
        ],
      },
    });
  const filaU = () =>
    raiz().querySelector<HTMLInputElement>('[data-fila="0"] [id^="certificado-u-"]')!;
  const unidadDeLaFila = () => raiz().querySelector<HTMLSelectElement>('[data-fila="0"] select')!;
  const convertida = () => texto(raiz().querySelector('[data-fila="0"] [data-convertida]'));

  describe('paso 1, subir el PDF', () => {
    it('sin archivo: arrastrar o escoger, «Leer certificado» apagado y el aviso de qué pasa con el archivo', async () => {
      await abrir();

      expect(texto(raiz().querySelector('h2'))).toBe('Leer el certificado');
      expect(texto(raiz().querySelector('[data-del-patron]'))).toBe(
        'Patrón · Termohigrómetro de ejemplo · TH-0000',
      );
      expect(texto(raiz().querySelector('[data-soltar]'))).toContain(
        'Arrastre aquí el PDF del certificado',
      );
      expect(texto(raiz().querySelector('[data-que-pasa]'))).toBe(
        'Qué pasa con el archivo Se guarda en este sistema, junto al patrón. Para leerlo se envía una vez a la API de Claude (Anthropic), que no lo usa para entrenar y lo borra en 30 días como máximo.',
      );
      expect(raiz().querySelector('[data-enviar]')!.getAttribute('aria-disabled')).toBe('true');
      expect(raiz().querySelector('[aria-current="step"]')?.textContent).toContain('Subir el PDF');

      const pie = esperarPieDeTinta(dialogo(), {
        principal: 'Leer certificado',
        claros: ['Cancelar'],
        iconos: { Cancelar: 'x', 'Leer certificado': 'esquinas' },
      });
      esperarPieAlFondo(pie);

      // Sin archivo, pulsarlo no manda nada.
      await pulsar('Leer certificado');
      http.expectNone(URL_LEER);
    });

    it('solo un PDF y hasta 20 MB, comprobado antes de enviar', async () => {
      await abrir();

      await escoger(new File(['hola'], 'notas.docx', { type: 'application/msword' }));
      expect(texto(raiz().querySelector('[role="alert"][data-aviso-archivo]'))).toBe(
        'Ese archivo no es un PDF: escoja el PDF del certificado.',
      );
      expect(raiz().querySelector('[data-archivo]')).toBeNull();

      await escoger(pdf('grande.pdf', 20 * 1024 * 1024 + 1));
      expect(texto(raiz().querySelector('[data-aviso-archivo]'))).toBe(
        'El PDF pasa de 20 MB: escoja uno más liviano.',
      );
      expect(raiz().querySelector('[data-archivo]')).toBeNull();

      await escoger(pdf('justo.pdf', 20 * 1024 * 1024));
      expect(texto(raiz().querySelector('[data-nombre-archivo]'))).toBe('justo.pdf');
      expect(raiz().querySelector('[data-aviso-archivo]')).toBeNull();
    });

    it('soltar un archivo: en la caja lo escoge, en la del escogido lo cambia, y fuera no navega ni escoge', async () => {
      await abrir();
      /** Un drop con su archivo; dice si quedó cancelado, que es lo que evita que la pestaña abra el PDF. */
      const soltar = (donde: Element, archivo: File) => {
        const evento = new Event('drop', { bubbles: true, cancelable: true });
        Object.defineProperty(evento, 'dataTransfer', { value: { files: [archivo] } });
        donde.dispatchEvent(evento);

        return evento.defaultPrevented;
      };
      const arrastrarEncima = (donde: Element) => {
        const evento = new Event('dragover', { bubbles: true, cancelable: true });
        donde.dispatchEvent(evento);

        return evento.defaultPrevented;
      };

      expect(arrastrarEncima(raiz().querySelector('[data-que-pasa]')!)).toBe(true);
      expect(soltar(raiz().querySelector('[data-que-pasa]')!, pdf('fuera.pdf'))).toBe(true);
      await asentar(fixture);
      expect(raiz().querySelector('[data-archivo]')).toBeNull();

      expect(soltar(raiz().querySelector('[data-soltar] p')!, pdf('uno.pdf'))).toBe(true);
      await asentar(fixture);
      expect(texto(raiz().querySelector('[data-nombre-archivo]'))).toBe('uno.pdf');

      soltar(raiz().querySelector('[data-archivo]')!, pdf('dos.pdf'));
      await asentar(fixture);
      expect(texto(raiz().querySelector('[data-nombre-archivo]'))).toBe('dos.pdf');

      // Mientras lee, soltar otro no lo cambia.
      await pulsar('Leer certificado');
      expect(soltar(dialogo(), pdf('tres.pdf'))).toBe(true);
      await asentar(fixture);
      http
        .expectOne(URL_LEER)
        .flush(lectura({ estado: 'FALLIDA', motivo: 'SERVICIO_NO_RESPONDE', propuesta: null }));
      await asentar(fixture);
      await pulsar('Escribir a mano');
      await responderALasUnidades(fixture, http);
      expect(texto(raiz().querySelector('[data-mitad-pdf]'))).toContain('dos.pdf');
    });

    it('el archivo escogido dice su nombre y su tamaño, y se puede escoger otro', async () => {
      await abrir();
      await escoger(pdf());

      expect(texto(raiz().querySelector('[data-archivo]'))).toBe(
        'certificado-TH-0000-2026.pdf 438 KB Escoger otro',
      );
      expect(raiz().querySelector('[data-enviar]')!.hasAttribute('aria-disabled')).toBe(false);
    });

    it('un nombre largo sin espacios se parte en vez de salirse de la ventana', async () => {
      await abrir();
      await escoger(pdf(`${'certificado_de_calibracion_'.repeat(8)}.pdf`));

      expect(raiz().querySelector('[data-nombre-archivo]')!.classList).toContain(
        '[overflow-wrap:anywhere]',
      );
      expect(raiz().querySelector('[data-nombre-archivo]')!.parentElement!.classList).toContain(
        'min-w-0',
      );
    });

    it('sin clave: se llama «Subir el PDF del certificado», nada sale del servidor y sube sin leer', async () => {
      await abrir(false);

      expect(texto(raiz().querySelector('h2'))).toBe('Subir el PDF del certificado');
      expect(texto(raiz().querySelector('[data-que-pasa]'))).toContain('Nada sale del servidor.');
      expect(texto(raiz().querySelector('[data-que-pasa]'))).not.toContain('Claude');
      esperarPieDeTinta(dialogo(), {
        principal: 'Subir el PDF',
        claros: ['Cancelar'],
        iconos: { Cancelar: 'x', 'Subir el PDF': 'subir' },
      });

      await escoger(pdf());
      await pulsar('Subir el PDF');
      expect(texto(raiz().querySelector('[data-leyendo]'))).toBe('Subiendo el PDF…');
      await responderA(
        fixture,
        http,
        URL_SUBIR,
        lectura({ estado: 'SUBIDA', propuesta: null }),
        CREADO,
      );
      await responderALasUnidades(fixture, http);

      // R20: el paso 2 abre con los datos de hoy del patrón y sin marcas de página.
      expect(raiz().querySelector('[data-a-mano]')).not.toBeNull();
      expect(campo('certificado').value).toBe('LE-2025-0398');
      expect(campo('vencimientoCertificado').value).toBe('2026-11-12');
      expect(raiz().querySelector('[data-ver-en-pdf]')).toBeNull();
      expect(raiz().querySelector('[id$="-nota"]')).toBeNull();
      expect(texto(raiz().querySelector('[aria-current="step"]'))).toContain('Escribir los datos');
    });
  });

  describe('mientras lee', () => {
    it('dice que está leyendo, no se cierra, y «Dejar de leer» corta la petición y vuelve con el archivo', async () => {
      await abrir();
      await escoger(pdf());
      await pulsar('Leer certificado');

      expect(texto(raiz().querySelector('[role="status"][data-leyendo]'))).toBe(
        'Leyendo el certificado…',
      );
      // Una ventana no se cierra con una petición suya en curso (R17).
      raiz().querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
      dialogo().dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
      await asentar(fixture);
      expect(cerrada).toBe(0);
      expect(raiz().querySelector('[data-cerrar]')!.getAttribute('aria-disabled')).toBe('true');

      const peticion = http.expectOne(URL_LEER);
      await pulsar('Dejar de leer');

      expect(peticion.cancelled).toBe(true);
      expect(texto(raiz().querySelector('[data-nombre-archivo]'))).toBe(
        'certificado-TH-0000-2026.pdf',
      );
      expect(texto(raiz().querySelector('[role="status"][data-aviso-archivo]'))).toBe(
        'Se dejó de leer. El archivo sigue aquí: puede volver a intentarlo.',
      );
      expect(raiz().querySelector('[role="alert"]')).toBeNull();
    });
  });

  describe('paso 2, revisar lo leído', () => {
    it('cada dato dice de qué página salió y qué había antes; el vencimiento no se propone', async () => {
      await abrir();
      await leer();

      expect(raiz().querySelector('[aria-current="step"]')?.textContent).toContain(
        'Revisar lo leído',
      );
      expect(texto(raiz().querySelector('[data-serie]'))).toBe(
        'La serie del certificado es la de este patrón: TH-0000. Nada se guarda hasta que usted pulse «Guardar».',
      );
      expect(campo('certificado').value).toBe('LE-2026-0412');
      expect(nota('certificado')).toBe(
        'Pág. 1 · antes: LE-2025-0398 · Ver en el PDF: Certificado de calibración',
      );
      expect(campo('fechaCalibracion').value).toBe('2026-11-12');
      expect(nota('fechaCalibracion')).toContain('antes: 12 nov 2025');
      expect(nota('rango')).toContain('Pág. 1 · igual que antes');
      expect(campo('vencimientoCertificado').value).toBe('');
      expect(nota('vencimientoCertificado')).toBe('No viene en el certificado: escríbala.');
      expect(campo('vencimientoCertificado').getAttribute('aria-required')).toBe('true');

      const filas = [...raiz().querySelectorAll('[data-fila]')];
      // Unidades que no se convierten a ninguna otra: van como texto, como en la maqueta.
      expect(filas.map((fila) => texto(fila.querySelector('[data-unidad]')))).toEqual([
        '°C',
        '%HR',
      ]);
      expect(raiz().querySelector('[data-fila] select')).toBeNull();
      expect(
        filas.map((fila) => fila.querySelector<HTMLInputElement>('[id^="certificado-u-"]')!.value),
      ).toEqual(['0,3', '1,8']);
      expect(texto(filas[0].querySelector('[data-de-donde]'))).toBe(
        'La mayor de 5 puntos: punto 40 °C · pág. 2 · Ver en el PDF: U de °C',
      );
      expect(texto(raiz().querySelector('[data-antes]'))).toBe(
        'El certificado trae una U por punto; se propone la mayor de cada unidad. Antes no había ninguna declarada.',
      );
    });

    it('lo que no se leyó: el rango y la resolución, del instrumento, conservan lo de hoy; la empresa y la fecha, del certificado, quedan vacías', async () => {
      await abrir();
      const noVino = { valor: null, pagina: null, dudoso: false };
      await leer(
        lectura({
          propuesta: {
            ...PROPUESTA,
            empresaCalibradora: noVino,
            fechaCalibracion: noVino,
            rango: noVino,
            resolucion: noVino,
          },
        }),
      );

      expect(campo('rango').value).toBe('10 °C a 50 °C · 20 %HR a 90 %HR');
      expect(nota('rango')).toBe('No se encontró en el certificado: se conserva lo de hoy.');
      expect(campo('resolucion').value).toBe('0,1 °C · 0,1 %HR');
      expect(nota('resolucion')).toBe('No se encontró en el certificado: se conserva lo de hoy.');
      expect(campo('empresaCalibradora').value).toBe('');
      expect(nota('empresaCalibradora')).toBe(
        'No se encontró en el certificado · antes: Laboratorio de ejemplo',
      );
      expect(campo('fechaCalibracion').value).toBe('');
      expect(nota('fechaCalibracion')).toBe(
        'No se encontró en el certificado · antes: 12 nov 2025',
      );

      await escribir('certificado-vencimientoCertificado', '2027-11-12');
      await pulsar('Guardar');
      const peticion = http.expectOne(URL_CONFIRMAR);
      expect(peticion.request.body).toEqual(
        expect.objectContaining({
          rango: '10 °C a 50 °C · 20 %HR a 90 %HR',
          resolucion: '0,1 °C · 0,1 %HR',
          empresaCalibradora: null,
          fechaCalibracion: null,
        }),
      );
      peticion.flush(PATRON);
      await asentar(fixture);
    });

    it('«Guardar» no se enciende hasta resolver lo que falta, y la línea de estado dice cuántas cosas y cuáles (R19)', async () => {
      await abrir();
      await leer();

      expect(estado()).toBe(
        'Faltan 2 cosas para guardar: escribir el vencimiento y revisar la resolución.',
      );
      expect(texto(raiz().querySelector('[data-dato="resolucion"] [data-revise]'))).toBe('REVISE');
      expect(campo('resolucion').classList).toContain('border-dashed');
      expect(guardar().getAttribute('aria-disabled')).toBe('true');
      // La línea de estado no está dentro de ningún aviso.
      expect(raiz().querySelector('[data-faltan]')!.closest('[role="alert"]')).toBeNull();

      await pulsar('Guardar');
      http.expectNone(URL_CONFIRMAR);

      await escribir('certificado-vencimientoCertificado', '2027-11-12');
      expect(estado()).toBe('Falta 1 cosa para guardar: revisar la resolución.');

      await marcar(raiz().querySelector('[data-dato="resolucion"] [data-comparado]')!);
      expect(estado()).toBe('Todo listo para guardar.');
      expect(raiz().querySelector('[data-dato="resolucion"] [data-revise]')).toBeNull();
      expect(guardar().hasAttribute('aria-disabled')).toBe(false);
    });

    it('editar un dato dudoso también lo da por revisado', async () => {
      await abrir();
      await leer();
      await escribir('certificado-vencimientoCertificado', '2027-11-12');

      await escribir('certificado-resolucion', '0,1 °C; 0,1 %HR');

      expect(estado()).toBe('Todo listo para guardar.');
    });

    it('un vencimiento anterior a la calibración, y un certificado vacío, no se guardan', async () => {
      await abrir();
      await leer();
      await marcar(raiz().querySelector('[data-dato="resolucion"] [data-comparado]')!);

      await escribir('certificado-vencimientoCertificado', '2026-01-01');
      await escribir('certificado-certificado', '  ');

      expect(estado()).toBe(
        'Faltan 2 cosas para guardar: escribir el número del certificado y corregir el vencimiento, que es anterior a la calibración.',
      );
    });

    it('cada incertidumbre necesita unidad, U mayor que cero y k de al menos 1', async () => {
      await abrir();
      await leer(
        lectura({
          propuesta: {
            ...PROPUESTA,
            resolucion: { valor: '0,1 °C', pagina: 1, dudoso: false },
            incertidumbres: [
              { ...PROPUESTA.incertidumbres![0], incertidumbre: 0, factorCobertura: 0.5 },
              {
                idUnidad: null,
                unidadLeida: 'Pa',
                incertidumbre: 12,
                factorCobertura: 2,
                pagina: 3,
                punto: '1000 Pa',
                puntosLeidos: 1,
                dudoso: true,
                nota: null,
              },
            ],
          },
        }),
      );
      await escribir('certificado-vencimientoCertificado', '2027-11-12');

      expect(estado()).toBe(
        'Faltan 4 cosas para guardar: la U de °C tiene que ser mayor que cero, el k de °C es desde 1, escoger la unidad de «Pa» y revisar la U de la fila 2.',
      );
      const segunda = raiz().querySelectorAll('[data-fila]')[1];
      expect(texto(segunda.querySelector('[data-de-donde]'))).toContain(
        'El certificado dice «Pa»: escoja la unidad.',
      );

      expect(texto(segunda.querySelector('[data-revise]'))).toBe('REVISE');
      await marcar(segunda.querySelector('[data-comparado]')!);
      expect(estado()).not.toContain('revisar la U de la fila 2');

      const [primera] = raiz().querySelectorAll('[data-fila]');
      const idU = primera.querySelector('[id^="certificado-u-"]')!.id;
      const idK = primera.querySelector('[id^="certificado-k-"]')!.id;
      await escribir(idU, '0,25');
      await escribir(idK, '2');
      expect(estado()).toBe('Falta 1 cosa para guardar: escoger la unidad de «Pa».');

      await escribir(segunda.querySelector('select')!.id, 'uni-kpa');
      expect(estado()).toBe('Todo listo para guardar.');
    });

    it('escoger la unidad de una fila dudosa no la da por revisada; editar su U sí, y deshacerlo la vuelve a marcar', async () => {
      await abrir();
      await leer(
        lectura({
          propuesta: {
            ...PROPUESTA,
            resolucion: { valor: '0,1 °C', pagina: 1, dudoso: false },
            incertidumbres: [
              {
                ...PROPUESTA.incertidumbres![0],
                idUnidad: null,
                unidadLeida: 'Pa',
                dudoso: true,
              },
            ],
          },
        }),
      );
      await escribir('certificado-vencimientoCertificado', '2027-11-12');
      const fila = () => raiz().querySelector('[data-fila="0"]')!;
      const u = fila().querySelector('[id^="certificado-u-"]')!.id;

      await escribir(fila().querySelector('select')!.id, 'uni-kpa');
      expect(texto(fila().querySelector('[data-revise]'))).toBe('REVISE');
      expect(estado()).toBe('Falta 1 cosa para guardar: revisar la U de kPa.');

      await escribir(u, '0,35');
      expect(fila().querySelector('[data-revise]')).toBeNull();
      expect(estado()).toBe('Todo listo para guardar.');

      await escribir(u, '0,3');
      expect(texto(fila().querySelector('[data-revise]'))).toBe('REVISE');
      expect(estado()).toBe('Falta 1 cosa para guardar: revisar la U de kPa.');
    });

    describe('convertir la U al cambiar la unidad (C7, C9)', () => {
      it('de mg a g: exacto, y la fila dice de dónde viene', async () => {
        await abrir();
        await leer(unaFila('u-mg', 17), conFactores);

        await escribir(unidadDeLaFila().id, 'u-g');

        expect(filaU().value).toBe('0,017');
        expect(convertida()).toBe('Convertida desde 17 mg');
        // Quien usa un lector de pantalla oye, al llegar a la U, que se convirtió y desde qué.
        const nota = filaU().getAttribute('aria-describedby')!;
        expect(texto(document.getElementById(nota))).toBe('Convertida desde 17 mg');

        await escribir(filaU().id, '0,02');
        expect(filaU().hasAttribute('aria-describedby')).toBe(false);
      });

      it('de g a kg', async () => {
        await abrir();
        await leer(unaFila('u-g', 0.5), conFactores);

        await escribir(unidadDeLaFila().id, 'u-kg');

        expect(filaU().value).toBe('0,0005');
        expect(convertida()).toBe('Convertida desde 0,5 g');
      });

      it('lo que no cabe en seis decimales, hacia arriba, y lo dice', async () => {
        await abrir();
        await leer(unaFila('u-g', 0.0001), conFactores);

        await escribir(unidadDeLaFila().id, 'u-kg');

        expect(filaU().value).toBe('0,000001');
        expect(convertida()).toBe('Convertida desde 0,0001 g, redondeada hacia arriba');
      });

      it('ida y vuelta: siempre desde lo leído, de modo que volver a mg da el número de partida', async () => {
        await abrir();
        await leer(unaFila('u-mg', 17), conFactores);

        await escribir(unidadDeLaFila().id, 'u-g');
        await escribir(unidadDeLaFila().id, 'u-kg');
        expect(filaU().value).toBe('0,000017');
        expect(convertida()).toBe('Convertida desde 17 mg');

        await escribir(unidadDeLaFila().id, 'u-mg');
        expect(filaU().value).toBe('17');
        expect(convertida()).toBeUndefined();
      });

      it('una unidad propuesta que no se convierte a ninguna otra es texto fijo: 0,3 °C no se guarda como 0,3 K', async () => {
        await abrir();
        await leer(unaFila('u-c', 0.3), conFactores);

        const fila = raiz().querySelector('[data-fila="0"]')!;
        expect(fila.querySelector('select')).toBeNull();
        expect(texto(fila.querySelector('[data-unidad]'))).toBe('°C');
        expect(filaU().value).toBe('0,3');
      });

      it('mientras llegan las unidades, una unidad propuesta igual a la del certificado no muestra símbolo ni deja guardar', async () => {
        await abrir();
        await escoger(pdf());
        await pulsar('Leer certificado');
        await responderA(fixture, http, URL_LEER, unaFila('u-mg', 17), CREADO);
        await escribir('certificado-vencimientoCertificado', '2027-11-12');

        const fila = raiz().querySelector('[data-fila="0"]')!;
        expect(fila.querySelector('select')).toBeNull();
        expect(fila.querySelector('[data-unidad]')).toBeNull();
        expect(texto(fila.querySelector('[data-unidad-pendiente]'))).toBe('…Cargando la unidad');
        expect(estado()).toBe(
          'Falta 1 cosa para guardar: esperar a que carguen las unidades de medida.',
        );

        await conFactores();
        expect(unidadDeLaFila().value).toBe('u-mg');
        expect(estado()).toBe('Todo listo para guardar.');
      });

      it('filas convertidas por el servidor: sin unidades, ni «mg» junto al número convertido ni «Guardar»; con «Reintentar», g y kg', async () => {
        await abrir();
        await escoger(pdf());
        await pulsar('Leer certificado');
        await responderA(
          fixture,
          http,
          URL_LEER,
          lectura({
            propuesta: {
              ...PROPUESTA,
              resolucion: { valor: '0,1 °C', pagina: 1, dudoso: false },
              incertidumbres: [
                {
                  ...PROPUESTA.incertidumbres![0],
                  idUnidad: 'u-g',
                  unidadLeida: 'mg',
                  incertidumbre: 0.083,
                  nota: 'Convertida desde 83 mg',
                },
                {
                  ...PROPUESTA.incertidumbres![0],
                  idUnidad: 'u-kg',
                  unidadLeida: 'mg',
                  incertidumbre: 0.000002,
                  nota: 'Convertida desde 1,7 mg, redondeada hacia arriba',
                },
              ],
            },
          }),
          CREADO,
        );
        await escribir('certificado-vencimientoCertificado', '2027-11-12');
        const celdaDeUnidad = (n: number) => raiz().querySelector(`[data-fila="${n}"] td`)!;

        // Cargando: ningún símbolo, y menos el del certificado.
        for (const n of [0, 1]) {
          expect(texto(celdaDeUnidad(n))).not.toContain('mg');
          expect(texto(celdaDeUnidad(n))).toBe('…Cargando la unidad');
        }
        expect(estado()).not.toContain('mg');
        expect(guardar().getAttribute('aria-disabled')).toBe('true');

        // Sin unidades, igual; la línea de estado dice por qué no se puede guardar.
        await responderA(fixture, http, URL_MAGNITUDES, null, {
          status: 503,
          statusText: 'Unavailable',
        });
        for (const n of [0, 1]) {
          expect(texto(celdaDeUnidad(n))).toBe('…Unidad sin cargar');
        }
        expect(estado()).toBe(
          'Falta 1 cosa para guardar: volver a traer las unidades de medida, que no se pudieron cargar.',
        );
        expect(guardar().getAttribute('aria-disabled')).toBe('true');
        // Lo que escribió el certificado sigue diciéndose donde corresponde: en la nota de dónde salió.
        expect(texto(raiz().querySelector('[data-fila="0"] [data-nota]'))).toBe(
          'Convertida desde 83 mg',
        );

        botonDe(raiz().querySelector('[data-fallo-unidades]')!, 'Reintentar').click();
        await asentar(fixture);
        await conFactores();

        const unidad = (n: number) =>
          raiz().querySelector<HTMLSelectElement>(`[data-fila="${n}"] select`)!;
        const u = (n: number) =>
          raiz().querySelector<HTMLInputElement>(`[data-fila="${n}"] [id^="certificado-u-"]`)!;
        expect([unidad(0).value, u(0).value]).toEqual(['u-g', '0,083']);
        expect([unidad(1).value, u(1).value]).toEqual(['u-kg', '0,000002']);
        expect(estado()).toBe('Todo listo para guardar.');
      });

      it('con una unidad propuesta ofrece solo ella y las que se convierten a ella', async () => {
        await abrir();
        await leer(unaFila('u-mg', 17), conFactores);

        // Ni la libra, que es de la masa pero sin factor, ni las de otra magnitud.
        expect([...unidadDeLaFila().options].map((o) => o.value)).toEqual(['u-mg', 'u-g', 'u-kg']);
      });

      it('una fila añadida a mano ofrece todas; entre unidades que no se convierten la U vuelve a la de partida', async () => {
        await abrir();
        await leer(unaFila('u-mg', 17), conFactores);
        await pulsar('Añadir una unidad');
        const nueva = raiz().querySelector('[data-fila="1"]')!;
        const u = () => nueva.querySelector<HTMLInputElement>('[id^="certificado-u-"]')!;
        expect([...nueva.querySelectorAll('option')].map((o) => o.value)).toEqual(
          expect.arrayContaining(['u-c', 'u-k', 'u-lb']),
        );

        await escribir(nueva.querySelector('select')!.id, 'u-g');
        await escribir(u().id, '2');
        await escribir(nueva.querySelector('select')!.id, 'u-kg');
        expect(u().value).toBe('0,002');

        // °C no se convierte desde g: la U vuelve a la escrita, no se queda la de kg, y sin nota.
        await escribir(nueva.querySelector('select')!.id, 'u-c');
        expect(u().value).toBe('2');
        expect(nueva.querySelector('[data-convertida]')).toBeNull();
      });

      it('convertir una fila dudosa no la revisa: «REVISE» sigue hasta editar la U o el k o marcar la casilla (C8)', async () => {
        await abrir();
        await leer(unaFila('u-mg', 17, { dudoso: true }), conFactores);
        await escribir('certificado-vencimientoCertificado', '2027-11-12');
        const revise = () => texto(raiz().querySelector('[data-fila="0"] [data-revise]'));

        await escribir(unidadDeLaFila().id, 'u-g');
        expect(filaU().value).toBe('0,017');
        expect(revise()).toBe('REVISE');
        expect(estado()).toBe('Falta 1 cosa para guardar: revisar la U de g.');

        await escribir(raiz().querySelector('[data-fila="0"] [id^="certificado-k-"]')!.id, '2,1');
        expect(raiz().querySelector('[data-fila="0"] [data-revise]')).toBeNull();
        expect(estado()).toBe('Todo listo para guardar.');
      });

      it('tras convertir, volver a escribir el mismo k o la misma U no revisa; cambiar el k sí', async () => {
        await abrir();
        await leer(unaFila('u-mg', 17, { dudoso: true }), conFactores);
        await escribir('certificado-vencimientoCertificado', '2027-11-12');
        const fila = () => raiz().querySelector('[data-fila="0"]')!;
        const k = () => fila().querySelector('[id^="certificado-k-"]')!.id;
        const revise = () => texto(fila().querySelector('[data-revise]'));
        await escribir(unidadDeLaFila().id, 'u-g');

        // Borrar el k y volver a escribir el mismo.
        await escribir(k(), '');
        await escribir(k(), '2');
        expect(revise()).toBe('REVISE');

        // Borrar la U convertida y volver a escribirla igual.
        await escribir(filaU().id, '');
        await escribir(filaU().id, '0,017');
        expect(revise()).toBe('REVISE');
        expect(estado()).toBe('Falta 1 cosa para guardar: revisar la U de g.');

        await escribir(k(), '2,1');
        expect(fila().querySelector('[data-revise]')).toBeNull();
        expect(estado()).toBe('Todo listo para guardar.');
      });

      it('una U cambiada de verdad a mano revisa la fila, también si después se convierte', async () => {
        await abrir();
        await leer(unaFila('u-mg', 17, { dudoso: true }), conFactores);
        const revise = () => texto(raiz().querySelector('[data-fila="0"] [data-revise]'));
        await escribir(unidadDeLaFila().id, 'u-g');

        await escribir(filaU().id, '0,018');
        expect(revise()).toBeUndefined();

        await escribir(unidadDeLaFila().id, 'u-mg');
        expect(filaU().value).toBe('18');
        expect(revise()).toBeUndefined();
      });

      it('una fila dudosa convertida también se revisa con la casilla', async () => {
        await abrir();
        await leer(unaFila('u-mg', 17, { dudoso: true }), conFactores);
        await escribir(unidadDeLaFila().id, 'u-kg');

        await marcar(raiz().querySelector('[data-fila="0"] [data-comparado]')!);

        expect(raiz().querySelector('[data-fila="0"] [data-revise]')).toBeNull();
        expect(filaU().value).toBe('0,000017');
      });

      it('la nota del servidor se muestra tal cual: una U ya convertida al proponer, y la redondeada, dudosa (C10)', async () => {
        await abrir();
        await leer(
          lectura({
            propuesta: {
              ...PROPUESTA,
              resolucion: { valor: '0,1 °C', pagina: 1, dudoso: false },
              incertidumbres: [
                {
                  ...PROPUESTA.incertidumbres![0],
                  idUnidad: 'u-g',
                  unidadLeida: 'mg',
                  incertidumbre: 0.083,
                  nota: 'Convertida desde 83 mg',
                },
                {
                  ...PROPUESTA.incertidumbres![0],
                  idUnidad: 'u-kg',
                  unidadLeida: 'mg',
                  incertidumbre: 0.000084,
                  dudoso: true,
                  nota: 'Convertida desde 83,1 mg, redondeada hacia arriba',
                },
              ],
            },
          }),
          conFactores,
        );

        const notas = [...raiz().querySelectorAll('[data-fila] [data-nota]')].map(texto);
        expect(notas).toEqual([
          'Convertida desde 83 mg',
          'Convertida desde 83,1 mg, redondeada hacia arriba',
        ]);
        expect(texto(raiz().querySelector('[data-fila="1"] [data-revise]'))).toBe('REVISE');
        // Lo que convirtió el servidor no es una conversión de la pantalla: no se repite debajo.
        expect(raiz().querySelector('[data-convertida]')).toBeNull();
      });

      it('escribir la U a mano tras convertir la hace la nueva de partida y quita la nota', async () => {
        await abrir();
        await leer(unaFila('u-mg', 17), conFactores);
        await escribir(unidadDeLaFila().id, 'u-g');

        await escribir(filaU().id, '0,02');
        expect(convertida()).toBeUndefined();

        await escribir(unidadDeLaFila().id, 'u-mg');
        expect(filaU().value).toBe('20');
        expect(convertida()).toBe('Convertida desde 0,02 g');
      });
    });

    it('la U y el k, dentro de los topes del servidor, y la línea de estado dice qué está mal', async () => {
      await abrir();
      await leer(
        lectura({
          propuesta: { ...PROPUESTA, resolucion: { valor: '0,1 °C', pagina: 1, dudoso: false } },
        }),
      );
      await escribir('certificado-vencimientoCertificado', '2027-11-12');
      const fila = raiz().querySelector('[data-fila="0"]')!;
      const u = fila.querySelector('[id^="certificado-u-"]')!.id;
      const k = fila.querySelector('[id^="certificado-k-"]')!.id;

      const casos: [string, string, string][] = [
        [u, '0,1234567', 'la U de °C tiene como mucho 6 decimales'],
        [u, '123456789', 'la U de °C tiene como mucho 8 cifras enteras'],
        [u, '1e3', 'escribir la U de °C como un número'],
        [k, '2,125', 'el k de °C tiene como mucho 2 decimales'],
        [k, '100', 'el k de °C tiene como mucho 2 cifras enteras'],
      ];
      for (const [id, valor, problema] of casos) {
        await escribir(u, '0,3');
        await escribir(k, '2');
        await escribir(id, valor);
        expect(estado(), valor).toBe(`Falta 1 cosa para guardar: ${problema}.`);
        expect(guardar().getAttribute('aria-disabled')).toBe('true');
      }

      await escribir(u, '12345678,123456');
      await escribir(k, '10,25');
      expect(estado()).toBe('Todo listo para guardar.');
    });

    it('si las unidades no llegan, lo dice con «Reintentar» en vez de un desplegable vacío', async () => {
      await abrir();
      await escoger(pdf());
      await pulsar('Leer certificado');
      await responderA(
        fixture,
        http,
        URL_LEER,
        lectura({
          propuesta: {
            ...PROPUESTA,
            incertidumbres: [
              { ...PROPUESTA.incertidumbres![0], idUnidad: null, unidadLeida: 'Pa' },
            ],
          },
        }),
        CREADO,
      );
      await responderA(fixture, http, URL_MAGNITUDES, null, {
        status: 503,
        statusText: 'Unavailable',
      });

      const aviso = raiz().querySelector<HTMLElement>('[data-fallo-unidades]')!;
      expect(texto(aviso)).toContain('No se pudieron traer las unidades de medida.');
      expect(raiz().querySelector('[data-fila="0"] select')).toBeNull();
      expect(texto(raiz().querySelector('[data-sin-unidades]'))).toBe('Sin unidades');

      botonDe(aviso, 'Reintentar').click();
      await asentar(fixture);
      await responderALasUnidades(fixture, http);

      expect(raiz().querySelector('[data-fallo-unidades]')).toBeNull();
      expect(raiz().querySelectorAll('[data-fila="0"] select option').length).toBeGreaterThan(1);
    });

    it('se puede añadir una unidad que el certificado declara y quitar una fila', async () => {
      await abrir();
      await leer();

      await pulsar('Añadir una unidad');
      expect(raiz().querySelectorAll('[data-fila]')).toHaveLength(3);
      expect(estado()).toContain('escoger la unidad de la fila 3');
      expect(estado()).toContain('escribir la U de la fila 3');

      const tercera = raiz().querySelectorAll('[data-fila]')[2];
      // No ofrece las unidades que ya tienen su fila.
      const ofrecidas = [...tercera.querySelectorAll('option')].map((o) => o.value);
      expect(ofrecidas).not.toContain(ID_CELSIUS);
      expect(ofrecidas).not.toContain(ID_HR);

      tercera.querySelector<HTMLButtonElement>('[data-quitar-fila]')!.click();
      await asentar(fixture);
      expect(raiz().querySelectorAll('[data-fila]')).toHaveLength(2);
      expect(estado()).not.toContain('fila 3');
    });

    it('guarda el cuerpo del contrato y el paso 3 resume la renovación', async () => {
      await abrir();
      await leer();
      await escribir('certificado-vencimientoCertificado', '2027-11-12');
      await escribir('certificado-empresaCalibradora', '   ');
      await marcar(raiz().querySelector('[data-dato="resolucion"] [data-comparado]')!);

      await pulsar('Guardar');
      // Mientras guarda, la ventana no se cierra.
      raiz().querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
      expect(cerrada).toBe(0);

      const peticion = http.expectOne(URL_CONFIRMAR);
      expect(peticion.request.method).toBe('POST');
      expect(peticion.request.body).toEqual({
        idLectura: 'lec1',
        certificado: 'LE-2026-0412',
        empresaCalibradora: null,
        fechaCalibracion: '2026-11-12',
        vencimientoCertificado: '2027-11-12',
        rango: '10 °C a 50 °C · 20 %HR a 90 %HR',
        resolucion: '0,1 °C · 0,1 %HR',
        incertidumbres: [
          { idUnidad: ID_CELSIUS, incertidumbre: 0.3, factorCobertura: 2 },
          { idUnidad: ID_HR, incertidumbre: 1.8, factorCobertura: 2 },
        ],
        serieConfirmada: false,
      });
      const guardado = { ...PATRON, certificado: 'LE-2026-0412' };
      peticion.flush(guardado);
      await asentar(fixture);

      expect(guardados).toEqual([guardado]);
      expect(texto(raiz().querySelector('[data-guardado]'))).toBe(
        'Se guardó el certificado LE-2026-0412.',
      );
      expect([...raiz().querySelectorAll('[data-resumen] li')].map(texto)).toEqual([
        'Vence el 12 nov 2027.',
        'Incertidumbres: °C 0,3 · %HR 1,8 (k = 2).',
        'El certificado LE-2025-0398 pasó a «Certificados anteriores», con su PDF.',
        'Los informes ya cerrados conservan el certificado con el que se hicieron.',
      ]);
      expect(raiz().querySelector('[aria-current="step"]')?.textContent).toContain('Guardar');
      esperarPieDeTinta(dialogo(), {
        principal: 'Cerrar',
        claros: ['Ver el PDF'],
        iconos: { 'Ver el PDF': 'ojo', Cerrar: 'x' },
      });

      await pulsar('Ver el PDF');
      expect(pdfsVistos).toBe(1);
      await pulsar('Cerrar');
      expect(cerrada).toBe(1);
    });

    it('con el mismo número, completa el vigente y no habla de certificados anteriores', async () => {
      await abrir();
      await leer(
        lectura({
          propuesta: {
            ...PROPUESTA,
            certificado: { valor: ' LE-2025-0398 ', pagina: 1, dudoso: false },
            resolucion: { valor: '0,1 °C', pagina: 1, dudoso: false },
          },
        }),
      );
      await escribir('certificado-vencimientoCertificado', '2026-11-12');
      await pulsar('Guardar');
      await responderA(fixture, http, URL_CONFIRMAR, PATRON);

      const resumen = texto(raiz().querySelector('[data-resumen]'));
      expect(resumen).toContain('Se completó el certificado vigente, con el mismo número');
      expect(resumen).not.toContain('Certificados anteriores');
    });

    it('mientras guarda, «Atrás», «Escoger otro PDF» y «Cancelar» se apagan y no llevan a otro paso', async () => {
      await abrir();
      await leer(
        lectura({
          propuesta: {
            ...PROPUESTA,
            serie: { valor: 'TH-9999', pagina: 1, coincide: false },
            resolucion: { valor: '0,1 °C', pagina: 1, dudoso: false },
          },
        }),
      );
      await escribir('certificado-vencimientoCertificado', '2027-11-12');
      await marcar(raiz().querySelector('[data-confirmar-serie]')!);
      await pulsar('Guardar');

      for (const nombre of ['Escoger otro PDF', 'Cancelar']) {
        expect(botonDe(dialogo(), nombre).getAttribute('aria-disabled'), nombre).toBe('true');
        await pulsar(nombre);
      }
      expect(raiz().querySelector('[data-mitad-datos]')).not.toBeNull();
      expect(cerrada).toBe(0);

      await responderA(fixture, http, URL_CONFIRMAR, PATRON);
      expect(raiz().querySelector('[data-guardado]')).not.toBeNull();
    });

    it('mientras guarda, «Atrás» tampoco vuelve al paso 1', async () => {
      await abrir();
      await leer(
        lectura({
          propuesta: { ...PROPUESTA, resolucion: { valor: '0,1 °C', pagina: 1, dudoso: false } },
        }),
      );
      await escribir('certificado-vencimientoCertificado', '2027-11-12');
      await pulsar('Guardar');

      expect(botonDe(dialogo(), 'Atrás').getAttribute('aria-disabled')).toBe('true');
      await pulsar('Atrás');
      expect(raiz().querySelector('[data-mitad-datos]')).not.toBeNull();

      await responderA(fixture, http, URL_CONFIRMAR, PATRON);
      expect(raiz().querySelector('[data-guardado]')).not.toBeNull();
    });

    it('el pie: «Atrás», «Cancelar» y «Guardar» con su disquete, y «Atrás» vuelve con el mismo archivo', async () => {
      await abrir();
      await leer();

      esperarPieDeTinta(dialogo(), {
        principal: 'Guardar',
        claros: ['Atrás', 'Cancelar'],
        disquete: true,
        iconos: { Atrás: 'volver', Cancelar: 'x', Guardar: 'disquete' },
      });

      await pulsar('Atrás');
      expect(texto(raiz().querySelector('[data-nombre-archivo]'))).toBe(
        'certificado-TH-0000-2026.pdf',
      );
    });

    it('si la serie no es la del patrón, lo dice y no guarda sin marcar la casilla', async () => {
      await abrir();
      await leer(
        lectura({
          propuesta: {
            ...PROPUESTA,
            serie: { valor: 'TH-9999', pagina: 1, coincide: false },
            resolucion: { valor: '0,1 °C', pagina: 1, dudoso: false },
          },
        }),
      );
      await escribir('certificado-vencimientoCertificado', '2027-11-12');

      expect(texto(raiz().querySelector('[role="alert"][data-serie]'))).toBe(
        'Este certificado parece de otro patrón. El certificado dice serie TH-9999 y este patrón es TH-0000.',
      );
      expect(estado()).toBe(
        'Falta 1 cosa para guardar: confirmar que el certificado es de este patrón.',
      );
      esperarPieDeTinta(dialogo(), {
        principal: 'Guardar',
        claros: ['Escoger otro PDF', 'Cancelar'],
        disquete: true,
        iconos: { 'Escoger otro PDF': 'repetir', Cancelar: 'x', Guardar: 'disquete' },
      });

      await marcar(raiz().querySelector('[data-confirmar-serie]')!);
      expect(estado()).toBe('Todo listo para guardar.');
      await pulsar('Guardar');
      const peticion = http.expectOne(URL_CONFIRMAR);
      expect(peticion.request.body.serieConfirmada).toBe(true);
      peticion.flush(PATRON);
      await asentar(fixture);
    });

    it('«Ver en el PDF» lleva el visor a esa página, también la segunda vez, con el archivo escogido, sin volver a pedirlo', async () => {
      await abrir();
      await leer();

      // Dibujado con pdf.js también en un ordenador: el visor del navegador ejecutaría sus scripts.
      expect(raiz().querySelector('iframe')).toBeNull();
      expect(dibujadas).toEqual([creadas[0]]);
      expect(raiz().querySelectorAll('[data-mitad-pdf] canvas')).toHaveLength(3);
      expect(texto(raiz().querySelector('[data-pagina]'))).toBe('3 páginas');

      const verLaU = () =>
        raiz()
          .querySelector('[data-fila="0"]')!
          .querySelector<HTMLButtonElement>('[data-ver-en-pdf]')!
          .click();
      verLaU();
      await asentar(fixture);
      expect(llevadas).toEqual(['2']);
      expect(texto(raiz().querySelector('[data-pagina]'))).toBe('Página 2 de 3');

      // Tras desplazarse, pedir otra vez la misma hoja vuelve a llevar a ella.
      verLaU();
      await asentar(fixture);
      expect(llevadas).toEqual(['2', '2']);
      // En un contenedor estrecho, pasa a la mitad del PDF.
      expect(raiz().querySelector('[data-mitad-datos]')!.classList).toContain('@max-4xl:hidden');
      expect(raiz().querySelector('[data-mitad-pdf]')!.classList).not.toContain('@max-4xl:hidden');
      // Ninguna petición del PDF: es el archivo escogido.
      http.expectNone((p) => p.url.includes('/certificates/'));
    });

    it('«Datos | PDF» alterna las dos mitades, medido por el contenedor y no por la pantalla (R23)', async () => {
      await abrir();
      await leer();

      expect(dialogo().classList).toContain('@container');
      const datos = raiz().querySelector('[data-mitad-datos]')!;
      const mitadPdf = raiz().querySelector('[data-mitad-pdf]')!;
      expect(datos.classList).not.toContain('@max-4xl:hidden');
      expect(mitadPdf.classList).toContain('@max-4xl:hidden');
      expect(raiz().querySelector('[data-datos-o-pdf]')!.parentElement!.classList).toContain(
        '@4xl:hidden',
      );
      // Nada de lo que cambia de forma mira la pantalla.
      for (const el of [datos, mitadPdf]) {
        expect([...el.classList].filter((c) => /^(sm|md|lg|xl):/.test(c))).toEqual([]);
      }

      botonDe(raiz().querySelector('[data-datos-o-pdf]')!, 'PDF').click();
      await asentar(fixture);
      expect(datos.classList).toContain('@max-4xl:hidden');
      expect(mitadPdf.classList).not.toContain('@max-4xl:hidden');
      expect(botonDe(raiz(), 'PDF').getAttribute('aria-pressed')).toBe('true');
    });

    it('la nota de una unidad se muestra: sin número legible no propone U, y con puntos mezclados marca dudosa la mayor absoluta', async () => {
      await abrir();
      await leer(
        lectura({
          propuesta: {
            ...PROPUESTA,
            resolucion: { valor: '0,1 °C', pagina: 1, dudoso: false },
            incertidumbres: [
              {
                ...PROPUESTA.incertidumbres![0],
                incertidumbre: null,
                factorCobertura: null,
                pagina: null,
                punto: null,
                dudoso: true,
                nota: 'No se pudo leer el número de ningún punto',
              },
              {
                ...PROPUESTA.incertidumbres![1],
                dudoso: true,
                nota: 'Algunos puntos vienen como porcentaje de la lectura',
              },
            ],
          },
        }),
      );
      await escribir('certificado-vencimientoCertificado', '2027-11-12');

      const [sinNumero, mezclada] = raiz().querySelectorAll('[data-fila]');
      // Sin «·» delante: no hay puntos que contar ni página.
      expect(texto(sinNumero.querySelector('[data-de-donde]'))).toBe(
        'REVISE No se pudo leer el número de ningún punto Ya la comparé y está bien',
      );
      expect(sinNumero.querySelector<HTMLInputElement>('[id^="certificado-u-"]')!.value).toBe('');
      expect(texto(mezclada.querySelector('[data-de-donde]'))).toBe(
        'REVISE La mayor de 4 puntos: punto 80 %HR · Algunos puntos vienen como porcentaje de la lectura · pág. 2 · Ver en el PDF: U de %HR Ya la comparé y está bien',
      );
      expect(estado()).toBe(
        'Faltan 4 cosas para guardar: escribir la U de °C, escribir el k de °C, revisar la U de °C y revisar la U de %HR.',
      );
    });

    it('lo que el contrato deja opcional no deja frases a medias', async () => {
      await abrir(true, {
        ...PATRON,
        serie: undefined,
        certificado: undefined,
        certificadoPdf: null,
      });
      expect(texto(raiz().querySelector('[data-del-patron]'))).toBe(
        'Patrón · Termohigrómetro de ejemplo',
      );
      await leer(
        lectura({
          archivo: { huella: 'a'.repeat(64), nombre: 'c.pdf' },
          propuesta: {
            ...PROPUESTA,
            resolucion: { valor: '0,1 °C', pagina: 1, dudoso: false },
            incertidumbres: [{ ...PROPUESTA.incertidumbres![0], idUnidad: null, unidadLeida: '' }],
          },
        }),
      );

      expect(texto(raiz().querySelector('[data-pagina]'))).toBe('');
      raiz()
        .querySelector<HTMLButtonElement>('[data-dato="certificado"] [data-ver-en-pdf]')!
        .click();
      await asentar(fixture);
      expect(texto(raiz().querySelector('[data-pagina]'))).toBe('Página 1');
      expect(texto(raiz().querySelector('[data-de-donde]'))).toContain(
        'No se reconoció la unidad del certificado: escójala.',
      );
      expect(texto(raiz().querySelector('[data-de-donde]'))).not.toContain('«»');

      await escribir(raiz().querySelector('[data-fila="0"] select')!.id, ID_CELSIUS);
      await escribir('certificado-vencimientoCertificado', '2027-11-12');
      await pulsar('Guardar');
      await responderA(fixture, http, URL_CONFIRMAR, PATRON);
      expect(texto(raiz().querySelector('[data-resumen] li:nth-child(3)'))).toBe(
        'El certificado anterior pasó a «Certificados anteriores».',
      );
    });

    it('lo que vino de la IA se pinta como texto, nunca como HTML (R22)', async () => {
      await abrir();
      await leer(
        lectura({
          propuesta: {
            ...PROPUESTA,
            rango: { valor: '<b>10 a 50</b>', pagina: 1, dudoso: false },
            incertidumbres: [
              {
                ...PROPUESTA.incertidumbres![0],
                idUnidad: null,
                unidadLeida: '<img src=x onerror="alert(1)">',
                punto: '<script>alert(2)</script>',
                nota: '<i>relativa</i>',
              },
            ],
          },
        }),
      );

      expect(
        raiz().querySelector(
          '[data-mitad-datos] img, [data-mitad-datos] script, [data-mitad-datos] i',
        ),
      ).toBeNull();
      expect(raiz().querySelector('[data-mitad-datos] b:not([data-unidad])')?.textContent).not.toBe(
        '10 a 50',
      );
      expect(campo('rango').value).toBe('<b>10 a 50</b>');
      const dondeSalio = texto(raiz().querySelector('[data-de-donde]'));
      expect(dondeSalio).toContain('El certificado dice «<img src=x onerror="alert(1)">»');
      expect(dondeSalio).toContain('punto <script>alert(2)</script>');
      expect(texto(raiz().querySelector('[data-nota]'))).toBe('<i>relativa</i>');
    });
  });

  describe('lo que puede salir mal', () => {
    it('el servicio no respondió: lo dice, ofrece reintentar y escribir a mano', async () => {
      await abrir();
      await leer(lectura({ estado: 'FALLIDA', motivo: 'SERVICIO_NO_RESPONDE', propuesta: null }));

      expect(texto(raiz().querySelector('[role="alert"][data-fallo-lectura]'))).toBe(
        'No se pudo leer el certificado. El servicio de lectura no respondió. El patrón no cambió.',
      );
      // El PDF sí quedó en el servidor (D11): no se dice que nada se guardó.
      expect(texto(dialogo())).toContain(
        'Puede intentarlo de nuevo o escribir los datos a mano, con el PDF al lado.',
      );
      expect(texto(dialogo())).not.toContain('nada se guardó');
      esperarPieDeTinta(dialogo(), {
        principal: 'Reintentar',
        claros: ['Escribir a mano'],
        iconos: { 'Escribir a mano': 'lapiz', Reintentar: 'repetir' },
      });

      await pulsar('Reintentar');
      await responderA(
        fixture,
        http,
        URL_LEER,
        lectura({ estado: 'FALLIDA', motivo: 'SERVICIO_NO_RESPONDE', propuesta: null, id: 'lec2' }),
        CREADO,
      );
      await pulsar('Escribir a mano');
      await responderALasUnidades(fixture, http);

      expect(raiz().querySelector('[data-a-mano]')).not.toBeNull();
      expect(campo('certificado').value).toBe('LE-2025-0398');
      expect(estado()).toBe('Todo listo para guardar.');

      await pulsar('Guardar');
      const peticion = http.expectOne(URL_CONFIRMAR);
      // A mano no hay serie leída: no se pide confirmarla (R8).
      expect(peticion.request.body).toEqual(
        expect.objectContaining({ idLectura: 'lec2', serieConfirmada: false, incertidumbres: [] }),
      );
      peticion.flush(PATRON);
      await asentar(fixture);
    });

    it('no es un certificado: no propone nada y ofrece escoger otro PDF', async () => {
      await abrir();
      await leer(lectura({ estado: 'FALLIDA', motivo: 'NO_ES_CERTIFICADO', propuesta: null }));

      expect(texto(raiz().querySelector('[data-fallo-lectura]'))).toBe(
        'No se encontraron datos de calibración en el archivo. Puede ser otro documento, o un escaneo que no se alcanza a leer. El patrón no cambió.',
      );
      expect(texto(dialogo())).toContain('No se propone ningún dato: nada se inventa.');

      await pulsar('Escoger otro PDF');
      expect(raiz().querySelector('[data-soltar]')).not.toBeNull();
      expect(raiz().querySelector('[data-archivo]')).toBeNull();
    });

    it('si el PDF no se pudo revisar ahora (503 040), conserva el archivo y dice cuándo volver a intentar', async () => {
      await abrir();
      await escoger(pdf());
      await pulsar('Leer certificado');
      http.expectOne(URL_LEER).flush(
        {
          code: 'ERR_EQUIPMENT_040',
          message: 'El certificado no se pudo revisar ahora; inténtelo de nuevo en un momento.',
        },
        { status: 503, statusText: 'Service Unavailable', headers: { 'Retry-After': '20' } },
      );
      await asentar(fixture);

      expect(texto(raiz().querySelector('[data-fallo-subida]'))).toBe(
        'El certificado no se pudo revisar ahora. Vuelva a intentarlo en unos 20 segundos. El archivo sigue aquí.',
      );
      expect(texto(raiz().querySelector('[data-nombre-archivo]'))).toBe(
        'certificado-TH-0000-2026.pdf',
      );

      // «Reintentar» lo vuelve a mandar, el mismo.
      await pulsar('Reintentar');
      await responderA(fixture, http, URL_LEER, lectura(), CREADO);
      await responderALasUnidades(fixture, http);
      expect(raiz().querySelector('[data-faltan]')).not.toBeNull();
    });

    it('si el PDF no se pudo revisar ahora y el servidor no dice cuándo, «en un momento»', async () => {
      await abrir();
      await escoger(pdf());
      await pulsar('Leer certificado');
      await responderA(
        fixture,
        http,
        URL_LEER,
        { code: 'ERR_EQUIPMENT_040' },
        {
          status: 503,
          statusText: 'Service Unavailable',
        },
      );

      expect(texto(raiz().querySelector('[data-fallo-subida]'))).toBe(
        'El certificado no se pudo revisar ahora. Vuelva a intentarlo en un momento. El archivo sigue aquí.',
      );
      expect(raiz().querySelector('[data-archivo]')).not.toBeNull();
      botonDe(dialogo(), 'Reintentar');
    });

    it('el servidor no acepta el archivo: lo dice y hay que escoger otro', async () => {
      await abrir();
      await escoger(pdf());
      await pulsar('Leer certificado');
      await responderA(
        fixture,
        http,
        URL_LEER,
        { code: 'ERR_EQUIPMENT_031' },
        {
          status: 400,
          statusText: 'Bad Request',
        },
      );

      expect(texto(raiz().querySelector('[data-fallo-subida]'))).toBe(
        'El archivo no es un PDF que se pueda leer: puede estar dañado o protegido con contraseña. Escoja otro.',
      );
      expect(raiz().querySelector('[data-archivo]')).toBeNull();
      expect(botonDe(dialogo(), 'Leer certificado')).toBeTruthy();
    });

    it('si al servidor le quitaron la clave (034), lo vuelve a preguntar y ofrece subir el PDF sin leerlo', async () => {
      await abrir();
      const cache = TestBed.inject(QueryClient);
      const disponibilidad = ['certificado-de-patron', 'disponibilidad'];
      cache.setQueryDefaults(disponibilidad, { gcTime: Infinity });
      cache.setQueryData(disponibilidad, { lecturaDisponible: true });
      await escoger(pdf());
      await pulsar('Leer certificado');
      await responderA(
        fixture,
        http,
        URL_LEER,
        { code: 'ERR_EQUIPMENT_034' },
        {
          status: 409,
          statusText: 'Conflict',
        },
      );

      expect(cache.getQueryState(disponibilidad)?.isInvalidated).toBe(true);
      const aviso = raiz().querySelector('[data-fallo-subida]')!;
      expect(texto(aviso)).toBe(
        'Este servidor no tiene clave para leer certificados: suba el PDF y escriba los datos a mano. Subir el PDF',
      );
      esperarIconos(aviso as HTMLElement, { 'Subir el PDF': 'subir' });

      botonDe(aviso, 'Subir el PDF').click();
      await asentar(fixture);
      await responderA(
        fixture,
        http,
        URL_SUBIR,
        lectura({ estado: 'SUBIDA', propuesta: null }),
        CREADO,
      );
      await responderALasUnidades(fixture, http);
      expect(raiz().querySelector('[data-a-mano]')).not.toBeNull();
    });

    it('sin respuesta del servidor conserva el archivo y ofrece reintentar', async () => {
      await abrir();
      await escoger(pdf());
      await pulsar('Leer certificado');
      await responderA(fixture, http, URL_LEER, null, { status: 503, statusText: 'Unavailable' });

      expect(texto(raiz().querySelector('[data-fallo-subida]'))).toBe(
        'No se pudo completar la operación. Intente de nuevo. El archivo sigue aquí.',
      );
      expect(texto(raiz().querySelector('[data-nombre-archivo]'))).toBe(
        'certificado-TH-0000-2026.pdf',
      );

      await pulsar('Reintentar');
      await responderA(fixture, http, URL_LEER, lectura(), CREADO);
      await responderALasUnidades(fixture, http);
      expect(raiz().querySelector('[data-faltan]')).not.toBeNull();
    });

    it.each([
      ['el servidor, con su código', { code: 'ERR_EQUIPMENT_033' }],
      ['un proxy, sin código', '<html><body>413 Request Entity Too Large</body></html>'],
    ])('un 413 de %s no se ofrece reintentar: volver a enviarlo daría lo mismo (R21)', async (_, cuerpo) => {
      await abrir();
      await escoger(pdf());
      await pulsar('Leer certificado');
      http.expectOne(URL_LEER).flush(cuerpo, { status: 413, statusText: 'Payload Too Large' });
      await asentar(fixture);

      const pie = [...dialogo().querySelectorAll('button')].map((b) => texto(b));
      expect(pie).not.toContain('Reintentar');
      expect(texto(raiz().querySelector('[data-fallo-subida]'))).not.toContain('sigue aquí');
    });

    it('el tope de lecturas por hora dice cuándo volver a intentar', async () => {
      await abrir();
      await escoger(pdf());
      await pulsar('Leer certificado');
      http
        .expectOne(URL_LEER)
        .flush(
          { code: 'ERR_EQUIPMENT_035' },
          { status: 429, statusText: 'Too Many Requests', headers: { 'Retry-After': '600' } },
        );
      await asentar(fixture);

      expect(texto(raiz().querySelector('[data-fallo-subida]'))).toBe(
        'Ya se leyeron muchos certificados en la última hora. Vuelva a intentarlo en 10 minutos: el archivo sigue aquí.',
      );
      botonDe(dialogo(), 'Reintentar');
    });

    it.each([
      ['la validación de la petición', 'ERR_INVALID_DATA_002'],
      ['una regla del módulo', 'ERR_EQUIPMENT_007'],
    ])(
      'guardar: datos que el servidor no acepta por %s se explican, y no ofrecen reintentar',
      async (_, code) => {
        await abrir();
        await leer();
        await escribir('certificado-vencimientoCertificado', '2027-11-12');
        await marcar(raiz().querySelector('[data-dato="resolucion"] [data-comparado]')!);

        await pulsar('Guardar');
        await responderA(
          fixture,
          http,
          URL_CONFIRMAR,
          { code, message: 'Invalid data', details: [] },
          {
            status: 400,
            statusText: 'Bad Request',
          },
        );

        expect(texto(raiz().querySelector('[data-fallo-guardar]'))).toBe(
          'El servidor no aceptó los datos del certificado. Revise que la calibración no sea posterior al vencimiento, que cada U sea mayor que cero con k desde 1 y una sola por unidad, y que ningún dato sea demasiado largo.',
        );
        expect(guardados).toEqual([]);
        // Una decisión del servidor no cambió nada: no hay que volver a pedir el patrón.
        expect(inciertos).toBe(0);
      },
    );

    it('guardar: una decisión del servidor se dice; sin respuesta, lo escrito sigue y se vuelve a pulsar', async () => {
      await abrir();
      await leer();
      await escribir('certificado-vencimientoCertificado', '2027-11-12');
      await marcar(raiz().querySelector('[data-dato="resolucion"] [data-comparado]')!);

      await pulsar('Guardar');
      await responderA(
        fixture,
        http,
        URL_CONFIRMAR,
        { code: 'ERR_EQUIPMENT_037' },
        {
          status: 409,
          statusText: 'Conflict',
        },
      );
      expect(texto(raiz().querySelector('[role="alert"][data-fallo-guardar]'))).toBe(
        'Este certificado ya se guardó. Cierre la ventana para ver cómo quedó el patrón.',
      );
      // La línea de estado es hermana del aviso, justo después, y no está dentro; los dos, fuera de lo
      // que se desplaza y justo encima del pie.
      expect(raiz().querySelector('[data-fallo-guardar]')!.nextElementSibling).toBe(
        raiz().querySelector('[data-faltan]'),
      );
      expect(raiz().querySelector('[data-faltan]')!.nextElementSibling!.classList).toContain(
        'pie-de-ventana',
      );
      expect(
        raiz().querySelector('[data-fallo-guardar]')!.closest('[data-mitad-datos]'),
      ).toBeNull();
      expect(
        raiz()
          .querySelector('[data-fallo-guardar]')!
          .closest('.overflow-y-auto:not([data-fallo-guardar])'),
      ).toBeNull();
      // 037: ya estaba guardado; quien abrió la ventana tiene que volver a pedir el patrón.
      expect(inciertos).toBe(1);

      await pulsar('Guardar');
      await responderA(fixture, http, URL_CONFIRMAR, null, { status: 0, statusText: 'Unknown' });
      expect(texto(raiz().querySelector('[data-fallo-guardar]'))).toBe(
        'No se pudo completar la operación. Intente de nuevo. Lo escrito sigue aquí: vuelva a pulsar «Guardar».',
      );
      expect(campo('vencimientoCertificado').value).toBe('2027-11-12');
      expect(guardados).toEqual([]);
      // Sin respuesta tampoco se sabe cómo quedó.
      expect(inciertos).toBe(2);
    });
  });

  describe('casos límite (QA, ronda completa 2)', () => {
    /** Escoge el PDF, pide leerlo y el servidor responde {@code status} con su Retry-After. */
    async function fallarAlLeer(status: number, code: string, retryAfter: string): Promise<void> {
      await escoger(pdf());
      await pulsar('Leer certificado');
      http
        .expectOne(URL_LEER)
        .flush({ code }, { status, statusText: 'Ocupado', headers: { 'Retry-After': retryAfter } });
      await asentar(fixture);
    }
    const falloDeSubida = () => texto(raiz().querySelector('[data-fallo-subida]'));

    it('un k de exactamente 1 se guarda; uno de 0,99 no', async () => {
      await abrir();
      await leer(
        lectura({
          propuesta: { ...PROPUESTA, resolucion: { valor: '0,1 °C', pagina: 1, dudoso: false } },
        }),
      );
      await escribir('certificado-vencimientoCertificado', '2027-11-12');
      const k = raiz().querySelector('[data-fila="0"] [id^="certificado-k-"]')!.id;

      await escribir(k, '1');
      expect(estado()).toBe('Todo listo para guardar.');

      await escribir(k, '0,99');
      expect(estado()).toBe('Falta 1 cosa para guardar: el k de °C es desde 1.');
    });

    it.each([
      ['0', 'en un momento'],
      ['59', 'en unos 59 segundos'],
      ['60', 'en un minuto'],
      ['150', 'en unos 3 minutos'],
      ['600', 'en unos 10 minutos'],
    ])('503 040 con Retry-After %s dice «%s»', async (retryAfter, cuando) => {
      await abrir();
      await fallarAlLeer(503, 'ERR_EQUIPMENT_040', retryAfter);

      expect(falloDeSubida()).toBe(
        `El certificado no se pudo revisar ahora. Vuelva a intentarlo ${cuando}. El archivo sigue aquí.`,
      );
    });

    it.each([
      ['90', '2 minutos'],
      ['30', '1 minuto'],
      ['61', '2 minutos'],
    ])(
      '429 con Retry-After %s cuenta los minutos hacia arriba: «%s»',
      async (retryAfter, cuando) => {
        await abrir();
        await fallarAlLeer(429, 'ERR_EQUIPMENT_035', retryAfter);

        expect(falloDeSubida()).toBe(
          `Ya se leyeron muchos certificados en la última hora. Vuelva a intentarlo en ${cuando}: el archivo sigue aquí.`,
        );
      },
    );

    it('un 429 sin Retry-After dice «más tarde», y no «en un momento» como el 040', async () => {
      await abrir();
      await escoger(pdf());
      await pulsar('Leer certificado');
      http
        .expectOne(URL_LEER)
        .flush({ code: 'ERR_EQUIPMENT_035' }, { status: 429, statusText: 'Too Many Requests' });
      await asentar(fixture);

      expect(falloDeSubida()).toBe(
        'Ya se leyeron muchos certificados en la última hora. Vuelva a intentarlo más tarde: el archivo sigue aquí.',
      );
    });

    it('subido sin leer, nada de una propuesta se pinta aunque el servidor la mandara (R20)', async () => {
      await abrir(false);
      await escoger(pdf());
      await pulsar('Subir el PDF');
      await responderA(
        fixture,
        http,
        URL_SUBIR,
        lectura({
          estado: 'SUBIDA',
          propuesta: { ...PROPUESTA, serie: { valor: 'OTRA-9999', pagina: 1, coincide: false } },
        }),
        CREADO,
      );
      await responderALasUnidades(fixture, http);

      expect(raiz().querySelector('[data-a-mano]')).not.toBeNull();
      expect(campo('certificado').value).toBe('LE-2025-0398');
      expect(raiz().querySelector('[data-ver-en-pdf]')).toBeNull();
      expect(raiz().querySelector('[id$="-nota"]')).toBeNull();
      expect(raiz().querySelector('[data-revise]')).toBeNull();
      expect(raiz().querySelector('[data-serie]')).toBeNull();
      expect(estado()).toBe('Todo listo para guardar.');
    });

    it('lo que había antes dice cada U de hoy con su k', async () => {
      await abrir(true, {
        ...PATRON,
        incertidumbres: [{ idUnidad: ID_CELSIUS, incertidumbre: 0.25, factorCobertura: 2 }],
      });
      await leer();

      expect(texto(raiz().querySelector('[data-antes]'))).toContain('0,25 (k = 2)');
    });

    it('dos filas de la misma unidad no se guardan: hay que quitar una', async () => {
      await abrir();
      await leer(
        lectura({
          propuesta: {
            ...PROPUESTA,
            resolucion: { valor: '0,1 °C', pagina: 1, dudoso: false },
            incertidumbres: [
              PROPUESTA.incertidumbres![0],
              { ...PROPUESTA.incertidumbres![0], incertidumbre: 0.4, punto: '10 °C' },
            ],
          },
        }),
      );
      await escribir('certificado-vencimientoCertificado', '2027-11-12');

      expect(estado()).toBe('Falta 1 cosa para guardar: quitar una de las dos filas de °C.');
      expect(guardar().getAttribute('aria-disabled')).toBe('true');
    });

    it('pulsar «Guardar» otra vez mientras guarda no manda una segunda confirmación', async () => {
      await abrir();
      await leer();
      await escribir('certificado-vencimientoCertificado', '2027-11-12');
      await marcar(raiz().querySelector('[data-dato="resolucion"] [data-comparado]')!);

      guardar().click();
      await asentar(fixture);
      guardar().click();
      await asentar(fixture);

      // expectOne falla si salieron dos (responderA contestaría la primera y se tragaría la otra).
      http.expectOne(URL_CONFIRMAR).flush(PATRON);
      await asentar(fixture);
      expect(raiz().querySelector('[data-guardado]')).not.toBeNull();
    });

    it('si la ventana se destruye mientras lee, la petición se corta', async () => {
      await abrir();
      await escoger(pdf());
      await pulsar('Leer certificado');
      const peticion = http.expectOne(URL_LEER);

      fixture.destroy();

      expect(peticion.cancelled).toBe(true);
    });

    it('un archivo vacío no se escoge, y lo dice', async () => {
      await abrir();
      await escoger(pdf('vacio.pdf', 0));

      expect(texto(raiz().querySelector('[data-aviso-archivo]'))).toBe(
        'Ese archivo está vacío: escoja el PDF del certificado.',
      );
      expect(raiz().querySelector('[data-archivo]')).toBeNull();
    });

    it('si el servidor perdió la clave (034) y se sube sin leer, el paso se llama «Escribir los datos»', async () => {
      await abrir();
      await escoger(pdf());
      await pulsar('Leer certificado');
      await responderA(
        fixture,
        http,
        URL_LEER,
        { code: 'ERR_EQUIPMENT_034' },
        { status: 409, statusText: 'Conflict' },
      );
      botonDe(raiz().querySelector<HTMLElement>('[data-fallo-subida]')!, 'Subir el PDF').click();
      await asentar(fixture);
      await responderA(
        fixture,
        http,
        URL_SUBIR,
        lectura({ estado: 'SUBIDA', propuesta: null }),
        CREADO,
      );
      await responderALasUnidades(fixture, http);

      expect(texto(raiz().querySelector('[aria-current="step"]'))).toContain('Escribir los datos');
    });

    it('un archivo que el servidor no puede abrir (032) tampoco se vuelve a ofrecer', async () => {
      await abrir();
      await escoger(pdf());
      await pulsar('Leer certificado');
      await responderA(
        fixture,
        http,
        URL_LEER,
        { code: 'ERR_EQUIPMENT_032' },
        { status: 400, statusText: 'Bad Request' },
      );

      expect(raiz().querySelector('[data-archivo]')).toBeNull();
      expect(botonDe(dialogo(), 'Leer certificado')).toBeTruthy();
    });

    it('un dato dudoso sin valor queda vacío para escribirlo, no se rellena con lo de hoy', async () => {
      await abrir();
      await leer(
        lectura({
          propuesta: { ...PROPUESTA, rango: { valor: null, pagina: 1, dudoso: true } },
        }),
      );

      expect(campo('rango').value).toBe('');
    });

    it('a mano, las filas son las U de hoy del patrón', async () => {
      await abrir(true, {
        ...PATRON,
        incertidumbres: [{ idUnidad: ID_CELSIUS, incertidumbre: 0.25, factorCobertura: 2 }],
      });
      await leer(lectura({ estado: 'FALLIDA', motivo: 'SERVICIO_NO_RESPONDE', propuesta: null }));
      await pulsar('Escribir a mano');
      await responderALasUnidades(fixture, http);

      expect(raiz().querySelectorAll('[data-fila]')).toHaveLength(1);
      expect(filaU().value).toBe('0,25');
    });

    it('volver a leer olvida lo comparado y la serie confirmada: se revisan otra vez', async () => {
      const otraSerie = lectura({
        propuesta: { ...PROPUESTA, serie: { valor: 'TH-9999', pagina: 1, coincide: false } },
      });
      await abrir();
      await leer(otraSerie);
      await escribir('certificado-vencimientoCertificado', '2027-11-12');
      const antes = estado();
      await marcar(raiz().querySelector('[data-dato="resolucion"] [data-comparado]')!);
      await marcar(raiz().querySelector('[data-confirmar-serie]')!);
      expect(estado()).toBe('Todo listo para guardar.');

      // Con otra serie, el pie ofrece «Escoger otro PDF» en vez de «Atrás».
      await pulsar('Escoger otro PDF');
      await escoger(pdf());
      await pulsar('Leer certificado');
      await responderA(fixture, http, URL_LEER, otraSerie, CREADO);
      await escribir('certificado-vencimientoCertificado', '2027-11-12');

      expect(estado()).toBe(antes);
      expect(
        raiz().querySelector<HTMLInputElement>('[data-confirmar-serie] input[type="checkbox"]')!
          .checked,
      ).toBe(false);
    });

    it('«Ya la comparé» se puede desmarcar, y el dato vuelve a pedir revisión', async () => {
      await abrir();
      await leer();
      await escribir('certificado-vencimientoCertificado', '2027-11-12');
      const antes = estado();
      const comparado = raiz().querySelector('[data-dato="resolucion"] [data-comparado]')!;

      await marcar(comparado);
      expect(estado()).toBe('Todo listo para guardar.');
      await marcar(comparado);
      expect(estado()).toBe(antes);
    });

    it('una fila añadida nace con k = 2', async () => {
      await abrir();
      await leer();
      await pulsar('Añadir una unidad');

      const tercera = raiz().querySelectorAll('[data-fila]')[2];
      expect(tercera.querySelector<HTMLInputElement>('[id^="certificado-k-"]')!.value).toBe('2');
    });

    it('el número del certificado viaja sin los espacios de alrededor', async () => {
      await abrir();
      await leer();
      await escribir('certificado-vencimientoCertificado', '2027-11-12');
      await marcar(raiz().querySelector('[data-dato="resolucion"] [data-comparado]')!);
      await escribir('certificado-certificado', '  LE-2026-0500  ');

      await pulsar('Guardar');
      const peticion = http.expectOne(URL_CONFIRMAR);
      expect(peticion.request.body.certificado).toBe('LE-2026-0500');
      peticion.flush(PATRON);
      await asentar(fixture);
    });

    it('a mano y sin ninguna U, el resumen dice que no hay incertidumbres declaradas', async () => {
      await abrir();
      await leer(lectura({ estado: 'FALLIDA', motivo: 'SERVICIO_NO_RESPONDE', propuesta: null }));
      await pulsar('Escribir a mano');
      await responderALasUnidades(fixture, http);

      await pulsar('Guardar');
      await responderA(fixture, http, URL_CONFIRMAR, PATRON);

      expect(texto(raiz().querySelector('[data-resumen]'))).toContain(
        'Sin incertidumbres declaradas.',
      );
    });

    it('el foco queda atrapado en la ventana: las dos anclas de la trampa la rodean', async () => {
      await abrir();

      const anclas = raiz().querySelectorAll('.cdk-focus-trap-anchor');
      expect(anclas).toHaveLength(2);
      expect(anclas[0].nextElementSibling).toBe(dialogo());
      expect(anclas[1].previousElementSibling).toBe(dialogo());
    });

    it('el selector de archivos solo ofrece PDF, también el de «Escoger otro»', async () => {
      await abrir();
      const accept = () => raiz().querySelector('#certificado-archivo')!.getAttribute('accept');
      expect(accept()).toBe('application/pdf,.pdf');

      await escoger(pdf());
      expect(raiz().querySelector('[data-archivo]')).not.toBeNull();
      expect(accept()).toBe('application/pdf,.pdf');
    });

    it('mientras lee dice cuánto suele tardar', async () => {
      await abrir();
      await escoger(pdf());
      await pulsar('Leer certificado');
      expect(texto(dialogo())).toContain('Suele tardar menos de un minuto.');
      await responderA(fixture, http, URL_LEER, lectura(), CREADO);
      await responderALasUnidades(fixture, http);
    });

    it('el vencimiento nunca se toma de la propuesta, aunque el servidor lo mandara', async () => {
      await abrir();
      await leer(
        lectura({
          propuesta: {
            ...PROPUESTA,
            vencimientoCertificado: { valor: '2030-01-01', pagina: 1, dudoso: true },
          } as PropuestaDeCertificado,
        }),
      );

      expect(campo('vencimientoCertificado').value).toBe('');
      expect(nota('vencimientoCertificado')).toBe('No viene en el certificado: escríbala.');
      expect(raiz().querySelector('[data-dato="vencimientoCertificado"] [data-revise]')).toBeNull();
    });
  });

  describe('la ventana', () => {
    it('al abrirse, el foco va a la equis; Escape la cierra sin nada en curso', async () => {
      await abrir();

      expect(document.activeElement).toBe(raiz().querySelector('[data-cerrar]'));
      dialogo().dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
      expect(cerrada).toBe(1);
    });

    it('al cerrar no queda el archivo en memoria: su dirección local se libera, también al cambiar de archivo (R24)', async () => {
      await abrir();
      await escoger(pdf('uno.pdf'));
      await escoger(new File(['%PDF-1.7'], 'dos.pdf', { type: 'text/html' }));

      expect(creadas).toEqual(['blob:prueba/1', 'blob:prueba/2']);
      // La vista previa es un PDF aunque el navegador declare otro tipo para el archivo.
      expect(blobs.map((blob) => blob.type)).toEqual(['application/pdf', 'application/pdf']);
      expect(liberadas).toEqual(['blob:prueba/1']);

      fixture.destroy();
      expect(liberadas).toEqual(['blob:prueba/1', 'blob:prueba/2']);
    });
  });
});

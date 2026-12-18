import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { proveerApiSimulado } from '../../../testing/entorno';
import { proveerSesionFalsa } from '../../../testing/keycloak-falso';
import { asentar, atenderRefresco, elegirEnBuscador, responderA } from '../../../testing/pantalla';
import { Empresa } from './empresa';

const URL = 'http://localhost:8081/v1/api/company';
const URL_CIUDADES = 'http://localhost:8081/v1/api/cities';
const BOGOTA = 'c0000000-0000-0000-0000-000000000001';
const LIMA = 'c0000000-0000-0000-0000-000000000002';
const CIUDADES = [
  { id: BOGOTA, nombre: 'Bogotá', idPais: 'co', estadoActivo: true },
  { id: LIMA, nombre: 'Lima', idPais: 'pe', estadoActivo: true },
];
const LOGO = 'data:image/png;base64,iVBORw0KGgo=';
const EMPRESA = {
  id: 'e1',
  nombre: 'Servicios Biomédicos de Ejemplo S.A.S.',
  nit: '900.000.000-0',
  direccion: 'Calle 1 # 2-3',
  idCiudad: BOGOTA,
  telefonos: ['601 000 0000', '601 000 0001'],
  movil: '300 000 0000',
  correo: 'ejemplo@ejemplo.test',
  garantia: 'La garantía cubre cinco días.',
  aclaracion: 'Aclaración del proceso.',
  aclaracionCalibracion: 'Resultados válidos para las condiciones del día de la calibración.',
  codigoHojaDeVida: 'FT-001',
  codigoInforme: 'FT-002',
  logo: LOGO,
};

/**
 * Lo que el rediseño de Empresa (2026-12-18, cambio 6) no podía cambiar, escrito para que pase igual en la
 * pantalla de antes y en la nueva (QA la corrió contra las dos): el cuerpo del PATCH byte a byte, los
 * límites de cada campo, las tres llamadas del logo y lo que ve quien no tiene company.write. Por eso el
 * botón se busca por «Guardar…» y no por su texto entero, que sí cambió («Guardar datos» → «Guardar cambios»).
 */
describe('Empresa: lo que el rediseño no cambia', () => {
  let fixture: ComponentFixture<Empresa>;
  let http: HttpTestingController;

  function montar(autoridades: readonly string[] = ['company.read', 'company.write']): void {
    TestBed.configureTestingModule({
      providers: [...proveerApiSimulado(), ...proveerSesionFalsa({ autoridades })],
    });
    fixture = TestBed.createComponent(Empresa);
    http = TestBed.inject(HttpTestingController);
  }

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const control = (id: string) =>
    raiz().querySelector<HTMLInputElement | HTMLTextAreaElement>(`#empresa-${id}`)!;
  const escribir = (id: string, valor: string) => {
    control(id).value = valor;
    control(id).dispatchEvent(new Event('input'));
  };
  const guardar = () =>
    [...raiz().querySelectorAll('button')].find((b) =>
      b.textContent?.trim().startsWith('Guardar'),
    ) as HTMLButtonElement | undefined;

  async function abrir(empresa: object = EMPRESA): Promise<void> {
    fixture.detectChanges();
    await responderA(fixture, http, URL, empresa);
    await responderA(fixture, http, URL_CIUDADES, CIUDADES);
  }

  async function guardarYLeerCuerpo(): Promise<string> {
    guardar()!.click();
    await asentar(fixture);
    const peticion = http.expectOne({ method: 'PATCH', url: URL });
    const cuerpo = JSON.stringify(peticion.request.body);
    peticion.flush(EMPRESA);
    await asentar(fixture);
    await atenderRefresco(fixture, http, URL, EMPRESA);

    return cuerpo;
  }

  it('el PATCH con todo reescrito, con espacios y la otra ciudad, sale byte a byte como antes', async () => {
    montar();
    await abrir();
    escribir('nombre', '  Otra Empresa de Ejemplo  ');
    escribir('nit', ' 800.111.222-3 ');
    escribir('direccion', ' Carrera 9 # 8-7 ');
    escribir('telefonos', ' 601 1 , , 601 2,601 3 ');
    escribir('movil', ' 310 1 ');
    escribir('correo', ' otra@ejemplo.test ');
    escribir('garantia', '  Garantía nueva.  ');
    escribir('aclaracion', ' Aclaración nueva. ');
    escribir('aclaracionCalibracion', ' Calibración nueva. ');
    escribir('codigoHojaDeVida', ' HV-9 ');
    escribir('codigoInforme', ' IT-9 ');
    await elegirEnBuscador(fixture, 'empresa-ciudad', 'Lima');
    await asentar(fixture);

    expect(await guardarYLeerCuerpo()).toBe(
      '{"nombre":"Otra Empresa de Ejemplo","nit":"800.111.222-3","direccion":"Carrera 9 # 8-7",' +
        `"idCiudad":"${LIMA}","telefonos":["601 1","601 2","601 3"],"movil":"310 1",` +
        '"correo":"otra@ejemplo.test","garantia":"Garantía nueva.","aclaracion":"Aclaración nueva.",' +
        '"aclaracionCalibracion":"Calibración nueva.","codigoHojaDeVida":"HV-9","codigoInforme":"IT-9"}',
    );
  });

  it('el PATCH con todo lo opcional vaciado sale byte a byte como antes', async () => {
    montar();
    await abrir();
    for (const id of [
      'nit',
      'direccion',
      'telefonos',
      'movil',
      'correo',
      'garantia',
      'aclaracion',
      'aclaracionCalibracion',
      'codigoHojaDeVida',
      'codigoInforme',
    ]) {
      escribir(id, '   ');
    }
    await asentar(fixture);

    // La ciudad elegida se queda: el campo de búsqueda no se vacía escribiendo espacios en los otros.
    expect(await guardarYLeerCuerpo()).toBe(
      `{"nombre":"Servicios Biomédicos de Ejemplo S.A.S.","idCiudad":"${BOGOTA}","telefonos":[]}`,
    );
  });

  it('sin tocar nada, guardar manda lo mismo que estaba guardado', async () => {
    montar();
    await abrir();

    expect(await guardarYLeerCuerpo()).toBe(
      '{"nombre":"Servicios Biomédicos de Ejemplo S.A.S.","nit":"900.000.000-0",' +
        `"direccion":"Calle 1 # 2-3","idCiudad":"${BOGOTA}","telefonos":["601 000 0000","601 000 0001"],` +
        '"movil":"300 000 0000","correo":"ejemplo@ejemplo.test","garantia":"La garantía cubre cinco días.",' +
        '"aclaracion":"Aclaración del proceso.",' +
        '"aclaracionCalibracion":"Resultados válidos para las condiciones del día de la calibración.",' +
        '"codigoHojaDeVida":"FT-001","codigoInforme":"FT-002"}',
    );
  });

  it('los límites de cada campo son los de antes', async () => {
    montar();
    await abrir();
    const limites = Object.fromEntries(
      [...raiz().querySelectorAll<HTMLElement>('input[id^="empresa-"], textarea[id^="empresa-"]')]
        .map((c) => [
          c.id,
          `${c.getAttribute('maxlength') ?? '-'}|${c.getAttribute('type') ?? '-'}|${c.getAttribute('accept') ?? '-'}`,
        ])
        .sort(),
    );

    expect(limites).toEqual({
      'empresa-aclaracion': '2000|-|-',
      'empresa-aclaracionCalibracion': '2000|-|-',
      'empresa-archivo': '-|file|image/png,image/jpeg,image/svg+xml',
      'empresa-ciudad': limites['empresa-ciudad'],
      'empresa-codigoHojaDeVida': '40|-|-',
      'empresa-codigoInforme': '40|-|-',
      'empresa-correo': '120|email|-',
      'empresa-direccion': '200|-|-',
      'empresa-garantia': '2000|-|-',
      'empresa-movil': '30|-|-',
      'empresa-nit': '30|-|-',
      'empresa-nombre': '160|-|-',
      'empresa-telefonos': '-|-|-',
    });
  });

  for (const [caso, id, valor] of [
    ['un nombre de espacios', 'nombre', '   '],
    ['un nombre de 161 caracteres', 'nombre', 'a'.repeat(161)],
    ['un NIT de 31', 'nit', '1'.repeat(31)],
    ['una dirección de 201', 'direccion', 'a'.repeat(201)],
    ['seis teléfonos', 'telefonos', '1,2,3,4,5,6'],
    ['un móvil de 31', 'movil', '1'.repeat(31)],
    ['un correo de 121', 'correo', 'a'.repeat(121)],
    ['una garantía de 2001', 'garantia', 'a'.repeat(2001)],
    ['una aclaración de 2001', 'aclaracion', 'a'.repeat(2001)],
    ['una aclaración de calibración de 2001', 'aclaracionCalibracion', 'a'.repeat(2001)],
    ['un código de hoja de vida de 41', 'codigoHojaDeVida', 'a'.repeat(41)],
    ['un código de informe de 41', 'codigoInforme', 'a'.repeat(41)],
  ] as const) {
    it(`${caso} no llega al servidor, como antes`, async () => {
      montar();
      await abrir();
      escribir(id, valor);
      await asentar(fixture);
      guardar()!.click();
      await asentar(fixture);

      http.expectNone({ method: 'PATCH', url: URL });
    });
  }

  it('cinco teléfonos y un límite exacto sí llegan, como antes', async () => {
    montar();
    await abrir();
    escribir('telefonos', '1,2,3,4,5');
    escribir('nombre', 'a'.repeat(160));
    escribir('garantia', 'á'.repeat(2000));
    await asentar(fixture);
    const cuerpo = JSON.parse(await guardarYLeerCuerpo());

    expect(cuerpo.telefonos).toEqual(['1', '2', '3', '4', '5']);
    expect(cuerpo.nombre).toHaveLength(160);
    expect(cuerpo.garantia).toHaveLength(2000);
  });

  it('subir, cambiar y quitar el logo llaman a lo mismo de antes', async () => {
    montar();
    await abrir({ ...EMPRESA, logo: undefined });
    const subir = async (nombre: string) => {
      const archivo = new File([new Uint8Array([0x89, 0x50, 0x4e, 0x47])], nombre, {
        type: 'image/png',
      });
      const entrada = raiz().querySelector<HTMLInputElement>('#empresa-archivo')!;
      Object.defineProperty(entrada, 'files', { value: [archivo], configurable: true });
      entrada.dispatchEvent(new Event('change'));
      await asentar(fixture);
      const peticion = http.expectOne({ method: 'PATCH', url: `${URL}/logo` });
      const datos = peticion.request.body as FormData;
      expect([...datos.keys()]).toEqual(['archivo']);
      expect(datos.get('archivo')).toBe(archivo);
      peticion.flush({ ...EMPRESA, logo: LOGO });
      await asentar(fixture);
      await atenderRefresco(fixture, http, URL, { ...EMPRESA, logo: LOGO });
    };

    await subir('primero.png');
    await subir('segundo.png');

    const quitar = [...raiz().querySelectorAll('button')].find(
      (b) => b.textContent?.replace(/\s+/g, ' ').trim() === 'Quitar logo',
    )!;
    quitar.click();
    await asentar(fixture);
    const retiro = http.expectOne({ method: 'DELETE', url: `${URL}/logo` });
    expect(retiro.request.body).toBeNull();
    retiro.flush(null, { status: 204, statusText: 'No Content' });
    await asentar(fixture);
    await atenderRefresco(fixture, http, URL, { ...EMPRESA, logo: undefined });

    http.expectNone({ method: 'PATCH', url: URL });
  });

  it('sin company.write: todo apagado, sin botones, sin archivo y sin ninguna escritura', async () => {
    montar(['company.read']);
    await abrir();

    const controles = [...raiz().querySelectorAll<HTMLInputElement>('input, textarea, select')];
    expect(controles.length).toBeGreaterThan(10);
    expect(controles.filter((c) => !c.disabled).map((c) => c.id)).toEqual([]);
    expect(raiz().querySelectorAll('button').length).toBe(0);
    expect(raiz().querySelector('#empresa-archivo')).toBeNull();
    expect(
      raiz().querySelector('label[for="empresa-archivo"], label:has(#empresa-archivo)'),
    ).toBeNull();
  });
});

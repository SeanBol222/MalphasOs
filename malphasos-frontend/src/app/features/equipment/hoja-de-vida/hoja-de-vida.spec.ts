import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { Component, input, output } from '@angular/core';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar } from '../../../../testing/pantalla';
import { HojaDeVida as DatosDeHojaDeVida } from '../../../core/api/tipos';
import { EncuadreDeFoto } from '../../../shared/foto/encuadre-de-foto';
import { REDUCIR_FOTO } from '../../../shared/foto/reducir-foto';
import { FotoDelEquipo } from './foto-del-equipo';
import { HojaDeVida } from './hoja-de-vida';

const ID = 'e1';
const API = 'http://localhost:8081/v1/api/client-equipments';
const URL_HOJA = `${API}/${ID}/life-sheet`;
const URL_PDF = `${URL_HOJA}/pdf`;
const URL_EXTERNAS = `${API}/${ID}/external-interventions`;
const URL_FOTO = `${API}/${ID}/photo`;
const FOTO = 'data:image/png;base64,iVBORw0KGgo=';

const HOJA: DatosDeHojaDeVida = {
  identificacion: {
    idEquipoCliente: ID,
    numeroHojaVida: 'HV-CLI-0042',
    cliente: 'Clínica de Ejemplo S.A.S.',
    sede: 'Sede Norte',
    ciudadSede: 'Bogotá',
    areaServicio: 'Urgencias',
    responsables: ['Laura Gómez'],
    serie: 'SN-2041-7788',
    numeroInventario: 'INV-00318',
    codigoInterno: '7A3E91',
    fechaCompra: '2019-02-12',
    estadoActivo: true,
    foto: FOTO,
  },
  fabricante: { nombre: 'Fabricante de ejemplo', pais: 'China' },
  tecnica: {
    tipoEquipo: 'Monitor de signos vitales',
    marca: 'Marca de ejemplo',
    modelo: 'MX-300',
    registroInvima: '2019DM-0000000',
    definicionTecnica: 'Mide y muestra en continuo los signos vitales del paciente.',
    tecnologiaPredominante: 'Electrónica',
    uso: 'Diagnóstico',
    fichaTecnica: {
      riesgo: 'IIB',
      alimentacion: 'Red y batería',
      voltaje: 110,
      amperaje: 0.5,
      potencia: 60,
      frecuencia: 60,
      rango: '0 a 300 mmHg',
      resolucion: '1 mmHg',
    },
    protocoloPreventivo: [
      { nombre: 'Prueba de alarmas', descripcion: 'Sonoras y visuales.', prioridad: 2 },
      {
        nombre: 'Inspección visual',
        descripcion: 'Carcasa y cables.',
        indicacion: 'Mirar el conector del brazalete.',
        prioridad: 1,
      },
    ],
    recomendacionesCuidado: '- No sumergir los accesorios.\n- Guardar los cables sin doblar.',
    limpiezaCotidiana: 'Paño húmedo con el equipo apagado.',
  },
  proximoServicio: '2027-01-14',
  servicioTecnico: [
    {
      origen: 'REPORTE',
      fecha: '2026-10-14',
      tipoServicio: 'PREVENTIVO',
      descripcion: 'Mantenimiento preventivo. Todo conforme.',
      responsable: 'Carla Ruiz',
      idReporteServicio: 'r1',
      numeroReporte: '1DC6F5',
      resultado: 'OPERATIVO',
    },
    {
      origen: 'EXTERNA',
      fecha: '2026-03-18',
      tipoServicio: 'CALIBRACION',
      descripcion: 'Calibración de presión.',
      empresaExterna: 'Proveedor de ejemplo',
      documento: 'CERT-0412',
      idIntervencionExterna: 'x1',
      resultado: undefined,
    },
    {
      origen: 'EXTERNA',
      fecha: '2025-12-01',
      tipoServicio: 'OTRO',
      tipoOtro: 'Prueba de seguridad eléctrica',
      descripcion: 'Sin fugas.',
      empresaExterna: 'Laboratorio de ejemplo',
      idIntervencionExterna: 'x2',
      resultado: 'OPERATIVO',
    },
    {
      origen: 'REPORTE',
      fecha: '2025-10-10',
      tipoServicio: 'PREVENTIVO',
      descripcion: 'La batería no sostuvo la prueba.',
      responsable: 'Andrés Mora',
      idReporteServicio: 'r0',
      numeroReporte: '9F21C0',
      resultado: 'FUERA_DE_SERVICIO',
    },
  ],
};

/** El encuadre, sustituido: el de verdad necesita un lienzo, que jsdom no tiene. */
@Component({
  selector: 'app-encuadre-de-foto',
  template: `<button type="button" (click)="listo.emit(recorte)">Guardar encuadre</button>`,
})
class EncuadreFalso {
  readonly archivo = input.required<File>();
  readonly listo = output<Blob>();
  readonly cancelado = output<void>();
  readonly fallo = output<void>();
  protected readonly recorte = new Blob(['recorte'], { type: 'image/png' });
}

/**
 * La hoja de vida como ficha (2026-12-05): los datos de la hoja con el diseño del reporte, y el PDF detrás de
 * «Ver documento». Lo que el PDF imprime lo prueban el backend y {@code DocumentoHojaDeVida}.
 */
describe('Hoja de vida', () => {
  let fixture: ComponentFixture<HojaDeVida>;
  let http: HttpTestingController;

  function montar(autoridades: readonly string[] = ['equipment.read', 'report.read']): void {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades }),
        { provide: REDUCIR_FOTO, useValue: async (recorte: Blob) => recorte },
      ],
    });
    TestBed.overrideComponent(FotoDelEquipo, {
      remove: { imports: [EncuadreDeFoto] },
      add: { imports: [EncuadreFalso] },
    });
    fixture = TestBed.createComponent(HojaDeVida);
    fixture.componentRef.setInput('id', ID);
    http = TestBed.inject(HttpTestingController);
  }

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = (elemento: Element | null = raiz()) =>
    (elemento?.textContent ?? '').replace(/\s+/g, ' ').trim();
  const seccion = (id: string) => raiz().querySelector(`[aria-labelledby="${id}"]`);
  /** El valor de un dato por su etiqueta, dentro de una sección. */
  const dato = (id: string, etiqueta: string) => {
    const termino = [...(seccion(id)?.querySelectorAll('dt') ?? [])].find(
      (dt) => texto(dt) === etiqueta,
    );
    return termino ? texto(termino.nextElementSibling) : undefined;
  };

  async function abrir(hoja: DatosDeHojaDeVida = HOJA): Promise<void> {
    fixture.detectChanges();
    await asentar(fixture);
    http.expectOne(URL_HOJA).flush(hoja);
    await asentar(fixture);
  }

  it('pide la hoja de vida como datos, y no el PDF: ese se abre con «Ver documento»', async () => {
    montar();
    await abrir();

    http.expectNone(URL_PDF);
    const documento = raiz().querySelector('a[data-ver-documento]')!;
    expect(texto(documento)).toBe('Ver documento');
    expect(documento.getAttribute('href')).toBe(`/equipos/${ID}/hoja-de-vida/documento`);
  });

  it('mientras llega, lo dice', async () => {
    montar();
    fixture.detectChanges();
    await asentar(fixture);

    expect(texto()).toContain('Cargando la hoja de vida…');

    http.expectOne(URL_HOJA).flush(HOJA);
    await asentar(fixture);
  });

  it('un equipo que no existe, o que no se ve, lo dice', async () => {
    montar();
    fixture.detectChanges();
    await asentar(fixture);
    http
      .expectOne(URL_HOJA)
      .flush({ code: 'ERR_EQUIPMENT_006' }, { status: 404, statusText: 'Not Found' });
    await asentar(fixture);

    expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
    expect(raiz().querySelector('[data-ver-documento]')).toBeNull();
  });

  it('la cabecera dice el número de la hoja y el tipo, y enlaza los equipos y los reportes', async () => {
    montar();
    await abrir();

    expect(texto(raiz().querySelector('[data-numero]'))).toBe('N.º HV-CLI-0042');
    expect(texto(raiz().querySelector('h1'))).toBe('Hoja de vida de Monitor de signos vitales');
    expect(raiz().querySelector('a[href="/equipos"]')).not.toBeNull();
    expect(texto(raiz().querySelector(`a[href="/equipos/${ID}/historial"]`))).toBe(
      'Ver los reportes',
    );
  });

  it('sin report.read no enlaza los reportes, ni los del historial', async () => {
    montar(['equipment.read']);
    await abrir();

    expect(raiz().querySelector(`a[href="/equipos/${ID}/historial"]`)).toBeNull();
    expect(raiz().querySelector('a[href^="/reportes/"]')).toBeNull();
    expect(texto(seccion('hv-historial'))).toContain('Carla Ruiz · Informe 1DC6F5');
  });

  it('«Dónde se encuentra»: cliente, sede con su ciudad, área, supervisor y riesgo', async () => {
    montar();
    await abrir();

    expect(dato('donde-se-encuentra', 'Cliente')).toBe('Clínica de Ejemplo S.A.S.');
    expect(dato('donde-se-encuentra', 'Sede')).toBe('Sede Norte · Bogotá');
    expect(dato('donde-se-encuentra', 'Área')).toBe('Urgencias');
    expect(dato('donde-se-encuentra', 'Supervisor')).toBe('Laura Gómez');
    expect(dato('donde-se-encuentra', 'Riesgo')).toBe('IIb');
  });

  it('la identificación del equipo, con su placa y su UUID, el fabricante con su país y la fecha de compra', async () => {
    montar();
    await abrir();

    expect(dato('hv-identificacion', 'Marca · Modelo')).toBe('Marca de ejemplo · MX-300');
    expect(dato('hv-identificacion', 'Placa · UUID')).toBe('INV-00318 · 7A3E91');
    expect(dato('hv-identificacion', 'Fabricante · País de origen')).toBe(
      'Fabricante de ejemplo · China',
    );
    expect(dato('hv-identificacion', 'Fecha de compra')).toBe('12 feb 2019');
    expect(texto(raiz().querySelector('[data-definicion]'))).toBe(
      'Definición y uso. Mide y muestra en continuo los signos vitales del paciente.',
    );
  });

  it('lo que no tiene sale con una raya, y sin definición no hay párrafo', async () => {
    montar();
    await abrir({
      identificacion: { idEquipoCliente: ID, estadoActivo: true },
      tecnica: { tipoEquipo: 'Balanza' },
      servicioTecnico: [],
    });

    expect(dato('hv-identificacion', 'Serie')).toBe('—');
    expect(dato('hv-identificacion', 'Placa · UUID')).toBe('—');
    expect(dato('hv-identificacion', 'Fecha de compra')).toBe('—');
    expect(dato('hv-tecnicas', 'Voltaje · Corriente')).toBe('—');
    expect(dato('hv-tecnicas', 'Rango')).toBe('—');
    expect(raiz().querySelector('[data-definicion]')).toBeNull();
  });

  it('las características técnicas, con voltaje y corriente juntos y potencia y frecuencia juntas', async () => {
    montar();
    await abrir();

    expect(dato('hv-tecnicas', 'Tecnología')).toBe('Electrónica');
    expect(dato('hv-tecnicas', 'Alimentación')).toBe('Red y batería');
    expect(dato('hv-tecnicas', 'Voltaje · Corriente')).toBe('110 V · 0,5 A');
    expect(dato('hv-tecnicas', 'Potencia · Frecuencia')).toBe('60 W · 60 Hz');
    // V67: del modelo.
    expect(dato('hv-tecnicas', 'Rango')).toBe('0 a 300 mmHg');
    expect(dato('hv-tecnicas', 'Resolución')).toBe('1 mmHg');
  });

  it('el protocolo por prioridad, los cuidados uno por renglón y la limpieza cotidiana aparte', async () => {
    montar();
    await abrir();

    const pasos = [...raiz().querySelectorAll('[data-protocolo] li')].map((li) => texto(li));
    expect(pasos).toEqual([
      'Inspección visual — Carcasa y cables. Mirar el conector del brazalete.',
      'Prueba de alarmas — Sonoras y visuales.',
    ]);
    expect([...raiz().querySelectorAll('[data-cuidados] li')].map((li) => texto(li))).toEqual([
      'No sumergir los accesorios.',
      'Guardar los cables sin doblar.',
    ]);
    expect(texto(raiz().querySelector('[data-limpieza]'))).toBe(
      'Paño húmedo con el equipo apagado.',
    );
  });

  it('el historial: los reportes con su informe enlazado, y lo de otras empresas con su empresa y certificado', async () => {
    montar();
    await abrir();

    const lineas = [...raiz().querySelectorAll('[data-linea]')];
    expect(lineas).toHaveLength(4);
    expect(texto(lineas[0])).toBe(
      '14 oct 2026 Preventivo Mantenimiento preventivo. Todo conforme. Carla Ruiz · Informe 1DC6F5 Operativo',
    );
    expect(lineas[0].querySelector('a')!.getAttribute('href')).toBe('/reportes/r1');
    expect(texto(lineas[1])).toBe(
      '18 mar 2026 Calibración Otra empresa Calibración de presión. Proveedor de ejemplo · CERT-0412 Sin anotar',
    );
    // Una externa de tipo Otro se nombra por lo que fue (V66).
    expect(texto(lineas[2])).toContain('01 dic 2025 Prueba de seguridad eléctrica Otra empresa');
    expect(texto(lineas[3])).toContain('Fuera de servicio');
  });

  it('sin servicios lo dice, y el estado también', async () => {
    montar();
    await abrir({ ...HOJA, servicioTecnico: [], proximoServicio: undefined });

    expect(raiz().querySelector('[data-sin-historial]')).not.toBeNull();
    expect(texto(raiz().querySelector('[data-estado]'))).toBe('Sin servicios');
    expect(texto(raiz().querySelector('[data-sello]'))).toBe('Sin servicios');
    expect(dato('estado-del-equipo', 'Próximo servicio')).toBe('—');
  });

  it('la columna dice el estado del último servicio, su fecha, cuántos hubo y el UUID', async () => {
    montar();
    await abrir();

    expect(texto(raiz().querySelector('[data-estado]'))).toBe('Operativo');
    expect(dato('estado-del-equipo', 'Último servicio')).toBe('14 oct 2026');
    // Lo calcula el servidor: el último preventivo más la periodicidad de su orden (2026-12-05).
    expect(dato('estado-del-equipo', 'Próximo servicio')).toBe('14 ene 2027');
    expect(dato('estado-del-equipo', 'Intervenciones')).toBe('4');
    expect(dato('estado-del-equipo', 'UUID')).toBe('7A3E91');
    expect(texto(raiz().querySelector('[data-sello]'))).toBe(
      'Operativo · último servicio 14 oct 2026',
    );
  });

  it('un equipo retirado lo dice, por encima del último servicio', async () => {
    montar();
    await abrir({ ...HOJA, identificacion: { ...HOJA.identificacion, estadoActivo: false } });

    expect(texto(raiz().querySelector('[data-estado]'))).toBe('Retirado');
    // A un equipo retirado ya no le toca ningún servicio.
    expect(dato('estado-del-equipo', 'Próximo servicio')).toBe('—');
    expect(raiz().querySelector('[data-sello]')!.classList).toContain('border-dashed');
  });

  it('la foto de la hoja va a su recuadro de la columna', async () => {
    montar();
    await abrir();

    expect(raiz().querySelector('[data-foto] img')!.getAttribute('src')).toBe(FOTO);
  });

  it('poner la foto recarga la hoja de vida, que la trae', async () => {
    montar(['equipment.read', 'equipment.write']);
    await abrir({ ...HOJA, identificacion: { ...HOJA.identificacion, foto: undefined } });

    const entrada = raiz().querySelector<HTMLInputElement>('#hv-foto-archivo')!;
    Object.defineProperty(entrada, 'files', {
      value: [new File(['x'], 'foto.jpg', { type: 'image/jpeg' })],
    });
    entrada.dispatchEvent(new Event('change'));
    await asentar(fixture);
    [...raiz().querySelectorAll('button')].find((b) => texto(b) === 'Guardar encuadre')!.click();
    await asentar(fixture);
    http.expectOne({ method: 'PATCH', url: URL_FOTO }).flush({ imagen: FOTO });
    await asentar(fixture);
    http.expectOne(URL_HOJA).flush(HOJA);
    await asentar(fixture);

    expect(raiz().querySelector('[data-foto] img')!.getAttribute('src')).toBe(FOTO);
  });

  it('la historia adicional está en la columna solo para quien puede anotarla', async () => {
    montar(['equipment.read', 'equipment-history.write']);
    await abrir();
    http.expectOne(URL_EXTERNAS).flush([]);
    await asentar(fixture);

    expect(raiz().querySelector('aside [data-historial-externo]')).not.toBeNull();
  });

  it('sin equipment-history.write no hay historia adicional que anotar', async () => {
    montar(['equipment.read']);
    await abrir();

    expect(raiz().querySelector('[data-historial-externo]')).toBeNull();
    http.expectNone(URL_EXTERNAS);
  });

  it('«Editar datos del equipo» está en la columna solo con equipment.write (2026-12-05)', async () => {
    montar(['equipment.read', 'equipment.write']);
    await abrir();

    expect(raiz().querySelector('aside [data-editar-equipo]')).not.toBeNull();
  });

  it('sin equipment.write, o con el equipo retirado, no se edita', async () => {
    montar(['equipment.read']);
    await abrir();
    expect(raiz().querySelector('[data-editar-equipo]')).toBeNull();

    fixture.destroy();
    TestBed.resetTestingModule();
    montar(['equipment.read', 'equipment.write']);
    await abrir({ ...HOJA, identificacion: { ...HOJA.identificacion, estadoActivo: false } });
    expect(raiz().querySelector('[data-editar-equipo]')).toBeNull();
  });

  it('guardar lo editado recarga la hoja de vida, que lo muestra', async () => {
    montar(['equipment.read', 'equipment.write']);
    await abrir();

    raiz().querySelector<HTMLButtonElement>('[data-editar-equipo]')!.click();
    await asentar(fixture);
    // La ventana pregunta al abrirse si el modelo se puede corregir, y la hoja de vida no lo pide antes.
    http.expectOne(`${API}/${ID}/usage`).flush({ reportes: 1, corregible: false });
    await asentar(fixture);
    const placa = raiz().querySelector<HTMLInputElement>('#editar-placa')!;
    placa.value = 'INV-99999';
    placa.dispatchEvent(new Event('input'));
    raiz().querySelector<HTMLButtonElement>('[data-guardar]')!.click();
    await asentar(fixture);
    http.expectOne({ method: 'PATCH', url: `${API}/${ID}` }).flush({ id: ID });
    await asentar(fixture);

    http.expectOne(URL_HOJA).flush(HOJA);
    await asentar(fixture);
    expect(raiz().querySelector('[data-ventana]')).toBeNull();
  });
});

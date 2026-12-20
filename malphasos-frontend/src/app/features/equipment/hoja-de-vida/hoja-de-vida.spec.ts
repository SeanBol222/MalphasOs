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
    const documento = raiz().querySelector<HTMLButtonElement>('button[data-ver-documento]')!;
    expect(texto(documento)).toBe('Ver documento');

    // Desde el 2026-12-05 el PDF se abre en una ventana sobre la ficha, y solo entonces se pide.
    const { createObjectURL, revokeObjectURL } = URL;
    URL.createObjectURL = () => 'blob:prueba/1';
    URL.revokeObjectURL = () => undefined;
    try {
      documento.focus();
      documento.click();
      await asentar(fixture);
      http.expectOne(URL_PDF).flush(new Blob(['%PDF-1.7'], { type: 'application/pdf' }));
      await asentar(fixture);
      expect(raiz().querySelector('[data-documento] [data-visor]')).not.toBeNull();

      raiz().querySelector<HTMLButtonElement>('[data-documento] [data-cerrar]')!.click();
      await asentar(fixture);
      expect(raiz().querySelector('[data-documento]')).toBeNull();
      expect(document.activeElement).toBe(documento);
    } finally {
      URL.createObjectURL = createObjectURL;
      URL.revokeObjectURL = revokeObjectURL;
    }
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
    // Los reportes se abren en una ventana (2026-12-05): en el escritorio, «Ver los reportes».
    expect(texto(raiz().querySelector('button.boton-secundario[data-abrir-historial]'))).toBe(
      'Ver los reportes',
    );
  });

  it('sin report.read no enlaza los reportes, ni los del historial', async () => {
    montar(['equipment.read']);
    await abrir();

    expect(raiz().querySelector('[data-abrir-historial]')).toBeNull();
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

  describe('en un teléfono (2026-12-05)', () => {
    it('la fila lleva Editar, Foto e Historia según los permisos, y cada uno abre lo suyo', async () => {
      montar(['equipment.read', 'equipment.write', 'equipment-history.write']);
      await abrir();
      http.expectOne(URL_EXTERNAS).flush([]);
      await asentar(fixture);

      const fila = raiz().querySelector('[data-acciones]')!;
      expect([...fila.children].map((b) => texto(b))).toEqual(['Editar', 'Foto', 'Historia']);
      // La foto se elige con el mismo selector de archivo de su recuadro.
      expect(fila.querySelector('[data-accion-foto]')!.getAttribute('for')).toBe('hv-foto-archivo');

      const historia = raiz().querySelector<HTMLButtonElement>('[data-accion-historia]')!;
      expect(historia.getAttribute('aria-expanded')).toBe('false');
      historia.click();
      await asentar(fixture);
      expect(raiz().querySelector('#externa-fecha')).not.toBeNull();
      expect(historia.getAttribute('aria-expanded')).toBe('true');
      // Pulsarlo otra vez cierra el formulario.
      historia.click();
      await asentar(fixture);
      expect(raiz().querySelector('#externa-fecha')).toBeNull();
      expect(historia.getAttribute('aria-expanded')).toBe('false');

      raiz().querySelector<HTMLButtonElement>('[data-accion-editar]')!.click();
      await asentar(fixture);
      http.expectOne(`${API}/${ID}/usage`).flush({ reportes: 1, corregible: false });
      await asentar(fixture);
      expect(raiz().querySelector('[data-ventana]')).not.toBeNull();
    });

    it('sin permisos de escritura no hay fila', async () => {
      montar(['equipment.read']);
      await abrir();

      expect(raiz().querySelector('[data-acciones]')).toBeNull();
    });

    it('un equipo retirado no ofrece Editar, pero sí la foto', async () => {
      montar(['equipment.read', 'equipment.write']);
      await abrir({ ...HOJA, identificacion: { ...HOJA.identificacion, estadoActivo: false } });

      expect(raiz().querySelector('[data-accion-editar]')).toBeNull();
      expect(raiz().querySelector('[data-accion-foto]')).not.toBeNull();
    });

    it('características y protocolo empiezan plegados, y se abren con su botón', async () => {
      montar();
      await abrir();

      const contenido = (id: string) => raiz().querySelector(`#${id}-contenido`)!;
      expect(contenido('hv-identificacion').classList).not.toContain('hidden');
      expect(contenido('hv-tecnicas').classList).toContain('hidden');
      expect(contenido('hv-protocolo').classList).toContain('hidden');
      expect(contenido('hv-historial').classList).not.toContain('hidden');

      const boton = raiz().querySelector<HTMLButtonElement>(
        '[aria-controls="hv-tecnicas-contenido"]',
      )!;
      expect(boton.getAttribute('aria-expanded')).toBe('false');
      boton.click();
      await asentar(fixture);
      expect(contenido('hv-tecnicas').classList).not.toContain('hidden');
      expect(boton.getAttribute('aria-expanded')).toBe('true');
    });

    it('el historial son tarjetas: las tres más recientes, y el resto con «Ver los N»', async () => {
      montar();
      await abrir();

      const tarjetas = () => raiz().querySelectorAll('[data-tarjeta]').length;
      expect(tarjetas()).toBe(3);
      const todo = raiz().querySelector<HTMLButtonElement>('[data-ver-todo]')!;
      expect(texto(todo)).toBe('Ver los 4');
      todo.click();
      await asentar(fixture);
      expect(tarjetas()).toBe(4);
      expect(texto(todo)).toBe('Ver menos');
    });

    it('la foto va en pequeño junto al estado, y el subtítulo dice marca, modelo y UID', async () => {
      montar();
      await abrir();

      expect(raiz().querySelector('[data-miniatura]')!.getAttribute('src')).toBe(FOTO);
      expect(texto(raiz().querySelector('[data-subtitulo]'))).toBe(
        'Marca de ejemplo · MX-300 · 7A3E91',
      );
    });

    it('sobre el título, «‹ Equipos» y «Reportes ›», que abre los reportes en una ventana', async () => {
      montar();
      await abrir();

      const enlaces = raiz().querySelector('[data-enlaces]')!;
      expect(texto(enlaces.querySelector('a'))).toBe('Equipos');
      expect(enlaces.querySelector('a')!.getAttribute('href')).toBe('/equipos');
      expect(texto(enlaces.querySelector('button[data-abrir-historial]'))).toBe('Reportes');
    });
  });

  describe('los contactos del cliente en los documentos (V76, 2026-12-18)', () => {
    const URL_RESUMEN = `${API}/overview`;
    const ID_CLIENTE = 'cl-1';
    const URL_CLIENTE = `http://localhost:8081/v1/api/clients/${ID_CLIENTE}`;
    // Datos inventados: ningún teléfono ni correo de un cliente real.
    const CON_CONTACTOS = {
      ...HOJA,
      identificacion: {
        ...HOJA.identificacion,
        telefonosCliente: ['601 000 0001', '300 000 0003'],
        correosCliente: ['mantenimiento@clinica-ejemplo.test', 'biomedica@clinica-ejemplo.test'],
      },
    } as DatosDeHojaDeVida;

    const linea = (dato: string) =>
      texto(raiz().querySelector(`[data-en-documentos] [data-${dato}]`));

    it('«Dónde se encuentra» dice qué teléfonos y correos salen; sin client.write, sin botón ni consulta', async () => {
      montar();
      await abrir(CON_CONTACTOS);

      expect(linea('telefonos')).toBe('601 000 0001 · 300 000 0003');
      expect(linea('correos')).toBe(
        'mantenimiento@clinica-ejemplo.test · biomedica@clinica-ejemplo.test',
      );
      expect(raiz().querySelector('[data-escoger-contactos]')).toBeNull();
      http.expectNone((peticion) => peticion.url === URL_RESUMEN);
    });

    it('un cliente sin teléfonos no deja la línea vacía', async () => {
      montar();
      await abrir({
        ...CON_CONTACTOS,
        identificacion: { ...CON_CONTACTOS.identificacion, telefonosCliente: [] },
      } as DatosDeHojaDeVida);

      expect(linea('telefonos')).toBe('Sin teléfonos');
    });

    it('si no se sabe de qué cliente es el equipo lo dice, y «Reintentar» vuelve a preguntar', async () => {
      montar(['equipment.read', 'report.read', 'client.read', 'client.write']);
      await abrir(CON_CONTACTOS);

      http
        .expectOne((peticion) => peticion.url === URL_RESUMEN)
        .flush({ code: 'ERR_X' }, { status: 503, statusText: 'Service Unavailable' });
      await asentar(fixture);

      const aviso = raiz().querySelector('[data-sin-cliente]')!;
      expect(aviso.getAttribute('role')).toBe('alert');
      expect(texto(aviso)).toBe(
        'No se pudo saber de qué cliente es este equipo, y sin eso no se pueden escoger sus contactos.',
      );
      const reintentar = raiz().querySelector<HTMLButtonElement>('[data-reintentar-cliente]')!;
      expect(aviso.contains(reintentar)).toBe(false);

      reintentar.click();
      await asentar(fixture);
      http
        .expectOne((peticion) => peticion.url === URL_RESUMEN)
        .flush({ filas: [{ id: ID, idCliente: ID_CLIENTE }], total: 1 });
      await asentar(fixture);

      expect(raiz().querySelector('[data-sin-cliente]')).toBeNull();
      expect(raiz().querySelector('[data-escoger-contactos]')!.hasAttribute('aria-disabled')).toBe(
        false,
      );
    });

    it('si el equipo responde sin cliente, también lo dice, y «Escoger contactos» no abre nada (QA)', async () => {
      montar(['equipment.read', 'report.read', 'client.read', 'client.write']);
      await abrir(CON_CONTACTOS);
      http
        .expectOne((peticion) => peticion.url === URL_RESUMEN)
        .flush({ filas: [{ id: ID }], total: 1 });
      await asentar(fixture);

      expect(raiz().querySelector('[data-sin-cliente]')).not.toBeNull();
      raiz().querySelector<HTMLButtonElement>('[data-escoger-contactos]')!.click();
      await asentar(fixture);
      expect(raiz().querySelector('[data-contactos-en-documentos]')).toBeNull();
      http.expectNone(URL_CLIENTE);

      // Y el clic apagado no queda pendiente: al saberse el cliente, la ventana no se abre sola.
      raiz().querySelector<HTMLButtonElement>('[data-reintentar-cliente]')!.click();
      await asentar(fixture);
      http
        .expectOne((peticion) => peticion.url === URL_RESUMEN)
        .flush({ filas: [{ id: ID, idCliente: ID_CLIENTE }], total: 1 });
      await asentar(fixture);
      expect(raiz().querySelector('[data-contactos-en-documentos]')).toBeNull();
      http.expectNone(URL_CLIENTE);
    });

    it('con client.write, «Escoger contactos», plano, abre la ventana del cliente del equipo y devuelve el foco', async () => {
      montar(['equipment.read', 'report.read', 'client.read', 'client.write']);
      await abrir(CON_CONTACTOS);

      const escoger = raiz().querySelector<HTMLButtonElement>('[data-escoger-contactos]')!;
      expect(texto(escoger)).toBe('Escoger contactos');
      expect(escoger.classList).toContain('boton-plano');
      expect(escoger.classList).not.toContain('boton-suave');
      // Hasta saber de qué cliente es, no abre nada.
      expect(escoger.getAttribute('aria-disabled')).toBe('true');

      const fila = http.expectOne((peticion) => peticion.url === URL_RESUMEN);
      expect(fila.request.params.get('ids')).toBe(ID);
      fila.flush({ filas: [{ id: ID, idCliente: ID_CLIENTE }], total: 1 });
      await asentar(fixture);
      expect(escoger.hasAttribute('aria-disabled')).toBe(false);

      escoger.focus();
      escoger.click();
      await asentar(fixture);
      http.expectOne(URL_CLIENTE).flush({
        id: ID_CLIENTE,
        razonSocial: 'Clínica de Ejemplo S.A.S.',
        telefonos: [],
        correos: [],
      });
      await asentar(fixture);

      const ventana = raiz().querySelector<HTMLElement>('[data-contactos-en-documentos]')!;
      expect(texto(ventana.querySelector('[data-del-cliente]'))).toBe(
        'Cliente · Clínica de Ejemplo S.A.S.',
      );
      ventana.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
      await asentar(fixture);

      expect(raiz().querySelector('[data-contactos-en-documentos]')).toBeNull();
      expect(document.activeElement).toBe(escoger);
    });
  });

  describe('los reportes, en una ventana (2026-12-05)', () => {
    const URL_REPORTES = 'http://localhost:8081/v1/api/reports';
    const URL_ORDENES = 'http://localhost:8081/v1/api/work-orders';

    it('la ficha no los pide hasta abrir la ventana, y cerrarla devuelve el foco', async () => {
      montar();
      await abrir();
      http.expectNone((peticion) => peticion.url.startsWith(URL_REPORTES));

      const boton = raiz().querySelector<HTMLButtonElement>(
        'button.boton-secundario[data-abrir-historial]',
      )!;
      boton.focus();
      boton.click();
      await asentar(fixture);
      http.expectOne((peticion) => peticion.url.startsWith(URL_REPORTES)).flush([]);
      http.expectOne(URL_ORDENES).flush([]);
      await asentar(fixture);

      expect(raiz().querySelector('[data-historial]')).not.toBeNull();
      raiz().querySelector<HTMLButtonElement>('[data-historial] [data-cerrar]')!.click();
      await asentar(fixture);
      expect(raiz().querySelector('[data-historial]')).toBeNull();
      expect(document.activeElement).toBe(boton);
    });
  });

  it('una verificación metrológica de otra empresa se nombra así en el historial', async () => {
    montar();
    await abrir({
      ...HOJA,
      servicioTecnico: [
        {
          origen: 'EXTERNA',
          fecha: '2026-05-02',
          tipoServicio: 'VERIFICACION_METROLOGICA',
          descripcion: 'Verificación de presión.',
          empresaExterna: 'Laboratorio de ejemplo',
          idIntervencionExterna: 'x9',
          resultado: 'OPERATIVO',
        },
      ],
    } as DatosDeHojaDeVida);

    expect(raiz().textContent).toContain('Verificación metrológica');
  });

  it('nombra a todos los supervisores, y los cuidados no dejan renglones vacíos', async () => {
    montar();
    await abrir({
      ...HOJA,
      identificacion: { ...HOJA.identificacion, responsables: ['Laura Gómez', 'Pedro Díaz'] },
      tecnica: { ...HOJA.tecnica, recomendacionesCuidado: '- No sumergir.\n\n- Guardar seco.' },
    } as DatosDeHojaDeVida);

    expect(raiz().textContent).toContain('Laura Gómez, Pedro Díaz');
    expect(raiz().querySelectorAll('[data-cuidados] li')).toHaveLength(2);
  });

  it('sin equipment.write no se ofrece cambiar la foto', async () => {
    // Con la historia adicional, la fila de acciones sí se pinta: la foto es la que falta.
    montar(['equipment.read', 'report.read', 'equipment-history.write']);
    await abrir();

    expect(raiz().querySelector('[data-accion-foto]')).toBeNull();
    http.match((p) => p.url.endsWith('/external-interventions')).forEach((p) => p.flush([]));
  });

  it('un servicio con restricciones se dice «Con restricciones», y sin permiso no se anota historia', async () => {
    montar(['equipment.read', 'report.read', 'equipment.write']);
    await abrir({
      ...HOJA,
      servicioTecnico: [{ ...HOJA.servicioTecnico![0], resultado: 'OPERATIVO_CON_RESTRICCIONES' }],
    } as DatosDeHojaDeVida);

    // En la línea del servicio y en el estado del equipo, no solo en la leyenda, que lo lleva escrito.
    expect(raiz().querySelector('[data-tarjeta]')!.textContent).toContain('Con restricciones');
    expect(raiz().querySelector('[data-tarjeta]')!.textContent).not.toContain('Sin anotar');
    expect(raiz().querySelector('[data-accion-historia]')).toBeNull();
  });
});

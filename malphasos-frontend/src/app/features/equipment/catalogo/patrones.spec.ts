import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar, responderA } from '../../../../testing/pantalla';
import {
  esperarPieAlFondo,
  esperarPieDeTinta,
  pieDeTinta,
} from '../../../../testing/pie-de-ventana';
import { buscarConLaLupa } from '../../../../testing/catalogo';
import { HOY } from '../../../core/fechas';
import { calibracionAntesDelVencimiento, Patrones } from './patrones';
import { FormControl, FormGroup } from '@angular/forms';
import { botonDe, esperarIconos } from '../../../../testing/pie-de-ventana';
import { DIBUJAR_PDF } from '../../../shared/visor-pdf/visor-pdf';
import { ID_CELSIUS } from '../../../../testing/catalogo';
import { ID_HR, responderALasUnidades } from '../../../../testing/plantilla-de-calibracion';

const URL = 'http://localhost:8081/v1/api/reference-standards';

const PATRONES = [
  {
    id: 'p1',
    nombre: 'Termómetro patrón',
    marca: 'Fluke',
    modelo: '1524',
    serie: 'T-1',
    codigoInterno: 'BB-PAT-003',
    rango: '-50 a 150 °C',
    resolucion: '0,01 °C',
    certificado: 'C-1',
    empresaCalibradora: 'Metrología Andina',
    fechaCalibracion: '2026-01-31',
    vencimientoCertificado: '2027-01-31',
    estadoActivo: true,
  },
  { id: 'p2', nombre: 'Juego de pesas F1', serie: 'P-1', certificado: 'C-2', vencimientoCertificado: '2026-10-10', estadoActivo: true },
  { id: 'p3', nombre: 'Manómetro', marca: 'Wika', serie: 'M-1', certificado: 'C-3', vencimientoCertificado: '2026-11-01', estadoActivo: true },
  { id: 'p4', nombre: 'Barómetro viejo', serie: 'B-1', certificado: 'C-4', vencimientoCertificado: '2025-01-01', estadoActivo: false },
];

/** El catálogo de equipos patrón (2026-10-14). Hoy es el 14 de octubre de 2026. */
describe('Equipos patrón', () => {
  let fixture: ComponentFixture<Patrones>;
  let http: HttpTestingController;

  function montar(autoridades: readonly string[] = ['equipment.read', 'equipment.write']): void {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades }),
        provideRouter([]),
        { provide: HOY, useValue: () => new Date(2026, 9, 14, 9, 0) },
        // Los certificados se dibujan con pdf.js, que no corre en el entorno de pruebas.
        { provide: DIBUJAR_PDF, useValue: () => Promise.resolve(1) },
      ],
    });
    fixture = TestBed.createComponent(Patrones);
    http = TestBed.inject(HttpTestingController);
  }

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const ids = () => [...raiz().querySelectorAll('[data-patron]')].map((f) => f.getAttribute('data-patron'));
  const celdas = (id: string) =>
    [...raiz().querySelectorAll(`[data-patron="${id}"] td`)].map((td) =>
      td.textContent?.replace(/\s+/g, ' ').trim(),
    );
  const escribir = (id: string, valor: string) => {
    const campo = raiz().querySelector<HTMLInputElement>(`#${id}`)!;
    campo.value = valor;
    campo.dispatchEvent(new Event('input'));
  };
  const boton = (texto: string) =>
    [...raiz().querySelectorAll('button')].find(
      (b) => b.textContent?.trim() === texto || b.getAttribute('aria-label') === texto,
    ) as HTMLButtonElement;

  async function abrir(): Promise<void> {
    fixture.detectChanges();
    await responderA(fixture, http, URL, PATRONES);
  }

  /** La ventana de un patrón, que desde el 2026-12-06 se abre pulsando su nombre en la lista. */
  async function abrirFicha(nombre: string): Promise<void> {
    [...raiz().querySelectorAll<HTMLButtonElement>('[data-nombre]')]
      .find((b) => b.textContent?.trim() === nombre)!
      .click();
    await asentar(fixture);
  }

  /** El formulario de alta, que desde el 2026-11-20 se abre con «Nuevo patrón». */
  function abrirAlta(): void {
    boton('Nuevo patrón').click();
    fixture.detectChanges();
  }

  it('por nombre, de la A a la Z, y la cabecera lo invierte', async () => {
    // Hasta el 2026-11-20 iban los vigentes primero, del que vence antes al que vence despues; desde
    // entonces el catalogo entero ordena por su primera columna, decidido por el usuario. Lo que urge
    // se sigue viendo por el peso de «Vencido» y «Por vencer».
    montar();
    await abrir();

    // Los activos; el retirado, p4, solo al pedirlo en el panel (2026-12-06).
    expect(ids()).toEqual(['p2', 'p3', 'p1']);

    raiz().querySelector<HTMLButtonElement>('[data-ordenar]')!.click();
    await asentar(fixture);

    expect(ids()).toEqual(['p1', 'p3', 'p2']);
  });

  it('el certificado y su laboratorio van en una sola caja, para que el laboratorio no se salga en un teléfono', async () => {
    montar();
    await abrir();

    // En un teléfono la celda reparte a sus hijos en línea: con dos, el laboratorio no cabía.
    const celda = raiz().querySelector('[data-patron="p1"] td[data-etiqueta="Certificado"]')!;
    expect(celda.children).toHaveLength(1);
    expect(celda.firstElementChild!.className.split(/\s+/)).toEqual(expect.arrayContaining(['block', 'min-w-0']));
    expect(celda.textContent?.replace(/\s+/g, ' ').trim()).toBe('C-1 Metrología Andina');
  });

  it('busca por nombre, marca, serie o certificado, sin tildes ni mayusculas', async () => {
    montar();
    await abrir();

    await buscarConLaLupa(fixture, 'filtroPatrones', 'MANOMETRO');
    expect(ids()).toEqual(['p3']);

    await buscarConLaLupa(fixture, 'filtroPatrones', 'wika');
    expect(ids()).toEqual(['p3']);

    await buscarConLaLupa(fixture, 'filtroPatrones', 'c-2');
    expect(ids()).toEqual(['p2']);

    await buscarConLaLupa(fixture, 'filtroPatrones', 'desfibrilador');
    expect(raiz().textContent).toContain('Ningún patrón coincide con «desfibrilador»');
  });

  it('el formulario va en bloques numerados: el dispositivo, su calibración y, plegado, lo que mide (2026-12-06)', async () => {
    montar();
    await abrir();
    abrirAlta();
    const aparato = raiz().querySelector('[data-columna="aparato"]')!;
    const calibracion = raiz().querySelector('[data-columna="calibracion"]')!;

    for (const id of ['patronNombre', 'patronSerie', 'patronMarca', 'patronModelo', 'patronCodigo']) {
      expect(aparato.querySelector(`#${id}`)).not.toBeNull();
    }
    for (const id of ['patronCertificado', 'patronEmpresa', 'patronCalibrado', 'patronVence']) {
      expect(calibracion.querySelector(`#${id}`)).not.toBeNull();
    }
    // Rango y resolución, plegados: se ocultan sin quitarlos.
    const mide = raiz().querySelector<HTMLButtonElement>('[data-seccion="mide"]')!;
    expect(mide.getAttribute('aria-expanded')).toBe('false');
    expect(raiz().querySelector<HTMLElement>('#seccionMide')!.hidden).toBe(true);
    expect(raiz().querySelector('#seccionMide #patronRango')).not.toBeNull();
    // Los botones, al pie, con la leyenda a su izquierda.
    const pie = raiz().querySelector('[data-botones]')!;
    expect([...pie.querySelectorAll('button')].map((b) => b.textContent?.trim())).toEqual([
      'Cancelar',
      'Registrar patrón',
    ]);
    expect(pie.textContent).toContain('son obligatorios');
    expect(raiz().querySelector('[role="dialog"] h2')?.textContent?.trim()).toBe('Nuevo patrón');
    // En el alta no hay nada que retirar ni que renovar.
    expect(raiz().querySelector('[data-retirar]')).toBeNull();
    expect(raiz().querySelector('[data-renovar]')).toBeNull();
  });

  it('el formulario no esta a la vista: se abre con «Nuevo patrón» o al editar, y se cierra al cancelar', async () => {
    montar();
    await abrir();
    expect(raiz().querySelector('#patronNombre')).toBeNull();

    abrirAlta();
    expect(raiz().querySelector('#patronNombre')).not.toBeNull();
    boton('Cancelar').click();
    fixture.detectChanges();
    expect(raiz().querySelector('#patronNombre')).toBeNull();

    await abrirFicha('Manómetro');
    expect(raiz().querySelector<HTMLInputElement>('#patronNombre')!.value).toBe('Manómetro');
  });

  it('dice si el certificado está vencido, por vencer o vigente, y pesa más cuanto más urge', async () => {
    montar();
    await abrir();

    expect(celdas('p2')[3]).toBe('10 oct 2026 Vencido');
    expect(celdas('p3')[3]).toBe('01 nov 2026 Por vencer');
    expect(celdas('p1')[3]).toBe('31 ene 2027 Vigente');
    const estado = (id: string) => raiz().querySelector(`[data-patron="${id}"] td:nth-child(4) span:last-child`)!;
    expect(estado('p2').className).toContain('font-extrabold');
    expect(estado('p3').className).toContain('font-bold');
    expect(estado('p1').className).toContain('font-normal');
  });

  it('el día del vencimiento todavía vale', async () => {
    montar();
    fixture.detectChanges();
    await responderA(fixture, http, URL, [{ ...PATRONES[0], id: 'hoy', vencimientoCertificado: '2026-10-14' }]);

    expect(celdas('hoy')[3]).toBe('14 oct 2026 Por vencer');
  });

  it('un patrón sin marca lo dice, y uno retirado también', async () => {
    montar();
    await abrir();

    expect(celdas('p2')[0]).toBe('Juego de pesas F1 Sin marca');
    // Lo retirado se ve desde el panel desde el 2026-12-06: se piden los retirados.
    raiz().querySelector<HTMLButtonElement>('[data-segmento="Patrones:Retirados"]')!.click();
    await asentar(fixture);
    expect(celdas('p4')[0]).toBe('Barómetro viejo Sin marca · Retirado');
  });

  it('la fila dice marca y modelo, el código interno y quién lo calibró, cuando los tiene', async () => {
    montar();
    await abrir();

    expect(celdas('p1').slice(0, 3)).toEqual([
      'Termómetro patrón Fluke 1524',
      'T-1 Cód. BB-PAT-003',
      'C-1 Metrología Andina',
    ]);
    expect(celdas('p2').slice(1, 3)).toEqual(['P-1', 'C-2']);
  });

  it('registrar manda la ficha recortada, y lo que quedó en blanco no viaja', async () => {
    montar();
    await abrir();
    abrirAlta();
    escribir('patronNombre', 'Higrómetro');
    escribir('patronModelo', ' HM-40 ');
    escribir('patronSerie', 'H-1');
    escribir('patronCodigo', '  ');
    escribir('patronRango', ' 10 a 90 %HR ');
    escribir('patronResolucion', '0,1 %HR');
    escribir('patronCertificado', 'C-9');
    escribir('patronEmpresa', ' Metrología Andina ');
    escribir('patronCalibrado', '2026-06-30');
    escribir('patronVence', '2027-06-30');
    await asentar(fixture);
    boton('Registrar patrón').click();
    await asentar(fixture);

    const alta = http.expectOne({ method: 'POST', url: URL });
    expect(alta.request.body).toEqual({
      nombre: 'Higrómetro',
      modelo: 'HM-40',
      serie: 'H-1',
      rango: '10 a 90 %HR',
      resolucion: '0,1 %HR',
      certificado: 'C-9',
      empresaCalibradora: 'Metrología Andina',
      fechaCalibracion: '2026-06-30',
      vencimientoCertificado: '2027-06-30',
    });
    expect('codigoInterno' in alta.request.body && alta.request.body.codigoInterno).toBe(undefined);
    alta.flush({ ...PATRONES[0], id: 'p9' });
    await asentar(fixture);
    http.match(URL).forEach((p) => p.flush(PATRONES));
  });

  it('un código interno ocupado se explica con el catálogo, distinto de la serie ocupada', async () => {
    // 2026-10-17: el código interno no se repite entre los vigentes (V35).
    montar();
    await abrir();
    abrirAlta();
    escribir('patronNombre', 'Higrómetro');
    escribir('patronSerie', 'H-1');
    escribir('patronCodigo', 'PT-01');
    escribir('patronCertificado', 'C-9');
    escribir('patronVence', '2027-06-30');
    await asentar(fixture);
    boton('Registrar patrón').click();
    await asentar(fixture);

    http
      .expectOne({ method: 'POST', url: URL })
      .flush(
        { code: 'ERR_EQUIPMENT_019', message: 'A reference standard with that internal code already exists' },
        { status: 409, statusText: 'Conflict' },
      );
    await asentar(fixture);

    expect(raiz().querySelector('[role="alert"]')?.textContent).toContain(
      'Ya hay un equipo patrón vigente con ese código interno.',
    );
  });

  it('una calibración posterior al vencimiento no llega al servidor, y lo dice aparte', async () => {
    montar();
    await abrir();
    abrirAlta();
    escribir('patronNombre', 'Higrómetro');
    escribir('patronSerie', 'H-1');
    escribir('patronCertificado', 'C-9');
    escribir('patronCalibrado', '2027-07-01');
    escribir('patronVence', '2027-06-30');
    boton('Registrar patrón').click();
    await asentar(fixture);

    http.expectNone({ method: 'POST', url: URL });
    expect(raiz().textContent).toContain('no puede ser posterior al vencimiento');
    expect(raiz().textContent).not.toContain('su vencimiento son obligatorios');
  });

  it('calibrar el mismo día que vence vale, y sin fecha de calibración no hay nada que comparar', () => {
    const grupo = (fechaCalibracion: string, vencimientoCertificado: string) =>
      new FormGroup({
        fechaCalibracion: new FormControl(fechaCalibracion),
        vencimientoCertificado: new FormControl(vencimientoCertificado),
      });

    expect(calibracionAntesDelVencimiento(grupo('2027-06-30', '2027-06-30'))).toBeNull();
    expect(calibracionAntesDelVencimiento(grupo('', '2027-06-30'))).toBeNull();
    expect(calibracionAntesDelVencimiento(grupo('2027-07-01', '2027-06-30'))).toEqual({
      calibracionPosterior: true,
    });
  });

  it('registrar manda los cinco campos, sin marca si quedó en blanco', async () => {
    montar();
    await abrir();
    abrirAlta();
    escribir('patronNombre', ' Higrómetro ');
    escribir('patronSerie', 'H-1');
    escribir('patronCertificado', 'C-9');
    escribir('patronVence', '2027-06-30');
    await asentar(fixture);
    boton('Registrar patrón').click();
    await asentar(fixture);

    const alta = http.expectOne({ method: 'POST', url: URL });
    expect(alta.request.body).toEqual({
      nombre: 'Higrómetro',
      marca: undefined,
      serie: 'H-1',
      certificado: 'C-9',
      vencimientoCertificado: '2027-06-30',
    });
    alta.flush({ ...PATRONES[0], id: 'p9' });
    await asentar(fixture);
    http.match(URL).forEach((p) => p.flush(PATRONES));
  });

  it('sin vencimiento no llega al servidor y dice qué falta', async () => {
    montar();
    await abrir();
    abrirAlta();
    escribir('patronNombre', 'Higrómetro');
    escribir('patronSerie', 'H-1');
    escribir('patronCertificado', 'C-9');
    boton('Registrar patrón').click();
    await asentar(fixture);

    http.expectNone({ method: 'POST', url: URL });
    expect(raiz().textContent).toContain('su vencimiento son obligatorios');
  });

  it('editar carga el patrón en el formulario y guarda por su ruta: así se renueva un certificado', async () => {
    montar();
    await abrir();
    await abrirFicha('Juego de pesas F1');

    expect(raiz().querySelector<HTMLInputElement>('#patronSerie')!.value).toBe('P-1');
    // Sin ficha, sus campos quedan en blanco, no con lo del patrón anterior.
    expect(raiz().querySelector<HTMLInputElement>('#patronCodigo')!.value).toBe('');
    escribir('patronCertificado', 'C-2b');
    escribir('patronVence', '2027-10-10');
    boton('Guardar cambios').click();
    await asentar(fixture);

    const cambio = http.expectOne({ method: 'PATCH', url: `${URL}/p2` });
    expect(cambio.request.body.certificado).toBe('C-2b');
    expect(cambio.request.body.vencimientoCertificado).toBe('2027-10-10');
    cambio.flush({ ...PATRONES[1], certificado: 'C-2b' });
    await asentar(fixture);
    http.match(URL).forEach((p) => p.flush(PATRONES));
  });

  it('la ventana de un patrón lleva su nombre por título, y la fila ya no tiene botones (2026-12-06)', async () => {
    montar();
    await abrir();

    expect(raiz().querySelector('td[data-acciones]')).toBeNull();
    await abrirFicha('Manómetro');

    expect(raiz().querySelector('[role="dialog"] h2')?.textContent?.trim()).toBe('Manómetro');
    expect(boton('Guardar cambios')).toBeDefined();
  });

  it('el pie es de tinta: al registrar, «Registrar patrón» en rojo; al corregir, «Guardar cambios» con el disquete (2026-12-17)', async () => {
    montar();
    await abrir();
    abrirAlta();
    const ventana = () => raiz().querySelector('[role="dialog"]')!;

    esperarPieDeTinta(ventana(), {
      principal: 'Registrar patrón',
      claros: ['Cancelar'],
      iconos: {
        Cancelar: 'x',
        'Registrar patrón': 'mas',
      },
    });
    esperarPieAlFondo(pieDeTinta(ventana(), 'Registrar patrón'));

    boton('Cancelar').click();
    fixture.detectChanges();
    await abrirFicha('Manómetro');

    esperarPieDeTinta(ventana(), {
      principal: 'Guardar cambios',
      claros: ['Cancelar'],
      disquete: true,
      iconos: {
        Cancelar: 'x',
        'Guardar cambios': 'disquete',
      },
    });
  });

  it('dice si el certificado escrito está vigente, por vencer o vencido, con la fecha de hoy', async () => {
    montar();
    await abrir();
    const estado = () =>
      raiz().querySelector('[data-estado-certificado]')?.textContent?.replace(/\s+/g, ' ').trim();

    await abrirFicha('Juego de pesas F1');
    expect(estado()).toBe(
      'Vencido hace 4 días. No se ofrece en reportes nuevos hasta renovarlo.',
    );

    escribir('patronVence', '2026-10-15');
    await asentar(fixture);
    expect(estado()).toContain('Vence en 1 día.');

    escribir('patronVence', '2027-10-14');
    await asentar(fixture);
    expect(estado()).toBe('Vigente por 11 meses. Vence el 14 oct 2027.');

    escribir('patronVence', '');
    await asentar(fixture);
    expect(estado()).toBeUndefined();
  });

  it('en los bordes: vence hoy, a 30 días aún avisa, y antes de dos meses cuenta días', async () => {
    montar();
    await abrir();
    const estado = () =>
      raiz().querySelector('[data-estado-certificado]')?.textContent?.replace(/\s+/g, ' ').trim();
    await abrirFicha('Juego de pesas F1');

    escribir('patronVence', '2026-10-14');
    await asentar(fixture);
    expect(estado()).toContain('Vence hoy.');

    escribir('patronVence', '2026-11-13');
    await asentar(fixture);
    expect(estado()).toContain('Vence en 30 días.');

    escribir('patronVence', '2026-12-03');
    await asentar(fixture);
    expect(estado()).toBe('Vigente por 50 días. Vence el 03 dic 2026.');
  });

  it('«Lo que mide» plegado resume el rango y la resolución escritos', async () => {
    montar();
    fixture.detectChanges();
    await responderA(fixture, http, URL, PATRONES);
    abrirAlta();
    escribir('patronRango', ' 0 a 200 kg ');
    escribir('patronResolucion', '0,1 kg');
    await asentar(fixture);

    expect(raiz().textContent).toContain('0 a 200 kg · 0,1 kg');
  });

  it('al corregir un patrón se ofrece su página de incertidumbres; en el alta no (V70, 2026-12-10)', async () => {
    montar();
    await abrir();
    await abrirFicha('Termómetro patrón');

    const enlace = raiz().querySelector('[data-incertidumbres]')!;

    expect(enlace.getAttribute('href')).toBe('/catalogo/patrones/p1/incertidumbres');
    expect(enlace.textContent).toContain('Incertidumbres del certificado');
  });

  it('con cambios sin guardar el enlace a las incertidumbres se apaga: salir perdería lo escrito', async () => {
    montar();
    await abrir();
    await abrirFicha('Termómetro patrón');
    expect(raiz().querySelector('[data-incertidumbres]')).not.toBeNull();

    escribir('patronSerie', 'T-9');
    await asentar(fixture);

    expect(raiz().querySelector('[data-incertidumbres]')).toBeNull();

    const bloqueado = raiz().querySelector<HTMLButtonElement>('[data-incertidumbres-bloqueado]')!;

    expect(bloqueado.disabled).toBe(true);
    expect(raiz().textContent).toContain('antes de abrir sus incertidumbres');
  });

  it('«Renovar el certificado» vacía el certificado y sus fechas, y deja la empresa', async () => {
    montar();
    await abrir();
    await abrirFicha('Termómetro patrón');
    raiz().querySelector<HTMLButtonElement>('[data-renovar]')!.click();
    await asentar(fixture);

    const valor = (id: string) => raiz().querySelector<HTMLInputElement>(`#${id}`)!.value;
    expect(['patronCertificado', 'patronCalibrado', 'patronVence'].map(valor)).toEqual(['', '', '']);
    expect(valor('patronEmpresa')).toBe('Metrología Andina');
    expect(valor('patronSerie')).toBe('T-1');

    // Sin el certificado nuevo no se guarda.
    boton('Guardar cambios').click();
    await asentar(fixture);
    http.expectNone({ method: 'PATCH', url: `${URL}/p1` });
    expect(raiz().textContent).toContain('su vencimiento son obligatorios');
  });

  describe('la empresa calibradora sugiere las ya usadas (2026-12-06)', () => {
    const conEmpresas = [
      PATRONES[0],
      { ...PATRONES[1], empresaCalibradora: 'Metrolab Colombia' },
      // La misma que la primera escrita de otra forma: no se repite.
      { ...PATRONES[2], empresaCalibradora: 'metrologia andina' },
    ];
    const sugeridas = () =>
      [...raiz().querySelectorAll('[data-empresa]')].map((e) => e.textContent?.trim());
    const empresa = () => raiz().querySelector<HTMLInputElement>('#patronEmpresa')!;

    async function abrirConEmpresas(): Promise<void> {
      montar();
      fixture.detectChanges();
      await responderA(fixture, http, URL, conEmpresas);
      abrirAlta();
      empresa().dispatchEvent(new Event('focus'));
      await asentar(fixture);
    }

    it('al entrar en el campo, las usadas sin repetir; al escribir, las que casan sin tildes', async () => {
      await abrirConEmpresas();
      expect(sugeridas()).toEqual(['Metrolab Colombia', 'Metrología Andina']);

      escribir('patronEmpresa', 'andina');
      await asentar(fixture);
      expect(sugeridas()).toEqual(['Metrología Andina']);
    });

    it('sin entrar en el campo no sugiere nada, y la ya escrita entera no se vuelve a ofrecer', async () => {
      montar();
      fixture.detectChanges();
      await responderA(fixture, http, URL, conEmpresas);
      abrirAlta();
      await asentar(fixture);
      expect(sugeridas()).toEqual([]);

      empresa().dispatchEvent(new Event('focus'));
      escribir('patronEmpresa', 'Metrolab Colombia');
      await asentar(fixture);
      expect(sugeridas()).toEqual([]);
    });

    it('ofrece como mucho cinco', async () => {
      montar();
      fixture.detectChanges();
      await responderA(
        fixture,
        http,
        URL,
        Array.from({ length: 7 }, (_, i) => ({
          ...PATRONES[0],
          id: `pat-e${i}`,
          empresaCalibradora: `Empresa ${i}`,
        })),
      );
      abrirAlta();
      empresa().dispatchEvent(new Event('focus'));
      await asentar(fixture);

      expect(sugeridas()).toHaveLength(5);
    });

    it('elegir una la pone, y se puede escribir otra que nadie usó', async () => {
      await abrirConEmpresas();
      raiz()
        .querySelectorAll<HTMLElement>('[data-empresa]')[0]
        .dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true }));
      await asentar(fixture);
      expect(empresa().value).toBe('Metrolab Colombia');
      expect(sugeridas()).toEqual([]);

      empresa().dispatchEvent(new Event('focus'));
      escribir('patronEmpresa', 'Calibraciones del Llano');
      await asentar(fixture);
      expect(sugeridas()).toEqual([]);
      expect(empresa().value).toBe('Calibraciones del Llano');
    });
  });

  it('editar uno con ficha la carga entera', async () => {
    montar();
    await abrir();
    await abrirFicha('Termómetro patrón');

    const valor = (id: string) => raiz().querySelector<HTMLInputElement>(`#${id}`)!.value;
    expect(
      ['patronModelo', 'patronCodigo', 'patronRango', 'patronResolucion', 'patronEmpresa', 'patronCalibrado'].map(valor),
    ).toEqual(['1524', 'BB-PAT-003', '-50 a 150 °C', '0,01 °C', 'Metrología Andina', '2026-01-31']);
  });

  it('retirar va junto a la equis, pregunta en el pie, y solo «Sí, retirar» retira (2026-12-06)', async () => {
    montar();
    await abrir();
    await abrirFicha('Manómetro');
    const retirar = raiz().querySelector<HTMLButtonElement>('[data-retirar]')!;

    retirar.click();
    await asentar(fixture);
    http.expectNone({ method: 'DELETE', url: `${URL}/p3` });
    expect(retirar.getAttribute('aria-pressed')).toBe('true');
    expect(raiz().querySelector('[data-confirmar-retiro]')!.textContent).toContain(
      '¿Retirar el patrón «Manómetro»?',
    );
    expect(raiz().querySelector('[data-botones]')).toBeNull();

    boton('No, volver').click();
    await asentar(fixture);
    expect(raiz().querySelector('[data-confirmar-retiro]')).toBeNull();
    // Vuelve el pie de tinta, el mismo de antes de preguntar (QA, 2026-12-18).
    esperarPieDeTinta(raiz().querySelector('[role="dialog"]')!, {
      principal: 'Guardar cambios',
      claros: ['Cancelar'],
      disquete: true,
      iconos: { Cancelar: 'x', 'Guardar cambios': 'disquete' },
    });

    retirar.click();
    await asentar(fixture);
    boton('Sí, retirar').click();
    await asentar(fixture);
    http.expectOne({ method: 'DELETE', url: `${URL}/p3` }).flush(null);
    await asentar(fixture);
    http.match(URL).forEach((p) => p.flush(PATRONES));
    await asentar(fixture);
    // Retirado, la ventana se cierra.
    expect(raiz().querySelector('[role="dialog"]')).toBeNull();
  });

  it('sin equipment.write se ve y no se toca', async () => {
    montar(['equipment.read']);
    await abrir();

    expect(raiz().querySelector('#patronNombre')).toBeNull();
    expect(raiz().querySelector('[data-nombre]')).toBeNull();
    expect(boton('Nuevo patrón')).toBeUndefined();
  });

  it('el certificado del panel deja solo los vencidos, y vencido y por vencer van en rojo (2026-12-06)', async () => {
    montar();
    await abrir();

    raiz().querySelector<HTMLButtonElement>('[data-segmento="Certificado:Vencidos"]')!.click();
    await asentar(fixture);

    expect(ids()).toEqual(['p2']);
    expect([...raiz().querySelectorAll('[data-ficha]')].map((f) => f.textContent?.trim())).toEqual([
      'Certificado: vencido',
    ]);
    expect(
      raiz().querySelector('[data-patron="p2"] td:nth-child(4) span:last-child')?.className ?? '',
    ).toContain('text-accent-700');
  });

  /**
   * El PDF del certificado y su lectura (2026-12-19, maqueta «La ventana del patrón»). Todo inventado:
   * ningún laboratorio ni certificado de verdad.
   */
  describe('el certificado en PDF y su lectura', () => {
    const HUELLA = 'f'.repeat(64);
    const HUELLA_ANTERIOR = 'e'.repeat(64);
    const URL_DISPONIBILIDAD = `${URL}/certificate-reading`;
    const CON_CERTIFICADO = [
      {
        id: 'p9',
        nombre: 'Termohigrómetro de ejemplo',
        serie: 'TH-0000',
        certificado: 'LE-2025-0398',
        empresaCalibradora: 'Laboratorio de ejemplo',
        fechaCalibracion: '2025-11-12',
        vencimientoCertificado: '2026-11-12',
        incertidumbres: [
          { idUnidad: ID_CELSIUS, incertidumbre: 0.3, factorCobertura: 2 },
          { idUnidad: ID_HR, incertidumbre: 1.8, factorCobertura: 2 },
        ],
        estadoActivo: true,
        certificadoPdf: {
          huella: HUELLA,
          nombre: 'LE-2025-0398.pdf',
          paginas: 3,
          tamanoBytes: 421888,
          subido: '2025-11-14T15:00:00Z',
          subidoPor: 'Ana Admin',
        },
        certificadosAnteriores: [
          {
            id: 'a1',
            certificado: 'LE-2024-0371',
            empresaCalibradora: 'Laboratorio de ejemplo',
            fechaCalibracion: '2024-11-10',
            vencimiento: '2025-11-10',
            reemplazado: '2025-11-14T15:00:00Z',
            pdf: { huella: HUELLA_ANTERIOR, nombre: 'LE-2024-0371.pdf', paginas: 2, tamanoBytes: 300000 },
          },
          {
            id: 'a2',
            certificado: 'LE-2023-0344',
            empresaCalibradora: null,
            fechaCalibracion: '2023-11-08',
            vencimiento: '2024-11-08',
            reemplazado: '2024-11-10T15:00:00Z',
            pdf: null,
          },
        ],
      },
    ];
    const ADMIN = ['equipment.read', 'equipment.write', 'equipment-certificate.read', 'equipment-certificate.write'];

    const { createObjectURL, revokeObjectURL } = globalThis.URL;
    beforeEach(() => {
      globalThis.URL.createObjectURL = () => 'blob:prueba/1';
      globalThis.URL.revokeObjectURL = () => undefined;
    });
    afterEach(() => {
      globalThis.URL.createObjectURL = createObjectURL;
      globalThis.URL.revokeObjectURL = revokeObjectURL;
    });

    const panel = () => raiz().querySelector<HTMLElement>('[data-pdf-vigente]');
    const texto = (el: Element | null | undefined) => el?.textContent?.replace(/\s+/g, ' ').trim();

    /** Abre la ventana del patrón con su certificado y responde a lo que pida al abrirse. */
    async function abrirConCertificado(
      autoridades: readonly string[] = ADMIN,
      lecturaDisponible: boolean | null = true,
    ): Promise<void> {
      montar(autoridades);
      fixture.detectChanges();
      await responderA(fixture, http, URL, CON_CERTIFICADO);
      await abrirFicha('Termohigrómetro de ejemplo');
      if (lecturaDisponible !== null) {
        await responderA(fixture, http, URL_DISPONIBILIDAD, {
          lecturaDisponible,
          maximoBytes: 20971520,
          maximoPaginas: 30,
        });
      }
      await responderALasUnidades(fixture, http);
    }

    it('al corregir: el PDF vigente con «Ver», «Descargar» y «Leer un certificado nuevo», y lo que declara', async () => {
      await abrirConCertificado();

      expect(texto(panel()!.querySelector('[data-nombre-pdf]'))).toBe('LE-2025-0398.pdf');
      expect(texto(panel()!.querySelector('[data-datos-pdf]'))).toBe(
        '3 páginas · 412 KB · subido el 14 nov 2025 por Ana Admin',
      );
      esperarIconos(panel()!, { Ver: 'ojo', Descargar: 'descargar', 'Leer un certificado nuevo': 'esquinas' });
      expect(texto(raiz().querySelector('[data-nota-lectura]'))).toBe(
        'Al renovar: suba el PDF nuevo y el sistema propone el número, las fechas, el laboratorio y las incertidumbres. Usted los revisa antes de guardar.',
      );
      expect(texto(raiz().querySelector('[data-resumen-incertidumbres]'))).toBe(
        '°C: U 0,3 (k = 2) · %HR: U 1,8 (k = 2)',
      );
    });

    it('«subido el …» es el día de Bogotá, no el de Greenwich: un PDF subido a las 8:30 de la noche es de ese día', async () => {
      const antes = process.env['TZ'];
      process.env['TZ'] = 'America/Bogota';
      try {
        const deNoche = {
          ...CON_CERTIFICADO[0],
          certificadoPdf: { ...CON_CERTIFICADO[0].certificadoPdf, subido: '2026-12-20T01:30:00Z' },
        };
        montar(ADMIN);
        fixture.detectChanges();
        await responderA(fixture, http, URL, [deNoche]);
        await abrirFicha('Termohigrómetro de ejemplo');
        await responderA(fixture, http, URL_DISPONIBILIDAD, { lecturaDisponible: true });
        await responderALasUnidades(fixture, http);

        expect(texto(panel()!.querySelector('[data-datos-pdf]'))).toContain('subido el 19 dic 2026');
      } finally {
        if (antes === undefined) {
          delete process.env['TZ'];
        } else {
          process.env['TZ'] = antes;
        }
      }
    });

    it('del PDF vigente dice lo que el contrato traiga, sin frases a medias', async () => {
      const aMedias = {
        ...CON_CERTIFICADO[0],
        certificadoPdf: { huella: HUELLA },
        certificadosAnteriores: [{ id: 'a9', vencimiento: '2025-11-10', pdf: null }],
      };
      montar(ADMIN);
      fixture.detectChanges();
      await responderA(fixture, http, URL, [aMedias]);
      await abrirFicha('Termohigrómetro de ejemplo');
      await responderA(fixture, http, URL_DISPONIBILIDAD, { lecturaDisponible: true });
      await responderALasUnidades(fixture, http);

      expect(texto(panel()!.querySelector('[data-nombre-pdf]'))).toBe('PDF del certificado');
      expect(texto(panel()!.querySelector('[data-datos-pdf]'))).toBe('');
      expect(texto(raiz().querySelector('[data-anterior="a9"] td'))).toBe('—');
    });

    it('el botón de leer no aparece hasta saber si el servidor lee, para que su nombre no cambie delante', async () => {
      await abrirConCertificado(ADMIN, null);

      expect(raiz().querySelector('[data-leer-certificado]')).toBeNull();
      expect(raiz().querySelector('[data-nota-lectura]')).toBeNull();

      await responderA(fixture, http, URL_DISPONIBILIDAD, { lecturaDisponible: true });
      expect(texto(raiz().querySelector('[data-leer-certificado]'))).toBe('Leer un certificado nuevo');
    });

    it('si no se pudo saber si el servidor lee, ofrece subir el PDF, que siempre se puede', async () => {
      await abrirConCertificado(ADMIN, null);
      await responderA(fixture, http, URL_DISPONIBILIDAD, null, { status: 503, statusText: 'Unavailable' });

      expect(texto(raiz().querySelector('[data-leer-certificado]'))).toBe('Subir el PDF del certificado');
    });

    it('sin clave en el servidor, el botón es «Subir el PDF del certificado» y nada sale del servidor (R15)', async () => {
      await abrirConCertificado(ADMIN, false);

      expect(botonDe(panel()!, 'Subir el PDF del certificado').querySelector('[data-icono="subir"]')).not.toBeNull();
      expect(texto(raiz().querySelector('[data-nota-lectura]'))).toContain('Nada sale del servidor.');
    });

    it('un ingeniero ve y descarga el PDF, pero no sube ni lee: y no pregunta si hay lectura (R15)', async () => {
      await abrirConCertificado(['equipment.read', 'equipment.write', 'equipment-certificate.read'], null);

      expect(texto(panel())).toContain('LE-2025-0398.pdf');
      expect(raiz().querySelector('[data-leer-certificado]')).toBeNull();
      expect(raiz().querySelector('[data-nota-lectura]')).toBeNull();
      http.expectNone(URL_DISPONIBILIDAD);
      expect(raiz().querySelector('[data-ver-pdf]')).not.toBeNull();
    });

    it('sin las autoridades del certificado no hay panel ni «Ver» en los anteriores', async () => {
      await abrirConCertificado(['equipment.read', 'equipment.write'], null);

      expect(panel()).toBeNull();
      expect(raiz().querySelector('[data-ver-anterior]')).toBeNull();
      expect(texto(raiz().querySelector('[data-anterior="a1"] td[data-etiqueta="PDF"]'))).toBe('Guardado');
      http.expectNone(URL_DISPONIBILIDAD);
    });

    it('en el alta no hay panel del certificado ni certificados anteriores', async () => {
      montar(ADMIN);
      fixture.detectChanges();
      await responderA(fixture, http, URL, CON_CERTIFICADO);
      abrirAlta();
      await asentar(fixture);

      expect(panel()).toBeNull();
      expect(raiz().querySelector('[data-certificados-anteriores]')).toBeNull();
      http.expectNone(URL_DISPONIBILIDAD);
    });

    it('los certificados anteriores, el más reciente primero, con «Ver» o diciendo que se escribió a mano', async () => {
      await abrirConCertificado();

      const filas = [...raiz().querySelectorAll('[data-anterior]')];
      expect(filas.map((fila) => texto(fila.querySelector('td')))).toEqual(['LE-2024-0371', 'LE-2023-0344']);
      expect(texto(filas[0].querySelector('td[data-etiqueta="Venció"]'))).toBe('10 nov 2025');
      expect(texto(filas[1].querySelector('td[data-etiqueta="PDF"]'))).toBe('Sin PDF: se escribió a mano');

      filas[0].querySelector<HTMLButtonElement>('[data-ver-anterior]')!.click();
      await asentar(fixture);
      http
        .expectOne(`${URL}/p9/certificates/${HUELLA_ANTERIOR}`)
        .flush(new Blob(['%PDF-1.7']), { headers: { 'Content-Disposition': 'inline; filename="LE-2024-0371.pdf"' } });
      await asentar(fixture);

      const visor = raiz().querySelector('[data-pdf-del-certificado]')!;
      expect(texto(visor.querySelector('h2'))).toBe('LE-2024-0371.pdf');
      expect(texto(visor.querySelector('p'))).toBe('Termohigrómetro de ejemplo · Certificado LE-2024-0371');
    });

    it('«Ver» abre el PDF vigente encima y, al cerrarlo, el foco vuelve a la ventana del patrón', async () => {
      await abrirConCertificado();
      const ver = raiz().querySelector<HTMLButtonElement>('[data-ver-pdf]')!;
      ver.focus();
      ver.click();
      await asentar(fixture);
      http.expectOne(`${URL}/p9/certificates/${HUELLA}`).flush(new Blob(['%PDF-1.7']));
      await asentar(fixture);

      const visor = raiz().querySelector<HTMLElement>('[data-pdf-del-certificado]')!;
      // Fuera de la ventana del patrón: su Escape no la cierra también.
      expect(visor.closest('[data-ventana-de-alta]')).toBeNull();
      visor.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
      await asentar(fixture);

      expect(raiz().querySelector('[data-pdf-del-certificado]')).toBeNull();
      expect(raiz().querySelector('[data-ventana-de-alta]')).not.toBeNull();
      expect(document.activeElement).toBe(ver);
    });

    it('«Descargar» trae el PDF vigente por su huella', async () => {
      await abrirConCertificado();
      const clics: string[] = [];
      const clicOriginal = HTMLAnchorElement.prototype.click;
      HTMLAnchorElement.prototype.click = function () {
        clics.push(this.download);
      };
      try {
        raiz().querySelector<HTMLButtonElement>('[data-descargar-pdf]')!.click();
        await asentar(fixture);
        http
          .expectOne(`${URL}/p9/certificates/${HUELLA}`)
          .flush(new Blob(['%PDF-1.7']), { headers: { 'Content-Disposition': 'inline; filename="LE-2025-0398.pdf"' } });
        await asentar(fixture);
      } finally {
        HTMLAnchorElement.prototype.click = clicOriginal;
      }

      expect(clics).toEqual(['LE-2025-0398.pdf']);
    });

    it('con cambios sin guardar no se sube un certificado: al volver se perderían', async () => {
      await abrirConCertificado();
      escribir('patronNombre', 'Otro nombre');
      await asentar(fixture);

      const leer = raiz().querySelector<HTMLButtonElement>('[data-leer-certificado]')!;
      expect(leer.getAttribute('aria-disabled')).toBe('true');
      expect(texto(raiz().querySelector('[data-nota-lectura]'))).toBe(
        'Guarde o cancele los cambios de este patrón antes de subir un certificado: al volver se perderían.',
      );
      leer.click();
      await asentar(fixture);
      expect(raiz().querySelector('[data-leer-certificado][role="dialog"], app-ventana-leer-certificado')).toBeNull();
    });

    it('al guardar lo leído, el formulario del patrón se rehace con lo guardado, y el foco vuelve al botón', async () => {
      await abrirConCertificado();
      const leer = raiz().querySelector<HTMLButtonElement>('[data-leer-certificado]')!;
      leer.focus();
      leer.click();
      await asentar(fixture);

      const ventana = raiz().querySelector<HTMLElement>('app-ventana-leer-certificado')!;
      expect(ventana.closest('[data-ventana-de-alta]')).toBeNull();
      const entrada = ventana.querySelector<HTMLInputElement>('#certificado-archivo')!;
      Object.defineProperty(entrada, 'files', {
        value: [new File(['%PDF-1.7'], 'certificado-TH-0000-2026.pdf', { type: 'application/pdf' })],
      });
      entrada.dispatchEvent(new Event('change'));
      await asentar(fixture);
      botonDe(ventana, 'Leer certificado').click();
      await asentar(fixture);
      await responderA(fixture, http, `${URL}/p9/certificate-readings?leer=true`, {
        id: 'lec1',
        estado: 'SUBIDA',
        motivo: null,
        archivo: { huella: 'a'.repeat(64), nombre: 'certificado-TH-0000-2026.pdf', paginas: 3, tamanoBytes: 8 },
        propuesta: null,
      });
      escribir('certificado-certificado', 'LE-2026-0412');
      escribir('certificado-vencimientoCertificado', '2027-11-12');
      await asentar(fixture);
      botonDe(ventana, 'Guardar').click();
      await asentar(fixture);

      const nuevo = {
        ...CON_CERTIFICADO[0],
        certificado: 'LE-2026-0412',
        vencimientoCertificado: '2027-11-12',
        certificadoPdf: { ...CON_CERTIFICADO[0].certificadoPdf, huella: 'a'.repeat(64), nombre: 'certificado-TH-0000-2026.pdf' },
      };
      http.expectOne(`${URL}/p9/certificates`).flush(nuevo);
      await asentar(fixture);
      // Lo que se guarda caduca el catálogo: la lista se vuelve a pedir.
      http.match(URL).forEach((peticion) => peticion.flush([nuevo]));
      await asentar(fixture);

      expect(raiz().querySelector<HTMLInputElement>('#patronCertificado')!.value).toBe('LE-2026-0412');
      expect(raiz().querySelector<HTMLInputElement>('#patronVence')!.value).toBe('2027-11-12');
      expect(texto(panel()!.querySelector('[data-nombre-pdf]'))).toBe('certificado-TH-0000-2026.pdf');

      botonDe(ventana, 'Cerrar').click();
      await asentar(fixture);
      expect(raiz().querySelector('app-ventana-leer-certificado')).toBeNull();
      expect(document.activeElement).toBe(raiz().querySelector('[data-leer-certificado]'));
    });

    /** Abre la ventana de leer, sube el PDF sin leerlo y escribe un certificado nuevo, listo para guardar. */
    async function irAGuardarUnCertificadoNuevo(): Promise<HTMLElement> {
      await abrirConCertificado();
      raiz().querySelector<HTMLButtonElement>('[data-leer-certificado]')!.click();
      await asentar(fixture);
      const ventana = raiz().querySelector<HTMLElement>('app-ventana-leer-certificado')!;
      const entrada = ventana.querySelector<HTMLInputElement>('#certificado-archivo')!;
      Object.defineProperty(entrada, 'files', {
        value: [new File(['%PDF-1.7'], 'certificado-TH-0000-2026.pdf', { type: 'application/pdf' })],
      });
      entrada.dispatchEvent(new Event('change'));
      await asentar(fixture);
      botonDe(ventana, 'Leer certificado').click();
      await asentar(fixture);
      await responderA(fixture, http, `${URL}/p9/certificate-readings?leer=true`, {
        id: 'lec1',
        estado: 'SUBIDA',
        motivo: null,
        archivo: { huella: 'a'.repeat(64), nombre: 'certificado-TH-0000-2026.pdf', paginas: 3, tamanoBytes: 8 },
        propuesta: null,
      });
      escribir('certificado-certificado', 'LE-2026-0412');
      escribir('certificado-vencimientoCertificado', '2027-11-12');
      await asentar(fixture);

      return ventana;
    }

    const NUEVO = {
      ...CON_CERTIFICADO[0],
      certificado: 'LE-2026-0412',
      vencimientoCertificado: '2027-11-12',
    };
    const guardarCambios = () =>
      [...raiz().querySelectorAll<HTMLButtonElement>('[data-botones] button')].find(
        (b) => b.textContent?.trim() === 'Guardar cambios',
      )!;

    it('si guardar queda sin respuesta y luego dice «ya se guardó», al cerrar vuelve a pedir el patrón y hasta entonces no deja guardar', async () => {
      const ventana = await irAGuardarUnCertificadoNuevo();

      botonDe(ventana, 'Guardar').click();
      await asentar(fixture);
      await responderA(fixture, http, `${URL}/p9/certificates`, null, { status: 0, statusText: 'Unknown' });
      // No se sabe si se guardó: la lista se vuelve a pedir, y llega todavía la vieja.
      http.match(URL).forEach((peticion) => peticion.flush(CON_CERTIFICADO));
      await asentar(fixture);
      expect(guardarCambios().disabled).toBe(true);

      botonDe(ventana, 'Guardar').click();
      await asentar(fixture);
      await responderA(fixture, http, `${URL}/p9/certificates`, { code: 'ERR_EQUIPMENT_037' }, {
        status: 409,
        statusText: 'Conflict',
      });
      http.match(URL).forEach((peticion) => peticion.flush(CON_CERTIFICADO));
      await asentar(fixture);

      botonDe(ventana, 'Cancelar').click();
      await asentar(fixture);
      expect(raiz().querySelector('app-ventana-leer-certificado')).toBeNull();
      // Mientras vuelve, el formulario tiene el certificado de antes y «Guardar cambios» sigue apagado.
      expect(raiz().querySelector<HTMLInputElement>('#patronCertificado')!.value).toBe('LE-2025-0398');
      expect(guardarCambios().disabled).toBe(true);
      expect(texto(raiz().querySelector('[data-por-recargar]'))).toBe(
        'Comprobando cómo quedó el certificado antes de dejar guardar…',
      );
      guardarCambios().click();
      http.expectNone({ method: 'PATCH', url: `${URL}/p9` });

      await responderA(fixture, http, `${URL}/p9`, NUEVO);

      expect(raiz().querySelector<HTMLInputElement>('#patronCertificado')!.value).toBe('LE-2026-0412');
      expect(guardarCambios().disabled).toBe(false);
      expect(raiz().querySelector('[data-por-recargar]')).toBeNull();
    });

    it('si guardar sale bien pero la lista no se puede recargar, al volver a abrir el patrón trae lo guardado', async () => {
      const ventana = await irAGuardarUnCertificadoNuevo();

      botonDe(ventana, 'Guardar').click();
      await asentar(fixture);
      await responderA(fixture, http, `${URL}/p9/certificates`, NUEVO);
      http.match(URL).forEach((peticion) => peticion.flush(null, { status: 503, statusText: 'Unavailable' }));
      await asentar(fixture);
      botonDe(ventana, 'Cerrar').click();
      await asentar(fixture);

      boton('Cancelar').click();
      await asentar(fixture);
      // De la lista en la caché, que ya tiene lo guardado: no se pidió otra vez.
      await abrirFicha('Termohigrómetro de ejemplo');

      expect(raiz().querySelector<HTMLInputElement>('#patronCertificado')!.value).toBe('LE-2026-0412');
    });

    describe('casos límite (QA, ronda completa 2)', () => {
      const CON_PDF_NUEVO = {
        ...NUEVO,
        certificadoPdf: { ...CON_CERTIFICADO[0].certificadoPdf, huella: 'a'.repeat(64), nombre: 'certificado-TH-0000-2026.pdf' },
      };

      /** Guarda en la ventana y responde {@code status} sin cuerpo: no se sabe cómo quedó el patrón. */
      async function guardarSinRespuesta(ventana: HTMLElement): Promise<void> {
        botonDe(ventana, 'Guardar').click();
        await asentar(fixture);
        await responderA(fixture, http, `${URL}/p9/certificates`, null, { status: 0, statusText: 'Unknown' });
        http.match(URL).forEach((peticion) => peticion.flush(CON_CERTIFICADO));
        await asentar(fixture);
      }

      it('si tras un guardado incierto el segundo sale bien, al cerrar no vuelve a pedir el patrón y deja guardar', async () => {
        const ventana = await irAGuardarUnCertificadoNuevo();
        await guardarSinRespuesta(ventana);

        botonDe(ventana, 'Guardar').click();
        await asentar(fixture);
        await responderA(fixture, http, `${URL}/p9/certificates`, CON_PDF_NUEVO);
        http.match(URL).forEach((peticion) => peticion.flush([CON_PDF_NUEVO]));
        await asentar(fixture);
        botonDe(ventana, 'Cerrar').click();
        await asentar(fixture);

        http.expectNone(`${URL}/p9`);
        expect(guardarCambios().disabled).toBe(false);
        expect(raiz().querySelector('[data-por-recargar]')).toBeNull();
      });

      it('«Ver el PDF» del paso 3 cierra la ventana de leer y abre el PDF recién guardado', async () => {
        const ventana = await irAGuardarUnCertificadoNuevo();
        botonDe(ventana, 'Guardar').click();
        await asentar(fixture);
        await responderA(fixture, http, `${URL}/p9/certificates`, CON_PDF_NUEVO);
        http.match(URL).forEach((peticion) => peticion.flush([CON_PDF_NUEVO]));
        await asentar(fixture);

        botonDe(ventana, 'Ver el PDF').click();
        await asentar(fixture);
        http.expectOne(`${URL}/p9/certificates/${'a'.repeat(64)}`).flush(new Blob(['%PDF-1.7']));
        await asentar(fixture);

        expect(raiz().querySelector('app-ventana-leer-certificado')).toBeNull();
        expect(texto(raiz().querySelector('[data-pdf-del-certificado] h2'))).toBe('certificado-TH-0000-2026.pdf');
      });

      it('«Descargar» pulsado otra vez mientras descarga no lo pide dos veces', async () => {
        await abrirConCertificado();
        const clicOriginal = HTMLAnchorElement.prototype.click;
        HTMLAnchorElement.prototype.click = () => undefined;
        try {
          const descargar = raiz().querySelector<HTMLButtonElement>('[data-descargar-pdf]')!;
          descargar.click();
          await asentar(fixture);
          expect(descargar.getAttribute('aria-disabled')).toBe('true');
          descargar.click();
          await asentar(fixture);

          http.expectOne(`${URL}/p9/certificates/${'f'.repeat(64)}`).flush(new Blob(['%PDF-1.7']));
          await asentar(fixture);
        } finally {
          HTMLAnchorElement.prototype.click = clicOriginal;
        }
      });

      it('si se cancela el patrón mientras se vuelve a pedir, lo que llega no lo vuelve a abrir', async () => {
        const ventana = await irAGuardarUnCertificadoNuevo();
        await guardarSinRespuesta(ventana);
        botonDe(ventana, 'Cancelar').click();
        await asentar(fixture);
        const recarga = http.expectOne(`${URL}/p9`);

        boton('Cancelar').click();
        await asentar(fixture);
        expect(raiz().querySelector('[data-ventana-de-alta]')).toBeNull();
        recarga.flush(NUEVO);
        await asentar(fixture);

        expect(raiz().querySelector('[data-ventana-de-alta]')).toBeNull();
      });

      it('si volver a pedir el patrón falla, lo dice y sigue sin dejar guardar', async () => {
        const ventana = await irAGuardarUnCertificadoNuevo();
        await guardarSinRespuesta(ventana);
        botonDe(ventana, 'Cancelar').click();
        await asentar(fixture);

        await responderA(fixture, http, `${URL}/p9`, null, { status: 503, statusText: 'Unavailable' });

        expect(texto(raiz().querySelector('[data-por-recargar]'))).toBe(
          'No se pudo volver a pedir el patrón: cierre esta ventana y ábralo de nuevo antes de guardar.',
        );
        expect(guardarCambios().disabled).toBe(true);
      });

      it('cancelar olvida la recarga pendiente: al volver a abrir el patrón se puede guardar', async () => {
        const ventana = await irAGuardarUnCertificadoNuevo();
        await guardarSinRespuesta(ventana);
        botonDe(ventana, 'Cancelar').click();
        await asentar(fixture);
        const recarga = http.expectOne(`${URL}/p9`);

        boton('Cancelar').click();
        await asentar(fixture);
        await abrirFicha('Termohigrómetro de ejemplo');

        expect(raiz().querySelector('[data-por-recargar]')).toBeNull();
        expect(guardarCambios().disabled).toBe(false);
        recarga.flush(NUEVO);
        await asentar(fixture);
      });

      it('quien sube certificados pero no tiene la de lectura no ve «Ver» ni «Descargar»', async () => {
        await abrirConCertificado(['equipment.read', 'equipment.write', 'equipment-certificate.write']);

        expect(raiz().querySelector('[data-leer-certificado]')).not.toBeNull();
        expect(raiz().querySelector('[data-ver-pdf]')).toBeNull();
        expect(raiz().querySelector('[data-descargar-pdf]')).toBeNull();
      });

      it('sin clave en el servidor, la ventana que se abre es la de subir el PDF, no la de leer', async () => {
        await abrirConCertificado(ADMIN, false);
        raiz().querySelector<HTMLButtonElement>('[data-leer-certificado]')!.click();
        await asentar(fixture);

        expect(texto(raiz().querySelector('app-ventana-leer-certificado h2'))).toBe('Subir el PDF del certificado');
      });
    });
  });
});

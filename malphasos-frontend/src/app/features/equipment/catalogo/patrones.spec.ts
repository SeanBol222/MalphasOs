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
});

import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar } from '../../../../testing/pantalla';
import { esperarPieDeTinta } from '../../../../testing/pie-de-ventana';
import {
  ADMITIDOS_DE_CALIBRACION,
  calibracion,
  ID_TEMPERATURA_CAL,
  PATRONES_DE_CALIBRACION,
  TEMPERATURA,
  urlPatronesDelParametro,
} from '../../../../testing/calibracion';
import { ID_REPORTE } from '../../../../testing/reportes';
import { fechaCorta, fechaIso } from '../../../core/fechas';
import { VentanaDePatrones } from './ventana-de-patrones';

describe('La ventana para elegir el patrón de un parámetro', () => {
  let fixture: ComponentFixture<VentanaDePatrones>;
  let http: HttpTestingController;
  let cerrada: number;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades: ['report.write'] }),
      ],
    });
    fixture = TestBed.createComponent(VentanaDePatrones);
    http = TestBed.inject(HttpTestingController);
    cerrada = 0;
    fixture.componentInstance.cerrar.subscribe(() => (cerrada += 1));
    fixture.componentRef.setInput('idReporte', ID_REPORTE);
    fixture.componentRef.setInput('parametro', TEMPERATURA);
    fixture.componentRef.setInput('admitidos', ADMITIDOS_DE_CALIBRACION[0].patrones);
    fixture.componentRef.setInput('catalogo', PATRONES_DE_CALIBRACION);
    await asentar(fixture);
  });

  const raiz = () => fixture.nativeElement as HTMLElement;
  const opcion = (id: string) => raiz().querySelector<HTMLElement>(`[data-opcion="${id}"]`)!;
  const casillaDe = (id: string) => opcion(id).querySelector<HTMLInputElement>('input')!;
  const usar = () => raiz().querySelector<HTMLButtonElement>('[data-usar]')!;

  async function alternar(id: string): Promise<void> {
    casillaDe(id).click();
    await asentar(fixture);
  }

  it('ofrece los admitidos con su U en la unidad del parámetro, y el puesto ya elegido', async () => {
    expect(raiz().textContent).toContain('Calibración · Temperatura · °C');
    expect(casillaDe('pat-ta218b').checked).toBe(true);
    expect(opcion('pat-ta218b').classList).toContain('bg-ink');
    expect(opcion('pat-ta218b').textContent).toContain('0,3 °C (k = 2)');
    expect(opcion('pat-sdl200').textContent).toContain('0,2 °C (k = 2)');
    expect(casillaDe('pat-sdl200').disabled).toBe(false);
    // Nada que cambiar todavía.
    expect(usar().disabled).toBe(true);
  });

  it('el pie es de tinta, fuera de lo que se desplaza: «Cancelar» claro y el botón de usar en rojo (2026-12-17)', async () => {
    await alternar('pat-sdl200');

    const pie = esperarPieDeTinta(raiz(), {
      principal: 'Usar estos 2 patrones',
      claros: ['Cancelar'],
      iconos: {
        Cancelar: 'x',
        'Usar estos 2 patrones': 'flecha',
      },
    });

    expect(pie.closest('.overflow-y-auto')).toBeNull();
  });

  it('no deja elegir uno vencido ni uno sin U para la unidad, y dice dónde arreglarlo', async () => {
    expect(casillaDe('pat-vencido').disabled).toBe(true);
    expect(opcion('pat-vencido').textContent).toContain('Certificado vencido');
    expect(casillaDe('pat-sin-u').disabled).toBe(true);
    expect(opcion('pat-sin-u').textContent).toContain(
      'Sin U registrada para °C · Registrarla en Catálogo › Patrones',
    );
    expect(opcion('pat-sin-u').textContent).toContain('—');
  });

  it('añadir uno lo manda por su identificador y cierra', async () => {
    await alternar('pat-sdl200');
    expect(usar().textContent?.trim()).toBe('Usar estos 2 patrones');

    usar().click();
    await asentar(fixture);
    const peticion = http.expectOne({
      method: 'POST',
      url: urlPatronesDelParametro(ID_REPORTE, ID_TEMPERATURA_CAL),
    });
    expect(peticion.request.body).toEqual({ idEquipoPatron: 'pat-sdl200' });
    peticion.flush(calibracion());
    await asentar(fixture);

    expect(cerrada).toBe(1);
  });

  it('quitar el puesto lo retira del reporte', async () => {
    await alternar('pat-ta218b');
    expect(usar().textContent?.trim()).toBe('Quitar los patrones');

    usar().click();
    await asentar(fixture);
    http
      .expectOne({
        method: 'DELETE',
        url: `${urlPatronesDelParametro(ID_REPORTE, ID_TEMPERATURA_CAL)}/pat-ta218b`,
      })
      .flush(null, { status: 204, statusText: 'No Content' });
    await asentar(fixture);
    // El 204 caduca la calibración, que nadie observa aquí: no se vuelve a pedir.

    expect(cerrada).toBe(1);
  });

  it('uno copiado en otra unidad no cuenta como puesto: hay que volver a elegirlo', async () => {
    fixture.componentRef.setInput('parametro', {
      ...TEMPERATURA,
      patrones: [{ ...TEMPERATURA.patrones![0], otraUnidad: true }],
    });
    await asentar(fixture);

    expect(casillaDe('pat-ta218b').checked).toBe(false);
    await alternar('pat-ta218b');
    usar().click();
    await asentar(fixture);
    http
      .expectOne({ method: 'POST', url: urlPatronesDelParametro(ID_REPORTE, ID_TEMPERATURA_CAL) })
      .flush(calibracion());
    await asentar(fixture);
  });

  describe('una copia que ya no es la del catálogo se actualiza al volver a elegirla', () => {
    it.each([
      ['vencida en el reporte', { vigente: false }, 'La copia del reporte está vencida'],
      ['con otro certificado', { certificado: 'CC 400001' }, 'El catálogo tiene otro certificado'],
      [
        'con otro vencimiento del mismo certificado',
        { vencimiento: '2098-01-01' },
        'El catálogo tiene otro certificado',
      ],
      ['con otra U', { incertidumbre: 0.5 }, 'El catálogo tiene otra U'],
      ['con otra k', { factorCobertura: 3 }, 'El catálogo tiene otra U'],
    ] as const)('%s: cuenta como por poner y lo dice', async (_, cambio, motivo) => {
      fixture.componentRef.setInput('parametro', {
        ...TEMPERATURA,
        patrones: [{ ...TEMPERATURA.patrones![0], ...cambio }],
      });
      await asentar(fixture);

      expect(casillaDe('pat-ta218b').checked).toBe(true);
      expect(opcion('pat-ta218b').querySelector('[data-actualizar]')?.textContent).toContain(
        `Actualizar · ${motivo}`,
      );
      expect(usar().disabled).toBe(false);
      expect(usar().textContent?.trim()).toBe('Actualizar el patrón');

      usar().click();
      await asentar(fixture);
      const peticion = http.expectOne({
        method: 'POST',
        url: urlPatronesDelParametro(ID_REPORTE, ID_TEMPERATURA_CAL),
      });
      expect(peticion.request.body).toEqual({ idEquipoPatron: 'pat-ta218b' });
      peticion.flush(calibracion());
      await asentar(fixture);
      expect(cerrada).toBe(1);
    });

    it('dos copias viejas se actualizan las dos, y el botón lo dice en plural', async () => {
      fixture.componentRef.setInput('parametro', {
        ...TEMPERATURA,
        patrones: [
          { ...TEMPERATURA.patrones![0], vigente: false },
          {
            ...TEMPERATURA.patrones![0],
            id: 'pat-sdl200',
            certificado: 'CC 521365',
            vencimiento: '2099-08-03',
            incertidumbre: 0.25,
          },
        ],
      });
      await asentar(fixture);

      expect(opcion('pat-sdl200').querySelector('[data-actualizar]')?.textContent).toContain(
        'Actualizar · El catálogo tiene otra U',
      );
      expect(usar().textContent?.trim()).toBe('Actualizar los 2 patrones');

      usar().click();
      await asentar(fixture);
      for (const idEquipoPatron of ['pat-ta218b', 'pat-sdl200']) {
        const peticion = http.expectOne({
          method: 'POST',
          url: urlPatronesDelParametro(ID_REPORTE, ID_TEMPERATURA_CAL),
        });
        expect(peticion.request.body).toEqual({ idEquipoPatron });
        peticion.flush(calibracion());
        await asentar(fixture);
      }
      expect(cerrada).toBe(1);
    });

    it('desmarcada, no se actualiza: se quita', async () => {
      fixture.componentRef.setInput('parametro', {
        ...TEMPERATURA,
        patrones: [{ ...TEMPERATURA.patrones![0], vigente: false }],
      });
      await asentar(fixture);

      await alternar('pat-ta218b');

      expect(opcion('pat-ta218b').querySelector('[data-actualizar]')).toBeNull();
      expect(usar().textContent?.trim()).toBe('Quitar los patrones');
      usar().click();
      await asentar(fixture);
      http
        .expectOne({
          method: 'DELETE',
          url: `${urlPatronesDelParametro(ID_REPORTE, ID_TEMPERATURA_CAL)}/pat-ta218b`,
        })
        .flush(null, { status: 204, statusText: 'No Content' });
      await asentar(fixture);
    });

    it('si el catálogo tampoco lo deja elegir, no se ofrece actualizarlo', async () => {
      fixture.componentRef.setInput('parametro', {
        ...TEMPERATURA,
        patrones: [{ ...TEMPERATURA.patrones![0], vigente: false }],
      });
      fixture.componentRef.setInput(
        'catalogo',
        PATRONES_DE_CALIBRACION.map((patron) =>
          patron.id === 'pat-ta218b' ? { ...patron, vencimientoCertificado: '2000-01-01' } : patron,
        ),
      );
      await asentar(fixture);

      expect(opcion('pat-ta218b').textContent).toContain('Certificado vencido');
      expect(opcion('pat-ta218b').querySelector('[data-actualizar]')).toBeNull();
      expect(usar().disabled).toBe(true);
    });
  });

  describe('por qué un patrón ya puesto no se puede volver a elegir', () => {
    it('si el catálogo ya no lo admite para el parámetro, sigue en la lista y lo dice', async () => {
      fixture.componentRef.setInput('admitidos', ['pat-sdl200']);
      await asentar(fixture);

      expect(opcion('pat-ta218b').textContent).toContain(
        'El catálogo ya no lo admite para este parámetro',
      );
    });

    it('si ya no está en el catálogo, lo dice', async () => {
      fixture.componentRef.setInput(
        'catalogo',
        PATRONES_DE_CALIBRACION.filter((patron) => patron.id !== 'pat-ta218b'),
      );
      await asentar(fixture);

      expect(opcion('pat-ta218b').textContent).toContain('Ya no está en el catálogo');
    });

    it('si se retiró del catálogo, lo dice', async () => {
      fixture.componentRef.setInput(
        'catalogo',
        PATRONES_DE_CALIBRACION.map((patron) =>
          patron.id === 'pat-sdl200' ? { ...patron, estadoActivo: false } : patron,
        ),
      );
      await asentar(fixture);

      expect(opcion('pat-sdl200').textContent).toContain('Retirado');
      expect(casillaDe('pat-sdl200').disabled).toBe(true);
    });
  });

  it('al abrirse, el foco está en «Cerrar»', () => {
    expect(document.activeElement).toBe(raiz().querySelector('[data-cerrar]'));
  });

  it('los que se pueden usar van primero, y dentro de cada grupo por nombre', () => {
    expect(
      [...raiz().querySelectorAll('[data-opcion]')].map((o) => o.getAttribute('data-opcion')),
    ).toEqual(['pat-ta218b', 'pat-sdl200', 'pat-sin-u', 'pat-vencido']);
  });

  it('uno vencido dice desde cuándo: «venció el»', () => {
    expect(opcion('pat-vencido').textContent).toContain('venció el 04 jun 2000');
  });

  it('uno puesto que ya no llega se puede quitar: su casilla no se bloquea', async () => {
    fixture.componentRef.setInput(
      'catalogo',
      PATRONES_DE_CALIBRACION.map((patron) =>
        patron.id === 'pat-ta218b' ? { ...patron, estadoActivo: false } : patron,
      ),
    );
    await asentar(fixture);

    expect(opcion('pat-ta218b').textContent).toContain('Retirado');
    expect(casillaDe('pat-ta218b').disabled).toBe(false);

    // Desmarcado, se puede volver a marcar: es el que el reporte ya tiene.
    await alternar('pat-ta218b');
    expect(casillaDe('pat-ta218b').checked).toBe(false);
    expect(casillaDe('pat-ta218b').disabled).toBe(false);
  });

  it('una copia en otra unidad no se «actualiza»: se vuelve a usar', async () => {
    fixture.componentRef.setInput('parametro', {
      ...TEMPERATURA,
      patrones: [{ ...TEMPERATURA.patrones![0], otraUnidad: true, vigente: false }],
    });
    await asentar(fixture);

    await alternar('pat-ta218b');

    expect(opcion('pat-ta218b').querySelector('[data-actualizar]')).toBeNull();
    expect(usar().textContent?.trim()).toBe('Usar este patrón');
  });

  it('un certificado que vence hoy todavía vale: dice «vence», no «venció el»', async () => {
    const hoy = fechaIso(new Date());
    fixture.componentRef.setInput(
      'catalogo',
      PATRONES_DE_CALIBRACION.map((patron) =>
        patron.id === 'pat-sdl200' ? { ...patron, vencimientoCertificado: hoy } : patron,
      ),
    );
    await asentar(fixture);

    expect(opcion('pat-sdl200').textContent).toContain(`vence ${fechaCorta(hoy)}`);
    expect(opcion('pat-sdl200').textContent).not.toContain('venció el');
  });

  it('la U de cada opción lleva su propio factor k', async () => {
    fixture.componentRef.setInput(
      'catalogo',
      PATRONES_DE_CALIBRACION.map((patron) =>
        patron.id === 'pat-sdl200'
          ? {
              ...patron,
              incertidumbres: (patron.incertidumbres ?? []).map((u) => ({
                ...u,
                factorCobertura: 2.5,
              })),
            }
          : patron,
      ),
    );
    await asentar(fixture);

    expect(opcion('pat-sdl200').textContent).toContain('(k = 2,5)');
  });

  it('dice que con varios patrones la incertidumbre usa el de mayor U/k', () => {
    expect(raiz().textContent).toContain(
      'Con varios patrones, la incertidumbre del parámetro se calcula con el de mayor U/k.',
    );
  });

  it('el foco no sale de la ventana: lleva las anclas de la trampa de foco', () => {
    const ventana = raiz().querySelector('[role="dialog"]')!;

    expect(ventana.previousElementSibling?.classList).toContain('cdk-focus-trap-anchor');
    expect(ventana.nextElementSibling?.classList).toContain('cdk-focus-trap-anchor');
  });

  it('Escape y «Cancelar» cierran sin mandar nada', async () => {
    raiz()
      .querySelector('[role="dialog"]')!
      .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    expect(cerrada).toBe(1);

    [...raiz().querySelectorAll('button')]
      .find((b) => b.textContent?.trim() === 'Cancelar')!
      .click();
    expect(cerrada).toBe(2);
  });

  it('el error del servidor se queda en la ventana, que no se cierra', async () => {
    await alternar('pat-sdl200');
    usar().click();
    await asentar(fixture);
    http
      .expectOne(urlPatronesDelParametro(ID_REPORTE, ID_TEMPERATURA_CAL))
      .flush(
        { code: 'ERR_SERVICE_REPORT_007', details: ['El patrón no declara U en °C'] },
        { status: 400, statusText: 'Bad Request' },
      );
    await asentar(fixture);

    expect(cerrada).toBe(0);
    expect(raiz().querySelector('[role="alert"]')?.textContent).toContain(
      'El patrón no declara U en °C',
    );
    // A la vista aunque la lista se haya desplazado: fuera de lo que se desplaza, justo encima del pie,
    // y sin una línea de estado dentro (2026-12-18).
    const aviso = raiz().querySelector<HTMLElement>('[data-error-de-patrones]')!;
    expect(aviso.parentElement!.closest('.overflow-y-auto')).toBeNull();
    // Con un tope de alto y su propio desplazamiento: con muchos detalles no saca el pie de la pantalla.
    expect(aviso.className.split(' ')).toEqual(
      expect.arrayContaining(['max-h-[35dvh]', 'overflow-y-auto', 'shrink-0']),
    );
    expect(aviso.nextElementSibling!.classList).toContain('pie-de-ventana');
    expect(aviso.querySelector('[role="status"]')).toBeNull();
  });

  afterEach(() => http.verify());
});

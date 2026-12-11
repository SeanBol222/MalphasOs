import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar } from '../../../../testing/pantalla';
import {
  ADMITIDOS_DE_CALIBRACION,
  calibracion,
  ID_TEMPERATURA_CAL,
  PATRONES_DE_CALIBRACION,
  TEMPERATURA,
  urlPatronesDelParametro,
} from '../../../../testing/calibracion';
import { ID_REPORTE } from '../../../../testing/reportes';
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
  });

  afterEach(() => http.verify());
});

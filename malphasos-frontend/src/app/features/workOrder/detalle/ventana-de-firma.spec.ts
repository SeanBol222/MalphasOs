import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { HttpTestingController } from '@angular/common/http/testing';
import { LienzoDeFirma } from '../../../shared/lienzo-de-firma/lienzo-de-firma';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar } from '../../../../testing/pantalla';
import { esperarPieDeTinta } from '../../../../testing/pie-de-ventana';
import { escritoEnTodos, ReporteParaFirmar, VentanaDeFirma } from './ventana-de-firma';

/**
 * Con qué arranca la ventana de firma (R7 del cierre en ventana): lo escrito antes como quien recibe
 * solo se propone si es lo mismo en todos los reportes. Lo dejó sin prueba la ronda completa del
 * 2026-12-17: la cédula y el cargo cuentan, y los espacios de los extremos no.
 */
describe('Lo escrito antes como quien recibe, en todos los reportes de la firma', () => {
  const con = (nombre: string, cedula?: string, cargo?: string): ReporteParaFirmar => ({
    id: nombre + (cedula ?? '') + (cargo ?? ''),
    equipo: 'Monitor',
    numero: 'A1B2C3',
    resultado: 'Operativo',
    recibe: { nombre, cedula, cargo },
  });

  it('igual en todos, se propone el del primero', () => {
    const reportes = [con('Ana Pérez', '123', 'Jefe'), con('Ana Pérez', '123', 'Jefe')];

    expect(escritoEnTodos(reportes)).toEqual({ nombre: 'Ana Pérez', cedula: '123', cargo: 'Jefe' });
  });

  it('con otra cédula u otro cargo ya no es el mismo: no se propone nada', () => {
    expect(escritoEnTodos([con('Ana Pérez', '123'), con('Ana Pérez', '456')])).toBeNull();
    expect(
      escritoEnTodos([con('Ana Pérez', '123', 'Jefe'), con('Ana Pérez', '123', 'Auxiliar')]),
    ).toBeNull();
  });

  it('los espacios de los extremos no lo hacen distinto', () => {
    expect(escritoEnTodos([con('Ana Pérez', '123'), con(' Ana Pérez ', ' 123 ')])).not.toBeNull();
  });

  it('sin nombre no hay nada que proponer', () => {
    expect(escritoEnTodos([con('  '), con('  ')])).toBeNull();
  });
});

describe('La ventana de firma, con reportes por cerrar en su alcance (R4)', () => {
  it('en un área dice «en esta área», en singular, y no deja firmar', async () => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades: ['report.write'] }),
      ],
    });
    const fixture = TestBed.createComponent(VentanaDeFirma);
    fixture.componentRef.setInput('alcance', 'AREA');
    fixture.componentRef.setInput('reportes', [
      { id: 'r1', equipo: 'Monitor', numero: 'A1B2C3', resultado: 'Operativo' },
    ]);
    fixture.componentRef.setInput('porCerrar', 1);
    await asentar(fixture);
    const raiz = fixture.nativeElement as HTMLElement;

    expect(
      raiz.querySelector('#firma-falta-cerrar')?.textContent?.replace(/\s+/g, ' ').trim(),
    ).toBe('Falta cerrar 1 reporte en esta área: no se puede firmar hasta que se cierre.');
    expect(raiz.querySelector<HTMLButtonElement>('[data-confirmar-firma]')!.disabled).toBe(true);
  });
});

describe('La ventana de firma, montada sola', () => {
  let fixture: ComponentFixture<VentanaDeFirma>;
  const raiz = () => fixture.nativeElement as HTMLElement;
  const plano = (selector: string) =>
    raiz().querySelector(selector)?.textContent?.replace(/\s+/g, ' ').trim();
  const confirmar = () => raiz().querySelector<HTMLButtonElement>('[data-confirmar-firma]')!;
  const persona = () => raiz().querySelector<HTMLSelectElement>('[data-quien-recibe]')!;
  const UNO = { id: 'r1', equipo: 'Monitor', numero: 'A1B2C3', resultado: 'Operativo' };
  const SUPERVISORES = [
    { id: 's1', nombre: 'Carla Ruiz', cargo: 'Jefe' },
    { id: 's2', nombre: 'Luis Mora', cargo: 'Auxiliar' },
  ];

  async function montar(entradas: Record<string, unknown>): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades: ['report.write'] }),
      ],
    });
    fixture = TestBed.createComponent(VentanaDeFirma);
    fixture.componentRef.setInput('alcance', 'ORDEN');
    for (const [nombre, valor] of Object.entries(entradas)) {
      fixture.componentRef.setInput(nombre, valor);
    }
    await asentar(fixture);
  }

  it('con un solo reporte habla en singular', async () => {
    await montar({ reportes: [UNO] });

    expect(plano('[data-cuantos]')).toBe('La firma para 1 reporte cerrado:');
    expect(confirmar().textContent?.trim()).toBe('Firmar el reporte');
  });

  it('el pie es de tinta: «Cancelar» claro y la firma en rojo, a medias en un teléfono (2026-12-17)', async () => {
    await montar({ reportes: [UNO] });

    const pie = esperarPieDeTinta(raiz(), {
      principal: 'Firmar el reporte',
      claros: ['Cancelar'],
      iconos: {
        Cancelar: 'x',
        'Firmar el reporte': 'firmar',
      },
    });

    // En un teléfono el reparto lo pone .pie-de-ventana: «Cancelar» con su ancho y firmar con el resto.
    expect(confirmar().classList).not.toContain('max-md:flex-[2]');
    expect(pie.querySelector('.boton-claro')!.classList).not.toContain('max-md:flex-1');
  });

  it('sin reportes que firmar lo dice y no deja firmar', async () => {
    await montar({ reportes: [] });

    expect(plano('[data-nada-que-firmar]')).toBe(
      'Ya no queda ningún reporte cerrado por firmar aquí.',
    );
    expect(raiz().querySelector('[data-cuantos]')).toBeNull();
    expect(confirmar().disabled).toBe(true);
  });

  it('arranca en el supervisor de la orden, y lo elegido a mano no se pisa al recargarse', async () => {
    await montar({ reportes: [UNO], supervisores: SUPERVISORES, supervisorPorDefecto: 's2' });
    expect(persona().value).toBe('s2');

    persona().value = 's1';
    persona().dispatchEvent(new Event('change'));
    await asentar(fixture);
    fixture.componentRef.setInput('supervisores', [...SUPERVISORES]);
    await asentar(fixture);

    expect(persona().value).toBe('s1');
  });

  it('lo escrito antes llega recortado a sus casillas', async () => {
    await montar({
      reportes: [{ ...UNO, recibe: { nombre: ' Ana Pérez ', cedula: ' 123 ', cargo: ' Jefe ' } }],
      supervisores: SUPERVISORES,
    });

    expect(persona().value).toBe('');
    expect(raiz().querySelector<HTMLInputElement>('#recibe-nombre')!.value).toBe('Ana Pérez');
    expect(raiz().querySelector<HTMLInputElement>('#recibe-cedula')!.value).toBe('123');
  });

  it('otra persona con el nombre en blanco no firma: falta el nombre', async () => {
    await montar({ reportes: [UNO], supervisores: SUPERVISORES });
    persona().value = '';
    persona().dispatchEvent(new Event('change'));
    await asentar(fixture);
    const nombre = raiz().querySelector<HTMLInputElement>('#recibe-nombre')!;
    nombre.value = '   ';
    nombre.dispatchEvent(new Event('input'));
    fixture.debugElement
      .query(By.directive(LienzoDeFirma))
      .componentInstance.cambio.emit('data:image/png;base64,iVBORw0KGgo=');
    fixture.detectChanges();

    confirmar().click();
    await asentar(fixture);

    TestBed.inject(HttpTestingController).expectNone((p) => p.url.endsWith('/receipt-signature'));
    expect(nombre.getAttribute('aria-invalid')).toBe('true');
  });

  it('otra persona sin cédula ni cargo los deja fuera de lo que se manda, no vacíos', async () => {
    await montar({ reportes: [UNO], supervisores: SUPERVISORES });
    persona().value = '';
    persona().dispatchEvent(new Event('change'));
    await asentar(fixture);
    const nombre = raiz().querySelector<HTMLInputElement>('#recibe-nombre')!;
    nombre.value = 'Ana Pérez';
    nombre.dispatchEvent(new Event('input'));
    fixture.debugElement
      .query(By.directive(LienzoDeFirma))
      .componentInstance.cambio.emit('data:image/png;base64,iVBORw0KGgo=');
    fixture.detectChanges();

    confirmar().click();
    await asentar(fixture);

    const peticion = TestBed.inject(HttpTestingController).expectOne((p) =>
      p.url.endsWith('/r1/receipt-signature'),
    );
    // Sin clave, como el servidor la espera: un texto vacío no es «sin cédula».
    expect(peticion.request.body.nombre).toBe('Ana Pérez');
    expect(peticion.request.body.cedula).toBeUndefined();
    expect(peticion.request.body.cargo).toBeUndefined();
    peticion.flush([]);
    await asentar(fixture);
  });

  it('sin supervisor de la orden arranca en el primero de los que pueden recibir', async () => {
    await montar({ reportes: [UNO], supervisores: SUPERVISORES });

    expect(persona().value).toBe('s1');
  });

  it('lo que se teclea como quien recibe no lo pisa una recarga de la lista', async () => {
    const escrito = { ...UNO, recibe: { nombre: 'Ana Pérez' } };
    await montar({ reportes: [escrito], supervisores: SUPERVISORES });
    const nombre = raiz().querySelector<HTMLInputElement>('#recibe-nombre')!;
    nombre.value = 'Beatriz Gómez';
    nombre.dispatchEvent(new Event('input'));
    await asentar(fixture);

    // Llega otra vez, con un objeto nuevo: lo que trae una recarga.
    fixture.componentRef.setInput('reportes', [{ ...escrito, recibe: { nombre: 'Ana Pérez' } }]);
    await asentar(fixture);

    expect(nombre.value).toBe('Beatriz Gómez');
  });

  it('sin trazo no firma y lo dice, y al dibujar deja de decirlo', async () => {
    await montar({ reportes: [UNO], supervisores: SUPERVISORES });
    confirmar().click();
    await asentar(fixture);
    TestBed.inject(HttpTestingController).expectNone((p) => p.url.endsWith('/receipt-signature'));
    expect(raiz().querySelector('[data-falta-trazo]')).not.toBeNull();

    fixture.debugElement
      .query(By.directive(LienzoDeFirma))
      .componentInstance.cambio.emit('data:image/png;base64,iVBORw0KGgo=');
    await asentar(fixture);

    expect(raiz().querySelector('[data-falta-trazo]')).toBeNull();
  });

  it('mientras se firma, quién recibe no se puede cambiar', async () => {
    await montar({ reportes: [UNO], supervisores: SUPERVISORES, supervisorPorDefecto: 's1' });
    fixture.debugElement
      .query(By.directive(LienzoDeFirma))
      .componentInstance.cambio.emit('data:image/png;base64,iVBORw0KGgo=');
    fixture.detectChanges();

    confirmar().click();
    await asentar(fixture);

    expect(persona().disabled).toBe(true);
    expect(confirmar().textContent?.trim()).toBe('Firmando…');
    TestBed.inject(HttpTestingController)
      .expectOne((p) => p.url.endsWith('/r1/receipt-signature'))
      .flush([]);
    await asentar(fixture);
  });
});

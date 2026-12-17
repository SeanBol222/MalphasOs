import { TestBed } from '@angular/core/testing';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar } from '../../../../testing/pantalla';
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

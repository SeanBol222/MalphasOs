import { TestBed } from '@angular/core/testing';
import { ResultadoDePasarEquipos } from './resultado-de-pasar';
import { ResultadoDePasar } from './ventana-pasar-equipos';

const PASARON: ResultadoDePasar = {
  origen: 'Urgencias',
  destino: 'Consulta externa',
  pasaron: 2,
  quedan: 1,
  origenAbierta: true,
  rechazados: [{ uid: '7D6E5F', nombre: 'Tensiómetro', motivo: 'está en una orden sin ejecutar' }],
  noEnviados: 0,
  sinConfirmar: 0,
  fallo: '',
};

/** La línea de estado común de la ficha de la sede y la del área (2026-12-18). */
describe('Lo que dice una ficha al terminar', () => {
  function montar() {
    const fixture = TestBed.createComponent(ResultadoDePasarEquipos);
    fixture.detectChanges();

    return { fixture, raiz: fixture.nativeElement as HTMLElement };
  }

  const limpio = (el: Element | null) => el?.textContent?.replace(/\s+/g, ' ').trim() ?? '';

  it('la línea de estado existe desde el principio, vacía, para que se anuncie lo que entre', () => {
    const { raiz } = montar();

    expect(raiz.querySelector('[role="status"]')).not.toBeNull();
    expect(limpio(raiz.querySelector('[role="status"]'))).toBe('');
    expect(raiz.querySelector('[data-resultado]')).toBeNull();
    // Vacía no ocupa hueco en la columna: el anfitrión no es una caja y la línea va fuera del flujo.
    expect(raiz.classList).toContain('contents');
    expect(raiz.querySelector('[role="status"]')!.classList).toContain('sr-only');
  });

  it('dice lo que pasó, lo que queda y cada rechazado, en algo que puede recibir el foco', () => {
    const { fixture, raiz } = montar();
    fixture.componentRef.setInput('resultado', PASARON);
    fixture.detectChanges();

    const dicho = raiz.querySelector('[data-resultado]')!;
    expect(limpio(dicho)).toBe(
      '2 equipos pasaron de Urgencias a Consulta externa. En Urgencias queda 1. No pasó: 7D6E5F · Tensiómetro: está en una orden sin ejecutar.',
    );
    expect(dicho.getAttribute('tabindex')).toBe('-1');
    // Llena, se ve: ya no es sr-only.
    expect(raiz.querySelector('[role="status"]')!.classList).not.toContain('sr-only');
    expect(dicho.closest('[role="status"]')).not.toBeNull();
    expect(dicho.closest('[role="alert"]')).toBeNull();
  });

  it('o una frase suelta, si lo último no fue pasar equipos', () => {
    const { fixture, raiz } = montar();
    fixture.componentRef.setInput('mensaje', 'Se cerró el área Almacén.');
    fixture.detectChanges();

    expect(limpio(raiz.querySelector('[data-resultado]'))).toBe('Se cerró el área Almacén.');
  });

  it('con «separada», lleva su margen solo cuando dice algo', () => {
    const { fixture, raiz } = montar();
    fixture.componentRef.setInput('separada', true);
    fixture.detectChanges();
    const linea = raiz.querySelector('[role="status"]')!;

    expect(linea.classList).not.toContain('mt-2');
    fixture.componentRef.setInput('mensaje', 'Se cerró el área Almacén.');
    fixture.detectChanges();
    expect(linea.classList).toContain('mt-2');
    expect(linea.classList).not.toContain('sr-only');
  });
});

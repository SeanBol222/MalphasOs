import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Icono, NombreDeIcono, TRAZOS } from './icono';

@Component({
  imports: [Icono],
  template: `<button type="button"><svg [icono]="nombre()"></svg>Guardar cambios</button>`,
})
class Boton {
  readonly nombre = signal<NombreDeIcono>('disquete');
}

/** El icono de un botón (2026-12-18): decorativo, y el nombre del botón sigue siendo su texto. */
describe('El icono de un botón', () => {
  function montar() {
    const fixture = TestBed.createComponent(Boton);
    fixture.detectChanges();
    const boton = (fixture.nativeElement as HTMLElement).querySelector('button')!;

    return { fixture, boton, svg: boton.querySelector('svg')! };
  }

  it('es un SVG oculto al lector de pantalla, sin título, del tamaño y el trazo de la ficha de la orden', () => {
    const { boton, svg } = montar();

    expect(svg.namespaceURI).toBe('http://www.w3.org/2000/svg');
    expect(svg.getAttribute('aria-hidden')).toBe('true');
    expect(svg.querySelector('title')).toBeNull();
    expect(svg.getAttribute('width')).toBe('18');
    expect(svg.getAttribute('height')).toBe('18');
    expect(svg.getAttribute('viewBox')).toBe('0 0 24 24');
    expect(svg.getAttribute('stroke')).toBe('currentColor');
    expect(svg.getAttribute('stroke-width')).toBe('2');
    expect(svg.getAttribute('fill')).toBe('none');
    expect(boton.textContent?.trim()).toBe('Guardar cambios');
    expect(boton.firstElementChild).toBe(svg);
  });

  it('dibuja los trazos de su nombre, y los cambia si cambia el nombre', () => {
    const { fixture, svg } = montar();
    const trazos = () => [...svg.querySelectorAll('path')].map((p) => p.getAttribute('d'));

    expect(svg.getAttribute('data-icono')).toBe('disquete');
    expect(trazos()).toEqual([...TRAZOS.disquete]);
    expect(svg.querySelector('path')!.namespaceURI).toBe('http://www.w3.org/2000/svg');

    fixture.componentInstance.nombre.set('firmar');
    fixture.detectChanges();

    expect(svg.getAttribute('data-icono')).toBe('firmar');
    expect(trazos()).toEqual([...TRAZOS.firmar]);
  });

  it('un nombre que no existe lanza un error que lo dice, en vez de pintar un cuadro vacío', () => {
    const { fixture } = montar();

    // Sin strictTemplates, icono="disquet" compila: la pieza es la única que puede avisar.
    fixture.componentInstance.nombre.set('disquet' as NombreDeIcono);

    expect(() => fixture.detectChanges()).toThrowError(/No hay ningún icono «disquet»/);
  });

  it('los de Importar datos dibujan lo que dicen: la lupa es un círculo con su mango', () => {
    const { fixture, svg } = montar();

    fixture.componentInstance.nombre.set('lupa');
    fixture.detectChanges();

    expect([...svg.querySelectorAll('path')].map((p) => p.getAttribute('d'))).toEqual([
      ...TRAZOS.lupa,
    ]);
    for (const nombre of ['bandeja', 'repetir', 'subir', 'archivo'] as const) {
      expect(TRAZOS[nombre].length).toBeGreaterThan(0);
    }
  });

  it('ninguno es un chulo', () => {
    for (const trazos of Object.values(TRAZOS)) {
      for (const trazo of trazos) {
        expect(trazo).not.toMatch(/^M5 12l5 5/);
      }
    }
  });
});

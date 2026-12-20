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

  it('el lápiz de «Cambiar logo» es la firma sin su raya', () => {
    expect(TRAZOS.lapiz).toEqual([TRAZOS.firmar[0]]);
  });

  it('un nombre que no existe lanza un error que lo dice, en vez de pintar un cuadro vacío', () => {
    const { fixture } = montar();

    // Sin strictTemplates, icono="disquet" compila: la pieza es la única que puede avisar.
    fixture.componentInstance.nombre.set('disquet' as NombreDeIcono);

    expect(() => fixture.detectChanges()).toThrowError(/No hay ningún icono «disquet»/);
  });

  it('un nombre heredado de Object, como «toString» o «constructor», tampoco es un icono (QA)', () => {
    for (const heredado of ['toString', 'constructor']) {
      const { fixture } = montar();

      fixture.componentInstance.nombre.set(heredado as NombreDeIcono);

      expect(() => fixture.detectChanges(), heredado).toThrowError(
        new RegExp(`No hay ningún icono «${heredado}»`),
      );
    }
  });

  it('los de Importar datos dibujan lo que dicen: la lupa es un círculo con su mango', () => {
    const { fixture, svg } = montar();

    fixture.componentInstance.nombre.set('lupa');
    fixture.detectChanges();

    expect([...svg.querySelectorAll('path')].map((p) => p.getAttribute('d'))).toEqual([
      ...TRAZOS.lupa,
    ]);
  });

  it('los de Importar datos son los dibujos de su maqueta', () => {
    // La lupa de la maqueta es un círculo de radio 7 en (11, 11): aquí, el mismo círculo escrito como
    // trazo, porque la pieza solo pinta trazos.
    expect(TRAZOS.lupa).toEqual(['M4 11a7 7 0 1 0 14 0a7 7 0 1 0-14 0', 'M20 20l-4-4']);
    expect(TRAZOS.bandeja).toEqual(['M12 3v11M8 10l4 4 4-4M4 15v5h16v-5']);
    expect(TRAZOS.repetir).toEqual([
      'M4 12a8 8 0 0 1 14-5.3L20 9M20 4v5h-5M20 12a8 8 0 0 1-14 5.3L4 15M4 20v-5h5',
    ]);
    expect(TRAZOS.subir).toEqual(['M12 16V5M7 9l5-5 5 5M5 20h14']);
    expect(TRAZOS.archivo).toEqual(['M6 3h8l4 4v14H6zM14 3v4h4']);
    expect(TRAZOS.ir).toEqual(['M5 12h14M13 6l6 6-6 6']);
  });

  it('los de la ficha de una sede son los dibujos de su maqueta: «desplegar» y «volver», los de Personas', () => {
    expect(TRAZOS.desplegar).toEqual(['M6 9l6 6 6-6']);
    expect(TRAZOS.pasar).toEqual(['M4 12h14M13 6l6 6-6 6M4 5v14']);
    expect(TRAZOS.volver).toEqual(['M19 12H5M11 6l-6 6 6 6']);
    // «pasar» no es «ir»: es la misma flecha con la raya de donde salen los equipos.
    expect(TRAZOS.pasar).not.toEqual(TRAZOS.ir);
  });

  it('el de leer un certificado es el de su maqueta: las cuatro esquinas de un encuadre y una raya', () => {
    expect(TRAZOS.esquinas).toEqual(['M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4M7 12h10']);
  });

  it('«menos» es el «mas» sin su asta: alejar y acercar en el visor de un certificado', () => {
    expect(TRAZOS.menos).toEqual(['M5 12h14']);
    expect(TRAZOS.mas).toContain('M12 5v14M5 12h14');
  });

  it('un nombre por dibujo: ninguno repite los trazos de otro', () => {
    const dibujos = Object.values(TRAZOS).map((trazos) => trazos.join(' '));

    expect(new Set(dibujos).size).toBe(dibujos.length);
  });

  it('ninguno es un chulo', () => {
    for (const trazos of Object.values(TRAZOS)) {
      for (const trazo of trazos) {
        expect(trazo).not.toMatch(/^M5 12l5 5/);
      }
    }
  });
});

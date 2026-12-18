import { TestBed } from '@angular/core/testing';
import { esperarPieDeTinta } from '../../../testing/pie-de-ventana';
import { ESCALA_MAXIMA, ESCALA_MINIMA, EncuadreDeFoto, escalaEntre } from './encuadre-de-foto';

/**
 * Lo que el encuadre decide por su cuenta (2026-11-08). El recorte lo hace ngx-image-cropper con un
 * lienzo, que el entorno de pruebas no tiene: lo que se fija aquí es hasta dónde se acerca y se aleja.
 */
describe('La escala del encuadre', () => {
  it('no se aleja más que la foto entera ni se acerca más de cuatro veces', () => {
    expect(ESCALA_MINIMA).toBe(1);
    expect(ESCALA_MAXIMA).toBe(4);
    expect(escalaEntre(0.5)).toBe(1);
    expect(escalaEntre(9)).toBe(4);
  });

  it('dentro de ese rango, la que se pida, redondeada a centésimas', () => {
    expect(escalaEntre(1.75)).toBe(1.75);
    expect(escalaEntre(1 / 3 + 2)).toBe(2.33);
  });
});

/**
 * El pie de la ventana (2026-12-17). La foto no llega a pintarse —sin lienzo, la librería no la lee—, y por
 * eso «Guardar» está apagado: es justo el caso del apagado sobre la tinta.
 */
describe('El pie del encuadre', () => {
  it('es de tinta: «Cancelar» claro y «Guardar» en rojo con el disquete, apagado hasta tener la foto', () => {
    const fixture = TestBed.createComponent(EncuadreDeFoto);
    fixture.componentRef.setInput('archivo', new File([], 'foto.png', { type: 'image/png' }));
    fixture.detectChanges();
    const raiz = fixture.nativeElement as HTMLElement;

    const pie = esperarPieDeTinta(raiz, {
      principal: 'Guardar',
      claros: ['Cancelar'],
      disquete: true,
      iconos: {
        Cancelar: 'x',
        Guardar: 'disquete',
      },
    });

    expect(pie.querySelector<HTMLButtonElement>('.boton-fuerte')!.disabled).toBe(true);
    // Los botones de acercar y alejar no son del pie: siguen siendo los de siempre.
    expect(raiz.querySelector('[aria-label="Acercar"]')!.closest('.pie-de-ventana')).toBeNull();
  });
});

import { ApplicationRef, Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FocoQueVuelve } from './foco-que-vuelve';

@Component({
  template: `
    <button id="abre">Abre</button>
    <button id="alternativa">Alternativa</button>
    <button id="otra">Otra</button>
  `,
})
class Anfitrion {
  readonly foco = new FocoQueVuelve();
}

/** El foco que vuelve (2026-12-18): a quien lo tenía, o a la primera alternativa que exista. */
describe('El foco que vuelve (QA, ronda completa 2)', () => {
  let fixture: ComponentFixture<Anfitrion>;

  beforeEach(() => {
    fixture = TestBed.createComponent(Anfitrion);
    document.body.append(fixture.nativeElement);
    fixture.detectChanges();
  });

  afterEach(() => fixture.nativeElement.remove());

  const boton = (id: string) => fixture.nativeElement.querySelector(`#${id}`) as HTMLButtonElement;
  /** afterNextRender corre en la siguiente pasada de la aplicación. */
  const pintar = () => TestBed.inject(ApplicationRef).tick();

  it('sin nada enfocado no recuerda el cuerpo: va a la alternativa', () => {
    (document.activeElement as HTMLElement | null)?.blur();
    expect(document.activeElement).toBe(document.body);

    fixture.componentInstance.foco.recordar();
    fixture.componentInstance.foco.devolver(true, '#alternativa');
    pintar();

    expect(document.activeElement).toBe(boton('alternativa'));
  });

  it('una alternativa escrita sola, sin lista, también vale', () => {
    boton('otra').focus();

    fixture.componentInstance.foco.devolver(false, '#alternativa');
    pintar();

    expect(document.activeElement).toBe(boton('alternativa'));
  });

  it('lo recordado se devuelve una sola vez: la segunda, sin recordar, va a la alternativa', () => {
    boton('abre').focus();
    fixture.componentInstance.foco.recordar();
    boton('otra').focus();
    fixture.componentInstance.foco.devolver(true, '#alternativa');
    pintar();
    expect(document.activeElement).toBe(boton('abre'));

    boton('otra').focus();
    fixture.componentInstance.foco.devolver(true, '#alternativa');
    pintar();

    expect(document.activeElement).toBe(boton('alternativa'));
  });
});

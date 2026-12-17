import { Component, ErrorHandler } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AlLlegar } from './al-llegar';

/** Un IntersectionObserver de mentira: la prueba decide cuándo el elemento entra en pantalla. */
class ObservadorFalso {
  static ultimo: ObservadorFalso | undefined;
  readonly observados = new Set<Element>();
  desconectado = false;

  constructor(
    private readonly aviso: (entradas: { isIntersecting: boolean }[]) => void,
    readonly opciones: { rootMargin?: string },
  ) {
    ObservadorFalso.ultimo = this;
  }

  observe(elemento: Element): void {
    this.observados.add(elemento);
  }

  unobserve(elemento: Element): void {
    this.observados.delete(elemento);
  }

  disconnect(): void {
    this.desconectado = true;
    this.observados.clear();
  }

  avisar(aLaVista: boolean): void {
    this.aviso([{ isIntersecting: aLaVista }]);
  }
}

@Component({
  imports: [AlLlegar],
  template: `<button type="button" (appAlLlegar)="avisos = avisos + 1">Ver más</button>`,
})
class Anfitrion {
  avisos = 0;
}

describe('appAlLlegar', () => {
  let fixture: ComponentFixture<Anfitrion>;
  const original = globalThis.IntersectionObserver;

  beforeEach(() => {
    ObservadorFalso.ultimo = undefined;
    (globalThis as { IntersectionObserver?: unknown }).IntersectionObserver = ObservadorFalso;
    fixture = TestBed.createComponent(Anfitrion);
    fixture.detectChanges();
  });

  afterEach(() => {
    (globalThis as { IntersectionObserver?: unknown }).IntersectionObserver = original;
  });

  const boton = () => fixture.nativeElement.querySelector('button') as HTMLButtonElement;

  it('observa su elemento con adelanto, y avisa solo cuando entra en pantalla', () => {
    const observador = ObservadorFalso.ultimo!;
    expect(observador.observados.has(boton())).toBe(true);
    expect(observador.opciones.rootMargin).toBe('0px 0px 400px 0px');

    observador.avisar(false);
    expect(fixture.componentInstance.avisos).toBe(0);

    observador.avisar(true);
    expect(fixture.componentInstance.avisos).toBe(1);
  });

  it('tras avisar vuelve a observar, para avisar otra vez si sigue a la vista', async () => {
    const observador = ObservadorFalso.ultimo!;

    observador.avisar(true);
    // Mientras se pinta la tanda nueva no lo observa: si no, el aviso de entrada no volvería a llegar.
    expect(observador.observados.has(boton())).toBe(false);
    await new Promise((listo) => setTimeout(listo));
    expect(observador.observados.has(boton())).toBe(true);
  });

  it('al destruirse deja de observar, también lo que tenía pendiente de volver a observar', async () => {
    const observador = ObservadorFalso.ultimo!;
    observador.avisar(true);

    fixture.destroy();
    await new Promise((listo) => setTimeout(listo));

    expect(observador.desconectado).toBe(true);
    expect(observador.observados.size).toBe(0);
  });
});

describe('appAlLlegar sin IntersectionObserver', () => {
  const original = globalThis.IntersectionObserver;

  afterEach(() => {
    (globalThis as { IntersectionObserver?: unknown }).IntersectionObserver = original;
  });

  it('un navegador sin él no rompe la pantalla: el botón sigue ahí para pulsarlo', async () => {
    (globalThis as { IntersectionObserver?: unknown }).IntersectionObserver = undefined;
    const errores: unknown[] = [];
    TestBed.configureTestingModule({
      providers: [
        { provide: ErrorHandler, useValue: { handleError: (e: unknown) => errores.push(e) } },
      ],
    });
    const fixture = TestBed.createComponent(Anfitrion);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(errores).toEqual([]);
    expect(fixture.nativeElement.querySelector('button')).not.toBeNull();
  });
});

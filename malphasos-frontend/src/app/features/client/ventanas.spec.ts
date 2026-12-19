import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../testing/entorno';
import { proveerSesionFalsa } from '../../../testing/keycloak-falso';
import { asentar, escribirEnBuscador } from '../../../testing/pantalla';
import { instalarAlmacenamiento } from '../../../testing/almacenamiento';
import { VentanaEditarCliente } from './detalle/ventana-editar-cliente';
import { VentanaNuevaSede } from './detalle/ventana-nueva-sede';
import { VentanaNuevoCliente } from './lista/ventana-nuevo-cliente';
import { VentanaEditarSede } from './sede/ventana-editar-sede';
import { VentanaRenombrarArea } from './sede/ventana-renombrar-area';

/**
 * El marco de las ventanas de clientes, montado solo: al abrirse el foco va a la cruz, para que el
 * teclado empiece dentro y no en la página de detrás, y Escape avisa de que se cierra. La ronda completa
 * de mutaciones (2026-12-17) halló que ninguna prueba lo ejercía en estas ventanas: las pantallas que las
 * abren miraban lo de dentro, no el marco.
 */
describe('Ventanas de clientes: foco y Escape', () => {
  const casos: [
    string,
    Type<{ cerrar: { subscribe(f: () => void): unknown } }>,
    Record<string, unknown>,
  ][] = [
    ['editar cliente', VentanaEditarCliente, { id: 'c1' }],
    ['nueva sede', VentanaNuevaSede, { id: 'c1' }],
    ['nuevo cliente', VentanaNuevoCliente, {}],
    ['editar sede', VentanaEditarSede, { id: 's1' }],
    ['renombrar área', VentanaRenombrarArea, { id: 'a1', nombre: 'Urgencias' }],
  ];

  for (const [nombre, componente, entradas] of casos) {
    it(`${nombre}: el foco empieza en la cruz, Escape la cierra y lo de dentro la llena`, async () => {
      TestBed.configureTestingModule({
        providers: [
          ...proveerApiSimulado(),
          ...proveerSesionFalsa({ autoridades: ['admin.full'] }),
          provideRouter([]),
        ],
      });
      const http = TestBed.inject(HttpTestingController);
      const fixture = TestBed.createComponent(componente);
      for (const [clave, valor] of Object.entries(entradas)) {
        fixture.componentRef.setInput(clave, valor);
      }
      let cerrada = 0;
      fixture.componentInstance.cerrar.subscribe(() => (cerrada += 1));
      fixture.detectChanges();
      await asentar(fixture);
      const raiz = fixture.nativeElement as HTMLElement;

      expect(document.activeElement).toBe(raiz.querySelector('[data-cerrar]'));

      // Bajo la cabecera, una columna que crece y que no se desplaza ella misma: lo que se desplaza va
      // dentro, junto al pie, y el pie llega al fondo aunque haya poco que mostrar (2026-12-18, QA).
      const cuerpo = raiz.querySelector('[role="dialog"]')!.lastElementChild!;
      const dentro = cuerpo.firstElementChild;
      for (const el of dentro ? [cuerpo, dentro] : [cuerpo]) {
        expect(el.className.split(' ')).toEqual(
          expect.arrayContaining(['flex', 'min-h-0', 'flex-1', 'flex-col']),
        );
        expect(el.classList).not.toContain('overflow-y-auto');
      }

      raiz
        .querySelector('[role="dialog"]')!
        .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      expect(cerrada).toBe(1);

      for (const peticion of http.match(() => true)) {
        peticion.flush(null, { status: 404, statusText: 'Not Found' });
      }
      await asentar(fixture);
      fixture.destroy();
    });
  }
});

describe('Ventana de editar una sede (2026-12-18, cambio 11)', () => {
  it('no se cierra mientras guarda: ni Escape, ni la equis, ni «Cancelar»', async () => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades: ['admin.full'] }),
        provideRouter([]),
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(VentanaEditarSede);
    fixture.componentRef.setInput('id', 's1');
    fixture.componentRef.setInput('delCliente', 'Clínica de ejemplo S.A.S.');
    let cerrada = 0;
    fixture.componentInstance.cerrar.subscribe(() => (cerrada += 1));
    fixture.detectChanges();
    await asentar(fixture);
    http.expectOne('http://localhost:8081/v1/api/headquarters/s1').flush({
      id: 's1',
      nombre: 'Sede principal',
      idCiudad: 'ci1',
      calle: '1',
      carrera: '2',
      numero: '3-4',
      estadoActivo: true,
    });
    http
      .expectOne('http://localhost:8081/v1/api/cities')
      .flush([{ id: 'ci1', nombre: 'Bogotá', idPais: 'co' }]);
    await asentar(fixture);
    const raiz = fixture.nativeElement as HTMLElement;

    expect(raiz.querySelector('[data-del-cliente]')?.textContent?.trim()).toBe(
      'Clínica de ejemplo S.A.S.',
    );
    raiz.querySelector('form')!.dispatchEvent(new Event('submit'));
    await asentar(fixture);
    const guardando = http.expectOne({
      method: 'PATCH',
      url: 'http://localhost:8081/v1/api/headquarters/s1',
    });

    raiz
      .querySelector('[role="dialog"]')!
      .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    raiz.querySelector<HTMLElement>('[data-cerrar]')!.click();
    [...raiz.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Cancelar')!.click();
    expect(raiz.querySelector('[data-cerrar]')!.getAttribute('aria-disabled')).toBe('true');
    expect(cerrada).toBe(0);

    guardando.flush({ id: 's1' });
    await asentar(fixture);
    http.match(() => true).forEach((p) => p.flush({}));
    await asentar(fixture);
    raiz.querySelector<HTMLElement>('[data-cerrar]')!.click();
    expect(cerrada).toBe(1);
    fixture.destroy();
  });
});

describe('Ventana de editar una sede: Escape y el buscador de la ciudad (2026-12-18)', () => {
  it('Escape con la lista de ciudades abierta cierra la lista, no la ventana', async () => {
    const desinstalar = instalarAlmacenamiento();
    try {
      TestBed.configureTestingModule({
        providers: [
          ...proveerApiSimulado(),
          ...proveerSesionFalsa({ autoridades: ['admin.full'] }),
          provideRouter([]),
        ],
      });
      const http = TestBed.inject(HttpTestingController);
      const fixture = TestBed.createComponent(VentanaEditarSede);
      fixture.componentRef.setInput('id', 's1');
      let cerrada = 0;
      fixture.componentInstance.cerrar.subscribe(() => (cerrada += 1));
      fixture.detectChanges();
      await asentar(fixture);
      http.expectOne('http://localhost:8081/v1/api/headquarters/s1').flush({
        id: 's1',
        nombre: 'Sede principal',
        idCiudad: 'ci1',
        calle: '1',
        carrera: '2',
        numero: '3-4',
        estadoActivo: true,
      });
      http.expectOne('http://localhost:8081/v1/api/cities').flush([
        { id: 'ci1', nombre: 'Bogotá', idPais: 'co' },
        { id: 'ci2', nombre: 'Boyacá', idPais: 'co' },
      ]);
      await asentar(fixture);
      await escribirEnBuscador(fixture, 'idCiudad', 'bo');
      const campo = (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>(
        '#idCiudad',
      )!;
      expect(campo.getAttribute('aria-expanded')).toBe('true');

      campo.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      fixture.detectChanges();
      expect(cerrada).toBe(0);

      campo.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      expect(cerrada).toBe(1);
      http.verify();
      fixture.destroy();
    } finally {
      desinstalar();
    }
  });
});

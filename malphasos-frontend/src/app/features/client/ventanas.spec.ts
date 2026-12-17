import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../testing/entorno';
import { proveerSesionFalsa } from '../../../testing/keycloak-falso';
import { asentar } from '../../../testing/pantalla';
import { VentanaEditarCliente } from './detalle/ventana-editar-cliente';
import { VentanaNuevaSede } from './detalle/ventana-nueva-sede';
import { VentanaNuevoCliente } from './lista/ventana-nuevo-cliente';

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
  ];

  for (const [nombre, componente, entradas] of casos) {
    it(`${nombre}: el foco empieza en la cruz y Escape la cierra`, async () => {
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

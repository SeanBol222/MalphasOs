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

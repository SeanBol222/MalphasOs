import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { proveerApiSimulado } from '../../../testing/entorno';
import { proveerSesionFalsa } from '../../../testing/keycloak-falso';
import { asentar, responderA } from '../../../testing/pantalla';
import { ID_MARCA, ID_MODELO, ID_TIPO, responderAlCatalogo } from '../../../testing/catalogo';
import { VentanaDeAlta } from './catalogo/ventana-de-alta';
import { VentanaRegistrarEquipo } from './lista/ventana-registrar-equipo';
import { VentanaPasarEquipos } from './area/ventana-pasar-equipos';

/**
 * El marco de las ventanas de equipos, montado solo: al abrirse el foco va a la cruz, para que el
 * teclado empiece dentro y no en la página de detrás, y Escape avisa de que se cierra. La ronda completa
 * de mutaciones (2026-12-17) halló que ninguna prueba lo ejercía en estas ventanas: las pantallas que las
 * abren miraban lo de dentro, no el marco.
 */
describe('Ventanas de equipos: foco y Escape', () => {
  const casos: [
    string,
    Type<{ cerrar: { subscribe(f: () => void): unknown } }>,
    Record<string, unknown>,
  ][] = [
    ['alta del catálogo', VentanaDeAlta, { titulo: 'Nueva marca' }],
    ['registrar equipo', VentanaRegistrarEquipo, {}],
    [
      'registrar equipo con el área dada',
      VentanaRegistrarEquipo,
      { idArea: 'a1', deDonde: 'Urgencias · Sede principal' },
    ],
    ['pasar equipos a otra área', VentanaPasarEquipos, { idArea: 'a1' }],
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

describe('Registrar equipo con el área dada (2026-12-18, cambio 13)', () => {
  const API = 'http://localhost:8081/v1/api';

  it('dice de qué área y sede viene, y no se cierra mientras registra', async () => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades: ['admin.full'] }),
        provideRouter([]),
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(VentanaRegistrarEquipo);
    fixture.componentRef.setInput('idArea', 'a1');
    fixture.componentRef.setInput('deDonde', 'Urgencias · Sede principal');
    let cerrada = 0;
    let registrado = 0;
    fixture.componentInstance.cerrar.subscribe(() => (cerrada += 1));
    fixture.componentInstance.registrado.subscribe(() => (registrado += 1));
    fixture.detectChanges();
    await responderA(fixture, http, `${API}/service-areas/a1`, {
      id: 'a1',
      nombre: 'Urgencias',
      idSede: 's1',
      estadoActivo: true,
    });
    await responderA(fixture, http, `${API}/headquarters/s1`, {
      id: 's1',
      nombre: 'Sede principal',
      idCliente: 'c1',
    });
    await responderA(fixture, http, `${API}/clients/c1`, {
      id: 'c1',
      razonSocial: 'Clínica de ejemplo S.A.S.',
    });
    await responderAlCatalogo(fixture, http);
    const raiz = fixture.nativeElement as HTMLElement;

    expect(raiz.querySelector('[data-de-donde]')?.textContent?.trim()).toBe(
      'Urgencias · Sede principal',
    );
    for (const [id, valor] of [
      ['idTipoElegido', ID_TIPO],
      ['idMarcaElegida', ID_MARCA],
      ['idModelo', ID_MODELO],
    ]) {
      const campo = raiz.querySelector<HTMLSelectElement>(`#${id}`)!;
      campo.value = valor;
      campo.dispatchEvent(new Event('change'));
      fixture.detectChanges();
    }
    raiz.querySelector('form')!.dispatchEvent(new Event('submit'));
    await asentar(fixture);
    const alta = http.expectOne({ method: 'POST', url: `${API}/service-areas/a1/equipments` });

    raiz
      .querySelector('[role="dialog"]')!
      .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    raiz.querySelector<HTMLElement>('[data-cerrar]')!.click();
    expect(raiz.querySelector('[data-cerrar]')!.getAttribute('aria-disabled')).toBe('true');
    expect(cerrada).toBe(0);

    alta.flush({ id: 'ec1' });
    await asentar(fixture);
    http.match(() => true).forEach((p) => p.flush([]));
    await asentar(fixture);
    expect(registrado).toBe(1);
    fixture.destroy();
  });
});

import { ComponentFixture, TestBed } from '@angular/core/testing';
import { asentar } from '../../../../testing/pantalla';
import { botonDe, esperarPieDeTinta } from '../../../../testing/pie-de-ventana';
import { calibracion, HUMEDAD, TEMPERATURA } from '../../../../testing/calibracion';
import { Calibracion, ReporteDeServicio } from '../../../core/api/tipos';
import { resumenDeConformidad, VentanaDeCierre } from './ventana-de-cierre';

/**
 * La ventana que confirma el cierre de un reporte, montada sola: lo que cuenta y lo que dice sale de lo
 * que recibe, y la ficha del reporte solo la abre. Lo que aquí se fija lo dejó sin prueba la ronda
 * completa de mutaciones del 2026-12-17.
 */
describe('La ventana de cierre de un reporte', () => {
  let fixture: ComponentFixture<VentanaDeCierre>;
  let cerradas: number;

  beforeEach(() => {
    fixture = TestBed.createComponent(VentanaDeCierre);
    cerradas = 0;
    fixture.componentInstance.cerrar.subscribe(() => (cerradas += 1));
  });

  async function montar(entradas: Record<string, unknown>): Promise<void> {
    for (const [nombre, valor] of Object.entries(entradas)) {
      fixture.componentRef.setInput(nombre, valor);
    }
    await asentar(fixture);
  }

  const raiz = () => fixture.nativeElement as HTMLElement;
  const en = (selector: string) =>
    raiz().querySelector(selector)?.textContent?.replace(/\s+/g, ' ').trim();
  const confirmar = () => raiz().querySelector<HTMLButtonElement>('[data-confirmar-cierre]')!;

  /** Una calibración con los resultados que se le pidan: [conforme, marcado] por punto, en un parámetro. */
  function juzgada(nombre: string, puntos: [boolean, boolean][]): Calibracion {
    return calibracion({
      parametros: [
        {
          ...TEMPERATURA,
          nombre,
          pruebas: [
            {
              ...TEMPERATURA.pruebas![0],
              puntos: puntos.map(([conforme, marcado], i) => ({
                id: `p${i}`,
                orden: i + 1,
                emp: 3,
                lecturas: [{ secuencia: 1, valor: 20 }],
                resultado: { conforme, marcado },
              })),
            },
          ],
        },
      ],
    });
  }

  describe('una calibración', () => {
    it('se titula como calibración, y fuera de servicio imprime «No apto para el servicio»', async () => {
      await montar({
        esCalibracion: true,
        calibracion: juzgada('Temperatura', [[true, false]]),
        resultado: 'FUERA_DE_SERVICIO',
        etiquetaDelResultado: 'Fuera de servicio',
      });

      expect(en('#cierre-titulo')).toBe('Cerrar la calibración');
      expect(confirmar().textContent?.trim()).toBe('Cerrar la calibración');
      expect(raiz().textContent).toContain('El informe imprime «No apto para el servicio»');
    });

    it('un punto no conforme no cuenta como marcado aunque el servidor lo marque', async () => {
      await montar({
        esCalibracion: true,
        calibracion: juzgada('Temperatura', [
          [true, true],
          [false, true],
        ]),
      });

      expect(en('[data-conformes]')).toBe('1 de 2');
      expect(en('[data-marcados]')).toBe('1 · temperatura');
      expect(en('[data-aviso-marcados]')).toBe(
        'Un punto es conforme, pero su error más la incertidumbre pasa del EMP. El informe lo marca con *.',
      );
    });

    it('sin marcados no hay aviso, y un parámetro con dos marcados se nombra una sola vez', async () => {
      await montar({ esCalibracion: true, calibracion: juzgada('Temperatura', [[true, false]]) });
      expect(raiz().querySelector('[data-aviso-marcados]')).toBeNull();

      expect(
        resumenDeConformidad(
          juzgada('Temperatura', [
            [true, true],
            [true, true],
          ]),
        ).conMarca,
      ).toEqual(['temperatura']);
    });
  });

  describe('un reporte de verificación', () => {
    const reporte = (cambios: Partial<ReporteDeServicio>): ReporteDeServicio =>
      ({ pasos: [], lecturas: [], patrones: [], ...cambios }) as ReporteDeServicio;

    it('cuenta los pasos marcados —hechos o no aplica—, y «1 hecho» en singular', async () => {
      await montar({
        reporte: reporte({
          pasos: [
            { estado: 'HECHO' },
            { estado: 'NO_APLICA' },
            { estado: 'PENDIENTE' },
          ] as ReporteDeServicio['pasos'],
        }),
      });

      expect(en('#cierre-titulo')).toBe('Cerrar el reporte');
      expect(en('[data-protocolo] dd')).toBe('2 de 3 pasos');
      expect(en('[data-protocolo]')).toContain('1 hecho · 1 no aplica');
    });

    it('sin protocolo dice el trabajo, recortado, y en un correctivo lo llama «Trabajo realizado»', async () => {
      await montar({
        reporte: reporte({ procedimientos: '  Cambio de fusible  ' }),
        esCorrectivo: true,
      });

      expect(raiz().querySelector('[data-trabajo] dt')?.textContent?.trim()).toBe(
        'Trabajo realizado',
      );
      expect(raiz().querySelector('[data-trabajo] dd')?.textContent).toBe('Cambio de fusible');
    });

    it('un patrón que sale en dos verificaciones se cuenta una vez', async () => {
      await montar({
        reporte: reporte({
          lecturas: [{ valorEquipo: 1, conforme: true }] as ReporteDeServicio['lecturas'],
          patrones: [{ id: 'pat1' }, { id: 'pat1' }] as ReporteDeServicio['patrones'],
        }),
      });

      expect(raiz().querySelector('[data-verificacion]')?.textContent).toContain(
        'Contra 1 patrón vigente',
      );
    });

    it('con una lectura sin juzgar dice «1 lectura», y nada de tolerancias', async () => {
      await montar({
        reporte: reporte({ lecturas: [{ valorEquipo: 1 }] as ReporteDeServicio['lecturas'] }),
      });

      expect(en('[data-verificacion] [data-conformes]')).toBe('1 lectura');
      expect(raiz().querySelector('[data-sin-tolerancia]')).toBeNull();
    });

    it('una lectura fuera de tolerancia se avisa en singular, y la que no tiene tolerancia se cuenta', async () => {
      await montar({
        reporte: reporte({
          lecturas: [
            { valorEquipo: 1, conforme: true },
            { valorEquipo: 2, conforme: false },
            { valorEquipo: 3 },
          ] as ReporteDeServicio['lecturas'],
        }),
      });

      expect(en('[data-verificacion] [data-conformes]')).toBe('1 de 2 conformes');
      expect(en('[data-sin-tolerancia]')).toBe('1 sin tolerancia declarada');
      expect(en('[data-aviso-fuera-de-tolerancia]')).toBe(
        'Una lectura quedó fuera de tolerancia. El informe las imprime como no conformes.',
      );
    });
  });

  describe('mientras se cierra', () => {
    beforeEach(async () => {
      await montar({ esCalibracion: true, calibracion: juzgada('Humedad', [[true, false]]) });
      fixture.componentRef.setInput('enviando', true);
      await asentar(fixture);
    });

    it('el botón se bloquea y dice «Cerrando…»', () => {
      expect(confirmar().disabled).toBe(true);
      expect(confirmar().textContent?.trim()).toBe('Cerrando…');
    });

    it('en el pie de tinta, los dos se apagan en gris sin fondo (2026-12-17)', () => {
      const pie = esperarPieDeTinta(raiz(), {
        principal: 'Cerrando…',
        claros: ['Volver a revisar'],
        iconos: {
          'Volver a revisar': 'x',
          'Cerrando…': 'candado',
        },
      });

      expect(confirmar().disabled).toBe(true);
      expect(botonDe(pie, 'Volver a revisar').getAttribute('aria-disabled')).toBe('true');
    });

    it('ni Escape ni la equis la cierran, y la equis lo dice', () => {
      const equis = raiz().querySelector<HTMLButtonElement>('[data-cerrar]')!;
      expect(equis.getAttribute('aria-disabled')).toBe('true');

      equis.click();
      raiz()
        .querySelector('[data-ventana-de-cierre]')!
        .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));

      expect(cerradas).toBe(0);
    });
  });

  it('el pie es de tinta, fuera de lo que se desplaza: «Volver a revisar» claro y cerrar en rojo (2026-12-17)', async () => {
    await montar({ esCalibracion: true, calibracion: juzgada('Humedad', [[true, false]]) });

    const pie = esperarPieDeTinta(raiz(), {
      principal: 'Cerrar la calibración',
      claros: ['Volver a revisar'],
      iconos: {
        'Volver a revisar': 'x',
        'Cerrar la calibración': 'candado',
      },
    });

    expect(pie.closest('.overflow-y-auto')).toBeNull();
  });

  it('lo que el servidor rechaza se ve encima del pie, fuera de lo que se desplaza (2026-12-18)', async () => {
    await montar({
      esCalibracion: true,
      calibracion: juzgada('Humedad', [[true, false]]),
      error: 'No se pudo cerrar el reporte.',
      detalles: ['Faltan lecturas en Humedad'],
    });

    const aviso = raiz().querySelector<HTMLElement>('[data-error-del-cierre]')!;
    expect(aviso.getAttribute('role')).toBe('alert');
    expect(aviso.textContent).toContain('No se pudo cerrar el reporte.');
    expect(aviso.textContent).toContain('Faltan lecturas en Humedad');
    expect(aviso.parentElement!.closest('.overflow-y-auto')).toBeNull();
    // Con un tope de alto y su propio desplazamiento: con muchos detalles no saca el pie de la pantalla.
    expect(aviso.className.split(' ')).toEqual(
      expect.arrayContaining(['max-h-[35dvh]', 'overflow-y-auto', 'shrink-0']),
    );
    expect(aviso.nextElementSibling!.classList).toContain('pie-de-ventana');
    expect(aviso.querySelector('[role="status"]')).toBeNull();
  });

  it('sin enviar, Escape la cierra', async () => {
    await montar({ esCalibracion: true, calibracion: calibracion({ parametros: [HUMEDAD] }) });

    raiz()
      .querySelector('[data-ventana-de-cierre]')!
      .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));

    expect(cerradas).toBe(1);
  });
});

import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar, atenderRefresco, responderA } from '../../../../testing/pantalla';
import {
  botonDe,
  esperarPieAlFondo,
  esperarPieDeTinta,
  pieDeTinta,
} from '../../../../testing/pie-de-ventana';
import { esperarCampoYLuegoElPie } from '../../../../testing/orden-del-pie';
import { MARCAS, URL_MARCAS, buscarConLaLupa } from '../../../../testing/catalogo';
import { Marcas, TANDA } from './marcas';

describe('Marcas del catalogo', () => {
  let fixture: ComponentFixture<Marcas>;
  let http: HttpTestingController;

  function montar(autoridades: readonly string[] = ['equipment.read', 'equipment.write']): void {
    TestBed.configureTestingModule({
      providers: [...proveerApiSimulado(), ...proveerSesionFalsa({ autoridades })],
    });
    fixture = TestBed.createComponent(Marcas);
    http = TestBed.inject(HttpTestingController);
  }

  beforeEach(() => montar());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';

  async function abrir(marcas: object = MARCAS): Promise<void> {
    fixture.detectChanges();
    await responderA(fixture, http, URL_MARCAS, marcas);
  }

  function pulsar(etiqueta: string, posicion = 0): void {
    const botones = [...raiz().querySelectorAll('button')].filter(
      (b) => b.textContent?.trim() === etiqueta,
    );

    if (!botones.length) {
      throw new Error(`No hay ningun boton que diga "${etiqueta}"`);
    }

    botones[posicion].click();
    fixture.detectChanges();
  }

  it('lista las activas, y la retirada solo al pedirla en el panel, por peso y no por color (2026-12-06)', async () => {
    await abrir();
    const nombres = () => [...raiz().querySelectorAll('tbody td:first-child')];

    expect(nombres().map((n) => n.textContent?.trim())).toEqual(['Welch Allyn']);
    expect(nombres()[0].className).toContain('font-bold');

    // Lo retirado se ve desde el panel desde el 2026-12-06: se piden los retirados.
    raiz().querySelector<HTMLButtonElement>('[data-segmento="Marcas:Retirados"]')!.click();
    await asentar(fixture);
    expect(nombres().map((n) => n.textContent?.trim())).toEqual(['Marca retirada']);
    expect(nombres()[0].className).not.toContain('font-bold');
    expect(nombres().every((n) => !n.className.includes('text-accent'))).toBe(true);
    expect([...raiz().querySelectorAll('[data-ficha]')].map((f) => f.textContent?.trim())).toEqual([
      'Marcas: retirados',
    ]);
  });

  it('el alta no esta a la vista: se abre con «Nueva marca» y se cierra con «Cancelar»', async () => {
    await abrir();
    expect(raiz().querySelector('#marcaNueva')).toBeNull();

    pulsar('Nueva marca');
    expect(raiz().querySelector('#marcaNueva')).not.toBeNull();

    pulsar('Cancelar');
    expect(raiz().querySelector('#marcaNueva')).toBeNull();
  });

  it('el alta lleva el pie de tinta: «Cancelar» claro y «Añadir» en rojo, debajo de los campos (2026-12-17)', async () => {
    await abrir();
    pulsar('Nueva marca');

    const pie = esperarPieDeTinta(raiz().querySelector('[role="dialog"]')!, {
      principal: 'Añadir',
      claros: ['Cancelar'],
      iconos: {
        Cancelar: 'x',
        Añadir: 'mas',
      },
    });
    esperarPieAlFondo(pieDeTinta(raiz().querySelector('[role="dialog"]')!, 'Añadir'));

    expect(pie.querySelector('#marcaNueva')).toBeNull();
  });

  it('con el pie abajo, el tabulador va del nombre a «Cancelar» y luego a «Añadir» (QA, 2026-12-18)', async () => {
    await abrir();
    pulsar('Nueva marca');
    const ventana = raiz().querySelector<HTMLElement>('[role="dialog"]')!;

    esperarCampoYLuegoElPie(ventana, ventana.querySelector<HTMLElement>('#marcaNueva')!, [
      botonDe(ventana, 'Cancelar'),
      botonDe(ventana, 'Añadir'),
    ]);
  });

  it('busca sin tildes ni mayusculas', async () => {
    await abrir();
    const nombres = () =>
      [...raiz().querySelectorAll('tbody td:first-child')].map((n) => n.textContent?.trim());

    await buscarConLaLupa(fixture, 'filtroMarcas', 'WELCH');
    expect(nombres()).toEqual(['Welch Allyn']);

    await buscarConLaLupa(fixture, 'filtroMarcas', 'omron');
    expect(texto()).toContain('Ninguna marca coincide con «omron»');
  });

  it('anadir una marca manda el nombre, refresca la lista y cierra el alta', async () => {
    await abrir();
    pulsar('Nueva marca');

    const campo = raiz().querySelector<HTMLInputElement>('#marcaNueva')!;
    campo.value = 'Omron';
    campo.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    pulsar('Añadir');
    await asentar(fixture);

    const alta = http.expectOne({ method: 'POST', url: URL_MARCAS });

    expect(alta.request.body).toEqual({ nombre: 'Omron' });
    alta.flush({ id: 'm3' });
    await asentar(fixture);
    await atenderRefresco(fixture, http, URL_MARCAS, MARCAS);
    expect(raiz().querySelector('#marcaNueva')).toBeNull();
  });

  it('una marca sin nombre no llega al servidor', async () => {
    await abrir();
    pulsar('Nueva marca');
    pulsar('Añadir');
    await asentar(fixture);

    http.expectNone({ method: 'POST', url: URL_MARCAS });
    expect(texto()).toContain('El nombre es obligatorio');
  });

  it('renombrar llega con el nombre actual puesto y manda un PATCH', async () => {
    await abrir();
    // La única activa: la retirada solo se ve al pedirla.
    pulsar('Renombrar');

    const campo = raiz().querySelector<HTMLInputElement>('#marca-m1')!;

    expect(campo.value).toBe('Welch Allyn');

    campo.value = 'Welch Allyn Inc';
    campo.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    pulsar('Guardar');
    await asentar(fixture);

    const cambio = http.expectOne({ method: 'PATCH', url: `${URL_MARCAS}/m1` });

    expect(cambio.request.body).toEqual({ nombre: 'Welch Allyn Inc' });
    cambio.flush({ id: 'm1' });
    await asentar(fixture);
    await atenderRefresco(fixture, http, URL_MARCAS, MARCAS);
  });

  it('solo la marca activa ofrece retirarse', async () => {
    await abrir();

    const retirar = [...raiz().querySelectorAll('button')].filter(
      (b) => b.textContent?.trim() === 'Retirar',
    );

    expect(retirar).toHaveLength(1);

    // Desde el 2026-11-20 pregunta antes: el primer clic no retira.
    retirar[0].click();
    await asentar(fixture);
    http.expectNone({ method: 'DELETE', url: `${URL_MARCAS}/m1` });
    expect(texto()).toContain('¿Seguro que quiere retirar?');
    // Mientras pregunta, la fila solo enseña la pregunta: «Renombrar» se oculta.
    expect(
      [...raiz().querySelectorAll('[data-marca="m1"] button')].map((b) => b.textContent?.trim()),
    ).toEqual(['Retirar', 'Cancelar']);

    raiz().querySelector<HTMLButtonElement>('[data-confirmar-retiro]')!.click();
    fixture.detectChanges();
    await asentar(fixture);

    http.expectOne({ method: 'DELETE', url: `${URL_MARCAS}/m1` }).flush(null);
    await asentar(fixture);
    // La recarga trae la marca otra vez: si la pregunta se va es porque se cerró.
    await atenderRefresco(fixture, http, URL_MARCAS, MARCAS);
    expect(texto()).not.toContain('¿Seguro que quiere retirar');
  });

  it('«Cancelar» deja la marca como estaba, sin retirarla', async () => {
    await abrir();
    pulsar('Retirar');
    await asentar(fixture);
    pulsar('Cancelar');
    await asentar(fixture);

    http.expectNone({ method: 'DELETE', url: `${URL_MARCAS}/m1` });
    expect(texto()).not.toContain('¿Seguro que quiere retirar');
  });

  it('sin equipment.write se ve el catalogo y no se toca', async () => {
    // Es el caso del grupo clients, que tiene equipment.read y nada mas. El frontend oculta; el
    // permiso lo sigue comprobando el servidor.
    TestBed.resetTestingModule();
    montar(['equipment.read']);
    await abrir();

    expect(texto()).toContain('Welch Allyn');
    expect(texto()).not.toContain('Nueva marca');
    // Solo queda la lupa y lo que ordena —la cabecera y, en un telefono, el boton de encima—: buscar y
    // ordenar no tocan nada.
    // Y los filtros del panel desde el 2026-12-06: tampoco tocan nada.
    expect(
      [
        ...raiz().querySelectorAll(
          'button:not([data-lupa]):not([data-ordenar]):not([data-ordenar-movil]):not([data-filtros]):not([data-segmento]):not([data-cerrar-filtros])',
        ),
      ].filter((b) => b.textContent?.trim() !== 'Quitar filtros'),
    ).toHaveLength(0);
  });

  it('un fallo del API se ensena traducido, con el codigo real del modulo', async () => {
    await abrir();
    pulsar('Nueva marca');
    const campo = raiz().querySelector<HTMLInputElement>('#marcaNueva')!;
    campo.value = 'Omron';
    campo.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    pulsar('Añadir');
    await asentar(fixture);
    http.expectOne({ method: 'POST', url: URL_MARCAS }).flush(
      { code: 'ERR_EQUIPMENT_007', message: 'Invalid equipment data', details: [] },
      { status: 400, statusText: 'Bad Request' },
    );
    await asentar(fixture);

    const aviso = raiz().querySelector('[role="alert"]');

    expect(aviso?.textContent).toContain('Revise los datos del equipo');
    expect(aviso?.textContent).not.toContain('Invalid');
  });

  afterEach(() => http.verify());

  describe('Por tandas (2026-12-04)', () => {
    /** Muchas marcas, con nombres que se ordenan como se numeran. */
    const muchas = (cuantas: number) =>
      Array.from({ length: cuantas }, (_, i) => ({
        id: `m-${i}`,
        nombre: `Marca ${String(i + 1).padStart(3, '0')}`,
        estadoActivo: true,
      }));
    const filas = () => raiz().querySelectorAll('tbody tr[data-marca]');
    const verMas = () => raiz().querySelector<HTMLButtonElement>('[data-ver-mas]');
    const pintadas = () =>
      raiz().querySelector('[data-pintadas]')?.textContent?.replace(/\s+/g, ' ').trim();

    it('pinta quince y la siguiente tanda al pedirla, sin volver a pedir nada al servidor', async () => {
      await abrir(muchas(40));
      expect(TANDA).toBe(15);
      expect(filas()).toHaveLength(15);
      expect(pintadas()).toBe('15 de 40');

      verMas()!.click();
      fixture.detectChanges();
      expect(filas()).toHaveLength(30);
      expect(verMas()!.textContent?.trim()).toBe('Ver 10 más');

      verMas()!.click();
      fixture.detectChanges();
      expect(pintadas()).toBe('40 de 40');
      expect(verMas()).toBeNull();
      // http.verify() delataría otra petición de las marcas.
    });

    it('una lista que acaba justo al final de una tanda no ofrece una más, vacía', async () => {
      await abrir(muchas(15));

      expect(pintadas()).toBe('15 de 15');
      expect(verMas()).toBeNull();
    });

    it('buscar vuelve a la primera tanda de lo encontrado', async () => {
      await abrir(muchas(40));
      verMas()!.click();
      fixture.detectChanges();
      expect(filas()).toHaveLength(30);

      await buscarConLaLupa(fixture, 'filtroMarcas', 'marca 0');

      expect(filas()).toHaveLength(15);
      expect(pintadas()).toBe('15 de 40');
    });

    it('invertir el orden vuelve a la primera tanda, y empieza por la última marca', async () => {
      await abrir(muchas(40));
      verMas()!.click();
      fixture.detectChanges();

      raiz().querySelector<HTMLButtonElement>('[data-ordenar]')!.click();
      await asentar(fixture);

      expect(filas()).toHaveLength(15);
      expect(filas()[0].textContent).toContain('Marca 040');
    });
  });
});

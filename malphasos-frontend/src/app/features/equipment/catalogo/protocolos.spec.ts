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
import { PROTOCOLOS, URL_PROTOCOLOS, buscarConLaLupa } from '../../../../testing/catalogo';
import { Protocolos, TANDA } from './protocolos';

/** El catalogo de protocolos de mantenimiento, del 2026-10-10. */
describe('Protocolos del catálogo', () => {
  let fixture: ComponentFixture<Protocolos>;
  let http: HttpTestingController;

  function montar(autoridades: readonly string[] = ['equipment.read', 'equipment.write']): void {
    TestBed.configureTestingModule({
      providers: [...proveerApiSimulado(), ...proveerSesionFalsa({ autoridades })],
    });
    fixture = TestBed.createComponent(Protocolos);
    http = TestBed.inject(HttpTestingController);
  }

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';
  const filas = () => [...raiz().querySelectorAll('tbody tr')];

  async function abrir(protocolos: object = PROTOCOLOS): Promise<void> {
    fixture.detectChanges();
    await responderA(fixture, http, URL_PROTOCOLOS, protocolos);
  }

  async function escribir(id: string, valor: string): Promise<void> {
    const campo = raiz().querySelector<HTMLInputElement | HTMLTextAreaElement>(`#${id}`)!;
    campo.value = valor;
    campo.dispatchEvent(new Event('input'));
    await asentar(fixture);
  }

  async function pulsar(etiqueta: string): Promise<void> {
    const boton = [...raiz().querySelectorAll('button')].find(
      (b) => b.textContent?.trim() === etiqueta,
    );

    if (!boton) {
      throw new Error(`No hay ningun boton que diga "${etiqueta}"`);
    }

    boton.click();
    await asentar(fixture);
  }

  afterEach(() => http.verify());

  it('lista por nombre, y el estado se distingue por peso y no por color', async () => {
    // Hasta el 2026-11-20 iban los vigentes primero; desde entonces el catalogo ordena por su primera
    // columna, de la A a la Z, y el retirado se reconoce por el peso.
    montar();
    await abrir([PROTOCOLOS[2], PROTOCOLOS[0], PROTOCOLOS[1]]);

    // Los vigentes; el retirado solo al pedirlo en el panel (2026-12-06).
    expect(filas().map((f) => f.textContent)).not.toContain('Protocolo viejo');
    expect(filas()[0]!.querySelectorAll('td')[2]!.className).toContain('font-semibold');

    raiz().querySelector<HTMLButtonElement>('[data-segmento="Protocolos:Retirados"]')!.click();
    await asentar(fixture);
    expect(filas()[0]?.textContent).toContain('Protocolo viejo');
    expect(filas()[0]?.textContent).toContain('Retirado');
    const estados = filas().map((fila) => fila.querySelectorAll('td')[2]!);
    expect(estados[0]!.className).not.toContain('font-semibold');
    expect(estados.every((celda) => !celda.className.includes('accent'))).toBe(true);
  });

  it('el buscador filtra por nombre o descripción, sin tildes', async () => {
    montar();
    await abrir();
    await buscarConLaLupa(fixture, 'filtroProtocolos', 'multimetro');

    expect(filas()).toHaveLength(1);
    expect(filas()[0]?.textContent).toContain('Verificación eléctrica');
  });

  it('la cabecera invierte el orden por nombre', async () => {
    montar();
    await abrir();
    const nombres = () => filas().map((fila) => fila.querySelector('td')!.textContent);

    expect(nombres()[0]).toContain('Limpieza');
    raiz().querySelector<HTMLButtonElement>('[data-ordenar]')!.click();
    await asentar(fixture);

    expect(nombres()[0]).toContain('Verificación eléctrica');
  });

  it('el alta no esta a la vista: se abre con «Nuevo protocolo» y se cierra con «Cancelar»', async () => {
    montar();
    await abrir();
    expect(raiz().querySelector('#protocoloNombre')).toBeNull();

    await pulsar('Nuevo protocolo');
    expect(raiz().querySelector('#protocoloNombre')).not.toBeNull();

    await pulsar('Cancelar');
    expect(raiz().querySelector('#protocoloNombre')).toBeNull();
  });

  it('el alta lleva el pie de tinta: «Cancelar» claro y «Crear protocolo» en rojo (2026-12-17)', async () => {
    montar();
    await abrir();
    await pulsar('Nuevo protocolo');

    esperarPieDeTinta(raiz().querySelector('[role="dialog"]')!, {
      principal: 'Crear protocolo',
      claros: ['Cancelar'],
      iconos: {
        Cancelar: 'x',
        'Crear protocolo': 'mas',
      },
    });
    esperarPieAlFondo(pieDeTinta(raiz().querySelector('[role="dialog"]')!, 'Crear protocolo'));
  });

  it('con el pie abajo, el tabulador va de los campos a «Cancelar» y luego a «Crear protocolo» (QA, 2026-12-18)', async () => {
    montar();
    await abrir();
    await pulsar('Nuevo protocolo');
    const ventana = raiz().querySelector<HTMLElement>('[role="dialog"]')!;

    esperarCampoYLuegoElPie(ventana, ventana.querySelector<HTMLElement>('#protocoloDescripcion')!, [
      botonDe(ventana, 'Cancelar'),
      botonDe(ventana, 'Crear protocolo'),
    ]);
  });

  it('crear avisa de los parecidos y manda nombre y descripción', async () => {
    montar();
    await abrir();
    await pulsar('Nuevo protocolo');
    await escribir('protocoloNombre', 'Limpieza profunda');

    expect(texto()).toContain('Ya existen protocolos parecidos');

    await escribir('protocoloDescripcion', ' Con cepillo. ');
    await pulsar('Crear protocolo');

    const alta = http.expectOne({ method: 'POST', url: URL_PROTOCOLOS });
    expect(alta.request.body).toEqual({ nombre: 'Limpieza profunda', descripcion: 'Con cepillo.' });
    alta.flush({
      id: 'pr9',
      nombre: 'Limpieza profunda',
      descripcion: 'Con cepillo.',
      estadoActivo: true,
    });
    // La recarga del catalogo sale un tic despues de la escritura.
    await asentar(fixture);
    await atenderRefresco(fixture, http, URL_PROTOCOLOS, PROTOCOLOS);
    // Creado, el alta se cierra.
    expect(raiz().querySelector('#protocoloNombre')).toBeNull();
  });

  it('uno retirado no cuenta como parecido ni como repetido: su nombre está libre', async () => {
    // El indice unico del servidor es solo entre vigentes. Avisar de un retirado empujaria a usar algo
    // que ya no se puede asignar.
    montar();
    await abrir();
    await pulsar('Nuevo protocolo');
    await escribir('protocoloNombre', 'Protocolo viejo');

    expect(texto()).not.toContain('Ya existe');
    expect(texto()).not.toContain('parecidos');
  });

  it('con el mismo nombre que uno vigente no deja crearlo', async () => {
    // Sin tildes ni mayusculas es el mismo, que es lo que el servidor rechazaria con un 409.
    montar();
    await abrir();
    await pulsar('Nuevo protocolo');
    await escribir('protocoloNombre', 'LIMPIEZA Y DESINFECCION');

    expect(texto()).toContain('Ya existe «Limpieza y desinfección»');
    const crear = [...raiz().querySelectorAll('button')].find(
      (b) => b.textContent?.trim() === 'Crear protocolo',
    );
    expect(crear!.disabled).toBe(true);
  });

  it('editar manda los dos campos por PATCH', async () => {
    montar();
    await abrir();
    const editar = filas()[0]!.querySelector('button') as HTMLButtonElement;
    editar.click();
    await asentar(fixture);
    await escribir('descripcion-pr1', 'Paño con alcohol.');
    await pulsar('Guardar');

    const cambio = http.expectOne({ method: 'PATCH', url: `${URL_PROTOCOLOS}/pr1` });
    expect(cambio.request.body).toEqual({
      nombre: 'Limpieza y desinfección',
      descripcion: 'Paño con alcohol.',
    });
    cambio.flush(PROTOCOLOS[0]);
    // La recarga del catalogo sale un tic despues de la escritura.
    await asentar(fixture);
    await atenderRefresco(fixture, http, URL_PROTOCOLOS, PROTOCOLOS);
  });

  it('retirar pide confirmación, y si lo usan tipos vigentes dice el motivo del servidor', async () => {
    montar();
    await abrir();
    const retirar = [...filas()[0]!.querySelectorAll('button')].find(
      (b) => b.textContent?.trim() === 'Retirar',
    )!;
    retirar.click();
    await asentar(fixture);

    expect(http.match({ method: 'DELETE' })).toHaveLength(0);

    expect(texto()).toContain('¿Seguro que quiere retirar?');
    raiz().querySelector<HTMLButtonElement>('[data-confirmar-retiro]')!.click();
    await asentar(fixture);
    http
      .expectOne({ method: 'DELETE', url: `${URL_PROTOCOLOS}/pr1` })
      .flush(
        { code: 'ERR_EQUIPMENT_016', details: ['asignado a 2 tipos de equipo'] },
        { status: 409, statusText: 'Conflict' },
      );
    await asentar(fixture);

    expect(texto()).toContain('Quítelo de ellos antes de retirarlo');
  });

  it('sin equipment.write se lee y no se ofrece ninguna escritura', async () => {
    montar(['equipment.read']);
    await abrir();

    expect(raiz().querySelector('#protocoloNombre')).toBeNull();
    expect([...raiz().querySelectorAll('tbody button')]).toHaveLength(0);
  });

  describe('Por tandas (2026-12-04)', () => {
    /** Muchos protocolos, con nombres que se ordenan como se numeran; el último, de esterilizar. */
    const muchos = (cuantos: number) =>
      Array.from({ length: cuantos }, (_, i) => ({
        id: `p-${i}`,
        nombre: `Protocolo ${String(i + 1).padStart(3, '0')}`,
        clave: `protocolo ${i + 1}`,
        descripcion: i === cuantos - 1 ? 'Esterilizar en autoclave' : 'Limpiar con paño seco',
        estadoActivo: true,
      }));
    const verMas = () => raiz().querySelector<HTMLButtonElement>('[data-ver-mas]');
    const pintados = () =>
      raiz().querySelector('[data-pintadas]')?.textContent?.replace(/\s+/g, ' ').trim();

    it('pinta quince y la siguiente tanda al pedirla, sin volver a pedir nada al servidor', async () => {
      montar();
      await abrir(muchos(40));
      expect(TANDA).toBe(15);
      expect(filas()).toHaveLength(15);
      expect(pintados()).toBe('15 de 40');

      verMas()!.click();
      fixture.detectChanges();
      expect(filas()).toHaveLength(30);
      expect(verMas()!.textContent?.trim()).toBe('Ver 10 más');

      verMas()!.click();
      fixture.detectChanges();
      expect(pintados()).toBe('40 de 40');
      expect(verMas()).toBeNull();
    });

    it('una lista que acaba justo al final de una tanda no ofrece una más, vacía', async () => {
      montar();
      await abrir(muchos(15));

      expect(pintados()).toBe('15 de 15');
      expect(verMas()).toBeNull();
    });

    it('buscar vuelve a la primera tanda, y encuentra en la descripción aunque no esté pintado', async () => {
      montar();
      await abrir(muchos(40));
      verMas()!.click();
      fixture.detectChanges();
      expect(filas()).toHaveLength(30);

      // Lo buscado casa con los cuarenta: si no volviera a la primera tanda, seguirían treinta.
      await buscarConLaLupa(fixture, 'filtroProtocolos', 'protocolo');
      expect(pintados()).toBe('15 de 40');

      await buscarConLaLupa(fixture, 'filtroProtocolos', 'autoclave');
      expect(pintados()).toBe('1 de 1');
      expect(filas()[0].textContent).toContain('Protocolo 040');
    });

    it('invertir el orden vuelve a la primera tanda, y empieza por el último', async () => {
      montar();
      await abrir(muchos(40));
      verMas()!.click();
      fixture.detectChanges();

      raiz().querySelector<HTMLButtonElement>('[data-ordenar]')!.click();
      await asentar(fixture);

      expect(filas()).toHaveLength(15);
      expect(filas()[0].textContent).toContain('Protocolo 040');
    });

    it('el aviso de parecidos compara contra todos, también contra los que no están pintados', async () => {
      montar();
      await abrir(muchos(40));
      await pulsar('Nuevo protocolo');

      await escribir('protocoloNombre', 'Protocolo 040');

      expect(
        raiz().querySelector('[aria-labelledby="protocolo-nuevo"] [role="status"]')?.textContent,
      ).toContain('Ya existe «Protocolo 040»');
      // Y en la lista de parecidos, que sale de todos: con solo los pintados no estaría.
      const parecidos = [
        ...raiz().querySelectorAll('[aria-labelledby="protocolo-nuevo"] [role="status"] li'),
      ].map((li) => li.textContent?.replace(/\s+/g, ' ').trim());
      expect(parecidos).toContain('Protocolo 040 — Esterilizar en autoclave');
      expect(filas()).toHaveLength(15);
    });
  });
});

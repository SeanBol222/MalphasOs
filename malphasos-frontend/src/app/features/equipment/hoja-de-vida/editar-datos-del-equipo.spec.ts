import { QueryClient } from '@tanstack/angular-query-experimental';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { asentar } from '../../../../testing/pantalla';
import { esperarPieDeTinta } from '../../../../testing/pie-de-ventana';
import { HojaDeVida } from '../../../core/api/tipos';
import { HOY } from '../../../core/fechas';
import { EditarDatosDelEquipo } from './editar-datos-del-equipo';

const ID = 'e1';
const API = 'http://localhost:8081/v1/api';
const URL = `${API}/client-equipments/${ID}`;
const URL_USO = `${URL}/usage`;
const URL_IDENTIDAD = `${URL}/identity`;

const MODELO = 'mo1';
/** Lo que el servidor contesta al abrir: con reportes, el modelo y la serie no se corrigen. */
const BLOQUEADO = {
  reportes: 3,
  intervencionesExternas: 1,
  foto: true,
  corregible: false,
  idModelo: MODELO,
};
const LIMPIO = {
  reportes: 0,
  intervencionesExternas: 0,
  foto: false,
  corregible: true,
  idModelo: MODELO,
};

/** Un tipo, dos marcas que lo tienen y dos modelos de la primera: lo justo para la cascada. */
const CATALOGO: Record<string, object[]> = {
  'equipment-types': [{ id: 't1', nombre: 'Monitor de signos vitales', estadoActivo: true }],
  brands: [
    { id: 'b1', nombre: 'Marca de ejemplo', estadoActivo: true },
    { id: 'b2', nombre: 'Otra marca', estadoActivo: true },
  ],
  manufacturers: [{ id: 'f1', nombre: 'Fabricante de ejemplo', estadoActivo: true }],
  equipments: [
    { id: 'q1', idTipoEquipo: 't1', idMarca: 'b1', estadoActivo: true },
    { id: 'q2', idTipoEquipo: 't1', idMarca: 'b2', estadoActivo: true },
  ],
  models: [
    { id: MODELO, nombre: 'MX-300', idEquipo: 'q1', idFabricante: 'f1', estadoActivo: true },
    { id: 'mo2', nombre: 'MX-500', idEquipo: 'q1', idFabricante: 'f1', estadoActivo: true },
    { id: 'mo3', nombre: 'Z-1', idEquipo: 'q2', idFabricante: 'f1', estadoActivo: true },
  ],
};

const HOJA: HojaDeVida = {
  identificacion: {
    idEquipoCliente: ID,
    numeroHojaVida: 'HV-CLI-0042',
    serie: 'SN-2041-7788',
    numeroInventario: 'INV-00318',
    codigoInterno: '7A3E91',
    proveedor: 'Proveedor de Ejemplo S.A.S.',
    fechaCompra: '2019-02-12',
    valorCompra: 12500000,
    estadoActivo: true,
  },
  tecnica: { tipoEquipo: 'Monitor de signos vitales', marca: 'Marca de ejemplo', modelo: 'MX-300' },
  fabricante: {},
  servicioTecnico: [],
};

/** Corregir los datos de un equipo desde su hoja de vida (2026-12-05). */
describe('Editar datos del equipo', () => {
  let fixture: ComponentFixture<EditarDatosDelEquipo>;
  let http: HttpTestingController;

  function montar(hoja: HojaDeVida = HOJA): void {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        { provide: HOY, useValue: () => new Date(2026, 11, 5, 22) },
      ],
    });
    fixture = TestBed.createComponent(EditarDatosDelEquipo);
    fixture.componentRef.setInput('id', ID);
    fixture.componentRef.setInput('hoja', hoja);
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
  }

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const ventana = () => raiz().querySelector<HTMLElement>('[data-ventana]');
  const texto = (el: Element | null) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
  const campo = (id: string) => raiz().querySelector<HTMLInputElement>(`#${id}`)!;

  /** Abre la ventana y contesta qué cita al equipo; por defecto, que tiene reportes y no se corrige. */
  async function abrir(uso: object = BLOQUEADO): Promise<void> {
    raiz().querySelector<HTMLButtonElement>('[data-editar-equipo]')!.click();
    await asentar(fixture);
    http.expectOne(URL_USO).flush(uso);
    await asentar(fixture);
  }

  /** Contesta las cinco listas del catálogo, que se piden solo si el equipo es corregible. */
  async function responderCatalogo(): Promise<void> {
    for (const [recurso, filas] of Object.entries(CATALOGO)) {
      http.expectOne(`${API}/${recurso}`).flush(filas);
    }
    await asentar(fixture);
  }

  function elegir(id: string, valor: string): void {
    const lista = raiz().querySelector<HTMLSelectElement>(`#${id}`)!;
    lista.value = valor;
    lista.dispatchEvent(new Event('change'));
  }

  async function escribir(id: string, valor: string): Promise<void> {
    const control = campo(id);
    control.value = valor;
    control.dispatchEvent(new Event('input'));
    await asentar(fixture);
  }

  async function guardar(): Promise<void> {
    raiz().querySelector<HTMLButtonElement>('[data-guardar]')!.click();
    await asentar(fixture);
  }

  it('la ventana no está hasta que se pulsa el botón', async () => {
    montar();
    expect(ventana()).toBeNull();

    await abrir();

    expect(ventana()).not.toBeNull();
    expect(ventana()!.getAttribute('role')).toBe('dialog');
    expect(ventana()!.getAttribute('aria-modal')).toBe('true');
  });

  it('se abre con los datos actuales, y lo que dice qué máquina es no se puede escribir', async () => {
    montar();
    await abrir();

    expect(campo('editar-placa').value).toBe('INV-00318');
    expect(campo('editar-proveedor').value).toBe('Proveedor de Ejemplo S.A.S.');
    expect(campo('editar-fecha').value).toBe('2019-02-12');
    expect(campo('editar-valor').value).toBe('12500000');
    expect(texto(ventana())).toContain('Marca de ejemplo · MX-300');
    expect(texto(raiz().querySelector('[data-serie]'))).toBe('SN-2041-7788');
    // Una serie real no tiene campo: no se corrige.
    expect(raiz().querySelector('#editar-serie')).toBeNull();
  });

  it('el pie es de tinta: «Cancelar» claro y «Guardar cambios» en rojo con el disquete (2026-12-17)', async () => {
    montar();
    await abrir();

    esperarPieDeTinta(ventana()!, {
      principal: 'Guardar cambios',
      claros: ['Cancelar'],
      disquete: true,
      iconos: {
        Cancelar: 'x',
        'Guardar cambios': 'disquete',
      },
    });
  });

  it('el foco entra en el primer campo al abrir', async () => {
    montar();
    await abrir();

    expect(document.activeElement).toBe(campo('editar-placa'));
  });

  it('guarda lo corregido, vacía la placa si se deja vacía, y cierra', async () => {
    montar();
    await abrir();
    await escribir('editar-placa', '   ');
    await escribir('editar-proveedor', '  Otro proveedor  ');
    await escribir('editar-valor', '9800000');
    await guardar();

    const peticion = http.expectOne({ method: 'PATCH', url: URL });
    // La placa vacía viaja vacía, que es como el servidor la borra; la serie real no viaja.
    expect(peticion.request.body).toEqual({
      numeroInventario: '',
      proveedor: 'Otro proveedor',
      fechaCompra: '2019-02-12',
      valorCompra: 9800000,
    });
    peticion.flush({ id: ID });
    await asentar(fixture);

    expect(ventana()).toBeNull();
    expect(document.activeElement).toBe(raiz().querySelector('[data-editar-equipo]'));
  });

  it('la fecha y el valor ya anotados no se pueden dejar vacíos: el servidor no los borra', async () => {
    montar();
    await abrir();
    await escribir('editar-fecha', '');
    await escribir('editar-valor', '');
    await guardar();

    http.expectNone({ method: 'PATCH', url: URL });
    expect(texto(raiz().querySelector('[data-error-fecha]'))).toBe(
      'La fecha de compra ya anotada se corrige, pero no se borra.',
    );
    expect(texto(raiz().querySelector('[data-error-valor]'))).toBe(
      'El valor de compra ya anotado se corrige, pero no se borra.',
    );
  });

  it('sin fecha ni valor anotados, dejarlos vacíos es no mandarlos', async () => {
    montar({
      ...HOJA,
      identificacion: { ...HOJA.identificacion, fechaCompra: undefined, valorCompra: undefined },
    });
    await abrir();
    await guardar();

    const peticion = http.expectOne({ method: 'PATCH', url: URL });
    expect(peticion.request.body).toEqual({
      numeroInventario: 'INV-00318',
      proveedor: 'Proveedor de Ejemplo S.A.S.',
    });
    peticion.flush({ id: ID });
    await asentar(fixture);
  });

  it('un equipo no se compró en el futuro, ni costó un valor negativo', async () => {
    montar();
    await abrir();
    await escribir('editar-fecha', '2026-12-06');
    await escribir('editar-valor', '-5');
    await guardar();

    http.expectNone({ method: 'PATCH', url: URL });
    expect(texto(raiz().querySelector('[data-error-fecha]'))).toBe(
      'Un equipo no se compró en el futuro.',
    );
    expect(texto(raiz().querySelector('[data-error-valor]'))).toBe(
      'El valor es en pesos enteros y no puede ser negativo.',
    );
  });

  it('se compró hoy vale: la fecha de hoy no es futura', async () => {
    montar();
    await abrir();
    await escribir('editar-fecha', '2026-12-05');
    await guardar();

    expect(raiz().querySelector('[data-error-fecha]')).toBeNull();
    expect(http.expectOne({ method: 'PATCH', url: URL }).request.body.fechaCompra).toBe(
      '2026-12-05',
    );
  });

  it('un campo mal escrito no se marca hasta que se sale de él o se intenta guardar', async () => {
    montar();
    await abrir();
    await escribir('editar-valor', '-5');

    expect(raiz().querySelector('[data-error-valor]')).toBeNull();
    campo('editar-valor').dispatchEvent(new Event('blur'));
    await asentar(fixture);
    expect(raiz().querySelector('[data-error-valor]')).not.toBeNull();
  });

  it('un valor con decimales no se acepta: es en pesos enteros', async () => {
    montar();
    await abrir();
    await escribir('editar-valor', '1500.5');
    await guardar();

    http.expectNone({ method: 'PATCH', url: URL });
    expect(texto(raiz().querySelector('[data-error-valor]'))).toBe(
      'El valor es en pesos enteros y no puede ser negativo.',
    );
  });

  it('con un solo reporte lo dice en singular, y la serie provisional no se enseña como serie', async () => {
    montar({ ...HOJA, identificacion: { ...HOJA.identificacion, serie: 'P:7A3E91' } });
    await abrir({ ...BLOQUEADO, reportes: 1 });

    expect(texto(raiz().querySelector('[data-bloqueos]'))).toContain('1 reporte de servicio');
    expect(raiz().querySelector('[data-serie]')).toBeNull();
  });

  it('con serie provisional pide la de la placa, y la manda recortada', async () => {
    montar({ ...HOJA, identificacion: { ...HOJA.identificacion, serie: 'P:7A3E91' } });
    await abrir();

    expect(texto(ventana())).toContain('Serie provisional · P:7A3E91');
    await escribir('editar-serie', '  SN-9001  ');
    await guardar();

    const peticion = http.expectOne({ method: 'PATCH', url: URL });
    expect(peticion.request.body.serie).toBe('SN-9001');
    peticion.flush({ id: ID });
    await asentar(fixture);
  });

  it('una serie que empieza por «P:» no se acepta, y vacía se queda la provisional', async () => {
    montar({ ...HOJA, identificacion: { ...HOJA.identificacion, serie: 'P:7A3E91' } });
    await abrir();
    await escribir('editar-serie', 'p:123');
    await guardar();

    http.expectNone({ method: 'PATCH', url: URL });
    expect(texto(ventana())).toContain('Una serie no puede empezar por «P:»');

    await escribir('editar-serie', '');
    await guardar();
    const peticion = http.expectOne({ method: 'PATCH', url: URL });
    expect('serie' in peticion.request.body).toBe(false);
    peticion.flush({ id: ID });
    await asentar(fixture);
  });

  it('cancelar, la equis y Escape cierran sin mandar nada', async () => {
    montar();
    await abrir();
    raiz().querySelector<HTMLButtonElement>('[data-cancelar]')!.click();
    await asentar(fixture);
    expect(ventana()).toBeNull();

    await abrir();
    raiz().querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
    await asentar(fixture);
    expect(ventana()).toBeNull();

    await abrir();
    ventana()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    await asentar(fixture);
    expect(ventana()).toBeNull();
    http.expectNone({ method: 'PATCH', url: URL });
  });

  it('si el servidor lo rechaza, la ventana sigue abierta y lo dice', async () => {
    montar();
    await abrir();
    await guardar();

    http
      .expectOne({ method: 'PATCH', url: URL })
      .flush(
        { code: 'ERR_EQUIPMENT_001', message: 'Datos inválidos' },
        { status: 400, statusText: 'Bad Request' },
      );
    await asentar(fixture);

    expect(ventana()).not.toBeNull();
    expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
  });

  it('al volver a abrir, lo escrito y no guardado se descarta', async () => {
    montar();
    await abrir();
    await escribir('editar-placa', 'X-1');
    raiz().querySelector<HTMLButtonElement>('[data-cancelar]')!.click();
    await asentar(fixture);

    await abrir();

    expect(campo('editar-placa').value).toBe('INV-00318');
  });

  describe('corregir el modelo y la serie (2026-12-05)', () => {
    it('mientras llega la respuesta dice que está comprobando, y no deja guardar', async () => {
      montar();
      raiz().querySelector<HTMLButtonElement>('[data-editar-equipo]')!.click();
      await asentar(fixture);

      expect(texto(raiz().querySelector('[data-comprobando]'))).toContain('Comprobando');
      expect(raiz().querySelector<HTMLButtonElement>('[data-guardar]')!.disabled).toBe(true);
      http.expectOne(URL_USO).flush(BLOQUEADO);
      await asentar(fixture);
    });

    it('con reportes, foto o historia adicional lo bloquea, dice qué lo cita y no pide el catálogo', async () => {
      montar();
      await abrir();

      expect(raiz().querySelector('#editar-modelo')).toBeNull();
      expect([...raiz().querySelectorAll('[data-bloqueos] li')].map((li) => texto(li))).toEqual([
        '3 reportes de servicio',
        'la foto del equipo',
        '1 intervención de la historia adicional',
      ]);
      expect(texto(raiz().querySelector('[data-bloqueado]'))).toContain('da de baja este equipo');
      http.expectNone(`${API}/models`);
    });

    it('si no se pudo comprobar, no se corrige y lo dice', async () => {
      montar();
      raiz().querySelector<HTMLButtonElement>('[data-editar-equipo]')!.click();
      await asentar(fixture);
      http.expectOne(URL_USO).flush(null, { status: 500, statusText: 'Error' });
      await asentar(fixture);

      expect(raiz().querySelector('[data-sin-comprobar]')).not.toBeNull();
      expect(raiz().querySelector('#editar-modelo')).toBeNull();
    });

    it('limpio, abre con el tipo, la marca y el modelo que tiene, y su serie', async () => {
      montar();
      await abrir(LIMPIO);
      await responderCatalogo();

      expect(campo('editar-tipo').value).toBe('t1');
      expect(campo('editar-marca').value).toBe('b1');
      expect(campo('editar-modelo').value).toBe(MODELO);
      expect(campo('editar-serie').value).toBe('SN-2041-7788');
      expect(texto(raiz().querySelector('[data-provisional]'))).toBe('P:e1');
    });

    it('corrige primero la identidad y después los datos, y cierra', async () => {
      montar();
      await abrir(LIMPIO);
      await responderCatalogo();
      elegir('editar-modelo', 'mo2');
      await escribir('editar-serie', '  SN-BIEN ');
      await guardar();

      const identidad = http.expectOne({ method: 'PATCH', url: URL_IDENTIDAD });
      expect(identidad.request.body).toEqual({ idModelo: 'mo2', serie: 'SN-BIEN' });
      http.expectNone({ method: 'PATCH', url: URL });
      identidad.flush({ id: ID });
      await asentar(fixture);
      http.expectOne({ method: 'PATCH', url: URL }).flush({ id: ID });
      await asentar(fixture);

      expect(ventana()).toBeNull();
    });

    it('con serie provisional y corregible, la casilla nace vacía y la serie va solo en la identidad', async () => {
      montar({ ...HOJA, identificacion: { ...HOJA.identificacion, serie: 'P:7A3E91' } });
      await abrir(LIMPIO);
      await responderCatalogo();
      expect(campo('editar-serie').value).toBe('');

      await escribir('editar-serie', 'SN-BIEN');
      await guardar();
      const identidad = http.expectOne({ method: 'PATCH', url: URL_IDENTIDAD });
      expect(identidad.request.body.serie).toBe('SN-BIEN');
      identidad.flush({ id: ID });
      await asentar(fixture);
      const datos = http.expectOne({ method: 'PATCH', url: URL });
      expect(datos.request.body.serie).toBeUndefined();
      datos.flush({ id: ID });
      await asentar(fixture);
    });

    it('lo elegido no se pierde si el catálogo se vuelve a pedir', async () => {
      montar();
      await abrir(LIMPIO);
      await responderCatalogo();
      elegir('editar-modelo', 'mo2');
      await asentar(fixture);

      void TestBed.inject(QueryClient).invalidateQueries();
      await asentar(fixture);
      // Llega con un modelo más, que alguien registró mientras tanto.
      for (const [recurso, filas] of Object.entries(CATALOGO)) {
        const nuevas =
          recurso === 'models'
            ? [
                ...filas,
                {
                  id: 'mo9',
                  nombre: 'MX-900',
                  idEquipo: 'q1',
                  idFabricante: 'f1',
                  estadoActivo: true,
                },
              ]
            : filas;
        http.match(`${API}/${recurso}`).forEach((p) => p.flush(nuevas));
      }
      http.match(URL_USO).forEach((p) => p.flush(LIMPIO));
      await asentar(fixture);

      expect(campo('editar-modelo').value).toBe('mo2');
    });

    it('ofrece solo los tipos y las marcas vigentes, por nombre, y espera a tener los fabricantes', async () => {
      montar();
      await abrir(LIMPIO);
      const catalogo: Record<string, object[]> = {
        ...CATALOGO,
        'equipment-types': [
          { id: 't2', nombre: 'Tensiómetro', estadoActivo: true },
          { id: 't-viejo', nombre: 'Electrocardiógrafo', estadoActivo: false },
          ...CATALOGO['equipment-types'],
        ],
        brands: [
          ...CATALOGO['brands'],
          { id: 'b-vieja', nombre: 'Marca retirada', estadoActivo: false },
        ],
        equipments: [
          ...CATALOGO['equipments'],
          { id: 'q3', idTipoEquipo: 't1', idMarca: 'b-vieja', estadoActivo: true },
        ],
        models: [
          ...CATALOGO['models'],
          { id: 'mo7', nombre: 'Viejo', idEquipo: 'q3', idFabricante: 'f1', estadoActivo: true },
        ],
      };
      for (const [recurso, filas] of Object.entries(catalogo)) {
        if (recurso !== 'manufacturers') {
          http.expectOne(`${API}/${recurso}`).flush(filas);
        }
      }
      await asentar(fixture);
      // Sin los fabricantes todavía, el catálogo no está listo.
      expect(raiz().querySelector('#editar-tipo')).toBeNull();

      http.expectOne(`${API}/manufacturers`).flush(catalogo['manufacturers']);
      await asentar(fixture);

      const nombres = (id: string) =>
        [...raiz().querySelectorAll<HTMLOptionElement>(`#${id} option`)]
          .map((o) => o.textContent!.trim())
          .slice(1);
      expect(nombres('editar-tipo')).toEqual(['Monitor de signos vitales', 'Tensiómetro']);
      expect(nombres('editar-marca')).not.toContain('Marca retirada');
    });

    it('de un par de tipo y marca retirado no se ofrece ningún modelo', async () => {
      montar();
      await abrir(LIMPIO);
      const catalogo: Record<string, object[]> = {
        ...CATALOGO,
        equipments: CATALOGO['equipments'].map((e) =>
          (e as { id: string }).id === 'q1' ? { ...e, estadoActivo: false } : e,
        ),
      };
      for (const [recurso, filas] of Object.entries(catalogo)) {
        http.expectOne(`${API}/${recurso}`).flush(filas);
      }
      await asentar(fixture);

      expect(raiz().querySelectorAll('#editar-modelo option')).toHaveLength(1);
    });

    it('cambiar solo el modelo también corrige la identidad', async () => {
      montar();
      await abrir(LIMPIO);
      await responderCatalogo();
      elegir('editar-modelo', 'mo2');
      await guardar();

      const identidad = http.expectOne({ method: 'PATCH', url: URL_IDENTIDAD });
      expect(identidad.request.body.idModelo).toBe('mo2');
      identidad.flush({ id: ID });
      await asentar(fixture);
      http.expectOne({ method: 'PATCH', url: URL }).flush({ id: ID });
      await asentar(fixture);
    });

    it('un modelo que el catálogo ya no tiene no se da por elegido', async () => {
      montar();
      await abrir({ ...LIMPIO, idModelo: 'mo-desconocido' });
      await responderCatalogo();
      await guardar();

      expect(raiz().querySelector('[data-falta-modelo]')).not.toBeNull();
      http.expectNone({ method: 'PATCH', url: URL });
    });

    it('la provisional que quedaría lleva «P:» y los seis primeros del identificador', async () => {
      const UUID = '7a3e91c2-0000-4000-8000-000000000000';
      montar();
      fixture.componentRef.setInput('id', UUID);
      await asentar(fixture);
      raiz().querySelector<HTMLButtonElement>('[data-editar-equipo]')!.click();
      await asentar(fixture);
      http.expectOne(`${API}/client-equipments/${UUID}/usage`).flush(LIMPIO);
      await asentar(fixture);
      await responderCatalogo();

      expect(texto(raiz().querySelector('[data-provisional]'))).toBe('P:7a3e91');
    });

    it('una serie vacía viaja sin serie: el servidor le pone la provisional', async () => {
      montar();
      await abrir(LIMPIO);
      await responderCatalogo();
      await escribir('editar-serie', '');
      await guardar();

      const identidad = http.expectOne({ method: 'PATCH', url: URL_IDENTIDAD });
      expect(identidad.request.body).toEqual({ idModelo: MODELO });
      identidad.flush({ id: ID });
      await asentar(fixture);
      http.expectOne({ method: 'PATCH', url: URL }).flush({ id: ID });
      await asentar(fixture);
    });

    it('sin cambiar el modelo ni la serie, solo se guardan los datos', async () => {
      montar();
      await abrir(LIMPIO);
      await responderCatalogo();
      await escribir('editar-placa', 'INV-1');
      await guardar();

      http.expectNone({ method: 'PATCH', url: URL_IDENTIDAD });
      http.expectOne({ method: 'PATCH', url: URL }).flush({ id: ID });
      await asentar(fixture);
    });

    it('cambiar de marca deja el modelo por elegir, y sin modelo no se guarda', async () => {
      montar();
      await abrir(LIMPIO);
      await responderCatalogo();
      elegir('editar-marca', 'b2');
      await asentar(fixture);

      expect(campo('editar-modelo').value).toBe('');
      await guardar();
      expect(raiz().querySelector('[data-falta-modelo]')).not.toBeNull();
      http.expectNone({ method: 'PATCH', url: URL_IDENTIDAD });
      http.expectNone({ method: 'PATCH', url: URL });
    });

    it('cambiar de tipo deja por elegir también la marca, aunque se vuelva al mismo tipo', async () => {
      montar();
      await abrir(LIMPIO);
      await responderCatalogo();
      expect(campo('editar-marca').value).not.toBe('');

      elegir('editar-tipo', '');
      await asentar(fixture);
      elegir('editar-tipo', 't1');
      await asentar(fixture);

      expect(campo('editar-marca').value).toBe('');
      expect(campo('editar-modelo').value).toBe('');
    });

    it('si el servidor rechaza la identidad, no guarda los datos y la ventana sigue abierta', async () => {
      montar();
      await abrir(LIMPIO);
      await responderCatalogo();
      await escribir('editar-serie', 'SN-DE-OTRO');
      await guardar();

      http
        .expectOne({ method: 'PATCH', url: URL_IDENTIDAD })
        .flush(
          { code: 'ERR_EQUIPMENT_025', message: 'Serie repetida' },
          { status: 409, statusText: 'Conflict' },
        );
      await asentar(fixture);

      http.expectNone({ method: 'PATCH', url: URL });
      expect(ventana()).not.toBeNull();
      expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
    });
  });
});

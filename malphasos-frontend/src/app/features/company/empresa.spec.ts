import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { proveerApiSimulado } from '../../../testing/entorno';
import { proveerSesionFalsa } from '../../../testing/keycloak-falso';
import { botonDe, esperarPieDeTinta } from '../../../testing/pie-de-ventana';
import { asentar, atenderRefresco, elegirEnBuscador, responderA } from '../../../testing/pantalla';
import { Empresa, membreteDeLaHojaDeVida, telefonosDe } from './empresa';

const URL = 'http://localhost:8081/v1/api/company';
const URL_CIUDADES = 'http://localhost:8081/v1/api/cities';
const BOGOTA = 'c0000000-0000-0000-0000-000000000001';
const LIMA = 'c0000000-0000-0000-0000-000000000002';

/** El catálogo de ciudades, del que sale la de la empresa desde V44. */
const CIUDADES = [
  { id: BOGOTA, nombre: 'Bogotá', idPais: 'co', estadoActivo: true },
  { id: LIMA, nombre: 'Lima', idPais: 'pe', estadoActivo: true },
];

/** Una empresa inventada: MalphasOS no lleva datos de ninguna empresa real, tampoco en sus pruebas. */
const EMPRESA = {
  id: 'e1',
  nombre: 'Servicios Biomédicos de Ejemplo S.A.S.',
  nit: '900.000.000-0',
  telefonos: ['601 000 0000', '601 000 0001'],
  garantia: 'La garantía cubre cinco días.',
  aclaracionCalibracion: 'Resultados válidos para las condiciones del día de la calibración.',
  codigoInforme: 'FT-002',
};

/** La empresa que presta el servicio (2026-10-17): sus datos y su logo, editables por un administrador. */
describe('Empresa', () => {
  let fixture: ComponentFixture<Empresa>;
  let http: HttpTestingController;

  function montar(autoridades: readonly string[] = ['company.read', 'company.write']): void {
    TestBed.configureTestingModule({
      providers: [...proveerApiSimulado(), ...proveerSesionFalsa({ autoridades })],
    });
    fixture = TestBed.createComponent(Empresa);
    http = TestBed.inject(HttpTestingController);
  }

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const campo = (id: string) => raiz().querySelector<HTMLInputElement>(`#empresa-${id}`)!;
  const escribir = (id: string, valor: string) => {
    campo(id).value = valor;
    campo(id).dispatchEvent(new Event('input'));
  };
  const boton = (texto: string) =>
    [...raiz().querySelectorAll('button')].find((b) => b.textContent?.trim() === texto) as
      HTMLButtonElement | undefined;

  async function abrir(empresa: object | null = EMPRESA): Promise<void> {
    fixture.detectChanges();
    if (empresa) {
      await responderA(fixture, http, URL, empresa);
    } else {
      await responderA(
        fixture,
        http,
        URL,
        { code: 'ERR_COMPANY_001', message: 'The service company has not been configured' },
        { status: 404, statusText: 'Not Found' },
      );
    }
    await responderA(fixture, http, URL_CIUDADES, CIUDADES);
  }

  it('llena el formulario con lo guardado, los teléfonos separados por comas', async () => {
    montar();
    await abrir();

    expect(campo('nombre').value).toBe('Servicios Biomédicos de Ejemplo S.A.S.');
    expect(campo('telefonos').value).toBe('601 000 0000, 601 000 0001');
    expect(raiz().querySelector<HTMLTextAreaElement>('#empresa-garantia')!.value).toBe(
      'La garantía cubre cinco días.',
    );
    expect(raiz().querySelector<HTMLTextAreaElement>('#empresa-aclaracionCalibracion')!.value).toBe(
      'Resultados válidos para las condiciones del día de la calibración.',
    );
    // Cada aclaración es de su informe: la del técnico no se llena con la de la calibración.
    expect(raiz().querySelector<HTMLTextAreaElement>('#empresa-aclaracion')!.value).toBe('');
  });

  it('la ciudad sale del catálogo: se ve por su nombre y se guarda por su identificador (V44)', async () => {
    montar();
    await abrir({ ...EMPRESA, idCiudad: BOGOTA });

    expect(campo('ciudad').value).toBe('Bogotá');

    await elegirEnBuscador(fixture, 'empresa-ciudad', 'Lima');
    boton('Guardar cambios')!.click();
    await asentar(fixture);

    const guardado = http.expectOne({ method: 'PATCH', url: URL });
    expect(guardado.request.body.idCiudad).toBe(LIMA);
    guardado.flush({ ...EMPRESA, idCiudad: LIMA });
    await asentar(fixture);
    await atenderRefresco(fixture, http, URL, { ...EMPRESA, idCiudad: LIMA });
  });

  it('guardar manda todo recortado, los teléfonos como lista y lo vacío ausente', async () => {
    montar();
    await abrir();
    escribir('telefonos', ' 601 1 , , 601 2 ');
    const garantia = raiz().querySelector<HTMLTextAreaElement>('#empresa-garantia')!;
    garantia.value = '  Nueva política de garantía.  ';
    garantia.dispatchEvent(new Event('input'));
    await asentar(fixture);
    boton('Guardar cambios')!.click();
    await asentar(fixture);

    const guardado = http.expectOne({ method: 'PATCH', url: URL });
    expect(guardado.request.body).toEqual({
      nombre: 'Servicios Biomédicos de Ejemplo S.A.S.',
      nit: '900.000.000-0',
      telefonos: ['601 1', '601 2'],
      garantia: 'Nueva política de garantía.',
      aclaracionCalibracion: 'Resultados válidos para las condiciones del día de la calibración.',
      codigoInforme: 'FT-002',
    });
    guardado.flush({ ...EMPRESA, garantia: 'Nueva política de garantía.' });
    await asentar(fixture);
    // La recarga trae lo recién guardado, como en el servidor de verdad: con los datos viejos la caché
    // no cambiaría y el formulario no se rellenaría, y el aviso sobrevivía por eso y no por el código.
    await atenderRefresco(fixture, http, URL, { ...EMPRESA, garantia: 'Nueva política de garantía.' });

    expect(raiz().textContent).toContain('Datos guardados.');

    // Y lo que se escribe después ya no está guardado: el aviso se va.
    escribir('movil', '300 111 1111');
    await asentar(fixture);
    expect(raiz().textContent).not.toContain('Datos guardados.');
  });

  /** La aclaración del informe de calibración (V73), que va en lugar de la del proceso. */
  describe('la aclaración del informe de calibración', () => {
    const aclaracionCalibracion = () =>
      raiz().querySelector<HTMLTextAreaElement>('#empresa-aclaracionCalibracion')!;
    const escribirAclaracion = (valor: string) => {
      aclaracionCalibracion().value = valor;
      aclaracionCalibracion().dispatchEvent(new Event('input'));
    };

    it('dice bajo el campo en qué informe sale, sin asterisco, y la del proceso que es del técnico', async () => {
      montar();
      await abrir();

      const etiqueta = raiz().querySelector('label[for="empresa-aclaracionCalibracion"]')!;
      expect(etiqueta.textContent?.trim()).toBe('Aclaración del informe de calibración');
      expect(aclaracionCalibracion().getAttribute('aria-required')).toBeNull();
      expect(
        raiz().querySelector(`#${aclaracionCalibracion().getAttribute('aria-describedby')}`)
          ?.textContent,
      ).toContain('Solo la imprime el informe de calibración.');
      expect(raiz().querySelector('#empresa-aclaracion-ayuda')?.textContent).toContain(
        'Sale en el informe técnico de mantenimiento.',
      );
    });

    it('guardar la manda recortada', async () => {
      montar();
      await abrir();
      escribirAclaracion('  Calibración por comparación directa.  ');
      await asentar(fixture);
      boton('Guardar cambios')!.click();
      await asentar(fixture);

      const guardado = http.expectOne({ method: 'PATCH', url: URL });
      expect(guardado.request.body.aclaracionCalibracion).toBe(
        'Calibración por comparación directa.',
      );
      const guardada = {
        ...EMPRESA,
        aclaracionCalibracion: 'Calibración por comparación directa.',
      };
      guardado.flush(guardada);
      await asentar(fixture);
      await atenderRefresco(fixture, http, URL, guardada);
    });

    it('en blanco no viaja: la empresa se queda sin ella', async () => {
      montar();
      await abrir();
      escribirAclaracion('   ');
      await asentar(fixture);
      boton('Guardar cambios')!.click();
      await asentar(fixture);

      const guardado = http.expectOne({ method: 'PATCH', url: URL });
      // Lo que viaja es el JSON: una clave indefinida no se escribe.
      expect(JSON.parse(JSON.stringify(guardado.request.body))).not.toHaveProperty(
        'aclaracionCalibracion',
      );
      const sinElla = { ...EMPRESA, aclaracionCalibracion: undefined };
      guardado.flush(sinElla);
      await asentar(fixture);
      await atenderRefresco(fixture, http, URL, sinElla);
    });

    it('con 2000 caracteres con tilde llega entera al servidor: el límite cuenta caracteres', async () => {
      montar();
      await abrir();
      escribirAclaracion('é'.repeat(2000));
      await asentar(fixture);
      boton('Guardar cambios')!.click();
      await asentar(fixture);

      const guardado = http.expectOne({ method: 'PATCH', url: URL });
      expect(guardado.request.body.aclaracionCalibracion).toBe('é'.repeat(2000));
      const guardada = { ...EMPRESA, aclaracionCalibracion: 'é'.repeat(2000) };
      guardado.flush(guardada);
      await asentar(fixture);
      await atenderRefresco(fixture, http, URL, guardada);
    });

    it('con más de 2000 caracteres no llega al servidor', async () => {
      montar();
      await abrir();
      escribirAclaracion('x'.repeat(2001));
      await asentar(fixture);
      boton('Guardar cambios')!.click();
      await asentar(fixture);

      http.expectNone({ method: 'PATCH', url: URL });
    });
  });

  it('guardar deja vieja la hoja de vida en caché: imprime el membrete', async () => {
    montar();
    const cache = TestBed.inject(QueryClient);
    // El cliente de pruebas tiene gcTime 0: sin esto la consulta sembrada desaparece antes de guardar.
    cache.setQueryDefaults(['hoja-de-vida'], { gcTime: Infinity });
    cache.setQueryData(['hoja-de-vida', 'cualquier-equipo'], { empresa: EMPRESA });
    await abrir();
    boton('Guardar cambios')!.click();
    await asentar(fixture);

    http.expectOne({ method: 'PATCH', url: URL }).flush(EMPRESA);
    await asentar(fixture);
    await atenderRefresco(fixture, http, URL, EMPRESA);

    expect(cache.getQueryState(['hoja-de-vida', 'cualquier-equipo'])?.isInvalidated).toBe(true);
  });

  it('una recarga en segundo plano no borra lo que se está escribiendo', async () => {
    montar();
    await abrir();
    escribir('nit', '901.111.111-1');
    await asentar(fixture);

    void TestBed.inject(QueryClient).invalidateQueries({ queryKey: ['empresa'] });
    await asentar(fixture);
    await atenderRefresco(fixture, http, URL, {
      ...EMPRESA,
      nombre: 'Otro nombre desde otra pestaña',
    });

    expect(campo('nit').value).toBe('901.111.111-1');
    expect(campo('nombre').value).toBe('Servicios Biomédicos de Ejemplo S.A.S.');
  });

  it('sin nombre no llega al servidor y lo dice', async () => {
    montar();
    await abrir();
    escribir('nombre', '  ');
    await asentar(fixture);
    boton('Guardar cambios')!.click();
    await asentar(fixture);

    http.expectNone({ method: 'PATCH', url: URL });
    expect(raiz().textContent).toContain('El nombre es obligatorio.');
  });

  it('más de cinco teléfonos no llegan al servidor', async () => {
    montar();
    await abrir();
    escribir('telefonos', '1, 2, 3, 4, 5, 6');
    await asentar(fixture);
    boton('Guardar cambios')!.click();
    await asentar(fixture);

    http.expectNone({ method: 'PATCH', url: URL });
    expect(raiz().textContent).toContain('Caben hasta cinco teléfonos fijos.');
  });

  it('sin configurar lo dice, no como un error, y el logo espera a que se guarden los datos', async () => {
    montar();
    await abrir(null);

    expect(raiz().querySelector('[data-sin-configurar]')).not.toBeNull();
    expect(raiz().querySelector('[role="alert"]')).toBeNull();
    expect(campo('nombre').value).toBe('');
    expect(raiz().querySelector('#empresa-archivo')).toBeNull();
    expect(raiz().textContent).toContain('Guarde primero los datos de la empresa.');
  });

  it('el logo se ve, se sube como archivo y se quita', async () => {
    montar();
    await abrir({ ...EMPRESA, logo: 'data:image/png;base64,iVBORw0KGgo=' });

    expect(raiz().querySelector<HTMLImageElement>('[data-logo]')!.src).toContain('data:image/png');

    const archivo = new File([new Uint8Array([0x89, 0x50, 0x4e, 0x47])], 'logo.png', {
      type: 'image/png',
    });
    const entrada = raiz().querySelector<HTMLInputElement>('#empresa-archivo')!;
    Object.defineProperty(entrada, 'files', { value: [archivo] });
    entrada.dispatchEvent(new Event('change'));
    await asentar(fixture);

    const subida = http.expectOne({ method: 'PATCH', url: `${URL}/logo` });
    expect((subida.request.body as FormData).get('archivo')).toBe(archivo);
    subida.flush(EMPRESA);
    await asentar(fixture);
    await atenderRefresco(fixture, http, URL, {
      ...EMPRESA,
      logo: 'data:image/png;base64,iVBORw0KGgo=',
    });

    boton('Quitar logo')!.click();
    await asentar(fixture);
    http
      .expectOne({ method: 'DELETE', url: `${URL}/logo` })
      .flush(null, { status: 204, statusText: 'No Content' });
    await asentar(fixture);
    await atenderRefresco(fixture, http, URL, EMPRESA);

    expect(raiz().querySelector('[data-logo]')).toBeNull();
    expect(raiz().querySelector('[data-sin-logo]')).not.toBeNull();
    // El botón pulsado ya no está: el foco queda en el que sube otro, y no en el principio de la página.
    expect(document.activeElement).toBe(raiz().querySelector('#empresa-archivo'));
    expect(raiz().querySelector('label:has(#empresa-archivo)')?.textContent?.trim()).toBe(
      'Subir logo',
    );
  });

  it('un logo rechazado se explica con el catálogo', async () => {
    montar();
    await abrir();
    const entrada = raiz().querySelector<HTMLInputElement>('#empresa-archivo')!;
    Object.defineProperty(entrada, 'files', { value: [new File(['GIF89a'], 'logo.gif')] });
    entrada.dispatchEvent(new Event('change'));
    await asentar(fixture);

    http
      .expectOne({ method: 'PATCH', url: `${URL}/logo` })
      .flush(
        { code: 'ERR_COMPANY_002', message: 'Invalid service company data' },
        { status: 400, statusText: 'Bad Request' },
      );
    await asentar(fixture);

    expect(raiz().querySelector('[role="alert"]')?.textContent).toContain('PNG, JPG o SVG');
  });

  it('sin company.write se ve y no se toca', async () => {
    montar(['company.read']);
    await abrir();

    expect(campo('nombre').disabled).toBe(true);
    expect(boton('Guardar cambios')).toBeUndefined();
    expect(raiz().querySelector('#empresa-archivo')).toBeNull();
  });

  /**
   * La forma nueva (2026-12-18, cambio 6 de la revisión antes de producción, maquetas «Empresa» y
   * «Empresa-Movil»): cuatro bloques numerados y «Guardar cambios» en tinta. Solo cambia cómo se ve.
   */
  describe('en cuatro bloques, con «Guardar cambios» en tinta', () => {
    const titulos = () =>
      [...raiz().querySelectorAll('h2')].map((h) => h.textContent?.replace(/\s+/g, ' ').trim());

    it('lleva la cabecera de Administración y los cuatro bloques en su orden, cada uno con su número', async () => {
      montar();
      await abrir();

      expect(raiz().querySelector('h1')?.textContent?.trim()).toBe('Empresa');
      expect(raiz().textContent).toContain('Administración');
      expect(titulos()).toEqual([
        '1 Identificación',
        '2 Contacto',
        '3 Lo que imprimen los documentos',
        '4 Códigos de formato',
        'Así sale en los documentos',
      ]);
      // El logo va en el primer bloque, junto al nombre, y no aparte al final.
      const identificacion = raiz().querySelector('#empresa-identificacion')!.closest('section')!;
      expect(identificacion.querySelector('#empresa-archivo')).not.toBeNull();
      expect(identificacion.querySelector('#empresa-nombre')).not.toBeNull();
    });

    it('«Guardar cambios» es el único rojo, con el disquete, en un pie de tinta que en un teléfono queda fijo abajo', async () => {
      montar();
      await abrir();

      const pie = esperarPieDeTinta(raiz(), {
        principal: 'Guardar cambios',
        claros: [],
        disquete: true,
        iconos: { 'Guardar cambios': 'disquete' },
      });
      // Con el panel al lado es el pie del panel; si el panel no cabe —por el ancho del contenido, no
      // de la pantalla—, se fija al fondo: de borde a borde en un teléfono y desde el menú lateral en
      // adelante.
      expect(pie.closest('aside')).not.toBeNull();
      expect(raiz().querySelector('section')!.classList).toContain('@container');
      for (const clase of [
        '@max-[58rem]:fixed',
        '@max-[58rem]:bottom-0',
        'right-0',
        'max-md:left-0',
        'md:left-[15.5rem]',
        '@min-[58rem]:flex-col',
        '@min-[58rem]:p-0',
      ]) {
        expect(pie.classList).toContain(clase);
      }
      // Ningún cambio de forma del pie depende ya del ancho de la pantalla.
      expect(
        [...pie.classList].filter((c) => /^(max-)?md:(fixed|bottom|flex-col|p-|mt-)/.test(c)),
      ).toEqual([]);
      expect(botonDe(pie, 'Guardar cambios').classList).toContain('@min-[58rem]:w-full');
      const panel = pie.closest('aside')!;
      expect(panel.classList).toContain('@min-[58rem]:sticky');
      expect(panel.classList).not.toContain('md:sticky');
      // R25: un solo botón rojo en toda la pantalla.
      expect(raiz().querySelectorAll('.boton-fuerte, .boton-primario')).toHaveLength(1);
    });

    it('mientras el pie es fijo, la página deja debajo su alto medido, también con el aviso de un fallo', async () => {
      const html = document.documentElement;
      try {
        montar();
        await abrir();
        const pie = raiz().querySelector<HTMLElement>('[data-guardar]')!;
        const contenido = raiz().querySelector<HTMLElement>('section')!;
        let alto = 72;
        pie.getBoundingClientRect = () => ({ height: alto }) as DOMRect;

        // jsdom no carga las hojas de estilo: lo fijo lo dice el estilo puesto a mano. Pasa al cambiar
        // el ancho de la ventana, que es cuando el panel deja de caber al lado.
        pie.style.position = 'fixed';
        window.dispatchEvent(new Event('resize'));
        expect(html.style.scrollPaddingBottom).toBe('80px');
        expect(contenido.style.paddingBottom).toBe('80px');

        // Con el aviso de un fallo el pie crece: se vuelve a medir tras cada pintada.
        alto = 162;
        escribir('movil', '300 000 0000');
        await asentar(fixture);
        expect(html.style.scrollPaddingBottom).toBe('170px');
        expect(contenido.style.paddingBottom).toBe('170px');

        // Cuando el pie deja de ser fijo —el panel cabe al lado—, no se deja nada.
        pie.style.position = '';
        window.dispatchEvent(new Event('resize'));
        expect(html.style.scrollPaddingBottom).toBe('');
        expect(contenido.style.paddingBottom).toBe('');

        // Y al salir de la pantalla no queda nada puesto en la página.
        alto = 72;
        pie.style.position = 'fixed';
        window.dispatchEvent(new Event('resize'));
        expect(html.style.scrollPaddingBottom).toBe('80px');
        fixture.destroy();
        expect(html.style.scrollPaddingBottom).toBe('');
      } finally {
        html.style.scrollPaddingBottom = '';
      }
    });

    it('con el pie fijo, lo que recibe el foco se trae a la vista entero, y sin él no se toca', async () => {
      const html = document.documentElement;
      try {
        montar();
        await abrir();
        const pie = raiz().querySelector<HTMLElement>('[data-guardar]')!;
        pie.getBoundingClientRect = () => ({ height: 72 }) as DOMRect;
        const area = raiz().querySelector<HTMLTextAreaElement>('#empresa-aclaracionCalibracion')!;
        const llamadas: unknown[] = [];
        area.scrollIntoView = (opciones?: boolean | ScrollIntoViewOptions) => {
          llamadas.push(opciones);
        };

        // Sin pie fijo —el panel cabe al lado— no se mueve nada.
        area.focus();
        expect(llamadas).toEqual([]);
        area.blur();

        pie.style.position = 'fixed';
        window.dispatchEvent(new Event('resize'));
        area.focus();
        expect(llamadas).toEqual([{ block: 'nearest' }]);
      } finally {
        html.style.scrollPaddingBottom = '';
      }
    });

    it('con el pie fijo no tapa: las sugerencias de la ciudad van encima y respeta la zona segura', async () => {
      montar();
      await abrir();

      // jsdom no calcula capas ni medidas: se fijan las clases, y el resultado se mira en el navegador.
      const ciudad = raiz().querySelector('[data-ciudad]')!;
      expect(ciudad.contains(campo('ciudad'))).toBe(true);
      for (const clase of ['@max-[58rem]:relative', '@max-[58rem]:z-[15]']) {
        expect(ciudad.classList).toContain(clase);
      }
      expect(raiz().querySelector('[data-guardar]')!.classList).toContain(
        '@max-[58rem]:pb-[calc(0.875rem+env(safe-area-inset-bottom))]',
      );
    });

    it('el pie dice si hay cambios sin guardar, y deja de decirlo al guardarlos', async () => {
      montar();
      await abrir();
      const estado = () => raiz().querySelector('[data-guardar] [role="status"]')!;

      expect(estado().textContent?.trim()).toBe('');

      escribir('movil', '300 000 0000');
      await asentar(fixture);
      expect(estado().textContent?.trim()).toBe('Hay cambios sin guardar');

      boton('Guardar cambios')!.click();
      await asentar(fixture);
      const guardada = { ...EMPRESA, movil: '300 000 0000' };
      http.expectOne({ method: 'PATCH', url: URL }).flush(guardada);
      await asentar(fixture);
      await atenderRefresco(fixture, http, URL, guardada);

      expect(estado().textContent?.trim()).toBe('Datos guardados.');
    });

    it('cada texto largo cuenta sus caracteres mientras se escribe', async () => {
      montar();
      await abrir();
      const cuenta = (campo: string) =>
        raiz().querySelector(`[data-cuenta="${campo}"]`)?.textContent?.trim();

      expect(cuenta('garantia')).toBe('29 de 2000');
      expect(cuenta('aclaracion')).toBe('0 de 2000');

      const aclaracion = raiz().querySelector<HTMLTextAreaElement>('#empresa-aclaracion')!;
      aclaracion.value = 'Doce letras';
      aclaracion.dispatchEvent(new Event('input'));
      await asentar(fixture);

      expect(cuenta('aclaracion')).toBe('11 de 2000');
    });

    it('el logo se cambia con el lápiz y se quita con la X; sin logo se sube con el más', async () => {
      montar();
      await abrir({ ...EMPRESA, logo: 'data:image/png;base64,iVBORw0KGgo=' });

      const cambiar = raiz().querySelector<HTMLLabelElement>('label:has(#empresa-archivo)')!;
      expect(cambiar.textContent?.trim()).toBe('Cambiar logo');
      expect(cambiar.classList).toContain('boton-suave');
      expect(cambiar.firstElementChild?.getAttribute('data-icono')).toBe('lapiz');
      const quitar = botonDe(raiz(), 'Quitar logo');
      expect(quitar.classList).toContain('boton-plano');
      expect(quitar.firstElementChild?.getAttribute('data-icono')).toBe('x');
    });

    it('sin logo, el botón es «Subir logo», con la flecha de subir', async () => {
      montar();
      await abrir();

      const subir = raiz().querySelector<HTMLLabelElement>('label:has(#empresa-archivo)')!;
      expect(subir.textContent?.trim()).toBe('Subir logo');
      expect(subir.firstElementChild?.getAttribute('data-icono')).toBe('subir');
      expect(() => botonDe(raiz(), 'Quitar logo')).toThrow();
    });

    it('un fallo del servidor al guardar se avisa en el panel, junto al botón y fuera de la línea de estado', async () => {
      montar();
      await abrir();
      escribir('movil', '300 000 0000');
      await asentar(fixture);
      boton('Guardar cambios')!.click();
      await asentar(fixture);
      http
        .expectOne({ method: 'PATCH', url: URL })
        .flush(null, { status: 500, statusText: 'Internal Server Error' });
      await asentar(fixture);

      const avisos = raiz().querySelectorAll('[role="alert"]');
      expect(avisos).toHaveLength(1);
      const aviso = avisos[0];
      expect(aviso.closest('[data-guardar]')).not.toBeNull();
      expect(aviso.closest('[role="status"]')).toBeNull();
      expect(aviso.querySelector('[role="status"]')).toBeNull();
      expect(aviso.textContent?.trim()).not.toBe('');
    });

    it('guardar con el nombre en blanco lo dice junto al botón y lleva el foco al nombre', async () => {
      montar();
      await abrir();
      escribir('nombre', '  ');
      await asentar(fixture);
      boton('Guardar cambios')!.click();
      await asentar(fixture);

      http.expectNone({ method: 'PATCH', url: URL });
      expect(raiz().querySelector('[data-guardar] [role="status"]')?.textContent?.trim()).toBe(
        'No se guardó: revise los campos marcados.',
      );
      expect(document.activeElement).toBe(campo('nombre'));

      // Lo que se escribe después ya no es ese intento: la línea deja de decirlo.
      escribir('nombre', 'Empresa de Ejemplo');
      await asentar(fixture);
      expect(raiz().querySelector('[data-guardar] [role="status"]')?.textContent?.trim()).toBe(
        'Hay cambios sin guardar',
      );
    });

    it('con demasiados teléfonos el foco va a los teléfonos', async () => {
      montar();
      await abrir();
      escribir('telefonos', '1, 2, 3, 4, 5, 6');
      await asentar(fixture);
      boton('Guardar cambios')!.click();
      await asentar(fixture);

      http.expectNone({ method: 'PATCH', url: URL });
      expect(document.activeElement).toBe(campo('telefonos'));
    });

    it('si no se pudo cargar lo guardado, no deja guardar el formulario vacío encima', async () => {
      montar();
      fixture.detectChanges();
      await responderA(
        fixture,
        http,
        URL,
        { code: 'ERR' },
        { status: 500, statusText: 'Internal Server Error' },
      );
      await responderA(fixture, http, URL_CIUDADES, CIUDADES);
      escribir('nombre', 'Solo el nombre');
      await asentar(fixture);

      expect(boton('Guardar cambios')!.disabled).toBe(true);
      expect(raiz().querySelector('[data-guardar] [role="status"]')?.textContent?.trim()).toBe(
        'No se puede guardar: no se cargaron los datos de la empresa.',
      );
      boton('Guardar cambios')!.click();
      await asentar(fixture);
      http.expectNone({ method: 'PATCH', url: URL });
    });

    it('sin company.write no hay pie para guardar', async () => {
      montar(['company.read']);
      await abrir();

      expect(raiz().querySelector('[data-guardar]')).toBeNull();
      await asentar(fixture);
      expect(raiz().querySelector('section')!.style.paddingBottom).toBe('');
      expect(document.documentElement.style.scrollPaddingBottom).toBe('');
    });
  });

  /**
   * La vista del membrete, igual al papel (2026-12-18, decisión del usuario): lo que imprime la hoja de vida,
   * compuesto como en el servidor, con lo escrito en este momento.
   */
  describe('la vista del membrete', () => {
    const membrete = () => raiz().querySelector<HTMLElement>('[data-membrete]')!;
    const linea = (cual: string) =>
      membrete().querySelector(`[data-membrete-linea="${cual}"]`)?.textContent?.trim();
    const nombreDeLaBanda = () =>
      membrete().querySelector('[data-membrete-nombre]')?.textContent?.trim();

    it('sale con lo guardado como en la hoja de vida: dirección y ciudad con coma, y sin el NIT', async () => {
      montar();
      await abrir({
        ...EMPRESA,
        direccion: 'Calle 00 N.º 00-00',
        idCiudad: BOGOTA,
        movil: '300 000 0000',
        correo: 'servicio@ejemplo.test',
      });

      expect(nombreDeLaBanda()).toBe('Servicios Biomédicos de Ejemplo S.A.S.');
      expect(linea('nombre')).toBe('Servicios Biomédicos de Ejemplo S.A.S.');
      expect(linea('direccion')).toBe('Calle 00 N.º 00-00, Bogotá');
      expect(linea('telefonos')).toBe('601 000 0000 · 601 000 0001 · Móvil 300 000 0000');
      expect(linea('correo')).toBe('servicio@ejemplo.test');
      expect(membrete().textContent).not.toContain('900.000.000-0');
      expect(raiz().querySelector('[data-membrete-nota]')?.textContent).toContain(
        'el NIT no se imprime en ningún documento',
      );
    });

    it('cambia mientras se escribe, antes de guardar y sin llamar al servidor', async () => {
      montar();
      await abrir();
      escribir('nombre', 'Otra Empresa de Ejemplo Ltda.');
      escribir('direccion', '  Calle 00 N.º 00-00  ');
      escribir('telefonos', '601 111 1111');
      escribir('correo', 'servicio@ejemplo.test');
      await asentar(fixture);

      expect(nombreDeLaBanda()).toBe('Otra Empresa de Ejemplo Ltda.');
      expect(linea('direccion')).toBe('Calle 00 N.º 00-00');
      expect(linea('telefonos')).toBe('601 111 1111');
      expect(linea('correo')).toBe('servicio@ejemplo.test');
      http.expectNone({ method: 'PATCH', url: URL });
    });

    it('todo lo de la vista parte aunque sea una palabra sin espacios, también en la cabecera', async () => {
      montar();
      await abrir({
        ...EMPRESA,
        direccion: 'Calle'.repeat(40),
        correo: `${'servicio'.repeat(7)}@ejemplo.test`,
      });

      // jsdom no mide: se fija que cada elemento pueda partir en cualquier punto y encogerse en su fila.
      const lineas = [...membrete().querySelectorAll<HTMLElement>('[data-membrete-linea]')];
      expect(lineas.map((l) => l.getAttribute('data-membrete-linea'))).toEqual([
        'nombre',
        'direccion',
        'telefonos',
        'correo',
      ]);
      for (const linea of lineas) {
        expect(linea.classList).toContain('wrap-anywhere');
        expect(linea.classList).toContain('min-w-0');
        expect(linea.classList).toContain('max-w-full');
      }
      expect(membrete().querySelector('[data-membrete-cierre]')!.classList).toContain('min-w-0');
      expect(membrete().querySelector('[data-membrete-nombre]')!.classList).toContain(
        'wrap-anywhere',
      );
      expect(membrete().querySelector('.break-words')).toBeNull();
    });

    it('lleva el logo guardado, como adorno', async () => {
      montar();
      await abrir({ ...EMPRESA, logo: 'data:image/png;base64,iVBORw0KGgo=' });

      expect(membrete().querySelector('img')?.getAttribute('src')).toBe(
        'data:image/png;base64,iVBORw0KGgo=',
      );
      // Decorativo: el logo ya tiene su nombre en el bloque 1.
      expect(membrete().querySelector('img')?.getAttribute('alt')).toBe('');
    });

    it('sin logo ni datos dice que falta el nombre y no pinta líneas vacías', async () => {
      montar();
      await abrir(null);

      expect(membrete().querySelector('img')).toBeNull();
      expect(nombreDeLaBanda()).toBe('Sin nombre todavía');
      expect(membrete().querySelector('[data-membrete-linea]')).toBeNull();
    });
  });

  /** Casos que QA añadió al rediseño (2026-12-18): bordes de la vista del membrete y del pie de guardar. */
  describe('bordes del membrete y del pie', () => {
    const linea = (cual: string) =>
      raiz().querySelector(`[data-membrete] [data-membrete-linea="${cual}"]`)?.textContent?.trim();
    const nombreDeLaBanda = () =>
      raiz().querySelector('[data-membrete] [data-membrete-nombre]')?.textContent?.trim();
    const estado = () =>
      raiz().querySelector('[data-guardar] [role="status"]')!.textContent?.trim();

    /**
     * Gemela de {@code MembreteGemeloTest} del servidor: los mismos casos con las mismas salidas, escritas a
     * mano desde {@code LifeSheetPrintComposer.membrete}. Aquí entran por la pantalla, como los escribe
     * alguien, con sus espacios; allí, por {@code CompanyDetails}, que es lo que se guarda.
     */
    const DOS_FIJOS = '601 000 0001, 601 000 0002';
    for (const [caso, direccion, ciudad, telefonos, movil, correo, impresa] of [
      [
        'todo lleno',
        'Calle 00 N.º 00-00',
        'Bogotá',
        DOS_FIJOS,
        '300 000 0000',
        'servicio@ejemplo.test',
        [
          'Calle 00 N.º 00-00, Bogotá',
          '601 000 0001 · 601 000 0002 · Móvil 300 000 0000',
          'servicio@ejemplo.test',
        ],
      ],
      [
        'sin móvil',
        'Calle 00 N.º 00-00',
        'Bogotá',
        DOS_FIJOS,
        '',
        'servicio@ejemplo.test',
        ['Calle 00 N.º 00-00, Bogotá', '601 000 0001 · 601 000 0002', 'servicio@ejemplo.test'],
      ],
      [
        'sin fijos',
        'Calle 00 N.º 00-00',
        'Bogotá',
        '',
        '300 000 0000',
        'servicio@ejemplo.test',
        ['Calle 00 N.º 00-00, Bogotá', 'Móvil 300 000 0000', 'servicio@ejemplo.test'],
      ],
      [
        'sin ciudad',
        'Calle 00 N.º 00-00',
        null,
        DOS_FIJOS,
        '300 000 0000',
        '',
        ['Calle 00 N.º 00-00', '601 000 0001 · 601 000 0002 · Móvil 300 000 0000', undefined],
      ],
      [
        'sin dirección',
        '',
        'Bogotá',
        DOS_FIJOS,
        '',
        '',
        ['Bogotá', '601 000 0001 · 601 000 0002', undefined],
      ],
      [
        'espacios en blanco',
        '   ',
        'Bogotá',
        '  ,  601 1 ',
        '   ',
        '   ',
        ['Bogotá', '601 1', undefined],
      ],
      [
        'cinco fijos',
        'Calle 1',
        'Bogotá',
        '1,2,3,4,5',
        '300',
        'a@b.test',
        ['Calle 1, Bogotá', '1 · 2 · 3 · 4 · 5 · Móvil 300', 'a@b.test'],
      ],
      ['nada', '', null, '', '', '', [undefined, undefined, undefined]],
    ] as const) {
      it(`igual que el servidor, ${caso}`, async () => {
        montar();
        await abrir({
          id: 'e1',
          nombre: 'Empresa de Ejemplo S.A.S.',
          nit: '900.000.000-0',
          idCiudad: LIMA,
        });
        escribir('nombre', '  Empresa de Ejemplo S.A.S.  ');
        escribir('direccion', direccion);
        escribir('telefonos', telefonos);
        escribir('movil', movil);
        escribir('correo', correo);
        if (ciudad) {
          await elegirEnBuscador(fixture, 'empresa-ciudad', ciudad);
        } else {
          const ciudadDelCampo = campo('ciudad');
          ciudadDelCampo.value = '';
          ciudadDelCampo.dispatchEvent(new Event('input'));
        }
        await asentar(fixture);

        expect(nombreDeLaBanda()).toBe('Empresa de Ejemplo S.A.S.');
        expect(linea('nombre')).toBe('Empresa de Ejemplo S.A.S.');
        expect([linea('direccion'), linea('telefonos'), linea('correo')]).toEqual(impresa);
        expect(raiz().querySelector('[data-membrete]')!.textContent).not.toContain('900.000.000-0');
        http.expectNone({ method: 'PATCH', url: URL });
      });
    }

    it('cambiar la ciudad en el buscador cambia el membrete sin guardar ni llamar al servidor', async () => {
      montar();
      await abrir({ ...EMPRESA, direccion: 'Calle 9', idCiudad: BOGOTA });
      expect(linea('direccion')).toBe('Calle 9, Bogotá');

      await elegirEnBuscador(fixture, 'empresa-ciudad', 'Lima');
      await asentar(fixture);

      expect(linea('direccion')).toBe('Calle 9, Lima');
      http.expectNone({ method: 'PATCH', url: URL });
      expect(estado()).toBe('Hay cambios sin guardar');
    });

    it('vaciar el nombre vuelve a «Sin nombre todavía», y un nombre larguísimo sale entero', async () => {
      montar();
      await abrir();
      escribir('nombre', '  ');
      await asentar(fixture);
      expect(nombreDeLaBanda()).toBe('Sin nombre todavía');
      expect(linea('nombre')).toBeUndefined();

      escribir('nombre', 'N'.repeat(160));
      await asentar(fixture);
      expect(nombreDeLaBanda()).toBe('N'.repeat(160));
      // Puede partirse donde sea: una palabra de 160 letras no se sale del panel.
      expect(raiz().querySelector('[data-membrete-nombre]')!.classList).toContain('wrap-anywhere');
    });

    it('mientras guarda, el botón se apaga, dice «Guardando…» y un segundo clic no manda otro PATCH', async () => {
      montar();
      await abrir();
      escribir('movil', '300 1');
      await asentar(fixture);
      boton('Guardar cambios')!.click();
      await asentar(fixture);

      const guardando = boton('Guardando…')!;
      expect(guardando.disabled).toBe(true);
      guardando.click();
      await asentar(fixture);
      const peticion = http.expectOne({ method: 'PATCH', url: URL });
      peticion.flush({ ...EMPRESA, movil: '300 1' });
      await asentar(fixture);
      await atenderRefresco(fixture, http, URL, { ...EMPRESA, movil: '300 1' });

      expect(boton('Guardar cambios')!.disabled).toBe(false);
    });

    it('un guardado rechazado deja lo escrito y sigue diciendo que hay cambios sin guardar', async () => {
      montar();
      await abrir();
      escribir('movil', '300 2');
      await asentar(fixture);
      boton('Guardar cambios')!.click();
      await asentar(fixture);
      http
        .expectOne({ method: 'PATCH', url: URL })
        .flush(
          { code: 'ERR_COMPANY_002', message: 'Invalid service company data' },
          { status: 400, statusText: 'Bad Request' },
        );
      await asentar(fixture);

      expect(campo('movil').value).toBe('300 2');
      expect(estado()).toBe('Hay cambios sin guardar');
      expect(raiz().querySelector('[role="alert"]')).not.toBeNull();
      // La línea de estado va junto al aviso, nunca dentro.
      expect(raiz().querySelector('[role="alert"] [role="status"]')).toBeNull();
    });

    it('tras «Datos guardados.», volver a escribir lo cambia por «Hay cambios sin guardar»', async () => {
      montar();
      await abrir();
      escribir('movil', '300 3');
      await asentar(fixture);
      boton('Guardar cambios')!.click();
      await asentar(fixture);
      http.expectOne({ method: 'PATCH', url: URL }).flush({ ...EMPRESA, movil: '300 3' });
      await asentar(fixture);
      await atenderRefresco(fixture, http, URL, { ...EMPRESA, movil: '300 3' });
      expect(estado()).toBe('Datos guardados.');

      escribir('movil', '300 4');
      await asentar(fixture);
      expect(estado()).toBe('Hay cambios sin guardar');
    });

    it('tras guardar, el membrete pinta lo que devolvió el servidor, no lo que se escribió', async () => {
      montar();
      await abrir();
      escribir('nombre', 'nombre escrito a mano');
      await asentar(fixture);
      expect(nombreDeLaBanda()).toBe('nombre escrito a mano');
      boton('Guardar cambios')!.click();
      await asentar(fixture);
      // El servidor puede devolver otra cosa (lo normalizado): el formulario se rellena sin emitir, y el
      // membrete tiene que enterarse igual.
      const guardada = { ...EMPRESA, nombre: 'Nombre Normalizado S.A.S.', direccion: 'Calle 7' };
      http.expectOne({ method: 'PATCH', url: URL }).flush(guardada);
      await asentar(fixture);
      await atenderRefresco(fixture, http, URL, guardada);

      expect(campo('nombre').value).toBe('Nombre Normalizado S.A.S.');
      expect(nombreDeLaBanda()).toBe('Nombre Normalizado S.A.S.');
      expect(linea('direccion')).toBe('Calle 7');
    });

    it('con dos campos mal, el foco va al primero en el orden del formulario', async () => {
      montar();
      await abrir();
      escribir('telefonos', '1, 2, 3, 4, 5, 6');
      escribir('nombre', '  ');
      await asentar(fixture);
      boton('Guardar cambios')!.click();
      await asentar(fixture);

      http.expectNone({ method: 'PATCH', url: URL });
      expect(document.activeElement).toBe(campo('nombre'));
    });

    it('sin lo guardado cargado, guardar no manda nada aunque se llame sin pasar por el botón apagado', async () => {
      montar();
      fixture.detectChanges();
      await responderA(
        fixture,
        http,
        URL,
        { code: 'ERR' },
        { status: 500, statusText: 'Internal Server Error' },
      );
      await responderA(fixture, http, URL_CIUDADES, CIUDADES);
      escribir('nombre', 'Solo el nombre');
      await asentar(fixture);

      // El botón apagado ya lo impide; esto prueba la segunda defensa, la de guardar(): sin ella saldría un
      // PATCH con el nombre y todo lo demás vacío, que borraría lo que la empresa tenía guardado.
      (fixture.componentInstance as unknown as { guardar(): void }).guardar();
      await asentar(fixture);

      http.expectNone({ method: 'PATCH', url: URL });
    });

    it('sin company.write no hay pie ni aviso de cambios, y el membrete pinta lo guardado', async () => {
      montar(['company.read']);
      await abrir({ ...EMPRESA, direccion: 'Calle 9', idCiudad: BOGOTA });

      expect(raiz().querySelector('[data-guardar]')).toBeNull();
      expect(linea('direccion')).toBe('Calle 9, Bogotá');
    });
  });

  it('los teléfonos se separan por comas, sin los vacíos', () => {
    expect(telefonosDe(' 1 ,, 2 ,  ')).toEqual(['1', '2']);
    expect(telefonosDe('')).toEqual([]);
  });
});

/**
 * La gemela de LifeSheetPrintComposer.membrete (2026-12-18): los mismos casos, para que la vista del
 * membrete diga lo que la hoja de vida imprime.
 */
describe('El membrete de la hoja de vida', () => {
  const TODO = {
    nombre: 'Empresa de Ejemplo S.A.S.',
    logo: 'data:image/png;base64,AAAA',
    direccion: 'Calle 00 N.º 00-00',
    ciudad: 'Bogotá',
    telefonos: ['601 000 0001', '601 000 0002'],
    movil: '300 000 0000',
    correo: 'servicio@ejemplo.test',
  };

  it('todo lleno: dirección y ciudad con coma, los fijos y el móvil con « · », el correo aparte', () => {
    expect(membreteDeLaHojaDeVida(TODO)).toEqual({
      nombre: 'Empresa de Ejemplo S.A.S.',
      logo: 'data:image/png;base64,AAAA',
      direccion: 'Calle 00 N.º 00-00, Bogotá',
      telefonos: '601 000 0001 · 601 000 0002 · Móvil 300 000 0000',
      correo: 'servicio@ejemplo.test',
    });
  });

  it('sin celular, solo los fijos', () => {
    expect(membreteDeLaHojaDeVida({ ...TODO, movil: undefined }).telefonos).toBe(
      '601 000 0001 · 601 000 0002',
    );
    expect(membreteDeLaHojaDeVida({ ...TODO, movil: '   ' }).telefonos).toBe(
      '601 000 0001 · 601 000 0002',
    );
  });

  it('sin teléfonos fijos, solo el móvil, sin « · » delante', () => {
    expect(membreteDeLaHojaDeVida({ ...TODO, telefonos: [] }).telefonos).toBe('Móvil 300 000 0000');
  });

  it('sin ciudad, la dirección sola, sin coma', () => {
    expect(membreteDeLaHojaDeVida({ ...TODO, ciudad: undefined }).direccion).toBe(
      'Calle 00 N.º 00-00',
    );
    expect(membreteDeLaHojaDeVida({ ...TODO, direccion: undefined }).direccion).toBe('Bogotá');
  });

  it('sin logo, nulo', () => {
    expect(membreteDeLaHojaDeVida({ ...TODO, logo: undefined }).logo).toBeNull();
  });

  it('sin nada, ninguna línea y ningún separador suelto', () => {
    expect(membreteDeLaHojaDeVida({})).toEqual({
      nombre: '',
      logo: null,
      direccion: '',
      telefonos: '',
      correo: '',
    });
    expect(
      membreteDeLaHojaDeVida({ telefonos: [], movil: '', direccion: ' ', ciudad: '' }),
    ).toEqual({ nombre: '', logo: null, direccion: '', telefonos: '', correo: '' });
  });
});

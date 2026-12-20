import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { proveerSesionFalsa } from '../../../../testing/keycloak-falso';
import { asentar, responderA } from '../../../../testing/pantalla';
import { botonDe, esperarPieAlFondo, esperarPieDeTinta } from '../../../../testing/pie-de-ventana';
import { VentanaContactosEnDocumentos } from './ventana-contactos-en-documentos';

const ID = '44444444-4444-4444-4444-444444444444';
const URL = `http://localhost:8081/v1/api/clients/${ID}`;
const URL_ESCOGER = `${URL}/document-contacts`;

/** Datos inventados: ningún teléfono ni correo de un cliente real. */
const tel = (id: string, valor: string, enDocumentos = false, estadoActivo = true) => ({
  id,
  valor,
  enDocumentos,
  estadoActivo,
});

const CLIENTE = {
  id: ID,
  razonSocial: 'Clínica de ejemplo S.A.S.',
  estadoActivo: true,
  telefonos: [
    tel('t0', '601 000 0009', false, false),
    tel('t1', '601 000 0001', true),
    tel('t2', '601 000 0002'),
    tel('t3', '300 000 0003', true),
    tel('t4', '300 000 0004'),
  ],
  telefonosEnDocumentos: ['t1', 't3'],
  correos: [
    tel('c1', 'mantenimiento@clinica-ejemplo.test'),
    tel('c2', 'compras@clinica-ejemplo.test'),
    tel('c3', 'gerencia@clinica-ejemplo.test'),
  ],
  correosEnDocumentos: ['c1', 'c2'],
};

describe('La ventana «Contactos en los documentos» (V76)', () => {
  let fixture: ComponentFixture<VentanaContactosEnDocumentos>;
  let http: HttpTestingController;
  let cerrada: ReturnType<typeof vi.fn<() => void>>;

  async function abrir(cliente: object = CLIENTE): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        ...proveerSesionFalsa({ autoridades: ['client.read', 'client.write'] }),
        provideRouter([]),
      ],
    });
    fixture = TestBed.createComponent(VentanaContactosEnDocumentos);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('idCliente', ID);
    cerrada = vi.fn<() => void>();
    fixture.componentInstance.cerrar.subscribe(cerrada);
    fixture.detectChanges();
    await responderA(fixture, http, URL, cliente);
  }

  afterEach(() => http?.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const dialogo = () => raiz().querySelector<HTMLElement>('[role="dialog"]')!;
  const bloque = (clase: 'telefonos' | 'correos') =>
    raiz().querySelector<HTMLElement>(`[data-clase="${clase}"]`)!;
  const caja = (id: string) => raiz().querySelector<HTMLLabelElement>(`[data-contacto="${id}"]`)!;
  const casilla = (id: string) => caja(id).querySelector<HTMLInputElement>('input')!;
  const ofrecidos = (clase: 'telefonos' | 'correos') =>
    [...bloque(clase).querySelectorAll('[data-valor]')].map((v) => v.textContent?.trim());
  const texto = (el: Element | null) => el?.textContent?.replace(/\s+/g, ' ').trim();
  /** Lo que se ve del contador de una clase (lo que oye el lector va aparte, en su sr-only). */
  const cuenta = (clase: 'telefonos' | 'correos') =>
    texto(bloque(clase).querySelector('[data-cuenta] [aria-hidden="true"]'));
  const guardar = () => raiz().querySelector<HTMLButtonElement>('[data-guardar]')!;

  async function marcar(id: string): Promise<void> {
    casilla(id).click();
    await asentar(fixture);
  }

  it('dice de qué cliente es y la regla en una frase: dos y dos, para todos sus documentos, también los cerrados', async () => {
    await abrir();

    expect(texto(raiz().querySelector('[data-del-cliente]'))).toBe(
      'Cliente · Clínica de ejemplo S.A.S.',
    );
    expect(texto(raiz().querySelector('h2'))).toBe('Contactos en los documentos');
    expect(texto(raiz().querySelector('[data-regla]'))).toBe(
      'Escoja qué teléfonos y qué correos de este cliente salen impresos: máximo dos y dos. La elección vale para todos sus documentos —las hojas de vida de todos sus equipos y sus informes—, también para los informes ya cerrados, que se imprimen con los contactos de hoy.',
    );
    // El lector de pantalla la oye al abrir la ventana.
    expect(dialogo().getAttribute('aria-describedby')).toBe('contactos-regla');
  });

  it('ofrece los vigentes en su orden, no los retirados, y marca lo que alguien escogió', async () => {
    await abrir();

    expect(ofrecidos('telefonos')).toEqual([
      '601 000 0001',
      '601 000 0002',
      '300 000 0003',
      '300 000 0004',
    ]);
    expect(raiz().querySelector('[data-contacto="t0"]')).toBeNull();
    expect(['t1', 't2', 't3', 't4'].map((id) => casilla(id).checked)).toEqual([
      true,
      false,
      true,
      false,
    ]);
    expect(texto(caja('t3').querySelector('[data-nota]'))).toBe('Registrado 3.º');
  });

  it('cada clase es un grupo que se nombra con su título y su cuenta', async () => {
    await abrir();

    const grupo = bloque('telefonos');
    expect(grupo.getAttribute('role')).toBe('group');
    const nombre = raiz().querySelector(`#${grupo.getAttribute('aria-labelledby')}`)!;
    expect(texto(nombre.firstElementChild)).toBe('Teléfonos');
    expect(nombre.querySelector('[data-cuenta]')).not.toBeNull();
  });

  it('cada contacto es una caja entera con un cuadro, sin chulo; marcada, en tinta', async () => {
    await abrir();

    const marcada = caja('t1');
    expect(marcada.tagName).toBe('LABEL');
    expect(casilla('t1').classList).toContain('sr-only');
    expect(marcada.className).toContain('has-[:checked]:bg-ink');
    expect(marcada.querySelector('[data-cuadro]')!.className).toContain(
      'group-has-[:checked]:bg-white',
    );
    // Ni un dibujo dentro de la caja: el cuadro lleno o vacío es la marca.
    expect(marcada.querySelector('svg')).toBeNull();
    // La casilla escondida se ancla a su caja: enfocarla trae la caja a la vista al bajar con el teclado.
    expect(marcada.classList).toContain('relative');
  });

  describe('Como mucho dos de cada clase', () => {
    it('con dos teléfonos marcados, los demás teléfonos se apagan diciendo por qué', async () => {
      await abrir();

      expect(cuenta('telefonos')).toBe('2 de 2');
      // Apagadas con aria-disabled y no con disabled: siguen en el orden del teclado y su porqué se oye.
      expect(casilla('t2').getAttribute('aria-disabled')).toBe('true');
      expect(casilla('t4').getAttribute('aria-disabled')).toBe('true');
      expect(casilla('t2').disabled).toBe(false);
      expect(casilla('t1').getAttribute('aria-disabled')).toBeNull();
      const porque = bloque('telefonos').querySelector('[data-lleno]')!;
      expect(texto(porque)).toBe('Para escoger otro, quite antes uno.');
      expect(casilla('t2').getAttribute('aria-describedby')).toBe(porque.id);
      // Los correos van aparte: dos teléfonos no apagan ningún correo.
      expect(casilla('c1').getAttribute('aria-disabled')).toBeNull();
      expect(bloque('correos').querySelector('[data-lleno]')).toBeNull();
    });

    it('al quitar uno, los demás vuelven a poder marcarse', async () => {
      await abrir();

      await marcar('t1');

      expect(cuenta('telefonos')).toBe('1 de 2');
      expect(casilla('t2').getAttribute('aria-disabled')).toBeNull();
      expect(bloque('telefonos').querySelector('[data-lleno]')).toBeNull();
    });

    it('el contador es una línea de estado, que dice además que los demás se apagaron', async () => {
      await abrir();

      const estado = bloque('telefonos').querySelector('[data-cuenta]')!;
      const oido = () => texto(estado.querySelector('.sr-only'));
      expect(estado.getAttribute('role')).toBe('status');
      expect(estado.closest('[role="alert"]')).toBeNull();
      expect(cuenta('telefonos')).toBe('2 de 2');
      expect(oido()).toBe('2 de 2. Para escoger otro, quite antes uno.');

      await marcar('t1');
      expect(oido()).toBe('1 de 2');
    });

    it('un tercero no se puede marcar: nunca se manda más de dos', async () => {
      await abrir();

      // Sigue alcanzable con el teclado, pero pulsarla no la marca.
      caja('t2').click();
      casilla('t2').click();
      await asentar(fixture);

      expect(casilla('t2').checked).toBe(false);
      expect(cuenta('telefonos')).toBe('2 de 2');
    });
  });

  describe('Lo que cambia con la ventana abierta, o llega de más', () => {
    it('un contacto marcado que otro usuario retira deja de ocupar su cupo', async () => {
      await abrir();
      await marcar('t1');
      await marcar('t3');
      await marcar('t2');
      await marcar('t4');
      expect(cuenta('telefonos')).toContain('2 de 2');

      // Otro usuario retira t4: la consulta del cliente se rehace sin él.
      void TestBed.inject(QueryClient).invalidateQueries({ queryKey: ['clientes'] });
      const sinT4 = {
        ...CLIENTE,
        telefonos: CLIENTE.telefonos.map((t) =>
          t.id === 't4' ? { ...t, estadoActivo: false } : t,
        ),
      };
      await responderA(fixture, http, URL, sinT4);

      expect(cuenta('telefonos')).toContain('1 de 2');
      expect(raiz().querySelector('[data-contacto="t4"]')).toBeNull();
      expect(casilla('t1').getAttribute('aria-disabled')).toBeNull();
      expect(bloque('telefonos').querySelector('[data-lleno]')).toBeNull();

      guardar().click();
      await asentar(fixture);
      const peticion = http.expectOne({ method: 'PATCH', url: URL_ESCOGER });
      expect(peticion.request.body.idsTelefonos).toEqual(['t2']);
      peticion.flush(sinT4);
      await asentar(fixture);
      http.match(URL).forEach((p) => p.flush(sinT4));
    });

    it('si lo guardado trae tres de una clase lo dice, y no deja guardar hasta dejar dos', async () => {
      const conTres = {
        ...CLIENTE,
        correos: CLIENTE.correos.map((c) => ({ ...c, enDocumentos: true })),
      };
      await abrir(conTres);

      expect(texto(bloque('correos').querySelector('[data-sobran]'))).toBe(
        'Hay 3 escogidos y salen como mucho dos: quite uno antes de guardar.',
      );
      // Cambiar solo los teléfonos no basta: reenviaría los tres correos.
      await marcar('t1');
      expect(guardar().getAttribute('aria-disabled')).toBe('true');
      guardar().click();
      await asentar(fixture);
      http.expectNone(URL_ESCOGER);

      await marcar('c3');
      expect(bloque('correos').querySelector('[data-sobran]')).toBeNull();
      guardar().click();
      await asentar(fixture);
      const peticion = http.expectOne({ method: 'PATCH', url: URL_ESCOGER });
      expect(peticion.request.body).toEqual({ idsTelefonos: ['t3'], idsCorreos: ['c1', 'c2'] });
      peticion.flush(CLIENTE);
      await asentar(fixture);
      http.match(URL).forEach((p) => p.flush(CLIENTE));
    });

    it('un solo clic en una caja apagada no la deja marcada a la vista (QA)', async () => {
      // «Un tercero no se puede marcar» pulsa la caja y luego la casilla: sin noMarcarSiApagada() el
      // primer clic la marca y el segundo la desmarca, y acababa en falso igual. Con un solo clic, la
      // casilla nativa se quedaba marcada —la caja en tinta, como escogida— aunque la cuenta siguiera
      // en dos.
      await abrir();

      casilla('t2').click();
      await asentar(fixture);

      expect(casilla('t2').checked).toBe(false);
      expect(caja('t2').querySelector('input:checked')).toBeNull();
      expect(cuenta('telefonos')).toBe('2 de 2');
    });

    it('aunque una caja apagada llegara a cambiar, el tope sigue en dos y lo que se manda también (QA)', async () => {
      // El clic en una caja apagada lo cancela noMarcarSiApagada(), así que nunca llega a alternar():
      // quitar el tope de alternar() no rompía nada. Un «change» sintético sí llega, y es lo que haría
      // una tecnología de apoyo o una extensión que ignore aria-disabled.
      await abrir();
      await marcar('c3');

      casilla('t2').dispatchEvent(new Event('change'));
      await asentar(fixture);

      expect(cuenta('telefonos')).toBe('2 de 2');
      expect(casilla('t2').checked).toBe(false);
      guardar().click();
      await asentar(fixture);
      const peticion = http.expectOne({ method: 'PATCH', url: URL_ESCOGER });
      expect(peticion.request.body).toEqual({ idsTelefonos: ['t1', 't3'], idsCorreos: ['c3'] });
      peticion.flush(CLIENTE);
      await asentar(fixture);
      http.match(URL).forEach((p) => p.flush(CLIENTE));
    });
  });

  describe('Qué sale hoy y por qué', () => {
    it('con escogidos lo dice, y cómo volver a los dos primeros', async () => {
      await abrir();

      expect(texto(bloque('telefonos').querySelector('[data-explicacion]'))).toBe(
        'Salen los escogidos. Para volver a los dos primeros registrados, desmarque todos.',
      );
    });

    it('sin escoger ninguno dice que salen los dos primeros, y los señala', async () => {
      await abrir();

      expect(cuenta('correos')).toBe('Sin escoger');
      expect(texto(bloque('correos').querySelector('[data-explicacion]'))).toBe(
        'Nadie ha escogido: salen los dos primeros registrados.',
      );
      expect(['c1', 'c2', 'c3'].map((id) => texto(caja(id).querySelector('[data-nota]')))).toEqual([
        'Registrado 1.º · sale si no se escoge',
        'Registrado 2.º · sale si no se escoge',
        'Registrado 3.º',
      ]);
    });

    it('desmarcarlos todos vuelve a «nadie ha escogido»', async () => {
      await abrir();

      await marcar('t1');
      await marcar('t3');

      expect(cuenta('telefonos')).toBe('Sin escoger');
      expect(texto(bloque('telefonos').querySelector('[data-explicacion]'))).toBe(
        'Nadie ha escogido: salen los dos primeros registrados.',
      );
    });

    it('un cliente con un solo teléfono y sin teléfonos de correo: lo dice sin nada que escoger', async () => {
      await abrir({
        ...CLIENTE,
        telefonos: [tel('t1', '601 000 0001')],
        telefonosEnDocumentos: ['t1'],
        correos: [],
        correosEnDocumentos: [],
      });

      expect(texto(caja('t1').querySelector('[data-nota]'))).toBe('Registrado 1.º · el único');
      expect(texto(bloque('telefonos').querySelector('[data-explicacion]'))).toBe(
        'Tiene un solo teléfono: ese es el que sale.',
      );
      expect(ofrecidos('correos')).toEqual([]);
      expect(texto(bloque('correos').querySelector('[data-explicacion]'))).toBe(
        'No tiene correos registrados: no sale ninguno.',
      );
    });

    it('con diez correos los ofrece todos, y un correo larguísimo se parte dentro de su caja', async () => {
      const largo = `${'muy-largo-'.repeat(8)}@clinica-ejemplo.test`;
      const diez = Array.from({ length: 10 }, (_, i) =>
        tel(`c${i}`, i === 9 ? largo : `buzon${i}@clinica-ejemplo.test`),
      );
      await abrir({ ...CLIENTE, correos: diez, correosEnDocumentos: ['c0', 'c1'] });

      expect(ofrecidos('correos')).toHaveLength(10);
      const valor = caja('c9').querySelector('[data-valor]')!;
      expect(valor.className).toContain('[overflow-wrap:anywhere]');
      expect(valor.parentElement!.className).toContain('min-w-0');
    });
  });

  describe('Guardar', () => {
    it('sin cambios está apagado y no manda nada', async () => {
      await abrir();

      expect(guardar().getAttribute('aria-disabled')).toBe('true');
      guardar().click();
      await asentar(fixture);

      http.expectNone(URL_ESCOGER);
    });

    it('manda las dos listas en el orden de registro, y al responder cierra la ventana', async () => {
      await abrir();
      await marcar('t1');
      await marcar('t3');
      await marcar('t4');
      await marcar('t2');
      await marcar('c3');

      expect(guardar().getAttribute('aria-disabled')).toBeNull();
      guardar().click();
      await asentar(fixture);

      const peticion = http.expectOne({ method: 'PATCH', url: URL_ESCOGER });
      // t4 se marcó antes que t2, pero sale después: es el orden en que se imprimen.
      expect(peticion.request.body).toEqual({ idsTelefonos: ['t2', 't4'], idsCorreos: ['c3'] });
      peticion.flush(CLIENTE);
      await asentar(fixture);
      http.match(URL).forEach((p) => p.flush(CLIENTE));
      await asentar(fixture);

      expect(cerrada).toHaveBeenCalledTimes(1);
    });

    it('cambiar solo los teléfonos reenvía los correos ya escogidos, no una lista vacía', async () => {
      await abrir({
        ...CLIENTE,
        correos: CLIENTE.correos.map((c) => ({ ...c, enDocumentos: c.id === 'c1' })),
      });
      await marcar('t1');
      guardar().click();
      await asentar(fixture);

      const peticion = http.expectOne({ method: 'PATCH', url: URL_ESCOGER });
      // Una lista vacía sería «nadie escoge»: se perdería la elección de los correos.
      expect(peticion.request.body).toEqual({ idsTelefonos: ['t3'], idsCorreos: ['c1'] });
      peticion.flush(CLIENTE);
      await asentar(fixture);
      http.match(URL).forEach((p) => p.flush(CLIENTE));
    });

    it('desmarcar todos manda la lista vacía, que es volver a los dos primeros', async () => {
      await abrir();
      await marcar('t1');
      await marcar('t3');
      guardar().click();
      await asentar(fixture);

      const peticion = http.expectOne({ method: 'PATCH', url: URL_ESCOGER });
      expect(peticion.request.body).toEqual({ idsTelefonos: [], idsCorreos: [] });
      peticion.flush(CLIENTE);
      await asentar(fixture);
      http.match(URL).forEach((p) => p.flush(CLIENTE));
    });

    it('mientras guarda ni Escape ni la equis la cierran, y el botón no reenvía', async () => {
      await abrir();
      await marcar('c3');
      guardar().click();
      await asentar(fixture);

      expect(guardar().getAttribute('aria-disabled')).toBe('true');
      expect(texto(guardar())).toBe('Guardando…');
      guardar().click();
      dialogo().dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
      raiz().querySelector<HTMLButtonElement>('[data-cerrar]')!.click();
      await asentar(fixture);

      expect(cerrada).not.toHaveBeenCalled();
      const peticion = http.expectOne({ method: 'PATCH', url: URL_ESCOGER });
      peticion.flush(CLIENTE);
      await asentar(fixture);
      http.match(URL).forEach((p) => p.flush(CLIENTE));
      await asentar(fixture);
      expect(cerrada).toHaveBeenCalledTimes(1);
    });

    it('un rechazo del servidor se dice encima del pie, traducido, y la ventana sigue abierta', async () => {
      await abrir();
      await marcar('c3');
      guardar().click();
      await asentar(fixture);

      http
        .expectOne({ method: 'PATCH', url: URL_ESCOGER })
        .flush(
          { code: 'ERR_CLIENT_005', message: 'x', details: ['Como mucho dos correos'] },
          { status: 400, statusText: 'Bad Request' },
        );
      await asentar(fixture);

      const aviso = raiz().querySelector<HTMLElement>('[data-fallo]')!;
      expect(aviso.getAttribute('role')).toBe('alert');
      expect([...aviso.querySelectorAll('p')].map(texto)).toEqual([
        'Revise los datos del formulario.',
        'Como mucho dos correos',
      ]);
      // Entre lo que se desplaza y el pie, con su propio tope.
      expect(aviso.nextElementSibling?.classList).toContain('pie-de-ventana');
      expect(aviso.className).toContain('max-h-[35dvh]');
      expect(cerrada).not.toHaveBeenCalled();
    });
  });

  describe('El marco de las ventanas', () => {
    it('pie de tinta con «Cancelar» y «Guardar», cada uno con su icono, al fondo', async () => {
      await abrir();
      await marcar('c3');

      const pie = esperarPieDeTinta(dialogo(), {
        principal: 'Guardar',
        claros: ['Cancelar'],
        disquete: true,
        iconos: { Cancelar: 'x', Guardar: 'disquete' },
      });
      esperarPieAlFondo(pie);
    });

    it('al abrir, el foco va a la equis; Escape y «Cancelar» la cierran', async () => {
      await abrir();

      expect(document.activeElement).toBe(raiz().querySelector('[data-cerrar]'));
      dialogo().dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
      expect(cerrada).toHaveBeenCalledTimes(1);
      botonDe(dialogo(), 'Cancelar').click();
      expect(cerrada).toHaveBeenCalledTimes(2);
    });

    it('la rejilla de las dos clases se decide por el ancho de la ventana, no el de la pantalla', async () => {
      await abrir();

      const rejilla = bloque('telefonos').parentElement!;
      expect(rejilla.className).toContain('@xl:grid-cols-2');
      expect(rejilla.closest('.\\@container')).not.toBeNull();
    });
  });

  describe('casos límite (QA, ronda completa 2)', () => {
    const conDos = {
      ...CLIENTE,
      telefonos: [tel('t1', '601 000 0001', true), tel('t2', '601 000 0002', true)],
      telefonosEnDocumentos: ['t1', 't2'],
    };

    it('con solo dos teléfonos y los dos escogidos no hay otro que apagar: no dice «quite antes uno»', async () => {
      await abrir(conDos);

      expect(cuenta('telefonos')).toBe('2 de 2');
      expect(bloque('telefonos').querySelector('[data-lleno]')).toBeNull();
      expect(texto(bloque('telefonos').querySelector('[data-cuenta] .sr-only'))).toBe('2 de 2');
    });

    it('con un solo teléfono escogido, la cuenta es «1 de 1», no «1 de 2»', async () => {
      await abrir({
        ...CLIENTE,
        telefonos: [tel('t1', '601 000 0001', true)],
        telefonosEnDocumentos: ['t1'],
      });

      expect(cuenta('telefonos')).toBe('1 de 1');
    });

    it('mientras guarda, la equis se apaga con aria-disabled', async () => {
      await abrir();
      const equis = raiz().querySelector<HTMLButtonElement>('[data-cerrar]')!;
      expect(equis.getAttribute('aria-disabled')).toBeNull();
      await marcar('c3');
      guardar().click();
      await asentar(fixture);

      expect(equis.getAttribute('aria-disabled')).toBe('true');
      http.expectOne({ method: 'PATCH', url: URL_ESCOGER }).flush(CLIENTE);
      await asentar(fixture);
      http.match(URL).forEach((p) => p.flush(CLIENTE));
      await asentar(fixture);
    });
  });
});

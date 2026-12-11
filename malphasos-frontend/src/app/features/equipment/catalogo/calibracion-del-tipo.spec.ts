import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { QueryClient } from '@tanstack/angular-query-experimental';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { proveerApiSimulado } from '../../../../testing/entorno';
import { asentar } from '../../../../testing/pantalla';
import { ID_CELSIUS, ID_TIPO } from '../../../../testing/catalogo';
import {
  abrirLaPlantilla,
  ID_KG,
  ID_PARAMETRO_MASA,
  ID_PARAMETRO_TEMPERATURA,
  PLANTILLA,
  PLANTILLA_VACIA,
  URL_ASIGNAR_A_PARAMETRO,
  URL_PATRONES_DE_PARAMETROS,
  URL_PLANTILLA,
} from '../../../../testing/plantilla-de-calibracion';
import { CalibracionDelTipo } from './calibracion-del-tipo';

@Component({ selector: 'app-catalogo-falso', template: '' })
class CatalogoFalso {}

/**
 * La plantilla de calibración de un tipo (V70, 2026-12-10): parámetros con su unidad, pruebas de tres
 * formas, puntos con su EMP y los patrones admitidos de cada parámetro. Se pinta desde un doble tan rico
 * como el contrato y se prueba contra los códigos reales del backend.
 */
describe('Plantilla de calibracion de un tipo', () => {
  let fixture: ComponentFixture<CalibracionDelTipo>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        ...proveerApiSimulado(),
        provideRouter([{ path: 'catalogo', component: CatalogoFalso }]),
      ],
    });
    fixture = TestBed.createComponent(CalibracionDelTipo);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('id', ID_TIPO);
  });

  afterEach(() => http.verify());

  const raiz = () => fixture.nativeElement as HTMLElement;
  const parametro = (i: number) => raiz().querySelector<HTMLElement>(`[data-parametro="${i}"]`)!;
  const campo = (etiqueta: string, dentro: ParentNode = raiz()) =>
    dentro.querySelector<HTMLInputElement>(`[aria-label="${etiqueta}"]`)!;
  const boton = (texto: string, dentro: ParentNode = raiz()) =>
    [...dentro.querySelectorAll('button')].find(
      (b) => b.textContent?.replace(/\s+/g, ' ').trim() === texto,
    ) as HTMLButtonElement;
  const guardar = () => boton('Guardar plantilla');
  const problemas = () => raiz().querySelector('[data-problemas]')?.textContent ?? '';

  async function escribir(el: HTMLInputElement | HTMLTextAreaElement, valor: string) {
    el.value = valor;
    el.dispatchEvent(new Event('input'));
    await asentar(fixture);
  }

  async function pulsar(el: HTMLElement) {
    el.click();
    await asentar(fixture);
  }

  async function elegir(el: HTMLSelectElement, valor: string) {
    el.value = valor;
    el.dispatchEvent(new Event('change'));
    await asentar(fixture);
  }

  /**
   * Atiende las recargas que una escritura dispara al caducar la plantilla y sus patrones. Salen un tic
   * despues de la respuesta y no a la vez, de modo que se atiende en rondas.
   */
  async function atenderRecargas(plantilla: object = PLANTILLA) {
    for (let ronda = 0; ronda < 3; ronda += 1) {
      await asentar(fixture);
      http.match(URL_PLANTILLA).forEach((p) => p.flush(plantilla));
      http.match(URL_PATRONES_DE_PARAMETROS).forEach((p) => p.flush([]));
    }
    await asentar(fixture);
  }

  describe('lo que pinta', () => {
    it('el metodo, los parametros con su unidad y el primero desplegado', async () => {
      await abrirLaPlantilla(fixture, http);

      expect(raiz().querySelector<HTMLTextAreaElement>('#metodo')!.value).toContain(
        'Comparación directa',
      );
      expect(parametro(0).textContent).toContain('Parámetro 1 · Temperatura');
      expect(parametro(0).textContent).toContain('· °C');
      expect(parametro(1).textContent).toContain('Parámetro 2 · Masa');
      // El primero va desplegado: sus puntos se pueden editar; el segundo, plegado, solo se resume.
      expect(campo('Valor nominal del punto X2 (opcional)', parametro(0)).value).toBe('20');
      expect(campo('EMP del punto X3', parametro(0)).value).toBe('0,75');
      expect(campo('Lecturas por punto', parametro(0)).value).toBe('10');
      expect(parametro(1).querySelector('[data-resumen]')!.textContent).toContain(
        'Posiciones · 2 posiciones · carga 60 kg · EMP ±1 kg',
      );
    });

    it('no hay columna «Interpolado»: el valor cargado no se muestra y viaja sin cambios', async () => {
      await abrirLaPlantilla(fixture, http);

      expect(parametro(0).textContent).not.toContain('Interpolado');
      expect(parametro(0).querySelector('[formcontrolname="empInterpolado"]')).toBeNull();

      await pulsar(guardar());

      const peticion = http.expectOne({ method: 'PATCH', url: URL_PLANTILLA });
      const puntos = peticion.request.body.parametros[0].pruebas[0].puntos;

      expect(puntos.map((p: { empInterpolado: boolean }) => p.empInterpolado)).toEqual([
        false,
        false,
        true,
      ]);
      peticion.flush(PLANTILLA);
      await atenderRecargas();
    });

    it('cada campo de un punto dice cual es con el nombre que el informe le da: X1 en exactitud, R1 en repetibilidad', async () => {
      await abrirLaPlantilla(fixture, http);

      // Con el numero solo, «punto 1» seria dos campos distintos en la misma parametro.
      expect(campo('EMP del punto X1', parametro(0))).not.toBeNull();
      expect(campo('EMP del punto R1', parametro(0))).not.toBeNull();
      expect(campo('Valor nominal del punto R1 (opcional)', parametro(0)).value).toBe('25');
      expect(campo('Quitar el punto X3', parametro(0))).not.toBeNull();
      expect(campo('Quitar el punto R1', parametro(0))).not.toBeNull();
      expect(campo('EMP del punto 1', parametro(0))).toBeNull();
    });

    it('los puntos de cada prueba llevan el nombre que el informe les da', async () => {
      await abrirLaPlantilla(fixture, http);

      const filas = [...parametro(0).querySelectorAll('tbody tr td:first-child')].map((c) =>
        c.textContent?.trim(),
      );

      expect(filas).toEqual(['X1', 'X2', 'X3', 'R1']);
    });

    it('al desplegar una prueba de posiciones salen el plato, la carga y las posiciones con nombre', async () => {
      await abrirLaPlantilla(fixture, http);
      await pulsar(parametro(1).querySelector<HTMLElement>('[data-desplegar]')!);

      expect(campo('Carga en kg', parametro(1)).value).toBe('60');
      expect(campo('Nombre de la posición 2', parametro(1)).value).toBe('Adelante, izquierda');
      expect(parametro(1).querySelector('[role="img"]')!.getAttribute('aria-label')).toBe(
        'Plato visto desde arriba con 2 posiciones',
      );
      expect(parametro(1).textContent).toContain('Resolución también en cero');
      expect(parametro(1).querySelector<HTMLInputElement>('input[type=checkbox]')!.checked).toBe(
        true,
      );
    });

    it('un parametro plegado dice el rango nominal y con que patrones se calibra', async () => {
      await abrirLaPlantilla(fixture, http);
      await pulsar(parametro(0).querySelector<HTMLElement>('[data-desplegar]')!);

      const resumen = parametro(0).querySelector('[data-resumen]')!.textContent!;

      expect(resumen).toContain('Exactitud · 3 puntos · 10 a 30 °C · EMP ±0,5 a ±0,75 °C');
      expect(resumen).toContain('Repetibilidad · 1 punto × 10 lecturas · 25 °C · EMP ±0,3 °C');
      expect(resumen).toContain('Patrones: Termómetro vencido · U 0,3 °C (k = 2)');

      // Con los puntos de la repetibilidad libres y uno de la exactitud, el resumen lo dice.
      await pulsar(parametro(0).querySelector<HTMLElement>('[data-desplegar]')!);
      await escribir(campo('Valor nominal del punto X2 (opcional)', parametro(0)), '');
      await escribir(campo('Valor nominal del punto R1 (opcional)', parametro(0)), '');
      await pulsar(parametro(0).querySelector<HTMLElement>('[data-desplegar]')!);

      const conLibres = parametro(0).querySelector('[data-resumen]')!.textContent!;

      expect(conLibres).toContain('Exactitud · 3 puntos · 10 a 30 °C · 1 libre · EMP');
      expect(conLibres).toContain('Repetibilidad · 1 punto libre × 10 lecturas · EMP ±0,3 °C');
      // Masa no tiene ninguno admitido: se dice «ninguno», que es distinto de «no se pudo consultar».
      expect(parametro(1).querySelector('[data-resumen-patrones]')!.textContent).toContain(
        'ninguno',
      );
    });

    it('los botones de «Añadir prueba» dicen que es cada forma, como la maqueta', async () => {
      await abrirLaPlantilla(fixture, http);

      const posiciones = parametro(0).querySelector('button[data-forma="POSICIONES"]')!;

      expect(posiciones.textContent).toContain('+ Posiciones');
      expect(posiciones.textContent).toContain(
        'Una carga en posiciones con nombre, como la excentricidad',
      );
    });

    it('los patrones admitidos van en el recuadro gris de la maqueta', async () => {
      await abrirLaPlantilla(fixture, http);

      expect(parametro(0).querySelector('[data-patrones-admitidos]')!.className).toContain(
        'bg-[#f1f1f1]',
      );
    });

    it('la repetibilidad dice cuantas lecturas toma el ingeniero por punto', async () => {
      await abrirLaPlantilla(fixture, http);

      const nota = parametro(0).querySelector('[data-nota-repetibilidad]')!;

      expect(nota.textContent).toContain('toma 10 lecturas');
      await escribir(campo('Lecturas por punto', parametro(0)), '7');
      expect(nota.textContent).toContain('toma 7 lecturas');
    });

    it('«Cancelar» pasa a «Volver» despues de guardar', async () => {
      await abrirLaPlantilla(fixture, http);
      expect(boton('Cancelar')).toBeTruthy();
      expect(boton('Volver')).toBeUndefined();

      await pulsar(guardar());
      http.expectOne({ method: 'PATCH', url: URL_PLANTILLA }).flush(PLANTILLA);
      await atenderRecargas();

      expect(boton('Volver')).toBeTruthy();
      expect(boton('Cancelar')).toBeUndefined();
    });

    it('«Resolución también en cero» es el recuadro entero que se pone en tinta al marcarlo', async () => {
      await abrirLaPlantilla(fixture, http);

      const caja = raiz().querySelector<HTMLElement>('[data-resolucion-en-cero]')!;
      const casilla = caja.querySelector<HTMLInputElement>('input[type="checkbox"]')!;

      expect(caja.tagName).toBe('LABEL');
      expect(casilla.classList.contains('sr-only')).toBe(true);
      expect(caja.className).toContain('has-[:checked]:bg-ink');
      expect(caja.className).toContain('has-[:checked]:text-white');
      expect(caja.className).toContain('has-[:focus-visible]:outline-2');
      expect(casilla.checked).toBe(false);
      // Se marca con la caja, no con una casilla pequeña: pulsar el rotulo la cambia.
      caja.click();
      await asentar(fixture);
      expect(casilla.checked).toBe(true);
    });

    it('lo obligatorio se marca con asterisco y aria-required', async () => {
      await abrirLaPlantilla(fixture, http);

      expect(raiz().querySelector('#metodo')!.getAttribute('aria-required')).toBe('true');
      expect(raiz().querySelector('#nombre-0')!.getAttribute('aria-required')).toBe('true');
      expect(raiz().querySelector('#unidad-0')!.getAttribute('aria-required')).toBe('true');
      expect(campo('EMP del punto X1', parametro(0)).getAttribute('aria-required')).toBe('true');
      expect(raiz().textContent).toContain('son obligatorios');
    });

    it('el nominal es opcional, como en la maqueta: sin asterisco, «libre» en blanco y la nota que lo explica', async () => {
      await abrirLaPlantilla(fixture, http);

      const nominal = campo('Valor nominal del punto X1 (opcional)', parametro(0));
      const cabecera = [...parametro(0).querySelectorAll('th')].find((th) =>
        th.textContent?.includes('Nominal'),
      )!;

      expect(cabecera.textContent!.replace(/\s+/g, ' ').trim()).toBe('Nominal (opcional)');
      expect(cabecera.querySelector('[aria-hidden="true"]')).toBeNull();
      expect(nominal.getAttribute('aria-required')).not.toBe('true');
      expect(nominal.placeholder).toBe('libre');
      // La nota va bajo la exactitud, como en la maqueta; la repetibilidad lleva la suya.
      const notas = parametro(0).querySelectorAll('[data-nota-libre]');

      expect(notas.length).toBe(1);
      expect(notas[0].textContent!.replace(/\s+/g, ' ').trim()).toBe(
        'Sin nominal, el punto es libre: se toma con el valor del momento. Se escribe nominal solo cuando el patrón genera el valor (simulador, pesas, volumen).',
      );
    });

    it('muestra los patrones admitidos con su incertidumbre en la unidad del parametro', async () => {
      await abrirLaPlantilla(fixture, http);

      const admitidos = parametro(0).querySelector('[data-patrones-admitidos]')!.textContent!;

      expect(admitidos).toContain('Termómetro vencido');
      expect(admitidos).toContain('U 0,3 °C (k = 2)');
    });

    it('un tipo que no se calibra se abre vacio y dice que guardar sin parametros retira la plantilla', async () => {
      await abrirLaPlantilla(fixture, http, PLANTILLA_VACIA, []);

      expect(raiz().querySelector('[data-sin-parametros]')).not.toBeNull();
      expect(raiz().querySelectorAll('[data-parametro]').length).toBe(0);
      // Sin parametros no hace falta metodo: se puede guardar y retira la plantilla.
      expect(guardar().disabled).toBe(false);
    });
  });

  describe('lo que falta para guardar, dicho antes de enviar', () => {
    it('sin metodo no se guarda, y se dice por que', async () => {
      await abrirLaPlantilla(fixture, http);
      await escribir(raiz().querySelector<HTMLTextAreaElement>('#metodo')!, '   ');

      expect(guardar().disabled).toBe(true);
      expect(problemas()).toContain('Escriba el método de calibración');
    });

    it('la repetibilidad lee entre 2 y 30 veces por punto', async () => {
      await abrirLaPlantilla(fixture, http);

      await escribir(campo('Lecturas por punto', parametro(0)), '31');
      expect(guardar().disabled).toBe(true);
      expect(problemas()).toContain('lee entre 2 y 30 veces por punto');

      await escribir(campo('Lecturas por punto', parametro(0)), '1');
      expect(guardar().disabled).toBe(true);

      await escribir(campo('Lecturas por punto', parametro(0)), '30');
      expect(guardar().disabled).toBe(false);
    });

    it('un EMP en cero, uno con mas de seis decimales o uno que no es numero no se aceptan', async () => {
      await abrirLaPlantilla(fixture, http);
      const emp = campo('EMP del punto X1', parametro(0));

      for (const malo of ['0', 'abc', '0,1234567', '-1']) {
        await escribir(emp, malo);
        expect(guardar().disabled, malo).toBe(true);
      }
      await escribir(emp, '0,123456');
      expect(guardar().disabled).toBe(false);
    });

    it('un nombre repetido entre parametros se rechaza sin distinguir mayusculas', async () => {
      await abrirLaPlantilla(fixture, http);
      await pulsar(parametro(1).querySelector<HTMLElement>('[data-desplegar]')!);
      await escribir(raiz().querySelector<HTMLInputElement>('#nombre-1')!, 'TEMPERATURA');

      expect(problemas()).toContain('Dos parámetros se llaman «TEMPERATURA»');
    });

    it('las posiciones piden carga, dos como minimo, con nombre y sin repetirse', async () => {
      await abrirLaPlantilla(fixture, http);
      await pulsar(parametro(1).querySelector<HTMLElement>('[data-desplegar]')!);

      await escribir(campo('Carga en kg', parametro(1)), '0');
      expect(problemas()).toContain('necesita una carga mayor que cero');
      await escribir(campo('Carga en kg', parametro(1)), '60');

      await escribir(campo('Nombre de la posición 2', parametro(1)), 'centro');
      expect(problemas()).toContain('la posición «centro» está dos veces');

      await pulsar(campo('Quitar la posición 2', parametro(1)));
      expect(problemas()).toContain('necesita al menos 2 posiciones');
    });

    it('«Añadir» espera a que se elija la unidad', async () => {
      await abrirLaPlantilla(fixture, http);
      const selector = raiz().querySelector<HTMLSelectElement>('#unidadNueva')!;

      expect(boton('Añadir').disabled).toBe(true);
      await elegir(selector, ID_CELSIUS);
      expect(boton('Añadir').disabled).toBe(false);
    });

    it('con cincuenta parametros, que es el tope del servidor, no deja añadir otro', async () => {
      const cincuenta = {
        ...PLANTILLA,
        parametros: Array.from({ length: 50 }, (_, i) => ({
          ...PLANTILLA.parametros[0],
          id: `par-${i}`,
          nombre: `Parámetro ${i}`,
        })),
      };

      await abrirLaPlantilla(fixture, http, cincuenta, []);
      await elegir(raiz().querySelector<HTMLSelectElement>('#unidadNueva')!, ID_CELSIUS);

      expect(boton('Añadir').disabled).toBe(true);
      expect(raiz().textContent).toContain('Una plantilla tiene como mucho 50 parámetros');
    });
  });

  describe('guardar', () => {
    it('manda la plantilla entera: lo que se envia es lo que queda', async () => {
      await abrirLaPlantilla(fixture, http);
      await escribir(campo('EMP del punto X1', parametro(0)), '0,6');
      await pulsar(guardar());

      const peticion = http.expectOne({ method: 'PATCH', url: URL_PLANTILLA });
      const cuerpo = peticion.request.body;

      expect(cuerpo.metodo).toContain('Comparación directa');
      expect(cuerpo.parametros.length).toBe(2);

      const temperatura = cuerpo.parametros[0];

      // El parametro guardado viaja con su identificador, para conservarse.
      expect(temperatura.id).toBe(ID_PARAMETRO_TEMPERATURA);
      expect(temperatura.idUnidad).toBe(ID_CELSIUS);
      expect(temperatura.resolucionEnCero).toBe(false);
      expect(temperatura.pruebas.map((p: { forma: string }) => p.forma)).toEqual([
        'EXACTITUD',
        'REPETIBILIDAD',
      ]);
      expect(temperatura.pruebas[0].repeticiones).toBe(1);
      expect(temperatura.pruebas[0].carga).toBeUndefined();
      expect(temperatura.pruebas[0].puntos[0]).toEqual({
        valor: 10,
        posicion: undefined,
        emp: 0.6,
        empInterpolado: false,
      });
      expect(temperatura.pruebas[0].puntos[2].empInterpolado).toBe(true);
      expect(temperatura.pruebas[1].repeticiones).toBe(10);

      const masa = cuerpo.parametros[1];

      expect(masa.id).toBe(ID_PARAMETRO_MASA);
      expect(masa.resolucionEnCero).toBe(true);
      expect(masa.pruebas[0].carga).toBe(60);
      expect(masa.pruebas[0].repeticiones).toBe(1);
      // En posiciones el punto es una posicion: nombre y EMP, sin valor.
      expect(masa.pruebas[0].puntos[1]).toEqual({
        valor: undefined,
        posicion: 'Adelante, izquierda',
        emp: 1,
        empInterpolado: false,
      });

      peticion.flush({ ...PLANTILLA });
      await atenderRecargas();

      expect(raiz().querySelector('[data-confirmacion]')!.textContent).toContain(
        'Plantilla guardada',
      );
    });

    it('un punto en blanco es libre: se guarda sin valor, junto a los que llevan nominal', async () => {
      await abrirLaPlantilla(fixture, http);
      await escribir(campo('Valor nominal del punto X2 (opcional)', parametro(0)), '');
      await escribir(campo('Valor nominal del punto R1 (opcional)', parametro(0)), '  ');

      expect(problemas()).toBe('');
      expect(guardar().disabled).toBe(false);

      await pulsar(guardar());

      const peticion = http.expectOne({ method: 'PATCH', url: URL_PLANTILLA });
      // Lo que viaja de verdad: el punto libre no lleva «valor», ni cero ni nulo.
      const cuerpo = JSON.parse(JSON.stringify(peticion.request.body));
      const [exactitud, repetibilidad] = cuerpo.parametros[0].pruebas;

      expect(exactitud.puntos.map((p: { valor?: number }) => p.valor)).toEqual([10, undefined, 30]);
      expect('valor' in exactitud.puntos[1]).toBe(false);
      expect(repetibilidad.puntos).toEqual([{ emp: 0.3, empInterpolado: false }]);
      // Las posiciones no cambian: nombre y EMP, sin valor.
      expect(cuerpo.parametros[1].pruebas[0].puntos[0]).toEqual({
        posicion: 'Centro',
        emp: 1,
        empInterpolado: false,
      });
      peticion.flush(PLANTILLA);
      await atenderRecargas();
    });

    it('un nominal que no es numero se sigue rechazando', async () => {
      await abrirLaPlantilla(fixture, http);

      const nominal = campo('Valor nominal del punto X1 (opcional)', parametro(0));

      await escribir(nominal, 'abc');

      expect(nominal.getAttribute('aria-invalid')).toBe('true');
      expect(problemas()).toContain('el punto 1 necesita un valor nominal válido');
      expect(guardar().disabled).toBe(true);
    });

    it('una plantilla guardada con puntos libres los enseña en blanco y se vuelve a guardar igual, sin rehacer el formulario', async () => {
      const conLibres = structuredClone(PLANTILLA) as typeof PLANTILLA & {
        parametros: { pruebas: { puntos: { valor?: number | null }[] }[] }[];
      };

      conLibres.parametros[0].pruebas[0].puntos[0].valor = null;
      delete conLibres.parametros[0].pruebas[0].puntos[1].valor;
      await abrirLaPlantilla(fixture, http, conLibres);

      const x1 = campo('Valor nominal del punto X1 (opcional)', parametro(0));

      expect(x1.value).toBe('');
      expect(campo('Valor nominal del punto X2 (opcional)', parametro(0)).value).toBe('');
      expect(campo('Valor nominal del punto X3 (opcional)', parametro(0)).value).toBe('30');
      expect(x1.getAttribute('aria-invalid')).not.toBe('true');
      expect(problemas()).toBe('');

      await pulsar(guardar());

      const peticion = http.expectOne({ method: 'PATCH', url: URL_PLANTILLA });
      const cuerpo = JSON.parse(JSON.stringify(peticion.request.body));

      expect(cuerpo.parametros[0].pruebas[0].puntos).toEqual([
        { emp: 0.5, empInterpolado: false },
        { emp: 0.5, empInterpolado: false },
        { valor: 30, emp: 0.75, empInterpolado: true },
      ]);
      peticion.flush(conLibres);
      await atenderRecargas(conLibres);

      // Guardar no rehace los puntos: el campo es el mismo y sigue en blanco.
      expect(campo('Valor nominal del punto X1 (opcional)', parametro(0))).toBe(x1);
      expect(x1.value).toBe('');
    });

    it('acepta la coma decimal y manda el numero', async () => {
      await abrirLaPlantilla(fixture, http);
      await escribir(campo('Valor nominal del punto X1 (opcional)', parametro(0)), '-0,5');
      await pulsar(guardar());

      const peticion = http.expectOne({ method: 'PATCH', url: URL_PLANTILLA });

      expect(peticion.request.body.parametros[0].pruebas[0].puntos[0].valor).toBe(-0.5);
      peticion.flush(PLANTILLA);
      await atenderRecargas();
    });

    it('un parametro nuevo nace con el nombre de su magnitud, sin identificador, y se guarda', async () => {
      await abrirLaPlantilla(fixture, http);
      await elegir(raiz().querySelector<HTMLSelectElement>('#unidadNueva')!, ID_KG);
      await pulsar(boton('Añadir'));

      expect(parametro(2).textContent).toContain('Parámetro 3 · Masa');
      // Con el punto en blanco todavia no se puede guardar.
      expect(guardar().disabled).toBe(true);
      expect(problemas()).toContain('«Masa»');

      await escribir(raiz().querySelector<HTMLInputElement>('#nombre-2')!, 'Masa 2');
      await escribir(campo('Valor nominal del punto X1 (opcional)', parametro(2)), '5');
      await escribir(campo('EMP del punto X1', parametro(2)), '0,1');
      await pulsar(guardar());

      const peticion = http.expectOne({ method: 'PATCH', url: URL_PLANTILLA });
      const nuevo = peticion.request.body.parametros[2];

      expect(nuevo.id).toBeUndefined();
      expect(nuevo.idUnidad).toBe(ID_KG);
      expect(nuevo.pruebas).toEqual([
        {
          forma: 'EXACTITUD',
          repeticiones: 1,
          carga: undefined,
          puntos: [{ valor: 5, posicion: undefined, emp: 0.1, empInterpolado: false }],
        },
      ]);
      // El servidor devuelve lo que se le mando: tres parametros, el nuevo ya con su identificador.
      const guardada = {
        ...PLANTILLA,
        parametros: [
          ...PLANTILLA.parametros,
          { ...PLANTILLA.parametros[1], id: 'par-nuevo', nombre: 'Masa 2', orden: 3 },
        ],
      };

      peticion.flush(guardada);
      await atenderRecargas(guardada);
    });

    it('quitar el ultimo parametro y guardar manda la lista vacia, que retira la plantilla', async () => {
      await abrirLaPlantilla(fixture, http);
      await pulsar(raiz().querySelectorAll<HTMLElement>('[data-quitar-parametro]')[1]);
      await pulsar(raiz().querySelectorAll<HTMLElement>('[data-quitar-parametro]')[0]);
      await pulsar(guardar());

      const peticion = http.expectOne({ method: 'PATCH', url: URL_PLANTILLA });

      expect(peticion.request.body.parametros).toEqual([]);
      expect(peticion.request.body.metodo).toBeUndefined();
      peticion.flush(PLANTILLA_VACIA);
      await atenderRecargas(PLANTILLA_VACIA);
      expect(raiz().querySelector('[data-sin-parametros]')).not.toBeNull();
    });

    it('un error del servidor se dice, con su causa, y el formulario conserva lo escrito', async () => {
      await abrirLaPlantilla(fixture, http);
      await escribir(campo('EMP del punto X1', parametro(0)), '0,9');
      await pulsar(guardar());

      http.expectOne({ method: 'PATCH', url: URL_PLANTILLA }).flush(
        {
          code: 'ERR_EQUIPMENT_007',
          message: 'Invalid equipment data',
          details: ['La repetibilidad de «Temperatura» lee entre 2 y 30 veces por punto'],
        },
        { status: 400, statusText: 'Bad Request' },
      );
      await asentar(fixture);

      const fallo = raiz().querySelector('[data-fallo]')!;

      expect(fallo.getAttribute('role')).toBe('alert');
      expect(fallo.textContent).toContain('Revise los datos del equipo.');
      expect(fallo.textContent).toContain('lee entre 2 y 30 veces por punto');
      expect(campo('EMP del punto X1', parametro(0)).value).toBe('0,9');
      expect(guardar().disabled).toBe(false);
    });

    it('ERR_EQUIPMENT_026, un parametro que ya no esta, se traduce', async () => {
      await abrirLaPlantilla(fixture, http);
      await pulsar(guardar());

      http
        .expectOne({ method: 'PATCH', url: URL_PLANTILLA })
        .flush(
          { code: 'ERR_EQUIPMENT_026', message: 'x', details: ['x'] },
          { status: 404, statusText: 'Not Found' },
        );
      await asentar(fixture);

      expect(raiz().querySelector('[data-fallo]')!.textContent).toContain(
        'Ese parámetro ya no está en la plantilla de calibración',
      );
    });
  });

  describe('pruebas de un parametro', () => {
    it('solo se ofrecen las formas que le faltan, una de cada una por parametro', async () => {
      await abrirLaPlantilla(fixture, http);

      // La temperatura ya tiene exactitud y repetibilidad: solo le falta posiciones.
      expect(
        [...parametro(0).querySelectorAll('button[data-forma]')].map((b) =>
          b.getAttribute('data-forma'),
        ),
      ).toEqual(['POSICIONES']);
      expect(parametro(0).querySelector('[data-anadir-prueba]')!.textContent).toContain(
        'Ya la tiene: una por parámetro',
      );
    });

    it('una prueba de posiciones nueva nace con dos posiciones y entra en su sitio de impresion', async () => {
      await abrirLaPlantilla(fixture, http);
      await pulsar(parametro(0).querySelector<HTMLElement>('button[data-forma="POSICIONES"]')!);

      expect(
        [...parametro(0).querySelectorAll('[data-prueba]')].map((p) =>
          p.getAttribute('data-prueba'),
        ),
      ).toEqual(['EXACTITUD', 'POSICIONES', 'REPETIBILIDAD']);
      expect(campo('Nombre de la posición 2', parametro(0))).not.toBeNull();
      expect(problemas()).toContain('necesita una carga mayor que cero');
    });

    it('la unica prueba de un parametro no se puede quitar', async () => {
      await abrirLaPlantilla(fixture, http);
      await pulsar(parametro(1).querySelector<HTMLElement>('[data-desplegar]')!);

      expect(parametro(1).querySelector('[data-quitar-prueba]')).toBeNull();
      expect(parametro(0).querySelectorAll('[data-quitar-prueba]').length).toBe(2);
    });
  });

  describe('cambiar la unidad de un parametro guardado', () => {
    it('avisa que se rehacen las pruebas y se quitan los patrones, y no deja elegir patrones', async () => {
      await abrirLaPlantilla(fixture, http);
      expect(parametro(0).querySelector('[data-aviso-unidad]')).toBeNull();

      await elegir(raiz().querySelector<HTMLSelectElement>('#unidad-0')!, 'uni-mmhg');

      const aviso = parametro(0).querySelector('[data-aviso-unidad]')!;

      expect(aviso.getAttribute('role')).toBe('status');
      expect(aviso.textContent).toContain('se rehacen');
      expect(aviso.textContent).toContain('se quitan sus patrones');
      expect(parametro(0).querySelector('[data-cambiar-patrones]')).toBeNull();

      // Y al volver a la unidad guardada el aviso se va.
      await elegir(raiz().querySelector<HTMLSelectElement>('#unidad-0')!, ID_CELSIUS);
      expect(parametro(0).querySelector('[data-aviso-unidad]')).toBeNull();
    });

    it('un parametro sin guardar no puede elegir patrones todavia', async () => {
      await abrirLaPlantilla(fixture, http);
      await elegir(raiz().querySelector<HTMLSelectElement>('#unidadNueva')!, ID_KG);
      await pulsar(boton('Añadir'));

      expect(parametro(2).querySelector('[data-patrones-admitidos]')!.textContent).toContain(
        'Guarde la plantilla para elegir los patrones',
      );
      expect(parametro(2).querySelector('[data-cambiar-patrones]')).toBeNull();
    });
  });

  describe('patrones admitidos de un parametro', () => {
    const abrirPatrones = async () => {
      await pulsar(parametro(0).querySelector<HTMLElement>('[data-cambiar-patrones]')!);
    };
    const casilla = (id: string) =>
      parametro(0).querySelector<HTMLInputElement>(`li[data-patron="${id}"] input`)!;

    it('ofrece los vigentes con su incertidumbre en la unidad, y marca los que no la declaran', async () => {
      await abrirLaPlantilla(fixture, http);
      await abrirPatrones();

      expect(casilla('pat2').checked).toBe(true);
      expect(casilla('pat1').checked).toBe(false);
      // El retirado que nadie eligio no se ofrece.
      expect(casilla('pat3')).toBeNull();
      // pat1 declara U en kg, no en °C: en este parametro no sirve para calibrar.
      expect(parametro(0).querySelector('li[data-patron="pat1"]')!.textContent).toContain(
        'sin incertidumbre en °C',
      );
      expect(parametro(0).querySelector('li[data-patron="pat2"]')!.textContent).toContain(
        'U 0,3 °C (k = 2)',
      );
    });

    it('Enter en «Buscar patrón» no envia la plantilla', async () => {
      await abrirLaPlantilla(fixture, http);
      await abrirPatrones();

      const filtro = parametro(0).querySelector<HTMLInputElement>('input[type="search"]')!;
      const enter = new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true });

      filtro.dispatchEvent(enter);
      await asentar(fixture);

      // La accion por omision de Enter en un campo es enviar el formulario que lo contiene.
      expect(enter.defaultPrevented).toBe(true);
      http.expectNone({ method: 'PATCH', url: URL_PLANTILLA });
    });

    it('guarda la lista entera de ese parametro y recarga', async () => {
      await abrirLaPlantilla(fixture, http);
      await abrirPatrones();
      expect(
        parametro(0).querySelector<HTMLButtonElement>('[data-guardar-patrones]')!.disabled,
      ).toBe(true);

      await pulsar(casilla('pat1'));
      await pulsar(parametro(0).querySelector<HTMLElement>('[data-guardar-patrones]')!);

      const peticion = http.expectOne({
        method: 'PATCH',
        url: URL_ASIGNAR_A_PARAMETRO(ID_PARAMETRO_TEMPERATURA),
      });

      expect([...peticion.request.body.patrones].sort()).toEqual(['pat1', 'pat2']);
      peticion.flush({ idParametro: ID_PARAMETRO_TEMPERATURA, patrones: ['pat1', 'pat2'] });
      await atenderRecargas();
      expect(parametro(0).querySelector('[data-panel-patrones]')).toBeNull();
    });

    it('quitar el ultimo manda la lista vacia, que los quita todos', async () => {
      await abrirLaPlantilla(fixture, http);
      await abrirPatrones();
      await pulsar(casilla('pat2'));
      await pulsar(parametro(0).querySelector<HTMLElement>('[data-guardar-patrones]')!);

      const peticion = http.expectOne({
        method: 'PATCH',
        url: URL_ASIGNAR_A_PARAMETRO(ID_PARAMETRO_TEMPERATURA),
      });

      expect(peticion.request.body).toEqual({ patrones: [] });
      peticion.flush({ idParametro: ID_PARAMETRO_TEMPERATURA, patrones: [] });
      await atenderRecargas();
    });

    it('un rechazo del servidor se dice dentro del panel y no lo cierra', async () => {
      await abrirLaPlantilla(fixture, http);
      await abrirPatrones();
      await pulsar(casilla('pat1'));
      await pulsar(parametro(0).querySelector<HTMLElement>('[data-guardar-patrones]')!);

      http
        .expectOne({ method: 'PATCH', url: URL_ASIGNAR_A_PARAMETRO(ID_PARAMETRO_TEMPERATURA) })
        .flush(
          { code: 'ERR_EQUIPMENT_026', message: 'x', details: ['x'] },
          { status: 404, statusText: 'Not Found' },
        );
      await asentar(fixture);

      const panel = parametro(0).querySelector('[data-panel-patrones]')!;

      expect(panel.querySelector('[role="alert"]')!.textContent).toContain('ya no está');
    });
  });

  describe('lo que oye quien lee la pantalla con voz', () => {
    it('cada «Desplegar» o «Plegar» dice a que parametro se refiere, y lo que controla existe plegado o no', async () => {
      await abrirLaPlantilla(fixture, http);

      const botones = raiz().querySelectorAll<HTMLElement>('[data-desplegar]');
      const nombres = [...botones].map((b) => b.getAttribute('aria-label'));

      // El primero esta desplegado y el segundo plegado: nombres distintos entre si y con su palabra visible.
      expect(nombres).toEqual([
        'Plegar el parámetro 1, Temperatura',
        'Desplegar el parámetro 2, Masa',
      ]);
      expect(botones[0].textContent!.trim()).toBe('Plegar');
      expect(botones[1].textContent!.trim()).toBe('Desplegar');
      for (const boton of botones) {
        expect(
          raiz().querySelector(`#${boton.getAttribute('aria-controls')}`),
          boton.outerHTML,
        ).not.toBeNull();
      }
    });

    it('«Lecturas por punto» se marca invalido si no es un entero entre 2 y 30, no si es un decimal valido', async () => {
      await abrirLaPlantilla(fixture, http);
      const lecturas = campo('Lecturas por punto', parametro(0));

      for (const [texto, invalido] of [
        ['10', 'false'],
        ['2,5', 'true'],
        ['1', 'true'],
        ['31', 'true'],
        ['', 'true'],
        ['30', 'false'],
      ] as const) {
        await escribir(lecturas, texto);
        expect(lecturas.getAttribute('aria-invalid'), `«${texto}»`).toBe(invalido);
      }
    });

    it('el plato no dice que dibuja mas posiciones de las que dibuja', async () => {
      await abrirLaPlantilla(fixture, http);
      await pulsar(parametro(1).querySelector<HTMLElement>('[data-desplegar]')!);
      const plato = () => parametro(1).querySelector('[role="img"]')!.getAttribute('aria-label');

      for (let i = 0; i < 3; i += 1) {
        await pulsar(parametro(1).querySelector<HTMLElement>('[data-anadir-punto]')!);
      }
      expect(plato()).toBe('Plato visto desde arriba con 5 posiciones');
      await pulsar(parametro(1).querySelector<HTMLElement>('[data-anadir-punto]')!);
      expect(plato()).toBe('Plato visto desde arriba: se dibujan las primeras 5 de 6 posiciones');
    });

    it('lo que falta no se anuncia entero en cada tecla: solo la cuenta, y la lista no es un aviso vivo', async () => {
      await abrirLaPlantilla(fixture, http);
      const aviso = () => raiz().querySelector('[data-aviso-de-faltas]')!;

      expect(aviso().getAttribute('role')).toBe('status');
      expect(aviso().textContent).toContain('Todo listo para guardar');

      await escribir(campo('EMP del punto X1', parametro(0)), '0');
      expect(raiz().querySelector('[data-problemas]')!.getAttribute('role')).toBeNull();
      expect(aviso().textContent).toContain('Para guardar falta 1 cosa.');

      // Otra tecla en el mismo campo no cambia la cuenta, y por tanto no cambia lo que se anuncia.
      const texto = aviso().textContent;

      await escribir(campo('EMP del punto X1', parametro(0)), '00');
      expect(aviso().textContent).toBe(texto);
    });

    it('el asterisco de las cabeceras de una tabla no se lee', async () => {
      await abrirLaPlantilla(fixture, http);
      await pulsar(parametro(1).querySelector<HTMLElement>('[data-desplegar]')!);

      const cabeceras = raiz().querySelectorAll('th');

      expect(cabeceras.length).toBeGreaterThan(0);
      for (const th of cabeceras) {
        const copia = th.cloneNode(true) as HTMLElement;

        copia.querySelectorAll('[aria-hidden="true"]').forEach((e) => e.remove());
        expect(copia.textContent, th.outerHTML).not.toContain('*');
      }
    });
  });

  describe('guardar un tipo no recarga los de los demas', () => {
    it('solo se invalida lo que cuelga de ese tipo', async () => {
      const cache = TestBed.inject(QueryClient);

      cache.setQueryDefaults(['plantilla-de-calibracion'], { gcTime: Infinity });
      cache.setQueryData(['plantilla-de-calibracion', 'otro-tipo', 'plantilla'], PLANTILLA);
      await abrirLaPlantilla(fixture, http);
      await pulsar(guardar());
      http.expectOne({ method: 'PATCH', url: URL_PLANTILLA }).flush(PLANTILLA);
      await atenderRecargas();

      expect(
        cache.getQueryState(['plantilla-de-calibracion', 'otro-tipo', 'plantilla'])!.isInvalidated,
      ).toBe(false);
    });
  });

  describe('la autoridad de la ruta', () => {
    it('la pagina exige equipment.write, la que el backend pide para declarar la plantilla', () => {
      // El mismo criterio que autoridades.spec: se lee el fuente de las rutas. La existencia de la
      // autoridad en el realm la comprueba esa otra prueba para toda ruta que la nombre.
      const rutas = readFileSync(resolve(process.cwd(), 'src/app/app.routes.ts'), 'utf8');
      const bloque = rutas.slice(rutas.indexOf("path: 'catalogo/tipos/:id/calibracion'"));
      const hasta = bloque.indexOf('},');

      expect(bloque.slice(0, hasta)).toContain("requiereAutoridad('equipment.write')");
    });
  });
});

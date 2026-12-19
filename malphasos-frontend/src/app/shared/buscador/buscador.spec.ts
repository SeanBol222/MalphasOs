import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { instalarAlmacenamiento } from '../../../testing/almacenamiento';
import { anotarEnHistorial } from './historial';
import { Buscador, Opcion } from './buscador';

const PAISES: Opcion[] = [
  { id: 'co', etiqueta: 'Colombia' },
  { id: 'pe', etiqueta: 'Perú' },
  { id: 'mx', etiqueta: 'México' },
  { id: 'es', etiqueta: 'España' },
];

@Component({
  selector: 'app-anfitrion-opcional',
  imports: [ReactiveFormsModule, Buscador],
  template: `
    <app-buscador
      [formControl]="control"
      campo="paisOpcional"
      etiqueta="País"
      historial="pais"
      [opciones]="PAISES"
      [opcional]="true"
    />
  `,
})
class AnfitrionOpcional {
  readonly control = new FormControl('', { nonNullable: true });
  protected readonly PAISES = PAISES;
}

@Component({
  selector: 'app-anfitrion-estricto',
  imports: [ReactiveFormsModule, Buscador],
  template: `
    <app-buscador
      [formControl]="control"
      campo="paisEstricto"
      etiqueta="País"
      historial="pais"
      [opciones]="PAISES"
      [opcional]="true"
      [rechazaSinCoincidencia]="estricto()"
    />
  `,
})
class AnfitrionEstricto {
  readonly control = new FormControl('', { nonNullable: true });
  readonly estricto = signal(true);
  protected readonly PAISES = PAISES;
}

@Component({
  selector: 'app-anfitrion',
  imports: [ReactiveFormsModule, Buscador],
  template: `
    <app-buscador
      [formControl]="control"
      campo="pais"
      etiqueta="País"
      historial="pais"
      [opciones]="opciones()"
    />
  `,
})
class Anfitrion {
  readonly control = new FormControl('', { nonNullable: true, validators: [Validators.required] });
  readonly opciones = signal<readonly Opcion[]>(PAISES);
}

@Component({
  selector: 'app-anfitrion-todas',
  imports: [ReactiveFormsModule, Buscador],
  template: `
    <app-buscador
      [formControl]="control"
      campo="paisTodas"
      etiqueta="País"
      historial="pais"
      [opciones]="PAISES"
      [todasAlAbrir]="true"
    />
  `,
})
class AnfitrionTodas {
  readonly control = new FormControl('', { nonNullable: true });
  protected readonly PAISES = PAISES;
}

const TIPOS: Opcion[] = [
  { id: 'gancho', etiqueta: 'Báscula de gancho', detalle: 'sin calibración' },
  {
    id: 'analoga',
    etiqueta: 'Báscula análoga de piso',
    detalle: 'hoy en «Báscula análoga»: ',
    detalleFuerte: 'se movería aquí',
  },
  {
    id: 'bebe',
    etiqueta: 'Báscula pesa bebé digital',
    detalle: 'tiene 2 reportes de calibración abiertos',
    desactivada: true,
  },
];

@Component({
  selector: 'app-anfitrion-con-detalle',
  imports: [ReactiveFormsModule, Buscador],
  template: `
    <app-buscador
      [formControl]="control"
      campo="tipo"
      etiqueta="Añadir un tipo de equipo"
      historial="tipos-de-prueba"
      [opciones]="TIPOS"
      [opcional]="true"
      [lupa]="true"
      [rotularRecientes]="true"
      ayuda="Busca sin tildes y sin mayúsculas entre los 3 tipos de equipo."
      (elegida)="elegidas.push($event.id)"
    />
  `,
})
class AnfitrionConDetalle {
  readonly control = new FormControl('', { nonNullable: true });
  readonly elegidas: string[] = [];
  protected readonly TIPOS = TIPOS;
}

describe('Campo de búsqueda', () => {
  let fixture: ComponentFixture<Anfitrion>;
  let desinstalar: () => void;

  beforeEach(() => {
    desinstalar = instalarAlmacenamiento();
    TestBed.configureTestingModule({});
    fixture = TestBed.createComponent(Anfitrion);
    fixture.detectChanges();
  });

  const raiz = () => fixture.nativeElement as HTMLElement;
  const texto = () => raiz().textContent ?? '';
  const entrada = () => raiz().querySelector<HTMLInputElement>('#pais')!;
  const sugerencias = () =>
    [...raiz().querySelectorAll('#pais-lista [role="option"]')].map((o) => o.textContent?.trim());

  function enfocar(): void {
    entrada().dispatchEvent(new Event('focus'));
    fixture.detectChanges();
  }

  function escribir(valor: string): void {
    enfocar();
    entrada().value = valor;
    entrada().dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  function teclear(key: string): void {
    entrada().dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true }));
    fixture.detectChanges();
  }

  describe('Con todasAlAbrir (2026-11-20)', () => {
    it('al abrirlo sin escribir ofrece el catálogo entero, y al escribir filtra como siempre', () => {
      const conTodas = TestBed.createComponent(AnfitrionTodas);
      conTodas.detectChanges();
      const raizTodas = conTodas.nativeElement as HTMLElement;
      const campo = raizTodas.querySelector<HTMLInputElement>('#paisTodas')!;
      const ofrecidas = () =>
        [...raizTodas.querySelectorAll('#paisTodas-lista [role="option"]')].map((o) =>
          o.textContent?.trim(),
        );

      campo.dispatchEvent(new Event('focus'));
      conTodas.detectChanges();
      expect(ofrecidas()).toEqual(['Colombia', 'Perú', 'México', 'España']);

      campo.value = 'peru';
      campo.dispatchEvent(new Event('input'));
      conTodas.detectChanges();
      expect(ofrecidas()).toEqual(['Perú']);
    });
  });

  describe('Desactivado por el formulario (2026-11-20)', () => {
    it('no deja escribir, y si tenía la lista abierta la cierra', () => {
      escribir('colo');
      expect(sugerencias()).toEqual(['Colombia']);

      fixture.componentInstance.control.disable();
      fixture.detectChanges();

      expect(entrada().disabled).toBe(true);
      expect(sugerencias()).toEqual([]);

      fixture.componentInstance.control.enable();
      fixture.detectChanges();
      expect(entrada().disabled).toBe(false);
    });
  });

  describe('Lo usado hace poco, sin pedir el rótulo (como en main, 2026-12-14)', () => {
    it('no lleva rótulo ni nombre de lista, y la lista conserva su altura', () => {
      anotarEnHistorial('pais', 'co');
      enfocar();

      expect(sugerencias()).toEqual(['Colombia']);
      expect(raiz().querySelector('[data-recientes]')).toBeNull();
      const lista = raiz().querySelector('#pais-lista')!;
      expect(lista.getAttribute('aria-label')).toBeNull();
      expect(lista.classList).toContain('max-h-32');
      expect(lista.classList).not.toContain('max-h-64');
      expect(lista.classList).toContain('absolute');
    });
  });

  describe('Qué ofrece', () => {
    it('sin escribir nada no ofrece el catálogo entero', () => {
      // Es el motivo de todo el componente: abrir un desplegable de 249 paises no ayuda a nadie.
      enfocar();

      expect(sugerencias()).toEqual([]);
      expect(texto()).toContain('Escriba para buscar');
    });

    it('al escribir, busca en todo el catálogo', () => {
      escribir('es');

      // España por el principio y México por dentro: se busca por trozo, no por prefijo.
      expect(sugerencias()).toEqual(['España']);
    });

    it('busca sin tildes y sin mayúsculas', () => {
      // Quien teclea en un telefono no pone tildes, y no encontrar Perú por eso es la queja mas
      // segura de este tipo de campo.
      escribir('PERU');

      expect(sugerencias()).toEqual(['Perú']);
    });

    it('sin escribir nada, ofrece lo ya elegido antes y en orden de uso', () => {
      anotarEnHistorial('pais', 'pe');
      anotarEnHistorial('pais', 'mx');
      fixture = TestBed.createComponent(Anfitrion);
      fixture.detectChanges();
      enfocar();

      expect(sugerencias()).toEqual(['México', 'Perú']);
    });

    it('lo que ya no está en el catálogo no vuelve por el historial', () => {
      // Una opcion retirada sigue en el almacenamiento del navegador, y ofrecerla daria un error al
      // guardar que nadie sabria explicar.
      anotarEnHistorial('pais', 'xx');
      fixture = TestBed.createComponent(Anfitrion);
      fixture.detectChanges();
      enfocar();

      expect(sugerencias()).toEqual([]);
    });
  });

  describe('Qué le pasa al formulario', () => {
    it('elegir una sugerencia guarda el identificador, no el nombre', () => {
      escribir('col');
      raiz()
        .querySelector('#pais-lista [role="option"]')!
        .dispatchEvent(new MouseEvent('mousedown'));
      fixture.detectChanges();

      expect(fixture.componentInstance.control.value).toBe('co');
      expect(entrada().value).toBe('Colombia');
    });

    it('un nombre a medias deja el formulario sin valor', () => {
      // Sin esto, «Colom» pasaria por bueno y el backend responderia que el pais no existe.
      escribir('Colom');

      expect(fixture.componentInstance.control.value).toBe('');
      expect(fixture.componentInstance.control.invalid).toBe(true);
    });

    it('un nombre exacto vale aunque no se pulse la sugerencia', () => {
      // Quien teclea el nombre completo y sigue al campo siguiente espera que cuente.
      escribir('méxico');

      expect(fixture.componentInstance.control.value).toBe('mx');
    });

    it('un nombre que no existe se dice, y no se guarda nada', () => {
      escribir('Wakanda');

      expect(sugerencias()).toEqual([]);
      expect(texto()).toContain('No hay ninguna opción con ese nombre');
      expect(fixture.componentInstance.control.value).toBe('');
    });

    it('un valor que llega desde el formulario se muestra por su nombre', () => {
      // Es el caso de una pantalla de edicion: el identificador llega antes que el catalogo.
      fixture.componentInstance.control.setValue('es');
      fixture.detectChanges();

      expect(entrada().value).toBe('España');
    });

    it('y si el catálogo llega después, el nombre aparece igual', () => {
      const tardio = TestBed.createComponent(Anfitrion);
      tardio.componentInstance.opciones.set([]);
      tardio.componentInstance.control.setValue('co');
      tardio.detectChanges();

      expect(tardio.nativeElement.querySelector('#pais').value).toBe('');

      tardio.componentInstance.opciones.set(PAISES);
      tardio.detectChanges();

      expect(tardio.nativeElement.querySelector('#pais').value).toBe('Colombia');
    });
  });

  describe('Se maneja con el teclado, no solo con el ratón', () => {
    it('las flechas recorren las sugerencias y Enter elige', () => {
      escribir('a');
      teclear('ArrowDown');
      teclear('ArrowDown');
      const segunda = sugerencias()[1];
      teclear('Enter');

      expect(entrada().value).toBe(segunda);
      expect(fixture.componentInstance.control.value).not.toBe('');
    });

    it('la opción activa se trae a la vista dentro de la lista, sin mover el foco ni la página (QA, 2026-12-18)', async () => {
      fixture.componentInstance.opciones.set(
        ['Alemania', 'Argentina', 'Australia', 'Austria', 'Bolivia', 'Canadá'].map((etiqueta) => ({
          id: etiqueta,
          etiqueta,
        })),
      );
      escribir('a');
      entrada().focus();
      const lista = raiz().querySelector<HTMLElement>('#pais-lista')!;
      const opciones = [...lista.querySelectorAll<HTMLElement>('[role="option"]')];
      // Una lista de 80 px de alto con opciones de 44: caben menos de dos.
      Object.defineProperty(lista, 'clientHeight', { value: 80, configurable: true });
      lista.getBoundingClientRect = () => ({ top: 100 }) as DOMRect;
      opciones.forEach((opcion, i) => {
        Object.defineProperty(opcion, 'offsetHeight', { value: 44, configurable: true });
        opcion.getBoundingClientRect = () => ({ top: 100 + i * 44 - lista.scrollTop }) as DOMRect;
      });
      const pagina = vi.spyOn(window, 'scrollTo').mockImplementation(() => undefined);

      try {
        teclear('ArrowDown');
        teclear('ArrowDown');
        teclear('ArrowDown');
        await new Promise((r) => setTimeout(r));
        fixture.detectChanges();

        // La tercera (índice 2) empieza en 88 y acaba en 132: se desliza 52 para que se vea entera.
        expect(lista.scrollTop).toBe(52);
        expect(document.activeElement).toBe(entrada());
        expect(pagina).not.toHaveBeenCalled();

        // Y al subir, la que queda por encima vuelve a la vista.
        teclear('ArrowUp');
        teclear('ArrowUp');
        await new Promise((r) => setTimeout(r));
        fixture.detectChanges();
        expect(lista.scrollTop).toBe(0);
      } finally {
        pagina.mockRestore();
      }
    });

    it('Escape cierra la lista sin elegir', () => {
      escribir('co');

      expect(sugerencias().length).toBeGreaterThan(0);

      teclear('Escape');

      expect(sugerencias()).toEqual([]);
      expect(fixture.componentInstance.control.value).toBe('');
    });

    it('Escape que cierra una lista abierta no sube: la ventana que lo contiene no se cierra (2026-12-18)', () => {
      const arriba = vi.fn();
      raiz().addEventListener('keydown', arriba);
      escribir('co');

      expect(entrada().getAttribute('aria-expanded')).toBe('true');
      teclear('Escape');
      expect(arriba).not.toHaveBeenCalled();

      // Con la lista ya cerrada, Escape sigue su camino.
      expect(entrada().getAttribute('aria-expanded')).toBe('false');
      teclear('Escape');
      expect(arriba).toHaveBeenCalledTimes(1);
      raiz().removeEventListener('keydown', arriba);
    });
  });

  describe('Lo que WCAG exige y no se ve', () => {
    it('es un combobox y dice si está desplegado', () => {
      expect(entrada().getAttribute('role')).toBe('combobox');
      expect(entrada().getAttribute('aria-expanded')).toBe('false');

      escribir('co');

      expect(entrada().getAttribute('aria-expanded')).toBe('true');
      expect(entrada().getAttribute('aria-controls')).toBe('pais-lista');
    });

    it('la opción resaltada se anuncia con aria-activedescendant', () => {
      // Sin esto, quien no ve la pantalla no se entera de por dónde va la selección.
      escribir('a');
      teclear('ArrowDown');

      expect(entrada().getAttribute('aria-activedescendant')).toBe('pais-opcion-0');
      expect(raiz().querySelector('#pais-opcion-0')!.getAttribute('aria-selected')).toBe('true');
    });

    it('la etiqueta está asociada al campo y el error, vinculado', () => {
      expect(raiz().querySelector('label[for="pais"]')).toBeTruthy();

      escribir('Wakanda');

      expect(entrada().getAttribute('aria-invalid')).toBe('true');
      expect(raiz().querySelector(`#${entrada().getAttribute('aria-describedby')}`)).toBeTruthy();
    });

    it('un campo obligatorio lleva asterisco y lo dice al lector de pantalla', () => {
      // El asterisco es la convencion visual; aria-required es lo que un lector anuncia. Solo lo
      // primero dejaria la informacion en un simbolo que no se puede oir.
      expect(raiz().querySelector('label[for="pais"]')!.textContent).toContain('*');
      expect(entrada().getAttribute('aria-required')).toBe('true');
    });

    it('el campo respeta el área táctil mínima', () => {
      expect(entrada().className).toContain('min-h-tactil');
    });
  });

  describe('Un campo opcional', () => {
    it('no lleva asterisco ni dice "opcional": lo que se marca es lo obligatorio', async () => {
      // Se invirtio la convencion el 2026-09-26: antes cada campo opcional lo decia, y en un
      // formulario con tres opcionales eso son tres lineas de ruido.
      const opcional = TestBed.createComponent(AnfitrionOpcional);
      opcional.detectChanges();

      const raizOpcional = opcional.nativeElement as HTMLElement;

      expect(raizOpcional.querySelector('label[for="paisOpcional"]')!.textContent).not.toContain('*');
      expect(raizOpcional.textContent).not.toContain('Opcional');
      expect(raizOpcional.querySelector('#paisOpcional')!.getAttribute('aria-required')).toBeNull();
    });
  });

  afterEach(() => {
    localStorage.clear();
    desinstalar();
  });

  describe('Un campo opcional que rechaza lo que no existe (2026-10-26)', () => {
    let estricto: ComponentFixture<AnfitrionEstricto>;

    function escribirEn(valor: string): void {
      const campo = (estricto.nativeElement as HTMLElement).querySelector<HTMLInputElement>(
        '#paisEstricto',
      )!;
      campo.dispatchEvent(new Event('focus'));
      campo.value = valor;
      campo.dispatchEvent(new Event('input'));
      estricto.detectChanges();
    }

    beforeEach(() => {
      estricto = TestBed.createComponent(AnfitrionEstricto);
      estricto.detectChanges();
    });

    it('vacío vale: sigue siendo opcional', () => {
      expect(estricto.componentInstance.control.valid).toBe(true);
    });

    it('un texto que no es ninguna opción deja el control inválido', () => {
      escribirEn('Wakanda');

      expect(estricto.componentInstance.control.errors).toEqual({ sinCoincidencias: true });
    });

    it('un nombre exacto vale', () => {
      escribirEn('Perú');

      expect(estricto.componentInstance.control.valid).toBe(true);
      expect(estricto.componentInstance.control.value).toBe('pe');
    });

    it('sin pedirlo, lo que no existe se queda vacío y válido, como el país de un cliente', () => {
      estricto.componentInstance.estricto.set(false);
      estricto.detectChanges();
      escribirEn('Wakanda');

      expect(estricto.componentInstance.control.valid).toBe(true);
    });
  });

  describe('Con detalle, opciones apagadas, lupa y ayuda (2026-12-14, los tipos de una calibración)', () => {
    let conDetalle: ComponentFixture<AnfitrionConDetalle>;

    beforeEach(() => {
      conDetalle = TestBed.createComponent(AnfitrionConDetalle);
      conDetalle.detectChanges();
    });

    const raizDetalle = () => conDetalle.nativeElement as HTMLElement;
    const campo = () => raizDetalle().querySelector<HTMLInputElement>('#tipo')!;
    const opciones = () => [...raizDetalle().querySelectorAll<HTMLElement>('#tipo-lista [role="option"]')];

    function escribirEn(valor: string): void {
      campo().dispatchEvent(new Event('focus'));
      campo().value = valor;
      campo().dispatchEvent(new Event('input'));
      conDetalle.detectChanges();
    }

    it('cada opción dice su situación detrás del nombre, en negrita lo que pasaría', () => {
      escribirEn('bascula');

      expect(opciones().map((o) => o.textContent!.replace(/\s+/g, ' ').trim())).toEqual([
        'Báscula de gancho · sin calibración',
        'Báscula análoga de piso · hoy en «Báscula análoga»: se movería aquí',
        'Báscula pesa bebé digital · tiene 2 reportes de calibración abiertos',
      ]);
      expect(opciones()[1].querySelector('span b')!.textContent).toBe('se movería aquí');
    });

    it('«elegida» sale al elegir con el ratón o con Enter, nunca al escribir un nombre exacto', () => {
      escribirEn('Báscula de gancho');

      expect(conDetalle.componentInstance.control.value).toBe('gancho');
      expect(conDetalle.componentInstance.elegidas).toEqual([]);

      opciones()[0].dispatchEvent(new MouseEvent('mousedown'));
      conDetalle.detectChanges();
      expect(conDetalle.componentInstance.elegidas).toEqual(['gancho']);

      escribirEn('analoga');
      campo().dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true }));
      campo().dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
      conDetalle.detectChanges();
      expect(conDetalle.componentInstance.elegidas).toEqual(['gancho', 'analoga']);
    });

    it('una opción apagada se ve, se anuncia como apagada y no se elige', () => {
      escribirEn('bebe');
      const apagada = opciones()[0];

      expect(apagada.getAttribute('aria-disabled')).toBe('true');
      apagada.dispatchEvent(new MouseEvent('mousedown'));
      conDetalle.detectChanges();

      expect(conDetalle.componentInstance.control.value).toBe('');
      expect(opciones().length).toBe(1);
    });

    it('escribir el nombre exacto de una opción apagada tampoco la elige', () => {
      escribirEn('Báscula pesa bebé digital');

      expect(conDetalle.componentInstance.control.value).toBe('');
      expect(conDetalle.componentInstance.elegidas).toEqual([]);
    });

    it('sin escribir ofrece lo usado hace poco, con su rótulo', () => {
      anotarEnHistorial('tipos-de-prueba', 'gancho');
      campo().dispatchEvent(new Event('focus'));
      conDetalle.detectChanges();

      expect(raizDetalle().querySelector('[data-recientes]')!.textContent!.trim()).toBe(
        'Usados hace poco',
      );
      expect(raizDetalle().querySelector('#tipo-lista')!.getAttribute('aria-label')).toBe(
        'Usados hace poco',
      );
      expect(opciones().length).toBe(1);

      // Al escribir ya no son los recientes: son las coincidencias.
      escribirEn('bascula');
      expect(raizDetalle().querySelector('[data-recientes]')).toBeNull();
    });

    it('la ayuda va bajo el campo y lo describe; la lupa es solo dibujo', () => {
      const ayuda = raizDetalle().querySelector('[data-ayuda]')!;

      expect(ayuda.textContent!.trim()).toBe(
        'Busca sin tildes y sin mayúsculas entre los 3 tipos de equipo.',
      );
      expect(campo().getAttribute('aria-describedby')).toBe(ayuda.id);
      expect(raizDetalle().querySelector('[data-lupa]')!.getAttribute('aria-hidden')).toBe('true');
      // Lo escrito que no casa se dice además, sin quitar la ayuda.
      escribirEn('wakanda');
      expect(campo().getAttribute('aria-describedby')).toBe('tipo-aviso tipo-ayuda');
    });
  });
});

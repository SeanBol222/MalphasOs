import { esperarPieAlFondo, pieDeTinta } from './pie-de-ventana';

/**
 * El ayudante de los pies no puede dar por bueno un pie roto (revisión de código, 2026-12-18): se prueba
 * sobre un pie de mentira, con lo mínimo para que esté bien, y se le estropea una cosa cada vez.
 */
describe('El ayudante de los pies de las ventanas', () => {
  let raiz: HTMLElement;

  beforeEach(() => {
    raiz = document.createElement('div');
    raiz.innerHTML = `
      <div role="dialog">
        <div class="flex min-h-0 flex-1 flex-col">
          <div class="min-h-0 flex-1 overflow-y-auto"><p>Lo de dentro</p></div>
          <div class="pie-de-ventana flex justify-end">
            <button class="boton-claro min-h-tactil" type="button">Cancelar</button>
            <button class="boton-fuerte min-h-tactil" type="button">Guardar</button>
          </div>
        </div>
      </div>`;
    document.body.append(raiz);
  });

  afterEach(() => raiz.remove());

  const pie = () => raiz.querySelector<HTMLElement>('.pie-de-ventana')!;
  const boton = (texto: string) =>
    [...raiz.querySelectorAll('button')].find((b) => b.textContent === texto)!;

  it('da por bueno el pie bien hecho', () => {
    expect(() => pieDeTinta(raiz, 'Guardar')).not.toThrow();
    expect(() => esperarPieAlFondo(pie())).not.toThrow();
  });

  it.each(['flex-1', 'max-sm:flex-1', 'grow', 'basis-1/2', 'w-1/2', 'shrink-0'])(
    'rechaza que un botón reparta el ancho a mano: %s',
    (clase) => {
      boton('Guardar').classList.add(clase);

      expect(() => pieDeTinta(raiz, 'Guardar')).toThrow();
    },
  );

  it.each(['grid', 'max-sm:grid-cols-2', 'max-md:[&>*]:flex-1'])(
    'rechaza que el pie reparta el ancho de sus botones a mano: %s',
    (clase) => {
      pie().classList.add(clase);

      expect(() => pieDeTinta(raiz, 'Guardar')).toThrow();
    },
  );

  it.each(['text-red-500', 'text-[#ff0000]', 'bg-white', 'hover:text-ink', 'text-current'])(
    'rechaza un color escrito a mano en un botón: %s',
    (clase) => {
      boton('Cancelar').classList.add(clase);

      expect(() => pieDeTinta(raiz, 'Guardar')).toThrow();
    },
  );

  it('acepta las utilidades de letra que no son de color', () => {
    boton('Cancelar').classList.add('text-sm', 'text-left', 'w-full');

    expect(() => pieDeTinta(raiz, 'Guardar')).not.toThrow();
  });

  it.each(['overflow-auto', 'overflow-scroll', 'overflow-y-scroll'])(
    'reconoce como desplazable %s: un pie dentro de eso no está fuera',
    (clase) => {
      const columna = pie().parentElement!;
      columna.classList.add(clase);

      expect(() => esperarPieAlFondo(pie())).toThrow();
    },
  );
});

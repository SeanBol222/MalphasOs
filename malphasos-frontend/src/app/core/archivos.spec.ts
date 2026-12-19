import { tamanoDeArchivo } from './archivos';

/** El tamaño de un archivo, en Importar datos y en el certificado de un patrón. */
describe('El tamaño de un archivo', () => {
  it('el tamaño de un archivo cambia de unidad justo en 1024 y en 1024 × 1024', () => {
    expect(tamanoDeArchivo(0)).toBe('0 B');
    expect(tamanoDeArchivo(1023)).toBe('1.023 B');
    expect(tamanoDeArchivo(1024)).toBe('1 KB');
    expect(tamanoDeArchivo(1536)).toBe('1,5 KB');
    expect(tamanoDeArchivo(1024 * 1024)).toBe('1 MB');
    expect(tamanoDeArchivo(250 * 1024 * 1024)).toBe('250 MB');
  });

  it('el tamaño de un archivo, con coma decimal', () => {
    expect(tamanoDeArchivo(900)).toBe('900 B');
    expect(tamanoDeArchivo(512 * 1024)).toBe('512 KB');
    expect(tamanoDeArchivo(8.4 * 1024 * 1024)).toBe('8,4 MB');
    // En el borde, la unidad la decide lo que se escribe, ya redondeado.
    expect(tamanoDeArchivo(1048575)).toBe('1 MB');
    expect(tamanoDeArchivo(1023)).toBe('1.023 B');
    expect(tamanoDeArchivo(1024 * 1023.94)).toBe('1.023,9 KB');
  });
});

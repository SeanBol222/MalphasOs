import { HttpErrorResponse } from '@angular/common/http';
import { codigoDe, detallesDe, rechazadoPorElServidor, traducirError } from './traducir';
import { MENSAJE_DE_RESPALDO } from './catalogos';

/** Un fallo con la forma exacta en que el backend devuelve sus errores. */
function fallo(code: string | undefined, details: string[] = [], status = 400): HttpErrorResponse {
  return new HttpErrorResponse({
    status,
    error: { code, message: 'Invalid client data', details, timestamp: '2026-09-13T00:00:00' },
  });
}

describe('Traducir errores del API', () => {
  it.each([
    ['ERR_CLIENT_001', 'Ese cliente no existe o fue retirado.'],
    ['ERR_CLIENT_005', 'Revise los datos del formulario.'],
    ['ERR_CLIENT_006', 'Esa ciudad no existe.'],
  ])('%s se convierte en una frase que una persona lee', (codigo, esperado) => {
    expect(traducirError(fallo(codigo))).toBe(esperado);
  });

  it('los errores de las calibraciones dicen «calibración», que es lo que la pantalla llama así (V75)', () => {
    expect(traducirError(fallo('ERR_EQUIPMENT_026'))).toBe(
      'Ese parámetro ya no está en la calibración. Recargue la página y vuelva a intentarlo.',
    );
  });

  it('el de un parámetro que dejó la calibración de un reporte también dice «calibración»', () => {
    expect(traducirError(fallo('ERR_SERVICE_REPORT_013'))).toBe(
      'Ese parámetro ya no está en la calibración del tipo. Vuelva a abrir el reporte.',
    );
  });

  it('el de la unidad de un parámetro nombra la calibración del catálogo, no la del reporte', () => {
    expect(traducirError(fallo('ERR_SERVICE_REPORT_014'))).toBe(
      'La unidad de un parámetro de la calibración del catálogo ya no está en el catálogo: hay que corregir la calibración del catálogo.',
    );
  });

  it('los demás códigos nuevos de la calibración y del patrón tienen su frase', () => {
    expect(traducirError(fallo('ERR_EQUIPMENT_027', [], 404))).toBe('Esa calibración no existe.');
    expect(traducirError(fallo('ERR_SERVICE_REPORT_009', [], 404))).toBe(
      'Ese equipo patrón no existe o fue retirado del catálogo.',
    );
    expect(traducirError(fallo('ERR_SERVICE_REPORT_012', [], 409))).toContain(
      'un reporte de calibración no lleva lecturas de verificación',
    );
  });

  it('los de cerrar un área con equipos y pasarlos a otra tienen su frase (2026-12-18)', () => {
    expect(traducirError(fallo('ERR_CLIENT_012', [], 409))).toBe(
      'Esa área tiene equipos activos. Páselos a otra área antes de cerrarla.',
    );
    expect(traducirError(fallo('ERR_EQUIPMENT_021', [], 409))).toBe(
      'Ese equipo está en una orden sin ejecutar: no se puede pasar a otra área.',
    );
  });

  it('distingue "no existe" de "datos invalidos", que es lo que el backend se molesto en separar', () => {
    // Fundirlos en un "ha ocurrido un error" tiraria a la basura esa decision del servidor.
    expect(traducirError(fallo('ERR_CLIENT_001'))).not.toBe(traducirError(fallo('ERR_CLIENT_005')));
  });

  it('prefiere el catalogo al mensaje del servidor, que viene en ingles y es para quien programa', () => {
    expect(traducirError(fallo('ERR_CLIENT_005'))).not.toContain('Invalid');
  });

  it.each([
    ['un codigo desconocido', fallo('ERR_CLIENT_999')],
    ['un fallo sin codigo', fallo(undefined)],
    ['algo que no es una respuesta HTTP', new Error('se cayo la red')],
  ])('%s no deja la pantalla muda', (_caso, entrada) => {
    // Devolver cadena vacia dejaria una pantalla que falla sin explicar nada.
    expect(traducirError(entrada)).toBe(MENSAJE_DE_RESPALDO);
  });

  it('los detalles del backend viajan aparte del mensaje', () => {
    // El mensaje tiene que valer por si solo; el detalle dice que campo fallo.
    expect(detallesDe(fallo('ERR_CLIENT_005', ['El documento es obligatorio']))).toEqual([
      'El documento es obligatorio',
    ]);
    expect(detallesDe(new Error('nada'))).toEqual([]);
  });
});

describe('Leer un fallo del API (2026-12-18)', () => {
  it('codigoDe da el código del API, o nada si no es un fallo del API o no lo trae', () => {
    expect(codigoDe(fallo('ERR_CLIENT_012', [], 409))).toBe('ERR_CLIENT_012');
    expect(codigoDe(new HttpErrorResponse({ status: 0, error: new ProgressEvent('error') }))).toBe(
      '',
    );
    expect(codigoDe(new Error('otra cosa'))).toBe('');
  });

  it('solo un fallo de HTTP es una decisión del servidor, aunque otro objeto traiga un status (QA)', () => {
    expect(rechazadoPorElServidor({ status: 409 })).toBe(false);
    expect(rechazadoPorElServidor(Object.assign(new Error('otra cosa'), { status: 400 }))).toBe(
      false,
    );
  });

  it('solo 400, 404, 409 y 422 son una decisión del servidor', () => {
    for (const status of [400, 404, 409, 422]) {
      expect(rechazadoPorElServidor(fallo('X', [], status)), String(status)).toBe(true);
    }
    for (const status of [0, 401, 403, 408, 429, 500, 502, 504]) {
      expect(rechazadoPorElServidor(fallo('X', [], status)), String(status)).toBe(false);
    }
    expect(rechazadoPorElServidor(new Error('red'))).toBe(false);
  });
});

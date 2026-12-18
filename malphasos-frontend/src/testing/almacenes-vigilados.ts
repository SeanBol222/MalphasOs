/**
 * Pone dobles de {@code localStorage} y {@code sessionStorage} que recuerdan todo lo que se les escribe
 * (2026-12-18, QA de la contraseña generada, R4): una pantalla que enseña una contraseña una vez no puede
 * dejarla en ninguno de los dos.
 *
 * <p>El corredor de pruebas no expone ninguno de los dos (ver {@code almacenamiento.ts}), así que sin el
 * doble una escritura lanzaría en vez de quedar a la vista. Lo que se instala aquí se quita en un
 * {@code finally}, o el archivo siguiente hereda los dobles.
 */
export function vigilarAlmacenes(): { escrito: () => string; quitar: () => void } {
  const escrituras: string[] = [];
  const nombres = ['localStorage', 'sessionStorage'] as const;
  const anteriores = nombres.map(
    (nombre) => (globalThis as Record<string, unknown>)[nombre] as Storage | undefined,
  );

  for (const nombre of nombres) {
    const datos = new Map<string, string>();
    const doble: Storage = {
      get length() {
        return datos.size;
      },
      clear: () => datos.clear(),
      getItem: (clave) => datos.get(clave) ?? null,
      key: (indice) => [...datos.keys()][indice] ?? null,
      removeItem: (clave) => void datos.delete(clave),
      setItem: (clave, valor) => {
        escrituras.push(`${nombre}:${clave}=${String(valor)}`);
        datos.set(clave, String(valor));
      },
    };

    Object.defineProperty(globalThis, nombre, { value: doble, configurable: true, writable: true });
  }

  return {
    escrito: () => escrituras.join('\n'),
    quitar: () =>
      nombres.forEach((nombre, i) =>
        Object.defineProperty(globalThis, nombre, {
          value: anteriores[i],
          configurable: true,
          writable: true,
        }),
      ),
  };
}

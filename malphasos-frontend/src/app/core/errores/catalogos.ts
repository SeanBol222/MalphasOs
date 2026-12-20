/**
 * Traduce los codigos de error del backend a frases que una persona lea, un catalogo por modulo.
 *
 * <p>Se llamaba {@code catalogo-client.ts} y dejo de ser cierto el 2026-09-26, al entrar los de
 * ubicaciones y los diez de equipos: un nombre que miente sobre lo que contiene es peor que uno
 * largo.
 *
 * <p>Lo primero son los del modulo de clientes.
 *
 * <p>Es RNF-17, y el backend ya hizo su mitad: emite codigos estables y <b>nunca comparte uno de
 * "no existe" con uno de "datos invalidos"</b>. Fundirlos aqui en un "ha ocurrido un error" tiraria
 * a la basura esa decision.
 *
 * <p>El tono lo fija el manual de marca: <b>directo e instructivo</b>, sin disculpas ni
 * exclamaciones. Dice que paso y que hacer.
 */
export const CATALOGO_CLIENT: Readonly<Record<string, string>> = {
  ERR_CLIENT_001: 'Ese cliente no existe o fue retirado.',
  ERR_CLIENT_002: 'Esa sede no existe o fue cerrada.',
  ERR_CLIENT_003: 'Esa área de servicio no existe o fue cerrada.',
  ERR_CLIENT_005: 'Revise los datos del formulario.',
  ERR_CLIENT_006: 'Esa ciudad no existe.',
  ERR_CLIENT_007: 'Esa persona no existe o fue retirada.',
  // 004, 009 y 010 eran de los encargados, que salieron con V53 (2026-11-01); 008, la sigla que ya
  // tenía otro cliente al corregirla a mano, salió el 2026-12-09: las siglas se recalculan solas.
  ERR_CLIENT_011: 'Solo una persona registrada como supervisor puede supervisar a un cliente.',
  // Un área con equipos activos no se cierra (2026-12-18, cambio 15). La ficha de la sede lo dice en la
  // fila del área, con el botón para pasarlos; esta frase es para cualquier otro sitio que lo reciba.
  ERR_CLIENT_012: 'Esa área tiene equipos activos. Páselos a otra área antes de cerrarla.',
};

/**
 * Y los del modulo de ubicaciones, que el frontend consume para los selectores.
 *
 * <p>Va en el mismo mapa y no en otro archivo porque {@code traducirError} recibe un codigo, no un
 * modulo: los prefijos ya los separan. Fundir los dos catalogos en un mensaje unico seria tirar la
 * decision del backend de no compartir nunca un codigo de «no existe» con uno de «datos invalidos».
 */
export const CATALOGO_LOCATION: Readonly<Record<string, string>> = {
  ERR_LOCATION_001: 'Ese país no existe.',
  ERR_LOCATION_002: 'Esa ciudad no existe.',
  ERR_LOCATION_003: 'Revise los datos de la ubicación.',
};

/**
 * Y los del modulo de equipos, que son dieciseis. (Decia diez: los seis ultimos llegaron con el catalogo
 * metrologico y los protocolos, y los tres primeros de esos faltaron aqui una semana.)
 *
 * <p><b>Seis de ellos dicen «no existe» de seis cosas distintas</b>, y por eso no se funden: al
 * registrar un equipo se manejan cinco referencias a la vez —marca, tipo, equipo, fabricante,
 * modelo—, y «no existe» sin decir cual obligaria a probar una por una.
 *
 * <p>El ultimo, {@code ERR_EQUIPMENT_010}, no es un «no existe» ni un «dato invalido»: es una regla
 * de negocio. Un equipo no se traslada al area de otro cliente.
 */
export const CATALOGO_EQUIPMENT: Readonly<Record<string, string>> = {
  ERR_EQUIPMENT_001: 'Ese fabricante no existe o fue retirado.',
  ERR_EQUIPMENT_002: 'Esa marca no existe o fue retirada.',
  ERR_EQUIPMENT_003: 'Ese tipo de equipo no existe o fue retirado.',
  ERR_EQUIPMENT_004: 'Esa combinación de tipo y marca no existe en el catálogo.',
  ERR_EQUIPMENT_005: 'Ese modelo no existe o fue retirado.',
  ERR_EQUIPMENT_006: 'Ese equipo no existe o fue dado de baja.',
  ERR_EQUIPMENT_007: 'Revise los datos del equipo.',
  ERR_EQUIPMENT_008: 'Ese país no existe.',
  ERR_EQUIPMENT_009: 'Esa área de servicio no existe o fue cerrada.',
  ERR_EQUIPMENT_010: 'Un equipo no se puede trasladar al área de otro cliente.',
  // El catalogo metrologico, del 2026-10-03. Faltaban aqui hasta el 2026-10-10: el backend los
  // devolvia y la pantalla los traducia con el mensaje generico.
  ERR_EQUIPMENT_011: 'Esa magnitud no existe en el catálogo metrológico.',
  ERR_EQUIPMENT_012: 'Esa unidad de medida no existe en el catálogo metrológico.',
  ERR_EQUIPMENT_013: 'Esa unidad no es de la magnitud elegida.',
  // Los protocolos de mantenimiento, del 2026-10-10.
  ERR_EQUIPMENT_014: 'Ese protocolo no existe o fue retirado.',
  ERR_EQUIPMENT_015:
    'Ya hay un protocolo con ese nombre. Use el que existe en lugar de crear otro.',
  ERR_EQUIPMENT_016:
    'Ese protocolo está asignado a tipos de equipo. Quítelo de ellos antes de retirarlo.',
  ERR_EQUIPMENT_017: 'Ese equipo patrón no existe.',
  ERR_EQUIPMENT_018: 'Ya hay un equipo patrón vigente con esa serie.',
  ERR_EQUIPMENT_019: 'Ya hay un equipo patrón vigente con ese código interno.',
  ERR_EQUIPMENT_020:
    'No se pudo generar el PDF de la hoja de vida: el servicio que lo convierte no respondió. Vuelva a intentarlo en un momento.',
  // Un equipo en una orden sin ejecutar no se traslada; lo responde el traslado de uno y, equipo por
  // equipo, el de varios (2026-12-18).
  ERR_EQUIPMENT_021: 'Ese equipo está en una orden sin ejecutar: no se puede pasar a otra área.',
  // La plantilla de calibración (V70, 2026-12-10).
  ERR_EQUIPMENT_026:
    'Ese parámetro ya no está en la calibración. Recargue la página y vuelva a intentarlo.',
  // Las calibraciones compartidas (V75, 2026-12-14).
  ERR_EQUIPMENT_027: 'Esa calibración no existe.',
  ERR_EQUIPMENT_028: 'Ya hay una calibración vigente con ese nombre. Elija otro.',
  ERR_EQUIPMENT_029:
    'Un tipo de equipo tiene reportes de calibración abiertos con datos: no puede entrar, salir ni moverse hasta cerrarlos o vaciarlos.',
  // El certificado de un patrón, su PDF y su lectura (V77, 2026-12-19).
  ERR_EQUIPMENT_030: 'Ese equipo patrón está retirado: no recibe certificados.',
  ERR_EQUIPMENT_031:
    'El archivo no es un PDF que se pueda leer: puede estar dañado o protegido con contraseña. Escoja otro.',
  ERR_EQUIPMENT_032: 'El PDF tiene más de 30 páginas. Suba solo el certificado.',
  ERR_EQUIPMENT_033: 'El PDF pasa de 20 MB. Escoja uno más liviano.',
  ERR_EQUIPMENT_034:
    'Este servidor no tiene clave para leer certificados: suba el PDF y escriba los datos a mano.',
  ERR_EQUIPMENT_035: 'Ya se leyeron muchos certificados en la última hora.',
  ERR_EQUIPMENT_036:
    'Esa lectura del certificado ya no existe o es de otro patrón. Vuelva a subir el PDF.',
  ERR_EQUIPMENT_037:
    'Este certificado ya se guardó. Cierre la ventana para ver cómo quedó el patrón.',
  ERR_EQUIPMENT_038:
    'La serie del certificado no es la de este patrón: marque la casilla si de verdad es suyo.',
  ERR_EQUIPMENT_039: 'Ese PDF no es de este patrón.',
  // El PDF no se pudo revisar ahora —la cola llena, la espera acabada—, y no por el archivo (2026-12-19).
  ERR_EQUIPMENT_040: 'El certificado no se pudo revisar ahora.',
};

/**
 * Y los del modulo de ordenes de trabajo.
 *
 * <p>El tercero es el que mas se va a ver y el que mas cuesta redactar: «el estado no lo permite» no
 * dice nada por si solo, asi que el mensaje nombra las transiciones que existen. Una orden ya ejecutada
 * no se puede volver a iniciar, y eso es una regla del dominio, no un fallo del usuario.
 */
export const CATALOGO_WORK_ORDER: Readonly<Record<string, string>> = {
  ERR_WORK_ORDER_001: 'Esa orden de trabajo no existe o fue anulada.',
  ERR_WORK_ORDER_002: 'Revise los datos de la orden.',
  ERR_WORK_ORDER_003:
    'El estado de la orden no permite esa acción. Una orden se inicia estando creada y se ejecuta estando en ejecución.',
  ERR_WORK_ORDER_004: 'Ese cliente no existe o fue retirado.',
  ERR_WORK_ORDER_005: 'Esa sede no existe o fue cerrada.',
  ERR_WORK_ORDER_006: 'Esa área de servicio no existe o fue cerrada.',
  ERR_WORK_ORDER_007: 'Ese equipo no existe o fue dado de baja.',
  ERR_WORK_ORDER_008: 'Esa persona no existe o fue retirada.',
  ERR_WORK_ORDER_009:
    'La orden todavía tiene equipos sin reporte cerrado. Cierre el reporte de cada equipo antes de darla por ejecutada.',
  // Del 2026-10-26: compartían el 003, y una orden creada sin ingeniero leía que una orden se inicia
  // estando creada, que no le decía qué faltaba.
  ERR_WORK_ORDER_010:
    'La orden no tiene un ingeniero asignado. Asígnele uno antes de iniciar el trabajo.',
  ERR_WORK_ORDER_011:
    'La orden no tiene equipos. Añádale al menos uno antes de iniciar el trabajo.',
  // La aprobación (V54).
  ERR_WORK_ORDER_012:
    'Esa persona no supervisa al cliente de esta orden. Solo la aprueba un supervisor del cliente.',
  ERR_WORK_ORDER_013: 'Todavía no ha guardado su firma. Guárdela en su cuenta y vuelva a aprobar.',
  // El supervisor de la orden (V63, 2026-12-03).
  ERR_WORK_ORDER_015:
    'Esta orden la aprueba su supervisor, y es otra persona. Solo la aprueba el supervisor de la orden.',
  ERR_WORK_ORDER_016:
    'La orden no tiene supervisor del cliente. Escójalo en la ficha de la orden antes de seguir.',
};

/**
 * Y los del modulo de reportes de servicio.
 *
 * <p>El tercero cubre tres situaciones distintas que tienen en comun no ser culpa de lo escrito: la orden
 * no ha empezado, el reporte ya esta cerrado, o la verificacion esta a medias. El mensaje las nombra las
 * tres porque el codigo no las distingue, y «el estado no lo permite» a secas no dice nada.
 *
 * <p>Los tres ultimos hablan de eslabones del catalogo que <b>el usuario nunca nombra</b>: el servidor los
 * recorre para averiguar como se verifica el equipo. Si aparecen, no es que se haya elegido mal algo, es
 * que la cadena del catalogo esta rota — y el mensaje tiene que decir eso y no «revise los datos».
 */
export const CATALOGO_SERVICE_REPORT: Readonly<Record<string, string>> = {
  ERR_SERVICE_REPORT_001: 'Ese reporte no existe o fue retirado.',
  ERR_SERVICE_REPORT_002: 'Revise los datos del reporte.',
  ERR_SERVICE_REPORT_003:
    'Ahora no se puede: la orden tiene que haber empezado, un reporte cerrado ya no se toca, y para cerrarlo hace falta la verificación completa.',
  ERR_SERVICE_REPORT_004: 'Esa orden de trabajo no existe o fue anulada.',
  ERR_SERVICE_REPORT_005: 'Ese equipo no existe o fue dado de baja.',
  ERR_SERVICE_REPORT_006: 'El modelo de ese equipo no existe o fue retirado.',
  ERR_SERVICE_REPORT_007: 'El equipo del catálogo al que pertenece no existe o fue retirado.',
  ERR_SERVICE_REPORT_008:
    'El tipo de equipo no existe o fue retirado: sin él no se sabe cómo verificarlo.',
  ERR_SERVICE_REPORT_009: 'Ese equipo patrón no existe o fue retirado del catálogo.',
  // El PDF del informe (2026-10-17): el conversor no respondió. No es culpa de nadie y se reintenta.
  ERR_SERVICE_REPORT_010:
    'No se pudo generar el PDF del informe: el servicio que lo convierte no respondió. Vuelva a intentarlo en un momento.',
  // Quien recibe como persona registrada (V55).
  ERR_SERVICE_REPORT_011:
    'Esa persona no supervisa al cliente de esta orden. Escriba el nombre de quien recibe en vez de elegirla.',
  // La calibración de un reporte (lote 2, 2026-12-10; su pantalla, 2026-12-11).
  ERR_SERVICE_REPORT_012:
    'Este reporte no admite esa operación: un reporte de calibración no lleva lecturas de verificación, y uno de verificación no se calibra.',
  ERR_SERVICE_REPORT_013:
    'Ese parámetro ya no está en la calibración del tipo. Vuelva a abrir el reporte.',
  ERR_SERVICE_REPORT_014:
    'La unidad de un parámetro de la calibración del catálogo ya no está en el catálogo: hay que corregir la calibración del catálogo.',
};

/**
 * Y los del modulo de personas, que son los unicos que hablan de OTRO sistema.
 *
 * <p>Cuatro de los seis son de Keycloak, y eso es lo que los hace distintos de todos los demas
 * catalogos: no dicen que el dato este mal, dicen que <b>el proveedor de identidad</b> no pudo hacer su
 * parte. Un alta de ingeniero toca dos sistemas sin transaccion que los envuelva, asi que el mensaje
 * tiene que distinguir «ese nombre de usuario ya existe» —que se arregla cambiandolo— de «no se pudo
 * hablar con Keycloak» —que no se arregla tocando el formulario—.
 */
export const CATALOGO_PERSON: Readonly<Record<string, string>> = {
  ERR_PERSON_001: 'Esa persona no existe o fue retirada.',
  ERR_PERSON_002: 'Revise los datos de la persona.',
  ERR_PERSON_003: 'Todavía no ha guardado su firma.',
  ERR_PERSON_004:
    'Ese es el correo de la cuenta y no se puede retirar. Elija antes otro como correo de la cuenta.',
  ERR_PERSON_005:
    'Esta persona ya tiene cuenta: para que vuelva a entrar, restablezca su contraseña.',
  ERR_KEYCLOAK_001: 'Ese nombre de usuario ya existe en el sistema de acceso. Elija otro.',
  ERR_KEYCLOAK_002:
    'El sistema de acceso rechazó los datos de la cuenta. Revise el nombre de usuario, el correo y la contraseña.',
  ERR_KEYCLOAK_003:
    'El servidor no tiene permiso para crear cuentas en el sistema de acceso. Es un problema de configuración, no de los datos.',
  ERR_KEYCLOAK_004:
    'No se pudo contactar con el sistema de acceso. La persona no se dio de alta; vuelva a intentarlo.',
  ERR_KEYCLOAK_005: 'Otra cuenta ya usa ese correo. No se cambió nada.',
  ERR_KEYCLOAK_006:
    'El sistema de acceso rechazó la contraseña: debe tener al menos 12 caracteres y ser distinta del usuario y del correo.',
  ERR_KEYCLOAK_007: 'Esta persona no tiene cuenta en el sistema de acceso.',
};

/**
 * Y los de la empresa que presta el servicio (2026-10-17): el membrete de los documentos, que edita un
 * administrador.
 */
export const CATALOGO_COMPANY: Readonly<Record<string, string>> = {
  ERR_COMPANY_001:
    'La empresa todavía no se ha configurado. Guarde sus datos antes de ponerle logo.',
  ERR_COMPANY_002:
    'Revise los datos de la empresa. Si subió un logo, tiene que ser PNG, JPG o SVG de hasta 512 KB.',
};

/** Lo que se dice cuando no hay nada mejor que decir. */
export const MENSAJE_DE_RESPALDO = 'No se pudo completar la operación. Intente de nuevo.';

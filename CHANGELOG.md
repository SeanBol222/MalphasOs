# Cambios de MalphasOS

Lo que trae cada versión, para quien usa y despliega MalphasOS. El detalle de cada decisión y de cómo se
construyó está en `SecondBrain/`; los requisitos, en la ERS de `Documentation/`.

## [2.0.0] — 2026-12-20

La calibración de equipos completa, desde su plantilla hasta el informe en PDF; leer con IA el certificado de un
patrón; los patrones de cada orden de calibración; una ronda de arreglos a las pantallas de personas, empresa,
clientes, sedes e importación; y los PDF y los listados bastante más rápidos. Es la versión mayor porque
MalphasOS ahora calibra y no solo verifica, y porque por primera vez un dato de la empresa puede salir del
servidor: el PDF de un certificado, a la API de Claude, solo si quien instala pone una clave.

### Calibración

- **Una calibración se define una vez y se le asocian tipos de equipo**, en Catálogo › Calibraciones. Es de una
  de dos familias —**balanzas, básculas y grameras**, o **termohigrómetros y termómetros**—, que decide cómo
  se arma y cómo se imprime su informe; se puede duplicar para cambiarle los puntos. Un tipo sin calibración
  asociada sigue por la verificación de siempre.
- **Cada calibración lleva sus parámetros, pruebas y puntos**: exactitud, posiciones y repetibilidad, cada punto
  con su error máximo permitido. **Un punto puede no tener valor nominal** —una calibración por comparación,
  como la de un termohigrómetro—, y entonces el error se calcula contra la lectura del patrón que el
  ingeniero anota. En balanzas la repetibilidad admite de 1 a 3 puntos y de 5 a 10 lecturas por punto; los
  termohigrómetros, los mismos límites.
- **Las lecturas se toman en el reporte**, con un bloque por parámetro: la resolución, la lectura de cada
  punto y los patrones que decidieron ese parámetro. En un termohigrómetro **el patrón se lee una vez por
  punto** y se dan después las lecturas del equipo. Las condiciones ambientales —temperatura y humedad al
  empezar y al terminar— son obligatorias para cerrar; la presión, opcional. Si cambia la calibración del
  catálogo mientras un reporte está abierto, las lecturas viejas no se calculan y piden enviarse otra vez.
- **El cálculo sigue la GUM**: desviación estándar de las lecturas, incertidumbre del patrón según su
  certificado, resolución del equipo, todo combinado en cuadratura, y la incertidumbre expandida con k = 2.
  Las hojas de cálculo que se usaban antes multiplicaban las incertidumbres; esta versión no. Un punto es
  conforme si su error no pasa del máximo permitido, y los puntos donde el error más la incertidumbre sí lo
  pasan llevan un asterisco. La incertidumbre se redondea siempre hacia arriba.
- **Al cerrar, el resultado se congela**: corregir después la calibración del catálogo no cambia un informe
  ya entregado.
- **El «Informe de calibración» sale en su propio PDF**, en vez del informe técnico, con el diseño de su
  familia: en balanzas, el plato visto desde arriba con las posiciones y la repetibilidad en columnas; en
  termohigrómetros, el patrón y el equipo por punto, y la gráfica debajo. Lleva la aclaración propia de la
  empresa, que se edita en Administración › Empresa, y no imprime el desglose de la incertidumbre. Va también
  dentro del ZIP de la orden.
- **Las lecturas con muchos decimales caben**: una balanza de 0,00001 g ya no deja el informe con una columna
  cortada.
- **En un teléfono**, la tabla de exactitud muestra cada punto en dos líneas, y un lector de pantalla sigue
  leyendo sus cabeceras.

### Patrones de medición

- **El PDF del certificado de un patrón se guarda con él** (Catálogo › Patrones), en la base y en el respaldo, y
  se ve desde la ficha. Al subir un certificado con el mismo número se completan los datos del patrón; con otro
  número, se renueva y el anterior queda en el historial del patrón, con su PDF.
- **Leerlo con IA es opcional y siempre lo confirma una persona.** Solo si el servidor tiene clave, la IA de
  Anthropic lee el PDF y propone el número, el laboratorio, la fecha, el rango, la resolución y la incertidumbre;
  cada dato dudoso sale marcado «REVISE» y no se guarda sin resolverlo. **El vencimiento nunca se propone.** Sin
  clave, nada sale del servidor: se sube el PDF y se escribe a mano. Si la lectura falla, el archivo queda
  guardado y se puede reintentar o escribir a mano.
- **De varias incertidumbres de una unidad se propone la mayor**, y **se convierte entre unidades de la misma
  magnitud** —de miligramos a gramos, por ejemplo—, siempre redondeando hacia arriba; la fila convertida lo
  dice. Donde la conversión no es exacta (temperatura, frecuencia, concentración) no se convierte.
- **La orden de calibración elige los patrones por tipo de equipo y por parámetro**, en una ventana sobre su
  ficha: dice qué patrones llegan a cada parámetro con su incertidumbre, y el motivo si alguno no llega
  (retirado, certificado vencido, sin incertidumbre en esa unidad). El único patrón que el catálogo admite se
  pone solo si llega a algún parámetro.

### Órdenes de trabajo y reportes

- **Un correctivo no tiene periodicidad**: es lo que se dañó y se arregla en el momento. La pantalla quita el
  campo y dice por qué. Los correctivos que ya existían la pierden; lo ya cerrado no cambia.
- **Quien recibe firma desde la ficha de la orden**, y solo un reporte ya cerrado: un reporte, un área o la
  orden entera. Si quien recibe no está registrado, se escribe su nombre —obligatorio—, su cédula y su cargo.
- **Cerrar un reporte abre una ventana** que dice qué se va a congelar, y los botones de la ficha de la
  orden llevan icono.
- **Cerrar un reporte, la firma de quien recibe y la aprobación de la orden llevan la hora de la empresa**
  (`America/Bogota`), no la del servidor.

### Equipos y hoja de vida

- **La hoja de vida se abre como una ficha**, con el diseño del reporte, y el PDF detrás de «Ver documento»,
  en una ventana. Dice el próximo servicio —el último preventivo más su periodicidad—, se edita desde ella
  (placa, proveedor, fecha y valor de compra, y la serie real de un equipo con serie provisional), y se
  corrige el modelo y la serie de un equipo que ningún reporte cita. Los reportes de un equipo salen en una
  ventana, y en un teléfono las secciones se pliegan.
- **El número de la hoja de vida termina en el identificador del equipo** —«HV-ABC-DFBAEC» en vez de
  «HV-ABC-0001»—, también en las ya impresas: un informe viejo, descargado otra vez, sale con el número
  nuevo.
- **El modelo lleva su rango y su resolución** en la ficha técnica, y los imprime la hoja de vida.
- **La historia adicional admite «Verificación metrológica»**, y un «Otro» dice qué fue.
- **Una lectura por punto en cada verificación**, y los puntos van en el orden en que se recorren y pueden
  repetirse: el simulador de un oxímetro recorre 85, 95, 98 y 98 %SpO₂. Las verificaciones por tomas no
  cambian.
- **La hoja de vida impresa** pone el cliente a la izquierda y el equipo a la derecha, y ya no imprime la fila
  «Responsable» del recuadro del cliente.

### Clientes, sedes y personas

- **Qué dos teléfonos y qué dos correos del cliente salen en sus documentos** —hoja de vida, informe técnico e
  informe de calibración— lo escoge un administrador, en una ventana de la ficha del cliente. Si nadie
  escoge, salen los dos primeros vigentes. Un informe ya cerrado también imprime los de hoy; lo demás sigue
  congelado.
- **Las siglas de un cliente se recalculan solas** cuando cambia su razón social, y ya no se corrigen a mano.
- **Un área con equipos activos no se cierra.** La pantalla de la sede lo explica y ofrece **«Pasar equipos a
  otra área»**, de varios en varios, con el resultado equipo por equipo; uno que está en una orden sin
  ejecutar no se pasa y los demás sí. Cerrar una sede sigue como antes.
- **La contraseña temporal la genera el sistema** —16 caracteres, en cuatro grupos, sin los que se
  confunden—: al restablecer, en «Dar acceso» y en las tres altas de personas. Nadie la escribe. Sale tapada,
  con «Mostrar» y «Copiar», y se borra al cerrar la ventana. **Restablecer cierra además las sesiones
  abiertas de la cuenta**; si no puede cerrarlas, no entrega la contraseña. Los tokens de acceso ya emitidos
  siguen valiendo hasta que caducan.
- **Personas, Clientes, Sedes y áreas, Empresa e Importar datos se rediseñaron**: fichas con una franja
  oscura, listas con recuadros que filtran, y las altas y ediciones en ventanas sobre la ficha. En Empresa,
  «Así sale en los documentos» muestra el membrete igual a como se imprime, y ya no deja guardar el
  formulario vacío si los datos no cargaron. En Importar datos, con un solo registro nuevo, ahora dice «Entra
  1 registro nuevo» y «Entró 1 registro nuevo».
- **Las ventanas llevan el pie negro**, con icono en cada botón y «Guardar» con el disquete en todas partes.

### Rapidez

- **El PDF de un informe cerrado se convierte una vez** y se guarda: el ZIP de una orden de 30 informes baja
  de unos 14 segundos a medio segundo la segunda vez. Gotenberg arranca con Chromium encendido y lo reinicia
  cada 1000 conversiones, y el informe técnico y la hoja de vida se arman en menos pasos.
- **Los listados se piden de 15 en 15 al bajar** —órdenes, equipos, clientes, personas y las pestañas del
  catálogo— y el servidor arma cada fila, en vez de bajar todo para cruzarlo en el navegador.
- **El informe técnico reparte mejor sus hojas**: dos partes, cada una en hoja nueva; la que cabe entera no se
  parte.

### Carga de datos

- **El formato de carga cambió, sin cambiar de versión (`malphasos-carga/1`)**: los puntos de una verificación
  van en el orden en que se recorren y pueden repetirse, y **`cantidadDatos` ya no existe**: un archivo que lo
  traiga se rechaza al validar. Un modelo puede traer `rango` y `resolucion`. Un correctivo se carga sin
  periodicidad. Los correos de un cliente entran en el orden del archivo, y los dos primeros son los que se
  imprimen; los teléfonos, igual.

### Otros

- **El login de Keycloak lleva el icono de MalphasOS** en la pestaña.

### Actualizar desde la 1.6.0

- **Trece migraciones, `V66` a `V78`**, que aplica el backend al arrancar. **Respaldar la base antes**:
  siete mueven datos.
  - Mueven datos: **`V68`** cambia el número de la hoja de vida de todos los equipos, también dentro de los
    informes cerrados y las órdenes ejecutadas, y los PDF guardados se rehacen solos; **`V69`** quita la
    periodicidad de los correctivos existentes; **`V72`** y **`V76`** numeran los correos y los teléfonos de
    cada cliente —con el orden en que ya salían impresos— y añaden la marca de los escogidos; **`V74`** numera los
    puntos de cada verificación, quita la cantidad de lecturas por punto y deja en cada borrador su primera
    lectura; **`V75`** pasa cada plantilla de calibración a una calibración con nombre y familia, y si una no
    cumple las reglas de su familia **se detiene y dice cuántas son y por qué**; **`V78`** pone el factor de
    conversión de 31 de las 46 unidades.
  - No mueven datos: `V66` y `V67` —la verificación metrológica y el «Otro» de la historia adicional, y el rango y la
    resolución del modelo—, `V70` y `V71` —las
    tablas de la calibración y el punto sin nominal—, `V73` —la aclaración propia de la empresa— y `V77` —el PDF
    del certificado de un patrón, sus certificados anteriores y las lecturas con IA—.
- **Dos permisos nuevos en Keycloak, `equipment-certificate.read` y `equipment-certificate.write`.** Un realm ya
  importado **no relee el archivo**: en una instalación que ya está en marcha, los administradores los reciben
  igual, pero **los ingenieros no ven el PDF de un certificado hasta que alguien los cree y se los ponga**: dos
  roles del cliente `malphasos-api`, y `equipment-certificate.read` en el grupo `engineers`. Subir y confirmar
  un certificado es solo de los administradores.
- **Una variable nueva y opcional, `ANTHROPIC_API_KEY`**, en `.env.prod`. **Vacía, nada sale del servidor** y los
  certificados se escriben a mano. **Con ella, el PDF del certificado —y la lista de unidades del catálogo, sin
  nada de los clientes— sale a la API de Claude, y quien pone la clave asume el costo de cada lectura.** Hay un
  tope de 30 lecturas por hora (`APP_CERTIFICATE_READING_MAX_PER_HOUR`) y dos ajustes más, el modelo
  (`APP_CERTIFICATE_READING_MODEL`, por defecto `claude-opus-5-5`) y el tiempo de espera
  (`APP_CERTIFICATE_READING_TIMEOUT_SECONDS`, 120 s). Ver «La lectura de certificados con IA» en
  `DESPLIEGUE.md`.
- **Cada PDF de certificado que se sube se abre en un proceso `java` aparte** dentro del contenedor del
  backend, un tercio de segundo y hasta unos 300 MB de memoria: el servidor necesita esa memoria libre además de
  la del backend. `DESPLIEGUE.md` explica los errores que da si no la hay y lo que se recomienda endurecer.
- **Los dos compose cambian**: el backend lleva `TZ: America/Bogota`, un volumen nuevo `malphasos-informes` con
  los PDF guardados de los informes cerrados —**no entra en el respaldo, a propósito**, porque se regeneran;
  hasta unos 2 GB de disco— y las variables de la lectura de certificados; y Gotenberg arranca con una orden
  nueva, que además **limita lo que Chromium puede cargar a la página que convierte**. Hay que recrear los
  contenedores.
- **Un paquete de carga hecho para la 1.6.0 hay que regenerarlo** con el formato nuevo: ya no lleva
  `cantidadDatos`.

## [1.6.0] — 2026-12-04

Un supervisor por orden, el código interno de cada equipo, el informe técnico y la hoja de vida con cabecera en
todas sus páginas.

### Órdenes de trabajo

- **Cada orden tiene un solo supervisor del cliente**, el único que la aprueba y el que firma su informe. Al
  programarla se pone solo si el cliente tiene uno; con varios hay que escogerlo. Se cambia mientras la orden no
  esté ejecutada, y una ejecutada sin supervisor lo recibe una vez. Sin supervisor no se empieza si el cliente lo
  tiene.
- **La ficha de la orden explica, según su estado, qué hacer con los reportes**, con «Continuar» en rojo en una
  orden empezada. **Una orden anulada bloquea sus reportes abiertos** —dicen «Anulado»— y ya no ofrece
  ejecutarla ni cambiar de ingeniero.
- **Añadir equipos**: los botones quedan fijos al pie, hay un buscador de áreas, y una lupa busca entre los
  equipos de la orden. Elegir un patrón oscurece su fila.

### Reportes

- **Los pasos del protocolo se marcan pulsando la fila entera**: hecho la oscurece y bloquea «No aplica»; «No
  aplica» oscurece solo su botón.
- **El PDF se llama «Informe técnico N.º …»**, con el tipo de equipo en negrita. Cuando no cabe en una hoja, **la
  banda se repite en cada página**, con las marcas de agua y el número de página real; las firmas pasan de página
  junto con lo que se hizo, y no solas. El QR es más grande.

### Equipos

- **El código interno de un equipo es el comienzo de su identificador** —`2F2DE2`—, único y puesto por
  MalphasOS. El código que el cliente le daba pasa a la placa de inventario, junto a la que ya tuviera:
  «AF 07515 · LAB1». Los informes, también los ya cerrados, imprimen el código nuevo.
- **El tipo de equipo deja de llevar valor de mantenimiento.**
- **La hoja de vida sigue al informe**: «Hoja de vida N.º …» de título, el mismo QR, y cabecera y escudo en cada
  página del historial. **El historial dice cada servicio en una frase** —«Mantenimiento preventivo bajo
  protocolo»—, en dos renglones como mucho.
- **Crear un modelo desde el alta de un equipo**: el tipo es el del formulario, la marca y el fabricante nuevos
  se crean con un «+», y las marcas que ya hacen ese tipo salen primero.
- Los filtros de tipo y de cliente de Equipos van en orden alfabético.

### Carga de datos

- **Cada orden puede traer su supervisor**, uno de los de su cliente.
- **Un equipo ya no lleva `codigoInterno`**, y un tipo ya no lleva `valorUnitarioMantenimiento`: un archivo que
  los traiga no pasa la validación. El código del cliente va en `numeroInventario`.

### Actualizar desde la 1.5.1

- **Tres migraciones**, que aplica el backend al arrancar. **Respaldar la base antes**: `V64` mueve datos.
  - `V63` añade el supervisor de cada orden y rellena las que había: la aprobada, con quien la aprobó; la de un
    cliente con un solo supervisor, con ese.
  - `V64` pasa el código interno de cada equipo a su placa y quita la columna.
  - `V65` quita el valor de mantenimiento del tipo de equipo.
- **Un paquete de carga hecho para la 1.5.1 hay que regenerarlo** con el formato nuevo.

## [1.5.1] — 2026-11-28

El PDF se ve en un teléfono.

### Pantallas

- **La hoja de vida y el informe de un reporte se ven en un teléfono**, una hoja debajo de otra. Hasta ahora
  Chrome en Android enseñaba el nombre del archivo y un botón «Abrir» que no abría nada, y Safari en el
  iPhone solo la primera hoja. En un ordenador sigue el visor del navegador.

### Actualizar desde la 1.5.0

- **No hay migraciones.** Basta reconstruir el frontend; su `nginx.conf` sirve ahora el trabajador de pdf.js
  como JavaScript.

## [1.5.0] — 2026-11-28

Un registro INVIMA para varios modelos.

### Catálogo

- **El registro INVIMA de un modelo ya no es único**: el INVIMA concede un registro a un producto y ese
  registro cubre varios modelos o referencias, así que dos modelos pueden llevar el mismo. Sigue siendo
  opcional. Hasta ahora, cargar o dar de alta el segundo modelo de un mismo registro fallaba.

### Pantallas

- **El botón del usuario, al pie del menú, ya no toca la campanita** al resaltarse: hay un hueco entre los dos.

### Actualizar desde la 1.4.0

- **Una migración, `V62`**, que solo quita una restricción: ninguna fila cambia. La aplica el backend al
  arrancar.

## [1.4.0] — 2026-11-26

MalphasOS detrás del Caddy que el servidor ya tiene, y una primera auditoría de calidad.

### Despliegue

- **MalphasOS ya no trae su propio Caddy**: va detrás del Caddy que el servidor ya tiene, como las demás
  aplicaciones que corren en él. Ningún servicio publica puertos; el frontend, el API y Keycloak se unen a la
  red de Docker de ese Caddy —`web`, o la que diga `MALPHASOS_PROXY_NETWORK`— con los alias
  `malphasos-frontend`, `malphasos-app` y `malphasos-keycloak`. El bloque para su Caddyfile, con las rutas y
  la consola de Keycloak bloqueada, está en `DESPLIEGUE.md`.
- **Salió la instalación en la red local sin dominio**, que dependía de ese Caddy, con `MALPHASOS_CADDYFILE`,
  `MALPHASOS_IP`, `MALPHASOS_HTTP_PORT` y `MALPHASOS_HTTPS_PORT`.
- **Los registros de cada contenedor van acotados**: 10 MB por archivo y tres archivos.

### Calidad

- **Seis piezas que llevan bytes** —el logo, las firmas, el archivo de una carga, el PDF de la hoja de vida—
  se comparan por su contenido y ya no vuelcan los bytes en los registros. Lo encontró una auditoría con
  SonarQube.
- **El backend mide su cobertura de pruebas** con JaCoCo al construirse, sin exigir un mínimo.

### Actualizar desde la 1.3.0

- **No hay migraciones.**
- **Una instalación que ya corría con el Caddy de MalphasOS**: antes de actualizar, añadir el bloque de
  `DESPLIEGUE.md` al Caddy del servidor y unir ese Caddy a la red `web`. Al levantar la versión nueva, el
  contenedor `caddy` viejo queda huérfano: `docker compose -f docker-compose.prod.yaml --env-file .env.prod
  up -d --build --remove-orphans` lo quita.

## [1.3.0] — 2026-11-23

La historia de un equipo también con lo que le hicieron otras empresas.

### Equipos

- **Historia adicional en la hoja de vida**: los mantenimientos, calibraciones y demás que el equipo tuvo con
  otras empresas, o antes de usar MalphasOS, se anotan desde su hoja de vida con «Añadir al historial»:
  cuándo, qué tipo —preventivo, correctivo, calibración u otro—, qué se hizo y qué empresa, y si se quiere
  cómo quedó y el número del certificado. Una mal anotada se retira.
- **El historial los ordena por fecha** junto con los reportes: una calibración externa de ayer va encima del
  mantenimiento de la semana pasada, y es el último servicio, en la hoja de vida y en el listado de equipos.
  El estado del equipo cambia solo si se anotó cómo quedó.
- **Cada línea de un reporte dice su número** delante del ingeniero: «N.º 5C9C83 · Ana Pérez».
- **El supervisor del cliente también puede anotarlas**, en los equipos de sus clientes y sin poder editar
  nada más del equipo.

### Actualizar desde la 1.2.2

- **Respaldar la base antes.** El backend aplica una migración al arrancar, `V61`, que solo añade una tabla.
- **Un permiso nuevo en Keycloak, `equipment-history.write`.** Una instalación nueva lo trae en el realm; una
  que ya está en marcha **no relee el archivo**, y hay que crearlo a mano: un rol del cliente
  `malphasos-api` con ese nombre, añadido a los grupos `engineers`, `clients` y `admins`. Sin él, nadie salvo
  el SuperUsuario ve «Añadir al historial». Quien tenga la sesión abierta lo recibe al volver a entrar.

## [1.2.2] — 2026-11-22

### Pantallas

- En la ficha de la orden, **el botón de reporte de cada equipo queda a la derecha** de su fila también en una
  ventana estrecha y en el teléfono, donde caía bajo el nombre.
- Al aprobar en sitio, **«También firma el recibido…» es un recuadro que se pone oscuro** al marcarlo, como el
  alcance de la firma del reporte, en vez de una casilla pequeña.

### Actualizar desde la 1.2.1

- Nada que hacer: solo cambia el frontend.

## [1.2.1] — 2026-11-22

### Órdenes de trabajo

- **El resumen de la orden también en hoja de cálculo**: el ZIP de los informes —«Descargar informes (ZIP)» en
  la ficha de la orden— trae `orden-XXXXXX.xlsx` junto al PDF, con una fila por equipo atendido, la marca y el
  modelo en columnas separadas, el día de cierre como fecha, la cabecera fija y filtros. Lo abren Excel,
  LibreOffice y Google Sheets. **Es provisional**: lo hará en el futuro una aplicación aparte, y entonces se
  retirará del ZIP.

### Actualizar desde la 1.2.0

- Nada que hacer: sin migraciones ni variables nuevas.

## [1.2.0] — 2026-11-22

Los patrones que lleva cada visita, un catálogo pensado para cientos de filas después de la carga de
datos, una campanita con lo que pide atención, y la aplicación usable en una ventana estrecha.

### Patrones de medición

- **Cada verificación dice con qué patrones se hace**, en Catálogo › Tipos › «Patrones», y el reporte solo
  ofrece esos. Los que ya se habían usado en reportes quedan admitidos al actualizar, y una carga de datos
  hace lo mismo con los suyos.
- **La orden elige los patrones que lleva a la visita**, por tipo de equipo —las pesas de 5 kg para unos
  equipos y las de 20 kg para otros—, y cada reporte de ese tipo los recibe. Si el catálogo admite un solo
  patrón vigente para un tipo, la orden ya lo trae puesto. Se cambian hasta ejecutarla, y lo que el
  ingeniero ponga a mano en un reporte no se toca. **Los tipos sin verificación metrológica no aparecen**:
  no tienen contra qué medirse.

### Catálogo

- **Un buscador en cada lista** —equipos del catálogo, tipos, modelos, marcas, fabricantes, protocolos y
  patrones—, sin tildes ni mayúsculas, y tablas que se ordenan desde la cabecera.
- **Un modelo se crea eligiendo tipo y después marca**, escribiendo o desplegando la lista, y la
  combinación se crea si falta. **El alta de un tipo trae sus marcas y modelos**, en dos columnas.
- Los formularios de alta se abren con un botón; retirar algo pregunta antes; un fabricante se renombra
  desde su fila, como una marca.
- **En un teléfono**, pestañas que se deslizan y tablas como tarjetas.

### Avisos

- **Una campanita** al pie de la barra lateral —arriba en un teléfono— con los **patrones vencidos o que
  vencen en 30 días** y las **órdenes ejecutadas por aprobar**, según lo que cada quien puede hacer, y el
  número de los que no ha leído. Un aviso desaparece solo cuando se resuelve lo que lo causa.

### Personas

- **Una persona retirada se puede reactivar** desde su ficha: vuelve, y si tenía cuenta, entra con la
  contraseña de antes.

### Pantallas

- **En una ventana estrecha**, con la barra lateral abierta, nada se sale de la pantalla: el reporte pasa
  a tarjetas, y los listados —órdenes, equipos, clientes, personas y el catálogo— se desplazan de lado
  dentro de su recuadro, con sus filtros en una sola fila.
- En el reporte, **recuadros que se ponen oscuros** en vez de circulitos para el estado al recibir, el
  resultado y el alcance de la firma.
- Las áreas de una sede se pliegan, y los equipos de una orden van en orden alfabético.

### Documentos

- **Las firmas del informe al pie de su última página**, y en la hoja de vida, líneas de historial en
  blanco hasta las firmas para anotar a mano. El logo, más pequeño.

### Actualizar desde la 1.1.0

- **Respaldar la base antes.** El backend aplica dos migraciones al arrancar: `V59` guarda lo que dice
  cada reporte en un solo documento y **conserva solo lo vigente** —lo que se había retirado dentro de un
  reporte, como una lectura corregida o un accesorio quitado, no se migra; ningún informe lo imprimía—, y `V60` añade los patrones de cada verificación y de cada orden.
- **Una variable nueva, `APP_APPROVAL_SINCE`**: desde qué día una orden ejecutada espera la aprobación del
  supervisor. Lo ejecutado antes —el historial que trajo una carga de datos— no la espera. Se pone en
  `.env.prod` con una fecha posterior a la última orden cargada; vacía, todo el historial sale «por
  aprobar». Ver `DESPLIEGUE.md`.

## [1.1.0] — 2026-11-08

Traer los datos de la aplicación que la empresa usaba antes, con su historial, sin pasarlos a mano; la
foto de cada equipo en su hoja de vida; y desplegar en la red local de una oficina, sin dominio, que es
como se instaló la 1.0.0 por primera vez.

### Importar datos de otro sistema

- **Un formato publicado**, `malphasos-carga/1`, en `contracts/carga/`: el esquema, un ejemplo inventado
  de cada archivo y la guía. MalphasOS no sabe nada del sistema de origen; el conversor vive a su lado.
  Son el catálogo de la empresa con sus ingenieros —y la firma de cada uno—, cada cliente con sus
  equipos, y el historial de cada cliente, **todos en una sola carga**: sueltos o en **un ZIP**, que es
  lo que conviene que entregue el conversor.
- **Administración › Importar datos**, solo para el SuperUsuario: se suben los archivos —se van
  añadiendo, aunque estén en carpetas distintas, y se quita el que se eligió mal—, se **validan
  sin escribir nada** y el informe agrupa los errores y avisos por archivo, con su ruta, y dice cuántos
  registros entran y cuántos ya estaban. Se aplica tras una validación limpia, **todo o nada**.
- **Lo que ya existe se reconoce y no se toca**, por su llave natural: un cliente que se carga después
  se sube con el catálogo otra vez. **Un historial no se carga dos veces.** Y la validación rechaza lo
  que la base rechazaría al aplicar: dos equipos con el mismo modelo y la misma serie, uno que ya es de
  otro cliente, y dos reportes del mismo equipo en una orden.
- **El historial entra ejecutado y cerrado**: cada orden y cada informe con su documento, la firma
  del ingeniero y **el certificado del patrón que estaba vigente el día del servicio**, no el de hoy. La
  firma puede estar guardada en su cuenta o venir en la carga; la guardada manda. La carga real de
  dieciséis clientes —3827 informes— se aplica en menos de un minuto.

### Equipos

- **Cada equipo tiene su foto en la hoja de vida**: se pone desde la propia hoja de vida —se elige, en el
  teléfono con la cámara; se arrastra; o se pega con Ctrl+V—, se encuadra moviéndola y acercándola en un
  recuadro cuadrado, y se guarda en PNG de 400 px, de modo que una foto ocupa unos 60 a 180 KB. La ponen
  quienes editan equipos: los ingenieros y los administradores. El PDF de la hoja de vida la imprime.
- **Un equipo se registra aunque no traiga serie**: recibe una provisional, `P:` y el comienzo de su
  identificador, que se reemplaza una vez por la de la placa desde la ficha del área.
- **El voltaje del modelo admite decimales**: un equipo a pila es de 1,5 V.

### Permisos

- **Un administrador ya no ve las pantallas del SuperUsuario**, como el alta de ingenieros y
  administradores, que le respondían «sin permiso». La pantalla y el servidor aplican ahora la misma
  regla.

### Despliegue

- **En la red local, sin dominio**: un `Caddyfile` para entrar por la IP del servidor, con el certificado
  de la autoridad propia de Caddy, y los puertos configurables para un servidor que ya tiene otro proxy en
  el 80 y el 443. Se elige en `.env.prod`; cómo, y cómo confiar en el certificado desde cada equipo, en
  `DESPLIEGUE.md`.
- **El guion del primer SuperUsuario** pasa el nombre a minúsculas: con mayúsculas, dejaba el usuario
  creado sin contraseña y sin rol.

### Actualizar desde la 1.0.0

- El backend aplica dos migraciones al arrancar: el voltaje decimal y la tabla de las fotos. No hay que
  hacer nada con los datos: ningún equipo tiene foto hasta que se le pone.
- **Si en el servidor se editaron a mano `docker-compose.prod.yaml` o `docker/caddy/Caddyfile`** —para
  entrar por IP o cambiar los puertos—, esos cambios pasan ahora a `.env.prod`. Antes del `git pull` se
  devuelven los dos archivos a como estaban (`git checkout -- docker-compose.prod.yaml
  docker/caddy/Caddyfile`) y después se ponen en `.env.prod` las variables de la red local. La dirección
  no cambia, así que el realm ya importado sigue valiendo.

## [1.0.0] — 2026-11-02

La primera versión para producción: la gestión de clientes, equipos y mantenimientos de una empresa de
servicio biomédico, desde la orden de trabajo hasta el informe firmado en PDF. Cubre **24 de los 31
requisitos funcionales** de la ERS; lo que queda fuera está al final.

### Clientes y ubicaciones

- Clientes con su NIT, su sigla y sus contactos; sedes con su ciudad, y sus áreas de servicio.
- **Los supervisores del cliente**: la gente del cliente que entra a ver lo suyo y aprueba sus órdenes.
  Se nombran desde la ficha del cliente, cada uno con su cargo, y una persona puede supervisar a varios
  clientes. Son quienes firman como responsables en la hoja de vida y en el informe.
- Los 249 países y las 1.350 ciudades —los municipios de Colombia y la capital de cada país— vienen
  sembrados, con un buscador que no distingue tildes ni mayúsculas.

### Equipos

- El catálogo en cinco piezas —tipo, marca, fabricante, equipo del catálogo y modelo—, y el alta de un
  equipo del cliente eligiendo tipo, marca y modelo, con el modelo creable desde el propio formulario.
- Cómo se verifica cada tipo: una o varias magnitudes, con su unidad, sus puntos, cuántas lecturas por
  punto y su tolerancia.
- Los protocolos de mantenimiento preventivo, asignados a cada tipo con su prioridad.
- El catálogo de equipos patrón, con su certificado y su vencimiento.
- **La hoja de vida de cada equipo**: identificación, ficha técnica, protocolo e historial de
  intervenciones, que sale de sus reportes cerrados: corregir uno con un reporte sustituto corrige la
  hoja. Numerada por cliente, y **en PDF generado
  por el servidor**, como el informe, con el número de página en cada hoja.

### Órdenes de trabajo

- Una orden directa por cliente, sede y tipo de servicio, con sus equipos elegidos por área —cada uno
  con su tipo y su marca, no solo la serie— y su ingeniero responsable.
- Se inicia y se ejecuta; **no se ejecuta con reportes abiertos**, y si falta el ingeniero o los equipos
  para iniciarla, la pantalla dice cuál de los dos.
- La agenda del inicio, por semana o por mes, con «solo mis órdenes».
- El listado de órdenes se ordena por cualquier columna, pulsando su cabecera, en los dos sentidos, y
  filtra las que están **por aprobar**.
- **Una orden ejecutada se congela**: cliente, sede, ingeniero y equipos quedan como eran ese día.
- **La aprobación del supervisor del cliente**: con la orden ejecutada, el supervisor la aprueba desde
  su propia cuenta con su firma guardada, o en sitio, dibujando su firma en la sesión del ingeniero o
  del administrador —y con la misma firma puede recibir los equipos—. Aprobada, la orden queda lista
  para facturar, y quien aprobó sale con su cargo, el día y su firma en el informe, el resumen y el
  cronograma. Sustituir después un reporte retira la aprobación.
- **Los documentos de la orden en un ZIP**: los informes de todos sus equipos, el resumen de la orden y,
  si es periódica, el cronograma de los próximos mantenimientos, en PDF.

### Reportes de servicio

- Un reporte por equipo de la orden, que lee de la orden lo que no le corresponde escribir.
- **Menos pasos**: la recepción del equipo, la verificación y a quién se entrega se guardan solas al
  cambiarlas, sin botón —firmar sigue siendo un botón—; con
  patrón constante, la casilla del patrón ya trae el valor del punto; y un correctivo se cierra sin
  exigir la falla ni el diagnóstico.
- El ingreso del equipo, sus accesorios, los pasos del protocolo de un preventivo, la falla, el
  diagnóstico, la causa y los repuestos de un correctivo, y la verificación metrológica contra los
  patrones, con el error y la conformidad de cada lectura.
- Cerrar exige lo que el informe necesita —el ingreso, el resultado, la verificación completa y patrones
  vigentes— y **congela el informe**: corregir después el equipo, el cliente o la empresa no cambia un
  informe ya entregado.

### Firma digital y PDF

- **La firma del ingeniero vive en su cuenta**: la dibuja una vez en la ventana que abre su nombre, al
  pie de la barra lateral, y cada informe que cierra la copia. Esa ventana reúne también sus datos y
  cerrar sesión.
- **Quien recibe el servicio firma en la pantalla**, antes o después de cerrar el reporte, y la misma
  firma puede valer para ese reporte, para los de su área o para toda la orden. Quien recibe puede ser
  alguien de turno, con su nombre escrito, o uno de los supervisores del cliente, elegido de la lista.
- **El informe en PDF lo genera el servidor**, con el formato de la empresa, las dos firmas, la gráfica
  de error y un QR a su versión digital. La pantalla lo muestra y lo exporta.

### La empresa y las personas

- Los datos de la empresa que presta el servicio —membrete, logo, garantía, códigos de formato— se editan
  desde la aplicación; MalphasOS no lleva los de ninguna en su código. **Su ciudad se elige del catálogo**,
  con el mismo buscador que las sedes.
- Ingenieros, administradores y supervisores del cliente, **todos con cuenta**, que reciben en Keycloak
  en el mismo paso del alta. A una ficha que no la tenga se le da desde su ficha, con «Dar acceso».
- **Cada quien ve lo suyo**: un supervisor solo ve los datos de los clientes que supervisa, y la escalera
  de permisos separa al SuperUsuario del administrador. No ve el catálogo de la empresa ni «Nuevo
  cliente», y si todavía no supervisa a ninguno, la pantalla le dice que espere a que se lo asignen.
  Las fichas de su cliente y de sus sedes son de solo lectura, y las de sus órdenes y reportes nombran
  a quienes trabajan en ellos sin darle acceso a las demás personas del sistema.
- **El supervisor se nombra desde la ficha del cliente**, y es lo que decide qué clientes ve; el alta
  entrada desde la ficha lo nombra al terminar, y desde «Personas» el alta también deja elegir su
  cliente. Solo una persona de tipo supervisor se nombra: un ingeniero aprobaría su propio trabajo.
- **El correo de la cuenta**: uno de los correos de la ficha es el de Keycloak —con él también se
  entra—. Cambiarlo o corregirlo en la aplicación cambia la cuenta, y no se retira sin elegir otro. La
  consola de cuenta de Keycloak ya no deja a nadie cambiarse el correo ni el nombre por fuera.
- **Contraseñas**: la del alta es temporal y se cambia al entrar por primera vez; cada quien cambia la
  suya desde la ventana de su nombre. Si alguien la olvida, quien
  puede editarlo le pone una temporal desde «Personas», y al entrar con ella tendrá que cambiarla. La
  recuperación por correo («¿Olvidó su contraseña?») queda para cuando haya servidor de correo.

### Despliegue

- `docker-compose.prod.yaml`: un solo dominio con HTTPS automático detrás de Caddy, que es el único
  servicio que publica puertos; Keycloak en modo de producción, con un realm sin usuarios ni secretos
  escritos; y un respaldo diario de las dos bases con su restauración probada. Cómo instalarlo, en
  `DESPLIEGUE.md`.
- El frontend se configura al arrancar: la misma imagen sirve en cualquier dominio.

### Lo que no trae

- **Inventario, alertas de calibración y el módulo comercial** (RF-36, RF-37, RF-40, RF-41, RF-45 y
  RF-47): siguen previstos.
- **RF-04**, elegir las áreas antes de ver sus equipos: la pantalla muestra todas las de la sede a la vez.
  Es una desviación consciente.
- La exportación a Excel que menciona la ERS en su apartado 2.2, que no tiene requisito propio.
- El uso sin conexión, la foto en la hoja de vida y las alertas de vencimiento de los patrones.

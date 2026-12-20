---
name: arquitectura-frontend-malphasos
description: Como se construye el frontend de MalphasOS -Angular, por modulo de negocio, cliente generado desde OpenAPI- y por que cada pieza es el espejo de una del backend
tags: [frontend, arquitectura, angular, "describe:malphasos"]
source: Documentation/FrontendDesign/DeclaracionDeDisenoFrontend.tex
estado: estable
updated: 2026-12-20
---

# Arquitectura del frontend de MalphasOS

**Esta nota dice cómo se escribe código de frontend aquí.** Las decisiones y su porqué están en el documento oficial, `Documentation/wiki/documentos/declaracion-diseno-frontend.md` en `Documentation/`; esta nota es la versión operativa para quien va a construir. El sistema visual tiene nota aparte: [[sistema-de-diseno-malphasos]].

**Estado al 2026-10-03**: el proyecto existe, habla con el API desde un navegador y cubre **clientes, equipos con su catálogo, órdenes de trabajo, reportes de servicio y personas**, con **409** pruebas en 42 ficheros. (Decía **395** el 2026-10-02, y «decidido y sin escribir, no existe todavía el proyecto»: cierto hasta el **2026-09-13**.)

## El stack, y dónde vive

| Pieza | Elección |
|---|---|
| Framework | **Angular**. La versión se fija al crear el proyecto, no de memoria |
| Estilos | **Tailwind** con los tokens del manual de marca |
| Componentes | **spartan/ui** sobre Angular CDK |
| Datos de servidor | **TanStack Query**, adaptador de Angular |
| Formularios | Reactivos de Angular |
| Autenticación | `keycloak-angular` |
| Contrato | Cliente TypeScript **generado desde OpenAPI** y versionado |
| Pruebas | Unitarias · integración contra API simulada · extremo a extremo en login y crear orden |

**Vive en `malphasos-frontend/`**, hermano de `malphasos/`. Es una decisión de esta nota, no del documento oficial: el `CONVENCIONES.md` de la raíz decía que el código vivía **exclusivamente** en `malphasos/`, y esa frase se corrigió el mismo día porque describía un proyecto sin frontend.

## Por qué Angular: el espejo del backend

La razón de la elección no fue popularidad sino **correspondencia estructural**. Cada pieza del frontend tiene su equivalente exacto en el backend hexagonal, y eso permite razonar las dos mitades con el mismo vocabulario:

| En el backend | En el frontend |
|---|---|
| Puerto de entrada (`WorkOrderServicePort`) | Servicio inyectable del módulo (`WorkOrderApiService`) |
| `@PreAuthorize("hasAuthority('work-order.write')")` | Guard de ruta con la misma autoridad |
| Catálogo de errores por módulo | Catálogo de traducción por módulo |
| Módulo hexagonal (`workorder/`) | Carpeta de feature (`features/workOrder/`) |

**Lo que costó, y está escrito para que no se olvide**: el starter de autenticación del proyecto original estaba clasificado como `reusable:alta` y es React. Angular lo descarta. Es la **primera vez que el proyecto desecha algo marcado como reutilizable**. Ver la corrección en [[integracion-keycloak-frontend]].

## Estructura

```
malphasos-frontend/src/app/
  core/       sesion, interceptores, traduccion de errores
  shared/     componentes de interfaz, utilidades
  features/
    client/   equipment/   person/   location/   workOrder/
```

**Por módulo de negocio, con los nombres del backend**, y no por tipo técnico. Dos razones:

- El frontend del original está organizado en `pages/`, `services/` y `auth/`, y [[arquitectura-frontend]] dice explícitamente que ahí **no hay convención que copiar**.
- La matriz de trazabilidad relaciona requisitos con código. Si `features/workOrder/` se llama igual que el paquete del backend, la relación se lee sin traducir.

## Las capas dentro de un módulo, y la regla que las sostiene

| Capa | Responsabilidad |
|---|---|
| Cliente generado | Tipos y llamadas, producidos desde OpenAPI. **No se edita a mano** |
| Servicio del módulo | Encapsula TanStack Query y el cliente generado. Única puerta al servidor |
| Componentes | Presentación e interacción |
| Modelo de vista | Traduce entre lo que el API devuelve y lo que la pantalla necesita, cuando no coinciden |

> **Un componente nunca llama al API directamente.** Siempre pasa por el servicio de su módulo.

**Un servicio por agregado, no uno por módulo** — precisado el 2026-09-26 al construir la sección de clientes. Esta nota decía «servicio del módulo», y con cuatro agregados dentro de `client` —cliente, sede, área de servicio y encargado— eso habría sido el archivo más grande del frontend. El backend tampoco lo hace así: separa en `application/services/<agregado>/`. Lo que la regla protege —que TanStack Query no se escape a las pantallas— se cumple igual.

### La navegación tiene un solo origen, y desde el 2026-09-26 tiene dos niveles

`NAVEGACION` es la única fuente: **el menú y las rutas se derivan de la misma lista**, de modo que no puede haber un destino en el menú que no exista ni una página que el menú no ofrezca. Lo fija una prueba, y es el equivalente de `RestAuthorizationCoverageTest` del backend.

Una entrada puede tener **hijas**, y entonces cambia de naturaleza: **no tiene página propia**. `catalogo` no es una pantalla, es el sitio donde están sus cinco piezas, así que su ruta redirige a la primera y el menú la pinta como un **botón que despliega**, no como un enlace.

| Dónde | Qué hay |
|---|---|
| Barra lateral | `Catálogo ▾` despliega las cinco piezas debajo, cada una con su dirección. (Decía «Cabecera»: cierto hasta el **2026-10-10**, cuando el menú dejó de ser una fila) |
| Dentro de la sección | Una subnavegación con las mismas cinco, para saltar sin volver a la cabecera |
| URL | `/catalogo/fabricantes` — **se puede enlazar, recargar y volver con el botón de atrás** |

**Rutas y no pestañas con estado interno**, y las tres cosas de esa última fila son la razón. Además, cada pieza se convierte en **su propio trozo diferido**: quien entra a corregir una marca ya no descarga los modelos.

**El desplegable se abre al pulsar, no al pasar el ratón.** Con el ratón por encima no se puede navegar con el teclado y en un teléfono no hay ratón. Es un `button` con `aria-expanded` y `aria-controls`: sin lo segundo, un lector de pantalla se entera de que algo se abrió pero no de qué.

### El armazón es una barra lateral desde el 2026-10-10

Es la primera tanda del rediseño que el usuario eligió —la «sala de control», ver
[[hoja-de-ruta-producto]]—. Lo que cambió y por qué:

- **El menú está en dos bloques**, «Operación» y «Administración», y el bloque lo declara la propia
  entrada de `NAVEGACION` con `grupo`, igual que declara su autoridad. Un bloque que se queda sin
  destinos para la sesión **no pinta su rótulo**. Una prueba exige que toda entrada de primer nivel
  declare el suyo: sin ella, caería en «Operación» por omisión y nadie lo notaría.
- **Las órdenes de trabajo subieron al segundo puesto** y se llaman «Órdenes de trabajo»: son el
  trabajo del día.
- **En un teléfono la barra se esconde tras un botón** con `aria-expanded` y se abre a pantalla
  completa; elegir un destino la cierra. Es lo que cerró el menú que desbordaba —no se arregló la fila,
  se quitó—.
- **Entró cerrar sesión**, que no existía en ninguna pantalla: `Sesion.salir()` estaba escrito y nadie
  lo llamaba.
- Los iconos viven en el armazón y no en `NAVEGACION`, porque la lista la leen también las rutas, que no
  pintan nada.

### Los protocolos: un catálogo y una lista que se arrastra (2026-10-11)

La sexta pieza del catálogo —Catálogo › Protocolos— y, en el alta y la edición del tipo de equipo, el
bloque `app-protocolos-del-tipo`. Tres cosas que conviene saber antes de tocarlo:

- **El orden es la prioridad, y la decide quien ordena.** Se arrastra con `@angular/cdk/drag-drop` —que
  entró ese día: el diseño del frontend ya nombraba el CDK y no estaba instalado— y, como arrastrar no
  se puede con el teclado, hay además flechas de subir y bajar. Lo que viaja es la lista en orden; el
  servidor deriva la prioridad de la posición.
- **Se guarda con el botón del tipo**, como el bloque de verificación: el bloque emite lo que tiene por
  `cambio` y no guarda nada. En el alta son dos llamadas —crear el tipo y fijar sus protocolos— sin
  transacción entre ellas, y si falla la segunda la pantalla dice que el tipo **sí** se creó, para que
  nadie intente crearlo otra vez y choque con su propio nombre. La edición manda la lista siempre que se
  haya cargado, aunque nadie la tocara.
- **`parecidos.ts`** es la regla de «se parece»: el mismo nombre sin tildes ni mayúsculas, uno contenido
  en el otro, o una palabra de cuatro letras o más en común; los retirados no cuentan. La usan las dos
  pantallas donde se crea un protocolo, porque el usuario pidió que no fuera fácil repetirlos. Que los
  retirados no contaran no lo comprobaba nada hasta que una mutación lo destapó.

**Dos trampas que salieron**: el buscador **elige solo** cuando el texto coincide exactamente con una
opción, así que una prueba que escribe la etiqueta entera ve desaparecer la sugerencia que iba a pulsar
—en las de protocolos se escribe parte del nombre—; y su aviso de «catálogo vacío» salía también cuando
lo que pasaba es que ya estaban todos elegidos, que es otro caso y ahora lo dice.

### El inicio es una agenda desde el 2026-10-10

Tercera tanda del rediseño. Tres piezas que la agenda trajo y que sirven fuera de ella:

- **`core/fechas.ts`**: fechas de calendario en la zona local —`fechaIso`, `desdeIso`, `lunesDe`,
  `sumarDias`— y el token **`HOY`**, que las pruebas fijan. Es la tercera vez que una pantalla depende
  del día: la hoja de vida cayó dos veces en la fecha de Greenwich, y esta vez las funciones existen
  antes de que nadie las necesite a mano.
- **`Sesion.identificador()`**: el `sub` del token, que es también el de la persona —el backend da a
  cada persona el identificador de Keycloak—. «Solo mis órdenes» no pregunta quién soy.
- **`proveerApiVacio()`** en `src/testing/entorno.ts`: un servidor que responde `[]` al instante. Lo
  necesitó el armazón cuando el inicio empezó a pedir datos: sus pruebas usan `whenStable()`, y en
  zoneless una petición pendiente lo espera para siempre.

La consulta del periodo cuelga de `['ordenes']`, así que programar, iniciar o anular una orden refresca
también la agenda: la invalidación es por prefijo. Y **quien no lee órdenes no ve la agenda**, no
porque se oculte sino porque no se pinta: pediría un periodo que el servidor le negaría.

### Las claves de caché son jerárquicas, y eso es lo que evita el defecto clásico

`['clientes'] → ['clientes', id] → ['clientes', id, 'sedes'] → ['sedes', id] → ['sedes', id, 'areas']`.

TanStack Query invalida **por prefijo**, así que una escritura sobre un cliente alcanza sola a su ficha y a su lista de sedes. Sin eso hay que acordarse de invalidar cada pantalla que mira el mismo dato, y el día que alguien lo olvide el síntoma es «creé algo y no aparece hasta recargar». Está fijado por pruebas: cada escritura comprueba que **sale una segunda consulta**, y quitar la invalidación las pone rojas.

Lo que **no** se invalida también es una decisión: renombrar un área no toca la rama del cliente, porque la lista de sedes de un cliente no dice nada de sus áreas.

Esa regla no es estética: **es lo que acota el riesgo de TanStack Query**, cuyo adaptador de Angular se distribuye con el sufijo `experimental` en el nombre del paquete. Si su API cambia entre versiones, lo que se toca son los servicios de módulo y no cada pantalla.


### La lista de verificación del reporte y la hoja de vida (2026-10-11)

Cierran la tanda 5 del rediseño. En el reporte, **cada paso se guarda al pulsarlo** y la respuesta —el
reporte entero— entra en la caché con `setQueryData` en lugar de invalidar: es la primera escritura de
este frontend que no recarga, y lo justifica la frecuencia, una petición por casilla. En la hoja de vida
la sección «Protocolo preventivo» pinta la lista del tipo, y necesitó `list-style: decimal` propio,
porque los estilos base de Tailwind quitan los marcadores y el número ahí es la prioridad. Ver
[[dominio-reporte-servicio]] y [[hoja-de-vida]].

### El listado de equipos filtra en el servidor (2026-10-11)

Primera pantalla de la segunda fase del rediseño. Hasta ese día cruzaba la lista entera de unidades con
cuatro listas del catálogo y una petición por área; ahora es **una petición por página**, con
`placeholderData: keepPreviousData` para que la tabla no se vacíe al cambiar de página o al escribir.
Tres detalles:

- **El buscador espera 300 ms** —`ESPERA_DEL_BUSCADOR_MS`— antes de preguntar, y la prueba comprueba
  que antes de ese plazo no sale nada.
- **Cambiar cualquier filtro vuelve a la primera página**: la tercera de otra búsqueda no significa nada.
- **Angular quita el blanco entre dos elementos**, así que «Balanza» y «Kern» en dos `span` se leían
  «BalanzaKern». Va un `&ngsp;`, que es un espacio que Angular conserva.

`fechaCorta` salió de la hoja de vida a `core/fechas.ts`, con su cuidado de no pasar por `Date` en UTC.
Ver [[dominio-equipo-mantenimiento]].

### La ficha de la orden, sobre el mismo listado (2026-10-11)

Segunda pantalla de la segunda fase. Su alcance sale del listado de equipos **pedido por
identificadores** —`EquipoApi.resumenDe`—, que trae tipo, modelo, hoja de vida y área en una petición;
antes cruzaba la lista entera de equipos con una petición por área. Con eso `AreaApi.variasPorId` se
quedó sin consumidores y **se retiró**. Los encargados del sitio solo se piden con `engineer.read`:
`EncargadoApi.listar` admite ahora la misma señal de habilitado que `ClienteApi.listar`.

**Una prueba que no veía nada**: «sin `engineer.read` no se piden los encargados» pasaba con la guarda
quitada, porque el ayudante `abrir()` respondía a esa petición antes del `expectNone`. Un
`expectNone` después de un ayudante que consume peticiones no comprueba nada; hay que mirar antes de
responder.

### Clientes, sedes, personas y catálogo: contar sin cruzar el borde (2026-10-11)

Las últimas cuatro pantallas de la segunda fase cuentan cosas de dos módulos: sedes y áreas son de
`client`, equipos y servicios de `equipment`, y **`client` no conoce a `equipment`**. Cada módulo publica
su resumen —`GET /headquarters/summary` y `GET /client-equipments/summary`— y la suma se hace aquí, en
`features/client/conteos.ts`, por cliente o por sede. Un único endpoint con todo habría obligado a uno
de los dos a cruzar el borde.

Tres cosas que salieron de construirlas y valen para lo que venga:

- **Cada consulta sale solo con su autoridad.** `ClienteApi.listar`, `SedeApi.resumen`,
  `EquipoApi.conteoPorArea`, `EncargadoApi.listar`, `PersonaApi.listar`, `OrdenApi.listar` y
  `UbicacionApi.listarCiudades` admiten una señal que las apaga. El grupo `clients` no lee equipos,
  ciudades ni personas, y pedirlos era un 403 por pantalla. **Y la prueba de que no se piden tiene que
  mirar antes de responder**: tres veces un ayudante que respondía todo lo pendiente hizo pasar una
  prueba con la guarda quitada.
- **Angular quita el blanco entre dos elementos.** Salió cinco veces en estas pantallas —«BalanzaKern»,
  «900123456NIT jurídico»—, siempre en la prueba y nunca a la vista. Va un `&ngsp;`.
- **Una tabla que se desplaza en un teléfono tiene que estar posicionada.** El texto oculto de una
  cabecera es `position: absolute` y, sin un ancestro posicionado, se coloca respecto a la página: estiró
  el catálogo a 483 px de ancho. Lo arregla `position: relative` en `.tabla`, una vez para todas.

Y una de un dato ya existente: `ClienteApi.detalle` pedía `/clients/` a secas mientras su identificador
no había llegado. Lo destapó la ficha de la sede, que pide el cliente cuando llega la sede.
## Autenticación y autorización

El patrón del original se conserva aunque su código no: instancia única, inicio de sesión al arrancar, refresco del token antes de que expire, cierre de sesión si el refresco falla. Flujo de código de autorización con **PKCE**, que es el correcto para un cliente público.

Dos precisiones que evitan un malentendido peligroso:

- **El frontend no autoriza: oculta.** Esconder un botón mejora la experiencia; el permiso lo comprueba el servidor en cada llamada. Un frontend que «protege» una operación no protege nada.
- **El vocabulario de autoridades no se duplica a mano.** Sale del token y se contrasta con el del backend. Dos listas escritas por separado se desincronizan, y este proyecto ya tiene precedentes documentados de eso.
- **Y desde el 2026-09-26 hay prueba de que los literales de las rutas existen.** Ocurrió lo que la advertencia anterior anunciaba: las rutas de las sedes se escribieron con `headquarter.read` y `headquarter.write`, que **no existen** —las sedes las protege `client.*`—. Nada fallaba: el guard mandaba a `/sin-permiso` y la pantalla quedaba inalcanzable para todo el mundo, incluido el administrador. Una prueba lee ahora `app.routes.ts`, extrae cada `requiereAutoridad('…')` y exige que el realm conceda ese rol; otra comprueba que la lista no esté vacía, para que no pase en vacío. Es el equivalente de `RestAuthorizationCoverageTest` en el otro extremo de la línea.

**La foto de un equipo se encuadra con `ngx-image-cropper`** (2026-11-08), la primera librería de imagen
del frontend, fijada en 9.1.7: el encuadre vive en `shared/foto/encuadre-de-foto.ts`, y en las pruebas de
la hoja de vida se sustituye por uno falso con el mismo selector, porque necesita un lienzo que jsdom no
tiene. La reducción a PNG de 400 px, `shared/foto/reducir-foto.ts`, es inyectable por lo mismo. Ver
[[decisiones-tecnicas-malphasos]].

**Ocultar exige saber qué se puede**, y eso se lee con `Sesion.puede(...)` **como señal calculada**, no como booleano: las autoridades se releen en cada evento de Keycloak —renovación de token incluida—, y un valor calculado en el constructor se quedaría con el de entonces.

**Y expande en dos escalones desde el 2026-11-08**, como `ApiAuthority.expand`: `super.admin.full` concede todo, y `admin.full` todo **menos lo que empieza por `super.`**. Hasta ese día la sesión conocía un solo escalón, y un administrador veía el alta de ingenieros y administradores —que exige `super.person.write`— para recibir un 403 del servidor. Lo destapó la pantalla de importar datos antes de escribirla. Se reconoce el escalón **por el prefijo**, la convención del backend, y no por una lista copiada. La prueba contra el realm no lo podía ver: comprueba que las autoridades existen, no qué concede cada una.

**Lo que un grupo no puede leer no se disimula.** El grupo `clients` no tiene `location.read` ni `person.read`, de modo que para esos usuarios el catálogo de países y la lista de personas responden 403. La pantalla distingue entonces **«no tiene» de «no se pudo consultar»**: decir «sin país» de un cliente que sí lo tiene es afirmar algo falso, y es lo que hacía la primera versión.

Las 19 autoridades y qué protege cada una, en [[modelo-de-permisos]].

## El contrato se genera, no se escribe

Los tipos y las firmas salen de los documentos OpenAPI que el backend publica por módulo. **Si el backend renombra un campo, el frontend deja de compilar.** Escribirlos a mano convierte ese mismo cambio en un fallo en ejecución, o en ninguno.

**Lo generado se versiona.** Así el proyecto compila sin backend levantado y los cambios del contrato aparecen como diferencias revisables.

Encaja con lo que el backend ya hace: tres de sus grupos de OpenAPI —`client`, `equipment` y `work-order`— tienen prueba que verifica que el grupo contiene sus recursos. Ver [[openapi-swagger]].

## Traducción de errores

Un catálogo por módulo traduce cada código a un mensaje en español, con uno genérico de respaldo.

El backend se tomó el trabajo de mantener **tres familias distintas** —«no existe», «datos inválidos» y «conflicto de estado»— y nunca comparte códigos entre ellas. **Si el frontend las funde en «ha ocurrido un error», tira a la basura esa decisión.** Se presentan distinto: lo que no existe dice qué referencia falló; lo inválido señala el campo; el conflicto dice qué impide la operación **ahora**.

La redacción sigue el tono del manual de marca — ver [[sistema-de-diseno-malphasos]].

## Un formulario que declara cuántas cosas tiene (2026-10-03)

El bloque de verificación de un tipo de equipo es el primero de este frontend con **un contador que
despliega paneles**, y el patrón vale para lo que venga: «Tipos de verificación: 2» crea dos paneles, y
dentro de cada uno «Cuántos puntos: 3» crea tres casillas de valor.

- **El contador no es un dato, es un control.** No se guarda ni se envía: lo que viaja es la lista. Un
  número que tiene que coincidir con el número de elementos se desincroniza, y la cuenta se deriva
  contando. Bajarlo quita los últimos, y la pantalla lo dice en voz alta porque nada se ha guardado
  todavía.
- **Un componente por panel, no un bucle dentro de uno grande.** Cada panel tiene su propia consulta de
  unidades, que depende de **su** magnitud: con un solo componente habría que mantener a mano un mapa de
  consultas por índice. `viewChildren` recoge los paneles para que el padre les pida pintar sus errores
  al intentar guardar.
- **La pantalla refleja las reglas del servidor, no las descubre a golpes.** Las unidades que ofrece son
  las de la magnitud elegida —el esquema ata el par con una foránea compuesta, así que ofrecer otra sería
  ofrecer un 409— y una magnitud ya usada por otro panel **no se ofrece**, porque un tipo se verifica una
  sola vez en cada magnitud. Al cambiar de magnitud se suelta la unidad: conservarla dejaría el panel en
  el único estado que el servidor rechaza.
- **Cero es una respuesta, no un hueco.** Sin paneles, el formulario es válido y significa que a ese tipo
  no se le verifica nada. Antes eso se decía dejando un desplegable vacío.

### Una clave de caché puede estar en el prefijo equivocado

`CatalogoApi` invalida `['catalogo']` entero en cada escritura, que es lo que evita «creé algo y no
aparece». El catálogo metrológico entró con la clave `['catalogo','magnitudes']` y, por tanto, **se
volvía a pedir cada vez que se daba de alta una marca** — 20 magnitudes y sus unidades que nunca cambian.
Vive ahora en `['metrologia', ...]`, fuera del prefijo invalidable, con `staleTime: Infinity`.

**Lo encontró una prueba**, no una lectura del código: acabó con dos peticiones abiertas después de
guardar y `http.verify()` lo dijo. La regla que queda: **una clave dentro de un prefijo que se invalida
en masa es una recarga periódica disfrazada**, y conviene preguntarse si el dato se invalida alguna vez.

### Un `afterEach` que no limpia contamina el fichero siguiente

Siete pruebas hacían `http.verify()` y después `desinstalarAlmacenamiento()`. Cuando `verify()` lanza
—una petición sin responder—, **la limpieza no corre**: el doble de `localStorage` se queda instalado y
el fichero siguiente hereda lo que el anterior guardó. Así es como `historial.spec.ts` falló con
«expected ['a'] to deeply equal []» sin tener nada que ver con el cambio.

Es la **variante con contaminación** del fallo del 2026-09-28 —«un fallo en `afterEach` se lee como
ochenta y seis»—, y la diferencia importa: aquella bloqueaba el desmontaje del TestBed, esta deja basura
en un global. Las siete llevan `try/finally`. **La regla: todo lo que se instala en `beforeEach` se
desinstala en `finally`, nunca después de una aserción.**

## Pruebas

Mismo listón que el backend, que llega a este punto con **834** pruebas y la costumbre de verificar por mutación. El frontend va por **409**, contadas el 2026-10-03. (Decía **368** y 812 el 2026-09-28, **154** el 2026-09-26, y antes 624 del backend sin citar las del frontend, que entonces no existían.)

| Nivel | Qué cubre |
|---|---|
| Unitarias | Validación de formularios, guards, traducción de errores, lógica de los servicios |
| Integración | La pantalla completa contra un API simulado, **con los códigos de error reales** |
| Extremo a extremo | Login y crear una orden, contra el sistema real |
| Accesibilidad | Analizador automático sobre cada pantalla, dentro de las de integración |

**El API simulado responde con los códigos reales.** Simular un error genérico probaría que la pantalla muestra algo, no que muestra lo correcto.

### Zoneless: `whenStable()` no se puede esperar con una petición en vuelo

Encontrado el 2026-09-26, y costó una tanda de pruebas que **agotaban su tiempo en vez de fallar**: la aplicación es zoneless y una petición HTTP sin responder cuenta como **tarea pendiente**, así que `await fixture.whenStable()` mientras hay una en vuelo no termina nunca. Se espera por **tics vacíos** —`setTimeout(0)` más `detectChanges()`— hasta que la señal llega al DOM, y por tics y no por milisegundos porque un retardo fijo es una carrera lenta.

Los ayudantes viven en `src/testing/pantalla.ts` —`asentar`, `responderA`, `atenderRefresco`— en lugar de copiarse en cada pantalla, que es lo que estaba a punto de pasar. Los del catálogo de equipos, en `src/testing/catalogo.ts`, y ahí está escrita otra trampa: **`http.match()` consume las peticiones que casan**, así que no sirve para preguntar si una existe — preguntar y responder tienen que ser la misma operación.

### Un formulario reactivo no es una señal

Un `computed()` que lea `formulario.getRawValue()` **no vuelve a calcularse nunca**: no tiene de qué depender, y con `OnPush` se queda con el primer valor para siempre. Los métodos llamados desde la plantilla sí se reevalúan en cada ciclo; los calculados, no. Donde hace falta reaccionar a lo que se escribe —desplegables encadenados, avisos que dependen de lo elegido— el valor entra como señal con `toSignal(formulario.valueChanges)`. Encontrado el 2026-09-26 escribiendo el panel que crea un modelo.

### La invalidación de caché no siempre se espera

TanStack aguarda la promesa que devuelve `onSuccess` antes de resolver la mutación. En un servicio normal eso es lo correcto: cuando la mutación termina, la lista ya está fresca. **En una cadena de cinco altas seguidas es un freno**: cada paso esperaba la recarga completa del catálogo que no necesitaba. En `CatalogoApi` la invalidación se lanza sin esperarla, y lleva escrito el porqué. Se descubrió porque la prueba del panel **se colgaba en el segundo paso en vez de fallar**.

### Un control añadido a un formulario desactivado nace activo

Encontrado el 2026-09-28 en la tabla de verificación de un reporte, y **el defecto era invisible desde el código**: el formulario se desactiva cuando el reporte está cerrado, pero las casillas se crean más tarde —cuando llega el tipo del equipo, cuatro consultas después— y un control que se añade a un formulario ya desactivado **no hereda ese estado**. La tabla de un reporte cerrado se podía teclear; el servidor lo habría rechazado, pero la pantalla estaba ofreciendo algo que no existe.

La regla que queda: cuando el contenido de un formulario se construye desde datos asíncronos, **el estado activo/desactivado se aplica también al reconstruirlo**, no solo cuando cambia la condición. Lo encontró la prueba del caso no editable, que es de las que parecen tontas hasta que pasa esto.

### Un `input.required()` no se puede leer en el constructor

Encontrado el 2026-10-02 en el alta de una persona, con las nueve pruebas del archivo en rojo y el mismo mensaje: *«Input is required but no value is available yet»*. El valor de una entrada llega **después** de construir el componente, así que cualquier lógica que dependa de ella —aquí, qué campos son obligatorios según la clase de alta— va en un `effect()`, donde se lee cuando ya está.

Y si esa lógica **pone** algo, tiene que **quitarlo** en la misma pasada: el router puede reutilizar el componente al pasar de una clase de alta a otra, y un validador que solo se añade se queda pegado.

### Un selector de prueba laxo pulsa el botón equivocado

Del mismo día, y es el que de verdad deja pasar defectos. El ayudante de las pruebas buscaba el botón por **texto parcial en toda la página**, y la ficha de una persona tiene **tres botones «Retirar»** —la persona, un correo, un teléfono— y dos que empiezan por «Añadir». La prueba pedía retirar un correo y **estaba retirando a la persona**; lo delataron dos aserciones que esperaban una petición que nunca salía.

La regla que queda: **texto exacto y clic acotado a su sección**. Un `includes` sobre todo el documento es una prueba que puede estar verificando otra cosa.

### Un fallo en `afterEach` se lee como ochenta y seis

También del 2026-09-28, y es la trampa de diagnóstico más caras de esta sesión. Una prueba dejó **una petición sin responder**; el `http.verify()` del `afterEach` lanzó, y esa excepción **impidió a Angular desmontar el TestBed**. Las once pruebas siguientes fallaron con «el módulo ya está instanciado», los trabajadores del corredor se contaminaron entre sí y el recuento llegó a **86 fallos en archivos que nadie había tocado** —clientes, armazón— con recuentos distintos en cada ejecución.

Dos cosas que conviene llevarse:

- **Un solo fallo de limpieza se disfraza de regresión general.** Ante decenas de fallos en archivos no tocados, buscar el **primero por orden de ejecución** en vez de leer el total: aquí el resto era humo.
- **La causa era drenar las peticiones en una sola pasada.** La recarga que provoca invalidar la caché no sale en el mismo tic que la escritura, así que un único `http.match()` encuentra la lista vacía y la petición llega después. Se drena en vueltas, sin salir en la primera vacía.

### Montar el TestBed dentro de la prueba solo funciona una vez

El entorno de pruebas de Angular reinicia el TestBed en un `beforeEach` propio, de modo que **la primera prueba monta bien y la segunda encuentra el módulo ya instanciado**. Montar va en el `beforeEach` del archivo; para cambiar de autoridades en un caso concreto, `TestBed.resetTestingModule()` y volver a montar, que es lo que hacen las pantallas con permisos distintos.

### `responderA` contesta la primera petición y se traga las demás (2026-12-20)

Lo destapó la segunda ronda completa de mutaciones. `responderA`, en `src/testing/pantalla.ts`, toma con `match()` **todas** las peticiones pendientes que casan y contesta **la primera**: una prueba de «un segundo clic no manda una segunda petición» escrita con él **pasa aunque salgan dos**, porque la segunda ya se consumió sin que nada la cuente. Las pruebas de doble clic o de petición repetida usan **`expectOne`**, que falla si hay dos. Es la misma familia que la trampa de `http.match()` de arriba, vista desde el otro lado: lo que consume peticiones no sirve para contarlas.

### Una «muerte» por tiempo agotado no es una muerte (2026-12-20)

En la misma ronda, cuatro mutaciones «morían» con la suite completa y **sobrevivían al repetirlas solas**: la prueba que las mataba era una lenta (501 equipos, con tope de 5 s) y se agotaba por la carga de correr tres carriles a la vez, no porque la regla estuviera cuidada. **Una muerte por `Timeout` se repite sola antes de contarla**, y si sobrevive tiene que ganar una prueba que la mate de verdad.

### Un `node_modules/node_modules` que apunta a sí mismo rompe la copia (2026-12-20)

Es del **entorno** y no del repositorio: la copia principal del frontend trae un enlace `node_modules/node_modules` a sí mismo, y al copiarla a otro árbol Angular se resuelve dos veces (NG0203) y la base cae en 2303 pruebas. Se borra el enlace **en la copia**, no en el original. Quien arme un worktree para correr la batería lo comprueba antes de culpar a las pruebas.

## La ventana de la sesión (2026-10-17)

El nombre al pie de la barra lateral es un botón que abre `VentanaDeUsuario` (`features/person/ventana/`):
datos de la ficha por `GET /persons/me`, la firma digital con su lienzo y cerrar sesión. **Es el primer
diálogo modal de este frontend**, y por eso el primero que usa `CdkTrapFocus` de `@angular/cdk/a11y`:
el foco queda dentro mientras está abierta, Escape la cierra y **el armazón devuelve el foco al nombre**,
que es de donde salió —hay prueba, y quitar esa línea la tumba—. En escritorio sale pegada al pie y
oscurece el contenido, no la barra; en un teléfono ocupa la pantalla sobre el menú abierto y «Volver al
menú» la cierra. La consulta de la ficha la comparten el armazón —para el rol bajo el nombre— y la
ventana, por clave. Sustituye a la página «Mi firma». Ver [[decisiones-tecnicas-malphasos]].

## Listas largas: se pinta por tandas (2026-12-04)

La lista de órdenes llegó a 2811 filas con la carga real y pintarlas todas era lo que se notaba. **Se pinta de 15 en
15** con la directiva común `appAlLlegar` (`shared/al-llegar/`): se pone en el botón «Ver más» del final y avisa
cuando está a punto de entrar en pantalla. El botón se queda, para el teclado y donde no hay
`IntersectionObserver` —incluido el entorno de pruebas, que se recorre pulsándolo—. **Los datos llegan enteros**:
filtros, cuentas y orden siguen sobre todas, y lo que se reparte es el dibujo. La tanda vuelve a la primera con
`linkedSignal` cuando cambia lo que la define —filtro, búsqueda, orden—, no cuando los datos se refrescan por
detrás. Y un listado no cruza nombres con otras listas si el servidor puede mandarlos: cada orden trae ya los de
su cliente y su sede. Ver [[decisiones-tecnicas-malphasos]].

## La captura de la calibración: lo que se aprendió (2026-12-11)

La pantalla del reporte de calibración (`features/report/calibracion/`, mergeada por `ba77c2ca`) dejó tres reglas
que valen para cualquier pantalla que guarde por bloques. El porqué y las reglas de los errores, en
[[decisiones-tecnicas-malphasos]].

- **`linkedSignal` para lo que se pinta de un servidor y se rehace con la respuesta de un guardado.** Una señal
  enlazada a la entrada que también recibe la respuesta del guardado se rehace con lo que el servidor contestó, sin
  esperar a que la consulta se entere —la respuesta entra en la caché antes de que la mutación avise, y la consulta
  la ve un tic después—. Esperar ese tic y apagar «pendiente» rehacía el bloque con lo de antes: «31,0» pasaba a
  «31». Lo escrito que vale lo mismo que lo guardado se queda como se escribió.
- **Una línea de estado va junto a un aviso, nunca dentro.** Un `role="status"` dentro de un `role="alert"` hace que
  lectores como NVDA y JAWS relean el aviso entero con cada cambio de la línea. Va como hermano justo después, nace
  con el aviso y vacía para que su primer cambio se anuncie (WCAG 4.1.3). Y el foco que se queda sin su botón va a
  un destino que se dice, el título del trozo o el botón que lo sustituye (WCAG 2.4.3); un botón que no debe perder
  el foco mientras trabaja se marca `aria-disabled` en vez de `disabled`.
- **Qué fallo rehace lo escrito y cuál lo conserva.** Solo 400, 404, 409 y 422 son una decisión del servidor y
  rehacen el bloque con lo guardado; 401, 408, 429, 5xx y la red conservan lo escrito y ofrecen «Volver a guardar»
  (el 401 dice que la sesión expiró), y el 403 dice que falta el permiso, sin reintento. La máquina de guardar vive
  una vez en `EstadoDeGuardado`, que se crea con `injectEstadoDeGuardado` —como `injectQuery`: un servicio que
  necesita el contexto de inyección lo dice con el nombre de su función de creación y no con un `new` que solo
  funciona en un inicializador—.

## El editor de la plantilla de calibración: lo que se aprendió (2026-12-11)

> **Corregido el 2026-12-15 (`V75`)**: `calibracion-del-tipo` se renombró a `calibracion` (`git mv`) y el editor deja de ser «el de un tipo»: edita **una calibración** con nombre y familia, y los tipos se le asocian
> (ver «Calibraciones compartidas», más abajo). Las cuatro reglas de abajo valen igual.

El editor del catálogo (`features/equipment/catalogo/calibracion-del-tipo` e `incertidumbres-del-patron`, mergeado por
`0723511a`, solo frontend) dejó cuatro reglas que valen para cualquier pantalla que comparta datos con otra:

- **Dos cosas con casi el mismo nombre se nombran distinto.** Lo que se edita en el catálogo es el
  `ParametroDePlantilla` de `PlantillaDeCalibracionApi`; lo que se captura en un reporte es el `ParametroDeCalibracion`
  de `CalibracionApi`. Y la raíz de las claves de caché de cada uno dice de quién es —`['plantilla-de-calibracion', …]`
  contra `['reportes', id, 'calibracion']`—: una invalidación por prefijo o por predicado que buscara la palabra
  `calibracion` se llevaría las dos.
- **Una ruta, una consulta.** Los patrones que admite cada parámetro los pedían el catálogo y la captura con dos
  consultas y dos claves, y una escritura caducaba solo una de las dos. Hay **una**, con la clave
  `['plantilla-de-calibracion', idTipo, 'patrones']`, **en el servicio que es dueño de la ruta y de las escrituras que
  la cambian**; el otro módulo la lee de ahí.
- **Quien escribe en un módulo caduca lo de los otros que lo muestran, por una función del dueño y no deletreando la
  clave.** Guardar una plantilla caduca la calibración de todos los reportes (`CalibracionApi.esClaveDeCalibracion`),
  porque la clave de un reporte no dice de qué tipo es y un borrador abierto dentro de los 30 s de frescura se
  pintaba con los bloques de antes.
- **Un formulario que se guarda entero no se guarda si no llegó entero**, y **guardar no lo rehace**: la respuesta solo
  pone a cada parámetro el identificador que el servidor le dio, por posición, y el formulario se rehace únicamente si
  la lista no coincide por nombre y orden; Enter en un campo de búsqueda **dentro** del formulario no lo envía.

## La pantalla de los patrones de una orden de calibración: lo que se aprendió (2026-12-14)

La pantalla `ordenes/:id/patrones` con su bloque para un tipo que se calibra (`features/workOrder/patrones/`, mergeada
por `bbd131ea`, solo frontend) dejó tres reglas que valen para cualquier pantalla que edite una lista a partir de lo que
el servidor guardó. El porqué de la pantalla, en [[decisiones-tecnicas-malphasos]].

- **`linkedSignal` para lo que el usuario marca sobre lo que el servidor guardó, y la edición sin guardar no se pisa.**
  Lo marcado se llenaba una sola vez con lo guardado: si la orden cambiaba después —otra pestaña, otra persona, el
  servidor poniendo solo el único patrón válido—, la casilla seguía sin marcar y «Guardar» quedaba activo con un cambio que
  nadie hizo, y guardarlo quitaba el patrón de la orden y de cada reporte abierto. Una `linkedSignal` sobre la entrada
  `guardados` sigue al servidor **mientras no haya nada sin guardar**; si el usuario ya tocó una casilla, lo marcado a
  mano se conserva. Es la misma herramienta de la captura de la calibración, aplicada a una lista y no a un número.
- **Un nombre de clase con punto no se enlaza con `[class.x]`.** Angular parte el nombre del enlace por los puntos:
  `[class.mt-1.5]` pone la clase `mt-1` y la `.5` se pierde, sin error ni aviso, de modo que el margen sale distinto del
  dibujado. Una clase de Tailwind con punto (`mt-1.5`, `gap-0.5`) condicional se escribe con `[class]="cond ? 'mt-1.5' :
  ''"`, que es lo que hizo la rama, y una prueba que mira la clase puesta lo caza.
- **Un nodo que describe a un control no puede entrar también en su nombre.** El nombre accesible de cada casilla era la
  fila entera, con la columna de `U` incluida, y esa misma columna la describía (`aria-describedby`): el lector la leía
  dos veces. Se le puso `aria-hidden="true"`, que la saca del nombre calculado desde el contenido; **el nodo sigue siendo el
  destino de `aria-describedby`**, y una referencia oculta se lee igual como descripción, de modo que la columna se lee una
  sola vez y el nombre queda en la ficha. Y un botón que no debe perder el foco mientras
  trabaja lleva `aria-disabled` y no `disabled` (WCAG 2.4.3), con el clic ignorado.

Ver [[decisiones-tecnicas-malphasos]].

## Las ventanas sobre una pantalla: lo que se aprendió (2026-12-14)

«Elegir patrones» pasó a ser una ventana sobre la ficha de la orden (`features/workOrder/patrones/ventana-patrones-de-la-orden.ts`,
mergeada por `e433fefd`, solo frontend). Es la segunda ventana de la ficha, tras «Añadir equipos», y dejó cuatro reglas que
valen para cualquier ventana que se construya sobre una pantalla. El porqué de la decisión, en [[decisiones-tecnicas-malphasos]].

- **Una ventana que encuadra una pantalla existente la embebe con `enVentana`**, no la copia. La página gana una entrada
  `enVentana = input(false)` y una salida `cerrado`; con ella no pinta su título —la ventana ya lo dice— y en vez del enlace
  de vuelta lleva un pie con «Cerrar». La ruta de la página se queda para un enlace guardado y tiene su prueba, porque quitarla
  no rompía nada. Es el patrón de `AgregarEquipos` y de `PatronesDeLaOrden`.
- **El foco vuelve a quien abrió la ventana solo si sigue en la página.** Quien abrió puede haber desaparecido (la orden se
  ejecuta o se anula con la ventana abierta y su botón se va) o no haberse guardado nunca (Safari y Firefox en macOS no
  enfocan un botón al pulsarlo). Se comprueba `isConnected` y, si no, el foco va al título de la ficha, que lleva
  `tabindex="-1"` para poder recibirlo desde el código. El ayudante que lo recuerda es **uno solo** para las dos ventanas, y
  una prueba de cada una vigila que vuelva a su propio botón.
- **Toda ventana modal atrapa el foco (`cdkTrapFocus`)**, y la de «Añadir equipos» no lo hacía hasta este día: con Tab se
  llegaba a la ficha de debajo y se podía abrir la otra ventana encima, y como las dos guardan a quién devolver el foco en el
  mismo sitio, la segunda pisaba a la primera. Un pie fijo, además, necesita un `scroll-padding-bottom` del alto del pie, o
  tapa el control que tiene el foco.
- **Una ventana que mide lo que su contenido y lleva un pie al fondo se construye con una cadena de `flex-col` y `flex-1`
  del diálogo a la raíz de la página**, no con un `min-h-full` contra un padre sin alto definido, que no garantiza nada. Y
  **una clase de Tailwind con corchetes (`max-w-[68rem]`) no se enlaza con `[class.x]`**: Angular parte el nombre por los
  puntos y los corchetes, sin error ni aviso. Se enlaza con `[class]` y **la cadena entera** (`'… ' + (ancha ? 'max-w-[68rem]'
  : 'max-w-[52rem]')`). Es la misma trampa de `[class.mt-1.5]` de la sección anterior, ahora con corchetes.

Lo que no se hizo y queda como deuda: **el marco de las ventanas está copiado** en cada componente en vez de factorizarse —ver
[[deuda-tecnica-y-riesgos]]— y esta ventana, como las demás, descarta sin preguntar lo que no se guardó.

## Calibraciones compartidas: lo que se aprendió (2026-12-15, `V75`)

Las pantallas de Catálogo › Calibraciones (mergeadas por `89e063af`, 22 commits, rama `feat/shared-calibration-templates-screens`, hecha en paralelo con el backend contra el contrato del diseño y pasada después al
contrato generado) dejaron estas reglas para quien las toque:

- **Una pieza común que gana opciones las gana apagadas.** `app-buscador` lo usan **19 plantillas**; para el bloque de tipos ganó `detalle`, `detalleFuerte` y `desactivada` en cada opción, un rótulo «Usados hace
  poco», una lupa opcional y una ayuda enlazada. El rótulo y la lista alta van tras `rotularRecientes`, **apagado por defecto**: las demás pantallas quedan idénticas, y por eso QA corrió la batería entera. Y `elegida` **se emite solo desde `elegir()`**, no desde `valueChanges`: añadía «Termómetro» al escribir camino de «Termómetro infrarrojo». Una opción desactivada tampoco se elige al
  escribir su nombre.
- **Las pantallas de lista que viven dentro del Catálogo no llevan cabecera propia** (la lista de calibraciones, como Protocolos): el botón «Nueva calibración» es la `AccionDelCatalogo` de arriba a la derecha, y su
  cuenta sale de la lista porque `/catalog/counts` no la trae. «Nueva» no es una ruta aparte sino `catalogo/calibraciones/nueva?familia=&nombre=` sobre la ruta `:id`, y una calibración sin guardar no puede tener
  tipos asociados (el bloque lo dice).
- **La estructura con la que nace cada familia la arma el frontend** (`plantilla-de-calibracion.ts`; el servidor solo valida las reglas de familia): `BALANZAS` nace con «Masa» fija con candado, kg, exactitud con cinco
  puntos vacíos, posiciones y repetibilidad; `TERMOMETRIA` con «Temperatura» en °C y cinco puntos libres, y conserva «Añadir parámetro» con las unidades de la familia.
- **Un valor que se escribe una vez en pantalla y viaja por cada fila**: el EMP es un solo campo por parámetro y al guardar se copia a cada punto y posición; «EMP distinto por punto» abre la columna, y una calibración
  guardada cuyos puntos no comparten el EMP se pinta ya abierta. El contrato no cambió. **El conmutador va sin `aria-pressed`** y el «Quitar» apagado va con `aria-disabled`, para no perder el foco.
- **Lo que se dibuja y no se guarda** (la regla del alcance y el plato visto desde arriba, ambos SVG) se recalcula con `toSignal(valueChanges)`, lleva `role="img"` con un `aria-label` que enumera los valores y no se pinta
  cuando no tiene sentido (nominal negativo, máximo ≤ 0, todos los puntos libres).
- **Un tipo guardado con reportes abiertos con datos no se quita** (el botón queda apagado, con su explicación); uno añadido y sin guardar siempre se puede quitar. Tras «Guardar tipos» la respuesta se pone en la caché con
  `setQueryData`, y guardar cualquier cosa de una calibración **caduca la captura de los reportes** (`caducarLasCalibraciones()`); asignar los patrones de un parámetro, como antes, no.
- **`tipos.ts` son alias del tipo generado** desde `equipment.contrato.ts` (regenerado dos veces desde el contrato del backend), no una copia a mano.
- **El formulario del editor se reactiva al reutilizar el componente** de una calibración a otra: el router reutiliza el componente y el formulario se reactiva al cambiar de calibración (R7 de la revisión). **Y el campo del método crece solo con el texto** (`cdkTextareaAutosize`, mínimo dos líneas, contador «N de 2000 caracteres» enlazado por `aria-describedby`); es el único campo así, pedido por el usuario.
- **Las dos ventanas nuevas** (nueva calibración y duplicar) **copian el marco de `ventana-agregar-equipos`**: es la deuda que ya estaba abierta, ampliada, no una nueva.
- **Lo que no se hizo, y está en [[deuda-tecnica-y-riesgos]]**: los identificadores de la ruta (`:id`) van directos a la URL del API, como en el resto del frontend.

## El patrón en cada toma y la firma desde la orden: lo que se aprendió (2026-12-16)

Mergeados por `c538b496` y `720edd3b`; las decisiones y las cifras de QA, en [[decisiones-tecnicas-malphasos]].

- **Lo que se firma es lo que la ventana enseña, y se manda así.** La ventana de firma de la ficha de la orden (`VentanaDeFirma`) pide al servidor firmar los identificadores que pintó (`idsReportes`), no «el área» ni
  «la orden»: el servidor no puede deducir de nuevo, sin firmar otra cosa que lo visto, qué reportes eran. Una pantalla que agrupa por un dato congelado (el área de una orden ejecutada) y un servidor que lee el de hoy
  pueden desacordar, y eso se resuelve mandando la lista y rechazando si cambió.
- **Dos ventanas apiladas no se cierran juntas con una petición en curso**: Escape, la equis y Cancelar no cierran ninguna de las dos mientras se espera. Y la ventana recibe cuántos faltan por cerrar en su alcance
  y, si al recargar pasa de cero, apaga el botón y lo dice.
- **Lo escrito antes se recupera**: si lo escrito como quien recibe en los reportes de antes es igual en todos los de la lista, la ventana arranca en «Otra persona» con esos datos; si no hay un único valor, no se
  adivina.
- **Una ventana de cierre sirve a los tres tipos de reporte** (`VentanaDeCierre`): un solo resumen y una sola confirmación, y la firma ya no es cosa del reporte. La ficha de entrega (`EntregaDelEquipo`) se retiró; su
  formulario de quién recibe y su lienzo viven en `quien-recibe`, dentro de la ventana de la orden.
- **(Corregido el 2026-12-16 por la noche, por decisión del usuario: el patrón se lee una vez por punto, no en cada toma. El cuadro por punto se queda, con «Lectura del patrón» una vez arriba y la tabla Toma / Equipo debajo; pegar llena una sola columna y nunca escribe en el patrón; el foco sigue el DOM —patrón, toma 1, toma 2…— y el avance cuenta las lecturas del equipo. Lo que sigue describe lo de esa tarde.)** **Un cuadro por punto, no una tabla**: la captura de la repetibilidad con patrón por toma pinta un cuadro por punto (rejilla `repeat(auto-fit, minmax(230px, 1fr))`), cada uno una tabla con su nombre accesible y
  cada casilla con el suyo («Patrón, toma 3 del punto R1 de Temperatura»); el orden del foco es el del DOM, **un punto entero antes que el otro**. Pegar un bloque de dos columnas llena patrón y equipo desde esa
  casilla. **Lo que se muestra calculado viene del servidor**, como en el resto de la calibración: «—» hasta que el punto esté completo.
- **Un reporte cerrado de antes se ve entero**: los cuadros con los valores y sin casillas; un hueco de pruebas que QA cubrió fue justo ese caso. Los botones de la ficha de la orden, en
  [[sistema-de-diseno-malphasos]].

## Una medida no se prueba en jsdom: lo que se aprendió (2026-12-16, `e2a34615`)

- **jsdom no calcula medidas**: las pruebas de Angular corren sin motor de maquetación, así que un campo que corta su última línea, un contador que queda a media pantalla o un texto que no cabe en su caja **pasan en
  verde**. En Catálogo › Calibraciones, el campo «Método de calibración» (`cdkTextareaAutosize`) cortaba su última línea a cualquier ancho y el contador quedaba lejos del campo, y **ninguna prueba lo veía: se vio en el
  navegador**. La prueba del arreglo solo fija las clases que se pusieron (`calibracion.spec.ts`); **que el resultado sea el que se quiere se mira**. Regla: un cambio que depende de una medida se ve en un navegador antes de
  darse por hecho, y lo que se anota en el wiki como «verificado» dice si se vio o si solo se fijaron clases.
- **`cdkTextareaAutosize` pone de alto solo el del texto**: con `border-box`, el relleno y el borde salen de ese alto y se comen la última línea. La caja tiene que ser la del contenido y el ancho, descontar los lados. Y
  **un párrafo no pasa de `70ch`**: un contador o una nota de un campo que ocupe el ancho del formulario no puede ser un párrafo.

## El pie negro de las ventanas sobrepuestas: lo que se aprendió (2026-12-18, `9a97f9a3` y `79b4679a`)

Pedido por el usuario el 2026-12-17 (cambio 5 de su revisión antes de producción): **las 18 ventanas sobrepuestas con botones finales llevan un pie de tinta** —las 16 de la lista, más los dos visores de PDF, **solo en teléfono**, que es donde tienen pie—. Solo pantallas, sin contrato nuevo. La estética, en [[sistema-de-diseno-malphasos]]; aquí, lo que cambia al construir una ventana.

- **La estructura de una ventana cambia** (corrige la que describe la sección anterior para las ventanas con pie): en modo ventana **se desliza el cuerpo del formulario** (`min-h-0 flex-1 overflow-y-auto`) y **el pie es su hermano**, sin `sticky`. Antes se deslizaba el contenedor entero y la barra de desplazamiento dejaba una franja blanca junto al pie de tinta; medido en Chromium, ahora hay **una sola zona de desplazamiento por ventana** y el pie queda pegado al fondo. Las ventanas nuevas de los lotes que siguen (Personas, Sedes y áreas) se construyen así. (Decía «un pie fijo, además, necesita un `scroll-padding-bottom` del alto del pie»: sigue valiendo para los pies que no son de esta estructura.)
- **Un aviso de error del servidor va entre el cuerpo y el pie**, con tope de alto (`max-h-[35dvh]`), en las ventanas del reporte (cerrar y patrones), «Firmar» y «Duplicar calibración»; **en siete formularios sigue arriba del cuerpo** y queda fuera de la vista si se está al final (ver [[deuda-tecnica-y-riesgos]]).
- **Las clases son comunes, el marco no**: `pie-de-ventana`, `boton-claro` y `boton-fuerte` viven en `styles.css`; extraer el marco a un componente se dejó fuera a propósito (decisión A2 del diseño de la ronda), y sigue siendo la deuda de «el marco copiado».
- **Todo botón del pie lleva icono, y nunca un chulo** (decisiones del usuario del 2026-12-18): «Cancelar» con la X, «Guardar» con el disquete **también en las páginas**, y la pieza común `shared/icono/icono.ts` (`<svg icono="nombre">`; hay que importar `Icono` en el componente; **un nombre inexistente lanza un error**, así que una errata no pinta un recuadro vacío). La tabla de qué icono lleva cada botón la fijó la arquitecta: X en «Cancelar» y en «Cerrar» de una ventana, disquete en «Guardar», más en «Registrar», «Añadir», «Crear» y «Programar», el de firmar en «Firmar», candado en «Cerrar el reporte», flecha en «Elegir», dos hojas en «Duplicar», el de descargar en «Exportar PDF», llave en «Cambiar contraseña» y el del menú en «Cerrar sesión». (Decía que «Cancelar» no llevaba icono y que «Guardar» llevaba el chulo en las maquetas de Personas, las altas y Empresa: valió el 2026-12-17 y hasta la respuesta del usuario del 2026-12-18.)
- **Un botón con icono es `inline-flex`.** Con el preflight de Tailwind 4 un `svg` es `display: block`, y dentro de un botón que no es `inline-flex` el icono cae a su propia línea: **solo se vio leyendo el CSS**, ninguna prueba de jsdom lo ve.
- **En teléfono los botones del pie ya no van a medias**: «Cancelar» con su ancho y el principal con el resto; si el principal no cabe al lado, baja a su fila, y «Cancelar» queda a la derecha; ningún rótulo se parte en dos líneas.
- **Ayudantes de prueba nuevos**: `src/testing/pie-de-ventana.ts` (`esperarPieDeTinta` con los iconos, `esperarIconos`, `esperarPieAlFondo`) y `src/testing/orden-del-pie.ts`.
- **Lo que enseñó medir en un navegador aparte** (Chromium sin cabeza, a 1440, 768, 360 y 320 px, 460 botones de pie): tres defectos —el pie a media ventana con poco contenido, la franja blanca junto a la barra y los rótulos en dos líneas— **solo se vieron midiendo**, y el del icono, **solo leyendo el CSS**; ninguna prueba de jsdom los veía. Es la regla de «una medida no se prueba en jsdom» (sección anterior) dicha otra vez. Resultado de QA: sin franja blanca, una sola zona de desplazamiento por ventana, ningún rótulo en dos líneas con los textos de hoy, foco visible a 3,95:1 y las páginas idénticas a `main` salvo el disquete.

## Lo que enseñó el rediseño de Personas, Empresa e Importar datos (2026-12-18, `1afc7e77`, `d079e325` y `f5d81abb`)

Tres pantallas rediseñadas sobre las maquetas que el usuario aprobó el 2026-12-17, con **ningún comportamiento cambiado** salvo lo que dice cada una (ver [[decisiones-tecnicas-malphasos]]). Las reglas que salieron, cada una con su caso:

- **Lo que cambia de forma con el espacio disponible se mide por el contenedor (`@container`), no por la pantalla.** Con el menú lateral puesto, una tableta deja al contenido el ancho de un teléfono, de modo que `md:` o `max-sm:` —que miran la ventana— dicen una cosa y el espacio real es otro. **Tres pantallas lo sufrieron en esta ola**: la lista de personas volvió a deslizar la **página** de lado entre 768 y 950 px; «Guardar cambios» de Empresa quedaba **al final de la página** en vez de a la vista (por eso va en un pie de tinta fijo mientras el panel no cabe al lado, con el corte medido por contenedor, 58rem); y los **totales de Importar** se salían de su celda. Es lo mismo que la tabla de exactitud ya había enseñado el 2026-12-17; la regla es ahora general: antes de poner un `sm:`/`md:` a algo que vive dentro de la página, preguntarse si lo que manda es la ventana o la caja.
- **Un texto largo sin espacios dentro de un elemento flex no se parte con `break-words`**: hace falta `min-w-0` en el hijo y `overflow-wrap: anywhere`. **Resto que no bloquea**: con un nombre de cliente muy largo, la tabla de personas sobra de 4 a 16 px entre 1016 y 1028 px de pantalla y se desliza dentro de su caja.
- **Un pie fijo necesita `scroll-padding-bottom` en la página, y Chrome no trae a la vista un elemento enfocado que ya está en parte visible**: hace falta un `focusin` con `scrollIntoView({ block: 'nearest' })`. Caso: el foco en un área de texto de Empresa quedaba bajo el pie fijo en teléfono (hasta 53 px), y el pie fijo tapaba el desplegable de la ciudad. **Y lo que un componente pone en un elemento de fuera de sí mismo —por ejemplo el `scroll-padding-bottom` de la página— lo quita al destruirse**, o la pantalla siguiente lo hereda.
- **Una ventana no se cierra mientras una petición suya está en curso**: al destruirse el componente **no corren los `onSuccess` pasados a `mutate`**, y lo que debía pasar después —nombrar al supervisor en su cliente, invalidar una caché— no pasa. Caso: la ventana del alta de una persona no se cierra mientras registra ni mientras nombra al supervisor; «Listo» y «Registrar otra persona» esperan al nombramiento. (Es la contraparte de «dos ventanas apiladas no se cierran con una petición en curso», del 2026-12-16.)
- **Un valor secreto tapado no puede dejar en el DOM ni un ancho medido de sí mismo.** La contraseña temporal generada nace tapada con un botón «Mostrar»: tapada, el valor **no está en el DOM** ni queda un ancho medido de sí misma que delate su largo; «Copiar» funciona tapada; vive **en una señal del componente y no en la caché de consultas** (la mutación con `gcTime: 0` y `reset()`), y se borra al cerrar la ventana, salir de la ficha o cambiar de persona (`contrasena-generada.ts`).
- **Un nombre por dibujo en `shared/icono/icono.ts`, y los nombres dicen la forma, no la acción.** Dos ramas pusieron nombres de acción a dibujos que ya existían (`editar` y `lapiz`; `reactivar` y `repetir`) y chocaron al unirse; se dejó **un solo nombre por dibujo** (`lapiz`, `repetir`) y se añadieron `lapiz`, `lupa`, `bandeja`, `repetir`, `subir` y `archivo`. Con la pieza ya común (ver la sección del pie negro), el riesgo es duplicarla sin saberlo: antes de añadir un icono, mirar si el dibujo existe.
- **Un formulario de edición que se reutiliza con otra ficha se reinicia**: si el router reutiliza el componente de la ficha al cambiar de persona, el formulario abierto y sucio conservaba lo escrito y «Guardar» podía mandar **los nombres de la anterior**. Era un fallo preexistente; ver arriba la regla del `input.required()` y su `effect()`, que pone y quita en la misma pasada.
- **Sigue valiendo, y esta ola lo demostró otra vez: los defectos de medida solo se ven en un navegador de verdad.** Los tres de contenedor, el pie fijo sobre el foco y el desplegable tapado los vio QA midiendo en Chromium, no jsdom.

## Lo que enseñó el rediseño de Clientes y de Sedes y áreas (2026-12-18 y 2026-12-19, `d2e73589` y `ebcde33c`)

Dos pantallas rediseñadas sobre las maquetas que el usuario aprobó el 2026-12-17 (ver [[decisiones-tecnicas-malphasos]]). Las reglas que salieron, cada una con su caso:

- **Una casilla o un radio `sr-only` necesita `relative` en su `<label>`**: sin él, el navegador no trae el control a la vista al enfocarlo, porque su posición no es la de su rótulo. Caso: las cajas de la ventana «Contactos en los documentos». (Es el arreglo de la fila de deuda «el foco en radios y casillas `sr-only`», de la primera ola, **solo para esta ventana**: la fila sigue abierta para las otras tres que la tienen.)
- **Una caja apagada se marca con `aria-disabled` y el clic se cancela en un método**, no con `disabled`: así sigue alcanzable con Tab y el lector de pantalla puede decir por qué está apagada. **Un manejador de plantilla que devuelve `false` cancela todos los clics**, también los permitidos: la cancelación va en un método que decide caso por caso. Es la regla del botón que no pierde el foco (arriba), aplicada a las casillas.
- **Un guardado cierra solo su propio formulario** (`cerrarSiSigueAbierto`): el `onSuccess` de una mutación llega cuando llega, y si cerrara «lo que esté abierto» cerraría otra ventana abierta mientras tanto.
- **Lo escogido se cruza con lo vigente de hoy**: un contacto retirado no puede ocupar uno de los dos cupos de «en los documentos»; la ventana parte del cruce y, si queda más de lo permitido, lo dice y no deja guardar.
- **Un aviso que se deriva de datos usa `dataUpdatedAt`**, para no creerle a un conteo más viejo que lo ya sabido. Caso: el aviso «tiene equipos» de un área seguía en pantalla tras un traslado que el servidor no confirmó; ahora sale del conteo de hoy.
- **Una línea de estado siempre presente y vacía no toma un hueco de la maqueta**: su anfitrión es `display: contents` y su contenido es `sr-only` mientras está vacía. (Es la contraparte visual de «una línea de estado va junto al aviso, nunca dentro», del 2026-12-11.)
- **«Lo decidió el servidor» son 400, 404, 409 y 422; 0, 408, 429 y 5xx son «no se pudo confirmar»** (`core/errores/traducir.ts`: `codigoDe` y `rechazadoPorElServidor`). **Extiende la regla ya escrita el 2026-12-11** para la captura de la calibración (arriba, «qué fallo rehace lo escrito y cuál lo conserva»): ahora vale para todo lo que mande una lista de cosas, y es la que hace que «Pasar equipos a otra área» no afirme que no pasó nada cuando la conexión se cortó a medias.
- **El foco vuelve con varias alternativas** (`shared/foco/foco-que-vuelve.ts`, `FocoQueVuelve.devolver`): quien abrió la ventana puede ya no existir —el área quedó vacía y su botón desapareció—, así que se devuelve a quien lo tenía si sigue en la página y, si no, al primero de una lista de selectores que exista. Es la regla de «el foco vuelve a quien abrió solo si sigue en la página» (2026-12-14) con la salida que le faltaba.
- **Escape en el campo de búsqueda compartido (`buscador`) detiene la propagación solo si cerró una lista abierta**: con la lista cerrada la tecla sigue su camino y cierra la ventana; con la lista abierta, cerrar la ventana habría perdido lo escrito. QA lo comprobó en las cinco pantallas que usan el campo.
- **Se mide en un navegador**: sin desplazamiento lateral de 320 a 1440 px (Clientes), 28 comparaciones píxel a píxel antes y después de una limpieza de la ficha de Sedes (0 píxeles distintos). Lo que sigue sin arreglar de lo medido —la tabla de equipos del área a 768 px, el nombre de área larguísimo, las opciones largas del buscador— está en [[deuda-tecnica-y-riesgos]].

## Lo que enseñó la tabla de exactitud para el lector de pantalla (2026-12-19, `9bf63ed7`)

Una tabla de la captura de calibración que en un teléfono se reacomoda en dos líneas por punto (ver «Una tabla con casillas se mira también a 360 px», en `CONVENCIONES.md`) había perdido, junto con su cabecera escondida, lo que el lector de pantalla necesitaba. Tres reglas, cada una con su caso:

- **Una cabecera escondida en teléfono se deja para el lector de pantalla con `sr-only`, no con `hidden`**: `max-sm:hidden` la saca del árbol de accesibilidad y las celdas quedan sin nombre («error», «valor nominal» se leían sin decir qué eran). **Y entonces toda cabecera que se esconde en teléfono tiene que esconder también sus celdas**: si una cabecera sigue expuesta y su celda no existe, el lector anuncia una columna que las filas no tienen y corre todas las que vienen después. Caso: «Carga» se escondió con su celda (`max-sm:hidden`) y la carga se sigue diciendo en la línea de arriba de la tabla; sin eso las cabeceras de posiciones quedaban corridas una columna.
- **El texto decorativo dibujado con `::before` se silencia con el texto alternativo vacío de `content`** (`max-sm:before:content-['·_'/_'']`), porque **un pseudoelemento no admite `aria-hidden`** y un elemento nuevo en su lugar habría cambiado la tabla desde 640 px. Caso: los dos «·» (entre el error y el resultado, y entre el número y el nombre de la posición). La sintaxis `content: '…' / ''` falta en Safari anterior a 17.4 y Firefox anterior a 128: ahí el punto simplemente no se pinta y nada más cambia; se acepta, sin regla de reserva. **Sigue abierto un caso**: el «EMP » que el `::before` dibuja ante el valor puede anunciarse dos veces junto a la cabecera «EMP» expuesta (ver [[deuda-tecnica-y-riesgos]]); se arreglaría igual.
- **Se mide en el árbol de accesibilidad de un navegador, no en jsdom**: jsdom no calcula estilos de pantalla ni expone el árbol de la plataforma, de modo que ninguna prueba unitaria ve si una tabla con `display: block` o `flex` sigue siendo tabla, fila y celda, ni si cada celda queda bajo su cabecera. QA lo midió en un Chromium 159 a 360 px (y comparó píxeles a 360 y 1280: iguales). Las pruebas del repositorio fijan las clases, y que el resultado sea el querido se mira, como con «una medida no se prueba en jsdom». **No se comprobó con un lector de pantalla hablando de verdad.**

## Lo que enseñó la ventana de leer un certificado (2026-12-19, `a0fce141` y `aea7117c`)

La ventana de tres pasos de Catálogo › Patrones (`features/equipment/catalogo/ventana-leer-certificado.ts`, con `certificado-api.ts` y la ventana `ventana-pdf-del-certificado.ts` que muestra un PDF guardado). El porqué de la función, en [[decisiones-tecnicas-malphasos]]; cómo se ve, en [[sistema-de-diseno-malphasos]]. Reglas que valen para cualquier ventana parecida:

- **Un guardado cuya respuesta se perdió recarga antes de poder volver a guardar.** Si confirmar falla sin que el servidor haya decidido nada (0, 408, 429, 5xx), el formulario del patrón **se recarga antes de poder guardar**; si no, «Guardar cambios» mandaría el certificado de antes y **desharía la confirmación**. Y tras confirmar con éxito se escribe la respuesta en la caché. Solo 400, 404, 409 y 422 son una decisión del servidor que rehace lo escrito; el cuerpo de error se lee del campo `code`, la forma del módulo.
- **Escoger la unidad no es revisar un número.** Una fila que la IA marcó dudosa («REVISE») se resuelve editando U o k, o marcando «Ya la comparé y está bien»; elegir la unidad de un desplegable no cuenta, porque cambia el símbolo sin que nadie haya mirado el número. **Desde el 2026-12-20 elegir una unidad convertible además convierte el número** (ver la sección siguiente), y **convertir tampoco cuenta como revisar**.
- **La vista previa de un `Blob` se crea con tipo fijo `application/pdf`**, no con el que declara el navegador (hallazgo S6 de seguridad), y el archivo escogido no queda en memoria al cerrar la ventana.
- **Una mutación que lleva un archivo va con `gcTime: 0`**: la subida del PDF no se queda en la caché de consultas. Las claves de caché de la función son propias (`['certificado-de-patron', …]`), fuera de `['catalogo']`, y confirmar invalida lo mismo que invalida guardar un patrón desde el catálogo. **Pero no caduca la caché de los patrones de una plantilla ni de una orden** (ya pasaba con la pantalla de incertidumbres; fila de deuda).
- **El arrastre se cancela en todo el fondo de la ventana, no solo en la zona de soltar**: soltar un PDF fuera de la zona sacaba de la aplicación, porque el navegador abría el archivo.
- **`visor-pdf` gana tres opciones, y nacen apagadas o con el valor de antes** (la regla de «una pieza común que gana opciones las gana apagadas»): `dibujarSiempre` (apagada: los certificados, que vienen de terceros, se dibujan siempre con pdf.js y nunca con el visor del navegador), `irAHoja` (sin valor: llevar el visor a una página, para «Ver en el PDF»; el visor del navegador no salta dos veces a la misma página, el propio sí) y `siFalla` (el texto que sigue a «No se pudo mostrar el PDF aquí.»; su valor por defecto es el de antes, «Use «Exportar PDF» para abrirlo.»). Los visores de la hoja de vida y del informe no cambian. Con `dibujarSiempre` hay zoom «Alejar» y «Acercar» de 100 a 200 %, con desplazamiento solo dentro del visor.
- **Lo que viene de la IA se pinta como texto, nunca como HTML**; QA lo probó con un `<script>` en el texto leído.
- **Una ventana no se cierra con una petición suya en curso** («Dejar de leer» corta la petición), y «Atrás» y «Cancelar» se apagan mientras guarda. El botón de leer se apaga mientras el formulario del patrón tiene cambios sin guardar.
- **Lo que decide la pantalla se mide por el contenedor**: «Datos | PDF» alterna las dos mitades en un teléfono con `@container`, no con la ventana del navegador.
- **La prueba contra el realm cubre cada `puede('…')` de las pantallas** (`autoridades.spec.ts`), no solo las de las rutas: un nombre de autoridad inventado deja de pasar en silencio.
- **Con el marco de las ventanas copiado, las ventanas nuevas lo copian otra vez**: sigue la fila de deuda del marco, ahora con las del certificado; y lo de debajo de una ventana sigue en el árbol de accesibilidad, porque el marco declara `aria-modal` sin volver inerte el resto.

## Lo que enseñó convertir la U en la ventana de leer un certificado (2026-12-20, `76f617cc`)

Lo que cambió con `V78`: cada fila de incertidumbre tiene un **desplegable de unidad** (la maqueta la dibujaba como texto fijo) y el servidor ya propone la U convertida a las unidades en que el patrón se usa. El porqué, en [[decisiones-tecnicas-malphasos]]. Reglas que valen para cualquier pantalla que convierta o redondee un número que se firma:

- **Aritmética decimal exacta con enteros en la pantalla** (`features/equipment/conversion-de-unidades.ts`, `BigInt`), nunca coma flotante: 0,1 + 0,2 no es 0,3 en un `double` y una U es lo que se firma. Lo que no cabe en seis decimales se redondea **hacia arriba**, como en el servidor, y la fila lo dice.
- **Un factor se lee de su texto decimal y no del `double`**: el contrato lo lleva como número de JSON, y pasarlo por `toFixed(12)` cambiaba los dígitos de un factor de quince cifras. Se toma el decimal más corto que escribió el servidor (`String(numero)`), incluido el exponente con que JavaScript escribe los muy chicos o muy grandes.
- **Un valor convertido parte siempre de lo leído, nunca de una conversión anterior**: pasar de mg a g, a kg y volver a mg devuelve el número original, sin acumular redondeos.
- **Convertir no es revisar**: una fila dudosa sigue pidiendo editar U o k a mano, o la casilla. Reescribir el mismo k tras convertir tampoco apaga «REVISE».
- **Una unidad propuesta solo ofrece las unidades a las que se convierte**: una fila con unidad propuesta lista **esa y las convertibles a ella** (la misma magnitud, las dos con factor); si no hay ninguna, es texto fijo. Un desplegable con todas las unidades dejaba guardar 0,3 °C como «0,3 °F» sin que nada avisara. Una fila sin unidad reconocida o añadida a mano ofrece todas, y no convierte.
- **Nunca se pinta la unidad del certificado junto a un número convertido**: el símbolo sale solo de la lista de unidades del catálogo, y mientras no se sabe se pinta «…» y «Guardar» queda apagado con su motivo (también si la consulta de unidades falla).
- **La nota del servidor se muestra tal cual** y va ligada al campo con `aria-describedby`; redondear en la pantalla pone la nota pero **no** vuelve dudosa la fila, porque eso solo lo marca el servidor.
- **El aviso 503 `ERR_EQUIPMENT_040`** («El certificado no se pudo revisar ahora.») **conserva el archivo escogido** y ofrece «Reintentar» diciendo cuántos segundos esperar (los de `Retry-After`): es una decisión del servidor de no atender ahora, no del archivo, y por eso no vale descartarlo. **El 031 sigue siendo «escoja otro archivo»**. La ventana trata un 5xx como «no se pudo confirmar», sin cambio.
- **El visor de certificados** (pdf.js, con zoom «Alejar» y «Acercar» de 100 a 200 %) **no cambió** en este lote: lo anotado en la sección anterior sigue en pie.

## Por dónde se empieza

**Rebanada vertical: arranque de la aplicación, autenticación y el flujo completo de órdenes de trabajo.** Atraviesa sesión, datos, formularios, errores y accesibilidad de una vez, de modo que una decisión equivocada aparece en la primera semana y no en la quinta.

> **Lo que se hizo de verdad, y por qué el orden cambió.** Tras el arranque y la autenticación entró **clientes** y no órdenes de trabajo, por decisión del usuario el 2026-09-13, y se **cerró entera** el 2026-09-26: ficha, edición, baja, contactos, sedes, áreas de servicio y encargados. No fue un desvío: sin sedes ni áreas no hay dónde registrar un equipo, y **una orden de trabajo solo puede tocar equipos de áreas de su propia sede**, de modo que el formulario de órdenes —que es lo que cierra sus cuatro RF de pantalla— no tenía contra qué construirse. La rebanada vertical ya se había atravesado con la primera versión de clientes.

El formulario de una orden arrastra consigo el selector de cliente, el de sede, la selección múltiple de áreas y la de equipos — piezas que los demás módulos reutilizarán.

**Cierra cuatro requisitos** que hoy están abiertos sólo por falta de formulario: RF-03, RF-04, RF-06 y RF-07. Ver [[hoja-de-ruta-producto]].

> **Y el 2026-10-02 entró el módulo de personas**, que tenía catorce operaciones en el API y ninguna pantalla: listado con filtro, las cuatro altas con su escalera de permisos, la ficha con edición y baja, y los contactos. Con él, el menú aprendió a **ocultar por autoridad**. No sube el marcador de requisitos —RF-51 a RF-53 ya contaban por el backend— y sí cierra el hueco de que no hubiera forma de dar de alta a nadie sin `curl`.

> **Cerró tres de los cuatro el 2026-09-27**, y RF-04 quedó como desviación consciente. Y el **2026-09-28 entraron los reportes de servicio**, en cuatro tandas: la ficha del reporte con los cinco campos de RF-15, la tabla de verificación, el historial de un equipo y el bloque que autocompleta desde la orden —que es lo que cerró **RF-11**—. El detalle de cada decisión está en [[dominio-reporte-servicio]]; lo que vale para cualquier pantalla está arriba, en las tres lecciones nuevas de pruebas.

## Lo que está decidido y aplazado

**Instalación en el dispositivo y consulta sin conexión**: la aplicación las tendrá, no entran ahora. Aplazarlas no incumple nada —la ERS pide acceso desde el teléfono **sin instalar nada nativo**, y una web responsiva lo cumple literalmente—.

**La escritura sin conexión es otra cosa y tiene un bloqueo real**: no hay claves de idempotencia ni bloqueo optimista en el backend, comprobado sobre las seis migraciones. Un reintento duplicaría órdenes. Si se retoma, la decisión ya tomada es que **el cliente genere el identificador de la orden**, y entonces el backend deja de estar cerrado.

## Notas relacionadas

[[sistema-de-diseno-malphasos]] · [[arquitectura-frontend]] · [[integracion-keycloak-frontend]] · [[hoja-de-ruta-producto]] · [[dominio-reporte-servicio]] · [[modelo-de-permisos]] · [[openapi-swagger]] · [[patron-catalogo-errores-por-contexto]] · [[arquitectura-hexagonal]] · [[seguridad-keycloak-backend]]

# Índice — SecondBrain de MalphasOS

Catálogo del wiki, **ordenado por la pregunta con la que se llega**. Ver [[CONVENCIONES.md]] para las convenciones.

Reorganizado el 2026-09-09: hasta entonces estaba ordenado por las categorías técnicas de `bolivarbioingenieria-app` y clasificado por la etiqueta `reusable:*`, porque el wiki servía para decidir **qué portar**. Esa migración terminó. Hoy la pregunta es **cómo funciona MalphasOS y qué falta por construir**, y el índice sigue ese orden. Ninguna nota se borró; las que describen solo el sistema original están al final, que es el lugar que les corresponde ahora.

> **Los tres atajos**: [[hoja-de-ruta-producto]] para qué sigue · [[decisiones-tecnicas-malphasos]] para por qué el código es así · [[deuda-tecnica-y-riesgos]] para qué está roto o a medias.

---

## 1. Qué falta por construir

- [[hoja-de-ruta-producto]] ⭐ — **Empieza aquí si vas a construir algo nuevo.** Lo que queda del producto, backend y frontend, ordenado por dependencias reales y no por numeración de requisitos. Desde el 2026-12-14 **el lote 3 de la calibración está completo** (con la pantalla de los patrones de una orden) y lo que queda de ella no es código. **Y ese día entró «una lectura por punto» (`V74`)** y se anotó el rumbo de la calibración por familias, **que se construyó el 2026-12-15 (`V75`): calibraciones compartidas y con familia**; queda decidido y sin construir el informe de balanzas (lote B).
- [[hoja-de-vida-formato-impreso]] ⭐ — **El siguiente trabajo decidido: la hoja de vida impresa.** El diseño que aprobó el usuario el **2026-10-05** —el «tablero con escudo», con la marca de Bolívar—, campo por campo de dónde sale cada dato, las migraciones que pide, cómo se imprime, siete tandas y **todas sus decisiones tomadas** ese mismo día. **Construida entera el 2026-10-05**, salvo la foto y el protocolo, que esperan a otras decisiones.
- [[deuda-tecnica-y-riesgos]] ⭐ — Todo lo detectado como defecto, en dos secciones que no se mezclan: lo heredado del original y lo que hemos introducido nosotros. Consultar antes de tocar cualquier pieza. Contada el 2026-12-15 con la receta de la nota: **123 filas de deuda propia, 58 tachadas, 65 abiertas** (eran 118, 58 y 60 antes de «calibraciones compartidas», que abrió cinco y amplió una; eran 117, 58 y 59 antes de «una lectura por punto», que abrió una: el paquete de carga que repite una verificación en un informe; eran 116, 58 y 58 antes de la ventana de patrones, 115, 58 y 57 antes; decía «2026-12-11 por la noche» para esa cuenta, y era la mañana del 2026-12-14).
- [[checklist-reutilizacion]] — **Registro cerrado** de la migración desde `bolivarbioingenieria-app`, con el progreso real marcado. No es una lista de tareas pendientes.
- [[alcance-malphasos]] — Qué entró y qué se quedó fuera, módulo por módulo. Escrita antes de empezar.

## 2. Cómo funciona MalphasOS hoy

### Antes de decidir nada

- [[decisiones-tecnicas-malphasos]] ⭐ — Toda decisión ya tomada, con su justificación y su coste. Consultar antes de re-decidir algo. Última entrada, el 2026-12-15 (decidida el 2026-12-14): **calibraciones compartidas y con familia (`V75`)** —una calibración se define una vez, con sus puntos, y se le asocian tipos de equipo; dos familias fijas, `BALANZAS` y `TERMOMETRIA`—, con la excepción acotada a «todo `GET` pide `.read`» y las dos lecciones de QA. Antes, el 2026-12-14: **una lectura por punto, con los puntos de una verificación en orden y repetibles (`V74`)**, y el rumbo de la calibración por familias, decidido y no construido. Antes, el mismo día, **«Elegir patrones» en una ventana sobre la ficha de la orden** (la misma página con `enVentana`, el foco que vuelve solo si quien abrió sigue en la página). Antes, el mismo día, **la pantalla de los patrones de una orden de calibración** (bloque por tipo que se calibra, una sola regla `llegadaDelPatron`). Antes, **Chromium en Gotenberg solo carga la página que convierte** (`--chromium-allow-list` en los dos compose) y la limpieza de una prueba que dejaba filas en la base compartida, mergeadas el 2026-12-14 (decía «2026-12-11 por la noche»: ese día fueron sus commits).
- [[piezas-provisionales]] — Lo que está en MalphasOS sabiendo que se va a ir —hoy, el resumen de la orden en .xlsx— y la receta exacta para retirar cada pieza. Entró el 2026-11-22.
- [[stack-spring-boot-4-particularidades]] — Spring Boot 4, Flyway 12, Testcontainers 2 y las trampas de conteo de Surefire. Nada de esto se deduce del proyecto original. Desde el 2026-12-11 (merge del 2026-12-14), **una prueba que escribe en la base compartida borra lo que inserta**.

### Arquitectura y convenciones transversales

- [[arquitectura-hexagonal]] — Ports & adapters, flujo real de una petición capa por capa.
- [[evolucion-arquitectonica-crud-a-cqrs]] ⭐ — Generación 1 (CRUD anémico) vs Generación 2 (agregados + eventos). La lectura que explica por qué el código está escrito así.
- [[aggregate-root-pattern]] — La clase base que acumula eventos de dominio.
- [[eventos-de-dominio]] — Contrato `DomainEvent` y despacho. El transporte por RabbitMQ sigue sin portarse.
- [[patron-cqrs-commands]] — Commands inmutables por operación de escritura. Los puertos read/write **no** se separaron en ningún módulo.
- [[patron-mapper-mapstruct]] — Y por qué MapStruct **no** sirve para construir un agregado de Generación 2.
- [[manejo-global-excepciones]] — Catálogo + advice + DTO, repetido por módulo a propósito.
- [[patron-catalogo-errores-por-contexto]] — El mismo patrón visto como pieza atómica.
- [[traduccion-de-fallos-de-adaptadores]] — Un adaptador de salida falla de dos maneras; traducir solo una deja escapar 500 fuera del contrato.
- [[openapi-swagger]] — Un grupo por módulo, y el fallo silencioso de un `pathsToMatch` que no casa con ninguna ruta.
- [[antipatron-open-in-view]] — Por qué está apagado y qué hacer en su lugar.
- [[esquema-bd-malphasos]] ⭐ — **El esquema de hoy, con diagramas**: **42** tablas por módulo sobre `V75` (recontadas el 2026-12-15; **`V75` añade `tipo_equipo_calibracion`, deja las `CHECK` en 74 y sube las foráneas a 58 y los índices únicos parciales a 13**; eran **41** sobre `V74`, recontadas el 2026-12-14; **`V74` no añade ninguna: pone `i_orden` en `punto_verificacion`, quita `i_cantidad_datos` de la verificación, deja las `CHECK` en 72 y baja los índices únicos parciales a 12**; antes, recontadas el 2026-12-11 por la tarde sobre `V73`: **`V73` añade una columna a `empresa`, la aclaración propia del informe de calibración, y una restricción `CHECK`: ahora son 72**; las seis de la plantilla de calibración entraron con `V70`; **`V71` no añade ninguna tabla ni columna: deja que un punto de calibración no tenga valor nominal; `V72` añade una columna, la posición de cada correo de un cliente, y una restricción `CHECK`: eran 71 sobre `V72`**), **58** foráneas (**57** hasta `V74`), **ninguna** compuesta y **13** índices únicos parciales (**12** sobre `V74`, **13** hasta `V73`); el reporte es una fila con lo que dice en un documento JSON, **y desde el 2026-12-10 ese documento también guarda las lecturas de una calibración, sin ninguna tabla nueva**. (**Corregido el 2026-12-10**: esta línea decía **32** tablas sobre `V59` y **8** índices, y se quedó ahí por `V60` a `V70`. **Corregido el 2026-11-19**: esta línea decía **33** tablas hasta `V32`, las 4 foráneas compuestas que son reglas, los **9** índices únicos parciales, y llevaba sin recontarse desde la 1.0.0. Antes de eso, decía 31 tablas hasta `V27` y 8 índices, recontado el 2026-10-16 por la noche; esta línea decía 27 tablas «hasta `V14`» y 5 índices, recontado el 2026-10-16; antes decía 26 y **4**: el cuarto índice dejó de ser cierto con `V11`, y nadie volvió aquí) y lo que el esquema deliberadamente no dice. Generado leyendo la base en marcha, con las consultas para rehacerlo.

### Los módulos de dominio

- [[dominio-cliente]] — Client / Headquarter / ServiceArea / Manager. Reconstruido en cuatro agregados pequeños. **Desde el 2026-12-11 (`V72`) cada correo lleva su posición y solo los dos primeros vigentes salen en los documentos.**
- [[dominio-persona-identidad]] — Person + Keycloak Admin API. El único módulo que se quedó en Generación 1, por decisión explícita.
- [[dominio-ubicacion]] — Country / City. El primer módulo de Generación 2 y la plantilla de los siguientes.
- [[dominio-equipo-mantenimiento]] ⭐ — El núcleo del negocio. **Desde el 2026-12-15 una calibración se define una vez y se le asocian tipos de equipo, con dos familias fijas (`V75`).** **Desde el 2026-12-14, en cada punto de una verificación se toma una lectura y los puntos van en orden y pueden repetirse (`V74`).** Catálogo e inventario construidos, y la verificación metrológica también —el tipo declara cómo se verifica desde el 2026-10-03 y las lecturas viven en el reporte—; **falta el vencimiento de calibración**. (Esta línea decía «faltan verificaciones técnicas y datos metrológicos»: **corregido el 2026-10-11**, llevaba una semana caducada.) **Desde el 2026-10-11, el listado de equipos lo compila el servidor**, paginado y con el último servicio de cada equipo. Desde el 2026-09-26 incluye **la cadena del catálogo vista desde el frontend**: por qué crear un equipo exige cinco piezas y por qué «equipo» significa dos cosas.
- [[regla-traslado-mismo-cliente]] — Una unidad solo se traslada a áreas de su propio cliente. Construida el 2026-09-09 y **verificada el 2026-09-10** con 13 pruebas; esta línea la marcaba con ⚠️ como «sin verificar» hasta el **2026-09-12**. Leer antes de tocar `ClientEquipmentService`: recoge además por qué una prueba pasaba en vacío sin que Mockito estricto lo delatara.
- [[relacion-manager-persona]] — Un encargado ES una persona por clave primaria compartida.
- [[dominio-orden-trabajo]] — **El quinto módulo, completo en sus cuatro tandas** entre el 2026-09-12 y el 2026-09-13, **todo mergeado**. El núcleo del negocio de mantenimiento, del que cuelgan reportes, firma e historial. Trae el estado **verificado** de las siete reglas que el esquema dejó al servicio —**las siete construidas**— y el porqué de que un módulo terminado cerrara al principio solo tres de sus siete requisitos. (Esta línea decía «el REST, en rama sin mergear» y «seis hechas y una no»: las dos afirmaciones eran ciertas el 2026-09-12 y **caducaron el 2026-09-13**; corregidas el **2026-09-27**.)
- [[dominio-reporte-servicio]] ⭐ — **El sexto módulo, de extremo a extremo** (desde el 2026-12-15 lee la calibración por el tipo aunque ya sea compartida, `V75`; desde el 2026-12-14, una lectura por punto y una casilla por punto vigente, `V74`): **desde `V59` (2026-11-19) lo que el reporte dice va en un solo documento JSON**, sin tablas hijas; backend el 2026-09-27 en cuatro tandas, **frontend el 2026-09-28** en otras cuatro. Lo que se hizo sobre cada equipo de una orden: uno por equipo, con los cinco campos de RF-15, la verificación metrológica que `V8` había dejado configurada, y sus **seis reglas cruzadas**. **Desde el 2026-10-14 distingue el tipo de servicio**: el correctivo, y en todo reporte con lecturas el **equipo patrón** copiado y la **conformidad** de cada lectura, con la tolerancia congelada. **Y desde el 2026-10-16 tiene el formato que la empresa ya entrega**: número de seis caracteres, varios patrones por verificación, ingreso y entrega, y **el documento imprimible** con la gráfica de error y su banda de tolerancia. Trae tres cosas que valen fuera de él: por qué **el resultado de verificar vive con el reporte y no con el equipo**, el choque entre el orden de escritura de Hibernate y un índice único parcial, y **qué significa de verdad «autocompletar»** — leer de la única fuente, no copiar. **Y desde el 2026-12-10 calibra**: las lecturas de una calibración, su cálculo con la GUM y su cierre viven dentro del reporte, sin migración; faltan la pantalla de captura y el PDF. **Desde el 2026-12-11 (`V71`) el error de un punto libre se calcula contra la lectura del patrón**, no contra un nominal que una calibración por comparación no tiene. **Y ese día lo que la calibración imprime viaja como texto**, redondeado como Excel a la posición de la última cifra de la `U`, y **el informe lleva como mucho dos correos del cliente** (`V72`), también el ya cerrado, sin reescribir su documento. **Y también ese día un informe de calibración se congela al cerrar** (`t_documento` versión 4, con los resultados calculados, sin migración) **y entró su pantalla de captura**. **Y esa misma tarde entró el PDF del «Informe de calibración»** (lote 4): sustituye al informe técnico en un reporte de calibración, sin presupuesto, sin código de formato y sin garantía, con la aclaración propia de la empresa (`V73`) y una regla para partir una prueba entre hojas. (Decía «falta el PDF, decidido y en construcción»: cierto hasta ese día.)

### Datos y esquema

- [[esquema-bd-v4]] — Las 27 tablas **del original** y las convenciones que MalphasOS heredó: prefijos por tipo, PK UUID, borrado lógico. **No describe esta base de datos** —para eso, [[esquema-bd-malphasos]]—; se anunciaba como «el esquema actual» y se corrigió el 2026-10-03.
- [[patron-soft-delete]] — `b_estado_activo` universal: aquí nada se borra.
- [[reglas-de-negocio-en-el-esquema]] — Los seis sitios donde un esquema SQL esconde reglas de negocio. Revisar antes de dar por migrado un módulo.
- [[congelar-una-referencia-historica]] — Cuando una columna guarda *dónde estaba* algo, la clave foránea compuesta que parece faltar bloquearía el cambio legítimo. Leer antes de «arreglar» `orden_trabajo_equipo`.

### Seguridad e identidad

- [[seguridad-keycloak-backend]] — Resource server + admin client, dos piezas separadas. Incluye la ventana del token ya emitido.
- [[modelo-de-permisos]] ⭐ — Las **22** autoridades, la expansión en **dos escalones**, la **escalera de usuarios** —quién crea a quién— y la única excepción acotada a la autoridad literal. (Decía «19 autoridades» y «en dos capas»: cierto hasta el **2026-09-13**; «20», hasta el **2026-09-27**, cuando entraron las dos de `report`. Y antes «en rama sin mergear»: **falso desde el 2026-09-09**, está en `main` por `e6dda32`.)
- [[filtrado-por-dueno]] ⭐ — **Qué filas puede leer cada quien**, que es lo que el modelo de permisos no decía. El alcance como **argumento del caso de uso**; el patrón de **delegar la comprobación en el dueño del recurso**, que resuelve ocho de las dieciocho lecturas sin una guarda propia; y las cuatro decisiones que deja abiertas. Entró el **2026-10-04**, cerrando la mayor deuda del proyecto **sin ninguna migración**: el vínculo con Keycloak estaba decidido desde la migración de `person` y tres notas lo daban por pendiente. **Y desde el 2026-10-17 se usa desde la pantalla**: hasta entonces nadie podía nombrar a un representante, y su cuenta no veía nada.
- [[hoja-de-vida]] ⭐ — **Qué es la hoja de vida de un equipo y qué no es**: un compilado de solo lectura con las cuatro secciones de RF-22, que existe desde que el equipo se registra. Solo su historial tiene tabla, porque una intervención sobrevive al reporte retirado; lo escribe el primer oyente de eventos del sistema, que vive en `report` y no donde la ERS lo reservó. Entró el **2026-10-04**, y la decisión que dejaba abierta —corregir un reporte anotaba el mismo mantenimiento dos veces— se cerró ese día con `V14`: el sustituto reemplaza al anterior. **Desde el 2026-10-11 su sección «Protocolo preventivo» lleva los protocolos del tipo**, en su prioridad: el de hoy, no el de cada servicio.
- [[sincronizacion-con-proveedor-de-identidad]] — Dos sistemas de registro sin transacción compartida: en qué orden llamarlos y qué queda sin cerrar. (Decía «en rama sin mergear»: **falso desde el 2026-09-09**, está en `main` por `258cd81`.)
- [[issuer-uri-vs-jwk-set-uri]] — Por qué Keycloak en Docker devuelve 401 con tokens válidos.
- [[keycloak-configuracion]] — El realm, sus clients y sus grupos.

### Infraestructura local

- [[tema-de-keycloak]] ⭐ — **Cómo MalphasOS pone su marca en Keycloak**: Keycloakify para el login, tema clásico para la consola, y las cuatro trampas que costó descubrirlo —incluida la que copia 692 archivos de Keycloak dentro del proyecto y la que hace que editar el realm versionado no cambie nada—. Desde el **2026-10-04**, el login con el diseño del manual y en español, y por qué la consola que se daba por terminada era ilegible en modo oscuro.
- [[docker-compose]] — Postgres, Keycloak, RabbitMQ, pgAdmin y el backend.
- [[dockerfile-y-contenedores]] — Build en dos etapas, usuario sin privilegios, healthcheck real. Desde el **2026-10-04** también el frontend: nginx sin proxy, en el 5173. Desde el **2026-12-14** (decía 2026-12-11: el merge fue ese día) también la orden de Gotenberg con la lista de lo que Chromium puede cargar, en los dos compose.

## 3. Cómo se llegó hasta aquí

Los hallazgos de cada migración. Se leen por lo que enseñan sobre **cómo apareció** cada defecto, que es lo más reutilizable que ha producido este proyecto.

- [[migracion-person-hallazgos]] ⭐ — Los 22 defectos que destapó el primer módulo, y qué los encontró.
- [[migracion-location-hallazgos]] — Lo que apareció en el módulo que este wiki daba por ejemplar: igualdad rota, setters públicos y un evento que mentía.
- [[migracion-client-hallazgos]] — El módulo más grande, reconstruido y no portado: fronteras de agregados y la tabla que no tenía código.
- [[migracion-equipment-hallazgos]] ⭐ — El núcleo de negocio en cinco pasos, con la prueba centinela que se rompió a propósito.
- [[sintesis-malphasos]] — La tesis de qué portar, **cerrada** el 2026-09-09 con el registro de en qué acertó y en qué no.

## 4. Lo que todavía no existe en MalphasOS

Notas que describen piezas del sistema original **no construidas aquí**. Son el punto de partida cuando les llegue el turno; ver [[hoja-de-ruta-producto]] para cuándo.

- [[arquitectura-frontend]] — React 19 + TS + Vite **del original**. Su conclusión de reutilización caducó el 2026-09-13 al elegirse Angular.
- [[arquitectura-frontend-malphasos]] ⭐ — **Cómo se escribe frontend aquí** (desde el 2026-12-15, las reglas de las pantallas de Calibraciones: una pieza común que gana opciones las gana apagadas, y un valor que se escribe una vez y viaja por cada fila): Angular, por módulo de negocio con los nombres del backend, cliente generado desde OpenAPI. Y por qué cada pieza es el espejo de una del backend. Desde el 2026-09-26, también: **un servicio por agregado**, claves de caché jerárquicas, y por qué `whenStable()` no sirve en zoneless con una petición en vuelo. Y desde el **2026-10-02**, cinco trampas de pruebas más, incluidas la que convirtió **un fallo real en ochenta y seis** y la del selector laxo que **pulsaba el botón equivocado**. **Desde el 2026-12-11**, tres reglas de la captura de la calibración: `linkedSignal` para rehacer con la respuesta de un guardado, la línea de estado junto al aviso y no dentro, y qué errores rehacen lo escrito. **Y desde la tarde del 2026-12-11, las del editor de la plantilla de calibración**: dos cosas con casi el mismo nombre se nombran distinto, una ruta tiene una consulta y su dueño, y guardar una plantilla caduca la calibración de los reportes abiertos. **Y desde el 2026-12-14, las de la pantalla de los patrones de la orden**: `linkedSignal` que sigue al servidor sin pisar lo marcado a mano, un nombre de clase con punto no se enlaza con `[class.x]`, y un nodo que describe a un control no entra también en su nombre accesible. **Y las de las ventanas sobre una pantalla** (ese mismo día): se embebe la página con `enVentana`, el foco vuelve a quien abrió solo si sigue en la página, toda ventana modal atrapa el foco, y una clase con corchetes se enlaza con `[class]` y la cadena entera.
- [[sistema-de-diseno-malphasos]] ⭐ — El manual de marca traducido a interfaz: tokens, contrastes **medidos**, radio cero, escala de 8, y los estados que se distinguen por peso y no por color. Desde el 2026-09-26, el componente que el manual no nombra: **el campo que predice** sobre un catálogo de 1.350 filas.
- [[integracion-keycloak-frontend]] — `keycloak-js` + `AuthProvider` + `PrivateRoute` + `apiFetch`: un starter de autenticación completo y portable. Y, desde el 2026-09-26, **lo que costó el primer arranque real contra `keycloak-angular`**: dos providers que la librería no declara y una página en blanco sin mensaje.
- [[dominio-reportes]] — El agregador cross-dominio del original, con su puerto genérico. **Corregido el 2026-09-27**: esta línea decía «en MalphasOS el grupo de OpenAPI existe y el módulo no», cierto hasta ese día. El módulo existe ya —[[dominio-reporte-servicio]]— y **resolvió otro problema**; este patrón sigue sin gastar, para el PDF de RF-17.
- [[patron-report-data-provider]] — El puerto genérico que ese módulo usaba.
- [[event-persister-outbox]] — Auditoría de eventos. En el original está construida y desconectada.

## 5. De dónde viene todo esto: el sistema original

Valor histórico. Explican por qué una decisión es como es, no qué hace MalphasOS.

- [[sistema-bolivarbioingenieria]] — Qué es `bolivarbioingenieria-app`, sus módulos y cómo encajan.
- [[stack-tecnologico]] — Su stack completo con versiones exactas. El de MalphasOS es otro: ver [[stack-spring-boot-4-particularidades]].
- [[evolucion-esquema-v1-v4]] — Cuatro versiones del esquema que endurecen un mismo modelo, no un rediseño.
- [[patron-event-dispatcher-dual]] — Un puerto, dos transportes intercambiables. En MalphasOS solo se usa el de proceso.

---

## Notas que faltan por escribir

Enlaces sin destino, a propósito: marcan lo que merece una nota y todavía no la tiene.

- ~~`[[esquema-malphasos]]`~~ — **cerrado el 2026-10-03** por [[esquema-bd-malphasos]], que describe las **26** tablas de las **diez** migraciones `V1`–`V10` con un diagrama por módulo. Era «el hueco más notorio» de este índice y lo señaló el usuario preguntando dónde estaba el diagrama de la base de datos, que es la mejor señal de que el hueco era real. (Esta línea dijo «cinco» migraciones y `V1`–`V5` —cierto hasta el 2026-09-12—, «seis» hasta el 2026-09-26, «siete» hasta el 2026-09-27 y «nueve» hasta el 2026-10-03, cuando entró `V10__verification_magnitudes.sql`.)

---

**58 notas** —recontadas con `find wiki -name '*.md'` el 2026-12-15, tras los merges de `V75`: sin cambio, ninguna nota nueva; y el 2026-12-14, sobre el árbol del último merge: sin cambio; decía «2026-12-11 por la noche», y ese recuento fue del 2026-12-14— · reorganizado el 2026-09-09 · última nota el 2026-11-22, [[piezas-provisionales]] · ver [[log.md]] para el historial.

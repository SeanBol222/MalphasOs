# Log

Registro cronológico append-only del SecondBrain. Formato: `## [YYYY-MM-DD] tipo | tema`.

## [2026-08-27] ingest | Construcción inicial del SecondBrain a partir de bolivarbioingenieria-app

Primera carga completa del wiki. Se exploró el repo raw (`bolivarbioingenieria-app`, rama `backend/reports/client`) en 4 frentes paralelos:

1. Núcleo arquitectónico backend: `bootstrap/` (excepciones globales, seguridad/Keycloak, OpenAPI), `shared/` (eventos de dominio, RabbitMQ), `event_persister_hexagon/`, `pom.xml`, `application.yaml`.
2. Hexágonos `client_hexagon`, `person_hexagon`, `location_hexagon` — modelo de dominio, capas, mappers, integración Keycloak para identidad.
3. Hexágonos `equipment_hexagon` (núcleo de mantenimiento preventivo) y `reports_hexagon` — patrón CQRS por commands, eventos por entidad, agregador cross-dominio de reportes.
4. Frontend (React+TS+Vite), esquema de base de datos PostgreSQL v4 (27 tablas), evolución v1→v4, `docker-compose.yaml`, configuración de Keycloak (realm, clients, theme).

Resultado: ~30 notas creadas en `wiki/`, organizadas en `overview/`, `arquitectura/`, `dominio/`, `base-de-datos/`, `frontend/`, `infraestructura/`, `patrones-reutilizables/`, `malphasos/`. Hallazgo transversal más importante: el repo muestra una **evolución arquitectónica a medio camino** — `client_hexagon`/`person_hexagon` usan un patrón CRUD anémico más antiguo, mientras `equipment_hexagon`/`location_hexagon` ya aplican agregados ricos + commands + eventos de dominio (commit `2d39984 Fix: applying CQRS patterns`). Para MalphasOS, el patrón recomendado como punto de partida es el de `equipment_hexagon`, no el de `client_hexagon`. Ver [[sintesis-malphasos]] y [[evolucion-arquitectonica-crud-a-cqrs]].

Se detectó también deuda técnica real que no debe asumirse como funcional al portar: ver [[deuda-tecnica-y-riesgos]] (event_persister desconectado, mismatch de routing key en RabbitMQ, `createSuperAdminUser` sin implementar, posible ambigüedad de beans en dispatchers).

## [2026-08-27] ingest | Arranque de la construcción de MalphasOS: pom, infraestructura y base de datos

Primeros tres micro-commits del proyecto real, cada uno verificado antes de commitear:

1. `chore(pom)` — dependencias del backend: MapStruct 1.6.3 + `lombok-mapstruct-binding` con los annotation processors encadenados en orden, springdoc-openapi 3.0.2, keycloak-admin-client 26.0.9.
2. `feat(infra)` — `docker-compose.yaml` con Postgres 17 + Keycloak 26.6.1 + RabbitMQ 4.1.5, `.env.example` versionado y `.env` ignorado. Verificado: los tres contenedores llegan a `healthy`.
3. `feat(db)` — backend conectado a PostgreSQL con Flyway y tests sobre Testcontainers. `mvn test` pasa 3/3 por primera vez (venía rojo desde el proyecto generado por Initializr).

**Hallazgos que corrigieron o ampliaron el wiki:**

- **Bug nuevo en el proyecto original**: el import del realm de Keycloak nunca se ejecutó — `KEYCLOAK_IMPORT` es de la era WildFly y Keycloak 26 la ignora, además apunta a un archivo inexistente. Añadido a [[deuda-tecnica-y-riesgos]], [[docker-compose]] y [[keycloak-configuracion]].
- **Corrección**: los dos `realm-export.json` **no** son idénticos, como afirmaba [[keycloak-configuracion]]. Difieren en tamaño.
- **Corrección**: la mezcla de Jackson 2 y 3 en el `pom.xml` original no era un riesgo a evitar sino la transición del propio framework — Spring Boot 4 ya trae Jackson 3 de serie. Actualizado [[stack-tecnologico]].
- **Conocimiento nuevo**: Spring Boot 4 modularizó las autoconfiguraciones (`flyway-core` suelto no activa nada), Flyway 12 separa el dialecto por motor, y Testcontainers 2.x renombró sus artefactos. Nota nueva: [[stack-spring-boot-4-particularidades]].
- **Nota nueva**: [[decisiones-tecnicas-malphasos]], registro de decisiones tomadas con su justificación (Flyway sobre initdb, Testcontainers sobre H2, puerto 8081, `ddl-auto: validate`, PKs UUID desde el inicio).

[[checklist-reutilizacion]] actualizado con el progreso real: pasos 1 y parte del 2 completados. Siguiente paso natural: portar `shared/domain/events` ([[aggregate-root-pattern]]).

## [2026-08-27] ingest | Estructura de paquetes, migración de bootstrap y contenedor de la aplicación

Tres avances grandes en MalphasOS, cada uno en su micro-commit.

**Estructura de paquetes** (178 directorios, sin archivos todavía). Se adoptó camelCase para los paquetes multipalabra y se eliminó el sufijo `_hexagon`. Tres correcciones sobre el original al crearla: `domain/exception` consistente en todos los módulos (el original mezcla ubicaciones), `technicalVerificationEquipment` fuera de `domain` porque el propio código original aclara que no es agregado, y `model` renombrado a `equipmentModel` por ser ambiguo con el paquete convencional de DTOs. Detalle en [[decisiones-tecnicas-malphasos]].

**Migración de `bootstrap`** (9 clases). No fue copia literal: se corrigieron seis problemas del original, entre ellos dos con impacto de seguridad — el handler de `DataAccessException` devolvía nombres de tablas y SQL al cliente, y `KeycloakRoleConverter` hacía casts sin verificar sobre los claims de un token, que es entrada externa no confiable. Todos registrados en [[deuda-tecnica-y-riesgos]] y detallados en [[manejo-global-excepciones]] y [[seguridad-keycloak-backend]].

**Hallazgo de diseño en Spring Security**: apagar `app.security.enabled` no dejaba la API abierta sino protegida por la cadena por defecto de Spring, con contraseña generada — Swagger UI devolvía 401. Ni una intención ni la otra. MalphasOS añade `SecurityDisabledConfig`, una cadena `permitAll` explícita con advertencia en el arranque. No existe equivalente en el original.

**Contenedor y proyecto de Compose**. Nota nueva: [[dockerfile-y-contenedores]], que documenta los cuatro problemas del Dockerfile original (ejecuta como root, JDK completo en runtime, sin `.dockerignore`, `CMD` en vez de `ENTRYPOINT`) y cómo se corrigieron. Se incorporó Spring Boot Actuator para tener un healthcheck real, exponiendo únicamente `health`. Trampa encontrada: el health indicator de RabbitMQ apunta a `localhost` por defecto y reporta DOWN dentro del contenedor con la aplicación sana.

Verificado en ejecución: los cuatro servicios llegan a `healthy`, Swagger UI responde con sus cinco grupos, Flyway valida la migración por red interna y el proceso corre como `uid 100`, no root.

Siguiente paso del checklist: portar `shared/domain/events` ([[aggregate-root-pattern]]).

## [2026-08-28] ingest | Migración completa de person_hexagon, primer módulo de dominio

Seis micro-commits de adentro hacia afuera: dominio, esquema, aplicación, persistencia, identidad y REST. Se conservó el patrón de **Generación 1** del original por decisión explícita del usuario, pese a que el wiki recomendaba Generación 2.

El resultado no es una copia: la migración **destapó 22 defectos**, inventariados en la nota nueva [[migracion-person-hallazgos]]. Los de mayor impacto:

- **El endpoint de creación de personas fallaba siempre**: su DTO no llevaba `tipoPersona` pese a alimentar una columna `NOT NULL`.
- **`PersonService` dependía del adaptador concreto de Keycloak, no del puerto.** `PersonIdentityPort` existía sin que nadie lo usara, lo que anulaba el propósito de la arquitectura hexagonal.
- **`validar_roles_persona()` era código muerto**: la función existía pero ningún `CREATE TRIGGER` la asociaba a la tabla. Dos reglas de negocio que nunca se ejecutaron; ahora viven en el dominio.
- **Fuga de conexiones**: el `Response` de JAX-RS nunca se cerraba al crear usuarios en Keycloak.
- **Un `switch` sin caso por defecto** habría creado usuarios sin ningún grupo —sin permisos— al agregar un `RoleType` nuevo.
- **`KeycloakUnauthorizedException` respondía 401** al llamante, culpándolo de una mala configuración del servidor.

Nota nueva también: [[antipatron-open-in-view]]. Desactivar esa opción, que Spring Boot activa por omisión, sacó a la luz un `LazyInitializationException` latente en el adaptador de persistencia del original. Es la señal de que la carga perezosa dependía de un efecto colateral del framework y no de transacciones declaradas.

**Tres de los defectos los encontraron las pruebas, no la lectura del código**: el `LazyInitializationException`, la desincronización entre el enum `PersonType` y el catálogo de la base, y un error propio al escribir `"ingeniero"` donde correspondía `ENGINEER`.

Además, en esta tanda se tradujeron al inglés los asuntos de los 26 commits del historial y todos los identificadores del código, conservando en español los campos del dominio por coincidir con las columnas de la base. Ver [[decisiones-tecnicas-malphasos]].

58 pruebas en verde. Los catorce endpoints del módulo quedaron verificados contra la base real, incluido el borrado lógico y la traducción de una regla de dominio a un 400 con mensaje útil.

## [2026-08-28] ingest | Realm de Keycloak y activación de la seguridad

El realm se adaptó **transformando el export original** en lugar de reescribirlo, de modo que se conservan los 21 flujos de autenticación, los 14 client scopes, los tres clients con sus roles y los permisos del service account.

**Bug crítico encontrado en el realm original**: `admin.full` está definido como rol pero **no asignado a ningún grupo**, y es exactamente el permiso que exigen todos los controladores. Con esa configuración, cualquier usuario recibe 403 en todos los endpoints: la API es inutilizable. `client.delete` y `super.admin.full` también quedaban huérfanos.

**Segundo hallazgo**: el realm fija `attributes.frontendUrl` en `http://keycloak:8080`, un valor que anula `KC_HOSTNAME` y que ningún navegador puede resolver. Con él, autenticarse desde fuera de Docker es imposible.

**Un error propio corregido.** Al contenerizar cambié `KC_HOSTNAME` de `keycloak.test` a `localhost` para no obligar a editar `/etc/hosts`. Eso rompió la consistencia del emisor: el token se firma con la URL pública y el backend lo validaba contra el nombre interno del servicio, devolviendo 401 con tokens válidos. Lo verifiqué empíricamente antes de asumirlo. La solución no fue revertir sino separar `issuer-uri` (público, el del claim `iss`) de `jwk-set-uri` (interno, de donde bajan las claves). Nota nueva: [[issuer-uri-vs-jwk-set-uri]].

También se endureció el realm: protección contra fuerza bruta activada con bloqueo a los cinco intentos en vez de treinta, política de contraseñas, y el client público del frontend deja de ofrecer el flujo de contraseña directa que no necesita al usar PKCE.

64 pruebas en verde, seis de ellas nuevas en `SecurityIntegrationTest`. Verificado contra la aplicación contenerizada: sin token responde 401, con un token real de Keycloak sin permisos responde 403, y tras asignar `admin.full` responde 200.

Queda pendiente una decisión: los quince roles granulares del realm describen un control de acceso fino por recurso, pero el código solo comprueba `admin.full`. El modelo existe y nunca se aprovechó.

## [2026-08-28] ingest | Login desde Swagger y un hueco de validación que encontró una prueba manual

Se configuró el inicio de sesión de Keycloak desde Swagger UI con Authorization Code y PKCE, en lugar del esquema bearer que obligaba a pegar un token caducable a mano. El realm suma la URL de retorno de Swagger y un usuario de desarrollo `dev.admin` dentro del grupo `admins`, porque no traía ninguno con el que iniciar sesión. Su contraseña queda en el archivo del realm: aceptable para desarrollo local, nunca para un entorno desplegado.

**Al probar la aplicación a mano apareció un defecto que las 64 pruebas automáticas no detectaban.** Una petición con `tipoPersona: MANAGER` y `segundoTipoPersona: ADMIN` respondía 500 con un escueto "Database error".

La causa fue un error propio, no heredado: al trasladar las reglas de combinación de tipos al dominio se portaron las dos de la función `validar_roles_persona()` pero se pasó por alto una tercera, que vivía en la restricción `CHK_segundo_tipo_persona` de la tabla. El dato inválido atravesaba el dominio, la base lo frenaba, y el cliente recibía un error de servidor sin explicación.

Nota nueva: [[reglas-de-negocio-en-el-esquema]], con los seis sitios donde un esquema SQL esconde reglas de negocio y cómo comprobar que no queda ninguna al migrar un módulo. Es directamente aplicable a `client` y `equipment`, que aún están por migrar.

Se corrigió además un defecto del original que quedaba tapado por el mismo síntoma: **toda violación de integridad se reportaba como 500**, de modo que una cédula duplicada —un error del cliente— se presentaba como fallo del sistema. Ahora responde 409 con código propio, y el detalle técnico va al log.

La lección que deja: las pruebas escritas por quien migra verifican lo que entendió, no lo que existe. Una regla que nadie identificó no aparece en ninguna prueba. De ahí el valor de ejercitar la aplicación a mano contra datos reales.

66 pruebas en verde, dos de ellas nuevas: una para el caso concreto y otra que recorre todos los valores del enum, de modo que agregar uno nuevo obligue a decidir si es válido como tipo secundario.

## [2026-08-29] ingest | Dos defectos heredados que la lectura del código no vio

Cierre del módulo `person`. Los dos defectos que quedaban los destapó la misma prueba manual —intentar registrar un ingeniero desde Swagger— con las 68 pruebas automáticas en verde. Ninguno de los dos era inventado en la migración: ambos existen también en el original, se portaron fielmente y por eso pasaron desapercibidos.

**El adaptador de identidad estaba traducido a medias.** `createUser` interpretaba los códigos HTTP de la respuesta de Keycloak, pero no capturaba nada. El cliente puede fallar **antes** de entregar respuesta —si no consigue autenticarse contra la Admin API o no alcanza el servidor lanza en vez de devolver un código—, y esa excepción escapaba hasta el servlet como un 500 con el cuerpo por defecto de Spring, fuera del contrato de errores del API. `deleteUser`, en el mismo archivo, sí lo contemplaba: la inconsistencia vivía dentro de una sola clase.

Lo que hace el caso interesante es que **la causa real viaja envuelta**: el cliente JAX-RS mete el fallo dentro de un `ProcessingException` y el código HTTP queda en alguna causa más abajo, de modo que hay que recorrer la cadena para distinguir un 401 de un DNS caído. Y la traducción obliga a decidir de quién es la culpa: cuando el servicio no logra autenticarse contra su dependencia, la respuesta correcta es **502**, no 401 — el llamante no tiene nada que corregir.

Nota nueva: [[traduccion-de-fallos-de-adaptadores]], que generaliza las dos formas en que falla un adaptador de salida y cómo probar la que nadie prueba. Aplica directamente a `client` y `equipment`, aún por migrar.

**Los secretos de los clients confidenciales eran la máscara del export.** Keycloak no exporta los secretos: escribe `"secret": "**********"`. El problema es que **al reimportar toma esa máscara literalmente como el valor real**, de modo que ambos clients quedaron con una credencial trivial y, además, con aspecto de estar oculta al mirarla en la consola, que enmascara exactamente igual. Verificado: los dos `realm-export.json` del original lo traen así, luego cualquiera que reconstruya ese entorno desde el export obtiene la misma credencial conocida.

Se optó por fijar secretos de desarrollo explícitos, cuyo propio nombre advierte que no sirven fuera de local, en vez de eliminar el campo para que Keycloak genere uno aleatorio: lo segundo es más seguro pero obliga a copiar el secreto a mano cada vez que se recrea el contenedor, y este realm ya es explícitamente de desarrollo.

Un detalle menor del mismo trabajo: `@Valid` estaba sobre las listas de contactos en vez de sobre su argumento de tipo (`List<@Valid Email>`), forma que Hibernate Validator acepta pero marca como obsoleta, llenando el log en cada petición.

Actualizadas [[keycloak-configuracion]], [[migracion-person-hallazgos]] —con una categoría nueva para los defectos heredados que sobreviven a la revisión—, [[deuda-tecnica-y-riesgos]], [[decisiones-tecnicas-malphasos]] y [[checklist-reutilizacion]], donde `person` queda cerrado. Verificado extremo a extremo: el registro responde 201, crea el usuario en Keycloak con el mismo identificador que la persona, lo asigna al grupo según su rol, y un nombre repetido responde 409. 68 pruebas en verde, dos nuevas que cubren el fallo de autenticación y el de red del adaptador.

La lección que deja el módulo completo, y que conviene tener presente al empezar el siguiente: **de los seis defectos que encontró la ejecución y no la lectura, la mitad estaba en el original y se leyó sin verla**. Los dos de hoy salieron de archivos que ya se habían revisado y corregido: en el adaptador se arreglaron cuatro cosas y se pasó por alto una quinta a diez líneas; en el realm, cinco de seis. Revisar buscando defectos conocidos no equivale a revisar entero, y la atención se agota en lo que se fue a buscar.

## [2026-08-29] ingest | El wiki afirmaba una ambigüedad que no existe

Exploración de `client_hexagon` como preparación para migrarlo. El hallazgo principal es una **corrección a este wiki**, no al código original.

La nota `relacion-cliente-persona-ambiguedad` sostenía que la relación entre `Manager` y `Person` era una decisión de diseño sin resolver, y que el vínculo era "posible pero no confirmado". **Es falso.** La relación está decidida e implementada en tres capas independientes:

1. **El esquema**, con identidad compartida: `encargado.k_identificador` es a la vez PK de la tabla y FK a `persona`. Que la PK *sea* la FK distingue "un encargado **es** una persona" de "tiene una".
2. **El servicio**: `HeadquarterService.addManagerLogicGetUUID()` crea la persona vía `PersonCommunicationPort` con `tipoPersona = MANAGER` y usa el UUID devuelto como identificador del encargado.
3. **El DTO**: `ManagerUseCaseRequest` transporta `cedula`, nombres, correos y teléfonos — campos de persona.

El error vino de revisar solo los archivos de dominio, que es justamente la única capa donde la relación **no** aparece. La conclusión práctica se invierte: no hay una decisión de diseño que tomar antes de migrar `client`, hay una relación que hacer explícita en el modelo. Lo que sigue abierto es cómo expresarla —`@MapsId` conservando la forma del esquema, o absorber el rol dentro de `Person`—, que es una pregunta bastante más pequeña.

La nota se renombró a [[relacion-manager-persona]], se reescribió con la corrección declarada arriba, y se ajustó el encuadre en las siete notas que la citaban dándola por ambigua.

**Deja una lección sobre este wiki**: una afirmación negativa —"no existe relación"— no se puede sostener revisando una sola capa. El dominio decía la verdad sobre sí mismo y mentía sobre el sistema.

Otros hallazgos de la exploración, agregados a [[deuda-tecnica-y-riesgos]]: `tipoEncargado` es un `String` cuyo javadoc documenta dos valores que la restricción `CHK_tipo_encagado` rechaza; `encargado` tiene `k_id_sede` y `k_id_area_servicio` ambas anulables sin nada que fuerce cuál corresponde según el tipo; y `Manager` carece de puertos propios, gestionándose a través de los servicios de sede y área. Los dos primeros los encontró aplicar [[reglas-de-negocio-en-el-esquema]], que para eso se escribió.

**El prerequisito real para migrar `client`**: `HeadquarterService` y `ServiceAreaService` dependen de `PersonCommunicationPort`, el puerto que quedó aplazado al migrar `person` por importar tipos de `infrastructure`. Sin resolverlo, `client` no arranca. Anotado en [[checklist-reutilizacion]].

## [2026-08-29] ingest | El modulo que este wiki llamaba ejemplar, visto por dentro

Tres pasos de construcción de una vez: el contrato publicado de `person` hacia otros módulos, el contrato de eventos de dominio, y el módulo de ubicaciones —esquema y dominio—. 130 pruebas en verde.

**El hallazgo que obliga a corregir este wiki.** [[dominio-ubicacion]] describía `location_hexagon` como *"el mejor ejemplo pedagógico de cómo se ve el patrón completo"*, y [[aggregate-root-pattern]] daba la pieza compartida por `reusable:alta` **"tal cual, sin cambios"**. La forma sí es ejemplar y es la que se está replicando. El código traía cuatro defectos:

Los agregados llevaban `@Data`, que genera un setter público por campo: se podía renombrar un país sin emitir evento y sin pasar por validación alguna, que es exactamente lo contrario de aquello para lo que un agregado existe. Tenían `@EqualsAndHashCode(callSuper = true)` sobre una superclase que no redefine `equals`, de modo que **dos países con datos idénticos nunca resultaban iguales** ni coincidían en un `HashSet`. `updateCountryPatch` escribía `"country.patch"` en la metadata mientras construía un `CountryUpdatedEvent`, así que un consumidor que filtrara por tipo y otro que filtrara por clase veían cosas distintas. Y `deleteCountry()` no modificaba estado alguno: el estado activo ni siquiera existía en el modelo, vivía solo en la columna.

Aparte, `City.createIdFromName` derivaba la llave primaria de las **dos primeras letras del nombre**. Bogotá y Boyacá producen ambas `"BO"`. La segunda ciudad que empezara igual chocaba contra la llave de la primera.

Nota nueva: [[migracion-location-hallazgos]]. Y las dos notas que lo idealizaban quedan corregidas con la constancia al principio, como pide el schema.

**La lección, que es la misma que dejó la corrección de [[relacion-manager-persona]] hace dos entradas**: un módulo puede tener la forma correcta y la implementación equivocada. Este wiki lo había leído por su estructura, que es lo que salta a la vista al abrir los archivos, y no por su comportamiento. De ahí que `reusable:alta` merezca un matiz que no tenía: **alta para el patrón, no necesariamente para el código**.

**Del contrato de eventos** salió otra fuga: `EventMetadata` llevaba un campo `eventTopic` donde el dominio escribía `"events-domain"`, el nombre del exchange de RabbitMQ —un detalle de transporte dentro del modelo, duplicando el valor que el despachador ya tenía como constante—. El campo desaparece. Se retira también `Serializable`, tras verificar que el `RabbitMQConfig` del original usa `JacksonJsonMessageConverter` y la serialización de Java no interviene en ningún punto. Y no se porta el despachador de Rabbit: no hay consumidor, su clave de publicación no casa con su propio binding, y los listeners que lo consumirían están desactivados.

**Dos decisiones tuyas quedan registradas en [[decisiones-tecnicas-malphasos]]**, y una de ellas invalida el orden que este wiki daba por bueno:

`location` va **antes** que `client`. La causa es dura: `sede.k_id_ciudad` es `NOT NULL` y apunta a `ciudad`, que a su vez necesita `pais`. Sin las tablas de ubicación la migración de clientes no se puede ni escribir. El orden anterior queda tachado en la nota, no borrado.

`representante_legal` se porta y se implementa. Es una tabla que descubrimos explorando el esquema: vincula persona y cliente por identidad compartida, igual que `encargado`, y **no tiene una sola línea de código en el original** —la única aparición del nombre en todo el backend es un `example` dentro de un javadoc—. Es lo que le falta al tipo `CEO_CLIENT`, que existe en el enum, en el catálogo de la base y en los grupos del realm, para poder asociarse a algún cliente. El modelo de datos promete algo que el sistema no hace.

Actualizadas [[aggregate-root-pattern]], [[dominio-ubicacion]], [[eventos-de-dominio]], [[dominio-cliente]], [[relacion-manager-persona]], [[deuda-tecnica-y-riesgos]] —ocho filas nuevas, 53 en total—, [[decisiones-tecnicas-malphasos]] y [[checklist-reutilizacion]].

## [2026-08-29] ingest | Location cerrado, y un agujero de seguridad en el modulo que nadie miraba

Aplicación, persistencia y REST de ubicaciones. Con esto `location` queda completo de punta a punta y `client` se queda sin bloqueos. 164 pruebas en verde.

**El hallazgo que más pesa es de seguridad.** `location_hexagon` **no tiene una sola anotación de autorización en ningún archivo**, frente a los once archivos con `@PreAuthorize` de `person` y `client`. Bastaba un token válido de cualquier usuario —cualquier ingeniero, cualquier encargado de cliente— para crear o borrar un país, que es la tabla de referencia de la que cuelgan clientes, ciudades y fabricantes. Pasa a exigir `admin.full` en las diez operaciones.

Y el borrado era **físico**: `deleteById`, pese a que la tabla tiene `b_estado_activo` y a que el resto del sistema usa borrado lógico. El agregado emitía un evento diciendo "deleted" mientras la fila desaparecía de verdad. Sobre `pais` habría chocado además con las claves foráneas de tres tablas.

Los otros dos: el `PUT` recibía el identificador por la ruta y construía el comando con el del cuerpo, pasando el de la ruta al servicio por separado, sin que nada comprobara que coincidían; y `PATCH` no validaba la petición mientras `PUT` sí.

**Un hallazgo con consecuencias más allá de este módulo**: MapStruct no sirve para construir un agregado de Generación 2. Construye el destino por setters o por builder, y un agregado no ofrece ninguno de los dos a propósito —se entra por `create`, que registra un evento, o por `rehydrate`, que no—. Generar el mapeo exigiría abrir justo la puerta que el agregado cierra. Los mappers de persistencia van a mano, y lo mismo aplicará a `client` y `equipment`. Registrado en [[patron-mapper-mapstruct]] con la regla completa por dirección.

**Queda resuelta una pendiente que este wiki arrastraba**: si el manejo de excepciones comparte una base entre módulos o se repite por contexto. Al escribir el segundo catálogo hubo que decidir, y se optó por repetir. Cada contexto acotado es dueño de su contrato de error; lo que se duplica es la forma, no el comportamiento. El coste queda anotado en [[manejo-global-excepciones]]: cuando llegue `client` habrá una tercera copia, y si algún día hay cinco sin que ninguna diverja, la decisión merecerá revisarse.

Un apunte de método, porque se repitió el patrón de las entradas anteriores. Los cuatro defectos del dominio salieron leyendo el código; **los cuatro de las capas de fuera salieron al ejecutarlo o al compararlo con lo ya migrado**. El de autorización apareció por preguntarse por qué `location` no tenía los `@PreAuthorize` que `person` sí llevaba: no se ve leyendo un archivo, se ve comparando dos módulos.

Actualizadas [[migracion-location-hallazgos]], [[patron-mapper-mapstruct]], [[deuda-tecnica-y-riesgos]] —cuatro filas nuevas, 57 en total—, [[manejo-global-excepciones]], [[dominio-ubicacion]], [[decisiones-tecnicas-malphasos]] y [[checklist-reutilizacion]]. La lista de pendientes de decidir baja a uno.

## [2026-08-30] ingest | Esquema de clientes, y una relacion que este wiki leyo mal

`V4__client.sql`: siete tablas —cliente con sus correos y teléfonos, sus representantes legales, sus sedes, las áreas de servicio de cada sede y los encargados de unas y otras—. 177 pruebas en verde.

**Corrección.** La entrada del 2026-08-29 y la nota [[relacion-manager-persona]] afirmaban que `representante_legal` vinculaba persona y cliente *"exactamente con el mismo patrón de identidad compartida"* que `encargado`. Es falso. Su llave primaria es **compuesta**, `(k_identificador, k_id_cliente)`, de modo que la relación es de muchos a muchos: una persona puede representar a varios clientes y un cliente tener varios representantes.

El error vino de mirar los nombres de las columnas —`k_identificador`, FK a persona, igual que en `encargado`— sin leer la llave primaria, que es justamente donde se decide la cardinalidad. Dos tablas con las mismas columnas y llaves distintas son dos relaciones distintas. La nota queda corregida con una tabla comparativa, y la diferencia importa al modelar: `encargado` se expresa con `@MapsId` sobre `Person` y `representante_legal` no puede, porque su identidad no es la de la persona.

**La restricción que más aporta al esquema nuevo** es la de asignación del encargado. El original dejaba `k_id_sede` y `k_id_area_servicio` ambas anulables, con un `t_tipo_encargado` que declaraba de qué se encargaba y nada que atara una cosa a la otra: cabía un `HEADQUARTER` sin sede, con área, con las dos o con ninguna. El tipo decía una cosa y las claves foráneas otra.

`equipo_cliente` no entra: su clave foránea apunta a `modelo`, que pertenece al módulo de equipos y arrastra también `equipo` y `fabricante`. Hay una prueba que fija que la tabla todavía no existe, para que no se olvide.

El resto de correcciones: llave UUID en `cliente` con el NIT como llave natural, igual que se hizo con el código ISO del país; correos y teléfonos que exigen dueño; unicidad de sede por cliente y de área por sede, que no existían; las tres columnas de dirección renombradas al prefijo del esquema; y dos nombres de restricción con letras traspuestas.

**Nueva sección en [[deuda-tecnica-y-riesgos]]: "Deuda propia de MalphasOS".** Hasta ahora esa nota solo recogía defectos del original, y conviene no mezclar. Estrena una entrada nuestra: en `V2__person.sql` dejamos anulable el dueño de los correos y teléfonos de una persona, y en `V4__client.sql` decidimos lo contrario para los del cliente. Los dos módulos hacen cosas distintas con el mismo problema; corregirlo exige una migración propia.

## [2026-09-02] ingest | Client cerrado: el primer modulo que se reconstruye en vez de portarse

Esquema, cuatro agregados, aplicación, persistencia y REST. Con esto `client` queda completo salvo `equipo_cliente`, y solo falta `equipment`. 275 pruebas en verde.

**Es el primer módulo que no se porta.** `person` y `location` se migraron corrigiendo defectos sobre la estructura del original; aquí el original es Generación 1 —CRUD anémico, sin agregados ni eventos— y este wiki lo marca como patrón a no replicar. Se conservó la jerarquía conceptual y se rehízo todo lo demás.

**La decisión que dio forma a todo** fue elegir cuatro agregados pequeños que se referencian por identificador, en vez de un `Client` que contuviera sus sedes, sus áreas y sus encargados. Cargar un cliente no arrastra su organización entera, y dos personas editando sedes distintas no compiten por la misma fila. El coste, asumido: ninguna transacción abarca cliente y sede a la vez.

**`representante_legal` se implementó por primera vez.** La tabla existía en el esquema original sin una sola línea de código —la única aparición del nombre en todo el backend era un `example` dentro de un javadoc—, y era justo lo que le faltaba al tipo `CEO_CLIENT` para poder asociarse a algún cliente. El modelo de datos prometía algo que el sistema no hacía.

**Aparecieron las primeras reglas que ningún esquema puede expresar.** No se abre un área en una sede cerrada, y no se pone a nadie al frente de algo cerrado. Una clave foránea comprueba que una fila exista, no que esté activa, y con borrado lógico esas dos cosas dejan de ser la misma. Viven en los servicios, con sus pruebas, y el patrón se repetirá en `equipment`.

**El original siempre creaba una persona nueva** al añadir un encargado, de modo que un ingeniero de la empresa no podía figurar además como encargado sin duplicarse. Ahora hay dos caminos: `register` crea la persona, `assign` parte de alguien que ya existe. Y `register` valida el destino **antes** de crear la persona: al revés, un fallo dejaría una persona huérfana en la base.

**Es también el primer módulo que habla con otros dos**, `person` para el representante legal y el alta de encargado, `location` para la ciudad de la sede. Eso obligó a que su advice traduzca `CityNotFoundException` y `PersonNotFoundException`, que si no escaparían al manejador transversal como un 500.

Nota nueva: [[migracion-client-hallazgos]], con los ocho defectos del original corregidos y el detalle de las decisiones.

**Dos entradas nuevas en la deuda propia.** La primera incomoda: **la batería es intermitente**. Una ejecución dio 3 errores por la comprobación de salud de RabbitMQ contra `localhost:5672`, y la siguiente, sin tocar nada, dio 251/251. Una batería que da dos resultados distintos deja de servir como señal; conviene desactivar esa comprobación en el perfil de pruebas, que ningún test usa la mensajería. La segunda es el aplazamiento consciente de `equipo_cliente`.

Actualizadas [[dominio-cliente]], [[decisiones-tecnicas-malphasos]], [[deuda-tecnica-y-riesgos]] y [[checklist-reutilizacion]], donde `client` queda cerrado y `equipment` pasa a ser lo único pendiente.

## [2026-09-02] ingest | Equipment cerrado en cinco pasos: termina la migracion del backend

Esquema, seis agregados, aplicación, persistencia y REST. Con esto **los cuatro módulos de dominio están completos** y la migración del backend termina, salvo la segunda tanda de `equipment`. 338 pruebas en verde.

Este wiki llevaba cinco pasos de retraso: su última entrada era el cierre de `client`, y ni el esquema de equipos ni sus agregados ni sus tres capas de fuera estaban registrados. Esta entrada los cubre todos.

**El hallazgo de modelado que más aporta está en `EquipmentType`, y es un booleano que sobraba.** El original tenía `b_verificable` como campo y `n_tipo_verificacion` como columna, sin nada que los atara y sin que el dominio modelara siquiera la segunda: cabía un tipo marcado como verificable del que nadie sabía cómo se verifica. Ahora `isVerificable()` se **deriva** de si consta la modalidad —un tipo es verificable exactamente cuando se sabe cómo verificarlo—, un `CHECK` lo respalda desde el esquema, y el mapper de persistencia deriva el booleano al guardar y lo ignora al leer. La misma invariante defendida en tres capas, y el estado inconsistente deja de ser expresable. Es el ejemplo más limpio del proyecto de qué significa quitar un campo en vez de validarlo.

**La tabla `equipo` no guarda un equipo.** No tiene un solo atributo propio más allá de sus dos claves foráneas: es la asociación marca↔tipo, es decir qué tipos fabrica cada marca. Se conserva el nombre para no divergir del original, pero se documenta en el esquema, en el agregado y en el controlador. Y sus dos referencias son **inmutables**: el original ofrecía `updateEquipment` y `updateEquipmentPatch`, que habrían convertido en mentira todos los modelos colgados de esa asociación. No hay operación de cambio, y una prueba fija el 405 **como contrato, no como omisión**.

**Un patrón de método que vale la pena repetir.** `V4__client.sql` dejó `equipo_cliente` fuera a propósito, y para que no se olvidara `ClientSchemaTest` llevaba una prueba que fijaba que la tabla *no existía*. Al aparecer, esa prueba se rompió — exactamente lo que se le pedía— y se retiró. Una omisión consciente marcada con una prueba que falla cuando deja de ser una omisión envejece mucho mejor que un comentario que nadie relee.

**Se invierte por primera vez la dirección entre módulos.** Hasta ahora `client` consultaba a `person` y a `location`; ahora `equipment` consulta a `client` por el área de servicio. No hay ciclo, porque `client` no conoce a `equipment`. Y con tres invariantes nuevas del tipo "está activo, no solo existe" —modelo sobre asociación retirada, unidad de modelo retirado, equipo en área cerrada— ya van **cinco** en el proyecto, todas en los servicios porque ninguna clave foránea puede encargarse de ellas.

Seis defectos del esquema original corregidos, entre ellos un `d_amperaje numeric(2)` que redondeaba 2.5 A a 3 y no admitía 120 A, cuatro columnas anulables que dejaban entrar modelos que no pertenecían a nada y unidades de las que no se sabía qué eran ni dónde estaban, y la ausencia total de unicidad en las cinco tablas del catálogo.

**Lo que apareció al revisar la capa REST antes de commitearla**, y que compilaba y pasaba las 337 pruebas:

Los grupos de OpenAPI **no casaban con las rutas**. `OpenApiConfig` se escribió al portar la configuración transversal, mucho antes que estos controladores, y pedía `/equipment`, `/equipment-models` y `/client-equipment` cuando las rutas son `/equipments`, `/models` y `/client-equipments`. Tres de los seis recursos no aparecían en ningún grupo de Swagger. **El fallo no avisa**: un patrón que no casa con ninguna ruta no es un error, simplemente deja el recurso fuera. Al buscar más instancias apareció una cuarta, `/v1/api/managers`, que el grupo `client` nunca declaró y que **sigue pendiente**. Registrado en [[openapi-swagger]] con la lección de método: si el grupo se declara antes que el controlador, la única forma de saber que casa es una prueba contra el documento generado.

Tres `PUT` donde la convención dice `PATCH`, en rutas de sub-recurso. Eran defendibles —reemplazan del todo y son idempotentes—, pero dos verbos con la misma semántica repartidos según quién escribiera cada controlador cuestan más que la precisión del matiz.

Y un código de error que servía para dos cosas incompatibles: un área inexistente respondía **404** con `ERR_EQUIPMENT_007`, "Invalid equipment data", el mismo código que sale con **400** cuando una regla rechaza la petición. Ahora cada referencia externa lleva código propio.

**Corrección a lo que se dijo durante esa revisión.** Se afirmó que `client` daba código propio a cada referencia externa y que `equipment` se desviaba del patrón. Es falso: `ClientControllerAdvice:62` agrupa `CityNotFoundException` y `PersonNotFoundException` bajo `INVALID_CLIENT_DATA` exactamente igual. No era una desviación de `equipment` sino un defecto del patrón entero, y `client` **sigue sin corregir**. Anotado como deuda propia.

**Y una corrección al propio checklist**, que arrastraba contradicciones internas desde hacía tres pasos: daba por pendientes `shared/domain/events`, el dispatcher, el primer hexágono de Generación 2 y la jerarquía de clientes, cuatro cosas que sus propias entradas de la sección 5 declaraban hechas. Quedan marcadas con su fecha real. El dispatcher se marca **parcial**, que es lo cierto: `SpringEventDispatcher` está en marcha y `RabbitMQDispatcher` no se ha portado.

Nota nueva: [[migracion-equipment-hallazgos]]. Actualizadas [[dominio-equipo-mantenimiento]] —que pasa a advertir que describe el original y no lo que MalphasOS hace—, [[openapi-swagger]], [[decisiones-tecnicas-malphasos]] con nueve decisiones del módulo, [[deuda-tecnica-y-riesgos]] —siete defectos nuevos del original, 63 en total, y tres entradas nuevas de deuda propia— y [[checklist-reutilizacion]], donde la migración del backend queda cerrada salvo verificaciones técnicas y datos metrológicos.

## [2026-09-02] ingest | Las dos deudas que abrio la revision de equipment, cerradas el mismo dia

Dos correcciones en `client`, salidas de revisar la capa REST de `equipment` unas horas antes. 339 pruebas en verde.

**`/v1/api/managers` no aparecía en ningún grupo de OpenAPI.** El grupo `client` declaraba sedes, áreas y clientes, y nunca declaró encargados. Era la **cuarta** instancia del mismo fallo silencioso, tras las tres de `equipment`, y apareció justamente al ir a buscar más casos de aquellas: es la única forma en que este fallo se encuentra, porque nunca se manifiesta solo —no hay error de arranque, no hay log, el recurso simplemente no está en Swagger—.

Cada módulo lleva ahora una prueba que consulta su propio `/v3/api-docs/<grupo>` y exige que aparezcan todos sus recursos. **Los cinco grupos del proyecto casan hoy con las rutas reales**, y esta vez comprobado por una prueba y no leyendo dos listas en paralelo, que es exactamente lo que falló cuatro veces.

**Los códigos de error de `client` no distinguían "no existe" de "datos inválidos".** Una ciudad o una persona inexistentes salían como 404 con `ERR_CLIENT_005`, *"Invalid client data"*, el mismo código que sale con 400 cuando una regla rechaza la petición. Ahora llevan código propio, `006` y `007`.

Con esto los dos módulos que hablan con otros tratan sus referencias externas de la misma forma, y la regla queda enunciable sin excepciones: **un código de "no existe" no se comparte nunca con uno de "datos inválidos"**, porque salen con estados HTTP distintos y un cliente que solo mire el código no podría separarlos.

**Sobre cómo aparecieron las dos.** Ninguna la encontró leer el módulo donde vivían. La primera salió de preguntarse si el fallo recién corregido en `equipment` tenía más instancias; la segunda, de verificar una afirmación que se había hecho a la ligera —que `client` ya daba código propio a cada referencia externa— y descubrir que era falsa. Es el mismo patrón que ya registraron [[migracion-location-hallazgos]] y [[migracion-client-hallazgos]]: **los defectos de las capas de fuera aparecen comparando módulos entre sí, no leyendo uno solo**.

Actualizadas [[deuda-tecnica-y-riesgos]] —dos entradas de deuda propia cerradas, quedan tres—, [[openapi-swagger]], [[migracion-equipment-hallazgos]] y el `CONVENCIONES.md` de la raíz, cuyas convenciones REST ganan las dos reglas aprendidas hoy y estrenan una sección de OpenAPI.

## [2026-09-02] ingest | La ERS contrastada contra el codigo: seis defectos que ningun modulo delataba

Primer encargo real al subagente `documentador`: contrastar la sección 3.2 de la ERS contra lo que el código implementa de verdad. Trabajó en `docs/ieee830-alcance-implementado`, sin mergear. **Los seis defectos de código que reportó se verificaron uno a uno antes de anotarlos aquí.**

**El resultado del contraste, en una línea: de 31 requisitos funcionales, 8 están implementados y 23 no tienen una línea de código detrás.** Órdenes de trabajo (7), reportes (6), firma digital (2), inventario de existencias (2), alertas y calibración (2), módulo comercial (2) y dos de hojas de vida. Lo implementado es la gestión de clientes, el registro de equipos y los cinco requisitos de usuarios y seguridad.

**Los dos hallazgos que más pesan son de seguridad, y los dos estaban a la vista sin que nadie los mirara.**

Las **83** operaciones REST exigen `hasAuthority('admin.full')` —83 mappings, 83 anotaciones idénticas— y el realm solo concede ese rol al grupo `admins`. Los grupos `engineers` y `clients` reciben cuatro roles de lectura que **ninguna operación comprueba**. Un ingeniero autentica correctamente y recibe 403 en toda llamada. Es exactamente el defecto que [[keycloak-configuracion]] ya registraba del original —"los 15 roles granulares no se usan"— heredado intacto, y que nadie notó porque todas las pruebas de seguridad usan `admin.full`.

Y **dar de baja a una persona no le quita la entrada**: `PersonService.delete` marca `estadoActivo=false` y guarda, pero `personIdentityPort.deleteUser` solo se invoca desde el rollback de un alta fallida. La cuenta de Keycloak sobrevive y sigue emitiendo tokens válidos. El borrado lógico, que en el resto del sistema es una virtud, aquí deja una puerta abierta: el dato dice inactivo y la identidad dice que pase.

Los otros cuatro: `PersonService.update` no propaga nada a Keycloak; `EquipmentType.update` viola la convención propia de no emitir evento cuando nada cambia, porque solo compara `nombre` contra el valor actual; el NIT duplicado se deja a la restricción del esquema en vez de comprobarse en el servicio, al revés del criterio que el proyecto aplica a las referencias; y quedan seis directorios de andamiaje vacíos en `equipment`.

**Sobre el método, que es lo que hay que retener.** Ninguno de los seis lo habría encontrado leer el módulo donde vive. Aparecieron al preguntarle a un documento qué promete y al código qué cumple — la misma mecánica que ya habían registrado [[migracion-location-hallazgos]] y [[migracion-client-hallazgos]] al comparar módulos entre sí, aplicada ahora entre dos artefactos distintos. **Contrastar una especificación contra su implementación es una técnica de detección de defectos, no solo de documentación.**

**Y una deuda de documentación que no se arregla escribiendo**: los fuentes `.puml` de los diez diagramas de casos de uso **no están en el repositorio** —solo los `.svg` y `.pdf` compilados—, de modo que no se pueden regenerar ni corregir. Varios describen dominios que no existen. Junto con `RF-49` dependiendo de sí mismo y las dependencias a quince requisitos ausentes de la sección, queda todo en [[deuda-tecnica-y-riesgos]].

El `.tex` **estaba sin versionar**: el único commit que había tocado `Documentation/` añadió el PDF y los diagramas y dejó el fuente fuera del `git add`. Ya está en git, con un `.gitignore` propio para los artefactos de LaTeX.

Actualizadas [[deuda-tecnica-y-riesgos]] con dos secciones nuevas —seis defectos de código propio y cinco de la ERS— y el conteo de la batería, que subió a 339 al añadirse la prueba de OpenAPI de `client`.

## [2026-09-02] lint | Los diagramas no estaban perdidos: estaban fuera de main

Limpieza del repositorio antes de abrir un worktree, y salió una corrección que importa.

**Corrección.** La entrada anterior y [[deuda-tecnica-y-riesgos]] afirmaban que **los fuentes `.puml` de los diez diagramas de casos de uso no estaban en el repositorio** y que por tanto los diagramas no se podían regenerar. **Es falso.** Estaban en git desde el principio, en la rama `feat/client-headquarter`, 38 commits por detrás de `main`. Quien lo comprobó miró `main` y el árbol de trabajo —donde efectivamente solo hay `.svg` y `.pdf`— y concluyó lo razonable; el error fue mío al registrarlo sin verificar contra todas las referencias.

La lección se anota en la nota de deuda porque va a volver a pasar: **"no está en el repositorio" y "no está en `main`" no son lo mismo.** Una rama vieja sin mergear puede ser la única copia de algo, y `git log --all --diff-filter=A -- '<patrón>'` responde la pregunta de verdad en un segundo.

Rescatados a `main` los diez `.puml`, sus `.png`, el documento de constitución con sus imágenes, el devcontainer con la configuración de PlantUML que hace falta para compilarlos, y el `CONVENCIONES.md` de `Documentation/`, que resulta ser **el único sitio donde constan el cliente (BolívarBioingeniería LTDA), la duración estimada y el presupuesto del proyecto** — datos que ninguna otra parte del repositorio recoge.

Se rescató por archivo y no mergeando la rama: su `malphasos/` es anterior al módulo `equipment` y mergearla habría borrado 8.267 líneas de código. Quedaron fuera los artefactos de compilación y su `IEEE830.tex`, anterior al marcado de requisitos.

Lo que sigue en pie de esa deuda es lo que no se arregla recuperando archivos: **varios diagramas describen dominios que no existen** —órdenes de trabajo, firma digital, módulo comercial—. Ahora al menos se pueden corregir.

## [2026-09-08] ingest | El modelo de permisos: 83 anotaciones identicas dejaron de serlo

Cierre en el wiki de la tanda del modelo de permisos, construida en `feat/permission-model` (nueve commits, `e68f83e`…`2de115f`) y **todavía sin mergear a `main`**. Todo lo que sigue se verificó contra esa rama, no contra los resúmenes de quien la construyó.

**El defecto, que llevaba meses a la vista.** Las 83 operaciones REST exigían `hasAuthority('admin.full')` y el realm solo se lo daba al grupo `admins`. Los grupos `engineers` y `clients` recibían cuatro roles de lectura que **ninguna operación comprobaba**: autenticaban bien y recibían 403 en toda llamada. Y los dos tenían **exactamente los mismos cuatro**, de modo que un técnico de campo y un cliente externo eran indistinguibles para el sistema. Es el mismo defecto que [[keycloak-configuracion]] ya registraba del original —«los 15 roles granulares no se usan»— heredado intacto al migrar.

**Por qué nadie lo vio: todas las pruebas de seguridad usaban el rol que sí funcionaba.** Una batería que solo recorre el camino del administrador no dice nada sobre los demás perfiles, y no se distingue de una que los cubre todos mirando el porcentaje en verde. Es la misma mecánica que ya registraron [[migracion-location-hallazgos]] y [[migracion-client-hallazgos]]: **los defectos de las capas de fuera aparecen al comparar dos cosas entre sí** —aquí, lo que el realm reparte contra lo que el código comprueba—, no al leer el módulo donde viven.

**Las decisiones que valía la pena registrar**, todas en [[decisiones-tecnicas-malphasos]] y desarrolladas en la nota nueva [[modelo-de-permisos]]:

- **Expandir en un sitio en vez de repetir en 83.** Cada operación nombra solo la autoridad de su recurso. La alternativa, `hasAnyAuthority('admin.full','client.read')` en cada una, deja el modelo repetido 83 veces donde basta olvidar una para abrir un agujero silencioso. Una prueba impide que un controlador vuelva a nombrar al administrador.
- **Dos capas, a propósito.** El converter expande, y un bean `RoleHierarchy` declara lo mismo. No es duplicación: el converter solo interviene cuando la autenticación nace de un JWT que pasa por esa cadena de filtros. El coste —que las dos diverjan— se paga derivando ambas de la misma constante y probándolas por separado.
- **`expand()` añade y nunca quita.** Filtrar lo desconocido habría hecho desaparecer en silencio un rol recién creado en el realm, dentro de un converter, sin log. La pertenencia se decide por igualdad exacta, no por prefijo.
- **`equipment.assign` aparte de `equipment.write`**, porque asignar un equipo cambia quién responde por él, que es lo que un ingeniero hace y un administrativo no. Y **no existe `engineer.write`**: al encargado se le asigna.

**Tres afirmaciones del wiki resultaron falsas al verificarlas, y quedan corregidas con constancia.**

1. [[stack-spring-boot-4-particularidades]] explicaba el desfase entre los dos conteos de Surefire diciendo que **los `.txt` cuentan un `@ParameterizedTest` como una sola prueba**. Es falso: `ApiAuthorityTest` tiene un parametrizado y ningún `@Nested`, y `.txt` y XML dicen 19 los dos. La diferencia sale **entera de las clases con `@Nested`**, cuyo `.txt` dice literalmente `Tests run: 0`. Las dos que existían el 2026-09-02 suman 23 + 9 = **32**, exactamente el desfase que aquella medición atribuyó a los parametrizados. La cifra era correcta; la explicación apuntaba al mecanismo equivocado.
2. [[seguridad-keycloak-backend]] y [[decisiones-tecnicas-malphasos]] afirmaban que **la seguridad está desactivada en `application.yaml` porque el realm no existe todavía**. Dejó de ser cierto el 2026-08-28, cuando el realm se importó: hoy la propiedad es `enabled: ${APP_SECURITY_ENABLED:true}` y solo el `application.yaml` de pruebas la apaga.
3. [[deuda-tecnica-y-riesgos]] cerraba la deuda de OpenAPI del 2026-09-02 con que **«los cinco grupos del proyecto casan hoy con las rutas reales»**. El grupo `reports` apunta a `/v1/api/reports/**` y ese módulo no existe: no casa con nada. `location` y `reports` no tienen prueba de cobertura, y la de `person` solo comprueba que el documento responde 200 sin mirar qué trae. Es justamente el fallo silencioso que esa convención persigue, sobreviviendo dentro de la fila que lo daba por cerrado.

**Sobre el conteo de la batería, medido y no copiado.** Dos ejecuciones completas de `./mvnw test` el 2026-09-08 sobre `feat/permission-model`: **472** por el atributo `tests=` de los XML y **358** por los `.txt`, idénticas las dos veces, 41 clases, cero fallos. En `main` son 339 y 307. Y salió una trampa de método que explica por sí sola la «inestabilidad» que esta nota registraba: **`mvn test` no borra `target/surefire-reports`**. Se plantó a mano un XML falso con `tests="7"`, se corrió otra prueba y el archivo seguía ahí sumando; los informes de otra rama también sobreviven a un `git checkout`. **Al citar un conteo hay que borrar el directorio primero**, o el número no mide una ejecución sino la unión de todas las que pasaron por ahí.

**La intermitencia de la batería estaba mal diagnosticada.** Se atribuía entera a la comprobación de salud de RabbitMQ contra `localhost:5672`. La causa demostrada era otra: el ayudante `unico()` de las pruebas recortaba `nanoTime()` con `substring(0, 10)` y lanzaba cuando el resto tenía nueve dígitos, con **10 % de probabilidad por llamada en `ManagerPersistenceAdapterTest`**. Corregido. Lo de RabbitMQ sigue anotado pero sin caso reproducido: las dos ejecuciones de hoy salieron limpias **sin nada escuchando en 5672**, y la única prueba que consulta `/actuator/health` ya tolera un 503.

**Lo que queda abierto y quedó escrito** en [[deuda-tecnica-y-riesgos]], como deuda propia y no heredada: el **filtrado por dueño no existe** —un usuario del grupo `clients` ve todos los clientes y el catálogo entero, y ninguna clase fuera de `bootstrap/config` toca siquiera `Authentication`—, dejado fuera por decisión explícita y no por olvido; los dos grupos de OpenAPI sin prueba; las tres autoridades de `work-order` sin módulo detrás, marcadas con una prueba que fallará el día que aparezcan sus endpoints; y que **no es verificable que el realm que Keycloak importa sea el del repositorio**, porque las pruebas leen el archivo versionado y una edición en la consola no la ve nadie.

Y una deuda que **no** se cierra de rebote: «una persona retirada conserva su acceso» sigue abierta, reverificada hoy sobre el código. Decidir qué puede hacer cada rol es una cosa y quitarle la entrada a quien ya no está es otra.

**Y un cuarto dato falso, menor pero contable**: el `CONVENCIONES.md` de la raíz decía «57 defectos conocidos del original». Son **63**, contados fila a fila hoy; el log del 2026-09-02 ya daba esa cifra y el archivo de la raíz no se actualizó entonces.

Nota nueva: [[modelo-de-permisos]]. Actualizadas [[decisiones-tecnicas-malphasos]], [[deuda-tecnica-y-riesgos]], [[seguridad-keycloak-backend]], [[keycloak-configuracion]], [[stack-spring-boot-4-particularidades]], [[checklist-reutilizacion]] y el `CONVENCIONES.md` de la raíz, que afirmaba `@PreAuthorize("hasAuthority('admin.full')")` en todas las operaciones y una batería de 339 pruebas.

## [2026-09-09] ingest | Dar de baja a alguien ya le quita la entrada, pero solo a partir del proximo token

Cierre en el wiki de la tanda de seguridad construida en `fix/person-identity-sync` (`9588c6d`, `308cbb9`, `5fde17c`), **sin mergear a `main`**. Todo lo que sigue se verificó contra esa rama y contra los cuerpos de los commits, no contra los resúmenes de quien la construyó.

**Las dos brechas eran de la misma familia y las dos llevaban meses a la vista**, anotadas desde el contraste ERS↔código del 2026-09-02: `PersonService.delete` marcaba `estadoActivo = false` sin tocar Keycloak —la cuenta sobrevivía emitiendo tokens válidos— y `PersonService.update` no propagaba nada.

**El motivo que casi se registra mal.** Se deshabilita el usuario en vez de borrarlo, y la razón que primero viene a la cabeza —la simetría con el borrado lógico— es la floja. La dura es que **el identificador de la persona *es* el id del usuario de Keycloak**: `register` hace `UUID.fromString` sobre lo que devuelve `createUser`. Borrar rompería esa correspondencia para siempre y recrear la cuenta daría otro UUID, sin tabla de equivalencias que lo repare. El javadoc de `PersonService.delete` **sigue dando la razón floja** mientras el del puerto y el cuerpo del commit dan la buena; queda señalado en la nota nueva y **no se ha tocado el código**.

**Lo demás que valía la pena registrar**, todo en [[decisiones-tecnicas-malphasos]] y desarrollado en [[sincronizacion-con-proveedor-de-identidad]]: el orden **falla cerrado** —Keycloak antes de persistir, aceptando a cambio que la transacción siga abierta durante una llamada de red—, fijado con una prueba de orden porque mover una línea basta para invertirlo; un usuario inexistente no impide la baja, porque quien se dio de alta con `save` nunca tuvo cuenta; y no se añade `enableUser` porque no hay hoy ningún camino de reactivación que lo llamaría.

**Lo que no se puede propagar todavía, y por qué no es pereza.** `update` lleva a Keycloak solo nombre y apellido. **El correo no se puede sincronizar** mientras una persona tenga varios sin ninguno marcado como principal: no hay forma de saber cuál es el de la cuenta. Es un límite del modelo de datos, con migración por delante. Por eso la fila de `PersonService.update` en [[deuda-tecnica-y-riesgos]] queda **parcialmente resuelta**, no cerrada.

**El límite que se escribe en vez de disimularse.** Verificado contra un Keycloak 26.6.1 real: deshabilitar impide autenticarse y renovar —`invalid_grant`—, pero **un token emitido antes de la baja sigue abriendo el API hasta que caduca**, 300 s en este realm (`accessTokenLifespan` del `malphasos-realm-realm.json`, comprobado). El resource server lo valida solo con la firma. **La brecha queda cerrada para las autenticaciones nuevas, no para las ya emitidas**, y cerrarla del todo exige introspección por petición. Anotado también en [[seguridad-keycloak-backend]], que es donde lo buscará quien pregunte por la validación del token.

**Dos hallazgos que salieron de comparar, no de leer.**

1. Añadir `case 404` a `translateClientFailure` cambió la conducta de `deleteUser`, que ya existía: de sus **dos** caminos para un 404, el que pasa por la traducción da ahora `KeycloakUserNotFoundException`. Es inocuo —su único llamante captura `RuntimeException` y solo cambia el log—, pero era un cambio real que nadie había señalado, y deja una regla reutilizable: **un `switch` de traducción compartido tiene tantos llamantes como métodos lo usen, y añadirle un caso los modifica a todos**.
2. **Cambiar `tipoPersona` no mueve al usuario de grupo en Keycloak.** Quien deja de ser ingeniero conserva sus permisos. Verificado que es **heredado**: el adaptador original también fija el grupo una sola vez, en `createUser`. Sigue abierto y pertenece a la línea del [[modelo-de-permisos]], no a ésta.

**Y un defecto encontrado contrastando el `CONVENCIONES.md` de la raíz contra el código**, que no se ha arreglado: el archivo afirma «solo `PATCH`, sin `PUT`» sin acotarlo, y `person` **conserva tres `PUT`** —persona, correo y teléfono— del CRUD original. La convención se fijó al migrar `location` y nadie volvió sobre el módulo anterior. Anotado como deuda propia; el `CONVENCIONES.md` queda acotado.

**Sobre el conteo, medido y no copiado.** Dos ejecuciones completas de `./mvnw test` el 2026-09-09 sobre `fix/person-identity-sync`, borrando `target/surefire-reports` antes de cada una y **con nada escuchando en 5672**: idénticas, 36 clases, cero fallos, cero errores.

**Corrección: el atributo `tests=` de los XML tampoco cuenta todo.** [[stack-spring-boot-4-particularidades]] lo daba como el conteo bueno. Hay un tercero, y es mayor: **363** por el resumen de Maven —que coincide exactamente con el número de elementos `<testcase>`— frente a **361** por el atributo y **329** por los `.txt`. Los dos que faltan salen de una sola clase: `CatalogAggregatesTest` declara `tests="23"` y tiene 25 `<testcase>`, porque tres de sus clases `@Nested` definen un método con el mismo nombre, `referenciasObligatorias`, y el atributo agregado lo cuenta una vez. Comprobado sobre los 36 XML: es la única clase del proyecto con nombres repetidos y la única donde ambos números difieren. **Las cifras publicadas hasta ahora no estaban infladas: estaban ligeramente por debajo.**

**Corrección: la intermitencia ya no se atribuye a RabbitMQ, y ahora está cerrada por su lado.** El 2026-09-08 ya se había corregido el diagnóstico —la causa demostrada era `unico()` recortando `nanoTime()` con `substring(0, 10)`—; lo que se añade hoy es que ese arreglo **vivía solo en `feat/permission-model`**, que no está en `main`, y hubo que **traerlo por separado** a `fix/person-identity-sync` (`308cbb9`), aplicándolo además a `ClientSchemaTest`. La parte de `unico()` se da por cerrada; la de RabbitMQ sigue anotada como riesgo **sin caso reproducido**.

**Y un dato de contexto que faltaba en todas partes**: hay **dos ramas de código fuera de `main` que no descienden una de otra**. `feat/permission-model` parte de un `main` anterior y `fix/person-identity-sync` del actual. 361 **no** incluye las 139 pruebas de seguridad y 472 **no** incluye la baja en Keycloak; el día que se mergeen habrá que remedir, no sumar. Queda escrito en [[checklist-reutilizacion]] y en el `CONVENCIONES.md` de la raíz, que hablaba de una sola rama pendiente.

Nota nueva: [[sincronizacion-con-proveedor-de-identidad]]. Actualizadas [[dominio-persona-identidad]], [[seguridad-keycloak-backend]], [[decisiones-tecnicas-malphasos]], [[deuda-tecnica-y-riesgos]], [[stack-spring-boot-4-particularidades]], [[checklist-reutilizacion]], `index.md` y el `CONVENCIONES.md` de la raíz.

## [2026-09-09] lint | El wiki respondia una pregunta que ya estaba contestada

Reenfoque del wiki entero. **El eje de juicio con el que nació —qué portar de `bolivarbioingenieria-app`, medido con la etiqueta `reusable:*`— dejó de servir cuando la migración terminó.** Los cuatro módulos están completos; quien llega hoy pregunta cómo funciona MalphasOS y qué falta por construir, y el índice le respondía con las categorías técnicas del sistema viejo.

**Un eje nuevo en el frontmatter, obligatorio: `describe:*`.** Dice de qué sistema habla cada nota, que es lo que los directorios no dicen —una nota de `dominio/` podía ser el hexágono original, el módulo de MalphasOS o el camino de uno al otro—. Aplicado a las 46 notas: **31 `describe:ambos`** (siguen una pieza del original hasta aquí, y son las que más se usan), **8 `describe:original`** (nada de eso está construido) y **7 `describe:malphasos`**.

**Qué se hizo con `reusable:*`, y por qué no se retiró.** Se **congela**: se conserva donde está, no se actualiza, no se usa para ordenar ni para decidir, y **no se pone en notas nuevas**. Retirarla habría borrado el registro fechado del juicio con el que se decidió portar cada pieza, que es justo lo que este wiki prohíbe hacer en silencio. Que sobreviva en tres notas sobre MalphasOS con el sentido corrido de «aplicable a otros módulos» **es la prueba de que se desgastó**, no una instrucción; se le quitó a la nota de sincronización de identidad, escrita hoy mismo, porque ahí significaba otra cosa.

**`index.md` reordenado por la pregunta con la que se llega**, no por categoría técnica: qué falta por construir · cómo funciona MalphasOS hoy · cómo se llegó hasta aquí · lo que todavía no existe · de dónde viene todo esto. **Ninguna nota se borró.** Comprobado que las 46 aparecen y que no queda ningún enlace roto salvo los intencionados.

**Nota nueva: [[hoja-de-ruta-producto]].** [[checklist-reutilizacion]] se queda como el registro **cerrado** de la migración; convertirlo en dos listas de tareas las habría desincronizado.

**Las cifras, verificadas y no copiadas**: 8 de 31 requisitos funcionales, 1 de 23 no funcionales, **cero frontend** —no existe el directorio—. Sin una sola línea: órdenes de trabajo (7), reportes (6), firma digital (2), inventario de existencias (2), alertas y calibración (2), módulo comercial (2) y dos de hojas de vida. Contrastado contra `Documentation/wiki/` y contra la sección 3.2 del `IEEE830.tex`, y lo citado comprobado en el código: 83 mappings REST, cinco migraciones, ni `@EnableScheduling` ni tabla de orden de trabajo, y el grupo de OpenAPI `reports` apuntando a un módulo que no existe.

**Lo que hace útil la hoja de ruta es el orden, y de extraer el grafo salieron cuatro dependencias que nadie había señalado:**

1. **El grafo declarado en la ERS contiene un ciclo, y está dentro de órdenes de trabajo.** RF-05 depende de RF-07, RF-07 de RF-06 y RF-06 de RF-05 —y además de RF-09, de reportes, que a su vez depende de RF-05 y RF-07—. Leído al pie de la letra, ninguno de los cuatro puede empezar. Es un defecto del documento, no un bloqueo real, pero detiene a quien planifique leyendo solo la ERS.
2. **Exportar un reporte a PDF (RF-17) depende de la firma digital (RF-21)**, y la firma es **táctil** (RF-18). Es decir: **el requisito de PDF está bloqueado por el frontend**, tres saltos más allá, y nada en el documento lo dice junto.
3. **Alertas y calibración es el caso donde los dos grafos discrepan.** La ERS declara que RF-40 depende de RF-11, del reporte. El bloqueo real es que **no hay dónde guardar una fecha de calibración**: eso son las verificaciones técnicas y los datos metrológicos, la segunda tanda de `equipment`, y ningún requisito lo expresa. Falta además un mecanismo que ningún requisito nombra: **no hay tareas programadas en el backend**, comprobado.
4. **RF-14, la configuración de protocolos, se puede construir hoy**: depende solo de RF-22, que está implementado. Es la única pieza de reportes con el camino libre, y no se ve mirando la categoría porque el resto de reportes sí está bloqueado.

**Y una dependencia de proceso que no es de requisitos**: `feat/permission-model` incluye una prueba que **falla a propósito el día que aparezca el primer endpoint de órdenes de trabajo** —`ApiAuthority` ya declara las tres autoridades de `work-order` y el realm ya se las da al grupo `engineers`—. Construir órdenes de trabajo antes de mergear esa rama significa escribir los controladores sin ese vocabulario y volver después.

**El método, otra vez, fue comparar dos artefactos y no leer uno.** Las cuatro dependencias salieron de extraer el grafo completo del `.tex` y ponerlo al lado del esquema y de los 83 mappings. Ninguna se ve leyendo la categoría donde vive.

**Dos categorías no están bloqueadas técnicamente sino por el propio documento**: inventario de existencias depende de RF-35 y el módulo comercial de RF-46, y **ninguno de los dos códigos existe** en el apartado 3.2. Antes de construirlos hay que escribir el requisito que falta.

**Lo que la hoja de ruta no puede decidir queda escrito como tal**: cuándo entra el frontend. De él dependen los seis RNF-12 a RNF-17 enteros —accesibilidad, responsivo, táctil, usabilidad, componentes de entrada y mensajes legibles—, otros tres RNF, la firma digital y los manuales de usuario. Y la ERS presenta el trabajo móvil en campo como su razón de ser: el apartado 1.2 lo declara, el 2.1 exige que funcione desde el teléfono sin instalar nada nativo y el 3.1.2 lista la pantalla táctil entre las interfaces de hardware. **Técnicamente el frontend no está bloqueado por nada** y podría empezar hoy contra los cuatro módulos que ya publican API; la decisión es del usuario.

**[[sintesis-malphasos]] se cierra en vez de borrarse.** Era la tesis de qué portar y su pregunta está contestada. Se le añade el registro de **en qué acertó y en qué no**, verificado contra el código: `person` **no** se construyó en Generación 2 pese a que la nota decía «desde el día uno»; MapStruct resultó inservible para construir agregados; el despachador de RabbitMQ, el proveedor de datos de reportes y el starter de frontend **no se portaron**; y sobre el manejo de errores **se decidió lo contrario** de lo que recomendaba, a propósito. Lo que sí resultó ser el hallazgo útil es el de fondo: el original convivía con dos generaciones de patrón y había que elegir.

**Un hueco que este reenfoque destapó y que no se ha tapado**: **no existe ninguna nota que describa el esquema de MalphasOS.** [[esquema-bd-v4]] describe las 27 tablas del original, y las cinco migraciones `V1`–`V5` solo aparecen de refilón en las notas de migración. Queda como enlace sin destino en `index.md`, `[[esquema-malphasos]]`, que es la forma que este wiki tiene de decir «esto merece una nota».

**Y una corrección de higiene**: `migracion-client-hallazgos` tenía un enlace con sintaxis de alias, `[[nota|texto]]`, que esta wiki no usa y que por tanto no apuntaba a ninguna parte. Corregido. Tras el reenfoque **no queda ningún enlace roto** salvo los dos intencionados y las plantillas del propio `CONVENCIONES.md`.

Nota nueva: [[hoja-de-ruta-producto]]. Actualizadas `SecondBrain/CONVENCIONES.md` (propósito, los dos ejes de etiquetas, reglas duras), `index.md` (reescrito), [[sintesis-malphasos]], [[migracion-client-hallazgos]], el frontmatter de las 46 notas y el `CONVENCIONES.md` de la raíz.

## [2026-09-09] ingest | El traslado que no cruza de cliente, y una prueba que pasa en vacío

Registro de `feat/relocation-same-client` (`3c002b2`, **sin mergear**), leído del commit y contrastado contra el código, no del resumen de quien lo construyó.

**El agujero que cerró.** `ClientEquipmentService.relocate` solo comprobaba que el área de destino existiera y estuviera activa. Nada impedía mover una unidad al área de **otro cliente**, y este wiki ya tenía escrito que el traslado es *el hecho que más importa de una unidad, porque cambia quién responde por ella*. Un traslado que cruza de cliente deja el historial de mantenimiento colgando de quien nunca la tuvo, sin error y sin rastro.

**Lo que esta entrada NO puede afirmar, y es su punto.** **La regla está construida y sin verificar.** `EquipmentChainServiceTest.Unidad.trasladar` **pasa en vacío**: el doble de `ServiceAreaServicePort` no tiene estubado `findOwningClient`, Mockito devuelve `null` en las **dos** consultas de propiedad y `Objects.equals(null, null)` deja pasar la guarda. Comprobado leyendo la prueba y el servicio.

La batería da **496 ejecuciones y cero fallos** sobre esa rama — medido aquí con `./mvnw test` y `rm -rf target/surefire-reports` antes—, **exactamente lo mismo que `main` en `01c3277`**, medido igual el mismo día, **porque no se añadió ninguna prueba**. Ese verde confirma que no se rompió nada; **no confirma que la regla funcione**, y así queda escrito en la nota, en la deuda propia y en el `CONVENCIONES.md` de la raíz.

**Y una circunstancia de proceso que no debe leerse como olvido**: el ciclo es `desarrollador → tester → wikista` y esta tanda **se saltó el paso central por decisión explícita del usuario**.

**Las decisiones que se registraron con su porqué**, todas en [[decisiones-tecnicas-malphasos]] y desarrolladas en la nota nueva: `client` **publica la respuesta** con `ServiceAreaServicePort.findOwningClient(UUID)` en vez de que `equipment` camine área → sede → cliente dos veces y se ate a la estructura interna de otro contexto; es una **llamada síncrona porque un evento no contesta preguntas** —con eventos habría que permitir el traslado y deshacerlo después—; la regla **vive en el servicio** porque un `CHECK` tendría que cruzar tres tablas para comparar dos clientes que ninguna guarda junta; **en el alta no se comprueba nada**, porque es el área elegida la que define de qué cliente pasa a ser la unidad; y el rechazo sale **409 con `ERR_EQUIPMENT_010`** —los datos son válidos, choca el estado—, con precedente verificado en `PersonControllerAdvice`, que responde 409 a `KeycloakUserAlreadyExistsException`.

**Una decisión de diseño que empujó el reparto de agentes, y por eso queda escrita.** Se amplió el puerto existente en vez de publicar uno dedicado al estilo de `PersonCommunicationPort`. La razón de arquitectura es buena —`equipment` ya dependía de ese puerto **y** del agregado `ServiceArea`, así que un segundo contrato no estrechaba nada—, pero **hubo una segunda**: inyectar una dependencia nueva cambia el constructor del servicio y rompe la compilación de una prueba que el `desarrollador` **tiene prohibido tocar**. Aquí coincidió con la opción correcta; no hay garantía de que siempre coincida, y el día que no coincida hay que notarlo en vez de dejarse arrastrar.

**El método, que es lo más reutilizable de esta tanda.** **El propio `desarrollador` detectó la prueba degenerada y la reportó sin poder arreglarla**, porque el archivo es del `tester`. Este wiki ya registra que los defectos aparecen **al comparar** y no al leer; éste añade una vía nueva: **apareció porque una frontera impidió el arreglo cómodo**. La única salida fue escribirlo, y quedó en el cuerpo del commit con las palabras "la regla queda SIN VERIFICAR". Una separación de dominios que impide taparlo en silencio convierte un hallazgo privado en uno público — un beneficio del reparto que no se buscaba al diseñarlo.

**Cuatro defectos anotados y no arreglados** (deuda propia en [[deuda-tecnica-y-riesgos]]): `relocate` comprueba el área **antes** que la existencia de la unidad, de modo que una unidad inexistente hacia un área cerrada da **400 y no 404** —anterior a este cambio y **fijado por una prueba**, `trasladarAAreaCerrada`, que nunca estuba la lectura de la unidad—; un traslado al área que la unidad ya ocupa recorre **seis lecturas** y llega al `save` para no emitir nada, con el área de destino leída **dos veces** en la misma transacción; y `findByServiceArea` llama a `findById` descartando el resultado.

**El cuarto no lo reportó nadie: salió de leer el javadoc del puerto al lado del catálogo de errores del módulo.** `findOwningClient` declara que lanza `HeadquarterNotFoundException`, y `EquipmentControllerAdvice` **no la mapea** —ni `GlobalControllerAdvice`—, así que saldría como **500**; y la `ServiceAreaNotFoundException` que puede venir del **área actual** de la unidad se traduce a 404 `ERR_EQUIPMENT_009`, que el llamante leerá como "el área de destino no existe". Las dos son hoy poco alcanzables porque las columnas son `NOT NULL` con clave foránea, pero el contrato del puerto las declara por escrito. Es la misma familia que [[traduccion-de-fallos-de-adaptadores]], vista desde un puerto que cruza de módulo.

**Correcciones de afirmaciones que resultaron falsas al verificarlas.**

1. **Las dos ramas que el wiki daba por «sin mergear» están en `main`.** `feat/permission-model` entró por `e6dda32` y `fix/person-identity-sync` por `258cd81`, las dos el 2026-09-09, y se borraron tras el merge. Lo afirmaban `index.md` (dos entradas), el `CONVENCIONES.md` de la raíz (la tabla de ramas y la fila de `bootstrap`, que decía que `ApiAuthority` **no existe en `main`**), [[checklist-reutilizacion]], [[hoja-de-ruta-producto]] —donde eran el **bloque 0** del orden propuesto— y dos filas de [[deuda-tecnica-y-riesgos]]. Corregido en todas, **sin borrar lo anterior**: la tabla vieja del checklist queda tachada, porque su aviso era correcto.
2. **La remedición que estaba anotada como pendiente, hecha.** El wiki decía «el día que se mergeen habrá que remedir, no sumar». `main` en `01c3277` da **496** elementos `<testcase>` —494 por el atributo `tests=`, 380 por los `.txt`—, 41 clases, cero fallos. **No es 472 + 361**: sumar habría producido un número inventado. Anotado en [[stack-spring-boot-4-particularidades]].
3. **«Los equipos se mueven dentro de una sede» se quedaba corto**, y por eso el traslado tenía un agujero. Una unidad se mueve entre áreas de una sede **y entre sedes del mismo cliente**. Corregido en [[migracion-equipment-hallazgos]].
4. **«Cinco invariantes de este tipo en el proyecto» pasa a seis**, y la sexta rompe el molde: las cinco anteriores comprueban que algo esté **activo**; ésta compara dos clientes que ninguna tabla guarda juntos. La frase «todas viven en los servicios, **con sus pruebas**» deja de ser cierta para la nueva.

**Lo que se decidió omitir por no tener valor duradero**: el detalle línea a línea del diff —está en `git show 3c002b2`, cuyo cuerpo ya explica el porqué mejor que cualquier paráfrasis—, y el texto exacto del javadoc y de la descripción de OpenAPI, que envejecen con el código y se leen en el archivo.

Nota nueva: [[regla-traslado-mismo-cliente]]. Actualizadas [[decisiones-tecnicas-malphasos]], [[migracion-equipment-hallazgos]], [[dominio-cliente]], [[dominio-equipo-mantenimiento]], [[deuda-tecnica-y-riesgos]], [[checklist-reutilizacion]], [[hoja-de-ruta-producto]], [[stack-spring-boot-4-particularidades]], `index.md`, `SecondBrain/CONVENCIONES.md` y el `CONVENCIONES.md` de la raíz.

## [2026-09-12] lint | Lo que el wiki escribió el 09 dejó de ser cierto el 10: la regla del traslado ya está verificada

**Qué lo motivó.** La entrada anterior registró la regla del traslado como **construida y sin verificar**, y lo era. El **2026-09-10** el `tester` pasó por `feat/relocation-same-client` y añadió `43de295`, encima de `3c002b2`. Esta pasada solo corrige el wiki; no hay código nuevo aquí.

**Verificado antes de escribir**, no copiado del resumen del `tester`: se leyó `git show 43de295` entero y se contaron los `@Test` añadidos archivo a archivo —4 en `ServiceAreaServiceTest`, 7 en `EquipmentChainServiceTest`, 1 en `EquipmentRestAdapterTest`, 1 en el nuevo `ClientEquipmentRelocationPersistenceTest`: **13**—, y se corrió la batería aquí con `./mvnw test` y `rm -rf target/surefire-reports` antes: **509** elementos `<testcase>`, **507** por el atributo `tests=`, **386** por los `.txt`, **42** clases, cero fallos, cero errores, cero omitidas. 496 + 13 cuadra, y aquí sumar **sí** es legítimo porque es la misma rama con pruebas encima, no dos ramas que no descienden una de otra.

**Tres afirmaciones del wiki quedaron falsas y se corrigieron sin borrarlas.**

1. **«La regla está construida y sin verificar».** Lo estuvo un día. La prueba degenerada está reparada —`trasladar` estuba ahora `findOwningClient` para el área actual y para la de destino— y con ella entran los dos casos frágiles que dan valor a la tanda: trasladar a **otra sede del mismo cliente** se permite —quien compare sedes en vez de clientes pasa todo lo demás y solo falla ahí— y un área **inactiva que además es de otro cliente** responde **400 por cerrada y no 409 por cliente**, porque el área se comprueba antes. Corregido en [[regla-traslado-mismo-cliente]] —la sección vieja se conserva entera bajo un aviso, porque es el registro de lo que costó saltarse el paso central del ciclo—, [[dominio-equipo-mantenimiento]], [[migracion-equipment-hallazgos]], [[decisiones-tecnicas-malphasos]], `index.md` y el `CONVENCIONES.md` de la raíz.
2. **«La prueba que pasa en vacío» figuraba como deuda propia pendiente.** Marcada **resuelta el 2026-09-10** en [[deuda-tecnica-y-riesgos]], con la fila conservada y tachada.
3. **«`feat/relocation-same-client` (`3c002b2`), también 496, porque no añadió ninguna prueba».** La rama está en `43de295` y en **509**. Corregido en [[checklist-reutilizacion]], [[stack-spring-boot-4-particularidades]] —donde la tabla de conteos gana una columna— y el `CONVENCIONES.md` de la raíz.

**El matiz del 500 que esta sesión no tenía, y cambia cómo se lee el defecto.** El wiki registró que `findOwningClient` declara `HeadquarterNotFoundException`, que ningún advice mapea, y que por tanto saldría **500**. Sigue siendo cierto —comprobado hoy: `EquipmentControllerAdvice` tiene diez `@ExceptionHandler` y ninguno es ése, y `GlobalControllerAdvice` solo cubre tres familias—, pero **hoy es inalcanzable por el API**: `area_servicio.k_id_sede` es `NOT NULL` con `FOREIGN KEY ... REFERENCES sede` y **ninguna sede se borra de verdad** —borrado lógico universal; los puertos de `client` ni siquiera declaran `delete`—, así que un área apunta siempre a una sede existente por construcción. Es un hueco del contrato de error, **no un fallo explotable**. El `tester` lo confirmó y **decidió no escribir la prueba REST a propósito**, porque habría fijado ese 500 como el comportamiento esperado; lo que sí dejó es una prueba de que el puerto lanza lo que promete. Anotado como **precisión**, no como corrección: la afirmación no era falsa, era menos precisa de lo que debía.

**El hallazgo de método, que es lo que hay que llevarse de esta pasada.**

**Reparar la prueba ciega no destapó ningún defecto: la guarda funcionaba.** Es información útil justamente por ser el resultado aburrido. Sirve para dos cosas opuestas: **calibrar la alarma** —en este proyecto ya hay un caso documentado de prueba que pasaba en vacío sin nada detrás, así que no hay que darlo por bug confirmado— y **no ablandar la exigencia de repararla**, porque el daño no era el bug escondido sino que la batería podía quedarse verde para siempre sin ejercer la regla ni una vez.

**Y lo que lo permitió, que sigue vivo**: **`MockitoExtension` en modo estricto no detecta esto.** `STRICT_STUBS` falla cuando **sobra** un estubado y calla cuando **falta**: la llamada sin estubar devuelve el valor por defecto del tipo, `null` para un `UUID`, y `Objects.equals(null, null)` es cierto. La herramienta que se supone que aprieta las pruebas es ciega a esta forma exacta de degeneración. Entra como **fila nueva de deuda propia** en [[deuda-tecnica-y-riesgos]] —la deuda propia pasa de 22 a 23 contando las dos secciones— porque no tiene arreglo automático: la única defensa es `verify(...)` sobre las llamadas que importan, y hay que acordarse de escribirlo.

**Un efecto lateral que conviene saber antes de abrir la corrección.** El defecto del **400 en vez de 404** —`relocate` mira el área antes que la existencia de la unidad— pasó a estar fijado por **dos** pruebas en vez de una, y la nueva, `trasladarUnidadInexistenteConAreaCerrada`, describe ese orden como intencionado en su nombre y en su javadoc. Corregirlo ya no rompe una prueba de refilón: contradice una que lo afirma. El arreglo se encarece; a cambio, el comportamiento dejó de ser accidental. Anotado en la fila correspondiente.

**Se cierra también el circuito del hallazgo del 09.** El `desarrollador` vio la prueba degenerada y **no pudo arreglarla** porque el archivo es del `tester`; la escribió en el commit y el wiki la publicó. El `tester` la recogió al día siguiente. El coste del reparto —quien ve el hueco no lo tapa— se pagó en **un día**; a cambio quedó por escrito en tres sitios en vez de arreglado en silencio en uno.

**Lo que se decidió omitir.** El detalle de cada una de las 13 pruebas: está en `git show 43de295`, y el cuerpo del commit explica el porqué mejor que cualquier paráfrasis. Se registran solo las dos frágiles, porque **fijan una decisión de diseño que una implementación perezosa rompería sin que nada más fallara**, y eso no se deduce leyendo el código. Tampoco se registra que la prueba de persistencia usa Testcontainers ni cómo arma sus datos: es la convención del proyecto y ya está escrita.

**Sigue sin mergearse a `main`.** La rama de código es `feat/relocation-same-client` (`43de295`); esta pasada de wiki va en `docs/wiki-traslado-mismo-cliente`.

## [2026-09-12] ingest | Órdenes de trabajo, tanda 1 de 4: el esquema, y lo que el original nunca tuvo

**Qué se documenta.** La rama `feat/work-order-schema`, **sin mergear**: `378cab2` (la migración `V6__work_order.sql`, 132 líneas) y `24e7640` (`WorkOrderSchemaTest`, 571 líneas). Es la **primera de cuatro tandas** del quinto módulo —esquema, dominio, aplicación y persistencia, REST—, el mismo orden que llevaron los otros cuatro. El ciclo se recorrió entero esta vez: `desarrollador → tester → wikista`, con la batería en verde y **cero defectos encontrados** por el `tester`.

**Verificado antes de escribir, no copiado de los resúmenes.** Se leyeron los cuerpos de los dos commits, la migración entera y el archivo de pruebas; se contaron los métodos (**19 `@Test` + 4 `@ParameterizedTest` = 23 métodos, 32 ejecuciones**, que es lo que dice el XML de Surefire de esa clase); y se corrió la batería aquí con `./mvnw test` y `rm -rf target/surefire-reports` antes: **541** elementos `<testcase>`, **539** por el atributo `tests=`, **418** por los `.txt`, **43** clases, cero fallos, cero errores, cero omitidas. 509 + 32 = 541, y sumar es legítimo porque es la misma línea con pruebas encima.

**Lo que se registró, y por qué cada cosa merecía quedar.**

- **Nota nueva [[dominio-orden-trabajo]]**: el módulo entero. Las decisiones con su porqué —cliente y sede redundantes para proteger el histórico; la clave foránea **compuesta** contra `sede` que hace que el motor, y no la convención, rechace una sede de otro cliente; el área congelada en la tabla puente; las áreas del formulario que no se guardan; `date` en vez de `timestamp`; el ingeniero anulable—, las tres enumeraciones **con su procedencia**, las **siete reglas** que el esquema deja al servicio y la trampa que espera a la tanda REST.
- **Nota nueva [[congelar-una-referencia-historica]]**: el caso de la clave foránea compuesta que **no** hay que añadir al puente. Tiene nota propia y no un párrafo porque es la clase de «mejora» que alguien añade de buena fe: parece la restricción correcta, y PostgreSQL la comprobaría también al **actualizar** la fila referenciada, de modo que una orden vieja bloquearía un traslado legítimo. La forma general —si una columna guarda *dónde estaba* algo, no es una referencia al estado actual— aplica a cualquier dato histórico.

**El hallazgo de método, que es lo más reutilizable de la tanda.** Los valores de las enumeraciones se le **preguntaron al usuario tres veces** antes de que apareciera que las periodicidades y los estados estaban escritos en un `CHECK` del esquema heredado. Nadie lo abrió porque el original **no sirve de plantilla para este módulo**: su `orden_trabajo` no tiene cliente, ni sede, ni tipo de servicio, ni vínculo con los equipos. La regla: **un esquema puede ser inútil como diseño y seguir siendo la única fuente escrita del vocabulario**; antes de pedir una decisión de diccionario, agotar el original. Encaja con lo que [[reglas-de-negocio-en-el-esquema]] ya decía de los `CHECK`, con un uso que esa nota no contemplaba.

**Una afirmación del wiki resultó falsa y se corrigió sin borrarla.** [[esquema-bd-v4]] decía que `reporte_servicio` tenía «FK a orden_trabajo + equipo_cliente». **No existe ninguna**: esa tabla solo tiene declarada su `PRIMARY KEY`, y sus dos columnas de referencia son **`varchar(10)` contra llaves primarias `uuid`**, así que la restricción no podría declararse aunque alguien la escribiera. `grep "REFERENCES orden_trabajo"` sobre `A_Sigma_DB_V4.sql` no devuelve nada. **El error de origen es identificable y vale más que el dato**: la afirmación salió de leer los **comentarios de columna** del SQL, que sí dicen «es la llave foránea que referencia a…», en vez de las restricciones. Corregido en [[esquema-bd-v4]] con la línea vieja conservada bajo un aviso, y con fila propia en [[deuda-tecnica-y-riesgos]].

**Dos afirmaciones más quedaron desfasadas por el simple paso del tiempo y se corrigieron igual.** [[hoja-de-ruta-producto]] decía que «tipo de servicio y periodicidad no tienen columna en ningún sitio» —cierto hasta el 2026-09-12— y que ese vocabulario era **nuevo del dominio**, cuando dos de las tres enumeraciones estaban en el esquema heredado. Y `index.md` hablaba de **cinco** migraciones `V1`–`V5`: son **seis**.

**Deuda registrada.** Cinco filas nuevas de deuda **heredada** —de 63 a **68**—, todas de la misma tabla y todas verificadas sobre el archivo: la tabla sin cliente, sede, tipo ni equipos; ninguna restricción que la referencie más la FK imposible de `reporte_servicio`; `f_fecha_mantenimiento` como `timestamp` documentada como fecha de creación; el `CHK_periodicidad` traducido a medias —`MONTHLY, QUARTERLY, BIANNUAL, ANUAL`, tres en inglés y uno en español, con `BIANNUAL` significando a la vez «dos veces al año» y «cada dos años»—; y el comentario de `t_estado_ejecucion`, que documenta los valores de `v3` mientras el `CHECK` de `v4` admite otros. Y una fila nueva de deuda **propia** —de 23 a **24**—: las siete reglas que el esquema admite y nadie defiende todavía, anotadas para que una migración en verde con 32 pruebas no se lea como un esquema que las cubre.

**La trampa que hay que saber antes de la tanda REST.** `RestAuthorizationCoverageTest.lasAutoridadesDeWorkOrderSiguenSinModulo` **se pondrá roja a propósito** con el primer controlador del módulo, y hay que retirarla en ese mismo commit junto con el `filter(a -> !a.startsWith("work-order."))` de `ningunaAutoridadSobra`. Es el patrón de omisión consciente funcionando, y sin este aviso parecerá una regresión. **Corrección de un informe previo, dejada por escrito**: el `tester` afirmó que esa prueba «no vive en esta rama». Es falso —entró en `main` con `e6dda32` el 2026-09-09— y se comprobó con `git show main:…/RestAuthorizationCoverageTest.java`. No afectó a su trabajo.

**Lo que se decidió omitir.** El listado columna a columna de `V6` y el detalle de las 23 pruebas: están en `git show 378cab2` y `git show 24e7640`, cuyos cuerpos explican el porqué mejor que cualquier paráfrasis, y el SQL lleva los comentarios encima. Tampoco se registran los cuatro índices ni los `COMMENT ON`: son convención del proyecto y ya está escrita. Sí se registró, en cambio, que los valores inválidos de las pruebas son **cortos a propósito** —las tres columnas están dimensionadas justas y uno más largo fallaría por longitud y no por el `CHECK`—, porque es una prueba que pasaría por el motivo equivocado y eso no se deduce leyendo el archivo.

**No se mergea nada.** El código sigue en `feat/work-order-schema` (`24e7640`); esta pasada de wiki va en `docs/wiki-work-order-schema`.

**Una corrección más, encontrada al final de esta misma pasada y no por leer el wiki.** Al comprobar de qué desciende `feat/work-order-schema` —`git merge-base --is-ancestor 43de295 24e7640`— apareció que **`feat/relocation-same-client` ya está en `main`**, mergeada por `1ef55cf`, y su pasada de wiki por `55e0a5d`. Todo lo que el wiki escribió esta misma mañana la daba por **rama pendiente**. Quedaron falsas cuatro afirmaciones y se corrigieron sin borrarlas: `main` no está en `01c3277` sino en **`55e0a5d`**; su batería no es 496 sino **509**; la fila de `equipment` del `CONVENCIONES.md` de la raíz situaba el traslado «en rama sin mergear»; y la tabla de conteos de [[stack-spring-boot-4-particularidades]] etiquetaba como «`main`» una columna que ya no lo describe. **Las 509 de `main` no se remidieron**, y se dice así en vez de afirmar una medición que no se hizo: `git diff 43de295 main -- malphasos/` sale vacío, de modo que el código es el mismo que se midió horas antes. Tocadas [[regla-traslado-mismo-cliente]], [[checklist-reutilizacion]], [[stack-spring-boot-4-particularidades]], [[hoja-de-ruta-producto]] y el `CONVENCIONES.md` de la raíz.

**La lección de método, que es la parte reutilizable**: **el estado de las ramas caduca más rápido que ninguna otra cosa que este wiki escribe**, y no hay ninguna nota que avise cuando caduca. Lo encontró un `git merge-base` hecho para otra cosa. Conviene que toda pasada de wiki empiece comprobando `git branch --contains` de las ramas que el wiki declara pendientes, en vez de fiarse de lo que dijo la pasada anterior — aunque fuera del mismo día.

## [2026-09-13] ingest | Órdenes de trabajo, tandas 2 a 4: el módulo cerrado, y la regla que faltaba

**El wiki se había quedado atrás tres tandas.** La pasada anterior registró el esquema y dio el módulo por «existe el esquema y nada más». El dominio se mergeó a `main` (`97ef74f`) **sin pasada de wiki**, y la aplicación y el REST se escribieron después. Esta entrada cubre las tres.

**Lo construido**: el agregado `WorkOrder` de Generación 2 con siete eventos; `WorkOrderService` con las reglas que exigen preguntar a otros tres módulos; la persistencia con conciliación del alcance; y nueve operaciones REST con catálogo de errores propio y grupo de OpenAPI. Reescrita [[dominio-orden-trabajo]] de arriba abajo.

**El hallazgo de la pasada, y no salió de leer código.** La tanda 1 había dejado listadas **siete reglas** que el esquema no podía defender. Al construir la tabla de estado de esas siete —columna por columna, regla contra código— apareció que **una no está construida**: `requireEquipmentBelongsTo` comprueba que el equipo sea del **cliente** de la orden, y nunca que su área sea de la **sede** de la orden. Una orden del cliente A en la sede Norte admite un equipo del cliente A que está en la sede Sur. Es **la misma mentira histórica que el módulo se diseñó para impedir**, un nivel más abajo, y ahora sí es explotable porque ya hay API que crea órdenes. El arreglo es barato: el `ServiceArea` con su `idSede` **ya está cargado en esa misma línea**.

**La lección de método.** La lista de siete se escribió sin columna de estado, y **una lista de reglas sin columna de estado es una lista que nadie contrasta**: se lee como inventario, no como pendiente. La tabla que ahora tiene la nota existe para eso. Es exactamente la disciplina que `CONVENCIONES.md` ya enunciaba —«los defectos aparecen al comparar»— aplicada al propio wiki en vez de a dos módulos.

**Segundo hallazgo, por `grep`.** **Nada prueba la persistencia de este módulo**: ni una mención de `WorkOrderPersistenceAdapter`, `WorkOrderPersistenceMapper` ni `WorkOrderRepository` en `src/test`. Queda sin ejercer la pieza con más lógica fuera del dominio —la conciliación que desactiva filas en vez de borrarlas y reactiva con el área nueva— y el `@Query` que filtra por `estadoActivo`. `client`, `location` y `person` sí tienen su `…PersistenceAdapterTest`; `equipment` tampoco. **La ausencia se repite en los dos módulos más recientes**, que es lo que la convierte en patrón y no en olvido.

**La centinela hizo su trabajo de punta a punta.** `lasAutoridadesDeWorkOrderSiguenSinModulo` se puso roja con el primer controlador, tal como estaba anunciado en `CONVENCIONES.md`, en [[modelo-de-permisos]] y en [[dominio-orden-trabajo]]; se retiró en ese mismo commit junto con el `filter` que eximía a `work-order` en `ningunaAutoridadSobra`. La sustituyen dos pruebas, y la segunda —**`assign` es la única operación que exige `work-order.assign`**— es la que impide que la separación entre repartir trabajo y alterarlo desaparezca en silencio. Segundo caso del patrón de omisión consciente cerrándose limpiamente, tras el de `equipo_cliente`.

**Qué se verificó por mutación, porque el verde no basta.** Se rompió el patrón del grupo de OpenAPI (`/work-orders/**` → `/workorders/**`) y `recursoDocumentado` falló; se aflojó la guarda de filtros excluyentes (`> 1` → `> 99`) y `filtrosExcluyentes` falló. Producción restaurada en los dos casos. Importa sobre todo en el primero: **un grupo que no casa con ninguna ruta no da ninguna señal**, y una prueba mal escrita contra un fallo silencioso deja el proyecto donde estaba pero creyendo lo contrario. Ampliado [[openapi-swagger]] con el caso y con el detalle de que `/work-orders/**` casa también con `/work-orders` a secas.

**El marcador de requisitos sube de 8 a 11, no a 15.** El módulo está terminado y aun así **cuatro de sus siete RF siguen abiertos**, porque describen un formulario y no hay frontend: RF-03, RF-04, RF-06 y RF-07 son pasos de interfaz. El criterio aplicado queda escrito en [[hoja-de-ruta-producto]] para que se pueda discutir: cuenta como implementado lo que el backend satisface por completo; dar por hecho lo demás inflaría la cifra y haría desaparecer de la cuenta el trabajo de frontend sin haberlo hecho.

**Confirmado de paso**: el ciclo del grafo declarado de la ERS —RF-05 → RF-07 → RF-06 → RF-05— **no bloqueó nada**. El módulo se construyó ignorándolo, y las tres piezas salieron juntas como partes del mismo agregado, tal como [[hoja-de-ruta-producto]] predijo. Es la prueba de cuál de los dos grafos manda.

**Conteos, todos medidos borrando `target/surefire-reports` antes.** `main` (`97ef74f`) da **580** elementos `<testcase>` y 44 clases; `ceadba1` da **612** y 46. Los puntos intermedios se marcan como **derivados** en [[dominio-orden-trabajo]] y no como medidos: 580 + 17 + 14 + 1 = 612 cuadra con lo medido, y ese +1 es el centinela sustituido por dos pruebas. Cero fallos en ambos.

**Una cifra mal dicha, anotada en vez de reescrita.** El cuerpo del commit `ceadba1` dice «ocho operaciones»; **son nueve**, contadas sobre las anotaciones de mapeo. El error es del mensaje, no del código, y queda en [[dominio-orden-trabajo]] porque un cuerpo de commit no se corrige sin reescribir la historia.

**Deuda.** Una fila propia nueva —la persistencia sin pruebas—, de **24** a **25**. La fila de las siete reglas pendientes se reescribe: ya no son siete pendientes sino **una**, con severidad media y explotable. Y la fila de las autoridades de `work-order` sin módulo detrás **se cierra**.

**Dos hallazgos más, aparecidos en la revisión de esta misma pasada y no al escribirla.** Al remedir para poder citar las tres fuentes de conteo: (1) los `.txt` dan **418 tanto en `24e7640` como en `main`** —ni un punto de diferencia— pese a las **39** pruebas que añade `WorkOrderTest`, porque esa clase tiene 13 clases `@Nested` y **ninguna prueba suelta**; es el caso extremo de algo que esta nota ya decía, y el mejor argumento para no volver a citar esa fuente. (2) El desajuste `<testcase>` – atributo `tests=` **pasa de 2 a 3 por primera vez**: hay un segundo caso además de `CatalogAggregatesTest`, y es `WorkOrderServiceTest`, donde **`ordenInexistente` aparece en dos clases `@Nested`**. El desajuste no es una rareza de una clase: **crece sin avisar** según se escriben pruebas. Ampliado [[stack-spring-boot-4-particularidades]] con una tabla de dos columnas más.

**Tres notas más llevaban afirmaciones ya falsas y se corrigieron dejando constancia**, encontradas al revisar y no al escribir: [[regla-traslado-mismo-cliente]] seguía diciendo «seis construidas y siete previstas» y situando `main` en `55e0a5d`; [[checklist-reutilizacion]] daba `feat/work-order-schema` como la rama de código fuera —**tercera corrección a esa misma línea en dos días**—. Esa reincidencia es el dato: el estado de las ramas caduca más rápido que nada de lo que este wiki escribe.

**Y una predicción del wiki se cumplió literalmente.** [[regla-traslado-mismo-cliente]] había escrito que una de las siete reglas «es hermana de ésta y probablemente reutilice el mismo `findOwningClient`». Lo reutiliza exactamente, en `requireEquipmentBelongsTo`. Es la mejor justificación que ha dado el proyecto de haber publicado ese contrato como **puerto síncrono** y no como evento: la segunda pregunta llegó cuatro días después y no hubo que tocar `client` para contestarla.

**Tocadas**: [[dominio-orden-trabajo]] (reescrita), [[deuda-tecnica-y-riesgos]], [[modelo-de-permisos]], [[hoja-de-ruta-producto]], [[openapi-swagger]], [[decisiones-tecnicas-malphasos]], [[stack-spring-boot-4-particularidades]], [[regla-traslado-mismo-cliente]], [[checklist-reutilizacion]], `index.md` y el `CONVENCIONES.md` de la raíz.

**Comprobado al empezar, siguiendo la lección de la pasada anterior**: `git branch --contains` y `git log main..HEAD` antes de escribir nada sobre ramas. Sirvió — el `CONVENCIONES.md` de la raíz situaba `main` en `55e0a5d` con una sola rama fuera, y **estaba en `97ef74f`** con el dominio ya dentro.

## [2026-09-13] ingest | La regla que faltaba, cerrada el mismo día que se encontró

**Cierre de lo que abrió la entrada anterior.** La regla 1 de las siete —que el área del equipo sea de la sede de la orden— estaba sin construir, y se cerró con `0cf56c5` en `fix/work-order-headquarter-scope`. Van **siete de siete**, y trece de trece contando todo el proyecto.

**El arreglo fue tan barato como se había previsto**: el `ServiceArea` ya se cargaba en esa misma línea para comprobar que el área estuviera abierta, así que la sede venía en la mano y la comprobación **no cuesta ninguna consulta más**. `requireEquipmentBelongsTo` pasa a `requireEquipmentInScopeOf` y recibe la orden entera, porque ahora mira dos de sus campos.

**Lo que no estaba previsto, y es lo que vale de esta tanda: la guarda nueva subsumía a la vieja.** Un equipo de otro cliente está **necesariamente** en otra sede —si el área fuera de la sede de la orden, su cliente sería el de la sede, y la clave foránea compuesta garantiza que ése es el de la orden—, así que las dos negativas son ciertas a la vez y **una de las dos comprobaciones iba a quedar muerta**.

La salida no fue borrar ninguna sino **ordenarlas**: el dueño se comprueba delante, porque «es del cliente X y la orden es del cliente Y» es más informativo que «está en la sede X», y con ese orden las dos siguen alcanzables y cada una contesta su caso. Lo fija `elClienteSeCompruebaAntesQueLaSede` con un `withMessageNotContaining`.

**La regla general que deja**: cuando una guarda nueva subsume a una vieja, la pregunta no es cuál borrar sino **en qué orden dejarlas**. Borrar la subsumida pierde el mensaje bueno; ponerla delante la mata en silencio. Registrada en [[decisiones-tecnicas-malphasos]].

**Verificado por mutación, dos veces.** Anular la comprobación de sede deja **una sola** prueba en rojo, `equipoDeOtraSedeDelMismoCliente`. Intercambiar las dos guardas pone en rojo `elClienteSeCompruebaAntesQueLaSede` y además hace que Mockito estricto marque `findOwningClient` como estubado que sobra — dos señales independientes del mismo cambio. Producción restaurada en ambos casos.

**Y una prueba que fija un estado imposible**, encontrada de paso: `equipoDeOtroCliente` monta un área **en la sede de la orden** pero **de otro cliente**, que no puede existir. Sigue en verde porque la guarda de cliente salta primero, pero lo que pincha no es alcanzable por el API. No se tocó; queda anotado en [[dominio-orden-trabajo]].

**Conteo**: **614** elementos `<testcase>`, 46 clases, cero fallos, medido borrando `target/surefire-reports` antes. Las otras dos fuentes **no se midieron** en este punto y se dejan con guiones en [[stack-spring-boot-4-particularidades]] en vez de deducirlas: restar de memoria es cómo se inventan cifras.

**Deuda: el total se queda en 25 filas y las abiertas bajan de 18 a 17.** La fila de la regla se tacha el mismo día que se abrió, pero no desaparece: el porqué de un defecto sigue valiendo después de arreglarlo, y por eso esa lista cuenta **lo registrado y no lo pendiente** — algo que este log había dado por equivalente. La que queda viva de esta tanda es **la persistencia de `work-order` sin pruebas**, ahora lo único del módulo sin cubrir.

**Tocadas**: [[dominio-orden-trabajo]], [[deuda-tecnica-y-riesgos]], [[regla-traslado-mismo-cliente]], [[decisiones-tecnicas-malphasos]], [[stack-spring-boot-4-particularidades]] y el `CONVENCIONES.md` de la raíz.


## [2026-09-13] lint | Los tres merges, y la vez que no deducir salió a cuenta con número

**El quinto módulo entra en `main`.** Tres merges `--no-ff` en orden —`e69437d` las tandas 3 y 4, `1adc2fc` la regla que faltaba, `b9563a9` las dos pasadas de wiki— y las cuatro ramas borradas, incluida `feat/work-order-application`, que llevaba colgada apuntando a un ancestro. **No queda ninguna rama de código fuera de `main`**, por primera vez desde el 2026-09-09.

`main` (`b9563a9`) mide **614** elementos `<testcase>`, 46 clases, cero fallos, cero errores, cero omitidas. `git fsck --strict` limpio, sin stashes y sin worktrees.

**Y una comprobación que esta vez tiene número.** La pasada anterior dejó dos casillas de la tabla de conteos **con guiones**, diciendo que afirmar «**611 y 435**» sin haberlos medido sería inventarlos. Medidos tras el merge: **611 y 433**. **Uno acertado y el otro no.**

El fallo habría sido en los `.txt`, y por la razón que [[stack-spring-boot-4-particularidades]] lleva repitiendo: las dos pruebas nuevas viven dentro de una clase `@Nested` ya existente, así que esa fuente **no las cuenta y se queda clavada en 433**. Quien dedujera «+2 en todo» se equivocaría justo en la fuente cuyo comportamiento raro está documentado en la misma nota, tres párrafos más arriba.

**Es la mejor defensa que ha tenido la regla de no deducir**: no falla por principio, falla **una de cada dos veces**, y la que falla es la que uno cree tener entendida. Registrado con la cifra en [[stack-spring-boot-4-particularidades]].

**Cuarta corrección en dos días a la línea de «qué rama queda fuera»**, en [[checklist-reutilizacion]] y en el `CONVENCIONES.md` de la raíz. A estas alturas la reincidencia ya no es un dato sino una regla: **toda pasada de wiki empieza por `git log main..HEAD`**, nunca por lo que dijo la anterior.

**Tocadas**: [[stack-spring-boot-4-particularidades]], [[dominio-orden-trabajo]], [[checklist-reutilizacion]] y el `CONVENCIONES.md` de la raíz.

## [2026-09-13] lint | El hash de una rama no se escribe; el de un commit sí

**Convención nueva, nacida de un error propio cometido horas antes.** El `CONVENCIONES.md` de la raíz fijó el hash de `main` cuatro veces en dos días y las cuatro caducó. La cuarta es la que enseña algo: **caducó por su propio merge** — la pasada de wiki que anotaba «`main` está en `b9563a9`» dejaba `main` en otro commit al mergearse. Es regresión infinita, y ninguna cantidad de `git log main..HEAD` la arregla, porque la regla anterior —comprobar antes de escribir— no cubre el caso en que **escribir es lo que invalida el dato**.

La distinción que queda, y que no es «no escribir hashes»:

| Un hash que nombra… | ¿Se escribe? |
|---|---|
| un commit concreto: una medición, un merge, un arreglo | **Sí.** Es inmutable y verificable |
| el valor de hoy de un puntero que se mueve (`main`) | **No.** Caduca sola, y a veces al escribirla |

Por eso «614 medidos sobre `b9563a9`» y «mergeada por `1ef55cf`» **se quedan**, y las tablas de conteo pasan a nombrar **commits en vez de ramas**: una medición pertenece al commit donde se contó y ahí se queda, mientras que `main` apunta cada día a otro sitio.

**El log no se toca.** Sus entradas están fechadas y eran ciertas al escribirse; reescribirlas para que sigan siendo ciertas hoy sería justo lo contrario de lo que un registro cronológico hace. La regla vale para las notas que describen el presente, no para las que fechan el pasado.

**Tocadas**: `CONVENCIONES.md` de la raíz (con la tabla de la distinción), `SecondBrain/CONVENCIONES.md` (regla dura nueva), [[dominio-orden-trabajo]] y [[stack-spring-boot-4-particularidades]].


## [2026-09-13] ingest | La persistencia probada, y el defecto que la prueba destapó antes de pasar

**Cierra el último pendiente del quinto módulo.** `WorkOrderPersistenceAdapterTest`, **10 pruebas** contra un PostgreSQL real vía Testcontainers. Hasta hoy `grep` sobre `src/test` no devolvía ni una mención del adaptador, el mapper ni el repositorio de `work-order`.

**La primera ejecución no falló por una aserción: falló con `LazyInitializationException`.** `WorkOrderPersistenceAdapter` **no llevaba `@Transactional`** y el mapper recorre el alcance, que es una colección perezosa con `open-in-view` desactivado.

**Por qué sobrevivió a cuatro tandas**: `WorkOrderService` siempre abre transacción, así que desde el API no se veía. El adaptador era inservible por su cuenta **y nadie lo llamaba por su cuenta, precisamente porque no había pruebas**. El defecto y su invisibilidad tenían la misma causa. De los **tres** adaptadores con colecciones propias —`client`, `person`, `work-order`— era el único sin la anotación, y el de `client` hasta lo explica en su javadoc.

**Se arregló en producción, no se rodeó en la prueba.** Envolver el test en una transacción lo habría puesto en verde describiendo el defecto en vez de detectarlo, que es exactamente lo que `CONVENCIONES.md` prohíbe. La regla entró como convención de persistencia: **un adaptador que mapea una colección perezosa lleva `@Transactional`**; sin él depende de que el llamante abra una, y eso es una dependencia que el tipo no declara.

**Qué comprueban las diez**, y por qué no es el ida y vuelta: la **conciliación del alcance**. Retirar deja la fila **inactiva y no la borra**; readmitir **reactiva esa misma con el área nueva** y sigue habiendo una sola; `toDomain` no vuelve a cargar lo retirado; guardar dos veces no duplica; un traslado del equipo no reescribe el área congelada —comprobado ahora desde el lado de la orden, no solo desde el del esquema—; y `findByEquipment` ignora lo que salió. **Las comprobaciones van contra la tabla con SQL directo**: preguntarle al agregado lo contestaría el mapper, que es la pieza bajo prueba.

**Cuatro mutaciones, cuatro señales.** Quitar la lectura previa del adaptador, quitar el filtro `estadoActivo` del `@Query`, dejar de desactivar la fila que sale, y no actualizar el área del readmitido. Cada una la detecta la prueba que le toca, y dos de ellas **solo** esa prueba.

**Un tercer dato sobre el conteo, y ya es tendencia.** Los `.txt` dan **433 antes y después** de añadir diez pruebas, porque la clase nueva es enteramente `@Nested`. Sumando la tanda: de **83** pruebas añadidas desde `24e7640`, esa fuente recoge **15**. Deja de ser una rareza y pasa a ser **una fuente que miente por defecto** con el estilo de pruebas de este proyecto. Registrado con la tabla en [[stack-spring-boot-4-particularidades]].

**Deuda: 27 registradas, 17 abiertas.** Se cierran dos —la persistencia sin probar y el `@Transactional` ausente— y se abre una: **`equipment` tampoco prueba su persistencia**, la misma ausencia que se señaló en dos módulos y se cerró en uno.

**Tocadas**: [[dominio-orden-trabajo]], [[deuda-tecnica-y-riesgos]], [[stack-spring-boot-4-particularidades]] y el `CONVENCIONES.md` de la raíz.

## [2026-09-13] ingest | El frontend se decide, y una etiqueta `reusable:alta` resulta ser falsa

**El proyecto pasa del backend al frontend.** Hay documento oficial —`Documentation/FrontendDesign/`— y un manual de marca que llegó ya hecho. Esta pasada traduce lo decidido a algo con lo que se pueda escribir código: **dos notas nuevas**, [[arquitectura-frontend-malphasos]] y [[sistema-de-diseno-malphasos]].

**Angular**, y la razón no fue popularidad: **correspondencia estructural con el backend**. Un servicio inyectable es un puerto, un guard de ruta es un `@PreAuthorize`, una carpeta de feature es un módulo hexagonal. Las dos mitades se razonan con el mismo vocabulario. Alrededor: Tailwind con los tokens de la marca, spartan/ui sobre Angular CDK, TanStack Query aislado tras un servicio por módulo, y **cliente TypeScript generado desde OpenAPI** — si el backend renombra un campo, el frontend deja de compilar.

**Lo que cuesta, y es el hallazgo de la pasada.** [[integracion-keycloak-frontend]] llevaba desde el 2026-08-27 marcada `reusable:alta`, con la frase «portable sin cambios estructurales, sólo actualizando `realm`/`clientId`». **Elegir Angular la vuelve falsa**: esas cuatro piezas son React. Es la **primera vez que el proyecto desecha algo clasificado como reutilizable**.

La corrección no fue bajar la etiqueta y callar. Se separó **lo que se porta de lo que no**: el código no, pero sí el diseño —cuatro responsabilidades únicas, PKCE, refresco anticipado, cierre de sesión si el refresco falla—. `reusable:media`, y dicho por qué.

**La lección de método**: `reusable:*` **describe una relación entre dos sistemas, no una propiedad del código evaluado**. Cambia el sistema de destino y la etiqueta caduca sin que el archivo evaluado se haya tocado. Las 49 notas anteriores asumían implícitamente un destino que nadie había fijado.

**Corregidas por el mismo motivo** [[arquitectura-frontend]] —decía que el starter de Vite era «una base moderna y válida para arrancar MalphasOS»— y [[hoja-de-ruta-producto]], que daba por bueno que «el arranque no parte de cero». Las dos acertaban en lo que era responsabilidad de MalphasOS decidir; ninguna podía saber qué se decidiría.

**El sistema visual tiene autoridad nueva y no es este wiki.** El manual de marca manda: radio cero, espaciado en múltiplos de 8, retícula 12/24/48, una sola familia (Archivo), iconos Lucide, y el acento **nunca por encima del 10 %** de una composición. Su decisión más contraria al reflejo habitual: **los estados operativos se distinguen por peso tipográfico y regla, no por colores nuevos** — una orden vencida **no se pinta de rojo**.

**Y un número que hubo que medir.** El manual ya traía su regla de contraste —`#AE1800` para texto en acento— y funciona: 6,41:1. Pero describe la acción principal como «relleno acento», y con `#EC3013` de relleno la etiqueta da **3,76:1**: el control más repetido de una interfaz no alcanzaría el AA que el propio documento declara. Se resolvió **extendiendo la regla del manual** a ese caso, no corrigiéndola. Todas las cifras están medidas, no estimadas — la primera estimación que hice a ojo, «4,3:1», resultó ser 4,2 y encima miraba el par equivocado.

**Aplazado con su porqué**: instalación en el dispositivo y consulta sin conexión. No incumple nada —la ERS pide acceso desde el teléfono **sin instalar nada nativo**, y una web responsiva lo cumple literalmente—. La **escritura** sin conexión sí tiene bloqueo real: sin idempotencia ni bloqueo optimista en el backend, un reintento duplicaría órdenes.

**Tocadas**: [[arquitectura-frontend]], [[integracion-keycloak-frontend]], [[hoja-de-ruta-producto]], `index.md` y el `CONVENCIONES.md` de la raíz, que decía que el código vivía **exclusivamente** en `malphasos/`. **Nuevas**: [[arquitectura-frontend-malphasos]], [[sistema-de-diseno-malphasos]].

## [2026-09-13] ingest | La escalera de usuarios, y un rol que llevaba meses esperando titular

**Quién puede crear a quién.** El SuperUsuario da de alta administradores, representantes de cliente e ingenieros; el administrador solo representantes; el resto, a nadie. Y el SuperUsuario **se crea a mano en Keycloak**, nunca por el API. Crear, editar y retirar siguen la misma escalera.

**Lo mejor de esta tanda es que el código la había anticipado.** El javadoc de `ApiAuthority` decía que `super.admin.full` y `admin.full` se conservaban separados «porque el realm los distingue y un realm futuro podría dar al segundo capacidades que el primero no tenga». **Ese futuro era esto.** No hubo que inventar el mecanismo: estaba escrito, esperando. La expansión pasó de un escalón a dos y `super.admin.full` dejó de ser un rol sin consecuencia.

**Basta una autoridad nueva, no cuatro**, porque la escalera tiene dos peldaños. `super.person.write` cubre a la gente de la casa —ingenieros y administradores— y `person.write` a la del cliente —representantes y encargados—. **La línea tiene significado**, y es la misma que sostendrá el cupo cuando llegue.

**El prefijo `super.` no es decorativo**: marca lo que `admin.full` no concede. Tres invariantes lo sostienen, y el segundo es el que importa: **que los dos conjuntos no se toquen**. Añadir `super.person.write` a `RESOURCE_AUTHORITIES` parece lo correcto —es una autoridad más— y devolvería al administrador justo lo que se le acaba de quitar, sin que nada fallara. Ahora falla.

**No se llama `engineer.write`**, y merece quedar por qué: `engineer.read` y `engineer.assign` ya existen y hablan del *encargado* —lo que el código llama `Manager` y la ERS «profesional responsable»—. Ese nombre ya estaba tomado por otro concepto, y meter un cuarto sinónimo en esa confusión habría sido peor que un nombre largo.

**La primera excepción a «una autoridad literal y una sola».** Al crear, el tipo está en la ruta; al editar o retirar, está en la fila, y una anotación estática no lo puede saber. Esas operaciones delegan en `PersonWriteGuard`.

Tres decisiones que sostienen esa excepción sin que se convierta en un agujero:

1. **El bean vive en el módulo de personas, no en `bootstrap`.** Se comprobó que `bootstrap` no importa nada de ningún módulo de negocio —lleva cinco siéndolo— y ponerlo allí habría invertido esa dependencia.
2. **El servicio sigue sin saber quién llama.** Ninguna clase de `application` ni de `domain` toca `Authentication`.
3. **La excepción está acotada por una prueba.** Solo vale bajo `/v1/api/persons` y recibiendo un identificador. Sin ese límite sería la vía para esquivar cualquier autoridad literal.

**Dos puertas traseras cerradas.** Los correos y teléfonos delegan igual, porque cuelgan de la misma persona: sin eso se podían editar los contactos de alguien a quien no se puede editar. Y `POST /persons` —la única alta que no crea usuario— aceptaba cualquier tipo, incluido `SUPER_ADMIN`: no daba acceso, pero permitía escribir una fila que dice ser algo que no es. Ahora solo admite encargados.

**Dos hallazgos al escribir las pruebas.** La **validación del cuerpo corre antes que `@PreAuthorize`**, de modo que un cuerpo incompleto responde 400 y tapa el 403: la prueba del super usuario **pasaba sin ejercer nada**, porque el ayudante `autorizado()` acepta cualquier cosa por debajo de 500. Y `SecurityIntegrationTest` tenía un doble sin estubar que ahora devolvía `null` al guard, con un 500 que se habría leído como fallo de autorización. Misma familia que la prueba que pasaba comparando `null` con `null`.

**`MANAGER` no era un cabo suelto y `SUPER_ADMIN` sí lo era.** Se investigaron los dos antes de decidir: el primero tiene razón escrita —«un encargado puede existir como contacto de una sede sin acceder nunca a la aplicación»—, uso real y respaldo de esquema en tres capas. Del segundo, `RoleType` dice que el alta «quedó sin implementar en el original». Desde hoy esa ausencia es deliberada. Registrado en [[dominio-persona-identidad]].

**Y una discrepancia de la ERS, encontrada al agotar la fuente antes de nombrar nada.** El documento declara **tres roles** —SuperUsuario, Administrador, Ingeniero Técnico— y el representante de cliente no figura como rol en ninguna parte, pese a tener grupo en el realm y ser el centro de la escalera. Es trabajo de `Documentation/` y queda anotado como deuda.

**Conteo**: **636** elementos `<testcase>`, 47 clases, cero fallos. Ocho pruebas nuevas, verificadas por mutación: el ingeniero cambiado de peldaño, el alta devuelta a `person.write`, y el bean usado en otro módulo para esquivar una autoridad —esta última la caza la prueba que acota la excepción—.

**Tocadas**: [[modelo-de-permisos]], [[dominio-persona-identidad]], [[deuda-tecnica-y-riesgos]], `index.md` y el `CONVENCIONES.md` de la raíz.

## [2026-09-26] ingest | El frontend habla con el API: dos defectos que solo aparecen con un navegador delante

**El backend llevaba cinco módulos y la batería en verde sin que una sola petición hubiera salido de un navegador.** Al abrir el frontend por primera vez contra el API real aparecieron dos fallos seguidos, y **ninguno de los dos era detectable con lo que había**: `curl` no manda `Origin` y `MockMvc` no tiene inyector de Angular.

**1. Página en blanco, sin redirección y sin error.** `withAutoRefreshToken` exige `AutoRefreshTokenService` y `UserActivityService`, y **ninguno es `providedIn: 'root'`**. Sin declararlos en `providers`, el inyector falla antes de pintar nada. Está en el README de la librería: no leerlo costó el fallo entero.

**2. `Access-Control-Allow-Origin missing`, con un 401 que engañaba.** El 401 **no era del token: era del preflight.** Un `OPTIONS` no lleva cabecera de autorización, así que caía en `anyRequest().authenticated()` y se rechazaba antes de que nadie mirase ningún token. El navegador no informa de ese 401, informa de la cabecera que falta, y eso manda a buscar al sitio equivocado.

**La configuración de CORS va fuera de las dos cadenas de seguridad**, y es la decisión que más se va a agradecer: CORS es un asunto del navegador, no de si el API exige token. Dentro de `SecurityConfig` habría dejado el frontend roto justo con `app.security.enabled=false`, que es el modo en que se desarrolla sin Keycloak.

**Sin comodín y sin `allowCredentials`.** Los orígenes se declaran en `app.security.cors.allowed-origins`, y el `@Value` **no tiene valor por omisión**: desplegar sin declararlos tumba el arranque en vez de servir una política equivocada en silencio. Las cookies no se piden porque el token va en la cabecera — misma razón que CSRF apagado.

**La mutación dijo algo que no se esperaba.** Quitar `.cors(...)` de `SecurityConfig` **dejó las tres pruebas en verde**: `HttpSecurityConfiguration.applyCorsIfAvailable` lo aplica solo en cuanto existe el bean. La línea es redundante hoy y **se queda**, porque esa aplicación automática mira el tipo **concreto** del bean: si `CorsConfig` devolviera una lambda, dejaría de aplicarse y el preflight volvería al 401 sin que nada en la cadena cambiase. Las otras dos mutaciones fueron las que contaron: sin el bean y con `.cors(...)`, **200 sin cabeceras** —borra el 401, que era la única pista—; sin las dos cosas, **401**, el número exacto del navegador.

**Una prueba que sigue verde al quitar una línea no es mala si fija el resultado y no el mecanismo.** Lo malo habría sido no hacer la mutación y creer que fijaba el mecanismo.

**Y una trampa de configuración que habría tumbado la batería entera**: `src/test/resources/application.yaml` **no hereda** del de producción, lo sustituye. Sin la clave también allí, el `@Value` no resuelve y no arranca ni una prueba, tenga o no que ver con seguridad.

**Verificado contra el servidor en marcha**, que es donde ocurrió el fallo: preflight permitido **200** con las cuatro cabeceras y `Max-Age: 1800`; origen ajeno **403 sin cabeceras**; `GET` sin token **401 pero ya con la cabecera de origen**, de modo que el navegador puede leer el estado real.

**Deuda nueva anotada, y una es de seguridad**: el realm de desarrollo lleva **credenciales en claro versionadas** —la contraseña de `dev.admin` y los secretos de los clients—, dentro de `origin/main` desde el 2026-08-28. Empujar no expone nada nuevo; lo que hay que hacer es rotarlas y sacarlas a variables de entorno.

**Conteo**: **645** elementos `<testcase>`, 49 clases, cero fallos, medido borrando `target/surefire-reports` antes. Tres pruebas nuevas.

**Tocadas**: [[seguridad-keycloak-backend]], [[integracion-keycloak-frontend]], [[deuda-tecnica-y-riesgos]], `index.md` y el `CONVENCIONES.md` de la raíz.

## [2026-09-26] ingest | La sección de clientes, cerrada entera, y una autoridad inventada que nadie habría notado

**Se cerró lo que estaba a medias**, por decisión del usuario y antes de seguir con órdenes de trabajo: ficha del cliente, edición, retiro, correos y teléfonos, **sedes**, **áreas de servicio** y **encargados**. Nueve pantallas, cuatro puertas al API —una por agregado— y **154** pruebas de frontend, de 84 que había.

**No fue un desvío del plan sino su condición**: sin sedes ni áreas no hay dónde registrar un equipo, y una orden de trabajo **solo puede tocar equipos de áreas de su propia sede**. El formulario de órdenes —que es lo que cierra sus cuatro RF de pantalla— no tenía contra qué construirse.

**El hallazgo de la tanda: una autoridad que no existe no falla, desaparece.** Las rutas de las sedes se escribieron con `headquarter.read` y `headquarter.write` por simetría con el nombre del recurso. **Las sedes las protege `client.*`**: el guard mandaba a `/sin-permiso` y la pantalla quedaba inalcanzable para todo el mundo, incluido el administrador, sin un solo error en ninguna consola. Es exactamente el riesgo que [[arquitectura-frontend-malphasos]] tenía escrito —«dos listas escritas por separado se desincronizan»— ocurriendo en la primera ocasión que tuvo.

**Ahora lo caza una prueba**, y se escribió **antes** de corregir la ruta para verla fallar: lee `app.routes.ts`, extrae cada `requiereAutoridad('…')` y exige que el realm conceda ese rol. La acompaña otra que comprueba que la lista no esté vacía, porque una prueba que recorre cero elementos pasa siempre y este proyecto ya sabe lo que cuesta eso.

**Un servicio por agregado y no por módulo.** El wiki decía «servicio del módulo»; con cuatro agregados dentro de `client` habría sido el archivo más grande del frontend, y el backend tampoco lo hace así. Lo que la regla protege —que TanStack Query no se escape a las pantallas— se cumple igual.

**Las claves de caché son jerárquicas**, y es lo que evita el defecto de «creé algo y no aparece hasta recargar»: invalidar `['clientes']` alcanza por prefijo a la ficha y a su lista de sedes. Lo que **no** se invalida también está decidido: renombrar un área no toca la rama del cliente. Verificado por mutación: quitar la invalidación del alta de un correo pone roja la prueba que exige la segunda consulta.

**Zoneless: `whenStable()` no se puede esperar con una petición en vuelo.** Una petición sin responder cuenta como tarea pendiente, así que las primeras pruebas **agotaban su tiempo en vez de fallar**, que es la peor forma de romperse. Se espera por tics vacíos, y los ayudantes viven ahora en `src/testing/pantalla.ts` en lugar de copiarse en cada pantalla.

**Dos decisiones de honestidad en pantalla.** Los identificadores no se escriben nunca: país y ciudad se eligen de un catálogo, y **las ciudades se recortan al país del cliente** —abrir una sede colombiana en Lima es un error que nadie detecta hasta que un ingeniero viaja—. Y se distingue **«no tiene» de «no se pudo consultar»**: el grupo `clients` no tiene `location.read`, y decir «sin país» de un cliente que sí lo tiene es afirmar algo falso.

**Lo que el backend no da, se dice.** `ManagerResponse` no trae el nombre de la persona y `GET /managers` no admite filtros, de modo que la pantalla se trae las dos listas y las cruza en memoria. Queda como deuda con su porqué: la alternativa eran N peticiones para pintar N filas.

**Aplazado con nombre**: los **representantes** se ven y no se tocan. Darlos de alta exige la sección de personas, que no existe, y arrastra el **cupo** por cliente que el usuario aplazó el 2026-09-13.

**Conteo**: **154** pruebas de frontend, 20 archivos, cero fallos; el backend sigue en **645**. El `build` de producción no da avisos de presupuesto: cada pantalla es su propio trozo diferido, el mayor de 12,5 kB.

**Tocadas**: [[arquitectura-frontend-malphasos]], [[deuda-tecnica-y-riesgos]], [[hoja-de-ruta-producto]], `index.md` y el `CONVENCIONES.md` de la raíz.

## [2026-09-26] ingest | Todo lo necesario para crear un equipo, que resultó ser una cadena de cinco piezas

**Lo que se pidió fue «crear un equipo» y lo que hacía falta eran seis pantallas**, porque un equipo de un cliente no se crea solo: exige un **modelo**, que exige un **equipo del catálogo** —tipo × marca— y un **fabricante**. Saltarse cualquiera deja el desplegable siguiente vacío, y sin explicación nadie adivina que lo que falta está dos pantallas atrás.

**La cadena es ahora la pantalla.** El catálogo es una sola página con sus cinco secciones **en el orden en que se usan**, y cada una dice para qué sirve la siguiente. Se prefirió a cinco rutas separadas por una razón concreta: las cinco listas se consultan juntas de todos modos —ninguna respuesta trae nombres y hay que cruzarlas para pintar una fila legible—, así que separarlas costaría lo mismo y esconderería la dependencia.

**«Equipo» significa dos cosas y esa es la confusión probable del módulo.** `Equipment` es una **categoría** —«tensiómetro Welch Allyn»— y `ClientEquipment` es **una máquina**, con su serie. La pantalla lo dice en voz alta en lugar de dejar que alguien busque su tensiómetro en el catálogo.

**Cuatro listas para una etiqueta.** `ModelResponse` trae `idEquipo` e `idFabricante`; `EquipmentResponse`, `idTipoEquipo` e `idMarca`. Para ofrecer «Tensiómetro · Welch Allyn · Medtronic» en un desplegable hay que cruzar cuatro. Es la **segunda vez** que un módulo devuelve identificadores sin nombres —la primera fue `ManagerResponse`—, y por eso la fila de deuda pide decidirlo como convención antes de que sea la tercera.

**La modalidad de verificación tiene ruta propia y no está en el cuerpo de edición.** Un formulario que la incluyera parecería funcionar y el cambio se perdería en silencio, así que la pantalla de edición **no la ofrece** y hay una prueba que fija esa ausencia. El cambio se hace desde la lista, que es donde vive la operación.

**Lo obligatorio del alta son dos campos**, `idModelo` y `serie`, y los otros tres no viajan si están vacíos: una cadena vacía no es un número de inventario y un cero no es «no se sabe». Verificado por mutación —mandarlos siempre pone rojas dos pruebas—, igual que el recorte a piezas activas, porque el backend rechaza una referencia retirada.

**Instalar exige `equipment.assign`, no `equipment.write`.** Es del backend y la distinción es buena: repartir una máquina a un área no es editar un catálogo. La prueba de autoridades contra el realm cubrió las cuatro rutas nuevas sin que hubiera que tocarla, que es para lo que se escribió ayer.

**Aplazado con nombre**: el **traslado** entre áreas. El backend lo publica con su regla de no cruzar de cliente, y ofrecerlo exige listar las áreas de todas las sedes del cliente, que hoy son N peticiones. Es la pantalla que ejercería [[regla-traslado-mismo-cliente]] desde un navegador.

**Conteo**: **210** pruebas de frontend, de 154. El backend sigue en **645**. El `build` no da avisos: el catálogo entero son 28 kB en su propio trozo diferido, 5,2 kB transferidos.

**Tocadas**: [[dominio-equipo-mantenimiento]], [[deuda-tecnica-y-riesgos]], [[hoja-de-ruta-producto]], `index.md` y el `CONVENCIONES.md` de la raíz.

## [2026-09-26] ingest | El listado de equipos toma el sitio del catálogo, y el modelo se crea sin salir del alta

**Tres cambios pedidos por el usuario sobre lo que se había hecho horas antes**, y los tres apuntan a lo mismo: la cadena del catálogo existe, pero **no debe obligar a recorrerla**.

1. **El menú pasa a Clientes · Equipos · Catálogo.** Lo que se consulta a diario es qué equipos hay, no qué marcas existen. El listado muestra todos los equipos de cliente con serie, modelo, inventario, área y estado.
2. **El catálogo conserva entrada propia**, y era parte de lo pedido: administrarlo es una tarea aparte y no puede exigir empezar a registrar un equipo para crear una marca.
3. **El alta se entra por dos caminos** —desde un área, o desde el listado eligiendo cliente → sede → área encadenados— **con una sola pantalla**. Duplicarla habría sido la vía directa a que uno de los dos se quedara sin un arreglo.

**Y lo que más cambia el uso: el modelo se crea desde el formulario.** El panel elige o crea tipo, marca y fabricante, **deduce el equipo del catálogo** —reutiliza la combinación si existe, la crea si no— y deja el modelo nuevo ya seleccionado. Preguntar por ese eslabón intermedio obligaría a explicar un concepto que a quien rellena el formulario no le dice nada.

**Tres defectos encontrados construyéndolo, y ninguno se veía leyendo el código.**

**Un formulario reactivo no es una señal.** Un `computed()` sobre `getRawValue()` no vuelve a calcularse nunca —no tiene de qué depender— y con `OnPush` se queda con el primer valor para siempre. Los avisos del panel y los desplegables encadenados dependen de lo que se escribe, así que el valor entra con `toSignal(valueChanges)`.

**La invalidación de caché se esperaba, y en una cadena eso es un freno.** TanStack aguarda la promesa de `onSuccess` antes de resolver la mutación: cada una de las cinco altas se quedaba esperando la recarga completa del catálogo que no necesitaba. **Se descubrió porque la prueba se colgaba en el segundo paso en vez de fallar**, que es la peor forma de romperse — la misma familia que el `whenStable()` de ayer.

**Una consulta con identificador vacío es un 404 seguro.** Los desplegables encadenados empiezan sin elección, así que las consultas de sedes, áreas y ficha de área llevan ahora `enabled`. Sin eso se pedía `/clients//headquarters` y `/service-areas/` a secas.

**Dos deudas nuevas, las dos del backend y las dos con su razón escrita**: crear un modelo con sus piezas son hasta cinco llamadas **sin transacción** —si falla la última, la marca nueva ya existe, y la pantalla lo avisa porque es lo único que puede hacer—, y **no existe consulta para listar áreas**, de modo que el listado emite una petición por área distinta.

**Conteo**: **232** pruebas de frontend, de 210. Verificado por mutación lo que importa: quitar la reutilización de la combinación existente y quitar el borrado de la sede al cambiar de cliente ponen rojas sus pruebas.

**Tocadas**: [[dominio-equipo-mantenimiento]], [[arquitectura-frontend-malphasos]], [[deuda-tecnica-y-riesgos]], `index.md` y el `CONVENCIONES.md` de la raíz.

## [2026-09-26] ingest | Países y ciudades de verdad, y una restricción que se escribió mirando dos países

**Una instalación nueva nacía inservible**: sin países no se puede registrar un fabricante, sin ciudades no se puede abrir una sede, y **no hay pantalla que los cree** —el catálogo de ubicaciones se consulta, no se administra—. `V7__seed_location_reference_data.sql` siembra **249 países** y **1.350 ciudades**.

**Es una migración y no un script suelto, a propósito.** Flyway la aplica al arrancar la aplicación, una vez y en cualquier base de datos, que es lo que se pedía. Un script en `docker/postgres/init` solo corre **al crear el volumen**: no habría tocado la base de datos de este equipo y no volvería a correr nunca. **No hubo que tocar el `compose`** para conseguirlo; lleva ahora un comentario que lo explica, porque es donde alguien lo buscará.

**Los datos salen de fuentes verificables, no de la memoria**: los países de `iso-codes` —con su **traducción oficial al español**, que es lo que se lee en un desplegable—, los municipios de un dataset de departamentos de Colombia, y las capitales del dataset `mledoze/countries`. Las tres fuentes quedan escritas en la cabecera del archivo por si hay que regenerarlo.

**El hallazgo: `UQ_ciudad_nombre_por_pais` se escribió razonando sobre dos países.** El comentario de `V3__location.sql` dice que «el nombre de una ciudad solo es único dentro de su país: hay un Córdoba en España y otro en Argentina». Es cierto entre países y **falso dentro de Colombia**: hay **64 nombres de municipio compartidos entre departamentos**, con La Unión, Villanueva y Buenavista repetidos **cuatro veces cada uno**. La salida aplicada es meter el departamento en el nombre —`La Unión (Nariño)`—, porque es lo único que cabe sin cambiar el esquema; **lo correcto es un nivel de división administrativa**, y queda como deuda.

**Lo que vale de esto**: la restricción llevaba dos meses escrita y ninguna prueba la habría delatado, porque **todas creaban una ciudad cada una**. Apareció al contrastarla con los datos reales del país donde opera la empresa.

**Un defecto de la fuente, corregido al generar**: el dataset trae `Chibolo` dos veces en Magdalena. Los pares departamento-municipio se deduplican antes de etiquetarlos, de modo que la migración no depende de que la fuente esté limpia.

**La prueba lee el archivo y no la base de datos**, y también por un motivo concreto: **`LocationSchemaTest` hace `DELETE FROM ciudad` y `DELETE FROM pais` tras cada método**, así que al terminar esa clase el contenedor se queda sin datos de referencia. Contar filas habría dado una prueba que pasa o falla **según el orden de ejecución**. Queda avisado en la propia clase y anotado como trampa.

**Aplicado y comprobado sobre la base de datos en marcha**: `V7` en 97 ms, 249 países y 1.350 ciudades, de las cuales 1.103 municipios colombianos.

**Conteo**: **659** elementos `<testcase>`, 50 clases, cero fallos —14 nuevas—. Verificado por mutación: quitar la traducción al español y repetir un municipio ponen rojas las suyas.

**Tocadas**: [[dominio-ubicacion]], [[deuda-tecnica-y-riesgos]], `index.md` y el `CONVENCIONES.md` de la raíz.

## [2026-09-26] ingest | El desplegable deja de servir cuando el catálogo tiene 1.350 filas

Sembrar los datos de referencia dejó dos desplegables **inservibles el mismo día**: 249 países y 1.350 ciudades no se recorren con la vista, y en un teléfono se abren como una rueda infinita. Pedido por el usuario y construido como **un campo de texto que predice**, `app-buscador`, usado ya en seis pantallas.

**Tres decisiones, las tres del usuario y las tres con consecuencia técnica:**

1. **Sin escribir nada solo se ofrece lo ya usado**, y «usado» es **lo que se eligió antes en este navegador** —`localStorage`—, no lo que existe en los datos. Lo segundo se comparte entre compañeros pero cuesta consultas: hoy no hay forma de pedir todas las sedes de una vez. Lo elegido: instantáneo, empieza vacío, y cuando está vacío **lo dice** en lugar de parecer roto.
2. **Al escribir se busca en el catálogo completo.** Si solo buscara entre lo usado, el primer cliente de Boyacá no se podría registrar nunca.
3. **No inventa valores**: un texto que no case con nada deja el formulario sin valor y lo dice. Ofrecer «crear esta ciudad» abriría la puerta a un Bogota sin tilde junto al Bogotá con tilde.

**Se compara sin tildes y sin mayúsculas**, porque quien teclea «medellin» en un teléfono espera encontrar Medellín.

**Es un `ControlValueAccessor`** y no un campo con su propio protocolo: las seis pantallas lo usan con `formControlName` y sus validadores, como cualquier otro control. Y **muestra el nombre mientras guarda el identificador**, incluso cuando el catálogo llega después que el valor —el caso de toda pantalla de edición—, lo que exigió derivar el texto del valor con un efecto.

**Hallazgo del entorno: el corredor de pruebas de Angular no expone `localStorage`.** Acceder a él da `undefined`, aunque `document` sí está. El navegador lo tiene, así que lo que faltaba era el doble, y vive en `src/testing/almacenamiento.ts`. Es además la confirmación de por qué el código envuelve cada acceso: si el propio corredor puede no tenerlo, una ventana privada tampoco, y un formulario no puede caerse por no recordar la última elección.

**Dos trampas al reescribir las pruebas viejas**, y las dos por escribir el filtro de memoria: «Medellín» contiene «li», así que buscar Lima con «li» lo trae también; y no hay ninguna letra común a Bogotá, Medellín y Lima, de modo que el ayudante que «escribe una vocal para ver todo» no existía. Las pruebas ahora buscan por trozos concretos.

**Y una corrección de convención en el mismo repaso**: se marca **lo obligatorio** con `*` —más `aria-required` en el control y una leyenda por formulario— en vez de escribir «Opcional.» bajo cada campo que no lo es. Con tres opcionales en un formulario eran tres líneas de ruido, y el ojo aprende a saltarlas. El `*` va `aria-hidden`, para que un lector no lea «asterisco» quince veces.

**Conteo**: **265** pruebas de frontend, de 245 —17 del campo nuevo y su historial, 3 de la convención—. Verificado por mutación: ofrecer el catálogo entero sin escribir, y dejar de aceptar el nombre exacto tecleado, ponen rojas seis pruebas entre las nuevas y las viejas.

**Tocadas**: [[sistema-de-diseno-malphasos]], `index.md` y el `CONVENCIONES.md` de la raíz.

## [2026-09-26] ingest | El catálogo deja de ser una página con cinco secciones y pasa a ser cinco páginas

**Tercera corrección del mismo día sobre la misma pantalla**, y las tres del usuario: primero el catálogo dejó de ocupar la entrada del menú, luego sus cinco piezas se metieron en cajas con desplazamiento propio, y ahora **cada pieza tiene su propia página**. Lo que no funcionaba era el fondo: cinco listas que crecen no caben en una pantalla, y con treinta marcas registradas llegar a los fabricantes eran cuatro pantallas de desplazamiento.

**`Catálogo ▾` se despliega en la cabecera** con las cinco piezas, y ya dentro hay una **subnavegación** con las mismas, para saltar sin volver arriba. Las dos salen de `NAVEGACION`, que sigue siendo la única fuente del menú y de las rutas.

**Rutas y no pestañas con estado interno**, y el motivo es concreto: `/catalogo/fabricantes` **se puede enlazar, recargar y volver con el botón de atrás**. Unas pestañas habrían dejado una sola URL que siempre cae en la primera. Efecto lateral que no se buscaba y se agradece: **cada pieza es ahora su propio trozo diferido**, así que quien entra a corregir una marca no descarga los modelos.

**`NAVEGACION` gana un nivel, y con él una distinción:** una entrada con hijas **no tiene página propia**. `catalogo` no es una pantalla, es el sitio donde están cinco, de modo que su ruta redirige a la primera y el menú la pinta como **botón** y no como enlace. Entrar en `/catalogo` y encontrarse una página con solo un menú habría sido peor que no tenerla.

**El desplegable se abre al pulsar, no al pasar el ratón.** Con el ratón por encima no se navega con el teclado, y en un teléfono no hay ratón. Es un `button` con `aria-expanded` y `aria-controls`: sin lo segundo, un lector se entera de que algo se abrió pero no de qué.

**La tecnología predominante pasa a ser el mismo campo de búsqueda, con lista cerrada.** El backend la guarda como texto y aceptaría cualquier cosa, así que la restricción vive solo en el frontend: es vocabulario, no regla de negocio. Evita que la misma tecnología acabe escrita de cuatro maneras y que agrupar por ella deje de servir. **Lo que la empresa ya usa cuenta como autorizado y va primero**, porque su grafía vale más que una lista escrita de antemano y porque sin eso abrir un tipo antiguo dejaría el campo en blanco sin explicar nada. Para autorizar una nueva se edita `tecnologias.ts`.

**Y un modo que nació y murió el mismo día.** La primera versión lo hizo al contrario —texto libre con sugerencias— y el usuario pidió lo opuesto una hora después. El modo libre se retiró entero: sin ningún uso, es mantenimiento a cambio de nada. El truco que permite la lista cerrada con un dato de texto es que **el identificador de cada opción es su nombre**.

**Y una prueba que pasaba en vacío, detectada por mutación.** «Una tecnología ya usada está autorizada» usaba «Electrónica», que **también** está en la lista de partida: quitar del código la parte que autoriza lo ya usado no la ponía roja. Se reescribió con «Peristáltica», que solo cuenta por estar en los datos, y entonces sí falla. Es el mismo patrón que este proyecto ya tiene anotado dos veces —la prueba del traslado y la del super usuario—: **la mutación es lo único que distingue una prueba que verifica de una que acompaña**.

**Y un orden que no es alfabético ni casual**: «Tipos de equipo» va antes que «Marcas», pedido por el usuario. Es la pieza que describe **qué es** el aparato y la que más trabajo cuesta dar de alta —cuatro campos obligatorios y su ficha técnica—; la marca es un nombre. Es también el orden en que se piensa: primero «un tensiómetro», después «de qué marca». Con ello, entrar en `/catalogo` deja en `/catalogo/tipos`.

**Y las cajas de ayer se retiran, porque ya no hacen falta**: delimitaban una pieza de las otras cuatro, y ahora no comparten página. El tope de alto de cada lista se queda —subido a 512 px—, para que el formulario de alta no se vaya de la pantalla con mil filas.

**Conteo**: **274** pruebas de frontend, de 265. Las nuevas cubren el desplegable, la subnavegación, la redirección de `/catalogo` y que **solo se vea una pieza a la vez**. Verificado por mutación: quitar la redirección y escribir mal el destino de una hija ponen rojas seis.

**Tocadas**: [[arquitectura-frontend-malphasos]], [[dominio-equipo-mantenimiento]] y el `CONVENCIONES.md` de la raíz.

## [2026-09-27] ingest | Arranca la segunda tanda de equipment: con qué y cuántas veces se verifica

**Lo pidió el usuario para poder llenar el reporte**, y no era un cambio de formulario: **esos dos datos no existían** —ni en el esquema, ni en el dominio, ni en el contrato—. Un tipo decía *cómo* se verifica y no *con qué* ni *cuántas veces*. Es el primer trozo de la segunda tanda del módulo, la única parte del backend que seguía sin construirse, y el javadoc de `EquipmentType` la tenía anunciada desde el 2026-09-02.

**Cuatro decisiones de modelado se preguntaron antes de escribir una línea**, porque una columna es caro cambiarla después: viven **en el tipo** —no en cada equipo—, la cantidad aplica **solo a las dos modalidades constantes**, los puntos son **varios** y llevan **unidad**. De ahí sale la lectura del modelo: **N lecturas en cada punto**, que es la práctica metrológica normal y lo que dice la pantalla, porque confundirlo daría un reporte con un tercio de los datos.

**Los tres datos se cambian juntos, en una sola ruta.** Por separado existiría el instante en que un tipo dice verificarse contra un patrón constante **sin decir contra qué valor**, y ese estado no debe poder escribirse.

**Dos trampas de SQL, y las dos las delató una prueba escrita a propósito para ellas:**

1. **Un `CHECK` se satisface con `NULL`, no solo con `TRUE`.** La primera versión unía tres ramas con `OR` y para un tipo no verificable con cantidad fijada daba `NULL OR NULL OR FALSE` = `NULL`: **pasaba**. Con `CASE` el resultado es siempre `TRUE` o `FALSE`. El comentario de la migración afirmaba justo lo contrario, y queda corregido ahí mismo.
2. **Un `CHECK` nuevo se aplica a lo que ya está.** En una instalación con tipos constantes ya registrados, la migración **habría fallado al arrancar**. Rellena antes con `1`, que es la afirmación más débil posible: cualquier valor mayor sería inventarse una práctica.

**El `@Transactional` del adaptador se puso antes de que doliera**, y es la primera vez. El tipo tiene ahora una colección perezosa, que es exactamente lo que hizo fallar a `work-order` el 2026-09-13; verificado quitándolo, tres pruebas caen con `LazyInitializationException`. La convención dejó de pagarse después del defecto.

**Reconfigurar retira los puntos anteriores, no los borra**, porque con ellos se hicieron los reportes anteriores. Y por eso el índice de unicidad es **parcial**: con una restricción normal, **volver a un punto anterior sería imposible**. Hay prueba que va a 200 mmHg y regresa a 100.

**El frontend lo refleja en un solo componente** usado en dos sitios —el alta de un tipo y el panel de la lista—, porque tener la regla en dos habría sido la vía directa a que se desviaran. Oculta lo que no aplica en vez de ofrecerlo para que el servidor lo rechace.

**Y una trampa del DOM que costó un rato**: la opción elegida se marca **en la opción** y no con `[value]` en el `select`. Al abrir el panel con algo ya guardado, la asignación del valor ocurre antes de que existan las opciones y el navegador la descarta **en silencio**. Lo delató la prueba que abre el panel de un tipo ya configurado.

**Dos mutaciones, y la segunda encontró un hueco**: quitar el recorte de «solo con modalidad constante» no rompía nada, porque ninguna prueba cubría que **un dato incoherente venido del servidor no se reenvíe**. Es alcanzable de verdad —una fila con puntos y modalidad variable—, así que ahora tiene su prueba.

**Conteo**: backend **684** —de 659, con 25 nuevas entre esquema, dominio, persistencia y REST—; frontend **293**, de 278. `V8` aplicada al contenedor en marcha.

**Tocadas**: [[dominio-equipo-mantenimiento]], [[deuda-tecnica-y-riesgos]] y el `CONVENCIONES.md` de la raíz.

## [2026-09-27] ingest | Las órdenes de trabajo se pueden usar, y el marcador de requisitos sube por el frontend

**El módulo estaba terminado desde el 2026-09-13 y no se podía usar.** Cuatro de sus siete requisitos describen un formulario, y era el trabajo que la cuenta de requisitos tenía marcado como pendiente a propósito para que no desapareciera. Ahora existen cuatro pantallas: listado, alta, ficha con el ciclo de vida, y la elección del alcance.

**El estado no se edita, se avanza.** Dos botones —iniciar y ejecutar—, y cada uno aparece **solo cuando el estado lo permite**, que es lo mismo que comprueba el backend. Un desplegable de estados habría invitado a saltarse el orden y a que el servidor rechazara lo que la pantalla acababa de ofrecer.

**La séptima regla se ejerce por fin desde un navegador.** La pantalla de alcance pregunta las áreas de la sede de la orden y **solo** ofrece equipos de ellas: es la regla que se construyó el 2026-09-13 al descubrir que faltaba, y hasta hoy ninguna interfaz la había puesto a prueba. Tampoco ofrece lo que ya está en la orden, ni las áreas cerradas.

**Asignar el ingeniero se ve solo con `work-order.assign`.** La separación es del backend y es buena —repartir trabajo no es alterarlo—, y hay allí una prueba que impide que otra operación se cuele en esa autoridad. Aquí se refleja sin inventar nada: el resto de la ficha sigue disponible con `work-order.write`.

**Varias altas sin transacción, y la pantalla lo dice.** El API suma un equipo por llamada: elegir diez son diez llamadas en serie, y si la séptima falla las seis primeras quedan dentro. Se informa de cuántas entraron. Mismo patrón que el panel del modelo, y misma conclusión: lo que el backend no ofrece compuesto, el frontend solo puede contarlo con honestidad.

**La invalidación que se espera, otra vez.** La prueba del alcance se quedaba colgada en la segunda alta: `onSuccess` aguardaba la recarga completa de la orden antes de resolver la mutación. Es la **segunda** vez que este proyecto lo paga —la primera fue `CatalogoApi`—, así que queda escrito en los dos sitios: en una cadena, la invalidación se lanza y no se espera.

**Y un manejador que no se llamaba nunca.** Limpiar la sede al cambiar de cliente se intentó con `(change)` en el campo del cliente, que es el buscador y **no emite ese evento**: el formulario aceptaba un cliente nuevo dejando puesta la sede del anterior. Va en un efecto, con el cliente anterior guardado para no limpiar en bucle.

**El marcador sube de 11 a 14 requisitos, y RF-04 NO entra.** Es una desviación consciente: el requisito describe elegir áreas y después ver sus equipos, y la pantalla muestra todas las áreas de la sede a la vez con «marcar toda el área». Se llega al mismo sitio con un paso menos, pero no es lo que el requisito dice, y darlo por bueno sería justo lo que la cuenta de requisitos existe para evitar. **Es la primera vez que el marcador sube por trabajo de frontend.**

**Conteo**: **330** pruebas de frontend, de 293 —37 nuevas entre las cuatro pantallas—. Backend sin tocar, en 684. Verificado por mutación: los botones que dejan de mirar el estado y el filtro de lo que ya está en la orden ponen rojas tres pruebas.

**Tocadas**: [[dominio-orden-trabajo]], [[hoja-de-ruta-producto]] y el `CONVENCIONES.md` de la raíz.

## [2026-09-27] ingest | Reportes de servicio: el sexto módulo, y dos predicciones de este wiki que salieron falsas

**Cuatro tandas en un día, del esquema al REST**, con el mismo corte que `work-order`: `V9` + pruebas de esquema, agregado + eventos, aplicación + persistencia juntas —un `@Service` sin adaptador tumba el contexto—, y REST + autoridades. Mergeadas por `08038862`, `6849f463`, `c9142635` y `baf4a8db`.

**Un reporte por equipo de la orden**, que es lo que RF-09 dice literalmente y lo que ocurre en campo. La llave foránea es **compuesta contra el puente** `orden_trabajo_equipo`: con dos foráneas sueltas cabría un reporte de un equipo que la orden nunca incluyó, y contra el puente lo impide el esquema solo porque el par ya es su llave primaria.

**El reporte no copia nada de la orden, y eso *es* RF-11.** Consultar por el identificador de la orden es autocompletar; copiar cliente, sede, tipo de servicio y responsables sería una tercera copia que mantener de acuerdo. El original sí copiaba el cliente, y tenía el vínculo hacia la orden roto por tipos —`varchar(10)` contra `uuid`—.

**El resultado de verificar vive con el reporte, no con el equipo.** `V8` había configurado *dónde* y *cuántas veces* se mide; `dato_verificacion` guarda *lo que salió*, y va aquí porque se mide durante el servicio y se imprime en el reporte de ese servicio. Eso **parte en dos la «segunda tanda de `equipment`»** y deja solo el vencimiento de calibración pendiente.

**El hallazgo que costó una escritura extra: el orden en que una ORM escribe no es el del código.** Corregir una lectura retira la vieja e inserta la nueva, y **Hibernate vacía los `INSERT` antes que los `UPDATE`**: la base veía dos lecturas activas del mismo punto con el mismo número y saltaba `UQ_dato_verificacion_activo`. Un índice único **parcial** no se puede declarar diferido en PostgreSQL —`DEFERRABLE` es de las restricciones y una restricción no admite `WHERE`—, así que el adaptador vuelca lo existente, hace `saveAndFlush` y solo entonces inserta. **Lo encontró la prueba de persistencia antes de pasar ninguna vez**, y con dobles no habría aparecido nunca. Por eso esta tanda trajo sus pruebas de persistencia desde el primer día y no cuatro tandas después, como `work-order`.

**Dos mutaciones corrigieron comentarios míos, y las dos están escritas donde las puse.** El `CASE` del `CHECK` de cierre **no** está ahí por la trampa de `V8`: `t_estado_reporte` es `NOT NULL`, así que la versión con `OR` es equivalente —comprobado, batería verde—. Y `compareTo` sobre `BigDecimal` en lugar de `equals` no cambia hoy ningún resultado, porque `of()` y `rehydrate()` ya normalizan la escala. Las dos precauciones se conservan por ser correctas, no por tener una prueba que las exija.

**Se cierra una deuda propia de las viejas**: el grupo `reports` de OpenAPI llevaba **desde el principio** apuntando a un módulo que no existía —un `pathsToMatch` que no casa no falla ni avisa—, y era el fallo silencioso que la convención del proyecto persigue, vivo dentro del propio proyecto. Ahora tiene rutas y prueba de cobertura, **vista fallar** a propósito. `contracts/openapi/reports.json` pasa de dos líneas a 727.

**Dos predicciones falsas de este wiki, corregidas donde estaban escritas**: que el reporte sería «el consumidor natural de los siete eventos de la orden» —no escucha ninguno, los siete **siguen sin consumidor**—, y que `ReportDataProviderPort` del original sería el patrón a usar — aquello agrega datos de varios hexágonos y esto es una entidad con ciclo de vida, así que el patrón **sigue sin gastar** para el PDF de RF-17.

**Requisitos: 14 → 16.** Entran RF-09 y RF-15. **RF-11 no**, con el criterio estricto de siempre: el backend hace imposible teclear esos datos, pero «mostrarlos» es una pantalla y no hay ninguna. Lo mismo que dejó cuatro requisitos de la orden esperando su formulario.

**Conteo**: backend **810** elementos `<testcase>`, de 684 —33 de esquema, 34 de dominio, 37 de aplicación y persistencia, 20 de REST y las de contrato de seguridad ajustadas—, 55 clases, cero fallos, borrando `target/surefire-reports` antes. Frontend sin tocar, en 330.

**Tocadas**: nueva [[dominio-reporte-servicio]] —el wiki pasa a **52** notas—, más [[dominio-reportes]], [[dominio-orden-trabajo]], [[dominio-equipo-mantenimiento]], [[hoja-de-ruta-producto]], [[decisiones-tecnicas-malphasos]], [[deuda-tecnica-y-riesgos]], [[modelo-de-permisos]], `index.md` y el `CONVENCIONES.md` de la raíz.

## [2026-09-28] ingest | El frontend de los reportes, y un fallo de limpieza que se leyó como ochenta y seis

**Cuatro tandas, y el hueco entre backend y pantalla duró un día** — contra las dos semanas que pasaron las órdenes de trabajo en ese estado. `3f3c170e` la ficha con los cinco campos de RF-15, `87b8cf3b` la tabla de verificación, `2c184d6e` el historial de un equipo, `30982c0f` el bloque que autocompleta desde la orden.

**RF-11 cierra, y lo que faltaba era lo más sencillo de decir**: que el reporte **mostrara** los datos de su orden. El backend llevaba un día garantizando que no se pudieran teclear —no hay columna— y que no discreparan —una sola fuente—, pero el requisito habla de mostrar. Ahora hay un bloque de datos del servicio con cliente, sede, servicio, fecha, ingeniero y encargado de la sede, **leídos y no copiados**, y **sin un solo control que editar**, que es además lo que RNF-07 pide. Hay una prueba que cuenta los controles del formulario y falla si alguno de esos datos aparece como campo. **Requisitos: 16 → 17.**

**La tabla de verificación la dicta el tipo del equipo.** Un punto por tres lecturas son tres casillas, así que los dos errores que el servidor rechazaría —una lectura en un punto ajeno, la número cuatro donde se piden tres— **no se pueden escribir**. Averiguarlo cuesta las mismas cuatro consultas que camina el backend, y hay prueba de que son cuatro para toda la tabla y no cuatro por casilla.

**El historial de un equipo no es la hoja de vida, y está escrito en el javadoc.** RF-26 y RF-27 piden el historial **dentro de** una hoja de vida que no existe como entidad; esta pantalla es la consulta sobre la que se construirá. Salen también los reportes retirados —ocurrieron— y un borrador cae a la fecha programada de su orden **diciendo que es programada**, porque una fecha planificada que pasa por fecha de servicio es peor que no dar fecha.

**Dos defectos propios que encontraron las pruebas:**

1. **Un control añadido a un formulario ya desactivado nace activo.** La tabla de un reporte cerrado se podía teclear, porque las casillas se crean cuando llega el tipo —cuatro consultas después— y ya no heredan el estado. El servidor lo habría rechazado, pero la pantalla ofrecía algo que no existe.
2. **Un fallo de limpieza se disfrazó de regresión general.** Una prueba dejó una petición sin responder; el `verify()` del `afterEach` lanzó, eso **impidió a Angular desmontar el TestBed**, y las once pruebas siguientes fallaron con «el módulo ya está instanciado» arrastrando a archivos que nadie había tocado: **86 fallos, con recuentos distintos en cada ejecución**. La causa era drenar las peticiones en una sola pasada, cuando la recarga llega en un tic posterior. La lección operativa: ante decenas de fallos en archivos ajenos, buscar **el primero por orden de ejecución**.

**Y una tercera trampa del corredor**: montar el TestBed dentro de la prueba solo funciona en la primera, porque Angular ya lo reinicia en un `beforeEach` propio.

**Verificado por mutación en las tres tandas**: cinco mutaciones en la primera —una de ellas destapó una prueba mía que pasaba en vacío por no invalidar la caché antes de mirar—, cinco en la tabla y tres en el historial. Todas rompen lo que deben.

**Conteo**: frontend **368**, de 330 —38 nuevas en cuatro archivos—, 40 archivos, cero fallos. Backend sin tocar, en 810.

**Tocadas**: [[dominio-reporte-servicio]], [[arquitectura-frontend-malphasos]], [[hoja-de-ruta-producto]], [[deuda-tecnica-y-riesgos]], `index.md` y el `CONVENCIONES.md` de la raíz.

## [2026-09-28] lint | Tres deudas cerradas de un barrido, y una que no se puede cerrar desde aquí

Repaso de lo que quedaba abierto y se podía cerrar sin pedir nada.

**Los seis grupos de OpenAPI tienen ya prueba de cobertura.** Faltaban `location` y `person`, y el de `person` enseñó una distinción que merece quedarse: había una comprobación de que `/v3/api-docs/person` **responde 200** y ninguna de que trajera algo dentro — **un grupo vacío también responde 200**. Las dos pruebas se vieron fallar cambiando el patrón del grupo a `/country/**` y `/person/**`, que es lo que este proyecto exige de una prueba contra un fallo silencioso.

**Y se retiró un patrón reservado que nunca iba a casar**: `/technical-verifications/**` esperaba en el grupo de equipos desde el principio, y la pieza que esperaba **se construyó en otro módulo** —el resultado de verificar vive con el reporte desde `V9`—. Un patrón reservado es indistinguible de uno roto, así que reservarlos va contra la propia convención.

**La comprobación de salud de RabbitMQ queda apagada en el perfil de pruebas**, que es lo que [[deuda-tecnica-y-riesgos]] recomendaba desde el 2026-09-08. No se apaga porque se haya demostrado que causaba la intermitencia —sigue sin caso reproducido, y la causa que sí se demostró era el ayudante `unico()`—, sino porque **una dependencia externa que ninguna prueba usa no tiene por qué poder influir en el resultado**. Ninguna prueba se dobló: la que toca `/actuator/health` solo exige que la seguridad no la bloquee, valía con 503 y vale con 200.

**Lo que no se puede cerrar desde esta sesión**: no hay clave SSH disponible para `git@github.com`, de modo que ni se puede empujar ni comprobar el estado real del remoto. `main` va **34 commits por delante** del `origin/main` que este clon conoce. Queda como lo único pendiente de una acción del usuario.

**Conteo**: backend **812**, de 810 —las dos pruebas nuevas de cobertura—, 55 clases, cero fallos. Frontend sin tocar, en 368. Deuda propia: **33 abiertas** de 46 filas, recontadas sobre el archivo.

**Tocadas**: [[deuda-tecnica-y-riesgos]], [[arquitectura-frontend-malphasos]] y el `CONVENCIONES.md` de la raíz.

## [2026-09-28] lint | Los cuatro CLAUDE.md pasan a llamarse CONVENCIONES.md

**Decisión del usuario, y es de privacidad y no técnica**: el nombre aparecía en la portada del repositorio en GitHub y no lo quería ahí. Se renombraron los cuatro con `git mv` —raíz, `SecondBrain/`, `Documentation/` y `Documentation/wiki/`—, de modo que **el contenido y el historial siguen enteros**: `git log --follow CONVENCIONES.md` los recorre.

**Qué significa esto al leer el wiki.** Las 70 referencias de todo el repositorio se actualizaron, incluidas las de este registro, **también en las entradas anteriores al cambio**. No es reescribir el pasado: aquellas entradas hablan de este mismo archivo, que hoy se llama de otra manera. Queda dicho aquí y en la cabecera de [[CONVENCIONES.md]] para que nadie busque un archivo que no existe.

**Lo que hay que saber si se clona el proyecto**: la herramienta de sesión carga sola un archivo con el nombre viejo, y ese archivo **está fuera del control de versiones**. En la raíz hay uno con cuatro importaciones —una por cada `CONVENCIONES.md`— y `.gitignore` lo excluye. Si no está, **lo primero en una sesión nueva es leer los cuatro**: sin ellos no se conocen las reglas de commit ni las convenciones de código. La receta literal está en «Cómo se trabaja aquí».

**Por qué se importan los cuatro y no solo el de la raíz**: los de subdirectorio se cargaban **por estar en su carpeta con ese nombre**, y el nombre es justo lo que se quitó. Importarlos explícitamente es lo que conserva esa función.

**Lo que este cambio NO arregla, y conviene no confundirlo**: la atribución. Ese nombre de archivo nunca convirtió a nadie en contributor de GitHub — eso lo deciden el correo del autor y los trailers `Co-authored-by`, y la auditoría del 2026-09-28 sobre los 292 commits publicados dio **cero** en las dos cosas. El renombrado es cosmético y está bien que lo sea.

## [2026-10-02] ingest | La marca en Keycloak, el módulo de personas, y la decisión que se tomó dos veces

Dos bloques en la misma sesión, y los dos dejaron hallazgos que valen más que el código.

### El tema de Keycloak

**Dos mecanismos y no uno**: Keycloakify para el login —una interfaz de verdad— y un **tema clásico** para la consola de administración, donde cambiar logo y colores son **cuatro archivos**. Comparten el nombre de tema porque Keycloak resuelve por *(nombre, tipo)*. Nota propia: [[tema-de-keycloak]].

**La decisión se tomó dos veces y la primera estaba mal argumentada**, y eso es lo que conviene conservar. Se recomendó Angular invocando el error del `auth/` React del original — una analogía con una herida vieja que **no aplicaba**, porque existe librería de Angular mantenida justo en Angular 22. Lo que de verdad decidía era otra cosa: *«only React supports custom Admin UIs»*, y el encargo **era** la consola. El patrón de error: un argumento por precedente suena sólido y puede no venir al caso.

**`initialize-admin-theme` copia la consola entera**: 692 archivos, 89.000 líneas, 12 MB, 25 dependencias, ancladas a Keycloak 26.7. Se ejecutó, se midió y se revirtió. **Y no se arregla ignorándolo en git**, que fue la primera idea del usuario y es razonable: el código tiene que estar para que el build —que corre en Docker— lo compile, y los cambios de marca viven dentro de esos archivos, así que ignorarlos deja sin versionar justo lo propio.

**Tres trampas de despliegue**, las tres documentadas en el compose: `--import-realm` usa **`IGNORE_EXISTING`** y editar el JSON versionado **no cambia nada** en un entorno levantado; el tema se aplica **por realm** y la consola que usa quien desarrolla es la de `master`, que no se importa de ninguna parte; y montar un JAR como volumen falla **creando un directorio** y arrancando sin tema en silencio, de donde que el JAR se construya dentro de la imagen.

### El módulo de personas

Tenía **catorce operaciones en el API y cero pantallas**: RF-51 a RF-53 contaban por el backend y a la vez no había forma de dar de alta a nadie sin `curl`. Cuatro tandas: listado con filtro, las cuatro altas, la ficha con edición y baja, y los contactos.

**Cuatro altas y ningún selector de tipo**, porque las dos reglas que las sostienen son del backend: en las tres con cuenta **el tipo lo dice la ruta**, y la cuarta **solo admite `MANAGER`** —lo impone `PersonService.save` para que nadie escriba una fila que dice ser administrador sin serlo—.

**La ficha se edita en sí misma**, rompiendo con el precedente de cliente y sede, porque **el permiso depende de la fila**: una ruta aparte tendría que declarar una autoridad fija antes de saber a quién carga. Es la misma razón por la que el backend lo resuelve en un bean.

**Y el menú aprendió a ocultar por autoridad**, que estaba anotado como pendiente en `navegacion.ts` desde que se escribió. Lo hizo necesario «Personas»: el primer destino que un grupo legítimo del realm no puede usar. La autoridad la declara la **entrada de navegación**, de donde salen a la vez el menú y el guard.

### Tres defectos propios que encontraron las pruebas

1. **Un `input.required()` no se puede leer en el constructor** — nueve pruebas en rojo con el mismo mensaje. Va en un efecto, y lo que pone tiene que quitarlo en la misma pasada.
2. **Quitar el guard de las rutas no rompía nada**: ocultar estaba probado y proteger no. Es la mitad que se olvida.
3. **Un selector de prueba laxo pulsaba el botón equivocado**: la ficha tiene tres «Retirar», y la prueba pedía retirar un correo mientras **retiraba a la persona**. Texto exacto y clic acotado a su sección.

### Y una nota de higiene del repositorio

Los cuatro `CLAUDE.md` pasaron a `CONVENCIONES.md` por decisión del usuario —el nombre aparecía en la portada de GitHub—, con las 70 referencias actualizadas. El archivo que la herramienta carga **no se versiona** y por tanto **git no lo puede restaurar**: desapareció entre sesiones y la del 2026-10-02 arrancó sin las convenciones cargadas. Está recreado, con una línea en texto plano además de las importaciones.

**Conteo**: frontend **395**, de 368 —27 nuevas en cuatro tandas de personas, más dos del armazón y una de la navegación—, 42 archivos, cero fallos. Backend sin tocar, en **812**. Deuda propia: **50** filas, **37 abiertas**, recontadas sobre el archivo.

**Lo pedido para la sesión siguiente**: una **revisión completa y exhaustiva de todo lo desarrollado**. Queda anotada en [[hoja-de-ruta-producto]] con por dónde empezar, porque no es seguir construyendo: es contrastar lo construido contra lo escrito.

**Tocadas**: nueva [[tema-de-keycloak]] —el wiki pasa a **53** notas—, más [[decisiones-tecnicas-malphasos]], [[arquitectura-frontend-malphasos]], [[hoja-de-ruta-producto]], [[deuda-tecnica-y-riesgos]], `index.md` y el `CONVENCIONES.md` de la raíz.

## [2026-10-03] ingest | el esquema de la base de datos, por fin descrito y dibujado

**Lo pidió el usuario preguntando dónde estaba el diagrama de la base de datos.** No estaba en ningún
sitio, y la respuesta honesta era que no existía: este wiki tenía dos notas en `base-de-datos/` y las
dos describen el **sistema original**. Peor, la primera se anunciaba en su propia descripción como «el
esquema PostgreSQL **actual**» y estaba etiquetada `describe:ambos`, de modo que quien llegaba
preguntando por el estado de hoy leía las 27 tablas de Enterprise Architect del sistema viejo.

**Y este índice ya lo sabía.** Tenía `[[esquema-malphasos]]` anotado como «el hueco más notorio» desde
la reorganización del 2026-09-09, con enlace sin destino. Llevaba ahí casi un mes. Que lo destapara una
pregunta del usuario y no una pasada de lint es el dato que conviene recordar: un hueco anotado como
pendiente no se cierra por estar anotado.

Entra [[esquema-bd-malphasos]], y queda corregida [[esquema-bd-v4]] con constancia de lo que decía.

**Generada leyendo la base en marcha, no las migraciones.** Son diez archivos y el estado final no se
ve en ninguno: `information_schema` sí lo ve. La nota lleva las consultas dentro para que se pueda
rehacer, porque la alternativa es que caduque como caducó la otra.

Lo medido, el 2026-10-03: **26** tablas de dominio —el original tenía 27, y no son las mismas menos
una—, **35** foráneas de las cuales **4 compuestas**, **28** `CHECK` propios, **4** índices únicos
parciales y **26 de 26** tablas con borrado lógico. Esa última no es una convención declarada sino una
afirmación comprobada: la consulta que busca tablas sin `b_estado_activo` devuelve cero filas.

**Ocho diagramas Mermaid, y son los primeros del wiki.** Uno de módulos y siete de entidades, uno por
módulo: un único diagrama de 26 tablas no se puede leer, que es el problema que tiene cualquier ER
generado por una herramienta. Markdown con Mermaid se versiona y se revisa en un diff; un `.png`
exportado no.

**Se validaron ejecutando el analizador de Mermaid, y hacía falta.** La primera versión escribía
`PK_FK` para las claves compuestas de `orden_trabajo_equipo`, que **no es sintaxis válida** —se separan
por coma—, y dos de los ocho bloques no habrían renderizado. El validador se vio fallar a propósito
reintroduciendo el error, que es lo que este proyecto exige de una comprobación: el paquete modular
`@mermaid-js/parser` **no** cubre `graph` ni `erDiagram`, así que hace falta `mermaid` entero con un DOM
de `jsdom`.

## [2026-10-03] ingest | un tipo de equipo se verifica en varias magnitudes

**La primera corrección de la revisión no fue de código, fue de modelo, y la trajo el usuario con un
contraejemplo de una línea**: «hay equipos que pueden tener dos tipos de verificación o hasta más, por
ejemplo un termohigrómetro, pues mi temperatura y mi higrometría». El catálogo construido el 2026-09-27
daba por supuesto que un aparato mide una sola cosa, y la consecuencia práctica era que **un
termohigrómetro había que registrarlo como dos tipos de equipo**: dos fichas técnicas, dos valores de
mantenimiento, dos hojas de vida, para un aparato con un reporte.

`V10__verification_magnitudes.sql` mete un nivel en medio y baja a él la modalidad, la cantidad de
lecturas y la unidad. Los detalles están en [[dominio-equipo-mantenimiento]], el modelo entero en
[[esquema-bd-malphasos]] y las decisiones en [[decisiones-tecnicas-malphasos]].

**Cuatro preguntas al usuario antes de escribir nada, y en las cuatro eligió la opción más expresiva**:
catálogo cerrado de magnitudes, unidad filtrada por magnitud, modalidad por verificación y cantidad de
lecturas por verificación. La primera vez que se le preguntaron fue con el widget de opciones y las
rechazó pidiendo aclarar; se le hicieron en prosa, pidió volver al widget, y ahí las contestó. Queda
anotado porque es información sobre cómo trabajar con él, no sobre el dominio.

### Seis defectos, y dos llevaban semanas latentes

Ninguno lo encontró leer el código: los seis salieron de ejecutar.

1. **La trampa del vaciado de Hibernate estaba latente en `equipment` desde el 2026-09-26.** El índice
   único parcial de los puntos tenía el mismo choque que el de las lecturas y **la batería entera
   pasaba**, porque todas las reconfiguraciones de la batería cambiaban el **valor** del punto y un
   índice parcial deja de ver la fila retirada. Reconfigurar manteniendo el valor habría fallado. `V10`
   lo hizo imposible de ignorar: con la clave en `(tipo, magnitud)`, que no cambia al reconfigurar,
   salta en el caso normal. **Lo que generaliza**: un índice parcial tiene dos caminos que desde fuera
   se ven iguales, y una prueba que ejercita la operación no garantiza que ejercite los dos.
2. **El índice único de las lecturas se quedó corto por el propio cambio.** `(reporte, punto,
   secuencia)` era correcto mientras hubiera una modalidad por tipo; con dos magnitudes variables, la
   lectura 1 de temperatura y la 1 de humedad chocaban. No estaba mal escrito: estaba escrito contra un
   modelo que se movió. **Primera vez en este proyecto que un índice hay que rehacerlo por eso.**
3. **Un `setter` que faltaba y compilaba perfectamente**: el mapper del reporte no escribía la columna
   nueva, y la base la habría rechazado por `NOT NULL`. Lo encontró arrancar, no compilar.
4. **El catálogo metrológico se quedó fuera de su grupo de OpenAPI al nacer** —controlador escrito,
   patrón sin añadir—, y es la **quinta** vez que este proyecto se encuentra con ese fallo silencioso.
   **Primera vez que lo caza una prueba** en vez de alguien leyendo dos listas en paralelo.
5. **La limpieza de siete pruebas del frontend no era a prueba de fallos**: `http.verify()` y después
   `desinstalarAlmacenamiento()`, de modo que al lanzar la primera el doble de `localStorage` se quedaba
   instalado y **el fichero siguiente heredaba sus datos**. Así falló `historial.spec.ts`, que nadie
   había tocado. Es la variante **con contaminación** del «fallo en `afterEach` que se lee como ochenta
   y seis» del 2026-09-28.
6. **Una clave de caché en el prefijo equivocado**: el catálogo metrológico se volvía a pedir en cada
   escritura del catálogo de equipos. Lo encontró una prueba que acabó con dos peticiones abiertas.

### Y un defecto del propio wiki, que es el que más conviene recordar

**El conteo de deuda propia ya estaba mal el día que se escribió.** El `CONVENCIONES.md` de la raíz
declaraba «46 filas, 37 abiertas, contadas una a una el 2026-10-02», y el archivo tenía **51 y 38**
antes de que esta sesión añadiera nada. Cuarta vez que ese número envejece solo y **la primera en que
envejeció en menos de un día**: lo contado el 2 de octubre no coincidía con el archivo del 2 de octubre.

La lección ya estaba escrita tres veces y no bastó, así que esta vez la nota lleva **la receta del
recuento dentro**, en una línea de `awk`. Hoy: **58 filas, 18 tachadas, 40 abiertas**.

**Y una afirmación del wiki que era falsa**: la hoja de ruta decía «`equipment` sigue sin pruebas de
persistencia» como cosa a mirar con lupa en la revisión. `EquipmentCatalogPersistenceTest` existe desde
el 2026-09-26 con nueve casos —hoy doce—. Venía de la fila de deuda de `work-order`, que al cerrarse
dijo «`equipment` sigue sin las suyas» y nadie volvió a comprobarlo. **Es el ejemplo exacto de lo que la
propia revisión pedía buscar**: los defectos aparecen al comparar el wiki con el código.

### Las cifras, medidas y no citadas

Backend **834** pruebas en 55 clases, cero fallos, cero errores, cero omitidas, borrando
`target/surefire-reports` antes. Frontend **409** en 42 ficheros. El esquema, **26** tablas y **35**
foráneas. Las autoridades siguen en **22**: el catálogo metrológico se sirve con `equipment.read`, y
añadir `magnitude.read` habría obligado a tocar el realm, los tres grupos y la expansión del
administrador para separar algo que nadie va a separar.

**El marcador de requisitos no se mueve**, y la razón merece quedar escrita: ningún RF de la ERS
describe magnitudes ni unidades. Lo que el cambio hace es que **RF-15 deje de ser una verdad a medias**
—un termohigrómetro no se podía reportar sin inventarse dos tipos de equipo— y el requisito se daba por
implementado igualmente. Primer caso en que algo marcado como hecho mejora sin cambiar de estado.

## [2026-10-04] ingest | un modelo tiene nombre, y un BUILD SUCCESS que no significaba nada

**Lo pidió el usuario con el mismo tipo de ejemplo que la vez anterior**: «si la marca es Lenovo, el
modelo puede ser IdeaPad 3». Y como la vez anterior, el contraejemplo destapó una ausencia y no una
preferencia: **`modelo` no tenía columna de nombre**.

Lo único legible que un modelo llevaba era su registro INVIMA, que es un número de trámite, **es
anulable** y se obtiene *después* de dar de alta el modelo. Cabía un modelo sin nombre y sin INVIMA,
identificado solo por un UUID, y el listado empezaba la fila por «tipo · marca» —la combinación a la que
el modelo pertenece— sin nombrar el modelo en sí. Viene del esquema del original.

**Cuarta ausencia de este módulo que destapa un contraejemplo del usuario y no una revisión del
código.** Las otras tres: la cadena que obligaba a recorrerla, las verificaciones que faltaban, y el
termohigrómetro de ayer. Conviene tenerlo presente al planear la revisión: lo que el original no
modelaba se nota usándolo, no leyéndolo.

Está en `V11__model_name.sql`, con el detalle en [[dominio-equipo-mantenimiento]] y el diagrama al día
en [[esquema-bd-malphasos]]. Obligatorio con `CHECK` contra blancos —`''` y `'   '` pasan un `NOT
NULL`—, único **por `equipo`** porque «Serie 3» puede ser de dos marcas y la marca vive ahí, e índice
**parcial** como los otros cuatro. Se renombra por su propia ruta, igual que una marca.

El relleno de la migración es un marcador, no un dato: la única fila que había quedó como «Sin nombre».
Usar su INVIMA habría sido peor — un número de registro puesto en la columna del nombre **parece** un
nombre y nadie lo corregiría.

### Y una trampa de herramienta que vale más que el cambio

**`./mvnw test-compile` dijo BUILD SUCCESS con las pruebas llamando a una firma que ya no existía.**
Se añadió un parámetro a `Model.create` y `Model.rehydrate`; las pruebas pasaban cinco argumentos a seis
parámetros. Eso no compila nunca.

No es magia: `maven-compiler-plugin` decide si recompilar comparando marcas de tiempo **de los fuentes
de su propio ámbito**, y ningún fuente de prueba había cambiado. Dejó `target/test-classes` compilado
contra la versión anterior de producción: clases obsoletas y aparentemente sanas.

Lo delató **leer el código y ver que no podía compilar**, no una herramienta. `mvn test` lo habría
destapado también, pero con `NoSuchMethodError` en ejecución en vez de un error de compilación — el
mismo defecto, más tarde y peor explicado.

La regla queda en [[stack-spring-boot-4-particularidades]]: **al cambiar una firma pública que las
pruebas usan, el `test-compile` incremental no es una comprobación**; hay que borrar
`target/test-classes` antes. Es el segundo verde falso de esta revisión, y el primero que no venía de
una prueba mal escrita sino de la herramienta que las compila.

### Las cifras, medidas

Backend **842** en 55 clases, frontend **410** en 42 ficheros, **once** migraciones, 26 tablas, 29
`CHECK` y **cinco** índices únicos parciales. Deuda propia: **60** filas, 20 tachadas, 40 abiertas,
contadas con la receta que la nota lleva dentro.

## [2026-10-04] lint | la pasada de mutaciones, y doce columnas que me invente

Segunda tanda de la revisión, y esta vez el método fue **desactivar reglas** y ver si alguna prueba se
enteraba. Tres de cinco mutaciones sobrevivieron a la batería entera.

### Lo que sobrevivió

**`EquipmentTypeService` no tenía ninguna prueba.** Ni una clase de `src/test` mencionaba su nombre, de
modo que sus tres reglas cruzadas del catálogo metrológico llevaban sin verificar desde que se
escribieron el día anterior. Desactivar «la unidad tiene que ser de esa magnitud» dejó **842 pruebas en
verde**.

Lo que lo hace peor que una ausencia simple es el **disfraz**: había tres clases alrededor que parecían
cubrirlo. `EquipmentRestAdapterTest` simula el puerto de entrada y nunca entra al servicio;
`EquipmentCatalogPersistenceTest` entra por el adaptador; y `CatalogAggregatesTest` cubre el agregado,
que **no puede** consultar un catálogo. Tres pruebas vecinas y ninguna tocaba la regla.

**La regla de cierre por verificación estaba afirmada aquí y sostenida por nada.** El 2026-10-03 se
escribió en el wiki y en el mensaje del commit que un termohigrómetro con las dos magnitudes variables
ya no se podía cerrar a medias. Quitar el filtro no rompía nada.

**Y el camino hasta la prueba que lo caza es la lección de hoy.** La primera que escribí usaba dos
magnitudes **constantes** y la mutación **siguió viva**: con modalidad constante el identificador del
punto ya discrimina, así que el filtro por verificación no cambia el resultado. El caso que de verdad lo
distingue es dos verificaciones **variables** con lecturas de una sola, donde no hay punto que separe
nada. **Una prueba del caso correcto por el camino equivocado se lee igual que una buena**, y lo único
que las distingue es ver fallar la mutación.

### Dos cuidados del método, que no son evidentes

- **`-Dtest=` no avisa si no casa con nada.** La primera corrida nombró `EquipmentTypeServiceTest`, que
  no existía, y el «nadie la caza» salió de una invocación que apenas ejecutó pruebas. Un arnés de
  mutación tiene que **decir cuántas pruebas corrieron**, o su veredicto no vale.
- **Hay que borrar `target/test-classes`.** Es la trampa de ayer: el `test-compile` incremental no
  recompila si solo cambió producción, así que una mutación puede correr contra clases de prueba viejas.

### Y un hallazgo que no vino de mutar, sino de comparar el wiki contra la base

**[[esquema-bd-malphasos]], escrita ayer, tenía doce nombres de columna inventados** en seis tablas, más
una llave primaria que no existe en `encargado`. La nota decía de sí misma que estaba «generada leyendo
la base de datos en marcha», y era **verdad a medias**: la lista de tablas, el grafo de foráneas y los
conteos sí; **los nombres de columna se escribieron de memoria**.

Lo encontrado: `pais.n_codigo_iso` era `k_codigo_iso`; la llave de `persona` es **subrogada** y el
documento vive en `k_cedula`, no al contrario; los nombres de una persona van en **cuatro** columnas;
`cliente.n_nit` no existe —es `k_documento` más `n_tipo_identificacion`, porque el documento de un
cliente puede no ser un NIT—; `encargado` **no tiene identificador propio**; y `orden_trabajo` tenía la
fecha y dos columnas más con el nombre equivocado.

**El remedio no es «mirar mejor».** El problema era que la parte verificada y la inventada iban en la
misma nota sin distinguirse. Entra `SecondBrain/herramientas/` —documentado en el schema de este wiki—
con `verificar-esquema.py`, visto fallar cambiando `k_cedula` por `n_cedula`. Y la nota declara ahora
qué se lee de la base y qué no, **incluido que el guion no caza tipos ni marcas `PK`/`FK`**: la llave
inventada de `encargado` no la habría detectado.

### Lo que sí aguantó, que también es resultado

Ningún controlador usa `hasAnyAuthority` ni `admin.full`. Los cinco adaptadores que mapean una colección
perezosa llevan `@Transactional`, y los diez que no la tienen correctamente no lo llevan. Ningún puerto
de persistencia declara `delete` ni `update`. Y tres mutaciones del reporte —unidad inventada, punto de
otra verificación, verificación retirada— se cazan todas.

Backend **851** pruebas en **56** clases. Deuda propia: **63** filas, 23 tachadas, 40 abiertas.

## [2026-10-04] lint | once mutaciones sobre los seis módulos: cuatro huecos, todos con cobertura vecina

Se extendió el barrido de mutaciones a `client`, `work-order`, `person` y `location`, que no se habían
tocado. **Once mutaciones en total sobre los seis módulos, cuatro supervivientes** — las dos de
`equipment` y `report` ya registradas, más dos nuevas.

**Encargar a alguien de un área cerrada.** `ManagerService` tiene dos guardas paralelas,
`requireActiveHeadquarter` y `requireActiveServiceArea`, idénticas salvo el puerto y la excepción.
Quitarle a la del área el `.filter(area -> area.isEstadoActivo())` dejó las 851 pruebas en verde,
mientras la misma mutación sobre la de la sede cae. Cerrada con dos pruebas, una por entrada: `register`
crea la persona y `assign` usa una existente, y un arreglo que mirara solo una de las dos habría pasado
con una sola.

**La cuarta alta de personas admitía cualquier tipo.** `PersonService.save` es la única puerta que **no**
crea usuario en Keycloak, y `requireWithoutAccess` la restringe a `MANAGER`. Sustituir su condición por
`false` dejó la batería en verde: `PersonServiceTest` tenía **veinte** casos y **ninguno llamaba a
`save`**.

Lo que la regla sostiene no es cosmético: sin ella se escribe una fila que dice ser `ADMIN` o `ENGINEER`
**sin cuenta en el proveedor de identidad**, y se salta además la escalera que las otras tres puertas
imponen —esas exigen `super.person.write` para la gente de la casa, y esta no exige nada porque da por
supuesto que lo que entra no accede—. El frontend se apoya en ella dos veces: las cuatro altas no tienen
selector de tipo, y la cuarta se justifica por esto.

### Las cuatro supervivientes tienen la misma forma, y es la conclusión del barrido

En los cuatro casos **había cobertura alrededor de la regla y ninguna sobre ella**:

- un servicio con **tres clases vecinas** que parecían cubrirlo —REST que simula el puerto,
  persistencia que entra por el adaptador, agregado que no puede consultar un catálogo—;
- una regla de cierre con **siete pruebas de cierre** que nunca usaban dos verificaciones;
- una guarda con su **gemela probada**;
- un método con **veinte pruebas en su clase** y ninguna que lo llamara.

**La cobertura vecina es lo que hace invisible el hueco.** Un fichero de pruebas lleno junto a una regla
desnuda se lee, de un vistazo y en una revisión, exactamente igual que uno que la cubre. Lo único que
los distingue es desactivar la regla.

### Lo que aguantó

`work-order` pasó las tres mutaciones más cargadas de regla —equipo de otra sede, equipo de otro
cliente, orden en la sede de otro cliente—, que es coherente con ser el módulo cuyas siete reglas se
revisaron contra el wiki en septiembre. `location` y la guarda de la sede de `client` también.

Backend **856** pruebas en **56** clases. Deuda propia: **65** filas, 25 tachadas, 40 abiertas.

## [2026-10-04] lint | segunda vuelta de mutaciones: los agregados y el frontend

Diez mutaciones más, sobre el terreno que la primera vuelta no tocó. **Una superviviente**, y tenía
cómplice.

### La igualdad por identidad no estaba comprobada en quince de diecisiete agregados

Quitar `onlyExplicitlyIncluded = true` de `EquipmentType` —de modo que su igualdad pasa a compararse por
todos sus datos— dejó las 856 pruebas en verde. Al contarlo: **diecisiete** clases usan esa anotación y
solo **dos** tenían una aserción de igualdad por identidad, `City` y `Brand`.

**Y la prueba que parecía cubrirlo mentía en su nombre.** `CatalogAggregatesTest.identidadYRehidratacion`
se llamaba «los seis agregados comparan por identidad, y rehidratar no emite», y de los seis solo
afirmaba la igualdad de `Brand`: de los otros cinco comprobaba únicamente que rehidratar no emitiera
eventos.

**El nombre de una prueba es una afirmación sin verificar**, y en una revisión se lee como si lo
estuviera. Ese nombre es lo que mantuvo el hueco invisible, igual que la cobertura vecina en los cuatro
casos de la primera vuelta. Renombrada a lo que hace, con la razón dentro.

Entra `AggregateIdentityContractTest`, que lo comprueba **para los diecisiete a la vez** y absorbe solo
al próximo agregado. Exige tres cosas y las dos primeras están prohibidas **por razones opuestas**:
`onlyExplicitlyIncluded = true` —sin él, dos agregados distintos con los mismos datos son iguales— y
**nunca** `callSuper = true` —el defecto del sistema original: `AggregateRoot` no redefine `equals`, de
modo que la comparación acaba en la identidad de `Object` y **nunca** serían iguales—. Vista fallar con
las dos variantes.

**Y lee el código fuente en vez de usar reflexión**, que es lo que haría cualquiera. El motivo es
técnico y vale para cualquier invariante de forma: `@EqualsAndHashCode` de Lombok es
`@Retention(RetentionPolicy.SOURCE)` —comprobado con `javap` sobre `lombok-1.18.30.jar`—, así que **no
existe en el bytecode** y `getAnnotation` devuelve `null`. `RestAuthorizationCoverageTest` sí usa
reflexión porque las anotaciones de Spring son `RUNTIME`.

### Lo que aguantó

**Los agregados**: `deactivate()` idempotente, la colección entregada como copia inmutable, y retirar
una verificación arrastrando sus puntos — las tres cazadas.

**El frontend, las seis**, que es el resultado más limpio de todo el barrido: una magnitud ya usada que
se vuelve a ofrecer, la tabla de un reporte cerrado que vuelve a teclearse, una casilla a medias que se
manda, las rutas sin guard de autoridad, el botón de cerrar habilitado sin lo que el servidor exige, y
el buscador aceptando un valor inventado.

### El balance del barrido completo

**Veintiuna mutaciones, cinco supervivientes**, todas cerradas: cuatro en los servicios de aplicación
—con cobertura alrededor y no sobre la regla— y una estructural en los agregados, sostenida por un
nombre de prueba que prometía de más.

Backend **857** pruebas en **57** clases. Deuda propia: **67** filas, 27 tachadas, 40 abiertas.

## [2026-10-04] ingest | el filtrado por dueño, y una pregunta que llevaba un mes contestada

**La mayor deuda abierta del proyecto, cerrada en cuatro tandas y sin una sola migración.** Hasta hoy un
representante legal con `client.read` leía **todos** los clientes del sistema, y con las otras cuatro
autoridades de su grupo, los equipos, las órdenes y los reportes de todos. Van **18 lecturas acotadas**
en cuatro módulos. Entra [[filtrado-por-dueno]].

### Lo que más conviene recordar no es el filtro

**Tres notas afirmaban que esto «exige decidir cómo se ata una cuenta de Keycloak a un cliente del
dominio»** —[[modelo-de-permisos]], [[decisiones-tecnicas-malphasos]] y [[deuda-tecnica-y-riesgos]]— y
esa decisión estaba tomada desde la migración de `person`, escrita en el javadoc de
`PersonService.register`: el identificador de una persona **es** el que asigna Keycloak, así que el
`sub` del token es la llave de `persona`. De ahí a los clientes está `representante_legal`, con llave
compuesta desde `V4` porque una persona puede representar a varios.

La frase se repitió casi un mes y **bloqueó la pieza con mayor implicación de seguridad del proyecto**.
La lección, que vale para cualquier nota: **un bloqueo sobrevive a su causa**. Una nota que dice «esto
exige decidir X» hay que releerla cuando X se haya decidido en otra parte, porque nada avisa.

### Dos afirmaciones más que resultaron falsas

- **«Ninguna clase fuera de `bootstrap/config` toca `Authentication`.»** Cierto el 2026-09-08 y **falso
  desde el 2026-09-13**, cuando la escalera de usuarios trajo `PersonWriteGuard`; nadie volvió a
  contar. Hoy son dos. Lo que sigue en pie es la parte que importa y por la que el alcance entra como
  parámetro: **ninguna clase de `application` ni de `domain` la toca**.
- **«Ninguna tabla lleva columna de pertenencia»**, en [[esquema-bd-malphasos]], presentado como la
  razón de que el filtro no existiera. La pertenencia ya estaba; lo que no hay es una columna que la
  diga en un solo sitio, y el camino al dueño son hasta tres saltos que recorre la aplicación.

### El patrón que apareció solo, y su riesgo

**Ocho de las dieciocho lecturas no comprueban nada por su cuenta**: le pasan el alcance a quien es
dueño del recurso por el que filtran, y la comprobación de existencia y la de pertenencia se vuelven la
misma llamada. Su riesgo es el mismo las ocho veces y es **invisible en una revisión**: pasar
`unrestricted()` en lugar del alcance de quien llama **compila igual y no filtra nada**. Cada una lleva
una verificación de que el alcance viaja.

**El único sitio donde delegar sería incorrecto** es un reporte por identificador: delegando, el error
sale como «esa orden no existe» cuando lo pedido fue un reporte, y la respuesta contaría de qué es el
identificador que no se puede ver.

### Verificación: 22 mutaciones, dos supervivientes, y una regla nueva

Los dos supervivientes fueron por el mismo motivo, y de ahí sale algo reutilizable: **para probar que
una guarda es la que rechaza hay que estubar el camino que rechazaría si la guarda no estuviera**. Una
prueba pedía las sedes de un cliente ajeno sin estubar su existencia: al desactivar el filtro caía en la
comprobación de existencia, Mockito devolvía `Optional.empty()` y **rechazaba igual, por el camino
equivocado**. En modo estricto ese estubado va con `lenient()`, que es la declaración «esto está aquí
para que no sea esto lo que falle».

**Y un fallo del arnés, el tercero de esta revisión con la misma forma**: el guion de mutación había
desaparecido del disco, de modo que cuatro mutaciones no mutaron nada y salieron con cero fallos —cuatro
supervivientes aparentes que no existían—. Tras `-Dtest=` que no avisa si no casa con nada y el
`test-compile` incremental que no recompila, la regla es una: **un arnés que no encuentra nada tiene que
decirlo, porque su silencio se lee como un resultado.**

### La deuda sube, y es la primera vez que una tanda la deja más alta a propósito

**71 filas, 28 tachadas, 43 abiertas** —eran 67/27/40—: cierra una y abre **cuatro**, y las cuatro son
decisiones tomadas y no olvidos. La cuenta de Keycloak sin fila en `persona` que recibe alcance libre
—el precio de que el SuperUsuario se cree a mano—, los ingenieros sin acotar, los dos `findAll()`
muertos en los puertos de sedes y áreas, y la lista `IN` que viaja con el alcance.

**Tocadas**: [[filtrado-por-dueno]] (nueva), [[modelo-de-permisos]], [[decisiones-tecnicas-malphasos]],
[[deuda-tecnica-y-riesgos]], [[hoja-de-ruta-producto]], [[esquema-bd-malphasos]],
[[checklist-reutilizacion]], [[index]] y el `CONVENCIONES.md` de la raíz.

## [2026-10-04] ingest | una escalada de privilegios que nadie había visto, y la deuda que la volvió fuga

**Segunda entrada del día, y la primera consecuencia del filtrado por dueño: lo que esta mañana era
deuda de forma resultó ser de seguridad.** Se fue a mirar los tres `PUT` que `person` conserva —una
violación de la convención, severidad baja— y detrás había dos cosas.

### La escalada

`PersonWriteGuard` miraba el tipo que la persona **tiene**, y la edición puede cambiárselo en la misma
petición. Con `person.write` —que el grupo `admins` tiene— se podía tomar a un representante de cliente
y dejarlo `ADMIN`, o `SUPER_ADMIN`, que es exactamente lo que `POST /persons/admins` exige
`super.person.write` para hacer. **El escalón de arriba no significaba nada por la puerta de al lado.**

Cómo sobrevivió, que es lo que conviene recordar: **tres invariantes estructurales sostienen la escalera
y ninguna miraba el destino del cambio**, solo el origen. Y **no existía ninguna prueba de
`PersonWriteGuard`**, la clase donde vive la regla: la cubría de refilón la de seguridad, que comprueba
códigos HTTP y no las ramas de esta decisión. Se demostró antes de arreglarla —dos pruebas que fallaron
contra el código anterior— y se cerró el mismo día con `canUpdate`, que exige las dos autoridades.

**Y el filtrado por dueño de esta misma mañana la había convertido en una fuga de lectura**: el alcance
se decide por el tipo de la persona, así que cambiarle el tipo a una cuenta del grupo `clients` le
quitaba el filtro sin tocarle ni un rol de Keycloak. No era previsible ayer; lo es desde que el filtro
existe. **Construir una pieza puede subir la severidad de una deuda ya anotada**, y nada avisa de eso
salvo volver a leer la lista.

### La deuda heredada, cerrada por la misma razón

**Cambiar `tipoPersona` ya mueve al usuario de grupo.** Llevaba abierta desde el 2026-09-09, clasificada
en [[sincronizacion-con-proveedor-de-identidad]] como «de permisos, no de datos» — y esa clasificación
es lo que la dejó fuera de la nota que precisamente trata de dos sistemas que no comparten transacción.
Era de las dos cosas: la fila decía un tipo, el grupo daba otras autoridades, y **el sistema creía las
dos a la vez**.

`PersonType` tiene cinco valores y los grupos del realm son tres, así que el mapeo no es total y las dos
decisiones que faltaban van escritas donde se toman: un **encargado no queda en ningún grupo** —no
accede: su cuenta autentica y toda llamada responde 403— y un **`SUPER_ADMIN` queda en el de
administradores**, que es lo más que un grupo puede dar, con aviso en el log.

### Dos cosas más que salieron al pasar

- **La invariante de autorización era ciega a los argumentos con paréntesis.** Su patrón era
  `\([^)]*\)`, de modo que rechazaba cualquier `@PreAuthorize` que leyera un campo del cuerpo. No
  dejaba pasar nada indebido: **impedía escribir lo debido**. Ampliada, y comprobado que siga rechazando
  las formas que debe.
- **Un motivo del frontend caducó.** [[decisiones-tecnicas-malphasos]] decía que el tipo de persona «se
  ve y no se cambia» porque el servidor no completaba la consecuencia. Ya la completa: la pantalla sigue
  igual porque nadie la ha tocado, y queda como decisión de producto.

**Deuda: 74 filas, 30 tachadas, 44 abiertas** —eran 71/28/43—. Cierra dos y abre tres.

**Tocadas**: [[deuda-tecnica-y-riesgos]], [[sincronizacion-con-proveedor-de-identidad]],
[[dominio-persona-identidad]], [[decisiones-tecnicas-malphasos]] y el `CONVENCIONES.md` de la raíz.

## [2026-10-04] lint | un resumen truncado que indujo un error

**Tercera entrada del día, y la corrige algo que esta sesión misma hizo mal.**
[[esquema-bd-malphasos]] decía de `ciudad`: «64 nombres de municipio se repiten entre departamentos
colombianos y `UQ_ciudad_nombre_por_pais` los hace imposibles», y ahí se cortaba. Un lector concluye que
esos 64 municipios **no se pueden registrar** — y es lo que se concluyó, citando esa línea, al priorizar
el trabajo que queda.

**No es así.** `V7` los desambigua metiendo el departamento en el nombre —`La Unión (Nariño)`— y los
**1.103** municipios están sembrados; comprobado contra la base en marcha, que además devuelve **cero**
nombres repetidos dentro de Colombia, precisamente porque ya vienen desambiguados. La fila de
[[deuda-tecnica-y-riesgos]] lo cuenta completo; el resumen del esquema se quedó a medias.

Lo que queda es deuda de **modelo** y no un hueco de **datos**: el nombre carga con información que
debería ser una columna, y ordenar o buscar por departamento sigue sin poderse.

**La lección es sobre los resúmenes, no sobre `ciudad`.** Una nota que resume a otra puede quedarse en
la mitad que asusta y omitir la que tranquiliza, y entonces **miente sin decir nada falso**: cada palabra
de esa frase era cierta. Un resumen que cambia la decisión de quien lo lee tiene que llevar el remedio
junto al defecto, o no llevar ninguno de los dos.

**Tocadas**: [[esquema-bd-malphasos]].

## [2026-10-04] ingest | la hoja de vida, que no era lo que se estaba construyendo

**Octava entrada del día, y la que empieza con una corrección del usuario.** (Las dos anteriores se presentan como «segunda» y «tercera» del día y son la **sexta** y la **séptima**: antes del filtrado por dueño ya había cuatro entradas de esta fecha. Se corrige aquí y no allí porque este log solo se añade.) Se estaba construyendo un
historial de reportes y llamándolo hoja de vida. La aclaración: **la hoja de vida no sale de los
reportes**; es un compilado del cliente, el tipo, la marca, el modelo, la serie y el fabricante, que
existe desde que el equipo se registra con su historial en cero. Lo único que sale del reporte es el
historial. Entra [[hoja-de-vida]].

### Cuatro tandas y dos migraciones

`V12` crea `intervencion` —la única sección con tabla—, el oyente la escribe al cerrarse cada reporte,
`GET /client-equipments/{id}/life-sheet` compila las cuatro secciones de RF-22, y la pantalla las pinta
de solo lectura. **`V13` rellena el pasado**, y se encontró **arrancando** `V12` sobre la base de
desarrollo: los reportes cerrados antes del oyente quedaban sin su línea, y nada lo avisaba.

**El marcador sube de 17 a 19.** Entran RF-26 y RF-27, y RF-22 y RF-24 dejan de estar «en revisión»
desde la mañana: la sección que faltaba se construyó y el documento es uno.

### Tres decisiones del usuario, y lo que cada una obliga

- **Solo lectura**: cada dato se corrige donde vive. Responde a RF-24.
- **La intervención sobrevive al reporte retirado**: el mantenimiento ocurrió. Es lo que hace tabla al
  historial en lugar de consulta.
- **Nada más por ahora**: ni vencimiento de calibración ni fecha de instalación ni vida útil.

**Y una que las dos primeras dejan abierta**: corregir un reporte es retirarlo y abrir otro, y con la
intervención sobreviviendo, **el mismo mantenimiento queda anotado dos veces**. Pendiente de decisión.

### Lo que salió de ejecutar y no de leer

- **El primer consumidor de un evento de dominio del sistema**: de **51** eventos declarados, ninguno
  tenía quien lo escuchara. El javadoc del oyente decía «doce», escrito de memoria; contado, son 51, y
  el mensaje del commit que lo introdujo arrastra la cifra falsa.
- **El directorio que la ERS reservó para ese oyente está en el módulo equivocado**: en `equipment`
  habría creado un ciclo. Vive en `report`. El esquema, en cambio, **sí** tiene ahora referencias entre
  esos dos módulos en los dos sentidos, y queda registrado como aceptado.
- **Una tercera causa de intermitencia que nadie había anotado**: once clases inventaban códigos ISO de
  país sin mirar si existían, contra 249 países sembrados. Una clase fallaba una de cada tres veces.
- **Dos mutaciones supervivientes y un cambio que nada notó**, los tres cerrados. La forma de uno ya es
  conocida: **una prueba que pasa porque algo distinto de la regla rechaza** —la hoja de vida de un
  equipo ajeno se rechazaba al final, por su cuarta sección, después de leer el cliente, la sede y el
  área **de otro cliente**—. Tercera vez hoy.
- **El comprobador del esquema** confirma las 128 columnas dibujadas, incluidas las de `intervencion`.

### Un número mío que caducó en la pasada anterior

El párrafo de conteo de [[deuda-tecnica-y-riesgos]] se quedó en 71/28/43 mientras el `CONVENCIONES.md` de
la raíz ya decía 74/44: se actualizó el resumen y no la nota que lleva la receta. Hoy son **79 filas, 31
tachadas, 48 abiertas**.

**Tocadas**: [[hoja-de-vida]] (nueva), [[hoja-de-ruta-producto]], [[dominio-reporte-servicio]],
[[esquema-bd-malphasos]], [[deuda-tecnica-y-riesgos]], [[decisiones-tecnicas-malphasos]],
[[filtrado-por-dueno]], [[index]] y el `CONVENCIONES.md` de la raíz.

## [2026-10-05] ingest | lo que quedó sin registrar del 2026-10-04: `V14`, la cascada, el contenedor y el tema

Cuatro cosas entraron en `main` el 2026-10-04 después de la última pasada de wiki, y ninguna estaba
registrada. Esta pasada empezó por `git log`, no por lo que dijo la anterior.

- **`V14`**: corregir un reporte ya no deja dos líneas en la hoja de vida. La decisión fue del usuario
  —el sustituto reemplaza al anterior, al cerrarse— y la fila de deuda se cerró el mismo día que se
  abrió. [[hoja-de-vida]], [[esquema-bd-malphasos]], [[deuda-tecnica-y-riesgos]].
- **El alta de un equipo elige tipo, marca y modelo.** Destapó que la lista vieja no mostraba el nombre
  del modelo, invisible porque el doble de pruebas no lo tenía. [[dominio-equipo-mantenimiento]].
- **El frontend en su contenedor**, con nginx sin proxy y en el 5173. [[dockerfile-y-contenedores]].
- **El tema de Keycloak, terminado en lo visual**: el login con el diseño del manual y en español, y la
  consola rehecha porque en modo oscuro no se leía. [[tema-de-keycloak]].

**Tres hallazgos de la propia pasada:**

1. **La base de desarrollo estaba en `V13` horas después de mergear `V14`**: el contenedor del backend
   no se había reconstruido. Las cifras del esquema se recontaron después de reconstruirlo —38 foráneas,
   33 `CHECK`, 27 tablas, 5 índices parciales— y el guion de columnas pasa con la columna nueva.
   **Una migración mergeada no es una migración aplicada.**
2. **El realm versionado no nombra el tema en `adminTheme`** —trae `""` desde `aa089cbf`—, y
   [[tema-de-keycloak]] afirmaba que sí: describía el servidor, donde se puso con `kcadm`. Corregida con
   constancia; el arreglo del JSON es un commit de código aparte.
3. **El índice daba 4 índices únicos parciales** para el esquema, falso desde `V11`.

Recuento de deuda propia con la receta de la nota: **79 filas, 33 tachadas, 46 abiertas** (eran 79/31/48:
se cerraron dos, la de las dos líneas y la del login sin marca, y no entró ninguna).

**Tocadas**: [[hoja-de-vida]], [[esquema-bd-malphasos]], [[deuda-tecnica-y-riesgos]],
[[tema-de-keycloak]], [[dominio-equipo-mantenimiento]], [[dockerfile-y-contenedores]],
[[hoja-de-ruta-producto]], [[decisiones-tecnicas-malphasos]], [[index]] y el `CONVENCIONES.md` de la raíz.

## [2026-10-05] query | el formato impreso de la hoja de vida: del diseño al plan

El usuario pidió replantear la hoja de vida y diseñar **cómo la ve y cómo la imprime**. Se inventarió
lo que trae hoy contra el formato BB-ING-HV-30 que la empresa usa desde 2019, se hicieron tres
propuestas en Claude Design con la marca nueva de Bolívar —encontrada en `landingPage/brand-assets/`— y
el usuario eligió la «tablero de estado», con el escudo del logo centrado detrás, en el naranja de la
marca y muy transparente. Después pidió **todo lo necesario para producirla en la aplicación**: es
[[hoja-de-vida-formato-impreso]].

Lo que la nota deja escrito y conviene no perder:

- **Once datos del diseño no existen** en ninguna tabla, y **la mitad del trabajo es decidir dónde
  viven** —tipo, modelo o unidad—, porque eso decide qué se repite entre máquinas. La propuesta va con
  su porqué, para discutirla.
- **Los datos eléctricos están en el tipo por herencia del original**, y son del modelo. Añadir tres
  más al lado de voltaje y amperaje sin decidirlo dejaría el error más grande.
- **El historial necesita descripción y responsable**, y la única forma limpia es **congelarlos al
  cerrar**: `equipment` no puede leer `report` sin el ciclo que ya obligó a poner el oyente en `report`.
- **El backend no tiene ni librería de PDF ni almacenamiento de archivos.** La impresión se recomienda
  desde el navegador; el PDF del servidor es la misma decisión que RF-17, y la foto, una decisión de
  infraestructura por sí sola.
- **El diseño son dos páginas cerradas y un equipo real puede tener cuarenta servicios**: la nota
  escribe cómo fluye el historial y qué no resuelve la impresión del navegador —el «página 2 de 3»—.

Once decisiones abiertas, listadas al final de la nota. **Una se cerró en la misma conversación**: los
cinco datos eléctricos van en el **modelo**, y voltaje y amperaje se mueven desde el tipo. Quedan diez.

**Tocadas**: [[hoja-de-vida-formato-impreso]] (nueva), [[hoja-de-vida]], [[hoja-de-ruta-producto]],
[[index]] y el `CONVENCIONES.md` de la raíz. Y en `Documentation/wiki/`, [[rf-hojas-vida]], cuyo cuerpo
seguía en el estado anterior al 2026-10-04.

## [2026-10-05] query | las decisiones de la hoja de vida impresa, todas tomadas

El usuario contestó las once preguntas que [[hoja-de-vida-formato-impreso]] dejaba abiertas, y de ellas
salieron cuatro más, también contestadas. Están en una tabla al final de la nota, que **manda sobre lo
que dicen las secciones de arriba** donde no coincidan.

Lo que cambia el plan:

- **El número de hoja lleva sigla de cliente**: `HV-<sigla>-0001`, consecutivo por cliente. Eso es una
  columna nueva en `cliente`, generada para los existentes y editable, y un contador que **no puede
  ser una secuencia de PostgreSQL**, porque una secuencia es global.
- **La sigla se genera sola desde la razón social**, editable y sin regenerarse al renombrar. La regla
  quita la forma jurídica y las palabras vacías y toma iniciales; está escrita con ejemplos, y es la
  misma para el alta y para la migración.
- **Cambiar la sigla no renumera**: las hojas ya numeradas conservan su número para siempre. Obliga a
  guardar el número **entero** en la unidad y no a componerlo al leer.
- **Bolívar ya no tiene teléfonos fijos.** Sus datos van a `application.yml`, no al `.env`, que está
  fuera de git: el usuario preguntó dónde ponerlos, y la respuesta quedó escrita con su porqué.
- **La pantalla y la impresión van primero**, con «—» donde falte el dato.

**Tocadas**: [[hoja-de-vida-formato-impreso]], [[index]] y el `CONVENCIONES.md` de la raíz.

## [2026-10-05] ingest | la hoja de vida, en su formato impreso

Construida la tanda 6 de [[hoja-de-vida-formato-impreso]], la primera por decisión del usuario: la
pantalla con el diseño aprobado y su impresión desde el navegador, con «—» donde el sistema todavía no
guarda el dato. Mergeada por `ac9c2592`; **438** pruebas del frontend, cuatro mutaciones y las cuatro
caen. Se comprobó generando el PDF real contra el contenedor: dos páginas carta.

Dos cosas que no estaban en el plan y quedaron escritas en la nota: **las dos fechas tenían su
trampa de zona horaria** —la de impresión y la de cada servicio—, y **el QR se dibuja desde la
matriz** porque el corredor de pruebas no tiene `canvas`.

**Y una deuda que no era de esta pantalla**: al medirla en un teléfono, la página tenía 629 px de ancho
en vez de 390. Antes de culparla se midió `/clientes`, y daba lo mismo: **el menú principal desborda en
todas las pantallas**. Entra en [[deuda-tecnica-y-riesgos]], que queda en 80 filas, 33 tachadas y 47
abiertas.

**Tocadas**: [[hoja-de-vida-formato-impreso]], [[deuda-tecnica-y-riesgos]], [[index]] y el
`CONVENCIONES.md` de la raíz.

## [2026-10-05] ingest | la hoja de vida dice quién responde, cómo encontrar al cliente y quién presta el servicio

Construidas las tandas 1 y 5 de [[hoja-de-vida-formato-impreso]], las que no piden migración, y
mergeadas por `9516327e`. **989** pruebas del backend en 70 clases y **441** del frontend; siete
mutaciones y las siete caen.

La decisión de diseño que conviene recordar: **la regla del responsable vive en `client`**, detrás de
un puerto nuevo, aunque `equipment` podía leer encargados y personas por su cuenta sin ciclo. El
criterio no fue el grafo de dependencias sino **quién entiende la regla**.

**Tocadas**: [[hoja-de-vida-formato-impreso]], [[index]] y el `CONVENCIONES.md` de la raíz.

## [2026-10-05] ingest | la ficha técnica baja al modelo

Construida la tanda 2 de [[hoja-de-vida-formato-impreso]], mergeada por `86b39bbc`: `V15` y `V16`.
**1004** pruebas del backend en 72 clases y **450** del frontend; trece mutaciones, todas caen.

- **`V15` mueve datos**, y es la segunda tras `V10`: voltaje y amperaje dejan el tipo y bajan al modelo,
  con la clase de riesgo, las características y tres datos eléctricos más. La copia **se comprobó con
  datos sobre la base de desarrollo**: las pruebas arrancan vacías y no pueden ver una migración de
  datos.
- **Dos mutaciones sobrevivieron y pidieron su prueba**, las dos con la forma de siempre —cobertura
  alrededor, ninguna encima—: la hoja de vida devolviendo una ficha vacía, y el catálogo sin caducar
  la hoja de vida en caché.
- **Un `prettier --write` sobre una carpeta entera reformateó veinte archivos ajenos** y metió ruido en
  once propios cuyo `HEAD` no estaba formateado. Se deshizo y se reaplicaron solo los cambios de
  contenido. La lección: **se formatea lo que se toca, no la carpeta donde está**.
- **Y una deuda nueva**: ningún equipo instalado se puede editar desde la aplicación. Entra en
  [[deuda-tecnica-y-riesgos]], que queda en 81 filas, 33 tachadas y 48 abiertas.

**Tocadas**: [[hoja-de-vida-formato-impreso]], [[esquema-bd-malphasos]] —cifras recontadas sobre la base
con `V16`, 36 `CHECK`, y el guion de columnas pasa con las 138—, [[dominio-equipo-mantenimiento]],
[[migracion-equipment-hallazgos]], [[deuda-tecnica-y-riesgos]], [[index]] y el `CONVENCIONES.md` de la
raíz.

## [2026-10-05] ingest | cada servicio dice qué se hizo y quién lo hizo

Construida la tanda 3 de [[hoja-de-vida-formato-impreso]], mergeada por `26e64149`: `V17` añade la
descripción y el responsable a `intervencion`, y `V18` los rellena. **1008** pruebas del backend en 72
clases y **452** del frontend; cinco mutaciones, todas caen.

Dos cosas que dejó y no estaban en el plan:

- **Un relleno que se quiere probar va en su propia migración.** El primer intento metía el `UPDATE`
  en `V17` junto al `ALTER TABLE`, y la prueba que reejecuta el SQL sobre datos chocó con las columnas
  ya creadas. Es la razón —que hasta hoy no estaba escrita— de que `V13` fuera aparte de `V12`.
- **El arnés de mutación dejó el código mutado.** Copiaba el archivo mutado sobre la copia de
  seguridad antes de restaurar. Se vio revisando `git status`; se deshicieron las cuatro y la batería
  volvió a pasar entera. La regla, escrita en el `CONVENCIONES.md` de la raíz: un arnés que modifica
  el árbol comprueba que lo dejó como estaba.

**Tocadas**: [[hoja-de-vida-formato-impreso]], [[hoja-de-vida]], [[esquema-bd-malphasos]], [[index]] y
el `CONVENCIONES.md` de la raíz.

## [2026-10-05] ingest | la hoja de vida se numera, y el esquema tiene sus primeros triggers

Construida la tanda 4 de [[hoja-de-vida-formato-impreso]], mergeada por `d2793614`: la sigla de cada
cliente (`V19`) y el número `HV-<sigla>-0001` de cada equipo (`V20`). **1031** pruebas del backend en 74
clases y **455** del frontend; doce mutaciones, todas caen. **Con esto la hoja de vida impresa queda
completa**, salvo la foto y el protocolo.

- **Dos cosas se hicieron distinto de lo que el plan decía, y quedan corregidas con constancia**: la
  carrera de la sigla no se resuelve reintentando —en PostgreSQL una transacción que falla no se
  reintenta desde dentro— sino serializando con un candado; y el número lo asigna **un trigger**, que
  bloquea la fila del cliente al avanzar su contador.
- **Son los primeros triggers del esquema.** [[esquema-bd-malphasos]] explica por qué estos dos sí.
- **La regla de la sigla vive en Java y en SQL**, y una prueba exige que coincidan: la mutación que la
  cambiaba solo en Java la cazó esa prueba.
- **Ninguna tabla guarda la fecha de alta**: los equipos que ya existían se numeraron por serie. Entra
  en [[deuda-tecnica-y-riesgos]], que queda en 82 filas, 33 tachadas y 49 abiertas.

**Tocadas**: [[hoja-de-vida-formato-impreso]], [[esquema-bd-malphasos]], [[deuda-tecnica-y-riesgos]],
[[index]] y el `CONVENCIONES.md` de la raíz.

## [2026-10-06] query | los protocolos, investigados y aparcados

El usuario eligió los protocolos (RF-14 y, detrás, RF-13) como lo siguiente tras la hoja de vida, y
antes de diseñar pidió cambiar de tema: rehacer el estilo visual del frontend. Lo reunido —el texto de
la ERS, la casilla que tenía el original, la lista de pasos del papel de 2019— y **las cinco preguntas
que hay que hacerle antes de construir** quedan en [[hoja-de-ruta-producto]], para retomarlo sin volver
a buscar.

**Tocadas**: [[hoja-de-ruta-producto]].


## [2026-10-10] ingest | el rediseño visual: la sala de control, y su primera tanda

El 2026-10-06 el usuario pidió rehacer el aspecto del frontend. Se le propusieron tres direcciones en un
lienzo de diseño —sala de control, editorial e instrumental— y eligió la **sala de control**, más un
Inicio con agenda y el llenado del reporte con el protocolo como **lista de verificación**. Esa última
contesta dos de las cinco preguntas de los protocolos.

Construida la tanda 1 de cinco, el armazón (`a5161573`): barra lateral en tinta, menú en dos bloques,
cerrar sesión —que no existía— y un menú plegable en el teléfono, que **cierra la deuda del menú que
desbordaba**. 462 pruebas del frontend, medidas sobre ese commit; la deuda propia queda en 82/34/48,
recontada con la receta.

**Tocadas**: [[hoja-de-ruta-producto]], [[arquitectura-frontend-malphasos]], [[deuda-tecnica-y-riesgos]].

## [2026-10-10] ingest | la segunda tanda del rediseño: las piezas comunes

Título de página, botones, campo, tabla y superficie pasan a ser piezas con nombre en `styles.css`, y
las 35 pantallas las usan (`1227feaf`). El área táctil se queda escrita en cada control, a propósito.
De paso, las tablas anchas dejan de empujar la página en un teléfono. 466 pruebas del frontend.

**Tocadas**: [[sistema-de-diseno-malphasos]], [[hoja-de-ruta-producto]].

## [2026-10-10] ingest | la tercera tanda del rediseño: la agenda del inicio

El backend aprendió a devolver las órdenes de un periodo (`2abeebfa`), el único filtro que se combina
con otro —el ingeniero—, y el inicio pasó a ser una agenda por semana o por mes (`4cee773b`). Una
mutación sobrevivió en el adaptador y destapó una guarda inútil con un comentario falso; se quitó.
1045 pruebas del backend y 481 del frontend, medidas sobre esos commits.

**Tocadas**: [[dominio-orden-trabajo]], [[arquitectura-frontend-malphasos]], [[hoja-de-ruta-producto]].

## [2026-10-10] ingest | el reporte rediseñado, y los protocolos decididos

Cuarta tanda del rediseño (`62b3663b`): la ficha del reporte en cuatro bloques numerados con un panel
de lo que falta para cerrar. Dos hallazgos: un formulario dentro de otro no es HTML —la tabla de
verificación tiene el suyo—, y una prueba del panel sobrevivió dos veces a su mutación —«50 %» contiene
«0 %»—. 486 pruebas del frontend.

Y los protocolos quedaron decididos, con un cambio de modelo que propuso el usuario: **un protocolo es
una actividad reutilizable** que se asigna, en orden y con indicación opcional, a los tipos de equipo;
solo preventivo; el reporte copia los pasos y «Procedimientos» pasa a «Trabajo adicional». El diseño en
cuatro tandas está en [[hoja-de-ruta-producto]].

**Tocadas**: [[hoja-de-ruta-producto]].

## [2026-10-10] ingest | el catálogo de protocolos, y el esquema en 29 tablas

Primera tanda de RF-14 (`371d0908`): `V21` con `protocolo` y `protocolo_tipo_equipo`, dos agregados
—el protocolo y la asignación a un tipo, que deriva la prioridad de la posición— y la API. La tabla de
unión se guarda con SQL en dos pasos, porque reordenar choca con su índice parcial. Ninguna prueba
estructural se enteró de los dos controladores nuevos; y apareció que una escritura con cuerpo responde
400 antes que 403. 1094 pruebas del backend.

[[esquema-bd-malphasos]] recontada sobre la base: 29 tablas, 40 foráneas, 43 `CHECK`, 7 índices
parciales; el guion de columnas pasa con 153. Y un artefacto con el modelo relacional completo,
generado de la misma lectura.

**Tocadas**: [[esquema-bd-malphasos]], [[stack-spring-boot-4-particularidades]], [[hoja-de-ruta-producto]].

## [2026-10-10] ingest | los pasos del protocolo en el reporte: RF-13 y RF-14 cuentan

Segunda tanda de protocolos (`ef2e121c`): `V22` crea `paso_reporte` y saca del `CHECK` de cierre de `V9`
la exigencia de procedimientos, que ahora depende de si hay pasos. Al abrir un preventivo se copian los
protocolos del tipo; «no aplica» exige nota; la línea de la hoja de vida son los pasos hechos y el
trabajo adicional. 1114 pruebas del backend. El marcador pasa de 19 a **21**, con RF-14 contado bajo una
interpretación escrita en `Documentation/wiki`.

**Y un descuido propio, destapado al recontar el esquema**: `paso_reporte` no tiene `b_estado_activo`,
la primera tabla sin borrado lógico. Queda en [[deuda-tecnica-y-riesgos]], pendiente de decidir.
Esquema: 30 tablas, 42 foráneas, 47 `CHECK`; el guion de columnas pasa con 162.

**Tocadas**: [[dominio-reporte-servicio]], [[hoja-de-vida]], [[esquema-bd-malphasos]],
[[deuda-tecnica-y-riesgos]], [[hoja-de-ruta-producto]].

## [2026-10-10] ingest | paso_reporte recibe su borrado lógico

`V23` (`2b3eae42`) añade `b_estado_activo` a `paso_reporte`, elegido por el usuario antes que escribir
una excepción. La deuda se abrió y se cerró el mismo día; el esquema vuelve a «30 de 30», comprobado
con una consulta que busca tablas sin la columna. Deuda propia: 83 filas, 48 abiertas.

**Tocadas**: [[esquema-bd-malphasos]], [[deuda-tecnica-y-riesgos]].

## [2026-10-11] ingest | las pantallas de protocolos

Tercera tanda de RF-14 (`71d2277e`): Catálogo › Protocolos y la lista de protocolos de cada tipo, que
se ordena arrastrando o con flechas y se guarda con el botón del tipo. Entra `@angular/cdk`. Crear un
protocolo avisa de los parecidos en las dos pantallas donde se puede. Faltaban en el frontend tres
códigos de error del catálogo metrológico desde el 3 de octubre. 510 pruebas del frontend.

**Tocadas**: [[arquitectura-frontend-malphasos]], [[hoja-de-ruta-producto]].

## [2026-10-11] ingest | la lista de verificación del reporte y el protocolo en la hoja de vida

Cuarta y última tanda de RF-13 y RF-14, y con ella la quinta del rediseño. En el reporte (`c94b0f77`)
cada paso del protocolo se marca hecho o no aplica —con nota obligatoria en el segundo— y se guarda al
pulsarlo, con la respuesta puesta en la caché en vez de recargar; «Procedimientos» pasa a «Trabajo
adicional» cuando hay pasos, y el porcentaje del panel cuenta lo marcado: con dos de tres pasos decía
0 %. En la hoja de vida (`83eec61a`) la sección «Protocolo preventivo», que decía «Sin protocolo
registrado» para todos, lleva los protocolos del tipo numerados por prioridad. Backend **1116** y
frontend **520**, medidos sobre `6c67b16d`.

**Corregido**: [[hoja-de-vida-formato-impreso]] daba el protocolo por pendiente de RF-14, y el
`CONVENCIONES.md` de la raíz también, en dos sitios; la hoja de ruta tenía la tanda 5 «en curso».

**Tocadas**: [[dominio-reporte-servicio]], [[hoja-de-vida]], [[hoja-de-vida-formato-impreso]],
[[arquitectura-frontend-malphasos]], [[hoja-de-ruta-producto]].

## [2026-10-11] ingest | el listado de equipos del rediseño, y la segunda fase

Empieza la segunda fase del rediseño: las pantallas que no tenían la forma de su maqueta. El usuario
decidió dibujar primero las que no tenían maqueta —cinco nuevas en el lienzo: clientes, ficha de
cliente, sede, personas y catálogo, a la espera de revisión— y ampliar el backend para Equipos.

`b253345f` añade `GET /client-equipments/overview`: una página de equipos con hoja de vida, ubicación y
último servicio, filtrada en el servidor. La consulta solo toca tablas de `equipment`; cliente, sede y
área los da un puerto nuevo de `client`, `ServiceAreaLocationPort`. `6394cf4b` rehace la pantalla
sobre él. Backend **1129** sobre `b253345f`, frontend **531** sobre `6394cf4b`.

**Corregido**: el índice decía que a [[dominio-equipo-mantenimiento]] le faltaban «verificaciones
técnicas y datos metrológicos», caducado desde el 2026-10-03.

**Tocadas**: [[dominio-equipo-mantenimiento]], [[arquitectura-frontend-malphasos]],
[[hoja-de-ruta-producto]], [[deuda-tecnica-y-riesgos]] —la fila de las áreas sin consulta por lote
sigue abierta: el listado ya no la sufre, la ficha de una orden sí—.

## [2026-10-11] ingest | la ficha de la orden del rediseño

Segunda pantalla de la segunda fase. `a53540ea` deja pedir el listado de equipos por identificadores,
sin filtrar por baja; `3fecdcab` rehace la ficha de la orden sobre él, con cabecera, línea de estado,
equipos agrupados por área con su avance y los encargados del sitio. `AreaApi.variasPorId` se quedó
sin consumidores y se retiró. Backend **1131** sobre `a53540ea`, frontend **539** sobre `3fecdcab`.

**Cerrada**: la deuda de las áreas sin consulta por lote, no construyendo la consulta sino dejando de
necesitarla. Deuda propia: **83 filas, 47 abiertas**.

**Tocadas**: [[hoja-de-ruta-producto]], [[dominio-equipo-mantenimiento]],
[[arquitectura-frontend-malphasos]], [[deuda-tecnica-y-riesgos]].

## [2026-10-11] ingest | clientes, sedes, personas y catálogo: la segunda fase, completa

Las cinco maquetas nuevas, aprobadas por el usuario el mismo día, construidas en tres tandas:

- **Clientes, ficha de cliente y sede** (`45ccb1a8`, `6ead9ccc`): dos resúmenes nuevos, uno por módulo,
  sumados en el frontend. «Nueva orden aquí» lleva al alta con cliente y sede puestos.
- **Personas** (`62da8e9c`): un solo «Registrar persona», filtros con conteos y una columna de cliente.
  No tenía prueba propia; ahora la tiene.
- **Catálogo** (`c4247c8a`, `811225b1`): pestañas con conteos y los tipos como tabla, con su protocolo
  y sus modelos. De paso, `.tabla` posicionada: ninguna tabla desborda ya en un teléfono.

Backend **1140** sobre `c4247c8a`, 82 clases; frontend **572** sobre `811225b1`, 50 archivos.

**Tocadas**: [[hoja-de-ruta-producto]], [[arquitectura-frontend-malphasos]],
[[dominio-equipo-mantenimiento]], [[decisiones-tecnicas-malphasos]].

## [2026-10-16] ingest | la primera versión funcional: órdenes y reportes por tipo de servicio

Las seis tandas del plan del 2026-10-14, construidas entre ese día y el 16, todas en `main`:
ejecutar exige reportes cerrados (`31fada11`), el correctivo (`ab42378d`, `V24`), el catálogo de
equipos patrón (`b8ae22e3`, `V25`), la tolerancia (`f73563e7`, `V26`), el patrón y la conformidad en el
reporte (`d2d69f95`, `V27`) y el listado de órdenes sobre una maqueta aprobada el 16 (`a29beeea`).

**Lo que cambió de sitio**: la regla de conformidad se escribió en el tipo de equipo y se retiró una
tanda después, porque el reporte copia la tolerancia en cada lectura y tiene que calcular con la copia.

**Afirmaciones que resultaron falsas y se corrigieron**:

- «El vencimiento de calibración no tiene columna» —en [[esquema-bd-malphasos]],
  [[dominio-equipo-mantenimiento]], [[hoja-de-ruta-producto]] y el `CONVENCIONES.md` de la raíz—: falso
  desde `V25`, porque RF-40 y RF-41 hablan de los equipos patrón. **La segunda tanda de `equipment` está
  completa**; lo que falta para las alertas es quién vigile la fecha.
- «MalphasOS tiene 26 tablas», en la cabecera del esquema: falso desde `V12` y sobrevivió seis recuentos.
- «27 tablas y cinco índices parciales», en el `CONVENCIONES.md` y en el índice: caducado desde `V21`.
- «No hay protocolos», en [[dominio-reporte-servicio]]: falso desde el 2026-10-10.
- La fila del frontend de [[hoja-de-ruta-producto]] decía 409 pruebas «medidas el 2026-10-03».

**Encontrado al recontar el esquema**: las dos columnas de `V24` no llevan el `CHECK` de «no en blanco»
de sus cuatro hermanas. Anotado como deuda.

**Cifras**, recalculadas: esquema en `V27` con **31** tablas, 43 foráneas, 54 `CHECK` y 8 índices
parciales; el guion de columnas da 180 dibujadas, todas existentes. Backend **1219** sobre `c005aca7`,
87 clases; frontend **630** sobre `da7d7ded`. Deuda propia **87 filas, 51 abiertas**: cuatro nuevas,
ninguna cerrada. **El marcador de requisitos no se mueve**: 21, porque ningún RF describe estos
formatos; RF-40 cumple uno de sus tres criterios y sigue previsto.

**Tocadas**: [[esquema-bd-malphasos]], [[dominio-reporte-servicio]], [[dominio-orden-trabajo]],
[[dominio-equipo-mantenimiento]], [[hoja-de-ruta-producto]], [[decisiones-tecnicas-malphasos]],
[[deuda-tecnica-y-riesgos]], el índice y el `CONVENCIONES.md` de la raíz.

## [2026-10-16] ingest | el formato del reporte que la empresa ya entrega

Seis tandas el mismo día, todas en `main`, sobre cuatro informes reales que el usuario aportó y que **no
se versionan** —llevan datos personales de un cliente real—: el número de seis caracteres (`d9253ac3`,
`V28`), la ficha del patrón (`e12dfb0d`, `V29`), varios patrones por verificación (`e913c2e3`, `V30`),
el ingreso y la entrega (`d3644bc6`, `V31`), el formato en el tipo de equipo (`9af749da`, `V32`) y el
documento imprimible con la gráfica de error (`b873c538`).

**Lo que cambió de sitio**: el patrón de `V27`, que vivía en el reporte, se reparte en `V30` entre las
verificaciones con lecturas. Es la tercera migración que mueve datos, tras `V10` y `V15`.

**Afirmaciones que resultaron falsas y se corrigieron**:

- «Un `CHECK` de todo o nada» sobre el patrón de `reporte_servicio`, en [[esquema-bd-malphasos]]: falso
  desde `V30`, que se llevó las columnas.
- «El reporte copia el patrón» y «con lecturas, un patrón», en [[dominio-reporte-servicio]]: ahora son
  varios por cada verificación medida. Se dejaron los párrafos con la corrección delante.

**Encontrado construyendo**: la consulta de la hoja de vida salía con el identificador vacío
—`client-equipments//life-sheet`— y nada fallaba salvo un error de CORS en la consola. Corregido en
`ac44e406`.

**Cifras**, recalculadas: esquema en `V32` con **33** tablas, 46 foráneas (4 compuestas), 68 `CHECK` y
9 índices parciales; el guion de columnas da 211 dibujadas, todas existentes. Backend **1278** en 89
clases sobre `b873c538`, cero fallos; frontend **689** sobre `3ddfc3a1`.
Deuda propia **93 filas, 57 abiertas**: seis nuevas, ninguna cerrada, y dos de ellas son preguntas al
usuario. **El marcador de requisitos no se mueve**: 21, porque RF-17 pide el PDF firmado.

**Tocadas**: [[esquema-bd-malphasos]], [[dominio-reporte-servicio]], [[dominio-equipo-mantenimiento]],
[[hoja-de-ruta-producto]], [[decisiones-tecnicas-malphasos]], [[deuda-tecnica-y-riesgos]], el índice y
el `CONVENCIONES.md` de la raíz.

## [2026-10-16] query | el diseño único del informe, decidido

El usuario revisó el informe construido con todas las preguntas abiertas delante y decidió en cuatro
rondas: **los formatos `MPx` se retiran** —un solo «Informe de mantenimiento», con secciones según los
datos—, la garantía es una marca del correctivo, el resultado se imprime como Apto o No apto, cerrar
exige el ingreso, la orden lleva número, el informe se congela al cerrar y el código interno del patrón
es único. Y **ningún dato de Bolívar Bioingeniería se queda en el código**: MalphasOS es un producto
aparte y va a ser de código abierto. Siete tandas, en [[hoja-de-ruta-producto]].

**Afirmación falsa, corregida**: «los cuatro informes son `MP0` y `MP2`», en [[dominio-reporte-servicio]]
y en [[deuda-tecnica-y-riesgos]]. La balanza es `MP1`; se leyó mal el primer día y se encontró al
releerlos para preparar las preguntas.

Deuda propia **94 filas, 58 abiertas**: entra una —los datos de la empresa en el código— y cuatro
quedan decididas, sin cerrarse hasta construirlas.

**Tocadas**: [[hoja-de-ruta-producto]], [[dominio-reporte-servicio]], [[deuda-tecnica-y-riesgos]],
[[decisiones-tecnicas-malphasos]], el `CONVENCIONES.md` de la raíz.

## [2026-10-17] query | la versión 1.0.0, decidida

El usuario pidió cerrar lo necesario para la 1.0.0 y empezar producción. Revisado el despliegue antes
de preguntar, **no está listo**: `localhost` compilado en el frontend, Keycloak en `start-dev` con el
realm de desarrollo, sin HTTPS, sin respaldo y con RabbitMQ sin ningún uso. Decidió en dos rondas: un
compose de producción genérico con Caddy, `pg_dump` diario, y **la firma digital dentro** —la del
ingeniero guardada en su cuenta, la de quien recibe en pantalla y también después de cerrar, replicada
como pide RF-21, y el PDF generado en el servidor—. **Eso deja sin efecto «tres líneas a mano»**, de la
víspera; queda anotado en su fila. Ocho tandas, en [[hoja-de-ruta-producto]].

Antes, ese mismo día: mergeadas la garantía y el número de la orden (`6d7d11e2`) y **cerrar exige el
ingreso** (`6ab3030b`). Backend **1295** en 91 clases y frontend **702**, medidos sobre la rama de esa
última antes del merge.

**Tocadas**: [[hoja-de-ruta-producto]].

## [2026-10-17] ingest | la empresa, editable por un administrador

Pedido por el usuario tras el plan de la 1.0.0: la política de garantía y el resto del membrete se
editan desde la aplicación, logo incluido, y `config/empresa.yaml` queda para sembrar el primer arranque.
Módulo nuevo, `company` —el séptimo—, con `V36`: una sola fila, sin borrado lógico, el logo en `bytea` con
su tipo deducido de los bytes. Dos autoridades nuevas, `company.read` y `company.write`: el catálogo pasa
de **19 a 21** y el vocabulario de **22 a 24**.

**Dos defectos encontrados antes del merge, los dos por una prueba y no por leer el código.** El `CHECK`
del logo caía otra vez en la trampa de `V9`: con el tipo nulo, el `IN` daba `NULL` y dejaba pasar un logo
sin tipo. Y en la pantalla, el aviso «Datos guardados» se borraba con la recarga que sigue a guardar:
la prueba no lo veía porque su recarga devolvía los datos viejos, idénticos a la caché.

Backend **1343** en 98 clases y frontend **714**, medidos en la rama.

**Tocadas**: [[hoja-de-ruta-producto]].


## [2026-10-17] ingest | la firma del ingeniero, en su cuenta

Tanda 4 de la 1.0.0. `V38` crea `firma_persona` —un PNG de hasta 256 KB por persona— y renombra el
almacén de imágenes de `V37` a `imagen_documento`, porque guarda ya logos y firmas, cada versión una vez
por su huella. La firma se lee y se guarda en `/persons/me/signature`, sin identificador en la ruta: la
persona sale del `sub` del token. El informe la congela al cerrar como al logo. En el frontend, el lienzo
de firma es pieza común —la tanda 5 lo reutiliza para quien recibe— y «Mi firma» cuelga del pie de la
barra para quien tiene `report.write`.

**Un hallazgo en vivo**: `dev.admin`, como el SuperUsuario, se crea a mano en Keycloak y no tiene fila
en `persona`, así que no puede tener firma. La pantalla lo explica en vez de decir «esa persona no
existe». Lo que no se probó en vivo es guardar con éxito, porque no había una cuenta de ingeniero sin
cambiarle la contraseña; lo cubren las pruebas contra PostgreSQL y las de REST con token.

Backend **1385** en 106 clases y frontend **732**, medidos en la rama.

**Tocadas**: [[hoja-de-ruta-producto]].

## [2026-10-17] ingest | la firma de quien recibe, y su réplica a la orden

Tanda 5 de la 1.0.0: RF-18 y RF-21. `V39` añade a `reporte_servicio` la huella de la firma de quien
recibe —con foránea a `imagen_documento`, de modo que la réplica a veinte reportes guarda la imagen una
vez— y cuándo firmó, con un `CHECK` que exige el nombre: una firma sin nombre no dice quién firmó.

**La firma es lo único que se añade a un reporte cerrado**, y por eso `signReceipt` no pasa por
`exigirModificable` y trae quién firma: un cerrado ya no admite `recordHandover`. Una vez firmado no
cambia nada de la entrega. Con la casilla, la misma firma va a los reportes **activos** de la orden que
no la tengan, abiertos o cerrados; si el pedido ya estaba firmado falla aunque se marque, porque quien
firma cree estar firmando ese. En la pantalla, el bloque «A quién se entrega» reutiliza el lienzo de la
tanda 4, y en un cerrado sin firma deja escribir el nombre para firmar, pero no guardar la entrega.

**Dos hallazgos antes de commitear, los dos por una prueba.** La casilla era un `boolean` primitivo y
Jackson rechazaba el cuerpo que la omitía: la prueba de «sin nombre» devolvía 400 por eso y no por el
nombre. Ahora es opcional. Y la prueba de la ficha que exige que quien solo lee no vea ninguna escritura
cazó que el lienzo se ofrecía con `report.read`; la entrega recibe ahora `puedeFirmar`.

En vivo, sobre la base de desarrollo: firmar sin dibujar no envía nada; con trazo y la casilla, `200`,
un PNG de 10,9 KB, el reporte retirado de la misma orden se quedó sin firma y el informe la lleva en la
línea de quien recibe. **Se revirtió después por SQL**: la base de desarrollo solo tiene un reporte activo
por orden, así que la réplica a varios la cubren las pruebas del servicio y no se vio en vivo.

Backend **1413** en 107 clases y frontend **744**, medidos en la rama. Mutaciones: 17 en el backend y
13 en el frontend, todas muertas; una sobrevivía —firmar no recargaba los reportes de la orden sin que
nada lo notara— hasta escribir su prueba.

**Tocadas**: [[hoja-de-ruta-producto]].

## [2026-10-17] ingest | el informe en PDF, en el servidor

Tanda 6 de la 1.0.0: RF-17. El informe se compone en el backend —`ReportSheetComposer` traduce el informe
congelado y el reporte a una hoja ya dicha como en el papel— y lo pinta `templates/informe.html` con
Thymeleaf; **Gotenberg** lo convierte, en el compose, sin puertos publicados. `GET /reports/{id}/pdf` lo
sirve en línea con su nombre, con el mismo alcance que el reporte; un borrador sale marcado. La pantalla
`/reportes/:id/documento` muestra ese PDF y lo exporta. **La plantilla de Angular, su hoja de estilos y la
gráfica se retiraron**, y sus casos de prueba se portaron al backend: el diseño vive en un solo sitio.

**Tres hallazgos antes de commitear.** Uno solo en el navegador: el botón descargaba «informe.pdf»,
porque el navegador oculta `Content-Disposition` entre orígenes si el CORS no la expone, y el simulador
HTTP de las pruebas no aplica CORS. Es la misma familia que el CORS que faltaba el 2026-09-26. Otro por
una mutación: el `replace(".", "")` de la fecha corta era código muerto —Java ya abrevia «oct» sin punto
en es-CO—. Y Spring Boot 4 ya no autoconfigura `RestClient.Builder`: el adaptador construye el suyo, con
plazos.

**Y una lección sobre el arnés de mutaciones.** Una espera en segundo plano buscaba «FIN» en la salida y
casó con «FINALIZADO»: creyó terminada una tanda que seguía, y se lanzó otra sobre el mismo `target/`.
Las dos se pisaron, una mutación quedó aplicada en el código con su copia de seguridad también mutada, y
**el `cmp` contra la copia no lo detectó**, porque comparaba dos archivos igual de rotos. Se encontró
comprobando cada línea mutada a mano, y se repitió todo lo contaminado en primer plano. Dos reglas: una
espera tiene que casar con una marca que no pueda aparecer en otra parte, y **dos tandas no comparten
`target/` nunca**.

Backend **1465** en 112 clases y frontend **710** —salen las pruebas del documento de Angular y entran
las del visor—, medidos en la rama. Mutaciones: 37 en el backend, más las de la garantía en blanco y el
CORS; mueren todas salvo dos equivalentes, anotadas en el código —el `double` del eje sin tolerancia y
`preferCssPageSize`, cuyo valor por defecto en Gotenberg también es carta—. Dos sobrevivían de verdad
hasta escribir su prueba: el orden de las medidas y la garantía en blanco. En el frontend, 8 de 8.

**Tocadas**: [[hoja-de-ruta-producto]], [[dockerfile-y-contenedores]].

## [2026-10-17] ingest | producción

Tanda 7 de la 1.0.0. **RabbitMQ fuera**: ninguna clase lo usaba. **El frontend se configura al
arrancar**: lee `/config.json` antes de importar nada —la condición del token y Keycloak leen las
direcciones al importarse—, y su contenedor lo escribe desde variables de entorno; sin él, la página lo
dice en vez de quedarse en blanco. **`docker-compose.prod.yaml`**: un solo dominio detrás de Caddy, único
servicio con puertos, Keycloak en `start` bajo `/auth` con su consola bloqueada, un realm derivado del de
desarrollo sin usuarios ni secretos —Keycloak sustituye `${...}` al importar, y se comprobó que el secreto
del backend coincide con el del entorno—, el backend con la seguridad encendida y sin Swagger, y un
respaldo diario con `pg_dump`. Con `DESPLIEGUE.md` y dos guiones: el del primer SuperUsuario y el de
restaurar.

**Tres defectos, los tres al ejecutar y ninguno al leer.** El realm versionado tenía desde el 2026-09-13
un identificador de rol de 38 caracteres: **una instalación desde cero no habría arrancado**, y en
desarrollo no se veía porque el import se salta un realm que ya existe. El respaldo diario y uno pedido a
mano coincidieron en el mismo minuto, y como el nombre llegaba solo a los minutos, el segundo acabó
**dentro** del primero: ahora va hasta el segundo, con un cerrojo, y una carpeta `.parcial` ya no cuenta
como el respaldo del día. Y la URL de retorno tras cerrar sesión era otra referencia a `localhost` que el
guion del realm cazó al negarse a escribir un realm que la tuviera.

**Probado levantando producción entera en esta máquina con `localhost`**, siguiendo la guía al pie de la
letra desde cero: HTTPS con el certificado de Caddy, el SuperUsuario creado con su guion y obligado a
cambiar la contraseña temporal, un alta de ingeniero que crea su cuenta en Keycloak con el secreto
sustituido, el PDF de un informe, y **un respaldo restaurado de ida y vuelta**: con datos de desarrollo,
las 37 tablas idénticas al origen; de vuelta al respaldo anterior, idénticas a él.

Backend **1465** en 112 clases y frontend **714**, medidos en la rama. Mutaciones del cargador de la
configuración: 5 de 5.

**Tocadas**: [[hoja-de-ruta-producto]], [[docker-compose]].

## [2026-10-17] ingest | la versión 1.0.0

Tanda 8: las versiones a `1.0.0` —el backend, el frontend y el tema—, un `CHANGELOG.md` con lo que trae y
lo que no, y la pasada de los dos wikis y de la ERS. **El marcador sube de 21 a 24 de 31** con RF-17,
RF-18 y RF-21, recontado criterio por criterio, y **la ERS se puso al día**: sus marcas decían ocho
implementados, los de su primera revisión del 2 de septiembre. Ver el log de `Documentation/wiki/`.

**Medido sobre `3ed5418e`**, el merge de producción, borrando los informes antes: backend **1465** en
112 clases y frontend **714** en 59 archivos, todo en verde. La deuda propia, con su receta: **95 filas,
43 tachadas, 52 abiertas** —la 1.0.0 cerró siete y abrió una—.

**Y el repaso de la deuda destapó una regresión de la tanda 6.** La fila «la página 2 del reporte no sabe
partirse» decía que con muchas lecturas el navegador seguía en una tercera hoja. Al llevar el informe al
servidor, la hoja quedó con altura fija y `overflow: hidden`: **lo que no cabía se recortaba del PDF sin
avisar**. Una prueba con sesenta lecturas contra Gotenberg daba dos hojas —la mitad de las lecturas,
fuera— y falló contra ese código; con altura mínima da tres. Ninguna prueba lo veía porque los informes
de prueba caben en dos hojas: **un cambio de `min-height` a `height` es justo la clase de diferencia que
una prueba de contenido no ve y una de páginas sí**.

**El tag `v1.0.0` no se ha puesto**: lo pone el usuario.

**Tocadas**: [[hoja-de-ruta-producto]], [[deuda-tecnica-y-riesgos]], [[index]]; y el `CONVENCIONES.md` de
la raíz —el estado, las migraciones hasta `V39`, las cifras, el módulo `company`, que faltaba en su tabla—.

## [2026-10-17] ingest | el representante de cliente, nombrado desde la pantalla

Revisando antes del tag, el usuario preguntó si ya había un usuario de cliente que viera solo lo suyo.
En el servidor sí, desde el 2026-10-04; en la pantalla **no se podía nombrar a nadie representante de
un cliente**, así que una cuenta de cliente creada desde la aplicación entraba y no veía nada. Se cerró
en el frontend sin tocar el backend: la ficha del cliente nombra y retira, y el alta de representante
entrada desde ella llega con `?cliente=` y lo nombra al terminar. Nueve pruebas, diez mutaciones
muertas, y verificado en vivo con un representante y un cliente inventados, borrados después.

**Y apareció otro defecto al probar**: el alta de una persona responde 500 si el cuerpo no trae
`phonePersonList`, que el contrato declara opcional. El frontend manda siempre la lista y no lo paga;
queda abierto en su propia fila.

**Tocadas**: [[filtrado-por-dueno]] —con una sección corregida: daba el filtrado por construido sin
decir que nadie podía nombrar al representante—, [[deuda-tecnica-y-riesgos]] —97 filas, 44 tachadas,
53 abiertas—, [[index]] y el `CONVENCIONES.md` de la raíz.

## [2026-10-17] ingest | el alta de una persona sin listas de contacto

Cerrado el 500 que apareció al probar el representante: las altas recorrían correos y teléfonos sin
mirar si venían, y el contrato los declara opcionales. **Valía para las dos puertas**, no solo para la
de cuenta: el mapper generado pone nulo encima de la lista vacía por defecto de `Person`. Se arregló en
`PersonService`, donde convergen los tres caminos de alta, con tres pruebas vistas fallar contra el
código viejo. Batería completa: **1469** en 112 clases, cero fallos —1465 + 3, y una del informe de
sesenta lecturas que entró en la tanda 8, después de la medición anterior—. En vivo, 201, 201 y 400.

**Tocadas**: [[deuda-tecnica-y-riesgos]] —97 filas, 45 tachadas, 52 abiertas—, [[filtrado-por-dueno]]
y el `CONVENCIONES.md` de la raíz.

## [2026-10-17] ingest | la ventana de la sesión, con la firma dentro

El nombre al pie de la barra abre una ventana con los datos de quien tiene la sesión, su firma digital y
cerrar sesión, sobre un diseño que el usuario aprobó en un lienzo de tres pantallas. «Mi firma» deja de
ser página —`/mi-firma` redirige al inicio— y entra `GET /persons/me`, porque un representante no
podía leer su propia ficha. Diez mutaciones sobre la ventana y el armazón, diez muertas; frontend
**733**, backend **1472** en 113 clases.

**Y al probarlo en vivo apareció que el Keycloak de desarrollo llevaba semanas incompleto**: le
faltaban 7 de los 24 roles del API, y los ingenieros no podían cerrar reportes. Es la deuda de
`IGNORE_EXISTING`, anotada desde el 2026-09-28, cobrando más de lo que se creía; se alineó a mano.

**Tocadas**: [[decisiones-tecnicas-malphasos]], [[arquitectura-frontend-malphasos]],
[[deuda-tecnica-y-riesgos]] —sin filas nuevas: se amplió la de `IGNORE_EXISTING`— y el
`CONVENCIONES.md` de la raíz.

## [2026-10-17] ingest | el correo de la cuenta

Primera tanda de las cinco decididas antes del tag para el acceso: el correo de la cuenta. `V40` marca
uno de los correos de la ficha como el de Keycloak; cambiarlo, corregirlo o intentar retirarlo se
comporta como debe, y las fichas anteriores las concilia el arranque. En desarrollo marcó la del
ingeniero con cuenta y dejó dicho en el log la de una persona con acceso y sin cuenta.

**Dos correcciones del wiki por el camino**: «una restricción no admite `WHERE`» era falso para las de
exclusión, que además se pueden diferir —es lo que usa `V40`—; y el diagrama del esquema dibujaba una
columna que `V33` quitó el día anterior, que el guion de la nota cazó al volver a pasarlo. **Y una
prueba que no probaba**: la del cambio de principal pasaba sin el diferido hasta poner el correo nuevo
delante en la lista. Once mutaciones en el backend y seis en el frontend, todas muertas; backend
**1500** en 114 clases, frontend **738**.

**Tocadas**: [[esquema-bd-malphasos]], [[decisiones-tecnicas-malphasos]], [[deuda-tecnica-y-riesgos]] y
el `CONVENCIONES.md` de la raíz.

## [2026-10-17] ingest | la cuenta no se edita por fuera de la aplicación

Segunda tanda del acceso. El perfil de usuario del realm deja editar usuario, correo, nombre y apellido
solo al administrador, de modo que la consola de cuenta de Keycloak ya no puede desincronizar la ficha.
Versionado en el realm, derivado al de producción, **probado importándolo en un Keycloak desechable** y
aplicado al de desarrollo con `kcadm`. En vivo: el usuario recibe `read-only`; la aplicación sigue
cambiando correo y nombre. Ver [[decisiones-tecnicas-malphasos]].

## [2026-10-17] ingest | contraseñas sin servidor de correo

Tercera tanda del acceso. «Cambiar contraseña» en la ventana de la sesión —la acción `UPDATE_PASSWORD`
de Keycloak— y «Restablecer contraseña» en la ficha de la persona, que pone una temporal con la misma
escalera que editarla. Comprobado en vivo que la temporal obliga a cambiarla y que la página sale con
el tema. La política del realm pide 12 caracteres y el alta exigía 8: alineado. Seis mutaciones en el
backend —incluida cambiar la guarda de la escalera por una autoridad suelta— y siete en el frontend,
todas muertas; backend **1512** en 114 clases, frontend **746**.

**Abierta una deuda**: la contraseña inicial de un alta es definitiva y la sabe quien la puso.
[[deuda-tecnica-y-riesgos]] queda en **98 filas, 45 tachadas, 53 abiertas**. La recuperación por correo
queda fuera, decidido por el usuario.

## [2026-10-17] ingest | la hoja de vida impresa no se parecía a la pantalla

El usuario lo vio y era cierto: la hoja 1 no cabía en una carta —medía 1166 px de alto—, la pantalla no
lo delataba porque la hoja crece, y el PDF salía con una página casi en blanco. El protocolo y el cuidado
pasan a la hoja 2, decidido por el usuario, y las páginas de continuación conservan su margen.
Comprobado con Chromium sin ventana, comparando la captura con el PDF, también con un protocolo y un
historial largos. Ver [[hoja-de-vida-formato-impreso]]; [[deuda-tecnica-y-riesgos]] queda en **99 filas,
45 tachadas, 54 abiertas**.

## [2026-10-18] ingest | la contraseña del alta, temporal

Cerrada la deuda que dejaron las contraseñas: quien daba de alta a alguien elegía una contraseña
definitiva y la seguía sabiendo. Decidido por el usuario, toda contraseña que pone el backend es ahora
temporal, y en vivo una cuenta nueva va a cambiarla antes de entrar. Una mutación —volverla definitiva—
tumba dos pruebas. Backend **1513** en 114 clases, frontend **747**; [[deuda-tecnica-y-riesgos]] queda en
**99 filas, 46 tachadas, 53 abiertas**.

## [2026-10-18] ingest | la hoja de vida, en PDF del servidor

La impresión desde el navegador seguía saliendo distinta de la pantalla, y el usuario pidió que la hoja
de vida saliera directamente a PDF, como el informe. Plantilla en el servidor, Gotenberg, un pie
numerado de verdad y la pantalla como visor con «Exportar PDF». Por el camino, el cliente de Gotenberg
pasó a `shared`, y apareció que la hoja de vida y el historial de un equipo inexistente respondían 500.
Once mutaciones en el backend —una sobrevivió por ser equivalente y se quitó la línea— y seis en el
frontend. Backend **1540** en 118 clases, frontend **725**: bajan porque las pruebas de lo que imprime la
hoja pasaron al servidor.

**Tocadas**: [[hoja-de-vida-formato-impreso]], [[decisiones-tecnicas-malphasos]], [[deuda-tecnica-y-riesgos]]
—100 filas, 48 tachadas, 52 abiertas— y el `CONVENCIONES.md` de la raíz.


## [2026-10-26] ingest | El alta de una persona elige su cliente

El usuario pidió elegir, sin obligar, a qué cliente pertenece un representante o un encargado al
registrarlo desde «Personas». El representante elige el cliente y se le nombra al crearlo, como ya
hacía el alta entrada desde la ficha del cliente. **El encargado no cuelga del cliente** —responde por
una sede o por un área—, así que elige cliente, sede y, si quiere, área; decidido por el usuario entre
tres caminos, el de «solo el cliente» exigía cambiar el modelo. Con sede, el alta va por
`POST /managers`, que crea y asigna en una operación: por eso entonces el correo pasa a obligatorio.
Cada selector solo se ofrece a quien puede usarlo —`client.write` para nombrar, `engineer.assign` para
asignar—. Nueve mutaciones, nueve muertas.

**Y el representante, además encargado.** El check «También es encargado de un cliente» solo ponía la
segunda función en la ficha: no ponía a nadie al frente de nada, y decía «de un cliente» cuando un
encargado responde por una sede o un área. En el representante lo sustituye una sede opcional del
cliente elegido; elegida la sede, hay que decir si es toda o un área —también en el encargado, donde
antes «toda la sede» se suponía—. Son tres llamadas sin transacción —alta, nombramiento y
`POST /managers/assignments`, que ninguna pantalla usaba—, y si la última falla se ofrece reintentar
solo esa. El ingeniero y el administrador conservan el check. Ocho mutaciones más, ocho muertas, y una
sobrevivió primero: la prueba de «otro cliente olvida la sede» volvía al vacío, donde la sede vieja no
se ve aunque siga puesta; ahora cambia a otro cliente.

**Y el cliente, en el buscador.** El desplegable de cliente de las dos altas pasó a `app-buscador`, que
predice sobre la razón social. Al hacerlo apareció que el buscador **no rechazaba** un texto inventado
en un campo opcional —lo dejaba vacío y el formulario se guardaba—, contra lo que decía
[[sistema-de-diseno-malphasos]]: corregido allí, y el campo puede ahora validarse a sí mismo, por
campo. Cinco mutaciones; sobrevivió `distinctUntilChanged`, y con razón: ninguna prueba volvía a elegir
el mismo cliente. Ahora una lo hace. Frontend **748**.

**Queda por planear**: que un encargado responda por varias sedes o áreas, que el usuario confirmó que
pasa. Hoy la llave primaria de `encargado` es la de la persona, así que no cabe.

Por el camino, una representante de los datos de desarrollo sin cuenta en Keycloak respondía 404 a la
contraseña temporal, con un mensaje que suponía un borrado: el mensaje ahora solo dice que no hay
cuenta, y la ficha huérfana se retiró en la base de desarrollo.

**Tocadas**: [[sistema-de-diseno-malphasos]], el `CONVENCIONES.md` de la raíz y `CHANGELOG.md`.

## [2026-10-26] ingest | Lo que ve la cuenta de un cliente

El usuario entró con la cuenta de un representante y pidió quitarle tres cosas. **El catálogo**: el menú
lo ofrecía con `equipment.read`, que el representante tiene para ver sus equipos y su hoja de vida.
Ahora el destino exige `equipment.write`, la autoridad de quien lo administra; el API lo sigue
sirviendo con `equipment.read`, porque los nombres de tipo, marca y modelo de sus equipos salen de ahí.
**«Nuevo cliente»**, que se ofrecía a todos y el servidor rechazaba sin `client.write`. Y **la lista
vacía**, que le decía «empiece dando de alta el primero»: sin `client.write` una lista vacía no es que
no haya clientes, es que no le han asignado ninguno, y eso dice ahora. Tres mutaciones, tres muertas.
Frontend **750**.

**Queda visto y sin tocar**: la ficha del cliente le ofrece «Editar» y «Retirar» y añadir correos y
teléfonos, sin mirar `client.write`.

**Tocadas**: el `CONVENCIONES.md` de la raíz y `CHANGELOG.md`.

## [2026-10-26] ingest | Qué falta para empezar una orden

Pulsar «Iniciar trabajo» en una orden sin ingeniero respondía «el estado de la orden no permite esa
acción; una orden se inicia estando creada» —a una orden creada—. Sin ingeniero y sin equipos
compartían el 409 de estado, `ERR_WORK_ORDER_003`. Ahora tienen excepción y código propios, 010 y 011,
y la pantalla dice qué asignar. Cuatro mutaciones, cuatro muertas; dos de ellas se repitieron porque la
primera versión duplicaba un manejador y habría matado la prueba por el arranque del contexto, no por
la regla. Backend **1542** en 118 clases, frontend **752**.

**Tocadas**: [[dominio-orden-trabajo]], el `CONVENCIONES.md` de la raíz y `CHANGELOG.md`.

## [2026-10-26] ingest | Las fichas del cliente y la sede, de solo lectura para quien no las edita

Lo que la entrada de «lo que ve la cuenta de un cliente» dejó visto y sin tocar. La ficha ofrecía a
cualquiera «Editar», «Retirar», «Nueva sede» y quitar y añadir correos y teléfonos; ahora cada cosa
pide la autoridad que el servidor exige —`client.write` para editar, abrir sedes y el contacto,
`client.delete` para retirar— y, sin `client.write`, una ficha sin sedes ya no le pide al lector que
abra la primera. Tres mutaciones, tres muertas.

**Y la ficha de la sede, que tenía la misma forma**: «Editar» y «Cerrar sede» piden ahora
`client.write` —las sedes no tienen autoridad propia—, y renombrar, cerrar y añadir áreas,
`service-area.write`, que es la que el servidor exige a las áreas. Sin ella, una sede cerrada tampoco
explica que no se pueden abrir áreas: no podría de todos modos. Ocho mutaciones, ocho muertas.
Frontend **760**.

**Tocadas**: el `CONVENCIONES.md` de la raíz y `CHANGELOG.md`.

## [2026-10-27] ingest | Un encargado con varias sedes y áreas (V41)

Planeado desde la base de datos con diagramas PlantUML que el usuario revisó —en
`Documentation/DatabaseDesign/V41-encargados/`— y construido el mismo día. `encargado`, con la persona
como llave, se parte en `encargado_sede` y `encargado_area`, con llave compuesta; el agregado `Manager`
pasa a ser la persona con sus asignaciones; el servicio comprueba que todas las activas sean del mismo
cliente; el API suma asignaciones por `POST /managers/assignments`, releva de cada una en su sub-recurso
y **retira el traslado**. Cuatro pantallas leían la forma vieja de la respuesta y se adaptaron.

**La primera prueba que migra hasta una versión**: `ManagerAssignmentsMigrationTest` lleva un esquema
aparte hasta `V40`, siembra encargados y aplica `V41`. Antes eso se miraba a mano sobre la base de
desarrollo, que hoy no tiene ningún encargado.

Ocho mutaciones en el backend y siete en el frontend. Tres sobrevivieron o murieron mal y se corrigieron
las pruebas: una prueba de la regla del cliente fallaba por una sede sin estubar y no por la regla —la
lección de «estubar el camino que rechazaría», otra vez—, el reporte no tenía un encargado de otra sede,
y el listado de personas no tenía a nadie con dos cosas a cargo. Backend **1566** en 119 clases,
frontend **762**.

**Y [[esquema-bd-malphasos]] llevaba caducada desde `V36`**: decía 33 tablas sobre `V32` y que el
borrado lógico era universal. Recontada: 37 tablas, 49 foráneas, 77 `CHECK`, 10 parciales, y tres tablas
sin borrado lógico, con razón.

**Tocadas**: [[esquema-bd-malphasos]], [[decisiones-tecnicas-malphasos]], [[relacion-manager-persona]],
[[deuda-tecnica-y-riesgos]] —101 filas, 48 tachadas, 53 abiertas—, el `CONVENCIONES.md` de la raíz y
`CHANGELOG.md`.

## [2026-10-27] ingest | Asignar a un encargado ya registrado

La deuda que `V41` dejó abierta, cerrada unas horas después. La ficha de la sede tiene «Asignar a
alguien ya registrado»: ofrece a las personas activas que son encargadas —de tipo o como segunda
función— **cuyo cargo actual es todo de este cliente**, porque el servidor rechaza mezclarlos, y de cada
una solo lo que aún no tiene a cargo, sin áreas cerradas. Va por `POST /managers/assignments`. Exige
`engineer.assign` y `person.read`: sin leer personas no hay a quién elegir por su nombre. Siete
mutaciones, siete muertas. Frontend **769**; deuda **101, 49 y 52**.

Por el camino, el resumen de las sedes del cliente que la ficha pide ahora cuelga de la clave
`['sedes']`, y cerrar la sede la invalida: la prueba del cierre tuvo que responder también esa recarga,
porque la mutación espera a tenerla antes de navegar. Es la regla de `onSuccess` que ya está escrita.

**Tocadas**: [[deuda-tecnica-y-riesgos]], el `CONVENCIONES.md` de la raíz y `CHANGELOG.md`.

## [2026-10-27] ingest | El reporte, con menos pasos

Tres cosas que pidió el usuario probando un reporte. **La falla y el diagnóstico dejan de ser
obligatorios** para cerrar un correctivo: `finishCorrective()` desaparece y el servicio ya no consulta
la orden al cerrar; era una decisión de la sesión del 2026-10-14, anotada para que el usuario la
discutiera, y la discutió. **La recepción y la verificación se guardan solas**, al confirmar cada
cambio, en cola si hay otro en vuelo. Y **con patrón constante la casilla del patrón nace con el valor
del punto**: el usuario veía el punto y el patrón en blanco.

La primera versión del guardado en cola perdía el segundo cambio: dentro de `onSettled` la mutación de
TanStack todavía se da por pendiente, y la repetición se descartaba. Lo cazó la prueba de dos cambios
seguidos; el estado en vuelo es ahora propio. Diecisiete mutaciones: dieciséis muertas y una equivalente,
que se retiró —una guarda que el `??` ya hacía inalcanzable—. Backend **1561** —cinco pruebas menos, las
del cierre que ya no existe—, frontend **776**.

**Tocadas**: [[dominio-reporte-servicio]], [[decisiones-tecnicas-malphasos]], [[hoja-de-ruta-producto]],
el `CONVENCIONES.md` de la raíz y `CHANGELOG.md`.

## [2026-10-27] ingest | La entrega también se guarda sola

El usuario preguntó para qué servía «Guardar entrega»: registra quién recibe sin firmar, para cuando
firma en papel o se entrega después. Firmar ya manda los mismos datos, así que el botón era un paso de
más; se retiró como los de la recepción y la verificación. Se guarda al salir de cada campo si hay nombre,
y solo en un borrador sin firmar. Una prueba de la firma tuvo que responder el guardado que dispara
marcar la casilla de la orden —su `change` sube al formulario—, que en uso real ya habría ocurrido al
salir del nombre. Cinco mutaciones, cinco muertas. Frontend **779**.

**Tocadas**: [[dominio-reporte-servicio]], [[decisiones-tecnicas-malphasos]], el `CONVENCIONES.md` de la
raíz y `CHANGELOG.md`.

## [2026-10-27] ingest | Los equipos de la orden dicen qué son

Al elegir los equipos de una orden cada uno se ofrecía por su serie. El usuario pidió el tipo y la marca:
se sacan del listado que compone el servidor, `GET /client-equipments/overview` por identificadores, que
ya los trae —los equipos de un área solo traen el identificador de su modelo—. Sin `equipment.read` se
ofrecen por su serie, como antes.

**Y destapó un corte en silencio**: esa consulta por identificadores iba en una sola petición, y el
listado entrega como mucho cien por página. La ficha de una orden con más de cien equipos se quedaba sin
los datos de los que pasaban de cien. Ahora va en tandas de cien y junta las respuestas, con una prueba de
150. Cinco mutaciones, cinco muertas. Frontend **783**.

**Tocadas**: el `CONVENCIONES.md` de la raíz y `CHANGELOG.md`.

## [2026-10-27] fix | La tabla de verificación perdía lo escrito tras guardarse

El usuario vio que, al pasar de una fila a otra, el error y la conformidad de la siguiente dejaban de
calcularse, y propuso guardar solo al cerrar el reporte. Se reprodujo antes de decidir: no era el
guardado sino lo que viene después. La ficha recarga el reporte, la tabla se rehace, y rehacerla vaciaba
el `FormArray` y creaba grupos nuevos, mientras las casillas de la pantalla seguían atadas a los viejos.
Ahora reutiliza los que hay y solo cambia sus valores. Se conservó el guardado automático, decidido por
el usuario tras ver por qué. Dos pruebas nuevas —la del fallo y la de la tabla que encoge—, dos
mutaciones muertas; una sobrevivió primero porque ninguna prueba encogía la tabla. Frontend **785**.

**Tocadas**: [[dominio-reporte-servicio]] y el `CONVENCIONES.md` de la raíz.

## [2026-10-27] ingest | El listado de órdenes se ordena por cualquier columna

Pedido por el usuario. Cada cabecera es un botón: ordena por su columna y, la segunda vez, invierte el
sentido, con una flecha y `aria-sort`. Ascendente es lo esperable en cada una —la fecha de la más
antigua a la más reciente, los nombres de la A a la Z con «Sin asignar» al final, los reportes del menor
avance al mayor, el estado de lo que pide trabajo a lo anulado— y a igualdad desempata la fecha. Mientras
no se pulse nada rige el orden de antes, por fecha según el filtro. Se ordena en la pantalla porque la
lista ya está entera ahí, como sus filtros. Siete mutaciones, siete muertas. Frontend **791**.

**Tocadas**: el `CONVENCIONES.md` de la raíz y `CHANGELOG.md`.

## [2026-10-27] ingest | V42: índices, dueños obligatorios y tres nombres

Primera de las siete migraciones de la refactorización del esquema, decidida por el usuario sobre el
análisis de `Documentation/DatabaseDesign/`. No cambia el modelo: nueve índices cubren diez de las trece
foráneas que no tenían ninguno —las otras tres se quitan en migraciones siguientes—, el dueño de los
correos y teléfonos de una persona pasa a ser obligatorio —cierra una deuda abierta desde `V2`—, y
`orden_trabajo.k_identificador`, `reporte_servicio.t_finalizado` y `firma_persona.k_id_persona` pasan a
llamarse `k_id_ingeniero`, `f_finalizado` y `k_identificador`.

**Lo que conviene recordar**: el criterio de «foránea con índice» cuenta los índices parciales sobre las
filas activas, porque aquí nunca se borra una fila y el índice solo sirve para leer. Sin ese criterio
salían quince y no trece. Desde hoy lo exige `ForeignKeyIndexContractTest`, con las tres que se van como
excepciones con nombre y la obligación de que sigan existiendo: una excepción que ya no hace falta tiene
que salir de la lista. Y **las pruebas que vuelven a ejecutar `V13`, `V14` y `V18` sobre el esquema de hoy
se rompieron con los nombres nuevos**: traducen ahora lo justo, porque migrar un esquema aparte hasta su
versión no compensa para pruebas que desaparecen en `V48`. Tres mutaciones, las tres muertas.

Ver [[esquema-bd-malphasos]], [[deuda-tecnica-y-riesgos]] y [[hoja-de-ruta-producto]].

## [2026-10-27] ingest | V43: los teléfonos de la empresa en su tabla

Segunda migración de la refactorización. `empresa.t_telefonos`, la única columna con un arreglo del
esquema, pasa a `telefono_empresa`: **una lista de valores con llave (empresa, posición)**, sin
identificador ni borrado lógico, porque el formulario de la empresa la reescribe entera. Solo cambia la
persistencia —una `@ElementCollection` con `@OrderColumn`—, y el adaptador abre su transacción porque la
colección es perezosa: la convención aplicada antes de que doliera.

Lleva la segunda prueba del proyecto que migra un esquema aparte hasta la versión anterior, siembra y
aplica. Tres mutaciones —numerar desde 1, no recortar, quitar el `CHECK`—, las tres muertas.

**Dos correcciones de paso**: [[esquema-bd-malphasos]] **no dibujaba el módulo `company`** desde que
`empresa` entró con `V36`, el 2026-10-17, y ahora tiene su sección; y el plan de la refactorización se
renumeró: el `V43` que juntaba teléfonos, ciudad e imágenes de la empresa se partió en tres, y el plan
va de `V42` a `V50`. Ver [[hoja-de-ruta-producto]].

## [2026-10-27] ingest | V44: la ciudad de la empresa, del catálogo

Tercera migración de la refactorización y la primera que cambia el API y una pantalla: `empresa.n_ciudad`,
texto libre, pasa a `k_id_ciudad` con su foránea. **`company` depende ahora de `location`**, sin ciclo
porque `location` no depende de nadie. La empresa guarda el identificador, y quien imprime —la hoja de
vida en PDF, su API y el informe congelado— pide el nombre con `ServiceCompanyServicePort.cityName`. La
pantalla de la empresa usa el buscador de las sedes, opcional; el seeder busca por nombre la ciudad del
archivo de arranque y, si no casa con una, siembra sin ciudad y lo avisa en vez de no arrancar.

**La migración se detiene si la ciudad escrita no casa con una sola del catálogo**, con su nombre en el
mensaje: la decisión de `V10`. En desarrollo casó con Bogotá.

**Lo que conviene recordar**: una mutación sobrevivió —quitar la normalización de tildes del lado de la
empresa— porque la prueba escribía «bogota» sin tilde y esa rama no hacía falta. Se reescribió con
«  BOGOTÁ », de modo que cada normalización es necesaria, y murieron las cinco. Y una prueba de
persistencia suponía el catálogo sembrado, que otras clases vacían al terminar: pasaba sola y fallaba en la
batería. Ahora crea su ciudad, como el resto. Ver [[esquema-bd-malphasos]] y [[hoja-de-ruta-producto]].

## [2026-10-27] ingest | V45: el logo y las firmas, por huella

Cuarta migración de la refactorización. Había tres formas de guardar una imagen y queda una:
`empresa.b_logo` y `firma_persona.b_imagen` pasan a `imagen_documento`, una vez por versión, y sus filas
guardan la huella SHA-256. Ninguna imagen se borra al cambiarla: un informe congelado puede apuntarla.

**Antes hubo que mover el almacén**: `imagen_documento` y su puerto vivían en `report`, y `company` y
`person` no pueden depender de `report`, que ya depende de los dos. Pasó a `shared` con `git mv`, en un
commit propio y con la batería en verde antes de tocar nada más.

**Lo que conviene recordar**: la migración calcula la huella en SQL —`encode(sha256(...), 'hex')`— y el
código en Java, y si no coincidieran un logo ya congelado se guardaría dos veces y la empresa apuntaría a
una imagen que el código no encontraría. La prueba de la migración siembra ese logo en el almacén antes
de migrar y comprueba que queda uno. En desarrollo pasó justo eso: el logo ya estaba, y siguieron siendo
tres imágenes. Cuatro mutaciones, las cuatro muertas.

Y la nota del esquema **no dibujaba `firma_persona` ni `imagen_documento`** desde `V37` y `V38`: ahora
tiene las secciones de `person` con la firma y de `shared`. Ver [[esquema-bd-malphasos]].

## [2026-10-28] ingest | V46: sin segundo tipo de persona

Quinta migración de la refactorización. `persona.t_segundo_tipo_persona` solo podía ser `MANAGER` y
decía «además es encargado», algo que desde `V41` ya decían las asignaciones: dos fuentes que se
contradecían —en desarrollo, un representante marcado como encargado sin nada a cargo—. Sale la columna
y **es encargado quien tiene asignaciones**.

**Dos decisiones del usuario**, preguntadas antes de construir: solo **encargados y representantes del
cliente** pueden estar a cargo —`ManagerService.assign` lo comprueba con `ERR_CLIENT_011`, y hasta hoy
aceptaba a cualquiera, también a un ingeniero—, y en el listado y la ficha de personas **se ve por sus
asignaciones**. La ficha de la sede ofrece ahora a los representantes de ese cliente. El alta de un
ingeniero o un administrador pierde la casilla «También es encargado».

**Lo que conviene recordar**: la nota de órdenes de trabajo afirmaba que un ingeniero «por su segundo
tipo» podía ejecutar, y era código muerto desde el principio: el `CHECK` solo admitía `MANAGER`. Una
afirmación del wiki que describía el código sin mirar el esquema que lo hacía imposible. Corregida en
[[dominio-orden-trabajo]] y [[dominio-persona-identidad]]. Y **el arnés de mutaciones había desaparecido**
del directorio temporal con el cambio de día: se reescribió con su comprobación de que deja el árbol como
estaba. Nueve mutaciones, nueve muertas.

## [2026-10-28] ingest | V47: la orden llega a su cliente por la sede

Sexta migración de la refactorización. `orden_trabajo.k_id_cliente` dependía de la sede —tercera forma
normal— y una foránea compuesta (sede, cliente) impedía que se contradijeran. Salen la columna, las dos
foráneas que la usaban y la restricción única de `sede` que solo existía para la compuesta: las
compuestas del esquema pasan de **cuatro a tres**.

**El dominio y el API no cambian**: una orden sigue siendo de un cliente. La entidad lo lee de la sede con
un `@Formula`, de solo lectura, y las consultas derivadas por cliente siguen funcionando porque Hibernate
las traduce a la subconsulta. Que una orden nueva devuelva su cliente después del `merge` se comprobó con
las pruebas del adaptador, no se supuso; y una mutación del `@Formula` muere en cuatro.

**Lo que conviene recordar**: `ForeignKeyIndexContractTest` falló al quitar la foránea, como estaba
pensado —una excepción que ya no hace falta tiene que salir de su lista—, y es la primera vez que esa
regla de la prueba se ejerce. Y el plan se renumeró: el `V47` que juntaba la orden y la verificación se
partió en dos, y llega a `V51`. Ver [[esquema-bd-malphasos]] y [[hoja-de-ruta-producto]].

## [2026-10-28] ingest | V48: la verificación llega a su magnitud por la unidad

Séptima migración de la refactorización. `verificacion_tipo_equipo.k_id_magnitud` dependía de la unidad
—tercera forma normal— y la foránea compuesta (magnitud, unidad) impedía que se contradijeran. Salen la
columna, la compuesta, el índice único parcial «una magnitud activa por tipo» y la restricción única de
`unidad_medida` que solo servía a la compuesta; entra una foránea simple a la unidad con su índice. Las
compuestas pasan de **tres a dos**, y los índices únicos parciales de **diez a nueve**.

**La regla de una magnitud por tipo queda solo en el agregado**, `EquipmentType.exigirMagnitudesDistintas`,
que ya la imponía y tenía su prueba; una mutación que la apaga muere. Se puede confiar en él porque las
verificaciones se guardan siempre con su tipo, enteras: no hay camino que escriba una suelta.

**Lo que conviene recordar**: al quitar la magnitud de la entidad hice que el mapper construyera la unidad
con su magnitud entera, creyendo que el tipo recién guardado la leería de ahí. Una mutación que la dejaba
sin nombre **sobrevivió**, y no por falta de pruebas: el guardado hace `merge`, y lo que devuelve es la
unidad leída de la base. El cambio no hacía falta y se deshizo. Y dos correcciones de paso: `WorkOrderService`
seguía citando la foránea compuesta que `V47` quitó, y [[esquema-bd-malphasos]] listaba nueve índices
parciales cuando eran diez —faltaba el de `V35`—. Ver [[dominio-equipo-mantenimiento]] y
[[hoja-de-ruta-producto]].

## [2026-10-28] ingest | V49: la orden se congela al ejecutarse

Octava migración de la refactorización, y la primera de las que congelan en vez de normalizar. Al
ejecutar una orden, `WorkOrderDocumentComposer` compone su documento —cabecera, cliente, sede, ingeniero y
cada equipo con su área y el número de su reporte— y la ficha se lee de él desde entonces. Las órdenes ya
ejecutadas se congelan en SQL dentro de la propia migración, con el área del puente, y quedan como
tardías. Un `CHECK` exige el documento a toda ejecutada.

**Se partió el plan otra vez**: el `V49` previsto juntaba esto con quitar la tabla puente. Son `V49` y
`V50`, y el plan llega a `V52`. Al mirar el puente aparecieron **dos decisiones que el usuario tomó el
mismo día**: sustituir un reporte cerrado es un botón «Sustituir» que lo retira y abre su borrador en un
paso —sin el puente, hacerlo en dos dejaría el equipo fuera de la orden entre uno y otro—, y se puede
sustituir con la orden ya ejecutada sin que su documento cambie; la ficha lo avisa.

**Lo que conviene recordar**: el documento tiene dos autores, Java y el SQL de la migración, y la prueba
que los compara **ejecuta la sentencia leída del archivo de la migración**, no una copia. Encontró el sitio
donde los dos podían diferir sin que nadie lo viera —el orden de los equipos: por bytes o por idioma—, y
la primera versión de la prueba dejaba sobrevivir a «no ordenar» porque los equipos ya entraban en orden;
se invirtió el orden de inserción. Y una trampa nueva de las pruebas de migración: los triggers de `V19`
y `V20` buscan sus tablas sin esquema, así que sembrar el esquema de prueba exige una conexión con su
`search_path`, y esa conexión **hay que devolverla al pool como estaba**. Ver [[dominio-orden-trabajo]],
[[esquema-bd-malphasos]] y [[hoja-de-ruta-producto]].

## [2026-10-28] ingest | V50: sin tabla puente entre la orden y el equipo

Novena migración de la refactorización. `orden_trabajo_equipo` y `reporte_servicio` guardaban el mismo
hecho y podían contradecirse —en desarrollo, cinco equipos estaban en una orden sin reporte—; desde `V50`
**un equipo está en una orden si y solo si tiene en ella un reporte activo**. Añadir un equipo abre su
borrador, quitarlo lo retira, un cerrado se corrige con «Sustituir» en un solo paso, ejecutar exige que
ningún reporte activo siga en borrador y un equipo en una orden sin ejecutar no se traslada. La migración
dio su borrador a los cinco, con los pasos del protocolo los preventivos, y quitó la tabla: 37 tablas, 50
foráneas, una sola compuesta.

**Cuatro decisiones de detalle**, dentro de lo aprobado y escritas en el análisis: un cerrado no se
retira por su cuenta, el borrador no se escribe hasta que la orden empieza —lo comprueban las nueve
escrituras del reporte, y una prueba las recorre todas—, el traslado solo se frena si el área cambia, y el
borrador lo abre una pieza propia de `report`, `ServiceReportDrafts`.

**Lo que conviene recordar**: tres ciclos entre beans que el diseño tuvo que esquivar, y los tres por la
misma razón —quien contesta un puerto invertido no puede usar el servicio del módulo que pregunta—. Por eso
el borrador no lo abre el servicio de reportes, y el traslado se contesta con una consulta a la tabla de
reportes cruzada con la de órdenes, no preguntando al servicio de órdenes. Y la prueba gemela de `V49`
dejó de poder ejecutar la sentencia de su relleno, que lee el puente: ahora **aplica la migración de
verdad** sobre un esquema en `V48` con los mismos datos y los mismos identificadores que la base
principal, y compara. Al hacerlo apareció que otras pruebas borran países sembrados por `V7`, de modo
que un código ISO libre en una base no lo está en la otra. 27 mutaciones del backend y 13 del frontend,
todas muertas; dos de ellas obligaron a escribir la comprobación de que retirar y quitar caducan también
la caché del otro módulo. Ver [[dominio-orden-trabajo]], [[dominio-reporte-servicio]],
[[esquema-bd-malphasos]] y [[hoja-de-ruta-producto]].

## [2026-10-28] ingest | V51: el reporte cerrado vive en su documento

Décima migración de la refactorización. **Una sola fuente para cada momento**: de un borrador, el texto y
la posición de cada paso, la unidad y la tolerancia de cada verificación y la ficha de cada patrón se leen
en vivo del catálogo; de uno cerrado, de su documento, que crece a la versión 2 con todo eso. Salen 17
columnas copiadas, cuatro `CHECK` y la única de la posición del paso, y entra `UQ_paso_reporte_protocolo`:
un paso se nombra por su protocolo, también en el API. El documento del único reporte cerrado de
desarrollo quedó en la versión 2, con sus tres pasos y su patrón.

**Lo que conviene recordar**: la prueba gemela del relleno pasó a la primera y dos mutaciones
sobrevivieron —quitar el `ORDER BY` de los pasos o de los patrones— porque PostgreSQL resolvía la consulta
con los índices únicos de esas tablas, que ya devolvían las filas en orden. **Un orden que da el plan de
ejecución no es un orden**: la prueba migra ahora con los recorridos por índice apagados, y las dos
mueren. Con ellas, 20 mutaciones del backend y 2 del frontend, todas muertas. Y un detalle de las pruebas
de la batería completa: otras clases borran los países y las ciudades sembrados, así que una prueba que
necesita una ciudad en la base principal se la crea si no queda ninguna. Ver [[dominio-reporte-servicio]],
[[esquema-bd-malphasos]], [[congelar-una-referencia-historica]] y [[hoja-de-ruta-producto]].

## [2026-10-28] ingest | V52: sin intervencion, y la refactorización a 3FN completa

Undécima y última migración del análisis del esquema. El historial de la hoja de vida deja de tener tabla:
de cada par (orden, equipo) cuenta su último reporte cerrado, esté retirado o no, y es la regla de `V14`
convertida en filtro. Lo pide `equipment` por `ServiceHistoryPort` y lo contesta `report`; el oyente del
cierre —el primer y único consumidor de un evento de dominio del sistema— se retiró con la tabla. Quedan
36 tablas, 47 foráneas, una sola compuesta, ningún ciclo dirigido y ninguna foránea sin índice: la prueba
del contrato de índices se queda sin excepciones.

**Lo que conviene recordar**: antes de quitar la tabla se comprobó en desarrollo que la regla derivada da
las mismas líneas vigentes que la tabla, y se razonó por qué en general también: cada cierre reemplazaba a
los anteriores de su par y a nada más. Y el razonamiento corrigió una palabra del análisis: decía «reportes
cerrados **y vigentes**», y vigente no puede ser «activo», porque mientras el sustituto de un reporte es
borrador el sustituido, ya retirado, sigue siendo el último servicio que ocurrió. Nueve mutaciones, todas
muertas. Ver [[hoja-de-vida]], [[esquema-bd-malphasos]], [[deuda-tecnica-y-riesgos]] y
[[hoja-de-ruta-producto]].

## [2026-10-30] ingest | La firma de quien recibe, con tres alcances

Lo que quedaba del análisis del esquema tras `V52`, y sin migración: quien recibe firma un reporte, los
de su área en la orden o todos los de la orden. La casilla de RF-21 se volvió un `alcance` en el API
—`REPORTE`, `AREA` u `ORDEN`, `REPORTE` si falta— y tres opciones en la pantalla. El área se resuelve con
los equipos que están hoy en la del pedido, que es la de cuando empezó la orden porque `V50` bloquea el
traslado. Cinco mutaciones del backend y cuatro del frontend, todas muertas. Ver
[[dominio-reporte-servicio]] y [[hoja-de-ruta-producto]].

## [2026-10-31] ingest | Los informes de una orden en un ZIP

Pedido por el usuario: descargar de una vez el PDF de cada reporte de una orden. `GET
/reports/archive?idOrdenTrabajo=` los convierte uno a uno con Gotenberg y los devuelve en un ZIP, solo si
todos los reportes activos están cerrados —si no, 409 sin convertir ninguno—, y la ficha de la orden ofrece
el botón en ese mismo momento. Siete mutaciones del backend y seis del frontend, todas muertas.

**Lo que conviene recordar**: la mutación que quitaba el orden por número sobrevivió a la primera, porque
la prueba usaba identificadores al azar y la mitad de las veces la lista ya llegaba ordenada. Una prueba
de orden necesita datos que lleguen desordenados siempre, no a veces. Ver [[dominio-reporte-servicio]].

## [2026-10-31] ingest | El resumen de la orden en PDF

La relación de los equipos atendidos en una orden, con su informe, su resultado y quién lo recibió, en
carta horizontal: el diseño salió de tres propuestas dibujadas en un lienzo y una prueba que mezclaba dos.
Va como primera hoja del ZIP y con su propio botón, con la misma condición: todos los reportes cerrados.
Lo que la orden dice lo da `work-order` con `documentOf` —congelado si se ejecutó, de hoy y sin fecha de
ejecución si no—, y el informe de cada fila es el del reporte activo. Doce mutaciones del backend y cuatro
del frontend, todas muertas.

**Lo que conviene recordar**: antes de mutar se convirtió la plantilla con el Gotenberg de desarrollo y
doce filas de prueba, y se miró el PDF: las pruebas leen el HTML y no ven si la hoja cabe. Ver
[[dominio-reporte-servicio]].

## [2026-10-31] ingest | Del reporte a su orden, desde arriba

El usuario no encontraba cómo volver del llenado de un reporte a su orden: el enlace existía, pero al
pie, debajo de todo el formulario y la firma. Ahora hay un botón «← Volver a la orden» en la cabecera,
junto a «Ver el documento», y el del pie se queda para quien termina de firmar. Una prueba y una mutación,
que muere. Lo que conviene recordar: **que algo exista en la pantalla no es lo mismo que se encuentre**, y
el enlace del pie no tenía ninguna prueba.

## [2026-10-31] ingest | El cronograma de la orden en PDF

Los equipos de una orden y, mes a mes durante el año siguiente, cuándo les toca el próximo mantenimiento.
El usuario eligió el plan de doce meses entre tres propuestas, y dos reglas: **una fecha para toda la
orden** —la de ejecución, porque todos los equipos se atienden el mismo día— y **un equipo fuera de
servicio no se programa**. Va en el ZIP tras el resumen y con su propio botón; una orden sin periodicidad
no lo tiene. Ver [[dominio-reporte-servicio]].

**Lo que conviene recordar**: la prueba de una orden sin periodicidad destapó que el resumen, ya en
`main`, **daba un 500 con un correctivo**: `Map.of(...).get(null)` lanza, al contrario que un `HashMap`.
Ninguna prueba del resumen usaba una orden sin periodicidad. Y en el frontend una mutación sobrevivió por
una condición repetida: el botón ya estaba dentro del bloque que la comprobaba.

## [2026-10-31] ingest | El resumen y el cronograma, solo en el ZIP

El usuario quitó los botones «Descargar resumen» y «Descargar cronograma» de la ficha de la orden: los dos
documentos salen solo dentro del ZIP, delante de los informes. Las rutas del API se quedan. Una prueba
exige que el único botón de descarga sea el del ZIP, y muere si vuelve otro. Ver [[dominio-reporte-servicio]].

## [2026-10-31] ingest | Sin rutas para el resumen y el cronograma

A petición del usuario se retiraron `GET /reports/summary` y `GET /reports/schedule`: desde que sus botones
se fueron, ninguna pantalla las llamaba. El resumen y el cronograma se componen solo dentro del ZIP. Las
pruebas del servicio que llamaban a las dos operaciones se reescribieron contra el ZIP en vez de borrarse
—la empresa de hoy, la orden ajena, los reportes abiertos, la orden sin periodicidad—, y seis mutaciones
sobre el ZIP mueren. Ver [[dominio-reporte-servicio]].

## [2026-11-01] ingest | El supervisor del cliente, en lugar de encargados y representante (`V53`)

Decidido por el usuario tras discutir cómo firma quien aprueba: la gente del cliente es una sola, el
**supervisor**, de todo el cliente. `representante_legal` se renombró a `supervisor_cliente` con
`n_cargo` —se comprobó antes que el representante solo daba cuenta y acotaba lo que veía—, los
encargados de sede y de área se borraron sin migrar, y `MANAGER` y `CEO_CLIENT` pasaron a `SUPERVISOR`.
Todo supervisor tiene cuenta, así que el alta sin cuenta salió, y con los encargados `/managers`,
`engineer.read` y `engineer.assign`. La hoja de vida y el informe leen ahora al supervisor del cliente.

Esquema medido sobre la base de desarrollo con `V53`: **34** tablas, **43** foráneas, **70** `CHECK`,
**10** índices únicos parciales; el verificador de columnas pasa. **Corrección del mismo día**: el
diagrama que se le mostró al usuario contaba `flyway_schema_history` como tabla y decía 37 → 36; son
**36 → 34** con `V53`, y **35** con `V54`. Once mutaciones del backend y diez del frontend mueren. Entra
una deuda —las fichas de encargado quedaron como supervisores sin cuenta— y se tachan dos, una de ellas
cerrada desde el 2026-10-17 sin que nadie la tachara. Ver [[decisiones-tecnicas-malphasos]],
[[esquema-bd-malphasos]] y [[hoja-de-ruta-producto]].

## [2026-11-01] ingest | La aprobación de la orden (`V54`)

Una orden ejecutada la aprueba un supervisor de su cliente, en sitio o desde su cuenta: `aprobacion_orden`,
el agregado `WorkOrderApproval`, sus cuatro rutas y la autoridad `work-order.approve` en los tres grupos.
Sustituir un reporte retira la aprobación. **La prueba de extremo a extremo destapó un 500**: aprobar en la
sesión del SuperUsuario, sin ficha, dejaba la transacción marcada para deshacerse aunque se capturara la
excepción de «no existe»; se pregunta con `PersonCommunicationPort.exists`. Que quien recibe sea una persona
registrada (`k_id_recibe`), que el diagrama ponía en `V54`, va aparte en `V55`: toca el reporte y su
documento, y es otra preocupación. Ver [[dominio-orden-trabajo]] y [[esquema-bd-malphasos]].

Trece mutaciones; **dos sobrevivieron** y las dos eran huecos de prueba, no del código: la regla del tipo
`SUPERVISOR` no la ejercía nadie —al ingeniero lo rechazaba antes no estar nombrado— y «por aprobar» no
tenía ninguna orden en ejecución que excluir. Con sus dos casos, las trece mueren. Batería: **1559** en
**135** clases. Esquema medido sobre `V54`: 35 tablas, 47 foráneas, 70 `CHECK`, 11 índices parciales.

## [2026-11-02] ingest | Quien recibe como persona registrada (`V55`)

El supervisor del cliente que recibe y aprueba a la vez firma el recibido como persona registrada:
`k_id_recibe` en el reporte, sin copiar su nombre, su cédula ni su cargo, que el informe y el resumen leen
de `persona` y de `supervisor_cliente` al pintarse. Solo lo hace un supervisor activo del cliente de la
orden (`ERR_SERVICE_REPORT_011`), y la petición exige el nombre o la persona. La firma guardada en la
cuenta pasa a `work-order.approve`, para que el supervisor pueda guardar la suya. **Lo que costó**: un
`@Schema` repetido no compilaba, y javac lo escondía bajo decenas de «cannot find symbol» en archivos
ajenos —Lombok deja de generar cuando hay un error de verdad—; el error real era el único que no decía
«symbol». Batería: **1570** en **136** clases. Ver [[dominio-reporte-servicio]].

Once mutaciones, y las once mueren. **Una se quedó aplicada en el código** al cortarse la sesión a mitad
—`ServiceReportService` con la regla del supervisor reducida a `true`—, y apareció porque al volver se
buscaron las copias `.orig-mutar` antes de nada: el arnés restaura en su `finally`, y un proceso muerto no
llega a él. Se restauró desde la copia y se comprobó con `cmp`. Esquema medido sobre `V55`: 35 tablas,
48 foráneas, 70 `CHECK`.

## [2026-11-02] ingest | Las pantallas de la aprobación y la firma en los documentos

Las tres tandas que faltaban del supervisor del cliente. **La ficha de la orden** aprueba en sitio o
desde la cuenta del supervisor, con «también firma el recibido». **La entrega del reporte** deja elegir a
un supervisor como quien recibe. **El listado de órdenes** filtra «Por aprobar» y dice en cada ejecutada si
está aprobada. **La ventana de la sesión** ofrece la firma guardada a quien aprueba, que es lo que el
servidor exige desde `V55`. **Y el informe, el resumen y el cronograma** llevan a quien aprobó, con su
cargo, el día y su firma, leídos en vivo, porque la aprobación llega después de que todo lo demás se
congeló. «Órdenes por aprobar» quedó como filtro y no como página. Ver [[dominio-orden-trabajo]].

Hubo que reescribir algunas mutaciones del frontend: tal como estaban no compilaban, o morían por la razón
equivocada, cuando un `as never` tumbaba veintitrés pruebas. **Y apareció una cascada que no era de las
mutaciones**: comparar el cuerpo de una petición antes de responderla deja la petición abierta si la
comparación falla, y en el `afterEach` caen todas las pruebas siguientes. Se responde primero y se compara
después. Sobrevivieron dos mutaciones, y las dos eran huecos de prueba: aprobar sin marcar «también
recibe» no tenía prueba, y la del nombre que no hace falta con un supervisor pasaba porque la prueba
escribía un nombre igual. Con sus arreglos, las 35 del frontend mueren. La prueba de integración de la
aprobación **cerraba el reporte por SQL**, y un reporte cerrado sin documento ya no se puede componer
desde `V51`: ahora se cierra por el servicio.

En el backend, catorce mutaciones sobre la lectura de la aprobación y las tres plantillas, y las catorce
mueren. Batería: **1580** en **136** clases; frontend, **792**. Sin migración ni cambio de contrato.

## [2026-11-02] ingest | «Dar acceso» a las fichas sin cuenta, y `V56`

Cierra la deuda que `V53` abrió a propósito: las fichas que eran encargados son supervisores sin usuario
en Keycloak. El usuario eligió darles cuenta y no retirarlas. **La ficha cambia de identificador**, porque
el de una persona es el de su usuario y la Admin API no deja elegirlo —se probó: lo ignora—, y `V56` pone
en cascada las ocho foráneas hacia `persona`. La importación parcial del realm sí lo respetaría, y se
descartó por el permiso que pide. Ver [[decisiones-tecnicas-malphasos]].

La ficha consulta `GET /persons/{id}/account` y, sin cuenta, dice con qué correo entrará y ofrece crearla
con usuario y contraseña temporal; con cuenta, dice con qué usuario entra. En desarrollo hay **dos**
fichas así, las dos con un correo.

Catorce mutaciones en el backend y trece en el frontend. Las del backend mueren todas; en el frontend
sobrevivió una —que la pantalla anunciara el primer correo en vez del de la cuenta— y no compiló otra. Las
dos, con la prueba que faltaba y la mutación reescrita, mueren. **Y la prueba nueva pasó la primera vez por
el camino equivocado**: su selector cogía el botón, que también va en negrita, y falló en la batería
completa. Batería: **1598** en **136** clases; frontend, **800**. Deuda propia: **102 filas, 48 abiertas**.

## [2026-11-02] ingest | Lo que el supervisor no puede leer, y aprobar sin firma guardada

Dos defectos que el usuario encontró probando con la cuenta de un supervisor. **«Aprobar con mi firma» no
hacía nada**: el servidor respondía 409 porque ninguno de los dos supervisores del cliente tenía firma
guardada, y el aviso salía arriba de la página, fuera de la vista. Ahora la ficha pregunta por la firma
guardada de quien tiene la sesión y, sin ella, dice que la guarde en lugar de ofrecer el botón; y el fallo
de aprobar sale junto al bloque. **Y la consola se llenaba de 403**: la ficha de la orden y la del
reporte pedían la lista de personas sin `person.read`, y la del cliente el catálogo de países sin
`location.read`, que el grupo `clients` no tiene a propósito. Cada pantalla lo pide ahora solo si puede
leerlo.

Lo que deja al descubierto, anotado en [[deuda-tecnica-y-riesgos]]: **el supervisor no ve los nombres**
del ingeniero ni de quien aprobó, porque salen de esa lista. Se cierra poniéndolos en el API.

Nueve mutaciones, y sobrevivió una: la prueba del reporte comprobaba que no se pidiera `/persons` después
de un ayudante que responde a `/persons` si alguien lo pide. **Una prueba de ausencia no puede ir detrás
de un ayudante que consume justo lo que busca.** Reescrita, muere. Frontend: **806**.

**Y un 500 al abrir el informe de una orden aprobada**, también del usuario: el supervisor que aprobó no
tenía cargo, y `cargoDe` convertía cada supervisor en su cargo **antes** de elegir el suyo; `findFirst()`
lanza cuando el elemento que encuentra es nulo. Rompía el informe, su PDF y el ZIP en cuanto aprobaba
alguien sin cargo, y ninguna prueba lo vio porque todas las aprobaciones de prueba llevaban uno. Ahora se
elige y después se lee, con una prueba de un supervisor sin cargo que cae con el orden viejo. Batería:
**1599** en **136** clases.

**Y los nombres, ese mismo día.** El usuario aprobó en sitio y, desde la cuenta del supervisor, la ficha
decía «Aprobada por Nombre no disponible»: la deuda que la tanda anterior había dejado anotada, vista en
pantalla. Se cierra en el API: la orden trae `nombreIngeniero` y cada supervisor del cliente su `nombre`,
con `PersonCommunicationPort.namesOf` —una consulta por respuesta; un listado no pide un nombre por
fila—. Las fichas de la orden, del reporte y del cliente nombran con eso, y solo piden la lista de
personas para elegir a quién asignar o nombrar. Ocho mutaciones en el backend y seis en el frontend; dos
del frontend sobrevivieron —el reporte no tenía ninguna prueba que mirara el nombre del ingeniero ni el del
supervisor que recibe—, y con la prueba que faltaba mueren. Batería: **1603** en **136** clases;
frontend, **808**. Deuda propia: **103 filas, 48 abiertas**.

## [2026-11-02] ingest | La versión 1.0.0, etiquetada

El usuario pidió el tag antes de desplegar. La 1.0.0 se había decidido y construido el 2026-10-17 y
**nunca se etiquetó ni se desplegó**; desde entonces entraron cuarenta merges —de `V41` a `V56`, los
supervisores en lugar de encargados y representantes, la aprobación de la orden, los documentos de la
orden en un ZIP—. El usuario eligió etiquetar `v1.0.0` sobre `main` y no una 1.1.0, porque no había
ninguna versión publicada que distinguir. La entrada `[1.0.0]` de `CHANGELOG.md` se reescribió con lo que
hay hoy —hablaba todavía de encargados— y perdió las notas de migración, que solo sirven a quien ya
tuviera datos. Batería: **1603** en el backend y **808** en el frontend.

## [2026-11-03] ingest | El formato de carga de la 1.1.0

Con la 1.0.0 ya desplegada en el servidor del usuario —por IP, en la red local, detrás de un puerto
distinto del 443 porque el servidor ya tenía Nginx Proxy Manager; tres tropiezos que la prueba con
`localhost` no podía ver y que van a `DESPLIEGUE.md` en la 1.1.0—, el usuario decidió la siguiente
versión: cargar los datos de la aplicación anterior de la empresa, **una distinta de
`bolivarbioingenieria-app`**, con historial y en los formatos actuales.

Primera tanda, el formato: `contracts/carga/`, con el esquema, un ejemplo inventado y la guía. **Se probó
con 129 informes reales** de un cliente, exportados en Excel, convertidos con un borrador de conversor
fuera del repositorio: **los 129 cumplen el esquema**. Lo que enseñaron está en la guía, y lo que más pesó
en el diseño fue que una orden y un reporte no tienen llave natural —ver [[decisiones-tecnicas-malphasos]]—.
El lector se equivocó dos veces antes de acertar, las dos por fiarse de la posición: tomó por la sección
«Diagnóstico» la casilla del mismo nombre del tipo de servicio, y no vio la metrología de los informes
de 2022, que no tienen página 2. **Treinta informes «sin lecturas» eran del lector, no de los datos.**

Los informes viven en `raw/`, ignorado por git desde este día junto con `Documentation/raw/`.

**Y en tres archivos, el mismo día**, pedido por el usuario para montar cliente por cliente en el servidor
de prueba y repetir la carga en la nube: el catálogo de la empresa —con los ingenieros, que como los
patrones sirven a todos los clientes—, cada cliente con sus supervisores y equipos, y el historial de cada
cliente. Un campo `contenido` dice cuál es, y el esquema rechaza lo que no le corresponde; ocho variantes
rotas a propósito lo comprobaron. Los informes reales, convertidos a sus tres archivos, cumplen el
esquema y **sus 1134 referencias tienen destino**.

**Y las cuatro decisiones abiertas de la guía, contestadas por el usuario** el mismo día —ver
[[decisiones-tecnicas-malphasos]]—. La de la serie la propuso él: en lugar de serie vacía o inventada,
una provisional con el comienzo del identificador, `P:3f9a1c`.

**Y, unas horas después, sin tocar la base de datos.** El usuario rechazó la tabla que recordaba las refs y
las columnas del número anterior: la carga solo pasa el historial a lo que ya existe, con el menor
esfuerzo de la aplicación y todo el detalle en los archivos. El formato perdió `origen` y `numeroAnterior`;
los tres archivos de un cliente se suben juntos con el catálogo, lo repetido se ignora, y lo que no se
puede reconocer se rechaza. Al preguntar por las firmas apareció que **la de quien recibe ya se podía
poner en un reporte cerrado** —decidido el 2026-10-17— y que la del ingeniero se toma de su cuenta al
cerrar: basta con que los ingenieros guarden su firma antes de cargar el historial. Y la serie provisional,
`P:` y el comienzo del identificador, pasa a ser regla de todo equipo sin serie. Ver
[[decisiones-tecnicas-malphasos]], que conserva la decisión anulada con su corrección.

## [2026-11-03] ingest | La serie provisional

Tanda 2 de la 1.1.0, y la primera con código. Un equipo registrado sin serie recibe una provisional, `P:` y
los seis primeros caracteres de su identificador; es regla de `ClientEquipment`, para el alta desde la
pantalla y para la carga. **La serie era `final` y ninguna edición la tocaba**, así que hubo que abrir una
sola puerta: reemplazar la provisional por la real, una vez. Nadie escribe una serie que empiece por `P:`.
La respuesta dice `serieProvisional`, para que la pantalla no repita la regla del prefijo. Sin migración:
dos provisionales del mismo modelo no chocan con el índice único de modelo y serie, comprobado contra
PostgreSQL. La ficha del área marca la provisional y deja poner la de la placa; **la mutación de editar un
equipo existía en `EquipoApi` y ninguna pantalla la usaba**.

Trece mutaciones en el backend, las trece mueren. En el frontend, diez, y la batería enseñó dos cosas:

- **Una prueba encontró un defecto**: tres espacios pasan `Validators.required`, así que «Guardar serie» no
  mandaba nada pero tampoco decía por qué. Ahora el control exige un carácter visible.
- **El arnés dio por muerta una mutación cuya prueba fallaba sin mutar nada.** La había corregido para
  mirar el campo antes de la recarga, y `EquipoApi.editar()` espera la recarga en su `onSuccess`: el campo
  se cierra después. «Muere» no significaba nada. **Un arnés de mutaciones tiene que comprobar primero que
  la base está en verde**, que es la misma lección que «un arnés que no encuentra nada tiene que decirlo»,
  vista por el otro lado. Con la base en verde, una mutación sobrevive y es **equivalente**: el campo vive
  dentro de `@if (fila.serieProvisional)`, y cerrarlo a mano no cambia nada visible.

Batería: **1619** en **136** clases; frontend, **816**.

## [2026-11-05] ingest | Los largos del formato de carga, los de MalphasOS

`contracts/carga/malphasos-carga-1.schema.json` dejaba **255 caracteres en todo texto y 4000 en los
largos**, y la base admite bastante menos: 50 el nombre de un tipo de equipo, 120 el de un protocolo,
500 los textos de un reporte. **Lo que el esquema aprobaba, la carga lo podía rechazar**, que es
justo lo que un esquema existe para impedir. Ahora cada campo lleva el largo de su columna, medido
sobre la base de desarrollo en `V56`. Y no eran solo textos: la cédula de una persona admite 10
caracteres y el esquema dejaba 20, el documento de un cliente 11, el teléfono de una persona 10. La
sigla dejaba empezar por dígito, que la base prohíbe; voltaje, potencia y frecuencia aceptaban cero, y
la base y el API exigen que sean positivos. Una serie que empieza por `P:` pasaba la validación, y
MalphasOS la rechaza. Un texto en blanco tampoco vale ya.

**La corrección encontró un caso real en la primera pasada**: un reporte correctivo de 2024 trae unos
procedimientos de **518** caracteres. Con el esquema anterior la validación lo aprobaba, y la carga
habría fallado.

Comprobado con 190 casos: en cada límite el valor justo pasa y uno de más falla. **Contra el esquema
anterior fallan 126**, que es lo que demuestra que las pruebas distinguen entre los dos. Los decimales
—cuatro en lecturas, puntos y tolerancia, dos en el amperaje— quedan dichos en la descripción y no en
`multipleOf`, porque esa palabra divide en coma flotante: con `jsonschema` 4.26, `multipleOf: 0.0001`
rechaza 0,3 y 0,7, y en una prueba con veinte mil lecturas de cuatro decimales rechazó **una de cada
cuatro**, todas válidas.

## [2026-11-07] ingest | Los puntos anteriores en el formato de carga

El conversor declaraba **todas** las verificaciones con patrón y equipo variables: un atajo del borrador
para que cupieran las lecturas, y el catálogo salía sin un solo punto. Los informes dicen otra cosa:
básculas, grameras, tensiómetros y oxímetros se verifican en puntos fijos, y solo termómetros y
termohigrómetro miden lo que marque el ambiente. **Pero los puntos cambian con los años** —un
tensiómetro en 60–300 mmHg hasta 2023 y en 40–200 desde 2025—, y en MalphasOS cada lectura apunta a un
punto de su verificación: con solo los de hoy, los reportes viejos no tendrían dónde apuntar.

La base ya lo resuelve, sin migración: `punto_verificacion` tiene borrado lógico, y un punto retirado
conserva sus lecturas, que es lo que pasa al cambiar los puntos de un tipo desde la pantalla. Faltaba
decirlo en el formato: `puntosAnteriores`, que entran retirados. **Y queda una tarea para el cargador**:
aceptar lecturas en un punto retirado y cerrar un reporte histórico que no cubre los puntos de hoy,
cosas que `requireCompleteVerification` rechaza en un reporte normal, y con razón.

Apareció además un tipo de error de captura: cinco informes de tensiómetros de junio de 2024 con las
columnas de patrón y equipo invertidas —no siempre en todas las filas—, confirmado por el usuario.

## [2026-11-07] ingest | Los protocolos de la carga, por versión de plantilla

Los 129 informes reales traían **52 textos de paso** que eran bastante menos pasos: la plantilla cambió
de versión y cada una redactó a su manera lo mismo —«Limpieza técnica final» hasta 2024, «Limpieza
general» después—. Cada tipo acumulaba los de todas las versiones, y por eso **67 preventivos no marcaban
todos los pasos de su tipo**. Decidido con el usuario: cada tipo lleva los de su informe más reciente, y
cada redacción vieja apunta al paso de hoy cuando lo hay; quedaron **35 protocolos** y 26 preventivos
viejos que no cubren los de hoy, que es historia y no un error.

Dos cosas que conviene recordar. **El lector perdía los pasos de 34 informes**: una quinta plantilla los
pone bajo «PROCEDIMIENTO REALIZADO» y no bajo «PROTOCOLO DE MANTENIMIENTO»; lo destapó contar los
preventivos sin pasos, no el esquema, que los aceptaba vacíos. Y **la tabla de equivalencias se escribió
con los nombres recortados a 120 caracteres**, mientras que la clave de un paso es su texto completo:
una fila no casó con nada, y el conversor lo dijo porque cada regla avisa si no se usa. Ahora cada texto
de la tabla se resuelve contra los completos, por igualdad o por comienzo, y avisa si casa con cero o
con más de uno.

## [2026-11-07] ingest | El voltaje del modelo, con decimales (`V57`)

Los termómetros a pila de los informes reales son de 1,5 V, y la columna era entera: el conversor
tomaba la parte entera y la hoja de vida habría dicho 1 V. El usuario eligió cambiar la columna antes
que dejar el dato en las características. `V57` pasa `i_voltaje integer` a `d_voltaje numeric(8,2)`, como
el amperaje, sin perder nada. El voltaje es decimal en el dominio, el API, el documento del informe, la
pantalla de la ficha técnica y el formato de carga; la hoja de vida y el informe escriben «1,5 V».
Ver [[decisiones-tecnicas-malphasos]].

Los documentos congelados de reportes cerrados guardan el voltaje como entero JSON, y una prueba fija que
se siguen leyendo. Tres mutaciones del backend y una del frontend, las cuatro mueren. **Y el arnés volvió a
mentir**: contaba los fallos con `grep -c` sobre los informes de Surefire, que con un solo archivo no
antepone su nombre, y el `awk` que sumaba el segundo campo daba siempre cero. Tres mutaciones «vivas» que
estaban muertas. Se vio porque «1.50 V» no podía pasar por «1,5 V», y se confirmó corriendo una a mano. Es
la tercera lección del arnés con otra cara: **su silencio se lee como un resultado**.

## [2026-11-07] query | El plan del cargador

Decididas con el usuario las piezas que faltaban para la tanda 3: **la carga no modifica los módulos**
—`dataload` usa `rehydrate`, los puertos de persistencia y los dos compositores de documentos que ya
existían—, solo el SuperUsuario, el ingeniero sin firma como error y los avisos que no bloquean. Se le
propuso antes un puerto de carga por módulo y eligió tocar lo menos posible, sabiendo que `rehydrate` no
valida. La hoja de ruta
decía todavía «sin firmas: el documento dice que es importado», anulado el 2026-11-03: corregido dejando
constancia.

## [2026-11-07] ingest | La validación de la carga de datos (tanda 3)

Construida en cinco commits sobre el módulo nuevo `dataload`, sin tocar ningún otro: el esquema con
networknt, las `ref` entre archivos, la ciudad y el país contra el catálogo de ubicación, la serie de
patrón repetida, lo que ya existe por llave natural, el historial ya cargado y el ingeniero sin firma.
`POST /data-loads/validation` responde con errores, avisos y un resumen por sección de cuántos entran y
cuántos ya estaban. Los archivos del conversor pasaban con cero errores antes de la regla del ingeniero; con ella el historial se rechaza hasta que los cinco ingenieros estén cargados y con firma, como se decidió. Entró la autoridad
`super.data-load.write`, que [[modelo-de-permisos]] no nombraba: corregido. Las decisiones del camino,
en [[decisiones-tecnicas-malphasos]]. **1670** pruebas, 142 clases.

Dos cosas que recordar. **Una prueba pasaba sola y fallaba en la batería**: el adaptador de ubicación se
probaba contra el país sembrado por `V7`, y otras clases borran `pais` y `ciudad`. La regla ya estaba
escrita —no apoyarse en la siembra— y se volvió a pisar. Y **dos mutaciones sobrevivieron** a la llave
natural —un área reconocida en cualquier sede, una sede en cualquier cliente— porque las pruebas solo
tenían el caso en que todo coincide: hizo falta una con el mismo nombre en otro sitio. Las nueve de las
dos últimas reglas murieron a la primera.

## [2026-11-07] ingest | Aplicar la carga de datos (tanda 4)

`POST /data-loads` valida otra vez y escribe la carga en una transacción: el catálogo y el cliente por el
`create` de cada agregado, el historial por `rehydrate`, y los documentos con los compositores que ya
existían. Cinco commits de código; una prueba de extremo a extremo sube el ejemplo por el API en el orden de la guía y
lo lee por la hoja de vida y el informe. Las decisiones, en [[decisiones-tecnicas-malphasos]]. **1707**
pruebas, 149 clases.

Lo que conviene recordar. **Las restricciones de la base dictaron el orden**, y se descubrieron
ejecutando: una orden ejecutada sin documento, un reporte cerrado sin documento leído por la hoja de vida,
y las asignaciones de protocolos escritas con JDBC antes de que JPA vaciara el tipo. Ninguna la habría
visto una prueba con dobles. **La siembra de países volvió a morder**: el catálogo nombra `USA`, nueve
clases borran `pais`, y la prueba pasaba sola; ahora las pruebas de la carga crean su ubicación con un
ayudante, en vez de copiarlo, que es como se reproduce un defecto. Y **cinco mutaciones sobrevivieron por
huecos de las pruebas** —una carga repetida que se detenía en la validación y no llegaba a escribir, datos
de certificados que no distinguían la regla, números aleatorios que nunca chocaban—: cada una pidió una
prueba nueva. Una sexta es equivalente y se dejó dicha: la firma de una persona ya está en el almacén de
imágenes al guardarla.

## [2026-11-08] ingest | La primera carga real, en desarrollo

El catálogo, el cliente y el historial de los 129 informes reales se cargaron en la base de desarrollo,
en el orden de la guía: el catálogo solo, las firmas provisionales de los cinco ingenieros —solo en esa
base, nunca en el repositorio— y los tres archivos juntos. Entraron 40 órdenes ejecutadas y 129 reportes
cerrados, con 28 certificados distintos en sus documentos: cada informe con el vigente el día del
servicio. Ver [[hoja-de-ruta-producto]].

**Se rechazó dos veces al aplicar, sin escribir nada.** Un accesorio no conforme sin decir por qué, y una
orden preventiva en garantía: las dos pasaron la validación porque el esquema no las tenía. Se corrigieron
en el conversor y subieron al esquema. Y la segunda llegó como un **409** sin informe, porque el advice
global ganaba al de la carga por la causa de la excepción: ver [[stack-spring-boot-4-particularidades]],
sección 9. La prueba que lo cubría lanzaba el rechazo sin causa. **1712** pruebas, 149 clases.

Dos cosas del entorno, fuera del repositorio: en el Keycloak de desarrollo **no había ningún
SuperUsuario** —se creó `dev.super`— y el client `admin-cli` emitía **tokens ligeros**, sin
`resource_access`, de modo que un token pedido por él no traía ningún rol de la API. Si el contenedor se
recrea, las dos se pierden.

## [2026-11-08] ingest | La pantalla de importar datos (tanda 5)

Administración › **Importar datos**, solo para el SuperUsuario: de uno a tres archivos, «Validar», el
informe —veredicto, errores con su archivo y su ruta, avisos y la tabla por sección— y «Aplicar» solo tras
una validación limpia, con confirmación en la pantalla. Un 422 al aplicar se lee como otro informe. Ver
[[hoja-de-ruta-producto]] y [[arquitectura-frontend-malphasos]].

**Lo que salió antes de escribirla**: la sesión del frontend expandía `admin.full` a todo, y el backend
expande en dos escalones desde el 2026-09-13 —`admin.full` no concede las `super.`—. Un administrador veía
ya el alta de ingenieros y administradores y el servidor le respondía 403; la pantalla nueva lo habría
repetido. Se reconoce el escalón por el prefijo, que es la convención del backend, sin copiar la lista.
**Era la misma clase de desfase que el frontend persigue con su prueba contra el realm**, y esa prueba no
lo podía ver: comprueba que las autoridades existen, no qué concede cada una.

Dos mutaciones enseñaron algo: una regla de la pantalla —comparar los archivos validados con los
elegidos— no podía actuar nunca, porque elegir otros ya borra el informe, y se quitó; y el reinicio de la
confirmación cuando aplicar falla sin informe no tenía prueba. **840** pruebas en el frontend.

## [2026-11-08] ingest | La red local y la versión 1.1.0 (tanda 7)

Lo que el primer despliegue de la 1.0.0 resolvió a mano en el servidor del usuario, el 2026-11-03, entra
al repositorio: **un `Caddyfile.red-local`** —`default_sni` con la IP y `tls internal`, que hacen falta las
dos: con una IP Caddy no crea la política TLS de la que cuelga `default_sni`, y lo descarta sin avisar—,
**los puertos de Caddy configurables** para un servidor con otro proxy en el 80 y el 443, y **el guion del
SuperUsuario en minúsculas**. Las rutas pasaron a `rutas.caddy`, que importan los dos Caddyfile, y el
compose monta la carpeta y no el archivo suelto, que un editor reemplaza y Docker deja de ver. Todo en
`DESPLIEGUE.md`, sección «En la red local, sin dominio».

**Probado con la imagen de Caddy por separado, no con la pila entera**: por IP, el de la red local da la
conexión y el de dominio la corta como en el servidor; y el de dominio produce la misma configuración que
antes del cambio, comparada en JSON. Que Keycloak, el backend y el frontend funcionan con una IP y un
puerto en `MALPHASOS_DOMAIN` solo lo ha visto el servidor del usuario.

Las versiones de los tres proyectos pasan a `1.1.0`, con su entrada en `CHANGELOG.md` y una nota para
actualizar un servidor donde el compose o el Caddyfile se editaron a mano. **El tag lo pone el usuario**,
tras una prueba más en local. Y **el servidor de la oficina se deja de lado**: la carga real irá a un
servidor en línea que el usuario está alquilando, con un dominio, que es el caso principal de la guía.

## [2026-11-08] ingest | La foto de cada equipo, en su hoja de vida (`V58`)

El recuadro de la foto llevaba vacío desde el 2026-10-05, a la espera de decidir dónde guardar archivos.
Decidido por el usuario: **en la base, por unidad, una, solo PNG**. `V58` trae `foto_equipo_cliente`, que
apunta a una imagen de `imagen_documento`; la hoja de vida la trae y el PDF la pinta. Se pone desde la
hoja de vida con `equipment.write`: elegida, arrastrada o pegada, **encuadrada** en un recuadro cuadrado
con `ngx-image-cropper` y reducida a PNG de 400 px en el navegador. Ver
[[decisiones-tecnicas-malphasos]] y [[hoja-de-vida-formato-impreso]], «La foto, decidida».

**Una afirmación del wiki era falsa desde `V37` y `V45`**: [[hoja-de-vida-formato-impreso]] decía que el
backend no guardaba archivos, y desde el 2026-10-17 guardaba el logo y las firmas. Corregida dejando
constancia. **Y una trampa conocida volvió a salir**: el `test-compile` incremental dio por buenas tres
pruebas que construían la hoja de vida con un argumento de menos; borrar `target/test-classes` las
destapó. **1725** pruebas en el backend y **868** en el frontend; la deuda abierta sube a **49**, con la
de las imágenes que el almacén no borra.

**Y entra en la 1.1.0**, decidido por el usuario el mismo día: no estaba en su plan, que era la carga de
datos, y se añade como tanda 8 en [[hoja-de-ruta-producto]] y en `CHANGELOG.md`.

## [2026-11-16] ingest | Una sola carga para todo un sistema

El usuario pidió dejar de subir el catálogo con cada cliente. La carga lleva ahora **el catálogo y todos
los clientes juntos**, sueltos o en un ZIP, con la **firma de cada ingeniero en el catálogo**: validar y
aplicar, y nada más. Ver [[decisiones-tecnicas-malphasos]], «Una sola carga para todo un sistema», y
`contracts/carga/GUIA.md`.

**La carga real destapó tres reglas que la base imponía y la validación no veía** —modelo y serie
repetidos, el equipo de otro cliente y dos reportes de un equipo en una orden—, y la segunda era un
defecto silencioso: el historial de un equipo habría quedado en otro cliente. **Y un costo cuadrático**:
aplicar los 3827 reportes tardaba 686 s y tarda 53, soltando el contexto de persistencia por tramos.
Medido en una prueba temporal contra PostgreSQL, que no se commitea porque lee datos reales.


## [2026-11-19] ingest | Lo que el reporte dice, en un solo documento (`V59`)

El usuario pidió revisar el esquema por demasiado acoplado, y se trabajó sobre un artifact con el diagrama
entero —antes, cambios y después, cada cambio con su casilla y su SQL—, que quiere usar para todo cambio de
base futuro. Salió `V59`: **el reporte es una fila** y lo que dice va en `t_contenido`. Salen
`dato_verificacion`, `patron_verificacion_reporte`, `paso_reporte` y `accesorio_reporte` y quince columnas;
el esquema pasa de **36 tablas, 50 foráneas, 70 `CHECK` y 11 índices únicos parciales** a **32, 41, 57 y 8**,
y se queda **sin ninguna foránea compuesta**. Ver [[esquema-bd-malphasos]], [[dominio-reporte-servicio]] y
[[decisiones-tecnicas-malphasos]].

**Ensayada sobre una copia de desarrollo antes de escribir el código**: las 9761 lecturas vigentes, 2711
patrones, 19 931 pasos y 3121 accesorios pasan sin perder un valor, comparados uno a uno. **Y el ensayo cazó
un defecto de la propia migración**: el `CHECK` de la forma del documento dejaba pasar uno sin `pasos`,
porque `jsonb_typeof` de una clave que falta es `NULL` —la trampa que este proyecto ya pagó en `V8`—.

**El API y el frontend no cambian**: el agregado tampoco, salvo el tope de ocho cifras enteras de una
lectura, que era el `numeric(12,4)` de la tabla. **1728** pruebas en el backend, 152 clases, cero fallos
—eran **1741**: salieron las que probaban restricciones de las tablas quitadas, cuyas reglas ya tenían
prueba en el dominio—. Una mutación del filtro de lo vigente la mató `laLecturaCorregidaSeRetira`.

**Lo que queda**: los patrones por verificación y por orden, que esperaban sobre la `V59` anterior, se
rehacen como `V60` sobre este modelo —`desdeOrden` va dentro del documento—.

## [2026-11-19] ingest | Los patrones de cada verificación y de cada orden (`V60`)

Lo que el usuario pidió al principio de la sesión: que el ingeniero deje de escoger entre todos los patrones.
`V60` trae las dos tablas, escritas el día anterior como `V59` y rehechas sobre el reporte en un documento:
`patron_verificacion`, que nace con los **83** pares del historial leídos de `t_contenido` —los mismos que
daban las filas de antes—, y `patron_orden_trabajo`, vacía. La marca de origen no pidió columna: `V59` ya
escribe `desdeOrden` en cada patrón. Ver [[decisiones-tecnicas-malphasos]] y [[esquema-bd-malphasos]]; el
esquema pasa a **34** tablas y **46** foráneas.

**La batería cazó lo que el ensayo no**: la foránea de la orden al tipo no tenía índice que la encabezara, y
`ForeignKeyIndexContractTest` lo exige desde `V42`. El borrador del día anterior traía el mismo hueco.
**1732** pruebas en el backend, 153 clases, cero fallos. **Y una razón de [[esquema-bd-malphasos]] era
falsa**: la aprobación de una orden no apunta a `persona` «para seguir valiendo si lo relevan» —relevar no
borra la fila—, sino para no copiar el cliente. Corregida dejando constancia.

**Lo que queda**: ninguna línea de código usa todavía las dos tablas. Siguen el catálogo de patrones por
verificación con su pantalla, el filtro y la regla en el reporte, los patrones de la orden con su asignación
automática y sus pantallas. Ver [[hoja-de-ruta-producto]].

## [2026-11-19] ingest | El catálogo de patrones por verificación (tanda 1)

La tanda 1 de [[hoja-de-ruta-producto]]: el agregado `VerificationStandards`, dos rutas bajo el tipo de
equipo, Catálogo › Tipos › «Patrones» con una casilla por patrón en cada verificación, y dos piezas que nadie
pidió y sin las que la lista se rompía: **la verificación que se rehace al redeclarar hereda los patrones de la
de su magnitud**, y **la carga de datos anota los pares** de cada reporte histórico, como hizo `V60`. Ver
[[decisiones-tecnicas-malphasos]].

**1756** pruebas en el backend, 157 clases, y **874** en el frontend, cero fallos. Cuatro mutaciones, las
cuatro muertas: sin la herencia, sin el rechazo del retirado, sin la anotación de la carga y con un filtro que
escondía un patrón elegido.

**Lo que queda**: el reporte sigue ofreciendo todos los patrones —tanda 2—, y el par del monitor de signos
vitales con el simulador de SpO2 lo quita el usuario desde la pantalla, cuando la base de desarrollo pase a
`V60`.


## [2026-11-19] ingest | El reporte admite solo los patrones del catálogo (tanda 2)

La tanda 2 de [[hoja-de-ruta-producto]]: poner un patrón en una verificación de un reporte exige que el
catálogo lo admita **en esa verificación**, por el puerto de entrada de `equipment`; una verificación sin
ninguno declarado no admite ninguno, y lo que un borrador ya tenía se queda. La tabla de verificación ofrece
solo los admitidos y vigentes, y avisa cuando el catálogo no declara ninguno. Ver
[[decisiones-tecnicas-malphasos]].

**1758** pruebas en el backend, 157 clases, y **875** en el frontend, cero fallos. Tres mutaciones, las tres
muertas: sin la guarda, sin comparar la verificación y sin el filtro de la pantalla.

**Lo que queda**: los patrones de la orden por tipo —tanda 3— y sus pantallas —tanda 4—.

## [2026-11-19] ingest | Los patrones de la orden por tipo de equipo (tanda 3)

La tanda 3 de [[hoja-de-ruta-producto]]: el agregado `WorkOrderStandards` en `work-order`, con su `GET` y su
`PATCH` por tipo; el único patrón vigente que la orden pone sola al entrar el primer equipo de un tipo; la
limpieza al salir el último; y el reparto a los borradores de ese tipo, por verificación, marcado
`desdeOrden` —que entra en el dominio del reporte y en su API— y nunca sobre lo puesto a mano. Para no caminar
la cadena del catálogo equipo por equipo, `equipmentTypesOf` da el tipo de varios en una consulta. Ver
[[decisiones-tecnicas-malphasos]].

**1797** pruebas en el backend, 163 clases, y **875** en el frontend, cero fallos. Dieciocho mutaciones y
**una superviviente**: el filtro de `desdeOrden` en el distribuidor repetía la guarda del agregado, que es la
que decide y está probada. Se quitó el duplicado en vez de escribirle una prueba que no podía fallar.
**Y el contrato de identidad de los agregados pidió un solo campo incluido**: la orden y el tipo van en una
`Clave`, sin tocar la prueba.

**Lo que queda**: las pantallas de la orden —tanda 4—. El frontend ya tiene los tipos regenerados.

## [2026-11-19] ingest | Las pantallas de los patrones de la orden (tanda 4)

La tanda 4 y última de [[hoja-de-ruta-producto]] en el plan de los patrones: `ordenes/:id/patrones`, con un
bloque por tipo que pregunta al catálogo qué admite y se guarda solo, varios patrones por tipo, y «Patrones de
la visita» en la ficha de la orden, con nombres y con el enlace mientras no se ejecute —solo con
`equipment.read`—. Ver [[decisiones-tecnicas-malphasos]].

**886** pruebas en el frontend, 65 archivos, cero fallos; el backend no cambió (**1797**). Ocho mutaciones,
las ocho muertas, tras afianzar una prueba que no habría visto ofrecer un patrón que el catálogo no admite.

**Con esto el plan de los patrones está completo**: el catálogo por verificación, el reporte que solo admite
esos, la orden que los reparte por tipo y sus pantallas.

## [2026-11-20] ingest | El catálogo, rehecho para cientos de filas

Mejoras del frontend pedidas una a una por el usuario tras probar la versión con los patrones: buscadores en
equipos del catálogo, tipos y modelos; los tipos ordenables en los dos sentidos; los formularios de alta tras
un botón; el modelo que se crea eligiendo tipo y luego marca, y crea la combinación si falta; el alta de un
tipo con sus marcas y modelos, y en dos columnas. Antes, el favicon de MalphasOS. Ver
[[decisiones-tecnicas-malphasos]].

**921** pruebas en el frontend, 65 archivos, cero fallos; el backend no cambió (**1797**). Cada cambio se
mutó: **dos supervivientes** —que la marca vuelva a desactivarse al quitar el tipo, y que plegar una sección
la oculte de verdad— y las dos tienen ya su prueba. Una mutación no compiló y se repitió de otra forma, porque
un arnés que no mide nada no puede contar como muerte.

**La rama sigue abierta**: el usuario tiene más cambios del frontend en la misma línea.

## [2026-11-22] ingest | El frontend en una ventana estrecha, la campanita y reactivar personas

Se cierra la rama `feat/frontend-improvements`, con **32** commits desde el 2026-11-20: el catálogo rehecho
—ya anotado aquí ese día—, los retoques de los PDF, **la campanita de avisos**, **el frontend en una ventana
estrecha** —el reporte por el ancho de su caja, y los listados y el catálogo desplazándose de lado con su
barra—, **«Por aprobar» solo desde que existe la aprobación**, **reactivar a una persona retirada** —la única
pieza de backend, con su ruta y su contrato— y **los patrones de la orden solo para los tipos que se
verifican**. Las decisiones, en [[decisiones-tecnicas-malphasos]]; la campanita y RF-41, en
[[hoja-de-ruta-producto]]; reactivar, en [[modelo-de-permisos]].

**979** pruebas en el frontend, 67 archivos, cero fallos. **1820** en el backend, **163** clases, cero fallos,
medidos borrando `target/surefire-reports` y `target/test-classes` antes. Se mutó el orden de la reactivación,
la regla de los patrones y la de la aprobación: las tres pruebas fallan sin su regla.

## [2026-11-22] ingest | El corte de la aprobación pasa al servidor

Revisando si la carga de datos seguía bien tras `V59` y `V60` —lo está: `V60` la adaptó el mismo día, con
`62bcdb5b`— apareció que el historial cargado salía «por aprobar» y que el frontend lo tapaba con una fecha
fija que en el servidor en línea no serviría. El corte es ahora `APP_APPROVAL_SINCE`; ver
[[decisiones-tecnicas-malphasos]], corregida.

**1828** pruebas en el backend, **164** clases, cero fallos; **980** en el frontend. Se mutó el filtro del
servidor y la regla de la pantalla: las dos tienen prueba que falla sin ellas.

## [2026-11-22] ingest | La versión 1.2.0

El usuario pidió el tag tras cerrar las mejoras del frontend y el corte de la aprobación. Como la 1.1.0 nunca
se etiquetó y desde ella entraron `V59`, `V60`, el catálogo rehecho, la campanita y reactivar personas, se
eligió **`v1.2.0`** sobre el `main` de hoy, con las versiones subidas y su entrada en el `CHANGELOG`, que
pide respaldar antes de actualizar —`V59` conserva solo lo vigente de cada reporte— y poner
`APP_APPROVAL_SINCE`. La 1.1.0 se queda sin tag.

## [2026-11-22] ingest | El resumen de la orden en .xlsx, y el registro de lo provisional

Para la v1.2.1, el ZIP de los informes de una orden lleva también `orden-XXXXXX.xlsx`, **provisional** hasta que
una aplicación externa lo haga: un módulo aparte, `orderworkbook`, enganchado por
`WorkOrderArchiveExtension`. Entró la nota [[piezas-provisionales]] —58 notas—, pedida por el usuario para que
sea fácil reconocer y retirar esta parte, enlazada desde el índice, desde [[decisiones-tecnicas-malphasos]] y
desde el `CONVENCIONES.md` de la raíz, que es lo que carga cada sesión.

**1834** pruebas en el backend, **165** clases, cero fallos; el frontend no cambió. El .xlsx se escribió y se
volvió a leer en las pruebas, y se abrió con LibreOffice.

## [2026-11-22] ingest | La versión 1.2.2

Dos retoques de la ficha de la orden pedidos por el usuario, en la rama `feat/frontend-improvements`
reabierta: el botón de reporte de cada equipo pegado a la derecha cuando la fila se parte, y «También firma
el recibido» como recuadro que se pone en tinta, igual que el alcance de la firma del reporte —ver «Una
ventana estrecha no es un teléfono» en [[decisiones-tecnicas-malphasos]]—. Solo frontend.

## [2026-11-23] ingest | La historia adicional de un equipo (V61)

Lo que otras empresas le hicieron a un equipo, anotado desde su hoja de vida y mezclado por fecha con los
reportes, con el permiso nuevo `equipment-history.write` que tiene también el supervisor del cliente. Y el
número del reporte en cada línea del historial. Tocadas [[decisiones-tecnicas-malphasos]],
[[esquema-bd-malphasos]] —35 tablas—, [[hoja-de-vida]] y [[modelo-de-permisos]]; el cambio está también en
el artifact del esquema.

**1861** pruebas en el backend, **169** clases, cero fallos; **986** en el frontend. Se mutó la unión del
listado y el orden del historial: las dos tienen prueba que falla sin ellas.


## [2026-11-25] ingest | La auditoría con SonarQube y la cobertura con JaCoCo

SonarQube sobre el backend: seis records con `byte[]` que comparaban por referencia, arreglados y fijados
por una prueba parametrizada mutada, y un `@BeforeEach` duplicado; cinco falsos positivos y seis code smells
dejados a propósito. JaCoCo entra midiendo sin umbral —90 % de cobertura—. Y una prueba de carga con JMeter,
sin errores hasta 200 hilos, cuyas evidencias viven en `raw/`, fuera del repositorio. Tocada
[[decisiones-tecnicas-malphasos]].

**1879** pruebas en el backend, **170** clases, cero fallos; el frontend no cambió.

## [2026-11-26] ingest | Producción detrás del Caddy del servidor

El servidor en línea ya tiene un Caddy para sus otras aplicaciones, así que `docker-compose.prod.yaml` deja
el suyo: ningún servicio publica puertos, y el frontend, el backend y Keycloak se unen a la red externa `web`
con alias `malphasos-*`, siguiendo el compose de otra aplicación del mismo servidor que dio el usuario. Sale
`docker/caddy/` entero, incluida la instalación en la red local, y los registros de cada contenedor quedan
acotados. Las rutas pasan a `DESPLIEGUE.md` como el bloque que se pega en el Caddyfile del servidor.
Tocadas [[docker-compose]] y [[hoja-de-ruta-producto]].

**Probado levantándolo**: la pila de producción con `localhost` y un Caddy aparte en la red `web` con el
bloque copiado de la guía. El frontend, el API —401 sin token—, el emisor de Keycloak en `https://` y la
consola bloqueada con 404, todo a través de ese Caddy.

## [2026-11-28] ingest | El registro INVIMA deja de ser único (V62)

Al poner los registros INVIMA de los modelos de la migración apareció que la unicidad de `V5` era falsa: un
registro sanitario cubre varios modelos de un producto. `V62` quita `UQ_modelo_invima`, la entidad deja de
declararla y la prueba de esquema exige ahora que dos modelos compartan registro; sin `V62` falla. Tocadas
[[decisiones-tecnicas-malphasos]] y [[esquema-bd-malphasos]] —62 migraciones—; el cambio está también en el
artifact del esquema.

**1879** pruebas en el backend, **170** clases, cero fallos —la prueba cambió, no se sumó ninguna—; el
frontend no cambió.

## [2026-11-28] ingest | El PDF en un teléfono, dibujado con pdf.js

La hoja de vida y el informe no se veían en un teléfono: Chrome en Android no pinta un PDF en un `<iframe>`.
Un visor compartido dibuja las hojas con pdf.js en un teléfono y deja el del navegador en un ordenador; el
trabajador `.mjs` necesitó su tipo en `nginx.conf`. Tocada [[decisiones-tecnicas-malphasos]].

**990** pruebas en el frontend —cuatro nuevas del visor—, cero fallos; el backend no cambió.

## [2026-12-03] ingest | Una orden, un supervisor del cliente (V63)

La ficha de la orden, la del reporte y el informe enseñaban a todos los supervisores del cliente. Decidido por
el usuario: la orden guarda el suyo y solo él la aprueba, y los informes de la migración llevan el que dice su
Excel. `V63` añade `orden_trabajo.k_id_supervisor`, en cascada al actualizar —lo exigió la prueba de las
foráneas hacia `persona`, que la cazó sin la cláusula—, y rellena las que había sin adivinar. El formato de
carga admite `supervisor` en cada orden. Tocadas [[dominio-orden-trabajo]], [[decisiones-tecnicas-malphasos]]
y [[esquema-bd-malphasos]] —63 migraciones, 48 foráneas; su descripción decía 34 tablas y 46 foráneas, y ya
eran 35 y 47—; el cambio está también en el artifact del esquema.

**1900** pruebas en el backend, **171** clases, cero fallos; **999** en el frontend, cero fallos. Dos
mutaciones muertas: el relleno por aprobación de `V63` y la regla de que solo aprueba el de la orden en la ficha.

## [2026-12-03] ingest | El código interno de un equipo es su identificador corto (`V64`)

Decidido por el usuario sobre la propuesta del artifact del esquema: el código interno es el comienzo del
identificador del equipo, calculado y único; el texto del cliente pasó a la placa de inventario —ocupándola,
quedándose uno o uniéndose con « · »—; los informes cerrados imprimen el código corto. Fuera del alta, del API
de escritura y del formato de carga; el conversor de `raw/` lo une a la placa. Los patrones no cambian.
Tocadas [[esquema-bd-malphasos]], [[decisiones-tecnicas-malphasos]], [[dominio-equipo-mantenimiento]],
[[hoja-de-vida-formato-impreso]] y [[hoja-de-ruta-producto]], con sus correcciones fechadas.

Aplicada en desarrollo tras respaldar la base y los 2031 códigos en `raw/`: las 2031 filas quedaron como la
regla dice, contrastadas una a una contra el respaldo.

**1903** pruebas en el backend, **172** clases, cero fallos; **999** en el frontend, cero fallos (la rama
sale de `main`, sin los retoques de `feat/visual-improvements`).

## [2026-12-03] ingest | El tipo de equipo deja de llevar valor de mantenimiento (`V65`)

Pedido por el usuario: fuera de la base, el agregado, el API, los formularios del tipo y el formato de carga. En
desarrollo los 247 tipos lo tenían en 0; la base se respaldó en `raw/` antes de aplicarla. Las pruebas que siembran
un esquema viejo conservan la columna, y las dos que siembran el viejo y el de hoy miran si existe. Tocadas
[[decisiones-tecnicas-malphasos]], [[esquema-bd-malphasos]], [[hoja-de-vida-formato-impreso]] y
[[migracion-equipment-hallazgos]]; en el wiki de la documentación, RF-22 y RF-45 quedan como desviación.

**1901** pruebas en el backend, **172** clases, cero fallos; **999** en el frontend, cero fallos.

## [2026-12-03] ingest | Retoques de las pantallas de la orden

La barra de añadir equipos fija al pie, el buscador de áreas, el botón «Marque los equipos», la lupa que busca
en los equipos de la orden y la fila oscura al elegir patrones, pedidos por el usuario. Tocada
[[decisiones-tecnicas-malphasos]], con la trampa de Tailwind de una clase fija contra una condicional.

**1011** pruebas en el frontend, cero fallos; el backend no cambió.

## [2026-12-03] ingest | La ficha de la orden según su estado, los pasos sin casilla y el informe técnico

Pedidos por el usuario. En el frontend, el «Continuar» rojo, la explicación por estado junto a la lupa, la orden
anulada que bloquea sus reportes abiertos —ejecutar no miraba si estaba activa—, el listado vacío a todo lo
ancho y los pasos del protocolo que se marcan pulsando la fila. En el PDF, «Informe técnico N.º …», la banda
repetida en cada página de la hoja 1, el pie numerado en el margen de la página, las marcas de agua fijas y
centradas, y las firmas que pasan de página con lo que se hizo. Dos arreglos en `ClosingAtBottom`: ignora el
texto girado y no acepta una bajada que añada páginas. Tocadas [[decisiones-tecnicas-malphasos]] y
[[hoja-de-ruta-producto]], donde se corrige el título fijo del informe.

**1904** pruebas en el backend, **171** clases, cero fallos; **1021** en el frontend, cero fallos.

## [2026-12-03] ingest | La hoja de vida como el informe, y retoques del alta de equipos

Pedidos por el usuario: el QR y la cabecera de la hoja de vida al estilo del informe, su segunda hoja con el número
a la derecha, la cabecera y el escudo en cada página de continuación, la descripción corta del historial, los
filtros de Equipos por nombre, las filas centradas en las tablas de áreas y de equipos de un área, y el panel
«Crear un modelo» con el tipo del formulario, el «+» de marca y fabricante y las marcas agrupadas. Tocada
[[decisiones-tecnicas-malphasos]], con la trampa de `target/classes` al cambiar de rama.

**1910** pruebas en el backend, **172** clases, cero fallos; **1027** en el frontend, cero fallos.

## [2026-12-04] ingest | La lista de órdenes, ligera y por tandas

Pedido por el usuario, que la notaba lenta con 2811 órdenes. Medido en el navegador: 384 peticiones al abrirla, unas
165 por sedes sueltas, y las 2811 filas pintadas de golpe al pulsar «Todas», que no pedía nada al servidor. Cada
orden de un listado trae ahora los nombres de su cliente y su sede y su fecha de ejecución, sin el documento
congelado, que solo trae la ficha; la tabla se pinta de 15 en 15 con la directiva común `appAlLlegar`. Abrirla hace
9 peticiones. Tocadas [[decisiones-tecnicas-malphasos]] y [[arquitectura-frontend-malphasos]].

**1912** pruebas en el backend, **173** clases, cero fallos; **1033** en el frontend, cero fallos.

## [2026-12-04] ingest | Equipos también se recorre bajando

Pedido por el usuario. Equipos ya pedía páginas al servidor y nada por fila; cambian «Anterior» y «Siguiente» por
tandas de 15 pedidas al bajar, con `injectInfiniteQuery` y `appAlLlegar`. Tocada [[decisiones-tecnicas-malphasos]].

**1035** pruebas en el frontend, cero fallos; el backend no cambió.

## [2026-12-04] ingest | Clientes, contado en el servidor y por tandas

Pedido por el usuario. La lista bajaba los clientes con sus contactos, las sedes con sus áreas, los equipos por área
y las 1350 ciudades para nombrar 20, y lo cruzaba en el navegador. Ahora `GET /clients/overview` lo cuenta en el
servidor, con los equipos de `equipment` por `ClientEquipmentStatsPort`, y la pantalla lo pide de 15 en 15 al bajar.
Tocada [[decisiones-tecnicas-malphasos]].

**1923** pruebas en el backend, **175** clases, cero fallos; **1040** en el frontend, cero fallos.

## [2026-12-04] ingest | Personas, armado en el servidor y por tandas

Pedido por el usuario. La lista bajaba las 157 personas enteras y los 108 clientes enteros para decir de quién es
cada supervisor, y buscaba, filtraba y contaba en el navegador. Ahora `GET /persons/overview` arma cada fila en el
servidor, con los clientes de `client` por `PersonSupervisedClientsPort`, y la pantalla lo pide de 15 en 15 al
bajar. Tocada [[decisiones-tecnicas-malphasos]].

**1934** pruebas en el backend, **177** clases, cero fallos; **1048** en el frontend, cero fallos.

## [2026-12-04] ingest | Catálogo › Tipos, armado en el servidor, y las pestañas contadas

Pedido por el usuario. Cualquier pestaña del catálogo bajaba las siete listas enteras —1,7 MB— para contar las
pestañas, y Tipos además los protocolos de cada tipo con su texto repetido. Ahora `GET /catalog/counts` da los siete
números y `GET /equipment-types/overview` cada tipo con sus modelos y su protocolo contados, de 15 en 15 al bajar.
Tocada [[decisiones-tecnicas-malphasos]].

**1942** pruebas en el backend, **179** clases, cero fallos, medidas antes de añadir la prueba unitaria del servicio
—tres más, en verde por separado—; **1053** en el frontend, cero fallos.

## [2026-12-04] ingest | Catálogo › Marcas, pintado por tandas

Pedido por el usuario. Marcas bajaba 534 marcas de tres campos —unos 45 KB, sin cruces— y las pintaba todas con sus
botones. Se pintan de 15 en 15 al bajar, con la lista entera en memoria para buscar y ordenar al instante; sin
endpoint nuevo. Tocada [[decisiones-tecnicas-malphasos]].

**1057** pruebas en el frontend, cero fallos; el backend no cambió.

## [2026-12-04] ingest | Catálogo › Fabricantes, pintado por tandas

Pedido por el usuario. Fabricantes pintaba los 534 con sus botones, y nombraba el país de cada fila recorriendo los
249 países dos veces por fila. Se pintan de 15 en 15 al bajar y el país sale de un mapa. Ninguno de los 534 tiene
país en la base de desarrollo. Tocada [[decisiones-tecnicas-malphasos]].

**1061** pruebas en el frontend, cero fallos; el backend no cambió.

## [2026-12-04] ingest | Catálogo › Equipos, armado en el servidor

Pedido por el usuario. Equipos bajaba los 880 equipos sin nombres, los 247 tipos enteros y las 534 marcas —unos 440
KB— para nombrar cada fila. Ahora `GET /equipments/overview` los nombra, busca, ordena y pagina, la pantalla los pide
de 15 en 15 al bajar, y los tipos y las marcas esperan a que se abra el alta. Tocada [[decisiones-tecnicas-malphasos]].

**1948** pruebas en el backend, **180** clases, cero fallos; **1063** en el frontend, cero fallos.

## [2026-12-04] ingest | Catálogo › Modelos, armado en el servidor

Pedido por el usuario. Modelos bajaba más de un mega —los 1442 modelos enteros y cuatro listas más— para nombrar
cada fila con tres cruces. Ahora `GET /models/overview` la nombra, busca, ordena y pagina, la pantalla la pide de 15
en 15 al bajar, y las listas del alta esperan a que se abra, con el botón de crear esperándolas. Tocada
[[decisiones-tecnicas-malphasos]].

**1951** pruebas en el backend, **180** clases, cero fallos; **1072** en el frontend, cero fallos.

## [2026-12-04] ingest | Catálogo › Protocolos, pintado por tandas

Pedido por el usuario. Protocolos pintaba los 452 con sus descripciones al abrir. Se pintan de 15 en 15 al bajar,
con la lista entera en memoria para buscar, ordenar y avisar de los parecidos; sin endpoint nuevo. Tocada
[[decisiones-tecnicas-malphasos]].

**1077** pruebas en el frontend, cero fallos; el backend no cambió.

## [2026-12-05] ingest | Gotenberg con Chromium arrancado y menos reinicios

Pedido por el usuario, primera de cuatro mejoras de los PDF. Gotenberg arranca Chromium al subir y lo reinicia cada
1000 conversiones en vez de cada 100: la primera conversión baja de 0,28 s a 0,14 s. Solo los dos
`docker-compose`. Tocada [[decisiones-tecnicas-malphasos]].

## [2026-12-05] ingest | Las firmas del informe al pie en dos conversiones

Pedido por el usuario, segunda de cuatro mejoras de los PDF. Medido con 80 informes reales: se convertían 3,4 veces
de media porque bajar las firmas justo lo calculado las pasaba de página por medio píxel. Bajarlas un píxel menos
deja 2 conversiones y 410 ms por informe, contra 710. La hoja de vida no cambia. Tocada
[[decisiones-tecnicas-malphasos]].

## [2026-12-05] ingest | El ZIP de una orden, en paralelo y fuera de la transacción

Pedido por el usuario, tercera de cuatro mejoras de los PDF. El ZIP compone en una transacción de solo lectura y
convierte después, uno a uno por defecto: el servidor en línea tiene dos vCPU, y medido con Gotenberg limitado a dos
CPU, convertir en paralelo es más lento. Con doce núcleos y dos hilos, una orden de 33 informes baja de 12,3 s a 8,2. Tocada [[decisiones-tecnicas-malphasos]].

## [2026-12-05] ingest | El PDF de un informe cerrado se convierte una vez

Pedido por el usuario, cuarta de cuatro mejoras de los PDF. El PDF de un informe cerrado se guarda en disco con la
huella de su HTML, se genera al cerrar y los históricos al pedirlos: el ZIP de una orden de 30 informes pasa de 13,6
s a 0,5 la segunda vez. El cierre vuelve a tener un consumidor de evento, el primero desde `V52`, y se corrigió
donde el wiki decía que no había ninguno. Tocadas [[decisiones-tecnicas-malphasos]] y [[hoja-de-vida]], más
`CONVENCIONES.md` y `DESPLIEGUE.md`.

## [2026-12-05] ingest | La hoja de vida acierta a la segunda

Pedido por el usuario. La hoja de vida tardaba unos 0,44 s, casi todo en Gotenberg, con 2,27 conversiones de media:
cuando las firmas quedaban solas en su página, las primeras filas de relleno caían en el hueco de la anterior.
Ahora mide ese hueco en el primer PDF y acierta a la segunda: 1,87 de media, y el percentil 90 de 665 ms a 503.
Tocada [[decisiones-tecnicas-malphasos]].

## [2026-12-05] ingest | La hoja de vida como ficha

Pedido por el usuario sobre una maqueta. La hoja de vida se abre como ficha con el diseño del reporte, y el PDF
detrás de «Ver documento», en su página. La foto pasa a su componente, que se aclara al arrastrar, y la historia
adicional a la columna oscura. Rango, resolución, el próximo servicio, «Verificación metrológica» y el texto de
«Otro» quedan anotados como pendientes de backend. Tocadas [[decisiones-tecnicas-malphasos]] y
[[hoja-de-ruta-producto]].

**1099** pruebas en el frontend, cero fallos; el backend no cambió.

## [2026-12-05] ingest | La hoja de vida impresa, retocada

Pedido por el usuario sobre la plantilla actual, en un artifact: el UUID en la fila de estado, el cliente a la
izquierda y el equipo a la derecha con su riesgo y su área, «Definición y uso», las características de dos en
dos, los cuidados y la limpieza aparte y la empresa del encabezado en una línea. Y el historial separa con «·» y
no con «Además:». Tocada [[decisiones-tecnicas-malphasos]].

## [2026-12-05] ingest | La historia adicional admite verificación metrológica y dice qué fue un «Otro»

Primer pendiente de backend de la hoja de vida como ficha, con `V66`: el tipo `VERIFICACION_METROLOGICA` y
`n_otro_tipo`, obligatorio en las nuevas de tipo Otro. Decididos los otros dos: rango y resolución por modelo, y
el próximo servicio como el último preventivo más su periodicidad. Tocadas [[decisiones-tecnicas-malphasos]],
[[hoja-de-ruta-producto]] y [[esquema-bd-malphasos]], y la lista de migraciones de `CONVENCIONES.md`.

## [2026-12-05] ingest | El rango y la resolución, en la ficha técnica del modelo

Segundo pendiente de backend de la hoja de vida, con `V67`: `t_rango` y `t_resolucion` en `modelo`, como los del
equipo patrón de `V29`, de la ficha técnica a la hoja de vida y la carga. Queda el próximo servicio. Tocadas
[[decisiones-tecnicas-malphasos]], [[hoja-de-ruta-producto]] y [[esquema-bd-malphasos]], y la lista de migraciones
de `CONVENCIONES.md`.

## [2026-12-05] ingest | El próximo servicio, en la pestaña de la hoja de vida

Sin migración: cada línea del historial lee la periodicidad de la orden del documento congelado del reporte,
y la hoja de vida calcula el próximo desde su último preventivo. La regla del informe se mudó a `equipment`
(`ServiceInterval`) para que los dos digan lo mismo. Solo la pestaña; el PDF, pendiente de decidir. Tocadas
[[decisiones-tecnicas-malphasos]] y [[hoja-de-ruta-producto]].

## [2026-12-05] ingest | Editar los datos de un equipo desde su hoja de vida

«Editar datos del equipo» en la columna oscura de la ficha, con una ventana para la placa, el proveedor, la
fecha y el valor de compra y la serie real de uno con la provisional. Sin cambios en el backend. Tocada
[[decisiones-tecnicas-malphasos]].

## [2026-12-05] ingest | Corregir el modelo y la serie de un equipo que nada cita

Sin migración: un puerto que contesta `report`, la consulta del uso al abrir la ventana de edición y la corrección
con dos códigos nuevos. La cascada del alta pasó a `cascadaDeModelo`, compartida. Tocada
[[decisiones-tecnicas-malphasos]].

## [2026-12-05] ingest | La hoja de vida en un teléfono

El estado primero, la fila Editar · Foto · Historia, las secciones plegables, el historial en tarjetas, y la
ventana de editar que sigue flotando sobre la ficha; solo por debajo de `md`. Tocada [[decisiones-tecnicas-malphasos]].

## [2026-12-05] ingest | Los reportes de un equipo, en una ventana sobre su hoja de vida

Resumen, filtro por estado y lista por año, en una ventana que se abre desde la ficha. Tocada
[[decisiones-tecnicas-malphasos]].

## [2026-12-05] ingest | La hoja de vida en PDF, en una ventana sobre la ficha

«Ver documento» abre el PDF en una ventana, con el visor de siempre. Tocada [[decisiones-tecnicas-malphasos]].

## [2026-12-06] ingest | El número de la hoja de vida termina en el UID

`V68`. Tocadas [[decisiones-tecnicas-malphasos]] y [[esquema-bd-malphasos]].

## [2026-12-09] ingest | Cómo se reparte el informe en hojas

Dos partes, cada una en hoja nueva; la que cabe entera no se parte y la que no, se reparte sin pasar del 75 %. Un
guion en `informe.html`, probado antes en una maqueta con 40 informes reales. Y el resumen del servicio, el trabajo
complementario y la portada sin el número de la hoja de vida. Tocada [[decisiones-tecnicas-malphasos]].

## [2026-12-09] ingest | «Añadir equipos», en una ventana sobre la ficha de la orden

`VentanaAgregarEquipos` envuelve `AgregarEquipos` con `enVentana`; la ruta se queda. Tocada
[[decisiones-tecnicas-malphasos]].

## [2026-12-09] ingest | Las siglas se recalculan solas; editar cliente y nueva sede en ventanas

`ClientService.update` recalcula las siglas al cambiar la razón social; sale la ruta de corregirlas y
`ERR_CLIENT_008`. Tocada [[decisiones-tecnicas-malphasos]].

## [2026-12-09] ingest | Los listados con recuadros, panel de filtros y altas en ventana

Clientes, catálogo y órdenes con recuadros y panel de filtros resueltos en el servidor, las altas en
ventanas, el reporte con su informe en ventana y la hoja de vida impresa retocada. Tocada
[[decisiones-tecnicas-malphasos]].

## [2026-12-09] ingest | Un correctivo no tiene periodicidad (V69)

La base la prohíbe en el correctivo y la exige en el preventivo y la calibración; la migración se la quita a los
604 correctivos de desarrollo y no toca los documentos congelados. La carga la descarta. Tocadas
[[decisiones-tecnicas-malphasos]] y [[esquema-bd-malphasos]].

## [2026-12-10] ingest | La plantilla de calibración de cada tipo (V70)

Seis tablas: plantilla, parámetros, pruebas, puntos con su EMP, patrones de cada parámetro e incertidumbre del
patrón. Una solución para todos los tipos; conformidad por aceptación simple y GUM en cuadratura. Primer lote de
cinco, hecho con los subagentes del proyecto. Recontadas las cifras del esquema sobre `V70`: 41 tablas, 57
foráneas, 13 únicos parciales; `verificar-esquema.py` en 0. Tocadas [[esquema-bd-malphasos]],
[[decisiones-tecnicas-malphasos]], [[hoja-de-ruta-producto]] y [[dominio-equipo-mantenimiento]].

## [2026-12-10] ingest | Las lecturas y el cálculo de la calibración, dentro del reporte (lote 2, sin migración)

`t_contenido` v2 con un bloque `calibracion` y `t_documento` v3 con la plantilla congelada; nada calculado se
guarda, `GumCalculator` recalcula. `CalibrationEligibility`: un borrador de una orden de calibración con plantilla
declarada es calibración desde que nace. El patrón copia su U y su k al elegirlo —excepción a `V51`—. Reloj de la
empresa en `America/Bogota` para el cierre, la firma de quien recibe y la aprobación. `SaneDecimal` cierra un
hueco de denegación de servicio que ya estaba en las lecturas de verificación. Sin tag ni despliegue hasta el PDF.
Sigue `V71` (puntos sin nominal), más grande de lo previsto. Mergeado por `2869ee15`; 2528 `<testcase` medidos por
el orquestador sobre `cde7755c`, no recontados en esta pasada. Corregido el índice, que seguía en 32 tablas sobre
`V59`. Deuda recontada con su receta: 105 filas, 56 tachadas, 49 abiertas. Tocadas [[decisiones-tecnicas-malphasos]],
[[dominio-reporte-servicio]], [[esquema-bd-malphasos]], [[hoja-de-ruta-producto]] y [[deuda-tecnica-y-riesgos]].

## [2026-12-11] ingest | Puntos de calibración sin valor nominal (V71)

Un punto de exactitud o de repetibilidad puede no tener nominal —un punto libre— y el error se calcula contra la
lectura del patrón que el ingeniero anota en el reporte, una por punto: lo que una calibración por comparación
—termohigrómetro, termómetro de nevera— necesita. `CHK_punto_calibracion_valor_o_posicion` pasa a
`CHK_punto_calibracion_posicion_sin_valor` y solo afloja: ninguna tabla, columna ni índice nuevos, sin relleno.
`t_contenido` sigue en la versión 2 con una clave `lecturaPatron` opcional y `t_documento` en la 3. Decididas por el
usuario el 2026-12-10 cinco cosas, entre ellas que el presupuesto de incertidumbre no cambia. Mergeado por
`ca08e121` (13 commits); 2579 `<testcase` medidos por el agente que limpió la rama sobre `44e7cb2a`, no recontados
en esta pasada; aplicada en la base de desarrollo, Flyway 70 a 71. Las pantallas del catálogo, con el nominal
opcional, siguen en una rama sin mergear. Corregidas por el camino frases de [[decisiones-tecnicas-malphasos]],
[[esquema-bd-malphasos]], [[dominio-reporte-servicio]], [[dominio-equipo-mantenimiento]] y [[hoja-de-ruta-producto]]
que daban por pendiente el cálculo contra el nominal. Deuda recontada con su receta: 106 filas, 57 tachadas, 49
abiertas (cierra la del error contra el nominal; no abre ninguna). `verificar-esquema.py` no se ejecutó: exige la
base en marcha y esta pasada no toca Docker, y `V71` no añade ni quita columnas. Notas del wiki: 58, sin cambio.

## [2026-12-11] ingest | Como mucho dos correos del cliente en los documentos (V72)

Decidido por el usuario: los reportes, los informes y las hojas de vida llevan los dos primeros correos vigentes del
cliente, sin que nadie los elija; el cliente puede tener más, y el informe ya cerrado también se recorta al
mostrarse —su `t_documento` no se reescribe—. `correo_cliente.i_orden` (`NOT NULL`, `CHK_correo_cliente_orden`, único
completo `UQ_correo_cliente_orden`, no parcial: la posición de un retirado no se reutiliza), relleno con el orden que
el cliente ya veía impreso y, de respaldo, `xmin` y `ctid`. El tope vive en `DocumentEmails.MAXIMO`. La ficha del
cliente oculta lo retirado y marca los dos que salen. Mergeado por `e3ea4bbf` (17 commits); aplicada en desarrollo:
72 migraciones, 99 correos de 73 clientes numerados sin huecos, tres clientes con 4, 7 y 10 correos, 1496 informes que
congelaron más de dos y 543 que congelaron la lista vacía. Recontado con `psql` de solo lectura sobre `V72`: 41
tablas, 57 foráneas (ninguna compuesta), **71** `CHECK` (70 hasta `V71`), 13 índices únicos parciales y 1 exclusión.
`verificar-esquema.py` en 0 con el diagrama de `correo_cliente` ya dibujado (217 columnas, 41 tablas). Tocadas
[[esquema-bd-malphasos]], [[decisiones-tecnicas-malphasos]], [[dominio-reporte-servicio]], [[dominio-cliente]],
[[hoja-de-vida]], [[hoja-de-vida-formato-impreso]] y [[hoja-de-ruta-producto]].

## [2026-12-11] ingest | Lo que la calibración imprime, como texto (sin migración)

La media y el error se redondean a la posición de la última cifra de la `U` —también a la izquierda de la coma— y con
la mitad alejándose del cero, «como Excel»; la `s` siempre con dos cifras significativas; todo viaja como cadena
(`CalibrationResponse.Printed`, `toPlainString()`, «-» ASCII en negativos), y la pantalla y el PDF futuro componen
«+», «−» y «±» sin calcular nada. `resolucion` vuelve a ser obligatoria en el `PATCH` de un parámetro y los puntos
pasan a opcionales (vacíos borran las lecturas); un punto o una lectura nulos son 400. Decidido también, sin construir
en `main`: «firmar» y «cerrar» separados con un aviso (pantalla en `feat/calibration-capture-screen`, sin mergear).
Corregida la decisión D6 del lote 2, que decía «los decimales de la `U`». Abierta en [[deuda-tecnica-y-riesgos]] la
fila de las pesas apiladas. Mergeado por `5cb00645` (11 commits). **Deuda recontada con su receta: 107 filas, 57
tachadas, 50 abiertas** (106, 57 y 49 antes de añadir la fila). **Pruebas: 2656 `<testcase` en 220 archivos XML,
cero fallos, medidas por el orquestador sobre el merge de las dos ramas antes de confirmar `5cb00645`**; esta pasada
no las recontó, ni las 1253 del frontend, medidas sobre la punta de la rama de los correos. Tocadas
[[decisiones-tecnicas-malphasos]], [[dominio-reporte-servicio]], [[hoja-de-ruta-producto]] y
[[deuda-tecnica-y-riesgos]]. Notas del wiki: 58, sin cambio.

## [2026-12-11] ingest | Calibración: patrones de la orden con parámetros, resultados congelados al cerrar y captura en pantalla

Tres merges del mismo día, ninguno con migración (la base sigue en `V72`; el directorio `db/migration` tiene 72
archivos, recontados). **`4eededf8`** (16 commits): la respuesta de los patrones de la orden trae los `parametros`
de la plantilla en una orden de calibración, la elección sigue siendo por tipo (decidido por el usuario) y el
único patrón que la orden pone sola cuenta solo los que llegan a un parámetro, con la regla en
`ReferenceStandard.incertidumbreParaCalibrarEl`. **`75dbc990`** (17 commits): «congelar al cerrar» —`t_documento`
versión 4 con `resultadosCalibracion` y el rango del equipo, `CalibrationSource`, el cierre evalúa una vez—, el
primer `mockStatic` del proyecto y la causa de una prueba intermitente (el mapeador ordena los patrones por
identificador al escribir). **`ba77c2ca`** (50 commits, solo frontend): la captura de la calibración, con las reglas
de los errores de guardado y dos convenciones de frontend (`linkedSignal`, la línea de estado junto al aviso).
Anotado como **decidido y en construcción, no construido**, el informe de calibración (lote 4). **Corregidas, con
rastro, afirmaciones que ya eran falsas**: «uno solo vigente» entre los admitidos de una calibración, «nada calculado
se guarda», «`t_documento` versión 3» (en `CONVENCIONES.md` de la raíz, [[decisiones-tecnicas-malphasos]],
[[dominio-reporte-servicio]] y [[esquema-bd-malphasos]]), las dos ramas de calibración «sin mergear» (queda una) y
«no hay captura de lecturas en `main`» en la fila de las pesas apiladas. **Deuda recontada con su receta: 110 filas,
57 tachadas, 53 abiertas** (107, 57 y 50 antes de añadir tres: un patrón de verificación ofrecido en un tipo que se
calibra, el `PATCH` que lee la plantilla dos veces y el camino de la versión 3). **Pruebas, no recontadas por esta
pasada**: 2743 `<testcase` en 224 archivos XML de Surefire, cero fallos, sobre el árbol combinado de `75dbc990`, y
1446 pruebas de frontend en 83 archivos sobre el de `ba77c2ca`, ambas medidas por el orquestador el 2026-12-11.
`verificar-esquema.py` no se ejecutó: exige la base en marcha y esta pasada no toca Docker, y ninguna columna
cambió. Tocadas [[hoja-de-ruta-producto]], [[deuda-tecnica-y-riesgos]] y [[arquitectura-frontend-malphasos]]. Notas
del wiki: 58, sin cambio.

## [2026-12-11] ingest | Calibración, por la tarde: el editor del catálogo, la aclaración propia (V73) y el PDF del informe

Tres merges, de la mañana a la tarde del mismo día, que **cierran los lotes 3 y 4 de la calibración**. **`0723511a`**
(28 commits, solo frontend): el editor de la plantilla de calibración de un tipo y las incertidumbres de un patrón en el
catálogo; nombres unificados (`ParametroDePlantilla` con `PlantillaDeCalibracionApi`, contra `ParametroDeCalibracion` con
`CalibracionApi`), **una sola consulta** de los patrones que admite cada parámetro y guardar una plantilla caduca la
calibración de todos los reportes abiertos. **`37667802`** (12 commits): **`V73`**, `empresa.t_aclaracion_calibracion`
—`varchar(2000)`, nula, sin valor por defecto, en blanco prohibido con `CASE`—, la pantalla de la empresa, el documento
congelado sin subir la versión, el constructor corto de `Empresa` retirado y la primera prueba de seguridad de `/company`
por rol. **`64841bd5`** (17 commits): el PDF del «Informe de calibración», que sustituye al técnico en un reporte de
calibración, con la regla del usuario de partir una prueba solo si no cabe en una hoja vacía, un semáforo justo que acota
toda conversión a Gotenberg (`app.pdf.parallel-conversions`) y `pdf()` convirtiendo fuera de la transacción de lectura;
`enFrase`, que no baja a minúscula una fórmula y no se rompe con un nombre que empieza en espacio. Decisiones, con su
porqué, en [[decisiones-tecnicas-malphasos]].

**Corregidas, con rastro, afirmaciones que ya eran falsas**: en `CONVENCIONES.md` de la raíz, «falta el PDF… `V73`,
propuesta», «las pantallas del catálogo… sin mergear» y la lista de ramas fuera de `main`; en
[[decisiones-tecnicas-malphasos]], tres frases de «sin mergear» y el título «decidido y en construcción» del informe, cuyo
texto se conserva debajo; en [[hoja-de-ruta-producto]], las filas 3 y 4 y la condición del tag; en [[dominio-reporte-servicio]],
«pendiente: el PDF»; en [[deuda-tecnica-y-riesgos]], la frase «solo cuando entre la rama» de la fila del error contra el
nominal y «sin que nada lo recorra» de la del documento de la versión 3 (la recorre ahora el PDF); en el índice, «falta el
PDF». **Sobre la cuenta de ramas**: el árbol de trabajo de esta pasada partió de `64841bd5` y `git branch --no-merged`
daba `fix/existing-records-test-cleanup` y `fix/gotenberg-chromium-network`, ambas esperando al usuario y descritas por su
contenido, sin hash.

**Recontado esta tarde con `psql` de solo lectura sobre la base de desarrollo en `V73`**: 73 migraciones (versión máxima
73, 73 filas con éxito en `flyway_schema_history`, 73 archivos en `db/migration`), **41** tablas, **57** foráneas
(ninguna compuesta), **72** `CHECK` con `pg_constraint` (`contype = 'c'`; la misma cifra con `information_schema` sin las
de «not null»; eran 71 sobre `V72`), **13** índices únicos parciales y 1 de exclusión; `empresa.t_aclaracion_calibracion`
`varchar(2000)` anulable sin valor por defecto. **`verificar-esquema.py` en 0**: 218 columnas dibujadas, 41 tablas
reales, todas existen. Medidas también con la base: 6 de los 15 patrones activos tienen el certificado vencido y
`plantilla_calibracion` e `incertidumbre_patron` tienen 0 filas. **Deuda recontada con la receta de la nota: 114 filas,
57 tachadas, 57 abiertas** (110, 57 y 53 antes de añadir cuatro: signos con fuente de reserva, la `U` y la `k` sin los
ceros de la derecha, hojas bajo el 45 % y CSS copiado entre las dos plantillas del informe; no cerró ninguna). Notas del
wiki recontadas con `find`: 58, sin cambio; archivos `.spec.ts` del frontend: 88.

**Pruebas, medidas por los constructores de las ramas y no recontadas por esta pasada** (correr las baterías exige Docker
y no se tocó): backend **2891** y frontend **1592** sobre la punta de la rama del PDF; backend **2777** sobre el árbol
combinado de la rama de `V73` con el arreglo de la limpieza de pruebas; frontend **1581** sobre la punta de la rama del
editor del catálogo. Eran **2743** y **1446** unas horas antes. Tocadas `CONVENCIONES.md`, [[decisiones-tecnicas-malphasos]],
[[esquema-bd-malphasos]], [[dominio-reporte-servicio]], [[hoja-de-ruta-producto]], [[deuda-tecnica-y-riesgos]],
[[arquitectura-frontend-malphasos]] e `index.md`.

## [2026-12-11] ingest | los dos merges de la noche: limpieza de una prueba de la carga y lista de lo que Chromium carga en Gotenberg

Pasada sobre `85b5a009` (`fix/existing-records-test-cleanup`, commit `ca177a7a`) y `6b9595b0`
(`fix/gotenberg-chromium-network`, nueve commits). Las dos eran las ramas que `git branch --no-merged` daba esa tarde, esperando
al usuario. Sin migración: la base de desarrollo sigue en `V73` (73 filas con éxito en `flyway_schema_history`, 73 archivos en
`db/migration`, comprobado con `psql` de solo lectura).

**Lo que entró.** (1) `ExistingRecordsAdapterTest`, de la carga de datos, dejaba filas que insertaba —cliente, país, ciudad,
sede, área y dos órdenes—; las cuatro clases que vacían esas tablas fallaban con 36 errores si Surefire las corría después
(`FK_orden_trabajo_sede`, `FK_sede_cliente`). Ahora un `@AfterEach` borra por identificador y en orden inverso, comprobado en
el orden por defecto y en el alfabético inverso. (2) El servicio `gotenberg` de los **dos** compose arranca con
`--chromium-allow-list=^file:///tmp/` y `^data:`: Chromium solo carga la página que convierte. La entrada `^data:` no abre
nada en Gotenberg 8.38.1 (no filtra `data:`) y se conserva por la intención; Gotenberg también lee las opciones de variables
de entorno, así que una prueba prohíbe `environment` y `env_file` en el servicio; todas las pruebas de los PDF, también las
dos de la calibración, arrancan Gotenberg con la imagen y la orden de `docker-compose.prod.yaml` (`GotenbergDelCompose`) y
ninguna prueba fija ya la imagen; `GotenbergNetworkIsolationTest` comprueba cada canal por su cuenta; el texto del usuario no
abre elementos en el informe técnico impreso; la hoja de vida se escribe solo en Archivo, el informe técnico no. El compose de
producción cambia pero solo surte efecto al desplegar; el de desarrollo se recreó y se comprobó.

**Escrito.** [[decisiones-tecnicas-malphasos]]: dos secciones nuevas al final, y la frase «la rama con la lista de permitidos…
(sin mergear)» y el «Verificado» de la calibración quedan corregidos con rastro. [[dockerfile-y-contenedores]]: la orden del
servicio con su lista y, corregida con rastro, la frase de que la imagen era «la misma que usa su prueba con Testcontainers»
—falsa desde esta noche—. [[stack-spring-boot-4-particularidades]]: sección nueva con la regla de que una prueba que escribe
en la base compartida borra lo que inserta, porque el fallo por orden cae sobre otras clases. [[deuda-tecnica-y-riesgos]]: fila
**nueva y ya cerrada** del acceso de Chromium a la red interna (hallazgo de la revisión de seguridad que ninguna fila
registraba), cuarta causa añadida a la fila de la intermitencia, y la de los signos con fuente de reserva corregida: decía
«en la rama sin mergear». `CONVENCIONES.md` de la raíz: la lista de ramas fuera de `main` (ya no hay ninguna, comprobado con
`git branch --no-merged`), la cuenta de pruebas, el resumen de la deuda, la fila de `main` y la intermitencia.

**Recontado.** Deuda propia con la receta de la nota: **antes de tocarla 114 filas, 57 tachadas, 57 abiertas** (la cifra de
la tarde era cierta); **después, 115, 58 y 57**. Notas del wiki con `find wiki -name '*.md'`: **58**, sin cambio (no entró
ninguna). Archivos `.spec.ts` del frontend: **88**, sin cambio. Archivos `.sql` de `db/migration`: **73**. Archivos `.java` bajo
`src/test` del backend: **253** (contados con `find`; no es el número de pruebas). **Pruebas, medidas por el orquestador y no
recontadas por esta pasada** (correr la batería exige Docker y no se tocó): backend **2911** elementos `<testcase` en **239**
archivos XML de Surefire, cero fallos, sobre el árbol combinado de `main` antes de las dos ramas (`159d019f`) más ambas,
borrando `target/surefire-reports` y `target/test-classes` antes; eran **2891** sobre la punta de la rama del PDF de la
calibración. Frontend sin cambio, **1592**. Tocadas `CONVENCIONES.md`, [[decisiones-tecnicas-malphasos]],
[[dockerfile-y-contenedores]], [[stack-spring-boot-4-particularidades]], [[deuda-tecnica-y-riesgos]] e `index.md`.

## [2026-12-11] ingest | La sesión principal pasa a ser la arquitecta

Decidido por el usuario: se elimina el subagente `architect` y la sesión principal asume el diseño. Cada
análisis deja un `raw/docs/<fecha>-<tema>/design.md` (fuera de git) que los subagentes leen primero, en vez
de explorar el repositorio cada uno. El backend y el frontend se construyen en paralelo contra el contrato
del diseño; solo `qa-tester` corre suites, construye commits y muta; `code-reviewer` y `security-reviewer`
pasan a solo lectura; `wiki-keeper` sigue después del merge, alimentado con el diff, un resumen, el diseño y
las cifras de QA. Tocado `CONVENCIONES.md` («Quién hace el trabajo»). Las definiciones de los agentes viven
en `.claude/agents/`, que git ignora.

## [2026-12-14] ingest | la pantalla de los patrones de una orden de calibración, y la corrección de las fechas del 11 al 14

Pasada sobre `bbd131ea` (merge de `feat/work-order-calibration-standards-screen`: **9 commits, solo frontend**, 13 archivos
bajo `malphasos-frontend/src/app/`, ningún endpoint, autoridad, migración ni contrato). Fuente: el diff, `git log` y el
`design.md` de la sesión principal (`raw/docs/2026-12-14-patrones-de-la-orden-de-calibracion/`, fuera de git). **Primer lote
con el flujo nuevo** —la sesión principal arquitecta, el diseño leído primero por cada agente, QA el único que corre
suites, el revisor en solo lectura, la pasada de wiki después del merge—; el constructor encontró **un hueco del diseño**
(el resumen «Patrones de la visita» de la ficha de la orden, regla 17) y se escribió de vuelta.

**Lo que entró.** El bloque de un tipo que se calibra en `ordenes/:id/patrones`: resumen en vivo por parámetro de qué
patrones marcados llegan, la `U` de cada patrón por parámetro o el único motivo por el que no llega (retirado, certificado
vencido, sin `U` en la unidad, con enlace a registrarla), un vencido o retirado se ve y no se marca pero sí se desmarca; los
tipos que solo se verifican conservan su bloque. El resumen de la orden usa la misma regla (`pidePatrones`, tercer
argumento) y la regla vive una vez, en la función pura `llegadaDelPatron`, que usa también la ventana de patrones de la
captura sin cambiar su comportamiento. La revisión encontró y la rama arregló: lo marcado que no seguía a lo que el servidor
guardó (ahora un `linkedSignal` que no pisa lo marcado a mano), `[class.mt-1.5]` que enlaza `mt-1`, la columna de `U` leída
dos veces por un lector de pantalla y el botón de guardar que perdía el foco. Con ella **el lote 3 de la calibración está
completo**; lo que queda no es código (plantillas y `U` reales, lote 5; renovar los seis patrones vencidos).

**Escrito.** [[decisiones-tecnicas-malphasos]]: sección nueva al final (decisiones D1 a D8, reglas, hueco del diseño, lo que
arregló la revisión, números de QA, datos de ejemplo, el flujo nuevo), y tres frases corregidas con rastro («La pantalla de la
orden NO está construida», «y la pantalla de los patrones de la orden» entre lo que falta, y «El backend pasó a 2911 esa
noche»). [[arquitectura-frontend-malphasos]]: sección con las tres lecciones (`linkedSignal` sobre lo guardado sin pisar lo
sin guardar; un nombre de clase con punto en `[class.x]`; un nodo que describe un control fuera de su nombre accesible).
[[hoja-de-ruta-producto]]: fila 2e y fila 3 de la calibración, la lista de lo que queda, y la fila 5 con los datos de ejemplo.
[[deuda-tecnica-y-riesgos]]: fila nueva de los dos huecos de prueba de la ventana de patrones, matiz en la del patrón de
verificación que el servidor aún acepta, y las dos filas con fecha corregida. `CONVENCIONES.md` de la raíz: la fila de
`work-order` («La pantalla de la orden no está construida» era falso desde este merge), la fila de `main`, las pruebas del
frontend y la cuenta de la deuda. `index.md`.

**Una pantalla probada con datos inventados.** El 2026-12-14 se sembró en la base de **desarrollo** una calibración de
ejemplo —una plantilla inventada para un tipo de equipo y un patrón de ejemplo con dos incertidumbres— para probar el
recorrido de punta a punta, y la aplicación produjo con ella el PDF del informe de calibración. **Sin el paso de cerrar el
reporte, y con valores que no son reales**: el lote 5 sigue pendiente. Recontado en solo lectura con `psql` sobre la base de
desarrollo: `plantilla_calibracion` **1** fila (eran 0), `incertidumbre_patron` **2** (eran 0), **16** patrones activos de
los que **6** tienen el certificado vencido (eran 15 y 6).

**Corrección de fechas, con rastro.** Las dos entradas anteriores de este registro —«los dos merges de la noche» y «La
sesión principal pasa a ser la arquitecta», ambas con encabezado del 2026-12-11— y el commit `e87ee7fb` situaron en el
**2026-12-11** cosas que ocurrieron el **2026-12-14**: las fechas de git lo prueban (`git log -8 --format='%h %ad %s'
--date=short`: `85b5a009` y `6b9595b0` a las 07:25 del 2026-12-14, `bb4639e7` y `e87ee7fb` con sus merges, ese día). Los
**commits dentro de las ramas** de los dos merges sí son del 2026-12-11; lo equivocado es la fecha **de los merges
`85b5a009` y `6b9595b0`, de la recreación del Gotenberg de desarrollo, de la medición de los 2911 y de la decisión de que la
sesión principal sea la arquitecta**. Los encabezados de ese registro no se reescriben (es de solo añadir); la corrección
está aquí y, con su «decía», en `CONVENCIONES.md` de la raíz, [[decisiones-tecnicas-malphasos]],
[[dockerfile-y-contenedores]], [[stack-spring-boot-4-particularidades]], [[deuda-tecnica-y-riesgos]] e `index.md`.

**Recontado por esta pasada.** Deuda propia con la receta de la nota: **antes de tocarla 115 filas, 58 tachadas, 57
abiertas; después, 116, 58 y 58** (una fila nueva, abierta). Notas del wiki con `find wiki -name '*.md'`: **58**, sin cambio.
Archivos `.spec.ts` del frontend con `find`: **90** (eran 88).

**Citado, no recontado** (correr las baterías exige Docker y no se tocó): frontend **1637 pruebas en 90 archivos de prueba**,
cero fallos, y **cada uno de los 9 commits compila**, medidos por `qa-tester` sobre la punta de la rama, cuyo árbol es el del
merge; eran 1592 en 88. **68 mutaciones: 65 muertas, 1 equivalente y 2 supervivientes**, que son huecos que ya existían en
`ventana-de-patrones.spec.ts` (ningún patrón retirado; ningún patrón del catálogo sin vencimiento cuya copia en el reporte
sí lo tiene) y quedan en una fila de deuda. Backend sin tocar, **2911** (medido el 2026-12-14 por el orquestador; no
recontado). Tocadas `CONVENCIONES.md`, [[decisiones-tecnicas-malphasos]], [[arquitectura-frontend-malphasos]],
[[hoja-de-ruta-producto]], [[deuda-tecnica-y-riesgos]], [[dockerfile-y-contenedores]],
[[stack-spring-boot-4-particularidades]] e `index.md`.

## [2026-12-14] ingest | «Elegir patrones» en una ventana sobre la ficha de la orden

Pasada sobre `e433fefd` (merge de `feat/work-order-standards-window`: **8 commits, solo frontend**, 11 archivos bajo
`malphasos-frontend/src/app/features/workOrder/`, ningún endpoint, autoridad, migración ni contrato). Fuente: el diff, `git log`
y el `design.md` de la sesión principal (`raw/docs/2026-12-14-ventana-de-patrones-de-la-orden/`, fuera de git).

**Lo que entró.** Pedido del usuario el mismo 2026-12-14 («quiero que la ventana de elegir los patrones [sea] una ventana
sobrepuesta de la orden como veníamos trabajando antes»): «Elegir patrones», en el resumen «Patrones de la visita», dejó de ser un
enlace a `/ordenes/:id/patrones` y es un botón que abre `VentanaPatronesDeLaOrden` sobre la ficha, con el marco de «Añadir
equipos» (2026-12-09). Lo de dentro es la misma página, `PatronesDeLaOrden` con `enVentana`; la ruta se queda para un enlace
guardado. Guardar un tipo no cierra la ventana; cerrar con casillas sin guardar las descarta sin preguntar (queda para que el
usuario decida si se añade confirmación). Sin maqueta nueva, dicho al usuario. Ancha (68rem) en una calibración, 52rem en las
demás; mide lo que su contenido y en un teléfono ocupa el alto entero.

**Lo que la revisión de código arregló en la misma rama**: el foco vuelve a quien abrió la ventana solo si sigue en la página y,
si no, al título de la ficha (`tabindex="-1"`), para las dos ventanas; «Añadir equipos» ganó `cdkTrapFocus` —sin él, con Tab se
llegaba a la ficha de debajo—; y un `scroll-padding-bottom` para que el pie fijo no tape el control enfocado.

**Notas tocadas.** [[decisiones-tecnicas-malphasos]]: sección nueva con las decisiones, lo que arregló la revisión, lo verificado
y lo no verificado. [[arquitectura-frontend-malphasos]]: sección nueva con cuatro reglas de ventanas (`enVentana`, el foco que
vuelve solo si quien abrió sigue en la página, `cdkTrapFocus` y `scroll-padding-bottom`, y la cadena `flex-col` + `flex-1` y
`[class]` con la cadena entera para una clase con corchetes). [[deuda-tecnica-y-riesgos]]: fila nueva del marco de las ventanas
copiado en cada componente. [[hoja-de-ruta-producto]]: la fila 4 del plan de patrones y la frase de las ramas sin mergear de la
fila 3 de la calibración. `CONVENCIONES.md` de la raíz: la fila de `work-order`, la fila de `main`, las pruebas del frontend, la
cuenta de la deuda y el párrafo de las ramas fuera de `main`. `index.md`.

**Correcciones, con rastro.** (1) El párrafo «No queda ninguna rama de código fuera de `main`» de `CONVENCIONES.md` **dejó de ser
cierto** con este merge: `git branch --no-merged` da dos ramas de la tanda siguiente, «una lectura por punto» (`V74`), sin
mergear y en manos de QA; `V74` no está en `main` y la lista de migraciones sigue en `V73`. Se dejó la frase con su «Falso desde»
y no se borró. (2) La fila 3 de la calibración de la hoja de ruta decía «hoy sin mergear quedan dos ramas de pruebas y
configuración»: valió hasta los merges de esas dos ramas; se le añadió el rastro.

**Recontado por esta pasada.** Deuda propia con la receta de la nota: **antes de tocarla 116 filas, 58 tachadas, 58 abiertas
—la cifra anterior era cierta—; después, 117, 58 y 59** (una fila nueva, abierta). Notas del wiki con `find wiki -name '*.md'`:
**58**, sin cambio. Archivos `.spec.ts` del frontend con `find`: **90**, sin cambio. Archivos con `role="dialog"` bajo
`malphasos-frontend/src/app`, sin pruebas, con `grep`: **17** (el diseño habla de «unas once» ventanas; no se separaron una a
una las que no son este marco).

**Citado, no recontado** (correr las baterías exige Docker y no se tocó): frontend **1668 pruebas en 90 archivos de prueba**, cero
fallos (eran 1637), `ng build` en verde, **cada uno de los 8 commits compila** y **mutaciones: 32 de 32 muertas sobre la primera
punta y 48 sobre la final**, con dos supervivientes cerrados con pruebas nuevas y dos equivalentes, medidos por `qa-tester` el
2026-12-14 sobre la punta de la rama, cuyo árbol es el del merge. Backend sin tocar, **2911** (medido el 2026-12-14 por el
orquestador; no recontado). **No verificado**: la pantalla real no se ha mirado en un navegador (el de la sesión no tenía sesión
iniciada); solo aserciones de clase y foco en jsdom.

## [2026-12-14] ingest | Una lectura por punto: los puntos de una verificación, en orden y repetibles (`V74`)

Mergeada el 2026-12-14 por `3882937c` (backend, `feat/one-reading-per-point`) y `a2ffe808` (pantallas,
`feat/one-reading-per-point-screens`), sobre `7b7f7f02`. Pasada de wiki hecha desde el diff de esos dos merges, el diseño
(`raw/docs/2026-12-14-una-lectura-por-punto/design.md`, fuera de git) y las cifras que la sesión principal y QA entregaron; no
se exploró el código más allá del diff.

**Qué cambió.** El usuario vio que «lecturas por punto» valía 1 en casi todas las verificaciones y pidió quitarlo: en cada punto se
toma una lectura, también en los reportes anteriores y en los datos de la migración. Las cuatro verificaciones que valían 2 (el
oxímetro de pulso adulto y pediátrico, en %SpO2 y en lpm) eran un artefacto: el simulador recorre 85, 95, 98 y 98 %SpO2 y 80, 40, 80 y
140 lpm, y como un valor no podía repetirse la carga metió el segundo 98 como «segunda lectura del punto 98». `V74` pone
`punto_verificacion.i_orden` (`NOT NULL`, `CHK_punto_verificacion_orden`, índice único completo `UQ_punto_verificacion_orden`), quita
`UQ_punto_verificacion_activo` y quita `verificacion_tipo_equipo.i_cantidad_datos` con su `CHECK`; los borradores conservan la primera
lectura de cada punto y **los reportes cerrados no se reescriben** (`ReportDocument.Verificacion.cantidadDatos` queda como campo
heredado anulable). El API pierde `cantidadDatos` y el orden es la posición en `puntos`; el formato de carga también.

**Notas tocadas.** [[decisiones-tecnicas-malphasos]]: sección nueva con las decisiones, lo que arregló la revisión (B1 a B4, F2), lo
verificado y el rumbo de la calibración por familias (decidido, no construido); y una traza en la decisión de 2026-10-03 que decía que la
cantidad de lecturas bajaba a cada verificación. [[esquema-bd-malphasos]]: subsección `V74`, los dos diagramas de `equipment`, la tabla de
cifras (migraciones 74, `CHECK` 72 sin cambio, parciales 12) y la sección de los índices parciales, que decía 13. [[dominio-equipo-mantenimiento]]:
sección nueva y trazas en cuatro sitios que daban `i_cantidad_datos` por vigente. [[dominio-reporte-servicio]]: sección nueva y trazas
en la tabla de verificación y en «El catálogo configura, el reporte registra». [[deuda-tecnica-y-riesgos]]: fila nueva abierta, trazas
en dos filas y el recuento. [[hoja-de-ruta-producto]]: sección nueva con lo pendiente (el arreglo de datos de los oxímetros y el rumbo de
la calibración) y la traza de las ramas sin mergear de la fila 3 de la calibración. `CONVENCIONES.md` de la raíz y `index.md`.

**Correcciones, con rastro.** (1) El párrafo «No queda ninguna rama de código fuera de `main`» de `CONVENCIONES.md`, que el 2026-12-14
(`e433fefd`) dejó de ser cierto con dos ramas de `V74` sin mergear, **vuelve a serlo**: `git branch --no-merged main` no da ninguna rama
tras estos merges (se ignora la de esta misma pasada); se dejó escrito el «falso desde» y se añadió el «y volvió a ser cierto». (2) El
esquema decía 13 índices únicos parciales y `i_cantidad_datos` en el diagrama de `verificacion_tipo_equipo`; ya no. (3) El apartado de la
segunda tanda de [[dominio-equipo-mantenimiento]] daba «con 3 lecturas y 2 puntos, el reporte lleva 6 datos» y que `i_cantidad_datos` es
el tope por punto: ambas, ciertas hasta el 2026-12-14.

**Medido por esta pasada, solo lectura sobre la base de desarrollo (`V74` aplicada).** Flyway: **74** filas con éxito, versión máxima 74, y
74 archivos en `db/migration`. Tablas: **41**. Llaves foráneas: **57**. `CHECK` (`contype = 'c'`): **72**. Índices únicos con `WHERE`:
**12**. `punto_verificacion`: 592 filas, 54 vigentes, ninguna con `i_orden` nulo y ningún valor repetido entre los vigentes de una
verificación (el arreglo de los oxímetros aún no se ha hecho). `verificacion_tipo_equipo` ya no tiene `i_cantidad_datos`.
`SecondBrain/herramientas/verificar-esquema.py` sobre esa base: **218 columnas dibujadas, 41 tablas reales, todas existen**, salida 0
(con `i_orden` dibujada y `i_cantidad_datos` retirada del diagrama; sigue siendo 218). Deuda propia con la receta de la nota: **antes de
tocarla 117 filas, 58 tachadas, 59 abiertas —la cifra anterior era cierta—; después, 118, 58 y 60** (una fila nueva, abierta). Notas del
wiki con `find wiki -name '*.md'`: **58**, sin cambio. Archivos `.spec.ts` del frontend con `find`: **90**, sin cambio.

**Citado, no recontado** (correr las baterías exige Docker y esta pasada no corrió ninguna): `qa-tester`, el 2026-12-14, sobre el árbol
combinado `7b7f7f02` + `f991589a` + `0b07f594` (idéntico al de `a2ffe808`): backend **2957** elementos `<testcase` en **242** XML de Surefire,
cero fallos (eran 2911 en 239); frontend **1683 pruebas en 90 archivos**, cero fallos (eran 1668 en 90); `ng build` correcto; los ocho
`npm run contrato:*` se regeneran sin diferencias; mutaciones, todas muertas salvo tres equivalentes (M10, M28 y B1b). La sesión principal,
sobre la base de desarrollo tras reconstruir los contenedores: la huella de los 7527 reportes cerrados (contenido y documento) es idéntica
antes y después de `V74`, y el único borrador con dos lecturas en un punto quedó con una. **No verificado por esta pasada**: ningún dato real
de los oxímetros ni el PDF de un oxímetro con dos puntos del mismo valor.

## [2026-12-15] ingest | Calibraciones compartidas y con familia (`V75`)

Mergeada el 2026-12-15 por `08d8fa80` (backend, `feat/shared-calibration-templates`, 15 commits) y `89e063af` (pantallas, `feat/shared-calibration-templates-screens`, 22 commits), sobre
`6ce89ffe`; 123 archivos. Pasada de wiki hecha desde el diff de esos dos merges, el diseño (`raw/docs/2026-12-14-familias-de-calibracion/design.md`, fuera de git) y las cifras que la sesión principal
y QA entregaron; no se exploró el código más allá del diff y de `V75`.

**Qué cambió.** El usuario decidió el 2026-12-14 que **la calibración se define una vez y se le asocian tipos de equipo**, no al revés: un solo motor con dos familias fijas en el código
(`BALANZAS`, «Balanzas, básculas y grameras», y `TERMOMETRIA`, «Termohigrómetros y termómetros»), los puntos son de la calibración y «Duplicar» la copia, los demás equipos no se calibran en el
sistema, y se quita la herencia desde la verificación. `V75` da a `plantilla_calibracion` identidad, nombre, familia y borrado lógico, pasa la llave de `parametro_calibracion` del tipo a la
calibración y crea `tipo_equipo_calibracion` (el tipo es la llave: una calibración como mucho); el identificador de cada plantilla existente es el de su tipo, y una guarda detiene el arranque si una
vigente no cumple las reglas de su familia. API nuevo bajo `/calibration-templates` (`ERR_EQUIPMENT_027` a `029`), los dos `GET` por tipo se conservan y los dos `PATCH` por tipo salen. Pantallas:
Catálogo › Calibraciones y la fila «4 · Calibración» (un enlace) en «Editar tipo de equipo». **No toca el informe**: el lote B, el informe de balanzas, sigue decidido y sin construir.

**Notas tocadas.** [[decisiones-tecnicas-malphasos]]: sección nueva (D1 a D6, E1 a E9, lo decidido sobre la pantalla, qué hace `V75`, el API, lo que arregló la revisión, QA, las dos lecciones, lo abierto) y trazas en la
subsección «rumbo decidido… (sin construir)» y en la API de la plantilla por tipo de `V70`. [[esquema-bd-malphasos]]: subsección `V75`, el diagrama de la plantilla de calibración, la tabla de cifras (migraciones 75, tablas 42,
foráneas 58, `CHECK` 74, parciales 13, borrado lógico 32 de 42) y la sección de los parciales. [[dominio-equipo-mantenimiento]]: sección nueva y traza en la de `V70`. [[dominio-reporte-servicio]]: sección nueva y
traza en «La calibración, dentro del reporte». [[arquitectura-frontend-malphasos]]: sección nueva y traza en la del editor. [[modelo-de-permisos]]: la excepción acotada a «todo `GET` pide `.read`».
[[deuda-tecnica-y-riesgos]]: cinco filas nuevas abiertas, una ampliada (el marco de las ventanas) y el recuento. [[hoja-de-ruta-producto]]: sección nueva con lo pendiente y trazas en la tabla de la calibración y en
la sección de `V74`. `CONVENCIONES.md` de la raíz e `index.md`.

**Correcciones, con rastro.** (1) El rumbo de la calibración, que el 2026-12-14 estaba como «decidido y no construido» en tres notas, **está construido salvo el informe de balanzas**; se dejó escrito el «decía».
(2) La plantilla «de un tipo, con la identidad del tipo» (decisión de `V70`) **ya no es cierta**: tiene identidad propia. (3) «Todo `GET` pide una autoridad `.read`» tiene una excepción desde este lote.
(4) El esquema decía 41 tablas, 57 foráneas, 72 `CHECK` y 12 parciales; son 42, 58, 74 y 13. (5) Se añadió al `CONVENCIONES.md` de la raíz una sexta lección del arnés de mutaciones, la de la fecha del archivo restaurado.

**Medido por esta pasada, solo lectura sobre la base de desarrollo (`V75` aplicada, `psql` en el contenedor).** Flyway: **75** filas con éxito, versión máxima 75, y 75 archivos en `db/migration`. Tablas: **42**. Llaves
foráneas: **58**, ninguna compuesta (con `array_length(conkey, 1) > 1`). `CHECK` (`contype = 'c'`): **74**. Índices únicos con `WHERE`: **13**. Tablas con `b_estado_activo`: **32** (las 10 sin ella, nombradas en el esquema).
`plantilla_calibracion`: 1 fila, «Termohigrómetro digital», `TERMOMETRIA`, vigente; `tipo_equipo_calibracion`: 1; `parametro_calibracion` vigentes: 2; `reporte_servicio`: 7557 filas.
`SecondBrain/herramientas/verificar-esquema.py` sobre esa base: **223 columnas dibujadas, 42 tablas reales, todas existen**, salida 0 (eran 218 y 41). Deuda propia con la receta de la nota: **antes de tocarla 118 filas, 58
tachadas, 60 abiertas —la cifra anterior era cierta—; después, 123, 58 y 65**. Notas del wiki con `find wiki -name '*.md'`: **58**, sin cambio. Archivos `.spec.ts` del frontend con `find`: **91** (eran 90).

**Citado, no recontado** (correr las baterías exige Docker y esta pasada no corrió ninguna): `qa-tester`, el 2026-12-14, sobre `main` más las dos ramas con sus pruebas (puntas `000a2db4` y `2d380f15`, que son los segundos
padres de los dos merges): backend **3108** elementos `<testcase` en **249** XML de Surefire, cero fallos (eran 2957 en 242); frontend **1734 pruebas en 91 archivos**, cero fallos (eran 1683 en 90); `ng build` sin avisos;
los ocho `npm run contrato:*` se regeneran sin diferencias; unas 50 mutaciones del backend y 37 del frontend, todas muertas, con tres huecos que QA cubrió y una superviviente equivalente. La sesión principal, sobre la base de
desarrollo: la huella de los 7557 reportes es idéntica antes y después de `V75` y el log del backend no trae errores. **No verificado por esta pasada**: la maqueta píxel a píxel, dos transacciones del servicio a la vez, ni
una calibración real (la única de la base es un ejemplo inventado).

## [2026-12-16] ingest | El informe de la familia de balanzas y los límites de su repetibilidad (lote B)

Mergeado el 2026-12-16 por `28f1a926` (`feat/scale-family-report`, 9 commits), `6c703f5c` (`feat/scale-repeatability-limits`, 4) y `1f77c60a` (`feat/scale-repeatability-limits-screens`, 3), sobre `f302c593`;
32 archivos, sin migración, sin endpoints ni códigos de error ni autoridades nuevas. Pasada de wiki hecha desde el diff `f302c593..1f77c60a`, los dos diseños (`raw/docs/2026-12-15-informe-de-balanzas/design.md` y
`raw/docs/2026-12-15-limites-de-repetibilidad/design.md`, fuera de git) y las cifras que la sesión principal y QA entregaron; no se exploró el código más allá del diff.

**Qué cambió.** El informe de calibración de la familia `BALANZAS` tiene diseño propio (maqueta `Gen-Balanza-2-Rep-A`, aprobada el 2026-12-14): el plato visto desde arriba, con las posiciones situadas por su nombre,
en el sitio de la gráfica, y la repetibilidad en columnas con una gráfica angosta; si un nombre no se deja situar, es nulo o dos caen en el mismo sitio, sale como antes. La familia se congela en el documento al cerrar
(`CalibrationSnapshot.familia`, anulable; `t_documento` sigue en la versión 4; un cerrado sin familia o con una desconocida se imprime con el diseño genérico). `CalibrationColumnsFit` decide columnas o renglones con las
medidas de la fuente de Gotenberg. Aparte, el usuario decidió el 2026-12-15 que la repetibilidad de balanzas lleve de 1 a 3 puntos y de 5 a 10 lecturas (guía EURAMET cg-18 v4 y la del INM; la NTC 2031 no se leyó, es
de pago), en el agregado (400) y en el editor; la termometría no cambia.

**Notas tocadas.** [[decisiones-tecnicas-malphasos]]: sección nueva (decisiones, qué se construyó, QA, dos lecciones, lo abierto) y trazas en la subsección «La calibración, rumbo decidido…» y en la de `V75`.
[[dominio-reporte-servicio]]: sección nueva y traza en la de `V75` y en la lista de lo que lleva el informe. [[dominio-equipo-mantenimiento]]: subsección de los límites y traza en la de `V75`.
[[hoja-de-ruta-producto]]: sección nueva y el lote B tachado en la lista de pendientes de `V75`. [[deuda-tecnica-y-riesgos]]: dos filas nuevas abiertas y el recuento. `index.md` y el `CONVENCIONES.md` de la raíz.
No se tocaron [[esquema-bd-malphasos]] ni [[arquitectura-frontend-malphasos]]: no hay migración ni regla de frontend nueva.

**Correcciones, con rastro.** (1) «El informe de la familia de balanzas sigue decidido y sin construir», en cuatro notas y en el `CONVENCIONES.md` de la raíz: cierto hasta el 2026-12-16. (2) El «sin dibujo del plato»
del 2026-12-11, que valía para todo equipo, ya no vale para `BALANZAS`. (3) El `CONVENCIONES.md` de la raíz decía que `git branch --no-merged main` no daba ninguna rama: **falso desde que hay cuatro** —el patrón leído
en cada toma y la firma del recibido desde la orden, con sus pantallas—, en construcción y sin mergear.

**Recontado por esta pasada.** Deuda propia con la receta de la nota: **antes de tocarla 123 filas, 58 tachadas, 65 abiertas —la cifra anterior era cierta—; después, 125, 58 y 67** (dos filas nuevas: la marca de
conformidad repetida, contada con `grep -c 'cg-no" th:text'` sobre `informe-calibracion.html`, que da **4**; y la etiqueta «−0,001» del eje, defecto ya conocido que no tenía fila). Notas del wiki con
`find wiki -name '*.md'`: **58**, sin cambio. Archivos `.spec.ts` con `find malphasos-frontend/src -name '*.spec.ts'`: **91**, sin cambio. Archivos de migración en `db/migration`: **75**, sin cambio.
Ramas sin mergear con `git branch --no-merged main`: las cuatro de los dos lotes en construcción (`feat/standard-reading-per-take`, `feat/standard-reading-per-take-screens`, `feat/sign-receipt-from-order` y
`feat/sign-receipt-from-order-screens`), más unas ramas temporales de QA (`qa/…`) que no cuentan.

**Citado, no recontado** (correr las baterías exige Docker y esta pasada no corrió ninguna): `qa-tester`, sobre el árbol combinado de los tres merges: backend **3191** elementos `<testcase` en **257** XML de
Surefire, cero fallos, también en orden alfabético inverso (eran 3108 en 249); frontend **1746 pruebas en 91 archivos**, cero fallos (eran 1734 en 91); `ng build` correcto; los ocho contratos sin diferencias; el
cuerpo del HTML de 30 informes de los demás tipos, idéntico byte a byte al de antes del lote. La sesión principal, tras reconstruir: Flyway sigue en 75, los 7557 reportes tienen la misma huella y el log no trae
errores; no hay ninguna calibración de balanzas en desarrollo. **No verificado por esta pasada**: el informe en un navegador (nadie lo ha visto fuera de Chromium en Gotenberg), ni la NTC 2031.

## [2026-12-16] ingest | El patrón en cada toma y la firma del recibido desde la orden (lotes C y D)

Mergeado el 2026-12-16, sobre `dcf3f4b0`: el lote C, «el patrón en cada toma», por `fdd82b8a` (`feat/standard-reading-per-take`, 15 commits) y `c538b496` (`feat/standard-reading-per-take-screens`, 11); el lote D,
«cerrar en una ventana y firmar desde la orden», por `abddda1e` (`feat/sign-receipt-from-order`, 10) y `720edd3b` (`feat/sign-receipt-from-order-screens`, 10). 91 archivos, 8484 líneas añadidas y 2252 quitadas
(`git diff --shortstat dcf3f4b0..720edd3b`); **sin migración**, sin autoridad ni código de error nuevos; el contrato de `reports` cambia. Pasada de wiki hecha desde los dos diffs, los dos diseños
(`raw/docs/2026-12-15-patron-en-cada-toma/design.md` y `raw/docs/2026-12-15-cierre-en-ventana/design.md`, fuera de git) y las cifras que la sesión principal y QA entregaron; no se exploró el código más allá del diff.

**Qué cambió.** (C) En la repetibilidad de un punto libre el patrón se lee en cada toma (`lecturasPatron`); el error es la media de las diferencias `equipo − patrón` y `s` se calcula sobre ellas; con el patrón
constante da exactamente lo mismo que antes. `TERMOMETRIA` lleva los mismos límites que `BALANZAS` (de 1 a 3 puntos y de 5 a 10 lecturas). El informe de termometría y la captura por cuadros, y la etiqueta «−0,001» del
eje, que perdía su signo, quedó corregida. (D) Solo se firma un reporte finalizado y desde la ficha de la orden; `PATCH /reports/{id}/handover` ya no existe; `signReceipt` y `replace` bloquean las filas de los reportes de
la orden antes de leerlas y `idsReportes` hace que se firme exactamente lo que la ventana enseña; los tres tipos de reporte se cierran en la misma ventana; los botones de la ficha, con icono y sin borde. Y **la regla de
QA del usuario (2026-12-16)**: se mutan solo las reglas delicadas, unas 20 por lote, en tres worktrees a la vez dentro de un solo `qa-tester`, y antes de cada versión se hace una ronda completa; la primera cubrirá desde la 1.6.0.

**Notas tocadas.** [[decisiones-tecnicas-malphasos]]: tres secciones nuevas (el patrón en cada toma, cerrar en una ventana y firmar desde la orden, la regla de QA) y trazas en `V71`, en la captura del 2026-12-11 y en el lote B.
[[dominio-reporte-servicio]]: dos secciones nuevas y trazas en cuatro sitios. [[dominio-orden-trabajo]]: sección de la firma desde la ficha. [[dominio-equipo-mantenimiento]]: los límites de termometría.
[[hoja-de-ruta-producto]]: sección nueva y la fila de «En construcción» tachada. [[arquitectura-frontend-malphasos]] y [[sistema-de-diseno-malphasos]]: reglas nuevas y los tres botones. [[deuda-tecnica-y-riesgos]]: una fila cerrada, dos
abiertas y el recuento. `index.md` y el `CONVENCIONES.md` de la raíz. No se tocó [[esquema-bd-malphasos]]: no hay migración.

**Correcciones, con rastro.** (1) «Una lectura del patrón por punto» (`V71`, 2026-12-10): en la repetibilidad de un punto libre es ahora una por toma; en la exactitud sigue una por punto. (2) Los límites de 3 puntos y de
5 a 10 lecturas, que el lote B dejaba solo en `BALANZAS`, valen también para `TERMOMETRIA` (decía de 2 a 30 lecturas y hasta 200 puntos). (3) RF-18 y RF-21, «quien recibe firma antes o después de cerrar» y «en los reportes
abiertos o cerrados», en cuatro notas y en el `CONVENCIONES.md` de la raíz: cierto hasta el 2026-12-16. (4) «`TERMOMETRIA` conserva el informe aprobado»: desde ese día lleva el suyo con patrón en cada toma. (5) La
etiqueta «−0,001» del eje: ya no sale sin signo, y su fila de deuda se tacha. (6) El `CONVENCIONES.md` de la raíz decía que `git branch --no-merged main` daba cuatro ramas: **falso desde los merges de hoy**, no queda ninguna.

**Recontado por esta pasada.** Deuda propia con la receta de la nota: **antes de tocarla 125 filas, 58 tachadas, 67 abiertas —la cifra anterior era cierta—; después, 127, 59 y 68** (una cerrada, dos nuevas). Notas del
wiki con `find wiki -name '*.md'`: **58**, sin cambio. Archivos `.spec.ts` con `find malphasos-frontend/src -name '*.spec.ts'`: **90** (eran 91: salió `entrega-del-equipo.spec.ts`, como QA dice). Archivos de migración en
`db/migration`: **75**, sin cambio. Ramas sin mergear con `git branch --no-merged main`: **ninguna**.

**Citado, no recontado** (correr las baterías exige Docker y esta pasada no corrió ninguna): `qa-tester`, tras el lote C, sobre el árbol combinado: backend **3276** elementos `<testcase` en **260** XML de Surefire,
cero fallos, también en orden alfabético inverso; frontend **1774 pruebas en 91 archivos**; 22 commits construidos uno a uno; 43 mutaciones del servidor y 15 de la pantalla, con tres huecos cubiertos y cinco
equivalentes. Tras el lote D, sobre el árbol combinado final: backend **3302** en **260** XML, cero fallos, también en orden alfabético inverso; frontend **1783 pruebas en 90 archivos**, cero fallos; `ng build` sin
avisos; los ocho contratos sin diferencias; 24 mutaciones en tres worktrees a la vez, 9 minutos, tres huecos cubiertos. (Eran 3191 en 257 y 1746 en 91.) La sesión principal, tras reconstruir: Flyway en 75, los 7557 reportes
con la misma huella y 0 errores en el log; **en desarrollo hay un borrador ya firmado de antes, que bloquea la firma de su área y de su orden hasta que se cierre**. **No verificado por esta pasada**: ni la captura por
cuadros, ni el informe de termometría, ni la ventana de firma en un navegador o un teléfono; y lo que cada diseño anotó como «sin mutar», que espera a la ronda completa.

**Dos lecciones, ya en [[decisiones-tecnicas-malphasos]].** Dos ramas que git une sin conflicto pueden contradecirse (una prueba del lote de balanzas esperaba los límites viejos de termometría; solo la vio la suite del
árbol combinado). Y las mutaciones no habrían encontrado la carrera de la firma, porque no faltaba una prueba sino la regla: la hallaron, por separado, la revisión de código y la de seguridad.

## [2026-12-16] ingest | El patrón una vez por punto, los números largos y el campo del método (lotes E, F y una corrección de pantalla)

**Qué cambió.** Tres cosas, la noche del 2026-12-16, sin migración. (1) `e2a34615`, solo pantallas: en Catálogo › Calibraciones el campo «Método de calibración» cortaba su última línea (`cdkTextareaAutosize` pone solo el alto
del texto y la caja era `border-box`) y su contador quedaba a media pantalla por el `70ch` de los párrafos; **se vio en el navegador, no en las pruebas**, porque jsdom no calcula medidas. (2) `d34efcb3`, solo servidor: el informe de
calibración de balanzas y termometría **apila** la repetibilidad que no cabe en columnas (lecturas en columnas con la gráfica de 300 a la derecha y los resultados debajo, una fila por punto) en vez de mandarla a renglones, que pedían más
ancho, encogían la hoja entera y, pasado el tope de Chromium, la cortaban y perdían `U`, EMP y Conforme; la exactitud que no cabe en 400 se ensancha con gráfica de 220 y las posiciones aprietan el relleno; lo que ya cabía quedó idéntico byte a
byte; maqueta aprobada por el usuario ese día. (3) `a52cd375` y `80ad35ef`: **corrección del usuario** a la decisión del 2026-12-15 —«me equivoqué, en termohigrómetro no se toma el patrón en cada toma, se hace una sola vez y se dan los valores
de equipo»; opción A—: el patrón se escribe **una vez en cada punto de repetibilidad** y no se toma de la exactitud; `E` es la media del equipo menos el patrón y `s`, la de las lecturas del equipo. **Se quitó del todo** `lecturasPatron`,
`mediaPatron`, `admitePatronPorToma` y `evaluateClosedVersion3`; el contrato de `reports` los pierde; en el informe, fila «Patrón» (o «Referencia» si se mezclan nominales y libres) en el `thead`; en la captura, un recuadro por punto con
«Lectura del patrón» una vez y debajo las tomas del equipo. Los límites de termometría (de 1 a 3 puntos y de 5 a 10 lecturas) se quedan. **Nunca salió en una versión y ningún reporte lo usaba.** De paso: la franja de la portada de un borrador
(«3 de 3 · 10 sin resultado») ya se parte y no encoge la hoja, y en columnas cada lectura va a la fila de su número de toma, también con huecos. Los golden de «lo que ya cabía no cambia» pasaron de SHA-256 a archivos de referencia (12 HTML en
`malphasos/src/test/resources/report/calibracion-sin-cambio/`) que muestran la diferencia.

**Notas tocadas.** [[decisiones-tecnicas-malphasos]]: tres secciones nuevas y trazas en `V71`, en el informe de balanzas y en las cinco decisiones de «El patrón en cada toma», con un aviso al comienzo de esa sección.
[[dominio-reporte-servicio]]: dos secciones nuevas, un aviso en «El patrón en cada toma» y trazas en dos sitios. [[dominio-equipo-mantenimiento]]: el texto de la familia de termometría. [[arquitectura-frontend-malphasos]]: una regla
nueva (una medida no se prueba en jsdom) y la traza en el cuadro por punto. [[hoja-de-ruta-producto]]: sección nueva con lo pendiente y trazas en dos filas. [[deuda-tecnica-y-riesgos]]: tres filas nuevas, una ampliada, una reescrita y el
recuento. `index.md` y el `CONVENCIONES.md` de la raíz. No se tocó [[esquema-bd-malphasos]]: no hay migración.

**Correcciones, con rastro.** (1) «El patrón en cada toma» (2026-12-15, mergeado la tarde del 2026-12-16): **dejó de ser vigente esa noche**; la decisión 3 (límites de termometría) se queda; en las notas donde la tarde lo había escrito
como vigente (decisiones, `dominio-reporte-servicio`, `dominio-equipo-mantenimiento`, `arquitectura-frontend-malphasos`, `hoja-de-ruta-producto`, `index.md` y la raíz) queda la traza y el texto de la tarde como registro. (2) «Una lectura
del patrón por punto» (`V71`, 2026-12-10): vuelve a valer en todo punto libre, repetibilidad incluida. (3) «`TERMOMETRIA` lleva el suyo con patrón en cada toma»: lleva el suyo con el patrón una vez por punto. (4) La fila de deuda de la marca
de conformidad decía **cuatro** copias y **no contaba la tabla «por tomas»** del lote de la tarde: el `grep` da hoy **seis** (`th:if="${….fuera}"`). (5) La frase de la raíz «no queda ninguna rama sin mergear» (cierta la tarde del 2026-12-16) **sigue cierta tras los merges de la noche** —`e2a34615`, `d34efcb3`, `a52cd375` y `80ad35ef`—: `git branch --no-merged main` no da ninguna rama (ignorando la de esta pasada), y la última versión etiquetada sigue siendo la **1.6.0**.

**Recontado por esta pasada.** Deuda propia con la receta de la nota: **antes de tocarla 127 filas, 59 tachadas, 68 abiertas —la cifra anterior era cierta—; después, 130, 59 y 71** (ninguna cerrada, tres nuevas). Notas del wiki con
`find wiki -name '*.md'`: **58**, sin cambio. Archivos `.spec.ts` con `find malphasos-frontend/src -name '*.spec.ts'`: **90**, sin cambio. Archivos de migración en `db/migration`: **75**, sin cambio.

**Citado, no recontado** (correr las baterías exige Docker y esta pasada no corrió ninguna): `qa-tester`, sobre el árbol combinado final, el mismo de `80ad35ef`: servidor **3284** elementos `<testcase` en **263** XML de Surefire, cero fallos,
también en orden alfabético inverso; pantallas **1777 pruebas en 90 archivos**, cero fallos; `ng build` sin avisos; los ocho `npm run contrato:*` sin diferencias. Antes, 3302 en 260 y 1783 en 90; tras los números largos, 3332 en 263; **bajan
porque salieron las pruebas del patrón en cada toma**. **Mutaciones: 22 en el primer lote, todas mueren; 32 en el segundo, 31 mueren y la que sobrevivió quedó cubierta. Esta pasada no las remedió ni las repitió.** **No verificado por esta
pasada**: ni el informe con la fila «Patrón» ni con números largos, ni la captura por cuadros, en un navegador o un teléfono. **Pendiente, y sigue pendiente**: la ronda completa de mutaciones antes de la próxima versión (la primera cubrirá desde
la 1.6.0), con las listas de lo «sin mutar»; **los diseños de estos dos lotes no traen esa lista**, y hay que pedírsela a QA.

**Una lección, ya en [[decisiones-tecnicas-malphasos]] y [[arquitectura-frontend-malphasos]].** Un defecto de medidas —un campo que corta su última línea, una hoja que Chromium encoge— no lo atrapa una prueba de clases ni de DOM: se mide
en el motor que dibuja, o se mira. Y un golden por huella dice «cambió» sin decir dónde.

## [2026-12-16] ingest | La calibración, llenada, cerrada y firmada en el navegador

Con la calibración de ejemplo de desarrollo: se llenó, se cerró en su ventana, el usuario firmó el recibido desde la orden y se miraron las cuatro hojas del informe cerrado y firmado. Sin
errores del servidor. Entre el PDF cerrado y el firmado solo cambia quién recibe.

**Lo que salió de mirarlo**, en dos merges solo de pantallas: los rótulos «Media del equipo» y «Desviación (s)» se partían en dos líneas porque heredaban el ancho de la columna «Toma» (`560c07c8`);
el aviso del cierre decía «Un punto es conforme… los marca con *», y el de «Escriba el nombre» no se iba al escribirlo (`e34df9f6`). Frontend: **1778** pruebas en 90 archivos.

**Una herramienta que simula el ratón no puede firmar.** El recuadro llama a `setPointerCapture`, que lanza una `DOMException` con un puntero que el navegador no conoce: el trazo se pinta, pero la
firma no se emite y sigue diciendo «Sin firma todavía». Con el ratón de verdad funciona. La firma la prueba una persona.

**Cómo se probó sin dejar rastro**: copia de la base antes; después se restauró en una base aparte, se compararon las 43 tablas por huella —solo habían cambiado el reporte y la imagen de la
firma— y se devolvió justo eso, hasta que las huellas volvieron a coincidir. Corregida la [[hoja-de-ruta-producto]], que decía «sin ver en un navegador».

## [2026-12-17] ingest | La primera ronda completa de mutaciones antes de una versión

Todo lo construido desde la `v1.6.0`, servidor y pantallas: 1904 mutaciones, ningún defecto de producción, 362 reglas sin prueba ya cubiertas con 269 pruebas (`2cfded29` y `36e152fe`, solo pruebas). Servidor **3324** en 270
XML; pantallas **2007** en 98 archivos. Detalle y lecciones en [[decisiones-tecnicas-malphasos]]; corregidas la [[hoja-de-ruta-producto]], el índice y la raíz, que la daban por pendiente. **No hay tag ni despliegue por esto.**

## [2026-12-17] ingest | La exactitud de la calibración en un teléfono

Revisión a 360 px de lo construido desde la 1.6.0: la casilla de la exactitud cortaba los números. Cada punto pasa a dos líneas en teléfono, sobre maqueta aprobada (`79636d1d`), con dos detalles más. Pantallas: **2014** pruebas. Ver
[[decisiones-tecnicas-malphasos]]. **No hay tag ni despliegue por esto.**

## [2026-12-17] ingest | La tabla de exactitud en teléfono, revisada por QA y el revisor

Revisión posterior al merge `79636d1d`, pedida por el usuario: una regresión de 768 a 900 px y dos defectos de teléfono, confirmados midiendo en Chromium, **sin arreglar**; cinco pruebas nuevas (`8954c070`), pantallas en **2019**. Ver
[[decisiones-tecnicas-malphasos]].

## [2026-12-17] ingest | La tabla de exactitud en teléfono, corregida

Corregidos la regresión de tableta y los dos defectos de teléfono de `79636d1d`, por constructor, revisor y QA (`df26d14b`). Desde 640 px, idéntica a la de antes; medido en Chromium. Pantallas: **2023** pruebas. Ver [[decisiones-tecnicas-malphasos]].


## [2026-12-18] ingest | Primera ola de la ronda única de arreglos antes de la etiqueta

Seis merges del 2026-12-18 (`37ec191b`, `be04d9fe`, `41bfba4c`, `eb17b301`, `9a97f9a3`, `79b4679a`): el código sin uso del servidor borrado (tres piezas, decisión del usuario), **`V76`** —el cliente escoge qué dos teléfonos y qué dos correos salen en sus documentos, también en los informes cerrados, y la hoja de vida en PDF sin «Responsable»— y **el pie negro** en las 18 ventanas sobrepuestas, con iconos en los botones. **No entró**: la contraseña temporal generada (construida y revisada, no se une sola: rompe la pantalla de Personas de hoy), el rediseño de Personas, Empresa e Importar datos, y cerrar un área con equipos, todo en ramas sin unir; Clientes y Sedes, sin unir. **La última etiqueta sigue siendo la 1.6.0.** Esquema medido sobre `V76` con `psql` de solo lectura: **76** migraciones, **42** tablas, **58** foráneas, **77** `CHECK` (eran 74), **13** índices únicos parciales; `verificar-esquema.py`: 230 columnas dibujadas, todas existen. Cifras de QA (no recontadas aquí): servidor **3421** en 275 XML, pantallas **2095** en 100 archivos, cero fallos. Deuda: 136 filas, 59 tachadas, **77 abiertas** (eran 130, 59 y 71; abre seis, ninguna cerrada). **Corregido**: «los teléfonos no se tocan» y «un informe cerrado se recorta al exponer los correos congelados», en cuatro notas. Ver [[decisiones-tecnicas-malphasos]], [[esquema-bd-malphasos]], [[dominio-reporte-servicio]], [[arquitectura-frontend-malphasos]] y [[deuda-tecnica-y-riesgos]].

## [2026-12-18] ingest | Segunda ola de la ronda única de arreglos antes de la etiqueta

Ocho merges del 2026-12-18 (`ccea0475`, `846348d8`, `f5d81abb`, `c0f1cf79`, `d079e325`, `b41ab125`, `1afc7e77`, `6c0aef13`), **sin migración** —`V76` sigue siendo la última— y **sin etiqueta nueva** (la última es la 1.6.0). **Servidor**: un área con equipos activos no se cierra (409 `ERR_CLIENT_012`; cerrar una ya cerrada responde 204 sin mirar equipos) y el traslado de varios equipos a un área, equipo por equipo y con `equipment.assign` (decisión del usuario del 2026-12-17, «B y C juntas»; la regla no se le puso a la sede); **la contraseña temporal la genera el sistema** en restablecer, «Dar acceso» y las tres altas, con un contrato que rompe el anterior y `no-store` en las cinco respuestas; y **restablecer cierra además las sesiones abiertas** (decisión del usuario, 2026-12-18; QA lo comprobó contra un Keycloak 26.6.1 real: refrescar responde 400 `invalid_grant`; los tokens de acceso ya emitidos siguen hasta caducar). **Pantallas**: Personas rediseñada con las tres altas en una ventana y la contraseña tapada con «Mostrar» (decisión del usuario, 2026-12-18), Empresa con la vista del membrete igual al papel (decisión del usuario, 2026-12-18; el NIT no se imprime en ningún documento) e Importar datos con su panel de estado. La contraseña y Personas entraron juntas para que `main` no pasara por un estado con la pantalla rota. **No entró**: Clientes (`feat/clients-redesign`) y Sedes y áreas (`feat/sites-and-areas-redesign`), sin unir (`git branch --no-merged main`, comprobado ese día); hasta que entre la de Sedes, cerrar un área con equipos desde la pantalla de hoy muestra un error genérico. Cifras de QA sobre `6c0aef13` (no recontadas aquí): servidor **3509** en 283 XML, pantallas **2291** en 104 archivos, cero fallos; contratos sin diferencias salvo `client.contrato.ts` y `equipment.contrato.ts`, esperadas. Notas: 58, sin cambio (`find`). Deuda recontada con la receta de la nota: **146 filas, 59 tachadas, 87 abiertas** (eran 136, 59 y 77; no cierra ninguna, abre diez y amplía dos), con la prueba intermitente `ClientOverviewIntegrationTest.busca` y las que el diseño dejó sin arreglar. **Corregido**: «B1 no se une sola» y la lista de lo que no había entrado, de la primera ola, ya no valen desde esa tarde (con traza en las notas); y «retirar el acceso no invalida los tokens» vale ahora solo para los de acceso. Seis reglas nuevas de frontend. Ver [[decisiones-tecnicas-malphasos]], [[modelo-de-permisos]], [[dominio-cliente]], [[regla-traslado-mismo-cliente]], [[arquitectura-frontend-malphasos]], [[sistema-de-diseno-malphasos]] y [[deuda-tecnica-y-riesgos]].

## [2026-12-19] ingest | Tercera ola de la ronda única de arreglos antes de la etiqueta

Cinco merges (`d2e73589` y `5d36e91d` el 2026-12-18; `ebcde33c`, `8e4b8f8f` y `d8b3a1f9` el 2026-12-19), **solo pantallas** salvo una prueba del servidor, **sin migración** —`V76` sigue siendo la última— y **sin etiqueta nueva** (la última es la 1.6.0; nada se subió, se etiquetó ni se desplegó). **Clientes**: la ficha y la lista rediseñadas, **la ventana «Contactos en los documentos»** (la pantalla de `V76`, solo con `client.write`; decidido por el usuario que escogen solo los administradores), la línea «En los documentos» en la hoja de vida y registrar un supervisor desde la ficha. **Sedes y áreas**: la ficha rediseñada, «Editar sede», «Renombrar área» y «Registrar equipo» como ventanas, «Nueva área» con desplegable, cerrar un área pide confirmación y, con equipos activos (409 `ERR_CLIENT_012`), ofrece **«Pasar equipos a otra área»** (resultado equipo por equipo); la sede no tiene guarda de cierre («la sede no importa por el momento», usuario, 2026-12-17). **La prueba intermitente `ClientOverviewIntegrationTest.busca` quedó arreglada** (`unicoSin("0675")`; 25 corridas seguidas en verde). Cifras de `qa-tester` el 2026-12-19 sobre el árbol del merge `8e4b8f8f` (no recontadas aquí): pantallas **2458** pruebas en 109 archivos, cero fallos (eran 2291 en 104), `ng build` sin avisos, los 8 contratos regenerados **sin ninguna diferencia**; servidor sin medir de nuevo, **3509** en 283 XML sobre `6c0aef13`. Mutaciones: 45 en Clientes (todas mueren, una equivalente) y 76 + 10 en Sedes y áreas (todas mueren salvo tres equivalentes); ningún defecto de producción abierto; visto en Chromium: sin desplazamiento lateral de 320 a 1440 px y 28 comparaciones de píxeles sin diferencias. Notas: 58, sin cambio (`find`). Deuda recontada con la receta de la nota: **151 filas, 60 tachadas, 91 abiertas** (eran 146, 59 y 87; cierra una, abre cinco, amplía dos y deja abierta, con traza, la del traslado sin pantalla). **Corregido**: «hasta que entre la pantalla de Sedes, cerrar un área con equipos muestra un error genérico» y «la ventana para escoger no está construida» ya no valen (con traza en las notas); y `git branch --no-merged main` **no da ninguna rama**: `fix/accuracy-table-screen-reader`, la cuarta ola, existe pero aún no tiene commits propios. Nueve reglas nuevas de frontend. Ver [[decisiones-tecnicas-malphasos]], [[arquitectura-frontend-malphasos]], [[sistema-de-diseno-malphasos]], [[dominio-cliente]], [[regla-traslado-mismo-cliente]], [[hoja-de-vida]], [[modelo-de-permisos]], [[hoja-de-ruta-producto]] y [[deuda-tecnica-y-riesgos]].

## [2026-12-19] ingest | Cuarta y última ola de la ronda única de arreglos antes de la etiqueta

Dos merges del 2026-12-19, con el visto bueno del usuario: `9bf63ed7` (`fix/accuracy-table-screen-reader`, cinco commits) y `b7a838c7` (una prueba de QA). **Solo pantallas**, cuatro archivos del frontend; **sin migración** (`V76` sigue siendo la última) y **sin etiqueta nueva** (la última es la 1.6.0; nada se subió, se etiquetó ni se desplegó). **Con ella la ronda única está completa**, las cuatro olas en `main`. En teléfono, la tabla de exactitud de la captura de calibración (y la de posiciones de una balanza) conserva su cabecera para el lector de pantalla (`max-sm:sr-only` y no `hidden`), los dos «·» de `::before` se silencian con el texto alternativo vacío de `content`, la cabecera «Carga» se esconde con su celda, y `lecturasEsperadas` sale de `tipos.ts` con su prueba; desde 640 px nada cambia. **Tres diferencias con el diseño, a propósito**: R7 sin `aria-hidden` (un pseudoelemento no admite atributos), un segundo «·» que el diseño no nombraba y la cabecera «Carga» escondida. Cifras de `qa-tester` el 2026-12-19, no recontadas aquí: pantallas **2462** pruebas en 109 archivos (eran 2458), `ng build` sin avisos, los 8 contratos sin diferencia; 17 mutaciones, 15 mueren con las del constructor y 2 con la prueba nueva de QA; servidor sin tocar, **3509** en 283 XML sobre `6c0aef13`; visto en un Chromium 159 a 360 px con el árbol de accesibilidad (cada celda bajo su cabecera; antes, ninguna) y 6 de 6 comparaciones de píxeles iguales; sin comprobar con un lector de pantalla de verdad. Notas: 58, sin cambio (`find`). Deuda recontada con la receta de la nota: **152 filas, 60 tachadas, 92 abiertas** (eran 151, 60 y 91; no cierra ninguna y abre una: «EMP» anunciado dos veces en teléfono). **Corregido**: las frases que decían que `lecturasEsperadas` «sigue» en `tipos.ts` y que la corrección de la tabla de exactitud «no entró» (en `decisiones-tecnicas-malphasos` y `hoja-de-ruta-producto`, con traza); la función Java del mismo nombre no se tocó. **Y una contradicción con lo pedido**: `git branch --no-merged main` **no da ninguna rama** aunque existen `feat/standard-certificate-reading` y `feat/standard-certificate-reading-screens` —el lote de la lectura con IA del certificado de un patrón, decidido por el usuario el 2026-12-19 para la versión 2.0—, porque se crearon sobre `main` y aún no tienen commits propios (`git rev-list --count main..<rama>` da 0). Tres reglas nuevas de frontend. Ver [[decisiones-tecnicas-malphasos]], [[arquitectura-frontend-malphasos]], [[hoja-de-ruta-producto]] y [[deuda-tecnica-y-riesgos]].

## [2026-12-19] ingest | Leer el certificado de un patrón con IA (`V77`), en `main`

Mergeado el 2026-12-19 con el visto bueno del usuario, por cuatro merges: `6f9284fd` (servidor), `2af62d0e` (su rama de QA), `a0fce141` (pantallas) y `aea7117c` (su rama de QA). Rango de la pasada: `07b7ff08..aea7117c`, 142 archivos. **Qué es**: en Catálogo › Patrones se sube el PDF del certificado de un patrón, se guarda en la base (por su SHA-256) y, si el servidor tiene clave (`ANTHROPIC_API_KEY`), la IA —el SDK oficial de Java— lo lee con salida estructurada y **propone**; una persona revisa contra el PDF y confirma. El número de certificado decide: igual, completa; distinto, renueva y el que sale pasa a «Certificados anteriores». El servidor escoge la mayor U de cada unidad. **Ningún requisito de la ERS lo pide.**

Notas tocadas: [[decisiones-tecnicas-malphasos]] (sección nueva: las decisiones del usuario D1 a D6 y las que siguieron, las del arquitecto D7 a D14, la arquitectura y todo lo que cambiaron las tres revisiones y QA —el «%» de dos unidades, el bloqueo de la fila del patrón, el PDF con restricciones de propietario, las páginas contadas recorriéndolas, un solo análisis a la vez, `certificadoPdf` solo con la autoridad de lectura, el separador de miles, el flujo con `max_tokens` 64000, la bomba de descompresión y por qué no bastaron ni los ajustes de PDFBox ni atrapar la falta de memoria, pdf.js siempre y su costo, la confirmación de respuesta perdida—; y **corregido** el cierre de la cuarta ola, que decía «no está en `main`»), [[esquema-bd-malphasos]] (`V77`, diagrama, **45 tablas, 66 foráneas, 87 `CHECK`, 13 parciales, 77 migraciones**; la tabla de cifras, la sección de `equipment` —de 20 a 23 tablas— y el mapa de módulos), [[modelo-de-permisos]] (`equipment-certificate.read` y `.write`: **26** autoridades; el límite: la de escritura no cuida la U), [[dominio-equipo-mantenimiento]], [[arquitectura-frontend-malphasos]], [[sistema-de-diseno-malphasos]], [[dockerfile-y-contenedores]] y [[docker-compose]] (la clave y las tres variables opcionales; `ANTHROPIC_LOG` no se pasa nunca), [[hoja-de-ruta-producto]] (hecho; lo que falta para la 2.0; **corregido** «no mergeado», con traza) y [[deuda-tecnica-y-riesgos]]. **No entra en [[piezas-provisionales]]**: es una pieza permanente detrás de un puerto.

**Medido por esta pasada** (sobre la base de desarrollo con `V77` aplicada, `psql` de solo lectura): Flyway en 77 (77 filas con éxito, 77 archivos); 45 tablas, 66 foráneas, 87 `CHECK`, 13 índices únicos parciales, 32 tablas con borrado lógico, los nueve índices de `V77`; 16 patrones, ninguno con huella. **`verificar-esquema.py` ejecutado: 260 columnas dibujadas, 45 tablas reales, todas existen, salida 0.** Deuda recontada con la receta de la nota: **162 filas, 60 tachadas, 102 abiertas** (eran 152, 60 y 92): el lote no cierra ninguna y abre diez. Notas: **58**, sin cambio (`find`): ninguna nota nueva, el lote cabe en las que había.

**Cifras de `qa-tester`, citadas** (2026-12-19, sobre el árbol de `aea7117c`): servidor **3809** `<testcase` en 305 XML de Surefire, cero fallos, en el orden por defecto y en el inverso (eran 3509 en 283); pantallas **2560** pruebas en 114 archivos, cero fallos (eran 2462 en 109); `ng build` sin avisos; los 8 contratos sin diferencia. Mutaciones: 49 en el servidor y 25 en las pantallas sobre las puntas finales, las que sobrevivían quedaron cubiertas por pruebas nuevas o son equivalentes; quitar el `catch` de `OutOfMemoryError` sobrevive a la batería. `V77` ensayada dos veces sobre una copia de desarrollo, con los 16 patrones y sus incertidumbres idénticos byte a byte. **No comprobado por nadie**: la API real de Claude (no hay clave), Firefox y Safari, un lector de pantalla hablando.

**Lo que dijeron los diez certificados reales** (están en `raw/`, de tres laboratorios, y **no salen de ahí**; esta ingesta no nombra laboratorio, número, serie ni persona): PDF con restricción de propietario, el k casi nunca es 2, fechas día/mes, miles con punto o con espacio, los patrones del propio laboratorio listados dentro de cada certificado y las U de las masas en mg. **Pendiente, y no hecho**: la prueba real con tres modelos (espera la clave del usuario) y el lote 2, la conversión de unidades (`V78`), **en construcción en dos ramas apiladas, no mergeado**; a la fecha `git branch --no-merged main` da cuatro ramas de ese lote. **La última versión etiquetada sigue siendo la 1.6.0**; nada se subió, etiquetó ni desplegó.

## [2026-12-20] ingest | Leer el certificado de un patrón con IA, segundo lote: la conversión de unidades (`V78`) y los PDF en un proceso aparte

Dos merges del 2026-12-20, con el visto bueno del usuario («si, únela cuando QA dé verde»): `ae976339` (`qa/certificate-pdf-bound`: el servidor de la conversión, la inspección aparte y las pruebas de QA) y `76f617cc` (`qa/certificate-unit-conversion-screens`: las pantallas). Rango de la pasada: `e14c96c9..76f617cc`, 63 archivos. **`V78` es la última migración** (aplicada a la base de desarrollo); la última etiqueta sigue siendo la 1.6.0 y **no se subió, etiquetó ni desplegó nada**. **Qué es**: (1) la **U que se lee de un certificado se convierte a la unidad en que el patrón se usa** —`unidad_medida.d_factor_conversion`, sembrada en 31 de las 46 unidades; sin factor, a propósito, temperatura, frecuencia y concentración—, **al proponer y al cambiar la unidad en la revisión, nunca al calcular**, redondeando hacia arriba; decidido por el usuario el 2026-12-19 («sí pasemos de miligramos a gramos la incertidumbre»); (2) **el PDF subido se revisa en una JVM aparte** (256 MB, 20 s, uno a la vez con cuatro esperando, entorno vacío, directorio de trabajo privado, falla cerrado), decisión D15 del arquitecto, y **«ocupado» responde 503 `ERR_EQUIPMENT_040` con `Retry-After`**, no 400 `ERR_EQUIPMENT_031`.

Notas tocadas: [[decisiones-tecnicas-malphasos]] (sección nueva al final: las decisiones, la conversión con sus dos errores silenciosos —el desplegable que dejaba guardar un número bajo una unidad a la que no se convirtió y la nota que tapaba un error de mil veces— y **la historia del tope de inflado contada como lo aprendido**: un tope medido antes de abrir, tres formas que lo saltaban, un lector de PDF propio, cuatro formas más, el hallazgo de que `Loader.loadPDF` infla por sí solo y de que un PDF con cifrado de propietario y desplazamientos mal no se puede medir dentro del proceso, y la decisión de aislar la biblioteca; qué es el aislamiento y qué **no** es —no es un límite de privilegios—; y «ocupado no es archivo ilegible»; y corregidas con traza las afirmaciones del primer lote que esto deja falsas: «convertirá… no mergeado», «PDFBox abre» dentro del proceso, la bomba y su tope, el `catch` sin prueba, la clave «que espera el usuario»), [[esquema-bd-malphasos]] (`V78`: diagrama, subsección, cifras y el guion), [[dominio-equipo-mantenimiento]] (la unidad lleva su factor, el puerto de uso, `UnitConverter`), [[arquitectura-frontend-malphasos]] y [[sistema-de-diseno-malphasos]] (aritmética exacta con enteros, el factor leído de su texto decimal, convertir no es revisar, una unidad propuesta solo ofrece las convertibles, el aviso 503 que conserva el archivo), [[dockerfile-y-contenedores]] y [[docker-compose]] (la segunda JVM al subir un certificado: un tercio de segundo y unos 300 MB, dos ajustes que los compose no pasan, las recomendaciones de endurecimiento sin aplicar), [[hoja-de-ruta-producto]] (el lote hecho; lo que falta para la 2.0) y [[deuda-tecnica-y-riesgos]]; y el `CONVENCIONES.md` de la raíz (celda de `equipment`, lista de migraciones, resumen del esquema, fila de `main`, cifras de pruebas, la cuenta de deuda, el párrafo de las ramas, dos viñetas del frontend).

**Medido por esta pasada** (sobre la base de desarrollo con `V78` aplicada, `psql` de solo lectura): Flyway en 78 (78 filas con éxito, 78 archivos); 45 tablas, 66 foráneas, 88 `CHECK`, 13 índices únicos parciales, 32 tablas con borrado lógico; 31 de 46 unidades con factor (masa: mg 0,001, g 1, kg 1000). **`verificar-esquema.py` ejecutado: 261 columnas dibujadas, 45 tablas reales, todas existen, salida 0.** **Deuda recontada con la receta de la nota, antes y después de tocarla**: antes 162 filas, 60 tachadas, 102 abiertas; después **170, 62 y 108** (cerradas dos, abiertas ocho). **Notas: 58 con `find wiki -name '*.md'`, sin cambio.** `git branch --no-merged main` no da ninguna rama (ignorando la de esta pasada y las `worktree-agent-…`).

**Cifras de `qa-tester`, citadas** (2026-12-20, sobre el árbol combinado de `main` en `e14c96c9` más las dos ramas de QA): servidor **3924** `<testcase` en 317 XML de Surefire, cero fallos en los dos órdenes, **más una prueba de QA añadida después y corrida sola** (el árbol de `76f617cc` tiene 3925); pantallas **2590** pruebas en 115 archivos, cero fallos (eran 3809 en 305 y 2560 en 114 sobre `aea7117c`); `ng build` sin avisos; los 8 contratos sin diferencia; la prueba del jar empaquetado corrió (2, sin saltarse). Mutaciones: conversión 44 (42 mueren, 2 cubiertas), inspección aparte 17 (16, una cubierta), 503 de «ocupado» 13 (12, una cubierta). `V78` ensayada sobre una copia de desarrollo: aplica, 31 factores exactos, 15 unidades nulas, nada guardado tocado. Imagen real en su propio contenedor: PDF honrado 201 en ~0,5 s, bomba de 1 GB 400 en ~1,1 s con la aplicación respondiendo, el entorno del hijo sin la clave ni la contraseña de la base, sin `java` la subida falla cerrada. **Los diez certificados reales** (en `raw/`, que no salen de ahí; esta ingesta no nombra laboratorio, número, serie ni persona, ni los valores de ninguna incertidumbre) **los acepta la inspección**, informados solo por índice; cuatro con restricción de propietario y cinco con flujos de objetos. Sin comprobar por nadie: la API real de Claude en una prueba, Firefox y Safari, un lector de pantalla, la imagen bajo un límite de memoria. Esta pasada no recontó ninguna prueba.

**Pendiente, y no hecho**: la **prueba de los tres modelos** —aprobada por el usuario, con la clave puesta en su `.env` local el 2026-12-20 y la hoja de respuestas en revisión suya; **las lecturas no se han corrido, no hay ningún resultado**—, la ronda completa de mutaciones que pide la regla del usuario antes de una versión, registrar a mano el patrón nuevo, y las decisiones del usuario sobre versión, etiqueta, subida y despliegue. **Correcciones de esta pasada a lo que el primer lote dejó escrito**: la conversión ya no es «sin mergear»; el tope de inflado y el respaldo de falta de memoria **se retiraron** y sus dos filas de deuda se tacharon; «`git branch --no-merged main` da cuatro ramas» ya no es cierto. Hallazgo para quien despliegue: **la inspección protege la memoria, no es una caja de arena**; las recomendaciones (`app.jar` de root, `cap_drop`, raíz de solo lectura, `mem_limit`, un contenedor lateral sin red) son del usuario y no se aplicaron.

## [2026-12-20] ingest | La prueba de los tres modelos: resultado

Corrección de lo que la entrada anterior de este día dejó escrito («la prueba de los tres modelos: aprobada, sin correr, sin resultado»): **se corrió ese mismo día**, después, con la aprobación del usuario de la hoja de respuestas y de las lecturas («si apruebo manda las pruebas»). **Medida por la sesión principal, no por QA.** 60 lecturas —los diez certificados reales de `raw/` × Opus 5.5, Sonnet 5.5 y Haiku 5.5 × 2 corridas— con el `ClaudeCertificateReaderAdapter` y la `CertificateProposalRule` del jar de la aplicación en marcha (el árbol de `76f617cc`), las 46 unidades del catálogo en su orden y la copia sin restricciones para los PDF con restricción de propietario; solo cambió el modelo; ninguna lectura falló ni se reintentó; la clave viajó como variable de entorno. El arnés, la hoja de respuestas, las 60 respuestas y el resultado calificado viven en `raw/`, fuera de git; **esta entrada no nombra laboratorio, número, serie, archivo, instrumento ni valor de ninguna incertidumbre**.

**Resultado** (cada dato correcto, vacío, dudoso o equivocado sin aviso, como lo propondría el sistema): Opus 5.5, 168 datos, 165 correctos, 1 vacío, 0 dudosos, **0 equivocados sin aviso**, unos 0,064 USD y 9,5 s por certificado, 9 de 10 pares de corridas iguales; Sonnet 5.5, 172 datos, 158, 8, 2, **2**, unos 0,029 USD y 6,5 s, 10 de 10; Haiku 5.5, 170 datos, 162, 4, 1, **1**, unos 0,002 USD y 9,1 s, 8 de 10. Costo total, unos 1,89 USD, con los tokens medidos a precio de lista (no la factura). **Los tres errores sin aviso son el mismo**: la U de una masa devuelta en gramos donde el certificado dice miligramos (mil veces), con confianza alta y diciendo que la unidad vista era «g»; el servidor no puede notarlo y solo lo atrapa quien compara contra el PDF. Sonnet y Haiku no reconocieron una unidad de latidos por minuto abreviada en español como `lpm`; Opus sí. Las trampas previstas las pasaron los tres. **Conclusión por la regla acordada: queda Opus 5.5**, que ya es el valor por defecto; nada cambia en el código; la decisión final es del usuario. Límite: diez certificados de tres laboratorios y dos corridas.

Notas tocadas: [[decisiones-tecnicas-malphasos]] (subsección «La prueba de los tres modelos» y las líneas que decían «sin correr», corregidas con traza), [[hoja-de-ruta-producto]] (la prueba hecha; para la 2.0 queda la ronda completa de mutaciones y las decisiones del usuario), [[deuda-tecnica-y-riesgos]] (fila nueva: la unidad equivocada de la misma magnitud con confianza alta, que el servidor no detecta; **recontada con la receta de la nota: 171 filas, 62 tachadas, 109 abiertas**, eran 170, 62 y 108), `index.md` y el `CONVENCIONES.md` de la raíz. Notas: 58, sin cambio.


## [2026-12-20] ingest | El `CONVENCIONES.md` de la raíz, archivado literal antes de adelgazarlo

Decidido por el usuario el 2026-12-20 («si, prepara la rama»): el `CONVENCIONES.md` de la raíz pesa unos 192 000 caracteres (191 666 bytes en `main`), se importa entero en cada sesión y en cada subagente, y la mayor parte es historia. Se adelgaza a lo que está en vigor, y **antes**, en un commit propio, se archiva entero: nota nueva [[historia-del-archivo-de-convenciones]], con una introducción, la copia literal de `git show main:CONVENCIONES.md` entre las marcas `<!-- INICIO DE LA COPIA LITERAL -->` y `<!-- FIN DE LA COPIA LITERAL -->` —comprobada con `diff` y `cmp` contra `main`: idéntica byte a byte— y el encabezado vacío «Cambios desde el 2026-12-20», donde desde ahora se añade la traza de lo que el archivo de la raíz deje de decir. Sin diff de código: no es una pasada tras un merge.

Notas tocadas: la nueva y `index.md` (sección 3, «Cómo se llegó hasta aquí», y el pie). **Notas: 59 con `find wiki -name '*.md'`** (eran 58).

## [2026-12-20] ingest | El `CONVENCIONES.md` de la raíz, adelgazado a lo que está en vigor

Segundo commit de la rama `docs/slim-root-conventions`, decidido por el usuario el 2026-12-20. El archivo pasa de **191666** a **36735** bytes (`wc -c`; el tope pedido era 50 000) y no lleva ningún «decía» (`grep -c` da 0). Arriba entra la regla nueva: **el archivo dice solo lo que está en vigor**, y cuando un hecho cambia se reemplaza allí y la traza se añade al final de [[historia-del-archivo-de-convenciones]], que guarda la copia literal de antes (archivada en el commit anterior). Se conservan todas las reglas de trabajo, de código, de esquema, de REST, de OpenAPI, de pruebas y del frontend, cada una en una línea; la tabla de módulos queda en una celda corta por módulo, con lo que impone hoy y la nota que leer; las migraciones, en cuántas son (78), la última (`V78__unit_conversion_factor`) y cómo listarlas; las cifras, solo la última medición (QA, 2026-12-20: 3924 en 317 XML más una, y 2590 en 115). Lo que dejó de afirmar por no ser cierto hoy está anotado en «Cambios desde el 2026-12-20» de esa nota. Ningún otro `CONVENCIONES.md` cambió: el de `SecondBrain/` no dice que las trazas del archivo de la raíz vayan en línea. Notas: 59, sin cambio desde el commit anterior.

## [2026-12-20] lint | El `CONVENCIONES.md` adelgazado, contra su copia literal

Tercer commit de `docs/slim-root-conventions`, tras la revisión de la sesión principal: tres frases de la versión adelgazada afirmaban más que la copia literal o se dejaban un hecho operativo (que toda ventana modal atrapa el foco, una coletilla ajena a `linkedSignal`, y la clave de la lectura con IA que faltaba en la celda de `equipment`), y una relectura de la tabla de módulos y de la lista del frontend encontró cinco más del mismo tipo. Corregidas, con la traza en «Cambios desde el 2026-12-20» de [[historia-del-archivo-de-convenciones]]. Notas: 59, sin cambio.

## [2026-12-20] ingest | La segunda ronda completa de mutaciones y el verbo de «Importar datos»

Después de `294a1d8d`, mergeado por `92a61098` (servidor), `a358c2c3` (pantallas) y `0ec83707` (el arreglo del texto, commit `a4c0bb75`). **La segunda ronda completa antes de una versión, hecha el 2026-12-20** por la regla del usuario del 2026-12-16 y a petición suya («hazlo»): lo construido después de la primera ronda más lo anotado sin mutar. **1150 mutaciones** (641 del servidor, 509 de pantallas); 927 ya morían, **179 sobrevivían y ahora mueren con 189 pruebas nuevas**, 39 son equivalentes, 3 solo se ven en un navegador (M016, B072, E018), 1 no tiene forma que compile y 1 estaba repetida. **Ningún defecto de producción** que cambie un dato; solo pruebas en los dos merges. El único hallazgo fue un texto: con un solo registro nuevo «Importar datos» decía «Entran 1 registro nuevo.»; por decisión del usuario del mismo día ahora dice «Entra 1 registro nuevo.» y «Entró 1 registro nuevo.», con la frase armada en un solo sitio (`entranRegistrosNuevos`).

**Cifras de `qa-tester`, citadas** (esta pasada de wiki no corrió ninguna batería): servidor **4031** `<testcase` en 333 XML de Surefire, cero fallos en el orden por defecto y en el alfabético inverso, sobre `e87589b7` (base de 3925 en 318 sobre `b5d58d54`); pantallas **2673 pruebas en 116 archivos** sobre `6422198c` (base de 2590 en 115), cero fallos, `ng build` sin avisos y los 8 `npm run contrato:*` sin diferencia; con el arreglo del verbo, **2677 en 116** sobre `a4c0bb75`, las 8 mutaciones del arreglo mueren, sin mirarlo en un navegador real. **Nadie corrió la suite del servidor sobre el árbol combinado final**; los merges posteriores a `e87589b7` no tocan ningún archivo de `malphasos/` (comprobado por esta pasada con `git diff --stat e87589b7 0ec83707 -- malphasos`, vacío). Desviación que QA declaró: las 104 del servidor «que mueren con prueba nueva» se confirmaron con una pasada de alcance (toda clase de prueba que nombra la pieza) y no con la suite completa una por una.

**Medido por esta pasada**: las filas de deuda propia con la receta de la nota, **173, 62 tachadas, 111 abiertas** (eran 171, 62 y 109; no cierra ninguna y abre dos); las notas del wiki con `find wiki -name '*.md'`, **59**, sin cambio.

Notas tocadas: [[decisiones-tecnicas-malphasos]] (sección «La segunda ronda completa antes de una versión», con la subsección del verbo; y las líneas que decían que faltaba la ronda, corregidas con traza), [[hoja-de-ruta-producto]] (la ronda hecha; para la 2.0 quedan las decisiones del usuario y tres comprobaciones en un navegador), [[deuda-tecnica-y-riesgos]] (dos filas nuevas: dos piezas del servidor que solo usan las pruebas, y las tres comprobaciones de navegador), [[arquitectura-frontend-malphasos]] (tres trampas de las pruebas: `responderA` se traga las peticiones repetidas, un tiempo agotado no es una muerte y el `node_modules/node_modules` del entorno), [[historia-del-archivo-de-convenciones]] (la traza de las cifras reemplazadas) y `CONVENCIONES.md` de la raíz (pruebas, versiones y conteo de deuda, en su sitio). **Sin nota nueva.**

**Pendiente, y no hecho**: las tres comprobaciones en un navegador (M016, B072, E018) y la decisión del usuario sobre la versión, la etiqueta, la subida y el despliegue; ni la API real de Claude se llamó en la ronda.

## [2026-12-20] ingest | La versión 2.0.0, etiquetada y subida

Después de `25df1715` (`chore: version 2.0.0`), unido a `main` por el merge `c3b21942`. **La etiqueta anotada `v2.0.0` está sobre ese merge, y `main` y la etiqueta se subieron a GitHub el 2026-12-20**, por petición del usuario. **Nada se ha desplegado: el servidor en línea sigue en la 1.6.0**; desplegar, cargar datos reales y poner la clave de la API en el servidor real son del usuario. Es versión mayor por decisión suya, con tres razones (calibrar, un dato de la empresa que puede salir del servidor, el formato de carga que cambió). De las tres comprobaciones de navegador, **M016 (el `span 2` de `hv-ancho`) la miró el usuario ese día y dijo que se ve bien; B072 y E018 siguen sin confirmación suya y la versión se etiquetó con ellas pendientes**, por decisión del usuario.

**Cifras citadas, no medidas por esta pasada** (la sesión principal las midió con `git`): se subieron 978 commits sobre un remoto que estaba en la 1.6.0 más 99 commits; trece migraciones en la versión, siete de las cuales mueven datos (cuerpo del commit de versión). **Medido por esta pasada**: las notas del wiki con `find wiki -name '*.md'`, **59**, sin cambio; las filas de deuda no se movieron (la fila de los comportamientos de navegador sigue abierta), de modo que no se recontaron ni se citan.

Notas tocadas: [[hoja-de-ruta-producto]] (sección nueva «La 2.0.0 salió el 2026-12-20» y las dos líneas que decían que la versión, la etiqueta y la subida estaban por hacer, corregidas con traza), [[decisiones-tecnicas-malphasos]] (sección nueva «La versión 2.0.0» con la decisión y sus razones, y dos líneas antiguas con traza), [[deuda-tecnica-y-riesgos]] (la fila de las comprobaciones de navegador: de tres a dos), [[historia-del-archivo-de-convenciones]] (la traza del párrafo «Versiones») y `CONVENCIONES.md` de la raíz (ese párrafo, en su sitio). `index.md`: el resumen de [[hoja-de-ruta-producto]]. **Sin nota nueva.**

**Pendiente, y no hecho**: el despliegue y la carga real (del usuario) y las dos comprobaciones en un navegador (B072, E018).

## [2026-12-20] lint | «Los merges posteriores no tocan `malphasos/`» dejó de ser cierto con la versión

Corrección a aviso de la sesión principal. El párrafo «Pruebas» del `CONVENCIONES.md` de la raíz decía que los merges posteriores a `e87589b7` no tocan `malphasos/`; con `git diff --stat e87589b7 main -- malphasos` (esta pasada, 2026-12-20) da **un archivo, `malphasos/pom.xml`, una inserción y un borrado**: el número de versión (`1.6.0` a `2.0.0`, commit `25df1715`) y nada más. Ahora el archivo dice que nadie corrió la suite del servidor sobre el árbol combinado final y que eso es lo único que cambió ahí. Traza en [[historia-del-archivo-de-convenciones]]; matiz con fecha en [[decisiones-tecnicas-malphasos]]. Las entradas fechadas anteriores de este registro (la del 2026-12-20 sobre la segunda ronda, que dice «vacío» sobre `0ec83707`) **siguen siendo ciertas para ese commit** y no se tocan. Sin nota nueva; 59 notas.

## [2026-12-20] ingest | Las tres comprobaciones de navegador, hechas por el usuario

Después de la 2.0.0 (`c3b21942`) y de los merges de wiki posteriores. El usuario miró a mano, en la aplicación local, **escoger dos veces seguidas el mismo PDF en la ventana de leer un certificado (B072) y que «Ver en el PDF» salte a la hoja correcta (E018)** («ya revisé las otras dos»); con el `span 2` de `hv-ancho` (M016), que miró antes ese día, **las tres comprobaciones de la segunda ronda completa están hechas**. **Ninguna prueba automática las cubre**: jsdom no mide ni dibuja, y lo cerrado es la mirada, no una prueba. La versión se había etiquetado con B072 y E018 pendientes, por decisión suya, y eso sigue siendo cierto del momento de la etiqueta.

**Medido por esta pasada** con la receta de [[deuda-tecnica-y-riesgos]]: **173 filas de deuda propia, 63 tachadas, 110 abiertas** (eran 173, 62 y 111: se tachó la fila de los comportamientos de navegador y no entró ninguna nueva); las notas del wiki, 59, sin cambio.

Notas tocadas: [[deuda-tecnica-y-riesgos]] (la fila, tachada con fecha y quién; y la nota de recuento), [[hoja-de-ruta-producto]] (lo que queda tras la 2.0.0 ya no incluye B072 ni E018), [[decisiones-tecnicas-malphasos]] (nota fechada en «La versión 2.0.0»), [[historia-del-archivo-de-convenciones]] (la traza de «Versiones» y de la cifra de abiertas), `index.md` (dos resúmenes) y `CONVENCIONES.md` de la raíz (esos dos sitios, en su lugar). **Sin nota nueva.**

**Pendiente, y no hecho**: el despliegue y la carga real, del usuario.

## [2026-12-20] ingest | El servidor en línea, en la 2.0.0 y con los datos reales

No hay diff de código: es un hecho que cambió, dicho por el usuario; **ninguna sesión vio el servidor ni corrió el compose de producción**. **El usuario decidió no actualizar desde la 1.6.0**: el servidor solo tenía datos de prueba, así que lo tumbó con sus volúmenes e instaló la 2.0.0 desde cero, creó el SuperUsuario, validó el paquete de carga (sin errores) y lo aplicó una vez. **Cuentas pegadas por él desde el servidor**: `cliente` 108, `equipo_cliente` 3032, `orden_trabajo` 2809, `reporte_servicio` 7526. Los pasos «Actualizar desde la 1.6.0» de `CHANGELOG.md` no se usaron y siguen sin probarse en un servidor. Del usuario queda la clave de la API, los PDF de los certificados de los patrones, «Dar acceso» y el endurecimiento del despliegue.

**Medido por la sesión principal** (no por QA ni por esta pasada), con el servidor de `main` de ese día (merge `612ad1ac`, `V78`) sobre una base vacía desechable: el paquete real valida 200 sin errores, se aplica entero en 74 s y deja 108, 3032, 2809, 7526 y 157 personas, con todas las hojas de vida y los reportes compuestos a HTML. **Hallazgo**: validar el mismo paquete sobre una base que ya lo tiene da `valida=false` con 998 errores (890 + 108); es la regla que impide cargar dos veces, no un defecto, pero parece un paquete malo.

**Medido por esta pasada** con la receta de [[deuda-tecnica-y-riesgos]]: **174 filas, 63 tachadas, 111 abiertas** (eran 173, 63 y 110: entra una fila abierta y no se cierra ninguna, porque el despliegue y la carga no eran filas); las notas del wiki, 59, sin cambio.

Notas tocadas: [[hoja-de-ruta-producto]] (sección nueva y la viñeta de la 2.0.0 corregida con traza), [[decisiones-tecnicas-malphasos]] (la frase «nada se ha desplegado» corregida con traza, y sección nueva con la decisión de instalar de cero y el comportamiento de `dataload`), [[deuda-tecnica-y-riesgos]] (fila nueva y la nota de recuento), [[historia-del-archivo-de-convenciones]] (la traza de «Versiones» y de la cifra), `index.md` (dos resúmenes) y `CONVENCIONES.md` de la raíz (esos dos sitios). **Sin nota nueva.**

**Pendiente, y no hecho**: del usuario, la clave de la API, los PDF de los certificados, «Dar acceso» y el endurecimiento.

## [2026-12-21] ingest | «Powered by MalphasOS» en los PDF y las propiedades que escribe el servidor

Unido a `main` el 2026-12-21 por el merge `c98d5134`, con el visto bueno del usuario: 14 commits (`cd5cc8ce` a `d1311869`) de cinco ramas apiladas, ya borradas; 45 archivos de `malphasos/`. **Sin migración, sin cambio del API y sin cambio en el frontend.** Cada PDF de los cinco documentos lleva «Powered by MalphasOS <versión>» abajo a la derecha de cada página y las propiedades Autor (la empresa), Creador y Productor, escritas por el servidor con PDFBox. La versión sale de `pom.xml` por `app.version` y el servidor no arranca si no es `N.N.N`. **El número de versión no se subió**: `pom.xml` sigue en 2.0.0; el número, el `CHANGELOG.md` y la etiqueta son del usuario.

**Corregido con traza**: la decisión A7 del diseño («el navegador deja de publicarse») **era falsa tal como se escribió**, porque Gotenberg escribe las propiedades con ExifTool como actualización incremental y el diccionario viejo de Chromium se quedaba en los bytes; lo halló la revisión de seguridad, lo probó QA y lo corrige C1 (PDFBox reescribe el archivo entero). El mecanismo de A6 («el convertidor los pasa a Gotenberg») y la regla R12 también quedaron sustituidos por C1. Todo está en [[decisiones-tecnicas-malphasos]] con sus fechas.

**Medido por `qa-tester`** (no recontado por esta pasada): servidor **4157 `<testcase` en 338 XML de Surefire**, cero fallos, en el orden por defecto y en el alfabético inverso, sobre `d1311869`; antes, sobre `1c41996c`, 4143 en 337 y las pantallas 2677 en 116 archivos, `ng build` sin avisos (el frontend no se volvió a correr, porque nada fuera de `malphasos/` cambió). Mutaciones: las 12 de la primera ronda y las de la segunda, todas mueren; quedan sin mutar, para la ronda completa, el corte a 200 caracteres, los textos exactos de `texto()` y `creador()`, el `gap` y el `alt` de la hoja de vida, el `text-align` de cada caja y el valor de «Productor». **Medido por esta pasada**: `git diff --stat d1311869 c98d5134 -- malphasos malphasos-frontend` sale vacío (la suite de QA corrió sobre un árbol idéntico al combinado).

**Recontado por esta pasada** con la receta de [[deuda-tecnica-y-riesgos]]: **183 filas de deuda propia, 63 tachadas, 120 abiertas** (eran 174, 63 y 111: entran nueve filas abiertas y no se cierra ninguna); las notas del wiki, 59, sin cambio.

Notas tocadas: [[decisiones-tecnicas-malphasos]] (sección nueva con U1 a U7, A1 a A10, C1 a C10, las dos trampas y las cifras de QA), [[deuda-tecnica-y-riesgos]] (nueve filas y la nota de recuento), [[hoja-de-ruta-producto]] (sección nueva con lo que queda del usuario), [[historia-del-archivo-de-convenciones]] (la traza de la fila `shared/domain`, «Versiones», «Pruebas» y la cifra de abiertas), `index.md` (tres resúmenes) y `CONVENCIONES.md` de la raíz (esos cuatro sitios, en su lugar). **Sin nota nueva.** Marcadas con la línea de «Desactualizada en parte desde el 2026-12-21»: `hoja-de-vida-formato-impreso` (el pie de la hoja) y `dominio-reporte-servicio` (el pie de los informes).

**Pendiente, y no hecho**: del usuario, el número de versión, el `CHANGELOG.md` y la etiqueta; imprimir una hoja para ver si la impresora recorta la marca; y esperar que, al desplegar esta versión y cada una de las siguientes, los informes guardados se vuelvan a convertir la primera vez que alguien los pida.

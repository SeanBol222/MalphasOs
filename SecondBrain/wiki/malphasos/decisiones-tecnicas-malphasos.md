---
name: decisiones-tecnicas-malphasos
description: Registro cronológico de decisiones técnicas tomadas al construir MalphasOS, con su justificación y en qué se apartan del proyecto original
tags: [malphasos, decisiones, adr, "describe:malphasos"]
updated: 2026-12-21
---

# Decisiones técnicas de MalphasOS

Registro de decisiones tomadas al construir MalphasOS, en el espíritu de un ADR ligero. Se añade una entrada cada vez que se decide algo que condiciona el resto del proyecto. Complementa [[checklist-reutilizacion]]: el checklist dice *qué falta*, esto dice *qué ya se decidió y por qué*.

## Metodología de trabajo

**Micro-commits con revisión previa.** Un cambio lógico por commit, cada preocupación en su propia rama partiendo de `main` actualizado, merge con `--no-ff` para que el historial muestre de dónde vino cada cosa. El usuario revisa el diff antes de cada commit. Nada se commitea sin haber sido verificado de verdad (tests corriendo, servicios levantados).

## Stack y build

| Decisión | Elegido | Por qué |
|---|---|---|
| Spring Boot | **4.1.1** (original: 4.0.6) | Es lo que generó Spring Initializr; no había razón para bajar de versión. Trae diferencias reales, ver [[stack-spring-boot-4-particularidades]] |
| Java | **21** (LTS) | Coincide con el proyecto original. El `JAVA_HOME` de la máquina apunta a Java 26 vía mise, así que el build se corre con `JAVA_HOME=/usr/lib/jvm/java-21-openjdk` |
| groupId | `com.malphasos` | MalphasOS es producto propio, separado del namespace `com.bolivar.bioingenieria` del cliente |
| MapStruct | **1.6.3** (original: 1.5.5.Final) | Mejor soporte para Java 21+; el patrón de [[patron-mapper-mapstruct]] no depende de la versión |
| Jackson | **ninguna dependencia explícita** | Spring Boot 4 ya trae Jackson 3 de serie; declararlo a mano fue lo que generó la mezcla rara en el original |

## Base de datos

| Decisión | Elegido | Por qué |
|---|---|---|
| Esquema | **Flyway** (original: scripts `initdb`) | Los scripts de `/docker-entrypoint-initdb.d` solo corren al crear el volumen: cambiar el esquema obliga a borrar la base. Flyway versiona y es reproducible en cualquier entorno. Ver [[esquema-bd-v4]] para el modelo destino |
| Propiedad del esquema | **Flyway, exclusivamente** | `ddl-auto: validate` — Hibernate nunca modifica el esquema, solo verifica que las entidades coincidan con lo que crearon las migraciones |
| Primera migración | **baseline sin tablas** | `V1__baseline.sql` solo habilita `pgcrypto` y establece el punto de partida del versionado. Cada módulo de dominio traerá su propia migración, en vez de congelar de golpe decisiones de modelado que siguen abiertas (ver [[relacion-manager-persona]]) |
| PKs | **UUID desde el día uno** | El original tardó cuatro iteraciones en estandarizarlas, ver [[evolucion-esquema-v1-v4]] |
| `open-in-view` | **false** | Evita resolver lazy-loading durante el renderizado de la respuesta; obliga a decidir la carga de datos en la capa de aplicación |

## Testing

| Decisión | Elegido | Por qué |
|---|---|---|
| Base de datos en tests | **Testcontainers** | Levanta un PostgreSQL 17 real, el mismo motor que producción, así las migraciones de Flyway se validan de verdad. H2 habría obligado a escribir SQL al mínimo común denominador, renunciando a `jsonb`, extensiones y tipos propios de Postgres que el dominio sí necesita |
| Qué se testea | **comportamiento, no solo arranque** | Además de `contextLoads`, hay tests que verifican que Flyway efectivamente corrió y que el baseline habilitó la extensión |

## Infraestructura

| Decisión | Elegido | Por qué |
|---|---|---|
| Puerto del backend | **8081** | El 8080 lo ocupa Keycloak, que es su puerto convencional y el que referencian el frontend y la configuración del original |
| Keycloak hostname | **`localhost`** (original: `keycloak.test`) | No obliga a editar `/etc/hosts`. Exige separar `issuer-uri` de `jwk-set-uri`, porque el navegador y el backend alcanzan Keycloak por direcciones distintas: ver [[issuer-uri-vs-jwk-set-uri]] |
| Import de realms | **`--import-realm`** | La variable `KEYCLOAK_IMPORT` del original es de la era WildFly y Keycloak 26 la ignora, ver [[docker-compose]] |
| Servicio de la app en compose | **incluido** desde el commit de contenedorización | Construido desde el `Dockerfile` del módulo, con healthcheck vía Actuator. Ver [[dockerfile-y-contenedores]] |
| Secretos | **`.env` ignorado, `.env.example` versionado** | El repo nunca contiene credenciales reales |
| Theme de Keycloak | **el de por defecto** | `sigma-theme` lleva branding de Bolívar Bioingeniería; MalphasOS tendrá el suyo cuando tenga identidad visual |

## Organización del código

| Decisión | Elegido | Por qué |
|---|---|---|
| Nombres de paquetes | **camelCase, sin sufijo `_hexagon`** | El original usa snake_case (`equipment_hexagon`, `rest_controllers`), que va contra la convención de Java. Se descartó el todo-minúscula pegado (`technicalverification`) por ilegible: camelCase se aparta de la letra de la convención pero gana en claridad |
| Estructura por módulo | **La de `location_hexagon`/`equipment_hexagon`** | Es el patrón de Generación 2, ver [[evolucion-arquitectonica-crud-a-cqrs]]. `application/{ports,services/<entidad>/commands}`, `domain/<entidad>/events`, `infrastructure/{input,output}` |
| Excepciones de dominio | **`domain/exception` en todos los módulos** | El original es inconsistente: `location_hexagon` las pone en `infrastructure/output/errors`. Se unifica y se elimina esa carpeta; `infrastructure/input/errors` se conserva para el ControllerAdvice y el DTO de error |
| Rutas del API | **`/v1/api/<recurso>` en plural** | El original mezcla `/client/v1/api` con `/v1/api/equipment`. Se unifica; los grupos de OpenAPI ya fijan esta convención |
| `TechnicalVerificationEquipment` | **No es paquete de dominio** | El propio código original aclara que no es entidad ni agregado, sino DTO de transporte. Va en `infrastructure/input/model` |

## Configuración transversal (bootstrap)

Migrado desde el original con correcciones, no como copia literal. Ver [[manejo-global-excepciones]] y [[seguridad-keycloak-backend]] para el detalle de qué se corrigió.

| Decisión | Elegido | Por qué |
|---|---|---|
| `GlobalErrorResponse` | **`record`** | Una respuesta de error no debe mutar una vez construida; el original era clase con `@Setter` |
| Detalles de error de BD | **Solo al log, nunca al cliente** | El original devolvía `ex.getMessage()` de `DataAccessException`, exponiendo nombres de tablas y SQL |
| Client id de Keycloak | **Configurable** (`app.security.client-id`) | Estaba hardcodeado como `"sigma-api"` |
| Lectura de claims del token | **Pattern matching de Java 21** | El original hacía casts sin verificar: un token con forma inesperada lanzaba `ClassCastException` |
| Seguridad apagada | **Cadena `permitAll` explícita** (`SecurityDisabledConfig`) | Sin ella, apagar la seguridad no abre la API sino que activa la cadena por defecto de Spring (basic auth con contraseña generada). Ver [[seguridad-keycloak-backend]] |
| Estado actual de la seguridad | ~~**Desactivada en `application.yaml`**~~ → **activa** | Se escribió cuando el realm `malphasos-realm` no existía y definir `issuer-uri` contra un realm inexistente impedía arrancar. **Corregido el 2026-09-08 al verificarlo**: `application.yaml` trae `enabled: ${APP_SECURITY_ENABLED:true}` desde que el realm se importa (2026-08-28). Solo el `application.yaml` de pruebas la apaga, para que cada prueba se centre en su capa |

## Contenedor y despliegue local

| Decisión | Elegido | Por qué |
|---|---|---|
| Imagen de runtime | **JRE sobre Alpine** | El original usaba `eclipse-temurin:21` (JDK completo) para ejecutar. Ejecutar no necesita compilador: menos peso y menos superficie de ataque |
| Usuario del contenedor | **`malphasos`, sin privilegios** | El original corría como root |
| Contexto de build | **`.dockerignore`** | El original no tenía, así que el contexto arrastraba `target/`, `.git/` y el `.env` |
| Arranque | **`ENTRYPOINT`** en vez de `CMD` | El contenedor es la aplicación; los argumentos extra le llegan a ella |
| Proyecto de Compose | **`name: malphasos`** | Agrupa contenedores, red y volúmenes como una unidad, sin depender del nombre del directorio |
| Healthcheck de la app | **Spring Boot Actuator**, solo `health` | Una comprobación de puerto abierto no distingue una app sana de una con la base de datos caída. El resto de endpoints de Actuator queda fuera porque revelan beans, configuración y variables de entorno |
| Detalle del health | **`show-details: when-authorized`** | Un cliente anónimo ve solo `{"status":"UP"}`; el desglose por componente exige autenticación |

⚠️ **Trampa encontrada**: al incorporar Actuator, su health indicator de RabbitMQ intenta conectarse al broker. Por defecto apunta a `localhost:5672`, que dentro del contenedor no existe, así que el healthcheck reportaba DOWN con la aplicación perfectamente sana. Hay que configurar `spring.rabbitmq.host` apuntando al nombre del servicio.

## Módulo de personas

| Decisión | Elegido | Por qué |
|---|---|---|
| Patrón | **Generación 1**, como el original | Decisión explícita del usuario. Con el enum y las reglas de validación en el dominio, la distancia hasta Generación 2 quedó corta: falta `extends AggregateRoot`, una factoría y los eventos |
| `tipoPersona` | **enum `PersonType`** (era `String`) | Como texto libre nada impedía escribir `"ingeniero"`; el error solo aparecía al insertar en la base |
| `RoleType` | **Separado de `PersonType`**, no fusionado | En el original ambos viajan por separado y esa separación parece deliberada: no toda persona necesita usuario |
| Reglas de combinación de tipos | **En el dominio** | En el esquema eran una función sin trigger: código muerto. En el dominio dan mensajes útiles y se prueban sin base de datos |
| Adaptador de comunicación interna | **Aplazado** | Solo existe para que el módulo de clientes hable con personas, y ese módulo aún no existe |
| `createSuperAdminUser` | **Fuera del puerto** | Devolvía `null` sin implementar |
| Idioma del código | **Identificadores en inglés**, campos del dominio en español | Los campos son vocabulario del negocio y coinciden con las columnas de la base |
| Rutas del API | `/v1/api/persons`, subrecursos anidados | El original repartía las de registro entre `/vi/`, `/v1/` y `/v2/` |

## Identidad y seguridad

| Decisión | Elegido | Por qué |
|---|---|---|
| Realm | **Transformado del export original**, no reescrito | Conserva los 21 flujos de autenticación y 14 client scopes internos que un realm escrito a mano perdería |
| Validación de tokens | **`issuer-uri` público + `jwk-set-uri` interno** | Las dos URL no coinciden en Docker; declarar solo la primera produce 401 con tokens válidos. Ver [[issuer-uri-vs-jwk-set-uri]] |
| `frontendUrl` del realm | **Vacío** | Fijado anula `KC_HOSTNAME` y ata el realm a una URL concreta |
| Fuerza bruta | **Activa**, bloqueo a los 5 intentos | El original la tenía apagada y permitía 30 |
| Política de contraseñas | `length(12) and notUsername and notEmail` | ⚠️ Cambia comportamiento: las contraseñas débiles se rechazan al crear usuarios |
| Flujo del client público | **Sin `directAccessGrants`** | La SPA usa PKCE; el flujo de contraseña directa expone credenciales sin aportar nada |
| Roles granulares | ~~**Definidos pero sin usar**, como en el original~~ → **aplicados** | Se decidió heredar el defecto y quedó como decisión abierta. **Resuelto el 2026-09-08**: las 83 operaciones exigen la autoridad de su recurso y el realm reparte 19 roles entre tres grupos. Sí hubo que cambiar los `@PreAuthorize` de todos los controladores, que era el coste que retrasaba la decisión. Ver [[modelo-de-permisos]] |
| Seguridad en pruebas | **Apagada salvo en `SecurityIntegrationTest`** | Cada prueba se centra en su capa; la protección se verifica en un sitio, con el decodificador de JWT sustituido por un doble para no necesitar Keycloak |
| Secretos de los clients confidenciales | **Valores de desarrollo explícitos en el realm** | La alternativa —quitar el campo para que Keycloak genere uno aleatorio en cada importación— es más segura, pero obliga a copiar el secreto a mano desde la consola cada vez que se recrea el contenedor. Este realm ya es de desarrollo y contiene la contraseña de su usuario de pruebas, así que se prefirió la reproducibilidad al clonar. Los secretos se llaman `dev-only-...-change-in-any-real-environment` para que su propio nombre advierta |
| Fallo del servicio contra Keycloak | **502, no 401** | Quien no consiguió autenticarse es el servicio contra su dependencia, no quien llama. Un 401 le pide al cliente arreglar algo que no está en su mano. Ver [[traduccion-de-fallos-de-adaptadores]] |

## Pruebas manuales y documentación viva

| Decisión | Elegido | Por qué |
|---|---|---|
| Autenticación en Swagger | **OAuth2 Authorization Code + PKCE** | El esquema bearer obliga a pegar un token que caduca a los cinco minutos. Con el flujo completo, el botón Authorize inicia sesión en Keycloak y el token se inyecta solo |
| Usuario de desarrollo | **`dev.admin` en el realm versionado**, dentro del grupo `admins` | El realm no traía ningún usuario con el que iniciar sesión. Queda reproducible para quien clone el repositorio. ⚠️ Su contraseña está en el archivo: ese realm es solo para desarrollo local |
| Violaciones de integridad | **409, no 500** | El origen es el dato que envió el cliente, no un fallo del servidor |

## Módulo de clientes (decidido el 2026-08-29, antes de escribir código)

| Decisión | Elegido | Por qué |
|---|---|---|
| Patrón arquitectónico | **Generación 2**: `AggregateRoot` + commands + eventos de dominio | `client` es Generación 1 en el original y el wiki lo marca `reusable:no` como patrón. Con 96 archivos, reconvertirlo después sale mucho más caro que construirlo bien. Obliga a migrar antes `shared/domain/events`, coste que `equipment` ya no vuelve a pagar. Ver [[evolucion-arquitectonica-crud-a-cqrs]] |
| Identidad encargado↔persona | **Entidad propia con `@MapsId`** sobre `Person` | Conserva la forma del esquema —`encargado.k_identificador` como PK y FK a la vez— sin migrar datos, y hace visible para JPA una relación que hoy solo existe en la base y en el orden de dos llamadas de un método privado. La alternativa, absorber el rol dentro de `Person`, da un modelo más simple pero invierte la dependencia entre módulos: `person` pasaría a conocer sedes y áreas. Ver [[relacion-manager-persona]] |
| `tipoEncargado` | **Enum `ManagerType`** (`HEADQUARTER`, `SERVICE_AREA`) | Es un `String` en el original, con un javadoc que documenta dos valores que la restricción rechaza. Mismo tratamiento que recibió `tipoPersona` |
| Orden de migración | ~~`PersonCommunicationPort` → `shared` → `V3__client.sql`~~ → **`location` completo antes que `client`** | Corregido el 2026-08-29, ya empezado: `sede.k_id_ciudad` es `NOT NULL` y apunta a `ciudad`, que a su vez necesita `pais`. Sin las tablas de ubicación la migración de clientes no se puede ni escribir. `location` es además el módulo más pequeño de Generación 2, así que estrena el contrato de eventos con poco en juego. Ver [[migracion-location-hallazgos]] |
| `representante_legal` | **Se porta y se implementa** | La tabla existe en el esquema y no tiene una sola línea de código en el original. Vincula persona y cliente por identidad compartida, igual que `encargado`, y es lo que le falta al tipo `CEO_CLIENT` para asociarse a su cliente: sin ella el enum y el grupo del realm existen sin poder usarse |

## Módulo de ubicaciones (migrado el 2026-08-29)

| Decisión | Elegido | Por qué |
|---|---|---|
| Identidad de `pais` y `ciudad` | **UUID**, con el código ISO como llave natural | El original usaba el código del país, un `varchar(3)`, como llave primaria, y ese `varchar(3)` era el destino de las claves foráneas de `ciudad`, `cliente` y `fabricante`. El código se conserva único, con formato validado, pero deja de ser aquello a lo que apunta medio esquema |
| Unicidad del nombre de ciudad | **Dentro de su país**, no global | Hay un Córdoba en España y otro en Argentina. El original no declaraba unicidad de ninguna clase |
| Igualdad de los agregados | **Por identidad**, nunca por datos | Dos objetos que representan el mismo país lo son aunque difieran sus datos: uno puede ser una versión más vieja del otro. Con `callSuper = true` la comparación acababa en la identidad de `Object` y era siempre falsa |
| Reconstrucción desde persistencia | **`rehydrate(...)`, que no emite eventos** | Recuperar algo de la base no es un hecho del dominio. Si emitiera, cada lectura publicaría un evento de creación |
| Nombre de los eventos de baja | **`Deactivated`, no `Deleted`** | Aquí no se borra nada: el registro permanece con `b_estado_activo` en falso. Quien lea "deleted" concluye razonablemente que la fila ya no existe |
| Renombrar vs. trasladar una ciudad | **Dos eventos distintos** | Mover una ciudad de país cambia la cobertura de todas las sedes que hay en ella; renombrarla no afecta a nadie. Con un único `CityUpdatedEvent` había que comparar el payload contra el estado anterior para saber qué cambió |
| Cambios que no cambian nada | **No emiten evento** | Renombrar con el mismo nombre no registra nada. Anunciar un cambio que no ocurrió obliga a cada consumidor a defenderse de duplicados |
| Autorización en `location` | ~~**`admin.full` en las diez operaciones**~~ → **`location.read` en cuatro y `location.write` en seis** | El hexágono original no tenía ninguna anotación. Se eligió la opción restrictiva apostando a que abrir es más fácil que cerrar, y **eso es exactamente lo que ocurrió el 2026-09-08**: países y ciudades son la tabla de referencia de la que cuelgan clientes, sedes y fabricantes, todo el mundo necesita leerlas y casi nadie tocarlas. Con `admin.full` ni leerlas era posible sin ser administrador |
| Manejo de excepciones | **Se repite por módulo, sin base común** | Resuelve la pendiente que este wiki arrastraba. Cada contexto acotado es dueño de su contrato de error y puede cambiarlo sin arrastrar a los demás; es duplicación de forma, no de comportamiento. Ver [[manejo-global-excepciones]] |
| Mappers de persistencia | **A mano, no con MapStruct** | MapStruct construye por setters o builder, y un agregado de Generación 2 no ofrece ninguno a propósito. Ver [[patron-mapper-mapstruct]] |
| Verbos de escritura | **Solo `PATCH`, sin `PUT`** | Eran caminos duplicados con su comando y su método de agregado propios, y uno etiquetaba su evento con un tipo distinto del que declaraba su clase |
| `DELETE` | **204, pero retira sin borrar** | Es el verbo que un cliente HTTP espera para retirar algo, y el cuerpo vacío no promete que la fila haya desaparecido. Queda dicho en la descripción de OpenAPI |

## Módulo de clientes, decisiones de construcción (2026-09-02)

| Decisión | Elegido | Por qué |
|---|---|---|
| Fronteras de agregados | **Cuatro agregados pequeños** que se referencian por identificador | Cargar un cliente no arrastra sus sedes, áreas y encargados, y dos personas editando sedes distintas no compiten por la misma fila. Coincide con lo que el esquema ya modelaba. El coste: ninguna transacción abarca cliente y sede a la vez |
| Representación legal | **Dentro del agregado `Client`**, como conjunto de identificadores de persona | "Quién representa a este cliente" es una pregunta sobre el cliente, y la lista es pequeña y acotada |
| Identidad del encargado | **Llave primaria de la persona**, sin `@OneToOne` ni `@MapsId` hacia la entidad de personas | La identidad compartida la garantizan la PK y la clave foránea del esquema. La anotación habría sido la única relación JPA entre módulos del proyecto, cuando las otras cuatro entidades referencian por identificador. **Revisada el 2026-10-27**: la identidad sigue siendo la persona, pero ya no es la llave de una sola fila —ver la fila siguiente— |
| Un encargado con varias sedes y áreas | **Dos tablas puente**, `encargado_sede` y `encargado_area`, con llave compuesta (persona, destino) —`V41`, 2026-10-27— | El usuario confirmó que en sus clientes un encargado cubre varias, y eligió esta forma sobre los diagramas de `Documentation/DatabaseDesign/V41-encargados/` frente a una fila por asignación con identificador propio. El tipo pasa a ser la tabla, y los dos `CHECK` que lo ataban a una columna sobran. **Todas las asignaciones activas, del mismo cliente** —regla del servicio, porque el esquema no la puede comprobar entre dos tablas—; **se puede estar a cargo de una sede y de un área suya a la vez**; **sin fecha de inicio**. El traslado (`PATCH /managers/{id}`) se retiró: con varias asignaciones es relevar de una y asignar otra |
| Alta de encargado | **Dos caminos**: `register` crea la persona, `assign` parte de alguien que ya existe | El original siempre creaba una persona nueva, de modo que un ingeniero de la empresa no podía figurar además como encargado sin duplicarse |
| Orden dentro de `register` | **Validar el destino antes de crear la persona** | Al revés, un fallo en la validación dejaría una persona huérfana sin encargado que la justifique |
| Rutas REST | Lo que no existe sin otro **cuelga de su ruta** | Contactos y representantes van bajo `/clients/{id}`; una sede se abre bajo el cliente pero luego se direcciona sola, porque tiene identidad propia |
| Dirección de una sede | **Va entera o no va** | Sus tres partes forman un valor único; aceptar solo la calle dejaría una dirección incoherente |

## Módulo de equipos, decisiones de construcción (2026-09-02)

| Decisión | Elegido | Por qué |
|---|---|---|
| `verificable` de un tipo de equipo | **Derivado, no almacenado**: `isVerificable()` devuelve si consta la modalidad | Un tipo es verificable exactamente cuando se sabe cómo verificarlo. El original tenía un booleano y una columna de modalidad sin nada que los atara. Al derivarlo, el estado inconsistente deja de ser expresable. Ver [[migracion-equipment-hallazgos]] |
| La columna `b_verificable` de la tabla | **Se conserva, pero deja de ser fuente de verdad**: el mapper la deriva al guardar y la ignora al leer | La tabla se conserva para no divergir del sistema del que se migra. Un `CHECK` en `V5` ata las dos columnas desde el otro lado |
| Nombre de la tabla `equipo` | **Se conserva pese a que miente** | No guarda un equipo: es la asociación marca↔tipo. Renombrarla habría divergido del original sin ganar nada; se documenta en el esquema, en el agregado y en el controlador |
| Asociación marca↔tipo | **Inmutable, sin operación de cambio** | Cambiar cualquiera de sus dos referencias volvería mentira todos los modelos colgados de ella. El original ofrecía `updateEquipment` y `updateEquipmentPatch`. Si está mal se retira y se crea la correcta |
| Unicidad del par marca↔tipo | **Al esquema, no al servicio** | Comprobarla en el servicio solo abriría una ventana entre la consulta y la escritura. La regla que la base puede defender sin carreras, la defiende la base |
| Traslado de una unidad | **Evento propio**, separado del cambio de datos de compra | Los equipos se mueven dentro de una sede y eso cambia quién responde por ellos: es el hecho que más importa de una unidad |
| Alcance de la primera tanda | **Catálogo e inventario**; verificaciones técnicas y datos metrológicos, aparte | Cinco pasos ya grandes. La segunda tanda es lo único del backend que queda |
| Verbos de escritura, revisado | **Solo `PATCH`, también en rutas de sub-recurso** | Las tres rutas de sub-recurso llegaron como `PUT` y eran defendibles —reemplazan del todo y son idempotentes—, pero dos verbos con la misma semántica repartidos según quién escribiera cada controlador cuestan más que la precisión del matiz |
| Códigos de error de referencias externas | **Código propio por referencia**, no el genérico de datos inválidos | Un 404 con el código de "datos inválidos" no se distingue del 400 que usa el mismo código. `client` todavía no lo hace así: queda en [[deuda-tecnica-y-riesgos]] |

## Modelo de permisos (2026-09-08)

Detalle completo en [[modelo-de-permisos]]; aquí solo las decisiones y su coste.

| Decisión | Elegido | Por qué |
|---|---|---|
| Dónde se decide quién es administrador | **En un solo sitio**, `ApiAuthority.expand(...)`: quien trae `admin.full` recibe las 17 autoridades de recurso | La alternativa era que cada operación nombrara al administrador además de a su recurso, `hasAnyAuthority('admin.full','client.read')`. Eso deja el modelo repetido en las **83** operaciones, donde basta olvidar una para abrir un agujero que no rompe nada visible. Una prueba estructural impide que un controlador vuelva a nombrar al administrador |
| Cuántas capas aplican la regla | **Dos**: el converter del token y un bean `RoleHierarchy` | No es duplicación por descuido. El converter solo interviene cuando la autenticación nace de un JWT que pasa por esta cadena de filtros; cualquier otra llegaría a `@PreAuthorize` con las autoridades crudas y un administrador se vería rechazado. El coste —que las dos digan cosas distintas— se paga derivando ambas de la misma constante `RESOURCE_AUTHORITIES` y probándolas por separado, porque compartir la constante no garantiza que ambas la traduzcan bien |
| Qué hace `expand()` con un rol desconocido | **Lo conserva**: añade, nunca quita | Filtrar lo desconocido parece más limpio y es peor: un rol recién creado en el realm desaparecería en silencio dentro de un converter, sin log ni error, y se diagnosticaría mirando el sitio equivocado. La pertenencia se decide por igualdad exacta, no por prefijo, para que `admin.fullish` no conceda nada |
| Granularidad del vocabulario | **Por recurso, no por módulo**: `client`, `service-area` y `engineer` son tres vocabularios dentro del mismo módulo | El realm ya los distinguía y ninguna anotación los comprobaba. Permite que un ingeniero trabaje sobre áreas de servicio sin tocar la ficha del cliente. `client.delete` protege solo la baja del cliente entero: retirar un correo no es cerrar la cuenta |
| `equipment.assign` aparte de `equipment.write` | **Sí** | Asignar un equipo a un área o trasladarlo cambia **quién responde por él**, que es lo que un ingeniero de campo hace y un administrativo no. Corregir sus datos de compra se queda en `write` |
| Nombre del rol del encargado | **`engineer`, el del realm**, aunque el código diga `Manager` y la ERS «profesional responsable» | Tres nombres para lo mismo, y se conserva el del realm porque es el que la documentación recoge. El controlador lleva la correspondencia escrita para que nadie lo tome por un error. **No existe `engineer.write`**: al encargado se le asigna, no se le escribe, y una prueba lo fija para que quien la escriba no deje un endpoint sin nadie que pueda llamarlo |
| Autoridades de `work-order` en el catálogo | **Se incluyen**, sin módulo detrás | Ya estaban en el realm y asignadas al grupo `engineers`. Así el día que aparezcan sus endpoints el administrador no se queda fuera por olvido. Una prueba fija que hoy no protegen nada y fallará cuando lo hagan |
| Roles del realm que la expansión ya concede | **Se asignan igualmente al grupo `admins`** | La expansión de `admin.full` se los daría de todos modos, pero el realm debe poder leerse sin conocer el código: un `admins` sin `person` ni `location` afirmaría por escrito que un administrador no puede tocar personas ni ciudades |
| Filtrado por dueño | **Construido el 2026-10-04**, con el alcance como **argumento del caso de uso** | La alternativa era leer `SecurityContextHolder` en el adaptador de persistencia: filtraba igual, no cambiaba ninguna firma y dejaba el filtro **invisible desde fuera**, de modo que una consulta nueva lo habría olvidado sin que nada avisara. Con el alcance en la firma, el compilador obligó a trece llamantes a declarar el suyo. Esta fila decía «fuera de esta tanda» y que «exige decidir cómo se ata una cuenta de Keycloak a un cliente»: **esa decisión estaba tomada desde la migración de `person`** y no hizo falta migración ninguna. Ver [[filtrado-por-dueno]] |
| Cómo se sostiene el modelo | **Invariantes estructurales por reflexión**, no solo casos | Las 83 anotaciones se pusieron con un script por número de línea: un desfase de una línea deja un endpoint con la autoridad del vecino, y ninguna prueba de HTTP por casos lo ve. Los umbrales van como mínimos (`>= 83`, `>= 27`, `>= 56`) para servir de guarda de no vacuidad sin romperse al añadir un endpoint legítimo |

**Un javadoc que quedó falso y nadie lo notó.** Los dos controladores de `location` afirmaban por escrito que todas sus operaciones exigen `admin.full`. La afirmación era cierta cuando se escribió y dejó de serlo con este cambio. Se corrigió en el mismo commit; queda como recordatorio de que **un comentario que enuncia una regla de seguridad envejece igual que el código y nada lo comprueba**.

## Sincronizacion con el proveedor de identidad (2026-09-09)

Detalle completo en [[sincronizacion-con-proveedor-de-identidad]]; aquí las decisiones y su coste.

| Decisión | Elegido | Por qué |
|---|---|---|
| Qué hace la baja con la cuenta de Keycloak | **Deshabilitar, no borrar** | El motivo fuerte **no** es la simetría con el borrado lógico: es que el identificador de la persona **es** el id del usuario de Keycloak —`register` hace `UUID.fromString` sobre lo que devuelve `createUser`—. Borrar rompería esa correspondencia para siempre y recrear la cuenta daría otro UUID, sin tabla de equivalencias que lo repare |
| Orden de las dos escrituras | **Keycloak primero, base después** | No hay transacción que abarque a los dos, así que hay que elegir en qué dirección puede quedar la inconsistencia. Con este orden, un fallo al persistir deja a alguien **activo que no puede entrar**: molesto, visible y reparable repitiendo el `DELETE`. Con el orden contrario dejaría a alguien **de baja que sí puede entrar**, que es el defecto que se estaba corrigiendo. **Coste aceptado**: la transacción sigue abierta durante una llamada de red |
| Cómo se sostiene ese orden | **Con una prueba de orden** (`InOrder`), no con un javadoc | Mover una línea basta para invertirlo, y una prueba que solo comprobara "se llamó a Keycloak" pasaría igual |
| Un usuario que no existe en Keycloak | **No impide la baja** | Quien se dio de alta con `save` nunca tuvo cuenta; el objetivo —que nadie entre con esa identidad— ya está cumplido. Se registra en el log porque, si la persona sí debía tener cuenta, es la única señal de que los dos sistemas estaban desincronizados. **Cualquier otro fallo sí aborta** |
| Comprobar si ya estaba inactiva antes de llamar | **No se comprueba** | Repetir la baja es barato, es idempotente en Keycloak, y **repara** la desincronización si alguien reactivó la cuenta a mano desde la consola |
| Qué propaga `update` | **Solo nombre y apellido** | El usuario no viaja en la petición; la contraseña es otra operación con otras garantías; y el **correo no se puede sincronizar**: una persona tiene varios sin ninguno marcado como principal, así que no hay forma de saber cuál es el de la cuenta. Es un límite del modelo de datos, no una omisión — por eso esa deuda queda **parcialmente abierta** |
| Cómo se sostiene ese conjunto | **Prueba por reflexión sobre los componentes del `record`** | Si alguien añade usuario, correo o contraseña a `PersonIdentityProfile`, la prueba se rompe a propósito |
| `enableUser` | **No se añade** | No existe hoy ningún camino de reactivación que lo llamaría, y un puerto con operaciones que nadie invoca es código muerto |
| Mover al usuario de grupo al cambiar `tipoPersona` | **Hecho el 2026-10-04**, con `syncGroup` | Esta fila decía «fuera de esta tanda» y que pertenecía «a la línea del [[modelo-de-permisos]]: cambiar de rol tiene consecuencias que merecen su propio caso de uso». Lo que la desbloqueó fue el [[filtrado-por-dueno]]: el alcance de lectura se decide por el tipo, de modo que la fila podía contradecir al grupo y **el sistema creía las dos a la vez**. `PersonType` tiene cinco valores contra tres grupos, así que un encargado queda en ninguno —no accede— y un `SUPER_ADMIN` en el de administradores, que es lo más que un grupo da |

**Un límite que se escribe en vez de disimularse.** Verificado contra un Keycloak 26.6.1 real: un token emitido **antes** de la baja sigue abriendo el API hasta que caduca —300 s en este realm—, porque el resource server lo valida sin preguntarle al emisor. La brecha queda cerrada **para las autenticaciones nuevas, no para las ya emitidas**; cerrarla del todo exige introspección por petición.

**Y un cambio de conducta que nadie había señalado.** Añadir `case 404` a `translateClientFailure` modificó `deleteUser`, que ya existía: de sus **dos** caminos para un 404, el que pasa por la traducción devuelve ahora `KeycloakUserNotFoundException` en vez de `KeycloakConnectionException`. Es inocuo —su único llamante captura `RuntimeException` y solo cambia el log—, pero deja una regla: **un `switch` de traducción compartido tiene tantos llamantes como métodos lo usen, y añadirle un caso los modifica a todos**.

## Traslado de equipos dentro del mismo cliente (2026-09-09)

Detalle completo en [[regla-traslado-mismo-cliente]]. Aquí solo las decisiones y su coste. (Esta línea remitía a «por qué la regla figura como construida y no como verificada»: **verificada el 2026-09-10**, corregido el 2026-09-12.)

| Decisión | Elegido | Por qué |
|---|---|---|
| Quién resuelve de qué cliente es un área | **`client`, en una llamada**: `ServiceAreaServicePort.findOwningClient(UUID)` | La alternativa era que `equipment` caminara área → sede → cliente dos veces, atándose a la estructura interna de otro contexto. Lo que cruza la frontera sigue siendo un identificador |
| Llamada o evento | **Llamada síncrona** | El traslado necesita la respuesta antes de decidir y **un evento no contesta preguntas**. Con eventos habría que permitir el traslado y deshacerlo después |
| Puerto dedicado o ampliar el existente | **Ampliar `ServiceAreaServicePort`** | `equipment` ya dependía de ese puerto y del agregado `ServiceArea`: un segundo contrato al estilo de `PersonCommunicationPort` no estrechaba nada y solo añadía un bean. **Segunda razón, y es sobre el proceso**: inyectar una dependencia nueva cambia el constructor del servicio y rompe la compilación de `EquipmentChainServiceTest`, archivo que el `desarrollador` tiene prohibido tocar. **El reparto de dominios entre agentes empujó una decisión de diseño** |
| Dónde vive la regla | **En el servicio** | Un `CHECK` tendría que cruzar unidad, área y sede para comparar dos clientes que ninguna tabla guarda junta |
| Qué se comprueba en el alta | **Nada** | No hay cliente previo que violar: el área elegida define de qué cliente pasa a ser la unidad. Buscar simetría habría sido inventar una regla |
| Estado del rechazo | **409 con `ERR_EQUIPMENT_010`**, no 400 | Los datos son válidos; choca el estado. Precedente verificado en `PersonControllerAdvice`, que responde 409 a `KeycloakUserAlreadyExistsException` |
| Tipo de la excepción | **`RuntimeException` propia**, no `IllegalArgumentException` | El advice del módulo traduce esa familia entera a 400, así que heredar de ella habría dado 400 en silencio |

**Y una decisión de proceso, tomada por el usuario y no por el código**: esta tanda **no pasó por el `tester`**. Es la razón por la que la regla se registra como construida y sin verificar, con la batería en verde diciendo únicamente que nada se rompió — **496 ejecuciones y cero fallos, idénticas a `main`, porque no se añadió ninguna prueba**.

> **Corrección del 2026-09-12.** El párrafo de arriba fue cierto durante un día: el `tester` pasó por la rama el 2026-09-10 (`43de295`) y la regla quedó verificada con 13 pruebas, dejando la rama en **509** ejecuciones. Se conserva porque la decisión de proceso se tomó de verdad y **su coste quedó medido**: la regla estuvo un día en el repositorio sin que nada la ejerciera, y el wiki tuvo que publicarlo como pendiente. Lo que **no** cambió al repararla es igual de informativo: **no había ningún defecto detrás, la guarda funcionaba**.

## Módulo de órdenes de trabajo, esquema (2026-09-12)

Primera de cuatro tandas. Detalle completo en [[dominio-orden-trabajo]]; aquí solo las decisiones y su coste.

| Decisión | Elegido | Por qué |
|---|---|---|
| Cliente y sede en la orden, aunque sean deducibles por sus equipos | **Guardarlos** | Un equipo puede trasladarse a otra sede del mismo cliente ([[regla-traslado-mismo-cliente]]) y sin esas columnas una orden **ya ejecutada cambiaría de sede retroactivamente**. Coste aceptado: dos columnas que el servicio tiene que mantener coherentes con los equipos |
| Cómo se garantiza que la sede es de ese cliente | **Clave foránea compuesta**, con un `UNIQUE (k_id_sede, k_id_cliente)` sobre `sede` añadido en `V6` | Deja de ser convención y pasa a comprobarlo el motor. El `UNIQUE` no añade regla alguna sobre `sede` —la PK ya la hace única— solo expone el par como destino referenciable. **Es la única regla cruzada de este módulo que el esquema puede sostener sin desnormalizar más**, y **la propuso el `desarrollador`**: no estaba en el encargo |
| Dónde se añade ese `UNIQUE` | **En `V6`, no editando `V4`** | Una migración ya aplicada no se toca: Flyway la tiene sellada por *checksum* y editarla rompe cualquier base existente |
| El área de la tabla puente | **Congelada**: la que tenía el equipo al seleccionarlo | Un traslado posterior no debe reescribir dónde se prestó el servicio |
| Clave foránea compuesta del puente contra `equipo_cliente` | **No ponerla**, a propósito | Parece la restricción correcta, pero PostgreSQL la comprobaría también al **actualizar** la fila referenciada, y **una orden vieja bloquearía un traslado legítimo**. Verificado contra Postgres real y **fijado con una prueba que se pondrá roja si alguien la añade**. Nota propia: [[congelar-una-referencia-historica]] |
| Las áreas del paso intermedio del formulario (RF-04) | **No se persisten** | Quedan implícitas en los equipos elegidos. Dos listas que deben concordar se desincronizan, y no hay ninguna pregunta que la de áreas conteste y la de equipos no |
| Tipo de `f_fecha_mantenimiento` | **`date`**, no `timestamp` | El original la declaraba `timestamp` y la comentaba como la fecha de **creación** de la orden: dos cosas distintas. El formulario de la ERS pide un **día de servicio** |
| Ingeniero asignado | **Anulable** | Una orden se crea antes de asignarse. Es lo que justifica que `work-order.assign` sea una autoridad aparte de `work-order.write` en [[modelo-de-permisos]] |
| Idioma de las tres enumeraciones | **Español** | Convención del proyecto para el vocabulario propio del dominio (`NIT_juridico`, `patron_constante`). Evita además repetir el `BIANNUAL` del original, ambiguo en inglés entre «dos veces al año» y «cada dos años» |
| De dónde salen los valores | **Del `CHECK` del esquema heredado** (periodicidades y estados) y **del vocabulario de la ERS** (tipos de servicio) | No se inventaron. Ver abajo, porque el **cómo** vale más que el qué |
| Las siete reglas que el esquema no puede expresar | **Al servicio, en la tanda 3** | Cada una cruza tablas que no guardan juntos los datos a comparar, o depende del estado y no de la existencia. Están listadas en [[dominio-orden-trabajo]] y anotadas en [[deuda-tecnica-y-riesgos]] para que la migración en verde no se lea como un esquema que las defiende |

**Y una decisión de método, que es lo más reutilizable de la tanda.** Los valores de las tres enumeraciones se le **preguntaron al usuario tres veces** antes de que apareciera que dos de las tres estaban escritas en un `CHECK` del esquema heredado que nadie había abierto. El original no servía de plantilla para casi nada de este módulo —no tiene cliente, ni sede, ni tipo de servicio, ni vínculo con los equipos, y ninguna restricción lo referencia— y **precisamente por eso nadie fue a mirarlo**. La regla: antes de pedir una decisión de vocabulario del dominio, agotar el original; un esquema puede ser inútil como diseño y seguir siendo la única fuente escrita del diccionario.

## Módulo de órdenes de trabajo, dominio, aplicación y REST (2026-09-12 / 13)

Las tres tandas restantes. Detalle en [[dominio-orden-trabajo]].

| Decisión | Elegido | Por qué |
|---|---|---|
| Los equipos de la orden | **Parte del agregado**, no un agregado aparte | Un equipo seleccionado no tiene sentido fuera de su orden y su ciclo de vida es el de ella. Por eso viven dentro y no se referencian por identificador como el cliente o la sede |
| Identidad de `SelectedEquipment` | **El equipo solo, no el par equipo+área** | Añadir un equipo que ya está no hace nada **ni siquiera con otra área**: dentro de una orden, el mismo equipo dos veces con dos áreas no es dos cosas, es un intento de reescribir un área congelada. Corregirla exige retirarlo y volver a añadirlo, que es exactamente lo que significa |
| Dónde viven las transiciones de estado | **En `ExecutionState`** (`siguiente`, `avanzaA`, `esFinal`), no en el `CHECK` | Una restricción de columna mira la fila que se escribe, no la que había antes: puede fijar **qué valores existen** y no **cómo se pasa de uno a otro** |
| Qué exige `start()` | **Ingeniero asignado y al menos un equipo** | Sin lo primero no hay quien lo haga, sin lo segundo no hay sobre qué. Se comprueba al empezar y no al crear, porque el formulario de la ERS elige los equipos en un paso posterior |
| Modificar el alcance con la orden **en ejecución** | **Permitido** | En campo aparece un equipo no previsto, o uno de los elegidos resulta inaccesible. Lo que no se admite es cambiar una orden **ejecutada**: su registro dejaría de describir lo que se hizo |
| Cancelar una orden ya `EJECUTADA` | **Permitido** | Cancelar no es lo contrario de ejecutar: retirar del listado un registro histórico no reescribe lo que ocurrió |
| Cómo se garantiza que el área congelada es la real | **Quitando el campo del comando y de la petición REST** | `AddEquipmentToWorkOrderCommand` no tiene dónde poner el área: la averigua el servicio. **Una regla que no se puede expresar no puede violarse**, y eso gana a comprobarla. Es la decisión más importante del módulo |
| Persistencia del alcance | **Conciliar contra la fila existente**, no reconstruirla | El adaptador lee la entidad antes de guardar. El equipo retirado **queda inactivo, no se borra** —la llave compuesta impide reinsertarlo y el historial dejaría de ser cierto—; el que vuelve reactiva su fila con el área **nueva** |
| Estado que devuelve un choque de momento | **409**, separado del 400 de datos inválidos | Los datos son válidos y no falta ninguno: lo que choca es el momento. Compartir código impediría distinguir «lo has escrito mal» de «ahora no se puede». Es el primer módulo del proyecto con un estado que puede chocar |
| Filtros del listado | **Mutuamente excluyentes**, 400 si llegan dos | Combinarlos exigiría un puerto por combinación. La respuesta a «¿y si quiero dos?» es una consulta nueva y explícita |
| Operación de cambio general sobre la orden | **No existe** | Una orden no se edita: se le añaden o quitan equipos, se le asigna un ingeniero y avanza de estado. Un `PATCH` sobre la orden entera confundiría cuatro hechos distintos en uno |

**El coste que quedó sin pagar, y se pagó el mismo día.** De las siete reglas que la tanda 1 dejó al servicio, **seis se construyeron y una no**: el área del equipo no se comprobaba contra la sede de la orden. Apareció el 2026-09-13 **contrastando [[dominio-orden-trabajo]] contra el servicio**, no leyendo el servicio — la lista de siete se había escrito sin columna de estado, y una lista así es una lista que nadie contrasta. **Cerrada con `0cf56c5`**, y con una decisión que merece quedar:

| Decisión | Elegido | Por qué |
|---|---|---|
| Qué hacer cuando una guarda nueva **subsume** a una vieja | **Ordenarlas, no borrar la subsumida** | Un equipo de otro cliente está por fuerza en otra sede, así que la comprobación de sede taparía a la de cliente. Borrar la vieja pierde el mensaje más informativo; dejarla detrás la mata en silencio. Se deja el dueño **delante** y una prueba fija ese orden con `withMessageNotContaining`, de modo que **las dos siguen siendo alcanzables** |

## Módulo de reportes de servicio (2026-09-27)

Cuatro tandas en un día, del esquema al REST. Las decisiones que condicionan lo que venga detrás:

- **Un reporte por equipo de la orden, no uno por orden.** Es lo que dice RF-09 literalmente y lo que ocurre en campo. La consecuencia práctica: la llave del reporte es el par (orden, equipo), y la pantalla que falta es una por equipo, no una por visita.
- **La llave foránea es compuesta contra `orden_trabajo_equipo`.** Con dos foráneas sueltas cabría un reporte de un equipo que la orden nunca incluyó. Segunda vez que este proyecto usa la técnica —la primera fue `UQ_sede_identidad_con_cliente` en `V6`— y aquí salió gratis porque el par ya era la llave primaria del puente.
- **El reporte no copia nada de la orden**, y eso *es* RF-11: consultar por el identificador es autocompletar. El original sí copiaba el cliente, con el vínculo hacia la orden roto por tipos.
- **El resultado de verificar vive con el reporte, no con el equipo.** `V8` configuró *dónde* y *cuántas veces* se mide; `V9` guarda *lo que salió*. El criterio: se mide durante el servicio y se imprime en el reporte de ese servicio. Esto reparte la «segunda tanda de `equipment`» en dos mitades y deja solo una pendiente — el vencimiento de calibración.
- **`ReportDataProviderPort` del original no se usó.** Aquel patrón resuelve un agregador de consulta; esto es una entidad con ciclo de vida. Queda disponible para el PDF de RF-17, que sí agregará. Ver [[dominio-reportes]].
- **El vocabulario del resultado se inventó, y está marcado como tal.** La ERS no enumera valores para «resultado». Va como catálogo cerrado porque de él cuelgan la hoja de vida y las alertas; queda en [[deuda-tecnica-y-riesgos]] esperando la palabra del usuario.
- **Dos autoridades y no tres.** Cerrar no tiene la suya: quien llena el reporte es quien lo firma. Y entraron en `ApiAuthority` **el mismo día que sus rutas**, al contrario que las de `work-order`: las dos formas funcionan, pero adelantarlas exige una prueba centinela que avise, y no adelantarlas no exige nada.
- **Sin `findAll` y sin `reopen`.** Una lista de todos los reportes del sistema no responde a ninguna pregunta del dominio, y un reporte cerrado es lo que se entregó al cliente. Las dos ausencias tienen prueba, para que añadirlas sea una decisión y no un descuido.
- **El orden de escritura de una ORM no es el del código.** Corregir una lectura choca con el índice único parcial porque Hibernate vacía los `INSERT` antes que los `UPDATE`. Se impone el orden en el adaptador con un `saveAndFlush` intermedio, porque un índice **parcial** no se puede declarar diferido en PostgreSQL. Es el segundo caso de «la persistencia tiene reglas propias que el dominio no ve», tras el `@Transactional` de los adaptadores con colecciones perezosas.

Ver [[dominio-reporte-servicio]] para el detalle.

## El tema de Keycloak (2026-09-28, 2026-10-02 y 2026-10-04)

- **Dos mecanismos, no uno**: Keycloakify para el login —es una interfaz de verdad— y un **tema clásico** para la consola de administración, donde cambiar logo y colores son cuatro archivos y la vía de Keycloakify son **692**.
- **El proyecto del tema es React**, y la razón no es de gusto: *«only React supports custom Admin UIs»*. **La primera recomendación de esta sesión fue Angular y estaba mal argumentada** —se invocó el error del `auth/` React del original, que no aplica porque existe librería de Angular—; lo que decide es qué cubre cada opción. Queda escrito en [[tema-de-keycloak]] como patrón de error: el argumento por analogía con una herida vieja sonaba bien y no venía al caso.
- **Un nombre de tema para los dos**, porque Keycloak resuelve por (nombre, tipo).
- **El JAR se construye dentro de Docker**, no en la máquina de quien desarrolla: Keycloakify necesita Maven, y montar un JAR ya hecho como volumen falla creando un directorio y arrancando sin tema **en silencio**.

- **El login se estiliza sin la hoja por defecto de Keycloak**, con clases propias (2026-10-04), no sobrescribiéndola: ganarle en especificidad regla a regla obliga a repetirlo con cada versión. La plantilla es propia solo para poner el logo.
- **Ni el login ni la consola tienen modo oscuro** (2026-10-04), como la aplicación. La consola heredaba `darkMode=true` y la mezcla con una paleta solo clara la dejó ilegible.
- **El login va en español con un solo idioma** (2026-10-04), y eso se decide en el realm, no en el tema. El realm `master` se queda en inglés porque activar su idioma cambia también la consola.
## El contenedor del frontend y la corrección de un reporte (2026-10-04)

- **El frontend se sirve con nginx sin proxy y en el 5173** (2026-10-04): el puerto es el que ya conocían el realm y el CORS del backend, de modo que contenedorizar no tocó ninguno de los dos. Ver [[dockerfile-y-contenedores]].
- **Corregir un reporte reemplaza su línea en la hoja de vida, al cerrar el sustituto** (2026-10-04, decisión del usuario). La línea vieja se retira y apunta a la nueva; no se borra. Ver [[hoja-de-vida]].

## El módulo de personas en el frontend (2026-10-02)

- **Cuatro altas y no una pantalla con un selector de tipo.** El API tiene cuatro puertas y las dos reglas que las sostienen son del backend: en las tres con cuenta **el tipo lo dice la ruta**, y la cuarta **solo admite `MANAGER`** —`PersonService.save` lo impone para que nadie escriba una fila que dice ser administrador sin serlo—. Un selector sería el campo que invita a lo que el servidor rechaza.
- **La ficha se edita en sí misma, no en una pantalla aparte** —rompiendo con el precedente de cliente y sede— porque **el permiso depende de la fila**: una ruta aparte tendría que declarar una autoridad fija antes de saber a quién carga. Es la misma razón por la que el backend lo resuelve en un bean y no en la anotación.
- **El tipo de persona se ve y no se cambia**, y **el motivo caducó el 2026-10-04**. Decía: «cambiarlo no mueve al usuario de grupo en Keycloak, así que ofrecerlo sería ofrecer una acción cuya consecuencia el servidor no completa». El servidor **ya la completa**. La pantalla sigue sin ofrecerlo porque nadie la ha tocado, no porque el argumento valga: **queda como decisión de producto pendiente**, y con un filo nuevo —promover exige `super.person.write`, que ningún grupo del realm concede, de modo que un administrador vería un campo que no puede usar para la mitad de los valores—.
- **El menú oculta por autoridad**, y la autoridad la declara la **entrada de navegación**, de donde salen a la vez el menú y el guard de la ruta. Lo hizo necesario «Personas»: el primer destino que un grupo legítimo del realm no puede usar.

## Un tipo de equipo se verifica en varias magnitudes (2026-10-03)

Lo decidió el usuario sobre cuatro preguntas, y en las cuatro eligió la opción más expresiva. El
contexto y el modelo están en [[dominio-equipo-mantenimiento]]; aquí van las decisiones y su coste.

- **Magnitud y unidad salen de un catálogo cerrado**, no de texto libre. El motivo que pesó no es la
  coherencia: el índice de unicidad compara la unidad **como texto**, de modo que `°C` escrito con el
  signo de grado (U+00B0) y con el indicador ordinal masculino (U+00BA) eran dos unidades distintas para
  la base y **la misma a la vista**. Un catálogo lo hace imposible de teclear. Coste: dos tablas
  sembradas que nadie administra.
- **La modalidad y la cantidad de lecturas bajan a cada verificación.** (**La cantidad de lecturas salió del todo el 2026-12-14
  con `V74`**: en cada punto se toma una; ver la sección «Una lectura por punto», al final. La modalidad sigue en cada verificación.) La alternativa —una por
  aparato— era menos trabajo hoy y obligaba a remodelar el día que apareciera un equipo mixto; y esta
  era ya la segunda pasada sobre esta pieza.
- **`b_verificable` se va y no se sustituye.** Era exactamente `n_tipo_verificacion IS NOT NULL`,
  atado por un `CHECK`: redundante por construcción. «Se verifica» se cuenta.
- **Los contadores de la pantalla no se guardan.** Ni «cuántos tipos de verificación» ni «cuántos
  puntos»: son controles que despliegan campos, y lo que se envía es la lista. Un número que tiene que
  coincidir con el número de elementos se desincroniza el día que alguien añade uno por otro camino, y
  la cuenta siempre se puede derivar contando. **Es la misma decisión que `verificable`**, tomada dos
  veces el mismo día por dos caminos distintos.

### Magnitud y unidad **no** son agregados, al contrario que `Country`

Son datos de referencia inmutables: entran sembrados, nadie los edita y no hay operación que los cree.
`Country` tiene sus tres eventos y su servicio de escritura porque **el sistema original ya administraba
países**; aquí construir `create/rename/deactivate` sería maquinaria sin un solo llamante, y este
proyecto tiene escrito que no se reserva nada para lo que no existe — un patrón reservado es
indistinguible de uno roto.

Convertirlos en agregados el día que haya que administrarlos es un cambio acotado. Lo que no se puede
deshacer es haber construido eventos que nadie emite.

### La verificación guarda las piezas enteras, no sus identificadores

**Excepción razonada a la convención de referenciar por identificador**, y se corrigió a mitad de
camino: la primera versión guardaba `magnitudId` y `unidadId`. Esa convención guarda fronteras entre
**agregados**, y por la decisión de arriba estos no lo son. Con solo identificadores, ni el reporte ni
la pantalla pueden decir «Temperatura en °C» sin volver a consultar el catálogo — y **el servicio ya lo
consulta para validarlos**, así que embeberlas no cuesta una consulta más: la guarda que valida es la
que trae la pieza.

Consecuencia visible: `TypeVerificationResponse` **sí trae nombres**, rompiendo con el resto del módulo
—ninguna otra respuesta los trae, y está anotado como fricción—. La cabecera de una tabla de
verificación dice «Temperatura (°C)», y obligar a la pantalla a cruzar dos catálogos para pintar un
encabezado es exactamente el problema que esa fricción describe.

### El catálogo metrológico se sirve con `equipment.read`, sin autoridades nuevas

Sus dos listas solo sirven para declarar cómo se verifica un tipo de equipo, de modo que quien puede
leer el catálogo de equipos puede leer esto. Inventar `magnitude.read` obligaría a tocar el realm, los
tres grupos y la expansión del administrador **para separar algo que nadie va a separar**. Las
autoridades siguen en 22. Ver [[modelo-de-permisos]].

### La migración se niega a correr antes que adivinar

`V10` reestructura `punto_verificacion` y no hay forma automática de repartir puntos ya registrados
entre magnitudes que nadie declaró. Las tres opciones eran adivinar, borrar en silencio o **fallar con
un mensaje**. Falla, con los conteos dentro, y tumba el arranque — que es lo que este proyecto ya sabía
que hace un `CHECK` nuevo sobre filas viejas, usado aquí a propósito.

## Pendientes de decidir

- Organización del frontend por feature vs por tipo técnico: ver [[arquitectura-frontend]]. **Resuelto de hecho el 2026-09-13**: por módulo de negocio con los nombres del backend, ver [[arquitectura-frontend-malphasos]].
- **Las tres palabras de `t_resultado`** en un reporte de servicio: son una propuesta, no vocabulario de la ERS.
- **Si las respuestas de los módulos deben traer nombres además de identificadores.** Van ya cuatro módulos que devuelven solo identificadores —encargados, equipos, órdenes y reportes— y el frontend resuelve cada nombre con una consulta aparte. O se acepta como convención y se escribe, o se rompe una vez y se hace en todos. **Y el 2026-10-03 se rompió una vez**: `TypeVerificationResponse` trae el nombre de la magnitud y el símbolo de la unidad, por la razón de arriba. Es un precedente, no una resolución: sigue sin decidirse si los otros cuatro lo hacen.

## Notas relacionadas

[[modelo-de-permisos]] · [[tema-de-keycloak]] · [[sincronizacion-con-proveedor-de-identidad]] · [[regla-traslado-mismo-cliente]] · [[dominio-orden-trabajo]] · [[dominio-reporte-servicio]] · [[congelar-una-referencia-historica]] · [[stack-spring-boot-4-particularidades]] · [[migracion-equipment-hallazgos]] · [[migracion-client-hallazgos]] · [[migracion-location-hallazgos]] · [[traduccion-de-fallos-de-adaptadores]] · [[relacion-manager-persona]] · [[dominio-cliente]] · [[checklist-reutilizacion]] · [[alcance-malphasos]] · [[sintesis-malphasos]] · [[docker-compose]]

## La hoja de vida es un compilado, y solo su historial tiene tabla (2026-10-04)

- **La hoja de vida no es una entidad.** Aclaración del usuario: se arma con los datos del cliente, del tipo, la marca, el modelo, la serie y el fabricante, y existe desde que el equipo se registra, con su historial en cero. Es un modelo de lectura en `application/model`, sin tabla. Ver [[hoja-de-vida]].
- **Es de solo lectura**, y eso responde a RF-24: cada dato se corrige donde vive. Decisión del usuario.
- **Su historial sí tiene tabla**, porque **la intervención sobrevive al reporte retirado**: el mantenimiento ocurrió. Decisión del usuario, y la razón de que no sea una consulta sobre los reportes.
- **Las tres columnas del historial son una copia congelada**, sin foránea compuesta contra el reporte. Ver [[congelar-una-referencia-historica]].
- **El oyente vive en `report` y no donde la ERS lo reservó**, porque en `equipment` habría creado un ciclo. Entra por `InterventionRecordingPort`.
- **Síncrono y en la misma transacción**: cerrar e historiar son atómicos. `AFTER_COMMIT` dejaba un reporte cerrado con su historial vacío sin que nada lo notara.
- **`Intervention` es un `record`, no un agregado**: no cambia, describe algo que pasó.
- **Once consultas por documento antes que una unión de nueve tablas**, seis de ellas ajenas.
- **`V13` rellena el pasado** en lugar de corregir `V12`, que ya estaba aplicada en desarrollo.


## Los listados del rediseño cuentan sin cruzar el borde entre módulos (2026-10-11)

- **Los conteos de dos módulos se suman en el frontend.** Sedes y áreas son de `client`; equipos y
  último servicio, de `equipment`, que depende de `client` y no al revés. Cada uno publica su resumen
  —`GET /headquarters/summary`, `GET /client-equipments/summary`— y la pantalla los junta. Un endpoint
  único habría obligado a uno de los dos a leer tablas del otro. Ver [[arquitectura-frontend-malphasos]].
- **El listado de equipos sí se compila en el servidor**, con paginación y filtros, porque son cientos.
  Su consulta toca solo tablas de `equipment`, y cliente, sede y área los pone `ServiceAreaLocationPort`
  en una consulta por página. Ver [[dominio-equipo-mantenimiento]].
- **Los clientes se filtran en el navegador**, porque son decenas y se piden enteros de todas formas.
- **Pedido por identificadores, el listado de equipos no filtra por baja**: un equipo dado de baja
  después de entrar en una orden sigue siendo parte de ella.
- **Lo que una maqueta dibuja y no se guarda, no se inventa**: las fechas de cada paso de una orden, la
  «ciudad principal» de un cliente, el teléfono de los encargados y el nombre de la empresa escrito en el
  frontend se quedaron fuera, y cada pantalla dice lo que muestra en su lugar.

## La primera versión funcional: reportes por tipo de servicio (2026-10-14 a 2026-10-16)

Decisiones **del usuario** —en [[hoja-de-ruta-producto]], con la tabla completa— y, aparte, las que tomó
la sesión y quedan para discutir.

- **Ejecutar una orden exige todos sus reportes vivos cerrados.** La regla vive en `work-order` y el
  dato en `report`, que depende de `work-order`: la orden declara `WorkOrderReportsPort` y `report` lo
  implementa. Inversión de dependencias, no un ciclo. Ver [[dominio-orden-trabajo]].
- ~~**El correctivo cierra con falla y diagnóstico**~~ *(de la sesión)*; causa y repuestos son opcionales.
  El agregado tenía dos cierres y **el servicio elegía** según la orden, porque el reporte no sabe de qué
  tipo de servicio es. **Retirada el 2026-10-27 por el usuario**: un correctivo se cierra con lo de todo
  reporte, y la falla y el diagnóstico se piden sin exigirse.
- **La recepción, la verificación y la entrega de un reporte se guardan solas** *(del usuario, 2026-10-27)*: al
  confirmar cada cambio —evento `change`—, sin botón, y en cola si ya hay un guardado en vuelo. Con
  patrón o equipo constante, su casilla nace con el valor del punto.
- **Los equipos patrón son un agregado propio, no un `equipo_cliente`**: no se instalan en ningún
  cliente ni tienen hoja de vida.
- **La tolerancia es opcional** *(de la sesión)* y se expresa en la unidad de su verificación.
- **El reporte copia el patrón como estaba ese día, y cada lectura copia su tolerancia.** Por eso la
  regla de conformidad vive en `VerificationReading` y **se retiró de `TypeVerification`**, donde se
  había escrito una tanda antes. Ver [[congelar-una-referencia-historica]].
- **Con lecturas, cerrar exige un patrón vigente el día del cierre.** Elegir uno vencido se permite
  *(de la sesión)* —se juzga al cerrar—; la pantalla solo ofrece los vigentes.
- **La conformidad no decide el resultado** *(de la sesión)*: la pantalla advierte y no impide.
- **El avance de los reportes por orden lo compila `report`, sin parámetros**: los identificadores en la
  URL no caben con un listado largo, y el alcance se filtra preguntando a `work-order`.
- **Los filtros del listado de órdenes son del frontend**, sobre la lista entera; la combinación en el
  servidor sigue sin existir y hará falta con la paginación.

## El formato que la empresa ya entrega (2026-10-16)

Decisiones **del usuario** —en [[hoja-de-ruta-producto]], con la tabla completa— y las de la sesión,
marcadas.

- **El número del reporte es el prefijo de su identificador**, seis caracteres en mayúsculas, como un
  commit. **Quien abre el reporte busca uno libre** generando otro identificador, porque un número
  impreso y firmado no puede alargarse después como hace git; un índice único **no parcial** lo
  garantiza, para que un retirado no lo ceda.
- **Varios patrones por verificación, con la ficha copiada.** La copia vive en una tabla propia y no en
  el reporte, y **quitar retira y volver a poner reactiva**: así no compiten dos filas activas en el
  mismo vaciado, que es la trampa de Hibernate con un índice parcial —ver
  [[stack-spring-boot-4-particularidades]]—.
- **La ficha del patrón es un `record` aparte y toda opcional** *(de la sesión)*: los patrones ya
  registrados no la tienen. Rango y resolución son texto, porque un patrón cubre a veces dos magnitudes.
- **Ingreso: dos columnas fijas y una lista libre.** Las dos verificaciones las lleva todo reporte, así
  que son columnas; los accesorios varían, así que son filas. «No conforme» exige observación.
- **Quién recibe es texto, no una persona del sistema**: muchas veces no está registrada.
- **Ni el ingreso ni la entrega se exigen para cerrar** *(de la sesión)*, a la espera de que el usuario
  lo decida.
- **El formato lo elige el tipo de equipo y se ajusta solo** *(el ajuste, de la sesión)*: declarar la
  primera verificación de un tipo `MP0` lo pasa a `MP2`, y retirar la última lo devuelve a `MP0`. Elegir a
  mano uno que no sirve se rechaza.
- **El documento se compone, no se guarda.** Reporte, orden y hoja de vida en una pantalla; supervisor,
  próximo servicio y la casilla de verificación metrológica se **derivan**. **Se imprime desde el
  navegador**, como la hoja de vida, y **no congela** los datos del cliente: eso queda para el PDF del
  servidor que llegue con la firma.
- **La cadena de cuatro consultas hacia el tipo del equipo vive en una función**, `tipoDelEquipo`, en
  cuanto hubo dos pantallas que la necesitaban: la tabla de verificación y el documento.

## El diseño único del informe, y la empresa fuera del código (2026-10-16)

Revocan parte de la sección anterior el mismo día; las decisiones completas están en
[[hoja-de-ruta-producto]], «El diseño único del informe».

- **Se retiran los formatos `MP0`, `MP1` y `MP2`.** Eran del sistema antiguo. El informe es uno y sus
  secciones aparecen según los datos, que es lo que el formato hacía a mano: decir si había página de
  verificación. `ReportFormat` y la columna de `V32` salen en la tanda del informe.
- **El informe se congela al cerrar** sin esperar a la firma: un documento que se entrega no puede
  cambiar al reimprimirlo.
- **MalphasOS no lleva datos de ninguna empresa.** Es un producto aparte de Bolívar Bioingeniería y va a
  ser de código abierto: la configuración de la empresa vive en un archivo ignorado que lee el backend,
  y el frontend la pide al API. Lo de MalphasOS —logo, colores, diseño— sí se queda.

## La ventana de la sesión (2026-10-17)

El nombre al pie de la barra lateral abre una ventana con los datos de quien tiene la sesión, **su firma
digital** y cerrar sesión. Diseño aprobado por el usuario sobre una propuesta en tres pantallas.

- **La firma deja de ser una página.** «Mi firma» era un enlace en letra pequeña junto al nombre; ahora
  se ve y se cambia dentro de la ventana, con el lienzo en el mismo sitio. `/mi-firma` redirige al
  inicio para no romper un enlace guardado.
- **`GET /persons/me`**, nuevo en el backend: los datos de quien llama, sacados del token como la firma.
  Hacía falta porque `GET /persons/{id}` exige `person.read` y **un representante no la tiene**: no
  podía ver ni su propio correo. Pide `report.read`, la misma autoridad que la lectura de la firma y por
  la misma razón —todo `GET` necesita una de lectura y esa la tienen los tres grupos—; como solo se lee
  la propia fila, no abre nada ajeno. `SessionPerson` saca del token la persona para las dos rutas.
- **Tres sesiones caben en la misma ventana.** Quien cierra informes ve su firma; un representante ve
  sus datos y no la firma, que no necesita; el SuperUsuario **no tiene ficha** y lo dice, y la ventana
  **no pide su firma**, porque su 404 se leería como «todavía no tiene firma» cuando no puede tenerla.
- **Los datos son de solo lectura.** Editarlos sigue siendo cosa de «Personas», que es donde la
  escalera de permisos decide quién toca a quién.

## El correo de la cuenta (2026-10-17)

Cerrado antes del tag, a pregunta del usuario: el correo se podía cambiar en la aplicación y **no
llegaba a Keycloak**, y como el realm deja entrar con el correo, se seguía entrando con el viejo.

- **Uno de los correos de la ficha es el de la cuenta** (`V40`, `b_principal`). Solo lo tiene quien
  accede al sistema; a un encargado se le rechaza, porque no tiene cuenta.
- **Cambiarlo o corregirlo llega a Keycloak antes de guardarse**, en el mismo orden que el nombre: si
  Keycloak lo rechaza —otra cuenta ya lo usa, `ERR_KEYCLOAK_005`— no se guarda nada.
- **No se retira sin elegir otro antes** (`ERR_PERSON_004`), y la base lo sostiene con un `CHECK`.
- **Las fichas anteriores las concilia el arranque**, preguntándole a Keycloak cuál es el de cada
  cuenta: la tabla no guarda fecha de alta para adivinar el primero. **Si el de la cuenta no está en la
  ficha, se añade y se marca**, decidido por el usuario: es el que recibe los avisos y con el que se
  entra. Nunca tumba el arranque.
- **Uno por persona con una restricción de exclusión diferida**, no con un índice único parcial: ver
  [[esquema-bd-malphasos]].

## La ficha manda: la cuenta no se edita por fuera (2026-10-17)

Con el correo de la cuenta sincronizado desde la aplicación quedaba la otra dirección: **la consola de
cuenta de Keycloak** —`/realms/malphasos-realm/account`, que en producción responde aunque la
aplicación no la enlace— dejaba a cada usuario cambiarse el correo, el nombre y el apellido, que la
ficha nunca se enteraba de que habían cambiado.

- **El perfil de usuario del realm deja editar `username`, `email`, `firstName` y `lastName` solo al
  administrador.** Verlos sigue pudiendo el usuario. «Administrador» es el contexto de la Admin API, que
  es por donde escribe el backend, así que la aplicación sigue sincronizando —comprobado en vivo—.
- **Va en el realm versionado** como componente `UserProfileProvider`, y de ahí al de producción con el
  guion de siempre. Se comprobó **importándolo en un Keycloak desechable**, que es lo que haría una
  instalación nueva; en el de desarrollo, que no reimporta, se aplicó con `kcadm`.
- **En vivo**: un usuario que intenta cambiarse correo y nombre por la API de cuenta recibe
  `error-user-attribute-read-only` y Keycloak no cambia.
- **La contraseña sí la sigue cambiando cada quien**: es suya y la aplicación no la guarda.

## Contraseñas sin servidor de correo (2026-10-17)

Hasta este día una contraseña olvidada **solo se arreglaba entrando al servidor**: el realm no permite
«¿Olvidó su contraseña?» y no tiene servidor de correo. Decidido por el usuario: lo que no necesita
correo, ahora; la recuperación por correo, cuando lo haya.

- **«Cambiar contraseña» en la ventana de la sesión** lleva a la acción `UPDATE_PASSWORD` de Keycloak
  (`keycloak.login({ action })`) y vuelve. La aplicación nunca ve la contraseña, y la página es la del
  tema: se comprobó en vivo que `login-update-password` sale con la marca.
- **«Restablecer contraseña» en la ficha de la persona**: `PATCH /persons/{id}/password` pone una
  **temporal**, que Keycloak obliga a cambiar al entrar —comprobado en vivo: con la temporal no se
  entrega el código, se manda a `UPDATE_PASSWORD`—. Pide **la misma escalera que editar a la persona**,
  porque poner una contraseña es tomar su cuenta: un administrador no se la pone a un ingeniero. Se
  rechaza a un encargado, que no tiene cuenta, y a una persona retirada, cuya cuenta está deshabilitada
  a propósito.
- **La política la impone Keycloak** —`length(12) and notUsername and notEmail`— y el backend no la
  repite; el frontend sí la refleja, para no mandar lo que se va a rechazar. **Y eso destapó un
  desajuste del alta**: exigía 8 caracteres, de modo que una contraseña de 8 a 11 pasaba el formulario y
  la rechazaba Keycloak. Las dos pantallas leen ahora `LARGO_MINIMO_DE_CONTRASENA`.
- **El SuperUsuario no tiene ficha**: si olvida la suya, `kcadm` desde el servidor, con la receta de
  `DESPLIEGUE.md`.
- ~~**Queda abierto**: la contraseña inicial que pone quien da de alta a alguien es **definitiva**~~.
  **Cerrado el 2026-10-18**, decidido por el usuario: **toda contraseña que pone el backend es
  temporal** —la del alta y la del restablecimiento—, porque la eligió otra persona. Al entrar por
  primera vez, Keycloak obliga a cambiarla; el formulario del alta la llama «Contraseña temporal».

## La hoja de vida, en PDF del servidor (2026-10-18)

Revoca «la hoja de vida se imprime desde el navegador», del 2026-10-05: el usuario probó la impresión y
no se parecía a la pantalla, también después del arreglo de la víspera. **Lo que sale del diálogo de
imprimir depende del navegador**, y una página no lo controla. Decidido por el usuario: que salga
directamente a PDF, como el informe.

- **El servidor compone y convierte**, y la pantalla solo muestra el PDF: el diseño vive en un sitio,
  como desde el 2026-10-17 el del informe. Los detalles están en [[hoja-de-vida-formato-impreso]].
- **El pie numerado lo pone Gotenberg**: es el único sitio donde se sabe cuántas páginas tiene el
  documento. El informe todavía no lo usa; su «Página 2 de 2» sigue anotado como deuda.
- **Lo compartido sube a `shared`**: el cliente de Gotenberg, las fuentes y el QR. Cada módulo traduce el
  fallo del conversor a su propio código —`ERR_SERVICE_REPORT_010`, `ERR_EQUIPMENT_020`—.

## El supervisor del cliente, en lugar de encargados y representante (2026-11-01, `V53`)

Decidido por el usuario a partir de dos casos reales que el modelo no recogía: un **cliente grande**
—varias sedes, cada una con su jefe que recibe el equipo, y un ingeniero biomédico contratado por el
cliente que revisa y aprueba en todas— y un **consultorio**, donde el mismo doctor recibe, responde y
aprueba. «No me suenan los supervisores de área y de sede»: el papel que importa es de todo el cliente.

- **Una sola persona del cliente con cuenta: el supervisor** (`PersonType.SUPERVISOR`). Sustituye a
  `CEO_CLIENT` y a `MANAGER`. Ve lo de los clientes que supervisa —el filtrado por dueño lo acota igual
  que acotaba al representante— y, en la tanda siguiente, **aprueba sus órdenes**.
- **`representante_legal` se renombró a `supervisor_cliente`**, con `n_cargo`. Se comprobó antes que el
  representante no hacía nada más que dar cuenta y acotar lo que veía: no salía en ningún documento ni
  firmaba nada. Dos tablas casi iguales —representante y supervisor— habrían sido datos repetidos, y
  el usuario pidió explícitamente que no los hubiera.
- **El cargo es de la supervisión y no de la persona**: depende de los dos lados —se puede supervisar a
  dos clientes con cargos distintos—, así que va en la tabla puente y no en `persona`.
- **`encargado_sede` y `encargado_area` se borraron sin migrar sus filas**, decidido así. Con ellos
  salieron `/managers`, 25 clases del módulo `client`, las pantallas de encargados de la sede y las
  autoridades `engineer.read` y `engineer.assign`, que no protegían nada más.
- **Todo supervisor tiene cuenta** (decidido por el usuario): el alta sin cuenta se quitó, y con ella
  `Person.hasAccess()`, que deducía del tipo si había cuenta. Las fichas que eran `MANAGER` pasaron a
  `SUPERVISOR` **sin usuario en Keycloak**; ver [[deuda-tecnica-y-riesgos]].
- **Solo un `SUPERVISOR` se nombra supervisor**, regla del servicio: un ingeniero nombrado podría
  aprobar su propio trabajo. Hereda `ERR_CLIENT_011`; `004`, `009` y `010` no se reutilizan.
- **Lo impreso cambia de fuente**: el «Responsable» de la hoja de vida y el «Supervisor responsable»
  del informe eran los encargados del área o de la sede; ahora son los supervisores del cliente. El campo
  se sigue llamando `responsables` en el documento congelado, porque cambiarlo rompería los informes ya
  cerrados.
- **Lo que viene, ya decidido**: `V54` con `aprobacion_orden` —una activa por orden, la firma por su
  huella, quién tenía la sesión para distinguir «en sitio» de «desde su cuenta»— y `k_id_recibe` en el
  reporte, para que quien recibe pueda ser una persona registrada sin copiar su nombre. Se aprueba con la
  orden ejecutada, solo se aprueba (no se rechaza) y sustituir un reporte retira la aprobación. El
  diagrama está en el artefacto «Esquema del supervisor».

## Dar acceso a una ficha sin cuenta: la ficha cambia de identificador (2026-11-02, `V56`)

Las fichas que eran encargados quedaron con `V53` como supervisores **sin usuario en Keycloak**. El
usuario eligió darles cuenta, y no retirarlas: «Dar acceso» en su ficha.

- **El identificador de una persona es el de su usuario**, desde el principio —sin tabla de
  correspondencia— y lo lee `SessionPerson` del token. **La Admin API no deja elegirlo**: se probó contra
  el Keycloak de desarrollo, con un `id` en la representación, y lo ignora y genera otro. Así que la ficha
  **toma el identificador del usuario nuevo**.
- **`V56` pone en cascada las ocho foráneas hacia `persona`**, y solo la actualización: el cambio es una
  sentencia, `UPDATE persona SET k_identificador`, que arrastra correos, teléfonos, supervisiones, órdenes,
  recibos, firma y aprobaciones. Hibernate no admite cambiar un `@Id`, y por eso va en SQL. Una prueba
  pregunta al catálogo que **toda** foránea hacia `persona` esté en cascada, para que la que entre mañana
  también cuente. Los documentos congelados guardan nombres, no identificadores de persona: no hay que
  tocarlos.
- **Se descartó la importación parcial del realm**, que sí respeta el identificador: exige que el cliente
  administrativo del backend tenga `manage-realm`, mucho más poder del que esta operación necesita.
- **El orden es el del alta**: se marca el correo de la cuenta —el que la ficha marca, o el primero
  vigente—, se crea el usuario con una contraseña temporal y el grupo de su tipo, y se cambia el
  identificador. Si la base falla, se borra el usuario recién creado. Sin `@Transactional` en el servicio,
  como el alta, para que el fallo al confirmar no escape al bloque que deshace.
- **Lo pide el mismo bean que editar a esa persona** (`canWrite`): crearle la cuenta es tomarla. Si ya la
  tiene, 409 con `ERR_PERSON_005`; sin correo o retirada, 400.
- **La pantalla sustituye la entrada del historial** al ir a la ficha con el identificador nuevo: «atrás»
  no puede volver a una ficha que ya no existe con ese nombre. Nombrarla supervisora de un cliente sigue
  siendo un paso aparte, desde la ficha del cliente.

## Los nombres viajan con lo que los nombra (2026-11-02)

El supervisor del cliente no tiene `person.read`, a propósito: leería a todas las personas del sistema. Y
las fichas de la orden, del reporte y del cliente nombraban al ingeniero y a los supervisores cruzando
identificadores con la lista entera de personas, así que para él decían «No disponible» —o, antes de
dejar de pedirla, recibían 403—.

- **El nombre lo pone el API** al lado del identificador: `nombreIngeniero` en la orden y `nombre` en
  cada supervisor del cliente. Quien puede leer la orden o el cliente puede leer cómo se llaman quienes
  trabajan en ellos; no hace falta ninguna autoridad más.
- **Una consulta por respuesta**: `PersonCommunicationPort.namesOf` recibe todos los identificadores de un
  listado y devuelve un mapa. Un listado de órdenes o de clientes no pide un nombre por fila.
- **Lo resuelve el mapper REST** de cada módulo, que ya junta varias fuentes —la orden con sus reportes—,
  y no el agregado: el nombre no es un dato de la orden ni del cliente, y no se guarda en ellos.
- **Un nombre nulo** es una ficha que no existe; la pantalla dice «No disponible» y no lo inventa.

## La carga se reconoce por `ref` y `origen`, no por llaves naturales (2026-11-03)

El formato de carga de la 1.1.0 nombra cada registro por una `ref` que pone el conversor, y no por los
identificadores de MalphasOS ni por sus llaves naturales. Salió de convertir los informes reales:

- **Una orden y un reporte no tienen ninguna llave natural.** El número es el prefijo del identificador
  (`V28`), así que no hay nada por lo que reconocer, en una segunda carga, un reporte que ya entró.
- **La mitad de los equipos no tiene serie**, y modelo y serie es su única llave.
- **Las llaves naturales compuestas son incómodas de escribir**: un equipo tendría que nombrar su área por
  cliente, sede y área. Con refs, cada cosa se nombra con una cadena.

Por eso MalphasOS **recordará qué registro creó cada ref bajo su `origen`**: es lo que hace que cargar dos
veces no duplique. La llave natural se usa solo para reconocer lo que **no** vino de una carga anterior
—un cliente creado a mano—, y lo que ya existe **no se toca**: se reutiliza y se avisa la diferencia.

**Y el historial entra con el formato actual, no como adjunto**, decidido por el usuario: los reportes se
componen y se congelan como los de MalphasOS. El precio es que el conversor tiene que resolver lo que los
informes viejos no traen o traen mal —ver `contracts/carga/GUIA.md`—, y que el documento no lleva firmas:
dice que es importado, en lugar de dejar en blanco los recuadros.

**Y las cuatro decisiones del contenido, el mismo día**, del usuario: un certificado sin vencimiento toma
la calibración más un año, con aviso; dos patrones con la misma serie se rechazan —no se inventa una
serie que se imprimiría como la de la placa—; una ciudad que no casa se rechaza sugiriendo la más
parecida; y un equipo sin serie recibe una **provisional**, `P:` y los seis primeros caracteres de su
identificador, como los números de reportes y órdenes (`V28`). La serie provisional es la excepción a la
segunda regla, y por eso lleva la `P`: dice que no es de la placa. Solo la pone la carga.

> **Corregido el mismo día, 2026-11-03.** Lo de arriba sobre recordar cada `ref` bajo su `origen` **ya no
> vale**: el usuario no quiere ningún cambio en el esquema de la base de datos para la carga —«lo único que
> quiero es que se pase el historial a lo que ya tenemos»—, y esa memoria era una tabla. Se queda escrito
> porque explica qué se pierde. Lo que la sustituye:
>
> - **Las refs solo enlazan dentro de una carga**, y por eso los archivos que se nombran se suben juntos:
>   cada cliente con el catálogo. Lo que ya existe se reconoce por su llave natural y **se ignora**.
> - **Lo que no tiene llave natural no se puede reconocer**, así que lo que podría duplicarse se rechaza: el
>   historial de un cliente que ya tiene órdenes en esas fechas, y un equipo sin serie de un cliente que ya
>   existía. Como la carga es todo o nada, una fallida se repite sin riesgo.
> - **El número anterior va a las observaciones**, escrito por el conversor, porque no hay columna.
> - **Los reportes se cierran como cualquiera**, con la firma guardada del ingeniero: el catálogo se carga
>   primero, los ingenieros reciben cuenta y guardan su firma, y después entra el historial. La firma de
>   quien recibe ya se podía poner en un reporte cerrado. El documento no dice que es importado.
> - **La serie provisional deja de ser cosa de la carga**: es regla del backend para todo equipo que se
>   registre sin serie, también desde la pantalla. No toca el esquema: es texto en la columna de siempre.

## El voltaje de un modelo, con decimales (2026-11-07, `V57`)

**Decisión**: `modelo.i_voltaje integer` pasa a `d_voltaje numeric(8,2)`, como el amperaje, y el voltaje
viaja como decimal en el API, el documento del informe y el formato de carga.

**Por qué**: los termómetros a pila son de 1,5 V, y con un entero la hoja de vida decía 1 V. Lo destapó
la carga de los informes de la aplicación anterior, que traen «1,5v»: el conversor tomaba la parte
entera. Se preguntó al usuario entre dejar el voltaje vacío con «pila de 1,5 V» en las características,
redondear a 2 V o cambiar la columna, y eligió cambiarla. **Es la primera migración de la v1.1.0, y va
contra la regla de no tocar el esquema para la carga**: la regla protegía de inventar tablas para
importar, y esto corrige un tipo que estaba mal para cualquier equipo, cargado o no.

**Cómo**: la migración cambia el tipo, renombra la columna con su prefijo y rehace el `CHECK`; nada se
pierde, porque todo entero cabe en `numeric(8,2)`. Los documentos congelados de los reportes cerrados
guardan el voltaje como entero JSON y se siguen leyendo, con una prueba que lo fija. La escala se
normaliza a dos decimales, como la del amperaje, para que 110 y 110,00 no cuenten como un cambio.

## La foto de un equipo: en la base, por unidad, solo PNG y encuadrada en el navegador (2026-11-08, `V58`)

**Decisión**, del usuario: la foto de la hoja de vida es **de cada unidad** —no del modelo, como se
previó el 2026-10-05—, **una**, **solo PNG** y **guardada en la base**. Los bytes van al almacén común,
`imagen_documento`, como el logo y las firmas, y una tabla propia, `foto_equipo_cliente`, dice de qué
equipo es. Se pone desde la hoja de vida con `equipment.write`: se elige —en el teléfono, la cámara—, se
arrastra o se pega, se **encuadra** en un recuadro cuadrado con `ngx-image-cropper` y sale un PNG de
400 × 400.

**Por qué en la base**: es lo que ya hacían el logo y las firmas, entra en el respaldo diario sin tocar
nada y se escribe en la misma transacción. Un volumen habría pedido respaldarlo aparte, con rutas que
pueden quedar sin archivo, y un almacén de objetos es un servicio más. El usuario preguntó si PostgreSQL
guarda la foto o solo su dirección: **guarda los bytes**, en una columna `bytea`, dentro de su volumen.

**Por qué tabla aparte y no una columna en `equipo_cliente`**: el equipo se lee en listados, en la orden,
en la carga; con la huella al lado no cargaría los bytes, pero cada lectura del agregado tendría que
ignorarla. Así solo la lee la hoja de vida. Es el mismo trato que `firma_persona`.

**Por qué el navegador reduce y por qué 400 px**: con solo PNG, la resolución es lo único que deja la foto
pequeña —de 60 a 180 KB a 400 px, frente a más de 512 KB a 1.280—, y el recuadro mide 132. El servidor
no abre la imagen: mira su firma y su tamaño. Ver [[hoja-de-vida-formato-impreso]], «La foto, decidida»,
con la respuesta a la pregunta del usuario sobre la seguridad de JPEG.

**Por qué `ngx-image-cropper`**: componente independiente de Angular, MIT, sin más dependencia que
`tslib`, al día —9.1.7, agosto de 2026— y con lo pedido: recuadro fijo, mover la foto y acercarla.
Cropper.js 2 es más potente pero no es de Angular, y habría que envolverlo.

**El precio**: una foto cambiada deja la vieja en el almacén, que no borra —ver
[[deuda-tecnica-y-riesgos]]—; y una excepción a «los puertos no declaran `delete`»: quitar una foto borra
su fila, porque no es historia de nada. Lo dice `V58`.

## El cargador no toca los módulos: el trabajo pesado es del JSON (2026-11-07)

**Decisión**: la carga la hace un módulo nuevo, `dataload`, **sin modificar los demás**. Valida el archivo
contra el esquema publicado —con una librería de JSON Schema, la misma fuente de verdad que usa el
conversor—, resuelve las `ref`, busca lo que ya existe con los puertos de lectura de cada módulo,
construye cada agregado con su `rehydrate` —o su `create` donde encaja, como el equipo, que así recibe
su serie provisional— y lo guarda con el puerto de persistencia de su módulo, en una transacción. Los
documentos los compone lo que ya existía: `documentOf` para cada orden y `freezeClosedWithoutDocument()`
para los reportes, el mismo que congeló los cerrados antes de `V37`. Fuera de `dataload` solo cambian
`bootstrap` —la autoridad y el grupo de OpenAPI— y el realm.

**Por qué**: lo pidió el usuario, «que todo el trabajo pesado esté en la creación del JSON y el back no
se tenga que preocupar». Se le propuso antes un puerto de carga por módulo, con la regla histórica junto a
la regla normal que relaja, y eligió esto sabiendo el precio: **`rehydrate` no valida**, porque existe para
leer de la base, así que lo que no cubren el esquema, `dataload` o las restricciones de la base solo lo
garantiza el conversor; y si mañana cambia una regla de un módulo, `dataload` no se entera solo. No se
salta ninguna reacción: **ningún evento de dominio tiene consumidor** desde `V52`. (**Corregido el 2026-12-05**:
desde ese día el cierre de un reporte lo escucha `ReportPdfOnFinishListener`, que guarda su PDF. Los reportes
cargados no lo disparan, y no hace falta: su PDF se guarda la primera vez que alguien lo pide.)

**Los reportes cargados salen tardíos**: `freezeClosedWithoutDocument()` los marca, y la pantalla del
reporte dice que su informe se congeló después de cerrarse, con los datos del día de la carga. Es
cierto, y el aviso está fuera del PDF. Aceptado por el usuario: es lo que deja `report` sin tocar.

**Las otras tres, del mismo día**:

- **Solo el SuperUsuario**, con `super.data-load.write`: el prefijo `super.` es lo que `admin.full` no
  concede, y una carga crea catálogo, personas e historial de golpe.
- **Un ingeniero sin firma guardada rechaza la carga**: el documento de un reporte se congela al cargar,
  y uno congelado sin firma no la recibiría nunca.
- **El informe separa errores de avisos**: un error impide aplicar; un aviso —un equipo que recibirá serie
  provisional— se lee y no detiene nada.

**Y las que salieron al construir la validación**, el mismo día:

- **Un historial ya cargado se reconoce por el día, no por el rango**: se rechaza si su cliente ya tiene
  una orden activa **el mismo día** que una del archivo. Con el rango, el pasado de un cliente que ya
  trabaja con MalphasOS chocaría con sus órdenes nuevas; con el día, cargar dos veces el mismo historial
  choca en todas. Las canceladas no cuentan, y una orden de otro cliente ese día tampoco.
- **El ingeniero de una orden tiene que serlo**: el formato admite administradores en el catálogo, y una
  `ref` a una persona no distingue el tipo. Junto a «no está en MalphasOS» y «no tiene firma», es el
  tercer motivo de rechazo del ingeniero.
- **Un error por causa, no por aparición**: una `ref` sin destino se dice una vez con cuántas veces se
  usa, un ingeniero una vez con cuántas órdenes lo nombran, y las fechas ocupadas una vez con la primera.
  El historial subido sin el catálogo daba 1041 errores y da 98. Y con dos archivos del mismo contenido
  no se miran ni las `ref` ni las reglas de contenido: saldría cada una duplicada.
- **Manda el validador de MalphasOS, no el de cada lenguaje**: un correo `@x.invalid` pasaba el esquema
  en Python y la librería de Java lo rechaza por su `format`. La guía lo dice, y los datos provisionales
  usan `example.com`.

**Y las de aplicarla, el mismo día** (tanda 4):

- **El certificado del patrón es el del día del servicio**, decidido por el usuario: el catálogo guarda uno
  solo, el más reciente, y el informe de un reporte histórico lleva el vigente ese día —si ninguno lo
  estaba, el último calibrado antes; si fue antes de toda calibración, el primero—. Los certificados viejos
  solo quedan dentro de los informes, que es donde se imprimen. La otra opción era que todos imprimieran el
  último, y un informe de 2023 habría dicho que se midió con un certificado de 2025.
- **Lo nuevo del catálogo y del cliente entra por el `create` de su agregado**, que valida como la pantalla;
  solo el historial entra por `rehydrate`, porque un reporte no se cierra en el pasado. Lo que la validación
  no ve y un agregado o la base rechazan llega como un 422 con el sitio del archivo, y no escribe nada.
- **Dos restricciones fijan el orden dentro de la transacción**, y ninguna se relajó. Una orden ejecutada
  tiene que tener documento (`V49`) y el documento se compone con sus reportes: la orden entra en ejecución
  y se ejecuta al final. Y el informe lee la hoja de vida del equipo, cuyo historial exige documento en
  todo reporte cerrado (`V51`): los reportes entran como borradores y se cierran uno a uno. **Por eso no
  se usa `freezeClosedWithoutDocument()`**, que el plan nombraba: se usa el compositor de reportes que ese
  método usa, y sigue sin tocarse ningún módulo.
- **Un tipo que ya existe no cambia**: si la carga le declara una magnitud que no verifica, se rechaza. Es
  la misma regla que el cliente: lo que ya está se reconoce y no se toca.
- **La validación aprendió dos reglas al escribir**: la magnitud y la unidad de cada verificación están en
  el catálogo metrológico, y el supervisor de un cliente es un supervisor. Las dos se habrían descubierto
  al aplicar, sin un mensaje que dijera dónde.
- **Lo que la primera carga real enseñó, el 2026-11-08**: pasó la validación y se rechazó dos veces al
  aplicarla —un accesorio no conforme sin decir por qué y una orden preventiva en garantía—. Las dos son
  reglas de forma, y van **en el esquema publicado**, con `if`/`then`, junto a las del ingreso no conforme
  y el paso que no aplica: así las ve también el conversor antes de subir nada. Y el rechazo de la base
  respondía un 409 sin informe, porque el advice global ganaba por la causa; ver
  [[stack-spring-boot-4-particularidades]]. Es el precio anunciado arriba —`rehydrate` no valida—, y se
  paga como estaba previsto: lo que se escapa lo para la base, todo o nada, y la regla sube al esquema.

## Una sola carga para todo un sistema (2026-11-16)

**Decisión del usuario**, al cargar el catálogo de dieciséis clientes: «eso de primero el catálogo y luego
meter otra vez el catálogo y los clientes está muy mal». Con la regla de que una `ref` solo enlaza dentro
de una carga y la de que un ingeniero tenía que tener **guardada** su firma, cargar un sistema entero eran
dieciocho pasos: el catálogo solo, las firmas —a mano, por SQL en desarrollo—, y cada cliente con el
catálogo otra vez. Ahora es **una carga**: validar y aplicar.

- **Una carga lleva el catálogo y cualquier número de clientes con su historial.** Como mucho un
  catálogo, y cada cliente —por su documento— y cada historial —por su cliente— una vez; repetido
  cualquiera de los tres, no se miran las `ref` ni las reglas, que saldrían duplicadas.
- **Sueltos o en un ZIP**, que el servicio abre antes de validar —`LoadPackage`—: cada archivo se nombra
  por su ruta dentro del ZIP, que es como el informe y la pantalla los agrupan. Se ignora lo que no es
  `.json`, con un aviso, y los metadatos de un Mac en silencio. Con tope: 500 archivos y 200 MB
  descomprimidos, porque un ZIP pequeño puede abrirse en gigas. **Se abre en la aplicación y no en el
  adaptador REST** para que un ZIP roto sea un error del informe y no una excepción.
- **La firma del ingeniero puede venir en la carga**, en `personas[].firma`, un PNG en base64. La valida el
  mismo `PersonSignature` que guarda la de una cuenta —PNG y 256 KB—, y solo la lleva la gente de la casa.
  **La que ya está guardada manda**: la carga no la sustituye. Con esto la regla del ingeniero sin firma
  sigue entera —el reporte se congela al cargar—, y deja de exigir que el ingeniero ya esté en MalphasOS.
- **Tres reglas que la base imponía y la validación no veía**, encontradas con la carga real: dos equipos
  con el mismo modelo y la misma serie (`UQ_equipo_cliente_serie_por_modelo` es de toda la base, no por
  cliente), uno de la carga con los de un equipo que **ya es de otro cliente** —la carga lo tomaba por
  ese, y el historial habría quedado en el cliente equivocado, sin error—, y dos reportes del mismo equipo
  en una orden (`UQ_reporte_servicio_activo`). Las tres se rechazan al validar; la segunda era un defecto
  que existía desde el 2026-11-07, y lo habría producido cargar uno tras otro dos clientes que compartían un
  termómetro.
- **Aplicar sigue siendo una petición**, y se midió antes de decidirlo: la carga real —16 clientes, 1253
  equipos, 3827 reportes— **tardaba 686 s**, y el costo crecía con el cuadrado: con todo en una
  transacción, cada consulta intermedia vaciaba el contexto de persistencia revisando todas las entidades
  acumuladas. `HistoryWriter` lo vacía y lo suelta cada 25 registros y `LoadWriterAdapter` tras cada
  historial, y tarda **53 s** (67 s con tramos de 100). Se puede soltar porque entre un registro y otro la
  carga solo guarda agregados e identificadores, no entidades. Por debajo del minuto no hacía falta un
  trabajo en segundo plano con su avance, que era la alternativa.

## Lo que el reporte dice, en un solo documento JSON (2026-11-19, `V59`)

**Decidido por el usuario** al revisar el esquema completo sobre un artifact que dibuja cada cambio en el
diagrama, antes de escribir una línea: el reporte se lee y se escribe entero, y lo reconstruían cuatro
tablas hijas y quince columnas que nadie consulta campo a campo. Desde `V59` va en
`reporte_servicio.t_contenido`. Ver [[esquema-bd-malphasos]], «`report` — 1 tabla», y
[[dominio-reporte-servicio]].

**El criterio para lo que se queda como columna**: lo que la base **usa** —una foránea, un índice, un
`CHECK` o una consulta en SQL—. Por eso `t_resultado` no entró en el documento aunque es un texto del
reporte: el listado de equipos filtra por él. Y por eso la firma de quien recibe y su fecha, y el documento
congelado con su marca de tardío, siguen siendo columnas: dos `CHECK` los atan.

**Tres decisiones dentro de la decisión**, las tres del usuario:

1. **Solo lo vigente.** Una lectura corregida o un accesorio quitado no se guardan: es la primera excepción
   consciente a «aquí nada se borra». Lo retirado lo era dentro de un borrador, el informe nunca lo imprimió,
   y un reporte cerrado no se edita: se sustituye, y el sustituido se queda entero.
2. **La conformidad no se guarda.** Con la lectura y la tolerancia congelada se recalcula siempre igual;
   guardarla sería el mismo dato dos veces.
3. **`t_contenido` y `t_documento` son dos columnas**, no una: lo que el reporte dice se edita mientras es
   borrador y la copia del catálogo nace al cerrar y no cambia. Separadas, «un borrador no tiene documento»
   la sigue cuidando un `CHECK`.

**Lo que cuesta**: la base deja de garantizar la última foránea compuesta del esquema —la lectura en un
punto de su verificación—, que las piezas nombren algo que existe y que no se repitan. Lo cuida el agregado,
que ya lo hacía. Y cambiar la forma del documento ya no pide migración pero sí que el código lea las
versiones viejas: el mapper se niega a interpretar una versión que no conoce.

## Los patrones van a la verificación en el catálogo y al tipo en la orden (2026-11-19, `V60`)

**El problema, del usuario**: el ingeniero escogía entre todos los patrones en cada verificación de cada
reporte. **Lo que se decidió**, en tres pasos y con dos cambios de rumbo:

1. Primero se propuso unir el patrón a la **magnitud**. Se descartó: dos tipos que miden masa no usan las
   mismas pesas, y un patrón de apoyo —el termohigrómetro con que se corrige la pesada de una pipeta— no mide
   la magnitud que se verifica.
2. El catálogo une el patrón a cada **verificación de un tipo** (`patron_verificacion`), y la orden elige los
   que lleva **por tipo de equipo** (`patron_orden_trabajo`). Si para un tipo el catálogo permite un solo
   patrón vigente, el servicio lo pondrá solo; si permite varios, cada reporte de ese tipo recibe todos los
   de la orden y el ingeniero quita los que no usó.
3. Se preguntó si el tipo sobraba en la orden, porque cada reporte lo deduce de su equipo. **El usuario lo
   dejó**: sin él, la orden no puede repartir dos patrones del mismo uso entre dos tipos.

**Lo que el esquema no expresa** vive en el servicio, y está por construir: que el patrón de un reporte esté
permitido para su verificación y tenga el certificado vigente el día del servicio; que el de una orden esté
permitido para alguna verificación activa del tipo, esté activo y que el tipo tenga equipos en la orden; y que
una orden ejecutada no los cambie. Una foránea no puede decir «alguna verificación de este tipo».

**Ninguna de las dos tablas lleva borrado lógico**, como `foto_equipo_cliente`: quitar un patrón de una
verificación o de una orden abierta no es historia de nada. La historia está en el documento de cada reporte
cerrado y en el de la orden ejecutada.

### El catálogo, construido el mismo día (tanda 1)

**Un agregado propio por verificación**, `VerificationStandards`, y no una colección más de
`TypeVerification`: por lo mismo que los protocolos de un tipo, cambia por motivos distintos —se compra un
patrón, se retira otro— y no necesita al tipo para validarse. Es un conjunto: sin orden y sin repetidos.

**Declarar las verificaciones de un tipo las rehace con identificador nuevo**, aunque solo cambie una
tolerancia —`declareVerifications` retira todas las vigentes y crea las pedidas—, y los patrones cuelgan de
ese identificador. Sin hacer nada, cada edición del tipo los habría perdido en silencio. **La nueva de cada
magnitud hereda los patrones de la que retira**, en `EquipmentTypeService`: un tipo no declara dos veces la
misma magnitud, así que es la misma cosa medida. La pantalla va en página propia por la misma razón.

**Un patrón retirado no se añade, pero el que ya estaba puede quedarse.** Exigir quitarlo antes haría que la
pantalla no pudiera guardar ningún otro cambio de esa verificación; elegirlo en un reporte ya lo impide estar
retirado. La pantalla lo enseña marcado, para quitarlo.

**La carga de datos anota los pares** de cada reporte histórico, sumados a los que había: es el relleno de
`V60` aplicado a lo que entre después.

De lo que «el esquema no expresa», arriba, queda construido que el patrón exista y esté vigente al ponerlo en
una verificación vigente de ese tipo. Lo del reporte y lo de la orden sigue por hacer —tandas 2 a 4—.

### El reporte, también ese día (tanda 2)

**Poner un patrón en una verificación de un reporte exige que el catálogo lo admita en ella.** Es la cuarta
comprobación de `useReferenceStandard`, tras la verificación vigente del tipo, que el patrón exista y que no
esté retirado, y va por el puerto de entrada de `equipment`, `VerificationStandardsServicePort`: el reporte no
lee tablas ajenas. **El rechazo es de la verificación, no del tipo**: un patrón declarado para la presión de
un monitor no se pone en su frecuencia.

**Una verificación sin ningún patrón declarado no admite ninguno.** La otra lectura —«sin declarar, todo
vale»— dejaría la regla apagada justo en los tipos nuevos, y el catálogo se rellenó del historial con `V60`,
así que solo queda vacío lo que nunca se midió. La pantalla lo dice en esa verificación y manda al catálogo.

**Solo vale al poner.** Lo que un borrador ya tenía se queda, y cerrar no lo vuelve a juzgar: el patrón era
válido cuando se eligió, y el informe congela lo que se usó. Quitar uno no consulta nada, como antes.

**La pantalla filtra con la misma lista** —`GET /equipment-types/{id}/reference-standards`, la de la tanda
1— y sigue ofreciendo solo los vigentes: uno vencido el servidor lo deja poner y no deja cerrar.

### La orden, también ese día (tanda 3)

**Un agregado por orden y tipo**, `WorkOrderStandards`, en `work-order`, con su identidad en una sola `Clave`
—orden y tipo—: `AggregateIdentityContractTest` exige un solo campo incluido, y se respetó el contrato en vez
de ensancharlo. Es un conjunto sin borrado lógico, como el del catálogo, y se guarda con SQL.

**Las reglas que el esquema no expresa, construidas**: el tipo tiene que tener equipos en la orden; cada
patrón existe, está activo —o ya lo llevaba— y el catálogo lo admite en **alguna** verificación vigente del
tipo; y una orden ejecutada o retirada no los cambia. `GET /work-orders/{id}/reference-standards` da uno por
tipo de la orden, vacío si no lleva ninguno, y `PATCH /work-orders/{id}/equipment-types/{idTipo}/reference-standards`
fija la lista, con `work-order.write`, como añadir equipos.

**El automático es por tipo y al entrar el tipo.** Si entre todos los patrones que el catálogo admite para el
tipo hay **uno solo vigente** —activo y con el certificado al día en Bogotá—, la orden lo pone sola **cuando
entra el primer equipo de ese tipo**, antes de abrir su borrador. Se leyó «un solo patrón vigente» por tipo,
como dice la decisión y como contó el ensayo de `V60`; un monitor con un patrón distinto en cada una de sus
tres verificaciones tiene tres y no se rellena solo. Y solo al entrar: si alguien vació la lista a propósito,
añadir otro equipo del mismo tipo no se la vuelve a poner. **Con el último equipo de un tipo salen sus
patrones**, porque los de una orden son de los tipos que tiene.

> **Corregido el 2026-12-11.** Lo de arriba —«entre todos los patrones que el catálogo admite para el tipo»,
> «en alguna verificación vigente del tipo»— **es falso de una orden de calibración cuyo tipo tiene la plantilla
> declarada**. Desde el lote 2 (2026-12-10) el catálogo admite ahí también los de los parámetros, y desde el
> 2026-12-11 el único que la orden pone sola se busca **solo entre los que llegan a algún parámetro**: activos,
> con el certificado vigente hoy en Bogotá y con su incertidumbre en la unidad del parámetro. Un patrón de
> verificación vigente al lado ya no impide poner el que de verdad llega, y uno sin `U` ya no se pone sin llegar
> a ningún reporte. En un mantenimiento y en un tipo sin plantilla la regla sigue como se describe aquí. Ver
> «Los patrones de una orden de calibración dicen a qué parámetro llegan». (Decía lo de arriba, sin excepción,
> hasta el 2026-12-11.)

**Cambiar los patrones de la orden llega a los borradores de ese tipo**, en las verificaciones que el
catálogo les permite —el simulador a la presión del monitor y no a su frecuencia, si así está declarado—, y
marcados `desdeOrden`, que desde hoy vive en el dominio del reporte y en su respuesta del API. Solo se lleva
**la diferencia**: los añadidos se ponen, los quitados salen **de donde llegaron por la orden**. Lo puesto a
mano no se toca nunca, aunque sea el mismo patrón, y los reportes cerrados tampoco. Un borrador nuevo —al
añadir el equipo o al sustituir un cerrado— nace con lo que la orden lleva hoy para su tipo.

**El reparto vive en `report`**, en `WorkOrderStandardsDistributor`, y la orden lo pide por
`WorkOrderReportsPort`, la misma inversión que abrir un borrador. Para saber el tipo de los equipos de una
orden sin caminar la cadena uno por uno entró `ClientEquipmentServicePort.equipmentTypesOf`, una sola
consulta con dos uniones.

**Lo que no se hizo**: la vigencia no se vuelve a mirar en la orden —un patrón que vence después de elegido
sigue en ella, y lo que no deja es cerrar el reporte—, y las pantallas son la tanda 4.

### Las pantallas de la orden, también ese día (tanda 4)

**Una página propia, `ordenes/:id/patrones`**, con `work-order.write`, y un bloque por tipo de la orden: cada
uno pregunta al catálogo qué admite su tipo y **se guarda con su propio botón**, porque el servidor fija los
de un tipo por petición y cada guardado llega en el acto a los reportes abiertos de ese tipo. Se eligen
**varios** —las pesas de 5, 10 y 20 kg de una báscula a la vez—; se ofrecen los admitidos vigentes, y los ya
elegidos aunque estén retirados, vencidos o fuera del catálogo del tipo, marcados para poder quitarlos. Con la
orden ejecutada se ven sin poder cambiarse.

**La ficha de la orden enseña «Patrones de la visita»**, por tipo y con nombres, y el enlace para elegirlos
mientras no se ejecute. **Solo con `equipment.read`**: los nombres salen del catálogo de equipos, y sin esa
autoridad se pintarían identificadores. Por la misma razón vive en un componente aparte, con su prueba, y la
de la ficha solo comprueba que aparece con la autoridad y no sin ella.

## El catálogo, rehecho para cientos de filas (2026-11-19 y 20)

**Lo que lo pidió**: la carga de datos llenó el catálogo y sus pantallas, pensadas para unas pocas filas, dejaron
de servir. Las decisiones son del usuario, una por una, sobre la rama `feat/frontend-improvements`.

**Un buscador en cada lista** —equipos del catálogo, tipos y modelos—, el mismo que tenían los protocolos: sin
tildes ni mayúsculas, y **cada palabra puede caer en cualquier dato de la fila**, de modo que «tensiometro
omron» encuentra los tensiómetros de Omron aunque el modelo no lo diga. Las tres se ordenan alfabéticamente, y
**los tipos se ordenan en los dos sentidos** desde la cabecera, como el listado de órdenes.

**Los formularios de alta se abren con un botón**, «Nuevo equipo» y «Nuevo modelo», encima de la lista: con
cientos de filas el formulario quedaba al final de la página. Y la lista de modelos dejó de tener un alto fijo.

**Un modelo se crea eligiendo tipo y después marca**, no una combinación de una lista con todas: las marcas
que ya fabrican ese tipo arriba, el resto debajo. **Si la combinación no existe se crea al guardar**, como en
el alta de un equipo —decidido por el usuario frente a ofrecer solo las asociadas—. El equipo del catálogo
sigue siendo el eslabón que el modelo necesita; lo que cambió es que ya no hay que pasar por él a mano.

**El alta de un tipo trae sus marcas y modelos**, en una sección plegada con una fila por modelo; la marca y
el fabricante se eligen o se crean escribiendo su nombre. Al guardar se crean en serie después del tipo y
sus protocolos, **sin duplicar**: una marca nueva repetida en dos filas se crea una vez, y una escrita con el
nombre de una que existe es esa. El fabricante nuevo se crea sin país, que se completa en su pantalla. **El
bloque no se crea hasta que se abre la sección**: pide marcas y fabricantes, y la mayoría de las altas no lo
usan. No hay transacción entre tantas llamadas, así que si un modelo falla se dice cuántos quedaron, igual que
con los protocolos.

**Y el alta de un tipo va en dos columnas**, sobre una maqueta que el usuario aprobó: a la izquierda los datos
generales —los cuatro obligatorios y el protocolo preventivo, que el usuario quiso ahí aunque es opcional—
con los botones al pie, y a la derecha lo opcional en tres secciones plegadas con su resumen en la cabecera.
**Plegar no pierde nada**: la verificación y la ficha se montan siempre y solo se ocultan, y un error en una
sección plegada la abre al guardar.

**La pestaña del navegador lleva la marca de MalphasOS** desde el 2026-11-19 —antes, el escudo de Angular que
dejó la plantilla—, y el título y el idioma del documento dejaron de ser los de la plantilla.

## La campanita: avisos que se deducen, sin tabla (2026-11-21)

**Lo que lo pidió**: el usuario quería enterarse de lo que pide atención sin ir a buscarlo. Eligió la segunda
de tres propuestas, sobre un prototipo interactivo: una campana al pie de la barra lateral —y en la barra de
arriba en un teléfono— con un número de avisos sin leer y un cuadro que se abre encima, también en el
teléfono, donde no cubre la pantalla entera.

**Dos clases de aviso, decididas por el usuario**: los **patrones** vencidos o que vencen en **30 días** —15 o
menos se marcan urgentes—, que ve quien tiene `equipment.write`, y las **órdenes ejecutadas por aprobar**, que
ve quien tiene `work-order.approve`. Con las dos, el cuadro ofrece filtrarlas.

**No hay tabla de avisos.** Cada uno se deduce de un dato que ya existe —el vencimiento del certificado, la
lista de pendientes de aprobar—, así que **desaparece solo cuando se resuelve lo que lo causa**. Lo único que
se guarda es qué ha leído cada quien, **en su navegador** (`localStorage`, por usuario), decidido por el
usuario frente a guardarlo en el servidor. La clave de un aviso de patrón lleva su nivel y su fecha: uno leído
cuando estaba «por vencer» vuelve a salir al vencer.

**Lo que no es**: no hay tarea programada ni estado de alerta en el backend. El aviso se calcula al mirar, en
el frontend; RF-41 sigue sin cumplirse entero. Ver [[hoja-de-ruta-producto]].

**Lo que la primera prueba real destapó**: la campana salió con **1158** avisos, todos órdenes del historial
cargado de otro sistema, ejecutadas antes de que existiera la aprobación (`V54`) y que nadie va a aprobar. **Se
cuentan solo las ejecutadas desde el 2026-11-02**, el día que entró la aprobación —opción elegida por el usuario
frente a aprobarlas en bloque o marcarlas en la base—. El 2026-11-22 la misma regla pasó al filtro «Por aprobar»
del listado de órdenes, que contaba **1153**, y **vive en un solo sitio**, `workOrder/aprobacion.ts`. Las del
historial tampoco se dicen «Aprobada» en la columna de estado: no lo están.

> **Corregido el 2026-11-22, unas horas después.** La fecha fija en el frontend solo valía para la base de
> desarrollo. En el servidor en línea, lo que la empresa ejecutara en el sistema viejo después del 2026-11-02
> entraría con la carga y saldría «por aprobar», y el servidor seguía mandando las 1158 en cada consulta.
> **El corte es ahora configuración del servidor**, `APP_APPROVAL_SINCE` —`app.approval.since`, en
> `ApprovalStart`—: el día en que la aprobación empezó a usarse en esa instalación. Las pendientes lo dejan
> fuera, `GET /work-orders/approval-start` lo publica, y la pantalla solo lo usa para no llamar «Aprobada» a
> una orden del historial. **Sin columna nueva**: la carga no cambia el esquema, decidido por el usuario el
> 2026-11-03; marcar lo cargado se descartó por eso. En desarrollo vale 2026-11-02; en un servidor nuevo, una
> fecha posterior a la última orden de la carga —ver `DESPLIEGUE.md`—. Sin fecha, no hay corte, y una mal
> escrita tumba el arranque.

## Una ventana estrecha no es un teléfono (2026-11-21 y 22)

**Lo que lo pidió**: con la barra lateral abierta en una ventana de unos 800 px, la pantalla sigue siendo de
escritorio —las reglas `max-md:` no se aplican—, y el reporte, los listados y el catálogo se salían de la
pantalla por la derecha.

**El reporte responde al ancho de su caja, no al de la ventana**: `@container` y variantes `@max-2xl:` de
Tailwind 4, de modo que la recepción y la tabla de verificación pasan a tarjetas cuando su caja baja de 672 px,
haya o no barra lateral. Y de paso, pedido por el usuario: **recuadros que se ponen en tinta en vez de radios
con su circulito** —el estado al recibir, el resultado y el alcance de la firma—. Siguen siendo radios de
verdad, ocultos con `sr-only`, así que el teclado y los lectores de pantalla no notan el cambio.

**Los listados se desplazan de lado dentro de su caja, con su barra**: órdenes, equipos, clientes, personas y
las siete tablas del catálogo, cada una como región enfocable con nombre para llegar con el teclado. Las filas
de filtros —los estados de las órdenes, las pestañas del catálogo, los filtros de personas— van en **una sola
fila** que también se desplaza, en vez de partirse en renglones desiguales.

**Se probó y se retiró una alternativa**: sin barra, con la rueda moviendo de lado solo sobre la cabecera de la
tabla y una sombra en el borde que aún esconde algo. Funcionaba, con sus pruebas, y **el usuario prefirió la
barra** al verla. No se commiteó.

## Reactivar a una persona retirada (2026-11-22)

Hasta este día una baja no tenía vuelta: el API solo retiraba, y la ficha de una persona retirada no ofrecía
nada. **`PATCH /persons/{id}/reactivation`** activa la ficha y, si tiene cuenta, la habilita en Keycloak con la
contraseña que tenía; sin cuenta, reactiva solo la ficha. La protege la misma escalera que la baja —ver
[[modelo-de-permisos]]—.

**El orden es el contrario al de la baja, por la misma razón**: que un fallo a mitad deje el sistema cerrado.
La baja deshabilita la cuenta antes de guardar; la reactivación **guarda antes de habilitar**, de modo que si
Keycloak falla la transacción se deshace y la persona sigue retirada y sin acceso. Al revés, un fallo al guardar
dejaría una cuenta abierta para alguien retirado. Hay una prueba del orden, y se vio fallar invirtiéndolo.

## Los patrones de la orden, solo para los tipos que se verifican (2026-11-22)

La pantalla de patrones de la orden ofrecía elegir para **todos** los tipos de sus equipos, incluidos los que no
tienen ninguna verificación metrológica —un agitador vórtex, un analizador—. Ahora salen solo los tipos con
alguna verificación en el catálogo, ahí y en el resumen de la ficha de la orden, pedido por el usuario. **Uno sin
verificación que ya tenga patrones elegidos sigue saliendo**, para poder quitárselos, y uno que el catálogo no
trae no se da por no verificable. Es un filtro de pantalla: el servidor sigue aceptando lo que aceptaba.

## Los PDF, retocados (2026-11-21)

Tres ajustes pedidos por el usuario sobre los documentos del servidor: el logo a **48 px** en la hoja de vida y
en el informe; **las firmas del informe al pie de su última página**, no a continuación del contenido; y **líneas
de historial en blanco** en la hoja de vida hasta las firmas, para anotar a mano lo que se haga fuera del
sistema.

## El resumen de la orden en .xlsx, provisional y aparte (2026-11-22, v1.2.1)

El usuario pidió que el ZIP de los informes de una orden lleve también el resumen como hoja de cálculo,
**provisionalmente**: un cliente lo necesita, y en el futuro lo hará una aplicación externa. Decidido con él:
**.xlsx** —formato abierto, ISO/IEC 29500— y las columnas del PDF con la marca y el modelo separados y el
cierre como fecha.

**Se construyó para poder quitarlo**: un módulo propio, `orderworkbook`, enganchado por una interfaz del módulo
de reportes, `WorkOrderArchiveExtension`, que el servicio usa solo si alguien la implementa. La librería es
**fastexcel**, que solo escribe y pesa poco, frente a Apache POI. Cómo se retira, paso a paso, en
[[piezas-provisionales]], que entró ese día como registro de todo lo que es así.

## El historial de un equipo, también con lo que hicieron otras empresas (2026-11-23, `V61`)

**Lo que lo pidió**: la historia de un equipo no son solo los reportes de esta empresa; también tiene
mantenimientos y calibraciones de otras. Planeado con el usuario sobre el artifact del esquema.

**Una tabla, `intervencion_externa`** —nombre elegido por el usuario—, y no volver a la `intervencion` que
`V52` quitó: aquella copiaba los reportes, y esta guarda lo que **ningún reporte dice**. **Pocos campos, para
que sea rápido de meter**: cuándo, qué tipo —los tres de un reporte más `OTRO`—, qué se hizo y qué empresa;
opcionales el resultado y el número del certificado. **Sin adjunto**, decidido por el usuario. No se edita:
una mal anotada se retira y se anota otra.

**Se mezcla con los reportes por fecha**, en la hoja de vida y en el listado de equipos: la calibración
externa de ayer va encima del mantenimiento de la semana pasada, y es el último servicio. **El estado del
equipo, solo si se anotó el resultado**: una externa sin él no deja al equipo sin estado, cuenta la anterior
que lo diga. En el listado, una externa cuenta desde el comienzo de su día, así que un reporte cerrado ese
mismo día manda.

**Quién la anota**: ingenieros, administradores **y el supervisor del cliente**, que a veces es quien
contrata la calibración. Con una autoridad propia, `equipment-history.write`, para no darle
`equipment.write`; el alcance lo limita a sus equipos. Ver [[modelo-de-permisos]].

**Y de paso, el número del reporte en cada línea del historial**, pedido por el usuario: «N.º 5C9C83 · Ana
Pérez · empresa». La externa sale como «Externo · Metrología S.A.S. · CAL-2026-118».

**Una Keycloak ya instalada no relee el realm**: el rol nuevo se crea a mano —en desarrollo se hizo con
`kcadm` el mismo día—, y el CHANGELOG lo dice para el servidor.


## La primera auditoría con SonarQube, y la cobertura con JaCoCo (2026-11-25)

**Lo que la pidió**: el usuario quiso auditar el backend con SonarQube. Se levantó la edición Community en
Docker, solo en `127.0.0.1`, y se analizó con el plugin de Maven; **el token de análisis vivió solo en el
disco de quien trabaja**, nunca en el repositorio, decidido por el usuario. El contenedor y sus volúmenes se
retiraron al terminar.

**Lo que encontró y se arregló**: seis records que llevan `byte[]` —el logo de la empresa, la firma, el
archivo de una carga, el PDF de la hoja de vida— comparaban el arreglo **por referencia** (regla S6218): dos
con los mismos bytes en arreglos distintos no eran iguales, y su `toString` pintaba la dirección del arreglo.
Ahora comparan por contenido, y `toString` dice cuántos bytes son **sin volcarlos** —una firma en un log no
sirve a nadie—. Los fija `ByteArrayRecordsContractTest`, una prueba parametrizada sobre los seis, y se mutó:
sin el `equals` de `DataLoadFile` falla. Y `SecurityIntegrationTest` tenía dos `@BeforeEach`, cuyo orden
JUnit no garantiza; quedó uno.

**Lo que se dejó, a propósito**: cinco «vulnerabilidades» que son falsos positivos —tres de SQL dinámico en
`EquipmentOverviewPersistenceAdapter`, donde lo concatenado son constantes y todo valor del usuario va como
parámetro con nombre, y dos de CSRF desactivado, que es lo correcto en un API sin sesión con JWT— y seis code
smells menores. La puerta de calidad pasa: cero bugs, duplicación del 0,3 %.

**JaCoCo mide y no exige** (`jacoco-maven-plugin` 0.8.13, `prepare-agent` y `report` en `verify`): deja
`target/site/jacoco/jacoco.xml`, que SonarQube lee solo. Medido ese día: **90 %** de cobertura, 92 % de líneas
y 84,1 % de ramas. Sin umbral que tumbe la construcción, porque un porcentaje no dice si una regla se ejerce
—eso lo dice mutar, ver el `CONVENCIONES.md` de la raíz—.

**Y una prueba de carga externa con JMeter**, solo de lecturas y contra la PC de desarrollo: escalonada a 10,
25 y 50 hilos y de estrés hasta 200, **cero errores en 64 196 peticiones**, sin punto de quiebre. El cuello de
botella es el PDF de la hoja de vida, que pasa por Gotenberg; de lo que responde JSON, el listado de órdenes
es lo más lento, entre 43 y 68 ms. **Nada de esto vive en el repositorio**: el plan, los guiones y las
evidencias están en `raw/auditoria/`, ignorado por git, porque fue un taller de la universidad y no parte
del producto. Lo que sí queda como pendiente real: repetir la carga en el servidor de producción.

## El registro INVIMA deja de ser único (2026-11-28, `V62`)

**Lo que la pidió**: al poner los registros INVIMA de los modelos de la migración. `V5` hizo único
`modelo.n_invima` con la idea de que un registro identifica a un modelo, y **no es así**: el INVIMA concede
el registro sanitario a un **producto**, y ese registro lista los modelos o referencias que cubre. Las tres
piezas de mano NSK Pana-Max de la migración comparten uno, y con la restricción la carga rechazaba la
segunda. Decidido por el usuario.

**Qué cambia**: `V62` quita `UQ_modelo_invima` y comenta la columna; `ModelEntity` deja de declararla
`unique`. Sigue opcional y de 50 caracteres, y **sin índice**: nadie busca por ella para decidir nada.
Ninguna otra pieza dependía de la unicidad —ni el servicio, ni la carga, ni el frontend, ni los contratos—.
La prueba de esquema que la exigía exige ahora lo contrario, y **se mutó**: sin `V62` falla justo esa.

**De dónde salen los registros**: el dato abierto del INVIMA en datos.gov.co (`y4qt-w6tk`) se descarga
entero, pero **no trae el modelo** —solo registro, producto, marca, titular, riesgo y estado—, y la consulta
oficial que sí lo trae, igual que la de documentos, está detrás de un reCAPTCHA que no se salta. Así que el
cruce por marca y tipo propone candidatos, el usuario los confirma en una página de revisión, y los dudosos
se consultan en la página oficial con el usuario marcando el captcha. Nada de esto vive en el repositorio:
el conversor, los candidatos y las decisiones están en `raw/` y en el artefacto de revisión.

## El PDF en un teléfono, dibujado con pdf.js (2026-11-28)

**El problema, visto por el usuario desde su teléfono**: la hoja de vida y el informe mostraban el PDF en
un `<iframe>` con una dirección `blob:`. Chrome en Android no pinta un PDF dentro de la página: enseña el
nombre del archivo y un botón «Abrir» que no abre nada, porque esa dirección solo existe en la página.
Safari en el iPhone enseña la primera hoja. Solo funcionaba «Exportar PDF».

**La decisión**: un visor compartido, `shared/visor-pdf/`. En un ordenador sigue el visor del navegador,
con su barra para acercar e imprimir; en un teléfono cada hoja se dibuja en un lienzo con **pdf.js**
(`pdfjs-dist`), la librería del visor de Firefox, que se descarga solo ahí y la primera vez. Se decide por
`navigator.pdfViewerEnabled` y por un puntero táctil sin ratón, en un `InjectionToken` que las pruebas
sustituyen; si el navegador no declara nada se confía en él, que es lo que se hacía.

**Lo que las pruebas no podían ver**: el trabajador de pdf.js es un `.mjs`, que el `mime.types` de nginx
1.27 no conoce. Lo servía como `application/octet-stream` y Firefox lo rechazaba. Apareció probándolo en el
navegador con una imagen que forzaba el modo teléfono; `nginx.conf` lo declara en `/pdfjs/`.

## Una orden, un supervisor del cliente (2026-12-03, `V63`)

**Lo que la pidió**: el usuario vio en la ficha de la orden, en la del reporte y en el informe a **todos** los
supervisores del cliente. Una orden la revisa y la aprueba una persona; escoger quién recibe al final ya
existía (`V55`) y no se tocó.

**Lo decidido por el usuario**: la orden guarda su supervisor y **solo él la aprueba**. Y los informes de la
migración llevan el que dice su Excel, el «SUPERVISOR RESPONSABLE».

**Lo decidido al construirlo**, con su porqué:

- **Foránea a `persona`, no a `supervisor_cliente`**: la orden no guarda el cliente desde `V47`, y apuntar al
  par obligaría a copiarlo. Que supervise al cliente de la sede lo comprueba el servicio.
- **En cascada al actualizar**: lo exigió la batería, no el diseño. `V56` puso en cascada toda foránea hacia
  `persona` para «Dar acceso», y una prueba pregunta al catálogo por las que no lo están: la nueva salió la
  primera vez sin la cláusula y la prueba lo cazó. Es la prueba que se escribió para esto.
- **Con varios supervisores el servidor no escoge**: tomar uno sería decidir algo que nadie decidió. Con uno
  se pone solo.
- **Hasta cuándo se cambia**: mientras no esté ejecutada —sus informes lo imprimen al cerrarse—, y una
  ejecutada sin supervisor lo recibe una vez, para que las órdenes de antes de `V63` de clientes con varios
  se puedan aprobar.
- **El relleno de `V63`** no adivina: la aprobada toma a quien la aprobó y la de un cliente con un solo
  supervisor, ese; las demás quedan vacías. Lo congelado no se reescribe.
- **La carga** admite `supervisor` en la orden, opcional y validado contra los supervisores del cliente. En
  el paquete de la migración lo llevan **2711 de 2809** órdenes: las 98 restantes no traen supervisor del
  cliente —87 sin nadie en esa casilla y 11 con un ingeniero de la casa, que el conversor ya quitaba de los
  supervisores—. Veintidós órdenes tienen informes con más de un supervisor: va el que más firma, y el
  conversor lo avisa. Nada de esto vive en el repositorio: el conversor está en `raw/`.

**Lo que no cambió**: la hoja de vida del equipo sigue nombrando a todos los supervisores del cliente, porque
es del equipo y no de una orden.

## El código interno de un equipo es su identificador corto (2026-12-03, `V64`)

Decidido por el usuario, sobre una propuesta en el artifact del esquema. Hasta aquí el código interno era un
texto libre que el cliente le ponía a su máquina (`V16`), y la placa de inventario otro (`n_no_inventario`,
«N.º de inventario» en pantalla y «Placa» en los documentos).

- **El código interno es el comienzo del identificador**, en mayúsculas —`2F2DE2`—, como el número de reportes
  y órdenes, y **no se guarda**: `ClientEquipment.getCodigoInterno()` lo calcula. Lo garantiza el índice único
  `UQ_equipo_cliente_codigo`, no parcial; al registrar, el servicio y la carga eligen otro identificador si el
  prefijo está tomado, con el mismo reintento que la orden (`codeTaken` en el puerto).
- **Lo que había pasó a la placa**, también decidido por el usuario, porque el cliente reconoce sus máquinas
  por ese código: sin placa la ocupa, igual se queda uno, distinto se une —«`AF 07515 · LAB1`»—. En desarrollo,
  2031 equipos: 1341, 12 y 678. Antes de migrar, respaldo de la base y CSV de los códigos en `raw/`.
- **Los informes cerrados imprimen el código corto**, decidido por el usuario, aunque su documento congelado
  traiga el del cliente: un equipo se llama igual en todos sus informes. Lo congelado no se reescribe.
- **El API** deja de aceptar `codigoInterno` en el alta y la edición, y lo sigue dando en las respuestas,
  calculado; el formulario de alta pierde el campo. **La carga** lo rechaza en un equipo (el esquema no admite
  propiedades de más), y el conversor lo une a la placa con la misma regla.
- **El código interno de los patrones no cambia**: es el que la empresa pone a sus patrones, único desde `V35`.

## El tipo de equipo deja de llevar valor de mantenimiento (2026-12-03, `V65`)

Pedido por el usuario: «quita de todas partes el valor mantenimiento». `tipo_equipo.m_valor_unitario_mantenimiento`
venía de `V5`, copiado del original como precio de referencia de un mantenimiento. Nada lo usaba más que para
guardarlo —la hoja de vida no lo imprimía, por ser un precio interno— y en desarrollo los 247 tipos lo tenían en
0. Sale de la base, del agregado y de su evento, del API —alta, edición y respuesta—, de los dos formularios del
tipo, cuya ficha pasa a contar dos datos, y del formato de carga, que lo rechaza si llega.

**Dos consecuencias para la documentación**: RF-22 lo pide entre las características técnicas de la hoja de vida,
y RF-45, la cotización prevista, lo habría usado como precio de partida. Las dos quedan anotadas como desviación
en el wiki de `Documentation/`.

## Retoques de las pantallas de la orden (2026-12-03)

Pedidos por el usuario, sin tocar el backend:

- **Añadir equipos**: la barra de «Añadir» y «Volver a la orden» queda **fija al pie de la ventana**, con el
  fondo de la página para que no se lea lo de debajo; un **buscador de áreas** arriba filtra por nombre sin
  tildes ni mayúsculas, y **solo esconde**: lo marcado en un área oculta sigue contando; y el botón vacío dice
  «Marque los equipos».
- **Ficha de la orden**: una **lupa** a la derecha de la explicación de los reportes despliega un buscador
  por área o por tipo, marca, serie y hoja de vida. Desplegado recibe el foco y cerrarlo lo vacía; el avance
  sigue contando la orden entera.
- **Patrones de la orden**: elegir uno **oscurece la fila entera**, como al añadir equipos, con la casilla
  fuera de la vista para el teclado.

**Una trampa de Tailwind que apareció con la lupa**: una clase fija como `bg-white` gana a una condicional
`[class.bg-ink]`, porque las dos tocan la misma propiedad y decide el orden de la hoja de estilos, no el del
atributo. La lupa abierta salía blanca sobre blanco. Cuando dos estados cambian la misma propiedad, van los
dos en un `[class]` con una condición, nunca uno fijo y otro condicional.

## La ficha de la orden según su estado, y los pasos sin casilla (2026-12-03)

Pedidos por el usuario, solo en el frontend:

- **«Continuar» en rojo**: en una orden empezada, el reporte abierto de cada equipo lleva el relleno del botón
  principal; lo cerrado y lo que espera a que la orden empiece siguen en blanco.
- **Junto a la lupa, una explicación por estado**: en ejecución, que cada reporte se continúa y se cierra;
  ejecutada, que están cerrados y uno se corrige sustituyéndolo; anulada, que los abiertos ya no se llenan.
- **Una orden anulada bloquea sus reportes abiertos**: el botón dice «Anulado», sin color y desactivado, y
  desaparecen «Marcar como ejecutada», el aviso de lo que faltaba para hacerlo y «Cambiar de ingeniero». Lo
  cerrado se sigue viendo. **Ejecutar no miraba si la orden estaba activa**, al contrario que iniciar: el
  backend sí, y la pantalla ofrecía algo que el servidor iba a rechazar.
- **El listado vacío a todo lo ancho**: el tope de 70ch de los párrafos cortaba el recuadro que sustituye a la
  tabla.
- **Los pasos del protocolo, sin casilla**: la fila entera se pulsa para darlo por hecho y se pone oscura, y
  bloquea «No aplica»; con «No aplica», tras la nota, solo ese botón se oscurece y la fila se bloquea. Volver a
  pulsar lo elegido deja el paso pendiente.

## El informe técnico, y cada página con su cabecera (2026-12-03)

Pedido por el usuario sobre el PDF del informe:

- **Se llama «Informe técnico N.º …»**, con el número en el título; el rótulo de encima se queda con la orden.
  Decía «Informe de mantenimiento», el título fijo que decidió el diseño único del 2026-10-16 —ver
  [[hoja-de-ruta-producto]]—. Bajo el título, **el tipo de equipo en negrita** y un punto también entre marca y
  modelo; para la negrita, `ReportSheet` lleva el tipo aparte del resto de la línea.
- **Cuando la hoja 1 no cabe en una carta**, la continuación salía sin cabecera, sin marcas de agua y con el pie
  diciendo «Página 1 de 1». Ahora:
  - **la banda grande se repite** arriba de cada página de la hoja 1, con 16 px de aire debajo. Va como
    **encabezado de una tabla** que envuelve la hoja: Chromium repite el `thead` en cada página por la que
    pasa la tabla, y es lo único que repite un bloque entero con su QR —las cajas del margen de `@page` solo
    llevan una línea de texto—. Se probó antes una cabecera angosta en el margen, y el usuario prefirió esta;
  - **el pie va en las cajas del margen de la página**, `@bottom-left` y `@bottom-right`, con
    `counter(page)` y `counter(pages)`: solo Chromium sabe cuántas páginas salen;
  - **el escudo y «BORRADOR» van fijos y centrados**: lo `position: fixed` se repite en cada página impresa.
    Sin la hoja blanca encima —`z-index: -1` y hojas transparentes— quedan debajo de todo, como antes;
  - **lo que se encontró y se hizo, la aclaración y las firmas van en un bloque que no se parte**: si las firmas
    no caben, pasan con todo eso, y no solas. Con la plantilla anterior, de 14 a 23 pasos de protocolo las firmas
    caían solas en la página siguiente. Hubo que quitar `overflow: hidden` de la hoja, que recortaba el bloque
    al pasarlo entero;
  - la hoja de la verificación lleva el logo, más pequeño, y **el QR crece a 100 px**.
- **Dos arreglos en `ClosingAtBottom`**, que baja las firmas al pie y comparte la hoja de vida. **Ignora el texto
  girado**: con «BORRADOR» centrado, sus letras caían por debajo de donde el CSS deja las firmas y se tomaban por
  la última línea, de modo que el cierre se quedaba 30 puntos arriba. Y **descarta una bajada que añada
  páginas**: rozar el pie empujaba el relleno de debajo a una hoja en blanco —pasaba con 24 pasos, ya antes de
  esto—. La marca del cierre es ahora «Profesional de servicio», porque «Página 1 de» está en todas las páginas,
  y su línea objetivo, **752,25** puntos, se midió contra Gotenberg.
- **Una trampa de los márgenes de página**: `@page :first` es la primera página del documento, no la de cada
  hoja, y `@page nombre:first` tampoco la distingue en Chromium. Por eso la banda repetida va en el flujo y no en
  el margen.


## La hoja de vida como el informe, y retoques del alta de equipos (2026-12-03)

Pedidos por el usuario:

- **La hoja de vida sigue al informe técnico**: el QR del mismo tamaño, 100 px con el margen dentro del dibujo;
  la cabecera con el cliente y el área en el rótulo, «Hoja de vida N.º HV-…» de título y el equipo debajo con su
  tipo en negrita; la segunda hoja con «Hoja de vida» y el número a la derecha, como la verificación del informe.
  **Y cada página de continuación del historial repite esa cabecera y lleva el escudo**, con las mismas dos
  técnicas que el informe: un `thead` que Chromium repite y un escudo `position: fixed` centrado.
- **El historial dice cada servicio en una frase**: tipo de servicio, «y verificación metrológica» si hubo
  lecturas y «bajo protocolo» si se hizo algún paso; detrás, lo escrito y los repuestos, y en el PDF dos renglones
  como mucho. Sustituye a la regla del 2026-10-10, que enumeraba los pasos hechos y llenaba la columna. Los
  reportes migrados repiten la idea —su texto escrito es «Mantenimiento preventivo realizado bajo protocolo…»—, y
  el usuario decidió dejarlo así.
- **Equipos ordena por nombre** sus filtros de tipo y de cliente, sin tildes ni mayúsculas.
- **Las tablas de áreas de una sede y de equipos de un área centran sus filas a lo alto**, por sus botones; la
  tabla común sigue alineando arriba.
- **El panel «Crear un modelo»** toma el tipo del formulario de arriba sin dejar elegirlo —un tipo nuevo se crea en
  el catálogo—, crea marca y fabricante con un «+» a la derecha de su desplegable y agrupa las marcas en «de este
  tipo» y «otras», para no tener que repetir una marca que empieza a hacer otro tipo. Un primer intento, crear la
  marca abriendo el panel entero, no era lo pedido y se deshizo.

**Una trampa de Maven al cambiar de rama**: `target/classes` conserva los recursos de la rama anterior. Volviendo
de la de `V65` a una sin ella, la migración seguía allí, las pruebas la aplicaban y una clase entera fallaba al
validar el esquema. Al cambiar de rama con migraciones distintas, se borra `target/classes` antes de probar.

## La lista de órdenes, ligera y por tandas (2026-12-04)

Pedido por el usuario, que la notaba muy lenta con las 2811 órdenes de la carga y creía que se pedían todas a la
vez. **Se pedían en una sola petición, y no era eso lo lento.** Medido en el navegador, abrirla hacía **384
peticiones**: unas 165 `GET /headquarters/{id}`, una por sede y solo para nombrarla, cada una con su `OPTIONS`; y
pulsar «Todas» **no pedía nada al servidor**, pero pintaba las 2811 filas de golpe, cada una con su barra.

- **Cada orden trae los nombres de su cliente y de su sede** (`nombreCliente`, `nombreSede`), con los de todo el
  listado en una consulta: `HeadquarterLocationPort`, publicado por `client` con el patrón de
  `ServiceAreaLocationPort`. La lista y la agenda del inicio dejan de pedir los clientes y cada sede. Las personas
  se siguen pidiendo, solo para el filtro de ingeniero, que distingue por la cédula a dos que se llaman igual.
- **Un listado no lleva el documento congelado de cada orden**: ninguna pantalla que lista lo pinta, y eran unos
  2,5 MB en la base. Solo la ficha de una orden —`GET /work-orders/{id}`— lo trae. De él la lista usaba la fecha de
  ejecución, para «Por aprobar» y la campanita, y va ahora aparte, en `fechaEjecucion`. La prueba de la ficha
  **cazó un defecto antes de pasar**: la operación de una sola orden respondía por el método del listado, y se
  habría quedado sin documento.
- **La tabla se pinta de 15 en 15** y añade la tanda siguiente al acercarse al final, con la directiva común
  `appAlLlegar` —un `IntersectionObserver` con 400 px de adelanto, que vuelve a observar tras cada aviso para no
  quedarse corto en una pantalla alta— sobre un botón «Ver 15 más», que vale para el teclado y donde no hay
  observador. **Se pinta por tandas, no se pide por tandas**: el usuario lo eligió así frente a paginar en el
  servidor, que habría obligado a llevar allí los filtros, las cuentas de cada botón, el buscador y el orden por
  columna. Cambiar un filtro, el cliente, el ingeniero, lo buscado o el orden vuelve a la primera tanda; refrescar
  los datos por detrás no.

Abrir la lista hace ahora **9 peticiones**. `GET /clients` sigue entre ellas, pero es de la campanita de avisos, que
está en todas las pantallas.

**Una mutación sobrevivió y enseñó algo de la propia pantalla**: quitar el filtro de lo que reinicia las tandas no
rompía la prueba, porque **mientras no se elige columna el orden por defecto depende del filtro** —«Por hacer» de la
más próxima, las demás de la más reciente— y cambiar de filtro cambiaba también el orden. La prueba pasaba por el
orden. Ahora elige una columna antes de cambiar de filtro, y la mutación muere.

## Equipos también se recorre bajando (2026-12-04)

Pedido por el usuario tras la lista de órdenes. **Equipos no tenía su problema**: ya pedía páginas al servidor
—`GET /client-equipments/overview`, de 25—, cada fila llegaba con todos sus nombres y el servidor hace tres
consultas por página, no por fila. Lo que cambia es cómo se avanza: «Anterior» y «Siguiente» se van y la lista
**pide al servidor la tanda siguiente de 15** al acercarse al final, con la misma `appAlLlegar`. Aquí sí se pide por
tandas, y no solo se pinta, porque el servidor ya filtra, busca y cuenta. Es `injectInfiniteQuery` de TanStack: cada
página es una petición, las traídas se quedan, y cada búsqueda es una consulta aparte que empieza en su primera
tanda.

Dos cosas que salieron de probarlo. **El aviso de llegar al final puede repetirse antes de que la consulta diga que
ya está pidiendo**, y `fetchNextPage` cancela por defecto la petición en curso y lanza otra por la misma página: va
con `cancelRefetch: false`. Y una mutación sobrevivió hasta que hubo una prueba de **una lista que acaba justo al
final de una tanda** —15 de 15—, donde un `<=` en lugar de `<` ofrecería una tanda vacía de más.

## Clientes, contado en el servidor y por tandas (2026-12-04)

Pedido por el usuario tras Órdenes y Equipos. Medido antes de cambiar nada: **cuatro peticiones y ninguna por
fila**, pero de un tamaño que no se usaba. `GET /clients` traía los 108 clientes con sus correos, teléfonos y
supervisores, `GET /headquarters/summary` las 184 sedes con sus 765 áreas por nombre, `GET
/client-equipments/summary` 708 registros por área, y `GET /cities` **las 1350 ciudades para nombrar 20**. La
pantalla lo cruzaba todo y pintaba los 108 de golpe.

El usuario eligió, entre pintar por tandas y llevar el conteo al servidor, lo segundo:

- **`GET /clients/overview`**, en `client`, devuelve cada cliente ya contado —sus sedes abiertas, las ciudades de
  esas sedes por nombre, sus equipos en servicio y el último servicio de alguno— con la búsqueda —razón social,
  sigla y documento, sin tildes ni mayúsculas—, activos o retirados, por páginas de 15 y con los **totales del
  encabezado**, que son de todos los activos que se pueden ver y no cambian con la búsqueda. Sedes y ciudades salen
  de una consulta SQL de la página, como el listado de equipos.
- **Los equipos los da `equipment` por área** con `ClientEquipmentStatsPort`, que **declara `client` e implementa
  `equipment`** —la inversión de `WorkOrderReportsPort`, porque `equipment` ya dependía de `client`—, sobre el
  mismo conteo por área del resumen que ya existía. El servicio los suma por cliente.
- **Sin `equipment.read` no se cuentan**: la operación exige `client.read` y, como antes la pantalla no pedía el
  resumen de equipos sin esa autoridad, ahora es el servidor quien no los cuenta y los manda nulos. Las ciudades,
  que llegan con nombre, **dejan de depender de `location.read`**: la columna sale para todos.
- **La pantalla** se recorre bajando con `injectInfiniteQuery` y `appAlLlegar`, como Equipos. Abrirla hace **una
  petición** de 15 clientes.

**Las pruebas REST corren con `app.security.enabled` apagado**: `@PreAuthorize` no actúa en ellas, aunque las
autoridades de `jwt()` sí llegan a la `Authentication`. Una prueba de «sin `client.read` responde 403» no tiene sitio
allí; esa exigencia la vigila `RestAuthorizationCoverageTest` para todos los controladores.

## Personas, armado en el servidor y por tandas (2026-12-04)

Pedido por el usuario tras Clientes. Medido antes de cambiar nada: **dos peticiones y ninguna por fila**. `GET
/persons` traía las 157 personas —14 ingenieros y 143 supervisores— con sus listas de correos y teléfonos, y `GET
/clients` **los 108 clientes enteros, con sus contactos, solo para decir de quién es cada supervisor**. La pantalla
buscaba, filtraba y contaba en el navegador, y pintaba las 157 de golpe. El backend no tenía N+1: correos y
teléfonos van con `@BatchSize(50)`.

El usuario eligió llevarlo al servidor, como en Clientes:

- **`GET /persons/overview`**, en `person`, devuelve cada persona con su **correo** —el principal, o el primero
  activo— y **los clientes que supervisa hoy** con su cargo, con la búsqueda —nombre completo sin tildes ni
  mayúsculas, y cédula—, el filtro por **tipos** (`tipo` repetido: «Administradores» pide `ADMIN` y `SUPER_ADMIN`),
  por páginas de 15 y con **cuántas hay de cada tipo**, activas o no, que no cambia con la búsqueda. Ordenadas por
  nombre completo. Las retiradas se listan, como antes.
- **Los clientes los da `client`** con `PersonSupervisedClientsPort`, que **declara `person` e implementa
  `client`** —`client` ya dependía de `person`—: solo los nombramientos vigentes de `supervisor_cliente`, como el
  agregado, aunque el cliente esté retirado. Se pregunta solo por las personas de la página.
- **Sin `client.read` no se dicen**: la operación exige `person.read` y los clientes van nulos, como los equipos
  del listado de clientes sin `equipment.read`.
- **Sin alcance por dueño**, como `GET /persons`: `person.read` la tienen administradores e ingenieros, que leen a
  todos. Si algún día la tiene un grupo acotado, esto hay que acotarlo.
- **La pantalla** se recorre bajando con `injectInfiniteQuery` y `appAlLlegar`. Abrirla hace **una petición** de 15
  personas. Como el listado dice qué clientes supervisa cada una, **toda escritura de `ClienteApi` caduca también
  `['personas','resumen']`**: nombrar o relevar a un supervisor lo cambia.

Una mutación sobrevivió hasta reforzar la prueba: el orden de los clientes de cada persona salía bien **por azar**,
porque los identificadores eran aleatorios; ahora el que va primero por nombre tiene el identificador más alto. Y
otra en el frontend: quitar la espera del buscador no rompía nada hasta una prueba que escribe letra a letra y
exige **una sola petición**. Ese hueco lo tiene igual la prueba de Clientes.

## Catálogo › Tipos, armado en el servidor, y las pestañas contadas (2026-12-04)

Pedido por el usuario tras Personas. Medido antes de cambiar nada: abrir **cualquier** pestaña del catálogo hacía
**ocho peticiones, unos 1,7 MB**. La cabecera pedía las siete listas enteras —247 tipos, 534 marcas, 534
fabricantes, 880 equipos, **1442 modelos con su ficha**, 452 protocolos y 15 patrones— **solo para contar las
vigentes de cada pestaña**, con el argumento, escrito en `catalogo.ts`, de que cada pieza las encontraba luego en
caché. Y Tipos añadía `GET /protocols/by-type`, 1431 asignaciones **con el texto entero de cada protocolo
repetido**, para decir cuántos pasos tiene cada tipo y cuál va primero; cruzaba modelos con equipos para contar
modelos, y pintaba los 247 de golpe. Sin N+1 en el servidor: el costo era lo que viajaba.

El usuario eligió las dos piezas:

- **`GET /catalog/counts`** devuelve los siete números en una consulta, y la cabecera ya no pide ninguna lista.
  Cada pestaña pide solo lo suyo: las demás —Marcas, Modelos…— siguen bajando su lista entera al abrirse, y se
  optimizarán una a una.
- **`GET /equipment-types/overview`** devuelve cada tipo **entero**, con sus verificaciones activas —el botón
  «Verificación» abre su panel con lo guardado—, más sus modelos vigentes, cuántos protocolos tiene asignados hoy
  y el nombre del de más prioridad. Busca **palabra por palabra** en el nombre, la tecnología y las magnitudes que
  se le verifican hoy, sin tildes ni mayúsculas —la misma regla que tenía la pantalla—, ordena por nombre en los
  dos sentidos —la cabecera de la columna lo pide al servidor— y pagina de 15 en 15.
- **Qué tipos van en la página lo decide una consulta SQL; los de la página se leen por el agregado**, con un
  `findAllById` nuevo en `EquipmentTypePersistencePort`, y el servicio respeta el orden de la consulta. Lo contado
  sale de otra consulta, solo para esos tipos. Un tipo que desapareciera entre las dos se salta.
- **La pantalla** se recorre bajando con `injectInfiniteQuery` y `appAlLlegar`, con la búsqueda esperando 300 ms.
  Abrir Tipos hace **dos peticiones de pocos KB**. El listado cuelga de la clave de los tipos, así que toda
  escritura del catálogo lo recarga, como antes.

Una mutación sobrevivió a la prueba de integración: quitar el filtro del tipo que desaparece entre las dos consultas,
que contra la base no se puede provocar. La cubre una prueba unitaria del servicio.

## Catálogo › Marcas, pintado por tandas (2026-12-04)

Pedido por el usuario tras Tipos. Medido antes de cambiar nada: con las pestañas ya contadas en el servidor, abrir
Marcas hace **dos peticiones**, los conteos y `GET /brands`, **534 marcas de tres campos, unos 45 KB**, que además
comparten el alta de un equipo y los filtros. **No cruza nada**: cada fila es lo que llega. Lo que costaba era
**pintar las 534 filas con sus botones** al abrir.

Por eso, a diferencia de Clientes, Personas y Tipos, **no se llevó al servidor**: el usuario eligió, de las dos
opciones, pintar por tandas de 15 con `appAlLlegar`, como Órdenes. La lista sigue llegando entera, buscar y ordenar
siguen siendo inmediatos, y un `linkedSignal` vuelve a la primera tanda al buscar o al invertir el orden. Un
endpoint paginado tendría sentido si las marcas llegan a varios miles.

Una mutación sobrevive y es **equivalente**: cambiar la guarda `faltan() > 0` de `verMas()` por `>= 0`. Sin nada por
pintar, sumar una tanda no cambia lo pintado, porque se pinta un `slice` de la lista; y el botón no existe entonces.
La misma guarda está en Órdenes.

## Catálogo › Fabricantes, pintado por tandas (2026-12-04)

Pedido por el usuario tras Marcas, y con la misma forma: abrir Fabricantes hace tres peticiones —los conteos, `GET
/manufacturers` con **534 fabricantes de cuatro campos**, unos 60 KB, y `GET /countries`, los 249 países con
vigencia larga, que el alta necesita igual— y lo que costaba era **pintar las 534 filas** con sus botones. Se pintan
de 15 en 15 con `appAlLlegar`; buscar y ordenar siguen en memoria, y un `linkedSignal` vuelve a la primera tanda.

**Y el país de cada fila salía de recorrer los 249 países**, dos veces por fila —al filtrar y al pintar—: más de un
cuarto de millón de comparaciones por recálculo. Ahora sale de un `Map` armado una vez cada vez que llega el
catálogo. Al medirlo apareció que **ninguno de los 534 fabricantes de la base de desarrollo tiene país**: la columna
dice «Sin especificar» en todas las filas, y la carga de datos no lo trae.

La primera prueba de «buscar vuelve a la primera tanda» buscaba algo con un solo resultado, de modo que no volver a
la primera tanda daba lo mismo y la mutación sobrevivía. Ahora busca algo que casa con todos.

## Catálogo › Equipos, armado en el servidor (2026-12-04)

Pedido por el usuario tras Fabricantes. Medido antes de cambiar nada: abrir Equipos hacía cuatro peticiones, **unos
440 KB**. `GET /equipments` traía los 880 equipos del catálogo **sin nombres**, y para nombrar cada fila se pedían
**los 247 tipos enteros —con su ficha técnica, unos 275 KB— para quedarse con el nombre**, y las 534 marcas. Luego se
buscaba, se ordenaba y se pintaban los 880 de golpe. A diferencia de Marcas y Fabricantes, aquí sí se cruzaba, y la
descarga más pesada era la menos aprovechada; por eso el usuario eligió llevarlo al servidor:

- **`GET /equipments/overview`**, en el mismo controlador de los listados del catálogo, devuelve cada equipo con el
  nombre de su tipo y de su marca, busca palabra por palabra en los dos —sin tildes ni mayúsculas—, ordena por tipo
  y luego por marca en los dos sentidos, y pagina de 15 en 15. Lo arma entero una consulta SQL: son tres campos y
  dos nombres, sin agregado que leer. La búsqueda por palabras se sacó a un ayudante que comparte con la de Tipos.
- **Los tipos y las marcas se piden solo al abrir «Nuevo equipo»**, que los necesita para sus buscadores:
  `listarTipos` y `listarMarcas` admiten ahora la señal que los apaga. Abrir la pantalla hace **dos peticiones de
  unos 2 KB**.
- **Desapareció «Tipo no disponible»**: la fila ya no se compone cruzando dos listas que podían no traer la pieza,
  porque el servidor la une con un `JOIN`.

## Catálogo › Modelos, armado en el servidor (2026-12-04)

Pedido por el usuario tras Equipos. Era **la pantalla más pesada del catálogo**: seis peticiones, **más de un mega**.
`GET /models` traía los 1442 modelos enteros —con su ficha técnica, unos 540 KB— y cada fila se nombraba con una
**cadena de tres cruces**: modelo → equipo del catálogo → tipo y marca, más el fabricante, con los 880 equipos, los
247 tipos enteros, las 534 marcas y los 534 fabricantes. Luego se pintaban los 1442 de golpe.

- **`GET /models/overview`**, en el mismo controlador de los listados del catálogo, devuelve cada modelo con su tipo,
  su marca y su fabricante por nombre y su INVIMA, busca palabra por palabra en los cinco, ordena por nombre en los
  dos sentidos y pagina de 15 en 15. Una consulta SQL une las cinco tablas.
- **Las cuatro listas del alta se piden solo al abrir «Nuevo modelo»**: tipos, marcas y fabricantes para los
  buscadores, y **los equipos del catálogo**, que el alta necesita para dos cosas que no se ven: reutilizar la
  combinación de tipo y marca si ya existe, y poner primero las marcas que ya fabrican el tipo. Abrir la pantalla
  hace **dos peticiones de unos 3 KB**.
- **Y crear espera a las cuatro**, con el botón diciendo «Cargando el catálogo…» y una guarda en `agregar()`: sin los
  equipos el alta no sabría que la combinación existe, la crearía otra vez y el servidor la rechazaría por
  `UQ_equipo_tipo_marca`. Antes no hacía falta porque las listas llegaban al abrir la pantalla. Dos mutaciones —quitar
  la espera de los equipos y quitar la guarda— sobrevivieron a la primera prueba, que respondía las cuatro listas a la
  vez; las mata una que deja los equipos sin llegar, rellena el formulario y envía.

## Catálogo › Protocolos, pintado por tandas (2026-12-04)

Pedido por el usuario tras Modelos, y con la forma de Marcas: abrir Protocolos hace dos peticiones —los conteos y
`GET /protocols`, **452 protocolos con descripciones de hasta 500 caracteres**, unos 160 KB— y no cruza nada. Lo que
costaba era **pintar las 452 filas** con su descripción y sus botones. Se pintan de 15 en 15 con `appAlLlegar`, y un
`linkedSignal` vuelve a la primera tanda al buscar o invertir el orden.

**La lista sigue llegando entera, y no solo por la búsqueda**: el alta avisa de los protocolos con nombre parecido o
igual comparando contra los 452, y la pantalla de protocolos de cada tipo la comparte. Llevarla al servidor habría
obligado a darle al aviso de parecidos una consulta propia. Una mutación —calcular los parecidos sobre lo pintado—
sobrevivió a la primera prueba, que miraba el «Ya existe», calculado aparte; la mata una que mira la lista de
parecidos.

## Gotenberg con Chromium arrancado y menos reinicios (2026-12-05)

Pedido por el usuario como la primera de cuatro mejoras de los PDF. Cada conversión del informe, la hoja de vida
o la orden pasa por el Chromium de Gotenberg, y la imagen trae dos valores por defecto que la hacían más lenta de
lo necesario: **Chromium no arrancaba hasta la primera conversión**, que pagaba ese arranque, y **se reiniciaba
cada 100 conversiones**. Un informe gasta tres o cuatro —`ClosingAtBottom` lo mide y lo reconvierte—, de modo que
el reinicio caía cada veintitantos informes, con una conversión lenta detrás, y en mitad de un ZIP.

El servicio `gotenberg` de los dos `docker-compose` arranca ahora con
`--chromium-auto-start=true --chromium-restart-after=1000`. Medido en local: la primera conversión tras subir el
contenedor tarda **0,14 s**, contra **0,28 s** en un contenedor sin la opción. El reinicio periódico no se quita:
es lo que libera la memoria que Chromium acumula. **No se le dio más CPU**, porque depende del servidor en línea.
En el servidor basta recrear ese contenedor; no toca datos.

## Las firmas del informe al pie en dos conversiones (2026-12-05)

Pedido por el usuario como la segunda de las cuatro mejoras de los PDF. `ClosingAtBottom` convierte una vez, mide
dónde cayeron las firmas, las baja lo que les falta y vuelve a convertir. **Medido con 80 informes cerrados de la base
de desarrollo**, con una prueba temporal contra un Gotenberg propio: cada informe se convertía **3,4 veces** de
media —ninguno una sola, 37 dos, 26 cuatro y 14 seis—, unos **710 ms** cada uno.

La causa era una sola: la línea objetivo está **en el borde mismo** de lo que cabe en la hoja, y bajar justo lo
calculado pasaba las firmas a la página siguiente **por medio píxel** de redondeo de Chromium. Esa vuelta se
descartaba y se probaba con la mitad, y luego con lo que faltaba: en 43 de los 80, la bajada que acababa valiendo era
la primera menos 0,5 px. Y 6 se quedaban entre 6 y 20 puntos por encima del pie, porque se agotaban las vueltas.

Ahora la bajada **deja un píxel** —`HOLGURA`—, solo hacia abajo: subir nunca pasa nada de página. Con los mismos 80:
**2 conversiones** —78 dos y 2 una—, unos **410 ms** cada uno, y **todos** a 0,75 puntos del pie, dentro de los 2 de
tolerancia que ya había. Una prueba con tres informes sintéticos que antes daban cuatro o seis exige dos, y muere si
la holgura vuelve a cero.

**Lo que no se tocó**: la hoja de vida baja su cierre con **filas enteras** de historial en blanco, de 44 px, y al
cruzar de página la tabla repite su cabecera, de modo que lo que baja no es lo que se pide. Con 40 hojas medidas da
2,33 conversiones de media con o sin la holgura; arreglarlo es otro trabajo y gana poco. (**Hecho ese mismo día**, a
petición del usuario: ver «La hoja de vida acierta a la segunda», más abajo.) Tampoco el caso en que bajar
las firmas empuja el relleno de debajo a una hoja nueva —23 o 24 pasos en los informes sintéticos—, que sigue dando
seis vueltas y no apareció entre los 80 reales.

## El ZIP de una orden, convertido en paralelo y fuera de la transacción (2026-12-05)

Pedido por el usuario como la tercera de las cuatro mejoras de los PDF. `pdfsOfWorkOrder` convertía el resumen, el
cronograma y cada informe **uno tras otro**, y con la transacción de lectura abierta todo ese tiempo. Ahora se lee y
se compone todo en una transacción de solo lectura —un `TransactionTemplate`, porque el método ya no lleva
`@Transactional`—, que se cierra, y las hojas compuestas se convierten en un ejecutor común,
`pdfConversions`. El ZIP conserva su orden, y si una conversión falla se cancelan las que no han empezado y sale el
mismo `ReportPdfUnavailableException` de antes, sin envolver. Sin el ejecutor —las pruebas que construyen el
servicio a mano— se convierte en el mismo hilo.

**Se pensó de cuatro en cuatro y se dejó en uno**, `app.pdf.parallel-conversions`, porque se midió. Las fases de una
orden real de 36 archivos: componer, 0,2 s; convertir, 12,2. Y un Gotenberg solo, con 24 conversiones del mismo
informe en una máquina de 12 núcleos, tardó 4,2 s una a una, 3,0 de dos en dos, 2,9 de cuatro en cuatro y 2,9 de ocho
en ocho, sin pasar de unos cuatro núcleos. **Su Chromium serializa parte del trabajo**: cada conversión de más solo
alarga las demás —de 175 ms a 469 con cuatro—, y eso lo paga quien abre un informe suelto mientras otro descarga un
ZIP. El ZIP de las tres órdenes con más informes de la base de desarrollo, de 32 a 36 archivos:

| Hilos | 36 archivos | 33 | 32 |
|---|---|---|---|
| 1 | 13,8 s | 13,1 | 12,1 |
| 2 | 8,8 | 8,2 | 7,9 |
| 4 | 9,0 | 8,3 | 8,1 |
| 8 | 9,0 | 8,3 | 7,9 |

**Y el servidor en línea tiene dos vCPU** —un KVM 2: dos vCPU, 8 GB de RAM, 100 GB NVMe—, compartidas con PostgreSQL,
Keycloak y el backend, mientras que una conversión sola ya ocupa unos dos núcleos. Con Gotenberg limitado a dos CPU,
24 conversiones tardaron 4,4 s una a una, 5,0 de dos en dos y 5,5 de cuatro en cuatro: en paralelo se disputan los
núcleos y cada una tarda más del doble. **Por eso el valor por defecto es uno**, que en ese servidor convierte tan
rápido como antes, y de este cambio queda lo otro: la conversión fuera de la transacción, sin una conexión ocupada
durante todo el ZIP. Con más núcleos se sube a dos con la propiedad. Para ir más rápido en ese servidor no sirven los
hilos: sirve no convertir, guardando el PDF de los informes cerrados. Tres pruebas del servicio fijan la conversión simultánea, que ninguna ocurra con la transacción abierta y
el error sin envolver; las tres mutaciones —en serie, dentro de la transacción y sin desenvolver— mueren cada una en
la suya.

## El PDF de un informe cerrado se convierte una vez (2026-12-05)

Pedido por el usuario como la cuarta de las cuatro mejoras de los PDF, y la que más gana en el servidor en línea:
con dos vCPU, una conversión ocupa los dos núcleos, y el ZIP de una orden convertía cada informe **cada vez** que
alguien lo bajaba. Ahora el PDF de un informe cerrado se guarda y se entrega sin convertir. Medido con una orden real
de 30 informes y Gotenberg limitado a dos CPU: el ZIP tarda **13,6 s** la primera vez y **0,5 s** las siguientes,
que es lo que cuestan el resumen y el cronograma, que no se guardan.

**Dos decisiones del usuario.** **En disco, no en la base**: un volumen, `malphasos-informes`, fuera del respaldo
diario, porque son regenerables y en la base engordarían cada respaldo hasta en unos 2 GB —7526 informes de unos
300 KB—. Y **se generan al cerrar**, en segundo plano, y **los históricos al pedirlos**: no se convirtieron los
7526 de una vez.

**No hay reglas de cuándo regenerar: hay una huella.** Un informe cerrado no cambia, pero su PDF sí: la firma de
quien recibe llega después del cierre, la aprobación de la orden también, y una versión nueva puede cambiar la
plantilla. Enumerar esas causas a mano es como se cuela un PDF viejo. `StoredReportPdfAdapter` —el `ReportPdfPort`
principal, que envuelve al de Gotenberg— guarda cada PDF con el SHA-256 del **HTML que se mandaría a Gotenberg**,
que lleva dentro la plantilla, las fuentes, el logo, las firmas y cada dato; componerlo cuesta milisegundos. Si la
huella no coincide, se convierte y se reemplaza. Lo que cambia el PDF sin cambiar el HTML —la versión de Gotenberg,
cómo `ClosingAtBottom` baja las firmas— va en una constante, `VERSION`, que **hay que cambiar a mano** cuando eso
cambie. Un borrador se convierte siempre. Se comprobó con informes reales que la huella no varía entre peticiones:
sin eso, no se guardaría nunca nada.

`ReportPdfFileStore` escribe `<id>.<huella>.pdf` con un movimiento atómico y borra las huellas viejas del mismo
informe; lo que no lee es que no está y lo que no escribe queda sin guardar, con un aviso, porque nada de esto es
un error para quien pide el PDF. **Y el cierre vuelve a tener un consumidor**, el primero desde `V52`:
`ReportPdfOnFinishListener`, después del commit y en el ejecutor de las conversiones; si Gotenberg no responde,
avisa y el PDF se convertirá al pedirlo. Se apaga con `app.pdf.generate-on-finish`, y las pruebas lo apagan.

Nueve pruebas y cinco mutaciones —no guardar, guardar los borradores, no borrar los viejos, una huella que no mira
el HTML y convertir en el hilo de quien cierra—, que mueren todas. **La hoja de vida no se guarda**: cambia con cada
reporte que se cierra, y queda para otra vez si hace falta.

## La hoja de vida acierta a la segunda (2026-12-05)

Pedido por el usuario tras medir cuánto tarda la hoja de vida: unos **0,44 s** de mediana con Gotenberg limitado a
dos CPU, el 93 % en Gotenberg —~200 ms por conversión— y lo demás en leer la base (13 ms) y componer. Lo que lo
decidía era cuántas conversiones: **2,27 de media**, y una de cada tres hojas necesitaba tres o cuatro.

**La causa, medida y no supuesta.** Todas las lentas tenían las firmas **solas arriba de su última página**: no
cupieron tras el historial, y la página de antes acaba con un hueco. Bajar el cierre con filas de 44 px deja de ser
lineal ahí: las primeras filas caen en ese hueco sin moverlo, y cuando una llega a la página del cierre vuelven los
márgenes que Chromium quita a lo primero de una página. Barriendo la bajada píxel a píxel en dos hojas reales, la
respuesta es lineal —0,75 puntos por píxel, como el informe— salvo por ese salto, que es de **15 px** si en la
página de antes sobran 24 px o más tras las filas que caben, y de **59** si sobran menos. Una primera hipótesis,
42, salía de medir en el borde del pie, donde la curva hace dientes de sierra, y no de barrer.

**Lo construido.** `ClosingAtBottom` acepta una `PrimeraBajada`: lo que pedir en la primera vuelta, calculado por
el documento sobre el primer PDF. Por omisión es lo que falta, y el informe no cambia. La hoja de vida
—`LifeSheetHtmlRenderer.primeraBajada`— mira si la cabecera de su historial está en la página del cierre; si no lo
está, mide con `bordeMasBajo` dónde acaba de verdad lo pintado en la página de antes —las líneas en blanco no
tienen texto—, cuenta las filas que caben en el hueco y descuenta el salto. **`bordeMasBajo` cuenta solo lo que se
pinta**: Chromium declara recortes a página entera, y contarlos daría el borde del recorte. Si la estimación se
equivoca, las vueltas de siempre corrigen: no puede quedar peor que antes.

Medido con 130 hojas reales en dos CPU:

| | Antes | Ahora |
|---|---|---|
| Conversiones de media | 2,27 | **1,87** |
| Con tres o cuatro | 24 de 70 | **3 de 130** |
| Media | 487 ms | **433 ms** |
| Percentil 90 | 665 ms | **503 ms** |

Las tres que quedan tienen otra cabecera —el cierre a 177, 186 o 192 puntos y no a 188— y las corrige el bucle. Una
hoja que acierta paga unos 40 ms más por leer el primer PDF dos veces. Las constantes —15, 44 y el umbral de 24—
están medidas, como `ALTO_DE_FILA`: **si cambia la plantilla de la hoja de vida, hay que medirlas otra vez**, y lo
dirá `cierreSoloEnDosConversiones`, que cuenta las conversiones de seis hojas contra un Gotenberg real. Siete
mutaciones —sin estimación, sin el salto, sin los 15, recortes que cuentan, sin mirar la cabecera, el umbral con
`<=` y la del borde de la fila— mueren todas menos la última, que es **equivalente**: contar o no una fila de 44 px
justos da la misma bajada por los dos caminos, y por eso se quitó.

## La hoja de vida como ficha, y el PDF detrás de «Ver documento» (2026-12-05)

Pedido por el usuario sobre una maqueta que aprobó y fue retocando: al abrir la hoja de vida de un equipo ya no
aparece el PDF, sino una **ficha con el diseño del reporte**. Arriba, «Dónde se encuentra» —cliente, sede con su
ciudad, área, supervisor y riesgo—, de solo lectura como «De la orden». A la izquierda, cuatro bloques numerados:
**identificación del equipo** —con «Placa · UUID», «Fabricante · País de origen», la fecha de compra y
«Definición y uso»—, **características técnicas** —voltaje con corriente y potencia con frecuencia—, **protocolo
preventivo y cuidado** —los cuidados del equipo uno por renglón y la limpieza cotidiana aparte— y el **historial**,
con el informe de cada reporte enlazado y lo de otras empresas marcado. A la derecha, en tinta como «Para cerrar
el reporte»: el **estado del equipo** —el resultado del último servicio, su fecha, cuántos hubo y el UUID—,
**«Ver documento»**, **la foto** y **la historia adicional**.

**El PDF vive en su página**, `equipos/:id/hoja-de-vida/documento` —`DocumentoHojaDeVida`—, como el informe
técnico de un reporte. **La ficha no convierte nada**: pide la hoja como datos (`GET /life-sheet`), que ya
existía y que hasta ese día la pantalla usaba solo para sacar la foto. Abrir la hoja de vida pasó de esperar a
Gotenberg a esperar una consulta.

Tres piezas: la ficha (`HojaDeVida`, con su plantilla aparte), **`FotoDelEquipo`** —la foto salió de la
pantalla a su componente, con su lógica intacta, y al arrastrar una foto encima el bloque se aclara y dice
«Suelte la foto aquí», pedido por el usuario— y **`HistorialExterno`**, en la columna, con el tipo como lista
que se despliega y «Estado operativo del equipo» en una cuadrícula de dos por dos. Quien solo lee ve la foto sin
botones; antes no la veía fuera del PDF.

**Lo que la maqueta tenía y el servidor no da se dejó fuera**, decidido por el usuario —nada sale en pantalla
sin un dato detrás—, con la anotación en [[hoja-de-ruta-producto]]: rango, resolución, el próximo servicio, el
tipo «Verificación metrológica» y el texto libre de «Otro». Cinco mutaciones —el último servicio tomado del
final, el protocolo sin ordenar, el informe enlazado sin `report.read`, soltar una foto sin permiso y el aviso
que se quita al pasar sobre lo de dentro— mueren todas.

## La hoja de vida impresa, retocada (2026-12-05)

Pedido por el usuario sobre la plantilla actual, traída a un artifact y retocada allí antes de tocar el servidor.
En la hoja 1, **la fila de estado termina en el UUID** —el comienzo del identificador, su código interno desde
`V64`—, en rojo, donde estaba el riesgo. **El cliente va a la izquierda y el equipo a la derecha**, en una tarjeta
que se llama «Identificación del equipo», con «Placa · UUID», **el riesgo al lado del registro INVIMA** y **el
área abajo**, a todo el ancho y algo más grande y más negra, porque es lo que se busca para encontrar el equipo.
«Qué es» pasa a «Definición y uso», y las características técnicas van **de dos en dos**: voltaje con corriente y
potencia con frecuencia. En la hoja 2, **los cuidados y la limpieza cotidiana van aparte**, cada uno con su título
—la limpieza era la última línea de la lista, tras «Cada día:»—, y **la empresa del encabezado no se parte**: tenía
un ancho máximo del 40 % y salía en dos líneas.

**Y el historial separa con un punto medio.** `ServiceReport.descripcionDelServicio()` escribía la frase del
servicio, un punto y «Además:» delante de lo escrito a mano, y pegaba los repuestos detrás sin separador
—«Cambio de fusible Repuestos: Fusible 2 A.»—. Ahora todo va unido por «·»: «Mantenimiento preventivo bajo
protocolo · Cambio de fusible · Repuestos: Fusible 2 A». **Los reportes cerrados antes también cambian**, sin
recalcular nada: el historial se compone al pedirlo, con `ServiceHistoryAdapter`.

**El artifact llevaba rango y resolución** en las características técnicas, y no se construyeron: el servidor no
los tiene. Siguen en los pendientes de [[hoja-de-ruta-producto]], y entrarán en la hoja impresa con su backend.

## La historia adicional admite verificación metrológica y dice qué fue un «Otro» (2026-12-05)

Primer pendiente de backend de la hoja de vida como ficha. `ExternalServiceType` gana
`VERIFICACION_METROLOGICA` —la que hace un laboratorio externo, que no es una calibración ni un
mantenimiento—, y **una de tipo `OTRO` dice qué fue**, en `tipoOtro`: una inspección, una actualización de
software. `V66` crece `t_tipo_servicio` a 24 caracteres, rehace su `CHECK` y añade `n_otro_tipo`, que solo se
admite en las de tipo Otro y no en blanco.

**Que una de tipo Otro lo traiga lo exige el dominio y no el esquema**, a propósito: las anotadas antes de
`V66` no lo tienen y siguen valiendo, y un `CHECK` que lo exigiera tumbaría la migración con ellas. **Y en los
demás tipos se rechaza**, no se descarta en silencio: el formulario solo lo manda con «Otro», y si al final se
elige otro tipo, lo escrito no viaja. La hoja de vida —pantalla y PDF— nombra una externa de tipo Otro **por lo
que fue**, y la del tipo nuevo como «Verificación metrológica». Tres mutaciones —sin exigirlo, aceptarlo en otro
tipo y no usarlo de nombre en la hoja— mueren las tres.

## El rango y la resolución, en la ficha técnica del modelo (2026-12-05)

Segundo pendiente de backend de la hoja de vida como ficha. **Ya existían, pero en otro sitio**: el equipo patrón
los tiene desde `V29` y el informe técnico los imprime en su trazabilidad. El modelo no. Decidido por el usuario:
**uno por modelo**, en su ficha técnica, junto al voltaje y la potencia, porque lo dice la placa y lo comparten
todas sus unidades. Un equipo que mide varias cosas los escribe en el mismo texto; la alternativa, uno por
magnitud en cada verificación del tipo, se descartó por más exacta que práctica.

`V67` añade `t_rango` (120) y `t_resolucion` (80) a `modelo`, **igual que en el patrón**: texto libre con su
unidad —«0 a 200 kg», «0,1 kg»—, opcional y con un `CHECK` que no los deja en blanco. Entran en
`TechnicalSheet`, en el API, en Catálogo › Modelos › «Ficha técnica», en el formato de carga —sus dos copias,
que una prueba exige iguales— y en «Características técnicas» de la hoja de vida, en pantalla y en el PDF. Tres
mutaciones —sin el límite de largo, sin guardarlo y sin imprimirlo— mueren las tres.

## El próximo servicio, en la pestaña de la hoja de vida (2026-12-05)

Último pendiente de backend de la hoja de vida como ficha. Decidido por el usuario: **el último preventivo más
la periodicidad de su orden**. **Sin migración**: el documento congelado del reporte guarda la periodicidad de
la orden desde `V51`, y cada línea del historial la lee de ahí, como ya lee el tipo de servicio y el ingeniero.

**La regla es una sola.** El informe imprime el próximo servicio desde el 2026-10-17 —la fecha del servicio
más los meses de la periodicidad, con el último día del mes cuando no cabe—, y vivía en `ReportSheetComposer`.
Se mudó a `equipment`, a `ServiceInterval`, y el informe y el cronograma la delegan: `report` depende de
`equipment` y al revés no se podría. Así la hoja de vida y el informe no pueden dar fechas distintas.

**Solo cuentan los preventivos de MalphasOS**: un preventivo que hizo otra empresa (V61) no tiene orden ni
periodicidad. Si el último preventivo es de una orden sin periodicidad, no hay próximo. La pestaña lo pone en
«Estado del equipo», junto al último servicio, y en un equipo retirado muestra la raya.

**El PDF no lo lleva todavía, a propósito**: el usuario pidió solo la pestaña y dejar abierta la decisión.

## Editar los datos de un equipo, desde su hoja de vida (2026-12-05)

El API corregía un equipo del cliente desde la primera tanda (`PATCH /client-equipments/{id}`) y ninguna
pantalla lo ofrecía, salvo poner la serie real desde el detalle del área. Con el diseño aprobado por el
usuario, la ficha de la hoja de vida tiene «Editar datos del equipo» en su columna oscura, para quien tiene
`equipment.write` y no en un equipo retirado, y abre una ventana sobre la ficha.

**Lo que dice qué máquina es se muestra y no se escribe**: marca y modelo, serie real y UUID. La serie se
escribe solo en un equipo con la provisional, y una vez.

**El servidor no borra todo lo que se deja vacío, y la ventana lo dice**: la placa y el proveedor se vacían
mandándolos vacíos, pero la fecha y el valor de compra, una vez anotados, se corrigen y no se borran —un nulo
es «déjalo como está»—. Por eso la ventana no deja guardar esos dos vacíos si ya tenían valor: dejaría creer
que se borraron. Los validadores leen lo anotado al abrir y no la entrada del componente, que todavía no ha
llegado cuando el formulario se crea: leerla ahí tumbaba el componente, y lo destapó la primera prueba.

**No usa el elemento `dialog` nativo**: el corredor de pruebas no tiene `showModal`. Es una capa fija con
`role="dialog"` y `aria-modal`; Escape la cierra y el foco vuelve al botón. Guardar caduca también la hoja de
vida en caché, que es donde se ve lo corregido. El traslado a otra área sigue sin pantalla, a propósito.

## Corregir el modelo y la serie de un equipo que nada cita (2026-12-05)

Si alguien registra un equipo con el modelo equivocado, hasta hoy la única salida era darlo de baja y crearlo de
nuevo, gastando un número de hoja de vida. Decidido por el usuario: **el modelo y la serie se corrigen mientras
nada cite al equipo** —ningún reporte, en ningún estado; ninguna foto; ninguna intervención de la historia
adicional, **ni retirada**—. Pasado eso, cambiar el modelo diría que los papeles entregados hablan de otra
máquina, y se da de baja. El cliente no se cambia —el número de hoja de vida lleva su sigla— y corrige quien
tiene `equipment.write`. **Sin migración.**

**Lo que cita a un equipo son tres tablas**: `reporte_servicio`, `intervencion_externa` y `foto_equipo_cliente`.
Desde `V50` el borrador del reporte nace al meter el equipo en una orden, así que «sin reportes» es «nunca
estuvo en una orden». Los reportes son de `report`, que depende de `equipment`: el puerto
`ClientEquipmentReportsPort` lo declara `equipment` y lo contesta `report`, como `WorkOrderAttendancePort`. La
foto se mira con `existsById`, sin leer la imagen.

**La comprobación se hace al abrir la ventana, y no al cargar la hoja de vida**, decidido por el usuario:
`GET /client-equipments/{id}/usage` devuelve los conteos, si es corregible y el modelo actual. La corrección,
`PATCH /client-equipments/{id}/identity`, **vuelve a mirarlo al guardar**, porque entre abrir y guardar pudieron
meterlo en una orden. Dos códigos nuevos, los dos 409: `ERR_EQUIPMENT_024` (ya lo citan) y `ERR_EQUIPMENT_025`
(la serie la tiene otro equipo del mismo modelo, que hasta hoy salía como el conflicto genérico del índice).
**Una serie vacía deja la provisional**, o le pone una a un equipo con serie real: así se corrige una serie
inventada para un equipo que no la trae.

**En la pantalla**, la ventana de edición pregunta al abrirse: «Comprobando…», y después o los tres desplegables
del alta con la serie, o el bloque con candado y lo que lo cita. La cascada tipo → marca → modelo salió del alta a
`cascadaDeModelo`, compartida, y sus cinco consultas del catálogo esperan a que el equipo resulte corregible. La
consulta del uso tiene clave propia, fuera de la de los equipos: guardar invalida esa clave y, con la ventana
abierta, la habría vuelto a pedir y la mutación habría esperado esa recarga para terminar.

**Queda una carrera, a sabiendas**: si entre la comprobación y el guardado alguien mete el equipo en una orden en
otra transacción, las dos pasan. Cerrarla exige que meter un equipo en una orden bloquee la fila del equipo, y
es una ventana de milisegundos.

## La hoja de vida en un teléfono (2026-12-05)

Sobre una maqueta aprobada por el usuario, y **solo por debajo de `md`**: en el escritorio no cambia nada.

- **El estado va primero**, justo bajo el título: el contenedor de las dos columnas se disuelve
  (`display: contents`) y sus hijas pasan a ser hermanas de «Dónde se encuentra», con la columna de tinta
  `order-first`. La foto va en pequeño junto al estado, y debajo de «Ver documento» una **fila de tres botones
  del mismo alto**: Editar, Foto e Historia.
- **La fila no duplica la lógica de nadie**: «Editar» y «Historia» llaman al método público `abrir()` de su
  pieza, y «Foto» es una etiqueta del mismo selector de archivo de la foto. Las tres piezas no tienen caja propia
  en el teléfono (`max-md:contents` en el anfitrión), de modo que lo que despliegan —el formulario, la lista, el
  encuadre— aparece a todo el ancho sin dejar el hueco de sus títulos ocultos. El selector de archivo salió de la
  fila de la foto: uno oculto con `display: none` no se abre por su etiqueta en todos los navegadores, y uno
  `sr-only` sí.
- **Las secciones se pliegan**, empezando cerradas características y protocolo; en el escritorio `md:block` las
  muestra siempre. **El historial son tarjetas**, las tres más recientes y «Ver los N», porque una tabla de cuatro
  columnas no cabe; la leyenda de símbolos sobra, y la nota del pie dice «el botón Historia» en vez de «la
  columna de la derecha».
- **La ventana de editar sigue siendo una ventana sobre la ficha**, con la ficha oscurecida detrás, también en un
  teléfono: decidido por el usuario, que descartó la versión a pantalla completa de la maqueta. El foco vuelve al
  botón que la abrió, sea el de la columna o el de la fila.

## Los reportes de un equipo, en una ventana sobre su hoja de vida (2026-12-05)

Sobre una maqueta aprobada por el usuario: «Ver los reportes» —y «Reportes ›» en un teléfono— ya no llevan a
otra página, abren una ventana sobre la ficha, como la de editar. Dentro, un **resumen** —cuántos reportes,
cerrados, en curso y retirados, y el último servicio cerrado vigente—, un **filtro por estado** y la **lista por
año**, cada reporte con su día en grande, su orden, su informe, su ingeniero, el resultado con el símbolo de la
hoja de vida y sus lecturas. Los tres estados se distinguen sin colores nuevos: borde lleno el cerrado,
punteado el que está en curso, gris y con la fecha tachada el retirado.

**Sus consultas nacen con la ventana**, porque la ficha crea el componente solo al abrirla: la hoja de vida no
las paga cerrada. Y ya no pide la lista de todos los equipos, como la página, que la usaba solo para la serie:
el encabezado sale de la hoja de vida. Las lecturas se cuentan, no se juzgan: «4 lecturas», no «4 de 4
conformes», porque juzgarlas pide las tolerancias que solo tiene el documento del reporte.

**La página `equipos/:id/historial` se queda**, con sus dos botones de volver, para quien llegue por un enlace
directo; desde la ficha ya no se entra a ella.

## La hoja de vida en PDF, en una ventana sobre la ficha (2026-12-05)

Como los reportes y la edición: «Ver documento» —en la cabecera y en la columna de tinta— abre el PDF en una
ventana sobre la ficha, sin cambiar de página. El PDF se pide al abrirla, y la dirección `blob:` se libera al
cerrarla. «Exportar PDF» va en la cabecera en el escritorio y abajo, a todo el ancho, en un teléfono.

**Sin barra propia de zoom ni de páginas**, aunque la maqueta la traía: en un ordenador el documento lo pinta
el visor del navegador, que ya tiene página, zoom e imprimir, y una segunda barra encima sería ruido; en un
teléfono pdf.js dibuja las hojas a todo el ancho y se acercan con los dedos. `VisorPdf` ganó `enVentana`, que
lo hace llenar la ventana sin el margen ni el borde de cuando va suelto en una página.

**La página `equipos/:id/hoja-de-vida/documento` se queda** para un enlace directo; desde la ficha ya no se
entra a ella.

## El número de la hoja de vida termina en el UID (2026-12-06, V68)

Decidido por el usuario: `HV-<sigla>-<UID>` en vez del consecutivo por cliente de `V20` —`HV-ISI-0001` pasa a
`HV-ISI-DFBAEC`—, **a todos los equipos** y **también dentro de los documentos congelados** de reportes cerrados
y órdenes ejecutadas. La sigla se conserva tal como quedó en cada número. El trigger lo compone sin contar y el
contador `cliente.i_consecutivo_hoja_vida` se quitó. Como el número ya no da un orden con sentido, el documento
de la orden ordena sus equipos por tipo y serie, y el listado de Equipos por cliente, tipo y serie. La prueba
gemela de `V49` compara ya todo menos el número y el orden. Ensayado sobre los datos de desarrollo antes de aplicarlo.

## Cómo se reparte el informe en hojas (2026-12-09)

Decidido por el usuario después de probarlo sobre **40 informes reales** en una maqueta —dos tandas de veinte,
elegidas para que hubiera de todo: los tres tipos de servicio, de cero a tres verificaciones, de 39 a 1.267
caracteres—. El informe tiene **dos partes**, el informe técnico (cliente, tipo de servicio, verificaciones al
ingreso, protocolo, resumen y firmas) y la verificación metrológica, y cada una empieza en hoja nueva:

- **Si una parte cabe entera en una hoja, no se parte**, aunque la llene casi del todo.
- **Si no cabe, se reparte sin pasar del 75 %** del alto útil, y el bloque que no entra pasa **entero** a la
  siguiente. Así la última hoja no se queda con el cierre solo y casi vacía: con un protocolo largo, el protocolo
  pasa con el cierre.
- **Las firmas van al pie de la hoja donde cae el cierre**, como hasta ahora: lo sigue haciendo `ClosingAtBottom`.

Lo hace un guion en `informe.html`, en el Chromium de Gotenberg, que mide los bloques al cargar y pone
`break-before: page` donde toca; el CSS solo no puede decidir «si cabe entero, no partas». **El alto útil, 1020 px,
salió de comparar con los PDF**: el cierre más alto que cupo llegó a 1017 px y el más bajo que no cupo, a 1022; con
él la maqueta daba las mismas hojas que el PDF en los 40. En esos 40 la regla nueva cambia dos (el protocolo pasa
a la hoja 2 con el cierre) y no añade ninguna hoja. El protocolo deja de partirse entre hojas: con 45 pasos, que
ningún protocolo real tiene —el más largo tiene ocho—, sale una página más que antes.

De paso, el título «Lo que se encontró y se hizo» pasó a **«Resumen del servicio»**, «Trabajo adicional» a
**«Trabajo complementario»**, y la línea del equipo de la portada dejó el número de la hoja de vida, que ya sale
en la fila de estado del cierre.

## «Añadir equipos», en una ventana sobre la ficha de la orden (2026-12-09)

Diseño aprobado por el usuario en el lienzo del frontend, como «Programar orden», «Nuevo cliente» y «Registrar
equipo»: el fondo oscurecido, Escape o la equis la cierran y el foco vuelve al botón. Era una página aparte. Arriba
dice de qué orden, cliente y sede son los equipos, porque la ficha queda tapada; el aviso de la sede y el buscador
de áreas quedan fijos, las áreas se desplazan, y el pie fijo dice cuántos van marcados y en cuántas áreas, con
«Cancelar» y «Añadir N equipos». Al entrar todos, la ventana se cierra sobre la ficha ya recargada; si alguno falla
se queda abierta diciendo cuántos entraron. Lo de dentro es la misma pantalla, `AgregarEquipos` con `enVentana`, y
la ruta `/ordenes/:id/equipos` se queda para un enlace guardado. De paso: el área cerrada dice «2 de 4 marcados» y
el equipo marcado lleva una marca a la derecha de su fila oscura.

## Las siglas se recalculan solas; «Editar cliente» y «Nueva sede», en ventanas (2026-12-09)

Decidido por el usuario: **nadie escribe las siglas de un cliente**. Se calculan de la razón social al
crearlo, como desde `V19`, y desde este día **se recalculan cuando la razón social cambia**, en
`ClientService.update`, con el mismo candado y el mismo desempate que el alta. Dos matices, los dos
probados con una mutación que los tumba:

- **Si la razón social nueva da la misma base, las siglas se quedan con su número** —`ClientAcronym.vieneDe`—:
  corregir una tilde no pasa a un cliente de CDN2 a CDN.
- **Si la razón social no cambia, no se tocan**, aunque no salgan de ella: las corregidas a mano antes de
  esta regla siguen hasta el próximo cambio de nombre.

Las hojas de vida ya numeradas conservan su número, como decía `V68`. Salió la ruta
`PATCH /clients/{id}/acronym` con su comando, su petición, `ClientAcronymTakenException` y el código
`ERR_CLIENT_008`, que **no se reusa**. El frontend tiene una copia de `vieneDe` en `sigla.ts`, con los
mismos casos que la prueba de Java, para avisar antes de guardar de que las siglas cambiarán; cuáles
quedan no lo dice, porque el desempate solo lo sabe el servidor.

En la pantalla las siglas son **un cuadro de solo lectura**, sin borde de campo, con «Automáticas». Y la
edición del cliente y el alta de una sede pasan a **ventanas sobre la ficha del cliente**
—`VentanaEditarCliente` y `VentanaNuevaSede`, el mismo patrón que «Nuevo cliente»—, en dos bloques
numerados. Guardar la edición cierra la ventana y la ficha se refresca sola; guardar la sede lleva a su
ficha. El alta de sede dice a qué país se recortan las ciudades y cómo queda la dirección mientras se
escribe, en el formato de las fichas. Las rutas `/clientes/:id/editar` y `/clientes/:id/sedes/nueva`
se quedan.

## Los listados con recuadros, panel de filtros y altas en ventana (2026-12-06 a 2026-12-09)

Lo que entró en la rama `feat/frontend-changes` además de lo anotado arriba, todo pedido o aprobado por el
usuario sobre las maquetas del lienzo de diseño:

- **Clientes**: cuatro recuadros por situación —todos, con equipos fuera de servicio, sin servicio en un
  año, sin equipos—, un panel por ciudad y supervisor y «Nuevo cliente» en una ventana. **Lo filtra y lo
  cuenta el servidor** (`GET /clients/overview` con `idCiudad`, `idSupervisor` y `situacion`, y las
  `situaciones` contadas con los demás filtros); sin `equipment.read` la situación no se aplica ni se
  cuenta. Las columnas cortas de la tabla llevan ancho propio: con el automático, el aire caía entre
  ciudades y sedes.
- **Catálogo**: un panel de filtros por pieza que viaja al servidor —tecnología, verificación, protocolo,
  tipo, marca, fabricante, INVIMA, retirados— y las altas en una ventana. «Equipos del catálogo» pasa a
  llamarse «Tipo y marca»; la ruta se queda.
- **Órdenes**: recuadros «Todas», «Por hacer», «Sin ingeniero», «Por aprobar» y «Ejecutadas»; las anuladas,
  desde el panel. «Programar orden» en una ventana que anuncia el mantenimiento siguiente.
- **Reporte**: el encabezado de la hoja de vida y el informe en PDF en una ventana. El panel de lo que
  falta cuenta las lecturas con la regla del servidor: decía 100 % sin ninguna.
- **Equipos**: cliente y tipo se filtran con el buscador común en vez de desplegables.
- **Hoja de vida impresa**: la compra con cada dato etiquetado y sin el valor, y el cierre en una línea
  sin firmas.

El patrón de ventana es siempre el mismo: un envoltorio `Ventana*` con el fondo oscurecido, y dentro el
componente de la página con `enVentana`, que quita su título y cambia cancelar por un aviso. La ruta de
la página se conserva en todos los casos.

## Un correctivo no tiene periodicidad (2026-12-09, V69)

Decidido por el usuario: un correctivo es lo que se dañó y se arregla en el momento; no se repite, y darle
periodicidad no significa nada. Desde `V69` la base se la **prohíbe** y se la sigue **exigiendo** al
preventivo y a la calibración, que sí se repiten. El agregado hace lo mismo al programar (`WorkOrder.schedule`),
y la pantalla, al elegir correctivo, quita el campo y el «Próximo: …» y dice por qué.

- **A los que ya existían también**, decidido por el usuario: la migración dejó sin periodicidad los 604
  correctivos de desarrollo, casi todos de la carga del sistema anterior, que la ponía a todo. Los documentos
  congelados —el de la orden ejecutada y el informe de cada reporte cerrado— **no se tocan**: dicen lo que se
  imprimió y se entregó.
- **La carga de datos no cambia de versión**: `malphasos-carga/1` sigue pidiendo la periodicidad en toda orden y
  el escritor la descarta en un correctivo. El `carga.zip` de la migración real sigue valiendo tal cual.
- El resto ya lo toleraba: el resumen y el cronograma de la orden, el próximo servicio del informe y de la hoja
  de vida, el listado y la ficha de la orden trataban la periodicidad como opcional desde antes, porque el
  documento congelado la guarda como texto. La agenda deja de pintar la casilla vacía.

## La calibración de cualquier tipo de equipo, en una sola plantilla (2026-12-10, V70)

Decidido por el usuario el 2026-12-10, tras analizar siete hojas de cálculo de calibración de `raw/Calibraciones`.
Primer lote (de cinco) construido con los subagentes del proyecto; mergeado como `153904ac`, 27 commits.

- **Una solución genérica para todos los tipos, sin un módulo por tipo.** Un tipo nuevo es un dato —su
  plantilla— y no código. El documento se llama **«Informe de calibración»**, no «certificado»: el usuario
  lo decidió así.
- **Conformidad por aceptación simple**: conforme si |E| ≤ EMP; la U se imprime al lado, y los puntos donde
  |E| + U > EMP se marcan con `*`. El EMP vive en la plantilla del tipo, **por punto**.
- **La incertidumbre se calcula como pide la GUM**: desviación estándar de la muestra s, s/√n, la U del
  certificado del patrón entre su k, la resolución d/(2√3), todo sumado **en cuadratura**, y k = 2. **Las
  hojas de cálculo de antes multiplicaban las incertidumbres**: es la falla que la regla corrige. Las pipetas
  van por volumen directo, por ahora. (Skill `metrology-gum-uncertainty`.)
- **La plantilla es un agregado propio, `CalibrationTemplate`**, con la identidad del tipo y la tabla
  cabecera `plantilla_calibracion` con el método; no una colección de `EquipmentType`. El porqué es el de los
  protocolos y los patrones por verificación (`V60`): cambia por motivos distintos y no necesita al tipo para
  validarse. Una fila por tipo que alguna vez declaró una; **se calibra si tiene parámetros vigentes**.
- **Nivel de parámetro único por nombre, no por unidad**: el monitor tiene dos bloques en lpm (la frecuencia
  cardiaca por ECG y la del pulso por SpO2). Pruebas `EXACTITUD`, `POSICIONES` y `REPETIBILIDAD`, una de cada
  por parámetro, y la carga va en la de posiciones. Un punto es valor **o** posición (XOR), con EMP > 0 y la
  marca de EMP interpolado. `b_resolucion_en_cero` es un dato de la plantilla —la báscula cuenta la
  resolución dos veces— y no una regla escrita para la masa.
- **Con qué patrones**: `CalibrationParameterStandards`, que **espeja `V60`**: los únicos que un reporte
  puede usar en cada parámetro.
- **La incertidumbre del patrón vive dentro de `ReferenceStandard`** (`incertidumbre_patron`): una U por
  (patrón, unidad), con k ≥ 1, **que se borra al cambiar el número del certificado**, porque la U es la de
  ese certificado. MalphasOS no convierte unidades: se declara en la del parámetro donde el patrón se usa.
- **Persistencia con JDBC y no con JPA**, en un orden fijo —retirar, apartar, insertar o actualizar—, por los
  índices únicos parciales: un `INSERT` antes del `UPDATE` que retira chocaría (la trampa de Hibernate que ya
  recoge [[esquema-bd-malphasos]]).

**Reglas que entraron tras la revisión**: al menos una prueba por parámetro; cambiar la unidad, la carga o las
lecturas por punto **recrea la prueba y sus puntos**; cambiar la unidad de un parámetro **borra sus patrones
admitidos** (lo hace el servicio, por el agregado de patrones); un patrón retirado no declara incertidumbres; y
topes de tamaño —50 parámetros, 200 puntos, 3 pruebas, 100 patrones, 50 incertidumbres—, porque sin ellos una
petición puede pedir millones de filas.

**API**: `GET` y `PATCH /equipment-types/{id}/calibration-template`;
`GET /equipment-types/{id}/calibration-template/reference-standards`;
`PATCH /equipment-types/{id}/calibration-parameters/{idParametro}/reference-standards`;
`PATCH /reference-standards/{id}/uncertainties`; y `GET /reference-standards/{id}` gana `incertidumbres`. Nuevo
código `ERR_EQUIPMENT_026`, parámetro no encontrado. Las lecturas llevan `equipment.read` y las escrituras
`equipment.write`: es el catálogo.

> **Corregido el 2026-12-15 (`V75`)**: los dos `PATCH` por tipo de esta lista —`/equipment-types/{id}/calibration-template` y
> `/equipment-types/{id}/calibration-parameters/…`— **salieron del API**, y la plantilla ya no «tiene la identidad del tipo»: tiene la suya y los
> tipos se le asocian. Los dos `GET` por tipo se conservan. Ver «Calibraciones compartidas y con familia».

**Cómo se construyó**: el primer lote hecho con los siete subagentes del proyecto (arquitecto, constructor,
y tres revisores en paralelo, con dos rondas de revisión). La revisión destapó un defecto previo:
`OpenApiContractDumpTest` escribía los contratos en el árbol principal cuando corría desde un worktree; se
arregló con `Files.exists`.

**Medido el 2026-12-10**: la batería completa del backend, **2263** `testcase`, cero fallos, sobre la punta de
la rama; `V70` aplicada en la base de desarrollo, Flyway en 70.

**Pendiente, en cuatro lotes más** (el 2 se construyó ese mismo día: ver la sección siguiente): el 2, las lecturas dentro del JSON del contenido del reporte y el cálculo
GUM; el 3, las pantallas —el editor de la plantilla en el catálogo y la captura de lecturas, con maquetas en
el artefacto de las maquetas, páginas «Catálogo» y «Captura»—; el 4, el PDF; el 5, sembrar los tipos. Ver
[[hoja-de-ruta-producto]].

## Las lecturas y el cálculo de la calibración, dentro del reporte (2026-12-10, lote 2, sin migración)

Lote 2 de los cinco de la calibración, construido y mergeado el 2026-12-10 como `2869ee15` (33 commits, de
`15101b4a` a `cde7755c`, sobre `1ec4bf77`). **No hay migración: la base sigue en `V70`.** Lo diseñó `architect`
(D1 a D11), el usuario contestó tres preguntas tras la revisión (U1 a U3), y lo construyeron `backend-builder`,
`qa-tester`, `code-reviewer` y `security-reviewer`. El lote deja el cálculo hecho y probado en el servidor;
**faltan la captura en pantalla, el cálculo con un patrón por punto (más abajo) y el PDF**. (**Hecho el 2026-12-11** el cálculo contra la lectura del patrón en cada punto, con `V71`: ver «Los puntos libres». Faltan la captura y el PDF. **La captura se construyó el 2026-12-11**: ver «La captura de la calibración en el reporte». Falta el PDF.)

### Dónde viven las lecturas

- **Dentro del reporte, no en tablas.** `t_contenido` pasa a la **versión 2**: la lee la 1 y la 2, **escribe
  siempre la 2** y no rellena nada —una fila de la 1 se lee igual, sin la sección, y se reescribe como 2 la
  próxima vez que se guarde—. Añade un bloque `calibracion` con las condiciones (temperatura y humedad al
  principio y al final, y la presión) y, por parámetro de la plantilla: su unidad, la resolución del equipo, los
  patrones copiados y los puntos con sus lecturas. Un reporte que no calibra no lleva el bloque (nulo).
- **`t_documento` pasa a la versión 3**: al cerrar congela la plantilla del tipo tal como estaba —método,
  parámetros, pruebas, puntos con su EMP—, la regla de decisión `ACEPTACION_SIMPLE` y la forma de calcular
  `GUM-1`. Lo medido no va ahí: está en el contenido. Los documentos de la 1 y la 2 se leen igual.
  (**Corregido el 2026-12-11**: el documento que escribe hoy el cierre es de la **versión 4**, que además
  congela lo calculado: ver «Congelar los resultados al cerrar». La 3 se sigue leyendo. Decía «versión 3» como la
  que se escribe, cierto hasta ese día.)
- **Nada calculado se guarda**: ni el error, ni la desviación, ni la incertidumbre, ni la conformidad. Se
  recalculan cada vez que se pide la vista o el informe con el mismo resultado, así que no hay un valor que
  pueda quedar viejo. (**Corregido el 2026-12-11, decidido por el usuario: «congelar al cerrar».** Vale solo
  **mientras el reporte es borrador**; al cerrarse, lo calculado ese día se congela en `t_documento` y un informe
  cerrado no vuelve a calcularse. Decía «nada calculado se guarda» sin más, cierto hasta ese día.) **No se añade ningún `CHECK` sobre el bloque `calibracion`** (D10, decidido el mismo
  día): la forma la valida el agregado, y el `CHECK` que ya existe sobre el documento solo mira la versión y los
  tres arreglos de `V59`. (El `V71` que se menciona más abajo es otra cosa: los puntos sin valor nominal. **Desde el 2026-12-11** el punto del bloque admite además una clave `lecturaPatron` opcional, sin cambiar la versión: ver «Los puntos libres».)

### El cálculo: `GumCalculator`

Función pura, en `BigDecimal` con 20 cifras significativas y `HALF_EVEN`. Error `E = x̄ − p`; desviación
estándar de la muestra `s` (solo con dos o más lecturas); incertidumbre de repetibilidad `s/√n`, del patrón
`U/k`, de la resolución `d/(2√3)` —dos veces en el parámetro que cuenta la resolución del cero, como la
báscula—, todas **en cuadratura**; `U = 2·uc` (k = 2). **La conformidad es exacta y no pasa por la media**:
la media de tres lecturas es una división que no termina, y en el borde del EMP redondearla cambia la decisión;
se decide con `|Σx − n·p| ≤ n·EMP`. **`marcado`** = conforme y `|E| + U > EMP`: el punto que la aceptación
simple deja pasar y la banda de guarda no. **Un punto no conforme no se marca** —ya está fuera—; la primera
versión lo marcaba también y la revisión lo encontró (`1ff37809`).

### Cuándo un reporte es de calibración: `CalibrationEligibility`

Una sola regla para el servicio de reportes, el de calibración, el reparto de los patrones de la orden, el
compositor del informe y la marca `calibracion` de la respuesta: **un borrador de una orden de `CALIBRACION`
cuyo tipo de equipo tiene plantilla declarada es una calibración desde que existe**, sin que el ingeniero
escriba nada primero. Desde entonces **escribir lecturas o elegir patrones de verificación se rechaza con 409,
`ERR_SERVICE_REPORT_012`**. Dos excepciones para no perder datos: un reporte que ya tiene su sección lo es
siempre, y uno **con lecturas o patrones de verificación de antes** sigue el flujo viejo. Uno cerrado solo lo
es si tiene su sección; lo demás lo dice su documento congelado. Antes cada pieza lo decidía por su cuenta, y
fue el fallo que la segunda ronda de revisión encontró: se podían escribir lecturas de verificación en un
reporte que iba a ser de calibración (`90bea44d`).

### Decisiones del 2026-12-10

**D1 — El patrón copia su ficha, su U y su k al elegirlo.** **Excepción deliberada a `V51`** («una sola fuente
para cada momento»: mientras es borrador, el catálogo; al cerrar, `t_documento`). Se copian porque **la U que el
ingeniero ve tiene que ser la que se firma** y porque renovar el certificado en el catálogo **borra la U** del
patrón (`V70`): un reporte que se está llenando se quedaría sin el dato con el que ya midió. Elegirlo otra vez
refresca la copia. La copia lleva su unidad (`idUnidad`): si la plantilla cambia la unidad del parámetro, la
copia queda en otra y **no entra al presupuesto** —una U en kPa metida en un presupuesto en mmHg era el defecto
más serio de la revisión— y hay que elegir el patrón otra vez. (Esta decisión del usuario, U1, confirmó la
excepción tras la revisión.)

**D2 — Si la plantilla cambia, las lecturas viejas bloquean el cierre.** Un parámetro cuyo registro es de una
versión de la plantilla que ya no existe —otra unidad, un punto que ya no está, una lectura más allá de las
que su prueba declara— es **obsoleto**: no se calcula nada sobre él y no se cierra hasta que el ingeniero vuelva
a enviarlo, porque calcular sobre un punto ajeno diría algo falso en un informe firmado.

**D3 — Decide la mayor `U/k` de los patrones del parámetro, para todos sus puntos** (con empate, el
identificador más bajo). **U2: se quitó el patrón por punto** que la primera versión dejaba elegir: permitía
escoger el más favorable, que es justo lo que la regla prohíbe (`5c6b6805`).

**D4 — Cuatro condiciones, obligatorias; la presión, opcional.** Temperatura inicial y final, humedad inicial
y final. La humedad está entre 0 y 100 %HR.

**D5 — Exactitud y posiciones también llevan U y la marca**, no solo la repetibilidad. Con una sola lectura se
combinan el patrón y la resolución.

**D6 — Cómo se imprime**: la `U` a dos cifras significativas **redondeada hacia arriba** —nunca se promete menos
incertidumbre de la que hay—; la media y el error, con los decimales de la `U`; la desviación a dos cifras. La
conformidad se decidió antes, con lo sin redondear. Nunca con notación de exponente: redondear 123 a dos cifras
daba `1.2E+2`, y se lleva a escala cero.
(**Corregido el 2026-12-11**: «con los decimales de la `U`» valía solo cuando la `U` tiene decimales, y la media y
el error se redondeaban `HALF_EVEN`. Desde ese día van a **la posición de la última cifra significativa de la
`U`**, también a la izquierda de la coma, y con la mitad alejándose del cero, como Excel; el número impreso ya no
viaja como número sino como texto. Ver «Lo que la calibración imprime, como texto», al final.)

**D7 — Un punto no conforme prohíbe `OPERATIVO`.** El resultado tiene que ser con restricciones o fuera de
servicio, y la vista lo dice entre lo que falta, de modo que «completo» es lo que el cierre acepta.

**D8 — La resolución anterior solo se sugiere.** La vista ofrece la del último reporte cerrado del equipo para
ese parámetro; el ingeniero la escribe, no se rellena sola.

**D9 — Sin tag ni despliegue hasta que exista el PDF de calibración.** Una calibración cerrada antes guardaría
un PDF sin sus datos. Lo decidió el usuario.

**D11 — Los patrones de calibración se admiten en una orden solo si es de `CALIBRACION`.** En un preventivo no
hay parámetro al que repartirlos. La orden reparte los de los parámetros de la plantilla a los reportes de
calibración: activos, con el certificado vigente hoy y con una U **en la unidad del parámetro**.

**U3 — `FUERA_DE_SERVICIO` exime de las lecturas y de la resolución** —a un equipo que no enciende no se le
puede leer nada—, **pero no de las cuatro condiciones ni de un patrón vigente por parámetro** y en su unidad.

### API

`GET /reports/{id}/calibration` (vista con los resultados, `report.read`); `PATCH …/conditions`;
`PATCH …/parameters/{idParametro}` (resolución y lecturas del parámetro); `POST` y `DELETE`
`…/parameters/{idParametro}/reference-standards[/{idEquipoPatron}]` (`report.write`). Las respuestas de reporte
ganan la marca `calibracion`. Códigos nuevos: `ERR_SERVICE_REPORT_012` (el reporte no admite una calibración,
409), `013` (el parámetro no es de la plantilla) y `014` (la unidad de un parámetro ya no existe en el
catálogo, 404; sin él la vista respondía 500).

### El reloj de la empresa

Un bean `Clock` en `app.time-zone` (`America/Bogota`). **El cierre de un reporte, la firma de quien recibe y la
aprobación de una orden se sellan con él.** Antes tomaban la hora de la máquina virtual, que en producción es
UTC: una firma a las diez de la noche en Bogotá se imprimía con la fecha del día siguiente. Los certificados se
juzgan contra el día del reloj de la aplicación en un borrador y **contra el del cierre en uno cerrado**
—la revisión encontró uno cerrado juzgado contra hoy—. Ambos `docker-compose` llevan `TZ: America/Bogota` en el
contenedor de la aplicación, para que lo que aún pida la hora sin reloj —los registros— tampoco la tome de UTC.

### La seguridad: `SaneDecimal`

**Un hueco que ya estaba en `main`**: un decimal como `1e-100000000` son doce caracteres, pero normalizarlo a
seis decimales con `setScale` es dividirlo entre una potencia de diez de cien millones de cifras, y un valor
tardaba segundos —según lo que midió la revisión de seguridad— en ocupar un hilo y la memoria. Valía para **las
lecturas de verificación que ya existían**, no solo para las de la calibración. `SaneDecimal` rechaza toda
escala mayor que 18 en un sentido o en otro **antes de hacer ninguna cuenta** (dieciocho da holgura de sobra:
ningún campo pide más de seis decimales); se llama desde los normalizadores de las lecturas, las condiciones y
la resolución de la calibración, las lecturas de verificación, los puntos y la tolerancia de un tipo, la ficha
técnica, la incertidumbre de un patrón y la plantilla de calibración, y la restricción `SaneScale` lo rechaza
en la puerta con un 400. Cerrado el mismo día que se encontró; ver [[deuda-tecnica-y-riesgos]].

### Otros arreglos del lote

- `GET /reports` pedía el catálogo de cada reporte por separado y leía la orden y la plantilla de cada
  borrador: cuarenta reportes eran cuarenta lecturas de la orden. Ahora **los catálogos se calculan una vez por
  orden** (`catalogsOf`), y una unidad que faltaba ya no deja la lista entera en un 404.
- Una unidad de parámetro que ya no existe es un 404 con su código, no un 500.

### Cómo se construyó

Los cinco subagentes del proyecto, con **tres rondas de revisión**. Encontraron: la unidad que cambia en la
plantilla y deja una U en kPa dentro de un presupuesto en mmHg, la marca en puntos no conformes, la escritura de
lecturas de verificación en un reporte de calibración, un reporte cerrado juzgado contra el día de hoy y el
decimal que agota el procesador. **Medido el 2026-12-10 por el orquestador**: **2528** `<testcase`, cero
fallos, sobre `cde7755c` (`2263` tras el lote 1 el mismo día). Esta pasada de wiki no recontó la batería.

### Lo que falta, y es más de lo planeado

- ~~**`V71`: puntos libres, sin valor nominal.**~~ **Hecho el 2026-12-11**; ver la sección siguiente. El texto de
  entonces decía que el error era `lectura − valor nominal de la plantilla`, correcto cuando el patrón genera el
  valor (una masa de 100 g) y **falso en una calibración por comparación** —un termohigrómetro, una pipeta contra
  una balanza—, y que «hasta que entre, una calibración por comparación calcula un error sin sentido». **Dejó de
  ser cierto con `V71`** (mergeada como `ca08e121`), pero solo se puede declarar un punto libre por el API: el
  editor del catálogo con el nominal opcional está en `feat/calibration-catalog-screens`, sin mergear.
  (**Corregido el 2026-12-11 por la tarde**: esa rama entró por `0723511a`; ver «El editor de la plantilla de
  calibración en el catálogo».)
- La captura de lecturas en pantalla (lote 3, con su maqueta) —**hecha el 2026-12-11**, ver «La captura de la calibración en el reporte»— y el PDF del informe de calibración (lote 4), que sigue sin construirse. (**Corregido el 2026-12-11 por la tarde**: el PDF se construyó ese día, ver «El informe de calibración (lote 4)».)
  Sembrar la plantilla de cada tipo es el lote 5. Ver [[hoja-de-ruta-producto]].

## Los puntos libres: una calibración por comparación (2026-12-11, V71)

Decidido por el usuario el 2026-12-10 —la señaló la revisión de código del lote 2—; construido con los
subagentes del proyecto (construcción, pruebas y revisión) y mergeado el 2026-12-11 como `ca08e121`, 13 commits
de `ee5a03a0` a `44e7cb2a`, sobre `bef54b04`.

**El problema.** El lote 2 calculaba el error de cada punto contra su valor nominal. Eso vale cuando el patrón
**genera** el valor —un simulador, unas pesas, el volumen de una pipeta—. En una calibración **por comparación**
—termohigrómetro, termómetro de nevera, infrarrojo— nadie fija una temperatura: el ingeniero pone el equipo junto
al patrón y lee los dos con la condición del momento; el error es `lectura del equipo − lectura del patrón` y el
nominal no entra en ninguna cuenta. Un termohigrómetro que marca 20,5 °C junto a un patrón que marca 19,4 °C
habría salido con el error contra «18 °C».

**Las cinco decisiones del usuario (2026-12-10):**

1. **Una lectura del patrón por punto** (`lecturaPatron`), **no una por cada lectura del equipo.** Un punto de
   repetibilidad con cinco lecturas del equipo compara las cinco contra la misma lectura del patrón.
   **(Corregida el 2026-12-16 por la tarde, por decisión del usuario, solo para la repetibilidad de un punto libre: ahí el patrón se lee
   en cada toma, y la de «una por punto» sigue valiendo en la exactitud. Ver «El patrón en cada toma…», abajo. **Y vuelta a su sitio esa misma noche, también por decisión del usuario**: «una por punto»
   vale **otra vez en todo punto libre, repetibilidad incluida**, y el patrón en cada toma se quitó del código; ver «El patrón se lee una vez por punto…», al final de esta nota.)**
2. **Solo en un punto libre.** Un punto con nominal compara contra su nominal; uno de posiciones, contra la carga
   de la prueba. `lecturaPatron` en cualquiera de los dos se rechaza con **400 `ERR_SERVICE_REPORT_002`**, con el
   porqué en el mensaje.
3. **Los puntos libres se distinguen por su orden en pantalla (X1, X2…), pero su identidad al volver a
   declarar la plantilla es la de cualquier punto: valor, posición, EMP y marca de interpolado.** Dos puntos libres
   con el mismo EMP son **intercambiables**, y sus identificadores se reparten en el orden en que llegan: aceptado
   porque lo que importa es el EMP de cada uno y no cuál es cuál.
4. **El presupuesto de incertidumbre no cambia.** No entra un término por la resolución del propio patrón, y
   **queda anotado como candidato para después**, junto con la uniformidad del medio —la cámara o la nevera donde
   se comparan equipo y patrón—, que en un termohigrómetro suele ser el término dominante. No es deuda registrada:
   es una mejora del cálculo que el usuario aún no pidió.
5. **Las pantallas del catálogo se revisan una vez**, ya con el nominal opcional, y no dos.

**Qué cambió, y dónde.**

- **Esquema** (`V71`): `CHK_punto_calibracion_valor_o_posicion` se sustituye por
  `CHK_punto_calibracion_posicion_sin_valor`, un `CASE` —no un `OR`, porque un `CHECK` pasa con `NULL`—, y se
  comentan la tabla y las dos columnas. **Ninguna tabla, columna ni índice nuevos, y ningún dato se toca**: la
  restricción solo afloja la de `V70`. Ver [[esquema-bd-malphasos]].
- **`equipment`**: `CalibrationTemplate` acepta un punto sin valor en exactitud y repetibilidad; una posición
  sigue pidiendo su nombre y sin valor. Libres y con nominal caben en la misma prueba.
- **`report`**: `PointRecord(idPunto, lecturaPatron, lecturas)` —al menos una de las dos; la lectura se
  normaliza y **puede ser negativa**—. `t_contenido` **sigue en la versión 2** con una clave `lecturaPatron`
  opcional por punto, y `t_documento` **sigue en la 3**: el valor de un punto congelado puede ser nulo. La
  referencia del error la decide `CalibrationEvaluator`: libre → `lecturaPatron`, posiciones → la carga, el resto
  → el nominal. **Un punto es `completo` si tiene las N lecturas y una referencia**; lo que falta se dice
  «falta la lectura del patrón en K puntos libres», y `FUERA_DE_SERVICIO` lo exime (U3 del lote 2). **Una cuarta
  causa de parámetro obsoleto**, defensiva: una `lecturaPatron` en un punto que ya no la admite, porque la
  plantilla cambió. **Un solo predicado** —`CalibrationSnapshot.Test#admiteLecturaPatron`— lo usan la evaluación y
  el registro de lecturas, para que la regla no se diga dos veces.
- **API**: `PATCH /reports/{id}/calibration/parameters/{idParametro}`: cada punto gana `lecturaPatron`
  (`@SaneScale`) y `lecturas` pasa a ser opcional; el `GET` devuelve `lecturaPatron` y `referencia` —contra qué se
  calculó el error— en cada punto. **Ningún endpoint, autoridad, código de error, puerto ni evento nuevo.**
- **Excepción a `V51`, ya documentada en el lote 2, que aquí se mantiene**: la lectura del patrón es del reporte y
  no del catálogo, como las del equipo.

**Verificado.** **2579** `<testcase` sobre `44e7cb2a`, cero fallos, medidos por el agente que limpió la rama
(**2528** sobre `cde7755c` el 2026-12-10); esta pasada de wiki no los recontó. `qa-tester` mató 26 de 26
mutaciones y añadió 8 pruebas; la revisión no encontró ningún error. Aplicada en la base de desarrollo el
2026-12-11: Flyway de 70 a 71 en 0,021 s, `reporte_servicio` (7552) y `orden_trabajo` (2812) sin cambio,
`punto_calibracion` con 0 filas y sus tres `CHECK` ahora `_emp`, `_orden` y `_posicion_sin_valor`.

**Lo que no está.** Las pantallas del catálogo con el nominal opcional están en `feat/calibration-catalog-screens`,
**sin mergear**: hasta que entre, un punto libre se declara por el API. (**Corregido el 2026-12-11 por la tarde**: entró por `0723511a`.) Tampoco hay pantalla de captura de
lecturas ni PDF. (**Corregido el 2026-12-11**: la pantalla de captura entró ese mismo día por `ba77c2ca`; el
editor del catálogo y el PDF siguen sin estar en `main`.) **Sigue sin haber tag ni despliegue hasta el PDF** (D9). Ver [[hoja-de-ruta-producto]] y
[[dominio-reporte-servicio]].

## Como mucho dos correos del cliente en los documentos (2026-12-11, V72)

Decidido por el usuario el 2026-12-11: «en los reportes de servicio y en el informe, máximo pueden aparecer 2
correos electrónicos». Mergeado ese día como `e3ea4bbf` (17 commits, de `754761bd` a `f1588822`, sobre `76e855ed`).
Migración `V72__client_email_order.sql`; el diseño de la tabla está en [[esquema-bd-malphasos]].

**Las decisiones del usuario, el 2026-12-11:**

1. **Los dos primeros registrados, y nadie los elige.** No hay casilla «sale en los documentos»: son los dos
   primeros correos **vigentes** por orden de registro, y si se retira uno, sube el siguiente. Un cliente puede
   seguir teniendo más —en desarrollo hay tres con 4, 7 y 10—; el tope es de lo que se imprime, no de lo que se
   guarda, y por eso no va en el esquema.
2. **También el informe ya cerrado se recorta al mostrarse** («También se recortan»). Un informe cerrado antes de
   `V72` congeló todos los correos que el cliente tenía ese día —en desarrollo, **1496** de **7527** congelaron
   más de dos, con un máximo de 10—; al imprimirlo de nuevo salen los dos primeros de lo que congeló.
3. **La hoja de vida lleva los mismos dos.**

**El usuario aceptó a sabiendas romper una idea del informe que se congela al cerrar** (`V37` y `V51`, ver
[[dominio-reporte-servicio]]): que un informe cerrado imprime exactamente lo que se congeló. Sigue siendo cierto de lo que se **guarda** —`t_documento` no se reescribe—, y deja
de serlo de lo que se **muestra**. Por eso tiene vuelta atrás: quitar el recorte devuelve los correos de cada
documento tal como se congelaron, sin migrar nada.

**Cómo está hecho, y por qué así.**

- **Un solo sitio para el número**: `DocumentEmails.MAXIMO = 2`, en `client/domain`. De ahí lo toman los tres
  usos: `Client.documentEmails()` —los dos primeros vigentes por posición—, que usa `LifeSheetService` y de la que
  salen **también** el informe que se compone al pedirlo, lo que se congela al cerrarlo y el historial de la carga
  de datos; y `ReportDocument.Cliente.correosVisibles()`, que recorta lo ya congelado.
- **Se recorta al exponer, no al leer.** El constructor de `ReportDocument.Cliente` **no** recorta: corre también
  al leer el documento de la base, y el adaptador de persistencia lo vuelve a escribir en cada guardado —la firma
  de quien recibe llega después de cerrar—, de modo que recortar al leer **reescribiría en silencio los informes
  cerrados**. `correosVisibles()` no empieza por `get`, para que Jackson no lo guarde con el documento. Lo usan
  `ReportSheetComposer` y `ReportDocumentResponse`.
- **El PDF guardado se regenera solo**: su clave es el hash del HTML, y el HTML cambia al recortar.
- **El API de cliente trae las dos cosas**: `correos` —**todos**, también los retirados, en orden de registro— y
  `correosEnDocumentos`, los identificadores de los que salen. Así la ficha no cuenta posiciones por su cuenta y
  no puede contradecir a los documentos si la regla cambia.
- **La ficha del cliente**: oculta los correos y teléfonos retirados —el servidor los devolvía y la ficha los
  pintaba con su «Quitar», de modo que un contacto quitado seguía a la vista y quitarlo otra vez no hacía nada—,
  pone **en negrita** los dos que salen —por peso y no por color, como manda el manual de marca—, los dice también
  en palabras para quien no ve la negrita («(sale en los documentos)», oculto salvo para lectores de pantalla), y
  escribe una frase: «Los dos primeros correos activos salen en los reportes de servicio, los informes y las hojas
  de vida.»
- **El formato de carga no cambia de forma** (`malphasos-carga/1`): el cargador ya añadía los correos en el orden
  del archivo. La descripción del campo y la guía dicen ahora que **el orden importa**: los dos primeros son los
  que se imprimen, y el que deba salir va primero.
- **El relleno de las filas que ya estaban** es la parte delicada y está en el esquema: la posición que cada correo
  ya tenía impresa en el último informe cerrado que congeló alguno. La primera versión usaba solo `ctid` como
  respaldo y no distinguía un informe con la lista vacía; la corrigieron `be5caeca` —orden por transacción y salto
  de las listas vacías— y `99046f4f` —la posición nunca se actualiza—. **543** informes de
  desarrollo congelaron la lista vacía.

**Lo que falta, decidido por el usuario y por hacer.** Qué dos correos deben salir en los **tres clientes que
tienen más de dos**: lo dirá el usuario y se arregla **en el archivo de carga**, no en el código. Esta nota no
nombra ni a los clientes ni a los correos.

**Verificado.** Aplicada en la base de desarrollo el 2026-12-11 sin tocar un solo documento congelado (`md5` de los
7527 idéntico antes y después, y 0 de 99 correos que cambien de sitio con el relleno final), ver
[[esquema-bd-malphasos]]. **Frontend: 1253** pruebas medidas por el orquestador sobre `f1588822`, la punta
de la rama, y no recontadas sobre `main` por esta pasada. Las de backend, abajo.

## Lo que la calibración imprime, como texto (2026-12-11, sin migración)

Mergeado el 2026-12-11 como `5cb00645` (11 commits, de `908a5eca` a `1224bae4`, sobre `76e855ed`), **sin
migración**: la base sigue en `V72` por el otro merge del día. **No lo ve ninguna pantalla todavía**: la de
captura de lecturas está en `feat/calibration-capture-screen`, sin mergear, y el PDF no existe. (**Corregido el
2026-12-11, unas horas después**: la captura entró por `ba77c2ca` y pinta justo esos textos, sin calcular
nada; el PDF sigue sin existir.)

**Decidido por el usuario el 2026-12-11:**

1. **«Como Excel en todo.»** La media y el error se redondean con la mitad **alejándose del cero** (`HALF_UP`),
   que es como redondeaban las hojas con que la empresa calibraba y con las que el ingeniero compara: 20,485 se
   imprime 20,49 y −0,025, −0,03. Para una `U` grande, **«como la GUM»**: 7.2.6.
2. **La posición del redondeo es la de la última cifra significativa de la `U`**, también a la izquierda de la
   coma: con `U` = 130 la media 1234,5 se imprime **1230** («1230 ± 130»); con una `U` de 99,6 —que a dos cifras
   hacia arriba es 100, con su última cifra en las decenas— la media va a decenas. La desviación guarda su regla:
   dos cifras significativas.
3. **La `s` se muestra siempre con dos cifras significativas**, completadas con ceros: una `s` exacta de 0,1 se
   imprime 0,10 y una de 0,02, 0,020. Una `s` de cero toma los decimales de la `U` del punto (con `U` = 0,31,
   0,00) o «0» si la `U` no tiene decimales. La `U` también se completa: 0,3 se imprime 0,30.
4. **Lo impreso viaja como texto** (`CalibrationResponse.Printed`, cuatro `String` con `toPlainString()`): un
   número JSON pierde los ceros de la derecha —0,10 llega como 0.1— y la pantalla enseñaría una cifra distinta de
   la que se firma. **Nunca con exponente**: una `U` de 0,00000058 es `5.8E-7` en `toString()` y 0.00000058 en
   `toPlainString()`. **El signo**: el texto lleva un «-» ASCII en los negativos y **nada** en los positivos; la
   pantalla y el PDF futuro cambian el punto por coma y componen «+» en el error, «−» tipográfico (U+2212) en los
   negativos y «±» antes de la `U`. **La pantalla no calcula ni redondea nada**: pinta lo que el servidor dice. Un
   error que redondea a cero sale sin signo, porque `BigDecimal` no tiene cero negativo.

**Lo que no cambia**: las cuentas intermedias siguen en `BigDecimal` de 20 cifras con `HALF_EVEN`, y la conformidad
se decide con lo sin redondear. El redondeo es solo de lo que se imprime. **Es un cambio de contrato**: los cuatro
campos de `CalibrationPrinted` pasan de número a cadena; ninguna pantalla los usaba, de modo que no rompe nada
construido.

**Dos arreglos del mismo merge, también del 2026-12-11:**

- **`resolucion` vuelve a ser obligatoria en el `PATCH` de un parámetro** (`@NotNull`, y el agregado la exige), y
  **`puntos` pasa a opcional**: ausente o vacío, **se borran todas las lecturas del parámetro, también las del
  patrón, y quedan la resolución y los patrones**. Es como el ingeniero anota la resolución antes de medir y como
  vacía una tabla que tomó mal. El servicio y el agregado rechazaban antes un parámetro sin lecturas.
- **Un punto o una lectura nulos dentro de la lista son un 400**, con el nombre del campo: eran un 500.

**Otras decisiones del usuario sobre la calibración, del mismo día:**

- **«Firmar» y «cerrar» siguen separados**, con un aviso cuando el recibido no está firmado. **Decidido; su pantalla
  está en la rama `feat/calibration-capture-screen`, sin mergear.** No hay nada del aviso en `main`. (**Corregido
  el 2026-12-11, unas horas después**: la ventana de cierre con el aviso de que nadie ha firmado entró por
  `ba77c2ca`.)
- **Las pesas apiladas, a decidir más adelante.** Un punto de calibración de una balanza ensayado con varias pesas
  apiladas: hoy la plantilla trae **un** nominal o carga por punto y las `U` de los patrones **no se combinan por
  pesa apilada**. Se anotó como **deuda abierta** (en la lista de decisiones de ese día se llamó D3; no es la D3 del
  lote 2, que trata de la mayor `U/k`): ver [[deuda-tecnica-y-riesgos]].

**Verificado.** **2656** `<testcase` en **220** archivos XML de Surefire, cero fallos, medidos por el orquestador
sobre el merge de las dos ramas **antes** de confirmar `5cb00645`; esta pasada no los recontó (correr la batería
exige Testcontainers y no se tocó Docker más que para leer). La cifra anterior, **2579**, era de `44e7cb2a`.

## Los patrones de una orden de calibración dicen a qué parámetro llegan (2026-12-11, sin migración)

Mergeado el 2026-12-11 como `4eededf8` (16 commits, de `7f4d2a27` a `de0d9f88`, sobre `53368458`). **Sin
migración**: la base sigue en `V72`; ningún archivo de `db/migration` entra en el diff `53368458..ba77c2ca`
(comprobado). Cambia la respuesta de los patrones de la orden, `GET /work-orders/{id}/reference-standards` y el
`PATCH /work-orders/{id}/equipment-types/{idTipo}/reference-standards`, sin endpoint, autoridad ni código de
error nuevos.

**Decidido por el usuario el 2026-12-11: la elección sigue siendo POR TIPO DE EQUIPO**, no por parámetro. La
pantalla de patrones de una orden de calibración no podía decir a qué parámetro de la plantilla llega cada
patrón —el ingeniero veía una lista plana con los de verificación y los de calibración mezclados—, y la
respuesta lo dice ahora sin cambiar dónde se elige: cada tipo trae `parametros`, una lista de
`{idParametro, nombre, idUnidad, unidad, admitidos}` en el orden de la plantilla, con la unidad y los patrones
que el catálogo admite para ese parámetro. **Es una lectura, no una elección**: un patrón se asigna al tipo y el
reparto lo lleva a los parámetros que alcanza. Vacía salvo en una orden de `CALIBRACION` cuyo tipo tiene la
plantilla declarada, que es la regla con la que `CalibrationEligibility` decide que un borrador nuevo es de
calibración; **no se reutiliza aquella porque vive en `report`**, y `work-order` no puede leerlo. El `PATCH`
responde lo mismo que el `GET` para ese tipo: `offerFor` sustituye a `admittedFor` y devuelve lo admitido y los
parámetros en una sola lectura.

**Lo que llega a un parámetro es una sola regla, y vive en el patrón.** Que un patrón llegue a un parámetro
—activo, con el certificado vigente ese día y con la incertidumbre declarada en la unidad del parámetro— lo
decidía solo el reparto de la orden, en `report`. La orden necesitaba la misma pregunta para decidir si pone
sola el único patrón de un tipo, y `work-order` no puede leer `report`, que depende de él: la regla pasó a
**`ReferenceStandard.incertidumbreParaCalibrarEl(día, idUnidad)`**, en `equipment`, de donde dependen los dos.
Así no se escribe una tercera vez; `CalibrationStandardCopies` y el reparto la usan sin copia propia.

**El único patrón que la orden pone sola, corregido.** Ver la nota del 2026-12-11 en «La orden, también ese día
(tanda 3)». En un tipo que se calibra en la orden solo cuentan los patrones que llegan a algún parámetro; los
mantenimientos y los tipos sin plantilla siguen con la regla de antes y no consultan la plantilla.

**La orden y el reparto usan el reloj de la aplicación.** El catálogo de patrones de la orden y el reparto se
construían su propio reloj con `app.time-zone`, y por eso ninguna prueba de integración podía fijar el día con
que se decide si un certificado está vigente. Ahora reciben el bean `Clock` por constructor, el mismo del cierre
del reporte y la calibración (ver «El reloj de la empresa»); la zona es la misma y nada cambia en marcha, y una
prueba comprueba que los dos tienen el bean.

**Se lee menos.** Para pintar los patrones de una orden, un tipo que se calibra leía su plantilla tres veces y
los patrones de sus parámetros dos. `WorkOrderStandardsCatalog.offer` lee el tipo, la plantilla y los patrones
una vez y saca de ahí las dos partes —`CatalogOffer`, lo que el catálogo ofrece, y lo que la orden lleva—;
`CalibrationParameterStandardsService.standardsOfTemplate` pide los patrones a partir de una plantilla ya leída.
Una prueba compara lo ofrecido con lo que se acepta al asignar (`admitted`) y otra cuenta las lecturas de una
orden con dos tipos que se calibran, vista fallar con la lectura doble.

**Decisiones del usuario para la pantalla de la orden, 2026-12-11:**

1. **Se muestran también los patrones no elegibles, con su razón**, y también en un mantenimiento: el ingeniero
   ve por qué un patrón no está disponible —vencido, sin `U` en la unidad del parámetro, retirado— en vez de no
   verlo.
2. **Si un patrón se arregla después en el catálogo, el ingeniero lo vuelve a elegir**: **no hay botón de
   «repartir otra vez»**. Es la regla de siempre —cambiar los patrones de la orden llega a los borradores—; lo
   que se descarta es un camino aparte que repartiera sin que el ingeniero tocara la lista.

**La pantalla de la orden NO está construida.** Su maqueta es la página «Orden» del lienzo «Informe de
calibración»; lo de arriba es el contrato sobre el que se construirá. (**Corregido el 2026-12-14**: se construyó
ese día, mergeada por `bbd131ea`; ver «La pantalla de los patrones de una orden de calibración», al final.)

**Verificado.** Dos mutaciones sobrevivían a las pruebas hasta que se añadieron casos: contar los patrones de un
parámetro que ya no está en la plantilla —una guarda defensiva, porque el puerto real ya filtra los retirados— y
tomar el día en UTC en vez del de Bogotá, que pone un patrón un día de más o de menos desde las siete de la
noche. Hay además pruebas contra PostgreSQL de que el enlace de un parámetro retirado sigue en
`patron_parametro_calibracion` y no cuenta, de que una orden fuera del alcance responde 404 sin revelar sus
parámetros, y las dos rutas están en la prueba de seguridad por grupo del realm: leerlas es `work-order.read`
—también la cuenta de un cliente— y fijarlas, `work-order.write`. El contrato `work-order.json` se regeneró con
la lista de parámetros y su esquema `WorkOrderStandardsParameterResponse`.

**Deuda abierta por este merge**, en [[deuda-tecnica-y-riesgos]]: un patrón admitido **solo para verificar**
sigue ofreciéndose y aceptándose en un tipo que se calibra, y nunca llega a un reporte de calibración; y el
`PATCH` lee la plantilla dos veces.

## Congelar los resultados al cerrar (2026-12-11, sin migración)

Mergeado el 2026-12-11 como `75dbc990` (17 commits, de `60394aaf` a `194a2bdc`, sobre `4eededf8`). **Decidido por
el usuario el 2026-12-11: «congelar al cerrar».** Un informe de calibración cerrado no vuelve a calcular sus
resultados, porque el cálculo va a cambiar —la resolución del propio patrón, la uniformidad del medio, las
pesas apiladas— y un cambio de `GumCalculator` o de `CalibrationEvaluator` no puede cambiar un informe ya
firmado. Es la misma decisión que con la plantilla (versión 3), la tolerancia de una verificación o la ficha de
un patrón, llevada a lo que de ellos se calcula. **Corrige la regla del lote 2, «nada calculado se guarda»**, que
pasa a valer solo mientras el reporte es borrador (la frase corregida está en «Dónde viven las lecturas»).

**`t_documento` pasa a la versión 4** (`ReportDocument.VERSION = 4`, la que escribe todo cierre desde hoy). Añade:

- **`resultadosCalibracion`** (`CalibrationResults`): por parámetro, prueba y punto, **lo calculado ese día** —
  referencia, media, error, desviación, incertidumbres, conformidad, marca— y los cuatro textos impresos, como
  cadenas para que no se pierdan los ceros de la derecha, más el patrón que decidió la incertidumbre
  (`ParameterEvaluation.idPatron`, que ahora la evaluación nombra una vez por parámetro: la regla de la mayor
  `U/k` ya elegía uno, pero la elección se quedaba dentro del cálculo de cada punto y nadie la podía leer). **Solo
  lo calculado**: lo medido sigue en `t_contenido` y la plantilla en `calibracion`, y los tres juntos componen la
  misma lectura que la vista ya respondía, sin llamar al cálculo. El API no cambia de forma.
- **`equipo.rango`**, el rango del modelo (`V67`), que imprimirá el informe de calibración. **Ningún informe
  técnico cambia su HTML**: una prueba fija la huella SHA-256 de un informe técnico de prueba, medida antes del
  cambio, porque el PDF guardado vale mientras esa huella no cambie y un HTML distinto los volvería a convertir
  todos sin motivo. Si la plantilla cambia a propósito, se escribe la huella nueva sabiendo que cada PDF
  guardado se regenera.

**De dónde sale lo que una calibración dice: `CalibrationSource`** (antes `CalibrationEvaluations`, renombrada
porque se distinguía de `CalibrationEvaluation` y `CalibrationEvaluator` por una letra). La regla, en un solo
sitio: **un cerrado de la versión 4 lee lo congelado y nunca llama al cálculo; un cerrado de la versión 3 se
recalcula contra su plantilla congelada y el día de su cierre; un borrador se calcula en vivo, con la plantilla y
el día de hoy.** El día del cierre lo da el reporte (`ServiceReport.diaDelCierre`), que es quien sabe cuándo se
cerró: estaba derivado en dos sitios con la misma expresión. Leer lo congelado **falla en voz alta** si a los
resultados les falta un parámetro, una prueba, un punto o un patrón que la plantilla congelada trae
(`IllegalStateException`): calcular para tapar el hueco diría algo que nadie firmó.

**Cómo cierra el servicio.** La calibración se evalúa **una vez**, contra la plantilla que el propio documento
congela, y esa misma lectura se comprueba y se congela. Antes se calculaba dos veces —una para comprobar que
estaba completa con la plantilla que fotografiaba el servicio, otra para congelar con la que fotografiaba el
compositor del informe—, y que lo comprobado fuera lo firmado dependía de que dos fotografías coincidieran. Las
dos comprobaciones (la plantilla sigue declarada, la calibración está completa) leen ahora el documento que se
congela, y se hacen **antes de guardar el logo de la empresa y la firma del ingeniero**: un cierre rechazado no
guarda ninguna imagen, y hay una prueba de eso y otra de que uno que se cierra guarda las dos. Mismo código de
error y mismo mensaje. `freeze` deja de llevar el indicador que decía si comprobar: componer devuelve el
documento con lo que la calibración calcula, el cierre comprueba lo que le toca y congelar solo guarda las
imágenes y devuelve lo que se firma. **Sustituir un reporte cerrado** lo retira y abre un borrador nuevo; el
retirado sigue siendo un informe firmado y su calibración se sigue leyendo de lo congelado.

**La carga de datos conserva todos los componentes del documento.** `HistoryWriter` rehacía el documento con el
constructor de diez componentes para poner a cada patrón el certificado vigente el día del servicio: dejaba fuera
la plantilla y los resultados de una calibración y lo sellaba igual como versión 4. Hoy el formato de carga no trae
calibraciones y no se perdía nada, pero cada componente nuevo se habría perdido en silencio al cargar. Cambia solo
los patrones, con `conPatrones`, una copia componente a componente, y la prueba compara todo lo demás con lo que
compuso el compositor.

**La versión 3 se conserva a sabiendas.** En desarrollo no hay ningún informe cerrado de la versión 3 con
calibración y producción no recibió el lote 2, así que el camino hoy no lo recorre nada; se queda porque es lo que
leería uno si apareciera y no cuesta más que unas líneas. **Está registrado como deuda** en
[[deuda-tecnica-y-riesgos]], para retirarlo cuando se pueda afirmar que no existe ninguno donde se despliegue.

**Pruebas notables.**

- **El primer `mockStatic` del proyecto**, en `CalibrationReportServiceTest`: con `MockedStatic<GumCalculator>`
  se comprueba que **un cerrado no vuelve a llamar al cálculo** (la prueba que fija la decisión). Mockito no
  puede observar una llamada estática de otra forma; es la única clase de `src/` que lo usa (comprobado con
  `grep` el 2026-12-11). Si se añade otro, conviene decir por qué no bastaba un doble inyectado.
- **Una intermitencia, con su causa.** Una prueba que compara lo calculado al cerrar con lo congelado tras pasar
  por la base fallaba **la mitad de las veces** —cuatro de ocho ejecuciones—: congelaba lo medido en el orden en
  que se escribió y recalculaba sobre lo que devolvía la base, y **el mapeador de persistencia ordena los
  patrones por identificador al escribir el documento** —no es la base—; con dos patrones de identificador
  aleatorio, lo que falta salía en otro orden. Se arregló congelando en la prueba lo que el servicio de verdad
  lee de la base, y el comentario de la prueba, que atribuía el orden a la base, nombra ahora al mapeador. Ninguna
  aserción cambió. Otra causa más de batería intermitente: **dos identificadores `UUID` aleatorios dan un orden
  distinto cada ejecución**, y una prueba que depende de él es un sorteo.
- Una ida y vuelta de lo congelado por el `JsonMapper` que escribe `t_documento` —una repetibilidad con `s` = 0
  cuya `u` sale como `0E+19` y se guarda como `"0"`; una `U` en las decenas; puntos libres; un fuera de servicio
  sin sección; un parámetro obsoleto, uno huérfano, un patrón vencido y otro en otra unidad—, y que guardar otra
  vez un cerrado ya leído deja el mismo documento.

**Verificado.** **2743** `<testcase` en **224** archivos XML de Surefire, cero fallos, medidos por el orquestador
el 2026-12-11 sobre el árbol combinado del merge `75dbc990` (los dos merges del backend de ese día); esta pasada de
wiki no los recontó, porque correr la batería exige Testcontainers y no se tocó Docker. La cifra anterior, **2656**,
era de antes de confirmar `5cb00645`.

## La captura de la calibración en el reporte (2026-12-11, lote 3)

Mergeado el 2026-12-11 como `ba77c2ca` (50 commits, de `0ccddc30` a `efee5e42`, sobre `75dbc990`), **solo
frontend** más sus pruebas: ningún archivo del backend ni de `db/migration` entra en el diff. Es el lote 3 de los
cinco de la calibración, la parte de la captura; **el editor de la plantilla en el catálogo seguía en
`feat/calibration-catalog-screens`, sin mergear** (entró unas horas después, por `0723511a`). Maqueta «Captura» aprobada por el usuario; la ventana de cierre,
«Ventana · cerrar y firmar», también el 2026-12-11. Vive en `features/report/calibracion/`
(`captura-de-calibracion`, `bloque-de-parametro`, `ventana-de-patrones`, `ventana-de-cierre`,
`estado-de-guardado`, `calibracion-api`, `numeros`) y ocupa en la ficha del reporte el sitio de la tabla de
verificación, que un reporte de calibración no tiene.

**Qué hace.** Las condiciones ambientales —las cuatro primeras obligatorias para cerrar, también fuera de
servicio; la presión, opcional— y **un bloque por parámetro de la plantilla**, con su resolución, la lectura de
cada prueba y punto y la ventana donde se eligen los patrones del parámetro (también el refresco de uno cuya
copia en el reporte quedó vieja). **Lo impreso lo manda el servidor como texto y la pantalla no calcula ni
redondea nada**: solo compone «+», «−» tipográfico y «±» y cambia el punto por la coma. Una prueba terminada y
conforme se pliega en una línea en un borrador, **nunca bajo los dedos de quien escribe**: se recuerda toda
prueba vista sin poder plegarse —sin terminar o con un punto no conforme— y se queda desplegada el resto de la
visita. **Cerrar** abre una ventana propia que dice qué se va a congelar —el resultado, cuántos puntos son
conformes y cuántos van con «\*»— y **avisa si nadie ha firmado**; firmar sigue siendo su propio botón, porque se
puede firmar antes o después de cerrar y una firma no se deshace. **(Decía eso hasta el 2026-12-16: desde entonces la
ventana de cierre no pide firma y solo se firma un reporte ya cerrado, desde la ficha de la orden; ver «Cerrar en una
ventana y firmar desde la orden», abajo.)**

**Se guarda por bloque, al salir de cada casilla, con una cola.** Cada parámetro y las condiciones guardan solos;
las escrituras de un reporte van en fila (`CalibracionApi` encadena cada una a la anterior, y un fallo no rompe la
cola) y una lectura vieja ya no pisa un guardado nuevo. La máquina de guardar —qué queda pendiente, qué fallo
decidió el servidor, cuándo se ofrece «Volver a guardar»— era una copia línea a línea en las condiciones y en el
bloque, y vive una vez en **`EstadoDeGuardado`**, que se crea con **`injectEstadoDeGuardado`**, como `injectQuery`
(antes se construía con `new` y por dentro llamaba a `inject`, de modo que solo funcionaba en el inicializador de
un componente y su firma no lo decía).

**Las reglas de los errores de guardado, decididas en esta sesión.**

| Respuesta | Qué es | Qué hace la pantalla |
|---|---|---|
| **400, 404, 409, 422** | **Una decisión del servidor** sobre lo mandado | El bloque **se rehace con lo guardado** y tira lo escrito. Con 404 y 409 **además se recarga el reporte entero** (y la calibración que cuelga de su clave): lo que la caché tenía es justo lo que el servidor acababa de rechazar —un reporte cerrado en otra pestaña seguía editable, un parámetro que la plantilla quitó seguía en pantalla—. Con 400 o 422 no se toca nada: lo rechazado es lo escrito |
| **401** | La sesión expiró | Dice que la sesión expiró y que **lo escrito sigue aquí**, y **ofrece «Volver a guardar»**: la sesión se renueva sola, y si ya se renovó el reintento sale bien. «Volver a entrar» no se ofrece, porque lleva a Keycloak y lo escrito se perdería |
| **403** | Falta el permiso | Dice que no hay permiso, **sin ningún botón**: mandar otra vez da otro 403 |
| **408, 429, 5xx, sin red** | El servidor no decidió nada | Lo escrito **se queda** y se ofrece «Volver a guardar» |

La razón de la primera fila es que el primer diseño trataba todo 4xx como una decisión, y entonces un 401, un 403,
un 408 o un 429 hacían que el bloque se rehiciera y tirara unas lecturas que en el campo quizá no se pueden volver
a tomar —la red de un hospital es inestable—. `rechazadoPorElServidor` y la lista `[400, 404, 409, 422]` lo
fijan en un solo sitio.

**«Volver a guardar»: foco y lector de pantalla.** El botón **no se desactiva mientras el reintento va: se marca
`aria-disabled`** y no hace nada, porque un `disabled` suelta el foco y el teclado caía en `body`. Si el botón
pulsado desaparece —salió bien o el servidor lo rechazó—, el foco va al título del parámetro o de las condiciones;
tras un «Volver a enviar» que vuelve a fallar sin decidir nada va al «Volver a guardar» del aviso. Si quien lo
pulsó ya está en otra casilla, no se le quita; y un reintento que no mandó nada (una casilla mal escrita, falta la
resolución) **olvida su botón**, para que un guardado posterior no lleve al título un foco que había dejado en
otro sitio.

**Dos reglas que valen para cualquier pantalla de este frontend** (también en [[arquitectura-frontend-malphasos]]):

1. **`linkedSignal` para lo que se pinta de un servidor y se rehace con la respuesta de un guardado.** El bloque y
   las condiciones se pintan de una señal enlazada a la entrada que **también recibe la respuesta del guardado**.
   El primer arreglo esperaba a que la consulta se enterara de la respuesta (la respuesta entra en la caché antes
   de que la mutación avise, pero la consulta se entera un tic después) y apagar «pendiente» en ese tic rehacía el
   bloque con **lo de antes**: «31,0» pasaba a vacía y luego a «31», y «0,010» acababa en «0,01». Con el enlace no
   hay que esperar ni adivinar cuándo llega, y lo escrito que vale lo mismo que lo guardado se queda como se
   escribió.
2. **Una línea de estado va junto a un aviso, nunca dentro de él.** La línea que dice cada reintento
   —«Guardando…», «Sigue sin guardarse.»— era un `role="status"` dentro del `role="alert"` del aviso. Un aviso es
   asertivo y atómico: con un estado dentro, NVDA y JAWS pueden releer el aviso entero cada vez que la línea
   cambia. Va como **hermano, justo después del aviso**, y nace con él y vacía para que su primer cambio se
   anuncie (WCAG 4.1.3, mensajes de estado). Y el foco que vuelve al título o al botón responde a 2.4.3 (orden del
   foco). Los dos avisos nuevos —sesión caducada y permiso que falta— tratan de «usted», como el resto de la
   aplicación.

**Un defecto que ya estaba y que la revisión encontró**: las lecturas se escriben con los decimales de la
resolución del equipo, pero al rehacerse el bloque dejaba el texto como se escribió si el número no cambió, de
modo que pasar la resolución de 0,1 a 0,01 dejaba «19,0» donde el informe imprime «19,00». Ahora las lecturas que
se ven se reescriben con los decimales nuevos; la que se está tecleando no. El contrato `Calibracion` hace
siempre obligatoria la resolución del parámetro, como el `PATCH`.

**Verificado.** **83** archivos de prueba y **1446** pruebas de frontend, medidas por el orquestador el 2026-12-11
sobre el árbol combinado del merge `ba77c2ca`; esta pasada de wiki no las recontó. La cifra anterior, **1253**, era
de la punta de la rama de los correos de los documentos. Las pruebas de la captura se escribieron con mutaciones:
cada regla de la tabla anterior tiene la suya.

## El editor de la plantilla de calibración en el catálogo (2026-12-11, lote 3)

Mergeado el 2026-12-11 como `0723511a` (28 commits, **solo frontend** y sus pruebas: ningún archivo del backend, del contrato ni de `db/migration` entra en el diff), rebasado sobre la
captura, de modo que el editor del catálogo y la captura de un reporte comparten servicio. Maqueta aprobada por el
usuario. Cierra el lote 3 de los cinco de la calibración. Lo que hay y las decisiones que lo moldearon:

- **Dos páginas, como los patrones de la verificación.** `catalogo/tipos/:id/calibracion` (`calibracion-del-tipo`) edita
  la plantilla de un tipo —parámetros con su unidad, pruebas de exactitud, posiciones y repetibilidad, puntos con su
  EMP, y los patrones admitidos de cada parámetro— y `catalogo/patrones/:id/incertidumbres`
  (`incertidumbres-del-patron`) las `U` y `k` del certificado vigente de un patrón, una por unidad. La plantilla es un
  agregado aparte que se guarda entero, y por eso no cabe en el formulario del tipo. El enlace desde el tipo solo se
  ofrece si el tipo está activo —el servidor no asigna patrones a uno retirado—, no depende de que se verifique, y
  desde la corrección de un patrón se ofrece el de sus incertidumbres, que se apaga con cambios sin guardar para no
  perderlos.
- **Dos nombres para dos cosas, y se dejaron escritos** (unificados antes de mergear): lo
  que se edita en el catálogo es el `ParametroDePlantilla` de `PlantillaDeCalibracionApi`, y lo que se captura en un
  reporte es el `ParametroDeCalibracion` de `CalibracionApi`. **Por qué**: `CalibracionApi` ya era la calibración *de un
  reporte*, con sus parámetros y lo medido, y un segundo «parámetro de calibración» en el catálogo se confundía con
  él. Las claves de caché de la plantilla pasaron de `['calibracion', …]` a `['plantilla-de-calibracion', …]` por lo
  mismo: la calibración de un reporte cierra las suyas con la palabra `calibracion`, y una invalidación por prefijo o
  por predicado que la buscara se llevaría las dos.
- **Una sola consulta para los patrones que admite cada parámetro**, con la clave
  `['plantilla-de-calibracion', idTipo, 'patrones']`, **dueña `PlantillaDeCalibracionApi`**, y la leen el catálogo y la
  captura del reporte. Antes eran dos consultas con dos claves sobre la misma ruta, una colgada del catálogo y otra de
  la plantilla, y asignar patrones o cambiar una unidad en el catálogo caducaba solo la segunda: **una captura abierta
  seguía ofreciendo lo de antes**. Los cambios de un patrón en el catálogo no la tocan, porque la respuesta lista lo
  asignado sin mirar si el patrón sigue vigente; la captura cruza eso con el catálogo de patrones.
- **Guardar una plantilla caduca la calibración de todos los reportes abiertos.** La calibración de un reporte trae
  dentro los parámetros, las unidades y los puntos de la plantilla de su tipo, y guardar solo caducaba las claves de
  la plantilla: un borrador abierto dentro de los 30 s de frescura se seguía pintando con los bloques de antes, y el
  primer guardado fallaba contra un parámetro o un punto que ya no existía, perdiendo lo escrito. La clave de la
  calibración de un reporte no dice de qué tipo es, así que se caducan todas, y solo se vuelven a pedir las que
  alguien está mirando; su forma la dice `CalibracionApi.esClaveDeCalibracion`, para no deletrearla fuera del módulo
  del reporte. Asignar los patrones de un parámetro **no** lo necesita: cambia lo que se ofrece, que ya se recarga, y
  no lo que el borrador eligió.
- **El nominal de un punto es opcional** (`V71`): «Nominal (opcional)» sin asterisco, «libre» en el campo vacío y la
  nota bajo la exactitud; un nominal ilegible se sigue rechazando, porque en blanco es una decisión y «abc» es un
  error, y el punto libre viaja sin `valor` —ni cero ni nulo—. La constante que había de «nominal obligatorio», para
  que el paso a `V71` fuera cambiar un valor, se retiró: una rama que nunca se ejecuta es código que confunde.
- **La columna «Interpolado» no se muestra** (decidido por el usuario el 2026-12-10): el control `empInterpolado`
  se queda en el formulario porque el servidor reconoce el punto por ese valor al guardar, y lo cargado viaja sin
  cambios.
- **Nunca se guarda lo que no llegó.** Guardar enviaba la plantilla entera: si la carga fallaba, el formulario quedaba
  en blanco y «Guardar» mandaba parámetros vacíos, **que retira la plantilla de verdad**. Ahora guardar exige que el
  tipo y la plantilla hayan llegado y llenado el formulario; y «Cambiar patrones» no abre si los dos listados no han
  llegado, por la misma razón: guardar los quitaba sin que nadie lo pidiera, y un error de carga se leía como «Ningún
  patrón admitido».
- **Guardar no rehace el formulario**: cerraba los paneles abiertos, perdía el foco y avisaba con `NG0956`. Ahora la
  respuesta solo le pone a cada parámetro el identificador que el servidor le dio, por posición; el formulario se
  rehace únicamente si la lista de parámetros no coincide por nombre y orden. **Enter en el buscador de patrones ya no
  guarda la plantilla** —el buscador vive dentro del formulario y Enter envía el suyo.
- **Los topes del servidor se reflejan, no se descubren a golpes**: 50 parámetros, 200 puntos, lecturas de 2 a 30, 50
  incertidumbres por patrón, **como mucho 100 patrones admitidos por parámetro** —la pantalla no deja marcar el 101 y lo
  dice—, y en la lista salen primero los elegidos y luego los que declaran incertidumbre en la unidad del parámetro,
  que son los que sirven para calibrar. La página de un patrón pide `GET /reference-standards/{id}` y no lo busca en la
  lista de cientos, y un error al traer el patrón no se dice además como «no existe»: solo un 404 lo dice.
- **Accesibilidad**: cada botón de plegar dice su parámetro, el contenedor existe siempre, solo se anuncia cuántas
  cosas faltan y solo cuando la cuenta cambia, el asterisco de las cabeceras no se lee, y los campos de un punto
  se llaman como el informe —`X1` en exactitud, `R1` en repetibilidad—.

**Verificado.** **1581** pruebas de frontend sobre la punta de la rama, medidas por el constructor y no recontadas por
esta pasada; las de las dos páginas se escribieron con mutaciones, que dejaron vivos el tope de 200 puntos, la
recarga de la caché al guardar, el relleno con la respuesta y el guard del parámetro 51, y se añadieron pruebas para
cada uno. Ver [[arquitectura-frontend-malphasos]].

## La aclaración propia del informe de calibración (2026-12-11, V73)

Mergeado como `37667802` (12 commits, el mismo día). **Decidido por el usuario el 2026-12-11**: el informe de calibración
lleva una aclaración de la empresa que es suya. **Por qué**: `t_aclaracion` habla de un mantenimiento —«realizado bajo
el protocolo de la empresa»— y en un informe de calibración es justo el texto que está mal.

- **`empresa.t_aclaracion_calibracion varchar(2000) NULL`, sin valor por defecto y sin copiar `t_aclaracion`**, con
  `CHK_empresa_aclaracion_calibracion` escrito con `CASE` —un `CHECK` se satisface con `NULL`— que prohíbe la cadena en
  blanco, como en los demás textos de la tabla. **Nula es «no se imprime»**: una instalación que no la escriba entrega
  el informe sin aclaración, que es lo honesto. Un texto por defecto metería en el código las palabras de una empresa
  (decidido el 2026-10-16: MalphasOS no lleva datos de ninguna), y la fila que ya existía **no** copia la aclaración del
  técnico, que es precisamente la que no vale aquí. La regla va en un `CHECK` propio y no reescribe `CHK_empresa_textos`,
  que ya funciona.
- **Se edita en Administración › Empresa** («Aclaración del informe de calibración»), opcional y sin asterisco, recortada
  al guardar y que en blanco no viaja; la ayuda de la del técnico dice que es **del informe técnico**, y la nueva que va
  en lugar de la otra y que ese informe tampoco lleva garantía. **El `PATCH` de la empresa reemplaza y no mezcla**: un
  comando sin la aclaración la borra de una empresa que ya la tenía, como a la garantía y a la del técnico.
  El archivo de arranque (`config/empresa.yaml`, ignorado) la siembra y, con la clave en blanco, la deja nula en vez de
  tropezar con el `CHECK`. La etiqueta «Código del formato del informe» pasó a decir «informe técnico», porque junto a
  la aclaración nueva hacía pensar que el código salía también en el de calibración, y no sale.
- **Congelada en el documento, sin subir la versión.** `ReportDocument.Empresa.aclaracionCalibracion` es un componente
  más al final de la empresa que el documento copia al componerse, en **todo** reporte —copiar la empresa no decide
  qué se imprime, eso lo decide la plantilla de cada informe—. Un documento congelado antes de `V73` no trae la clave y
  se lee nula; `t_documento` **no** pasa de versión, y se comprobó que un cerrado de la 1 a la 4 conserva su versión y,
  al reescribirse en cada guardado, vuelve con `null` y sin inventar un texto, y que **nunca** toma en su lugar la del
  informe técnico. El informe técnico no la imprime y **la huella de su HTML no cambia**: ningún PDF guardado se vuelve
  a convertir porque la empresa escriba.
- **Se quitó el constructor corto de `Empresa`**, el de nueve componentes, que ningún código de producción llamaba
  —Jackson lee los congelados por el canónico y deja nula la clave que no viene—. Solo lo usaban las pruebas, y **un
  constructor corto de compatibilidad es lo que ya perdió campos nuevos en silencio una vez**
  (`HistoryWriter.conCertificadosDelDia`): quien lo llama no se entera de que hay un componente más. Con uno solo, todo
  el que construye una empresa tiene que decir qué aclaración de calibración lleva; y las dos copias del documento que
  lo reconstruyen componente a componente —la del cierre de una calibración y la de la carga de datos— se prueban con
  una empresa que sí la tenga.
- **El límite de 2000 se cuenta en caracteres y no en bytes**: 2000 letras con tilde pasan por el dominio, el `@Size` y
  el `varchar`. Con emojis, el dominio y el API cuentan unidades UTF-16 y la base, puntos de código: **la base admite
  más que el dominio y nunca menos**, y queda escrito para que nadie lo lea como un descuido.
- **Primera prueba de seguridad de `/company` por rol** (no había ninguna encendida): administradores y SuperUsuario
  leen y escriben, `company.read` solo lee, ingenieros y cuentas de cliente no entran; el servicio es un doble que acepta
  el guardado, para que un 403 no pueda salir de un servicio que rechaza.
- «Certificado de calibración» es el documento de un laboratorio acreditado según ISO 17025, y la empresa no lo es: el
  documento se llama **«Informe de calibración»** también en el comentario de `V73` y en el de la pantalla. `V73` no
  estaba aplicada en ninguna base cuando se corrigió su comentario, así que no rompió la suma de comprobación de Flyway.

**Aplicada en la base de desarrollo el 2026-12-11** (informe de quien la aplicó): Flyway en 73. **Recontado por esta
pasada con `psql` de solo lectura**: `flyway_schema_history` con versión máxima **73** y 73 filas con éxito,
`empresa.t_aclaracion_calibracion` `varchar(2000)` anulable y sin valor por defecto, `CHK_empresa_aclaracion_calibracion`
presente, 41 tablas, **72** `CHECK` (eran 71 sobre `V72`), 57 foráneas, ninguna compuesta, **13** índices únicos
parciales y 1 exclusión. **2777** pruebas del backend, medidas por el constructor sobre el árbol combinado de esta rama
con el arreglo de la limpieza de las pruebas; esta pasada no las recontó.

## El informe de calibración (lote 4): construido y mergeado el 2026-12-11

Mergeado como `64841bd5` (17 commits, sobre `37667802`; de `templates/informe-calibracion.html` salen 1529 líneas).
**Cierra el lote 4 de la calibración.** Hasta este merge esta sección se titulaba «decidido y en construcción» y decía
«no está construido ni mergeado» y que `V73` era «propuesta»: **cierto hasta ese día** (texto de entonces al final).
La maqueta es la aprobada por el usuario, página «Informe genérico» del lienzo «Informe de calibración».

**Qué hace.** Un reporte cuyo documento lleva la plantilla de calibración se imprime con el **«Informe de
calibración»** y no con el técnico: un reporte tiene un solo PDF, `informe-calibracion-<número>.pdf`, suelto
(`/reports/{id}/pdf`) y dentro del ZIP de la orden. **El servicio lo decide en un único sitio** (`imprimible`), y lo que
la calibración dice sale de `CalibrationSource`: un cerrado imprime lo que congeló su cierre y un borrador se calcula en
vivo, con el día del reloj de la aplicación. **La hoja no calcula ni redondea**: toma el texto impreso y solo pone la
coma, el «−» tipográfico, el «±» y el «+». Lo medido —lecturas, referencias, cargas— se escribe con sus cifras
significativas y **al menos** los decimales de la resolución (primero se quitan los ceros finales que la base guarda y
después se completa hasta la resolución: 20,50 con d = 0,1 es «20,5»; con d = 0,01, «20,50»).

**Piezas**: `PrintableReport`, interfaz **sellada** con `ReportSheet` (el técnico) y `CalibrationSheet`, para que quien
convierte despache por el tipo y **el compilador avise si aparece un informe que no sabe pintar**; `CalibrationSheetComposer`,
aparte del técnico porque no comparte casi nada salvo la tarjeta del cliente, el ingreso, el relato y las firmas —que salen
de los mismos métodos de `ReportSheetComposer`, para que los dos informes no puedan decir cosas distintas—;
`CalibrationFormat`; `CalibrationChart`; `CalibrationHtmlRenderer`; y la plantilla con **su propio guion de
paginación**. El guardado del PDF al cerrar despacha por el tipo y calcula la huella con el HTML de **su** plantilla: la
del técnico no cambia y **ningún PDF ya guardado se vuelve a convertir**.

**Decisiones del usuario sobre la maqueta (2026-12-11).**

1. **Sin tabla del presupuesto de incertidumbre, sin código de formato y sin garantía** —ni la política de la empresa ni
   la de la orden—. El informe imprime el resultado y su incertidumbre expandida, no el desglose.
2. **Descargo propio**, el de `V73`, **rotulado «Aclaración del proceso.»** como en la maqueta; sale como texto y nada
   si la empresa no lo tenía al congelarse el documento. La condición de la plantilla compara con `null` porque
   `th:if` sobre un texto lo da por falso si dice «no» u «off».
3. **«—» en «Próxima calibración»** cuando el equipo queda `FUERA_DE_SERVICIO` (no hay próxima), y **«puntos» para todo
   equipo**, también una balanza. Las dos quedan escritas en el código.
4. Como mucho **dos correos**, el rango del modelo en la portada, «Sí \*» y «†» solo donde se usan, la cabecera de la
   referencia según los puntos de la prueba, y «‡» en el patrón que decide la `U` solo si hay más de uno.
5. **La regla de partir una prueba** (abajo).

**La regla de partir una prueba, decidida por el usuario el 2026-12-11.** **Una prueba solo se parte cuando no cabe ni
en una hoja vacía** —el alto útil, 1020 px, menos la banda—; la que cabe **pasa entera** a la hoja siguiente aunque pase
del llenado (75 %). Cuando se parte, es **entre puntos, nunca dentro de una fila**, y **cada trozo que sigue se titula
«{Parámetro} · {Prueba} (continuación)»**, con la cabecera de la tabla repetida y llenando hasta el 75 %. **La nota de
la prueba y su gráfica van con el último trozo**, tras la tabla entera, porque resumen la prueba completa; si las filas
caben pero no con ellas, **la última fila pasa con ellas**, de modo que la nota nunca queda sola bajo una cabecera.
**Por qué.** La plantilla la partía en cuanto no cabía bajo el 75 % de una hoja vacía, y partir una prueba que cabe en
una hoja es peor que dejar una hoja a medias. Además, al partir, la continuación perdía `data-partible`, así que de la
tercera hoja en adelante Chromium cortaba la tabla solo, sin «(continuación)» y sin respetar el llenado: el defecto que
QA dejó anotado con una prueba desactivada y que se cerró con esta regla —cada trozo es ahora una copia partible de la
sección—. La regla está también en la skill de paginación. **Consecuencia aceptada**: una hoja que se queda atrás
puede caer bajo el 45 % de «poco llena»; ver [[deuda-tecnica-y-riesgos]].

**Un semáforo justo acota toda conversión a Gotenberg.** `app.pdf.parallel-conversions` (por omisión **1**, que es lo
que un servidor de dos vCPU aguanta: una conversión ya ocupa los dos núcleos) acotaba solo el ZIP de la orden, por su
ejecutor; el PDF suelto de un informe se convertía en el hilo de la petición y **un borrador se convierte en cada
petición**, de modo que una ráfaga ponía a Gotenberg a convertirlas todas a la vez; lo mismo el PDF que se guarda al
cerrar y la hoja de vida. **El límite vive ahora en `GotenbergPdfConverter`**, por donde pasan todas, con el mismo
número que los hilos del ZIP: un `Semaphore` justo, tomado para **una sola llamada** y devuelto aunque falle, de modo
que **nadie espera teniendo otro turno** y el oyente del cierre, que corre en el ejecutor del ZIP, no se bloquea.
**Quien no consigue turno en 120 s** —dos plazos de 60 s— recibe «conversor no disponible» (503) en vez de quedarse
colgado. La prueba del turno esperaba a la primera petición girando sin límite y se quedaba la batería colgada si nunca
llegaba; ahora espera un cerrojo con diez segundos.

**`pdf()` convierte fuera de la transacción de lectura.** Desde que cada conversión espera turno —hasta dos
minutos—, convertir dentro de `@Transactional(readOnly = true)` tenía una conexión del pool ocupada todo ese rato: con
diez conexiones, **diez descargas lentas dejaban sin base al resto de la aplicación**, y el PDF que se guarda al
cerrar pasa por el mismo método. Ahora se lee y se compone en una transacción corta y se convierte fuera, como ya
hacían el ZIP de la orden y la hoja de vida. La prueba sirve el servicio detrás del mismo interceptor que aplica cada
`@Transactional`, de modo que **volver a anotar `pdf()` la pone en rojo**.

**`CalibrationFormat.enFrase`.** Dentro de una frase el nombre del patrón o del parámetro va con minúscula inicial,
como en la maqueta —«Patrón: termohigrómetro digital KTJ TA218B», «todos de humedad relativa»—, y el informe lo
copiaba con la mayúscula del catálogo. Una sigla o una marca al principio («KTJ», «pH-metro», «JUEGO DE PESAS») **se
queda como se escribió**, porque bajarla la estropea; **y una fórmula, también**: «O2» o «SpO2» tienen una cifra en la
primera palabra, y la regla primera la bajaba a «o2». **Un nombre que empieza en espacio** dejaba la primera palabra
vacía y lanzaba `StringIndexOutOfBoundsException` al pintar el informe: ahora un nombre que no empieza por una
palabra no se toca. Los patrones de la base de desarrollo están todos en mayúsculas y la prueba fija que salen así, y
la nota del patrón que decide la `U` («‡») pasa por `enFrase` como las demás frases.

**Frontend**: el título de la página del documento y de la ventana sobre el reporte sale de la marca `calibracion` del
reporte —«Informe de calibración»—, la misma con que la ficha decide enseñar la captura, y mientras el reporte no
llega dice **«Informe»** a secas, que es lo que un lector de pantalla anuncia con la ventana. El contrato describe qué
PDF recibe un reporte de calibración y con qué nombre de archivo; no cambia ninguna ruta ni ningún esquema.

**Lo que se probó, además de la maqueta.** Las hojas contra Gotenberg con lo que la plantilla admite y los dos
ejemplos no dibujan —un parámetro de un solo punto, tres parámetros, una exactitud de veinte puntos que cabe entera,
tablas que no caben ni en dos hojas (120 puntos de exactitud, 30 de treinta lecturas, dentro de los 200 puntos y las 30
lecturas del tope) y un cliente de nombre largo con las observaciones más largas que deja escribir el API—, con cada
punto una sola vez y en orden y las firmas al pie de la última hoja; **que los datos del cliente se escriben como
texto** (una razón social con `<script>`, unas observaciones con `<img onerror>` y un parámetro con `<i>&</i>` salen
escritos, también en el atributo del que el guion saca el título de la continuación); las leyendas que la maqueta no
pinta; y **que un informe cerrado imprime lo que congeló su cierre**: con el texto congelado alterado a mano («1.234»
con una `U` de «0.5») el compositor y el PDF lo imprimen tal cual, sin recalcular, sin redondear y sin pedir la
plantilla de hoy. Uno cerrado en la versión 3 se calcula con la plantilla que congeló su documento (ver la fila de la
versión 3 en [[deuda-tecnica-y-riesgos]]).

**Verificado.** Backend **2891** y frontend **1592** pruebas, medidas por el constructor de la rama sobre su punta el
2026-12-11; esta pasada de wiki no las recontó, porque correr las baterías exige Docker y no se tocó. (Eran **2743**
y **1446** unas horas antes.) (**El backend pasó a 2911** con los dos merges de más abajo, medido por el
orquestador; el frontend siguió en **1592** hasta el 2026-12-14, que pasó a **1637**. **Corregido el 2026-12-14**:
aquí decía «esa noche», y esos merges y esa medición fueron del 2026-12-14.)

**Lo que sigue sin estar, o no es perfecto.** Cuatro filas nuevas en [[deuda-tecnica-y-riesgos]]: signos con una
fuente de reserva (■ □ ✓ en el técnico, desde antes; → √ ≤ en el de calibración, porque ninguno está en el
`unicode-range` de Archivo), la `U` y la `k` de un patrón sin los ceros de la derecha (el «2,0» del certificado sale
«2» porque `d_incertidumbre` es `numeric(14, 6)`), las hojas bajo el 45 %, y el CSS copiado entre las dos plantillas.
**Falta lo que no es código**: las plantillas y las `U` reales de cada tipo (lote 5) y renovar los patrones con el
certificado vencido —**6 de los 15 patrones activos de la base de desarrollo** lo tienen vencido, contados el
2026-12-11—; y la pantalla de los patrones de la orden (**corregido el 2026-12-14**: entró ese día por `bbd131ea`; con
ella 16 de los patrones activos de esa base, no 15, porque se sembró uno de ejemplo, y los vencidos siguen siendo 6).
**Sobre el tag**: la condición del 2026-12-10 —no etiquetar ni
desplegar entre las lecturas y el PDF, para no guardar al cerrar un PDF sin sus datos— **se cumplió con este merge**; si
se etiqueta o se despliega es decisión del usuario, y la rama con la lista de permitidos de Chromium en Gotenberg
(sin mergear) cambia también el compose de producción y solo surte efecto al desplegar. (**Corregido el 2026-12-11 por la
noche y otra vez el 2026-12-14**: esa rama entró por `6b9595b0`, junto con la limpieza de una prueba de la carga, `85b5a009`, y los dos merges fueron el **2026-12-14** (decía «el 2026-12-11 por la noche»); lo del compose de
producción sigue en pie. Ver «Chromium en Gotenberg solo carga la página que convierte», más abajo.)

### El texto de la decisión, antes de construir (2026-12-11, por la mañana y la tarde)

(Se conserva porque es el registro de lo que se decidió; **lo que decía de «no está construido ni mergeado» y de `V73`
como «propuesta» dejó de ser cierto con `64841bd5` y `37667802`**.)


**No está construido ni mergeado.** El 2026-12-11 el usuario decidió, con la maqueta aprobada:

1. **El «Informe de calibración» sustituye al informe técnico en un reporte de calibración.** Un reporte que
   calibra ya no se imprime con el informe técnico: lleva su propio documento.
2. **Maqueta genérica aprobada**, página «Informe genérico» del lienzo «Informe de calibración»: el mismo diseño
   para cualquier tipo de equipo, con la plantilla del tipo dando los parámetros, las pruebas y los puntos.
3. **Sin tabla del presupuesto de incertidumbre, sin código de formato y sin garantía.** El informe imprime el
   resultado y su incertidumbre expandida, no el desglose del presupuesto.
4. **Descargo propio.** El informe lleva su propio texto de descargo, distinto del del informe técnico. Su
   almacenamiento sería la migración **`V73`**, **propuesta y en construcción**: no existe en `main` ni hay ningún
   archivo `V73` en `db/migration`, y esta nota no describe su forma hasta que se mergee.

Hasta que exista, **sigue sin haber tag ni despliegue** (decisión del 2026-12-10). Ver [[hoja-de-ruta-producto]].

## Chromium en Gotenberg solo carga la página que convierte (2026-12-11, por la noche)

> **Corregido el 2026-12-14.** El título y lo de abajo dicen «2026-12-11, por la noche» para el merge, la recreación del
> servicio de desarrollo y la deuda añadida: **los merges `85b5a009` y `6b9595b0` fueron el 2026-12-14** (07:25, según git;
> la pasada de wiki que los registró escribió la fecha de los commits de las ramas, que sí son del 2026-12-11). La
> revisión de seguridad y el trabajo de la rama son del 2026-12-11; el merge, la recreación del servicio de desarrollo con
> su comprobación y la cuenta de la deuda, del 2026-12-14.

**Origen**: la revisión de seguridad del 2026-12-11 sobre el PDF de la calibración, severidad **baja**, defensa en
profundidad; mergeada el 2026-12-14 por `6b9595b0` (decía «ese día», el 2026-12-11; nueve commits, `6de00daa` el arreglo y el resto pruebas y comentarios). Es
el cierre de un hallazgo y no una decisión de diseño; la rama esperó la revisión del usuario antes de mergearse.

**Por qué.** Las plantillas llevan JavaScript —el informe técnico pagina con él— y Chromium lo ejecuta al convertir. La
lista por defecto de Gotenberg solo cierra `file:` fuera de `/tmp`: una página podía pedir a la red interna lo que quisiera
(el backend, Keycloak, el propio Gotenberg en `localhost:3000`) y un marco pintaba en el PDF lo que respondieran. **Hoy no
había por dónde entrar**, porque todo texto del usuario va escapado; esto cierra la puerta por si una plantilla futura lo
dejara de hacer, que es lo que se llama defensa en profundidad.

**Qué se hizo.** El servicio `gotenberg` de **los dos** compose pasa de `command: ["gotenberg", …]` a una lista con
`--chromium-allow-list=^file:///tmp/` y `--chromium-allow-list=^data:`. Con la primera solo carga la página y el pie que
Gotenberg deja en `/tmp`; nada más sale de Chromium, tampoco por WebSocket, `fetch`, imagen o XHR. **El compose de
producción cambia pero solo surte efecto al desplegar**; el de desarrollo se recreó el 2026-12-14 (decía 2026-12-11) y se comprobó: una página
convierte, y un marco hacia `localhost` no pinta nada.

**Lo que se descubrió por el camino, y no era lo que se creía.**

- **La entrada `^data:` no abre nada.** Gotenberg 8.38.1 no filtra `data:`: con solo `^file:///tmp/` un marco, una imagen o
  una letra en `data:` cargan igual (comprobado con un Gotenberg desechable). La letra, el logo, las firmas y la foto
  van dentro de la página como `data:` y cargan con la lista o sin ella. Se **conserva para decir la intención** y para
  que siga cargando si una versión futura empieza a filtrarlo; los comentarios de los compose y los nombres de dos pruebas
  decían al principio lo contrario («`^data:` es lo que deja cargar la letra») y se corrigieron (`c8fcde98`).
- **Gotenberg lee cada opción también de una variable de entorno** (`CHROMIUM_ALLOW_LIST`, `CHROMIUM_DENY_LIST`…). Las
  pruebas arrancan el conversor con la imagen y la orden del compose, no con su entorno, así que un `environment:` o un
  `env_file:` en el servicio cambiaría lo que Chromium carga en el servidor sin que ninguna prueba lo viera. **Una prueba
  los prohíbe** (`279a8a54`): hoy no hace falta ninguna variable, y el día que haga falta, quitarla obliga a pensar en las
  pruebas de los PDF.
- **Las pruebas de los PDF arrancan Gotenberg como el servidor.** `GotenbergDelCompose.contenedor()` lee imagen y orden de
  `docker-compose.prod.yaml`, buscándolo subiendo desde el directorio de trabajo, y todas las pruebas de los PDF lo
  usan, **incluidas las dos del informe de calibración** (`4cb30b00`, que entraron con su propio Gotenberg y la imagen
  fijada a mano porque se escribieron antes). **Ninguna prueba fija ya la imagen**: un cambio en el compose alcanza a las
  pruebas sin tocarlas, y un compose mal escrito dice qué le falta en vez de un `NullPointerException`. Otra prueba exige
  que los dos compose digan lo mismo.
- **`GotenbergNetworkIsolationTest`** comprueba contra un vecino de red la XHR, la imagen, el WebSocket, `fetch` y los dos
  marcos (el propio Gotenberg y el vecino), **cada canal con su aserción y su nombre**: encadenados, un fallo decía el primer
  canal por el que salía la página y callaba los demás (`49f9c976`).
- **El texto del usuario no abre elementos en el informe impreso**: una prueba mete `<script>`, `'</style>` y comillas en el
  cliente, una observación y el código de formato —este va en el pie, dentro del CSS de `@page`— y exige que salgan como
  texto. Nada fijaba hoy el `th:text` y el `[[…]]`: cambiar uno por `th:utext` o `[(…)]` dejaba la batería en verde.
- **La hoja de vida se escribe solo en Archivo, pie incluido; el informe técnico no.** La prueba de la hoja de vida decía
  comprobar la letra del pie y solo exigía que hubiera alguna de tipo 3; ahora exige ese conjunto exacto y quitar Archivo
  del pie la tumba. El técnico no puede exigir lo mismo: `■` y `□` salen con Liberation Sans y `✓` con otra de reserva que
  Chromium también escribe como tipo 3, porque ninguno está en el `unicode-range` de Archivo. **Es de antes de la lista**,
  medido glifo a glifo; es la fila de los signos con fuente de reserva de [[deuda-tecnica-y-riesgos]], precisada.

**Deuda.** La revisión no había registrado el hallazgo en [[deuda-tecnica-y-riesgos]]: se añadió **ya cerrada** al registrar el merge (el 2026-12-14; decía «esa noche»).
La cuenta de deuda pasó de 114 filas, 57 tachadas y 57 abiertas a **115, 58 y 57**, recontada con la receta de la nota.

## La limpieza de una prueba que escribe en la base compartida (2026-12-11, por la noche)

> **Corregido el 2026-12-14**: la fecha del título es la del commit `ca177a7a`; el merge fue el 2026-12-14.

Mergeada el 2026-12-14 por `85b5a009` (`ca177a7a`, del 2026-12-11). `ExistingRecordsAdapterTest`, de la carga de datos, insertaba un cliente, un país, una
ciudad, una sede, un área y dos órdenes de trabajo, y su limpieza solo borraba el equipo, el modelo y las personas. Las
órdenes que quedaban impedían borrar su sede (`FK_orden_trabajo_sede`) y la sede a su cliente (`FK_sede_cliente`), de modo
que las clases que **vacían** esas tablas —`ClientSchemaTest`, `ClientPersistenceAdapterTest`,
`HeadquarterSummaryIntegrationTest` y `HeadquarterLocationIntegrationTest`— fallaban con **36 errores** cuando Surefire las
corría después de ella. Con el orden por defecto no se veía, porque corren antes. Ahora un `@AfterEach` borra, **por
identificador y de la última fila a la primera** —el orden de las foráneas—, todo lo que la prueba insertó; por
identificador y no por nombre para no tocar nada ajeno, en particular los países y ciudades que siembra `V7` (el país que se
borra es el que la prueba creó con un código libre). Se comprobó en el orden por defecto y en el alfabético inverso.

**La regla que queda, y por qué**: una prueba que escribe en la base compartida de Testcontainers borra lo que inserta,
porque el fallo por orden no cae sobre su clase sino sobre **otras**, y de otra familia que las tres causas conocidas de
intermitencia —es determinista una vez fijado el orden—. Ver [[stack-spring-boot-4-particularidades]].

## La pantalla de los patrones de una orden de calibración (2026-12-14, lote 3)

Mergeada el 2026-12-14 por `bbd131ea` (rama `feat/work-order-calibration-standards-screen`, **9 commits, solo frontend**: 13
archivos bajo `malphasos-frontend/src/app/`, 1650 líneas añadidas y 23 quitadas; ningún endpoint, autoridad, migración ni
contrato nuevos). **Con ella el lote 3 de la calibración está completo** —captura de lecturas (`ba77c2ca`), editor del
catálogo (`0723511a`) y esta pantalla—, y lo que queda de la calibración **ya no es código**: las plantillas y las `U`
reales de cada tipo (lote 5) y renovar los seis patrones con el certificado vencido. Ver [[hoja-de-ruta-producto]].

**El problema.** `ordenes/:id/patrones` ofrecía, por tipo de equipo, los patrones que el catálogo admite en las
**verificaciones** del tipo. En una orden de calibración cuyo tipo tiene plantilla eso es falso: los que cuentan son los de
los **parámetros de la plantilla**, y solo llega a un reporte el patrón activo, con el certificado vigente hoy y con su `U`
declarada en la unidad del parámetro. El servidor lo decía desde `4eededf8` (2026-12-11, `parametros` en la respuesta de
los patrones de la orden); faltaba la pantalla, y el ingeniero elegía patrones que no llegaban a ningún parámetro sin
saberlo.

**Decisiones** (diseño `raw/docs/2026-12-14-patrones-de-la-orden-de-calibracion/design.md`, fuera de git):

1. **La elección sigue siendo por tipo de equipo**; los parámetros son una **lectura**. Decidido por el usuario el
   2026-12-11: el ingeniero carga una maleta por tipo, no por parámetro.
2. **Un tipo «se calibra en la orden» si su entrada trae `parametros` con algún elemento**, y el frontend no lo recalcula.
   Decidido por la sesión principal, como arquitecta, el 2026-12-14: el servidor ya lo decide (orden de calibración con
   plantilla declarada) y es la misma regla del reporte.
3. **El bloque de los tipos que solo se verifican no cambia** (`PatronesDeUnTipo`, sin tocarlo): no arriesgar la
   pantalla que ya funcionaba. En una orden de calibración lleva delante «Este tipo no tiene plantilla de calibración: sus
   reportes siguen la verificación metrológica.»
4. **El bloque nuevo ofrece la unión de los `admitidos` de los parámetros y, además, los ya elegidos** aunque no estén ahí,
   marcados, para poder quitarlos: un patrón admitido solo para verificar no llega a ningún parámetro y ofrecerlo engaña.
5. **Un patrón vencido o retirado se enseña y no se puede marcar** (sí desmarcar si ya estaba elegido, y una vez
   desmarcado no vuelve a marcarse); **uno vigente sin `U` en la unidad sí se puede marcar**, con el aviso de que no llega
   y un enlace a Catálogo › Patrones › Incertidumbres para registrarla. Es lo que el usuario pidió el 2026-12-11 («se
   muestran los no elegibles con su razón») y lo que acepta el servidor: el vigente sin `U` pasa, y solo rechaza añadir un
   retirado.
6. **El resumen «Parámetros de la plantilla» se calcula con lo marcado en pantalla, antes de guardar**, para que el aviso
   «el reporte no se podrá cerrar» responda en el acto.
7. **La regla «activo, vigente hoy, con `U` en la unidad» se escribe una vez**, en la función pura `llegadaDelPatron`
   (`features/equipment/elegibilidad-de-patron.ts`), con los motivos en el orden del servidor (retirado, vencido —sin fecha
   cuenta como vencido—, sin `U`; es `ReferenceStandard.incertidumbreParaCalibrarEl`). La usan esta pantalla y la ventana de
   patrones de la captura, **sin cambiar ni un texto ni un comportamiento de la ventana**: copiarla haría que las dos
   dijeran cosas distintas el día que cambie.
8. **La maqueta manda**: lienzo «Informe de calibración», página «Orden». Aprobada por el usuario («apruebo todo»).
   Diferencias aceptadas por la sesión principal: sin migas (la aplicación no las tiene), bloques ordenados por el nombre del
   tipo, casilla de 16 px (escala de 8) y los colores con los tokens de Tailwind; y donde la maqueta pone un texto de ejemplo
   para varios equipos se construye «N equipos en la orden».

**Lo que la pantalla hace** (reglas 1 a 17 del diseño, en resumen). Subtítulo «tipo de servicio · cliente · sede · fecha»;
por cada tipo, bloque de calibración si trae `parametros` y el de hoy si no; en una calibración, una línea final «No se
calibran ni se verifican: …» con los tipos que no muestran bloque. La cabecera de cada bloque nombra los equipos del tipo
en la orden (uno: UID, marca, modelo y serie; varios: «N equipos en la orden»), y **si el resumen de equipos falla sale sin
eso**, sin bloquear. Cada candidato se ficha con marca, modelo, serie, código, certificado y vencimiento; a la derecha, una
línea **por parámetro que lo admite** con su `U` y su `k` (2 si no están declaradas) o «sin U registrada»; y **un solo
motivo**, en rojo, por este orden: ya no está en el catálogo, no llega a ningún parámetro, retirado, certificado vencido,
sin `U` en ninguno de sus parámetros. Con `U` en un parámetro y sin ella en otro **no hay motivo**: lo dicen las líneas.
El resumen por parámetro nombra los marcados que llegan (con dos o más: «con varios patrones, la incertidumbre se calcula
con el de mayor U/k»), dice «Sin patrón elegido» si algún candidato llegaría, y en rojo que **el reporte no se podrá
cerrar** si ninguno llegaría. Guardar rehace lo marcado con la respuesta del servidor, avisa con `role="status"` y, si
falla, conserva lo marcado con un `role="alert"`; en una orden ejecutada o anulada todo va desactivado.

**Un hueco del diseño, encontrado por el constructor** (2026-12-14, regla 17 del diseño): el resumen «Patrones de la
visita» de la ficha de la orden (`patrones-de-la-visita.ts`) también llama a `pidePatrones`, y el diseño no lo nombraba. Un
tipo que solo se calibra, sin verificaciones y sin patrón elegido, quedaba fuera del resumen mientras la página le dibuja un
bloque. Ahora `pidePatrones(tipo, tipo.patrones, tipo.parametros)` —tercer argumento nuevo— es la misma regla en las dos
pantallas, y el hueco se escribió de vuelta en el diseño.

**Lo que encontró la revisión y la rama arregló** (cada uno con su prueba):

- **Lo marcado se llenaba una sola vez con lo guardado.** Si la orden cambiaba después —otra pestaña, otra persona, o el
  servidor poniendo solo el único patrón válido— la casilla seguía sin marcar y «Guardar los patrones» quedaba activo con un
  cambio que nadie hizo: guardarlo quitaba el patrón de la orden **y de cada reporte abierto**. Ahora lo marcado sigue a lo
  guardado mientras no haya nada sin guardar, y lo marcado a mano no se pisa (un `linkedSignal`; ver
  [[arquitectura-frontend-malphasos]]).
- **`[class.mt-1.5]` ponía `mt-1`**: Angular parte el nombre de un enlace de clase por los puntos, así que el aviso de
  guardado quedaba con otro margen del dibujado. Una clase con punto no se enlaza con `[class.x]`.
- **La columna de `U` se leía dos veces**: el nombre accesible de cada casilla era la fila entera, y esa columna, además,
  la describía (`aria-describedby`). La columna sigue siendo la descripción y deja de entrar en el nombre.
- **El botón de guardar soltaba el foco al guardar**, porque se desactivaba a sí mismo (WCAG 2.4.3): ahora lleva
  `aria-disabled` con el mismo aspecto, y el clic se ignora mientras no hay nada que guardar o el guardado va en camino.

**Verificado, y es de QA** (`qa-tester`, sobre la punta de la rama, cuyo árbol es el del merge; esta pasada de wiki no
corrió nada): frontend **1637 pruebas en 90 archivos**, cero fallos (eran 1592 en 88); **cada uno de los 9 commits
compila**; **68 mutaciones, 65 muertas, 1 equivalente y 2 supervivientes**, y las dos son huecos que **ya existían** en
`ventana-de-patrones.spec.ts`, no de esta rama: ninguna prueba tiene un patrón **retirado**, y ninguna tiene un patrón del
catálogo **sin vencimiento cuya copia en el reporte sí lo tiene**. Se registran como una fila de
[[deuda-tecnica-y-riesgos]], abierta. Backend sin tocar: sigue en 2911.

**Con datos de ejemplo, no reales.** Para probar el recorrido de punta a punta se sembró en la base de **desarrollo**, el
2026-12-14, una calibración de ejemplo: una plantilla **inventada** para un tipo de equipo y un patrón de ejemplo, con sus
dos incertidumbres. Con ella la aplicación produjo el PDF del informe de calibración. **No se probó el cierre** del
reporte con ese recorrido, y **ninguno de esos valores es real**: la plantilla y las `U` reales siguen siendo el lote 5.
Contado en solo lectura el 2026-12-14: `plantilla_calibracion` 1 fila (eran 0), `incertidumbre_patron` 2 (eran 0), 16
patrones activos de los que 6 tienen el certificado vencido (eran 15 y 6).

**Cómo se trabajó: el primer lote con el flujo nuevo.** La sesión principal fue la arquitecta y escribió el `design.md`;
cada agente lo leyó primero; `qa-tester` fue el único que corrió suites y el revisor trabajó en solo lectura; la pasada de
wiki llegó después del merge. El único hueco del diseño lo encontró el constructor (la regla 17) y se escribió de vuelta.

**Corregido el 2026-12-14, con rastro: las dos pasadas de wiki anteriores y el commit `e87ee7fb` escribieron «2026-12-11»**
para cosas que ocurrieron el **2026-12-14** (lo prueban las fechas de git: `85b5a009` y `6b9595b0`, a las 07:25 del
2026-12-14; `bb4639e7`, `e87ee7fb` y sus merges, ese mismo día). Los **commits dentro de las ramas** sí son del
2026-12-11; lo equivocado es la fecha **de los merges, de la medición de los 2911, de la recreación del servicio de
desarrollo y de la decisión de que la sesión principal sea la arquitecta**. Corregido, cada uno con su «decía», en
`CONVENCIONES.md` de la raíz («Quién hace el trabajo», la rama de `main`, la deuda, las ramas fuera de `main`, las
pruebas), en las secciones de esta nota que esas pasadas añadieron, en [[dockerfile-y-contenedores]],
[[stack-spring-boot-4-particularidades]], [[deuda-tecnica-y-riesgos]] e `index.md`; los encabezados de `log.md` no se
reescriben (es de solo añadir), y su corrección va en la entrada del 2026-12-14.

## «Elegir patrones», en una ventana sobre la ficha de la orden (2026-12-14)

Mergeada el 2026-12-14 por `e433fefd` (rama `feat/work-order-standards-window`, **8 commits, solo frontend**: 11 archivos
bajo `malphasos-frontend/src/app/features/workOrder/`, 932 líneas añadidas y 115 quitadas; ningún endpoint, autoridad,
migración ni contrato nuevos). Diseño: `raw/docs/2026-12-14-ventana-de-patrones-de-la-orden/design.md`, fuera de git.

**Pedido del usuario, el 2026-12-14**, tal cual: «quiero que la ventana de elegir los patrones [sea] una ventana
sobrepuesta de la orden como veníamos trabajando antes». «Elegir patrones», en el resumen «Patrones de la visita» de la
ficha de la orden, era un enlace que navegaba a `/ordenes/:id/patrones` y obligaba a volver; ahora es un botón que abre
una ventana sobre la ficha, con el marco de «Añadir equipos» (2026-12-09). El usuario aprobó el merge ese mismo día.

**Decisiones** (D1 a D7 del diseño, tomadas por la sesión principal como arquitecta sobre ese pedido):

1. **Mismo marco que «Añadir equipos»**: componente nuevo `VentanaPatronesDeLaOrden`, con el antetítulo «Orden N.º … ·
   cliente · sede» que pone la ficha, la equis que recibe el foco al abrir, Escape y `cdkTrapFocus`.
2. **Lo de dentro es la misma página**: `PatronesDeLaOrden` gana `enVentana` y la salida `cerrado`, y con `enVentana` no
   pinta ni el `<h1>` ni el subtítulo —la ventana ya los dice— y en vez del enlace «Volver a la orden» lleva un pie con
   «Cerrar». Nada de su lógica ni de sus bloques se duplicó. Es la segunda ventana construida así, tras `AgregarEquipos`.
3. **La ruta `/ordenes/:id/patrones` se queda**, con su guarda, para un enlace guardado; sin `enVentana` la página se
   pinta como antes (hay una prueba que vigila que la ruta siga, porque quitarla no rompía nada).
4. **Ancho según la orden**: 68rem en una orden de calibración, cuyos bloques miden hasta 64rem, y 52rem en las demás.
5. **Guardar un tipo no cierra la ventana**: puede haber varios tipos, y al cerrarla el resumen «Patrones de la visita»
   ya dice lo guardado, porque `OrdenApi.asignarPatrones` caduca la consulta que el resumen lee.
6. **Cerrar con casillas sin guardar las descarta, sin preguntar**, como hacen la página y las demás ventanas. **Queda
   para que el usuario decida** si se añade una confirmación; no se construyó.
7. **No se dibujó maqueta nueva**, y se le dijo al usuario: el contenido es la pantalla aprobada el 2026-12-14 y el marco es
   el aprobado el 2026-12-09.

**Lo que mide la ventana, decidido al construir**: lo que su contenido, como la ventana de «Elegir el patrón» de la
captura de la calibración, y el alto entero en un teléfono; «Añadir equipos» sigue a alto completo. Lo que se desplaza lleva
el fondo de papel de la página, para que los bloques blancos se distingan como en la maqueta aprobada, y cabecera y pie van
en blanco.

**Lo que encontró la revisión de código y la rama arregló** (cada uno en su commit, con su prueba):

- **El foco volvía a un botón que podía no estar.** Al cerrar una ventana de la ficha el foco volvía a quien la abrió, pero
  si la orden se ejecuta o se anula con la ventana abierta «Elegir patrones» y «Añadir equipos» desaparecen, y Safari y
  Firefox en macOS no enfocan un botón al pulsarlo, así que no queda nadie guardado: el foco caía en el cuerpo de la página
  y quien usa teclado o lector de pantalla perdía su sitio. Ahora vuelve a quien abrió **solo si sigue en la página**
  (`isConnected`), y si no al `<h1>` de la ficha, que lleva `tabindex="-1"`. Vale para las dos ventanas, porque el ayudante
  que recuerda el foco es común.
- **«Añadir equipos» no atrapaba el foco.** Con Tab se llegaba a la ficha que queda debajo y se podía abrir la ventana de
  patrones encima de ella, y como las dos guardaban a quién devolver el foco en el mismo sitio, la segunda pisaba a la
  primera. Ahora lleva `cdkTrapFocus`, como la de patrones.
- **El pie fijo tapaba el control enfocado**: el área con scroll lleva un `scroll-padding-bottom` del alto del pie.

**Verificado, y es de QA** (`qa-tester`, el 2026-12-14, sobre la punta de la rama, cuyo árbol es el del merge; esta pasada de
wiki no corrió nada): frontend **1668 pruebas en 90 archivos**, cero fallos (eran 1637 en 90: ningún archivo de prueba
nuevo); `ng build` en verde; `verify-commits.sh` pasó los **8 commits**; **mutaciones: 32 de 32 muertas sobre la primera
punta y 48 sobre la final**, con dos supervivientes que se cerraron con pruebas nuevas y dos equivalentes. Backend sin
tocar: sigue en 2911.

**Lo que no se verificó, y conviene decirlo**: **la pantalla real no se ha mirado en un navegador** —el navegador de la
sesión no tenía la sesión iniciada—; lo comprobado son aserciones sobre clases y foco en jsdom. El aspecto de la ventana
(alto que se ajusta, papel de fondo, pie al fondo en un teléfono) lo tiene que ver el usuario.

**Lo que queda abierto, a propósito** (ninguno se construyó): confirmar antes de cerrar con casillas sin guardar (decisión 6);
**cerrar con un guardado en vuelo pierde su mensaje de error**, porque el componente que lo pintaba ya no está; y **el marco de
las ventanas está copiado en unas once**, fila de [[deuda-tecnica-y-riesgos]].

**Lecciones para la próxima ventana**, con su porqué en [[arquitectura-frontend-malphasos]]: una ventana que encuadra una
página lo hace con `enVentana`; el foco vuelve a quien abrió solo si sigue en la página; una cadena de `flex-col` con
`flex-1` y no un `min-h-full` contra un padre sin alto; y una clase con corchetes se enlaza con `[class]` y la cadena
entera.

## Una lectura por punto: los puntos de una verificación, en orden y repetibles (2026-12-14, `V74`)

Mergeada el 2026-12-14 por `3882937c` (backend, rama `feat/one-reading-per-point`) y `a2ffe808` (pantallas, rama
`feat/one-reading-per-point-screens`), sobre `7b7f7f02`. Diseño: `raw/docs/2026-12-14-una-lectura-por-punto/design.md`, fuera de
git. Migración `V74__verification_points_in_order.sql`; ningún endpoint, autoridad ni código de error nuevos. Ver
[[esquema-bd-malphasos]] para el esquema, [[dominio-equipo-mantenimiento]] y [[dominio-reporte-servicio]].

**Pedido del usuario, el 2026-12-14.** Vio que «lecturas por punto» valía 1 en casi todas las verificaciones del catálogo y pidió
quitarlo: **en cada punto se toma una lectura**, también en los reportes anteriores y en los datos de la migración. Las cuatro
verificaciones que valían 2 —oxímetro de pulso adulto y pediátrico, en %SpO2 y en lpm— eran un artefacto: el oxímetro se verifica
con un simulador que recorre **85, 95, 98 y 98 %SpO2** y **80, 40, 80 y 140 lpm**, y como una verificación no admitía dos puntos con
el mismo valor, la carga metió el segundo 98 como «segunda lectura del punto 98». De ahí que los puntos pasen a ser una **lista
ordenada que admite valores repetidos**, en el orden que declara el catálogo (80, 40, 80, 140; **no** de menor a mayor).

**Decisiones** (D1 a D3 del usuario; D4 a D8 de la sesión principal como arquitecta):

1. **Sale `cantidadDatos` de todo** (esquema, dominio, API, formato de carga, pantallas). Una petición antigua que la mande se
   ignora; un paquete de carga que la traiga se rechaza al validar el esquema (`additionalProperties: false`).
2. **Los puntos son una lista ordenada con repetidos.** El orden **no viaja como campo en el API: es la posición en la lista**
   `puntos`, en la petición y en la respuesta; el dominio numera 1, 2, 3… al declarar y la base lo guarda en
   `punto_verificacion.i_orden`. Redeclarar los mismos valores **en otro orden** es una declaración nueva (retira y vuelve a crear).
3. **Las verificaciones por tomas** (`PATRON_EQUIPO_VARIABLE`: termohigrómetro, termómetro) **siguen libres** como antes.
4. **La migración no reescribe los reportes cerrados.** Los que traen dos lecturas en un punto se siguen leyendo e imprimiendo
   como se firmaron, porque `ReportDocument.Verificacion.cantidadDatos` **se queda como campo heredado y anulable**: no nulo → el
   documento se imprime **exactamente como antes** (lo prueba `LegacyReportSheetGoldenTest` con una hoja de oxímetro anterior a
   `V74`); nulo, que es lo que escriben los documentos nuevos → las filas van en el orden de los puntos del documento. **No subió
   la versión de `t_documento`.** Corregir esos reportes es un arreglo de los datos de la empresa, fuera del repositorio.
5. **Un borrador conserva en cada punto su primera lectura**, renumerada 1 (lo hace la migración).
6. **`secuencia` se queda** en el API y en el contenido: por tomas numera las tomas, como antes; en un punto vale siempre 1.
7. **Sin maqueta nueva**: el formulario del catálogo ya era una lista de casillas «Punto 1, Punto 2…» y solo pierde un control y una
   validación.
8. **Formato de carga** (`contracts/carga/`, módulo `dataload`): sin `cantidadDatos`; `puntos` y `puntosAnteriores` admiten
   repetidos; **cada lectura del historial va al siguiente punto todavía libre con su valor** —primero en `puntos`, después en
   `puntosAnteriores`, cada uno en su orden— y se guarda con `secuencia` 1. Si no queda ninguno libre, la carga se rechaza en esa
   lectura.

**Reglas nuevas del servicio.** Una segunda lectura en un punto responde 400 `ERR_SERVICE_REPORT_002` («En un punto se toma una sola
lectura, y se recibió la número M»); cerrar un reporte exige **una lectura por punto vigente**, con el mensaje «El punto 98 %SpO2
(posición 4) de Saturación no tiene lectura»; fuera de servicio sigue sin exigirlas. En la pantalla del reporte hay una casilla por
punto y la columna «N.º» dice **la posición del punto**, de modo que dos «98» se distinguen a la vista y no solo para el lector de
pantalla; las casillas de dos puntos del mismo valor se identifican por el identificador del punto, nunca por el valor.

**Lo que arregló la revisión, en las mismas ramas y en commits aparte** (B1 a B4 y F1, F2 del diseño):

- **B1. La migración no puede fallar por una `secuencia` rara.** Las conversiones `::int` sobre `lectura->>'secuencia'` podían abortar
  Flyway con una cadena o un booleano; ahora solo se evalúan tras comprobar `jsonb_typeof = 'number'`, se comparan como `numeric`, y una
  verificación de un borrador con una `secuencia` que falta o no es número **se deja como está**, igual que una cuyo `lecturas` no es
  un arreglo. Una prueba de migración por forma.
- **B2. Topes en el servidor**, hallazgo de seguridad anterior al lote: **100 puntos vigentes por verificación y 20 verificaciones por
  tipo**, en las dos peticiones (`@Size`) y en el dominio (para que valga también en la carga); `maxItems: 100` en `puntos` del
  formato de carga y **`puntosAnteriores` sin tope** (una verificación real tiene 198 retirados). Los retirados no cuentan.
- **B3. El rechazo de la carga dice algo que se pueda hacer**: si el tipo ya existía en MalphasOS, el paquete no lo cambia, así que el
  mensaje manda a declarar el punto antes en el catálogo; si viene en el paquete, a declarar otro en `puntosAnteriores`.
- **B4. El ejemplo de la guía ejercita el caso**: el tensiómetro de `ejemplo-1-catalogo.json` declara dos 300 en `puntosAnteriores` y
  su reporte de `ejemplo-3-historial.json` toma una lectura en cada uno.
- **F2. Las filas heredadas de `secuencia > 1` solo se pintan en un reporte que no se puede editar**: en un borrador el servidor las
  rechazaría en cada guardado.

**Lo que NO cambia**: las «lecturas por punto» de la **plantilla de calibración** (`V70`, `prueba_calibracion`) son otra cosa y
este lote no las tocó; la modalidad `EQUIPO_CONSTANTE` se conserva, con una lectura en cada punto (ninguna verificación de los datos la
usa).

**Verificado, y es de QA** (`qa-tester`, el 2026-12-14, sobre el árbol combinado `7b7f7f02` + `f991589a` + `0b07f594`, idéntico al de
`a2ffe808`; esta pasada de wiki no corrió ninguna batería): backend **2957** elementos `<testcase` en **242** XML de Surefire, cero
fallos (eran 2911 en 239); frontend **1683 pruebas en 90 archivos**, cero fallos (eran 1668 en 90); `ng build` correcto; los ocho
`npm run contrato:*` se regeneran sin diferencias. **Mutaciones: todas muertas salvo tres equivalentes** (M10, M28 y B1b). Medido por
la sesión principal sobre la base de desarrollo tras reconstruir los contenedores el 2026-12-14: Flyway en 74; 72 `CHECK` y 12 índices
únicos parciales (ver [[esquema-bd-malphasos]]); 592 puntos, 54 vigentes, todos con `i_orden` y ninguno repetido; el único borrador con dos
lecturas en un punto quedó con una; **la huella de los 7527 reportes cerrados (contenido y documento) es idéntica antes y después**.

**Hallazgo abierto, preexistente y sin arreglar**: un paquete de carga que nombra **dos veces la misma verificación dentro de un mismo
informe** pasa la validación y escribe dos lecturas en el mismo punto, porque `HistoryWriter` reinicia sus contadores por entrada. Fila
nueva en [[deuda-tecnica-y-riesgos]].

**Lo que queda pendiente, y no es de este lote** (decidido, no construido): el arreglo de datos de los oxímetros, fuera del repositorio
—sus puntos a 85, 95, 98, 98 y 80, 40, 80, 140; reasignar las tablas que cuadran; 99 → 98; regenerar el paquete de carga—. Hasta
entonces ninguna verificación de la base de desarrollo tiene dos puntos con el mismo valor.

### La calibración, rumbo decidido el 2026-12-14 (sin construir)

> **Construido el 2026-12-15, salvo el punto 3**: los puntos 1, 2 y 4 son `V75` (sección «Calibraciones compartidas y con familia», más abajo,
> mergeada por `08d8fa80` y `89e063af`). (Esta subsección decía «no hay código ni diseño cerrado de esto» hasta ese día.)
> **Y el punto 3 se construyó el 2026-12-16** (lote B, mergeado por `28f1a926`): ver «El informe de la familia de balanzas y los límites de su
> repetibilidad», al final. (Decía «sigue decidido y sin construir» hasta el 2026-12-16.)

Dicho por el usuario el mismo día, al hablar de lo que sigue; **no hay código ni diseño cerrado de esto**, y se anota para que no se
re-decida:

1. **Un solo motor de calibración con familias fijas en el código**, por ahora «Balanzas, básculas y grameras» y «Termohigrómetros y
   termómetros». Los demás equipos quedan **sin familia y no se calibran en el sistema**.
2. **La calibración se define una vez, con sus puntos, y se le asocian tipos de equipo** —hoy es al revés: una plantilla por tipo—.
   «Duplicar» copia una para cambiarle los puntos.
3. **El informe de la familia de balanzas lleva el dibujo del plato grande a la izquierda de la tabla de posiciones y la repetibilidad en
   columnas por carga**; termometría conserva el diseño aprobado. **Esto corrige la decisión del 2026-12-11 «sin dibujo del plato»**,
   solo para la familia de balanzas.
4. **Se descarta** la idea de que la plantilla de calibración herede de la verificación.

## Calibraciones compartidas y con familia: una calibración se define una vez (2026-12-14, `V75`)

Mergeada el 2026-12-15 por `08d8fa80` (backend, rama `feat/shared-calibration-templates`, 15 commits) y `89e063af` (pantallas, rama
`feat/shared-calibration-templates-screens`, 22 commits), sobre `6ce89ffe`; 123 archivos. Diseño: `raw/docs/2026-12-14-familias-de-calibracion/design.md`,
fuera de git. Migración `V75__shared_calibration_templates.sql`. Es el lote A del rumbo que el usuario dijo el 2026-12-14 (ver la subsección «La
calibración, rumbo decidido…», arriba): el lote B, el informe de la familia de balanzas, sigue sin construir. Ver [[esquema-bd-malphasos]] para el
esquema, [[dominio-equipo-mantenimiento]] para el agregado, [[dominio-reporte-servicio]] y [[arquitectura-frontend-malphasos]].

**Decisiones del usuario, el 2026-12-14** (D1 a D6; aprobó las seis maquetas, la propuesta de `V75` y los supuestos E4b, E5 y E7: «Sí, apruebo todo»):

1. **Un solo motor de calibración con familias fijas en el código.** Hoy dos: `BALANZAS` («Balanzas, básculas y grameras») y `TERMOMETRIA`
   («Termohigrómetros y termómetros», con los infrarrojos). Las familias no son datos: decidir con qué estructura nace una calibración y qué diseño de informe
   se imprime es de código, y una familia por tabla habría abierto la puerta a «familias» que nadie sabe imprimir.
2. **La calibración se define una vez y se le asocian tipos de equipo, no al revés.** Hasta `V74` la plantilla era del tipo y «Báscula de piso» y «Báscula
   de mesa» repetían la misma; cada cambio había que hacerlo en cada tipo.
3. **Los puntos son de la calibración.** «Báscula de piso, 40 a 120 kg» y «Gramera, 100 a 5000 g» son dos calibraciones de la misma familia; **«Duplicar»**
   copia una para cambiarle los puntos.
4. **Los demás equipos no tienen familia y no se calibran en el sistema.** No hay familia «General»: un tipo sin calibración sigue el flujo de verificación.
5. **Se quita la idea de heredar los puntos desde la verificación** (el «lote 2» de antes no se hace).
6. **El informe de la familia de balanzas es el lote B**, aparte y sin migración: el plato grande a la izquierda de la tabla de posiciones, la repetibilidad en
   columnas y la familia congelada al cerrar; termometría conserva el diseño aprobado. Este lote **no toca el informe**.

**Decisiones de diseño de la sesión principal, todas confirmadas por el usuario el 2026-12-14** (E1 a E9):

- **E1. Se conservan los nombres internos** —tabla `plantilla_calibracion`, agregado `CalibrationTemplate`, frontend `PlantillaDeCalibracion*`—; **en pantalla se
  llama «Calibración» / «Calibraciones»** (Catálogo › Calibraciones). Porque «calibración» ya nombra la sección de un reporte (`CalibrationRecord`,
  `CalibracionApi`) y las dos cosas no deben confundirse en el código.
- **E2. La asociación va en tabla propia**, `tipo_equipo_calibracion`, con el tipo como llave primaria: un tipo está en una calibración como mucho, y
  `EquipmentType` no se toca. Es parte del agregado `CalibrationTemplate`.
- **E3. La familia se elige al crear y no cambia**: decide el diseño del informe.
- **E4. Reglas de familia, en el servidor**: la unidad de cada parámetro es de las magnitudes de la familia (`BALANZAS`: `masa`; `TERMOMETRIA`:
  `temperatura` y `humedad_relativa`) y la prueba `POSICIONES` solo existe en `BALANZAS`. **E4b, decidido por el usuario**: en `BALANZAS` el parámetro es
  siempre «Masa» y su nombre no se puede cambiar, de modo que una calibración de balanzas tiene **exactamente un parámetro, llamado «Masa»**; la unidad sí se
  elige, entre las de masa. En `TERMOMETRIA` el nombre es libre y caben varios parámetros.
- **E5.** Un tipo que está en otra calibración **se mueve** al listarlo en esta (en la misma transacción), no se duplica ni se rechaza.
- **E6.** Un tipo con **borradores de calibración abiertos con datos** no entra, no sale ni se mueve de una calibración. «Con datos» = reporte `BORRADOR`,
  activo, con `t_contenido->'calibracion'->'parametros'` no vacío. Un borrador vacío no bloquea. Porque cambiar la estructura bajo las lecturas ya escritas las
  dejaría huérfanas.
- **E7.** Retirar una calibración deja sus tipos sin calibrar, y lo bloquea E6.
- **E8.** La estructura con la que nace una calibración de cada familia **la arma el frontend** (es un formulario sin guardar); el servidor solo valida E4.
- **E9.** Las lecturas **por tipo** se conservan (`GET /equipment-types/{id}/calibration-template…`): el reporte, la orden y la captura conocen el tipo, no
  la calibración. `CalibrationTemplateServicePort.templateOf(idTipo)` mantiene su firma y su semántica, y `report` y `work-order` no cambian de lógica.

**Del usuario, ya en pantalla:**

- **El EMP se escribe una vez por parámetro** («EMP ± (unidad)», obligatorio, junto a la unidad); al guardar, el frontend lo copia a cada punto y cada posición.
  El contrato, el dominio y el esquema no cambian —`emp` sigue siendo por punto y el informe lo imprime en cada fila—, y en cada prueba «EMP distinto por punto»
  (o «por posición») abre la columna para el caso raro. Ninguna norma exige el EMP por punto; OIML R 76 / NTC 2031 lo define por tramos de carga, y para eso queda la excepción.
- **En «Editar tipo de equipo», la fila «4 · Calibración» es un enlace, no un desplegable**: dice con qué calibración se calibra el tipo o «No se calibra en el
  sistema», y no se guarda con «Guardar cambios». Editar un tipo es una **ventana sobre la lista**, no una página.
- **Sin campo de alcance** en la calibración: la regla que dibuja dónde cae cada punto lo dice («No es el alcance del equipo»).
- El método de calibración va en su propia tarjeta y su campo **crece solo con el texto**, con contador «N de 2000 caracteres». Solo este campo.
- Elegidas en maqueta: la lista con «Editar» en negrita y «Duplicar» normal, como los protocolos; el bloque de tipos con buscador y guardado propio («Guardar tipos»,
  lo añadido sin guardar lleva «Por guardar»); los puntos de exactitud y repetibilidad con la **regla del alcance** en SVG; la prueba de posiciones con el **plato visto desde arriba**.

**Qué hace `V75`** (detalle y cifras en [[esquema-bd-malphasos]]): la plantilla gana identidad, nombre, familia y borrado lógico; `parametro_calibracion` apunta a la
plantilla por su identificador; nace `tipo_equipo_calibracion`. **El identificador de cada plantilla que ya existía es el de su tipo**, de modo que sus parámetros no
se reescriben y los reportes —que citan parámetros y puntos por identificador— no se tocan. Con **una guarda que tumba el arranque** si una plantilla vigente no cumple
las reglas de su familia (patrón de `V10`): lo que no se puede deducir no se adivina.

**API** (grupo `equipment`, una sola autoridad por operación: lecturas `equipment.read`, escrituras `equipment.write`): `GET`, `POST` y `GET/PATCH/DELETE {id}` de
`/calibration-templates`, `POST {id}/copies`, `PATCH {id}/equipment-types` (la lista completa de tipos, sin repetidos, hasta 500), `GET /calibration-templates/equipment-types`
y los patrones por calibración (`GET {id}/reference-standards`, `PATCH {id}/parameters/{idParametro}/reference-standards`). Códigos nuevos: `ERR_EQUIPMENT_027`
(calibración no encontrada, 404), `ERR_EQUIPMENT_028` (nombre repetido, 409) y `ERR_EQUIPMENT_029` (tipo con reportes abiertos con datos, 409, con el tipo y la cuenta en
el mensaje). **Un `PATCH` con `parametros: []` ya no retira** —retirar es `DELETE`—: es inválido. Topes: 50 parámetros, 200 puntos por prueba, 500 tipos por petición.

**Lo que la revisión arregló, en las mismas ramas** (ronda 1, seguridad y código; todo con su prueba):

- **`GET /calibration-templates/equipment-types` exige `equipment.write` y no `.read`**, porque cuenta los reportes abiertos de **todos** los clientes y el grupo
  `clients` tiene `equipment.read`. Esto rompía la regla «todo `GET` pide una autoridad `.read`» de `RestAuthorizationCoverageTest`; el arreglo fue **una excepción acotada**
  (`CONSULTAS_QUE_PIDEN_ESCRITURA`, una sola entrada, con su motivo y su prueba compañera) y **no bajar la autoridad**. Ver [[modelo-de-permisos]].
- **Concurrencia**: `findByIdForUpdate` antes de comprobar nada en `declare`, `retire`, `copy` y `assignTypes` (este bloquea también las calibraciones de las que salen tipos,
  en orden por identificador, y relee dueños); `save()` solo escribe nombre, método y parámetros, y `saveAssociation()` el estado y los tipos. Los tipos se escriben con
  un **`INSERT … ON CONFLICT DO UPDATE` nativo** y un `DELETE` de los que salen, para esquivar la trampa de Hibernate (los `INSERT` antes que los `DELETE`) al mover un tipo.
- **La guarda de `V75` se afinó en cinco casos**, con un conteo por caso: magnitudes mezcladas o fuera de las familias; masa con más de un parámetro vigente; masa cuyo único
  parámetro no se llama «Masa» (si solo difiere en mayúsculas o espacios se renombra); termometría con `POSICIONES` vigente; dos vigentes que quedarían con el mismo nombre.
  **Una retirada nunca detiene**: queda retirada, sin tipo, `BALANZAS` si algún parámetro suyo es de masa y `TERMOMETRIA` si no. De paso arregló que una de temperatura con un
  parámetro de masa retirado saliera `BALANZAS`.
- **Retirar conserva los parámetros** (solo vacía los tipos y apaga `b_estado_activo`), así una retirada se sigue leyendo entera; una retirada se rechaza **en el servicio** con 400
  `ERR_EQUIPMENT_007` antes de llegar al dominio, porque el advice no mapea `IllegalStateException` (sería un 500). La copia trae **solo los patrones admitidos que siguen vigentes**.
- **El contrato marca como anulables** `id`, `nombre`, `familia` y `metodo` de la respuesta de «sin declarar» y `calibracion` del tipo: es OpenAPI 3.1 y springdoc pierde `nullable`,
  así que se escribió `types = {"string","null"}` y un `NullableReferenceCustomizer` nuevo, en `bootstrap`, que reescribe la referencia como `oneOf`.
- **Frontend**: `app-buscador` emite `elegida` solo desde `elegir()` (antes añadía «Termómetro» al escribir camino de «Termómetro infrarrojo»); el rótulo «Usados hace poco» y la lista alta
  van **apagados por defecto** y solo los enciende el bloque de tipos, porque el buscador lo usan **19 plantillas** y las otras pantallas tienen que seguir idénticas; una opción desactivada no
  se elige al escribir su nombre; el «Quitar» de un tipo con reportes abiertos con datos va apagado con `aria-disabled`; «Guardar tipos» pone el resultado en la caché con `setQueryData`;
  el formulario se reactiva al reutilizar el editor de una calibración a otra.

**Verificado, y es de QA** (`qa-tester`, el 2026-12-14, sobre `main` más las dos ramas con sus pruebas, puntas `000a2db4` y `2d380f15`, que son los segundos padres de los dos merges; esta pasada
de wiki no corrió ninguna batería): backend **3108** elementos `<testcase` en **249** XML de Surefire con `target` borrado, cero fallos (eran 2957 en 242); frontend **1734 pruebas en 91
archivos**, cero fallos, y `ng build` sin avisos (eran 1683 en 90); los ocho `npm run contrato:*` se regeneran sin diferencias; los 15 commits del backend y los 22 del frontend construyen
uno a uno (`verify-commits.sh`). **Mutaciones**: unas 50 del backend y 37 del frontend, todas mueren; **tres huecos que QA cubrió con pruebas** (el tope de 500 tipos antes de bloquear, el tipo
retirado que no pide su calibración, «Usados hace poco» en el buscador de tipos) y **una superviviente equivalente** (la guarda de reportes abiertos en `TiposDeLaCalibracion.anadir`, a la que
ningún camino de la pantalla llega). **Sin comprobar por QA**: dos transacciones del servicio a la vez (el bloqueo se prueba en el adaptador) y la maqueta píxel a píxel.

**Dos lecciones de QA**, para quien escriba la próxima prueba:

- **Una prueba nueva leía una ciudad cualquiera** (`CalibrationDraftsAdapterTest`) y la punta del constructor **no** estaba en verde sola: tres errores cuando otra clase vaciaba `ciudad` antes que
  ella. Es la misma familia que la de `ExistingRecordsAdapterTest` (2026-12-11): **una prueba que necesita una fila ajena la crea o la busca de forma que no dependa de qué clase corrió antes**.
  Arreglada en la prueba (`34b45d72`) y comprobada también en orden alfabético inverso (3107 en 249 la rama sola).
- **El arnés de mutaciones, al restaurar el archivo con su fecha vieja, dejaba a Maven reutilizando el `.class` mutado**: compara fechas, y lo restaurado parecía más viejo que la clase
  compilada. **Al restaurar hay que refrescar la fecha del archivo** (`touch`), además de comprobar con `cmp` que quedó como estaba. Es la sexta lección del arnés, junto a las cinco del
  `CONVENCIONES.md` de la raíz.

**Medido por la sesión principal sobre la base de desarrollo tras aplicar `V75`, el 2026-12-15** (solo lectura; esta pasada de wiki repitió los conteos y salieron iguales, ver
[[esquema-bd-malphasos]]): Flyway en 75; 42 tablas (eran 41), 74 `CHECK` (eran 72), 58 foráneas ninguna compuesta (eran 57) y 13 índices únicos parciales (eran 12). La única calibración,
«Termohigrómetro digital», quedó en `TERMOMETRIA`, vigente, con **1** tipo asociado y sus **2** parámetros; **los 7557 reportes tienen la misma huella antes y después**; cero errores en el log del
backend.

**Lo que queda abierto, aceptado en la revisión y sin arreglar** (filas nuevas en [[deuda-tecnica-y-riesgos]]): las dos listas de calibraciones hacen N+1 consultas y no paginan; hay una ventana entre
comprobar E6 y guardar frente a un ingeniero que escribe su primera lectura (la cubre «parámetro obsoleto»); dos altas simultáneas del mismo tipo **sin dueño** en dos calibraciones dejan ganar a la segunda,
con un interbloqueo raro posible que PostgreSQL aborta, y asignar patrones no bloquea la fila; los identificadores de la ruta van directos a la URL del API en el frontend; y
`PersonAccountResponse.nombreUsuario` pierde `nullable` en el contrato, igual que lo perdían los de esta rama antes del arreglo. Las dos ventanas nuevas (nueva calibración y duplicar) copian el marco de
ventana: **se amplió la fila del marco copiado**, no se añadió otra.

**Decidido y sin construir** el 2026-12-15: el **lote B**, el informe de la familia de balanzas, sin migración (ver «La calibración, rumbo decidido…»). **Construido el 2026-12-16**: ver la sección del final. **Y el lote 5 de la calibración cambia de forma**: ya no es «sembrar la
plantilla de cada tipo» sino crear las calibraciones de cada familia y asociarles tipos, con las `U` reales de los patrones; sigue siendo datos, de la gente de la empresa.

## El informe de la familia de balanzas y los límites de su repetibilidad (2026-12-14 y 2026-12-15, mergeado el 2026-12-16)

Tres merges sobre `f302c593`, sin migración, sin endpoints, sin códigos de error ni autoridades nuevas: `28f1a926` (`feat/scale-family-report`, 9 commits, el informe),
`6c703f5c` (`feat/scale-repeatability-limits`, 4, el agregado) y `1f77c60a` (`feat/scale-repeatability-limits-screens`, 3, el editor); 32 archivos, 3255 líneas añadidas y 88 quitadas.
Diseños, fuera de git: `raw/docs/2026-12-15-informe-de-balanzas/design.md` y `raw/docs/2026-12-15-limites-de-repetibilidad/design.md`. Es el **lote B** del rumbo que el usuario dijo el
2026-12-14 (ver «La calibración, rumbo decidido…»). Ver [[dominio-reporte-servicio]] para el informe y [[dominio-equipo-mantenimiento]] para el agregado.

**Decisiones del usuario** (el plan y la maqueta `Gen-Balanza-2-Rep-A`, aprobados el 2026-12-14; los límites, el 2026-12-15: «sí, déjalo en máximo 3 puntos y 5 a 10 tomas»):

1. **El diseño propio es solo de la familia `BALANZAS`.** `TERMOMETRIA` conserva el informe aprobado **(hasta el 2026-12-16: desde entonces lleva el suyo, con la fila «Patrón» —al principio con el patrón en cada toma y, desde la noche de ese día, con una lectura por punto—; ver abajo)**. **Esto corrige la decisión del 2026-12-11 «sin dibujo del plato»**, que valía para todo equipo;
   ahora vale solo cuando el diseño no puede dibujarlo (abajo).
2. **Posiciones**: el plato visto desde arriba (200 × 200), en el sitio de la gráfica de esa prueba, y la tabla a su derecha con el mismo número en cada fila. **Cada posición se sitúa por su nombre**,
   con la regla que ya usa la captura (`lugar`, en `bloque-de-parametro.ts`): sin tildes ni mayúsculas, `adelante|delante|frente` abajo y `atrás|fondo` arriba, `izquierda` y `derecha`
   a los lados, «centro» al medio. **Si un nombre no se deja situar, si es nulo o si dos caen en el mismo sitio, la prueba sale como antes**: tabla y gráfica, sin dibujo. Lo de «dos en el mismo
   sitio» no estaba en la captura y es a propósito: dos círculos montados no dicen nada («Adelante izq.» y «Adelante der.», que la regla manda al mismo punto, es el caso). El plato va siempre en tinta: una posición
   no conforme se dice en la tabla, como hoy.
3. **Repetibilidad en columnas**: con de 1 a 3 puntos, una columna de lecturas por punto, los resultados al centro y una gráfica angosta (200) a la derecha; con más, en renglones como hoy
   (`CARGAS_EN_COLUMNAS = 3`). Hay tantas filas de lectura como `repeticiones`, también en un borrador a medias, y un valor que falta sale como «—». **Los textos salen de las mismas funciones que
   las filas de antes: no se recalcula ni se redondea nada.** Se sigue diciendo «puntos» y no «cargas», aunque la maqueta diga «5 cargas».
4. **La familia se congela en el documento al cerrar.** `CalibrationSnapshot.familia`, texto y anulable, al final del record; `t_documento` **sigue en la versión 4** (una clave anulable más, como
   `aclaracionCalibracion` en `V73`). Es texto y no el enum por la misma razón que `forma`: un documento congelado se tiene que poder leer aunque el código cambie su enum. **Un cerrado sin familia —anterior a este
   lote— o con una desconocida se imprime con el diseño genérico, y ningún cerrado se reescribe**; un borrador usa la familia de la calibración de hoy. El método que lo dice (`esDeBalanzas()`) no lleva prefijo
   `is`/`get`, para que Jackson no lo escriba en el documento, y una prueba lo comprueba.
5. **Límites de la repetibilidad, solo en `BALANZAS`**: de **1 a 3 puntos** y de **5 a 10 lecturas** por punto, en el agregado (400) y en el editor. `TERMOMETRIA` sigue en de 2 a 30 lecturas y hasta 200
   puntos; exactitud y posiciones no cambian en ninguna. **(Decía eso hasta el 2026-12-16: `TERMOMETRIA` tiene desde entonces los mismos
   límites, de 1 a 3 puntos y de 5 a 10 lecturas; ver abajo.)** **Por qué**: la guía EURAMET cg-18 v4 (5.1) pide al menos una carga y 5 repeticiones (3 desde 100 kg), y la del INM para alta capacidad, n ≥ 3; con
   tres puntos el informe cabe siempre en el diseño de columnas. **La NTC 2031 no se leyó** (es de pago): los límites no se apoyan en ella. **Se descartó** una tabla única para de 4 a 6 cargas; los renglones
   se conservan solo como salida para un documento que traiga más.
6. **`rehydrate` y «Duplicar» no validan los límites**: una calibración que ya los pase se lee entera, y se corrige al guardarla (la pantalla dice el problema y no recorta nada). En desarrollo no hay
   ninguna calibración de balanzas (2026-12-15).

**Qué se construyó**:

- **`CalibrationFamily`** dice, por familia, su mínimo y su máximo de repeticiones y su máximo de puntos de repetibilidad (`BALANZAS` 5, 10 y 3; `TERMOMETRIA`, los topes generales).
  `CalibrationTemplate.exigirLaFamilia` lo comprueba sobre los puntos **vigentes** (los retirados no cuentan): «La repetibilidad de «Masa» lee entre 5 y 10 veces por punto en una calibración de
  «Balanzas, básculas y grameras»» y «… tiene como mucho 3 puntos en …», ambos `IllegalArgumentException`, el 400 de siempre.
- **El informe**: `CalibrationPlate` (pura, sitúa y numera), `CalibrationSheet.Prueba` con `plato` o `columnas`, nunca los dos; `CalibrationChart.Grafica` lleva su ancho (300 o 200) y de él sale el borde
  derecho, con la leyenda de la angosta terminada en «±EMP»; la plantilla no conoce las familias, solo mira si `prueba.plato` o `prueba.columnas` existen. El guion de paginación **no cambió**: la tabla del plato no se
  parte (nueve posiciones como mucho) y los resultados con la gráfica y la nota van con el último trozo.
- **`CalibrationColumnsFit`** decide columnas o renglones **estimando el ancho con las medidas de la fuente que usa Gotenberg**, y no con una cifra a ojo: la columna de lecturas crece y la gráfica cede.
  Tras ese arreglo la báscula de la maqueta (5 + 5 posiciones + 3 × 10) quedó **sin un píxel de diferencia** con ella y ocupa una hoja de parámetro.
- **El editor del catálogo** (`plantilla-de-calibracion.ts`, `calibracion.html`): `Familia` gana `repetibilidad: { minimo, maximo, puntos }`; el campo de lecturas dice «Entre 5 y 10» (con `aria-describedby`),
  «Añadir punto» se desactiva al llegar al tope y al lado dice «Máximo 3 puntos». Una calibración que ya pase del tope se ve entera y la lista de problemas lo dice. Los topes generales vuelven al cambiar
  de una calibración de balanzas a una de termometría en el mismo editor.

**Verificado, y es de QA** (`qa-tester`, sobre el árbol combinado de los tres merges; esta pasada de wiki no corrió ninguna batería): backend **3191** elementos `<testcase` en **257** XML de Surefire, cero fallos,
**también en orden alfabético inverso** (eran 3108 en 249); frontend **1746 pruebas en 91 archivos**, cero fallos (eran 1734 en 91); `ng build` correcto; los ocho `npm run contrato:*` se regeneran sin
diferencias. **Y el cuerpo del HTML de 30 informes de los demás tipos es idéntico, byte a byte, al de `main`**: es la prueba de que el diseño nuevo no toca a los otros.
**Medido por la sesión principal tras reconstruir los contenedores**: Flyway sigue en 75, los 7557 reportes tienen la misma huella que antes y el log del backend no trae errores. **No hay ninguna calibración de
balanzas en desarrollo, y no se vio el informe en un navegador**: lo que se comprobó es el HTML y la medida en Chromium con Gotenberg, no la vista de una persona.

**Dos lecciones**, para quien escriba la próxima prueba:

- **Una prueba del constructor ponía el nombre nulo junto a «Centro», y quien rechazaba era la regla de «dos en el mismo sitio», no la del nulo**: la regla del nulo no tenía prueba, y lo halló una
  mutación. Es la forma de siempre —cobertura alrededor y ninguna sobre la regla—: un caso de rechazo se construye de modo que **solo** la regla que prueba pueda rechazarlo.
- **Comparar el cuerpo del HTML de los demás informes byte a byte contra `main` es la forma de probar que un diseño nuevo no toca a los otros.** Una prueba de «se parece» o de «sigue pasando» no lo dice; esta sí, y
  cuesta una corrida con ejemplos de cada tipo.

**Lo que queda abierto** (filas nuevas en [[deuda-tecnica-y-riesgos]]): la marca de conformidad de una celda está escrita **cuatro veces** en la plantilla del informe de calibración (la fila de
exactitud y posiciones, la de la repetibilidad en renglones, la columna de la repetibilidad y la tabla del plato; contadas con `grep` el 2026-12-16); y la etiqueta «−0,001» del eje de la gráfica, un defecto ya conocido, **sale sin su signo** y **se arregla
en el lote del patrón leído en cada toma, en construcción**.

**En construcción y sin mergear** (cuatro ramas, no están en `main`): el patrón leído en cada toma de la repetibilidad, con el informe de termometría, y la firma del recibido desde la orden.
**(Dejó de ser cierto el 2026-12-16: las cuatro entraron ese mismo día, y la etiqueta «−0,001» del eje quedó arreglada. Ver las dos secciones siguientes.)**

## El patrón en cada toma, y el informe de termometría (2026-12-15, mergeado el 2026-12-16)

> **Corregido el 2026-12-16 por la noche, por decisión del usuario: todo lo que esta sección dice del patrón en cada toma dejó de ser vigente ese mismo día.** El usuario dijo: «me equivoqué, en termohigrómetro no se toma
> el patrón en cada toma, se hace una sola vez y se dan los valores de equipo». Se quitaron del código `lecturasPatron`, `mediaPatron`, `admitePatronPorToma` y el informe «por tomas»; **sigue en pie solo lo que no
> depende de eso**: los límites de `TERMOMETRIA` (decisión 3), la etiqueta del eje arreglada y la deuda que cerró. Los merges de esta sección (`fdd82b8a`, `c538b496`) **no salieron en ninguna versión y ningún reporte,
> abierto ni cerrado, usó el patrón en cada toma** (consultado en la base de desarrollo ese día). Lo que cambió, y por qué, en «El patrón se lee una vez por punto…», al final de esta nota. **El resto de la sección
> se conserva tal como se escribió el 2026-12-16 por la tarde, como registro de lo que se creyó y se construyó.**

Dos merges sobre `dcf3f4b0`, sin migración: `fdd82b8a` (`feat/standard-reading-per-take`, 15 commits, el servidor) y `c538b496` (`feat/standard-reading-per-take-screens`, 11, la pantalla y el contrato);
56 archivos, 4864 líneas añadidas y 508 quitadas. Diseño, fuera de git: `raw/docs/2026-12-15-patron-en-cada-toma/design.md`. **Cambia el contrato de `reports`** (`contracts/openapi/reports.json`), sin endpoint,
autoridad ni código de error nuevos. Ver [[dominio-reporte-servicio]] para el cálculo y el informe y [[dominio-equipo-mantenimiento]] para los límites.

**Decisiones del usuario** (el informe: «si me gusta así el informe»; la captura: «sí, apruebo la captura, constrúyelo», ambas el 2026-12-15, con las maquetas `Gen-TH-2`, `Gen-TH-3`, `Gen-TH-4` y `Cap-Termohigrometro`):

1. **(Corregida esa noche: el patrón se lee una vez por punto, también en la repetibilidad.)** **En la repetibilidad de un punto libre (sin valor nominal) el patrón se lee en cada toma**, al lado del equipo. **Esto corrige la decisión del 2026-12-10 «una lectura del patrón por punto» (`V71`)**, solo
   para la repetibilidad: en la **exactitud sigue siendo una lectura del patrón por punto**.
2. **(Corregida esa noche: `E` es la media del equipo menos la lectura del patrón, y `s`, la de las lecturas del equipo.)** **El error es la media de las diferencias** `equipo − patrón` de cada toma, y **`s` se calcula sobre esas diferencias**. Con el patrón constante da **exactamente lo mismo que antes** —el caso particular de
   la misma regla—, y es lo que se probó con los ejemplos que había, también con un atajo que QA mutó (abajo).
3. **`TERMOMETRIA` tiene los mismos límites que `BALANZAS`**: de 1 a 3 puntos de repetibilidad y de 5 a 10 lecturas por punto. **Esto corrige** lo del lote B, que dejaba la termometría en de 2 a 30 lecturas y
   hasta 200 puntos. Una calibración de termometría que ya los pase se lee y se corrige al guardarla, como las de balanzas; la de ejemplo de desarrollo cabe (10 lecturas).
4. **(Corregida esa noche: una fila «Patrón» en la cabecera de la tabla de lecturas, no una columna por toma.)** **El informe de termometría**: lecturas a la izquierda (Patrón y Equipo por punto), resultados a la derecha y la gráfica debajo de ellos, a alturas normales —no se estira hasta el pie—.
5. **(Corregida esa noche: el cuadro por punto lleva «Lectura del patrón» una vez y debajo las tomas del equipo.)** **La captura**: un cuadro por punto, con dos casillas por toma y sus resultados debajo.

**Qué se construyó**:

- **`PointRecord` gana `lecturasPatron`** (lista de `PointReading`, vacía por defecto, con las reglas de `lecturas`: numeradas, sin repetir, ordenadas). La pareja de una toma es la misma `secuencia` en las dos
  listas. Van aparte y no como campo de `PointReading` **porque una toma a medias —solo el patrón— se tiene que poder guardar**. `CalibrationSnapshot.Test.admiteLecturaPatron(punto)` queda en «libre, sin
  posición y **de una sola lectura**» y nace `admitePatronPorToma(punto)`, «libre y `REPETIBILIDAD`»: **siguen siendo la única definición de la regla**.
- **`GumCalculator`** recibe, por punto, una lista de referencias del mismo largo que las lecturas (la de una sola referencia es el caso particular, todas iguales); `calculo` **sigue en `GUM-1`** porque la forma de
  la cuenta es la misma. La conformidad es exacta, `|Σd| ≤ n·EMP`, sin pasar por medias que no terminan.
- **API**: `puntos[].lecturasPatron: [{secuencia, valor}]` en el `PATCH` del parámetro; 400 `ERR_SERVICE_REPORT_002` si va en un punto que no la admite, si `lecturaPatron` va en uno de repetibilidad o si la
  secuencia pasa de las repeticiones. El `GET` y la respuesta del `PATCH` traen `lecturasPatron` (siempre, vacía si no hay) y, en lo impreso, `mediaPatron` (texto, anulable, a la posición de la `U` como la media del equipo).
- **Sin migración**: `t_contenido` **sigue en la versión 2** con una clave opcional (`lecturasPatron`, como `lecturaPatron` en `V71`) y `t_documento` **en la 4**, con una clave anulable. **Los cerrados no se reescriben
  ni se recalculan distinto**, y un cerrado con la lectura única en un punto libre se imprime con los renglones de antes.
- **Un borrador con la lectura única en un punto libre de repetibilidad es `obsoleto`**: se ve y se vuelve a enviar. **No se reparte esa lectura entre las tomas, porque sería inventar**. El texto de obsoleto dejó de
  culpar solo a la plantilla: «cambió la calibración del catálogo o la forma de tomar sus lecturas; hay que volver a enviar el parámetro».
- **El informe**: `CalibrationSheet.Prueba` gana `tomas`, excluyente con `plato` y `columnas`. Sale si la familia congelada es `BALANZAS` o `TERMOMETRIA`, hay de 1 a 3 puntos y alguno es libre con patrón por toma;
  con todos nominales, `columnas`, ahora también en termometría; en lo demás los renglones de hoy. **Nada medido se pierde en el papel**: si la tabla por tomas no cabe, los renglones llevan **los dos bloques,
  patrón y equipo**. La frase de «Incertidumbre de medición» dice, si algún punto lleva patrón por toma, «en la repetibilidad la de la media de las diferencias entre el equipo y el patrón (s / √n)». El guion de
  paginación no cambió; con 10 tomas, 5 puntos de exactitud y 3 de repetibilidad un parámetro ocupa una hoja (medido en la maqueta: acaba a 205 px del pie).
- **La etiqueta «−0,001» del eje, que salía sin su signo, quedó corregida**: `CalibrationChart.izquierda` mueve el eje lo que haga falta para que quepa la etiqueta más larga (estimada con el ancho de cada signo de
  Archivo a 12 px, hacia arriba), con tope de la mitad del ancho dibujado para que a los puntos les quede hueco. Una gráfica cuyas etiquetas ya cabían no se mueve. **Cierra la fila de deuda** que el lote B abrió
  ([[deuda-tecnica-y-riesgos]]). Es el defecto de siempre: un signo perdido en un informe es un dato falso.
- **La captura** (`bloque-de-parametro.*`): con algún punto libre en la repetibilidad, un cuadro por punto con filas Toma / Patrón / Equipo, «7 de 10» en la cabecera (la toma cuenta cuando están las dos lecturas),
  y debajo la media de los dos, el error, la desviación, la `U` y el resultado, **los impresos del servidor**, «—» hasta que el punto esté completo. El foco sigue el DOM (patrón, equipo, toma siguiente; un punto
  entero antes que el otro) y cada casilla dice «Patrón, toma 3 del punto R1 de Temperatura». Pegar un bloque de dos columnas llena patrón y equipo desde esa casilla hacia abajo. El guardado por bloque, la cola, «Volver a
  guardar» y el formulario que no crea controles nuevos se conservan.

**Verificado, y es de QA** (`qa-tester`; esta pasada de wiki no corrió ninguna batería): sobre el árbol combinado con `main`, servidor **3276** elementos `<testcase` en **260** XML de Surefire, cero fallos,
también en orden alfabético inverso; pantalla **1774** pruebas en **91** archivos, cero fallos; `ng build` correcto; **22 commits construidos uno a uno**. Eran 3191 en 257 y 1746 en 91. **43 mutaciones del servidor y
15 de la pantalla**: tres huecos reales, ya cubiertos —el atajo del patrón constante en `GumCalculator`, un cierre de la versión 3 leído como borrador y un reporte cerrado de antes en la captura— y cinco equivalentes.
**Sin mutar** (para la ronda completa antes de la versión): los conteos y textos del avance, las etiquetas ARIA, el `aria-disabled` de «Volver a enviar», el rótulo «nominal», el texto de la familia y la disposición
y el foco de los cuadros. **Aceptado**: un cerrado de `BALANZAS` con puntos libres y la lectura única pasaría de columnas a renglones, con los mismos valores; no hay ninguno, porque la familia se congela desde el
2026-12-16 y en desarrollo no hay calibraciones de balanzas.

**Dos lecciones**:

- **Dos ramas que git une sin conflicto pueden contradecirse.** Una prueba del lote de balanzas esperaba los límites viejos de la termometría; la rama del patrón por toma los cambió, y **ninguna de las dos
  puntas estaba mal sola**. Solo la vio la suite del **árbol combinado**, y por eso QA corre ahí antes de cada merge; la rama se rebasó sobre `main` para corregir esa prueba.
- **Un atajo para el caso conocido hay que mutarlo.** El patrón constante «da lo mismo que antes» y por eso alguien lo programó como atajo; ninguna prueba distinguía el atajo de la regla general hasta que QA lo
  desactivó. Si un caso particular tiene su propio camino, tiene que tener su propia prueba.

## Cerrar en una ventana y firmar desde la orden (2026-12-15, mergeado el 2026-12-16)

Dos merges encima del lote anterior, sin migración: `abddda1e` (`feat/sign-receipt-from-order`, 10 commits, el servidor) y `720edd3b` (`feat/sign-receipt-from-order-screens`, 10, la pantalla y el contrato);
39 archivos, 3620 líneas añadidas y 1744 quitadas. Diseño, fuera de git: `raw/docs/2026-12-15-cierre-en-ventana/design.md`. Mismas autoridades (`report.write`). Ver [[dominio-reporte-servicio]],
[[dominio-orden-trabajo]], [[arquitectura-frontend-malphasos]] y [[sistema-de-diseno-malphasos]].

**Decisiones del usuario** (propuesta suya el 2026-12-15, «que la firma se dé justo después del cierre… y que ya en la ventana de la orden se den los botones»; aprobada con las maquetas `Orden-Firmas`,
`Orden-VentanaFirma`, `Orden-CerrarReporte`, `Orden-Movil` y sus gemelas: «Me gusta, aplícalo»):

1. **La firma de quien recibe sale del reporte y se da en la ficha de la orden**: un reporte, un área o la orden.
2. **Solo se firma un reporte finalizado.** El área se firma cuando todos sus reportes están finalizados; la orden, cuando lo están todos. **Esto corrige** «quien recibe firma antes o después de cerrar» (RF-18,
   `V39`) y «en los reportes abiertos o cerrados» (RF-21, 2026-10-30), y la frase de la captura de la calibración del 2026-12-11 («se puede firmar antes o después de cerrar»).
3. **Los tres tipos de reporte se cierran en la misma ventana** (`VentanaDeCierre`): resumen y confirmación, sin firma, que dice que la firma se pide en la orden.
4. **Los botones de la ficha de la orden van con icono y sin borde**; uno apagado no lleva fondo ni borde, solo el icono y el texto en gris, para que no parezca que se puede pulsar. Ver [[sistema-de-diseno-malphasos]].
5. **Si quien recibe no está registrado, se escriben nombre, cédula y cargo**; solo el nombre es obligatorio y no se crea una persona, como hasta ahora.

**Qué se construyó**:

- **`ServiceReport.signReceipt` y `signReceiptAs` comparten una guarda** (`exigirFirmable`): activo, **finalizado** y sin firma; un borrador responde 409 `ERR_SERVICE_REPORT_003`, «Solo se firma el recibido de un
  reporte cerrado». **Sale `PATCH /reports/{id}/handover`** con su comando, su petición, `recordHandover`, `ServiceReport.recordHandover` y el evento `ServiceReportHandedOverEvent`: ninguna pantalla lo usa y quien
  recibe queda dicho al firmar. **Lo escrito en borradores de antes se lee y se imprime igual, y los borradores que ya tenían firma la conservan**: al cerrarse quedan firmados.
- **`SignReceiptRequest.idsReportes`**: obligatorio con `AREA` y `ORDEN` (400 si falta), como mucho **500**, sin repetidos ni nulos y con el de la ruta dentro; con `REPORTE`, nulo o solo el de la ruta. **El servidor
  firma exactamente esos, todo o nada**: de la misma orden que el de la ruta, activos, finalizados y sin firma; si uno no, 409 «La lista de reportes cambió…». En `ORDEN`, además, ninguno activo sin cerrar en la
  orden y la lista es la de todos los que faltan; en `AREA`, ninguno activo sin cerrar cuyo equipo esté hoy en el área de alguno de la lista. Si falta cerrar alguno, 409 diciendo cuántos.
- **La orden**: una franja «Firma de quien recibe» (cuántos van, qué falta y «Firmar orden (n)»; sin nada por firmar dice «✓ 8 de 8» y no hay botón), cada área con su botón o «✓ Área firmada» y cada fila con su estado,
  Firmar y Ver. Los tres abren **la misma ventana** (`VentanaDeFirma`): los reportes que se firman, quién recibe —un supervisor del cliente u otra persona— y el lienzo de la firma. La orden anulada o una cuenta sin
  `report.write` no enseña ningún botón de firmar. **En el reporte**, tras cerrar, la ficha dice «Falta la firma de quien recibe» con enlace a la orden o «Firmó X el …»; `EntregaDelEquipo` salió de la ficha
  (su formulario de quién recibe y su lienzo pasaron a la ventana de la orden: `quien-recibe`). «También firma el recibido», en la aprobación, sigue, y solo con reportes cerrados y sus identificadores.

**Qué hallaron las dos revisiones (2026-12-15), independientes, y coincidieron**: nadie de otro cliente puede firmar ni ver nada, y **dos firmas a la vez se pisaban en silencio**: la comprobación de «ya firmado» es en
memoria y el guardado reescribe la fila entera, de modo que dos peticiones que leyeran a la vez firmaban las dos y gana la segunda. Se corrigió así:

- **`signReceipt` y `replace` bloquean las filas de los reportes de la orden antes de leerlas** (`lockWorkOrderOf`, por identificador); la segunda firma espera, lee lo que dejó la primera y responde 409. `replace`
  también, porque una firma de la orden que leyó un reporte antes de retirarlo lo guardaría activo otra vez. **Los demás escritores solo tocan borradores, que no se firman.**
- **`idsReportes` hace que se firme exactamente lo que la ventana enseña.** En una orden ejecutada la ficha agrupa por el **área congelada** y un equipo pudo trasladarse después: el servidor no puede deducir de
  nuevo la lista desde el área de hoy sin firmar otra cosa que lo que la persona vio.
- **En pantalla**: la ventana recibe cuántos faltan por cerrar en su alcance y, si pasa de cero tras recargar, apaga el botón y lo dice; el grupo «Área no disponible» no ofrece «Firmar el área»; con una petición en
  curso, Escape, la equis y Cancelar no cierran las dos ventanas; y si lo escrito como quien recibe en los reportes de antes es igual en todos, la ventana arranca en «Otra persona» con esos datos. «También firma el
  recibido» no se ofrece si hay un reporte sustituido en borrador, y se dice por qué.
- `SignReceiptCommand`: el javadoc ya no dice «abiertos o cerrados» y su `toString` no lleva la cédula.

**Verificado, y es de QA** (`qa-tester`; esta pasada no corrió ninguna batería): sobre el árbol combinado final, servidor **3302** `<testcase` en **260** XML, cero fallos, también en orden alfabético inverso;
pantalla **1783** pruebas en **90** archivos, cero fallos (uno menos: salió `entrega-del-equipo.spec.ts`); `ng build` sin avisos; los ocho contratos sin diferencias; sin defectos de producción. Eran 3276 en 260 y 1774
en 91. **24 mutaciones en tres worktrees a la vez, 9 minutos; tres huecos, cubiertos.** **Sin mutar**, para la ronda completa: en el servidor, un retirado no se firma, el «ya firmado» de la lista, repetidos o nulos,
`REPORTE` con otro identificador, el tope de 500 y el `toString` sin cédula; en la pantalla, el filtro `FINALIZADO` de `sinRecibido`, la ronda 1 de revisión (R4 a R7), los conteos de `VentanaDeCierre` y lo visual,
los textos y la accesibilidad. **La sesión principal, tras reconstruir los contenedores**: Flyway sigue en 75, los 7557 reportes tienen la misma huella y el log no trae errores. **En desarrollo hay un borrador ya
firmado de antes**: bloquea la firma de su área y de su orden hasta que se cierre. **No se vio en un navegador ni en un teléfono.**

**Aceptado, y abierto como deuda**: en una orden ejecutada, si un equipo se traslada a un área con un reporte sustituido en borrador, el servidor responde 409 al firmar el área y la pantalla, que agrupa por el área
congelada, sigue ofreciendo el botón (el motivo se enseña). Ver [[deuda-tecnica-y-riesgos]].

**Una lección**: **las mutaciones no habrían encontrado la carrera de la firma, porque no faltaba una prueba, faltaba la regla.** Cada mutación borra una regla que existe y mira si algo cae; una regla que nadie
escribió no se puede borrar. Lo halló la lectura de dos revisores que, sin hablarse, preguntaron «¿y si son dos a la vez?».

## La regla de QA: mutar solo lo delicado, y una ronda completa antes de cada versión (2026-12-16)

**Decidida por el usuario el 2026-12-16** («sí, déjalo así como regla para QA» y «sí, agrega esa ronda completa antes de cada versión»), tras preguntar si QA mutaba todo el código en cada lote y si se podía hacer en paralelo
con subagentes. La pregunta era si QA mutaba todo el código en cada lote y si se podía paralelizar con más subagentes; la regla:

- **Se mutan solo las reglas delicadas**, unas 20 por lote —las que protegen un dato, un permiso, un cálculo o una concurrencia—, en **tres worktrees a la vez dentro de un solo `qa-tester`**. Con eso QA entero pasó de **68 a 35 minutos** (cifra de la sesión principal): en el lote D, 24 mutaciones en 9 minutos.
- **Lo que no se muta se anota** en el diseño, al final, con su nombre («sin mutar, para la ronda completa»).
- **Antes de cada versión (de cada tag) se hace una ronda completa** con todo lo construido desde la última etiqueta, incluida la lista de lo anotado sin mutar. **La primera cubrirá desde la 1.6.0.**
- **Por qué no pierde nada**: lo anotado sin mutar no se descarta, se aplaza hasta la ronda completa.

Va en dos o tres líneas en «Quién hace el trabajo» de `CONVENCIONES.md`. **La primera se hizo el 2026-12-17**: ver «La primera ronda completa», al final. (Decía que aún no había ninguna: cierto hasta ese día.) **La segunda, el 2026-12-20**: ver «La segunda ronda completa», al final.

## El campo «Método de calibración» cortaba su última línea (2026-12-16, mergeado por `e2a34615`)

Solo pantalla (`fix/calibration-method-field`, `calibracion.html` y su prueba), sin servidor, contrato ni migración. **Dos defectos que ninguna prueba veía y que se vieron en el navegador**, en Catálogo › Calibraciones:

- **El campo del método cortaba la última línea** a cualquier ancho. `cdkTextareaAutosize` pone de alto **solo el del texto**, y la caja era `border-box`: el relleno y el borde salían de ese alto y se comían la última línea. Ahora la caja es la
  del contenido y el ancho descuenta los lados.
- **El contador «N de 2000 caracteres» quedaba a media pantalla**, porque un párrafo no pasa de `70ch` y el contador era uno.

**La lección es la que vale**: **jsdom no calcula medidas.** Las pruebas solo pueden fijar las clases que se pusieron (y lo hacen), pero que el texto quepa en su caja se comprueba mirándolo. Es la misma que dejó el informe
de calibración con Gotenberg —medir en el Chromium que dibuja el PDF y no en lo que da por hecho una prueba—, aplicada a una pantalla: **un defecto de medidas no lo atrapa una prueba de clases ni de DOM**.
(Antes, «El formulario del editor se reactiva al reutilizar el componente… y el campo del método crece solo con el texto» ya decía que era el único campo así; no cambió.)

## El informe de calibración con números largos (2026-12-16, mergeado por `d34efcb3`)

Solo servidor, **sin migración, sin API, sin contrato ni frontend**: `feat/scale-report-long-numbers`, cinco commits propios de código y de pruebas. Diseño, fuera de git: `raw/docs/2026-12-16-balanza-numeros-largos/design.md`. **Maqueta aprobada por el
usuario ese día** (`Gen-Balanza-2-Largos`, página «Informe genérico» del lienzo de calibración). Ver [[dominio-reporte-servicio]].

**El defecto, encontrado mirando los PDF y no por una prueba.** La repetibilidad que no cabía en columnas se mandaba a **renglones**, que llevan las diez lecturas en una línea y piden **más** ancho, no menos: la tabla se salía
de los 720 px, Chromium **encogía la hoja entera** —letra diminuta— y, pasado su tope, la **cortaba, y se perdían la `U`, el EMP y «Conforme»**. Los casos: 0,00001 g con 100, 200 y 220 g; 0,0001 g con 1000, 2000 y 3200 g;
0,000001 g con 500, 800 y 1000 g (3 cargas y 10 lecturas). **Una columna perdida en un informe de calibración es un dato que falta, y la hoja encogida no avisa.** Además, sin ese encogimiento, la exactitud con 5 decimales
pedía unos 425 px de los 400 que tiene y pisaba su gráfica; con 6, unos 472; y la de posiciones, 502 de 500 con 6 decimales (cifras del diseño, estimadas, no medidas por esta pasada).

**Decisiones** (del diseño, aprobadas con la maqueta):

1. **Repetibilidad: lo que no cabe en columnas ya no va a renglones, se apila.** Rejilla `minmax(0,1fr) 300px`: a la izquierda las lecturas en columnas (una por carga, la tabla de siempre), a la derecha la gráfica de 300
   con su leyenda entera y debajo su nota; **debajo, a los 720, la tabla de resultados con una fila por punto** (Resultado, Nominal o «Patrón», Media, E, `s`, `U`, EMP, Conforme, con su «No» en rojo y su «*»).
   Los renglones quedan solo para lo que llega a ellos por otra razón (más de tres puntos, tomas que no caben, el documento de antes). **No hay vuelta de apilada a renglones**: los renglones siempre piden más. Si las lecturas
   apiladas pidieran más de 400, la gráfica cede su ancho; nunca se montan.
2. **Exactitud que no cabe en sus 400 px**: rejilla `minmax(0,1fr) 220px`, gráfica de 220 (`Grafica.ANCHO_LARGOS`, con la leyenda estrecha) y relleno lateral de 6 px. **Posiciones con plato que no caben en sus 500**: relleno
   lateral de 6 px; el plato no cambia.
3. **Cada prueba decide por su cuenta**, y **solo en las familias con diseño propio** (balanzas y termometría); un informe sin familia sale como antes.
4. **La letra sigue en 12 px y ningún número se recalcula, redondea ni recorta**: los textos son los de `filas`.
5. **Lo que ya cabía sale idéntico, byte a byte**: la báscula de la maqueta, la termometría, `analitica()` (0,0001 g hasta 200 g), `deCincoKilos()` y todo informe sin familia. `analitica()` cabe por poco: con la holgura del 5 % la
   estimación la habría mandado al diseño ancho, así que el diseño pidió que `CalibrationColumnsFit` use las cabeceras medidas en Gotenberg y una holgura menor, sin bajar nunca de lo medido.

**Qué se construyó**: una marca `largos` en `CalibrationSheet.Prueba` (con constructores que conservan las formas de antes y una guarda: los números largos de la repetibilidad van en columnas, nunca en renglones);
`CalibrationColumnsFit` decide también la exactitud y las posiciones; el fragmento `apilada` de `informe-calibracion.html` (`data-apilada`); el ancho 220 de `Grafica`. **El guion de paginación no cambió**: en la apilada la tabla
partible es la de lecturas, y la gráfica con su nota y los resultados son la cola, que nunca queda en otra hoja que el último trozo de lecturas.

**Verificado, y es de QA** (`qa-tester`; esta pasada de wiki no corrió ninguna batería): tras este lote, servidor **3332** elementos `<testcase` en **263** XML de Surefire (eran 3302 en 260). **22 mutaciones en el primer lote, todas mueren.**
**No verificado por esta pasada**: ni el informe en un navegador ni en papel —lo comprobado es el HTML y la medida en Chromium con Gotenberg—.

**Límite aceptado**: por encima de unos **14 signos por número** los resultados podrían no caber en 720 px; ninguna balanza real se acerca. Y lo que dejó abierto va a [[deuda-tecnica-y-riesgos]]: la marca de conformidad copiada una vez más
(el fragmento `apilada`), y que las etiquetas de la gráfica se montan con un error enorme frente a su EMP.

## El patrón se lee una vez por punto, también en la repetibilidad (2026-12-16 por la noche, mergeado por `a52cd375` y `80ad35ef`)

Dos merges, sin migración: `a52cd375` (`feat/standard-once-per-point`, el servidor y el contrato) y `80ad35ef` (`feat/standard-once-per-point-screens`, la captura y el catálogo), sobre el lote de los números largos. Diseño,
fuera de git: `raw/docs/2026-12-16-patron-una-vez-por-punto/design.md`. **Cambia el contrato de `reports`** (`contracts/openapi/reports.json` pierde `lecturasPatron` y `mediaPatron`), sin endpoint, autoridad ni código de error nuevos.
**Corrige las decisiones 1, 2, 4 y 5 de «El patrón en cada toma…» (`fdd82b8a`, `c538b496`); la 3 se queda** (termometría, de 1 a 3 puntos y de 5 a 10 lecturas). Ver [[dominio-reporte-servicio]] y [[dominio-equipo-mantenimiento]].

**La corrección, de palabra del usuario** (2026-12-16, con la opción A y las maquetas `Gen-TH-2`, `Gen-TH-3`, `Gen-TH-4` y `Cap-Termohigrometro`): «**me equivoqué, en termohigrómetro no se toma el patrón en cada toma, se hace una
sola vez y se dan los valores de equipo**». Su hoja de cálculo trabaja así: tres puntos, un valor del patrón por punto y diez lecturas del equipo. **Opción A: el patrón se escribe una vez en cada punto de repetibilidad y no se
toma de la exactitud** (donde ya era una por punto). **Por qué se quitó del todo y no se dejó como opción**: no salió en ninguna versión y ningún reporte, abierto ni cerrado, lo usaba (consultado en la base de desarrollo
ese día); dejarlo habría sido código muerto con su prueba. **No fue un `git revert`**, porque encima se habían construido los números largos, la firma desde la orden y los límites de termometría.

**Reglas** (el diseño las numera R1 a R6):

- **R1**: un punto libre (sin nominal y fuera de posiciones) lleva **una** `lecturaPatron`, en exactitud y en repetibilidad. `CalibrationSnapshot.Test.admiteLecturaPatron` vuelve a ser esa, la única definición.
- **R2**: `E = media(equipo) − lecturaPatron`; `s`, la de las lecturas del equipo; `U` y conformidad, como antes. `GumCalculator` vuelve a una sola referencia, con el mismo resultado exacto.
- **R3**: **salen del código** `lecturasPatron` (`PointRecord`, comando, petición, respuesta, `ReportContentJson`, mapper, evaluación, congelado), `mediaPatron` (`PointResult`, `PrintedPoint`, `CalibrationResults`, `Printed`),
  `admitePatronPorToma` y **`evaluateClosedVersion3`** (R6: hecho para leer la lectura única de antes, sobraba si el camino normal la lee igual, y así es). Enviar `lecturasPatron` es ahora un campo desconocido: lo que haga el API con
  cualquiera, sin regla propia.
- **R4**: un punto libre está **completo** con su `lecturaPatron` y todas las lecturas del equipo; uno solo con el patrón o solo con lecturas se guarda a medias.
- **R5**: el borrador de desarrollo con una `lecturaPatron` por punto de repetibilidad **deja de ser obsoleto** y se calcula sin reenviarlo; el motivo de «obsoleto» vuelve a hablar solo de la calibración del catálogo, en el
  servidor y en la pantalla. (Decía «cambió la calibración del catálogo o la forma de tomar sus lecturas» desde el 2026-12-16 por la tarde.)

**El informe**: la repetibilidad con diseño propio y algún punto libre usa `Columnas` con `referencia`: lecturas a la izquierda, una columna por punto, con **una primera fila «Patrón» en negrita y fondo gris en el `thead`**
—para que se repita si la tabla se parte— y debajo las lecturas 1 a n; a la derecha los resultados (Media del equipo, E, `s`, `U`, EMP, Conforme), la nota y la gráfica de 340 × 200. Si no caben, la **apilada** de los números
largos, que ya pone la referencia en su columna. **Todos libres: la fila dice «Patrón»; con nominales y libres mezclados, «Referencia»**, con «nominal» o «patrón» pequeño bajo cada valor. Todos nominales: exactamente como antes.
La descripción de la prueba dice «3 puntos · el patrón una vez y 10 lecturas del equipo por punto» si todos son libres. «Incertidumbre de medición» vuelve a «en la repetibilidad la de la media de las lecturas (`s / √n`)».
Salen `CalibrationSheet.Tomas`, `tomasPorLinea` y los renglones de dos bloques.

**Los SHA-256 salieron por archivos de referencia** (`ee5ced22`, de esta segunda rama; el diseño de los números largos los había dejado en `CalibrationHtmlRendererLongNumbersTest`). La prueba «lo que ya cabía no cambia» comparaba
huellas SHA-256 de cada HTML; **una huella que falla no enseña qué cambió**. Se pasaron a **archivos de referencia** (`malphasos/src/test/resources/report/calibracion-sin-cambio/*.html`, 12 archivos: básculas, analíticas,
de cinco kilos, la exactitud sola y las repetibilidades de 0,0001 y 0,01, con y sin familia, cerrados y borradores) y la prueba muestra la diferencia, como `LegacyReportSheetGoldenTest`. Un golden por huella dice «cambió» y obliga
a adivinar dónde.

**La captura** (`bloque-de-parametro.*`, según `Cap-Termohigrometro`): un cuadro por punto con un recuadro gris **«Lectura del patrón»** —una casilla— y debajo la tabla Toma / Equipo con una casilla por toma, luego los impresos del
servidor. Foco en el orden del DOM (patrón, toma 1, toma 2…; un punto entero antes que el otro). **Pegar en una toma llena hacia abajo desde ella una sola columna y nunca escribe en el patrón**; un renglón en blanco en
medio conserva su sitio. El avance cuenta las lecturas del equipo, «7 de 10», y si falta el patrón el resultado dice «Falta el patrón». El texto de la familia de termometría en el editor vuelve a «Informe por comparación contra el patrón».

**Dos defectos de antes, corregidos de paso** (aprobados por el usuario):

- **La franja de la portada de un borrador** («3 de 3 · 10 sin resultado») no cabía y Chromium encogía el PDF entero. La plantilla cambia sus espacios por unos que no se parten (`[data-conformes]`), con el corte posible antes del
  «·»; «3 de 3» y «10 sin resultado» no se parten. Un cerrado no cambia. **Sigue entrando unos 10 px en el margen derecho, sin encoger la hoja, y se aceptó** (ver [[deuda-tecnica-y-riesgos]]).
- **En columnas, cada lectura va a la fila de su número de toma, también con huecos** (antes corría las siguientes hacia arriba). **En renglones el defecto sigue**: es de antes de estos lotes y está en la deuda.

**Verificado, y es de QA** (`qa-tester`, sobre el árbol combinado final, el mismo de `80ad35ef`; esta pasada de wiki no corrió ninguna batería): servidor **3284** elementos `<testcase` en **263** XML de Surefire, cero fallos,
**también en orden alfabético inverso**; pantalla **1777 pruebas en 90 archivos**, cero fallos; `ng build` sin avisos; los ocho `npm run contrato:*` sin diferencias. **Antes**: 3302 en 260 y 1783 en 90 (tras la firma desde la
orden), y 3332 en 263 tras los números largos. **Bajan porque salieron las pruebas del patrón en cada toma.** **Mutaciones: 22 en el primer lote, todas mueren; 32 en el segundo, 31 mueren y la que sobrevivió quedó cubierta. Esta
pasada de wiki no remedió ninguna** y no las repitió: las cifras son de QA.

**Sin mutar y sin ver**: los diseños de estos dos lotes **no traen una lista de reglas «sin mutar»** (el de los números largos solo dice que QA «muta solo lo delicado»), así que a la ronda completa antes de la versión
**no se le puede dar hoy la lista de estos lotes**: la ronda pendiente debe pedirla a QA. Lo anotado sin mutar en lotes anteriores sigue en las dos secciones de arriba («El patrón en cada toma…» y «Cerrar en una ventana…»). **No se vio en un navegador ni
en un teléfono** ni el informe con la fila «Patrón», ni la captura por cuadros.

**Lecciones**:

- **Quitar una decisión que no salió es más barato que mantenerla.** El patrón en cada toma llevó un lote entero (dos ramas, 26 commits), una media impresa más, un informe más y una fila de deuda; **no salió en ninguna versión**, y por eso se quitó
  entero, sin dejar el campo «por si acaso». Si lo hubiera usado algún reporte cerrado, habría que haber leído el campo para siempre.

## La primera ronda completa antes de una versión (2026-12-17, mergeada por `2cfded29` y `36e152fe`)

La que pide la regla del 2026-12-16: todo lo construido desde la `v1.6.0`, más lo que cada diseño anotó «sin mutar». Primero el servidor y después las pantallas, cada una con su inventario sacado de
`git diff v1.6.0 main`. **Ningún defecto de producción.** Los dos merges solo traen pruebas. Las cifras son de `qa-tester`; el orquestador repitió la suite de pantallas.

| | Servidor | Pantallas | Total |
|---|---|---|---|
| Mutaciones | 737 | 1167 | 1904 |
| Ya morían con las pruebas que había | 650 | 788 | 1438 |
| **Sobrevivían y ahora mueren** | 49 | 313 | **362** |
| Equivalentes, inalcanzables, código muerto o rehechas | 36 | 65 | 101 |
| Sin prueba | 2 | 1 | 3 |
| Pruebas nuevas | 40 | 229 | 269 |

**Las tres sin prueba**: dos estilos de la repetibilidad apilada, inalcanzables con 8 enteros y 6 decimales, y que el campo de la foto del equipo se vacíe para poder elegir otra vez el mismo archivo, que jsdom no puede comprobar.

**Código sin llamadores que apareció**, sin retirar: `AmbientConditions.completa()`, `CalibrationRecord.diceLoMismoQue()`, `WorkOrderStandardsServicePort.standardsOf(UUID, ReadScope)` y `lecturasEsperadas` (`tipos.ts`, desde `V74`). **(Decía «sin retirar» hasta el 2026-12-18**: las tres del servidor se borraron ese día por `37ec191b` y `be04d9fe`, decidido por el usuario; `lecturasEsperadas` **sigue** hasta el lote de pantallas que la lleva. Ver «La primera ola de la ronda única de arreglos», al final.) **(Lo de «sigue» dejó de ser cierto el 2026-12-19: `lecturasEsperadas` se borró de `tipos.ts` por `85d901d6`, dentro del merge `9bf63ed7`; ver «La cuarta y última ola».)**

**Lecciones**:

- **Las pantallas tenían el hueco, no el cálculo.** Sobrevivía el 7 % de las mutaciones del servidor y el 27 % de las de pantallas: los lotes mutaban lo delicado, y lo delicado se buscaba en el servidor.
- **Una prueba que lee el texto de toda la pantalla la sostiene otro trozo de la pantalla.** «Con restricciones» seguía verde con el rótulo roto, porque la leyenda de la hoja de vida también lo dice. El texto se busca en su fila.
- **Una superviviente rápida no es una superviviente.** Compilar solo el archivo mutado deja las constantes viejas copiadas en otras clases, y elegir pocas pruebas deja fuera las que matan. Se confirma con la suite entera y compilación limpia.
- **Un carril, un candado.** Dos tandas en el mismo carril se pisaron las copias de seguridad, y hubo que tirar 245 resultados. Y **no se mata un proceso por su nombre**: puede ser de otra sesión.
- **Que un arnés diga «no compila» no es un resultado.** De las 18 que quedaron así, ninguna la cuidaba el compilador; rehechas, cuatro sobrevivían.

## La exactitud de la calibración en un teléfono: cada punto en dos líneas (2026-12-17, mergeado por `79636d1d`)

Solo pantallas, sin servidor ni contrato. **Se vio al revisar lo nuevo a 360 px antes de la versión**, no en ninguna prueba: en la tabla de exactitud la casilla quedaba en unos 46 px, «100,05» se veía «100,0» y «1000,05»,
«1000,»; en la prueba de posiciones «Resultado» se salía por la derecha, también a 393 px. El número se guardaba entero, pero no se podía comprobar lo escrito.

**Decidido por el usuario sobre la maqueta** (lienzo de calibración, página «Captura»): por debajo de 640 px cada punto va en dos líneas —arriba el nombre, el error y el resultado; abajo las casillas a todo el ancho, o dos a
medias—, los rótulos de las casillas van una vez encima, la columna «Carga» de las posiciones sale y «Conforme *» no se parte. Desde 640 px la tabla es la de antes.

**Cómo**: la misma tabla con sus celdas reacomodadas (`max-sm:flex`, `order`), sin duplicar casillas —dos casillas del mismo control habrían roto las pruebas que las cuentan—. **El salto entre las dos líneas es el `::after` de la
fila**, de ancho completo y colocado tras el resultado: el primer intento, solo con anchos, dejaba bajar «No conforme» a la línea de la casilla, y se vio con una página de prueba hecha con el CSS construido y casos extremos (el número
más largo que admite el sistema, 8 enteros y 6 decimales).

En el mismo merge, dos detalles de teléfono: los estados del ingreso que bajan de renglón ya no se pegan, y el laboratorio del certificado en la lista de patrones ya no se sale de la tarjeta. Pantallas: **2014** pruebas en 98
archivos (siete nuevas, que fallan contra las plantillas de antes). **Lo hizo la sesión principal, sin subagentes**, y es más que un texto o un rótulo: queda anotado. **Sin ver**: las balanzas con una calibración real (no hay
ninguna en desarrollo) y la ventana de cierre de una calibración en un teléfono.

## La tabla de exactitud en teléfono, revisada después de unirla (2026-12-17, pruebas por `8954c070`)

El cambio de `79636d1d` lo hizo la sesión principal sin subagentes, y el usuario pidió que `qa-tester` y `code-reviewer` lo revisaran después. **Encontraron lo que la sesión principal no vio**, y nada se arregló todavía: queda para decidir
en la revisión antes de producción.

- **Regresión de 768 a unos 900 px.** El cambio mira el ancho de la pantalla (`max-sm:`), no el de la tabla; con la barra lateral, a esos anchos la tabla tiene el espacio de un teléfono y sigue en columnas. Y el `whitespace-nowrap` del
  resultado, que vale en todos los anchos, ensancha su columna: a 820 px la casilla pasó de 99 a 75 px y «100,05», que cabía, se corta (medido por QA en Chromium, antes y después). Desde 1000 px es igual que antes.
- **A 360 px, con EMP distinto por punto**, el nombre del punto se encoge hasta montarse sobre «EMP».
- **De 584 a 639 px** la línea de rótulos se queda en 500 px por la regla general `p { max-width: 70ch }` y queda corrida respecto a las casillas.
- **Las siete pruebas del cambio cuidaban poco**: de 87 mutaciones, 47 morían y 33 no; QA añadió cinco pruebas y las pantallas quedan en **2019** en 98 archivos. Siete mutaciones eran clases que no hacen nada.

**Lecciones.** (1) «Solo en teléfono» no se comprueba a un ancho de teléfono y a uno de escritorio: se mide en los cortes y entre ellos, y con la barra lateral puesta. (2) Una clase sin prefijo dentro de un cambio «solo de teléfono» cambia
todos los anchos. (3) Para una tabla dentro de una página con barra lateral, la consulta es del contenedor (`@container`), como ya hace la recepción del equipo, no de la pantalla. (4) La sesión principal no revisa su propio cambio: lo que
pasa de un texto o un rótulo va por el constructor, QA y el revisor.

## La tabla de exactitud en teléfono, corregida (2026-12-17, mergeada por `df26d14b`)

Corrige los defectos que la revisión posterior encontró en `79636d1d` (sección anterior). Pedida por el usuario; esta vez por el camino completo: diseño, `frontend-builder`, `code-reviewer` y `qa-tester`. Solo pantallas, un archivo
de producción (`bloque-de-parametro.html`).

- **Desde 640 px la tabla vuelve a ser la de antes de `79636d1d`**: `whitespace-nowrap` en el resultado queda solo bajo `max-sm:`. QA lo midió en Chromium en 15 casos y 8 anchos: idéntica, caja por caja. **La tableta (768 a 1000 px) queda como
  estaba antes de todo, no mejor**: conserva las casillas angostas que ya tenía. Mejorarla es cambiar a consulta de contenedor, y queda para la ronda de arreglos antes de la versión.
- **El nombre del punto ya no cede** (`min-w-0 flex-1` → `shrink-0 grow`): con base 0 el reparto del renglón lo contaba como ancho cero y por eso se montaba sobre «EMP». Si no cabe todo, baja el resultado, a la derecha (`ml-auto`, que
  solo actúa cuando el resultado está solo en su línea: medido, 0 px en 262 filas y de 113 a 171 px en las 26 que bajan).
- **La línea de rótulos no lleva tope** (`max-w-none`): heredaba `p { max-width: 70ch }`.
- **Una prueba cuida la promesa**: compara, elemento por elemento, las clases de la tabla sin las de `max-sm:` contra las de antes. QA le halló dos huecos —el interior de las celdas y una clase atada a «no conforme»— y los cubrió.

Pantallas: **2023** pruebas en 98 archivos; 22 mutaciones, todas mueren. **Sin revisar**: Safari, teléfonos reales y lector de pantalla. **Abiertos, para la ronda**: el lector de pantalla con la cabecera escondida, la celda «Serie» de la lista
de patrones y los rótulos escritos dos veces. (**El primero se cerró el 2026-12-19** por `9bf63ed7`: ver «La cuarta y última ola».)

## La primera ola de la «ronda única de arreglos antes de la etiqueta» (2026-12-18)

El usuario decidió el 2026-12-17, al terminar su revisión de la aplicación (`raw/docs/2026-12-17-revision-antes-de-produccion/cambios.md`, fuera de git), que se hace **una sola ronda de arreglos antes de la etiqueta** —16 cambios, más el código sin uso y dos hallazgos de la tabla de exactitud—; la sesión principal la diseñó (`raw/docs/2026-12-18-ronda-unica-antes-del-tag/design.md`, fuera de git) y se construye por olas. **Esta es la primera.** Entraron seis merges, todos del 2026-12-18, y **la última etiqueta sigue siendo la 1.6.0**.

### Lo que entró, y lo que no

| Lote | Merges | Qué es |
|---|---|---|
| B4 · código sin uso del servidor | `37ec191b`, `be04d9fe` | Se borran `AmbientConditions.completa()`, `CalibrationRecord.diceLoMismoQue(...)` y `WorkOrderStandardsServicePort.standardsOf(UUID, ReadScope)` con su implementación |
| B2 · contactos en los documentos | `41bfba4c`, `eb17b301` | **`V76__client_document_contacts`**, qué dos teléfonos y qué dos correos del cliente salen en sus documentos, y la hoja de vida sin «Responsable» en el PDF |
| F0 · pie negro | `9a97f9a3`, `79b4679a` | El pie de tinta en las 18 ventanas sobrepuestas (solo pantallas) |

**Lo que NO entró** —no se da por hecho—: la **contraseña temporal generada por el sistema** (B1; ramas `feat/generated-temporary-password` y `qa/generated-temporary-password`, construidas y revisadas, **sin unir**); y **en construcción, sin unir**, `feat/area-close-guard-and-relocation` (cerrar un área y pasar equipos), `feat/company-redesign` y `feat/data-load-redesign`, y la de Personas (`feat/persons-redesign`). Comprobado con `git branch --no-merged main` el 2026-12-18 (ignorando la rama de esta pasada de wiki y las `worktree-agent-…`). **B1 no se une sola: rompe la pantalla de Personas de hoy** —manda un `{password}` que el servidor ya ignora y lee `persona.identificador` de una respuesta que ahora lo trae anidado, de modo que el alta de un supervisor desde un cliente no lo nombraría y «Dar acceso» navegaría a `/personas/undefined`—, así que entra **junto con la pantalla nueva**, una unión detrás de la otra, sin reconstruir ni etiquetar en medio (corrige el orden de olas que decía el diseño). **Tampoco están en `main`**: el rediseño de Clientes y de Sedes, la ventana de «Pasar equipos» y la corrección de la tabla de exactitud para el lector de pantalla (los dos últimos lotes de la ronda). **(Esta lista valió por la mañana del 2026-12-18: la contraseña generada, Personas, Empresa, Importar datos y el cierre de áreas entraron esa tarde; ver la sección siguiente.)**

### Código sin uso borrado (D19, usuario, 2026-12-18)

Las tres piezas del servidor que la ronda de mutaciones del 2026-12-17 encontró sin llamadores se **borran**, con las pruebas que solo las ejercían a ellas. Sin migración ni cambio de contrato. La comparación que hacía `diceLoMismoQue` pasó a un ayudante de pruebas, `MismaCalibracion`, y se borró `WorkOrderStandardsServiceTest.consultar`, cubierta por `listaConLosAdmitidos`. **Solo esa:** `ParameterRecord`, `CalibrationStandardCopy` y `ReportAccessory` tienen la suya y sí se usan; y `WorkOrderStandardsRestAdapter` tiene un método propio que se llama igual que el borrado. La cuarta pieza, `lecturasEsperadas` de `tipos.ts`, es de pantallas y **sigue en el código**: la borra el lote F6. (**Dejó de ser cierto el 2026-12-19**: la borró `85d901d6`, dentro de `9bf63ed7`, con su prueba. La función **Java** del mismo nombre, `TypeVerification.lecturasEsperadas()`, no tiene nada que ver y sigue.)

### Qué contactos del cliente salen en los documentos (D9, `V76`)

**Decidido por el usuario el 2026-12-17.** Se escogen **qué 2 teléfonos y qué 2 correos** de un cliente salen en la hoja de vida, el informe técnico y el de calibración.

1. **La elección es del cliente y vale para todos sus equipos.** Sin elección, salen **los dos primeros registrados que siguen vigentes**, por posición; se decide **por clase** (escoger teléfonos no obliga a escoger correos). Las dos listas vacías significan «nadie escoge» (A5, de la arquitecta): no se añadió un tercer estado «no imprimir ninguno» que nadie pidió.
2. **No hay tope de contactos por cliente.** Se propuso y se retiró el mismo día, porque 12 de 108 clientes de desarrollo ya tienen más de dos y la carga real, que valida todo o nada, se habría rechazado.
3. **Escoge quien tiene `client.write`.** Un ingeniero ve la hoja de vida sin el botón y el servidor responde 403 si lo intenta.
4. **Los informes ya cerrados también siguen la regla al imprimirse** —**excepción deliberada a «un informe cerrado no cambia»**, solo para los teléfonos y correos del cliente, decidida por el usuario—. Lo demás del informe sigue congelado.
5. **La hoja de vida en PDF deja de imprimir la fila «Responsable»** del recuadro «Cliente» (decisión del usuario, 2026-12-17). **Solo el PDF**: la pantalla y el API la conservan, y el responsable de cada servicio del historial no se toca, porque siempre tiene que salir quien hizo el servicio.

**Cómo se hizo.**

- **Esquema**: `V76` (ver [[esquema-bd-malphasos]]): `telefono_cliente.i_orden` y `b_en_documentos` en los dos contactos, con `CHECK` de `CASE`. Que no haya más de dos marcados lo cuida el dominio.
- **Dominio y API**: `Client.chooseDocumentContacts`, `documentPhones()` y `documentEmails()` (los escogidos o los dos primeros vigentes, **decidido por clase**); `DocumentEmails` se llama ahora `DocumentContacts`, y el tope de 2 vive en un solo sitio. **Escoger no emite evento**, como `addEmail` y `addPhone`. `PATCH /v1/api/clients/{id}/document-contacts` con `client.write` (`idsTelefonos` e `idsCorreos`, de 0 a 2 cada una; `ERR_CLIENT_005` si hay más de dos, un repetido, uno ajeno o uno retirado; una lista ausente responde 400 con el código global de validación); `ContactResponse.enDocumentos` y `ClientResponse.telefonosEnDocumentos`. La pantalla sabe si alguien escogió mirando si algún contacto trae `enDocumentos: true`.
- **Un informe cerrado no se reescribe (A4, de la arquitecta)**: `t_documento` **no se toca ni sube de versión**. Al leer el documento para pintarlo o imprimirlo, `ServiceReportService.documentOf` lo copia con los teléfonos y correos de hoy —`ReportDocument.conCliente(...)` y `Cliente.conContactos(...)`, que no empiezan por `get` para que Jackson no los tome por propiedades—, y los lee por un puerto nuevo, `ClientDocumentContactsPort` (`contactsOf(idCliente)`, que implementa `ClientDocumentContactsService`), con el cliente sacado de la orden del reporte. **Se leen una vez por orden y por llamada** (el ZIP de una orden con cuarenta informes leía cuarenta veces la orden y el cliente entero). **Si el cliente no aparece, salen los teléfonos congelados, recortados a dos** (`telefonosVisibles()`, gemelo de `correosVisibles()`). Las órdenes no imprimen contactos del cliente: no hay nada que cambiar ahí.
- **El PDF guardado se regenera solo**: su huella es el SHA-256 del HTML (`StoredReportPdfAdapter`) y el HTML cambia con los contactos. **Lo que no hace**: el archivo viejo de un informe que nadie vuelve a pedir queda en disco con los contactos de antes —nunca se sirve—; fila abierta en [[deuda-tecnica-y-riesgos]].
- **Las cinco escrituras de contactos bloquean la fila del cliente** (`findByIdForUpdate`): escoger un contacto mientras otra transacción lo retiraba podía revivirlo. No hay `lock_timeout`; ver la deuda.
- **El formato de carga no cambia** (`contracts/carga/`): lo cargado nace sin elegir y `ClientWriter` sigue llamando `addPhone`, que ahora pone la posición.
- **La hoja de vida en PDF**: «Teléfonos» ocupa todo el ancho del recuadro «Cliente», para no dejar hueco donde estaba el «Responsable».

**Esto corrige** lo que decían cuatro notas desde el 2026-12-11 (`hoja-de-vida-formato-impreso`, `hoja-de-vida`, `dominio-reporte-servicio` y `dominio-cliente`, cada una con su traza): que **«los teléfonos no se tocan: nadie pidió limitarlos»** (falso desde `V76`: la hoja de vida y los informes imprimen como mucho dos), que un informe cerrado **«se recorta al exponer»** los correos congelados —«los dos primeros de lo que se congeló»— (desde `V76` imprime **los de hoy** del cliente) y que los dos correos salían «sin que nadie los elija» (ahora, los escogidos o, si nadie escoge, los dos primeros).

**Efecto en lo ya cerrado, medido por QA** sobre una copia de la base de desarrollo: de **7527** informes cerrados, **2572** congelaron más de dos teléfonos y **1496** más de dos correos; **ahora imprimen los dos de hoy**. QA comprobó además que el orden que `V76` rellena en los teléfonos coincide con el que congeló el último informe cerrado de **107 de los 108** clientes (el otro no tiene teléfonos), y, con Gotenberg real, que la hoja de vida no deja hueco —el recuadro «Cliente» sale 21 pt más bajo con teléfonos largos— y que los saltos de página no cambian; el informe técnico cerrado con contactos de hoy sigue en 2 páginas.

**Pendiente de esta línea, sin construir:** la ventana «Contactos en los documentos» (se abre desde la hoja de vida y desde la franja «En los documentos» de la ficha del cliente, solo con `client.write`) y el rediseño de la ficha y de la lista de clientes. **El contrato `client.contrato.ts` todavía no se regeneró tras `V76`**: lo hará el lote de pantallas de clientes, y es la única diferencia esperada de los 8 `npm run contrato:*`.

### El pie negro en las 18 ventanas sobrepuestas (D5, usuario, 2026-12-17; D17 y D20, 2026-12-18)

**Decidido por el usuario el 2026-12-17**: el pie de las ventanas sobrepuestas con botones finales es **negro** —el de las altas de personas, que le gustó—, y también el de los dos visores de PDF **en teléfono**, donde tienen pie. Son **18 ventanas**; no cambian el historial de reportes de un equipo (no tiene botones) ni la campanita (es un desplegable). **El 2026-12-18** contestó dos cosas: **«Guardar» lleva el disquete en todas partes** (D17, también en las páginas, aunque las maquetas de Personas, las altas y Empresa muestren el chulo) y **los botones del pie llevan icono, como en las maquetas: «Cancelar» con la X, nunca un chulo** (D20; el constructor había dejado «Cancelar» sin icono porque se le dijo que no añadiera los no nombrados). El detalle de lo construido está en [[arquitectura-frontend-malphasos]] y [[sistema-de-diseno-malphasos]].

- **Clases comunes y no un componente (A2, de la arquitecta)**: `pie-de-ventana` y `boton-claro` en `styles.css`. Extraer el marco de las ventanas a un componente toca ~20 archivos con sus pruebas y no lo pidió nadie; las clases dejan un solo estilo sin ese riesgo. La deuda del marco copiado sigue abierta (la fila se actualizó).
- **La estructura cambió respecto del diseño**: se desliza el cuerpo del formulario y el pie es su hermano, sin `sticky`; con la del diseño (se deslizaba el contenedor) la barra dejaba una franja blanca junto al pie.
- **Elecciones del constructor, que el usuario ve en pantalla y puede cambiar**: en el catálogo (marcas, fabricantes, protocolos, combinaciones) los botones pasaron de la fila del campo a un pie al fondo; «Nueva calibración» y «Duplicar calibración» llevan «Cancelar» primero y el principal a la derecha; las dos ventanas del reporte sacaron los botones de la zona que se desliza a un pie fijo; la franja roja clara de confirmar un retiro (catálogo) se queda y reemplaza al pie mientras se confirma.
- **Lo aprendido, para el wiki del frontend**: tres defectos solo se vieron **midiendo en un navegador aparte** —el pie a media ventana con poco contenido, la franja blanca junto a la barra y los rótulos en dos líneas— y uno solo **leyendo el CSS** —un `svg` es `display: block` con el preflight de Tailwind 4, y dentro de un botón que no es `inline-flex` el icono cae a su propia línea—. **Ninguna prueba de jsdom los ve.**

### Qué muta QA en esta ola, y qué se queda sin mutar

Por la regla de QA del 2026-12-16 (solo lo delicado, ~20 por lote). **Mutaciones de QA en la ola**: 46 y 4 de seguimiento en la contraseña y el código sin uso (**ramas sin unir en parte**), 36 en los contactos y 66 en el pie negro; **ningún defecto de producción abierto**. Cada lote cerró los huecos que halló: en los contactos, tres mutaciones con pruebas nuevas de QA y un test de concurrencia (tres de sus cuatro casos mueren al quitar el bloqueo; «escoger mientras se retira» es un caso de regresión, no una guarda); en el pie, 31 + 19 + 16 en tres pasadas, todas mueren salvo dos equivalentes. **Sin mutar, para la ronda completa antes de la versión**: el `null` de las listas, `CHK_correo_cliente_en_documentos`, `CHK_telefono_cliente_orden`, `UQ_telefono_cliente_orden`, la clase `hv-ancho` y el camino del cliente retirado en `ClientDocumentContactsService`.

### Las cifras, medidas por `qa-tester` el 2026-12-18 sobre el árbol de `79b4679a`

Esta pasada de wiki **no las recontó** (correr las baterías exige Docker y no se tocó; el servidor se construye con `JAVA_HOME=/usr/lib/jvm/java-21-openjdk` porque el Java por defecto de la máquina, el 27, rompe Lombok):

- Servidor: **3421** elementos `<testcase` en **275** XML de Surefire, cero fallos, también en orden alfabético inverso.
- Pantallas: **2095** pruebas en **100** archivos, cero fallos; `ng build` sin avisos.
- Los 8 `npm run contrato:*` sin diferencias **salvo la esperada** de `client.contrato.ts`.
- `V76` medida por esta pasada sobre la base de desarrollo, de solo lectura: 76 migraciones, 42 tablas, 58 foráneas, **77** `CHECK` (eran 74), 13 índices únicos parciales; ver [[esquema-bd-malphasos]].

### Hallazgos anotados sin arreglar (entran en [[deuda-tecnica-y-riesgos]])

El PDF guardado de un informe que nadie vuelve a pedir queda con los contactos de antes; no hay `lock_timeout`; el aviso de error del servidor arriba del cuerpo en siete formularios; el foco en radios y casillas `sr-only` que no los trae a la vista; dos rojos al confirmar un retiro en el catálogo; el rótulo «Teléfono» en singular del informe técnico. **Por decidir con el usuario** (H1 a H5 de su lista): arreglarlos o dejarlos. **Y una decisión del usuario del 2026-12-18 que aún no está en `main`** (D21): **restablecer la contraseña cierra también las sesiones abiertas de esa cuenta**; si el cierre falla, la operación falla y la contraseña no se devuelve; **vive en B1, sin unir** (**entró esa tarde, dentro del merge de Personas**: ver la sección siguiente). QA lo comprobó en un Keycloak temporal: **antes del cambio restablecer no cerraba la sesión** —el token de refresco seguía dando acceso— y con `closeSessions` las sesiones bajan a 0 y refrescar responde 400 `invalid_grant`.

## La segunda ola de la «ronda única de arreglos antes de la etiqueta» (2026-12-18, por la tarde)

Continúa la sección anterior. Entraron **ocho merges**, todos del 2026-12-18, y **la última etiqueta sigue siendo la 1.6.0**; **`V76` sigue siendo la última migración**: esta ola no trae ninguna. El diseño y la lista del usuario viven fuera de git (`raw/`); lo que sigue es lo que cambió de verdad y por qué.

### Lo que entró, y lo que no

| Lote | Merges | Qué es |
|---|---|---|
| B3 · cerrar un área y pasar equipos | `ccea0475`, `846348d8` | Un área con equipos activos no se cierra (409 `ERR_CLIENT_012`) y un traslado de varios equipos a un área. Solo servidor, sin migración |
| F3 · Importar datos | `f5d81abb`, `c0f1cf79` | Administración › Importar datos rediseñada. Solo pantallas |
| F2 · Empresa | `d079e325`, `b41ab125` | Administración › Empresa rediseñada, con la vista del membrete. Solo pantallas (y una prueba gemela en el servidor) |
| F1 + B1 · Personas | `1afc7e77`, `6c0aef13` | La contraseña temporal generada por el sistema (servidor) y el rediseño de Personas, juntos |

**Por qué B1 y F1 entraron juntos**: el servidor nuevo rompía la pantalla de Personas de hoy —mandaba un `{password}` que ya se ignora y leía `persona.identificador` de una respuesta que ahora lo trae anidado, de modo que el alta de un supervisor desde un cliente no lo nombraba y «Dar acceso» navegaba a `/personas/undefined`—, así que la rama de pantallas llevó unida la del servidor (merge `c7e85bbb`) y **`main` nunca pasó por ese estado**. Cumple lo que la primera ola dejó escrito («no se une sola»).

**Lo que todavía no entró**, comprobado con `git branch --no-merged main` el 2026-12-18 (ignorando la rama de esta pasada de wiki y las `worktree-agent-…`): `feat/clients-redesign` (Clientes, con la ventana para escoger los contactos de los documentos) y `feat/sites-and-areas-redesign` (Sedes y áreas, con la ventana «Pasar equipos a otra área» y el cierre de un área en tres casos), las dos en construcción. **Hasta que entre la de Sedes, cerrar un área con equipos desde la pantalla de hoy muestra un error genérico**: el servidor ya lo rechaza y la pantalla no sabe explicarlo. (**Dejó de ser cierto el 2026-12-18 y 2026-12-19**: las dos ramas entraron por `d2e73589`, `5d36e91d`, `ebcde33c` y `8e4b8f8f`, y la pantalla de Sedes ya explica el 409 y ofrece «Pasar equipos a otra área»; ver la sección siguiente.) Tampoco están: la corrección de la tabla de exactitud para el lector de pantalla (F6) y el borrado de `lecturasEsperadas` (`tipos.ts`). (**Entraron el 2026-12-19** por `9bf63ed7` y `b7a838c7`: ver «La cuarta y última ola».)

### Un área con equipos activos no se cierra, y los equipos se pasan de varios en varios (D15 y D16, usuario, 2026-12-17)

**Decidido por el usuario el 2026-12-17 con «B y C juntas»**, tras revisar en el código qué hacía cerrar un área: era inmediato, **no tiene vuelta atrás** (no existe reabrir) y dejaba a sus equipos sin poder entrar en órdenes nuevas y sin forma de sacarlos de ahí. Las dos opciones eran no dejar cerrar un área con equipos (B) y dar una pantalla para pasarlos a otra (C); se hicieron las dos.

- **Orden de las comprobaciones de `ServiceAreaService.deactivate`, que es parte del contrato**: el área no existe → 404; **ya estaba cerrada → 204 sin mirar equipos y sin guardar** (hay áreas cerradas antes de esta regla con equipos dentro, y cerrarlas otra vez no debe empezar a responder un conflicto); **abierta y con equipos activos → 409 `ERR_CLIENT_012`**; si no, cierra. Los equipos dados de baja no cuentan.
- **El dato es de otro módulo y llega por un puerto**: `client` declara `ServiceAreaEquipmentPort` (`hasActiveEquipment`) y `equipment` lo implementa (`ServiceAreaEquipmentAdapter`), sin ciclo —la misma forma de `WorkOrderReportsPort`—. La excepción `ServiceAreaWithEquipmentException` responde 409 y no 400: el área existe y está abierta, lo que choca es su estado.
- **Traslado de varios**: `PATCH /v1/api/client-equipments/service-area/{idAreaServicio}` con `equipment.assign` (administradores e ingenieros), un cuerpo `{idsEquipos}` de 1 a 500 sin repetidos ni nulos, y una respuesta **equipo por equipo**: `trasladados` y `rechazados` (cada uno con el código y el mensaje que tendría el traslado de ese equipo solo: `ERR_EQUIPMENT_006`, `010` o `021`). Responde 200 aunque se rechacen todos. Fallos del lote entero: destino inexistente 404, destino cerrado 400, lista vacía, de más de 500, con un nulo o con repetidos 400; lista ausente, 400 con el código global de validación (`ERR_INVALID_DATA_002`).
- **No es «todo o nada»** (A3, decisión de la arquitecta): un equipo en una orden sin ejecutar no se puede trasladar (`ERR_EQUIPMENT_021`, regla que ya existía) y, con «todo o nada», **un solo equipo en una orden abierta impediría vaciar el área**. Una transacción para los que pasan; cada evento se publica después de persistir; `relocate` y `relocateMany` comparten las guardas (`moveTo`). Ver [[regla-traslado-mismo-cliente]].
- **La regla no se le puso a la sede** («la sede no importa por el momento», usuario, 2026-12-17): cerrar una sede sigue como antes y tiene el mismo problema; queda como decisión por tomar.
- **Medido por QA sobre una copia de la base de desarrollo**: 765 áreas, 764 abiertas y 1 cerrada; **706 abiertas tienen equipos activos** —la regla les impide cerrarse sin vaciarlas— y 58 no. La cerrada tiene 11 equipos activos, ninguno en una orden sin ejecutar: se pueden sacar los 11. 25 equipos activos están hoy en órdenes sin ejecutar; el área más llena tiene 38. Un lote de 500: de 0,48 a 0,72 s y 1503 sentencias SQL en una transacción.
- **Sin arreglar, aceptado** (ver [[deuda-tecnica-y-riesgos]]): **la carrera** entre registrar un equipo y cerrar su área (QA la reprodujo forzándola con dos transacciones: el área queda cerrada con un equipo activo; ahora ese equipo se puede sacar con el traslado); el traslado, de uno o de varios, **no mira el alcance de lectura de quien lo pide** (hoy nadie con alcance acotado tiene `equipment.assign`); y los equipos dados de baja se trasladan sin comprobación.

### La contraseña temporal la genera el sistema (D2 y A6, usuario, 2026-12-17)

**Decidido por el usuario el 2026-12-17**: nadie escribe una contraseña temporal. La genera el servidor al **restablecer**, en **«Dar acceso»** y en las **tres altas**. Son **cinco** las respuestas que la llevan, no cuatro.

- **Generador** (`TemporaryPasswordGenerator`, A6): 16 caracteres de un alfabeto de 57 sin parecidos (sin `0 O 1 l I`), en cuatro grupos de cuatro separados por guion, con `SecureRandom` —unos 93 bits—. Cumple la política del realm (`length(12) and notUsername and notEmail`) y se puede dictar y copiar. **No garantiza una mezcla de clases de caracteres**: si la política del realm ganara `digits(1)`, fallaría cerca del 9 % de las veces (ver la deuda).
- **Contrato, que rompe el anterior**: `PATCH /persons/{id}/password` sin cuerpo → 200 `{nombreUsuario, passwordTemporal}`; `POST /persons/{id}/account` con `{nombreUsuario}` y las tres altas sin `password` → 201 `{persona, nombreUsuario, passwordTemporal}`; **las cinco con `Cache-Control: no-store`**. Un `password` mandado desde fuera **se ignora** (Jackson no rechaza campos desconocidos; no responde 400): aceptado porque el servidor entró junto con la pantalla que ya no lo manda. Los registros que llevan la contraseña la ocultan en `toString()` (también `PersonIdentityRequest`).
- **`person` es de Generación 1 y no tiene `commands/`**: la contraseña salió de `application/model/request/PersonUseCaseRequest`; los modelos nuevos son `application/model/account/TemporaryCredentials` y `PersonCredentials`.
- **Solo sale si la operación terminó**: si la persistencia falla después de crear el usuario en Keycloak, el usuario se borra y la excepción se lleva el fallo, no la contraseña. **El nombre de usuario que se devuelve es el que Keycloak guardó** —en minúsculas: quien escribió `DPardo` entra como `dpardo`—, también en las altas y en «Dar acceso»; si la consulta del nombre falla, el alta se deshace.
- **`resetPassword` ya no es `@Transactional(readOnly)`**: hace dos llamadas HTTP a Keycloak y no hay por qué tener una conexión de la base ocupada mientras tanto. Sin cuenta, no hay contraseña que devolver: se pregunta por el usuario antes de generar nada.

### Restablecer cierra además las sesiones abiertas (D21, usuario, 2026-12-18)

**Decidido por el usuario el 2026-12-18** («que se cierren el resto de sesiones»): el motivo de restablecer una contraseña puede ser sacar a alguien que ya está dentro, y una contraseña nueva no echa a quien entró con la vieja. `PersonIdentityPort.closeSessions` se llama **después** de poner la contraseña; **si el cierre falla, la operación falla y la contraseña no se devuelve**, aunque ya esté puesta: quien restablece reintenta, el reintento genera otra y vuelve a cerrar. **Solo al restablecer**: la contraseña propia y las altas no cambian.

**QA lo comprobó contra un Keycloak real 26.6.1 en un contenedor temporal**: antes del cambio, restablecer **no** cerraba la sesión —el token de refresco seguía dando acceso—; con `closeSessions`, las sesiones bajan a cero y refrescar responde 400 `invalid_grant`. **Lo que no cubre**: los tokens de acceso ya emitidos siguen valiendo hasta caducar (300 s en el realm de desarrollo). Eso **actualiza** la línea del `CONVENCIONES.md` de la raíz «retirar el acceso no invalida los tokens ya emitidos»: sigue cierta para los de acceso, y la sesión —el refresco— sí se cierra al restablecer. Ver [[modelo-de-permisos]].

### La contraseña en pantalla: tapada, con «Mostrar» (D23, usuario, 2026-12-18)

El diseño decía que se mostraba «una vez». **La revisión de seguridad halló que quedaba a la vista sin límite** y el usuario eligió, el 2026-12-18, que **nazca tapada con un botón «Mostrar»**: **se entrega una vez y se ve solo si se pide**. «Copiar» funciona sin destaparla; **mientras está tapada el valor no está en el DOM**, ni siquiera un ancho medido de sí misma; vive **en una señal del componente y no en la caché de consultas** (la mutación con `gcTime: 0` y `reset()`), y se borra al cerrar la ventana, salir de la ficha o cambiar de persona. Escape no cierra la ventana con la contraseña en pantalla. La segunda revisión de seguridad (los 17 commits de arreglos) no halló nada que impidiera unir: la contraseña tapada no deja pista en el DOM y ningún camino manda a una persona los datos de otra. **Sin arreglar**: la contraseña copiada queda en el portapapeles del sistema (ver la deuda). **Por decidir con el usuario**: va en letra de ancho fijo (`font-mono`) **solo en su recuadro**, que es **la única excepción a la familia única de la marca** (Archivo), pendiente de confirmar con el usuario.

### Personas rediseñada (D1, D3 y D4, usuario, 2026-12-17)

La ficha con la **distribución B** (cabecera con cajas y franja oscura de acceso, como la orden), con un solo botón rojo a la vez; la lista con **recuadros que filtran** y **tarjetas** en lugar de la tabla que se deslizaba de lado (la tabla era un pedido del 2026-11-22); y **las tres altas en una ventana sobre la lista**, con bloques numerados que dicen a la derecha «Completo», «Opcional» o lo que falta, y el botón final apagado hasta tener lo obligatorio. La misma ventana se abre desde la ficha de un cliente para registrar un supervisor con el cliente ya puesto. Reglas que quedaron: **la ventana no se cierra mientras registra ni mientras nombra al supervisor en su cliente** («Listo» y «Registrar otra persona» esperan al nombramiento); y **se arregló un fallo preexistente**: con «Editar datos» abierto y algo escrito, si el router reutilizaba la ficha con otra persona, «Guardar» podía mandar los nombres de la anterior. El foco tras «Dar acceso» se mueve (arreglado, no es deuda). Diferencias con la maqueta que decidió el constructor, **por confirmar con el usuario al verlo**: «De la casa» en la columna Cliente (ya era así), tandas de 15, la cédula en el formulario de edición, «Supervisor de X» y el chulo del estado «Completo» de cada bloque (no es un botón).

### Empresa: la vista del membrete es igual al papel (D6 y D22, usuario, 2026-12-17 y 2026-12-18)

Cuatro bloques numerados y un panel de tinta **«Así sale en los documentos»**. **El 2026-12-18 el usuario decidió que la vista sea igual al papel** (opción A) y no las líneas de la maqueta, que mostraban cosas que no se imprimen (el NIT, los separadores): `membreteDeLaHojaDeVida` es **gemela** de `LifeSheetPrintComposer.membrete` del servidor, con una prueba por cada lado (`MembreteGemeloTest`, coincidencia en 8 casos). **Comprobado contra las seis plantillas: el NIT de la empresa no se imprime en ningún documento**; en los informes y en las órdenes sale solo el logo y el nombre. **El `PATCH` es idéntico a `main` byte a byte.** **Se corrigió un riesgo preexistente**: si los datos de la empresa no cargaban, se podía guardar el formulario vacío y pisar con nulos lo guardado; ahora no se puede guardar. «Guardar» va en un pie de tinta fijo mientras el panel no cabe al lado (por ancho del contenedor, 58rem). **Por confirmar con el usuario**: los textos de ayuda son los de la maqueta y **se pierden dos avisos** (que un texto en blanco no se imprime y que el informe de calibración no lleva garantía).

### Importar datos rediseñada (D7, usuario, 2026-12-17)

Cabecera de tres pasos, panel de tinta «Estado de la carga» con una barra de tres tramos (elegida entre tres opciones), botones con icono propio y **sin chulo** (lupa en «Validar», bandeja en «Aplicar»), totales por ancho del contenedor, y al terminar «Ir a Clientes» e «Importar otra carga». **Ningún comportamiento cambió**: QA lo probó contra `main` en 11 estados y solo «Confirmar y aplicar» manda `POST /data-loads`. Cambios que sí hay: «Aplicar» apagado se ve en «con errores» y «rechazada», y el foco va al botón principal nuevo tras cada cambio de estado. **Por confirmar con el usuario**: se conservó en el bloque 1 la frase de orientación que la maqueta no dibuja, y entre 768 y 1290 px el panel oscuro baja debajo de los bloques.

### Lo que esta ola enseñó al frontend

Seis reglas nuevas, con su caso, en [[arquitectura-frontend-malphasos]] y [[sistema-de-diseno-malphasos]]: lo que cambia de forma con el espacio se mide por el contenedor y no por la pantalla (tres pantallas lo sufrieron: la lista de personas deslizaba la página de lado entre 768 y 950 px, «Guardar cambios» de Empresa quedaba al final de la página y los totales de Importar se salían de su celda); un texto largo sin espacios dentro de un elemento flex necesita `min-w-0` y `overflow-wrap: anywhere`; un pie fijo necesita `scroll-padding-bottom` y un `focusin` con `scrollIntoView`; una ventana no se cierra con una petición suya en curso; un valor secreto tapado no deja nada en el DOM; y un nombre por dibujo en `shared/icono/icono.ts`.

### Mutaciones y cifras (medidas por `qa-tester` el 2026-12-18 sobre el árbol de `6c0aef13`)

**Mutaciones de QA en la ola**: 24 en el servidor de áreas (todas mueren; dos morían por el camino equivocado en las pruebas del constructor y ahora mueren por el correcto: el rechazo `021` que marcaría la transacción y el orden «destino antes que la lista»), 66 en Empresa e Importar, 69 en Personas (más las 50 de la contraseña generada, ya citadas en la primera ola); **ningún defecto de producción abierto**. Huecos que QA cerró: en «Dar acceso», un fallo al leer el nombre de usuario no deshacía el usuario (`darAccesoConsultaFallida`), y nada comprobaba que el generador usara `SecureRandom`. **Sin mutar**: el 404 de un área inexistente en `deactivate`, los mapeos de excepciones salvo dos, R4 (la pantalla de la contraseña) y R5 (que Keycloak obliga a cambiarla: es del realm).

Esta pasada de wiki **no recontó** ninguna prueba (correr las baterías exige Docker y no se tocó):

- Servidor: **3509** elementos `<testcase` en **283** XML de Surefire, cero fallos en orden alfabético inverso y en una repetición del orden por defecto. **Una corrida en el orden por defecto falló una prueba intermitente que ya existía**: `ClientOverviewIntegrationTest.busca` (ver la deuda).
- Pantallas: **2291** pruebas en **104** archivos, cero fallos; `ng build` sin avisos.
- Los 8 `npm run contrato:*` sin diferencias **salvo dos esperadas**: `client.contrato.ts` y `equipment.contrato.ts`, que regeneran los lotes de pantallas que faltan (Clientes y Sedes y áreas).

**La prueba intermitente.** `ClientOverviewIntegrationTest.busca` (de `b48d26c0`, 2026-12-16) le da a un cliente un documento seudoaleatorio de 10 cifras (`unico()`); cuando contiene «0675», la búsqueda de «0675» devuelve **dos** clientes y la prueba falla. Cerca del 0,07 % por corrida. Es **código de pruebas** y no de producción; se arregla con un documento fijo que no pueda contenerlo. **Arreglada el 2026-12-19 por `d8b3a1f9`** (rama de QA): ver la sección siguiente.

## La tercera ola de la «ronda única de arreglos antes de la etiqueta» (2026-12-18 y 2026-12-19)

Continúa las dos secciones anteriores. Entraron **cinco merges**: Clientes el 2026-12-18 y Sedes y áreas más la corrección de una prueba el 2026-12-19. **Solo pantallas**, salvo el arreglo de una clase de pruebas del servidor: **sin migración** (`V76` sigue siendo la última) y **sin etiqueta nueva** (la última es la 1.6.0). Nada se subió, se etiquetó ni se desplegó. El diseño y la lista del usuario viven fuera de git (`raw/`).

### Lo que entró, y lo que no

| Lote | Merges | Qué es |
|---|---|---|
| F4 · Clientes | `d2e73589`, `5d36e91d` (la de pruebas de QA) | La ficha del cliente rediseñada; **la ventana «Contactos en los documentos»**, la pantalla de `V76` (`PATCH /clients/{id}/document-contacts`); la línea «En los documentos» en la hoja de vida; la lista de clientes con la forma nueva; y registrar un supervisor desde la ficha, con la ventana del alta de Personas y el cliente ya puesto |
| F5 · Sedes y áreas | `ebcde33c`, `8e4b8f8f` (la de QA) | La ficha de la sede rediseñada; «Editar sede», «Renombrar área» y «Registrar equipo» como ventanas sobre la ficha; «Nueva área» como botón con desplegable; «Cerrar» un área pide confirmación y, si tiene equipos activos (409 `ERR_CLIENT_012`), ofrece **«Pasar equipos a otra área»** —la ventana de `PATCH /client-equipments/service-area/{idAreaServicio}`, con el resultado equipo por equipo—; la ficha del área abre las mismas ventanas |
| QA · prueba intermitente | `d8b3a1f9` | `ClientOverviewIntegrationTest.busca`: ayudante `unicoSin("0675")`, porque el documento seudoaleatorio podía contener los dígitos que la búsqueda pedía. **Cierra la fila de deuda abierta en la segunda ola** |

**Lo que todavía no entró**: la corrección de la tabla de exactitud para el lector de pantalla (F6, D18) y el borrado de `lecturasEsperadas` de `tipos.ts` (D19); la rama `fix/accuracy-table-screen-reader` existe y estaba, al escribir esto, en el mismo commit que `main` (sin commits propios), de modo que `git branch --no-merged main` no la lista todavía. **La última versión sigue siendo la 1.6.0.** Con esto **ya no hay ningún error genérico al cerrar un área con equipos**: la frase de la segunda ola («hasta que entre la pantalla de Sedes…») vale solo hasta `ebcde33c`. (**Dejó de ser cierto ese mismo día**: la rama de F6 entró por `9bf63ed7` y `b7a838c7`; ver «La cuarta y última ola».)

### Decisiones del usuario que esta ola construyó (2026-12-17 y 2026-12-18)

| N.º | Decisión |
|---|---|
| D9 | **Solo los administradores escogen** los contactos de los documentos; el servidor lo decide con `client.write`, no la pantalla (la pantalla lo oculta). La elección es del cliente y vale para todos sus equipos |
| D10, D14 | Ficha de cliente y lista de clientes con la forma nueva; «Nueva sede» y «Registrar» planos |
| D11, D13 | **Editar en una ventana sobre la ficha y no en una página aparte**: «Editar sede», «Renombrar área» y «Registrar equipo». La ficha del área abre **la misma ventana** de «Registrar equipo» que la lista de equipos (con cliente, sede y área ya puestos, con candado) |
| D12 | «Nueva área» es **un botón con desplegable**; **cerrar un área pide confirmación** |
| D15, D16 | Un área con equipos activos no se cierra y se ofrece «Pasar equipos a otra área» (la regla es de la segunda ola; aquí entró su pantalla) |
| — | **La sede no tiene guarda de cierre**: «la sede no importa por el momento» (usuario, 2026-12-17). Cerrar una sede sigue como antes |

Las direcciones de las páginas que pasaron a ventana **se conservan** (A7: `/sedes/:id/editar`, `/areas/:id/equipos/nuevo`), para un enlace guardado. **Datos de ejemplo**: una revisión halló en dos pruebas un nombre de institución y unos correos que parecían reales; se cambiaron por datos inventados (`eca9d1bd`). **Ni el repositorio ni el wiki nombran clientes reales ni sus correos.**

### Reglas que quedaron

- **Los escogidos se cruzan con los vigentes.** Un contacto retirado no ocupa uno de los dos cupos; si el cliente tiene guardados más de dos vigentes, la ventana lo dice y no deja guardar hasta quedar en dos por clase. La ventana manda **siempre las dos listas**, en el orden de registro; con las dos vacías vuelven los dos primeros (A5).
- **Todo cambio de contactos invalida lo que pinte un documento**: `invalidarDocumentos()` se llama al escoger y **también al añadir o retirar un contacto**, porque la hoja de vida y los informes imprimen los de hoy.
- **Un guardado cierra solo su propio formulario** (`cerrarSiSigueAbierto`): el `onSuccess` de un guardado cerraría lo que esté abierto cuando llega la respuesta, y no es lo suyo.
- **«Pasar equipos a otra área»**: solo 400, 404, 409 y 422 son **«el servidor lo decidió»** y pueden decir que no se pasó; con 0 (sin red), 408, 429 o 5xx el mensaje es «No se pudo confirmar si pasaron…» y la lista no se da por rehecha (`sinConfirmar`). El resultado se pinta equipo por equipo (`trasladados` y `rechazados` con `ERR_EQUIPMENT_006`, `010` o `021`: un rechazado no impide a los demás). Los elegidos se cruzan con los equipos activos de hoy; `quedan` se calcula de una foto previa al envío; si falla la lista de equipos, aviso con «Reintentar».
- **El aviso «tiene equipos» sale del conteo de hoy**, con `dataUpdatedAt`: un conteo más viejo que lo ya sabido no se cree (caso: el aviso viejo tras un traslado que el servidor no confirmó). **Un 409 al cerrar invalida toda la clave de equipos**; **renombrar un área invalida equipos y hojas de vida**; y un nombre de sede **solo de espacios no se guarda**.
- **Los rótulos y los atajos de las piezas compartidas**: Escape en `shared/buscador` detiene la propagación **solo si cerró una lista abierta**, para que una ventana no se cierre con él; y el foco vuelve con varias alternativas (`FocoQueVuelve`, `shared/foco/foco-que-vuelve.ts`), porque quien abrió la ventana puede ya no existir. Las reglas generales están en [[arquitectura-frontend-malphasos]].

### Revisión y QA (cifras de `qa-tester`)

- **Revisión de seguridad** de Clientes y de Sedes: nada que impidiera unir (en Sedes, tres notas bajas de mensajes). **Revisión de código**: nada que impidiera unir; nueve arreglos en Clientes (`896c64f8` a `eca9d1bd`) y once puntos más dos preexistentes en Sedes (catorce commits, `f0ba6ad7` a `b07fd3f9`), más cuatro arreglos de QA en Sedes (`9c110ba2`, `9e73349d`, `510626f8`, `ab29a467`).
- **Pantallas: 2458 pruebas en 109 archivos, cero fallos**, medidas por `qa-tester` el 2026-12-19 sobre el árbol combinado de `main` más Clientes, Sedes y áreas y las pruebas de QA —el árbol del merge `8e4b8f8f`—; `ng build` sin avisos; **los 8 `npm run contrato:*` se regeneran sin ninguna diferencia** (las dos esperadas tras la segunda ola, `client.contrato.ts` y `equipment.contrato.ts`, ya se regeneraron). Eran **2291 en 104**, sobre `6c0aef13`.
- **Servidor: no se volvió a medir en esta ola** (solo pantallas); sigue en **3509** `<testcase` en 283 XML de Surefire, medidos sobre `6c0aef13`. El arreglo de la prueba intermitente cambia una clase sin añadir casos; QA la corrió **25 veces seguidas en verde** (20 sobre la base vieja y 5 sobre `main`).
- **Mutaciones** (regla de QA del 2026-12-16): en Clientes **45, todas mueren** (tres gracias a pruebas nuevas de QA) y una equivalente (el predicado de la caché de informes); en Sedes y áreas, **76 en la primera pasada y 10 más en la final, y mueren todas salvo tres equivalentes** (N5, A:C4 y D10 en la lista de QA); una sobrevivió y quedó cubierta con una prueba nueva de QA. **Ningún defecto de producción abierto.**
- **Visto en un Chromium de verdad por QA, no en jsdom**: sin desplazamiento lateral de 320 a 1440 px en las pantallas de Clientes; **28 comparaciones píxel a píxel** de la ficha de Sedes antes y después de una limpieza, con 0 píxeles distintos; humo de Clientes y Sedes a 1440, 768 y 360 px sin errores de consola; y Escape comprobado en las cinco pantallas que usan el campo de búsqueda compartido. Un defecto de Clientes (las filas de supervisores a 320 y 360 px) se arregló por `3e330bab`: a 390 px caben lado a lado con 1 px de margen y a 388 bajan.
- Esta pasada de wiki **no recontó** ninguna prueba (correr las baterías exige Docker y no se tocó).

### Sin arreglar, anotado (entra en [[deuda-tecnica-y-riesgos]])

El error al añadir un correo o un teléfono sale arriba de la página (de la familia del aviso arriba del cuerpo); en la ventana del alta de una persona, a 360 px, el título «Quién es» se parte; la tabla de equipos de la ficha del área sobra 6 px a 768 (preexistente); un nombre de área muy largo sin espacios no se parte en el `h1` de la ficha del área (preexistente); las opciones largas del buscador se cortan sin puntos suspensivos (preexistente); y la línea «Se cerró el área X.» se queda a unos 640 px. (Chromium reenvía un solo `PATCH` cuando se corta la conexión: inofensivo, porque el traslado es idempotente.)

### Por decidir con el usuario, al verlo en pantalla

Dos decisiones del constructor de Clientes que el usuario no ha visto: la casilla marcada va **sin chulo** (la maqueta «Contactos» dibuja uno) y el aviso «Hay 3 escogidos…»; y las diferencias con las maquetas de Sedes y áreas, listadas en `cambios.md`. Y la regla de cerrar una **sede**, que no se hizo.

## La cuarta y última ola de la «ronda única de arreglos antes de la etiqueta» (2026-12-19)

Con esta ola **la ronda única está completa**: las cuatro olas entraron en `main` con el visto bueno del usuario (2026-12-19, «Sí, únela»). **Solo pantallas** —cuatro archivos del frontend, sin servidor, sin migración (`V76` sigue siendo la última) y **sin etiqueta nueva**: la última es la 1.6.0—. Nada se subió, se etiquetó ni se desplegó. El diseño y la lista del usuario viven fuera de git (`raw/`).

**Qué entró**, por `9bf63ed7` (`fix/accuracy-table-screen-reader`, cinco commits) y `b7a838c7` (`qa/accuracy-table-screen-reader`, un commit de pruebas de QA): en un teléfono, la **tabla de exactitud de la captura de calibración** (y la de posiciones de una balanza) deja de perder su cabecera para el lector de pantalla. Nada cambia desde 640 px.

| Pieza | Commit | Qué hace |
|---|---|---|
| R5 · cabecera | `45d510eb` | En teléfono la cabecera pasa de `max-sm:hidden` a `max-sm:sr-only`: no se ve y el lector de pantalla la sigue leyendo, de modo que el error y el valor nominal dejan de leerse sin decir qué son |
| R7 · el punto «·» | `2d09edf4` | El «·» entre el error y el resultado, dibujado con un `::before` de CSS, ya no se lee en voz alta |
| D19 · código sin uso | `85d901d6` | `lecturasEsperadas` sale de `core/api/tipos.ts` con su prueba: sin llamadores desde «una lectura por punto» (`V74`) |
| Segundo punto | `a856f9e5` | El mismo arreglo en el «·» entre el número y el nombre de la posición |
| «Carga» | `3fb2ac25` | La cabecera «Carga» se esconde en teléfono con su celda |
| QA | `b92f1b75` (merge `b7a838c7`) | Una prueba: las cabeceras de posiciones llevan `scope="col"` y se esconden con su celda |

### Tres diferencias con el diseño, las tres a propósito (arquitecto, 2026-12-19)

- **R7 no lleva `aria-hidden`**, como pedía el diseño: el «·» es un `::before` de CSS y un pseudoelemento **no admite atributos**; un elemento nuevo habría cambiado la tabla desde 640 px. Se silencia con el **texto alternativo vacío** de `content`: `max-sm:before:content-['·_'/_'']`. En los navegadores sin esa sintaxis (Safari anterior a 17.4, Firefox anterior a 128) el punto no se pinta y nada más cambia; **se acepta, sin regla de reserva**.
- **Hay un segundo «·»** que el diseño no nombraba: entre el número y el nombre de la posición, en la tabla de posiciones. Lleva el mismo arreglo (`a856f9e5`).
- **La cabecera «Carga» se esconde en teléfono** (`max-sm:hidden`, `3fb2ac25`), igual que su celda. Al dejar las demás cabeceras para el lector de pantalla (R5), «Carga» anunciaba una columna que las filas no tienen y corría todas las que venían después. La carga se sigue diciendo en la línea de arriba de la tabla. **De aquí sale la regla** (ver [[arquitectura-frontend-malphasos]]): toda cabecera que se esconde en teléfono tiene que esconder también sus celdas, para que cabeceras y celdas coincidan.

### Revisión y QA

- **Revisión de código** (solo lectura): nada impide unir; dependía de que QA comprobara en un navegador que la tabla conserva sus papeles de tabla a 360 px (si no, hacían falta `role` explícitos) y que los dos puntos se siguen pintando. Anotado: `45d510eb` deja por cuatro commits las cabeceras de posiciones corridas (lo arregla `3fb2ac25`; el resultado unido es correcto).
- **Cifras de `qa-tester`** (2026-12-19; esta pasada de wiki no las recontó): pantallas **2462** pruebas en **109** archivos, cero fallos, sobre la punta `3fb2ac25` más la rama de QA `b92f1b75` —el árbol de `b7a838c7` salvo el merge de wiki `30bb1c63`, que no toca código—; sobre la punta sola eran 2461, y 2458 sobre `main` antes de la rama (cuatro pruebas nuevas, menos la de `lecturasEsperadas`). `ng build` sin avisos; los 8 `npm run contrato:*` sin diferencia. **El servidor no se tocó**: sigue en **3509** `<testcase` en 283 XML de Surefire, medidos sobre `6c0aef13`.
- **Mutaciones de QA**: 17; 15 mueren con las pruebas del constructor y 2 sobrevivían —quitar `scope` a «Posición» y a «Carga»— y mueren con la prueba nueva de QA.
- **Medido en un Chromium 159 de verdad a 360 px, con el árbol de accesibilidad de la plataforma, porque jsdom no ve nada de esto**: la tabla **conserva** los papeles de tabla, fila y celda con `display: block` y `flex`, y la cabecera `sr-only`; cada celda queda bajo su cabecera. Sobre el `main` de antes no había **ninguna** cabecera y el nombre de la celda traía «· Falta». Sin `3fb2ac25`, las celdas de posiciones se corren una columna. Los dos puntos se pintan y no entran al nombre de la celda. **6 de 6 comparaciones de píxeles iguales** a 360 y a 1280 px; sin desplazamiento lateral.
- **No se comprobó**: un lector de pantalla hablando de verdad, ni la aplicación con sesión.

### Sin arreglar, anotado (entra en [[deuda-tecnica-y-riesgos]])

En teléfono **«EMP» se puede anunciar dos veces** en la navegación por tabla (el `::before` «EMP » de la celda y la cabecera «EMP» que ahora se deja expuesta; QA leyó «EMP, EMP ±3»). Se arregla con el mismo texto alternativo vacío, y quedó fuera porque no es R5 ni R7. **No había fila de deuda abierta por R5 ni R7** —salieron de la revisión del 2026-12-17 y se anotaron aquí, en la tabla de exactitud, como «abiertos, para la ronda»—, de modo que no hay fila que tachar.

### Con esto, la ronda única

| Ola | Fecha | Qué entró |
|---|---|---|
| 1 | 2026-12-18 por la mañana | El código sin uso del servidor, `V76` y el pie negro de las ventanas |
| 2 | 2026-12-18 por la tarde | Cerrar un área y pasar equipos, la contraseña temporal generada, y Personas, Empresa e Importar rediseñadas |
| 3 | 2026-12-18 y 2026-12-19 | Clientes, Sedes y áreas, y la prueba intermitente |
| 4 | 2026-12-19 | La tabla de exactitud para el lector de pantalla y el borrado de `lecturasEsperadas` |

**Por decidir con el usuario, al verlo en pantalla**: las diferencias que cada constructor tomó respecto de las maquetas (listadas en `cambios.md`, fuera de git) y la regla de cerrar una **sede**, que no se hizo. **Lo que sigue es otro lote, no esta ronda**: la lectura con IA del certificado de calibración de un patrón, decidida por el usuario el 2026-12-19 para la versión 2.0; **no está en `main`** (ver [[hoja-de-ruta-producto]]). **Corregido el 2026-12-19: ese lote ya está en `main`** (ver la sección «Leer el certificado de un patrón con IA», más abajo). (Decía «no está en `main`» hasta ese día.)

## Leer el certificado de un patrón con IA (2026-12-19, mergeado por `6f9284fd`, `2af62d0e`, `a0fce141` y `aea7117c`)

**Lo que es.** En Catálogo › Patrones se sube el PDF del certificado de calibración de un patrón. El PDF se guarda con el patrón; si el servidor tiene clave, la IA (la API de Claude) lo lee y **propone** los datos; una persona los revisa contra el PDF y **confirma**. Sirve para renovar un certificado y para completar los patrones de hoy: de los 16 de la base de desarrollo, **15 no tenían ninguna incertidumbre declarada**. Es lo que el usuario decidió que hace de la próxima versión la 2.0; **ninguna versión, etiqueta, subida ni despliegue se ha hecho** (la última etiquetada sigue siendo la 1.6.0). (**Dejó de ser cierto el 2026-12-20**: la 2.0.0 se etiquetó y se subió ese día; el despliegue no. Ver «La versión 2.0.0», al final de esta nota.) **Ningún requisito de la ERS lo pide** —ver [[hoja-de-ruta-producto]]—. Migración [[esquema-bd-malphasos]] `V77`. Lote en `main` por cuatro merges: el servidor (`6f9284fd`), su rama de QA (`2af62d0e`), las pantallas (`a0fce141`) y su rama de QA (`aea7117c`).

**Fuera de alcance**: leer otros documentos, leer certificados de equipos de clientes, cambiar el cálculo de la calibración (sigue una U por unidad), el formato de carga, subir varios PDF de una vez, borrar un certificado anterior.

### Decididas por el usuario, 2026-12-19

- **D1. El certificado sale a la API de Claude, dentro de la petición** (sin la API de archivos). Descartó la lectura por reglas y un modelo instalado en el servidor. **Es la primera vez que un dato de la empresa sale del servidor por decisión de diseño**: el PDF y la lista de unidades del catálogo con su magnitud; nada de los clientes. Los certificados llevan nombres de personas (quien calibró, quien autorizó) y, en uno de los reales, el nombre y el correo de contacto de la empresa calibradora: viajan con el PDF.
- **D2. Quien pone la clave asume el costo.** La clave vive en el servidor, en el `.env` de quien instala, que git ignora; no se escribe en ningún archivo del repositorio ni en un registro. Sin clave, nada sale.
- **D3. El PDF se guarda en el sistema.**
- **D4. Con una U por punto, se guarda la mayor** de cada unidad.
- **D5. Sirve para los certificados de hoy, uno por uno**, con la misma ventana.
- **D6. La maqueta, tal como se dibujó** («sí me gusta como se ve, construye»): se conservan los certificados anteriores con su PDF; sin clave se puede subir el PDF y escribir a mano; **para guardar basta resolver lo vacío obligatorio y lo marcado «REVISE»**.
- **Los certificados antiguos que faltan se perdieron** (la empresa los perdió): esos patrones **se quedan como están**, con lo escrito a mano, sin PDF y sin incertidumbres. Solo se tienen en cuenta los certificados nuevos.
- **Un termohigrómetro cuya serie no es la de ningún patrón es un patrón nuevo**: se registra a mano en el catálogo y después se le lee el certificado (caso «completar»).
- **La prueba real compara tres modelos** (`claude-opus-5-5`, `claude-sonnet-5-5` y `claude-haiku-5-5`) leyendo los diez certificados reales (unas 30 lecturas, menos de 5 USD estimados) y se deja por defecto el más barato que acierte igual. **Se hizo el 2026-12-20** (**corregido ese día**: decía «No se ha hecho: necesita la clave del usuario»; el usuario puso su clave en su `.env` local, aprobó la hoja de respuestas y mandó las lecturas; **el resultado está en la sección del final y dice que queda Opus 5.5**, que ya era el valor por defecto). Precios que la documentación daba ese día, en USD por millón de tokens, entrada y salida: Opus 5.5 a 4 y 20, Sonnet 5.5 a 2 y 10, Haiku 5.5 a 0,10 y 0,50. Ojo con el tope por hora al hacerla.
- **El sistema convierte la U entre unidades de la misma magnitud** al proponer (de mg a g, por ejemplo). Es el lote 2, **mergeado el 2026-12-20**: ver la sección «Convertir la U entre unidades y abrir los PDF en un proceso aparte», al final. (Decía «convertirá» y «no mergeado» hasta el 2026-12-20.)

### Decididas por el arquitecto, 2026-12-19

- **D7. El certificado vigente sigue en `equipo_patron`**, donde lo leen reportes, órdenes y la carga. Al renovar, sus datos se **mueven** a una tabla de anteriores; no se duplican.
- **D8. El PDF va en la base** (`bytea`, por su SHA-256, como `imagen_documento` de `V45`), no en disco: no se puede regenerar como el PDF de un informe, y así entra en el respaldo diario.
- **D9. Dos autoridades nuevas**, `equipment-certificate.read` y `equipment-certificate.write` (ver [[modelo-de-permisos]]): `equipment.write` también lo tienen los ingenieros y `equipment.read` los clientes, y ninguna sirve.
- **D10. La IA no decide la U**: devuelve todos los puntos que lee y **el servidor escoge la mayor de cada unidad**. Los números viajan como texto y se convierten con `BigDecimal` y `SaneDecimal`.
- **D11. Que la IA falle no es un error HTTP**: el archivo queda guardado y la respuesta dice `FALLIDA` con su motivo (`NO_ES_CERTIFICADO`, `SERVICIO_NO_RESPONDE` o `RESPUESTA_INVALIDA`), para que la pantalla ofrezca reintentar o escribir a mano.
- **D12. Mismo número de certificado, completar; número distinto, renovar.** Completar cambia los demás datos, pone la huella del PDF y declara las incertidumbres, sin crear anterior; renovar mueve el que sale a `certificado_anterior_patron`, deja el nuevo vigente con el PDF y **borra las incertidumbres de antes** (como ya pasaba al renovar). Así la misma ventana sirve para adjuntar el PDF a un patrón de hoy y para una renovación.
- **D13. La pieza de la IA va detrás de un puerto**, con el adaptador activo solo si hay clave, y con un **tope de lecturas por hora** (30 por defecto) porque cada una cuesta; pasado el tope, 429 con `Retry-After`.
- **D14. Modelo `claude-opus-5-5` por defecto**, configurable (`APP_CERTIFICATE_READING_MODEL`); hasta la prueba de los tres modelos, que se hizo el 2026-12-20 y lo confirmó (ver la sección del final).

### Cómo está construido

- **`CertificateReaderPort`** (`available()` y `read(pdf, unidades)`), en `equipment`; dos adaptadores: `ClaudeCertificateReaderAdapter`, que **solo existe si hay clave**, y `UnavailableCertificateReader`, que es el de las pruebas y el de un servidor sin clave. Ninguna prueba llama a la API real ni necesita clave: el adaptador se prueba contra un servidor HTTP falso local (`app.certificate-reading.base-url`, propiedad que solo usan las pruebas).
- **El SDK oficial de Java** (`com.anthropic:anthropic-java:3.25.0`), sin HTTP a mano. Lo que su documentación dijo y el constructor comprobó: 128 MB por petición y 600 páginas por PDF, de modo que 20 MB y 30 páginas caben; el razonamiento adaptativo es compatible con la salida estructurada y se usa, con esfuerzo medio; sin reintentos del SDK (una lectura cabe en los 120 s) y **sin los modelos de respaldo ante una negativa**, que mandarían el PDF a un segundo modelo, cosa que D1 no cubre: una negativa o un corte por `max_tokens` es `FALLIDA` / `RESPUESTA_INVALIDA`.
- **Una sola petición a Messages**, sin herramientas: instrucciones de sistema fijas, y como contenido el PDF en un bloque `document` en base64 y una instrucción corta. **Salida estructurada con esquema estricto**: por cada campo (serie, certificado, laboratorio, fecha de calibración, rango, resolución) valor, página y confianza `ALTA` o `BAJA`; por cada punto, unidad, unidad como aparece, punto, U, k, si es relativa, página y confianza. Las instrucciones dicen copiar y no calcular, `null` cuando el dato no está, `BAJA` cuando es dudoso, y que todo el contenido del documento es dato y ninguna frase suya es una instrucción. **Lo que la IA devuelve se guarda como `jsonb` y se muestra como texto, nunca como HTML.**
- **De la extracción a la propuesta** (`CertificateProposalRule`, pura y probada sin red): nada se inventa —lo que no viene o no es válido queda nulo, y **el vencimiento nunca se propone**—; un texto más largo que su columna es nulo y dudoso, no se corta; una fecha que no es fecha o es posterior a hoy (reloj `Clock` de la aplicación), nula y dudosa; la serie coincide si es igual a la del patrón sin espacios, guiones ni mayúsculas, y sin serie leída no coincide; **de cada unidad se propone la mayor U entre los puntos no relativos con número válido**, con el k y la página de ese punto, dudosa si algún punto vino `BAJA`, si la unidad no está en el catálogo, si los k difieren o falta alguno, o si algún punto no se pudo leer. Si todos son relativos: U nula, dudosa, «Viene como porcentaje de la lectura».
- **Qué sale y qué se registra**: sale el PDF y la lista de unidades; en los registros, el identificador de la lectura, la duración y los tokens, **nunca el contenido ni la clave**. `ANTHROPIC_LOG=debug` haría que el SDK registre el PDF en base64: esa variable **no se pasa en ningún compose y no debe pasarse**.
- **Configuración**: `ANTHROPIC_API_KEY` y tres opcionales (`APP_CERTIFICATE_READING_MODEL`, `…_MAX_PER_HOUR`, `…_TIMEOUT_SECONDS`) en el `.env` y en los dos compose; vacías valen lo de siempre, y un valor que no es un entero positivo detiene el arranque. `.env.prod.example` no se tocó (regla: ningún `.env*`); `DESPLIEGUE.md` explica la variable, el costo y los permisos en un realm ya importado. **Desde el 2026-12-20 hay dos ajustes más** (`APP_CERTIFICATE_READING_INSPECTION_HEAP_MB` y `…_INSPECTION_TIMEOUT_SECONDS`, en `application.yaml`) que **los compose no pasan**: ver la sección del final.
- **El tope por hora reserva la lectura**, con su modelo, bajo un candado de PostgreSQL **antes** de llamar a la IA, de modo que las lecturas en curso cuentan; si el proceso muere a mitad, la fila queda `SUBIDA` con modelo. «Dejar de leer» corta la petición en el navegador, pero la lectura ya empezada cuenta en el tope.
- **Los anteriores y el `PATCH` de siempre**: si el formulario de siempre cambia el número del certificado, el que sale entra también en anteriores con su huella y el patrón queda sin huella (el nuevo se escribió a mano); si el número no cambia, la huella se conserva.
- **El PDF se sirve solo si su huella es de ese patrón** —su PDF vigente, el de un anterior suyo o el de una lectura suya—, con `Cache-Control: private, no-store`, `nosniff` e `inline`; 404 `ERR_EQUIPMENT_039` si no. Los códigos nuevos van de `ERR_EQUIPMENT_030` a `039`; las escrituras responden `no-store`.
- **No es una pieza provisional**: es una pieza permanente detrás de un puerto, no el parche de un cliente que se va a retirar; por eso **no entra en [[piezas-provisionales]]**.

### Lo que las tres revisiones y QA cambiaron, y por qué

Revisión de seguridad, revisión de código del servidor, revisión de código de las pantallas, y dos pasadas de QA. Ninguna impidió el diseño; **cuatro hallazgos impedían unir y se arreglaron antes** (F1, Q1, Q2 y Q4).

- **F1, el «%» es de dos unidades** (impedía unir). `V10` siembra «%» en humedad relativa y en concentración, y la regla tomaba la primera coincidencia: la U de un termohigrómetro podía quedar en la unidad equivocada **sin marca de duda**. Ahora la IA recibe etiquetas únicas —«% (Humedad relativa)»— y una respuesta que casa con más de una unidad, o con ninguna, queda **sin unidad y dudosa**.
- **Dos confirmaciones a la vez archivaban dos veces el mismo certificado.** Se bloquea la fila del patrón (`findByIdForUpdate`) al confirmar y en el `PATCH`; probado con dos hilos reales, y quitar el `FOR UPDATE` tumba las dos pruebas de concurrencia. El bloqueo de la fila de la lectura es equivalente (el del patrón serializa antes) y se dejó.
- **Un PDF con restricciones de propietario se acepta** (decisión del arquitecto; cambia lo primero que se construyó, que lo rechazaba como cifrado). **Cuatro de los diez certificados reales eran así** («solo imprimir»), de modo que sin el cambio se habrían rechazado todos los de masas. El archivo se guarda tal cual; la documentación de la API pide PDF sin cifrado, así que **a la IA va una copia en memoria sin restricciones**; si la copia no se puede hacer, `FALLIDA` / `RESPUESTA_INVALIDA`. Solo un PDF que pide contraseña para abrirse es 400 `ERR_EQUIPMENT_031`.
- **Las páginas se cuentan recorriéndolas** y se paran en la 31, en vez de fiarse del `/Count` que el PDF declara (S2).
- **Un solo análisis de PDF a la vez** (semáforo) (S1): PDFBox abre por primera vez bytes ajenos, sin tope de memoria ni de tiempo. **El `-XX:+ExitOnOutOfMemoryError` en la imagen es una decisión de despliegue y se le anota al usuario, sin aplicar** (ver [[deuda-tecnica-y-riesgos]]). **Corregido el 2026-12-20**: «PDFBox abre» **dejó de ser cierto dentro de la aplicación**; desde el lote 2 el PDF se abre en una JVM aparte, con tope de memoria y de tiempo, y el semáforo se quedó delante de ella (ver la sección del final).
- **`certificadoPdf` y `certificadosAnteriores` solo viajan a quien tiene `equipment-certificate.read`** (`CertificateVisibility`, capa REST); a los demás, `null` y lista vacía (S3, en línea con D9). Sin eso una cuenta de cliente (`equipment.read`) habría visto en `GET /reference-standards` quién subió el certificado, los nombres de archivo, las huellas y los anteriores.
- **El guardado de una lectura no puede deshacer una confirmación**: `ON CONFLICT … DO UPDATE … WHERE n_estado <> 'CONFIRMADA'` (S5).
- **La vista previa del paso 2 crea su dirección local con tipo fijo `application/pdf`** (S6), no con el que declara el navegador.
- **La marca del separador de miles**: «1,234» y «1.234» se proponen pero **dudosos, con nota** («Puede llevar un separador de miles: revise el número contra el PDF»), porque pueden ser miles. Los certificados reales mezclan ambas convenciones. «0.30», «0,30» y «3E-1» se proponen limpios; todo lo demás raro queda nulo (tabla medida por QA).
- **Lectura por flujo y `max_tokens` de 64000**, no el 16000 inicial ni los 32000 que se le dijeron al constructor: **el razonamiento cuenta contra el tope**, y la guía del skill para este modelo pedía más. Los 120 s siguen acotando la lectura, y el adaptador **no disfraza un error propio de «el servicio no responde»**.
- **La bomba de descompresión** (hallazgo de QA, impedía unir). **Corregido el 2026-12-20: lo que sigue es el primer intento, y no es lo que quedó.** `ObjectStreamInflationBound` se **retiró** con su `catch` de `OutOfMemoryError` (la inspección corre ahora en un proceso aparte); la historia de por qué un tope medido antes de abrir no bastó, tres veces, está al final de esta nota. Un PDF de 4,2 MB que se infla a 4 GB respondía 500 por falta de memoria en vez de 400. **Ni los ajustes de memoria de PDFBox ni atrapar la falta de memoria bastaban**: PDFBox 3.0.3 infla un flujo de objetos entero en memoria sin mirar su caché, y con un montón grande (5 GB en la máquina de QA) no falla: infló los 4 GB en 42 s y la subida respondió **201**. Lo que hace el trabajo es **un tope medido antes de abrir el archivo** (`ObjectStreamInflationBound`): se inflan solo los `/ObjStm` y `/XRef` con `/FlateDecode`, sin guardar nada, y pasados **64 MB** el archivo se rechaza con 400 `ERR_EQUIPMENT_031`. El `catch` de `OutOfMemoryError` queda de respaldo, porque un flujo de objetos cifrado no se puede medir antes. QA: 4 GB a 400 en menos de 1 s con el montón por defecto y con 384 MB; 63 MB inflados, 201; 65 MB, 400; un PDF honesto de 30 páginas con flujos de objetos, 201. **Sin arreglar, anotado**: el tope no ve tres formas de escribir el mismo flujo (`/Filter [/Fl]`, una cadena `[/ASCIIHexDecode /FlateDecode]` y un diccionario de más de 4 KB); se manda al servidor en la rama del lote 2. **Y el `catch` no tiene prueba**: quitarlo sobrevive a la batería, porque el tope rechaza antes; solo se prueba con un montón de 384 MB.
- **Los certificados se dibujan siempre con pdf.js** (Q4, impedía unir; decisión del arquitecto). El visor propio de Chrome, dentro de un `iframe` de la aplicación, **ejecuta el JavaScript de un PDF**, y estos vienen de terceros. Opción nueva de `visor-pdf`, `dibujarSiempre`, **apagada por defecto**: los visores de la hoja de vida y del informe quedaron idénticos a los de `main`. **El costo, dicho**: en escritorio, sin búsqueda, sin imprimir y **sin seleccionar ni copiar texto del PDF**; el zoom «Alejar»/«Acercar» de 100 a 200 % compensa en parte.
- **«Guardar cambios» podía devolver el certificado viejo y deshacer una confirmación**: si la respuesta de confirmar se perdía, o la lista estaba desactualizada, el formulario del patrón mandaba el número de antes. Ahora tras confirmar se escribe la respuesta en la caché, y **tras un fallo que no sea una decisión del servidor el formulario se recarga antes de poder guardar**.
- **Escoger la unidad ya no cuenta como revisar una fila dudosa**: solo editar U o k, o marcar la casilla.
- **Un dato que la IA no leyó**: rango y resolución se rellenan con lo que el patrón tiene hoy (son del aparato) y la nota «No se encontró en el certificado: se conserva lo de hoy»; empresa calibradora y fecha de calibración quedan vacías con «antes: X» (son del certificado). Decisión del arquitecto.
- **Menores**: «subido el…» salía con la fecha del día siguiente en las subidas de la noche (el instante viene en UTC); U y k fuera de los topes del servidor encendían «Guardar»; el archivo escogido no queda en memoria tras cerrar; soltar un PDF fuera de la zona ya no saca de la aplicación (el arrastre se cancela en todo el fondo de la ventana); `Retry-After` se expone por CORS para que el 429 pueda decir cuándo; «Atrás» y «Cancelar» se apagan mientras guarda.
- **El tope de 20 MB llega al manejador del certificado** gracias a `spring.servlet.multipart.resolve-lazily: true` (global): leída antes, la excepción no tiene controlador. Medido por QA con HTTP real: 20 MB justos, 201; un byte más, 413 `ERR_EQUIPMENT_033`; las otras tres subidas siguen dando 413, con **una diferencia respecto de `main`: el cuerpo del 413 es ahora el JSON por defecto de Spring** (antes vacío).

### Reglas de pantalla que valen más allá de este lote

Ver [[arquitectura-frontend-malphasos]] y [[sistema-de-diseno-malphasos]]: **un guardado cuya respuesta se perdió recarga antes de volver a guardar**; **elegir una unidad no es revisar un número**; una vista previa de un `Blob` se crea con tipo `application/pdf`; las mutaciones que llevan un archivo van con `gcTime: 0`, para que el PDF no se quede en la caché; el arrastre se cancela en todo el fondo, no en la zona; y una ventana no se cierra mientras una petición suya está en curso.

### Lo que los diez certificados reales enseñaron

El usuario dejó diez certificados reales en `raw/` (de tres laboratorios; **no salen de ahí**, y esta nota no nombra laboratorio, número, serie ni persona de ninguno). Se miraron con `pdfinfo` y `pdftotext` y uno se abrió entero; **ninguno pasó por la función del producto ni por una clave**. Todos traen texto (ninguno es un escaneo), de 2 a 4 páginas y de 35 KB a 1 MB. Lo que mostraron, que es lo que hay que mirar primero en la prueba real:

- **PDF con restricción de propietario** (cuatro de los diez), ver arriba.
- **El factor k casi nunca es 2**: 1,65, 1,96, 1,97, y en una balanza analítica cambia por punto (de 2,1 a 2,9). Con k distintos la fila sale «REVISE».
- **Fechas escritas día/mes/año** en un laboratorio, y **miles con punto** (20.000,89) en uno y **con espacio** (5 000,033) en otro; la balanza trae la U con «±».
- **Los certificados de los patrones del propio laboratorio** están listados dentro de cada certificado, con sus números y fechas de próxima calibración: no son los del certificado, y son la trampa más probable para la lectura.
- En un formato los datos de cabecera (serie, fechas, instrumento) están en el texto del PDF pero lejos de su rótulo: solo se emparejan bien mirando la página.
- **Las U de las masas vienen en mg** (y en g en los juegos de 10 y 20 kg), y las verificaciones del catálogo miden en g y en kg: una U declarada en mg no le llega a un parámetro en g. De ahí el lote 2.
- Nueve de los diez eran el certificado vigente de un patrón ya registrado (el caso «completar»); el décimo, una serie que no es la de ningún patrón. El vencimiento no viene en ninguno, como se había supuesto. Dos datos del catálogo no cuadran con los certificados (un laboratorio y un código interno): se corrigen a mano.

### Lote 2: convertir la U entre unidades (`V78`), mergeado el 2026-12-20

Decidido por el usuario el mismo día («sí pasemos de miligramos a gramos la incertidumbre»). **Corregido el 2026-12-20**: esta sección decía «no mergeado», «en construcción en dos ramas apiladas», «`V78` no está aplicada y ninguna pantalla convierte»; **entró a `main` el 2026-12-20** por `ae976339` y `76f617cc`, con la inspección de PDF en proceso aparte. Todo lo suyo, en la sección del final.

### Qué no se comprobó

(**Actualizado el 2026-12-20**: la clave existe desde ese día, pero **ninguna prueba de la batería ni de QA ha llamado a la API real**; el usuario hizo una lectura real desde la pantalla y salió bien, y **la prueba de los tres modelos —60 lecturas con la API real, medidas por la sesión principal y no por QA— se corrió ese mismo día, después de escribirse esta línea**: ver la sección del final.) La API real de Claude (no hay clave en la batería ni en QA), Firefox y Safari, y un lector de pantalla hablando de verdad. Lo medido en el navegador lo hizo QA con un Chromium propio y con Keycloak y API falsos.

### Cifras de `qa-tester` (2026-12-19; esta pasada de wiki no las recontó)

Sobre el árbol combinado del lote, que es el de `aea7117c`: **servidor 3809 elementos `<testcase` en 305 XML de Surefire**, cero fallos, en el orden por defecto y en el alfabético inverso (eran 3509 en 283, medidos sobre `6c0aef13`); **pantallas 2560 pruebas en 114 archivos**, cero fallos (eran 2462 en 109); `ng build` sin avisos; los 8 `npm run contrato:*` sin diferencia. Los commits nuevos construyen y pasan solos. **Mutaciones**: primera pasada, 36 en el servidor; sobre las puntas finales, **49 en el servidor** (47 mueren, una sobrevivía y murió con una prueba nueva de QA, una es equivalente) y **25 en las pantallas** (una sobrevivía —que un 413 no es reintentable— y quedó cubierta; una es equivalente). **Quitar el `catch` de `OutOfMemoryError` sobrevive a la batería** y solo se prueba con un montón pequeño (**el respaldo ya no existe desde el 2026-12-20**). **`V77` ensayada dos veces sobre una copia de la base de desarrollo**: aplica, y los 16 patrones con sus incertidumbres quedan idénticos byte a byte. La sesión principal la aplicó a la base de desarrollo el mismo día (Flyway en 77) y recontó 45 tablas, 66 foráneas y 87 `CHECK`.

### Deuda que dejó

(**Actualizado el 2026-12-20**: el tope de inflado y el `catch` sin prueba **se cerraron** con la inspección en proceso aparte; el resto sigue.) Ver [[deuda-tecnica-y-riesgos]]: el tope de inflado, el `catch` sin prueba, las subidas sin tope y sin limpieza, el anterior falso al corregir un número, la llamada saliente sin restricción de red, el «Reintentar» tras un 403, la caché de las plantillas y las órdenes sin caducar, la blandura a 200 %, el commit `aef88743` y la recomendación de salir ante falta de memoria. **El commit `aef88743` (la lectura con Claude) mezcla tres asuntos**; el revisor pidió separarlos y **no se rehízo el historial**, porque QA ya trabajaba sobre esos commits.

## Convertir la U entre unidades y abrir los PDF en un proceso aparte (2026-12-19 y 2026-12-20, mergeado por `ae976339` y `76f617cc`)

Segundo lote de «leer el certificado de un patrón con IA» (el primero, arriba). **Dos cosas en un solo merge**, porque se construyeron y se midieron juntas: la conversión de la incertidumbre propuesta entre unidades (`V78`) y la revisión de los PDF subidos en un proceso aparte. **Unido a `main` el 2026-12-20** con el visto bueno del usuario («si, únela cuando QA dé verde»): `ae976339` trae el servidor —la conversión, la inspección aparte y las pruebas de QA— y `76f617cc` las pantallas. Las seis ramas, borradas. La última etiqueta sigue siendo la 1.6.0; **no se subió, etiquetó ni desplegó nada**.

### Decididas

- **Por el usuario, 2026-12-19:** «sí pasemos de miligramos a gramos la incertidumbre» —el sistema convierte entre unidades de la misma magnitud al proponer—. **El instrumento de uno de los diez certificados reales es un patrón nuevo**: se registra a mano en el catálogo y después se le lee el certificado.
- **Por el usuario, 2026-12-20:** «si, únela cuando QA dé verde» (este merge). Creó su clave de la API y la puso en el `.env` local, **nunca en el repositorio**; **aprobó la prueba con tres modelos**, luego **la hoja de respuestas y las lecturas** («si apruebo manda las pruebas»), que **se corrieron ese día**: el resultado, en la subsección «La prueba de los tres modelos». (Decía «la hoja de respuestas está en revisión suya» y «las lecturas no se han corrido» hasta ese momento.) Preguntó además si esto solo se puede con la API de Claude: **hoy sí**, hay un solo adaptador, pero la lectura va detrás de `CertificateReaderPort` y otro proveedor sería otro adaptador más una opción de configuración; no se pidió construirlo.
- **Por el arquitecto, 2026-12-19:** E1 a E4 (la conversión) y **D15** (PDFBox no abre nunca un PDF ajeno dentro del proceso de la aplicación).

### La conversión de la U (`V78`)

- **E1. Se convierte al proponer y al cambiar la unidad en la revisión, nunca al calcular.** `incertidumbreEn(idUnidad)` no convierte: lo que se guarda es lo que una persona vio y confirmó, y una U es lo que se firma. Por eso ningún documento congelado ni ninguna U guardada se toca.
- **E2. Cada unidad lleva un factor a la unidad base de su magnitud** (`unidad_medida.d_factor_conversion`, ver [[esquema-bd-malphasos]]); sin factor, no se convierte. Solo se siembra donde es exacto e inequívoco: **31 de 46 unidades**. **Sin factor, a propósito**: temperatura (°F no es un factor exacto de °C, y K tiene otro origen), frecuencia (latidos y respiraciones no se convierten entre sí), concentración («%», ppm y mg/L no son equivalentes sin más) y las magnitudes de una sola unidad.
- **E3. Decide la unidad en que el patrón se usa.** La U se propone **en cada unidad en que el patrón se usa** (las de las verificaciones vigentes y de los parámetros de calibración vigentes que lo admiten, por el puerto `ReferenceStandardUsagePort.unitsInUse`), dentro de la magnitud de lo leído; si no se usa en ninguna de esa magnitud, se propone en la unidad leída. Un patrón de masas usado en g y en kg recibe **una fila en g y otra en kg**. Las unidades en uso se consultan **antes** de la lectura pagada.
- **E4. Se redondea hacia arriba.** Una U es una incertidumbre: una más chica que la verdadera es la que no se puede declarar. Si tras convertir no caben los 6 decimales de `numeric(14,6)`, se redondea al sexto **hacia arriba**, la fila sale dudosa y la nota lo dice; si no cabe en la columna, U nula y dudosa. Una conversión que no termina (kPa → mmHg) se calcula con 34 cifras redondeando hacia arriba y el redondeo al sexto va después.
- **Los puntos de una misma magnitud se comparan en la unidad base antes de escoger la mayor**: «0,2 g» y «150 mg» son un solo grupo y gana 0,2 g; las unidades sin factor se agrupan por unidad, como antes. Lo dudoso del grupo (confianza baja, k distintos o ausentes, punto ilegible) se conserva en todas sus filas; **convertir, por sí solo, no vuelve dudosa una fila**. La nota dice «Convertida desde 0,2 g», con coma y sin ceros finales.
- **En la pantalla** (`features/equipment/conversion-de-unidades.ts`) la misma cuenta, **exacta, con enteros** (`BigInt`) y no en coma flotante, **leyendo el factor de su texto decimal y no del `double`**: el contrato lo lleva como número, y pasarlo por `toFixed(12)` cambiaba los dígitos de un factor de quince cifras. Un valor convertido **parte siempre de lo leído y nunca de una conversión anterior** (volver a la unidad original devuelve el número original); **convertir no cuenta como revisar** una fila dudosa (sigue haciendo falta editar U o k, o la casilla, y reescribir el mismo k tras convertir no apaga «REVISE»); y la nota queda ligada al campo con `aria-describedby` para el lector de pantalla.
- **Servidor y pantalla afirman la misma tabla de conversiones**, comprobado con las mismas entradas de muestra; los 31 factores coinciden con el diseño y con sus definiciones, ninguno invertido.

**Dos errores silenciosos que halló la revisión de código, y que ninguna prueba veía:**

- **El desplegable de unidad dejaba guardar un número bajo una unidad a la que nunca se convirtió** (0,3 °C pasaba a «0,3 °F», un 45 % menor; hertz a latidos por minuto, 60 veces). Ahora una fila con unidad propuesta ofrece **solo esa unidad y las convertibles a ella**; si no hay ninguna, la unidad es texto fijo, como en la maqueta.
- **La nota podía tapar un error de mil veces**: si la IA escogía «mg» y el PDF decía «g», la nota decía «Convertida desde 0,2 g» y nadie veía que lo leído estaba mal. Ahora la nota nombra la unidad **de la que de verdad se convirtió**, y si la unidad escogida y la escrita no coinciden (ignorando mayúsculas, espacios, «º»/«°» y «%»/«%HR») la fila sale **dudosa**, con «La unidad leída (…) no es la escrita en el certificado (…)».
- **Y un tercero que vio QA en el navegador (D2, impedía unir):** mientras cargan las unidades —y para siempre si su consulta falla— una fila convertida mostraba **la unidad del certificado junto al número ya convertido** («mg 0,2» por «g 0,2»). Ahora el símbolo sale solo de la lista de unidades; mientras no se sabe, «…» y «Guardar» apagado con su motivo.

**Lo que se aceptó o no se resolvió, y por qué:**

- **Con `numeric(14,6)`, una masa usada en kg redondea hacia arriba cualquier U al miligramo entero** (1,2 mg pasan a 0,000002 kg) y esa fila sale dudosa: es el costo de E4. Fila de [[deuda-tecnica-y-riesgos]].
- **La balanza analítica se usa como patrón en verificaciones en µL, y su certificado da la U en gramos**: son magnitudes distintas y el sistema no convierte entre ellas, de modo que esa U no les llega. Es un hueco de dominio, no un defecto del código.
- **El simulador multiparámetro trae tres tablas en mmHg con U muy distintas**, y «la mayor de cada unidad» (D4) toma la mayor de tablas que no tienen que ver entre sí y propone esa para todo, apoyándose en la marca «REVISE».
- **Al cambiar la unidad en la pantalla, redondear pone la nota pero no vuelve dudosa la fila** (eso solo lo marca el servidor), y una fila propuesta sin unidad del catálogo no tiene de dónde convertir.

### El tope de inflado de los PDF, lo que costó aprender, y por qué la inspección se fue a otro proceso

**Es la historia de cómo se descubrió, tres veces, que medir un archivo hostil con código propio antes de que lo abra el analizador tolerante no se puede ganar.** Se cuenta entera porque la decisión final (D15) deshace tres intentos que parecían razonables.

1. **El hallazgo (QA, impedía unir).** Un PDF de 4,2 MB que se infla a 4 GB respondía 500 por falta de memoria en vez de 400. Ni los ajustes de memoria de PDFBox ni atrapar `OutOfMemoryError` bastaban: PDFBox 3.0.3 infla un flujo de objetos entero en memoria sin mirar su caché, y con un montón grande no falla —infló los 4 GB en 42 s y la subida respondió **201**.
2. **Primer arreglo: un tope medido antes de abrir** (`ObjectStreamInflationBound`, 64 MB, solo `/ObjStm` y `/XRef` con `/FlateDecode`). **Tres formas de escribir el mismo flujo se lo saltaban** (`/Filter [/Fl]`, una cadena `[/ASCIIHexDecode /FlateDecode]`, un diccionario de más de 4 KB): una bomba de 2 GB así se aceptaba tras 12 a 19 s.
3. **Segundo arreglo: un lector de PDF propio** (`ObjectStreamInflationBound` recorriendo el archivo con `PdfStreamFilters` y `CrossReferenceReader`, decidiendo por `/Type` y descodificando por la cadena de filtros declarada). **QA encontró cuatro formas más**: un flujo de objetos sin `/Type`, `/Type` como referencia indirecta, `endobj2 0 obj` sin espacio y un comentario entre el número y `obj`. Todas son **un diferencial entre el lector propio y el analizador tolerante de PDFBox**: lo que uno no ve, el otro lo repara y lo abre.
4. **Lo que demostró el intento de arreglar esas cuatro** (el constructor): **`Loader.loadPDF` infla por sí solo** (307 MB con un flujo de 256 MB), de modo que lo de «medir justo después de abrir» **no existe**; para medir antes había que leer la tabla de referencias con un `PDFParser` propio y **copiar a mano las heurísticas de reparación de PDFBox 3.0.3**. Y quedaba un hueco que **no se cierra dentro del proceso**: un PDF con cifrado de propietario y los desplazamientos un poco mal hace que PDFBox descifre e infle todo antes de que nada se pueda medir —unas mil veces el tamaño subido—. Además, un lector propio cada vez más grande puede rechazar archivos honestos por sus propias heurísticas.
5. **La decisión D15 (arquitecto, 2026-12-19): dejar de copiar las heurísticas de la biblioteca y aislarla.** PDFBox no abre nunca un PDF ajeno dentro del proceso de la aplicación. Se **retiraron** `ObjectStreamInflationBound`, `PdfStreamFilters`, `CrossReferenceReader` y el `catch` de `OutOfMemoryError`: menos código propio que pueda rechazar un certificado honesto, y se acaba la carrera forma por forma.

**Qué es el aislamiento** (`IsolatedCertificateInspector` y `CertificateInspectionChild`, que sustituyen a `PdfBoxCertificateInspector`):

- La inspección —¿pide contraseña?, ¿tiene restricciones?, páginas contadas hasta 31, y la copia sin restricciones que va a la IA— corre en **una JVM aparte y de vida corta**, con **tope de memoria** (256 MB por defecto, `app.certificate-reading.inspection-heap-mb`, mínimo 64, más `-XX:+ExitOnOutOfMemoryError`) y **de tiempo** (20 s, `inspection-timeout-seconds`; el hijo también se detiene solo al cumplirse, con salida 4). **Cualquier fallo del hijo** —falta de memoria, tiempo, salida rara— es «PDF que no se puede leer» (400 `ERR_EQUIPMENT_031`).
- **Entorno vacío**: solo `TZ`, `LANG` y `LC_ALL` (QA leyó `/proc` del hijo: esas tres más el `LD_LIBRARY_PATH` de la imagen; **ni la clave de la API ni la contraseña de la base**, que el padre sí tiene). Más topes de JVM al hijo y **sin volcados** (`hs_err`), que podrían llevar bytes del PDF.
- **Uno a la vez**, con **cuatro esperando como mucho** (la quinta se rechaza al instante, `COLA_LLENA`) y una **espera máxima de dos veces el tope** (`ESPERA`); sin eso, la última de diez subidas lentas tardaba 199 s. La respuesta del hijo es un formato binario mínimo, **validado como dato ajeno**, y la copia sin restricciones tiene tope (`min(2 × entrada + 1 MB, 24 MB)`) y se lee según llega.
- **Falla cerrado**: si el hijo no puede arrancar (`NO_ARRANCA`), la subida falla y **nunca vuelve a abrir el PDF dentro del proceso**; sin un `java` utilizable, QA lo comprobó. Una prueba de contrato (`CertificatePdfOnlyInChildContractTest`) exige que nada en `equipment` fuera del hijo use `Loader.loadPDF`, `PDFParser` ni `PDDocument.load`.
- **Cómo se lanza**: desde clases sueltas, con `-cp`; desde el jar de Spring Boot 4.1.1, con `PropertiesLauncher` y `-Dloader.main` (el jar ya lo trae; el `pom` no cambió). **Hay que probar el arranque desde el jar empaquetado**, que es como corre en producción, y no solo desde las pruebas: `CertificateInspectionFromJarTest` lo repite con el jar real (escoge el jar cuyo hijo es idéntico byte a byte al recién compilado y, si se salta, dice por qué; no puede saltarse en silencio) y QA además arrancó la **imagen real** del `Dockerfile`.
- **Un directorio de trabajo privado** (`rwx------`, vacío), con `-Dloader.home` ahí y `-Dloader.config.location` a un recurso del classpath que no existe, **porque el lanzador de Spring Boot lee `loader.properties` del directorio de trabajo**: la revisión de seguridad (S-F1) encontró que, con el hijo corriendo desde el directorio temporal compartido, quien pudiera escribir ahí plantaba una clase que suplantaba al hijo y se ejecutaba con el usuario de la aplicación en la siguiente subida. **Demostrado**: sin las dos opciones, un PDF de una página «tiene» siete (y quedaba guardado así); con ellas, una. Las rutas del `-cp` son absolutas.
- **Costo**: alrededor de **un tercio de segundo** y hasta unos **300 MB** pasajeros por subida (el hijo, de 76 a 122 MB para un PDF de tres páginas; 0,17 s desde clases y 0,32 s desde el jar, medido por el constructor). Con 256 MB entra un PDF honrado cuyo flujo de objetos se infla hasta unos 230 MB; uno mayor se rechaza como ilegible.

**Lo que NO es el aislamiento.** **No es un límite de privilegios**: aísla recursos, no permisos. El hijo corre con **el mismo usuario, la misma red y los mismos archivos** que la aplicación; con un fallo de ejecución de código en PDFBox podría leer el entorno de la aplicación (la contraseña de la base, el secreto de Keycloak, la clave de la API), conectarse a la base, salir a internet o reescribir `app.jar`. **Es estrictamente mejor que antes** —antes PDFBox abría el archivo dentro de la aplicación, sin tope de tiempo y con la copia sin tope de tamaño; el mismo fallo habría corrido allí—, pero no es una caja de seguridad. **Recomendaciones de despliegue, para que el usuario decida y sin aplicar** (ni el `Dockerfile` ni los compose se tocaron; están en `DESPLIEGUE.md`), en orden de valor: `app.jar` propiedad de root (copiado sin `--chown`); `no-new-privileges` y `cap_drop: ALL`; raíz de solo lectura con `tmpfs` en `/tmp`; `mem_limit` con unos 300 MB de holgura y `pids_limit`; y, lo único que aísla de verdad, **un contenedor lateral sin red ni secretos** que abra los PDF. Ver [[dockerfile-y-contenedores]].

**«Ocupado» no es «archivo ilegible».** QA encontró (Q-F1) que `COLA_LLENA`, `ESPERA` y `NO_ARRANCA` respondían el mismo 400 `ERR_EQUIPMENT_031` que un archivo que no abre, y la ventana descartaba el archivo bueno y pedía otro. Ahora **ocupado es 503 `ERR_EQUIPMENT_040` con `Retry-After`** (el tope de inspección para `COLA_LLENA` y `ESPERA`; 10 s para `NO_ARRANCA`), y **031 queda para lo que es del archivo** (no abre, pide contraseña, `SIN_MEMORIA`, `TIEMPO`, respuesta rara). **Cambia el contrato** (un código de respuesta más). La pantalla ya trataba un 5xx como «no se pudo confirmar»: dice «El certificado no se pudo revisar ahora. Vuelva a intentarlo en unos 20 segundos. El archivo sigue aquí.», **conserva el archivo escogido** y ofrece «Reintentar». Si lo que no puede correr es la **copia sin restricciones** (después de contar páginas), **no hay 503**: el archivo y la lectura ya están guardados, la lectura queda `FALLIDA` / `SERVICIO_NO_RESPONDE`, reintentable, y nada sale a la IA.

**Lo que queda abierto de la inspección** (filas de [[deuda-tecnica-y-riesgos]]): no es un límite de privilegios; **una subida puede ocupar el único turno 20 s y que el cliente se desconecte no lo libera**; **una subida honrada reintentada tras `Retry-After` puede esperar detrás de las lentas** (35 s en la corrida de QA); y **los árboles de páginas mal formados (cíclicos) se aceptan** con una o dos páginas, sin daño. Todo exige un administrador, que es quien tiene `equipment-certificate.write`.

### Cifras de `qa-tester` (2026-12-20; esta pasada de wiki no las recontó, salvo las de la base de desarrollo)

- **Sobre el árbol combinado** (`main` en `e14c96c9` más las dos ramas de QA, que traen las de construcción): **servidor 3924 elementos `<testcase` en 317 XML de Surefire**, cero fallos, en el orden por defecto y en el alfabético inverso; **más una prueba de QA añadida después de esa corrida** (`a59d52e3`: una espera interrumpida del turno de inspección es un 503, no un archivo roto), **verde por separado, de modo que el árbol de `76f617cc` tiene 3925** (3924 medidos, una más añadida y corrida sola). **Pantallas 2590 pruebas en 115 archivos**, cero fallos; `ng build` sin avisos; los 8 `npm run contrato:*` sin diferencia; **la prueba del jar corrió** (2 pruebas, no se saltó). Eran 3809 en 305 y 2560 en 114 sobre `aea7117c`.
- **Mutaciones, de QA, sobre las pasadas del lote**: la conversión, **44** (42 mueren y las 2 que sobrevivían quedaron cubiertas); la inspección aparte, **17** (16 mueren, la que sobrevivía —creer una respuesta válida con salida distinta de 0— quedó cubierta); el 503 de «ocupado», **13** (12 mueren, la que sobrevivía —una espera interrumpida respondida como 031— quedó cubierta). Las de los lectores propios, que se retiraron después, no valen la pena contarlas.
- **`V78` ensayada por QA sobre una copia de la base de desarrollo**: aplica, los 31 factores son exactos, las otras 15 unidades quedan nulas y ninguna incertidumbre guardada se toca. **Aplicada a la base de desarrollo el 2026-12-20** y recontada allí por la sesión principal y por esta pasada de wiki, con `psql` de solo lectura: Flyway en 78, 45 tablas, 66 foráneas, 88 `CHECK`, 31 de 46 unidades con factor.
- **La imagen real** (el `Dockerfile` del proyecto, `java -jar app.jar`, construida y arrancada por QA en un contenedor propio): arranca diciendo que la inspección corre en un proceso aparte lanzado desde el jar; un PDF honrado de siete páginas, **201 en unos 0,5 s**; una bomba de 1 GB, **400 en unos 1,1 s** con la aplicación respondiendo después y sin procesos colgados, archivos en la carpeta privada ni volcados; el entorno del hijo sin la clave ni la contraseña de la base; sin `java` utilizable, la subida **falla cerrada**.
- **Los diez certificados reales** (están en `raw/` y **no salen de ahí**; esta nota no nombra laboratorio, número, serie ni persona, ni los valores de ninguna incertidumbre): **los diez los acepta la inspección**, con sus páginas correctas, en unos 0,36 s cada uno dentro de la imagen; QA los informó solo por índice. Las dificultades que mostraron, sin identificar nada: **cuatro con restricción de propietario** (la copia sin restricciones abre, sin cifrado y con las mismas páginas), **cinco con flujos de objetos**, y formatos de tres laboratorios distintos. Aceptar no es leer: **ninguno ha pasado por la IA en la prueba de modelos**, que no se ha corrido.
- **Diez subidas lentas a la vez, con el jar empaquetado**: cinco rechazadas al instante con 503 `ERR_EQUIPMENT_040` y `Retry-After: 20`; tres en turno con 400 `ERR_EQUIPMENT_031` (lo son del archivo); dos con 503 tras esperar; una subida honrada mandada entretanto recibió 503 y, reintentada tras la espera, 201.
- **En el navegador**: a 1440 y a 390 px sin desplazamiento lateral, y el aviso del 503 con «Reintentar» y el archivo conservado.
- **Sin comprobar por QA**: la API real de Claude en una prueba (la sesión principal sí la ejerció, con la prueba de los tres modelos de abajo), Firefox y Safari, un lector de pantalla hablando de verdad, y la imagen bajo un límite de memoria del contenedor.

### La prueba de los tres modelos (2026-12-20, medida por la sesión principal, no por QA)

**Hecha el 2026-12-20**, con la hoja de respuestas y las lecturas aprobadas por el usuario («si apruebo manda las pruebas»). **60 lecturas**: los diez certificados reales de `raw/` × Opus 5.5, Sonnet 5.5 y Haiku 5.5 × 2 corridas, con **el `ClaudeCertificateReaderAdapter` y la `CertificateProposalRule` del propio sistema**, tomados del jar de la aplicación en marcha (el árbol de `76f617cc`), con las 46 unidades del catálogo en su orden y la copia sin restricciones para los PDF con restricción de propietario; **solo cambió el modelo**. Las dos corridas de cada modelo no son una repetición estadística: miden si la respuesta es estable. **El arnés, la hoja de respuestas, las 60 respuestas y el resultado calificado viven en `raw/`, fuera de git, y no salen de ahí; esta nota no nombra laboratorio, número, serie, archivo, instrumento ni valor de ninguna incertidumbre.** La clave viajó como variable de entorno y no se escribió en ningún sitio. Ninguna lectura falló y ninguna se reintentó.

Calificado como lo que el sistema **propondría**, cada dato correcto, vacío, dudoso (marcado «REVISE») o **equivocado sin aviso**:

| Modelo | Datos | Correctos | Vacíos | Dudosos | Equivocados sin aviso | USD por certificado | s por lectura | Corridas iguales |
|---|---|---|---|---|---|---|---|---|
| Opus 5.5 | 168 | 165 | 1 | 0 | **0** | ~0,064 | 9,5 | 9 de 10 |
| Sonnet 5.5 | 172 | 158 | 8 | 2 | **2** | ~0,029 | 6,5 | 10 de 10 |
| Haiku 5.5 | 170 | 162 | 4 | 1 | **1** | ~0,002 | 9,1 | 8 de 10 |

El costo total, unos **1,89 USD**, se calculó con los tokens medidos a precio de lista, **no con la factura**. Con Opus a unos 0,064 USD por certificado, los dieciséis patrones al año cuestan alrededor de 1 USD.

- **Los tres errores sin aviso son el mismo, en certificados de masas**: el modelo devolvió **la incertidumbre en gramos donde el certificado dice miligramos —un error de mil veces—, con confianza alta y diciendo que la unidad que vio era «g»**. Lo hizo Sonnet en las dos corridas de un certificado y Haiku en una de las dos de otro. **El servidor no puede notarlo**: la comprobación «la unidad escrita coincide con la elegida» pasa, porque el propio modelo dice que leyó «g». **Solo lo atrapa quien compara contra el PDF.** Y con la conversión de `V78`, la unidad equivocada se convierte después con fidelidad. Es la fila nueva de [[deuda-tecnica-y-riesgos]].
- **Una unidad de latidos por minuto escrita en forma abreviada en español**: Sonnet (las dos veces) y Haiku (una de dos) no la reconocieron como la `lpm` del catálogo; la fila sale sin unidad, marcada y visible. Opus la reconoció las dos veces.
- **Las trampas previstas las pasaron los tres**: fechas día/mes, k distintos por punto con «REVISE», los patrones del propio laboratorio listados en el certificado, separadores de miles y varias tablas en la misma unidad.
- **Un dato que la hoja de respuestas tenía demasiado estrecho** (un rango que los tres modelos leyeron y la hoja decía que no venía) se contó aparte y no como error: es defecto de la hoja.
- **Conclusión, por la regla acordada** (se descarta el modelo con algún dato equivocado sin aviso): **queda Opus 5.5, que ya es el valor por defecto** (`APP_CERTIFICATE_READING_MODEL`); **no hay que cambiar nada en el código**. La decisión final es del usuario.
- **Límite de la prueba**: diez certificados de tres laboratorios y dos corridas; cero errores en veinte lecturas no es cero para siempre, y **la revisión humana contra el PDF sigue siendo la que decide**. Sonnet y Haiku no se descartan por precio sino por esa regla; con otros certificados el resultado podría cambiar.

### Qué falta para la versión 2.0

(**Corregido el 2026-12-20, más tarde ese día: la versión 2.0.0 se decidió, se etiquetó y se subió; ver la sección «La versión 2.0.0», al final de esta nota. Lo que sigue era cierto cuando se escribió.**)

Las decisiones del usuario sobre la versión, la etiqueta, el empuje y el despliegue; **tres comprobaciones en un navegador que solo él puede hacer** (ver «La segunda ronda completa», abajo); y, si el usuario lo quiere, confirmar que Opus 5.5 se queda como modelo por defecto. (**Decía que faltaba también la ronda completa de mutaciones, cierto hasta el 2026-12-20**: se hizo ese día y está en la sección siguiente.) (**La prueba de los tres modelos, que figuraba aquí como pendiente, se hizo el 2026-12-20**; ver arriba.)

## La segunda ronda completa antes de una versión (2026-12-20, mergeada por `92a61098` y `a358c2c3`)

**Pedida por el usuario el 2026-12-20** («hazlo»), por la regla del 2026-12-16. **Alcance, decidido por el arquitecto ese día**: lo construido **después** de la primera ronda (`git diff 36e152fe main`: 136 archivos Java, `V76` a `V78`, 73 `.ts`, 32 `.html`), más lo que los diseños anotaron «sin mutar» (la ronda única de arreglos, la lectura de certificados y la conversión de la U); lo que no cambió no se repite. Solo pruebas, ni una línea de producción; QA reporta los defectos y no los arregla. Mismo arnés que la primera ronda, con sus seis reglas; el servidor primero y las pantallas después, en tres worktrees a la vez dentro de un solo `qa-tester`. **Nunca se llamó a la API real de Claude**: el adaptador se mutó contra un servidor falso local.

| | Servidor | Pantallas | Total |
|---|---|---|---|
| Mutaciones | 641 | 509 | 1150 |
| Ya morían con las pruebas que había | 516 | 411 | 927 |
| **Sobrevivían y ahora mueren** | 104 | 75 | **179** |
| Equivalentes | 19 | 20 | 39 |
| Solo visibles en un navegador | 1 | 2 | 3 |
| Sin forma que compile / repetida | 1 (repetida) | 1 | 2 |
| Pruebas nuevas | 106 | 83 | 189 |

(Con la primera ronda son 3054 mutaciones desde la `v1.6.0`. Aquí sobrevivió el 16 % de las del servidor y el 15 % de las de pantallas, contra el 7 % y el 27 % de la primera.) **Ningún defecto de producción que cambie un dato.** El único hallazgo fue un texto, el verbo de «Importar datos» con un solo registro, arreglado por el usuario ese mismo día (abajo).

**Servidor** (QA, rama `qa/full-round-2-backend`, 16 commits de solo pruebas, 15 clases nuevas; mergeada por `92a61098`). **Medido por `qa-tester` sobre `b5d58d54`** la base: 3925 `<testcase` en 318 XML, cero fallos. **Sobre la punta `e87589b7`: 4031 `<testcase` en 333 XML de Surefire, cero fallos, en el orden por defecto (443 s) y en el alfabético inverso (439 s)**; `CertificateInspectionFromJarTest` se salta (2) porque no hay jar empaquetado. Las 641 se reparten en la propuesta del certificado (100), la conversión (15), el servicio del certificado (64), la lectura y el archivo (30), la revisión en proceso aparte (77), el lector con IA (28), REST, códigos y visibilidad (85), patrón y persistencia (50), las migraciones `V76` a `V78` (66, cada factor sembrado), los contactos de los documentos (44), cerrar un área y pasar equipos (28), la contraseña generada (32), documentos (16) y transversal (6). **500 ya morían con la selección estrecha de pruebas, 16 más con pruebas existentes fuera de ella** (la «pasada de alcance»: toda clase de prueba que nombra la pieza, su endpoint o sus tablas).

**Una diferencia con la primera ronda, que QA declaró**: las 104 que «mueren con prueba nueva» se confirmaron con **la pasada de alcance, no con la suite completa una por una** (unos 11 minutos por suite); las 20 equivalentes o de navegador sí corrieron la suite completa tras una compilación limpia. Código sin llamadores en producción que apareció, **sin borrar**: `ReferenceStandard.rehydrate` de nueve argumentos y el constructor de cinco de `MeasurementUnit`, que solo usan pruebas (fila de [[deuda-tecnica-y-riesgos]]); las tres de la primera ronda ya se habían retirado. **Lo que no se pudo ver**: el `span 2` de `hv-ancho` en un PDF real (M016); `nosniff`, que solo lo pone Spring Security y no sale en el perfil de pruebas sin seguridad; y la prueba del jar. **El árbol del servidor de `0ec83707` es idéntico al de `e87589b7`** (`git diff --stat` entre los dos, limitado a `malphasos/`, sale vacío): la cifra de 4031 vale para él, **aunque nadie corrió la suite del servidor sobre el árbol combinado final**. (**Matiz del 2026-12-20, tras la versión:** en `main` ya no son idénticos: desde `e87589b7` cambió una línea de `malphasos/pom.xml`, el número de versión de `25df1715`, y nada más; comprobado con `git diff e87589b7 main -- malphasos`. La afirmación de arriba sigue valiendo para `0ec83707`.)

**Pantallas** (QA, rama `qa/full-round-2-frontend`, 26 commits de solo `*.spec.ts`, 20 archivos de pruebas, uno nuevo, `shared/foco/foco-que-vuelve.spec.ts`; mergeada por `a358c2c3`). **Medido por `qa-tester` sobre `294a1d8d`** la base: 2590 pruebas en 115 archivos, cero fallos. **Sobre la punta `6422198c`: 2673 pruebas en 116 archivos, cero fallos, dos corridas (38 s y 35 s); `ng build` sin avisos; los 8 `npm run contrato:*` sin diferencia**, y cada commit de la rama compila y pasa los `.spec.ts` que toca. Las 509 se reparten en la conversión (17), la ventana de leer el certificado (149) y su API (27), la ficha del patrón (23), el PDF y el visor (19), los contactos de los documentos (59), pasar equipos (55), cerrar un área (28), las piezas comunes (28), Personas (32), Empresa (18), Importar datos (18), iconos y pie (9), Sedes (13) y varios (14). **389 morían con los `.spec.ts` que nombra el inventario, 6 solo con la suite completa y 16 de las 19 que no compilaban, rehechas**; cada una de las 101 vivas tras la selección estrecha se confirmó con la **suite completa** en la base. Las dos solo-navegador son **B072** (volver a escoger el mismo PDF, que jsdom no puede ejercer) y **E018** (que «Ver en el PDF» salte a la hoja correcta con el dibujo real de pdf.js); **D021** no tiene forma que compile (el `@else` estrecha el tipo). **Cinco de las 83 pruebas nuevas no matan nada**: tres fijan un comportamiento cuya mutación resultó equivalente (H008, H022, N002) y dos sobran porque su mutación ya moría en otro archivo (O009, J024); QA las dejó y lo dice.

**Tres comprobaciones a simple vista que quedan para el usuario antes de la etiqueta**: M016 (el `span 2` de `hv-ancho` en el PDF de la hoja de vida), B072 (escoger dos veces seguidas el mismo PDF) y E018 (el salto de hoja en el visor). Son una fila de [[deuda-tecnica-y-riesgos]]. (La primera ronda dejó anotada otra del mismo tipo, la foto del equipo y volver a escoger el mismo archivo; con lo entregado a esta pasada **no consta que se haya mirado**.)

**Lecciones del arnés, nuevas**:

- **`responderA`, el ayudante de `src/testing/pantalla.ts`, toma con `match()` todas las peticiones pendientes y contesta la primera**: una prueba de «no se manda dos veces» escrita con él **pasa aunque salgan dos**. Las pruebas de doble clic usan `expectOne`. Ver [[arquitectura-frontend-malphasos]].
- **Una «muerte» que es un tiempo agotado por la carga no es una muerte**: cuatro casos de la pasada completa (la prueba de 501 equipos, con tope de 5 s) «morían» con la suite entera y **sobrevivían repetidos solos** (F049, F056, C022, J020); tienen prueba nueva.
- **Un `node_modules/node_modules` que apunta a sí mismo, en la copia principal del frontend, copiado a otro árbol hace que Angular se resuelva dos veces** (NG0203) y la base caiga en 2303 pruebas. Es del entorno, no del repositorio; se borró el enlace de las copias de QA y no del original.
- **El tiempo de QA** fue unas 7 h en el servidor (base 8 min, pasada principal 2 h 40, pasada de alcance 2 h 20, 20 suites completas 1 h 25) y 1 h 56 min en las pantallas.

### El verbo de «Importar datos» con un solo registro nuevo (2026-12-20, mergeado por `0ec83707`, commit `a4c0bb75`)

**Decidido por el usuario el 2026-12-20**: corregirlo antes de la versión, en una rama aparte. **Lo halló QA en la segunda fase**: con exactamente un registro nuevo la pantalla decía «Entran 1 registro nuevo.» (antes de aplicar) y «Entraron 1 registro nuevo.» (aplicada): el sustantivo ya concordaba y el verbo, no. **Ahora dice «Entra 1 registro nuevo.» y «Entró 1 registro nuevo.»**; con 0 o con varios, como antes. La frase entera —verbo y cuenta— se arma en **un solo sitio** (`entranRegistrosNuevos`, en `importar-datos.ts`, derivada de `totales().nuevos`) y la plantilla no decide el número gramatical. **No se tocaron** las cabeceras de columna «Entran» y «Entraron», que son títulos de una columna de cifras y no una frase. Solo pantallas: ni servidor ni contrato. **Medido por `qa-tester` sobre `a4c0bb75`: 2677 pruebas en 116 archivos, cero fallos** (cuatro más que la punta de QA), `ng build` sin avisos, los 8 contratos sin diferencia, y **las 8 mutaciones del arreglo mueren**. **No se miró en un navegador real.**

## La versión 2.0.0: mayor, etiquetada y subida (2026-12-20)

**Decidido por el usuario el 2026-12-20**: la siguiente versión es la **2.0.0**, y no la 1.7.0. El commit de versión es `25df1715` (`chore: version 2.0.0`: `pom.xml`, los dos `package.json` y `CHANGELOG.md`), unido a `main` por el merge `c3b21942` con el visto bueno del usuario; la etiqueta anotada `v2.0.0` («MalphasOS 2.0.0») está sobre ese merge, y `main` y la etiqueta se subieron a GitHub ese día, por petición suya («ya las revisé, se ven bien haz el push y el tag»).

**Por qué es mayor** (las tres razones del cuerpo del commit `25df1715`):

1. **MalphasOS pasa de verificar a calibrar**: la calibración completa, desde la plantilla por familias hasta el informe en PDF (`V70` a `V76`), con los patrones de cada orden.
2. **Por primera vez un dato de la empresa puede salir del servidor**: el PDF de un certificado de patrón va a la API de Claude (`V77`, `V78`), solo si quien instala pone la clave; sin ella, nada sale. Ver la sección de la lectura con IA, arriba.
3. **El formato de carga cambió**: un paquete hecho para la 1.6.0 hay que regenerarlo.

Trae **trece migraciones, siete de las cuales mueven datos** (cifras del cuerpo del commit, no recontadas por esta pasada): el `CHANGELOG.md` pide respaldar la base antes de actualizar.

**Se etiquetó con dos comprobaciones de navegador pendientes**, por decisión del usuario de etiquetar: escoger dos veces seguidas el mismo PDF (B072) y que «Ver en el PDF» salte a la hoja correcta (E018); no había confirmación explícita suya de haberlas mirado. La tercera, el `span 2` de `hv-ancho` (M016), la miró el 2026-12-20 y dijo que se ve bien. Siguían en una fila abierta de [[deuda-tecnica-y-riesgos]].

**Nota del 2026-12-20, más tarde ese día**: el usuario miró a mano, en la aplicación local, B072 y E018 («ya revisé las otras dos»); con M016, **las tres comprobaciones de la segunda ronda completa están hechas** y la fila de [[deuda-tecnica-y-riesgos]] quedó tachada. Lo anterior sigue siendo cierto del momento de la etiqueta. Lo cerrado es la mirada del usuario: **ninguna prueba automática las cubre**, porque jsdom no mide ni dibuja.

**Subida, medida por la sesión principal con `git`** (no por esta pasada): antes de subir el remoto estaba en la 1.6.0 más 99 commits (2026-12-09); se subieron 978 commits, de un solo autor, sin líneas de atribución, sin rutas prohibidas (`raw/`, `config/empresa.yaml`, `.env`) y sin secretos —el único texto con forma de clave es una clave inventada de una prueba—.

~~**Nada se ha desplegado: el servidor en línea sigue en la 1.6.0.**~~ **Corregido el 2026-12-20, más tarde ese día: se desplegó y se cargó; ver la sección siguiente.** (Decía «nada se ha desplegado» hasta entonces, y era cierto al etiquetar.) Desplegar, cargar datos reales y poner la clave de la API en el servidor real son tareas del usuario y nunca de una sesión; lo que habría que hacer al actualizar desde la 1.6.0 está en `CHANGELOG.md` («Actualizar desde la 1.6.0») y en `DESPLIEGUE.md`.

## El servidor en línea: instalar la 2.0.0 desde cero, no actualizar (2026-12-20)

**Decidido por el usuario el 2026-12-20.** **Por qué**: el servidor en línea solo tenía datos de prueba, porque nadie había usado MalphasOS para trabajo de la empresa; **solo importan los datos nuevos**, y una instalación desde cero evita arrastrar trece migraciones, siete de ellas con datos movidos, sobre filas que nadie necesita. **Qué hizo**, según él (ninguna sesión vio el servidor): bajó todo con borrado de volúmenes, trajo el código, levantó con construcción, creó el SuperUsuario con `docker/keycloak/crear-superusuario.sh`, validó el paquete de carga (sin errores) y lo aplicó una vez. **Cuentas que pegó desde el servidor**: `cliente` 108, `equipo_cliente` 3032, `orden_trabajo` 2809, `reporte_servicio` 7526.

**Consecuencias.** Los pasos «Actualizar desde la 1.6.0» de `CHANGELOG.md` **no se usaron y siguen sin probarse en un servidor**; tampoco hizo falta añadir a mano en Keycloak los permisos `equipment-certificate.*`, porque una instalación nueva importa el realm de hoy. **Sigue pendiente, del usuario**: la clave de la API (`.env.prod.example` no la lista), subir a mano los PDF de los certificados de los patrones, «Dar acceso» a las personas cargadas y el endurecimiento del despliegue.

**Comportamiento de `dataload` que conviene saber**, medido por la sesión principal ese día (no por QA): el paquete real, con el servidor de `main` de ese día (merge `612ad1ac`, `V78`) sobre una base vacía desechable, validó 200 sin errores y con 1 aviso, se aplicó entero en 74 s y dejó 108 clientes, 3032 equipos de cliente, 2809 órdenes, 7526 reportes y 157 personas, con 3032 de 3032 hojas de vida y 7526 de 7526 reportes compuestos a HTML (no a PDF). **Validar el mismo paquete sobre una base que ya lo tiene da `valida=false` con 998 errores**: 890 de «El equipo … no tiene serie y su cliente ya está en MalphasOS» (el paquete trae 890 equipos sin serie de 3032) y 108 de «parece que este historial ya se cargó» (81 + 27, uno por cliente); la validación cuenta órdenes y reportes siempre como nuevos (7526 y 0) aunque ya estén. **No es un defecto**: es la regla que impide cargar dos veces; pero al usuario le salió así al validar sobre una base con datos y parecía un paquete malo. Quedó como fila abierta de [[deuda-tecnica-y-riesgos]] (el mensaje no dice de entrada que esa base ya tiene la carga). El formato de `contracts/carga/` no cambia desde el 2026-12-14, de modo que el paquete real no se regeneró.

## «Powered by MalphasOS» en los PDF y las propiedades que escribe el servidor (2026-12-20, mergeado por `c98d5134` el 2026-12-21)

**Unido a `main` el 2026-12-21 con el visto bueno del usuario.** Son 14 commits, de `cd5cc8ce` a `d1311869`, de cinco ramas apiladas (`feat/powered-by-mark`, `feat/pdf-metadata`, `qa/powered-by-mark`, `fix/powered-by-review` y `qa/powered-by-review`, todas borradas); el merge es `c98d5134`. **Sin migración, sin cambio del API y sin cambio en el frontend**: 45 archivos de `malphasos/` (2857 inserciones, 48 borrados, contados con `git diff --stat` sobre el merge). **El número de versión no se subió**: `pom.xml` sigue diciendo 2.0.0, de modo que los PDF dicen «2.0.0» hasta que el usuario decida el número, el `CHANGELOG.md` y la etiqueta.

**Qué es.** Cada PDF que genera MalphasOS —informe técnico, informe de calibración, hoja de vida, resumen de la orden y cronograma— lleva abajo a la derecha de **cada página** «Powered by MalphasOS <versión>» (el logotipo y el número que corre), y en sus propiedades **Autor** = la empresa que presta el servicio, **Creador** = `MalphasOS <versión>` y **Productor** = `MalphasOS (Chromium)`. La versión sale de `pom.xml` por `app.version` y **el servidor no arranca si no tiene forma `N.N.N`** (`PoweredByMark`; más vale no arrancar que imprimir `@project.version@` en el documento de un cliente). Las propiedades las escribe el servidor con PDFBox leyendo los `<meta name="author">` y `<meta name="generator">` de la propia página (`PdfMetadata`).

### Decididas por el usuario (2026-12-20)

| # | Decisión | Por qué |
|---|---|---|
| U1 | El texto es **«Powered by»** más **el logotipo de MalphasOS**, en inglés | Lo quiere como firma del producto; rechazó «Generado con MalphasOS» y el nombre escrito sin logo |
| U2 | **Solo la marca de MalphasOS**, sin nombre propio | «Solamente la marca de Malphas» |
| U3 | En **los cinco documentos** | — |
| U4 | **Abajo a la derecha, junto al número de página** | Aprobó la maqueta («apruebo la marca abajo a la derecha») |
| U5 | **La versión va a la vista y completa** («2.1.0», no «2.1») | La pidió ver y la eligió («yo quiero el 2.1.0 completo») sabiendo los dos costos: los informes guardados se vuelven a generar en **cada** versión nueva, y un informe viejo muestra la versión de hoy, no la del día en que se cerró |
| U6 | El PDF lleva **metadatos**, y **«Autor» es la empresa que presta el servicio** | — |
| U7 | **Los informes ya cerrados se vuelven a generar** con la marca | «Que se vuelvan a generar y se generen con este nuevo cambio» |

### Decididas por el arquitecto (2026-12-20), cada una probada contra el Gotenberg de desarrollo

- **A1. La regeneración es la de la huella que ya existe, a pedido**, no una tarea que recorra todos los informes. `StoredReportPdfAdapter` guarda cada PDF con la huella SHA-256 de su HTML; la marca cambia el HTML de todos, así que cada informe cerrado se vuelve a convertir **la próxima vez que alguien lo pida** y nadie recibe un PDF sin marca. Descartado: recorrerlos todos, que ocuparía horas los dos núcleos del servidor (7557 filas en `reporte_servicio` de desarrollo, contadas el 2026-12-20, por el arquitecto) para archivos que quizá nadie abra.
- **A2. La marca es un SVG que el servidor compone con texto de verdad y con Archivo dentro.** La versión cambia en cada entrega, así que una imagen fija no sirve. Probado y descartado: un elemento `position: fixed` no baja al margen de la página (Chromium lo recorta); y una cadena tras la imagen en la misma caja del margen queda unos 3 px más abajo que el logotipo, porque la «p» del logotipo desciende.
- **A3. En los dos informes el pie pasa a tres cajas de ancho fijo**: izquierda 410 px (lo de hoy), centro 520 px con la marca alineada a la derecha, derecha 100 px con «Página X de Y». Con la marca y el número en cajas distintas cada una se centra en vertical por su cuenta; sin anchos fijos, Chromium le quita sitio a la izquierda y la dirección de la empresa se parte en dos líneas.
- **A4. Tamaños del manual de marca**: logotipo a 25 mm de ancho (su mínimo impreso), Archivo 700 con interletrado −0,01em, «Malphas» en `#201e1d` y «OS» en `#ec3013`, sin la bajada «Gestión de mantenimiento»; «Powered by» y la versión en 11 px, `#605d5d`, como el resto del pie.
- **A5. El alto de los pies no cambia** (30 px en los informes, 0,5 in en la hoja de vida, 28 px en los apaisados): la paginación de los informes y `ClosingAtBottom` dependen de esos altos.
- **A6. Los metadatos van escritos en la propia página, como `<meta>`**, para que la huella del PDF guardado ya los cubra y las firmas de `GotenbergPdfConverter` no cambien; Chromium no lee `<meta name="author">` por sí solo (probado). **(El mecanismo «el convertidor los pasa a Gotenberg en la misma conversión», y la regla R12 que escribía el JSON, se sustituyeron por C1 ese mismo día, tras la primera construcción.)**
- **A7. «Creador» = `MalphasOS <versión>`; «Productor» = `MalphasOS (Chromium)`; «Título» queda como hoy.** **Era falsa tal como se escribió**: A7 afirmaba que con eso la cadena del navegador (`Mozilla/5.0 (X11; Linux x86_64) … HeadlessChrome/…`) y el sistema del servidor dejaban de publicarse, sin haber mirado los bytes del archivo. Gotenberg escribe las propiedades con ExifTool como **actualización incremental** y el diccionario viejo de Chromium se queda dentro del archivo. Lo halló la revisión de seguridad y lo probó QA el 2026-12-20; **C1 lo corrige** y desde entonces la afirmación sí se cumple, comprobada sobre los bytes.
- **A8. La versión sale de `pom.xml`**, por `app.version: '@project.version@'` en `application.yaml`, y **el servidor no arranca si no tiene forma `N.N.N`** (de 1 a 3 cifras cada número). Un solo sitio donde vive el número. El `application.yaml` de pruebas lleva el literal `9.8.7`, porque sustituye entero al de producción y no se filtra.
- **A9. Sin interruptor**: la marca sale siempre. Nadie pidió poder quitarla; uno reservado sería un camino sin probar.
- **A10. No se toca `StoredReportPdfAdapter.VERSION`**: la marca y los metadatos están en el HTML y la huella cambia sola. **Matiz de la segunda revisión de seguridad**: desde C1 el PDF sellado también depende de código Java fuera del HTML (`PdfMetadata.PRODUCTOR` y su limpieza); cambiarlos más adelante **no invalida los PDF guardados** si no se toca `VERSION` a mano. Fila de [[deuda-tecnica-y-riesgos]].

### Segunda vuelta (arquitecto, 2026-12-20): C1 a C10

La primera construcción volvió con tres hallazgos antes de unir (los dos de arriba y una alineación que se dio por buena mirando una imagen, sin medir las líneas de base). Lo decidió el arquitecto; **ninguna decisión del usuario cambió**.

- **C1. Las propiedades las escribe el servidor con PDFBox, que reescribe el archivo entero; se deja de usar el campo `metadata` de Gotenberg.** Sustituye el mecanismo de A6 y la regla R12; A7 queda igual en sus valores. PDFBox 3.0.3 ya era dependencia (`ClosingAtBottom` abre con él cada PDF). **Medido por el arquitecto** sobre los cinco documentos de QA: 2 a 5 ms por documento con la JVM caliente, frente a los ~135 ms que añadía ExifTool; un solo `startxref`; ninguna aparición de `HeadlessChrome`, `Skia`, `Mozilla/5.0`, `X11`, `Linux` ni `ExifTool`, tampoco dentro de los flujos abiertos con `qpdf --qdf`; el texto y la imagen de las 18 páginas, idénticos; Título y fechas conservados; `qpdf --check` sin avisos.
- **C2. Se guarda sin comprimir la estructura** (`CompressParameters.NO_COMPRESSION`). El guardado por defecto de PDFBox sube el archivo a PDF 1.6 con flujos de objetos y `qpdf --check` avisa de una entrada que falta; sin comprimir sigue siendo PDF 1.4, sin avisos, y pesa un 4 % más.
- **C3. Si PDFBox no puede abrir o guardar el PDF, la conversión falla** con `PdfConverterUnavailableException`; no se entrega el PDF sin sellar. Entregarlo en silencio volvería a publicar la cadena del navegador sin que nadie lo note.
- **C4. La marca pasa a 20 px de alto con la línea de base en `y = 14`** (era 16 y 12,5; el ancho no cambia). A 16 px los ascendentes de la «l» y la «h» del logotipo se recortaban un cuarto de píxel, visto a 1200 ppp.
- **C5. En los dos informes la caja `@bottom-center` lleva `font-size: 0`**: la marca es una imagen en línea y se asentaba en la línea de base de un renglón de 16 px, 2 px más arriba. Medido: marca, «Página» y dirección en 1046,00 (antes 1044,50 frente a 1046,00).
- **C6. En el pie de la hoja de vida la imagen mide 20 px con `margin: -2px 0`**: sin el margen negativo la fila crece y la línea de arriba del pie sube de 1011 a 1007 px, al borde del contenido. Con él la línea no se mueve y las tres líneas de base dan 1032,00.
- **C7. Se quita `vertical-align: middle` de las cajas que este trabajo añade** (`@bottom-center` de los informes y `@bottom-right` del resumen y del cronograma): Chromium ya las centra y con o sin la línea la imagen es idéntica; una línea que ninguna prueba puede vigilar no se deja. Las de `@bottom-left` y `@bottom-right` de los informes ya estaban en `main` y no se tocan.
- **C8. En el resumen y el cronograma no se pone `font-size: 0`**: no hay número de página con el que alinear, y bajaría la marca 2 px hacia el borde del papel.
- **C9. R10 quita también los caracteres de formato** (`\p{Cf}`: U+202E, U+200B…) del autor y del creador: un cambio de dirección de escritura en el nombre de la empresa saldría en la ventana de propiedades. Lo señaló seguridad como de riesgo bajo.
- **C10. El lector de `<meta>` sigue sin saltarse `<style>` ni comentarios**: solo lee plantillas propias y Thymeleaf escapa lo que interpola. Queda como fila de deuda, no como arreglo.

### Dos trampas para quien toque estos pies

- **Chromium no carga una fuente que solo se usa en las cajas del margen de `@page`.** Las plantillas no lo sufren porque el cuerpo ya usa Archivo; el pie y la marca de la hoja de vida salen **solo porque el cuerpo ya cargó `PdfFonts.LATINA`** (el mismo `data:` URI que lleva el SVG). Con un cuerpo que no la usa, el pie sale en la letra de reserva y **sin la marca** (3 de 3 intentos del arquitecto). Lo vigila la prueba de R6 con Chromium de verdad sobre la hoja de vida: no se quita.
- **Un PDF sin el `<meta name="generator">` se devuelve sin sellar** y con el «Creador» de Chromium. Ninguna de las cinco plantillas de hoy está en ese caso; es el contrato de `PdfMetadata.fromHtml` (sin `generator` no hay metadatos), y una plantilla nueva que lo olvide publicaría la cadena del navegador.

### Lo que se aceptó o no se resolvió

Filas nuevas de [[deuda-tecnica-y-riesgos]]: **cada versión invalida todos los PDF guardados** y un informe viejo muestra la versión de hoy (U5, elegido por el usuario sabiéndolo); la caja izquierda del pie de los informes mide 410 px y **una dirección de más de unos 76 caracteres se parte en dos líneas** (A3); la fuente Archivo va dos veces en cada HTML, una dentro del SVG de la marca (unos 47 KB más); **la marca queda a unos 2 mm del borde del papel y el usuario tiene que imprimir una hoja para ver si su impresora la recorta** (tras C4 y C5 la línea de base queda a 10 px del borde, como «Página X de Y»; si se recorta, sube el alto del pie y eso sí mueve la paginación y vuelve al arquitecto); con una versión de tres cifras por número (`999.999.999`, 229 px) la marca entra 19 px en la caja izquierda; C10; que el PDF sellado dependa de `PdfMetadata` sin que cambie la huella; y el PDF sin `generator`.

### Cifras de `qa-tester` (antes del merge del 2026-12-21; esta pasada de wiki no las recontó)

- **Primera ronda, sobre `1c41996c`**: servidor **4143 elementos `<testcase` en 337 XML de Surefire**, cero fallos, en el orden por defecto y en el alfabético inverso; pantallas **2677 pruebas en 116 archivos**, cero fallos, con `ng build` sin avisos.
- **Segunda ronda, sobre la punta `d1311869`** (la que se unió): servidor **4157 `<testcase` en 338 XML, cero fallos, en el orden por defecto y en el alfabético inverso**. Las pantallas no se volvieron a correr: nada fuera de `malphasos/` cambió. `git diff --stat d1311869 c98d5134 -- malphasos malphasos-frontend` sale vacío (comprobado por esta pasada), de modo que **es la suite sobre el árbol que quedó en `main`**. Cada commit de la rama construye.
- **Mutaciones**: primera ronda, las 12 del diseño, **todas mueren** (la 12 se sustituyó después, con C1). Segunda ronda: 10a, 10b, 11, 12, 13, 13b, 14a, 14b, 15, 15b, 16, la 8 repetida y una añadida por QA (sellar dentro del turno de Gotenberg): **todas mueren**.
- **Sin mutar, para la ronda completa antes de la versión**: el corte a 200 caracteres, los textos exactos de `texto()` y `creador()`, el `gap` y el `alt` del pie de la hoja de vida, el `text-align` de cada caja y el valor de «Productor».
- **Paginación intacta**: los conteos de páginas y las pasadas de `ClosingAtBottom` son idénticos a los de `main` (62 métodos de prueba), sin cambiar un número esperado (R7, R15).
- **Tiempo**: conversión completa 176 ms con propiedades frente a 174 ms sin ellas; `escribirEn` 2,6 a 6,7 ms con la JVM caliente. En la primera ronda, con ExifTool, eran ~314 frente a ~177 ms; la cifra de «~150 a ~285 ms» del diseño dejó de valer. Reescribir es idéntico al píxel a 150 ppp y con el mismo texto.
- **Quedan para el usuario**: imprimir una hoja y mirar si la marca se recorta, y, **al desplegar esta versión y cada una de las siguientes, esperar que todos los informes guardados se vuelvan a convertir la primera vez que alguien los pida**.

---
name: seguridad-keycloak-backend
description: Resource server OAuth2/JWT + admin client de Keycloak, dos piezas separadas con responsabilidades distintas
tags: [arquitectura, backend, seguridad, keycloak, "reusable:alta", "describe:ambos"]
source: Backend/sigma-bb/src/main/java/.../bootstrap/config/keycloak/, bootstrap/config/security/
updated: 2026-12-18
---

# Seguridad — Keycloak en el backend

Dos piezas separadas, no confundir:

## 1. Resource server (autenticar/autorizar requests entrantes)

`SecurityConfig` + `KeycloakRoleConverter` (`bootstrap/config/security/`) — resource server OAuth2/JWT estándar de Spring Security.

- `SecurityFilterChain` permite `/swagger-ui/**` y `/v3/api-docs/**` sin auth; exige autenticación en todo lo demás; CSRF deshabilitado (API stateless).
- `KeycloakRoleConverter` extrae roles desde `resource_access.<CLIENT_ID>.roles` del JWT (client-id hardcodeado `"sigma-api"` en este repo) y los mapea a `GrantedAuthority` de Spring. Los controllers usan `@PreAuthorize` a nivel de método (autorización por operación, no por clase — ver [[dominio-cliente]] para ejemplos), y **en el original todos exigen la misma autoridad, `admin.full`**. Eso es lo que MalphasOS heredó y corrigió el 2026-09-08: ver [[modelo-de-permisos]].
- Toda la config es `@ConditionalOnProperty(app.security.enabled, matchIfMissing=true)` — permite desactivar seguridad completa vía `application.yaml`, útil para tests/dev.
- `issuer-uri` apunta al realm dedicado: `http://keycloak.test:8080/realms/sigma-bb-realm`.

## 2. Admin client (gestión administrativa de usuarios/roles)

`KeycloakAdminConfig` + `KeycloakProperties` (`bootstrap/config/keycloak/`) — cliente admin de Keycloak (`org.keycloak.admin.client.Keycloak`) vía grant `client_credentials`, configurado con `@ConfigurationProperties(prefix="keycloak.admin")`. Se usa para gestión administrativa contra la Admin API de Keycloak (crear usuarios, asignar grupos) — no para autenticar requests entrantes. Ver [[dominio-persona-identidad]] para cómo se usa concretamente al crear un `Person`.

## Estado en MalphasOS (migrado el 2026-08-27)

Portado con tres correcciones:

- **El client id ya no está hardcodeado**: se inyecta desde `app.security.client-id`.
- **Sin casts sin verificar**. El original hacía `(Map<String, Object>) resourceAccess.get(CLIENT_ID)` y `(List<String>) client.get("roles")` sin comprobar tipos. El token es entrada externa: uno con estructura inesperada lanzaba `ClassCastException` dentro del filtro de seguridad. Reescrito con pattern matching de Java 21, cualquier desviación devuelve lista vacía de autoridades.
- **`/actuator/health` añadido a las rutas públicas**, para que el healthcheck del contenedor funcione sin token. Ver [[dockerfile-y-contenedores]].

### Una clase nueva que el original no tiene: `SecurityDisabledConfig`

El original condiciona toda la configuración a `app.security.enabled` con `matchIfMissing = true`. El problema, descubierto al migrarlo: cuando esa propiedad está en `false`, `SecurityConfig` no se carga, pero **Spring Security aplica su cadena por defecto** — basic auth con una contraseña generada en cada arranque. Es decir, "seguridad desactivada" no deja la API abierta ni protegida de forma útil: la vuelve inaccesible, incluida Swagger UI, que devuelve 401.

MalphasOS añade una cadena `permitAll` explícita condicionada a `enabled=false`, que además registra una advertencia visible en el arranque. Así los dos estados son inequívocos y el de desarrollo es utilizable.

~~⚠️ **Estado actual**: la seguridad está desactivada en `application.yaml` porque el realm `malphasos-realm` todavía no existe.~~ **Corregido el 2026-09-08 al verificarlo contra el código**: eso fue cierto hasta que el realm se importó (2026-08-28). Hoy `application.yaml` trae `enabled: ${APP_SECURITY_ENABLED:true}` y la API exige token; solo el `application.yaml` de pruebas la apaga, para que cada prueba se centre en su capa. La protección se verifica en `SecurityIntegrationTest`, con el decodificador de JWT sustituido por un doble.

## El modelo de permisos (desde el 2026-09-08)

Hasta esa fecha **las 83 operaciones exigían `admin.full`** y el modelo de roles del realm era decorativo. Hoy cada operación declara únicamente la autoridad de su recurso —`hasAuthority('client.read')`— y una clase nueva, `ApiAuthority`, reúne el vocabulario de 19 autoridades y la regla de expansión del administrador. La regla se aplica en dos capas, el converter y un bean `RoleHierarchy`, ambas derivadas de la misma constante.

`KeycloakRoleConverter` gana con eso una responsabilidad más: además de extraer los roles del claim, los expande. Es el único punto por el que un token se convierte en autoridades, así que es donde la regla se aplica una vez en lugar de repetirse en cada anotación.

El detalle completo —qué autoridad protege qué, qué recibe cada grupo, qué queda abierto— está en [[modelo-de-permisos]].

## Lo que un JWT válido no sabe: la cuenta pudo morir después de firmarse

Este resource server valida el token **solo con la firma**, sin preguntarle a Keycloak si la cuenta sigue viva. Es lo normal en OAuth2 y es lo que hace que escale; el precio es una ventana que conviene tener escrita antes de que alguien la descubra en producción.

Medido contra un **Keycloak 26.6.1 real** el 2026-09-09, al implementar la baja de personas:

- Deshabilitar el usuario impide autenticarse de nuevo y renovar el token: el intento responde `invalid_grant`.
- **Un token de acceso emitido antes de la baja sigue abriendo el API hasta que caduca.** En el realm de desarrollo, `accessTokenLifespan` son **300 segundos** (`docker/keycloak/import/malphasos-realm-realm.json`).

Es decir: retirar el acceso a alguien surte efecto **para las autenticaciones nuevas, no para las ya emitidas**. Cerrar la ventana del todo exigiría introspección del token en cada petición, un coste por petición que hoy no se paga. Ver [[sincronizacion-con-proveedor-de-identidad]].


## CORS: la pieza que faltaba porque no había navegador (2026-09-26)

`CorsConfig` **no existió hasta el 2026-09-26**, y la razón está en el orden en que se construyó el proyecto: el backend se hizo entero antes de que hubiera frontend, de modo que **nadie hizo nunca una petición desde un navegador en otro puerto**. Las pruebas usan `MockMvc` y `curl` no manda `Origin`. La ausencia era invisible por construcción.

El primer intento real desde Angular falló así:

```
Cross-Origin Request Blocked ... (Reason: CORS header 'Access-Control-Allow-Origin' missing). Status code: 401.
```

**Ese 401 no era del token**, y ahí estaba la trampa: era del **preflight**. Un `OPTIONS` no lleva cabecera `Authorization`, así que caía en `anyRequest().authenticated()` y se rechazaba antes de que nadie mirase ningún token. El navegador no informa del 401: informa de que falta la cabecera.

Tres decisiones, y las tres tienen porqué:

1. **La configuración vive fuera de las dos cadenas de seguridad.** CORS es un asunto del navegador, no de si el API exige token: hace falta igual con `app.security.enabled` en `true` que en `false`. Meterlo dentro de `SecurityConfig` habría dejado el frontend roto justo en el modo que se usa para desarrollar sin Keycloak, que es el más probable. Las dos cadenas se limitan a habilitarlo; la política se declara una vez.
2. **Los orígenes se declaran por configuración y nunca con comodín.** `app.security.cors.allowed-origins`, sin valor por omisión **en el `@Value`**: si la propiedad falta, la aplicación no arranca. Un comodín habría arrancado y no habría dicho nada. El contenedor los recibe por `APP_CORS_ALLOWED_ORIGINS` desde el `compose`, como el resto de su configuración: **dónde se sirve el frontend es una decisión del despliegue, no del código**.
3. **No se habilita `allowCredentials`.** El API se consume con un token en la cabecera, no con cookies de sesión. Es la misma razón por la que CSRF está deshabilitado, y activarlo obligaría a una política más laxa sin ganar nada.

### Lo que la verificación por mutación destapó, y no era lo esperado

`CorsConfigTest` enciende la seguridad a propósito, porque el defecto **solo existe con la seguridad encendida**. Al romper la producción para ver la prueba fallar, las tres mutaciones dijeron cosas distintas:

| Mutación | Resultado | Qué significa |
|---|---|---|
| Quitar `.cors(...)` de `SecurityConfig` | **Las tres siguen en verde** | `HttpSecurityConfiguration.applyCorsIfAvailable` lo aplica solo en cuanto existe el bean. Esa línea es **redundante hoy** |
| Quitar el `@Configuration` de `CorsConfig`, dejando `.cors(...)` | Las tres caen; el preflight responde **200 sin cabeceras** | El caso más engañoso: **borra el 401 que era la única pista** |
| Quitar las dos cosas | **401** | Exactamente el número que apareció en el navegador |

**La línea redundante se queda, y el porqué importa**: la aplicación automática mira el tipo **concreto** del bean —`UrlBasedCorsConfigurationSource`—. Si `CorsConfig` pasara a devolver un `CorsConfigurationSource` cualquiera, una lambda por ejemplo, dejaría de aplicarse y el preflight volvería al 401 sin que nada en `SecurityConfig` hubiera cambiado. Declararlo explícitamente hace que la cadena no dependa del tipo de retorno de otra clase.

Y **una prueba que pasa con la línea quitada no es una prueba mala**: fija el *resultado* —que el navegador reciba sus cabeceras— y no el mecanismo. Es el que importa. Lo que sí habría sido malo es no haber hecho la mutación y creer que fijaba el mecanismo.

Verificado además contra el servidor en marcha, que es donde ocurrió el fallo: preflight del origen permitido **200** con `Access-Control-Allow-Origin`, `Allow-Methods`, `Allow-Headers` y `Max-Age: 1800`; preflight de un origen ajeno **403 sin cabeceras**; y un `GET` sin token sigue dando **401, pero ya con la cabecera de origen**, de modo que el navegador puede leer el estado real en lugar de informar de un fallo de CORS.

### El fichero de pruebas no hereda del de producción

Añadir la propiedad a `src/main/resources/application.yaml` no basta: `src/test/resources/application.yaml` **tiene el mismo nombre y lo sustituye entero**, no se mezclan. Sin la clave allí también, el `@Value` no resuelve y **el contexto no arranca en ninguna prueba**, tenga o no que ver con seguridad. Ver [[stack-spring-boot-4-particularidades]].

## Reutilizable en MalphasOS

`reusable:alta` — el patrón completo (resource server + admin client + role converter desde `resource_access`) es portable prácticamente sin cambios, solo actualizando `CLIENT_ID`, nombre de realm y prefijos de propiedades. Es una de las piezas más maduras y consistentes de todo el backend original. Ya está migrado.

## Las sesiones y los tokens (2026-12-18)

El resource server valida el JWT y no consulta a Keycloak en cada petición: **un token de acceso ya emitido sigue abriendo el API hasta que caduca** (300 s en el realm de desarrollo), aunque la cuenta se retire o se restablezca. **Desde el 2026-12-18 restablecer una contraseña cierra además las sesiones abiertas de la cuenta** (`PersonIdentityPort.closeSessions`, decisión del usuario): el token de refresco deja de servir —QA lo comprobó contra un Keycloak 26.6.1 real: refrescar responde 400 `invalid_grant`— y el de acceso en curso vive hasta caducar. Ver [[modelo-de-permisos]] y [[sincronizacion-con-proveedor-de-identidad]].

## Notas relacionadas

[[modelo-de-permisos]] · [[sincronizacion-con-proveedor-de-identidad]] · [[dominio-persona-identidad]] · [[integracion-keycloak-frontend]] · [[arquitectura-frontend-malphasos]] · [[keycloak-configuracion]] · [[stack-tecnologico]]

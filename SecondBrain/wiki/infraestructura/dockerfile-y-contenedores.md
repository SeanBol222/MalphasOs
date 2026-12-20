---
name: dockerfile-y-contenedores
description: Cómo se contenedorizan el backend y, desde el 2026-10-04, el frontend — build en dos etapas, usuario sin privilegios, healthcheck real vía Actuator y nginx sin proxy — y, desde el 2026-10-17, Gotenberg, que convierte el informe en PDF
tags: [infraestructura, docker, "reusable:media", "describe:ambos"]
source: Backend/sigma-bb/Dockerfile (original), malphasos/Dockerfile y malphasos-frontend/Dockerfile (MalphasOS)
updated: 2026-12-20
---

# Dockerfile y contenedores

## El Dockerfile del proyecto original

`Backend/sigma-bb/Dockerfile` es un build multietapa correcto en lo esencial (compila con Maven en una etapa, copia el jar a otra), pero arrastra cuatro problemas que no conviene heredar:

1. **Ejecuta como root.** No declara ningún `USER`, así que el proceso Java corre con todos los privilegios dentro del contenedor.
2. **Usa el JDK completo en runtime.** La etapa final parte de `eclipse-temurin:21`, no de una imagen JRE. Ejecutar no requiere compilador: es peso e instrumental de más, incluida la superficie de ataque que aporta.
3. **No hay `.dockerignore`.** Todo el directorio entra al contexto de build: `target/`, `.git/` y cualquier `.env` que exista. Es un riesgo real de acabar con secretos dentro de una imagen.
4. **Usa `CMD` en vez de `ENTRYPOINT`.** Con `CMD`, cualquier argumento pasado a `docker run` reemplaza el comando entero en lugar de llegar a la aplicación.

Tampoco tiene healthcheck, aunque eso es más una carencia del compose que del Dockerfile.

## Lo que hace MalphasOS

Mismo esqueleto de dos etapas, con las cuatro correcciones aplicadas: JRE sobre Alpine en runtime, usuario `malphasos` sin privilegios, `.dockerignore` explícito y `ENTRYPOINT`. Las dependencias se resuelven en una capa separada del código fuente (`COPY pom.xml` + `dependency:go-offline` antes de `COPY src`), de modo que Docker no vuelve a descargar el árbol de Maven cada vez que cambia una línea de código.

La imagen final ronda los **440 MB**. Es bastante menos que arrastrando el JDK, pero no es minúscula: el grueso son el JRE y las dependencias de Spring. Reducirla más pasaría por `jlink` con un runtime recortado o por *layered jars* de Spring Boot; ninguna de las dos se aplicó todavía.

## Healthcheck: por qué hace falta Actuator

Un healthcheck que solo comprueba que el puerto acepta conexiones no distingue una aplicación sana de una que arrancó pero perdió la base de datos. Por eso MalphasOS incorpora Spring Boot Actuator y el contenedor consulta `/actuator/health`.

Se expone **únicamente** `health`: el resto de endpoints de Actuator revelan beans, configuración y variables de entorno. Con `show-details: when-authorized`, un cliente anónimo ve solo `{"status":"UP"}` y el desglose por componente exige autenticación. La ruta se añade a las públicas de [[seguridad-keycloak-backend]] para que el healthcheck siga funcionando cuando la seguridad esté activa.

⚠️ **Trampa**: el health indicator de RabbitMQ que trae Actuator intenta conectarse al broker, y por defecto apunta a `localhost:5672`. Dentro del contenedor eso no existe, así que el healthcheck reporta DOWN con la aplicación perfectamente sana. Hay que configurar `spring.rabbitmq.host` con el nombre del servicio de Docker. Lo mismo aplica a cualquier otro health indicator que Actuator active automáticamente al detectar una dependencia en el classpath.

## El frontend, en su propio contenedor (2026-10-04)

`malphasos-frontend/Dockerfile`, servicio `frontend` del compose. **Las mismas dos decisiones que el
backend**: dos etapas —Node compila, y la imagen final solo lleva nginx con los ficheros estáticos, sin
Node: **76 MB**— y **sin privilegios de root** (`nginx-unprivileged`, escuchando en el 8080 del
contenedor).

**Se publica en el 5173, a propósito**: es el origen que el realm de Keycloak tiene como URI de
redirección y el que el backend admite en CORS, de modo que **no hubo que tocar ni el realm ni el
backend**. La contrapartida es que no puede correr a la vez que `ng serve`, que usa el mismo puerto.

**nginx no hace de proxy.** El navegador llama al API y a Keycloak en las mismas URL que en desarrollo,
y el contenedor no necesita conocer a ninguno de los dos. Tampoco necesita `../contracts`, porque el
cliente del API generado desde OpenAPI está versionado dentro del frontend.

Tres detalles **comprobados contra el contenedor en marcha**, no solo escritos en `nginx.conf`:

- una ruta profunda como `/equipos/:id/hoja-de-vida` responde con la aplicación y no con un 404 al
  recargar —el `try_files` de toda SPA—;
- los trozos con hash se cachean un año, porque cambian de nombre si cambian de contenido;
- e `index.html` va **sin caché**, porque es el que apunta a los trozos nuevos: cachearlo dejaría un
  despliegue viejo sirviéndose.

**Y la lección que dejó el mismo día, al otro lado del compose**: el contenedor del backend estaba en
`V13` horas después de mergear `V14`, porque nadie lo había reconstruido. Con todo en contenedores, **lo
que hay en `main` y lo que corre son dos cosas**, y se igualan con `docker compose up -d --build`, no
con un merge.

## Gotenberg, el que convierte el informe en PDF (2026-10-17)

RF-17 pide el informe en PDF, y se decidió generarlo **en el servidor** con la versión 1.0.0. El backend
compone el informe en una plantilla HTML —`templates/informe.html`, con Thymeleaf— y se lo manda a
**Gotenberg**, que es Chromium sin pantalla detrás de un API. Va en el compose como `gotenberg`:

- **Versión fijada**, `gotenberg/gotenberg:8.38.1`: el PDF depende del Chromium que trae, y una imagen que cambia sola
  cambiaría los informes. (Decía «la misma que usa su prueba con Testcontainers», **cierto hasta el 2026-12-14**: desde ese
  día (decía «2026-12-11 … esa noche»: el merge fue el 2026-12-14) las pruebas de los PDF **no fijan la imagen**, la leen de `docker-compose.prod.yaml` junto con la orden —ver más
  abajo—, de modo que el compose es el único sitio donde está.)
- **Sin puertos publicados**: solo lo llama el backend, por la red interna, en `GOTENBERG_URL`.
  Convertir HTML arbitrario con un navegador no es algo que deba poder hacer nadie de fuera.
- **Healthcheck con `curl`**, que la imagen trae, y el backend espera a que esté sano para arrancar.
- **Unos 700 MB de imagen.** Es el precio de que el diseño viva en un solo sitio.
- **La fuente va dentro del HTML**, como `data:`: el contenedor no sale a internet a buscarla.

El cliente HTTP lo construye el propio adaptador, con plazos —5 s para conectar, 60 s para leer—: Spring
Boot 4 sacó el `RestClient.Builder` autoconfigurado a un módulo que este proyecto no usa, y sin plazos un
Gotenberg colgado deja colgada la petición. Si no responde, el API contesta **503** con
`ERR_SERVICE_REPORT_010`, que la pantalla traduce.

### La orden del servicio y lo que Chromium puede cargar (2026-12-11, mergeada el 2026-12-14)

(Decía «2026-12-11, por la noche»: los commits son del 11, pero el merge `6b9595b0` y la recreación del servicio de desarrollo fueron el **2026-12-14**.)

El `command:` del servicio, en **los dos** compose, dejó de ser `["gotenberg", "--chromium-auto-start=true",
"--chromium-restart-after=1000"]` y es una lista (decía la forma corta hasta `6b9595b0`):

```yaml
command:
  - gotenberg
  - --chromium-auto-start=true
  - --chromium-restart-after=1000
  - "--chromium-allow-list=^file:///tmp/"
  - "--chromium-allow-list=^data:"
```

- **Qué hace.** Chromium solo carga la página que se le manda y su pie, que Gotenberg deja en `/tmp`; una página no puede
  pedir nada a la red interna ni pintar un marco hacia el backend, Keycloak o el propio Gotenberg. Es defensa en
  profundidad —hoy ningún texto del usuario entra sin escapar—, de la revisión de seguridad del 2026-12-11.
- **`^data:` no abre nada**: Gotenberg 8.38.1 no filtra `data:`. La letra, el logo, las firmas y la foto van dentro de la
  página como `data:` y cargan con la lista o sin ella; la entrada solo dice la intención.
- **El servicio no lleva `environment` ni `env_file`**, y una prueba lo exige: Gotenberg lee cada opción también de una
  variable de entorno, y las pruebas arrancan el conversor con la imagen y la orden del compose, no con su entorno.
- **El compose de producción solo cambia al desplegar.** El de desarrollo se recreó el 2026-12-14 (decía 2026-12-11) y se comprobó.
- **Las pruebas de los PDF arrancan Gotenberg con esa misma orden**, leída de `docker-compose.prod.yaml`
  (`GotenbergDelCompose`), y otra prueba exige que los dos compose coincidan. Ver [[decisiones-tecnicas-malphasos]].

## La clave de la lectura de certificados con IA (2026-12-19, `V77`)

El servicio de la aplicación, **en los dos compose**, recibe `ANTHROPIC_API_KEY: ${ANTHROPIC_API_KEY:-}` y tres opcionales —`APP_CERTIFICATE_READING_MODEL` (por defecto `claude-opus-5-5`), `APP_CERTIFICATE_READING_MAX_PER_HOUR` (30) y `APP_CERTIFICATE_READING_TIMEOUT_SECONDS` (120)—, que vacías valen lo de siempre; un valor que no es un entero positivo detiene el arranque. **La clave va en el `.env` de quien instala (en producción, `.env.prod`), que git ignora, y no se escribe en ningún archivo del repositorio ni en un registro**; `.env.prod.example` no se tocó (regla: ningún `.env*`) y `DESPLIEGUE.md` explica la variable. Sin clave el servidor arranca diciendo «sin clave, no se lee ningún certificado» y no sale ninguna conexión. **Quien pone la clave asume el costo.** El compose de producción solo se editó: no se ejecuta ni se despliega hasta que el usuario lo decida. Ver [[decisiones-tecnicas-malphasos]].

- **`ANTHROPIC_LOG` no se pasa a ningún contenedor y no debe pasarse**: con `debug` el SDK registraría el PDF en base64.
- **La llamada saliente no tiene restricción de red**: el contenedor de la aplicación puede llamar a cualquier sitio, y la lista de permitidos de Gotenberg (arriba) no la cubre. Fila de deuda.
- **Recomendación al usuario, sin aplicar**: que la JVM salga ante una falta de memoria (`-XX:+ExitOnOutOfMemoryError`) y el contenedor se reinicie, en vez de quedar vivo con el montón dañado. Es una decisión de despliegue; la imagen no lo lleva. La lectura abre por primera vez PDF de terceros, con un tope de inflado medido antes de abrirlos y un solo análisis a la vez. **Corregido el 2026-12-20**: el tope de inflado se retiró y los PDF se abren ahora en una JVM aparte (ver abajo); la recomendación **sigue en pie, con menos peso**, porque la aplicación ya no abre ese PDF dentro de su proceso, aunque una falta de memoria por otra causa seguiría dejando el contenedor vivo.

## Cada PDF de certificado subido arranca una segunda JVM (2026-12-20, `ae976339`)

**Al subir un certificado —con clave o sin ella— el backend arranca un segundo proceso `java` dentro de su mismo contenedor**, le pasa el PDF, cuenta sus páginas y lo cierra. El porqué (y la historia de tres intentos de medirlo antes de abrirlo), en [[decisiones-tecnicas-malphasos]]; aquí, lo que importa al desplegar, y que **`DESPLIEGUE.md` recoge**:

- **Costo**: alrededor de **un tercio de segundo** y hasta unos **300 MB de memoria pasajeros** por subida (256 MB de montón más lo de la JVM; un PDF de tres páginas usa unos 120 MB). El servidor tiene que tener esa memoria libre **además** de la del backend. Se abre uno a la vez, con cuatro esperando como mucho; con más, la subida responde 503 y pide volver a intentar.
- **Dos ajustes nuevos, en `application.yaml`**: `APP_CERTIFICATE_READING_INSPECTION_HEAP_MB` (256, al menos 64) y `APP_CERTIFICATE_READING_INSPECTION_TIMEOUT_SECONDS` (20). **Los compose no los pasan**: valen lo de siempre salvo que se añadan al `environment` del backend. (Las tres variables de la sección anterior sí se pasan.)
- **Cómo arranca**: desde el jar de Spring Boot, con `PropertiesLauncher`, en un **directorio de trabajo privado y vacío** (el lanzador lee `loader.properties` del directorio de trabajo). **Hay que arrancar la aplicación como `java -jar app.jar`**: otra forma de ejecutarla da, al arrancar, «no se reconoce cómo se ejecuta la aplicación», y toda subida responde 503 (`NO_ARRANCA`). **Nunca se abre el PDF dentro del proceso de la aplicación como alternativa**: sin un `java` utilizable la subida falla cerrada.
- **Qué mirar si falla**: toda subida con 503 `ERR_EQUIPMENT_040`, también con un PDF bueno, es que el contenedor no pudo crear el proceso (casi siempre falta de memoria); la línea de ERROR del backend dice `Un PDF de certificado no se revisó: NO_ARRANCA`. Un PDF concreto rechazado con 400 `ERR_EQUIPMENT_031` y `SIN_MEMORIA` o `TIEMPO` en el registro es que el proceso aparte se quedó sin memoria o sin tiempo con ese archivo.
- **Protege la memoria, no es una caja de arena**: el proceso aparte corre como el mismo usuario, con la misma red y los mismos archivos. **Recomendaciones al usuario, sin aplicar** (ni el `Dockerfile` ni los compose se tocaron), en orden de valor: `app.jar` de root (copiado sin `--chown`); `no-new-privileges` y `cap_drop: ALL`; raíz de solo lectura con `tmpfs` en `/tmp`; `mem_limit` con unos 300 MB de holgura y `pids_limit`; y, como única separación de verdad, abrir los PDF en un contenedor lateral sin red ni secretos. Filas de [[deuda-tecnica-y-riesgos]].
- **Probado con la imagen real** (QA, en un contenedor propio y con red y base propias, todo borrado al terminar): arranca bien, una bomba de 1 GB responde 400 en un segundo y el backend sigue contestando. **Sin comprobar por nadie: la imagen bajo un límite de memoria del contenedor.**

## Reutilizable en MalphasOS

`reusable:media` — el esqueleto de dos etapas del original sirve como punto de partida, pero las cuatro correcciones de arriba deben aplicarse siempre. Ya están aplicadas; esta nota existe para que no se reintroduzcan al copiar del original.

## Notas relacionadas

[[docker-compose]] · [[seguridad-keycloak-backend]] · [[decisiones-tecnicas-malphasos]] · [[deuda-tecnica-y-riesgos]]

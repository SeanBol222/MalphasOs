# Desplegar MalphasOS

Cómo poner MalphasOS en un servidor, crear el primer SuperUsuario, respaldar, restaurar y actualizar.
Escrita el 2026-10-17 con la versión 1.0.0 y **probada siguiéndola al pie de la letra** en una máquina
con el dominio `localhost`. **Desde el 2026-11-26 MalphasOS no trae su propio Caddy**: va detrás del que
ya tiene el servidor, como las demás aplicaciones que corren en él. Con eso salió también la instalación
en la red local sin dominio, que dependía de ese Caddy; está en la historia de git, en la 1.3.0.

## Qué queda en marcha

Cinco servicios de `docker-compose.prod.yaml`, en una red interna. **Ninguno publica puertos**: el
frontend, el API y Keycloak se unen además a la red de Docker del Caddy del servidor, y es ese Caddy el
que los publica con HTTPS. Todo vive en un solo dominio:

| Ruta | Servicio |
|---|---|
| `https://<dominio>/` | El frontend |
| `https://<dominio>/v1/…` | El API |
| `https://<dominio>/auth/…` | Keycloak: el inicio de sesión y los tokens. **Su consola de administración no se publica** |

Además están **PostgreSQL**, con la base de la aplicación y la de Keycloak, **Gotenberg**, que convierte en PDF los
informes y las hojas de vida, y **el respaldo diario**. Swagger y pgAdmin no existen en producción.

## Lo que necesita el servidor

- **Linux con Docker** 24 o posterior, con el plugin `docker compose`.
- **4 GB de memoria** como mínimo: Keycloak, el backend y el Chromium de Gotenberg son lo que más pesa.
- **Unos 5 GB de disco** para las imágenes, más lo que ocupen los datos y sus respaldos, y hasta unos 2 GB
  para los PDF guardados de los informes cerrados —ver «Respaldos»—.
- **Un dominio** con un registro DNS que apunte a la IP del servidor.
- **Caddy, corriendo en Docker, con una red externa** a la que se unen las aplicaciones que publica —`web`
  en el servidor de hoy—. Si se llama de otra forma, se pone en `MALPHASOS_PROXY_NETWORK`. Si no existe:
  `docker network create web`, y unir a ella el contenedor de Caddy.
- `git` y `openssl`.

## Instalar

```sh
git clone <repositorio> malphasos && cd malphasos
cp .env.prod.example .env.prod
```

Llenar `.env.prod`. **Cada contraseña y cada secreto se genera para este servidor**, por ejemplo con
`openssl rand -base64 32`, y no se copia de desarrollo:

| Variable | Qué es |
|---|---|
| `MALPHASOS_DOMAIN` | El dominio, sin `https://` ni barra: `malphasos.ejemplo.com` |
| `MALPHASOS_PROXY_NETWORK` | La red de Docker del Caddy del servidor. `web` si se deja vacía |
| `POSTGRES_PASSWORD` | La contraseña de la base de datos |
| `KC_ADMIN_USER`, `KC_ADMIN_PASSWORD` | El administrador de Keycloak. Solo se usa desde el servidor |
| `MALPHASOS_BACKEND_ADMIN_SECRET` | El secreto con que el backend da de alta personas en Keycloak |
| `RESPALDO_HORA`, `TZ`, `RESPALDO_DIAS`, `RESPALDO_DIR` | Cuándo, en qué zona horaria, cuántos días y dónde se guardan los respaldos |
| `APP_APPROVAL_SINCE` | Desde qué día una orden ejecutada espera la aprobación del supervisor, `AAAA-MM-DD`. Lo ejecutado antes —el historial que traiga una carga de datos— no la espera. **El día que el servidor se pone en marcha**, posterior a la última orden de la carga. Vacía, todo el historial saldría «por aprobar» |
| `ANTHROPIC_API_KEY` | Opcional. La clave de la API de Claude con la que se leen los certificados de los patrones. **Vacía, no se lee ninguno y nada sale del servidor**: se sube el PDF y se escribe a mano. Ver «La lectura de certificados con IA» |

Opcional: los datos de la empresa que presta el servicio, para el membrete de los documentos. Si no se
ponen, se llenan después desde la pantalla «Empresa»:

```sh
cp config/empresa.example.yaml config/empresa.yaml   # y editarlo; el logo va en config/
```

Levantar:

```sh
docker compose -f docker-compose.prod.yaml --env-file .env.prod up -d --build
```

La primera vez tarda varios minutos: construye las imágenes y Keycloak importa el realm. Está lista
cuando todos los servicios con comprobación de salud dicen `healthy`:

```sh
docker compose -f docker-compose.prod.yaml --env-file .env.prod ps
```

Después se le dice al Caddy del servidor cómo llegar, en el paso siguiente. Con eso, `https://<dominio>/`
debe responder con la página de inicio de sesión.

## El bloque de Caddy

Se añade al Caddyfile del Caddy del servidor, con el dominio de `MALPHASOS_DOMAIN`, y se recarga Caddy
—por ejemplo `docker exec <contenedor-de-caddy> caddy reload --config /etc/caddy/Caddyfile`—. Caddy pide
y renueva el certificado solo, con Let's Encrypt, como para las demás aplicaciones del servidor.

```caddyfile
malphasos.ejemplo.com {
	encode zstd gzip

	# El API. Swagger no se publica en producción: el backend lo apaga, y aquí ni se enruta.
	handle /v1/* {
		reverse_proxy malphasos-app:8081
	}

	# La consola de administración de Keycloak NO se publica: es la llave de todas las cuentas, y
	# nadie la necesita desde fuera. El primer SuperUsuario se crea desde el propio servidor.
	handle /auth/admin* {
		respond "No disponible" 404
	}

	# Keycloak: el inicio de sesión, los tokens y las claves, en la ruta /auth.
	handle /auth/* {
		reverse_proxy malphasos-keycloak:8080
	}

	# Todo lo demás es el frontend.
	handle {
		reverse_proxy malphasos-frontend:8080
	}
}
```

**Los nombres son alias en la red del proxy**, con el prefijo `malphasos-`: en una red que comparten
varias aplicaciones, un nombre de servicio como `app` no es de nadie. **El bloque de `/auth/admin` va antes
que el de `/auth/`**, y no es un adorno: sin él la consola de Keycloak queda en internet. Se comprueba
con `curl -I https://<dominio>/auth/admin/`, que debe responder 404.

Keycloak cree lo que el proxy le dice de cómo llegó la petición —`KC_PROXY_HEADERS=xforwarded`—, y Caddy
envía esas cabeceras sin configurar nada. Por eso **el único camino hasta Keycloak tiene que ser este
Caddy**: no se le publica ningún puerto.

> **El realm se importa una sola vez.** Si ya existe en la base, Keycloak no vuelve a leer el archivo, así
> que cambiar `docker/keycloak/produccion/` no cambia una instalación en marcha. Ese archivo se deriva del
> de desarrollo con `python3 docker/keycloak/derivar-realm-produccion.py`, y no se edita a mano.

## El primer SuperUsuario

El realm de producción **no trae ninguna persona**. El SuperUsuario se crea a mano, por diseño: ningún
grupo concede `super.admin.full`. Como la consola de Keycloak no se publica, se crea desde el servidor:

```sh
./docker/keycloak/crear-superusuario.sh <usuario> <correo> <nombre> <apellido>
```

El usuario se escribe **en minúsculas**, sin tildes ni espacios: Keycloak lo guarda así, y el guion lo
pasa a minúsculas y rechaza lo que no pueda pasar. (Hasta la 1.1.0 no lo hacía, y un nombre con
mayúsculas dejaba el usuario creado **sin contraseña y sin rol**.)

El guion imprime **una contraseña temporal**. Al iniciar sesión con ella por primera vez, Keycloak pide
cambiarla. A partir de ahí, **las demás personas se dan de alta desde MalphasOS**, en «Personas»: los
ingenieros y administradores reciben su cuenta de Keycloak en el mismo paso.

**Lo que el SuperUsuario no tiene**: una fila en `persona`. Ve y administra todo, pero **no puede guardar
una firma** —la ventana que abre su nombre, al pie de la barra, se lo explica— y no figura como ingeniero de ninguna orden. Quien vaya a firmar
informes necesita su propia cuenta de ingeniero o de administrador, creada desde «Personas».

## Contraseñas

- **La contraseña que se pone al dar de alta a alguien es temporal**: désela, y al entrar por primera vez
  tendrá que elegir una propia. Quien la puso deja de saberla.
- **Cada quien cambia la suya** desde la ventana que abre su nombre, al pie de la barra lateral:
  «Cambiar contraseña» lleva a la página de Keycloak y vuelve.
- **Si alguien la olvida**, quien puede editar a esa persona en «Personas» le pone una **contraseña
  temporal** en la sección «Acceso» de su ficha y se la da; al entrar con ella, Keycloak obliga a
  elegir una nueva. La política es de **12 caracteres** como mínimo, distinta del usuario y del correo.
- **El SuperUsuario no tiene ficha**, así que si olvida la suya se le pone una temporal desde el
  servidor:

  ```sh
  docker compose -f docker-compose.prod.yaml --env-file .env.prod exec keycloak sh -c \
    '/opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080/auth --realm master \
       --user "$KC_BOOTSTRAP_ADMIN_USERNAME" --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" &&
     /opt/keycloak/bin/kcadm.sh set-password -r malphasos-realm --username <usuario> \
       --new-password <temporal> --temporary'
  ```

- **No hay «¿Olvidó su contraseña?» por correo**: exige un servidor de correo, que esta versión no
  configura.

## Respaldos

El servicio `respaldo` saca **uno al día** de las dos bases, la de la aplicación y la de Keycloak, a la
hora `RESPALDO_HORA` en la zona `TZ`, y borra los de más de `RESPALDO_DIAS` días. Cada respaldo es una
carpeta con su fecha y hora en `RESPALDO_DIR`, `./respaldos` por defecto, con dos archivos de `pg_dump`.
Uno que se cortó a medias queda como `.parcial` y no cuenta.

Para sacar uno en el momento, por ejemplo antes de actualizar:

```sh
docker compose -f docker-compose.prod.yaml --env-file .env.prod exec respaldo respaldo.sh ahora
```

> ⚠️ **Los respaldos quedan en el mismo servidor.** Eso protege de un error —un borrado, una
> actualización que sale mal—, no de perder el disco o el servidor. **Copiarlos fuera de él es
> responsabilidad de quien despliega**, por ejemplo con `rsync` o `rclone` programado.

**Los PDF de los informes cerrados no entran en el respaldo, a propósito.** Desde el 2026-12-05 se guardan
en el volumen `malphasos-informes` para no convertirlos cada vez que alguien los baja, y son regenerables:
cada uno lleva la huella de lo que dice, y si falta o ya no coincide —una firma que llegó después, una
versión nueva de la plantilla— se vuelve a convertir al pedirlo. Tras restaurar un respaldo no hay que
hacer nada con ellos, y si el disco aprieta se puede vaciar el volumen sin perder nada más que tiempo de
conversión.

## Restaurar

```sh
./docker/respaldo/restaurar.sh 2026-10-17_020000
```

Para la aplicación y Keycloak, devuelve **las dos bases** a ese respaldo y los vuelve a arrancar. **Lo
que se hizo después del respaldo se pierde**, incluidas las cuentas creadas en Keycloak: por eso conviene
sacar uno con `respaldo.sh ahora` antes de restaurar.

Probado así el 2026-10-17: se restauró un respaldo con otros datos, las 37 tablas quedaron idénticas a
las del origen y se generó un PDF; se volvió al respaldo anterior y las 37 tablas volvieron a ser las de
ese respaldo, con el SuperUsuario entrando como antes.

## La lectura de certificados con IA

Desde la versión 2.0 (`V77`), en Catálogo › Patrones se sube el PDF del certificado de calibración de un
patrón, y el PDF se guarda con él, en la base y en el respaldo. **Si el servidor tiene clave**, la IA de
Anthropic lo lee y propone los datos, que una persona revisa contra el PDF antes de guardarlos.

- **La clave.** Se pone en `ANTHROPIC_API_KEY`, en `.env.prod`, y en ningún otro sitio: ni en el
  repositorio ni en un mensaje. El backend no la escribe en sus registros. Sin ella, la pantalla ofrece
  «Subir el PDF del certificado» y nada sale del servidor.
- **El costo.** Cada lectura se cobra a la cuenta de esa clave: **quien la pone asume el costo**. Lo que
  sale es el PDF del certificado y la lista de unidades del catálogo, con su magnitud; nada de los clientes. Para que un
  error no lo dispare, no se leen más de `APP_CERTIFICATE_READING_MAX_PER_HOUR` por hora (30 si no se
  pone): pasado el tope, la pantalla dice cuándo volver a intentar.
- **Opcionales**, en el mismo `.env.prod`: `APP_CERTIFICATE_READING_MODEL` (por defecto `claude-opus-5-5`),
  `APP_CERTIFICATE_READING_MAX_PER_HOUR` (30) y `APP_CERTIFICATE_READING_TIMEOUT_SECONDS` (120): una lectura
  que tarda más queda fallida y se puede reintentar o escribir a mano. Los dos compose las pasan; vacías o
  sin poner, valen lo de siempre.
- **`ANTHROPIC_LOG` no se pasa al contenedor**: es la variable con que el SDK registra sus peticiones, y no hace
  falta para nada.
- **Cada PDF subido se abre en una JVM aparte, no en la de la aplicación.** Al subir un certificado —con
  clave o sin ella— el backend arranca un segundo proceso `java` dentro de su mismo contenedor, le pasa el
  PDF, cuenta sus páginas y lo cierra: **alrededor de un tercio de segundo y hasta unos 300 MB de memoria**
  mientras dura (256 MB de montón más lo de la JVM; un PDF normal de tres páginas usa unos 120 MB). Así un
  PDF hecho para inflarse a gigas al abrirlo agota la memoria de ese proceso y no la del backend. Se abre
  uno a la vez; los demás esperan su turno. El servidor tiene que tener esa memoria libre además de la del
  backend. Dos ajustes, en `application.yaml`: `APP_CERTIFICATE_READING_INSPECTION_HEAP_MB` (256, al menos
  64) y `APP_CERTIFICATE_READING_INSPECTION_TIMEOUT_SECONDS` (20); **los compose no los pasan**, de modo que
  valen lo de siempre salvo que se añadan al `environment` del backend. Con 256 MB entra un PDF honrado cuyo
  flujo de objetos se infla hasta unos 230 MB; uno mayor se rechaza como ilegible. Se abre uno a la vez, con
  cuatro esperando turno como mucho: con más, la subida contesta 503 y pide volver a intentarlo en un momento.
- **Ese proceso aparte protege la memoria, no es una caja de arena**: corre como el mismo usuario, con la
  misma red y los mismos archivos que el backend. Para quien despliega se recomienda, en este orden:
  1. `app.jar` del usuario `root` —copiado sin `--chown`—, para que el proceso no pueda reescribir su
     propio código;
  2. `security_opt: [no-new-privileges:true]` y `cap_drop: [ALL]` en el backend;
  3. `read_only: true` con un `tmpfs` en `/tmp`;
  4. `mem_limit` con unos 300 MB de holgura sobre lo que use el backend, para el proceso aparte, y un
     `pids_limit`;
  5. y, como única separación de verdad, abrir los PDF en un contenedor aparte, sin red ni secretos.

  Ni el `Dockerfile` ni los compose lo hacen hoy: son decisiones de quien despliega.
- **Los permisos.** Subir y confirmar piden `equipment-certificate.write`, solo de los administradores;
  ver y descargar el PDF, `equipment-certificate.read`, de administradores e ingenieros. **Un realm ya
  importado no se vuelve a importar**: en una instalación que ya existía, los administradores las reciben
  igual —`admin.full` las concede—, pero **los ingenieros no ven el PDF hasta que alguien les ponga el rol**
  en Keycloak: en la consola, el grupo `engineers` › Role mapping › el cliente `malphasos-api` ›
  `equipment-certificate.read`. Hay que crear antes los dos roles en ese cliente si no están.

## Actualizar

```sh
docker compose -f docker-compose.prod.yaml --env-file .env.prod exec respaldo respaldo.sh ahora
git pull
docker compose -f docker-compose.prod.yaml --env-file .env.prod up -d --build
```

El backend aplica sus migraciones al arrancar. Una migración no se deshace: si la versión nueva sale mal,
se vuelve a la anterior con `git checkout` y se restaura el respaldo de antes de actualizar.

## Si algo no anda

```sh
docker compose -f docker-compose.prod.yaml --env-file .env.prod logs -f <servicio>
```

- **La página no carga, o el certificado no sale**: el DNS no apunta todavía al servidor, o falta el
  bloque en el Caddyfile del servidor. Lo dicen los registros de ese Caddy.
- **`network web declared as external, but could not be found`**: la red del proxy no existe, o se
  llama de otra forma y falta `MALPHASOS_PROXY_NETWORK`.
- **Caddy responde 502**: no ve a MalphasOS por la red. Su contenedor tiene que estar en esa misma red:
  `docker network inspect web` lista quién está.
- **«MalphasOS no pudo arrancar: falta su configuración»**: el frontend no pudo leer `/config.json`,
  que escribe su contenedor al arrancar desde `MALPHASOS_DOMAIN`.
- **El alta de una persona falla con un error del sistema de acceso**: el secreto del backend no coincide
  con el del realm. El realm lo tomó de `MALPHASOS_BACKEND_ADMIN_SECRET` **la primera vez**: si se cambió
  después en `.env.prod`, hay que cambiarlo también en Keycloak.
- **El PDF dice que el servicio que lo convierte no respondió**: Gotenberg está caído o reiniciándose.
- **Toda subida de un certificado responde «El certificado no se pudo revisar ahora; inténtelo de nuevo en un
  momento.»** (503 `ERR_EQUIPMENT_040`), también con un PDF bueno: el backend no pudo arrancar el proceso aparte
  que abre el PDF. El registro del backend lo dice en una línea de error: `Un PDF de certificado no se revisó:
  NO_ARRANCA` —el contenedor no pudo crear el proceso, casi siempre por falta de memoria— o, al arrancar, `no se
  reconoce cómo se ejecuta la aplicación` —el backend no corre como `java -jar app.jar` ni desde sus clases—.
  Nunca se abre el PDF en el proceso del backend como alternativa. El mismo 503 sale, de vez en cuando, si
  varias subidas coinciden: con cuatro esperando turno la siguiente se rechaza (`COLA_LLENA`), o una espera de
  más de 40 s se corta (`ESPERA`); la pantalla ofrece volver a intentarlo con el mismo archivo. En cambio, si un
  PDF concreto se rechaza con 400 `ERR_EQUIPMENT_031` y el registro dice `SIN_MEMORIA` o `TIEMPO`, el proceso
  aparte se quedó sin memoria o sin tiempo con ese archivo.

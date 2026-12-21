# MalphasOS — workspace root

> **Este archivo se llamaba `CLAUDE.md` hasta el 2026-09-28**, y se renombró por decisión del usuario para
> que ese nombre no saliera en la portada del repositorio. La función y el historial son los mismos
> (`git log --follow CONVENCIONES.md`). Igual con `SecondBrain/CONVENCIONES.md`,
> `Documentation/CONVENCIONES.md` y `Documentation/wiki/CONVENCIONES.md`. Para que la herramienta de sesión
> lo siga leyendo, en la raíz hay un `CLAUDE.md` **fuera del control de versiones** con cuatro
> importaciones; su contenido literal está en «Cómo se trabaja aquí».

> **Este archivo dice solo lo que está en vigor.** Lo que afirmaba antes y cuándo cambió vive en
> [[historia-del-archivo-de-convenciones]] —con la copia literal del archivo tal como estaba el
> 2026-12-20— y en `SecondBrain/log.md`. **Aquí no se deja traza en línea de lo que se afirmaba antes**: cuando un hecho
> cambia, se reemplaza aquí y la traza (qué afirmaba, qué afirma, cuándo, por qué) se añade al final de esa nota. Así se
> sigue cumpliendo que una afirmación falsa se corrige dejando constancia.

MalphasOS es la aplicación de **gestión de clientes** y **gestión de mantenimientos preventivos** extraída de `bolivarbioingenieria-app`.

```
MalphasOS/
├── malphasos/          -> el backend: Spring Boot 4.1.1, Java 21, groupId com.malphasos
├── malphasos-frontend/ -> el frontend: Angular 22, Tailwind 4, zoneless
├── malphasos-keycloak-theme/ -> el tema de Keycloak: React + Keycloakify para el login y un tema
│                               clásico para la consola. Solo produce un JAR; no comparte nada con el
│                               Angular de la aplicación
├── Documentation/      -> documentación oficial: ERS, constitución, alcance, diseño del frontend y manual de marca
├── SecondBrain/        -> wiki técnico de referencia (patrón LLM Wiki). NO es código del proyecto
└── docker/             -> Keycloak (realm de desarrollo) y init de PostgreSQL
```

El original está en `/home/sean-omarchy/Documents/UDistrital/SeptimoSemestre/IngenieriaDeRequerimientos/bolivarbioingenieria-app` y es **inmutable**: se lee, nunca se escribe.

## Antes de decidir nada de arquitectura, dominio o patrones

Consulta **`SecondBrain/`**: **59** notas (contadas con `find wiki -name '*.md'` el 2026-12-20), más
`herramientas/` con los guiones que comprueban lo que una nota afirma. Responde cómo funciona MalphasOS y
qué falta por construir; cada nota declara con `describe:*` si habla de MalphasOS, del sistema original o
del camino de uno al otro. Punto de entrada: `SecondBrain/index.md` y `SecondBrain/CONVENCIONES.md`.

- `wiki/malphasos/hoja-de-ruta-producto.md` — **qué falta por construir**, ordenado por dependencias. Empieza aquí si vas a abrir un módulo nuevo.
- `wiki/malphasos/decisiones-tecnicas-malphasos.md` — toda decisión tomada, con quién, cuándo y por qué.
- `wiki/malphasos/modelo-de-permisos.md` — quién puede hacer qué, y por qué se decide en un solo sitio.
- `wiki/base-de-datos/esquema-bd-malphasos.md` — **el esquema de hoy con diagramas** y la historia de cada migración. Hoy: **45** tablas, **66** foráneas (ninguna compuesta), **88** `CHECK`, **13** índices únicos parciales y **78** migraciones, recontados con `information_schema`, `pg_constraint` y `pg_indexes` sobre la base de desarrollo con `V78` aplicada (2026-12-20). Lleva el guion `verificar-esquema.py`, que exige que cada columna dibujada exista.
- `wiki/patrones-reutilizables/deuda-tecnica-y-riesgos.md` — **68** defectos conocidos del original y **183** filas de deuda propia, **120 abiertas**, contadas con la receta que la propia nota lleva dentro el 2026-12-21. La cifra cuenta lo registrado: una fila resuelta se tacha y se queda, porque su porqué sigue valiendo. **Consultar antes de tocar cualquier pieza.**
- `wiki/malphasos/checklist-reutilizacion.md` — el registro **cerrado** de la migración; no es una lista de pendientes.
- `wiki/malphasos/migracion-*-hallazgos.md` — qué apareció al migrar cada módulo.
- `wiki/arquitectura/evolucion-arquitectonica-crud-a-cqrs.md` — Generación 1 (CRUD anémico, no replicar) contra Generación 2 (agregados y eventos, el patrón a seguir).

## Estado

| Módulo | Qué es y qué reglas impone hoy |
|---|---|
| `bootstrap` | Configuración, seguridad, OpenAPI y excepciones. `ApiAuthority`: el vocabulario de **26** autoridades y su expansión **en dos escalones** (super usuario y administrador), en un solo sitio. `equipment-certificate.write` es solo de administradores y no cuida la U: `equipment.write` sigue declarando incertidumbres. El catálogo metrológico se sirve con `equipment.read`. El bean `Clock` en `app.time-zone` (`America/Bogota`) sella el cierre de un reporte, la firma de quien recibe y la aprobación de la orden en hora de la empresa; los compose llevan `TZ: America/Bogota`. `SaneDecimal` rechaza escalas fuera de ±18 antes de calcular. Ver [[modelo-de-permisos]] |
| `shared/domain` | Contrato de eventos de dominio y despachador en proceso; el cierre de un reporte tiene consumidor (`ReportPdfOnFinishListener`, que guarda su PDF). Y el almacén de imágenes por huella (`shared/domain/image`), común a `report`, `company`, `person` y `equipment`. Cada PDF de los cinco documentos lleva «Powered by MalphasOS <versión>» en cada página y las propiedades Autor (la empresa), Creador y Productor, que el servidor escribe con PDFBox (`PoweredByMark`, `PdfMetadata`, en `shared/infrastructure/output/pdf`); la versión sale de `app.version` (`pom.xml`), **el servidor no arranca si no es `N.N.N`**, y un PDF que no puede sellarse falla en vez de salir sin sellar |
| `person` | Generación 1, por decisión. Publica `PersonCommunicationPort`; sincroniza con Keycloak al editar, al dar de baja y al cambiar el tipo (`syncGroup`). Da cuenta a una ficha sin ella, que toma el identificador de Keycloak (`V56`). El correo de la cuenta se marca y se sincroniza antes de guardar (`V40`). La contraseña temporal la genera el sistema (`TemporaryPasswordGenerator`): al restablecer, en «Dar acceso» y en las altas, sin `password` en el cuerpo y con `Cache-Control: no-store`; restablecer cierra las sesiones de la cuenta, y si no puede, falla entero. Ver [[modelo-de-permisos]] |
| `location` | Completo: esquema, dominio, aplicación, persistencia y REST. `V7` siembra 249 países y 1.350 ciudades, que ninguna pantalla crea. A `ciudad` le falta un nivel de división administrativa: 64 municipios colombianos repiten nombre y `UQ_ciudad_nombre_por_pais` los impide. Ver [[dominio-ubicacion]] |
| `client` | Cuatro agregados. Aloja el **filtrado por dueño de todo el sistema** (`ReadScopeResolver`, `ClientOwnershipPort`) y publica `ClientSupervisorPort`, `ServiceAreaLocationPort` y `ClientDocumentContactsPort`. Sigla por cliente (`V19`). La gente del cliente es su **supervisor**, con cargo y cuenta (`V53`). En los documentos salen los dos teléfonos y los dos correos que escoge un administrador (`V76`, `client.write`); sin elección, los dos primeros vigentes. Un área con equipos activos no se cierra (409 `ERR_CLIENT_012`, dato de `ServiceAreaEquipmentPort`, que implementa `equipment`); la sede no tiene esa regla. Ver [[filtrado-por-dueno]] |
| `equipment` | El catálogo, los patrones y la plantilla de calibración (`CalibrationTemplate`, de familia `BALANZAS` o `TERMOMETRIA`, a la que se asocian tipos; sin familia no se calibra en el sistema). La hoja de vida es un compilado sin tabla. Una lectura por punto, puntos en orden y repetibles (`V74`). Toda unidad tiene serie (`P:` provisional). El traslado no cruza de cliente, también el de varios. Certificado del patrón (`V77`, `V78`): PDF por SHA-256; la IA solo propone y solo lee si el servidor tiene clave (`ANTHROPIC_API_KEY`): entonces el PDF sale a la API de Claude y quien pone la clave asume el costo; sin ella nada sale y se escribe a mano; el número decide completar o renovar; la U se convierte al proponer, nunca al calcular; el PDF se inspecciona en una JVM aparte, que no es un límite de privilegios. Ver [[dominio-equipo-mantenimiento]], [[hoja-de-vida]] y [[regla-traslado-mismo-cliente]] |
| `work-order` | Agregado de Generación 2 con siete eventos sin consumidor y las reglas cruzadas en el servicio. No se ejecuta con reportes abiertos (`WorkOrderReportsPort`, que implementa `report`). Un solo supervisor del cliente, que la aprueba (`V63`). Patrones por tipo de equipo (`WorkOrderStandards`): el único vigente se pone solo con el primer equipo del tipo, y cada cambio se reparte a los borradores sin tocar lo puesto a mano. En una calibración admite también los patrones de los parámetros de la plantilla, y el único que pone sola cuenta solo los que llegan a algún parámetro (`ReferenceStandard.incertidumbreParaCalibrarEl`). Ver [[dominio-orden-trabajo]] |
| `company` | La empresa que presta el servicio: una fila (`V36`) que edita un administrador (`company.read`, `company.write`). `config/empresa.yaml`, ignorado por git, solo siembra el primer arranque: **MalphasOS no lleva datos de ninguna empresa en su código**. Aclaración propia del informe de calibración (`V73`). La vista del membrete es igual al papel (gemela de `LifeSheetPrintComposer.membrete`, con una prueba a cada lado). El NIT de la empresa no se imprime en ningún documento |
| `dataload` | La carga de otro sistema en el formato de `contracts/carga/`, solo para el SuperUsuario (`super.data-load.write`). No modifica otros módulos: lee con sus puertos. Valida sin escribir (`POST /data-loads/validation`) y aplica todo o nada (`POST /data-loads`): catálogo y cliente por el `create` de cada agregado, historial por `rehydrate`, cada informe con el certificado del patrón vigente el día del servicio. Pantalla en Administración › Importar datos. Ver [[decisiones-tecnicas-malphasos]] |
| `report` | Un reporte por equipo de la orden, que **no copia nada de la orden**; es una fila con lo que dice en `t_contenido`, JSON (`V59`). Al cerrar congela `t_documento` (versión 4) y guarda su PDF (Gotenberg); solo los contactos del cliente se imprimen los de hoy (`V76`). Patrón y tolerancia se copian. Calibra: lecturas en el reporte, cálculo GUM en `BigDecimal` (`GumCalculator`), congelado al cerrar (`CalibrationSource`); en un punto libre, una `lecturaPatron`; el patrón copia ficha, U y k. Su borrador nace al añadir el equipo a la orden y no se escribe hasta que la orden empieza. Solo se firma un reporte finalizado, desde la orden. Ver [[dominio-reporte-servicio]] |

**Migraciones**: **78**, la última `V78__unit_conversion_factor`. Se listan con
`ls malphasos/src/main/resources/db/migration | sort -V`; qué hace cada una y por qué, en
[[esquema-bd-malphasos]]. Lo que el esquema no puede expresar vive en el servicio; los únicos triggers
son los de `V19` y `V20` (la sigla y el número `HV-<sigla>-0001`, que bloquea la fila del cliente), con
`sigla_base` como gemela de la regla en Java y una prueba que las compara.

**Versiones**: la última es la **2.0.0** (2026-12-20), la que declaran `malphasos/pom.xml` y los `package.json`
del frontend y del tema de Keycloak, etiquetada `v2.0.0` sobre el merge `c3b21942` y subida con `main` ese
día; `CHANGELOG.md` dice qué trajo cada una. La 2.0.0 trajo `V66` a `V78`, toda
la calibración hasta su PDF (con los informes de balanzas y termometría), los patrones de una orden, la ronda
única de arreglos del 2026-12-17 al 19, y el PDF del certificado de un patrón con su lectura con IA y la
conversión de la U. **Después de la 2.0.0 entró a `main` la marca «Powered by MalphasOS» en los PDF (merge `c98d5134`, 2026-12-21) sin subir el número**: `pom.xml` sigue en 2.0.0 y los PDF dicen «2.0.0»; el número siguiente, el `CHANGELOG.md` y la etiqueta los decide el usuario. Las dos rondas completas de mutaciones están hechas (2026-12-17 y 2026-12-20, 3054
mutaciones, ningún defecto que cambie un dato; las ramas de QA son solo pruebas). **El servidor en línea
está en la 2.0.0 desde el 2026-12-20**, instalada desde cero por el usuario (no se actualizó desde la 1.6.0),
con la carga real aplicada: 108 clientes, 3032 equipos de cliente, 2809 órdenes y 7526 reportes, cuentas que él
pegó desde el servidor. Le quedan a él la clave de la API, subir a mano los PDF de los certificados de los
patrones y dar acceso a las personas cargadas. Las tres comprobaciones que solo se ven en un navegador las hizo el
usuario a mano el 2026-12-20; ninguna prueba las cubre. Producción: ver `DESPLIEGUE.md`; Gotenberg lleva `--chromium-allow-list` en los dos compose, para que Chromium solo cargue la página que convierte.

**Ramas**: este archivo no las sigue; lo que queda fuera de `main` lo dice `git branch --no-merged main`.

**Pruebas**: servidor **4157** elementos `<testcase` en 338 XML de Surefire, cero fallos en el orden por
defecto y en el alfabético inverso, medidos por `qa-tester` sobre `d1311869`, la punta que se unió con el merge `c98d5134` (su `malphasos/` es idéntico al del merge); frontend
**2677** pruebas en 116 archivos, cero fallos, medidas por `qa-tester` sobre `a4c0bb75`, con `ng build` sin
avisos y los 8 `npm run contrato:*` sin diferencia; `malphasos-frontend/` no cambió desde esa medición. El servidor se construye con
`JAVA_HOME=/usr/lib/jvm/java-21-openjdk`: el Java por defecto de la máquina rompe Lombok.

**Requisitos**: de los 31 funcionales de la ERS hay **24** implementados, y de los 23 no funcionales,
**1**. Cuenta como implementado lo que el sistema satisface por completo: un requisito que describe un
formulario no cuenta hasta que existe la pantalla. **RF-04** queda como desviación consciente: la
pantalla muestra todas las áreas de la sede en vez de pedir elegirlas. El filtrado por dueño no mueve el
marcador: ningún requisito lo pide (RF-50 habla de funcionalidades, no de filas, y no nombra al usuario
cliente), y eso es un hueco de la especificación. Ver [[hoja-de-ruta-producto]].

## Piezas provisionales

Hay código que está en MalphasOS sabiendo que se va a ir: lo pidió un cliente para ya y su sitio
definitivo es otro. Cada pieza vive **aparte**, detrás de una interfaz que el resto usa solo si alguien la
implementa, y su receta para retirarla está en [[piezas-provisionales]]. Hoy hay una: **el resumen de la
orden en .xlsx dentro del ZIP** (v1.2.1), el módulo `orderworkbook` y la dependencia `fastexcel` del
`pom.xml`, marcada PROVISIONAL; se va cuando exista la aplicación externa que lo haga. Antes de retirar
una, o de añadir otra, se lee esa nota.

## Cómo se trabaja aquí

**Micro-commits.** Una preocupación por commit, una rama por preocupación, siempre desde `main` actualizado. Merge con `--no-ff` y borrado de la rama. **El usuario revisa el diff antes de cada commit** — no commitear sin su visto bueno. Nada se sube ni se etiqueta sin que él lo pida.

**Nunca añadir atribución a los commits.** Ni `Co-Authored-By`, ni `Claude-Session`, ni "Generated with". Todo se atribuye al usuario.

**Mensajes de commit**: asunto en inglés siguiendo Conventional Commits, cuerpo en español explicando *por qué*, no *qué*. Los nombres de funciones y clases, en inglés.

**Cada commit queda en verde.** Si separar dos piezas deja la batería rota —un `@Service` sin adaptador tumba el contexto de Spring—, van juntas. Cortar por agregado antes que por capa.

**El archivo que la herramienta lee no se versiona.** En la raíz hay un `CLAUDE.md` ignorado por git
cuyo contenido completo es:

```
@CONVENCIONES.md
@SecondBrain/CONVENCIONES.md
@Documentation/CONVENCIONES.md
@Documentation/wiki/CONVENCIONES.md
```

Cuatro importaciones y nada más: la carga por carpeta depende del nombre, y el nombre es justo lo que se
quitó. Si falta, se recrea, y **lo primero en una sesión nueva es leer los cuatro `CONVENCIONES.md`**.

**El wiki se mantiene solo.** Ante un cambio grande o un hallazgo relevante, actualizar `SecondBrain/` en la misma sesión sin que lo pidan, incluidos `index.md` y `log.md`. Si una afirmación del wiki resulta falsa, **corregirla dejando constancia** de que se corrigió y cuándo; en este archivo la constancia va en [[historia-del-archivo-de-convenciones]].

**Los números se recalculan, no se citan.** Un conteo se recalcula al citarlo, o no se cita; y se dice cuándo y sobre qué se midió. Una cifra medida por otro se cita como suya.

**El hash de una rama no se escribe; el de un commit, sí.** `main` se describe por contenido: su hash lo da `git`, y escribirlo caduca, a veces por el propio merge de quien lo escribe.

| Un hash que nombra… | Ejemplo | ¿Se escribe? |
|---|---|---|
| **un commit concreto** — una medición, un merge, un arreglo | «614 medidos sobre `b9563a9`», «mergeada por `1ef55cf`» | **Sí.** Es inmutable y verificable |
| **el valor de hoy de un puntero que se mueve** | «`main` está en `b9563a9`» | **No.** Caduca sola, y a veces al escribirla |

**Contar pruebas.** El conteo honesto es el **número de elementos `<testcase>` de los XML de Surefire**,
borrando antes `target/surefire-reports` y `target/test-classes`: `mvn test` no los borra y suma corridas
anteriores. Los `.txt` dan menos porque no cuentan las clases `@Nested`, y el atributo `tests=` se queda
corto cuando dos clases `@Nested` tienen un método con el mismo nombre. Ver
[[stack-spring-boot-4-particularidades]].

**Verificar ejecutando, no compilando.** Varios defectos encontrados compilaban perfectamente. Las pruebas de esquema y de persistencia corren contra un PostgreSQL real vía Testcontainers. El verde de la batería no prueba que una regla se ejerza, y los defectos aparecen al **comparar** dos módulos entre sí, o un documento contra el código.

**Escribir, verificar aparte, registrar.** No dar por terminado lo que no compila y no arranca; escribir las pruebas mirando el código como si lo hubiera escrito otro, sin ajustar lo esperado hasta que pasen —una prueba que se dobla para pasar describe el defecto en vez de detectarlo—; y registrar al final, con la batería en verde, en `SecondBrain/` y en este archivo.

**Mutar para saber si una prueba ejerce algo.** Desactivar una regla y correr la batería es lo único que
distingue «verde» de «verificado»: la cobertura **alrededor** de una regla esconde que no haya ninguna
**sobre** ella. El arnés:

- el selector `-Dtest=` no avisa si no casa con nada: hay que leer cuántas pruebas corrieron;
- hay que borrar `target/test-classes`: el `test-compile` incremental no recompila si solo cambió producción;
- el guion que aplica la mutación **falla si su patrón no casa**: un arnés que no encuentra nada tiene que decirlo;
- un arnés que modifica el árbol **comprueba que lo dejó como estaba** (`cmp` contra la copia);
- **antes de mutar, la base está en verde**, o «muere» no significa nada;
- al restaurar, **se refresca la fecha del archivo** (`touch`): Maven compara fechas y seguiría con el `.class` mutado.

**La prueba de una guarda estuba el camino que rechazaría si la guarda no estuviera**, o pasa por el
camino equivocado (Mockito devuelve `Optional.empty()` para un mock sin estubar); en modo estricto, con
`lenient()`. **`MockitoExtension` estricto no detecta llamadas sin estubar**: vigila los estubados que
sobran, y una prueba así compara `null` contra `null`.

**Aislamiento de las pruebas.** Una prueba que escribe en la base compartida de Testcontainers **borra lo
que inserta** (un `@AfterEach` por identificador y en orden inverso), porque el fallo por orden cae sobre
otras clases. Una prueba que necesita una fila ajena **la crea o la busca** de modo que no dependa de qué
clase corrió antes, y se prueba también en orden alfabético inverso. Un código ISO de prueba se toma con
`CodigoIsoLibre`, porque `V7` siembra los reales.

## Quién hace el trabajo

**La sesión principal es la arquitecta**: tras cada análisis escribe `raw/docs/<fecha>-<tema>/design.md`
—decisiones, rutas de archivos, contrato exacto del API, modelo de datos, reglas con sus casos límite y
lotes—, fuera de git como todo `raw/`, y cada subagente lo lee primero y no explora más allá de lo que
nombra. Hay **seis** subagentes, definidos en `.claude/agents/` (ignorado por git, que dice también su
modelo y su esfuerzo): con el contrato fijado, **`backend-builder` y `frontend-builder` trabajan en
paralelo** —el frontend contra el contrato con el HTTP simulado, y luego regenera sus tipos del contrato
que el backend vuelca en `contracts/openapi/`—; **`qa-tester` es el único que corre las suites**,
construye cada commit y muta, en cada rama y en el árbol combinado antes del merge; los constructores
solo corren las pruebas de lo que tocan; `code-reviewer` y `security-reviewer` son **de solo lectura**; y
**`wiki-keeper` va después del merge**, con el diff, un resumen, el diseño y las cifras de QA.

**Regla de QA, del usuario (2026-12-16).** Se mutan **solo las reglas delicadas**, unas 20 por lote, en
tres worktrees a la vez dentro de un solo `qa-tester`; lo que no se muta se anota al final del diseño.
**Antes de cada versión se hace una ronda completa** con todo lo construido desde la última etiqueta y lo
anotado sin mutar.

**`Documentation/` es territorio aparte**, con sus propias convenciones. Quien escriba ahí lee antes
**`Documentation/wiki/`**, un wiki de **29** notas (contadas con `find` el 2026-12-20, sin `index.md`,
`log.md` ni `CONVENCIONES.md`) con el patrón de `SecondBrain/`: qué dice cada documento oficial, las
convenciones de LaTeX y la paleta, el estado real de los requisitos y los defectos conocidos de la ERS.

## Convenciones de código establecidas

**Agregados de Generación 2** (todos menos `person`, que quedó en Generación 1 por decisión explícita):

- Sin setters ni `@Data`. Se entra por `create(...)`, que registra un evento, o por `rehydrate(...)`, que **no** emite: leer de la base no es un hecho del dominio.
- Igualdad por identidad, nunca por datos: `@EqualsAndHashCode(onlyExplicitlyIncluded = true)` sobre el id. **Nunca `callSuper = true`**: `AggregateRoot` no redefine `equals`. Lo comprueba `AggregateIdentityContractTest` para todos los agregados, **leyendo el código fuente**: las anotaciones de Lombok son de retención `SOURCE` y no existen en el bytecode.
- Métodos que dicen qué ocurrió (`rename`, `relocateTo`, `deactivate`), no `setX`.
- **Un cambio que no cambia nada no emite evento.** `deactivate()` es idempotente.
- Eventos de baja llamados `Deactivated`, no `Deleted`: aquí nada se borra.
- Colecciones entregadas como copias inmutables.

**Servicios de aplicación**: `@Transactional` en escrituras, `readOnly` en lecturas. Un `record` inmutable por operación de escritura, en `services/<agregado>/commands/`. **Los eventos se publican después de persistir**, y se publican los del agregado recibido, no los del devuelto por el almacén. **Ninguna clase de `application` ni de `domain` toca `Authentication`**: el alcance de lectura entra como argumento del caso de uso.

**Referencias entre agregados y módulos por identificador**, nunca por objeto. Al crear algo que apunta a otro agregado, comprobarlo en el servicio: así el llamante recibe "esa ciudad no existe" en vez de un conflicto de integridad genérico. Cuando una regla necesita un dato de un módulo que ya depende de este, el módulo declara un puerto y el otro lo implementa (inversión de dependencias, como `WorkOrderReportsPort`).

**Persistencia**: los mappers de agregados se escriben **a mano**, no con MapStruct —que construye por setters o builder, y un agregado no ofrece ninguno—; MapStruct sí sirve del agregado hacia el DTO de respuesta. Los puertos no declaran `delete` ni `update`: retirar es guardar con el estado en falso. **Un adaptador que mapea una colección perezosa lleva `@Transactional` en sus métodos**: con `open-in-view` desactivado, sin él solo funciona si el llamante ya abrió una.

**Esquema**: llaves primarias UUID, con la llave natural como columna única aparte (código ISO, NIT). Prefijos `k_` llaves, `n_` nombres, `t_` texto, `b_` booleanos. Borrado lógico con `b_estado_activo` (no en todas las tablas: ver [[esquema-bd-malphasos]]). Las reglas que el esquema puede expresar van como `CHECK`; las que no —«no abrir un área en una sede cerrada», «una unidad no se traslada al área de otro cliente»— viven en el servicio. Y hay restricciones que el esquema podría expresar y **no debe**, porque congelarían el otro lado: ver [[congelar-una-referencia-historica]]. Tres trampas:

- un `CHECK` **se satisface con `NULL`**, no solo con `TRUE`: ramas unidas por `OR` dejan pasar lo prohibido; con `CASE` no;
- **un `CHECK` nuevo se aplica a las filas que ya están**: una migración que lo añade sin rellenar antes tumba el arranque;
- **Hibernate vacía los `INSERT` antes que los `UPDATE`**: retirar una fila e insertar su sustituta en el mismo `flush` choca contra un índice único, y el orden se impone en el adaptador con un `saveAndFlush` intermedio. Un índice único **parcial** no se puede diferir, pero una restricción de **exclusión** admite `WHERE` y puede ser diferida (`EXCLUDE USING btree (col WITH =) WHERE (…) DEFERRABLE INITIALLY DEFERRED`, como `V40` para el correo principal).

Una migración aplicada no se cambia (rompe la suma de Flyway): se repara con otra. Las pruebas arrancan con la base vacía, de modo que una migración que mueve datos se comprueba además sobre una copia de la base de desarrollo. Ver la skill de base de datos y [[esquema-bd-malphasos]].

**REST**: `@PreAuthorize` en todas las operaciones, **con la autoridad del recurso y una sola, nombrada literalmente** —`hasAuthority('client.read')`, nunca `admin.full` ni `hasAnyAuthority`—, con **una excepción acotada y probada**: las escrituras sobre una persona delegan en un bean, porque la autoridad depende del **tipo de esa persona**, que está en la fila y no en la ruta. Quien es administrador lo decide `ApiAuthority.expand(...)`, y una prueba por reflexión impide que un controlador lo nombre. Solo `PATCH`, sin `PUT`, también en sub-recursos (`person` conserva tres `PUT` del original). `DELETE` responde 204 y retira sin borrar. El identificador sale de la ruta, nunca del cuerpo. Catálogo de errores propio por módulo, con el advice limitado por `assignableTypes`; **un código de «no existe» nunca se comparte con uno de «datos inválidos»**, y cada referencia hacia otro módulo lleva el suyo.

**Escalera de usuarios**: crear, editar y retirar a alguien depende de **qué es esa persona**. `super.person.write` para la gente de la casa —ingenieros y administradores—; `person.write` para la del cliente, sus supervisores. Editar exige **las dos** autoridades, la del tipo de origen y la del de destino. El **prefijo `super.` marca lo que `admin.full` no concede**, y el **SuperUsuario se crea solo a mano en Keycloak**: ningún grupo trae `super.admin.full`. Ver [[modelo-de-permisos]].

**OpenAPI**: cada módulo declara su grupo en `OpenApiConfig`, y **cada grupo lleva una prueba que consulte `/v3/api-docs/<grupo>` y exija todos sus recursos**: un grupo vacío también responde 200, y un patrón de `pathsToMatch` que no casa deja el recurso fuera en silencio. Una prueba contra un fallo silencioso se ve fallar una vez. **No se reservan patrones para lo que no existe**: uno reservado es indistinguible de uno roto.

## Frontend

**Angular**, Tailwind con los tokens del manual de marca, **spartan/ui** sobre Angular CDK, **TanStack Query** aislado tras un servicio por módulo, formularios reactivos y **cliente TypeScript generado desde OpenAPI y versionado** en `contracts/openapi/`. El documento oficial es `Documentation/FrontendDesign/DeclaracionDeDisenoFrontend.tex`; lo operativo, [[arquitectura-frontend-malphasos]] y [[sistema-de-diseno-malphasos]]. Corre en su propio contenedor (nginx, puerto 5173); tras un merge que toca código hay que reconstruir los contenedores, porque `main` y lo que corre son dos cosas.

- **Por módulo de negocio, con los nombres del backend** (`features/workOrder/`), nunca por tipo técnico; **un servicio por agregado**, con claves de caché jerárquicas que se invalidan por prefijo.
- **Un componente nunca llama al API directamente**: siempre por el servicio de su módulo.
- **El frontend no autoriza, oculta**; el permiso lo comprueba el servidor. La autoridad la declara la entrada de `NAVEGACION`, de donde salen el menú y el guard de la ruta: ocultar sin proteger no sirve.
- **Toda autoridad que una ruta nombra se comprueba contra el realm**: una inexistente deja la pantalla inalcanzable en silencio.
- **La autoridad del sistema visual es el manual de marca.** Radio cero, escala de 8, una sola familia (Archivo; la única excepción es la letra de ancho fijo de la contraseña temporal, pendiente de confirmar), y los estados se distinguen por peso tipográfico, no por colores nuevos.
- **WCAG 2.1 AA declarado y verificado** con analizador en la batería. El acento `#EC3013` no alcanza AA como relleno de botón (3,76:1); para eso va `#AE1800`.
- **Instalación y uso sin conexión: decididos y aplazados**: la escritura sin conexión exigiría idempotencia y bloqueo optimista en el backend.
- **El armazón es una barra lateral** con el menú en dos bloques, sesión y cerrar sesión al pie y menú plegable en teléfono; una entrada con hijas no tiene página propia. El inicio es una agenda por semana o por mes.
- **Se marca lo obligatorio, no lo opcional**: `*` en la etiqueta, `aria-required` en el control y una leyenda por formulario.
- **Los identificadores no se escriben nunca**: salen de un catálogo (`app-buscador`, que predice sin tildes ni mayúsculas, con nada escrito ofrece solo lo ya usado y no inventa valores). Y se distingue «no tiene» de «no se pudo consultar».
- **Un formulario reactivo no es una señal**: lo que dependa de lo escrito entra con `toSignal(valueChanges)`.
- **Un `input.required()` no se lee en el constructor**: va en un `effect()` que quita lo que pone, porque el router reutiliza el componente.
- **`onSuccess` se espera antes de resolver la mutación**: en una cadena de altas, la invalidación se lanza sin esperarla.
- **Una escritura de un módulo puede caducar la caché de otro** (cerrar un reporte caduca la hoja de vida; guardar una plantilla de calibración, la calibración de los reportes abiertos).
- **Una clave de caché dentro de un prefijo que se invalida en masa es una recarga disfrazada**: el catálogo metrológico vive en `['metrologia', ...]`.
- **Una consulta con el identificador en la clave espera a tenerlo** (`enabled`).
- **Un formulario que se rehace cambia los valores de sus controles**, no crea controles nuevos; y **un control añadido a un formulario desactivado nace activo**: el estado se aplica también al reconstruir.
- **Un contador que despliega paneles no se guarda**: viaja la lista y la cuenta se deriva. La unidad se elige una vez por verificación, no por punto.
- **La cadena del catálogo existe, pero no obliga a recorrerla**: el modelo se crea desde el propio formulario del alta, y el catálogo conserva su entrada porque administrarlo es otra tarea.
- **El alta de un equipo elige tipo, marca y modelo, en ese orden**; solo viaja el modelo. En el tipo lo que comparten todas las máquinas de esa clase, en el modelo lo que dice la placa, en la unidad lo que es de esa máquina.
- **El estado de una orden no se edita, se avanza**; y **varias altas sin transacción se cuentan**: la pantalla dice cuántas entraron si alguna falla.
- **La pantalla refleja las reglas del servidor en vez de descubrirlas a golpes**; autocompletar es leer de la única fuente, sin controles que editar (RF-11), con una prueba que los cuenta.
- **La hoja de vida es un documento, no un formulario**: una sola petición, ningún control editable (con una prueba que lo exige), y una sección vacía no se esconde, porque estar vacía es un dato.
- **La hoja de vida la compone y convierte el servidor**, y la pantalla muestra el PDF; el PDF del informe también lo genera el servidor. Dos trampas de fecha: `toISOString()` da la de Greenwich (en Bogotá, desde las siete de la noche, mañana), y pasar por `Date` una fecha de servicio corre un cierre nocturno al día siguiente.
- **Lo que se compara con el servidor se calcula como el servidor**: la conformidad en diezmilésimas enteras, no en coma flotante; **una cuenta que se firma se hace con enteros** (`BigInt`), y un factor se lee de su texto decimal más corto, no con `toFixed`.
- **«Lo decidió el servidor» son 400, 404, 409 y 422** (`core/errores/traducir.ts`: `codigoDe`, `rechazadoPorElServidor`); 0, 408, 429 y 5xx conservan lo escrito y ofrecen reintentar. Un guardado cuya respuesta se perdió recarga antes de volver a guardar.
- **`linkedSignal` para lo que se pinta de un servidor y se rehace con la respuesta de un guardado**: una señal enlazada a la entrada que también recibe esa respuesta no espera ni adivina (esperar a la consulta rehacía el bloque con el valor de antes).
- **Una línea de estado va junto a un aviso, nunca dentro** (WCAG 4.1.3), y vacía no toma hueco; un botón que no debe perder el foco mientras trabaja va con `aria-disabled`, no `disabled`.
- **El foco vuelve con varias alternativas** (`shared/foco/foco-que-vuelve.ts`, `FocoQueVuelve.devolver`), porque quien abrió la ventana puede ya no existir; y **Escape en el `buscador` compartido detiene la propagación solo si cerró una lista abierta**, para que una ventana no se cierre con él.
- **Una ventana no se cierra con una petición suya en curso**, y **un guardado cierra solo su propio formulario** (`cerrarSiSigueAbierto`).
- **El pie de una ventana es negro, con icono en cada botón** (`pie-de-ventana`, `boton-claro`, `boton-fuerte`, `shared/icono/icono.ts`); se desliza el cuerpo y el pie es su hermano, sin `sticky`.
- **Un nombre por dibujo en `shared/icono/icono.ts`**, que dice la forma y no la acción (`lapiz`, no `editar`).
- **Lo que cambia con el espacio disponible se mide por el contenedor (`@container`)**, no por la pantalla: con el menú lateral, una tableta deja al contenido el ancho de un teléfono.
- **Un texto largo sin espacios en un flex** necesita `min-w-0` y `overflow-wrap: anywhere`. **Un pie fijo** necesita `scroll-padding-bottom` y traer a la vista lo enfocado; lo que un componente pone fuera de sí, lo quita al destruirse.
- **Una casilla `sr-only` necesita `relative` en su `<label>`**; una caja apagada va con `aria-disabled` y el clic se cancela en un método (un manejador de plantilla que devuelve `false` cancela todos los clics); lo escogido se cruza con lo vigente de hoy; un aviso derivado de datos usa `dataUpdatedAt`.
- **Una cabecera escondida en teléfono se deja con `sr-only`, y esconde también sus celdas**; el texto de `::before` se silencia con el alternativo vacío de `content`.
- **Una tabla con casillas se mira también a 360 px.**
- **Una medida no se prueba en jsdom**: las pruebas fijan las clases, y el resultado se mira en un navegador (accesibilidad, en su árbol).
- **Un valor secreto tapado no deja en el DOM ni un ancho medido**: vive en una señal, no en la caché (`gcTime: 0`, `reset()`), y se borra al salir.
- **Un PDF de un tercero se dibuja siempre con pdf.js** (`visor-pdf`, `dibujarSiempre`), nunca con el visor del navegador, que ejecuta su JavaScript; una vista previa de un `Blob` se crea con tipo `application/pdf`, una mutación con un archivo va con `gcTime: 0` y el arrastre se cancela en todo el fondo de la ventana.
- **Una unidad propuesta solo ofrece las unidades a las que se convierte**, la del certificado nunca se pinta junto a un número convertido, y convertir no es revisar una fila dudosa. El 503 de «ocupado» conserva el archivo y ofrece reintentar.
- **Una pieza común que gana opciones las gana apagadas**, para que las demás pantallas queden idénticas. Un valor que se escribe una vez (el EMP de un parámetro) se copia al guardar a cada fila, sin cambiar el contrato.
- **Dos cosas con casi el mismo nombre se nombran distinto** (`ParametroDePlantilla` en el catálogo, `ParametroDeCalibracion` en el reporte).
- **Pruebas**: en zoneless, `whenStable()` no se espera con una petición HTTP en vuelo (ayudantes en `src/testing/pantalla.ts`); `localStorage` no existe en el corredor (doble en `src/testing/almacenamiento.ts`); todo lo que se instala en `beforeEach` se desinstala en `finally`; ante decenas de fallos en archivos ajenos, buscar el primero por orden de ejecución (un fallo en `afterEach` impide desmontar el TestBed); montar el TestBed dentro de la prueba solo funciona en la primera; un selector de prueba usa texto exacto y clic acotado a su sección; el cliente de pruebas tiene `gcTime: 0`; un doble más pobre que el contrato esconde lo que falta.
- **El backend declara CORS en `CorsConfig`, fuera de las dos cadenas de seguridad**, sin comodín y sin `allowCredentials`; y `withAutoRefreshToken` exige dos servicios que la librería no declara `providedIn: 'root'` (sin ellos, página en blanco). `curl` y `MockMvc` no ven ninguno de los dos: ver [[seguridad-keycloak-backend]] e [[integracion-keycloak-frontend]].
- **Keycloak lleva la marca**: el login lo sirve Keycloakify y la consola un tema clásico; el idioma del login se decide en el realm, no en el tema. Ver [[tema-de-keycloak]].
- **Prettier sobre un archivo que ya estaba sin formatear reformatea lo ajeno**: antes, `git show HEAD:<archivo> | npx prettier --stdin-filepath <archivo> | diff -q - <(git show HEAD:<archivo>)`, y si no estaba limpio, aplicar solo lo propio.

## Deuda propia conocida

Lo abierto está en [[deuda-tecnica-y-riesgos]]. Lo que conviene tener presente al trabajar:

- **Retirar el acceso no invalida los tokens de acceso ya emitidos**: siguen abriendo el API hasta que caducan (300 s en el realm de desarrollo). Restablecer una contraseña sí cierra las sesiones, de modo que el token de refresco deja de servir.
- **El filtrado por dueño deja cuatro deudas abiertas a propósito**: una cuenta de Keycloak sin fila en `persona` recibe alcance libre (el precio de crear el SuperUsuario a mano), los ingenieros siguen sin acotar, los `findAll()` de sedes y áreas quedan muertos y sin acotar en sus puertos, y el alcance viaja como lista `IN`. Ver [[filtrado-por-dueno]].
- **Una dependencia externa que ninguna prueba usa no debe poder influir en el resultado**: por eso RabbitMQ se retiró del proyecto.

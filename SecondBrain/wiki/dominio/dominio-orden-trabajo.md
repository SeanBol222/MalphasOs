---
name: dominio-orden-trabajo
description: El modulo de ordenes de trabajo de MalphasOS, completo en sus cuatro tandas -esquema, dominio, aplicacion y REST- y con sus siete reglas de servicio construidas, incluida la que falto hasta el 2026-09-13, y desde el 2026-10-14 una octava: no se ejecuta con reportes abiertos
tags: [dominio, work-order, esquema, mantenimiento, "describe:ambos"]
source: malphasos/src/main/java/com/malphasos/malphasos/workorder/ y malphasos/src/main/resources/db/migration/V6__work_order.sql
estado: estable
updated: 2026-12-16
---

# Órdenes de trabajo — el módulo completo

**Estado**: las **cuatro tandas** están construidas —esquema, dominio, aplicación y persistencia, REST— y las **siete reglas del servicio** con ellas. **Todo mergeado** el 2026-09-13, por `e69437d`, `1adc2fc` y `b9563a9`. El módulo se puede usar de extremo a extremo desde el API.

> **Precisión del 2026-09-13**: el mensaje del commit `ceadba1` dice «ocho operaciones». **Son nueve** —contadas sobre los `@GetMapping`/`@PostMapping`/`@PatchMapping`/`@DeleteMapping` del adaptador—. El error es del mensaje, no del código; queda anotado aquí porque un cuerpo de commit no se puede corregir sin reescribir la historia.

> **Corregido el 2026-09-13**: esta nota decía «existe el esquema y nada más» y describía solo la tanda 1. Era cierto el 2026-09-12 y dejó de serlo el mismo día con `647de0b`. La nota se quedó atrás **tres tandas**: el dominio se mergeó a `main` sin pasada de wiki, y la aplicación y el REST se escribieron después. Lo que sigue cubre las cuatro.

| Tanda | Commits | Qué trae |
|---|---|---|
| 1 · Esquema | `378cab2`, `24e7640` | `V6__work_order.sql`, 132 líneas, y `WorkOrderSchemaTest` |
| 2 · Dominio | `647de0b`, `6043091`, `c484522` | El agregado `WorkOrder`, tres enumeraciones, `SelectedEquipment` y siete eventos. **En `main` desde `97ef74f`** |
| 3 · Aplicación y persistencia | `5c0a5d5`, `dd625a1` | `WorkOrderService` con las reglas cruzadas, siete *commands*, el mapper a mano y el adaptador |
| 4 · REST | `ceadba1` | Nueve operaciones, catálogo de errores propio, grupo de OpenAPI y la retirada de la centinela |
| — · La regla que faltaba | `0cf56c5` | El alcance de una orden no sale de su sede. Ver «La regla 1 faltaba» |
| — · La persistencia probada | `307d410`, `af38d2a` | 10 pruebas contra PostgreSQL real, y el `@Transactional` que faltaba en el adaptador |

## Por qué este módulo es distinto de los cuatro anteriores

Los cuatro módulos que hay en `main` —`person`, `location`, `client`, `equipment`— se **migraron**: existía código y esquema del original y se reconstruyeron. Éste **no se migra, se construye**. El original tiene una tabla `orden_trabajo` de seis columnas que no sirve de plantilla (ver más abajo) y **ni una línea de código Java** que la use.

Es además el núcleo del negocio: de las órdenes de trabajo cuelgan los reportes de servicio, la firma digital y el historial de intervenciones de las hojas de vida. El grafo está en [[hoja-de-ruta-producto]].

Y es **el módulo con más vecinos del proyecto**: pregunta a `client` por el cliente, la sede y el área, a `equipment` por cada unidad, y a `person` por el ingeniero. **Nadie le pregunta a él**, así que sigue sin haber ciclos entre módulos.

## Lo que el original tenía, y por qué no sirve de plantilla

`DataBase/v4/initdb/A_Sigma_DB_V4.sql`, tabla `orden_trabajo`:

```sql
k_id_orden_trabajo    uuid      NOT NULL,
f_fecha_mantenimiento timestamp NOT NULL,
n_periodicidad        varchar(15) NOT NULL,
k_identificador       uuid      NULL,       -- ingeniero
t_estado_ejecucion    varchar(15) NOT NULL DEFAULT 'CREATED',
b_estado_activo       boolean   NOT NULL DEFAULT true
```

Cuatro ausencias y una referencia rota, todas verificadas sobre el archivo el 2026-09-12:

- **No hay cliente.** Una orden no sabe a quién se le presta el servicio.
- **No hay sede.** Tampoco dónde.
- **No hay tipo de servicio.** Preventivo, correctivo y calibración no existen como dato en ningún sitio del esquema.
- **No hay vínculo con los equipos.** Ninguna tabla puente, ninguna columna.
- **`grep "REFERENCES orden_trabajo"` no devuelve nada**: ninguna restricción del esquema original apunta a esta tabla. El único intento —`reporte_servicio.k_id_orden_trabajo`— **es `varchar(10)` contra una llave primaria `uuid`**, así que la clave foránea no podría declararse aunque alguien quisiera. Su columna hermana, `k_id_equipo_cliente`, tiene el mismo problema. `reporte_servicio` solo tiene declarada su `PRIMARY KEY`.

De modo que el ciclo completo de mantenimiento del original —orden → reporte → protocolo → verificaciones— **está desconectado en la base**. Ver la corrección de [[esquema-bd-v4]], que afirmaba que `reporte_servicio` tenía clave foránea a `orden_trabajo`.

## Las decisiones del esquema V6, con su porqué

### La orden guarda cliente y sede propios, aunque sean deducibles

Los dos se podrían deducir recorriendo los equipos de la orden. Se guardan igual, y es **redundancia deliberada**:

- Un equipo **puede trasladarse a otra sede del mismo cliente** —eso es exactamente lo que permite [[regla-traslado-mismo-cliente]]—. Sin estas columnas, una orden **ya ejecutada** cambiaría de sede retroactivamente el día del traslado. El histórico dejaría de ser histórico.
- Hace comprobable "una orden pertenece a un solo cliente", que sin columna propia no es afirmable.
- Evita que la consulta más frecuente sea un *join* de cuatro tablas.

El coste aceptado: dos columnas que pueden contradecir a los equipos de la orden si el servicio las deja. **Impedirlo es trabajo del servicio**, y ahí es exactamente donde quedó el hueco que documenta la sección «El hueco de la regla 1».

### Y esa pertenencia la comprueba el motor, no la convención

```sql
ALTER TABLE sede ADD CONSTRAINT "UQ_sede_identidad_con_cliente" UNIQUE (k_id_sede, k_id_cliente);
...
CONSTRAINT "FK_orden_trabajo_sede_del_cliente"
    FOREIGN KEY (k_id_sede, k_id_cliente) REFERENCES sede (k_id_sede, k_id_cliente)
```

`k_id_sede` ya es única por ser llave primaria: el `UNIQUE` **no añade ninguna regla nueva sobre `sede`**, solo expone el par `(sede, cliente)` como destino referenciable, que es lo que Postgres exige para admitir una clave foránea compuesta. Con eso, **una sede que existe pero es de otro cliente falla en la base**, no en el servicio.

Dos detalles que merecen quedar:

- **Se añade en `V6`, no editando `V4`.** Una migración ya aplicada no se toca; Flyway la tiene sellada por *checksum*.
- Es la **única regla cruzada de este módulo que el esquema puede sostener sin desnormalizar más**, y por eso es la única que no aparece en la lista de siete.

### La tabla puente congela el área

`orden_trabajo_equipo` guarda `k_id_area_servicio`: **el área en la que estaba el equipo cuando se seleccionó**, no la de hoy. Misma razón que las dos columnas anteriores, aplicada al nivel de detalle.

Y **no lleva clave foránea compuesta contra `equipo_cliente`, a propósito**. El porqué es un caso fino de PostgreSQL y tiene nota propia: [[congelar-una-referencia-historica]].

### Las áreas del formulario no se guardan

RF-03 y RF-04 describen un formulario con un paso intermedio: se eligen áreas de la sede, y luego equipos de esas áreas. **Las áreas elegidas no se persisten.** Quedan implícitas en los equipos seleccionados.

El motivo es el de siempre con los datos duplicados: **dos listas que deben concordar se desincronizan**, y aquí no hay ninguna pregunta que la lista de áreas conteste y la de equipos no. Conviene saberlo antes de leer RF-04 y buscar la tabla que le corresponde: no existe, y es intencional.

### La fecha es `date`, no `timestamp`

El original la declaraba `timestamp without time zone` y la comentaba como *«la fecha en la que se creó la orden de trabajo»*. **Son dos cosas distintas**: la columna se llama `f_fecha_mantenimiento` y el formulario de la ERS pide un **día de servicio**, no el instante del registro. Aquí es `date`, sin hora, y es la del servicio.

**Y no se acota por ningún extremo.** A diferencia de la fecha de compra de un equipo, que no puede estar en el futuro, la de un mantenimiento suele estarlo —se programa— y a veces está en el pasado, cuando la orden se registra después de haber ido. Ninguno de los dos extremos es un error, y el agregado solo exige que exista.

### El ingeniero asignado es anulable

`k_identificador` admite nulo porque **una orden se crea antes de asignarse**. Eso es lo que justifica que el realm y `ApiAuthority` tengan `work-order.assign` separada de `work-order.write`: asignar es una operación distinta de crear, con su propio permiso. Ver [[modelo-de-permisos]].

## El formulario, construido el 2026-09-27

El módulo estaba terminado desde el 2026-09-13 y **no se podía usar**: cuatro de sus siete requisitos describen un formulario. Ahora existe, y hay tres cosas que conviene saber de él.

**El estado no se edita, se avanza.** La ficha ofrece «iniciar» y «marcar como ejecutada», y cada botón aparece **solo cuando el estado lo permite** — que es lo mismo que comprueba el backend antes de responder «el estado no lo permite». Un desplegable de estados invitaría a saltarse el orden y a que el servidor rechazara lo que la pantalla acababa de ofrecer.

**La regla de la sede se ejerce por fin desde un navegador.** La pantalla de alcance pregunta las áreas de la sede de la orden y solo ofrece equipos de ellas: es la séptima regla, la que se construyó el 2026-09-13 al descubrir que faltaba, y hasta hoy ninguna interfaz la había puesto a prueba.

**Y una desviación consciente respecto a RF-04**, anotada en [[hoja-de-ruta-producto]] y sin contar como implementada: el requisito describe elegir áreas y después ver sus equipos; la pantalla muestra **todas las áreas de la sede a la vez**, agrupadas, con «marcar toda el área» como equivalente de elegir una. Un paso menos para el mismo resultado, pero no es lo que el requisito dice.

### Varias altas sin transacción, y la pantalla lo dice

El API suma **un equipo por llamada**. Elegir diez son diez llamadas en serie y **no hay transacción que las envuelva**: si la séptima falla, las seis primeras quedan dentro. La pantalla informa de cuántas entraron en lugar de afirmar un resultado que no ocurrió. Es el mismo patrón que el panel que crea un modelo con sus piezas, y la misma conclusión: **lo que el backend no ofrece compuesto, el frontend solo puede contarlo con honestidad**.

## Las tres enumeraciones, y de dónde salieron

```
n_periodicidad     varchar(10)  MENSUAL · TRIMESTRAL · SEMESTRAL · ANUAL
t_tipo_servicio    varchar(11)  PREVENTIVO · CORRECTIVO · CALIBRACION
t_estado_ejecucion varchar(12)  CREADA · EN_EJECUCION · EJECUTADA   (default CREADA)
```

**Ninguna se inventó**, y el registro de dónde salió cada una importa más que la lista:

| Enumeración | Origen verificado |
|---|---|
| Periodicidades | El `CHECK` de `orden_trabajo` del esquema heredado. En `v2` y `v3` está en español y en minúscula —`'mensual', 'trimestral', 'semestral', 'anual'`—; en `v4` traducido a inglés |
| Estados | El mismo sitio. En `v3` el `CHECK` dice `CREADO, EJECUCION, EJECUTADO`; en `v4` `CREATED, IN_PROGRESS, EXECUTED`. En MalphasOS van en femenino —`CREADA`, `EJECUTADA`— y en el original en masculino; la llave primaria de aquella tabla se llama `PK_mantenimiento`, que es probablemente con qué concordaban |
| Tipos de servicio | **No existen en el original.** Salen del vocabulario que la ERS ya usa: mantenimiento preventivo, mantenimiento correctivo, calibración |

Van en español siguiendo la convención del proyecto para el vocabulario propio del dominio, que ya trae `NIT_juridico` y `patron_constante`. Eso además **evita repetir un defecto del original**: `v4` tradujo *semestral* a **`BIANNUAL`**, palabra que en inglés significa a la vez «dos veces al año» y «cada dos años». Está en [[deuda-tecnica-y-riesgos]] con las otras cuatro inconsistencias de esta tabla.

### El método: buscar antes de preguntar

**Lo más reutilizable de la tanda 1.** Los valores de las enumeraciones se le preguntaron al usuario **tres veces** antes de que apareciera que la respuesta estaba escrita en un `CHECK` del esquema heredado que nadie había abierto.

La regla que queda: **antes de pedir una decisión de vocabulario del dominio, agotar el original**. Aquí el sistema viejo no servía de plantilla para casi nada de este módulo —cuatro ausencias y una FK rota— y precisamente por eso nadie fue a mirarlo. Un esquema puede ser inútil como diseño y seguir siendo la única fuente escrita del vocabulario.

Es la misma familia de hallazgos que ya registra este wiki: [[reglas-de-negocio-en-el-esquema]] dice que un `CHECK` es uno de los seis sitios donde un esquema esconde reglas. Aquí escondía, además, un diccionario.

## Tanda 2 — el agregado

`WorkOrder` es de **Generación 2**, con lo que eso implica en este proyecto: sin setters, entrada por `schedule(...)` —que registra evento— o `rehydrate(...)` —que no—, igualdad por identidad y colecciones devueltas como copia inmutable. Ver [[evolucion-arquitectonica-crud-a-cqrs]] y [[aggregate-root-pattern]].

### Los equipos son parte del agregado, no un agregado aparte

La decisión que más se podía haber ido por el otro lado. **Un equipo seleccionado no tiene sentido fuera de su orden** y su ciclo de vida es el de ella: se elige al planificar y deja de poder cambiarse cuando el trabajo termina. Por eso viven dentro y no se referencian por identificador como el cliente o la sede.

`SelectedEquipment` tiene **identidad por el equipo solo, no por el par**. La consecuencia se lee en `addEquipment`: añadir un equipo que ya está **no hace nada, ni siquiera si el área que se pasa es otra**. Dentro de una orden, el mismo equipo dos veces con dos áreas distintas no es dos cosas: es un intento de reescribir un área ya congelada. Para corregirla hay que retirarlo y volver a añadirlo — y eso es exactamente lo que significa hacerlo.

### El estado sabe avanzar; la columna no podría

`ExecutionState` lleva `siguiente()`, `avanzaA()` y `esFinal()`. El `CHECK` del esquema fija **qué valores existen**; no puede fijar **cómo se pasa de uno a otro**, porque una restricción de columna mira la fila que se escribe y no la que había antes. Por eso el avance vive en el dominio.

El recorrido es en un solo sentido y sin saltos: `CREADA → EN_EJECUCION → EJECUTADA`. No se salta de creada a ejecutada porque entonces nadie sabría cuándo empezó, y no se vuelve de ejecutada porque el trabajo ya se hizo; si hace falta intervenir otra vez, se crea otra orden.

`avanzarA` **distingue dos negativas que un solo mensaje confundiría**: la de una orden que ya terminó y la de un salto de estado. Quien recibe el error necesita saber cuál de las dos es.

### Tres decisiones del ciclo de vida que no son obvias

- **`start()` exige ingeniero y al menos un equipo**, y lo exige ahí y no al crear. Sin lo primero no hay quien lo haga; sin lo segundo no hay sobre qué. Son las dos condiciones que convierten una orden planificada en trabajo real. Crearla vacía sí se permite, porque el formulario de la ERS elige los equipos en un paso posterior al de la sede.
- **El alcance se puede tocar en ejecución, no solo al planificar.** En campo aparece un equipo que no estaba previsto, o uno de los elegidos resulta inaccesible. Lo que no se admite es cambiar una orden **ejecutada**, porque entonces su registro dejaría de describir lo que se hizo.
- **Cancelar se permite incluso sobre una orden ya ejecutada.** No es lo mismo que ejecutarla: una ejecutada se hizo, una cancelada no. Retirar del listado un registro histórico no reescribe lo que ocurrió. Y cancelar dos veces no emite dos eventos, siguiendo la regla del proyecto de que **un cambio que no cambia nada no emite evento**.

### Siete eventos

`WorkOrderCreated`, `Assigned`, `EquipmentAdded`, `EquipmentRemoved`, `Started`, `Executed` y `Deactivated` —de baja, no `Deleted`, porque aquí nada se borra—. Los de equipo llevan `WorkOrderEquipmentPayload`; el resto, `WorkOrderPayload`. Ver [[eventos-de-dominio]].

**Nadie los consume todavía.** El mecanismo de despacho existe y está en uso: ver [[patron-event-dispatcher-dual]].

> **Corregido el 2026-09-27.** Aquí decía que «el destinatario natural será el reporte de servicio». **El reporte se construyó ese día y no escucha ninguno de los siete**: consulta la orden por su identificador cuando necesita saber si empezó y qué equipos tiene, que es lo que hace cualquier módulo con sus vecinos. La predicción era razonable y salió falsa, y conviene que quede escrita: **los siete eventos siguen sin consumidor**, y el argumento de «ya emite lo que el siguiente módulo querrá escuchar» no justificó nada. Ver [[dominio-reporte-servicio]].

### Un defecto encontrado y corregido en esta tanda

`SelectedEquipment` rechazaba un equipo nulo con `Objects.requireNonNull`, que lanza `NullPointerException`. Ningún advice mapea esa excepción, así que **habría salido como 500 en vez de 400**: un dato inválido del llamante presentado como un fallo del servidor. Corregido en `c484522` cambiándolo a `IllegalArgumentException`, la forma que el resto del proyecto usa y que el advice sí traduce. Comprobado después que no queda ningún otro `requireNonNull` en producción. Ver [[traduccion-de-fallos-de-adaptadores]].

## Tanda 3 — las reglas que exigen preguntar fuera

Ésta es la razón de ser del servicio de este módulo. Las reglas viven en `WorkOrderService` porque **todas exigen consultar otro módulo**, y el agregado solo decide con lo que la propia orden tiene delante.

**Las referencias se comprueban activas, no solo existentes.** Una clave foránea confirma que la fila está; con borrado lógico eso deja de significar que siga en uso. Es la misma distinción que ya obligó a subir reglas al servicio en `client` y en `equipment`, y el caso de siempre de [[patron-soft-delete]].

### Estado real de las siete reglas

La tanda 1 dejó listadas siete reglas que el esquema no podía defender. Éste es su estado **verificado el 2026-09-13 leyendo el servicio**, no dado por hecho:

| # | Regla | Estado | Dónde |
|---|---|---|---|
| 1 | El área del equipo pertenece **a la sede de la orden** | ✅ | `requireEquipmentInScopeOf` |
| 2 | El equipo **estaba en esa área** al añadirlo | ✅ Hecha **imposible de violar** | El área no viaja en el comando |
| 3 | El equipo es **del cliente de la orden** | ✅ | `requireEquipmentBelongsTo` |
| 4 | La persona asignada es **de tipo `ENGINEER`** | ✅ | `requireActiveEngineer` |
| 5 | Las referencias están **activas**, no solo existen | ✅ | Las cuatro guardas privadas |
| 6 | Las **transiciones de estado** válidas | ✅ | `ExecutionState` + `avanzarA`, en el dominio |
| 7 | No se modifica una orden ya **`EJECUTADA`** | ✅ | `exigirModificable`, en el dominio |

**Siete de siete desde el 2026-09-13** (`0cf56c5`). La regla 1 **faltaba** y se cerró ese mismo día; conserva sección propia más abajo porque el modo en que faltó es más instructivo que la regla.

### La regla 2 no se comprueba: se hace imposible

**La decisión de diseño más importante del módulo.** `AddEquipmentToWorkOrderCommand` es:

```java
public record AddEquipmentToWorkOrderCommand(UUID id, UUID idEquipoCliente) { }
```

**No tiene campo para el área.** La averigua el servicio consultando dónde está el equipo ahora, y la congela. Si el llamante pudiera declararla, podría declarar una donde el equipo no está, y el registro histórico **nacería mintiendo** sobre dónde se prestó el servicio.

Una regla comprobada puede comprobarse mal. Una regla que no se puede expresar no puede violarse. Cuando exista la opción, **quitar el campo gana a validarlo** — y el sitio donde esto se ve es el `record` del comando y el `record` de la petición REST, que tampoco lo lleva.

### La regla 1 faltaba, y cómo se encontró

**Cerrada el 2026-09-13 con `0cf56c5`.** Lo que sigue se conserva porque el hallazgo vale más que el arreglo.

`requireEquipmentBelongsTo` —así se llamaba— recibía la unidad, pedía su área, comprobaba que **el área estuviera abierta**, y después preguntaba por el **cliente dueño** con `findOwningClient`. Lo que **nunca hacía** era comparar el `idSede` de esa área —que el agregado `ServiceArea` ya trae— contra el `idSede` de la orden.

La consecuencia concreta: **una orden del cliente A en la sede Norte admitía un equipo del cliente A que estaba en la sede Sur.** Pasaba las tres comprobaciones —activo, área abierta, mismo cliente— y entraba. La orden decía que el servicio era en Norte y el equipo estaba en otro sitio. **El mismo tipo de mentira histórica** que el módulo entero se diseñó para impedir, un nivel más abajo.

El arreglo salió barato como estaba previsto: el `ServiceArea` ya se cargaba en esa línea para mirar si estaba abierto, así que la sede venía en la mano y **la comprobación no cuesta ninguna consulta más**. El método pasa a llamarse `requireEquipmentInScopeOf` y recibe la orden entera, porque ahora mira dos de sus campos.

#### El orden de las guardas es una decisión, no un detalle

Al añadir la comprobación de sede apareció que **una de las dos podía quedar muerta**: un equipo de otro cliente está *necesariamente* en otra sede —si el área fuera de la sede de la orden, su cliente sería el de la sede, y la clave foránea compuesta garantiza que ése es el de la orden—, así que las dos negativas serían ciertas a la vez.

Se comprueba **el dueño antes que la sede**, y con ese orden las dos siguen siendo alcanzables:

| Caso | Qué responde |
|---|---|
| Equipo de otro cliente | «es del cliente X y la orden es del cliente Y» |
| Equipo del mismo cliente, otra sede | «está en la sede X y el mantenimiento se presta en la sede Y» |

Al revés, el primer caso daría el mensaje de sede —cierto pero menos informativo— y la comprobación de cliente no se alcanzaría nunca. Lo fija la prueba `elClienteSeCompruebaAntesQueLaSede`, con un `withMessageNotContaining`.

**La regla general que deja esto**: cuando una guarda nueva subsume a una vieja, la pregunta no es cuál borrar sino **en qué orden dejarlas para que cada una siga contestando su caso**. Borrar la subsumida pierde el mensaje bueno; dejarla detrás la mata en silencio.

#### Cómo apareció, que es lo reutilizable

**Contrastando esta nota contra el código**, no leyendo el servicio. Es literalmente lo que dice la disciplina del proyecto en `CONVENCIONES.md` —«los defectos aparecen al comparar»— funcionando sobre el propio wiki.

Lo que lo permitió: la lista de siete reglas se escribió en la tanda 1 **sin columna de estado**. Una lista así **se lee como inventario y no como pendiente**, y nadie la volvió a mirar entre que se escribió y que se dio el módulo por cerrado. La tabla de arriba, con su columna «Estado» y su columna «Dónde», existe para eso.

#### Y una prueba que fija un estado imposible

De paso apareció que `equipoDeOtroCliente` —anterior a este arreglo— monta un mundo que no puede existir: un área **en la sede de la orden** pero **de otro cliente**. Sigue en verde porque la guarda de cliente salta primero, pero lo que pincha no es alcanzable por el API. No se tocó; queda anotado.

### ~~El ingeniero puede tener dos tipos~~

~~`requireActiveEngineer` acepta que **cualquiera de los dos** tipos de la persona sea `ENGINEER`. El modelo permite `tipoPersona` y `segundoTipoPersona`, de modo que alguien que es a la vez ingeniero y encargado sigue pudiendo ejecutar un mantenimiento.~~ **Corregido el 2026-10-27**: era código muerto desde el principio —el `CHECK` del esquema solo admitía `MANAGER` como segundo tipo, así que el segundo tipo nunca podía ser `ENGINEER`— y se retiró con el segundo tipo en `V46`. `requireActiveEngineer` mira solo `tipoPersona`. Ver [[relacion-manager-persona]] y [[dominio-persona-identidad]].

### La persistencia concilia, no reemplaza

`WorkOrderPersistenceMapper.sincronizarEquipos` es la pieza con más lógica del módulo fuera del dominio, y no es un mapeo:

- El adaptador **lee la fila existente antes de guardar** y se la pasa al mapper. Construir una entidad nueva en cada guardado haría que Hibernate insertara duplicados del alcance.
- El equipo que ya no está en el agregado **queda inactivo, no desaparece**: la llave compuesta impide volver a insertarlo, y el historial de un equipo —en qué órdenes se le intervino— dejaría de ser cierto si se borrara.
- El que vuelve **reactiva su fila con el área que traiga el agregado**, que para un equipo readmitido es la de ese momento. Es la única forma de corregir un área congelada, y es coherente con que retirarlo y volver a añadirlo sea precisamente eso.
- `toDomain` **solo carga los equipos activos**: el agregado responde «sobre qué se trabaja en esta orden», y los retirados son historial.

## Tanda 4 — el API

`/v1/api/work-orders`, **nueve** operaciones — 2 de lectura, 6 de escritura y 1 de asignación, contadas sobre las anotaciones el 2026-09-13. **No hay operación de cambio general**: una orden no se «edita». Se le añaden o quitan equipos, se le asigna un ingeniero y avanza de estado; cada uno es un hecho distinto, con su ruta, su autoridad y su evento. Un `PATCH` sobre la orden entera los confundiría a todos.

| Operación | Ruta | Autoridad |
|---|---|---|
| Listar (filtros excluyentes) | `GET /` | `work-order.read` |
| Obtener | `GET /{id}` | `work-order.read` |
| Programar | `POST /` → 201 | `work-order.write` |
| Añadir equipo | `POST /{id}/equipments` → 201 | `work-order.write` |
| Retirar equipo | `DELETE /{id}/equipments/{idEquipoCliente}` | `work-order.write` |
| **Asignar ingeniero** | `PATCH /{id}/engineer/{idIngeniero}` | **`work-order.assign`** |
| Empezar · Ejecutar | `PATCH /{id}/start` · `/execute` | `work-order.write` |
| Cancelar | `DELETE /{id}` → 204 | `work-order.write` |

**Que asignar tenga autoridad propia es lo que permite que un coordinador reparta trabajo sin poder alterar lo que se va a hacer.** Sin esa separación, `work-order.write` lo cubriría todo y el permiso no significaría nada distinto. Ver [[modelo-de-permisos]].

Los **cuatro filtros del listado son mutuamente excluyentes** —cliente, sede, ingeniero, equipo— y pasar dos responde 400. Combinarlos exigiría un puerto por combinación, y la respuesta correcta a «¿y si quiero dos?» es una consulta nueva y explícita, no un producto cartesiano implícito.

**Y esa consulta nueva llegó el 2026-10-10, exactamente con esa forma**: la agenda del inicio
(`2abeebfa`). `?desde=&hasta=` devuelve las órdenes cuya `f_fecha_mantenimiento` cae en el periodo,
**los dos días incluidos y ordenadas por fecha**, y es **el único filtro que se combina con otro**, el
ingeniero —«solo mis órdenes»—. Con cliente, sede o equipo responde 400. El servicio rechaza un periodo
al revés o incompleto sin consultar, y acota como `findByEngineer`: el periodo no es de ningún cliente,
así que se recorta el resultado y no se delega. En el puerto de salida es **un método con dos nulos**
—ingeniero nulo es «de cualquiera», clientes nulos es «sin acotar» y vacíos es «de ninguno»— que el
adaptador reparte entre cuatro derivaciones, porque `:x is null` con un UUID nulo no le dice a
PostgreSQL de qué tipo es. **Una mutación sobrevivió**: una guarda para la lista vacía de clientes no
cambiaba nada —Hibernate ya traduce el `IN` vacío a «ninguna fila»— y su comentario daba una razón
falsa. Se quitó; la prueba que fija el comportamiento se quedó.

### El catálogo distingue tres cosas que un solo código confundiría

Ocho códigos, `ERR_WORK_ORDER_001` a `008`. Lo que merece quedar es el reparto, no la lista:

- **404 con código propio por cada referencia externa** —cliente, sede, área, equipo, persona—. El advice de este módulo maneja las excepciones de los cuatro módulos que consulta: llegan por su controlador y de otro modo escaparían como un 500. Es el hueco que se descubrió en la tanda del traslado por no declarar una de ellas. Ver [[patron-catalogo-errores-por-contexto]].
- **409 para el conflicto de estado**, separado del 400 de datos inválidos. Los datos recibidos son válidos y no falta ninguno; lo que choca es el momento — arrancar una orden ya ejecutada, tocar el alcance de una cancelada. Compartir el código de «datos inválidos» impediría al llamante distinguir **«lo has escrito mal»** de **«ahora no se puede»**.
- **400 para las reglas** del agregado y del servicio, que llegan como `IllegalArgumentException`.

Ese 409 es nuevo en el proyecto: los cuatro módulos anteriores no tenían un estado que pudiera chocar.

### La centinela se rompió como estaba previsto

`RestAuthorizationCoverageTest.lasAutoridadesDeWorkOrderSiguenSinModulo` afirmaba que ninguna autoridad `work-order.*` protegía nada. **Falló con el primer controlador del módulo, que es exactamente lo que se le pedía**, y se retiró en el mismo commit junto con el `filter(a -> !a.startsWith("work-order."))` de `ningunaAutoridadSobra`.

La sustituyen dos pruebas: que las tres autoridades protegen ya sus endpoints, y que **`assign` es la única operación que exige `work-order.assign`** — porque si mañana otra la exige, esa separación de permisos deja de existir en silencio.

El patrón de omisión consciente funcionó de punta a punta: se anotó cuándo se rompería, se rompió entonces, y el aviso estaba escrito en `CONVENCIONES.md` y en esta nota. Es el segundo caso del proyecto, tras la centinela de `equipo_cliente` de [[migracion-equipment-hallazgos]].

## La verificación

Todas las cifras son el **número de elementos `<testcase>` de los XML de Surefire**, medidas con `rm -rf target/surefire-reports` **antes** de cada corrida — sin eso se suman informes de ramas anteriores, ver [[stack-spring-boot-4-particularidades]].

| Punto | Pruebas | Clases | Lo que añade |
|---|---|---|---|
| `43de295` (antes del módulo) | 509 | 42 | — |
| `24e7640` (tanda 1) | 541 | 43 | `WorkOrderSchemaTest`: 23 métodos, **32** ejecuciones |
| `main` `97ef74f` (tanda 2) | **580** | 44 | `WorkOrderTest`: **39** |
| `dd625a1` (tanda 3) | 597 ᵈ | 45 | `WorkOrderServiceTest`: **17** ᵈ |
| `ceadba1` (tanda 4) | **612** | 46 | `WorkOrderRestAdapterTest`: **14**, más el neto +1 del centinela sustituido por dos |
| `0cf56c5` (la regla 1) | **614** | 46 | Las dos pruebas de la regla que faltaba |
| `b9563a9` (todo mergeado) | **614** | 46 | Remedido tras los tres merges: el mismo código, la misma cifra |
| `af38d2a` (la persistencia) | **624** | 47 | `WorkOrderPersistenceAdapterTest`: **10**, y un defecto encontrado |

Para `main` y `ceadba1`, las otras dos fuentes de conteo: el atributo `tests=` da **578** y **609**, y los `.txt` **418** y **433**. Los `.txt` **no se movieron entre `24e7640` y `main`** —418 y 418— pese a las 39 pruebas de `WorkOrderTest`, porque esa clase tiene 13 clases `@Nested` y ninguna prueba suelta: esa fuente las ignora por completo. Y el desajuste con el atributo pasa de 2 a 3 porque **`ordenInexistente` aparece en dos `@Nested` de `WorkOrderServiceTest`**, el segundo caso del proyecto tras `CatalogAggregatesTest`. Ver [[stack-spring-boot-4-particularidades]].

Cero fallos, cero errores, cero omitidas en todas.

**Las marcadas con ᵈ son derivadas, no medidas**, y conviene decirlo: se corrieron `24e7640`, `main` y `ceadba1`; el punto intermedio sale de restar. 580 + 17 + 14 + 1 = 612 cuadra exactamente con lo medido, y ese +1 es el centinela que se fue sustituido por dos pruebas. Una suma que no cuadre con una medición es una cifra inventada — este wiki ya tuvo una.

### Las pruebas que más valen

- `ordenConSedeDeOtroClienteFalla` (esquema) — arma dos clientes con sede propia e inserta una orden con el cliente A y la sede de B. Convierte «una orden pertenece a un solo cliente» en algo comprobado por el motor.
- `trasladarElEquipoNoReescribeElAreaCongelada` (esquema) — inserta una fila del puente, **traslada el equipo después**, y comprueba dos cosas a la vez: que el traslado **no falla**, y que el área guardada **sigue siendo la vieja**. Si algún día alguien añade la clave foránea compuesta que «falta», **esta prueba se pone roja y explica por qué no debe estar**. Ver [[congelar-una-referencia-historica]].
- `elAreaNoViajaEnLaPeticion` (REST) — no ejerce una petición: comprueba por reflexión que `WorkOrderEquipmentRequest` tiene **un solo componente**. Es la forma de fijar una regla que consiste en una **ausencia**; una prueba de comportamiento no puede ejercer un campo que no existe.

### Dos verificaciones por mutación

El verde no prueba que una regla se ejerza. Antes de cerrar la tanda 4 se rompió la producción a propósito para ver si algo se quejaba:

| Mutación | Señal |
|---|---|
| `pathsToMatch` → `/workorders/**` | `recursoDocumentado` falla |
| `if (filtros > 1)` → `> 99` | `filtrosExcluyentes` falla |
| Anular la comprobación de sede | `equipoDeOtraSedeDelMismoCliente` falla, **y solo ésa** |
| Intercambiar las guardas de cliente y sede | `elClienteSeCompruebaAntesQueLaSede` falla, y Mockito estricto marca además `findOwningClient` como estubado que sobra |

Producción restaurada en ambos casos. La primera importa especialmente porque el fallo que imita —un grupo de OpenAPI que no casa con ninguna ruta— **no da ningún error**: deja el recurso fuera de Swagger en silencio, y pasó cuatro veces en este proyecto antes de que hubiera pruebas. Ver [[openapi-swagger]].

### Un detalle de método que se repite y conviene copiar

Los valores inválidos de los `CHECK` en `WorkOrderSchemaTest` son **cortos a propósito**. Las tres columnas están dimensionadas justas —`varchar(10)` para `TRIMESTRAL`, `varchar(11)` para `CALIBRACION`, `varchar(12)` para `EN_EJECUCION`—, así que un valor inválido más largo fallaría **por longitud y no por el `CHECK`**, dejando la prueba en verde afirmando algo que no ocurrió. Es una prueba que pasa por el motivo equivocado, primo hermano de la que pasa en vacío de [[regla-traslado-mismo-cliente]].

### La persistencia, y el defecto que apareció al probarla

**Cubierta el 2026-09-13** con `WorkOrderPersistenceAdapterTest`: **10 pruebas** contra un PostgreSQL real. Hasta ese día `grep` sobre `src/test` no devolvía **ni una** mención de `WorkOrderPersistenceAdapter`, `WorkOrderPersistenceMapper` ni `WorkOrderRepository`.

#### El defecto lo destapó la primera llamada directa

La primera ejecución no falló por una aserción sino con **`LazyInitializationException`**: `WorkOrderPersistenceAdapter` **no llevaba `@Transactional`**, y el mapper recorre el alcance, que es una colección perezosa con `open-in-view` desactivado.

**No se veía desde el API** porque `WorkOrderService` siempre abre transacción, así que la falta era invisible mientras nadie llamara al adaptador por su cuenta — y nadie lo hacía, porque no había pruebas. Lo llevan ya los adaptadores de `client` y de `person`, **los otros dos con colecciones propias**; de los tres, éste era el único sin él. Corregido en producción, no rodeado en la prueba: envolver la prueba en una transacción habría descrito el defecto en vez de detectarlo.

**La forma general**: un adaptador que mapea una colección perezosa **necesita su propia transacción**, y el día que no la tiene el fallo no aparece hasta que alguien lo llama fuera de un servicio. Es una dependencia sobre el llamante que el tipo no declara.

#### Qué comprueban las diez

Lo que aportan no es el ida y vuelta —eso lo garantizaría casi cualquier mapeo— sino la **conciliación del alcance**, que es donde vive la lógica:

- **Retirar un equipo deja su fila inactiva, no la borra**, comprobado con `SELECT` sobre `orden_trabajo_equipo`: la fila sigue ahí con `b_estado_activo = false`.
- **Readmitirlo reactiva esa misma fila con el área nueva**, y sigue habiendo **una sola**. Es la única forma de corregir un área congelada.
- **`toDomain` no vuelve a cargar lo retirado**: la fila está, el agregado no la trae.
- **Guardar dos veces no duplica el alcance**, que es exactamente para lo que el adaptador lee la fila existente antes de guardar.
- **Un traslado del equipo no reescribe el área que la orden congeló**, comprobado ahora **desde el lado de la orden** — la prueba de esquema ya lo miraba desde el otro.
- **`findByEquipment` no devuelve la orden de la que el equipo salió**, que es lo que justifica su `@Query` escrito a mano.

**Las comprobaciones van contra la tabla con SQL directo a propósito.** Preguntarle al agregado si el equipo está lo contestaría el mapper, que es la pieza bajo prueba.

#### Verificadas por mutación

| Mutación | Qué se puso en rojo |
|---|---|
| El adaptador deja de leer la fila existente | Las tres de retirada y la de consulta por equipo |
| El `@Query` deja de filtrar por `estadoActivo` | `buscarPorEquipoIgnoraLoRetirado`, **solo ésa** |
| `sincronizarEquipos` no desactiva la fila que salió | Las tres de retirada |
| El equipo readmitido no toma el área nueva | `readmitirloReactivaConElAreaNueva`, **solo ésa** |

#### Lo que sigue sin cubrir en el proyecto

`equipment` **tampoco tiene** pruebas de su persistencia salvo `ClientEquipmentRelocationPersistenceTest`. La ausencia que este módulo acaba de cerrar sigue viva en el vecino. Anotado en [[deuda-tecnica-y-riesgos]].

## La primera versión funcional (2026-10-14 a 2026-10-16)

Dos tandas del plan de [[hoja-de-ruta-producto]] tocan este módulo:

| Tanda | Commits | Qué trae |
|---|---|---|
| Ejecutar exige reportes cerrados | `dff120af` · `32673020` | La regla, su puerto y el botón que dice qué falta |
| El listado rediseñado | `c005aca7` · `da7d7ded` | Filtros, recuentos y el avance de los reportes de cada orden |

### Empezar sin ingeniero o sin equipos dice qué falta (2026-10-26)

Empezar una orden exige ingeniero y al menos un equipo, y las dos negativas **compartían el 409 de
estado**, `ERR_WORK_ORDER_003`. La pantalla lo traducía como «una orden se inicia estando creada»… a
quien acababa de pulsar «Iniciar trabajo» en una orden creada sin ingeniero: cierto y sin utilidad. Lo
reportó el usuario probando. Ahora tienen excepción y código propios —`ERR_WORK_ORDER_010` sin
ingeniero, `ERR_WORK_ORDER_011` sin equipos—, como ya tenía los reportes abiertos con el 009, y la
pantalla dice qué asignar. Las dos excepciones heredan de `IllegalStateException`: siguen siendo un
conflicto de estado, y el advice elige el manejador más específico.

### Una orden no se ejecuta con reportes abiertos

Decidido por el usuario el 2026-10-14. «Ejecutada» quería decir que alguien pulsó un botón; ahora
quiere decir que **cada equipo del alcance tiene su reporte vivo cerrado**. Un borrador, un equipo sin
reporte o un cerrado que después se retiró cuentan como pendientes, y el 409 —`ERR_WORK_ORDER_009`— dice
cuántos.

**La regla vive aquí y el dato allí**, y eso obligó a invertir una dependencia. `report` depende de
`work-order` desde el principio —un reporte cuelga de una orden—, así que este módulo **no puede**
preguntarle nada a `report` sin cerrar un ciclo. Declara `WorkOrderReportsPort` —«qué equipos de esta
orden tienen su reporte cerrado»— y `report` lo implementa con `WorkOrderReportsAdapter`. Es la misma
forma que la hoja de vida usa al revés. La prueba del servicio usa un doble del puerto; la que dice que
el adaptador cuenta bien es `WorkOrderExecutionIntegrationTest`, contra la base real.

**Solo se comprueba al pasar de `EN_EJECUCION` a `EJECUTADA` en una orden activa**: en cualquier otro
caso el agregado ya rechaza el paso, y preguntar antes por los reportes daría un mensaje equivocado.

En la ficha, **el botón se desactiva** mientras falte algún reporte y dice cuántos, con
`aria-describedby`: ofrecerlo y responder 409 sería ofrecer algo que no existe.

### El listado, rehecho

Sobre la maqueta «A-Órdenes», aprobada el 2026-10-16. **Abre en «Por hacer»** —creadas y en
ejecución—, de la más próxima a la más lejana, que es la pregunta con la que se llega; lo hecho va de
lo más reciente hacia atrás. Cada fila dice **cuánto falta para ejecutarla** —«3 de 5 cerrados»—, que es
la misma cuenta que la regla de arriba, y **quién la hace**, con «Sin asignar» en negrita.

**El avance no lo calcula este módulo**: lo compila `report` en una consulta para todas las órdenes,
`GET /reports/progress`. Pedir los reportes orden por orden eran N consultas para pintar una tabla. Ver
[[dominio-reporte-servicio]].

**Los filtros son del frontend, y no contradicen la regla del API de más abajo** —«los cuatro filtros
del listado son mutuamente excluyentes»—: la pantalla pide la lista entera una vez y combina cliente,
ingeniero, estado y búsqueda sobre ella. La combinación en servidor sigue sin existir, y hará falta el
día que la lista no quepa en una página.

**Dos ingenieros con el mismo nombre llevan la cédula en el filtro.** Lo enseñó la base de desarrollo,
que tiene dos «Alan Turing» —uno retirado— y ofrecía dos opciones idénticas.

## La orden se congela al ejecutarse (2026-10-28, `V49`)

Decidido por el usuario con el análisis del esquema. **Mientras la orden vive se lee en vivo; al
ejecutarla se compone un documento** —cabecera, cliente, sede con su dirección, ingeniero y cada equipo
con su área, tipo, marca, modelo, serie, hoja de vida y el número de su reporte— y desde entonces la ficha
se lee de él. Es lo que `V37` hizo con el informe de cada reporte, llevado a la orden, y es lo que permite
que `V50` quite el puente: el área congelada en `orden_trabajo_equipo` ya no tiene que proteger nada.

**Lo compone `WorkOrderDocumentComposer`** en el servicio, solo cuando ejecutar es posible: a una orden que
no se puede ejecutar el agregado le dice por qué, sin leer seis módulos para nada. El agregado no se
ejecuta sin documento, y el esquema lo exige a toda ejecutada.

**Y tiene un gemelo en SQL**: `V49` congeló las órdenes que ya estaban ejecutadas —con el área del puente,
que aún existe, y marcadas como tardías, sin fecha de ejecución—. Los dos escriben la misma forma, y
`WorkOrderFrozenDocumentTest` **ejecutaba la sentencia de la propia migración**, leída del archivo, y la
comparaba con lo que compone Java. (Desde `V50`, que quitó el puente que esa sentencia lee, **aplica la
migración de verdad**: siembra los mismos datos con los mismos identificadores en la base principal, donde
Java ejecuta la orden, y en un esquema aparte migrado hasta `V48`, donde corre `V49`; y compara.) Los datos de la prueba están elegidos para que cada diferencia conocida
salte: un área con tilde —por bytes va después de la «Z», por el idioma antes, y por eso los dos ordenan
por bytes—, espacios en la dirección y un segundo nombre en blanco. Cinco mutaciones —quitar el orden,
ordenar por idioma, otra dirección, el SQL sin recortar, el área de hoy en vez de la del puente— mueren.

**Lo único que la ficha sigue leyendo en vivo es el estado de cada reporte**, porque un reporte cerrado se
puede sustituir con la orden ya ejecutada (decidido por el usuario ese mismo día): el documento conserva
el número de entonces, y la ficha dice «Su reporte se sustituyó después de ejecutarla».

En desarrollo, una de las dos ejecutadas quedó con la lista de equipos vacía, y es fiel: se ejecutó sin
ningún equipo en el puente, antes de que ejecutar exigiera los reportes cerrados.

## Sin tabla puente (2026-10-28, `V50`)

Propuesto por el usuario con el análisis del esquema: `orden_trabajo_equipo` y `reporte_servicio` guardaban
el mismo hecho —«este equipo está en esta orden»— y podían contradecirse; en desarrollo, cinco equipos
estaban en una orden sin reporte. Desde `V50` **un equipo está en una orden si y solo si tiene en ella un
reporte activo**, y el agregado ya no guarda equipos: `SelectedEquipment` y los dos eventos de equipos —sin
consumidor, como los otros cinco— salieron con la tabla.

| Antes | Desde `V50` |
|---|---|
| Añadir un equipo era una fila del puente con su área | Es **abrir su borrador**, con los pasos del protocolo si es preventivo, aunque la orden esté creada |
| Un reporte se abría aparte, con la orden empezada | **No se abre**: nace al añadir el equipo. Lo que espera a que la orden empiece es **escribir** en él |
| Quitar un equipo apagaba su fila | Es **retirar su borrador**; uno con el reporte cerrado no sale |
| Corregir un cerrado era retirarlo y abrir otro | Es **«Sustituir»**, un solo paso: sin el puente, en dos el equipo quedaba fuera de la orden entre uno y otro |
| Ejecutar contaba los equipos del puente sin reporte cerrado | Cuenta los reportes activos en borrador |
| El área de cada equipo la congelaba el puente | Es la de hoy: **mientras la orden no se ejecuta, sus equipos no se trasladan**. Al ejecutarla, su documento la guarda |

**Las cuatro reglas las aceptó el usuario** y están en `Documentation/DatabaseDesign/analisis-2026-10-27.md`,
con las dos decisiones del 2026-10-28: un botón «Sustituir», y que se pueda sustituir con la orden ya
ejecutada sin que su documento cambie.

**Dos inversiones de dependencias más.** `WorkOrderReportsPort`, que ya existía para la regla de ejecutar,
pasó de contestar preguntas a abrir y retirar borradores y a decir qué equipos tiene cada orden —una
consulta para todo un listado—. Y `equipment` declara `WorkOrderAttendancePort` para el traslado, que
contesta `report` con una consulta a su propia tabla cruzada con `orden_trabajo`: preguntárselo al servicio
de órdenes cerraría un ciclo entre beans, porque ese servicio depende de `equipment`. Por la misma razón el
borrador lo abre `ServiceReportDrafts` y no el servicio de reportes, que depende del de órdenes.

**La respuesta de una orden cambió**: cada equipo lleva su reporte en vez de su área. El área la da el
listado de equipos, y la de una orden ejecutada, su documento.

**El relleno**: cada equipo del puente sin reporte activo recibió su borrador —ninguno en una orden
ejecutada, que ya está congelada, y sí en una cancelada, para que siga diciendo qué equipos tenía—, y el
borrador de un equipo que ya se había sacado de la orden se retiró, mientras su cerrado se conserva. Lo
prueba `WorkOrderWithoutBridgeMigrationTest`, con un caso por regla.

## La aprobación del supervisor (2026-11-01, `V54`)

Una orden ejecutada la aprueba **un supervisor de su cliente**, y eso es lo que permite facturarla. **Desde
`V63` (2026-12-03), el de la orden y solo él**: ver más abajo.
Decidido por el usuario: quien recibe el equipo en sitio no es siempre quien revisa y aprueba el trabajo.

- **Un agregado aparte**, `WorkOrderApproval`, y no un estado de la orden: se retira —sustituir un reporte
  de una orden aprobada la retira, porque se aprobó un documento que ya no es el mismo— y la retirada queda
  como historial, mientras la orden sigue ejecutada. Una sola vigente por orden, con índice único parcial.
- **Dos formas, dos operaciones**: `POST /work-orders/{id}/approval` en sitio, con la firma dibujada en la
  sesión del ingeniero o del administrador —nunca se estampa la guardada desde la sesión de otro—, y
  `POST /work-orders/{id}/approval/mine` desde la cuenta del supervisor, con su firma guardada. Quien llama
  sale siempre del token. `GET /work-orders/pending-approval` lista lo que falta por aprobar al alcance de
  quien pregunta: a un supervisor, lo de sus clientes.
- **Reglas del servicio**: la orden ejecutada y activa —ejecutar no exige aprobar—, quien aprueba es un
  supervisor activo de ese cliente en ese momento —tipo `SUPERVISOR` y nombrado—, y no hay otra vigente.
  Solo aprobar, sin rechazar, en esta versión.
- **Autoridad propia, `work-order.approve`**, que tienen los tres grupos: el supervisor aprueba sin poder
  escribir la orden, y el ingeniero registra la aprobación en sitio.
- **Lo que destapó la prueba de extremo a extremo**: aprobar en la sesión del SuperUsuario, que no tiene
  ficha, fallaba con un 500. La consulta de la persona lanzaba dentro de la transacción y, aunque se
  capturara, la dejaba marcada para deshacerse. `PersonCommunicationPort.exists` pregunta sin lanzar.

### Las pantallas y los documentos (2026-11-02)

- **La ficha de una orden ejecutada tiene un bloque «Aprobación»**: «Por aprobar» o «Lista para
  facturar», con quién aprobó, su cargo, la forma y el día. Si la sesión es de un supervisor del cliente,
  un botón aprueba con su firma guardada; si no, se elige al supervisor y se dibuja su firma. **«También
  firma el recibido»** usa la misma firma para los reportes que aún no la tengan, como persona registrada
  (`V55`) y con alcance `ORDEN`. Son dos llamadas sin transacción: si la segunda falla, la orden queda
  aprobada y el recibido se firma después desde cada reporte.
- **«Órdenes por aprobar» es un filtro del listado y no una página**, decidido al construirlo: la página
  habría sido el mismo listado con otro filtro. Lo ve quien tiene `work-order.approve`, y en la columna de
  estado cada ejecutada dice «Por aprobar» o «Aprobada». La lista de pendientes la da el servidor en una
  consulta, ya acotada al alcance; **si no se pudo consultar, no se da ninguna por aprobada**.
- **La firma de quien aprobó va en el informe, el resumen y el cronograma** y **no se congela**: llega
  después de cerrar los reportes (`V51`) y de ejecutar la orden (`V49`), así que se lee de
  `aprobacion_orden` al componer cada documento, como la firma de quien recibe. Sin aprobación, la línea
  queda para firmar a mano; sustituir un reporte la retira y la línea vuelve a quedar en blanco.

## El supervisor de la orden (2026-12-03, `V63`)

**Una orden tiene un solo supervisor del cliente**, decidido por el usuario: la ficha de la orden, la del
reporte y el informe enseñaban a todos los del cliente. Desde `V63` la orden guarda el suyo,
`orden_trabajo.k_id_supervisor`, y **solo él la aprueba**.

- **Al programar**: con un supervisor vigente —nombrado, activo y de tipo `SUPERVISOR`— se pone solo; con
  varios hay que escoger, y el servidor no toma uno por su cuenta; sin ninguno queda vacío.
- **Se cambia** con `PATCH /work-orders/{id}/supervisor/{idSupervisor}` (`work-order.write`) mientras la
  orden no esté ejecutada. **Una ejecutada sin supervisor lo recibe una vez**, para poder aprobarla; una
  que ya lo tiene lo conserva, porque sus informes ya lo imprimieron. Lo decide el agregado,
  `WorkOrder.entrustTo`, que emite `work-order.supervisor-entrusted`.
- **Sin supervisor no se empieza** si el cliente tiene a quién poner: los informes que se cierren en la
  visita lo imprimen. Código propio, `ERR_WORK_ORDER_016`, que también sale al aprobar una orden sin él.
- **Aprobar**: primero que la orden tenga supervisor, luego que sea quien aprueba
  (`ERR_WORK_ORDER_015` si es otro supervisor del mismo cliente) y al final que siga supervisando
  (`ERR_WORK_ORDER_012`). «Por aprobar» de un supervisor trae solo las suyas; la casa ve todas.
- **El informe** pone en `cliente.responsables` del documento del reporte solo al de la orden, o a ninguno;
  la forma del documento no cambió y lo congelado antes no se tocó. La hoja de vida del equipo sigue
  nombrando a todos los del cliente: es del equipo, no de una orden.
- **La carga de datos** admite `supervisor` en cada orden, uno de los supervisores de su cliente —si no, la
  rechaza en ese campo—. El conversor de la migración lo saca del «SUPERVISOR RESPONSABLE» de cada Excel; si los
  informes de una orden nombran a varios —22 órdenes—, va el que más firma.
- **Las pantallas**: la ficha de la orden dice «Supervisor del cliente», en singular, con «Cambiar de
  supervisor» o «Escoger el supervisor»; el bloque de aprobación ya no pregunta quién firma; el alta
  pregunta solo si el cliente tiene varios. Quién recibe al final se sigue escogiendo entre todos (`V55`).

## La firma de quien recibe se da desde la ficha de la orden (2026-12-16, sin migración)

Mergeado el 2026-12-16 por `abddda1e` y `720edd3b`; decidido por el usuario el 2026-12-15. El servidor y sus reglas, en [[dominio-reporte-servicio]]; las decisiones y las cifras de QA, en
[[decisiones-tecnicas-malphasos]]. **Solo se firma un reporte finalizado**: el área, cuando todos sus reportes lo están, y la orden, cuando lo están todos. **Esto corrige** que quien recibe pudiera firmar
«antes o después de cerrar» desde cada reporte.

- **La franja «Firma de quien recibe»** de la ficha dice cuántos reportes van firmados, qué falta y «Firmar orden (n)»; sin nada por firmar dice «✓ 8 de 8» y no hay botón. **Cada área** dice cuántos faltan por
  firmar o por cerrar y trae su botón, o «✓ Área firmada»; **cada fila** de equipo, su estado, «Firmar» y «Ver».
- **Los tres botones abren la misma ventana** (`VentanaDeFirma`): los reportes que se firman, quién recibe —un supervisor del cliente u otra persona, con nombre, cédula y cargo, y solo el nombre obligatorio, sin
  crear una persona— y el lienzo. La ventana manda `idsReportes`, y el servidor firma exactamente esos.
- **No ofrece firmar** una orden anulada ni una cuenta sin `report.write`; el grupo «Área no disponible» no ofrece «Firmar el área»; si al recargar faltan reportes por cerrar, la ventana apaga el botón y lo dice;
  con una petición en curso, Escape, la equis y Cancelar no cierran las dos ventanas. «También firma el recibido», en la aprobación, sigue igual: la orden ejecutada tiene todo cerrado; solo se ofrece con reportes
  cerrados, y no si hay un reporte sustituido en borrador (se dice por qué).
- **Botones de la ficha**: con icono y sin borde; «Firmar» y «Descargar informes (ZIP)» con fondo gris claro (`boton-suave`), «Ver» sin fondo (`boton-plano`) y «Firmar el área», «Firmar orden» y «Marcar como
  ejecutada» en rojo cuando se pueden usar (`boton-fuerte`). **Un botón apagado no lleva fondo ni borde**: solo el icono y el texto en gris. En un teléfono, los de área y de orden a todo el ancho y la ventana casi a
  pantalla completa, con las acciones al pie; 44 px de alto, nombre accesible con el equipo o el área y el motivo del apagado por `aria-describedby`. Ver [[sistema-de-diseno-malphasos]].
- **Aceptado**: en una orden ejecutada la pantalla agrupa por el **área congelada** y un equipo pudo trasladarse después; si hoy está en un área con un reporte sustituido en borrador, el servidor responde 409 al
  firmar el área y la pantalla sigue ofreciendo el botón, con el motivo a la vista. Fila de deuda en [[deuda-tecnica-y-riesgos]].

## Lo que falta

**El módulo no tiene ya nada sin cubrir.** Lo que queda es de fuera:

1. **El consumidor de los eventos**, que sigue sin aparecer. Se esperaba que fuera el reporte de servicio; se construyó el 2026-09-27 y **no los escucha**. Los siete se emiten y nadie los recoge.
2. ~~**El formulario**, que es lo que cierra los cuatro RF que siguen abiertos.~~ **Construido el 2026-09-27**: cierra tres, y RF-04 queda como desviación consciente.

~~La regla 1~~ y ~~las pruebas de persistencia~~ — **cerradas las dos el 2026-09-13**, ver arriba.

## Notas relacionadas

[[congelar-una-referencia-historica]] · [[hoja-de-ruta-producto]] · [[decisiones-tecnicas-malphasos]] · [[regla-traslado-mismo-cliente]] · [[dominio-equipo-mantenimiento]] · [[dominio-cliente]] · [[dominio-reporte-servicio]] · [[dominio-reportes]] · [[esquema-bd-v4]] · [[reglas-de-negocio-en-el-esquema]] · [[patron-soft-delete]] · [[modelo-de-permisos]] · [[deuda-tecnica-y-riesgos]] · [[stack-spring-boot-4-particularidades]] · [[openapi-swagger]] · [[evolucion-arquitectonica-crud-a-cqrs]] · [[aggregate-root-pattern]] · [[eventos-de-dominio]] · [[patron-event-dispatcher-dual]] · [[patron-catalogo-errores-por-contexto]] · [[traduccion-de-fallos-de-adaptadores]] · [[relacion-manager-persona]] · [[migracion-equipment-hallazgos]]

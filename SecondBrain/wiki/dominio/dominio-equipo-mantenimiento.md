---
name: dominio-equipo-mantenimiento
description: equipment_hexagon — Equipment, EquipmentType, Brand, Manufacturer, Model, TechnicalVerification, MetrologicalData. El corazón del negocio de mantenimiento preventivo y la referencia arquitectónica principal
tags: [dominio, backend, mantenimiento-preventivo, nucleo-malphasos, "reusable:alta", "describe:ambos"]
source: Backend/sigma-bb/src/main/java/.../equipment_hexagon/
updated: 2026-12-20
---

# Dominio Equipo y Mantenimiento Preventivo (`equipment_hexagon`)

**Este es el hexágono más importante de todo el wiki para MalphasOS** — es el motor de dominio de mantenimientos preventivos, y a la vez la mejor referencia arquitectónica del repo (Generación 2 completa, ver [[evolucion-arquitectonica-crud-a-cqrs]]).

> **Migrado el 2026-09-02, en primera tanda.** El catálogo y el inventario —`Manufacturer`, `Brand`, `EquipmentType`, `Equipment`, `Model` y `ClientEquipment`— están completos en MalphasOS de esquema a REST. **`TechnicalVerification` y `MetrologicalData` no**: son la segunda tanda y lo único del backend que queda por construir.
>
> Se **reconstruyó, no se portó**, y siete defectos de esta parte del original quedaron corregidos por el camino. Lo que esta nota describe es el original; lo que MalphasOS hace de verdad está en [[migracion-equipment-hallazgos]]. **Donde las dos difieran, manda esa nota.**
>
> **Ampliación del 2026-09-09**: el traslado de una unidad ya no puede cruzar de cliente. Esta línea añadía que la regla **estaba construida sin verificar**; lo estuvo hasta el **2026-09-10**, cuando entraron 13 pruebas en `43de295` — corregido el 2026-09-12. Antes de tocar `ClientEquipmentService`, leer [[regla-traslado-mismo-cliente]].

> **Y desde el 2026-12-18 (por la tarde) los equipos se trasladan de varios en varios**: `PATCH /v1/api/client-equipments/service-area/{idAreaServicio}` con `equipment.assign` (administradores e ingenieros),
> hasta 500 equipos, y la respuesta es **equipo por equipo** —`trasladados` y `rechazados`, cada uno con el `ERR_EQUIPMENT_006`, `010` o `021` que tendría su traslado solo—. Un rechazado no impide a los demás
> (un equipo en una orden sin ejecutar no puede quedarse a vaciar un área), y `relocate` y `relocateMany` comparten las guardas. Existe para poder cerrar un área con equipos: ver [[regla-traslado-mismo-cliente]]
> y [[dominio-cliente]]. `equipment` implementa además `ServiceAreaEquipmentPort`, que `client` declara. Sin migración. Ver [[decisiones-tecnicas-malphasos]].

## Modelo de dominio y relaciones

```
Manufacturer (name, countryId) ──┐
                                  ├──> Model (invima, manufacturerId, equipmentId)
Equipment (equipmentTypeId, brandId) ──┘
   ├──> EquipmentType (relación por id)
   └──> Brand (relación por id)

EquipmentType (nombre, definición técnica, recomendaciones de cuidado,
               voltaje, amperaje, tecnología predominante, verifiable, unitMaintenanceValue)
   ├── List<MetrologicalData>  (value: BigDecimal, type: String) — value object embebido
   └── Set<UUID> technicalVerification — relación M:N gestionada dentro del propio agregado

TechnicalVerification (description, verificationType) — agregado independiente
TechnicalVerificationEquipment — NO es entidad ni agregado; DTO de transporte para eventos/respuestas
```

Todas las relaciones entre agregados son **por UUID**, no referencias de objeto persistidas — DDD con agregados desacoplados. `EquipmentQueryService.attachRelations()` hace el "join" en memoria para hidratar `equipment.equipmentType`/`equipment.brand` solo en el lado de lectura.

## `TechnicalVerification` y `MetrologicalData` — el núcleo real del mantenimiento preventivo

- **`MetrologicalData`**: value object embebido en `EquipmentType` — parámetros metrológicos esperados/normativos para un tipo de equipo (rangos, unidades de medida a verificar).
- **`TechnicalVerification`**: catálogo independiente de tipos de verificación técnica (ej. "calibración eléctrica", "prueba de fuga"), reutilizable entre varios `EquipmentType` vía `Set<UUID>`.
- Un `EquipmentType` define qué verificaciones técnicas y qué datos metrológicos aplican; cada `Equipment` concreto hereda ese perfil de mantenimiento a través de su tipo. `unitMaintenanceValue` y `verifiable` sugieren costeo y flag de aplicabilidad de mantenimiento.

Esto conecta directamente con las tablas `orden_trabajo`, `reporte_servicio`, `protocolo_mantenimiento`, `verificacion_ingreso`, `verificacion_metrologica` en [[esquema-bd-v4]] — el ciclo completo de una orden de trabajo de mantenimiento.

## Patrón CQRS por commands — ver detalle en [[patron-cqrs-commands]]

Aplicado de forma no uniforme: `Equipment`/`Brand`/`Manufacturer`/`Model`/`EquipmentType` separan puertos read/write; `TechnicalVerificationService` usa un solo puerto pero igual usa Commands para escritura.

## Eventos de dominio por entidad

Cada agregado hereda `AggregateRoot` ([[aggregate-root-pattern]]) y registra eventos tipados por operación (`XCreatedEvent`/`XUpdatedEvent`/`XDeletedEvent`). Caso especial: `EquipmentType` también emite eventos de sub-colección (`MetrologicalDataCreated/Updated/DeletedEvent`, `TechnicalVerificationEquipmentCreated/Updated/DeletedEvent`) cuando se añaden/quitan datos metrológicos o verificaciones asociadas, con validación de duplicados vía `DomainException` pura (sin dependencia de Spring). Ver despacho completo en [[eventos-de-dominio]].

`EquipmentReportProviderAdapter` (en `infrastructure/input/listeners`, pese al nombre de carpeta) no es un listener reactivo real — funciona como agregador síncrono bajo demanda: dado un `modelId`, consulta en cascada `model → equipment → equipmentType → brand → manufacturer` y arma un DTO combinado para [[dominio-reportes]].

## Rutas REST expuestas

```
/v1/api/equipment            GET, GET/{id}, POST, PUT/{id}, PATCH/{id}, DELETE/{id}
/v1/api/manufacturers         GET, GET/{id}, POST, PUT/{id}, PATCH/{id}, DELETE/{id}
/v1/api/brands                GET, GET/{id}, POST, PUT/{id}, PATCH/{id}, DELETE/{id}
/v1/api/models                GET, GET/{id}, POST, PUT/{id}, PATCH/{id}, DELETE/{id}
/v1/api/equipment-types        GET, GET/{id}, POST, PUT/{id}, PATCH/{id}, DELETE/{id}
  /{id}/metrological-data          POST, DELETE, PUT (+ batch)
  /{id}/technical-verification     POST, DELETE, PUT (+ batch)
/v1/api/technical-verifications  GET, GET/{id}, POST, PUT/{id}, PATCH/{id}, DELETE/{id}
```

## La cadena del catálogo, vista desde el frontend (2026-09-26)

Las pantallas del catálogo dejaron clara una cosa que el modelo de dominio expresa pero que **nadie lee en un diagrama**: para registrar un equipo de un cliente hay que recorrer cinco piezas en orden, y **saltarse una deja el desplegable siguiente vacío sin explicación**.

```
Marca ──┐
        ├─→ Equipo (tipo × marca) ──┐
Tipo  ──┘                           ├─→ Modelo ──→ Equipo del cliente (en un área)
                    Fabricante ─────┘
```

Tres consecuencias que el frontend tuvo que resolver, y que valen para cualquier cliente del API:

- **Ninguna de las seis respuestas trae nombres, solo identificadores.** Una fila legible de modelos —«Tensiómetro · Welch Allyn · Medtronic»— se compone cruzando **cuatro** listas. Es la misma ausencia que en los encargados, y está anotada como deuda en [[deuda-tecnica-y-riesgos]].
- **«Equipo» significa dos cosas distintas** y es la confusión más probable del módulo: `Equipment` es una **categoría** —un tipo con una marca— y `ClientEquipment` es **una máquina**, con su serie. La pantalla lo dice en voz alta, porque quien no lo sepa buscará su tensiómetro en el catálogo.
- **Las verificaciones tienen ruta propia** (`PATCH /equipment-types/{id}/verifications`) y **no están en `EquipmentTypeUpdateRequest`**. Un formulario de edición que las incluyera parecería funcionar y el cambio se perdería en silencio: hay una prueba que fija su ausencia. (La ruta se llamaba `/verification-mode` y recibía **una** modalidad: cierto hasta el **2026-10-03**.)

### La cadena no debe obligar a recorrerla (corregido el 2026-09-26, el mismo día)

La primera versión del frontend puso el **catálogo** como entrada de menú y dejó el registro de un equipo dentro del área. Funcionaba y **estaba mal enfocada**: lo que se consulta a diario es «qué equipos hay», no «qué marcas existen», y quien registra un equipo que acaba de llegar no debería abandonar el formulario, recorrer cuatro pantallas y volver a empezar.

Tres cambios, por decisión del usuario:

| Antes | Ahora |
|---|---|
| Menú: Clientes · Catálogo | Menú: Clientes · **Equipos** · Catálogo |
| Los equipos solo se veían área por área | **Listado de todos los equipos de cliente**, con serie, modelo, inventario, área y estado |
| El alta solo se entraba desde un área | **Dos caminos**: desde el área, o desde el listado eligiendo cliente → sede → área encadenados |
| Faltaba una pieza → al catálogo y volver | **Se crea desde el formulario**, y el modelo nuevo queda elegido |
| El catálogo era una página con las cinco piezas | **Cinco páginas**, con `Catálogo ▾` en el menú y subnavegación dentro. Corregido el mismo día: con treinta marcas, llegar a los fabricantes eran cuatro pantallas |

**El catálogo conserva su entrada propia**, y eso era parte de lo pedido: administrarlo es una tarea aparte y no puede exigir empezar a registrar un equipo para crear una marca.

**El panel que crea un modelo no pregunta por el «equipo del catálogo»: lo deduce.** Si la combinación de tipo y marca ya existe, la reutiliza; si no, la crea. Preguntarlo obligaría a explicar un concepto intermedio que a quien rellena el formulario no le dice nada, y duplicar combinaciones sería peor que ocultarlas.

**Y lo que crea, queda creado.** Son hasta cinco llamadas y el backend no las envuelve en ninguna transacción: si falla la última, la marca nueva ya existe. La pantalla lo dice, porque la alternativa es que alguien reintente a ciegas y acabe con la misma marca tres veces. **Es una razón concreta para que el backend ofreciera un alta compuesta**, y queda anotada.

**Lo que el alta de un equipo del cliente exige de verdad** es menos de lo que parece: `idModelo` y `serie`. El número de inventario, la fecha y el valor de compra son opcionales, porque un equipo se registra cuando llega y esos datos aparecen después. El frontend **no manda las claves vacías**: un cero no es «no se sabe».

**Corregido el 2026-11-03: el alta exige solo `idModelo`.** Un equipo sin serie legible —la mitad de los de la aplicación anterior de la empresa, `NT` en sus informes— recibe del servidor una **serie provisional**, `P:` y los seis primeros caracteres de su identificador, como los números de reportes y órdenes. Es regla del agregado (`ClientEquipment.register`), no de la carga de datos, y la respuesta lo dice en `serieProvisional`. **La serie sigue sin cambiar, salvo la provisional**: se reemplaza una vez por la de la placa, desde la ficha del área, y nadie puede escribir una serie que empiece por `P:`. No hizo falta migración: es texto en `k_serie`, y dos provisionales del mismo modelo no chocan con `UQ_equipo_cliente_serie_por_modelo` porque llevan identificadores distintos.

**Instalar un equipo exige `equipment.assign`, no `equipment.write`** — igual que el traslado. Es del backend, y la distinción es buena: repartir una máquina a un área no es editar un catálogo. Ver [[modelo-de-permisos]].

## La segunda tanda arranca: con qué y cuántas veces se verifica (2026-09-27)

> **Corregido el 2026-10-03, y es una corrección de modelo y no de redacción.** Todo este apartado da
> por supuesto que **un tipo de equipo mide una sola cosa**: habla de «la» modalidad, de
> `tipo_equipo.i_cantidad_datos` y de puntos que cuelgan del tipo con su unidad. Eso fue cierto desde
> `V8` hasta `V10`, y dejó de serlo: lo que se verifica vive ahora un nivel más abajo. Se conserva
> porque explica de dónde viene el modelo de hoy y qué se aprendió por el camino —las dos trampas de
> `CHECK` siguen enteras—, pero **lo que describe ya no es el estado**. Para eso, el apartado siguiente.

El javadoc de `EquipmentType` lo tenía anunciado desde el 2026-09-02 —«los datos metrológicos y las verificaciones técnicas llegarán con la segunda tanda»— y lo que abrió la puerta fue una petición concreta: **poder llenar el reporte**. Un tipo decía *cómo* se verifica y no *con qué* ni *cuántas veces*.

`V8__verification_points.sql` añadió dos cosas a `tipo_equipo` y una tabla:

| Dato | Dónde (hasta `V10`) | Regla |
|---|---|---|
| **Cuántas lecturas** | `tipo_equipo.i_cantidad_datos` | 1 a 100, y **solo** con modalidad constante. **Salió del todo con `V74` (2026-12-14)**: en cada punto se toma una lectura; ver «Una lectura por punto», más abajo |
| **En qué valores** | tabla `punto_verificacion`, colgando del tipo | al menos uno con modalidad constante; ninguno sin ella |

**Las lecturas son por punto, no en total.** Se verifica a 50, a 100 y a 150 mmHg, y en cada valor se toman las lecturas declaradas: con 3 lecturas y 2 puntos, el reporte lleva **6** datos. Confundirlo daría un reporte con un tercio de lo que hacía falta, y por eso lo dice la pantalla y lo dice la columna. **Esto sigue valiendo igual**; lo único que cambió es de quién es la cifra. (**Falso desde el 2026-12-14, `V74`**: ya no hay «lecturas declaradas» ni cuenta de «3 × 2 = 6 datos»; en cada punto se toma **una** lectura, y un valor que se mide dos veces es **dos puntos**. Se deja el párrafo porque explica de dónde venía la cifra.)

**Viven en el tipo y no en cada equipo**, por decisión del usuario: todos los tensiómetros de un tipo se verifican igual, y configurarlo una vez sirve para mil equipos. **Eso también sigue valiendo.**

### Dos trampas que costaron un rato y valen para lo que venga

**Un `CHECK` se satisface con `NULL`, no solo con `TRUE`.** La primera versión encadenaba tres ramas con `OR`, y para un tipo no verificable con cantidad fijada daba `NULL OR NULL OR FALSE` = `NULL`: **pasaba**. Lo delató la prueba escrita justo para esa rama. Va con `CASE`, que siempre devuelve `TRUE` o `FALSE`.

**Añadir un `CHECK` se aplica también a lo que ya está.** En una instalación con tipos constantes ya registrados, la migración habría **fallado al arrancar**. Rellena antes con `1` —la afirmación más débil posible; cualquier valor mayor sería inventarse una práctica— y lo dice en voz alta.

**Y el `@Transactional` del adaptador se puso antes de que doliera.** El tipo tiene una colección perezosa, que es exactamente lo que hizo fallar a `work-order` el 2026-09-13. Verificado quitándolo: `LazyInitializationException` en tres pruebas. Es la primera vez que la convención se aplica por adelantado en lugar de después del defecto.

### Y la otra mitad de la segunda tanda se construyó fuera de este módulo (2026-09-27)

El *resultado* de verificar —lo que aquí se anunciaba como «verificaciones técnicas y datos metrológicos»— **existe ya, y no vive en `equipment`**: es `dato_verificacion`, y cuelga del reporte de servicio. El criterio, escrito en `V9`: la lectura se toma durante el servicio y se imprime en el reporte de ese servicio, así que el dato pertenece al reporte y no al catálogo. Este módulo sigue diciendo **cómo** se verifica; quien dice **qué salió** es [[dominio-reporte-servicio]].

## Un tipo se verifica en VARIAS magnitudes (2026-10-03)

**Lo destapó el usuario con un contraejemplo de una línea**: «hay equipos que pueden tener dos tipos de
verificación o hasta más, por ejemplo un termohigrómetro, pues mi temperatura y mi higrometría». El
modelo de `V8` no lo sabía expresar, y la consecuencia práctica era que **un termohigrómetro había que
registrarlo como dos tipos de equipo** —dos fichas técnicas, dos valores de mantenimiento, dos hojas de
vida— cuando es un aparato con un reporte.

`V10__verification_magnitudes.sql` mete un nivel en medio. Antes: `tipo_equipo → punto_verificacion`.
Ahora:

```
tipo_equipo → verificacion_tipo_equipo → punto_verificacion
```

y **lo que era del tipo pasa a ser de cada verificación**: la modalidad, la cantidad de lecturas y la
unidad. Al punto le queda lo único que es suyo, el valor. El diagrama completo, en
[[esquema-bd-malphasos]].

### Qué se movió y qué desapareció

| Dato | Antes | Ahora |
|---|---|---|
| Modalidad | `tipo_equipo.n_tipo_verificacion`, una por aparato | una **por verificación** |
| Lecturas por punto | `tipo_equipo.i_cantidad_datos`, una por aparato | una **por verificación** hasta `V74`; **ninguna desde el 2026-12-14**: una lectura en cada punto |
| Unidad | `punto_verificacion.n_unidad`, **repetida en cada punto** | una **por verificación**, y el punto la hereda |
| «Se verifica» | `tipo_equipo.b_verificable` | **derivado**: tiene al menos una verificación activa |

**`b_verificable` no se sustituyó por nada, y no se perdió nada.** `V5` lo ató a la modalidad con un
`CHECK` que obligaba a que fueran de la mano, de modo que el booleano era exactamente
`n_tipo_verificacion IS NOT NULL`: redundante por construcción. Ahora «se verifica» se cuenta.

### La unidad sube de nivel, y eso cierra un agujero

Era la queja concreta del usuario —«para qué tener que repetir mmHg»—, y al subirla apareció que no era
solo molestia: con la unidad en cada punto, **dos puntos hermanos podían contradecirse**, 50 mmHg y
100 kPa en la misma verificación, sin que nada lo impidiera. Declarándola una vez, ese estado dejó de
ser expresable.

**Y el catálogo metrológico es cerrado**, por decisión del usuario sobre cuatro preguntas: magnitud de
un catálogo, unidad de un catálogo filtrado por la magnitud, modalidad por verificación y cantidad de
lecturas por verificación. El motivo de que las unidades sean lista y no texto es concreto: el índice de
unicidad compara la unidad **como texto**, así que `°C` escrito con el signo de grado (U+00B0) y con el
indicador ordinal masculino (U+00BA) eran dos unidades distintas para la base y **la misma a la vista**.

`V10` siembra **20 magnitudes y 46 unidades** y **no hay pantalla que las administre**, igual que los
países de `V7`. Queda como deuda en [[deuda-tecnica-y-riesgos]], no como olvido.

### Tres cosas que el esquema hace cumplir y antes no podía

- **La unidad pertenece a la magnitud.** La foránea de una verificación apunta al par
  `(magnitud, unidad)` **a la vez**, de modo que elegir %HR para una verificación de temperatura es
  **imposible de escribir**, no solo de rechazar. Es la primera foránea compuesta de este módulo.
  **Desde `V48`, el 2026-10-28, de otra forma**: la verificación ya no guarda la magnitud, que es la de
  su unidad, y sin dos datos no hay nada que pueda contradecirse. Sale la compuesta.
- **Un tipo no declara dos veces la misma magnitud.** Índice único parcial sobre
  `(tipo, magnitud) WHERE b_estado_activo`. Dos verificaciones de temperatura en el mismo aparato son
  la misma escrita dos veces, y nada diría cuál vale. **Desde `V48` ya no lo hace cumplir el esquema**:
  el índice necesitaba la magnitud en la tabla. Lo impone solo el agregado `EquipmentType`, que ya lo
  hacía y guarda todas las verificaciones de un tipo a la vez.
- **El punto pertenece a su verificación.** `V9` decía que el esquema no puede exigir que un punto sea
  del tipo del equipo reportado —son cuatro saltos hasta `tipo_equipo`— y eso sigue siendo verdad; pero
  que el punto sea de **su** verificación es un solo salto, y una foránea compuesta lo impone.

Lo que el esquema sigue sin poder exigir es «al menos un punto» con modalidad constante: no ve la otra
tabla. Esa regla vive en `TypeVerification`.

### Y el precio: la trampa del vaciado, que aquí estaba latente

El índice único parcial cobra el mismo precio que en `report`: **Hibernate vacía los `INSERT` antes que
los `UPDATE`**, así que redeclarar una magnitud —la fila vieja pasa a inactiva, la nueva nace activa—
deja las dos activas en ese instante y el índice salta. Se arregla con un `saveAndFlush` intermedio en
el adaptador, igual que en el reporte.

**Lo revelador es por qué nadie lo había visto.** El problema existía ya con el índice de los puntos
desde el 2026-09-26, y **ninguna prueba lo ejercía**: todas las reconfiguraciones de la batería
cambiaban el **valor** del punto, y como el índice es parcial, la fila retirada dejaba de competir. Con
la clave en `(tipo, magnitud)` —que **no cambia** al reconfigurar— salta en el caso normal, y la prueba
escrita para perseguirlo falló a la primera. Segundo módulo que paga esta trampa; ver
[[stack-spring-boot-4-particularidades]].

### Lo que queda de la segunda tanda

~~**Solo el vencimiento de calibración** —cuándo caduca, que es lo que las alertas de RF-40 necesitan— y
no hay dónde guardarlo.~~ **Corregido el 2026-10-16**: RF-40 y RF-41 hablan del vencimiento de los
**equipos patrón**, y desde `V25` tiene columna —ver «Los equipos patrón y la tolerancia», más abajo—.
Con eso **la segunda tanda está completa**. Lo que falta para las alertas ya no es un dato sino **quién
lo vigile**: el backend no tiene tareas programadas.

Dos cosas de este módulo se ejercen desde fuera y conviene saberlo antes de tocarlas:

- **`TypeVerification.puntosActivos()` es lo que el reporte consulta** para comprobar que una lectura
  señala un punto vigente **de esa verificación**. Retirar un punto no rompe los reportes viejos
  —siguen apuntando a la fila retirada, que no se borra— pero **impide tomar lecturas nuevas en él**.
  Y retirar una verificación **arrastra sus puntos**: dejarlos activos los habría seguido ofreciendo
  desde algo que ya no se verifica.
- ~~**`i_cantidad_datos` es el tope por punto de su verificación**, y el servicio de reportes lo usa para
  dos cosas: rechazar la lectura número N+1 y **exigir las N al cerrar**. Bajarlo en un tipo con
  reportes abiertos dejaría reportes que no se pueden cerrar sin volver a registrar su verificación.~~
  **Cierto hasta el 2026-12-14**: con `V74` la columna no existe; el servicio rechaza la segunda lectura
  de un punto y exige **una por punto vigente** al cerrar.

## Un modelo tiene nombre (2026-10-04)

Lo pidió el usuario con el mismo tipo de ejemplo que la vez anterior: «si la marca es Lenovo, el modelo
puede ser IdeaPad 3». Y como la vez anterior, el contraejemplo destapó una ausencia y no una
preferencia: **`modelo` no tenía columna de nombre**.

Lo único legible que un modelo llevaba era su **registro INVIMA**, que es un número de trámite, **es
anulable** y se obtiene *después* de dar de alta el modelo. Resultado: un modelo podía existir sin
nombre y sin INVIMA, identificado solo por un UUID, y la pantalla que los lista empezaba la fila por
«tipo · marca» —la combinación a la que el modelo pertenece— sin nombrar el modelo en sí.

Viene del sistema original, donde la tabla se generó con esa forma. Es el mismo patrón que ya se vio
tres veces en este módulo: **lo que el original no modelaba, aquí faltaba hasta que alguien lo nombró**.

### Tres decisiones

- **Obligatorio, al contrario que el INVIMA.** Un modelo sin registro sanitario es un estado normal
  mientras se tramita; un modelo sin nombre no es nada. Por eso el nombre lleva `NOT NULL` más un
  `CHECK` contra blancos —`''` y `'   '` pasan un `NOT NULL`— y el INVIMA sigue anulable.
- **Único por `equipo`, no en toda la tabla.** «Serie 3» puede ser de dos marcas distintas, y la marca
  vive en `equipo`. Dos modelos activos con el mismo nombre en la misma combinación marca-tipo son el
  mismo modelo dos veces. Índice **parcial**, como los otros cuatro del esquema.
- **Se renombra por su propia operación**, `PATCH /models/{id}` con el cuerpo de un nombre, igual que se
  renombra una marca. Una errata es una errata y tiene que poder corregirse.

### La migración rellena antes de restringir, y el relleno es un marcador

Había una fila. Se podría haber rellenado con el INVIMA —el único texto que esas filas llevan— y
**sería peor**: un número de registro sanitario puesto en la columna del nombre parece un nombre y no lo
es, de modo que nadie lo corregiría. Se rellena con «Sin nombre», que salta a la vista la primera vez
que alguien abre el listado. Es la misma elección que `V8` hizo poniendo `1` en `i_cantidad_datos`: la
afirmación más débil posible.

## El alta de un equipo elige tipo, marca y modelo, en ese orden (2026-10-04)

**Petición del usuario**: quien registra un equipo no sabe de memoria cómo se llama cada modelo. Tiene
el aparato delante, sabe que es un monitor y lee la marca en la carcasa. El formulario pedía el modelo de
**una sola lista**; ahora se elige de lo general a lo concreto, y con los dos primeros pasos el modelo
ya es una lista corta. **Al servidor solo viaja el modelo, como antes**: el tipo y la marca son controles
para filtrar, no datos —la misma decisión que el contador de puntos del 2026-10-03—.

- **Solo se ofrecen las marcas con algún modelo vigente de ese tipo.** Una marca sin modelos llevaría a
  una lista vacía. Si el tipo no tiene ninguno, la pantalla lo dice y señala el botón de crearlo.
- **Cambiar el tipo borra marca y modelo; cambiar la marca, el modelo.** Una cascada que conserva lo
  elegido abajo después de cambiar lo de arriba deja combinaciones que no existen.
- **El panel de crear el modelo en línea se abre con el tipo y la marca ya elegidos**, y al crear
  **devuelve los tres**: con solo el modelo, el desplegable no lo ofrecería, porque se filtra por lo
  elegido.
- Los controles se llaman `idTipoElegido` e `idMarcaElegida`, como el `idAreaElegida` que ya existía,
  porque el panel tiene sus propios `idTipo` e `idMarca` y abrirlo dentro del formulario dejaba **dos
  elementos con el mismo `id` en la página**. Hay una prueba que lo exige.

**Y destapó un defecto de la lista vieja que ninguna prueba veía**: se etiquetaba «tipo · marca ·
fabricante» y **no mostraba el nombre del modelo**, que existe desde `V11`, de modo que dos modelos de
la misma marca y el mismo tipo salían como dos opciones idénticas. Las pruebas no lo veían porque **el
modelo de los datos de prueba no tenía nombre**: el doble era más pobre que el contrato. Ahora los
modelos salen como «nombre · fabricante» —el fabricante no siempre es la marca— y el doble tiene nombre.

Cinco mutaciones, las cinco caen. **Un bucle infinito que apareció al probar era de la prueba y no del
componente**: una sustitución global convirtió el ayudante `elegirModelo` en una función que se llamaba
a sí misma, y antes de verlo se le hizo un «arreglo» al componente, que se deshizo entero. La lección es
la de siempre con un fallo raro: mirar primero lo último que se tocó, y lo último era la prueba.

## La ficha técnica baja al modelo (2026-10-05)

**Voltaje y amperaje dejaron el tipo de equipo** con `V15`: estaban ahí por herencia del original, y
son de cada modelo. Junto con ellos, el modelo tiene ahora una `TechnicalSheet` con la clase de riesgo,
las características y los cinco datos eléctricos; el tipo gana su **uso** y su **limpieza cotidiana**, y
el equipo instalado su **código interno** y su **proveedor** (`V16`) —**el código interno salió con `V64`,
el 2026-12-03**: es el comienzo del identificador del equipo, y el que escribía el cliente pasó a la placa;
ver [[esquema-bd-malphasos]]—. El reparto sigue una regla que
conviene tener a mano para lo que venga: **en el tipo, lo que comparten todas las máquinas de esa clase;
en el modelo, lo que dice la placa; en la unidad, lo que es de esa máquina**. Detalle y porqués en
[[hoja-de-vida-formato-impreso]].

## El listado de equipos lo compila el servidor (2026-10-11)

`GET /v1/api/client-equipments/overview` devuelve **una página** de equipos instalados con lo que el
listado del rediseño pinta: número de hoja de vida, tipo, marca, modelo, serie, cliente, sede, área, y
**fecha y resultado del último servicio**. Filtra por texto —serie, hoja de vida, modelo, tipo y marca,
sin mayúsculas ni tildes—, cliente, tipo, resultado y dados de baja. `GET /client-equipments` sigue
como estaba, porque otras pantallas necesitan la lista entera.

Tres decisiones que conviene no deshacer sin pensarlo:

- **Es un modelo de lectura**, `EquipmentOverview`, como la hoja de vida: no es un agregado y se
  consulta en SQL con `NamedParameterJdbcTemplate`, porque es una proyección de cinco tablas con un
  `LATERAL` y filtros que se componen.
- **No cruza el borde del módulo en SQL.** La consulta solo toca tablas de `equipment`; cliente, sede
  y área los da `ServiceAreaLocationPort`, el cuarto puerto que `client` publica, **en una consulta
  para toda la página**. El alcance y el filtro por cliente se traducen a áreas antes de consultar,
  con `ClientOwnershipPort`, igual que `ClientEquipmentService.findAll`.
- **El último servicio es la intervención vigente más reciente.** Las reemplazadas por `V14` no
  cuentan: corregir un reporte no deja a la vista el resultado viejo.

**Desde `a53540ea` admite `ids`**: solo esos equipos y, con ellos, **sin filtrar por baja**, porque
quien los pide —la ficha de una orden— necesita también el que se dio de baja después de entrar en
ella. El alcance sigue mandando.

**Desde `45ccb1a8` publica también los equipos contados por área** —`GET /client-equipments/summary`:
en servicio, fuera de servicio en su último servicio, y la fecha más reciente—, para las fichas de cliente
y de sede. Y **desde `c4247c8a`, los protocolos de todos los tipos a la vez**, `GET /protocols/by-type`,
con dos consultas fijas. Su `ORDER BY` es redundante —`ProtocolAssignment.rehydrate` ya ordena por
prioridad—, y por eso invertirlo es una mutación equivalente y no un hueco.

Al escribir el servicio se quitó una guarda: rechazar un cliente fuera del alcance hacía lo mismo que la
intersección de áreas que viene detrás, y con las dos **ninguna mutación sobre cualquiera de ellas
podía fallar**. Es el caso de las guardas gemelas que el `CONVENCIONES.md` de la raíz cuenta en «Mutar para saber si una prueba ejerce algo», evitado al nacer.

## Los equipos patrón y la tolerancia (2026-10-14)

Dos tandas de la primera versión funcional —ver [[hoja-de-ruta-producto]]— entran en este módulo, y
las dos sirven a lo mismo: que un reporte diga **contra qué se midió** y **si lo medido es conforme**.

| Tanda | Commits | Qué trae |
|---|---|---|
| El catálogo de patrones | `a15d7811` · `060d840c` | `V25`, el agregado `ReferenceStandard`, cinco operaciones y Catálogo › Patrones |
| La tolerancia | `608fdcb7` · `1446250d` | `V26`, la tolerancia de cada verificación y su campo en el panel |

### Un equipo patrón no es un equipo del cliente

`ReferenceStandard` es **un agregado nuevo: el noveno de este módulo y el decimoséptimo del sistema**,
contados como clases que extienden `AggregateRoot`: nombre, marca —la única
opcional—, serie, certificado y vencimiento del certificado. Son los aparatos de referencia **de la
empresa**. Habría cabido como un `equipo_cliente` más, y habría sido un error: no se instala en el área
de ningún cliente, no tiene hoja de vida ni número `HV-`, y lo que importa de él —el certificado y su
vencimiento— no existe en un equipo instalado. `AggregateIdentityContractTest` lo cubrió sin
tocar la prueba: recorre el código fuente buscando `extends AggregateRoot`, así que un agregado nuevo
entra solo.

- **La serie no se repite entre los vigentes** —índice parcial, y un 409 propio, `ERR_EQUIPMENT_018`,
  que dice de qué patrón es—. Uno retirado la libera, por si vuelve.
- **Renovar el certificado es editarlo**, con los cinco campos. Los reportes que ya lo usaron **no
  cambian**: copiaron lo que decía ese día. Ver [[dominio-reporte-servicio]].
- **`vigenteEl(dia)`**: el último día todavía vale, vence al terminar. La misma regla, escrita igual, en
  la copia que guarda el reporte.

En pantalla, Catálogo › Patrones los ordena **por lo que vence antes** y marca cada uno **Vencido**,
**Por vencer** —30 días o menos, el umbral de RF-41— o **Vigente**, por peso tipográfico. Es uno de los
tres criterios de aceptación de RF-40, y **el único que se cumple entero**: ver la nota de los requisitos
de alertas en la wiki de la documentación.

### La tolerancia, en cada verificación y en su unidad

`V26` añade `d_tolerancia` a `verificacion_tipo_equipo`: **±0,5 °C** se escribe 0,5 en una verificación
de temperatura en °C. **Opcional**: los tipos anteriores no la tienen, y sin ella la conformidad dice
«sin tolerancia» en lugar de inventarse una. Positiva y con cuatro decimales como mucho, en el dominio,
en el cuerpo de la petición y en el esquema.

**0,5 y 0,50 son la misma tolerancia** y declararla otra vez no emite evento; cambiarla sí, aunque los
puntos y la cantidad sigan igual, porque cambia qué lecturas son conformes. Y retirar una verificación
**conserva** su tolerancia.

**La regla de conformidad no vive aquí.** Se escribió en `TypeVerification.conforme` y **se retiró una
tanda después**: el reporte copia la tolerancia en cada lectura al tomarla, y la conformidad tiene que
calcularse con esa copia, no con la que el tipo declare hoy. Ver [[dominio-reporte-servicio]].

## La ficha del patrón y el formato del reporte (2026-10-16)

Dos de las tandas del formato que la empresa ya entrega —ver [[dominio-reporte-servicio]]— tocan este
módulo:

| Tanda | Commits | Qué trae |
|---|---|---|
| La ficha del patrón | `2487351f` · `19db813c` | `V29` y `ReferenceStandardSheet`, con los dos bloques del formulario de Catálogo › Patrones |
| El formato en el tipo | `deabd70b` · `042970e4` | `V32`, `ReportFormat` y su selector en Catálogo › Tipos |

**La ficha del patrón** es un `record` aparte, `ReferenceStandardSheet` —modelo, código interno, rango,
resolución, fecha de calibración y empresa calibradora—, **toda opcional**: los patrones ya registrados
no la tienen. El patrón exige una sola cosa de ella, que **la calibración no sea posterior al
vencimiento** del certificado que produjo, y lo exige también el esquema. **Rango y resolución son
texto**, porque un mismo patrón cubre a veces dos magnitudes —«0 a 50 °C; 10 a 90 %HR»— y así se imprime.
**El código interno no es único**: es una pregunta abierta, no una decisión.

**El formato del reporte lo elige el tipo** —`MP0`, `MP1` o `MP2`, impresos como `BB-ING-MP0`…—, y
`ReportFormat.sirvePara(verificable)` dice cuál cabe: `MP0` solo sin verificaciones, los otros dos solo
con ellas. Un tipo nuevo nace con el que le toca —`porDefecto`—, `chooseReportFormat` rechaza el que no
sirve, y **`declareVerifications` lo ajusta solo** cuando el cambio lo deja inservible: declarar la
primera verificación de un tipo `MP0` lo pasa a `MP2`, y retirar la última lo devuelve a `MP0`. Tiene ruta
propia, `PATCH /equipment-types/{id}/report-format`, como la modalidad de verificación: no está en el
cuerpo de edición del tipo.

## La plantilla de calibración y la incertidumbre de los patrones (2026-12-10, V70)

> **Corregido el 2026-12-15 (`V75`)**: esta sección habla de «la plantilla de calibración de un tipo». **Desde `V75` la plantilla es de una calibración con nombre y familia, y los tipos se le asocian**;
> lo de abajo vale para su estructura (parámetros, pruebas, puntos, EMP, incertidumbre de los patrones), no para de quién es. Ver «Calibraciones compartidas y con familia», al final.

El módulo gana un agregado más: `CalibrationTemplate`, la plantilla de calibración de un tipo —parámetros,
pruebas y puntos con su error máximo permitido—, y `CalibrationParameterStandards`, con qué patrones se
calibra cada parámetro; ahora son **doce** los agregados y piezas (decía **diez** en la primera tanda y no se
recontó con cada añadido). `ReferenceStandard` declara además la incertidumbre de su certificado, por unidad.
Es el lote 1 de cinco de la calibración; el cálculo de lecturas aún no existe. Tablas en
[[esquema-bd-malphasos]], decisiones en [[decisiones-tecnicas-malphasos]]. (El cálculo entró el 2026-12-10, en
`report`; esta frase decía «aún no existe» y era cierta hasta ese día.)

**Un punto de la plantilla puede no tener valor nominal (desde `V71`, 2026-12-11).** Un punto de exactitud o de
repetibilidad lleva su valor nominal, o ninguno —un *punto libre*—, y conserva siempre su error máximo permitido;
uno de posiciones sigue llevando su nombre y nunca un valor. `CalibrationTemplate` lo acepta, y libres y con
nominal caben en la misma prueba. **El nominal solo tiene sentido cuando el patrón genera el valor** —simulador,
pesas, volumen de una pipeta—; en una calibración por comparación (termohigrómetro, termómetro de nevera) el
punto se toma con la condición del momento contra la lectura del patrón, que se anota en el reporte y no aquí.
**Identidad al volver a declarar la plantilla**: valor, posición, EMP y marca de interpolado, también en un punto
libre: dos libres con el mismo EMP son intercambiables y se distinguen en pantalla por su orden (X1, X2…).
(Esta nota decía, por implicación, que cada punto necesitaba valor o posición: cierto hasta el 2026-12-11.)

## Una lectura por punto, y los puntos en orden (2026-12-14, `V74`)

**Pedido del usuario el 2026-12-14**: quitar «lecturas por punto». Una verificación **por puntos**
(`PATRON_CONSTANTE`, `EQUIPO_CONSTANTE`) toma **una lectura en cada punto**, y sus puntos son una **lista ordenada
que admite valores repetidos**; por tomas (`PATRON_EQUIPO_VARIABLE`) nada cambia. El caso que lo provocó es el
oxímetro de pulso, cuyo simulador recorre 85, 95, 98 y 98 %SpO2 y 80, 40, 80 y 140 lpm: como un valor no podía
repetirse, la carga metió el segundo 98 como «segunda lectura del punto 98».

- **`TypeVerification` pierde `cantidadDatos`** (campo, constructores, `MAXIMO_DATOS` y su validación) y
  **`VerificationPoint` gana `orden`** (≥ 1). `TypeVerification.of(...)` numera los puntos 1..n **en el orden recibido**;
  `validar` ya no rechaza valores repetidos y topa en **100 puntos vigentes** (y el tipo en **20 verificaciones**);
  `lecturasEsperadas()` es la cuenta de puntos vigentes; `declaraLoMismoQue` compara la secuencia de valores **en
  orden**: los mismos valores en otro orden son una declaración nueva.
- **En el API el orden es la posición en `puntos`**: la respuesta trae los vigentes en el orden declarado (antes, por
  valor) con un `id` cada uno, de modo que 85, 95, 98, 98 son cuatro puntos distintos.
- **Un reporte cerrado de antes no se reescribe.** Lo que lo hace posible es que `ReportDocument.Verificacion.cantidadDatos`
  sobrevive como **campo heredado y anulable**: no nulo → se imprime como antes; nulo → filas en el orden de los puntos del
  documento. Detalle y cifras en [[decisiones-tecnicas-malphasos]] y [[esquema-bd-malphasos]].
- **Pantallas**: el catálogo pierde el control «Lecturas por punto» y su ayuda, los puntos se escriben en orden y pueden
  repetirse, y el panel dice «Los puntos se recorren en este orden y en cada uno se toma una lectura». El alta y la edición del
  tipo ya no ordenan los puntos por valor.

## Calibraciones compartidas y con familia (2026-12-15, `V75`)

**Decidido por el usuario el 2026-12-14, mergeado el 2026-12-15** por `08d8fa80` (backend) y `89e063af` (pantallas): **una calibración se define una vez y se le asocian tipos de equipo**, no al
revés. Un solo motor con **familias fijas en el código** —`BALANZAS`, «Balanzas, básculas y grameras», y `TERMOMETRIA`, «Termohigrómetros y termómetros», con los infrarrojos—; los demás
equipos **no tienen familia y no se calibran en el sistema**. Los puntos son de la calibración; «Duplicar» copia una para cambiarlos. Las decisiones, las reglas y las cifras, en
[[decisiones-tecnicas-malphasos]]; las tablas, en [[esquema-bd-malphasos]].

- **`CalibrationFamily`** (enum, en `equipment/domain/calibrationTemplate`): conoce las magnitudes que admite (`BALANZAS`: `masa`; `TERMOMETRIA`: `temperatura` y `humedad_relativa`), si admite la
  prueba `POSICIONES` (solo `BALANZAS`) y si tiene un **parámetro fijo** («Masa» en `BALANZAS`; en `TERMOMETRIA` el nombre es libre).
- **`CalibrationTemplate` cambia de identidad**: tiene `id` propio (la igualdad es por él), `nombre`, `familia`, `estadoActivo` y `tipos` (un conjunto de identificadores, copia inmutable). `getIdTipoEquipo()`
  desaparece. `create(nombre, familia, metodo, parametros)` exige al menos un parámetro; `declare(nombre, metodo, parametros)` conserva la regla de identidad de parámetros, pruebas y puntos; `retire()`
  es idempotente y vacía los tipos; `assignTypes(Set<UUID>)` sustituye el conjunto (sin cambio, sin evento); `copy(nombre)` hace otra calibración con identificadores nuevos y **sin tipos**;
  `undeclared()` es la «sin declarar» que devuelve `templateOf` para un tipo que no se calibra. **Una lista vacía de parámetros ya no retira: es inválida.** Eventos nuevos
  `CalibrationTemplateCreatedEvent`, `…DeactivatedEvent` y `…TypesAssignedEvent`; el de declarar pasa a llamarse `calibration-template.declared`.
- **Servicio** (`CalibrationTemplateService`): nombre único entre las vigentes (409), unidad existente (404) y **de una magnitud de la familia** (400), tipo existente (404) y vigente si entra (400), la regla de
  los borradores abiertos con datos para todo tipo que entra, sale o se mueve (409) y, al mover, **el tipo sale de la otra calibración en la misma transacción**. Para contar esos borradores `equipment` publica un
  puerto de salida nuevo, `CalibrationDraftsPort`, que **implementa `report`** (inversión de dependencias, como `WorkOrderReportsPort`).
- **El tipo sigue siendo la entrada de lectura**: `templateOf(idTipo)` mantiene su firma y su semántica, y `GET /equipment-types/{id}/calibration-template` (y sus patrones) se conservan, porque el reporte, la
  orden y la captura conocen el tipo y no la calibración. Salen los dos `PATCH` por tipo; la escritura es por calibración, bajo `/calibration-templates`.
- **Pantallas**: Catálogo › Calibraciones (lista por familia, «Nueva calibración», «Duplicar», editor con el bloque de tipos y la regla del alcance) y la fila «4 · Calibración» de «Editar tipo de equipo», que es un
  enlace. Ver [[arquitectura-frontend-malphasos]].

**Esto corrige** lo que esta nota y [[hoja-de-ruta-producto]] daban por decidido y no construido el 2026-12-14. **Quedaba decidido y sin construir** el lote B: el informe de la familia de balanzas (plato grande a la izquierda de
la tabla de posiciones, repetibilidad en columnas, familia congelada al cerrar), sin migración. (Decía «sigue decidido y sin construir» hasta el 2026-12-16: **se construyó**, ver abajo.)

### Límites de la repetibilidad por familia (2026-12-16)

Mergeado el 2026-12-16 por `6c703f5c` (agregado) y `1f77c60a` (editor); sin migración ni código de error nuevo. **Decidido por el usuario el 2026-12-15**: en `BALANZAS`, la prueba `REPETIBILIDAD` lleva de **1 a 3
puntos** y de **5 a 10 lecturas** por punto; `TERMOMETRIA` sigue con de 2 a 30 lecturas y hasta 200 puntos **(hasta el 2026-12-16: ver abajo)**, y exactitud y posiciones no cambian en ninguna. Se apoya en la guía EURAMET cg-18 v4 (5.1) y en la del INM para
alta capacidad; **la NTC 2031 no se leyó** (es de pago).

- **`CalibrationFamily`** dice por familia su mínimo y su máximo de repeticiones y su máximo de puntos de repetibilidad. **`CalibrationTemplate.exigirLaFamilia`** lo comprueba sobre los puntos **vigentes** al
  declararlos, con `IllegalArgumentException` (400). Los topes generales del agregado se quedan.
- **`rehydrate` y «Duplicar» no validan**: una calibración que ya pase los límites se lee, y se corrige al guardarla. En desarrollo no hay ninguna de balanzas.
- **El editor** (Catálogo › Calibraciones) enseña «Entre 5 y 10» junto a las lecturas, desactiva «Añadir punto» en el tope y dice «Máximo 3 puntos»; una calibración que ya pase se ve entera, con el problema dicho.
- **El informe de la familia** (plato visto desde arriba y repetibilidad en columnas) vive en `report`: ver [[dominio-reporte-servicio]]. Las decisiones y las cifras de QA, en [[decisiones-tecnicas-malphasos]].

### Los mismos límites en `TERMOMETRIA` (2026-12-16)

Mergeado el 2026-12-16 por `fdd82b8a` (agregado) y `c538b496` (editor); sin migración. **Decidido por el usuario el 2026-12-15 y corrige lo de arriba**: `TERMOMETRIA` tiene los mismos límites que `BALANZAS` en la
prueba `REPETIBILIDAD`, de **1 a 3 puntos** y de **5 a 10 lecturas** por punto; antes, de 2 a 30 lecturas y hasta 200 puntos. `CalibrationFamily.TERMOMETRIA` pasa a 5, 10 y 3 con los mensajes que ya había, y el
editor de Catálogo › Calibraciones lleva los mismos valores en `FAMILIAS`. Una calibración que ya los pase se lee y se corrige al guardarla. La de ejemplo de desarrollo cabe (10 lecturas). Y el texto de la familia en
el editor decía «Informe por comparación, con el patrón y el equipo en cada toma» **(corregido el 2026-12-16 por la noche, por decisión del usuario: el patrón se lee una vez por punto y el texto vuelve a «Informe por comparación contra el patrón»; los límites de 1 a 3 puntos y de 5 a 10 lecturas se quedan)**. Ver [[decisiones-tecnicas-malphasos]]; el patrón, en [[dominio-reporte-servicio]].

## El PDF del certificado de un patrón y su lectura con IA (2026-12-19, `V77`)

**Decidido por el usuario el 2026-12-19; en `main` por `6f9284fd`, `2af62d0e`, `a0fce141` y `aea7117c`.** El porqué, las decisiones D1 a D14 y lo que cambiaron las revisiones están en [[decisiones-tecnicas-malphasos]]; las tres tablas, en [[esquema-bd-malphasos]]; las dos autoridades, en [[modelo-de-permisos]]. Aquí, lo que cambia en el agregado `ReferenceStandard`:

- **El certificado vigente sigue siendo del patrón** (`n_certificado`, empresa, fechas, y ahora la huella de su PDF), porque lo leen los reportes, las órdenes y la carga. `ReferenceStandard` gana la huella del PDF vigente y **dice qué certificado salió** al cambiar el número (`ReplacedCertificate`), que el servicio mueve a `PreviousCertificate`.
- **Valores nuevos del dominio**: `CertificateFile` (el PDF con su huella, páginas y tamaño), `PreviousCertificate`, `CertificateReading` (el registro de cada subida, con los estados `SUBIDA`, `PROPUESTA`, `FALLIDA` y `CONFIRMADA` y la regla «se confirma una vez»), `CertificateProposal` y `CertificateProposalRule`, la regla pura que arma la propuesta desde lo que la IA extrajo. El servicio es `StandardCertificateService` (subir y leer, confirmar, servir el PDF) y la pieza de la IA vive detrás de `CertificateReaderPort`.
- **Completar o renovar lo decide el número**: igual al vigente (sin espacios en los extremos), completa —cambia los demás datos, pone el PDF y declara las incertidumbres, sin crear anterior—; distinto, renueva —el que sale pasa a «Certificados anteriores» con su PDF y las incertidumbres de antes se borran—. Así una misma ventana adjunta el PDF a un patrón que ya existía y renueva uno vencido. Un patrón retirado no recibe archivos ni confirmaciones (409 `ERR_EQUIPMENT_030`).
- **La serie del certificado se compara con la del patrón** (sin espacios, guiones ni mayúsculas): si no coincide hay que confirmarlo expresamente (`serieConfirmada`), 409 `ERR_EQUIPMENT_038` si no. Una lectura sin serie leída (`SUBIDA` o `FALLIDA`) no la exige.
- **La U de cada unidad es la mayor de los puntos leídos** y la propone el servidor, no la IA; un punto relativo («% de la lectura») no cuenta como número. Con k distintos o unidad fuera del catálogo la fila sale dudosa. **El sistema no convertía unidades hasta el 2026-12-20**: una U declarada en mg no llegaba a un parámetro en g, y por eso se hizo el lote 2 (`V78`), **mergeado el 2026-12-20** (ver abajo). (Decía «sigue sin convertir» y «`V78`, no mergeado» hasta ese día.)
- **Las dos listas nuevas del API** (`certificadoPdf` y `certificadosAnteriores`, en `ReferenceStandardResponse`) solo viajan a quien tiene `equipment-certificate.read`; el listado trae los anteriores y los archivos por lote, no una consulta por patrón. `PATCH /reference-standards/{id}`, si cambia el número, archiva el que sale y deja el patrón sin huella.
- **Lo que la IA no sabe**: el vencimiento nunca se propone y los certificados de los patrones del propio laboratorio, que cada certificado lista, no son los del certificado.

### La unidad de medida lleva su factor de conversión (2026-12-20, `V78`)

**Decidido por el usuario el 2026-12-19; en `main` por `ae976339` y `76f617cc`.** El porqué y las reglas están en [[decisiones-tecnicas-malphasos]] (E1 a E4); la columna, en [[esquema-bd-malphasos]]. Aquí, lo que cambia en el módulo:

- **`MeasurementUnit` gana el factor** (`d_factor_conversion`, anulable): cuántas unidades base de su magnitud vale una. **Nulo significa que no se convierte.** `MeasurementUnitResponse` y `GET /magnitudes/{id}/units` ganan `factorConversion`; es la única respuesta que lista unidades, y el «unidades con magnitud» de la pantalla se arma con ella.
- **`UnitConverter`** (`domain/magnitude`), puro: dos unidades son convertibles si son de la misma magnitud y las dos tienen factor; la cuenta es `BigDecimal` exacta (`U × factor_origen ÷ factor_destino`). Lo que no termina (kPa a mmHg) se calcula con 34 cifras redondeando hacia arriba.
- **`ReferenceStandardUsagePort.unitsInUse(idPatron)`**, un puerto de salida nuevo con su adaptador: las unidades de las verificaciones vigentes y de los parámetros de calibración vigentes que admiten ese patrón. Es lo que decide **en qué unidad se propone la U**; `CertificateProposalRule` lo recibe ya resuelto, y la regla sigue siendo pura.
- **La conversión es solo de la propuesta**: se hace al proponer una U desde un certificado y al cambiar la unidad en la ventana de revisión. **`incertidumbreEn(idUnidad)` no convierte**, y `report` y `work-order` no cambiaron: una U guardada es la que una persona vio y confirmó, en la unidad en que se guardó.
- **Sin factor, a propósito**: temperatura, frecuencia, concentración y las magnitudes de una sola unidad (15 de las 46 unidades de la base de desarrollo). **Dos huecos de dominio que esto destapó y no cierra**: una balanza que se usa como patrón en verificaciones de volumen declara su U en una unidad de masa que nunca les llega (son magnitudes distintas), y en un simulador multifunción «la mayor U de cada unidad» toma la mayor de tablas que no tienen que ver entre sí.
- **El PDF subido se revisa en una JVM aparte** (D15): `CertificatePdfPort` (`countPages` y `withoutRestrictions`) no cambió de firma pero declara ahora `CertificateInspectionUnavailableException`, y `IsolatedCertificateInspector` sustituye a `PdfBoxCertificateInspector`; un PDF que no se puede revisar ahora (cola llena, espera agotada, hijo que no arranca) responde 503 `ERR_EQUIPMENT_040` y no 400 `ERR_EQUIPMENT_031`, que queda para lo que es del archivo.

## Reutilizable en MalphasOS

`reusable:alta` — **debería portarse casi completo**, y así se hizo con la primera tanda. El modelo de dominio (`Equipment`, `EquipmentType`, `Brand`, `Manufacturer`, `Model`, `TechnicalVerification`, `MetrologicalData`) es genérico y no acopla nada de facturación/gestión ajena al mantenimiento en sí. Es, junto con `location_hexagon`, la plantilla arquitectónica a seguir para todos los módulos nuevos de MalphasOS — no la de `client_hexagon`.

## Notas relacionadas

[[migracion-equipment-hallazgos]] · [[regla-traslado-mismo-cliente]] · [[arquitectura-frontend-malphasos]] · [[patron-cqrs-commands]] · [[aggregate-root-pattern]] · [[eventos-de-dominio]] · [[dominio-reportes]] · [[esquema-bd-malphasos]] · [[esquema-bd-v4]] · [[evolucion-arquitectonica-crud-a-cqrs]] · [[alcance-malphasos]] · [[checklist-reutilizacion]]

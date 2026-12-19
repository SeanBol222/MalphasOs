---
name: dominio-cliente
description: client_hexagon — Client, Headquarter, ServiceArea, Manager. Patrón CRUD anémico (Generación 1)
tags: [dominio, backend, gestion-clientes, "reusable:media", "describe:ambos"]
source: Backend/sigma-bb/src/main/java/.../client_hexagon/
estado: incompleto
updated: 2026-12-19
---

# Dominio Cliente (`client_hexagon`)

> **MalphasOS, desde el 2026-11-01 (`V53`)**: el cliente no tiene encargados ni representante legal.
>
> **Y desde el 2026-12-11 (`V72`) cada correo del cliente lleva su posición**: el agregado la pone al añadirlo (la
> mayor más uno, contando los retirados) y no se reutiliza. Los dos primeros vigentes son los únicos que salen en
> sus informes, reportes y hojas de vida; el cliente puede tener más. Ver [[decisiones-tecnicas-malphasos]].
> **Y desde el 2026-12-18 (`V76`) el cliente escoge qué dos teléfonos y qué dos correos salen en sus documentos**
> (decidido por el usuario el 2026-12-17): `Client.chooseDocumentContacts`, con `telefono_cliente.i_orden` —la
> posición, como la de los correos— y `b_en_documentos` en los dos contactos. Sin elección salen **los dos primeros
> vigentes de cada clase**, por separado; escoge quien tiene `client.write`, por `PATCH /clients/{id}/document-contacts`;
> no hay tope de contactos por cliente; escoger no emite evento; y las cinco escrituras de contactos bloquean la fila
> del cliente. `DocumentEmails` se llama ahora `DocumentContacts`. Un informe ya cerrado imprime los de hoy. (Decía,
> arriba, «los dos primeros vigentes son los únicos que salen» sin que nadie los elija, solo para los correos: cierto
> hasta ese día.) Ver [[decisiones-tecnicas-malphasos]] y [[esquema-bd-malphasos]].
>
> **Y desde el 2026-12-18 y 2026-12-19 las pantallas de `V76` y del cierre de un área existen** (tercera ola de la ronda única, solo frontend, sin migración): la ficha del cliente tiene la ventana **«Contactos en los documentos»**
> (`PATCH /clients/{id}/document-contacts`, solo `client.write`; `d2e73589`), y la ficha de la sede explica el 409 `ERR_CLIENT_012` al cerrar un área con equipos y ofrece «Pasar equipos a otra área» (`ebcde33c`); cerrar un área
> ahora pide confirmación. Lo escogido se cruza con los contactos vigentes: uno retirado no ocupa cupo. **La sede sigue sin guarda de cierre** (usuario, 2026-12-17). Ver [[decisiones-tecnicas-malphasos]].
>
> **Y desde el 2026-12-18 (por la tarde) un área de servicio con equipos activos no se cierra** (decidido por el usuario el 2026-12-17, sin migración): `ServiceAreaService.deactivate` responde 404 si no existe,
> **204 sin mirar equipos si ya estaba cerrada**, **409 `ERR_CLIENT_012`** si está abierta y tiene equipos activos —los dados de baja no cuentan—, y si no, la cierra. El dato es de `equipment` y llega por
> `ServiceAreaEquipmentPort` (`hasActiveEquipment`), que `client` declara y `equipment` implementa, sin ciclo. **La regla no se le puso a la sede** (usuario, 2026-12-17: «la sede no importa por el momento»):
> cerrar una sede sigue como antes. Para sacar los equipos hay un traslado de varios; ver [[regla-traslado-mismo-cliente]]. (Hasta ese día cerrar un área era inmediato y sin vuelta atrás, porque no existe reabrir,
> y dejaba a sus equipos sin poder entrar en órdenes nuevas ni forma de sacarlos.) Ver [[decisiones-tecnicas-malphasos]].
>
> Tiene **supervisores** —`supervisor_cliente`, con su cargo—, que son su única gente con cuenta: ven lo
> de ese cliente y aprueban sus órdenes en todas sus sedes. Lo que sigue describe el original y cómo se
> migró. Ver [[esquema-bd-malphasos]] y [[decisiones-tecnicas-malphasos]].

> **Migrado el 2026-09-02.** El módulo se **reconstruyó** en Generación 2, no se portó: el original es Generación 1 y este wiki lo marca como patrón a no replicar. Se conservó la jerarquía conceptual y se rehízo todo lo demás. Ver [[migracion-client-hallazgos]].
>
> **Ampliación del 2026-09-09.** Este módulo pasó a **publicar una respuesta hacia fuera**, no solo a ser consultado por identificador: `ServiceAreaServicePort.findOwningClient(UUID)` devuelve el cliente dueño de un área en una sola llamada. Existe para que nadie fuera de `client` tenga que caminar la jerarquía área → sede → cliente, que es interna de este contexto. Su primer llamante es el traslado de equipos: ver [[regla-traslado-mismo-cliente]].

## Modelo de dominio y relaciones

```
Client (1) -> Headquarter (N, sede) -> Manager (N, encargado)
                                     -> ServiceArea (N, área de servicio dentro de la sede) -> Manager (N)
Client -> EmailClient (N), PhoneClient (N)   [soft-delete vía estadoActivo]
```

`Manager` es **anémico**: solo `identificadorEncargado (UUID)`, `tipoEncargado (String)`, `estadoActivo`. No referencia `Person` en el modelo de dominio, pero **sí es una persona**: su PK es a la vez FK a `persona`, y el servicio la crea antes de crear el encargado. La relación está implementada en todas las capas menos en el dominio — ver [[relacion-manager-persona]]. Ojo con el javadoc de `tipoEncargado`, que documenta `"sede"|"area_servicio"`, dos valores que la restricción `CHK_tipo_encagado` rechaza: solo acepta `HEADQUARTER` y `SERVICE_AREA`.

## Una tabla sin código: `representante_legal`

El esquema define `representante_legal` (persona ↔ cliente, **muchos a muchos** por llave compuesta — no identidad compartida como `encargado`) y **el hexágono no la usa en ningún sitio**: no hay entidad, ni modelo, ni puerto, ni controlador. Es la relación que le falta a `CEO_CLIENT` para asociarse a su cliente. Ver [[relacion-manager-persona]].

## Casos de uso REST expuestos

`ClientRestAdapter` (`/client/v1/api`, CRUD completo) + adapters hermanos `EmailClientRestAdapter`, `PhoneClientRestAdapter`, `HeadquarterRestAdapter`, `ManagerHeadquarterRestAdapter`, `ServiceAreaRestAdapter`, `ManagerServiceAreaRestAdapter`, `ClientEquipmentRestAdapter` — mismo patrón CRUD por sub-recurso. Todos protegidos con `@PreAuthorize("hasAuthority('admin.full')")` a nivel de método.

## Patrón arquitectónico: Generación 1 (CRUD anémico)

Ver [[evolucion-arquitectonica-crud-a-cqrs]] para el contraste completo. Aquí el service recibe el modelo de dominio y lo muta in-place, sin Commands ni eventos de dominio — es el patrón más antiguo del repo, ya superado en [[dominio-equipo-mantenimiento]].

## Excepciones de dominio

`ClientNotFoundException`, `HeadquarterFoundException`, `ServiceAreaFoundException`, `ClientEquipmentFoundException`, manejadas por `ClientGlobalControllerAdvice` con `ClientErrorCatalog`/`ClientErrorResponse`. Ver detalle e inconsistencias en [[manejo-global-excepciones]].

## Mappers

MapStruct en cada frontera. `ClientPersistenceMapper` compone mappers hijos (`uses = {...}` para Email, Phone, Headquarter) y usa `@AfterMapping` + `@MappingTarget` para reconstruir relaciones bidireccionales JPA (`linkChildren`) — patrón reutilizable para evitar mapeo manual de FKs inversas. Ver [[patron-mapper-mapstruct]].

## Reutilizable en MalphasOS

`reusable:media`. La **jerarquía conceptual** Client → Headquarter → ServiceArea → Manager es directamente relevante para MalphasOS (gestión de clientes es uno de sus dos pilares) y vale la pena conservarla como modelo de dominio. Pero **no copiar la implementación tal cual**: hay que reconstruirla siguiendo el patrón de Generación 2 (agregados ricos + commands + eventos, como en [[dominio-equipo-mantenimiento]]), y hacer explícita en el modelo la relación Manager↔Person que hoy solo existe en el esquema y en un método privado (ver [[relacion-manager-persona]]). El patrón de mapper con `@AfterMapping` para relaciones bidireccionales sí es `reusable:alta` tal cual.

## Notas relacionadas

[[migracion-client-hallazgos]] · [[regla-traslado-mismo-cliente]] · [[relacion-manager-persona]] · [[dominio-persona-identidad]] · [[evolucion-arquitectonica-crud-a-cqrs]] · [[manejo-global-excepciones]] · [[esquema-bd-v4]] · [[alcance-malphasos]]

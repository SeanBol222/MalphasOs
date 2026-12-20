---
name: esquema-bd-malphasos
description: El esquema de MalphasOS hoy — 45 tablas, 66 foráneas, con diagrama por módulo y un guion que comprueba que las columnas existen
tags: [base-de-datos, diagrama, "describe:malphasos"]
source: malphasos/src/main/resources/db/migration/
estado: estable
updated: 2026-12-20
---

# El esquema de MalphasOS, hoy

**Esta nota existe porque no había ninguna que describiera esta base de datos.** Las dos de este
directorio —[[esquema-bd-v4]] y [[evolucion-esquema-v1-v4]]— describen el esquema del **sistema
original**, generado con Enterprise Architect, y la primera se anuncia como «el esquema PostgreSQL
**actual**»: era cierto cuando se escribió y dejó de serlo al construirse MalphasOS. Quien preguntaba
«cómo tenemos la base de datos» aterrizaba ahí y leía las 27 tablas del sistema viejo.

**Coincidencia que conviene no confundir**: el original tenía **27** tablas y MalphasOS tenía **26** el
día que se escribió esta nota. No eran las mismas menos una; es otro modelo con un número parecido.
(Esta frase decía «tiene **26**» en presente: **falso desde `V12`**, el 2026-10-04, y nadie la tocó en
seis recuentos. Hoy son **33**; la cifra viva está en «Las cifras», más abajo.)

## Cómo se hizo esta nota, y cómo se vuelve a hacer

> **Corregido el 2026-10-04, y la corrección es sobre esta misma sección.** Decía, sin matizar, que la
> nota estaba «generada leyendo la base de datos en marcha, no las migraciones ni la memoria». Era
> **verdad a medias**: la lista de tablas y el grafo de foráneas sí se leyeron de `information_schema`,
> y **los nombres de columna se escribieron de memoria**. Al revisarla al día siguiente aparecieron
> **doce columnas que no existen** en seis tablas, más una llave primaria inventada en `encargado`:
>
> - `pais.n_codigo_iso` era `k_codigo_iso` —`k_` porque es llave natural—.
> - `persona` tenía cuatro nombres falsos: su llave primaria es **subrogada** y el documento vive en
>   `k_cedula`, no al contrario; y los nombres van en cuatro columnas, no en dos.
> - `cliente.n_nit` **no existe**: es `k_documento` más `n_tipo_identificacion`, porque el documento de
>   un cliente puede no ser un NIT.
> - `encargado` **no tiene identificador propio**: su llave primaria es la de la persona.
> - `orden_trabajo` tenía tres nombres mal, entre ellos la fecha.
>
> **Un diagrama con nombres plausibles y falsos es peor que no tener diagrama**, porque se cita. Y la
> lección no es «mirar mejor»: es que la parte verificada y la inventada iban en la misma nota sin
> distinguirse. Por eso ahora hay un guion que lo comprueba —ver abajo— y por eso esta sección dice qué
> se leyó y qué no.

**Lo que sí se lee de la base**: la lista de tablas, el grafo de foráneas y los conteos. Las migraciones
son once archivos y el estado final no se ve en ninguno; `information_schema` sí lo ve. Las consultas, y
**se recalculan antes de citarlas**:

```sql
-- tablas (sin flyway_schema_history)
SELECT count(*) FROM information_schema.tables
WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
  AND table_name <> 'flyway_schema_history';

-- foraneas, y el grafo entero
SELECT tc.table_name, kcu.column_name, ccu.table_name AS apunta_a, tc.constraint_name
FROM information_schema.table_constraints tc
         JOIN information_schema.key_column_usage kcu ON kcu.constraint_name = tc.constraint_name
         JOIN information_schema.constraint_column_usage ccu ON ccu.constraint_name = tc.constraint_name
WHERE tc.constraint_type = 'FOREIGN KEY' AND tc.table_schema = 'public';
```

### El guion que comprueba que las columnas existen

`SecondBrain/herramientas/verificar-esquema.py` recorre los diagramas de abajo y exige que cada columna
dibujada exista en la base. Con los contenedores arriba, desde la raíz del repositorio:

```bash
docker compose exec -T postgres psql -U malphasos -d malphasos_db -t -A -F'|' \
  -c "SELECT table_name, column_name FROM information_schema.columns \
      WHERE table_schema='public' AND table_name <> 'flyway_schema_history';" \
  | python3 SecondBrain/herramientas/verificar-esquema.py
```

Devuelve 0 si todo cuadra y 1 nombrando lo que sobra. **Se vio fallar** cambiando `k_cedula` por
`n_cedula`, que es lo que este proyecto exige de una comprobación.

**Ejecutado el 2026-12-11 por la tarde sobre `V73`** —con la consulta de arriba lanzada por `docker exec` en el
contenedor de PostgreSQL, de solo lectura—: **218 columnas dibujadas, 41 tablas reales, todas existen**, salida 0. Con la
columna `t_aclaracion_calibracion` ya dibujada en `empresa`; decía 217 (con `correo_cliente.i_orden`) unas horas antes.

**Ejecutado el 2026-12-18 sobre `V76`** —con la misma consulta, lanzada por `docker exec` en el contenedor de
PostgreSQL, de solo lectura—: **230 columnas dibujadas, 42 tablas reales, todas existen**, salida 0. Con `telefono_cliente`
dibujada por primera vez (seis columnas) y `b_en_documentos` en `correo_cliente`; las 218 del 2026-12-11 eran 41 tablas
(el recuento de después de `V75` no se anotó).

**Ejecutado el 2026-12-19 sobre `V77`** —con la misma consulta, lanzada por `docker exec` en el contenedor de
PostgreSQL, de solo lectura—: **260 columnas dibujadas, 45 tablas reales, todas existen**, salida 0. Con las tres
tablas de `V77` dibujadas por primera vez y `equipo_patron.k_huella_certificado`; las 230 del 2026-12-18 eran 42
tablas.

**Ejecutado el 2026-12-20 sobre `V78`** —con la misma consulta, por `docker exec` en el contenedor de PostgreSQL, de
solo lectura—: **261 columnas dibujadas, 45 tablas reales, todas existen**, salida 0. Con `unidad_medida.d_factor_conversion` dibujada por primera vez; las 260 del 2026-12-19 eran las mismas 45 tablas.

**No comprueba tipos ni marcas `PK`/`FK`**, y eso hay que saberlo: la llave primaria inventada de
`encargado` no la habría cazado. Caza la clase de error que de hecho se cometió —nombres de columna— y
lo demás sigue dependiendo de leer el diagrama contra `\d tabla`.

## Las cifras, medidas el 2026-10-27 y recontadas el 2026-12-20 sobre `V78` —`V78` mueve la de migraciones y la de restricciones `CHECK`, y deja igual las tablas, las foráneas y los índices únicos parciales—; antes, el 2026-12-19 sobre `V77` —`V77` mueve las cinco: migraciones, tablas, foráneas, `CHECK` y, sin cambio, los índices únicos parciales—; antes, el 2026-12-18 sobre `V76` —`V76` mueve la de migraciones y la de restricciones `CHECK`, y deja igual las tablas, las foráneas y los índices únicos parciales—; antes, el 2026-12-15 sobre `V75` —`V75` mueve las cinco: migraciones, tablas, foráneas, `CHECK` e índices únicos parciales—; antes, el 2026-12-14 sobre `V74` —`V74` mueve la de migraciones y la de índices únicos parciales, y deja igual las `CHECK`—; antes, el 2026-12-11, `V71` solo movió la de migraciones y `V72` y `V73` esa y la de restricciones `CHECK`—

| | |
|---|---|
| Migraciones aplicadas | **78** (`V1`…`V78`): `V78` pone en cada unidad de medida su factor de conversión a la unidad base de su magnitud, el 2026-12-20 —78 archivos en `db/migration` y 78 filas con éxito en `flyway_schema_history` de la base de desarrollo, versión máxima 78, contados el 2026-12-20 con `psql` de solo lectura; decía **77** hasta entonces—; antes **77** (`V1`…`V77`): `V77` guarda el PDF del certificado de cada equipo patrón, sus certificados anteriores y las lecturas con IA, el 2026-12-19 —77 archivos en `db/migration` y 77 filas con éxito en `flyway_schema_history` de la base de desarrollo, versión máxima 77, contados el 2026-12-19 con `psql` de solo lectura; decía **76** hasta entonces—; antes **76** (`V1`…`V76`): `V76` escoge qué teléfonos y correos de un cliente salen en sus documentos, el 2026-12-18 —76 archivos en `db/migration` y 76 filas con éxito en `flyway_schema_history` de la base de desarrollo, versión máxima 76, contados el 2026-12-18 con `psql` de solo lectura; decía **75** hasta entonces—; antes **75** (`V1`…`V75`): `V75` deja que una calibración se defina una vez y se le asocien tipos de equipo, con su familia, el 2026-12-15 —75 archivos en `db/migration` y 75 filas con éxito en `flyway_schema_history` de la base de desarrollo, versión máxima 75, contados el 2026-12-15 con `psql` de solo lectura; decía **74** hasta entonces—; antes **74** (`V1`…`V74`): `V74` deja una lectura por punto y pone los puntos de verificación en orden y repetibles, el 2026-12-14 —74 archivos en `db/migration` y 74 filas con éxito en `flyway_schema_history` de la base de desarrollo, versión máxima 74, contados el 2026-12-14 con `psql` de solo lectura tras reconstruir los contenedores; decía **73** hasta entonces—; antes **73** (`V1`…`V73`): `V73` añade la aclaración propia del informe de calibración a la empresa, el 2026-12-11 por la tarde —73 archivos en `db/migration` y 73 filas con éxito en `flyway_schema_history` de la base de desarrollo, versión máxima 73, contadas esta tarde con `psql` de solo lectura; decía **72** hasta entonces—; antes **72** (`V1`…`V72`): `V72` da posición a cada correo de un cliente, el 2026-12-11 —72 archivos en `db/migration` y 72 filas con éxito en `flyway_schema_history` de la base de desarrollo, contadas hoy tras aplicarla, última `72`; decía **71** hasta entonces—; antes **71** (`V1`…`V71`): `V71` deja que un punto de calibración no tenga valor nominal, el 2026-12-11 —71 archivos en `db/migration` y Flyway en 71 en la base de desarrollo, según el informe de su aplicación; decía **70** hasta entonces—; antes **70** (`V1`…`V70`): `V70` la plantilla de calibración de cada tipo y la incertidumbre de cada patrón, el 2026-12-10 —medido en `flyway_schema_history` de la base de desarrollo—; esta fila decía **65** y se quedó ahí: `V66` a `V69` no la tocaron—; antes **65** (`V1`…`V65`): `V65` quita el valor unitario de mantenimiento del tipo de equipo, el 2026-12-03 —decía **64** unas horas—; `V64` hace del código interno de un equipo el comienzo de su identificador, el 2026-12-03 —decía **63** unas horas—; `V63` pone en la orden su supervisor del cliente, el 2026-12-03 —decía **62** hasta entonces—; `V62` quita la unicidad del registro INVIMA del modelo, el 2026-11-28 —decía **61** hasta entonces—; `V61` lo que otras empresas le hicieron a un equipo, el 2026-11-23 —decía **60** hasta entonces—; `V60` los patrones de cada verificación y de cada orden, el 2026-11-19; `V59` muda lo que el reporte dice a un documento JSON, el 2026-11-19 —decía **58** hasta entonces—; `V58` la foto de cada equipo del cliente, el 2026-11-08 —decía **57** hasta entonces—; la refactorización a 3FN acabó en `V52`, `V53` puso al supervisor del cliente, `V54` la aprobación de la orden, `V55` a quien recibe como persona registrada, `V56` en cascada las foráneas hacia `persona` y `V57` el voltaje decimal del modelo, que rehace su `CHECK` sin cambiar la cuenta. Decía **56** hasta el 2026-11-07 |
| Tablas de dominio | **45**, recontadas el 2026-12-20 con `information_schema` sobre la base de desarrollo con `V78` aplicada, **sin cambio**: `V78` solo añade una columna; **45**, recontadas el 2026-12-19 con `information_schema` sobre la base de desarrollo con `V77` aplicada: `V77` añade `archivo_certificado`, `certificado_anterior_patron` y `lectura_certificado`; decía **42** hasta `V76`; antes **42**, recontadas el 2026-12-18 con `information_schema` sobre la base de desarrollo con `V76` aplicada, **sin cambio**: `V76` no crea ninguna tabla; **42**, recontadas el 2026-12-15 con `information_schema` sobre la base de desarrollo con `V75` aplicada: `V75` añade `tipo_equipo_calibracion`; decía **41** hasta `V74`; antes **41**, sin cambio con `V74` —recontadas el 2026-12-14 con `information_schema` sobre la base de desarrollo— y sin cambio con `V73` —recontadas otra vez el 2026-12-11 por la tarde con `information_schema` sobre la base de desarrollo— y sin cambio con `V72` —recontadas el 2026-12-11 con `information_schema` sobre la base de desarrollo, sin `flyway_schema_history`; contadas en los archivos, 51 `CREATE TABLE` menos 10 `DROP TABLE` dan las mismas— — `V70` añade seis, el 2026-12-10, contadas con `information_schema` sobre la base de desarrollo: `plantilla_calibracion`, `parametro_calibracion`, `prueba_calibracion`, `punto_calibracion`, `patron_parametro_calibracion` e `incertidumbre_patron`; **35** hasta `V69` — `V61` añade `intervencion_externa`, el 2026-11-23; **34** con `V60`, que añade `patron_verificacion` y `patron_orden_trabajo`; **32** con `V59`; eran **36** hasta `V58`: `V59` quitó las cuatro hijas del reporte; **35** hasta `V57`, **34** hasta `V54`, **36** hasta `V53`, **37** hasta `V52` y **38** hasta `V50` |
| Llaves foráneas | **66** (recontadas con `pg_constraint` el 2026-12-20 sobre `V78`, que no añade ninguna, **ninguna compuesta**; y el 2026-12-19 sobre `V77`, que añade ocho, **ninguna compuesta**: tres a `persona`, dos al patrón y tres hacia `archivo_certificado` —las tres que apuntan a él son `FK_equipo_patron_archivo_certificado`, `FK_certificado_anterior_patron_archivo` y `FK_lectura_certificado_archivo`—; decía **58** hasta `V76`); antes **58** (recontadas con `pg_constraint` el 2026-12-18 sobre `V76`, que no añade ninguna, **ninguna compuesta**; y el 2026-12-15 sobre `V75`, **ninguna compuesta**: entran `FK_tipo_equipo_calibracion_tipo` y `FK_tipo_equipo_calibracion_plantilla` y sale `FK_plantilla_calibracion_tipo_equipo`, y `FK_parametro_calibracion_plantilla` se re-apunta sin cambiar de número; decía **57** hasta `V74`); antes **57** (recontadas con `pg_constraint` el 2026-12-14 sobre `V74`, que no añade ninguna; ninguna es compuesta; y el 2026-12-11 sobre `V72` y otra vez por la tarde sobre `V73`, que no añaden ninguna; ninguna es compuesta) —`V70` añade nueve, todas simples, medidas con `pg_constraint` el 2026-12-10—; antes **48** —`V63` añade la del supervisor de la orden, el 2026-12-03—; **47** con `V61`, que añade la de `intervencion_externa` al equipo; **46** con `V60`, que añade cinco, todas simples; **41** con `V59`; **50** hasta `V58`, que añadió las dos de la foto; `V59` se llevó nueve con las tablas hijas del reporte—, **ninguna compuesta** desde `V59` —la última, la de la lectura con su punto, salió con `dato_verificacion`—, y **9 con `ON UPDATE CASCADE`** —las que apuntan a `persona`, desde `V56`; ninguna antes; **8** hasta `V63`— — eran **47** hasta `V55`, **43** hasta `V54`, **47** hasta `V53`, **50** hasta `V52`, y **52** y **2** compuestas hasta `V50` |
| Restricciones `CHECK` propias | **88** medidas con `pg_constraint` (`contype = 'c'`) el 2026-12-20 sobre `V78`, que añade una: `CHK_unidad_medida_factor_conversion` (el factor, si no es nulo, es mayor que cero); decía **87** hasta `V77`; antes **87** medidas con `pg_constraint` (`contype = 'c'`) el 2026-12-19 sobre `V77`, que añade diez: cuatro en `archivo_certificado` (huella, nombre, páginas y tamaño), una en `certificado_anterior_patron` y cinco en `lectura_certificado` (estado, motivo, tokens, la de confirmada y `CHK_lectura_certificado_fallida`, que obliga a una lectura fallida a decir por qué, añadida en la revisión de código); decía **77** hasta `V76`; antes **77** medidas con `pg_constraint` (`contype = 'c'`) el 2026-12-18 sobre `V76`, que añade tres: `CHK_telefono_cliente_orden` (`i_orden >= 1`), `CHK_telefono_cliente_en_documentos` y `CHK_correo_cliente_en_documentos` (las dos, un `CASE`: un contacto retirado no puede quedar escogido); decía **74** hasta `V75`; antes **74** medidas con `pg_constraint` (`contype = 'c'`) el 2026-12-15 sobre `V75`, que añade dos: `CHK_plantilla_calibracion_nombre` (el nombre no está en blanco) y `CHK_plantilla_calibracion_familia` (un `CASE` con `ELSE false`: solo `BALANZAS` o `TERMOMETRIA`); decía **72** hasta `V74`; antes **72** medidas con `pg_constraint` (`contype = 'c'`) el 2026-12-14 sobre `V74`, **sin cambio**: `V74` quita `CHK_verificacion_cantidad_datos` con su columna y añade `CHK_punto_verificacion_orden` (`i_orden >= 1`), una por una, de modo que el total no se mueve —ninguna de las dos migraciones previas dejó la cuenta distinta, y por eso hubo que medirla y no deducirla—; **72** medidas el 2026-12-11 por la tarde sobre `V73`, que añade una: `CHK_empresa_aclaracion_calibracion` (la aclaración, si no es nula, no está en blanco); la misma cuenta con `information_schema.check_constraints` sin las de «not null» da **72**, y **71** medidas con `pg_constraint` el 2026-12-11 sobre `V72`, que añade una: `CHK_correo_cliente_orden` (`i_orden >= 1`) —eran **70** el 2026-12-10, y la cifra no se movió con `V71` ni la recontó la pasada de ese día—; antes: **70**, sin cambio con `V71` —la migración quita `CHK_punto_calibracion_valor_o_posicion` y pone `CHK_punto_calibracion_posicion_sin_valor`, una por una; `punto_calibracion` sigue con tres, medidas por el agente que aplicó la migración, y esta pasada no recontó el total—: **70** medidas con `pg_constraint` (`contype = 'c'`) el 2026-12-10 sobre `V70`, que añade ocho —tres en `punto_calibracion`, dos en `parametro_calibracion` y una en cada una de `plantilla_calibracion`, `prueba_calibracion` e `incertidumbre_patron`—; **la cifra de abajo no se movió entre `V61` y `V69`** aunque esas migraciones tocaron `CHECK`, así que no se desglosa: lo medido es el total de hoy. Antes: **61** — `V61` añade cuatro: tipo, resultado y los dos textos no vacíos; **57** con `V60`, y eran **70** hasta `V58`: `V59` quitó las de las tablas hijas y las de los textos del reporte, rehízo dos que mezclaban columna y documento y añadió la de la forma del documento; **69** hasta `V53`, **73** hasta `V52`, **77** hasta `V51` y **76** hasta `V49` |
| Restricciones de exclusión | **1** — el correo de la cuenta, de `V40` —recontada el 2026-12-11 por la tarde con `pg_constraint` (`contype = 'x'`)— |
| Triggers propios | **2** — los primeros del esquema, desde `V19` y `V20` |
| Índices únicos **parciales** | **13**, recontados el 2026-12-20 con `pg_indexes` sobre `V78` (únicos con `WHERE`), **sin cambio**: `V78` no crea ningún índice; **13**, recontados el 2026-12-19 con `pg_indexes` sobre `V77` (únicos con `WHERE`), **sin cambio**: la huella es llave primaria de `archivo_certificado` y los nueve índices que trae `V77` no son únicos; antes **13**, recontados el 2026-12-18 con `pg_indexes` sobre `V76` (únicos con `WHERE`), **sin cambio**: `UQ_telefono_cliente_orden` es único **completo**, como el de los correos; **13**, recontados el 2026-12-15 con `pg_indexes` sobre `V75` (únicos con `WHERE`): entra `UQ_plantilla_calibracion_nombre` sobre `lower(btrim(n_nombre)) WHERE b_estado_activo`; decía **12** hasta `V74`; antes **12**, recontados el 2026-12-14 con `pg_indexes` sobre `V74` (únicos con `WHERE`): sale `UQ_punto_verificacion_activo` —un valor puede repetirse entre los puntos vigentes— y el que entra, `UQ_punto_verificacion_orden` sobre `(k_id_verificacion, i_orden)`, es único **completo** y no parcial, de modo que no cuenta aquí; **13**, recontados el 2026-12-11 con `pg_indexes` sobre `V72` y otra vez por la tarde sobre `V73`, que no añaden ninguno: `UQ_correo_cliente_orden` es único **completo**, no parcial (ver `client`); **13** medidos el 2026-12-10 con `pg_indexes` —`V70` añade cinco: nombre y orden del parámetro, forma de la prueba, orden y posición del punto—; **8** hasta `V69` — eran **11** hasta `V58`: `V59` se llevó los de lecturas, patrones y pasos del reporte; **10** hasta `V54`, **9** hasta `V51` y **10** hasta `V48` |
| Foráneas sin ningún índice que las encabece | **0** desde `V52`, que quitó la última con su tabla, `intervencion` — eran **13** antes de `V42`, **3** después, y `V47` y `V48` quitaron una cada una |
| Tablas con borrado lógico | **32 de 45** el 2026-12-20, contadas otra vez con `information_schema`, sin cambio con `V78`; **32 de 45** el 2026-12-19, contadas con `information_schema` (las tablas con columna `b_estado_activo`): las tres de `V77` no lo llevan, porque un archivo se guarda una vez por su huella y no se borra, un certificado anterior es historia y una lectura es un registro; **32 de 42** el 2026-12-18, contadas otra vez con `information_schema`, sin cambio con `V76`; **32 de 42** el 2026-12-15, contadas con `information_schema` (las tablas con columna `b_estado_activo`; las diez que no la llevan: `empresa`, `firma_persona`, `foto_equipo_cliente`, `imagen_documento`, `incertidumbre_patron`, `patron_orden_trabajo`, `patron_parametro_calibracion`, `patron_verificacion`, `telefono_empresa` y la nueva `tipo_equipo_calibracion`, que es una asociación); `V75` da borrado lógico a `plantilla_calibracion`, que no lo llevaba, y no a la tabla nueva; **31 de 41** el 2026-12-10 —de las seis de `V70`, `plantilla_calibracion`, `patron_parametro_calibracion` e `incertidumbre_patron` no lo llevan—; **27 de 34** con `V60` — las dos de `V60` no lo llevan, como `foto_equipo_cliente`; las cuatro que `V59` quitó lo llevaban; ya no es universal: `empresa`, `telefono_empresa`, `firma_persona`, `imagen_documento` y, desde `V58`, `foto_equipo_cliente` no lo llevan |

> **Recontado el 2026-10-27 sobre la base con `V41`**, con las consultas de arriba más `pg_constraint` y
> `pg_index`. **La tabla anterior llevaba caducada desde `V36`, el 2026-10-17**: la versión 1.0.0 añadió
> nueve migraciones y nadie volvió a contar. Las cifras de entonces no se desglosan aquí migración por
> migración —sería reconstruirlas, no medirlas—; lo medido es el total de hoy y el paso de `V41`:
>
> - `V41`, **un encargado con varias sedes y áreas**: sale `encargado` —una tabla, tres foráneas, dos
>   `CHECK`— y entran `encargado_sede` y `encargado_area`, con dos foráneas cada una y **llave
>   compuesta**. Son **+1 tabla, +1 foránea, −2 `CHECK`**: los dos `CHECK` ataban el tipo a la columna
>   llena, y el tipo ahora es la tabla. Ver la sección de `client`.
>
> **Y una afirmación de esta tabla era falsa desde `V36`**: decía «borrado lógico en 33 de 33,
> universal, sin excepción». Las tres tablas de la versión 1.0.0 no lo llevan, y con razón: `empresa` es
> una sola fila que se edita, la firma de una persona se sustituye, y una imagen de documento se guarda
> una vez por su huella y nunca se retira. Corregido el 2026-10-27.
>
> - `V42`, **la primera de la refactorización** —ver `Documentation/DatabaseDesign/analisis-2026-10-27.md`—,
>   **no cambia las cifras de arriba** salvo una fila nueva: nueve índices para diez de las trece foráneas
>   que no tenían ninguno, los dueños de `correo_persona` y `telefono_persona` obligatorios, y tres
>   nombres que engañaban —`orden_trabajo.k_identificador` es `k_id_ingeniero`,
>   `reporte_servicio.t_finalizado` es `f_finalizado` y `firma_persona.k_id_persona` es
>   `k_identificador`—. Que toda foránea tenga su índice lo exige desde ese día
>   `ForeignKeyIndexContractTest`, con las tres que se van como excepciones con nombre.
> - `V43`, **los teléfonos de la empresa en su tabla**: `empresa.t_telefonos` era un arreglo, la única
>   columna así del esquema. Entra `telefono_empresa` —**+1 tabla, +1 foránea, +2 `CHECK`**—, sin
>   identificador propio ni borrado lógico porque es una lista de valores que se reescribe entera. Ver
>   la sección de `company`, que **esta nota no tenía**: `empresa` entró con `V36`, el 2026-10-17, y
>   nadie la dibujó. Corregido el 2026-10-27.
> - `V44`, **la ciudad de la empresa, del catálogo**: `n_ciudad` era texto libre y pasa a `k_id_ciudad`,
>   con su foránea y su índice —**+1 foránea**; el `CHECK` de los textos se rehace sin la ciudad y el
>   total no cambia—. La que estaba escrita se enlaza por nombre, sin tildes ni mayúsculas, y si no casa
>   con una sola ciudad la migración **se detiene diciendo cuál**: la decisión de `V10`.
> - `V45`, **el logo y las firmas, por huella**: `empresa.b_logo` con su tipo y `firma_persona.b_imagen`
>   pasan a `imagen_documento`, una vez por versión, y sus filas guardan la huella —**+2 foráneas, −2
>   `CHECK`**: el del logo con su tipo y el del tamaño de la firma, que comprueba el dominio—. Ninguna
>   imagen se borra al cambiarla, porque un informe congelado puede apuntarla. Ver las secciones de
>   `person` y `shared`, que **esta nota no tenía**: `firma_persona` e `imagen_documento` entraron con
>   `V37` y `V38`, el 2026-10-17, y nadie las dibujó. Corregido el 2026-10-27.
> - `V46`, **sin segundo tipo de persona**: `persona.t_segundo_tipo_persona` y su `CHECK` salen —**−1
>   `CHECK`**—. Es encargado quien tiene asignaciones; y si alguien que no es encargado ni representante
>   las tuviera, la migración se detiene diciendo cuántos.
> - `V47`, **la orden llega a su cliente por la sede**: sale `orden_trabajo.k_id_cliente` con su foránea,
>   la compuesta (sede, cliente) y la restricción única de `sede` que solo existía para ella —**−1
>   foránea neta, −1 compuesta, −1 única**—. El código sigue leyendo el cliente de la orden, a través de
>   su sede, con un `@Formula`.
> - `V48`, **la verificación llega a su magnitud por la unidad**: sale `verificacion_tipo_equipo.k_id_magnitud`
>   con la compuesta (magnitud, unidad), el índice único parcial «una magnitud activa por tipo» y la
>   restricción única de `unidad_medida` que solo existía para la compuesta; entra una foránea simple a la
>   unidad, con su índice —**−1 compuesta, −1 única, −1 parcial**, las foráneas se quedan en 52—. La
>   regla de una magnitud por tipo queda solo en el agregado `EquipmentType`, que ya la imponía.
> - `V49`, **la orden se congela al ejecutarse**: `orden_trabajo` gana `t_documento` (`jsonb`) y
>   `b_documento_tardio`, con un `CHECK` que exige el documento a toda ejecutada y lo prohíbe a las demás
>   —**+1 `CHECK`**—. Las ya ejecutadas se congelan en SQL dentro de la misma migración, con el área que
>   guardó el puente, y quedan como tardías. Es la primera migración con un **gemelo en Java**
>   comprobado: una prueba ejecuta su sentencia y la compara con lo que compone `WorkOrderDocumentComposer`.
> - `V50`, **sin tabla puente**: sale `orden_trabajo_equipo` —una tabla y sus tres foráneas, la del área
>   incluida— y con ella la compuesta del reporte contra el puente, que cambia por dos simples a la orden y
>   al equipo, cuyos índices ya existían —**−1 tabla, −2 foráneas netas, −1 compuesta**—. Un equipo está en
>   una orden si y solo si tiene en ella un reporte activo, así que antes de quitarla la migración da su
>   borrador a cada equipo del puente sin reporte: en desarrollo fueron cinco, con sus pasos del protocolo
>   los preventivos. Se recontó con el guion de abajo, que **falló** hasta quitar el puente del diagrama.
> - `V52`, **sin `intervencion`**: el historial de la hoja de vida sale de los reportes cerrados, una línea
>   por par (orden, equipo) —la de su último cierre, que es la regla de `V14` convertida en filtro—. Salen
>   la tabla, sus tres foráneas —la del equipo, redundante con la del reporte, y la autorreferencia
>   `k_id_reemplazada_por`, **el único ciclo dirigido del esquema**—, sus cuatro `CHECK` y su única de una
>   línea por reporte; entra `IX_reporte_servicio_equipo_cierre`, el último cierre de cada equipo para el
>   listado —**−1 tabla, −3 foráneas, −4 `CHECK`, −1 única**—. No se rellena nada: lo quitado era una copia. El
>   guion **falló** con sus 10 columnas hasta quitarlas del diagrama.
> - `V51`, **el reporte cerrado vive en su documento**: salen las copias del catálogo —las 11 columnas de
>   la ficha en `patron_verificacion_reporte`, la unidad y la tolerancia en `dato_verificacion`, y el
>   texto y la posición en `paso_reporte`— con los cuatro `CHECK` que las vigilaban y la única de la
>   posición, `UQ_paso_reporte_orden`; entra `UQ_paso_reporte_protocolo`, parcial —**−17 columnas, −4
>   `CHECK`, −1 única, +1 parcial**—. Antes, los documentos de los cerrados pasan a la versión 2 leyendo
>   esas copias, y la migración **se detiene** si queda un cerrado sin documento. El guion **falló** con las
>   17 columnas hasta quitarlas del diagrama.

> **Recontado el 2026-10-16, por la noche, sobre la base con `V32`**, con las mismas consultas. Las cinco
> migraciones del formato del reporte —el que la empresa ya entrega, ver [[dominio-reporte-servicio]]—
> traen:
>
> - `V28`, el **número del reporte**: los seis primeros caracteres de su identificador, como un commit
>   de git. Un índice único **sobre una expresión** —`left(k_id_reporte_servicio::text, 6)`— y **no
>   parcial**, a propósito: un reporte retirado conserva su número y otro no puede heredarlo. No cuenta
>   entre los parciales.
> - `V29`, la **ficha del patrón**: seis columnas opcionales en `equipo_patron` —modelo, código interno,
>   rango, resolución, fecha de calibración y empresa calibradora— con **seis `CHECK`**: cinco de «no en
>   blanco» y uno de que la calibración no sea posterior al vencimiento.
> - `V30`, **varios patrones por verificación**: la tabla `patron_verificacion_reporte`, con **tres
>   foráneas**, un `CHECK` y el **noveno índice parcial**. Y **deshace `V27`**: el patrón pasa a cada
>   verificación de la que el reporte tiene lecturas, y las seis columnas, la foránea y el `CHECK` de
>   todo o nada salen de `reporte_servicio`. Es la tercera migración que mueve datos, tras `V10` y `V15`.
> - `V31`, **el ingreso y la entrega**: siete columnas en `reporte_servicio` con **cuatro `CHECK`** —tres
>   escritos con `CASE`— y la tabla `accesorio_reporte`, con una foránea y **tres `CHECK`**. **Sin índice
>   único sobre el orden**, y es la primera tabla con orden que lo deja fuera a propósito: la lista se
>   sustituye entera, y retirar e insertar en el mismo vaciado chocaría con él.
> - `V32`, el **formato del reporte** en `tipo_equipo`: obligatorio, con `DEFAULT 'MP0'` y un `CHECK`.
>   El `DEFAULT` lo exigieron **ocho clases de prueba** que insertan tipos con SQL.
>
> Antes: 27 migraciones, 31 tablas, 43 foráneas, 54 `CHECK`, 8 parciales. Las cuentas cuadran: +3 +1 −1
> foráneas, +6 +1 +4 +3 +1 −1 `CHECK`. El guion de columnas da **211 dibujadas, todas existentes**
> —eran 180—: las treinta y una de las tablas y columnas nuevas, menos las seis de `V27` que se fueron.

> **Recontado el 2026-10-16, sobre la base con `V27`**, leyendo `pg_constraint` y `pg_index`. Las cuatro
> migraciones de la primera versión funcional —ver [[hoja-de-ruta-producto]]— traen:
>
> - `V24`, la causa y los repuestos del **correctivo**: dos columnas de texto en `reporte_servicio`, **sin
>   ningún `CHECK`**. Es una incoherencia que este recuento destapó: sus cuatro hermanas de texto
>   —falla, diagnóstico, procedimientos y observaciones— llevan `CHECK (… IS NULL OR btrim(…) <> '')` y
>   estas dos no. El dominio normaliza el blanco a nulo, así que por la API no entra; por SQL sí.
>   Anotada en [[deuda-tecnica-y-riesgos]].
> - `V25`, el **catálogo de equipos patrón**: una tabla, `equipo_patron`, con **cuatro `CHECK`** y el
>   índice parcial `UQ_equipo_patron_serie_activo` —la serie no se repite entre los vigentes—.
> - `V26`, la **tolerancia** de cada verificación: una columna anulable y un `CHECK` de positiva.
> - `V27`, el **patrón en el reporte**: una foránea simple de `reporte_servicio` a `equipo_patron`, cinco
>   columnas que copian lo que el patrón decía ese día, un `CHECK` de todo o nada **escrito con `CASE`**
>   —la trampa de V9: un `CHECK` se satisface con `NULL`—, y la tolerancia copiada en cada lectura con
>   su `CHECK`.
>
> Antes: 23 migraciones, 30 tablas, 42 foráneas, 47 `CHECK`, 7 parciales. El guion de abajo daba **163
> columnas dibujadas, todas existentes**, antes de esta pasada, y da **180** con las diecisiete que
> añade: todas existen.

> **`paso_reporte` rompió la convención del borrado lógico universal durante unas horas**, y no por
> decisión: se escribió así en `V22` y lo destapó este recuento, al ir a escribir «30 de 30». Un paso
> nunca se retira —solo cambia de estado—, así que la columna no tiene hoy ningún uso; pero el usuario
> eligió **añadirla con `V23`** (`2b3eae42`) antes que escribir una excepción. Comprobado sobre la base
> con una consulta que busca tablas sin `b_estado_activo`: devuelve cero.

> **Recontado el 2026-10-10, más tarde, sobre la base con `V22`.** Entra `paso_reporte` —los pasos del
> protocolo copiados en cada reporte—, con **dos foráneas**, **cuatro `CHECK`** y un `UNIQUE` de
> restricción —no parcial: no hay borrado lógico—. Y `V22` **rehace** `CHK_reporte_servicio_cierre`, que
> deja de exigir procedimientos: con pasos son opcionales, y esa condición mira otra tabla. Antes: 29
> tablas, 40 foráneas, 43 `CHECK`.

> **Recontado el 2026-10-10, sobre la base con `V21`**, leyendo `pg_constraint` y `pg_index`. `V21` trae
> los protocolos de mantenimiento: **dos tablas**, **dos foráneas** —las de la tabla de unión—, **cinco
> `CHECK`** y **dos índices únicos parciales**. Las cifras de antes eran 27 tablas, 38 foráneas, 38
> `CHECK` y 5 parciales. Hay además una página con el modelo relacional completo generada de la misma
> lectura, en un artefacto privado de claude.ai: `https://claude.ai/artifact/L4Wjqomxy6T6LGx1X3jf1k`.

> **Recontado el 2026-10-05, por la noche, sobre la base con `V20`.** `V19` y `V20` traen dos `CHECK`
> —el formato de la sigla y un consecutivo no negativo—, dos `UNIQUE` y **los dos primeros triggers del
> esquema**: uno pone la sigla al cliente que entra sin ella, el otro el número de hoja de vida al
> equipo. Y una función que no es de ningún trigger, `sigla_base`, que **se queda en la base a
> propósito**: es la gemela de `ClientAcronym.base` y una prueba exige que las dos coincidan. 38 `CHECK`,
> 38 foráneas, 27 tablas.
>
> **Recontado el 2026-10-05, más tarde, sobre la base con `V18`.** `V17` solo añade dos columnas
> opcionales a `intervencion` y `V18` las rellena: las cifras no se mueven —38 foráneas, 36 `CHECK`,
> 27 tablas—.
>
> **Recontado el 2026-10-05, sobre la base con `V16` aplicada.** `V15` quita dos `CHECK` del tipo
> —voltaje y amperaje positivos— y pone cinco en el modelo —la clase de riesgo y los cuatro datos
> eléctricos numéricos positivos—: de 33 a **36**. `V16` solo añade dos columnas opcionales a
> `equipo_cliente`. Las foráneas siguen en 38 y las tablas en 27.
>
> **Recontado el 2026-10-04, por la noche, sobre la base con `V14` aplicada.** `V14` añade una foránea
> de `intervencion` a sí misma y dos `CHECK` —una intervención reemplazada está retirada, y ninguna se
> reemplaza a sí misma—: de 37 a **38** foráneas y de 31 a **33** `CHECK`. Las tablas siguen siendo 27.
> La base de desarrollo estaba todavía en `V13` horas después del merge de `V14`, porque el contenedor
> del backend no se había reconstruido: **una migración mergeada no es una migración aplicada**.
>
> **Recontado el 2026-10-04, por la tarde.** Las cifras de la mañana eran 11 migraciones, 26 tablas, 35
> foráneas y 29 `CHECK`. Entraron `V12` —`intervencion`, con dos foráneas y dos `CHECK`— y `V13`, que
> no cambia el esquema: rellena. Los índices únicos parciales **siguen siendo cinco**, y no es un
> descuido: la restricción de una línea por reporte de `intervencion` **no es parcial a propósito**.

**El borrado lógico es universal y eso es una afirmación comprobada, no una convención declarada**: la
consulta que busca tablas sin `b_estado_activo` devuelve cero filas.

## Los triggers, y por qué estos dos sí

Hasta `V19` el esquema no tenía ninguno, y la regla era que lo que el esquema puede expresar va en
`CHECK` y lo demás vive en el servicio. **Los dos que entraron no la contradicen: son la otra mitad de
un contador.**

- **`TRG_equipo_cliente_numero_hoja_vida`** asigna `HV-<sigla>-0001` avanzando el contador del cliente
  con un `UPDATE ... RETURNING`, que bloquea su fila hasta el final de la transacción. Un contador por
  cliente correcto con altas concurrentes necesita ese bloqueo; en Java habría sido leer, sumar y
  escribir, con la carrera en medio. Una secuencia no servía, porque es global.
- **`TRG_cliente_sigla`** pone la sigla al cliente que entra **sin** ella, con la misma función, el mismo
  desempate y el mismo candado que el servicio. El alta por la aplicación ya la trae; el trigger es para
  lo que entra por fuera del dominio —un `INSERT` a mano, los datos de una prueba—, que si no
  chocaría contra el `NOT NULL`.

Los dos cubren también las filas que insertan las pruebas por SQL, que son muchas, y sin ellos habría
que haber inventado siglas y números en cada una.

## El mapa de módulos

Cada módulo es un hexágono del backend y sus tablas no se mezclan. Las flechas son las referencias que
**cruzan** de un módulo a otro, que son las que importan al leer el código: dentro de un módulo se
navega por objetos, entre módulos siempre por identificador.

```mermaid
graph TD
    location["location<br/>pais · ciudad"]
    person["person<br/>persona + correos y telefonos"]
    client["client<br/>cliente · sede · area · supervisor"]
    equipment["equipment<br/>catalogo + catalogo metrologico"]
    workorder["work-order<br/>orden_trabajo + su alcance"]
    report["report<br/>reporte_servicio + lecturas"]
    company["company<br/>empresa + sus telefonos"]
    shared["shared<br/>imagen_documento"]

    company -->|ciudad| location
    company -->|logo| shared
    equipment -->|foto, V58| shared
    person -->|firma| shared
    report -->|logo y firmas congeladas| shared

    client -->|pais, ciudad| location
    client -->|supervisor| person
    equipment -->|pais del fabricante| location
    equipment -->|quien subio y confirmo un certificado, V77| person
    equipment -->|area donde se instala| client
    workorder -->|cliente y sede| client
    workorder -->|ingeniero asignado| person
    workorder -->|equipo y area| equipment
    report -->|equipo de la orden| workorder
    report -->|verificacion y punto| equipment
```

~~**Desde `V12` hay un par de módulos con referencias en los dos sentidos**~~, y era el único: `report`
apunta a `equipment` —la verificación y el punto de cada lectura— y `equipment` apuntaba a `report`
—`intervencion` guardaba de qué reporte salió—. **Desde `V52` no queda ninguno**: el historial se deriva
de los reportes y `equipment` lo pide por un puerto que contesta `report`. Lo que sigue es cómo era. **El código no tiene ese ciclo**, y a propósito:
`InterventionEntity` guarda el identificador del reporte como un UUID suelto, sin `@ManyToOne`, y el
oyente que la escribe vive en `report` y entra por un puerto que `equipment` publica. El ciclo existe
solo en la base, donde la foránea es lo que garantiza que una línea del historial no apunte a un reporte
inexistente. Quitarla rompería el ciclo y perdería esa garantía. Ver [[hoja-de-vida]].

## `company` — 2 tablas

La empresa que presta el servicio, que es el membrete de los documentos (`V36`). **Una sola fila**: lo
impone `b_unica`, siempre verdadera y única. Desde `V44` apunta a `location` por su ciudad; nadie la
apunta a ella: el informe **copia** sus datos al congelarse, en su documento, con el nombre de la ciudad y
no su identificador.

```mermaid
erDiagram
    empresa ||--o{ telefono_empresa : "tiene"
    empresa {
        uuid k_id_empresa PK
        boolean b_unica "siempre true, y unica: una sola fila"
        varchar n_nombre
        varchar k_nit
        varchar t_direccion
        uuid k_id_ciudad FK "del catalogo desde V44; era texto libre"
        varchar t_movil "aparte de los fijos"
        varchar t_correo
        varchar t_garantia
        varchar t_aclaracion "del informe tecnico"
        varchar t_aclaracion_calibracion "V73, del informe de calibracion; nula = no se imprime"
        varchar k_codigo_hoja_de_vida
        varchar k_codigo_informe
        varchar k_huella_logo FK "imagen_documento, desde V45"
    }
    telefono_empresa {
        uuid k_id_empresa PK
        integer i_orden PK "desde 0, el orden en que se imprimen"
        varchar n_telefono_empresa
    }
```

**`telefono_empresa` es una lista de valores, no una tabla de entidades** (`V43`): el formulario manda la
lista entera, así que la llave es (empresa, posición) y no lleva identificador ni borrado lógico. Hasta
`V43` era un arreglo en `empresa.t_telefonos`.

**`t_aclaracion_calibracion` (`V73`, 2026-12-11)** es la aclaración propia del informe de calibración: `varchar(2000)`
anulable, **sin valor por defecto**, con `CHK_empresa_aclaracion_calibracion` escrito con `CASE` —un `CHECK` se
satisface con `NULL`— que prohíbe la cadena en blanco. **Nula es «no se imprime»**; la fila que ya existía no copia
`t_aclaracion` (la del informe técnico, que habla de un mantenimiento), y `CHK_empresa_textos` no se tocó. Leídas de
la base de desarrollo el 2026-12-11 por la tarde: `character varying(2000)`, `YES`, sin `column_default`, y la tabla con
cuatro `CHECK` (`CHK_empresa_unica`, `CHK_empresa_nombre`, `CHK_empresa_textos` y el nuevo). Los documentos
congelados no se reescriben: la aclaración viaja en `reporte_servicio.t_documento` (`empresa.aclaracionCalibracion`)
sin subir la versión, y uno cerrado antes de `V73` la lee nula. Ver [[decisiones-tecnicas-malphasos]] y
[[dominio-reporte-servicio]].

## `shared` — 1 tabla

```mermaid
erDiagram
    imagen_documento {
        varchar k_huella PK "SHA-256 de los bytes, en hexadecimal"
        bytea b_contenido "hasta 512 KB"
        varchar t_tipo "image/png, image/jpeg o image/svg+xml"
    }
```

**El almacén de imágenes**, una vez por versión y por su huella: el logo de la empresa, la firma de cada
persona, y lo que un informe congela —el logo, la firma del ingeniero y la de quien recibe—. Nació en
`V37` para los logos de los informes, se renombró en `V38` al llegar las firmas, y **desde `V45` es de
todos**: la empresa y la firma de una persona lo apuntan, y en el código se movió del módulo `report` a
`shared`, porque `company` y `person` no pueden depender de `report`. **Una imagen no se borra nunca**:
cambiar de logo deja la anterior, que un informe congelado puede estar apuntando.

## `location` — 2 tablas

Datos de referencia. Los siembra `V7`: 249 países de la ISO 3166-1 y 1.350 ciudades. **No hay pantalla
que los cree**, y es deliberado: son lo primero que una instalación nueva necesita.

```mermaid
erDiagram
    pais ||--o{ ciudad : "tiene"
    pais {
        uuid k_id_pais PK
        varchar k_codigo_iso UK "3 letras - k_ porque es llave natural"
        varchar n_nombre_pais UK
        boolean b_estado_activo
    }
    ciudad {
        uuid k_id_ciudad PK
        uuid k_id_pais FK
        varchar n_nombre_ciudad "UK por pais"
        boolean b_estado_activo
    }
```

**Defecto conocido**: a `ciudad` le falta un nivel de división administrativa. 64 nombres de municipio
se repiten entre departamentos colombianos —cuatro La Unión, cuatro Villanueva, cuatro Buenavista— y
`UQ_ciudad_nombre_por_pais` los haría imposibles.

> **Matizado el 2026-10-04, porque esta frase engañaba.** Decía que el índice «los hace imposibles» y
> ahí se cortaba, de modo que un lector concluye que esos 64 municipios **no se pueden registrar**. No
> es así: `V7` los desambigua metiendo el departamento en el nombre —`La Unión (Nariño)`— y **los 1.103
> municipios están sembrados**, comprobado contra la base. Lo que queda es deuda de modelo y no un
> hueco de datos: el nombre carga con información que debería ser una columna, y ordenar o buscar por
> departamento sigue siendo imposible. La fila completa, en [[deuda-tecnica-y-riesgos]].
>
> Se corrige dejando constancia porque **el resumen truncado llegó a inducir el error**: en esta misma
> sesión se dio por hecho, citando esta línea, que había 64 municipios que no se podían dar de alta.

Ver [[dominio-ubicacion]].

## `person` — 4 tablas

```mermaid
erDiagram
    persona ||--o{ correo_persona : "tiene"
    persona ||--o{ telefono_persona : "tiene"
    persona ||--o| firma_persona : "firma, si es de la casa"
    persona {
        uuid k_identificador PK "subrogada, NO el documento"
        varchar k_cedula UK "el documento, con su propia unicidad"
        varchar n_primer_nombre
        varchar n_segundo_nombre
        varchar n_primer_apellido
        varchar n_segundo_apellido
        varchar t_tipo_persona "ENGINEER, SUPERVISOR, ADMIN, SUPER_ADMIN - desde V53"
        boolean b_estado_activo
    }
    correo_persona {
        uuid k_id_correo_persona PK
        uuid k_identificador FK "obligatorio desde V42"
        varchar n_correo_persona
        boolean b_estado_activo
        boolean b_principal "el de la cuenta de Keycloak, desde V40"
    }
    telefono_persona {
        uuid k_id_telefono_persona PK
        uuid k_identificador FK "obligatorio desde V42"
        varchar n_telefono_persona
        boolean b_estado_activo
    }
    firma_persona {
        uuid k_identificador PK "y FK: una por persona; se llamaba k_id_persona hasta V42"
        varchar k_huella FK "imagen_documento, desde V45"
        timestamp f_actualizada
    }
```

**`firma_persona`** (`V38`) es la firma de un ingeniero o un administrador, dibujada una vez: cada
informe que cierra la copia. No lleva borrado lógico, porque guardar otra la sustituye. Desde `V45` la
imagen vive en `imagen_documento` y la fila guarda su huella.

~~**Una deuda propia vive aquí**: el dueño es **anulable** en las dos tablas hijas —al contrario que en
los contactos del cliente—, y corregirlo exige su propia migración.~~ **Cerrada el 2026-10-27 por
`V42`**, que lo hace obligatorio; en desarrollo no había ninguna fila sin dueño. (Eran **dos** hasta el
**2026-10-17**: la otra era que **ningún correo estaba marcado como principal**, y la cerró `V40` con
`b_principal`, un `CHECK` que impide un principal retirado y una **restricción de exclusión diferida**
que deja uno solo por persona —ver la sección de los índices parciales para por qué no es un índice—.
El valor no lo rellena la migración sino un conciliador al arrancar, que le pregunta a Keycloak.)

## `client` — 6 tablas

```mermaid
erDiagram
    cliente ||--o{ sede : "abre"
    cliente ||--o{ supervisor_cliente : "tiene"
    cliente ||--o{ correo_cliente : "tiene"
    cliente ||--o{ telefono_cliente : "tiene"
    sede ||--o{ area_servicio : "divide en"
    cliente {
        uuid k_id_cliente PK
        varchar k_documento UK "NO se llama n_nit: puede no ser un NIT"
        varchar n_tipo_identificacion "que clase de documento es"
        varchar n_razon_social
        varchar n_sigla UK "CDN - V19, generada y corregible"
        uuid k_id_pais FK
        boolean b_estado_activo
    }
    supervisor_cliente {
        uuid k_identificador PK, FK "la persona"
        uuid k_id_cliente PK, FK "llave compuesta"
        varchar n_cargo "V53, de la supervision y no de la persona"
        boolean b_estado_activo
    }
    correo_cliente {
        uuid k_id_correo_cliente PK
        varchar n_correo_cliente
        uuid k_id_cliente FK
        boolean b_estado_activo
        integer i_orden "V72, posicion entre los del cliente, no se reutiliza"
        boolean b_en_documentos "V76, si alguien lo escogio para los documentos"
    }
    telefono_cliente {
        uuid k_id_telefono_cliente PK
        varchar n_telefono_cliente
        uuid k_id_cliente FK
        boolean b_estado_activo
        integer i_orden "V76, posicion entre los del cliente, no se reutiliza"
        boolean b_en_documentos "V76, si alguien lo escogio para los documentos"
    }
    sede {
        uuid k_id_sede PK
        uuid k_id_cliente FK
        uuid k_id_ciudad FK
        varchar n_nombre_sede
        boolean b_estado_activo
    }
    area_servicio {
        uuid k_id_area_servicio PK
        uuid k_id_sede FK
        varchar n_nombre_area
        boolean b_estado_activo
    }
```

**Desde `V53`, el 2026-11-01, la gente del cliente es una: su supervisor.** `representante_legal` se
renombró a `supervisor_cliente` —sus filas no se copiaron, la tabla es la misma— y ganó `n_cargo`;
`encargado_sede` y `encargado_area` se borraron sin migrar sus filas, decidido por el usuario. El
supervisor tiene cuenta, ve lo de los clientes que supervisa y aprueba sus órdenes en todas sus sedes. El
cargo va aquí y no en `persona` porque depende de los dos lados. Ver [[decisiones-tecnicas-malphasos]].

**Lo que el esquema no comprueba, y vive en el servicio**: que la persona nombrada sea de tipo
`SUPERVISOR`. Una persona puede supervisar a varios clientes, y el esquema lo permite desde siempre.

(El diagrama de arriba dibujaba la relación con `correo_cliente` y no la tabla, ni la de `telefono_cliente`; el
2026-12-11 se dibuja `correo_cliente` con sus cinco columnas, porque `V72` le añadió una y es la que el guion de
más abajo puede comprobar. `telefono_cliente` sigue sin dibujarse **hasta `V76`, el 2026-12-18**, que le añade dos
columnas y entra con sus seis, de modo que el diagrama ya dibuja las dos tablas de contactos.)

### `V72` (2026-12-11): cada correo del cliente lleva su posición

**Qué se decidió, por quién.** El usuario decidió el 2026-12-11 que en los reportes de servicio, los informes y
las hojas de vida salgan **como mucho dos correos del cliente**: los dos primeros registrados que sigan
vigentes, **sin que nadie los elija**; un cliente puede seguir teniendo más. Para saber cuál es «el primero» hacía
falta un orden, y `correo_cliente` no lo tenía —ni fecha ni posición—. La migración añade `i_orden integer NOT
NULL`, `CHK_correo_cliente_orden` (`i_orden >= 1`) y el índice único `UQ_correo_cliente_orden (k_id_cliente,
i_orden)`. **No hay tabla nueva, y el tope de dos no va en el esquema**: es de lo que se imprime y no de lo que se
guarda, y vive en un solo sitio, `DocumentEmails.MAXIMO`, en el dominio de `client`.

- **Una posición y no una fecha.** De las filas que ya estaban no se sabe cuándo se registraron, y rellenar una
  fecha sería escribir un dato que nadie conoce; además, los correos de una carga entran en la misma transacción
  y tendrían la misma.
- **Único completo, no parcial** —al revés que los de la plantilla de calibración (`V70`)—: la posición de un
  correo retirado **no se reutiliza**. Si se reutilizara, volver a registrar un correo podría colarlo delante de
  otro más antiguo. Por eso no es uno de los 13 parciales. Solo hay altas —nadie intercambia dos posiciones—, de
  modo que el orden en que Hibernate vacía `INSERT` y `UPDATE` no choca con él.
- **La pone el agregado, no la base**: `Client.addEmail` toma la mayor posición del cliente **contando los
  retirados** y le suma uno; `EmailClientEntity.orden` es `updatable = false`, porque una posición se pone al
  añadir el correo y no cambia ni al retirarlo. Dos altas a la vez sobre el mismo cliente calculan la misma y la
  segunda choca con el índice: un conflicto, como cualquier otra escritura concurrente. El agregado ordena su
  lista por posición al construirse; la entidad no lleva `@OrderBy`, para que el orden no dependa de la
  persistencia.
- **El relleno** —un `NOT NULL` nuevo se aplica a las filas que ya están— da a cada correo la posición que su
  cliente **ya veía impresa**: la que tiene en el informe cerrado más reciente de ese cliente que congeló **al
  menos un correo** (`t_documento #> '{cliente,correos}'`; uno que congeló la lista vacía no dice ningún orden y
  cede al anterior). Lo que ese informe no trae —un correo añadido después, o un cliente sin informes— va detrás,
  por `xmin` y, para desempatar, `ctid`. **`xmin` es el respaldo y se dice como tal**: la transacción que escribió
  la versión vigente de la fila, que para un correo que nunca se retiró es la que lo insertó; para uno retirado es
  la que lo retiró, así que un retirado puede quedar detrás de otros más nuevos —no se imprime, y su número solo
  sirve para no reutilizarse—, y no es monótono si el contador de transacciones dio la vuelta. `ctid` no vale por
  sí solo: una fila nueva puede ocupar el hueco que dejó otra. Los retirados también reciben posición.
- **Dos trampas de SQL, las dos de la lista de siempre.** La guarda del informe es un `CASE` con `jsonb_typeof`
  y no un `AND`: `jsonb_array_length` falla con un `null` de JSON y SQL no promete en qué orden evalúa las dos
  condiciones de un `AND`; y el `CHECK` se añade **después** del relleno, con la columna ya `NOT NULL`, para que
  no pueda pasar con `NULL`.
- **Los documentos congelados no se reescriben.** `reporte_servicio.t_documento` sigue diciendo todos los correos
  que el cliente tenía ese día; el recorte se hace al mostrarlos, y por eso tiene vuelta atrás. Ver
  [[dominio-reporte-servicio]].

**Medido en la base de desarrollo el 2026-12-11, tras aplicarla** (Flyway `v72` en 0,378 s, según quien la aplicó; el
recuento de correos, clientes e informes lo hizo esta pasada con `psql`, de solo lectura): **99** correos de **73**
clientes, todos vigentes, numerados de 1 a *n* sin huecos y **ninguno** sin posición; 62 clientes con uno, 8 con
dos y **tres con 4, 7 y 10**. De los **7527** informes con documento congelado (de 7552 reportes), **1496**
congelaron más de dos correos —con un máximo de 10— y **543** congelaron la lista vacía. **El `md5` de los 7527 documentos
es idéntico antes y después**: lo midió quien aplicó la migración y esta pasada no lo repitió. El comentario de la
propia migración dice que, con `xmin` delante de `ctid`, el relleno **no se había vuelto a medir**; se midió después, por el orquestador, comparando en
solo lectura el relleno viejo con el final: **0 de los 99 correos cambian de sitio**.

### `V76` (2026-12-18): qué teléfonos y correos del cliente salen en sus documentos

**Qué se decidió, por quién.** El usuario decidió el 2026-12-17, en su revisión antes de producción, que **se
escojan qué dos teléfonos y qué dos correos de un cliente salen en los documentos** (la hoja de vida, el informe
técnico y el de calibración). La elección es **del cliente** —vale para todos sus equipos—, la hace quien tiene
`client.write`, y **sin elección salen los dos primeros registrados que siguen vigentes**, que es lo que ya pasaba con
los correos desde `V72`; se decide **por clase**: escoger teléfonos no obliga a escoger correos. **No hay tope de
contactos por cliente**: se propuso y se retiró el mismo día, porque en desarrollo 12 de 108 clientes ya pasaban de
dos y la carga real, que valida todo o nada, se habría rechazado.

**Qué añade** —sin tablas nuevas ni foráneas—:

| Tabla | Columna | Restricción |
|---|---|---|
| `telefono_cliente` | `i_orden integer NOT NULL` (se crea anulable, se rellena y se exige) | `CHK_telefono_cliente_orden` (`i_orden >= 1`); índice único **completo** `UQ_telefono_cliente_orden (k_id_cliente, i_orden)` |
| `telefono_cliente` | `b_en_documentos boolean NOT NULL DEFAULT false` | `CHK_telefono_cliente_en_documentos`: `CASE WHEN b_en_documentos THEN b_estado_activo ELSE true END` |
| `correo_cliente` | `b_en_documentos boolean NOT NULL DEFAULT false` | `CHK_correo_cliente_en_documentos`, igual |

- **La posición del teléfono es la de `V72`** para los correos: la mayor del cliente más uno **contando los
  retirados**, que pone `Client.addPhone` y no se reutiliza. El relleno de las filas que ya estaban usa el mismo
  respaldo, `row_number()` por cliente ordenando por `xmin::text::bigint, ctid` —no se sabe cuándo se registró cada
  teléfono y no se inventa—; **el informe cerrado más reciente de cada cliente congeló ese mismo orden en 107 de sus
  108 clientes** (el otro no tiene teléfonos), según QA sobre una copia de la base.
- **Las dos marcas nacen en falso**: nadie ha escogido. **Que no haya más de dos marcados por cliente no va en el
  esquema** —un índice no sabe contar hasta dos—: lo cuida el dominio, y lo que se imprime se recorta a dos en un solo
  sitio, `DocumentContacts`.
- **Las `CHECK` van con `CASE` y no con `OR`**, por la trampa de siempre: una `CHECK` se satisface con `NULL`. Y se
  añaden **después** del relleno, con la columna ya `NOT NULL`. Retirar un contacto escogido le quita la marca en el
  dominio; la `CHECK` lo respalda.
- **Los documentos congelados no se reescriben ni suben de versión** (`reporte_servicio.t_documento` y
  `orden_trabajo.t_documento`), y `contracts/carga/` no cambia: lo cargado nace sin elegir y `ClientWriter` sigue
  llamando `addPhone`, que ahora pone la posición. Un informe cerrado **sí sigue la regla al imprimirse**, pero por otro
  camino: al leerlo se le ponen los contactos de hoy; ver [[dominio-reporte-servicio]] y [[decisiones-tecnicas-malphasos]].

**Medido el 2026-12-18.** Sobre la base de desarrollo con `V76` aplicada, con `psql` de solo lectura: Flyway en `76` (76
filas con éxito); **42** tablas, **58** foráneas —ninguna compuesta—, **77** `CHECK` (eran 74), **13** índices únicos
parciales, sin cambio; **177** teléfonos y **99** correos de **108** clientes, **ninguna fila escogida todavía** (las
dos marcas en falso en todas). **Cita de QA, no medida por esta pasada:** aplicada `V76` sobre una copia de la base,
el relleno no dejó nulos ni huecos y ninguna fila violó las `CHECK`; y, de **7527** informes cerrados, **2572**
congelaron más de dos teléfonos y **1496** más de dos correos: **ahora imprimen los dos de hoy**.

> **Lo que había antes, para leer el historial.** Entre `V41` y `V53` un encargado respondía por varias
> sedes y áreas, con una tabla puente por cada una, y `V41` fue la primera migración con una prueba que
> migra hasta una versión: `ManagerAssignmentsMigrationTest`, que sigue en la batería porque prueba
> `V41` sobre un esquema aparte.

## `equipment` — 23 tablas

> **`V78` (2026-12-20) no añade ninguna tabla**: pone `d_factor_conversion` en `unidad_medida` (ver su subsección, más abajo).

> **Decía 20 hasta `V76`**: `V77` añade tres (2026-12-19) —`archivo_certificado`, `certificado_anterior_patron` y `lectura_certificado`—, el PDF de cada certificado de un patrón, los que tuvo antes y cada lectura con IA; su subsección es la de los equipos patrón, más abajo.

> **Decía 19 hasta `V74`**: `V75` añade `tipo_equipo_calibracion` (2026-12-15), la asociación de cada tipo con la calibración con la que se calibra; su subsección es «La plantilla de calibración», más abajo.

> **Decía 13 hasta `V69`**, y no contaba las de `V21`, `V25` y `V60`, que tienen su propia subsección. Con las seis de `V70` (2026-12-10), su subsección va tras los equipos patrón.

**Desde `V21` son cuatro cosas, y desde `V25` cinco**: lo de abajo, los **protocolos de mantenimiento**
de su propia sección y el **catálogo de equipos patrón**, al final. Son tres cosas en un módulo: la **cadena del catálogo** (seis tablas), el **catálogo metrológico con lo
que se verifica** (cuatro, de `V8` y `V10`) y, de `V12` a `V52`, el **historial de intervenciones** de
cada equipo instalado, que era la única sección de su hoja de vida con tabla propia. Desde `V52` no tiene
tabla: sale de los reportes cerrados del equipo. Ver [[hoja-de-vida]].

**«Equipo» significa dos cosas**, y es la trampa de este módulo: `equipo` es una **categoría** —la
combinación de una marca y un tipo— y `equipo_cliente` es la **máquina** instalada en un área.

```mermaid
erDiagram
    marca ||--o{ equipo : "combina"
    tipo_equipo ||--o{ equipo : "combina"
    equipo ||--o{ modelo : "concreta"
    fabricante ||--o{ modelo : "fabrica"
    modelo ||--o{ equipo_cliente : "se instala como"
    equipo_cliente ||--o| foto_equipo_cliente : "su foto, V58"
    tipo_equipo {
        uuid k_id_tipo_equipo PK
        varchar n_nombre_tipo_equipo UK
        varchar t_definicion_tecnica
        varchar t_uso "V15"
        varchar t_limpieza_cotidiana "V15"
        boolean b_estado_activo
    }
    equipo {
        uuid k_id_equipo PK
        uuid k_id_tipo_equipo FK
        uuid k_id_marca FK
        boolean b_estado_activo
    }
    modelo {
        uuid k_id_modelo PK
        uuid k_id_equipo FK
        uuid k_id_fabricante FK
        varchar n_nombre_modelo "IdeaPad 3 - UK por equipo"
        varchar n_invima "anulable y repetible desde V62"
        varchar n_clase_riesgo "I, IIA, IIB o III - V15"
        varchar t_caracteristicas
        varchar n_alimentacion
        numeric d_voltaje "bajo del tipo en V15, decimal desde V57"
        integer i_potencia
        numeric d_amperaje "bajo del tipo en V15"
        integer i_frecuencia
        varchar t_rango "con su unidad, V67"
        varchar t_resolucion "con su unidad, V67"
        boolean b_estado_activo
    }
    equipo_cliente {
        uuid k_id_equipo_cliente PK
        uuid k_id_modelo FK
        uuid k_id_area_servicio FK "del modulo client"
        varchar k_serie
        date f_fecha_compra
        varchar n_numero_hoja_vida UK "HV-CDN-7A3E91 - V68, lo pone un trigger"
        varchar n_no_inventario "la placa; desde V64 trae tambien el codigo del cliente"
        varchar n_proveedor "V16"
        boolean b_estado_activo
    }
    foto_equipo_cliente {
        uuid k_id_equipo_cliente PK "y FK"
        varchar k_huella FK "imagen_documento, desde V58"
        timestamp f_actualizada
    }
```

**`foto_equipo_cliente`** (`V58`, 2026-11-08) es la foto de cada unidad para su hoja de vida: solo PNG,
y los bytes en `imagen_documento`, como la firma. Va en tabla aparte de `equipo_cliente` para que el
equipo y sus listados no carguen nunca la foto. **No tiene borrado lógico**, como `firma_persona`:
quitar la foto borra la fila y deja la imagen, que el almacén no borra.

**`modelo` tiene nombre desde `V11`**, y hasta entonces no lo tenía: lo único legible que llevaba era
su registro INVIMA, que es un número de trámite **y es anulable**, de modo que cabía un modelo sin nada
que escribir en una fila. **Y desde `V62` (2026-11-28) el registro no es único**: `V5` lo había hecho
único creyendo que identifica a un modelo, pero el INVIMA registra un producto y el registro cubre varios
modelos —las tres piezas de mano NSK Pana-Max de la migración comparten uno—. El nombre es obligatorio y **único por `equipo`** —«Serie 3» puede ser de dos
marcas distintas, y la marca vive en `equipo`—, con índice parcial como el resto.

**`tipo_equipo` ya no dice cómo se verifica**: hasta el 2026-10-03 tenía `b_verificable`,
`n_tipo_verificacion` e `i_cantidad_datos`, y las tres se fueron en `V10`. El booleano era exactamente
«hay modalidad» —redundante por construcción— y las otras dos no pueden ser del tipo, porque valen
distinto según la magnitud.

```mermaid
erDiagram
    magnitud ||--o{ unidad_medida : "se expresa en"
    tipo_equipo ||--o{ verificacion_tipo_equipo : "se le verifica"
    unidad_medida ||--o{ verificacion_tipo_equipo : "con la unidad"
    verificacion_tipo_equipo ||--o{ punto_verificacion : "en los valores"
    magnitud {
        uuid k_id_magnitud PK
        varchar n_codigo_magnitud UK "llave natural"
        varchar n_nombre_magnitud UK
        boolean b_estado_activo
    }
    unidad_medida {
        uuid k_id_unidad_medida PK
        uuid k_id_magnitud FK
        varchar n_simbolo_unidad "UK POR MAGNITUD, no global"
        varchar n_nombre_unidad
        numeric d_factor_conversion "anulable, a la unidad base de su magnitud - V78"
        boolean b_estado_activo
    }
    verificacion_tipo_equipo {
        uuid k_id_verificacion PK
        uuid k_id_tipo_equipo FK
        uuid k_id_unidad_medida FK "y por ella su magnitud, desde V48"
        varchar n_modalidad_verificacion
        numeric d_tolerancia "en la unidad, anulable - V26"
        boolean b_estado_activo
    }
    punto_verificacion {
        uuid k_id_punto_verificacion PK
        uuid k_id_verificacion FK
        numeric d_valor "sin unidad: la declara su verificacion; puede repetirse - V74"
        integer i_orden "posicion en su verificacion, desde 1 - V74"
        boolean b_estado_activo
    }
```

**Un tipo se verifica en varias magnitudes**, y es la corrección del 2026-10-03: un termohigrómetro
mide temperatura **y** humedad relativa, con unidades, puntos y modalidades distintas. Con el modelo
anterior había que registrarlo como dos tipos de equipo. Las 20 magnitudes y 46 unidades las siembra
`V10` y **no hay pantalla que las administre**, igual que los países. Ver
[[dominio-equipo-mantenimiento]].

**Cada verificación lleva su tolerancia desde `V26`** (2026-10-14), en su unidad —±0,5 °C—, y
**anulable**: los tipos anteriores no la tienen, y sin ella la conformidad de una lectura dice «sin
tolerancia» en lugar de inventarse una. Pero la regla de conformidad **no vive aquí**: la lectura del
reporte copia la tolerancia al tomarse, por la misma razón que copia la unidad. Ver el apartado de
`report`.

### `V74` (2026-12-14): una lectura por punto, y los puntos en orden

**Decidido por el usuario el 2026-12-14.** En una verificación **por puntos** (`PATRON_CONSTANTE` y
`EQUIPO_CONSTANTE`) se toma **una lectura en cada punto**, y los puntos son una lista **ordenada que admite
valores repetidos**. Por tomas (`PATRON_EQUIPO_VARIABLE`) nada cambia. El motivo: «lecturas por punto» valía 1
en casi todas las verificaciones, y las cuatro que valían 2 —el oxímetro de pulso adulto y el pediátrico, en
%SpO2 y en lpm— eran un artefacto: el simulador recorre **85, 95, 98 y 98 %SpO2** y **80, 40, 80 y 140 lpm**, y
como una verificación no admitía dos puntos con el mismo valor (`UQ_punto_verificacion_activo`), la carga metió
el segundo 98 como «segunda lectura del punto 98».

- **Entra `punto_verificacion.i_orden`**, `NOT NULL`, con `CHK_punto_verificacion_orden` (`>= 1`) y el índice único
  **completo** `UQ_punto_verificacion_orden (k_id_verificacion, i_orden)`. Los puntos que ya había quedaron
  numerados por valor, los vigentes primero. El orden lo declara el catálogo y **no es el del valor**: 80, 40, 80,
  140 no se reordena. En el API el orden no es un campo: es la posición en la lista `puntos`.
- **Sale `UQ_punto_verificacion_activo`**, el parcial de `V10`/`V11`: un valor puede repetirse. El nuevo es completo
  y no cae en la trampa del `flush` de Hibernate porque los puntos solo se insertan con una verificación nueva y
  después solo se retiran. (El choque de Hibernate contra un índice parcial que la nota de deuda cuenta para los
  puntos desaparece con el índice; este lote no tocó el guardado en dos pasadas del adaptador. Ver
  [[deuda-tecnica-y-riesgos]].)
- **Salen `verificacion_tipo_equipo.i_cantidad_datos` y `CHK_verificacion_cantidad_datos`.** (Los diagramas de
  arriba decían `integer i_cantidad_datos "nulo si la modalidad es variable"` hasta el 2026-12-14.)
- **Los borradores** conservan en cada punto su lectura de menor `secuencia`, renumerada 1, dentro de
  `t_contenido`; las lecturas sin punto no se tocan, y una verificación de forma rara (`lecturas` que no es un
  arreglo, una `secuencia` que falta o no es un número) **se deja como está** en vez de tumbar el arranque.
  **Los reportes cerrados no se reescriben**: los que traen dos lecturas en un punto se siguen leyendo e
  imprimiendo como se firmaron, porque su `t_documento` conserva `verificaciones[].cantidadDatos` (campo
  heredado; los documentos nuevos lo escriben nulo, sin subir la versión del documento).
- **Medido el 2026-12-14 por la sesión principal sobre la base de desarrollo tras aplicarla**: Flyway en 74; 592
  puntos, 54 vigentes, todos con `i_orden` y ninguno repetido; el único borrador con dos lecturas en un punto
  quedó con una; la huella de los 7527 reportes cerrados (contenido y documento) es idéntica antes y después. El
  conteo de `CHECK` y de parciales está en «Las cifras». Mientras no se corrijan los datos de los oxímetros
  (fuera del repositorio), ninguna verificación de la base de desarrollo tiene todavía dos puntos con el mismo
  valor.
- **Lo que el esquema no cuida**: que una verificación por puntos tenga al menos uno, que las posiciones vayan 1,
  2, 3… sin huecos y que un reporte tome una sola lectura en cada punto lo cuidan el dominio y el servicio. El
  servicio rechaza la segunda lectura de un punto con 400 `ERR_SERVICE_REPORT_002`, y el dominio topa en 100 puntos
  vigentes por verificación y 20 verificaciones por tipo.

Ver [[decisiones-tecnicas-malphasos]], [[dominio-equipo-mantenimiento]] y [[dominio-reporte-servicio]].

### Los equipos patrón — 2 tablas: el patrón desde `V25` y con qué verificaciones se usa desde `V60`

```mermaid
erDiagram
    equipo_patron ||--o{ reporte_servicio : "se usa en: por su id dentro de t_contenido, desde V59"
    equipo_patron ||--o{ patron_verificacion : "sirve para, desde V60"
    verificacion_tipo_equipo ||--o{ patron_verificacion : "se hace con, desde V60"
    patron_verificacion {
        uuid k_id_verificacion PK "FK"
        uuid k_id_equipo_patron PK "FK, con indice propio"
    }
    equipo_patron {
        uuid k_id_equipo_patron PK
        varchar n_nombre
        varchar n_marca "anulable"
        varchar n_modelo "anulable - V29"
        varchar k_serie "UK entre los vigentes"
        varchar k_codigo_interno "anulable, NO unico - V29"
        varchar t_rango "texto: puede cubrir dos magnitudes - V29"
        varchar t_resolucion "V29"
        date f_calibracion "no despues del vencimiento - V29"
        varchar n_empresa_calibradora "V29"
        varchar n_certificado
        date f_vencimiento_certificado
        varchar k_huella_certificado "anulable, FK al PDF vigente - V77"
        boolean b_estado_activo
    }
```

Los aparatos de referencia **de la empresa**, contra los que se toman las lecturas. **No son
`equipo_cliente`**: no se instalan en un área de ningún cliente ni tienen hoja de vida, y mezclarlos
habría hecho de cada patrón una máquina de un cliente ficticio. El vencimiento del certificado es la
fecha que RF-40 y RF-41 necesitan; **quién la vigila sigue sin existir**. Ver
[[dominio-equipo-mantenimiento]].

**Desde `V29` lleva la ficha que el informe imprime** en su tabla de trazabilidad, toda opcional: los
patrones ya registrados no la tienen y uno hecho en casa no tiene modelo ni empresa calibradora. **El
código interno no es único**, y es una pregunta abierta y no una decisión: la serie ya lo es entre los
vigentes, y nadie ha dicho si el código de inventario puede repetirse. Ver [[deuda-tecnica-y-riesgos]].

**Desde `V60` (2026-11-19) el catálogo dice con qué patrones se hace cada verificación**, en
`patron_verificacion`, y un reporte solo ofrece esos. Decidido por el usuario: el ingeniero escogía entre
todos los patrones. Va a la **verificación** y no al tipo, porque un monitor tiene tres y cada patrón cae en
la suya, ni a la **magnitud**, porque dos tipos que miden masa no usan las mismas pesas y un patrón de apoyo
—el termohigrómetro de las pipetas— no mide la magnitud que se verifica. **Nació con los 83 pares que el
historial ya usó**, leídos del documento de cada reporte; el error que trae —el simulador de SpO2 en la
presión del monitor— se quita en el catálogo, porque una migración no distingue un error de un uso raro.
Sin borrado lógico: quitar un patrón de una verificación no es historia de nada.

### `V77` (2026-12-19): el PDF del certificado de un patrón, los certificados anteriores y las lecturas con IA — 3 tablas

**Decidido por el usuario el 2026-12-19**, con la arquitectura del mismo día: en Catálogo › Patrones se sube el PDF del certificado de calibración de un patrón; se guarda con él y, si el servidor tiene clave, la IA lo lee y **propone**, y una persona revisa contra el PDF y confirma. El porqué y las reglas, en [[decisiones-tecnicas-malphasos]].

```mermaid
erDiagram
    equipo_patron ||--o{ certificado_anterior_patron : "lo que salio al renovar"
    equipo_patron ||--o{ lectura_certificado : "cada subida del PDF"
    archivo_certificado ||--o{ equipo_patron : "PDF vigente"
    archivo_certificado ||--o{ certificado_anterior_patron : "PDF de uno anterior"
    archivo_certificado ||--o{ lectura_certificado : "PDF que se leyo"
    persona ||--o{ archivo_certificado : "quien lo subio"
    persona ||--o{ lectura_certificado : "quien leyo y quien confirmo"
    archivo_certificado {
        varchar k_huella PK "SHA-256 en hexadecimal minusculas"
        bytea b_contenido
        varchar n_nombre_archivo "saneado, hasta 200"
        integer i_paginas "1 a 30"
        integer i_tamano_bytes "1 a 20971520"
        timestamptz f_subido
        uuid k_id_operador "anulable, FK a persona, ON UPDATE CASCADE"
    }
    certificado_anterior_patron {
        uuid k_id_certificado_anterior PK
        uuid k_id_equipo_patron "FK"
        varchar n_certificado
        varchar n_empresa_calibradora "anulable"
        date f_calibracion "anulable"
        date f_vencimiento
        varchar k_huella_certificado "anulable, FK al archivo"
        timestamptz f_reemplazado
    }
    lectura_certificado {
        uuid k_id_lectura PK
        uuid k_id_equipo_patron "FK"
        varchar k_huella_certificado "FK al archivo"
        varchar n_estado "SUBIDA, PROPUESTA, FALLIDA o CONFIRMADA"
        varchar n_motivo "anulable, solo FALLIDA lo exige"
        varchar n_modelo "anulable, el modelo de IA que leyo"
        jsonb t_propuesta "anulable, dato nunca instruccion"
        jsonb t_confirmado "anulable, solo si CONFIRMADA"
        integer i_tokens_entrada "anulable"
        integer i_tokens_salida "anulable"
        timestamptz f_lectura
        uuid k_id_operador "anulable, FK a persona"
        timestamptz f_confirmado "anulable"
        uuid k_id_operador_confirmo "anulable, FK a persona"
    }
```

- **El certificado vigente sigue en `equipo_patron`**, donde lo leen los reportes, las órdenes y la carga; **solo gana `k_huella_certificado`**, nula si no se subió PDF o si el certificado se escribió a mano. Al renovar, lo que sale **se mueve** (no se duplica) a `certificado_anterior_patron` con su huella y con `f_reemplazado`.
- **El PDF va en la base** (`bytea`, una vez por su SHA-256, como `imagen_documento` de `V45`) y no en disco: no se puede regenerar como el PDF de un informe, y así entra en el respaldo diario. **Un archivo no se borra aunque nadie confirme su lectura**, porque puede estar citado por un anterior. El mismo PDF subido dos veces es una fila y dos lecturas.
- **`lectura_certificado` es el registro de cada subida**: su estado, lo que la IA propuso y lo que se confirmó (como `jsonb`, que se muestra como texto y nunca se interpreta), el modelo y los tokens. `n_modelo` no nulo marca una lectura que se pidió a la IA y es lo que cuenta para el **tope por hora**: el servicio la reserva, con su modelo, bajo un candado de PostgreSQL **antes** de llamar, de modo que las lecturas en curso cuentan.
- **Los `CHECK`, uno por regla**: la huella es de 64 hexadecimales en minúsculas, el nombre no está en blanco, de 1 a 30 páginas y de 1 byte a 20 MB; el número del certificado anterior no está en blanco; el estado y el motivo son de una lista cerrada (el motivo con `CASE`, porque el motivo es opcional y un `CHECK` pasa con `NULL`); **una lectura `FALLIDA` lleva motivo**; una lectura es `CONFIRMADA` si y solo si trae lo confirmado y cuándo —y sin confirmar no trae nada de eso, ni quién—; y los dos contadores de tokens van juntos y no son negativos.
- **Nueve índices, ninguno único**: sobre las tres foráneas hacia el archivo (`IX_equipo_patron_archivo_certificado`, `IX_certificado_anterior_patron_archivo`, `IX_lectura_certificado_archivo`), sobre las tres hacia `persona` (`IX_archivo_certificado_operador`, `IX_lectura_certificado_operador` y `IX_lectura_certificado_operador_confirmo`: dar cuenta a una ficha cambia su identificador en cascada desde `V56`, y sin índice cada cambio recorrería la tabla), y los de consulta (`IX_certificado_anterior_patron_patron` sobre el patrón y `f_reemplazado` descendente, `IX_lectura_certificado_patron` sobre el patrón y `f_lectura` descendente, e `IX_lectura_certificado_fecha`, para el tope por hora). **Los tres sobre archivo y los dos sobre `persona` entraron tras las revisiones**: `ForeignKeyIndexContractTest` falló en la revisión de QA por los tres del archivo (hallazgo Q1) y el revisor de código pidió los de `persona`.
- **Las tres foráneas hacia `persona` llevan `ON UPDATE CASCADE`**, con la misma forma que las demás desde `V56`. Las tres columnas de operador son anulables: un SuperUsuario sin ficha no tiene fila en `persona`.
- **Sin relleno**: ninguna fila cambia; los 16 patrones de la base de desarrollo nacieron con `k_huella_certificado` nulo y sin anteriores. No toca los documentos congelados (`t_documento`, `t_contenido`) ni el formato de carga (`contracts/carga/`): un patrón cargado entra sin PDF.
- **Lo que el esquema no cuida, y vive en el servicio**: que el archivo sea un PDF que se abre y no pida contraseña, que se confirme una lectura una sola vez y solo en su patrón (se bloquea la fila de la lectura y la del patrón), que un patrón retirado no reciba archivos ni confirmaciones, que la serie leída coincida con la del patrón o se confirme, y que el número de certificado nuevo decida si se **completa** (el mismo número) o se **renueva** (otro).
- **Medido el 2026-12-19** sobre la base de desarrollo tras aplicarla, con `psql` de solo lectura por esta pasada: Flyway en 77 (77 filas con éxito); **45** tablas, **66** foráneas —tres hacia `archivo_certificado`, ninguna compuesta—, **87** `CHECK` y **13** índices únicos parciales; los nueve índices de `V77` existen; **16** patrones, ninguno con huella. **Cita de QA, no medida por esta pasada:** `V77` ensayada dos veces sobre una copia de la base de desarrollo, aplica y deja 45 tablas, 66 foráneas y 87 `CHECK`, y los 16 patrones con sus incertidumbres idénticos byte a byte (índices de la copia 128 → 140 en la segunda). Una prueba que vacíe `equipo_patron` tiene que borrar antes las tres tablas nuevas.

### `V78` (2026-12-20): el factor de conversión de cada unidad de medida — 0 tablas, una columna

**Decidido por el usuario el 2026-12-19** («sí pasemos de miligramos a gramos la incertidumbre»), con las decisiones E1 a E4 del arquitecto; mergeada el 2026-12-20 con el visto bueno del usuario. El porqué y las reglas, en [[decisiones-tecnicas-malphasos]]: los certificados de masas declaran la U en miligramos y los patrones de masas se usan en verificaciones que miden en gramos y kilogramos, y el sistema guarda **una U por unidad** y no convierte al usarla.

- **Una columna y un `CHECK`**: `unidad_medida.d_factor_conversion numeric(24,12)`, **anulable**: cuántas unidades base de su magnitud vale una unidad. `CHK_unidad_medida_factor_conversion` exige que, si no es nulo, sea mayor que cero (un `CASE`: un `CHECK` pasa con `NULL`). **Nulo significa «no se convierte»**, no «vale uno».
- **Relleno por código de magnitud y símbolo** (`UPDATE … FROM magnitud`), **solo donde el factor es inequívoco**; entre paréntesis, la unidad base: masa (g) con mg 0,001, g 1 y kg 1000; volumen (mL) con µL, mL y L; longitud (mm) con mm, cm y m; tiempo (s) con s, min y h; corriente (mA) con µA, mA y A; tensión (mV); resistencia (Ω); potencia (W); flujo (mL/h) con mL/h, mL/min y L/min; presión (Pa) con kPa, bar, mmHg, psi y cmH2O; humedad relativa con «%» y «%HR» a 1. **31 factores**, todos exactos **salvo el de psi**, que lleva doce decimales (6894,757293168) porque el exacto no termina.
- **Sin factor, a propósito (15 de las 46 unidades)**: **temperatura** (°F no es un factor exacto de °C, y K es otra escala con otro origen), **frecuencia** (latidos y respiraciones por minuto no se convierten entre sí), **concentración** («%», ppm y mg/L no son equivalentes sin más) y las magnitudes de una sola unidad, donde no hay a qué convertir. Ver la fila de [[deuda-tecnica-y-riesgos]].
- **Lo que no toca**: ninguna incertidumbre guardada, ningún documento congelado y ningún formato de carga (`contracts/carga/` no lleva factores). **La conversión no ocurre al calcular**: ocurre al proponer una U desde un certificado y al cambiar la unidad en la ventana de revisión, y lo que se guarda es lo que una persona vio y confirmó; `incertidumbreEn(idUnidad)` no cambió.
- **La prueba de esquema** (`UnitConversionFactorSchemaTest`) comprueba cada factor sembrado contra la lista del diseño, que una unidad fuera de la lista queda nula y que el `CHECK` rechaza el cero y los negativos.
- **Medido el 2026-12-20** sobre la base de desarrollo tras aplicarla, con `psql` de solo lectura por esta pasada: Flyway en 78 (78 filas con éxito); **45** tablas, **66** foráneas, **88** `CHECK` y **13** índices únicos parciales; **31 de 46** unidades con factor; masa: mg 0,001, g 1, kg 1000. **Cita de QA, no medida por esta pasada:** `V78` ensayada sobre una copia de la base de desarrollo, aplica, los 31 factores son exactos, las otras 15 unidades quedan nulas y ninguna incertidumbre guardada se toca.


### La plantilla de calibración — 7 tablas: 6 desde `V70` (2026-12-10) y `tipo_equipo_calibracion` desde `V75` (2026-12-15)

```mermaid
erDiagram
    tipo_equipo ||--o| tipo_equipo_calibracion : "se calibra con, V75"
    plantilla_calibracion ||--o{ tipo_equipo_calibracion : "calibra a"
    plantilla_calibracion ||--o{ parametro_calibracion : "tiene"
    unidad_medida ||--o{ parametro_calibracion : "se mide en"
    parametro_calibracion ||--o{ prueba_calibracion : "se prueba con"
    prueba_calibracion ||--o{ punto_calibracion : "tiene"
    parametro_calibracion ||--o{ patron_parametro_calibracion : "se calibra con"
    equipo_patron ||--o{ patron_parametro_calibracion : "sirve para"
    equipo_patron ||--o{ incertidumbre_patron : "declara"
    unidad_medida ||--o{ incertidumbre_patron : "en la unidad"
    plantilla_calibracion {
        uuid k_id_plantilla_calibracion PK "V75; antes la llave era el tipo"
        varchar n_nombre "UK entre las vigentes, sin mayusculas ni espacios de borde - V75"
        varchar n_familia "BALANZAS o TERMOMETRIA, no cambia - V75"
        varchar t_metodo_calibracion
        boolean b_estado_activo "V75"
    }
    tipo_equipo_calibracion {
        uuid k_id_tipo_equipo PK "FK; un tipo en una calibracion como mucho"
        uuid k_id_plantilla_calibracion FK "con indice"
    }
    parametro_calibracion {
        uuid k_id_parametro_calibracion PK
        uuid k_id_plantilla_calibracion "FK, con indice - era k_id_tipo_equipo hasta V74"
        varchar n_nombre "UK entre los vigentes de la calibracion"
        uuid k_id_unidad_medida "FK"
        integer i_orden "UK entre los vigentes de la calibracion"
        boolean b_resolucion_en_cero
        boolean b_estado_activo
    }
    prueba_calibracion {
        uuid k_id_prueba_calibracion PK
        uuid k_id_parametro_calibracion "FK"
        varchar n_forma "EXACTITUD, REPETIBILIDAD o POSICIONES; UK por parametro"
        integer i_repeticiones
        numeric d_carga "solo POSICIONES"
        boolean b_estado_activo
    }
    punto_calibracion {
        uuid k_id_punto_calibracion PK
        uuid k_id_prueba_calibracion "FK"
        integer i_orden
        numeric d_valor "nominal que reproduce el patron; nulo en una posicion y en un punto libre"
        varchar n_posicion "solo en POSICIONES; con posicion no hay valor"
        numeric d_emp "mayor que cero"
        boolean b_emp_interpolado
        boolean b_estado_activo
    }
    patron_parametro_calibracion {
        uuid k_id_parametro_calibracion PK "FK"
        uuid k_id_equipo_patron PK "FK"
    }
    incertidumbre_patron {
        uuid k_id_equipo_patron PK "FK"
        uuid k_id_unidad_medida PK "FK"
        numeric d_incertidumbre "mayor que cero"
        numeric d_factor_cobertura "no menor que 1"
    }
```

Cómo se calibra cada tipo de equipo: **una sola solución para todos** y sin un módulo por tipo, de modo que
un tipo nuevo es un dato. Decidido por el usuario el 2026-12-10 tras analizar siete hojas de cálculo de
calibración. El porqué, en [[decisiones-tecnicas-malphasos]].

- **`plantilla_calibracion`**: **desde `V75` una calibración**, con identificador, nombre, familia y borrado lógico propios, y el
  método que imprime la portada. (**Decía** «una fila por tipo que alguna vez declaró su plantilla… Su llave es la del tipo, sin
  identificador propio», cierto hasta el 2026-12-14; y «El tipo se calibra si tiene parámetros vigentes»: ahora **se calibra el tipo que
  tiene fila en `tipo_equipo_calibracion`** y su calibración está vigente.) Ver la subsección `V75`, más abajo.
- **`tipo_equipo_calibracion`** (`V75`): con qué calibración se calibra cada tipo; el tipo es la llave primaria y por eso **un tipo está en
  una calibración como mucho**. Sin borrado lógico: es una asociación que se reescribe.
- **`parametro_calibracion`**: cada bloque del informe —«Presión arterial no invasiva», «Masa»—. **El nombre
  es único entre los vigentes de la calibración (hasta `V74`, del tipo), y no la unidad**: un monitor tiene dos bloques en lpm.
  `b_resolucion_en_cero` dice si la resolución entra dos veces en el presupuesto (la lectura y el cero), como
  en una báscula.
- **`prueba_calibracion`**: una de cada forma por parámetro, con las lecturas por punto que la forma pide;
  **el `CHECK` es un `CASE` con `ELSE false`**, porque un `CHECK` pasa con `NULL`. La carga es de la prueba de
  posiciones, de modo que es una sola.
- **`punto_calibracion`**: un valor nominal, el nombre de una posición **o ninguno de los dos** —un *punto
  libre*, desde `V71`; nunca los dos— y su
  error máximo permitido, absoluto y en la unidad del parámetro, con la marca de si se interpoló. Sin único
  por valor: una prueba de subida y bajada repite valores.
- **`patron_parametro_calibracion`**: con qué patrones se calibra cada parámetro, **el espejo de
  `patron_verificacion` (`V60`)**; sin borrado lógico.
- **`incertidumbre_patron`**: la incertidumbre expandida que declara el certificado vigente, **una por
  (patrón, unidad)**, con su factor de cobertura. Se reescribe entera, sin borrado lógico, y **se borra al
  cambiar el número del certificado** —regla de `ReferenceStandard`—. MalphasOS no convierte unidades: la U
  se declara en la unidad del parámetro donde el patrón se usa.

> **Decía hasta el 2026-12-11**: «un valor nominal **o** el nombre de una posición —nunca los dos ni ninguno—», con
> `CHK_punto_calibracion_valor_o_posicion`. **Falso desde `V71`**: la restricción se renombró a
> `CHK_punto_calibracion_posicion_sin_valor` y es un `CASE` que solo exige que, **con** posición, no haya valor y
> el nombre no vaya en blanco. Sin posición el punto vale con o sin nominal.

**`V71` (2026-12-11): un punto puede no tener valor nominal.** Decidido por el usuario el 2026-12-10: en una
calibración por comparación —termohigrómetro, termómetro de nevera, infrarrojo— nadie fija la temperatura; el
equipo y el patrón se leen en el momento y el error es la lectura del equipo menos la del patrón. El nominal solo
tiene sentido cuando el patrón **genera** el valor (simulador, pesas, volumen de una pipeta). **No hay tabla,
columna ni índice nuevos**: la restricción nueva solo afloja la de `V70`, así que ninguna fila existente puede
incumplirla y no hay relleno. **La lectura del patrón no es del catálogo y no pide columna**: la toma el
ingeniero en cada servicio y va en el contenido del reporte (ver más abajo). Que un punto libre esté solo en una
prueba de exactitud o de repetibilidad, y uno con posición solo en la de posiciones, cruza filas y lo cuida el
agregado, no el esquema; dos puntos libres se distinguen por su orden y `UQ_punto_calibracion_orden` ya los
hace únicos. Aplicada en la base de desarrollo el 2026-12-11: Flyway de 70 a 71 en 0,021 s, `punto_calibracion` con
0 filas, y `reporte_servicio` (7552) y `orden_trabajo` (2812) sin cambio según el informe de su aplicación.

Lo retirado se queda con `b_estado_activo` en falso, porque un borrador abierto puede citarlo; los cinco
únicos son parciales. Nada existente cambia: las seis nacen vacías, sin relleno. **No entra** la resolución
del equipo que se calibra ni las condiciones ambientales, que se toman en cada reporte.

### `V75` (2026-12-15): una calibración se define una vez y se le asocian tipos de equipo

**Decidido por el usuario el 2026-12-14.** Hasta `V74` la plantilla de calibración era de un tipo y el tipo era su llave primaria: «Báscula de piso» y «Báscula
de mesa» repetían la misma plantilla. Desde `V75` la calibración tiene identidad, **nombre** y **familia** —`BALANZAS` o `TERMOMETRIA`, fija en el código—, los
puntos son de ella, y los tipos se le asocian. Un tipo sin calibración no se calibra en el sistema. El porqué y las reglas, en [[decisiones-tecnicas-malphasos]].

- **`plantilla_calibracion` gana** `k_id_plantilla_calibracion` (llave primaria nueva), `n_nombre` (hasta 120, `CHK_plantilla_calibracion_nombre`: no en blanco), `n_familia`
  (`CHK_plantilla_calibracion_familia`, un `CASE` con `ELSE false`, porque un `CHECK` pasa con `NULL`) y `b_estado_activo` (`NOT NULL DEFAULT true`); **pierde**
  `k_id_tipo_equipo` con su llave primaria y su foránea. El índice único parcial **`UQ_plantilla_calibracion_nombre`** va sobre `lower(btrim(n_nombre)) WHERE b_estado_activo`: dos
  vigentes no se llaman igual sin mirar mayúsculas ni los espacios de los bordes, y una retirada no ocupa su nombre.
- **`parametro_calibracion.k_id_tipo_equipo` pasa a `k_id_plantilla_calibracion`**: la columna se renombra, su foránea se re-apunta y `IX_parametro_calibracion_tipo` se llama
  `IX_parametro_calibracion_plantilla`. Sus dos índices únicos parciales siguen, sobre la columna renombrada.
- **Tabla nueva `tipo_equipo_calibracion`** (`k_id_tipo_equipo` llave primaria con foránea a `tipo_equipo`; `k_id_plantilla_calibracion NOT NULL` con foránea a la calibración y
  `IX_tipo_equipo_calibracion_plantilla`). Sin borrado lógico.
- **Lo que hace con lo que ya existía**: el identificador de cada plantilla **es el de su tipo**, así que sus parámetros siguen apuntando al mismo valor y **no se reescriben**; su nombre
  es el del tipo, su familia se deduce de las magnitudes de sus parámetros vigentes (todos de masa, `BALANZAS`; todos de temperatura o humedad relativa, `TERMOMETRIA`), queda vigente si
  tiene algún parámetro vigente y **las vigentes quedan con su tipo asociado**. Una **retirada** (sin parámetros vigentes) nunca detiene la migración: queda retirada, sin tipo, `BALANZAS`
  si algún parámetro suyo es de masa y `TERMOMETRIA` si no.
- **La guarda** (patrón de `V10`) mira solo las plantillas con algún parámetro **vigente** y **detiene el arranque**, con un conteo por caso, en cinco: magnitudes mezcladas o fuera de las
  dos familias; masa con más de un parámetro vigente; masa cuyo único parámetro vigente no se llama «Masa» (si solo difiere en mayúsculas o espacios de los bordes se **renombra** a «Masa»);
  temperatura o humedad con una prueba de posiciones vigente; y dos vigentes que quedarían con el mismo nombre. Sin la guarda, cada una sería una calibración que la pantalla no puede guardar.
- **No toca** `tipo_equipo` ni los reportes (`t_contenido` y `t_documento`): un borrador cita parámetros y puntos por su identificador, que no cambia, y un informe cerrado dice lo que se imprimió ese día.
- **Medido el 2026-12-15 por la sesión principal sobre la base de desarrollo tras aplicarla, y repetido por esta pasada con `psql` de solo lectura**: Flyway en 75 (75 filas con éxito); 42 tablas, 58
  foráneas ninguna compuesta, 74 `CHECK`, 13 parciales. La única calibración, «Termohigrómetro digital» —un dato de ejemplo, no real—, quedó en `TERMOMETRIA`, vigente, con **1** fila en
  `tipo_equipo_calibracion` y **2** parámetros vigentes. **Los 7557 reportes tienen la misma huella antes y después** (dato de la sesión principal; esta pasada solo contó las filas: 7557) y el log
  del backend no trae errores.
- **Lo que el esquema no cuida, y vive en el servicio**: que la unidad de cada parámetro sea de una magnitud de la familia, que la prueba de posiciones sea solo de `BALANZAS`, que una calibración
  de `BALANZAS` tenga un solo parámetro llamado «Masa» y que un tipo con **borradores de calibración abiertos con datos** no entre, no salga ni se mueva de una calibración (`ERR_EQUIPMENT_029`).
  Un tipo no puede estar en dos calibraciones: eso sí lo cuida la llave primaria, y el servicio lo **mueve** en lugar de duplicarlo.
- **Una trampa que quedó anotada**: el nombre de un tipo solo es único tal como está escrito, e `UQ_plantilla_calibracion_nombre` ignora mayúsculas y espacios; dos tipos con plantilla vigente que difirieran
  solo en eso tumbarían `V75` (de ahí el quinto caso de la guarda). Y una prueba que borre `tipo_equipo` tiene que borrar antes `tipo_equipo_calibracion`.

Ver [[decisiones-tecnicas-malphasos]], [[dominio-equipo-mantenimiento]] y [[dominio-reporte-servicio]].

### Los protocolos de mantenimiento — 2 tablas, desde `V21`

Un protocolo es **una actividad reutilizable** —«Limpieza y desinfección»— que se escribe una vez y se
**asigna** a los tipos de equipo que la necesitan, con una **prioridad** que decide el usuario. Decidido
el 2026-10-10; ver [[hoja-de-ruta-producto]].

```mermaid
erDiagram
    protocolo ||--o{ protocolo_tipo_equipo : "se asigna a"
    tipo_equipo ||--o{ protocolo_tipo_equipo : "lleva"
    protocolo {
        uuid k_id_protocolo PK
        varchar n_nombre
        varchar n_clave "UK parcial entre vigentes"
        varchar t_descripcion
        boolean b_estado_activo
    }
    protocolo_tipo_equipo {
        uuid k_id_tipo_equipo PK
        uuid k_id_protocolo PK
        smallint i_prioridad "UK parcial por tipo"
        varchar t_indicacion "nula o con texto"
        boolean b_estado_activo
    }
```

**Tres cosas que no se ven en el diagrama:**

- **`n_clave` es el nombre sin mayúsculas, sin tildes y con los espacios colapsados**, y es lo que no se
  repite. **La calcula la aplicación** (`Protocol.clave`) y no la base: `unaccent` no es `IMMUTABLE` y
  no puede ir en un índice. La base solo exige que esté en minúsculas.
- **La prioridad va seguida —1, 2, 3— y eso no lo garantiza el esquema**: el índice parcial impide las
  repetidas y el `CHECK` las no positivas, pero los huecos los evita la aplicación, que la **deriva de la
  posición** en la lista que recibe.
- **La tabla de unión se escribe con SQL y no con JPA.** Reordenar fila a fila choca a mitad de camino
  con su propio índice parcial —que no se puede diferir—, así que se retiran todas las filas vigentes
  del tipo y se reactivan con su prioridad nueva, en la misma transacción. Es la tercera vez que un
  índice parcial obliga a imponer el orden en el adaptador.

## `work-order` — 3 tablas

```mermaid
erDiagram
    orden_trabajo ||--o{ aprobacion_orden : "una vigente, desde V54"
    orden_trabajo ||--o{ patron_orden_trabajo : "lleva a su visita, desde V60"
    tipo_equipo ||--o{ patron_orden_trabajo : "para los equipos de"
    equipo_patron ||--o{ patron_orden_trabajo : "se lleva en"
    patron_orden_trabajo {
        uuid k_id_orden_trabajo PK "FK"
        uuid k_id_tipo_equipo PK "FK, con indice propio"
        uuid k_id_equipo_patron PK "FK, con indice propio"
    }
    orden_trabajo {
        uuid k_id_orden_trabajo PK
        uuid k_id_sede FK "y por ella su cliente, desde V47"
        uuid k_id_ingeniero FK "anulable; se llamaba k_identificador hasta V42"
        uuid k_id_supervisor FK "a persona; anulable; el que la aprueba, V63"
        date f_fecha_mantenimiento
        varchar n_periodicidad "nula en un correctivo y solo en el, V69"
        varchar t_tipo_servicio
        varchar t_estado_ejecucion
        boolean b_estado_activo
        jsonb t_documento "la orden al ejecutarse, V49; nulo antes"
        boolean b_documento_tardio "congelada despues, por V49"
    }
    aprobacion_orden {
        uuid k_id_aprobacion PK
        uuid k_id_orden_trabajo FK "UK parcial: una vigente por orden"
        uuid k_id_supervisor FK "a persona, no a supervisor_cliente"
        uuid k_id_operador FK "quien tenia la sesion; nulo, el SuperUsuario"
        varchar k_huella_firma FK "a imagen_documento"
        timestamp f_aprobada
        boolean b_estado_activo "retirada al sustituir un reporte"
    }
```

**Desde `V54`, el 2026-11-01, una orden ejecutada se aprueba**, que es lo que permite facturarla. La
aprueba un supervisor de su cliente, en sitio —dibujando su firma en la sesión del ingeniero— o desde su
cuenta con la firma guardada. **No se copia nada**: el nombre está en `persona`, el cargo en
`supervisor_cliente` y la forma se deduce comparando operador y supervisor. La foránea del supervisor va
a `persona` y no a `supervisor_cliente` para que la aprobación siga valiendo si después lo relevan; que
lo fuera **al aprobar** lo comprueba el servicio. Ver [[dominio-orden-trabajo]].

> **Corregido el 2026-11-19: esa razón no se sostiene.** `supervisor_cliente` tiene borrado lógico, así que
> relevar a alguien no borra su fila y una foránea compuesta (supervisor, cliente) seguiría siendo válida. La
> razón que sí vale es otra: apuntar al par obligaría a copiar en la aprobación el cliente, que ya sale de la
> orden por su sede, y esa copia podría contradecirla. Lo vio el usuario preguntando por qué la tabla lleva dos
> foráneas a `persona`, y se dejó como está.

**Desde `V69` (2026-12-09) un correctivo no tiene periodicidad**, decidido por el usuario: es lo que se
dañó y se arregla en el momento, no se repite. `n_periodicidad` admite nulo, y `CHK_orden_trabajo_periodicidad`
la prohíbe en el correctivo y la exige en el preventivo y la calibración, con `CASE` y no con `OR` —un `CHECK`
se satisface con `NULL`—. La migración se la quitó a los correctivos que ya había —604 en desarrollo, de la
carga del sistema anterior—; los documentos congelados conservan la que imprimieron. Ver
[[decisiones-tecnicas-malphasos]].

**Desde `V63` (2026-12-03) la orden tiene un solo supervisor del cliente**, en `k_id_supervisor`: el único
que la aprueba y el que imprime su informe —hasta entonces salían todos los del cliente—. Va a `persona`, en
cascada al actualizar como todas las que apuntan allí desde `V56`, y no a `supervisor_cliente` por lo mismo
que la aprobación: la orden no guarda el cliente. Que supervise al cliente de la sede lo comprueba el
servicio. La migración rellenó las que había: la aprobada, con quien la aprobó; la de un cliente con un solo
supervisor vigente, con ese; las demás, vacías. Ver [[dominio-orden-trabajo]].

**Desde `V64` (2026-12-03) el código interno de un equipo es el comienzo de su identificador**, como el
número de reportes y órdenes, y no se guarda: `n_codigo_interno` (V16), el texto que escribía el cliente,
**salió**. Lo que había **pasó a la placa** (`n_no_inventario`), decidido por el usuario: sin placa la
ocupa, igual se queda uno, distinto se une con « · » —«`AF 07515 · LAB1`»—. En desarrollo, 2031 equipos con
código: 1341 sin placa, 12 iguales y 678 unidos, el más largo de 45 caracteres. El índice único
`UQ_equipo_cliente_codigo`, sobre `left(k_id_equipo_cliente::text, 6)`, no es parcial, como el del reporte;
quien registra un equipo elige otro identificador si el prefijo está tomado.

**Desde `V60` (2026-11-19) la orden dice qué patrones lleva a su visita, por tipo de equipo**, en
`patron_orden_trabajo`: las pesas de 5 kg para las pesa bebé y las de 20 kg para las de piso, en la misma
orden. Decidido por el usuario, que también decidió **dejar el tipo en la llave** aunque se pueda deducir del
equipo de cada reporte: es lo que deja repartir dos patrones del mismo uso entre dos tipos. Se cambian hasta
ejecutarla, y lo que el esquema no expresa vive en el servicio: que el patrón esté permitido para alguna
verificación activa de ese tipo, que esté activo y que el tipo tenga equipos en la orden. Cada patrón que
llega así a un reporte va marcado `desdeOrden` en su documento, y cambiar los de la orden solo toca esos.
**Todavía no hay código que la use**: es la tabla, con sus llaves; el servicio y las pantallas vienen después.

**Sus equipos no tienen tabla desde `V50`**: un equipo está en una orden si y solo si tiene en ella un
reporte activo, y el reporte apunta a la orden y al equipo. Hasta entonces los guardaba
`orden_trabajo_equipo`, identificada por el par y con el área en que estaba cada equipo al seleccionarlo;
el área la guarda ahora el documento de la orden al ejecutarse, y mientras no se ejecuta sus equipos no se
trasladan —regla del servicio—.

## `report` — 1 tabla, desde `V59`

```mermaid
erDiagram
    orden_trabajo ||--o{ reporte_servicio : "pone sus equipos, desde V50"
    persona |o--o{ reporte_servicio : "recibe, desde V55"
    equipo_cliente ||--o{ reporte_servicio : "se reporta en"
    imagen_documento |o--o{ reporte_servicio : "firma de quien recibe, desde V39"
    reporte_servicio {
        uuid k_id_reporte_servicio PK "su prefijo es el numero, V28"
        uuid k_id_orden_trabajo FK "UK parcial con el equipo: uno activo"
        uuid k_id_equipo_cliente FK "simple desde V50"
        varchar t_estado_reporte "BORRADOR o FINALIZADO"
        varchar t_resultado "columna: el listado de equipos lo filtra"
        timestamp f_finalizado "indice de la hoja de vida, V52"
        boolean b_estado_activo
        jsonb t_documento "el informe congelado al cerrar, V37 y V51"
        boolean b_documento_tardio
        varchar k_huella_firma_recibe FK "V39"
        timestamp f_firma_recibe "va con la huella"
        uuid k_id_recibe FK "persona registrada, V55"
        jsonb t_contenido "lo que el reporte dice, V59"
    }
```

**Desde `V59` (2026-11-19) el reporte es una fila.** Lo que dice —los seis textos, las dos verificaciones al
ingreso, quien recibe sin cuenta, los pasos del protocolo, los accesorios y, por verificación, sus patrones y
sus lecturas— va en **`t_contenido`**, un documento con su versión dentro. Hasta entonces eran cuatro tablas
hijas —`dato_verificacion` (`V9`), `paso_reporte` (`V22`), `patron_verificacion_reporte` (`V30`) y
`accesorio_reporte` (`V31`)— y quince columnas, que el adaptador conciliaba fila por fila con un orden de
escritura obligatorio. Decidido por el usuario al revisar el esquema completo, con un artifact que dibuja
cada cambio sobre el diagrama: el reporte se lee y se escribe entero, y nadie lo consulta campo a campo.

```json
{ "version": 1,
  "falla": null, "diagnostico": null, "causa": null, "repuestos": null,
  "procedimientos": "...", "observaciones": "...",
  "ingreso": { "fisico": {"estado": "CONFORME", "observacion": null}, "operativo": null },
  "recibe": { "nombre": "...", "cedula": "...", "cargo": "..." },
  "pasos": [ {"protocolo": "<uuid>", "estado": "HECHO", "nota": null} ],
  "accesorios": [ {"nombre": "Estuche", "conforme": true, "observacion": null} ],
  "verificaciones": [ {"id": "<uuid>",
                       "patrones": [ {"id": "<uuid>", "desdeOrden": false} ],
                       "lecturas": [ {"punto": "<uuid> o null", "secuencia": 1, "patron": 98.0, "equipo": 95.0} ]} ] }
```

**Qué se queda como columna, y por qué**: solo lo que la base usa. El identificador —su prefijo es el número
impreso, con índice único—, la orden y el equipo —foráneas y un reporte activo por equipo de la orden—, el
estado y la fecha de cierre —el `CHECK` del cierre y el índice del último cierre de la hoja de vida—, el
**resultado** —el listado de equipos filtra en SQL los `FUERA_DE_SERVICIO`—, quien recibe registrado y su
firma con su fecha —foráneas a `persona` e `imagen_documento`; por la segunda el almacén sabe qué huella
está en uso— y el documento congelado con su marca de tardío.

**Una sola fuente para cada momento, sin ningún dato dos veces.** `t_contenido` dice lo que es del reporte
—qué se midió, con qué patrón, qué paso se marcó—; lo que es del catálogo —el nombre de un paso, la unidad,
la tolerancia, el valor de un punto, la ficha de un patrón— se lee en vivo mientras es borrador y de
`t_documento` al cerrarse. Es la regla de `V51` llevada a todo el reporte.

**Solo lo vigente**, y es una excepción consciente a «aquí nada se borra», decidida por el usuario: una
lectura corregida o un accesorio quitado no se guardan. Lo retirado lo era dentro de un borrador, el informe
nunca lo imprimió, y un reporte cerrado no se edita: se sustituye, y el sustituido se queda entero. En
desarrollo eran 58 lecturas retiradas, y ningún paso, patrón ni accesorio.

**Los identificadores de las piezas no se guardan: se derivan** de lo que ya las hace únicas dentro del
reporte —un paso por su protocolo, un patrón por su verificación, una lectura por verificación, punto y
número, un accesorio por su posición— con `UUID.nameUUIDFromBytes`, de modo que el API sigue devolviendo el
mismo `id` de cada lectura sin ocupar sitio en el documento.

**Lo que la base dejó de garantizar** y vive en el agregado: que la lectura esté en un punto de su
verificación —era la última foránea compuesta del esquema—, que la verificación, el patrón y el protocolo
existan, que no se repita una lectura ni un paso, que los textos no estén en blanco y los valores del
ingreso sean los suyos, y que un valor quepa en ocho cifras enteras —era el `numeric(12,4)` de la tabla, y
es regla de `VerificationReading` desde ese día—. **Lo que sigue mirando**: la forma del documento
—`CHK_reporte_servicio_contenido` exige la versión numérica y los tres arreglos— y dos `CHECK` que cruzan
columna y documento: quien recibe es una persona registrada **o** un nombre escrito, y una firma lleva su
fecha y a alguien que la diera.

> **La trampa del `NULL`, otra vez.** La primera versión de esos `CHECK` comparaba
> `jsonb_typeof(t_contenido -> 'pasos') = 'array'`, y un documento **sin** la clave entraba: `jsonb_typeof`
> de una clave que falta es `NULL`, y un `CHECK` que da `NULL` pasa. Lo cazó el ensayo de la migración sobre
> una copia de desarrollo, no una lectura; va con `IS NOT DISTINCT FROM`.

**«¿En qué reportes se usó este patrón?»**, que `V51` quiso poder contestar si un certificado resulta malo,
se contesta con `@>` sobre `IX_reporte_servicio_contenido`, un índice GIN `jsonb_path_ops`. Sobre la copia de
desarrollo da los mismos 175 reportes que el join de antes.

**Y una prueba ata la migración al código**: `ReportContentMigrationTest` sube un esquema a `V58` con un
reporte que tiene de todo, aplica `V59` y exige que el documento que escribe la migración sea **igual** al
que escribe `ServiceReportPersistenceMapper` al leerlo y volver a guardarlo.

> **Lo que esta sección decía hasta `V59`**: cinco tablas, con las dos verificaciones al ingreso como
> columnas fijas «porque todo reporte las lleva», quien recibe como texto libre en tres columnas, y las
> filas de lecturas, patrones y accesorios retiradas en lugar de borradas. Las decisiones de fondo siguen
> —el ingreso son dos entradas fijas, quien recibe puede no estar registrado—; lo que cambió es dónde
> viven. Ver [[dominio-reporte-servicio]] y [[decisiones-tecnicas-malphasos]].

### `t_contenido` versión 2 y `t_documento` versión 3 (2026-12-10, lote 2 de la calibración) — sin cambio de tablas

**El lote 2 no añadió ninguna migración: la base seguía en `V70`, con 41 tablas, y ninguna columna ni
restricción cambió** (la siguiente, `V71`, entró el 2026-12-11 y solo afloja una restricción de `punto_calibracion`) (comprobado: ningún archivo de `db/migration` entra en el diff del lote, `1ec4bf77..2869ee15`).
Lo que cambió es **lo que dos columnas `jsonb` de `reporte_servicio` pueden contener**, y por eso se anota aquí:

- **`t_contenido` pasa de la versión 1 a la 2.** La 2 añade la clave `calibracion`
  —`{ condiciones: {temperaturaInicial, temperaturaFinal, humedadInicial, humedadFinal, presion}, parametros:
  [{id, unidad, resolucion, patrones: [...], puntos: [{id, lecturas: [{secuencia, valor}]}]}] }`—, **nula en un
  reporte que no calibra**. El código **lee la 1 y la 2** y **escribe siempre la 2**; una fila de la 1 se lee
  sin la sección y **no se rellena**: pasa a 2 la próxima vez que se guarde. El ejemplo de arriba, con
  `"version": 1`, es la forma de `V59` y sigue siendo válida; la clave nueva va a su lado.
- **Desde el 2026-12-11 (`V71`, sin cambiar la versión) cada punto del bloque admite una clave `lecturaPatron`**,
  opcional: la lectura del patrón en un punto libre. Un punto lleva `lecturaPatron`, `lecturas` o las dos —al
  menos una—; el documento sigue en la versión 2 porque una fila vieja, sin la clave, se lee igual. `t_documento`
  sigue en la 3 y el valor de un punto congelado puede ser nulo.
- **Desde el 2026-12-11 (sin migración, sin cambiar la versión) un parámetro puede quedarse solo con su
  resolución**: con la lista de puntos vacía, que es como se anota antes de medir y como se vacía una tabla
  tomada mal. Antes el servicio y el agregado rechazaban un parámetro sin lecturas; la resolución, en cambio, es
  obligatoria siempre. Los patrones del parámetro se quedan. Ver [[decisiones-tecnicas-malphasos]].
- **El patrón de un parámetro copia su ficha, su incertidumbre `U`, su factor `k` y la unidad de la `U`**
  (`idUnidad`) el día que se elige. **Es una excepción a «una sola fuente para cada momento»** de más arriba:
  la regla de `V51` —mientras es borrador, el catálogo; al cerrar, el documento— sigue para todo lo demás, pero
  la `U` de un certificado se borra del catálogo al renovarlo (`V70`) y el cálculo de lo ya medido depende de
  ella. Por la misma razón el patrón de una calibración **no** se lee de `incertidumbre_patron` al calcular.
- **`t_documento` pasa de la versión 2 a la 3**, y un informe de calibración cerrado congela además la plantilla
  del tipo tal como estaba el día del cierre: método, parámetros, pruebas y puntos con su EMP, la regla
  `ACEPTACION_SIMPLE` y el cálculo `GUM-1`. Los documentos de la 1 y la 2 se leen igual, con la sección nula.
  **(Desde el 2026-12-11 el cierre escribe la versión 4**, que añade además lo calculado: ver la subsección
  siguiente. Decía que el documento se quedaba en la 3, cierto hasta ese día.)
- **No se guarda nada calculado** —error, desviación, incertidumbre, conformidad— **mientras el reporte es
  borrador**: se recalcula del contenido y de la plantilla. (**Corregido el 2026-12-11**: al cerrar, lo calculado
  se congela en `t_documento` versión 4. Decía «no se guarda nada calculado» sin más, cierto hasta ese día.)
  **Y no hay `CHECK` sobre el bloque**: `CHK_reporte_servicio_contenido` sigue pidiendo solo la
  versión numérica y los tres arreglos de `V59`; la forma del bloque la valida el agregado.

*(Esta sección decía, hasta el 2026-12-10, que el documento tenía la versión 1 y no mencionaba la
calibración: cierto hasta ese día.)*

### `t_documento` versión 4: lo calculado, congelado al cerrar (2026-12-11) — sin cambio de tablas

**Tampoco este cambio añade migración**: la base sigue en `V72` con 41 tablas (comprobado: ningún archivo de
`db/migration` entra en el diff `53368458..ba77c2ca`; el directorio tiene 72 archivos, el último
`V72__client_email_order.sql`, contados el 2026-12-11). `ReportDocument.VERSION` pasa a **4** y el cierre de
cualquier reporte escribe esa versión. **El `CHECK` de la columna no cambia** —solo mira la versión como número y
los arreglos de `V59`—, así que lo que cambia es lo que el `jsonb` puede contener. La 4 añade dos claves:

- **`resultadosCalibracion`**, nula en un reporte que no calibra, en un borrador y en los documentos de las
  versiones 1 a 3: `{ puntosTotales, puntosCompletos, obsoletos, huerfanos, hayNoConforme, faltantes,
  parametros: [{ id, obsoleto, idPatron, patrones: [{ id, uTipica, vigente, otraUnidad }], pruebas: [{ id,
  puntos: [{ id, referencia, completo, resultado: { media, error, desviacion, lecturas, uRepetibilidad, uPatron,
  uResolucion, uResolucionEnCero, uCombinada, uExpandida, conforme, marcado, impreso: { media, error,
  desviacion, uExpandida } } }] }] }] }` (los nombres son los de los records de `CalibrationResults`, leídos el
  2026-12-11). Los números van como texto —el `toPlainString()` de cada uno—, para no perder los ceros de la
  derecha. **Solo lo calculado**: lo medido sigue en `t_contenido` y la plantilla en `calibracion`, y los tres
  juntos componen la lectura.
- **`equipo.rango`**, el rango del modelo (`V67`), ausente en los documentos de las versiones 1 a 3.

Un documento de la versión 3 con calibración **se sigue leyendo**: se recalcula contra su plantilla congelada y el
día de su cierre. Ninguno existe en desarrollo, y el camino se conserva como deuda anotada en
[[deuda-tecnica-y-riesgos]]. El informe técnico no cambia su HTML con la 4, y su PDF guardado sigue valiendo (su
clave es la huella del HTML). Ver [[decisiones-tecnicas-malphasos]].

**Desde `V73` (2026-12-11 por la tarde) el bloque `empresa` del documento lleva una clave más, `aclaracionCalibracion`**,
copiada de `empresa.t_aclaracion_calibracion` al componerse, **sin subir la versión**: un documento de las versiones 1
a 4 anterior a `V73` no la trae y se lee nula, y se vuelve a escribir con `null` sin inventar un texto. El informe de
calibración la imprime y el técnico no, y la huella del HTML del técnico no cambia.

## Las foráneas compuestas: ya no queda ninguna

**Desde `V59` (2026-11-19) el esquema no tiene ninguna.** La última era la de `dato_verificacion` con
(verificación, punto) → `punto_verificacion`, que impedía una lectura en el punto de otra verificación, y
salió con la tabla: las lecturas viven en el documento del reporte y esa regla es del agregado. Admitía el
caso nulo sin regla extra —`MATCH SIMPLE` no comprueba una foránea compuesta con alguna columna nula—, que
es lo que dejaba pasar la lectura sin punto de la modalidad variable.

(Eran **dos** hasta `V50`, el 2026-10-28: la del reporte contra el puente impedía un reporte de un equipo
que la orden no incluyó, y salió con el puente. **Cuatro** hasta `V47`: la de la orden con su cliente
impedía una orden en una sede de otro cliente, y dejó de hacer falta cuando la orden dejó de guardar su
cliente. Y **tres** hasta `V48`: la de la verificación con su magnitud impedía medir temperatura en %HR, y
salió porque la magnitud es la de la unidad. Las cuatro salieron por lo mismo: dejó de haber dos datos que
pudieran contradecirse.)

## Los 13 índices únicos parciales, y por qué son parciales

> **Decía 12 hasta `V74`**: `V75` (2026-12-15) añade `UQ_plantilla_calibracion_nombre`, sobre `lower(btrim(n_nombre)) WHERE b_estado_activo`: es parcial porque una calibración retirada
> no ocupa su nombre. Medido el 2026-12-15 con `pg_indexes` (únicos con `WHERE`): **13**. La lista que sigue es la de antes de `V74` y de `V75`.

> **Decía 13 hasta `V73`**: `V74` (2026-12-14) quitó `UQ_punto_verificacion_activo`, porque un valor puede repetirse
> entre los puntos de una verificación, y puso en su lugar `UQ_punto_verificacion_orden`, que es único **completo**.
> Medido el 2026-12-14 con `pg_indexes` (únicos con `WHERE`): **12**. La lista que sigue es la de antes de `V74`:
> **`UQ_punto_verificacion_activo` ya no existe**, y de los «ocho» que la nota cuenta más abajo, esa razón de ser
> parcial ya no la comparte ese índice.

> **Decía 8 hasta `V69`**: `V70` añadió cinco —`UQ_parametro_calibracion_nombre`, `UQ_parametro_calibracion_orden`, `UQ_prueba_calibracion_forma`, `UQ_punto_calibracion_orden` y `UQ_punto_calibracion_posicion`—. Medido el 2026-12-10 con `pg_indexes` (únicos con `WHERE`): **13**. La lista y la razón que siguen son las de los ocho anteriores, y valen igual para los cinco.

`UQ_reporte_servicio_activo`, `UQ_punto_verificacion_activo`, desde `V11`
`UQ_modelo_nombre_activo_por_equipo`, desde `V21` `UQ_protocolo_clave_activo` y
`UQ_protocolo_tipo_equipo_prioridad_activa`, desde `V25` `UQ_equipo_patron_serie_activo`, desde `V35`
`UQ_equipo_patron_codigo_interno_activo` y desde `V54` `UQ_aprobacion_orden_activa`. (**Corregido el
2026-11-19**: hasta `V59` estaban también `UQ_dato_verificacion_activo`, `UQ_patron_verificacion_reporte_activo`
y `UQ_paso_reporte_protocolo`, que salieron con sus tablas; y la lista no nombraba el de `V54`, que la tabla
de cifras sí contaba.)
(Decía **cinco**: cierto hasta el **2026-10-10**; **siete** hasta el **2026-10-14**, y **ocho** hasta el
**2026-10-16**. **Corregido el 2026-10-28**: la lista nombraba nueve y no traía el de `V35`, de modo que
eran diez desde el 2026-10-17, como ya decía la tabla de cifras. Vuelven a ser nueve con `V48`, que quitó
`UQ_verificacion_magnitud_activa_por_tipo` con la magnitud de la verificación: esa regla vive ahora solo
en el agregado. Y diez otra vez con `V51`.) **`UQ_reporte_servicio_numero`, de `V28`,
no está en la lista y no es un olvido**: es único y no parcial, porque un número impreso no se recicla.
**`UQ_correo_cliente_orden`, de `V72`, tampoco está en la lista y tampoco es un olvido**, por la razón contraria
a la de los parciales: es único **completo**, porque la posición de un correo retirado no se reutiliza.
**Ni `UQ_telefono_cliente_orden`, de `V76`** (2026-12-18), por lo mismo. Los ocho llevan `WHERE b_estado_activo`, y la razón es la misma
en todos: **aquí nada se borra**. Una restricción normal impediría volver a dar de alta algo que se
retiró, de modo que reconfigurar hacia atrás sería imposible.

**Y cobran un precio**: Hibernate vacía los `INSERT` antes que los `UPDATE`, así que
sustituir una fila activa por otra equivalente choca contra el índice. Un índice **parcial** no se
puede declarar diferido —`DEFERRABLE` es de las restricciones, y una restricción `UNIQUE` no admite
`WHERE`—, así que el orden se impone en el adaptador con un `saveAndFlush` intermedio —o, en la asignación de
protocolos del 2026-10-10, con SQL en dos pasos—. Lo pagaron dos módulos:
`report` el 2026-09-27 y `equipment` el 2026-10-03, donde llevaba **latente** porque ninguna prueba lo
ejercía. Ver [[stack-spring-boot-4-particularidades]].

**Corregido el 2026-10-17: había una salida que esta nota no veía.** Decía que «una restricción no
admite `WHERE`», y eso es cierto de `UNIQUE` pero **no de `EXCLUDE`**: una restricción de exclusión
admite `WHERE` **y** `DEFERRABLE INITIALLY DEFERRED`, y con `USING btree (col WITH =)` dice lo mismo que
un índice único parcial. `V40` la usa para el correo principal —`EX_correo_principal_por_persona`—,
porque cambiar de principal son dos `UPDATE` en el mismo flush y Hibernate no garantiza su orden: diferida,
se comprueba al confirmar. **Hay una prueba que lo demuestra quitando el `DEFERRABLE`**, y su primera
versión no lo demostraba: con el correo nuevo detrás en la lista Hibernate actualizaba primero el viejo y
pasaba igual sin diferir. Los ocho índices de arriba podrían migrarse a esta forma; no se ha hecho.

**Y otra corrección del mismo día**, que el guion de esta nota cazó al volver a pasarlo: el diagrama de
`equipment` seguía dibujando `tipo_equipo.t_formato_reporte`, que `V33` retiró el 2026-10-16 al
abandonar los formatos `MPx`. Llevaba un día caducada, y nadie había vuelto a correr el guion.

## Lo que el esquema **no** dice

Veinte reglas de negocio no están aquí y viven en los servicios, y no por descuido: el esquema no
puede expresarlas. «No abrir un área en una sede cerrada» exige mirar otra fila; «el punto pertenece al
tipo del equipo reportado» son cuatro saltos desde `equipo_cliente`. Y hay una tercera categoría: una
restricción que el esquema **podría** expresar y que **no debe**, porque congelaría el otro lado — ver
[[congelar-una-referencia-historica]].

## Lo que falta

- ~~**El vencimiento de calibración** no tiene columna~~. **Falso desde `V25`** (2026-10-14): RF-40 y
  RF-41 hablan del vencimiento de los **equipos patrón**, y `equipo_patron.f_vencimiento_certificado` es
  esa fecha. Lo que falta ya no es una columna sino **quién la vigile**: no hay tareas programadas en el
  backend, y la única que la lee es la pantalla del catálogo de patrones y el cierre de un reporte.
- **El filtrado por dueño no necesitó ninguna columna nueva**, y esta línea decía lo contrario. Decía
  que «no existe: ninguna tabla lleva columna de pertenencia que el API use para recortar lo que un
  usuario ve». **Construido el 2026-10-04 sin migración**: la pertenencia ya estaba, repartida entre
  `representante_legal` —cuya llave compuesta permite que una persona represente a varios clientes— y
  el hecho de que `persona.k_identificador` **es** el identificador que asigna Keycloak. Lo que el
  esquema no tiene, y sigue sin tener, es una columna que lo diga en un solo sitio: el camino del dato
  al dueño son hasta tres saltos y los recorre la capa de aplicación. Ver [[filtrado-por-dueno]].
- **La firma digital** no tiene tablas todavía. (Esta línea decía también «la hoja de vida como entidad»: **la hoja de vida no es una entidad** y no tiene tabla; lo que sí la tiene desde `V12` es su historial, `intervencion`. Ver [[hoja-de-vida]].)

## `intervencion_externa` (V61, 2026-11-23)

Lo que se le hizo a un equipo **fuera de MalphasOS** —otra empresa, o antes de usar el sistema—: una fila por
intervención, colgada de `equipo_cliente`. Cuándo (`f_realizada`), qué tipo (`t_tipo_servicio`: los tres de
un reporte más `OTRO`), qué se hizo, qué empresa (`n_empresa`), y opcionales cómo quedó (`t_resultado`) y el
certificado del tercero (`n_documento`). Retirar es `b_estado_activo`; `f_registrada` la pone la base. Que la
fecha no sea futura no va como `CHECK` —`now()` no es inmutable—: lo comprueba el dominio. Un índice por
(equipo, fecha) encabeza la foránea. La hoja de vida y el listado de equipos la leen junto con los reportes
cerrados; ver [[hoja-de-vida]].

**`V66`, el 2026-12-05**, le añade un tipo y una columna. `t_tipo_servicio` admite `VERIFICACION_METROLOGICA`
—una verificación de un laboratorio externo, que no es una calibración— y crece de 11 a 24 caracteres para
caberle. Y `n_otro_tipo` dice **qué fue** un `OTRO`: solo se admite en las de ese tipo y no en blanco
(`CHK_intervencion_externa_otro_tipo`). Que las nuevas de tipo Otro lo traigan lo exige el dominio y no el
esquema: las anotadas antes no lo tienen y siguen valiendo.


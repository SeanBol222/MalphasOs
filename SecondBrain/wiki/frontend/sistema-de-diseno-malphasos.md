---
name: sistema-de-diseno-malphasos
description: El manual de marca traducido a decisiones de interfaz: tokens, contrastes medidos, radio cero, escala de 8, estados por peso y no por color, y las dos extensiones propias
tags: [frontend, diseno, marca, accesibilidad, "describe:malphasos"]
source: Documentation/FrontendDesign/BrandManual/ y DeclaracionDeDisenoFrontend.tex
estado: estable
updated: 2026-12-20
---

# Sistema de diseño de MalphasOS

**La autoridad es el _Manual de Marca_ v1.0**, en `Documentation/FrontendDesign/BrandManual/`. Esta nota no decide: traduce el manual a lo que hace falta para escribir una interfaz. **Donde discrepen, manda el manual**, salvo en las dos extensiones que se señalan al final.

Su regla de desempate, literal: **ante una duda que el manual no resuelva, prevalece el criterio más sobrio: menos color, más estructura.**

## Tokens

| Token | Hex | Uso |
|---|---|---|
| `ink` | `#201E1D` | Texto principal |
| `brand-black` | `#2D2B2B` | Superficies oscuras; paso 900 de la escala neutra |
| `paper` | `#F3F2F2` | Fondo |
| `accent` | `#EC3013` | Bordes, anillo de foco, iconos de alerta, texto grande |
| `accent-700` | `#AE1800` | **Texto en acento y relleno de la acción principal** |

Escalas de nueve pasos, del manual:

- **Neutra** `#F8F4F4` `#EAE7E7` `#D7D3D3` `#BAB6B6` `#9B9797` `#7D7979` `#605D5D` `#444141` `#2D2B2B`
- **Acento** `#FFF2EF` `#FFE0D9` `#FFC4B8` `#FF9783` `#FF563C` `#DD2B0F` `#AE1800` `#7C1405` `#4D170E`

**`#6b6866` no se usa en la interfaz.** Es `mainGray`, un gris de los documentos LaTeX que no existe en la marca. Para texto secundario van los pasos de la escala neutra. Ver `Documentation/wiki/forma/paleta-de-colores.md` en la wiki de `Documentation/`.

## Contraste: los números, medidos

El manual trae su propia regla —`#EC3013` no se usa para texto de párrafo sobre papel; para texto en acento va `#AE1800` (paso 700)— y funciona:

| Combinación | Contraste | AA texto normal (4,5:1) |
|---|---|---|
| `#201E1D` sobre papel | 14,86:1 | ✅ |
| `#2D2B2B` sobre papel | 12,60:1 | ✅ |
| `#AE1800` sobre papel | 6,41:1 | ✅ |
| `#EC3013` sobre papel | 3,76:1 | ❌ |
| Papel sobre `#EC3013` | 3,76:1 | ❌ |
| **Papel sobre `#AE1800`** | **6,41:1** | ✅ |

Para elementos **no textuales** el umbral es 3,0 y `#EC3013` da 3,76:1: **ahí cumple**, y se queda donde el manual lo pone.

> ⚠️ **El botón es el caso que el manual no nombra.** Describe la acción principal como «relleno acento». Con `#EC3013` de relleno, la etiqueta da 3,76:1 y **el control más repetido de la aplicación no alcanza AA**. Por eso el relleno usa `accent-700`. No es corregir el manual: es su propia regla —el acento puro no sostiene texto encima— aplicada a un caso que no listó.

## Forma

| Aspecto | Regla |
|---|---|
| Radio de esquina | **Cero**, en todo: botones, campos, tarjetas, imágenes |
| Alineación | Siempre a la izquierda. No se centra ni se justifica |
| Espaciado | Múltiplos de **8 px** |
| Retícula | 12 columnas, medianil 24 px, márgenes 48 px |
| Área táctil | **Mínimo 44 × 44 px** en todo control accionable |
| Iconografía | **Lucide**, trazo 2 px, esquinas rectas, 16 / 20 / 24 px. En tinta; en acento sólo para alertas |

44 no es múltiplo de 8 y no pasa nada: es una **superficie mínima de interacción**, no una medida de maquetación.

## Tipografía

Una sola familia: **Archivo**. Sustitutas donde no esté disponible: Helvetica Neue, luego Arial.

| Rol | Peso | Interlineado |
|---|---|---|
| Display y títulos | 700 | 0,95 – 1,05 |
| Subtítulos | 600 | 0,95 – 1,05 |
| Cuerpo | 400 | 1,5 – 1,6 |
| Etiquetas | 600 | — |

**Medida máxima de lectura: 70 caracteres.** Tamaño base del cuerpo **16 px**: por debajo, los navegadores móviles amplían al enfocar un campo y producen un salto visual que confunde.

## La regla que más cambia una interfaz

> **Los estados operativos —vencido, en curso, cerrado— se distinguen por peso tipográfico y por regla, no por colores nuevos.**

Va contra el reflejo de las insignias de colores. **Una orden vencida no se pinta de rojo.** El acento señala acciones y alertas; **no clasifica estados**. Es coherente con el límite que el manual impone al acento: **nunca más del 10 % de una composición**.

Cuando aparezca la tentación de añadir un verde de «correcto» o un ámbar de «pendiente», la respuesta del manual ya está escrita: menos color, más estructura.

## Componentes que el manual ya especifica

- **Acción principal**: relleno `accent-700`, etiqueta a la izquierda.
- **Acción secundaria**: contorno de 2 px, sin relleno.
- **Campos**: radio cero, borde de 1 px, foco en acento.

**spartan/ui hay que re-vestirlo.** Sus plantillas traen esquinas redondeadas y una escala de color propias, y el manual exige radio cero y su paleta. Cada componente que se incorpore se re-viste antes de usarse — que el código viva en el repositorio es precisamente lo que lo hace posible.

## Tono de los textos, que es un requisito

El manual fija el tono de voz, y eso aterriza en **RNF-17**:

| | |
|---|---|
| **Sí** | Directo e instructivo. «Orden cerrada. Próximo mantenimiento: 14 días.» |
| **No** | Entusiasta o publicitario. «¡Felicidades, lo lograste!» |

Los mensajes de error siguen ese tono: dicen **qué pasó y qué hacer**, sin disculpas ni exclamaciones. «Esta orden ya se ejecutó y no admite cambios», no «¡Ups! Algo salió mal».

## Accesibilidad

**WCAG 2.1 nivel AA, declarado y verificado.** La ERS pide accesibilidad (RNF-12) sin fijar nivel; sin nivel el requisito no tiene criterio de aceptación. El analizador automático corre sobre cada pantalla dentro de las pruebas de integración, y un fallo rompe la batería.

La razón de automatizarlo está aprendida aquí: **una regla declarada y no ejercitada envejece sola** — ver [[regla-traslado-mismo-cliente]], donde una regla se dio por construida un día entero sin estarlo.

Lo que la comprobación automática **no** cubre y exige ojo humano: el orden de lectura, la claridad del lenguaje y la utilidad real para un lector de pantalla.

## Se marca lo obligatorio, no lo opcional (2026-09-26)

La primera versión hacía lo contrario: cada campo que no era obligatorio llevaba debajo la palabra «Opcional.». En un formulario con tres, eso son **tres líneas de ruido** para decir que no pasa nada, y el ojo se acostumbra a saltarlas.

La convención, invertida por decisión del usuario:

| | |
|---|---|
| **Obligatorio** | `*` en la etiqueta, en `accent-700`, más `aria-required="true"` en el control |
| **Opcional** | nada |
| **Una vez por formulario** | «Los campos marcados con `*` son obligatorios» |

**El asterisco solo no basta y por eso van las tres cosas.** Un símbolo es información visual: quien no ve la pantalla se enteraría por `aria-required`, y quien lo ve pero no conoce la convención, por la leyenda. El `*` va con `aria-hidden="true"` para que un lector no lea «asterisco» en cada etiqueta.

## Un componente que el manual no nombra: el campo que predice (2026-09-26)

**El manual especifica el desplegable, y con 249 países o 1.350 ciudades el desplegable no sirve**: hay que recorrerlo con la vista, adivinar la inicial, y en un teléfono se abre una rueda infinita. Va contra RNF-02 —minimizar la entrada manual— y contra RNF-05, la carga cognitiva.

`app-buscador` es un campo de texto que predice sobre el catálogo, y sus tres decisiones tienen porqué:

| Decisión | Por qué |
|---|---|
| **Sin escribir nada, solo lo ya usado** en este navegador | Abrir el campo y encontrarse mil opciones no ayuda. El historial vive en `localStorage`, por decisión del usuario: instantáneo, sin consultas, y empieza vacío |
| **Al escribir, busca en el catálogo completo** | Si solo buscara entre lo usado, el primer cliente de Boyacá no se podría registrar nunca |
| **No inventa valores** | El backend exige un identificador que exista. Un texto que no case deja el campo vacío y el formulario lo rechaza diciendo por qué |

**Corregido el 2026-10-26: «el formulario lo rechaza» solo era cierto en un campo obligatorio.** Ahí lo
rechaza el `required`, porque el valor queda vacío. En uno **opcional** no lo rechazaba nada: el
formulario se guardaba sin el valor que quien escribió creía haber puesto. Desde ese día el campo puede
ser su propio validador con `[rechazaSinCoincidencia]="true"`, que deja el control con
`sinCoincidencias`. **Se activa por campo y no para todos**: el país del alta de un cliente se guarda
así a propósito —«Wakanda» se avisa y el cliente entra sin país, con una prueba que lo fija—, y
cambiarlo es otra decisión. Lo usa el cliente del alta de un representante o un encargado. Y el campo
avisa al formulario **en cada tecla**, aunque el valor no cambie: quien reaccione a un cambio de valor
lo filtra con `distinctUntilChanged`.

**Se compara sin tildes y sin mayúsculas.** Quien teclea «medellin» en un teléfono espera encontrar Medellín, y no hacerlo es la queja más segura de este tipo de campo.

### El mismo campo sirve para una lista cerrada de texto

La **tecnología predominante** de un tipo de equipo usa este campo aunque el backend la guarde como **texto libre** y no como referencia a un catálogo. El truco es que el identificador de cada opción **es su nombre**: el formulario envía la tecnología tal cual y a la vez rechaza lo que no esté en la lista.

**Es una lista cerrada por decisión del usuario**, y la restricción vive solo en el frontend — el servidor aceptaría cualquier cosa. Lo que evita es real: con texto libre, la misma tecnología acaba escrita de cuatro maneras —«electronica», «Electrónica», «ELECTRONICO», «electro»— y agrupar por ella deja de servir. Para autorizar una nueva **se edita `tecnologias.ts`**: es vocabulario, no dato.

**Lo que la empresa ya usa cuenta como autorizado y va primero.** Dos razones: su grafía vale más que cualquier lista escrita de antemano, y sin eso abrir un tipo registrado con una tecnología que no esté en la lista dejaría el campo en blanco y el formulario inválido sin explicar nada.

> **Hubo un modo libre** —aceptaba cualquier texto y usaba las opciones como sugerencias— construido y **retirado el mismo día**, el 2026-09-26, al decidirse que la lista fuera cerrada. Un modo sin ningún uso es mantenimiento a cambio de nada.

**Es un `ControlValueAccessor`**, de modo que los formularios reactivos lo usan con su `formControlName` y sus validadores como cualquier otro control. Lo contrario sería un campo que obliga a tratarlo distinto en cada pantalla, y ya son seis.

**Accesibilidad, que aquí no es opcional**: `role="combobox"` con `aria-expanded`, la lista con `role="listbox"`, `aria-activedescendant` apuntando a la opción resaltada, y flechas, Enter y Escape. Sin `aria-activedescendant`, quien no ve la pantalla escribe a ciegas. Está todo fijado por pruebas.

**Y un hallazgo del entorno**: el corredor de pruebas de Angular **no expone `localStorage`** —acceder a él da `undefined`—, aunque sí expone `document`. El navegador lo tiene, así que lo que falta es el doble, y vive en `src/testing/almacenamiento.ts`. Es también la razón de que cada acceso vaya envuelto en producción: si el propio corredor puede no tenerlo, una ventana privada tampoco.

## Las piezas comunes tienen nombre (2026-10-10)

Hasta la segunda tanda del rediseño —la «sala de control», ver [[hoja-de-ruta-producto]]— el aspecto
de cada pantalla vivía en cadenas de utilidades repetidas: **el botón principal estaba escrito igual en
47 sitios**. Desde entonces son piezas con nombre en la capa `components` de `styles.css`:

| Pieza | Qué es |
|---|---|
| `titulo-pagina`, `titulo-seccion` | 40 px en escritorio, 32 en teléfono, peso 800 y apretado; y el de bloque, 20 px |
| `boton-primario`, `boton-secundario` | Relleno `accent-700` con texto blanco; blanco con borde de tinta |
| `campo` | Blanco sobre el papel, borde `neutral-500`: lo que se escribe se distingue de lo que se lee |
| `tabla` | Superficie blanca, cabecera en versalitas `neutral-700` sobre `neutral-100`; **en un teléfono se desplaza dentro de su caja** |
| `superficie` | El bloque blanco de una ficha o un formulario |

Dos reglas que salieron de hacerlo:

- **El área táctil no entra en las piezas.** `min-h-tactil` se sigue escribiendo en cada control, porque
  es lo que comprueban las pruebas de cada pantalla: metido dentro de `.boton-primario` esas pruebas
  seguirían en verde sin demostrar nada. Una prueba de `design-system.spec.ts` lo exige.
- **Un botón desactivado tiene que leerse**: WCAG lo exime, pero un botón ilegible no dice por qué no
  se puede pulsar. Con `neutral-700` sobre `neutral-300` daba **4,4:1**; va `neutral-800`.

Y lo que destapó: **las tablas anchas empujaban la página en un teléfono** —el listado de equipos medía
704 px a 390 de ancho, el de personas 534—. Lo tapaba el menú en fila, que ya desbordaba por su cuenta.

## Los botones con icono y sin borde de la ficha de la orden (2026-12-16)

Pedidos por el usuario con las maquetas `Orden-Firmas` y compañeras (decisión D4 del 2026-12-15) y mergeados por `720edd3b`. **Tres clases nuevas en `styles.css`**, para la ficha de la orden y nada más —**los demás
botones de la aplicación no cambian**—: `boton-suave` (fondo `neutral-200`, para lo que se hace a menudo: firmar un reporte, descargar los informes), `boton-plano` (sin fondo, para ver) y `boton-fuerte` (rojo, para lo
que cierra una etapa: firmar un área o la orden, ejecutarla). Los tres llevan icono, **sin borde**, peso 600 o 700 y un fondo de paso distinto solo en `:hover:not(:disabled, [aria-disabled='true'])`.

- **Un botón apagado no lleva fondo ni borde**: `transparent` y texto en `neutral-700`, que sigue pasando AA sobre blanco, para que no parezca que se puede pulsar. Vale para `disabled` y para `aria-disabled='true'`, que
  es lo que se usa donde el foco no se puede perder (WCAG 2.4.3).
- **El relleno del fuerte es `accent-700`**, no `accent`: es la segunda extensión propia de abajo, aplicada otra vez, porque `#EC3013` no alcanza AA como relleno.
- **Ninguna de las tres fija el área táctil**: `min-height` se escribe en cada control (44 px), como con las demás piezas comunes. La prueba de `design-system.spec.ts` lo exige para las seis clases, y otra comprueba el
  fondo, el peso del apagado y el contraste.

## El pie negro de las ventanas sobrepuestas (2026-12-18)

Decidido por el usuario el 2026-12-17: el pie de abajo, con los botones finales, **es de tinta en las 18 ventanas sobrepuestas** (el de las altas de personas gustó y se generaliza), y en los dos visores de PDF **solo en teléfono**. **Dos clases comunes nuevas** en `styles.css`, más la que ya existía:

- **`pie-de-ventana`**: fondo `ink`, un solo hueco de 8 px entre botones, y lo que acompaña a los botones —la leyenda de los obligatorios, la cuenta de lo marcado— en `neutral-400` (**8,27:1** sobre la tinta), con el asterisco en `accent-500` (**5,26:1**: el `accent-700` de las etiquetas da 2,32:1 sobre negro, por eso lo que va en el pie no lleva su color escrito).
- **`boton-claro`**: el que no es el principal sobre la tinta —sin fondo, letra de papel y filo `neutral-700`—. «Cancelar» no puede ser el secundario blanco con borde de tinta: sobre el negro sería un bloque blanco más pesado que el principal.
- **`boton-fuerte`** (de la sección anterior) es el principal del pie, en rojo. **Un solo rojo a la vez** por pantalla o ventana; «Patrones de la orden» y la ventana del usuario no tienen botón rojo.
- **Un apagado sobre la tinta va en gris sin fondo, `neutral-500` (5,75:1)**: el `neutral-700` de sobre blanco da 2,55:1 sobre la tinta y no se lee. (Corrige, para el pie, «`neutral-700`» de la sección de los botones de la ficha de la orden, que sigue valiendo sobre blanco.)
- **Todo botón del pie lleva icono** —ver [[arquitectura-frontend-malphasos]] para la pieza `shared/icono/icono.ts`— y **nunca un chulo**: «Guardar» con el disquete.
- **El rótulo de un botón del pie no se parte** (`white-space: nowrap`); en teléfono «Cancelar» conserva su ancho y el principal toma el resto.
- El contraste del `boton-claro` y del apagado sobre negro está medido y lo fija `design-system.spec.ts`.

## Las piezas de las tres pantallas rediseñadas (2026-12-18)

Del rediseño de Personas, Empresa e Importar datos (maquetas aprobadas por el usuario el 2026-12-17); el detalle de lo construido está en [[arquitectura-frontend-malphasos]]:

- **Cabecera con cajas y franja de tinta** (la ficha de una persona, distribución B, elegida por el usuario: la misma arquitectura que la ficha de la orden) y **recuadros que filtran** en la lista de personas, con **tarjetas** en teléfono. **Un solo rojo a la vez**: «Editar datos» en rojo y, al confirmar un retiro, el rojo pasa a «Confirmar retiro».
- **Bloques numerados con su estado** (las altas, Empresa, Importar): cada bloque dice a la derecha «Completo», «Opcional» o lo que le falta, y el estado «Completo» lleva un chulo que **no es un botón**; el botón final queda apagado hasta tener lo obligatorio.
- **Panel de tinta a un lado**: «Así sale en los documentos» en Empresa (la vista del membrete, igual al papel) y «Estado de la carga» en Importar, con **una barra de tres tramos** y una frase de lo que sigue; baja debajo de los bloques cuando no cabe al lado, **por ancho del contenedor**.
- **Botones sin chulo**: cada acción lleva su icono propio —lupa en «Validar», bandeja en «Aplicar», disquete en «Guardar» **también en Personas, las altas y Empresa**, aunque sus maquetas mostraran el chulo (decisión del usuario, 2026-12-18)—.
- **La contraseña generada va en letra de ancho fijo (`font-mono`) solo dentro de su recuadro**: **es la única excepción a la familia única de la marca (Archivo)** y está **pendiente de confirmar con el usuario**.

## Las piezas de Clientes y de Sedes y áreas (2026-12-18 y 2026-12-19)

Del rediseño de la ficha del cliente, la lista de clientes, la ficha de la sede y la del área (maquetas aprobadas el 2026-12-17); las reglas de código están en [[arquitectura-frontend-malphasos]]:

- **Editar es una ventana sobre la ficha**, no una página: «Editar sede», «Renombrar área», «Registrar equipo» y «Contactos en los documentos», con el pie negro de las demás ventanas. La página de antes se conserva para un enlace guardado.
- **«Nueva área» es un botón con desplegable**, y «Nueva sede» y «Registrar» van planos. Un solo rojo a la vez.
- **Cerrar un área pide confirmación**, con tres casos: sin equipos (cierra), con equipos activos (explica el 409 y ofrece «Pasar equipos a otra área») y ya cerrada. La ventana de pasar equipos pinta el resultado **equipo por equipo**.
- **Las cajas para escoger los contactos de los documentos van sin chulo** cuando están marcadas (el constructor lo decidió así; la maqueta «Contactos» dibuja uno): **por confirmar con el usuario**.
- **Una fila de la lista de supervisores se reacomoda en un teléfono**: el nombre con base de 7rem y los botones bajan juntos; a 390 px caben lado a lado.

## La ventana de leer un certificado (2026-12-19)

Maqueta aprobada por el usuario («sí me gusta como se ve, construye»), con hojas «La ventana del patrón», «Paso 1», «Paso 2», «Teléfono · revisar lo leído» y «Los estados». Reglas de código en [[arquitectura-frontend-malphasos]]:

- **Tres pasos**: escoger el PDF (solo PDF y hasta 20 MB, comprobado antes de enviar, con el aviso «Qué pasa con el archivo»); revisar lo leído al lado del PDF, con cada dato diciendo de qué página salió y qué había antes y «Ver en el PDF» que lleva el visor a esa página; y un resumen de lo guardado, que si fue renovación dice que el anterior pasó a «Certificados anteriores».
- **Sin clave, la ventana cambia de texto**: se titula «Subir el PDF del certificado», el botón es «Subir el PDF», el paso 2 se llama «Escribir los datos» y en vez del aviso de envío dice «Nada sale del servidor». Con clave el botón es «Leer un certificado nuevo».
- **«REVISE» y su casilla**: lo dudoso lleva la marca y «Ya la comparé y está bien»; para guardar basta resolver lo vacío obligatorio y lo marcado. La línea de estado (`role="status"`, hermana del aviso, nunca dentro) dice cuántas cosas faltan y cuáles.
- **Estados**: «El servicio de lectura no respondió. El patrón no cambió.» y «Puede intentarlo de nuevo o escribir los datos a mano, con el PDF al lado.»; el 429 dice cuándo volver a intentar.
- **Pie negro con icono en cada botón y sin chulo**, como las demás ventanas; el foco vuelve al botón que abrió. En teléfono «Datos | PDF» alterna las dos mitades.
- **Diferencias con la maqueta que se aceptaron sin arreglar** (las vio QA): la U sale «0,3» donde el certificado dice «0,30» (el contrato la lleva como número); los botones apagados no llevan relleno gris; el foco dibuja su marco en el aviso de la serie y en «Se guardó…»; la línea de estado y los avisos van en una banda sobre el pie; la leyenda dice «Los campos marcados con * son obligatorios.»; en teléfono la ventana no ocupa toda la pantalla. **La ventana del patrón conserva «Renovar el certificado», el aviso de vencimiento y la rejilla de dos columnas de hoy**: la maqueta dibuja cuatro y sin ese botón.
- **A 200 % de zoom en una pantalla de doble densidad la página del PDF se ve algo blanda** (el visor limita a 3 píxeles por punto) y a 390 px hay 2 px de desplazamiento lateral dentro del visor: anotado, sin arreglar.

### Lo que cambió el 2026-12-20, con la conversión de unidades (`76f617cc`)

Sin maqueta nueva: una nota de texto y un número que cambia dentro de la ventana aprobada. **Cada fila de incertidumbre tiene su desplegable de unidad** (la maqueta la dibujaba como texto fijo); con una unidad propuesta ofrece solo esa y las convertibles a ella, y si no hay otra es texto fijo. Bajo la fila queda la nota «Convertida desde …» (con coma y sin ceros finales) o, si no coinciden la unidad escogida por la IA y la escrita en el certificado, la advertencia de que la fila es dudosa. Mientras no se sabe la unidad, la fila dice «…» y «Guardar» queda apagado. **El aviso de «no se pudo revisar ahora»** (503) dice «Vuelva a intentarlo en unos N segundos. El archivo sigue aquí.», con «Reintentar»; visto por QA a 1440 y a 390 px sin desplazamiento lateral. Reglas de código en [[arquitectura-frontend-malphasos]].

## Las dos extensiones propias

Señaladas como tales porque el manual manda:

1. **Retícula en teléfono.** El manual fija 12 columnas y márgenes de 48 px pensando en escritorio y no resuelve anchos estrechos. En teléfono: **4 columnas y márgenes de 16 px**, conservando el medianil de 24 y la escala de 8. Hace falta porque la aplicación es **móvil primero**: el teléfono del ingeniero no es un caso degradado, es el principal.
2. **Relleno de la acción principal** con `accent-700`, por el contraste de arriba.

## Notas relacionadas

[[arquitectura-frontend-malphasos]] · [[hoja-de-ruta-producto]] · [[regla-traslado-mismo-cliente]]

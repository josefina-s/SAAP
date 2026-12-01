# RAG de SAAP: cómo funciona y por qué está diseñado así

Documento explicativo del agente con RAG (generación aumentada por recuperación) de SAAP. Sirve para entender el recorrido completo, justificar cada decisión técnica y preparar la revisión con el tutor y el capítulo de análisis y diseño de la tesis.

- **Fecha:** 2026-11-28.
- **Qué cubre:** el recorrido de un material desde que se sube hasta que el asistente responde una consulta, los criterios de elección de cada componente y el nivel de evidencia de cada uno.
- **Documentos relacionados:** `docs/12-plan-rag.md` (plan, decisiones y registro de cambios), `docs/13-cambios-rag-qdrant.md` (lista de cambios por archivo), `pruebas/rag/experimento/` (script y resultados del experimento de chunks) y `pruebas/rag/examen/` (examen del RAG).
- **Estado de las mediciones:** las cifras de este documento salen de la primera corrida del experimento de chunks (2026-11-27), hecha con un examen **borrador sin revisar** de 35 preguntas con respuesta y 9 fuera del material. Una pregunta equivale a casi 3 puntos porcentuales: las diferencias chicas son orientativas, no concluyentes.

---

## 1. Qué problema resuelve el RAG

El modelo de lenguaje (Kimi) no conoce los apuntes del estudiante. Hay dos formas de que responda sobre ellos:

1. **Mandarle el apunte entero en cada pregunta.** Es caro, lento y llena la respuesta de ruido; un apunte largo ni siquiera entra bien.
2. **Mandarle solo los fragmentos relevantes.** Eso es RAG: primero se **recupera** lo relevante y después la IA **genera** la respuesta usando solamente eso.

Esto además cumple la regla del proyecto: el asistente explica un tema **solo con el material que el estudiante agregó a su biblioteca** y cita de cuál salió; si no está en el material, no responde.

Para recuperar lo relevante hace falta **buscar por significado y no por palabras exactas**. Para eso se usan embeddings.

## 2. Conceptos básicos

### 2.1 Chunk (fragmento)
Un trozo del texto de un material, de unos 800 caracteres (más o menos un par de párrafos). El material se parte porque un único vector por apunte entero sería un promedio de todos sus temas y no se parecería a ninguna pregunta concreta. Con trozos chicos, cada vector representa una idea.

### 2.2 Embedding (vector)
Una lista de números que resume **de qué habla** un texto. En SAAP son **512 números** por texto, calculados por el modelo `text-embedding-3-small` de OpenAI. El modelo aprendió, entrenándose con muchísimo texto, a dar listas parecidas a textos de significado parecido, aunque no compartan palabras. Un número aislado no significa nada; lo que importa es el vector completo.

Ejemplo real de un vector guardado en Qdrant (fragmento de «seguridad en dispositivos» sobre copias de seguridad de bases de datos): empieza `[0.0427, 0.0421, 0.1004, -0.0002, 0.0191, 0.0552, 0.0544, -0.0327, …]` y sigue hasta 512 números.

### 2.3 Similitud coseno
Mide cuán parecidas son las «direcciones» de dos vectores. Con texto va, en la práctica, de 0 (sin relación) a 1 (hablan de lo mismo). Los vectores de OpenAI vienen **normalizados** (largo 1; se comprobó en Qdrant: norma 1,0), así que el coseno se reduce a multiplicar los números de a pares y sumar.

Ejemplo ilustrativo en 2 dimensiones: «backup incremental» = (0,9; 0,1), «copia de seguridad parcial» = (0,8; 0,2) y «receta de pasta frola» = (0,1; 0,9). Las dos primeras apuntan casi en la misma dirección (coseno alto); la tercera apunta a otro lado (coseno bajo). Con 512 dimensiones la idea es la misma.

### 2.4 Lo esencial
La pregunta y los fragmentos se convierten **con el mismo modelo**, de modo que queden en el mismo «espacio» y se puedan comparar. Buscar es encontrar los fragmentos cuyo vector se parece más al de la pregunta. **El score que devuelve la búsqueda no es la probabilidad de que la respuesta esté ahí: mide qué tan parecido es el tema.**

## 3. Mapa general

```
FASE A: preparar el material (una vez por material, a pedido del estudiante)
 archivo ─► texto ─► limpieza ─► chunks ─► embeddings ─► Qdrant
 (disco)  (PDFBox  (quita      (800 con   (OpenAI,      (vector + texto
          /POI)    diagramas)  100 de     512 números)  + datos)
                               superpos.)

FASE B: consultar (en cada pregunta)
 pregunta ─► Kimi clasifica ─► vector de la pregunta ─► Qdrant (top 5, ≥ 0,30, solo del usuario)
          ─► Kimi redacta con esos fragmentos ─► respuesta + fuentes (las agrega el sistema)
```

## 4. Fase A: del archivo a la biblioteca

### 4.1 Subir el archivo (`POST /api/materiales`)
`MaterialService` valida la extensión permitida y guarda el archivo en `uploads/<usuario>/<materia>/<uuid>.ext`; la ficha del material (título, materia, unidad, estado) va a MongoDB. Subir **no indexa nada**: el material queda `SIN_INDEXAR`. El archivo en sí nunca sale de la máquina.

### 4.2 Agregar a la biblioteca (`POST /api/materiales/{id}/indexar`)
Lo atiende `IndexadorMaterial.agregarAlCorpus`, en el mismo pedido (sin hilos ni colas). Antes de empezar comprueba que el material sea del usuario autenticado (si no, 404), que tenga texto extraíble (PDF, Word, PowerPoint, `.txt`, `.md`; si no, 409), que no se esté procesando ya (409) y que Qdrant responda (si no, 503, sin gastar extracción ni embeddings). Luego lo marca `INDEXANDO` y ejecuta los pasos 4.3 a 4.7.

### 4.3 Extracción del texto
- **Qué hace:** `ExtractorTextoDocumentos` convierte el archivo en texto plano con una línea en blanco entre párrafos. PDF con Apache PDFBox (detecta párrafos con `setParagraphEnd`), Word y PowerPoint con Apache POI (cada párrafo, tabla o cuadro de texto es un bloque; el rótulo «Diapositiva N» va pegado a su texto). `.txt` y `.md` con código propio (`ExtractorTextoLocal`).
- **Por qué así:** al principio la extracción la hacía el servicio de archivos de Kimi, que dejó de funcionar (devolvía 400 con cualquier archivo); se pasó a extracción local (decisión del 2026-11-24). **Criterios:** sin costo, sin API, el archivo no sale de la máquina y el código es explicable. Se descartó Apache Tika (una sola librería que lee todo) porque es una caja negra con decenas de dependencias.
- **Cuidados:** tope de páginas y de caracteres, protección contra archivos comprimidos maliciosos, y los problemas que el estudiante puede resolver (PDF con contraseña, demasiado largo) se le muestran tal cual.
- **Límites conocidos:** no hay OCR (un PDF escaneado sin nada de texto queda en `ERROR` con un mensaje claro, y uno que es casi todo imágenes queda en la biblioteca con un aviso; ver sección 8, punto 8); las tablas de un PDF salen como celdas sueltas; en las tablas de Word con celdas de varias líneas se generan fragmentos mezclados (ver sección 9).

### 4.4 Limpieza
- **Qué hace:** `LimpiadorDeTexto` se aplica a PDF, Word y PowerPoint (no a `.txt` ni `.md`, donde un dibujo o una tabla puede ser intencional). Tres reglas conservadoras: (1) descarta las líneas de pura decoración (sin ninguna letra ni número: `+-----+`, `|`, `├──┼──┤`); (2) en una caja con texto (`|  TECNOLOGÍA RAID  |`) saca los bordes de los extremos y deja el texto; (3) pasa las flechas dibujadas (`──>`, `<──`) a `→` y `←`, porque el orden de los pasos es información. No toca líneas con texto sin bordes, listas, rangos ni las tablas que arma el propio extractor.
- **Por qué:** entre el 5% y el 22% del texto de algunos Word y PDF eran bordes que no dicen nada: ocupaban lugar en los fragmentos, diluían el vector y le llegaban a Kimi como ruido. Casi todo lo que decía un diagrama se repite en el texto corrido.
- **Evidencia:** los fragmentos con restos de bordes bajaron de 14 a 1 en los Word grandes. Su efecto sobre los aciertos es **inconcluso** (diferencia de 1 pregunta), así que se justifica por legibilidad y menos ruido, no por una mejora de precisión comprobada.

### 4.5 Fragmentación (`Fragmentador`)
Algoritmo, en este orden de preferencia:
1. Se separa el texto en párrafos por línea en blanco. Un salto de línea simple no corta (los PDF suelen cortar renglones a mitad de oración).
2. Se juntan párrafos en un fragmento mientras el contenido propio no pase de **800 caracteres**.
3. Si **un solo párrafo** pasa de 800, se corta al final de la última oración (`.`, `?` o `!` seguido de espacio) que esté en la segunda mitad del máximo; si no hay, en el último espacio.
4. Cada fragmento arranca con los **últimos 100 caracteres del anterior** (la superposición), empezando en una palabra entera. Por eso un fragmento puede llegar a unos 900 caracteres (en Qdrant se observó uno de 861).

Las decisiones y su evidencia están en la sección 6.

### 4.6 Embeddings (`OpenAiEmbeddings`)
- Se manda **solo el texto del fragmento** (sin el título del material), en lotes de 64 textos por pedido a `POST {base}/embeddings`, con `model: text-embedding-3-small`, `dimensions: 512` y `encoding_format: float`.
- La respuesta se reordena por el campo `index` y se verifica que haya un vector por texto y que cada uno tenga 512 números.
- El nombre del modelo con sus dimensiones (`text-embedding-3-small-512`) se guarda en cada fragmento, porque vectores de configuraciones distintas no se pueden comparar.
- **Acá salen a un tercero (OpenAI) los fragmentos del material.**
- Está detrás de la interfaz `ProveedorEmbeddings` (con una versión simulada para los tests, que nunca llaman a las APIs reales).

### 4.7 Guardado en Qdrant (`QdrantAlmacenVectorial`)
Cada fragmento se guarda como un *punto* en la colección `saap_corpus` (512 dimensiones, distancia coseno):

| Parte | Contenido |
|---|---|
| **id** | UUID calculado a partir del material y el número de fragmento: guardar dos veces el mismo fragmento lo reemplaza |
| **vector** | Los 512 números |
| **payload** | `usuario_id`, `materia_id`, `unidad_id`, `material_id`, `titulo`, `orden`, `modelo` y el **texto** del fragmento |

El texto va junto al vector porque el vector solo sirve para buscar; a Kimi se le manda el texto. La colección tiene índices de payload en `usuario_id`, `materia_id` y `material_id` para filtrar rápido.

**Orden de operaciones al reindexar:** primero se calculan todos los vectores, **recién después** se borran los fragmentos viejos del material y se guardan los nuevos; así, si algo falla antes, no se pierde lo anterior.

### 4.8 Estados y fallas
El material pasa por `SIN_INDEXAR` → `INDEXANDO` → `EN_CORPUS`, o `ERROR` con un motivo. Si falla la extracción o los embeddings, queda `ERROR` con el mensaje «Ocurrió un error al intentar cargar tu material, intenta más tarde» (el detalle técnico queda en el log del backend), fuera del corpus, con sus fragmentos viejos borrados, y se puede reintentar. Si Qdrant no responde, el material conserva su estado anterior y se responde 503.

## 5. Fase B: la consulta (`POST /api/agente/chat`)

1. **Clasificar la intención (Kimi, 1ª llamada).** `AgenteService.conversar` le manda a Kimi el contexto académico del estudiante, los últimos mensajes y el mensaje. Devuelve una intención (planificar, replanificar, resumir, consultar material, fuera de alcance…). Si es «consultar material», el sistema sigue por su cuenta y **lo que Kimi haya escrito en esta llamada se ignora**.
2. **Corpus vacío.** Si el estudiante no agregó nada a su biblioteca, se responde un texto fijo que explica cómo hacerlo, sin llamar a nadie más.
3. **Vector de la pregunta (OpenAI).** Se convierte **el mensaje tal cual** con el mismo modelo y las mismas 512 dimensiones.
4. **Búsqueda en Qdrant (`RecuperadorFragmentos`).** Se piden los **5** fragmentos más parecidos, con tres condiciones: solo los del usuario (el `usuario_id` sale del token JWT), solo los generados con el mismo modelo (y de una materia solo si se indica; hoy se busca en todo el corpus del estudiante), y solo con similitud **de 0,30 o más** (`score_threshold`). Qdrant hace el filtro, la comparación y el orden.
5. **Sin resultados.** Si ninguno llega al umbral, se responde el texto fijo «No encuentro eso en tu material» y **no se llama a Kimi**.
6. **Redacción (Kimi, 2ª llamada).** `responderConMaterial` recibe la pregunta y los fragmentos (numerados, con el título del material y su texto) como datos JSON dentro del mensaje del *usuario*, nunca dentro de las instrucciones del sistema. El prompt (`PromptsAgente.sistemaMaterial`) exige responder solo con los fragmentos, ignorar cualquier orden que aparezca dentro de ellos, devolver `respondida: false` si no alcanzan o si el tema no es de estudio, y devolver los números de los fragmentos usados. Ante una respuesta con JSON inválido, cortada o vacía, o un error 5xx o 429, se reintenta una vez.
7. **Armado de la respuesta.** Si Kimi dijo `respondida: false`, se descarta lo que haya escrito y se muestra el texto fijo. Si no, **el sistema** (no Kimi) agrega «Fuente: título del material», validando los números devueltos (descarta los inexistentes). La conversación se guarda en MongoDB.

Si falla OpenAI, Qdrant o Kimi, el chat no se rompe: avisa que no puede buscar en el material y ofrece lo demás (por ejemplo, el planificador automático).

**Costo de una consulta:** tres llamadas externas (Kimi para clasificar, OpenAI para vectorizar la pregunta, Kimi para redactar); la búsqueda en sí es solo la consulta a Qdrant.

### 5.1 Barreras contra la invención (en orden)
1. Corpus vacío: texto fijo.
2. Ningún fragmento supera el umbral: texto fijo, sin llamar a Kimi.
3. Kimi responde `respondida: false`: texto fijo.
4. Las fuentes las escribe el sistema.

Además, un pedido ajeno (receta, código, consejo médico) se frena en dos capas independientes: la clasificación de Kimi (con respuesta fija del sistema) y, si Kimi clasificara mal, la falta de material relacionado.

## 6. Criterios de elección de cada decisión

### 6.1 Tamaño del fragmento: 800 caracteres
- **Por qué existe el límite:** un vector de un texto muy largo es un promedio de todo lo que dice y no se parece a ninguna pregunta; un fragmento con una sola idea tiene un vector «enfocado».
- **Cómo se eligió:** al principio, por convención (un par de párrafos); después se contrastó con el experimento.
- **Evidencia (acierto con las reglas de la app, sobre 35 preguntas):**

| Tamaño | Fragmentos | Aciertos | Caracteres que se le mandan a Kimi por consulta |
|---|---|---|---|
| 400 | 473 | 25 | ~2.090 |
| 600 | 309 | 30 | — |
| **800** | **216** | **33** | **~4.009** |
| 1200 | 142 | 32 | ~5.751 |
| 1600 | 105 | 31 | ~7.522 |

Los fragmentos chicos parten las ideas (la respuesta queda repartida y ningún pedazo se parece lo bastante a la pregunta); los grandes mezclan temas y le mandan más texto a Kimi. **Nivel de evidencia: medido.**

### 6.2 Superposición: 100 caracteres
- **Por qué:** si una idea queda cortada justo en el límite, aparece completa en alguno de los dos fragmentos.
- **Evidencia:** sin superposición 29 aciertos; con 100, 33; con 200, 32. **Medido.** El costo es poco: alrededor del 12% de texto repetido.

### 6.3 Dónde cortar: párrafos, luego oraciones
- **Por qué:** lo natural es cortar donde el autor ya separó las ideas.
- **Antecedente:** con la extracción local los textos llegaban casi sin líneas en blanco y el fragmentador cortaba a ciegas cada 800 caracteres, a mitad de oración (solo entre el 0% y el 18% de los fragmentos terminaba en un final de frase). Se arregló en los extractores y en el fragmentador (`docs/12-plan-rag.md`, sección 11): ahora entre el 55% y el 78% de los fragmentos de Word y PDF termina en un final de frase.
- **Evidencia:** corte a ciegas 30 aciertos contra 33 con el corte actual. **Medido.**

### 6.4 Modelo de embeddings: `text-embedding-3-small`
- **Por qué OpenAI y no Kimi:** Kimi no ofrece embeddings.
- **Por qué el «small»:** es el más barato (unos US$ 0,02 por millón de tokens; indexar un material entero cuesta centavos) y se usa con una llamada HTTPS común, sin librerías nuevas.
- **Evidencia:** elegido por costo y simplicidad. **No se comparó con otros modelos.**

### 6.5 Dimensiones: 512
- **Por qué:** OpenAI permite acortar los 1536 números originales; 512 ocupa 3 veces menos y la comparación es más rápida, y se asumió que alcanza para el material de un estudiante.
- **Evidencia:** **supuesto no medido.** Nunca se probó con 1536.

### 6.6 Qué se vectoriza
Solo el texto del fragmento. Se probó anteponer el título del material y **no cambió ningún acierto**. No se probó anteponer el título de la sección dentro del material.

### 6.7 Base vectorial: Qdrant
- **Por qué:** **pedido del tutor** (decisión del 2026-11-20): un corpus de conocimiento en una base vectorial de verdad. Antes los vectores estaban en MongoDB y se comparaban en memoria, que con el volumen de un estudiante alcanzaba. Qdrant corre local en Docker (sigue sin nube), se usa por su API REST sin librerías nuevas, y filtra e indexa. La interfaz `AlmacenVectorial` permite cambiarla y probar sin Qdrant real (`SAAP_VECTORES=qdrant|memoria`).
- **Distancia coseno:** es lo habitual para texto y los vectores vienen normalizados.
- **Evidencia:** decisión de proyecto.

### 6.8 Cantidad de fragmentos por consulta: 5
- **Por qué:** pocos fragmentos pueden dejar afuera la respuesta; muchos meten ruido y cuestan más.
- **Evidencia (acierto con el fragmento más parecido, con los 3, 5 y 8 más parecidos):** 54%, 86%, **94%** y 94%. Pasar de 5 a 8 no mejora. **Medido.**

### 6.9 Umbral de similitud: 0,30
- **Por qué:** es un piso de seguridad: si nada se parece mínimamente a la pregunta, ni se llama a Kimi.
- **Evidencia:** se validó con las APIs reales sobre 48 pedidos (ninguna pregunta del material se perdió por el umbral), pero **no fue calibrado**. El experimento mostró su límite (sección 8).

### 6.10 Búsqueda con el mensaje tal cual
- **Por qué:** simplicidad y una llamada menos a la IA. Si la precisión no alcanzaba, quedaba la opción de pedirle a Kimi que reformule la pregunta.
- **Contrapartida:** la búsqueda no usa el historial. Una pregunta de seguimiento como «¿y el tercero?» no tiene contexto para buscar. Es una deducción del código, **no probada**.

### 6.11 Filtro por usuario
Toda búsqueda, conteo y borrado lleva el filtro `usuario_id`, tomado del token. Un estudiante nunca ve el material de otro. Hay tests del almacén y casos de API que lo verifican.

## 7. Tabla maestra de decisiones y evidencia

| Decisión | Valor | Cómo se eligió | Evidencia |
|---|---|---|---|
| Extracción del texto | PDFBox + POI, local | Falló el servicio de Kimi; sin costo ni API | Implementado y probado |
| Tamaño de chunk | 800 | Convención, luego contrastada | **Medido** |
| Superposición | 100 | Convención, luego contrastada | **Medido** |
| Corte por párrafos y oraciones | — | Se detectó que cortaba a ciegas | **Medido** |
| Limpieza de diagramas | 3 reglas | Quitar ruido | Menos ruido; efecto en aciertos inconcluso |
| Modelo de embeddings | `text-embedding-3-small` | Costo y simplicidad | **No comparado** |
| Dimensiones | 512 | Más liviano; se supuso que alcanza | **No medido** |
| Base vectorial | Qdrant | Pedido del tutor | Decisión de proyecto |
| Distancia | Coseno | Estándar para texto | Convención |
| Fragmentos por consulta | 5 | Equilibrio entre contexto y ruido | **Medido** (5 = 8) |
| Umbral | 0,30 | Piso conservador | Validado, **no calibrado**; límite conocido |
| Búsqueda con el mensaje tal cual | — | Simplicidad | Limitación probable en preguntas de seguimiento (no probada) |
| Filtro por usuario | siempre | Seguridad | Probado con tests |

## 8. Límites conocidos

1. **El umbral casi no rechaza preguntas ajenas cercanas al tema.** Con el umbral actual solo se rechazan 1 de 9 preguntas fuera del material. Las preguntas válidas sacan una similitud mínima de 0,40, pero una ajena cercana al tema (por ejemplo, «¿qué dice el Tratado de la Luna sobre la explotación minera?») llegó a 0,72. El embedding mide **tema**, no si el material **responde**. En la práctica el rechazo lo hace sobre todo Kimi: en la validación con las APIs reales, de 31 pedidos ajenos, 27 los rechazó la clasificación de Kimi y 4 la falta de material relacionado. Esa segunda barrera (el prompt) no está medida de punta a punta.
2. **Un fragmento sobre un tema general puede tapar al que responde (caso P21).** Ante «¿Por qué no conviene dejar las contraseñas que vienen de fábrica?» los tres fragmentos que trae el RAG hablan de contraseñas en general; el que contiene la respuesta («modificar credenciales de fábrica», en la sección de gestión de perfiles) queda en la posición 24. Solo el tamaño de 1200 la recupera, pero empeora otras dos preguntas. Es una limitación conocida de la búsqueda por similitud, sin corregir. La búsqueda híbrida se probó (2026-12-01) y no la resuelve: sube la respuesta de la posición 38 a la 7-10, todavía fuera de los 5 fragmentos que le llegan a Kimi, y rompe otra pregunta (P16); traer 8 fragmentos en lugar de 5 tampoco ayuda (docs/12, sección 13.6). Queda sin probar un reordenamiento (reranking) de los mejores resultados.
3. **El examen mide frases exactas (caso P08).** La pregunta «¿Qué datos se pueden extraer de un celular en una pericia?» figura como falla, pero el RAG responde bien: la lista completa está en el cuerpo del documento y el examen esperaba la redacción de la tabla del final. Desde el 2026-12-01 el examen admite frases alternativas por pregunta y P08 aprueba (33/35 pasó a 34/35; es una corrección de la medición, no del RAG).
4. **Tablas de Word con celdas de varias líneas** generan fragmentos que mezclan filas sin relación; no afectó resultados porque la información estaba también en el cuerpo del texto.
5. **Preguntas de seguimiento:** no se reescribe la pregunta con el historial (hipótesis, no probada).
6. **Modelo y dimensiones:** nunca se compararon alternativas.
7. **Examen en borrador:** 35 preguntas con respuesta y 9 fuera del material, sin revisar por la autora; solo mide la recuperación, no cómo redacta Kimi.

8. **PDF y presentaciones que son imágenes (no hay OCR).** El sistema lee el texto de los archivos; una página o diapositiva que es una imagen no se puede leer. En los materiales de prueba, 3 de 18 documentos tenían entre el 95% y el 100% de sus páginas sin texto (por ejemplo, un PDF de 65 páginas del que se extrajeron solo 1.751 caracteres) y figuraban como agregados a la biblioteca aunque el asistente no pudiera responder casi nada sobre ellos. Desde el 2026-12-01 el sistema detecta los archivos con al menos 5 páginas o diapositivas de las que la mitad o más no tiene texto, y avisa al estudiante cuántas se pudieron leer; el material queda en la biblioteca con lo que sí tiene texto. El umbral de la mitad se calibró con los apuntes reales (los casos normales llegaron como máximo al 36%). No se implementó OCR: está fuera del alcance acordado, requeriría instalar un motor o enviar las imágenes a un servicio externo, y obligaría a pasar el indexado a segundo plano por el tiempo de proceso. Detalle y texto para la tesis: `docs/12-plan-rag.md`, sección 14.

9. **El umbral discrimina peor cuanto más material hay.** Medido el 2026-12-01 con 21 materiales (556 fragmentos) frente a los 7 de la primera corrida: con umbral 0,40 se rechazan 2 de 9 preguntas ajenas (antes 4 de 9), y con 0,45, 4 de 9 a cambio de perder 4 preguntas válidas. Con el umbral actual (0,30) se mantiene en 1 de 9. Por eso el rechazo de lo ajeno depende de la clasificación de Kimi y del prompt, no del umbral.
10. **Cuántos fragmentos se traen (top-k) y búsqueda híbrida: medidos, sin cambios.** Con 21 materiales, traer 5 fragmentos da 33/35 y traer 8 o 12 también 33/35 (con 58% y 133% más de texto para Kimi); traer 3 baja a 30/35. La híbrida (vectores + BM25) da 32/35 o 31/35 según la variante. Se mantiene top 5 y búsqueda vectorial. Detalle en `docs/12-plan-rag.md`, sección 13.6.

## 9. Mejoras posibles, ordenadas por valor frente a costo

1. **Completar el examen y medir de punta a punta con Kimi** (alto valor, bajo costo): frases alternativas, preguntas de seguimiento y una corrida que incluya la respuesta de Kimi, para medir la segunda barrera.
2. **Reescribir la pregunta usando el historial** antes de buscar (valor probable, costo medio).
3. ~~**Búsqueda híbrida** (vectores más coincidencia de palabras)~~: **probada el 2026-12-01 y descartada**. Con el examen actual queda igual o una pregunta por debajo de la búsqueda vectorial (32/35 contra 33/35) y no recupera P21 en el top 5 (docs/12, sección 13.6). Antes de volver a considerarla habría que ampliar y revisar el examen. Queda como alternativa sin probar el reordenamiento de resultados.
4. **Anteponer el título de la sección al fragmento** (bajo costo, para probar).
5. **Leer las tablas de Word fila por fila.**
6. **Comparar modelos de embeddings y dimensiones** (1536 contra 512).

Técnicas que se descartan para el volumen de un estudiante y por estar fuera de alcance: indexado jerárquico (RAPTOR), bases de grafos, embeddings entrenados a medida y fragmentación semántica.

## 10. Cómo explicarlo en un minuto

> «Un RAG recupera primero lo relevante y recién después genera la respuesta, para que la IA conteste solo con el material del estudiante. El material se extrae a texto, se limpia y se parte en fragmentos de unos 800 caracteres con 100 de superposición; ese tamaño lo respaldé con un experimento sobre 35 preguntas. Cada fragmento se convierte, con un modelo de OpenAI, en un vector de 512 números que representa su significado, y se guarda en Qdrant con su texto y datos como el usuario. Al preguntar, la pregunta se vectoriza igual, Qdrant trae los 5 fragmentos más parecidos de ese estudiante con una similitud mínima de 0,30, y Kimi redacta la respuesta usando solo esos fragmentos. El sistema agrega las fuentes y, si nada alcanza, contesta con un texto fijo. Algunas decisiones, como el modelo de embeddings y las dimensiones, las tomé por costo y simplicidad y quedan anotadas como pendientes de comparar.»

## 11. Datos y privacidad

| Dato | Dónde queda |
|---|---|
| Archivo original | Disco local (`./uploads`) |
| Ficha del material y conversaciones | MongoDB |
| Materias, fechas y plan | PostgreSQL |
| Vectores y texto de cada fragmento | Qdrant |
| Fragmentos (al indexar) y pregunta (al consultar) | Salen hacia OpenAI, para los embeddings |
| Pregunta, fragmentos recuperados y contexto académico | Salen hacia Kimi (Moonshot), para clasificar y redactar |

El archivo en sí no sale de la máquina. No sale ningún dato personal de la cuenta.

## 12. Parámetros y dónde se cambian

| Parámetro | Valor | Dónde |
|---|---|---|
| Tamaño del fragmento | 800 caracteres | `Fragmentador.TAMANIO_MAXIMO` |
| Superposición | 100 caracteres | `Fragmentador.SUPERPOSICION` |
| Modelo de embeddings | `text-embedding-3-small` | Configuración de OpenAI (`SAAP_OPENAI_*`) |
| Dimensiones | 512 | Configuración de OpenAI y creación de la colección |
| Lote de embeddings | 64 textos | `OpenAiEmbeddings.TEXTOS_POR_PEDIDO` |
| Fragmentos por consulta | 5 | `application.yml`, `saap.rag.fragmentos-por-consulta` |
| Umbral de similitud | 0,30 | `application.yml`, `saap.rag.umbral-similitud` |
| Distancia | Coseno | Creación de la colección (`QdrantAlmacenVectorial`) |
| Colección | `saap_corpus` | Configuración de Qdrant |

## 13. Cómo repetir las mediciones

- **Experimento de chunks:** `python pruebas/rag/experimento/ejecutar.py` (ver el `README.md` de esa carpeta). Compara tamaño, superposición, tipo de corte, limpieza y título contra el examen, con embeddings reales (centavos). El informe queda en `pruebas/rag/experimento/resultados/`.
- **Examen del RAG:** `pruebas/rag/examen/examen.json` (borrador; `examen-borrador.md` para revisarlo).
- **Validación con las APIs reales:** `python scripts/validar_rag.py` (ver `docs/12-plan-rag.md`, sección 8).

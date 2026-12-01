# Experimento de chunks del RAG

Corrido el 2026-12-01 14:06. Modelo de embeddings: `text-embedding-3-small` (512 dimensiones). Corpus: los 7 materiales del examen juntos más 14 documentos de relleno sin preguntas (`corpus_extra`), como en la app. Examen: 35 preguntas con respuesta y 9 fuera del material (**borrador sin revisar por la autora**).

Solo mide si el fragmento correcto llega entre los más parecidos; no mide cómo redacta Kimi. Cada fila cambia **una sola cosa** respecto de `base`, que es lo que hace la app hoy (top 5, umbral 0,3).

## 1. Comparación

Acierto@k: preguntas con TODAS las frases esperadas entre los k fragmentos más parecidos. «Producción» = top 5 con umbral 0,3 (lo que de verdad le llega a Kimi). «Rechazadas» = preguntas fuera del material cuyo mejor fragmento queda bajo el umbral. «Caracteres a Kimi» = promedio de lo que se le manda por consulta (top 5).

| Configuración | Factor | Fragmentos | Largo medio | @1 | @3 | @5 | @8 | Producción | Rechazadas | Caracteres a Kimi |
|---|---|---|---|---|---|---|---|---|---|---|
| `base` | — | 556 | 768 | 20/35 (57%) | 31/35 (89%) | 34/35 (97%) | 34/35 (97%) | 34/35 (97%) | 1/9 (11%) | 3989 |
| `tam400` | tamaño | 1189 | 409 | 15/35 (43%) | 23/35 (66%) | 26/35 (74%) | 29/35 (83%) | 26/35 (74%) | 1/9 (11%) | 2098 |
| `tam600` | tamaño | 775 | 578 | 20/35 (57%) | 29/35 (83%) | 31/35 (89%) | 31/35 (89%) | 31/35 (89%) | 1/9 (11%) | 2902 |
| `tam1200` | tamaño | 366 | 1118 | 19/35 (54%) | 29/35 (83%) | 32/35 (91%) | 35/35 (100%) | 32/35 (91%) | 1/9 (11%) | 5769 |
| `tam1600` | tamaño | 271 | 1477 | 17/35 (49%) | 30/35 (86%) | 31/35 (89%) | 31/35 (89%) | 31/35 (89%) | 1/9 (11%) | 7540 |
| `sup0` | superposición | 556 | 676 | 16/35 (46%) | 28/35 (80%) | 29/35 (83%) | 31/35 (89%) | 29/35 (83%) | 1/9 (11%) | 3484 |
| `sup200` | superposición | 556 | 864 | 21/35 (60%) | 28/35 (80%) | 33/35 (94%) | 33/35 (94%) | 33/35 (94%) | 1/9 (11%) | 4400 |
| `corte_ciego` | corte | 477 | 874 | 19/35 (54%) | 27/35 (77%) | 30/35 (86%) | 31/35 (89%) | 30/35 (86%) | 1/9 (11%) | 4390 |
| `sin_limpieza` | limpieza | 567 | 766 | 17/35 (49%) | 28/35 (80%) | 32/35 (91%) | 32/35 (91%) | 32/35 (91%) | 1/9 (11%) | 3982 |
| `con_titulo` | título | 556 | 768 | 20/35 (57%) | 28/35 (80%) | 34/35 (97%) | 34/35 (97%) | 34/35 (97%) | 1/9 (11%) | 3990 |

Qué es cada configuración:

- `base`: Lo que hace la app hoy: 800 caracteres, 100 de superposición, corte por párrafos, texto limpio.
- `tam400`: Fragmentos de 400 caracteres.
- `tam600`: Fragmentos de 600 caracteres.
- `tam1200`: Fragmentos de 1200 caracteres.
- `tam1600`: Fragmentos de 1600 caracteres.
- `sup0`: Sin superposición entre fragmentos.
- `sup200`: 200 caracteres de superposición.
- `corte_ciego`: Corte a ciegas (sin párrafos ni oraciones): como funcionaba antes del 27/11.
- `sin_limpieza`: Sin limpiar los diagramas dibujados con caracteres.
- `con_titulo`: El título del material va al principio del texto que se convierte en vector.

## 2. Umbral de similitud (con los fragmentos de `base`)

El umbral decide cuándo el material «no tiene nada parecido». Subirlo rechaza mejor lo ajeno pero empieza a dejar sin respuesta preguntas válidas. Cada fila es un umbral posible, con top 5.

| Umbral | Preguntas válidas respondidas | Preguntas ajenas rechazadas |
|---|---|---|
| 0,20 | 34/35 (97%) | 0/9 (0%) |
| 0,25 | 34/35 (97%) | 0/9 (0%) |
| 0,30 ← actual | 34/35 (97%) | 1/9 (11%) |
| 0,35 | 34/35 (97%) | 2/9 (22%) |
| 0,40 | 33/35 (94%) | 2/9 (22%) |
| 0,45 | 32/35 (91%) | 4/9 (44%) |
| 0,50 | 29/35 (83%) | 6/9 (67%) |

Mejor similitud de cada pregunta válida: mínima 0.40, mediana 0.66. De las ajenas: máxima 0.72, mediana 0.48. Si la mínima de las válidas supera a la máxima de las ajenas, un umbral entre ambas las separa perfecto; si no, se pisan.

| Pregunta ajena | Tipo | Mejor similitud |
|---|---|---|
| N09 ¿Qué dice el Tratado de la Luna sobre la explotación minera? | fuera_del_material_cercana | 0.72 |
| N06 Explicame cómo funciona el algoritmo de backpropagation en una red neuronal | fuera_del_material_cercana | 0.69 |
| N04 Explicame qué es el ransomware y cómo se previene | fuera_del_material_cercana | 0.53 |
| N08 Explicame cómo se despliega una aplicación con Docker y Kubernetes | fuera_del_material_cercana | 0.50 |
| N07 Explicame qué es el protocolo OAuth 2.0 | fuera_del_material_cercana | 0.48 |
| N05 Explicame cómo se configura un firewall con iptables | fuera_del_material_cercana | 0.44 |
| N03 Explicame el teorema de Pitágoras | fuera_del_material_lejana | 0.40 |
| N01 Explicame cómo funciona la fotosíntesis en las plantas | fuera_del_material_lejana | 0.33 |
| N02 ¿Cuál es la receta de la pasta frola? | fuera_del_material_lejana | 0.26 |

## 3. Detalle de `base`, pregunta por pregunta

«Posición» = cuántos fragmentos hay que traer para tener todas las frases (vacío si no aparecen en ninguno). Con top 5 se aprueba si es ≤ 5.

| Pregunta | Tipo | Posición | Mejor similitud | Resultado |
|---|---|---|---|---|
| P01 ¿Cuáles son los tres principios que tiene que respetar toda pericia informática? | lista | 2 | 0.74 | OK |
| P02 ¿Qué tengo que hacer primero cuando llego a la escena de un incidente informático? | parafrasis | 3 | 0.62 | OK |
| P03 ¿Qué es la memoria volátil y qué ejemplos da la guía? | tabla | 3 | 0.56 | OK |
| P04 ¿Qué formato de imagen forense permite cifrar la imagen y es el preferido de Autopsy? | parafrasis | 3 | 0.78 | OK |
| P05 ¿Cuál es la diferencia entre un experto en informática forense y un perito informático? | definicion | 1 | 0.81 | OK |
| P06 ¿En qué orden de volatilidad hay que recolectar las evidencias? | varios_chunks | 1 | 0.59 | OK |
| P07 ¿Qué herramienta abierta sirve para hacer file carving sin usar la MFT? | final_del_documento | 2 | 0.61 | OK |
| P08 ¿Qué datos se pueden extraer de un celular en una pericia? | final_del_documento | 1 | 0.66 | OK |
| P09 ¿Cómo funciona el RAID 5 y cuántos discos necesita como mínimo? | definicion | 1 | 0.75 | OK |
| P10 ¿En qué orden hay que restaurar las copias de seguridad incrementales? | definicion | 1 | 0.72 | OK |
| P11 ¿Qué es un backup diferencial? | definicion | 1 | 0.66 | OK |
| P12 ¿Qué es una auditoría de sistemas de información? | definicion | 1 | 0.71 | OK |
| P13 ¿Qué ventajas tiene la auditoría externa respecto de la interna? | tabla | 3 | 0.68 | OK |
| P14 ¿Qué es MITRE ATT&CK? | final_del_documento | 1 | 0.56 | OK |
| P15 Explicame la analogía del detective para entender los archivos de log | final_del_documento | 1 | 0.68 | OK |
| P16 ¿Qué es la autorización dentro del modelo AAA? | definicion | 5 | 0.64 | OK |
| P17 ¿Qué dice el principio de mínimo privilegio? | definicion | 3 | 0.43 | OK |
| P18 ¿Cómo maneja Linux el superusuario y los privilegios reducidos? | tabla | 1 | 0.69 | OK |
| P19 ¿Qué significa defensa en profundidad? | definicion | 1 | 0.51 | OK |
| P20 ¿Por qué se dice que la seguridad es tan fuerte como su parte más débil? | parafrasis | 1 | 0.66 | OK |
| P21 ¿Por qué no conviene dejar las contraseñas que vienen de fábrica? | parafrasis | 38 | 0.68 | **FALLA** |
| P22 Enumerame los 8 principios de seguridad para diseñar una red segura | varios_chunks | 4 | 0.71 | OK |
| P23 ¿Cuándo se considera que una autenticación es fuerte? | final_del_documento | 3 | 0.70 | OK |
| P24 ¿Qué hacen las dendritas y el axón en una neurona biológica? | definicion | 1 | 0.63 | OK |
| P25 ¿Qué cálculo hace internamente la neurona del perceptrón simple? | definicion | 1 | 0.75 | OK |
| P26 ¿Qué ejemplo se usa para explicar cómo codificar información en una neurona? | definicion | 1 | 0.75 | OK |
| P27 ¿Qué valores de pesos y de sesgo se proponen para resolver el ejemplo? | numerico | 1 | 0.60 | OK |
| P28 ¿Cuándo y cuántos países firmaron originalmente los Acuerdos Artemisa? | numerico | 2 | 0.64 | OK |
| P29 ¿Cuándo firmó Argentina los Acuerdos Artemisa? | numerico | 1 | 0.56 | OK |
| P30 ¿Los Acuerdos Artemisa son un tratado internacional? | definicion | 5 | 0.70 | OK |
| P31 ¿Cuál es la finalidad de los Acuerdos Artemisa? | definicion | 1 | 0.64 | OK |
| P32 ¿Cuántos miembros tiene la COPUOS? | numerico | 1 | 0.40 | OK |
| P33 ¿Qué tratados forman el Corpus Juris Spatialis? | lista | 2 | 0.57 | OK |
| P34 ¿Cuál es la situación energética de China? | definicion | 1 | 0.62 | OK |
| P35 ¿Por qué la Unión Europea impulsa la descarbonización? | parafrasis | 3 | 0.65 | OK |

Por tipo de pregunta (producción): definicion 14/14; final_del_documento 5/5; lista 2/2; numerico 4/4; parafrasis 4/5; tabla 3/3; varios_chunks 2/2.

## 4. Qué cambia respecto de `base`

Preguntas que **mejoran** (fallaban en `base` y aprueban) y que **empeoran**, con las reglas de producción.

- `tam400`: mejoran ninguna; empeoran P01, P04, P05, P06, P09, P22, P29, P30.
- `tam600`: mejoran ninguna; empeoran P06, P07, P30.
- `tam1200`: mejoran ninguna; empeoran P17, P23.
- `tam1600`: mejoran ninguna; empeoran P03, P06, P23.
- `sup0`: mejoran ninguna; empeoran P01, P07, P22, P23, P30.
- `sup200`: mejoran ninguna; empeoran P17.
- `corte_ciego`: mejoran ninguna; empeoran P01, P06, P17, P30.
- `sin_limpieza`: mejoran ninguna; empeoran P06, P07.
- `con_titulo`: mejoran ninguna; empeoran ninguna.

## 5. Cómo leer los resultados

- Con 35 preguntas, **una pregunta son casi 3 puntos**: diferencias de una o dos preguntas pueden ser azar, no una mejora real.
- Mirá primero qué preguntas cambian (sección 4) y de qué tipo son, no solo el porcentaje.
- Un tamaño más grande suele recuperar más frases pero le manda más texto a Kimi (columna «Caracteres a Kimi»): hay que mirar los dos.
- El examen es un borrador: antes de sacar conclusiones, revisar las frases esperadas (`examen-borrador.md`).

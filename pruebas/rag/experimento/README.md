# Experimento de chunks del RAG

Compara configuraciones de fragmentación (tamaño, superposición, tipo de corte, limpieza, título) contra el
examen del RAG (`pruebas/rag/examen/examen.json`, borrador). Mide solo la **recuperación**: si los fragmentos más
parecidos a la pregunta contienen las frases de la respuesta. No llama a Kimi.

## Cómo correrlo (desde la raíz del repo)

```
cd backend && mvn -o compile && cd ..                    # una vez: el script usa los extractores reales del backend
python pruebas/rag/experimento/ejecutar.py --estimar     # cuenta textos y costo, sin llamar a OpenAI
python pruebas/rag/experimento/ejecutar.py               # todas las configuraciones (centavos de dólar)
python pruebas/rag/experimento/ejecutar.py --solo tam400,sin_limpieza
```

Necesita `SAAP_OPENAI_API_KEY` (variable de entorno o `.env`) y los archivos del examen en `uploads/`. El informe queda en
`resultados/experimento-chunks_<fecha>.md` (más un `.json` con el detalle). Los embeddings se guardan en `cache/`
(ignorada por git), así que repetir una corrida no cuesta nada.

## Cómo está armado

1. `VolcarTextos.java` lee cada archivo con `ExtractorTextoDocumentos` y `Fragmentador` **reales** y los vuelca a JSON.
2. `ejecutar.py` tiene una copia del fragmentador en Python (tamaño y superposición variables) y, antes de experimentar,
   **comprueba que da exactamente los mismos fragmentos que el de Java** con los valores actuales (800/100). Si algún día
   el fragmentador cambia y la copia no, el script se detiene en vez de dar resultados falsos.
3. Cada configuración cambia **una sola cosa** respecto de `base` (lo que hace la app hoy). Para agregar una nueva,
   sumar una línea `config(...)` en `CONFIGURACIONES`.
4. Se buscan los fragmentos en un índice en memoria con los 7 materiales juntos (coseno, como Qdrant); no toca Qdrant ni la app.

## Cómo leer el informe
- Con 35 preguntas válidas, **una pregunta son casi 3 puntos**: una diferencia de 1 o 2 preguntas puede ser azar.
- Mirar qué preguntas cambian (sección 4 del informe) además del porcentaje.
- Un fragmento más grande recupera más pero le manda más texto a Kimi (columna «Caracteres a Kimi»).
- El examen es un borrador: conviene que la autora revise las frases esperadas antes de sacar conclusiones.
- **Frases alternativas:** en `examen/examen.json`, un elemento de `frases_esperadas` puede ser una lista de formas equivalentes de decir lo mismo (por ejemplo `["frase de la tabla", "frase del cuerpo"]`); alcanza con que aparezca cualquiera. Se usa para que una respuesta correcta redactada distinto no cuente como falla (caso P08).

## Prototipos de la segunda tanda (2026-12-01)
- `prototipo_topk.py`: cuántos fragmentos hay que traer (3, 5, 6, 8, 10, 12) y cuánto texto le llega a Kimi.
- `prototipo_hibrida.py`: búsqueda híbrida (vectores + BM25 fusionados con RRF) contra la búsqueda vectorial actual.

Los dos reutilizan la caché de embeddings de `ejecutar.py` (hay que haber corrido antes `ejecutar.py --corpus-extra`), no llaman a OpenAI y no forman parte de la app. Resultados y conclusiones: `docs/12-plan-rag.md`, sección 13.6.


## Qué no está en el repositorio y cómo reproducir la corrida con corpus ampliado
- `corpus_extra/` (carpeta ignorada por git): son 14 documentos reales de la autora, usados como relleno sin preguntas para que el corpus tenga 21 materiales y 556 fragmentos en lugar de 7 y 216. **No se versionan** porque son material personal (64 MB). Los resultados de esas corridas sí están en `resultados/experimento-chunks_corpus-extra_*.md` y `.json`.
- `cache/` (ignorada): textos extraídos y embeddings. Se regenera sola al correr el script; los embeddings se vuelven a pedir a OpenAI (necesita `SAAP_OPENAI_API_KEY`; `--estimar` informa el costo antes).
- Para repetir la corrida con corpus ampliado en otra máquina: copiar PDF, Word o PowerPoint cualesquiera a `corpus_extra/` y correr `python ejecutar.py --corpus-extra`. El número de fragmentos y los resultados van a diferir de los publicados, porque dependen de qué documentos se usen. Sin esa carpeta, la corrida normal (sin `--corpus-extra`) usa solo los 7 materiales del examen y sigue funcionando.
- Los 7 materiales del examen no están en el repositorio: el script los busca por su identificador en `uploads/` (archivos subidos a la app, también ignorada por git; si falta alguno, avisa «No encuentro en uploads/…»). En otra máquina hay que subir esos materiales a la app, o armar otro examen con materiales propios en `examen/examen.json`.

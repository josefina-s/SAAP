# Modelo de MongoDB

MongoDB guarda lo que tiene forma variable: el **material de estudio** (archivos, videos y enlaces tienen atributos distintos) y el **historial de conversaciones** con el agente. Todo lo demás vive en PostgreSQL.

Hay dos colecciones. `archivo`, `enlace` y `mensaje` son **subdocumentos embebidos**, no colecciones.

Los campos marcados con (ref) son **referencias lógicas** a ids de PostgreSQL. Mongo no valida que existan: **la integridad es responsabilidad del backend**. Por ejemplo, al borrar o archivar una materia en PostgreSQL, el backend debe limpiar o actualizar los documentos relacionados.

## Colección `materiales`

| Campo | Tipo | Notas |
|---|---|---|
| `_id` | ObjectId | |
| `usuario_id` | int (ref) | `usuario.id` |
| `materia_id` | int (ref) | `materia.id` |
| `unidad_id` | int (ref), opcional | `unidad.id` |
| `tipo` | string | `ARCHIVO`, `VIDEO`, `ENLACE` |
| `titulo` | string | |
| `fecha_carga` | date | |
| `tags` | [string] | |
| `archivo` | subdocumento, opcional | solo si `tipo = ARCHIVO` |
| `enlace` | subdocumento, opcional | si `tipo = VIDEO` o `ENLACE` |
| `indexado` | string, opcional | **Corpus de conocimiento.** Estado del archivo respecto del corpus (enum `EstadoIndexado`): `SIN_INDEXAR` (por defecto al subir), `INDEXANDO`, `EN_CORPUS` (antes `LISTO`) o `ERROR`. Queda en `null` en los enlaces y videos. Los valores viejos `LISTO`, `PENDIENTE` y `NO_SOPORTADO` se leen como `EN_CORPUS`, `SIN_INDEXAR` y `SIN_INDEXAR` (o se convierten con `scripts/migrar_mongo_a_qdrant.py`) |
| `indexado_motivo` | string, opcional | Por qué falló al agregarlo al corpus (`ERROR`) o, con el material en `EN_CORPUS`, un aviso (por ejemplo, que casi todas las páginas del PDF son imágenes y no se pudieron leer: no hay OCR) |
| `cantidad_fragmentos` | int, opcional | Cuántos fragmentos tiene en el corpus (Qdrant), con `EN_CORPUS` |

El campo `tipo` es el enum `TipoMaterial`.

**Subdocumento `archivo`:** `nombre_original`, `extension`, `mime_type`, `tamanio_kb` (número entero), `ruta` (ruta relativa dentro de la carpeta de uploads).

**Subdocumento `enlace`:** `url`, `dominio`, `duracion_min` (int, opcional, solo videos).

Tipos de archivo admitidos: PDF, Word, PowerPoint, imágenes, Excel y texto (`pdf`, `doc`, `docx`, `ppt`, `pptx`, `xls`, `xlsx`, `png`, `jpg`, `jpeg`, `gif`, `webp`, `txt`, `md`; los `txt` y `md` se agregaron para el RAG; se decide por la extensión; SVG y HTML se rechazan a propósito). Solo pueden entrar al corpus de conocimiento `txt` y `md` (se leen en local) y `pdf`, `doc`, `docx`, `ppt` y `pptx` (se leen también en local, con Apache PDFBox y Apache POI; desde el 2026-11-24 ya no pasan por Kimi); planillas, imágenes, videos y enlaces se guardan pero quedan `SIN_INDEXAR` y no son indexables. Videos y enlaces se guardan como `enlace`. El binario del archivo se guarda en la carpeta local de uploads (`SAAP_UPLOADS_DIR`), nunca dentro de Mongo, con la forma `{usuario}/{materia}/{uuid}.{extensión}` (el nombre lo genera el sistema; el original queda en `nombre_original`). Al borrar una materia, el backend borra su material, sus archivos y sus fragmentos del corpus.

**Índices:** compuesto `usuario_materia` sobre `(usuario_id, materia_id)`. Se había previsto también uno de texto sobre `titulo` y `tags`, pero **no se usa**: el índice de texto busca palabras completas (no encontraría «recurs» dentro de «recursividad») y no ignora los acentos como se necesita. La búsqueda (por materia y global) se hace en el backend, sin tildes ni mayúsculas, sobre el material del usuario.

Ejemplo (archivo):

```json
{
  "usuario_id": 12,
  "materia_id": 5,
  "unidad_id": 3,
  "tipo": "ARCHIVO",
  "titulo": "Apunte clase 4 - Recursividad",
  "fecha_carga": "2026-10-13T20:00:00Z",
  "tags": ["recursividad", "algoritmos"],
  "archivo": {
    "nombre_original": "apunte_clase4.pdf",
    "extension": "pdf",
    "mime_type": "application/pdf",
    "tamanio_kb": 850,
    "ruta": "12/5/3f2a9c1e-7b4d-4e8a-9a51-0c6d2b7e8f10.pdf"
  },
  "indexado": "EN_CORPUS",
  "cantidad_fragmentos": 6
}
```

## Corpus de conocimiento (RAG): ya no es una colección de MongoDB

Desde el 2026-11-20 (pedido del tutor) los fragmentos del material **no se guardan en MongoDB** sino en **Qdrant**, una base vectorial (Docker, `localhost:6333`), en una única colección `saap_corpus` (512 dimensiones, distancia coseno). La colección `fragmentos` de Mongo **deja de usarse**; los datos viejos se migran con `scripts/migrar_mongo_a_qdrant.py` (ver `12-plan-rag.md`, sección 9.5). MongoDB conserva solo los materiales (con su estado respecto del corpus) y las conversaciones.

Cada **punto** de Qdrant tiene:

| Campo | Notas |
|---|---|
| `id` | UUID determinístico a partir de `material_id` y `orden`: agregar de nuevo el mismo material reemplaza los puntos, no los duplica |
| `vector` | Embedding de 512 números (`text-embedding-3-small` a 512 dimensiones; el modo simulado también usa 512) |
| `payload.usuario_id` | int. **Toda búsqueda, conteo y borrado filtra por este campo** (índice de payload): un estudiante nunca recupera fragmentos de otro |
| `payload.materia_id` | int. Permite buscar solo en una materia (índice de payload) |
| `payload.unidad_id` | int, opcional |
| `payload.material_id` | string. Material del que salió (para citar la fuente y para borrar los fragmentos junto con el material; índice de payload) |
| `payload.titulo` | Título del material, copiado para citarlo sin consultar Mongo |
| `payload.orden` | Posición del fragmento dentro del material (0, 1, 2...) |
| `payload.texto` | El fragmento (~800 caracteres, con 100 de solapamiento) |
| `payload.modelo` | Modelo que calculó el vector (por ejemplo `text-embedding-3-small-512`). Los vectores de modelos distintos no se pueden comparar; la búsqueda filtra por el modelo actual |

La búsqueda trae los 5 puntos más parecidos con un umbral de similitud de 0,30 (`score_threshold`). Se usa la API REST de Qdrant (`PUT /collections/{c}`, `PUT .../index`, `PUT .../points`, `POST .../points/search`, `POST .../points/delete`, `POST .../points/count`). En los tests se reemplaza por `AlmacenVectorialEnMemoria` (`SAAP_VECTORES=memoria`).

## Colección `conversaciones`

| Campo | Tipo | Notas |
|---|---|---|
| `_id` | ObjectId | |
| `usuario_id` | int (ref) | `usuario.id` |
| `tipo_agente` | string | Es un string libre; hoy solo existe el valor `PLANIFICADOR` |
| `fecha_inicio` | date | |
| `fecha_ultimo_msj` | date | |
| `mensajes` | [mensaje] | array de subdocumentos embebidos |

**Subdocumento `mensaje`:** `rol` (string: `USUARIO` o `AGENTE`), `tipo` (string: `TEXTO`, `PLAN_SUGERIDO` o `RESUMEN`), `contenido`, `fecha` (UTC), `plan_id` (int, ref opcional a `plan_estudio.id`).

El resumen académico de CU-10 se guarda como un mensaje de tipo `RESUMEN`, y los planes que propone el agente en CU-05 como `PLAN_SUGERIDO`. No hace falta una tercera colección.

**Índice:** compuesto `usuario_ultimo_mensaje` sobre `(usuario_id, fecha_ultimo_msj)`, con la fecha en orden descendente.

Como se implementó (Etapa 5): una conversación `PLANIFICADOR` por usuario, con un máximo de 200 mensajes (`MAXIMO_MENSAJES`; se descartan los más viejos). A la IA se le pasan los últimos 10 mensajes, y el historial que se muestra en la pantalla del asistente devuelve los últimos 60.

Ejemplo:

```json
{
  "usuario_id": 12,
  "tipo_agente": "PLANIFICADOR",
  "fecha_inicio": "2026-10-13T20:10:00Z",
  "fecha_ultimo_msj": "2026-10-13T20:12:00Z",
  "mensajes": [
    { "rol": "USUARIO", "tipo": "TEXTO", "contenido": "Armame mi plan para esta semana", "fecha": "2026-10-13T20:10:00Z" },
    { "rol": "AGENTE", "tipo": "PLAN_SUGERIDO", "contenido": "Prioricé Análisis porque tenés parcial en 5 días...", "fecha": "2026-10-13T20:10:05Z", "plan_id": 31 }
  ]
}
```

## Decisiones de diseño

- Los mensajes van **embebidos**: una conversación se lee siempre completa y, para el volumen de esta tesis, el documento no se acerca al límite de 16 MB de Mongo.
- `archivo` y `enlace` son subdocumentos opcionales: justamente por eso se usa Mongo para el material (en una tabla relacional quedarían muchas columnas nulas).
- El texto del material partido en fragmentos, cada uno con su embedding, vive en **Qdrant** (corpus de conocimiento, ver más arriba), no en Mongo. El texto completo de los archivos no se guarda: solo los fragmentos de los que el estudiante agregó al corpus.

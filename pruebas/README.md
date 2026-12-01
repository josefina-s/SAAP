# Pruebas de SAAP

Casos de prueba de los 10 casos de uso, su ejecución y el ensayo de la demo (Etapa 7). La planilla que se entrega con la tesis es `docs/08-planilla-de-casos-de-prueba.md`; se **genera** desde acá, no se edita a mano.

```
pruebas/
├── api/                 casos ejecutables contra la API real (solo Python estándar, sin instalar nada)
│   ├── casos/           los casos, un archivo por par de casos de uso (cada uno lleva sus pasos y su resultado esperado)
│   ├── ejecutar.py      corre los casos y guarda los resultados
│   └── limpiar.py       borra datos temporales si una corrida se cortó
├── navegador/           pruebas de la interfaz con un Chrome real (Playwright) y el ensayo de la demo
├── resultados/          resultados de la última ejecución (JSON), de donde sale la planilla
└── generar_planilla.py  arma docs/08-planilla-de-casos-de-prueba.md
```

Los tests unitarios y de integración del backend son aparte: `cd backend && mvn verify`.

## Casos contra la API (`pruebas/api`)

Hace falta tener levantados Docker (`docker compose up -d`: PostgreSQL, MongoDB y Qdrant) y el backend (`cd backend && mvn spring-boot:run`). Cada caso crea sus propios usuarios temporales (`casos...@saap.test`), y todo se borra al terminar (Postgres, MongoDB y archivos); **no toca** al usuario de demostración.

Como los casos del asistente dependen de la IA, hay tres modos de arrancar el backend. Cada caso indica en la planilla qué modo necesita; los demás corren en todos:

| Modo | Cómo arrancar el backend | Qué prueba |
|---|---|---|
| **Asistente simulado** | `SAAP_AGENTE_PROVEEDOR=simulado` y `SAAP_RAG_EMBEDDINGS=simulado` (en el `.env` o como variable de entorno) | Los flujos normales de CU-05, CU-06 y CU-10, sin internet. Con `SAAP_RAG_EMBEDDINGS=simulado` también corren los casos que usan el corpus de conocimiento (requisito `RAG`, p. ej. CU05-A4, CU08-N7 a CU08-S2); el corpus vive en Qdrant (por defecto) o en memoria con `SAAP_VECTORES=memoria` (arranca vacío; los casos lo llenan por la API) —los dos dan el mismo resultado—; sin eso se omiten. El runner detecta solo si la búsqueda funciona (sube un `.txt` de prueba y mira si queda indexado) |
| **Kimi sin API key** | por defecto (`kimi`) sin cargar `SAAP_KIMI_API_KEY` | Los fallbacks (E1 de CU-05 y CU-06, E2 de CU-10) |
| **Scheduler rápido** | `SAAP_AGENTE_PROVEEDOR=simulado` y `SAAP_SEGUIMIENTO_CRON="*/10 * * * * *"` | El proceso programado que genera alertas solo (CU-06) |

```
python pruebas/api/ejecutar.py                    # todos los casos que aplican al modo del backend
python pruebas/api/ejecutar.py --cu CU-07         # un caso de uso
python pruebas/api/ejecutar.py --id CU03-N1       # un caso
python pruebas/matriz_replanificacion.py          # escenario de demo en cada día/hora con el reloj fijo (base descartable)
python pruebas/matriz_replanificacion.py --scheduler   # el scheduler real con el cron acelerado
python pruebas/matriz_replanificacion.py --prioridad   # el caso CU03-N4 con el reloj fijo, cada día a las 00:30 y 20:00 y un martes a las 23:30
python pruebas/matriz_replanificacion.py --coordinacion   # seguimiento (hh:00) y replanificación (hh:30) en ambos órdenes
python pruebas/api/ejecutar.py --id CU06-N7 --cron-rapido   # el del scheduler (backend con el cron rápido)
python pruebas/generar_planilla.py                # actualiza docs/08 con los resultados
```

Una corrida parcial se mezcla con los resultados anteriores del mismo modo. Para una planilla completa: correr el modo simulado, el modo sin IA y el caso del scheduler.

Para agregar un caso: escribir una función con el decorador `@caso(...)` en `pruebas/api/casos/` (ver los existentes) y volver a generar la planilla.

## Migrar el RAG viejo (`scripts/migrar_mongo_a_qdrant.py`)

Solo hace falta una vez, si había material indexado en la versión anterior (vectores en la colección `fragmentos` de MongoDB). `python scripts/migrar_mongo_a_qdrant.py --simular` muestra qué haría sin escribir nada; sin `--simular` copia los vectores a Qdrant (sin llamar a OpenAI) y pasa los materiales `LISTO` a `EN_CORPUS`; `--borrar-viejos` borra después la colección vieja. Se puede correr más de una vez sin duplicar.

## Validación del RAG con las APIs reales (`scripts/validar_rag.py`)

No es parte de la suite automática porque llama a Kimi y OpenAI (cuesta centavos y necesita las API keys). Agrega cada apunte al corpus (Qdrant) con `POST /materiales/{id}/indexar`. Se corre a mano con el backend en modo real; ver `docs/12-plan-rag.md`, sección 8. Los apuntes que usa están en `pruebas/rag/material/`.

## Pruebas de la interfaz (`pruebas/navegador`)

Hace falta Docker, el backend y el frontend (`cd frontend && npm run dev`), y tener Chrome instalado.

```
cd pruebas/navegador
npm install                    # la primera vez (instala Playwright)
npm test                       # todas las suites: interfaz, plan, estudio, pomodoro, pausa, dashboard, agente, material, unidades, disponibilidad, evaluaciones, marca, plan_personalizado, progreso, sesion
node ejecutar.mjs plan estudio # solo algunas
node ensayo_demo.mjs           # el ensayo completo de la demo (ver docs/09-guion-de-la-demo.md)
```

- Las suites crean usuarios `@saap.test` (se borran con `python pruebas/api/limpiar.py --todos`; el ensayo de la demo usa el prefijo `casosensayo`).
- `dashboard` y `ensayo_demo` usan al usuario de demostración y lo modifican: después hay que volver a correr `python scripts/datos_de_prueba.py`.
- `agente` incluye el recorrido del corpus: corpus vacío en el chat, «Agregar al corpus», fuentes, «Quitar del corpus» con confirmación y reintento tras un error.
- `ensayo_demo` incluye los pasos del RAG (explicar con fuente, tema fuera del material y apunte fuera del corpus) y el estado del corpus en Material (3 apuntes dentro, el de complejidad fuera). Los datos de demo tienen que haberse cargado con el backend en el mismo modo de embeddings con el que se ensaya (real o simulado). Con Kimi real el chat tarda de 10 a 30 s por respuesta; el ensayo espera hasta 90 s. Para no pisar la base de desarrollo, se puede apuntar a una pila descartable con `SAAP_URL` y `CAPTURAS`.
- Las capturas van a `pruebas/navegador/capturas/` (ignorada por git); las del ensayo, a `docs/demo/capturas/`.
- Los scripts se pueden ver funcionando con el navegador visible agregando `--ver` al ensayo, o cambiando `headless: true` por `false` en una suite.

## Casos que dependen del día y la hora: `SAAP_HOY` y `--prioridad`

Los casos de la API arman fechas con `dia(n)` (hoy más n días). Con `SAAP_HOY="AAAA-MM-DDTHH:MM"` (hora de Buenos Aires) ese «hoy» se simula, y se usa junto con un backend levantado con `SAAP_RELOJ_FIJO` en el mismo momento (en UTC). `python pruebas/matriz_replanificacion.py --prioridad` hace eso para `CU03-N4` y escribe `pruebas/resultados/matriz-prioridad.md`. Resultado del 2026-11-05 (15 de 15 en verde, semana del 16 al 22/11/2026):

| Día y hora simulados (Buenos Aires) | CU03-N4 |
|---|---|
| lunes 16/11 00:30 | ✅ OK |
| lunes 16/11 20:00 | ✅ OK |
| martes 17/11 00:30 | ✅ OK |
| martes 17/11 20:00 | ✅ OK |
| miércoles 18/11 00:30 | ✅ OK |
| miércoles 18/11 20:00 | ✅ OK |
| jueves 19/11 00:30 | ✅ OK |
| jueves 19/11 20:00 | ✅ OK |
| viernes 20/11 00:30 | ✅ OK |
| viernes 20/11 20:00 | ✅ OK |
| sábado 21/11 00:30 | ✅ OK |
| sábado 21/11 20:00 | ✅ OK |
| domingo 22/11 00:30 | ✅ OK |
| domingo 22/11 20:00 | ✅ OK |
| martes 17/11 23:30 | ✅ OK |

## Limpiar los usuarios temporales

Los casos de la API crean usuarios `casos...@saap.test` y los borran solos. Las suites de navegador (estudio, pausa, material, etc.) registran usuarios `@saap.test` con otros nombres y **no los borran**, así que se acumulan en la base. Para borrarlos, con todos sus datos (Postgres, MongoDB y archivos subidos):

```
python pruebas/api/limpiar.py           # solo los de los casos de la API (casos...@saap.test)
python pruebas/api/limpiar.py --todos   # todos los @saap.test, también los de las suites de navegador
```

Solo toca correos `@saap.test`: nunca al usuario de demostración ni a ningún otro dominio. Con la base o la carpeta de archivos de una pila descartable, usar las mismas variables de entorno que las suites (`POSTGRES_DB`, `MONGO_DB`, `SAAP_UPLOADS_DIR`).

## Experimento de chunks del RAG

`python pruebas/rag/experimento/ejecutar.py` compara tamaños de fragmento, superposición, tipo de corte, limpieza y título contra el examen del RAG, con embeddings reales de OpenAI (centavos). Cómo correrlo y leer el informe: `pruebas/rag/experimento/README.md`.

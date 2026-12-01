# Casos de uso

Los 10 casos de uso principales del sistema, aprobados por el director de tesis. Sirven como especificación funcional: cada uno indica actor, precondiciones, flujo normal, alternativos, excepciones y postcondiciones.

## Índice

| ID | Caso de uso | Módulo | Etapa |
|---|---|---|---|
| CU-01 | Registrar / Iniciar sesión | 1 Autenticación | 1 |
| CU-02 | Cargar materia y disponibilidad horaria | 2 Gestión académica / 4 Planificación | 1 |
| CU-03 | Generar plan de estudio automático | 4 Planificación | 2 |
| CU-04A | Replanificar a pedido ante un cambio | 4 Planificación | 2 |
| CU-04B | Replanificación automática por desvío | 4 Planificación | 2 |
| CU-05 | Conversar con el agente planificador para construir el plan | 5 Agente de IA | 5 |
| CU-06 | Recibir alerta del agente de seguimiento | 5 Agente de IA | 5 |
| CU-07 | Registrar y valorar una sesión de estudio | 6 Estudio y concentración | 3 |
| CU-08 | Cargar material de estudio | 3 Material de estudio | 6 |
| CU-09 | Consultar dashboard de cumplimiento y métricas | 7 Seguimiento y métricas | 4 |
| CU-10 | Solicitar resumen académico personalizado al agente | 5 Agente de IA | 5 |

Relación de extensión: CU-04A (replanificar a pedido) puede dispararse desde CU-02 (cambio de disponibilidad o excepción), CU-03 (sobrecarga), CU-05 (pedido al agente), CU-06 (alerta) y CU-07 (sesión no cumplida). CU-04B (replanificación automática por desvío) lo dispara el sistema, sin intervención del estudiante.

---

## CU-01: Registrar / Iniciar sesión

**Actor principal:** usuario no autenticado (estudiante).

**Descripción:** el estudiante crea una cuenta o inicia sesión para acceder a sus datos académicos.

**Precondiciones:** el estudiante tiene un correo electrónico válido. Para iniciar sesión, ya tiene una cuenta.

**Flujo normal – registro**

| Paso | Actor | Sistema |
|---|---|---|
| 1 | Selecciona "Registrarse" | Muestra el formulario (nombre, correo, contraseña) |
| 2 | Completa los datos y confirma | Valida el formato y que el correo no esté registrado |
| 3 | — | Crea la cuenta y genera la sesión (token) |
| 4 | — | Redirige a la pantalla principal |

**Flujo normal – inicio de sesión**

| Paso | Actor | Sistema |
|---|---|---|
| 1 | Selecciona "Iniciar sesión" e ingresa correo y contraseña | Busca el usuario y valida la contraseña |
| 2 | — | Genera la sesión (token) y redirige a la pantalla principal |

**Excepciones**
- E1. Correo ya registrado: informa el error y sugiere iniciar sesión.
- E2. Credenciales incorrectas: mensaje genérico, sin indicar si falló el correo o la contraseña; permite reintentar.
- E3. Datos inválidos (correo mal formado, contraseña débil): informa el error específico antes de continuar.

**Postcondiciones de éxito:** sesión activa con los datos del estudiante asociados. **De fallo:** no se crea sesión; se informa el motivo.

**Información adicional:** actores secundarios: ninguno. Frecuencia: registro una vez, login diario. Criticidad: alta (puerta de entrada).

**Endpoints:** `POST /api/auth/registro`, `POST /api/auth/login`.

---

## CU-02: Cargar materia y disponibilidad horaria

**Actor principal:** usuario autenticado (estudiante).

**Descripción:** el estudiante registra una materia (con unidades y evaluaciones conocidas) y define su disponibilidad horaria con bloques recurrentes, pudiendo marcar excepciones puntuales. Es la información base para generar el plan.

**Precondiciones:** usuario autenticado; sistema online.

**Flujo normal**

| Paso | Actor | Sistema |
|---|---|---|
| 1 | Entra a "Materias" y elige "Agregar materia" | Muestra el formulario de alta |
| 2 | Ingresa nombre, profesor (opcional) y unidades | Valida el formato |
| 3 | Ingresa fechas de evaluaciones o entregas conocidas | Las asocia a la materia |
| 4 | Confirma | Guarda la materia con estado `CURSANDO` |
| 5 | Entra a "Disponibilidad horaria" | Muestra una grilla semanal editable |
| 6 | Define bloques recurrentes (día de la semana, hora de inicio, hora de fin) | Valida que no se superpongan |
| 7 | Confirma | Guarda cada bloque con `recurrente = true` |

**Flujos alternativos**
- A. Editar disponibilidad con un plan ya existente: el sistema avisa que el plan puede verse afectado y ofrece replanificar (CU-04A).
- B. Cargar una excepción puntual (por ejemplo "este martes 14/10 no puedo" o "este sábado tengo 2 horas extra"): el estudiante indica fecha y bloque, y si bloquea o agrega tiempo. Se guarda con `recurrente = false`, `fecha` y `es_disponible`. Si hay un plan activo que incluye esa fecha, se dispara CU-04.

**Excepciones**
- E1. Datos de materia incompletos: se resaltan los campos faltantes y se bloquea el guardado.
- E2. Superposición de bloques (recurrentes o de excepción): se informa el conflicto y se pide corregir.

**Postcondiciones de éxito:** materia registrada y disponibilidad actualizada. **De fallo:** no se guarda nada; se informa el motivo.

**Información adicional:** frecuencia: baja para la disponibilidad recurrente, media-alta para las excepciones. Criticidad: alta.

**Modelo de disponibilidad:** lista de bloques con `dia_semana` (1 = lunes a 7 = domingo) solo si son recurrentes, `fecha` solo si son excepciones, `hora_inicio`, `hora_fin`, `recurrente` y `es_disponible`.

**Endpoints:** `POST /api/materias` (con unidades y evaluaciones), `GET/PUT/DELETE /api/materias/{id}`, `POST /api/disponibilidad`, `POST /api/disponibilidad/excepciones`.

---

## CU-03: Generar plan de estudio automático

**Actor principal:** usuario autenticado. **Actor secundario:** motor de planificación (interno).

**Descripción:** el sistema genera un cronograma de estudio a partir de materias, evaluaciones, disponibilidad (bloques recurrentes combinados con las excepciones del período) y progreso, priorizando lo más urgente o importante.

**Precondiciones:** usuario autenticado; al menos una materia cargada y disponibilidad definida (CU-02).

**Flujo normal**

| Paso | Actor | Sistema |
|---|---|---|
| 1 | Elige "Generar plan de estudio" | Abre un asistente de 4 pasos |
| 2 | **Paso 1, tipo:** elige por examen o por aprendizaje | Explica cada tipo |
| 3 | **Paso 2, alcance:** elige automático (todas las materias en curso) o personalizado (materias, temas y, en el plan por examen, la evaluación para la que se prepara cada materia; por defecto, la próxima) | Recopila materias activas, evaluaciones, progreso y disponibilidad (recurrentes + excepciones del período) |
| 4 | **Paso 3, parámetros:** indica desde cuándo (y, en el plan por aprendizaje, hasta cuándo) y, si quiere, el máximo de horas por día y por semana | Valida fechas y topes |
| 5 | **Paso 4, vista previa** | Calcula la distribución con el motor, usando solo los bloques disponibles, y muestra el **informe de viabilidad** (horas necesarias, disponibles y faltantes por evaluación o materia), los avisos de lo que quedó afuera, las metas semanales (aprendizaje) y el cronograma en el calendario, con el repaso distinguido y el motivo de cada actividad |
| 6 | Revisa el informe y el calendario | — |
| 7 | Confirma | Activa el plan como vigente |

**Flujos alternativos**
- A. El estudiante no confirma: se descarta la propuesta y puede generar otra.
- B. **Plan personalizado:** en el paso 2 el estudiante elige qué materias (en curso) y qué temas (unidades) de cada una entran en el plan, y en un plan por examen para qué evaluación se prepara cada materia. El tipo de plan se elige **una sola vez y rige para todo el plan**. La selección (temas y evaluación objetivo), el período y los topes se guardan con el plan, así que al replanificar (CU-04A y CU-04B) el plan sigue incluyendo solo eso. Una materia sin unidades cargadas no se puede elegir (hay que cargarle temas). En el plan automático entran todas las materias en curso con temas pendientes.
- C. **Cambiar parámetros:** desde la vista previa el estudiante vuelve al paso 3 sin perder lo elegido y genera otra propuesta.
- D. **Eliminar el plan vigente:** el estudiante elimina su plan activo. El plan pasa a `DESCARTADO` (borrado lógico, no se borran filas). Se conservan sus sesiones de estudio y sus actividades cumplidas, no cumplidas y reprogramadas, para que el dashboard y el historial no pierdan datos; las actividades pendientes se descartan. Un plan cuya fecha de fin ya pasó no hace falta eliminarlo: pasa solo a `FINALIZADO`. Sin plan activo, la aplicación ofrece «Generar plan nuevo».

**Excepciones**
- E1. Sobrecarga: la disponibilidad no alcanza para la carga pendiente. Se avisa antes de confirmar y se sugiere ajustar disponibilidad o prioridades.
- E2. Falta información mínima: se informa y se redirige a CU-02.
- E3. Pedido inválido (sin materias, materia de otro estudiante o que no está en curso, tema que no pertenece a la materia, lista de temas vacía, materia repetida o sin unidades, evaluación de otra materia, ya rendida o vencida, tipo o alcance ausente o desconocido, fecha de inicio en el pasado, fecha de fin anterior al inicio, topes de horas fuera de rango): se rechaza con un mensaje claro y no se crea ningún plan.
- E4. Algo queda afuera del plan (materia sin evaluación futura en el plan por examen, sin unidades o sin trabajo pendiente): el plan se genera con el resto y los avisos lo informan; si no queda nada para planificar, el error enumera los avisos.
- E5. Modificación simultánea del plan (por ejemplo, el plan se modificó desde otra pestaña o por la replanificación automática mientras el estudiante confirmaba o eliminaba): se informa el conflicto y se le pide recargar el plan antes de volver a intentar.

**Postcondiciones de éxito:** plan activo, visible en el calendario, con actividades en bloques concretos; si había un plan anterior, queda como «reemplazado» (`REEMPLAZADO`). **De fallo:** no se genera plan; se informa el motivo.

**Información adicional:** criticidad alta (núcleo del sistema). No usa IA: lo calcula el motor de planificación (el algoritmo está descrito en `algoritmo-planificador.md` y los escenarios probados en `11-escenarios-del-motor.md`).

**Endpoints:** `POST /api/planes/generar`, `POST /api/planes/confirmar`, `GET /api/planes/activo`, `DELETE /api/planes/{id}`.

---

## CU-04A: Replanificar a pedido ante un cambio

**Actor principal:** usuario autenticado. **Actor secundario:** motor de planificación (interno).

**Descripción:** ante un evento que afecta el plan vigente (sesión incumplida, cambio de fecha de una evaluación o excepción de disponibilidad), el sistema recalcula el cronograma restante y se lo propone al estudiante, que decide si lo aplica. No hace falta reconstruir el plan a mano.

**Precondiciones:** usuario autenticado; plan de estudio activo (CU-03).

**Flujo normal**

| Paso | Actor | Sistema |
|---|---|---|
| 1 | Marca una sesión como no cumplida, modifica la fecha de una evaluación, carga una excepción de disponibilidad o pide replanificar | Registra el evento |
| 2 | — | Detecta que el evento afecta al plan vigente |
| 3 | — | Recalcula las actividades restantes con la disponibilidad actualizada, con lo guardado del plan (tipo, temas, evaluación objetivo, período y topes), descontando lo que el estudiante **realmente estudió** (sesiones reales) y respetando el **congelamiento de 2 horas**: no mueve lo que empieza dentro de las próximas 2 horas |
| 4 | Revisa los cambios | Muestra la propuesta con la comparación entre el plan anterior y el nuevo |
| 5 | Confirma | Aplica el nuevo cronograma al plan vigente y guarda la replanificación en el historial (con su origen y motivo) |

**Flujos alternativos**
- A. El estudiante rechaza la propuesta: el plan anterior se mantiene y el desvío queda registrado para las métricas de cumplimiento.
- B. Sin cambios: el recálculo da el mismo cronograma. Se informa que el plan ya está al día y no se guarda nada.
- C. Pedido desde el agente (CU-05): el estudiante pide replanificar conversando con el asistente («replanificá mi plan»). Se ejecuta el mismo recálculo y la replanificación queda en el historial con origen `ASISTENTE`.
- D. Pedido desde una alerta (CU-06): el estudiante toca la acción sugerida de una alerta de desvío y se sigue el flujo normal desde el paso 3.

**Excepciones**
- E1. Sobrecarga tras reorganizar: se avisa antes de aplicar los cambios y el estudiante decide cómo seguir.
- E2. Algo queda afuera tras reorganizar (por ejemplo, la evaluación elegida ya pasó): la evaluación objetivo pasa a la siguiente de la materia, o la materia queda fuera del plan, y la replanificación lo informa en `avisos` en lugar de cambiarlo en silencio.
- E3. Modificación simultánea del plan (otra pestaña o la replanificación automática lo cambiaron mientras se confirmaba): se informa el conflicto y se pide recargar el plan.
- E4. No se puede recalcular: se informa el motivo, el plan anterior se mantiene y, si el evento era una sesión no cumplida, esa sesión igual queda registrada.

**Postcondiciones de éxito:** plan actualizado, sin actividades vencidas ni inconsistentes, con la replanificación en el historial. **De fallo:** el plan anterior se mantiene; el desvío queda registrado.

**Información adicional:** criticidad alta (diferencial del sistema). Puede dispararse desde CU-02, CU-03, CU-05, CU-06 y CU-07. No usa IA: lo calcula el motor de planificación (ver `algoritmo-planificador.md`, sección 9).

**Endpoints:** `POST /api/planes/eventos`, `PUT /api/planes/{id}/actualizar`, `GET /api/planes/{id}/replanificaciones`.

---

## CU-04B: Replanificación automática por desvío

**Actor principal:** sistema (temporizador). **Actores secundarios:** estudiante (recibe el aviso) y API de Kimi (opcional: solo para redactar el texto de la alerta).

**Descripción:** el sistema detecta por su cuenta que el estudiante se desvió del plan y lo reorganiza sin pedirle confirmación; después le avisa qué pasó y por qué.

**Precondiciones:** plan de estudio activo (CU-03) con actividades ya transcurridas.

**Flujo normal**

| Paso | Actor | Sistema |
|---|---|---|
| 1 | — | Se dispara cada hora a las hh:30 (temporizador) o cuando el estudiante abre Inicio o Plan |
| 2 | — | Marca como no cumplidas las actividades vencidas de los días ya cerrados (lo de hoy no se toca hasta mañana) |
| 3 | — | Evalúa la ventana de los últimos 3 días cerrados posteriores a la última replanificación (las actividades reprogramadas no cuentan) |
| 4 | — | Hay desvío si en esa ventana hay al menos 2 actividades o 60 minutos planificados y el 30 % o más de esos minutos no se cumplió; se hace a lo sumo una replanificación automática por día |
| 5 | — | Recalcula el plan (como en CU-04A) y lo aplica sin pedir confirmación |
| 6 | — | Guarda la replanificación en el historial con origen `AUTOMATICA` y motivo `DESVIO` |
| 7 | Ve la alerta en la plataforma | Crea una alerta que cuenta qué pasó y por qué (el texto lo puede redactar Kimi) |

**Flujos alternativos**
- A. Sin desvío: no se hace nada.
- B. Desvío con sobrecarga: la propuesta no entra en la disponibilidad, por lo que **no se aplica**. Solo se avisa (alerta `SOBRECARGA_PLAN`, a lo sumo una cada 48 horas) con el faltante en horas y el consejo de ampliar la disponibilidad o cambiar la evaluación objetivo.
- C. Sin cambios: el recálculo da el mismo plan; no se guarda nada.

**Excepciones**
- E1. Falla la API de Kimi: la alerta se genera con un texto basado en reglas (`generada_con_ia = false`).
- E2. Modificación simultánea del plan (el estudiante lo cambió mientras se recalculaba): se descarta el intento y se reintenta en la siguiente vuelta.
- E3. Falla con un estudiante: se registra y se sigue con los demás; un estudiante con problemas no frena al resto.

**Postcondiciones de éxito:** plan reorganizado, replanificación en el historial y estudiante avisado. **De fallo:** el plan queda como estaba; si hubo sobrecarga, el estudiante recibe el aviso.

**Información adicional:** criticidad alta. Se implementa con un scheduler de Spring (`@Scheduled`), igual que el seguimiento de CU-06. Ver `algoritmo-planificador.md`, sección 9.

**Endpoints:** `POST /api/planes/verificar-desvio`. El temporizador no tiene endpoint.

---

## CU-05: Conversar con el agente planificador para construir el plan

**Actor principal:** usuario autenticado. **Actores secundarios:** API de Kimi; API de OpenAI (solo para buscar en el material, flujo alternativo B).

**Descripción:** el estudiante construye o ajusta su plan conversando en lenguaje natural con el agente, como alternativa o complemento al planificador automático (CU-03).

**Precondiciones:** usuario autenticado; al menos una materia cargada; sistema online y API de Kimi disponible.

**Flujo normal**

| Paso | Actor | Sistema |
|---|---|---|
| 1 | Abre el chat e indica su intención ("armame mi plan para esta semana") | Recibe el mensaje y consulta el contexto académico y de disponibilidad |
| 2 | — | Formula una propuesta de plan |
| 3 | — | La comunica en lenguaje natural, explicando los criterios |
| 4 | Pide ajustes ("no puedo el martes a la tarde") | Ajusta la propuesta |
| 5 | Confirma la propuesta final | Aplica el plan como plan activo |

**Flujos alternativos**
- A. Pedido ajeno a la planificación o tarea completa (por ejemplo, hacer el trabajo práctico, responder un examen, la receta de una pasta frola, un código en Python o un consejo médico): el agente responde con un texto fijo del sistema que no puede responder a esa consulta, que su función se limita a la organización, planificación y seguimiento del estudio, y que no actúa como tutor ni como asistente general. No modifica nada y queda disponible para seguir planificando.
- B. Consulta sobre un tema del material (RAG): el estudiante pide que le explique un tema («explicame qué es una derivada»). El sistema busca en el **corpus de conocimiento** del estudiante (los materiales que él eligió agregar en CU-08, guardados con sus vectores en una base vectorial, Qdrant) los fragmentos más relacionados con la pregunta y el agente responde usando solo esos fragmentos, indicando de qué material salió la explicación. Lo mismo vale para un ejercicio puntual con datos («un resorte de 200 N/m se comprime 10 cm, ¿cuánta energía almacena?»): lo resuelve aplicando la fórmula o el método que figura en su corpus, mostrando el procedimiento y citando la fuente. Si el estudiante todavía no agregó nada a su corpus, el agente lo dice y explica cómo hacerlo (sección Material, «Agregar al corpus»), con un acceso directo. Si en su corpus no hay nada relacionado, o no trae el método, responde que no lo encuentra en su material: nunca explica ni resuelve con conocimiento propio. Solo se usa el corpus del propio estudiante. Si la base vectorial no responde, el agente avisa que no puede buscar en el material y ofrece lo demás.
- C. Consulta de sus datos: el estudiante pregunta por su progreso, por cuándo es su próxima evaluación y cómo viene con ella, y el agente responde con los datos de sus materias, evaluaciones, plan y avance.

**Excepciones**
- E1. Falla la API de Kimi: se informa el inconveniente y se ofrece el planificador automático (CU-03).
- E2. Falla la búsqueda en el material (por ejemplo, no responde la API de embeddings): el agente avisa que no pudo buscar en el material en este momento. El resto del chat sigue funcionando.

**Postcondiciones de éxito:** plan activo construido o ajustado por conversación; la conversación queda en el historial. **De fallo:** no se modifica ningún plan; se informa el motivo y se ofrece una alternativa.

**Información adicional:** criticidad media-alta. Pendiente de decidir en la Etapa 5 si el plan lo calcula Kimi o si Kimi interpreta el pedido y el motor de planificación calcula (ver `07-decisiones-y-pendientes.md`).

**Endpoints:** `POST /api/agente/chat`.

---

## CU-06: Recibir alerta del agente de seguimiento

**Actor principal:** sistema (agente de seguimiento, proceso programado). **Actores secundarios:** estudiante (receptor), API de Kimi.

**Descripción:** el sistema analiza periódicamente el avance del estudiante frente a su plan y, si detecta un desvío relevante, genera una alerta sin que el estudiante la pida.

**Precondiciones:** plan activo con actividades ya transcurridas o en curso; el estudiante ve las alertas al autenticarse.

**Flujo normal**

| Paso | Actor | Sistema |
|---|---|---|
| 1 | — | Evalúa periódicamente el cumplimiento del plan y el progreso por materia |
| 2 | — | Detecta un desvío significativo (sesiones no cumplidas acumuladas, examen próximo con poco avance) |
| 3 | — | Genera la alerta con una explicación en lenguaje natural y una acción sugerida |
| 4 | Ve la alerta en la plataforma | Muestra la alerta y la acción sugerida |
| 5 | Opcionalmente, replanifica desde la alerta | Deriva a CU-04A |

**Flujos alternativos**
- A. Sin desvíos relevantes: no se genera alerta.

**Excepciones**
- E1. Falla la API de Kimi: se genera una alerta básica basada en reglas (`generada_con_ia = false`) y se reintenta la explicación más tarde.

**Postcondiciones de éxito:** el estudiante queda informado del desvío. **De fallo:** no hay alerta (sin desvío) o es básica (falla de IA).

**Información adicional:** criticidad alta. Se implementa con un scheduler de Spring (`@Scheduled`).

**Endpoints:** `GET /api/alertas`, `PUT /api/alertas/{id}/leida`. La evaluación periódica no tiene endpoint.

---

## CU-07: Registrar y valorar una sesión de estudio

**Actor principal:** usuario autenticado.

**Descripción:** el estudiante ejecuta una sesión con las herramientas de concentración (modo estudio o pomodoro) y la registra con una valoración de productividad.

**Precondiciones:** usuario autenticado; opcionalmente hay una actividad planificada.

**Flujo normal**

| Paso | Actor | Sistema |
|---|---|---|
| 1 | Elige modo estudio o pomodoro | Muestra la configuración de la sesión |
| 2 | Define opcionalmente un objetivo y, si no elige una actividad planificada, la unidad que va a estudiar | Los guarda asociados a la sesión (la unidad de una actividad planificada se toma de la actividad) |
| 3 | Inicia la sesión | Empieza a registrar el tiempo |
| 4 | Estudia | Controla el tiempo (y bloques y descansos en pomodoro) |
| 5 | Finaliza | Detiene el registro |
| 6 | Indica la valoración (1 a 5) y si cumplió el objetivo | Guarda la sesión en el historial, asociada a la materia |

**Flujos alternativos**
- A. Registro manual de estudio externo: el estudiante carga materia, duración y valoración sin usar el cronómetro (`modo = MANUAL`). Puede indicar la unidad estudiada (opcional, de esa materia) o, igual que al iniciar el cronómetro, una actividad pendiente del plan (opcional): entonces se toman su materia y su unidad y la actividad queda cumplida.
- B. Pausar y reanudar: durante la sesión (modo estudio o pomodoro) el estudiante puede pausar el cronómetro y reanudarlo. El tiempo en pausa no cuenta como estudio y la pausa se conserva si recarga la página.
- C. Retomar una interrupción: si interrumpió la sesión sin querer, puede volver atrás dentro de la hora siguiente (desde la pantalla de valoración o desde el historial). La sesión vuelve a estar en curso con el tiempo que ya había estudiado; el tiempo que estuvo cerrada no se suma. Solo si no hay otra sesión en curso.

**La unidad y el plan.** La unidad es opcional pero tiene un efecto: los minutos reales de las sesiones cerradas con unidad se descuentan del trabajo pendiente de esa unidad al generar, confirmar o replanificar el plan (se toma lo mayor entre esos minutos y el progreso que cargó el estudiante, no la suma; cada sesión cuenta como máximo 240 minutos). Una sesión sin unidad se guarda y cuenta en las métricas, pero no ajusta el plan. Una sesión de una actividad de repaso no cuenta como estudio.

**Excepciones**
- E1. Interrupción antes de finalizar: se registra el tiempo parcial (`estado = INTERRUMPIDA`).

**Postcondiciones de éxito:** sesión en el historial, horas por materia actualizadas, datos disponibles para las métricas. **De fallo:** la sesión no se guarda; se informa el motivo.

**Información adicional:** frecuencia diaria. Criticidad alta. Una sesión no cumplida de una actividad planificada puede disparar CU-04A.

**Endpoints:** `POST /api/sesiones/iniciar`, `PUT /api/sesiones/{id}/finalizar`, `PUT /api/sesiones/{id}/pausar`, `PUT /api/sesiones/{id}/reanudar`, `PUT /api/sesiones/{id}/retomar`, `PUT /api/sesiones/{id}/valorar`, `POST /api/sesiones/manual`, `GET /api/sesiones`.

---

## CU-08: Cargar material de estudio

**Actor principal:** usuario autenticado. **Actores secundarios:** almacenamiento local de archivos; API de OpenAI (embeddings) y Qdrant (base vectorial del corpus de conocimiento), para que el agente pueda explicar el contenido (CU-05, flujo B).

**Descripción:** el estudiante sube un archivo o vincula un video o enlace como material, asociado a una materia y opcionalmente a una unidad.

**Precondiciones:** usuario autenticado; al menos una materia cargada.

**Flujo normal**

| Paso | Actor | Sistema |
|---|---|---|
| 1 | Entra a la materia y elige "Agregar material" | Muestra las opciones de tipo |
| 2 | Elige el tipo: archivo (PDF, Word, PPT, imagen, Excel, texto .txt o .md), video o enlace | Muestra el formulario correspondiente (para archivos, con la casilla opcional «Agregar al corpus de conocimiento», desmarcada) |
| 3 | Sube el archivo o ingresa la URL, y opcionalmente lo asocia a una unidad | Valida tipo y tamaño |
| 4 | Confirma | Guarda el archivo en disco y la metadata en MongoDB. El material queda «sin indexar» (fuera del corpus), salvo que se haya marcado la casilla |
| 5 | Toca «Agregar al corpus» en un archivo con texto (PDF, Word, PowerPoint, .txt, .md) | Extrae el texto en el propio backend (sin llamar a ninguna API: PDFBox para PDF y Apache POI para Word y PowerPoint), lo parte en fragmentos de unos 800 caracteres y guarda cada uno con su embedding en el corpus de conocimiento (Qdrant), para que el agente pueda explicar el tema (RAG). Muestra un indicador de carga y queda «en el corpus» |
| 6 | Opcionalmente, toca «Quitar del corpus» y confirma | Borra sus fragmentos del corpus; el archivo y el material se conservan |

**Excepciones**
- E1. Archivo mayor al máximo permitido: se rechaza e informa el límite.
- E2. URL inválida: se informa antes de guardar.
- A6. Un PDF o presentación que es mayormente imágenes (la mitad o más de sus páginas o diapositivas sin texto, con al menos 5): el material queda en la biblioteca con el texto que sí tenga y se avisa cuántas páginas se pudieron leer y que no se hace OCR (no es un error).
- E3. Falla el agregado al corpus (sin API key, sin conexión, o un PDF escaneado sin texto): el material se guarda igual, queda con estado «error» y el motivo, fuera del corpus, y se puede reintentar. Si Qdrant no responde, se informa con un mensaje claro y el material conserva su estado.
- E4. Videos, enlaces y archivos sin texto (Excel, imágenes) no se pueden agregar al corpus: el botón aparece deshabilitado explicando por qué (y la API responde 409 `MATERIAL_NO_INDEXABLE`).

**Postcondiciones de éxito:** material disponible, asociado a la materia (y unidad), accesible por búsqueda y, si el estudiante lo agregó, presente en su corpus de conocimiento para el agente. Borrar el material, la unidad o la materia también lo quita del corpus. **De fallo:** no se guarda; se informa el motivo.

**Información adicional:** criticidad media. **Versión mínima para la demo:** subir, listar, buscar por título y abrir PDF e imágenes en el navegador. El visualizador integrado completo queda para después.

**Endpoints:** `POST /api/materiales` (multipart; solo guarda, con `agregarAlCorpus=true` opcional), `GET /api/materiales?materiaId=&q=`, `GET /api/materiales/{id}/archivo`, `DELETE /api/materiales/{id}`, `POST /api/materiales/{id}/indexar` (agrega al corpus; idempotente; sirve para reintentar), `DELETE /api/materiales/{id}/indexar` (lo quita del corpus) y `GET /api/corpus` (resumen: materiales y fragmentos). Ver `12-plan-rag.md`, sección 9.

---

## CU-09: Consultar dashboard de cumplimiento y métricas

**Actor principal:** usuario autenticado.

**Descripción:** el estudiante ve un resumen de su desempeño: horas estudiadas, progreso por materia, cumplimiento del plan y estadísticas de rendimiento.

**Precondiciones:** usuario autenticado.

**Flujo normal**

| Paso | Actor | Sistema |
|---|---|---|
| 1 | Entra al "Dashboard" | Calcula las métricas |
| 2 | — | Presenta gráficos y resúmenes |
| 3 | Filtra por período o materia | Actualiza la visualización |

**Flujos alternativos**
- A. **Consultar el progreso del plan:** el estudiante abre la pantalla «Progreso del plan» y ve el estado general del plan (activo, finalizado, reemplazado o descartado), con una explicación en palabras simples de por qué está «al día», «algo atrasado» o «atrasado» y un consejo de qué hacer (reglas fijas, sin IA), los contadores de actividades (cumplidas, no cumplidas, pendientes y reprogramadas), el avance por materia y por semana, la actividad reciente (las actividades nuevas de la última replanificación llevan la marca «Nueva»), el historial de replanificaciones (con su origen y motivo), el estudio hecho fuera del plan y el informe de viabilidad del plan vigente. Donde no hay datos se muestran avisos en lugar de gráficos vacíos.

**Excepciones**
- E1. Datos insuficientes: se muestra un aviso en lugar de un gráfico vacío o erróneo.

**Postcondiciones de éxito:** el estudiante ve su desempeño actualizado. **De fallo:** no aplica (consulta de solo lectura).

**Información adicional:** criticidad media-alta. Las métricas se calculan con consultas sobre `sesion_estudio`, `actividad_planificada`, `evaluacion` y `unidad`; no se guardan.

**Endpoints:** `GET /api/dashboard?desde=&hasta=&materiaId=`, `GET /api/planes/{id}/progreso`.

---

## CU-10: Solicitar resumen académico personalizado al agente

**Actor principal:** usuario autenticado. **Actor secundario:** API de Kimi.

**Descripción:** el estudiante pide al agente una explicación en lenguaje natural de cómo viene evolucionando.

**Precondiciones:** usuario autenticado; actividad suficiente registrada; API de Kimi disponible.

**Flujo normal**

| Paso | Actor | Sistema |
|---|---|---|
| 1 | Pide un resumen de su evolución | Recopila cumplimiento del plan, horas, progreso y notas recientes |
| 2 | — | Envía los datos al agente de IA |
| 3 | — | Genera una explicación con logros, problemas y recomendaciones |
| 4 | Lee el resumen | Lo muestra en la plataforma y lo guarda en el historial |

**Excepciones**
- E1. Datos insuficientes: el agente lo informa y sugiere generar más actividad.
- E2. Falla la API de Kimi: se informa y se ofrece el dashboard (CU-09).

**Postcondiciones de éxito:** el estudiante recibe una lectura interpretada de su desempeño. **De fallo:** sin resumen; se ofrece el dashboard.

**Información adicional:** criticidad media. Reutiliza los datos de CU-09 presentados en lenguaje natural.

**Endpoints:** `GET /api/agente/resumen`.

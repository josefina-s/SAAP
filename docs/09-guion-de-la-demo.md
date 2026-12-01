# Guion de la demo a Gastón (martes 17/11/2026)

Dura unos **20 minutos** más las preguntas. Recorre los 10 casos de uso de punta a punta con un estudiante de demostración que ya tiene materias, plan, sesiones, alertas y material. Todo corre en la computadora de la autora, sin nube.

Se probó completo con un Chrome real (`pruebas/navegador/ensayo_demo.mjs`): **sin errores**, y las capturas de cada paso están en `docs/demo/capturas/` (son el plan B si algo falla en vivo).

## 1. Antes de la demo

### El día anterior (lunes 16/11, ensayo)

1. Tener a mano: Java 21, Maven, Node, Docker Desktop, Chrome.
2. Hacer el ensayo completo **a mano, con el guion de abajo, cronometrando**. Después correr el ensayo automático (ver más abajo) para confirmar que nada se rompió.
3. Decidir **qué asistente se usa** (ver «El asistente en la demo»).
4. Dejar la computadora enchufada, con las notificaciones del sistema silenciadas y el brillo alto.

### 30 minutos antes

| Paso | Comando (desde la raíz del repo, salvo indicación) | Se ve bien si... |
|---|---|---|
| 1. Bases de datos | `docker compose up -d` | `docker ps` muestra `saap-postgres`, `saap-mongo` y `saap-qdrant`. Después de levantar el backend, `http://localhost:8080/api/health` tiene que decir `"qdrant":true` (el corpus de conocimiento) |
| 2. Backend | `cd backend` y `mvn spring-boot:run` (con `JAVA_HOME` en Java 21) | en la consola dice `Started SaapApplication` |
| 3. Frontend | `cd frontend` y `npm run dev` | abre en http://localhost:5173 |
| 4. Datos de demo | `python scripts/datos_de_prueba.py` | termina en «Listo» (tarda unos 30 segundos) |
| 5. Chequeo | abrir http://localhost:5173 **sin ingresar con la cuenta de demo** (ver el aviso de abajo) y correr `docker exec saap-postgres psql -U saap -d saap -t -A -c "select count(*) from replanificacion where origen = 'AUTOMATICA'"` | la portada carga y el comando devuelve **0**: la replanificación automática de la demo sigue sin usarse |

Chequeos finales (solo después de que la demo ya mostró la replanificación automática, o en un ensayo): la **campana** muestra **2** alertas sin leer (antes de entrar había 2: «sesiones vencidas» y el parcial cercano; la replanificación automática deja **leída** la de sesiones vencidas, porque ya reorganizó esas sesiones, y suma la suya, «Tu plan se replanificó automáticamente»); en la lista de Alertas siguen apareciendo las **3**, una de ellas ya leída; en **Material** hay **12** materiales; en **Materias** hay **10** materias (5 cursando y 5 aprobadas); el **Asistente** muestra el aviso correcto (ver abajo).

Preparar el navegador: Chrome a 100 % de zoom (resolución probada: 1366×768 o más), una sola pestaña con la app y otra con `docs/demo/capturas/` por si hace falta el plan B. Cerrar el resto.

**Importante:** correr `python scripts/datos_de_prueba.py` **justo antes** de empezar. La demo cambia los datos (se confirman planes, se registran sesiones): para repetirla hay que volver a cargarlos.

### Verificado: la replanificación automática funciona cualquier día y a cualquier hora

El escenario de `scripts/datos_de_prueba.py` se probó con el reloj del backend congelado (`SAAP_RELOJ_FIJO`) en cada día de la semana de la demo y, para el martes 17/11, a distintas horas, sobre una base descartable (`python pruebas/matriz_replanificacion.py`). En todos los casos la primera llamada a `POST /api/planes/verificar-desvio` replanifica sin sobrecarga y la segunda no hace nada:

| Día y hora simulados (Buenos Aires) | 1.ª llamada: replanificado | 2.ª llamada: replanificado | Sobrecarga | Resultado |
|---|---|---|---|---|
| lunes 16/11 17:15 | sí | no | no | ✅ OK |
| martes 17/11 17:15 | sí | no | no | ✅ OK |
| miércoles 18/11 17:15 | sí | no | no | ✅ OK |
| jueves 19/11 17:15 | sí | no | no | ✅ OK |
| viernes 20/11 17:15 | sí | no | no | ✅ OK |
| sábado 21/11 17:15 | sí | no | no | ✅ OK |
| domingo 22/11 17:15 | sí | no | no | ✅ OK |
| martes 17/11 00:05 | sí | no | no | ✅ OK |
| martes 17/11 08:00 | sí | no | no | ✅ OK |
| martes 17/11 12:00 | sí | no | no | ✅ OK |
| martes 17/11 15:00 | sí | no | no | ✅ OK |
| martes 17/11 19:00 | sí | no | no | ✅ OK |
| martes 17/11 20:30 | sí | no | no | ✅ OK |
| martes 17/11 22:00 | sí | no | no | ✅ OK |
| martes 17/11 23:45 | sí | no | no | ✅ OK |

Para que esto se cumpla se amplió la disponibilidad del usuario de demo (lunes a viernes de 16:00 a 22:00, sábado de 9:00 a 18:00 y domingo de 10:00 a 16:00): con la anterior (17:00 a 22:00 y sin domingos) varios días daban sobrecarga y el plan no se reorganizaba solo. También se probó el **scheduler real** (`python pruebas/matriz_replanificacion.py --scheduler`, cron cada 10 segundos): dispara solo, replanifica una sola vez en el día, un usuario con el plan roto no frena a los demás y, corriendo junto con el seguimiento de alertas, no se duplican avisos.

**La replanificación automática se consume.** El script deja al estudiante de demo con un plan de 6 días, una replanificación manual vieja y 3 actividades de los últimos días sin cumplir (210 de 480 minutos, el 44 %), de modo que el detector de desvío dispara **una sola vez**: la primera vez que se abre **Inicio** o **Plan** con esa cuenta, o cuando corre el chequeo programado de las hh:30 (lo que ocurra primero). Después ya no hay desvío que atender, y además el sistema no replanifica solo más de una vez por día. Por eso: **no ingresar con la cuenta de demo hasta el momento de mostrarlo**, y si hubo un ensayo o alguien abrió la app, **volver a correr el script justo antes** (cada ensayo la consume). Para una demo sin esta parte se puede apagar con `habilitada: false` en `application.yml` (sección `saap.replanificacion-automatica`) y reiniciar el backend.

### El asistente en la demo

El asistente de IA (Kimi) necesita una API key y conexión a internet. Hay dos opciones; elegir una **antes** y verificar el aviso que muestra la pantalla del Asistente:

- **Asistente simulado (recomendado mientras no haya key de Kimi).** En el `.env` de la raíz poner `SAAP_AGENTE_PROVEEDOR=simulado` y reiniciar el backend. El asistente entiende las mismas frases (armar el plan, «mañana no puedo», consultas, resumen) con reglas simples, sin IA ni internet. La pantalla lo dice: «Modo simulado». **Hay que decirlo con naturalidad** (ver el discurso del paso 6).
- **Kimi real.** Solo si ya se creó la cuenta y se probó con `docs/prompt-probar-kimi.md`. Ensayarlo el lunes con las mismas frases del guion.

Si el asistente está en `kimi` **sin** key (o Kimi falla en vivo), la app **no se rompe**: el chat informa el inconveniente y ofrece el planificador automático, las alertas salen con el texto de las reglas y el resumen muestra el dashboard. Eso también es parte del diseño (las excepciones E1 de CU-05 y CU-06 y E2 de CU-10) y se puede mostrar a propósito.

## 2. Guion paso a paso

Usuario de la demo: `estudiante.prueba@mail.com` / `Prueba2026!` (Estudiante de Prueba; 5 materias en curso y otras 5 del cuatrimestre anterior ya aprobadas, un plan vigente creado hace 6 días con una replanificación manual en su historial y actividades recientes sin cumplir, 30 sesiones de estudio en las últimas semanas, 2 alertas y 12 materiales).

| Min | CU | Qué hacer | Qué decir |
|---|---|---|---|
| 0:00 | — | Portada de SAAP en el navegador. En el panel de la pantalla de ingreso, la tercera frase dice ahora «Cronómetro y pomodoro para estudiar concentrado con el método pomodoro» (ya no menciona los tomates). | El problema: un estudiante universitario organiza solo su estudio entre varias materias, parciales y entregas. SAAP arma y adapta su plan automáticamente y lo acompaña con un agente de IA. Todo corre local. |
| 1:00 | **CU-01** | **Registrarme** con una cuenta nueva (nombre, correo y contraseña de 8 o más caracteres). Entra al inicio. Cerrar sesión (avatar → «Cerrar sesión»). En **Iniciar sesión**, poner una contraseña equivocada: aparece un mensaje genérico. Ingresar con la cuenta de demo. | La cuenta se crea con la contraseña protegida con BCrypt y se entra con un token. El error de ingreso no dice si falló el correo o la contraseña, para no revelar qué cuentas existen. |
| 2:30 | **CU-04 (automática)** | Al entrar a **Inicio** aparece el aviso **«Tu plan se replanificó automáticamente»**. Ir a **Plan** → **Ver progreso**: estado general («Atrasado», con su porcentaje), contadores por estado, progreso por materia, gráfico por semana, **actividad reciente** y el **historial de replanificaciones** con dos filas (la manual de hace 5 días y la automática de hoy, motivo «Desvío», con las cantidades agregadas y quitadas). Volver al calendario del Plan: las actividades nuevas tienen la marca **«Nueva»** (tocarla dice de qué replanificación nació). | El sistema revisa solo los últimos 3 días: acá no se cumplió el 44 % de lo planificado (210 de 480 minutos, más del umbral de 30 %), así que recalculó todo lo que falta y lo aplicó sin pedir confirmación, avisó y lo dejó registrado. Las reglas son fijas y no hay IA en la decisión: ventana de 3 días, umbral del 30 %, a lo sumo una vez por día y nunca sobre faltas ya atendidas. Si el nuevo plan no alcanzara (sobrecarga), no lo aplica: solo avisa. El historial y la marca «Nueva» hacen visible qué cambió y por qué. |
| 4:00 | **CU-02** | **Materias**: tarjetas con progreso y próxima evaluación. Abrir **Física I**: unidades con su avance, evaluaciones con cuenta regresiva. Ir a **Disponibilidad**: semana tipo y pestaña de excepciones puntuales. Mostrar que el interruptor del bloque cambia entre «Disponible para estudiar» y «No disponible para estudiar», y el de la excepción entre «Agrega tiempo» y «Bloquea tiempo». | La información base: materias con unidades y evaluaciones, y el tiempo libre real de la semana, con excepciones («este martes no puedo»). El sistema valida que los bloques no se superpongan. |
| 5:30 | **CU-03** | **Plan**: el calendario abre en la semana de hoy. Mostrar las cifras (objetivo diario y semanal). Armar un plan con el asistente de 4 pasos: «Por aprendizaje» → **Siguiente** → «Automático» → **Siguiente** → **Ver vista previa**: se ve el informe «¿Llegás a todo?», las metas semanales y un cronograma nuevo que todavía no es el plan (tocar «¿Por qué?» en una actividad para ver su motivo; los repasos se ven rayados). **Cambiar parámetros** vuelve atrás sin perder lo elegido. **Descartar propuesta**. | El plan lo calcula un motor propio, sin IA: prioriza por urgencia e importancia (fecha, peso, dificultad y avance de cada unidad) y usa solo los bloques libres. Mismos datos, mismo plan: es determinista y por eso se puede probar. Si la disponibilidad no alcanza, avisa antes de confirmar. |
| 7:00 | **CU-06** | La **campana** marca **2 sin leer** (la de la replanificación automática que ya se vio y un parcial cercano con poco avance). Abrirla (**Alertas**): la lista tiene **3**; la tercera, «sesiones del plan vencidas sin marcar», ya figura leída porque la replanificación automática reorganizó esas sesiones. | Un proceso programado revisa el plan cada hora con reglas (sesiones vencidas, bajo cumplimiento, evaluación cercana con poco avance). La IA solo redacta el mensaje; si no puede, la alerta sale igual con el texto de la regla. No repite la misma alerta. |
| 8:30 | **CU-04** | En la alerta de sesiones vencidas, **Replanificar**: como el sistema ya replanificó solo, la propuesta dice que no hay cambios (todo «sin cambios»: el plan ya está al día). Después, en el calendario, **No la cumplí** en una sesión → ver la propuesta («Cambios propuestos»: qué se quita, qué se agrega, qué no cambia) → **Rechazar**. | La replanificación manual es la misma que la automática, pero acá el estudiante ve la comparación y decide. Al confirmar, lo vencido queda registrado como no cumplido. Si rechaza, el plan se mantiene y el desvío queda en las métricas. |
| 10:30 | **CU-07** | **Estudio**: elegir **Pomodoro** y una materia, **Iniciar sesión**: se ven los 4 tomates y la cuenta regresiva de 25 minutos (explicar que cada bloque completo suma un tomate, con descansos de 5 minutos). **Interrumpir** → **Omitir**. Después modo **Estudio**, con objetivo, **Iniciar**, esperar unos segundos, **Finalizar sesión**, valorar con estrellas, marcar «Cumplí el objetivo», **Guardar valoración**. Mostrar el historial. | Dos formas de concentrarse. Se registra el tiempo real y el estudiante valora su productividad. Si se interrumpe, se guarda el tiempo parcial. Si la sesión viene de una actividad del plan, finalizarla la marca como cumplida. |
| 13:30 | **CU-05** | **Asistente**: mostrar el aviso del modo. Tocar «Armame un plan de estudio» (una de las sugerencias rápidas, que son: «Armame un plan de estudio», «¿Cuándo es mi próximo parcial?» y «¿Cómo vengo con el estudio?»): propone el plan y ofrece **Confirmar plan** (confirmarlo). Escribir a mano (no hay botón para esto) «**mañana no puedo estudiar**»: guarda el bloqueo, propone cómo queda el plan y ofrece **Confirmar cambios** y **Deshacer**. Escribir «**haceme el TP de programación**»: lo rechaza amablemente. Escribir «**explicame cómo funciona la integración por partes**» (RAG): responde solo con el material que cargó la estudiante y muestra debajo de qué material salió (la etiqueta azul con la fuente); preguntar por algo que no está en el material («explicame la fotosíntesis») responde «No encuentro eso en tu material». También sirve preguntar un ejercicio puntual cuyo método está en el apunte («un resorte de 200 N/m se comprime 10 cm, ¿cuánta energía almacena?»): lo resuelve con la fórmula del apunte de Física y cita la fuente. | La IA interpreta lo que se pide en lenguaje natural y el sistema ejecuta: el plan lo sigue calculando el motor, así que es siempre coherente. El agente nunca cambia un plan por su cuenta: propone y la persona confirma. Su alcance es planificar y hacer seguimiento: no hace tareas completas ni responde temas ajenos. **RAG (pedido del tutor el 07/11):** sí puede explicar un tema, pero solo con el material que subió la estudiante, citando la fuente; si no está en el material, no inventa. Cómo funciona: `docs/12-plan-rag.md`, sección 7. **Antes de la demo** hay que tener un material de texto indexado en el usuario de demo (ver T6 en `docs/12`). |
| 16:30 | **CU-09 y CU-10** | **Dashboard**: horas estudiadas, valoración, cumplimiento, notas; filtros de 7, 30 y 90 días y por materia; mostrar un gráfico y la vista de tabla. Tocar **Generar resumen** en «Resumen del asistente». | Las métricas se calculan al consultarlas, sin guardarlas. El resumen en lenguaje natural usa solo esas cifras; si la IA falla, se ofrecen las métricas, y si no hay datos suficientes, lo avisa en vez de inventar. |
| 18:30 | **CU-08** | **Material**: 12 materiales de las 5 materias (arriba dice «Tu biblioteca del asistente: 3 materiales»: 3 de los 4 apuntes de texto están en la biblioteca, que es lo que usa el asistente para explicar temas; el de «complejidad de algoritmos» queda afuera a propósito: mostrar el botón **Agregar a la biblioteca**, que muestra un indicador de carga, y el filtro «Solo en la biblioteca». Videos y enlaces tienen el botón deshabilitado con su explicación). Buscar «integrales» (encuentra 2; la búsqueda ignora tildes y mayúsculas). **Ver** el PDF de integrales y la imagen del diagrama. Agregar un enlace nuevo con **Agregar material**. | Archivos (PDF, Word, PowerPoint, Excel, imágenes), videos y enlaces, asociados a materia y unidad. Los archivos van a una carpeta local y la metadata a MongoDB; límite de tamaño configurable (25 MB). Los PDF y las imágenes se abren en la app. |
| 20:00 | — | Cerrar sesión. Volver a la portada. | **Cierre:** 10 casos de uso cubiertos de punta a punta. Calidad: 487 tests automáticos del backend, 111 casos de prueba ejecutados contra la API real (`docs/08-planilla-de-casos-de-prueba.md`) y pruebas de interfaz con navegador. Pendiente a futuro: probar el asistente con la API real de Kimi. |

Tiempos medidos del ensayo automático (sin hablar): menos de 20 segundos para todo el recorrido; la demo en vivo lleva los ~20 minutos por la explicación. Si el tiempo apremia, **recortar** en este orden: CU-02 (se muestra solo Materias), la parte de Pomodoro de CU-07 y las vistas de gráficos del Dashboard.

## 3. Plan B: qué hacer si algo falla

La app no depende de internet salvo el asistente de IA, así que un corte de internet solo afecta a Kimi.

| Falla | Qué hacer |
|---|---|
| **No hay internet** | No cambia nada: SAAP corre local. Si el asistente es Kimi, usar el simulado (`SAAP_AGENTE_PROVEEDOR=simulado` en `.env` y reiniciar el backend) o mostrar el fallback, que es parte del diseño. |
| **Kimi lento o caído en plena demo** | No hace falta cortar la demo: el chat avisa «el asistente no está disponible» y ofrece **Usar el planificador automático**; hacerlo y decir que es el comportamiento previsto (CU-05 E1). Lo mismo con el resumen (muestra el dashboard) y las alertas (texto de las reglas). |
| **El asistente responde algo raro** | Es el asistente simulado o la IA: tocar «Nueva conversación» y repetir la frase exacta del guion. |
| **La replanificación automática ya se consumió** (se abrió Inicio antes, hubo un ensayo o pasó la hora y media) o dice «sobrecarga» y no aplica | Volver a correr `python scripts/datos_de_prueba.py` justo antes y no ingresar hasta el momento. Si igual no aparece, mostrar el historial de **Ver progreso** y explicar la regla; las capturas de `docs/demo/capturas/` (todavía no incluyen este paso). |
| **Los datos quedaron desordenados** | `python scripts/datos_de_prueba.py` (30 segundos): borra y recrea al estudiante de demo con todos sus datos. |
| **No levanta el backend** | Revisar `docker ps` (si las bases no están, `docker compose up -d`; si Qdrant no está, el backend arranca igual pero el corpus responde «no disponible» y el chat usa sus respaldos); puerto 8080 ocupado (cerrar el proceso anterior); `JAVA_HOME` en Java 21. |
| **No levanta el frontend o el navegador falla** | Probar `npm run dev` de nuevo; si el puerto 5173 está ocupado, cerrar el otro Vite. Usar Chrome. |
| **Nada funciona** | Mostrar las **capturas** de `docs/demo/capturas/` en orden (están numeradas, una por paso del guion) y contar el recorrido con ellas; mostrar también `docs/08-planilla-de-casos-de-prueba.md` como evidencia de que todo se ejecutó. |

## 4. Preguntas que puede hacer el director (y qué responder)

- **¿Por qué el plan no lo calcula la IA?** Una IA puede «alucinar» (poner sesiones fuera del tiempo libre o después del examen), no da el mismo resultado dos veces y cuesta tiempo y dinero. El motor es determinista y se prueba con tests. La IA hace lo que hace bien: entender lenguaje natural y explicar. Hay código escrito (comentado) para la alternativa, con la validación que haría falta (`PlanificacionConKimi.java`).
- **¿Qué pasa si Kimi falla?** Cada caso de uso degrada como pide `02-casos-de-uso.md` (E1 de CU-05 y CU-06, E2 de CU-10), y está probado en los tres modos.
- **¿Probaron Kimi de verdad?** Honestamente: la integración está construida según la documentación oficial y probada contra un servidor local que imita su formato, pero **todavía no con una API key real** (la autora la deja para después). La demo usa el asistente simulado, que tiene las mismas funciones sin IA.
- **¿Por qué dos bases de datos?** PostgreSQL para lo relacional (usuarios, materias, planes, sesiones, alertas) y MongoDB para lo de forma variable (material con distintos atributos e historial de conversaciones), como se aprobó.
- **¿Qué datos salen hacia Kimi?** Un resumen compacto del contexto académico (materias, fechas, avance, horas y el nombre de la persona); nunca el correo ni la contraseña. Con el asistente simulado no sale nada de la computadora.
- **¿El agente consulta el material cargado (RAG)?** Sí, desde el 07/11/2026 (lo pidió el tutor). La estudiante arma su **corpus de conocimiento** (en la interfaz se llama **«biblioteca del asistente»**): con «Agregar a la biblioteca» un archivo con texto se parte en fragmentos y se guarda un embedding de cada uno en una base vectorial (**Qdrant**, local en Docker; lo pidió el tutor); subir un archivo solo lo guarda. Al preguntar por un tema se buscan en Qdrant los fragmentos más parecidos **del corpus de esa estudiante** y Kimi responde solo con ellos, citando la fuente. Si el corpus está vacío, el asistente explica cómo agregar material; si no hay nada parecido, responde que no lo encuentra en su material. Todo lo ajeno a la planificación y al estudio (recetas, código, consejos médicos, resolver tareas) se rechaza con un texto fijo. Detalle y preguntas probables: `docs/12-plan-rag.md`, secciones 7 y 9. **Plan B con el asistente simulado:** `datos_de_prueba.py` ya deja 3 apuntes en el corpus llamando a la API, así que el simulado también explica temas con fuente (hace falta Qdrant levantado, o el backend con `SAAP_VECTORES=memoria` y cargar los datos de prueba después de arrancarlo, porque ese corpus no persiste).
- **¿Está pensado para varios usuarios?** Sí: cada consulta se filtra por el usuario autenticado y hay pruebas de aislamiento en todos los módulos. No hay perfil docente ni administración (fuera de alcance).
- **¿Y si se escala?** Está pensado para uso local; para más usuarios habría que pasar el scheduler y el almacenamiento de archivos a algo compartido (por ejemplo, un almacenamiento de objetos) y paginar algunas consultas.

## 5. Limitaciones que conviene conocer (decirlas antes de que las pregunten)

- La integración real con Kimi sigue sin probarse con una API key (en pausa por decisión de la autora).
- El tipo de un archivo subido se controla por su extensión, no por su contenido.
- No hay visor integrado para Word, PowerPoint ni Excel (se descargan); es la «versión mínima para la demo» de CU-08.
- No hay aplicación móvil nativa, pero la interfaz se adapta al celular (se puede mostrar achicando la ventana).
- El material no se respalda: vive en la carpeta `uploads/` de esta computadora.

## 6. Cómo se hizo el ensayo

```
python scripts/datos_de_prueba.py
cd pruebas/navegador
npm install                 (la primera vez)
node ensayo_demo.mjs        (con --ver se ve el navegador)
```

Recorre los pasos de la tabla (incluida la replanificación automática y el progreso del plan) con el usuario de demo, verifica cada resultado y guarda las capturas en `docs/demo/capturas/` (si el backend corre con el asistente simulado, también la del chat con sus respuestas). **Cambia los datos de la demo**: volver a correr `python scripts/datos_de_prueba.py` después. Resultado del ensayo del 21/10/2026: **sin errores**, sin errores de consola del navegador.

# Escenarios probados del motor de planificación

Entregable de la tesis: qué situaciones se probaron del motor de planificación (CU-03 y CU-04, «Planificador v2»), qué regla verifica cada una y dónde está la prueba. El diseño del algoritmo está en `06-plan-de-etapas.md`; las decisiones, en `07-decisiones-y-pendientes.md`.

Las pruebas están en tres niveles:

- **JUnit del motor** (`backend/src/test/java/com/saap/planificacion/motor/MotorPlanificacionTest.java`, 40 tests, y `ProyectorYComparadorTest`, 5 tests). El motor es una clase sin Spring ni base de datos, con la fecha «de hoy» como dato de entrada, así que cada escenario es exacto y repetible.
- **JUnit del servicio** (`PlanServiceTest`, 42 tests): validaciones del pedido, evaluación objetivo, topes, informe en horas, replanificación con lo guardado.
- **Casos de aceptación contra la API real** (`pruebas/api/casos/`, planilla en `08-planilla-de-casos-de-prueba.md`; los del motor están en `cu03_motor.py` y los generales de CU-03 y CU-04 en `cu03_cu04.py`) y **suites de navegador** (`pruebas/navegador/plan.mjs` y `plan_personalizado.mjs`).

## Plan por examen

| # | Escenario | Qué se verifica | Prueba |
|---|---|---|---|
| 1 | Sin materias | El plan sale vacío, sin error | `sinMateriasElPlanEstaVacio` |
| 2 | Una unidad antes de una evaluación | Las sesiones caen en bloques libres y antes de la fecha | `unaUnidadSeUbicaEnLosBloquesAntesDeLaEvaluacion` |
| 3 | Límites de duración | Toda sesión dura entre 30 y 120 minutos y no hay solapamientos | `lasSesionesRespetanLosLimitesDeDuracionYNoSeSolapan` |
| 4 | Excepción que bloquea o agrega tiempo | Un día bloqueado queda sin sesiones; el tiempo extra se usa | `unaExcepcionQueBloqueaUnDiaLoQuitaDelPlan`, `unaExcepcionQueAgregaTiempoSeUsa` |
| 5 | Tres exámenes en fechas distintas | Ninguna materia se estudia entera antes que las otras: el estudio se reparte por ritmo | `conTresExamenesNingunaMateriaSeAsignaEnteraAntesQueLaSiguiente`, caso API CU03-N9 |
| 6 | Más de tres materias activas | Nunca hay más de 3 materias el mismo día | `nuncaSeEstudianMasDeTresMateriasElMismoDia`, CU03-N9 |
| 7 | Repaso final | El repaso solo ocurre en los 2 últimos días antes del examen | `losDosUltimosDiasAntesDelExamenSonSoloDeRepasoDeEsaMateria`, CU03-N9 |
| 8 | Proporción de repaso | El repaso es cerca del 20 % del trabajo (dentro de las horas pendientes, no se suma) | `elRepasoEsAproximadamenteElVeintePorCientoDelTrabajo`, CU03-N10 |
| 9 | Horas por progreso, dificultad y estimación | Menos progreso → más horas; más dificultad → más horas; las horas estimadas de la unidad reemplazan a las horas base | `elProgresoReduceLasHorasNecesarias`, `laDificultadAumentaLasHorasNecesarias`, `lasHorasEstimadasDeLaUnidadReemplazanALasHorasBase` |
| 10 | Orden de las unidades | Se estudian en orden y las completas (100 %) se ignoran | `lasUnidadesSeEstudianEnOrdenYLasCompletasSeIgnoran` |
| 11 | Motivo de cada actividad | Toda sesión trae su evaluación objetivo y un motivo legible | `cadaSesionTraeElMotivoYLaEvaluacionObjetivo`, CU03-N9 |
| 12 | Topes de horas | Ningún día supera el tope diario ni ninguna semana el semanal | `elTopeDiarioYElSemanalLimitanElEstudio`, CU03-N12 |
| 13 | Evaluación objetivo elegida | La materia se prepara para la evaluación elegida y no para la próxima | `sePuedeElegirOtraEvaluacionComoObjetivoDeLaMateria`, CU03-N11, `plan_personalizado.mjs` |
| 14 | Mismos datos, mismo plan | El motor es determinista | `elPlanEsDeterminista`, CU03-N5 |
| 15 | Materia sin evaluación futura o sin unidades | Queda afuera del plan por examen y se informa en `avisos` | `unaMateriaSinEvaluacionFuturaQuedaAfueraYSeAvisa`, `unaMateriaSinUnidadesQuedaAfueraYSeAvisa`, CU03-N16 |
| 16 | Inicio del plan | Sin fecha de inicio arranca ahora (redondeado a 15 min); con fecha de inicio posterior, arranca después | `sinHoraDeInicioMasTardeElPlanArrancaAhoraYConFechaDeInicioArrancaDespues` |
| 17 | Replanificar | Se descuenta lo cumplido y no se planifica el pasado | `alReplanificarSeDescuentaLoCumplidoYNoSePlanificaElPasado` |

## Informe de viabilidad

| # | Escenario | Qué se verifica | Prueba |
|---|---|---|---|
| 18 | Tiempo de sobra | Estado OK, sin faltante | `conTiempoDeSobraElInformeDiceOk`, CU03-N15 |
| 19 | Se usa casi todo el tiempo (más del 85 %) | Estado AJUSTADO | `siSeUsaCasiTodoElTiempoDisponibleElInformeDiceAjustado` |
| 20 | No alcanza | Estado SOBRECARGA con el faltante correcto en horas | `siNoAlcanzaElTiempoElInformeDiceSobrecargaConElFaltanteCorrecto`, CU03-N15, CU03-E1 |
| 21 | Varias evaluaciones | Se prioriza la más cercana y de mayor peso | `conSobrecargaSePriorizaLaEvaluacionMasCercanaYDeMayorPeso` |
| 22 | Evaluaciones anteriores | El informe descuenta lo que necesitan las evaluaciones que vencen antes | `elInformeDescuentaLoQueNecesitanLasEvaluacionesAnteriores` |

## Plan por aprendizaje

| # | Escenario | Qué se verifica | Prueba |
|---|---|---|---|
| 23 | Frecuencia | Cada materia se estudia 2 o 3 veces por semana, siempre en días distintos | `porAprendizajeCadaMateriaSeEstudiaDosOTresVecesPorSemanaEnDiasDistintos`, CU03-N13 |
| 24 | Límites por día | Nunca más de 3 materias por día ni sesiones fuera de 30 a 120 minutos | `porAprendizajeNuncaHayMasDeTresMateriasPorDiaNiSesionesFueraDeLimite`, CU03-N13 |
| 25 | Orden y fecha de fin | Las unidades en orden y nada pasa de la fecha de fin | `porAprendizajeLasUnidadesSeEstudianEnOrdenYNadaPasaDeLaFechaDeFin`, CU03-N14 |
| 26 | Repasos espaciados | Repaso corto a ~3 y a ~10 días de estudiar la unidad; nunca antes de estudiarla | `porAprendizajeLosRepasosCortosCaenALos3YLos10DiasDeEstudiarLaUnidad`, CU03-N14 |
| 27 | Repasos fuera del período | Si el repaso cae después del período, se descarta | `porAprendizajeNoSeAgendanRepasosQueCaenDespuesDelPeriodo` |
| 28 | Metas semanales | Cada semana trae horas y temas por materia | `porAprendizajeDevuelveLasMetasSemanalesDeCadaMateria`, CU03-N14 |
| 29 | Evaluación dentro del período | Solo genera un aviso: el plan por aprendizaje no se arma para ese examen | `porAprendizajeUnaEvaluacionDentroDelPeriodoSoloGeneraUnAviso` |
| 30 | Sin fecha de fin | Se planifica el período por defecto (4 semanas) | `porAprendizajeSinFechaDeFinPlanificaElPeriodoPorDefecto` |
| 31 | Informe por materia | OK con holgura; SOBRECARGA con el faltante correcto si hay poco tiempo | `porAprendizajeConPocoTiempo…`, `porAprendizajeConHolguraElInformeDiceOk` |
| 31b | Sobra tiempo libre pero el ritmo semanal no alcanza | La fecha de fin no alcanza con el tope de 3 sesiones de 2 h por semana y materia: el informe da SOBRECARGA con faltante aunque las horas disponibles superan a las necesarias, y un aviso explica que el límite es el ritmo (hallado por `CU03-N14`) | `porAprendizajeSiSobraTiempoPeroElRitmoSemanalNoAlcanzaElPlanAvisaElMotivo`, caso de API `CU03-N17` |
| 31c | Falta tiempo libre de verdad | Si el tiempo libre no alcanza, el plan no culpa al ritmo semanal (sin ese aviso) | `porAprendizajeSiFaltaTiempoLibreElPlanNoCulpaAlRitmoSemanal` |
| 32 | Replanificar, topes y determinismo | Se descuenta lo cumplido, se respetan los topes y el resultado es repetible | `porAprendizajeAlReplanificarSeDescuentaLoCumplido`, `porAprendizajeRespetaLosTopesDiarioYSemanal`, `porAprendizajeEsDeterminista` |
| 33 | Comparación entre tipos | Con el examen lejos, por examen estudia un poco todos los días y por aprendizaje solo 2 o 3 veces por semana: usa menos días | `porAprendizajeEstudiaEnMenosDiasQuePorExamenCuandoElExamenEstaLejos` |

## Servicio, API e interfaz

| # | Escenario | Qué se verifica | Prueba |
|---|---|---|---|
| 34 | Evaluación objetivo inválida | Se rechaza una evaluación de otra materia, ya rendida o vencida | `PlanServiceTest`, CU03-E4 |
| 35 | Fechas y topes inválidos | Inicio en el pasado, fin anterior al inicio y topes fuera de rango dan 400 | `PlanServiceTest`, CU03-E4 |
| 36 | Materia sin unidades en un plan personalizado | Se rechaza con un mensaje claro | `PlanServiceTest`, CU03-E4, `plan_personalizado.mjs` |
| 37 | Nada para planificar | El error enumera los avisos de lo que quedó afuera | `PlanServiceTest` |
| 38 | Replanificación con lo guardado | Mantiene tipo, alcance, evaluación objetivo, período y topes | `PlanServiceTest`, CU03-N8, CU04-N4 |
| 39 | Asistente de 4 pasos | Tipo → alcance → parámetros → vista previa con informe, calendario y confirmación | `plan.mjs`, `plan_personalizado.mjs` |
| 40 | Repaso y motivo en el calendario | El repaso se distingue del estudio y «¿Por qué?» muestra el motivo | `plan_personalizado.mjs` |
| 41 | Todo en celular | La lista de materias y el asistente no se salen de la pantalla (400 a 1920 px) | `plan_personalizado.mjs` |

## Correcciones de la Fase A (noviembre de 2026)

| # | Escenario | Qué se verifica | Prueba |
|---|---|---|---|
| 42 | Sesión manual con unidad | Los minutos de la sesión se descuentan de lo pendiente de esa unidad | `PlanServiceTest` |
| 43 | Sesión sin unidad | No descuenta nada (la pantalla avisa «Si no elegís unidad, esta sesión no ajusta tu plan») | `PlanServiceTest` |
| 44 | Progreso y sesiones | Se toma el mayor de los dos (en ambos sentidos), no la suma | `MotorPlanificacionTest`, `PlanServiceTest` |
| 45 | Sesión de una actividad REPASO | No cuenta como estudio de la unidad | `PlanServiceTest` |
| 46 | Después de confirmar un plan nuevo | Lo cumplido sigue descontado (ya no depende de las actividades del plan anterior) | `PlanServiceTest` |
| 47 | Sesión INTERRUMPIDA | Con duración cuenta (tope de 240 min por sesión, solo para el plan); sin duración no | `PlanServiceTest` |
| 48 | Determinismo con minutos reales | Mismas entradas, mismo plan | `MotorPlanificacionTest` |
| 49 | Congelamiento | La sesión en curso y la que empieza en las próximas 2 h no se mueven, no se superponen y sus minutos se descuentan | `CongelamientoMotorTest`, `PlanServiceTest` |
| 50 | Congelamiento y `generar` | Generar un plan nuevo no congela nada | `PlanServiceTest` |
| 51 | Unidad estudiada hace 5 días | Conserva su segundo repaso (+10) y agenda pronto el atrasado; nunca queda en 0 | `RepasosEstudiadasMotorTest`, `PlanServiceTest` |
| 52 | Repaso ya cumplido / fuera del período | No se repite el cumplido (en cualquier plan); el que cae después del fin se descarta | `RepasosEstudiadasMotorTest`, `PlanServiceTest` |
| 53 | Progreso 100 sin estudio real | No genera repasos | `RepasosEstudiadasMotorTest`, `PlanServiceTest` |
| 54 | Replanificar dos veces sin cambios | Todo `sinCambios`; no se crea ni reprograma nada | `PlanServiceTest` |
| 55 | `SESION_NO_CUMPLIDA` y recálculo que falla | La marca queda guardada (transacción propia, confirmada antes del recálculo) | `PlanServiceTest` |
| 56 | Evaluación objetivo con nota o vencida | Plan personalizado pasa a la siguiente evaluación con aviso; `actualizar` guarda el cambio y `proponer` solo avisa | `PlanServiceTest` |
| 57 | Medianoche con el examen de mañana | El inicio del recálculo no pasa del último día de estudio (plan por examen y por aprendizaje) | `CongelamientoMotorTest` |
| 58 | Detector: pocos datos | Una sola actividad de menos de 60 min no dispara; una sola de 60 min o más sí (regla «2 actividades o 60 minutos») | `DetectorDesvioTest` |
| 59 | Detector: umbral | 2 incumplidas de 3 disparan; 25 % no; justo 30 % sí | `DetectorDesvioTest` |
| 60 | Detector: el bucle | Después de replanificar, las faltas anteriores a la referencia no vuelven a disparar; las REPROGRAMADA no cuentan; solo se miran los días cerrados de la ventana | `DetectorDesvioTest` |
| 61 | Detector: una por día y determinismo | No dispara dos veces el mismo día; con todo cumplido no dispara; mismas entradas, misma decisión | `DetectorDesvioTest` |
| 62 | Barrido de vencidas | Marca NO_CUMPLIDA (con fecha de estado) lo de días cerrados y no toca las actividades de hoy | `BarridoServiceTest` |
| 63 | Finalización de planes | El plan con `fecha_fin` anterior a hoy pasa a FINALIZADO con `fecha_cierre`; el que termina hoy sigue activo | `BarridoServiceTest` |
| 64 | Replanificación automática con cambios | Se aplica sin confirmar, historial AUTOMATICA/DESVIO, actividades nuevas con `replanificacion_id`, reprogramadas con `fecha_estado`, y alerta REPLANIFICACION_AUTOMATICA | `PlanServiceTest`, `ReplanificacionAutomaticaServiceTest` |
| 65 | Replanificación automática con sobrecarga | No se aplica; alerta SOBRECARGA_PLAN con el faltante en horas y espera de 48 h | `PlanServiceTest`, `ReplanificacionAutomaticaServiceTest` |
| 66 | Replanificación automática sin cambios | No se guarda historial ni alerta | `PlanServiceTest`, `ReplanificacionAutomaticaServiceTest` |
| 67 | Dos ejecuciones seguidas | Replanifica una sola vez | `ReplanificacionAutomaticaServiceTest` |
| 68 | Plan no activo, interruptor apagado y conflicto de versión | DESCARTADO/FINALIZADO no se evalúa; con `habilitada=false` no se hace ni el barrido; un conflicto de versión se ignora y no rompe el ciclo | `ReplanificacionAutomaticaServiceTest` |
| 69 | Scheduler y verificar-desvio | Una falla con un usuario no frena a los demás; `verificar-desvio` solo actúa sobre el usuario autenticado | `ReplanificacionSchedulerTest`, `PlanControllerTest` |
| 70 | CU-06 y el barrido (la hora límite de las 00:00) | `SESIONES_VENCIDAS` cuenta las PENDIENTE vencidas y las NO_CUMPLIDA posteriores a la última replanificación; no se emite el día que ya avisó la automática; las NO_CUMPLIDA ya atendidas no avisan | `SeguimientoServiceTest` |
| 71 | Historial y eliminar plan | Se registra en `actualizar` y en el chat (origen ASISTENTE); el historial es solo del dueño; eliminar exige plan propio y activo y no borra nada | `PlanServiceTest`, `ManejadorGlobalExcepcionesTest` |
| 72 | La versión del plan sube y dos actualizaciones simultáneas no se pisan | `lock` de incremento forzado al aplicar cambios (también si solo cambian actividades); con dos `PUT actualizar` a la vez, uno da 200 y el otro 409 `PLAN_MODIFICADO` | `PlanServiceTest`, `BarridoServiceTest`; recorrido real documentado en `ESTADO.md` |
| 73 | Progreso: estado general | Al día desde 90 %, algo atrasado desde 70 %, atrasado debajo; con 0 minutos planificados: sin vencidas; el realizado de una actividad nunca pasa de lo planificado | `CalculadorProgresoTest` |
| 74 | Progreso: qué entra en la comparación | Entran las vencidas y las CUMPLIDA (aunque su horario sea futuro); no las REPROGRAMADA ni las PENDIENTE sin vencer; el estudio que no corresponde va a «fuera del plan» | `CalculadorProgresoTest` |
| 75 | Progreso: series y listas | Serie semanal con semanas vacías en cero; actividad reciente solo CUMPLIDA y NO_CUMPLIDA ordenada por fecha de estado; progreso por materia con próxima evaluación | `CalculadorProgresoTest` |
| 76 | Progreso del plan: acceso y estados | Solo el dueño (404 con mensaje propio); plan cerrado medido hasta su cierre; viabilidad solo con plan ACTIVO y sin efectos secundarios | `ProgresoServiceTest`, `PlanControllerTest`, `PlanServiceTest` |
| 76b | Progreso: explicación del estado | Texto fijo con el motivo y un consejo, por prioridad: sobrecarga (ampliar disponibilidad) > evaluación a 7 días o menos (priorizar esa materia, y si todavía llega) > tiempo justo > tiempo de sobra; nombra la materia que más falta y las sesiones sin cumplir (singular y plural); plan no vigente: sin consejo; determinístico | `ExplicadorProgresoTest`, `ProgresoServiceTest`, caso de API `CU04-N5`, `progreso.mjs` |
| 77 | Actividad nacida en una replanificación | La actividad nueva lleva el id de su replanificación (alimenta la marca «Nueva») | `PlanServiceTest` |

## Un detalle para la defensa

En el informe, «horas disponibles» es el tiempo libre del estudiante hasta la fecha de la evaluación, menos lo que ya necesitan las evaluaciones que vencen antes. No es tiempo exclusivo de esa materia: si varias evaluaciones compiten por los mismos días (y el motor no pone más de 3 materias por día), una materia puede quedar con un faltante pequeño aunque «disponibles» supere a «necesarias». El informe dice SOBRECARGA en ese caso a propósito: es la señal de que conviene ampliar la disponibilidad o ajustar el plan.

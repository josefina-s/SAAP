# Visión y alcance

## Problema

Los estudiantes universitarios organizan al mismo tiempo materias, parciales, finales, trabajos prácticos, entregas y sesiones de estudio, muchas veces junto con un trabajo u otras responsabilidades. Hoy lo resuelven a mano o con herramientas genéricas (calendarios, listas de tareas) que no consideran:

- la proximidad y el peso de cada evaluación,
- la dificultad de cada materia,
- el progreso ya alcanzado,
- la disponibilidad horaria real de cada semana.

Consecuencias: acumulación de actividades en períodos críticos, priorización intuitiva y, ante cualquier imprevisto, reorganización manual de todo el cronograma.

## Solución

SAAP centraliza la vida académica del estudiante y, sobre esa base, **genera automáticamente un plan de estudio personalizado** que se **adapta ante cambios** (sesión incumplida, fecha de examen movida, menos tiempo en una semana). Un **agente de IA** conversa con el estudiante para construir y ajustar el plan, hace seguimiento activo de su avance, envía alertas y le explica cómo viene evolucionando. Funciona como un asistente de planificación, no como una simple agenda.

## Los 7 módulos

1. **Autenticación y gestión de usuarios.** Registro e inicio de sesión.
2. **Gestión académica.** ABM de materias y unidades, evaluaciones y entregas, calendario académico, notas con promedios, historial de períodos anteriores y archivado de materias.
3. **Material de estudio.** Carga de archivos (PDF, Word, PPT, imágenes, Excel), videos y enlaces asociados a materia y unidad. Visualizador y búsqueda por materia y global.
4. **Planificación.** Disponibilidad horaria, planificador automático, edición manual, priorización, replanificación automática, objetivos diarios y semanales, tipos de planificación (por examen, por aprendizaje) y detección de sobrecarga.
5. **Agente de IA.** Agente planificador conversacional, agente de seguimiento con alertas, recomendaciones, replanificación asistida, resumen académico, chat contextual sobre los datos del estudiante y consulta del material cargado (RAG): el agente explica un tema solo si está en el material que el estudiante subió, citando de cuál salió; todo lo ajeno a la planificación y al estudio se rechaza.
6. **Estudio y concentración.** Modo estudio (cronómetro), modo pomodoro configurable, registro manual de estudio externo, valoración de la sesión, objetivo opcional y historial de sesiones.
7. **Seguimiento y métricas.** Dashboard, horas estudiadas por materia, progreso por materia, cumplimiento del plan, estadísticas de rendimiento y resumen semanal inteligente.

Para la demo del 17/11 se implementan los 10 casos de uso de `02-casos-de-uso.md` en su **versión mínima** (ver `06-plan-de-etapas.md`). Las funcionalidades que no tienen caso de uso (por ejemplo recomendación de horarios o resumen semanal automático) quedan para después de la demo.

## Recorrido típico del estudiante

1. Se registra o inicia sesión (Módulo 1).
2. Carga sus materias, unidades, evaluaciones y su disponibilidad horaria (Módulos 2 y 4).
3. Sube el material de estudio de cada materia (Módulo 3).
4. Pide el plan de estudio, directamente o conversando con el agente (Módulos 4 y 5).
5. Estudia siguiendo el plan con el cronómetro o el pomodoro y valora cada sesión (Módulo 6).
6. Ante un imprevisto, el plan se recalcula (Módulos 4 y 5).
7. El agente de seguimiento detecta desvíos y envía alertas (Módulo 5).
8. Consulta el dashboard o pide un resumen académico al agente (Módulos 5 y 7).
9. Al cerrar la materia registra la nota final y pasa al historial (Módulo 2).

## Glosario

| Término | Significado |
|---|---|
| Plan de estudio | Cronograma vigente del estudiante: un conjunto de actividades planificadas en bloques de tiempo concretos |
| Actividad planificada | Una tarea de estudio asignada a un intervalo de tiempo, asociada a una materia y opcionalmente a una unidad o evaluación |
| Bloque de disponibilidad | Intervalo en el que el estudiante puede estudiar. Es **recurrente** (se repite cada semana en un día fijo) o una **excepción puntual** con fecha específica |
| Replanificación | Recálculo de las actividades restantes del plan ante un cambio |
| Sobrecarga | Situación en la que las horas necesarias superan las horas disponibles hasta las fechas de evaluación |
| Agente de seguimiento | Proceso automático que evalúa el cumplimiento del plan y genera alertas |
| Motor de planificación | Componente interno del backend que calcula la distribución de actividades. No usa IA |

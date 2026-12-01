# Algoritmo de planificación de SAAP

Documento pensado para pegar en el documento de análisis y diseño de la tesis. Describe cómo genera y adapta el plan de estudio el motor de SAAP, tal como está implementado hoy (noviembre de 2026). Está escrito a partir del código: cada regla y cada valor de las tablas salen de las clases que se listan en la sección 14. Las tablas y listas son simples para que se puedan copiar a Word sin perder formato.

---

## 1. Objetivo y alcance

**Objetivo.** Dado lo que un estudiante cargó (materias, unidades, evaluaciones, su semana tipo de tiempo libre y lo que ya estudió), armar un cronograma de sesiones de estudio y repaso que lo prepare a tiempo, y volver a armarlo cuando la realidad cambia (no cumplió algo, cambió su disponibilidad, cambió una fecha).

**Qué es.** Un algoritmo de reglas, **determinista**: con los mismos datos devuelve siempre el mismo plan. No usa inteligencia artificial, ni azar, ni la base de datos: es una clase pura que recibe una entrada y devuelve un resultado. Esto permite probarlo con números exactos y explicar cada sesión.

**Qué incluye.**
- Dos tipos de plan: **por examen** (cada materia se prepara para una evaluación) y **por aprendizaje** (avance parejo durante un período, con repasos espaciados).
- El informe de viabilidad («¿llegás a todo?»).
- La replanificación: manual (la pide el estudiante o el asistente) y automática (el sistema la dispara cuando detecta un desvío).
- La medición del progreso del plan (estado «Al día / Algo atrasado / Atrasado»).

**Qué no hace.** No explica contenido de las materias, no resuelve tareas, no lee el material cargado y no entrena ningún modelo. El asistente de IA no arma el plan: solo lo consulta, lo explica y redacta avisos (con un texto de reglas de respaldo si la IA falla).

---

## 2. Entradas

Todas las horas son locales (Buenos Aires). El servicio de planes arma la entrada a partir de la base y se la entrega al motor.

| Entrada | Qué es |
|---|---|
| Ahora | Fecha y hora actuales. Entra como dato, así el resultado es repetible. |
| Tipo de plan | Por examen o por aprendizaje. |
| Período | Fecha de inicio (opcional) y de fin (solo en aprendizaje). |
| Topes del estudiante | Máximo de horas por día y por semana (opcionales). |
| Materias en curso | Solo materias cursando y no archivadas, con su dificultad (1 a 5). |
| Unidades | Por cada una: progreso cargado (0 a 100), horas estimadas (opcional), minutos realmente estudiados, fecha del último estudio y cantidad de repasos ya hechos. |
| Evaluaciones | Solo las que todavía no tienen nota: título, fecha y peso (0 a 10). En un plan por examen, la que eligió el estudiante o, si no eligió, la próxima. |
| Disponibilidad | Bloques recurrentes (semana tipo) y excepciones de una fecha, que pueden agregar o quitar tiempo. |
| Sesiones fijas y congelamiento | Solo al replanificar: las actividades que no se mueven (sección 7). |

**Información mínima.** Sin materias en curso o sin ningún bloque de disponibilidad no se puede planificar: el sistema pide completar esos datos.

**Disponibilidad proyectada.** Para cada día entre el inicio y el último día de estudio, el tiempo libre es: (bloques que agregan tiempo) menos (bloques que lo quitan). Los bloques recurrentes valen para todos los días de esa semana tipo y las excepciones solo para su fecha. Todo lo anterior a «ahora» se descarta.

---

## 3. Parámetros configurables

Están en `application.yml` (sección `saap.planificador`) y se pueden cambiar sin tocar el algoritmo.

| Parámetro | Valor por defecto | Para qué sirve |
|---|---|---|
| Horas base de una unidad | 6 h | Horas de una unidad de dificultad media sin avance, si el estudiante no cargó una estimación. |
| Factor de dificultad | 0,8 (dificultad 1) a 1,4 (dificultad 5) | Multiplica las horas; crece de forma lineal. Sin dato de dificultad: 1,0. |
| Días de repaso final | 2 | Plan por examen: últimos días con tiempo antes del examen que se dedican a repasar. |
| Proporción de repaso | 20 % | Plan por examen: parte del trabajo de cada unidad que es repaso. |
| Materias por día | 3 | Máximo de materias distintas en un mismo día. |
| Duración de una sesión | de 30 a 120 minutos | Límites del largo de cada sesión de estudio. |
| Umbral de «ajustado» | 85 % | Si lo necesario supera esta parte de lo disponible, el plan queda ajustado. |
| Sesiones por semana | de 2 a 3 | Plan por aprendizaje: veces por semana que se estudia cada materia. |
| Repasos cortos | a los 3 y a los 10 días | Plan por aprendizaje: cuándo se repasa una unidad ya estudiada. |
| Duración de los repasos cortos | 30 y 20 minutos | El primer repaso dura el máximo y el segundo el mínimo. |
| Período por defecto | 28 días | Plan por aprendizaje sin fecha de fin. |
| Horizonte máximo | 120 días | El plan nunca mira más lejos. |
| Congelamiento | 2 horas | Al replanificar, lo que empieza dentro de este plazo no se mueve. |
| Tope por sesión real | 240 minutos | Cuánto cuenta como máximo cada sesión real al medir lo ya estudiado. |

Parámetros de la replanificación automática (sección 9) y del estado del progreso:

| Parámetro | Valor por defecto |
|---|---|
| Ventana de días cerrados que se miran | 3 |
| Umbral de incumplimiento | 30 % de los minutos planificados |
| Mínimo de actividades o de minutos planificados | 2 actividades o 60 minutos |
| Replanificaciones automáticas por día | 1 |
| Hora en que corre el chequeo automático | a las hh:30 de cada hora |
| Estado «Al día» | desde 90 % de lo planificado |
| Estado «Algo atrasado» | desde 70 % y menos de 90 % |
| Estado «Atrasado» | menos de 70 % |

**Constantes fijas en el código** (no configurables): las sesiones empiezan en múltiplos de 15 minutos; el trabajo pendiente de una unidad se redondea a múltiplos de 30 minutos; el repaso del plan por examen también va en múltiplos de 30.

---

## 4. Cálculo del trabajo pendiente de una unidad

Es la base de los dos planes: cuántos minutos de estudio le faltan a cada unidad.

1. **Total de la unidad** = horas (las que estimó el estudiante o las 6 horas base) × 60 × factor de dificultad de la materia.
2. **Lo ya hecho** = el **mayor** entre dos números: el progreso que cargó el estudiante aplicado al total (total × progreso ÷ 100) y los minutos realmente estudiados. No se suman, porque el progreso cargado ya puede incluir esas sesiones.
3. **Pendiente** = (total − hecho), redondeado hacia arriba a múltiplos de 30 minutos; nunca menos de cero.

**Cómo se miden los minutos reales.** Salen de las sesiones de estudio terminadas o interrumpidas del estudiante (no de las actividades marcadas como cumplidas). Cada sesión cuenta como máximo 240 minutos, para que una sesión olvidada abierta no infle lo estudiado. La sesión se asigna a la unidad que indicó o, si no indicó, a la de su actividad. Una sesión de una actividad de repaso no cuenta como estudio y una sesión sin unidad no descuenta nada. Estos minutos valen aunque el estudiante cambie de plan.

**Ejemplo.** Unidad de una materia de dificultad 3 (factor 1,1) con 3 horas estimadas, sin avance: total = 3 × 60 × 1,1 = 198 minutos; pendiente = 210 minutos. Si el estudiante ya estudió 90 minutos reales de esa unidad: hecho = 90, pendiente = (198 − 90) = 108, redondeado a 120.

**Lo congelado.** Al replanificar, los minutos de las sesiones fijas de cada unidad (sección 7) también se descuentan del pendiente.

---

## 5. Algoritmo del plan por examen

Idea: no llenar los primeros días con una materia hasta terminarla, sino repartir el estudio **día por día** entre todas las materias con examen, según qué tan apurada está cada una. Se llama **ritmo** a los minutos pendientes de una materia divididos por los días con tiempo que le quedan.

**Pasos.**

1. **Un objetivo por materia.** Para cada materia se toma su evaluación objetivo. Queda afuera, con un aviso, la materia que no tiene unidades, no tiene una evaluación futura, tiene la evaluación a más de 120 días o no tiene nada pendiente. La evaluación tiene que ser posterior a hoy: hace falta al menos un día completo antes.
2. **Último día de estudio.** El día anterior a la última evaluación. Se calcula el tiempo libre de cada día hasta ahí y su **capacidad**: el menor entre el tiempo libre, el tope diario y lo que queda del tope semanal.
3. **Estudio y repaso.** Si hay más de 2 días con tiempo (al menos 30 minutos) antes del examen, el 20 % de cada unidad (redondeado a múltiplos de 30) es repaso y el resto es estudio. El repaso se hace solo en los 2 últimos días con tiempo. Si hay 2 días o menos, todo es estudio.
4. **Reparto de cada día.** Para cada día con capacidad de al menos 30 minutos:
   1. se toman las materias activas ese día (con trabajo pendiente y examen posterior);
   2. se ordenan de mayor a menor ritmo (a igual ritmo, primero el examen más cercano) y se eligen hasta 3;
   3. si la suma de los ritmos entra en la capacidad del día, cada materia recibe su ritmo; si no entra, la capacidad se reparte en proporción al ritmo multiplicado por el peso de la evaluación (así, cuando falta tiempo, se prioriza lo que más vale);
   4. cada asignación se redondea hacia arriba a 15 minutos, con un mínimo de 30 y un máximo de lo que le falta; si el redondeo se pasa de la capacidad, se le quita primero a la materia que menos pesa.
5. **Sesiones.** Los minutos de cada materia se parten en sesiones de 30 a 120 minutos dentro de los huecos libres, sin superponerse. Se estudian las unidades en orden y no queda un resto menor a 30 minutos (si quedaría, la sesión se acorta). El estudio va primero; el repaso recién desde el primero de los días de repaso.
6. **Motivo.** Cada sesión lleva una frase que explica por qué está ahí (por ejemplo, «Parcial 1 de Álgebra en 3 días, ritmo medio» o «Repaso final: quedan 2 días para…»).
7. **Informe de viabilidad y sobrecarga** (sección 8). Lo que no entró queda como faltante de cada evaluación.

**Qué evita este diseño.** Que una materia se estudie entera antes de empezar con otra (todas avanzan a la vez, más rápido la más apurada) y que se planifique estudio después del examen.

---

## 6. Algoritmo del plan por aprendizaje

Idea: avanzar de forma pareja durante un período (de la fecha de inicio a la de fin; 28 días si no se indica; nunca más de 120), sin atarse a un examen. Se arma **semana por semana** (de lunes a domingo; la primera y la última pueden ser parciales).

**Pasos para cada semana.**

1. **Repasos pendientes.** Se ubican los repasos que quedaron de semanas anteriores.
2. **Meta semanal de cada materia.** Es la parte de su trabajo pendiente que corresponde a los días de esa semana sobre los días que quedan del período, sin pasar de 3 sesiones de 120 minutos (360 minutos), redondeada a 15. Si la suma de las metas supera el tiempo disponible de la semana (tiempo libre y tope semanal), todas se achican en proporción y lo que falta se arrastra a la semana siguiente.
3. **Días de estudio.** Cada materia se estudia 1 vez si su meta es menor a una hora, y si no entre 2 y 3 veces (la cantidad necesaria para no pasar de 120 minutos por sesión). Los días se eligen entre los que tienen lugar y menos de 3 materias, empezando por los menos cargados, y separados entre sí (sin días pegados mientras haya alternativa).
4. **Sesiones.** En cada día elegido se colocan sesiones de 30 a 120 minutos en los huecos libres, con las unidades en orden.
5. **Repasos espaciados.** Cuando se termina de programar una unidad se agendan dos repasos cortos: uno de 30 minutos a los 3 días y otro de 20 minutos a los 10 días, solo si caen dentro del período. Cada repaso se ubica en su día o en uno cercano de la misma semana (probando 0, +1, −1, +2, −2 y +3 días) que tenga lugar y menos de 3 materias; si no encuentra, se descarta.
6. **Repasos de unidades ya estudiadas.** Una unidad que ya no tiene nada pendiente pero que el estudiante sí estudió tiene sus repasos contados desde su último estudio real: se saltean los que ya hizo, el que ya pasó sin hacerse se agenda cuanto antes (y si hay lugar en la semana siguiente, pasa a esa) y el que cae después del fin del período se descarta. Una unidad con progreso 100 cargado a mano y sin estudio real no genera repasos.
7. **Metas semanales.** Se devuelve, por semana y por materia, cuántas horas estudiar y qué unidades avanzar.
   **Limitación de diseño y su aviso.** Como la meta semanal de una materia no pasa de 3 sesiones de 120 minutos, una fecha de fin cercana puede no alcanzar para el trabajo pendiente aunque sobre tiempo libre (por ejemplo, 21 horas en 22 días: si la ventana tiene tres semanas completas más un día suelto, el máximo posible son 20 horas). El informe de viabilidad figura entonces en SOBRECARGA y el plan agrega un aviso que explica que el límite es el ritmo máximo del plan y no la disponibilidad, y sugiere una fecha de fin más lejana. El aviso aparece solo cuando las horas disponibles alcanzaban; si falta tiempo libre de verdad, no se culpa al ritmo.
8. **Evaluaciones dentro del período.** No cambian el plan: solo se avisa que existe el plan por examen para prepararlas.

---

## 7. Congelamiento

Al replanificar, no se puede mover lo que está a punto de pasar.

- **Qué se congela.** Toda actividad pendiente que ya empezó (y no terminó) o que empieza dentro de las próximas 2 horas. El motor la recibe como **sesión fija**: ocupa su hueco, sus minutos cuentan en los topes diario y semanal y se descuentan del trabajo pendiente de su unidad.
- **Desde cuándo se planifica lo demás.** Desde «ahora + 2 horas», redondeado hacia arriba a 15 minutos.
- **Caso borde.** El corrimiento no puede pasar del último día de estudio (el día anterior al examen más cercano o la fecha de fin del plan). Si «ahora + 2 horas» cae después, el plan arranca en «ahora» redondeado. Las sesiones congeladas siguen fijas, pero en ese caso puede aparecer una sesión nueva dentro de la ventana de congelamiento.
- **Al generar un plan nuevo** no hay congelamiento.

---

## 8. Informe de viabilidad

Responde «¿llego a todo?» para cada evaluación (plan por examen) o cada materia (plan por aprendizaje).

| Dato | Cómo se calcula |
|---|---|
| Horas necesarias | El trabajo pendiente que se debe ubicar. |
| Horas disponibles | La capacidad (tiempo libre limitado por los topes) de los días hasta su fecha, menos lo que necesitan las evaluaciones anteriores, que se preparan primero. |
| Faltante | Lo que no entró en el cronograma. |
| Estado | **Sobrecarga** si hay faltante o lo necesario supera lo disponible; **Ajustado** si lo necesario supera el 85 % de lo disponible; **Alcanza** en los demás casos. |

Si hay sobrecarga, el sistema lo avisa antes de confirmar el plan, y el estudiante decide: ampliar su disponibilidad, subir el máximo de horas, elegir menos materias o cambiar la evaluación objetivo.

El informe también se muestra para el **plan vigente** en la pantalla «Progreso del plan». Ahí se calcula en el momento con el mismo motor, sin guardar nada y sin efectos secundarios.

---

## 9. Replanificación manual y automática

Replanificar es volver a calcular **todo el futuro** con los datos actuales y compararlo con lo que estaba pendiente. No se «parchea» el plan.

### 9.1 Qué hace el sistema al replanificar (igual en ambos casos)

1. Recalcula desde «ahora + 2 horas» con la disponibilidad, las evaluaciones y el estudio real actuales, respetando lo congelado.
2. Compara el plan nuevo con lo pendiente. Dos sesiones son «la misma» si coinciden la tarea (materia, unidad, evaluación y tipo) y el horario; la prioridad no cuenta, porque cambia sola con el tiempo. El resultado son las actividades **agregadas**, las **quitadas** y las que quedan **sin cambios**.
3. Al aplicar: lo pendiente que ya pasó queda *no cumplida* (nada vencido queda pendiente); las actividades futuras que ya no están pasan a *reprogramada* (no se borran: queda el registro); las nuevas se agregan como *pendiente* y llevan el número de la replanificación en que nacieron.
4. Si cambió algo, se guarda una fila en el **historial de replanificaciones**: fecha, origen (manual, asistente o automática), motivo (desvío, sesión no cumplida, cambio de disponibilidad, cambio de evaluación o pedido del estudiante), cantidades agregadas, quitadas y sin cambios, y si hubo sobrecarga. Si el plan queda igual, no se guarda nada.
5. **Concurrencia.** El plan tiene un número de versión que sube en cada modificación. Si dos pedidos intentan modificarlo a la vez, el segundo recibe un conflicto con un mensaje claro en lugar de duplicar actividades.

### 9.2 Replanificación manual

La pide el estudiante («Recalcular plan», marcar una sesión como no cumplida) o la acepta desde el asistente (origen «asistente»). Primero se muestra una **propuesta** (qué se agrega, qué se quita, si hay sobrecarga) y recién al confirmar se aplica. Lo que se aplica se recalcula en el servidor en ese momento, así que puede diferir levemente de lo que el estudiante vio (limitación conocida, sección 13).

### 9.3 Replanificación automática

Se dispara sola cuando el plan se desvía. La decisión es de reglas (el asistente de IA solo redacta el aviso).

**Barrido de vencidas.** Un «día cerrado» es un día completo anterior a hoy. El barrido marca *no cumplida* toda actividad pendiente cuyo horario terminó antes del inicio de hoy, y pasa a *finalizado* el plan cuya fecha de fin ya pasó. Las actividades de **hoy** no se tocan hasta mañana: el estudiante todavía puede iniciarlas o cargar una sesión manual.

**Detector de desvío.** Mira los últimos 3 días cerrados, pero solo las actividades posteriores a la **referencia**: la última replanificación o, si no hubo ninguna, la creación del plan. Las actividades reprogramadas no cuentan (ya se movieron). Dispara si:
- hay al menos 2 actividades o 60 minutos planificados en esa ventana, **y**
- los minutos incumplidos (no cumplidas y pendientes vencidas) son el 30 % o más de los planificados, **y**
- todavía no hubo una replanificación automática hoy.

**Qué pasa cuando dispara.**
- Se recalcula. Si la propuesta tiene **sobrecarga**, no se aplica: solo se avisa con una alerta (a lo sumo una cada 48 horas) que cuenta cuánto falta y sugiere ampliar la disponibilidad o cambiar la evaluación objetivo.
- Si no cambia nada, no se guarda nada.
- Si hay cambios, se aplican **sin pedir confirmación**, se registran en el historial (origen automática, motivo desvío) y el estudiante recibe una alerta que explica qué pasó y por qué.

**Cuándo corre.** Un proceso programado cada hora, a las hh:30 (después del seguimiento de las hh:00), y también cuando el estudiante abre Inicio o Plan. Hay un interruptor general: apagado, no se ejecuta nada de lo anterior (ni el barrido).

**Reglas contra los bucles.**
1. La referencia es la última replanificación: las faltas que ya se atendieron no vuelven a disparar nada.
2. Máximo una replanificación automática por día.
3. Las reprogramadas no cuentan como incumplidas.
4. Con sobrecarga no se aplica nada.
5. Los procesos por usuario son independientes: una falla con un estudiante no frena a los demás.

---

## 10. Pseudocódigo

### 10.1 Plan por examen

```
ENTRADA: ahora, materias (con unidades y evaluaciones), disponibilidad, topes, sesiones fijas
inicio ← ahora (o ahora + congelamiento al replanificar), redondeado a 15 min

objetivos ← lista vacía
PARA CADA materia:
    SI no tiene unidades, o no tiene evaluación futura, o está a más de 120 días: avisar y saltear
    pozos ← unidades con minutosPendientes(unidad) > 0     // sección 4
    SI pozos está vacío: avisar y saltear
    agregar objetivo(materia, evaluación, pozos)
ordenar objetivos por fecha de evaluación

ultimoDia ← (fecha de la última evaluación) − 1 día
libres ← huecos libres por día entre inicio y ultimoDia (disponibilidad − sesiones fijas)
capacidad[día] ← mínimo(libre del día, tope diario, resto del tope semanal)

PARA CADA objetivo:
    diasConTiempo ← días antes de su examen con capacidad ≥ 30
    SI cantidad(diasConTiempo) > 2:
        repaso ← 20 % de cada unidad (múltiplos de 30); estudio ← el resto
        inicioRepaso ← el penúltimo día con tiempo
    SI NO: todo es estudio

PARA CADA día desde inicio hasta ultimoDia:
    cupo ← mínimo(libre del día, tope diario, resto del tope semanal)
    SI cupo < 30: pasar al día siguiente
    activos ← objetivos con trabajo disponible hoy y examen posterior
    ordenar activos por ritmo descendente, luego por fecha de examen
    elegidos ← los primeros 3
    SI suma de ritmos ≤ cupo: cada uno recibe su ritmo
    SI NO: cada uno recibe cupo × (ritmo × peso) / suma de (ritmo × peso)
    redondear cada asignación hacia arriba a 15, mínimo 30, máximo lo que le falta
    MIENTRAS el total supere el cupo: quitar 15 min al de menor (ritmo × peso)
    PARA CADA elegido:
        MIENTRAS le queden minutos ≥ 30 por colocar:
            pozo ← primer pozo de estudio (o de repaso, si ya es época de repaso)
            largo ← sesión de 30 a 120 min que entre en un hueco, sin dejar resto < 30
            colocar la sesión con su motivo; descontar del pozo y del hueco

agregar las sesiones fijas; ordenar por inicio
DEVOLVER sesiones, sobrecargas (lo que no entró), informe de viabilidad, avisos
```

### 10.2 Plan por aprendizaje

```
ENTRADA: ahora, período [desde, hasta], materias, disponibilidad, topes
repasos ← repasos pendientes de unidades ya estudiadas (sección 6, punto 6)

PARA CADA semana (lunes a domingo) del período:
    colocarRepasos(semana)                       // los que quedaron de antes
    disponible ← mínimo(tiempo libre de la semana, resto del tope semanal)
    PARA CADA materia con pendiente:
        meta ← mínimo(pendiente, 360, pendiente × díasDeLaSemana / díasQueQuedan), redondeada a 15
    SI suma(metas) > disponible: achicar todas las metas en proporción
    PARA CADA materia, de mayor a menor meta (si meta ≥ 30):
        veces ← 1 si meta < 60; si no, entre 2 y 3 (techo de meta / 120)
        días ← elegir `veces` días con lugar y menos de 3 materias,
               primero los menos cargados y separados entre sí
        PARA CADA día elegido:
            colocar sesiones de 30 a 120 min, con las unidades en orden
            CUANDO una unidad se completa:
                agendar repaso de 30 min a +3 días y de 20 min a +10 días (si caen en el período)
    colocarRepasos(semana)                       // los que caen en esta misma semana

DEVOLVER sesiones, sobrecargas, informe por materia, metas semanales, avisos
```

### 10.3 Detector de desvío y replanificación automática

```
ENTRADA: actividades del plan, referencia, hoy, parámetros, cantidad de automáticas de hoy
primerDia ← hoy − 3 días
planificadas ← 0; incumplidas ← 0; minPlan ← 0; minIncumplidos ← 0

PARA CADA actividad:
    SI (termina después de la referencia) Y (su día está entre primerDia y ayer)
       Y (no está reprogramada):
        planificadas ← planificadas + 1;  minPlan ← minPlan + minutos
        SI está no cumplida o pendiente: incumplidas ← +1;  minIncumplidos ← + minutos

proporción ← minIncumplidos / minPlan          (0 si minPlan = 0)
SI automáticas de hoy ≥ 1:                                  DEVOLVER NADA
SI planificadas < 2 Y minPlan < 60:                         DEVOLVER NADA
SI proporción < 0,30:                                       DEVOLVER NADA
DEVOLVER REPLANIFICAR (con la razón: cuántas actividades y minutos no se cumplieron)

--- Servicio, para cada estudiante con plan activo (cada hora, o al abrir la app) ---
SI el interruptor está apagado: terminar
barrido: marcar no cumplidas las pendientes de días cerrados; finalizar el plan si venció
decisión ← detector(...)
SI decisión = REPLANIFICAR:
    propuesta ← recalcular el plan
    SI propuesta con sobrecarga:   alertar «sobrecarga» (a lo sumo cada 48 h); no aplicar
    SI NO SI sin cambios:          no hacer nada
    SI NO: aplicar, registrar en el historial (automática / desvío), alertar «replanificado»
```

---

## 11. Ejemplos numéricos

### 11.1 Generación de un plan por examen (2 materias, 5 días)

Datos (ejecutado con el motor real): lunes 26/10/2026 a las 09:00; disponibilidad de 18:00 a 20:00 todos los días (120 minutos por día). **Álgebra:** una unidad de 3 horas estimadas, dificultad 3 (factor 1,1), parcial el sábado 31/10, peso 5. **Física:** una unidad de 2 horas estimadas, dificultad 3, parcial el viernes 30/10, peso 5.

1. **Pendiente.** Álgebra: 3 × 60 × 1,1 = 198, redondeado a **210** minutos. Física: 2 × 60 × 1,1 = 132, redondeado a **150** minutos. Total: 360 minutos.
2. **Último día de estudio:** el viernes 30/10. Días con tiempo: Álgebra del 26 al 30 (5 días); Física del 26 al 29 (4 días). Las dos tienen más de 2 días, así que hay repaso: Álgebra: 20 % de 210 = 42, que se redondea a 30 minutos de repaso y 180 de estudio, con repaso desde el 29/10. Física: 20 % de 150 = 30 minutos de repaso y 120 de estudio, con repaso desde el 28/10.
3. **Lunes 26.** Ritmo de Álgebra: 180 ÷ 3 días = 60 minutos. Ritmo de Física: 120 ÷ 2 días = 60 minutos. La suma (120) entra en la capacidad del día (120): cada una recibe 60. Empatan en ritmo, así que va primero la del examen más cercano: Física 18:00–19:00 y Álgebra 19:00–20:00.
4. **Martes 27.** Igual: 60 y 60.
5. **Miércoles 28.** Física entra en época de repaso: le quedan 30 minutos de repaso (su ritmo sería 15, pero el mínimo de una sesión es 30). Álgebra tiene 60 de estudio. Resultado: Álgebra 18:00–19:00 y repaso de Física 19:00–19:30.
6. **Jueves 29.** Repaso de Álgebra de 30 minutos (18:00–18:30). **Viernes 30:** nada.
7. **Resultado.** 7 sesiones, 360 minutos: es todo lo necesario, sin faltante. Informe: Física, 150 necesarios y 480 disponibles: *Alcanza*. Álgebra, 210 necesarios y 450 disponibles (600 menos los 150 que ya necesita Física): *Alcanza*.

**Con solo 1 hora libre por día,** a Física le faltan 30 minutos y a Álgebra 60: las dos quedan en *Sobrecarga* y se colocan 270 de los 360 minutos. El estudiante ve el aviso antes de confirmar.

**Mismo caso por aprendizaje,** período del 26/10 al 8/11: Álgebra con unidades de 3 y 2 horas (210 + 150 minutos) y Física con 150 minutos suman 600 minutos: 510 de estudio y 3 repasos de 30 minutos (los repasos a +10 días caen fuera del período y se descartan). Metas de la primera semana: Álgebra 3 horas en 2 días y Física 1 hora 15 minutos en 2 días.

### 11.2 Replanificación automática por desvío

Hoy es miércoles 4/11. El plan se creó hace 6 días y se replanificó (a pedido del estudiante) hace 5 días, el viernes 30/10. El detector mira los días cerrados 1/11, 2/11 y 3/11, todos posteriores a esa replanificación.

| Día | Actividad | Duración | Estado |
|---|---|---|---|
| Dom 1/11 | Álgebra, estudio | 120 min | Cumplida |
| Lun 2/11 | Física, estudio | 90 min | Cumplida |
| Lun 2/11 | Álgebra, estudio | 60 min | Pendiente (vencida) |
| Mar 3/11 | Física, estudio | 120 min | No cumplida |
| Mar 3/11 | Álgebra, repaso | 30 min | Cumplida |

1. **Planificado en la ventana:** 120 + 90 + 60 + 120 + 30 = **420 minutos** en 5 actividades (supera el mínimo de 2 actividades o 60 minutos).
2. **Incumplido:** 60 (pendiente vencida) + 120 (no cumplida) = **180 minutos**, 2 de las 5 actividades. Proporción: 180 ÷ 420 = **43 %**, por encima del umbral de 30 %.
3. **Decisión:** replanificar. Razón registrada: «no se cumplieron 2 de 5 actividades de los últimos 3 días (180 de 420 minutos, el 43 %)».
4. **Recálculo.** Del lado de Física, el estudiante sí estudió 90 minutos reales; los 120 minutos de la sesión no cumplida no descuentan nada. Con una unidad de 2 horas estimadas y dificultad 3: total = 132 minutos; hecho = 90; pendiente = (132 − 90) = 42, redondeado a **60 minutos**. El motor los ubica desde «ahora + 2 horas» en el primer hueco libre (una sesión de 60 minutos).
5. **Aplicación.** Si hay lugar, se aplica sin pedir confirmación: se agrega esa sesión (marcada como «Nueva»), las sesiones futuras que ya no encajan pasan a *reprogramadas*, se guarda una fila en el historial (origen automática, motivo desvío, con las cantidades) y el estudiante recibe la alerta «Tu plan se replanificó automáticamente porque…». Si el recálculo mostrara sobrecarga (por ejemplo, el examen de Física es mañana), no se aplicaría nada y la alerta diría cuántas horas faltan.
6. **Después.** La próxima verificación del mismo día no hace nada (máximo una automática por día) y los días siguientes la referencia es esta replanificación, así que las faltas de 2/11 y 3/11 ya no cuentan.

---

## 12. Propiedades

- **Determinista.** Mismos datos y mismo «ahora», mismo plan. Nada de azar ni de IA.
- **Respeta los límites.** Nunca usa tiempo fuera de los huecos libres, nunca superpone sesiones, nunca planifica estudio después del examen y no supera los topes de horas por día y por semana. Cada sesión dura entre 30 y 120 minutos.
- **Explicable.** Cada sesión tiene un motivo en lenguaje claro.
- **Se prueba con números.** El motor y el detector no dependen de la base ni del reloj, así que los tests usan fechas fijas y resultados exactos.
- **Replanificar es seguro.** No borra nada: lo que se mueve queda como *reprogramada*, el historial registra cada cambio y las sesiones de estudio reales no se tocan.
- **Qué no hace.** No optimiza matemáticamente (arma el plan con reglas, de forma «golosa»: decide día por día), no aprende de cómo estudia cada persona, no distingue la dificultad de cada unidad (usa la de la materia), no sabe de feriados ni de eventos fuera de lo que el estudiante cargó como disponibilidad y no explica ni resume el contenido de las materias.

---

## 13. Limitaciones conocidas y decisiones de diseño

**Limitaciones.**
1. **Lo aplicado puede diferir de lo propuesto.** Al confirmar una replanificación manual, el servidor vuelve a calcular con la hora de ese momento. Por eso el plan que queda puede diferir un poco de la propuesta que se vio. La respuesta devuelve lo que realmente quedó aplicado.
2. **Costo de recalcular.** Si la propuesta de la replanificación automática resulta con sobrecarga o sin cambios, no se guarda nada y el detector puede volver a disparar en el ciclo siguiente, recalculando el plan cada hora hasta que las faltas salgan de la ventana de 3 días o el estudiante replanifique. Es un cálculo barato, y la alerta de sobrecarga no se repite por su espera de 48 horas.
3. **Una sola evaluación objetivo por materia** en el plan por examen.
4. **Las sesiones sin unidad no ajustan el plan.** Una sesión manual sin unidad se cuenta en el dashboard y en «estudio fuera del plan», pero no descuenta trabajo pendiente.
5. **La prioridad de cada sesión (1 a 5) es informativa.** Se calcula (en el plan por examen: la mitad por urgencia y la mitad por importancia; en el de aprendizaje: dificultad y avance restante) pero no cambia el orden del reparto, que se decide por ritmo y por fecha de examen.
6. **Sin feriados ni eventos externos**, y sin integración con sistemas académicos de las universidades.

**Decisiones de diseño.**
1. **Reglas y no IA para planificar.** Se eligió un algoritmo determinista para poder probarlo, explicarlo y evitar que el plan «alucine». La IA solo conversa y redacta avisos.
2. **Recalcular todo el futuro al replanificar** en lugar de parchear: es más simple de explicar y de probar, y evita que los cambios se acumulen mal.
3. **Congelar las próximas 2 horas** para no mover lo que el estudiante está por hacer.
4. **Repartir día por día según el ritmo**, en lugar de llenar los primeros días con una sola materia.
5. **Replanificación automática sin confirmación**, con ventana, umbrales y máximo diario para no replanificar en vano ni en bucle; con sobrecarga solo se avisa.
6. **Borrado lógico del plan.** Eliminar un plan lo pasa a «descartado» y conserva sus sesiones y su historial para el dashboard.
7. **«Hoy» no se marca como no cumplido hasta mañana**, para que el estudiante todavía pueda cumplirlo o cargar una sesión.
8. **El estado del progreso compara lo realizado con lo planificado hasta hoy.** Entran las actividades ya vencidas y las cumplidas aunque su horario no haya vencido; no entran las reprogramadas ni las pendientes que todavía no vencieron. El estudio que no corresponde a esas actividades se muestra aparte, sin mezclarlo con el porcentaje.

---

## 14. Clases y tests relacionados

| Parte del algoritmo | Clase (código en `backend/src/main/java/com/saap/planificacion/`) | Tests (`backend/src/test/java/com/saap/planificacion/`) |
|---|---|---|
| Elige el algoritmo y arranca el plan | `motor/MotorPlanificacion` | `motor/MotorPlanificacionTest` |
| Parámetros y trabajo pendiente | `motor/ConfiguracionMotor` | `motor/MotorPlanificacionTest` |
| Plan por examen | `motor/PlanificadorPorExamen` | `motor/MotorPlanificacionTest` |
| Plan por aprendizaje y repasos | `motor/PlanificadorAprendizaje` | `motor/MotorPlanificacionTest`, `motor/RepasosEstudiadasMotorTest` |
| Disponibilidad y huecos libres | `motor/ProyectorDisponibilidad`, `motor/Calendario` | `motor/ProyectorYComparadorTest` |
| Congelamiento | `motor/MotorPlanificacion` (inicio del plan), `motor/Calendario` | `motor/CongelamientoMotorTest` |
| Comparar planes (agregadas, quitadas) | `motor/ComparadorPlanes` | `motor/ProyectorYComparadorTest` |
| Armado de la entrada y replanificación manual | `service/PlanService` | `service/PlanServiceTest` |
| Barrido de vencidas | `service/BarridoService` | `service/BarridoServiceTest` |
| Detector de desvío | `automatica/DetectorDesvio` | `automatica/DetectorDesvioTest` |
| Replanificación automática y alertas | `service/ReplanificacionAutomaticaService`, `service/ReplanificacionScheduler` | `service/ReplanificacionAutomaticaServiceTest`, `service/ReplanificacionSchedulerTest` |
| Progreso del plan | `progreso/CalculadorProgreso`, `progreso/ProgresoService` | `progreso/CalculadorProgresoTest`, `progreso/ProgresoServiceTest` |

Los escenarios probados del motor, con el detalle de qué verifica cada uno, están en `docs/11-escenarios-del-motor.md`.

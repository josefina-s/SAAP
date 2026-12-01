import { apiFetch } from './cliente'

// CU-07 pasos 1 a 3. modo: ESTUDIO o POMODORO. Se indica la materia o la
// actividad planificada (de la que el backend toma la materia).
export function iniciarSesion({ modo, materiaId, actividadId, objetivo }) {
  return apiFetch('/sesiones/iniciar', {
    method: 'POST',
    body: JSON.stringify({ modo, materiaId, actividadId, objetivo }),
  })
}

// Cierra la sesión. interrumpida=true guarda el tiempo parcial (E1). En
// pomodoro se informan los minutos de concentración y descanso configurados.
export function finalizarSesion(id, { interrumpida, pomodoroTrabajoMinutos, pomodoroDescansoMinutos }) {
  return apiFetch(`/sesiones/${id}/finalizar`, {
    method: 'PUT',
    body: JSON.stringify({ interrumpida, pomodoroTrabajoMinutos, pomodoroDescansoMinutos }),
  })
}

// Pausa el cronómetro: el tiempo en pausa no cuenta como estudio. Devuelve la sesión actualizada.
export function pausarSesion(id) {
  return apiFetch(`/sesiones/${id}/pausar`, { method: 'PUT' })
}

export function reanudarSesion(id) {
  return apiFetch(`/sesiones/${id}/reanudar`, { method: 'PUT' })
}

// Deshace una interrupción reciente (dentro de la hora siguiente): la sesión vuelve a estar en curso.
export function retomarSesion(id) {
  return apiFetch(`/sesiones/${id}/retomar`, { method: 'PUT' })
}

export function valorarSesion(id, { valoracion, objetivoCumplido }) {
  return apiFetch(`/sesiones/${id}/valorar`, {
    method: 'PUT',
    body: JSON.stringify({ valoracion, objetivoCumplido }),
  })
}

// Flujo alternativo A: estudio externo sin cronómetro.
export function registrarSesionManual(sesion) {
  return apiFetch('/sesiones/manual', { method: 'POST', body: JSON.stringify(sesion) })
}

export function listarSesiones(materiaId) {
  return apiFetch(materiaId ? `/sesiones?materiaId=${materiaId}` : '/sesiones')
}

// Devuelve null si no hay ninguna sesión en curso.
export function obtenerSesionEnCurso() {
  return apiFetch('/sesiones/en-curso')
}

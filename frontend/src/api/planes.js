import { apiFetch } from './cliente'

// Qué plan se pide. Puede ser:
//  - un texto, 'POR_EXAMEN' o 'APRENDIZAJE': plan automático con todas las materias
//  - un objeto { alcance: 'PERSONALIZADO', tipo, materias: [{ materiaId, unidadIds }] }:
//    plan personalizado con las materias y los temas elegidos (un solo tipo para todo el plan)
function cuerpoDelPedido(pedido) {
  return JSON.stringify(typeof pedido === 'string' ? { tipo: pedido } : pedido)
}

// CU-03: calcula una propuesta (no guarda nada).
export function generarPlan(pedido) {
  return apiFetch('/planes/generar', { method: 'POST', body: cuerpoDelPedido(pedido) })
}

// CU-03: confirma el plan y lo deja como vigente. Recibe el mismo pedido que generarPlan.
export function confirmarPlan(pedido) {
  return apiFetch('/planes/confirmar', { method: 'POST', body: cuerpoDelPedido(pedido) })
}

// Falla con PLAN_NO_ENCONTRADO (404) si todavía no hay un plan activo.
export function obtenerPlanActivo() {
  return apiFetch('/planes/activo')
}

// CU-04: informa un evento (SESION_NO_CUMPLIDA, CAMBIO_DISPONIBILIDAD o
// CAMBIO_EVALUACION) y devuelve la propuesta de replanificación.
export function enviarEvento({ tipo, actividadId }) {
  return apiFetch('/planes/eventos', { method: 'POST', body: JSON.stringify({ tipo, actividadId }) })
}

// CU-04: aplica la replanificación al plan vigente.
// Cuando el estudiante acepta desde el chat una replanificación propuesta (origen ASISTENTE en el historial).
export function actualizarPlanDesdeElChat(id) {
  return apiFetch(`/agente/planes/${id}/actualizar`, { method: 'PUT' })
}

// motivo (opcional): por qué se replanifica, para el historial (SESION_NO_CUMPLIDA,
// CAMBIO_DISPONIBILIDAD, CAMBIO_EVALUACION o SOLICITUD_USUARIO, que es el valor por defecto).
export function actualizarPlan(id, motivo) {
  const consulta = motivo ? `?motivo=${encodeURIComponent(motivo)}` : ''
  return apiFetch(`/planes/${id}/actualizar${consulta}`, { method: 'PUT' })
}

// Borrado lógico del plan activo: pasa a DESCARTADO y se conserva el historial de estudio.
export function eliminarPlan(id) {
  return apiFetch(`/planes/${id}`, { method: 'DELETE' })
}

// Replanificación automática: corre el barrido de vencidas y revisa si el plan se desvió. Devuelve
// { replanificado, resumen }. Se llama una vez al abrir Inicio y Plan.
export function verificarDesvio() {
  return apiFetch('/planes/verificar-desvio', { method: 'POST' })
}

// Historial de replanificaciones del plan (la más reciente primero).
export function obtenerReplanificaciones(id) {
  return apiFetch(`/planes/${id}/replanificaciones`)
}

// Pantalla «Progreso del plan»: estado general, contadores, materias, semanas, actividad reciente,
// historial y viabilidad. Solo lectura.
export function obtenerProgreso(id) {
  return apiFetch(`/planes/${id}/progreso`)
}

import { apiFetch } from './cliente'

// CU-06: alertas del agente de seguimiento, las más nuevas primero.
export function listarAlertas() {
  return apiFetch('/alertas')
}

export function marcarAlertaLeida(id) {
  return apiFetch(`/alertas/${id}/leida`, { method: 'PUT' })
}

// Pide revisar ahora si hay desvíos (el backend lo hace solo cada hora). Devuelve las alertas nuevas.
export function evaluarAlertas() {
  return apiFetch('/alertas/evaluar', { method: 'POST' })
}

// Avisa a la campana de la cabecera que tiene que volver a contar las alertas sin leer.
export function avisarCambioDeAlertas() {
  window.dispatchEvent(new Event('saap:alertas'))
}

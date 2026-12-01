import { apiFetch } from './cliente'

export function listarDisponibilidad() {
  return apiFetch('/disponibilidad')
}

export function agregarBloqueRecurrente(bloque) {
  return apiFetch('/disponibilidad', { method: 'POST', body: JSON.stringify(bloque) })
}

export function agregarExcepcion(excepcion) {
  return apiFetch('/disponibilidad/excepciones', { method: 'POST', body: JSON.stringify(excepcion) })
}

export function eliminarBloque(id) {
  return apiFetch(`/disponibilidad/${id}`, { method: 'DELETE' })
}

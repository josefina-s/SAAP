import { apiFetch } from './cliente'

// CU-05: manda un mensaje al agente. La respuesta trae el texto, la intención que
// entendió y, si corresponde, una propuesta de plan y botones de acción.
export function enviarMensaje(mensaje) {
  return apiFetch('/agente/chat', { method: 'POST', body: JSON.stringify({ mensaje }) })
}

export function obtenerHistorial() {
  return apiFetch('/agente/historial')
}

export function borrarHistorial() {
  return apiFetch('/agente/historial', { method: 'DELETE' })
}

// Qué proveedor de IA usa el backend ('kimi' o 'simulado') y si está conectado.
export function obtenerEstadoAgente() {
  return apiFetch('/agente/estado')
}

// CU-10: resumen académico del período (fechas en formato AAAA-MM-DD).
export function obtenerResumen({ desde, hasta } = {}) {
  const parametros = new URLSearchParams()
  if (desde) parametros.set('desde', desde)
  if (hasta) parametros.set('hasta', hasta)
  const consulta = parametros.toString()
  return apiFetch(`/agente/resumen${consulta ? `?${consulta}` : ''}`)
}

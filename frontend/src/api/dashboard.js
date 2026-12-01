import { apiFetch } from './cliente'

// CU-09: metricas del estudiante. desde y hasta son fechas AAAA-MM-DD (opcionales:
// sin ellas, el backend usa los ultimos 30 dias); materiaId filtra a una materia.
export function obtenerDashboard({ desde, hasta, materiaId }) {
  const parametros = new URLSearchParams()
  if (desde) parametros.set('desde', desde)
  if (hasta) parametros.set('hasta', hasta)
  if (materiaId) parametros.set('materiaId', materiaId)
  return apiFetch(`/dashboard?${parametros.toString()}`)
}

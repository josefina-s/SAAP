// Textos del historial de replanificaciones (el backend manda los valores como códigos).

export const ORIGEN = {
  AUTOMATICA: 'Automática',
  MANUAL: 'Manual',
  ASISTENTE: 'Asistente',
}

// Por qué se replanificó, en lenguaje claro.
export const MOTIVO = {
  DESVIO: 'No se cumplió parte de lo planificado',
  SESION_NO_CUMPLIDA: 'Marcaste una sesión como no cumplida',
  CAMBIO_DISPONIBILIDAD: 'Cambió tu disponibilidad',
  CAMBIO_EVALUACION: 'Cambió una evaluación',
  SOLICITUD_USUARIO: 'Lo pediste vos',
}

// "2026-11-02T09:00:00" -> "02/11"
export function diaYMes(texto) {
  const [, mes, dia] = texto.slice(0, 10).split('-')
  return `${dia}/${mes}`
}

// "replanificación del 02/11, automática": de dónde nació una actividad "Nueva".
export function descripcionReplanificacion(replanificacion) {
  return `replanificación del ${diaYMes(replanificacion.fecha)}, ${(ORIGEN[replanificacion.origen] ?? '').toLowerCase()}`
}

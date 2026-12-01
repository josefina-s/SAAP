// Identifica una actividad por lo que la hace "la misma" entre dos planes
// (tarea y horario), igual que el comparador del backend.
export function claveActividad(actividad) {
  return `${actividad.fechaInicio}|${actividad.fechaFin}|${actividad.materiaId}|${actividad.unidadId}`
}

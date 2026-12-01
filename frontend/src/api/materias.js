import { apiFetch } from './cliente'

export function listarMaterias(incluirArchivadas = false) {
  return apiFetch(`/materias?incluirArchivadas=${incluirArchivadas}`)
}

export function obtenerMateria(id) {
  return apiFetch(`/materias/${id}`)
}

export function crearMateria(materia) {
  return apiFetch('/materias', { method: 'POST', body: JSON.stringify(materia) })
}

export function actualizarMateria(id, materia) {
  return apiFetch(`/materias/${id}`, { method: 'PUT', body: JSON.stringify(materia) })
}

export function eliminarMateria(id) {
  return apiFetch(`/materias/${id}`, { method: 'DELETE' })
}

export function archivarMateria(id) {
  return apiFetch(`/materias/${id}/archivar`, { method: 'PUT' })
}

// CU-02: avance de una unidad (0 a 100).
export function actualizarProgresoUnidad(materiaId, unidadId, progreso) {
  return apiFetch(`/materias/${materiaId}/unidades/${unidadId}/progreso`, {
    method: 'PUT',
    body: JSON.stringify({ progreso }),
  })
}

// CU-02: nota (0 a 10) de una evaluacion ya rendida.
export function registrarNotaEvaluacion(materiaId, evaluacionId, nota) {
  return apiFetch(`/materias/${materiaId}/evaluaciones/${evaluacionId}/nota`, {
    method: 'PUT',
    body: JSON.stringify({ nota }),
  })
}

export function registrarNotaFinal(id, { notaFinal, estado }) {
  return apiFetch(`/materias/${id}/nota-final`, {
    method: 'PUT',
    body: JSON.stringify({ notaFinal, estado }),
  })
}

// CU-02: agrega una unidad a una materia que ya existe (queda al final). Devuelve la materia completa.
// horasEstimadas es opcional: sin dato, el plan usa las horas base.
export function agregarUnidad(materiaId, nombre, horasEstimadas = null) {
  return apiFetch(`/materias/${materiaId}/unidades`, {
    method: 'POST',
    body: JSON.stringify({ nombre, horasEstimadas }),
  })
}

// CU-02: horas que el estudiante estima necesarias para estudiar una unidad (0,5 a 99,9).
// Con null se borra la estimación. Devuelve la materia completa.
export function actualizarHorasUnidad(materiaId, unidadId, horasEstimadas) {
  return apiFetch(`/materias/${materiaId}/unidades/${unidadId}/horas`, {
    method: 'PUT',
    body: JSON.stringify({ horasEstimadas }),
  })
}

// CU-02: elimina una unidad. El backend también borra su material asociado y las sesiones
// pendientes del plan para esa unidad. Devuelve la materia completa.
export function eliminarUnidad(materiaId, unidadId) {
  return apiFetch(`/materias/${materiaId}/unidades/${unidadId}`, { method: 'DELETE' })
}

// CU-02: cambia la fecha de una evaluación (fecha = "AAAA-MM-DD"). Después hay que recalcular el plan.
export function cambiarFechaEvaluacion(materiaId, evaluacionId, fecha) {
  return apiFetch(`/materias/${materiaId}/evaluaciones/${evaluacionId}/fecha`, {
    method: 'PUT',
    body: JSON.stringify({ fecha }),
  })
}

// CU-02: agrega una evaluación a una materia que ya existe. evaluacion = {tipo, titulo, fecha, peso}.
// Devuelve la materia completa.
export function agregarEvaluacion(materiaId, evaluacion) {
  return apiFetch(`/materias/${materiaId}/evaluaciones`, { method: 'POST', body: JSON.stringify(evaluacion) })
}

// CU-02: elimina una evaluación. El backend también quita del plan las sesiones pendientes para prepararla.
export function eliminarEvaluacion(materiaId, evaluacionId) {
  return apiFetch(`/materias/${materiaId}/evaluaciones/${evaluacionId}`, { method: 'DELETE' })
}

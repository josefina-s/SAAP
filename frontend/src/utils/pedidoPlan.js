// El pedido de plan (CU-03): lo que completa el asistente y lo que se le manda al backend.

// Lo que el asistente guarda mientras el estudiante lo completa.
export const FORMULARIO_INICIAL = {
  paso: 1,
  tipo: 'POR_EXAMEN',
  alcance: 'AUTOMATICO',
  // Plan personalizado: { [materiaId]: { unidadIds, evaluacionId } }
  seleccion: {},
  fechaInicio: '',
  fechaFin: '',
  horasDia: '',
  horasSemana: '',
}

// Lo que se le pide al backend según lo elegido en el asistente.
// Los campos vacíos no se mandan: el backend usa sus valores por defecto.
export function armarPedido(valores) {
  const { tipo, alcance, seleccion, fechaInicio, fechaFin, horasDia, horasSemana } = valores
  const pedido = { tipo, alcance }
  if (fechaInicio) pedido.fechaInicio = fechaInicio
  if (tipo === 'APRENDIZAJE' && fechaFin) pedido.fechaFin = fechaFin
  if (horasDia !== '') pedido.objetivoHorasDiarias = Number(horasDia)
  if (horasSemana !== '') pedido.objetivoHorasSemanales = Number(horasSemana)
  if (alcance === 'PERSONALIZADO') {
    pedido.materias = Object.entries(seleccion).map(([materiaId, elegida]) => ({
      materiaId: Number(materiaId),
      unidadIds: elegida.unidadIds,
      // La evaluación objetivo solo cuenta en el plan por examen.
      evaluacionId: tipo === 'POR_EXAMEN' ? elegida.evaluacionId : null,
    }))
  }
  return pedido
}

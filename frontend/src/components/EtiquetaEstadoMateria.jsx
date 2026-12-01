import Etiqueta from './ui/Etiqueta'

const ESTADOS = {
  PENDIENTE: { texto: 'Pendiente', tono: 'neutro' },
  CURSANDO: { texto: 'Cursando', tono: 'info' },
  APROBADA: { texto: 'Aprobada', tono: 'exito' },
  DESAPROBADA: { texto: 'Desaprobada', tono: 'peligro' },
}

// Etiqueta de estado de la materia (la archivada tiene prioridad sobre el estado).
export default function EtiquetaEstadoMateria({ materia }) {
  if (materia.archivada) {
    return <Etiqueta>Archivada</Etiqueta>
  }
  const estado = ESTADOS[materia.estado] || ESTADOS.PENDIENTE
  return <Etiqueta tono={estado.tono}>{estado.texto}</Etiqueta>
}

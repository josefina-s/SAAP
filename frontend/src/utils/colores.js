// Cada materia se muestra siempre con el mismo color (en tarjetas, calendario
// e historial). El color sale del id de la materia, entre los 8 definidos en
// styles/tokens.css como --materia-0 ... --materia-7.
export function claseMateria(materiaId) {
  return `materia-${Math.abs(Number(materiaId) || 0) % 8}`
}

// "Análisis Matemático" -> "AM"; "Historia" -> "HI"
export function iniciales(nombre) {
  const palabras = (nombre || '').trim().split(/\s+/).filter(Boolean)
  if (palabras.length === 0) return '?'
  if (palabras.length === 1) return palabras[0].slice(0, 2).toUpperCase()
  return (palabras[0][0] + palabras[1][0]).toUpperCase()
}

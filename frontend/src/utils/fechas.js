// Ayudas para mostrar fechas. El backend manda las horas ya en hora de
// Buenos Aires, como texto sin zona ("2026-10-27T18:00:00"), así que se
// cortan y comparan como texto en lugar de convertirlas con Date.

const MESES = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sep', 'oct', 'nov', 'dic']
const MESES_LARGOS = ['enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio', 'julio', 'agosto', 'septiembre', 'octubre', 'noviembre', 'diciembre']
const DIAS = ['domingo', 'lunes', 'martes', 'miércoles', 'jueves', 'viernes', 'sábado']

// "2026-10-27T18:00:00" -> "2026-10-27T..." con la hora de ahora en Buenos Aires,
// para poder compararla con las horas del backend.
export function ahoraBuenosAires() {
  return new Date()
    .toLocaleString('sv-SE', { timeZone: 'America/Argentina/Buenos_Aires' })
    .replace(' ', 'T')
}

function aFecha(texto) {
  const [anio, mes, dia] = texto.slice(0, 10).split('-').map(Number)
  return new Date(anio, mes - 1, dia)
}

// "2026-10-27" -> "27 oct"
export function fechaCorta(texto) {
  const fecha = aFecha(texto)
  return `${fecha.getDate()} ${MESES[fecha.getMonth()]}`
}

// "2026-10-27" -> "martes 27 oct"
export function fechaConDia(texto) {
  const fecha = aFecha(texto)
  return `${DIAS[fecha.getDay()]} ${fecha.getDate()} ${MESES[fecha.getMonth()]}`
}

// "2026-10-01" -> "octubre 2026"
export function mesYAnio(texto) {
  const fecha = aFecha(texto)
  return `${MESES_LARGOS[fecha.getMonth()]} ${fecha.getFullYear()}`
}

// ("2026-10-26", -6) -> "2026-10-20": suma dias a una fecha en formato AAAA-MM-DD
export function sumarDias(texto, dias) {
  const fecha = aFecha(texto)
  fecha.setDate(fecha.getDate() + dias)
  const dos = (n) => String(n).padStart(2, '0')
  return `${fecha.getFullYear()}-${dos(fecha.getMonth() + 1)}-${dos(fecha.getDate())}`
}

// "2026-10-27T18:00:00" -> "18:00"
export function hora(texto) {
  return texto.slice(11, 16)
}

// Cuántos días faltan desde hoy hasta la fecha (0 = hoy, negativo = ya pasó).
export function diasHasta(texto) {
  const hoy = aFecha(ahoraBuenosAires())
  return Math.round((aFecha(texto) - hoy) / (24 * 3600 * 1000))
}

// 0 -> "hoy", 1 -> "mañana", 6 -> "en 6 días", -2 -> "hace 2 días"
export function textoDias(dias) {
  if (dias === 0) return 'hoy'
  if (dias === 1) return 'mañana'
  if (dias === -1) return 'ayer'
  return dias > 0 ? `en ${dias} días` : `hace ${-dias} días`
}

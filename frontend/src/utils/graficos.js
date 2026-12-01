// Ayudas para dibujar los graficos del dashboard.

const PASOS_MINUTOS = [15, 30, 60, 120, 180, 240, 360, 480, 600, 900, 1200, 1800, 2400, 3600]

// Escala vertical "redonda" para una serie en minutos: devuelve el tope y las
// marcas de la grilla (a lo sumo 4 tramos), por ejemplo [0, 30, 60, 90, 120].
export function escalaMinutos(maximo) {
  if (!maximo || maximo <= 0) {
    return { tope: 60, marcas: [0, 60] }
  }
  const paso = PASOS_MINUTOS.find((p) => maximo / p <= 4) ?? PASOS_MINUTOS[PASOS_MINUTOS.length - 1]
  const tope = Math.ceil(maximo / paso) * paso
  const marcas = []
  for (let valor = 0; valor <= tope; valor += paso) {
    marcas.push(valor)
  }
  return { tope, marcas }
}

// Para el eje: 90 -> "1,5 h", 30 -> "30 min", 0 -> "0"
export function minutosCompactos(minutos) {
  if (minutos === 0) return '0'
  if (minutos < 60) return `${minutos} min`
  return `${(minutos / 60).toLocaleString('es-AR', { maximumFractionDigits: 1 })} h`
}

// Un numero con coma decimal: 6.666 -> "6,7"
export function decimal(valor, digitos = 1) {
  if (valor === null || valor === undefined) return '—'
  return Number(valor).toLocaleString('es-AR', { minimumFractionDigits: digitos, maximumFractionDigits: digitos })
}

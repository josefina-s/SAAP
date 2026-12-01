import { useEffect, useRef, useState } from 'react'
import { fechaCorta } from '../../utils/fechas'
import { decimal } from '../../utils/graficos'

const ALTO = 220
const MARGEN = { izquierda: 34, derecha: 20, arriba: 16, abajo: 30 }

// Gráfico de línea de las notas (0 a 10) a lo largo del tiempo, en SVG. Se
// dibuja con el ancho real del contenedor para que los textos no se deformen.
//   puntos: [{ clave, fecha: "AAAA-MM-DD", valor: 0 a 10, tooltip }]
// Marcas: línea de 2 px, puntos de más de 8 px con un anillo de 2 px del color
// de la superficie, grilla fina y el último valor rotulado directamente.
export default function GraficoLinea({ puntos, color = 'var(--primario)', ariaLabel }) {
  const contenedor = useRef(null)
  const [ancho, setAncho] = useState(600)
  const [activo, setActivo] = useState(null)

  useEffect(() => {
    const observador = new ResizeObserver(([entrada]) => setAncho(Math.max(280, entrada.contentRect.width)))
    observador.observe(contenedor.current)
    return () => observador.disconnect()
  }, [])

  const anchoUtil = ancho - MARGEN.izquierda - MARGEN.derecha
  const altoUtil = ALTO - MARGEN.arriba - MARGEN.abajo
  const tiempos = puntos.map((p) => new Date(p.fecha).getTime())
  const primero = Math.min(...tiempos)
  const ultimo = Math.max(...tiempos)

  // Si todos los puntos son del mismo día, se centran.
  const x = (i) =>
    ultimo === primero ? MARGEN.izquierda + anchoUtil / 2 : MARGEN.izquierda + ((tiempos[i] - primero) / (ultimo - primero)) * anchoUtil
  const y = (valor) => MARGEN.arriba + altoUtil - (valor / 10) * altoUtil

  const trazado = puntos.map((p, i) => `${i === 0 ? 'M' : 'L'}${x(i)},${y(p.valor)}`).join(' ')
  const ultimoPunto = puntos.length - 1

  return (
    <div className="grafico-linea" ref={contenedor} role="img" aria-label={ariaLabel}>
      <svg width={ancho} height={ALTO}>
        {[0, 5, 10].map((marca) => (
          <g key={marca}>
            <line className="grafico-grilla" x1={MARGEN.izquierda} x2={ancho - MARGEN.derecha} y1={y(marca)} y2={y(marca)} />
            <text className="grafico-texto" x={MARGEN.izquierda - 8} y={y(marca) + 4} textAnchor="end">
              {marca}
            </text>
          </g>
        ))}

        {puntos.length > 1 && <path d={trazado} fill="none" stroke={color} strokeWidth="2" strokeLinejoin="round" strokeLinecap="round" />}

        {puntos.map((p, i) => (
          <g key={p.clave}>
            <circle className="grafico-punto" cx={x(i)} cy={y(p.valor)} r="5" fill={color} />
            {/* zona de contacto más grande que el punto, para el mouse y el teclado */}
            <circle
              cx={x(i)}
              cy={y(p.valor)}
              r="16"
              fill="transparent"
              tabIndex={0}
              aria-label={p.tooltip}
              onMouseEnter={() => setActivo(i)}
              onMouseLeave={() => setActivo(null)}
              onFocus={() => setActivo(i)}
              onBlur={() => setActivo(null)}
            />
          </g>
        ))}

        <text className="grafico-valor" x={x(ultimoPunto)} y={y(puntos[ultimoPunto].valor) - 12} textAnchor="middle">
          {decimal(puntos[ultimoPunto].valor)}
        </text>

        <text className="grafico-texto" x={MARGEN.izquierda} y={ALTO - 8} textAnchor="start">
          {fechaCorta(puntos[0].fecha)}
        </text>
        {puntos.length > 1 && (
          <text className="grafico-texto" x={ancho - MARGEN.derecha} y={ALTO - 8} textAnchor="end">
            {fechaCorta(puntos[ultimoPunto].fecha)}
          </text>
        )}
      </svg>

      {activo !== null && (
        <div
          className="grafico-tooltip visible"
          style={{ left: Math.min(Math.max(x(activo), 80), ancho - 80), top: y(puntos[activo].valor) - 12 }}
        >
          {puntos[activo].tooltip}
        </div>
      )}
    </div>
  )
}

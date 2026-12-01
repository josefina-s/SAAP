import { Progress } from 'radix-ui'

// Barra de progreso (Radix Progress). valor: 0 a 100.
// El color por defecto es el principal; con "color" se usa el de una materia.
export default function Progreso({ valor, color, etiqueta }) {
  const porcentaje = Math.max(0, Math.min(100, valor))
  return (
    <Progress.Root className="progreso" value={porcentaje} aria-label={etiqueta}>
      <Progress.Indicator
        className="progreso-barra"
        style={{ transform: `translateX(-${100 - porcentaje}%)`, '--color-progreso': color }}
      />
    </Progress.Root>
  )
}

import { claseMateria, iniciales } from '../../utils/colores'

// Cuadradito con las iniciales de la materia, en el color de esa materia.
export default function InsigniaMateria({ materia, className = '' }) {
  return (
    <span className={`insignia-materia ${claseMateria(materia.id)} ${className}`.trim()} aria-hidden="true">
      {iniciales(materia.nombre)}
    </span>
  )
}

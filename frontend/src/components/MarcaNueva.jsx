import { Sparkles } from 'lucide-react'
import { useState } from 'react'
import { descripcionReplanificacion } from '../utils/replanificaciones'

// Marca «Nueva» de una actividad que nació en una replanificación. Al tocarla dice de cuál.
//   replanificacion: la fila del historial (ReplanificacionHistorialResponse), si se conoce
export default function MarcaNueva({ replanificacion }) {
  const [abierta, setAbierta] = useState(false)
  return (
    <>
      <button type="button" className="marca-nueva" aria-expanded={abierta} onClick={() => setAbierta(!abierta)}>
        <Sparkles size={12} /> Nueva
      </button>
      {abierta && (
        <small className="marca-nueva-detalle">
          Nació en la {replanificacion ? descripcionReplanificacion(replanificacion) : 'replanificación del plan'}.
        </small>
      )}
    </>
  )
}

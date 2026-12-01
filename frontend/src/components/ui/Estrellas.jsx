import { Star } from 'lucide-react'
import { useState } from 'react'

// Valoración de 1 a 5 estrellas. Al pasar el mouse se previsualiza.
// Para teclado y lectores de pantalla funciona como un grupo de opciones.
export default function Estrellas({ valor, onCambiar, etiqueta }) {
  const [sobre, setSobre] = useState(0)
  const mostrado = sobre || valor
  return (
    <div className="estrellas" role="radiogroup" aria-label={etiqueta} onMouseLeave={() => setSobre(0)}>
      {[1, 2, 3, 4, 5].map((n) => (
        <button
          key={n}
          type="button"
          role="radio"
          aria-checked={valor === n}
          aria-label={`${n} de 5`}
          className={`estrella ${n <= mostrado ? 'llena' : ''}`}
          onMouseEnter={() => setSobre(n)}
          onClick={() => onCambiar(n)}
        >
          <Star size={28} />
        </button>
      ))}
    </div>
  )
}

import { useEffect, useRef, useState } from 'react'
import { verificarDesvio } from '../api/planes'

// Al abrir una pantalla le pide al backend que revise si el plan se desvió y, si corresponde, lo
// replanifique solo (cubre el caso de que el backend estuviera apagado a la hora del scheduler).
// Devuelve el resumen si se replanificó, o null. "alReplanificar" sirve para volver a cargar el plan.
// Si la verificación falla no se muestra nada: no tiene que molestar a quien solo abre la pantalla.
export function useVerificarDesvio(alReplanificar) {
  const [resumen, setResumen] = useState(null)
  const yaPedido = useRef(false) // una sola vez por apertura de la pantalla

  useEffect(() => {
    if (yaPedido.current) return
    yaPedido.current = true
    verificarDesvio()
      .then((resultado) => {
        if (resultado.replanificado) {
          setResumen(resultado.resumen)
          if (alReplanificar) alReplanificar()
        }
      })
      .catch(() => {})
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  return resumen
}

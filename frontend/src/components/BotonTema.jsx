import { Moon, Sun } from 'lucide-react'
import { useState } from 'react'
import { aplicarTema, temaActual } from '../utils/tema'
import Boton from './ui/Boton'
import Pista from './ui/Pista'

// Cambia entre el tema claro y el oscuro.
export default function BotonTema() {
  const [tema, setTema] = useState(temaActual)

  function alternar() {
    const nuevo = tema === 'dark' ? 'light' : 'dark'
    aplicarTema(nuevo)
    setTema(nuevo)
  }

  const textoAccion = tema === 'dark' ? 'Cambiar a tema claro' : 'Cambiar a tema oscuro'
  return (
    <Pista texto={textoAccion}>
      <Boton variante="fantasma" icono={tema === 'dark' ? Sun : Moon} aria-label={textoAccion} onClick={alternar} />
    </Pista>
  )
}

import { Sparkles } from 'lucide-react'
import { useState } from 'react'
import { obtenerResumen } from '../api/agente'
import MensajeError from './MensajeError'
import Aviso from './ui/Aviso'
import Boton from './ui/Boton'
import Tarjeta from './ui/Tarjeta'

// CU-10: resumen académico redactado por el agente para el período que se está mirando.
// No se pide solo (cada resumen es una llamada a la IA): lo genera la persona con el botón.
// Quien lo usa le pone key={período}, así al cambiar de período arranca sin resumen.
// Si la IA no responde (E2), el aviso lo dice y las métricas del dashboard siguen a la vista.
export default function ResumenAgente({ desde, hasta }) {
  const [resumen, setResumen] = useState(null)
  const [cargando, setCargando] = useState(false)
  const [error, setError] = useState(null)

  async function generar() {
    setError(null)
    setCargando(true)
    try {
      setResumen(await obtenerResumen({ desde, hasta }))
    } catch (err) {
      setError(err)
    } finally {
      setCargando(false)
    }
  }

  return (
    <Tarjeta
      titulo="Resumen del asistente"
      icono={Sparkles}
      descripcion="Un repaso en palabras de tus horas, tu cumplimiento y tu avance en este período."
      acciones={
        <Boton tamano="s" variante="secundario" icono={Sparkles} cargando={cargando} onClick={generar}>
          {resumen ? 'Volver a generar' : 'Generar resumen'}
        </Boton>
      }
    >
      <MensajeError error={error} />
      {resumen?.resumen && (
        <div className="resumen-texto">
          {resumen.resumen.split('\n').map((linea, i) => (
            <p key={i}>{linea}</p>
          ))}
        </div>
      )}
      {resumen && !resumen.resumen && (
        <Aviso tono={resumen.datosInsuficientes ? 'info' : 'aviso'}>
          <p>{resumen.mensaje}</p>
        </Aviso>
      )}
    </Tarjeta>
  )
}

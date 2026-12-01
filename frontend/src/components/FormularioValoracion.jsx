import { useState } from 'react'
import { valorarSesion } from '../api/sesiones'
import { formatearMinutos } from '../utils/estudio'
import MensajeError from './MensajeError'
import Boton from './ui/Boton'
import Casilla from './ui/Casilla'
import Estrellas from './ui/Estrellas'

const FRASES = ['', 'Costó mucho', 'Regular', 'Bien', 'Muy bien', '¡Excelente!']

// CU-07 paso 6: valoración de productividad (1 a 5) y, si había objetivo,
// si se cumplió. Se puede omitir.
export default function FormularioValoracion({ sesion, onTerminado }) {
  const [valoracion, setValoracion] = useState(3)
  const [objetivoCumplido, setObjetivoCumplido] = useState(false)
  const [error, setError] = useState(null)
  const [enviando, setEnviando] = useState(false)

  async function manejarEnvio(evento) {
    evento.preventDefault()
    setError(null)
    setEnviando(true)
    try {
      await valorarSesion(sesion.id, {
        valoracion,
        objetivoCumplido: sesion.objetivo ? objetivoCumplido : null,
      })
      onTerminado(true)
    } catch (err) {
      setError(err)
    } finally {
      setEnviando(false)
    }
  }

  return (
    <form onSubmit={manejarEnvio} className="formulario valoracion">
      <div>
        <h2>{sesion.estado === 'INTERRUMPIDA' ? 'Sesión interrumpida' : 'Sesión finalizada'}</h2>
        <p className="texto-suave">
          {sesion.materiaNombre}: {formatearMinutos(sesion.duracionMinutos)} de estudio registrados.
        </p>
      </div>

      <div className="pila-s">
        <strong>¿Qué tan productiva fue?</strong>
        <Estrellas valor={valoracion} onCambiar={setValoracion} etiqueta="Valoración de la sesión" />
        <small>{FRASES[valoracion]}</small>
      </div>

      {sesion.objetivo && (
        <Casilla marcada={objetivoCumplido} onCambiar={setObjetivoCumplido}>
          Cumplí el objetivo: {sesion.objetivo}
        </Casilla>
      )}

      <MensajeError error={error} />
      <div className="fila">
        <Boton type="submit" cargando={enviando}>
          Guardar valoración
        </Boton>
        <Boton variante="fantasma" disabled={enviando} onClick={() => onTerminado(false)}>
          Omitir
        </Boton>
      </div>
    </form>
  )
}

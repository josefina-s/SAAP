import { CheckCircle2, History, Star, Undo2, XCircle } from 'lucide-react'
import { claseMateria } from '../utils/colores'
import { formatearMinutos } from '../utils/estudio'
import Boton from './ui/Boton'
import EstadoVacio from './ui/EstadoVacio'
import Etiqueta from './ui/Etiqueta'

const MODOS = { ESTUDIO: 'Estudio', POMODORO: 'Pomodoro', MANUAL: 'Manual' }

function formatearFecha(fechaHora) {
  return `${fechaHora.slice(8, 10)}/${fechaHora.slice(5, 7)}/${fechaHora.slice(0, 4)} ${fechaHora.slice(11, 16)}`
}

// Historial de sesiones (CU-07): de la más reciente a la más antigua, con el
// total estudiado de lo que se está mostrando. El filtro por materia lo pone la pantalla.
// onRetomar (opcional): las interrumpidas hace poco muestran «Retomar» para deshacer la interrupción.
export default function HistorialSesiones({ sesiones, onRetomar }) {
  const totalMinutos = sesiones.reduce((suma, sesion) => suma + (sesion.duracionMinutos || 0), 0)

  if (sesiones.length === 0) {
    return (
      <EstadoVacio icono={History} titulo="Todavía no hay sesiones registradas">
        Cuando estudies con el cronómetro o cargues estudio externo, vas a verlo acá.
      </EstadoVacio>
    )
  }

  return (
    <div className="pila">
      <ul className="historial-sesiones">
        {sesiones.map((sesion) => (
          <li key={sesion.id} className={claseMateria(sesion.materiaId)}>
            <span className="punto-materia" />
            <div className="historial-principal">
              <strong>{sesion.materiaNombre}</strong>
              <small>
                {formatearFecha(sesion.fechaInicio)}
                {sesion.objetivo && (
                  <>
                    {' · '}
                    {sesion.objetivo}
                    {sesion.objetivoCumplido === true && <CheckCircle2 size={13} className="objetivo-si" aria-label="Objetivo cumplido" />}
                    {sesion.objetivoCumplido === false && <XCircle size={13} className="objetivo-no" aria-label="Objetivo no cumplido" />}
                  </>
                )}
              </small>
            </div>
            <div className="historial-datos">
              <Etiqueta tono={sesion.modo === 'POMODORO' ? 'peligro' : sesion.modo === 'MANUAL' ? 'info' : 'primario'}>
                {MODOS[sesion.modo]}
              </Etiqueta>
              {sesion.estado === 'INTERRUMPIDA' && <Etiqueta tono="aviso">Interrumpida</Etiqueta>}
              {onRetomar && sesion.sePuedeRetomar && (
                <Boton variante="fantasma" tamano="s" icono={Undo2} onClick={() => onRetomar(sesion.id)}>
                  Retomar
                </Boton>
              )}
              <strong className="numero">{formatearMinutos(sesion.duracionMinutos)}</strong>
              <span className="historial-valoracion" title={sesion.valoracion ? `Valoración ${sesion.valoracion} de 5` : 'Sin valorar'}>
                {sesion.valoracion ? (
                  <>
                    <Star size={14} /> {sesion.valoracion}
                  </>
                ) : (
                  '—'
                )}
              </span>
            </div>
          </li>
        ))}
      </ul>
      <p>
        <strong>Total estudiado: {formatearMinutos(totalMinutos)}</strong>{' '}
        <span className="texto-suave">en {sesiones.length} sesiones.</span>
      </p>
    </div>
  )
}

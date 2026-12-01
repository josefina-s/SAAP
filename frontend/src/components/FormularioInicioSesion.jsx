import { Hourglass, Play, Timer } from 'lucide-react'
import { useState } from 'react'
import { iniciarSesion } from '../api/sesiones'
import {
  BLOQUES_POMODORO,
  describirActividad,
  guardarConfigPomodoro,
  pedirPermisoNotificaciones,
  POMODORO_POR_DEFECTO,
} from '../utils/estudio'
import MensajeError from './MensajeError'
import Aviso from './ui/Aviso'
import Boton from './ui/Boton'
import Campo from './ui/Campo'
import Segmentado from './ui/Segmentado'

const MODOS = [
  { valor: 'ESTUDIO', etiqueta: 'Estudio', icono: Timer, detalle: 'Cronómetro simple: vos decidís cuándo terminar.' },
  {
    valor: 'POMODORO',
    etiqueta: 'Pomodoro',
    icono: Hourglass,
    detalle: `${BLOQUES_POMODORO} bloques de concentración con descansos, y un tomate 🍅 por cada bloque.`,
  },
]

// CU-07 pasos 1 a 3: elegir modo, objetivo (opcional) y materia o actividad
// planificada, e iniciar el cronómetro.
export default function FormularioInicioSesion({ materias, actividades, actividadInicial, onIniciada }) {
  const [modo, setModo] = useState('ESTUDIO')
  const [actividadId, setActividadId] = useState(actividadInicial ? String(actividadInicial) : '')
  const [materiaId, setMateriaId] = useState('')
  const [unidadId, setUnidadId] = useState('')
  const [objetivo, setObjetivo] = useState('')
  const [trabajo, setTrabajo] = useState(POMODORO_POR_DEFECTO.trabajo)
  const [descanso, setDescanso] = useState(POMODORO_POR_DEFECTO.descanso)
  const [error, setError] = useState(null)
  const [enviando, setEnviando] = useState(false)

  // Las unidades de la materia elegida, para el selector opcional de unidad.
  const unidadesDeLaMateria = materias.find((materia) => String(materia.id) === String(materiaId))?.unidades ?? []

  async function manejarEnvio(evento) {
    evento.preventDefault()
    setError(null)
    setEnviando(true)
    // El permiso de notificaciones se pide enseguida del clic del estudiante.
    if (modo === 'POMODORO') {
      pedirPermisoNotificaciones()
    }
    try {
      const sesion = await iniciarSesion({
        modo,
        materiaId: actividadId ? null : Number(materiaId),
        actividadId: actividadId ? Number(actividadId) : null,
        objetivo,
        unidadId: !actividadId && unidadId ? Number(unidadId) : null,
      })
      if (modo === 'POMODORO') {
        guardarConfigPomodoro(sesion.id, { trabajo: Number(trabajo), descanso: Number(descanso) })
      }
      onIniciada(sesion)
    } catch (err) {
      setError(err)
    } finally {
      setEnviando(false)
    }
  }

  return (
    <form onSubmit={manejarEnvio} className="formulario">
      <Segmentado variante="tarjetas" etiqueta="Modo" valor={modo} onCambiar={setModo} opciones={MODOS} />

      {modo === 'POMODORO' && (
        <>
          <div className="campos-linea">
            <Campo etiqueta="Concentración (minutos)">
              <input type="number" min="1" max="180" value={trabajo} onChange={(e) => setTrabajo(e.target.value)} required />
            </Campo>
            <Campo etiqueta="Descanso (minutos)">
              <input type="number" min="1" max="60" value={descanso} onChange={(e) => setDescanso(e.target.value)} required />
            </Campo>
          </div>
          <Aviso tono="info">
            Son {BLOQUES_POMODORO} bloques de concentración con un descanso entre cada uno. Te avisamos cuando termina cada
            fase y ganás un tomate 🍅 por cada bloque cumplido. Los descansos no cuentan como estudio.
          </Aviso>
        </>
      )}

      <Campo
        etiqueta="Actividad planificada (opcional)"
        ayuda="Si estudiás una sesión de tu plan, queda marcada como cumplida al finalizar."
      >
        <select value={actividadId} onChange={(e) => setActividadId(e.target.value)}>
          <option value="">Ninguna: elijo la materia</option>
          {actividades.map((actividad) => (
            <option key={actividad.id} value={actividad.id}>
              {describirActividad(actividad)}
            </option>
          ))}
        </select>
      </Campo>

      {!actividadId && (
        <Campo etiqueta="Materia">
          <select
            value={materiaId}
            onChange={(e) => {
              setMateriaId(e.target.value)
              setUnidadId('')
            }}
            required
          >
            <option value="">Elegí una materia</option>
            {materias.map((materia) => (
              <option key={materia.id} value={materia.id}>
                {materia.nombre}
              </option>
            ))}
          </select>
        </Campo>
      )}

      {!actividadId && unidadesDeLaMateria.length > 0 && (
        <Campo etiqueta="Unidad (opcional)" ayuda="Si no elegís unidad, esta sesión no ajusta tu plan.">
          <select value={unidadId} onChange={(e) => setUnidadId(e.target.value)}>
            <option value="">Ninguna</option>
            {unidadesDeLaMateria.map((unidad) => (
              <option key={unidad.id} value={unidad.id}>
                {unidad.nombre}
              </option>
            ))}
          </select>
        </Campo>
      )}

      <Campo etiqueta="Objetivo (opcional)">
        <input
          value={objetivo}
          maxLength={255}
          onChange={(e) => setObjetivo(e.target.value)}
          placeholder="Por ejemplo: resolver los ejercicios de la unidad 2"
        />
      </Campo>

      <MensajeError error={error} />
      <div>
        <Boton type="submit" tamano="l" icono={Play} cargando={enviando}>
          Iniciar sesión
        </Boton>
      </div>
    </form>
  )
}

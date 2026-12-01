import { useState } from 'react'
import { registrarSesionManual } from '../api/sesiones'
import { describirActividad } from '../utils/estudio'
import MensajeError from './MensajeError'
import Boton from './ui/Boton'
import Campo from './ui/Campo'
import Casilla from './ui/Casilla'
import Estrellas from './ui/Estrellas'

// Las unidades de la materia elegida (vacío si todavía no se eligió ninguna).
function unidadesDe(materias, materiaId) {
  return materias.find((materia) => String(materia.id) === String(materiaId))?.unidades ?? []
}

// CU-07 flujo alternativo A: registrar estudio externo (una clase, estudio
// en otro lado) sin usar el cronómetro. Igual que al iniciar una sesión, se puede elegir
// una actividad pendiente del plan (opcional): entonces no hace falta elegir la materia.
export default function FormularioManual({ materias, actividades = [], onRegistrada, onCancelar }) {
  const [actividadId, setActividadId] = useState('')
  const [materiaId, setMateriaId] = useState('')
  const [unidadId, setUnidadId] = useState('')
  const [duracion, setDuracion] = useState('')
  const [valoracion, setValoracion] = useState(3)
  const [fechaInicio, setFechaInicio] = useState('')
  const [objetivo, setObjetivo] = useState('')
  const [objetivoCumplido, setObjetivoCumplido] = useState(false)
  const [error, setError] = useState(null)
  const [enviando, setEnviando] = useState(false)

  async function manejarEnvio(evento) {
    evento.preventDefault()
    setError(null)
    setEnviando(true)
    try {
      await registrarSesionManual({
        materiaId: actividadId ? null : Number(materiaId),
        actividadId: actividadId ? Number(actividadId) : null,
        duracionMinutos: Number(duracion),
        valoracion,
        // datetime-local da "2026-10-24T15:00"; el backend espera segundos
        fechaInicio: fechaInicio ? `${fechaInicio}:00` : null,
        objetivo,
        objetivoCumplido: objetivo ? objetivoCumplido : null,
        unidadId: !actividadId && unidadId ? Number(unidadId) : null,
      })
      onRegistrada()
    } catch (err) {
      setError(err)
    } finally {
      setEnviando(false)
    }
  }

  return (
    <form onSubmit={manejarEnvio} className="formulario">
      <Campo
        etiqueta="Actividad planificada (opcional)"
        ayuda="Si el estudio corresponde a una sesión de tu plan, queda marcada como cumplida."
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
      {!actividadId && unidadesDe(materias, materiaId).length > 0 && (
        <Campo etiqueta="Unidad (opcional)" ayuda="Si no elegís unidad, esta sesión no ajusta tu plan.">
          <select value={unidadId} onChange={(e) => setUnidadId(e.target.value)}>
            <option value="">Ninguna</option>
            {unidadesDe(materias, materiaId).map((unidad) => (
              <option key={unidad.id} value={unidad.id}>
                {unidad.nombre}
              </option>
            ))}
          </select>
        </Campo>
      )}
      <div className="campos-linea">
        <Campo etiqueta="Duración (minutos)">
          <input type="number" min="1" max="1440" value={duracion} onChange={(e) => setDuracion(e.target.value)} required />
        </Campo>
        <Campo etiqueta="Cuándo empezó (opcional)" ayuda="Si no lo indicás, se asume que terminó ahora.">
          <input type="datetime-local" value={fechaInicio} onChange={(e) => setFechaInicio(e.target.value)} />
        </Campo>
      </div>
      <div className="pila-s">
        <strong>Valoración</strong>
        <Estrellas valor={valoracion} onCambiar={setValoracion} etiqueta="Valoración del estudio" />
      </div>
      <Campo etiqueta="Objetivo (opcional)">
        <input value={objetivo} maxLength={255} onChange={(e) => setObjetivo(e.target.value)} />
      </Campo>
      {objetivo && (
        <Casilla marcada={objetivoCumplido} onCambiar={setObjetivoCumplido}>
          Cumplí el objetivo
        </Casilla>
      )}
      <MensajeError error={error} />
      <div className="dialogo-acciones">
        {onCancelar && (
          <Boton variante="fantasma" onClick={onCancelar}>
            Cancelar
          </Boton>
        )}
        <Boton type="submit" cargando={enviando}>
          Registrar estudio
        </Boton>
      </div>
    </form>
  )
}

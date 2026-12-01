import { Plus, Trash2 } from 'lucide-react'
import { useState } from 'react'
import MensajeError from './MensajeError'
import Boton from './ui/Boton'
import Campo from './ui/Campo'

const TIPOS_EVALUACION = [
  { valor: 'PARCIAL', nombre: 'Parcial' },
  { valor: 'FINAL', nombre: 'Final' },
  { valor: 'TP', nombre: 'TP' },
  { valor: 'ENTREGA', nombre: 'Entrega' },
]

const EVALUACION_VACIA = { tipo: 'PARCIAL', titulo: '', fecha: '', peso: '' }

// CU-02, flujo normal: alta de una materia con sus unidades y
// evaluaciones conocidas en un solo formulario.
export default function FormularioMateria({ onCrear, onCancelar }) {
  const [nombre, setNombre] = useState('')
  const [profesor, setProfesor] = useState('')
  const [dificultad, setDificultad] = useState('')
  const [periodo, setPeriodo] = useState('')
  const [unidades, setUnidades] = useState([{ nombre: '', orden: 1, horas: '' }])
  const [evaluaciones, setEvaluaciones] = useState([EVALUACION_VACIA])
  const [error, setError] = useState(null)
  const [enviando, setEnviando] = useState(false)

  function actualizarUnidad(indice, campo, valor) {
    setUnidades(unidades.map((u, i) => (i === indice ? { ...u, [campo]: valor } : u)))
  }

  function actualizarEvaluacion(indice, campo, valor) {
    setEvaluaciones(evaluaciones.map((e, i) => (i === indice ? { ...e, [campo]: valor } : e)))
  }

  function agregarUnidad() {
    setUnidades([...unidades, { nombre: '', orden: unidades.length + 1, horas: '' }])
  }

  function quitarUnidad(indice) {
    setUnidades(unidades.filter((_, i) => i !== indice))
  }

  function agregarEvaluacion() {
    setEvaluaciones([...evaluaciones, EVALUACION_VACIA])
  }

  function quitarEvaluacion(indice) {
    setEvaluaciones(evaluaciones.filter((_, i) => i !== indice))
  }

  async function manejarEnvio(evento) {
    evento.preventDefault()
    setError(null)
    setEnviando(true)
    try {
      await onCrear({
        nombre,
        profesor: profesor || null,
        dificultad: dificultad ? Number(dificultad) : null,
        periodo: periodo || null,
        unidades: unidades
          .filter((u) => u.nombre.trim() !== '')
          .map((u) => ({ nombre: u.nombre, orden: Number(u.orden), horasEstimadas: u.horas ? Number(u.horas) : null })),
        evaluaciones: evaluaciones
          .filter((e) => e.titulo.trim() !== '' && e.fecha !== '')
          .map((e) => ({ tipo: e.tipo, titulo: e.titulo, fecha: e.fecha, peso: e.peso ? Number(e.peso) : null })),
      })
    } catch (err) {
      setError(err)
      setEnviando(false)
    }
  }

  return (
    <form className="formulario" onSubmit={manejarEnvio}>
      <Campo etiqueta="Nombre">
        <input value={nombre} onChange={(e) => setNombre(e.target.value)} placeholder="Por ejemplo: Análisis Matemático" required />
      </Campo>
      <div className="campos-linea">
        <Campo etiqueta="Profesor (opcional)">
          <input value={profesor} onChange={(e) => setProfesor(e.target.value)} />
        </Campo>
        <Campo etiqueta="Período (opcional)">
          <input value={periodo} onChange={(e) => setPeriodo(e.target.value)} placeholder="2026-2C" />
        </Campo>
        <Campo etiqueta="Dificultad (1 a 5)">
          <input type="number" min="1" max="5" value={dificultad} onChange={(e) => setDificultad(e.target.value)} />
        </Campo>
      </div>

      <div className="pila-s">
        <h4>Unidades</h4>
        {unidades.map((unidad, indice) => (
          <div className="fila-dinamica" key={indice}>
            <input
              placeholder="Nombre de la unidad"
              aria-label={`Nombre de la unidad ${indice + 1}`}
              value={unidad.nombre}
              onChange={(e) => actualizarUnidad(indice, 'nombre', e.target.value)}
            />
            <input
              type="number"
              className="entrada-corta"
              aria-label={`Orden de la unidad ${indice + 1}`}
              title="Orden"
              value={unidad.orden}
              onChange={(e) => actualizarUnidad(indice, 'orden', e.target.value)}
            />
            <input
              type="number"
              className="entrada-corta"
              min="0.5"
              max="99.9"
              step="0.5"
              placeholder="Horas"
              aria-label={`Horas estimadas de la unidad ${indice + 1}`}
              title="Horas estimadas de estudio (opcional)"
              value={unidad.horas}
              onChange={(e) => actualizarUnidad(indice, 'horas', e.target.value)}
            />
            <Boton
              variante="fantasma"
              icono={Trash2}
              aria-label={`Quitar la unidad ${indice + 1}`}
              onClick={() => quitarUnidad(indice)}
            />
          </div>
        ))}
        <div>
          <Boton variante="secundario" tamano="s" icono={Plus} onClick={agregarUnidad}>
            Agregar unidad
          </Boton>
        </div>
        <small>Las horas estimadas son opcionales: sin dato, el plan calcula las horas según la dificultad.</small>
      </div>

      <div className="pila-s">
        <h4>Evaluaciones</h4>
        {evaluaciones.map((evaluacion, indice) => (
          <div className="fila-dinamica evaluacion" key={indice}>
            <select
              aria-label={`Tipo de la evaluación ${indice + 1}`}
              value={evaluacion.tipo}
              onChange={(e) => actualizarEvaluacion(indice, 'tipo', e.target.value)}
            >
              {TIPOS_EVALUACION.map((tipo) => (
                <option key={tipo.valor} value={tipo.valor}>
                  {tipo.nombre}
                </option>
              ))}
            </select>
            <input
              placeholder="Título"
              aria-label={`Título de la evaluación ${indice + 1}`}
              value={evaluacion.titulo}
              onChange={(e) => actualizarEvaluacion(indice, 'titulo', e.target.value)}
            />
            <input
              type="date"
              aria-label={`Fecha de la evaluación ${indice + 1}`}
              value={evaluacion.fecha}
              onChange={(e) => actualizarEvaluacion(indice, 'fecha', e.target.value)}
            />
            <input
              type="number"
              className="entrada-corta"
              placeholder="Peso"
              aria-label={`Peso de la evaluación ${indice + 1}`}
              value={evaluacion.peso}
              onChange={(e) => actualizarEvaluacion(indice, 'peso', e.target.value)}
            />
            <Boton
              variante="fantasma"
              icono={Trash2}
              aria-label={`Quitar la evaluación ${indice + 1}`}
              onClick={() => quitarEvaluacion(indice)}
            />
          </div>
        ))}
        <div>
          <Boton variante="secundario" tamano="s" icono={Plus} onClick={agregarEvaluacion}>
            Agregar evaluación
          </Boton>
        </div>
        <small>El peso es la importancia relativa de la evaluación (por ejemplo, de 1 a 10); se usa para priorizar.</small>
      </div>

      <MensajeError error={error} />
      <div className="dialogo-acciones">
        {onCancelar && (
          <Boton variante="fantasma" onClick={onCancelar}>
            Cancelar
          </Boton>
        )}
        <Boton type="submit" cargando={enviando}>
          {enviando ? 'Guardando...' : 'Guardar materia'}
        </Boton>
      </div>
    </form>
  )
}

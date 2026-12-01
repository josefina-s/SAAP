import { Archive, ArrowLeft, CalendarClock, CalendarDays, CheckCircle2, ListChecks, Pencil, Plus, Trash2 } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { toast } from 'sonner'
import { listarMateriales } from '../api/materiales'
import { obtenerPlanActivo } from '../api/planes'
import {
  actualizarHorasUnidad,
  actualizarProgresoUnidad,
  agregarEvaluacion,
  agregarUnidad,
  archivarMateria,
  cambiarFechaEvaluacion,
  eliminarEvaluacion,
  eliminarMateria,
  eliminarUnidad,
  obtenerMateria,
  registrarNotaEvaluacion,
  registrarNotaFinal,
} from '../api/materias'
import EtiquetaEstadoMateria from '../components/EtiquetaEstadoMateria'
import MensajeError from '../components/MensajeError'
import PanelMaterial from '../components/PanelMaterial'
import Boton from '../components/ui/Boton'
import Aviso from '../components/ui/Aviso'
import Campo from '../components/ui/Campo'
import Dialogo from '../components/ui/Dialogo'
import Esqueleto from '../components/ui/Esqueleto'
import Etiqueta from '../components/ui/Etiqueta'
import InsigniaMateria from '../components/ui/InsigniaMateria'
import Progreso from '../components/ui/Progreso'
import Tarjeta from '../components/ui/Tarjeta'
import { claseMateria } from '../utils/colores'
import { diasHasta, fechaCorta, textoDias } from '../utils/fechas'

const TIPOS = { PARCIAL: 'Parcial', FINAL: 'Final', TP: 'TP', ENTREGA: 'Entrega' }
const EVALUACION_NUEVA = { tipo: 'PARCIAL', titulo: '', fecha: '', peso: '' }

// Resúmenes que se ven aunque la tarjeta esté plegada.
function resumenUnidades(unidades) {
  if (unidades.length === 0) return 'Sin unidades cargadas'
  const promedio = Math.round(unidades.reduce((suma, u) => suma + u.progreso, 0) / unidades.length)
  return `${unidades.length} ${unidades.length === 1 ? 'unidad' : 'unidades'} · avance promedio ${promedio}%`
}

function resumenEvaluaciones(evaluaciones) {
  if (evaluaciones.length === 0) return 'Sin evaluaciones cargadas'
  const cantidad = `${evaluaciones.length} ${evaluaciones.length === 1 ? 'evaluación' : 'evaluaciones'}`
  const proxima = evaluaciones
    .filter((e) => e.nota == null && diasHasta(e.fecha) >= 0)
    .sort((a, b) => a.fecha.localeCompare(b.fecha))[0]
  return proxima ? `${cantidad} · próxima: ${proxima.titulo} (${textoDias(diasHasta(proxima.fecha))})` : cantidad
}

// Una unidad con su barra de progreso. El lápiz abre la edición: un deslizador para
// cambiar el avance (0 a 100; ese dato lo usan el plan y el dashboard), las horas
// estimadas de estudio (opcional; el plan las usa en lugar de las horas base) y el
// botón para eliminar la unidad.
function FilaUnidad({ unidad, onGuardar, onEliminar }) {
  const [editando, setEditando] = useState(false)
  const [valor, setValor] = useState(unidad.progreso)
  const [horas, setHoras] = useState(unidad.horasEstimadas ?? '')

  async function guardar() {
    await onGuardar(unidad.id, valor, horas === '' ? null : Number(horas))
    setEditando(false)
  }

  return (
    <li className="pila-s">
      <div className="fila-separada">
        <span>
          {unidad.orden}. {unidad.nombre}
        </span>
        <span className="fila">
          {unidad.horasEstimadas != null && <small className="texto-suave">{unidad.horasEstimadas} h estimadas</small>}
          <small className="numero">{unidad.progreso}%</small>
          {!editando && (
            <Boton
              variante="fantasma"
              tamano="s"
              icono={Pencil}
              aria-label={`Actualizar el progreso de ${unidad.nombre}`}
              onClick={() => {
                setValor(unidad.progreso)
                setHoras(unidad.horasEstimadas ?? '')
                setEditando(true)
              }}
            />
          )}
        </span>
      </div>
      {editando ? (
        <div className="editar-progreso">
          <input
            type="range"
            min="0"
            max="100"
            step="5"
            value={valor}
            aria-label={`Progreso de ${unidad.nombre}`}
            onChange={(e) => setValor(Number(e.target.value))}
          />
          <strong className="numero">{valor}%</strong>
          <label className="horas-unidad">
            <small>Horas estimadas</small>
            <input
              type="number"
              min="0.5"
              max="99.9"
              step="0.5"
              placeholder="opcional"
              value={horas}
              aria-label={`Horas estimadas de ${unidad.nombre}`}
              onChange={(e) => setHoras(e.target.value)}
            />
          </label>
          <Boton tamano="s" onClick={guardar}>
            Guardar
          </Boton>
          <Boton variante="fantasma" tamano="s" onClick={() => setEditando(false)}>
            Cancelar
          </Boton>
          <Boton variante="peligro" tamano="s" icono={Trash2} onClick={() => onEliminar(unidad)}>
            Eliminar unidad
          </Boton>
        </div>
      ) : (
        <Progreso valor={unidad.progreso} color="var(--mc)" etiqueta={`Progreso de ${unidad.nombre}`} />
      )}
    </li>
  )
}

// CU-02: detalle de una materia, con sus unidades y evaluaciones, y las
// acciones de archivado y cierre (registro de nota final).
export default function MateriaDetallePage() {
  const { id } = useParams()
  const navegar = useNavigate()

  const [materia, setMateria] = useState(null)
  const [error, setError] = useState(null)
  const [notaFinal, setNotaFinal] = useState('')
  const [estadoFinal, setEstadoFinal] = useState('APROBADA')
  const [confirmandoBorrado, setConfirmandoBorrado] = useState(false)
  const [evaluacionEditada, setEvaluacionEditada] = useState(null)
  const [notaEvaluacion, setNotaEvaluacion] = useState('')
  // Evaluación a la que se le está cambiando la fecha, y la fecha elegida
  const [evaluacionFecha, setEvaluacionFecha] = useState(null)
  const [fechaNueva, setFechaNueva] = useState('')
  const [evaluacionABorrar, setEvaluacionABorrar] = useState(null)
  // Unidades y evaluaciones arrancan plegadas para no ocupar lugar; el título resume lo que hay adentro.
  const [unidadesAbiertas, setUnidadesAbiertas] = useState(false)
  const [evaluacionesAbiertas, setEvaluacionesAbiertas] = useState(false)
  const [agregandoEvaluacion, setAgregandoEvaluacion] = useState(false)
  const [evaluacionNueva, setEvaluacionNueva] = useState(EVALUACION_NUEVA)
  const [agregandoUnidad, setAgregandoUnidad] = useState(false)
  const [nombreUnidad, setNombreUnidad] = useState('')
  const [horasUnidad, setHorasUnidad] = useState('')
  // La unidad que se está por eliminar y cuántos materiales tiene asociados: { unidad, materiales }
  const [unidadAEliminar, setUnidadAEliminar] = useState(null)

  const cargarMateria = useCallback(() => {
    obtenerMateria(id).then(setMateria).catch(setError)
  }, [id])

  useEffect(() => {
    cargarMateria()
  }, [cargarMateria])

  async function manejarArchivar() {
    try {
      await archivarMateria(id)
      toast.success('Materia archivada')
      cargarMateria()
    } catch (err) {
      setError(err)
    }
  }

  async function manejarEliminar() {
    try {
      await eliminarMateria(id)
      toast.success('Materia eliminada')
      navegar('/materias')
    } catch (err) {
      setConfirmandoBorrado(false)
      setError(err)
    }
  }

  // Guarda el progreso y las horas estimadas; solo llama al backend por lo que cambió.
  async function manejarProgresoUnidad(unidadId, progreso, horasEstimadas) {
    try {
      const unidad = materia.unidades.find((u) => u.id === unidadId)
      let actualizada = materia
      let mensaje = 'Progreso actualizado'
      if (progreso !== unidad.progreso) {
        actualizada = await actualizarProgresoUnidad(id, unidadId, progreso)
      }
      if (horasEstimadas !== (unidad.horasEstimadas ?? null)) {
        actualizada = await actualizarHorasUnidad(id, unidadId, horasEstimadas)
        if (progreso === unidad.progreso) mensaje = 'Horas estimadas actualizadas'
      }
      setMateria(actualizada)
      toast.success(mensaje)
    } catch (err) {
      setError(err)
    }
  }

  async function manejarAgregarUnidad(evento) {
    evento.preventDefault()
    try {
      setMateria(await agregarUnidad(id, nombreUnidad.trim(), horasUnidad === '' ? null : Number(horasUnidad)))
      toast.success('Unidad agregada')
      setNombreUnidad('')
      setHorasUnidad('')
      setAgregandoUnidad(false)
    } catch (err) {
      setError(err)
    }
  }

  async function manejarAgregarEvaluacion(evento) {
    evento.preventDefault()
    try {
      setMateria(await agregarEvaluacion(id, {
        tipo: evaluacionNueva.tipo,
        titulo: evaluacionNueva.titulo.trim(),
        fecha: evaluacionNueva.fecha,
        peso: evaluacionNueva.peso === '' ? null : Number(evaluacionNueva.peso),
      }))
      setAgregandoEvaluacion(false)
      setEvaluacionesAbiertas(true)
      setEvaluacionNueva(EVALUACION_NUEVA)
      avisarYOfrecerReplanificar('Evaluación agregada')
    } catch (err) {
      setAgregandoEvaluacion(false)
      setError(err)
    }
  }

  // Antes de eliminar se cuenta el material de la unidad, para avisar qué se va a borrar con ella.
  async function pedirEliminarUnidad(unidad) {
    try {
      const materiales = await listarMateriales({ materiaId: id, unidadId: unidad.id })
      setUnidadAEliminar({ unidad, materiales: materiales.length })
    } catch (err) {
      setError(err)
    }
  }

  async function manejarEliminarUnidad() {
    const { unidad } = unidadAEliminar
    setUnidadAEliminar(null)
    try {
      setMateria(await eliminarUnidad(id, unidad.id))
      toast.success('Unidad eliminada')
    } catch (err) {
      setError(err)
    }
  }

  // Cambiar o borrar una evaluación deja el plan desactualizado (se armó con la fecha anterior):
  // si hay un plan activo, el aviso trae un botón para recalcularlo.
  async function avisarYOfrecerReplanificar(mensaje) {
    let hayPlan = false
    try {
      await obtenerPlanActivo()
      hayPlan = true
    } catch {
      // sin plan activo no hay nada para recalcular
    }
    if (!hayPlan) {
      toast.success(mensaje)
      return
    }
    toast.success(mensaje, {
      description: 'Tu plan puede haber quedado desactualizado.',
      duration: 12000,
      action: { label: 'Recalcular plan', onClick: () => navegar('/plan', { state: { recalcular: true } }) },
    })
  }

  function abrirFechaEvaluacion(evaluacion) {
    setFechaNueva(evaluacion.fecha)
    setEvaluacionFecha(evaluacion)
  }

  async function manejarFechaEvaluacion(evento) {
    evento.preventDefault()
    try {
      setMateria(await cambiarFechaEvaluacion(id, evaluacionFecha.id, fechaNueva))
      setEvaluacionFecha(null)
      avisarYOfrecerReplanificar('Fecha actualizada')
    } catch (err) {
      setEvaluacionFecha(null)
      setError(err)
    }
  }

  async function manejarEliminarEvaluacion() {
    const evaluacion = evaluacionABorrar
    setEvaluacionABorrar(null)
    try {
      setMateria(await eliminarEvaluacion(id, evaluacion.id))
      avisarYOfrecerReplanificar('Evaluación eliminada')
    } catch (err) {
      setError(err)
    }
  }

  function abrirNotaEvaluacion(evaluacion) {
    setNotaEvaluacion(evaluacion.nota == null ? '' : String(evaluacion.nota))
    setEvaluacionEditada(evaluacion)
  }

  async function manejarNotaEvaluacion(evento) {
    evento.preventDefault()
    try {
      setMateria(await registrarNotaEvaluacion(id, evaluacionEditada.id, Number(notaEvaluacion)))
      toast.success('Nota registrada')
      setEvaluacionEditada(null)
    } catch (err) {
      setError(err)
    }
  }

  async function manejarNotaFinal(evento) {
    evento.preventDefault()
    try {
      await registrarNotaFinal(id, { notaFinal: Number(notaFinal), estado: estadoFinal })
      toast.success('Nota final registrada')
      setNotaFinal('')
      cargarMateria()
    } catch (err) {
      setError(err)
    }
  }

  const volver = (
    <div>
      <Boton to="/materias" variante="fantasma" icono={ArrowLeft} className="volver">
        Materias
      </Boton>
    </div>
  )

  if (error && !materia) {
    return (
      <div className="pagina">
        {volver}
        <MensajeError error={error} />
      </div>
    )
  }

  if (!materia) {
    return (
      <div className="pagina">
        {volver}
        <Esqueleto alto={90} />
        <div className="rejilla-2">
          <Esqueleto alto={200} />
          <Esqueleto alto={200} />
        </div>
      </div>
    )
  }

  return (
    <div className={`pagina ${claseMateria(materia.id)}`}>
      {volver}

      <header className="pagina-encabezado">
        <div className="materia-cabecera grande">
          <InsigniaMateria materia={materia} />
          <div>
            <h1>{materia.nombre}</h1>
            <div className="fila">
              <EtiquetaEstadoMateria materia={materia} />
              {materia.periodo && <Etiqueta>{materia.periodo}</Etiqueta>}
              {materia.dificultad && <Etiqueta>Dificultad {materia.dificultad}/5</Etiqueta>}
              {materia.notaFinal != null && <Etiqueta tono="primario">Nota final: {materia.notaFinal}</Etiqueta>}
            </div>
            <p className="texto-suave">Profesor: {materia.profesor || '—'}</p>
          </div>
        </div>
        <div className="pagina-acciones">
          {!materia.archivada && (
            <Boton variante="secundario" icono={Archive} onClick={manejarArchivar}>
              Archivar
            </Boton>
          )}
          <Boton variante="peligro" icono={Trash2} onClick={() => setConfirmandoBorrado(true)}>
            Eliminar materia
          </Boton>
        </div>
      </header>

      <MensajeError error={error} />

      <div className="rejilla-2">
        <Tarjeta
          titulo="Unidades"
          icono={ListChecks}
          descripcion={resumenUnidades(materia.unidades)}
          abierta={unidadesAbiertas}
          onAlternar={() => setUnidadesAbiertas(!unidadesAbiertas)}
          acciones={
            !agregandoUnidad && (
              <Boton
                variante="secundario"
                tamano="s"
                icono={Plus}
                onClick={() => {
                  setUnidadesAbiertas(true)
                  setAgregandoUnidad(true)
                }}
              >
                Agregar unidad
              </Boton>
            )
          }
        >
          {agregandoUnidad && (
            <form className="campos-linea" onSubmit={manejarAgregarUnidad}>
              <Campo etiqueta="Nombre de la unidad">
                <input
                  value={nombreUnidad}
                  onChange={(e) => setNombreUnidad(e.target.value)}
                  maxLength={150}
                  placeholder="Por ejemplo: Termodinámica"
                  autoFocus
                  required
                />
              </Campo>
              <Campo etiqueta="Horas estimadas (opcional)">
                <input
                  type="number"
                  min="0.5"
                  max="99.9"
                  step="0.5"
                  value={horasUnidad}
                  onChange={(e) => setHorasUnidad(e.target.value)}
                />
              </Campo>
              <div className="fila">
                <Boton type="submit" disabled={!nombreUnidad.trim()}>
                  Agregar
                </Boton>
                <Boton
                  variante="fantasma"
                  onClick={() => {
                    setAgregandoUnidad(false)
                    setNombreUnidad('')
                    setHorasUnidad('')
                  }}
                >
                  Cancelar
                </Boton>
              </div>
            </form>
          )}
          {materia.unidades.length === 0 ? (
            !agregandoUnidad && <p className="texto-suave">Sin unidades cargadas.</p>
          ) : (
            <ul className="pila">
              {materia.unidades.map((unidad) => (
                <FilaUnidad
                  key={`${unidad.id}-${unidad.progreso}-${unidad.horasEstimadas}`}
                  unidad={unidad}
                  onGuardar={manejarProgresoUnidad}
                  onEliminar={pedirEliminarUnidad}
                />
              ))}
            </ul>
          )}
        </Tarjeta>

        <Tarjeta
          titulo="Evaluaciones"
          icono={CalendarDays}
          descripcion={resumenEvaluaciones(materia.evaluaciones)}
          abierta={evaluacionesAbiertas}
          onAlternar={() => setEvaluacionesAbiertas(!evaluacionesAbiertas)}
          acciones={
            <Boton variante="secundario" tamano="s" icono={Plus} onClick={() => setAgregandoEvaluacion(true)}>
              Agregar evaluación
            </Boton>
          }
        >
          {materia.evaluaciones.length === 0 ? (
            <p className="texto-suave">Sin evaluaciones cargadas.</p>
          ) : (
            <ul className="lista-evaluaciones">
              {materia.evaluaciones.map((evaluacion) => {
                const dias = diasHasta(evaluacion.fecha)
                return (
                  <li key={evaluacion.id}>
                    <span className="punto-materia" />
                    <div>
                      <strong>{evaluacion.titulo}</strong>
                      <small>
                        {TIPOS[evaluacion.tipo] || evaluacion.tipo} · {fechaCorta(evaluacion.fecha)}
                        {evaluacion.peso != null && ` · peso ${evaluacion.peso}`}
                      </small>
                    </div>
                    {evaluacion.nota != null ? (
                      <Etiqueta tono="exito">Nota: {evaluacion.nota}</Etiqueta>
                    ) : (
                      <Etiqueta tono={dias < 0 ? 'neutro' : dias <= 3 ? 'peligro' : dias <= 7 ? 'aviso' : 'neutro'}>
                        {textoDias(dias)}
                      </Etiqueta>
                    )}
                    <span className="acciones-fila">
                      <Boton
                        variante="fantasma"
                        tamano="s"
                        icono={Pencil}
                        aria-label={`${evaluacion.nota == null ? 'Cargar' : 'Cambiar'} la nota de ${evaluacion.titulo}`}
                        onClick={() => abrirNotaEvaluacion(evaluacion)}
                      />
                      <Boton
                        variante="fantasma"
                        tamano="s"
                        icono={CalendarClock}
                        aria-label={`Cambiar la fecha de ${evaluacion.titulo}`}
                        onClick={() => abrirFechaEvaluacion(evaluacion)}
                      />
                      <Boton
                        variante="fantasma"
                        tamano="s"
                        icono={Trash2}
                        aria-label={`Eliminar ${evaluacion.titulo}`}
                        onClick={() => setEvaluacionABorrar(evaluacion)}
                      />
                    </span>
                  </li>
                )
              })}
            </ul>
          )}
        </Tarjeta>
      </div>

      <PanelMaterial key={materia.unidades.map((u) => u.id).join('-')} materias={[materia]} materiaFija={materia} />

      <Tarjeta
        titulo="Cerrar materia"
        icono={CheckCircle2}
        descripcion="Registrá la nota final y si la aprobaste. La materia deja de planificarse."
      >
        <form onSubmit={manejarNotaFinal} className="campos-linea">
          <Campo etiqueta="Nota final">
            <input
              type="number"
              step="0.01"
              min="0"
              max="10"
              value={notaFinal}
              onChange={(e) => setNotaFinal(e.target.value)}
              required
            />
          </Campo>
          <Campo etiqueta="Resultado">
            <select value={estadoFinal} onChange={(e) => setEstadoFinal(e.target.value)}>
              <option value="APROBADA">Aprobada</option>
              <option value="DESAPROBADA">Desaprobada</option>
            </select>
          </Campo>
          <div>
            <Boton type="submit">Registrar nota final</Boton>
          </div>
        </form>
      </Tarjeta>

      <Dialogo
        abierto={unidadAEliminar !== null}
        onCambiar={(abierto) => !abierto && setUnidadAEliminar(null)}
        titulo="¿Eliminar esta unidad?"
        descripcion={unidadAEliminar ? `Se va a eliminar la unidad «${unidadAEliminar.unidad.nombre}».` : ''}
      >
        {unidadAEliminar && (
          <div className="formulario">
            {unidadAEliminar.materiales > 0 && (
              <Aviso tono="aviso" titulo="La unidad tiene material asociado">
                <p>
                  Se va a eliminar la unidad y su material asociado:{' '}
                  <strong>
                    {unidadAEliminar.materiales === 1 ? '1 material' : `${unidadAEliminar.materiales} materiales`}
                  </strong>{' '}
                  (los archivos también se borran del disco).
                </p>
              </Aviso>
            )}
            <p className="texto-suave">
              Las sesiones pendientes del plan para esta unidad también se quitan; podés recalcular tu plan desde la
              pantalla Plan. Esta acción no se puede deshacer.
            </p>
            <div className="fila">
              <Boton variante="peligro" icono={Trash2} onClick={manejarEliminarUnidad}>
                {unidadAEliminar.materiales > 0 ? 'Eliminar unidad y material' : 'Eliminar unidad'}
              </Boton>
              <Boton variante="fantasma" onClick={() => setUnidadAEliminar(null)}>
                Cancelar
              </Boton>
            </div>
          </div>
        )}
      </Dialogo>

      <Dialogo
        abierto={agregandoEvaluacion}
        onCambiar={(abierto) => !abierto && setAgregandoEvaluacion(false)}
        titulo="Agregar una evaluación"
        descripcion="Un parcial, un final, un TP o una entrega. Después de agregarla conviene recalcular el plan."
        ancho={460}
      >
        <form onSubmit={manejarAgregarEvaluacion} className="formulario">
          <Campo etiqueta="Tipo">
            <select value={evaluacionNueva.tipo} onChange={(e) => setEvaluacionNueva({ ...evaluacionNueva, tipo: e.target.value })}>
              {Object.entries(TIPOS).map(([valor, nombre]) => (
                <option key={valor} value={valor}>
                  {nombre}
                </option>
              ))}
            </select>
          </Campo>
          <Campo etiqueta="Título">
            <input
              value={evaluacionNueva.titulo}
              onChange={(e) => setEvaluacionNueva({ ...evaluacionNueva, titulo: e.target.value })}
              maxLength={150}
              placeholder="Por ejemplo: Segundo parcial"
              required
            />
          </Campo>
          <Campo etiqueta="Fecha">
            <input
              type="date"
              value={evaluacionNueva.fecha}
              onChange={(e) => setEvaluacionNueva({ ...evaluacionNueva, fecha: e.target.value })}
              required
            />
          </Campo>
          <Campo etiqueta="Peso (opcional)" ayuda="Importancia relativa, de 1 a 10; se usa para priorizar.">
            <input
              type="number"
              min="1"
              max="10"
              step="1"
              value={evaluacionNueva.peso}
              onChange={(e) => setEvaluacionNueva({ ...evaluacionNueva, peso: e.target.value })}
            />
          </Campo>
          <div className="dialogo-acciones">
            <Boton variante="fantasma" onClick={() => setAgregandoEvaluacion(false)}>
              Cancelar
            </Boton>
            <Boton type="submit" disabled={!evaluacionNueva.titulo.trim() || !evaluacionNueva.fecha}>
              Agregar evaluación
            </Boton>
          </div>
        </form>
      </Dialogo>

      <Dialogo
        abierto={evaluacionFecha !== null}
        onCambiar={(abierto) => !abierto && setEvaluacionFecha(null)}
        titulo={evaluacionFecha ? `Fecha de «${evaluacionFecha.titulo}»` : 'Fecha'}
        descripcion="Por ejemplo, si la cátedra corrió el parcial. Después de cambiarla conviene recalcular el plan."
        ancho={420}
      >
        <form onSubmit={manejarFechaEvaluacion} className="formulario">
          <Campo etiqueta="Nueva fecha">
            <input type="date" value={fechaNueva} onChange={(e) => setFechaNueva(e.target.value)} required />
          </Campo>
          <div className="dialogo-acciones">
            <Boton variante="fantasma" onClick={() => setEvaluacionFecha(null)}>
              Cancelar
            </Boton>
            <Boton type="submit" disabled={!fechaNueva || (evaluacionFecha && fechaNueva === evaluacionFecha.fecha)}>
              Guardar fecha
            </Boton>
          </div>
        </form>
      </Dialogo>

      <Dialogo
        abierto={evaluacionABorrar !== null}
        onCambiar={(abierto) => !abierto && setEvaluacionABorrar(null)}
        titulo="¿Eliminar esta evaluación?"
        descripcion={evaluacionABorrar ? `Se va a eliminar «${evaluacionABorrar.titulo}».` : ''}
        ancho={460}
      >
        {evaluacionABorrar && (
          <div className="formulario">
            {evaluacionABorrar.nota != null && (
              <Aviso tono="aviso" titulo="Tiene una nota cargada">
                <p>Al eliminarla se pierde la nota ({evaluacionABorrar.nota}) y deja de contar en tus estadísticas.</p>
              </Aviso>
            )}
            <p className="texto-suave">
              Las sesiones pendientes del plan para prepararla también se quitan; después podés recalcular tu plan. Esta
              acción no se puede deshacer.
            </p>
            <div className="fila">
              <Boton variante="peligro" icono={Trash2} onClick={manejarEliminarEvaluacion}>
                Eliminar evaluación
              </Boton>
              <Boton variante="fantasma" onClick={() => setEvaluacionABorrar(null)}>
                Cancelar
              </Boton>
            </div>
          </div>
        )}
      </Dialogo>

      <Dialogo
        abierto={evaluacionEditada !== null}
        onCambiar={(abierto) => !abierto && setEvaluacionEditada(null)}
        titulo={evaluacionEditada ? `Nota de «${evaluacionEditada.titulo}»` : 'Nota'}
        descripcion="Con la nota cargada, la evaluación se considera rendida: deja de planificarse y entra en tus estadísticas."
        ancho={420}
      >
        <form onSubmit={manejarNotaEvaluacion} className="formulario">
          <Campo etiqueta="Nota (de 0 a 10)">
            <input
              type="number"
              step="0.1"
              min="0"
              max="10"
              value={notaEvaluacion}
              onChange={(e) => setNotaEvaluacion(e.target.value)}
              required
            />
          </Campo>
          <div className="dialogo-acciones">
            <Boton variante="fantasma" onClick={() => setEvaluacionEditada(null)}>
              Cancelar
            </Boton>
            <Boton type="submit">Guardar nota</Boton>
          </div>
        </form>
      </Dialogo>

      <Dialogo
        abierto={confirmandoBorrado}
        onCambiar={setConfirmandoBorrado}
        titulo="¿Eliminar esta materia?"
        descripcion="Se borran también sus unidades y evaluaciones. Si solo querés dejar de verla, archivala en su lugar."
        ancho={440}
      >
        <div className="dialogo-acciones">
          <Boton variante="fantasma" onClick={() => setConfirmandoBorrado(false)}>
            Cancelar
          </Boton>
          <Boton variante="peligro" icono={Trash2} onClick={manejarEliminar}>
            Sí, eliminar
          </Boton>
        </div>
      </Dialogo>
    </div>
  )
}

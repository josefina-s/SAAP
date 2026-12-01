import { History, NotebookPen, Timer, Undo2 } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { toast } from 'sonner'
import { listarMaterias } from '../api/materias'
import { enviarEvento, obtenerPlanActivo } from '../api/planes'
import {
  finalizarSesion,
  listarSesiones,
  obtenerSesionEnCurso,
  pausarSesion,
  reanudarSesion,
  retomarSesion,
} from '../api/sesiones'
import CronometroSesion from '../components/CronometroSesion'
import FormularioInicioSesion from '../components/FormularioInicioSesion'
import FormularioManual from '../components/FormularioManual'
import FormularioValoracion from '../components/FormularioValoracion'
import HistorialSesiones from '../components/HistorialSesiones'
import MensajeError from '../components/MensajeError'
import Aviso from '../components/ui/Aviso'
import Boton from '../components/ui/Boton'
import Campo from '../components/ui/Campo'
import Dialogo from '../components/ui/Dialogo'
import EncabezadoPagina from '../components/ui/EncabezadoPagina'
import Esqueleto from '../components/ui/Esqueleto'
import Tarjeta from '../components/ui/Tarjeta'
import { borrarConfigPomodoro, leerConfigPomodoro } from '../utils/estudio'

// CU-07: sesiones de estudio. Según el estado muestra el formulario para
// iniciar, el cronómetro de la sesión en curso o la valoración de la que
// se acaba de cerrar; debajo, el historial. El registro manual está en un diálogo.
export default function EstudioPage() {
  const location = useLocation()
  const navegar = useNavigate()
  // Si se llegó desde el calendario del plan con «Estudiar», viene la actividad elegida.
  const actividadInicial = location.state?.actividadId ?? null

  const [materias, setMaterias] = useState([])
  const [actividades, setActividades] = useState([])
  const [enCurso, setEnCurso] = useState(null)
  const [cerrada, setCerrada] = useState(null)
  const [historial, setHistorial] = useState([])
  const [filtroMateria, setFiltroMateria] = useState('')
  const [cargando, setCargando] = useState(true)
  const [ocupado, setOcupado] = useState(false)
  const [error, setError] = useState(null)
  const [manualAbierto, setManualAbierto] = useState(false)

  // Materias, actividades pendientes del plan vigente y sesión abierta (si hay).
  const cargarContexto = useCallback(async () => {
    try {
      const planActivo = await obtenerPlanActivo().catch((err) => {
        if (err.codigo === 'PLAN_NO_ENCONTRADO') return null
        throw err
      })
      const [listaMaterias, abierta] = await Promise.all([listarMaterias(false), obtenerSesionEnCurso()])
      setMaterias(listaMaterias)
      setActividades(planActivo ? planActivo.actividades.filter((a) => a.estado === 'PENDIENTE') : [])
      setEnCurso(abierta)
    } catch (err) {
      setError(err)
    } finally {
      setCargando(false)
    }
  }, [])

  const cargarHistorial = useCallback(async (materiaId) => {
    try {
      setHistorial(await listarSesiones(materiaId))
    } catch (err) {
      setError(err)
    }
  }, [])

  useEffect(() => {
    cargarContexto()
  }, [cargarContexto])

  useEffect(() => {
    cargarHistorial(filtroMateria)
  }, [cargarHistorial, filtroMateria])

  async function ejecutar(accion) {
    setError(null)
    setOcupado(true)
    try {
      await accion()
    } catch (err) {
      setError(err)
    } finally {
      setOcupado(false)
    }
  }

  function cerrarSesion(interrumpida) {
    ejecutar(async () => {
      const config = leerConfigPomodoro(enCurso.id)
      const resultado = await finalizarSesion(enCurso.id, {
        interrumpida,
        // los descansos del pomodoro no cuentan como estudio
        pomodoroTrabajoMinutos: enCurso.modo === 'POMODORO' ? config.trabajo : null,
        pomodoroDescansoMinutos: enCurso.modo === 'POMODORO' ? config.descanso : null,
      })
      // Si se interrumpió, se conserva la configuración: la sesión se puede retomar.
      if (!interrumpida) borrarConfigPomodoro(enCurso.id)
      setEnCurso(null)
      setCerrada(resultado)
      await cargarHistorial(filtroMateria)
      await cargarContexto()
    })
  }

  function pausar() {
    ejecutar(async () => setEnCurso(await pausarSesion(enCurso.id)))
  }

  function reanudar() {
    ejecutar(async () => setEnCurso(await reanudarSesion(enCurso.id)))
  }

  // Deshace una interrupción: la sesión vuelve a estar en curso con el tiempo que ya tenía.
  function retomar(sesionId) {
    ejecutar(async () => {
      const retomada = await retomarSesion(sesionId)
      setCerrada(null)
      setEnCurso(retomada)
      await cargarHistorial(filtroMateria)
    })
  }

  function terminarValoracion(guardada) {
    setCerrada(null)
    if (guardada) toast.success('¡Sesión registrada!')
    cargarHistorial(filtroMateria)
  }

  // Una sesión planificada que se interrumpió puede disparar la
  // replanificación (CU-04): se informa el evento y se muestra la propuesta en el plan.
  function replanificar() {
    ejecutar(async () => {
      const propuesta = await enviarEvento({ tipo: 'SESION_NO_CUMPLIDA', actividadId: cerrada.actividadId })
      navegar('/plan', { state: { replan: propuesta } })
    })
  }

  function manejarManualRegistrado() {
    setManualAbierto(false)
    toast.success('Estudio registrado')
    cargarHistorial(filtroMateria)
    cargarContexto() // si se registró una actividad del plan, ya no está pendiente
  }

  return (
    <div className="pagina">
      <EncabezadoPagina
        titulo="Estudio"
        subtitulo="Estudiá con cronómetro o pomodoro y registrá cómo te fue."
        acciones={
          <Boton variante="secundario" icono={NotebookPen} onClick={() => setManualAbierto(true)}>
            Registrar estudio externo
          </Boton>
        }
      />

      <MensajeError error={error} />
      {cargando && <Esqueleto alto={260} />}

      {!cargando && enCurso && (
        <CronometroSesion
          key={enCurso.id}
          sesion={enCurso}
          deshabilitado={ocupado}
          onFinalizar={() => cerrarSesion(false)}
          onInterrumpir={() => cerrarSesion(true)}
          onPausar={pausar}
          onReanudar={reanudar}
        />
      )}

      {!cargando && !enCurso && cerrada && (
        <Tarjeta>
          <div className="pila">
            {cerrada.sePuedeRetomar && (
              <Aviso tono="info" titulo="¿Interrumpiste sin querer?">
                <p>Podés retomar la sesión: sigue con el tiempo que ya llevabas, sin contar lo que estuvo parada.</p>
                <div>
                  <Boton variante="secundario" tamano="s" icono={Undo2} cargando={ocupado} onClick={() => retomar(cerrada.id)}>
                    Retomar la sesión
                  </Boton>
                </div>
              </Aviso>
            )}
            <FormularioValoracion key={cerrada.id} sesion={cerrada} onTerminado={terminarValoracion} />
            {cerrada.estado === 'INTERRUMPIDA' && cerrada.actividadId && (
              <Aviso tono="aviso" titulo="Interrumpiste una sesión de tu plan: la actividad sigue pendiente.">
                <p>Si no vas a poder retomarla, podés replanificar.</p>
                <div>
                  <Boton variante="secundario" tamano="s" cargando={ocupado} onClick={replanificar}>
                    Replanificar mi plan
                  </Boton>
                </div>
              </Aviso>
            )}
          </div>
        </Tarjeta>
      )}

      {!cargando && !enCurso && !cerrada && (
        <Tarjeta titulo="Iniciar una sesión" icono={Timer}>
          <FormularioInicioSesion
            materias={materias}
            actividades={actividades}
            actividadInicial={actividadInicial}
            onIniciada={setEnCurso}
          />
        </Tarjeta>
      )}

      <Tarjeta
        titulo="Historial de sesiones"
        icono={History}
        acciones={
          <Campo etiqueta="" className="filtro-historial">
            <select aria-label="Filtrar por materia" value={filtroMateria} onChange={(e) => setFiltroMateria(e.target.value)}>
              <option value="">Todas las materias</option>
              {materias.map((materia) => (
                <option key={materia.id} value={materia.id}>
                  {materia.nombre}
                </option>
              ))}
            </select>
          </Campo>
        }
      >
        <HistorialSesiones sesiones={historial} onRetomar={enCurso || ocupado ? null : retomar} />
      </Tarjeta>

      <Dialogo
        abierto={manualAbierto}
        onCambiar={setManualAbierto}
        titulo="Registrar estudio externo"
        descripcion="Para estudio que hiciste sin el cronómetro (una clase, estudio en otro lado)."
        ancho={560}
      >
        <FormularioManual
          materias={materias}
          actividades={actividades}
          onRegistrada={manejarManualRegistrado}
          onCancelar={() => setManualAbierto(false)}
        />
      </Dialogo>
    </div>
  )
}

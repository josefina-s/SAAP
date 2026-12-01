import { ArrowLeft, CalendarPlus, Check, RefreshCw, Trash2, TrendingUp, X } from 'lucide-react'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { toast } from 'sonner'
import { listarMaterias } from '../api/materias'
import { actualizarPlan, confirmarPlan, eliminarPlan, enviarEvento, generarPlan, obtenerPlanActivo, obtenerReplanificaciones } from '../api/planes'
import AsistentePlan, { PasosPlan } from '../components/AsistentePlan'
import CalendarioPlan from '../components/CalendarioPlan'
import { AvisosDelPlan, InformeViabilidad, MetasSemanales } from '../components/InformeViabilidad'
import MensajeError from '../components/MensajeError'
import AvisoReplanificacionAutomatica from '../components/AvisoReplanificacionAutomatica'
import Aviso from '../components/ui/Aviso'
import Boton from '../components/ui/Boton'
import Dialogo from '../components/ui/Dialogo'
import EstadoVacio from '../components/ui/EstadoVacio'
import EncabezadoPagina from '../components/ui/EncabezadoPagina'
import Esqueleto from '../components/ui/Esqueleto'
import Tarjeta from '../components/ui/Tarjeta'
import { claveActividad } from '../utils/actividades'
import { claseMateria } from '../utils/colores'
import { useVerificarDesvio } from '../utils/useVerificarDesvio'
import { fechaCorta, hora } from '../utils/fechas'
import { formatearHoras, formatearMinutos } from '../utils/estudio'
import { armarPedido, FORMULARIO_INICIAL } from '../utils/pedidoPlan'
import { nombreDelPlan } from '../utils/tiposPlan'

// Qué incluye un plan personalizado: cada materia con sus temas.
function DetalleSeleccion({ seleccion }) {
  if (!seleccion || seleccion.length === 0) {
    return null
  }
  return (
    <ul className="seleccion-plan" aria-label="Qué incluye el plan">
      {seleccion.map((materia) => (
        <li key={materia.materiaId} className={claseMateria(materia.materiaId)}>
          <span className="punto-materia" />
          <strong>{materia.materiaNombre}</strong>
          <small className="texto-suave">
            {materia.unidades.length === 0 ? 'materia entera' : materia.unidades.map((u) => u.nombre).join(', ')}
          </small>
        </li>
      ))}
    </ul>
  )
}

// Excepción E1 de CU-03 y CU-04: la disponibilidad no alcanza.
function AvisoSobrecarga({ sobrecargas }) {
  if (!sobrecargas || sobrecargas.length === 0) {
    return null
  }
  return (
    <Aviso tono="aviso" titulo="La disponibilidad no alcanza para llegar preparado a todo." className="aviso-sobrecarga">
      <ul>
        {sobrecargas.map((s) => (
          <li key={s.evaluacionId}>
            {s.evaluacionTitulo}: faltan {formatearMinutos(s.faltanteMinutos)} de estudio.
          </li>
        ))}
      </ul>
      <p>
        Podés <Link to="/disponibilidad">ampliar tu disponibilidad</Link> o ajustar prioridades antes de confirmar.
      </p>
    </Aviso>
  )
}

// Cifras del plan: período, horas por día y por semana, sesiones.
function ResumenPlan({ plan, sesiones }) {
  return (
    <div className="rejilla-4 compacta">
      <div className="cifra">
        <span className="cifra-valor">
          {fechaCorta(plan.fechaInicio)} – {fechaCorta(plan.fechaFin)}
        </span>
        <span className="cifra-etiqueta">Período del plan</span>
      </div>
      <div className="cifra">
        <span className="cifra-valor">{formatearHoras(plan.objetivoHorasDiarias)}</span>
        <span className="cifra-etiqueta">Objetivo por día</span>
      </div>
      <div className="cifra">
        <span className="cifra-valor">{formatearHoras(plan.objetivoHorasSemanales)}</span>
        <span className="cifra-etiqueta">Objetivo por semana</span>
      </div>
      <div className="cifra">
        <span className="cifra-valor">{sesiones}</span>
        <span className="cifra-etiqueta">Sesiones</span>
      </div>
    </div>
  )
}

function ListaCambios({ titulo, actividades, tono }) {
  return (
    <Tarjeta className={`cambios cambios-${tono}`}>
      <h3>
        {titulo} ({actividades.length})
      </h3>
      {actividades.length === 0 ? (
        <p className="texto-suave">Ninguna.</p>
      ) : (
        <ul className="pila-s">
          {actividades.map((a) => (
            <li key={claveActividad(a)} className={`cambio ${claseMateria(a.materiaId)}`}>
              <span className="punto-materia" />
              <span>
                <strong>{a.materiaNombre}</strong>
                {a.unidadNombre && ` · ${a.unidadNombre}`}
                <small>
                  {fechaCorta(a.fechaInicio)}, {hora(a.fechaInicio)}–{hora(a.fechaFin)}
                </small>
              </span>
            </li>
          ))}
        </ul>
      )}
    </Tarjeta>
  )
}

// CU-03 (generar y confirmar el plan) y CU-04 (replanificar). El plan
// vigente se muestra en el calendario; las propuestas (nuevo plan o
// replanificación) se revisan antes de confirmarlas.
export default function PlanPage() {
  const location = useLocation()
  const navegar = useNavigate()
  const [plan, setPlan] = useState(null)
  const [cargando, setCargando] = useState(true)
  const [error, setError] = useState(null)
  const [ocupado, setOcupado] = useState(false)
  // Lo que se va completando en los pasos 1 a 3 del asistente (ver AsistentePlan).
  const [formulario, setFormulario] = useState(FORMULARIO_INICIAL)
  // Las materias entre las que elegir en un plan personalizado.
  const [materias, setMaterias] = useState(null)
  // Lo que se pidió para la propuesta que se está revisando: es lo que se confirma.
  const [pedidoPropuesta, setPedidoPropuesta] = useState(null)
  // Si se llegó desde el asistente, ya viene una propuesta de plan nuevo.
  const [propuesta, setPropuesta] = useState(() => location.state?.propuesta ?? null)
  // Si se llegó desde Estudio o desde el asistente, ya viene la propuesta de replanificación.
  const [replan, setReplan] = useState(() => location.state?.replan ?? null)
  // Si se llegó desde una alerta, hay que recalcular el plan apenas se cargue.
  // Por qué se pidió la propuesta que se ve: queda en el historial al aplicarla.
  const motivoReplan = useRef(location.state?.replan ? 'SESION_NO_CUMPLIDA' : 'SOLICITUD_USUARIO')
  const [eliminando, setEliminando] = useState(false) // diálogo de confirmación abierto
  // La última fila del historial: las actividades que nacieron en ella llevan la marca «Nueva».
  const [ultimaReplan, setUltimaReplan] = useState(null)
  const recalcularAlLlegar = useRef(Boolean(location.state?.recalcular))

  const cargarPlan = useCallback(async () => {
    try {
      setPlan(await obtenerPlanActivo())
    } catch (err) {
      if (err.codigo === 'PLAN_NO_ENCONTRADO') {
        setPlan(null)
      } else {
        setError(err)
      }
    } finally {
      setCargando(false)
    }
  }, [])

  useEffect(() => {
    cargarPlan()
  }, [cargarPlan])

  useEffect(() => {
    if (!plan) {
      setUltimaReplan(null)
      return
    }
    obtenerReplanificaciones(plan.id)
      .then((lista) => setUltimaReplan(lista[0] ?? null))
      .catch(() => setUltimaReplan(null)) // sin la marca el calendario se ve igual
  }, [plan])

  // Si el plan se desvió, el backend lo replanifica solo: se avisa y se vuelve a leer el plan.
  const resumenAutomatico = useVerificarDesvio(cargarPlan)

  // Las materias que se pueden incluir en un plan personalizado: las que se están cursando.
  useEffect(() => {
    listarMaterias(false)
      .then((lista) => setMaterias(lista.filter((m) => m.estado === 'CURSANDO')))
      .catch(setError)
  }, [])

  // Lo agregado por la replanificación, para resaltarlo en el calendario.
  const clavesNuevas = useMemo(() => new Set((replan?.agregadas || []).map(claveActividad)), [replan])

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

  function cambiarFormulario(cambios) {
    setFormulario((actual) => ({ ...actual, ...cambios }))
  }

  // Paso 4: se pide la propuesta con lo elegido en los pasos anteriores.
  function manejarGenerar() {
    ejecutar(async () => {
      const pedido = armarPedido(formulario)
      setPropuesta(await generarPlan(pedido))
      setPedidoPropuesta(pedido)
    })
  }

  function manejarConfirmar() {
    ejecutar(async () => {
      // Si la propuesta vino del agente no hay pedido guardado: es un plan automático de ese tipo.
      setPlan(await confirmarPlan(pedidoPropuesta ?? propuesta.tipo))
      setPropuesta(null)
      setPedidoPropuesta(null)
      setFormulario(FORMULARIO_INICIAL)
      toast.success('Plan confirmado: es tu plan vigente.')
    })
  }

  // Vuelve del paso 4 al 3 sin perder lo que se eligió.
  function volverAParametros() {
    setPropuesta(null)
    setPedidoPropuesta(null)
    cambiarFormulario({ paso: 3 })
  }

  // Marcar una sesión como no cumplida queda registrado enseguida (desvío);
  // la propuesta de cambios se puede aceptar o rechazar después.
  function manejarNoCumplida(actividad) {
    ejecutar(async () => {
      try {
        motivoReplan.current = 'SESION_NO_CUMPLIDA'
        setReplan(await enviarEvento({ tipo: 'SESION_NO_CUMPLIDA', actividadId: actividad.id }))
      } finally {
        // La marca queda guardada aunque no se pueda recalcular: se vuelve a leer el plan.
        await cargarPlan()
      }
    })
  }

  // El plan pasa a DESCARTADO (borrado lógico): el historial de estudio se conserva.
  function manejarEliminar() {
    ejecutar(async () => {
      await eliminarPlan(plan.id)
      setEliminando(false)
      setPlan(null)
      setReplan(null)
      toast.success('Plan eliminado')
    })
  }

  function manejarRecalcular() {
    ejecutar(async () => {
      motivoReplan.current = 'CAMBIO_DISPONIBILIDAD'
      setReplan(await enviarEvento({ tipo: 'CAMBIO_DISPONIBILIDAD' }))
    })
  }

  useEffect(() => {
    if (!cargando && plan && recalcularAlLlegar.current) {
      recalcularAlLlegar.current = false
      manejarRecalcular()
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [cargando, plan])

  function manejarConfirmarCambios() {
    ejecutar(async () => {
      setPlan(await actualizarPlan(plan.id, motivoReplan.current))
      setReplan(null)
      toast.success('Plan actualizado con los cambios.')
    })
  }

  function manejarRechazarCambios() {
    setReplan(null)
    toast.info('Se mantiene el plan anterior. Las sesiones que marcaste como no cumplidas quedaron registradas.')
    cargarPlan()
  }

  const sesionesVigentes = plan ? plan.actividades.filter((a) => a.estado === 'PENDIENTE' || a.estado === 'CUMPLIDA') : []

  return (
    <div className="pagina">
      <EncabezadoPagina
        titulo="Plan de estudio"
        subtitulo="Tu cronograma, armado con tus materias, tus exámenes y tu tiempo libre."
        acciones={
          plan &&
          !replan &&
          !propuesta && (
            <>
              <Boton variante="secundario" icono={TrendingUp} to="/plan/progreso">
                Ver progreso
              </Boton>
              <Boton variante="secundario" icono={RefreshCw} cargando={ocupado} onClick={manejarRecalcular}>
                Recalcular plan
              </Boton>
              <Boton variante="peligro" icono={Trash2} onClick={() => setEliminando(true)}>
                Eliminar plan
              </Boton>
            </>
          )
        }
      />

      <AvisoReplanificacionAutomatica resumen={resumenAutomatico} enlace={false} />
      <MensajeError error={error} />
      {error && error.codigo === 'INFORMACION_INSUFICIENTE' && (
        <Aviso tono="info">
          <p>
            Completá tus datos en <Link to="/materias">Materias</Link> y en <Link to="/disponibilidad">Disponibilidad</Link>{' '}
            y volvé a intentarlo.
          </p>
        </Aviso>
      )}

      {cargando && (
        <>
          <Esqueleto alto={80} />
          <Esqueleto alto={260} />
        </>
      )}

      {!cargando && replan && (
        <>
          <div>
            <h2>Cambios propuestos</h2>
            <p className="texto-suave">Se recalcularon las actividades que quedan desde ahora. Revisá qué cambia antes de confirmar.</p>
            <p className="texto-suave">Las sesiones de las próximas {plan?.congelamientoHoras ?? 2} horas no se mueven.</p>
          </div>
          <AvisosDelPlan avisos={replan.avisos} />
          <AvisoSobrecarga sobrecargas={replan.sobrecargas} />
          <InformeViabilidad informe={replan.informe} />
          {replan.agregadas.length === 0 && replan.eliminadas.length === 0 ? (
            <Aviso tono="exito">El plan no necesita cambios: las actividades que quedan siguen igual.</Aviso>
          ) : (
            <div className="comparacion-planes">
              <ListaCambios titulo="Se quitan" actividades={replan.eliminadas} tono="quitan" />
              <ListaCambios titulo="Se agregan" actividades={replan.agregadas} tono="agregan" />
              <p className="texto-suave">Sin cambios: {replan.sinCambios}</p>
            </div>
          )}
          <div className="fila">
            <Boton icono={Check} cargando={ocupado} onClick={manejarConfirmarCambios}>
              Confirmar cambios
            </Boton>
            <Boton variante="secundario" icono={X} disabled={ocupado} onClick={manejarRechazarCambios}>
              Rechazar y mantener el plan anterior
            </Boton>
          </div>
          <Tarjeta titulo="Cronograma restante propuesto" descripcion="Lo nuevo está resaltado.">
            <CalendarioPlan actividades={replan.actividades} nuevas={clavesNuevas} />
          </Tarjeta>
        </>
      )}

      {!cargando && !replan && propuesta && (
        <>
          <PasosPlan actual={4} />
          <div>
            <h2>Vista previa del plan ({nombreDelPlan(propuesta)})</h2>
            <p className="texto-suave">
              Revisá si llegás a todo y mirá el calendario. Todavía no es tu plan: confirmalo si te sirve.
            </p>
          </div>
          <DetalleSeleccion seleccion={propuesta.seleccion} />
          <ResumenPlan plan={propuesta} sesiones={propuesta.actividades.length} />
          <AvisosDelPlan avisos={propuesta.avisos} />
          <AvisoSobrecarga sobrecargas={propuesta.sobrecargas} />
          <InformeViabilidad informe={propuesta.informe} />
          <MetasSemanales metas={propuesta.metasSemanales} />
          <div className="fila">
            <Boton icono={Check} cargando={ocupado} onClick={manejarConfirmar}>
              Confirmar plan
            </Boton>
            <Boton variante="secundario" icono={ArrowLeft} disabled={ocupado} onClick={volverAParametros}>
              Cambiar parámetros
            </Boton>
            <Boton
              variante="fantasma"
              icono={X}
              disabled={ocupado}
              onClick={() => {
                setPropuesta(null)
                setPedidoPropuesta(null)
                setFormulario(FORMULARIO_INICIAL)
              }}
            >
              Descartar propuesta
            </Boton>
          </div>
          <Tarjeta>
            <CalendarioPlan actividades={propuesta.actividades} />
          </Tarjeta>
        </>
      )}

      {!cargando && !replan && !propuesta && (
        <>
          {plan && (
            <>
              <div>
                <h2>Plan vigente ({nombreDelPlan(plan)})</h2>
                <p className="texto-suave">
                  Si no podés cumplir una sesión, marcala con «No la cumplí» y el plan se recalcula. Si cambiaste tu
                  disponibilidad, usá «Recalcular plan».
                </p>
              </div>
              <DetalleSeleccion seleccion={plan.seleccion} />
              <ResumenPlan plan={plan} sesiones={sesionesVigentes.length} />
              <Tarjeta>
                <CalendarioPlan
                  actividades={plan.actividades}
                  ultimaReplanificacion={ultimaReplan}
                  onNoCumplida={manejarNoCumplida}
                  onEstudiar={(actividad) => navegar('/estudio', { state: { actividadId: actividad.id } })}
                />
              </Tarjeta>
              <MetasSemanales metas={plan.metasSemanales} />
            </>
          )}

          {!plan && (
            <EstadoVacio
              icono={CalendarPlus}
              titulo="No tenés un plan activo"
              accion={
                <Boton icono={CalendarPlus} onClick={() => document.getElementById('asistente-plan')?.scrollIntoView({ behavior: 'smooth' })}>
                  Generar plan nuevo
                </Boton>
              }
            >
              Armá uno con el asistente de abajo: el plan que eliminaste o que ya terminó no se vuelve a usar.
            </EstadoVacio>
          )}

          <div id="asistente-plan" />
          <AsistentePlan
            valores={formulario}
            onCambiar={cambiarFormulario}
            materias={materias}
            onGenerar={manejarGenerar}
            ocupado={ocupado}
            hayPlan={Boolean(plan)}
          />
        </>
      )}

      <Dialogo
        abierto={eliminando}
        onCambiar={setEliminando}
        titulo="¿Eliminar el plan?"
        descripcion="Se conserva tu historial de estudio y tus horas; las actividades pendientes se descartan."
        ancho={460}
      >
        <div className="fila">
          <Boton variante="peligro" icono={Trash2} cargando={ocupado} onClick={manejarEliminar}>
            Eliminar plan
          </Boton>
          <Boton variante="fantasma" onClick={() => setEliminando(false)}>
            Cancelar
          </Boton>
        </div>
      </Dialogo>
    </div>
  )
}

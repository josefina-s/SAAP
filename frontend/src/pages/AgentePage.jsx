import { Bot, BookOpen, RotateCcw, SendHorizontal, Sparkles, User } from 'lucide-react'
import { useCallback, useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { toast } from 'sonner'
import { borrarHistorial, enviarMensaje, obtenerEstadoAgente, obtenerHistorial } from '../api/agente'
import { eliminarBloque } from '../api/disponibilidad'
import { actualizarPlanDesdeElChat, confirmarPlan } from '../api/planes'
import MensajeError from '../components/MensajeError'
import Aviso from '../components/ui/Aviso'
import Boton from '../components/ui/Boton'
import EncabezadoPagina from '../components/ui/EncabezadoPagina'
import Esqueleto from '../components/ui/Esqueleto'
import Etiqueta from '../components/ui/Etiqueta'

const SUGERENCIAS = [
  'Armame un plan de estudio',
  '¿Cuándo es mi próximo parcial?',
  '¿Cómo vengo con el estudio?',
]

const SALUDO = {
  id: 'saludo',
  rol: 'AGENTE',
  contenido:
    'Hola, soy el asistente de SAAP. Te ayudo a armar y ajustar tu plan de estudio, a organizar tus semanas y a ver cómo venís. ' +
    'Si me preguntás por un tema, te lo explico solo con los materiales que agregaste a tu biblioteca del asistente (sección Material) y te digo de cuál salió. No hago tareas completas ni respondo cosas ajenas al estudio. ¿Por dónde empezamos?',
  acciones: [],
}

let siguienteId = 0
function nuevoId() {
  siguienteId += 1
  return `m${siguienteId}`
}

// Mensaje del historial guardado (solo texto: los botones de una propuesta no se guardan).
function desdeHistorial(m) {
  return { id: nuevoId(), rol: m.rol, contenido: m.contenido, tipo: m.tipo, acciones: [] }
}

// Mensaje del agente a partir de la respuesta del backend.
function desdeRespuesta(r) {
  return {
    id: nuevoId(),
    rol: 'AGENTE',
    contenido: r.respuesta,
    tipo: r.tipoMensaje,
    generadoConIA: r.generadoConIA,
    intencion: r.intencion,
    propuestaPlan: r.propuestaPlan,
    replanificacion: r.replanificacion,
    acciones: r.acciones || [],
    fuentes: r.fuentes || [],
  }
}

// Burbuja de un mensaje, con sus botones de acción (si los tiene).
function Burbuja({ mensaje, hechas, ocupado, onAccion }) {
  const esAgente = mensaje.rol === 'AGENTE'
  return (
    <div className={`chat-mensaje ${esAgente ? 'chat-agente' : 'chat-usuario'}`}>
      <span className="chat-avatar" aria-hidden="true">
        {esAgente ? <Bot size={16} /> : <User size={16} />}
      </span>
      <div className="chat-contenido">
        <div className="chat-burbuja">
          {mensaje.contenido.split('\n').map((linea, i) => (
            <p key={i}>{linea}</p>
          ))}
        </div>
        {esAgente && mensaje.fuentes?.length > 0 && (
          <div className="chat-acciones" aria-label="Fuentes">
            {mensaje.fuentes.map((fuente) => (
              <Etiqueta key={fuente.materialId} tono="info" icono={BookOpen}>
                {fuente.titulo}
              </Etiqueta>
            ))}
          </div>
        )}
        {esAgente && mensaje.generadoConIA === false && <Etiqueta tono="aviso">Sin IA en este momento</Etiqueta>}
        {mensaje.acciones.length > 0 && (
          <div className="chat-acciones">
            {mensaje.acciones.map((accion) => {
              const hecha = hechas[`${mensaje.id}:${accion.codigo}`]
              return (
                <Boton
                  key={accion.codigo}
                  tamano="s"
                  variante={accion.codigo === 'CONFIRMAR_PLAN' || accion.codigo === 'CONFIRMAR_CAMBIOS' ? 'primario' : 'secundario'}
                  disabled={ocupado || Boolean(hecha)}
                  onClick={() => onAccion(mensaje, accion)}
                >
                  {hecha || accion.etiqueta}
                </Boton>
              )
            })}
          </div>
        )}
      </div>
    </div>
  )
}

// CU-05: chat con el agente. El agente interpreta el pedido, pero los cambios los hace
// el sistema y los confirma la persona con un botón: nada se guarda sin que lo pida.
export default function AgentePage() {
  const navegar = useNavigate()
  const [mensajes, setMensajes] = useState([])
  const [estado, setEstado] = useState(null)
  const [texto, setTexto] = useState('')
  const [cargando, setCargando] = useState(true)
  const [escribiendo, setEscribiendo] = useState(false)
  const [ocupado, setOcupado] = useState(false)
  const [hechas, setHechas] = useState({})
  const [error, setError] = useState(null)
  const finDelChat = useRef(null)

  useEffect(() => {
    let vigente = true
    Promise.all([obtenerHistorial(), obtenerEstadoAgente().catch(() => null)])
      .then(([historial, estadoAgente]) => {
        if (!vigente) return
        setMensajes(historial.map(desdeHistorial))
        setEstado(estadoAgente)
      })
      .catch((err) => vigente && setError(err))
      .finally(() => vigente && setCargando(false))
    return () => {
      vigente = false
    }
  }, [])

  // Siempre mostrar lo último que se escribió.
  useEffect(() => {
    finDelChat.current?.scrollIntoView({ block: 'end' })
  }, [mensajes, escribiendo])

  const enviar = useCallback(async (contenido) => {
    const limpio = contenido.trim()
    if (!limpio) return
    setError(null)
    setTexto('')
    setMensajes((actuales) => [...actuales, { id: nuevoId(), rol: 'USUARIO', contenido: limpio, acciones: [] }])
    setEscribiendo(true)
    try {
      const respuesta = await enviarMensaje(limpio)
      setMensajes((actuales) => [...actuales, desdeRespuesta(respuesta)])
    } catch (err) {
      setError(err)
    } finally {
      setEscribiendo(false)
    }
  }, [])

  function manejarEnvio(evento) {
    evento.preventDefault()
    enviar(texto)
  }

  // Enter envía; Shift+Enter hace un salto de línea.
  function manejarTecla(evento) {
    if (evento.key === 'Enter' && !evento.shiftKey) {
      evento.preventDefault()
      enviar(texto)
    }
  }

  function marcarHecha(mensaje, accion, etiqueta) {
    setHechas((actuales) => ({ ...actuales, [`${mensaje.id}:${accion.codigo}`]: etiqueta }))
  }

  async function manejarAccion(mensaje, accion) {
    setError(null)
    try {
      switch (accion.codigo) {
        case 'CONFIRMAR_PLAN':
          setOcupado(true)
          await confirmarPlan(accion.datos.tipo)
          marcarHecha(mensaje, accion, 'Plan confirmado ✓')
          toast.success('Plan confirmado: es tu plan vigente.')
          break
        case 'CONFIRMAR_CAMBIOS':
          setOcupado(true)
          await actualizarPlanDesdeElChat(accion.datos.planId)
          marcarHecha(mensaje, accion, 'Cambios aplicados ✓')
          toast.success('Plan actualizado con los cambios.')
          break
        case 'DESHACER_EXCEPCION':
          setOcupado(true)
          await eliminarBloque(accion.datos.bloqueId)
          marcarHecha(mensaje, accion, 'Deshecho ✓')
          // los cambios propuestos ya no corresponden a la disponibilidad actual
          marcarHecha(mensaje, { codigo: 'CONFIRMAR_CAMBIOS' }, 'Ya no aplica')
          toast.info('Listo, deshice ese cambio de disponibilidad. Pedime de nuevo el ajuste si lo necesitás.')
          break
        case 'VER_PLAN':
          navegar('/plan', { state: { propuesta: mensaje.propuestaPlan, replan: mensaje.replanificacion } })
          break
        case 'IR_PLAN':
          navegar('/plan')
          break
        case 'IR_DASHBOARD':
          navegar('/dashboard')
          break
        case 'IR_MATERIAL':
          navegar('/material')
          break
        default:
          break
      }
    } catch (err) {
      setError(err)
    } finally {
      setOcupado(false)
    }
  }

  async function nuevaConversacion() {
    try {
      await borrarHistorial()
      setMensajes([])
      setHechas({})
      setError(null)
    } catch (err) {
      setError(err)
    }
  }

  const visibles = mensajes.length === 0 ? [SALUDO] : mensajes

  return (
    <div className="pagina chat-pagina">
      <EncabezadoPagina
        titulo="Asistente"
        subtitulo="Pedile que arme o ajuste tu plan, que organice tu semana o que te cuente cómo venís."
        acciones={
          mensajes.length > 0 && (
            <Boton variante="secundario" icono={RotateCcw} onClick={nuevaConversacion}>
              Nueva conversación
            </Boton>
          )
        }
      />

      {estado?.proveedor === 'simulado' && (
        <Aviso tono="info" titulo="Modo simulado">
          El asistente responde con reglas simples, sin inteligencia artificial. Sirve para ensayar el flujo completo.
        </Aviso>
      )}
      {estado && estado.proveedor !== 'simulado' && !estado.disponible && (
        <Aviso tono="aviso" titulo="La IA no está conectada">
          Por ahora el asistente no puede conversar: te ofrece el planificador automático, que arma el plan igual.
        </Aviso>
      )}

      <div className="chat">
        <div className="chat-lista" aria-live="polite">
          {cargando ? (
            <Esqueleto alto={120} />
          ) : (
            visibles.map((m) => <Burbuja key={m.id} mensaje={m} hechas={hechas} ocupado={ocupado} onAccion={manejarAccion} />)
          )}
          {escribiendo && (
            <div className="chat-mensaje chat-agente">
              <span className="chat-avatar" aria-hidden="true">
                <Bot size={16} />
              </span>
              <div className="chat-burbuja chat-escribiendo" aria-label="El asistente está escribiendo">
                <span />
                <span />
                <span />
              </div>
            </div>
          )}
          <div ref={finDelChat} />
        </div>

        <MensajeError error={error} />

        {mensajes.length === 0 && !cargando && (
          <div className="chat-sugerencias">
            {SUGERENCIAS.map((s) => (
              <button key={s} type="button" className="chip" onClick={() => enviar(s)} disabled={escribiendo}>
                <Sparkles size={13} />
                {s}
              </button>
            ))}
          </div>
        )}

        <form className="chat-entrada" onSubmit={manejarEnvio}>
          <textarea
            value={texto}
            onChange={(e) => setTexto(e.target.value)}
            onKeyDown={manejarTecla}
            placeholder="Escribí tu mensaje…"
            aria-label="Mensaje para el asistente"
            rows={1}
            maxLength={1000}
          />
          <Boton type="submit" icono={SendHorizontal} aria-label="Enviar" disabled={escribiendo || !texto.trim()} />
        </form>
      </div>
    </div>
  )
}

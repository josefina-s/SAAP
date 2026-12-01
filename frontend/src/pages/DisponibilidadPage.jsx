import { CalendarClock, CalendarOff, Plus, X } from 'lucide-react'
import { Tabs } from 'radix-ui'
import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { toast } from 'sonner'
import { agregarBloqueRecurrente, agregarExcepcion, eliminarBloque, listarDisponibilidad } from '../api/disponibilidad'
import { obtenerPlanActivo } from '../api/planes'
import MensajeError from '../components/MensajeError'
import Aviso from '../components/ui/Aviso'
import Boton from '../components/ui/Boton'
import Campo from '../components/ui/Campo'
import EncabezadoPagina from '../components/ui/EncabezadoPagina'
import EstadoVacio from '../components/ui/EstadoVacio'
import Etiqueta from '../components/ui/Etiqueta'
import Interruptor from '../components/ui/Interruptor'
import Tarjeta from '../components/ui/Tarjeta'
import { fechaConDia } from '../utils/fechas'

const DIAS = [
  { numero: 1, nombre: 'Lunes' },
  { numero: 2, nombre: 'Martes' },
  { numero: 3, nombre: 'Miércoles' },
  { numero: 4, nombre: 'Jueves' },
  { numero: 5, nombre: 'Viernes' },
  { numero: 6, nombre: 'Sábado' },
  { numero: 7, nombre: 'Domingo' },
]

function rango(bloque) {
  return `${bloque.horaInicio.slice(0, 5)}–${bloque.horaFin.slice(0, 5)}`
}

// Un bloque de horario con su botón para quitarlo.
function Bloque({ bloque, onQuitar }) {
  return (
    <li className={`bloque ${bloque.esDisponible ? '' : 'bloqueado'}`}>
      <span className="bloque-texto">
        <span className="bloque-rango">{rango(bloque)}</span>
        {!bloque.esDisponible && <small>No disponible</small>}
      </span>
      <Boton
        variante="fantasma"
        tamano="s"
        icono={X}
        aria-label={`Quitar el bloque ${rango(bloque)}`}
        onClick={() => onQuitar(bloque.id)}
      />
    </li>
  )
}

// CU-02: disponibilidad horaria. La semana tipo muestra los bloques
// recurrentes de cada día; las excepciones puntuales se cargan y listan
// aparte, con su fecha.
// "Hasta" anterior a "Desde" (y distinto de 00:00) significa que el horario sigue después de la medianoche:
// el backend lo guarda como dos horarios, uno en cada día.
function cruzaLaMedianoche(desde, hasta) {
  return Boolean(desde) && Boolean(hasta) && hasta < desde && hasta !== '00:00'
}

const AYUDA_MEDIANOCHE =
  'Si termina pasada la medianoche (por ejemplo, de 23:44 a 00:44), se guarda como dos horarios, uno en cada día. «Hasta» 00:00 es el final del día.'

export default function DisponibilidadPage() {
  const [bloques, setBloques] = useState([])
  const [error, setError] = useState(null)
  const [errorExcepcion, setErrorExcepcion] = useState(null)
  // Aviso del backend cuando el tiempo extra cargado no se va a poder usar (cae en la ventana de congelamiento)
  const [avisoExcepcion, setAvisoExcepcion] = useState(null)
  const [pestana, setPestana] = useState('semana')

  const [diaSemana, setDiaSemana] = useState(1)
  const [horaInicio, setHoraInicio] = useState('')
  const [horaFin, setHoraFin] = useState('')
  const [disponibleRecurrente, setDisponibleRecurrente] = useState(true)

  const [fecha, setFecha] = useState('')
  const [horaInicioExcepcion, setHoraInicioExcepcion] = useState('')
  const [horaFinExcepcion, setHoraFinExcepcion] = useState('')
  const [disponibleExcepcion, setDisponibleExcepcion] = useState(false)

  const [hayPlanActivo, setHayPlanActivo] = useState(false)

  const cargar = useCallback(() => {
    listarDisponibilidad().then(setBloques).catch(setError)
  }, [])

  // Después de un cambio de disponibilidad: si hay un plan activo, puede
  // quedar desactualizado y se ofrece replanificar (CU-02 flujos A y B).
  function avisarSiHayPlan() {
    obtenerPlanActivo()
      .then(() => setHayPlanActivo(true))
      .catch(() => setHayPlanActivo(false))
  }

  useEffect(() => {
    cargar()
  }, [cargar])

  const recurrentes = bloques.filter((b) => b.recurrente)
  const excepciones = bloques
    .filter((b) => !b.recurrente)
    .sort((a, b) => a.fecha.localeCompare(b.fecha) || a.horaInicio.localeCompare(b.horaInicio))

  async function manejarAgregarRecurrente(evento) {
    evento.preventDefault()
    setError(null)
    try {
      const cruza = cruzaLaMedianoche(horaInicio, horaFin)
      await agregarBloqueRecurrente({
        diaSemana: Number(diaSemana),
        horaInicio,
        horaFin,
        esDisponible: disponibleRecurrente,
      })
      setHoraInicio('')
      setHoraFin('')
      toast.success(cruza ? 'Bloque agregado: cruza la medianoche, se guardó en dos días' : 'Bloque agregado a tu semana')
      cargar()
      avisarSiHayPlan()
    } catch (err) {
      setError(err)
    }
  }

  async function manejarAgregarExcepcion(evento) {
    evento.preventDefault()
    setErrorExcepcion(null)
    setAvisoExcepcion(null)
    try {
      const cruza = cruzaLaMedianoche(horaInicioExcepcion, horaFinExcepcion)
      const guardada = await agregarExcepcion({
        fecha,
        horaInicio: horaInicioExcepcion,
        horaFin: horaFinExcepcion,
        esDisponible: disponibleExcepcion,
      })
      setFecha('')
      setHoraInicioExcepcion('')
      setHoraFinExcepcion('')
      setAvisoExcepcion(guardada?.aviso ?? null)
      toast.success(cruza ? 'Excepción agregada: cruza la medianoche, se guardó en dos días' : 'Excepción agregada')
      cargar()
      avisarSiHayPlan()
    } catch (err) {
      setErrorExcepcion(err)
    }
  }

  async function manejarEliminar(id) {
    await eliminarBloque(id)
    cargar()
    avisarSiHayPlan()
  }

  return (
    <div className="pagina">
      <EncabezadoPagina
        titulo="Disponibilidad horaria"
        subtitulo="Contale a SAAP cuándo podés estudiar. El plan se arma solo dentro de estos horarios."
      />

      {hayPlanActivo && (
        <Aviso tono="aviso" titulo="Tenés un plan de estudio activo y este cambio puede afectarlo.">
          <Link to="/plan">Ir al plan para recalcularlo</Link>
        </Aviso>
      )}

      <Tabs.Root value={pestana} onValueChange={setPestana}>
        <Tabs.List className="pestanas-lista" aria-label="Tipo de disponibilidad">
          <Tabs.Trigger value="semana" className="pestana">
            <CalendarClock size={17} />
            Semana tipo
          </Tabs.Trigger>
          <Tabs.Trigger value="excepciones" className="pestana">
            <CalendarOff size={17} />
            Excepciones puntuales
          </Tabs.Trigger>
        </Tabs.List>

        <Tabs.Content value="semana" className="pestana-panel pila">
          <div className="semana">
            {DIAS.map((dia) => {
              const delDia = recurrentes
                .filter((b) => b.diaSemana === dia.numero)
                .sort((a, b) => a.horaInicio.localeCompare(b.horaInicio))
              return (
                <div key={dia.numero} className="dia">
                  <h3>{dia.nombre}</h3>
                  {delDia.length === 0 ? (
                    <small>Sin bloques</small>
                  ) : (
                    <ul>
                      {delDia.map((bloque) => (
                        <Bloque key={bloque.id} bloque={bloque} onQuitar={manejarEliminar} />
                      ))}
                    </ul>
                  )}
                </div>
              )
            })}
          </div>

          <Tarjeta titulo="Agregar un bloque" icono={Plus} descripcion="Un horario que se repite todas las semanas.">
            <form onSubmit={manejarAgregarRecurrente} className="formulario">
              <div className="campos-linea">
                <Campo etiqueta="Día">
                  <select value={diaSemana} onChange={(e) => setDiaSemana(e.target.value)}>
                    {DIAS.map((dia) => (
                      <option key={dia.numero} value={dia.numero}>
                        {dia.nombre}
                      </option>
                    ))}
                  </select>
                </Campo>
                <Campo etiqueta="Desde">
                  <input type="time" value={horaInicio} onChange={(e) => setHoraInicio(e.target.value)} required />
                </Campo>
                <Campo etiqueta="Hasta">
                  <input type="time" value={horaFin} onChange={(e) => setHoraFin(e.target.value)} required />
                </Campo>
              </div>
              <small className="texto-suave">{AYUDA_MEDIANOCHE}</small>
              <Interruptor activo={disponibleRecurrente} onCambiar={setDisponibleRecurrente}>
                {disponibleRecurrente ? 'Disponible para estudiar' : 'No disponible para estudiar'}
              </Interruptor>
              <MensajeError error={error} />
              <div>
                <Boton type="submit" icono={Plus}>
                  Agregar bloque
                </Boton>
              </div>
            </form>
          </Tarjeta>
        </Tabs.Content>

        <Tabs.Content value="excepciones" className="pestana-panel pila">
          <p className="texto-suave">Para un día puntual en el que no podés estudiar, o en el que tenés tiempo extra.</p>

          {excepciones.length === 0 ? (
            <EstadoVacio icono={CalendarOff} titulo="Sin excepciones cargadas">
              Si un día no podés estudiar o tenés tiempo extra, cargalo acá y el plan se adapta.
            </EstadoVacio>
          ) : (
            <ul className="lista-excepciones">
              {excepciones.map((bloque) => (
                <li key={bloque.id}>
                  <div>
                    <strong>{fechaConDia(bloque.fecha)}</strong>
                    <small>{rango(bloque)}</small>
                  </div>
                  <Etiqueta tono={bloque.esDisponible ? 'exito' : 'peligro'}>
                    {bloque.esDisponible ? 'Agrega tiempo' : 'Bloquea tiempo'}
                  </Etiqueta>
                  <Boton
                    variante="fantasma"
                    tamano="s"
                    icono={X}
                    aria-label={`Quitar la excepción del ${bloque.fecha}`}
                    onClick={() => manejarEliminar(bloque.id)}
                  />
                </li>
              ))}
            </ul>
          )}

          <Tarjeta titulo="Agregar una excepción" icono={Plus}>
            <form onSubmit={manejarAgregarExcepcion} className="formulario">
              <div className="campos-linea">
                <Campo etiqueta="Fecha">
                  <input type="date" value={fecha} onChange={(e) => setFecha(e.target.value)} required />
                </Campo>
                <Campo etiqueta="Desde">
                  <input
                    type="time"
                    value={horaInicioExcepcion}
                    onChange={(e) => setHoraInicioExcepcion(e.target.value)}
                    required
                  />
                </Campo>
                <Campo etiqueta="Hasta">
                  <input type="time" value={horaFinExcepcion} onChange={(e) => setHoraFinExcepcion(e.target.value)} required />
                </Campo>
              </div>
              <small className="texto-suave">{AYUDA_MEDIANOCHE}</small>
              <Interruptor activo={disponibleExcepcion} onCambiar={setDisponibleExcepcion}>
                {disponibleExcepcion ? 'Agrega tiempo' : 'Bloquea tiempo'}
              </Interruptor>
              <MensajeError error={errorExcepcion} />
              {avisoExcepcion && (
                <Aviso tono="aviso" titulo="Este horario no se va a usar en el plan">
                  {avisoExcepcion}
                </Aviso>
              )}
              <div>
                <Boton type="submit" icono={Plus}>
                  Agregar excepción
                </Boton>
              </div>
            </form>
          </Tarjeta>
        </Tabs.Content>
      </Tabs.Root>
    </div>
  )
}

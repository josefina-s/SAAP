import { BookOpen, CalendarClock, CalendarDays, CalendarX2, Play, Rocket, Sparkles, Target, Timer } from 'lucide-react'
import { useEffect, useState } from 'react'
import { listarMaterias } from '../api/materias'
import { obtenerPlanActivo } from '../api/planes'
import AvisoReplanificacionAutomatica from '../components/AvisoReplanificacionAutomatica'
import Boton from '../components/ui/Boton'
import Esqueleto from '../components/ui/Esqueleto'
import Etiqueta from '../components/ui/Etiqueta'
import Tarjeta from '../components/ui/Tarjeta'
import { useAuth } from '../context/AuthContext'
import { claseMateria } from '../utils/colores'
import { useVerificarDesvio } from '../utils/useVerificarDesvio'
import { ahoraBuenosAires, diasHasta, fechaConDia, hora, textoDias } from '../utils/fechas'

// ---- Portada: lo que ve quien todavía no inició sesión ------------------------

const FUNCIONES = [
  {
    icono: CalendarDays,
    titulo: 'Plan automático',
    texto: 'Cargás tus materias, tus fechas de examen y tu tiempo libre, y SAAP arma el cronograma por vos.',
  },
  {
    icono: Sparkles,
    titulo: 'Se adapta a vos',
    texto: 'Si no cumplís una sesión o cambia tu semana, el plan se recalcula y te muestra qué cambió.',
  },
  {
    icono: Timer,
    titulo: 'Estudio con pomodoro',
    texto: 'Cronómetro y pomodoro con avisos, y un tomate de premio por cada bloque de concentración.',
  },
]

// Estado del servidor (criterio de "hecha" de la Etapa 0: el backend está arriba
// y conectado a las dos bases).
function EstadoServidor() {
  const [salud, setSalud] = useState(null)
  const [fallo, setFallo] = useState(false)

  useEffect(() => {
    fetch('/api/health')
      .then((respuesta) => {
        if (!respuesta.ok) throw new Error()
        return respuesta.json()
      })
      .then(setSalud)
      .catch(() => setFallo(true))
  }, [])

  if (fallo) {
    return <Etiqueta tono="peligro">Sin conexión con el servidor</Etiqueta>
  }
  if (!salud) {
    return <Etiqueta>Consultando el servidor...</Etiqueta>
  }
  const todoBien = salud.postgres && salud.mongo && salud.qdrant !== false
  return (
    <Etiqueta tono={todoBien ? 'exito' : 'aviso'}>
      {todoBien ? 'Servidor conectado' : 'Servidor con problemas'} · PostgreSQL {salud.postgres ? 'ok' : 'sin conexión'} ·
      MongoDB {salud.mongo ? 'ok' : 'sin conexión'} · Qdrant {salud.qdrant !== false ? 'ok' : 'sin conexión'}
    </Etiqueta>
  )
}

function Portada() {
  return (
    <div className="pagina">
      <section className="portada">
        <Etiqueta tono="primario" icono={Sparkles}>
          Sistema de Acompañamiento Académico Personalizado
        </Etiqueta>
        <h1>Estudiá con un plan que se adapta a vos</h1>
        <p>
          SAAP arma tu plan de estudio según tus materias, tus exámenes y el tiempo que realmente tenés, y lo
          reorganiza solo cuando algo cambia.
        </p>
        <div className="fila">
          <Boton to="/registro" tamano="l" icono={Rocket}>
            Crear mi cuenta
          </Boton>
          <Boton to="/login" tamano="l" variante="secundario">
            Ya tengo cuenta
          </Boton>
        </div>
      </section>

      <div className="rejilla-3">
        {FUNCIONES.map(({ icono, titulo, texto }) => (
          <Tarjeta key={titulo} titulo={titulo} icono={icono}>
            <p className="texto-suave">{texto}</p>
          </Tarjeta>
        ))}
      </div>

      <div className="fila">
        <EstadoServidor />
      </div>
    </div>
  )
}

// ---- Panel: lo que ve quien ya inició sesión ----------------------------------

const ACCESOS = [
  { ruta: '/materias', nombre: 'Mis materias', detalle: 'Unidades y evaluaciones', icono: BookOpen },
  { ruta: '/disponibilidad', nombre: 'Disponibilidad', detalle: 'Tu semana tipo', icono: CalendarClock },
  { ruta: '/plan', nombre: 'Mi plan', detalle: 'Calendario de estudio', icono: CalendarDays },
  { ruta: '/estudio', nombre: 'Estudiar', detalle: 'Cronómetro y pomodoro', icono: Timer },
]

// Datos del panel, calculados con lo que ya devuelve el backend.
function resumir(materias, plan) {
  const ahora = ahoraBuenosAires()
  const pendientes = plan ? plan.actividades.filter((a) => a.estado === 'PENDIENTE' && a.fechaFin > ahora) : []

  const evaluaciones = materias
    .filter((materia) => !materia.archivada)
    .flatMap((materia) =>
      materia.evaluaciones
        .filter((evaluacion) => evaluacion.nota == null && diasHasta(evaluacion.fecha) >= 0)
        .map((evaluacion) => ({ ...evaluacion, materia })),
    )
    .sort((a, b) => a.fecha.localeCompare(b.fecha))

  return {
    materiasEnCurso: materias.filter((m) => !m.archivada && m.estado === 'CURSANDO').length,
    pendientes,
    proxima: pendientes[0] || null,
    evaluaciones,
  }
}

function Panel() {
  const { usuario } = useAuth()
  const [datos, setDatos] = useState(null)
  const [plan, setPlan] = useState(null)
  const [recarga, setRecarga] = useState(0) // sube cuando el plan se replanificó solo, para volver a leerlo
  const resumenAutomatico = useVerificarDesvio(() => setRecarga((n) => n + 1))

  useEffect(() => {
    Promise.all([
      listarMaterias(false),
      obtenerPlanActivo().catch((err) => {
        if (err.codigo === 'PLAN_NO_ENCONTRADO') return null
        throw err
      }),
    ])
      .then(([materias, planActivo]) => {
        setPlan(planActivo)
        setDatos(resumir(materias, planActivo))
      })
      .catch(() => setDatos(resumir([], null)))
  }, [recarga])

  const nombre = usuario.nombre.split(' ')[0]

  return (
    <div className="pagina">
      <header className="pagina-encabezado">
        <div>
          <h1>Hola, {nombre} 👋</h1>
          <p>Esto es lo que tenés por delante.</p>
        </div>
      </header>

      <AvisoReplanificacionAutomatica resumen={resumenAutomatico} />

      {!datos ? (
        <div className="rejilla-2">
          <Esqueleto alto={170} />
          <Esqueleto alto={170} />
        </div>
      ) : (
        <>
          <div className="rejilla-3">
            <div className="cifra">
              <span className="cifra-valor">{datos.materiasEnCurso}</span>
              <span className="cifra-etiqueta">Materias en curso</span>
            </div>
            <div className="cifra">
              <span className="cifra-valor">{datos.pendientes.length}</span>
              <span className="cifra-etiqueta">Sesiones pendientes en tu plan</span>
            </div>
            <div className="cifra">
              <span className="cifra-valor">
                {datos.evaluaciones.length > 0 ? textoDias(diasHasta(datos.evaluaciones[0].fecha)) : '—'}
              </span>
              <span className="cifra-etiqueta">
                {datos.evaluaciones.length > 0 ? `Próxima evaluación: ${datos.evaluaciones[0].titulo}` : 'Sin evaluaciones próximas'}
              </span>
            </div>
          </div>

          <div className="rejilla-2">
            <Tarjeta titulo="Tu próxima sesión" icono={Target}>
              {datos.proxima ? (
                <div className="pila">
                  <div className={`proxima-sesion ${claseMateria(datos.proxima.materiaId)}`}>
                    <span className="punto-materia" />
                    <div>
                      <strong>{datos.proxima.materiaNombre}</strong>
                      <p className="texto-suave">
                        {datos.proxima.unidadNombre ? `${datos.proxima.unidadNombre} · ` : ''}
                        {fechaConDia(datos.proxima.fechaInicio)}, {hora(datos.proxima.fechaInicio)} a{' '}
                        {hora(datos.proxima.fechaFin)}
                      </p>
                    </div>
                  </div>
                  <div className="fila">
                    <Boton to="/estudio" state={{ actividadId: datos.proxima.id }} icono={Play}>
                      Estudiar ahora
                    </Boton>
                    <Boton to="/plan" variante="secundario">
                      Ver mi plan
                    </Boton>
                  </div>
                </div>
              ) : (
                <div className="pila">
                  <p className="texto-suave">
                    {plan
                      ? 'No te quedan sesiones pendientes en el plan. Podés recalcularlo o generar uno nuevo.'
                      : 'Todavía no tenés un plan activo. Con tus materias y tu disponibilidad, SAAP lo arma por vos.'}
                  </p>
                  <div>
                    <Boton to="/plan" icono={CalendarDays}>
                      {plan ? 'Ir a mi plan' : 'Generar mi plan'}
                    </Boton>
                  </div>
                </div>
              )}
            </Tarjeta>

            <Tarjeta titulo="Próximas evaluaciones" icono={CalendarX2}>
              {datos.evaluaciones.length === 0 ? (
                <div className="pila">
                  <p className="texto-suave">No hay evaluaciones futuras cargadas. Agregalas en cada materia.</p>
                  <div>
                    <Boton to="/materias" variante="secundario" icono={BookOpen}>
                      Ir a materias
                    </Boton>
                  </div>
                </div>
              ) : (
                <ul className="lista-evaluaciones">
                  {datos.evaluaciones.slice(0, 4).map((evaluacion) => {
                    const dias = diasHasta(evaluacion.fecha)
                    return (
                      <li key={evaluacion.id} className={claseMateria(evaluacion.materia.id)}>
                        <span className="punto-materia" />
                        <div>
                          <strong>{evaluacion.titulo}</strong>
                          <small>{evaluacion.materia.nombre}</small>
                        </div>
                        <Etiqueta tono={dias <= 3 ? 'peligro' : dias <= 7 ? 'aviso' : 'neutro'}>{textoDias(dias)}</Etiqueta>
                      </li>
                    )
                  })}
                </ul>
              )}
            </Tarjeta>
          </div>
        </>
      )}

      <div className="rejilla-4 compacta">
        {ACCESOS.map(({ ruta, nombre: titulo, detalle, icono: Icono }) => (
          <Tarjeta key={ruta} to={ruta} className="acceso">
            <span className="acceso-icono">
              <Icono size={22} />
            </span>
            <strong>{titulo}</strong>
            <small>{detalle}</small>
          </Tarjeta>
        ))}
      </div>
    </div>
  )
}

// La portada y el panel comparten la ruta "/": se elige según haya sesión iniciada.
export default function InicioPage() {
  const { estaAutenticado } = useAuth()
  return estaAutenticado ? <Panel /> : <Portada />
}

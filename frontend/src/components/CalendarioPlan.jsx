import { ChevronDown, ChevronLeft, ChevronRight, ChevronUp, Info, Play, RotateCcw, X } from 'lucide-react'
import { useMemo, useState } from 'react'
import { claveActividad } from '../utils/actividades'
import { claseMateria } from '../utils/colores'
import { ahoraBuenosAires, hora } from '../utils/fechas'
import MarcaNueva from './MarcaNueva'
import Boton from './ui/Boton'

const DIAS_CORTOS = ['Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb', 'Dom']
const MESES = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sep', 'oct', 'nov', 'dic']

const ETIQUETA_ESTADO = {
  CUMPLIDA: 'Cumplida',
  NO_CUMPLIDA: 'No cumplida',
  REPROGRAMADA: 'Reprogramada',
}

// Estados que se explican en la leyenda: [estado, texto, clase de la muestra].
const LEYENDA_ESTADOS = [
  ['CUMPLIDA', 'Cumplida', 'cumplida'],
  ['NO_CUMPLIDA', 'No cumplida', 'no-cumplida'],
  ['REPROGRAMADA', 'Reprogramada', 'reprogramada'],
]

// "2026-10-27T18:00:00" -> Date del 27/10/2026 a las 00:00 (hora local del navegador)
function aFecha(texto) {
  const [anio, mes, dia] = texto.slice(0, 10).split('-').map(Number)
  return new Date(anio, mes - 1, dia)
}

function claveDia(fecha) {
  const dos = (n) => String(n).padStart(2, '0')
  return `${fecha.getFullYear()}-${dos(fecha.getMonth() + 1)}-${dos(fecha.getDate())}`
}

function lunesDe(fecha) {
  const lunes = new Date(fecha)
  lunes.setDate(lunes.getDate() - ((lunes.getDay() + 6) % 7))
  return lunes
}

// Una actividad del calendario. Si el motor dejó un motivo, se puede ver tocando «¿Por qué?».
// Los repasos se distinguen del estudio con un borde punteado y una etiqueta.
function Actividad({ actividad, nueva, replanificacion, onEstudiar, onNoCumplida }) {
  const [verMotivo, setVerMotivo] = useState(false)
  const esRepaso = actividad.tipo === 'REPASO'
  const clases = ['actividad', claseMateria(actividad.materiaId), actividad.estado.toLowerCase().replace('_', '-')]
  if (esRepaso) clases.push('repaso')
  if (nueva) clases.push('nueva')
  return (
    <li className={clases.join(' ')}>
      <strong className="numero">
        {hora(actividad.fechaInicio)}–{hora(actividad.fechaFin)}
      </strong>
      <span className="actividad-materia">{actividad.materiaNombre}</span>
      {esRepaso && (
        <span className="actividad-repaso">
          <RotateCcw size={12} /> Repaso
        </span>
      )}
      {actividad.unidadNombre && <small>{actividad.unidadNombre}</small>}
      {ETIQUETA_ESTADO[actividad.estado] && <small>{ETIQUETA_ESTADO[actividad.estado]}</small>}
      {replanificacion && <MarcaNueva replanificacion={replanificacion} />}
      {actividad.motivo && (
        <>
          <button
            type="button"
            className="actividad-porque"
            aria-expanded={verMotivo}
            onClick={() => setVerMotivo(!verMotivo)}
          >
            <Info size={12} /> ¿Por qué?
          </button>
          {verMotivo && <small className="actividad-motivo">{actividad.motivo}</small>}
        </>
      )}
      {actividad.estado === 'PENDIENTE' && (onEstudiar || onNoCumplida) && (
        <div className="actividad-acciones">
          {onEstudiar && (
            <Boton variante="secundario" tamano="s" icono={Play} onClick={() => onEstudiar(actividad)}>
              Estudiar
            </Boton>
          )}
          {onNoCumplida && (
            <Boton variante="fantasma" tamano="s" icono={X} onClick={() => onNoCumplida(actividad)}>
              No la cumplí
            </Boton>
          )}
        </div>
      )}
    </li>
  )
}

// Calendario semanal del plan (CU-03 paso 5). Muestra de a una semana, con
// botones para avanzar y retroceder. Cada actividad usa el color de su materia;
// los repasos se marcan aparte y, tocando «¿Por qué?», se ve el motivo de cada actividad.
//   actividades: lista de ActividadResponse
//   nuevas: (opcional) Set de claves a resaltar, por ejemplo lo agregado en una replanificación
//   ultimaReplanificacion: (opcional) la última fila del historial; las actividades que nacieron en
//     ella llevan la marca «Nueva» (y, tocándola, dice de qué replanificación)
//   onNoCumplida: (opcional) si se pasa, las pendientes muestran el botón "No la cumplí"
//   onEstudiar: (opcional) si se pasa, las pendientes muestran el botón "Estudiar"
// Las actividades reprogramadas (las que una replanificación reemplazó) arrancan ocultas: cada día muestra
// «Ver N reprogramadas» y se pueden expandir de a un día o todas juntas, para ver qué se movió.
export default function CalendarioPlan({ actividades, nuevas, ultimaReplanificacion, onNoCumplida, onEstudiar }) {
  // null = todavía no se eligió: se muestra la semana de hoy (o la más cercana dentro del plan)
  const [semana, setSemana] = useState(null)
  // Días (clave AAAA-MM-DD) cuyas reprogramadas están a la vista
  const [diasConReprogramadas, setDiasConReprogramadas] = useState(() => new Set())

  const { primerLunes, cantidadSemanas, porDia } = useMemo(() => {
    const agrupadas = {}
    let minimo = null
    let maximo = null
    for (const actividad of actividades) {
      const fecha = aFecha(actividad.fechaInicio)
      if (minimo === null || fecha < minimo) minimo = fecha
      if (maximo === null || fecha > maximo) maximo = fecha
      const clave = claveDia(fecha)
      agrupadas[clave] = [...(agrupadas[clave] || []), actividad]
    }
    if (minimo === null) {
      return { primerLunes: null, cantidadSemanas: 0, porDia: agrupadas }
    }
    const lunes = lunesDe(minimo)
    const semanas = Math.round((lunesDe(maximo) - lunes) / (7 * 24 * 3600 * 1000)) + 1
    return { primerLunes: lunes, cantidadSemanas: semanas, porDia: agrupadas }
  }, [actividades])

  if (!primerLunes) {
    return <p className="texto-suave">No hay actividades para mostrar.</p>
  }

  const hoy = ahoraBuenosAires().slice(0, 10)
  const semanaDeHoy = Math.round((lunesDe(aFecha(hoy)) - primerLunes) / (7 * 24 * 3600 * 1000))
  const semanaActual = Math.max(0, Math.min(semana ?? semanaDeHoy, cantidadSemanas - 1))
  const dias = DIAS_CORTOS.map((nombre, i) => {
    const fecha = new Date(primerLunes)
    fecha.setDate(fecha.getDate() + 7 * semanaActual + i)
    return { nombre, fecha, actividades: porDia[claveDia(fecha)] || [] }
  })
  const ultimo = dias[6].fecha

  // Leyenda: solo lo que de verdad aparece en el calendario.
  const hayRepaso = actividades.some((a) => a.tipo === 'REPASO')
  const estadosVistos = LEYENDA_ESTADOS.filter(([estado]) => actividades.some((a) => a.estado === estado))
  const esDeLaUltima = (a) => Boolean(ultimaReplanificacion) && a.replanificacionId === ultimaReplanificacion.id
  const hayNuevas = actividades.some(esDeLaUltima)
  const clavesConReprogramadas = Object.keys(porDia).filter((clave) => porDia[clave].some((a) => a.estado === 'REPROGRAMADA'))
  const totalReprogramadas = actividades.filter((a) => a.estado === 'REPROGRAMADA').length
  const todasAbiertas = clavesConReprogramadas.length > 0 && clavesConReprogramadas.every((clave) => diasConReprogramadas.has(clave))

  function alternarDia(clave) {
    const nuevo = new Set(diasConReprogramadas)
    if (nuevo.has(clave)) nuevo.delete(clave)
    else nuevo.add(clave)
    setDiasConReprogramadas(nuevo)
  }

  return (
    <div className="calendario-plan">
      <div className="calendario-barra">
        <Boton
          variante="secundario"
          tamano="s"
          icono={ChevronLeft}
          aria-label="Semana anterior"
          disabled={semanaActual === 0}
          onClick={() => setSemana(semanaActual - 1)}
        />
        <span className="calendario-titulo">
          {dias[0].fecha.getDate()} {MESES[dias[0].fecha.getMonth()]} – {ultimo.getDate()} {MESES[ultimo.getMonth()]}
          <small>
            {' '}
            · semana {semanaActual + 1} de {cantidadSemanas}
          </small>
        </span>
        <Boton
          variante="secundario"
          tamano="s"
          icono={ChevronRight}
          aria-label="Semana siguiente"
          disabled={semanaActual >= cantidadSemanas - 1}
          onClick={() => setSemana(semanaActual + 1)}
        />
      </div>

      {(hayRepaso || estadosVistos.length > 0 || hayNuevas) && (
        <ul className="calendario-leyenda" aria-label="Leyenda de colores">
          <li>
            <span className="muestra" /> Estudio
          </li>
          {hayRepaso && (
            <li>
              <span className="muestra repaso" /> Repaso
            </li>
          )}
          {estadosVistos.map(([estado, texto, clase]) => (
            <li key={estado}>
              <span className={`muestra ${clase}`} /> {texto}
            </li>
          ))}
          {hayNuevas && (
            <li>
              <span className="muestra nueva" /> Nueva (última replanificación)
            </li>
          )}
        </ul>
      )}

      {totalReprogramadas > 0 && (
        <div className="calendario-reprogramadas">
          <small className="texto-suave">
            {totalReprogramadas} {totalReprogramadas === 1 ? 'actividad reprogramada' : 'actividades reprogramadas'} por replanificaciones
            (ocultas para no ocupar lugar).
          </small>
          <Boton
            variante="fantasma"
            tamano="s"
            icono={todasAbiertas ? ChevronUp : ChevronDown}
            aria-expanded={todasAbiertas}
            onClick={() => setDiasConReprogramadas(todasAbiertas ? new Set() : new Set(clavesConReprogramadas))}
          >
            {todasAbiertas ? 'Ocultar las reprogramadas' : 'Ver las reprogramadas'}
          </Boton>
        </div>
      )}

      <div className="semana-plan">
        {dias.map((dia) => {
          const esHoy = claveDia(dia.fecha) === hoy
          const clases = ['dia-plan']
          if (esHoy) clases.push('hoy')
          if (dia.actividades.length === 0) clases.push('vacio')
          const clave = claveDia(dia.fecha)
          const reprogramadas = dia.actividades.filter((a) => a.estado === 'REPROGRAMADA')
          const reprogramadasAbiertas = diasConReprogramadas.has(clave)
          // Las reprogramadas van al final del día, detrás de su botón; el resto, como siempre.
          const visibles = dia.actividades.filter((a) => a.estado !== 'REPROGRAMADA')
          const aMostrar = reprogramadasAbiertas ? [...visibles, ...reprogramadas] : visibles
          return (
            <div key={dia.nombre} className={clases.join(' ')}>
              <div className="dia-plan-cabecera">
                <span>{dia.nombre}</span>
                <strong>{dia.fecha.getDate()}</strong>
              </div>
              <ul>
                {reprogramadas.length > 0 && (
                  <li className="reprogramadas-resumen">
                    <button
                      type="button"
                      className="actividad-porque"
                      aria-expanded={reprogramadasAbiertas}
                      onClick={() => alternarDia(clave)}
                    >
                      {reprogramadasAbiertas ? <ChevronUp size={12} /> : <ChevronDown size={12} />}{' '}
                      {reprogramadasAbiertas ? 'Ocultar' : 'Ver'} {reprogramadas.length}{' '}
                      {reprogramadas.length === 1 ? 'reprogramada' : 'reprogramadas'}
                    </button>
                  </li>
                )}
                {aMostrar.map((actividad) => (
                  <Actividad
                    key={actividad.id ?? claveActividad(actividad)}
                    actividad={actividad}
                    nueva={Boolean(nuevas && nuevas.has(claveActividad(actividad))) || esDeLaUltima(actividad)}
                    replanificacion={esDeLaUltima(actividad) ? ultimaReplanificacion : null}
                    onEstudiar={onEstudiar}
                    onNoCumplida={onNoCumplida}
                  />
                ))}
              </ul>
            </div>
          )
        })}
      </div>
    </div>
  )
}

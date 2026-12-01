import { ArrowLeft, BookOpen, CalendarPlus, Gauge, History, ListChecks, RotateCcw } from 'lucide-react'
import { useEffect, useState } from 'react'
import { obtenerPlanActivo, obtenerProgreso } from '../api/planes'
import TarjetaGrafico from '../components/graficos/TarjetaGrafico'
import GraficoColumnas from '../components/graficos/GraficoColumnas'
import { InformeViabilidad } from '../components/InformeViabilidad'
import MarcaNueva from '../components/MarcaNueva'
import MensajeError from '../components/MensajeError'
import Aviso from '../components/ui/Aviso'
import Boton from '../components/ui/Boton'
import EncabezadoPagina from '../components/ui/EncabezadoPagina'
import EstadoVacio from '../components/ui/EstadoVacio'
import Esqueleto from '../components/ui/Esqueleto'
import Etiqueta from '../components/ui/Etiqueta'
import InsigniaMateria from '../components/ui/InsigniaMateria'
import Progreso from '../components/ui/Progreso'
import Tarjeta from '../components/ui/Tarjeta'
import { claseMateria } from '../utils/colores'
import { formatearMinutos } from '../utils/estudio'
import { fechaCorta, hora, textoDias } from '../utils/fechas'
import { MOTIVO, ORIGEN } from '../utils/replanificaciones'

const NIVELES = {
  AL_DIA: { tono: 'exito', texto: 'Al día' },
  ALGO_ATRASADO: { tono: 'aviso', texto: 'Algo atrasado' },
  ATRASADO: { tono: 'peligro', texto: 'Atrasado' },
}

const ESTADOS = {
  CUMPLIDA: { tono: 'exito', texto: 'Cumplida' },
  NO_CUMPLIDA: { tono: 'peligro', texto: 'No cumplida' },
  REPROGRAMADA: { tono: 'neutro', texto: 'Reprogramada' },
  PENDIENTE: { tono: 'neutro', texto: 'Pendiente' },
}

const TONO_ORIGEN = { AUTOMATICA: 'info', MANUAL: 'primario', ASISTENTE: 'neutro' }

// 1. Estado general: lo realizado frente a lo planificado hasta hoy.
// La explicación (motivo y consejo) la arma el backend con reglas fijas: ver ExplicadorProgreso.
function EstadoGeneral({ general, fueraDelPlan, explicacion }) {
  const nivel = NIVELES[general.nivel]
  return (
    <Tarjeta
      titulo="Estado general"
      descripcion="Lo que estudiaste frente a lo que el plan pedía hasta hoy."
      icono={Gauge}
      className="progreso-estado-tarjeta"
    >
      {nivel ? (
        <>
          <div className="progreso-estado">
            <span className="cifra-hero chica numero">{general.porcentaje} %</span>
            <Etiqueta tono={nivel.tono}>{nivel.texto}</Etiqueta>
          </div>
          <Progreso valor={general.porcentaje} etiqueta="Lo realizado sobre lo planificado hasta hoy" />
          <p className="texto-suave">
            Estudiaste {formatearMinutos(general.minutosRealizados)} de {formatearMinutos(general.minutosPlanificados)}{' '}
            planificados.
          </p>
        </>
      ) : (
        <p className="texto-suave">Todavía no hay actividades vencidas.</p>
      )}
      {explicacion && (
        <div className="progreso-explicacion">
          <p>{explicacion.motivo}</p>
          {explicacion.consejo && (
            <Aviso tono={nivel?.tono === 'exito' ? 'exito' : 'info'} titulo="Qué podés hacer">
              <p>{explicacion.consejo}</p>
            </Aviso>
          )}
        </div>
      )}
      {fueraDelPlan > 0 && (
        <p className="progreso-fuera">Además estudiaste {formatearMinutos(fueraDelPlan)} fuera de lo planificado.</p>
      )}
    </Tarjeta>
  )
}

// 2. Contadores por estado, con el estudio y el repaso separados.
function Contadores({ contadores }) {
  const filas = [
    ['Cumplidas', contadores.cumplidas],
    ['No cumplidas', contadores.noCumplidas],
    ['Reprogramadas', contadores.reprogramadas],
    ['Pendientes', contadores.pendientes],
  ]
  return (
    <div className="rejilla-4" aria-label="Actividades por estado">
      {filas.map(([nombre, c]) => (
        <div key={nombre} className="cifra">
          <span className="cifra-valor numero">{c.estudio + c.repaso}</span>
          <span className="cifra-etiqueta">{nombre}</span>
          <small>
            Estudio {c.estudio} · Repaso {c.repaso}
          </small>
        </div>
      ))}
    </div>
  )
}

// 3. Progreso por materia.
function PorMateria({ materias }) {
  return (
    <Tarjeta titulo="Por materia" descripcion="Minutos cumplidos sobre planificados, y tus próximas evaluaciones." icono={BookOpen}>
      <div className="rejilla-auto progreso-materias">
        {materias.map((m) => (
          <div key={m.materiaId} className={`progreso-materia ${claseMateria(m.materiaId)}`}>
            <div className="progreso-materia-cabecera">
              <InsigniaMateria materia={{ id: m.materiaId, nombre: m.materiaNombre }} />
              <div>
                <strong>{m.materiaNombre}</strong>
                <small>
                  {m.porcentaje === null
                    ? 'Todavía sin actividades vencidas'
                    : `${formatearMinutos(m.minutosRealizados)} de ${formatearMinutos(m.minutosPlanificados)}`}
                </small>
              </div>
              <span className="progreso-porcentaje numero">{m.porcentaje === null ? '—' : `${m.porcentaje} %`}</span>
            </div>
            {m.porcentaje !== null && (
              <Progreso valor={m.porcentaje} color="var(--mc)" etiqueta={`Minutos cumplidos de ${m.materiaNombre}`} />
            )}
            <ul className="progreso-materia-datos">
              <li>
                Progreso de las unidades: <strong className="numero">{m.progresoUnidades === null ? '—' : `${m.progresoUnidades} %`}</strong>
              </li>
              <li>
                Próxima evaluación:{' '}
                <strong>
                  {m.proximaEvaluacion ? `${textoDias(m.diasParaEvaluacion)} (${fechaCorta(m.proximaEvaluacion)})` : 'ninguna'}
                </strong>
              </li>
            </ul>
          </div>
        ))}
      </div>
    </Tarjeta>
  )
}

// 4. Progreso por semana: planificado contra realizado.
function PorSemana({ semanas }) {
  return (
    <TarjetaGrafico
      titulo="Por semana"
      descripcion="Lo que el plan pedía (ya cumplido o vencido) y lo que estudiaste."
      icono={ListChecks}
      tabla={{
        columnas: ['Semana del', 'Planificado', 'Estudiado'],
        filas: semanas.map((s) => [fechaCorta(s.semana), formatearMinutos(s.minutosPlanificados), formatearMinutos(s.minutosRealizados)]),
      }}
    >
      {semanas.length === 0 ? (
        <p className="texto-suave">Todavía no hay semanas para comparar.</p>
      ) : (
        <GraficoColumnas
          series={[
            { nombre: 'Planificado', color: 'var(--grafico-neutro)' },
            { nombre: 'Estudiado', color: 'var(--primario)' },
          ]}
          datos={semanas.map((s) => ({
            clave: s.semana,
            etiqueta: fechaCorta(s.semana),
            valores: [s.minutosPlanificados, s.minutosRealizados],
            tooltip: `Semana del ${fechaCorta(s.semana)}: planificado ${formatearMinutos(s.minutosPlanificados)}, estudiado ${formatearMinutos(s.minutosRealizados)}`,
          }))}
          cadaEtiqueta={Math.max(1, Math.ceil(semanas.length / 6))}
          ariaLabel="Minutos planificados y estudiados por semana"
        />
      )}
    </TarjetaGrafico>
  )
}

// 5. Actividad reciente, con la marca «Nueva» en las que nacieron en una replanificación.
function ActividadReciente({ recientes, replanificaciones }) {
  return (
    <Tarjeta titulo="Actividad reciente" descripcion="Lo último que cumpliste o no cumpliste de tu plan." icono={ListChecks}>
      {recientes.length === 0 ? (
        <p className="texto-suave">Todavía no hay actividades cumplidas ni no cumplidas.</p>
      ) : (
        <ul className="progreso-lista" aria-label="Actividad reciente">
          {recientes.map((a) => {
            const estado = ESTADOS[a.estado] ?? ESTADOS.PENDIENTE
            return (
              <li key={a.id} className={`progreso-reciente ${claseMateria(a.materiaId)}`}>
                <span className="punto-materia" />
                <span className="progreso-reciente-texto">
                  <strong>{a.materiaNombre}</strong>
                  {a.unidadNombre && ` · ${a.unidadNombre}`}
                  {a.tipo === 'REPASO' && (
                    <span className="actividad-repaso">
                      <RotateCcw size={12} /> Repaso
                    </span>
                  )}
                  <small className="linea-aparte">
                    {fechaCorta(a.fechaEstado)}, {hora(a.fechaEstado)}
                  </small>
                </span>
                <span className="progreso-reciente-marcas">
                  <Etiqueta tono={estado.tono}>{estado.texto}</Etiqueta>
                  {a.replanificacionId != null && (
                    <MarcaNueva replanificacion={replanificaciones.find((r) => r.id === a.replanificacionId)} />
                  )}
                </span>
              </li>
            )
          })}
        </ul>
      )}
    </Tarjeta>
  )
}

// 6. Historial de replanificaciones, la más reciente primero.
function Historial({ replanificaciones }) {
  return (
    <Tarjeta titulo="Replanificaciones" descripcion="Cada vez que el plan se rearmó, y por qué." icono={History}>
      {replanificaciones.length === 0 ? (
        <p className="texto-suave">Todavía no hubo replanificaciones: tu plan sigue como lo armaste.</p>
      ) : (
        <ul className="progreso-lista" aria-label="Historial de replanificaciones">
          {replanificaciones.map((r) => (
            <li key={r.id} className="progreso-replan">
              <div className="progreso-replan-cabecera">
                <Etiqueta tono={TONO_ORIGEN[r.origen] ?? 'neutro'}>{ORIGEN[r.origen] ?? r.origen}</Etiqueta>
                <span className="numero">
                  {fechaCorta(r.fecha)}, {hora(r.fecha)}
                </span>
                {r.haySobrecarga && <Etiqueta tono="aviso">Con sobrecarga</Etiqueta>}
              </div>
              <strong>{MOTIVO[r.motivo] ?? r.motivo}</strong>
              <span className="progreso-replan-cantidades numero">
                +{r.agregadas} agregadas · −{r.quitadas} quitadas · ={r.sinCambios} sin cambios
              </span>
              {r.detalle && (
                <details>
                  <summary>Ver detalle</summary>
                  <p className="texto-suave">{r.detalle}</p>
                </details>
              )}
            </li>
          ))}
        </ul>
      )}
    </Tarjeta>
  )
}

// Pantalla «Progreso del plan»: cómo avanza el plan vigente, tanto si cumplís las tareas como si no,
// y qué replanificaciones hubo. Es de solo lectura.
export default function ProgresoPage() {
  const [datos, setDatos] = useState(null)
  const [sinPlan, setSinPlan] = useState(false)
  const [cargando, setCargando] = useState(true)
  const [error, setError] = useState(null)

  useEffect(() => {
    let activo = true
    async function cargar() {
      try {
        const plan = await obtenerPlanActivo()
        const progreso = await obtenerProgreso(plan.id)
        if (activo) setDatos(progreso)
      } catch (err) {
        if (!activo) return
        if (err.codigo === 'PLAN_NO_ENCONTRADO') setSinPlan(true)
        else setError(err)
      } finally {
        if (activo) setCargando(false)
      }
    }
    cargar()
    return () => {
      activo = false
    }
  }, [])

  const p = datos?.progreso
  return (
    <div className="pagina">
      <EncabezadoPagina
        titulo="Progreso del plan"
        subtitulo="Cómo viene tu plan: lo que cumpliste, lo que no y cada vez que se replanificó."
        acciones={
          <Boton variante="secundario" icono={ArrowLeft} to="/plan">
            Volver al plan
          </Boton>
        }
      />

      <MensajeError error={error} />

      {cargando && (
        <>
          <Esqueleto alto={140} />
          <Esqueleto alto={100} />
          <Esqueleto alto={220} />
        </>
      )}

      {!cargando && sinPlan && (
        <EstadoVacio
          icono={CalendarPlus}
          titulo="No tenés un plan activo"
          accion={
            <Boton icono={CalendarPlus} to="/plan">
              Generar plan nuevo
            </Boton>
          }
        >
          Cuando armes un plan vas a ver acá cómo avanza.
        </EstadoVacio>
      )}

      {!cargando && datos && (
        <>
          <EstadoGeneral general={p.general} fueraDelPlan={p.estudioFueraDelPlanMinutos} explicacion={datos.explicacion} />
          <Contadores contadores={p.contadores} />
          {p.materias.length > 0 && <PorMateria materias={p.materias} />}
          <PorSemana semanas={p.semanas} />
          <ActividadReciente recientes={p.recientes} replanificaciones={datos.replanificaciones} />
          <Historial replanificaciones={datos.replanificaciones} />
          <InformeViabilidad informe={datos.viabilidad} vigente />
        </>
      )}
    </div>
  )
}

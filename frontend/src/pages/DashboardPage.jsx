import { BookOpen, CalendarCheck, CheckCircle2, Clock, GraduationCap, LineChart, ListChecks, Timer, XCircle } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { listarMaterias } from '../api/materias'
import { obtenerDashboard } from '../api/dashboard'
import BarraApilada from '../components/graficos/BarraApilada'
import BarrasHorizontales from '../components/graficos/BarrasHorizontales'
import GraficoColumnas from '../components/graficos/GraficoColumnas'
import GraficoLinea from '../components/graficos/GraficoLinea'
import TarjetaGrafico from '../components/graficos/TarjetaGrafico'
import MensajeError from '../components/MensajeError'
import ResumenAgente from '../components/ResumenAgente'
import Aviso from '../components/ui/Aviso'
import Boton from '../components/ui/Boton'
import Campo from '../components/ui/Campo'
import EncabezadoPagina from '../components/ui/EncabezadoPagina'
import Esqueleto from '../components/ui/Esqueleto'
import InsigniaMateria from '../components/ui/InsigniaMateria'
import Progreso from '../components/ui/Progreso'
import Segmentado from '../components/ui/Segmentado'
import Tarjeta from '../components/ui/Tarjeta'
import { claseMateria } from '../utils/colores'
import { formatearMinutos } from '../utils/estudio'
import { ahoraBuenosAires, fechaConDia, fechaCorta, mesYAnio, sumarDias } from '../utils/fechas'
import { decimal } from '../utils/graficos'

const PERIODOS = [
  { valor: '7', etiqueta: '7 días' },
  { valor: '30', etiqueta: '30 días' },
  { valor: '90', etiqueta: '90 días' },
  { valor: 'personalizado', etiqueta: 'Personalizado' },
]

const AGRUPACIONES = [
  { valor: 'dia', etiqueta: 'Día' },
  { valor: 'semana', etiqueta: 'Semana' },
  { valor: 'mes', etiqueta: 'Mes' },
]

const MESES_CORTOS = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sep', 'oct', 'nov', 'dic']

// Cifra principal: "12,5 h" a partir de 1 hora, o "45 min" si es menos.
function tiempoPrincipal(minutos) {
  if (minutos < 60) return `${minutos} min`
  return `${(minutos / 60).toLocaleString('es-AR', { maximumFractionDigits: 1 })} h`
}

// Excepción E1 de CU-09: en lugar de un gráfico vacío, se explica qué falta.
function DatosInsuficientes({ children, accion }) {
  return (
    <Aviso tono="info" titulo="Todavía no hay datos suficientes">
      <p>{children}</p>
      {accion}
    </Aviso>
  )
}

// Las tres series de tiempo (por día, semana o mes) con sus textos.
function armarSerie(horas, agrupacion) {
  if (agrupacion === 'semana') {
    return horas.porSemana.map((p) => ({
      clave: p.fecha,
      etiqueta: fechaCorta(p.fecha),
      valores: [p.minutos],
      columna: `Semana del ${fechaCorta(p.fecha)}`,
      tooltip: `Semana del ${fechaCorta(p.fecha)}: ${formatearMinutos(p.minutos)}`,
    }))
  }
  if (agrupacion === 'mes') {
    return horas.porMes.map((p) => ({
      clave: p.fecha,
      etiqueta: MESES_CORTOS[Number(p.fecha.slice(5, 7)) - 1],
      valores: [p.minutos],
      columna: mesYAnio(p.fecha),
      tooltip: `${mesYAnio(p.fecha)}: ${formatearMinutos(p.minutos)}`,
    }))
  }
  return horas.porDia.map((p) => ({
    clave: p.fecha,
    etiqueta: `${p.fecha.slice(8, 10)}/${p.fecha.slice(5, 7)}`,
    valores: [p.minutos],
    columna: fechaConDia(p.fecha),
    tooltip: `${fechaConDia(p.fecha)}: ${formatearMinutos(p.minutos)}`,
  }))
}

function Cifra({ valor, etiqueta, detalle }) {
  return (
    <div className="cifra">
      <span className="cifra-valor">{valor}</span>
      <span className="cifra-etiqueta">{etiqueta}</span>
      {detalle && <small>{detalle}</small>}
    </div>
  )
}

// CU-09: dashboard de cumplimiento y métricas. Todo se calcula en el backend
// con lo que el estudiante ya cargó (sesiones, plan, unidades y notas); acá solo
// se dibuja. Los filtros de período y materia vuelven a pedir los datos.
export default function DashboardPage() {
  const [periodo, setPeriodo] = useState('30')
  const [desdePersonalizado, setDesdePersonalizado] = useState('')
  const [hastaPersonalizado, setHastaPersonalizado] = useState('')
  const [materiaId, setMateriaId] = useState('')
  const [agrupacion, setAgrupacion] = useState('dia')
  const [materias, setMaterias] = useState([])
  const [datos, setDatos] = useState(null)
  const [error, setError] = useState(null)

  useEffect(() => {
    listarMaterias(true).then(setMaterias).catch(setError)
  }, [])

  // Rango de fechas pedido: los últimos N días hasta hoy, o el que elija la persona.
  const rango = useMemo(() => {
    if (periodo === 'personalizado') {
      return { desde: desdePersonalizado, hasta: hastaPersonalizado }
    }
    const hoy = ahoraBuenosAires().slice(0, 10)
    return { desde: sumarDias(hoy, -(Number(periodo) - 1)), hasta: hoy }
  }, [periodo, desdePersonalizado, hastaPersonalizado])

  const rangoValido = Boolean(rango.desde && rango.hasta && rango.desde <= rango.hasta)

  useEffect(() => {
    if (!rangoValido) return undefined
    let vigente = true
    setError(null)
    obtenerDashboard({ desde: rango.desde, hasta: rango.hasta, materiaId })
      .then((respuesta) => vigente && setDatos(respuesta))
      .catch((err) => vigente && setError(err))
    return () => {
      vigente = false
    }
  }, [rango.desde, rango.hasta, rangoValido, materiaId])

  const serie = useMemo(() => (datos ? armarSerie(datos.horas, agrupacion) : []), [datos, agrupacion])

  const filtros = (
    <Tarjeta className="filtros">
      <div className="filtros-fila">
        <Segmentado etiqueta="Período" valor={periodo} onCambiar={setPeriodo} opciones={PERIODOS} />
        {periodo === 'personalizado' && (
          <>
            <Campo etiqueta="Desde">
              <input type="date" value={desdePersonalizado} onChange={(e) => setDesdePersonalizado(e.target.value)} />
            </Campo>
            <Campo etiqueta="Hasta">
              <input type="date" value={hastaPersonalizado} onChange={(e) => setHastaPersonalizado(e.target.value)} />
            </Campo>
          </>
        )}
        <Campo etiqueta="Materia">
          <select value={materiaId} onChange={(e) => setMateriaId(e.target.value)}>
            <option value="">Todas las materias</option>
            {materias.map((materia) => (
              <option key={materia.id} value={materia.id}>
                {materia.nombre}
              </option>
            ))}
          </select>
        </Campo>
      </div>
      {periodo === 'personalizado' && !rangoValido && (
        <small>Elegí las dos fechas (la de inicio no puede ser posterior a la de fin) para ver las métricas.</small>
      )}
      {datos && rangoValido && (
        <small>
          Mostrando del {fechaCorta(datos.desde)} al {fechaCorta(datos.hasta)}
          {datos.materiaId ? ' · una materia' : ' · todas las materias'}
        </small>
      )}
    </Tarjeta>
  )

  const cabecera = (
    <EncabezadoPagina titulo="Dashboard" subtitulo="Cuánto estudiás, cómo avanzás y cómo venís con tu plan." />
  )

  if (error && !datos) {
    return (
      <div className="pagina">
        {cabecera}
        {filtros}
        <MensajeError error={error} />
      </div>
    )
  }

  if (!datos) {
    return (
      <div className="pagina">
        {cabecera}
        {filtros}
        {rangoValido && (
          <>
            <Esqueleto alto={120} />
            <Esqueleto alto={280} />
          </>
        )}
      </div>
    )
  }

  const { horas, progreso, cumplimiento, notas } = datos
  const hayActividades = cumplimiento.cumplidas + cumplimiento.noCumplidas + cumplimiento.pendientes + cumplimiento.reprogramadas > 0
  const hayNotas = notas.evaluacionesConNota > 0 || notas.promedioFinales !== null || notas.materiasAprobadas + notas.materiasDesaprobadas > 0

  return (
    <div className="pagina dashboard">
      {cabecera}
      {filtros}
      <MensajeError error={error} />

      {rangoValido && <ResumenAgente key={`${rango.desde}_${rango.hasta}`} desde={rango.desde} hasta={rango.hasta} />}

      {/* ---- Cifras principales ------------------------------------------------ */}
      <div className="dashboard-cifras">
        <div className="cifra cifra-principal">
          <span className="cifra-etiqueta">Tiempo estudiado</span>
          <span className="cifra-hero">{tiempoPrincipal(horas.minutosTotales)}</span>
          <span className="cifra-etiqueta">
            {horas.sesiones === 0
              ? 'Sin sesiones en este período'
              : `${horas.sesiones} ${horas.sesiones === 1 ? 'sesión' : 'sesiones'} en ${horas.diasConEstudio} ${horas.diasConEstudio === 1 ? 'día' : 'días'}`}
          </span>
        </div>
        <Cifra
          valor={horas.valoracionPromedio === null ? '—' : `${decimal(horas.valoracionPromedio)} / 5`}
          etiqueta="Valoración promedio de tus sesiones"
        />
        <Cifra
          valor={cumplimiento.porcentaje === null ? '—' : `${cumplimiento.porcentaje} %`}
          etiqueta="Cumplimiento del plan"
          detalle={cumplimiento.porcentaje === null ? 'Sin actividades vencidas' : undefined}
        />
        <Cifra
          valor={decimal(notas.promedioEvaluaciones, 2)}
          etiqueta="Promedio de notas de evaluaciones"
          detalle={notas.promedioEvaluaciones === null ? 'Sin notas en el período' : undefined}
        />
      </div>

      {/* ---- Horas estudiadas --------------------------------------------------- */}
      {horas.sesiones === 0 ? (
        <Tarjeta titulo="Horas estudiadas" icono={Timer}>
          <DatosInsuficientes
            accion={
              <div>
                <Boton to="/estudio" tamano="s" icono={Timer}>
                  Ir a Estudio
                </Boton>
              </div>
            }
          >
            No hay sesiones de estudio en este período. Estudiá con el cronómetro o cargá estudio externo y las horas
            aparecen acá.
          </DatosInsuficientes>
        </Tarjeta>
      ) : (
        <div className="rejilla-dashboard">
          <TarjetaGrafico
            titulo="Horas estudiadas"
            descripcion="Tiempo de estudio registrado, por día, semana o mes."
            icono={Timer}
            controles={<Segmentado etiqueta="Agrupar por" valor={agrupacion} onCambiar={setAgrupacion} opciones={AGRUPACIONES} />}
            tabla={{
              columnas: [AGRUPACIONES.find((a) => a.valor === agrupacion).etiqueta, 'Tiempo estudiado'],
              filas: serie.map((s) => [s.columna, formatearMinutos(s.valores[0])]),
            }}
          >
            <GraficoColumnas
              series={[{ nombre: 'Tiempo estudiado', color: 'var(--primario)' }]}
              datos={serie}
              cadaEtiqueta={Math.max(1, Math.ceil(serie.length / 9))}
              ariaLabel={`Tiempo estudiado por ${agrupacion}: ${formatearMinutos(horas.minutosTotales)} en total`}
            />
          </TarjetaGrafico>

          <Tarjeta titulo="Por materia" descripcion="Dónde pusiste el tiempo." icono={BookOpen}>
            <BarrasHorizontales
              ariaLabel="Tiempo estudiado por materia"
              items={horas.porMateria.map((m) => ({
                clave: m.materiaId,
                etiqueta: m.materiaNombre,
                valor: m.minutos,
                texto: formatearMinutos(m.minutos),
                clase: claseMateria(m.materiaId),
              }))}
            />
          </Tarjeta>
        </div>
      )}

      {/* ---- Cumplimiento del plan --------------------------------------------------- */}
      {!hayActividades ? (
        <Tarjeta titulo="Cumplimiento del plan" icono={CalendarCheck}>
          <DatosInsuficientes
            accion={
              <div>
                <Boton to="/plan" tamano="s" icono={CalendarCheck}>
                  Ir al plan
                </Boton>
              </div>
            }
          >
            No hay actividades del plan en este período. Generá un plan y marcá tus sesiones para ver cuánto cumplís.
          </DatosInsuficientes>
        </Tarjeta>
      ) : (
        <div className="rejilla-dashboard invertida">
          <Tarjeta titulo="Cumplimiento del plan" descripcion="Lo planificado contra lo que hiciste." icono={CalendarCheck}>
            <div className="pila">
              <div className="fila-separada">
                <div>
                  <span className="cifra-hero chica">{cumplimiento.porcentaje === null ? '—' : `${cumplimiento.porcentaje} %`}</span>
                  <p className="texto-suave">
                    {cumplimiento.porcentaje === null
                      ? 'Todavía no venció ninguna actividad.'
                      : `${cumplimiento.cumplidas} de ${cumplimiento.cumplidas + cumplimiento.noCumplidas} actividades vencidas cumplidas`}
                  </p>
                </div>
                <div className="texto-suave numero">
                  Planificado {formatearMinutos(cumplimiento.minutosPlanificados)} · Cumplido {formatearMinutos(cumplimiento.minutosCumplidos)}
                </div>
              </div>
              <BarraApilada
                ariaLabel="Estado de las actividades del plan"
                segmentos={[
                  { clave: 'cumplidas', etiqueta: 'Cumplidas', valor: cumplimiento.cumplidas, color: 'var(--exito)', icono: CheckCircle2 },
                  { clave: 'no', etiqueta: 'No cumplidas', valor: cumplimiento.noCumplidas, color: 'var(--peligro)', icono: XCircle },
                  { clave: 'pendientes', etiqueta: 'Pendientes', valor: cumplimiento.pendientes, color: 'var(--grafico-neutro)', icono: Clock },
                ]}
              />
              {cumplimiento.reprogramadas > 0 && (
                <small>
                  {cumplimiento.reprogramadas} {cumplimiento.reprogramadas === 1 ? 'actividad fue reprogramada' : 'actividades fueron reprogramadas'} por una
                  replanificación y no cuentan como planificadas.
                </small>
              )}
            </div>
          </Tarjeta>

          {cumplimiento.minutosPlanificados + cumplimiento.minutosEstudiados > 0 && (
            <TarjetaGrafico
              titulo="Planificado y estudiado"
              descripcion="Por semana: lo que el plan pedía (ya vencido) y lo que estudiaste."
              icono={ListChecks}
              tabla={{
                columnas: ['Semana del', 'Planificado', 'Estudiado'],
                filas: cumplimiento.porSemana.map((p) => [
                  fechaCorta(p.semana),
                  formatearMinutos(p.minutosPlanificados),
                  formatearMinutos(p.minutosEstudiados),
                ]),
              }}
            >
              <GraficoColumnas
                series={[
                  { nombre: 'Planificado', color: 'var(--grafico-neutro)' },
                  { nombre: 'Estudiado', color: 'var(--primario)' },
                ]}
                datos={cumplimiento.porSemana.map((p) => ({
                  clave: p.semana,
                  etiqueta: fechaCorta(p.semana),
                  valores: [p.minutosPlanificados, p.minutosEstudiados],
                  tooltip: `Semana del ${fechaCorta(p.semana)}: planificado ${formatearMinutos(p.minutosPlanificados)}, estudiado ${formatearMinutos(p.minutosEstudiados)}`,
                }))}
                cadaEtiqueta={Math.max(1, Math.ceil(cumplimiento.porSemana.length / 6))}
                ariaLabel="Tiempo planificado y estudiado por semana"
              />
            </TarjetaGrafico>
          )}
        </div>
      )}

      {/* ---- Progreso por materia ---------------------------------------------------- */}
      <Tarjeta
        titulo="Progreso por materia"
        descripcion="Cuánto avanzaste en las unidades. Lo actualizás en el detalle de cada materia."
        icono={GraduationCap}
      >
        {progreso.length === 0 ? (
          <DatosInsuficientes
            accion={
              <div>
                <Boton to="/materias" tamano="s" icono={BookOpen}>
                  Ir a Materias
                </Boton>
              </div>
            }
          >
            No hay materias en curso para mostrar. Cargá tus materias con sus unidades.
          </DatosInsuficientes>
        ) : (
          <div className="rejilla-auto progreso-materias">
            {progreso.map((materia) => (
              <div key={materia.materiaId} className={`progreso-materia ${claseMateria(materia.materiaId)}`}>
                <div className="progreso-materia-cabecera">
                  <InsigniaMateria materia={{ id: materia.materiaId, nombre: materia.materiaNombre }} />
                  <div>
                    <strong>{materia.materiaNombre}</strong>
                    <small>
                      {materia.unidades.length === 0
                        ? 'Sin unidades cargadas'
                        : `${materia.unidades.length} ${materia.unidades.length === 1 ? 'unidad' : 'unidades'}`}
                    </small>
                  </div>
                  <span className="progreso-porcentaje numero">{materia.progresoPromedio === null ? '—' : `${materia.progresoPromedio} %`}</span>
                </div>
                {materia.progresoPromedio !== null && (
                  <Progreso valor={materia.progresoPromedio} color="var(--mc)" etiqueta={`Progreso de ${materia.materiaNombre}`} />
                )}
                <ul className="progreso-unidades">
                  {materia.unidades.map((unidad) => (
                    <li key={unidad.unidadId}>
                      <span>{unidad.nombre}</span>
                      <span className="progreso-unidad-barra">
                        <Progreso valor={unidad.progreso} color="var(--mc)" etiqueta={`Progreso de ${unidad.nombre}`} />
                      </span>
                      <small className="numero">{unidad.progreso} %</small>
                    </li>
                  ))}
                </ul>
              </div>
            ))}
          </div>
        )}
      </Tarjeta>

      {/* ---- Notas ---------------------------------------------------------------------------- */}
      {!hayNotas ? (
        <Tarjeta titulo="Notas" icono={LineChart}>
          <DatosInsuficientes>
            Todavía no cargaste notas. Registrá la nota de tus evaluaciones (y la nota final al cerrar cada materia) en el
            detalle de cada materia.
          </DatosInsuficientes>
        </Tarjeta>
      ) : (
        <div className="rejilla-dashboard">
          <TarjetaGrafico
            titulo="Evolución de tus notas"
            descripcion="Evaluaciones rendidas en el período."
            icono={LineChart}
            tabla={{
              columnas: ['Fecha', 'Evaluación', 'Materia', 'Nota'],
              filas: notas.evolucion.map((n) => [fechaCorta(n.fecha), n.titulo, n.materiaNombre, decimal(n.nota)]),
            }}
          >
            {notas.evolucion.length === 0 ? (
              <DatosInsuficientes>No hay notas de evaluaciones en este período. Probá con un período más largo.</DatosInsuficientes>
            ) : (
              <GraficoLinea
                ariaLabel={`Evolución de las notas: ${notas.evolucion.length} evaluaciones, promedio ${decimal(notas.promedioEvaluaciones)}`}
                puntos={notas.evolucion.map((n, i) => ({
                  clave: `${n.fecha}-${i}`,
                  fecha: n.fecha,
                  valor: Number(n.nota),
                  tooltip: `${n.titulo} · ${n.materiaNombre} · ${fechaCorta(n.fecha)}: ${decimal(n.nota)}`,
                }))}
              />
            )}
          </TarjetaGrafico>

          <Tarjeta titulo="Resumen de notas" icono={GraduationCap}>
            <div className="pila">
              <div className="rejilla-2 compacta-2">
                <Cifra valor={decimal(notas.promedioFinales, 2)} etiqueta="Promedio de notas finales" detalle={notas.promedioFinales === null ? 'Sin materias cerradas' : undefined} />
                <Cifra
                  valor={`${notas.materiasAprobadas} / ${notas.materiasDesaprobadas}`}
                  etiqueta="Materias aprobadas / desaprobadas"
                />
              </div>
              {notas.porMateria.length > 0 && (
                <div className="pila-s">
                  <h4>Promedio por materia</h4>
                  <BarrasHorizontales
                    ariaLabel="Promedio de notas por materia"
                    maximo={10}
                    items={notas.porMateria.map((m) => ({
                      clave: m.materiaId,
                      etiqueta: m.materiaNombre,
                      valor: Number(m.promedio),
                      texto: `${decimal(m.promedio)} (${m.evaluaciones})`,
                      clase: claseMateria(m.materiaId),
                    }))}
                  />
                </div>
              )}
            </div>
          </Tarjeta>
        </div>
      )}
    </div>
  )
}

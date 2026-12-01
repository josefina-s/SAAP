import { ArrowLeft, ArrowRight, ListChecks, Sparkles, WandSparkles } from 'lucide-react'
import { Link } from 'react-router-dom'
import SelectorMateriasPlan from './SelectorMateriasPlan'
import Aviso from './ui/Aviso'
import Boton from './ui/Boton'
import Campo from './ui/Campo'
import Esqueleto from './ui/Esqueleto'
import Segmentado from './ui/Segmentado'
import Tarjeta from './ui/Tarjeta'
import { ahoraBuenosAires } from '../utils/fechas'
import { TIPOS } from '../utils/tiposPlan'

// Cómo se arma el plan: solo (con todas las materias) o eligiendo materias y temas.
const ALCANCES = [
  {
    valor: 'AUTOMATICO',
    etiqueta: 'Automático',
    icono: WandSparkles,
    detalle: 'SAAP incluye todas tus materias en curso.',
  },
  {
    valor: 'PERSONALIZADO',
    etiqueta: 'Personalizado',
    icono: ListChecks,
    detalle: 'Elegís qué materias y qué temas incluir en el plan.',
  },
]

const NOMBRES_PASOS = ['Tipo', 'Alcance', 'Parámetros', 'Vista previa']

// Indicador de los cuatro pasos del asistente (el cuarto es la vista previa).
export function PasosPlan({ actual }) {
  return (
    <ol className="pasos-plan" aria-label="Pasos para armar el plan">
      {NOMBRES_PASOS.map((nombre, i) => (
        <li
          key={nombre}
          className={i + 1 === actual ? 'actual' : i + 1 < actual ? 'hecho' : ''}
          aria-current={i + 1 === actual ? 'step' : undefined}
        >
          <span className="paso-numero">{i + 1}</span>
          {nombre}
        </li>
      ))}
    </ol>
  )
}

// Errores del paso 3 que se pueden detectar sin ir al backend (que igual valida todo).
function erroresDeParametros({ tipo, fechaInicio, fechaFin, horasDia, horasSemana }) {
  const errores = []
  const hoy = ahoraBuenosAires().slice(0, 10)
  if (fechaInicio && fechaInicio < hoy) {
    errores.push('La fecha de inicio no puede ser anterior a hoy.')
  }
  if (tipo === 'APRENDIZAJE' && fechaFin && fechaFin < (fechaInicio || hoy)) {
    errores.push('La fecha de fin no puede ser anterior a la de inicio.')
  }
  if (horasDia !== '' && (Number(horasDia) < 0.5 || Number(horasDia) > 24)) {
    errores.push('Las horas por día tienen que estar entre 0,5 y 24.')
  }
  if (horasSemana !== '' && (Number(horasSemana) < 0.5 || Number(horasSemana) > 168)) {
    errores.push('Las horas por semana tienen que estar entre 0,5 y 168.')
  }
  if (horasDia !== '' && horasSemana !== '' && Number(horasSemana) < Number(horasDia)) {
    errores.push('Las horas por semana no pueden ser menos que las horas por día.')
  }
  return errores
}

// CU-03, pasos 1 a 3 del asistente: tipo de plan, alcance y parámetros. El paso 4
// (vista previa con el informe de viabilidad y el calendario) lo muestra PlanPage
// con la propuesta que devuelve el backend.
//   valores / onCambiar: lo que se completó hasta ahora y cómo modificarlo
//   materias: las materias en curso (null mientras cargan)
//   onGenerar: pide la propuesta (paso 4)
export default function AsistentePlan({ valores, onCambiar, materias, onGenerar, ocupado, hayPlan }) {
  const { paso, tipo, alcance, seleccion, fechaInicio, fechaFin, horasDia, horasSemana } = valores
  const personalizado = alcance === 'PERSONALIZADO'
  const sinElegir = paso === 2 && personalizado && Object.keys(seleccion).length === 0
  const errores = paso === 3 ? erroresDeParametros(valores) : []
  const hoy = ahoraBuenosAires().slice(0, 10)

  return (
    <Tarjeta
      titulo={hayPlan ? 'Generar un plan nuevo' : 'Armemos tu plan'}
      icono={Sparkles}
      descripcion={
        hayPlan
          ? 'Al confirmar un plan nuevo, el vigente pasa a reemplazado.'
          : 'SAAP usa tus materias, tus fechas de examen y tu disponibilidad. Seguí los cuatro pasos.'
      }
    >
      <div className="formulario">
        <PasosPlan actual={paso} />

        {paso === 1 && (
          <>
            <Segmentado
              variante="tarjetas"
              etiqueta="Tipo de plan"
              valor={tipo}
              onCambiar={(nuevo) => onCambiar({ tipo: nuevo })}
              opciones={TIPOS}
            />
            <p className="texto-suave">
              {tipo === 'POR_EXAMEN'
                ? 'Cada materia se prepara para una evaluación: el estudio se concentra antes de la fecha y los últimos días se dedican a repasar.'
                : 'Se estudia cada materia 2 o 3 veces por semana, con repasos cortos de cada tema unos días después de verlo.'}
            </p>
          </>
        )}

        {paso === 2 && (
          <>
            <Segmentado
              variante="tarjetas"
              etiqueta="Cómo armar el plan"
              valor={alcance}
              onCambiar={(nuevo) => onCambiar({ alcance: nuevo })}
              opciones={ALCANCES}
            />
            {personalizado && materias === null && <Esqueleto alto={120} />}
            {personalizado && materias !== null && materias.length === 0 && (
              <Aviso tono="info">
                <p>
                  No tenés materias en curso. Cargalas en <Link to="/materias">Materias</Link> para armar tu plan.
                </p>
              </Aviso>
            )}
            {personalizado && materias !== null && materias.length > 0 && (
              <SelectorMateriasPlan
                materias={materias}
                tipo={tipo}
                seleccion={seleccion}
                onCambiar={(nueva) => onCambiar({ seleccion: nueva })}
              />
            )}
          </>
        )}

        {paso === 3 && (
          <>
            <div className="campos-linea">
              <Campo etiqueta="Empezar el" ayuda="Si lo dejás vacío, empieza hoy.">
                <input type="date" min={hoy} value={fechaInicio} onChange={(e) => onCambiar({ fechaInicio: e.target.value })} />
              </Campo>
              {tipo === 'APRENDIZAJE' && (
                <Campo etiqueta="Terminar el" ayuda="Si lo dejás vacío, el plan dura 4 semanas.">
                  <input
                    type="date"
                    min={fechaInicio || hoy}
                    value={fechaFin}
                    onChange={(e) => onCambiar({ fechaFin: e.target.value })}
                  />
                </Campo>
              )}
            </div>
            <div className="campos-linea">
              <Campo etiqueta="Máximo de horas por día" ayuda="Opcional. Si no ponés nada, se usa todo tu tiempo libre.">
                <input
                  type="number"
                  min="0.5"
                  max="24"
                  step="0.5"
                  value={horasDia}
                  onChange={(e) => onCambiar({ horasDia: e.target.value })}
                />
              </Campo>
              <Campo etiqueta="Máximo de horas por semana" ayuda="Opcional.">
                <input
                  type="number"
                  min="0.5"
                  max="168"
                  step="0.5"
                  value={horasSemana}
                  onChange={(e) => onCambiar({ horasSemana: e.target.value })}
                />
              </Campo>
            </div>
            {errores.length > 0 && (
              <Aviso tono="error">
                <ul>
                  {errores.map((e) => (
                    <li key={e}>{e}</li>
                  ))}
                </ul>
              </Aviso>
            )}
          </>
        )}

        <div className="fila">
          {paso > 1 && (
            <Boton variante="secundario" icono={ArrowLeft} disabled={ocupado} onClick={() => onCambiar({ paso: paso - 1 })}>
              Atrás
            </Boton>
          )}
          {paso < 3 && (
            <Boton icono={ArrowRight} disabled={sinElegir} onClick={() => onCambiar({ paso: paso + 1 })}>
              Siguiente
            </Boton>
          )}
          {paso === 3 && (
            <Boton icono={Sparkles} cargando={ocupado} disabled={errores.length > 0} onClick={onGenerar}>
              Ver vista previa
            </Boton>
          )}
        </div>
      </div>
    </Tarjeta>
  )
}

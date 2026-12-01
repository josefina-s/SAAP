import { Link } from 'react-router-dom'
import Aviso from './ui/Aviso'
import Etiqueta from './ui/Etiqueta'
import Tarjeta from './ui/Tarjeta'
import { claseMateria } from '../utils/colores'
import { fechaCorta } from '../utils/fechas'
import { formatearHoras } from '../utils/estudio'

// Cómo se muestra cada estado de viabilidad que calcula el motor.
const ESTADOS = {
  OK: { tono: 'exito', texto: 'Alcanza' },
  AJUSTADO: { tono: 'aviso', texto: 'Ajustado' },
  SOBRECARGA: { tono: 'peligro', texto: 'No alcanza' },
}

// Viabilidad del plan (CU-03 paso 4): por cada evaluación (o por cada materia, en un
// plan por aprendizaje), cuántas horas hacen falta y cuántas tiene disponibles el estudiante.
//   informe: lista de InformeObjetivoResponse
//   vigente: es el informe del plan vigente (no de una propuesta): el consejo no habla de "confirmar"
export function InformeViabilidad({ informe, vigente = false }) {
  if (!informe || informe.length === 0) {
    return null
  }
  const hayProblema = informe.some((i) => i.estado === 'SOBRECARGA')
  return (
    <Tarjeta
      titulo="¿Llegás a todo?"
      descripcion="Horas que necesita cada objetivo frente a las que tenés libres hasta su fecha."
    >
      <div className="tabla-datos">
        <table className="tabla-informe">
          <thead>
            <tr>
              <th>Objetivo</th>
              <th>Necesarias</th>
              <th>Disponibles</th>
              <th>Faltan</th>
              <th>Estado</th>
            </tr>
          </thead>
          <tbody>
            {informe.map((fila) => {
              const estado = ESTADOS[fila.estado] ?? ESTADOS.OK
              return (
                <tr key={`${fila.materiaId}-${fila.evaluacionId ?? 'periodo'}`} className={claseMateria(fila.materiaId)}>
                  <td>
                    <span className="punto-materia" /> <strong>{fila.materiaNombre}</strong>
                    <small className="linea-aparte">
                      {fila.evaluacionTitulo}
                      {fila.evaluacionId != null && fila.fechaEvaluacion && ` · ${fechaCorta(fila.fechaEvaluacion)}`}
                    </small>
                  </td>
                  <td className="numero">{formatearHoras(fila.horasNecesarias)}</td>
                  <td className="numero">{formatearHoras(fila.horasDisponibles)}</td>
                  <td className="numero">{Number(fila.horasFaltantes) > 0 ? formatearHoras(fila.horasFaltantes) : '—'}</td>
                  <td>
                    <Etiqueta tono={estado.tono}>{estado.texto}</Etiqueta>
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>
      {hayProblema && (
        <p className="texto-suave">
          Podés <Link to="/disponibilidad">ampliar tu disponibilidad</Link>
          {vigente ? ' o cambiar la evaluación objetivo.' : ', subir el máximo de horas o elegir menos materias antes de confirmar.'}
        </p>
      )}
    </Tarjeta>
  )
}

// Lo que el motor dejó afuera del plan y por qué (por ejemplo, una materia sin evaluación futura).
export function AvisosDelPlan({ avisos }) {
  if (!avisos || avisos.length === 0) {
    return null
  }
  return (
    <Aviso tono="aviso" titulo="Quedó afuera del plan">
      <ul>
        {avisos.map((aviso) => (
          <li key={aviso}>{aviso}</li>
        ))}
      </ul>
    </Aviso>
  )
}

// Plan por aprendizaje: las horas y los temas que corresponden a cada materia en cada semana.
export function MetasSemanales({ metas }) {
  if (!metas || metas.length === 0) {
    return null
  }
  const semanas = []
  for (const meta of metas) {
    let grupo = semanas.find((s) => s.semana === meta.semana)
    if (!grupo) {
      grupo = { semana: meta.semana, metas: [] }
      semanas.push(grupo)
    }
    grupo.metas.push(meta)
  }
  return (
    <Tarjeta titulo="Metas semanales" descripcion="Cuánto estudiar de cada materia por semana y qué temas avanzar.">
      <ul className="metas-semanales">
        {semanas.map((grupo) => (
          <li key={grupo.semana}>
            <strong>Semana del {fechaCorta(grupo.semana)}</strong>
            <ul>
              {grupo.metas.map((meta) => (
                <li key={meta.materiaId} className={claseMateria(meta.materiaId)}>
                  <span className="punto-materia" />
                  <span>
                    <strong>{meta.materiaNombre}</strong> · {formatearHoras(meta.horas)}
                    {meta.unidades.length > 0 && (
                      <small className="linea-aparte">{meta.unidades.map((u) => u.nombre).join(', ')}</small>
                    )}
                  </span>
                </li>
              ))}
            </ul>
          </li>
        ))}
      </ul>
    </Tarjeta>
  )
}

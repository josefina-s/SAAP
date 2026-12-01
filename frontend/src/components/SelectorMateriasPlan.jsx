import { Link } from 'react-router-dom'
import Boton from './ui/Boton'
import Campo from './ui/Campo'
import Casilla from './ui/Casilla'
import Etiqueta from './ui/Etiqueta'
import { claseMateria } from '../utils/colores'
import { fechaCorta } from '../utils/fechas'
import { evaluacionesFuturas } from '../utils/tiposPlan'

// Plan personalizado: el estudiante elige qué materias y qué temas (unidades)
// entran en el plan y, en un plan por examen, para qué evaluación se prepara
// cada materia. (El tipo de plan se elige aparte y vale para todo el plan.)
//
//   materias: las materias en curso (con sus unidades y evaluaciones)
//   tipo: 'POR_EXAMEN' o 'APRENDIZAJE'; solo el plan por examen pide evaluación objetivo
//   seleccion: { [materiaId]: { unidadIds, evaluacionId } }; una materia que no está
//              en el objeto no se eligió
//   onCambiar: recibe la nueva selección
export default function SelectorMateriasPlan({ materias, tipo, seleccion, onCambiar }) {
  const porExamen = tipo === 'POR_EXAMEN'

  // Una materia sin temas cargados no se puede planificar: el plan reparte el estudio por tema.
  const elegibles = materias.filter((m) => m.unidades.length > 0)

  // Al elegir una materia entran todos sus temas (después se pueden destildar)
  // y queda preseleccionada su próxima evaluación.
  function seleccionInicial(materia) {
    return {
      unidadIds: materia.unidades.map((u) => u.id),
      evaluacionId: evaluacionesFuturas(materia)[0]?.id ?? null,
    }
  }

  function elegirMateria(materia, marcada) {
    const siguiente = { ...seleccion }
    if (marcada) {
      siguiente[materia.id] = seleccionInicial(materia)
    } else {
      delete siguiente[materia.id]
    }
    onCambiar(siguiente)
  }

  function elegirTema(materia, unidadId, marcado) {
    const actual = seleccion[materia.id]
    const unidadIds = marcado ? [...actual.unidadIds, unidadId] : actual.unidadIds.filter((id) => id !== unidadId)
    const siguiente = { ...seleccion }
    if (unidadIds.length === 0) {
      delete siguiente[materia.id] // sin ningún tema, la materia deja de estar elegida
    } else {
      siguiente[materia.id] = { ...actual, unidadIds }
    }
    onCambiar(siguiente)
  }

  function elegirEvaluacion(materia, evaluacionId) {
    onCambiar({ ...seleccion, [materia.id]: { ...seleccion[materia.id], evaluacionId: Number(evaluacionId) } })
  }

  function elegirTodas() {
    const todas = {}
    elegibles.forEach((m) => {
      todas[m.id] = seleccion[m.id] ?? seleccionInicial(m)
    })
    onCambiar(todas)
  }

  const cantidad = Object.keys(seleccion).length

  return (
    <div className="selector-plan">
      <div className="selector-plan-cabecera">
        <p className="texto-suave" aria-live="polite">
          {cantidad === 0
            ? 'Elegí al menos una materia.'
            : `${cantidad} ${cantidad === 1 ? 'materia elegida' : 'materias elegidas'}.`}
        </p>
        <div className="fila">
          <Boton variante="fantasma" tamano="s" type="button" onClick={elegirTodas}>
            Elegir todas
          </Boton>
          <Boton variante="fantasma" tamano="s" type="button" disabled={cantidad === 0} onClick={() => onCambiar({})}>
            Quitar todas
          </Boton>
        </div>
      </div>

      <ul className="selector-plan-lista">
        {materias.map((materia) => {
          const elegida = seleccion[materia.id]
          const futuras = evaluacionesFuturas(materia)
          return (
            <li key={materia.id} className={`materia-elegible ${claseMateria(materia.id)}${elegida ? ' elegida' : ''}`}>
              <div className="materia-elegible-cabecera">
                {materia.unidades.length === 0 ? (
                  <strong>{materia.nombre}</strong>
                ) : (
                  <Casilla marcada={Boolean(elegida)} onCambiar={(marcada) => elegirMateria(materia, marcada)}>
                    <strong>{materia.nombre}</strong>
                  </Casilla>
                )}
                {elegida && (
                  <small className="texto-suave">
                    {elegida.unidadIds.length} de {materia.unidades.length} temas
                  </small>
                )}
                {materia.unidades.length === 0 && <Etiqueta tono="aviso">Sin temas cargados</Etiqueta>}
                {porExamen && futuras.length === 0 && materia.unidades.length > 0 && (
                  <Etiqueta tono="aviso">Sin evaluación próxima</Etiqueta>
                )}
              </div>

              {materia.unidades.length === 0 && (
                <p className="texto-suave">
                  Para incluirla en el plan, cargale temas desde <Link to={`/materias/${materia.id}`}>su ficha</Link>.
                </p>
              )}

              {elegida && (
                <div className="materia-elegible-detalle">
                  {porExamen && futuras.length > 0 && (
                    <Campo etiqueta="Evaluación para la que te preparás" className="campo-evaluacion">
                      <select
                        value={elegida.evaluacionId ?? ''}
                        onChange={(e) => elegirEvaluacion(materia, e.target.value)}
                      >
                        {futuras.map((evaluacion, indice) => (
                          <option key={evaluacion.id} value={evaluacion.id}>
                            {evaluacion.titulo} · {fechaCorta(evaluacion.fecha)}
                            {indice === 0 ? ' (la próxima)' : ''}
                          </option>
                        ))}
                      </select>
                    </Campo>
                  )}
                  <ul className="temas-elegibles">
                    {materia.unidades.map((unidad) => (
                      <li key={unidad.id}>
                        <Casilla
                          marcada={elegida.unidadIds.includes(unidad.id)}
                          onCambiar={(marcado) => elegirTema(materia, unidad.id, marcado)}
                        >
                          {unidad.nombre} <small className="texto-suave">· {unidad.progreso}%</small>
                        </Casilla>
                      </li>
                    ))}
                  </ul>
                </div>
              )}
            </li>
          )
        })}
      </ul>
    </div>
  )
}

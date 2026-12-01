import { BookOpen, CalendarDays, Plus } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { toast } from 'sonner'
import { crearMateria, listarMaterias } from '../api/materias'
import FormularioMateria from '../components/FormularioMateria'
import MensajeError from '../components/MensajeError'
import Boton from '../components/ui/Boton'
import Dialogo from '../components/ui/Dialogo'
import EncabezadoPagina from '../components/ui/EncabezadoPagina'
import EstadoVacio from '../components/ui/EstadoVacio'
import Esqueleto from '../components/ui/Esqueleto'
import EtiquetaEstadoMateria from '../components/EtiquetaEstadoMateria'
import Etiqueta from '../components/ui/Etiqueta'
import InsigniaMateria from '../components/ui/InsigniaMateria'
import Interruptor from '../components/ui/Interruptor'
import Progreso from '../components/ui/Progreso'
import Tarjeta from '../components/ui/Tarjeta'
import { claseMateria } from '../utils/colores'
import { diasHasta, textoDias } from '../utils/fechas'

function TarjetaMateria({ materia }) {
  const unidades = materia.unidades
  const progreso = unidades.length ? Math.round(unidades.reduce((suma, u) => suma + u.progreso, 0) / unidades.length) : null
  const proxima = materia.evaluaciones
    .filter((e) => e.nota == null && diasHasta(e.fecha) >= 0)
    .sort((a, b) => a.fecha.localeCompare(b.fecha))[0]

  return (
    <Tarjeta to={`/materias/${materia.id}`} className={`tarjeta-materia ${claseMateria(materia.id)}`}>
      <div className="materia-cabecera">
        <InsigniaMateria materia={materia} />
        <div>
          <h3>{materia.nombre}</h3>
          <small>{materia.profesor || 'Sin profesor cargado'}</small>
        </div>
      </div>

      <div className="fila">
        <EtiquetaEstadoMateria materia={materia} />
        {materia.periodo && <Etiqueta>{materia.periodo}</Etiqueta>}
        {materia.dificultad && <Etiqueta>Dificultad {materia.dificultad}/5</Etiqueta>}
      </div>

      {progreso !== null ? (
        <div className="pila-s">
          <div className="fila-separada">
            <small>Progreso de las unidades</small>
            <small className="numero">{progreso}%</small>
          </div>
          <Progreso valor={progreso} color="var(--mc)" etiqueta={`Progreso de ${materia.nombre}`} />
        </div>
      ) : (
        <small>Sin unidades cargadas</small>
      )}

      {proxima && (
        <div className="fila texto-suave">
          <CalendarDays size={16} />
          <span>
            {proxima.titulo} · {textoDias(diasHasta(proxima.fecha))}
          </span>
        </div>
      )}
    </Tarjeta>
  )
}

// CU-02: listado de materias y alta de una nueva.
export default function MateriasPage() {
  const [materias, setMaterias] = useState([])
  const [incluirArchivadas, setIncluirArchivadas] = useState(false)
  const [error, setError] = useState(null)
  const [cargando, setCargando] = useState(true)
  const [formularioAbierto, setFormularioAbierto] = useState(false)

  const cargarMaterias = useCallback(() => {
    setCargando(true)
    listarMaterias(incluirArchivadas)
      .then(setMaterias)
      .catch(setError)
      .finally(() => setCargando(false))
  }, [incluirArchivadas])

  useEffect(() => {
    cargarMaterias()
  }, [cargarMaterias])

  async function manejarCrear(materia) {
    await crearMateria(materia)
    setFormularioAbierto(false)
    toast.success('Materia creada')
    cargarMaterias()
  }

  const botonNueva = (
    <Boton icono={Plus} onClick={() => setFormularioAbierto(true)}>
      Nueva materia
    </Boton>
  )

  return (
    <div className="pagina">
      <EncabezadoPagina
        titulo="Materias"
        subtitulo="Tus materias con sus unidades y evaluaciones: con eso se arma tu plan."
        acciones={
          <>
            <Interruptor activo={incluirArchivadas} onCambiar={setIncluirArchivadas}>
              Incluir archivadas
            </Interruptor>
            {botonNueva}
          </>
        }
      />

      <MensajeError error={error} />

      {cargando && (
        <div className="rejilla-auto">
          <Esqueleto alto={190} />
          <Esqueleto alto={190} />
          <Esqueleto alto={190} />
        </div>
      )}

      {!cargando && materias.length === 0 && (
        <EstadoVacio
          icono={BookOpen}
          titulo="Todavía no cargaste ninguna materia"
          accion={botonNueva}
        >
          Cargá tus materias con sus unidades y las fechas de parciales y finales. Con eso SAAP puede armar tu plan de
          estudio.
        </EstadoVacio>
      )}

      {!cargando && materias.length > 0 && (
        <div className="rejilla-auto">
          {materias.map((materia) => (
            <TarjetaMateria key={materia.id} materia={materia} />
          ))}
        </div>
      )}

      <Dialogo
        abierto={formularioAbierto}
        onCambiar={setFormularioAbierto}
        titulo="Nueva materia"
        descripcion="Podés cargar las unidades y evaluaciones ahora o más adelante."
        ancho={680}
      >
        <FormularioMateria onCrear={manejarCrear} onCancelar={() => setFormularioAbierto(false)} />
      </Dialogo>
    </div>
  )
}

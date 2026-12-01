import { Library, Plus, Search } from 'lucide-react'
import { useCallback, useEffect, useMemo, useState } from 'react'
import { toast } from 'sonner'
import { listarMateriales, obtenerCorpus } from '../api/materiales'
import FormularioMaterial from './FormularioMaterial'
import ListaMaterial from './ListaMaterial'
import MensajeError from './MensajeError'
import Boton from './ui/Boton'
import Campo from './ui/Campo'
import Casilla from './ui/Casilla'
import Dialogo from './ui/Dialogo'
import EstadoVacio from './ui/EstadoVacio'
import Esqueleto from './ui/Esqueleto'
import Tarjeta from './ui/Tarjeta'

const ESPERA_BUSQUEDA_MS = 300

// CU-08: el material de estudio con su buscador y el botón «Agregar material». Se usa de dos
// maneras: dentro del detalle de una materia (materiaFija) o en la pantalla de Material, con
// el de todas las materias y un filtro.
//   materias: [{ id, nombre, unidades, ... }]
export default function PanelMaterial({ materias, materiaFija }) {
  const [materiales, setMateriales] = useState(null)
  const [error, setError] = useState(null)
  const [texto, setTexto] = useState('')
  const [buscado, setBuscado] = useState('')
  const [materiaFiltro, setMateriaFiltro] = useState('')
  const [agregando, setAgregando] = useState(false)
  const [soloEnCorpus, setSoloEnCorpus] = useState(false)
  const [corpus, setCorpus] = useState(null) // { materiales, fragmentos }, o false si no se pudo consultar

  const materiaId = materiaFija ? materiaFija.id : materiaFiltro
  const materiasPorId = useMemo(() => Object.fromEntries(materias.map((m) => [m.id, m])), [materias])

  // La búsqueda se manda cuando la persona deja de escribir un momento.
  useEffect(() => {
    const espera = setTimeout(() => setBuscado(texto), ESPERA_BUSQUEDA_MS)
    return () => clearTimeout(espera)
  }, [texto])

  // El resumen del corpus es de todo el estudiante (no depende de la materia ni de la búsqueda). Si Qdrant
  // no responde, el resumen no se muestra pero el material se sigue viendo.
  const cargarCorpus = useCallback(async () => {
    try {
      setCorpus(await obtenerCorpus())
    } catch {
      setCorpus(false)
    }
  }, [])

  const cargar = useCallback(async () => {
    try {
      setMateriales(await listarMateriales({ materiaId, q: buscado }))
      setError(null)
    } catch (err) {
      setError(err)
    }
    cargarCorpus()
  }, [materiaId, buscado, cargarCorpus])

  useEffect(() => {
    cargar()
  }, [cargar])

  // agregarAlCorpus: si el formulario tenía marcada la casilla. El material se guarda siempre; si no se pudo
  // agregar al corpus se avisa y se puede reintentar desde la lista.
  function guardado(materiales, { agregarAlCorpus = false } = {}) {
    setAgregando(false)
    toast.success(
      materiales.length === 1
        ? `«${materiales[0].titulo}» se guardó en el material de estudio.`
        : `Se guardaron ${materiales.length} materiales de estudio.`,
    )
    if (agregarAlCorpus) {
      const sinCorpus = materiales.filter((m) => m.archivo && m.indexado !== 'EN_CORPUS')
      if (sinCorpus.length === 0) {
        toast.success(materiales.length === 1 ? 'Se agregó a la biblioteca del asistente.' : 'Se agregaron a la biblioteca del asistente.')
        // Archivos que quedaron en la biblioteca pero con partes que no se pudieron leer (por ejemplo, páginas que son imágenes)
        materiales
          .filter((m) => m.indexado === 'EN_CORPUS' && m.indexadoMotivo)
          .forEach((m) => toast.warning(`«${m.titulo}»: ${m.indexadoMotivo}`, { duration: 12000 }))
      } else {
        toast.warning(
          sinCorpus[0].indexadoMotivo ||
            `Se guardó, pero no se pudo agregar a la biblioteca (${sinCorpus.map((m) => m.titulo).join(', ')}). Podés agregarlo desde la lista.`,
        )
      }
    }
    cargar()
  }

  const hayFiltros = buscado.trim() !== '' || (!materiaFija && materiaFiltro !== '') || soloEnCorpus
  // «Solo en el corpus»: se filtra en el navegador sobre lo que ya llegó.
  const visibles = materiales ? (soloEnCorpus ? materiales.filter((m) => m.indexado === 'EN_CORPUS') : materiales) : null

  return (
    <Tarjeta
      titulo="Material de estudio"
      icono={Library}
      descripcion="Apuntes, guías, videos y enlaces. Los archivos quedan guardados en tu computadora."
      acciones={
        <Boton tamano="s" icono={Plus} onClick={() => setAgregando(true)} disabled={materias.length === 0}>
          Agregar material
        </Boton>
      }
    >
      {corpus && (
        <div className="corpus-resumen">
          <strong>
            Tu biblioteca del asistente: {corpus.materiales} {corpus.materiales === 1 ? 'material' : 'materiales'}
          </strong>
          <small>El asistente solo explica temas con los materiales que están en la biblioteca.</small>
        </div>
      )}
      {corpus === false && (
        <div className="corpus-resumen">
          <small>No se pudo consultar la biblioteca del asistente en este momento (la base vectorial no responde). El material sigue disponible.</small>
        </div>
      )}

      <div className="material-filtros">
        <Campo etiqueta="Buscar" icono={Search}>
          <input type="search" value={texto} onChange={(e) => setTexto(e.target.value)} placeholder="Por título, etiqueta o nombre de archivo" />
        </Campo>
        {!materiaFija && (
          <Campo etiqueta="Materia">
            <select value={materiaFiltro} onChange={(e) => setMateriaFiltro(e.target.value)}>
              <option value="">Todas las materias</option>
              {materias.map((m) => (
                <option key={m.id} value={m.id}>
                  {m.nombre}
                </option>
              ))}
            </select>
          </Campo>
        )}
      </div>

      <div className="material-solo-corpus">
        <Casilla marcada={soloEnCorpus} onCambiar={setSoloEnCorpus}>
          Solo en la biblioteca
        </Casilla>
      </div>

      <MensajeError error={error} />
      {materiales === null && !error && <Esqueleto alto={90} />}

      {visibles && visibles.length === 0 && (
        <EstadoVacio icono={Library} titulo={hayFiltros ? 'No hay material con ese filtro' : 'Todavía no cargaste material'}>
          {hayFiltros ? 'Probá con otra palabra o quitá los filtros.' : 'Subí un apunte, un video o un enlace con «Agregar material».'}
        </EstadoVacio>
      )}

      {visibles && visibles.length > 0 && (
        <ListaMaterial
          materiales={visibles}
          materiasPorId={materiasPorId}
          mostrarMateria={!materiaFija}
          onEliminado={cargar}
          onIndexado={cargar}
        />
      )}

      <Dialogo
        abierto={agregando}
        onCambiar={setAgregando}
        titulo="Agregar material"
        descripcion="Subí un archivo o vinculá un video o un enlace a tu materia."
        ancho={560}
      >
        <FormularioMaterial
          materias={materias}
          materiaIdInicial={materiaFija ? materiaFija.id : materiaFiltro || undefined}
          onGuardado={guardado}
          onCancelar={() => setAgregando(false)}
        />
      </Dialogo>
    </Tarjeta>
  )
}

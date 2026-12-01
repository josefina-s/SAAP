import { DatabaseZap, Download, Eye, ExternalLink, RefreshCw, Trash2, Unplug } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { toast } from 'sonner'
import { agregarAlCorpus, eliminarMaterial, obtenerArchivo, quitarDelCorpus } from '../api/materiales'
import { claseMateria } from '../utils/colores'
import { fechaCorta } from '../utils/fechas'
import { duracionLegible, esImagen, etiquetaIndexado, iconoDeMaterial, tamanioLegible } from '../utils/material'
import MensajeError from './MensajeError'
import Boton from './ui/Boton'
import Dialogo from './ui/Dialogo'
import Etiqueta from './ui/Etiqueta'
import VisorPdf from './VisorPdf'

// Baja el Blob como archivo (con una URL temporal y un enlace invisible).
function guardarComoArchivo(blob, nombre) {
  const direccion = URL.createObjectURL(blob)
  const enlace = document.createElement('a')
  enlace.href = direccion
  enlace.download = nombre
  document.body.appendChild(enlace)
  enlace.click()
  enlace.remove()
  setTimeout(() => URL.revokeObjectURL(direccion), 1000)
}

// Detalle de un material: de dónde es, su tamaño o sitio, y cuándo se cargó.
function detalle(material, materia, unidad) {
  const partes = []
  if (materia) partes.push(materia.nombre)
  if (unidad) partes.push(`Unidad ${unidad.orden}: ${unidad.nombre}`)
  if (material.archivo) partes.push(`${material.archivo.extension.toUpperCase()} · ${tamanioLegible(material.archivo.tamanioKb)}`)
  if (material.enlace) {
    partes.push(material.enlace.dominio)
    if (material.enlace.duracionMin) partes.push(duracionLegible(material.enlace.duracionMin))
  }
  partes.push(fechaCorta(material.fechaCarga))
  return partes.join(' · ')
}

// CU-08: lista del material de estudio con sus acciones: ver dentro del sistema (los PDF con el
// visor de VisorPdf y las imágenes en una ventana; el resto solo se descarga), descargar y eliminar.
//   materiasPorId: { [id]: materia } para mostrar a qué materia pertenece cada material
//   mostrarMateria: false cuando la lista ya está dentro de una materia
//   onIndexado: se llama después de agregar o quitar un material del corpus, para volver a cargar la lista
// Corpus de conocimiento: cada archivo muestra su estado y el botón que corresponde («Agregar al corpus»,
// «Quitar del corpus» o «Reintentar»). Los videos, enlaces y archivos sin texto no se pueden agregar: el
// botón queda deshabilitado y se explica por qué.
export default function ListaMaterial({ materiales, materiasPorId, mostrarMateria, onEliminado, onIndexado }) {
  const [visor, setVisor] = useState(null) // { material, blob, direccion }
  const [aEliminar, setAEliminar] = useState(null)
  const [aQuitar, setAQuitar] = useState(null) // material que se va a quitar del corpus (pide confirmación)
  const [ocupado, setOcupado] = useState(null) // id del material en proceso (ver, descargar)
  const [enCorpus, setEnCorpus] = useState([]) // ids de los materiales que se están agregando o quitando del corpus
  const enProceso = useRef(new Set()) // lo mismo, pero se actualiza al instante: evita disparar dos veces el mismo material
  const [error, setError] = useState(null)

  // Al cerrar el visor se libera la URL temporal.
  useEffect(() => {
    const direccion = visor?.direccion
    return () => {
      if (direccion) URL.revokeObjectURL(direccion)
    }
  }, [visor])

  async function abrir(material) {
    setError(null)
    setOcupado(material.id)
    try {
      const blob = await obtenerArchivo(material.id)
      // El PDF lo dibuja VisorPdf desde el Blob; solo la imagen necesita una URL temporal.
      setVisor({ material, blob, direccion: esImagen(material) ? URL.createObjectURL(blob) : null })
    } catch (err) {
      setError(err)
    } finally {
      setOcupado(null)
    }
  }

  async function descargar(material) {
    setError(null)
    setOcupado(material.id)
    try {
      guardarComoArchivo(await obtenerArchivo(material.id, true), material.archivo.nombreOriginal)
    } catch (err) {
      setError(err)
    } finally {
      setOcupado(null)
    }
  }

  // Agrega (o reintenta agregar) un archivo al corpus. El indexado es sincrónico y un PDF grande puede
  // tardar varios segundos: el botón muestra un indicador de carga y no se puede volver a disparar.
  async function agregar(material) {
    if (enProceso.current.has(material.id)) return
    enProceso.current.add(material.id)
    setEnCorpus([...enProceso.current])
    setError(null)
    try {
      const actualizado = await agregarAlCorpus(material.id)
      if (actualizado.indexado === 'EN_CORPUS') {
        toast.success(`«${material.titulo}» se agregó a la biblioteca del asistente.`)
        // Si buena parte del archivo eran imágenes, queda en la biblioteca pero se avisa que no se pudo leer todo
        if (actualizado.indexadoMotivo) toast.warning(`«${material.titulo}»: ${actualizado.indexadoMotivo}`, { duration: 12000 })
      } else toast.error(actualizado.indexadoMotivo || 'No se pudo agregar el archivo a la biblioteca.')
    } catch (err) {
      setError(err)
    } finally {
      enProceso.current.delete(material.id)
      setEnCorpus([...enProceso.current])
      onIndexado()
    }
  }

  // Quita un archivo del corpus (se conserva el archivo y el material). Se pidió confirmación antes.
  async function quitar() {
    const material = aQuitar
    setAQuitar(null)
    if (enProceso.current.has(material.id)) return
    enProceso.current.add(material.id)
    setEnCorpus([...enProceso.current])
    setError(null)
    try {
      await quitarDelCorpus(material.id)
      toast.success(`«${material.titulo}» ya no está en la biblioteca del asistente.`)
    } catch (err) {
      setError(err)
    } finally {
      enProceso.current.delete(material.id)
      setEnCorpus([...enProceso.current])
      onIndexado()
    }
  }

  async function eliminar() {
    const material = aEliminar
    setAEliminar(null)
    setError(null)
    try {
      await eliminarMaterial(material.id)
      toast.success('Material eliminado.')
      onEliminado(material)
    } catch (err) {
      setError(err)
    }
  }

  return (
    <>
      <MensajeError error={error} />
      <ul className="material-lista">
        {materiales.map((material) => {
          const Icono = iconoDeMaterial(material)
          const materia = materiasPorId[material.materiaId]
          const unidad = materia?.unidades.find((u) => u.id === material.unidadId)
          // Archivos con texto: etiqueta de estado. Videos, enlaces y archivos sin texto: sin etiqueta de estado.
          const indexado = material.archivo && material.indexable ? etiquetaIndexado(material) : null
          const trabajando = enCorpus.includes(material.id)
          return (
            <li key={material.id} className={`material-fila ${materia ? claseMateria(materia.id) : ''}`.trim()}>
              <span className="material-icono" aria-hidden="true">
                <Icono size={20} />
              </span>
              <div className="material-datos">
                <strong>{material.titulo}</strong>
                <small>{detalle(material, mostrarMateria ? materia : null, unidad)}</small>
                {indexado && (
                  <span className="material-tags">
                    <Etiqueta tono={trabajando ? 'info' : indexado.tono}>{trabajando ? 'Indexando…' : indexado.texto}</Etiqueta>
                    {material.indexado === 'ERROR' && !trabajando && material.indexadoMotivo && <small>{material.indexadoMotivo}</small>}
                    {material.indexado === 'EN_CORPUS' && !trabajando && material.indexadoMotivo && (
                      <small className="material-aviso">{material.indexadoMotivo}</small>
                    )}
                  </span>
                )}
                {!material.indexable && material.indexableMotivo && <span className="material-explicacion">{material.indexableMotivo}</span>}
                {material.tags.length > 0 && (
                  <span className="material-tags">
                    {material.tags.map((tag) => (
                      <Etiqueta key={tag}>{tag}</Etiqueta>
                    ))}
                  </span>
                )}
              </div>
              <div className="material-acciones">
                {material.enlace && (
                  <a className="btn btn-secundario btn-s" href={material.enlace.url} target="_blank" rel="noopener noreferrer">
                    <ExternalLink size={15} />
                    Abrir
                  </a>
                )}
                {material.archivo?.seAbreEnNavegador && (
                  <Boton
                    tamano="s"
                    variante="secundario"
                    icono={Eye}
                    title="Ver acá mismo, sin descargarlo"
                    aria-label={`Ver ${material.titulo}`}
                    cargando={ocupado === material.id}
                    onClick={() => abrir(material)}
                  />
                )}
                {indexado?.accion === 'agregar' && (
                  <Boton
                    tamano="s"
                    variante="secundario"
                    icono={material.indexado === 'ERROR' ? RefreshCw : DatabaseZap}
                    cargando={trabajando}
                    onClick={() => agregar(material)}
                  >
                    {trabajando ? 'Indexando…' : indexado.textoAccion}
                  </Boton>
                )}
                {indexado?.accion === 'quitar' && (
                  <Boton tamano="s" variante="secundario" icono={Unplug} cargando={trabajando} onClick={() => setAQuitar(material)}>
                    {indexado.textoAccion}
                  </Boton>
                )}
                {!material.indexable && (
                  <Boton
                    tamano="s"
                    variante="secundario"
                    icono={DatabaseZap}
                    disabled
                    title={material.indexableMotivo || 'No se puede agregar a la biblioteca'}
                  >
                    Agregar a la biblioteca
                  </Boton>
                )}
                {material.archivo && (
                  <Boton
                    tamano="s"
                    variante={material.archivo.seAbreEnNavegador ? 'fantasma' : 'secundario'}
                    icono={Download}
                    aria-label={`Descargar ${material.titulo}`}
                    disabled={ocupado === material.id}
                    onClick={() => descargar(material)}
                  >
                    {material.archivo.seAbreEnNavegador ? undefined : 'Descargar'}
                  </Boton>
                )}
                <Boton tamano="s" variante="fantasma" icono={Trash2} aria-label={`Eliminar ${material.titulo}`} onClick={() => setAEliminar(material)} />
              </div>
            </li>
          )
        })}
      </ul>

      <Dialogo abierto={visor !== null} onCambiar={(abierto) => !abierto && setVisor(null)} titulo={visor?.material.titulo || ''} ancho={1000}>
        {visor &&
          (esImagen(visor.material) ? (
            <img className="visor-imagen" src={visor.direccion} alt={visor.material.titulo} />
          ) : (
            <VisorPdf archivo={visor.blob} />
          ))}
      </Dialogo>

      <Dialogo
        abierto={aQuitar !== null}
        onCambiar={(abierto) => !abierto && setAQuitar(null)}
        titulo="¿Quitar este material de la biblioteca?"
        descripcion={aQuitar ? `El asistente va a dejar de usar «${aQuitar.titulo}» para explicar temas. El archivo se conserva y podés volver a agregarlo cuando quieras.` : ''}
      >
        <div className="fila">
          <Boton icono={Unplug} onClick={quitar}>
            Quitar de la biblioteca
          </Boton>
          <Boton variante="fantasma" onClick={() => setAQuitar(null)}>
            Cancelar
          </Boton>
        </div>
      </Dialogo>

      <Dialogo
        abierto={aEliminar !== null}
        onCambiar={(abierto) => !abierto && setAEliminar(null)}
        titulo="¿Eliminar este material?"
        descripcion={aEliminar ? `Se va a eliminar «${aEliminar.titulo}»${aEliminar.archivo ? ' y su archivo' : ''}${aEliminar.indexado === 'EN_CORPUS' ? ' (también se quita de la biblioteca)' : ''}. No se puede deshacer.` : ''}
      >
        <div className="fila">
          <Boton variante="peligro" icono={Trash2} onClick={eliminar}>
            Eliminar
          </Boton>
          <Boton variante="fantasma" onClick={() => setAEliminar(null)}>
            Cancelar
          </Boton>
        </div>
      </Dialogo>
    </>
  )
}

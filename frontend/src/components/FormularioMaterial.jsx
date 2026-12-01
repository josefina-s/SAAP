import { FileText, Link2, Paperclip, Video, X } from 'lucide-react'
import { useState } from 'react'
import { subirMaterial } from '../api/materiales'
import { TAMANIO_MAXIMO_MB, TIPOS_DE_ARCHIVO_ACEPTADOS } from '../utils/material'
import MensajeError from './MensajeError'
import Aviso from './ui/Aviso'
import Boton from './ui/Boton'
import Campo from './ui/Campo'
import Casilla from './ui/Casilla'
import Segmentado from './ui/Segmentado'

const TIPOS = [
  { valor: 'ARCHIVO', etiqueta: 'Archivo', icono: Paperclip },
  { valor: 'VIDEO', etiqueta: 'Video', icono: Video },
  { valor: 'ENLACE', etiqueta: 'Enlace', icono: Link2 },
]

// CU-08: formulario para agregar material de estudio. Se elige el tipo (archivo, video o
// enlace) y se muestran los campos que corresponden. En el tipo archivo se pueden elegir
// varios a la vez (el backend guarda uno por pedido, así que se suben de a uno) y quitar de
// la lista los que no se quieren guardar. Las validaciones de verdad están en el
// backend (tipo y tamaño del archivo, URL); acá solo se avisa antes de enviar lo más obvio.
//   materias: [{ id, nombre, unidades }]; materiaIdInicial: la materia preseleccionada
//   onGuardado: recibe la lista de materiales guardados
export default function FormularioMaterial({ materias, materiaIdInicial, onGuardado, onCancelar }) {
  const [tipo, setTipo] = useState('ARCHIVO')
  const [materiaId, setMateriaId] = useState(materiaIdInicial ? String(materiaIdInicial) : '')
  const [unidadId, setUnidadId] = useState('')
  const [titulo, setTitulo] = useState('')
  const [tags, setTags] = useState('')
  const [archivos, setArchivos] = useState([])
  const [url, setUrl] = useState('')
  const [duracion, setDuracion] = useState('')
  const [error, setError] = useState(null)
  const [avisoLocal, setAvisoLocal] = useState('')
  const [agregarAlCorpus, setAgregarAlCorpus] = useState(false) // desmarcada por defecto
  const [enviando, setEnviando] = useState(false)

  const materia = materias.find((m) => String(m.id) === materiaId)
  const unidades = materia ? materia.unidades : []
  const limite = TAMANIO_MAXIMO_MB * 1024 * 1024
  const hayDemasiadoGrande = archivos.some((a) => a.size > limite)

  function cambiarMateria(valor) {
    setMateriaId(valor)
    setUnidadId('') // la unidad elegida era de la materia anterior
  }

  // Agrega los archivos elegidos a la lista (sin repetir los que ya estaban).
  function elegirArchivos(evento) {
    const nuevos = Array.from(evento.target.files)
    evento.target.value = '' // para poder volver a elegir el mismo archivo si se lo quitó
    setAvisoLocal('')
    setArchivos((actuales) => [
      ...actuales,
      ...nuevos.filter((n) => !actuales.some((a) => a.name === n.name && a.size === n.size)),
    ])
  }

  function quitarArchivo(archivo) {
    setArchivos((actuales) => actuales.filter((a) => a !== archivo))
  }

  function armarFormulario(archivo) {
    const formulario = new FormData()
    formulario.append('materiaId', materiaId)
    formulario.append('tipo', tipo)
    if (unidadId) formulario.append('unidadId', unidadId)
    // Con varios archivos cada uno usa su nombre como título.
    if (titulo.trim() && archivos.length <= 1) formulario.append('titulo', titulo.trim())
    if (tags.trim()) formulario.append('tags', tags.trim())
    if (tipo === 'ARCHIVO') {
      formulario.append('archivo', archivo)
      if (agregarAlCorpus) formulario.append('agregarAlCorpus', 'true')
    } else {
      formulario.append('url', url.trim())
      if (tipo === 'VIDEO' && duracion) formulario.append('duracionMin', duracion)
    }
    return formulario
  }

  async function enviar(evento) {
    evento.preventDefault()
    setError(null)
    if (tipo === 'ARCHIVO' && archivos.length === 0) {
      setAvisoLocal('Elegí al menos un archivo para subir.')
      return
    }
    setEnviando(true)
    const guardados = []
    const fallidos = []
    let ultimoError = null
    // Un archivo por pedido. Los que se guardan salen de la lista; los que fallan quedan para reintentar.
    for (const archivo of tipo === 'ARCHIVO' ? archivos : [null]) {
      try {
        guardados.push(await subirMaterial(armarFormulario(archivo)))
      } catch (err) {
        fallidos.push(archivo)
        ultimoError = err
      }
    }
    if (fallidos.length === 0) {
      onGuardado(guardados, { agregarAlCorpus: tipo === 'ARCHIVO' && agregarAlCorpus })
      return
    }
    setEnviando(false)
    setError(ultimoError)
    if (tipo === 'ARCHIVO') {
      setArchivos(fallidos)
      if (guardados.length > 0) {
        setAvisoLocal(`Se guardaron ${guardados.length} archivos. Los demás no se pudieron guardar: revisá el error y volvé a intentar.`)
      }
    }
  }

  return (
    <form className="formulario" onSubmit={enviar}>
      <Segmentado etiqueta="Tipo de material" valor={tipo} onCambiar={setTipo} opciones={TIPOS} />

      <div className="campos-linea">
        <Campo etiqueta="Materia">
          <select value={materiaId} onChange={(e) => cambiarMateria(e.target.value)} required>
            <option value="" disabled>
              Elegí una materia
            </option>
            {materias.map((m) => (
              <option key={m.id} value={m.id}>
                {m.nombre}
              </option>
            ))}
          </select>
        </Campo>
        <Campo etiqueta="Unidad (opcional)">
          <select value={unidadId} onChange={(e) => setUnidadId(e.target.value)} disabled={unidades.length === 0}>
            <option value="">{unidades.length === 0 ? 'Sin unidades' : 'Ninguna en particular'}</option>
            {unidades.map((u) => (
              <option key={u.id} value={u.id}>
                {u.orden}. {u.nombre}
              </option>
            ))}
          </select>
        </Campo>
      </div>

      {tipo === 'ARCHIVO' ? (
        <div className="pila-s" key="archivos">
          <Campo
            etiqueta="Archivos"
            ayuda={`PDF, Word, PowerPoint, Excel o imagen. Podés elegir varios. Hasta ${TAMANIO_MAXIMO_MB} MB cada uno.`}
          >
            <input type="file" multiple accept={TIPOS_DE_ARCHIVO_ACEPTADOS} onChange={elegirArchivos} />
          </Campo>
          {archivos.length > 0 && (
            <ul className="archivos-elegidos" aria-label="Archivos a guardar">
              {archivos.map((archivo) => {
                const grande = archivo.size > limite
                return (
                  <li key={`${archivo.name}-${archivo.size}`} className={grande ? 'demasiado-grande' : undefined}>
                    <FileText size={16} />
                    <span className="archivo-nombre">{archivo.name}</span>
                    <small className="texto-suave">
                      {grande ? `pesa más de ${TAMANIO_MAXIMO_MB} MB` : `${(archivo.size / (1024 * 1024)).toFixed(1)} MB`}
                    </small>
                    <Boton
                      variante="fantasma"
                      tamano="s"
                      icono={X}
                      aria-label={`Quitar ${archivo.name}`}
                      disabled={enviando}
                      onClick={() => quitarArchivo(archivo)}
                    />
                  </li>
                )
              })}
            </ul>
          )}
        </div>
      ) : (
        <div className="pila-s" key="enlace">
          <Campo etiqueta={tipo === 'VIDEO' ? 'Dirección del video' : 'Dirección del enlace'} ayuda="Tiene que empezar con http:// o https://">
            <input type="text" inputMode="url" value={url} onChange={(e) => setUrl(e.target.value)} placeholder="https://" required />
          </Campo>
          {tipo === 'VIDEO' && (
            <Campo etiqueta="Duración en minutos (opcional)">
              <input type="number" min="1" max="10000" value={duracion} onChange={(e) => setDuracion(e.target.value)} />
            </Campo>
          )}
        </div>
      )}

      <Campo
        etiqueta={tipo === 'ARCHIVO' ? 'Título (opcional)' : 'Título'}
        ayuda={
          tipo === 'ARCHIVO'
            ? archivos.length > 1
              ? 'Con varios archivos, cada uno usa su propio nombre como título.'
              : 'Si lo dejás vacío se usa el nombre del archivo.'
            : undefined
        }
      >
        <input
          type="text"
          value={titulo}
          onChange={(e) => setTitulo(e.target.value)}
          maxLength={200}
          required={tipo !== 'ARCHIVO'}
          disabled={tipo === 'ARCHIVO' && archivos.length > 1}
        />
      </Campo>

      <Campo etiqueta="Etiquetas (opcional)" ayuda="Separadas por coma, por ejemplo: recursividad, repaso">
        <input type="text" value={tags} onChange={(e) => setTags(e.target.value)} />
      </Campo>

      {tipo === 'ARCHIVO' && (
        <div className="pila-s">
          <Casilla marcada={agregarAlCorpus} onCambiar={setAgregarAlCorpus}>
            Agregar a la biblioteca del asistente
          </Casilla>
          <small className="texto-suave">
            El asistente solo explica temas con los materiales que están en tu biblioteca. Se agrega después de guardar el archivo (puede tardar unos segundos);
            si falla, el archivo queda guardado igual. No aplica a Excel ni a imágenes. Podés agregarlo o quitarlo después.
          </small>
        </div>
      )}

      {avisoLocal && <Aviso tono="aviso">{avisoLocal}</Aviso>}
      <MensajeError error={error} />

      <div className="fila">
        <Boton type="submit" cargando={enviando} disabled={tipo === 'ARCHIVO' && hayDemasiadoGrande}>
          {enviando && tipo === 'ARCHIVO' && agregarAlCorpus
            ? 'Guardando y agregando a la biblioteca…'
            : tipo === 'ARCHIVO' && archivos.length > 1
              ? `Guardar ${archivos.length} archivos`
              : 'Guardar material'}
        </Boton>
        <Boton variante="fantasma" onClick={onCancelar} disabled={enviando}>
          Cancelar
        </Boton>
      </div>
    </form>
  )
}

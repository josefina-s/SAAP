import { File, FileSpreadsheet, FileText, Image, Link2, Presentation, Video } from 'lucide-react'

// Ayudas para mostrar el material de estudio (CU-08).

const ICONO_POR_EXTENSION = {
  pdf: FileText,
  doc: FileText,
  docx: FileText,
  ppt: Presentation,
  pptx: Presentation,
  xls: FileSpreadsheet,
  xlsx: FileSpreadsheet,
  png: Image,
  jpg: Image,
  jpeg: Image,
  gif: Image,
  webp: Image,
  txt: FileText,
  md: FileText,
}

const EXTENSIONES_IMAGEN = ['png', 'jpg', 'jpeg', 'gif', 'webp']

// El ícono que corresponde a un material (según su tipo o la extensión del archivo).
export function iconoDeMaterial(material) {
  if (material.tipo === 'VIDEO') return Video
  if (material.tipo === 'ENLACE') return Link2
  return ICONO_POR_EXTENSION[material.archivo.extension] || File
}

export function esImagen(material) {
  return material.archivo !== null && EXTENSIONES_IMAGEN.includes(material.archivo.extension)
}

// 850 -> "850 KB"; 2048 -> "2 MB"
export function tamanioLegible(kb) {
  return kb < 1024 ? `${kb} KB` : `${(kb / 1024).toLocaleString('es-AR', { maximumFractionDigits: 1 })} MB`
}

// 45 -> "45 min"; 90 -> "1 h 30 min"
export function duracionLegible(min) {
  if (min < 60) return `${min} min`
  const horas = Math.floor(min / 60)
  const resto = min % 60
  return resto === 0 ? `${horas} h` : `${horas} h ${resto} min`
}

// Tamaño máximo de un archivo que se avisa en el formulario. El que manda es el backend
// (SAAP_MATERIAL_MAX_MB, 25 por defecto): si cambia, se informa igual con su mensaje.
export const TAMANIO_MAXIMO_MB = 25

export const TIPOS_DE_ARCHIVO_ACEPTADOS = '.pdf,.doc,.docx,.ppt,.pptx,.xls,.xlsx,.png,.jpg,.jpeg,.gif,.webp,.txt,.md'

// Corpus de conocimiento: cómo se muestra el estado de un archivo respecto del corpus (los materiales
// que el asistente puede consultar para explicar temas). El botón depende del estado:
//   EN_CORPUS: está en el corpus -> «Quitar de la biblioteca»
//   SIN_INDEXAR: guardado pero fuera del corpus -> «Agregar a la biblioteca»
//   INDEXANDO: se está agregando (unos segundos) -> sin botón
//   ERROR: falló al agregarlo -> «Reintentar»
// accion: 'agregar' | 'quitar' | null; textoAccion: lo que dice el botón.
export function etiquetaIndexado(material) {
  switch (material.indexado) {
    case 'EN_CORPUS':
      return { tono: 'exito', texto: 'En la biblioteca del asistente', accion: 'quitar', textoAccion: 'Quitar de la biblioteca' }
    case 'SIN_INDEXAR':
      return { tono: 'neutro', texto: 'No está en la biblioteca', accion: 'agregar', textoAccion: 'Agregar a la biblioteca' }
    case 'INDEXANDO':
      return { tono: 'info', texto: 'Indexando…', accion: null }
    case 'ERROR':
      return { tono: 'peligro', texto: 'Error al indexar', accion: 'agregar', textoAccion: 'Reintentar' }
    default:
      return null
  }
}

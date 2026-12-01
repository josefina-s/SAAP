import { apiBlob, apiFetch } from './cliente'

// CU-08: material de estudio. Todos los filtros son opcionales.
//   materiaId, unidadId: ids; q: texto a buscar en el título, las etiquetas y el nombre del archivo
export function listarMateriales({ materiaId, unidadId, q } = {}) {
  const parametros = new URLSearchParams()
  if (materiaId) parametros.set('materiaId', materiaId)
  if (unidadId) parametros.set('unidadId', unidadId)
  if (q && q.trim()) parametros.set('q', q.trim())
  const consulta = parametros.toString()
  return apiFetch(`/materiales${consulta ? `?${consulta}` : ''}`)
}

// Sube un material nuevo. `formulario` es un FormData con: materiaId, unidadId (opcional), tipo
// (ARCHIVO, VIDEO o ENLACE), titulo, tags (separadas por coma) y archivo, o bien url (y duracionMin).
// Subir solo guarda el material. Con agregarAlCorpus=true (opcional) también se agrega al corpus de conocimiento.
export function subirMaterial(formulario) {
  return apiFetch('/materiales', { method: 'POST', body: formulario })
}

// Corpus de conocimiento: agrega un archivo al corpus (extrae el texto, calcula los vectores y los guarda).
// Puede tardar varios segundos. Sirve también para reintentar tras un error. Devuelve el material actualizado.
export function agregarAlCorpus(id) {
  return apiFetch(`/materiales/${id}/indexar`, { method: 'POST' })
}

// Corpus de conocimiento: quita un archivo del corpus (el archivo y el material se conservan).
export function quitarDelCorpus(id) {
  return apiFetch(`/materiales/${id}/indexar`, { method: 'DELETE' })
}

// Resumen del corpus del usuario: { materiales, fragmentos }.
export function obtenerCorpus() {
  return apiFetch('/corpus')
}

export function eliminarMaterial(id) {
  return apiFetch(`/materiales/${id}`, { method: 'DELETE' })
}

// El archivo de un material, como Blob (ver apiBlob).
export function obtenerArchivo(id, descargar = false) {
  return apiBlob(`/materiales/${id}/archivo${descargar ? '?descargar=true' : ''}`)
}

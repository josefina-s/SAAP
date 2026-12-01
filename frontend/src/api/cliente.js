// Cliente minimo para hablar con el backend: agrega el token JWT (si hay
// uno guardado) y traduce los errores al formato uniforme del backend
// {codigo, mensaje, detalles} (ver CLAUDE.md).

const CLAVE_TOKEN = 'saap_token'

export function obtenerToken() {
  return localStorage.getItem(CLAVE_TOKEN)
}

export function guardarToken(token) {
  localStorage.setItem(CLAVE_TOKEN, token)
}

export function borrarToken() {
  localStorage.removeItem(CLAVE_TOKEN)
}

// Cuando el backend dice que la sesión venció (401 NO_AUTENTICADO), AuthContext cierra la sesión.
// Se avisa por acá para que este archivo no dependa de React.
let alVencerLaSesion = null

export function registrarAlVencerLaSesion(funcion) {
  alVencerLaSesion = funcion
}

function avisarSiVencioLaSesion(estado, cuerpo, habiaToken) {
  if (habiaToken && estado === 401 && cuerpo && cuerpo.codigo === 'NO_AUTENTICADO' && alVencerLaSesion) {
    alVencerLaSesion(cuerpo.mensaje)
  }
}

export class ErrorApi extends Error {
  constructor(codigo, mensaje, detalles) {
    super(mensaje)
    this.codigo = codigo
    this.detalles = detalles || []
  }
}

export async function apiFetch(ruta, opciones = {}) {
  const token = obtenerToken()
  // Un formulario con archivos (FormData) lleva su propio Content-Type, con el separador de partes:
  // lo pone el navegador, no hay que fijarlo.
  const esFormulario = opciones.body instanceof FormData
  const headers = { ...(esFormulario ? {} : { 'Content-Type': 'application/json' }), ...opciones.headers }
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }

  const respuesta = await fetch(`/api${ruta}`, { ...opciones, headers })

  if (respuesta.status === 204) {
    return null
  }

  const cuerpo = await respuesta.json().catch(() => null)

  if (!respuesta.ok) {
    avisarSiVencioLaSesion(respuesta.status, cuerpo, Boolean(token))
    if (cuerpo && cuerpo.codigo) {
      throw new ErrorApi(cuerpo.codigo, cuerpo.mensaje, cuerpo.detalles)
    }
    throw new ErrorApi('ERROR_DESCONOCIDO', `El servidor respondio con estado ${respuesta.status}`, [])
  }

  return cuerpo
}

// Descarga un archivo del backend y lo devuelve como Blob. Los archivos están protegidos
// por el token (cabecera Authorization), así que no se pueden abrir con un enlace común:
// se piden con fetch y se muestran con una URL temporal del navegador.
export async function apiBlob(ruta) {
  const token = obtenerToken()
  const respuesta = await fetch(`/api${ruta}`, { headers: token ? { Authorization: `Bearer ${token}` } : {} })

  if (!respuesta.ok) {
    const cuerpo = await respuesta.json().catch(() => null)
    avisarSiVencioLaSesion(respuesta.status, cuerpo, Boolean(token))
    if (cuerpo && cuerpo.codigo) {
      throw new ErrorApi(cuerpo.codigo, cuerpo.mensaje, cuerpo.detalles)
    }
    throw new ErrorApi('ERROR_DESCONOCIDO', `El servidor respondio con estado ${respuesta.status}`, [])
  }
  return respuesta.blob()
}

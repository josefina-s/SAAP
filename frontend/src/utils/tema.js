// Tema claro u oscuro. Se guarda la elección en el navegador; si no hay
// ninguna, se usa la del sistema operativo. El tema se aplica como atributo
// data-theme en <html>, que activa las variables de styles/tokens.css.

const CLAVE_TEMA = 'saap_tema'

function temaGuardado() {
  try {
    return localStorage.getItem(CLAVE_TEMA)
  } catch {
    return null
  }
}

export function temaActual() {
  return document.documentElement.getAttribute('data-theme') || 'light'
}

export function aplicarTema(tema) {
  document.documentElement.setAttribute('data-theme', tema)
  try {
    localStorage.setItem(CLAVE_TEMA, tema)
  } catch {
    // sin almacenamiento, el tema solo dura mientras la pestaña esté abierta
  }
}

// Se llama una vez al arrancar, antes de mostrar nada.
export function aplicarTemaInicial() {
  const guardado = temaGuardado()
  const oscuroDelSistema = window.matchMedia('(prefers-color-scheme: dark)').matches
  document.documentElement.setAttribute('data-theme', guardado || (oscuroDelSistema ? 'dark' : 'light'))
}

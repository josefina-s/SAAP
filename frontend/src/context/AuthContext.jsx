import { createContext, useContext, useEffect, useMemo, useState } from 'react'
import { iniciarSesion, registrar } from '../api/auth'
import { borrarToken, guardarToken, obtenerToken, registrarAlVencerLaSesion } from '../api/cliente'

const AuthContext = createContext(null)

const CLAVE_USUARIO = 'saap_usuario'
// Mensaje para mostrar en el login cuando la sesión se cerró porque el token venció.
export const CLAVE_SESION_VENCIDA = 'saap_sesion_vencida'

function leerUsuarioGuardado() {
  const guardado = localStorage.getItem(CLAVE_USUARIO)
  return guardado ? JSON.parse(guardado) : null
}

export function AuthProvider({ children }) {
  const [usuario, setUsuario] = useState(leerUsuarioGuardado)

  function guardarSesion(respuesta) {
    guardarToken(respuesta.token)
    const datosUsuario = { id: respuesta.usuarioId, nombre: respuesta.nombre, email: respuesta.email }
    localStorage.setItem(CLAVE_USUARIO, JSON.stringify(datosUsuario))
    setUsuario(datosUsuario)
  }

  async function login(credenciales) {
    const respuesta = await iniciarSesion(credenciales)
    guardarSesion(respuesta)
  }

  async function registrarse(datos) {
    const respuesta = await registrar(datos)
    guardarSesion(respuesta)
  }

  function logout() {
    borrarToken()
    localStorage.removeItem(CLAVE_USUARIO)
    setUsuario(null)
  }

  // Si el backend responde que la sesión venció, se cierra y RutaProtegida lleva al login.
  useEffect(() => {
    registrarAlVencerLaSesion((mensaje) => {
      // Varios pedidos en vuelo pueden fallar a la vez: solo el primero cierra la sesión.
      if (!obtenerToken()) return
      sessionStorage.setItem(CLAVE_SESION_VENCIDA, mensaje)
      logout()
    })
    return () => registrarAlVencerLaSesion(null)
  }, [])

  const valor = useMemo(
    () => ({ usuario, estaAutenticado: Boolean(usuario) && Boolean(obtenerToken()), login, registrarse, logout }),
    [usuario]
  )

  return <AuthContext.Provider value={valor}>{children}</AuthContext.Provider>
}

export function useAuth() {
  return useContext(AuthContext)
}

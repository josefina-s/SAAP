import { Mail } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import AuthLayout from '../components/AuthLayout'
import CampoPassword from '../components/CampoPassword'
import MensajeError from '../components/MensajeError'
import Boton from '../components/ui/Boton'
import Campo from '../components/ui/Campo'
import { ErrorApi } from '../api/cliente'
import { CLAVE_SESION_VENCIDA, useAuth } from '../context/AuthContext'

// CU-01, flujo de inicio de sesion.
export default function LoginPage() {
  const { login } = useAuth()
  const navegar = useNavigate()

  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  // Si se llegó acá porque la sesión venció, se explica (una sola vez).
  const [error, setError] = useState(() => {
    const aviso = sessionStorage.getItem(CLAVE_SESION_VENCIDA)
    return aviso ? new ErrorApi('NO_AUTENTICADO', aviso) : null
  })
  const [enviando, setEnviando] = useState(false)

  useEffect(() => sessionStorage.removeItem(CLAVE_SESION_VENCIDA), [])

  async function manejarEnvio(evento) {
    evento.preventDefault()
    setError(null)
    setEnviando(true)
    try {
      await login({ email, password })
      navegar('/')
    } catch (err) {
      setError(err)
    } finally {
      setEnviando(false)
    }
  }

  return (
    <AuthLayout
      titulo="Iniciar sesión"
      subtitulo="Qué bueno verte de nuevo. Retomá tu plan donde lo dejaste."
      pie={
        <>
          ¿No tenés cuenta? <Link to="/registro">Registrate</Link>
        </>
      }
    >
      <form className="formulario" onSubmit={manejarEnvio}>
        <Campo etiqueta="Correo" icono={Mail}>
          <input
            type="email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            placeholder="vos@ejemplo.com"
            autoComplete="email"
            required
          />
        </Campo>
        <CampoPassword value={password} onChange={(e) => setPassword(e.target.value)} />
        <MensajeError error={error} />
        <Boton type="submit" tamano="l" cargando={enviando}>
          {enviando ? 'Ingresando...' : 'Ingresar'}
        </Boton>
      </form>
    </AuthLayout>
  )
}

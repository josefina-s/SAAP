import { Mail, User } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import AuthLayout from '../components/AuthLayout'
import CampoPassword from '../components/CampoPassword'
import MensajeError from '../components/MensajeError'
import Boton from '../components/ui/Boton'
import Campo from '../components/ui/Campo'
import { useAuth } from '../context/AuthContext'

// CU-01, flujo de registro.
export default function RegistroPage() {
  const { registrarse } = useAuth()
  const navegar = useNavigate()

  const [nombre, setNombre] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState(null)
  const [enviando, setEnviando] = useState(false)

  async function manejarEnvio(evento) {
    evento.preventDefault()
    setError(null)
    setEnviando(true)
    try {
      await registrarse({ nombre, email, password })
      navegar('/')
    } catch (err) {
      setError(err)
    } finally {
      setEnviando(false)
    }
  }

  return (
    <AuthLayout
      titulo="Crear cuenta"
      subtitulo="En un minuto tenés tu espacio de estudio listo."
      pie={
        <>
          ¿Ya tenés cuenta? <Link to="/login">Iniciá sesión</Link>
        </>
      }
    >
      <form className="formulario" onSubmit={manejarEnvio}>
        <Campo etiqueta="Nombre" icono={User}>
          <input value={nombre} onChange={(e) => setNombre(e.target.value)} placeholder="Cómo te llamás" required />
        </Campo>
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
        <CampoPassword
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          minLength={8}
          ayuda="Al menos 8 caracteres."
        />
        <MensajeError error={error} />
        <Boton type="submit" tamano="l" cargando={enviando}>
          {enviando ? 'Creando cuenta...' : 'Registrarme'}
        </Boton>
      </form>
    </AuthLayout>
  )
}

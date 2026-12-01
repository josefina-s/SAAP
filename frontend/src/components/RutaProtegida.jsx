import { Navigate } from 'react-router-dom'
import { useAuth } from '../context/AuthContext'

// Evita que se vean las pantallas de la app sin haber iniciado sesion.
export default function RutaProtegida({ children }) {
  const { estaAutenticado } = useAuth()
  if (!estaAutenticado) {
    return <Navigate to="/login" replace />
  }
  return children
}

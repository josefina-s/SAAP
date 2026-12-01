import { CalendarDays, RefreshCw, Timer } from 'lucide-react'
import Tarjeta from './ui/Tarjeta'

const VENTAJAS = [
  { icono: CalendarDays, texto: 'Un plan de estudio armado con tus materias, tus exámenes y tu tiempo libre real.' },
  { icono: RefreshCw, texto: 'Se reorganiza solo cuando algo cambia: una sesión que no pudiste cumplir o un día sin tiempo.' },
  { icono: Timer, texto: 'Cronómetro y pomodoro para estudiar concentrado con el método pomodoro' },
]

// Estructura de las pantallas de inicio de sesión y de registro: un panel de
// bienvenida a la izquierda (se oculta en el celular) y el formulario a la derecha.
export default function AuthLayout({ titulo, subtitulo, pie, children }) {
  return (
    <div className="auth">
      <aside className="auth-lateral">
        <h2>Estudiá con un plan que se adapta a vos</h2>
        <ul>
          {VENTAJAS.map(({ icono: Icono, texto }) => (
            <li key={texto}>
              <span>
                <Icono size={20} />
              </span>
              {texto}
            </li>
          ))}
        </ul>
      </aside>

      <Tarjeta className="auth-tarjeta">
        <div className="pila">
          <div>
            <h1>{titulo}</h1>
            <p className="texto-suave">{subtitulo}</p>
          </div>
          {children}
          <p className="auth-pie">{pie}</p>
        </div>
      </Tarjeta>
    </div>
  )
}

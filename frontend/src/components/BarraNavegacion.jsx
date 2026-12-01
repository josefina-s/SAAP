import { BookOpen, CalendarClock, CalendarDays, ChartNoAxesColumn, Ellipsis, House, Library, LogOut, MessageCircle, Timer } from 'lucide-react'
import { DropdownMenu } from 'radix-ui'
import { Link, NavLink, useNavigate } from 'react-router-dom'
import { useAuth } from '../context/AuthContext'
import BotonTema from './BotonTema'
import CampanaAlertas from './CampanaAlertas'
import Boton from './ui/Boton'

// En el celular entran 5 secciones en la barra de abajo; las demás van en el menú «Más».
const SECCIONES = [
  { ruta: '/', nombre: 'Inicio', icono: House, exacta: true },
  { ruta: '/materias', nombre: 'Materias', icono: BookOpen, secundaria: true },
  { ruta: '/material', nombre: 'Material', icono: Library, secundaria: true },
  { ruta: '/disponibilidad', nombre: 'Disponibilidad', icono: CalendarClock, secundaria: true },
  { ruta: '/plan', nombre: 'Plan', icono: CalendarDays },
  { ruta: '/estudio', nombre: 'Estudio', icono: Timer },
  { ruta: '/dashboard', nombre: 'Dashboard', icono: ChartNoAxesColumn },
  { ruta: '/agente', nombre: 'Asistente', icono: MessageCircle },
]

function Enlace({ ruta, nombre, icono: Icono, exacta }) {
  return (
    <NavLink to={ruta} end={exacta} className="nav-enlace" title={nombre}>
      <Icono size={19} />
      <span>{nombre}</span>
    </NavLink>
  )
}

function Enlaces() {
  return SECCIONES.map((seccion) => <Enlace key={seccion.ruta} {...seccion} />)
}

// Barra de abajo del celular: las secciones principales y un menú con el resto.
function EnlacesCelular() {
  const navegar = useNavigate()
  return (
    <>
      {SECCIONES.filter((s) => !s.secundaria).map((seccion) => (
        <Enlace key={seccion.ruta} {...seccion} />
      ))}
      <DropdownMenu.Root>
        <DropdownMenu.Trigger className="nav-enlace" aria-label="Más secciones">
          <Ellipsis size={19} />
          <span>Más</span>
        </DropdownMenu.Trigger>
        <DropdownMenu.Portal>
          <DropdownMenu.Content className="menu" side="top" align="end" sideOffset={8}>
            {SECCIONES.filter((s) => s.secundaria).map(({ ruta, nombre, icono: Icono }) => (
              <DropdownMenu.Item key={ruta} className="menu-item" onSelect={() => navegar(ruta)}>
                <Icono size={16} />
                {nombre}
              </DropdownMenu.Item>
            ))}
          </DropdownMenu.Content>
        </DropdownMenu.Portal>
      </DropdownMenu.Root>
    </>
  )
}

// Cabecera con la marca, las secciones y el menú de la persona; en el
// celular, las secciones pasan a una barra fija abajo.
export default function BarraNavegacion() {
  const { usuario, estaAutenticado, logout } = useAuth()
  const navegar = useNavigate()

  function cerrarSesion() {
    logout()
    navegar('/login')
  }

  return (
    <>
      <header className="cabecera">
        <div className="cabecera-interior">
          <Link to="/" className="marca">
            {/* El mismo archivo que usa la pestaña del navegador: public/favicon.svg */}
            <img className="marca-logo" src="/favicon.svg" alt="" width="34" height="34" />
            SAAP
          </Link>

          {estaAutenticado && (
            <nav className="navegacion" aria-label="Secciones">
              <Enlaces />
            </nav>
          )}

          <div className="cabecera-acciones">
            <BotonTema />
            {estaAutenticado && <CampanaAlertas />}
            {estaAutenticado ? (
              <DropdownMenu.Root>
                <DropdownMenu.Trigger className="avatar" aria-label="Menú de la cuenta">
                  {usuario.nombre.slice(0, 1).toUpperCase()}
                </DropdownMenu.Trigger>
                <DropdownMenu.Portal>
                  <DropdownMenu.Content className="menu" align="end" sideOffset={8}>
                    <div className="menu-cabecera">
                      <strong>{usuario.nombre}</strong>
                      <small>{usuario.email}</small>
                    </div>
                    <DropdownMenu.Item className="menu-item" onSelect={cerrarSesion}>
                      <LogOut size={16} />
                      Cerrar sesión
                    </DropdownMenu.Item>
                  </DropdownMenu.Content>
                </DropdownMenu.Portal>
              </DropdownMenu.Root>
            ) : (
              <>
                <Boton to="/login" variante="fantasma">
                  Iniciar sesión
                </Boton>
                <Boton to="/registro">Registrarme</Boton>
              </>
            )}
          </div>
        </div>
      </header>

      {estaAutenticado && (
        <nav className="nav-inferior" aria-label="Secciones (celular)">
          <EnlacesCelular />
        </nav>
      )}
    </>
  )
}

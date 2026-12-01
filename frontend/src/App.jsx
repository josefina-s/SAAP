import { Tooltip } from 'radix-ui'
import { Navigate, Route, Routes } from 'react-router-dom'
import { Toaster } from 'sonner'
import BarraNavegacion from './components/BarraNavegacion'
import RutaProtegida from './components/RutaProtegida'
import AgentePage from './pages/AgentePage'
import AlertasPage from './pages/AlertasPage'
import DashboardPage from './pages/DashboardPage'
import DisponibilidadPage from './pages/DisponibilidadPage'
import EstudioPage from './pages/EstudioPage'
import InicioPage from './pages/InicioPage'
import LoginPage from './pages/LoginPage'
import MaterialPage from './pages/MaterialPage'
import MateriaDetallePage from './pages/MateriaDetallePage'
import MateriasPage from './pages/MateriasPage'
import PlanPage from './pages/PlanPage'
import ProgresoPage from './pages/ProgresoPage'
import RegistroPage from './pages/RegistroPage'

// Las pantallas que necesitan haber iniciado sesión van dentro de RutaProtegida.
function protegida(pagina) {
  return <RutaProtegida>{pagina}</RutaProtegida>
}

function App() {
  return (
    <Tooltip.Provider delayDuration={300}>
      <div className="app">
        <BarraNavegacion />
        <main className="contenido">
          <Routes>
            <Route path="/" element={<InicioPage />} />
            <Route path="/login" element={<LoginPage />} />
            <Route path="/registro" element={<RegistroPage />} />
            <Route path="/materias" element={protegida(<MateriasPage />)} />
            <Route path="/materias/:id" element={protegida(<MateriaDetallePage />)} />
            <Route path="/material" element={protegida(<MaterialPage />)} />
            <Route path="/disponibilidad" element={protegida(<DisponibilidadPage />)} />
            <Route path="/plan" element={protegida(<PlanPage />)} />
            <Route path="/plan/progreso" element={protegida(<ProgresoPage />)} />
            <Route path="/estudio" element={protegida(<EstudioPage />)} />
            <Route path="/dashboard" element={protegida(<DashboardPage />)} />
            <Route path="/agente" element={protegida(<AgentePage />)} />
            <Route path="/alertas" element={protegida(<AlertasPage />)} />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Routes>
        </main>
      </div>
      {/* Avisos emergentes (toast.success(...), toast.error(...)) con los colores del tema */}
      <Toaster
        position="top-center"
        offset={76}
        mobileOffset={76}
        closeButton
        toastOptions={{
          style: {
            background: 'var(--superficie)',
            color: 'var(--texto)',
            border: '1px solid var(--borde)',
            borderRadius: 'var(--radio-m)',
            boxShadow: 'var(--sombra-m)',
          },
        }}
      />
    </Tooltip.Provider>
  )
}

export default App

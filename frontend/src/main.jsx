import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import '@fontsource-variable/inter'
import './styles/tokens.css'
import './styles/base.css'
import './styles/layout.css'
import './styles/ui.css'
import './styles/paginas.css'
import App from './App.jsx'
import { AuthProvider } from './context/AuthContext.jsx'
import { aplicarTemaInicial } from './utils/tema'

// El tema (claro u oscuro) se aplica antes de mostrar nada, para que no haya parpadeo.
aplicarTemaInicial()

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <BrowserRouter>
      <AuthProvider>
        <App />
      </AuthProvider>
    </BrowserRouter>
  </StrictMode>,
)

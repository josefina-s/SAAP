import { Link } from 'react-router-dom'
import Aviso from './ui/Aviso'

// Avisa que el plan se replanificó solo (replanificación automática). El resumen ya trae el motivo
// y cuántas actividades se agregaron y se quitaron. "enlace": ofrecer ir al plan (en Inicio sí; en
// la pantalla del plan no hace falta).
export default function AvisoReplanificacionAutomatica({ resumen, enlace = true }) {
  if (!resumen) return null
  return (
    <Aviso tono="info">
      <p>
        Tu plan se replanificó automáticamente: {resumen}{' '}
        {enlace && <Link to="/plan">Ver el plan</Link>}
      </p>
    </Aviso>
  )
}

import { Bell } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { listarAlertas } from '../api/alertas'

const CADA_MINUTO = 60 * 1000

// Campana de la cabecera con la cantidad de alertas sin leer (CU-06).
// Se actualiza al cambiar de pantalla, cada minuto y cuando otra pantalla avisa un cambio.
export default function CampanaAlertas() {
  const { pathname } = useLocation()
  const [sinLeer, setSinLeer] = useState(0)

  const contar = useCallback(() => {
    listarAlertas()
      .then((alertas) => setSinLeer(alertas.filter((a) => !a.leida).length))
      .catch(() => {}) // si falla, la campana simplemente no muestra el número
  }, [])

  useEffect(() => {
    contar()
  }, [contar, pathname])

  useEffect(() => {
    const reloj = setInterval(contar, CADA_MINUTO)
    window.addEventListener('saap:alertas', contar)
    return () => {
      clearInterval(reloj)
      window.removeEventListener('saap:alertas', contar)
    }
  }, [contar])

  return (
    <Link
      to="/alertas"
      className="campana"
      aria-label={sinLeer > 0 ? `Alertas: ${sinLeer} sin leer` : 'Alertas'}
    >
      <Bell size={19} />
      {sinLeer > 0 && <span className="campana-numero">{sinLeer > 9 ? '9+' : sinLeer}</span>}
    </Link>
  )
}

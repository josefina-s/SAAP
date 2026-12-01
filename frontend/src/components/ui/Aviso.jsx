import { AlertCircle, AlertTriangle, CheckCircle2, Info } from 'lucide-react'

const ICONOS = {
  error: AlertCircle,
  exito: CheckCircle2,
  aviso: AlertTriangle,
  info: Info,
}

// Mensaje destacado dentro de la página.
//   tono: 'error' | 'exito' | 'aviso' | 'info'
export default function Aviso({ tono = 'info', titulo, className = '', children, ...props }) {
  const Icono = ICONOS[tono]
  return (
    <div className={`aviso aviso-${tono} ${className}`.trim()} role={tono === 'error' ? 'alert' : undefined} {...props}>
      <Icono size={18} />
      <div className="aviso-cuerpo">
        {titulo && <strong>{titulo}</strong>}
        {children}
      </div>
    </div>
  )
}

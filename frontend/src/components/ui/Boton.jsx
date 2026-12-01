import { Loader2 } from 'lucide-react'
import { Link } from 'react-router-dom'

// Botón del sistema de diseño.
//   variante: 'primario' | 'secundario' | 'fantasma' | 'peligro'
//   tamano: 's' | 'm' | 'l'
//   icono: componente de lucide-react (opcional)
//   to: si se indica, se muestra como enlace a esa ruta
//   cargando: muestra un indicador y deshabilita el botón
// Un botón sin texto (solo icono) necesita aria-label.
export default function Boton({
  variante = 'primario',
  tamano = 'm',
  icono: Icono,
  cargando = false,
  to,
  className = '',
  children,
  ...props
}) {
  const soloIcono = !children
  const clases = [
    'btn',
    `btn-${variante}`,
    tamano !== 'm' ? `btn-${tamano}` : '',
    soloIcono ? 'btn-icono' : '',
    className,
  ]
    .filter(Boolean)
    .join(' ')

  const contenido = (
    <>
      {cargando ? <Loader2 size={16} className="girar" /> : Icono && <Icono size={tamano === 's' ? 15 : 18} />}
      {children}
    </>
  )

  if (to) {
    return (
      <Link to={to} className={clases} {...props}>
        {contenido}
      </Link>
    )
  }
  return (
    <button type="button" className={clases} {...props} disabled={cargando || props.disabled}>
      {contenido}
    </button>
  )
}

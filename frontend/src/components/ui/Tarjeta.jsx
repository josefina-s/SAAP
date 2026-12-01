import { ChevronDown, ChevronUp } from 'lucide-react'
import { Link } from 'react-router-dom'
import Boton from './Boton'

// Tarjeta: el contenedor básico de la aplicación.
//   titulo, descripcion, icono, acciones: cabecera opcional
//   to: si se indica, toda la tarjeta es un enlace
//   abierta + onAlternar: la hace plegable. Cerrada, muestra solo la cabecera (con su descripcion como
//   resumen) y un botón para expandirla; el contenido (children) no se dibuja.
export default function Tarjeta({
  titulo, descripcion, icono: Icono, acciones, to, abierta, onAlternar, className = '', children, ...props
}) {
  const plegable = onAlternar !== undefined
  const contenido = plegable && !abierta ? null : children
  const botonPlegar = plegable && (
    <Boton
      variante="fantasma"
      tamano="s"
      icono={abierta ? ChevronUp : ChevronDown}
      aria-label={`${abierta ? 'Contraer' : 'Expandir'} ${titulo}`}
      aria-expanded={abierta}
      onClick={onAlternar}
    />
  )
  const cabecera = (titulo || acciones || plegable) && (
    <div className="tarjeta-cabecera">
      <div>
        <div className="tarjeta-titulo">
          {Icono && (
            <span className="icono-titulo">
              <Icono size={18} />
            </span>
          )}
          <h3>{titulo}</h3>
        </div>
        {descripcion && <p>{descripcion}</p>}
      </div>
      {(acciones || plegable) && (
        <div className="fila">
          {acciones}
          {botonPlegar}
        </div>
      )}
    </div>
  )

  if (to) {
    return (
      <Link to={to} className={`tarjeta tarjeta-enlace ${className}`.trim()} {...props}>
        {cabecera}
        {contenido}
      </Link>
    )
  }
  return (
    <section className={`tarjeta ${className}`.trim()} {...props}>
      {cabecera}
      {contenido}
    </section>
  )
}

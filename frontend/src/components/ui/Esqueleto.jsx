// Bloque gris animado que ocupa el lugar de lo que se está cargando.
export default function Esqueleto({ alto = 16, ancho = '100%', className = '' }) {
  return <div className={`esqueleto ${className}`.trim()} style={{ height: alto, width: ancho }} aria-hidden="true" />
}

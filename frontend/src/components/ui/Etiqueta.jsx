// Etiqueta de color para estados y datos cortos.
//   tono: 'neutro' | 'primario' | 'exito' | 'aviso' | 'peligro' | 'info'
export default function Etiqueta({ tono = 'neutro', icono: Icono, children, className = '' }) {
  return (
    <span className={`etiqueta etiqueta-${tono} ${className}`.trim()}>
      {Icono && <Icono size={13} />}
      {children}
    </span>
  )
}

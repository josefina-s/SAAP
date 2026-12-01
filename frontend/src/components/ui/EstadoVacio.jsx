// Lo que se muestra cuando todavía no hay datos: explica qué falta y qué hacer.
//   emoji o icono para ilustrar; accion: un botón (opcional)
export default function EstadoVacio({ emoji, icono: Icono, titulo, children, accion }) {
  return (
    <div className="estado-vacio">
      <div className="estado-vacio-icono">{Icono ? <Icono size={26} /> : emoji}</div>
      <h3>{titulo}</h3>
      {children && <p>{children}</p>}
      {accion}
    </div>
  )
}

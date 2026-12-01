// Campo de formulario: etiqueta + control (input, select...) + ayuda.
// El control va como children dentro del <label>, así que al hacer clic en
// el texto se enfoca el campo y los lectores de pantalla los asocian.
//   icono: icono de lucide-react a la izquierda del input (opcional)
//   accion: elemento a la derecha del input, por ejemplo un botón de "ver contraseña"
export default function Campo({ etiqueta, ayuda, icono: Icono, accion, className = '', children }) {
  return (
    <label className={`campo ${className}`.trim()}>
      <span className="campo-etiqueta">{etiqueta}</span>
      <span className={`campo-control ${Icono ? 'con-icono' : ''}`.trim()}>
        {Icono && <Icono size={17} className="campo-icono" />}
        {children}
        {accion && <span className="campo-accion">{accion}</span>}
      </span>
      {ayuda && <span className="campo-ayuda">{ayuda}</span>}
    </label>
  )
}

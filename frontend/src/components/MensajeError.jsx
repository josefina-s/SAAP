import Aviso from './ui/Aviso'

// Muestra el mensaje y los detalles de un ErrorApi (formato uniforme del
// backend: {codigo, mensaje, detalles}).
export default function MensajeError({ error }) {
  if (!error) {
    return null
  }
  return (
    <Aviso tono="error">
      <p>{error.message}</p>
      {error.detalles && error.detalles.length > 0 && (
        <ul>
          {error.detalles.map((detalle) => (
            <li key={detalle}>{detalle}</li>
          ))}
        </ul>
      )}
    </Aviso>
  )
}

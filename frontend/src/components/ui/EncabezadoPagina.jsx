// Título de cada pantalla, con una línea de descripción y acciones a la derecha.
export default function EncabezadoPagina({ titulo, subtitulo, acciones }) {
  return (
    <header className="pagina-encabezado">
      <div>
        <h1>{titulo}</h1>
        {subtitulo && <p>{subtitulo}</p>}
      </div>
      {acciones && <div className="pagina-acciones">{acciones}</div>}
    </header>
  )
}

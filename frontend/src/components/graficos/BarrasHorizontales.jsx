// Barras horizontales: una fila por elemento, con su nombre a la izquierda (el
// nombre es la identificación, no solo el color), la barra y el valor en la punta.
//   items: [{ clave, etiqueta, valor, texto, clase }]
//     clase: clase de color de materia (materia-0...) para pintar la barra con --mc
//   maximo: valor que ocupa todo el ancho (por defecto, el mayor de los items)
export default function BarrasHorizontales({ items, maximo, ariaLabel }) {
  const tope = maximo ?? Math.max(1, ...items.map((i) => i.valor))
  return (
    <ul className="barras-h" aria-label={ariaLabel}>
      {items.map((item) => (
        <li key={item.clave} className={item.clase || ''}>
          <span className="barras-h-nombre">
            <span className="punto-materia" />
            {item.etiqueta}
          </span>
          <span className="barras-h-pista">
            <span className="barras-h-barra" style={{ width: `${Math.max(1, (item.valor / tope) * 100)}%` }} />
          </span>
          <strong className="barras-h-valor numero">{item.texto}</strong>
        </li>
      ))}
    </ul>
  )
}

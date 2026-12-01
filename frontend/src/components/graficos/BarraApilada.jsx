// Barra apilada horizontal para una parte del total (por ejemplo, cumplidas /
// no cumplidas / pendientes). Cada estado lleva color, ícono y texto: el color
// nunca es lo único que lo identifica.
//   segmentos: [{ clave, etiqueta, valor, color, icono }]
export default function BarraApilada({ segmentos, ariaLabel }) {
  const visibles = segmentos.filter((s) => s.valor > 0)
  const resumen = segmentos.map((s) => `${s.etiqueta}: ${s.valor}`).join(', ')
  return (
    <div className="apilada-contenedor">
      <div className="apilada" role="img" aria-label={`${ariaLabel}. ${resumen}`}>
        {visibles.map((segmento) => (
          <span
            key={segmento.clave}
            className="apilada-segmento"
            style={{ flexGrow: segmento.valor, background: segmento.color }}
            title={`${segmento.etiqueta}: ${segmento.valor}`}
          />
        ))}
      </div>
      <ul className="leyenda leyenda-grande">
        {segmentos.map(({ clave, etiqueta, valor, color, icono: Icono }) => (
          <li key={clave}>
            <span className="leyenda-marca" style={{ background: color }} />
            {Icono && <Icono size={15} />}
            <span>{etiqueta}</span>
            <strong className="numero">{valor}</strong>
          </li>
        ))}
      </ul>
    </div>
  )
}

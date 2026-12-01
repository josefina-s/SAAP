import { escalaMinutos, minutosCompactos } from '../../utils/graficos'

// Gráfico de columnas hecho con HTML y CSS (sin librería de gráficos), para
// una o más series de minutos a lo largo de una línea de tiempo.
//   series: [{ nombre, color }]; con 2 o más se muestra la leyenda
//   datos: [{ clave, etiqueta, valores: [minutos por serie], tooltip: "texto" }]
//   cadaEtiqueta: se rotula una columna cada tantas, para que no se pisen los textos
// Marcas del gráfico: columnas de hasta 24 px con la punta redondeada y la base
// recta, 2 px de aire entre columnas, grilla de una línea fina y un cuadro de
// texto al pasar el mouse (o enfocar con el teclado) sobre cada columna.
export default function GraficoColumnas({ series, datos, cadaEtiqueta = 1, ariaLabel }) {
  const maximo = Math.max(0, ...datos.flatMap((d) => d.valores))
  const { tope, marcas } = escalaMinutos(maximo)

  return (
    <div className="grafico">
      {series.length > 1 && (
        <ul className="leyenda">
          {series.map((serie) => (
            <li key={serie.nombre}>
              <span className="leyenda-marca" style={{ background: serie.color }} />
              {serie.nombre}
            </li>
          ))}
        </ul>
      )}

      <div className="grafico-cuerpo" role="img" aria-label={ariaLabel}>
        <div className="grafico-area">
          {marcas.map((marca) => (
            <div key={marca} className="grafico-marca" style={{ bottom: `${(marca / tope) * 100}%` }}>
              <span>{minutosCompactos(marca)}</span>
            </div>
          ))}

          <div className="grafico-columnas">
            {datos.map((dato) => (
              <div key={dato.clave} className="columna-hit" tabIndex={0} aria-label={dato.tooltip}>
                {dato.valores.map((valor, i) => (
                  <div
                    key={series[i].nombre}
                    className="columna"
                    style={{ height: `${(valor / tope) * 100}%`, background: series[i].color }}
                  />
                ))}
                <div className="grafico-tooltip">{dato.tooltip}</div>
              </div>
            ))}
          </div>
        </div>

        <div className="grafico-eje-x">
          {datos.map((dato, i) => (
            <span key={dato.clave}>{i % cadaEtiqueta === 0 && <em>{dato.etiqueta}</em>}</span>
          ))}
        </div>
      </div>
    </div>
  )
}

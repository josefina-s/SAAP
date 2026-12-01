import { BarChart3, Table2 } from 'lucide-react'
import { useState } from 'react'
import Segmentado from '../ui/Segmentado'
import Tarjeta from '../ui/Tarjeta'

const VISTAS = [
  { valor: 'grafico', etiqueta: 'Gráfico', icono: BarChart3 },
  { valor: 'tabla', etiqueta: 'Tabla', icono: Table2 },
]

// Tarjeta para un gráfico, con un botón para ver los mismos datos como tabla
// (la tabla es la vista accesible: sirve para lectores de pantalla, para copiar
// valores exactos y para quien prefiere números).
//   tabla: { columnas: ["Fecha", "Horas"], filas: [["27 oct", "1 h"], ...] }
//   controles: elementos extra en la cabecera (por ejemplo, las pestañas Día / Semana / Mes)
export default function TarjetaGrafico({ titulo, descripcion, icono, controles, tabla, children }) {
  const [vista, setVista] = useState('grafico')
  return (
    <Tarjeta
      titulo={titulo}
      descripcion={descripcion}
      icono={icono}
      acciones={
        <>
          {controles}
          {tabla && <Segmentado etiqueta={`Vista de ${titulo}`} valor={vista} onCambiar={setVista} opciones={VISTAS} />}
        </>
      }
    >
      {vista === 'tabla' && tabla ? (
        <div className="tabla-datos">
          <table>
            <thead>
              <tr>
                {tabla.columnas.map((columna) => (
                  <th key={columna}>{columna}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {tabla.filas.map((fila, i) => (
                <tr key={i}>
                  {fila.map((celda, j) => (
                    <td key={j} className={j > 0 ? 'numero' : ''}>
                      {celda}
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        children
      )}
    </Tarjeta>
  )
}

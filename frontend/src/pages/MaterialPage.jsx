import { BookOpen } from 'lucide-react'
import { useEffect, useState } from 'react'
import { listarMaterias } from '../api/materias'
import MensajeError from '../components/MensajeError'
import PanelMaterial from '../components/PanelMaterial'
import Boton from '../components/ui/Boton'
import EncabezadoPagina from '../components/ui/EncabezadoPagina'
import EstadoVacio from '../components/ui/EstadoVacio'
import Esqueleto from '../components/ui/Esqueleto'

// CU-08: todo el material de estudio, de todas las materias, con búsqueda global.
export default function MaterialPage() {
  const [materias, setMaterias] = useState(null)
  const [error, setError] = useState(null)

  useEffect(() => {
    listarMaterias().then(setMaterias).catch(setError)
  }, [])

  return (
    <div className="pagina">
      <EncabezadoPagina titulo="Material de estudio" subtitulo="Tus apuntes, guías, videos y enlaces, de todas las materias, en un solo lugar." />
      <MensajeError error={error} />
      {materias === null && !error && <Esqueleto alto={220} />}
      {materias && materias.length === 0 && (
        <EstadoVacio
          icono={BookOpen}
          titulo="Primero cargá una materia"
          accion={
            <Boton to="/materias" variante="secundario">
              Ir a Materias
            </Boton>
          }
        >
          El material se asocia a una materia (y, si querés, a una unidad).
        </EstadoVacio>
      )}
      {materias && materias.length > 0 && <PanelMaterial materias={materias} />}
    </div>
  )
}

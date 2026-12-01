import { Eye, EyeOff, Lock } from 'lucide-react'
import { useState } from 'react'
import Boton from './ui/Boton'
import Campo from './ui/Campo'

// Campo de contraseña con un botón para mostrarla u ocultarla.
export default function CampoPassword({ etiqueta = 'Contraseña', ayuda, value, onChange, minLength }) {
  const [visible, setVisible] = useState(false)
  return (
    <Campo
      etiqueta={etiqueta}
      ayuda={ayuda}
      icono={Lock}
      accion={
        <Boton
          variante="fantasma"
          tamano="s"
          icono={visible ? EyeOff : Eye}
          aria-label={visible ? 'Ocultar contraseña' : 'Mostrar contraseña'}
          onClick={() => setVisible(!visible)}
        />
      }
    >
      <input
        type={visible ? 'text' : 'password'}
        value={value}
        onChange={onChange}
        minLength={minLength}
        autoComplete={minLength ? 'new-password' : 'current-password'}
        required
      />
    </Campo>
  )
}

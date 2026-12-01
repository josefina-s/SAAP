import { Switch } from 'radix-ui'

// Interruptor de encendido / apagado (Radix Switch).
export default function Interruptor({ activo, onCambiar, children }) {
  return (
    <label className="interruptor">
      <Switch.Root className="interruptor-pista" checked={activo} onCheckedChange={onCambiar}>
        <Switch.Thumb className="interruptor-bolita" />
      </Switch.Root>
      {children}
    </label>
  )
}

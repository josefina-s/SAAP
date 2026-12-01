import { Checkbox } from 'radix-ui'

// Casilla de verificación (Radix Checkbox) con su texto. La tilde es la misma
// del logo del sistema (public/favicon.svg), recortada al tamaño de la tilde.
export default function Casilla({ marcada, onCambiar, children }) {
  return (
    <label className="casilla">
      <Checkbox.Root className="casilla-caja" checked={marcada} onCheckedChange={(valor) => onCambiar(valor === true)}>
        <Checkbox.Indicator className="casilla-tilde">
          <svg viewBox="17 27 31 28" aria-hidden="true">
            <path d="M22.5 40.5l6.5 6.5L42 34" />
          </svg>
        </Checkbox.Indicator>
      </Checkbox.Root>
      <span>{children}</span>
    </label>
  )
}

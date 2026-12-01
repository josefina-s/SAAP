import { Tooltip } from 'radix-ui'

// Texto de ayuda que aparece al pasar el mouse o enfocar un elemento (Radix Tooltip).
// El proveedor (Tooltip.Provider) está una sola vez en App.jsx.
export default function Pista({ texto, children }) {
  return (
    <Tooltip.Root>
      <Tooltip.Trigger asChild>{children}</Tooltip.Trigger>
      <Tooltip.Portal>
        <Tooltip.Content className="pista" sideOffset={6}>
          {texto}
        </Tooltip.Content>
      </Tooltip.Portal>
    </Tooltip.Root>
  )
}

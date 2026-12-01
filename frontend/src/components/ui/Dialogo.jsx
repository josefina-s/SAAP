import { X } from 'lucide-react'
import { Dialog } from 'radix-ui'

// Ventana emergente (Radix Dialog): maneja el foco, la tecla Escape y los
// lectores de pantalla; acá solo se le pone el aspecto.
//   abierto / onCambiar: estado controlado desde la pantalla
//   ancho: ancho máximo en píxeles
export default function Dialogo({ abierto, onCambiar, titulo, descripcion, ancho = 520, children }) {
  return (
    <Dialog.Root open={abierto} onOpenChange={onCambiar}>
      <Dialog.Portal>
        <Dialog.Overlay className="dialogo-fondo" />
        <Dialog.Content className="dialogo" style={{ '--ancho-dialogo': `${ancho}px` }}>
          <Dialog.Title className="dialogo-titulo">{titulo}</Dialog.Title>
          <Dialog.Description className={descripcion ? 'dialogo-descripcion' : 'solo-lectores'}>
            {descripcion || titulo}
          </Dialog.Description>
          {children}
          <Dialog.Close className="dialogo-cerrar" aria-label="Cerrar">
            <X size={18} />
          </Dialog.Close>
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  )
}

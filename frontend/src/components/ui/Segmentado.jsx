import { ToggleGroup } from 'radix-ui'

// Elegir una opción entre pocas (Radix ToggleGroup).
//   opciones: [{ valor, etiqueta, icono, detalle }]
//   variante 'tarjetas': opciones grandes con una línea de explicación (usa "detalle")
export default function Segmentado({ valor, onCambiar, opciones, etiqueta, variante = 'barra' }) {
  const esTarjetas = variante === 'tarjetas'
  return (
    <ToggleGroup.Root
      type="single"
      value={valor}
      // Radix manda un valor vacío al volver a tocar la opción elegida: se ignora.
      onValueChange={(nuevo) => nuevo && onCambiar(nuevo)}
      aria-label={etiqueta}
      className={esTarjetas ? 'opciones' : 'segmentado'}
    >
      {opciones.map(({ valor: valorOpcion, etiqueta: texto, icono: Icono, detalle }) => (
        <ToggleGroup.Item
          key={valorOpcion}
          value={valorOpcion}
          className={esTarjetas ? 'opcion-tarjeta' : 'segmentado-opcion'}
        >
          {esTarjetas ? (
            <>
              <strong>
                {Icono && <Icono size={18} />}
                {texto}
              </strong>
              {detalle && <span>{detalle}</span>}
            </>
          ) : (
            <>
              {Icono && <Icono size={17} />}
              {texto}
            </>
          )}
        </ToggleGroup.Item>
      ))}
    </ToggleGroup.Root>
  )
}

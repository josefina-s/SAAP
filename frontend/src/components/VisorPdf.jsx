import { ChevronLeft, ChevronRight, Minus, Plus } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import Boton from './ui/Boton'
import Esqueleto from './ui/Esqueleto'

const PASO_ZOOM = 0.25
const ZOOM_MINIMO = 0.5
const ZOOM_MAXIMO = 3

// Visor de PDF dentro del sistema, hecho con pdf.js (la librería de Mozilla que usa Firefox).
// Muestra de a una página, con botones (o flechas del teclado) para pasar de página y para
// acercar o alejar. Se dibuja en un <canvas>, así que se ve igual en la computadora y en el
// celular, donde los navegadores no siempre saben mostrar un PDF.
//   archivo: el PDF como Blob (ya descargado con la sesión del estudiante)
export default function VisorPdf({ archivo }) {
  const [documento, setDocumento] = useState(null)
  const [pagina, setPagina] = useState(1)
  const [zoom, setZoom] = useState(1) // 1 = la página ocupa todo el ancho disponible
  const [error, setError] = useState(false)
  const contenedor = useRef(null)
  const lienzo = useRef(null)

  // Abre el PDF. pdf.js pesa bastante, así que se carga recién cuando alguien abre un PDF.
  useEffect(() => {
    let cancelado = false
    let carga = null // la tarea de carga de pdf.js: al cerrarla se libera el documento
    async function abrir() {
      try {
        const pdfjs = await import('pdfjs-dist')
        pdfjs.GlobalWorkerOptions.workerSrc = (await import('pdfjs-dist/build/pdf.worker.min.mjs?url')).default
        carga = pdfjs.getDocument({ data: new Uint8Array(await archivo.arrayBuffer()) })
        const abierto = await carga.promise
        if (!cancelado) setDocumento(abierto)
      } catch {
        if (!cancelado) setError(true)
      }
    }
    abrir()
    return () => {
      cancelado = true
      if (carga) carga.destroy()
    }
  }, [archivo])

  // Dibuja la página actual cada vez que cambia la página o el zoom.
  useEffect(() => {
    if (!documento) return undefined
    let tarea = null
    let cancelado = false
    async function dibujar() {
      const hoja = await documento.getPage(pagina)
      if (cancelado) return
      // La escala hace que la página ocupe el ancho del visor (por el zoom).
      const ancho = contenedor.current.clientWidth - 2
      const escala = (ancho / hoja.getViewport({ scale: 1 }).width) * zoom
      const vista = hoja.getViewport({ scale: escala })
      const pixeles = window.devicePixelRatio || 1 // más nítido en pantallas de alta densidad
      const canvas = lienzo.current
      canvas.width = Math.floor(vista.width * pixeles)
      canvas.height = Math.floor(vista.height * pixeles)
      canvas.style.width = `${Math.floor(vista.width)}px`
      canvas.style.height = `${Math.floor(vista.height)}px`
      tarea = hoja.render({
        canvas,
        viewport: vista,
        transform: pixeles === 1 ? null : [pixeles, 0, 0, pixeles, 0, 0],
      })
      try {
        await tarea.promise
      } catch {
        // si se cambió de página a mitad de dibujo, ese dibujo se cancela y no es un error
      }
    }
    dibujar()
    return () => {
      cancelado = true
      if (tarea) tarea.cancel()
    }
  }, [documento, pagina, zoom])

  const total = documento ? documento.numPages : 0

  function irA(numero) {
    setPagina(Math.min(Math.max(numero, 1), total))
    if (contenedor.current) contenedor.current.scrollTop = 0
  }

  function teclado(evento) {
    if (evento.key === 'ArrowRight' || evento.key === 'PageDown') irA(pagina + 1)
    if (evento.key === 'ArrowLeft' || evento.key === 'PageUp') irA(pagina - 1)
  }

  if (error) {
    return <p className="texto-suave">No se pudo mostrar este PDF. Probá descargarlo para abrirlo en tu equipo.</p>
  }

  return (
    <div className="visor-pdf-propio" onKeyDown={teclado}>
      <div className="visor-pdf-barra">
        <Boton variante="secundario" tamano="s" icono={ChevronLeft} aria-label="Página anterior" disabled={!documento || pagina <= 1} onClick={() => irA(pagina - 1)} />
        <span className="numero" aria-live="polite">
          {documento ? `Página ${pagina} de ${total}` : 'Abriendo…'}
        </span>
        <Boton variante="secundario" tamano="s" icono={ChevronRight} aria-label="Página siguiente" disabled={!documento || pagina >= total} onClick={() => irA(pagina + 1)} />
        <span className="visor-pdf-zoom">
          <Boton variante="fantasma" tamano="s" icono={Minus} aria-label="Alejar" disabled={zoom <= ZOOM_MINIMO} onClick={() => setZoom(zoom - PASO_ZOOM)} />
          <span className="numero">{Math.round(zoom * 100)} %</span>
          <Boton variante="fantasma" tamano="s" icono={Plus} aria-label="Acercar" disabled={zoom >= ZOOM_MAXIMO} onClick={() => setZoom(zoom + PASO_ZOOM)} />
        </span>
      </div>
      <div className="visor-pdf-hoja" ref={contenedor} tabIndex={0}>
        {!documento && <Esqueleto alto={320} />}
        <canvas ref={lienzo} aria-label={documento ? `Página ${pagina} del documento` : undefined} hidden={!documento} />
      </div>
    </div>
  )
}

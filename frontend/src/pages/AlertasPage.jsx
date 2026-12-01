import { BellRing, CheckCheck, RefreshCw, Sparkles } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { toast } from 'sonner'
import { avisarCambioDeAlertas, evaluarAlertas, listarAlertas, marcarAlertaLeida } from '../api/alertas'
import MensajeError from '../components/MensajeError'
import Boton from '../components/ui/Boton'
import EncabezadoPagina from '../components/ui/EncabezadoPagina'
import EstadoVacio from '../components/ui/EstadoVacio'
import Esqueleto from '../components/ui/Esqueleto'
import Etiqueta from '../components/ui/Etiqueta'
import Tarjeta from '../components/ui/Tarjeta'
import { fechaCorta, hora } from '../utils/fechas'

// CU-06: alertas del agente de seguimiento. Las genera el sistema cada hora cuando
// detecta un desvío (sesiones vencidas, bajo cumplimiento, evaluación cerca).
export default function AlertasPage() {
  const navegar = useNavigate()
  const [alertas, setAlertas] = useState(null)
  const [error, setError] = useState(null)
  const [revisando, setRevisando] = useState(false)
  const [marcandoTodas, setMarcandoTodas] = useState(false)

  const cargar = useCallback(async () => {
    try {
      setAlertas(await listarAlertas())
    } catch (err) {
      setError(err)
    }
  }, [])

  useEffect(() => {
    cargar()
  }, [cargar])

  async function revisarAhora() {
    setError(null)
    setRevisando(true)
    try {
      const nuevas = await evaluarAlertas()
      await cargar()
      avisarCambioDeAlertas()
      if (nuevas.length === 0) {
        toast.success('Revisé tu plan: no hay desvíos nuevos.')
      } else {
        toast.info(nuevas.length === 1 ? 'Hay una alerta nueva.' : `Hay ${nuevas.length} alertas nuevas.`)
      }
    } catch (err) {
      setError(err)
    } finally {
      setRevisando(false)
    }
  }

  async function marcarLeida(alerta) {
    try {
      const actualizada = await marcarAlertaLeida(alerta.id)
      setAlertas((actuales) => actuales.map((a) => (a.id === actualizada.id ? actualizada : a)))
      avisarCambioDeAlertas()
    } catch (err) {
      setError(err)
    }
  }

  // Marca como leídas todas las que están sin leer (una llamada por alerta, con el mismo endpoint de arriba).
  async function marcarTodasLeidas() {
    setError(null)
    setMarcandoTodas(true)
    try {
      const sinLeerAhora = alertas.filter((a) => !a.leida)
      await Promise.all(sinLeerAhora.map((a) => marcarAlertaLeida(a.id)))
      toast.success(sinLeerAhora.length === 1 ? 'Marqué la alerta como leída.' : `Marqué ${sinLeerAhora.length} alertas como leídas.`)
    } catch (err) {
      setError(err)
    } finally {
      // Se vuelve a pedir la lista: si alguna llamada falló, se ve cuáles quedaron sin leer.
      await cargar()
      avisarCambioDeAlertas()
      setMarcandoTodas(false)
    }
  }

  function replanificar(alerta) {
    if (!alerta.leida) marcarLeida(alerta)
    navegar('/plan', { state: { recalcular: true } })
  }

  const sinLeer = alertas ? alertas.filter((a) => !a.leida).length : 0

  return (
    <div className="pagina">
      <EncabezadoPagina
        titulo="Alertas"
        subtitulo="Avisos del asistente cuando detecta que te estás desviando del plan."
        acciones={
          <>
            {sinLeer > 0 && (
              <Boton variante="secundario" icono={CheckCheck} cargando={marcandoTodas} onClick={marcarTodasLeidas}>
                Marcar todas como leídas
              </Boton>
            )}
            <Boton variante="secundario" icono={RefreshCw} cargando={revisando} onClick={revisarAhora}>
              Revisar ahora
            </Boton>
          </>
        }
      />

      <MensajeError error={error} />

      {alertas === null && !error && <Esqueleto alto={120} />}

      {alertas && alertas.length === 0 && (
        <EstadoVacio icono={BellRing} titulo="No tenés alertas">
          Si te atrasás con el plan o se acerca una evaluación con poco avance, te aviso acá.
        </EstadoVacio>
      )}

      {alertas && alertas.length > 0 && (
        <div className="pila">
          {sinLeer > 0 && <p className="texto-suave">{sinLeer === 1 ? 'Tenés 1 alerta sin leer.' : `Tenés ${sinLeer} alertas sin leer.`}</p>}
          {alertas.map((alerta) => (
            <Tarjeta key={alerta.id} className={`alerta ${alerta.leida ? 'alerta-leida' : ''}`.trim()}>
              <div className="alerta-cabecera">
                <small className="texto-suave">
                  {fechaCorta(alerta.fecha)}, {hora(alerta.fecha)}
                </small>
                {!alerta.leida && <Etiqueta tono="primario">Nueva</Etiqueta>}
                {alerta.generadaConIa && (
                  <Etiqueta tono="info" icono={Sparkles}>
                    Redactada con IA
                  </Etiqueta>
                )}
              </div>
              <p className="alerta-mensaje">{alerta.mensaje}</p>
              <p className="texto-suave">{alerta.sugerencia}</p>
              <div className="fila">
                <Boton tamano="s" icono={RefreshCw} onClick={() => replanificar(alerta)}>
                  Replanificar
                </Boton>
                {!alerta.leida && (
                  <Boton tamano="s" variante="fantasma" icono={CheckCheck} onClick={() => marcarLeida(alerta)}>
                    Marcar como leída
                  </Boton>
                )}
              </div>
            </Tarjeta>
          ))}
        </div>
      )}
    </div>
  )
}

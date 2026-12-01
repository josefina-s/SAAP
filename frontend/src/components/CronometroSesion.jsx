import { Check, Pause, Play, Square } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { claseMateria } from '../utils/colores'
import {
  BLOQUES_POMODORO,
  fasePomodoro,
  formatearReloj,
  leerConfigPomodoro,
  mensajeDeFase,
  notificarFase,
  sonarAviso,
} from '../utils/estudio'
import Boton from './ui/Boton'

// Cuántos segundos queda destacado el aviso de que empezó una fase nueva.
const SEGUNDOS_DE_AVISO = 20

// Medidas del anillo (SVG): radio 88 y trazo de 12 dentro de un cuadro de 200.
const RADIO = 88
const CIRCUNFERENCIA = 2 * Math.PI * RADIO

// Fila de tomates: uno por cada bloque de concentración cumplido (4 en total).
function Tomates({ ganados }) {
  return (
    <div className="tomates" aria-label={`${ganados} de ${BLOQUES_POMODORO} tomates`}>
      {Array.from({ length: BLOQUES_POMODORO }, (_, i) => (
        <span key={i} className={`tomate ${i < ganados ? 'ganado' : ''}`}>
          🍅
        </span>
      ))}
    </div>
  )
}

// Anillo de progreso con el reloj adentro. progreso: de 0 a 1.
function Anillo({ progreso, children }) {
  return (
    <div className="anillo">
      <svg viewBox="0 0 200 200" aria-hidden="true">
        <circle className="anillo-pista" cx="100" cy="100" r={RADIO} />
        <circle
          className="anillo-avance"
          cx="100"
          cy="100"
          r={RADIO}
          strokeDasharray={CIRCUNFERENCIA}
          strokeDashoffset={CIRCUNFERENCIA * (1 - progreso)}
        />
      </svg>
      <div className="anillo-centro">{children}</div>
    </div>
  )
}

// CU-07 pasos 3 a 5: la sesión en curso. El tiempo lo lleva el servidor; acá solo se muestra.
//  - Pausar detiene el reloj (el tiempo en pausa no cuenta como estudio); Reanudar sigue desde ahí.
//  - Interrumpir cierra la sesión (se puede retomar durante la hora siguiente).
//  - Modo estudio: cronómetro que cuenta hacia adelante.
//  - Modo pomodoro: 4 bloques de concentración con descansos. Cada fase tiene
//    su cuenta regresiva, se avisa al pasar a la siguiente y se gana un tomate
//    por cada bloque cumplido.
export default function CronometroSesion({ sesion, deshabilitado, onFinalizar, onInterrumpir, onPausar, onReanudar }) {
  // Se arma con los segundos de estudio que informó el servidor (ya sin las pausas), no con fechaInicio,
  // para no depender de la zona horaria de esta máquina. Cada vez que el servidor manda la sesión
  // actualizada (al pausar o reanudar) se vuelve a medir desde ese valor.
  const [medicion, setMedicion] = useState(() => ({ sesion, medidoEn: Date.now() }))
  if (medicion.sesion !== sesion) setMedicion({ sesion, medidoEn: Date.now() })
  const [ahora, setAhora] = useState(() => Date.now())

  useEffect(() => {
    const temporizador = setInterval(() => setAhora(Date.now()), 1000)
    return () => clearInterval(temporizador)
  }, [])

  const enPausa = sesion.enPausa
  const desdeLaMedicion = enPausa ? 0 : Math.max(0, Math.floor((ahora - medicion.medidoEn) / 1000))
  const segundos = sesion.segundosTranscurridos + desdeLaMedicion
  const esPomodoro = sesion.modo === 'POMODORO'
  const config = leerConfigPomodoro(sesion.id)
  const fase = esPomodoro ? fasePomodoro(segundos, config) : null
  const mensaje = fase ? mensajeDeFase(fase, config) : null

  // Aviso (sonido y notificación) cada vez que cambia la fase. Al abrir la
  // página con una fase ya empezada no suena: solo cuando hay un cambio.
  const claveFase = fase ? fase.clave : null
  const claveAnterior = useRef(claveFase)
  useEffect(() => {
    if (claveFase !== claveAnterior.current) {
      claveAnterior.current = claveFase
      sonarAviso()
      notificarFase(mensaje)
    }
  }, [claveFase, mensaje])

  const recienCambio = fase && fase.segundosEnFase < SEGUNDOS_DE_AVISO && segundos > 0
  const clases = ['cronometro', claseMateria(sesion.materiaId)]
  if (fase && fase.enDescanso) clases.push('descanso')
  if (fase && fase.completo) clases.push('completo')
  if (enPausa) clases.push('en-pausa')

  // Avance de la fase actual (0 a 1), para el anillo.
  const progreso = fase ? (fase.completo ? 1 : fase.segundosEnFase / (fase.segundosEnFase + fase.segundosRestantes)) : 0

  return (
    <div className={clases.join(' ')}>
      <div className="cronometro-encabezado">
        <span className="punto-materia" />
        <div>
          <h2>
            Sesión en curso: {sesion.materiaNombre} ({esPomodoro ? 'pomodoro' : 'estudio'})
          </h2>
          {sesion.objetivo && <p className="texto-suave">Objetivo: {sesion.objetivo}</p>}
        </div>
      </div>

      {fase ? (
        <>
          <Tomates ganados={fase.tomates} />
          <Anillo progreso={progreso}>
            <span className="anillo-fase">
              {enPausa
                ? 'En pausa'
                : fase.completo
                  ? fase.nombre
                  : `Bloque ${fase.bloqueActual} de ${BLOQUES_POMODORO} · ${fase.nombre}`}
            </span>
            <span className="reloj numero">{formatearReloj(fase.segundosRestantes)}</span>
            <small className="numero">Total: {formatearReloj(segundos)}</small>
          </Anillo>
          {recienCambio && !enPausa && <p className="aviso-fase">{mensaje}</p>}
        </>
      ) : (
        <Anillo progreso={(segundos % 3600) / 3600}>
          <span className="anillo-fase">{enPausa ? 'En pausa' : 'Estudiando'}</span>
          <span className="reloj numero">{formatearReloj(segundos)}</span>
        </Anillo>
      )}

      <div className="fila cronometro-acciones">
        <Boton icono={Check} tamano="l" disabled={deshabilitado} onClick={onFinalizar}>
          {fase && fase.completo ? 'Finalizar y valorar' : 'Finalizar sesión'}
        </Boton>
        {!(fase && fase.completo) && (
          <Boton
            variante="secundario"
            icono={enPausa ? Play : Pause}
            disabled={deshabilitado}
            onClick={enPausa ? onReanudar : onPausar}
          >
            {enPausa ? 'Reanudar' : 'Pausar'}
          </Boton>
        )}
        {!(fase && fase.completo) && (
          <Boton variante="fantasma" icono={Square} disabled={deshabilitado} onClick={onInterrumpir}>
            Interrumpir
          </Boton>
        )}
      </div>
      {!(fase && fase.completo) && (
        <small className="texto-suave">
          Pausar detiene el reloj y seguís después. Interrumpir cierra la sesión (la podés retomar durante una hora).
        </small>
      )}
      {esPomodoro && <small>Los descansos no se cuentan como tiempo de estudio.</small>}
    </div>
  )
}

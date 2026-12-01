// Ayudas del cronómetro y del pomodoro (CU-07).
import { fechaCorta, hora } from './fechas'

// «5 nov 18:00–20:00 · Algebra · Matrices»: cómo se muestra una actividad del plan en los selectores.
export function describirActividad(actividad) {
  const unidad = actividad.unidadNombre ? ` · ${actividad.unidadNombre}` : ''
  return `${fechaCorta(actividad.fechaInicio)} ${hora(actividad.fechaInicio)}–${hora(actividad.fechaFin)} · ${actividad.materiaNombre}${unidad}`
}

export const POMODORO_POR_DEFECTO = { trabajo: 25, descanso: 5 }

const CLAVE_POMODORO = 'saap_pomodoro_'

// La configuración del pomodoro no se guarda en la base de datos: se
// recuerda en el navegador junto con el id de la sesión, para que
// sobreviva a recargar la página.
export function guardarConfigPomodoro(sesionId, config) {
  localStorage.setItem(CLAVE_POMODORO + sesionId, JSON.stringify(config))
}

export function leerConfigPomodoro(sesionId) {
  try {
    const guardada = JSON.parse(localStorage.getItem(CLAVE_POMODORO + sesionId))
    if (guardada && guardada.trabajo > 0 && guardada.descanso > 0) {
      return guardada
    }
  } catch {
    // si no se puede leer, se usa la configuración por defecto
  }
  return POMODORO_POR_DEFECTO
}

export function borrarConfigPomodoro(sesionId) {
  localStorage.removeItem(CLAVE_POMODORO + sesionId)
}

// 3725 -> "1:02:05"; 125 -> "02:05"
export function formatearReloj(segundos) {
  const horas = Math.floor(segundos / 3600)
  const minutos = Math.floor((segundos % 3600) / 60)
  const resto = segundos % 60
  const dos = (n) => String(n).padStart(2, '0')
  return horas > 0 ? `${horas}:${dos(minutos)}:${dos(resto)}` : `${dos(minutos)}:${dos(resto)}`
}

// 2.36 -> "2,36 h" (el backend manda el número con punto)
export function formatearHoras(horas) {
  return `${Number(horas).toLocaleString('es-AR', { maximumFractionDigits: 2 })} h`
}

// 90 -> "1 h 30 min"
export function formatearMinutos(minutos) {
  if (minutos === null || minutos === undefined) return '—'
  const horas = Math.floor(minutos / 60)
  const resto = minutos % 60
  if (horas === 0) return `${resto} min`
  return resto === 0 ? `${horas} h` : `${horas} h ${resto} min`
}

// Un pomodoro completo son 4 bloques de concentración, cada uno seguido de
// un descanso salvo el último (igual que CalculoPomodoro en el backend):
//   concentración, descanso, concentración, descanso, concentración, descanso, concentración
// Por cada bloque de concentración cumplido se gana un tomate.
export const BLOQUES_POMODORO = 4

// En qué fase del pomodoro se está según el tiempo transcurrido.
//   clave: identifica la fase (cambia cuando se pasa a la siguiente)
//   tomates: bloques de concentración ya cumplidos (0 a 4)
//   segundosEnFase: hace cuánto empezó la fase actual
export function fasePomodoro(segundos, { trabajo, descanso }) {
  const trabajoSegundos = trabajo * 60
  const cicloSegundos = (trabajo + descanso) * 60
  const totalSegundos = BLOQUES_POMODORO * trabajoSegundos + (BLOQUES_POMODORO - 1) * descanso * 60

  if (segundos >= totalSegundos) {
    return {
      clave: 'completo',
      nombre: 'Pomodoro completo',
      completo: true,
      enDescanso: false,
      bloqueActual: BLOQUES_POMODORO,
      tomates: BLOQUES_POMODORO,
      segundosRestantes: 0,
      segundosEnFase: segundos - totalSegundos,
    }
  }

  const ciclo = Math.floor(segundos / cicloSegundos) // 0 a 3: el bloque en el que estamos
  const posicion = segundos - ciclo * cicloSegundos
  const enConcentracion = posicion < trabajoSegundos
  return {
    clave: `${enConcentracion ? 'concentracion' : 'descanso'}-${ciclo}`,
    nombre: enConcentracion ? 'Concentración' : 'Descanso',
    completo: false,
    enDescanso: !enConcentracion,
    bloqueActual: ciclo + 1,
    tomates: ciclo + (enConcentracion ? 0 : 1),
    segundosRestantes: enConcentracion ? trabajoSegundos - posicion : cicloSegundos - posicion,
    segundosEnFase: enConcentracion ? posicion : posicion - trabajoSegundos,
  }
}

// Mensaje para el estudiante cuando empieza una fase nueva.
export function mensajeDeFase(fase, { trabajo, descanso }) {
  if (fase.completo) {
    return `¡Pomodoro completo! Ganaste los ${BLOQUES_POMODORO} tomates. Finalizá la sesión para valorarla.`
  }
  if (fase.enDescanso) {
    return `¡Terminó el bloque ${fase.bloqueActual}! Tomá un descanso de ${descanso} minutos.`
  }
  return `Terminó el descanso. Empieza el bloque ${fase.bloqueActual} de ${BLOQUES_POMODORO}: ${trabajo} minutos de concentración.`
}

// Avisos al cambiar de fase: un sonido corto y, si el estudiante lo permitió,
// una notificación del navegador (sirve si está en otra pestaña).
export function sonarAviso() {
  try {
    const Contexto = window.AudioContext || window.webkitAudioContext
    const contexto = new Contexto()
    const oscilador = contexto.createOscillator()
    const volumen = contexto.createGain()
    oscilador.connect(volumen)
    volumen.connect(contexto.destination)
    oscilador.frequency.value = 880
    volumen.gain.value = 0.2
    oscilador.start()
    oscilador.stop(contexto.currentTime + 0.6)
  } catch {
    // sin audio disponible, queda el aviso en pantalla
  }
}

// Conviene llamarla al iniciar el pomodoro (tras un clic del estudiante).
export function pedirPermisoNotificaciones() {
  if ('Notification' in window && Notification.permission === 'default') {
    Notification.requestPermission()
  }
}

export function notificarFase(texto) {
  if ('Notification' in window && Notification.permission === 'granted') {
    new Notification('SAAP · Pomodoro', { body: texto })
  }
}

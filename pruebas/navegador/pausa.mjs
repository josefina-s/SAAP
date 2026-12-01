// Pruebas de la pantalla de Estudio: pausar y reanudar el cronómetro (modo estudio y pomodoro) y deshacer
// una interrupción hecha sin querer («Retomar»). Se corre contra el frontend indicado en SAAP_URL.
import { chromium } from 'playwright'

const URL = process.env.SAAP_URL || 'http://localhost:5173'
const fallos = []
const erroresConsola = []

function verificar(descripcion, condicion, detalle = '') {
  console.log(`  [${condicion ? 'OK  ' : 'FALLA'}] ${descripcion} ${detalle}`)
  if (!condicion) fallos.push(descripcion)
}

// "01:05" o "1:02:05" -> segundos
function segundosDelReloj(texto) {
  return texto.trim().split(':').map(Number).reduce((suma, parte) => suma * 60 + parte, 0)
}

const navegador = await chromium.launch({ channel: 'chrome', headless: true })
const contexto = await navegador.newContext({ viewport: { width: 1280, height: 1000 }, colorScheme: 'light' })
const p = await contexto.newPage()
p.on('console', (m) => { if (m.type() === 'error' && !m.text().includes('40')) erroresConsola.push(m.text()) })
p.on('pageerror', (e) => erroresConsola.push('pageerror: ' + e.message))

async function api(metodo, ruta, cuerpo) {
  return p.evaluate(async ({ metodo, ruta, cuerpo }) => {
    const r = await fetch('/api' + ruta, {
      method: metodo,
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + localStorage.getItem('saap_token') },
      body: cuerpo ? JSON.stringify(cuerpo) : undefined,
    })
    return { estado: r.status, cuerpo: await r.json().catch(() => null) }
  }, { metodo, ruta, cuerpo })
}

const formInicio = () => p.locator('form').first()
const selectMateria = (form) => form.locator('label', { hasText: /^Materia/ }).locator('select')
const reloj = async () => segundosDelReloj(await p.locator('.reloj').innerText())

console.log('== Preparación')
await p.goto(URL + '/registro')
await p.locator('input').nth(0).fill('Pausa Prueba')
await p.locator('input[type=email]').fill(`pausa${Date.now()}@saap.test`)
await p.locator('input[type=password]').fill('password123')
await p.getByRole('button', { name: /registr/i }).click()
await p.waitForURL(URL + '/')
await api('POST', '/materias', { nombre: 'Algebra', dificultad: 3 })
await p.getByRole('link', { name: 'Estudio', exact: true }).click()
await p.waitForURL('**/estudio')
await p.getByRole('heading', { name: 'Iniciar una sesión' }).waitFor()

console.log('== Modo estudio: pausar y reanudar')
await selectMateria(formInicio()).selectOption({ label: 'Algebra' })
await p.getByRole('button', { name: 'Iniciar sesión' }).click()
await p.locator('.cronometro').waitFor()
await p.waitForTimeout(3200)
verificar('sin pausa se ofrecen Pausar, Finalizar e Interrumpir',
  (await p.getByRole('button', { name: 'Pausar' }).count()) === 1 && (await p.getByRole('button', { name: 'Finalizar sesión' }).count()) === 1
  && (await p.getByRole('button', { name: 'Interrumpir' }).count()) === 1)
verificar('hay una explicación de la diferencia entre Pausar e Interrumpir', /Pausar detiene el reloj/.test(await p.locator('.cronometro').innerText()))
await p.getByRole('button', { name: 'Pausar' }).click()
await p.getByRole('button', { name: 'Reanudar' }).waitFor()
const alPausar = await reloj()
verificar(`al pausar el reloj queda en ${alPausar} s y la pantalla dice «En pausa»`, alPausar >= 3 && /En pausa/.test(await p.locator('.cronometro').innerText()))
verificar('el cronómetro tiene el estilo de pausa', (await p.locator('.cronometro.en-pausa').count()) === 1)
await p.waitForTimeout(3500)
verificar('en pausa el reloj no avanza', (await reloj()) === alPausar, `(${await reloj()} s)`)
await p.reload()
await p.locator('.cronometro.en-pausa').waitFor()
const trasRecargar = await reloj()
verificar('al recargar la página sigue en pausa y con el mismo tiempo', Math.abs(trasRecargar - alPausar) <= 1, `(${trasRecargar} s)`)
await p.getByRole('button', { name: 'Reanudar' }).click()
await p.getByRole('button', { name: 'Pausar' }).waitFor()
await p.waitForTimeout(3200)
const trasReanudar = await reloj()
verificar('al reanudar el reloj sigue desde donde quedó, sin sumar la pausa', trasReanudar >= alPausar + 2 && trasReanudar <= alPausar + 6, `(${trasReanudar} s)`)

console.log('== Interrumpir sin querer y retomar')
await p.getByRole('button', { name: 'Interrumpir' }).click()
await p.getByRole('heading', { name: 'Sesión interrumpida' }).waitFor()
verificar('al interrumpir se ofrece retomar la sesión', (await p.getByRole('button', { name: 'Retomar la sesión' }).count()) === 1)
await p.screenshot({ path: process.env.CAPTURAS ? process.env.CAPTURAS + '/estudio-interrumpida.png' : 'pausa-interrumpida.png', fullPage: true })
await p.getByRole('button', { name: 'Retomar la sesión' }).click()
await p.locator('.cronometro').waitFor()
const trasRetomar = await reloj()
verificar('retomar vuelve al cronómetro con el tiempo que ya llevaba', trasRetomar >= trasReanudar && trasRetomar <= trasReanudar + 6, `(${trasRetomar} s)`)
verificar('retomar deja la sesión corriendo (sin pausa)', (await p.getByRole('button', { name: 'Pausar' }).count()) === 1)
const enCurso = (await api('GET', '/sesiones/en-curso')).cuerpo
verificar('el servidor la tiene EN_CURSO', enCurso && enCurso.estado === 'EN_CURSO' && enCurso.enPausa === false)

console.log('== Interrumpir, recargar y retomar desde el historial')
await p.getByRole('button', { name: 'Interrumpir' }).click()
await p.getByRole('heading', { name: 'Sesión interrumpida' }).waitFor()
await p.reload()
await p.getByRole('heading', { name: 'Iniciar una sesión' }).waitFor()
const fila = p.locator('.historial-sesiones li').first()
verificar('en el historial la interrumpida reciente tiene el botón Retomar', (await fila.getByRole('button', { name: 'Retomar' }).count()) === 1)
await fila.getByRole('button', { name: 'Retomar' }).click()
await p.locator('.cronometro').waitFor()
verificar('retomar desde el historial vuelve al cronómetro', true)
await p.getByRole('button', { name: 'Finalizar sesión' }).click()
await p.getByRole('heading', { name: 'Sesión finalizada' }).waitFor()
verificar('una sesión finalizada ya no ofrece retomar', (await p.getByRole('button', { name: 'Retomar la sesión' }).count()) === 0)
await p.getByRole('button', { name: 'Omitir' }).click()
await p.getByRole('heading', { name: 'Iniciar una sesión' }).waitFor()
verificar('en el historial la finalizada no tiene Retomar', (await p.locator('.historial-sesiones li').first().getByRole('button', { name: 'Retomar' }).count()) === 0)

console.log('== Pomodoro: pausa y retomar conservan la configuración')
await p.getByRole('radio', { name: /Pomodoro/ }).click()
await formInicio().getByLabel('Concentración (minutos)').fill('1')
await formInicio().getByLabel('Descanso (minutos)').fill('1')
await selectMateria(formInicio()).selectOption({ label: 'Algebra' })
await p.getByRole('button', { name: 'Iniciar sesión' }).click()
await p.locator('.cronometro').waitFor()
await p.waitForTimeout(2200)
const antes = await reloj()
await p.getByRole('button', { name: 'Pausar' }).click()
await p.getByRole('button', { name: 'Reanudar' }).waitFor()
verificar('en pomodoro la pausa también muestra «En pausa» y deja la cuenta regresiva quieta',
  /En pausa/.test(await p.locator('.cronometro').innerText()) && (await reloj()) <= antes)
const congelado = await reloj()
await p.waitForTimeout(3000)
verificar('el pomodoro en pausa no avanza', (await reloj()) === congelado)
await p.getByRole('button', { name: 'Reanudar' }).click()
await p.getByRole('button', { name: 'Interrumpir' }).click()
await p.getByRole('heading', { name: 'Sesión interrumpida' }).waitFor()
await p.getByRole('button', { name: 'Retomar la sesión' }).click()
await p.locator('.cronometro').waitFor()
verificar('al retomar el pomodoro sigue con su configuración de 1 minuto (cuenta regresiva de 1:00 o menos)', (await reloj()) <= 60)
verificar('y muestra la fase de concentración', /Concentración/.test(await p.locator('.cronometro').innerText()))
await p.getByRole('button', { name: 'Finalizar sesión' }).click()
await p.getByRole('heading', { name: 'Sesión finalizada' }).waitFor()
await p.getByRole('button', { name: 'Omitir' }).click()

console.log('== Celular: sin scroll horizontal con la sesión en pausa')
await p.setViewportSize({ width: 375, height: 800 })
await p.getByRole('radio', { name: /Estudio/ }).first().click().catch(() => {})
await selectMateria(formInicio()).selectOption({ label: 'Algebra' })
await p.getByRole('button', { name: 'Iniciar sesión' }).click()
await p.locator('.cronometro').waitFor()
await p.getByRole('button', { name: 'Pausar' }).click()
await p.getByRole('button', { name: 'Reanudar' }).waitFor()
const ancho = await p.evaluate(() => ({ cuerpo: document.documentElement.scrollWidth, ventana: window.innerWidth }))
verificar('el cronómetro en pausa no genera scroll horizontal', ancho.cuerpo <= ancho.ventana, `(${ancho.cuerpo} de ${ancho.ventana})`)
await p.getByRole('button', { name: 'Reanudar' }).click()
await p.getByRole('button', { name: 'Finalizar sesión' }).click()
await p.getByRole('button', { name: 'Omitir' }).click()

verificar('sin errores en la consola del navegador', erroresConsola.length === 0, erroresConsola.join(' | '))
await navegador.close()
console.log(fallos.length === 0 ? '\nPAUSA: TODO OK' : `\nPAUSA: ${fallos.length} FALLAS`)
process.exit(fallos.length === 0 ? 0 : 1)

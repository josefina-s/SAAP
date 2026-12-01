import { chromium } from 'playwright'

const CARPETA = (process.env.CAPTURAS || 'capturas-tmp') + '/'
const URL = process.env.SAAP_URL || 'http://localhost:5173'
const fallos = []
const erroresConsola = []

function verificar(descripcion, condicion, detalle = '') {
  console.log(`  [${condicion ? 'OK  ' : 'FALLA'}] ${descripcion} ${detalle}`)
  if (!condicion) fallos.push(descripcion)
}

const navegador = await chromium.launch({ channel: 'chrome', headless: true })
const contexto = await navegador.newContext({ viewport: { width: 1280, height: 900 } })

// Se simulan las notificaciones y el sonido para poder contar cuantas veces se avisa.
await contexto.addInitScript(() => {
  window.__avisos = { notificaciones: [], sonidos: 0 }
  window.Notification = class {
    static permission = 'granted'
    static requestPermission() { return Promise.resolve('granted') }
    constructor(titulo, opciones) { window.__avisos.notificaciones.push(opciones.body) }
  }
  window.AudioContext = class {
    constructor() { window.__avisos.sonidos++ }
    createOscillator() { return { connect() {}, frequency: {}, start() {}, stop() {} } }
    createGain() { return { connect() {}, gain: {} } }
    get destination() { return {} }
    get currentTime() { return 0 }
  }
})

const pagina = await contexto.newPage()
pagina.on('console', (m) => { if (m.type() === 'error') erroresConsola.push(m.text()) })
pagina.on('pageerror', (e) => erroresConsola.push('pageerror: ' + e.message))

async function api(metodo, ruta, cuerpo) {
  return pagina.evaluate(async ({ metodo, ruta, cuerpo }) => {
    const r = await fetch('/api' + ruta, {
      method: metodo,
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + localStorage.getItem('saap_token') },
      body: cuerpo ? JSON.stringify(cuerpo) : undefined,
    })
    return { estado: r.status, cuerpo: await r.json().catch(() => null) }
  }, { metodo, ruta, cuerpo })
}

const ganados = () => pagina.locator('.tomate.ganado').count()
const textoCronometro = () => pagina.locator('.cronometro').innerText()

console.log('== Preparacion')
await pagina.goto(URL + '/registro')
await pagina.locator('input').nth(0).fill('Pia Prueba')
await pagina.locator('input[type=email]').fill(`pia${Date.now()}@saap.test`)
await pagina.locator('input[type=password]').fill('password123')
await pagina.getByRole('button', { name: /registr/i }).click()
await pagina.waitForURL(URL + '/')
await api('POST', '/materias', { nombre: 'Quimica', dificultad: 3 })

console.log('== Formulario del pomodoro')
await pagina.getByRole('link', { name: 'Estudio', exact: true }).click()
await pagina.waitForURL('**/estudio')
const form = pagina.locator('form').first()
await pagina.getByRole('radio', { name: /Pomodoro/ }).click()
verificar('explica los 4 bloques y los tomates', /4 bloques de concentración/.test(await form.innerText()) && /tomate/.test(await form.innerText()))
verificar('la configuracion por defecto es 25 y 5', (await form.getByLabel('Concentración (minutos)').inputValue()) === '25' && (await form.getByLabel('Descanso (minutos)').inputValue()) === '5')
await form.locator('label', { hasText: /^Materia/ }).locator('select').selectOption({ label: 'Quimica' })

// A partir de aca se controla el reloj del navegador: la sesion empieza "ahora" y se adelanta el tiempo.
await contexto.clock.install()
await pagina.getByRole('button', { name: 'Iniciar sesión' }).click()
await pagina.locator('.cronometro').waitFor()

console.log('== Bloque 1: concentracion')
verificar('hay 4 tomates en pantalla y ninguno ganado', (await pagina.locator('.tomate').count()) === 4 && (await ganados()) === 0)
let texto = await textoCronometro()
verificar('empieza en Bloque 1 de 4 · Concentración con cuenta regresiva desde 25:00', /Bloque 1 de 4 · Concentración/.test(texto) && /2[45]:\d\d/.test(await pagina.locator('.reloj').innerText()), `(${await pagina.locator('.reloj').innerText()})`)
await pagina.screenshot({ path: CARPETA + '11-pomodoro-inicio.png', fullPage: true })

await contexto.clock.runFor('24:00')
verificar('a los 24 minutos todavia no hay tomate ni aviso', (await ganados()) === 0 && (await pagina.evaluate(() => window.__avisos.sonidos)) === 0)

console.log('== Fin del bloque 1: aviso y primer tomate')
await contexto.clock.runFor('01:10')
texto = await textoCronometro()
verificar('pasa a Descanso del bloque 1', /Bloque 1 de 4 · Descanso/.test(texto) && (await pagina.locator('.cronometro.descanso').count()) === 1)
verificar('aparece el primer tomate', (await ganados()) === 1)
verificar('se muestra el aviso en pantalla', /Terminó el bloque 1! Tomá un descanso de 5 minutos/.test(await pagina.locator('.aviso-fase').innerText()))
let avisos = await pagina.evaluate(() => window.__avisos)
verificar('sonó un aviso y se envió una notificación', avisos.sonidos === 1 && avisos.notificaciones.length === 1, `(${avisos.sonidos} sonidos, ${avisos.notificaciones.length} notificaciones)`)
verificar('la cuenta regresiva del descanso arranca en 5:00', /0[45]:\d\d/.test(await pagina.locator('.reloj').innerText()), `(${await pagina.locator('.reloj').innerText()})`)
await pagina.screenshot({ path: CARPETA + '12-pomodoro-descanso1.png', fullPage: true })

console.log('== Fin del descanso: bloque 2')
await contexto.clock.runFor('05:00')
verificar('empieza el Bloque 2 de 4 · Concentración (sigue 1 tomate)', /Bloque 2 de 4 · Concentración/.test(await textoCronometro()) && (await ganados()) === 1)
verificar('avisa que empieza el bloque 2', /Terminó el descanso. Empieza el bloque 2 de 4/.test(await pagina.locator('.aviso-fase').innerText()))

console.log('== Bloques 2, 3 y 4')
await contexto.clock.runFor('25:00')
verificar('segundo tomate al terminar el bloque 2', (await ganados()) === 2 && /Bloque 2 de 4 · Descanso/.test(await textoCronometro()))
await pagina.screenshot({ path: CARPETA + '13-pomodoro-2-tomates.png', fullPage: true })
await contexto.clock.runFor('05:00')
await contexto.clock.runFor('25:00')
verificar('tercer tomate al terminar el bloque 3', (await ganados()) === 3 && /Bloque 3 de 4 · Descanso/.test(await textoCronometro()))
await contexto.clock.runFor('05:00')
verificar('empieza el bloque 4 y se ve que es el ultimo', /Bloque 4 de 4 · Concentración/.test(await textoCronometro()))
await contexto.clock.runFor('25:30')

console.log('== Pomodoro completo')
texto = await textoCronometro()
verificar('se muestran los 4 tomates ganados', (await ganados()) === 4)
verificar('dice Pomodoro completo y no hay descanso despues del bloque 4', /Pomodoro completo/.test(texto) && !/Bloque 4 de 4 · Descanso/.test(texto))
verificar('el boton principal pasa a "Finalizar y valorar" y desaparece Interrumpir', (await pagina.getByRole('button', { name: 'Finalizar y valorar' }).count()) === 1 && (await pagina.getByRole('button', { name: 'Interrumpir' }).count()) === 0)
avisos = await pagina.evaluate(() => window.__avisos)
verificar('en total se aviso 7 veces (3 descansos, 3 inicios de bloque y el final)', avisos.sonidos === 7 && avisos.notificaciones.length === 7, `(${avisos.sonidos} sonidos, ${avisos.notificaciones.length} notificaciones)`)
console.log('    notificaciones:', avisos.notificaciones)
await pagina.screenshot({ path: CARPETA + '14-pomodoro-completo.png', fullPage: true })

await pagina.getByRole('button', { name: 'Finalizar y valorar' }).click()
await pagina.getByRole('heading', { name: 'Sesión finalizada' }).waitFor()
verificar('al finalizar se pide la valoracion', true)
await pagina.getByRole('button', { name: 'Omitir' }).click()
await pagina.getByRole('heading', { name: 'Iniciar una sesión' }).waitFor()
verificar('la sesion pomodoro queda en el historial', /Pomodoro/.test(await pagina.locator('.historial-sesiones').innerText()))

const relevantes = erroresConsola.filter((e) => !/status of (400|404|409)/.test(e))
console.log('\nErrores de consola:', relevantes.length ? relevantes : 'ninguno')
await navegador.close()
if (fallos.length || relevantes.length) {
  console.log('FALLARON:', fallos)
  process.exit(1)
}
console.log('TODO OK')

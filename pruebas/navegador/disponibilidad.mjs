// Pruebas de la pantalla de Disponibilidad: los bloques de la semana tipo tienen que entrar en la tarjeta
// de su día (también los «no disponibles», que tienen más texto) y poder quitarse.
import { chromium } from 'playwright'

const URL = process.env.SAAP_URL || 'http://localhost:5173'
const fallos = []
const erroresConsola = []

function verificar(descripcion, condicion, detalle = '') {
  console.log(`  [${condicion ? 'OK  ' : 'FALLA'}] ${descripcion} ${detalle}`)
  if (!condicion) fallos.push(descripcion)
}

const navegador = await chromium.launch({ channel: 'chrome', headless: true })
const contexto = await navegador.newContext({ viewport: { width: 1280, height: 900 }, colorScheme: 'light' })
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

await p.goto(`${URL}/registro`)
await p.locator('input').nth(0).fill('Disponibilidad')
await p.locator('input[type=email]').fill(`disp${Date.now()}@saap.test`)
await p.locator('input[type=password]').fill('password123')
await p.getByRole('button', { name: /registr/i }).click()
await p.waitForURL(`${URL}/`)

// Un bloque disponible y uno NO disponible (el de más texto) en cada tipo de día
await api('POST', '/disponibilidad', { diaSemana: 1, horaInicio: '18:00', horaFin: '21:00' })
await api('POST', '/disponibilidad', { diaSemana: 7, horaInicio: '16:00', horaFin: '18:00', esDisponible: false })
await api('POST', '/disponibilidad', { diaSemana: 3, horaInicio: '09:00', horaFin: '12:00', esDisponible: false })
await api('POST', '/disponibilidad/excepciones', { fecha: '2030-01-10', horaInicio: '00:00', horaFin: '23:59', esDisponible: false })

// Cada bloque y su botón de quitar tienen que quedar dentro de la tarjeta de su día
async function revisarAncho(ancho) {
  await p.setViewportSize({ width: ancho, height: 900 })
  await p.goto(`${URL}/disponibilidad`)
  await p.locator('.dia .bloque').first().waitFor()
  const afuera = await p.evaluate(() => {
    const problemas = []
    for (const dia of document.querySelectorAll('.dia')) {
      const caja = dia.getBoundingClientRect()
      for (const el of dia.querySelectorAll('.bloque, .bloque button')) {
        const r = el.getBoundingClientRect()
        if (r.right > caja.right + 0.5 || r.left < caja.left - 0.5) {
          problemas.push(`${dia.querySelector('h3').innerText}: ${el.tagName} se sale (${Math.round(r.right - caja.right)} px)`)
        }
      }
    }
    return problemas
  })
  verificar(`a ${ancho} px los bloques y su botón de quitar quedan dentro de la tarjeta`, afuera.length === 0, afuera.join(' | '))
  verificar(`a ${ancho} px no hay scroll horizontal`, await p.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth))
}

console.log('== Semana tipo: que los bloques entren en la tarjeta del día')
for (const ancho of [1920, 1366, 1280, 1100, 1000, 900, 800, 400]) await revisarAncho(ancho)

console.log('\n== Quitar un bloque no disponible')
await p.setViewportSize({ width: 1280, height: 900 })
await p.goto(`${URL}/disponibilidad`)
await p.locator('.dia .bloque.bloqueado').first().waitFor()
await p.screenshot({ path: 'disponibilidad-semana.png' })
const boton = p.getByRole('button', { name: 'Quitar el bloque 16:00–18:00' })
verificar('el botón de quitar el bloque no disponible es visible', await boton.isVisible())
await boton.click()
await p.waitForFunction(() => !document.body.innerText.includes('16:00–18:00'))
verificar('el bloque no disponible se quitó', (await api('GET', '/disponibilidad')).cuerpo.filter((b) => b.diaSemana === 7).length === 0)
verificar('los demás bloques siguen', (await api('GET', '/disponibilidad')).cuerpo.length === 3)

console.log('\n== Una pantalla con la excepción puntual también se ve bien')
await p.getByRole('tab', { name: /Excepciones/ }).click()
await p.locator('.lista-excepciones').waitFor()
const textoExcepcion = await p.locator('.lista-excepciones').innerText()
verificar('la excepción puntual aparece con su fecha y el tipo', textoExcepcion.includes('10 ene') && textoExcepcion.includes('Bloquea tiempo'), textoExcepcion.split('\n').join(' '))

console.log('')
console.log('== Horarios que cruzan la medianoche (se cargan desde el formulario)')
await p.goto(`${URL}/disponibilidad`)
await p.getByRole('tab', { name: /Semana/ }).click()
const formSemana = p.locator('form', { hasText: 'Agregar bloque' })
verificar('el formulario explica qué pasa si el horario cruza la medianoche', /pasada la medianoche/.test(await formSemana.innerText()))
async function cargarBloque(dia, desde, hasta) {
  await formSemana.locator('select').selectOption(String(dia))
  await formSemana.locator('input[type=time]').nth(0).fill(desde)
  await formSemana.locator('input[type=time]').nth(1).fill(hasta)
  await formSemana.getByRole('button', { name: 'Agregar bloque' }).click()
}
await cargarBloque(3, '23:44', '00:44')
await p.getByText(/cruza la medianoche, se guardó en dos días/).waitFor()
let todos = (await api('GET', '/disponibilidad')).cuerpo
const resumen = (b) => `${b.horaInicio.slice(0, 5)}-${b.horaFin.slice(0, 5)}`
verificar('de 23:44 a 00:44 el miércoles queda 23:44-23:59', todos.some((b) => b.recurrente && b.diaSemana === 3 && resumen(b) === '23:44-23:59'))
verificar('y el jueves 00:00-00:44', todos.some((b) => b.recurrente && b.diaSemana === 4 && resumen(b) === '00:00-00:44'))
verificar('los dos horarios se ven en la semana', (await p.locator('.dia .bloque', { hasText: '23:44–23:59' }).count()) === 1 && (await p.locator('.dia .bloque', { hasText: '00:00–00:44' }).count()) === 1)
await cargarBloque(2, '22:00', '00:00')
await p.waitForFunction(() => document.body.innerText.includes('22:00–23:59'))
todos = (await api('GET', '/disponibilidad')).cuerpo
verificar('«Hasta» 00:00 es el final del día: martes 22:00-23:59 (un solo bloque)', todos.filter((b) => b.recurrente && b.diaSemana === 2).length === 1 && todos.some((b) => b.diaSemana === 2 && resumen(b) === '22:00-23:59'))
await cargarBloque(5, '10:00', '09:00')
await p.getByText(/más de 12 horas/).waitFor()
verificar('un «Hasta» anterior que daría más de 12 horas se rechaza con un mensaje claro', true)
verificar('y no guarda nada del viernes', !(await api('GET', '/disponibilidad')).cuerpo.some((b) => b.recurrente && b.diaSemana === 5))
await p.getByRole('tab', { name: /Excepciones/ }).click()
const formExcepcion = p.locator('form', { hasText: 'Agregar excepción' })
await formExcepcion.locator('input[type=date]').fill('2030-02-10')
await formExcepcion.locator('input[type=time]').nth(0).fill('23:00')
await formExcepcion.locator('input[type=time]').nth(1).fill('01:00')
await formExcepcion.getByRole('button', { name: 'Agregar excepción' }).click()
await p.getByText(/Excepción agregada: cruza la medianoche/).waitFor()
todos = (await api('GET', '/disponibilidad')).cuerpo
verificar('la excepción del 10/02 de 23:00 a 01:00 queda en dos fechas',
  todos.some((b) => b.fecha === '2030-02-10' && resumen(b) === '23:00-23:59') && todos.some((b) => b.fecha === '2030-02-11' && resumen(b) === '00:00-01:00'))

console.log('')
console.log('== Tiempo extra dentro de las próximas 2 horas: el plan no lo usa y se avisa')
// "Ahora" en Buenos Aires (el navegador puede tener otra zona)
const ahoraBA = new Date().toLocaleString('sv-SE', { timeZone: 'America/Argentina/Buenos_Aires' }) // 2026-11-05 00:04:10
const [diaBA, horaBA] = ahoraBA.split(' ')
const minutosBA = Number(horaBA.slice(0, 2)) * 60 + Number(horaBA.slice(3, 5))
const aHora = (m) => `${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`
if (minutosBA + 40 < 24 * 60) {
  await p.goto(`${URL}/disponibilidad`)
  await p.getByRole('tab', { name: /Excepciones/ }).click()
  const formEx = p.locator('form', { hasText: 'Agregar excepción' })
  // por defecto la excepción BLOQUEA tiempo: se enciende «Agrega tiempo»
  const interruptor = formEx.getByRole('switch')
  if ((await interruptor.getAttribute('aria-checked')) !== 'true') await interruptor.click()
  await formEx.locator('input[type=date]').fill(diaBA)
  await formEx.locator('input[type=time]').nth(0).fill(aHora(minutosBA + 5))
  await formEx.locator('input[type=time]').nth(1).fill(aHora(minutosBA + 40))
  await formEx.getByRole('button', { name: 'Agregar excepción' }).click()
  await p.getByText('Este horario no se va a usar en el plan').waitFor()
  verificar('el formulario avisa que el plan no va a usar ese tiempo extra', /no lo va a usar/.test(await formEx.innerText()) && /2 horas/.test(await formEx.innerText()))
  // para el día siguiente no hay aviso
  const manana = new Date(new Date(diaBA + 'T12:00:00Z').getTime() + 86400000).toISOString().slice(0, 10)
  await formEx.locator('input[type=date]').fill(manana)
  await formEx.locator('input[type=time]').nth(0).fill('10:00')
  await formEx.locator('input[type=time]').nth(1).fill('11:00')
  await formEx.getByRole('button', { name: 'Agregar excepción' }).click()
  await p.waitForFunction(() => !document.body.innerText.includes('Este horario no se va a usar en el plan'))
  verificar('un tiempo extra para el día siguiente no avisa nada', true)
  const respuesta = await api('POST', '/disponibilidad/excepciones', { fecha: diaBA, horaInicio: aHora(minutosBA + 50), horaFin: aHora(minutosBA + 80 > 1439 ? 1439 : minutosBA + 80), esDisponible: true })
  verificar('la API trae el campo «aviso» (vacío si el horario sí se puede usar)', respuesta.estado === 201 && 'aviso' in respuesta.cuerpo, JSON.stringify(respuesta.cuerpo))
} else {
  console.log('  (se omite: faltan menos de 40 minutos para la medianoche)')
}

verificar('sin errores de consola', erroresConsola.length === 0, erroresConsola.join(' | '))
await navegador.close()
console.log(fallos.length ? `\nFALLARON: ${fallos.join('; ')}` : '\nTODO OK')
process.exit(fallos.length ? 1 : 0)

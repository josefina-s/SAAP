// Pruebas de la marca: el logo en la barra y el ícono de la pestaña del navegador.
import { chromium } from 'playwright'

const URL = process.env.SAAP_URL || 'http://localhost:5173'
const fallos = []
const erroresConsola = []

function verificar(descripcion, condicion, detalle = '') {
  console.log(`  [${condicion ? 'OK  ' : 'FALLA'}] ${descripcion} ${detalle}`)
  if (!condicion) fallos.push(descripcion)
}

const navegador = await chromium.launch({ channel: 'chrome', headless: true })
const contexto = await navegador.newContext({ viewport: { width: 1280, height: 800 }, colorScheme: 'light' })
const p = await contexto.newPage()
p.on('console', (m) => { if (m.type() === 'error' && !m.text().includes('40')) erroresConsola.push(m.text()) })
p.on('pageerror', (e) => erroresConsola.push('pageerror: ' + e.message))

console.log('== Pestaña del navegador')
await p.goto(`${URL}/`)
await p.locator('.marca').waitFor()
const iconos = await p.evaluate(() => [...document.querySelectorAll('link[rel~=icon], link[rel=apple-touch-icon]')].map((l) => ({ rel: l.rel, href: l.getAttribute('href'), tipo: l.type })))
verificar('declara el ícono SVG, el PNG de respaldo y el de iOS', iconos.some((i) => i.href === '/favicon.svg') && iconos.some((i) => i.href === '/favicon-32.png') && iconos.some((i) => i.rel === 'apple-touch-icon'), JSON.stringify(iconos.map((i) => i.href)))
for (const archivo of ['/favicon.svg', '/favicon-32.png', '/apple-touch-icon.png']) {
  const r = await p.request.get(URL + archivo)
  verificar(`${archivo} se sirve correctamente`, r.status() === 200 && (await r.body()).length > 500, `(${r.status()}, ${(await r.body()).length} bytes)`)
}
const svg = await (await p.request.get(URL + '/favicon.svg')).text()
verificar('el favicon es el logo de SAAP (ya no el de Vite)', svg.includes('<title>SAAP</title>') && !svg.includes('863bff'))
verificar('el título de la pestaña es SAAP', (await p.title()).startsWith('SAAP'), `(${await p.title()})`)

console.log('\n== Logo en la barra')
const logo = p.locator('.marca img.marca-logo')
await logo.waitFor()
const medidas = await logo.evaluate((img) => ({ ancho: img.naturalWidth, cargado: img.complete, mostrado: img.getBoundingClientRect().width, src: img.getAttribute('src') }))
verificar('el logo de la barra es la imagen del favicon, cargada', medidas.src === '/favicon.svg' && medidas.cargado && medidas.ancho > 0, JSON.stringify(medidas))
verificar('ya no está el emoji del gorro de graduado', !(await p.locator('header').innerText()).includes('🎓'))
await p.screenshot({ path: 'marca-claro.png', clip: { x: 0, y: 0, width: 1280, height: 70 } })

// Con sesión iniciada y en el tema oscuro
await p.goto(`${URL}/registro`)
await p.locator('input').nth(0).fill('Marca')
await p.locator('input[type=email]').fill(`marca${Date.now()}@saap.test`)
await p.locator('input[type=password]').fill('password123')
await p.getByRole('button', { name: /registr/i }).click()
await p.waitForURL(`${URL}/`)
await p.getByRole('button', { name: /tema/i }).click().catch(() => {})
await p.screenshot({ path: 'marca-sesion.png', clip: { x: 0, y: 0, width: 1280, height: 70 } })
verificar('el logo se ve en las pantallas con sesión iniciada', await p.locator('.marca img.marca-logo').isVisible())

console.log('\n== Celular')
await p.setViewportSize({ width: 400, height: 800 })
await p.reload()
await p.locator('.marca img.marca-logo').waitFor()
verificar('el logo se ve en el celular y no hay scroll horizontal', (await p.locator('.marca img.marca-logo').isVisible()) && (await p.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)))

verificar('sin errores de consola', erroresConsola.length === 0, erroresConsola.join(' | '))
await navegador.close()
console.log(fallos.length ? `\nFALLARON: ${fallos.join('; ')}` : '\nTODO OK')
process.exit(fallos.length ? 1 : 0)

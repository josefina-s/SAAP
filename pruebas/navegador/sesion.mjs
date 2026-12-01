import { chromium } from 'playwright'

// Sesión vencida: si el token ya no sirve, el backend responde 401 NO_AUTENTICADO y la app cierra la
// sesión, lleva al login y explica por qué (antes se veía un 403 sin explicación). Usuario temporal @saap.test.
const URL = process.env.SAAP_URL || 'http://localhost:5173'
const fallos = []
const erroresConsola = []

function verificar(descripcion, condicion, detalle = '') {
  console.log(`  [${condicion ? 'OK  ' : 'FALLA'}] ${descripcion} ${detalle}`)
  if (!condicion) fallos.push(descripcion)
}

const navegador = await chromium.launch({ channel: 'chrome', headless: true })
const pagina = await (await navegador.newContext({ viewport: { width: 1280, height: 900 } })).newPage()
pagina.on('console', (m) => { if (m.type() === 'error' && !/40[0-9]/.test(m.text())) erroresConsola.push(m.text()) })
pagina.on('pageerror', (e) => erroresConsola.push('pageerror: ' + e.message))

console.log('== Sesión vencida')
await pagina.goto(`${URL}/registro`)
const sesion = await pagina.evaluate(async () => {
  const r = await fetch('/api/auth/registro', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ nombre: 'Sesion Vencida', email: `casossesion${Date.now()}@saap.test`, password: 'clave1234' }),
  })
  return r.json()
})
await pagina.evaluate((s) => {
  localStorage.setItem('saap_token', 'token-vencido')
  localStorage.setItem('saap_usuario', JSON.stringify({ id: s.usuarioId, nombre: s.nombre, email: s.email }))
}, sesion)

const sinToken = await pagina.evaluate(async () => (await fetch('/api/planes/1', { method: 'DELETE' })).status)
verificar('un pedido sin token a un endpoint protegido responde 401 (antes 403)', sinToken === 401, `(${sinToken})`)

await pagina.goto(`${URL}/plan`)
await pagina.waitForURL(`${URL}/login`)
verificar('con el token vencido se vuelve al login', true)
await pagina.getByText(/Tu sesión venció/).waitFor()
verificar('el login explica que la sesión venció', true)
verificar('se borró la sesión guardada', (await pagina.evaluate(() => localStorage.getItem('saap_token'))) === null)

// Una contraseña mala sigue siendo un error de login común, no una sesión vencida.
await pagina.reload()
verificar('al recargar el login ya no repite el aviso', (await pagina.getByText(/Tu sesión venció/).count()) === 0)
await pagina.locator('input[type=email]').fill('nadie@saap.test')
await pagina.locator('input[type=password]').fill('contraseña-equivocada')
await pagina.getByRole('button', { name: /iniciar|ingresar|entrar/i }).last().click()
await pagina.getByText('El correo o la contraseña son incorrectos').waitFor()
verificar('una contraseña equivocada muestra su propio mensaje', true)

await navegador.close()
console.log(`\nErrores de consola: ${erroresConsola.length ? erroresConsola.join(' | ') : 'ninguno'}`)
if (erroresConsola.length) fallos.push('errores de consola')
console.log(fallos.length ? `\nFALLARON ${fallos.length}: ${fallos.join('; ')}` : '\nTODO OK')
process.exit(fallos.length ? 1 : 0)

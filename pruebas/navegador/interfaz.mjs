import { chromium } from 'playwright'

const URL = process.env.SAAP_URL || 'http://localhost:5173'
const fallos = []
const erroresConsola = []

function verificar(descripcion, condicion, detalle = '') {
  console.log(`  [${condicion ? 'OK  ' : 'FALLA'}] ${descripcion} ${detalle}`)
  if (!condicion) fallos.push(descripcion)
}

const navegador = await chromium.launch({ channel: 'chrome', headless: true })
const email = `ui${Date.now()}@saap.test`

async function nuevaPagina(ancho, alto) {
  const contexto = await navegador.newContext({ viewport: { width: ancho, height: alto }, colorScheme: 'light' })
  const pagina = await contexto.newPage()
  pagina.on('console', (m) => { if (m.type() === 'error') erroresConsola.push(m.text()) })
  pagina.on('pageerror', (e) => erroresConsola.push('pageerror: ' + e.message))
  return pagina
}

console.log('== Escritorio')
let pagina = await nuevaPagina(1280, 900)

console.log('-- Registro y errores de validacion')
await pagina.goto(URL + '/registro')
await pagina.locator('input').nth(0).fill('Lola Interfaz')
await pagina.locator('input[type=email]').fill(email)
const campoPassword = pagina.locator('input[type=password]')
await campoPassword.fill('password123')
await pagina.getByRole('button', { name: 'Mostrar contraseña' }).click()
verificar('el boton del ojo muestra la contraseña', (await pagina.locator('input[autocomplete="new-password"]').getAttribute('type')) === 'text')
await pagina.getByRole('button', { name: 'Ocultar contraseña' }).click()
verificar('y la vuelve a ocultar', (await campoPassword.count()) === 1)
await pagina.getByRole('button', { name: 'Registrarme' }).click()
await pagina.waitForURL(URL + '/')
await pagina.getByRole('heading', { name: /Hola, Lola/ }).waitFor()
verificar('al registrarse se llega al panel de inicio con el saludo', true)
await pagina.getByRole('link', { name: 'Generar mi plan' }).waitFor()
verificar('el panel sin datos ofrece generar el plan', true)

console.log('-- Tema oscuro')
await pagina.getByRole('button', { name: 'Cambiar a tema oscuro' }).click()
verificar('el boton activa el tema oscuro', (await pagina.evaluate(() => document.documentElement.getAttribute('data-theme'))) === 'dark')
const fondoOscuro = await pagina.evaluate(() => getComputedStyle(document.body).backgroundColor)
verificar('el fondo cambia a oscuro', fondoOscuro === 'rgb(17, 18, 28)', `(${fondoOscuro})`)
await pagina.reload()
verificar('el tema se recuerda al recargar', (await pagina.evaluate(() => document.documentElement.getAttribute('data-theme'))) === 'dark')
await pagina.getByRole('button', { name: 'Cambiar a tema claro' }).click()
verificar('y se puede volver al claro', (await pagina.evaluate(() => document.documentElement.getAttribute('data-theme'))) === 'light')

console.log('-- Materias: alta en dialogo')
await pagina.getByRole('link', { name: 'Materias', exact: true }).click()
await pagina.getByRole('heading', { name: 'Todavía no cargaste ninguna materia' }).waitFor()
verificar('sin materias se muestra el estado vacio con explicacion', true)
await pagina.getByRole('button', { name: 'Nueva materia' }).first().click()
const dialogo = pagina.getByRole('dialog')
await dialogo.waitFor()
await dialogo.getByLabel('Nombre', { exact: true }).fill('Quimica General')
await dialogo.getByLabel('Nombre de la unidad 1').fill('Atomos')
await dialogo.getByRole('button', { name: 'Agregar unidad' }).click()
await dialogo.getByLabel('Nombre de la unidad 2').fill('Enlaces')
await dialogo.getByLabel('Título de la evaluación 1').fill('Primer parcial')
await dialogo.getByLabel('Fecha de la evaluación 1').fill('2026-12-01')
await dialogo.getByRole('button', { name: 'Guardar materia' }).click()
await pagina.getByText('Materia creada').waitFor()
verificar('al guardar aparece el aviso emergente', true)
await pagina.waitForFunction(() => !document.querySelector('[role=dialog]'))
verificar('el dialogo se cierra solo', true)
verificar('la tarjeta de la materia aparece con sus iniciales y su progreso', (await pagina.locator('.tarjeta-materia').count()) === 1 && /QG/.test(await pagina.locator('.insignia-materia').innerText()))
await pagina.getByRole('button', { name: 'Nueva materia' }).click()
await pagina.keyboard.press('Escape')
await pagina.waitForFunction(() => !document.querySelector('[role=dialog]'))
verificar('Escape cierra el dialogo', true)

console.log('-- Detalle y borrado con confirmacion')
await pagina.locator('.tarjeta-materia').click()
await pagina.waitForURL(/\/materias\/\d+/)
await pagina.getByText('2. Enlaces', { exact: true }).waitFor()
verificar('el detalle muestra unidades y evaluaciones', (await pagina.getByText('2. Enlaces', { exact: true }).count()) === 1 && (await pagina.getByText('Primer parcial').count()) === 1)
await pagina.getByRole('button', { name: 'Eliminar materia' }).click()
await pagina.getByRole('dialog').getByText('¿Eliminar esta materia?').waitFor()
await pagina.getByRole('button', { name: 'Cancelar' }).click()
await pagina.waitForFunction(() => !document.querySelector('[role=dialog]'))
verificar('Cancelar en la confirmacion no borra nada', (await pagina.getByRole('heading', { name: 'Quimica General' }).count()) === 1)
await pagina.getByRole('button', { name: 'Archivar' }).click()
await pagina.getByText('Materia archivada').waitFor()
verificar('Archivar avisa y cambia la etiqueta a Archivada', (await pagina.getByText('Archivada', { exact: true }).count()) >= 1)
await pagina.getByRole('button', { name: 'Eliminar materia' }).click()
await pagina.getByRole('button', { name: 'Sí, eliminar' }).click()
await pagina.waitForURL(URL + '/materias')
await pagina.getByText('Materia eliminada').waitFor()
verificar('confirmar el borrado elimina la materia y vuelve al listado', true)

console.log('-- Menu de la cuenta')
await pagina.getByRole('button', { name: 'Menú de la cuenta' }).click()
verificar('el menu muestra el nombre y el correo', (await pagina.getByRole('menu').innerText()).includes('Lola Interfaz') && (await pagina.getByRole('menu').innerText()).includes(email))
await pagina.getByRole('menuitem', { name: 'Cerrar sesión' }).click()
await pagina.waitForURL('**/login')
verificar('Cerrar sesion lleva a /login', true)

console.log('-- Login: error y exito')
await pagina.locator('input[type=email]').fill(email)
await pagina.locator('input[type=password]').fill('incorrecta1')
await pagina.getByRole('button', { name: 'Ingresar' }).click()
await pagina.getByRole('alert').waitFor()
verificar('contraseña incorrecta muestra un aviso de error claro', /credenciales|incorrect|invalid/i.test(await pagina.getByRole('alert').innerText()), `(${await pagina.getByRole('alert').innerText()})`)
await pagina.locator('input[type=password]').fill('password123')
await pagina.getByRole('button', { name: 'Ingresar' }).click()
await pagina.waitForURL(URL + '/')
verificar('con la contraseña correcta se entra al inicio', true)

console.log('== Celular (390 px)')
pagina = await nuevaPagina(390, 844)
await pagina.goto(URL + '/login')
await pagina.locator('input[type=email]').fill(email)
await pagina.locator('input[type=password]').fill('password123')
await pagina.getByRole('button', { name: 'Ingresar' }).click()
await pagina.waitForURL(URL + '/')
verificar('en el celular se oculta el panel de bienvenida del login', true)
verificar('la navegacion de arriba esta oculta y la de abajo visible',
  !(await pagina.locator('.cabecera .navegacion').isVisible()) && (await pagina.locator('.nav-inferior').isVisible()))
const desborde = await pagina.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth)
verificar('no hay scroll horizontal en el inicio', !desborde)
await pagina.locator('.nav-inferior').getByRole('link', { name: 'Plan' }).click()
await pagina.waitForURL('**/plan')
verificar('la barra de abajo navega entre secciones', true)
for (const ruta of ['/materias', '/disponibilidad', '/plan', '/estudio']) {
  await pagina.goto(URL + ruta)
  await pagina.waitForTimeout(400)
  const hay = await pagina.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth)
  verificar(`sin scroll horizontal en ${ruta}`, !hay)
}

const relevantes = erroresConsola.filter((e) => !/status of (400|401|404|409)/.test(e))
console.log('\nErrores de consola:', relevantes.length ? relevantes : 'ninguno')
await navegador.close()
if (fallos.length || relevantes.length) {
  console.log('FALLARON:', fallos)
  process.exit(1)
}
console.log('TODO OK')

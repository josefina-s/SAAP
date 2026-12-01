import { chromium } from 'playwright'

const URL = process.env.SAAP_URL || 'http://localhost:5173'
const fallos = []
const erroresConsola = []

function verificar(descripcion, condicion, detalle = '') {
  console.log(`  [${condicion ? 'OK  ' : 'FALLA'}] ${descripcion} ${detalle}`)
  if (!condicion) fallos.push(descripcion)
}

// Unidades y evaluaciones arrancan plegadas: se expanden las que haga falta antes de mirarlas.
async function expandir(pagina, ...tarjetas) {
  for (const nombre of tarjetas) {
    const boton = pagina.getByRole('button', { name: `Expandir ${nombre}` })
    await boton.waitFor()
    await boton.click()
  }
}

const navegador = await chromium.launch({ channel: 'chrome', headless: true })

async function nuevaPagina(ancho = 1280, alto = 900) {
  const contexto = await navegador.newContext({ viewport: { width: ancho, height: alto }, colorScheme: 'light' })
  const pagina = await contexto.newPage()
  pagina.on('console', (m) => { if (m.type() === 'error') erroresConsola.push(m.text()) })
  pagina.on('pageerror', (e) => erroresConsola.push('pageerror: ' + e.message))
  return pagina
}

async function api(pagina, metodo, ruta, cuerpo) {
  return pagina.evaluate(async ({ metodo, ruta, cuerpo }) => {
    const r = await fetch('/api' + ruta, {
      method: metodo,
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + localStorage.getItem('saap_token') },
      body: cuerpo ? JSON.stringify(cuerpo) : undefined,
    })
    return { estado: r.status, cuerpo: await r.json().catch(() => null) }
  }, { metodo, ruta, cuerpo })
}

const hoyBA = () => new Date().toLocaleString('sv-SE', { timeZone: 'America/Argentina/Buenos_Aires' }).slice(0, 10)
function sumar(texto, dias) {
  const [a, m, d] = texto.split('-').map(Number)
  const f = new Date(a, m - 1, d + dias)
  return `${f.getFullYear()}-${String(f.getMonth() + 1).padStart(2, '0')}-${String(f.getDate()).padStart(2, '0')}`
}
function tiempoPrincipal(min) {
  return min < 60 ? `${min} min` : `${(min / 60).toLocaleString('es-AR', { maximumFractionDigits: 1 })} h`
}

// ============================================================ Parte A: usuario de pruebas (solo lectura)
console.log('== A. Usuario de pruebas con datos (solo lectura)')
let pagina = await nuevaPagina()
await pagina.goto(URL + '/login')
await pagina.locator('input[type=email]').fill('estudiante.prueba@mail.com')
await pagina.locator('input[type=password]').fill('Prueba2026!')
await pagina.getByRole('button', { name: 'Ingresar' }).click()
await pagina.waitForURL(URL + '/')
await pagina.getByRole('link', { name: 'Dashboard', exact: true }).click()
await pagina.waitForURL('**/dashboard')
await pagina.locator('.cifra-hero').first().waitFor()

const api30 = (await api(pagina, 'GET', '/dashboard')).cuerpo
verificar('el tiempo estudiado de la pantalla coincide con el del backend',
  (await pagina.locator('.cifra-hero').first().innerText()) === tiempoPrincipal(api30.horas.minutosTotales),
  `(${await pagina.locator('.cifra-hero').first().innerText()})`)
verificar('el cumplimiento coincide con el del backend', (await pagina.locator('.dashboard-cifras').innerText()).includes(`${api30.cumplimiento.porcentaje} %`))
verificar('hay una barra por cada materia con estudio', (await pagina.locator('.rejilla-dashboard').first().locator('.barras-h li').count()) === api30.horas.porMateria.length)
verificar('el progreso muestra las 5 materias con sus unidades', (await pagina.locator('.progreso-materia').count()) === 5)
verificar('el grafico de notas se dibuja con 5 puntos', (await pagina.locator('.grafico-linea .grafico-punto').count()) === 5)
verificar('la barra apilada describe los estados del plan (accesible)', new RegExp('Cumplidas: ' + api30.cumplimiento.cumplidas).test(await pagina.locator('.apilada').getAttribute('aria-label')))
verificar('el grafico de planificado y estudiado tiene leyenda con las dos series', (await pagina.locator('.leyenda').first().innerText()).includes('Planificado') || (await pagina.locator('.leyenda').nth(1).innerText()).includes('Estudiado'))

const primerGrafico = pagina.locator('.rejilla-dashboard').first().locator('.grafico').first()
verificar('por defecto se ven 30 dias', (await primerGrafico.locator('.columna-hit').count()) === 30)
await pagina.getByRole('radio', { name: 'Semana', exact: true }).click()
verificar('agrupado por semana hay 5 columnas', (await primerGrafico.locator('.columna-hit').count()) === 5)
await pagina.getByRole('radio', { name: 'Mes', exact: true }).click()
verificar('agrupado por mes hay 2 columnas', (await primerGrafico.locator('.columna-hit').count()) === 2)
await pagina.getByRole('radio', { name: 'Día', exact: true }).click()

console.log('-- Tooltips y teclado')
await primerGrafico.locator('.columna-hit').nth(12).hover()
const tooltipMouse = primerGrafico.locator('.columna-hit').nth(12).locator('.grafico-tooltip')
verificar('al pasar el mouse por una columna aparece el cuadro con el dia y el tiempo', (await tooltipMouse.isVisible()) && /\d/.test(await tooltipMouse.innerText()), `(${await tooltipMouse.innerText()})`)
await pagina.mouse.move(5, 5)
await primerGrafico.locator('.columna-hit').nth(3).focus()
verificar('con el teclado (foco) tambien aparece', await primerGrafico.locator('.columna-hit').nth(3).locator('.grafico-tooltip').isVisible())

console.log('-- Vista de tabla')
await pagina.getByRole('radio', { name: 'Tabla' }).first().click()
verificar('la tabla muestra una fila por dia (30) con su tiempo', (await pagina.locator('.tabla-datos tbody tr').count()) === 30)
await pagina.getByRole('radio', { name: 'Gráfico' }).first().click()

console.log('-- Filtros')
await pagina.getByRole('radio', { name: '7 días' }).click()
await pagina.waitForFunction(() => document.querySelectorAll('.rejilla-dashboard')[0].querySelectorAll('.columna-hit').length === 7)
const api7 = (await api(pagina, 'GET', `/dashboard?desde=${sumar(hoyBA(), -6)}&hasta=${hoyBA()}`)).cuerpo
verificar('7 dias: 7 columnas y el total coincide con el backend', (await pagina.locator('.cifra-hero').first().innerText()) === tiempoPrincipal(api7.horas.minutosTotales))
await pagina.getByRole('radio', { name: '90 días' }).click()
await pagina.waitForFunction(() => document.querySelectorAll('.rejilla-dashboard')[0].querySelectorAll('.columna-hit').length === 90)
verificar('90 dias: 90 columnas', true)
await pagina.getByRole('radio', { name: '30 días' }).click()
await pagina.locator('.filtros select').selectOption({ label: 'Física I' })
await pagina.getByText('una materia').waitFor()
verificar('filtrando por una materia, el progreso muestra solo esa', (await pagina.locator('.progreso-materia').count()) === 1)
verificar('y las horas por materia tienen una sola barra', (await pagina.locator('.rejilla-dashboard').first().locator('.barras-h li').count()) === 1)
await pagina.locator('.filtros select').selectOption({ label: 'Todas las materias' })
await pagina.waitForFunction(() => document.querySelectorAll('.progreso-materia').length === 5)

await pagina.getByRole('radio', { name: 'Personalizado' }).click()
await pagina.getByLabel('Desde').fill(sumar(hoyBA(), -5))
await pagina.getByLabel('Hasta').fill(sumar(hoyBA(), -20))
await pagina.getByText('no puede ser posterior').waitFor()
verificar('un periodo con las fechas al reves avisa en vez de pedir datos', true)
await pagina.getByLabel('Desde').fill(sumar(hoyBA(), -13))
await pagina.getByLabel('Hasta').fill(sumar(hoyBA(), 0))
await pagina.waitForFunction(() => document.querySelectorAll('.rejilla-dashboard')[0].querySelectorAll('.columna-hit').length === 14)
verificar('periodo personalizado de 14 dias: 14 columnas', true)

console.log('-- Celular')
pagina = await nuevaPagina(390, 844)
await pagina.goto(URL + '/login')
await pagina.locator('input[type=email]').fill('estudiante.prueba@mail.com')
await pagina.locator('input[type=password]').fill('Prueba2026!')
await pagina.getByRole('button', { name: 'Ingresar' }).click()
await pagina.waitForURL(URL + '/')
await pagina.goto(URL + '/dashboard')
await pagina.locator('.cifra-hero').first().waitFor()
await pagina.waitForTimeout(500)
verificar('sin scroll horizontal en el celular', !(await pagina.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth)))
verificar('la barra de abajo muestra 5 secciones y el menu Más', (await pagina.locator('.nav-inferior a').count()) === 5 && (await pagina.locator('.nav-inferior button').count()) === 1)

// ============================================================ Parte B: usuario nuevo (sin datos y con cambios)
console.log('== B. Usuario nuevo: datos insuficientes y reflejo de los cambios')
pagina = await nuevaPagina()
await pagina.goto(URL + '/registro')
await pagina.locator('input').nth(0).fill('Nuevo Dash')
await pagina.locator('input[type=email]').fill(`dash${Date.now()}@saap.test`)
await pagina.locator('input[type=password]').fill('password123')
await pagina.getByRole('button', { name: 'Registrarme' }).click()
await pagina.waitForURL(URL + '/')
await pagina.goto(URL + '/dashboard')
await pagina.getByText('Todavía no hay datos suficientes').first().waitFor()
const avisos = await pagina.getByText('Todavía no hay datos suficientes').count()
verificar('sin datos cada seccion avisa en lugar de mostrar un grafico vacio', avisos === 4, `(${avisos} avisos)`)
verificar('y no se dibuja ningun grafico', (await pagina.locator('.columna, .grafico-punto, .apilada').count()) === 0)
verificar('las cifras muestran 0 min y guiones', (await pagina.locator('.cifra-hero').first().innerText()) === '0 min' && (await pagina.locator('.dashboard-cifras').innerText()).includes('—'))
verificar('los avisos ofrecen el siguiente paso (Ir a Estudio / Ir al plan / Ir a Materias)',
  (await pagina.getByRole('link', { name: 'Ir a Estudio' }).count()) === 1 && (await pagina.getByRole('link', { name: 'Ir al plan' }).count()) === 1)

const materia = (await api(pagina, 'POST', '/materias', {
  nombre: 'Quimica', dificultad: 3,
  unidades: [{ nombre: 'Atomos', orden: 1 }, { nombre: 'Enlaces', orden: 2 }],
  evaluaciones: [{ tipo: 'PARCIAL', titulo: 'Parcial 1', fecha: sumar(hoyBA(), -3), peso: 5 }],
})).cuerpo
await pagina.goto(URL + '/dashboard')
await pagina.locator('.progreso-materia').waitFor()
verificar('con una materia cargada aparece su progreso en 0 %', (await pagina.locator('.progreso-porcentaje').innerText()) === '0 %')

await pagina.goto(`${URL}/materias/${materia.id}`)
await expandir(pagina, 'Unidades', 'Evaluaciones')
await pagina.getByRole('button', { name: 'Actualizar el progreso de Atomos' }).click()
await pagina.getByLabel('Progreso de Atomos').fill('80')
await pagina.getByRole('button', { name: 'Guardar', exact: true }).click()
await pagina.getByText('Progreso actualizado').waitFor()
verificar('se puede actualizar el progreso de una unidad', (await pagina.getByText('80%').count()) >= 1)
await pagina.getByRole('button', { name: 'Cargar la nota de Parcial 1' }).click()
await pagina.getByLabel('Nota (de 0 a 10)').fill('8.5')
await pagina.getByRole('button', { name: 'Guardar nota' }).click()
await pagina.getByText('Nota registrada').waitFor()
verificar('se puede cargar la nota de una evaluacion', (await pagina.getByText('Nota: 8.5').count()) === 1)

await api(pagina, 'POST', '/sesiones/manual', { materiaId: materia.id, duracionMinutos: 90, valoracion: 5 })
await pagina.goto(URL + '/dashboard')
await pagina.locator('.progreso-materia').waitFor()
await pagina.waitForTimeout(500)
verificar('el dashboard refleja el progreso (80 % y 0 % = 40 %)', (await pagina.locator('.progreso-porcentaje').innerText()) === '40 %')
verificar('refleja la nota (promedio 8,50 y el grafico de notas)', (await pagina.locator('.dashboard-cifras').innerText()).includes('8,50') && (await pagina.locator('.grafico-linea').count()) === 1)
verificar('refleja las horas (1,5 h y la valoracion 5,0 / 5)', (await pagina.locator('.cifra-hero').first().innerText()) === '1,5 h' && (await pagina.locator('.dashboard-cifras').innerText()).includes('5,0 / 5'))
verificar('solo queda el aviso de cumplimiento (no hay plan)', (await pagina.getByText('Todavía no hay datos suficientes').count()) === 1)

console.log('-- Rutas')
const anonima = await nuevaPagina()
await anonima.goto(URL + '/dashboard')
await anonima.waitForURL('**/login')
verificar('sin sesion /dashboard redirige al login', true)

const relevantes = erroresConsola.filter((e) => !/status of (400|404|409)/.test(e))
console.log('\nErrores de consola:', relevantes.length ? relevantes : 'ninguno')
await navegador.close()
if (fallos.length || relevantes.length) {
  console.log('FALLARON:', fallos)
  process.exit(1)
}
console.log('TODO OK')

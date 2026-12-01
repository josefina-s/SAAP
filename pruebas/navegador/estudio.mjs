import { chromium } from 'playwright'

const CARPETA = (process.env.CAPTURAS || 'capturas-tmp') + '/'
const URL = process.env.SAAP_URL || 'http://localhost:5173'
const fallos = []
const erroresConsola = []

function verificar(descripcion, condicion, detalle = '') {
  console.log(`  [${condicion ? 'OK  ' : 'FALLA'}] ${descripcion} ${detalle}`)
  if (!condicion) fallos.push(descripcion)
}

function fechaEn(dias) {
  const f = new Date()
  f.setDate(f.getDate() + dias)
  return `${f.getFullYear()}-${String(f.getMonth() + 1).padStart(2, '0')}-${String(f.getDate()).padStart(2, '0')}`
}

const navegador = await chromium.launch({ channel: 'chrome', headless: true })
const pagina = await (await navegador.newContext({ viewport: { width: 1280, height: 1000 } })).newPage()
pagina.on('console', (m) => {
  if (m.type() === 'error') erroresConsola.push(m.text())
})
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

const formInicio = () => pagina.locator('form').first()
const formManual = () => pagina.getByRole('dialog').locator('form')
// El select de materia dentro de un formulario (su label empieza con "Materia")
const selectMateria = (form) => form.locator('label', { hasText: /^Materia/ }).locator('select')

console.log('== Preparacion')
await pagina.goto(URL + '/registro')
await pagina.locator('input').nth(0).fill('Mora Prueba')
await pagina.locator('input[type=email]').fill(`mora${Date.now()}@saap.test`)
await pagina.locator('input[type=password]').fill('password123')
await pagina.getByRole('button', { name: /registr/i }).click()
await pagina.waitForURL(URL + '/')
await api('POST', '/materias', {
  nombre: 'Analisis Matematico', dificultad: 3,
  unidades: [{ nombre: 'Limites', orden: 1 }, { nombre: 'Derivadas', orden: 2 }],
  evaluaciones: [{ tipo: 'PARCIAL', titulo: 'Parcial', fecha: fechaEn(12), peso: 8 }],
})
await api('POST', '/materias', { nombre: 'Historia', dificultad: 2 })
for (let dia = 1; dia <= 5; dia++) await api('POST', '/disponibilidad', { diaSemana: dia, horaInicio: '18:00', horaFin: '21:00' })
await api('POST', '/planes/confirmar', { tipo: 'POR_EXAMEN' })

console.log('== CU-07: modo estudio con objetivo')
await pagina.getByRole('link', { name: 'Estudio', exact: true }).click()
await pagina.waitForURL('**/estudio')
await pagina.getByRole('heading', { name: 'Iniciar una sesión' }).waitFor()
verificar('sin sesion en curso se muestra el formulario de inicio', true)
await selectMateria(formInicio()).selectOption({ label: 'Analisis Matematico' })
await formInicio().getByLabel('Objetivo (opcional)').fill('Resolver los ejercicios de limites')
await pagina.getByRole('button', { name: 'Iniciar sesión' }).click()
await pagina.locator('.cronometro').waitFor()
verificar('se muestra el cronometro con la materia', /Analisis Matematico/.test(await pagina.locator('.cronometro').innerText()))
await pagina.waitForTimeout(3500)
const segundosAntes = await pagina.locator('.reloj').innerText()
verificar(`el cronometro avanza (${segundosAntes})`, segundosAntes !== '00:00' && segundosAntes !== '00:01')
await pagina.reload()
await pagina.locator('.cronometro').waitFor()
const tras = await pagina.locator('.reloj').innerText()
verificar(`al recargar la pagina el cronometro sigue en curso (${tras})`, tras >= segundosAntes)
await pagina.screenshot({ path: CARPETA + '6-cronometro.png', fullPage: true })
await pagina.getByRole('button', { name: 'Finalizar sesión' }).click()
await pagina.getByRole('heading', { name: 'Sesión finalizada' }).waitFor()
verificar('al finalizar se pide la valoracion', true)
await pagina.getByRole('radio', { name: '5 de 5' }).click()
await pagina.getByLabel(/Cumplí el objetivo/).check()
await pagina.screenshot({ path: CARPETA + '7-valoracion.png', fullPage: true })
await pagina.getByRole('button', { name: 'Guardar valoración' }).click()
await pagina.getByRole('heading', { name: 'Iniciar una sesión' }).waitFor()
const filas = pagina.locator('.historial-sesiones li')
verificar('la sesion aparece en el historial', (await filas.count()) === 1)
const fila = await filas.first().innerText()
verificar('con materia, modo Estudio, valoracion 5/5 y objetivo cumplido', /Analisis Matematico/.test(fila) && /Estudio/.test(fila) && /5/.test(fila) && (await filas.first().locator('svg[aria-label="Objetivo cumplido"]').count()) === 1)

console.log('== CU-07: pomodoro configurable (1 min de concentracion y 1 de descanso)')
await pagina.getByRole('radio', { name: /Pomodoro/ }).click()
await formInicio().getByLabel('Concentración (minutos)').fill('1')
await formInicio().getByLabel('Descanso (minutos)').fill('1')
await selectMateria(formInicio()).selectOption({ label: 'Historia' })
await pagina.getByRole('button', { name: 'Iniciar sesión' }).click()
await pagina.locator('.cronometro').waitFor()
verificar('empieza en fase de concentracion', /Concentración/.test(await pagina.locator('.cronometro').innerText()))
await pagina.waitForTimeout(63000)
const textoFase = await pagina.locator('.cronometro').innerText()
verificar('pasado el bloque de concentracion cambia a Descanso', /Descanso/.test(textoFase) && (await pagina.locator('.cronometro.descanso').count()) === 1)
await pagina.screenshot({ path: CARPETA + '8-pomodoro-descanso.png', fullPage: true })
await pagina.getByRole('button', { name: 'Interrumpir' }).click()
await pagina.getByRole('heading', { name: 'Sesión interrumpida' }).waitFor()
verificar('interrumpir registra el tiempo parcial (E1)', /1 min de estudio registrados/.test(await pagina.locator('form').first().innerText()) || /0 min|1 min/.test(await pagina.locator('form').first().innerText()))
verificar('sin actividad planificada no se ofrece replanificar', (await pagina.getByRole('button', { name: 'Replanificar mi plan' }).count()) === 0)
await pagina.getByRole('button', { name: 'Omitir' }).click()
await pagina.getByRole('heading', { name: 'Iniciar una sesión' }).waitFor()
verificar('omitir la valoracion deja la sesion sin valorar en el historial', /—/.test(await pagina.locator('.historial-sesiones li').first().innerText()))

console.log('== Registro manual (flujo alternativo A)')
await pagina.getByRole('button', { name: 'Registrar estudio externo' }).click()
await pagina.getByRole('dialog').waitFor()
await selectMateria(formManual()).selectOption({ label: 'Historia' })
await formManual().getByLabel('Duración (minutos)').fill('90')
await pagina.getByRole('radio', { name: '4 de 5' }).click()
await pagina.getByRole('button', { name: 'Registrar estudio', exact: true }).click()
await pagina.waitForFunction(() => document.querySelectorAll('.historial-sesiones li').length === 3)
verificar('el estudio manual aparece en el historial como Manual de 1 h 30 min', /Manual/.test(await pagina.locator('.historial-sesiones').innerText()) && /1 h 30 min/.test(await pagina.locator('.historial-sesiones').innerText()))
await pagina.getByRole('button', { name: 'Registrar estudio externo' }).click()
await pagina.getByRole('dialog').waitFor()
await selectMateria(formManual()).selectOption({ label: 'Historia' })
await formManual().getByLabel('Duración (minutos)').fill('30')
await formManual().getByLabel('Cuándo empezó (opcional)').fill(fechaEn(2) + 'T10:00')
await pagina.getByRole('button', { name: 'Registrar estudio', exact: true }).click()
await pagina.getByText('No se puede registrar estudio que termina en el futuro').waitFor()
verificar('estudio en el futuro se rechaza con el mensaje del backend', true)
await pagina.keyboard.press('Escape')

console.log('== Historial: filtro y total')
await pagina.getByLabel('Filtrar por materia').selectOption({ label: 'Historia' })
await pagina.waitForFunction(() => document.querySelectorAll('.historial-sesiones li').length === 2)
verificar('el filtro por materia muestra solo Historia', !/Analisis/.test(await pagina.locator('.historial-sesiones').innerText()))
verificar('muestra el total estudiado', /Total estudiado: 1 h 30 min/.test(await pagina.locator('main').innerText()) || /Total estudiado: 1 h 3\d min|Total estudiado: 1 h 31 min/.test(await pagina.locator('main').innerText()))
await pagina.screenshot({ path: CARPETA + '9-historial.png', fullPage: true })

console.log('== Desde el plan: estudiar una actividad y cumplirla')
await pagina.getByRole('link', { name: 'Plan', exact: true }).click()
await pagina.waitForURL('**/plan')
await pagina.getByRole('heading', { name: /Plan vigente/ }).waitFor()
await pagina.getByRole('button', { name: 'Estudiar' }).nth(1).click()
await pagina.waitForURL('**/estudio')
await pagina.getByRole('heading', { name: 'Iniciar una sesión' }).waitFor()
verificar('"Estudiar" lleva a Estudio con la actividad preseleccionada', (await pagina.getByLabel('Actividad planificada (opcional)').inputValue()) !== '')
await pagina.getByRole('button', { name: 'Iniciar sesión' }).click()
await pagina.locator('.cronometro').waitFor()
await pagina.getByRole('button', { name: 'Finalizar sesión' }).click()
await pagina.getByRole('heading', { name: 'Sesión finalizada' }).waitFor()
await pagina.getByRole('button', { name: 'Omitir' }).click()
await pagina.getByRole('link', { name: 'Plan', exact: true }).click()
await pagina.getByRole('heading', { name: /Plan vigente/ }).waitFor()
verificar('la actividad estudiada quedo CUMPLIDA en el calendario', (await pagina.locator('.calendario-plan li.cumplida').count()) === 1)

console.log('== Desde el plan: interrumpir dispara la replanificacion')
await pagina.getByRole('button', { name: 'Estudiar' }).first().click()
await pagina.waitForURL('**/estudio')
await pagina.getByRole('button', { name: 'Iniciar sesión' }).click()
await pagina.locator('.cronometro').waitFor()
await pagina.getByRole('button', { name: 'Interrumpir' }).click()
await pagina.getByRole('heading', { name: 'Sesión interrumpida' }).waitFor()
await pagina.getByRole('button', { name: 'Replanificar mi plan' }).waitFor()
verificar('al interrumpir una sesion del plan se ofrece replanificar', true)
await pagina.screenshot({ path: CARPETA + '10-interrumpida-plan.png', fullPage: true })
await pagina.getByRole('button', { name: 'Replanificar mi plan' }).click()
await pagina.waitForURL('**/plan')
await pagina.getByRole('heading', { name: 'Cambios propuestos' }).waitFor()
verificar('se muestra la propuesta de replanificacion', true)
await pagina.getByRole('button', { name: 'Confirmar cambios' }).click()
await pagina.getByText('Plan actualizado con los cambios').waitFor()
verificar('el desvio queda registrado (1 no cumplida) y la cumplida se mantiene', (await pagina.locator('.calendario-plan li.no-cumplida').count()) === 1 && (await pagina.locator('.calendario-plan li.cumplida').count()) === 1)

console.log('== Registro manual: actividad del plan (opcional)')
await pagina.getByRole('link', { name: 'Estudio', exact: true }).click()
await pagina.waitForURL('**/estudio')
await pagina.getByRole('heading', { name: 'Iniciar una sesión' }).waitFor()
const cumplidas = async () => (await api('GET', '/planes/activo')).cuerpo.actividades.filter((a) => a.estado === 'CUMPLIDA').length
const cumplidasAntes = await cumplidas()
await pagina.getByRole('button', { name: 'Registrar estudio externo' }).click()
await pagina.getByRole('dialog').waitFor()
verificar('el registro manual ofrece la actividad planificada como opcional',
  (await formManual().getByLabel('Actividad planificada (opcional)').count()) === 1
  && /Ninguna/.test(await formManual().getByLabel('Actividad planificada (opcional)').innerText()))
verificar('sin actividad se pide la materia', (await selectMateria(formManual()).count()) === 1)
await formManual().getByLabel('Actividad planificada (opcional)').selectOption({ index: 1 })
verificar('al elegir una actividad ya no se pide la materia', (await selectMateria(formManual()).count()) === 0)
await pagina.screenshot({ path: CARPETA + '11-manual-actividad.png', fullPage: true })
await formManual().getByLabel('Duración (minutos)').fill('45')
await pagina.getByRole('radio', { name: '4 de 5' }).click()
// Se espera la respuesta del servidor (y no el aviso en pantalla, que puede ser el de un registro anterior)
const [respuestaManual] = await Promise.all([
  pagina.waitForResponse((r) => r.url().includes('/sesiones/manual') && r.request().method() === 'POST'),
  pagina.getByRole('button', { name: 'Registrar estudio', exact: true }).click(),
])
verificar('el estudio con actividad se registra', respuestaManual.status() === 201, `(${respuestaManual.status()})`)
const cumplidasDespues = await cumplidas()
verificar('la actividad registrada queda cumplida en el plan', cumplidasDespues === cumplidasAntes + 1, `(antes ${cumplidasAntes}, despues ${cumplidasDespues})`)
await pagina.getByRole('button', { name: 'Registrar estudio externo' }).click()
await pagina.getByRole('dialog').waitFor()
await formManual().getByLabel('Actividad planificada (opcional)').selectOption({ label: 'Ninguna: elijo la materia' })
verificar('volver a «Ninguna» devuelve el campo Materia', (await selectMateria(formManual()).count()) === 1)
await pagina.keyboard.press('Escape')

const relevantes = erroresConsola.filter((e) => !/status of (400|404|409)/.test(e))
console.log('\nErrores de consola (sin los 400/404/409 esperados):', relevantes.length ? relevantes : 'ninguno')
await navegador.close()
if (fallos.length || relevantes.length) {
  console.log('FALLARON:', fallos)
  process.exit(1)
}
console.log('TODO OK')

import { chromium } from 'playwright'
import { generarPropuesta } from './asistente.mjs'

const CARPETA = 'C:/Users/Josefina/AppData/Local/Temp/claude/C--Users-Josefina-Desktop-SAAP-SAAP-repo/71135369-9e2a-49bb-b284-9dc3fcab9745/scratchpad/e2e/'
const URL = 'http://localhost:5173'
const fallos = []
const erroresConsola = []

function verificar(descripcion, condicion) {
  console.log(`  [${condicion ? 'OK  ' : 'FALLA'}] ${descripcion}`)
  if (!condicion) fallos.push(descripcion)
}

function fechaEn(dias) {
  const f = new Date()
  f.setDate(f.getDate() + dias)
  return `${f.getFullYear()}-${String(f.getMonth() + 1).padStart(2, '0')}-${String(f.getDate()).padStart(2, '0')}`
}

const navegador = await chromium.launch({ channel: 'chrome', headless: true })
const pagina = await (await navegador.newContext({ viewport: { width: 1280, height: 900 } })).newPage()
pagina.on('console', (m) => {
  if (m.type() === 'error') erroresConsola.push(m.text())
})
pagina.on('pageerror', (e) => erroresConsola.push('pageerror: ' + e.message))

// Llama a la API desde la pagina con el token de la sesion.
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

console.log('== Registro e ingreso')
await pagina.goto(URL + '/registro')
await pagina.locator('input').nth(0).fill('Lucia Prueba')
await pagina.locator('input[type=email]').fill(`lucia${Date.now()}@saap.test`)
await pagina.locator('input[type=password]').fill('password123')
await pagina.getByRole('button', { name: /registr/i }).click()
await pagina.waitForURL(URL + '/')
verificar('el registro lleva a /materias', true)

console.log('== Sin datos: generar plan pide completar (E2)')
await pagina.getByRole('link', { name: 'Plan', exact: true }).click()
await pagina.waitForURL('**/plan')
await pagina.getByRole('heading', { name: 'Armemos tu plan' }).waitFor()
verificar('sin plan activo se ofrece generar uno', true)
await generarPropuesta(pagina)
await pagina.getByText('No tenes materias en curso').waitFor()
verificar('muestra el error E2 con la indicacion de que cargar', true)
verificar('ofrece enlaces a Materias y Disponibilidad', (await pagina.getByRole('link', { name: 'Disponibilidad' }).count()) >= 1)

console.log('== Carga de datos de ejemplo (por API)')
await api('POST', '/materias', {
  nombre: 'Analisis Matematico', dificultad: 3,
  unidades: [{ nombre: 'Limites', orden: 1 }, { nombre: 'Derivadas', orden: 2 }, { nombre: 'Integrales', orden: 3 }],
  evaluaciones: [{ tipo: 'PARCIAL', titulo: 'Primer parcial', fecha: fechaEn(10), peso: 8 }],
})
await api('POST', '/materias', {
  nombre: 'Historia', dificultad: 2,
  unidades: [{ nombre: 'Siglo XIX', orden: 1 }, { nombre: 'Siglo XX', orden: 2 }],
  evaluaciones: [{ tipo: 'FINAL', titulo: 'Final', fecha: fechaEn(26), peso: 10 }],
})
for (let dia = 1; dia <= 5; dia++) {
  await api('POST', '/disponibilidad', { diaSemana: dia, horaInicio: '16:00', horaFin: '22:00' })
}

console.log('== CU-03: generar, revisar y confirmar')
await generarPropuesta(pagina)
await pagina.getByRole('heading', { name: /Vista previa del plan/ }).waitFor()
verificar('se muestra la propuesta con su calendario', (await pagina.locator('.calendario-plan li.actividad').count()) > 0)
verificar('sin sobrecarga no aparece el aviso', (await pagina.locator('.aviso-sobrecarga').count()) === 0)
verificar('el informe de viabilidad muestra una fila por materia, todas con estado «Alcanza»', (await pagina.locator('.tabla-informe tbody tr').count()) === 2 && (await pagina.locator('.tabla-informe tbody').innerText()).split('Alcanza').length === 3)
await pagina.screenshot({ path: CARPETA + '1-propuesta.png', fullPage: true })
await pagina.getByRole('button', { name: 'Confirmar plan' }).click()
await pagina.getByRole('heading', { name: /Plan vigente/ }).waitFor()
await pagina.getByText('Plan confirmado').waitFor()
verificar('el plan confirmado queda vigente', true)
const pendientesAntes = await pagina.locator('.calendario-plan li.pendiente').count()
verificar('hay sesiones pendientes en el calendario con boton "No la cumpli"', (await pagina.getByRole('button', { name: 'No la cumplí' }).count()) > 0)
await pagina.screenshot({ path: CARPETA + '2-plan-vigente.png', fullPage: true })

console.log('== Descartar una propuesta no cambia el plan')
await generarPropuesta(pagina)
await pagina.getByRole('heading', { name: /Vista previa del plan/ }).waitFor()
await pagina.getByRole('button', { name: 'Descartar propuesta' }).click()
await pagina.getByRole('heading', { name: /Plan vigente/ }).waitFor()
verificar('tras descartar sigue el plan vigente', true)

console.log('== CU-04: sesion no cumplida')
await pagina.getByRole('button', { name: 'No la cumplí' }).first().click()
await pagina.getByRole('heading', { name: 'Cambios propuestos' }).waitFor()
verificar('se muestra la comparacion plan anterior / nuevo', (await pagina.getByRole('heading', { name: /Se agregan/ }).count()) === 1 && (await pagina.getByRole('heading', { name: /Se quitan/ }).count()) === 1)
verificar('lo nuevo esta resaltado en el calendario', (await pagina.locator('.calendario-plan li.nueva').count()) >= 1)
await pagina.screenshot({ path: CARPETA + '3-replan-no-cumplida.png', fullPage: true })
await pagina.getByRole('button', { name: 'Confirmar cambios' }).click()
await pagina.getByText('Plan actualizado con los cambios').waitFor()
verificar('al confirmar se actualiza el plan vigente', true)
verificar('la sesion no cumplida queda registrada en el calendario', (await pagina.locator('.calendario-plan li.no-cumplida').count()) === 1)

console.log('== CU-04: rechazar mantiene el plan y el desvio')
await pagina.getByRole('button', { name: 'No la cumplí' }).first().click()
await pagina.getByRole('heading', { name: 'Cambios propuestos' }).waitFor()
await pagina.getByRole('button', { name: /Rechazar/ }).click()
await pagina.getByText('Se mantiene el plan anterior').waitFor()
await pagina.getByRole('heading', { name: /Plan vigente/ }).waitFor()
verificar('rechazar vuelve al plan y el desvio queda (2 no cumplidas)', (await pagina.locator('.calendario-plan li.no-cumplida').count()) === 2)

console.log('== CU-02 B + CU-04: excepcion de disponibilidad')
await pagina.getByRole('link', { name: 'Disponibilidad' }).first().click()
await pagina.waitForURL('**/disponibilidad')
await pagina.getByRole('tab', { name: /Excepciones/ }).click()
const formExcepcion = pagina.locator('form').first()
await formExcepcion.locator('input[type=date]').fill(fechaEn(1))
const horas = formExcepcion.locator('input[type=time]')
await horas.nth(0).fill('00:00')
await horas.nth(1).fill('23:59')
await formExcepcion.getByRole('button', { name: 'Agregar excepción' }).click()
await pagina.getByText('Tenés un plan de estudio activo y este cambio puede afectarlo').waitFor()
verificar('aparece el aviso para replanificar', true)
await pagina.getByRole('link', { name: 'Ir al plan para recalcularlo' }).click()
await pagina.waitForURL('**/plan')
await pagina.getByRole('button', { name: 'Recalcular plan' }).click()
await pagina.getByRole('heading', { name: 'Cambios propuestos' }).waitFor()
const textoCambios = await pagina.locator('.comparacion-planes').innerText()
verificar('la comparacion muestra cambios por el dia bloqueado', !/Se quitan \(0\)/.test(textoCambios) || !/Se agregan \(0\)/.test(textoCambios))
await pagina.screenshot({ path: CARPETA + '4-replan-excepcion.png', fullPage: true })
await pagina.getByRole('button', { name: 'Confirmar cambios' }).click()
await pagina.getByText('Plan actualizado con los cambios').waitFor()
verificar('el plan se actualiza tras la excepcion', true)

console.log('== E1: sobrecarga visible antes de confirmar')
await api('POST', '/materias', {
  nombre: 'Fisica', dificultad: 5,
  unidades: [{ nombre: 'U1', orden: 1 }, { nombre: 'U2', orden: 2 }, { nombre: 'U3', orden: 3 }],
  evaluaciones: [{ tipo: 'PARCIAL', titulo: 'Parcial urgente', fecha: fechaEn(3), peso: 10 }],
})
await pagina.reload()
await generarPropuesta(pagina)
await pagina.getByRole('heading', { name: /Vista previa del plan/ }).waitFor()
await pagina.locator('.aviso-sobrecarga').waitFor()
verificar('se avisa la sobrecarga con el faltante', /Parcial urgente: faltan/.test(await pagina.locator('.aviso-sobrecarga').innerText()))
await pagina.screenshot({ path: CARPETA + '5-sobrecarga.png', fullPage: true })

console.log('== Aislamiento: la ruta exige sesion')
await pagina.evaluate(() => localStorage.clear())
await pagina.goto(URL + '/plan')
await pagina.waitForURL((u) => !u.pathname.startsWith('/plan'))
verificar('sin sesion /plan redirige', true)

const relevantes = erroresConsola.filter((e) => !/status of (400|404|409)/.test(e))
console.log('\nErrores de consola (sin los 400/404 esperados):', relevantes.length ? relevantes : 'ninguno')
await navegador.close()
if (fallos.length || relevantes.length) {
  console.log('FALLARON:', fallos)
  process.exit(1)
}
console.log('TODO OK')

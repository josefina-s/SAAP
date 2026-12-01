// Pruebas del asistente del plan en alcance personalizado: elegir materias, temas y evaluación objetivo, el
// tipo de plan (uno solo para todo el plan), la vista previa, confirmarla y recalcularla.
import { chromium } from 'playwright'
import { generarPropuesta } from './asistente.mjs'

const URL = 'http://localhost:5173'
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

const sumar = (dias) => new Date(Date.now() - 3 * 3600 * 1000 + dias * 86400000).toISOString().slice(0, 10)

await p.goto(`${URL}/registro`)
await p.locator('input').nth(0).fill('Personalizado')
await p.locator('input[type=email]').fill(`personal${Date.now()}@saap.test`)
await p.locator('input[type=password]').fill('password123')
await p.getByRole('button', { name: /registr/i }).click()
await p.waitForURL(`${URL}/`)

const fisica = (await api('POST', '/materias', {
  nombre: 'Fisica', dificultad: 3,
  unidades: [{ nombre: 'Cinematica', orden: 1 }, { nombre: 'Dinamica', orden: 2 }, { nombre: 'Energia', orden: 3 }],
  evaluaciones: [{ tipo: 'PARCIAL', titulo: 'Parcial de Fisica', fecha: sumar(20), peso: 8 }, { tipo: 'FINAL', titulo: 'Final de Fisica', fecha: sumar(45), peso: 10 }],
})).cuerpo
await api('POST', '/materias', {
  nombre: 'Algebra', dificultad: 2,
  unidades: [{ nombre: 'Matrices', orden: 1 }, { nombre: 'Vectores', orden: 2 }],
  evaluaciones: [{ tipo: 'PARCIAL', titulo: 'Parcial de Algebra', fecha: sumar(18), peso: 8 }],
})
// Una materia sin ninguna evaluación próxima: se avisa pero se puede elegir
await api('POST', '/materias', { nombre: 'Historia', dificultad: 1, unidades: [], evaluaciones: [] })
for (let d = 1; d <= 7; d++) await api('POST', '/disponibilidad', { diaSemana: d, horaInicio: '15:00', horaFin: '21:00' })

const materia = (nombre) => p.locator('.materia-elegible').filter({ hasText: nombre })
const tarjeta = (texto) => p.locator('.opcion-tarjeta').filter({ hasText: texto })
const siguiente = () => p.getByRole('button', { name: 'Siguiente', exact: true })

console.log('== Paso 1 y 2: tipo y alcance')
await p.goto(`${URL}/plan`)
await p.getByRole('heading', { name: 'Armemos tu plan' }).waitFor()
verificar('el asistente empieza en el paso 1 con los dos tipos', (await p.locator('.pasos-plan li').count()) === 4 && (await p.locator('.opcion-tarjeta').count()) === 2)
await tarjeta('Por aprendizaje').click()
await siguiente().click()
verificar('el paso 2 ofrece automático y personalizado', (await p.locator('.opcion-tarjeta').count()) === 2 && (await p.locator('.selector-plan').count()) === 0)
await tarjeta('Personalizado').click()
await p.locator('.selector-plan').waitFor()
verificar('el alcance personalizado muestra la lista de las tres materias', (await p.locator('.materia-elegible').count()) === 3)
verificar('no hay un selector de tipo dentro de cada materia', (await p.locator('.materia-elegible .segmentado').count()) === 0)
verificar('sin elegir nada no se puede avanzar', await siguiente().isDisabled())
const historia = await materia('Historia').innerText()
verificar('la materia sin temas se avisa y no se puede elegir (ya no dice «se planifica entera»)', historia.includes('Sin temas cargados') && !historia.includes('planifica entera') && (await materia('Historia').getByRole('checkbox').count()) === 0)
verificar('en un plan por aprendizaje no se pide evaluación objetivo', (await materia('Fisica').locator('select').count()) === 0)

console.log('\n== Elegir materias y temas')
await materia('Fisica').getByRole('checkbox').first().click()
verificar('al elegir una materia aparecen sus temas, todos tildados', (await materia('Fisica').getByRole('checkbox').count()) === 4 && (await materia('Fisica').innerText()).includes('3 de 3 temas'))
await materia('Fisica').getByRole('checkbox', { name: /Energia/ }).click()
verificar('se puede destildar un tema', (await materia('Fisica').innerText()).includes('2 de 3 temas'))
await materia('Algebra').getByRole('checkbox').first().click()
verificar('el contador dice cuántas materias se eligieron', (await p.locator('.selector-plan-cabecera').innerText()).includes('2 materias elegidas'))
await materia('Algebra').getByRole('checkbox', { name: /Matrices/ }).click()
await materia('Algebra').getByRole('checkbox', { name: /Vectores/ }).click()
verificar('si se destildan todos los temas, la materia deja de estar elegida', (await materia('Algebra').locator('.materia-elegible-detalle').count()) === 0 && (await p.locator('.selector-plan-cabecera').innerText()).includes('1 materia elegida'))
await materia('Algebra').getByRole('checkbox').first().click()
await p.screenshot({ path: 'personalizado-seleccion.png', fullPage: true })

console.log('\n== Evaluación objetivo (plan por examen)')
await p.getByRole('button', { name: 'Atrás' }).click()
await tarjeta('Por examen').click()
await siguiente().click()
const desplegable = materia('Fisica').locator('select')
verificar('en un plan por examen cada materia elegida tiene su desplegable de evaluación', (await desplegable.count()) === 1 && (await materia('Algebra').locator('select').count()) === 1)
const opciones = await desplegable.locator('option').allInnerTexts()
verificar('la próxima evaluación viene preseleccionada y la otra se puede elegir', opciones.length === 2 && opciones[0].includes('Parcial de Fisica') && opciones[0].includes('la próxima'), opciones.join(' | '))
await desplegable.selectOption({ index: 1 })
await siguiente().click()

console.log('\n== Paso 3 y vista previa')
verificar('en el plan por examen no se pide fecha de fin', (await p.getByText('Terminar el').count()) === 0)
await p.getByLabel('Máximo de horas por día').fill('3')
await p.getByRole('button', { name: 'Ver vista previa' }).click()
await p.getByRole('heading', { name: 'Vista previa del plan (Por examen · Personalizado)' }).waitFor()
const detalle = await p.locator('.seleccion-plan').innerText()
verificar('la vista previa detalla qué materias y temas incluye', detalle.includes('Fisica') && detalle.includes('Cinematica, Dinamica') && !detalle.includes('Energia') && detalle.includes('Algebra') && detalle.includes('Matrices, Vectores'), detalle.replace(/\s+/g, ' '))
const filas = await p.locator('.tabla-informe tbody tr').allInnerTexts()
verificar('el informe de viabilidad tiene una fila por materia, la de Física para el Final', filas.length === 2 && filas.some((t) => t.includes('Fisica') && t.includes('Final de Fisica')), filas.join(' | ').replace(/\s+/g, ' '))
const actividades = await p.locator('.calendario-plan li.actividad').allInnerTexts()
verificar('el calendario tiene sesiones y ninguna es de Historia ni del tema que se quitó', actividades.length > 0 && !actividades.some((t) => t.includes('Historia') || t.includes('Energia')))
await p.locator('.actividad-porque').first().click()
verificar('al tocar «¿Por qué?» se ve el motivo de la actividad', (await p.locator('.actividad-motivo').first().innerText()).length > 5)
await p.screenshot({ path: 'personalizado-propuesta.png', fullPage: true })

console.log('\n== Cambiar parámetros, confirmar y ver el plan vigente')
await p.getByRole('button', { name: 'Cambiar parámetros' }).click()
verificar('volver al paso 3 conserva lo cargado', (await p.getByLabel('Máximo de horas por día').inputValue()) === '3')
await p.getByRole('button', { name: 'Ver vista previa' }).click()
await p.getByRole('button', { name: 'Confirmar plan' }).click()
await p.getByRole('heading', { name: 'Plan vigente (Por examen · Personalizado)' }).waitFor()
const activo = (await api('GET', '/planes/activo')).cuerpo
verificar('en el servidor el plan es PERSONALIZADO, por examen, con tope diario de 3 h', activo.alcance === 'PERSONALIZADO' && activo.tipo === 'POR_EXAMEN' && activo.seleccion.length === 2 && Number(activo.topeHorasDiarias) === 3)
verificar('las sesiones de Física se preparan para el Final (la evaluación elegida)', activo.actividades.filter((a) => a.materiaId === fisica.id).every((a) => a.evaluacionTitulo === 'Final de Fisica'))
verificar('todas las sesiones son de lo elegido', activo.actividades.every((a) => a.materiaId === fisica.id ? a.unidadId !== fisica.unidades[2].id : true) && !activo.actividades.some((a) => a.materiaNombre === 'Historia'))
await p.screenshot({ path: 'personalizado-vigente.png', fullPage: true })

console.log('\n== Recalcular conserva lo elegido')
await p.getByRole('button', { name: 'Recalcular plan' }).click()
await p.getByRole('heading', { name: 'Cambios propuestos' }).waitFor()
const nuevas = (await api('POST', '/planes/eventos', { tipo: 'CAMBIO_DISPONIBILIDAD' })).cuerpo
verificar('la replanificación mantiene el tipo, la evaluación y lo elegido', nuevas.tipo === 'POR_EXAMEN' && !nuevas.actividades.some((a) => a.materiaNombre === 'Historia' || a.unidadNombre === 'Energia') && nuevas.actividades.filter((a) => a.materiaId === fisica.id).every((a) => a.evaluacionTitulo === 'Final de Fisica'))
await p.getByRole('button', { name: 'Confirmar cambios' }).click()
await p.getByText('Plan actualizado con los cambios').waitFor()

console.log('\n== Plan por aprendizaje personalizado con período')
await p.reload()
await tarjeta('Por aprendizaje').click()
await siguiente().click()
await tarjeta('Personalizado').click()
await materia('Fisica').getByRole('checkbox').first().click()
await siguiente().click()
await p.getByLabel('Terminar el').fill(sumar(14))
await p.getByRole('button', { name: 'Ver vista previa' }).click()
await p.getByRole('heading', { name: 'Vista previa del plan (Por aprendizaje · Personalizado)' }).waitFor()
verificar('el plan por aprendizaje muestra las metas semanales', (await p.locator('.metas-semanales > li').count()) >= 2)
const repasos = await p.locator('.calendario-plan li.repaso').count()
const aprendizaje = (await api('POST', '/planes/generar', { tipo: 'APRENDIZAJE', alcance: 'PERSONALIZADO', fechaFin: sumar(14), materias: [{ materiaId: fisica.id, unidadIds: fisica.unidades.map((u) => u.id) }] })).cuerpo
verificar('por API: sesiones de estudio y repaso de Física, sin evaluación asociada, hasta la fecha pedida', aprendizaje.actividades.length > 0 && aprendizaje.actividades.some((a) => a.tipo === 'REPASO') && aprendizaje.actividades.every((a) => a.evaluacionId === null && a.fechaInicio.slice(0, 10) <= sumar(14)) && repasos >= 0)
const mal = await api('POST', '/planes/generar', { tipo: 'POR_EXAMEN', alcance: 'PERSONALIZADO', materias: [{ materiaId: fisica.id, unidadIds: [] }] })
verificar('el backend rechaza una materia sin temas elegidos', mal.estado === 400)
await p.getByRole('button', { name: 'Descartar propuesta' }).click()

console.log('\n== Un plan automático nuevo reemplaza al personalizado')
await tarjeta('Por examen').click()
await siguiente().click()
await siguiente().click()
await p.getByRole('button', { name: 'Ver vista previa' }).click()
await p.getByRole('heading', { name: 'Vista previa del plan (Por examen)' }).waitFor()
verificar('la propuesta automática no muestra detalle de selección', (await p.locator('.seleccion-plan').count()) === 0)
await p.getByRole('button', { name: 'Confirmar plan' }).click()
await p.getByRole('heading', { name: 'Plan vigente (Por examen)' }).waitFor()
const reemplazo = (await api('GET', '/planes/activo')).cuerpo
verificar('el plan automático incluye todas las materias con evaluación', reemplazo.alcance === 'AUTOMATICO' && reemplazo.tipo === 'POR_EXAMEN' && reemplazo.seleccion.length === 0 && new Set(reemplazo.actividades.map((a) => a.materiaNombre)).size === 2)

console.log('\n== Que todo entre en pantalla (también en celular)')
await tarjeta('Por examen').click()
await siguiente().click()
await tarjeta('Personalizado').click()
await p.locator('.selector-plan').waitFor()
await materia('Fisica').getByRole('checkbox').first().click()
for (const ancho of [1920, 1280, 900, 700, 400]) {
  await p.setViewportSize({ width: ancho, height: 900 })
  await p.waitForTimeout(150)
  const fuera = await p.evaluate(() => {
    const problemas = []
    const tarjeta = document.querySelector('.selector-plan').closest('.tarjeta').getBoundingClientRect()
    for (const el of document.querySelectorAll('.materia-elegible, .materia-elegible *')) {
      const r = el.getBoundingClientRect()
      if (r.width > 0 && (r.right > tarjeta.right + 0.5 || r.left < tarjeta.left - 0.5)) problemas.push(`${el.className || el.tagName} se sale ${Math.round(r.right - tarjeta.right)} px`)
    }
    return problemas.slice(0, 3)
  })
  verificar(`a ${ancho} px la lista de materias queda dentro de la tarjeta`, fuera.length === 0, fuera.join(' | '))
  verificar(`a ${ancho} px no hay scroll horizontal`, await p.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth))
}
await p.screenshot({ path: 'personalizado-celular.png', fullPage: true })

verificar('sin errores de consola', erroresConsola.length === 0, erroresConsola.join(' | '))
await navegador.close()
console.log(fallos.length ? `\nFALLARON: ${fallos.join('; ')}` : '\nTODO OK')
process.exit(fallos.length ? 1 : 0)

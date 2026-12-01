// Pruebas de la pantalla de la materia: cambiar la fecha de una evaluación y eliminarla.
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
await p.locator('input').nth(0).fill('Evaluaciones')
await p.locator('input[type=email]').fill(`evals${Date.now()}@saap.test`)
await p.locator('input[type=password]').fill('password123')
await p.getByRole('button', { name: /registr/i }).click()
await p.waitForURL(`${URL}/`)

const materia = (await api('POST', '/materias', {
  nombre: 'Fisica', dificultad: 3,
  unidades: [{ nombre: 'Cinematica', orden: 1 }, { nombre: 'Dinamica', orden: 2 }],
  evaluaciones: [
    { tipo: 'PARCIAL', titulo: 'Primer parcial', fecha: sumar(12), peso: 8 },
    { tipo: 'FINAL', titulo: 'Final', fecha: sumar(40), peso: 10 },
  ],
})).cuerpo
const parcial = materia.evaluaciones[0]
// El final ya tiene nota: sirve para probar el aviso de «tiene una nota cargada»
await api('PUT', `/materias/${materia.id}/evaluaciones/${materia.evaluaciones[1].id}/nota`, { nota: 8 })
for (let d = 1; d <= 7; d++) await api('POST', '/disponibilidad', { diaSemana: d, horaInicio: '18:00', horaFin: '21:00' })

const filas = () => p.locator('.lista-evaluaciones li')
const fechaEnServidor = async (titulo) => (await api('GET', `/materias/${materia.id}`)).cuerpo.evaluaciones.find((e) => e.titulo === titulo)?.fecha

console.log('== Unidades y evaluaciones arrancan plegadas')
await p.goto(`${URL}/materias/${materia.id}`)
await p.getByRole('button', { name: 'Expandir Evaluaciones' }).waitFor()
verificar('las evaluaciones y las unidades arrancan plegadas', (await p.locator('.lista-evaluaciones').count()) === 0 && (await p.getByRole('button', { name: 'Expandir Unidades' }).count()) === 1)
const resumen = await p.locator('.tarjeta', { hasText: 'Evaluaciones' }).first().innerText()
verificar('plegada, la tarjeta resume cuántas hay y cuál es la próxima', /2 evaluaciones · próxima: Primer parcial/.test(resumen), resumen.replace(/\n/g, ' | '))
await p.getByRole('button', { name: 'Expandir Evaluaciones' }).click()
verificar('expandir muestra la lista', (await filas().count()) === 2)
verificar('el botón pasa a «Contraer» y avisa que está expandido', (await p.getByRole('button', { name: 'Contraer Evaluaciones' }).getAttribute('aria-expanded')) === 'true')
await p.getByRole('button', { name: 'Contraer Evaluaciones' }).click()
verificar('contraer oculta la lista otra vez', (await p.locator('.lista-evaluaciones').count()) === 0)

console.log('\n== Agregar una evaluación nueva')
await p.getByRole('button', { name: 'Agregar evaluación' }).click()
const nueva = p.getByRole('dialog')
verificar('el botón Agregar no deja agregar sin título ni fecha', await nueva.getByRole('button', { name: 'Agregar evaluación' }).isDisabled())
await nueva.locator('select').selectOption('TP')
await nueva.getByPlaceholder('Por ejemplo: Segundo parcial').fill('  TP de laboratorio ')
await nueva.locator('input[type=date]').fill(sumar(25))
await nueva.locator('input[type=number]').fill('6')
await nueva.getByRole('button', { name: 'Agregar evaluación' }).click()
await p.getByText('Evaluación agregada').first().waitFor()
await p.waitForFunction(() => document.querySelectorAll('.lista-evaluaciones li').length === 3)
verificar('al agregarla, la lista se expande y la muestra', (await filas().allInnerTexts()).some((t) => t.includes('TP de laboratorio') && t.includes('TP')))
const guardada = (await api('GET', `/materias/${materia.id}`)).cuerpo.evaluaciones.find((e) => e.titulo === 'TP de laboratorio')
verificar('se guardó en el servidor con tipo, fecha y peso, sin nota', guardada && guardada.tipo === 'TP' && guardada.fecha === sumar(25) && guardada.peso === 6 && guardada.nota == null, JSON.stringify(guardada))
// se borra para dejar las pruebas siguientes como estaban
await api('DELETE', `/materias/${materia.id}/evaluaciones/${guardada.id}`)

console.log('== Cambiar la fecha de una evaluación (sin plan activo)')
await p.goto(`${URL}/materias/${materia.id}`)
await expandir(p, 'Evaluaciones')
await p.locator('.lista-evaluaciones li').first().waitFor()
verificar('cada evaluación tiene botones para la nota, la fecha y eliminar', (await filas().first().getByRole('button').count()) === 3)
await p.getByRole('button', { name: 'Cambiar la fecha de Primer parcial' }).click()
const dialogo = p.getByRole('dialog')
await dialogo.getByText('Nueva fecha').waitFor()
verificar('el diálogo arranca con la fecha actual y no permite guardar sin cambios', (await dialogo.locator('input[type=date]').inputValue()) === sumar(12) && (await dialogo.getByRole('button', { name: 'Guardar fecha' }).isDisabled()))
await dialogo.locator('input[type=date]').fill(sumar(20))
await dialogo.getByRole('button', { name: 'Guardar fecha' }).click()
await p.getByText('Fecha actualizada').first().waitFor()
verificar('la fecha se guarda en el servidor (solo la de esa evaluación)', (await fechaEnServidor('Primer parcial')) === sumar(20) && (await fechaEnServidor('Final')) === sumar(40))
verificar('sin plan activo no se ofrece recalcular', (await p.getByRole('button', { name: 'Recalcular plan' }).count()) === 0)

console.log('\n== Con un plan activo, el aviso ofrece recalcular')
await api('POST', '/planes/confirmar', { tipo: 'POR_EXAMEN' })
await p.reload()
await expandir(p, 'Evaluaciones')
await p.locator('.lista-evaluaciones li').first().waitFor()
await p.getByRole('button', { name: 'Cambiar la fecha de Primer parcial' }).click()
await p.getByRole('dialog').locator('input[type=date]').fill(sumar(6))
await p.getByRole('dialog').getByRole('button', { name: 'Guardar fecha' }).click()
await p.getByRole('button', { name: 'Recalcular plan' }).waitFor()
verificar('el aviso trae el botón Recalcular plan', true)
await p.screenshot({ path: 'evaluaciones-aviso-plan.png' })
await p.getByRole('button', { name: 'Recalcular plan' }).click()
await p.waitForURL(/\/plan/)
await p.getByRole('heading', { name: 'Cambios propuestos' }).waitFor()
verificar('el botón lleva al Plan con la replanificación calculada', true)

console.log('\n== Eliminar una evaluación')
await p.goto(`${URL}/materias/${materia.id}`)
await expandir(p, 'Evaluaciones')
await p.locator('.lista-evaluaciones li').first().waitFor()
await p.getByRole('button', { name: 'Eliminar Final' }).click()
await p.getByRole('dialog').getByText('Tiene una nota cargada').waitFor()
verificar('si tiene nota, el aviso lo dice', (await p.getByRole('dialog').innerText()).includes('(8)'))
await p.getByRole('dialog').getByRole('button', { name: 'Cancelar' }).click()
verificar('cancelar no borra nada', (await filas().count()) === 2)
await p.getByRole('button', { name: 'Eliminar Primer parcial' }).click()
await p.getByRole('dialog').getByText('¿Eliminar esta evaluación?').waitFor()
verificar('sin nota no aparece el aviso de la nota, pero sí el de las sesiones del plan', (await p.getByText('Tiene una nota cargada').count()) === 0 && (await p.getByRole('dialog').innerText()).includes('sesiones pendientes del plan'))
await p.screenshot({ path: 'evaluaciones-eliminar.png' })
await p.getByRole('dialog').getByRole('button', { name: 'Eliminar evaluación' }).click()
await p.getByText('Evaluación eliminada').first().waitFor()
await p.waitForFunction(() => document.querySelectorAll('.lista-evaluaciones li').length === 1)
verificar('queda solo el Final', (await filas().first().innerText()).includes('Final'))
verificar('se eliminó en el servidor y quedó la otra', (await api('GET', `/materias/${materia.id}`)).cuerpo.evaluaciones.map((e) => e.titulo).join() === 'Final')
const plan = (await api('GET', '/planes/activo')).cuerpo
verificar('el plan ya no tiene sesiones pendientes para el parcial eliminado', !plan.actividades.some((a) => a.evaluacionId === parcial.id))

console.log('\n== Que los botones entren en la tarjeta (también en pantallas angostas)')
await api('POST', `/materias/${materia.id}/unidades`, { nombre: 'x' }) // (no cambia las evaluaciones; solo fuerza una recarga más abajo)
for (const ancho of [1920, 1280, 1100, 900, 700, 400]) {
  await p.setViewportSize({ width: ancho, height: 900 })
  await p.goto(`${URL}/materias/${materia.id}`)
  await expandir(p, 'Evaluaciones')
  await p.locator('.lista-evaluaciones li').first().waitFor()
  const fuera = await p.evaluate(() => {
    const problemas = []
    const tarjeta = document.querySelector('.lista-evaluaciones').closest('.tarjeta').getBoundingClientRect()
    for (const el of document.querySelectorAll('.lista-evaluaciones li, .lista-evaluaciones button')) {
      const r = el.getBoundingClientRect()
      if (r.right > tarjeta.right + 0.5 || r.left < tarjeta.left - 0.5) problemas.push(`${el.tagName} se sale ${Math.round(r.right - tarjeta.right)} px`)
    }
    return problemas
  })
  verificar(`a ${ancho} px la fila y sus botones quedan dentro de la tarjeta`, fuera.length === 0, fuera.join(' | '))
  verificar(`a ${ancho} px no hay scroll horizontal`, await p.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth))
}

verificar('sin errores de consola', erroresConsola.length === 0, erroresConsola.join(' | '))
await navegador.close()
console.log(fallos.length ? `\nFALLARON: ${fallos.join('; ')}` : '\nTODO OK')
process.exit(fallos.length ? 1 : 0)

// Pruebas de la pantalla de la materia: agregar unidades y eliminarlas (con el aviso del material asociado).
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

// Sube un enlace como material de una unidad (no hace falta un archivo para probar el aviso).
async function subirEnlace(materiaId, unidadId, titulo) {
  return p.evaluate(async ({ materiaId, unidadId, titulo }) => {
    const f = new FormData()
    f.append('materiaId', materiaId)
    f.append('unidadId', unidadId)
    f.append('tipo', 'ENLACE')
    f.append('titulo', titulo)
    f.append('url', 'https://es.wikipedia.org/wiki/Limite')
    const r = await fetch('/api/materiales', { method: 'POST', headers: { Authorization: 'Bearer ' + localStorage.getItem('saap_token') }, body: f })
    return r.status
  }, { materiaId, unidadId, titulo })
}

const unidadesEnPantalla = async () => (await p.locator('.tarjeta', { hasText: 'Unidades' }).first().locator('li').allInnerTexts()).map((t) => t.split('\n')[0])

await p.goto(`${URL}/registro`)
await p.locator('input').nth(0).fill('Unidades')
await p.locator('input[type=email]').fill(`unidades${Date.now()}@saap.test`)
await p.locator('input[type=password]').fill('password123')
await p.getByRole('button', { name: /registr/i }).click()
await p.waitForURL(`${URL}/`)
const materia = (await api('POST', '/materias', { nombre: 'Fisica', dificultad: 3, unidades: [{ nombre: 'Cinematica', orden: 1 }, { nombre: 'Dinamica', orden: 2 }], evaluaciones: [] })).cuerpo
await subirEnlace(materia.id, materia.unidades[0].id, 'Apunte de cinematica')

console.log('== Agregar una unidad')
await p.goto(`${URL}/materias/${materia.id}`)
await expandir(p, 'Unidades')
await p.getByRole('heading', { name: 'Unidades' }).waitFor()
await p.getByRole('button', { name: 'Agregar unidad' }).click()
verificar('el botón Agregar con el nombre vacío está deshabilitado', await p.getByRole('button', { name: 'Agregar', exact: true }).isDisabled())
await p.getByPlaceholder('Por ejemplo: Termodinámica').fill('Energía')
await p.getByRole('button', { name: 'Agregar', exact: true }).click()
await p.getByText('Unidad agregada').waitFor()
await p.getByText('3. Energía').waitFor()
verificar('la unidad nueva aparece al final, con su número', (await unidadesEnPantalla()).includes('3. Energía'), JSON.stringify(await unidadesEnPantalla()))
verificar('el formulario se cierra y vuelve el botón Agregar unidad', await p.getByRole('button', { name: 'Agregar unidad' }).isVisible())

console.log('\n== Eliminar una unidad con material asociado')
await p.getByRole('button', { name: 'Actualizar el progreso de Cinematica' }).click()
verificar('al editar aparece el botón Eliminar unidad', await p.getByRole('button', { name: 'Eliminar unidad' }).isVisible())
await p.getByRole('button', { name: 'Eliminar unidad' }).click()
await p.getByRole('dialog').getByText('La unidad tiene material asociado').waitFor()
const aviso = await p.getByRole('dialog').innerText()
verificar('el aviso dice que se elimina la unidad y su material (1 material)', aviso.includes('Se va a eliminar la unidad y su material asociado') && aviso.includes('1 material'))
verificar('el aviso menciona las sesiones del plan', aviso.includes('sesiones pendientes del plan'))
verificar('el botón confirma las dos cosas', await p.getByRole('button', { name: 'Eliminar unidad y material' }).isVisible())
await p.screenshot({ path: 'unidades-aviso.png' })
await p.getByRole('dialog').getByRole('button', { name: 'Cancelar' }).click()
verificar('cancelar no borra nada', (await unidadesEnPantalla()).length === 3 && (await api('GET', `/materiales?materiaId=${materia.id}`)).cuerpo.length === 1)

await p.getByRole('button', { name: 'Eliminar unidad' }).click()
await p.getByRole('button', { name: 'Eliminar unidad y material' }).click()
await p.getByText('Unidad eliminada').waitFor()
await p.getByText('1. Dinamica').waitFor()
verificar('las unidades que quedan se renumeran (1. Dinamica, 2. Energía)', JSON.stringify(await unidadesEnPantalla()) === JSON.stringify(['1. Dinamica', '2. Energía']), JSON.stringify(await unidadesEnPantalla()))
await p.getByText('Todavía no cargaste material').waitFor()
verificar('el material de la unidad ya no aparece en la lista', true)
verificar('el material se borró en el servidor', (await api('GET', `/materiales?materiaId=${materia.id}`)).cuerpo.length === 0)

console.log('\n== Eliminar una unidad sin material')
await p.getByRole('button', { name: 'Actualizar el progreso de Energía' }).click()
await p.getByRole('button', { name: 'Eliminar unidad' }).click()
await p.getByRole('dialog').getByText('Se va a eliminar la unidad «Energía».').waitFor()
verificar('sin material no se muestra el aviso del material', (await p.getByText('La unidad tiene material asociado').count()) === 0)
await p.getByRole('dialog').getByRole('button', { name: 'Eliminar unidad' }).click()
await p.waitForFunction(() => document.querySelectorAll('.tarjeta li').length === 1 || !document.body.innerText.includes('2. Energía'))
verificar('queda solo Dinamica', JSON.stringify(await unidadesEnPantalla()) === JSON.stringify(['1. Dinamica']), JSON.stringify(await unidadesEnPantalla()))

console.log('\n== Celular')
await p.setViewportSize({ width: 400, height: 800 })
await p.reload()
await expandir(p, 'Unidades')
await p.getByRole('heading', { name: 'Unidades' }).waitFor()
verificar('sin scroll horizontal en el celular', await p.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth))

verificar('sin errores de consola', erroresConsola.length === 0, erroresConsola.join(' | '))
await navegador.close()
console.log(fallos.length ? `\nFALLARON: ${fallos.join('; ')}` : '\nTODO OK')
process.exit(fallos.length ? 1 : 0)

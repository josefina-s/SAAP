import { chromium } from 'playwright'

const URL = process.env.SAAP_URL || 'http://localhost:5173'
const fallos = []
const erroresConsola = []

function verificar(descripcion, condicion, detalle = '') {
  console.log(`  [${condicion ? 'OK  ' : 'FALLA'}] ${descripcion} ${detalle}`)
  if (!condicion) fallos.push(descripcion)
}

const navegador = await chromium.launch({ channel: 'chrome', headless: true })

async function nuevaPagina(ancho = 1280, alto = 900) {
  const contexto = await navegador.newContext({ viewport: { width: ancho, height: alto }, colorScheme: 'light' })
  const pagina = await contexto.newPage()
  pagina.on('console', (m) => { if (m.type() === 'error' && !m.text().includes('404')) erroresConsola.push(m.text()) })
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

// Usuario nuevo con una materia, disponibilidad todos los dias y un parcial en 3 semanas.
async function usuarioConDatos(pagina, nombre) {
  const email = `${nombre}${Date.now()}@saap.test`
  await pagina.goto(`${URL}/registro`)
  await pagina.locator('input').nth(0).fill(nombre)
  await pagina.locator('input[type=email]').fill(email)
  await pagina.locator('input[type=password]').fill('password123')
  await pagina.getByRole('button', { name: /registr/i }).click()
  await pagina.waitForURL(`${URL}/`)
  const fecha = new Date(Date.now() + 21 * 86400000).toISOString().slice(0, 10)
  await api(pagina, 'POST', '/materias', {
    nombre: 'Analisis', dificultad: 3,
    unidades: [{ nombre: 'Limites', orden: 1 }, { nombre: 'Derivadas', orden: 2 }],
    evaluaciones: [{ tipo: 'PARCIAL', titulo: 'Primer parcial', fecha, peso: 8 }],
  })
  for (let d = 1; d <= 7; d++) {
    await api(pagina, 'POST', '/disponibilidad', { diaSemana: d, horaInicio: '09:00', horaFin: '21:00' })
  }
}

async function decir(pagina, texto) {
  const antes = await pagina.locator('.chat-agente').count()
  await pagina.getByLabel('Mensaje para el asistente').fill(texto)
  await pagina.getByLabel('Enviar').click()
  await pagina.locator('.chat-agente').nth(antes).waitFor()
  await pagina.locator('.chat-escribiendo').waitFor({ state: 'detached' })
  return pagina.locator('.chat-agente').last()
}

console.log('== Chat con el asistente simulado (escritorio)')
const p = await nuevaPagina()
await usuarioConDatos(p, 'Chat')
await p.getByRole('link', { name: 'Asistente' }).first().click()
await p.waitForURL(/\/agente/)
await p.getByText('Hola, soy el asistente de SAAP').waitFor()
verificar('aparece el aviso de modo simulado', await p.getByText('Modo simulado').isVisible())
verificar('hay un saludo del asistente', await p.getByText('Hola, soy el asistente de SAAP').isVisible())
verificar('hay sugerencias para empezar', (await p.locator('.chip').count()) === 3)
await p.screenshot({ path: '20-agente-inicio.png' })

// 1) armar el plan conversando (la sugerencia se envia sola)
await p.locator('.chip', { hasText: 'Armame un plan' }).click()
await p.locator('.chat-agente').nth(0).waitFor()
await p.locator('.chat-escribiendo').waitFor({ state: 'detached' })
let ultimo = p.locator('.chat-agente').last()
verificar('el plan se propone con el detalle del motor', (await ultimo.innerText()).includes('sesiones'), '')
verificar('muestra Confirmar plan y Ver en el calendario', (await ultimo.getByRole('button', { name: 'Confirmar plan' }).count()) === 1 && (await ultimo.getByRole('button', { name: 'Ver en el calendario' }).count()) === 1)
verificar('todavia no hay plan guardado (hay que confirmar)', (await api(p, 'GET', '/planes/activo')).estado === 404)
await p.screenshot({ path: '21-agente-propuesta.png' })

// ver la propuesta en el calendario y volver
await ultimo.getByRole('button', { name: 'Ver en el calendario' }).click()
await p.waitForURL(/\/plan/)
await p.getByRole('heading', { name: /Vista previa del plan/ }).waitFor()
verificar('la propuesta llega a la pantalla del plan', true)
await p.goBack()
await p.waitForURL(/\/agente/)

// 2) confirmar desde el chat (el historial se recarga, asi que se vuelve a pedir)
await p.locator('.chip, textarea').first().waitFor()
ultimo = await decir(p, 'armame un plan por aprendizaje')
await ultimo.getByRole('button', { name: 'Confirmar plan' }).click()
await p.getByRole('button', { name: 'Plan confirmado ✓' }).waitFor()
verificar('Confirmar plan crea el plan vigente', (await api(p, 'GET', '/planes/activo')).estado === 200)

// 3) ajustar el plan con una excepcion de disponibilidad
const antes = (await api(p, 'GET', '/planes/activo')).cuerpo.actividades.length
// El plan no tiene sesiones todos los días: se bloquea un día que sí tenga una, así hay cambios para confirmar
// (con «mañana» el resultado dependía de la fecha en que se corría la prueba).
const diaConSesion = (await api(p, 'GET', '/planes/activo')).cuerpo.actividades.find((a) => a.estado === 'PENDIENTE').fechaInicio.slice(0, 10)
const [, mes, dia] = diaConSesion.split('-')
ultimo = await decir(p, `el ${dia}/${mes} no puedo estudiar`)
verificar('informa que bloqueo ese dia', (await ultimo.innerText()).includes('Bloqueé'), (await ultimo.innerText()).slice(0, 80))
verificar('ofrece confirmar cambios y deshacer', (await ultimo.getByRole('button', { name: 'Confirmar cambios' }).count()) === 1 && (await ultimo.getByRole('button', { name: 'Deshacer' }).count()) === 1)
verificar('el plan todavia no cambio', (await api(p, 'GET', '/planes/activo')).cuerpo.actividades.length === antes)
const excepciones = (await api(p, 'GET', '/disponibilidad')).cuerpo.filter((b) => !b.recurrente)
verificar('la excepcion quedo guardada', excepciones.length === 1)
await p.screenshot({ path: '22-agente-ajuste.png' })
await ultimo.getByRole('button', { name: 'Deshacer' }).click()
await p.getByRole('button', { name: 'Deshecho ✓' }).waitFor()
verificar('Deshacer elimina la excepcion', (await api(p, 'GET', '/disponibilidad')).cuerpo.filter((b) => !b.recurrente).length === 0)
verificar('y los cambios propuestos ya no se pueden aplicar', await p.getByRole('button', { name: 'Ya no aplica' }).isDisabled())

// 4) volver a bloquear y aplicar los cambios
ultimo = await decir(p, `el ${dia}/${mes} no puedo estudiar`)
await ultimo.getByRole('button', { name: 'Confirmar cambios' }).click()
await p.getByRole('button', { name: 'Cambios aplicados ✓' }).waitFor()
verificar('Confirmar cambios actualiza el plan', true)

// 5) consulta, resumen y fuera de alcance
ultimo = await decir(p, 'cuando es mi proximo parcial?')
verificar('responde la consulta con los datos', (await ultimo.innerText()).includes('Primer parcial'), (await ultimo.innerText()).slice(0, 80))
ultimo = await decir(p, 'resolveme este ejercicio de fisica')
verificar('rechaza amablemente una pregunta de contenido', (await ultimo.innerText()).includes('no actúo como tutor'))
await p.screenshot({ path: '23-agente-alcance.png' })

// 6) el historial persiste y se puede empezar de nuevo
await p.reload()
await p.locator('.chat-mensaje').first().waitFor()
verificar('al recargar queda el historial', (await p.locator('.chat-mensaje').count()) > 8)
await p.getByRole('button', { name: 'Nueva conversación' }).click()
await p.getByText('Hola, soy el asistente de SAAP').waitFor()
verificar('Nueva conversación borra el historial', (await api(p, 'GET', '/agente/historial')).cuerpo.length === 0)

console.log('\n== Dashboard: resumen del asistente')
const d = await nuevaPagina()
await usuarioConDatos(d, 'Vacio')
await d.goto(`${URL}/dashboard`)
await d.getByRole('heading', { name: 'Resumen del asistente' }).waitFor()
await d.getByRole('button', { name: 'Generar resumen' }).click()
await d.getByText('actividad suficiente').waitFor()
verificar('sin datos, avisa que falta actividad', true)

console.log('\n== Alertas y campana')
const q = await nuevaPagina()
await usuarioConDatos(q, 'Alertas')
await api(q, 'POST', '/planes/confirmar', { tipo: 'POR_EXAMEN' })
await q.goto(`${URL}/alertas`)
await q.getByText('No tenés alertas').waitFor()
verificar('sin desvios no hay alertas ni numero en la campana', (await q.locator('.campana-numero').count()) === 0)
await q.getByRole('button', { name: 'Revisar ahora' }).click()
await q.getByText('no hay desvíos nuevos').waitFor()
verificar('Revisar ahora sin desvios lo informa', true)

console.log('\n== Corpus de conocimiento (RAG): vacío, agregar, fuentes en el chat, quitar y estado')
const r = await nuevaPagina()
await usuarioConDatos(r, 'Rag')
const materiaId = (await api(r, 'GET', '/materias')).cuerpo[0].id
// Sube un apunte de texto con un FormData, como lo hace el formulario de Material.
const subida = await r.evaluate(async (materiaId) => {
  const f = new FormData()
  f.append('materiaId', materiaId)
  f.append('tipo', 'ARCHIVO')
  f.append('titulo', 'Apunte de derivadas')
  f.append('archivo', new Blob(['La derivada de una función mide la tasa de cambio instantánea de esa función en un punto.'], { type: 'text/plain' }), 'derivadas.txt')
  const res = await fetch('/api/materiales', { method: 'POST', headers: { Authorization: 'Bearer ' + localStorage.getItem('saap_token') }, body: f })
  return { estado: res.status, cuerpo: await res.json() }
}, materiaId)
verificar('el apunte se sube sin indexarse solo', subida.estado === 201 && subida.cuerpo.indexado === 'SIN_INDEXAR', JSON.stringify(subida.cuerpo).slice(0, 120))

// Con el corpus vacío el asistente explica cómo agregar material y ofrece ir a Material.
await r.goto(`${URL}/agente`)
ultimo = await decir(r, 'explicame que es la derivada de una funcion')
verificar('con el corpus vacío explica cómo agregar material', (await ultimo.innerText()).includes('Todavía no agregaste material a tu biblioteca'), (await ultimo.innerText()).slice(0, 80))
await r.screenshot({ path: '29-agente-corpus-vacio.png' })
await r.getByRole('button', { name: 'Ir a Material' }).click()
await r.waitForURL(/\/material/)
verificar('el botón Ir a Material lleva a Material', true)

await r.getByText('Apunte de derivadas').waitFor()
verificar('Material muestra que el apunte no está en el corpus', await r.getByText('No está en la biblioteca', { exact: true }).isVisible())
verificar('y el resumen del corpus está vacío', await r.getByText('Tu biblioteca del asistente: 0 materiales').isVisible())
await r.getByRole('button', { name: 'Agregar a la biblioteca' }).click()
await r.getByText('En la biblioteca del asistente', { exact: true }).waitFor()
verificar('Material muestra que el apunte quedó en el corpus', await r.getByText('Tu biblioteca del asistente: 1 material').isVisible())
await r.screenshot({ path: '25-material-indexado.png' })

await r.goto(`${URL}/agente`)
ultimo = await decir(r, 'explicame que es la derivada de una funcion')
verificar('explica con el material', (await ultimo.innerText()).includes('Según tu material'), (await ultimo.innerText()).slice(0, 80))
verificar('muestra la fuente en el chat', (await ultimo.locator('.etiqueta-info', { hasText: 'Apunte de derivadas' }).count()) === 1)
await r.screenshot({ path: '26-agente-fuentes.png' })
ultimo = await decir(r, 'explicame que es la fotosintesis')
verificar('si no esta en el material lo dice y no cita fuentes', (await ultimo.innerText()).includes('No encuentro eso en tu material') && (await ultimo.locator('.etiqueta-info').count()) === 0)
await r.screenshot({ path: '27-agente-sin-material.png' })

// Quitar del corpus pide confirmación; después el asistente deja de usar el apunte.
await r.goto(`${URL}/material`)
await r.getByRole('button', { name: 'Quitar de la biblioteca' }).click()
await r.getByText('¿Quitar este material de la biblioteca?').waitFor()
await r.getByRole('button', { name: 'Cancelar' }).click()
verificar('cancelar la confirmación lo deja en el corpus', await r.getByText('En la biblioteca del asistente', { exact: true }).isVisible())
await r.getByRole('button', { name: 'Quitar de la biblioteca' }).click()
await r.getByRole('dialog').getByRole('button', { name: 'Quitar de la biblioteca' }).click()
await r.getByText('No está en la biblioteca', { exact: true }).waitFor()
verificar('quitar lo saca del corpus', await r.getByText('Tu biblioteca del asistente: 0 materiales').isVisible())
await r.getByRole('button', { name: 'Agregar a la biblioteca' }).click()
await r.getByText('En la biblioteca del asistente', { exact: true }).waitFor()

// Un PDF necesita a Kimi para extraer el texto: sin API key queda con error, y se puede reintentar.
await r.evaluate(async (materiaId) => {
  const f = new FormData()
  f.append('materiaId', materiaId)
  f.append('tipo', 'ARCHIVO')
  f.append('titulo', 'Guia en PDF')
  f.append('archivo', new Blob(['%PDF-1.4 prueba'], { type: 'application/pdf' }), 'guia.pdf')
  await fetch('/api/materiales', { method: 'POST', headers: { Authorization: 'Bearer ' + localStorage.getItem('saap_token') }, body: f })
}, materiaId)
await r.goto(`${URL}/material`)
await r.getByText('Guia en PDF').waitFor()
await r.getByRole('button', { name: 'Agregar a la biblioteca' }).first().click()
await r.getByText('Error al indexar').waitFor()
verificar('un archivo que no se pudo agregar lo informa', await r.getByText('Error al indexar').isVisible())
verificar('y ofrece Reintentar', await r.getByRole('button', { name: 'Reintentar' }).isVisible())
await r.screenshot({ path: '28-material-error-indexado.png' })

console.log('\n== Navegacion en el celular')
const m = await nuevaPagina(400, 800)
await usuarioConDatos(m, 'Celular')
const items = await m.locator('.nav-inferior .nav-enlace').allInnerTexts()
verificar('la barra de abajo tiene 5 secciones y Mas', items.length === 6 && items.includes('Asistente') && items.includes('Más'), JSON.stringify(items))
await m.getByRole('button', { name: 'Más secciones' }).click()
verificar('el menu Mas ofrece Materias, Material y Disponibilidad', (await m.getByRole('menuitem').allInnerTexts()).join('|') === 'Materias|Material|Disponibilidad')
await m.getByRole('menuitem', { name: 'Materias' }).click()
await m.waitForURL(/\/materias/)
await m.goto(`${URL}/agente`)
await m.getByLabel('Mensaje para el asistente').waitFor()
verificar('sin scroll horizontal en el chat del celular', await m.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth))
await m.screenshot({ path: '24-agente-celular.png' })

verificar('sin errores en la consola', erroresConsola.length === 0, erroresConsola.join(' | '))
await navegador.close()
console.log(fallos.length ? `\nFALLARON: ${fallos.join('; ')}` : '\nTODO OK')
process.exit(fallos.length ? 1 : 0)

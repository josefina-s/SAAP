import { chromium } from 'playwright'

// Pantalla "Progreso del plan" (Fase C): estados vacíos, contenido con datos, marca "Nueva" en el
// calendario del Plan, tema oscuro y celular (sin scroll horizontal). Usa usuarios temporales @saap.test.
// SAAP_URL permite apuntar a otro frontend (por defecto, el de desarrollo en el puerto 5173).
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

async function nuevaPagina(ancho = 1280, alto = 900) {
  const contexto = await navegador.newContext({ viewport: { width: ancho, height: alto }, colorScheme: 'light' })
  const pagina = await contexto.newPage()
  pagina.on('console', (m) => { if (m.type() === 'error') erroresConsola.push(m.text()) })
  pagina.on('pageerror', (e) => erroresConsola.push('pageerror: ' + e.message))
  return pagina
}

// Llama a la API desde la página con el token de la sesión.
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

async function registrar(pagina, nombre) {
  await pagina.goto(URL + '/registro')
  await pagina.locator('input').nth(0).fill(nombre)
  await pagina.locator('input[type=email]').fill(`${nombre.toLowerCase().replace(/\s/g, '')}${Date.now()}@saap.test`)
  await pagina.locator('input[type=password]').fill('password123')
  await pagina.getByRole('button', { name: /registr/i }).click()
  await pagina.waitForURL(URL + '/')
}

async function cargarDatosYPlan(pagina) {
  await api(pagina, 'POST', '/materias', {
    nombre: 'Analisis Matematico', dificultad: 3,
    unidades: [{ nombre: 'Limites', orden: 1 }, { nombre: 'Derivadas', orden: 2 }, { nombre: 'Integrales', orden: 3 }],
    evaluaciones: [{ tipo: 'PARCIAL', titulo: 'Primer parcial', fecha: fechaEn(14), peso: 8 }],
  })
  for (let dia = 1; dia <= 7; dia++) {
    await api(pagina, 'POST', '/disponibilidad', { diaSemana: dia, horaInicio: '17:00', horaFin: '22:00' })
  }
  return (await api(pagina, 'POST', '/planes/confirmar', { tipo: 'POR_EXAMEN' })).cuerpo
}

const sinScrollHorizontal = (pagina) => pagina.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)

// ============================================================ A. Sin plan activo
console.log('== A. Sin plan activo: estado vacío, sin errores')
let pagina = await nuevaPagina()
await registrar(pagina, 'Sin Plan')
await pagina.goto(URL + '/plan/progreso')
await pagina.getByRole('heading', { name: 'No tenés un plan activo' }).waitFor()
verificar('sin plan la pantalla ofrece generar uno', await pagina.getByRole('link', { name: 'Generar plan nuevo' }).isVisible())
verificar('no se muestra ningún mensaje de error', (await pagina.locator('[role=alert]').count()) === 0)
await pagina.getByRole('link', { name: 'Generar plan nuevo' }).click()
await pagina.waitForURL('**/plan')
verificar('el botón lleva a Plan', true)
verificar('en Plan sin plan no aparece «Ver progreso»', (await pagina.getByRole('link', { name: 'Ver progreso' }).count()) === 0)

// ============================================================ B. Plan sin actividades vencidas
console.log('== B. Plan recién armado: sin vencidas ni replanificaciones')
const plan = await cargarDatosYPlan(pagina)
await pagina.goto(URL + '/plan')
await pagina.getByRole('link', { name: 'Ver progreso' }).click()
await pagina.waitForURL('**/plan/progreso')
await pagina.getByRole('heading', { name: 'Estado general' }).waitFor()
verificar('sin actividades vencidas dice que todavía no hay', await pagina.getByText('Todavía no hay actividades vencidas.').isVisible())
verificar('no muestra un porcentaje en el estado general', (await pagina.locator('.progreso-estado').count()) === 0)
const contadores = await pagina.getByLabel('Actividades por estado').innerText()
verificar('los contadores muestran las pendientes con estudio y repaso', /Pendientes/.test(contadores) && /Estudio \d+ · Repaso \d+/.test(contadores))
verificar('sin replanificaciones lo dice', await pagina.getByText(/Todavía no hubo replanificaciones/).isVisible())
verificar('hay una tarjeta por la materia con su próxima evaluación', (await pagina.locator('.progreso-materia').count()) === 1 && /Próxima evaluación/.test(await pagina.locator('.progreso-materia').innerText()))
verificar('muestra el informe de viabilidad del plan vigente', await pagina.getByRole('heading', { name: '¿Llegás a todo?' }).isVisible())
verificar('sin actividad reciente lo dice', await pagina.getByText(/Todavía no hay actividades cumplidas/).isVisible())

// ============================================================ C. Con avance, estudio fuera del plan y replanificación
console.log('== C. Con una sesión cumplida, estudio extra y una replanificación')
const primera = plan.actividades[0]
const sesion = (await api(pagina, 'POST', '/sesiones/iniciar', { modo: 'ESTUDIO', actividadId: primera.id })).cuerpo
await api(pagina, 'PUT', `/sesiones/${sesion.id}/finalizar`, { interrumpida: false })
const manual = await api(pagina, 'POST', '/sesiones/manual', { materiaId: primera.materiaId, duracionMinutos: 45, valoracion: 4 })
verificar('se pudo cargar una sesión manual de 45 min', manual.estado === 201 || manual.estado === 200, `(estado ${manual.estado})`)
await api(pagina, 'POST', '/planes/eventos', { tipo: 'SESION_NO_CUMPLIDA', actividadId: plan.actividades[1].id })
await api(pagina, 'POST', '/disponibilidad/excepciones', { fecha: fechaEn(3), horaInicio: '00:00', horaFin: '23:59', esDisponible: false })
const aplicado = await api(pagina, 'PUT', `/planes/${plan.id}/actualizar?motivo=CAMBIO_DISPONIBILIDAD`)
verificar('la replanificación se aplicó', aplicado.estado === 200)

await pagina.goto(URL + '/plan/progreso')
await pagina.getByRole('heading', { name: 'Estado general' }).waitFor()
const estado = await pagina.locator('.progreso-estado-tarjeta').innerText()
verificar('el estado general ya muestra un porcentaje y una etiqueta', /\d+ %/.test(estado) && /(Al día|Algo atrasado|Atrasado)/.test(estado), `(${estado.replace(/\n/g, ' | ')})`)
verificar('muestra «Además estudiaste 45 min fuera de lo planificado» aparte', /Además estudiaste 45 min fuera de lo planificado/.test(estado))
const apiProgreso = (await api(pagina, 'GET', `/planes/${plan.id}/progreso`)).cuerpo
// La explicación del estado: el motivo y el consejo, en palabras simples, debajo de la etiqueta.
verificar('debajo de la etiqueta explica el motivo del estado', /Hasta hoy el plan pedía|Cumpliste el \d+ %|Todavía no venció/.test(estado))
verificar('da un consejo en «Qué podés hacer»', /Qué podés hacer/.test(estado))
verificar('el porcentaje de la pantalla coincide con el backend', apiProgreso.progreso.general.porcentaje !== null && estado.includes(`${apiProgreso.progreso.general.porcentaje} %`))
const recientes = await pagina.getByLabel('Actividad reciente').innerText()
// Una replanificación deja varias REPROGRAMADA con la misma hora de cambio, y las últimas 10 son las que se ven.
verificar('la actividad reciente muestra estados y la fecha del cambio', /(Cumplida|No cumplida)/.test(recientes) && !/Reprogramada/.test(recientes) && /\d{1,2} \w{3}, \d{2}:\d{2}/.test(recientes))
verificar('la actividad reciente se limita a 10', (await pagina.locator('.progreso-reciente').count()) <= 10)
const historial = pagina.getByLabel('Historial de replanificaciones').locator('li.progreso-replan')
verificar('el historial tiene una replanificación', (await historial.count()) === 1)
const textoHistorial = await historial.first().innerText()
verificar('el historial dice origen Manual, el motivo en lenguaje claro y las cantidades', /Manual/.test(textoHistorial) && /Cambió tu disponibilidad/.test(textoHistorial) && /\+\d+ agregadas · −\d+ quitadas · =\d+ sin cambios/.test(textoHistorial), `(${textoHistorial.replace(/\n/g, ' | ')})`)
verificar('el gráfico semanal se dibuja', (await pagina.locator('.grafico .columna-hit').count()) >= 1)
await pagina.screenshot({ path: 'progreso-claro.png', fullPage: true })

console.log('-- Marca «Nueva» en el calendario del Plan')
await pagina.goto(URL + '/plan')
await pagina.locator('.calendario-plan').waitFor()
if ((await pagina.locator('.marca-nueva').count()) === 0) {
  await pagina.getByRole('button', { name: 'Semana siguiente' }).click()
}
verificar('el calendario marca como «Nueva» lo de la última replanificación', (await pagina.locator('.marca-nueva').count()) >= 1)
verificar('la leyenda explica la marca', /Nueva \(última replanificación\)/.test(await pagina.getByLabel('Leyenda de colores').innerText()))
await pagina.locator('.marca-nueva').first().click()
verificar('al tocar «Nueva» dice de qué replanificación nació', /replanificación del \d{2}\/\d{2}, manual/.test(await pagina.locator('.marca-nueva-detalle').first().innerText()))
verificar('la leyenda también explica Cumplida y No cumplida', /Cumplida/.test(await pagina.getByLabel('Leyenda de colores').innerText()) || /No cumplida/.test(await pagina.getByLabel('Leyenda de colores').innerText()))

console.log('-- Las reprogramadas arrancan ocultas')
await pagina.goto(URL + '/plan')
await pagina.locator('.calendario-plan').waitFor()
const botonReprogramadas = pagina.getByRole('button', { name: 'Ver las reprogramadas' })
verificar('el calendario avisa cuántas reprogramadas hay y ofrece verlas', (await botonReprogramadas.count()) === 1 && /actividades? reprogramadas?/.test(await pagina.locator('.calendario-reprogramadas').innerText()))
// Se recorren las semanas buscando una con reprogramadas (la replanificación las deja en lo que venía)
let semanaConReprogramadas = false
for (let i = 0; i < 8 && !semanaConReprogramadas; i++) {
  semanaConReprogramadas = (await pagina.locator('.reprogramadas-resumen').count()) > 0
  if (!semanaConReprogramadas) {
    const siguiente = pagina.getByRole('button', { name: 'Semana siguiente' })
    if (await siguiente.isDisabled()) break
    await siguiente.click()
  }
}
verificar('algún día trae su botón «Ver N reprogramadas»', semanaConReprogramadas)
verificar('sin expandir, no se dibuja ninguna actividad reprogramada', (await pagina.locator('.actividad.reprogramada').count()) === 0)
await pagina.locator('.reprogramadas-resumen button').first().click()
verificar('expandir un día muestra sus reprogramadas y el botón pasa a «Ocultar»', (await pagina.locator('.actividad.reprogramada').count()) >= 1 && /Ocultar/.test(await pagina.locator('.reprogramadas-resumen button').first().innerText()))
await pagina.locator('.reprogramadas-resumen button').first().click()
verificar('contraer lo vuelve a ocultar', (await pagina.locator('.actividad.reprogramada').count()) === 0)
await botonReprogramadas.click()
verificar('«Ver las reprogramadas» las expande todas', (await pagina.locator('.actividad.reprogramada').count()) >= 1 && (await pagina.getByRole('button', { name: 'Ocultar las reprogramadas' }).count()) === 1)
await pagina.getByRole('button', { name: 'Ocultar las reprogramadas' }).click()
verificar('«Ocultar las reprogramadas» las vuelve a ocultar', (await pagina.locator('.actividad.reprogramada').count()) === 0)

// ============================================================ D. Tema oscuro y celular
console.log('== D. Tema oscuro y celular')
await pagina.goto(URL + '/plan/progreso')
await pagina.getByRole('heading', { name: 'Estado general' }).waitFor()
const fondoClaro = await pagina.evaluate(() => getComputedStyle(document.body).backgroundColor)
await pagina.evaluate(() => document.documentElement.setAttribute('data-theme', 'dark'))
const fondoOscuro = await pagina.evaluate(() => getComputedStyle(document.body).backgroundColor)
verificar('el tema oscuro cambia los colores de la pantalla', fondoClaro !== fondoOscuro, `(${fondoClaro} → ${fondoOscuro})`)
await pagina.screenshot({ path: 'progreso-oscuro.png', fullPage: true })
verificar('en escritorio no hay scroll horizontal', await sinScrollHorizontal(pagina))

const sesionGuardada = await pagina.evaluate(() => JSON.stringify(localStorage))
const celular = await nuevaPagina(375, 812)
await celular.goto(URL + '/login')
await celular.evaluate((guardada) => {
  for (const [clave, valor] of Object.entries(JSON.parse(guardada))) localStorage.setItem(clave, valor)
}, sesionGuardada)
await celular.goto(URL + '/plan/progreso')
await celular.getByRole('heading', { name: 'Estado general' }).waitFor()
verificar('en el celular (375 px) no hay scroll horizontal', await sinScrollHorizontal(celular))
await celular.evaluate(() => document.documentElement.setAttribute('data-theme', 'dark'))
verificar('en el celular con tema oscuro tampoco', await sinScrollHorizontal(celular))
await celular.screenshot({ path: 'progreso-celular.png', fullPage: true })
await celular.goto(URL + '/plan')
await celular.locator('.calendario-plan').waitFor()
verificar('el calendario del Plan en el celular sin scroll horizontal', await sinScrollHorizontal(celular))

console.log('== Aislamiento: otro usuario no ve este plan')
const otra = await nuevaPagina()
await registrar(otra, 'Otra Persona')
const ajeno = await api(otra, 'GET', `/planes/${plan.id}/progreso`)
verificar('el progreso de un plan ajeno responde 404', ajeno.estado === 404 && /No se encontró ese plan/.test(ajeno.cuerpo?.mensaje ?? ''))

const relevantes = erroresConsola.filter((e) => !/status of (400|404|409)/.test(e))
console.log('\nErrores de consola (sin los 400/404/409 esperados):', relevantes.length ? relevantes : 'ninguno')
await navegador.close()
if (fallos.length || relevantes.length) {
  console.log('FALLARON:', fallos)
  process.exit(1)
}
console.log('TODO OK')

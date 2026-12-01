// Ensayo completo de la demo (ver docs/09-guion-de-la-demo.md).
//
// Recorre, con un Chrome real y el usuario de demostración, los mismos pasos que el guion, verifica cada
// uno y saca capturas en docs/demo/capturas/ (el plan B si la demo en vivo falla).
//
// Uso (con Docker, el backend y el frontend levantados, y los datos de demo recién cargados):
//     python scripts/datos_de_prueba.py
//     cd pruebas/navegador && node ensayo_demo.mjs [--ver]     (--ver muestra el navegador)
//
// Cambia los datos del usuario de demo (confirma planes, registra sesiones...): al terminar hay que volver a
// correr python scripts/datos_de_prueba.py para dejarlo como al principio.
//
// RAG (el asistente explica con el material): los datos de demo tienen que haberse cargado con el backend en el
// MISMO modo de embeddings con el que se ensaya (real con OpenAI, o simulado): los vectores de un modelo no se
// comparan con los de otro. Con el asistente real (Kimi) cada respuesta tarda unos segundos: el ensayo espera hasta 90 s.
import { chromium } from 'playwright'
import { generarPropuesta } from './asistente.mjs'
import { mkdirSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const URL = process.env.SAAP_URL || 'http://localhost:5173'
const aqui = dirname(fileURLToPath(import.meta.url))
// (CAPTURAS=otra/carpeta cambia dónde se guardan, por ejemplo para no pisar las de la documentación)
const carpeta = process.env.CAPTURAS || join(aqui, '..', '..', 'docs', 'demo', 'capturas')
mkdirSync(carpeta, { recursive: true })

const fallos = []
const erroresConsola = []
const tiempos = []
let numeroCaptura = 0

function verificar(descripcion, condicion, detalle = '') {
  console.log(`    [${condicion ? 'OK  ' : 'FALLA'}] ${descripcion} ${detalle}`)
  if (!condicion) fallos.push(descripcion)
}

const navegador = await chromium.launch({ channel: 'chrome', headless: !process.argv.includes('--ver') })
const contexto = await navegador.newContext({ viewport: { width: 1366, height: 768 }, colorScheme: 'light' })
const p = await contexto.newPage()
p.setDefaultTimeout(90000) // con Kimi real una respuesta del chat puede tardar de 10 a 30 s
p.on('console', (m) => { if (m.type() === 'error' && !/40\d/.test(m.text())) erroresConsola.push(m.text()) })
p.on('pageerror', (e) => erroresConsola.push('pageerror: ' + e.message))

async function captura(nombre) {
  numeroCaptura += 1
  // los avisos emergentes (toasts) se ocultan solo durante la captura, para que quede limpia
  const estilo = await p.addStyleTag({ content: '[data-sonner-toaster] { display: none !important; }' })
  await p.waitForTimeout(400) // que terminen las animaciones
  await p.screenshot({ path: join(carpeta, `${String(numeroCaptura).padStart(2, '0')}-${nombre}.png`) })
  await estilo.evaluate((nodo) => nodo.remove())
}

async function seccion(titulo, pasos) {
  console.log(`\n== ${titulo}`)
  const inicio = Date.now()
  await pasos()
  tiempos.push([titulo, ((Date.now() - inicio) / 1000).toFixed(1)])
}

const api = (metodo, ruta) => p.evaluate(async ({ metodo, ruta }) => {
  const r = await fetch('/api' + ruta, { method: metodo, headers: { Authorization: 'Bearer ' + localStorage.getItem('saap_token') } })
  return { estado: r.status, cuerpo: await r.json().catch(() => null) }
}, { metodo, ruta })

const irA = (nombre) => p.getByRole('link', { name: nombre, exact: true }).first().click()

// ---------------------------------------------------------------------------------------------
await seccion('0. CU-01 Registro e inicio de sesión', async () => {
  await p.goto(`${URL}/registro`)
  await p.locator('input').nth(0).fill('Ana Demo')
  await p.locator('input[type=email]').fill(`casosensayo${Date.now()}@saap.test`)
  await p.locator('input[type=password]').fill('clave1234')
  await captura('registro')
  await p.getByRole('button', { name: /registr/i }).click()
  await p.waitForURL(`${URL}/`)
  await p.locator('main').getByText(/Hola/).first().waitFor()
  verificar('registrarse crea la cuenta y entra a la pantalla principal', (await p.locator('main').innerText()).includes('Ana'))
  await p.getByRole('button', { name: 'Menú de la cuenta' }).click()
  await p.getByRole('menuitem', { name: 'Cerrar sesión' }).click()
  await p.waitForURL(`${URL}/login`)
  await p.locator('input[type=email]').fill('estudiante.prueba@mail.com')
  await p.locator('input[type=password]').fill('contraseña-equivocada')
  await p.getByRole('button', { name: /iniciar|ingresar|entrar/i }).last().click()
  await p.getByText('El correo o la contraseña son incorrectos').waitFor()
  verificar('una contraseña incorrecta muestra un mensaje genérico', true)
  await captura('login-error')
  await p.locator('input[type=password]').fill('Prueba2026!')
  await p.getByRole('button', { name: /iniciar|ingresar|entrar/i }).last().click()
  await p.waitForURL(`${URL}/`)
  await p.locator('main').getByText(/Hola/).first().waitFor()
  verificar('el inicio saluda a la persona de la demo', (await p.locator('main').innerText()).includes('Estudiante'))
  await captura('inicio')
})

// La replanificación automática de la demo se dispara al entrar a Inicio (una sola vez por día).
await seccion('0b. CU-04 Replanificación automática y progreso del plan', async () => {
  await p.getByText(/Tu plan se replanificó automáticamente/).first().waitFor()
  verificar('el inicio avisa que el plan se replanificó automáticamente', true)
  await captura('inicio-aviso-replanificacion')
  await irA('Plan')
  await p.getByRole('heading', { name: /Plan vigente/ }).waitFor()
  // Según la hora, lo nuevo puede empezar en la semana siguiente: se avanza hasta encontrar la marca
  for (let i = 0; i < 3 && (await p.getByText('Nueva', { exact: true }).count()) === 0; i++) {
    await p.getByRole('button', { name: 'Semana siguiente' }).click()
  }
  verificar('el calendario marca como «Nueva» lo que agregó la replanificación', (await p.getByText('Nueva', { exact: true }).count()) > 0)
  await p.getByRole('link', { name: /Ver progreso/ }).click()
  await p.getByRole('heading', { name: /Progreso del plan/ }).waitFor()
  const historial = p.getByLabel('Historial de replanificaciones')
  await historial.waitFor()
  const textoHistorial = await historial.innerText()
  verificar('el historial muestra la replanificación automática por desvío y la manual anterior', /Automática/.test(textoHistorial) && /Manual/.test(textoHistorial), '')
  verificar('el estado general muestra lo planificado frente a lo realizado', /Atrasado|Algo atrasado|Al día/.test(await p.locator('main').innerText()))
  await captura('progreso-plan')
})

await seccion('1. CU-02 Materias y disponibilidad', async () => {
  await irA('Materias')
  await p.locator('.tarjeta-materia').first().waitFor()
  verificar('hay 5 materias en curso y 5 del cuatrimestre anterior ya aprobadas', (await p.locator('.tarjeta-materia').count()) === 10 && (await p.locator('.tarjeta-materia', { hasText: 'Cursando' }).count()) === 5 && (await p.locator('.tarjeta-materia', { hasText: 'Aprobada' }).count()) === 5)
  await captura('materias')
  await p.locator('.tarjeta-materia', { hasText: 'Física I' }).click()
  await p.getByRole('heading', { name: 'Física I' }).waitFor()
  await p.locator('.material-fila').first().waitFor()
  verificar('el detalle muestra unidades, evaluaciones y el material de la materia', (await p.locator('.material-fila').count()) === 3)
  await captura('materia-detalle')
  await irA('Disponibilidad')
  await p.getByRole('heading', { name: 'Disponibilidad horaria' }).waitFor()
  await captura('disponibilidad')
})

await seccion('2. CU-03 Plan de estudio', async () => {
  await irA('Plan')
  await p.getByRole('heading', { name: /Plan vigente/ }).waitFor()
  await captura('plan-vigente')
  await generarPropuesta(p, { tipo: 'Por aprendizaje' })
  await p.getByRole('heading', { name: /Vista previa del plan/ }).waitFor()
  verificar('se genera una propuesta que todavía no es el plan vigente', await p.getByRole('button', { name: 'Confirmar plan' }).isVisible())
  await captura('plan-propuesta')
  await p.getByRole('button', { name: 'Descartar propuesta' }).click()
  await p.getByRole('heading', { name: /Plan vigente/ }).waitFor()
  verificar('descartar la propuesta deja el plan vigente', true)
})

await seccion('3. CU-06 Alertas y CU-04 Replanificación', async () => {
  const campana = p.getByRole('link', { name: /Alertas/ })
  // La replanificación automática dejó leído el aviso de sesiones vencidas: quedan sin leer la de la replanificación y la del parcial
  verificar('la campana avisa de 2 alertas sin leer', /2 sin leer/.test(await campana.getAttribute('aria-label')), await campana.getAttribute('aria-label'))
  await campana.click()
  await p.getByRole('heading', { name: 'Alertas' }).waitFor()
  await p.locator('.alerta').first().waitFor()
  verificar('hay 3 alertas con su explicación y una acción sugerida (la de sesiones vencidas ya figura leída)', (await p.locator('.alerta').count()) === 3)
  await captura('alertas')
  // «Marcar todas como leídas»: las 2 sin leer pasan a leídas, el botón desaparece y la campana se queda sin número
  await p.getByRole('button', { name: 'Marcar todas como leídas' }).click()
  await p.getByText('Marqué 2 alertas como leídas.').waitFor()
  verificar('Marcar todas como leídas deja 0 alertas nuevas y quita el botón',
    (await p.locator('.alerta .etiqueta', { hasText: 'Nueva' }).count()) === 0 && (await p.getByRole('button', { name: 'Marcar todas como leídas' }).count()) === 0)
  verificar('la campana ya no muestra alertas sin leer', (await p.locator('.campana-numero').count()) === 0)
  const alerta = p.locator('.alerta', { hasText: 'ya pasaron sin marcarse' })
  await alerta.getByRole('button', { name: 'Replanificar' }).click()
  await p.getByRole('heading', { name: 'Cambios propuestos' }).waitFor()
  // el sistema ya replanificó solo: la propuesta manual no encuentra nada para cambiar
  verificar('replanificar desde la alerta muestra la comparación con el plan anterior', await p.getByText('Se quitan').isVisible() || await p.getByText('Se agregan').isVisible() || await p.getByText('no necesita cambios').isVisible())
  await captura('replanificacion')
  const confirmar = p.getByRole('button', { name: 'Confirmar cambios' })
  if (await confirmar.count()) {
    await confirmar.click()
    await p.getByText('Plan actualizado con los cambios.').waitFor()
  } else {
    await irA('Plan')
    await p.getByRole('heading', { name: /Plan vigente/ }).waitFor()
  }
  const plan = (await api('GET', '/planes/activo')).cuerpo
  const ahora = new Date(Date.now() - 3 * 3600 * 1000).toISOString().slice(0, 19)
  const vencidasPendientes = plan.actividades.filter((a) => a.estado === 'PENDIENTE' && a.fechaFin < ahora)
  verificar('tras confirmar no queda ninguna sesión vencida pendiente', vencidasPendientes.length === 0, `(${vencidasPendientes.length})`)
  // flujo alternativo: una sesión no cumplida y rechazar los cambios
  await p.getByRole('button', { name: 'No la cumplí' }).first().click()
  await p.getByRole('heading', { name: 'Cambios propuestos' }).waitFor()
  await p.getByRole('button', { name: /Rechazar/ }).click()
  await p.getByRole('heading', { name: /Plan vigente/ }).waitFor()
  verificar('rechazar mantiene el plan y deja registrada la sesión no cumplida', true)
})

await seccion('4. CU-07 Estudio y concentración', async () => {
  await irA('Estudio')
  await p.getByRole('heading', { name: 'Iniciar una sesión' }).waitFor()
  const form = p.locator('form').first()
  await p.getByRole('radio', { name: /Pomodoro/ }).click()
  await form.locator('label', { hasText: /^Materia/ }).locator('select').selectOption({ label: 'Física I' })
  await p.getByRole('button', { name: 'Iniciar sesión' }).click()
  await p.locator('.cronometro').waitFor()
  verificar('el pomodoro muestra 4 tomates y el bloque 1 de 4', (await p.locator('.tomate').count()) === 4 && /Bloque 1 de 4/.test(await p.locator('.cronometro').innerText()))
  await captura('estudio-pomodoro')
  await p.getByRole('button', { name: 'Interrumpir' }).click()
  await p.getByRole('heading', { name: 'Sesión interrumpida' }).waitFor()
  await p.getByRole('button', { name: 'Omitir' }).click()
  await p.getByRole('heading', { name: 'Iniciar una sesión' }).waitFor()
  await p.getByRole('radio', { name: /Estudio/ }).first().click()
  await form.locator('label', { hasText: /^Materia/ }).locator('select').selectOption({ label: 'Programación II' })
  await form.getByLabel('Objetivo (opcional)').fill('Repasar patrones de diseño')
  await p.getByRole('button', { name: 'Iniciar sesión' }).click()
  await p.locator('.cronometro').waitFor()
  await p.waitForTimeout(2500)
  await captura('estudio-cronometro')
  await p.getByRole('button', { name: 'Finalizar sesión' }).click()
  await p.getByRole('heading', { name: 'Sesión finalizada' }).waitFor()
  await p.getByRole('radio', { name: '4 de 5' }).click()
  await p.getByLabel(/Cumplí el objetivo/).check()
  await captura('estudio-valoracion')
  await p.getByRole('button', { name: 'Guardar valoración' }).click()
  await p.getByRole('heading', { name: 'Iniciar una sesión' }).waitFor()
  verificar('la sesión valorada queda en el historial', /Repasar patrones|Programación II/.test(await p.locator('.historial-sesiones').innerText()))
})

await seccion('5. CU-05 Asistente (chat)', async () => {
  await irA('Asistente')
  await p.getByRole('heading', { name: 'Asistente' }).waitFor()
  const estado = (await api('GET', '/agente/estado')).cuerpo
  console.log(`    (asistente: ${estado.proveedor}, disponible: ${estado.disponible})`)
  await p.getByText('Hola, soy el asistente de SAAP').waitFor()
  await captura('asistente-inicio')
  await p.locator('.chip', { hasText: 'Armame un plan' }).click()
  if (estado.disponible) {
    await p.getByRole('button', { name: 'Confirmar plan' }).waitFor()
    verificar('arma una propuesta con el motor y pide confirmación', await p.getByRole('button', { name: 'Confirmar plan' }).isVisible())
    await captura('asistente-propuesta')
    await p.getByRole('button', { name: 'Confirmar plan' }).click()
    await p.getByRole('button', { name: 'Plan confirmado ✓' }).waitFor()
    const decir = async (texto) => {
      const antes = await p.locator('.chat-agente').count()
      await p.getByLabel('Mensaje para el asistente').fill(texto)
      await p.getByLabel('Enviar').click()
      await p.locator('.chat-agente').nth(antes).waitFor()
      await p.locator('.chat-escribiendo').waitFor({ state: 'detached' })
      return p.locator('.chat-agente').last()
    }
    const ajuste = await decir('mañana no puedo estudiar')
    verificar('ajusta el plan: guarda el bloqueo y ofrece deshacer', (await ajuste.innerText()).includes('Bloqueé') && (await ajuste.getByRole('button', { name: 'Deshacer' }).count()) === 1)
    await captura('asistente-ajuste')
    const fuera = await decir('haceme el TP de programación')
    verificar('rechaza amablemente un pedido de hacer una tarea completa', (await fuera.innerText()).includes('no actúo como tutor'))
    await captura('asistente-fuera-de-alcance')
    // RAG: explica con el material del estudiante y cita la fuente; lo que no está en el material, lo dice.
    const rag = await decir('explicame cómo funciona la integración por partes')
    const textoRag = await rag.innerText()
    verificar('explica con el material y muestra la fuente', (await rag.locator('.etiqueta-info').count()) >= 1 && textoRag.includes('Fuente'), textoRag.slice(0, 70))
    if (estado.proveedor !== 'simulado') {
      // con embeddings reales la búsqueda por significado tiene que traer el apunte correcto
      verificar('la fuente es el apunte de integración por partes', (await rag.locator('.etiqueta-info', { hasText: 'integración por partes' }).count()) === 1)
    }
    await captura('asistente-rag')
    const sinMaterial = await decir('explicame la fotosíntesis')
    verificar('si el tema no está en el material lo dice y no cita fuentes',
      (await sinMaterial.innerText()).includes('No encuentro eso en tu material') && (await sinMaterial.locator('.etiqueta-info').count()) === 0)
    await captura('asistente-rag-sin-material')
    // El apunte que quedó fuera del corpus no se consulta aunque esté guardado.
    const sinCorpus = await decir('explicame qué es la notación O grande y la complejidad de un algoritmo')
    verificar('un apunte fuera del corpus no se usa como fuente', (await sinCorpus.locator('.etiqueta-info').count()) === 0)
  } else {
    await p.getByRole('button', { name: 'Usar el planificador automático' }).waitFor()
    verificar('sin IA, informa y ofrece el planificador automático', true)
    await captura('asistente-sin-ia')
  }
})

await seccion('6. CU-09 Dashboard y CU-10 Resumen', async () => {
  await irA('Dashboard')
  await p.locator('.cifra-hero').first().waitFor()
  verificar('el dashboard muestra las horas estudiadas', /h|min/.test(await p.locator('.cifra-hero').first().innerText()))
  await captura('dashboard')
  await p.getByRole('button', { name: 'Generar resumen' }).click()
  await p.locator('.resumen-texto, .aviso').first().waitFor()
  verificar('el resumen se genera (o se informa el fallback con las métricas)', true)
  await captura('dashboard-resumen')
  await p.mouse.wheel(0, 700)
  await captura('dashboard-graficos')
})

await seccion('7. CU-08 Material de estudio', async () => {
  await irA('Material')
  await p.getByRole('heading', { name: 'Material de estudio' }).first().waitFor()
  await p.locator('.material-fila').first().waitFor()
  verificar('el material de todas las materias aparece junto', (await p.locator('.material-fila').count()) === 12)
  await captura('material')
  // Corpus de conocimiento: los datos de demo dejan 3 de los 4 apuntes en el corpus (el de complejidad queda afuera).
  verificar('el resumen del corpus muestra 3 materiales', await p.getByText('Tu biblioteca del asistente: 3 materiales').isVisible())
  const complejidad = p.locator('.material-fila', { hasText: 'complejidad de algoritmos' })
  verificar('el apunte de complejidad no está en el corpus y se puede agregar',
    (await complejidad.getByText('No está en la biblioteca', { exact: true }).count()) === 1 && await complejidad.getByRole('button', { name: 'Agregar a la biblioteca' }).isEnabled())
  verificar('un video no se puede agregar al corpus (botón deshabilitado)',
    await p.locator('.material-fila', { hasText: 'series numéricas' }).getByRole('button', { name: 'Agregar a la biblioteca' }).isDisabled())
  await p.getByPlaceholder('Por título, etiqueta o nombre de archivo').fill('integrales')
  await p.waitForFunction(() => document.querySelectorAll('.material-fila').length === 2)
  verificar("la búsqueda de «integrales» encuentra 2 materiales", true)
  await p.locator('.material-fila', { hasText: 'Resumen de integrales' }).getByRole('button', { name: 'Ver' }).click()
  await p.locator('.visor-pdf-hoja canvas').waitFor()
  await p.waitForTimeout(1200)
  await captura('material-pdf')
  await p.getByRole('button', { name: 'Cerrar' }).click()
  await p.getByPlaceholder('Por título, etiqueta o nombre de archivo').fill('diagrama')
  await p.waitForFunction(() => document.querySelectorAll('.material-fila').length === 1)
  await p.locator('.material-fila').getByRole('button', { name: 'Ver' }).click()
  await p.locator('img.visor-imagen').waitFor()
  await captura('material-imagen')
  await p.keyboard.press('Escape')
  await p.getByPlaceholder('Por título, etiqueta o nombre de archivo').fill('')
  await p.getByRole('button', { name: 'Agregar material' }).click()
  await p.getByRole('dialog').getByRole('radio', { name: 'Enlace' }).click()
  await p.getByRole('dialog').locator('select').first().selectOption({ label: 'Física I' })
  await p.getByRole('dialog').getByPlaceholder('https://').fill('https://es.wikipedia.org/wiki/Trabajo_(f%C3%ADsica)')
  await p.getByRole('dialog').getByLabel('Título', { exact: true }).fill('Trabajo y energía en Wikipedia')
  await captura('material-formulario')
  await p.getByRole('button', { name: 'Guardar material' }).click()
  await p.getByText('Trabajo y energía en Wikipedia').first().waitFor()
  verificar('se agrega un enlace nuevo y aparece en la lista', true)
})

await seccion('8. Cierre de sesión', async () => {
  await p.getByRole('button', { name: 'Menú de la cuenta' }).click()
  await p.getByRole('menuitem', { name: 'Cerrar sesión' }).click()
  await p.waitForURL(`${URL}/login`)
  verificar('cerrar sesión lleva al ingreso', true)
})

verificar('sin errores en la consola del navegador durante todo el recorrido', erroresConsola.length === 0, erroresConsola.join(' | '))
console.log('\nTiempos del ensayo automático (segundos; la demo en vivo es más lenta porque se explica):')
for (const [titulo, segundos] of tiempos) console.log(`  ${segundos.padStart(5)}  ${titulo}`)
console.log(`\nCapturas guardadas en ${carpeta}`)
await navegador.close()
console.log(fallos.length ? `\nFALLARON: ${fallos.join('; ')}` : '\nENSAYO SIN ERRORES')
process.exit(fallos.length ? 1 : 0)

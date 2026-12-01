import { chromium } from 'playwright'
import { writeFileSync, mkdirSync } from 'node:fs'
import { join } from 'node:path'
import { tmpdir } from 'node:os'

const URL = process.env.SAAP_URL || 'http://localhost:5173'
const fallos = []
const erroresConsola = []

function verificar(descripcion, condicion, detalle = '') {
  console.log(`  [${condicion ? 'OK  ' : 'FALLA'}] ${descripcion} ${detalle}`)
  if (!condicion) fallos.push(descripcion)
}

// Archivos de prueba
const carpeta = join(tmpdir(), 'saap-material-e2e')
mkdirSync(carpeta, { recursive: true })
// PDF válido de 2 páginas con texto (con su tabla de referencias), para probar el visor
function crearPdf() {
  const objetos = [
    '<</Type/Catalog/Pages 2 0 R>>',
    '<</Type/Pages/Kids[3 0 R 5 0 R]/Count 2>>',
    '<</Type/Page/Parent 2 0 R/MediaBox[0 0 300 200]/Contents 4 0 R/Resources<</Font<</F1 7 0 R>>>>>>',
    null,
    '<</Type/Page/Parent 2 0 R/MediaBox[0 0 300 200]/Contents 6 0 R/Resources<</Font<</F1 7 0 R>>>>>>',
    null,
    '<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>',
  ]
  const texto = (t) => { const c = `BT /F1 36 Tf 30 90 Td (${t}) Tj ET`; return `<</Length ${c.length}>>\nstream\n${c}\nendstream` }
  objetos[3] = texto('Pagina uno')
  objetos[5] = texto('Pagina dos')
  let salida = '%PDF-1.4\n'
  const posiciones = []
  objetos.forEach((o, n) => { posiciones.push(salida.length); salida += `${n + 1} 0 obj\n${o}\nendobj\n` })
  const xref = salida.length
  salida += `xref\n0 ${objetos.length + 1}\n0000000000 65535 f \n` + posiciones.map((p) => `${String(p).padStart(10, '0')} 00000 n \n`).join('')
  salida += `trailer\n<</Size ${objetos.length + 1}/Root 1 0 R>>\nstartxref\n${xref}\n%%EOF\n`
  return Buffer.from(salida, 'latin1')
}
const PDF = crearPdf()
const PNG = Buffer.from('89504e470d0a1a0a0000000d49484452000000010000000108060000001f15c4890000000d4944415478da63fcffff3f0300050001a5f645400000000049454e44ae426082', 'hex')
const rutaPdf = join(carpeta, 'Apunte de Recursión.pdf')
const rutaPng = join(carpeta, 'diagrama.png')
const rutaDocx = join(carpeta, 'informe.docx')
const rutaExe = join(carpeta, 'programa.exe')
const rutaGrande = join(carpeta, 'enorme.pdf')
writeFileSync(rutaPdf, PDF)
writeFileSync(rutaPng, PNG)
writeFileSync(rutaDocx, Buffer.from('PK\x03\x04 contenido word'))
writeFileSync(rutaExe, Buffer.from('MZ'))
writeFileSync(rutaGrande, Buffer.alloc(26 * 1024 * 1024))

const navegador = await chromium.launch({ channel: 'chrome', headless: true })

async function nuevaPagina(ancho = 1280, alto = 900) {
  const contexto = await navegador.newContext({ viewport: { width: ancho, height: alto }, colorScheme: 'light', acceptDownloads: true })
  const pagina = await contexto.newPage()
  pagina.on('console', (m) => { if (m.type() === 'error' && !m.text().includes('40')) erroresConsola.push(m.text()) })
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

const p = await nuevaPagina()
const email = `material${Date.now()}@saap.test`
await p.goto(`${URL}/registro`)
await p.locator('input').nth(0).fill('Material')
await p.locator('input[type=email]').fill(email)
await p.locator('input[type=password]').fill('password123')
await p.getByRole('button', { name: /registr/i }).click()
await p.waitForURL(`${URL}/`)
const materia = (await api(p, 'POST', '/materias', { nombre: 'Programacion II', dificultad: 3, unidades: [{ nombre: 'Recursividad', orden: 1 }, { nombre: 'Arboles', orden: 2 }] })).cuerpo
const otra = (await api(p, 'POST', '/materias', { nombre: 'Fisica I', dificultad: 2, unidades: [{ nombre: 'Cinematica', orden: 1 }] })).cuerpo

console.log('== Material dentro de una materia')
await p.goto(`${URL}/materias/${materia.id}`)
await p.getByRole('heading', { name: 'Material de estudio' }).waitFor()
await p.getByText('Todavía no cargaste material').waitFor() // la lista termina de cargar después del título
verificar('sin material: estado vacio explicativo', true)
await p.getByRole('button', { name: 'Agregar material' }).click()
await p.getByRole('dialog').waitFor()
verificar('el formulario abre con la materia preseleccionada', (await p.getByRole('dialog').locator('select').first().inputValue()) === String(materia.id))
await p.screenshot({ path: '30-material-formulario.png' })

// subir un PDF a una unidad
await p.getByRole('dialog').locator('select').nth(1).selectOption({ label: '1. Recursividad' })
await p.getByRole('dialog').locator('input[type=file]').setInputFiles(rutaPdf)
await p.getByRole('dialog').getByLabel('Etiquetas (opcional)').fill('Recursividad, repaso')
await p.getByRole('button', { name: 'Guardar material' }).click()
await p.getByText('se guardó en el material de estudio').waitFor()
verificar('el PDF aparece en la lista (titulo = nombre del archivo)', await p.getByText('Apunte de Recursión', { exact: true }).isVisible())
verificar('muestra unidad, tipo y tamaño', (await p.locator('.material-fila').first().innerText()).includes('Unidad 1: Recursividad') && (await p.locator('.material-fila').first().innerText()).includes('PDF'))
verificar('muestra las etiquetas', await p.locator('.material-tags').getByText('recursividad').isVisible())

// archivo no permitido
await p.getByRole('button', { name: 'Agregar material' }).click()
await p.getByRole('dialog').locator('input[type=file]').setInputFiles(rutaExe)
await p.getByRole('button', { name: 'Guardar material' }).click()
await p.getByRole('dialog').getByText('No se admiten archivos .exe').waitFor()
verificar('un .exe se rechaza con el motivo y la lista de tipos', (await p.getByRole('dialog').innerText()).includes('Tipos permitidos'))
// archivo muy grande: se avisa antes de enviar
await p.getByRole('dialog').locator('input[type=file]').setInputFiles(rutaGrande)
await p.getByText('pesa más de 25 MB').waitFor()
verificar('un archivo de 26 MB se avisa y no se puede enviar', await p.getByRole('button', { name: /^Guardar/ }).isDisabled())
// quitar con la X los archivos de la lista (el .exe que falló y el grande)
verificar('la lista muestra los dos archivos elegidos', (await p.getByRole('dialog').locator('.archivos-elegidos li').count()) === 2)
await p.getByRole('button', { name: /Quitar .*\.exe/ }).click()
await p.getByRole('button', { name: /Quitar .*enorme/ }).click()
verificar('con la X se quitan de la lista y el botón vuelve a habilitarse', (await p.getByRole('dialog').locator('.archivos-elegidos li').count()) === 0)
await p.getByRole('button', { name: 'Guardar material' }).click()
verificar('sin archivo se pide elegir al menos uno', await p.getByText('Elegí al menos un archivo para subir.').isVisible())
await p.screenshot({ path: '31-material-errores.png' })

// video con URL invalida y luego valida
await p.getByRole('dialog').getByRole('radio', { name: 'Video' }).click()
await p.getByRole('dialog').getByPlaceholder('https://').fill('www.youtube.com/watch?v=1')
await p.getByRole('dialog').getByLabel('Título', { exact: true }).fill('Clase de árboles')
await p.getByRole('button', { name: 'Guardar material' }).click()
await p.getByRole('dialog').getByText('tiene que empezar con http').waitFor()
verificar('E2: URL sin http se rechaza con el motivo', true)
await p.getByRole('dialog').getByPlaceholder('https://').fill('https://www.youtube.com/watch?v=1')
await p.getByRole('dialog').getByLabel('Duración en minutos (opcional)').fill('90')
await p.getByRole('button', { name: 'Guardar material' }).click()
await p.getByText('se guardó en el material de estudio').first().waitFor()
await p.locator('.material-fila', { hasText: 'Clase de árboles' }).waitFor() // en la lista (el aviso emergente también dice el título)
verificar('el video muestra sitio y duracion', (await p.locator('.material-fila', { hasText: 'Clase de árboles' }).innerText()).includes('youtube.com · 1 h 30 min'))

// imagen y word
await p.getByRole('button', { name: 'Agregar material' }).click()
await p.getByRole('dialog').locator('input[type=file]').setInputFiles(rutaPng)
await p.getByRole('button', { name: 'Guardar material' }).click()
await p.getByText('Diagrama', { exact: false }).first().waitFor()
await p.getByRole('button', { name: 'Agregar material' }).click()
await p.getByRole('dialog').locator('input[type=file]').setInputFiles(rutaDocx)
await p.getByRole('button', { name: 'Guardar material' }).click()
await p.locator('.material-fila', { hasText: 'informe' }).waitFor()
verificar('hay 4 materiales en la materia', (await p.locator('.material-fila').count()) === 4)
await p.screenshot({ path: '32-material-lista.png', fullPage: true })

console.log('\n== Abrir, descargar y borrar')
await p.locator('.material-fila', { hasText: 'Apunte de Recursión' }).getByRole('button', { name: 'Ver' }).click()
await p.getByText('Página 1 de 2').waitFor()
verificar('el PDF se abre en el visor del sistema (no en el del navegador)', (await p.locator('iframe').count()) === 0)
const pintado = () => p.evaluate(() => {
  const c = document.querySelector('.visor-pdf-hoja canvas')
  const datos = c.getContext('2d').getImageData(0, 0, c.width, c.height).data
  let oscuros = 0
  for (let k = 0; k < datos.length; k += 4) if (datos[k] < 100) oscuros++
  return oscuros
})
await p.waitForFunction(() => { const c = document.querySelector('.visor-pdf-hoja canvas'); return c && c.width > 0 })
await p.waitForTimeout(800)
verificar('la página se dibujó (hay texto en el canvas)', (await pintado()) > 50)
const ancho1 = await p.locator('.visor-pdf-hoja canvas').evaluate((c) => c.clientWidth)
await p.screenshot({ path: '33-material-visor-pdf.png' })
await p.getByRole('button', { name: 'Página siguiente' }).click()
await p.getByText('Página 2 de 2').waitFor()
verificar('se puede pasar a la página siguiente y no hay más', await p.getByRole('button', { name: 'Página siguiente' }).isDisabled())
await p.getByRole('button', { name: 'Página anterior' }).click()
await p.getByText('Página 1 de 2').waitFor()
await p.getByRole('button', { name: 'Acercar' }).click()
await p.waitForTimeout(500)
verificar('acercar agranda la página', (await p.locator('.visor-pdf-hoja canvas').evaluate((c) => c.clientWidth)) > ancho1)
await p.getByRole('button', { name: 'Alejar' }).click()
await p.locator('.visor-pdf-hoja').focus()
await p.keyboard.press('ArrowRight')
await p.getByText('Página 2 de 2').waitFor()
verificar('las flechas del teclado cambian de página', true)
await p.getByRole('button', { name: 'Cerrar' }).click()
await p.locator('.visor-pdf-propio').waitFor({ state: 'detached' })
await p.locator('.material-fila', { hasText: 'diagrama' }).getByRole('button', { name: 'Ver' }).click()
await p.locator('img.visor-imagen').waitFor()
await p.waitForFunction(() => document.querySelector('img.visor-imagen').complete && document.querySelector('img.visor-imagen').naturalWidth > 0)
verificar('la imagen se muestra (se carga bien con el token)', true)
await p.keyboard.press('Escape')
verificar('el Word no tiene boton Ver, solo Descargar', (await p.locator('.material-fila', { hasText: 'informe' }).getByRole('button', { name: 'Ver' }).count()) === 0)
const [descarga] = await Promise.all([
  p.waitForEvent('download'),
  p.locator('.material-fila', { hasText: 'informe' }).getByRole('button', { name: 'Descargar' }).click(),
])
verificar('el Word se descarga con su nombre original', descarga.suggestedFilename() === 'informe.docx', descarga.suggestedFilename())
verificar('el enlace del video abre en una pestaña nueva y segura', (await p.locator('.material-fila', { hasText: 'Clase de árboles' }).getByRole('link', { name: 'Abrir' }).getAttribute('rel')) === 'noopener noreferrer')

// buscar
console.log('\n== Busqueda')
await p.getByPlaceholder('Por título, etiqueta o nombre de archivo').fill('ARBOLES')
await p.locator('.material-fila').nth(0).waitFor()
await p.waitForFunction(() => document.querySelectorAll('.material-fila').length === 1)
verificar("buscar 'ARBOLES' encuentra 'Clase de árboles' (sin acentos)", (await p.locator('.material-fila').innerText()).includes('Clase de árboles'))
await p.getByPlaceholder('Por título, etiqueta o nombre de archivo').fill('zzzz')
await p.getByText('No hay material con ese filtro').waitFor()
verificar('sin resultados: mensaje claro', true)
await p.getByPlaceholder('Por título, etiqueta o nombre de archivo').fill('')
await p.waitForFunction(() => document.querySelectorAll('.material-fila').length === 4)

// borrar
await p.locator('.material-fila', { hasText: 'informe' }).getByRole('button', { name: /Eliminar/ }).click()
await p.getByRole('dialog').getByText('No se puede deshacer').waitFor()
await p.getByRole('dialog').getByRole('button', { name: 'Cancelar' }).click()
verificar('cancelar el borrado no elimina nada', (await p.locator('.material-fila').count()) === 4)
await p.locator('.material-fila', { hasText: 'informe' }).getByRole('button', { name: /Eliminar/ }).click()
await p.getByRole('dialog').getByRole('button', { name: 'Eliminar' }).click()
await p.waitForFunction(() => document.querySelectorAll('.material-fila').length === 3)
verificar('confirmar el borrado lo elimina', true)

console.log('\n== Pantalla Material (global)')
await p.goto(`${URL}/material`)
await p.getByRole('heading', { name: 'Material de estudio' }).first().waitFor()
await p.waitForFunction(() => document.querySelectorAll('.material-fila').length === 3)
verificar('la pantalla global muestra el material con su materia', (await p.locator('.material-fila').first().innerText()).includes('Programacion II'))
await p.getByRole('button', { name: 'Agregar material' }).click()
await p.getByRole('dialog').getByRole('radio', { name: 'Enlace' }).click()
await p.getByRole('dialog').locator('select').first().selectOption({ label: 'Fisica I' })
await p.getByRole('dialog').getByPlaceholder('https://').fill('https://es.wikipedia.org/wiki/Cinem%C3%A1tica')
await p.getByRole('dialog').getByLabel('Título', { exact: true }).fill('Cinemática en Wikipedia')
await p.getByRole('button', { name: 'Guardar material' }).click()
await p.locator('.material-fila', { hasText: 'Cinemática en Wikipedia' }).waitFor()
await p.locator('.material-filtros select').selectOption({ label: 'Fisica I' })
await p.waitForFunction(() => document.querySelectorAll('.material-fila').length === 1)
verificar('el filtro por materia funciona', (await p.locator('.material-fila').innerText()).includes('Cinemática en Wikipedia'))
await p.screenshot({ path: '34-material-global.png' })

console.log('\n== Aislamiento y navegacion')
const q = await nuevaPagina()
await q.goto(`${URL}/registro`)
await q.locator('input').nth(0).fill('Otro')
await q.locator('input[type=email]').fill(`otro${Date.now()}@saap.test`)
await q.locator('input[type=password]').fill('password123')
await q.getByRole('button', { name: /registr/i }).click()
await q.waitForURL(`${URL}/`)
await q.goto(`${URL}/material`)
await q.getByText('Primero cargá una materia').waitFor()
verificar('sin materias, la pantalla Material pide cargar una', true)
const ancho = await p.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)
verificar('sin scroll horizontal en escritorio', ancho)

console.log('\n== Varios archivos a la vez')
await p.goto(`${URL}/materias/${otra.id}`)
await p.getByRole('button', { name: 'Agregar material' }).click()
await p.getByRole('dialog').locator('input[type=file]').setInputFiles([rutaPng, rutaDocx, rutaPdf])
verificar('se pueden elegir varios archivos y quedan en la lista', (await p.getByRole('dialog').locator('.archivos-elegidos li').count()) === 3)
await p.screenshot({ path: '36-material-varios.png' })
await p.getByRole('button', { name: /Quitar .*informe/ }).click()
verificar('la X quita uno de la lista', (await p.getByRole('dialog').locator('.archivos-elegidos li').count()) === 2)
await p.getByRole('button', { name: 'Guardar 2 archivos' }).click()
await p.getByText('Se guardaron 2 materiales de estudio').waitFor()
await p.waitForFunction(() => document.querySelectorAll('.material-fila').length === 3) // 1 que ya tenía la materia + los 2 nuevos
const filas = (await p.locator('.material-fila').allInnerTexts()).join(' ')
verificar('se guardaron solo los dos que quedaron, no el que se quitó', filas.toLowerCase().includes('diagrama') && filas.includes('Apunte de Recursión') && !filas.includes('informe'))

console.log('\n== Celular')
const m = await nuevaPagina(400, 800)
await m.goto(`${URL}/login`)
await m.locator('input[type=email]').fill(email)
await m.locator('input[type=password]').fill('password123')
await m.getByRole('button', { name: /iniciar|ingresar|entrar/i }).last().click()
await m.waitForURL(`${URL}/`)
await m.getByRole('button', { name: 'Más secciones' }).click()
verificar('el menu Mas ofrece Materias, Material y Disponibilidad', (await m.getByRole('menuitem').allInnerTexts()).join('|') === 'Materias|Material|Disponibilidad')
await m.getByRole('menuitem', { name: 'Material' }).click()
await m.waitForURL(/\/material/)
await m.waitForFunction(() => document.querySelectorAll('.material-fila').length >= 1)
verificar('sin scroll horizontal en el celular', await m.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth))
await m.screenshot({ path: '35-material-celular.png' })

verificar('sin errores de consola', erroresConsola.length === 0, erroresConsola.join(' | '))
await navegador.close()
console.log(fallos.length ? `\nFALLARON: ${fallos.join('; ')}` : '\nTODO OK')
process.exit(fallos.length ? 1 : 0)

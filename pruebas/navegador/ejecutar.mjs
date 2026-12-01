// Corre todas las pruebas de interfaz, una detrás de otra, y muestra un resumen.
//
// Uso (con Docker, el backend y el frontend levantados; ver pruebas/README.md):
//     cd pruebas/navegador
//     npm install            (la primera vez; instala Playwright)
//     npm test               (o: node ejecutar.mjs plan estudio)  <- se puede elegir qué suites correr
//
// Cada suite abre un Chrome real (sin ventana), registra usuarios temporales @saap.test y verifica la
// pantalla; las capturas que sacan quedan en pruebas/navegador/capturas/ (ignorada por git).
import { spawnSync } from 'node:child_process'
import { mkdirSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const aqui = dirname(fileURLToPath(import.meta.url))
const capturas = join(aqui, 'capturas')
mkdirSync(capturas, { recursive: true })

const TODAS = ['interfaz', 'plan', 'estudio', 'pomodoro', 'pausa', 'dashboard', 'agente', 'material', 'unidades', 'disponibilidad', 'evaluaciones', 'marca', 'plan_personalizado', 'progreso', 'sesion']
const elegidas = process.argv.length > 2 ? process.argv.slice(2) : TODAS

const resultados = []
for (const nombre of elegidas) {
  console.log(`\n===== ${nombre} =====`)
  const corrida = spawnSync(process.execPath, [join(aqui, `${nombre}.mjs`)], { cwd: capturas, stdio: 'inherit', timeout: 300000 })
  resultados.push({ nombre, ok: corrida.status === 0 })
}

console.log('\n===== Resumen =====')
for (const { nombre, ok } of resultados) console.log(`${ok ? 'OK   ' : 'FALLA'} ${nombre}`)
console.log('\nLas pruebas "dashboard" usan el usuario de pruebas; algunas suites lo modifican: antes de la demo, volvé a correr python scripts/datos_de_prueba.py')
process.exit(resultados.every((r) => r.ok) ? 0 : 1)

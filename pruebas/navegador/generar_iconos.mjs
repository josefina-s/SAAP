// Genera los íconos PNG de respaldo a partir del logo (frontend/public/favicon.svg):
//   frontend/public/favicon-32.png        pestañas de navegadores que no leen SVG
//   frontend/public/apple-touch-icon.png  ícono al agregar la página a la pantalla de inicio del celular (180 px)
//
// Uso:  cd pruebas/navegador && node generar_iconos.mjs
// El logo en sí (la fuente de todo) es el SVG: si se cambia, se vuelven a generar los PNG con este script.
import { chromium } from 'playwright'
import { readFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const publico = join(dirname(fileURLToPath(import.meta.url)), '..', '..', 'frontend', 'public')
const svg = readFileSync(join(publico, 'favicon.svg'), 'utf8')

async function generar(archivo, lado, svgTexto) {
  const navegador = await chromium.launch({ channel: 'chrome', headless: true })
  const pagina = await (await navegador.newContext({ viewport: { width: lado, height: lado } })).newPage()
  const dataUrl = 'data:image/svg+xml;base64,' + Buffer.from(svgTexto).toString('base64')
  await pagina.setContent(`<body style="margin:0;background:transparent"><img src="${dataUrl}" width="${lado}" height="${lado}" style="display:block"></body>`)
  await pagina.screenshot({ path: join(publico, archivo), omitBackground: true })
  await navegador.close()
  console.log(`generado ${archivo} (${lado}x${lado})`)
}

await generar('favicon-32.png', 32, svg)
// En iOS el ícono se recorta solo: se entrega sin las esquinas redondeadas para que no queden bordes negros.
await generar('apple-touch-icon.png', 180, svg.replace('<rect width="64" height="64" rx="16" fill="url(#fondo)"/>', '<rect width="64" height="64" fill="url(#fondo)"/>').replace('<clipPath id="recorte"><rect width="64" height="64" rx="16"/></clipPath>', '<clipPath id="recorte"><rect width="64" height="64"/></clipPath>'))

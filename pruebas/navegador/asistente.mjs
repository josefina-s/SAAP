// Ayuda común de las suites: recorre el asistente de 4 pasos de la pantalla del plan.
// Con `tipo` ('Por examen' o 'Por aprendizaje') elige el tipo en el paso 1; el alcance queda
// en automático. Termina en la vista previa (paso 4). Sirve estando en cualquier paso.
export async function generarPropuesta(p, { tipo } = {}) {
  await p.getByRole('heading', { name: /Armemos tu plan|Generar un plan nuevo/ }).waitFor()
  if (tipo) await p.locator('.opcion-tarjeta').filter({ hasText: tipo }).click()
  const siguiente = p.getByRole('button', { name: 'Siguiente', exact: true })
  while ((await siguiente.count()) > 0) await siguiente.click()
  await p.getByRole('button', { name: 'Ver vista previa' }).click()
}

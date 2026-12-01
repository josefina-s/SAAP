import { Scale, Target } from 'lucide-react'
import { diasHasta } from './fechas'

// Los dos tipos de plan (CU-03). Rigen para todo el plan, sea automático o personalizado.
export const TIPOS = [
  {
    valor: 'POR_EXAMEN',
    etiqueta: 'Por examen',
    icono: Target,
    detalle: 'Concentra el esfuerzo antes de las evaluaciones más próximas.',
  },
  {
    valor: 'APRENDIZAJE',
    etiqueta: 'Por aprendizaje',
    icono: Scale,
    detalle: 'Reparte el estudio de forma más pareja a lo largo del período.',
  },
]

export function nombreDelTipo(valor) {
  return TIPOS.find((t) => t.valor === valor)?.etiqueta
}

// Cómo se llama un plan (o una propuesta) en los títulos: su tipo y, si es
// personalizado, se aclara. Ej.: «Por examen» o «Por aprendizaje · Personalizado».
export function nombreDelPlan(plan) {
  return plan.alcance === 'PERSONALIZADO' ? `${nombreDelTipo(plan.tipo)} · Personalizado` : nombreDelTipo(plan.tipo)
}

// Evaluaciones de una materia para las que se puede armar un plan por examen:
// las que todavía no se rindieron y tienen fecha futura, la más cercana primero.
export function evaluacionesFuturas(materia) {
  return materia.evaluaciones
    .filter((e) => e.nota == null && diasHasta(e.fecha) > 0)
    .sort((a, b) => a.fecha.localeCompare(b.fecha))
}

"""Registro de casos de prueba.

Cada caso se declara con el decorador @caso: sus datos (CU, tipo, pasos, resultado esperado)
alimentan la planilla de docs/08-planilla-de-casos-de-prueba.md y la funcion que decora lo
ejecuta contra la API real. Asi la planilla y la ejecucion no se pueden desincronizar.
"""

CASOS = []

# Tipos de caso
NORMAL = "Flujo normal"
ALTERNATIVO = "Flujo alternativo"
EXCEPCION = "Excepción"
SEGURIDAD = "Seguridad"

# Condiciones de ejecucion de un caso (campo "requiere")
#   None          corre siempre
#   "IA"          necesita un asistente de IA disponible (proveedor simulado, o Kimi con key)
#   "SIN_IA"      necesita que la IA NO este disponible (Kimi sin key): prueba los fallbacks
#   "RAG"         necesita IA disponible Y busqueda en el material (embeddings simulados, o OpenAI con key)
#   "CRON_RAPIDO" necesita el backend iniciado con SAAP_SEGUIMIENTO_CRON="*/10 * * * * *" y --cron-rapido
REQUISITOS = {
    None: "",
    "IA": "Asistente de IA disponible (proveedor simulado o Kimi con API key)",
    "SIN_IA": "Asistente de IA no disponible (Kimi sin API key)",
    "RAG": "Asistente de IA y corpus de conocimiento disponibles (SAAP_RAG_EMBEDDINGS=simulado u OpenAI con API key, y Qdrant o SAAP_VECTORES=memoria)",
    "CRON_RAPIDO": "Backend iniciado con el scheduler cada 10 segundos",
}


def caso(id_, cu, tipo, titulo, pre, pasos, esperado, requiere=None):
    def decorador(funcion):
        CASOS.append({
            "id": id_, "cu": cu, "tipo": tipo, "titulo": titulo, "precondicion": pre,
            "pasos": pasos, "esperado": esperado, "requiere": requiere, "funcion": funcion,
        })
        return funcion
    return decorador

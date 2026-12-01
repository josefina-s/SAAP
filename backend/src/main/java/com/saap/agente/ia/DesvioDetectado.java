package com.saap.agente.ia;

// Un desvio que encontro el agente de seguimiento (CU-06), con el texto basico
// que armaron las reglas. Si la IA esta disponible lo redacta mejor; si no, ese
// texto basico es la alerta (generada_con_ia = false).
//   clave: identifica el desvio para no repetir la misma alerta (ej. SESIONES_VENCIDAS:7:3)
//   tipo: SESIONES_VENCIDAS, BAJO_CUMPLIMIENTO o EVALUACION_PROXIMA
//   datosJson: los datos que sustentan el desvio, en JSON (la IA no puede inventar otros)
public record DesvioDetectado(
    String clave,
    String tipo,
    String mensajeBase,
    String sugerenciaBase,
    String datosJson
) {
}

package com.saap.agente.ia;

// Estado del agente, para mostrarlo en la aplicacion y diagnosticar problemas.
//   proveedor: "kimi" o "simulado"
//   disponible: si esta configurado para usarse (para Kimi, que haya API key)
//   ultimoError: el motivo de la ultima falla (sin datos sensibles), o null
public record EstadoAgente(String proveedor, boolean disponible, String modelo, String ultimoError) {
}

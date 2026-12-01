package com.saap.auth.dto;

// Respuesta de /api/auth/registro y /api/auth/login: el token que el
// frontend manda en el header "Authorization: Bearer <token>" de ahi en mas.
public record AuthResponse(String token, Integer usuarioId, String nombre, String email) {
}

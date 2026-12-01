package com.saap.common.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

// Qué se responde cuando alguien llama a un endpoint protegido sin token, con un token inválido o con
// uno vencido (dura 12 horas). Por defecto Spring Security contesta 403 sin mensaje, que se confunde con
// "no tenés permiso". Acá se contesta 401 con el formato uniforme {codigo, mensaje, detalles}; el
// frontend lo usa para cerrar la sesión y llevar al login.
public class SesionNoIniciadaEntryPoint implements AuthenticationEntryPoint {

    static final String CODIGO = "NO_AUTENTICADO";
    private static final String MENSAJE = "Tu sesión venció o no iniciaste sesión. Volvé a ingresar.";

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException ex) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getOutputStream().write(
            ("{\"codigo\":\"" + CODIGO + "\",\"mensaje\":\"" + MENSAJE + "\",\"detalles\":[]}").getBytes(StandardCharsets.UTF_8));
    }
}

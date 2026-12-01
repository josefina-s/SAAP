package com.saap.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;

class SesionNoIniciadaEntryPointTest {

    @Test
    void sinTokenOConTokenVencidoResponde401ConElFormatoUniformeDeErrores() throws Exception {
        MockHttpServletResponse respuesta = new MockHttpServletResponse();

        new SesionNoIniciadaEntryPoint().commence(
            new MockHttpServletRequest("DELETE", "/api/planes/5"), respuesta, new InsufficientAuthenticationException("sin token"));

        assertThat(respuesta.getStatus()).isEqualTo(401);
        assertThat(respuesta.getContentType()).startsWith("application/json");
        assertThat(respuesta.getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
            .contains("\"codigo\":\"NO_AUTENTICADO\"")
            .contains("Tu sesión venció")
            .contains("\"detalles\":[]");
    }
}

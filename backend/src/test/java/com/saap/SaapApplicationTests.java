package com.saap;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// Prueba minima de la Etapa 0: el contexto de Spring levanta con las
// conexiones a PostgreSQL y MongoDB (requiere "docker compose up -d").
// Los tests nunca usan el Qdrant real: el corpus va en memoria.
@SpringBootTest(properties = "saap.vectores=memoria")
class SaapApplicationTests {

    @Test
    void elContextoDeSpringLevanta() {
    }
}

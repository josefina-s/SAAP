package com.saap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.TimeZone;

@SpringBootApplication
public class SaapApplication {

    static {
        // Las fechas se guardan en UTC (ver CLAUDE.md) y se muestran en
        // America/Argentina/Buenos_Aires solo en la capa de presentacion.
        // Se fija aca (antes de crear cualquier bean) para no depender de
        // la zona horaria del sistema operativo donde corra el backend,
        // tanto al ejecutar la app como en los tests con @SpringBootTest.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    }

    public static void main(String[] args) {
        SpringApplication.run(SaapApplication.class, args);
    }
}

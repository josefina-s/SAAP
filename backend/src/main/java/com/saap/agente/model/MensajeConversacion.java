package com.saap.agente.model;

import org.springframework.data.mongodb.core.mapping.Field;

import java.time.LocalDateTime;

// Mensaje embebido de una conversacion (docs/04-modelo-mongodb.md).
//   rol: USUARIO o AGENTE
//   tipo: TEXTO, PLAN_SUGERIDO o RESUMEN
// fecha en UTC.
public class MensajeConversacion {

    public static final String USUARIO = "USUARIO";
    public static final String AGENTE = "AGENTE";
    public static final String TEXTO = "TEXTO";
    public static final String PLAN_SUGERIDO = "PLAN_SUGERIDO";
    public static final String RESUMEN = "RESUMEN";

    private String rol;
    private String tipo;
    private String contenido;
    private LocalDateTime fecha;

    @Field("plan_id")
    private Integer planId;

    public MensajeConversacion() {
        // constructor vacio requerido por Spring Data
    }

    public MensajeConversacion(String rol, String tipo, String contenido, LocalDateTime fecha) {
        this.rol = rol;
        this.tipo = tipo;
        this.contenido = contenido;
        this.fecha = fecha;
    }

    public String getRol() {
        return rol;
    }

    public String getTipo() {
        return tipo;
    }

    public String getContenido() {
        return contenido;
    }

    public LocalDateTime getFecha() {
        return fecha;
    }

    public Integer getPlanId() {
        return planId;
    }

    public void setPlanId(Integer planId) {
        this.planId = planId;
    }
}

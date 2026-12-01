package com.saap.agente.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

// Alerta del agente de seguimiento (CU-06). generada_con_ia es false cuando la IA
// no estuvo disponible y se uso el texto basico de las reglas. La clave identifica
// el desvio (ver V2__alerta_clave.sql) para no repetir la misma alerta. Fechas en UTC.
@Entity
@Table(name = "alerta")
public class Alerta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "usuario_id", nullable = false)
    private Integer usuarioId;

    @Column(name = "plan_id")
    private Integer planId;

    @Column(nullable = false)
    private LocalDateTime fecha;

    @Column(nullable = false, columnDefinition = "text")
    private String mensaje;

    @Column(columnDefinition = "text")
    private String sugerencia;

    @Column(name = "generada_con_ia", nullable = false)
    private boolean generadaConIa;

    @Column(nullable = false)
    private boolean leida = false;

    @Column(length = 120)
    private String clave;

    protected Alerta() {
        // constructor vacio requerido por JPA
    }

    public Alerta(Integer usuarioId, Integer planId, LocalDateTime fecha, String mensaje, String sugerencia,
                  boolean generadaConIa, String clave) {
        this.usuarioId = usuarioId;
        this.planId = planId;
        this.fecha = fecha;
        this.mensaje = mensaje;
        this.sugerencia = sugerencia;
        this.generadaConIa = generadaConIa;
        this.clave = clave;
    }

    // La IA redacta de nuevo una alerta que habia salido con el texto basico.
    public void reemplazarTexto(String mensaje, String sugerencia) {
        this.mensaje = mensaje;
        this.sugerencia = sugerencia;
        this.generadaConIa = true;
    }

    public void marcarLeida() {
        this.leida = true;
    }

    public Integer getId() {
        return id;
    }

    public Integer getUsuarioId() {
        return usuarioId;
    }

    public Integer getPlanId() {
        return planId;
    }

    public LocalDateTime getFecha() {
        return fecha;
    }

    public String getMensaje() {
        return mensaje;
    }

    public String getSugerencia() {
        return sugerencia;
    }

    public boolean isGeneradaConIa() {
        return generadaConIa;
    }

    public boolean isLeida() {
        return leida;
    }

    public String getClave() {
        return clave;
    }
}

package com.saap.agente.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

// Historial de una conversacion con el agente, en MongoDB (coleccion "conversaciones",
// ver docs/04-modelo-mongodb.md). Los mensajes van embebidos: una conversacion se lee
// siempre completa. usuario_id es una referencia logica a usuario.id de PostgreSQL:
// Mongo no la valida, asi que el servicio siempre filtra por el usuario autenticado.
@Document(collection = "conversaciones")
@CompoundIndex(name = "usuario_ultimo_mensaje", def = "{'usuario_id': 1, 'fecha_ultimo_msj': -1}")
public class ConversacionAgente {

    // Para que un documento no crezca sin limite, se conservan los ultimos mensajes.
    public static final int MAXIMO_MENSAJES = 200;

    @Id
    private String id;

    @Field("usuario_id")
    private Integer usuarioId;

    @Field("tipo_agente")
    private String tipoAgente;

    @Field("fecha_inicio")
    private LocalDateTime fechaInicio;

    @Field("fecha_ultimo_msj")
    private LocalDateTime fechaUltimoMensaje;

    private List<MensajeConversacion> mensajes = new ArrayList<>();

    public ConversacionAgente() {
        // constructor vacio requerido por Spring Data
    }

    public ConversacionAgente(Integer usuarioId, String tipoAgente, LocalDateTime fechaInicio) {
        this.usuarioId = usuarioId;
        this.tipoAgente = tipoAgente;
        this.fechaInicio = fechaInicio;
        this.fechaUltimoMensaje = fechaInicio;
    }

    public void agregar(MensajeConversacion mensaje) {
        mensajes.add(mensaje);
        fechaUltimoMensaje = mensaje.getFecha();
        while (mensajes.size() > MAXIMO_MENSAJES) {
            mensajes.remove(0);
        }
    }

    public String getId() {
        return id;
    }

    public Integer getUsuarioId() {
        return usuarioId;
    }

    public String getTipoAgente() {
        return tipoAgente;
    }

    public LocalDateTime getFechaInicio() {
        return fechaInicio;
    }

    public LocalDateTime getFechaUltimoMensaje() {
        return fechaUltimoMensaje;
    }

    public List<MensajeConversacion> getMensajes() {
        return mensajes;
    }
}

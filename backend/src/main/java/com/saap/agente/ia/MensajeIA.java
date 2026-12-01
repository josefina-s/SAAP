package com.saap.agente.ia;

// Un mensaje de la conversacion tal como se le pasa a la IA.
// rol: "user" (el estudiante) o "assistant" (el agente).
public record MensajeIA(String rol, String contenido) {

    public static MensajeIA delUsuario(String contenido) {
        return new MensajeIA("user", contenido);
    }

    public static MensajeIA delAgente(String contenido) {
        return new MensajeIA("assistant", contenido);
    }
}

package com.saap.agente.ia;

import java.util.ArrayList;
import java.util.List;

// AgenteIA falso para los tests: devuelve lo que el test le indica y anota lo que le pidieron.
// Los tests NUNCA llaman a la API real (ver CLAUDE.md).
public class FakeAgenteIA implements AgenteIA {

    public Interpretacion interpretacion = new Interpretacion(Intencion.CONVERSAR, "Hola", null, null, null, null);
    public AlertaRedactada alerta = new AlertaRedactada("Alerta redactada por la IA", "Sugerencia de la IA");
    public String resumen = "Resumen redactado por la IA";
    // CONSULTAR_MATERIAL: lo que "responde" la IA con los fragmentos (por defecto usa el primero).
    public RespuestaMaterial respuestaMaterial = new RespuestaMaterial(true, "La derivada mide la tasa de cambio.", List.of(0));
    // Si es true, todas las llamadas fallan como si la API de Kimi estuviera caida.
    public boolean caido = false;
    // Si es true, solo falla responderConMaterial (la interpretacion del mensaje funciona).
    public boolean caidoAlResponderMaterial = false;

    public final List<String> contextos = new ArrayList<>();
    public final List<List<MensajeIA>> historiales = new ArrayList<>();
    public final List<String> mensajes = new ArrayList<>();
    public final List<DesvioDetectado> desvios = new ArrayList<>();
    public final List<String> datosDeResumen = new ArrayList<>();
    public final List<String> preguntasDeMaterial = new ArrayList<>();
    public final List<List<FragmentoMaterial>> fragmentosEnviados = new ArrayList<>();

    @Override
    public Interpretacion interpretar(String contextoJson, List<MensajeIA> historial, String mensaje) {
        verificarDisponible();
        contextos.add(contextoJson);
        historiales.add(new ArrayList<>(historial));
        mensajes.add(mensaje);
        return interpretacion;
    }

    @Override
    public AlertaRedactada redactarAlerta(DesvioDetectado desvio) {
        verificarDisponible();
        desvios.add(desvio);
        return alerta;
    }

    @Override
    public String redactarResumen(String datosJson) {
        verificarDisponible();
        datosDeResumen.add(datosJson);
        return resumen;
    }

    @Override
    public RespuestaMaterial responderConMaterial(String pregunta, List<FragmentoMaterial> fragmentos) {
        verificarDisponible();
        if (caidoAlResponderMaterial) {
            throw new AgenteNoDisponibleException("API caida al redactar con el material (simulada en el test)");
        }
        preguntasDeMaterial.add(pregunta);
        fragmentosEnviados.add(new ArrayList<>(fragmentos));
        return respuestaMaterial;
    }

    @Override
    public EstadoAgente estado() {
        return new EstadoAgente("falso", !caido, "falso", null);
    }

    private void verificarDisponible() {
        if (caido) {
            throw new AgenteNoDisponibleException("API caida (simulada en el test)");
        }
    }
}

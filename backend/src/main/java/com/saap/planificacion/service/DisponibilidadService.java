package com.saap.planificacion.service;

import com.saap.planificacion.dto.BloqueDisponibilidadResponse;
import com.saap.planificacion.dto.BloqueRecurrenteRequest;
import com.saap.planificacion.dto.ExcepcionDisponibilidadRequest;
import com.saap.planificacion.excepcion.BloqueNoEncontradoException;
import com.saap.planificacion.excepcion.HoraInvalidaException;
import com.saap.planificacion.excepcion.SuperposicionBloqueException;
import com.saap.common.util.ZonaHoraria;
import com.saap.planificacion.model.BloqueDisponibilidad;
import com.saap.planificacion.motor.ConfiguracionMotor;
import com.saap.planificacion.repository.BloqueDisponibilidadRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

// CU-02 (disponibilidad horaria): bloques recurrentes de la semana tipo
// y excepciones puntuales, con validacion de superposicion (E2).
@Service
@Transactional
public class DisponibilidadService {

    private final BloqueDisponibilidadRepository bloqueRepository;
    private final int congelamientoHoras;
    private final Clock reloj;

    public DisponibilidadService(BloqueDisponibilidadRepository bloqueRepository, ConfiguracionMotor configuracion, Clock reloj) {
        this.bloqueRepository = bloqueRepository;
        this.congelamientoHoras = configuracion.congelamientoHoras();
        this.reloj = reloj;
    }

    // Un bloque guarda solo horas (sin fecha), asi que un horario que cruza la medianoche ("23:44 a 00:44")
    // se guarda como dos bloques: hasta las 23:59 del dia pedido y desde las 00:00 del dia siguiente.
    // Una hora de fin 00:00 significa "hasta el final del dia". Se validan los dos tramos antes de guardar
    // (la clase es transaccional: si algo falla, no queda ninguno). Se devuelve el bloque del dia pedido.
    private static final LocalTime FIN_DEL_DIA = LocalTime.of(23, 59);
    private static final Duration MAXIMO_CRUZANDO_MEDIANOCHE = Duration.ofHours(12);

    // Un tramo dentro de un mismo dia; "dias" es 0 para el dia pedido y 1 para el siguiente.
    private record Tramo(int dias, LocalTime horaInicio, LocalTime horaFin) {
    }

    public BloqueDisponibilidadResponse agregarRecurrente(Integer usuarioId, BloqueRecurrenteRequest request) {
        boolean esDisponible = request.esDisponible() == null || request.esDisponible();
        List<BloqueDisponibilidad> nuevos = new ArrayList<>();
        for (Tramo tramo : separarPorDias(request.horaInicio(), request.horaFin())) {
            short dia = (short) ((request.diaSemana() - 1 + tramo.dias()) % 7 + 1); // el domingo (7) sigue con el lunes (1)
            List<BloqueDisponibilidad> existentes = bloqueRepository.findByUsuarioIdAndRecurrenteTrueAndDiaSemana(usuarioId, dia);
            validarSinSuperposicion(existentes, tramo.horaInicio(), tramo.horaFin());
            nuevos.add(BloqueDisponibilidad.recurrente(usuarioId, dia, tramo.horaInicio(), tramo.horaFin(), esDisponible));
        }
        return guardar(nuevos);
    }

    public BloqueDisponibilidadResponse agregarExcepcion(Integer usuarioId, ExcepcionDisponibilidadRequest request) {
        boolean esDisponible = request.esDisponible() == null || request.esDisponible();
        List<BloqueDisponibilidad> nuevos = new ArrayList<>();
        for (Tramo tramo : separarPorDias(request.horaInicio(), request.horaFin())) {
            LocalDate fecha = request.fecha().plusDays(tramo.dias());
            List<BloqueDisponibilidad> existentes = bloqueRepository.findByUsuarioIdAndRecurrenteFalseAndFecha(usuarioId, fecha);
            validarSinSuperposicion(existentes, tramo.horaInicio(), tramo.horaFin());
            nuevos.add(BloqueDisponibilidad.excepcion(usuarioId, fecha, tramo.horaInicio(), tramo.horaFin(), esDisponible));
        }
        BloqueDisponibilidadResponse guardado = guardar(nuevos);
        return esDisponible ? guardado.conAviso(avisoSiNoSePuedeUsar(nuevos)) : guardado;
    }

    // Al replanificar, el motor no toca lo que empieza dentro de las proximas "congelamientoHoras" horas y arma
    // lo nuevo desde "ahora + congelamiento". Un tiempo extra que cae ENTERO antes de ese limite no se va a
    // usar: se avisa al cargarlo (si solo cae en parte, lo que sobra si se usa y no se avisa). null = sin aviso.
    private String avisoSiNoSePuedeUsar(List<BloqueDisponibilidad> tramos) {
        LocalDateTime ahora = ZonaHoraria.ahoraLocal(reloj);
        LocalDateTime limite = ahora.plusHours(congelamientoHoras);
        boolean todoCongelado = tramos.stream().allMatch(t -> !t.getFecha().atTime(t.getHoraFin()).isAfter(limite));
        if (!todoCongelado) {
            return null;
        }
        boolean yaPaso = tramos.stream().allMatch(t -> !t.getFecha().atTime(t.getHoraFin()).isAfter(ahora));
        if (yaPaso) {
            return "Ese horario ya pasó, así que el plan no lo puede usar. Cargá el tiempo extra para más adelante.";
        }
        return "Ese horario empieza dentro de las próximas " + congelamientoHoras + " horas (o ya empezó): al replanificar, el plan no mueve "
            + "lo que está tan cerca, así que no lo va a usar. Si querés estudiar en ese horario, empezá una sesión desde Estudio; "
            + "para que el plan lo use, cargá el tiempo extra para más adelante.";
    }

    private BloqueDisponibilidadResponse guardar(List<BloqueDisponibilidad> nuevos) {
        BloqueDisponibilidadResponse primero = null;
        for (BloqueDisponibilidad bloque : nuevos) {
            BloqueDisponibilidadResponse guardado = BloqueDisponibilidadResponse.de(bloqueRepository.save(bloque));
            if (primero == null) {
                primero = guardado;
            }
        }
        return primero;
    }

    // Parte el horario pedido en tramos de un solo dia (uno, o dos si cruza la medianoche).
    private List<Tramo> separarPorDias(LocalTime inicio, LocalTime fin) {
        if (fin.equals(LocalTime.MIDNIGHT)) {
            fin = FIN_DEL_DIA; // "hasta las 00:00" es el final del dia
        }
        if (fin.isAfter(inicio)) {
            return List.of(new Tramo(0, inicio, fin));
        }
        if (fin.equals(inicio) || !inicio.isBefore(FIN_DEL_DIA)) {
            throw new HoraInvalidaException();
        }
        // La fin es anterior a la inicio: el horario sigue despues de la medianoche
        Duration duracion = Duration.between(inicio, fin).plusHours(24);
        if (duracion.compareTo(MAXIMO_CRUZANDO_MEDIANOCHE) > 0) {
            throw new HoraInvalidaException("La hora de fin es anterior a la de inicio, así que el horario cruzaría la medianoche "
                + "y duraría más de 12 horas. Revisá las horas (si es el mismo día, la de fin debe ser posterior).");
        }
        return List.of(new Tramo(0, inicio, FIN_DEL_DIA), new Tramo(1, LocalTime.MIDNIGHT, fin));
    }

    public List<BloqueDisponibilidadResponse> listar(Integer usuarioId) {
        return bloqueRepository.findByUsuarioId(usuarioId).stream()
            .map(BloqueDisponibilidadResponse::de)
            .toList();
    }

    public void eliminar(Integer usuarioId, Integer bloqueId) {
        BloqueDisponibilidad bloque = bloqueRepository.findByIdAndUsuarioId(bloqueId, usuarioId)
            .orElseThrow(() -> new BloqueNoEncontradoException(bloqueId));
        bloqueRepository.delete(bloque);
    }

    private void validarSinSuperposicion(List<BloqueDisponibilidad> existentes, LocalTime horaInicio, LocalTime horaFin) {
        boolean seSuperpone = existentes.stream().anyMatch(b -> b.seSuperponeCon(horaInicio, horaFin));
        if (seSuperpone) {
            throw new SuperposicionBloqueException();
        }
    }
}

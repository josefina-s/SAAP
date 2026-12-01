package com.saap.planificacion.service;

import com.saap.planificacion.dto.BloqueDisponibilidadResponse;
import com.saap.planificacion.dto.BloqueRecurrenteRequest;
import com.saap.planificacion.dto.ExcepcionDisponibilidadRequest;
import com.saap.planificacion.excepcion.BloqueNoEncontradoException;
import com.saap.planificacion.excepcion.HoraInvalidaException;
import com.saap.planificacion.excepcion.SuperposicionBloqueException;
import com.saap.planificacion.model.BloqueDisponibilidad;
import com.saap.planificacion.motor.ConfiguracionMotor;
import com.saap.planificacion.repository.BloqueDisponibilidadRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Tests de CU-02 (disponibilidad horaria), en particular la validacion
// de superposicion de bloques (excepcion E2).
@ExtendWith(MockitoExtension.class)
class DisponibilidadServiceTest {

    @Mock
    private BloqueDisponibilidadRepository bloqueRepository;

    // "Ahora" es jueves 5/11/2026 a las 00:05 en Buenos Aires (03:05 UTC); el congelamiento es de 2 horas.
    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-11-05T03:05:00Z"), ZoneOffset.UTC);

    private DisponibilidadService crearServicio() {
        return new DisponibilidadService(bloqueRepository, ConfiguracionMotor.porDefecto(), RELOJ);
    }

    @Test
    void agregarUnBloqueRecurrenteSinSuperposicionLoGuarda() {
        when(bloqueRepository.findByUsuarioIdAndRecurrenteTrueAndDiaSemana(1, (short) 2)).thenReturn(List.of());
        when(bloqueRepository.save(any(BloqueDisponibilidad.class))).thenAnswer(inv -> inv.getArgument(0));

        BloqueDisponibilidadResponse respuesta = crearServicio().agregarRecurrente(
            1, new BloqueRecurrenteRequest((short) 2, LocalTime.of(18, 0), LocalTime.of(20, 0), true)
        );

        assertThat(respuesta.recurrente()).isTrue();
        assertThat(respuesta.diaSemana()).isEqualTo((short) 2);
    }

    @Test
    void agregarUnBloqueRecurrenteQueSeSuperponeFalla() {
        BloqueDisponibilidad existente = BloqueDisponibilidad.recurrente(1, (short) 2, LocalTime.of(18, 0), LocalTime.of(20, 0), true);
        when(bloqueRepository.findByUsuarioIdAndRecurrenteTrueAndDiaSemana(1, (short) 2)).thenReturn(List.of(existente));

        assertThatThrownBy(() -> crearServicio().agregarRecurrente(
            1, new BloqueRecurrenteRequest((short) 2, LocalTime.of(19, 0), LocalTime.of(21, 0), true)
        )).isInstanceOf(SuperposicionBloqueException.class);
    }

    @Test
    void agregarUnBloqueConHoraFinAnteriorALaDeInicioFalla() {
        assertThatThrownBy(() -> crearServicio().agregarRecurrente(
            1, new BloqueRecurrenteRequest((short) 2, LocalTime.of(20, 0), LocalTime.of(18, 0), true)
        )).isInstanceOf(HoraInvalidaException.class);
    }

    @Test
    void agregarUnaExcepcionQueNoSeSuperponeConOtroDiaNoFalla() {
        when(bloqueRepository.findByUsuarioIdAndRecurrenteFalseAndFecha(1, LocalDate.of(2026, 11, 14))).thenReturn(List.of());
        when(bloqueRepository.save(any(BloqueDisponibilidad.class))).thenAnswer(inv -> inv.getArgument(0));

        BloqueDisponibilidadResponse respuesta = crearServicio().agregarExcepcion(
            1, new ExcepcionDisponibilidadRequest(LocalDate.of(2026, 11, 14), LocalTime.of(9, 0), LocalTime.of(11, 0), false)
        );

        assertThat(respuesta.recurrente()).isFalse();
        assertThat(respuesta.esDisponible()).isFalse();
    }

    @Test
    void eliminarUnBloqueDeOtroUsuarioFalla() {
        when(bloqueRepository.findByIdAndUsuarioId(9, 1)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> crearServicio().eliminar(1, 9))
            .isInstanceOf(BloqueNoEncontradoException.class);
    }

    // ---- Horarios que cruzan la medianoche ----------------------------------------------------
    // Un bloque guarda solo horas (sin fecha), asi que "23:44 a 00:44" se guarda como dos bloques:
    // hasta las 23:59 del dia pedido y desde las 00:00 del dia siguiente. Una hora de fin 00:00
    // significa "hasta el final del dia" (23:59).

    private List<BloqueDisponibilidad> guardados(int veces) {
        ArgumentCaptor<BloqueDisponibilidad> captor = ArgumentCaptor.forClass(BloqueDisponibilidad.class);
        verify(bloqueRepository, times(veces)).save(captor.capture());
        return captor.getAllValues();
    }

    @Test
    void unBloqueRecurrenteQueCruzaLaMedianocheSeGuardaEnDosDias() {
        when(bloqueRepository.findByUsuarioIdAndRecurrenteTrueAndDiaSemana(any(), any())).thenReturn(List.of());
        when(bloqueRepository.save(any(BloqueDisponibilidad.class))).thenAnswer(inv -> inv.getArgument(0));

        BloqueDisponibilidadResponse respuesta = crearServicio().agregarRecurrente(
            1, new BloqueRecurrenteRequest((short) 3, LocalTime.of(23, 44), LocalTime.of(0, 44), true)
        );

        List<BloqueDisponibilidad> bloques = guardados(2);
        assertThat(bloques.get(0).getDiaSemana()).isEqualTo((short) 3);
        assertThat(bloques.get(0).getHoraInicio()).isEqualTo(LocalTime.of(23, 44));
        assertThat(bloques.get(0).getHoraFin()).isEqualTo(LocalTime.of(23, 59));
        assertThat(bloques.get(1).getDiaSemana()).isEqualTo((short) 4);
        assertThat(bloques.get(1).getHoraInicio()).isEqualTo(LocalTime.of(0, 0));
        assertThat(bloques.get(1).getHoraFin()).isEqualTo(LocalTime.of(0, 44));
        assertThat(respuesta.diaSemana()).isEqualTo((short) 3); // devuelve el del dia pedido
    }

    @Test
    void elDomingoQueCruzaLaMedianocheContinuaElLunes() {
        when(bloqueRepository.findByUsuarioIdAndRecurrenteTrueAndDiaSemana(any(), any())).thenReturn(List.of());
        when(bloqueRepository.save(any(BloqueDisponibilidad.class))).thenAnswer(inv -> inv.getArgument(0));

        crearServicio().agregarRecurrente(1, new BloqueRecurrenteRequest((short) 7, LocalTime.of(22, 0), LocalTime.of(2, 0), true));

        List<BloqueDisponibilidad> bloques = guardados(2);
        assertThat(bloques.get(0).getDiaSemana()).isEqualTo((short) 7);
        assertThat(bloques.get(1).getDiaSemana()).isEqualTo((short) 1);
    }

    @Test
    void unaExcepcionQueCruzaLaMedianocheSeGuardaEnDosFechas() {
        when(bloqueRepository.findByUsuarioIdAndRecurrenteFalseAndFecha(any(), any())).thenReturn(List.of());
        when(bloqueRepository.save(any(BloqueDisponibilidad.class))).thenAnswer(inv -> inv.getArgument(0));

        crearServicio().agregarExcepcion(
            1, new ExcepcionDisponibilidadRequest(LocalDate.of(2026, 11, 30), LocalTime.of(23, 0), LocalTime.of(1, 0), true)
        );

        List<BloqueDisponibilidad> bloques = guardados(2);
        assertThat(bloques.get(0).getFecha()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(bloques.get(1).getFecha()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(bloques.get(1).getHoraFin()).isEqualTo(LocalTime.of(1, 0));
    }

    @Test
    void unaHoraDeFinALasCeroHorasSignificaHastaElFinalDelDia() {
        when(bloqueRepository.findByUsuarioIdAndRecurrenteTrueAndDiaSemana(any(), any())).thenReturn(List.of());
        when(bloqueRepository.save(any(BloqueDisponibilidad.class))).thenAnswer(inv -> inv.getArgument(0));

        crearServicio().agregarRecurrente(1, new BloqueRecurrenteRequest((short) 2, LocalTime.of(22, 0), LocalTime.of(0, 0), true));

        List<BloqueDisponibilidad> bloques = guardados(1);
        assertThat(bloques.get(0).getHoraInicio()).isEqualTo(LocalTime.of(22, 0));
        assertThat(bloques.get(0).getHoraFin()).isEqualTo(LocalTime.of(23, 59));
    }

    @Test
    void siLaParteDelDiaSiguienteSeSuperponeNoSeGuardaNinguna() {
        BloqueDisponibilidad delJueves = BloqueDisponibilidad.recurrente(1, (short) 4, LocalTime.of(0, 30), LocalTime.of(2, 0), true);
        when(bloqueRepository.findByUsuarioIdAndRecurrenteTrueAndDiaSemana(1, (short) 3)).thenReturn(List.of());
        when(bloqueRepository.findByUsuarioIdAndRecurrenteTrueAndDiaSemana(1, (short) 4)).thenReturn(List.of(delJueves));

        assertThatThrownBy(() -> crearServicio().agregarRecurrente(
            1, new BloqueRecurrenteRequest((short) 3, LocalTime.of(23, 44), LocalTime.of(0, 44), true)
        )).isInstanceOf(SuperposicionBloqueException.class);

        verify(bloqueRepository, never()).save(any());
    }

    @Test
    void unHorarioQueCruzaLaMedianocheYDuraMasDeDoceHorasEsUnError() {
        // 10:00 a 09:00 del dia siguiente son 23 horas: casi seguro es un error de tipeo
        assertThatThrownBy(() -> crearServicio().agregarRecurrente(
            1, new BloqueRecurrenteRequest((short) 2, LocalTime.of(10, 0), LocalTime.of(9, 0), true)
        )).isInstanceOf(HoraInvalidaException.class).hasMessageContaining("12 horas");
    }

    @Test
    void unaHoraDeFinIgualALaDeInicioSigueSiendoInvalida() {
        assertThatThrownBy(() -> crearServicio().agregarRecurrente(
            1, new BloqueRecurrenteRequest((short) 2, LocalTime.of(10, 0), LocalTime.of(10, 0), true)
        )).isInstanceOf(HoraInvalidaException.class);
    }

    // ---- Aviso cuando el tiempo extra cae dentro de la ventana de congelamiento ---------------
    // Al replanificar, el motor no toca lo que empieza dentro de las proximas 2 horas, asi que un tiempo
    // extra que cae entero en esa ventana no se va a usar: se avisa al cargarlo.

    private BloqueDisponibilidadResponse cargarExcepcion(LocalDate fecha, LocalTime desde, LocalTime hasta, boolean esDisponible) {
        when(bloqueRepository.findByUsuarioIdAndRecurrenteFalseAndFecha(any(), any())).thenReturn(List.of());
        when(bloqueRepository.save(any(BloqueDisponibilidad.class))).thenAnswer(inv -> inv.getArgument(0));
        return crearServicio().agregarExcepcion(1, new ExcepcionDisponibilidadRequest(fecha, desde, hasta, esDisponible));
    }

    @Test
    void unTiempoExtraDentroDeLasProximasDosHorasAvisaQueElPlanNoLoVaAUsar() {
        BloqueDisponibilidadResponse respuesta = cargarExcepcion(LocalDate.of(2026, 11, 5), LocalTime.of(0, 4), LocalTime.of(1, 4), true);

        assertThat(respuesta.aviso()).contains("2 horas").contains("no lo va a usar");
    }

    @Test
    void unTiempoExtraQueEmpiezaDespuesDeLaVentanaNoAvisaNada() {
        assertThat(cargarExcepcion(LocalDate.of(2026, 11, 5), LocalTime.of(2, 30), LocalTime.of(3, 30), true).aviso()).isNull();
        assertThat(cargarExcepcion(LocalDate.of(2026, 11, 6), LocalTime.of(0, 0), LocalTime.of(1, 0), true).aviso()).isNull();
    }

    @Test
    void unTiempoExtraQueEnParteSobrepasaLaVentanaNoAvisa() {
        // de 00:04 a 05:00: las primeras 2 horas no se usan, pero el resto si
        assertThat(cargarExcepcion(LocalDate.of(2026, 11, 5), LocalTime.of(0, 4), LocalTime.of(5, 0), true).aviso()).isNull();
    }

    @Test
    void unTiempoExtraQueYaPasoAvisaQueYaPaso() {
        BloqueDisponibilidadResponse respuesta = cargarExcepcion(LocalDate.of(2026, 11, 4), LocalTime.of(21, 45), LocalTime.of(23, 45), true);

        assertThat(respuesta.aviso()).contains("ya pasó");
    }

    @Test
    void bloquearTiempoDentroDeLaVentanaNoAvisaNada() {
        assertThat(cargarExcepcion(LocalDate.of(2026, 11, 5), LocalTime.of(0, 4), LocalTime.of(1, 4), false).aviso()).isNull();
    }
}

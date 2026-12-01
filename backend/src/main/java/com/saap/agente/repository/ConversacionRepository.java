package com.saap.agente.repository;

import com.saap.agente.model.ConversacionAgente;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface ConversacionRepository extends MongoRepository<ConversacionAgente, String> {

    // La conversacion mas reciente del usuario con ese tipo de agente.
    Optional<ConversacionAgente> findFirstByUsuarioIdAndTipoAgenteOrderByFechaUltimoMensajeDesc(Integer usuarioId, String tipoAgente);

    List<ConversacionAgente> findByUsuarioId(Integer usuarioId);
}

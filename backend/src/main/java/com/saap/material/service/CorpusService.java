package com.saap.material.service;

import com.saap.material.dto.CorpusResponse;
import com.saap.material.model.EstadoIndexado;
import com.saap.material.rag.AlmacenVectorial;
import com.saap.material.repository.MaterialRepository;
import org.springframework.stereotype.Service;

// Resumen del corpus de conocimiento del usuario autenticado: los materiales en el corpus se cuentan
// en MongoDB (estado EN_CORPUS) y los fragmentos en la base vectorial (Qdrant).
@Service
public class CorpusService {

    private final MaterialRepository materialRepository;
    private final AlmacenVectorial almacenVectorial;

    public CorpusService(MaterialRepository materialRepository, AlmacenVectorial almacenVectorial) {
        this.materialRepository = materialRepository;
        this.almacenVectorial = almacenVectorial;
    }

    // Lanza CorpusNoDisponibleException si Qdrant no responde.
    public CorpusResponse resumen(Integer usuarioId) {
        long materiales = materialRepository.findByUsuarioIdOrderByFechaCargaDesc(usuarioId).stream()
            .filter(m -> m.getIndexado() == EstadoIndexado.EN_CORPUS)
            .count();
        return new CorpusResponse(materiales, almacenVectorial.contarDeUsuario(usuarioId));
    }
}

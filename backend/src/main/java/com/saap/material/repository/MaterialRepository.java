package com.saap.material.repository;

import com.saap.material.model.Material;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface MaterialRepository extends MongoRepository<Material, String> {

    // Todos los materiales del usuario, los mas nuevos primero.
    List<Material> findByUsuarioIdOrderByFechaCargaDesc(Integer usuarioId);

    List<Material> findByUsuarioIdAndMateriaIdOrderByFechaCargaDesc(Integer usuarioId, Integer materiaId);

    List<Material> findByUsuarioIdAndMateriaIdAndUnidadId(Integer usuarioId, Integer materiaId, Integer unidadId);

    // Filtra por usuario: un material de otro estudiante "no existe".
    Optional<Material> findByIdAndUsuarioId(String id, Integer usuarioId);
}

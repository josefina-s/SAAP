package com.saap.academico.repository;

import com.saap.academico.model.Materia;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MateriaRepository extends JpaRepository<Materia, Integer> {

    List<Materia> findByUsuarioIdAndArchivada(Integer usuarioId, boolean archivada);

    List<Materia> findByUsuarioId(Integer usuarioId);

    Optional<Materia> findByIdAndUsuarioId(Integer id, Integer usuarioId);
}

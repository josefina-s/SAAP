package com.saap.academico.excepcion;

// Se lanza tanto si la materia no existe como si existe pero es de otro
// usuario: el mensaje no distingue los dos casos a proposito, para no
// revelar la existencia de datos de otro estudiante (ver CLAUDE.md).
public class MateriaNoEncontradaException extends RuntimeException {

    public MateriaNoEncontradaException(Integer id) {
        super("No se encontro la materia " + id);
    }
}

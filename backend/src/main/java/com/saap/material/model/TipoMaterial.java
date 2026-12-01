package com.saap.material.model;

// Tipos de material de estudio (ver docs/04-modelo-mongodb.md). Los videos y los
// enlaces se guardan igual (una URL); el video puede ademas indicar su duracion.
public enum TipoMaterial {
    ARCHIVO,
    VIDEO,
    ENLACE
}

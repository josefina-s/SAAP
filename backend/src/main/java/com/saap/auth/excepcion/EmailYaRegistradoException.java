package com.saap.auth.excepcion;

// CU-01, excepcion E1: el correo ya tiene una cuenta.
public class EmailYaRegistradoException extends RuntimeException {

    public EmailYaRegistradoException(String email) {
        super("Ya existe una cuenta registrada con el correo " + email);
    }
}

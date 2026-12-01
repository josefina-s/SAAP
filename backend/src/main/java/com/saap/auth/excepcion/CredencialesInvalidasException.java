package com.saap.auth.excepcion;

// CU-01, excepcion E2: mensaje generico a proposito, sin indicar si fallo
// el correo o la contraseña.
public class CredencialesInvalidasException extends RuntimeException {

    public CredencialesInvalidasException() {
        super("El correo o la contraseña son incorrectos");
    }
}

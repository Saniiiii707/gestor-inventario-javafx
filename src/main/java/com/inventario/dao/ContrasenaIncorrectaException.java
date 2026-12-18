package com.inventario.dao;

// La contraseña que se pidió con la sesión abierta ("Cambiar mi contraseña", "Doble factor") no es
// correcta. Cuenta como intento fallido: cuentaBloqueada indica que con él (o antes) la cuenta
// quedó bloqueada, y entonces hay que cerrar la sesión.
public class ContrasenaIncorrectaException extends RuntimeException {

    public static final String MENSAJE_BLOQUEO =
            "Demasiados intentos con la contraseña equivocada. Por seguridad se cerró la sesión.";

    private final boolean cuentaBloqueada;

    public ContrasenaIncorrectaException(boolean cuentaBloqueada) {
        super(cuentaBloqueada ? MENSAJE_BLOQUEO : "La contraseña actual no es correcta.");
        this.cuentaBloqueada = cuentaBloqueada;
    }

    public boolean isCuentaBloqueada() {
        return cuentaBloqueada;
    }
}

package com.inventario.dao;

// El código de la app de autenticación es correcto pero ya se usó (RFC 6238 §5.2: no se acepta
// dos veces). Excepción propia para poder explicarlo sin dar pistas cuando el código es
// simplemente equivocado (en ese caso el mensaje sigue siendo el genérico).
public class CodigoYaUsadoException extends RuntimeException {
    public CodigoYaUsadoException() {
        super("Ese código ya se usó. Espera el siguiente en tu teléfono.");
    }
}

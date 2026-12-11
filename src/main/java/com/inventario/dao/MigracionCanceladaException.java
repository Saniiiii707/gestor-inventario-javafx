package com.inventario.dao;

// La migración de la base no se pudo hacer sin perder o inventar datos (o sin la copia previa).
// Se lanza antes de escribir o después del rollback: los datos quedaron como estaban.
// El mensaje es para el usuario.
public class MigracionCanceladaException extends RuntimeException {
    public MigracionCanceladaException(String mensaje) {
        super(mensaje);
    }

    public MigracionCanceladaException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}

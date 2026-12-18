package com.inventario.dao;

import java.sql.Connection;
import java.sql.SQLException;

// Ejecuta un trabajo en una sola transacción: commit si todo sale bien, rollback ante cualquier
// error. Así un cambio y su auditoría se guardan juntos o no se guarda ninguno (paso 5).
final class Transaccion {

    @FunctionalInterface
    interface Trabajo<T> {
        T hacer(Connection conn) throws SQLException;
    }

    private Transaccion() { }

    // Las RuntimeException (por ejemplo, IllegalStateException con un mensaje para el usuario)
    // salen tal cual; una SQLException sale envuelta con mensajeError.
    static <T> T ejecutarYDevolver(String mensajeError, Trabajo<T> trabajo) {
        try (Connection conn = Database.getConnection()) {
            conn.setAutoCommit(false);
            try {
                T resultado = trabajo.hacer(conn);
                conn.commit();
                return resultado;
            } catch (SQLException | RuntimeException e) {
                // Si el rollback también falla, no se pierde el error original. No se llama a
                // setAutoCommit(true): haría COMMIT de lo pendiente. Al cerrarse la conexión,
                // SQLite deshace la transacción.
                try {
                    conn.rollback();
                } catch (SQLException errorRollback) {
                    e.addSuppressed(errorRollback);
                }
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException(mensajeError, e);
        }
    }

    // Nombre distinto (y no una sobrecarga) para que una lambda corta no sea ambigua
    static void ejecutar(String mensajeError, TrabajoSinResultado trabajo) {
        ejecutarYDevolver(mensajeError, conn -> {
            trabajo.hacer(conn);
            return null;
        });
    }

    @FunctionalInterface
    interface TrabajoSinResultado {
        void hacer(Connection conn) throws SQLException;
    }
}

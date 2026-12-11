package com.inventario.dao;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

// Cada prueba arranca con una base nueva y vacía en una carpeta temporal que JUnit borra al final.
// Nunca toca la base real del usuario.
abstract class BaseTemporal {

    @TempDir
    Path carpeta;

    @BeforeEach
    void crearBase() {
        Database.configurar(carpeta.resolve("prueba.db"));
        Database.inicializar(carpeta.resolve("antes-precio-enteros.db"));
    }

    // Lee un único número con SQL directo, para comprobar el estado real de la base
    static int numero(String sql, Object... parametros) {
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < parametros.length; i++) {
                ps.setObject(i + 1, parametros[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    static String texto(String sql, Object... parametros) {
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < parametros.length; i++) {
                ps.setObject(i + 1, parametros[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }
}

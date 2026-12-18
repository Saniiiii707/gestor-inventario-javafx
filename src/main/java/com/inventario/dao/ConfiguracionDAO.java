package com.inventario.dao;

import com.inventario.modelo.Parametros;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

// Parámetros de seguridad: una sola fila (id = 1) que Database.inicializar crea con los
// valores por defecto. El permiso para cambiarlos se comprueba en el controlador.
public class ConfiguracionDAO {

    public Parametros leer() {
        String sql = """
            SELECT largo_minimo, exigir_mayuscula, exigir_minuscula, exigir_numero, exigir_simbolo,
                   minutos_inactividad
            FROM configuracion WHERE id = 1
            """;
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            if (!rs.next()) {
                // Database.inicializar siempre la crea: si falta, alguien la borró por fuera
                throw new IllegalStateException("Falta la fila de parámetros en la base de datos.");
            }
            return new Parametros(
                    rs.getInt("largo_minimo"),
                    rs.getInt("exigir_mayuscula") == 1,
                    rs.getInt("exigir_minuscula") == 1,
                    rs.getInt("exigir_numero") == 1,
                    rs.getInt("exigir_simbolo") == 1,
                    rs.getInt("minutos_inactividad"));
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer los parámetros", e);
        }
    }

    public void guardar(Parametros p) {
        String sql = """
            UPDATE configuracion SET largo_minimo = ?, exigir_mayuscula = ?, exigir_minuscula = ?,
                   exigir_numero = ?, exigir_simbolo = ?, minutos_inactividad = ?
            WHERE id = 1
            """;
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, p.largoMinimo());
            ps.setInt(2, p.exigirMayuscula() ? 1 : 0);
            ps.setInt(3, p.exigirMinuscula() ? 1 : 0);
            ps.setInt(4, p.exigirNumero() ? 1 : 0);
            ps.setInt(5, p.exigirSimbolo() ? 1 : 0);
            ps.setInt(6, p.minutosInactividad());
            if (ps.executeUpdate() == 0) {
                throw new IllegalStateException("Falta la fila de parámetros en la base de datos.");
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al guardar los parámetros", e);
        }
    }
}

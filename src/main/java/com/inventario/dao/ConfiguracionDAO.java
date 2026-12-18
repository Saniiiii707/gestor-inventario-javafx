package com.inventario.dao;

import com.inventario.modelo.AccionAuditada;
import com.inventario.modelo.Parametros;
import com.inventario.modelo.Rotacion;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

// Parámetros de seguridad: una sola fila (id = 1) que Database.inicializar crea con los
// valores por defecto. El permiso para cambiarlos se comprueba en el controlador.
public class ConfiguracionDAO {

    private static final String LEER = """
        SELECT largo_minimo, exigir_mayuscula, exigir_minuscula, exigir_numero, exigir_simbolo,
               minutos_inactividad, rotacion
        FROM configuracion WHERE id = 1
        """;

    public Parametros leer() {
        try (Connection conn = Database.getConnection()) {
            return leer(conn);
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer los parámetros", e);
        }
    }

    private static Parametros leer(Connection conn) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(LEER);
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
                    rs.getInt("minutos_inactividad"),
                    Rotacion.valueOf(rs.getString("rotacion")));
        }
    }

    // Guarda y audita solo los campos que cambiaron, en la misma transacción
    public void guardar(Parametros p, int actorId) {
        Transaccion.ejecutar("Error al guardar los parámetros", conn -> {
            String sql = """
                UPDATE configuracion SET largo_minimo = ?, exigir_mayuscula = ?, exigir_minuscula = ?,
                       exigir_numero = ?, exigir_simbolo = ?, minutos_inactividad = ?, rotacion = ?
                WHERE id = 1
                """;
            Parametros antes = leer(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, p.largoMinimo());
                ps.setInt(2, p.exigirMayuscula() ? 1 : 0);
                ps.setInt(3, p.exigirMinuscula() ? 1 : 0);
                ps.setInt(4, p.exigirNumero() ? 1 : 0);
                ps.setInt(5, p.exigirSimbolo() ? 1 : 0);
                ps.setInt(6, p.minutosInactividad());
                ps.setString(7, p.rotacion().name());
                ps.executeUpdate();
            }
            Cambios cambios = new Cambios()
                    .campo("largo mínimo", antes.largoMinimo(), p.largoMinimo())
                    .campo("exigir mayúscula", siNo(antes.exigirMayuscula()), siNo(p.exigirMayuscula()))
                    .campo("exigir minúscula", siNo(antes.exigirMinuscula()), siNo(p.exigirMinuscula()))
                    .campo("exigir número", siNo(antes.exigirNumero()), siNo(p.exigirNumero()))
                    .campo("exigir símbolo", siNo(antes.exigirSimbolo()), siNo(p.exigirSimbolo()))
                    .campo("minutos de inactividad", antes.minutosInactividad(), p.minutosInactividad())
                    .campo("rotación", antes.rotacion().name(), p.rotacion().name());
            if (cambios.hayCambios()) {
                AuditoriaDAO.registrar(conn, actorId, AccionAuditada.PARAMETROS_CAMBIADOS,
                        null, null, cambios);
            }
        });
    }

    private static String siNo(boolean valor) {
        return valor ? "sí" : "no";
    }
}

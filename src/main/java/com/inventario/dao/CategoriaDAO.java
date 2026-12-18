package com.inventario.dao;
import com.inventario.modelo.AccionAuditada;
import com.inventario.modelo.Categoria;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import com.inventario.util.Validaciones;

public class CategoriaDAO {

    // CREATE (con su auditoría, en la misma transacción)
    public void insertar(Categoria c, int actorId) {
        Transaccion.ejecutar("Error al insertar la categoría", conn -> {
            String sql = "INSERT INTO categorias (nombre, nombre_normalizado) VALUES (?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, c.getNombre());
                ps.setString(2, Validaciones.normalizarNombre(c.getNombre()));
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) {
                        c.setId(rs.getInt(1));
                    }
                }
            }
            AuditoriaDAO.registrar(conn, actorId, AccionAuditada.CATEGORIA_CREADA,
                    AuditoriaDAO.ENTIDAD_CATEGORIA, c.getId(), new Cambios().nuevo("nombre", c.getNombre()));
        });
    }

    // READ (todas)
    public List<Categoria> listar() {
        String sql = "SELECT id, nombre FROM categorias ORDER BY nombre_normalizado";
        List<Categoria> categorias = new ArrayList<>();
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                categorias.add(new Categoria(rs.getInt("id"), rs.getString("nombre")));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al listar las categorías", e);
        }
        return categorias;
    }

    // Nombre actual, o null si la categoría ya no existe
    private static String leerNombre(Connection conn, int id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT nombre FROM categorias WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString("nombre") : null;
            }
        }
    }

    // UPDATE (se audita solo si el nombre cambió)
    public void actualizar(Categoria c, int actorId) {
        Transaccion.ejecutar("Error al actualizar la categoría", conn -> {
            String sql = "UPDATE categorias SET nombre = ?, nombre_normalizado = ? WHERE id = ?";
            String antes = leerNombre(conn, c.getId());
            if (antes == null) {
                return;   // ya no existe: no hay nada que actualizar
            }
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, c.getNombre());
                ps.setString(2, Validaciones.normalizarNombre(c.getNombre()));
                ps.setInt(3, c.getId());
                ps.executeUpdate();
            }
            Cambios cambios = new Cambios().campo("nombre", antes, c.getNombre());
            if (cambios.hayCambios()) {
                AuditoriaDAO.registrar(conn, actorId, AccionAuditada.CATEGORIA_EDITADA,
                        AuditoriaDAO.ENTIDAD_CATEGORIA, c.getId(), cambios);
            }
        });
    }

    // DELETE (si tiene productos, la clave foránea lo impide y no queda auditoría)
    public void eliminar(int id, int actorId) {
        Transaccion.ejecutar("Error al eliminar la categoría", conn -> {
            String sql = "DELETE FROM categorias WHERE id = ?";
            String antes = leerNombre(conn, id);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, id);
                if (ps.executeUpdate() == 0) {
                    return;
                }
            }
            AuditoriaDAO.registrarBaja(conn, actorId, AccionAuditada.CATEGORIA_ELIMINADA,
                    AuditoriaDAO.ENTIDAD_CATEGORIA, id, antes, new Cambios().anterior("nombre", antes));
        });
    }
}

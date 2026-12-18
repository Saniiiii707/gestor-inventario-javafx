package com.inventario.dao;

import com.inventario.modelo.AccionAuditada;
import com.inventario.modelo.Proveedor;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import com.inventario.util.Validaciones;

public class ProveedorDAO {

    public void insertar(Proveedor p, int actorId) {
        Transaccion.ejecutar("Error al insertar el proveedor", conn -> {
            String sql = "INSERT INTO proveedores (nombre, telefono, nombre_normalizado) VALUES (?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, p.getNombre());
                ps.setString(2, p.getTelefono());
                ps.setString(3, Validaciones.normalizarNombre(p.getNombre()));
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) {
                        p.setId(rs.getInt(1));
                    }
                }
            }
            AuditoriaDAO.registrar(conn, actorId, AccionAuditada.PROVEEDOR_CREADO,
                    AuditoriaDAO.ENTIDAD_PROVEEDOR, p.getId(),
                    new Cambios().nuevo("nombre", p.getNombre()).nuevo("teléfono", p.getTelefono()));
        });
    }

    public List<Proveedor> listar() {
        String sql = "SELECT id, nombre, telefono FROM proveedores ORDER BY nombre_normalizado";
        List<Proveedor> proveedores = new ArrayList<>();
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                proveedores.add(new Proveedor(
                    rs.getInt("id"),
                    rs.getString("nombre"),
                    rs.getString("telefono")));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al listar los proveedores", e);
        }
        return proveedores;
    }

    private record Datos(String nombre, String telefono) { }

    // Nombre y teléfono actuales, o null si el proveedor ya no existe
    private static Datos leer(Connection conn, int id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT nombre, telefono FROM proveedores WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Datos(rs.getString("nombre"), rs.getString("telefono")) : null;
            }
        }
    }

    public void actualizar(Proveedor p, int actorId) {
        Transaccion.ejecutar("Error al actualizar el proveedor", conn -> {
            String sql = "UPDATE proveedores SET nombre = ?, telefono = ?, nombre_normalizado = ? WHERE id = ?";
            Datos antes = leer(conn, p.getId());
            if (antes == null) {
                return;   // ya no existe: no hay nada que actualizar
            }
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, p.getNombre());
                ps.setString(2, p.getTelefono());
                ps.setString(3, Validaciones.normalizarNombre(p.getNombre()));
                ps.setInt(4, p.getId());
                ps.executeUpdate();
            }
            Cambios cambios = new Cambios()
                    .campo("nombre", antes.nombre(), p.getNombre())
                    .campo("teléfono", antes.telefono(), p.getTelefono());
            if (cambios.hayCambios()) {
                AuditoriaDAO.registrar(conn, actorId, AccionAuditada.PROVEEDOR_EDITADO,
                        AuditoriaDAO.ENTIDAD_PROVEEDOR, p.getId(), cambios);
            }
        });
    }

    // Si tiene productos, la clave foránea lo impide y no queda auditoría
    public void eliminar(int id, int actorId) {
        Transaccion.ejecutar("Error al eliminar el proveedor", conn -> {
            String sql = "DELETE FROM proveedores WHERE id = ?";
            Datos antes = leer(conn, id);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, id);
                if (ps.executeUpdate() == 0 || antes == null) {
                    return;
                }
            }
            AuditoriaDAO.registrarBaja(conn, actorId, AccionAuditada.PROVEEDOR_ELIMINADO,
                    AuditoriaDAO.ENTIDAD_PROVEEDOR, id, antes.nombre(),
                    new Cambios().anterior("nombre", antes.nombre()).anterior("teléfono", antes.telefono()));
        });
    }
}

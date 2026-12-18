package com.inventario.dao;

import com.inventario.modelo.AccionAuditada;
import com.inventario.modelo.Producto;
import com.inventario.util.Moneda;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

public class ProductoDAO {

    public void insertar(Producto p, int actorId) {
        Transaccion.ejecutar("Error al insertar el producto", conn -> {
            String sql = """
                INSERT INTO productos (nombre, precio, stock_minimo, categoria_id, proveedor_id)
                VALUES (?, ?, ?, ?, ?)
                """;
            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, p.getNombre());
                ps.setLong(2, p.getPrecio());
                ps.setInt(3, p.getStockMinimo());
                ps.setInt(4, p.getCategoriaId());
                asignarProveedor(ps, 5, p.getProveedorId());
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) {
                        p.setId(rs.getInt(1));
                    }
                }
            }
            AuditoriaDAO.registrar(conn, actorId, AccionAuditada.PRODUCTO_CREADO,
                    AuditoriaDAO.ENTIDAD_PRODUCTO, p.getId(), new Cambios()
                            .nuevo("nombre", p.getNombre())
                            .nuevo("precio", Moneda.formatear(p.getPrecio()))
                            .nuevo("stock mínimo", p.getStockMinimo())
                            .nuevo("categoría", nombreCategoria(conn, p.getCategoriaId()))
                            .nuevo("proveedor", nombreProveedor(conn, p.getProveedorId())));
        });
    }

    public List<Producto> listar() {
        String sql = """
            SELECT p.id, p.nombre, p.precio, p.stock_actual, p.stock_minimo,
                   p.categoria_id, c.nombre AS categoria,
                   p.proveedor_id, pr.nombre AS proveedor
            FROM productos p
            JOIN categorias c ON c.id = p.categoria_id
            LEFT JOIN proveedores pr ON pr.id = p.proveedor_id
            ORDER BY p.nombre
            """;
        List<Producto> productos = new ArrayList<>();
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                int proveedorLeido = rs.getInt("proveedor_id");
                Integer proveedorId = rs.wasNull() ? null : Integer.valueOf(proveedorLeido);

                productos.add(new Producto(
                    rs.getInt("id"),
                    rs.getString("nombre"),
                    rs.getLong("precio"),
                    rs.getInt("stock_actual"),
                    rs.getInt("stock_minimo"),
                    rs.getInt("categoria_id"),
                    rs.getString("categoria"),
                    proveedorId,
                    rs.getString("proveedor")));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al listar los productos", e);
        }
        return productos;
    }

    // Lo que se audita de un producto, leído dentro de la transacción
    private record Datos(String nombre, long precio, int stockActual, int stockMinimo,
                         String categoria, String proveedor) { }

    private static Datos leer(Connection conn, int id) throws SQLException {
        String sql = """
            SELECT p.nombre, p.precio, p.stock_actual, p.stock_minimo, c.nombre AS categoria,
                   pr.nombre AS proveedor
            FROM productos p
            JOIN categorias c ON c.id = p.categoria_id
            LEFT JOIN proveedores pr ON pr.id = p.proveedor_id
            WHERE p.id = ?
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                String proveedor = rs.getString("proveedor");
                return new Datos(rs.getString("nombre"), rs.getLong("precio"), rs.getInt("stock_actual"),
                        rs.getInt("stock_minimo"), rs.getString("categoria"),
                        proveedor == null ? SIN_PROVEEDOR : proveedor);
            }
        }
    }

    private static final String SIN_PROVEEDOR = "(sin proveedor)";

    private static String nombreCategoria(Connection conn, int id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT nombre FROM categorias WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString("nombre") : "(id " + id + ")";
            }
        }
    }

    private static String nombreProveedor(Connection conn, Integer id) throws SQLException {
        if (id == null) {
            return SIN_PROVEEDOR;
        }
        try (PreparedStatement ps = conn.prepareStatement("SELECT nombre FROM proveedores WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString("nombre") : "(id " + id + ")";
            }
        }
    }

    // Un cambio de precio queda en una fila propia (PRECIO_CAMBIADO), para poder filtrarlo;
    // el resto de los campos que cambiaron, en PRODUCTO_EDITADO
    public void actualizar(Producto p, int actorId) {
        Transaccion.ejecutar("Error al actualizar el producto", conn -> {
            String sql = """
                UPDATE productos
                SET nombre = ?, precio = ?, stock_minimo = ?, categoria_id = ?, proveedor_id = ?
                WHERE id = ?
                """;
            Datos antes = leer(conn, p.getId());
            if (antes == null) {
                return;   // ya no existe: no hay nada que actualizar
            }
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, p.getNombre());
                ps.setLong(2, p.getPrecio());
                ps.setInt(3, p.getStockMinimo());
                ps.setInt(4, p.getCategoriaId());
                asignarProveedor(ps, 5, p.getProveedorId());
                ps.setInt(6, p.getId());
                ps.executeUpdate();
            }
            Cambios precio = new Cambios().campo("precio",
                    Moneda.formatear(antes.precio()), Moneda.formatear(p.getPrecio()));
            if (precio.hayCambios()) {
                AuditoriaDAO.registrar(conn, actorId, AccionAuditada.PRECIO_CAMBIADO,
                        AuditoriaDAO.ENTIDAD_PRODUCTO, p.getId(), precio);
            }
            Cambios resto = new Cambios()
                    .campo("nombre", antes.nombre(), p.getNombre())
                    .campo("stock mínimo", antes.stockMinimo(), p.getStockMinimo())
                    .campo("categoría", antes.categoria(), nombreCategoria(conn, p.getCategoriaId()))
                    .campo("proveedor", antes.proveedor(), nombreProveedor(conn, p.getProveedorId()));
            if (resto.hayCambios()) {
                AuditoriaDAO.registrar(conn, actorId, AccionAuditada.PRODUCTO_EDITADO,
                        AuditoriaDAO.ENTIDAD_PRODUCTO, p.getId(), resto);
            }
        });
    }

    // Si tiene movimientos, la clave foránea lo impide y no queda auditoría
    public void eliminar(int id, int actorId) {
        Transaccion.ejecutar("Error al eliminar el producto", conn -> {
            String sql = "DELETE FROM productos WHERE id = ?";
            Datos antes = leer(conn, id);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, id);
                if (ps.executeUpdate() == 0 || antes == null) {
                    return;
                }
            }
            AuditoriaDAO.registrarBaja(conn, actorId, AccionAuditada.PRODUCTO_ELIMINADO,
                    AuditoriaDAO.ENTIDAD_PRODUCTO, id, antes.nombre(), new Cambios()
                            .anterior("nombre", antes.nombre())
                            .anterior("precio", Moneda.formatear(antes.precio()))
                            .anterior("stock", antes.stockActual())
                            .anterior("stock mínimo", antes.stockMinimo())
                            .anterior("categoría", antes.categoria())
                            .anterior("proveedor", antes.proveedor()));
        });
    }

    // Guarda un NULL de verdad cuando el producto no tiene proveedor
    private static void asignarProveedor(PreparedStatement ps, int posicion, Integer proveedorId)
            throws SQLException {
        if (proveedorId == null) {
            ps.setNull(posicion, Types.INTEGER);
        } else {
            ps.setInt(posicion, proveedorId);
        }
    }
}

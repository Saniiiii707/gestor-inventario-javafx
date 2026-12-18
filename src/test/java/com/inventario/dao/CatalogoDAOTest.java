package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.modelo.Categoria;
import com.inventario.modelo.Producto;
import com.inventario.modelo.Proveedor;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;

class CatalogoDAOTest extends BaseTemporal {

    private final CategoriaDAO categorias = new CategoriaDAO();
    private final ProveedorDAO proveedores = new ProveedorDAO();

    // nombre_normalizado tiene índice único: "Café" y "  CAFE " son la misma categoría
    @Test
    void categoriaRepetidaConOtrasMayusculasOTildes() {
        categorias.insertar(new Categoria("Café"), 1);
        RuntimeException e = assertThrows(RuntimeException.class, () -> categorias.insertar(new Categoria("  CAFE "), 1));
        assertTrue(e.getCause().getMessage().contains("UNIQUE"));
    }

    @Test
    void proveedorRepetidoConOtrasMayusculasOTildes() {
        proveedores.insertar(new Proveedor("Distribuidora Asunción", null), 1);
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> proveedores.insertar(new Proveedor("distribuidora asuncion", "0981 123 456"), 1));
        assertTrue(e.getCause().getMessage().contains("UNIQUE"));
    }

    @Test
    void listarOrdenaSinImportarTildes() {
        categorias.insertar(new Categoria("Limpieza"), 1);
        categorias.insertar(new Categoria("Ácidos"), 1);
        categorias.insertar(new Categoria("bebidas"), 1);
        assertEquals("Ácidos", categorias.listar().get(0).getNombre());
    }

    // Una categoría con productos no se puede borrar (clave foránea)
    @Test
    void noSeBorraUnaCategoriaEnUso() {
        Categoria c = new Categoria("Bebidas");
        categorias.insertar(c, 1);
        new ProductoDAO().insertar(new Producto("Agua", 5000, 2, c.getId(), null), 1);
        RuntimeException e = assertThrows(RuntimeException.class, () -> categorias.eliminar(c.getId(), 1));
        assertTrue(e.getCause().getMessage().contains("FOREIGN KEY"));
    }

    @Test
    void productoSinProveedorGuardaNull() {
        Categoria c = new Categoria("Bebidas");
        categorias.insertar(c, 1);
        Producto p = new Producto("Agua", 5000, 2, c.getId(), null);
        new ProductoDAO().insertar(p, 1);
        assertEquals(1, numero("SELECT proveedor_id IS NULL FROM productos WHERE id = ?", p.getId()));
    }

    // Más que el máximo de un int: con getInt se cortaría (o, desde sqlite-jdbc 3.55, fallaría)
    @Test
    void precioGrandeSeGuardaYSeLeeConGetLong() {
        Categoria c = new Categoria("Vehículos");
        categorias.insertar(c, 1);
        long precio = 3_000_000_000L;
        Producto p = new Producto("Camioneta", precio, 1, c.getId(), null);
        ProductoDAO dao = new ProductoDAO();
        dao.insertar(p, 1);
        assertEquals(precio, dao.listar().get(0).getPrecio());

        p.setPrecio(Producto.MAX_PRECIO);
        dao.actualizar(p, 1);
        assertEquals(Producto.MAX_PRECIO, dao.listar().get(0).getPrecio());
        assertEquals("integer", texto("SELECT typeof(precio) FROM productos WHERE id = ?", p.getId()));
    }

    // Aunque alguien edite la base por fuera, la columna no acepta decimales
    @Test
    void laBaseRechazaUnPrecioConDecimales() {
        Categoria c = new Categoria("Bebidas");
        categorias.insertar(c, 1);
        SQLException e = assertThrows(SQLException.class, () -> {
            try (Connection conn = Database.getConnection();
                 PreparedStatement ps = conn.prepareStatement(
                         "INSERT INTO productos (nombre, precio, categoria_id) VALUES ('Agua', 12.5, ?)")) {
                ps.setInt(1, c.getId());
                ps.executeUpdate();
            }
        });
        assertTrue(e.getMessage().contains("CHECK"));
    }
}

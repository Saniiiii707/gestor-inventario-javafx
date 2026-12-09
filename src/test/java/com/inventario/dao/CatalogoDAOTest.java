package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.modelo.Categoria;
import com.inventario.modelo.Producto;
import com.inventario.modelo.Proveedor;
import org.junit.jupiter.api.Test;

class CatalogoDAOTest extends BaseTemporal {

    private final CategoriaDAO categorias = new CategoriaDAO();
    private final ProveedorDAO proveedores = new ProveedorDAO();

    // nombre_normalizado tiene índice único: "Café" y "  CAFE " son la misma categoría
    @Test
    void categoriaRepetidaConOtrasMayusculasOTildes() {
        categorias.insertar(new Categoria("Café"));
        RuntimeException e = assertThrows(RuntimeException.class, () -> categorias.insertar(new Categoria("  CAFE ")));
        assertTrue(e.getCause().getMessage().contains("UNIQUE"));
    }

    @Test
    void proveedorRepetidoConOtrasMayusculasOTildes() {
        proveedores.insertar(new Proveedor("Distribuidora Asunción", null));
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> proveedores.insertar(new Proveedor("distribuidora asuncion", "0981 123 456")));
        assertTrue(e.getCause().getMessage().contains("UNIQUE"));
    }

    @Test
    void listarOrdenaSinImportarTildes() {
        categorias.insertar(new Categoria("Limpieza"));
        categorias.insertar(new Categoria("Ácidos"));
        categorias.insertar(new Categoria("bebidas"));
        assertEquals("Ácidos", categorias.listar().get(0).getNombre());
    }

    // Una categoría con productos no se puede borrar (clave foránea)
    @Test
    void noSeBorraUnaCategoriaEnUso() {
        Categoria c = new Categoria("Bebidas");
        categorias.insertar(c);
        new ProductoDAO().insertar(new Producto("Agua", 5000, 2, c.getId(), null));
        RuntimeException e = assertThrows(RuntimeException.class, () -> categorias.eliminar(c.getId()));
        assertTrue(e.getCause().getMessage().contains("FOREIGN KEY"));
    }

    @Test
    void productoSinProveedorGuardaNull() {
        Categoria c = new Categoria("Bebidas");
        categorias.insertar(c);
        Producto p = new Producto("Agua", 5000, 2, c.getId(), null);
        new ProductoDAO().insertar(p);
        assertEquals(1, numero("SELECT proveedor_id IS NULL FROM productos WHERE id = ?", p.getId()));
    }
}

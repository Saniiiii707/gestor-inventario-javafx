package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.inventario.modelo.Categoria;
import com.inventario.modelo.Movimiento;
import com.inventario.modelo.Producto;
import com.inventario.modelo.TipoMovimiento;
import java.sql.Connection;
import java.sql.SQLException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MovimientoDAOTest extends BaseTemporal {

    private static final int USUARIO = 1;   // el usuario provisorio que crea Database.inicializar

    private final MovimientoDAO dao = new MovimientoDAO();
    private int producto;

    @BeforeEach
    void crearProducto() {
        Categoria categoria = new Categoria("Bebidas");
        new CategoriaDAO().insertar(categoria, 1);
        Producto p = new Producto("Agua", 5000, 2, categoria.getId(), null);
        new ProductoDAO().insertar(p, 1);
        producto = p.getId();
    }

    private int stock() {
        return numero("SELECT stock_actual FROM productos WHERE id = ?", producto);
    }

    private int cantidadDeMovimientos() {
        return numero("SELECT COUNT(*) FROM movimientos");
    }

    private void entrada(int cantidad) {
        dao.registrar(new Movimiento(producto, USUARIO, TipoMovimiento.ENTRADA, cantidad, null));
    }

    // --- ENTRADA / SALIDA ---

    @Test
    void entradaSumaYGuardaElKardex() {
        entrada(10);
        assertEquals(10, stock());
        assertEquals(0, numero("SELECT stock_anterior FROM movimientos"));
        assertEquals(10, numero("SELECT stock_resultante FROM movimientos"));
    }

    @Test
    void salidaResta() {
        entrada(10);
        dao.registrar(new Movimiento(producto, USUARIO, TipoMovimiento.SALIDA, 4, null));
        assertEquals(6, stock());
    }

    @Test
    void salidaSinStockSuficienteNoCambiaNada() {
        entrada(3);
        assertThrows(IllegalStateException.class,
                () -> dao.registrar(new Movimiento(producto, USUARIO, TipoMovimiento.SALIDA, 4, null)));
        assertEquals(3, stock());
        assertEquals(1, cantidadDeMovimientos());
    }

    @Test
    void entradaNoPuedeSuperarElStockMaximo() {
        // Se lleva el stock casi al máximo con un ajuste (las entradas tienen tope por movimiento)
        dao.registrarAjuste(producto, USUARIO, Producto.MAX_STOCK - 1, 0, "Carga inicial");
        assertThrows(IllegalStateException.class, () -> entrada(2));
        assertEquals(Producto.MAX_STOCK - 1, stock());
    }

    @Test
    void registrarRechazaAjustes() {
        assertThrows(IllegalArgumentException.class,
                () -> dao.registrar(new Movimiento(producto, USUARIO, TipoMovimiento.AJUSTE, 2, "x")));
    }

    // --- AJUSTE ---

    @Test
    void ajusteGuardaLaDiferenciaConSigno() {
        entrada(10);
        dao.registrarAjuste(producto, USUARIO, 7, 10, "Rotura");
        assertEquals(7, stock());
        assertEquals(-3, numero("SELECT cantidad FROM movimientos WHERE tipo = 'AJUSTE'"));
        assertEquals(10, numero("SELECT stock_anterior FROM movimientos WHERE tipo = 'AJUSTE'"));
        assertEquals(7, numero("SELECT stock_resultante FROM movimientos WHERE tipo = 'AJUSTE'"));
    }

    @Test
    void ajusteAceptaContarCero() {
        entrada(5);
        dao.registrarAjuste(producto, USUARIO, 0, 5, "Vencidos");
        assertEquals(0, stock());
    }

    @Test
    void ajusteDetectaQueElStockCambio() {
        entrada(10);
        // La pantalla mostraba 8, pero en la base ya hay 10 (otro registró algo mientras tanto)
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> dao.registrarAjuste(producto, USUARIO, 7, 8, "Conteo"));
        assertEquals("El stock cambió desde que elegiste el producto (ahora es 10). Vuelve a elegirlo y a contar.",
                e.getMessage());
        assertEquals(10, stock());
    }

    @Test
    void ajusteSinDiferenciaSeRechaza() {
        entrada(10);
        assertThrows(IllegalStateException.class, () -> dao.registrarAjuste(producto, USUARIO, 10, 10, "Conteo"));
        assertEquals(1, cantidadDeMovimientos());
    }

    // El controlador ya lo impide, pero el DAO no debe confiar en eso
    @Test
    void ajusteNoAceptaStockNegativo() {
        entrada(10);
        assertThrows(IllegalArgumentException.class, () -> dao.registrarAjuste(producto, USUARIO, -1, 10, "Conteo"));
        assertEquals(10, stock());
        assertEquals(1, cantidadDeMovimientos());
    }

    // Control optimista: si otro cambió el stock entre la lectura y el UPDATE, no se pisa
    @Test
    void elUpdateDelAjusteNoPisaUnStockQueCambio() throws SQLException {
        entrada(10);
        try (Connection conn = Database.getConnection()) {
            // Se leyó 8, pero en la base ya hay 10
            IllegalStateException e = assertThrows(IllegalStateException.class,
                    () -> dao.actualizarStockAjuste(conn, producto, 7, 8));
            assertEquals("El stock cambió mientras se registraba el ajuste. Vuelve a intentarlo.", e.getMessage());
        }
        assertEquals(10, stock());
    }

    @Test
    void ajusteDeProductoInexistente() {
        assertThrows(IllegalStateException.class, () -> dao.registrarAjuste(9999, USUARIO, 5, 0, "Conteo"));
    }

    // El stock se actualiza ANTES de crear el movimiento: si la descripción falta, el rollback
    // tiene que deshacer el cambio de stock.
    @Test
    void ajusteSinDescripcionHaceRollback() {
        entrada(10);
        assertThrows(IllegalArgumentException.class, () -> dao.registrarAjuste(producto, USUARIO, 7, 10, " "));
        assertEquals(10, stock());
        assertEquals(1, cantidadDeMovimientos());
    }

    // --- El historial es la única fuente de verdad ---

    @Test
    void elStockSeReconstruyeDesdeElHistorial() {
        entrada(20);
        dao.registrar(new Movimiento(producto, USUARIO, TipoMovimiento.SALIDA, 5, null));
        dao.registrarAjuste(producto, USUARIO, 12, 15, "Merma");
        entrada(3);
        dao.registrarAjuste(producto, USUARIO, 18, 15, "Sobrante");

        int reconstruido = numero("""
                SELECT COALESCE(SUM(CASE tipo WHEN 'SALIDA' THEN -cantidad ELSE cantidad END), 0)
                FROM movimientos WHERE producto_id = ?
                """, producto);
        assertEquals(18, stock());
        assertEquals(stock(), reconstruido);
    }
}

package com.inventario.modelo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ModeloTest {

    @Nested
    class MovimientoTest {

        @ParameterizedTest
        @ValueSource(ints = {0, -1})
        void entradaYSalidaExigenCantidadPositiva(int cantidad) {
            assertThrows(IllegalArgumentException.class,
                    () -> new Movimiento(1, 1, TipoMovimiento.ENTRADA, cantidad, null));
            assertThrows(IllegalArgumentException.class,
                    () -> new Movimiento(1, 1, TipoMovimiento.SALIDA, cantidad, null));
        }

        @Test
        void cantidadMaximaPorMovimiento() {
            new Movimiento(1, 1, TipoMovimiento.ENTRADA, Movimiento.MAX_CANTIDAD, null);
            assertThrows(IllegalArgumentException.class,
                    () -> new Movimiento(1, 1, TipoMovimiento.ENTRADA, Movimiento.MAX_CANTIDAD + 1, null));
        }

        @Test
        void ajustePuedeSerNegativoPeroNoCero() {
            Movimiento ajuste = new Movimiento(1, 1, TipoMovimiento.AJUSTE, -3, "Rotura");
            assertEquals(-3, ajuste.getCantidad());
            assertThrows(IllegalArgumentException.class,
                    () -> new Movimiento(1, 1, TipoMovimiento.AJUSTE, 0, "Rotura"));
        }

        @Test
        void ajusteExigeDescripcion() {
            assertThrows(IllegalArgumentException.class,
                    () -> new Movimiento(1, 1, TipoMovimiento.AJUSTE, 2, "   "));
        }

        @Test
        void descripcionVaciaSeGuardaComoNullYSeRecorta() {
            assertNull(new Movimiento(1, 1, TipoMovimiento.ENTRADA, 5, "  ").getDescripcion());
            assertEquals("Compra", new Movimiento(1, 1, TipoMovimiento.ENTRADA, 5, "  Compra ").getDescripcion());
        }

        @Test
        void descripcionDeDoscientosCaracteresComoMaximo() {
            new Movimiento(1, 1, TipoMovimiento.ENTRADA, 5, "x".repeat(200));
            assertThrows(IllegalArgumentException.class,
                    () -> new Movimiento(1, 1, TipoMovimiento.ENTRADA, 5, "x".repeat(201)));
        }

        @Test
        void tipoObligatorio() {
            assertThrows(IllegalArgumentException.class, () -> new Movimiento(1, 1, null, 5, null));
        }
    }

    @Nested
    class ProductoTest {

        @ParameterizedTest
        @ValueSource(doubles = {-1, Double.NaN, Double.POSITIVE_INFINITY})
        void precioInvalido(double precio) {
            assertThrows(IllegalArgumentException.class, () -> new Producto("Arroz", precio, 5, 1, null));
        }

        @Test
        void stockMinimoNoNegativo() {
            assertThrows(IllegalArgumentException.class, () -> new Producto("Arroz", 100, -1, 1, null));
        }

        @Test
        void llegarAlMinimoYaEsStockBajo() {
            Producto p = new Producto("Arroz", 100, 5, 1, null);
            assertTrue(p.esStockBajo(5));
            assertTrue(p.esStockBajo(0));
            assertFalse(p.esStockBajo(6));
        }

        @Test
        void buscaPorNombreYCategoria() {
            Producto p = new Producto(1, "Café Molido", 100, 10, 5, 1, "Bebidas", null, null);
            assertTrue(p.coincideCon("cafe"));
            assertTrue(p.coincideCon("BEBIDA"));
            assertTrue(p.coincideCon("  "));
            assertFalse(p.coincideCon("arroz"));
        }
    }

    @Nested
    class ProveedorTest {

        @Test
        void telefonoOpcional() {
            assertNull(new Proveedor("Distribuidora", "").getTelefono());
            assertThrows(IllegalArgumentException.class, () -> new Proveedor("Distribuidora", "abc"));
        }
    }

    @Nested
    class UsuarioTest {

        private final Usuario admin = new Usuario(1, "admin", Rol.ADMIN, true);
        private final Usuario vendedor = new Usuario(2, "vendedor", Rol.VENDEDOR, true);

        @Test
        void permisosDelAdmin() {
            assertTrue(admin.puedeEditarCatalogo());
            assertTrue(admin.puedeGestionarUsuarios());
            assertTrue(admin.puedeHacerCopiasDeSeguridad());
            assertTrue(admin.puedeRegistrar(TipoMovimiento.AJUSTE));
        }

        // Mínimo privilegio: el vendedor solo registra entradas y salidas
        @Test
        void permisosDelVendedor() {
            assertFalse(vendedor.puedeEditarCatalogo());
            assertFalse(vendedor.puedeGestionarUsuarios());
            assertFalse(vendedor.puedeHacerCopiasDeSeguridad());
            assertFalse(vendedor.puedeRegistrar(TipoMovimiento.AJUSTE));
            assertTrue(vendedor.puedeRegistrar(TipoMovimiento.ENTRADA));
            assertTrue(vendedor.puedeRegistrar(TipoMovimiento.SALIDA));
        }

        @Test
        void rolObligatorio() {
            assertThrows(IllegalArgumentException.class, () -> new Usuario("juan", null));
        }
    }
}

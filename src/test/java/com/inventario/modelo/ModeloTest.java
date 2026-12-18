package com.inventario.modelo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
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
        @ValueSource(longs = {-1, Producto.MAX_PRECIO + 1, Long.MAX_VALUE})
        void precioInvalido(long precio) {
            assertThrows(IllegalArgumentException.class, () -> new Producto("Arroz", precio, 5, 1, null));
        }

        @ParameterizedTest
        @ValueSource(longs = {0, 1, Producto.MAX_PRECIO})
        void precioEnRango(long precio) {
            assertEquals(precio, new Producto("Arroz", precio, 5, 1, null).getPrecio());
        }

        @Test
        void valorStockEsPrecioPorStock() {
            assertEquals(125_000, new Producto(1, "Arroz", 12_500, 10, 5, 1, null, null, null).getValorStock());
            assertEquals(0, new Producto(1, "Arroz", 0, 10, 5, 1, null, null, null).getValorStock());
            // Los dos topes juntos todavía caben en un long
            assertEquals(5_000_000_000_000_000_000L, new Producto(1, "Arroz", Producto.MAX_PRECIO,
                    Producto.MAX_STOCK, 5, 1, null, null, null).getValorStock());
        }

        @Test
        void valorStockQueNoCabeFallaEnVezDeDarOtroNumero() {
            // Solo posible con datos editados fuera de la app (el constructor de lectura no valida)
            Producto p = new Producto(1, "Arroz", Long.MAX_VALUE, 2, 5, 1, null, null, null);
            assertThrows(ArithmeticException.class, p::getValorStock);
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
            assertTrue(admin.puedeCambiarParametros());
            assertTrue(admin.puedeExportar());
            assertTrue(admin.puedeRegistrar(TipoMovimiento.AJUSTE));
        }

        // Mínimo privilegio: el vendedor solo registra entradas y salidas
        @Test
        void permisosDelVendedor() {
            assertFalse(vendedor.puedeEditarCatalogo());
            assertFalse(vendedor.puedeGestionarUsuarios());
            assertFalse(vendedor.puedeHacerCopiasDeSeguridad());
            assertFalse(vendedor.puedeCambiarParametros());
            assertFalse(vendedor.puedeExportar());
            assertFalse(vendedor.puedeRegistrar(TipoMovimiento.AJUSTE));
            assertTrue(vendedor.puedeRegistrar(TipoMovimiento.ENTRADA));
            assertTrue(vendedor.puedeRegistrar(TipoMovimiento.SALIDA));
        }

        @Test
        void rolObligatorio() {
            assertThrows(IllegalArgumentException.class, () -> new Usuario("juan", null));
        }

        // La cuenta sirve hasta el día de vencimiento inclusive
        @Test
        void vencimiento() {
            LocalDate hoy = LocalDate.of(2026, 12, 18);
            assertFalse(vendedor.estaVencida(hoy));   // sin fecha: no vence
            vendedor.setVenceEl(hoy);
            assertFalse(vendedor.estaVencida(hoy));
            assertTrue(vendedor.estaVencida(hoy.plusDays(1)));
        }
    }

    @Nested
    class ParametrosTest {

        @Test
        void valoresPorDefectoSegunNist() {
            Parametros p = Parametros.porDefecto();
            assertEquals(15, p.largoMinimo());
            assertFalse(p.exigirMayuscula() || p.exigirMinuscula() || p.exigirNumero() || p.exigirSimbolo());
            assertEquals(15, p.minutosInactividad());
        }

        @ParameterizedTest
        @ValueSource(ints = {8, 64})
        void largoMinimoEnLosBordes(int largo) {
            assertEquals(largo, new Parametros(largo, false, false, false, false, 15).largoMinimo());
        }

        @ParameterizedTest
        @ValueSource(ints = {7, 65, 0, -1})
        void largoMinimoFueraDeRango(int largo) {
            assertThrows(IllegalArgumentException.class, () -> new Parametros(largo, false, false, false, false, 15));
        }

        @ParameterizedTest
        @ValueSource(ints = {1, 120})
        void minutosEnLosBordes(int minutos) {
            assertEquals(minutos, new Parametros(15, false, false, false, false, minutos).minutosInactividad());
        }

        @ParameterizedTest
        @ValueSource(ints = {0, 121, -5})
        void minutosFueraDeRango(int minutos) {
            assertThrows(IllegalArgumentException.class, () -> new Parametros(15, false, false, false, false, minutos));
        }

        @Test
        void describirPolitica() {
            assertEquals("Contraseña: al menos 15 caracteres. Mejor una frase larga que una palabra rara.",
                    Parametros.porDefecto().describirPolitica());
            assertEquals("Contraseña: al menos 10 caracteres, con una mayúscula, un número. "
                    + "Mejor una frase larga que una palabra rara.",
                    new Parametros(10, true, false, true, false, 15).describirPolitica());
        }
    }

    @Nested
    class RotacionTest {

        // Jueves 18/12/2026
        private final LocalDate hoy = LocalDate.of(2026, 12, 18);

        @Test
        void inicioDeCadaPeriodo() {
            assertEquals(hoy, Rotacion.DIARIA.inicioDelPeriodo(hoy));
            assertEquals(LocalDate.of(2026, 12, 14), Rotacion.SEMANAL.inicioDelPeriodo(hoy));   // lunes
            assertEquals(LocalDate.of(2026, 12, 1), Rotacion.MENSUAL.inicioDelPeriodo(hoy));
        }

        @Test
        void bordes() {
            LocalDate lunes = LocalDate.of(2026, 12, 14);
            assertEquals(lunes, Rotacion.SEMANAL.inicioDelPeriodo(lunes));
            assertEquals(lunes, Rotacion.SEMANAL.inicioDelPeriodo(LocalDate.of(2026, 12, 20)));   // domingo
            LocalDate primeroDeEnero = LocalDate.of(2027, 1, 1);
            assertEquals(primeroDeEnero, Rotacion.MENSUAL.inicioDelPeriodo(primeroDeEnero));
            assertEquals(LocalDate.of(2026, 12, 28), Rotacion.SEMANAL.inicioDelPeriodo(primeroDeEnero));
        }

        @Test
        void porDefectoEsMensualYEsObligatoria() {
            assertEquals(Rotacion.MENSUAL, Parametros.porDefecto().rotacion());
            assertThrows(IllegalArgumentException.class,
                    () -> new Parametros(15, false, false, false, false, 15, null));
        }
    }
}

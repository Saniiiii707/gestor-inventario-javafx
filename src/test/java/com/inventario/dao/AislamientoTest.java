package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.modelo.Categoria;
import com.inventario.modelo.Movimiento;
import com.inventario.modelo.Producto;
import com.inventario.modelo.Proveedor;
import com.inventario.modelo.Rol;
import com.inventario.modelo.TipoMovimiento;
import com.inventario.modelo.Usuario;
import com.inventario.util.Totp;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// Cada cambio toca solo su registro: se trabaja siempre con dos (dos cuentas, dos productos...) y se
// compara la fila completa del otro. Con uno solo, un WHERE equivocado que cambiara todos no se nota.
class AislamientoTest extends BaseTemporal {

    // Todas las columnas de las filas, también las que se agreguen después
    private static List<String> filas(String sql, int id) {
        try (Connection conn = Database.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            List<String> filas = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                int columnas = rs.getMetaData().getColumnCount();
                while (rs.next()) {
                    StringBuilder fila = new StringBuilder();
                    for (int i = 1; i <= columnas; i++) {
                        byte[] valor = rs.getBytes(i);
                        fila.append(rs.getMetaData().getColumnName(i)).append('=')
                                .append(valor == null ? "NULL" : java.util.HexFormat.of().formatHex(valor)).append(' ');
                    }
                    filas.add(fila.toString());
                }
            }
            return filas;
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void ejecutar(String sql, int id) {
        try (Connection conn = Database.getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            assertEquals(1, ps.executeUpdate());
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    // --- Cuentas: "ana" (ADMIN, id 1) es la que no debe cambiar ---

    @Nested
    class Cuentas {

        private static final int ANA = 1;
        private static final String CLAVE = "frase segura de prueba";
        private static final String TEMPORAL = "una frase restablecida";
        private static final Instant AHORA = Instant.parse("2026-12-18T15:00:10Z");

        private final UsuarioDAO usuarios = new UsuarioDAO();
        private final DobleFactorDAO dobleFactor = new DobleFactorDAO();

        private void crearAna() {
            usuarios.crearAdministradorInicial(new Usuario("ana", Rol.ADMIN), CLAVE);
        }

        private int crear(String nombre, Rol rol) {
            Usuario u = new Usuario(nombre, rol);
            usuarios.crear(u, CLAVE, ANA);
            return numero("SELECT id FROM usuarios WHERE username = ?", nombre);
        }

        private List<String> activarDobleFactor(int id) {
            byte[] clave = Totp.nuevaClave();
            return dobleFactor.activar(id, clave, Totp.codigo(clave, Totp.paso(AHORA)), AHORA).orElseThrow();
        }

        // La cuenta y sus códigos de recuperación
        private List<String> cuenta(int id) {
            List<String> todo = new ArrayList<>(filas("SELECT * FROM usuarios WHERE id = ?", id));
            todo.addAll(filas("SELECT * FROM codigos_recuperacion WHERE usuario_id = ? ORDER BY id", id));
            return todo;
        }

        @Test
        void entrarReiniciaSoloLosIntentosPropios() {
            crearAna();
            int vera = crear("vera", Rol.VENDEDOR);
            ejecutar("UPDATE usuarios SET intentos_fallidos = 2, fallos_seguidos = 2 WHERE id = ?", ANA);
            ejecutar("UPDATE usuarios SET intentos_fallidos = 3, fallos_seguidos = 3 WHERE id = ?", vera);
            List<String> antes = cuenta(ANA);

            assertTrue(usuarios.autenticar("vera", CLAVE).isPresent());

            assertEquals(0, numero("SELECT fallos_seguidos FROM usuarios WHERE id = ?", vera));
            assertEquals(antes, cuenta(ANA));
        }

        @Test
        void desactivarYReactivarTocanSoloEsaCuenta() {
            crearAna();
            int vera = crear("vera", Rol.VENDEDOR);
            int otro = crear("otro", Rol.VENDEDOR);
            List<String> ana = cuenta(ANA);
            List<String> antesOtro = cuenta(otro);

            usuarios.desactivar(vera, ANA);
            assertEquals(0, numero("SELECT activo FROM usuarios WHERE id = ?", vera));
            assertEquals(ana, cuenta(ANA));
            assertEquals(antesOtro, cuenta(otro));

            usuarios.desactivar(otro, ANA);
            usuarios.reactivar(vera, ANA);
            assertEquals(1, numero("SELECT activo FROM usuarios WHERE id = ?", vera));
            assertEquals(0, numero("SELECT activo FROM usuarios WHERE id = ?", otro));
        }

        @Test
        void desbloquearTocaSoloEsaCuenta() {
            crearAna();
            int vera = crear("vera", Rol.VENDEDOR);
            int otro = crear("otro", Rol.VENDEDOR);
            ejecutar("UPDATE usuarios SET fallos_seguidos = 100 WHERE id = ?", vera);
            ejecutar("UPDATE usuarios SET fallos_seguidos = 100 WHERE id = ?", otro);
            List<String> antes = cuenta(otro);

            usuarios.desbloquear(vera, ANA);

            assertEquals(0, numero("SELECT fallos_seguidos FROM usuarios WHERE id = ?", vera));
            assertEquals(antes, cuenta(otro));
        }

        @Test
        void restablecerLaContrasenaTocaSoloEsaCuenta() {
            crearAna();
            int vera = crear("vera", Rol.VENDEDOR);
            List<String> antes = cuenta(ANA);
            List<String> veraAntes = cuenta(vera);

            usuarios.restablecerContrasena(vera, TEMPORAL, ANA);

            assertNotEquals(veraAntes, cuenta(vera));
            assertEquals(antes, cuenta(ANA));
        }

        @Test
        void cambiarLaPropiaContrasenaTocaSoloEsaCuenta() {
            crearAna();
            int vera = crear("vera", Rol.VENDEDOR);
            List<String> antes = cuenta(ANA);
            List<String> veraAntes = cuenta(vera);

            usuarios.cambiarContrasena(vera, CLAVE, "otra frase segura 99");

            assertNotEquals(veraAntes, cuenta(vera));
            assertEquals(antes, cuenta(ANA));
        }

        // Activar borra los códigos anteriores; reiniciar borra la clave y los códigos
        @Test
        void activarYReiniciarElDobleFactorTocanSoloEsaCuenta() {
            crearAna();
            int beto = crear("beto", Rol.ADMIN);
            activarDobleFactor(ANA);
            List<String> antes = cuenta(ANA);
            assertEquals(11, antes.size(), "la cuenta y sus 10 códigos");

            activarDobleFactor(beto);
            assertEquals(antes, cuenta(ANA));

            dobleFactor.reiniciar(beto, TEMPORAL, ANA);
            assertEquals(1, cuenta(beto).size(), "beto se queda sin códigos");
            assertEquals(1, numero("SELECT totp_clave IS NULL FROM usuarios WHERE id = ?", beto));
            assertEquals(antes, cuenta(ANA));
        }

        @Test
        void unCodigoDeRecuperacionDeOtraCuentaNoSirve() {
            crearAna();
            int beto = crear("beto", Rol.ADMIN);
            activarDobleFactor(ANA);
            String deBeto = activarDobleFactor(beto).get(0);
            List<String> antes = cuenta(beto);

            assertTrue(usuarios.verificarSegundoFactor(ANA, deBeto, AHORA).isEmpty());

            assertEquals(antes, cuenta(beto), "el código de beto sigue sin usar");
            assertTrue(usuarios.verificarSegundoFactor(beto, deBeto, AHORA).isPresent(), "a beto sí le sirve");
        }
    }

    // --- Stock y catálogo: "Jugo" es el que no debe cambiar ---

    @Nested
    class StockYCatalogo {

        private static final int USUARIO = 1;   // el usuario provisorio que crea Database.inicializar

        private final MovimientoDAO movimientos = new MovimientoDAO();
        private final ProductoDAO productos = new ProductoDAO();
        private final CategoriaDAO categorias = new CategoriaDAO();
        private final ProveedorDAO proveedores = new ProveedorDAO();

        private int categoria() {
            Categoria c = new Categoria("Bebidas");
            categorias.insertar(c, USUARIO);
            return c.getId();
        }

        // Los dos productos empiezan con el mismo stock: el ajuste también compara ese valor
        private int producto(String nombre, int categoriaId) {
            Producto p = new Producto(nombre, 5000, 2, categoriaId, null);
            productos.insertar(p, USUARIO);
            ejecutar("UPDATE productos SET stock_actual = 10 WHERE id = ?", p.getId());
            return p.getId();
        }

        private List<String> fila(int id) {
            return filas("SELECT * FROM productos WHERE id = ?", id);
        }

        private int stock(int id) {
            return numero("SELECT stock_actual FROM productos WHERE id = ?", id);
        }

        @Test
        void unaEntradaCambiaSoloSuProducto() {
            int categoria = categoria();
            int agua = producto("Agua", categoria);
            int jugo = producto("Jugo", categoria);
            List<String> antes = fila(jugo);

            movimientos.registrar(new Movimiento(agua, USUARIO, TipoMovimiento.ENTRADA, 4, null));

            assertEquals(14, stock(agua));
            assertEquals(antes, fila(jugo));
        }

        @Test
        void unaSalidaCambiaSoloSuProducto() {
            int categoria = categoria();
            int agua = producto("Agua", categoria);
            int jugo = producto("Jugo", categoria);
            List<String> antes = fila(jugo);

            movimientos.registrar(new Movimiento(agua, USUARIO, TipoMovimiento.SALIDA, 4, null));

            assertEquals(6, stock(agua));
            assertEquals(antes, fila(jugo));
        }

        @Test
        void unAjusteCambiaSoloSuProducto() {
            int categoria = categoria();
            int agua = producto("Agua", categoria);
            int jugo = producto("Jugo", categoria);
            List<String> antes = fila(jugo);

            movimientos.registrarAjuste(agua, USUARIO, 3, 10, "Conteo");

            assertEquals(3, stock(agua));
            assertEquals(antes, fila(jugo));
        }

        // Falla a mitad de camino: el stock ya se cambió, pero el movimiento no se puede guardar (el
        // usuario no existe). No puede quedar stock cambiado sin su movimiento.
        @Test
        void siElMovimientoNoSeGuardaElStockQuedaIgual() {
            int agua = producto("Agua", categoria());

            for (TipoMovimiento tipo : List.of(TipoMovimiento.ENTRADA, TipoMovimiento.SALIDA)) {
                RuntimeException e = assertThrows(RuntimeException.class,
                        () -> movimientos.registrar(new Movimiento(agua, 999, tipo, 5, null)));
                assertTrue(String.valueOf(e.getCause()).contains("FOREIGN KEY"), "falla por otra causa: " + e.getCause());
                assertEquals(10, stock(agua), tipo.name());
            }
            assertEquals(0, numero("SELECT COUNT(*) FROM movimientos"));
        }

        @Test
        void editarUnProductoCambiaSoloEseYGuardaSuProveedor() {
            int categoria = categoria();
            int agua = producto("Agua", categoria);
            int jugo = producto("Jugo", categoria);
            Proveedor mayorista = new Proveedor("Mayorista", null);
            proveedores.insertar(mayorista, USUARIO);
            List<String> antes = fila(jugo);

            Producto editada = new Producto("Agua con gas", 5500, 3, categoria, mayorista.getId());
            editada.setId(agua);
            productos.actualizar(editada, USUARIO);

            assertEquals("Agua con gas|5500|3|10|" + mayorista.getId(), texto("SELECT nombre || '|' || precio || '|' "
                    + "|| stock_minimo || '|' || stock_actual || '|' || proveedor_id FROM productos WHERE id = ?", agua));
            assertEquals(antes, fila(jugo));
        }

        @Test
        void eliminarUnaCategoriaBorraSoloEsa() {
            int bebidas = categoria();
            Categoria limpieza = new Categoria("Limpieza");
            categorias.insertar(limpieza, USUARIO);

            categorias.eliminar(limpieza.getId(), USUARIO);

            assertEquals(1, numero("SELECT COUNT(*) FROM categorias"));
            assertEquals("Bebidas", texto("SELECT nombre FROM categorias WHERE id = ?", bebidas));
        }

        @Test
        void editarUnProveedorGuardaSuTelefonoYNoTocaAlOtro() {
            Proveedor mayorista = new Proveedor("Mayorista", "0981 111 111");
            Proveedor lacteos = new Proveedor("Lácteos SA", "0981 222 222");
            proveedores.insertar(mayorista, USUARIO);
            proveedores.insertar(lacteos, USUARIO);
            List<String> antes = filas("SELECT * FROM proveedores WHERE id = ?", lacteos.getId());

            Proveedor editado = new Proveedor("Mayorista Central", "0981 333 333");
            editado.setId(mayorista.getId());
            proveedores.actualizar(editado, USUARIO);

            assertEquals("Mayorista Central|" + editado.getTelefono(),
                    texto("SELECT nombre || '|' || telefono FROM proveedores WHERE id = ?", mayorista.getId()));
            assertEquals(antes, filas("SELECT * FROM proveedores WHERE id = ?", lacteos.getId()));
        }
    }
}

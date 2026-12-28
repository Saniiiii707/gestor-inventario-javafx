package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.modelo.Categoria;
import com.inventario.modelo.Movimiento;
import com.inventario.modelo.Producto;
import com.inventario.modelo.Proveedor;
import com.inventario.modelo.Rol;
import com.inventario.modelo.TipoMovimiento;
import com.inventario.modelo.Usuario;
import com.inventario.util.Moneda;
import com.inventario.util.Validaciones;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

// Paso 8, OWASP WSTG-BUSL-01 y WSTG-ERRH-01: textos enormes y valores fuera de rango
class EntradasExtremasTest extends BaseTemporal {

    private static final String ENORME = "a".repeat(1_000_000);

    // Los rechaza el modelo, antes de llegar a la base, rápido y con un mensaje corto (sin repetir
    // lo escrito)
    @Test
    void unMillonDeLetrasSeRechazaEnCadaCampo() {
        List<Executable> intentos = List.of(
                () -> new Producto(ENORME, 1000, 1, 1, null),
                () -> new Categoria(ENORME),
                () -> new Proveedor(ENORME, null),
                () -> new Proveedor("Proveedor", "1".repeat(1_000_000)),
                () -> new Usuario(ENORME, Rol.VENDEDOR),
                () -> new Movimiento(1, 1, TipoMovimiento.ENTRADA, 1, ENORME),
                () -> Moneda.leerPrecio("9".repeat(1_000_000)),
                () -> Validaciones.contrasenaValida(ENORME, new ConfiguracionDAO().leer(), "admin"));
        for (Executable intento : intentos) {
            IllegalArgumentException e = assertTimeoutPreemptively(Duration.ofSeconds(5),
                    () -> assertThrows(IllegalArgumentException.class, intento));
            assertTrue(e.getMessage().length() < 250, "Mensaje demasiado largo");
        }
    }

    @Test
    void unMillonDeLetrasEnElLoginEsUnIntentoFallidoMas() {
        UsuarioDAO usuarios = new UsuarioDAO();
        usuarios.crearAdministradorInicial(new Usuario("admin", Rol.ADMIN), "frase segura de prueba");
        assertTrue(usuarios.autenticar(ENORME, ENORME).isEmpty());
        assertTrue(usuarios.autenticar("admin", ENORME).isEmpty());
        assertTrue(usuarios.verificarSegundoFactor(1, ENORME).isEmpty());
        assertEquals(2, numero("SELECT fallos_seguidos FROM usuarios WHERE id = 1"));
    }

    // Un nombre más largo que el máximo, guardado antes de que existiera el límite, no impide abrir la
    // base, listarlo, venderlo ni borrarlo; al editarlo hay que acortarlo
    @Test
    void unNombreLargoYaGuardadoSeSigueLeyendo() throws SQLException {
        String largo = "Ñ".repeat(300);
        try (Connection conn = Database.getConnection()) {
            for (String sql : List.of(
                    "INSERT INTO categorias (id, nombre) VALUES (1, ?)",
                    "INSERT INTO proveedores (id, nombre) VALUES (1, ?)",
                    "INSERT INTO productos (id, nombre, precio, categoria_id, proveedor_id) VALUES (1, ?, 1000, 1, 1)")) {
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, largo);
                    ps.executeUpdate();
                }
            }
        }
        Database.inicializar(carpeta.resolve("antes-precio-enteros.db"));   // al abrir la app de nuevo
        assertEquals(largo, new CategoriaDAO().listar().get(0).getNombre());
        assertEquals(largo, new ProveedorDAO().listar().get(0).getNombre());
        ProductoDAO productos = new ProductoDAO();
        Producto leido = productos.listar().get(0);
        assertEquals(largo, leido.getNombre());

        assertThrows(IllegalArgumentException.class, () -> leido.setNombre(largo));
        leido.setNombre("Corto");
        productos.actualizar(leido, 1);
        assertEquals("Corto", productos.listar().get(0).getNombre());
        productos.eliminar(1, 1);
        new CategoriaDAO().eliminar(1, 1);
        assertEquals(0, numero("SELECT COUNT(*) FROM categorias"));
    }

    // Lo mismo con caracteres invisibles guardados antes de que se rechazaran
    @Test
    void unTextoInvisibleYaGuardadoSeSigueLeyendo() throws SQLException {
        String invisible = "Café\u202Egpj\u200B";
        try (Connection conn = Database.getConnection()) {
            for (String sql : List.of(
                    "INSERT INTO categorias (id, nombre) VALUES (1, ?)",
                    "INSERT INTO proveedores (id, nombre) VALUES (1, ?)",
                    "INSERT INTO productos (id, nombre, precio, categoria_id, proveedor_id) VALUES (1, ?, 1000, 1, 1)",
                    "INSERT INTO movimientos (producto_id, usuario_id, tipo, cantidad, descripcion) "
                            + "VALUES (1, 1, 'ENTRADA', 5, ?)")) {
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, invisible);
                    ps.executeUpdate();
                }
            }
        }
        Database.inicializar(carpeta.resolve("antes-precio-enteros.db"));
        assertEquals(invisible, new CategoriaDAO().listar().get(0).getNombre());
        assertEquals(invisible, new ProveedorDAO().listar().get(0).getNombre());
        assertEquals(invisible, new ProductoDAO().listar().get(0).getNombre());
        assertEquals(invisible, new MovimientoDAO().listar().get(0).getDescripcion());

        // Al guardar algo nuevo se rechaza, también en un ajuste
        Producto leido = new ProductoDAO().listar().get(0);
        assertThrows(IllegalArgumentException.class, () -> leido.setNombre(invisible));
        assertThrows(IllegalArgumentException.class,
                () -> new MovimientoDAO().registrarAjuste(1, 1, 3, 0, "Conteo\u202E"));
        assertEquals(1, numero("SELECT COUNT(*) FROM movimientos"));
    }
}

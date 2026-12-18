package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.modelo.Producto;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

// Paso 3: productos.precio pasa de REAL a INTEGER. Cada prueba arma una base con el esquema
// anterior (el del commit 0344291) en una carpeta temporal y después llama a inicializar().
class MigracionPrecioTest {

    @TempDir
    Path carpeta;

    @BeforeEach
    void crearBaseVieja() throws SQLException {
        Database.configurar(carpeta.resolve("vieja.db"));
        sql("""
            CREATE TABLE usuarios (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                username TEXT NOT NULL UNIQUE,
                password_hash TEXT NOT NULL,
                rol TEXT NOT NULL CHECK (rol IN ('ADMIN', 'VENDEDOR'))
            )""");
        sql("CREATE TABLE categorias (id INTEGER PRIMARY KEY AUTOINCREMENT, nombre TEXT NOT NULL UNIQUE)");
        sql("""
            CREATE TABLE proveedores (id INTEGER PRIMARY KEY AUTOINCREMENT, nombre TEXT NOT NULL, telefono TEXT)
            """);
        sql("""
            CREATE TABLE productos (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                nombre TEXT NOT NULL,
                precio REAL NOT NULL CHECK (precio >= 0),
                stock_actual INTEGER NOT NULL DEFAULT 0,
                stock_minimo INTEGER NOT NULL DEFAULT 5,
                categoria_id INTEGER NOT NULL,
                proveedor_id INTEGER,
                FOREIGN KEY (categoria_id) REFERENCES categorias(id),
                FOREIGN KEY (proveedor_id) REFERENCES proveedores(id)
            )""");
        sql("""
            CREATE TABLE movimientos (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                producto_id INTEGER NOT NULL,
                usuario_id INTEGER NOT NULL,
                tipo TEXT NOT NULL CHECK (tipo IN ('ENTRADA', 'SALIDA', 'AJUSTE')),
                cantidad INTEGER NOT NULL,
                fecha TEXT NOT NULL DEFAULT (datetime('now', 'localtime')),
                descripcion TEXT,
                FOREIGN KEY (producto_id) REFERENCES productos(id),
                FOREIGN KEY (usuario_id) REFERENCES usuarios(id)
            )""");
        sql("INSERT INTO usuarios (id, username, password_hash, rol) VALUES (1, 'admin', 'x', 'ADMIN')");
        sql("INSERT INTO categorias (id, nombre) VALUES (1, 'Bebidas')");
        sql("INSERT INTO proveedores (id, nombre) VALUES (1, 'Distribuidora')");
    }

    @Test
    void redondeaAlEnteroMasCercanoYAvisaSoloLosQueCambiaron() {
        producto(1, "Agua", 12.49);
        producto(2, "Jugo", 12.50);
        producto(3, "Café", 15.99);
        producto(4, "Té", 12.55);
        producto(5, "Arroz", 12_500);
        producto(6, "Muestra gratis", 0);

        List<PrecioRedondeado> redondeados = inicializar();

        assertEquals(List.of(1, 2, 3, 4), redondeados.stream().map(PrecioRedondeado::id).toList());
        assertEquals(List.of(12L, 13L, 16L, 13L), redondeados.stream().map(PrecioRedondeado::nuevo).toList());
        assertEquals(12.49, redondeados.get(0).anterior());
        assertEquals("Café (id 3): 15,99 -> Gs. 16", redondeados.get(2).descripcion());

        assertEquals(12, precio(1));   // ,49 para abajo
        assertEquals(13, precio(2));   // ,50 para arriba
        assertEquals(16, precio(3));
        assertEquals(13, precio(4));
        assertEquals(12_500, precio(5));   // entero: sin cambios
        assertEquals(0, precio(6));        // cero: sin cambios
        assertEquals(6, BaseTemporal.numero("SELECT count(*) FROM productos WHERE typeof(precio) = 'integer'"));
        assertEquals("INTEGER", BaseTemporal.texto("SELECT type FROM pragma_table_info('productos') WHERE name = 'precio'"));
    }

    @Test
    void preciosEnterosNoGeneranAviso() {
        producto(1, "Agua", 5_000);
        producto(2, "Muestra gratis", 0);
        assertTrue(inicializar().isEmpty());
        assertEquals(5_000, precio(1));
        assertEquals(0, precio(2));
        assertEquals("INTEGER", BaseTemporal.texto("SELECT type FROM pragma_table_info('productos') WHERE name = 'precio'"));
    }

    @Test
    void conservaLasDemasColumnasYLosMovimientos() {
        sql("""
            INSERT INTO productos (id, nombre, precio, stock_actual, stock_minimo, categoria_id, proveedor_id)
            VALUES (7, 'Gaseosa', 8500.4, 30, 4, 1, 1)
            """);
        sql("INSERT INTO movimientos (producto_id, usuario_id, tipo, cantidad) VALUES (7, 1, 'ENTRADA', 30)");

        inicializar();

        Producto p = new ProductoDAO().listar().get(0);
        assertEquals(7, p.getId());
        assertEquals("Gaseosa", p.getNombre());
        assertEquals(8_500, p.getPrecio());
        assertEquals(30, p.getStockActual());
        assertEquals(4, p.getStockMinimo());
        assertEquals(1, p.getCategoriaId());
        assertEquals(1, p.getProveedorId());
        assertEquals(1, BaseTemporal.numero("SELECT count(*) FROM movimientos WHERE producto_id = 7"));
        assertEquals(0, BaseTemporal.numero("SELECT count(*) FROM pragma_foreign_key_check"));
        // Las conexiones nuevas siguen con las claves foráneas activas (vienen en la URL)
        assertThrows(RuntimeException.class,
                () -> sql("INSERT INTO movimientos (producto_id, usuario_id, tipo, cantidad) VALUES (999, 1, 'ENTRADA', 1)"));
    }

    // Productos 1 y 2, el 3 se borró: el contador queda en 3 y el próximo producto es el 4
    @Test
    void conservaElContadorDeIdsConUnProductoBorrado() {
        producto(1, "Agua", 5_000);
        producto(2, "Jugo", 7_000);
        producto(3, "Borrado", 1_000);
        sql("DELETE FROM productos WHERE id = 3");
        assertEquals(3, contador());

        inicializar();

        assertEquals(3, contador());
        Producto nuevo = new Producto("Nuevo", 100, 1, 1, null);
        new ProductoDAO().insertar(nuevo, 1);
        assertEquals(4, nuevo.getId());
    }

    @Test
    void sinProductosTambienMigra() {
        assertTrue(inicializar().isEmpty());
        assertEquals("INTEGER", BaseTemporal.texto("SELECT type FROM pragma_table_info('productos') WHERE name = 'precio'"));
        // SQLite deja "productos|0" tras copiar una tabla vacía: no cambia nada, el próximo id es el 1
        assertEquals(0, BaseTemporal.numero("SELECT coalesce(max(seq), 0) FROM sqlite_sequence WHERE name = 'productos'"));
        assertEquals(0, BaseTemporal.numero("SELECT count(*) FROM sqlite_sequence WHERE name = 'productos_nueva'"));
        Producto primero = new Producto("Primero", 100, 1, 1, null);
        new ProductoDAO().insertar(primero, 1);
        assertEquals(1, primero.getId());
    }

    // Todos los productos borrados: el contador (3) se conserva igual y el próximo id es el 4
    @Test
    void conservaElContadorDeIdsSinProductos() {
        producto(1, "Agua", 5_000);
        producto(2, "Jugo", 7_000);
        producto(3, "Té", 1_000);
        sql("DELETE FROM productos");
        assertEquals(3, contador());

        inicializar();

        assertEquals(3, contador());
        assertEquals(0, BaseTemporal.numero("SELECT count(*) FROM sqlite_sequence WHERE name = 'productos_nueva'"));
        Producto nuevo = new Producto("Nuevo", 100, 1, 1, null);
        new ProductoDAO().insertar(nuevo, 1);
        assertEquals(4, nuevo.getId());
    }

    // Bordes del redondeo. Los que no cambian (-0,0) no aparecen en el aviso.
    @ParameterizedTest
    @CsvSource({
            "0.5, 1, true",
            "0.49, 0, true",
            "1e-9, 0, true",
            "-0.0, 0, false",
            "2.675, 3, true",
            "5000000000.0, 5000000000, false",
            "4999999999.5, 5000000000, true"
    })
    void bordesDelRedondeo(double anterior, long esperado, boolean avisa) {
        producto(1, "Borde", anterior);
        List<PrecioRedondeado> redondeados = inicializar();
        assertEquals(esperado, precio(1));
        assertEquals("integer", BaseTemporal.texto("SELECT typeof(precio) FROM productos WHERE id = 1"));
        assertEquals(avisa ? 1 : 0, redondeados.size());
    }

    @Test
    void laSegundaVezNoHaceNada() {
        producto(1, "Café", 15.99);
        assertEquals(1, inicializar().size());
        assertTrue(inicializar().isEmpty());
        assertEquals(16, precio(1));
    }

    // Infinito (solo posible editando la base a mano) o más que el máximo: se cancela y la
    // base queda como estaba, sin redondear nada
    @ParameterizedTest
    @ValueSource(strings = {"9e999", "5000000000.5", "5000000001", "6000000000"})
    void precioInconvertibleCancelaSinTocarLaBase(String precioInvalido) {
        producto(1, "Café", 15.99);
        sql("INSERT INTO productos (id, nombre, precio, categoria_id) VALUES (2, 'Raro', " + precioInvalido + ", 1)");

        MigracionCanceladaException e = assertThrows(MigracionCanceladaException.class, this::inicializar);

        assertTrue(e.getMessage().contains("\"Raro\" (id 2)"), e.getMessage());
        assertBaseSinMigrar();
    }

    // El CHECK viejo (precio >= 0) lo impide, salvo que alguien lo haya saltado editando la base
    @Test
    void precioNegativoCancela() {
        producto(1, "Café", 15.99);
        try (Connection conn = Database.getConnection();
             Statement st = conn.createStatement()) {
            st.execute("PRAGMA ignore_check_constraints = ON");
            st.execute("INSERT INTO productos (id, nombre, precio, categoria_id) VALUES (2, 'Raro', -5, 1)");
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
        MigracionCanceladaException e = assertThrows(MigracionCanceladaException.class, this::inicializar);
        assertTrue(e.getMessage().contains("\"Raro\" (id 2)"), e.getMessage());
        assertBaseSinMigrar();
    }

    @Test
    void precioDeTextoCancela() {
        sql("INSERT INTO productos (id, nombre, precio, categoria_id) VALUES (1, 'Raro', 'mucho', 1)");
        assertThrows(MigracionCanceladaException.class, this::inicializar);
        assertEquals("REAL", BaseTemporal.texto("SELECT type FROM pragma_table_info('productos') WHERE name = 'precio'"));
    }

    // El procedimiento oficial de SQLite obliga a rehacer índices, triggers y vistas: si alguien
    // los agregó por fuera, no se adivina cómo
    @ParameterizedTest
    @ValueSource(strings = {
            "CREATE INDEX idx_productos_nombre ON productos(nombre)",
            "CREATE TRIGGER t_productos AFTER UPDATE ON productos BEGIN SELECT 1; END",
            "CREATE VIEW v_caros AS SELECT nombre FROM productos WHERE precio > 1000",
            "CREATE TRIGGER t_mov AFTER INSERT ON movimientos BEGIN UPDATE productos SET stock_actual = 0; END"
    })
    void objetosAgregadosPorFueraCancelan(String objeto) {
        producto(1, "Café", 15.99);
        sql(objeto);
        assertThrows(MigracionCanceladaException.class, this::inicializar);
        assertBaseSinMigrar();
    }

    // Cancelación cuando la migración ya escribió: precios redondeados, tabla nueva copiada y la
    // vieja borrada. El rollback tiene que dejar todo como estaba, y la excepción es la original.
    @Test
    void falloDespuesDeBorrarLaTablaViejaDejaLaBaseSinMigrar() {
        producto(1, "Café", 15.99);
        producto(2, "Jugo", 12.50);
        RuntimeException forzado = new IllegalStateException("fallo forzado");

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> Database.inicializar(copia(), () -> { throw forzado; }));

        assertSame(forzado, e);
        assertBaseSinMigrar();
        assertEquals("12.5", BaseTemporal.texto("SELECT precio FROM productos WHERE id = 2"));
        // Después de un intento fallido, el siguiente migra normalmente
        assertEquals(2, inicializar().size());
        assertEquals(16, precio(1));
    }

    // Referencias rotas que ya estaban (un movimiento de un producto inexistente): se registran,
    // la migración sigue y no las toca
    @Test
    void referenciasRotasPreviasNoImpidenMigrar() {
        producto(1, "Café", 15.99);
        sinClavesForaneas("INSERT INTO movimientos (id, producto_id, usuario_id, tipo, cantidad) VALUES (5, 99, 1, 'ENTRADA', 1)");

        assertEquals(1, inicializar().size());

        assertEquals(16, precio(1));
        assertEquals(1, BaseTemporal.numero("SELECT count(*) FROM pragma_foreign_key_check"));
        assertEquals(99, BaseTemporal.numero("SELECT producto_id FROM movimientos WHERE id = 5"));
    }

    @Test
    void tablaTemporalQueYaExisteCancela() {
        producto(1, "Café", 15.99);
        sql("CREATE TABLE productos_nueva (id INTEGER PRIMARY KEY, nombre TEXT, precio REAL)");
        sql("INSERT INTO productos_nueva VALUES (50, 'Intruso', 1.5)");

        MigracionCanceladaException e = assertThrows(MigracionCanceladaException.class, this::inicializar);

        assertTrue(e.getMessage().contains("productos_nueva"), e.getMessage());
        assertEquals("REAL", BaseTemporal.texto("SELECT type FROM pragma_table_info('productos') WHERE name = 'precio'"));
        assertEquals("15.99", BaseTemporal.texto("SELECT precio FROM productos WHERE id = 1"));
        assertEquals(1, BaseTemporal.numero("SELECT count(*) FROM productos_nueva"));
    }

    // Copia previa obligatoria, fuera de la rotación, con los precios originales
    @Test
    void guardaUnaCopiaConLosPreciosOriginales() throws SQLException {
        producto(1, "Café", 15.99);
        inicializar();

        assertTrue(Files.isRegularFile(copia()));
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + copia());
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT precio FROM productos WHERE id = 1")) {
            rs.next();
            assertEquals("15.99", rs.getString(1));
        }
    }

    @Test
    void noSobrescribeUnaCopiaPreviaQueYaExiste() throws IOException {
        producto(1, "Café", 15.99);
        Files.createDirectories(copia().getParent());
        Files.writeString(copia(), "copia de un intento anterior");

        assertEquals(1, inicializar().size());

        assertEquals("copia de un intento anterior", Files.readString(copia()));
    }

    @Test
    void sinCopiaPreviaNoMigra() throws IOException {
        producto(1, "Café", 15.99);
        Path archivo = carpeta.resolve("no-es-carpeta");
        Files.writeString(archivo, "x");   // la copia iría "dentro" de un archivo: no se puede crear

        MigracionCanceladaException e = assertThrows(MigracionCanceladaException.class,
                () -> Database.inicializar(archivo.resolve("antes-precio-enteros.db")));

        assertTrue(e.getMessage().contains("copia"), e.getMessage());
        assertBaseSinMigrar();
    }

    @Test
    void sinMigracionNoSeHaceLaCopiaPrevia() {
        producto(1, "Café", 15.99);
        inicializar();
        Path otra = carpeta.resolve("otra-copia.db");
        Database.inicializar(otra);   // ya migrada: no hay nada que copiar
        assertFalse(Files.exists(otra));
    }

    private List<PrecioRedondeado> inicializar() {
        return Database.inicializar(copia());
    }

    private Path copia() {
        return carpeta.resolve("copias").resolve("antes-precio-enteros.db");
    }

    private void assertBaseSinMigrar() {
        assertEquals("REAL", BaseTemporal.texto("SELECT type FROM pragma_table_info('productos') WHERE name = 'precio'"));
        assertEquals("15.99", BaseTemporal.texto("SELECT precio FROM productos WHERE id = 1"));
        assertEquals(0, BaseTemporal.numero("SELECT count(*) FROM sqlite_master WHERE name = 'productos_nueva'"));
    }

    private static void producto(int id, String nombre, double precio) {
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO productos (id, nombre, precio, categoria_id) VALUES (?, ?, ?, 1)")) {
            ps.setInt(1, id);
            ps.setString(2, nombre);
            ps.setDouble(3, precio);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    private static long precio(int id) {
        return Long.parseLong(BaseTemporal.texto("SELECT precio FROM productos WHERE id = ?", id));
    }

    private static int contador() {
        return BaseTemporal.numero("SELECT seq FROM sqlite_sequence WHERE name = 'productos'");
    }

    // Inserta saltándose las claves foráneas, para simular una base editada a mano
    private static void sinClavesForaneas(String sentencia) {
        try (Connection conn = Database.getConnection();
             Statement st = conn.createStatement()) {
            st.execute("PRAGMA foreign_keys = OFF");
            st.execute(sentencia);
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    private static void sql(String sentencia) {
        try (Connection conn = Database.getConnection();
             Statement st = conn.createStatement()) {
            st.execute(sentencia);
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }
}

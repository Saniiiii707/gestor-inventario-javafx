package com.inventario.controlador;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.dao.Database;
import com.inventario.modelo.Rol;
import com.inventario.modelo.TipoMovimiento;
import com.inventario.modelo.Usuario;
import com.inventario.vista.AuditoriaView;
import com.inventario.vista.CategoriasView;
import com.inventario.vista.InicioJavaFx;
import com.inventario.vista.Mensajes;
import com.inventario.vista.MovimientosView;
import com.inventario.vista.ParametrosView;
import com.inventario.vista.ProductosView;
import com.inventario.vista.ProveedoresView;
import com.inventario.vista.UsuariosView;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

// Paso 8, OWASP WSTG-ATHZ-02 y WSTG-ATHZ-03: se arma cada pantalla con un VENDEDOR (aunque la app ni
// siquiera se la muestre) y se pulsa cada botón de ADMIN con el formulario bien cargado. No tiene que
// cambiar nada en la base. El mismo caso con un ADMIN sí llega a la acción: así se sabe que lo que
// frena al VENDEDOR es el permiso y no un formulario mal cargado.
//
// No se abre ninguna ventana: la prueba corre fuera del hilo de JavaFX, donde crear un diálogo lanza
// una excepción. Por la pila de esa excepción se sabe qué diálogo se iba a mostrar.
class BotonesPorRolTest {

    private static final String CLAVE_NUEVA = "frase segura de prueba";
    private static final Usuario ADMIN = new Usuario(1, "admin", Rol.ADMIN, true);
    private static final Usuario VENDEDOR = new Usuario(2, "vendedor", Rol.VENDEDOR, true);

    @TempDir
    Path carpeta;

    // sql: cómo dejar la base antes; accion: la que debe quedar en la auditoría si no hay confirmación
    record Caso(String nombre, Function<Usuario, Parent> pantalla, String sql, Consumer<Parent> cargar,
                String boton, String accion) {
        @Override
        public String toString() {
            return nombre;
        }
    }

    @BeforeAll
    static void iniciarJavaFx() {
        InicioJavaFx.iniciar();
    }

    @BeforeEach
    void crearBase() throws SQLException {
        Database.configurar(carpeta.resolve("prueba.db"));
        Database.inicializar(carpeta.resolve("antes-precio-enteros.db"));
        ejecutar("DELETE FROM usuarios");
        ejecutar("INSERT INTO usuarios (id, username, password_hash, rol) VALUES "
                + "(1, 'admin', 'x', 'ADMIN'), (2, 'vendedor', 'x', 'VENDEDOR'), (3, 'otra', 'x', 'ADMIN')");
        ejecutar("INSERT INTO categorias (id, nombre) VALUES (1, 'Bebidas')");
        ejecutar("INSERT INTO proveedores (id, nombre) VALUES (1, 'Mayorista')");
        ejecutar("INSERT INTO productos (id, nombre, precio, stock_actual, categoria_id) "
                + "VALUES (1, 'Agua', 1000, 5, 1)");
        ejecutar("INSERT INTO movimientos (producto_id, usuario_id, tipo, cantidad) VALUES (1, 1, 'ENTRADA', 5)");
    }

    static Stream<Caso> casos() {
        Function<Usuario, Parent> productos = u -> {
            ProductosView v = new ProductosView();
            new ProductosController(v, u, new Sesiones());
            return v;
        };
        Function<Usuario, Parent> categorias = u -> {
            CategoriasView v = new CategoriasView();
            new CategoriasController(v, u);
            return v;
        };
        Function<Usuario, Parent> proveedores = u -> {
            ProveedoresView v = new ProveedoresView();
            new ProveedoresController(v, u);
            return v;
        };
        Function<Usuario, Parent> movimientos = u -> {
            MovimientosView v = new MovimientosView();
            new MovimientosController(v, u, new Sesiones());
            return v;
        };
        Function<Usuario, Parent> usuarios = u -> {
            UsuariosView v = new UsuariosView();
            new UsuariosController(v, u);
            return v;
        };
        Function<Usuario, Parent> parametros = u -> {
            ParametrosView v = new ParametrosView();
            new ParametrosController(v, u);
            return v;
        };
        Consumer<Parent> nada = v -> { };
        Consumer<Parent> elegir = v -> tabla(v).getSelectionModel().select(0);
        Consumer<Parent> producto = v -> {
            escribir(v, "Nombre", "Jugo");
            escribir(v, "Precio", "2.000");
            escribir(v, "Stock mínimo", "1");
            combo(v, "Categoría").getSelectionModel().select(0);
        };
        Consumer<Parent> nombre = v -> escribir(v, "Nombre", "Nombre nuevo");
        Consumer<Parent> otra = v -> {
            TableView<?> tabla = tabla(v);
            for (int i = 0; i < tabla.getItems().size(); i++) {
                if (((Usuario) tabla.getItems().get(i)).getId() == 3) {
                    tabla.getSelectionModel().select(i);
                }
            }
        };
        Consumer<Parent> claves = v -> {
            escribir(v, "Contraseña", CLAVE_NUEVA);
            escribir(v, "Repetir contraseña", CLAVE_NUEVA);
        };
        return Stream.of(
                new Caso("producto: agregar", productos, null, producto, "Agregar", "PRODUCTO_CREADO"),
                new Caso("producto: actualizar", productos, null, elegir.andThen(producto), "Actualizar",
                        "PRODUCTO_EDITADO"),
                new Caso("producto: eliminar", productos, null, elegir, "Eliminar", null),
                new Caso("producto: exportar CSV", productos, null, nada, "Exportar CSV", null),
                new Caso("producto: PDF de stock actual", productos, null, nada, "Stock actual", null),
                new Caso("producto: PDF de stock bajo", productos, null, nada, "Stock bajo", null),
                new Caso("categoría: agregar", categorias, null, nombre, "Agregar", "CATEGORIA_CREADA"),
                new Caso("categoría: actualizar", categorias, null, elegir.andThen(nombre), "Actualizar",
                        "CATEGORIA_EDITADA"),
                new Caso("categoría: eliminar", categorias, null, elegir, "Eliminar", null),
                new Caso("proveedor: agregar", proveedores, null, nombre, "Agregar", "PROVEEDOR_CREADO"),
                new Caso("proveedor: actualizar", proveedores, null, elegir.andThen(nombre), "Actualizar",
                        "PROVEEDOR_EDITADO"),
                new Caso("proveedor: eliminar", proveedores, null, elegir, "Eliminar", null),
                new Caso("movimiento: ajuste", movimientos, null, v -> {
                    combo(v, "Producto").getSelectionModel().select(0);
                    elegirTipo(v, TipoMovimiento.AJUSTE);
                    escribir(v, "Stock contado", "3");
                    escribir(v, "Descripción", "Conteo");
                }, "Registrar", ""),
                new Caso("movimiento: exportar CSV", movimientos, null, nada, "Exportar CSV", null),
                new Caso("movimiento: PDF", movimientos, null, nada, "Reporte PDF", null),
                new Caso("usuario: crear", usuarios, null, claves.andThen(v -> {
                    escribir(v, "Usuario", "nueva");
                    elegirRol(v, Rol.ADMIN);
                }), "Crear usuario", "USUARIO_CREADO"),
                new Caso("usuario: cambiar rol", usuarios, null, otra.andThen(v -> elegirRol(v, Rol.VENDEDOR)),
                        "Cambiar rol", null),
                new Caso("usuario: vencimiento", usuarios, null, otra, "Guardar vencimiento", null),
                new Caso("usuario: restablecer contraseña", usuarios, null, otra.andThen(claves),
                        "Restablecer contraseña", null),
                new Caso("usuario: desactivar", usuarios, null, otra, "Desactivar", null),
                new Caso("usuario: reactivar", usuarios, "UPDATE usuarios SET activo = 0 WHERE id = 3", otra,
                        "Reactivar", "USUARIO_REACTIVADO"),
                new Caso("usuario: reiniciar doble factor", usuarios,
                        "UPDATE usuarios SET totp_clave = zeroblob(20) WHERE id = 3", otra.andThen(claves),
                        "Reiniciar doble factor", null),
                new Caso("usuario: desbloquear", usuarios, "UPDATE usuarios SET fallos_seguidos = 100 WHERE id = 3",
                        otra, "Desbloquear", null),
                new Caso("parámetros: guardar", parametros, null, v -> textos(v).get(0).setText("20"),
                        "Guardar parámetros", "PARAMETROS_CAMBIADOS"));
    }

    @ParameterizedTest
    @MethodSource("casos")
    void elVendedorNoPuede(Caso caso) throws SQLException {
        Parent pantalla = armar(caso, VENDEDOR);
        String antes = contenidoDeLaBase();
        assertEquals("aviso", pulsar(pantalla, caso.boton()));
        assertEquals(antes, contenidoDeLaBase());
    }

    @ParameterizedTest
    @MethodSource("casos")
    void elAdminSiPuede(Caso caso) throws SQLException {
        Parent pantalla = armar(caso, ADMIN);
        String antes = contenidoDeLaBase();
        String dialogo = pulsar(pantalla, caso.boton());
        if (caso.accion() == null) {
            // Antes de actuar pide confirmar, una fecha o un archivo: hasta ahí no cambia nada
            assertEquals("pregunta", dialogo);
            assertEquals(antes, contenidoDeLaBase());
        } else {
            assertNotEquals(antes, contenidoDeLaBase());
            // Un ajuste no va a la auditoría: queda en el historial de movimientos, con quién lo hizo
            assertEquals(1, contar(caso.accion().isEmpty()
                    ? "movimientos WHERE tipo = 'AJUSTE' AND usuario_id = 1"
                    : "auditoria WHERE usuario_id = 1 AND accion = '" + caso.accion() + "'"));
        }
    }

    // La pestaña Auditoría busca al abrirse: con un VENDEDOR avisa y no muestra ninguna fila
    @Test
    void elVendedorNoVeLaAuditoria() throws SQLException {
        ejecutar("INSERT INTO auditoria (usuario_id, accion) VALUES (1, 'PRODUCTO_CREADO')");
        AuditoriaView deVendedor = new AuditoriaView();
        assertEquals("aviso", dialogoDe(() -> new AuditoriaController(deVendedor, VENDEDOR).recargar()));
        assertTrue(tablas(deVendedor).stream().allMatch(t -> t.getItems().isEmpty()));

        AuditoriaView deAdmin = new AuditoriaView();
        assertEquals("ninguno", dialogoDe(() -> new AuditoriaController(deAdmin, ADMIN).recargar()));
        assertTrue(tablas(deAdmin).stream().anyMatch(t -> !t.getItems().isEmpty()));
    }

    // --- Ayudas ---

    private static Parent armar(Caso caso, Usuario usuario) throws SQLException {
        if (caso.sql() != null) {
            ejecutar(caso.sql());
        }
        Parent pantalla = caso.pantalla().apply(usuario);
        caso.cargar().accept(pantalla);
        return pantalla;
    }

    private static String pulsar(Parent pantalla, String texto) {
        for (Node nodo : nodos(pantalla)) {
            if (nodo instanceof Button b && texto.equals(b.getText())) {
                assertTrue(!b.isDisabled(), "El botón está desactivado: el formulario quedó mal cargado");
                return dialogoDe(b::fire);
            }
            if (nodo instanceof MenuButton m) {
                for (MenuItem item : m.getItems()) {
                    if (texto.equals(item.getText())) {
                        return dialogoDe(item::fire);
                    }
                }
            }
        }
        throw new AssertionError("No existe el botón " + texto);
    }

    // Qué diálogo se intentó abrir: "ninguno", "aviso" (Mensajes.mostrar) o "pregunta" (el resto)
    private static String dialogoDe(Runnable accion) {
        try {
            accion.run();
            return "ninguno";
        } catch (RuntimeException e) {
            List<StackTraceElement> pila = Arrays.asList(e.getStackTrace());
            for (StackTraceElement paso : pila) {
                if (paso.getClassName().equals(Mensajes.class.getName()) && paso.getMethodName().equals("mostrar")) {
                    return "aviso";
                }
                if (paso.getClassName().equals(Mensajes.class.getName()) && paso.getMethodName().equals("confirmar")
                        || paso.getMethodName().matches("elegir|elegirArchivo|pedir")) {
                    return "pregunta";
                }
            }
            throw e;
        }
    }

    private static List<Node> nodos(Parent raiz) {
        List<Node> todos = new ArrayList<>();
        for (Node hijo : raiz.getChildrenUnmodifiable()) {
            todos.add(hijo);
            if (hijo instanceof Parent p) {
                todos.addAll(nodos(p));
            }
        }
        return todos;
    }

    private static List<TextField> textos(Parent raiz) {
        return nodos(raiz).stream().filter(TextField.class::isInstance).map(TextField.class::cast).toList();
    }

    private static List<TableView<?>> tablas(Parent raiz) {
        List<TableView<?>> tablas = new ArrayList<>();
        for (Node nodo : nodos(raiz)) {
            if (nodo instanceof TableView<?> t) {
                tablas.add(t);
            }
        }
        return tablas;
    }

    private static TableView<?> tabla(Parent raiz) {
        return tablas(raiz).get(0);
    }

    // guia: cómo empieza el texto de guía del campo
    private static void escribir(Parent raiz, String guia, String texto) {
        TextField campo = textos(raiz).stream()
                .filter(t -> t.getPromptText() != null && t.getPromptText().startsWith(guia))
                .findFirst().orElseThrow(() -> new AssertionError("No existe el campo " + guia));
        campo.setText(texto);
    }

    private static ComboBox<?> combo(Parent raiz, String guia) {
        for (Node nodo : nodos(raiz)) {
            if (nodo instanceof ComboBox<?> c && c.getPromptText() != null && c.getPromptText().startsWith(guia)) {
                return c;
            }
        }
        throw new AssertionError("No existe el desplegable " + guia);
    }

    @SuppressWarnings("unchecked")
    private static void elegirTipo(Parent raiz, TipoMovimiento tipo) {
        ((ComboBox<TipoMovimiento>) combo(raiz, "Tipo")).setValue(tipo);   // aunque no se le ofrezca
    }

    @SuppressWarnings("unchecked")
    private static void elegirRol(Parent raiz, Rol rol) {
        ((ComboBox<Rol>) combo(raiz, "Rol")).setValue(rol);
    }

    private static void ejecutar(String sql) throws SQLException {
        try (Connection conn = Database.getConnection(); Statement st = conn.createStatement()) {
            st.executeUpdate(sql);
        }
    }

    private static int contar(String desde) throws SQLException {
        try (Connection conn = Database.getConnection(); Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + desde)) {
            return rs.getInt(1);
        }
    }

    // Todas las filas de todas las tablas, como texto
    private static String contenidoDeLaBase() throws SQLException {
        StringBuilder todo = new StringBuilder();
        try (Connection conn = Database.getConnection(); Statement st = conn.createStatement()) {
            List<String> tablas = new ArrayList<>();
            try (ResultSet rs = st.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table' ORDER BY name")) {
                while (rs.next()) {
                    tablas.add(rs.getString(1));
                }
            }
            for (String tabla : tablas) {
                todo.append(tabla).append('\n');
                try (ResultSet rs = st.executeQuery("SELECT * FROM " + tabla)) {
                    while (rs.next()) {
                        for (int i = 1; i <= rs.getMetaData().getColumnCount(); i++) {
                            todo.append(rs.getString(i)).append('|');
                        }
                        todo.append('\n');
                    }
                }
            }
        }
        return todo.toString();
    }
}

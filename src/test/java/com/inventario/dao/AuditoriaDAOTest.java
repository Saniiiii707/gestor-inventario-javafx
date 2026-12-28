package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.modelo.AccionAuditada;
import com.inventario.modelo.Categoria;
import com.inventario.modelo.EventoAcceso;
import com.inventario.modelo.EventoAuditoria;
import com.inventario.modelo.FiltroRegistros;
import com.inventario.modelo.FiltroRegistros.Quien;
import com.inventario.modelo.Parametros;
import com.inventario.modelo.Producto;
import com.inventario.modelo.Proveedor;
import com.inventario.modelo.Rol;
import com.inventario.modelo.Rotacion;
import com.inventario.modelo.Usuario;
import com.inventario.vista.AuditoriaView;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// Paso 5 (Seguridad II): qué queda en la auditoría, que nunca se guarden secretos, que el
// cambio y su auditoría vayan juntos y que la tabla no se pueda modificar.
class AuditoriaDAOTest extends BaseTemporal {

    private static final String CLAVE = "frase segura de prueba";
    private static final String CLAVE_NUEVA = "otra frase segura 99";
    private static final String CLAVE_RESTABLECIDA = "una frase restablecida";

    private final AuditoriaDAO auditoria = new AuditoriaDAO();
    private final UsuarioDAO usuarios = new UsuarioDAO();
    private final CategoriaDAO categorias = new CategoriaDAO();
    private final ProveedorDAO proveedores = new ProveedorDAO();
    private final ProductoDAO productos = new ProductoDAO();

    @BeforeEach
    void crearAdmin() {
        usuarios.crearAdministradorInicial(new Usuario("admin", Rol.ADMIN), CLAVE);
    }

    private static int cuantas(AccionAuditada accion) {
        return numero("SELECT COUNT(*) FROM auditoria WHERE accion = ?", accion.name());
    }

    private EventoAuditoria ultima(AccionAuditada accion) {
        return auditoria.listar(new FiltroRegistros(null, null, Quien.TODOS, null, accion.name())).get(0);
    }

    private static void ejecutarSql(String sql) throws SQLException {
        try (Connection conn = Database.getConnection(); Statement st = conn.createStatement()) {
            st.executeUpdate(sql);
        }
    }

    // --- Usuarios ---

    @Test
    void elAdministradorInicialQuedaRegistradoPorSiMismo() {
        EventoAuditoria e = ultima(AccionAuditada.USUARIO_CREADO);
        assertEquals("admin", e.usuario());
        assertEquals("usuario: admin; rol: ADMIN; vencimiento: no vence", e.valorNuevo());
    }

    @Test
    void cadaAccionSobreUsuariosQuedaAuditada() {
        Usuario vendedor = new Usuario("vendedor", Rol.VENDEDOR);
        usuarios.crear(vendedor, CLAVE, 1);
        int id = vendedor.getId();
        usuarios.cambiarRol(id, Rol.ADMIN, 1);
        usuarios.cambiarRol(id, Rol.VENDEDOR, 1);
        usuarios.cambiarVencimiento(id, LocalDate.now().plusDays(10), 1);
        usuarios.desactivar(id, 1);
        usuarios.reactivar(id, 1);
        usuarios.restablecerContrasena(id, CLAVE_RESTABLECIDA, 1);
        usuarios.cambiarContrasena(id, CLAVE_RESTABLECIDA, CLAVE_NUEVA);

        assertEquals(2, cuantas(AccionAuditada.USUARIO_CREADO));   // el admin y el vendedor
        assertEquals(2, cuantas(AccionAuditada.ROL_CAMBIADO));
        assertEquals("rol: VENDEDOR", ultima(AccionAuditada.ROL_CAMBIADO).valorNuevo());
        assertEquals("vencimiento: no vence", ultima(AccionAuditada.VENCIMIENTO_CAMBIADO).valorAnterior());
        assertEquals("activo: no", ultima(AccionAuditada.USUARIO_DESACTIVADO).valorNuevo());
        assertEquals("activo: sí", ultima(AccionAuditada.USUARIO_REACTIVADO).valorNuevo());
        assertEquals(1, cuantas(AccionAuditada.CONTRASENA_RESTABLECIDA));

        // El cambio de la propia contraseña lo hace la propia persona
        EventoAuditoria cambio = ultima(AccionAuditada.CONTRASENA_CAMBIADA);
        assertEquals("vendedor", cambio.usuario());
        assertEquals(id, cambio.entidadId());
    }

    @Test
    void unCambioQueNoCambiaNadaNoSeAudita() {
        Usuario vendedor = new Usuario("vendedor", Rol.VENDEDOR);
        usuarios.crear(vendedor, CLAVE, 1);
        usuarios.cambiarRol(vendedor.getId(), Rol.VENDEDOR, 1);
        usuarios.cambiarVencimiento(vendedor.getId(), null, 1);
        usuarios.reactivar(vendedor.getId(), 1);   // ya estaba activo
        assertEquals(0, cuantas(AccionAuditada.ROL_CAMBIADO));
        assertEquals(0, cuantas(AccionAuditada.VENCIMIENTO_CAMBIADO));
        assertEquals(0, cuantas(AccionAuditada.USUARIO_REACTIVADO));
    }

    @Test
    void lasCuentasVencidasLasDesactivaElSistema() throws SQLException {
        Usuario vendedor = new Usuario("vendedor", Rol.VENDEDOR);
        usuarios.crear(vendedor, CLAVE, 1);
        ejecutarSql("UPDATE usuarios SET vence_el = date('now', 'localtime', '-1 day') WHERE id = " + vendedor.getId());
        usuarios.autenticar("vendedor", CLAVE);

        EventoAuditoria e = ultima(AccionAuditada.CUENTA_VENCIDA);
        assertEquals("Sistema", e.usuario());
        assertEquals(vendedor.getId(), e.entidadId());
        assertTrue(e.valorNuevo().contains("activo: no"));
    }

    // Seguridad: ni las contraseñas ni sus hashes llegan nunca a la auditoría
    @Test
    void laAuditoriaNuncaGuardaContrasenasNiHashes() {
        Usuario vendedor = new Usuario("vendedor", Rol.VENDEDOR);
        usuarios.crear(vendedor, CLAVE, 1);
        usuarios.restablecerContrasena(vendedor.getId(), CLAVE_RESTABLECIDA, 1);
        usuarios.cambiarContrasena(vendedor.getId(), CLAVE_RESTABLECIDA, CLAVE_NUEVA);

        assertTrue(numero("SELECT COUNT(*) FROM auditoria") >= 4);
        for (String secreto : List.of(CLAVE, CLAVE_NUEVA, CLAVE_RESTABLECIDA, "$2")) {
            assertEquals(0, numero("SELECT COUNT(*) FROM auditoria WHERE instr(COALESCE(valor_anterior, ''), ?) > 0 "
                    + "OR instr(COALESCE(valor_nuevo, ''), ?) > 0", secreto, secreto), "apareció: " + secreto);
        }
        assertEquals(0, numero("SELECT COUNT(*) FROM auditoria WHERE valor_anterior LIKE '%hash%' "
                + "OR valor_nuevo LIKE '%hash%' OR valor_nuevo LIKE '%contrase%'"));
    }

    // --- Parámetros ---

    @Test
    void soloSeAuditanLosParametrosQueCambiaron() {
        ConfiguracionDAO configuracion = new ConfiguracionDAO();
        configuracion.guardar(Parametros.porDefecto(), 1);   // nada cambió
        assertEquals(0, cuantas(AccionAuditada.PARAMETROS_CAMBIADOS));

        configuracion.guardar(new Parametros(20, false, false, true, false, 15, Rotacion.SEMANAL), 1);
        EventoAuditoria e = ultima(AccionAuditada.PARAMETROS_CAMBIADOS);
        assertEquals("largo mínimo: 15; exigir número: no; rotación: MENSUAL", e.valorAnterior());
        assertEquals("largo mínimo: 20; exigir número: sí; rotación: SEMANAL", e.valorNuevo());
    }

    // --- Catálogo ---

    @Test
    void altasEdicionesYBajasDelCatalogo() {
        Categoria bebidas = new Categoria("Bebidas");
        categorias.insertar(bebidas, 1);
        Categoria editada = new Categoria("Bebidas frías");
        editada.setId(bebidas.getId());
        categorias.actualizar(editada, 1);
        assertEquals("nombre: Bebidas", ultima(AccionAuditada.CATEGORIA_EDITADA).valorAnterior());

        Proveedor proveedor = new Proveedor("Distribuidora", "021 555 000");
        proveedores.insertar(proveedor, 1);
        assertEquals("nombre: Distribuidora; teléfono: 021 555 000",
                ultima(AccionAuditada.PROVEEDOR_CREADO).valorNuevo());
        proveedores.eliminar(proveedor.getId(), 1);
        assertEquals("nombre: Distribuidora; teléfono: 021 555 000",
                ultima(AccionAuditada.PROVEEDOR_ELIMINADO).valorAnterior());

        Producto agua = new Producto("Agua", 5000, 2, bebidas.getId(), null);
        productos.insertar(agua, 1);
        assertEquals("nombre: Agua; precio: Gs. 5.000; stock mínimo: 2; categoría: Bebidas frías; "
                + "proveedor: (sin proveedor)", ultima(AccionAuditada.PRODUCTO_CREADO).valorNuevo());

        productos.eliminar(agua.getId(), 1);
        assertTrue(ultima(AccionAuditada.PRODUCTO_ELIMINADO).valorAnterior().startsWith("nombre: Agua; precio: Gs. 5.000"));
        categorias.eliminar(bebidas.getId(), 1);
        assertEquals("nombre: Bebidas frías", ultima(AccionAuditada.CATEGORIA_ELIMINADA).valorAnterior());
    }

    // "Sobre" muestra el nombre que tenía el registro en ese momento, aunque después se
    // renombre o se borre
    @Test
    void cadaFilaGuardaElNombreQueTeniaElRegistro() {
        Categoria bebidas = new Categoria("Bebidas");
        categorias.insertar(bebidas, 1);
        Producto agua = new Producto("Agua", 5000, 2, bebidas.getId(), null);
        productos.insertar(agua, 1);
        Producto renombrado = new Producto("Agua mineral", 5000, 2, bebidas.getId(), null);
        renombrado.setId(agua.getId());
        productos.actualizar(renombrado, 1);
        productos.eliminar(agua.getId(), 1);

        assertEquals("Agua", ultima(AccionAuditada.PRODUCTO_CREADO).entidadNombre());
        assertEquals("Agua mineral", ultima(AccionAuditada.PRODUCTO_EDITADO).entidadNombre());
        EventoAuditoria baja = ultima(AccionAuditada.PRODUCTO_ELIMINADO);
        assertEquals("Agua mineral", baja.entidadNombre());
        assertEquals("Agua mineral (producto " + agua.getId() + ")", AuditoriaView.sobre(baja));
        assertEquals("admin (usuario 1)", AuditoriaView.sobre(ultima(AccionAuditada.USUARIO_CREADO)));
        // Una acción que no es sobre un registro (cerrar sesión): columna vacía
        assertEquals("", AuditoriaView.sobre(
                new EventoAuditoria(0, "", "", AccionAuditada.SESION_CERRADA, null, null, null, null, null)));
    }

    // Filas sin el nombre guardado (anteriores a esa columna): el nombre actual si el registro
    // existe; si no, "producto 99" como antes
    @Test
    void sinNombreGuardadoSeUsaElActualOLaReferencia() throws SQLException {
        Categoria bebidas = new Categoria("Bebidas");
        categorias.insertar(bebidas, 1);
        ejecutarSql("INSERT INTO auditoria (usuario_id, accion, entidad, entidad_id) VALUES "
                + "(1, 'CATEGORIA_EDITADA', 'categoría', " + bebidas.getId() + "), "
                + "(1, 'PRODUCTO_EDITADO', 'producto', 99)");
        List<EventoAuditoria> filas = auditoria.listar(FiltroRegistros.sinFiltros());
        assertEquals("producto 99", AuditoriaView.sobre(filas.get(0)));
        assertEquals("Bebidas (categoría " + bebidas.getId() + ")", AuditoriaView.sobre(filas.get(1)));
    }

    // El precio va en su propia fila (para poder filtrarlo); el resto, en PRODUCTO_EDITADO
    @Test
    void elCambioDePrecioQuedaAparte() {
        Categoria bebidas = new Categoria("Bebidas");
        categorias.insertar(bebidas, 1);
        Producto agua = new Producto("Agua", 5000, 2, bebidas.getId(), null);
        productos.insertar(agua, 1);

        Producto soloPrecio = new Producto("Agua", 5500, 2, bebidas.getId(), null);
        soloPrecio.setId(agua.getId());
        productos.actualizar(soloPrecio, 1);
        EventoAuditoria precio = ultima(AccionAuditada.PRECIO_CAMBIADO);
        assertEquals("precio: Gs. 5.000", precio.valorAnterior());
        assertEquals("precio: Gs. 5.500", precio.valorNuevo());
        assertEquals(0, cuantas(AccionAuditada.PRODUCTO_EDITADO));

        Producto otroNombre = new Producto("Agua mineral", 5500, 3, bebidas.getId(), null);
        otroNombre.setId(agua.getId());
        productos.actualizar(otroNombre, 1);
        assertEquals(1, cuantas(AccionAuditada.PRECIO_CAMBIADO));
        assertEquals("nombre: Agua mineral; stock mínimo: 3", ultima(AccionAuditada.PRODUCTO_EDITADO).valorNuevo());

        productos.actualizar(otroNombre, 1);   // sin cambios: nada nuevo
        assertEquals(1, cuantas(AccionAuditada.PRODUCTO_EDITADO));
    }

    // Una baja que la base rechaza (la categoría tiene productos) no deja auditoría
    @Test
    void unaBajaRechazadaNoSeAudita() {
        Categoria bebidas = new Categoria("Bebidas");
        categorias.insertar(bebidas, 1);
        productos.insertar(new Producto("Agua", 5000, 2, bebidas.getId(), null), 1);
        assertThrows(RuntimeException.class, () -> categorias.eliminar(bebidas.getId(), 1));
        assertEquals(0, cuantas(AccionAuditada.CATEGORIA_ELIMINADA));
    }

    // El cambio y su auditoría van en la misma transacción: si la auditoría falla, el cambio
    // tampoco se guarda
    @Test
    void siLaAuditoriaFallaElCambioSeDeshace() throws SQLException {
        Categoria bebidas = new Categoria("Bebidas");
        categorias.insertar(bebidas, 1);
        // Otro ADMIN: al único no se lo puede desactivar, falle o no la auditoría
        usuarios.crear(new Usuario("segundo", Rol.ADMIN), CLAVE, 1);
        int segundo = numero("SELECT id FROM usuarios WHERE username = 'segundo'");
        ejecutarSql("CREATE TRIGGER falla_auditoria BEFORE INSERT ON auditoria "
                + "BEGIN SELECT RAISE(ABORT, 'falla a propósito'); END");

        Categoria editada = new Categoria("Bebidas frías");
        editada.setId(bebidas.getId());
        assertThrows(RuntimeException.class, () -> categorias.actualizar(editada, 1));
        assertEquals("Bebidas", texto("SELECT nombre FROM categorias WHERE id = ?", bebidas.getId()));

        assertThrows(RuntimeException.class, () -> categorias.insertar(new Categoria("Limpieza"), 1));
        assertEquals(0, numero("SELECT COUNT(*) FROM categorias WHERE nombre = 'Limpieza'"));

        RuntimeException e = assertThrows(RuntimeException.class, () -> usuarios.desactivar(segundo, 1));
        assertTrue(String.valueOf(e.getCause()).contains("falla a propósito"), "falla por otra causa: " + e);
        assertEquals(1, numero("SELECT activo FROM usuarios WHERE id = ?", segundo));
        assertThrows(RuntimeException.class,
                () -> usuarios.crear(new Usuario("vendedor", Rol.VENDEDOR), CLAVE, 1));
        assertEquals(0, numero("SELECT COUNT(*) FROM usuarios WHERE username = 'vendedor'"));
    }

    // --- La tabla no se modifica ---

    @Test
    void laAuditoriaNoSePuedeModificar() {
        SQLException ex = assertThrows(SQLException.class,
                () -> ejecutarSql("UPDATE auditoria SET valor_nuevo = 'otro'"));
        assertTrue(ex.getMessage().contains("no se puede modificar"));
    }

    @Test
    void laAuditoriaSoloSeBorraAlArchivar() throws SQLException {
        SQLException ex = assertThrows(SQLException.class, () -> ejecutarSql("DELETE FROM auditoria"));
        assertTrue(ex.getMessage().contains("solo se borra al archivarla"));

        // Con la marca de archivado (dentro de una transacción, como ArchivoRegistros) sí
        try (Connection conn = Database.getConnection(); Statement st = conn.createStatement()) {
            conn.setAutoCommit(false);
            st.executeUpdate("INSERT INTO archivado_en_curso (id) VALUES (1)");
            st.executeUpdate("DELETE FROM auditoria");
            st.executeUpdate("DELETE FROM archivado_en_curso");
            conn.commit();
        }
        assertEquals(0, numero("SELECT COUNT(*) FROM auditoria"));
    }

    // --- Acciones sin cambio de datos ---

    @Test
    void accionesSinCambioDeDatos() {
        auditoria.registrar(1, AccionAuditada.SESION_CERRADA, null);
        auditoria.registrar(1, AccionAuditada.EXPORTACION_CSV, "tabla: productos; filas: 3; archivo: /tmp/p.csv");
        assertEquals(1, cuantas(AccionAuditada.SESION_CERRADA));
        assertEquals("tabla: productos; filas: 3; archivo: /tmp/p.csv",
                ultima(AccionAuditada.EXPORTACION_CSV).valorNuevo());
    }

    // --- Filtros ---

    private static void auditoriaConFecha(String fecha, Integer usuarioId, AccionAuditada accion) throws SQLException {
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO auditoria (fecha, usuario_id, accion) VALUES (?, ?, ?)")) {
            ps.setString(1, fecha);
            ps.setObject(2, usuarioId);
            ps.setString(3, accion.name());
            ps.executeUpdate();
        }
    }

    @Test
    void filtrosDeLaAuditoria() throws SQLException {
        auditoriaConFecha("2020-11-30 23:59:59", 1, AccionAuditada.SESION_CERRADA);
        auditoriaConFecha("2020-12-01 00:00:00", null, AccionAuditada.CUENTA_VENCIDA);
        auditoriaConFecha("2020-12-15 10:00:00", 1, AccionAuditada.SESION_EXPIRADA);

        LocalDate primero = LocalDate.of(2020, 12, 1);
        LocalDate quince = LocalDate.of(2020, 12, 15);
        // "hasta" incluye todo ese día
        assertEquals(2, auditoria.listar(new FiltroRegistros(primero, quince, Quien.TODOS, null, null)).size());
        assertEquals(1, auditoria.listar(new FiltroRegistros(null, LocalDate.of(2020, 11, 30), Quien.TODOS, null, null)).size());
        // Sistema
        List<EventoAuditoria> sistema = auditoria.listar(new FiltroRegistros(null, null, Quien.NINGUNO, null, null));
        assertEquals(1, sistema.size());
        assertEquals("Sistema", sistema.get(0).usuario());
        // Por acción y usuario
        assertEquals(1, auditoria.listar(new FiltroRegistros(null, null, Quien.UNO, 1,
                AccionAuditada.SESION_EXPIRADA.name())).size());
        assertEquals(0, auditoria.listar(new FiltroRegistros(null, null, Quien.UNO, 99, null)).size());
        // Lo más reciente primero
        List<EventoAuditoria> todas = auditoria.listar(FiltroRegistros.sinFiltros());
        assertTrue(todas.get(0).id() > todas.get(todas.size() - 1).id());
    }

    @Test
    void filtrosDeLosAccesos() {
        usuarios.autenticar("admin", CLAVE);
        usuarios.autenticar("admin", "incorrecta incorrecta");
        usuarios.autenticar("nadie", CLAVE);

        assertEquals(3, auditoria.listarAccesos(FiltroRegistros.sinFiltros()).size());
        List<EventoAcceso> fallidos = auditoria.listarAccesos(
                new FiltroRegistros(null, null, Quien.UNO, 1, "CONTRASENA_INCORRECTA"));
        assertEquals(1, fallidos.size());
        assertEquals("admin", fallidos.get(0).usuarioIntentado());
        List<EventoAcceso> inexistentes = auditoria.listarAccesos(
                new FiltroRegistros(null, null, Quien.NINGUNO, null, null));
        assertEquals(1, inexistentes.size());
        assertEquals(RegistroAccesoDAO.USUARIO_DESCONOCIDO, inexistentes.get(0).usuarioIntentado());
    }

    // Los resultados de acceso se muestran con tildes
    @Test
    void textoDeLosResultados() {
        assertEquals("Contraseña incorrecta", AuditoriaView.textoResultado("CONTRASENA_INCORRECTA"));
        assertEquals("Código incorrecto", AuditoriaView.textoResultado("CODIGO_INCORRECTO"));
        assertEquals("Bloqueo activado", AuditoriaView.textoResultado("BLOQUEO_ACTIVADO"));
    }

    @Test
    void elFiltroValidaSusDatos() {
        assertThrows(IllegalArgumentException.class,
                () -> new FiltroRegistros(LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 1), Quien.TODOS, null, null));
        assertThrows(IllegalArgumentException.class, () -> new FiltroRegistros(null, null, Quien.UNO, null, null));
        assertNull(FiltroRegistros.sinFiltros().accion());
    }
}

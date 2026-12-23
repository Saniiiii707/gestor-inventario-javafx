package com.inventario.controlador;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.dao.Database;
import com.inventario.modelo.Rol;
import com.inventario.modelo.Usuario;
import com.inventario.util.ReportePdf.Columna;
import com.inventario.util.ReportePdf.Reporte;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

// El recorrido de los reportes PDF sin abrir ventanas: el "diálogo de archivo" devuelve una ruta (y
// mientras está "abierto" puede pasar algo) y los avisos se guardan en una lista.
class GenerarReportePdfTest {

    @TempDir
    Path carpeta;

    private final Sesiones sesiones = new Sesiones();
    private final Usuario usuario = new Usuario(1, "admin", Rol.ADMIN, true);
    // Cada aviso, con cuántos reportes había auditados al mostrarse
    private final List<String> avisos = new ArrayList<>();
    private Path destino;

    @BeforeEach
    void crearBase() throws Exception {
        Path datos = Files.createDirectory(carpeta.resolve("datos"));
        Database.configurar(datos.resolve("prueba.db"));
        Database.inicializar(datos.resolve("antes-precio-enteros.db"));
        try (Connection conn = Database.getConnection(); Statement st = conn.createStatement()) {
            st.executeUpdate("INSERT OR IGNORE INTO usuarios (id, username, password_hash, rol) "
                    + "VALUES (1, 'admin', 'x', 'ADMIN')");
        }
        destino = carpeta.resolve("reporte.pdf");
    }

    private static Reporte reporte(LocalDateTime ahora) {
        return new Reporte("Prueba", "admin", ahora, List.of("Filtros: ninguno"),
                List.of(new Columna("Nombre", 1, false)), List.of(List.of("dato privado \u4E2D")), List.of());
    }

    private void generar(Runnable conElDialogoAbierto, Function<LocalDateTime, Reporte> armar) {
        GenerarReportePdf.generar(usuario, sesiones, sesiones.actual(), () -> {
            conElDialogoAbierto.run();
            return destino;
        }, armar, (tipo, texto) -> avisos.add(tipo + " (auditados: " + auditados().size() + ") " + texto));
    }

    private static List<String> auditados() {
        List<String> detalles = new ArrayList<>();
        try (Connection conn = Database.getConnection(); Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT valor_nuevo FROM auditoria WHERE accion = 'REPORTE_PDF'")) {
            while (rs.next()) {
                detalles.add(rs.getString(1));
            }
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
        return detalles;
    }

    private void noSeGuardoNiSeAudito() {
        assertFalse(Files.exists(destino));
        assertEquals(List.of(), auditados());
    }

    @Test
    void guardaAuditaUnaVezSinLosDatosYDespuesAvisa() throws Exception {
        generar(() -> { }, GenerarReportePdfTest::reporte);
        assertTrue(Files.size(destino) > 0);
        assertEquals(List.of("reporte: Prueba; Filtros: ninguno; filas: 1; archivo: " + destino), auditados());
        assertEquals(1, avisos.size());
        assertTrue(avisos.get(0).startsWith("WARNING (auditados: 1)"), avisos.get(0));
        assertTrue(avisos.get(0).contains("U+4E2D (1)"), avisos.get(0));
    }

    @Test
    void sinPermisoAvisaYLoRechaza() {
        List<String> textos = new ArrayList<>();
        assertTrue(GenerarReportePdf.tienePermiso(usuario, (tipo, texto) -> textos.add(texto)));
        assertEquals(List.of(), textos);
        usuario.setRol(Rol.VENDEDOR);
        assertFalse(GenerarReportePdf.tienePermiso(usuario, (tipo, texto) -> textos.add(texto)));
        assertEquals(List.of("No tienes permiso para generar reportes."), textos);
    }

    @Test
    void siPierdeElPermisoConElDialogoAbiertoNoSeGuarda() {
        generar(() -> usuario.setRol(Rol.VENDEDOR), GenerarReportePdfTest::reporte);
        noSeGuardoNiSeAudito();
        assertEquals(List.of("WARNING (auditados: 0) No tienes permiso para generar reportes."), avisos);
    }

    @Test
    void siLaSesionVenceConElDialogoAbiertoNoSeGuardaNiSeAvisa() {
        generar(sesiones::terminar, GenerarReportePdfTest::reporte);
        noSeGuardoNiSeAudito();
        assertEquals(List.of(), avisos);
    }

    @Test
    void siSeCancelaNoPasaNada() {
        Path pedido = destino;
        destino = null;
        generar(() -> { }, ahora -> {
            throw new AssertionError("no debía armar el reporte");
        });
        destino = pedido;
        noSeGuardoNiSeAudito();
        assertEquals(List.of(), avisos);
    }

    @Test
    void siUnTotalDesbordaSeAvisaYNoSeGuarda() {
        generar(() -> { }, ahora -> {
            throw new ArithmeticException("long overflow");
        });
        noSeGuardoNiSeAudito();
        assertEquals(1, avisos.size());
        assertTrue(avisos.get(0).contains("Un total del reporte es demasiado grande"), avisos.get(0));
    }

    @Test
    void siNoSePuedeGuardarNoSeAudita() {
        destino = carpeta.resolve("no-existe").resolve("reporte.pdf");
        generar(() -> { }, GenerarReportePdfTest::reporte);
        noSeGuardoNiSeAudito();
        assertEquals(1, avisos.size());
        assertTrue(avisos.get(0).startsWith("ERROR (auditados: 0) No se pudo guardar"), avisos.get(0));
    }
}

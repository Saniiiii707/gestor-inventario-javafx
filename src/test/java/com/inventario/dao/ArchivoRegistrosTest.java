package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.modelo.AccionAuditada;
import com.inventario.modelo.Rotacion;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

// Paso 5: la rotación pasa a archivo/ los registros de periodos cerrados y recién después
// los borra de la base, exactamente los exportados.
class ArchivoRegistrosTest extends BaseTemporal {

    // 18/12/2026: con rotación mensual se archiva todo lo anterior al 01/12/2026
    private static final LocalDateTime AHORA = LocalDateTime.of(2026, 12, 18, 10, 15, 0);

    private Path archivo() {
        return carpeta.resolve("archivo");
    }

    private static void acceso(String fecha, String usuario) throws SQLException {
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO registro_accesos (fecha, usuario_intentado, usuario_id, resultado) "
                     + "VALUES (?, ?, 1, 'CORRECTO')")) {
            ps.setString(1, fecha);
            ps.setString(2, usuario);
            ps.executeUpdate();
        }
    }

    private static void auditoria(String fecha, String valorNuevo) throws SQLException {
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO auditoria (fecha, usuario_id, accion, valor_nuevo) VALUES (?, 1, 'SESION_CERRADA', ?)")) {
            ps.setString(1, fecha);
            ps.setString(2, valorNuevo);
            ps.executeUpdate();
        }
    }

    private List<Path> archivos() throws IOException {
        if (!Files.exists(archivo())) {
            return List.of();
        }
        try (Stream<Path> s = Files.list(archivo())) {
            return s.sorted().toList();
        }
    }

    @Test
    void archivaLoDeLosPeriodosCerradosYConservaLoActual() throws Exception {
        acceso("2026-10-05 09:00:00", "ana");
        acceso("2026-11-30 23:59:59", "ana");
        acceso("2026-12-01 00:00:00", "ana");   // periodo actual: se queda
        auditoria("2026-11-02 08:00:00", "viejo");
        auditoria("2026-12-17 08:00:00", "actual");

        List<ArchivoRegistros.Resultado> hechos = ArchivoRegistros.archivar(archivo(), Rotacion.MENSUAL, AHORA);

        assertEquals(2, hechos.size());
        ArchivoRegistros.Resultado accesos = hechos.get(0);
        assertEquals("registro_accesos", accesos.tabla());
        assertEquals(2, accesos.filas());
        assertEquals("registro_accesos-hasta-2026-12-01-20261218-101500.csv", accesos.archivo().getFileName().toString());

        // En la base queda solo lo del periodo actual
        assertEquals(1, numero("SELECT COUNT(*) FROM registro_accesos"));
        assertEquals("2026-12-01 00:00:00", texto("SELECT fecha FROM registro_accesos"));
        assertEquals(1, numero("SELECT COUNT(*) FROM auditoria WHERE accion = 'SESION_CERRADA'"));
        assertEquals("actual", texto("SELECT valor_nuevo FROM auditoria WHERE accion = 'SESION_CERRADA'"));

        // El archivo: BOM, encabezado y las dos filas, separadas por ";"
        String contenido = Files.readString(accesos.archivo(), StandardCharsets.UTF_8);
        assertTrue(contenido.startsWith("\uFEFF\"id\";\"fecha\";\"usuario_intentado\";\"usuario_id\";\"resultado\"\r\n"));
        assertEquals(3, contenido.split("\r\n").length);
        assertTrue(contenido.contains(";\"2026-10-05 09:00:00\";\"ana\";1;\"CORRECTO\"\r\n"));
        assertFalse(contenido.contains("2026-12-01"));

        // La SHA-256 corresponde al archivo y queda en la auditoría
        assertEquals(ArchivoRegistros.sha256(Files.readAllBytes(accesos.archivo())), accesos.sha256());
        assertEquals(2, numero("SELECT COUNT(*) FROM auditoria WHERE accion = ?", AccionAuditada.REGISTROS_ARCHIVADOS.name()));
        assertEquals(1, numero("SELECT COUNT(*) FROM auditoria WHERE accion = 'REGISTROS_ARCHIVADOS' "
                + "AND valor_nuevo LIKE ? AND usuario_id IS NULL", "%sha256: " + accesos.sha256() + "%"));

        // No quedan temporales
        assertTrue(archivos().stream().noneMatch(p -> p.toString().endsWith(".tmp")));
    }

    @Test
    void sinNadaQueArchivarNoCreaArchivos() throws Exception {
        acceso("2026-12-10 09:00:00", "ana");
        assertTrue(ArchivoRegistros.archivar(archivo(), Rotacion.MENSUAL, AHORA).isEmpty());
        assertTrue(archivos().isEmpty());
        assertEquals(1, numero("SELECT COUNT(*) FROM registro_accesos"));
    }

    @Test
    void cadaRotacionTieneSuCorte() throws Exception {
        acceso("2026-12-13 09:00:00", "domingo");   // antes del lunes 14
        acceso("2026-12-14 09:00:00", "lunes");
        acceso("2026-12-17 09:00:00", "ayer");
        acceso("2026-12-18 09:00:00", "hoy");

        ArchivoRegistros.archivar(archivo(), Rotacion.MENSUAL, AHORA);
        assertEquals(4, numero("SELECT COUNT(*) FROM registro_accesos"));
        ArchivoRegistros.archivar(archivo(), Rotacion.SEMANAL, AHORA);
        assertEquals(3, numero("SELECT COUNT(*) FROM registro_accesos"));
        ArchivoRegistros.archivar(archivo(), Rotacion.DIARIA, AHORA);
        assertEquals(1, numero("SELECT COUNT(*) FROM registro_accesos"));
        assertEquals("hoy", texto("SELECT usuario_intentado FROM registro_accesos"));
    }

    // Se borra exactamente lo exportado: todas las filas con id hasta el máximo, aunque alguna
    // del medio tenga una fecha posterior (por ejemplo, si cambió la hora de la PC)
    @Test
    void borraExactamenteLasFilasExportadas() throws Exception {
        acceso("2026-11-01 09:00:00", "uno");
        acceso("2026-12-10 09:00:00", "dos");   // fecha del periodo actual pero id menor
        acceso("2026-11-02 09:00:00", "tres");
        acceso("2026-12-11 09:00:00", "cuatro");

        ArchivoRegistros.Resultado r = ArchivoRegistros.archivar(archivo(), Rotacion.MENSUAL, AHORA).get(0);
        assertEquals(3, r.filas());
        String contenido = Files.readString(r.archivo(), StandardCharsets.UTF_8);
        assertTrue(contenido.contains(";\"dos\";"));   // se exportó, por eso se borró
        assertEquals(1, numero("SELECT COUNT(*) FROM registro_accesos"));
        assertEquals("cuatro", texto("SELECT usuario_intentado FROM registro_accesos"));
    }

    @Test
    void elArchivoTieneLaMismaProteccionQueElCsv() throws Exception {
        auditoria("2026-11-02 08:00:00", "=HYPERLINK(\"http://x\")");
        auditoria("2026-11-02 08:00:01", "con; punto y coma");
        ArchivoRegistros.Resultado r = ArchivoRegistros.archivar(archivo(), Rotacion.MENSUAL, AHORA).get(0);
        String contenido = Files.readString(r.archivo(), StandardCharsets.UTF_8);
        assertTrue(contenido.contains("\"'=HYPERLINK(\"\"http://x\"\")\""));
        assertTrue(contenido.contains("\"con; punto y coma\""));
    }

    @Test
    void carpetaYArchivosSoloParaElDueno() throws Exception {
        if (!FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            return;   // Windows: no hay permisos POSIX
        }
        acceso("2026-11-01 09:00:00", "ana");
        ArchivoRegistros.Resultado r = ArchivoRegistros.archivar(archivo(), Rotacion.MENSUAL, AHORA).get(0);
        assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(archivo())));
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(r.archivo())));
    }

    // Dos archivados en el mismo segundo: el segundo archivo no pisa al primero
    @Test
    void nuncaPisaUnArchivoExistente() throws Exception {
        acceso("2026-11-01 09:00:00", "uno");
        Path primero = ArchivoRegistros.archivar(archivo(), Rotacion.MENSUAL, AHORA).get(0).archivo();
        String contenidoPrimero = Files.readString(primero, StandardCharsets.UTF_8);

        acceso("2026-11-01 10:00:00", "dos");
        Path segundo = ArchivoRegistros.archivar(archivo(), Rotacion.MENSUAL, AHORA).get(0).archivo();
        assertEquals("registro_accesos-hasta-2026-12-01-20261218-101500-2.csv", segundo.getFileName().toString());
        assertEquals(contenidoPrimero, Files.readString(primero, StandardCharsets.UTF_8));
    }

    // Si no se puede escribir el archivo, no se borra nada de la base
    @Test
    void siNoSePuedeEscribirNoSeBorraNada() throws Exception {
        acceso("2026-11-01 09:00:00", "uno");
        auditoria("2026-11-02 08:00:00", "viejo");
        Files.writeString(archivo(), "esto es un archivo, no una carpeta");

        assertThrows(IOException.class, () -> ArchivoRegistros.archivar(archivo(), Rotacion.MENSUAL, AHORA));
        assertEquals(1, numero("SELECT COUNT(*) FROM registro_accesos"));
        assertEquals(1, numero("SELECT COUNT(*) FROM auditoria"));
    }

    // Si falla el borrado (aquí, un trigger que lo impide), el archivo queda y la base no cambia.
    // Al próximo intento se vuelve a exportar: nada se pierde.
    @Test
    void siFallaElBorradoLaBaseQuedaIgual() throws Exception {
        acceso("2026-11-01 09:00:00", "uno");
        try (Connection conn = Database.getConnection(); var st = conn.createStatement()) {
            st.executeUpdate("CREATE TRIGGER no_borrar BEFORE DELETE ON registro_accesos "
                    + "BEGIN SELECT RAISE(ABORT, 'no'); END");
        }
        assertThrows(RuntimeException.class, () -> ArchivoRegistros.archivar(archivo(), Rotacion.MENSUAL, AHORA));
        assertEquals(1, numero("SELECT COUNT(*) FROM registro_accesos"));
        assertEquals(0, numero("SELECT COUNT(*) FROM auditoria WHERE accion = 'REGISTROS_ARCHIVADOS'"));
        assertEquals(0, numero("SELECT COUNT(*) FROM archivado_en_curso"));
        assertEquals(1, archivos().size());
    }
}

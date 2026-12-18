package com.inventario.dao;

import com.inventario.modelo.AccionAuditada;
import com.inventario.modelo.Rotacion;
import com.inventario.util.Csv;
import com.inventario.util.RutasApp;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

// Rotación de auditoria y registro_accesos (paso 5): los registros de los periodos ya cerrados
// pasan de la base a archivos CSV en la carpeta archivo/. En este orden, para no perder nada:
//   1. Se elige el id máximo a archivar (el último registro anterior al inicio del periodo).
//   2. Se escriben TODAS las filas con id <= ese máximo en un .tmp y se fuerza al disco.
//   3. Se relee el archivo y se compara byte a byte con lo que se quiso escribir.
//   4. Se le da su nombre final (renombrado atómico) y se calcula su SHA-256.
//   5. Recién entonces, en una transacción, se borran exactamente esas filas (id <= máximo) y
//      se audita REGISTROS_ARCHIVADOS con la SHA-256. Si se borra otra cantidad, rollback.
// Si algo falla, la base no se toca. Los archivos nunca se borran automáticamente.
public final class ArchivoRegistros {

    public record Resultado(String tabla, int filas, Path archivo, String sha256) { }

    // Todo el SQL es fijo (sin concatenar): una entrada por tabla
    private record Tabla(String nombre, String sqlMaximo, String sqlFilas, String sqlBorrar, boolean protegida) { }

    private static final List<Tabla> TABLAS = List.of(
        new Tabla("registro_accesos",
            "SELECT MAX(id) FROM registro_accesos WHERE fecha < ?",
            "SELECT id, fecha, usuario_intentado, usuario_id, resultado FROM registro_accesos "
                + "WHERE id <= ? ORDER BY id",
            "DELETE FROM registro_accesos WHERE id <= ?",
            false),
        new Tabla("auditoria",
            "SELECT MAX(id) FROM auditoria WHERE fecha < ?",
            "SELECT a.id, a.fecha, a.usuario_id, u.username AS usuario, a.accion, a.entidad, a.entidad_id, "
                + "a.entidad_nombre, a.valor_anterior, a.valor_nuevo FROM auditoria a LEFT JOIN usuarios u ON u.id = a.usuario_id "
                + "WHERE a.id <= ? ORDER BY a.id",
            "DELETE FROM auditoria WHERE id <= ?",
            true)   // el trigger auditoria_sin_delete exige la fila de archivado_en_curso
    );

    private ArchivoRegistros() { }

    // Archiva lo anterior al inicio del periodo actual. Devuelve lo que archivó (vacío si no
    // había nada). Lanza IOException o RuntimeException si algo falla; en ese caso la base
    // de esa tabla queda como estaba.
    public static List<Resultado> archivar(Path carpeta, Rotacion rotacion, LocalDateTime ahora) throws IOException {
        LocalDate corte = rotacion.inicioDelPeriodo(ahora.toLocalDate());
        List<Resultado> hechos = new ArrayList<>();
        for (Tabla tabla : TABLAS) {
            Resultado r = archivarTabla(tabla, carpeta, corte, ahora);
            if (r != null) {
                hechos.add(r);
            }
        }
        return hechos;
    }

    private static Resultado archivarTabla(Tabla tabla, Path carpeta, LocalDate corte, LocalDateTime ahora)
            throws IOException {
        // 1. Hasta qué id se archiva
        Long maximo = idMaximo(tabla, corte);
        if (maximo == null) {
            return null;   // nada de periodos cerrados
        }
        // 2. Las filas, ya convertidas en texto CSV
        Filas filas = leerFilas(tabla, maximo);
        byte[] contenido = filas.texto().getBytes(StandardCharsets.UTF_8);

        RutasApp.crearCarpetaPrivada(carpeta);
        Path destino = nombreLibre(carpeta, tabla.nombre() + "-hasta-" + corte + "-"
                + ahora.format(CopiasSeguridad.SELLO));
        Path temporal = temporalDe(destino);
        try {
            escribir(temporal, contenido);
            // 3. Releer y comparar: si el disco no guardó exactamente esto, no se borra nada
            byte[] leido = Files.readAllBytes(temporal);
            if (!Arrays.equals(contenido, leido)) {
                throw new IOException("El archivo " + temporal.getFileName() + " no coincide con lo escrito.");
            }
            // 4. Nombre final. El nombre lleva fecha y hora y nombreLibre evita uno existente.
            Files.move(temporal, destino, StandardCopyOption.ATOMIC_MOVE);
            String sha256 = sha256(leido);
            // 5. Borrar exactamente lo exportado, con su auditoría
            borrar(tabla, maximo, filas.cantidad(), corte, destino, sha256);
            return new Resultado(tabla.nombre(), filas.cantidad(), destino, sha256);
        } finally {
            Files.deleteIfExists(temporal);   // solo queda si algo falló antes de renombrar
        }
    }

    private static Long idMaximo(Tabla tabla, LocalDate corte) {
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(tabla.sqlMaximo())) {
            ps.setString(1, AuditoriaDAO.inicioDelDia(corte));
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                long valor = rs.getLong(1);
                return rs.wasNull() ? null : valor;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al buscar los registros de " + tabla.nombre(), e);
        }
    }

    private record Filas(String texto, int cantidad) { }

    // Mismo formato que la exportación: ";" como separador, BOM UTF-8 y Csv.celda (que protege
    // contra la inyección de fórmulas)
    private static Filas leerFilas(Tabla tabla, long maximo) {
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(tabla.sqlFilas())) {
            ps.setLong(1, maximo);
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData meta = rs.getMetaData();
                int columnas = meta.getColumnCount();
                StringBuilder texto = new StringBuilder("\uFEFF");
                List<String> celdas = new ArrayList<>();
                for (int i = 1; i <= columnas; i++) {
                    celdas.add(Csv.celda(meta.getColumnLabel(i)));
                }
                texto.append(String.join(";", celdas)).append("\r\n");
                int cantidad = 0;
                while (rs.next()) {
                    celdas.clear();
                    for (int i = 1; i <= columnas; i++) {
                        celdas.add(Csv.celda(rs.getObject(i)));
                    }
                    texto.append(String.join(";", celdas)).append("\r\n");
                    cantidad++;
                }
                return new Filas(texto.toString(), cantidad);
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer los registros de " + tabla.nombre(), e);
        }
    }

    // Si ya existe un archivo con ese nombre (dos archivados en el mismo segundo), agrega -2, -3...
    private static Path nombreLibre(Path carpeta, String base) {
        Path candidato = carpeta.resolve(base + ".csv");
        int n = 2;
        while (Files.exists(candidato) || Files.exists(temporalDe(candidato))) {
            candidato = carpeta.resolve(base + "-" + n + ".csv");
            n++;
        }
        return candidato;
    }

    private static Path temporalDe(Path archivo) {
        return archivo.resolveSibling(archivo.getFileName() + ".tmp");
    }

    // Crea el archivo nuevo (falla si ya existe), lo deja solo para el dueño y lo fuerza al disco
    private static void escribir(Path archivo, byte[] contenido) throws IOException {
        Files.createFile(archivo);
        RutasApp.soloDueno(archivo);
        try (FileChannel canal = FileChannel.open(archivo, StandardOpenOption.WRITE)) {
            ByteBuffer buffer = ByteBuffer.wrap(contenido);
            while (buffer.hasRemaining()) {
                canal.write(buffer);
            }
            canal.force(true);
        }
    }

    static String sha256(byte[] contenido) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contenido));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);   // toda JVM debe tenerlo
        }
    }

    private static void borrar(Tabla tabla, long maximo, int esperadas, LocalDate corte, Path archivo,
                               String sha256) {
        Transaccion.ejecutar("Error al borrar los registros archivados de " + tabla.nombre(), conn -> {
            if (tabla.protegida()) {
                try (Statement st = conn.createStatement()) {
                    st.executeUpdate("INSERT INTO archivado_en_curso (id) VALUES (1)");
                }
            }
            try (PreparedStatement ps = conn.prepareStatement(tabla.sqlBorrar())) {
                ps.setLong(1, maximo);
                int borradas = ps.executeUpdate();
                if (borradas != esperadas) {
                    throw new IllegalStateException("Se iban a borrar " + esperadas + " registros de "
                            + tabla.nombre() + " y eran " + borradas + ". No se borró nada.");
                }
            }
            if (tabla.protegida()) {
                try (Statement st = conn.createStatement()) {
                    st.executeUpdate("DELETE FROM archivado_en_curso");
                }
            }
            AuditoriaDAO.registrar(conn, null, AccionAuditada.REGISTROS_ARCHIVADOS, null, null, null,
                    "tabla: " + tabla.nombre() + "; filas: " + esperadas + "; anteriores a: " + corte
                    + "; archivo: " + archivo.getFileName() + "; sha256: " + sha256);
        });
    }
}

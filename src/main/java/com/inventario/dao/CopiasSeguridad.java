package com.inventario.dao;

import com.inventario.util.RutasApp;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.logging.Logger;

// Copias de seguridad de la base con VACUUM INTO: SQLite escribe una copia consistente aunque
// haya cambios a medio guardar (copiar el archivo a mano podría dejar una copia corrupta).
public final class CopiasSeguridad {

    private static final Logger LOG = Logger.getLogger(CopiasSeguridad.class.getName());

    public static final int COPIAS_AUTOMATICAS = 10;   // se conservan las últimas N
    private static final String PREFIJO = "inventario-";
    private static final String EXTENSION = ".db";
    public static final DateTimeFormatter SELLO = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private CopiasSeguridad() {
    }

    // Antes la base se creaba en la carpeta desde donde se ejecutaba la app. Si la nueva ubicación
    // todavía no tiene base y la vieja sí, se copia una vez. La original no se toca.
    public static boolean migrarSiHaceFalta(Path antigua, Path nueva) throws SQLException, IOException {
        if (Files.exists(nueva) || !Files.isRegularFile(antigua)) {
            return false;
        }
        copiar(antigua, nueva);
        LOG.info("Base copiada desde " + antigua + " a " + nueva + ". La original quedó sin cambios.");
        return true;
    }

    // Copia al iniciar la app, antes de cualquier migración del esquema. Devuelve null si aún no hay base.
    public static Path copiaAutomatica(Path base, Path carpetaCopias) throws SQLException, IOException {
        if (!Files.isRegularFile(base)) {
            return null;
        }
        RutasApp.crearCarpetaPrivada(carpetaCopias);
        Path destino = carpetaCopias.resolve(PREFIJO + LocalDateTime.now().format(SELLO) + EXTENSION);
        copiar(base, destino);
        borrarAntiguas(carpetaCopias);
        LOG.info("Copia automática creada: " + destino);
        return destino;
    }

    // Copia la base a destino. Se escribe primero en un temporal al lado y luego se renombra,
    // para no dejar nunca un archivo de destino a medias ni borrar uno anterior si algo falla.
    public static void copiar(Path origen, Path destino) throws SQLException, IOException {
        Path temporal = destino.resolveSibling(destino.getFileName() + ".tmp");
        Files.deleteIfExists(temporal);   // VACUUM INTO falla si el archivo existe
        try {
            try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + origen);
                 PreparedStatement ps = conn.prepareStatement("VACUUM INTO ?")) {
                ps.setString(1, temporal.toString());
                ps.execute();
            }
            RutasApp.soloDueno(temporal);
            try {
                Files.move(temporal, destino, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporal, destino, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporal);
        }
    }

    // Deja solo las COPIAS_AUTOMATICAS más recientes. El nombre lleva la fecha, así que ordenar
    // por nombre es ordenar por fecha.
    private static void borrarAntiguas(Path carpetaCopias) throws IOException {
        List<Path> copias = new ArrayList<>();
        try (DirectoryStream<Path> archivos = Files.newDirectoryStream(carpetaCopias, PREFIJO + "*" + EXTENSION)) {
            archivos.forEach(copias::add);
        }
        copias.sort(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed());
        for (Path vieja : copias.subList(Math.min(COPIAS_AUTOMATICAS, copias.size()), copias.size())) {
            Files.deleteIfExists(vieja);
        }
    }
}

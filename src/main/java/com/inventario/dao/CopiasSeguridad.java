package com.inventario.dao;

import com.inventario.util.RutasApp;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Copias de seguridad de la base con VACUUM INTO: SQLite escribe una copia consistente aunque
// haya cambios a medio guardar (copiar el archivo a mano podría dejar una copia corrupta).
public final class CopiasSeguridad {

    private static final Logger LOG = Logger.getLogger(CopiasSeguridad.class.getName());

    public static final int COPIAS_AUTOMATICAS = 10;   // se conservan las últimas N
    private static final String PREFIJO = "inventario-";
    private static final String EXTENSION = ".db";
    // STRICT rechaza fechas que no existen, como 20260231
    public static final DateTimeFormatter SELLO =
            DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss").withResolverStyle(ResolverStyle.STRICT);
    // El nombre exacto de una copia automática. Una manual se llama "inventario-copia-...".
    private static final Pattern NOMBRE_AUTOMATICA =
            Pattern.compile(Pattern.quote(PREFIJO) + "([0-9]{8}-[0-9]{6})" + Pattern.quote(EXTENSION));

    private CopiasSeguridad() {
    }

    // Antes la base se creaba en la carpeta desde donde se ejecutaba la app. Si la nueva ubicación
    // todavía no tiene base y la vieja sí, se copia una vez. El contenido de la original no se toca,
    // pero se deja solo para el dueño: tiene los hashes de las contraseñas y podía estar en una
    // carpeta que otras cuentas pueden leer.
    public static boolean migrarSiHaceFalta(Path antigua, Path nueva) throws SQLException, IOException {
        if (Files.exists(nueva) || !Files.isRegularFile(antigua)) {
            return false;
        }
        copiar(antigua, nueva);
        try {
            RutasApp.soloDueno(antigua);
        } catch (IOException e) {
            // La copia ya está hecha: que no se puedan cambiar los permisos no impide seguir
            LOG.log(Level.WARNING, "No se pudieron restringir los permisos de la base original " + antigua, e);
        }
        LOG.info("Base copiada desde " + antigua + " a " + nueva + ". El contenido de la original quedó sin cambios.");
        return true;
    }

    // Copia al iniciar la app, antes de cualquier migración del esquema. Devuelve null si aún no hay base.
    public static Path copiaAutomatica(Path base, Path carpetaCopias) throws SQLException, IOException {
        return copiaAutomatica(base, carpetaCopias, LocalDateTime.now());
    }

    // Con la hora como dato, para poder probar un reloj adelantado o atrasado
    static Path copiaAutomatica(Path base, Path carpetaCopias, LocalDateTime ahora) throws SQLException, IOException {
        if (!Files.isRegularFile(base)) {
            return null;
        }
        RutasApp.crearCarpetaPrivada(carpetaCopias);
        Path destino = carpetaCopias.resolve(PREFIJO + ahora.format(SELLO) + EXTENSION);
        copiar(base, destino);
        borrarAntiguas(carpetaCopias, destino, ahora);
        LOG.info("Copia automática creada: " + destino);
        return destino;
    }

    // Copia la base a destino. Se escribe primero en un temporal al lado y luego se renombra,
    // para no dejar nunca un archivo de destino a medias ni borrar uno anterior si algo falla.
    public static void copiar(Path origen, Path destino) throws SQLException, IOException {
        Path temporal = crearTemporal(destino);
        try {
            try (Connection conn = abrir(origen);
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

    // Un archivo nuevo y vacío en la carpeta de destino, con nombre único: nunca pisa uno del usuario.
    // En Linux y macOS nace con permisos 600. VACUUM INTO acepta un archivo que ya existe si está vacío
    // (https://sqlite.org/lang_vacuum.html).
    static Path crearTemporal(Path destino) throws IOException {
        Path carpeta = destino.toAbsolutePath().getParent();
        if (carpeta == null) {
            throw new IOException("El destino no tiene carpeta: " + destino);
        }
        return Files.createTempFile(carpeta, ".inventario-", ".tmp");
    }

    static Connection abrir(Path origen) throws SQLException {
        return Database.abrir("jdbc:sqlite:" + origen);
    }

    // Deja COPIAS_AUTOMATICAS copias automáticas, contando la nueva, que nunca se borra. Primero se van
    // las de fecha futura (se hicieron con el reloj adelantado, o el reloj se atrasó) y después las
    // demás; en los dos grupos, de la más vieja a la más nueva. Los demás archivos no se tocan.
    private static void borrarAntiguas(Path carpetaCopias, Path nueva, LocalDateTime ahora) throws IOException {
        List<CopiaAutomatica> anteriores = new ArrayList<>();
        try (DirectoryStream<Path> archivos = Files.newDirectoryStream(carpetaCopias)) {
            for (Path archivo : archivos) {
                LocalDateTime fecha = fechaDeAutomatica(archivo);
                if (fecha != null && !archivo.equals(nueva)) {
                    anteriores.add(new CopiaAutomatica(archivo, fecha));
                }
            }
        }
        anteriores.sort(Comparator.comparing((CopiaAutomatica c) -> !c.fecha().isAfter(ahora))
                .thenComparing(CopiaAutomatica::fecha));
        int sobran = Math.max(0, anteriores.size() + 1 - COPIAS_AUTOMATICAS);
        for (CopiaAutomatica vieja : anteriores.subList(0, sobran)) {
            Files.deleteIfExists(vieja.archivo());
        }
    }

    private record CopiaAutomatica(Path archivo, LocalDateTime fecha) { }

    // La fecha del nombre, o null si no es una copia automática
    private static LocalDateTime fechaDeAutomatica(Path archivo) {
        Matcher nombre = NOMBRE_AUTOMATICA.matcher(String.valueOf(archivo.getFileName()));
        if (!nombre.matches() || !Files.isRegularFile(archivo, LinkOption.NOFOLLOW_LINKS)) {
            return null;
        }
        try {
            return LocalDateTime.parse(nombre.group(1), SELLO);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}

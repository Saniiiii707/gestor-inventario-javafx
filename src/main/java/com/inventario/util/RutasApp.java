package com.inventario.util;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;

// Dónde guarda la app sus datos: una carpeta privada del usuario, no la carpeta desde donde se ejecuta.
//   Windows: %APPDATA%\inventario-app   (el perfil del usuario ya es privado para otras cuentas)
//   macOS:   ~/Library/Application Support/inventario-app
//   Linux:   $XDG_DATA_HOME/inventario-app, o ~/.local/share/inventario-app
// En Linux y macOS la carpeta queda con permisos 700 y la base con 600 (solo el dueño).
// No protege contra la misma cuenta del sistema ni contra un administrador del sistema.
public final class RutasApp {

    private static final Logger LOG = Logger.getLogger(RutasApp.class.getName());
    private static final String NOMBRE = "inventario-app";

    private static final Set<PosixFilePermission> CARPETA_PRIVADA = PosixFilePermissions.fromString("rwx------");
    private static final Set<PosixFilePermission> ARCHIVO_PRIVADO = PosixFilePermissions.fromString("rw-------");

    private RutasApp() {
    }

    public static Path carpetaDatos() {
        String sistema = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String home = System.getProperty("user.home");

        if (sistema.contains("win")) {
            String appData = System.getenv("APPDATA");
            if (appData != null && !appData.isBlank()) {
                return Path.of(appData, NOMBRE);
            }
            return Path.of(home, "AppData", "Roaming", NOMBRE);
        }
        if (sistema.contains("mac")) {
            return Path.of(home, "Library", "Application Support", NOMBRE);
        }
        // La especificación XDG pide ignorar rutas relativas
        String xdg = System.getenv("XDG_DATA_HOME");
        if (xdg != null && !xdg.isBlank() && Path.of(xdg).isAbsolute()) {
            return Path.of(xdg, NOMBRE);
        }
        return Path.of(home, ".local", "share", NOMBRE);
    }

    // Crea la carpeta si falta y la deja solo para el dueño (si ya existía con otros permisos, los corrige)
    public static void crearCarpetaPrivada(Path carpeta) throws IOException {
        Files.createDirectories(carpeta);
        if (soportaPosix()) {
            Files.setPosixFilePermissions(carpeta, CARPETA_PRIVADA);
        }
    }

    // Deja un archivo solo para el dueño. En sistemas de archivos sin permisos POSIX no hace nada.
    public static void soloDueno(Path archivo) throws IOException {
        if (soportaPosix() && Files.exists(archivo)) {
            try {
                Files.setPosixFilePermissions(archivo, ARCHIVO_PRIVADO);
            } catch (UnsupportedOperationException e) {
                // Por ejemplo, un pendrive FAT montado en Linux: no tiene permisos por archivo
                LOG.fine("Sin permisos POSIX para " + archivo + "; se deja como está");
            }
        }
    }

    private static boolean soportaPosix() {
        return FileSystems.getDefault().supportedFileAttributeViews().contains("posix");
    }
}

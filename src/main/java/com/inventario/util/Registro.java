package com.inventario.util;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.logging.FileHandler;
import java.util.logging.Formatter;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

// Registro de errores en archivo con java.util.logging (viene con Java, sin dependencias extra).
// Archivos: <carpeta de datos>/logs/inventario-0.log ... inventario-4.log, rotan al llegar a 1 MB.
// No registrar nunca contraseñas ni datos que escribió el usuario en un campo de contraseña.
public final class Registro {

    private static final int TAMANO_MAXIMO = 1_000_000;   // bytes por archivo
    private static final int CANTIDAD_ARCHIVOS = 5;

    private Registro() {
    }

    // Para registrar un valor que pudo escribir el usuario (por ejemplo, una ruta elegida en un
    // diálogo o el nombre de un producto): los saltos de línea se escriben como texto: CR, LF y
    // los de Unicode que algunos visores también cortan (U+2028, U+2029 y U+0085). Así no
    // pueden falsificar una línea nueva del registro.
    public static String limpiar(Object valor) {
        return String.valueOf(valor)
                .replace("\r", "\\r")
                .replace("\n", "\\n")
                .replace("\u2028", "\\u2028")
                .replace("\u2029", "\\u2029")
                .replace("\u0085", "\\u0085");
    }

    public static void iniciar(Path carpetaLogs) {
        try {
            RutasApp.crearCarpetaPrivada(carpetaLogs);
            // En el patrón de FileHandler, % es especial (%g, %u...): se escapa el de la ruta
            String patron = carpetaLogs.resolve("inventario-%g.log").toString();
            String carpeta = carpetaLogs.toString();
            patron = carpeta.replace("%", "%%") + patron.substring(carpeta.length());

            FileHandler archivo = new FileHandler(patron, TAMANO_MAXIMO, CANTIDAD_ARCHIVOS, true);
            archivo.setEncoding("UTF-8");
            archivo.setFormatter(new Formato());
            Logger.getLogger("").addHandler(archivo);
        } catch (IOException | RuntimeException e) {
            // Sin archivo de registro la app igual funciona; queda la consola
            System.err.println("No se pudo abrir el archivo de registro en " + carpetaLogs + ": " + e);
        }

        // Lo que se escape de todos los catch también queda registrado
        Thread.setDefaultUncaughtExceptionHandler((hilo, error) ->
                Logger.getLogger("com.inventario").log(Level.SEVERE,
                        "Error no controlado en el hilo " + hilo.getName(), error));
    }

    // Una línea por registro: fecha, nivel, origen y mensaje; debajo, la traza si hay excepción
    private static final class Formato extends Formatter {
        private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        @Override
        public String format(LogRecord registro) {
            StringBuilder linea = new StringBuilder()
                    .append(FECHA.format(LocalDateTime.ofInstant(registro.getInstant(), ZoneId.systemDefault())))
                    .append(' ').append(registro.getLevel().getName())
                    .append(' ').append(registro.getLoggerName())
                    .append(": ").append(formatMessage(registro))
                    .append(System.lineSeparator());
            if (registro.getThrown() != null) {
                StringWriter traza = new StringWriter();
                registro.getThrown().printStackTrace(new PrintWriter(traza));
                linea.append(traza);
            }
            return linea.toString();
        }
    }
}

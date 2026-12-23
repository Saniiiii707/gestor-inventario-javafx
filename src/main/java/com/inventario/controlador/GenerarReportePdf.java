package com.inventario.controlador;

import com.inventario.modelo.AccionAuditada;
import com.inventario.modelo.Usuario;
import com.inventario.util.ArchivoAtomico;
import com.inventario.util.Registro;
import com.inventario.util.ReportePdf;
import com.inventario.util.ReportePdf.Reporte;
import com.inventario.util.ReportePdf.Resultado;
import com.inventario.vista.Mensajes;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.scene.control.Alert;

// El recorrido común de los reportes PDF (Productos y Movimientos):
//  1. permiso (aunque la vista oculte el botón),
//  2. diálogo de archivo; si la sesión terminó mientras estaba abierto, no se escribe nada,
//  3. permiso otra vez, datos frescos y armado del reporte,
//  4. escritura atómica (nunca queda un PDF a medias ni se pierde el anterior),
//  5. auditoría (REPORTE_PDF) y aviso, incluidos los caracteres que la fuente no tiene.
final class GenerarReportePdf {

    private static final Logger LOG = Logger.getLogger(GenerarReportePdf.class.getName());

    private GenerarReportePdf() {
    }

    static boolean tienePermiso(Usuario usuario) {
        return tienePermiso(usuario, Mensajes::mostrar);
    }

    // avisar: cómo se muestra un aviso. Es un parámetro para poder probar el recorrido sin ventanas.
    static boolean tienePermiso(Usuario usuario, BiConsumer<Alert.AlertType, String> avisar) {
        if (!usuario.puedeExportar()) {
            avisar.accept(Alert.AlertType.WARNING, "No tienes permiso para generar reportes.");
            return false;
        }
        return true;
    }

    // sesion: el número de sesión de cuando se pulsó el botón (antes de cualquier diálogo)
    static void generar(Usuario usuario, Sesiones sesiones, int sesion, Supplier<Path> elegirArchivo,
                        Function<LocalDateTime, Reporte> armar) {
        generar(usuario, sesiones, sesion, elegirArchivo, armar, Mensajes::mostrar);
    }

    static void generar(Usuario usuario, Sesiones sesiones, int sesion, Supplier<Path> elegirArchivo,
                        Function<LocalDateTime, Reporte> armar, BiConsumer<Alert.AlertType, String> avisar) {
        Path destino = elegirArchivo.get();
        // El diálogo de archivos es del sistema y el cierre por inactividad no puede cerrarlo
        if (destino == null || !sesiones.sigue(sesion) || !tienePermiso(usuario, avisar)) {
            return;
        }
        Reporte reporte;
        try {
            reporte = armar.apply(LocalDateTime.now());
        } catch (ArithmeticException e) {
            LOG.log(Level.WARNING, "Un total del reporte PDF no cabe en un long", e);
            avisar.accept(Alert.AlertType.WARNING, "Un total del reporte es demasiado grande para calcularlo "
                    + "sin errores, así que no se generó. Revisa los precios y las cantidades.");
            return;
        } catch (RuntimeException e) {
            avisar.accept(Alert.AlertType.ERROR, "No se pudo generar el reporte. " + Mensajes.traducirError(e));
            return;
        }

        Resultado[] resultado = new Resultado[1];
        try {
            ArchivoAtomico.escribir(destino, salida -> resultado[0] = ReportePdf.escribir(reporte, salida));
        } catch (IOException | RuntimeException e) {
            // La ruta la eligió el usuario: se limpia antes de registrarla
            LOG.log(Level.SEVERE, "No se pudo guardar el reporte PDF en " + Registro.limpiar(destino), e);
            avisar.accept(Alert.AlertType.ERROR, "No se pudo guardar " + destino.getFileName() + ".\n\n"
                    + "Verifica que el archivo no esté abierto en otro programa y que puedas guardar en esa "
                    + "carpeta. Si ya existía, quedó como estaba. El detalle quedó en el registro de errores.");
            return;
        }

        Auditar.accion(usuario, AccionAuditada.REPORTE_PDF, "reporte: " + reporte.titulo()
                + "; " + String.join("; ", reporte.filtros())
                + "; filas: " + reporte.filas().size() + "; archivo: " + destino);
        String aviso = "Se guardó el reporte (" + reporte.filas().size() + " fila(s), "
                + resultado[0].paginas() + " página(s)) en " + destino.getFileName() + ".";
        if (resultado[0].sustituidos() > 0) {
            // Solo los códigos de los caracteres, no el texto en que aparecían
            LOG.warning("Reporte PDF con " + resultado[0].sustituidos() + " carácter(es) que la fuente no tiene: "
                    + resultado[0].faltantes());
            avisar.accept(Alert.AlertType.WARNING, aviso + "\n\nAtención: " + resultado[0].sustituidos()
                    + " carácter(es) no existen en la fuente del PDF y se reemplazaron por \"?\" ("
                    + resultado[0].faltantes() + ").");
        } else {
            avisar.accept(Alert.AlertType.INFORMATION, aviso);
        }
    }
}

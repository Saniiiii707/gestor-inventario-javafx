package com.inventario.vista;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;
import com.inventario.util.Registro;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.stage.FileChooser;

// Botón "Exportar CSV": guarda lo que muestra la tabla (con sus filtros y orden) en un archivo
// que Excel en español abre directo: separador ";", coma decimal y BOM para las tildes.
final class ExportarCsv {

    private static final Logger LOG = Logger.getLogger(ExportarCsv.class.getName());

    private ExportarCsv() {}

    // El botón no trae acción: la pone el controlador, que primero comprueba el permiso
    static Button crearBoton() {
        return new Button("Exportar CSV");
    }

    static <T> void exportar(TableView<T> tabla, String nombreSugerido) {
        if (tabla.getItems().isEmpty()) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "No hay filas para exportar.");
            return;
        }
        FileChooser selector = new FileChooser();
        selector.setTitle("Guardar como CSV");
        selector.setInitialFileName(nombreSugerido + ".csv");
        selector.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV", "*.csv"));
        File archivo = selector.showSaveDialog(tabla.getScene().getWindow());
        if (archivo == null) {
            return; // canceló
        }
        // Si la sesión se cerró por inactividad con el diálogo abierto, la tabla ya no está en la
        // ventana (se volvió al login): no se exporta nada
        if (tabla.getScene() == null || tabla.getScene().getWindow() == null) {
            return;
        }
        if (!archivo.getName().toLowerCase(Locale.ROOT).endsWith(".csv")) {
            archivo = new File(archivo.getPath() + ".csv");
            // El diálogo confirmó el reemplazo del nombre sin ".csv", no de este: hay que preguntar
            if (archivo.exists() && !Mensajes.confirmar("Ya existe " + archivo.getName() + ". ¿Reemplazarlo?")) {
                return;
            }
        }

        try {
            List<String> lineas = new ArrayList<>();
            List<String> celdas = new ArrayList<>();
            for (TableColumn<T, ?> col : tabla.getColumns()) {
                celdas.add(celda(col.getText()));
            }
            lineas.add(String.join(";", celdas));
            for (int fila = 0; fila < tabla.getItems().size(); fila++) {
                celdas.clear();
                for (TableColumn<T, ?> col : tabla.getColumns()) {
                    celdas.add(celda(col.getCellData(fila)));
                }
                lineas.add(String.join(";", celdas));
            }
            // El BOM inicial: sin él, Excel muestra mal las tildes y la ñ
            Files.writeString(archivo.toPath(), "\uFEFF" + String.join("\r\n", lineas) + "\r\n",
                    StandardCharsets.UTF_8);
            Mensajes.mostrar(Alert.AlertType.INFORMATION,
                    "Se exportaron " + tabla.getItems().size() + " fila(s) a " + archivo.getName() + ".");
        } catch (IOException ex) {
            // En Windows lo más común es que Excel tenga el archivo abierto y bloqueado.
            // El detalle técnico va solo al registro; la ruta la eligió el usuario, por eso se limpia.
            LOG.log(Level.SEVERE, "No se pudo guardar el CSV en " + Registro.limpiar(archivo), ex);
            Mensajes.mostrar(Alert.AlertType.ERROR, "No se pudo guardar " + archivo.getName() + ".\n\n"
                    + "Verifica que el archivo no esté abierto en otro programa (por ejemplo, Excel) y que puedas"
                    + " guardar en esa carpeta. El detalle quedó en el registro de errores.");
        } catch (RuntimeException ex) {
            // Cualquier otro error inesperado al leer las celdas
            Mensajes.mostrar(Alert.AlertType.ERROR, "No se pudo exportar. " + Mensajes.traducirError(ex));
        }
    }

    static String celda(Object valor) {
        if (valor == null) {
            return "";
        }
        // Los números (incluido el precio, que es un entero en guaraníes) salen sin separador de
        // miles, para que Excel los tome como números y se puedan sumar
        if (valor instanceof Number) {
            return valor.toString();
        }
        String texto = valor.toString();
        // Evita que Excel ejecute como fórmula un texto escrito por el usuario (inyección CSV)
        if (!texto.isEmpty() && "=+-@\t\r".indexOf(texto.charAt(0)) >= 0) {
            texto = "'" + texto;
        }
        if (texto.contains(";") || texto.contains("\"") || texto.contains("\n") || texto.contains("\r")) {
            texto = "\"" + texto.replace("\"", "\"\"") + "\"";
        }
        return texto;
    }
}

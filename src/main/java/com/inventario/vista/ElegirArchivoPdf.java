package com.inventario.vista;

import java.io.File;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Locale;
import javafx.scene.Node;
import javafx.stage.FileChooser;

// Diálogo "Guardar como" de los reportes PDF. Devuelve null si se canceló. Si el nombre elegido
// no termina en ".pdf" se lo agrega, y entonces pregunta antes de reemplazar (el diálogo del
// sistema confirmó el reemplazo del otro nombre, no de este).
final class ElegirArchivoPdf {

    private ElegirArchivoPdf() {
    }

    static Path elegir(Node origen, String nombreSugerido) {
        FileChooser selector = new FileChooser();
        selector.setTitle("Guardar reporte PDF");
        selector.setInitialFileName(nombreSugerido + "-" + LocalDate.now() + ".pdf");
        selector.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF", "*.pdf"));
        File archivo = selector.showSaveDialog(origen.getScene().getWindow());
        if (archivo == null) {
            return null;
        }
        if (!archivo.getName().toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            archivo = new File(archivo.getPath() + ".pdf");
            if (archivo.exists() && !Mensajes.confirmar("Ya existe " + archivo.getName() + ". ¿Reemplazarlo?")) {
                return null;
            }
        }
        return archivo.toPath();
    }
}

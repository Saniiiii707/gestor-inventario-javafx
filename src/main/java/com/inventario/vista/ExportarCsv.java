package com.inventario.vista;

import java.io.File;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.logging.Level;
import java.util.logging.Logger;
import com.inventario.util.ArchivoAtomico;
import com.inventario.util.Csv;
import com.inventario.util.Registro;
import javafx.scene.Node;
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

    // Lo que se le pregunta o avisa al usuario. Es una interfaz para poder probar el recorrido sin
    // abrir ventanas.
    interface Dialogos {
        File elegirArchivo();   // null si canceló

        boolean confirmar(String mensaje);

        void avisar(Alert.AlertType tipo, String mensaje);
    }

    // Lo que se exporta: nombre para la auditoría, encabezado y filas (fila da las celdas de la número i)
    record Contenido(String nombre, List<String> encabezado, int filas, IntFunction<List<?>> fila) {
        Contenido {
            encabezado = List.copyOf(encabezado);
        }
    }

    // sigueLaSesion: lo da el controlador (Sesiones), con el número de sesión de cuando se pulsó el botón.
    // alGuardar: recibe qué se exportó, para la auditoría; no se llama si no se guardó nada.
    static <T> void exportar(TableView<T> tabla, String nombreSugerido, BooleanSupplier sigueLaSesion,
                             Consumer<String> alGuardar) {
        List<String> encabezado = new ArrayList<>();
        for (TableColumn<T, ?> col : tabla.getColumns()) {
            encabezado.add(col.getText());
        }
        Contenido contenido = new Contenido(nombreSugerido, encabezado, tabla.getItems().size(), fila -> {
            List<Object> celdas = new ArrayList<>();
            for (TableColumn<T, ?> col : tabla.getColumns()) {
                celdas.add(col.getCellData(fila));
            }
            return celdas;
        });
        exportar(contenido, new DialogosEnPantalla(tabla, nombreSugerido), sigueLaSesion, alGuardar);
    }

    static void exportar(Contenido contenido, Dialogos dialogos, BooleanSupplier sigueLaSesion,
                         Consumer<String> alGuardar) {
        if (contenido.filas() == 0) {
            dialogos.avisar(Alert.AlertType.WARNING, "No hay filas para exportar.");
            return;
        }
        File archivo = dialogos.elegirArchivo();
        // El diálogo de archivos es del sistema y el cierre por inactividad no puede cerrarlo: si la
        // sesión terminó mientras estaba abierto, no se exporta nada
        if (archivo == null || !sigueLaSesion.getAsBoolean()) {
            return;
        }
        if (!archivo.getName().toLowerCase(Locale.ROOT).endsWith(".csv")) {
            archivo = new File(archivo.getPath() + ".csv");
            // El diálogo confirmó el reemplazo del nombre sin ".csv", no de este: hay que preguntar
            if (archivo.exists()
                    && !dialogos.confirmar("Ya existe " + archivo.getName() + ". ¿Reemplazarlo?")) {
                return;
            }
        }

        try {
            escribir(archivo.toPath(), contenido.encabezado(), contenido.filas(), contenido.fila());
        } catch (IOException ex) {
            // En Windows lo más común es que Excel tenga el archivo abierto y bloqueado.
            // El detalle técnico va solo al registro; la ruta la eligió el usuario, por eso se limpia.
            LOG.log(Level.SEVERE, "No se pudo guardar el CSV en " + Registro.limpiar(archivo), ex);
            dialogos.avisar(Alert.AlertType.ERROR, "No se pudo guardar " + archivo.getName() + ".\n\n"
                    + "Verifica que el archivo no esté abierto en otro programa (por ejemplo, Excel) y que puedas"
                    + " guardar en esa carpeta. Si ya existía, quedó como estaba. El detalle quedó en el"
                    + " registro de errores.");
            return;
        } catch (RuntimeException ex) {
            // Cualquier otro error inesperado al leer las celdas
            dialogos.avisar(Alert.AlertType.ERROR, "No se pudo exportar. " + Mensajes.traducirError(ex));
            return;
        }

        // La auditoría va apenas se guardó el archivo y antes del aviso, que espera a que lo cierren:
        // si la app terminara con el aviso abierto, la exportación quedaría sin registrar
        alGuardar.accept("tabla: " + contenido.nombre() + "; filas: " + contenido.filas()
                + "; archivo: " + archivo.getAbsolutePath());
        dialogos.avisar(Alert.AlertType.INFORMATION,
                "Se exportaron " + contenido.filas() + " fila(s) a " + archivo.getName() + ".");
    }

    private record DialogosEnPantalla(Node origen, String nombreSugerido) implements Dialogos {
        @Override
        public File elegirArchivo() {
            FileChooser selector = new FileChooser();
            selector.setTitle("Guardar como CSV");
            selector.setInitialFileName(nombreSugerido + ".csv");
            selector.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV", "*.csv"));
            return selector.showSaveDialog(origen.getScene().getWindow());
        }

        @Override
        public boolean confirmar(String mensaje) {
            return Mensajes.confirmar(mensaje);
        }

        @Override
        public void avisar(Alert.AlertType tipo, String mensaje) {
            Mensajes.mostrar(tipo, mensaje);
        }
    }

    // Escribe el CSV sin dejarlo nunca a medias (ArchivoAtomico): si algo falla, el archivo anterior
    // queda como estaba. Formato: BOM (sin él, Excel muestra mal las tildes y la ñ), ";" entre
    // celdas, cada línea terminada en CRLF y cada celda pasada por celda(). Sin JavaFX, para probarlo.
    static void escribir(Path destino, List<String> encabezado, int filas, IntFunction<List<?>> fila)
            throws IOException {
        ArchivoAtomico.escribir(destino, salida -> {
            Writer texto = new OutputStreamWriter(salida, StandardCharsets.UTF_8);
            texto.write('\uFEFF');
            texto.write(linea(encabezado));
            for (int i = 0; i < filas; i++) {
                texto.write(linea(fila.apply(i)));
            }
            texto.flush();
        });
    }

    private static String linea(List<?> valores) {
        List<String> celdas = new ArrayList<>(valores.size());
        for (Object valor : valores) {
            celdas.add(celda(valor));
        }
        return String.join(";", celdas) + "\r\n";
    }

    // La regla vive en util/Csv (la comparte el archivado de registros)
    static String celda(Object valor) {
        return Csv.celda(valor);
    }
}

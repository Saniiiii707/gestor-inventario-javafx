package com.inventario.vista;

import com.inventario.modelo.EventoAcceso;
import com.inventario.modelo.EventoAuditoria;
import com.inventario.modelo.FiltroRegistros;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Function;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.text.Text;
import javafx.scene.layout.VBox;

// Pestaña "Auditoría" (solo ADMIN). Muestra la auditoría o los intentos de inicio de sesión,
// con los mismos filtros. Solo lectura: no hay forma de editar ni borrar desde aquí.
public final class AuditoriaView extends VBox {

    public enum Registro {
        AUDITORIA("Auditoría"),
        ACCESOS("Accesos (inicios de sesión)");

        private final String texto;

        Registro(String texto) {
            this.texto = texto;
        }

        @Override
        public String toString() {
            return texto;
        }
    }

    // Una opción de los desplegables: lo que se ve y lo que se filtra
    public record OpcionUsuario(String texto, FiltroRegistros.Quien quien, Integer id) {
        @Override
        public String toString() {
            return texto;
        }
    }

    public record OpcionAccion(String texto, String valor) {
        @Override
        public String toString() {
            return texto;
        }
    }

    private final ComboBox<Registro> comboRegistro =
            new ComboBox<>(FXCollections.observableArrayList(Registro.values()));
    private final DatePicker campoDesde = new DatePicker();
    private final DatePicker campoHasta = new DatePicker();
    private final ComboBox<OpcionUsuario> comboUsuario = new ComboBox<>();
    private final ComboBox<OpcionAccion> comboAccion = new ComboBox<>();
    private final Button btnBuscar = new Button("Buscar");
    private final Button btnQuitarFiltros = new Button("Quitar filtros");
    private final Label lblCantidad = new Label();

    private final TableView<EventoAuditoria> tablaAuditoria = new TableView<>();
    private final TableView<EventoAcceso> tablaAccesos = new TableView<>();

    public AuditoriaView() {
        super(10);
        setPadding(new Insets(15));

        comboRegistro.setValue(Registro.AUDITORIA);
        CampoFecha.configurar(campoDesde);
        CampoFecha.configurar(campoHasta);
        campoDesde.setPromptText("Desde (dd/mm/aaaa)");
        campoHasta.setPromptText("Hasta (dd/mm/aaaa)");
        // Con el ancho mínimo igual al preferido no se achican (y no se corta "dd/mm/aaaa");
        // si la ventana es angosta, los filtros pasan a la línea de abajo (FlowPane)
        for (Region campo : List.<Region>of(campoDesde, campoHasta, comboUsuario, comboAccion)) {
            campo.setMinWidth(USE_PREF_SIZE);
        }
        campoDesde.setPrefWidth(190);
        campoHasta.setPrefWidth(190);
        comboUsuario.setPrefWidth(170);
        comboAccion.setPrefWidth(220);
        btnBuscar.setDefaultButton(true);   // Enter = Buscar

        // --- Tabla de auditoría ---
        tablaAuditoria.getColumns().add(columna("Fecha", EventoAuditoria::fecha, 140));
        tablaAuditoria.getColumns().add(columna("Usuario", EventoAuditoria::usuario, 110));
        tablaAuditoria.getColumns().add(conAjuste(columna("Acción", e -> e.accion().toString(), 150)));
        tablaAuditoria.getColumns().add(columna("Sobre", AuditoriaView::sobre, 170));
        tablaAuditoria.getColumns().add(conAjuste(columna("Antes", EventoAuditoria::valorAnterior, 230)));
        tablaAuditoria.getColumns().add(conAjuste(columna("Después", EventoAuditoria::valorNuevo, 230)));

        // --- Tabla de accesos ---
        tablaAccesos.getColumns().add(columna("Fecha", EventoAcceso::fecha, 140));
        tablaAccesos.getColumns().add(columna("Usuario escrito", EventoAcceso::usuarioIntentado, 180));
        tablaAccesos.getColumns().add(columna("Resultado", e -> textoResultado(e.resultado().name()), 220));

        setVgrow(tablaAuditoria, Priority.ALWAYS);
        setVgrow(tablaAccesos, Priority.ALWAYS);
        mostrarTabla(Registro.AUDITORIA);

        HBox fila1 = new HBox(10, new Label("Ver:"), comboRegistro, lblCantidad);
        fila1.setAlignment(Pos.CENTER_LEFT);
        FlowPane fila2 = new FlowPane(10, 8, campoDesde, campoHasta, comboUsuario, comboAccion,
                btnBuscar, btnQuitarFiltros);
        fila2.setAlignment(Pos.CENTER_LEFT);
        lblCantidad.setStyle(Estilos.TEXTO_SECUNDARIO);

        getChildren().addAll(fila1, fila2, tablaAuditoria, tablaAccesos);
    }

    // De a una columna (con add y no addAll): así no aparece el aviso "unchecked"
    private static <T> TableColumn<T, String> columna(String titulo, Function<T, Object> valor, double ancho) {
        TableColumn<T, String> col = new TableColumn<>(titulo);
        col.setCellValueFactory(c -> {
            Object v = valor.apply(c.getValue());
            return new SimpleStringProperty(v == null ? "" : v.toString());
        });
        col.setPrefWidth(ancho);
        return col;
    }

    // El texto largo pasa a la línea de abajo (la fila se hace más alta) en lugar de cortarse
    // con "…". Un Text con el ancho atado al de la columna: así se reacomoda al cambiarlo.
    private static <T> TableColumn<T, String> conAjuste(TableColumn<T, String> col) {
        col.setCellFactory(c -> new TableCell<>() {
            private final Text texto = new Text();

            {
                texto.wrappingWidthProperty().bind(col.widthProperty().subtract(12));
                texto.fillProperty().bind(textFillProperty());   // mismo color que la celda (blanco al elegir la fila)
                setPrefHeight(USE_COMPUTED_SIZE);
            }

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null || item.isEmpty()) {
                    setGraphic(null);
                } else {
                    texto.setText(item);
                    setGraphic(texto);
                }
            }
        });
        return col;
    }

    // "Café Molido (producto 7)": el nombre que tenía al momento del evento. Sin nombre
    // conocido, "producto 7". Vacío si la acción no es sobre un registro.
    public static String sobre(EventoAuditoria e) {
        if (e.entidad() == null) {
            return "";
        }
        String referencia = e.entidadId() == null ? e.entidad() : e.entidad() + " " + e.entidadId();
        return e.entidadNombre() == null ? referencia : e.entidadNombre() + " (" + referencia + ")";
    }

    // CONTRASENA_INCORRECTA -> "Contraseña incorrecta"
    public static String textoResultado(String nombre) {
        String texto = nombre.toLowerCase(java.util.Locale.ROOT).replace('_', ' ').replace("contrasena", "contraseña")
                .replace("codigo", "código");
        return Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
    }

    private void mostrarTabla(Registro registro) {
        boolean auditoria = registro == Registro.AUDITORIA;
        tablaAuditoria.setVisible(auditoria);
        tablaAuditoria.setManaged(auditoria);
        tablaAccesos.setVisible(!auditoria);
        tablaAccesos.setManaged(!auditoria);
    }

    // --- Lo que el controlador puede pedirle a la vista ---

    public Registro getRegistro() { return comboRegistro.getValue(); }

    // Cambia las opciones de los desplegables (dependen del registro elegido) y la tabla visible
    public void prepararPara(Registro registro, List<OpcionUsuario> usuarios, List<OpcionAccion> acciones) {
        mostrarTabla(registro);
        comboUsuario.setItems(FXCollections.observableArrayList(usuarios));
        comboUsuario.setValue(usuarios.get(0));
        comboAccion.setItems(FXCollections.observableArrayList(acciones));
        comboAccion.setValue(acciones.get(0));
    }

    public LocalDate getDesde() {
        return CampoFecha.leer(campoDesde, "La fecha \"desde\" no es válida. Escríbela como dd/mm/aaaa.");
    }

    public LocalDate getHasta() {
        return CampoFecha.leer(campoHasta, "La fecha \"hasta\" no es válida. Escríbela como dd/mm/aaaa.");
    }

    public OpcionUsuario getUsuarioElegido() { return comboUsuario.getValue(); }
    public OpcionAccion getAccionElegida() { return comboAccion.getValue(); }

    public void limpiarFiltros() {
        CampoFecha.mostrar(campoDesde, null);
        CampoFecha.mostrar(campoHasta, null);
        if (!comboUsuario.getItems().isEmpty()) {
            comboUsuario.setValue(comboUsuario.getItems().get(0));
        }
        if (!comboAccion.getItems().isEmpty()) {
            comboAccion.setValue(comboAccion.getItems().get(0));
        }
    }

    public void mostrarAuditoria(List<EventoAuditoria> eventos, boolean recortado) {
        tablaAuditoria.getItems().setAll(eventos);
        mostrarCantidad(eventos.size(), recortado);
    }

    public void mostrarAccesos(List<EventoAcceso> eventos, boolean recortado) {
        tablaAccesos.getItems().setAll(eventos);
        mostrarCantidad(eventos.size(), recortado);
    }

    private void mostrarCantidad(int cantidad, boolean recortado) {
        lblCantidad.setText(cantidad + " registro(s)"
                + (recortado ? ", los más recientes. Usa los filtros para ver el resto." : ""));
    }

    public void setOnCambiarRegistro(Runnable accion) { comboRegistro.setOnAction(e -> accion.run()); }
    public void setOnBuscar(Runnable accion) { btnBuscar.setOnAction(e -> accion.run()); }
    public void setOnQuitarFiltros(Runnable accion) { btnQuitarFiltros.setOnAction(e -> accion.run()); }
}

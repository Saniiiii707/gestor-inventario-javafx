package com.inventario.vista;

import com.inventario.modelo.Categoria;
import com.inventario.modelo.Producto;
import com.inventario.modelo.Proveedor;
import com.inventario.util.Moneda;
import com.inventario.util.Validaciones;
import java.util.ArrayList;
import java.util.List;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Pos;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;

public final class ProductosView extends VBox {

    // Opción "vacía" del desplegable: un producto puede no tener proveedor.
    // Existe solo en la vista; hacia afuera se traduce a null.
    private static final Proveedor SIN_PROVEEDOR = new Proveedor(0, "Sin proveedor", null);

    private final ObservableList<Producto> productos = FXCollections.observableArrayList();
    private final ObservableList<Categoria> categorias = FXCollections.observableArrayList();
    private final ObservableList<Proveedor> proveedores = FXCollections.observableArrayList();

    private final FilteredList<Producto> productosFiltrados = new FilteredList<>(productos);
    private final SortedList<Producto> productosOrdenados = new SortedList<>(productosFiltrados);
    private final Button btnExportar = ExportarCsv.crearBoton();   // solo ADMIN (lo decide el controlador)
    // Reportes PDF: solo ADMIN (lo decide el controlador, que también vuelve a comprobarlo)
    private final MenuItem itemStockActual = new MenuItem("Stock actual");
    private final MenuItem itemStockBajo = new MenuItem("Stock bajo");
    private final MenuButton btnReportePdf = new MenuButton("Reporte PDF", null, itemStockActual, itemStockBajo);
    private final TableView<Producto> tabla = new TableView<>(productosOrdenados);
    private final TextField campoFiltro = CampoBusqueda.crear();
    private final CheckBox chkStockBajo = new CheckBox("Solo stock bajo");
    private final TextField campoNombre = new TextField();
    private final TextField campoPrecio = new TextField();
    private final TextField campoStockMinimo = new TextField();
    private final ComboBox<Categoria> comboCategoria = new ComboBox<>(categorias);
    private final ComboBox<Proveedor> comboProveedor = new ComboBox<>(proveedores);
    private final TextField buscarCategoria = BuscadorCombo.crear(comboCategoria,
            (c, texto) -> Validaciones.contiene(c.getNombre(), texto));
    private final TextField buscarProveedor = BuscadorCombo.crear(comboProveedor,
            (p, texto) -> Validaciones.contiene(p.getNombre(), texto));
    private final Label lblAlerta = new Label();
    private final Button btnAgregar = new Button("Agregar");
    private final Button btnActualizar = new Button("Actualizar");
    private final Button btnEliminar = new Button("Eliminar");
    private final Button btnLimpiar = new Button("Limpiar");

    private final VBox formulario = new VBox(10);

    public ProductosView() {
        super(10);
        setPadding(new Insets(15));

        // --- Tabla ---
        TableColumn<Producto, Integer> colId = new TableColumn<>("ID");
        colId.setCellValueFactory(new PropertyValueFactory<>("id"));
        colId.setPrefWidth(50);

        TableColumn<Producto, String> colNombre = new TableColumn<>("Nombre");
        colNombre.setCellValueFactory(new PropertyValueFactory<>("nombre"));
        colNombre.setPrefWidth(180);

        TableColumn<Producto, String> colCategoria = new TableColumn<>("Categoría");
        colCategoria.setCellValueFactory(new PropertyValueFactory<>("categoriaNombre"));
        colCategoria.setPrefWidth(120);

        TableColumn<Producto, String> colProveedor = new TableColumn<>("Proveedor");
        colProveedor.setCellValueFactory(new PropertyValueFactory<>("proveedorNombre"));
        colProveedor.setPrefWidth(140);

        // El valor de la celda sigue siendo el número (para ordenar y exportar);
        // solo cambia cómo se muestra: "12.500.000" (el "Gs." va solo en el encabezado)
        // El título también es el encabezado del CSV, donde el número va sin "Gs."
        TableColumn<Producto, Long> colPrecio = new TableColumn<>("Precio (Gs.)");
        colPrecio.setCellValueFactory(new PropertyValueFactory<>("precio"));
        colPrecio.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Long precio, boolean vacia) {
                super.updateItem(precio, vacia);
                setText(vacia || precio == null ? null : Moneda.conPuntos(precio));
            }
        });
        colPrecio.setPrefWidth(120);

        TableColumn<Producto, Integer> colStock = new TableColumn<>("Stock");
        colStock.setCellValueFactory(new PropertyValueFactory<>("stockActual"));
        colStock.setPrefWidth(60);

        TableColumn<Producto, Integer> colMinimo = new TableColumn<>("Mínimo");
        colMinimo.setCellValueFactory(new PropertyValueFactory<>("stockMinimo"));
        colMinimo.setPrefWidth(70);

        tabla.getColumns().addAll(colId, colNombre, colCategoria, colProveedor,
                colPrecio, colStock, colMinimo);
        productosOrdenados.comparatorProperty().bind(tabla.comparatorProperty()); // ordenar por columna sigue funcionando

        campoFiltro.setPromptText("Filtrar por nombre o categoría");
        campoFiltro.setPrefWidth(250);
        campoFiltro.textProperty().addListener((obs, anterior, nuevo) -> filtrar());
        chkStockBajo.selectedProperty().addListener((obs, anterior, nuevo) -> filtrar());

        tabla.getSelectionModel().selectedItemProperty().addListener((obs, anterior, nuevo) -> {
            if (nuevo != null) {
                campoNombre.setText(nuevo.getNombre());
                campoPrecio.setText(Moneda.conPuntos(nuevo.getPrecio()));
                campoStockMinimo.setText(String.valueOf(nuevo.getStockMinimo()));
                seleccionarCategoria(nuevo.getCategoriaId());
                seleccionarProveedor(nuevo.getProveedorId());
            }
        });

        // Resalta en rojo las filas con stock bajo (sin pisar el color de la fila seleccionada)
        tabla.setRowFactory(tv -> {
            TableRow<Producto> fila = new TableRow<>();
            fila.itemProperty().addListener((obs, anterior, producto) -> pintar(fila));
            fila.selectedProperty().addListener((obs, antes, ahora) -> pintar(fila));
            return fila;
        });

        // --- Formulario ---
        campoNombre.setPromptText("Nombre");
        campoPrecio.setPromptText("Precio (Gs.)");
        campoStockMinimo.setPromptText("Stock mínimo");
        comboCategoria.setPromptText("Categoría");
        comboProveedor.setValue(SIN_PROVEEDOR);

        comboCategoria.setConverter(new StringConverter<>() {
            @Override
            public String toString(Categoria c) {
                return c == null ? "" : c.getNombre();
            }

            @Override
            public Categoria fromString(String texto) {
                return null;
            }
        });

        comboProveedor.setConverter(new StringConverter<>() {
            @Override
            public String toString(Proveedor p) {
                return p == null ? "" : p.getNombre();
            }

            @Override
            public Proveedor fromString(String texto) {
                return null;
            }
        });

        // Modo "nuevo" (sin fila elegida) o "edición" (con fila elegida y cambios)
        BooleanBinding sinSeleccion = tabla.getSelectionModel().selectedItemProperty().isNull();
        BooleanBinding sinCambios = Bindings.createBooleanBinding(
                () -> !hayCambios(),
                tabla.getSelectionModel().selectedItemProperty(),
                campoNombre.textProperty(), campoPrecio.textProperty(),
                campoStockMinimo.textProperty(), comboCategoria.valueProperty(),
                comboProveedor.valueProperty());
        btnAgregar.disableProperty().bind(sinSeleccion.not());
        btnActualizar.disableProperty().bind(sinSeleccion.or(sinCambios));
        btnEliminar.disableProperty().bind(sinSeleccion);
        btnLimpiar.setOnAction(e -> limpiarFormulario());

        lblAlerta.setStyle(Estilos.ERROR + " -fx-font-weight: bold;");
        lblAlerta.setVisible(false);
        lblAlerta.setManaged(false); // oculto y sin ocupar espacio mientras no haya alertas

        HBox fila1 = new HBox(10, campoNombre, campoPrecio, campoStockMinimo);
        HBox fila2 = new HBox(10, buscarCategoria, comboCategoria, buscarProveedor, comboProveedor);
        HBox botones = new HBox(10, btnAgregar, btnActualizar, btnEliminar, btnLimpiar);

        formulario.getChildren().addAll(fila1, fila2, botones);
        HBox filaFiltros = new HBox(10, campoFiltro, chkStockBajo, btnExportar, btnReportePdf);
        filaFiltros.setAlignment(Pos.CENTER_LEFT);
        getChildren().addAll(lblAlerta, formulario, filaFiltros, tabla);
    }

    private void seleccionarCategoria(int categoriaId) {
        for (Categoria c : categorias) {
            if (c.getId() == categoriaId) {
                comboCategoria.setValue(c);
                return;
            }
        }
        comboCategoria.setValue(null);
    }

    private void seleccionarProveedor(Integer proveedorId) {
        if (proveedorId != null) {
            for (Proveedor p : proveedores) {
                if (p.getId() == proveedorId) {
                    comboProveedor.setValue(p);
                    return;
                }
            }
        }
        comboProveedor.setValue(SIN_PROVEEDOR);
    }

    private boolean hayCambios() {
        Producto seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            return false;
        }
        Categoria categoria = comboCategoria.getValue();
        if (categoria == null || categoria.getId() != seleccionado.getCategoriaId()) {
            return true;
        }
        int proveedorElegido = comboProveedor.getValue() == null ? 0 : comboProveedor.getValue().getId();
        int proveedorActual = seleccionado.getProveedorId() == null ? 0 : seleccionado.getProveedorId();
        if (proveedorElegido != proveedorActual) {
            return true;
        }
        if (!campoNombre.getText().trim().equals(seleccionado.getNombre())) {
            return true;
        }
        try {
            long precio = Moneda.leerPrecio(campoPrecio.getText());
            int stockMinimo = Integer.parseInt(campoStockMinimo.getText().trim());
            return precio != seleccionado.getPrecio() || stockMinimo != seleccionado.getStockMinimo();
        } catch (IllegalArgumentException e) {
            return true; // si lo escrito no es un número válido, cuenta como cambio (incluye NumberFormatException)
        }
    }

    private void filtrar() {
        String texto = campoFiltro.getText();
        boolean soloBajo = chkStockBajo.isSelected();
        Producto seleccionado = tabla.getSelectionModel().getSelectedItem();
        productosFiltrados.setPredicate(p -> p.coincideCon(texto) && (!soloBajo || p.tieneStockBajo()));
        // Si el filtro oculta la fila elegida, el formulario quedaría lleno con "Agregar" activo
        // y se podría crear un duplicado: se limpia
        if (seleccionado != null && !productosFiltrados.contains(seleccionado)) {
            limpiarFormulario();
        }
    }

    private void pintar(TableRow<Producto> fila) {
        Producto p = fila.getItem();
        boolean bajo = p != null && p.tieneStockBajo();
        fila.setStyle(bajo && !fila.isSelected() ? "-fx-background-color: #ffe0e0;" : "");
    }

    // --- Lo que el controlador puede pedirle a la vista ---

    public void setExportarVisible(boolean visible) {
        btnExportar.setVisible(visible);
        btnExportar.setManaged(visible);   // oculto, no ocupa lugar
    }

    public void setOnExportar(Runnable accion) { btnExportar.setOnAction(e -> accion.run()); }

    // Guarda las filas visibles en un CSV (el controlador ya comprobó el permiso).
    // alGuardar recibe qué se exportó, para la auditoría, apenas se guarda el archivo.
    public void exportarCsv(BooleanSupplier sigueLaSesion, Consumer<String> alGuardar) {
        ExportarCsv.exportar(tabla, "productos", sigueLaSesion, alGuardar);
    }

    public void setReportesVisible(boolean visible) {
        btnReportePdf.setVisible(visible);
        btnReportePdf.setManaged(visible);
    }

    public void setOnReporteStockActual(Runnable accion) { itemStockActual.setOnAction(e -> accion.run()); }

    public void setOnReporteStockBajo(Runnable accion) { itemStockBajo.setOnAction(e -> accion.run()); }

    // Diálogo "Guardar como" del PDF; null si se canceló
    public Path elegirArchivoPdf(String nombreSugerido) { return ElegirArchivoPdf.elegir(tabla, nombreSugerido); }


    // Solo lectura: oculta el formulario sin dejar el hueco; la tabla y la alerta siguen visibles
    public void setSoloLectura(boolean soloLectura) {
        formulario.setVisible(!soloLectura);
        formulario.setManaged(!soloLectura);
    }

    public void setProductos(List<Producto> lista) { productos.setAll(lista); }
    public void setCategorias(List<Categoria> lista) { categorias.setAll(lista); }

    public void setProveedores(List<Proveedor> lista) {
        List<Proveedor> opciones = new ArrayList<>();
        opciones.add(SIN_PROVEEDOR);
        opciones.addAll(lista);
        proveedores.setAll(opciones);
        if (comboProveedor.getValue() == null) {
            comboProveedor.setValue(SIN_PROVEEDOR);
        }
    }

    public void setAlertaStockBajo(long cantidad) {
        boolean hayAlerta = cantidad > 0;
        lblAlerta.setText(hayAlerta
                ? "Atención: " + cantidad + " producto(s) con stock bajo (resaltados en rojo)."
                : "");
        lblAlerta.setVisible(hayAlerta);
        lblAlerta.setManaged(hayAlerta);
    }

    public String getNombreIngresado() { return campoNombre.getText(); }
    public String getPrecioIngresado() { return campoPrecio.getText(); }
    public String getStockMinimoIngresado() { return campoStockMinimo.getText(); }
    public Categoria getCategoriaElegida() { return comboCategoria.getValue(); }
    public Producto getSeleccionado() { return tabla.getSelectionModel().getSelectedItem(); }

    // El controlador solo ve un id o null; no sabe nada de la opción "Sin proveedor"
    public Integer getProveedorIdElegido() {
        Proveedor elegido = comboProveedor.getValue();
        return (elegido == null || elegido == SIN_PROVEEDOR) ? null : elegido.getId();
    }

    public void limpiarFormulario() {
        buscarCategoria.clear();
        buscarProveedor.clear();
        tabla.getSelectionModel().clearSelection();
        campoNombre.clear();
        campoPrecio.clear();
        campoStockMinimo.clear();
        comboCategoria.setValue(null);
        comboProveedor.setValue(SIN_PROVEEDOR);
    }

    public void setOnAgregar(Runnable accion) { btnAgregar.setOnAction(e -> accion.run()); }
    public void setOnActualizar(Runnable accion) { btnActualizar.setOnAction(e -> accion.run()); }
    public void setOnEliminar(Runnable accion) { btnEliminar.setOnAction(e -> accion.run()); }
}

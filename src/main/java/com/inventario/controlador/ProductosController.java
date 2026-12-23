package com.inventario.controlador;

import com.inventario.dao.CategoriaDAO;
import com.inventario.dao.ProductoDAO;
import com.inventario.dao.ProveedorDAO;
import com.inventario.modelo.AccionAuditada;
import com.inventario.modelo.Categoria;
import com.inventario.modelo.Producto;
import com.inventario.vista.Mensajes;
import com.inventario.vista.ProductosView;
import java.util.List;
import javafx.scene.control.Alert;
import com.inventario.modelo.Usuario;
import com.inventario.util.Moneda;
import com.inventario.util.ReportesInventario;

public final class ProductosController {

    private final ProductoDAO productoDAO = new ProductoDAO();
    private final CategoriaDAO categoriaDAO = new CategoriaDAO();
    private final ProveedorDAO proveedorDAO = new ProveedorDAO();
    private final ProductosView vista;
    private final Usuario usuario;
    private final Sesiones sesiones;

    public ProductosController(ProductosView vista, Usuario usuario, Sesiones sesiones) {
        this.vista = vista;
        this.usuario = usuario;
        this.sesiones = sesiones;
        vista.setSoloLectura(!usuario.puedeEditarCatalogo());
        vista.setOnAgregar(this::agregar);
        vista.setOnActualizar(this::actualizar);
        vista.setOnEliminar(this::eliminar);
        vista.setExportarVisible(usuario.puedeExportar());
        vista.setOnExportar(this::exportar);
        vista.setReportesVisible(usuario.puedeExportar());
        vista.setOnReporteStockActual(() -> reportePdf(false));
        vista.setOnReporteStockBajo(() -> reportePdf(true));
        recargar();
    }

    public void recargar() {
        vista.limpiarFormulario();
        vista.setCategorias(categoriaDAO.listar());
        vista.setProveedores(proveedorDAO.listar());
        List<Producto> lista = productoDAO.listar();
        vista.setProductos(lista);
        vista.setAlertaStockBajo(lista.stream().filter(Producto::tieneStockBajo).count());
    }

    // Aunque la vista oculte el botón, se vuelve a comprobar aquí
    private void exportar() {
        if (!usuario.puedeExportar()) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "No tienes permiso para exportar.");
            return;
        }
        int sesion = sesiones.actual();
        vista.exportarCsv(() -> sesiones.sigue(sesion),
                exportado -> Auditar.accion(usuario, AccionAuditada.EXPORTACION_CSV, exportado));
    }

    // Reporte PDF de stock actual o de stock bajo, con los datos de la base en ese momento (no las
    // filas filtradas de la tabla)
    private void reportePdf(boolean soloStockBajo) {
        if (!GenerarReportePdf.tienePermiso(usuario)) {
            return;
        }
        int sesion = sesiones.actual();
        GenerarReportePdf.generar(usuario, sesiones, sesion,
                () -> vista.elegirArchivoPdf(soloStockBajo ? "stock-bajo" : "stock-actual"),
                ahora -> soloStockBajo
                        ? ReportesInventario.stockBajo(productoDAO.listar(), usuario.getUsername(), ahora)
                        : ReportesInventario.stockActual(productoDAO.listar(), usuario.getUsername(), ahora));
    }

    // Aunque la vista oculte el formulario, se vuelve a comprobar aquí
    private boolean tienePermiso() {
        if (!usuario.puedeEditarCatalogo()) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "No tienes permiso para modificar productos.");
            return false;
        }
        return true;
    }

    // Lee el formulario y arma un Producto; lanza excepciones si hay datos inválidos
    private Producto leerFormulario() {
        Categoria categoria = vista.getCategoriaElegida();
        if (categoria == null) {
            throw new IllegalArgumentException("Elige una categoría.");
        }
        long precio = Moneda.leerPrecio(vista.getPrecioIngresado());
        int stockMinimo = Integer.parseInt(vista.getStockMinimoIngresado().trim());
        return new Producto(vista.getNombreIngresado(), precio, stockMinimo,
                categoria.getId(), vista.getProveedorIdElegido());
    }

    private void agregar() {
        if (!tienePermiso()) return;
        try {
            productoDAO.insertar(leerFormulario(), usuario.getId());
            vista.limpiarFormulario();
            recargar();
        } catch (NumberFormatException ex) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "El stock mínimo debe ser un número entero válido.");
        } catch (IllegalArgumentException ex) {
            Mensajes.mostrar(Alert.AlertType.WARNING, ex.getMessage());
        } catch (RuntimeException ex) {
            Mensajes.mostrar(Alert.AlertType.ERROR, Mensajes.traducirError(ex));
        }
    }

    private void actualizar() {
        if (!tienePermiso()) return;
        Producto seleccionado = vista.getSeleccionado();
        if (seleccionado == null) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "Selecciona un producto de la tabla.");
            return;
        }
        try {
            Producto editado = leerFormulario();
            editado.setId(seleccionado.getId());
            productoDAO.actualizar(editado, usuario.getId());
            vista.limpiarFormulario();
            recargar();
        } catch (NumberFormatException ex) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "El stock mínimo debe ser un número entero válido.");
        } catch (IllegalArgumentException ex) {
            Mensajes.mostrar(Alert.AlertType.WARNING, ex.getMessage());
        } catch (RuntimeException ex) {
            Mensajes.mostrar(Alert.AlertType.ERROR, Mensajes.traducirError(ex));
        }
    }

    private void eliminar() {
        if (!tienePermiso()) return;
        Producto seleccionado = vista.getSeleccionado();
        if (seleccionado == null) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "Selecciona un producto de la tabla.");
            return;
        }
        if (!Mensajes.confirmar("¿Eliminar el producto \"" + seleccionado.getNombre() + "\"?")) {
            return;
        }
        try {
            productoDAO.eliminar(seleccionado.getId(), usuario.getId());
            vista.limpiarFormulario();
            recargar();
        } catch (RuntimeException ex) {
            if (Mensajes.esErrorDeRelacion(ex)) {
                Mensajes.mostrar(Alert.AlertType.WARNING,
                        "No se puede eliminar \"" + seleccionado.getNombre() + "\" porque tiene movimientos registrados.\n"
                        + "Su historial debe conservarse.");
            } else {
                Mensajes.mostrar(Alert.AlertType.ERROR, Mensajes.traducirError(ex));
            }
        }
    }
}
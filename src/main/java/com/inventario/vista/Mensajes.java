package com.inventario.vista;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import java.util.logging.Level;
import java.util.logging.Logger;

public class Mensajes {

    private static final Logger LOG = Logger.getLogger(Mensajes.class.getName());

    static final String MENSAJE_ERROR_INESPERADO =
            "Ocurrió un error inesperado. El detalle quedó en el registro de errores.";

    public static void mostrar(Alert.AlertType tipo, String mensaje) {
        Alert alerta = new Alert(tipo, mensaje);
        alerta.setHeaderText(null);
        alerta.showAndWait();
    }

    public static boolean confirmar(String mensaje) {
        Alert alerta = new Alert(Alert.AlertType.CONFIRMATION, mensaje, ButtonType.OK, ButtonType.CANCEL);
        alerta.setHeaderText(null);
        return alerta.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    // Convierte los errores técnicos de la base en mensajes para el usuario
    public static String traducirError(RuntimeException ex) {
        String detalle = detalle(ex);
        if (detalle != null) {
            if (detalle.contains("UNIQUE")) {
                return "Ya existe un registro con ese nombre.";
            }
            if (detalle.contains("FOREIGN KEY")) {
                return "No se puede completar: hay otros datos que dependen de este registro.";
            }
            if (detalle.contains("CHECK")) {
                // Las validaciones del modelo deberían atraparlo antes: si llega aquí, es un error del programa
                LOG.log(Level.WARNING, "Restricción CHECK violada", ex);
                return "Algún valor no cumple las reglas de la base de datos.";
            }
        }
        // UNIQUE y FOREIGN KEY son situaciones normales de uso; esto otro no se esperaba.
        // El detalle técnico va solo al registro: en pantalla podría mostrar rutas o la estructura interna.
        LOG.log(Level.SEVERE, "Error inesperado", ex);
        return MENSAJE_ERROR_INESPERADO;
    }

    // True si el error vino de una clave foránea: el registro está en uso por otros datos
    public static boolean esErrorDeRelacion(RuntimeException ex) {
        String detalle = detalle(ex);
        return detalle != null && detalle.contains("FOREIGN KEY");
    }

    // True si el error vino de un UNIQUE: ya existe un registro con ese valor
    public static boolean esErrorDeDuplicado(RuntimeException ex) {
        String detalle = detalle(ex);
        return detalle != null && detalle.contains("UNIQUE");
    }

    // El texto del error original (la causa, si la hay)
    private static String detalle(RuntimeException ex) {
        return ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage();
    }
}

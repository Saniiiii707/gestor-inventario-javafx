package com.inventario.vista;

import com.inventario.modelo.RangoFechas;
import javafx.event.ActionEvent;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;

// Pide el rango del reporte de movimientos (las dos fechas incluidas). Si las fechas no son válidas,
// avisa y el diálogo sigue abierto con lo escrito. Devuelve null si se canceló; un diálogo cerrado
// por inactividad cuenta como cancelado.
final class PedirRangoFechas {

    private PedirRangoFechas() {
    }

    static RangoFechas pedir(RangoFechas sugerido) {
        DatePicker desde = new DatePicker();
        DatePicker hasta = new DatePicker();
        CampoFecha.configurar(desde);
        CampoFecha.configurar(hasta);
        CampoFecha.mostrar(desde, sugerido.desde());
        CampoFecha.mostrar(hasta, sugerido.hasta());
        desde.setPromptText("dd/mm/aaaa");
        hasta.setPromptText("dd/mm/aaaa");

        GridPane campos = new GridPane();
        campos.setHgap(10);
        campos.setVgap(10);
        campos.addRow(0, new Label("Desde (incluido):"), desde);
        campos.addRow(1, new Label("Hasta (incluido):"), hasta);

        Dialog<RangoFechas> dialogo = new Dialog<>();
        dialogo.setTitle("Reporte PDF de movimientos");
        dialogo.setHeaderText("Elige el rango de fechas");
        dialogo.getDialogPane().setContent(campos);
        dialogo.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        // Consumir el evento del botón evita que el diálogo se cierre. Si la inactividad vence con el
        // aviso abierto, VigilanteInactividad cierra el aviso y el diálogo, y aquí ya no hay nada
        // que mantener abierto.
        dialogo.getDialogPane().lookupButton(ButtonType.OK).addEventFilter(ActionEvent.ACTION, evento -> {
            try {
                leer(desde, hasta);
            } catch (IllegalArgumentException e) {
                evento.consume();
                Mensajes.mostrar(Alert.AlertType.WARNING, e.getMessage());
            }
        });
        dialogo.setResultConverter(boton -> boton == ButtonType.OK ? leer(desde, hasta) : null);
        return dialogo.showAndWait().orElse(null);
    }

    // IllegalArgumentException con el motivo si falta una fecha, no es válida o el rango está invertido
    private static RangoFechas leer(DatePicker desde, DatePicker hasta) {
        return new RangoFechas(
                CampoFecha.leer(desde, "La fecha \"desde\" no es válida. Usa el formato dd/mm/aaaa."),
                CampoFecha.leer(hasta, "La fecha \"hasta\" no es válida. Usa el formato dd/mm/aaaa."));
    }
}

package com.inventario.vista;

import java.util.List;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.VBox;

// Los 10 códigos de recuperación, una sola vez (paso 6). No se guardan en claro en ningún lado:
// después de esta pantalla no hay forma de volver a verlos.
public final class CodigosRecuperacionView extends VBox {

    private static final double ANCHO_FORMULARIO = 440;

    private final CheckBox chkGuardados = new CheckBox("Ya los anoté en un lugar seguro");
    private final Button btnContinuar = new Button("Continuar");

    public CodigosRecuperacionView(List<String> codigosConGuiones) {
        super(10);
        setPadding(new Insets(25));
        setAlignment(Pos.CENTER);

        Label titulo = new Label("Códigos de recuperación");
        titulo.setStyle("-fx-font-size: 18px; -fx-font-weight: bold;");
        Label explicacion = new Label("Si pierdes el teléfono, puedes entrar con uno de estos códigos en "
                + "lugar del código de 6 dígitos. Cada uno sirve una sola vez.\n\n"
                + "Anótalos en papel y guárdalos bajo llave, lejos de la PC. "
                + "Se muestran solo esta vez.");
        explicacion.setWrapText(true);
        explicacion.setMinHeight(USE_PREF_SIZE);

        TextArea codigos = new TextArea(String.join("\n", codigosConGuiones));
        codigos.setEditable(false);   // seleccionable, no editable
        codigos.setStyle("-fx-font-family: monospace; -fx-font-size: 15px;");
        codigos.setPrefRowCount(codigosConGuiones.size());

        btnContinuar.setDefaultButton(true);
        btnContinuar.setMaxWidth(Double.MAX_VALUE);
        btnContinuar.disableProperty().bind(chkGuardados.selectedProperty().not());

        VBox contenido = new VBox(10, titulo, explicacion, codigos, chkGuardados, btnContinuar);
        contenido.setAlignment(Pos.CENTER_LEFT);
        contenido.setMaxWidth(ANCHO_FORMULARIO);
        getChildren().add(contenido);
    }

    public void setOnContinuar(Runnable accion) { btnContinuar.setOnAction(e -> accion.run()); }
}

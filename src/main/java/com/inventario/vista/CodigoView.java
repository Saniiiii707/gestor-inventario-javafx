package com.inventario.vista;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

// Segundo paso del inicio de sesión (paso 6): el código de la app de autenticación o un código
// de recuperación. Aparece después de una contraseña correcta, solo si la cuenta tiene doble factor.
public final class CodigoView extends VBox {

    private static final double ANCHO_FORMULARIO = 360;

    private final TextField campoCodigo = new TextField();
    private final Button btnEntrar = new Button("Entrar");
    private final Button btnVolver = new Button("Volver");

    public CodigoView(String usuario) {
        super(10);
        setPadding(new Insets(30));
        setAlignment(Pos.CENTER);

        Label titulo = new Label("Código de verificación");
        titulo.setStyle("-fx-font-size: 18px; -fx-font-weight: bold;");
        Label explicacion = new Label("Usuario: " + usuario + "\n\n"
                + "Escribe el código de 6 dígitos que muestra tu app de autenticación. "
                + "Si no tienes el teléfono, escribe uno de tus códigos de recuperación.");
        explicacion.setWrapText(true);
        explicacion.setMinHeight(USE_PREF_SIZE);

        campoCodigo.setPromptText("Código");
        btnEntrar.setDefaultButton(true);   // Enter = Entrar
        btnEntrar.setMaxWidth(Double.MAX_VALUE);
        btnVolver.setMaxWidth(Double.MAX_VALUE);

        VBox contenido = new VBox(10, titulo, explicacion, campoCodigo, btnEntrar, btnVolver);
        contenido.setAlignment(Pos.CENTER);
        contenido.setMaxWidth(ANCHO_FORMULARIO);
        getChildren().add(contenido);
    }

    public String getCodigo() { return campoCodigo.getText(); }

    public void limpiarCodigo() {
        campoCodigo.clear();
        campoCodigo.requestFocus();
    }

    public void setOnEntrar(Runnable accion) { btnEntrar.setOnAction(e -> accion.run()); }
    public void setOnVolver(Runnable accion) { btnVolver.setOnAction(e -> accion.run()); }
}

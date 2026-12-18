package com.inventario.vista;

import com.inventario.modelo.Parametros;
import com.inventario.modelo.Rotacion;
import javafx.collections.FXCollections;
import javafx.scene.control.ComboBox;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.Node;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

// Pestaña "Parámetros" (solo ADMIN): política de contraseñas y cierre de sesión por inactividad.
// Las explicaciones están en docs/guia-de-usuario.md; aquí solo una línea por sección.
public final class ParametrosView extends VBox {

    // Campos de texto y no Spinner: el Spinner ajusta solo un valor fuera de rango (7 pasa a 8)
    // sin avisar. Con un campo de texto lo escrito queda como está y el aviso lo da Parametros.
    private final TextField campoLargo = new TextField();
    private final CheckBox chkMayuscula = new CheckBox("Exigir al menos una mayúscula");
    private final CheckBox chkMinuscula = new CheckBox("Exigir al menos una minúscula");
    private final CheckBox chkNumero = new CheckBox("Exigir al menos un número");
    private final CheckBox chkSimbolo = new CheckBox("Exigir al menos un símbolo");
    private final TextField campoMinutos = new TextField();
    private final ComboBox<Rotacion> comboRotacion = new ComboBox<>(FXCollections.observableArrayList(Rotacion.values()));
    private final Button btnGuardar = new Button("Guardar parámetros");

    public ParametrosView() {
        super(10);
        setPadding(new Insets(15));

        campoLargo.setPrefColumnCount(4);
        campoMinutos.setPrefColumnCount(4);

        getChildren().addAll(
                titulo("Contraseñas"),
                gris("Valen para las contraseñas que se elijan desde ahora."),
                fila("Largo mínimo (" + Parametros.LARGO_MINIMO_MIN + " a " + Parametros.LARGO_MINIMO_MAX + "):",
                        campoLargo),
                chkMayuscula, chkMinuscula, chkNumero, chkSimbolo,
                titulo("Sesión"),
                gris("Se cierra sin usar el teclado ni el ratón. Vale desde el próximo inicio de sesión."),
                fila("Minutos de inactividad (" + Parametros.MINUTOS_INACTIVIDAD_MIN + " a "
                        + Parametros.MINUTOS_INACTIVIDAD_MAX + "):", campoMinutos),
                titulo("Registros de auditoría y accesos"),
                gris("Al iniciar la app, lo de periodos ya cerrados pasa a la carpeta archivo."),
                fila("Archivar:", comboRotacion),
                btnGuardar);
    }

    private static Label titulo(String texto) {
        Label etiqueta = new Label(texto);
        etiqueta.setStyle("-fx-font-weight: bold;");
        return etiqueta;
    }

    private static Label gris(String texto) {
        Label etiqueta = new Label(texto);
        etiqueta.setStyle(Estilos.TEXTO_SECUNDARIO);
        return etiqueta;
    }

    private static HBox fila(String texto, Node campo) {
        HBox fila = new HBox(10, new Label(texto), campo);
        fila.setAlignment(Pos.CENTER_LEFT);
        return fila;
    }

    // --- Lo que el controlador puede pedirle a la vista ---

    public void mostrar(Parametros p) {
        campoLargo.setText(String.valueOf(p.largoMinimo()));
        chkMayuscula.setSelected(p.exigirMayuscula());
        chkMinuscula.setSelected(p.exigirMinuscula());
        chkNumero.setSelected(p.exigirNumero());
        chkSimbolo.setSelected(p.exigirSimbolo());
        campoMinutos.setText(String.valueOf(p.minutosInactividad()));
        comboRotacion.setValue(p.rotacion());
    }

    // Lanza IllegalArgumentException con un mensaje para el usuario si algo no es válido.
    // No toca los campos: lo escrito queda a la vista aunque esté fuera de rango.
    public Parametros getParametrosIngresados() {
        return leer(campoLargo.getText(), chkMayuscula.isSelected(), chkMinuscula.isSelected(),
                chkNumero.isSelected(), chkSimbolo.isSelected(), campoMinutos.getText(), comboRotacion.getValue());
    }

    // Separado de los controles de JavaFX para poder probarlo con JUnit
    static Parametros leer(String largo, boolean mayuscula, boolean minuscula, boolean numero,
                           boolean simbolo, String minutos, Rotacion rotacion) {
        return new Parametros(entero(largo, "El largo mínimo"), mayuscula, minuscula, numero, simbolo,
                entero(minutos, "Los minutos de inactividad"), rotacion);
    }

    private static int entero(String texto, String nombre) {
        try {
            return Integer.parseInt(texto == null ? "" : texto.strip());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(nombre + " debe ser un número entero.", ex);
        }
    }

    public void setOnGuardar(Runnable accion) { btnGuardar.setOnAction(e -> accion.run()); }
}

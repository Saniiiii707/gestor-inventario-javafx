package com.inventario.vista;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.TextField;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

// Activar (o volver a configurar) el doble factor (paso 6). El código QR (con el enlace
// otpauth:// adentro) y la clave escrita se muestran una sola vez: el QR se dibuja en memoria y
// la clave está en un campo de solo lectura. Después de esta pantalla no hay forma de verlos.
// Modo obligatorio: un ADMIN sin doble factor, al entrar (solo puede activarlo o cerrar sesión).
// Modo voluntario: desde la barra, para reemplazarlo (pide la contraseña).
public final class ActivarDobleFactorView extends VBox {

    private static final double ANCHO_FORMULARIO = 480;
    private static final double LADO_QR = 220;   // lado buscado en píxeles, margen blanco incluido
    private static final double MODULO_MINIMO = 4; // píxeles por módulo, para que la cámara lo lea

    private final Label titulo = new Label();
    private final Label explicacion = new Label();
    private final Canvas qr = new Canvas(LADO_QR, LADO_QR);
    private final TextField campoClave = new TextField();
    private final CampoContrasena campoContrasena = new CampoContrasena("Tu contraseña");
    private final VBox seccionContrasena;   // solo en el modo voluntario, arriba de todo
    private final TextField campoCodigo = new TextField();
    private final Button btnActivar = new Button("Activar");
    private final Button btnCancelar = new Button();

    public ActivarDobleFactorView() {
        super(10);
        setPadding(new Insets(20));
        setAlignment(Pos.CENTER);

        titulo.setStyle("-fx-font-size: 18px; -fx-font-weight: bold;");
        explicacion.setWrapText(true);
        explicacion.setMinHeight(USE_PREF_SIZE);

        Label paso1 = etiqueta("1. En la app de autenticación del teléfono (Google Authenticator, Aegis, "
                + "Microsoft Authenticator...), toca + y escanea este código QR.");
        StackPane marcoQr = new StackPane(qr);
        marcoQr.setAlignment(Pos.CENTER);

        // Alternativa: la clave escrita. Solo lectura: se muestra, no se escribe en la PC.
        Label alternativa = etiqueta("¿No puedes escanearlo? Elige \"Introducir una clave de configuración\" "
                + "y escribe esta clave (tipo: basada en el tiempo). "
                + "Solo letras A–Z y números 2–7 (no hay 0 ni 1).");
        alternativa.setStyle(Estilos.TEXTO_SECUNDARIO);
        campoClave.setEditable(false);
        campoClave.setFocusTraversable(false);
        campoClave.setStyle("-fx-font-family: monospace; -fx-font-size: 15px;");

        Label aviso = etiqueta("El código QR y la clave se muestran una sola vez. No les saques foto ni los "
                + "guardes en la PC.");
        aviso.setStyle(Estilos.AVISO);
        Label paso2 = etiqueta("2. Escribe el código de 6 dígitos que muestra la app.");

        campoCodigo.setPromptText("Código de 6 dígitos");
        btnActivar.setDefaultButton(true);   // Enter = Activar
        btnActivar.setMaxWidth(Double.MAX_VALUE);
        btnCancelar.setMaxWidth(Double.MAX_VALUE);

        // La contraseña va arriba, con su propio título y separada del paso del código: en la
        // prueba manual se escribió en el campo del código (2026-12-18)
        Label tituloContrasena = new Label("Tu contraseña");
        tituloContrasena.setStyle("-fx-font-weight: bold;");
        seccionContrasena = new VBox(6, tituloContrasena, campoContrasena, new Separator());

        VBox contenido = new VBox(8, titulo, explicacion, seccionContrasena, paso1, marcoQr, alternativa,
                campoClave, aviso, new Separator(), paso2, campoCodigo, btnActivar, btnCancelar);
        contenido.setAlignment(Pos.CENTER_LEFT);
        contenido.setMaxWidth(ANCHO_FORMULARIO);
        getChildren().add(contenido);
    }

    private static Label etiqueta(String texto) {
        Label l = new Label(texto);
        l.setWrapText(true);
        l.setMinHeight(USE_PREF_SIZE);
        return l;
    }

    public void setModoObligatorio(boolean obligatorio) {
        btnCancelar.setCancelButton(!obligatorio);   // en el obligatorio, Esc no cierra la sesión
        seccionContrasena.setVisible(!obligatorio);
        seccionContrasena.setManaged(!obligatorio);
        if (obligatorio) {
            titulo.setText("Activa el doble factor");
            explicacion.setText("Las cuentas de administrador necesitan, además de la contraseña, un código "
                    + "que cambia cada 30 segundos en tu teléfono. Así, aunque alguien sepa tu contraseña, "
                    + "no puede entrar sin el teléfono.");
            btnCancelar.setText("Cerrar sesión");
        } else {
            titulo.setText("Configurar de nuevo el doble factor");
            explicacion.setText("Se reemplazan la clave y los códigos de recuperación: los anteriores dejan de "
                    + "servir. Para confirmar que eres tú, escribe primero tu contraseña.");
            btnCancelar.setText("Cancelar");
        }
        // El cursor empieza en lo primero que hay que escribir: la contraseña (arriba) o, en el
        // obligatorio, el código. Después de mostrar la ventana (antes no se puede enfocar).
        Platform.runLater(obligatorio ? campoCodigo::requestFocus : campoContrasena::enfocar);
    }

    // modulos: la matriz del QR (true = negro), margen blanco incluido. Se dibuja con módulos
    // cuadrados de un número entero de píxeles, para que la cámara lo lea nítido.
    public void mostrarClave(String claveEnGrupos, boolean[][] modulos) {
        campoClave.setText(claveEnGrupos);
        int n = modulos.length;
        double tamModulo = Math.max(MODULO_MINIMO, Math.floor(LADO_QR / n));
        qr.setWidth(tamModulo * n);
        qr.setHeight(tamModulo * n);
        GraphicsContext g = qr.getGraphicsContext2D();
        g.setFill(Color.WHITE);
        g.fillRect(0, 0, qr.getWidth(), qr.getHeight());
        g.setFill(Color.BLACK);
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                if (modulos[y][x]) {
                    g.fillRect(x * tamModulo, y * tamModulo, tamModulo, tamModulo);
                }
            }
        }
    }

    public String getContrasena() { return campoContrasena.getText(); }
    public String getCodigo() { return campoCodigo.getText(); }

    public void limpiarCodigo() {
        campoCodigo.clear();
        campoCodigo.requestFocus();
    }

    public void limpiarContrasena() {
        campoContrasena.limpiar();
        campoContrasena.enfocar();
    }

    public void setOnActivar(Runnable accion) { btnActivar.setOnAction(e -> accion.run()); }
    public void setOnCancelar(Runnable accion) { btnCancelar.setOnAction(e -> accion.run()); }
}

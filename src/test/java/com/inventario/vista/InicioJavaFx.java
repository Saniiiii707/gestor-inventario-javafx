package com.inventario.vista;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import javafx.application.Platform;

// Inicia JavaFX para las pruebas que arman pantallas. No muestra ninguna ventana.
public final class InicioJavaFx {

    private InicioJavaFx() { }

    public static void iniciar() {
        // En Linux necesita una sesión gráfica, aunque no se muestre nada
        boolean linux = System.getProperty("os.name").startsWith("Linux");
        assumeTrue(!linux || System.getenv("DISPLAY") != null, "Sin sesión gráfica: prueba omitida");
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException yaIniciado) {
            // Otra prueba ya lo inició
        }
    }
}

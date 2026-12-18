package com.inventario.vista;

import java.util.List;
import javafx.animation.PauseTransition;
import javafx.collections.ListChangeListener;
import javafx.event.EventHandler;
import javafx.scene.input.InputEvent;
import javafx.stage.Window;
import javafx.util.Duration;

// Cierra la sesión tras un tiempo sin usar el teclado ni el ratón (paso 4, Seguridad I).
// Escucha en todas las ventanas de la app (la principal, los diálogos y los menús desplegables),
// así que escribir en un diálogo también cuenta como actividad.
public final class VigilanteInactividad {

    private final Window principal;
    private final PauseTransition espera;
    private final EventHandler<InputEvent> alUsar = e -> reiniciar();
    private final ListChangeListener<Window> alAbrirVentana = cambio -> {
        while (cambio.next()) {
            for (Window ventana : cambio.getAddedSubList()) {
                ventana.addEventFilter(InputEvent.ANY, alUsar);
            }
        }
    };
    private boolean activo;

    public VigilanteInactividad(Window principal, Duration limite, Runnable alVencer) {
        this.principal = principal;
        this.espera = new PauseTransition(limite);
        this.espera.setOnFinished(e -> vencer(alVencer));
    }

    public void iniciar() {
        if (activo) {
            return;
        }
        activo = true;
        for (Window ventana : Window.getWindows()) {
            ventana.addEventFilter(InputEvent.ANY, alUsar);
        }
        Window.getWindows().addListener(alAbrirVentana);
        espera.playFromStart();
    }

    public void detener() {
        if (!activo) {
            return;
        }
        activo = false;
        espera.stop();
        Window.getWindows().removeListener(alAbrirVentana);
        for (Window ventana : Window.getWindows()) {
            ventana.removeEventFilter(InputEvent.ANY, alUsar);
        }
    }

    private void reiniciar() {
        if (activo) {
            espera.playFromStart();
        }
    }

    private void vencer(Runnable alVencer) {
        detener();
        // Cierra los diálogos que hayan quedado abiertos: si no, quien llegue a la PC podría pulsar
        // "Aceptar" en una confirmación pendiente y actuar con la sesión ya cerrada. Un diálogo
        // cerrado así devuelve "sin respuesta", que Mensajes.confirmar toma como Cancelar.
        // Los diálogos del sistema (elegir archivo) no se pueden cerrar desde Java: ver App.
        for (Window ventana : List.copyOf(Window.getWindows())) {
            if (ventana != principal) {
                ventana.hide();
            }
        }
        alVencer.run();
    }
}

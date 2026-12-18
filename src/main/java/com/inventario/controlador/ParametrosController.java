package com.inventario.controlador;

import com.inventario.dao.ConfiguracionDAO;
import com.inventario.modelo.Parametros;
import com.inventario.modelo.Usuario;
import com.inventario.vista.Mensajes;
import com.inventario.vista.ParametrosView;
import javafx.scene.control.Alert;

public final class ParametrosController {

    private final ConfiguracionDAO dao = new ConfiguracionDAO();
    private final ParametrosView vista;
    private final Usuario sesion;

    public ParametrosController(ParametrosView vista, Usuario sesion) {
        this.vista = vista;
        this.sesion = sesion;
        vista.setOnGuardar(this::guardar);
        recargar();
    }

    public void recargar() {
        vista.mostrar(dao.leer());
    }

    private void guardar() {
        // Defensa en profundidad: la pestaña solo existe para quien puede, pero se vuelve a comprobar
        if (!sesion.puedeCambiarParametros()) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "No tienes permiso para cambiar los parámetros.");
            return;
        }
        Parametros nuevos;
        try {
            nuevos = vista.getParametrosIngresados();
        } catch (IllegalArgumentException ex) {
            Mensajes.mostrar(Alert.AlertType.WARNING, ex.getMessage());
            return;
        }
        try {
            dao.guardar(nuevos, sesion.getId());
            Mensajes.mostrar(Alert.AlertType.INFORMATION, "Parámetros guardados.\n"
                    + "La política de contraseñas vale desde ahora; el tiempo de inactividad, "
                    + "desde el próximo inicio de sesión; el archivado, desde el próximo inicio de la aplicación.");
            recargar();
        } catch (RuntimeException ex) {
            Mensajes.mostrar(Alert.AlertType.ERROR, Mensajes.traducirError(ex));
        }
    }
}

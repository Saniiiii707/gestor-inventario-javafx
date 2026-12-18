package com.inventario.controlador;

import com.inventario.dao.CodigoYaUsadoException;
import com.inventario.dao.UsuarioDAO;
import com.inventario.modelo.Usuario;
import com.inventario.vista.CodigoView;
import com.inventario.vista.Mensajes;
import java.util.Optional;
import java.util.function.Consumer;
import javafx.scene.control.Alert;

// Segundo paso del inicio de sesión (paso 6)
public class SegundoFactorController {

    private final UsuarioDAO dao = new UsuarioDAO();
    private final CodigoView vista;
    private final Usuario usuario;
    private final Consumer<UsuarioDAO.SegundoFactor> alEntrar;

    public SegundoFactorController(CodigoView vista, Usuario usuario,
                                   Consumer<UsuarioDAO.SegundoFactor> alEntrar, Runnable alVolver) {
        this.vista = vista;
        this.usuario = usuario;
        this.alEntrar = alEntrar;
        vista.setOnEntrar(this::entrar);
        vista.setOnVolver(alVolver);
    }

    private void entrar() {
        if (vista.getCodigo().isBlank()) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "Escribe el código.");
            return;
        }
        try {
            Optional<UsuarioDAO.SegundoFactor> resultado = dao.verificarSegundoFactor(usuario.getId(), vista.getCodigo());
            if (resultado.isPresent()) {
                alEntrar.accept(resultado.get());
            } else {
                // Mismo mensaje para código equivocado, cuenta bloqueada o desactivada
                Mensajes.mostrar(Alert.AlertType.WARNING, "Código incorrecto.\n"
                        + "Si fallaste varias veces seguidas, la cuenta puede estar bloqueada; "
                        + "consulta a otro administrador.");
                vista.limpiarCodigo();
            }
        } catch (CodigoYaUsadoException ex) {
            Mensajes.mostrar(Alert.AlertType.WARNING, ex.getMessage());
            vista.limpiarCodigo();
        } catch (RuntimeException ex) {
            Mensajes.mostrar(Alert.AlertType.ERROR, Mensajes.traducirError(ex));
        }
    }
}

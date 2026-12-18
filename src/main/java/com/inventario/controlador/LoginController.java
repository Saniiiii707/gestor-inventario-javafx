package com.inventario.controlador;

import com.inventario.dao.UsuarioDAO;
import com.inventario.modelo.Usuario;
import com.inventario.vista.LoginView;
import com.inventario.vista.Mensajes;
import java.util.Optional;
import java.util.function.Consumer;
import javafx.scene.control.Alert;

public class LoginController {

    private final UsuarioDAO dao = new UsuarioDAO();
    private final LoginView vista;
    private final Consumer<Usuario> alIniciarSesion; // qué hacer cuando alguien entra (lo decide App)
    private final Consumer<Usuario> alPedirCodigo;   // paso 6: contraseña correcta, falta el código

    public LoginController(LoginView vista, Consumer<Usuario> alIniciarSesion, Consumer<Usuario> alPedirCodigo) {
        this.vista = vista;
        this.alIniciarSesion = alIniciarSesion;
        this.alPedirCodigo = alPedirCodigo;
        vista.setOnEntrar(this::entrar);
    }

    private void entrar() {
        String usuario = vista.getUsuarioIngresado();
        String contrasena = vista.getContrasenaIngresada();
        // Campos vacíos: avisar sin consultar la base (no revela nada de ningún usuario)
        if (usuario.isBlank() || contrasena.isEmpty()) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "Escribe tu usuario y tu contraseña.");
            return;
        }
        try {
            Optional<UsuarioDAO.Autenticacion> encontrado = dao.autenticar(usuario, contrasena);
            if (encontrado.isEmpty()) {
                // Mismo mensaje para todos los motivos: no revela si el usuario existe.
                // Tampoco dice cuánto dura el bloqueo (eso va en el manual de usuario).
                Mensajes.mostrar(Alert.AlertType.WARNING,
                        "Usuario o contraseña incorrectos.\n"
                        + "Si fallaste varias veces seguidas, la cuenta puede estar bloqueada; "
                        + "consulta a otro administrador.");
                vista.limpiarContrasena();
            } else if (encontrado.get().faltaCodigo()) {
                alPedirCodigo.accept(encontrado.get().usuario());
            } else {
                alIniciarSesion.accept(encontrado.get().usuario());
            }
        } catch (RuntimeException ex) {
            Mensajes.mostrar(Alert.AlertType.ERROR, Mensajes.traducirError(ex));
        }
    }
}

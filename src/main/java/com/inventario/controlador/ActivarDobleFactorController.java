package com.inventario.controlador;

import com.inventario.dao.ContrasenaIncorrectaException;
import com.inventario.dao.DobleFactorDAO;
import com.inventario.dao.UsuarioDAO;
import com.inventario.modelo.Usuario;
import com.inventario.util.CodigoQr;
import com.inventario.util.Totp;
import com.inventario.vista.ActivarDobleFactorView;
import com.inventario.vista.Mensajes;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import javafx.scene.control.Alert;

// Activar o volver a configurar el doble factor (paso 6). La clave nueva vive solo en memoria
// hasta que la persona escribe un código correcto; recién entonces se guarda.
public class ActivarDobleFactorController {

    public static final String EMISOR = "Gestor de inventario";   // el nombre que muestra la app del teléfono

    private final DobleFactorDAO dobleFactor = new DobleFactorDAO();
    private final UsuarioDAO usuarios = new UsuarioDAO();
    private final ActivarDobleFactorView vista;
    private final Usuario sesion;
    private final boolean obligatorio;
    private final Consumer<List<String>> alActivar;   // recibe los códigos de recuperación
    private final Runnable alBloquearse;   // demasiadas contraseñas equivocadas: App cierra la sesión
    private final byte[] clave = Totp.nuevaClave();

    public ActivarDobleFactorController(ActivarDobleFactorView vista, Usuario sesion, boolean obligatorio,
                                        Consumer<List<String>> alActivar, Runnable alCancelar,
                                        Runnable alBloquearse) {
        this.vista = vista;
        this.sesion = sesion;
        this.obligatorio = obligatorio;
        this.alActivar = alActivar;
        this.alBloquearse = alBloquearse;
        vista.setModoObligatorio(obligatorio);
        // El QR lleva el enlace otpauth:// (con la clave); el enlace ya no se muestra como texto
        vista.mostrarClave(Totp.base32EnGrupos(clave),
                CodigoQr.matriz(Totp.enlace(EMISOR, sesion.getUsername(), clave)));
        vista.setOnActivar(this::activar);
        vista.setOnCancelar(() -> {
            Arrays.fill(clave, (byte) 0);   // la clave no usada no queda en memoria
            alCancelar.run();
        });
    }

    private void activar() {
        if (!sesion.debeUsarDobleFactor()) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "El doble factor es solo para administradores.");
            return;
        }
        try {
            // Para reemplazarlo desde la sesión abierta, la contraseña: quien encuentre la sesión
            // abierta no puede cambiar el doble factor por uno propio. Cada error cuenta para el
            // bloqueo; si la bloquea, se cierra la sesión.
            if (!obligatorio) {
                usuarios.confirmarContrasena(sesion.getId(), vista.getContrasena());
            }
            if (vista.getCodigo().isBlank()) {
                Mensajes.mostrar(Alert.AlertType.WARNING, "Escribe el código de 6 dígitos que muestra la app.");
                return;
            }
            Optional<List<String>> codigos = dobleFactor.activar(sesion.getId(), clave, vista.getCodigo());
            if (codigos.isEmpty()) {
                Mensajes.mostrar(Alert.AlertType.WARNING, "El código no coincide.\n"
                        + "Revisa que escribiste bien la clave en la app y que la hora del teléfono y la de la PC "
                        + "sean correctas. Luego escribe el código que se ve ahora.");
                vista.limpiarCodigo();
                return;
            }
            Arrays.fill(clave, (byte) 0);   // ya quedó guardada; esta copia no hace falta
            alActivar.accept(codigos.get());
        } catch (ContrasenaIncorrectaException ex) {
            if (ex.isCuentaBloqueada()) {
                Arrays.fill(clave, (byte) 0);
                alBloquearse.run();
                return;
            }
            Mensajes.mostrar(Alert.AlertType.WARNING, "La contraseña no es correcta.");
            vista.limpiarContrasena();
        } catch (IllegalArgumentException | IllegalStateException ex) {
            Mensajes.mostrar(Alert.AlertType.WARNING, ex.getMessage());
        } catch (RuntimeException ex) {
            Mensajes.mostrar(Alert.AlertType.ERROR, Mensajes.traducirError(ex));
        }
    }
}

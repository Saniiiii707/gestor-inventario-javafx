package com.inventario.controlador;

import com.inventario.dao.ConfiguracionDAO;
import com.inventario.dao.DobleFactorDAO;
import com.inventario.dao.UsuarioDAO;
import com.inventario.modelo.Rol;
import com.inventario.modelo.Usuario;
import com.inventario.vista.Mensajes;
import com.inventario.vista.UsuariosView;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import javafx.scene.control.Alert;

public final class UsuariosController {

    private final UsuarioDAO dao = new UsuarioDAO();
    private final UsuariosView vista;
    private final Usuario sesion; // quien inició sesión (no confundir con el usuario que se crea)
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/uuuu");

    public UsuariosController(UsuariosView vista, Usuario sesion) {
        this.vista = vista;
        this.sesion = sesion;
        vista.setIdSesion(sesion.getId());
        vista.setOnCrear(this::crear);
        vista.setOnCambiarRol(this::cambiarRol);
        vista.setOnCambiarVencimiento(this::cambiarVencimiento);
        vista.setOnRestablecer(this::restablecerContrasena);
        vista.setOnDesactivar(this::desactivar);
        vista.setOnReactivar(this::reactivar);
        vista.setOnReiniciarDobleFactor(this::reiniciarDobleFactor);
        vista.setOnDesbloquear(this::desbloquear);
        recargar();
    }

    // Al entrar a la pestaña: la política puede haber cambiado en Parámetros
    public void recargar() {
        vista.setUsuarios(dao.listar());
        vista.setReglas(new ConfiguracionDAO().leer().describirPolitica());
    }

    // True si la fecha escrita sirve (vacía, hoy o posterior); si no, avisa.
    // El DAO la vuelve a comprobar.
    private boolean vencimientoAceptado() {
        try {
            LocalDate fecha = vista.getVencimientoIngresado();
            if (fecha != null && fecha.isBefore(LocalDate.now())) {
                Mensajes.mostrar(Alert.AlertType.WARNING, "La fecha de vencimiento no puede ser anterior a hoy.");
                return false;
            }
            return true;
        } catch (IllegalArgumentException ex) {
            Mensajes.mostrar(Alert.AlertType.WARNING, ex.getMessage());
            return false;
        }
    }

    private void crear() {
        // Defensa en profundidad: la pestaña solo existe para quien puede, pero se vuelve a comprobar
        if (!sesion.puedeGestionarUsuarios()) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "No tienes permiso para gestionar usuarios.");
            return;
        }

        // a) Rol (se revisa aparte para no borrar el usuario si lo único que falta es el rol)
        Rol rol = vista.getRolElegido();
        if (rol == null) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "Elige un rol.");
            return;
        }

        // b) Nombre de usuario: si es inválido, se borra solo ese campo
        Usuario nuevo;
        try {
            nuevo = new Usuario(vista.getUsuarioIngresado(), rol);
        } catch (IllegalArgumentException ex) {
            Mensajes.mostrar(Alert.AlertType.WARNING, ex.getMessage());
            vista.limpiarUsuario();
            return;
        }

        // c) Vencimiento (opcional)
        if (!vencimientoAceptado()) {
            return;
        }
        nuevo.setVenceEl(vista.getVencimientoIngresado());

        // d) Contraseñas: si fallan, se borran solo ellas
        String contrasena = vista.getContrasenaIngresada();
        if (!ValidacionContrasena.contrasenaAceptada(contrasena, vista.getRepeticionIngresada(),
                nuevo.getUsername(), vista::limpiarContrasenas)) {
            return;
        }

        // e) Guardar
        try {
            dao.crear(nuevo, contrasena, sesion.getId());
            Mensajes.mostrar(Alert.AlertType.INFORMATION,
                    "Usuario \"" + nuevo.getUsername() + "\" creado como " + nuevo.getRol() + ".\n"
                    + "Deberá cambiar la contraseña la primera vez que inicie sesión.");
            vista.limpiarFormulario();
            recargar();
        } catch (RuntimeException ex) {
            if (Mensajes.esErrorDeDuplicado(ex)) {
                Mensajes.mostrar(Alert.AlertType.WARNING,
                        "Ya existe un usuario llamado \"" + nuevo.getUsername() + "\". Elige otro nombre.");
                vista.limpiarUsuario();
            } else {
                Mensajes.mostrar(Alert.AlertType.ERROR, Mensajes.traducirError(ex));
            }
        }
    }

    // Devuelve el usuario elegido si se puede modificar; si no, avisa y devuelve null
    private Usuario elegidoParaModificar() {
        if (!sesion.puedeGestionarUsuarios()) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "No tienes permiso para gestionar usuarios.");
            return null;
        }
        Usuario elegido = vista.getSeleccionado();
        if (elegido == null) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "Selecciona un usuario de la tabla.");
            return null;
        }
        // Protección: nadie se modifica a sí mismo desde aquí (ni rol, ni estado, ni contraseña)
        if (elegido.getId() == sesion.getId()) {
            Mensajes.mostrar(Alert.AlertType.WARNING,
                    "No puedes modificar tu propia cuenta desde aquí. Pídeselo a otro administrador.");
            return null;
        }
        return elegido;
    }

    // Ejecuta una acción sobre un usuario y maneja el resultado igual para todas
    private void ejecutar(Runnable accion, String mensajeExito) {
        ejecutar(accion, mensajeExito, () -> { });
    }

    private void ejecutar(Runnable accion, String mensajeExito, Runnable siHayAviso) {
        try {
            accion.run();
            Mensajes.mostrar(Alert.AlertType.INFORMATION, mensajeExito);
            vista.limpiarFormulario();
            recargar();
        } catch (IllegalArgumentException | IllegalStateException ex) {
            Mensajes.mostrar(Alert.AlertType.WARNING, ex.getMessage());   // por ejemplo, el último ADMIN
            siHayAviso.run();
        } catch (RuntimeException ex) {
            Mensajes.mostrar(Alert.AlertType.ERROR, Mensajes.traducirError(ex));
        }
    }

    private void cambiarRol() {
        Usuario elegido = elegidoParaModificar();
        Rol nuevoRol = vista.getRolElegido();
        if (elegido == null || nuevoRol == null) {
            return;
        }
        if (!Mensajes.confirmar("¿Cambiar el rol de \"" + elegido.getUsername() + "\" a " + nuevoRol + "?")) {
            return;
        }
        ejecutar(() -> dao.cambiarRol(elegido.getId(), nuevoRol, sesion.getId()),
                "\"" + elegido.getUsername() + "\" ahora es " + nuevoRol + ".");
    }

    private void cambiarVencimiento() {
        Usuario elegido = elegidoParaModificar();
        if (elegido == null) {
            return;
        }
        if (!vencimientoAceptado()) {
            return;
        }
        LocalDate fecha = vista.getVencimientoIngresado();
        String texto = fecha == null ? "sin fecha de vencimiento" : "con vencimiento el " + FECHA.format(fecha);
        if (!Mensajes.confirmar("¿Dejar a \"" + elegido.getUsername() + "\" " + texto + "?\n"
                + "Al pasar esa fecha la cuenta se desactiva hasta que un administrador la renueve.")) {
            return;
        }
        ejecutar(() -> dao.cambiarVencimiento(elegido.getId(), fecha, sesion.getId()),
                "\"" + elegido.getUsername() + "\" quedó " + texto + ".");
    }

    private void desactivar() {
        Usuario elegido = elegidoParaModificar();
        if (elegido == null) {
            return;
        }
        if (!Mensajes.confirmar("¿Desactivar a \"" + elegido.getUsername() + "\"?\n"
                + "No podrá iniciar sesión, pero su historial de movimientos se conserva.")) {
            return;
        }
        ejecutar(() -> dao.desactivar(elegido.getId(), sesion.getId()),
                "\"" + elegido.getUsername() + "\" fue desactivado.");
    }

    private void reactivar() {
        Usuario elegido = elegidoParaModificar();
        if (elegido == null) {
            return;
        }
        ejecutar(() -> dao.reactivar(elegido.getId(), sesion.getId()),
                "\"" + elegido.getUsername() + "\" fue reactivado.");
    }

    // Paso 6: para quien perdió el teléfono. Le pone además una contraseña temporal (la de los
    // campos de arriba): al entrar la cambia y recién después activa el doble factor de nuevo. Así,
    // si su contraseña estaba robada, quien la tiene no puede inscribir su propio teléfono.
    private void reiniciarDobleFactor() {
        Usuario elegido = elegidoParaModificar();
        if (elegido == null) {
            return;
        }
        String contrasena = vista.getContrasenaIngresada();
        if (!ValidacionContrasena.contrasenaAceptada(contrasena, vista.getRepeticionIngresada(),
                elegido.getUsername(), vista::limpiarContrasenas)) {
            return;
        }
        if (!Mensajes.confirmar("¿Reiniciar el doble factor de \"" + elegido.getUsername() + "\"?\n"
                + "Su app de autenticación y sus códigos de recuperación dejarán de servir, y su contraseña "
                + "pasa a ser la que escribiste. Al iniciar sesión tendrá que cambiarla y activar el doble "
                + "factor de nuevo.\n\n"
                + "Hazlo solo si comprobaste en persona que es quien lo pide.")) {
            return;
        }
        ejecutar(() -> new DobleFactorDAO().reiniciar(elegido.getId(), contrasena, sesion.getId()),
                "Doble factor de \"" + elegido.getUsername() + "\" reiniciado y contraseña restablecida.\n"
                + "Comunícale la contraseña en persona. Al entrar deberá cambiarla y activar el doble factor.",
                vista::limpiarContrasenas);
    }

    // Quita un bloqueo por intentos fallidos: el de 100 seguidos solo se quita aquí; uno de unos
    // minutos, también (auditado)
    private void desbloquear() {
        Usuario elegido = elegidoParaModificar();
        if (elegido == null) {
            return;
        }
        if (!Mensajes.confirmar("¿Desbloquear a \"" + elegido.getUsername() + "\"?\n"
                + "Se bloqueó por intentos fallidos: alguien pudo estar probando contraseñas o códigos. "
                + "Si no fue esa persona, restablece también su contraseña.")) {
            return;
        }
        ejecutar(() -> dao.desbloquear(elegido.getId(), sesion.getId()),
                "\"" + elegido.getUsername() + "\" fue desbloqueado.");
    }

    private void restablecerContrasena() {
        Usuario elegido = elegidoParaModificar();
        if (elegido == null) {
            return;
        }
        String contrasena = vista.getContrasenaIngresada();
        if (!ValidacionContrasena.contrasenaAceptada(contrasena, vista.getRepeticionIngresada(),
                elegido.getUsername(), vista::limpiarContrasenas)) {
            return;
        }
        if (!Mensajes.confirmar("¿Restablecer la contraseña de \"" + elegido.getUsername() + "\"?")) {
            return;
        }
        ejecutar(() -> dao.restablecerContrasena(elegido.getId(), contrasena, sesion.getId()),
                "Contraseña de \"" + elegido.getUsername() + "\" restablecida.\n"
                + "Comunícasela en persona. Deberá cambiarla al iniciar sesión.",
                vista::limpiarContrasenas);
    }
}

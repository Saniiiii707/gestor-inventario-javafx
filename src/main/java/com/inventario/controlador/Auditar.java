package com.inventario.controlador;

import com.inventario.dao.AuditoriaDAO;
import com.inventario.modelo.AccionAuditada;
import com.inventario.modelo.Usuario;
import java.util.logging.Level;
import java.util.logging.Logger;

// Audita acciones que no cambian datos (exportar, copia manual, cerrar sesión). Se llama
// después de que la acción salió bien. Si la auditoría no se puede guardar, la acción ya está
// hecha: se registra el error (SEVERE) y se sigue.
public final class Auditar {

    private static final Logger LOG = Logger.getLogger(Auditar.class.getName());

    private Auditar() { }

    public static void accion(Usuario usuario, AccionAuditada accion, String detalle) {
        try {
            new AuditoriaDAO().registrar(usuario.getId(), accion, detalle);
        } catch (RuntimeException e) {
            // No se registra el detalle: puede traer una ruta que eligió el usuario
            LOG.log(Level.SEVERE, "No se pudo auditar " + accion.name(), e);
        }
    }
}

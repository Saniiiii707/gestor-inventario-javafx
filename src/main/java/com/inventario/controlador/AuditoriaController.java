package com.inventario.controlador;

import com.inventario.dao.AuditoriaDAO;
import com.inventario.dao.UsuarioDAO;
import com.inventario.modelo.AccionAuditada;
import com.inventario.modelo.EventoAcceso;
import com.inventario.modelo.EventoAuditoria;
import com.inventario.modelo.FiltroRegistros;
import com.inventario.modelo.ResultadoAcceso;
import com.inventario.modelo.Usuario;
import com.inventario.vista.AuditoriaView;
import com.inventario.vista.AuditoriaView.OpcionAccion;
import com.inventario.vista.AuditoriaView.OpcionUsuario;
import com.inventario.vista.AuditoriaView.Registro;
import com.inventario.vista.Mensajes;
import java.util.ArrayList;
import java.util.List;
import javafx.scene.control.Alert;

public final class AuditoriaController {

    private final AuditoriaDAO dao = new AuditoriaDAO();
    private final UsuarioDAO usuarioDAO = new UsuarioDAO();
    private final AuditoriaView vista;
    private final Usuario sesion;

    public AuditoriaController(AuditoriaView vista, Usuario sesion) {
        this.vista = vista;
        this.sesion = sesion;
        vista.setOnCambiarRegistro(this::recargar);
        vista.setOnBuscar(this::buscar);
        vista.setOnQuitarFiltros(() -> {
            vista.limpiarFiltros();
            buscar();
        });
        recargar();
    }

    // Al entrar a la pestaña o cambiar de registro: opciones frescas (puede haber usuarios nuevos)
    public void recargar() {
        Registro registro = vista.getRegistro();
        vista.prepararPara(registro, opcionesUsuario(registro), opcionesAccion(registro));
        buscar();
    }

    private List<OpcionUsuario> opcionesUsuario(Registro registro) {
        List<OpcionUsuario> opciones = new ArrayList<>();
        opciones.add(new OpcionUsuario("Todos los usuarios", FiltroRegistros.Quien.TODOS, null));
        // En auditoría, sin usuario = lo hizo la aplicación; en accesos, el usuario escrito no existía
        opciones.add(registro == Registro.AUDITORIA
                ? new OpcionUsuario("Sistema", FiltroRegistros.Quien.NINGUNO, null)
                : new OpcionUsuario("(usuario inexistente)", FiltroRegistros.Quien.NINGUNO, null));
        for (Usuario u : usuarioDAO.listar()) {
            opciones.add(new OpcionUsuario(u.getUsername(), FiltroRegistros.Quien.UNO, u.getId()));
        }
        return opciones;
    }

    private static List<OpcionAccion> opcionesAccion(Registro registro) {
        List<OpcionAccion> opciones = new ArrayList<>();
        if (registro == Registro.AUDITORIA) {
            opciones.add(new OpcionAccion("Todas las acciones", null));
            for (AccionAuditada a : AccionAuditada.values()) {
                opciones.add(new OpcionAccion(a.toString(), a.name()));
            }
        } else {
            opciones.add(new OpcionAccion("Todos los resultados", null));
            for (ResultadoAcceso r : ResultadoAcceso.values()) {
                opciones.add(new OpcionAccion(AuditoriaView.textoResultado(r.name()), r.name()));
            }
        }
        return opciones;
    }

    private void buscar() {
        // Defensa en profundidad: la pestaña solo existe para quien puede, pero se vuelve a comprobar
        if (!sesion.puedeVerAuditoria()) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "No tienes permiso para ver la auditoría.");
            return;
        }
        FiltroRegistros filtro;
        try {
            OpcionUsuario quien = vista.getUsuarioElegido();
            OpcionAccion accion = vista.getAccionElegida();
            filtro = new FiltroRegistros(vista.getDesde(), vista.getHasta(),
                    quien == null ? FiltroRegistros.Quien.TODOS : quien.quien(),
                    quien == null ? null : quien.id(),
                    accion == null ? null : accion.valor());
        } catch (IllegalArgumentException ex) {
            Mensajes.mostrar(Alert.AlertType.WARNING, ex.getMessage());
            return;
        }
        try {
            if (vista.getRegistro() == Registro.AUDITORIA) {
                List<EventoAuditoria> eventos = dao.listar(filtro);
                vista.mostrarAuditoria(eventos, eventos.size() >= AuditoriaDAO.MAX_FILAS);
            } else {
                List<EventoAcceso> eventos = dao.listarAccesos(filtro);
                vista.mostrarAccesos(eventos, eventos.size() >= AuditoriaDAO.MAX_FILAS);
            }
        } catch (RuntimeException ex) {
            Mensajes.mostrar(Alert.AlertType.ERROR, Mensajes.traducirError(ex));
        }
    }
}

package com.inventario.dao;

import com.inventario.modelo.AccionAuditada;
import com.inventario.modelo.EventoAcceso;
import com.inventario.modelo.EventoAuditoria;
import com.inventario.modelo.FiltroRegistros;
import com.inventario.modelo.ResultadoAcceso;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

// Tabla auditoria (paso 5, Seguridad II): quién, cuándo, qué hizo, valor anterior y nuevo.
// Los cambios de datos registran su auditoría dentro de su propia transacción (con la conexión
// que reciben); las acciones sin cambio de datos (sesión, copia, exportación) usan registrar().
public class AuditoriaDAO {

    // Tope de filas en pantalla: la rotación mantiene la tabla chica, esto es solo una defensa
    public static final int MAX_FILAS = 5000;

    static final String ENTIDAD_USUARIO = "usuario";
    static final String ENTIDAD_CATEGORIA = "categoría";
    static final String ENTIDAD_PROVEEDOR = "proveedor";
    static final String ENTIDAD_PRODUCTO = "producto";

    private static final String INSERTAR = """
        INSERT INTO auditoria (usuario_id, accion, entidad, entidad_id, entidad_nombre, valor_anterior, valor_nuevo)
        VALUES (?, ?, ?, ?, ?, ?, ?)
        """;

    // Dentro de la transacción del cambio. actorId null = la propia aplicación ("Sistema").
    // El nombre del registro se guarda tal como está en ese momento (después del cambio), así la
    // fila se sigue entendiendo aunque más adelante se renombre o se borre.
    static void registrar(Connection conn, Integer actorId, AccionAuditada accion, String entidad,
                          Integer entidadId, String valorAnterior, String valorNuevo) throws SQLException {
        registrar(conn, actorId, accion, entidad, entidadId, nombreActual(conn, entidad, entidadId),
                valorAnterior, valorNuevo);
    }

    static void registrar(Connection conn, Integer actorId, AccionAuditada accion, String entidad,
                          Integer entidadId, Cambios cambios) throws SQLException {
        registrar(conn, actorId, accion, entidad, entidadId, cambios.textoAnterior(), cambios.textoNuevo());
    }

    // Para las bajas: el registro ya no existe, así que quien llama pasa el nombre que tenía
    static void registrarBaja(Connection conn, Integer actorId, AccionAuditada accion, String entidad,
                              int entidadId, String nombre, Cambios cambios) throws SQLException {
        registrar(conn, actorId, accion, entidad, entidadId, nombre, cambios.textoAnterior(), cambios.textoNuevo());
    }

    private static void registrar(Connection conn, Integer actorId, AccionAuditada accion, String entidad,
                                  Integer entidadId, String entidadNombre, String valorAnterior,
                                  String valorNuevo) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(INSERTAR)) {
            ponerEntero(ps, 1, actorId);
            ps.setString(2, accion.name());
            ps.setString(3, entidad);
            ponerEntero(ps, 4, entidadId);
            ps.setString(5, entidadNombre);
            ps.setString(6, valorAnterior);
            ps.setString(7, valorNuevo);
            ps.executeUpdate();
        }
    }

    // Nombre que tiene ahora el registro (nombre de usuario, de categoría, etc.), o null.
    // Una consulta fija: la entidad va como parámetro, nunca dentro del SQL.
    private static final String NOMBRE_ACTUAL = """
        SELECT CASE ?1
            WHEN 'usuario' THEN (SELECT username FROM usuarios WHERE id = ?2)
            WHEN 'categoría' THEN (SELECT nombre FROM categorias WHERE id = ?2)
            WHEN 'proveedor' THEN (SELECT nombre FROM proveedores WHERE id = ?2)
            WHEN 'producto' THEN (SELECT nombre FROM productos WHERE id = ?2)
        END
        """;

    private static String nombreActual(Connection conn, String entidad, Integer entidadId) throws SQLException {
        if (entidad == null || entidadId == null) {
            return null;
        }
        try (PreparedStatement ps = conn.prepareStatement(NOMBRE_ACTUAL)) {
            ps.setString(1, entidad);
            ps.setInt(2, entidadId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    // Para acciones que no cambian datos: cerrar sesión, copia manual, exportar a CSV.
    // detalle no debe llevar contraseñas ni nada secreto (quien llama arma un texto fijo).
    public void registrar(Integer actorId, AccionAuditada accion, String detalle) {
        Transaccion.ejecutar("Error al registrar la auditoría",
                conn -> registrar(conn, actorId, accion, null, null, null, detalle));
    }

    // Orden: lo más reciente primero
    public List<EventoAuditoria> listar(FiltroRegistros filtro) {
        // Parámetros numerados (?1, ?2...) para reusarlos: así el SQL es fijo y no se arma
        // concatenando según los filtros. entidad_nombre vacío (filas anteriores a esa columna):
        // se usa el nombre actual, si el registro todavía existe.
        String sql = """
            SELECT a.id, a.fecha, a.usuario_id, u.username, a.accion, a.entidad, a.entidad_id,
                   COALESCE(a.entidad_nombre, CASE a.entidad
                       WHEN 'usuario' THEN (SELECT username FROM usuarios WHERE id = a.entidad_id)
                       WHEN 'categoría' THEN (SELECT nombre FROM categorias WHERE id = a.entidad_id)
                       WHEN 'proveedor' THEN (SELECT nombre FROM proveedores WHERE id = a.entidad_id)
                       WHEN 'producto' THEN (SELECT nombre FROM productos WHERE id = a.entidad_id)
                   END) AS entidad_nombre,
                   a.valor_anterior, a.valor_nuevo
            FROM auditoria a LEFT JOIN usuarios u ON u.id = a.usuario_id
            WHERE (?1 IS NULL OR a.fecha >= ?1)
              AND (?2 IS NULL OR a.fecha < ?2)
              AND (?3 = 'TODOS' OR (?3 = 'NINGUNO' AND a.usuario_id IS NULL)
                   OR (?3 = 'UNO' AND a.usuario_id = ?4))
              AND (?5 IS NULL OR a.accion = ?5)
            ORDER BY a.id DESC
            LIMIT ?6
            """;
        List<EventoAuditoria> eventos = new ArrayList<>();
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ponerFiltro(ps, filtro);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int entidadLeida = rs.getInt("entidad_id");
                    Integer entidadId = rs.wasNull() ? null : Integer.valueOf(entidadLeida);
                    rs.getInt("usuario_id");
                    String usuario = rs.wasNull() ? "Sistema" : rs.getString("username");
                    eventos.add(new EventoAuditoria(
                            rs.getLong("id"),
                            rs.getString("fecha"),
                            usuario,
                            AccionAuditada.valueOf(rs.getString("accion")),
                            rs.getString("entidad"),
                            entidadId,
                            rs.getString("entidad_nombre"),
                            rs.getString("valor_anterior"),
                            rs.getString("valor_nuevo")));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al listar la auditoría", e);
        }
        return eventos;
    }

    // Intentos de inicio de sesión. NINGUNO = el usuario escrito no existía.
    public List<EventoAcceso> listarAccesos(FiltroRegistros filtro) {
        String sql = """
            SELECT id, fecha, usuario_intentado, resultado
            FROM registro_accesos
            WHERE (?1 IS NULL OR fecha >= ?1)
              AND (?2 IS NULL OR fecha < ?2)
              AND (?3 = 'TODOS' OR (?3 = 'NINGUNO' AND usuario_id IS NULL)
                   OR (?3 = 'UNO' AND usuario_id = ?4))
              AND (?5 IS NULL OR resultado = ?5)
            ORDER BY id DESC
            LIMIT ?6
            """;
        List<EventoAcceso> eventos = new ArrayList<>();
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ponerFiltro(ps, filtro);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    eventos.add(new EventoAcceso(
                            rs.getLong("id"),
                            rs.getString("fecha"),
                            rs.getString("usuario_intentado"),
                            ResultadoAcceso.valueOf(rs.getString("resultado"))));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al listar los accesos", e);
        }
        return eventos;
    }

    private static void ponerFiltro(PreparedStatement ps, FiltroRegistros filtro) throws SQLException {
        ps.setString(1, inicioDelDia(filtro.desde()));
        // "hasta" incluye todo ese día: se compara con el inicio del día siguiente
        ps.setString(2, filtro.hasta() == null ? null : inicioDelDia(filtro.hasta().plusDays(1)));
        ps.setString(3, filtro.quien().name());
        ponerEntero(ps, 4, filtro.usuarioId());
        ps.setString(5, filtro.accion());
        ps.setInt(6, MAX_FILAS);
    }

    // Las fechas se guardan como 'AAAA-MM-DD HH:MM:SS' (hora local): se comparan como texto
    static String inicioDelDia(LocalDate dia) {
        return dia == null ? null : dia + " 00:00:00";
    }

    private static void ponerEntero(PreparedStatement ps, int indice, Integer valor) throws SQLException {
        if (valor == null) {
            ps.setNull(indice, Types.INTEGER);
        } else {
            ps.setInt(indice, valor);
        }
    }
}

package com.inventario.dao;

import com.inventario.modelo.AccionAuditada;
import com.inventario.util.CodigosRecuperacion;
import com.inventario.util.Contrasenas;
import com.inventario.util.Totp;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

// Doble factor (paso 6, Seguridad III): clave TOTP en usuarios.totp_clave y códigos de
// recuperación en codigos_recuperacion (BCrypt). Nada de esto va nunca a la auditoría ni al
// registro de errores: solo que se activó, se reinició o se usó un código.
public class DobleFactorDAO {

    // YA_USADO: el código es correcto pero ya se aceptó antes (RFC 6238 §5.2). Es un rechazo,
    // pero se puede explicar ("espera el siguiente") sin dar pistas sobre un código equivocado.
    public enum Tipo { TOTP, RECUPERACION, INCORRECTO, YA_USADO }

    // Resultado de comprobar un código. restantes = códigos de recuperación sin usar.
    public record Verificacion(Tipo tipo, int restantes) {
        public boolean correcta() {
            return tipo == Tipo.TOTP || tipo == Tipo.RECUPERACION;
        }
    }

    // Hash de relleno, para que un prefijo inexistente tarde lo mismo que uno existente
    // (como hace el login con un usuario inexistente). Se calcula la primera vez que se usa.
    private static final class Relleno {
        static final String HASH = Contrasenas.hashear("relleno-codigo-de-recuperacion");
    }

    public boolean estaActivado(int usuarioId) {
        try (Connection conn = Database.getConnection()) {
            return estaActivado(conn, usuarioId);
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer el doble factor", e);
        }
    }

    static boolean estaActivado(Connection conn, int usuarioId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT totp_clave IS NOT NULL FROM usuarios WHERE id = ?")) {
            ps.setInt(1, usuarioId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) == 1;
            }
        }
    }

    public int codigosSinUsar(int usuarioId) {
        try (Connection conn = Database.getConnection()) {
            return codigosSinUsar(conn, usuarioId);
        } catch (SQLException e) {
            throw new RuntimeException("Error al contar los códigos de recuperación", e);
        }
    }

    private static int codigosSinUsar(Connection conn, int usuarioId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM codigos_recuperacion WHERE usuario_id = ? AND usado_el IS NULL")) {
            ps.setInt(1, usuarioId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    // Activa (o reemplaza) el doble factor con una clave nueva. La clave solo se guarda si el
    // código escrito se generó con ella: así se comprueba que la app de autenticación quedó bien
    // configurada. Devuelve los 10 códigos de recuperación en claro, para mostrarlos una sola vez,
    // o vacío si el código no corresponde. Solo para ADMIN (Usuario.debeUsarDobleFactor).
    public Optional<List<String>> activar(int usuarioId, byte[] clave, String codigo) {
        return activar(usuarioId, clave, codigo, Instant.now());
    }

    Optional<List<String>> activar(int usuarioId, byte[] clave, String codigo, Instant ahora) {
        if (clave == null || clave.length != Totp.BYTES_CLAVE) {
            throw new IllegalArgumentException("Clave de doble factor inválida.");
        }
        OptionalLong paso = Totp.verificar(clave, codigo, Totp.paso(ahora), Long.MIN_VALUE);
        if (paso.isEmpty()) {
            return Optional.empty();
        }
        List<String> codigos = CodigosRecuperacion.generar();
        // BCrypt costo 12 tarda ~0,3 s por código: los 10 en paralelo, para no congelar la
        // pantalla ~3 s. Se calcula antes de abrir la transacción.
        List<String> hashes = codigos.parallelStream().map(Contrasenas::hashear).toList();

        Transaccion.ejecutar("Error al activar el doble factor", conn -> {
            boolean teniaUno = estaActivado(conn, usuarioId);
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE usuarios SET totp_clave = ?, totp_ultimo_paso = ? WHERE id = ? AND rol = 'ADMIN'")) {
                ps.setBytes(1, clave);
                // El código usado para activar ya no vale para entrar (RFC 6238 §5.2)
                ps.setLong(2, paso.getAsLong());
                ps.setInt(3, usuarioId);
                if (ps.executeUpdate() == 0) {
                    throw new IllegalStateException("El doble factor es solo para administradores.");
                }
            }
            borrarCodigos(conn, usuarioId);
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO codigos_recuperacion (usuario_id, prefijo, hash) VALUES (?, ?, ?)")) {
                for (int i = 0; i < codigos.size(); i++) {
                    ps.setInt(1, usuarioId);
                    ps.setString(2, CodigosRecuperacion.prefijo(codigos.get(i)));
                    ps.setString(3, hashes.get(i));
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            // Sin la clave ni los códigos: solo el hecho
            AuditoriaDAO.registrar(conn, usuarioId, AccionAuditada.DOBLE_FACTOR_ACTIVADO,
                    AuditoriaDAO.ENTIDAD_USUARIO, usuarioId,
                    teniaUno ? "doble factor: activado (clave anterior)" : "doble factor: no activado",
                    "doble factor: activado (clave nueva); códigos de recuperación: " + codigos.size());
        });
        return Optional.of(codigos);
    }

    // Otro ADMIN reinicia el doble factor de una cuenta (por ejemplo, perdió el teléfono): se
    // borran la clave y los códigos y, al entrar, tendrá que activarlo de nuevo.
    // También le pone una contraseña temporal que deberá cambiar al entrar (antes de activar el
    // doble factor): si su contraseña estaba robada, quien la tiene no puede inscribir su propio
    // teléfono. Todo en una transacción; se audita el reinicio y el restablecimiento.
    public void reiniciar(int usuarioId, String contrasenaTemporal, int actorId) {
        if (usuarioId == actorId) {
            throw new IllegalArgumentException("No puedes reiniciar tu propio doble factor: pídeselo a otro "
                    + "administrador, o entra con un código de recuperación y configúralo de nuevo.");
        }
        String hash = new UsuarioDAO().hashDeContrasenaTemporal(usuarioId, contrasenaTemporal);
        Transaccion.ejecutar("Error al reiniciar el doble factor", conn -> {
            if (!borrar(conn, usuarioId)) {
                throw new IllegalStateException("Esa cuenta no tiene el doble factor activado.");
            }
            AuditoriaDAO.registrar(conn, actorId, AccionAuditada.DOBLE_FACTOR_REINICIADO,
                    AuditoriaDAO.ENTIDAD_USUARIO, usuarioId, "doble factor: activado", "doble factor: no activado");
            UsuarioDAO.guardarContrasenaTemporal(conn, usuarioId, hash, actorId);
        });
    }

    // Borra la clave y los códigos (al reiniciar o al pasar a VENDEDOR). True si tenía uno.
    static boolean borrar(Connection conn, int usuarioId) throws SQLException {
        boolean tenia = estaActivado(conn, usuarioId);
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE usuarios SET totp_clave = NULL, totp_ultimo_paso = NULL WHERE id = ?")) {
            ps.setInt(1, usuarioId);
            ps.executeUpdate();
        }
        borrarCodigos(conn, usuarioId);
        return tenia;
    }

    private static void borrarCodigos(Connection conn, int usuarioId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM codigos_recuperacion WHERE usuario_id = ?")) {
            ps.setInt(1, usuarioId);
            ps.executeUpdate();
        }
    }

    // Segundo paso del inicio de sesión: un código de 6 dígitos o uno de recuperación.
    // El bloqueo y el registro de accesos los maneja UsuarioDAO.verificarSegundoFactor.
    Verificacion verificar(int usuarioId, String escrito, Instant ahora) {
        String texto = escrito == null ? "" : escrito.strip();
        if (texto.replace(" ", "").length() == Totp.DIGITOS) {
            return verificarTotp(usuarioId, texto, ahora);
        }
        return verificarRecuperacion(usuarioId, texto);
    }

    private Verificacion verificarTotp(int usuarioId, String codigo, Instant ahora) {
        try (Connection conn = Database.getConnection()) {
            byte[] clave;
            long ultimoPaso;
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT totp_clave, totp_ultimo_paso FROM usuarios WHERE id = ?")) {
                ps.setInt(1, usuarioId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next() || rs.getBytes(1) == null) {
                        return new Verificacion(Tipo.INCORRECTO, 0);
                    }
                    clave = rs.getBytes(1);
                    long leido = rs.getLong(2);
                    ultimoPaso = rs.wasNull() ? Long.MIN_VALUE : leido;
                }
            }
            long pasoActual = Totp.paso(ahora);
            OptionalLong paso = Totp.verificar(clave, codigo, pasoActual, ultimoPaso);
            if (paso.isEmpty()) {
                return new Verificacion(Totp.yaUsado(clave, codigo, pasoActual, ultimoPaso)
                        ? Tipo.YA_USADO : Tipo.INCORRECTO, 0);
            }
            if (!consumirPaso(conn, usuarioId, paso.getAsLong())) {
                return new Verificacion(Tipo.YA_USADO, 0);   // otro intento lo usó recién
            }
            return new Verificacion(Tipo.TOTP, codigosSinUsar(conn, usuarioId));
        } catch (SQLException e) {
            throw new RuntimeException("Error al comprobar el código", e);
        }
    }

    // RFC 6238 §5.2: el mismo código no vale dos veces. La condición en el UPDATE hace que, si
    // dos intentos llegan a la vez con el mismo código, solo uno lo consiga (el otro ve 0 filas).
    // Aparte para poder probar esa condición sin depender de dos hilos.
    static boolean consumirPaso(Connection conn, int usuarioId, long paso) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("""
                UPDATE usuarios SET totp_ultimo_paso = ?
                WHERE id = ? AND (totp_ultimo_paso IS NULL OR totp_ultimo_paso < ?)
                """)) {
            ps.setLong(1, paso);
            ps.setInt(2, usuarioId);
            ps.setLong(3, paso);
            return ps.executeUpdate() == 1;
        }
    }

    // Un solo uso: la condición evita que dos intentos simultáneos usen el mismo código
    static boolean marcarCodigoUsado(Connection conn, int filaId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("""
                UPDATE codigos_recuperacion SET usado_el = datetime('now', 'localtime')
                WHERE id = ? AND usado_el IS NULL
                """)) {
            ps.setInt(1, filaId);
            return ps.executeUpdate() == 1;
        }
    }

    private Verificacion verificarRecuperacion(int usuarioId, String escrito) {
        String codigo = CodigosRecuperacion.normalizar(escrito);
        if (codigo == null) {
            return new Verificacion(Tipo.INCORRECTO, 0);
        }
        Integer filaId = null;
        String hash = null;
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement("""
                 SELECT id, hash FROM codigos_recuperacion
                 WHERE usuario_id = ? AND prefijo = ? AND usado_el IS NULL
                 """)) {
            ps.setInt(1, usuarioId);
            ps.setString(2, CodigosRecuperacion.prefijo(codigo));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    filaId = rs.getInt("id");
                    hash = rs.getString("hash");
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al comprobar el código de recuperación", e);
        }
        // Siempre una comprobación BCrypt, exista o no el prefijo (mismo tiempo de respuesta)
        boolean correcto = Contrasenas.verificar(codigo, hash == null ? Relleno.HASH : hash) && hash != null;
        if (!correcto) {
            return new Verificacion(Tipo.INCORRECTO, 0);
        }
        int fila = filaId;
        return Transaccion.ejecutarYDevolver("Error al usar el código de recuperación", conn -> {
            if (!marcarCodigoUsado(conn, fila)) {
                return new Verificacion(Tipo.INCORRECTO, 0);   // otro intento lo usó recién
            }
            int restantes = codigosSinUsar(conn, usuarioId);
            // Sin el código ni su prefijo: solo cuántos quedan
            AuditoriaDAO.registrar(conn, usuarioId, AccionAuditada.CODIGO_RECUPERACION_USADO,
                    AuditoriaDAO.ENTIDAD_USUARIO, usuarioId, null, "códigos sin usar: " + restantes);
            return new Verificacion(Tipo.RECUPERACION, restantes);
        });
    }
}

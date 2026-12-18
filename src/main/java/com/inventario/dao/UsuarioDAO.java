package com.inventario.dao;

import com.inventario.modelo.Rol;
import com.inventario.modelo.Usuario;
import com.inventario.util.Contrasenas;
import com.inventario.util.Validaciones;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Optional;
import com.inventario.modelo.ResultadoAcceso;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import com.inventario.modelo.AccionAuditada;
import com.inventario.modelo.Parametros;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;

public class UsuarioDAO {

    private static final String HASH_PROVISORIO = "provisorio";
    private static final int MAX_INTENTOS = 5;
    // Bloqueo creciente: cada 5 fallos seguidos la espera es más larga (5, 15 y después 60
    // minutos). Así se frena a quien prueba sin parar. El último escalón es de 60 minutos y no de
    // 24 horas (revisión de las correcciones, decidido con el auditor): con 24 h, alguien frente a
    // la PC dejaba afuera al ADMIN un día entero con unos 20 intentos. Otro ADMIN puede quitar
    // cualquier bloqueo con Desbloquear.
    // Tope (NIST SP 800-63B-4 §3.2.2: no más de 100 intentos fallidos seguidos por cuenta): al
    // llegar a 100 la cuenta queda bloqueada hasta que otro ADMIN la desbloquee desde Usuarios.
    // El contador de fallos seguidos solo vuelve a 0 al entrar bien (o al desbloquearla).
    public static final int MAX_FALLOS_SEGUIDOS = 100;

    private static final String HASH_DE_RELLENO = Contrasenas.hashear("relleno-para-igualar-tiempos");

    private final RegistroAccesoDAO registro = new RegistroAccesoDAO();
    private final ConfiguracionDAO configuracion = new ConfiguracionDAO();

    // La política de contraseñas vigente (pestaña Parámetros)
    private Parametros politica() {
        return configuracion.leer();
    }

    private record Cuenta(String username, String hash) { }

    private record Credenciales(int id, String username, String hash, Rol rol,
                                boolean activo, boolean bloqueado, boolean dobleFactor) { }

    // Resultado del primer paso (contraseña). faltaCodigo: la cuenta tiene doble factor y
    // todavía no entró: hay que pedir el código (verificarSegundoFactor) antes de abrir la sesión.
    public record Autenticacion(Usuario usuario, boolean faltaCodigo) { }

    // Resultado del segundo paso. conRecuperacion: entró con un código de recuperación;
    // restantes: cuántos le quedan sin usar.
    public record SegundoFactor(Usuario usuario, boolean conRecuperacion, int restantes) { }

    private final DobleFactorDAO dobleFactor = new DobleFactorDAO();

    public boolean necesitaConfiguracionInicial() {
        String sql = "SELECT COUNT(*) FROM usuarios WHERE password_hash <> ?";
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, HASH_PROVISORIO);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) == 0;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al revisar los usuarios", e);
        }
    }

    public void crearAdministradorInicial(Usuario admin, String contrasena) {
        if (!admin.esAdmin()) {
            throw new IllegalArgumentException("El primer usuario debe ser administrador.");
        }

        String hash = Contrasenas.hashear(
                Validaciones.contrasenaValida(contrasena, politica(), admin.getUsername()));

        Transaccion.ejecutar("Error al crear el administrador", conn -> {
            String sql = """
                UPDATE usuarios
                SET username = ?, password_hash = ?, rol = 'ADMIN', activo = 1,
                    intentos_fallidos = 0, bloqueado_hasta = NULL
                WHERE id = 1 AND password_hash = ?
                """;
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, admin.getUsername());
                ps.setString(2, hash);
                ps.setString(3, HASH_PROVISORIO);
                if (ps.executeUpdate() == 0) {
                    throw new IllegalStateException("El administrador inicial ya fue creado.");
                }
            }
            admin.setId(1);
            // Lo crea la propia persona: ella es quien queda registrada
            AuditoriaDAO.registrar(conn, 1, AccionAuditada.USUARIO_CREADO, AuditoriaDAO.ENTIDAD_USUARIO, 1,
                    new Cambios().nuevo("usuario", admin.getUsername()).nuevo("rol", Rol.ADMIN.name())
                            .nuevo("vencimiento", textoVencimiento(null)));
        });
    }

    // Lista para la pestaña Usuarios. No lee el hash: no hace falta para mostrar.
    public List<Usuario> listar() {
        // bloqueada: por el tope de fallos seguidos o por un bloqueo de unos minutos vigente
        String sql = "SELECT id, username, rol, activo, vence_el, totp_clave IS NOT NULL AS doble_factor, "
                + "(fallos_seguidos >= " + MAX_FALLOS_SEGUIDOS
                + " OR COALESCE(bloqueado_hasta > datetime('now', 'localtime'), 0)) AS bloqueada "
                + "FROM usuarios ORDER BY username";
        List<Usuario> usuarios = new ArrayList<>();
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                Usuario u = new Usuario(
                        rs.getInt("id"),
                        rs.getString("username"),
                        Rol.valueOf(rs.getString("rol")),
                        rs.getInt("activo") == 1,
                        fecha(rs.getString("vence_el")));
                u.setDobleFactor(rs.getInt("doble_factor") == 1);
                u.setBloqueada(rs.getInt("bloqueada") == 1);
                usuarios.add(u);
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al listar los usuarios", e);
        }
        return usuarios;
    }

    private static LocalDate fecha(String texto) {
        return texto == null ? null : LocalDate.parse(texto);
    }

    // Una fecha de vencimiento pasada desactivaría la cuenta en el acto: se rechaza
    private static void validarVencimiento(LocalDate venceEl) {
        if (venceEl != null && venceEl.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("La fecha de vencimiento no puede ser anterior a hoy.");
        }
    }

    private static void ponerFecha(PreparedStatement ps, int indice, LocalDate fecha) throws SQLException {
        if (fecha == null) {
            ps.setNull(indice, Types.VARCHAR);
        } else {
            ps.setString(indice, fecha.toString());   // AAAA-MM-DD, el formato del CHECK
        }
    }

    static String textoVencimiento(LocalDate venceEl) {
        return venceEl == null ? "no vence" : venceEl.toString();
    }

    // Crea un usuario nuevo con su contraseña inicial y, si tiene, su fecha de vencimiento
    public void crear(Usuario usuario, String contrasena, int actorId) {
        validarVencimiento(usuario.getVenceEl());
        // El hash (lento a propósito) se calcula antes de abrir la conexión
        String hash = Contrasenas.hashear(
                Validaciones.contrasenaValida(contrasena, politica(), usuario.getUsername()));
        Transaccion.ejecutar("Error al crear el usuario", conn -> {
            String sql = "INSERT INTO usuarios (username, password_hash, rol, activo, debe_cambiar_contrasena, vence_el) "
                    + "VALUES (?, ?, ?, 1, 1, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, usuario.getUsername());
                ps.setString(2, hash);
                ps.setString(3, usuario.getRol().name());
                ponerFecha(ps, 4, usuario.getVenceEl());
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) {
                        usuario.setId(rs.getInt(1));
                    }
                }
            }
            // Nunca la contraseña ni el hash: solo estos campos
            AuditoriaDAO.registrar(conn, actorId, AccionAuditada.USUARIO_CREADO, AuditoriaDAO.ENTIDAD_USUARIO,
                    usuario.getId(), new Cambios()
                            .nuevo("usuario", usuario.getUsername())
                            .nuevo("rol", usuario.getRol().name())
                            .nuevo("vencimiento", textoVencimiento(usuario.getVenceEl())));
        });
    }

    public Optional<Autenticacion> autenticar(String username, String contrasena) {
        if (username == null || contrasena == null) {
            return Optional.empty();
        }
        String buscado = username.trim().toLowerCase(Locale.ROOT);

        // Antes de buscar: las cuentas vencidas pasan a desactivadas (y quedan así hasta que un
        // ADMIN las renueve). Luego el login las rechaza como CUENTA_INACTIVA.
        desactivarVencidas();

        Optional<Credenciales> encontrado = buscarCredenciales(buscado);
        if (encontrado.isEmpty()) {
            Contrasenas.verificar(contrasena, HASH_DE_RELLENO);
            registro.registrar(buscado, null, ResultadoAcceso.USUARIO_INEXISTENTE);
            return Optional.empty();
        }
        Credenciales c = encontrado.get();
        boolean contrasenaCorrecta = Contrasenas.verificar(contrasena, c.hash());

        if (c.bloqueado()) {
            registro.registrar(buscado, c.id(), ResultadoAcceso.CUENTA_BLOQUEADA);
            return Optional.empty();
        }
        if (!c.activo()) {
            registro.registrar(buscado, c.id(), ResultadoAcceso.CUENTA_INACTIVA);
            return Optional.empty();
        }
        if (!contrasenaCorrecta) {
            boolean seBloqueo = registrarFallo(c.id());
            registro.registrar(buscado, c.id(),
                    seBloqueo ? ResultadoAcceso.BLOQUEO_ACTIVADO : ResultadoAcceso.CONTRASENA_INCORRECTA);
            return Optional.empty();
        }
        Usuario usuario = new Usuario(c.id(), c.username(), c.rol(), true);
        usuario.setDobleFactor(c.dobleFactor());
        if (c.dobleFactor()) {
            // Paso 6: con la contraseña correcta todavía NO se reinician los intentos ni se
            // registra CORRECTO. Si se reiniciaran aquí, quien sabe la contraseña tendría intentos
            // ilimitados contra el código (NIST SP 800-63B-4 §3.2.2: el límite de intentos vale
            // para cada autenticador). Eso se hace al completar el segundo paso.
            return Optional.of(new Autenticacion(usuario, true));
        }
        reiniciarIntentos(c.id());
        registro.registrar(buscado, c.id(), ResultadoAcceso.CORRECTO);
        return Optional.of(new Autenticacion(usuario, false));
    }

    // Segundo paso del inicio de sesión: el código de la app de autenticación o uno de
    // recuperación. Se vuelve a comprobar la cuenta (pudo bloquearse o desactivarse entre los dos
    // pasos). Un código equivocado cuenta para el mismo bloqueo de 5 intentos (plan del paso 6).
    // Un código correcto pero ya usado lanza CodigoYaUsadoException (también cuenta).
    public Optional<SegundoFactor> verificarSegundoFactor(int id, String codigo) {
        return verificarSegundoFactor(id, codigo, Instant.now());
    }

    Optional<SegundoFactor> verificarSegundoFactor(int id, String codigo, Instant ahora) {
        // Como en el primer paso: si la cuenta venció entre la contraseña y el código (por
        // ejemplo, a medianoche), queda desactivada y no entra
        desactivarVencidas();
        Optional<Credenciales> encontrado = buscarCredenciales(id);
        if (encontrado.isEmpty()) {
            return Optional.empty();
        }
        Credenciales c = encontrado.get();
        if (c.bloqueado()) {
            registro.registrar(c.username(), c.id(), ResultadoAcceso.CUENTA_BLOQUEADA);
            return Optional.empty();
        }
        if (!c.activo()) {
            registro.registrar(c.username(), c.id(), ResultadoAcceso.CUENTA_INACTIVA);
            return Optional.empty();
        }
        DobleFactorDAO.Verificacion v = dobleFactor.verificar(c.id(), codigo, ahora);
        if (!v.correcta()) {
            // Un código repetido también es un intento fallido (cuenta para el bloqueo)
            boolean seBloqueo = registrarFallo(c.id());
            registro.registrar(c.username(), c.id(),
                    seBloqueo ? ResultadoAcceso.BLOQUEO_ACTIVADO : ResultadoAcceso.CODIGO_INCORRECTO);
            // Solo se explica el código repetido; si con este intento se bloqueó la cuenta, el
            // mensaje es el genérico, como en cualquier otro bloqueo
            if (v.tipo() == DobleFactorDAO.Tipo.YA_USADO && !seBloqueo) {
                throw new CodigoYaUsadoException();
            }
            return Optional.empty();
        }
        reiniciarIntentos(c.id());
        registro.registrar(c.username(), c.id(), ResultadoAcceso.CORRECTO);
        Usuario usuario = new Usuario(c.id(), c.username(), c.rol(), true);
        usuario.setDobleFactor(true);
        return Optional.of(new SegundoFactor(usuario,
                v.tipo() == DobleFactorDAO.Tipo.RECUPERACION, v.restantes()));
    }

    // Para volver a configurar el doble factor desde la sesión: pide la contraseña, como
    // "Cambiar mi contraseña" (quien encuentre la sesión abierta no puede cambiarlo sin ella).
    // Si no es correcta lanza ContrasenaIncorrectaException (ver confirmarContrasena).
    public void confirmarContrasena(int id, String contrasena) {
        confirmarContrasena(id, contrasena, leerCuenta(id));
    }

    // Con la sesión abierta, una contraseña equivocada cuenta como un intento fallido más (mismo
    // bloqueo que el login): si no, quien encuentre la sesión abierta podría probar sin límite.
    // Si con ese intento se bloquea la cuenta (o ya lo estaba), la excepción lo indica y el
    // controlador cierra la sesión. Un acierto no reinicia los contadores: eso solo al entrar.
    private void confirmarContrasena(int id, String contrasena, Cuenta cuenta) {
        boolean correcta = Contrasenas.verificar(contrasena, cuenta.hash());
        Optional<Credenciales> c = buscarCredenciales(id);
        if (c.isPresent() && c.get().bloqueado()) {
            registro.registrar(cuenta.username(), id, ResultadoAcceso.CUENTA_BLOQUEADA);
            throw new ContrasenaIncorrectaException(true);
        }
        if (!correcta) {
            boolean seBloqueo = registrarFallo(id);
            registro.registrar(cuenta.username(), id,
                    seBloqueo ? ResultadoAcceso.BLOQUEO_ACTIVADO : ResultadoAcceso.CONTRASENA_INCORRECTA);
            throw new ContrasenaIncorrectaException(seBloqueo);
        }
    }

    // Desactiva las cuentas con fecha de vencimiento anterior a hoy y lo audita (actor: Sistema).
    // Devuelve cuántas. Nunca deja sin ADMIN: siempre queda uno activo sin vencimiento.
    int desactivarVencidas() {
        return Transaccion.ejecutarYDevolver("Error al desactivar las cuentas vencidas", conn -> {
            String sql = "UPDATE usuarios SET activo = 0 "
                    + "WHERE activo = 1 AND vence_el IS NOT NULL AND vence_el < date('now', 'localtime') "
                    + "RETURNING id, vence_el";
            Map<Integer, String> vencidas = new LinkedHashMap<>();
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    vencidas.put(rs.getInt("id"), rs.getString("vence_el"));
                }
            }
            for (Map.Entry<Integer, String> v : vencidas.entrySet()) {
                AuditoriaDAO.registrar(conn, null, AccionAuditada.CUENTA_VENCIDA, AuditoriaDAO.ENTIDAD_USUARIO,
                        v.getKey(), new Cambios().campo("activo", "sí", "no")
                                .anterior("vencimiento", v.getValue()));
            }
            return vencidas.size();
        });
    }

    // bloqueado: el bloqueo temporal sigue vigente o llegó al tope de fallos seguidos
    private static final String CREDENCIALES = """
            SELECT id, username, password_hash, rol, activo,
                   (COALESCE(bloqueado_hasta > datetime('now', 'localtime'), 0)
                    OR fallos_seguidos >= """ + MAX_FALLOS_SEGUIDOS + """
            ) AS bloqueado,
                   totp_clave IS NOT NULL AS doble_factor
            FROM usuarios
            """;

    private static final String CREDENCIALES_POR_USUARIO = CREDENCIALES + " WHERE username = ?";
    private static final String CREDENCIALES_POR_ID = CREDENCIALES + " WHERE id = ?";

    private Optional<Credenciales> buscarCredenciales(String username) {
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(CREDENCIALES_POR_USUARIO)) {
            ps.setString(1, username);
            return leerCredenciales(ps);
        } catch (SQLException e) {
            throw new RuntimeException("Error al buscar el usuario", e);
        }
    }

    private Optional<Credenciales> buscarCredenciales(int id) {
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(CREDENCIALES_POR_ID)) {
            ps.setInt(1, id);
            return leerCredenciales(ps);
        } catch (SQLException e) {
            throw new RuntimeException("Error al buscar el usuario", e);
        }
    }

    private static Optional<Credenciales> leerCredenciales(PreparedStatement ps) throws SQLException {
        try (ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
                return Optional.empty();
            }
            return Optional.of(new Credenciales(
                    rs.getInt("id"),
                    rs.getString("username"),
                    rs.getString("password_hash"),
                    Rol.valueOf(rs.getString("rol")),
                    rs.getInt("activo") == 1,
                    rs.getInt("bloqueado") == 1,
                    rs.getInt("doble_factor") == 1));
        }
    }

    // Suma un fallo. True si con él la cuenta quedó bloqueada (por un rato o, al llegar al tope,
    // hasta que la desbloquee otro ADMIN). En el SET, SQLite usa los valores de antes del UPDATE;
    // en el RETURNING, los nuevos. Los intentos hechos durante un bloqueo no llegan aquí
    // (autenticar y verificarSegundoFactor lo comprueban antes).
    // La espera la decide la ronda = fallos seguidos / 5, no cuántos bloqueos hubo: restablecer
    // la contraseña o reactivar ponen intentos_fallidos en 0 pero no fallos_seguidos, así que
    // con 7 fallos previos el siguiente bloqueo llega en el fallo 12, ya en la ronda 2 (15 min).
    // Es lo buscado: la espera depende de todos los errores seguidos.
    private boolean registrarFallo(int id) {
        String sql = """
            UPDATE usuarios SET
                fallos_seguidos = fallos_seguidos + 1,
                bloqueado_hasta = CASE
                    WHEN fallos_seguidos + 1 >= ? THEN NULL
                    WHEN intentos_fallidos + 1 >= ? THEN datetime('now', 'localtime',
                        CASE (fallos_seguidos + 1) / ?
                            WHEN 0 THEN '+5 minutes' WHEN 1 THEN '+5 minutes'
                            WHEN 2 THEN '+15 minutes'
                            ELSE '+60 minutes' END)
                    ELSE NULL END,
                intentos_fallidos = CASE WHEN intentos_fallidos + 1 >= ?
                                         THEN 0 ELSE intentos_fallidos + 1 END
            WHERE id = ?
            RETURNING bloqueado_hasta IS NOT NULL OR fallos_seguidos >= ? AS bloqueo
            """;
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, MAX_FALLOS_SEGUIDOS);
            ps.setInt(2, MAX_INTENTOS);
            ps.setInt(3, MAX_INTENTOS);
            ps.setInt(4, MAX_INTENTOS);
            ps.setInt(5, id);
            ps.setInt(6, MAX_FALLOS_SEGUIDOS);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt("bloqueo") == 1;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al registrar el intento fallido", e);
        }
    }

    // Al entrar bien (contraseña y, si tiene, código): todos los contadores vuelven a 0
    private void reiniciarIntentos(int id) {
        String sql = "UPDATE usuarios SET intentos_fallidos = 0, fallos_seguidos = 0, bloqueado_hasta = NULL "
                + "WHERE id = ?";
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Error al reiniciar los intentos", e);
        }
    }

    // --- Administración de usuarios (el permiso se comprueba en el controlador) ---

    // Condición SQL: además del usuario que se modifica, existe al menos otro ADMIN activo y
    // sin fecha de vencimiento. Así nunca se puede quedar sin nadie que administre, ni hoy ni
    // cuando venzan las cuentas con fecha.
    // Es un texto fijo del código (no viene del usuario), por eso se puede concatenar.
    private static final String QUEDA_OTRO_ADMIN =
            "(SELECT COUNT(*) FROM usuarios WHERE rol = 'ADMIN' AND activo = 1 AND vence_el IS NULL "
            + "AND id <> ?) >= 1";
    private static final String SIN_OTRO_ADMIN =
            "Debe quedar al menos un administrador activo y sin fecha de vencimiento.";

    // Lo que se audita de una cuenta, leído dentro de la transacción
    private record Estado(Rol rol, boolean activo, LocalDate venceEl) { }

    private static Estado leerEstado(Connection conn, int id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT rol, activo, vence_el FROM usuarios WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next()
                        ? new Estado(Rol.valueOf(rs.getString("rol")), rs.getInt("activo") == 1,
                                     fecha(rs.getString("vence_el")))
                        : null;
            }
        }
    }

    public void cambiarRol(int id, Rol nuevoRol, int actorId) {
        // Pasar a ADMIN siempre se puede; dejar de serlo, solo si queda otro ADMIN activo
        Transaccion.ejecutar("Error al cambiar el rol", conn -> {
            String sql = "UPDATE usuarios SET rol = ? WHERE id = ? AND (? = 'ADMIN' OR " + QUEDA_OTRO_ADMIN + ")";
            Estado antes = leerEstado(conn, id);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, nuevoRol.name());
                ps.setInt(2, id);
                ps.setString(3, nuevoRol.name());
                ps.setInt(4, id);
                if (ps.executeUpdate() == 0 || antes == null) {
                    throw new IllegalStateException(SIN_OTRO_ADMIN);
                }
            }
            Cambios cambios = new Cambios().campo("rol", antes.rol().name(), nuevoRol.name());
            // Paso 6 (decidido con el auditor): quien deja de ser ADMIN pierde su clave y sus
            // códigos; no se usarían y no conviene guardar secretos de más. Si vuelve a ser
            // ADMIN, lo activa de nuevo al entrar.
            if (nuevoRol != Rol.ADMIN && DobleFactorDAO.borrar(conn, id)) {
                cambios.campo("doble factor", "activado", "borrado");
            }
            if (cambios.hayCambios()) {
                AuditoriaDAO.registrar(conn, actorId, AccionAuditada.ROL_CAMBIADO,
                        AuditoriaDAO.ENTIDAD_USUARIO, id, cambios);
            }
        });
    }

    public void desactivar(int id, int actorId) {
        Transaccion.ejecutar("Error al desactivar el usuario", conn -> {
            String sql = "UPDATE usuarios SET activo = 0 WHERE id = ? AND " + QUEDA_OTRO_ADMIN;
            Estado antes = leerEstado(conn, id);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, id);
                ps.setInt(2, id);
                if (ps.executeUpdate() == 0 || antes == null) {
                    throw new IllegalStateException(SIN_OTRO_ADMIN);
                }
            }
            if (antes.activo()) {
                AuditoriaDAO.registrar(conn, actorId, AccionAuditada.USUARIO_DESACTIVADO,
                        AuditoriaDAO.ENTIDAD_USUARIO, id, new Cambios().campo("activo", "sí", "no"));
            }
        });
    }

    // Fecha de vencimiento (null = no vence). Ponerle fecha a un ADMIN activo sin vencimiento
    // solo se puede si queda otro igual; quitarla o cambiarla a otros siempre se puede.
    public void cambiarVencimiento(int id, LocalDate venceEl, int actorId) {
        validarVencimiento(venceEl);
        Transaccion.ejecutar("Error al cambiar el vencimiento", conn -> {
            String sql = "UPDATE usuarios SET vence_el = ? WHERE id = ? AND (? IS NULL "
                    + "OR NOT (rol = 'ADMIN' AND activo = 1 AND vence_el IS NULL) OR " + QUEDA_OTRO_ADMIN + ")";
            Estado antes = leerEstado(conn, id);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ponerFecha(ps, 1, venceEl);
                ps.setInt(2, id);
                ponerFecha(ps, 3, venceEl);
                ps.setInt(4, id);
                if (ps.executeUpdate() == 0 || antes == null) {
                    throw new IllegalStateException(SIN_OTRO_ADMIN);
                }
            }
            Cambios cambios = new Cambios().campo("vencimiento",
                    textoVencimiento(antes.venceEl()), textoVencimiento(venceEl));
            if (cambios.hayCambios()) {
                AuditoriaDAO.registrar(conn, actorId, AccionAuditada.VENCIMIENTO_CAMBIADO,
                        AuditoriaDAO.ENTIDAD_USUARIO, id, cambios);
            }
        });
    }

    // Reactivar también quita un bloqueo que hubiera quedado pendiente.
    // Una cuenta vencida no se reactiva: primero hay que cambiar o quitar la fecha.
    public void reactivar(int id, int actorId) {
        Transaccion.ejecutar("Error al reactivar el usuario", conn -> {
            String sql = "UPDATE usuarios SET activo = 1, intentos_fallidos = 0, bloqueado_hasta = NULL "
                    + "WHERE id = ? AND (vence_el IS NULL OR vence_el >= date('now', 'localtime'))";
            Estado antes = leerEstado(conn, id);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, id);
                if (ps.executeUpdate() == 0 || antes == null) {
                    throw new IllegalStateException("La cuenta está vencida. Cambia o quita la fecha de "
                            + "vencimiento antes de reactivarla.");
                }
            }
            if (!antes.activo()) {
                AuditoriaDAO.registrar(conn, actorId, AccionAuditada.USUARIO_REACTIVADO,
                        AuditoriaDAO.ENTIDAD_USUARIO, id, new Cambios().campo("activo", "no", "sí"));
            }
        });
    }

    // Otro ADMIN quita un bloqueo desde Usuarios: el del tope de fallos seguidos (solo se quita
    // así) o uno de unos minutos que siga vigente (para no esperar, por ejemplo si alguien
    // bloqueó la cuenta a propósito). Vuelve todos los contadores a 0. Nunca la propia cuenta
    // (también lo impide el controlador). Queda en la auditoría, con el motivo del bloqueo.
    public void desbloquear(int id, int actorId) {
        if (id == actorId) {
            throw new IllegalArgumentException("No puedes desbloquear tu propia cuenta: pídeselo a otro administrador.");
        }
        Transaccion.ejecutar("Error al desbloquear el usuario", conn -> {
            String motivo;
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT fallos_seguidos >= ? AS tope, bloqueado_hasta FROM usuarios WHERE id = ? "
                    + "AND (fallos_seguidos >= ? OR bloqueado_hasta > datetime('now', 'localtime'))")) {
                ps.setInt(1, MAX_FALLOS_SEGUIDOS);
                ps.setInt(2, id);
                ps.setInt(3, MAX_FALLOS_SEGUIDOS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        throw new IllegalStateException("Esa cuenta no está bloqueada.");
                    }
                    motivo = rs.getInt("tope") == 1
                            ? "sí (" + MAX_FALLOS_SEGUIDOS + " intentos fallidos seguidos)"
                            : "sí (hasta " + rs.getString("bloqueado_hasta") + ")";
                }
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE usuarios SET fallos_seguidos = 0, intentos_fallidos = 0, bloqueado_hasta = NULL WHERE id = ?")) {
                ps.setInt(1, id);
                ps.executeUpdate();
            }
            AuditoriaDAO.registrar(conn, actorId, AccionAuditada.CUENTA_DESBLOQUEADA,
                    AuditoriaDAO.ENTIDAD_USUARIO, id, new Cambios().campo("bloqueada", motivo, "no"));
        });
    }

    // Para quien olvidó su contraseña. También quita el bloqueo temporal (no el del tope de
    // fallos seguidos: ese se quita con desbloquear).
    public void restablecerContrasena(int id, String nuevaContrasena, int actorId) {
        String hash = hashDeContrasenaTemporal(id, nuevaContrasena);
        Transaccion.ejecutar("Error al restablecer la contraseña",
                conn -> guardarContrasenaTemporal(conn, id, hash, actorId));
    }

    // Valida una contraseña temporal (política vigente y distinta de la actual) y devuelve su
    // hash. Se calcula antes de abrir la transacción (BCrypt es lento a propósito).
    String hashDeContrasenaTemporal(int id, String nuevaContrasena) {
        Cuenta cuenta = leerCuenta(id);
        String valida = Validaciones.contrasenaValida(nuevaContrasena, politica(), cuenta.username());

        // El hash no se puede revertir; para saber si es la misma contraseña se verifica
        // la nueva contra el hash guardado, igual que en el login.
        if (Contrasenas.verificar(valida, cuenta.hash())) {
            throw new IllegalStateException("La nueva contraseña debe ser distinta de la actual.");
        }
        return Contrasenas.hashear(valida);
    }

    // Guarda la contraseña temporal (deberá cambiarla al entrar) dentro de la transacción de
    // quien llama, y lo audita. También la usa el reinicio del doble factor.
    static void guardarContrasenaTemporal(Connection conn, int id, String hash, int actorId) throws SQLException {
        String sql = "UPDATE usuarios SET password_hash = ?, intentos_fallidos = 0, bloqueado_hasta = NULL, "
                + "debe_cambiar_contrasena = 1 WHERE id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, hash);
            ps.setInt(2, id);
            if (ps.executeUpdate() == 0) {
                return;
            }
        }
        // Sin valores: ni la contraseña ni su hash pasan nunca a la auditoría
        AuditoriaDAO.registrar(conn, actorId, AccionAuditada.CONTRASENA_RESTABLECIDA,
                AuditoriaDAO.ENTIDAD_USUARIO, id, null, null);
    }

    // Lee el nombre y el hash guardado. Si el usuario no existe, los dos son null.
    private Cuenta leerCuenta(int id) {
        String sql = "SELECT username, password_hash FROM usuarios WHERE id = ?";
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Cuenta(rs.getString("username"), rs.getString("password_hash"))
                                 : new Cuenta(null, null);
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer el usuario", e);
        }
    }

    // True si el usuario debe elegir una contraseña nueva antes de usar la app
    public boolean debeCambiarContrasena(int id) {
        String sql = "SELECT debe_cambiar_contrasena FROM usuarios WHERE id = ?";
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt("debe_cambiar_contrasena") == 1;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error al leer el usuario", e);
        }
    }

    // La propia persona cambia su contraseña. Exige la actual: así, quien encuentre
    // la sesión abierta no puede cambiarla sin conocerla. Una actual equivocada cuenta como
    // intento fallido (ver confirmarContrasena).
    public void cambiarContrasena(int id, String actual, String nueva) {
        Cuenta cuenta = leerCuenta(id);
        String hashActual = cuenta.hash();
        confirmarContrasena(id, actual, cuenta);
        Validaciones.contrasenaValida(nueva, politica(), cuenta.username());
        if (Contrasenas.verificar(nueva, hashActual)) {
            // Misma regla y mismo tipo de excepción que en restablecerContrasena
            throw new IllegalStateException("La nueva contraseña debe ser distinta de la actual.");
        }
        String hashNuevo = Contrasenas.hashear(nueva);

        Transaccion.ejecutar("Error al cambiar la contraseña", conn -> {
            String sql = "UPDATE usuarios SET password_hash = ?, debe_cambiar_contrasena = 0 WHERE id = ?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, hashNuevo);
                ps.setInt(2, id);
                if (ps.executeUpdate() == 0) {
                    return;
                }
            }
            // Sin valores, como al restablecerla. Quien la cambia es la propia persona.
            AuditoriaDAO.registrar(conn, id, AccionAuditada.CONTRASENA_CAMBIADA,
                    AuditoriaDAO.ENTIDAD_USUARIO, id, null, null);
        });
    }
}

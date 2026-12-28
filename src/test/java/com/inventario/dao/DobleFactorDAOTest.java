package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.modelo.AccionAuditada;
import com.inventario.modelo.Rol;
import com.inventario.modelo.Usuario;
import com.inventario.util.CodigosRecuperacion;
import com.inventario.util.Totp;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// Paso 6 (Seguridad III): activación, inicio de sesión en dos pasos, bloqueo, códigos de
// recuperación, reinicio y que nunca se guarde nada secreto fuera de su lugar.
class DobleFactorDAOTest extends BaseTemporal {

    private static final String CLAVE = "frase segura de prueba";
    // Un momento fijo: los códigos se calculan para este instante (sin depender del reloj)
    private static final Instant AHORA = Instant.parse("2026-12-18T15:00:10Z");

    private final UsuarioDAO usuarios = new UsuarioDAO();
    private final DobleFactorDAO dobleFactor = new DobleFactorDAO();
    private byte[] clave;

    @BeforeEach
    void crearAdmin() {
        usuarios.crearAdministradorInicial(new Usuario("admin", Rol.ADMIN), CLAVE);
        clave = Totp.nuevaClave();
    }

    private static String codigo(byte[] clave, Instant momento) {
        return Totp.codigo(clave, Totp.paso(momento));
    }

    private List<String> activarAdmin() {
        return dobleFactor.activar(1, clave, codigo(clave, AHORA), AHORA).orElseThrow();
    }

    private int accesos(String resultado) {
        return numero("SELECT COUNT(*) FROM registro_accesos WHERE resultado = ?", resultado);
    }

    // --- Activación ---

    @Test
    void sinDobleFactorEntraDirecto() {
        UsuarioDAO.Autenticacion a = usuarios.autenticar("admin", CLAVE).orElseThrow();
        assertFalse(a.faltaCodigo());
        assertFalse(dobleFactor.estaActivado(1));
    }

    @Test
    void conUnCodigoEquivocadoNoSeActiva() {
        String otro = codigo(Totp.nuevaClave(), AHORA);
        assertTrue(dobleFactor.activar(1, clave, otro, AHORA).isEmpty());
        assertFalse(dobleFactor.estaActivado(1));
        assertEquals(0, numero("SELECT COUNT(*) FROM codigos_recuperacion"));
    }

    @Test
    void alActivarseGuardanLaClaveYDiezCodigosConHash() {
        List<String> codigos = activarAdmin();
        assertEquals(10, codigos.size());
        assertTrue(dobleFactor.estaActivado(1));
        assertEquals(10, dobleFactor.codigosSinUsar(1));
        // Los códigos se guardan con BCrypt, nunca en claro; el prefijo sí (para buscar la fila)
        assertEquals(10, numero("SELECT COUNT(*) FROM codigos_recuperacion WHERE hash LIKE '$2%'"));
        for (String c : codigos) {
            assertEquals(0, numero("SELECT COUNT(*) FROM codigos_recuperacion WHERE instr(hash, ?) > 0", c));
            assertEquals(1, numero("SELECT COUNT(*) FROM codigos_recuperacion WHERE prefijo = ?",
                    CodigosRecuperacion.prefijo(c)));
        }
        assertEquals(1, numero("SELECT COUNT(*) FROM auditoria WHERE accion = ?", AccionAuditada.DOBLE_FACTOR_ACTIVADO.name()));
    }

    @Test
    void soloParaAdministradores() {
        Usuario vendedor = new Usuario("vendedor", Rol.VENDEDOR);
        usuarios.crear(vendedor, CLAVE, 1);
        assertThrows(IllegalStateException.class,
                () -> dobleFactor.activar(vendedor.getId(), clave, codigo(clave, AHORA), AHORA));
        assertFalse(dobleFactor.estaActivado(vendedor.getId()));
    }

    // Seguridad: ni la clave ni los códigos (ni su prefijo) llegan a la auditoría
    @Test
    void laAuditoriaNoGuardaLaClaveNiLosCodigos() {
        List<String> codigos = activarAdmin();
        usuarios.verificarSegundoFactor(1, CodigosRecuperacion.conGuiones(codigos.get(0)), AHORA);
        String claveBase32 = Totp.base32(clave);
        assertTrue(numero("SELECT COUNT(*) FROM auditoria") >= 2);
        List<String> secretos = new java.util.ArrayList<>(List.of(claveBase32, claveBase32.substring(0, 8)));
        for (String c : codigos) {
            secretos.add(c);
            secretos.add(CodigosRecuperacion.conGuiones(c));
            secretos.add(CodigosRecuperacion.prefijo(c));
        }
        for (String s : secretos) {
            assertEquals(0, numero("SELECT COUNT(*) FROM auditoria WHERE instr(COALESCE(valor_anterior, ''), ?) > 0 "
                    + "OR instr(COALESCE(valor_nuevo, ''), ?) > 0", s, s), "apareció: " + s);
        }
    }

    // --- Inicio de sesión en dos pasos ---

    @Test
    void conDobleFactorPideElCodigoYNoDaPorBuenoElAccesoTodavia() {
        activarAdmin();
        UsuarioDAO.Autenticacion a = usuarios.autenticar("admin", CLAVE).orElseThrow();
        assertTrue(a.faltaCodigo());
        assertEquals(0, accesos("CORRECTO"));   // el acceso correcto se registra recién con el código

        Instant despues = AHORA.plusSeconds(30);
        Optional<UsuarioDAO.SegundoFactor> r = usuarios.verificarSegundoFactor(1, codigo(clave, despues), despues);
        assertTrue(r.isPresent());
        assertFalse(r.get().conRecuperacion());
        assertEquals(1, accesos("CORRECTO"));
    }

    // RFC 6238 §5.2: el código con el que se activó no sirve para entrar, ni ningún código dos veces
    // Un código repetido se explica ("ya se usó, espera el siguiente") y cuenta como intento
    @Test
    void elMismoCodigoNoSirveDosVeces() {
        activarAdmin();
        assertThrows(CodigoYaUsadoException.class,
                () -> usuarios.verificarSegundoFactor(1, codigo(clave, AHORA), AHORA));

        Instant despues = AHORA.plusSeconds(30);
        String siguiente = codigo(clave, despues);
        assertTrue(usuarios.verificarSegundoFactor(1, siguiente, despues).isPresent());
        CodigoYaUsadoException ex = assertThrows(CodigoYaUsadoException.class,
                () -> usuarios.verificarSegundoFactor(1, siguiente, despues));
        assertEquals("Ese código ya se usó. Espera el siguiente en tu teléfono.", ex.getMessage());
        assertEquals(2, accesos("CODIGO_INCORRECTO"));
        // Unos segundos después, en el mismo intervalo, sigue siendo "ya se usó"
        assertThrows(CodigoYaUsadoException.class,
                () -> usuarios.verificarSegundoFactor(1, siguiente, despues.plusSeconds(20)));
    }

    // Un código equivocado no da pistas: vacío, mensaje genérico
    @Test
    void unCodigoEquivocadoNoSeExplica() {
        activarAdmin();
        Instant despues = AHORA.plusSeconds(60);
        String malo = "000000".equals(codigo(clave, despues)) ? "111111" : "000000";
        assertTrue(usuarios.verificarSegundoFactor(1, malo, despues).isEmpty());
    }

    // Si el código repetido es el quinto intento, la cuenta se bloquea y el mensaje es el genérico
    @Test
    void unCodigoRepetidoQueBloqueaNoSeExplica() {
        activarAdmin();
        Instant despues = AHORA.plusSeconds(60);
        String malo = "000000".equals(codigo(clave, despues)) ? "111111" : "000000";
        for (int i = 0; i < 4; i++) {
            usuarios.verificarSegundoFactor(1, malo, despues);
        }
        assertTrue(usuarios.verificarSegundoFactor(1, codigo(clave, AHORA), despues).isEmpty());
        assertEquals(1, accesos("BLOQUEO_ACTIVADO"));
    }

    @Test
    void toleraUnIntervaloDeDiferenciaDeReloj() {
        activarAdmin();
        Instant despues = AHORA.plusSeconds(90);
        // El teléfono atrasado 30 s
        assertTrue(usuarios.verificarSegundoFactor(1, codigo(clave, despues.minusSeconds(30)), despues).isPresent());
        // Adelantado 60 s: no
        Instant masTarde = despues.plusSeconds(120);
        assertTrue(usuarios.verificarSegundoFactor(1, codigo(clave, masTarde.plusSeconds(60)), masTarde).isEmpty());
    }

    // Los códigos equivocados cuentan para el bloqueo de 5 intentos
    @Test
    void cincoCodigosEquivocadosBloqueanLaCuenta() {
        activarAdmin();
        Instant despues = AHORA.plusSeconds(60);
        for (int i = 0; i < 5; i++) {
            assertTrue(usuarios.verificarSegundoFactor(1, "000000".equals(codigo(clave, despues)) ? "111111" : "000000",
                    despues).isEmpty());
        }
        assertEquals(4, accesos("CODIGO_INCORRECTO"));
        assertEquals(1, accesos("BLOQUEO_ACTIVADO"));
        // Bloqueada: ni el código correcto sirve
        assertTrue(usuarios.verificarSegundoFactor(1, codigo(clave, despues), despues).isEmpty());
        assertEquals(1, accesos("CUENTA_BLOQUEADA"));
    }

    // La contraseña correcta no reinicia los intentos: si no, quien la sabe tendría intentos
    // ilimitados contra el código
    @Test
    void laContrasenaCorrectaNoReiniciaLosIntentos() {
        activarAdmin();
        for (int i = 0; i < 4; i++) {
            usuarios.autenticar("admin", "contraseña equivocada " + i);
        }
        assertTrue(usuarios.autenticar("admin", CLAVE).orElseThrow().faltaCodigo());
        Instant despues = AHORA.plusSeconds(60);
        String malo = "000000".equals(codigo(clave, despues)) ? "111111" : "000000";
        assertTrue(usuarios.verificarSegundoFactor(1, malo, despues).isEmpty());
        assertEquals(1, accesos("BLOQUEO_ACTIVADO"));
    }

    @Test
    void unaCuentaDesactivadaEntreLosDosPasosNoEntra() throws SQLException {
        activarAdmin();
        try (Connection conn = Database.getConnection(); Statement st = conn.createStatement()) {
            st.executeUpdate("UPDATE usuarios SET activo = 0 WHERE id = 1");
        }
        Instant despues = AHORA.plusSeconds(30);
        assertTrue(usuarios.verificarSegundoFactor(1, codigo(clave, despues), despues).isEmpty());
        assertEquals(1, accesos("CUENTA_INACTIVA"));
    }

    // Si la cuenta vence entre la contraseña y el código (medianoche), no entra
    @Test
    void unaCuentaVencidaEntreLosDosPasosNoEntra() throws SQLException {
        activarAdmin();
        assertTrue(usuarios.autenticar("admin", CLAVE).orElseThrow().faltaCodigo());
        try (Connection conn = Database.getConnection(); Statement st = conn.createStatement()) {
            st.executeUpdate("UPDATE usuarios SET vence_el = '2020-01-01' WHERE id = 1");
        }
        Instant despues = AHORA.plusSeconds(30);
        assertTrue(usuarios.verificarSegundoFactor(1, codigo(clave, despues), despues).isEmpty());
        assertEquals(1, accesos("CUENTA_INACTIVA"));
        assertEquals(0, accesos("CORRECTO"));
        assertEquals(1, numero("SELECT COUNT(*) FROM auditoria WHERE accion = ?", AccionAuditada.CUENTA_VENCIDA.name()));
    }

    // Los códigos equivocados también llevan la cuenta al tope de 100 fallos seguidos
    @Test
    void losCodigosEquivocadosTambienLleganAlTope() throws SQLException {
        activarAdmin();
        try (Connection conn = Database.getConnection(); Statement st = conn.createStatement()) {
            st.executeUpdate("UPDATE usuarios SET fallos_seguidos = 99 WHERE id = 1");
        }
        Instant despues = AHORA.plusSeconds(60);
        String malo = "000000".equals(codigo(clave, despues)) ? "111111" : "000000";
        assertTrue(usuarios.verificarSegundoFactor(1, malo, despues).isEmpty());
        assertEquals(1, accesos("BLOQUEO_ACTIVADO"));
        assertEquals(0, numero("SELECT COUNT(*) FROM usuarios WHERE id = 1 AND bloqueado_hasta IS NOT NULL"));
        // Ni el código correcto ni la contraseña correcta sirven
        assertTrue(usuarios.verificarSegundoFactor(1, codigo(clave, despues), despues).isEmpty());
        assertTrue(usuarios.autenticar("admin", CLAVE).isEmpty());
        assertEquals(2, accesos("CUENTA_BLOQUEADA"));
    }

    // --- Códigos de recuperación ---

    @Test
    void unCodigoDeRecuperacionSirveUnaSolaVez() {
        List<String> codigos = activarAdmin();
        String escrito = CodigosRecuperacion.conGuiones(codigos.get(3)).toLowerCase(Locale.ROOT);
        Optional<UsuarioDAO.SegundoFactor> r = usuarios.verificarSegundoFactor(1, escrito, AHORA);
        assertTrue(r.isPresent());
        assertTrue(r.get().conRecuperacion());
        assertEquals(9, r.get().restantes());
        assertEquals("códigos sin usar: 9", texto("SELECT valor_nuevo FROM auditoria WHERE accion = ?",
                AccionAuditada.CODIGO_RECUPERACION_USADO.name()));

        assertTrue(usuarios.verificarSegundoFactor(1, escrito, AHORA).isEmpty());
        assertEquals(9, dobleFactor.codigosSinUsar(1));
        // Los demás siguen sirviendo
        assertTrue(usuarios.verificarSegundoFactor(1, codigos.get(4), AHORA).isPresent());
    }

    @Test
    void unCodigoConPrefijoExistentePeroSecretoEquivocadoNoSirve() {
        List<String> codigos = activarAdmin();
        String original = codigos.get(0);
        char ultimo = original.charAt(original.length() - 1);
        String cambiado = original.substring(0, original.length() - 1) + (ultimo == 'A' ? 'B' : 'A');
        assertTrue(usuarios.verificarSegundoFactor(1, cambiado, AHORA).isEmpty());
        assertEquals(10, dobleFactor.codigosSinUsar(1));
        assertEquals(1, accesos("CODIGO_INCORRECTO"));
    }

    // Configurarlo de nuevo reemplaza la clave y los códigos: los anteriores dejan de servir
    @Test
    void configurarloDeNuevoInvalidaLoAnterior() {
        List<String> viejos = activarAdmin();
        byte[] claveNueva = Totp.nuevaClave();
        Instant despues = AHORA.plusSeconds(60);
        List<String> nuevos = dobleFactor.activar(1, claveNueva, codigo(claveNueva, despues), despues).orElseThrow();

        assertTrue(usuarios.verificarSegundoFactor(1, viejos.get(0), despues).isEmpty());
        Instant masTarde = despues.plusSeconds(30);
        assertTrue(usuarios.verificarSegundoFactor(1, codigo(clave, masTarde), masTarde).isEmpty());
        assertTrue(usuarios.verificarSegundoFactor(1, nuevos.get(0), masTarde).isPresent());
        assertEquals("doble factor: activado (clave anterior)", texto(
                "SELECT valor_anterior FROM auditoria WHERE accion = ? ORDER BY id DESC LIMIT 1",
                AccionAuditada.DOBLE_FACTOR_ACTIVADO.name()));
    }

    // --- Reinicio y cambio de rol ---

    private static final String TEMPORAL = "contraseña temporal larga";

    // Reiniciar también pone una contraseña temporal que debe cambiarse al entrar (antes de
    // activar el doble factor de nuevo): la vieja, si estaba robada, ya no sirve
    @Test
    void otroAdministradorPuedeReiniciarlo() {
        activarAdmin();
        Usuario otro = new Usuario("otro_admin", Rol.ADMIN);
        usuarios.crear(otro, CLAVE, 1);
        dobleFactor.reiniciar(1, TEMPORAL, otro.getId());

        assertFalse(dobleFactor.estaActivado(1));
        assertEquals(0, numero("SELECT COUNT(*) FROM codigos_recuperacion"));
        assertEquals(otro.getId(), numero("SELECT usuario_id FROM auditoria WHERE accion = ?",
                AccionAuditada.DOBLE_FACTOR_REINICIADO.name()));
        assertEquals(otro.getId(), numero("SELECT usuario_id FROM auditoria WHERE accion = ? AND entidad_id = 1",
                AccionAuditada.CONTRASENA_RESTABLECIDA.name()));
        assertTrue(usuarios.autenticar("admin", CLAVE).isEmpty());
        assertFalse(usuarios.autenticar("admin", TEMPORAL).orElseThrow().faltaCodigo());
        assertTrue(usuarios.debeCambiarContrasena(1));
    }

    @Test
    void nadieReiniciaElSuyoPropioNiUnoQueNoExiste() {
        activarAdmin();
        assertThrows(IllegalArgumentException.class, () -> dobleFactor.reiniciar(1, TEMPORAL, 1));
        Usuario otro = new Usuario("otro_admin", Rol.ADMIN);
        usuarios.crear(otro, CLAVE, 1);
        assertThrows(IllegalStateException.class, () -> dobleFactor.reiniciar(otro.getId(), TEMPORAL, 1));
        assertTrue(dobleFactor.estaActivado(1));
        // Sin doble factor tampoco cambia la contraseña (todo o nada)
        assertTrue(usuarios.autenticar("otro_admin", CLAVE).isPresent());
    }

    // La contraseña temporal pasa por la política (y por las mismas reglas que al restablecer)
    @Test
    void laContrasenaTemporalDelReinicioDebeSerValida() {
        activarAdmin();
        Usuario otro = new Usuario("otro_admin", Rol.ADMIN);
        usuarios.crear(otro, CLAVE, 1);
        assertThrows(IllegalArgumentException.class, () -> dobleFactor.reiniciar(1, "corta", otro.getId()));
        assertThrows(IllegalStateException.class, () -> dobleFactor.reiniciar(1, CLAVE, otro.getId()));
        assertTrue(dobleFactor.estaActivado(1));
    }

    // Decidido con el auditor: quien deja de ser ADMIN pierde su clave y sus códigos
    @Test
    void alPasarAVendedorSeBorraElDobleFactor() {
        Usuario otro = new Usuario("otro_admin", Rol.ADMIN);
        usuarios.crear(otro, CLAVE, 1);
        dobleFactor.activar(otro.getId(), clave, codigo(clave, AHORA), AHORA).orElseThrow();
        assertTrue(usuarios.listar().stream().anyMatch(u -> u.getId() == otro.getId() && u.isDobleFactor()));

        usuarios.cambiarRol(otro.getId(), Rol.VENDEDOR, 1);
        assertFalse(dobleFactor.estaActivado(otro.getId()));
        assertEquals(0, numero("SELECT COUNT(*) FROM codigos_recuperacion WHERE usuario_id = ?", otro.getId()));
        assertEquals("rol: VENDEDOR; doble factor: borrado", texto(
                "SELECT valor_nuevo FROM auditoria WHERE accion = ?", AccionAuditada.ROL_CAMBIADO.name()));
    }

    @Test
    void contrasenaParaConfigurarDeNuevo() {
        usuarios.confirmarContrasena(1, CLAVE);
        assertThrows(ContrasenaIncorrectaException.class, () -> usuarios.confirmarContrasena(1, "otra cosa"));
    }

    // --- Pruebas que pidió la revisión de los pasos 4-6 ---

    // M1: un código correcto reinicia los intentos (si no, los errores de varios días se sumarían
    // y el ADMIN quedaría bloqueado)
    @Test
    void unCodigoCorrectoReiniciaLosIntentos() {
        activarAdmin();
        Instant despues = AHORA.plusSeconds(60);
        String malo = "000000".equals(codigo(clave, despues)) ? "111111" : "000000";
        for (int i = 0; i < 4; i++) {
            assertTrue(usuarios.verificarSegundoFactor(1, malo, despues).isEmpty());
        }
        assertTrue(usuarios.verificarSegundoFactor(1, codigo(clave, despues), despues).isPresent());
        assertEquals(0, numero("SELECT intentos_fallidos + fallos_seguidos FROM usuarios WHERE id = 1"));
        Instant masTarde = despues.plusSeconds(60);
        String maloDespues = "000000".equals(codigo(clave, masTarde)) ? "111111" : "000000";
        assertTrue(usuarios.verificarSegundoFactor(1, maloDespues, masTarde).isEmpty());
        assertEquals(0, accesos("BLOQUEO_ACTIVADO"));
    }

    // M2: la condición del UPDATE (la defensa si dos intentos llegan a la vez con el mismo código)
    @Test
    void unPasoYaUsadoNoSeConsumeDeNuevo() throws SQLException {
        activarAdmin();   // totp_ultimo_paso = paso de AHORA
        long usado = Totp.paso(AHORA);
        try (Connection conn = Database.getConnection()) {
            assertFalse(DobleFactorDAO.consumirPaso(conn, 1, usado));
            assertFalse(DobleFactorDAO.consumirPaso(conn, 1, usado - 1));
            assertTrue(DobleFactorDAO.consumirPaso(conn, 1, usado + 1));
            assertFalse(DobleFactorDAO.consumirPaso(conn, 1, usado + 1));   // el segundo de dos a la vez
        }
        assertEquals(usado + 1, numero("SELECT totp_ultimo_paso FROM usuarios WHERE id = 1"));
    }

    // M3: lo mismo con un código de recuperación (un solo uso aunque lleguen dos a la vez)
    @Test
    void unCodigoDeRecuperacionNoSeMarcaDosVeces() throws SQLException {
        activarAdmin();
        int fila = numero("SELECT MIN(id) FROM codigos_recuperacion");
        try (Connection conn = Database.getConnection()) {
            assertTrue(DobleFactorDAO.marcarCodigoUsado(conn, fila));
            assertFalse(DobleFactorDAO.marcarCodigoUsado(conn, fila));
        }
        assertEquals(9, dobleFactor.codigosSinUsar(1));
    }

    // Y con dos hilos de verdad: con el mismo código entra exactamente uno y al otro se le dice que ya
    // se usó. Si la base está ocupada, SQLite espera (sqlite-jdbc: 3 segundos) en lugar de fallar;
    // cualquier otro error hace fallar la prueba, con su causa.
    @Test
    void dosIntentosALaVezConElMismoCodigoSoloUnoEntra() throws Exception {
        activarAdmin();
        Instant despues = AHORA.plusSeconds(30);
        String mismo = codigo(clave, despues);
        java.util.concurrent.CyclicBarrier largada = new java.util.concurrent.CyclicBarrier(2);
        java.util.concurrent.ExecutorService hilos = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<Boolean> intento = () -> {
                largada.await();
                try {
                    return usuarios.verificarSegundoFactor(1, mismo, despues).isPresent();
                } catch (CodigoYaUsadoException e) {
                    return false;
                }
            };
            List<java.util.concurrent.Future<Boolean>> r = hilos.invokeAll(List.of(intento, intento));
            int entraron = 0;
            for (java.util.concurrent.Future<Boolean> f : r) {
                entraron += f.get() ? 1 : 0;
            }
            assertEquals(1, entraron);
            assertEquals(1, accesos("CORRECTO"));
            assertEquals(1, accesos("CODIGO_INCORRECTO"));
        } finally {
            hilos.shutdownNow();
        }
    }

    // Atomicidad: si la auditoría falla, el cambio del doble factor se deshace entero
    private static void hacerFallarLaAuditoria() throws SQLException {
        try (Connection conn = Database.getConnection(); Statement st = conn.createStatement()) {
            st.executeUpdate("CREATE TRIGGER falla_auditoria BEFORE INSERT ON auditoria "
                    + "BEGIN SELECT RAISE(ABORT, 'auditoría caída (prueba)'); END");
        }
    }

    @Test
    void siLaAuditoriaFallaNoSeActiva() throws SQLException {
        hacerFallarLaAuditoria();
        assertThrows(RuntimeException.class, () -> dobleFactor.activar(1, clave, codigo(clave, AHORA), AHORA));
        assertFalse(dobleFactor.estaActivado(1));
        assertEquals(0, numero("SELECT COUNT(*) FROM codigos_recuperacion"));
    }

    @Test
    void siLaAuditoriaFallaNoSeReinicia() throws SQLException {
        activarAdmin();
        Usuario otro = new Usuario("otro_admin", Rol.ADMIN);
        usuarios.crear(otro, CLAVE, 1);
        hacerFallarLaAuditoria();
        assertThrows(RuntimeException.class, () -> dobleFactor.reiniciar(1, TEMPORAL, otro.getId()));
        assertTrue(dobleFactor.estaActivado(1));
        assertEquals(10, dobleFactor.codigosSinUsar(1));
        assertEquals(0, numero("SELECT debe_cambiar_contrasena FROM usuarios WHERE id = 1"));
        usuarios.confirmarContrasena(1, CLAVE);   // la contraseña sigue siendo la de antes
    }

    @Test
    void siLaAuditoriaFallaElCodigoDeRecuperacionNoSeGasta() throws SQLException {
        List<String> codigos = activarAdmin();
        hacerFallarLaAuditoria();
        assertThrows(RuntimeException.class, () -> usuarios.verificarSegundoFactor(1, codigos.get(0), AHORA));
        assertEquals(10, dobleFactor.codigosSinUsar(1));
        assertEquals(0, accesos("CORRECTO"));
    }

    // Ningún secreto del doble factor (clave, códigos, prefijos, contraseña temporal) llega al
    // registro de errores ni al registro de accesos
    @Test
    void ningunSecretoDelDobleFactorLlegaAlRegistroNiALosAccesos() {
        List<String> mensajes = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.util.logging.Handler captura = new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord r) {
                mensajes.add(new java.util.logging.SimpleFormatter().format(r));
            }
            @Override public void flush() { }
            @Override public void close() { }
        };
        java.util.logging.Logger raiz = java.util.logging.Logger.getLogger("");
        java.util.logging.Level nivelAnterior = raiz.getLevel();
        raiz.addHandler(captura);
        raiz.setLevel(java.util.logging.Level.ALL);
        try {
            List<String> codigos = activarAdmin();
            Instant despues = AHORA.plusSeconds(30);
            String totp = codigo(clave, despues);
            usuarios.autenticar("admin", CLAVE);
            usuarios.verificarSegundoFactor(1, "000000".equals(totp) ? "111111" : "000000", despues);
            usuarios.verificarSegundoFactor(1, codigos.get(0), despues);
            usuarios.verificarSegundoFactor(1, codigos.get(1).substring(0, 4) + "ZZZZZZZZZZZZZZZZ", despues);
            usuarios.verificarSegundoFactor(1, totp, despues);
            try {
                usuarios.verificarSegundoFactor(1, totp, despues);   // repetido
            } catch (CodigoYaUsadoException e) {
                // esperado
            }
            Usuario otro = new Usuario("otro_admin", Rol.ADMIN);
            usuarios.crear(otro, CLAVE, 1);
            dobleFactor.reiniciar(1, TEMPORAL, otro.getId());

            String claveBase32 = Totp.base32(clave);
            List<String> secretos = new java.util.ArrayList<>(List.of(claveBase32, claveBase32.substring(0, 8),
                    Totp.base32EnGrupos(clave), totp, TEMPORAL, CLAVE));
            for (String c : codigos) {
                secretos.add(c);
                secretos.add(CodigosRecuperacion.conGuiones(c));
                secretos.add(CodigosRecuperacion.prefijo(c));
            }
            String registro = String.join("\n", mensajes);
            for (String s : secretos) {
                assertFalse(registro.contains(s), "en el registro de errores: " + s);
                assertEquals(0, numero("SELECT COUNT(*) FROM registro_accesos WHERE instr(usuario_intentado, ?) > 0 "
                        + "OR instr(resultado, ?) > 0 OR instr(fecha, ?) > 0", s, s, s), "en los accesos: " + s);
            }
        } finally {
            raiz.removeHandler(captura);
            raiz.setLevel(nivelAnterior);
        }
    }
}

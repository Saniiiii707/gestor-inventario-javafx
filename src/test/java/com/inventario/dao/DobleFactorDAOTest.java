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

    @Test
    void otroAdministradorPuedeReiniciarlo() {
        activarAdmin();
        Usuario otro = new Usuario("otro_admin", Rol.ADMIN);
        usuarios.crear(otro, CLAVE, 1);
        dobleFactor.reiniciar(1, otro.getId());

        assertFalse(dobleFactor.estaActivado(1));
        assertEquals(0, numero("SELECT COUNT(*) FROM codigos_recuperacion"));
        assertEquals(otro.getId(), numero("SELECT usuario_id FROM auditoria WHERE accion = ?",
                AccionAuditada.DOBLE_FACTOR_REINICIADO.name()));
        assertFalse(usuarios.autenticar("admin", CLAVE).orElseThrow().faltaCodigo());
    }

    @Test
    void nadieReiniciaElSuyoPropioNiUnoQueNoExiste() {
        activarAdmin();
        assertThrows(IllegalArgumentException.class, () -> dobleFactor.reiniciar(1, 1));
        Usuario otro = new Usuario("otro_admin", Rol.ADMIN);
        usuarios.crear(otro, CLAVE, 1);
        assertThrows(IllegalStateException.class, () -> dobleFactor.reiniciar(otro.getId(), 1));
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
    void contrasenaCorrectaParaConfigurarDeNuevo() {
        assertTrue(usuarios.contrasenaCorrecta(1, CLAVE));
        assertFalse(usuarios.contrasenaCorrecta(1, "otra cosa"));
    }
}

package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.modelo.Parametros;
import com.inventario.modelo.Rol;
import java.time.LocalDate;
import com.inventario.modelo.Usuario;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// BCrypt es lento a propósito (costo 12), así que estas pruebas tardan unos segundos
class UsuarioDAOTest extends BaseTemporal {

    private static final String CLAVE = "frase segura de prueba";

    private final UsuarioDAO dao = new UsuarioDAO();

    @BeforeEach
    void crearAdmin() {
        assertTrue(dao.necesitaConfiguracionInicial());
        dao.crearAdministradorInicial(new Usuario("admin", Rol.ADMIN), CLAVE);
        assertFalse(dao.necesitaConfiguracionInicial());
    }

    private String ultimoResultado() {
        return texto("SELECT resultado FROM registro_accesos ORDER BY id DESC LIMIT 1");
    }

    @Test
    void elAdministradorInicialSoloSeCreaUnaVez() {
        assertThrows(IllegalStateException.class,
                () -> dao.crearAdministradorInicial(new Usuario("otro", Rol.ADMIN), CLAVE));
    }

    @Test
    void laContrasenaSeGuardaComoHash() {
        String hash = texto("SELECT password_hash FROM usuarios WHERE username = 'admin'");
        assertNotEquals(CLAVE, hash);
        assertTrue(hash.startsWith("$2"), "debería ser un hash BCrypt");
    }

    @Test
    void loginCorrecto() {
        assertTrue(dao.autenticar("  ADMIN ", CLAVE).isPresent());   // usuario sin distinguir mayúsculas
        assertEquals("CORRECTO", ultimoResultado());
    }

    @Test
    void loginConContrasenaIncorrecta() {
        assertTrue(dao.autenticar("admin", "otraClave").isEmpty());
        assertEquals("CONTRASENA_INCORRECTA", ultimoResultado());
    }

    @Test
    void loginDeUsuarioInexistenteNoGuardaLoEscrito() {
        assertTrue(dao.autenticar("noexiste", CLAVE).isEmpty());
        assertEquals("USUARIO_INEXISTENTE", ultimoResultado());
        // Lo escrito podría ser una contraseña tipeada en el campo equivocado: no se guarda
        assertEquals(RegistroAccesoDAO.USUARIO_DESCONOCIDO,
                texto("SELECT usuario_intentado FROM registro_accesos ORDER BY id DESC LIMIT 1"));
    }

    @Test
    void cincoFallosBloqueanAunqueLuegoLaContrasenaSeaCorrecta() {
        for (int i = 0; i < 5; i++) {
            dao.autenticar("admin", "incorrecta" + i);
        }
        assertEquals("BLOQUEO_ACTIVADO", ultimoResultado());

        assertTrue(dao.autenticar("admin", CLAVE).isEmpty());
        assertEquals("CUENTA_BLOQUEADA", ultimoResultado());
    }

    @Test
    void unLoginCorrectoReiniciaLosIntentos() {
        for (int i = 0; i < 4; i++) {
            dao.autenticar("admin", "incorrecta" + i);
        }
        assertTrue(dao.autenticar("admin", CLAVE).isPresent());
        dao.autenticar("admin", "incorrecta");
        assertEquals("CONTRASENA_INCORRECTA", ultimoResultado());   // no se bloqueó
    }

    // Seguridad: ninguna contraseña (correcta o no) queda escrita en la base
    @Test
    void elRegistroDeAccesosNuncaGuardaContrasenas() {
        dao.autenticar("admin", "ClaveFalsa123");
        dao.autenticar("ClaveFalsa123", CLAVE);   // contraseña escrita en el campo de usuario
        dao.autenticar("admin", CLAVE);
        assertEquals(0, numero("SELECT COUNT(*) FROM registro_accesos "
                + "WHERE usuario_intentado LIKE '%ClaveFalsa123%' OR usuario_intentado LIKE '%" + CLAVE + "%'"));
    }

    @Test
    void unUsuarioDesactivadoNoPuedeEntrar() {
        Usuario vendedor = new Usuario("vendedor", Rol.VENDEDOR);
        dao.crear(vendedor, CLAVE, 1);
        dao.desactivar(vendedor.getId(), 1);
        assertTrue(dao.autenticar("vendedor", CLAVE).isEmpty());
        assertEquals("CUENTA_INACTIVA", ultimoResultado());
    }

    @Test
    void unUsuarioNuevoDebeCambiarSuContrasena() {
        Usuario vendedor = new Usuario("vendedor", Rol.VENDEDOR);
        dao.crear(vendedor, CLAVE, 1);
        assertTrue(dao.debeCambiarContrasena(vendedor.getId()));
        dao.cambiarContrasena(vendedor.getId(), CLAVE, "otra frase segura 99");
        assertFalse(dao.debeCambiarContrasena(vendedor.getId()));
    }

    @Test
    void cambiarContrasenaExigeLaActual() {
        assertThrows(ContrasenaIncorrectaException.class, () -> dao.cambiarContrasena(1, "noEsLaActual", "otra frase segura 99"));
        assertThrows(IllegalStateException.class, () -> dao.cambiarContrasena(1, CLAVE, CLAVE));
    }

    @Test
    void siempreQuedaUnAdministradorActivo() {
        assertThrows(IllegalStateException.class, () -> dao.desactivar(1, 1));
        assertThrows(IllegalStateException.class, () -> dao.cambiarRol(1, Rol.VENDEDOR, 1));

        Usuario otroAdmin = new Usuario("admin2", Rol.ADMIN);
        dao.crear(otroAdmin, CLAVE, 1);
        dao.desactivar(1, 1);   // ahora sí: queda admin2
        assertEquals(0, numero("SELECT activo FROM usuarios WHERE id = 1"));
    }

    // --- Paso 4: política de contraseñas vigente ---

    @Test
    void laPoliticaVigenteSeAplicaEnElDao() {
        new ConfiguracionDAO().guardar(new Parametros(15, false, false, true, false, 15), 1);
        Usuario vendedor = new Usuario("vendedor", Rol.VENDEDOR);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> dao.crear(vendedor, "frase sin ningun numero", 1));
        assertTrue(ex.getMessage().contains("número"));
        dao.crear(vendedor, "frase con 1 numero", 1);
        assertThrows(IllegalArgumentException.class,
                () -> dao.restablecerContrasena(vendedor.getId(), "otra frase sin numeros", 1));
        assertThrows(IllegalArgumentException.class,
                () -> dao.cambiarContrasena(vendedor.getId(), "frase con 1 numero", "otra frase sin numeros"));
    }

    @Test
    void laContrasenaNoPuedeSerElNombreDeUsuario() {
        Usuario vendedor = new Usuario("vendedor.largo.1", Rol.VENDEDOR);
        assertThrows(IllegalArgumentException.class, () -> dao.crear(vendedor, "Vendedor.Largo.1", 1));
        dao.crear(vendedor, CLAVE, 1);
        assertThrows(IllegalArgumentException.class,
                () -> dao.restablecerContrasena(vendedor.getId(), "VENDEDOR.LARGO.1", 1));
        assertThrows(IllegalArgumentException.class,
                () -> dao.cambiarContrasena(vendedor.getId(), CLAVE, "vendedor.largo.1"));
    }

    @Test
    void lasContrasenasComunesSeRechazanEnElDao() {
        new ConfiguracionDAO().guardar(new Parametros(8, false, false, false, false, 15), 1);
        assertThrows(IllegalArgumentException.class,
                () -> dao.crear(new Usuario("vendedor", Rol.VENDEDOR), "contraseña123", 1));
    }

    // Las contraseñas actuales siguen sirviendo aunque se endurezca la política
    @Test
    void endurecerLaPoliticaNoBloqueaLasContrasenasActuales() {
        new ConfiguracionDAO().guardar(new Parametros(30, true, true, true, true, 15), 1);
        assertTrue(dao.autenticar("admin", CLAVE).isPresent());
    }

    // --- Paso 4: vencimiento de cuentas ---

    private void vencerAyer(int id) {
        // El DAO no acepta fechas pasadas: se simula el paso del tiempo escribiendo la fecha directo
        try (var conn = Database.getConnection();
             var ps = conn.prepareStatement("UPDATE usuarios SET vence_el = ? WHERE id = ?")) {
            ps.setString(1, LocalDate.now().minusDays(1).toString());
            ps.setInt(2, id);
            ps.executeUpdate();
        } catch (java.sql.SQLException e) {
            throw new RuntimeException(e);
        }
    }

    private Usuario buscar(String username) {
        return dao.listar().stream().filter(u -> u.getUsername().equals(username)).findFirst().orElseThrow();
    }

    @Test
    void crearConVencimientoGuardaLaFecha() {
        Usuario vendedor = new Usuario("vendedor", Rol.VENDEDOR);
        LocalDate fecha = LocalDate.now().plusMonths(3);
        vendedor.setVenceEl(fecha);
        dao.crear(vendedor, CLAVE, 1);
        assertEquals(fecha, buscar("vendedor").getVenceEl());
        assertNull(buscar("admin").getVenceEl());
    }

    @Test
    void noSeAceptaUnaFechaPasada() {
        Usuario vendedor = new Usuario("vendedor", Rol.VENDEDOR);
        vendedor.setVenceEl(LocalDate.now().minusDays(1));
        assertThrows(IllegalArgumentException.class, () -> dao.crear(vendedor, CLAVE, 1));
        vendedor.setVenceEl(null);
        dao.crear(vendedor, CLAVE, 1);
        assertThrows(IllegalArgumentException.class,
                () -> dao.cambiarVencimiento(vendedor.getId(), LocalDate.now().minusDays(1), 1));
    }

    @Test
    void unaCuentaQueVenceHoySigueSirviendo() {
        Usuario vendedor = new Usuario("vendedor", Rol.VENDEDOR);
        dao.crear(vendedor, CLAVE, 1);
        dao.cambiarVencimiento(vendedor.getId(), LocalDate.now(), 1);
        assertTrue(dao.autenticar("vendedor", CLAVE).isPresent());
    }

    @Test
    void unaCuentaVencidaSeDesactivaAlIntentarEntrar() {
        Usuario vendedor = new Usuario("vendedor", Rol.VENDEDOR);
        dao.crear(vendedor, CLAVE, 1);
        vencerAyer(vendedor.getId());
        assertTrue(dao.autenticar("vendedor", CLAVE).isEmpty());
        assertEquals("CUENTA_INACTIVA", ultimoResultado());
        assertEquals(0, numero("SELECT activo FROM usuarios WHERE id = ?", vendedor.getId()));
    }

    // Cualquier intento de login (de cualquiera) desactiva todas las vencidas
    @Test
    void elLoginDeOtroTambienDesactivaLasVencidas() {
        Usuario vendedor = new Usuario("vendedor", Rol.VENDEDOR);
        dao.crear(vendedor, CLAVE, 1);
        vencerAyer(vendedor.getId());
        assertTrue(dao.autenticar("admin", CLAVE).isPresent());
        assertEquals(0, numero("SELECT activo FROM usuarios WHERE id = ?", vendedor.getId()));
    }

    @Test
    void unaCuentaVencidaNoSeReactivaSinRenovarLaFecha() {
        Usuario vendedor = new Usuario("vendedor", Rol.VENDEDOR);
        dao.crear(vendedor, CLAVE, 1);
        vencerAyer(vendedor.getId());
        dao.autenticar("vendedor", CLAVE);

        assertThrows(IllegalStateException.class, () -> dao.reactivar(vendedor.getId(), 1));
        dao.cambiarVencimiento(vendedor.getId(), LocalDate.now().plusDays(30), 1);   // renovar
        dao.reactivar(vendedor.getId(), 1);
        assertTrue(dao.autenticar("vendedor", CLAVE).isPresent());
    }

    // Siempre queda al menos un ADMIN activo sin vencimiento
    @Test
    void noSePuedeDejarSinAdministradorSinVencimiento() {
        LocalDate futuro = LocalDate.now().plusDays(30);
        assertThrows(IllegalStateException.class, () -> dao.cambiarVencimiento(1, futuro, 1));

        Usuario admin2 = new Usuario("admin2", Rol.ADMIN);
        dao.crear(admin2, CLAVE, 1);
        dao.cambiarVencimiento(1, futuro, 1);   // ahora sí: admin2 no vence
        assertThrows(IllegalStateException.class, () -> dao.cambiarVencimiento(admin2.getId(), futuro, 1));

        // admin2 es el único ADMIN sin vencimiento: no se puede desactivar ni pasar a VENDEDOR
        assertThrows(IllegalStateException.class, () -> dao.desactivar(admin2.getId(), 1));
        assertThrows(IllegalStateException.class, () -> dao.cambiarRol(admin2.getId(), Rol.VENDEDOR, 1));
        // Al admin con fecha sí se lo puede desactivar
        dao.desactivar(1, 1);

        // Quitar la fecha siempre se puede
        dao.cambiarVencimiento(1, null, 1);
        assertNull(buscar("admin").getVenceEl());
    }

    // A un VENDEDOR o a un ADMIN inactivo se les puede poner fecha sin otra condición
    @Test
    void vencimientoParaQuienNoEsElUltimoAdmin() {
        Usuario vendedor = new Usuario("vendedor", Rol.VENDEDOR);
        dao.crear(vendedor, CLAVE, 1);
        dao.cambiarVencimiento(vendedor.getId(), LocalDate.now().plusDays(1), 1);

        Usuario admin2 = new Usuario("admin2", Rol.ADMIN);
        dao.crear(admin2, CLAVE, 1);
        dao.desactivar(admin2.getId(), 1);
        dao.cambiarVencimiento(admin2.getId(), LocalDate.now().plusDays(1), 1);
        assertEquals(LocalDate.now().plusDays(1), buscar("admin2").getVenceEl());
    }
}

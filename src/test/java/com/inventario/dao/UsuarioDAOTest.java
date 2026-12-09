package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.modelo.Rol;
import com.inventario.modelo.Usuario;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// BCrypt es lento a propósito (costo 12), así que estas pruebas tardan unos segundos
class UsuarioDAOTest extends BaseTemporal {

    private static final String CLAVE = "ClaveSegura1";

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
        dao.crear(vendedor, CLAVE);
        dao.desactivar(vendedor.getId());
        assertTrue(dao.autenticar("vendedor", CLAVE).isEmpty());
        assertEquals("CUENTA_INACTIVA", ultimoResultado());
    }

    @Test
    void unUsuarioNuevoDebeCambiarSuContrasena() {
        Usuario vendedor = new Usuario("vendedor", Rol.VENDEDOR);
        dao.crear(vendedor, CLAVE);
        assertTrue(dao.debeCambiarContrasena(vendedor.getId()));
        dao.cambiarContrasena(vendedor.getId(), CLAVE, "OtraClave99");
        assertFalse(dao.debeCambiarContrasena(vendedor.getId()));
    }

    @Test
    void cambiarContrasenaExigeLaActual() {
        assertThrows(ContrasenaIncorrectaException.class, () -> dao.cambiarContrasena(1, "noEsLaActual", "OtraClave99"));
        assertThrows(IllegalStateException.class, () -> dao.cambiarContrasena(1, CLAVE, CLAVE));
    }

    @Test
    void siempreQuedaUnAdministradorActivo() {
        assertThrows(IllegalStateException.class, () -> dao.desactivar(1));
        assertThrows(IllegalStateException.class, () -> dao.cambiarRol(1, Rol.VENDEDOR));

        Usuario otroAdmin = new Usuario("admin2", Rol.ADMIN);
        dao.crear(otroAdmin, CLAVE);
        dao.desactivar(1);   // ahora sí: queda admin2
        assertEquals(0, numero("SELECT activo FROM usuarios WHERE id = 1"));
    }
}

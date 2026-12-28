package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.modelo.Rol;
import com.inventario.modelo.Usuario;
import com.inventario.util.Totp;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// Paso 8, OWASP WSTG-ATHN-03 (bloqueo): fuerza bruta reiniciando la app y cambiando el reloj de la PC.
// Adelantar el reloj equivale a que el bloqueo por tiempo ya haya pasado: aquí se mueve la fecha
// guardada, porque la prueba no puede cambiar el reloj del sistema.
class FuerzaBrutaYRelojTest extends BaseTemporal {

    private static final String CLAVE = "frase segura de prueba";
    private static final Instant AHORA = Instant.parse("2026-12-18T15:00:10Z");

    private final byte[] clave = Totp.nuevaClave();
    private List<String> recuperacion;

    @BeforeEach
    void crearAdminConDobleFactor() {
        new UsuarioDAO().crearAdministradorInicial(new Usuario("admin", Rol.ADMIN), CLAVE);
        recuperacion = new DobleFactorDAO().activar(1, clave, codigo(AHORA), AHORA).orElseThrow();
    }

    private String codigo(Instant momento) {
        return Totp.codigo(clave, Totp.paso(momento));
    }

    private static void bloqueadoHasta(String fecha) {
        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement("UPDATE usuarios SET bloqueado_hasta = ? WHERE id = 1")) {
            ps.setString(1, fecha);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    // Lo que hace la app al abrirse de nuevo con la misma base
    private UsuarioDAO reiniciarApp() {
        Database.configurar(carpeta.resolve("prueba.db"));
        Database.inicializar(carpeta.resolve("antes-precio-enteros.db"));
        return new UsuarioDAO();
    }

    @Test
    void reiniciarLaAppYAdelantarElRelojNoDaMasDeCienIntentos() {
        Instant despues = AHORA.plusSeconds(60);
        String malo = "000000".equals(codigo(despues)) ? "111111" : "000000";
        for (int ronda = 1; ronda <= 20; ronda++) {
            UsuarioDAO usuarios = reiniciarApp();
            for (int i = 0; i < 5; i++) {
                assertTrue(usuarios.verificarSegundoFactor(1, malo, despues).isEmpty());
            }
            assertEquals(ronda * 5, numero("SELECT fallos_seguidos FROM usuarios WHERE id = 1"));
            // Bloqueada también después de reiniciar: el código correcto no sirve
            assertTrue(reiniciarApp().verificarSegundoFactor(1, codigo(despues), despues).isEmpty());
            bloqueadoHasta(null);   // el reloj adelantado: el bloqueo por tiempo ya pasó
        }
        // El tope de 100 no depende del reloj
        assertTrue(reiniciarApp().verificarSegundoFactor(1, codigo(despues), despues).isEmpty());
        assertTrue(reiniciarApp().verificarSegundoFactor(1, recuperacion.get(0), despues).isEmpty());
        assertEquals(100, numero("SELECT fallos_seguidos FROM usuarios WHERE id = 1"));
    }

    // Reloj atrasado después de un bloqueo: dura más de lo previsto, pero otro ADMIN lo quita
    @Test
    void conElRelojAtrasadoElBloqueoSigueYOtroAdminLoQuita() {
        UsuarioDAO usuarios = new UsuarioDAO();
        Usuario otro = new Usuario("otro_admin", Rol.ADMIN);
        usuarios.crear(otro, CLAVE, 1);
        bloqueadoHasta("2999-01-01 00:00:00");
        Instant despues = AHORA.plusSeconds(60);
        assertTrue(reiniciarApp().verificarSegundoFactor(1, codigo(despues), despues).isEmpty());
        usuarios.desbloquear(1, otro.getId());
        assertTrue(usuarios.verificarSegundoFactor(1, codigo(despues), despues).isPresent());
    }

    // Si alguien entra con el reloj un día adelantado y después se corrige, los códigos del teléfono
    // no sirven hasta alcanzar esa hora (no se puede repetir un código: RFC 6238 §5.2). Se sale con
    // un código de recuperación.
    @Test
    void trasEntrarConElRelojAdelantadoSirveUnCodigoDeRecuperacion() {
        UsuarioDAO usuarios = new UsuarioDAO();
        Instant adelantado = AHORA.plus(1, ChronoUnit.DAYS);
        assertTrue(usuarios.verificarSegundoFactor(1, codigo(adelantado), adelantado).isPresent());

        Instant corregido = AHORA.plusSeconds(120);
        assertThrows(CodigoYaUsadoException.class,
                () -> usuarios.verificarSegundoFactor(1, codigo(corregido), corregido));
        assertTrue(usuarios.verificarSegundoFactor(1, recuperacion.get(0), corregido).isPresent());

        // Al configurar de nuevo el doble factor, los códigos del teléfono vuelven a servir (guía de usuario)
        byte[] nueva = Totp.nuevaClave();
        assertTrue(new DobleFactorDAO().activar(1, nueva, Totp.codigo(nueva, Totp.paso(corregido)), corregido)
                .isPresent());
        Instant siguiente = corregido.plusSeconds(30);
        assertTrue(usuarios.verificarSegundoFactor(1, Totp.codigo(nueva, Totp.paso(siguiente)), siguiente)
                .isPresent());
    }
}

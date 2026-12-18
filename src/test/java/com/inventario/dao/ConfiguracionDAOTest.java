package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.inventario.modelo.Parametros;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ConfiguracionDAOTest extends BaseTemporal {

    private final ConfiguracionDAO dao = new ConfiguracionDAO();

    @Test
    void unaBaseNuevaTieneLosValoresPorDefecto() {
        assertEquals(Parametros.porDefecto(), dao.leer());
        assertEquals(1, numero("SELECT COUNT(*) FROM configuracion"));
    }

    @Test
    void guardarYLeer() {
        Parametros nuevos = new Parametros(20, true, false, true, false, 30);
        dao.guardar(nuevos, 1);
        assertEquals(nuevos, dao.leer());
    }

    // Volver a inicializar (abrir la app otra vez) no pisa lo que eligió el ADMIN
    @Test
    void reiniciarLaAppConservaLosParametros() {
        Parametros nuevos = new Parametros(64, true, true, true, true, 120);
        dao.guardar(nuevos, 1);
        Database.inicializar(carpeta.resolve("antes-precio-enteros.db"));
        assertEquals(nuevos, dao.leer());
    }

    // Los CHECK protegen aunque se edite la base por fuera de la app
    @ParameterizedTest
    @ValueSource(strings = {
        "UPDATE configuracion SET largo_minimo = 7",
        "UPDATE configuracion SET largo_minimo = 65",
        "UPDATE configuracion SET minutos_inactividad = 0",
        "UPDATE configuracion SET minutos_inactividad = 121",
        "UPDATE configuracion SET exigir_simbolo = 2",
        "INSERT INTO configuracion (id) VALUES (2)"
    })
    void laBaseRechazaValoresFueraDeRango(String sql) {
        assertThrows(SQLException.class, () -> {
            try (Connection conn = Database.getConnection(); Statement st = conn.createStatement()) {
                st.executeUpdate(sql);
            }
        });
    }

    @Test
    void laBaseRechazaUnaFechaDeVencimientoInvalida() {
        assertThrows(SQLException.class, () -> {
            try (Connection conn = Database.getConnection(); Statement st = conn.createStatement()) {
                st.executeUpdate("UPDATE usuarios SET vence_el = '2027-02-31' WHERE id = 1");
            }
        });
        assertThrows(SQLException.class, () -> {
            try (Connection conn = Database.getConnection(); Statement st = conn.createStatement()) {
                st.executeUpdate("UPDATE usuarios SET vence_el = '31/12/2027' WHERE id = 1");
            }
        });
    }
}

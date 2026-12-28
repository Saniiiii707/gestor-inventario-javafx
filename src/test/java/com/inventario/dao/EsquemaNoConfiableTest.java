package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

// Paso 8: PRAGMA trusted_schema=OFF en cada conexión (https://sqlite.org/security.html), para que una
// base preparada por otro no use funciones peligrosas desde una vista, un trigger o un CHECK.
class EsquemaNoConfiableTest extends BaseTemporal {

    private static int esquemaConfiable(Connection conn) throws SQLException {
        try (conn; Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("PRAGMA trusted_schema")) {
            return rs.getInt(1);
        }
    }

    @Test
    void quedaApagadoEnCadaConexion() throws SQLException {
        assertEquals(0, esquemaConfiable(Database.getConnection()));
        assertEquals(0, esquemaConfiable(Database.getConnection()));
        assertEquals(0, esquemaConfiable(CopiasSeguridad.abrir(Database.getArchivo())));
        assertEquals(1, numero("PRAGMA foreign_keys"));   // las otras opciones siguen
    }

    @Test
    void unaVistaPreparadaNoPuedeUsarFts5() throws SQLException {
        try (Connection conn = Database.getConnection(); Statement st = conn.createStatement()) {
            st.execute("CREATE VIRTUAL TABLE textos USING fts5(t)");
            st.execute("INSERT INTO textos VALUES ('hola')");
            st.execute("CREATE VIEW trampa AS SELECT highlight(textos, 0, '[', ']') AS x FROM textos "
                    + "WHERE textos MATCH 'hola'");
        }
        RuntimeException e = assertThrows(RuntimeException.class, () -> texto("SELECT x FROM trampa"));
        assertTrue(e.getMessage().contains("unsafe use of"), e.getMessage());
    }

    @Test
    void lasCopiasSiguenFuncionando() throws Exception {
        Path destino = carpeta.resolve("copia.db");
        CopiasSeguridad.copiar(Database.getArchivo(), destino);
        assertTrue(Files.size(destino) > 0);
        assertEquals(0, esquemaConfiable(CopiasSeguridad.abrir(destino)));
    }

    // Si el PRAGMA falla, la conexión sin proteger no se entrega y se cierra
    @Test
    void siElPragmaFallaSeCierraLaConexion() {
        SQLException falla = new SQLException("falla simulada");
        SQLException alCerrar = new SQLException("tampoco se pudo cerrar");
        AtomicInteger cierres = new AtomicInteger();
        Connection conn = (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {Connection.class}, (proxy, metodo, argumentos) -> {
                    if (metodo.getName().equals("close")) {
                        cierres.incrementAndGet();
                        throw alCerrar;
                    }
                    throw falla;
                });
        assertSame(falla, assertThrows(SQLException.class, () -> Database.proteger(conn)));
        assertEquals(1, cierres.get());
        assertSame(alCerrar, falla.getSuppressed()[0]);
    }
}

package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.modelo.ResultadoAcceso;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Test;

// Paso 6: registro_accesos se rehace para aceptar CODIGO_INCORRECTO (SQLite no cambia un CHECK)
class RegistroAccesoTest extends BaseTemporal {

    private static void sql(String... sentencias) throws SQLException {
        try (Connection conn = Database.getConnection(); Statement st = conn.createStatement()) {
            for (String s : sentencias) {
                st.execute(s);
            }
        }
    }

    // El CHECK de la tabla acepta exactamente los valores de ResultadoAcceso
    @Test
    void aceptaTodosLosResultados() {
        RegistroAccesoDAO dao = new RegistroAccesoDAO();
        for (ResultadoAcceso r : ResultadoAcceso.values()) {
            dao.registrar("alguien", null, r);
        }
        assertEquals(ResultadoAcceso.values().length, numero("SELECT COUNT(*) FROM registro_accesos"));
        assertThrows(SQLException.class, () -> sql(
                "INSERT INTO registro_accesos (usuario_intentado, resultado) VALUES ('x', 'OTRO')"));
    }

    // Una base del paso 5 (CHECK sin CODIGO_INCORRECTO, con registros y algunos ya archivados)
    @Test
    void rehaceLaTablaViejaSinPerderNadaNiReutilizarIds() throws SQLException {
        sql("DROP TABLE registro_accesos",
            """
            CREATE TABLE registro_accesos(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                fecha TEXT NOT NULL DEFAULT (datetime('now','localtime')),
                usuario_intentado TEXT NOT NULL,
                usuario_id INTEGER,
                resultado TEXT NOT NULL CHECK (resultado IN ('CORRECTO', 'CONTRASENA_INCORRECTA',
                    'BLOQUEO_ACTIVADO', 'CUENTA_BLOQUEADA', 'CUENTA_INACTIVA', 'USUARIO_INEXISTENTE')),
                FOREIGN KEY (usuario_id) REFERENCES usuarios(id)
            )""",
            // Con usuario_id: los intentos sin usuario se anonimizan al iniciar (decisión anterior)
            "INSERT INTO registro_accesos (id, fecha, usuario_intentado, usuario_id, resultado) "
                + "VALUES (41, '2026-11-02 10:00:00', 'ana', 1, 'CORRECTO'), (42, '2026-12-01 09:00:00', 'luis', 1, 'CUENTA_INACTIVA')",
            // Como si se hubieran archivado ids hasta el 50
            "UPDATE sqlite_sequence SET seq = 50 WHERE name = 'registro_accesos'");
        assertThrows(SQLException.class, () -> sql(
                "INSERT INTO registro_accesos (usuario_intentado, resultado) VALUES ('x', 'CODIGO_INCORRECTO')"));

        Database.inicializar(carpeta.resolve("antes-precio-enteros.db"));

        assertEquals(2, numero("SELECT COUNT(*) FROM registro_accesos"));
        assertEquals("2026-11-02 10:00:00|ana|CORRECTO",
                texto("SELECT fecha || '|' || usuario_intentado || '|' || resultado FROM registro_accesos WHERE id = 41"));
        assertEquals("luis", texto("SELECT usuario_intentado FROM registro_accesos WHERE id = 42"));
        new RegistroAccesoDAO().registrar("x", null, ResultadoAcceso.CODIGO_INCORRECTO);
        assertEquals(51, numero("SELECT MAX(id) FROM registro_accesos"));   // no reutiliza 43..50
        assertEquals(0, numero("SELECT COUNT(*) FROM sqlite_master WHERE name = 'registro_accesos_nueva'"));
        // Volver a abrir no la rehace otra vez
        Database.inicializar(carpeta.resolve("antes-precio-enteros.db"));
        assertEquals(3, numero("SELECT COUNT(*) FROM registro_accesos"));
        assertTrue(texto("SELECT sql FROM sqlite_master WHERE name = 'registro_accesos'").contains("CODIGO_INCORRECTO"));
    }

    // Falla a mitad de camino: una fila que el CHECK nuevo no acepta. La tabla vieja queda entera.
    @Test
    void siFallaAlRehacerLaTablaNoSePierdeNada() throws SQLException {
        String vieja = "CREATE TABLE registro_accesos(id INTEGER PRIMARY KEY AUTOINCREMENT, fecha TEXT NOT NULL, "
                + "usuario_intentado TEXT NOT NULL, usuario_id INTEGER, resultado TEXT NOT NULL)";
        sql("DROP TABLE registro_accesos", vieja,
            "INSERT INTO registro_accesos (id, fecha, usuario_intentado, usuario_id, resultado) VALUES "
                + "(41, '2026-11-02 10:00:00', 'ana', 1, 'CORRECTO'), (42, '2026-12-01 09:00:00', 'luis', 1, 'RARO')");

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> Database.inicializar(carpeta.resolve("antes-precio-enteros.db")));

        assertTrue(String.valueOf(e.getCause()).contains("CHECK"), "falla por otra causa: " + e.getCause());
        assertEquals("41 CORRECTO,42 RARO", texto("SELECT group_concat(id || ' ' || resultado) "
                + "FROM (SELECT * FROM registro_accesos ORDER BY id)"));
        assertEquals(vieja, texto("SELECT sql FROM sqlite_master WHERE name = 'registro_accesos'"));
        assertEquals(0, numero("SELECT COUNT(*) FROM sqlite_master WHERE name = 'registro_accesos_nueva'"));
    }
}

package br.ufpb.lugarmarcado.cliente;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.Test;

class ClienteConsoleTest {

    @Test
    void gradeQuebraEmFileirasDeVinte() {
        String estados = "L".repeat(20) + "RV" + "L".repeat(18) + "V";
        String[] linhas = ClienteConsole.grade(estados).split("\n");
        assertEquals(4, linhas.length); // cabeçalho + A + B + C
        assertTrue(linhas[0].trim().startsWith("1  2  3"));
        assertTrue(linhas[0].trim().endsWith("20"));
        assertTrue(linhas[2].startsWith("B     R  V  L"));
        assertEquals("C     V", linhas[3]);
    }

    @Test
    void argumentosChaveValor() {
        assertEquals(Map.of("host", "10.0.0.1", "porta", "6000"),
                Argumentos.ler(new String[] {"--host=10.0.0.1", "--porta=6000"}));
        assertThrows(IllegalArgumentException.class, () -> Argumentos.ler(new String[] {"porta"}));
    }
}

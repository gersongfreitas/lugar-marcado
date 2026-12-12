package br.ufpb.lugarmarcado.servidor;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class ConfigTest {

    @Test
    void modeloPoolMantemOsDemaisPadroes() {
        Config c = Config.de(new String[] {"--modelo=pool"});
        assertEquals("pool", c.modelo());
        assertEquals(Config.Modo.SEGURO, c.modo());
        assertEquals(5000, c.porta());
        assertEquals(Duration.ofSeconds(60), c.ttl());
        assertEquals(16, c.pool());
        assertEquals(Duration.ZERO, c.atrasoPagamento());
    }

    @Test
    void leTodosOsParametros() {
        Config c = Config.de(new String[] {
            "--modelo=iterativo", "--modo=ordem-livre", "--porta=6000",
            "--ttl=5", "--pool=4", "--atraso-pagamento=50"});
        assertEquals(new Config("iterativo", Config.Modo.ORDEM_LIVRE, 6000,
                Duration.ofSeconds(5), 4, Duration.ofMillis(50)), c);
        assertEquals(Config.Modo.SEM_SINCRONIZACAO, Config.de(new String[] {"--modo=sem-sync"}).modo());
    }

    @Test
    void rejeitaParametroInvalido() {
        assertThrows(IllegalArgumentException.class, () -> Config.de(new String[] {"--modelo=foo"}));
        assertThrows(IllegalArgumentException.class, () -> Config.de(new String[] {"--cor=azul"}));
        assertThrows(IllegalArgumentException.class, () -> Config.de(new String[] {"porta=1"}));
    }
}

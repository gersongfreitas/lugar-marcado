package br.ufpb.lugarmarcado.servidor.rede;

import static org.junit.jupiter.api.Assertions.*;

import br.ufpb.lugarmarcado.servidor.Config;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Timeout;

class EstrategiaAtendimentoTest {

    @ParameterizedTest
    @ValueSource(strings = {"iterativo", "thread", "pool", "virtual"})
    @Timeout(10)
    void executaTodosOsAtendimentosEEsperaNoEncerramento(String modelo) throws InterruptedException {
        EstrategiaAtendimento estrategia = EstrategiaAtendimento.de(Config.de(new String[] {"--modelo=" + modelo}));
        AtomicInteger atendidos = new AtomicInteger();
        for (int i = 0; i < 100; i++) {
            estrategia.atender(() -> {
                try {
                    Thread.sleep(10);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                atendidos.incrementAndGet();
            });
        }
        estrategia.encerrar();
        assertEquals(100, atendidos.get());
    }
}

package br.ufpb.lugarmarcado.servidor;

import static br.ufpb.lugarmarcado.Concorrencia.emParalelo;
import static org.junit.jupiter.api.Assertions.*;

import br.ufpb.lugarmarcado.dominio.Sessao;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Os modos inseguros precisam QUEBRAR de verdade, senão a demonstração não mostra nada. */
class ModosDemonstracaoTest {

    private static GerenciadorAssentos gerenciador(String modo) {
        return new GerenciadorAssentos(Config.de(new String[] {"--modo=" + modo}), new Sessao(1, "Sessão 1", 200));
    }

    @Test
    @Timeout(10)
    void semSincronizacaoProvocaDoubleBooking() throws InterruptedException {
        GerenciadorAssentos g = gerenciador("sem-sync");
        emParalelo(500, i -> g.reservar(1, List.of(7)));
        assertTrue(g.auditar(1).duplicados() > 0, "esperava double booking no modo sem sincronização");
    }

    @Test
    @Timeout(10)
    void ordemLivreProvocaDeadlockEOVigiaAcusa() throws InterruptedException {
        GerenciadorAssentos g = gerenciador("ordem-livre");
        List<List<Integer>> pedidos = List.of(List.of(5, 6), List.of(6, 5));
        for (List<Integer> pedido : pedidos) {
            // Daemon: as duas threads ficam travadas para sempre; daemon não impede a JVM dos testes de terminar.
            Thread t = new Thread(() -> {
                for (int i = 0; i < 1000; i++) {
                    ResultadoReserva r = g.reservar(1, pedido);
                    if (r.sucesso()) {
                        g.cancelar(r.reserva().id());
                    }
                }
            });
            t.setDaemon(true);
            t.start();
        }
        Thread.sleep(2000);
        assertTrue(g.reservasPresas(Duration.ofSeconds(1)) > 0, "esperava deadlock no modo ordem livre");
    }

    @Test
    @Timeout(10)
    void modoSeguroNaoTemReservasPresas() throws InterruptedException {
        GerenciadorAssentos g = gerenciador("seguro");
        emParalelo(2, i -> g.reservar(1, i == 0 ? List.of(5, 6) : List.of(6, 5)));
        assertEquals(0, g.reservasPresas(Duration.ZERO));
    }

    @Test
    @Timeout(10)
    void vigiaAcusaReservaPresaEsperandoTrava() throws InterruptedException {
        GerenciadorAssentos g = gerenciador("seguro");
        ReentrantLock trava = g.sessao(1).assento(5).trava();
        trava.lock(); // o teste segura o assento 5: quem tentar reservá-lo fica preso esperando
        try {
            Thread.ofPlatform().daemon(true).start(() -> g.reservar(1, List.of(5)));
            Thread.sleep(300);
            assertEquals(1, g.reservasPresas(Duration.ofMillis(200)));
        } finally {
            trava.unlock();
        }
    }
}

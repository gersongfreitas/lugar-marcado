package br.ufpb.lugarmarcado.servidor;

import static org.junit.jupiter.api.Assertions.*;

import br.ufpb.lugarmarcado.dominio.EstadoAssento;
import br.ufpb.lugarmarcado.dominio.Reserva;
import br.ufpb.lugarmarcado.dominio.Sessao;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class EsperaTest {

    // Sessão de UM assento: todo mundo disputa o mesmo lugar.
    private final GerenciadorAssentos gerenciador =
            new GerenciadorAssentos(Config.padrao(), new Sessao(1, "Sessão 1", 1));

    @AfterEach
    void encerrar() throws InterruptedException {
        gerenciador.encerrar();
    }

    @Test
    @Timeout(10)
    void filaAtendeNaOrdemDeChegada() throws InterruptedException {
        Reserva atual = gerenciador.reservar(1, List.of(1)).reserva();
        LinkedBlockingQueue<Map.Entry<Integer, Reserva>> atendidos = new LinkedBlockingQueue<>();

        for (int i = 0; i < 10; i++) {
            int ordem = i;
            Thread.ofPlatform().start(() ->
                    atendidos.add(Map.entry(ordem, gerenciador.esperar(1, Duration.ofSeconds(10)))));
            // Só solta a próxima thread depois que esta entrou na fila: a ordem de chegada fica conhecida.
            while (gerenciador.tamanhoFila(1) < i + 1) {
                Thread.sleep(1);
            }
        }

        for (int esperado = 0; esperado < 10; esperado++) {
            assertTrue(gerenciador.cancelar(atual.id()));
            Map.Entry<Integer, Reserva> atendido = atendidos.take();
            assertEquals(esperado, atendido.getKey());
            atual = atendido.getValue();
            assertEquals(EstadoAssento.RESERVADO, gerenciador.mapa(1).get(0));
        }
        assertEquals(0, gerenciador.tamanhoFila(1));
    }

    @Test
    @Timeout(10)
    void quemEstouraOTempoSaiDaFilaENaoRecebeAssento() {
        long id = gerenciador.reservar(1, List.of(1)).reserva().id();
        assertNull(gerenciador.esperar(1, Duration.ofMillis(100)));
        assertEquals(0, gerenciador.tamanhoFila(1));

        gerenciador.cancelar(id);
        assertEquals(EstadoAssento.LIVRE, gerenciador.mapa(1).get(0));
    }

    @Test
    @Timeout(10)
    void comAssentoLivreNaoPrecisaEsperar() {
        Reserva reserva = gerenciador.esperar(1, Duration.ofSeconds(5));
        assertEquals(List.of(1), reserva.assentos());
        assertTrue(gerenciador.confirmar(reserva.id()));
    }
}

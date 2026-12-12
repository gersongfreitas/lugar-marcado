package br.ufpb.lugarmarcado.servidor;

import static br.ufpb.lugarmarcado.Concorrencia.emParalelo;
import static org.junit.jupiter.api.Assertions.*;

import br.ufpb.lugarmarcado.dominio.EstadoAssento;
import br.ufpb.lugarmarcado.dominio.Sessao;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class GerenciadorAssentosTest {

    private final GerenciadorAssentos gerenciador =
            new GerenciadorAssentos(Config.padrao(), new Sessao(1, "Sessão 1", 200));

    @Test
    void reservaAssentoLivreEFalhaNoOcupado() {
        assertTrue(gerenciador.reservar(1, List.of(7)).sucesso());
        ResultadoReserva segunda = gerenciador.reservar(1, List.of(7));
        assertFalse(segunda.sucesso());
        assertEquals(List.of(7), segunda.ocupados());
        assertEquals(EstadoAssento.RESERVADO, gerenciador.mapa(1).get(6));
    }

    @Test
    @Timeout(10)
    void milThreadsNoMesmoAssentoSoUmaConsegue() throws InterruptedException {
        AtomicInteger sucessos = new AtomicInteger();
        emParalelo(1000, i -> {
            if (gerenciador.reservar(1, List.of(7)).sucesso()) {
                sucessos.incrementAndGet();
            }
        });
        assertEquals(1, sucessos.get());
    }

    @Test
    @Timeout(10)
    void milThreadsEmAssentosAleatoriosNuncaDuplicam() throws InterruptedException {
        AtomicInteger sucessos = new AtomicInteger();
        emParalelo(1000, i -> {
            int assento = ThreadLocalRandom.current().nextInt(1, 201);
            if (gerenciador.reservar(1, List.of(assento)).sucesso()) {
                sucessos.incrementAndGet();
            }
        });
        assertEquals(new Auditoria(0, 0), gerenciador.auditar(1));
        long reservados = gerenciador.mapa(1).stream().filter(e -> e == EstadoAssento.RESERVADO).count();
        assertEquals(reservados, sucessos.get());
    }
}

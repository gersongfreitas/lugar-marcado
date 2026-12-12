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

    @Test
    void reservaMultiplaETudoOuNada() {
        assertTrue(gerenciador.reservar(1, List.of(3)).sucesso());
        ResultadoReserva falha = gerenciador.reservar(1, List.of(4, 3, 2));
        assertEquals(List.of(3), falha.ocupados());
        assertEquals(EstadoAssento.LIVRE, gerenciador.mapa(1).get(1)); // assento 2 não ficou preso

        ResultadoReserva ok = gerenciador.reservar(1, List.of(6, 5, 5));
        assertEquals(List.of(5, 6), ok.reserva().assentos());
    }

    @Test
    void cancelarLiberaOsAssentosUmaVezSo() {
        long id = gerenciador.reservar(1, List.of(5, 6)).reserva().id();
        assertTrue(gerenciador.cancelar(id));
        assertFalse(gerenciador.cancelar(id));
        assertFalse(gerenciador.cancelar(-1));
        assertEquals(EstadoAssento.LIVRE, gerenciador.mapa(1).get(4));
        assertTrue(gerenciador.reservar(1, List.of(5, 6)).sucesso());
    }

    @Test
    @Timeout(10)
    void pedidosCruzadosNaoTravamNoModoSeguro() throws InterruptedException {
        List<List<Integer>> pedidos = List.of(List.of(5, 6), List.of(6, 5));
        emParalelo(2, i -> {
            for (int repeticao = 0; repeticao < 1000; repeticao++) {
                ResultadoReserva r = gerenciador.reservar(1, pedidos.get(i));
                if (r.sucesso()) {
                    gerenciador.cancelar(r.reserva().id());
                }
            }
        });
        assertEquals(new Auditoria(0, 0), gerenciador.auditar(1));
    }

    @Test
    void confirmarVendeOsAssentosSoSeAReservaEstiverAtiva() {
        GerenciadorAssentos comPagamento = new GerenciadorAssentos(
                Config.de(new String[] {"--atraso-pagamento=20"}), new Sessao(1, "Sessão 1", 10));
        long vendida = comPagamento.reservar(1, List.of(1, 2)).reserva().id();
        assertTrue(comPagamento.confirmar(vendida));
        assertTrue(comPagamento.confirmar(vendida)); // confirmar de novo não muda nada
        assertEquals(List.of(EstadoAssento.VENDIDO, EstadoAssento.VENDIDO), comPagamento.mapa(1).subList(0, 2));
        assertFalse(comPagamento.cancelar(vendida));

        long cancelada = comPagamento.reservar(1, List.of(3)).reserva().id();
        comPagamento.cancelar(cancelada);
        assertFalse(comPagamento.confirmar(cancelada));
        assertFalse(comPagamento.confirmar(-1));
        assertEquals(new Auditoria(2, 0), comPagamento.auditar(1));
    }
}

package br.ufpb.lugarmarcado.servidor;

import static br.ufpb.lugarmarcado.Concorrencia.emParalelo;
import static org.junit.jupiter.api.Assertions.*;

import br.ufpb.lugarmarcado.dominio.EstadoAssento;
import br.ufpb.lugarmarcado.dominio.Reserva;
import br.ufpb.lugarmarcado.dominio.Sessao;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class ExpiracaoTest {

    private final GerenciadorAssentos gerenciador = new GerenciadorAssentos(
            new Config("virtual", Config.Modo.SEGURO, 0, Duration.ofMillis(200), 16, Duration.ZERO),
            new Sessao(1, "Sessão 1", 10));

    @AfterEach
    void encerrar() throws InterruptedException {
        gerenciador.encerrar();
    }

    @Test
    @Timeout(5)
    void reservaNaoConfirmadaVoltaALivreEmAteUmSegundo() throws InterruptedException {
        Reserva reserva = gerenciador.reservar(1, List.of(3)).reserva();
        long limite = System.nanoTime() + Duration.ofSeconds(1).toNanos();
        while (gerenciador.mapa(1).get(2) != EstadoAssento.LIVRE && System.nanoTime() < limite) {
            Thread.sleep(10);
        }
        assertEquals(EstadoAssento.LIVRE, gerenciador.mapa(1).get(2));
        assertEquals(Reserva.Estado.EXPIRADA, reserva.estado());
        assertFalse(gerenciador.confirmar(reserva.id()));
    }

    @Test
    @Timeout(5)
    void confirmadaAntesDoPrazoContinuaVendida() throws InterruptedException {
        long id = gerenciador.reservar(1, List.of(3)).reserva().id();
        assertTrue(gerenciador.confirmar(id));
        Thread.sleep(400);
        assertEquals(EstadoAssento.VENDIDO, gerenciador.mapa(1).get(2));
        assertEquals(Reserva.Estado.CONFIRMADA, gerenciador.reserva(id).estado());
    }

    @Test
    @Timeout(30)
    void corridaEntreConfirmarEExpirarSempreTerminaCoerente() throws Exception {
        GerenciadorAssentos g = new GerenciadorAssentos(Config.padrao(), new Sessao(1, "Sessão 1", 500));
        try {
            for (int assento = 1; assento <= 500; assento++) {
                Reserva reserva = g.reservar(1, List.of(assento)).reserva();
                // Duas threads largam juntas: uma confirma, a outra expira a MESMA reserva.
                emParalelo(2, i -> {
                    if (i == 0) {
                        g.confirmar(reserva.id());
                    } else {
                        g.expirar(reserva.id());
                    }
                });
                EstadoAssento estadoAssento = g.mapa(1).get(assento - 1);
                boolean vendida = estadoAssento == EstadoAssento.VENDIDO && reserva.estado() == Reserva.Estado.CONFIRMADA;
                boolean expirada = estadoAssento == EstadoAssento.LIVRE && reserva.estado() == Reserva.Estado.EXPIRADA;
                assertTrue(vendida || expirada, "incoerente: assento " + estadoAssento + ", reserva " + reserva.estado());
            }
        } finally {
            g.encerrar();
        }
    }
}

package br.ufpb.lugarmarcado.servidor;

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
}

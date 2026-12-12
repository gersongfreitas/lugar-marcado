package br.ufpb.lugarmarcado.servidor;

import static org.junit.jupiter.api.Assertions.*;

import br.ufpb.lugarmarcado.dominio.Sessao;
import java.util.List;
import org.junit.jupiter.api.Test;

class PainelTest {

    @Test
    void mostraContadoresDoGerenciador() throws InterruptedException {
        GerenciadorAssentos g = new GerenciadorAssentos(Config.padrao(), new Sessao(1, "Matine", 10));
        try {
            long id = g.reservar(1, List.of(1, 2)).reserva().id();
            g.reservar(1, List.of(2));
            g.confirmar(id);
            assertEquals("[painel] conexões=3 reservas=1 vendas=1 conflitos evitados=1 fila=0",
                    new Painel(g, () -> 3).linha());
        } finally {
            g.encerrar();
        }
    }
}

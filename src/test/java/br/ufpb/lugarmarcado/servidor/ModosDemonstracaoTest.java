package br.ufpb.lugarmarcado.servidor;

import static br.ufpb.lugarmarcado.Concorrencia.emParalelo;
import static org.junit.jupiter.api.Assertions.*;

import br.ufpb.lugarmarcado.dominio.Sessao;
import java.util.List;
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
}

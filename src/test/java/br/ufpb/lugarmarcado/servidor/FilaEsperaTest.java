package br.ufpb.lugarmarcado.servidor;

import static org.junit.jupiter.api.Assertions.*;

import br.ufpb.lugarmarcado.dominio.Reserva;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class FilaEsperaTest {

    @Test
    void atendeNaOrdemDeChegadaEPulaQuemDesistiu() {
        FilaEspera fila = new FilaEspera();
        CompletableFuture<Reserva> primeiro = fila.entrar();
        CompletableFuture<Reserva> desistente = fila.entrar();
        CompletableFuture<Reserva> terceiro = fila.entrar();
        desistente.cancel(false);

        assertSame(primeiro, fila.proximo());
        assertSame(terceiro, fila.proximo());
        assertNull(fila.proximo());
    }

    @Test
    void sairTiraDaFila() {
        FilaEspera fila = new FilaEspera();
        CompletableFuture<Reserva> espera = fila.entrar();
        assertEquals(1, fila.tamanho());
        fila.sair(espera);
        assertEquals(0, fila.tamanho());
    }
}

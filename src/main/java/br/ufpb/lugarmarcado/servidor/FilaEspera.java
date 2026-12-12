package br.ufpb.lugarmarcado.servidor;

import br.ufpb.lugarmarcado.dominio.Reserva;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Fila de quem espera um assento numa sessão esgotada (uma fila por sessão).
 * Cada lugar na fila é uma "promessa" (CompletableFuture) que o servidor cumpre entregando uma reserva.
 */
public class FilaEspera {

    // LinkedBlockingQueue: thread-safe e FIFO. Quem entrou primeiro recebe o próximo assento liberado,
    // então ninguém fica esperando para sempre enquanto outros passam na frente (starvation).
    private final LinkedBlockingQueue<CompletableFuture<Reserva>> fila = new LinkedBlockingQueue<>();

    /** Entra no fim da fila. Quem chamou espera nesta promessa. */
    public CompletableFuture<Reserva> entrar() {
        CompletableFuture<Reserva> espera = new CompletableFuture<>();
        fila.add(espera);
        return espera;
    }

    /** Sai da fila (desistiu ou estourou o tempo). */
    public void sair(CompletableFuture<Reserva> espera) {
        fila.remove(espera);
    }

    /** Tira da frente o próximo que ainda espera, ou null se ninguém espera. Quem já desistiu é pulado. */
    public CompletableFuture<Reserva> proximo() {
        CompletableFuture<Reserva> espera;
        while ((espera = fila.poll()) != null) {
            if (!espera.isDone()) {
                return espera;
            }
        }
        return null;
    }

    public int tamanho() {
        return fila.size();
    }
}

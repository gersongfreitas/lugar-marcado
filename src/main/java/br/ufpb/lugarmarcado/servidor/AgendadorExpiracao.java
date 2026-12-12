package br.ufpb.lugarmarcado.servidor;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** Agenda a expiração das reservas não confirmadas. */
public class AgendadorExpiracao {

    // Uma thread de plataforma basta: cada expiração é curta (trava, muda estado, destrava)
    // e as tarefas esperam na fila do agendador até o seu horário, sem ocupar thread nenhuma.
    private final ScheduledExecutorService executor =
            Executors.newScheduledThreadPool(1, Thread.ofPlatform().name("lugar-expiracao").factory());

    /** Executa a tarefa depois do atraso. O ScheduledFuture permite desistir (cancel) antes da hora. */
    public ScheduledFuture<?> agendar(Runnable tarefa, Duration atraso) {
        return executor.schedule(tarefa, atraso.toNanos(), TimeUnit.NANOSECONDS);
    }

    /**
     * shutdownNow e não shutdown: com shutdown, o agendador ainda esperaria cada expiração pendente
     * (até ttl segundos). Ao desligar o servidor, essas expirações não importam mais.
     */
    public void encerrar() throws InterruptedException {
        executor.shutdownNow();
        executor.awaitTermination(5, TimeUnit.SECONDS);
    }
}

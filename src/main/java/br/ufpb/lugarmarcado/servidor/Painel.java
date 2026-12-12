package br.ufpb.lugarmarcado.servidor;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;

/** Imprime a situação do servidor a cada segundo, incluindo o alerta de possível deadlock. */
public class Painel {

    static final Duration LIMITE_PRESAS = Duration.ofSeconds(5);

    private final GerenciadorAssentos gerenciador;
    private final IntSupplier conexoesAtivas;

    // Uma thread de plataforma agendada a cada 1 s: só lê contadores (LongAdder, volatile), não trava assento.
    private final ScheduledExecutorService executor =
            Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("lugar-painel").factory());

    public Painel(GerenciadorAssentos gerenciador, IntSupplier conexoesAtivas) {
        this.gerenciador = gerenciador;
        this.conexoesAtivas = conexoesAtivas;
    }

    String linha() {
        int fila = gerenciador.sessoes().stream().mapToInt(s -> gerenciador.tamanhoFila(s.id())).sum();
        String texto = String.format("[painel] conexões=%d reservas=%d vendas=%d conflitos evitados=%d fila=%d",
                conexoesAtivas.getAsInt(), gerenciador.reservasFeitas(), gerenciador.vendas(),
                gerenciador.conflitosEvitados(), fila);
        long presas = gerenciador.reservasPresas(LIMITE_PRESAS);
        if (presas > 0) {
            texto += "\n[painel] POSSÍVEL DEADLOCK: " + presas + " reservas presas há mais de "
                    + LIMITE_PRESAS.toSeconds() + " s";
        }
        return texto;
    }

    public void iniciar() {
        executor.scheduleAtFixedRate(() -> System.out.println(linha()), 1, 1, TimeUnit.SECONDS);
    }

    public void encerrar() throws InterruptedException {
        executor.shutdown(); // as execuções futuras são canceladas; a que estiver rodando termina
        executor.awaitTermination(2, TimeUnit.SECONDS);
    }
}

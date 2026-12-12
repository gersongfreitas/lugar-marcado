package br.ufpb.lugarmarcado.servidor.rede;

import br.ufpb.lugarmarcado.servidor.Config;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Decide QUEM executa o Atendente de cada conexão. O laço do accept() é sempre o mesmo;
 * trocar a estratégia troca só o modelo de threads (é isso que o benchmark compara).
 */
public interface EstrategiaAtendimento {

    /** Executa (ou manda executar) o atendimento de uma conexão. */
    void atender(Runnable atendente);

    /** Para de aceitar atendimentos e espera os que estão rodando terminarem. */
    void encerrar() throws InterruptedException;

    static EstrategiaAtendimento de(Config config) {
        return switch (config.modelo()) {
            case "iterativo" -> new AtendimentoIterativo();
            case "thread" -> new AtendimentoThreadPorConexao();
            case "pool" -> new AtendimentoPoolFixo(config.pool());
            case "virtual" -> new AtendimentoVirtual();
            default -> throw new IllegalArgumentException("modelo inválido: " + config.modelo());
        };
    }

    /**
     * Encerramento de um executor, como nos slides de Pool de Threads: shutdown() deixa terminar
     * o que já está rodando; quem não terminar em 1 s (ex.: ESPERAR bloqueado na fila) é
     * interrompido por shutdownNow().
     */
    static void encerrar(ExecutorService executor) throws InterruptedException {
        executor.shutdown();
        if (!executor.awaitTermination(1, TimeUnit.SECONDS)) {
            executor.shutdownNow();
            executor.awaitTermination(3, TimeUnit.SECONDS);
        }
    }
}

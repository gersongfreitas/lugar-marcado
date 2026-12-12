package br.ufpb.lugarmarcado.servidor.rede;

import br.ufpb.lugarmarcado.servidor.Config;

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
            default -> throw new IllegalArgumentException("modelo inválido: " + config.modelo());
        };
    }
}

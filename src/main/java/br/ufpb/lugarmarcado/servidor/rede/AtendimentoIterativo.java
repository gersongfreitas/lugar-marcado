package br.ufpb.lugarmarcado.servidor.rede;

/**
 * Servidor iterativo: atende uma conexão por vez, na própria thread do accept().
 * Enquanto um cliente é atendido, os outros esperam na fila de conexões do sistema operacional.
 */
public class AtendimentoIterativo implements EstrategiaAtendimento {

    @Override
    public void atender(Runnable atendente) {
        atendente.run(); // sem thread nova: o accept() só volta a rodar quando este cliente sair
    }

    @Override
    public void encerrar() {
        // Nada a esperar: o atendimento roda na thread do accept, que o servidor já encerra.
    }
}

package br.ufpb.lugarmarcado.servidor.rede;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Uma thread VIRTUAL por conexão. Quando ela bloqueia em readUTF, sai do carrier e libera a thread
 * de plataforma para outra conexão: milhares de conexões cabem em poucas threads do sistema operacional.
 * Combina com este servidor porque ele passa quase todo o tempo esperando rede (I/O-bound).
 */
public class AtendimentoVirtual implements EstrategiaAtendimento {

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    @Override
    public void atender(Runnable atendente) {
        executor.execute(atendente);
    }

    @Override
    public void encerrar() throws InterruptedException {
        EstrategiaAtendimento.encerrar(executor);
    }
}

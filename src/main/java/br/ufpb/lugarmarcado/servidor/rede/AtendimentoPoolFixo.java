package br.ufpb.lugarmarcado.servidor.rede;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pool fixo de n threads de plataforma. Com mais de n conexões abertas ao mesmo tempo,
 * as excedentes esperam na fila do pool até uma thread ficar livre.
 */
public class AtendimentoPoolFixo implements EstrategiaAtendimento {

    private final ExecutorService executor;

    public AtendimentoPoolFixo(int threads) {
        executor = Executors.newFixedThreadPool(threads, Thread.ofPlatform().name("lugar-pool-", 0).factory());
    }

    @Override
    public void atender(Runnable atendente) {
        executor.execute(atendente);
    }

    @Override
    public void encerrar() throws InterruptedException {
        EstrategiaAtendimento.encerrar(executor);
    }
}

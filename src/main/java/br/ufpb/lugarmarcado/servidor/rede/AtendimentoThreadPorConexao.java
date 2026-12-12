package br.ufpb.lugarmarcado.servidor.rede;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Uma thread de plataforma nova por conexão: new Thread(atendente).start(). */
public class AtendimentoThreadPorConexao implements EstrategiaAtendimento {

    // Threads de conexão vivas, para o encerramento interromper e esperar cada uma.
    // ConcurrentHashMap.newKeySet: a thread do accept adiciona enquanto as de conexão se removem.
    private final Set<Thread> threads = ConcurrentHashMap.newKeySet();

    // Builder com contador para nomear as threads (lugar-conexao-0, -1, ...). Só a thread do accept o usa.
    private final Thread.Builder construtor = Thread.ofPlatform().name("lugar-conexao-", 0);

    @Override
    public void atender(Runnable atendente) {
        Thread t = construtor.unstarted(() -> {
            try {
                atendente.run();
            } finally {
                threads.remove(Thread.currentThread());
            }
        });
        threads.add(t); // antes do start, senão a thread podia terminar e se remover antes de entrar
        t.start();
    }

    @Override
    public void encerrar() throws InterruptedException {
        for (Thread t : threads) {
            t.interrupt(); // acorda quem está bloqueado esperando (ex.: ESPERAR na fila)
        }
        for (Thread t : threads) {
            t.join(5000);
        }
    }
}

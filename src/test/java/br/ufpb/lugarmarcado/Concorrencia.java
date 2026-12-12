package br.ufpb.lugarmarcado;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.function.IntConsumer;

/** Ajuda dos testes: dispara n threads de plataforma que largam juntas. */
public final class Concorrencia {

    private Concorrencia() {}

    /**
     * Cria n threads; cada uma espera a largada e executa tarefa(i).
     * O CountDownLatch segura todas na linha de partida: sem ele, as primeiras threads
     * terminariam antes de as últimas nascerem e quase não haveria disputa de verdade.
     */
    public static void emParalelo(int n, IntConsumer tarefa) throws InterruptedException {
        CountDownLatch largada = new CountDownLatch(1);
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int indice = i;
            threads.add(Thread.ofPlatform().start(() -> {
                try {
                    largada.await();
                    tarefa.accept(indice);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
        }
        largada.countDown();
        for (Thread t : threads) {
            t.join();
        }
    }
}

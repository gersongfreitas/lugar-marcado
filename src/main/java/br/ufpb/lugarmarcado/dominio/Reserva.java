package br.ufpb.lugarmarcado.dominio;

import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicLong;

/** Uma reserva de um ou mais assentos de uma sessão. */
public class Reserva {

    public enum Estado { ATIVA, CONFIRMADA, CANCELADA, EXPIRADA }

    // AtomicLong: muitas threads criam reservas ao mesmo tempo e cada uma precisa de um id único
    // (incrementAndGet é atômico, sem trava).
    private static final AtomicLong PROXIMO_ID = new AtomicLong();

    private final long id;
    private final int sessao;
    private final List<Integer> assentos;

    // Só muda com as travas dos assentos da reserva; volatile porque é lido sem trava (auditoria, testes).
    private volatile Estado estado = Estado.ATIVA;

    // Tarefa agendada que vai expirar esta reserva. volatile: é escrita por quem reservou
    // e lida por quem confirma ou cancela (outra thread).
    private volatile ScheduledFuture<?> expiracao;

    public Reserva(int sessao, List<Integer> assentos) {
        this.id = PROXIMO_ID.incrementAndGet();
        this.sessao = sessao;
        this.assentos = List.copyOf(assentos);
    }

    public long id() {
        return id;
    }

    public int sessao() {
        return sessao;
    }

    public List<Integer> assentos() {
        return assentos;
    }

    public Estado estado() {
        return estado;
    }

    public void mudar(Estado novoEstado) {
        this.estado = novoEstado;
    }

    public void definirExpiracao(ScheduledFuture<?> expiracao) {
        this.expiracao = expiracao;
    }

    /** Desiste da expiração agendada. cancel(false): se ela já começou a rodar, deixa terminar. */
    public void cancelarExpiracao() {
        ScheduledFuture<?> f = expiracao;
        if (f != null) {
            f.cancel(false);
        }
    }
}

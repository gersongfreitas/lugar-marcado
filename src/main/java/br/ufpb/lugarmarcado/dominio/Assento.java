package br.ufpb.lugarmarcado.dominio;

import java.util.concurrent.locks.ReentrantLock;

/**
 * Um assento de uma sessão. Toda mudança de estado acontece com a trava deste assento.
 */
public class Assento {

    private final int numero;

    // Uma trava por assento: pedidos de assentos diferentes nunca disputam a mesma trava.
    // ReentrantLock e não synchronized: no Java 21, synchronized fixa (pin) a thread virtual no carrier.
    private final ReentrantLock trava = new ReentrantLock();

    // volatile: só é escrito com a trava, mas mapa, auditoria e painel leem sem travar
    // e precisam enxergar o valor mais recente.
    private volatile EstadoAssento estado = EstadoAssento.LIVRE;
    private volatile long idReserva; // 0 = sem dono

    public Assento(int numero) {
        this.numero = numero;
    }

    public int numero() {
        return numero;
    }

    public ReentrantLock trava() {
        return trava;
    }

    public EstadoAssento estado() {
        return estado;
    }

    public long idReserva() {
        return idReserva;
    }

    /** Muda estado e dono. Quem chama precisa segurar a trava (exceto no modo SEM_SINCRONIZACAO). */
    public void mudar(EstadoAssento novoEstado, long novoIdReserva) {
        this.estado = novoEstado;
        this.idReserva = novoIdReserva;
    }
}

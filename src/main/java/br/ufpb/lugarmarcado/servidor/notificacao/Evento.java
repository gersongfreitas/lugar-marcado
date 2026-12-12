package br.ufpb.lugarmarcado.servidor.notificacao;

import br.ufpb.lugarmarcado.dominio.EstadoAssento;

/** Mudança de estado de um assento, enviada por UDP aos clientes inscritos. */
public record Evento(int sessao, int numero, EstadoAssento estado) {

    /** "Pílula de veneno": ao tirar este evento da fila, a thread do notificador termina. */
    static final Evento FIM = new Evento(0, 0, null);

    public String texto() {
        return "ASSENTO " + sessao + " " + numero + " " + estado;
    }
}

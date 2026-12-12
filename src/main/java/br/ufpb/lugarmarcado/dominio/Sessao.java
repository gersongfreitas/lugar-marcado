package br.ufpb.lugarmarcado.dominio;

import java.util.List;
import java.util.stream.IntStream;

/** Uma sessão com assentos numerados de 1 a N. A lista é fixa: pode ser lida por várias threads sem trava. */
public class Sessao {

    private final int id;
    private final String nome;
    private final List<Assento> assentos;

    public Sessao(int id, String nome, int quantidadeAssentos) {
        this.id = id;
        this.nome = nome;
        this.assentos = IntStream.rangeClosed(1, quantidadeAssentos).mapToObj(Assento::new).toList();
    }

    public int id() {
        return id;
    }

    public String nome() {
        return nome;
    }

    public List<Assento> assentos() {
        return assentos;
    }

    public Assento assento(int numero) {
        if (numero < 1 || numero > assentos.size()) {
            throw new IllegalArgumentException("assento inexistente: " + numero);
        }
        return assentos.get(numero - 1);
    }
}

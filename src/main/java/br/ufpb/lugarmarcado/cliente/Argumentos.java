package br.ufpb.lugarmarcado.cliente;

import java.util.HashMap;
import java.util.Map;

/** Lê parâmetros --chave=valor da linha de comando (clientes, robô e benchmark). */
public final class Argumentos {

    private Argumentos() {}

    public static Map<String, String> ler(String[] args) {
        Map<String, String> valores = new HashMap<>();
        for (String arg : args) {
            String[] partes = arg.split("=", 2);
            if (partes.length != 2 || !partes[0].startsWith("--")) {
                throw new IllegalArgumentException("parâmetro inválido: " + arg + " (use --chave=valor)");
            }
            valores.put(partes[0].substring(2), partes[1]);
        }
        return valores;
    }
}

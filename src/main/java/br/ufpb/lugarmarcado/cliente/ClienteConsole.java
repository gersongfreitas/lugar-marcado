package br.ufpb.lugarmarcado.cliente;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

/** Cliente de texto para usar o servidor à mão. Roda inteiro na thread main. */
public class ClienteConsole {

    static final int ASSENTOS_POR_FILEIRA = 20;

    /** Desenha o mapa em fileiras A, B, C... de 20 assentos: L livre, R reservado, V vendido. */
    static String grade(String estados) {
        StringBuilder sb = new StringBuilder("    ");
        for (int coluna = 1; coluna <= Math.min(ASSENTOS_POR_FILEIRA, estados.length()); coluna++) {
            sb.append(String.format("%3d", coluna));
        }
        for (int i = 0; i < estados.length(); i++) {
            if (i % ASSENTOS_POR_FILEIRA == 0) {
                char fileira = (char) ('A' + i / ASSENTOS_POR_FILEIRA);
                sb.append('\n').append(String.format("%-4s", fileira));
            }
            sb.append("  ").append(estados.charAt(i));
        }
        return sb.append('\n').toString();
    }

    public static void main(String[] args) throws IOException {
        Map<String, String> a = Argumentos.ler(args);
        String host = a.getOrDefault("host", "localhost");
        int porta = Integer.parseInt(a.getOrDefault("porta", "5000"));

        try (ConexaoServidor conexao = new ConexaoServidor(host, porta);
             Scanner teclado = new Scanner(System.in)) {
            System.out.println("Conectado a " + host + ":" + porta);
            while (true) {
                System.out.println("""

                        1) Listar sessões   2) Ver mapa     3) Reservar
                        4) Confirmar        5) Cancelar     6) Esperar na fila
                        0) Sair""");
                String opcao = perguntar(teclado, "Opção");
                try {
                    switch (opcao) {
                        case "1" -> System.out.println(conexao.listar());
                        case "2" -> {
                            int sessao = Integer.parseInt(perguntar(teclado, "Sessão"));
                            System.out.print(grade(conexao.mapa(sessao)));
                            System.out.println("Assento = posição na fileira; ex.: B3 = assento " + (ASSENTOS_POR_FILEIRA + 3));
                        }
                        case "3" -> {
                            int sessao = Integer.parseInt(perguntar(teclado, "Sessão"));
                            List<Integer> assentos = Arrays.stream(perguntar(teclado, "Assentos (ex.: 5,6)").split(","))
                                    .map(String::trim).map(Integer::valueOf).toList();
                            System.out.println(conexao.reservar(sessao, assentos));
                        }
                        case "4" -> System.out.println(conexao.confirmar(Long.parseLong(perguntar(teclado, "Id da reserva"))));
                        case "5" -> System.out.println(conexao.cancelar(Long.parseLong(perguntar(teclado, "Id da reserva"))));
                        case "6" -> {
                            int sessao = Integer.parseInt(perguntar(teclado, "Sessão"));
                            System.out.println("Na fila... (até 60 s)");
                            System.out.println(conexao.esperar(sessao));
                        }
                        case "0" -> {
                            conexao.sair();
                            return;
                        }
                        default -> System.out.println("Opção inválida.");
                    }
                } catch (NumberFormatException e) {
                    System.out.println("Número inválido: " + e.getMessage());
                } catch (IllegalArgumentException e) {
                    System.out.println(e.getMessage()); // ERRO do servidor: a conexão continua valendo
                }
            }
        }
    }

    private static String perguntar(Scanner teclado, String rotulo) {
        System.out.print(rotulo + ": ");
        return teclado.nextLine().trim();
    }
}

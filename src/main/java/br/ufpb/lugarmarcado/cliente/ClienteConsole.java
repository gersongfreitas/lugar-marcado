package br.ufpb.lugarmarcado.cliente;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

/**
 * Este cliente permite ao usuário interagir com o servidor através do terminal.
 * Utilizamos o teclado para escolher as operações e enviamos os pedidos por TCP.
 * As operações são executadas de forma sequencial na thread principal (main):
 * o cliente espera a resposta de um pedido antes de executar o próximo.
 * Mesmo assim, vários clientes podem acessar o servidor ao mesmo tempo.
 */
public class ClienteConsole {

    static final int ASSENTOS_POR_FILEIRA = 20;

    /**
     * Este método organiza os assentos em fileiras de até 20 lugares
     * e mostra o estado de cada assento no terminal.
     * L significa livre, R significa reservado e V significa vendido.
     */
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

    // Aqui lemos os argumentos para obter o endereço e a porta do servidor. Se o usuário não
    // informar esses valores, utilizamos localhost e a porta 5000.
    public static void main(String[] args) throws IOException {
        Map<String, String> a = Argumentos.ler(args);
        String host = a.getOrDefault("host", "localhost");
        int porta = Integer.parseInt(a.getOrDefault("porta", "5000"));

        // Utilizamos a classe ConexaoServidor para estabelecer a comunicação com o servidor e o
        // Scanner para receber as informações digitadas pelo usuário.
        try (ConexaoServidor conexao = new ConexaoServidor(host, porta);
             Scanner teclado = new Scanner(System.in)) {
            System.out.println("Conectado a " + host + ":" + porta);
            // O while mantém o menu funcionando até que o usuário escolha sair do programa.
            while (true) {
                System.out.println("""

                        1) Listar sessões   2) Ver mapa     3) Reservar
                        4) Confirmar        5) Cancelar     6) Esperar na fila
                        0) Sair""");
                String opcao = perguntar(teclado, "Opção");
                try {
                    // O switch permite executar a operação escolhida pelo usuário, como
                    // consultar, reservar, confirmar ou cancelar assentos.
                    switch (opcao) {
                        case "1" -> System.out.println(conexao.listar());
                        case "2" -> {
                            int sessao = Integer.parseInt(perguntar(teclado, "Sessão"));
                            System.out.print(grade(conexao.mapa(sessao)));
                            System.out.println("Assento = posição na fileira; ex.: B3 = assento " + (ASSENTOS_POR_FILEIRA + 3));
                        }
                        // Quando o usuário escolhe a opção 3, o sistema pede o número da sessão
                        // e os números dos assentos.
                        case "3" -> {
                            int sessao = Integer.parseInt(perguntar(teclado, "Sessão"));
                            // Transformamos os números separados por vírgulas em uma lista de
                            // assentos.
                            List<Integer> assentos = Arrays.stream(perguntar(teclado, "Assentos (ex.: 5,6)").split(","))
                                    .map(String::trim).map(Integer::valueOf).toList();
                            // Depois, enviamos a solicitação de reserva ao servidor e mostramos
                            // a resposta no terminal. A thread principal precisa esperar essa
                            // resposta antes de voltar ao menu.
                            System.out.println(conexao.reservar(sessao, assentos));
                        }
                        case "4" -> System.out.println(conexao.confirmar(Long.parseLong(perguntar(teclado, "Id da reserva"))));
                        case "5" -> System.out.println(conexao.cancelar(Long.parseLong(perguntar(teclado, "Id da reserva"))));
                        // Quando o usuário entra na fila de espera, a thread principal aguarda a
                        // resposta do servidor por até 60 segundos, por padrão.
                        case "6" -> {
                            int sessao = Integer.parseInt(perguntar(teclado, "Sessão"));
                            System.out.println("Na fila... (até 60 s)");
                            System.out.println(conexao.esperar(sessao));
                        }
                        // Quando o usuário escolhe sair, encerramos a conexão e terminamos o
                        // programa.
                        case "0" -> {
                            conexao.sair();
                            return;
                        }
                        default -> System.out.println("Opção inválida.");
                    }
                } catch (NumberFormatException e) {
                    System.out.println("Número inválido: " + e.getMessage());
                } catch (IllegalArgumentException e) {
                    System.out.println(e.getMessage()); // O servidor recusou o pedido, mas a conexão permanece aberta.
                }
            }
        }
    }

    // Este método mostra uma pergunta no terminal e retorna a informação digitada pelo usuário.
    private static String perguntar(Scanner teclado, String rotulo) {
        System.out.print(rotulo + ": ");
        return teclado.nextLine().trim();
    }
}

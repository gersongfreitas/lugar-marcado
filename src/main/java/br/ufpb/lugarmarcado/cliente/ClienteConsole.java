package br.ufpb.lugarmarcado.cliente;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

/** Cliente de texto para usar o servidor à mão. Roda inteiro na thread main. */
// APRESENTAÇÃO 2 — CLIENTE CONSOLE
// FALA: Este cliente usa o terminal. Ele funciona de forma sequencial, na thread principal.
// Vários clientes podem estar conectados ao servidor ao mesmo tempo.
public class ClienteConsole {

    static final int ASSENTOS_POR_FILEIRA = 20;

    /** Desenha o mapa em fileiras A, B, C... de 20 assentos: L livre, R reservado, V vendido. */
    // Método auxiliar: organiza o mapa em fileiras de até 20 assentos.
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

    // APRESENTAÇÃO 2.1 — INÍCIO E CONEXÃO
    // FALA: Pegamos o endereço e a porta do servidor. Por padrão, usamos localhost e 5000.
    public static void main(String[] args) throws IOException {
        Map<String, String> a = Argumentos.ler(args);
        String host = a.getOrDefault("host", "localhost");
        int porta = Integer.parseInt(a.getOrDefault("porta", "5000"));

        // FALA: Criamos a conexão TCP e usamos Scanner para ler o teclado.
        // O try com recursos fecha automaticamente a conexão e o Scanner ao terminar.
        try (ConexaoServidor conexao = new ConexaoServidor(host, porta);
             Scanner teclado = new Scanner(System.in)) {
            System.out.println("Conectado a " + host + ":" + porta);
            // APRESENTAÇÃO 2.2 — MENU
            // FALA: O while mantém o menu aberto e o switch executa a opção escolhida.
            while (true) {
                System.out.println("""

                        1) Listar sessões   2) Ver mapa     3) Reservar
                        4) Confirmar        5) Cancelar     6) Esperar na fila
                        0) Sair""");
                String opcao = perguntar(teclado, "Opção");
                try {
                    // Cada opção chama um método da classe ConexaoServidor.
                    switch (opcao) {
                        case "1" -> System.out.println(conexao.listar());
                        case "2" -> {
                            int sessao = Integer.parseInt(perguntar(teclado, "Sessão"));
                            System.out.print(grade(conexao.mapa(sessao)));
                            System.out.println("Assento = posição na fileira; ex.: B3 = assento " + (ASSENTOS_POR_FILEIRA + 3));
                        }
                        // APRESENTAÇÃO 2.3 — EXEMPLO DE RESERVA
                        // FALA: Quando o usuário escolhe 3, pedimos a sessão e os assentos.
                        // Transformamos os valores digitados em uma lista de números.
                        case "3" -> {
                            int sessao = Integer.parseInt(perguntar(teclado, "Sessão"));
                            List<Integer> assentos = Arrays.stream(perguntar(teclado, "Assentos (ex.: 5,6)").split(","))
                                    .map(String::trim).map(Integer::valueOf).toList();
                            // FALA: Enviamos o pedido ao servidor e mostramos a resposta no terminal.
                            // A thread principal espera a resposta antes de voltar ao menu.
                            System.out.println(conexao.reservar(sessao, assentos));
                        }
                        case "4" -> System.out.println(conexao.confirmar(Long.parseLong(perguntar(teclado, "Id da reserva"))));
                        case "5" -> System.out.println(conexao.cancelar(Long.parseLong(perguntar(teclado, "Id da reserva"))));
                        // A espera na fila também bloqueia o console até a resposta do servidor.
                        // No Swing, veremos como evitamos bloquear a interface.
                        case "6" -> {
                            int sessao = Integer.parseInt(perguntar(teclado, "Sessão"));
                            System.out.println("Na fila... (até 60 s)");
                            System.out.println(conexao.esperar(sessao));
                        }
                        // Fecha a conexão e termina o programa.
                        case "0" -> {
                            conexao.sair();
                            return;
                        }
                        default -> System.out.println("Opção inválida.");
                    }
                // Se o usuário digitar um número inválido, o menu continua funcionando.
                } catch (NumberFormatException e) {
                    System.out.println("Número inválido: " + e.getMessage());
                } catch (IllegalArgumentException e) {
                    System.out.println(e.getMessage()); // ERRO do servidor: a conexão continua valendo
                }
            }
        }
    }

    // Mostra uma pergunta e lê a linha digitada pelo usuário.
    // PRÓXIMO ARQUIVO: ClienteSwing.java.
    private static String perguntar(Scanner teclado, String rotulo) {
        System.out.print(rotulo + ": ");
        return teclado.nextLine().trim();
    }
}

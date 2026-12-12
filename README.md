# Lugar Marcado

Sistema de **reserva de assentos concorrente e distribuído** em Java, feito para a disciplina
Programação Concorrente e Distribuída (UFPB, 2026.2).

Muitos clientes disputam os mesmos assentos ao mesmo tempo, pela rede, e o servidor **nunca vende um
assento duas vezes**. O projeto usa só a biblioteca padrão: threads, `java.util.concurrent`, sockets
TCP e UDP.

## Requisitos

- Java 21 ou superior
- Maven 3.9 ou superior

## Compilar e testar

```bash
mvn -q test                      # todos os testes (unidade, concorrência e integração)
mvn -q package -DskipTests       # compila para target/classes
```

## Rodar

```bash
# servidor (Ctrl+C encerra de forma graciosa)
java -cp target/classes br.ufpb.lugarmarcado.servidor.rede.ServidorReservas --modelo=virtual --porta=5000

# cliente de console
java -cp target/classes br.ufpb.lugarmarcado.cliente.ClienteConsole --host=localhost --porta=5000

# cliente gráfico (abra várias janelas para ver o mapa mudar em tempo real);
# --ttl deve ser o mesmo do servidor, para a contagem regressiva bater com a expiração
java -cp target/classes br.ufpb.lugarmarcado.cliente.ClienteSwing --host=localhost --porta=5000 --sessao=1 --ttl=60

# robô de carga: --cenario=normal | double-booking | deadlock
java -cp target/classes br.ufpb.lugarmarcado.carga.RoboCarga --porta=5000 --clientes=500 --cenario=double-booking

# benchmark dos 4 modelos (gera resultados/benchmark.csv)
java -cp target/classes br.ufpb.lugarmarcado.carga.Benchmark --clientes=10,100,1000,5000
```

Parâmetros do servidor:

| Parâmetro | Valores | Padrão |
| --- | --- | --- |
| `--modelo` | `iterativo`, `thread`, `pool`, `virtual` | `virtual` |
| `--modo` | `seguro`, `sem-sync`, `ordem-livre` | `seguro` |
| `--porta` | porta TCP (0 = qualquer livre) | `5000` |
| `--ttl` | segundos até uma reserva não confirmada expirar | `60` |
| `--pool` | threads do modelo `pool` | `16` |
| `--atraso-pagamento` | ms de espera simulada no `CONFIRMAR` | `0` |

Os modos `sem-sync` e `ordem-livre` existem **só para a demonstração**: o primeiro provoca double
booking e o segundo provoca deadlock.

> No terminal do Windows, se os acentos aparecerem trocados, rode `chcp 65001` antes ou acrescente
> `-Dstdout.encoding=UTF-8` ao comando `java`.

## Arquitetura

```
 ClienteConsole / ClienteSwing / RoboCarga
        │  TCP (writeUTF/readUTF)          ▲ UDP "ASSENTO s n ESTADO"
        ▼                                  │
 ┌──────────────────────── ServidorReservas ─────────────────────────┐
 │ lugar-aceitador: accept() no socket de acesso                     │
 │        │ socket de conexão                                        │
 │        ▼                                                          │
 │ EstrategiaAtendimento ── iterativo | thread | pool | virtual      │
 │        │ executa                                                  │
 │        ▼                                                          │
 │ Atendente (1 por conexão) ──► Protocolo.processarLinha            │
 │                                     │                             │
 │                                     ▼                             │
 │                          GerenciadorAssentos                      │
 │        1 ReentrantLock por assento, travas em ordem crescente     │
 │          │            │                 │                         │
 │          ▼            ▼                 ▼ offer (sem I/O)         │
 │   FilaEspera   AgendadorExpiracao   BlockingQueue<Evento>         │
 │   (FIFO)       (lugar-expiracao)         │ take                   │
 │                                          ▼                        │
 │   Painel (lugar-painel, 1 s)       NotificadorUdp (lugar-notificador)
 └───────────────────────────────────────────────────────────────────┘
```

| Pacote | Responsabilidade |
| --- | --- |
| `dominio` | `Assento`, `EstadoAssento`, `Sessao`, `Reserva` |
| `servidor` | `GerenciadorAssentos` (núcleo concorrente), `FilaEspera`, `AgendadorExpiracao`, `Painel`, `Config` |
| `servidor.rede` | `ServidorReservas`, `Protocolo`, `Atendente`, `EstrategiaAtendimento` e as 4 implementações |
| `servidor.notificacao` | `NotificadorUdp`, `Evento` |
| `cliente` | `ConexaoServidor`, `OuvinteUdp`, `ClienteConsole`, `ClienteSwing` |
| `carga` | `ClienteSimulado`, `RoboCarga`, `Benchmark`, `Resultado` |

### Garantias de concorrência

1. **Uma trava por assento** (`ReentrantLock`): "está livre?" e "marcar como reservado" acontecem na
   mesma região crítica, então não existe double booking.
2. **Travas sempre em ordem crescente** de número de assento: não há espera circular, então não há deadlock.
3. **Nada de rede segurando trava**: quem muda um assento só enfileira o evento; a thread do
   `NotificadorUdp` envia os datagramas (produtor-consumidor).
4. **Fila de espera FIFO**: o assento liberado vai para quem chegou primeiro, sem starvation.
5. Contadores com `LongAdder`, mapas com `ConcurrentHashMap`.

## Protocolo TCP

Uma requisição gera uma resposta (`DataOutputStream.writeUTF` / `DataInputStream.readUTF`).

| Requisição | Resposta |
| --- | --- |
| `LISTAR` | `SESSOES <id>:<nome>:<livres>;...` |
| `MAPA <sessao>` | `MAPA <sessao> <L/R/V de cada assento>` |
| `RESERVAR <sessao> <n1,n2,...>` | `OK <idReserva>` ou `FALHA <assentos ocupados>` |
| `CONFIRMAR <idReserva>` | `VENDIDO` ou `EXPIRADA` |
| `CANCELAR <idReserva>` | `CANCELADA` ou `INEXISTENTE` |
| `ESPERAR <sessao> [segundos]` | `OK <idReserva> <assento>` ou `TIMEOUT` (padrão: 60 s) |
| `INSCREVER <portaUdp>` | `INSCRITO` |
| `AUDITAR <sessao>` | `AUDITORIA vendidos=<n> duplicados=<n>` |
| `SAIR` | `TCHAU` |
| outra coisa | `ERRO <motivo>` |

Notificação UDP aos inscritos: `ASSENTO <sessao> <numero> <LIVRE|RESERVADO|VENDIDO>`.

## Documentação

- [docs/analise.md](docs/analise.md): resultados do benchmark e análise.
- [docs/roteiro-demo.md](docs/roteiro-demo.md): roteiro da apresentação ao vivo.

## Licença

[MIT](LICENSE).

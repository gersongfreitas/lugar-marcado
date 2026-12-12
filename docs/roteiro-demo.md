# Roteiro da demonstração

Passo a passo da apresentação ao vivo. Antes de começar:

```bash
mvn -q package -DskipTests
```

Abra quatro terminais na pasta do projeto. Nos comandos abaixo, `CP=target/classes`
(no PowerShell, use o caminho direto: `-cp target/classes`). No Windows, rode `chcp 65001` em cada
terminal para os acentos saírem certos.

---

## 1. Double booking ao vivo (o problema)

**Terminal 1:** servidor sem sincronização.

```bash
java -cp target/classes br.ufpb.lugarmarcado.servidor.rede.ServidorReservas --modo=sem-sync --porta=5000
```

**Terminal 2:** 500 clientes compram o mesmo assento 7 ao mesmo tempo.

```bash
java -cp target/classes br.ufpb.lugarmarcado.carga.RoboCarga --porta=5000 --cenario=double-booking
```

**O que mostrar:** "Compras confirmadas" bem maior que 1 e `AUDITORIA ... duplicados=1`.
O mesmo assento foi vendido para centenas de pessoas.

**O que explicar:** sem trava, várias threads veem o assento LIVRE ao mesmo tempo, antes de qualquer
uma marcar RESERVADO. O `Thread.sleep(1)` entre verificar e marcar só alarga essa janela.

## 2. Correção

Encerre o servidor (Ctrl+C) e suba de novo no modo seguro:

```bash
java -cp target/classes br.ufpb.lugarmarcado.servidor.rede.ServidorReservas --modo=seguro --porta=5000
```

Rode o mesmo robô. **Resultado:** 1 compra confirmada e `duplicados=0`.

**O que explicar:** verificar e marcar ficam na mesma região crítica, protegida pela `ReentrantLock`
do assento (`GerenciadorAssentos.reservarComTravas`). O painel mostra `conflitos evitados=499`.

## 3. Deadlock ao vivo

Servidor com travas na ordem pedida pelo cliente:

```bash
java -cp target/classes br.ufpb.lugarmarcado.servidor.rede.ServidorReservas --modo=ordem-livre --porta=5000
```

Robô com pares cruzados (metade pede 5,6 e metade pede 6,5):

```bash
java -cp target/classes br.ufpb.lugarmarcado.carga.RoboCarga --porta=5000 --cenario=deadlock --clientes=20 --limite=10
```

**O que mostrar:** o robô termina com "sem resposta: 20", e o painel do servidor acusa
`POSSÍVEL DEADLOCK: 20 reservas presas há mais de 5 s`.

**O que explicar:** A trava 5 e espera a 6; B trava 6 e espera a 5. É a espera circular, uma das
quatro condições de Coffman. Repita no modo seguro: o mesmo cenário termina na hora, porque todos
travam em ordem crescente e a espera circular deixa de existir.

## 4. Tempo real

Servidor seguro rodando. Abra três janelas lado a lado:

```bash
java -cp target/classes br.ufpb.lugarmarcado.cliente.ClienteSwing --porta=5000 --sessao=1
```

Selecione assentos numa janela e clique em Reservar: nas outras duas, os assentos ficam laranja (R)
na hora. Confirme: ficam vermelhos (V).

**O que explicar:** o servidor não escreve no socket segurando trava. Quem muda o assento só faz
`offer` numa `BlockingQueue`; a thread do `NotificadorUdp` envia os datagramas (produtor-consumidor).
No cliente, o `OuvinteUdp` recebe numa thread daemon e repassa para a tela com
`SwingUtilities.invokeLater`, porque só a Event Dispatch Thread pode mexer na interface.

## 5. Expiração e fila

Suba o servidor com prazo curto:

```bash
java -cp target/classes br.ufpb.lugarmarcado.servidor.rede.ServidorReservas --porta=5000 --ttl=15
```

1. No console, esgote a sessão 2 com uma única reserva de todos os assentos e **não** confirme:
   opção 3, sessão 2, e cole a lista `1,2,...,200` (gere com `seq -s, 1 200` no bash ou
   `(1..200) -join ','` no PowerShell).
2. Abra uma janela Swing na sessão 2 (`--sessao=2`): está tudo laranja. Clique em "Entrar na fila".
3. Ao fim dos 15 s, a reserva do console expira: o assento 1 vai direto para a janela (aparece como
   SEU, com a contagem regressiva para confirmar), e os outros 199 voltam a LIVRE.

**O que explicar:** o `AgendadorExpiracao` (`ScheduledExecutorService`) agenda a expiração ao reservar;
confirmar ou cancelar chama `cancel(false)` no `ScheduledFuture`. A liberação acontece dentro da
região crítica e entrega o assento ao primeiro da `FilaEspera` (FIFO): ninguém fura a fila, ninguém
sofre starvation.

## 6. Benchmark

Mostre a tabela de [analise.md](analise.md) e explique as comparações: iterativo × concorrente,
pool fixo × threads virtuais, e o efeito do atraso de pagamento.

## 7. Encerramento gracioso

Com o servidor rodando e clientes conectados (janelas Swing abertas e o robô no meio de uma carga),
aperte Ctrl+C no servidor.

**O que mostrar:** "Encerrando..." e "Servidor encerrado. Vendas confirmadas: N" em poucos segundos.

**O que explicar:** o shutdown hook fecha o socket de acesso (o `accept()` sai com exceção), fecha os
sockets de conexão (quem estava em `readUTF` sai), chama `shutdown()`/`awaitTermination()` nos
executors e `interrupt()` nas threads de conexão, e por último manda a "pílula de veneno" para o
notificador. Nenhuma venda confirmada se perde, porque ela já está registrada no gerenciador.

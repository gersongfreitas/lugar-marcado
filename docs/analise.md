# Análise do benchmark

Todos os números abaixo vêm de [resultados/benchmark.csv](../resultados/benchmark.csv) (atraso de
pagamento de 50 ms) e [resultados/benchmark-sem-atraso.csv](../resultados/benchmark-sem-atraso.csv)
(sem atraso). Para reproduzir:

```bash
java -cp target/classes br.ufpb.lugarmarcado.carga.Benchmark --clientes=10,100,1000,5000
java -cp target/classes br.ufpb.lugarmarcado.carga.Benchmark --clientes=10,100,1000,5000 \
     --atraso-pagamento=0 --saida=resultados/benchmark-sem-atraso.csv
```

## Como foi medido

- **Máquina:** Intel Core i5-12450H (8 núcleos, 12 threads), 15,8 GB de RAM, Windows 11, Java 27
  (código compilado para Java 21).
- **Cenário:** sessão de 200 assentos. Cada cliente simulado conecta, pede 1 ou 2 assentos aleatórios
  (`RESERVAR`), confirma se conseguiu (`CONFIRMAR`) e sai. Todos largam juntos (`CountDownLatch`).
- **Servidor e robô na mesma JVM**, com servidor novo a cada rodada. Cada linha é a média de 3 rodadas.
- **Pool fixo** com 16 threads (padrão de `--pool`).

| Coluna | Significado |
| --- | --- |
| tempo (ms) | da largada até o último cliente terminar |
| vazão (req/s) | pedidos `RESERVAR` + `CONFIRMAR` respondidos por segundo |
| lat. média / p95 (ms) | tempo de resposta de cada pedido, sem contar a conexão |
| sucessos | clientes que compraram (reserva confirmada) |
| falhas | clientes que não compraram: assento já ocupado ou conexão recusada após 10 tentativas |
| dupl. | assentos com mais de um dono (`AUDITAR`) |

## Resultados

### Com atraso de pagamento de 50 ms

| modelo | clientes | tempo (ms) | vazão (req/s) | lat. média (ms) | lat. p95 (ms) | sucessos | falhas | dupl. |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| iterativo | 10 | 554,4 | 36,2 | 150,30 | 453,18 | 10,0 | 0,0 | 0 |
| iterativo | 100 | 3.278,9 | 49,3 | 1.187,17 | 3.056,97 | 61,7 | 38,3 | 0 |
| iterativo | 1.000 | 8.245,6 | 139,8 | 5.551,30 | 8.303,86 | 151,7 | 848,3 | 0 |
| iterativo | 5.000 | 10.904,5 | 107,9 | 7.698,40 | 12.788,93 | 151,3 | 4.848,7 | 0 |
| thread | 10 | 61,1 | 323,7 | 27,22 | 52,06 | 9,7 | 0,3 | 0 |
| thread | 100 | 95,9 | 1.711,8 | 32,68 | 52,08 | 63,7 | 36,3 | 0 |
| thread | 1.000 | 270,4 | 4.254,5 | 88,95 | 143,44 | 149,0 | 851,0 | 0 |
| thread | 5.000 | 3.089,9 | 1.687,6 | 385,24 | 861,22 | 154,0 | 4.846,0 | 0 |
| pool | 10 | 59,9 | 329,1 | 27,36 | 53,36 | 9,7 | 0,3 | 0 |
| pool | 100 | 257,3 | 645,8 | 84,19 | 167,52 | 65,3 | 34,7 | 0 |
| pool | 1.000 | 571,2 | 2.018,3 | 309,86 | 466,25 | 151,7 | 848,3 | 0 |
| pool | 5.000 | 3.472,6 | 1.491,9 | 686,95 | 1.523,83 | 156,3 | 4.843,7 | 0 |
| virtual | 10 | 60,1 | 321,8 | 26,52 | 54,63 | 9,3 | 0,7 | 0 |
| virtual | 100 | 99,8 | 1.657,3 | 32,26 | 53,63 | 65,3 | 34,7 | 0 |
| virtual | 1.000 | 197,8 | 5.814,8 | 48,88 | 73,94 | 145,7 | 854,3 | 0 |
| virtual | 5.000 | 3.467,8 | 1.507,5 | 557,22 | 1.519,25 | 154,0 | 4.846,0 | 0 |

### Sem atraso de pagamento

| modelo | clientes | tempo (ms) | vazão (req/s) | lat. média (ms) | lat. p95 (ms) | sucessos | falhas | dupl. |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| iterativo | 10 | 34,7 | 924,4 | 7,84 | 34,53 | 9,7 | 0,3 | 0 |
| iterativo | 100 | 64,8 | 2.581,4 | 19,56 | 50,03 | 64,7 | 35,3 | 0 |
| iterativo | 1.000 | 396,1 | 3.085,3 | 170,70 | 366,39 | 150,0 | 850,0 | 0 |
| iterativo | 5.000 | 6.903,3 | 547,5 | 1.536,24 | 5.926,06 | 159,7 | 4.840,3 | 0 |
| thread | 10 | 8,4 | 2.668,1 | 1,86 | 5,88 | 10,0 | 0,0 | 0 |
| thread | 100 | 23,2 | 7.189,5 | 6,28 | 14,79 | 65,3 | 34,7 | 0 |
| thread | 1.000 | 259,6 | 4.450,2 | 105,91 | 156,65 | 150,3 | 849,7 | 0 |
| thread | 5.000 | 5.291,6 | 950,3 | 753,48 | 1.669,12 | 156,0 | 4.844,0 | 0 |
| pool | 10 | 10,3 | 1.973,5 | 2,30 | 6,58 | 9,3 | 0,7 | 0 |
| pool | 100 | 25,4 | 6.508,6 | 6,66 | 13,13 | 64,7 | 35,3 | 0 |
| pool | 1.000 | 249,1 | 4.680,7 | 100,13 | 153,18 | 148,7 | 851,3 | 0 |
| pool | 5.000 | 4.130,6 | 1.253,9 | 771,75 | 1.833,81 | 156,0 | 4.844,0 | 0 |
| virtual | 10 | 4,6 | 4.342,3 | 1,07 | 3,07 | 10,0 | 0,0 | 0 |
| virtual | 100 | 16,6 | 10.048,1 | 4,33 | 8,61 | 66,3 | 33,7 | 0 |
| virtual | 1.000 | 208,3 | 5.563,0 | 76,79 | 122,82 | 146,7 | 853,3 | 0 |
| virtual | 5.000 | 3.979,5 | 1.331,0 | 774,57 | 2.231,35 | 155,3 | 4.844,7 | 0 |

## Análise

### 1. Corretude: algum assento foi vendido duas vezes?

**O desempenho esperado foi observado? Sim.** As 32 linhas têm `duplicados=0`, em todos os modelos e
cargas, incluindo 5.000 clientes disputando 200 assentos. A trava por assento garante que "está livre?"
e "marcar" acontecem juntos. Os sucessos ficam perto de 150 com 1.000 ou 5.000 clientes, e não de 200,
porque quem pede 2 assentos só leva os dois (tudo ou nada): os pares deixam assentos soltos que
ninguém mais consegue completar. As falhas, nessa faixa, são quase todas de assento já ocupado: a
sessão simplesmente esgota.

### 2. Iterativo × concorrente

**Esperado:** o iterativo atende uma conexão por vez, então cada cliente espera todos os anteriores.
Os modelos concorrentes atendem as conexões em paralelo.

**O desempenho esperado foi observado? Sim, e com muita diferença quando há espera.** Com atraso de
50 ms e 1.000 clientes, o iterativo levou 8.245,6 ms, contra 270,4 ms (thread) e 197,8 ms (virtual):
cerca de 42 vezes mais que o virtual. A latência p95 foi de 8.303,86 ms contra 73,94 ms.

O tempo do iterativo é quase exatamente "número de vendas × 50 ms": 151,7 vendas × 50 ms ≈ 7,6 s
(medido: 8,2 s); com 10 clientes, 10 × 50 ms = 500 ms (medido: 554,4 ms). Enquanto um `CONFIRMAR`
dorme o pagamento, o servidor inteiro fica parado, e ninguém mais é atendido.

**Sem atraso, a diferença encolhe:** com 1.000 clientes, iterativo 396,1 ms contra 208,3 ms (virtual).
Cada pedido gasta pouquíssima CPU, então atender um por vez custa pouco. **A concorrência rende quando
o atendimento passa a maior parte do tempo esperando (I/O-bound), não calculando.**

### 3. Pool fixo × threads virtuais

**Esperado:** no pool de 16 threads, cada conexão ocupa uma thread do começo ao fim, inclusive
enquanto espera o pagamento. Só 16 clientes andam ao mesmo tempo; os outros esperam na fila do pool.
A thread virtual, quando bloqueia (`sleep`, `readUTF`), sai do carrier e libera a thread de plataforma
para outra conexão.

**O desempenho esperado foi observado? Sim.** Com atraso de 50 ms e 1.000 clientes, o pool levou
571,2 ms contra 197,8 ms do virtual (2,9 vezes mais), e a vazão foi de 2.018,3 contra 5.814,8 req/s.
A conta bate com o limite de 16 threads: 151,7 vendas × 50 ms ÷ 16 threads ≈ 474 ms (medido: 571,2 ms).
Com 100 clientes, o mesmo padrão: 257,3 ms (pool) contra 99,8 ms (virtual).

**Sem atraso, pool e virtual empatam praticamente** (1.000 clientes: 249,1 ms contra 208,3 ms): com
atendimento curto, 16 threads dão conta.

**Thread por conexão × virtual:** com atraso, ficaram próximos (1.000 clientes: 270,4 ms contra
197,8 ms), porque os dois têm uma thread por conexão. O virtual ganhou na latência p95 (73,94 contra
143,44 ms): criar 1.000 threads de plataforma custa mais que criar 1.000 threads virtuais.

### 4. Efeito do atraso de pagamento

**Esperado:** o atraso prejudica os modelos com poucas threads (iterativo: 1; pool: 16), porque cada
espera prende uma thread que outro cliente poderia usar. Nos modelos sem limite (thread e virtual), as
esperas acontecem em paralelo e quase não somam.

**O desempenho esperado foi observado? Sim.** Tempo com 1.000 clientes, com atraso ÷ sem atraso:

| modelo | com 50 ms | sem atraso | razão |
| --- | ---: | ---: | ---: |
| iterativo | 8.245,6 ms | 396,1 ms | 20,8× |
| pool | 571,2 ms | 249,1 ms | 2,3× |
| thread | 270,4 ms | 259,6 ms | 1,04× |
| virtual | 197,8 ms | 208,3 ms | 0,95× |

No iterativo o atraso multiplicou o tempo por 20; no virtual, não mudou nada.

**Observação não esperada:** com 1.000 clientes, a latência média do virtual foi **menor** com atraso
(48,88 ms) do que sem (76,79 ms). Hipótese, sem comprovação: sem atraso, todos os `CONFIRMAR` chegam
no mesmo instante e disputam a CPU (robô e servidor dividem a mesma máquina); com o atraso, eles se
espalham por 50 ms e a disputa diminui. Para confirmar, seria preciso rodar o robô em outra máquina.

Uma checagem que bate: com 10 clientes no virtual, a latência média com atraso (26,52 ms) é quase a
média entre um `RESERVAR` (≈ 1 ms) e um `CONFIRMAR` (≈ 1 + 50 ms), exatamente o que se espera.

### 5. 5.000 clientes: os modelos concorrentes empatam

**Esperado:** o virtual continuar escalando.

**O desempenho esperado foi observado? Não.** De 1.000 para 5.000 clientes, a vazão do virtual caiu
de 5.814,8 para 1.507,5 req/s, e os três modelos concorrentes terminaram na mesma faixa (3,1 s a 3,5 s
com atraso; 4,0 s a 5,3 s sem atraso), independentemente do modelo de threads.

**Explicação provável:** o gargalo deixou de ser o atendimento e passou a ser **abrir as conexões**.
Com 5.000 clientes conectando no mesmo instante, a fila de conexões pendentes do sistema operacional
(backlog de 1.000 pedido pelo servidor, possivelmente menor no Windows) enche, e as conexões recusadas
tentam de novo com espera crescente (10 ms, 20 ms, 40 ms... até 1 s). Esse tempo de espera é o mesmo
para qualquer modelo. A latência por pedido não inclui a conexão, mas o tempo total inclui. Para
confirmar, o próximo passo seria contar as reconexões no `ClienteSimulado`.

## Limitações

- Robô e servidor rodam na mesma JVM e na mesma máquina e disputam CPU; os números servem para
  **comparar** os modelos entre si, não como capacidade absoluta do servidor.
- A coluna "falhas" mistura assento ocupado e conexão recusada.
- O iterativo é medido primeiro, com a JIT ainda "fria", o que pode inflar um pouco as primeiras linhas.
- Só 3 repetições por linha; diferenças pequenas (como thread × virtual com 10 clientes) estão dentro
  da variação normal.

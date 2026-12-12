package br.ufpb.lugarmarcado.carga;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

class BenchmarkTest {

    @Test
    @Timeout(30)
    void medeEGravaOCsv(@TempDir Path pasta) throws Exception {
        Benchmark.Linha linha = Benchmark.medir("pool", 30, 2, 0);
        assertEquals(30, linha.sucessos() + linha.falhas());
        assertEquals(0, linha.duplicados());
        assertTrue(linha.vazaoReqS() > 0);
        assertTrue(linha.latenciaP95Ms() > 0);

        Path csv = pasta.resolve("sub/benchmark.csv");
        Benchmark.salvarCsv(List.of(linha), csv);
        List<String> linhas = Files.readAllLines(csv);
        assertEquals(Benchmark.CABECALHO, linhas.get(0));
        assertTrue(linhas.get(1).startsWith("pool,30,"));
    }
}

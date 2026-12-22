package br.com.anima.nuPrecin.cupom;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import static org.junit.jupiter.api.Assertions.*;

class CupomQrContractTest {
    // Mesmo corpus no frontend: evita que a câmera aceite um link rejeitado pelo backend.
    record Case(String label, String url, boolean valid) {}

    @TestFactory
    Stream<DynamicTest> formatosFiscaisEOrigensPermitidas() throws Exception {
        try (var input = getClass().getResourceAsStream("/qr-cupons-cases.json")) {
            Case[] cases = new ObjectMapper().readValue(input, Case[].class);
            return Stream.of(cases).map(c -> DynamicTest.dynamicTest(c.label(), () -> {
                if (c.valid()) {
                    var parsed = assertDoesNotThrow(() -> CupomUrl.parse(c.url()));
                    assertEquals("https", parsed.uri().getScheme());
                    assertTrue(parsed.estado().acceptsFetch(parsed.uri()));
                    if (parsed.estado().uf().equals("GO")) {
                        assertEquals("/nfeweb/sites/nfce/render/danfeNFCe", parsed.uri().getPath());
                        assertTrue(parsed.uri().getQuery().matches("chNFe=52[0-9]{42}"));
                    } else assertTrue(parsed.uri().getQuery().startsWith("p=" + parsed.chave()));
                } else assertThrows(CupomException.class, () -> CupomUrl.parse(c.url()));
            }));
        }
    }
}

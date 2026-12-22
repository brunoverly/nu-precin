package br.com.anima.nuPrecin.cupom;

import static org.junit.jupiter.api.Assertions.*;

import java.time.*;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.Test;

class CupomParserTest {
  static String key() {
    String prefix =
        "52"
            + LocalDate.now(ZoneId.of("America/Sao_Paulo"))
                .format(DateTimeFormatter.ofPattern("yyMM"))
            + "11222333000181"
            + "65001000000001100000001";
    int sum = 0, w = 2;
    for (int i = 42; i >= 0; i--) {
      sum += (prefix.charAt(i) - '0') * w;
      w = w == 9 ? 2 : w + 1;
    }
    int dv = 11 - sum % 11;
    return prefix + (dv >= 10 ? 0 : dv);
  }

  static String qr() {
    return "https://nfeweb.sefaz.go.gov.br/nfeweb/sites/nfce/danfeNFCe?p="
        + key()
        + "|2|1|1|"
        + "A".repeat(40);
  }

  static String html() {
    return """
<div class="emitente"><div id="u20">Mercado de teste</div><div class="endereco" data-logradouro="Rua Teste" data-numero="10" data-bairro="Centro" data-cidade="Goiânia" data-uf="GO">Rua Teste, 10, Centro, Goiânia, GO</div></div>
<p>CNPJ: 11.222.333/0001-81</p><p>Chave: %s</p><p>Emissão: %s</p><p>Protocolo de autorização: 152260000000001</p>
<table id="tabResult"><tr id="Item1"><td><span class="txtTit">Arroz teste</span><span class="RCod">Código: 123</span><span class="Rqtd">Qtde.: 2</span><span class="RUN">UN: UN</span><span class="RvlUnit">Vl. Unit.: 5,49</span><span class="valor">10,98</span></td></tr></table>
<p>CPF consumidor: 000.000.000-00</p><p>Nome consumidor: Dado que não deve ser salvo</p>
"""
        .formatted(
            key(),
            LocalDateTime.now(ZoneId.of("America/Sao_Paulo"))
                .minusSeconds(5)
                .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")));
  }

  @Test
  void validatesOfficialUrlWithoutFetchingArbitraryDestinations() {
    assertEquals(key(), CupomUrl.parse(qr()).chave());
    assertEquals("https", CupomUrl.parse(qr().replace("https:", "http:")).uri().getScheme());
    for (String url :
        new String[] {
          qr().replace("nfeweb.sefaz.go.gov.br", "127.0.0.1"),
          qr().replace("nfeweb.sefaz.go.gov.br", "nfeweb.sefaz.go.gov.br.evil.invalid"),
          qr() + "&redirect=http://localhost",
          qr() + "#fragment",
          qr().replace("|2|1|", "|2|2|"),
          qr().replace("|2|1|", "|3|1|")
        }) assertThrows(CupomException.class, () -> CupomUrl.parse(url));
  }

  @Test
  void rejectsInvalidKeyAndCnpj() {
    assertTrue(CupomUrl.validCnpj("11222333000181"));
    assertFalse(CupomUrl.validCnpj("00000000000000"));
    assertFalse(CupomUrl.validCnpj("11222333000180"));
    assertThrows(
        CupomException.class,
        () ->
            CupomUrl.parse(
                qr().replace(key(), key().substring(0, 43) + (key().endsWith("0") ? "1" : "0"))));
  }

  @Test
  void parsesOnlyIssuerAndItemsWithoutConsumerFields() {
    var data = new CupomParser().parse(html(), CupomUrl.parse(qr()));
    assertEquals("11222333000181", data.cnpj());
    assertEquals("123", data.itens().get(0).codigo());
    assertNull(data.itens().get(0).gtin());
    assertEquals(
        0, data.itens().get(0).valorUnitario().compareTo(new java.math.BigDecimal("5.49")));
    assertFalse(data.toString().contains("000.000.000-00"));
    assertFalse(data.toString().contains("Dado que"));
  }

  @Test
  void rejectsMissingDataCancelledAndDiscountedReceipts() {
    for (String source :
        new String[] {
          "Houve um erro na operação",
          html().replace("10,98", "9,00"),
          html() + "<p>Desconto R$ 1,00</p>",
          html() + "<p>NFC-e cancelada</p>",
          html().replace("data-cidade=\"Goiânia\"", "data-cidade=\"\""),
          html().replace("Protocolo de autorização:", "Informação:")
        })
      assertThrows(
          CupomException.class, () -> new CupomParser().parse(source, CupomUrl.parse(qr())));
  }

  @Test
  void acceptsJsonEnvelopeButNeverExecutesScripts() throws Exception {
    String body =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .writeValueAsString(
                java.util.Map.of("PARAMS", java.util.Map.of("DANFE_NFCE_HTML", html())));
    assertEquals(1, new CupomParser().parse(body, CupomUrl.parse(qr())).itens().size());
  }

  @Test
  void parsesLocalizedValuesWithoutTurningLabelPunctuationIntoDecimals() {
    assertEquals(new java.math.BigDecimal("2"), CupomParser.decimal("Qtde.: 2"));
    assertEquals(new java.math.BigDecimal("5.49"), CupomParser.decimal("Vl. Unit.: 5,49"));
    assertEquals(new java.math.BigDecimal("1234.56"), CupomParser.decimal("R$ 1.234,56"));
  }

  @Test
  void distinguishesLocalSkuFromGtin() {
    assertTrue(CupomParser.validGtin("7894900011517"));
    assertFalse(CupomParser.validGtin("123"));
    assertFalse(CupomParser.validGtin("00000000"));
    assertFalse(CupomParser.validGtin("7894900011518"));
  }
}

package br.com.anima.nuPrecin.cupom;

import static org.junit.jupiter.api.Assertions.*;

import java.time.*;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;

/** Fixtures sintéticas de contrato: não são uma homologação dos 27 portais reais. */
class CupomNacionalTest {
  static String key(CupomEstados.Estado state) {
    String prefix = state.codigo() + CupomParserTest.key().substring(2, 43);
    int sum = 0, weight = 2;
    for (int i = 42; i >= 0; i--) { sum += (prefix.charAt(i) - '0') * weight; weight = weight == 9 ? 2 : weight + 1; }
    int dv = 11 - sum % 11;
    return prefix + (dv >= 10 ? 0 : dv);
  }

  static String qr(CupomEstados.Estado state) {
    var origin = state.origens().get(0);
    return "https://" + origin.host() + origin.path() + "?p=" + key(state) + "|3|1";
  }

  static String html(CupomEstados.Estado state) {
    return CupomParserTest.html().replace(CupomParserTest.key(), key(state))
        .replace("data-uf=\"GO\"", "data-uf=\"" + state.uf() + "\"")
        .replace(", GO</div>", ", " + state.uf() + "</div>")
        .replaceAll("(Emissão: [^<]+)(</p>)", "$1-03:00$2");
  }

  static String xml(CupomEstados.Estado state) {
    return """
<nfeProc xmlns="http://www.portalfiscal.inf.br/nfe" versao="4.00"><NFe><infNFe Id="NFe%s" versao="4.00">
<ide><cUF>%s</cUF><mod>65</mod><tpAmb>1</tpAmb><dhEmi>%s</dhEmi></ide>
<emit><CNPJ>11222333000181</CNPJ><xNome>Mercado sintético</xNome><enderEmit><xLgr>Rua Teste</xLgr><nro>10</nro><xBairro>Centro</xBairro><xMun>Cidade Teste</xMun><UF>%s</UF><CEP>00000000</CEP></enderEmit></emit>
<det nItem="1"><prod><cProd>123</cProd><cEAN>7894900011517</cEAN><xProd>Arroz teste</xProd><uCom>UN</uCom><qCom>2.0000</qCom><vUnCom>5.4900000000</vUnCom><vProd>10.98</vProd></prod></det>
</infNFe></NFe><protNFe><infProt><chNFe>%s</chNFe><nProt>152260000000001</nProt><cStat>100</cStat></infProt></protNFe></nfeProc>
""".formatted(key(state), state.codigo(), OffsetDateTime.now(ZoneId.of("America/Sao_Paulo")).minusSeconds(5), state.uf(), key(state));
  }

  @TestFactory
  Stream<DynamicTest> parsesStandardDanfeForEveryState() {
    return CupomEstados.all().stream().map(state -> DynamicTest.dynamicTest("HTML sintético " + state.uf(), () -> {
      var data = new CupomParser().parse(html(state), CupomUrl.parse(qr(state)));
      assertEquals(state.uf(), data.estado()); assertEquals(key(state), data.chave());
      assertEquals(1, data.itens().size()); assertEquals("123", data.itens().get(0).codigo());
    }));
  }

  @TestFactory
  Stream<DynamicTest> parsesAuthorizedXmlForEveryState() {
    return CupomEstados.all().stream().map(state -> DynamicTest.dynamicTest("XML sintético " + state.uf(), () -> {
      var data = new CupomParser().parse(xml(state), CupomUrl.parse(qr(state)));
      assertEquals(state.uf(), data.estado()); assertEquals(key(state), data.chave());
      assertEquals("7894900011517", data.itens().get(0).gtin());
    }));
  }

  @Test
  void registryHasAllBrazilianStateCodes() {
    assertEquals(Set.of("11","12","13","14","15","16","17","21","22","23","24","25","26","27","28","29","31","32","33","35","41","42","43","50","51","52","53"),
        new HashSet<>(CupomEstados.all().stream().map(CupomEstados.Estado::codigo).toList()));
    assertEquals(27, CupomEstados.ufs().length);
  }

  @Test
  void parsesExplicitAddressWithComplementAndCepAndAlternateTable() {
    var state = CupomEstados.byCode("35");
    String source = html(state).replaceAll("<div class=\"endereco\"[^>]*>[^<]+</div>",
        "<div class=\"endereco\">Rua Teste, 10, Loja 1, Centro, São Paulo, SP CEP: 01000-000</div>")
        .replaceAll("(?s)<table id=\"tabResult\">.*?</table>", """
<table><tr><th>Código</th><th>Descrição</th><th>Qtde.</th><th>UN</th><th>Vl. Unit.</th><th>Vl. Total</th></tr>
<tr><td>123</td><td>Arroz teste</td><td>2</td><td>UN</td><td>5,49</td><td>10,98</td></tr></table>
""");
    var data = new CupomParser().parse(source, CupomUrl.parse(qr(state)));
    assertEquals("São Paulo", data.cidade()); assertEquals("Centro", data.bairro());
    assertEquals("01000000", data.cep()); assertEquals(1, data.itens().size());
  }

  @Test
  void rejectsWrongStatePartialItemsAndChallengePage() {
    var state = CupomEstados.byCode("35"); var parsed = CupomUrl.parse(qr(state));
    for (String source : List.of(html(state).replace("data-uf=\"SP\"", "data-uf=\"GO\""),
        html(state) + "<p>Qtde. total de itens: 2</p>", "<div class='g-recaptcha'>Verificação</div>",
        "<html><script src='app.js'></script><div id='root'></div></html>"))
      assertThrows(CupomException.class, () -> new CupomParser().parse(source, parsed));
  }

  @Test
  void rejectsXmlWithoutValidProtocolDiscountsAndExternalEntities() {
    var state = CupomEstados.byCode("31"); String original = xml(state); var parsed = CupomUrl.parse(qr(state));
    for (String source : List.of(original.replace("<cStat>100</cStat>", "<cStat>101</cStat>"),
        original.replace("<nProt>152260000000001</nProt>", ""),
        original.replace("<vProd>10.98</vProd>", "<vProd>10.98</vProd><vDesc>1.00</vDesc>"),
        original.replace("<UF>MG</UF>", "<UF>SP</UF>"),
        "<!DOCTYPE nfeProc [<!ENTITY xxe SYSTEM 'file:///etc/passwd'>]>" + original.replace("Mercado sintético", "&xxe;")))
      assertThrows(CupomException.class, () -> new CupomParser().parse(source, parsed));
  }

  @Test
  void doesNotInferAmbiguousTimezoneInAmazonas() {
    var state = CupomEstados.byCode("13");
    String source = html(state).replace("-03:00</p>", "</p>");
    var error = assertThrows(CupomException.class, () -> new CupomParser().parse(source, CupomUrl.parse(qr(state))));
    assertEquals("EMISSAO_REQUER_REVISAO", error.code);
  }

  @Test
  void recognizesOnlyRegisteredRedirectsForTheSameState() {
    var state = CupomEstados.byCode("35"); var parsed = CupomUrl.parse(qr(state));
    var target = parsed.redirect(parsed.uri(), "/NFCeConsultaPublica/Paginas/ConsultaQRCode.aspx?p=" + key(state) + "%7C3%7C1");
    assertEquals("/NFCeConsultaPublica/Paginas/ConsultaQRCode.aspx", target.getPath());
    assertEquals("p=" + key(state) + "|3|1", target.getQuery());
    for (String redirect : List.of("http://127.0.0.1/internal", "https://evil.invalid/", "https://www.nfce.fazenda.sp.gov.br/admin", "https://nfeweb.sefaz.go.gov.br/nfeweb/sites/nfce/danfeNFCe"))
      assertThrows(CupomException.class, () -> parsed.redirect(parsed.uri(), redirect));
  }
}

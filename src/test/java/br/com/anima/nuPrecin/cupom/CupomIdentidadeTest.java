package br.com.anima.nuPrecin.cupom;

import static org.junit.jupiter.api.Assertions.*;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CupomIdentidadeTest {
  @Test void acceptsCnpjAlfanumericoOficial() {
    assertTrue(CupomUrl.validCnpj("00000000E08G12"));
    assertFalse(CupomUrl.validCnpj("00000000E08G13"));
    assertFalse(CupomUrl.validCnpj("00000000000000"));
  }
  @Test void filialNuncaIdentificadaApenasPeloNomeOuCidade() {
    var a=Map.<String,Object>of("logradouro","Av. Minas Gerais","numero","2901",
        "cidade","Ituiutaba","estado","MG","cep","38300001");
    assertTrue(CupomImportService.sameAddress(a,"Avenida Minas Gerais","2901","Ituiutaba","MG","38300-001"));
    assertFalse(CupomImportService.sameAddress(a,"Avenida Minas Gerais","2902","Ituiutaba","MG","38300001"));
    assertFalse(CupomImportService.sameAddress(a,"Avenida Minas Gerais","2901","Uberlândia","MG","38300001"));
    assertFalse(CupomImportService.sameAddress(a,"Avenida Minas Gerais","2901","Ituiutaba","GO","38300001"));
    assertFalse(CupomImportService.sameAddress(a,"Avenida Minas Gerais","2901","Ituiutaba","MG","38304285"));
  }
}

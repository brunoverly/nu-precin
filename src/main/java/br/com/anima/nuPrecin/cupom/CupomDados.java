package br.com.anima.nuPrecin.cupom;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

// Deliberately excludes consumer, payments and the full document/HTML.
public record CupomDados(
    String chave,
    String cnpj,
    String nome,
    String logradouro,
    String numero,
    String bairro,
    String cidade,
    String estado,
    String cep,
    OffsetDateTime emitidoEm,
    List<Item> itens) {
  public record Item(
      int numero,
      String codigo,
      String gtin,
      String nome,
      String unidade,
      BigDecimal quantidade,
      BigDecimal valorUnitario,
      BigDecimal total) {}
}

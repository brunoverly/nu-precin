package br.com.anima.nuPrecin.cupom;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.*;
import java.text.Normalizer;
import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.regex.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.*;
import org.springframework.stereotype.Component;

@Component
public class CupomParser {
  private static final Pattern JS_HTML = Pattern.compile(
      "new\\s+DanfeNFCe\\(\\s*[^,]+,\\s*[^,]+,\\s*(\"(?:\\\\.|[^\"\\\\])*\")\\s*\\)", Pattern.DOTALL);
  private final ObjectMapper json = new ObjectMapper();

  public CupomDados parse(String response, CupomUrl qr) {
    try {
      String html = response;
      if (response.stripLeading().startsWith("{")) {
        var node = json.readTree(response);
        var content = node.path("PARAMS").path("DANFE_NFCE_HTML");
        if (!content.isTextual()) content = node.path("html");
        if (!content.isTextual()) content = node.path("xml");
        if (!content.isTextual()) throw unsupported();
        html = content.asText();
      }
      if (Pattern.compile("<(?:[\\w]+:)?(?:nfeProc|NFe)(?:\\s|>)").matcher(html).find())
        return CupomXmlParser.parse(html, qr);
      Matcher embedded = JS_HTML.matcher(html);
      if (embedded.find()) html = json.readValue(embedded.group(1), String.class);
      Document doc = Jsoup.parse(html);
      String text = doc.text();
      String normalized = normalized(text);
      if (normalized.contains("cancelad") || normalized.contains("denegad"))
        throw new CupomException(422, "CUPOM_INVALIDO", "Cupom cancelado ou denegado não pode atualizar preços.");
      if (normalized.contains("captcha") || normalized.contains("verifique que voce e humano")
          || normalized.contains("houve um erro na operacao")
          || doc.selectFirst(".g-recaptcha, .h-captcha, .cf-turnstile") != null)
        throw new CupomException(502, "CONSULTA_REQUER_VERIFICACAO",
            "O portal fiscal não disponibilizou os dados ou exige uma verificação. Nenhum dado foi importado.");
      if (!Pattern.compile("(?i)protocolo\\s+(?:de\\s+)?autoriza[çc][ãa]o[^0-9]{0,30}[0-9]{15}").matcher(text).find())
        throw unsupported();
      if (!text.replaceAll("[^A-Za-z0-9]", "").contains(qr.chave())) throw unsupported();
      String cnpj = match(text, "CNPJ\\s*:?\\s*([A-Z0-9./-]{14,18})", 1).replaceAll("[./-]", "").toUpperCase(Locale.ROOT);
      if (!cnpj.equals(qr.chave().substring(6, 20))) throw unsupported();
      Element name = doc.selectFirst("#u20, .emitente .nome, [data-nfce=emitente]");
      Element address = doc.selectFirst(".emitente .endereco, [data-nfce=endereco]");
      if (address == null && name != null && name.parent() != null) {
        for (Element line : name.parent().select(".txtCenter")) {
          if (line.text().contains(",") && Pattern.compile("(?:,| -)\\s*" + qr.estado().uf() + "(?:\\s*,?\\s*CEP.*)?$", Pattern.CASE_INSENSITIVE).matcher(line.text()).find()) {
            address = line; break;
          }
        }
      }
      if (name == null || name.text().isBlank() || address == null) throw unsupported();
      Address issuer = address(address, qr);
      String emitted = match(text,
          "Emiss(?:ão|ao)\\s*:?\\s*(\\d{2}/\\d{2}/\\d{4}\\s+\\d{2}:\\d{2}:\\d{2}(?:\\s*[-+]\\d{2}:?\\d{2})?)", 1);
      OffsetDateTime date = emission(emitted, qr, issuer.city());
      List<CupomDados.Item> items = htmlItems(doc);
      if (items.isEmpty()) throw unsupported();
      if (Pattern.compile("(?i)desconto[s]?[^\\d]{0,25}([\\d.,]+)").matcher(text).results()
          .anyMatch(m -> decimal(m.group(1)).signum() > 0)) throw discount();
      Matcher count = Pattern.compile("(?i)(?:qtde|qtd|quantidade)\\.?\\s*total\\s+de\\s+itens\\s*:?\\s*(\\d+)").matcher(text);
      if (count.find() && Integer.parseInt(count.group(1)) != items.size()) throw unsupported();
      return new CupomDados(qr.chave(), cnpj, name.text(), issuer.street(), issuer.number(),
          issuer.district(), issuer.city(), issuer.state(), issuer.zip(), date, List.copyOf(items));
    } catch (CupomException ex) { throw ex;
    } catch (Exception ex) { throw unsupported(); }
  }

  private record Address(String street, String number, String district, String city, String state, String zip) {}

  private Address address(Element el, CupomUrl qr) {
    String street, number, district, city, state, zip;
    if (el.hasAttr("data-logradouro")) {
      street = el.attr("data-logradouro").trim(); number = el.attr("data-numero").trim();
      district = el.attr("data-bairro").trim(); city = el.attr("data-cidade").trim();
      state = el.attr("data-uf").trim().toUpperCase(Locale.ROOT); zip = el.attr("data-cep");
    } else {
      Matcher tail = Pattern.compile("(?:,|\\s+-)\\s*([A-Z]{2})(?:\\s*,?\\s*CEP\\s*:?\\s*(\\d{5}-?\\d{3}))?\\s*$", Pattern.CASE_INSENSITIVE).matcher(el.text());
      if (!tail.find()) throw unsupported();
      String[] parts = el.text().substring(0, tail.start()).split(",");
      if (parts.length < 4) throw unsupported();
      street = parts[0].trim(); number = parts[1].trim();
      district = parts[parts.length - 2].trim(); city = parts[parts.length - 1].trim();
      state = tail.group(1).toUpperCase(Locale.ROOT); zip = tail.group(2) == null ? "" : tail.group(2);
    }
    if (street.isBlank() || number.isBlank() || district.isBlank() || city.isBlank()
        || !state.equals(qr.estado().uf())) throw unsupported();
    zip = zip.replaceAll("\\D", "");
    if (!zip.isEmpty() && zip.length() != 8) throw unsupported();
    return new Address(street, number, district, city, state, zip);
  }

  private List<CupomDados.Item> htmlItems(Document doc) {
    List<CupomDados.Item> items = new ArrayList<>();
    var rows = doc.select("#tabResult tr[id^=Item], [data-nfce=item]");
    if (!rows.isEmpty()) {
      for (Element row : rows) {
        String code = value(row, ".RCod").replaceFirst("(?i)^.*?c[oó]digo\\s*:?\\s*", "").replaceAll("[()]", "").trim();
        String unit = value(row, ".RUN").replaceFirst("(?i)^.*?UN\\s*:?\\s*", "").trim();
        String id = row.id().replaceFirst("^Item", "");
        int number = id.matches("[1-9][0-9]{0,3}") ? Integer.parseInt(id) : items.size() + 1;
        items.add(item(number, code, row.attr("data-gtin"), value(row, ".txtTit"), unit,
            decimal(value(row, ".Rqtd")), decimal(value(row, ".RvlUnit")), decimal(value(row, ".valor"))));
      }
    } else {
      // Alternativa tabular: só interpreta colunas com rótulos explícitos, nunca por posição presumida.
      for (Element table : doc.select("table")) {
        Map<String, Integer> columns = new HashMap<>();
        boolean found = false;
        for (Element row : table.select("tr")) {
          List<Element> cells = row.children().stream().filter(c -> c.tagName().equals("td") || c.tagName().equals("th")).toList();
          if (cells.isEmpty()) continue;
          if (!found) {
            columns.clear();
            for (int i = 0; i < cells.size(); i++) {
              String column = column(cells.get(i).text());
              if (column != null) columns.put(column, i);
            }
            found = columns.keySet().containsAll(List.of("code", "name", "quantity", "unit", "price", "total"));
            continue;
          }
          if (cells.stream().anyMatch(c -> c.hasAttr("colspan"))) continue;
          if (cells.size() <= Collections.max(columns.values())) throw unsupported();
          items.add(item(items.size() + 1, cells.get(columns.get("code")).text(), "",
              cells.get(columns.get("name")).text(), cells.get(columns.get("unit")).text(),
              decimal(cells.get(columns.get("quantity")).text()), decimal(cells.get(columns.get("price")).text()),
              decimal(cells.get(columns.get("total")).text())));
        }
        if (found) break;
      }
    }
    if (items.size() > 500 || items.stream().map(CupomDados.Item::numero).distinct().count() != items.size()) throw unsupported();
    return items;
  }

  private String column(String value) {
    return switch (normalized(value).replaceAll("[^a-z]", "").replaceFirst("rs$", "")) {
      case "codigo", "cod", "codigoproduto" -> "code";
      case "descricao", "produto", "discriminacao" -> "name";
      case "qtde", "qtd", "quantidade" -> "quantity";
      case "un", "unidade" -> "unit";
      case "vlunit", "vlunitario", "valorunitario" -> "price";
      case "vltotal", "valortotal", "total" -> "total";
      default -> null;
    };
  }

  static CupomDados.Item item(int number, String code, String gtin, String name, String unit,
      BigDecimal quantity, BigDecimal price, BigDecimal total) {
    if (number <= 0 || number > 9999 || code.isBlank() || code.length() > 100
        || name.isBlank() || name.length() > 250 || unit.isBlank() || unit.length() > 20
        || quantity.signum() <= 0 || price.signum() <= 0 || total.signum() <= 0
        || quantity.stripTrailingZeros().scale() > 6 || price.stripTrailingZeros().scale() > 10
        || quantity.compareTo(new BigDecimal("1000000")) > 0 || price.compareTo(new BigDecimal("1000000")) > 0
        || quantity.multiply(price).subtract(total).abs().compareTo(new BigDecimal("0.02")) > 0)
      throw new CupomException(422, "ITEM_REQUER_REVISAO", "Há item com desconto, quantidade ou valor não conciliado. Nenhum preço foi importado.");
    if (gtin == null || gtin.isBlank() || gtin.equalsIgnoreCase("SEM GTIN")) gtin = null;
    else if (!validGtin(gtin)) throw unsupported();
    String commercial = unit.strip().toUpperCase(Locale.ROOT);
    if (Set.of("UND", "UNID", "UNIDADE", "UNIDADES").contains(commercial)) commercial = "UN";
    if (!Set.of("UN", "KG", "G", "L", "ML").contains(commercial))
      throw unsupported();
    // GTIN de medida variável/código restrito não é identidade mundial.
    if (gtin != null && ((gtin.length() == 13 && gtin.startsWith("2"))
        || (gtin.length() == 14 && gtin.startsWith("9")))) gtin = null;
    return new CupomDados.Item(number, code, gtin, name, commercial, quantity, price, total);
  }

  static OffsetDateTime emission(String emitted, CupomUrl qr, String city) {
    OffsetDateTime date;
    if (emitted.contains("T")) date = OffsetDateTime.parse(emitted);
    else {
      emitted = emitted.replaceAll("\\s+([-+])", "$1").replaceAll("([-+]\\d{2})(\\d{2})$", "$1:$2");
      date = emitted.matches(".*[-+]\\d{2}:\\d{2}$")
          ? OffsetDateTime.parse(emitted, DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm:ssXXX").withResolverStyle(ResolverStyle.STRICT))
          : LocalDateTime.parse(emitted, DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm:ss").withResolverStyle(ResolverStyle.STRICT))
              .atZone(qr.estado().emissionZone(city)).toOffsetDateTime();
    }
    if (date.isAfter(OffsetDateTime.now()) || !qr.chave().substring(2, 6).equals(date.format(DateTimeFormatter.ofPattern("yyMM")))) throw unsupported();
    return date;
  }

  private static String value(Element row, String selector) {
    Element el = row.selectFirst(selector);
    if (el == null) throw unsupported();
    return el.text();
  }

  private static String match(String text, String expression, int group) {
    Matcher m = Pattern.compile(expression, Pattern.CASE_INSENSITIVE).matcher(text);
    if (!m.find()) throw unsupported();
    return m.group(group);
  }

  private static String normalized(String text) {
    return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
  }

  static BigDecimal decimal(String value) {
    Matcher number = Pattern.compile("[-+]?\\d+(?:[.,]\\d+)*").matcher(value);
    if (!number.find()) throw unsupported();
    String n = number.group();
    if (number.find()) throw unsupported();
    if (n.contains(",")) n = n.replace(".", "").replace(',', '.');
    else if (n.matches("[-+]?\\d{1,3}(?:\\.\\d{3})+")) n = n.replace(".", "");
    return new BigDecimal(n);
  }

  static boolean validGtin(String code) {
    if (!code.matches("(?:\\d{8}|\\d{12}|\\d{13}|\\d{14})") || code.matches("0+")) return false;
    int sum = 0, w = 3;
    for (int i = code.length() - 2; i >= 0; i--) { sum += (code.charAt(i) - '0') * w; w = w == 3 ? 1 : 3; }
    return (10 - sum % 10) % 10 == code.charAt(code.length() - 1) - '0';
  }

  static CupomException discount() {
    return new CupomException(422, "DESCONTO_REQUER_REVISAO", "O cupom possui desconto que precisa de revisão. Nenhum preço foi alterado.");
  }

  static CupomException unsupported() {
    return new CupomException(422, "FORMATO_NAO_SUPORTADO",
        "O portal não retornou um DANFE em um formato suportado, com emitente, endereço, emissão e todos os itens verificáveis. Nenhum dado foi importado.");
  }
}

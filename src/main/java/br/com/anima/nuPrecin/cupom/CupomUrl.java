package br.com.anima.nuPrecin.cupom;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

public record CupomUrl(String chave, URI uri) {
  public static CupomUrl parse(String raw) {
    try {
      if (raw == null || raw.trim().length() > 4096) throw new IllegalArgumentException();
      URI input = URI.create(raw.trim().replace("|", "%7C"));
      boolean https = "https".equalsIgnoreCase(input.getScheme());
      boolean http = "http".equalsIgnoreCase(input.getScheme());
      if ((!https && !http)
          || (input.getPort() != -1 && input.getPort() != (https ? 443 : 80))
          || input.getUserInfo() != null
          || input.getFragment() != null
          || raw.trim().matches("(?s).*[\\x00-\\x20\\x7f].*"))
        throw new IllegalArgumentException();
      String q = input.getRawQuery();
      if (q == null || !q.startsWith("p=") || q.contains("&"))
        throw new IllegalArgumentException();
      // '+' in a printed Base64 signature is literal, not a form-encoded space.
      String[] parts = URLDecoder.decode(q.substring(2).replace("+", "%2B"), StandardCharsets.UTF_8).split("\\|", -1);
      if (parts.length < 3
          || !parts[0].matches("[0-9]{6}[A-Z0-9]{12}[0-9]{26}")
          || !parts[2].equals("1")) throw new IllegalArgumentException();
      validateLayout(parts);
      String key = parts[0];
      CupomEstados.Estado state = CupomEstados.byCode(key.substring(0, 2));
      if (!state.accepts(input)) throw new IllegalArgumentException();
      int sum = 0, weight = 2;
      for (int i = 42; i >= 0; i--) {
        sum += (key.charAt(i) - '0') * weight;
        weight = weight == 9 ? 2 : weight + 1;
      }
      int dv = 11 - sum % 11;
      if (dv >= 10) dv = 0;
      if (key.charAt(43) - '0' != dv
          || !key.substring(20, 22).equals("65")
          || !validCnpj(key.substring(6, 20))) throw new IllegalArgumentException();
      // Recria a URL com uma origem cadastrada; HTTP impresso nunca causa uma consulta sem TLS.
      var origin = state.origens().stream().filter(o -> o.matches(input)).findFirst().orElseThrow();
      String target = "https://" + origin.host() + origin.path() + "?p="
          + URLEncoder.encode(String.join("|", parts), StandardCharsets.UTF_8);
      if (state.uf().equals("GO"))
        target = "https://nfeweb.sefaz.go.gov.br/nfeweb/sites/nfce/render/danfeNFCe?chNFe=" + key;
      return new CupomUrl(key, URI.create(target));
    } catch (Exception ex) {
      throw new CupomException(
          422,
          "QR_INVALIDO",
          "Use um QR Code NFC-e brasileiro de produção, versão 2 ou 3, com chave e CNPJ válidos."
              + " O endereço deve corresponder ao estado da nota.");
    }
  }

  public CupomEstados.Estado estado() { return CupomEstados.byCode(chave.substring(0, 2)); }

  /** Redirecionamentos só podem permanecer nas rotas explícitas da mesma UF, sempre com TLS. */
  URI redirect(URI current, String location) {
    try {
      if (location == null || location.length() > 4096) throw new IllegalArgumentException();
      URI next = current.resolve(location.replace("|", "%7C"));
      boolean https = "https".equalsIgnoreCase(next.getScheme());
      boolean http = "http".equalsIgnoreCase(next.getScheme());
      if ((!https && !http) || next.getUserInfo() != null || next.getFragment() != null
          || (next.getPort() != -1 && next.getPort() != (https ? 443 : 80))
          || !estado().acceptsFetch(next)) throw new IllegalArgumentException();
      return URI.create("https://" + next.getHost() + CupomEstados.normalizePath(next.getPath())
          + (next.getRawQuery() == null ? "" : "?" + next.getRawQuery()));
    } catch (Exception ex) {
      throw new CupomException(502, "REDIRECIONAMENTO_NAO_SUPORTADO",
          "O portal fiscal redirecionou para uma consulta ainda não reconhecida. Nenhum dado foi importado.");
    }
  }

  private static void validateLayout(String[] p) {
    boolean normal = p[0].charAt(34) == '1';
    boolean offline = p[0].charAt(34) == '9';
    if (p[1].equals("2")) {
      if (normal && p.length == 5 && csc(p[3]) && p[4].matches("(?i)[a-f0-9]{40}")) return;
      if (offline && p.length == 8 && day(p[3]) && total(p[4])
          && p[5].matches("(?i)[a-f0-9]{56}") && csc(p[6])
          && p[7].matches("(?i)[a-f0-9]{40}")) return;
    }
    if (p[1].equals("3")) {
      if (normal && p.length == 3) return;
      if (offline && p.length == 8 && day(p[3]) && total(p[4])
          && recipient(p[5], p[6]) && signature(p[7])) return;
    }
    throw new IllegalArgumentException();
  }

  private static boolean csc(String value) { return value.matches("[1-9][0-9]{0,5}"); }
  private static boolean day(String value) { return value.matches("0[1-9]|[12][0-9]|3[01]"); }
  private static boolean total(String value) {
    return value.length() <= 15 && value.matches("[0-9]+(?:\\.[0-9]{1,2})?")
        && new java.math.BigDecimal(value).signum() > 0;
  }
  private static boolean recipient(String type, String value) {
    return (type.isEmpty() && value.isEmpty()) || (type.equals("3") && value.isEmpty())
        || (type.equals("1") && validCnpj(value))
        || (type.equals("2") && value.matches("[0-9]{11}"));
  }
  private static boolean signature(String value) {
    if (!value.matches("[A-Za-z0-9+/_-]{170,684}={0,2}")) return false;
    try {
      int length = Base64.getDecoder().decode(value.replace('-', '+').replace('_', '/')).length;
      return length >= 128 && length <= 512;
    } catch (IllegalArgumentException ex) { return false; }
  }

  public static boolean validCnpj(String cnpj) {
    if (cnpj == null || !cnpj.matches("[A-Z0-9]{12}[0-9]{2}") || cnpj.matches("(\\d)\\1{13}")) return false;
    for (int n = 12; n < 14; n++) {
      int sum = 0, w = n - 7;
      for (int i = 0; i < n; i++) {
        sum += (cnpj.charAt(i) - '0') * w;
        w = w == 2 ? 9 : w - 1;
      }
      int dv = sum % 11 < 2 ? 0 : 11 - sum % 11;
      if (cnpj.charAt(n) - '0' != dv) return false;
    }
    return true;
  }
}

package br.com.anima.nuPrecin.cupom;

import java.io.InputStream;
import java.net.URI;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.http.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class SefazClient {
  private final HttpClient client;

  public SefazClient() {
    this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
        .followRedirects(HttpClient.Redirect.NEVER).build());
  }

  SefazClient(HttpClient client) { this.client = client; }

  public String fetch(CupomUrl qr) {
    long deadline = System.nanoTime() + Duration.ofSeconds(25).toNanos();
    URI target = qr.uri();
    // Sessão do portal somente durante esta consulta; nunca compartilha cookies entre usuários.
    CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER);
    try {
      for (int hop = 0; hop <= 3; hop++) {
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0) throw unavailable();
        HttpRequest.Builder request = HttpRequest.newBuilder(target)
            .timeout(Duration.ofNanos(Math.min(remaining, Duration.ofSeconds(18).toNanos())))
            .header("Accept", "text/html,application/json,application/xml,text/xml")
            .header("User-Agent", "NuPrecin/0.1 (consulta de NFC-e)")
            .GET();
        for (var cookie : cookies.get(target, Map.of()).entrySet())
          for (String value : cookie.getValue()) request.header(cookie.getKey(), value);
        HttpResponse<InputStream> response = client.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
        cookies.put(target, response.headers().map());
        try (InputStream body = response.body()) {
          int status = response.statusCode();
          if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
            if (hop == 3) throw unavailable();
            target = qr.redirect(target, response.headers().firstValue("location").orElse(null));
            continue;
          }
          if (status == 403 || status == 429)
            throw new CupomException(502, "CONSULTA_REQUER_VERIFICACAO",
                "O portal fiscal limitou a consulta ou exige uma verificação. Tente novamente mais tarde; nenhum dado foi importado.");
          if (status != 200) throw unavailable();
          String contentType = response.headers().firstValue("content-type").orElse("").toLowerCase(Locale.ROOT);
          if (!contentType.isEmpty() && !contentType.contains("html") && !contentType.contains("json")
              && !contentType.contains("xml") && !contentType.contains("text/plain"))
            throw new CupomException(422, "FORMATO_NAO_SUPORTADO",
                "O portal não retornou um documento fiscal legível. Nenhum dado foi importado.");
          byte[] bytes = read(body, deadline);
          Charset charset = charset(contentType, bytes);
          return new String(bytes, charset);
        }
      }
      throw unavailable();
    } catch (CupomException ex) { throw ex;
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      throw unavailable();
    } catch (Exception ex) { throw unavailable(); }
  }

  private Charset charset(String contentType, byte[] bytes) {
    String metadata = contentType + " " + new String(bytes, 0, Math.min(bytes.length, 4096), StandardCharsets.ISO_8859_1);
    var match = Pattern.compile("(?i)charset\\s*=\\s*[\"']?([a-z0-9._-]{1,40})").matcher(metadata);
    if (match.find()) {
      return switch (match.group(1).toLowerCase(Locale.ROOT)) {
        case "iso-8859-1", "latin1", "latin-1" -> StandardCharsets.ISO_8859_1;
        case "windows-1252", "cp1252" -> Charset.forName("windows-1252");
        default -> StandardCharsets.UTF_8;
      };
    }
    return StandardCharsets.UTF_8;
  }

  private byte[] read(InputStream body, long deadline) throws Exception {
    CompletableFuture<byte[]> reading = CompletableFuture.supplyAsync(() -> {
      try { return body.readNBytes(2_000_001); }
      catch (java.io.IOException ex) { throw new java.io.UncheckedIOException(ex); }
    });
    byte[] bytes;
    try {
      bytes = reading.get(Math.max(1, Math.min(deadline - System.nanoTime(), Duration.ofSeconds(10).toNanos())), TimeUnit.NANOSECONDS);
    } finally { reading.cancel(true); }
    if (bytes.length > 2_000_000)
      throw new CupomException(422, "FORMATO_NAO_SUPORTADO", "O documento ultrapassa o tamanho permitido.");
    return bytes;
  }

  private CupomException unavailable() {
    return new CupomException(502, "SEFAZ_INDISPONIVEL",
        "Não foi possível consultar o portal fiscal do estado. Nenhum dado foi importado.");
  }
}

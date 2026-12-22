package br.com.anima.nuPrecin.cupom;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.ZoneId;
import java.util.*;

/** Registro de origens de produção. Nunca aceita um domínio apenas por terminar em gov.br. */
public final class CupomEstados {
  public record Origem(String host, String path) {
    boolean matches(URI uri) {
      return host.equalsIgnoreCase(uri.getHost()) && path.equals(normalizePath(uri.getPath()));
    }
  }

  public record Estado(
      String uf, String codigo, String nome, String zona,
      List<Origem> origens, List<Origem> redirecionamentos) {
    boolean accepts(URI uri) {
      return origens.stream().anyMatch(o -> o.matches(uri));
    }

    boolean acceptsFetch(URI uri) {
      return accepts(uri) || redirecionamentos.stream().anyMatch(o -> o.matches(uri));
    }

    ZoneId emissionZone(String city) {
      // Amazonas tem mais de um fuso: sem offset explícito não inferimos o horário fiscal.
      if (uf.equals("AM"))
        throw new CupomException(422, "EMISSAO_REQUER_REVISAO",
            "A consulta não informou o fuso da emissão. Nenhum preço foi importado.");
      if (uf.equals("PE") && city.toLowerCase(Locale.ROOT).contains("noronha"))
        return ZoneId.of("America/Noronha");
      return ZoneId.of(zona);
    }
  }

  private static final List<Estado> STATES = load();

  private CupomEstados() {}

  public static List<Estado> all() { return STATES; }

  public static Estado byCode(String code) {
    return STATES.stream().filter(s -> s.codigo().equals(code)).findFirst()
        .orElseThrow(() -> new IllegalArgumentException("UF inválida"));
  }

  public static String[] ufs() { return STATES.stream().map(Estado::uf).toArray(String[]::new); }

  static String normalizePath(String path) {
    return path != null && path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
  }

  private static List<Estado> load() {
    try (var input = CupomEstados.class.getResourceAsStream("/cupons/ufs-nfce.json")) {
      if (input == null) throw new IllegalStateException("Registro fiscal ausente");
      JsonNode root = new ObjectMapper().readTree(input);
      List<Estado> states = new ArrayList<>();
      for (JsonNode node : root.path("estados")) {
        List<Origem> origins = origins(node.path("origens"));
        if (origins.isEmpty()) throw new IllegalStateException("UF sem origem");
        states.add(new Estado(node.path("uf").asText(), node.path("codigo").asText(),
            node.path("nome").asText(), node.path("zona").asText(), origins,
            origins(node.path("redirecionamentos"))));
      }
      if (states.size() != 27 || states.stream().map(Estado::codigo).distinct().count() != 27
          || states.stream().map(Estado::uf).distinct().count() != 27)
        throw new IllegalStateException("Registro fiscal deve conter 27 UFs distintas");
      return List.copyOf(states);
    } catch (Exception ex) {
      throw new ExceptionInInitializerError(ex);
    }
  }

  private static List<Origem> origins(JsonNode nodes) {
    List<Origem> origins = new ArrayList<>();
    for (JsonNode n : nodes) origins.add(new Origem(n.path("host").asText(), n.path("path").asText()));
    return List.copyOf(origins);
  }
}

package br.com.anima.nuPrecin.cupom;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Map;
import java.util.Set;
import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.concurrent.Semaphore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/v1/cupons")
public class CupomController {
  private final SefazClient client;
  private final CupomParser parser;
  private final CupomImportService importer;
  private final boolean enabled;
  private final Set<String> enabledStates;
  private final Semaphore consultationSlots = new Semaphore(4);

  public record Request(@NotBlank @Size(max = 4096) String qrCode) {}

  public record CnpjRequest(@NotBlank @Pattern(regexp = "[A-Z0-9]{12}[0-9]{2}") String cnpj) {}

  public CupomController(
      SefazClient client,
      CupomParser parser,
      CupomImportService importer,
      @Value("${nuprecin.cupons.enabled:false}") boolean enabled,
      @Value("${nuprecin.cupons.ufs-habilitadas:}") String enabledStates) {
    this.client = client;
    this.parser = parser;
    this.importer = importer;
    this.enabled = enabled;
    this.enabledStates = Arrays.stream(enabledStates.split(",")).map(String::strip)
        .filter(s -> Arrays.asList(CupomEstados.ufs()).contains(s)).collect(Collectors.toUnmodifiableSet());
  }

  @GetMapping("/capacidades")
  public Map<String, Object> capabilities() {
    return Map.of(
        "versao",
        1,
        "habilitado",
        enabled && !enabledStates.isEmpty(),
        "ufs",
        enabled ? enabledStates.stream().sorted().toArray(String[]::new) : new String[0],
        "ufsCadastradas",
        CupomEstados.ufs(),
        "versoesQr",
        new int[] {2, 3},
        "requerConfirmacao",
        true,
        "registroUfs",
        1,
        "validacaoReal",
        "PENDENTE_POR_UF");
  }

  @PostMapping("/consultar")
  public CupomDados consult(@Valid @RequestBody Request request) {
    return retrieve(request.qrCode());
  }

  @PostMapping("/importar")
  public CupomImportService.Resultado save(@Valid @RequestBody Request request) {
    requireEnabled();
    CupomUrl qr = CupomUrl.parse(request.qrCode());
    requireState(qr);
    var previous = importer.imported(qr.chave());
    if (previous.isPresent()) return previous.get();
    CupomDados receipt = retrieve(request.qrCode());
    try {
      return importer.save(receipt);
    } catch (DataIntegrityViolationException ex) {
      // First transaction has ended before checking the committed winner.
      return importer
          .imported(qr.chave())
          .orElseThrow(
              () ->
                  new CupomException(
                      409,
                      "CONFLITO_IMPORTACAO",
                      "Outro cadastro foi atualizado ao mesmo tempo. Tente importar novamente;"
                          + " nenhuma gravação parcial foi mantida."));
    }
  }

  @PutMapping("/estabelecimentos/{id}/cnpj")
  public Map<String, String> link(@PathVariable Long id, @Valid @RequestBody CnpjRequest request) {
    requireEnabled();
    importer.linkCnpj(id, request.cnpj());
    return Map.of("message", "CNPJ vinculado após conferência administrativa.");
  }

  private void requireEnabled() {
    if (!enabled)
      throw new CupomException(
          503,
          "IMPORTACAO_DESABILITADA",
          "A importação de cupons ainda não foi habilitada no backend.");
  }

  private void requireState(CupomUrl qr) {
    if (!enabledStates.contains(qr.estado().uf()))
      throw new CupomException(503,"UF_NAO_HABILITADA","UF aguarda validação fiscal em homologação.");
  }

  private CupomDados retrieve(String url) {
    requireEnabled();
    CupomUrl qr = CupomUrl.parse(url);
    requireState(qr);
    if (!consultationSlots.tryAcquire())
      throw new CupomException(
          429, "CONSULTA_OCUPADA", "Há muitas consultas à SEFAZ. Tente novamente em instantes.");
    try {
      return parser.parse(client.fetch(qr), qr);
    } finally {
      consultationSlots.release();
    }
  }
}

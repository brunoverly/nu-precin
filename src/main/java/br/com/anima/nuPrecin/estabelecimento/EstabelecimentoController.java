package br.com.anima.nuPrecin.estabelecimento;

import br.com.anima.nuPrecin.endereco.LocalidadeFiltro;

import br.com.anima.nuPrecin.estabelecimento.dto.EstabelecimentoRequestDto;
import br.com.anima.nuPrecin.estabelecimento.dto.EstabelecimentoResponseDto;
import br.com.anima.nuPrecin.estabelecimento.dto.EstabelecimentoProximoResponseDto;
import java.util.List;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@RestController
@RequestMapping("v1/estabelecimentos")
@Tag(name = "Estabelecimentos", description = "Cadastro, consulta, atualização e fotos de estabelecimentos.")
@SecurityRequirement(name = "bearerAuth")
public class EstabelecimentoController {
    @Autowired
    private EstabelecimentoService estabelecimentoService;

    @PostMapping
    @Operation(
            summary = "Cadastrar estabelecimento",
            description = "Cria um estabelecimento. Informe exatamente um endereço: `idEndereco` ou o objeto `endereco`. O objeto endereco aceita numero e cep opcionais. Tenta obter coordenadas pelo Geoapify; falhas não impedem o cadastro e mantêm as coordenadas nulas. Retorna o estabelecimento com endereco completo e idEndereco para compatibilidade. A foto pode ser uma URL ou ser enviada depois pelo endpoint multipart."
    )
    @ApiResponse(responseCode = "201", description = "Estabelecimento criado")
    public ResponseEntity<EstabelecimentoResponseDto> create(@RequestBody @Valid EstabelecimentoRequestDto dto) {
        EstabelecimentoResponseDto estabelecimentoResponseDto = estabelecimentoService.create(dto);
        URI uri = ServletUriComponentsBuilder
                .fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(estabelecimentoResponseDto.id())
                .toUri();

        return ResponseEntity.created(uri).body(estabelecimentoResponseDto);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Buscar estabelecimento por ID", description = "Retorna o estabelecimento com o objeto endereco completo, incluindo numero, cep, latitude e longitude opcionais. Mantém idEndereco para compatibilidade.")
    public ResponseEntity<EstabelecimentoResponseDto> findById(@PathVariable Long id) {
        return ResponseEntity.ok().body(estabelecimentoService.findById(id));
    }

    @GetMapping("/proximos")
    @Operation(summary = "Buscar estabelecimentos próximos",
            description = "Retorna uma lista de estabelecimentos ativos dentro do raio, ordenados pela distância em linha reta, com endereco completo e distanciaKm. Ignora endereços sem coordenadas. Latitude e longitude são obrigatórias. Se raioKm for omitido, usa raioBuscaKm salvo do usuário autenticado (padrão 5 km). Um raioKm explícito e positivo vale somente para essa consulta. Não consulta o Geoapify.")
    public List<EstabelecimentoProximoResponseDto> proximos(
            @RequestParam double latitude, @RequestParam double longitude,
            @RequestParam(required = false) Double raioKm) {
        return estabelecimentoService.proximos(latitude, longitude, raioKm);
    }

    @GetMapping
    @Operation(summary = "Listar estabelecimentos", description = "Lista estabelecimentos ativos com paginação e filtros opcionais por nome, tipo, usuário criador e par UF/cidade. Cada item inclui endereco completo e idEndereco para compatibilidade.")
    public Page<EstabelecimentoResponseDto> findAll(
            @ParameterObject @PageableDefault(size = 20, sort = "nome") Pageable pageable,
            @RequestParam(required = false) String nome,
            @RequestParam(required = false) String tipo,
            @RequestParam(required = false) Long idUsuario,
            @RequestParam(required = false) String uf,
            @RequestParam(required = false) String cidade) {
        var local=LocalidadeFiltro.of(uf,cidade);
        return local==null ? estabelecimentoService.findAll(pageable, nome, tipo, idUsuario)
            : estabelecimentoService.findAll(pageable,nome,tipo,idUsuario,local);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Atualizar estabelecimento", description = "Atualiza os dados do estabelecimento e retorna endereco completo. Informe idEndereco ou endereco, nunca os dois. O objeto endereco aceita numero e cep opcionais; alterações no endereço limpam coordenadas antigas e tentam obter novas pelo Geoapify. Em falha, mantém coordenadas nulas e permite nova tentativa. Se `foto` não for enviada, a foto atual é preservada.")
    public ResponseEntity<EstabelecimentoResponseDto> update(@PathVariable Long id, @RequestBody @Valid EstabelecimentoRequestDto dto) {
        return ResponseEntity.ok().body(estabelecimentoService.update(id, dto));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Desativar estabelecimento", description = "Executa soft delete e marca o estabelecimento como inativo.")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        estabelecimentoService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/geocodificar")
    @Operation(summary = "Tentar localizar estabelecimento",
            description = "Proprietário ou ADMIN pode tentar novamente a geocodificação de um endereço sem coordenadas. Retorna o estabelecimento com endereco completo. Em falha ou resultado impreciso, latitude e longitude permanecem nulas. Coordenadas existentes são preservadas.")
    public ResponseEntity<EstabelecimentoResponseDto> geocodificar(@PathVariable Long id) {
        return ResponseEntity.ok(estabelecimentoService.geocodificar(id));
    }

    @PostMapping(
            value = "/{id}/foto",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    @Operation(
            summary = "Enviar foto do estabelecimento",
            description = "Envia uma imagem no campo multipart `file`. Aceita JPEG, PNG ou WEBP até 5 MB. A URL retornada é salva no campo `foto` do estabelecimento. Retorna o estabelecimento atualizado com endereco completo."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Foto atualizada"),
            @ApiResponse(responseCode = "400", description = "Arquivo ausente ou formato inválido"),
            @ApiResponse(responseCode = "413", description = "Arquivo maior que 5 MB"),
            @ApiResponse(responseCode = "502", description = "Storage indisponível")
    })
    public ResponseEntity<EstabelecimentoResponseDto> uploadFoto(
            @PathVariable Long id,
            @RequestPart("file") MultipartFile file) {

        return ResponseEntity.ok(
                estabelecimentoService.uploadFoto(id, file)
        );
    }
}

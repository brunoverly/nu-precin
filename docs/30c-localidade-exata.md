# 30c — consultas por cidade/UF

Depende de 30b, migration V31. O frontend não precisa mudar nesta etapa.

- `GET /v1/estabelecimentos?uf=MG&cidade=Ituiutaba&page=0&size=100` filtra filiais ativas na localidade exata.
- `GET /v1/precos/atuais?uf=ES&cidade=Vit%C3%B3ria&origem=REFERENCIA&page=0&size=100` filtra referências por filial na cidade/UF. UF e cidade devem vir juntas; localidade inválida devolve HTTP 400. A ausência de ambas conserva o comportamento anterior.
- Ignora acentos, capitalização e espaços redundantes, mas não usa substring, raio ou nome de rede para identificar município. Vitória/ES não é Vitória da Conquista/BA. Não altera endereço, CNPJ, CEP ou coordenadas.
- Coordenadas continuam opcionais: sem GPS válido, distância é desconhecida; não usar centro do município como posição da filial. A base RFB não fornece localização GPS. Cadastro geográfico posterior deve usar fonte oficial ou geocodificação autorizada e verificada.
- O comparativo de promoções existente permanece inalterado; frontend futuro irá usar a região selecionada na Home/perfil para consultar filiais/preços e separar referência fiscal de promoção.

Aplicar, verificar `git diff --check`, executar ` .\mvnw.cmd test` e migrations em homologação. Teste isolado usa fixtures sintéticas homônimas e consultas reais PostgreSQL. Não mexer no frontend ainda.

`git add -- docs/30c-localidade-exata.md scripts/verificacao_cupons/LocalidadeBancoSmoke.java src/main/java/br/com/anima/nuPrecin/endereco/LocalidadeFiltro.java src/main/java/br/com/anima/nuPrecin/estabelecimento/EstabelecimentoController.java src/main/java/br/com/anima/nuPrecin/estabelecimento/EstabelecimentoService.java src/main/java/br/com/anima/nuPrecin/estabelecimento/EstabelecimentoSpecification.java src/main/java/br/com/anima/nuPrecin/preco/PrecoObservadoController.java src/main/java/br/com/anima/nuPrecin/preco/PrecoObservadoRepository.java src/main/java/br/com/anima/nuPrecin/preco/PrecoObservadoService.java src/main/resources/db/migration/V31__indexar_localidade_filiais.sql src/test/java/br/com/anima/nuPrecin/endereco/LocalidadeFiltroTest.java`

`git diff --cached --check`; `git commit -m "feat(location): filtrar filiais e preços por município e UF"`.

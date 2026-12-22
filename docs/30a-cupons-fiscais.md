# 30a — NFC-e por filial fiscal (API, migration V29)

Base: main be360cb96f714b2c13242c5d8b03a54df8d7c62f após 29b, 29c, 29d e 29e. Não aplicar a antiga migration alternativa V26 de cupons (a V26 efetiva do main indexa preços manuais). Reaproveita o leitor nacional 16c, agora integrado ao esquema atual, sem recriar CNPJ, produtos nem histórico.

- QR NFC-e modelo 65, produção, versões 2 e 3. Lista explícita de origens oficiais nas 27 UFs; consulta exclusivamente HTTPS, sem CAPTCHA bypass, sem certificado de terceiros. O backend consulta novamente na confirmação; não aceita preços ou HTML enviados pelo cliente. CPF, nome do consumidor, pagamento, documento integral e URL completa do QR não são armazenados. Limitar logs HTTP e impor rate limit por usuário/IP no proxy antes de habilitar.
- CNPJ completo de 14 posições (inclusive alfanumérico), não raiz/rede. Uma chave fiscal só é importada uma vez; cada linha fiscal é única. Transação inteira ou nenhuma gravação.
- Filial conhecida: CNPJ, UF, cidade, logradouro, número e CEP (quando ambos preenchidos) devem concordar; divergência exige conferência. Nenhum endereço/coord. existente é substituído. Filial nova: RFB de varejo com registro na competência mais recente e endereço concordante, sem legado não resolvido na cidade nem endereço já ocupado; se faltar, revisão. Isso bloqueia algumas filiais atacadistas fora do recorte CNAE da V28, novas empresas e localidades ambíguas — é intencional. Administrador pode vincular após concordância com a base RFB. Quando não houver concordância, usar lote aprovado com evidência (29b–29e), não associação por nome.
- GTIN fiscal explícito identifica produto; código interno fica restrito ao CNPJ e à unidade. Sem GTIN, produto local sem marca/código global inventados. Nenhuma promoção é deduzida do valor pago. Quantidade, unidade, valor unitário e data original ficam no histórico. GTINs de medida variável não se tornam identidade global. Unidades aceitas UN/KG/G/L/ML; GTIN de embalagem vendido por peso requer revisão. Descontos e totais inconciliáveis são rejeitados nesta etapa; futura etapa deve tratar descontos de linha e condições de fidelidade, não anunciá-los como promoção vigente.
- Leitura HTML/XML/JSON só quando o portal devolve formato reconhecido e autorização; cancelamento, homologação, captcha ou divergência não gravam preço. O fato de a UF estar cadastrada não comprova teste real em produção. Nenhuma das 27 é habilitada automaticamente.

## API/ativação

`GET /v1/cupons/capacidades`, `POST /v1/cupons/consultar`, `POST /v1/cupons/importar` (corpo `{"qrCode":"URL do QR do próprio cupom"}`), `PUT /v1/cupons/estabelecimentos/{id}/cnpj` (admin; `{"cnpj":"..."}`). JWT obrigatório. Default desabilitado. Depois de aplicar V29 e 30b, preparar homologação com **dados reais autorizados**. Configurar explicitamente `nuprecin.cupons.enabled=true` e `nuprecin.cupons.ufs-habilitadas=GO` (exemplo de piloto, somente se validado); adicionar UFs depois do teste da respectiva SEFAZ. Usar recibo próprio sem expor CPF. Não ativar em produção antes de testes E2E, limites no proxy e política de privacidade. Revisar atualização do registro de portais antes de implantar.

## Validação e commit

`git apply --check 30a-cupons-fiscais-filial.patch`, `git apply ...`, `git diff --check`, `./mvnw.cmd test` (Windows: ` .\mvnw.cmd test`). Em PostgreSQL de homologação, aplicar migrations (V29) com backup. Testes de parser e identidade estão no diretório de testes JUnit. O smoke Java usa documentos sintéticos e não consulta SEFAZ. Rodar 30b antes de habilitar o importador.

`git add -- pom.xml src/main/java/br/com/anima/nuPrecin/cupom src/main/java/br/com/anima/nuPrecin/preco/PrecoObservado.java src/main/resources/cupons src/main/resources/db/migration/V29__integrar_cupons_fiscais_catalogo.sql src/test/java/br/com/anima/nuPrecin/cupom src/test/resources/qr-cupons-cases.json docs/30a-cupons-fiscais.md scripts/verificacao_cupons`

`git diff --cached --check`; `git commit -m "feat(cupons): vincular NFC-e à filial fiscal sem duplicar produtos e preços"`.

## Referências
- RFB CNPJ alfanumérico: https://www.gov.br/receitafederal/pt-br/acesso-a-informacao/acoes-e-programas/programas-e-atividades/cnpj-alfanumerico
- NF-e NT 2026.004 (schema alfanumérico): https://www.nfe.fazenda.gov.br/PORTal/exibirArquivo.aspx?AspxAutoDetectCookieSupport=1&conteudo=BTZQzgsO9Ws%3D
- NFC-e QR v3 NT 2025.001: https://www.nfe.fazenda.gov.br/portaL/exibirArquivo.aspx?AspxAutoDetectCookieSupport=1&conteudo=NvuzQGYd6E8%3D

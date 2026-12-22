# NuPrecin — 29b: identificação e ofertas oficiais
**Data da consolidação: 20/12/2026 (00:11, Brasília).** Base do backend consultada: `main` em `be360cb96f714b2c13242c5d8b03a54df8d7c62f`. Esta mudança não altera o frontend, não cria filiais aproximadas, não altera IDs existentes e não renova demonstrações expiradas.

## Cobertura real
| Rede | Auditadas | Endereço corroborado | CNPJ + CEP confirmados | Pendentes/conflitos |
|---|---:|---:|---:|---:|
| Supermercados BH | 494 | 10 | 10 | 484 |
| ABC | 81 | 79 | 0 | 2 |
| Mart Minas | 83 | 74 | 0 | 9 |
| Villefort | 34 | 28 | 0 | 6 |
| Supernosso | 36 | 0 | 0 | 36 |
| Total | 728 | 191 | 10 | 537 |

A consulta confrontou os 728 registros da auditoria; 191 possuem correspondência documental exata ou previamente confirmada pela licença de Vitória. 162 dessas 191 têm CEP oficial correspondido, inclusive 39 CEPs ausentes; os 29 restantes têm endereço corroborado, sem CEP obtido. Não preencher CEP por aproximação. A filial 615 (Mart Minas Alfenas) tem CEP divergente: 37132442 na auditoria e 37130000 na página da rede; fica fora da carga. A filial 398 tem grafia oficial Marangoni, diferente do cadastro Maragoni; conservar o endereço e registrar a divergência até revisão. A auditoria anterior encontrou 18 grupos homônimos com endereços distintos e nenhum par no endereço exato normalizado; não fundir por nome. A V27 adiciona unicidade de CNPJ completo, não da raiz empresarial.

Os 536 registros sem fonte correspondente e a divergência de CEP aparecem no CSV. Não se verificou CNPJ dos outros 718, estoque físico, fotos licenciadas, coordenadas ausentes ou horários de cada filial. A auditoria contém 665 lojas de MG, 47 ES, 15 BA e 1 PE; isso não equivale a cobertura nacional. Não se auditou toda empresa varejista do Brasil.

## Ofertas verificadas
Fonte: [página oficial de folhetos BH](https://www.supermercadosbh.com.br/folhetos), [PDF ES](https://stgrsbhprd.blob.core.windows.net/site-supermercados-bh/mov-folheto/01a27571-7a56-77c8-aefc-abdbfad6e344/1892da23-809b-40df-a8a7-ef168a425518.pdf), SHA256 `e7fc4924b9a7a30b87ba4db80acf99a6ae1ae9b78b0ec0f1f6c5b03a837ccca4`. A publicação indica todas as lojas nos municípios listados de ES, até 31/12/2026 ou enquanto houver estoque. O download do mesmo PDF foi reproduzido em 20/12/2026 00:11 (Brasília).

| Produto | Medida | GTIN | DE anunciado | POR oficial |
|---|---|---|---:|---:|
| Ketchup Heinz Tradicional | 397 g | 7896102503708 | R$ 14,98 | R$ 10,80 |
| Azeite Extra Virgem Gallo Clássico | 500 ml | 5601252231164 | R$ 31,90 | R$ 29,90 |
| Milho Verde Minas Mais | 170 g | 7898598211518 | R$ 2,98 | R$ 2,78 |
| Pêssego Especial Schramm em Calda | 450 g | 7896536500021 | R$ 12,28 | R$ 9,98 |
| Bombom Ferrero Rocher (8 un.) | 100 g | 7861002900117 | R$ 29,98 | R$ 24,98 |
| Molho de Tomate Heinz Tradicional | 240 g | 7896102503814 | R$ 2,98 | R$ 2,28 |

Os seis novos SKUs não estão entre os 212 GTINs ativos da auditoria. O encarte não imprime o GTIN; a correspondência é por marca, variante e embalagem visível/textual, com GTIN obtido em fontes de catálogo listadas no JSON. Confirmar código físico numa embalagem/cupom quando disponível. Não há foto oficial reutilizável cadastrada neste lote (imagem=NULL); não confundir foto do encarte, foto de catálogo e licença de uso. Os preços são regionais publicados, não seis observações físicas em cada filial. A carga limita-se aos dez IDs de Vitória com CNPJ e CEP previamente confirmados: 192, 193, 194, 395, 396, 397, 398, 399, 400, 450. O alcance do PDF é maior: 37 outras lojas BH ES cadastradas ainda aguardam confirmação de identidade. O preço DE não é uma observação de preço comum. As três mercadorias da lista original (creme de leite Nestlé, Passatempo e Nivea) não integram este encarte e continuam sem preço confirmado; adicione os seis produtos novos para exercitar comparação, promoções e histórico. Como vêm do mesmo encarte, os preços são iguais entre as dez unidades; não simulam economia entre redes. Nenhum preço comum foi inventado.

## Arquitetura
- `estabelecimentos.cnpj VARCHAR(14)`, formato numérico ou alfanumérico, único, opcional. Dígitos verificados na importação. DTOs de estabelecimento e proximidade expõem o campo somente para leitura; requisições comuns não editam CNPJ.
- `catalogo_oficial_evidencias`: fonte HTTPS, timestamp de coleta, chave SHA-256, detalhes, IDs de filial/produto/promoção/preço. Nada é associado só pelo nome.
- `promocoes` e `precos_observados` usam as tabelas existentes. Primeira observação documentada do encarte (não afirmar sua data original de início); fim local 31/12 às 23:59:59. Não recriar oferta já importada ou vencida. Preço comum só quando houver observação externa própria, com origem MANUAL no modelo existente e evidência que diferencie a origem oficial.
- Importador conserva coordenadas, endereço, IDs, imagem/descrição de produtos existentes e histórico; aborta divergência de identidade/GTIN/CNPJ; CEP só preenche vazio. Não reativa SKU desativado. Não escreve na produção automaticamente.
- Usar fonte física da filial ou escopo regional explicitamente informado (não preço online sem garantia de equivalência). Validade e estoque continuam sujeitos ao vendedor. Não converter a referência DE em preço manual.

## Aplicação no Windows (backend, não frontend)
1. Faça backup/restaurabilidade do banco e use staging primeiro. Abra PowerShell na raiz do repositório backend correto. Verifique `git status --short`, `git log -1 --oneline` e `Get-ChildItem src/main/resources/db/migration/V2*__*.sql`. Base esperada: V26 `indexar_precos_manuais_de_referencia`. Caso outro patch tenha ocupado V26/V27 ou criado CNPJ, interrompa antes de aplicar/deploy e reconcilie a migração e o contrato. Não modifique migrations já executadas.
2. Salve o patch na pasta de patches e confira/aplique localmente. Substitua o caminho se necessário:

```powershell
& {
  $patch = "C:\Git - Repository\Patches NuPrecin\patches\29b-catalogo-oficial-backend.patch"
  git apply --check --ignore-space-change --ignore-whitespace $patch
  if ($LASTEXITCODE -ne 0) { throw "A conferência falhou." }
  git apply --ignore-space-change --ignore-whitespace $patch
  if ($LASTEXITCODE -ne 0) { throw "Falha ao aplicar." }
  git --no-pager diff --check
  if ($LASTEXITCODE -ne 0) { throw "Problemas no diff." }
  py -3 -m unittest discover -s scripts/catalogo_oficial -p "test_*.py"
  if ($LASTEXITCODE -ne 0) { throw "Falha na validação Python." }
  .\mvnw.cmd test
  if ($LASTEXITCODE -ne 0) { throw "Falha nos testes Java." }
  git status --short
}
```

3. Inicie o backend em staging para o Flyway aplicar V27. Confirme V27 bem-sucedida em `flyway_schema_history`. Não aplique SQL de dados se não tiver essa migration. A rotina é separada do Flyway para não publicar preços expirados em cada instalação.
4. Configure conexão PostgreSQL do ambiente certo (variáveis PGHOST, PGPORT, PGDATABASE, PGUSER e senha solicitada pelo cliente; não cole credenciais no chat). Confirme banco e usuário reais. Em psql:

```sql
SELECT current_database(), current_user;
SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 5;
SELECT id, nome FROM usuarios WHERE ativo AND role='ADMIN';
```

5. Gere SQL de simulação com o **ID real** do administrador importador (não adivinhe):

```powershell
$idAdmin = Read-Host "ID do administrador importador"
py -3 scripts/catalogo_oficial/gerar_carga.py --usuario-importador-id $idAdmin --saida 29b-preview.sql
if ($LASTEXITCODE -ne 0) { throw "Falha ao gerar a simulação." }
psql -X -v ON_ERROR_STOP=1 -f 29b-preview.sql
if ($LASTEXITCODE -ne 0) { throw "A simulação falhou. Não aplique." }
```

A saída deve mostrar a quantidade por tipo e ROLLBACK. Esperado nesta fotografia da base: 39 CEPs, 10 CNPJs, 6 SKUs, 60 observações e 257 evidências; menos inserções podem ser corretas se o banco já tiver parte delas. Se data atual passar da vigência, nenhuma promoção deste lote será introduzida. Faça a revisão do CSV, inclusive os GTINs, antes de gerar o COMMIT.

6. Depois de revisar a simulação e escolher o banco autorizado:

```powershell
py -3 scripts/catalogo_oficial/gerar_carga.py --usuario-importador-id $idAdmin --saida 29b-aplicar.sql --aplicar
if ($LASTEXITCODE -ne 0) { throw "Falha ao gerar a carga." }
psql -X -v ON_ERROR_STOP=1 -f 29b-aplicar.sql
if ($LASTEXITCODE -ne 0) { throw "Falha na carga." }
```

Não versione os SQLs temporários ou informações de conexão. Verificação:

```sql
SELECT e.id, e.nome, e.cnpj, a.cep FROM estabelecimentos e JOIN enderecos a ON a.id=e.id_endereco WHERE e.cnpj IS NOT NULL ORDER BY e.id;
SELECT ev.id_estabelecimento, p.nome, p.codigo_de_barras, pr.preco_promocao, pr.data_fim, ev.fonte
FROM catalogo_oficial_evidencias ev JOIN promocoes pr ON pr.id=ev.id_promocao JOIN produtos p ON p.id=ev.id_produto
WHERE ev.tipo='PROMOCAO' AND pr.ativo AND pr.data_inicio<=now() AT TIME ZONE 'America/Sao_Paulo' AND pr.data_fim>=now() AT TIME ZONE 'America/Sao_Paulo'
ORDER BY p.nome,ev.id_estabelecimento;
```

7. Na aplicação: selecionar Vitória/ES, buscar pelos seis SKUs, adicionar à Minha Lista, conferir tag de promoção/valor em cada filial, detalhar preço/histórico, abrir comparação e melhor opção, salvar lista. Conferir que os outros produtos continuam sem preço confirmado. Confirmar que outras cidades não recebem preço de Vitória. Não deletar históricos antigos.

## Expansão nacional
A Receita Federal publica dados abertos de CNPJ: https://dados.gov.br/dados/conjuntos-dados/cadastro-nacional-da-pessoa-juridica---cnpj ; [layout](https://www.gov.br/receitafederal/dados/cnpj-metadados.pdf) ; [CNPJ alfanumérico](https://www.gov.br/receitafederal/pt-br/acesso-a-informacao/acoes-e-programas/programas-e-atividades/cnpj-alfanumerico).
Baixar os ZIPs de uma mesma competência oficial (Municípios, Estabelecimentos0–9, Empresas0–9) e conservá-los no computador. O cruzador lê arquivos em fluxo, sem descompactar toda a base. Só produz candidatos com endereço exato e situação ativa, enumera conflitos e não importa automaticamente.

```powershell
py -3 scripts/catalogo_oficial/cruzar_cnpj_rfb.py --diretorio "C:\Dados\CNPJ" --auditoria "C:\Dados\NuPrecin-Auditoria-Precos.json" --competencia 2026-12 --saida "29b-candidatos-rfb.csv"
```
Substituir competência pela que estiver oficialmente publicada. Conferir razão social, fantasia, endereço, CNAE e CNPJ com a rede; completar lote para uma nova importação revisada. O cruzador não foi executado integralmente sobre a RFB neste turno: os ZIPs nacionais não foram baixados; não reivindicar CNPJs não confirmados.

Para preço contínuo: usar encartes e catálogos oficiais específicos por filial ou região, integração autorizada de ERP/e-commerce, NFC-e válida com CNPJ emissor + GTIN/embalagem, e contribuições revisadas. Cada publicação precisa da URL, hash/arquivo, volume/unidade, condição comercial, data de coleta, vigência e cobertura, mantendo o vínculo com a filial. No futuro, fontes automatizadas devem respeitar direitos de acesso/licenças e permitir revisão de discrepâncias. Não existe fonte pública única que garanta todos os preços físicos nacionais em tempo real. Dados de CNPJ não fornecem preços ou coordenadas.

## Fontes cadastrais
- ABC: https://abcatacadoevarejo.com.br/pages/lojas (somente varejo e atacado; não postos/farmácias).
- Mart Minas: https://www.martminas.com.br/lojas/ e páginas individuais no CSV.
- Villefort: https://www.villefort.com.br/lojas .
- Vitória: https://licenca.vitoria.es.gov.br/web/RelatorioEstabelecimentosLicenciadosSEMUS.aspx (consulta anterior 19/12/2026). Não confundir licença com prova de estoque/valor.
- Consulte as fontes de GTIN e o PDF no lote JSON. Nenhum dado financeiro privado é necessário.

## Validação realizada
PostgreSQL 17.12 em instância descartável local, usando schema das migrações relevantes e fixture das 191 filiais (sem produção). Aplicação, rollback, 6 GTINs/60 ofertas/60 observações/257 evidências, nova execução sem duplicatas, conflito de endereço, administrador inválido, GTIN/CNPJ inválidos, vínculo ausente, valor não decimal e oferta vencida foram testados. A compilação completa Java/Spring não foi executada na revisão parcial do main; rode Maven no repositório inteiro antes do commit/deploy. O preço não foi conferido fisicamente na gôndola. A verificação visual deverá ser feita em staging com a API atualizada.

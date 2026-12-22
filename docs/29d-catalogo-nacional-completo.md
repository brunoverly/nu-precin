# NuPrecin — Patch 29d: catálogo fiscal nacional, auditoria e ofertas oficiais
**Competência RFB 2026-12; pesquisa 20/12/2026.** Complemento de 29b (V27) e 29c, baseado no backend `main` em `be360cb96f714b2c13242c5d8b03a54df8d7c62f`, verificado novamente em 20/12. Não altera o frontend nem aplica dados em produção. V28 adiciona uma tabela intermediária para a base oficial nacional, separada de `estabelecimentos`.

## 1. Resultado da coleta efetiva
- A partir do checkpoint 29c, concluídos os 21 ZIPs oficiais: Municípios, 10 Estabelecimentos e 10 Empresas. 74.791.846 linhas de estabelecimentos, 71.476.474 linhas de empresas, 5.572 municípios. 509.065 CNPJs ativos únicos nos CNAEs principais 4711301 (6.157 hipermercados), 4711302 (52.496 supermercados), 4712100 (450.412 minimercados/mercearias/armazéns). 479.732 raízes empresariais, todos os CNPJs selecionados com correspondência de razão social. Cobertura fiscal 27 UFs. Não inclui todas as empresas cuja atividade alimentar seja apenas secundária nem garante que todas sejam lojas físicas abertas.
- Base nacional em SQLite, arquivo CSV e manifesto com SHA-256 local de todos os ZIPs. A base contém apenas campos cadastrais empresariais pertinentes. Não inclui Sócios, CPF, telefone, e-mail, dados de clientes ou fotos. CEPs e CNPJs devem ser tratados como texto, com zeros iniciais.
- Segunda leitura dos dez ZIPs sem filtrar CNAE, restrita aos endereços auditados e ao diretório oficial BH; terceira leitura rápida das cinco raízes empresariais conhecidas para recuperar atividades atacadistas e abreviações. Total da auditoria: 550/728 CNPJs confirmados (27 anteriores, 523 novos), 178 pendentes (177 sem candidato seguro da rede, 1 com múltiplos CNPJs). 399 CEPs adicionais antes vazios recuperados; 25 CEPs divergentes registrados em evidência e não sobrescritos. Junto aos 54 CEPs recuperados por 29b/29c, expectativa de 453 CEPs preenchidos dos 589 ausentes na auditoria original, permanecendo 136. Não excluir, fundir ou mover cadastros por nome. O CNPJ completo é o identificador, não a raiz.
- Diretório oficial do Supermercados BH: 567 lojas, 477 correspondências exatas de endereço com as 494 da auditoria antes de ampliar de abreviações; tipo Varejo/Atacarejo fornecido pela rede. Grupo ABC publicou relatórios de 2026 com CNPJ por loja, incluindo Ituiutaba. A RFB confirma raízes 04641376 (BH), 04149637 (ABC), 04737552 (Mart Minas), 00070509 (Supernosso/Comercial Dahana), 03083231 (Villefort/CEMA). Filiais adquiridas cujo CNPJ ainda consta com outra rede são pendências, não trocas automáticas.
- Open Food Facts, arquivo oficial TSV mundial: 4.975.731 registros lidos, 38.744 produtos com etiqueta de comercialização no Brasil e GTIN estruturalmente válido, 98 GTINs coincidentes com a auditoria. Catálogo colaborativo sob ODbL, separado do backend; não afirmar origem fabril, certificação, foto licenciada ou preço. Fonte https://world.openfoodfacts.org/data; SHA-256 local do download 321237146a05b04dcdf228092d3603e5e8f394f6cc6b1f9bb3594b765dda0978. Validação integral de marca/variante/medida e compatibilidade de licença ainda exigidas.

### Ituiutaba/MG
| ID | Filial | CNPJ | CEP |
|---:|---|---|---|
| 170 | Supermercados BH Centro | 04.641.376/0398-57 | 38300-156 |
| 597 | Mart Minas | 04.737.552/0014-52 | RFB 38304-285; cadastro anterior 38300-001, preservado aguardando revisão |
| 690 | ABC Hiper | 04.149.637/0052-45 | 38307-113 |

### Preços comprovados
1. BH MG — folhetos físicos da segunda quinzena, válidos até 31/12/2026 ou estoque, separados Varejo (exceto atacado) e BH Atacado; preços por unidade, com DE/POR impresso, sem marcação de programa de fidelidade ou lote nos itens escolhidos. Diretório informa tipo da loja; RFB confirma CNPJ/endereço. 342 filiais MG (301 varejo, 41 atacarejo), seis produtos.
2. BH ES — ampliar o folheto 29b a 27 filiais adicionais com identidade verificável e cidade expressamente abrangida; não repetir as dez de Vitória do 29b. Seis produtos; 162 vínculos adicionais.
3. 2.214 promoções adicionais ao 29b (2.052 MG + 162 ES), em cinco lotes de no máximo 450 observações; 2.274 somando 60 do 29b. Nove GTINs distintos no conjunto 29d BH (seis do 29b + duas novas mercadorias + pizza já cadastrada); previstos 220 produtos ativos no fixture (212 antigos + 8 novos ao longo de 29b e 29d). Os valores são anúncios regionais explícitos vinculados a cada filial, não 2.214 medições independentes em gôndola. O encarte não imprime GTIN; correspondências marca/variante/embalagem verificadas com fontes de produto, incluindo fabricante Sadia, Minas Mais e Mega Chips. Não importar referência DE como observação manual.
4. Extrabom, três novas filiais de Vitória: Jardim Camburi (03.845.717/0005-56), Goiabeiras (03.845.717/0018-70), Praia do Suá (03.845.717/0016-09). Dir. oficial e RFB coincidem em endereço/CEP; nenhuma está na auditoria de 728. Encarte 17/12–27/12/2026 com essas lojas expressamente listadas, dois produtos coincidentes com BH ES. Registrar apenas preço SEM CLUBE, como observação atual comum, não o preço reduzido condicionado a programa. O preço anunciado não garante estoque ou valor na gôndola. Seis observações; preços Clube ficam de fora até o sistema representar a condição corretamente.

| Produto | BH MG DE/POR |
|---|---:|
| Milho Verde Minas Mais 170 g | 2,98 / 2,78 |
| Pêssego Especial Schramm 450 g | 11,48 / 10,48 |
| Molho Heinz Tradicional 240 g | 2,48 / 1,98 |
| Ervilha Minas Mais 170 g | 2,98 / 2,48 |
| Batata Palha Super Crok 300 g | 13,98 / 12,80 |
| Pizza Calabresa Sadia 460 g, GTIN 7893000632073 (ID 122) | 18,98 / 17,98 |

| Produto | BH ES promo | Extrabom ES sem clube |
|---|---:|---:|
| Azeite Gallo Extra Virgem Clássico 500 ml | 29,90 | 35,98 |
| Ketchup Heinz Tradicional 397 g | 10,80 | 14,99 |

O Extrabom também anuncia valores condicionados ao clube de R$27,98 e R$10,99, respectivamente; **não os publique como preço comum**. O preço sem clube é anunciado separadamente no mesmo encarte. A identidade dos três novos estabelecimentos é por CNPJ, e os IDs deverão ser obtidos da base após a criação, nunca adivinhados ou reaproveitados. O script permite grafia de exibição acentuada equivalente à fonte: Vitória, não VITORIA.

## 2. Arquivos e ordem de aplicação
- Aplique **29b → 29c → 29d** no backend, não no frontend. Se já aplicou parte, confirme com `git apply --reverse --check`. Verifique `git status --short`, `git log -1 --oneline` e as migrations. V26 prevista: indexar_precos_manuais_de_referencia, V27 do 29b, V28 do 29d. Se alguma versão já estiver ocupada por outra migration, pare e reconcilie antes de prosseguir. Não alterar migration aplicada.
- Rode Maven no repositório real; esta entrega valida o esquema e SQL em PostgreSQL 17 isolado, não o Spring inteiro. Backup verificável antes de staging; confirme o banco e o usuário. Homologar em staging antes de produção.

```powershell
$patch = "C:\Git - Repository\Patches NuPrecin\patches\29d-catalogo-nacional-completo.patch"
git apply --check --ignore-space-change --ignore-whitespace $patch
if ($LASTEXITCODE -ne 0) { throw "Patch não compatível." }
git apply --ignore-space-change --ignore-whitespace $patch
if ($LASTEXITCODE -ne 0) { throw "Falha ao aplicar." }
git --no-pager diff --check
if ($LASTEXITCODE -ne 0) { throw "Problemas no diff." }
py -3 -m unittest discover -s scripts/catalogo_nacional -p "test_*.py"
if ($LASTEXITCODE -ne 0) { throw "Falha nos testes." }
.\mvnw.cmd test
if ($LASTEXITCODE -ne 0) { throw "Falha Maven." }
git status --short
```

Suba somente staging para Flyway instalar V27 e V28; confira `flyway_schema_history`. Não colocar preço vigente em migration permanente. O banco local nacional vem em ZIP separado: extraia `rfb-2026-12-completa.sqlite`. Não é necessário baixar novamente os 6,9 GB. O CSV é para revisão humana e BI; no Excel, importar colunas como texto e não executar fórmulas externas. Os scripts não precisam de IA.

## 3. Importação nacional intermediária (opcional, independente da carga de preços)
A tabela `catalogo_nacional_rfb` armazena competência, CNPJ único naquela competência, razão social, fantasia, CNAE, endereço, UF, município, CEP, SHA-256, fonte, situação fiscal, status de revisão e ID de vínculo opcional. Não é consultada pelos endpoints existentes, não cria automaticamente 509.065 estabelecimentos no aplicativo. Isso evita exibir dados empresariais que não sejam lojas abertas. A carga por UF é idempotente, valida o checkpoint completo, usa 500 linhas por bloco, recusa conflito do mesmo snapshot e preserva decisões de revisão.

```powershell
$idAdmin = Read-Host "ID do administrador importador"
$base = "C:\Dados\NuPrecin\rfb-2026-12-completa.sqlite"
py -3 scripts/catalogo_nacional/importar_stage.py --banco $base --saida "C:\Dados\NuPrecin\rfb-preview" --uf GO MG ES --usuario-importador-id $idAdmin
```
Sem `--uf`, gera os 27 estados. Execute um SQL de simulação de cada vez com `psql -X -v ON_ERROR_STOP=1 -f ...`, verifique a saída e ROLLBACK. Após aprovar e confirmar staging, gerar com `--aplicar` em pasta nova. Essa opção gera SQL que termina em COMMIT; não executa diretamente. Não use ID fictício. Não versione SQLs de dados ou credenciais. Pode carregar o Brasil inteiro na tabela intermediária e promover as filiais verificadas em lotes menores pelo 29c.

```sql
SELECT competencia, uf, count(*) FROM catalogo_nacional_rfb GROUP BY competencia,uf ORDER BY uf;
SELECT count(*) FROM estabelecimentos;
```

## 4. Carga revisada de identidades e preços (somente staging/produção autorizada)
O guia 29b explica backup, parâmetros de conexão e como obter o ID real de admin. Execute os lotes 29b e 29c primeiro, conforme guias, para preservar ordem e controlar as divergências. O lote nacional 29d usa a identidade auditada original, sem mudar nome/endereço/coord. Sempre simular antes de COMMIT. A carga 29d de 523 novos CNPJs mantém o CEP anterior quando há conflito; a coluna `cep_rfb` guarda evidência. Não ajustar CEP automaticamente sem nova conferência.

```powershell
$dados = "scripts/catalogo_nacional/dados/29d"
$idAdmin = Read-Host "ID real do administrador importador"
py -3 scripts/catalogo_oficial/gerar_carga.py --lote "$dados/lote-rfb-auditoria.json" --usuario-importador-id $idAdmin --saida 29d-identidades-preview.sql
if ($LASTEXITCODE -ne 0) { throw "Falha ao gerar." }
psql -X -v ON_ERROR_STOP=1 -f 29d-identidades-preview.sql
```
Após revisão completa, regenerar com `--aplicar` e outro nome, executar no ambiente autorizado. Depois simular cada `lote-bh-ofertas-01.json` até `-05.json`; após validação, aplicar individualmente. Não renovar o prazo das promoções: se expiradas, o 29b ignora. Caso a base hoje não corresponda ao snapshot da auditoria, a validação de identidade aborta; gere auditoria nova.

```powershell
foreach ($lote in Get-ChildItem "$dados/lote-bh-ofertas-*.json") {
  $saida = "$($lote.BaseName)-preview.sql"
  py -3 scripts/catalogo_oficial/gerar_carga.py --lote $lote.FullName --usuario-importador-id $idAdmin --saida $saida
  if ($LASTEXITCODE -ne 0) { throw "Falha ao gerar $saida." }
  psql -X -v ON_ERROR_STOP=1 -f $saida
  if ($LASTEXITCODE -ne 0) { throw "Falha na simulação $saida." }
}
```

### 4.1. Extrabom: filiais novas, depois preços por CNPJ
```powershell
py -3 scripts/catalogo_nacional/publicar_filiais.py --revisado "$dados/extrabom-filiais-revisadas.csv" --usuario-importador-id $idAdmin --saida 29d-extrabom-filiais-preview.sql
psql -X -v ON_ERROR_STOP=1 -f 29d-extrabom-filiais-preview.sql
```
Após revisão, gerar versão COMMIT e executar. Rode auditoria atualizada da API do ambiente em que as três lojas foram criadas. CNPJ é exposto com V27/Java do 29b; não presumir IDs, inclusive porque sequências PostgreSQL podem avançar durante ROLLBACK. Depois:
```powershell
py -3 scripts/catalogo_nacional/feed_revisado.py --auditoria "C:\Dados\NuPrecin\auditoria-atual.json" --feed "$dados/extrabom-precos-sem-clube.csv" --lote 29d-extrabom-sem-clube --saida 29d-extrabom-lote.json
py -3 scripts/catalogo_oficial/gerar_carga.py --lote 29d-extrabom-lote.json --usuario-importador-id $idAdmin --saida 29d-extrabom-precos-preview.sql
psql -X -v ON_ERROR_STOP=1 -f 29d-extrabom-precos-preview.sql
```
Somente após validar o resultado, gerar e executar COMMIT. Os preços sem clube foram observados em 20/12 e valem como observação recente por sete dias, sem necessidade de adesão. Não renovar a data por reimportação. Oferta pública 17–27/12, condicionada a estoque; a carga expirada é ignorada. A nova filial não tem coordenadas, telefone ou imagem inventada.

### Verificação
```sql
SELECT count(*) FROM estabelecimentos WHERE cnpj IS NOT NULL;
SELECT count(*) FROM produtos WHERE ativo;
SELECT count(*) FROM promocoes WHERE ativo
AND data_inicio<=now() AT TIME ZONE 'America/Sao_Paulo'
AND data_fim>=now() AT TIME ZONE 'America/Sao_Paulo';
SELECT count(*) FROM precos_observados WHERE origem='MANUAL' AND observado_em>=now()-INTERVAL '7 days';
```
Fixture local: 728 existentes + 3 novas = 731 filiais; 550 CNPJs auditados + 3 = 553; 220 produtos (212+8), 2.274 promoções dos lotes (60+2.214), seis preços comuns novos, 2.280 observações novas no conjunto. O banco real possui dados históricos e condições diferentes; comparar usando evidências e não contar históricos como atuais. Na app, selecione Vitória/ES e busque azeite Gallo 500 ml ou Ketchup Heinz; preços BH e Extrabom sem clube podem ser diferentes. Em Ituiutaba, testar milho Minas Mais, ervilha, pizza Sadia e molho Heinz no BH. Não há preço oficial vigente confirmado do Mart Minas/ABC de Ituiutaba neste lote. Não há preço dos três produtos da lista inicial comprovado. Não forçar preços nem misturar produtos similares.

## 5. Fontes e limites
- RFB: https://arquivos.receitafederal.gov.br/index.php/s/YggdBLfdninEJX9 ; portal https://dados.gov.br/dados/conjuntos-dados/cadastro-nacional-da-pessoa-juridica---cnpj ; layout https://www.gov.br/receitafederal/dados/cnpj-metadados.pdf . A tabela intermediária não inclui todos os CNAEs secundários; os 509.065 são o universo filtrado. Sem coordenadas fiscais; geocodificação separada, sob fonte/licença própria.
- BH diretório oficial https://www.supermercadosbh.com.br/lojas ; consulta pública usada pelo site https://superbh.app/site-api/api/search/lojas?page=1&view=50&searchTerm= . Folhetos https://www.supermercadosbh.com.br/folhetos ; MG varejo https://stgrsbhprd.blob.core.windows.net/site-supermercados-bh/mov-folheto/01a2756d-391d-7aae-9183-9e0a2eb02e4c/f72d7acf-352b-4f68-9c2b-88ce74edf1e9.pdf ; atacado https://stgrsbhprd.blob.core.windows.net/site-supermercados-bh/mov-folheto/01a2756f-5050-7b37-acb4-f9236062edf9/22c1c670-f4bb-4ef0-936a-387da61db959.pdf ; ES fonte do 29b. Evidências hash e página em cada lote. Imagens de folhetos não são redistribuídas no pacote.
- ABC https://grupo.superabc.com.br/grupo-abc/marcas-e-negocios/supermercado.html?id=17&view=category ; diretório e CNPJ por filial.
- Extrabom Jardim Camburi https://www.extrabom.com.br/lojas/64-jardim-camburi/folheto/ ; página 1 https://www.extrabom.com.br/uploads/ofertas/20261216175320_thumb_campanha_7845_pagina_1.png e rodapé de abrangência/vigência página 4 https://www.extrabom.com.br/uploads/ofertas/20261216175400_thumb_campanha_7845_pagina_4.png . CNPJ e CEP também conferidos no RFB. Diretórios Goiabeiras e Praia do Suá nas planilhas.
- Produtos: https://www.sadia.com.br/produtos/lanches/pizza/pizza-calabresa-460g/ ; https://www.alimentosminasmais.com.br/produto.php?cat=13&id_prod=492&sub=26 ; https://www.alimentosminasmais.com.br/produto.php?cat=13&id_prod=493&sub=26 ; https://megachips.com.br/download/catalogo-mega-chips-2023.pdf .
- Procons de Vitória, Campina Grande e Feira de Santana publicam pesquisas, mas a data real da medição e a identificação de SKU/filial precisam ser verificadas: https://vitoria.es.gov.br/noticia/ceia-de-natal-diferenca-de-precos-entre-supermercados-pode-passar-de-r-13-mil-em-vitoria-57994 (medição 07–10/12, fora da janela comum de 7 dias); https://procon.campinagrande.pb.gov.br/pesquisa-do-procon-cg-identifica-diferencas-de-precos-de-ate-r-40-em-produtos-da-ceia-natalina/ (medição 14/12, mas não há vínculo dos SKUs e filiais no catálogo auditado). Não usar mínimos/máximos como valor de uma filial.
- Menor Preço Brasil/SEFAZ usa notas fiscais, mas não foi localizada autorização pública de exportação nacional irrestrita para aplicativos terceiros. GS1 API Provider exige plano/acesso. Integração futura por convênio, parceiro, NFC-e autorizada e contribuição. Open Prices não tinha preços recentes para publicação na pesquisa 29c. Não existe fonte pública única confirmada de todos os produtos, preços e estoques físicos no Brasil.
- Nenhuma publicação de dados produtivos foi executada nesta etapa. O stage V28 e os SQLs foram validados isoladamente; a mudança deve ser aplicada em staging pelo mantenedor.


## 6. Testes executados
- 15 testes automatizados Python aprovados (29c + 29d).
- PostgreSQL 17 descartável: sequência 29b/29c/29d com fixture de 728 filiais e 212 produtos, rollback, conflitos, 550 CNPJs confirmados, 3 novas filiais e 2.280 observações; reimportação sem duplicatas.
- Importação integral da V28 por UF: 509.065 candidatos, 27 UFs, nenhum estabelecimento publicado extra; 731 mantidos no cenário local. Tempo de carga local 34,4 s, não garantia de tempo no servidor real.
- As migrações relevantes e o SQL foram testados, mas o Maven/Spring e a UI precisam ser homologados no repositório e ambiente reais.

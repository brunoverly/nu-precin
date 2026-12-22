# NuPrecin — Patch 29c: coleta nacional retomável e importação revisada
**20/12/2026 — complemento do Patch 29b (V27).** Não altera frontend, nem expõe dados privados, nem executa SQL automaticamente. Não cria nova migration; reutiliza as evidências, CNPJ único e precos_observados já previstos no 29b. O patch 29b não precisa estar aplicado para pesquisar; é necessário para publicar dados no PostgreSQL.

## Trabalho realizado
- Manifesto obtido diretamente da pasta pública da Receita Federal em dezembro de 2026: 37 arquivos ZIP publicados; o importador seleciona 21 (Municípios, Estabelecimentos0–9, Empresas0–9), 6.897.789.510 bytes compactados. Não baixa Sócios, Simples, dados de contato ou CPF.
- Municípios.zip e Estabelecimentos7.zip baixados integralmente, verificados pelo tamanho do manifesto e SHA-256 local, lidos até o CRC do ZIP. 4.753.435 linhas de estabelecimentos lidas; 30.382 candidatos ativos de 27 UFs, CNAEs principais 4711301 (hipermercados), 4711302 (supermercados) e 4712100 (minimercados/mercearias/armazéns). Não é total nacional e CNAE não garante loja aberta ao público, estoque ou funcionamento hoje.
- 29 correspondências de endereço único com a auditoria. 17 CNPJs novos e 15 CEPs ausentes confirmados pelo CNPJ raiz/nome fantasia da rede e endereço; todos ativos no snapshot de dezembro. Mais 1 já confirmado no 29b, 1 conflito de CEP com 29b (Mart Minas Ibirité ID 534: 32423535 na RFB vs. 32400000 no 29b) e 10 casos sem identidade de rede confirmada, preservados para revisão. A raiz BH 04641376, Villefort 03083231 e Mart Minas 04737552 está atestada por outros registros com nome fantasia no mesmo arquivo. Não confundir raiz com identificador da filial completa.
- O JSON `lote-rfb-2026-12-parcial.json` contém os 17 vínculos seguros, com os dados de identidade originais da auditoria preservados; 29b gera/valida o SQL. Nenhum preço foi inserido nesta parte. Após ambas as cargas, previsão de 27 CNPJs e 54 CEPs ausentes recuperados (se banco mantiver a fotografia da auditoria).
- Open Food Facts: consulta oficial por países de comercialização retornou 39.182 produtos informados, amostra de 30 registros. Não são todos verificados; não considerar país de venda como país de fabricação. Open Prices: consulta do dataset por BRL trouxe 95 registros, 94 identificados em locais do Brasil, mais recente em 10/12/2026. Nenhum preço novo foi liberado para publicação: a aplicação considera preço comum recente até sete dias; nenhuma identidade CNPJ/GTIN/prova foi automaticamente confirmada. As amostras são separadas, sob ODbL, não integrantes do banco proprietário. Não há autorização para copiar fotos.
- Testes: 8 unitários Python; leitura de arquivo oficial de 335.913.355 bytes; geração de lote e validação; PostgreSQL 17 local descartável: rollback, aplicação de 17 vínculos, reexecução idempotente, criação de uma filial revisada em fixture e bloqueio de administrador inválido. Não houve acesso de escrita à produção.

## 1. Instalação local do código (não publica dados)
Abra PowerShell na raiz do backend. Execute inicialmente o Patch 29b seguindo o guia anterior; antes de deploy, confirme migration V27. Aplique este complemento depois.

```powershell
$patch = "C:\Git - Repository\Patches NuPrecin\patches\29c-catalogo-nacional-retomavel.patch"
git apply --check --ignore-space-change --ignore-whitespace $patch
if ($LASTEXITCODE -ne 0) { throw "Conferência falhou." }
git apply --ignore-space-change --ignore-whitespace $patch
if ($LASTEXITCODE -ne 0) { throw "Falha ao aplicar." }
git --no-pager diff --check
if ($LASTEXITCODE -ne 0) { throw "Problemas no diff." }
py -3 -m unittest discover -s scripts/catalogo_nacional -p "test_*.py"
if ($LASTEXITCODE -ne 0) { throw "Falha nos testes." }
git status --short
```

Python 3.10+ apenas biblioteca padrão para RFB, NFC-e XML, CSV e geração de SQL. Não precisa de credenciais de IA. Para ler Parquet de Open Prices, instalar `pyarrow` em ambiente virtual conforme sua documentação. Banco PostgreSQL e Maven devem ser testados no backend completo antes de deploy.

## 2. Continue o download sem IA
Extraia o arquivo `29c-rfb-parcial.sqlite` do pacote para uma pasta de trabalho separada do Git, por exemplo `C:\Dados\NuPrecin\rfb-2026-12\rfb.sqlite`. Ele já contém o checkpoint de duas partes e 30.382 filiais candidatas; não precisa baixar de novo Estabelecimentos7.zip nem Municípios.zip. A amostra CSV tem as mesmas linhas, sem dados de sócios ou contatos. Abra CSV usando importação como texto (CNPJ e CEP mantêm zeros iniciais; não executar fórmulas vindas de campos externos).

```powershell
$dir = "C:\Dados\NuPrecin\rfb-2026-12"
$auditoria = "C:\Dados\NuPrecin\NuPrecin-Auditoria-Precos.json"
py -3 scripts/catalogo_nacional/rfb.py --diretorio "$dir\zips" --banco "$dir\rfb.sqlite" --baixar --max-arquivos 2 --exportar "$dir\candidatos.csv" --auditoria $auditoria
```

Ajuste o caminho da auditoria para seu arquivo. Repita o comando quando desejar, ou aumente `--max-arquivos` até 21. O importador valida o tamanho, registra SHA256 e linhas processadas, lê em fluxo, usa transação SQLite por arquivo, e não repete partes concluídas. Se interromper Ctrl+C, uma extração incompleta é revertida; o download parcial pode continuar via HTTP Range quando o servidor oferece suporte; caso contrário a parte é baixada de novo. Sem `--baixar` só lê ZIPs locais. Se o servidor retornar erro, aguarde e repita mais tarde; sem tentativas ilimitadas. A série Empresas só é processada após os dez Estabelecimentos, para cruzar razão social por raiz. Guarde espaço livre suficiente (recomendação 15 GB ou mais). Nunca versionar ZIPs, SQLite ou dumps de cadastro no Git. A base inicial é de todas as UFs; para pesquisar uma única UF use outro banco local e `--uf GO`, por exemplo. Mesmo filtrando uma UF, os ZIPs nacionais continuam grandes.

Para outra competência mensal:
```powershell
py -3 scripts/catalogo_nacional/gerar_manifesto.py --saida "C:\Dados\NuPrecin\novo-manifesto.json"
```
Use `--manifesto` e um **novo banco local** com arquivos daquela publicação. Não misture meses. Compare alterações de situação cadastral, endereço e nome; não excluir/desativar automaticamente cadastro existente, preços ou histórico.

## 3. Publicação de filiais
Primeiro, revisão de CSV. O cruzamento por endereço exato é candidato, não prova de que uma loja continua operando. O CNPJ completo, não o nome e não a raiz, identifica a filial. Não juntar CNPJs diferentes.

### 3.1 Carga parcial dos 17 vínculos já validados
Com 29b/V27 aplicado no staging e seu ID real de administrador importador:
```powershell
$idAdmin = Read-Host "ID do administrador importador"
py -3 scripts/catalogo_oficial/gerar_carga.py --lote scripts/catalogo_nacional/lote-rfb-2026-12-parcial.json --usuario-importador-id $idAdmin --saida 29c-preview.sql
if ($LASTEXITCODE -ne 0) { throw "Falha na geração." }
psql -X -v ON_ERROR_STOP=1 -f 29c-preview.sql
```
Gerar novamente com `--aplicar` e outro nome apenas após conferir rollback, backup e banco de staging correto. Não usar ID fictício. O lote 29b deve ser simulado separadamente, inclusive os preços vigentes.

### 3.2 Novas filiais nacionais e novos vínculos
No CSV exportado, somente após conferência documental, preencher coluna `decisao` com CRIAR ou VINCULAR. Para VINCULAR incluir coluna `id_vincular` com um dos IDs candidatos; a publicação é conservadora e recusa diferenças no endereço escrito, inclusive abreviações, caso em que se deve usar o lote de vínculo do 29b com os campos originais da auditoria e evidências. Para CRIAR, confirmar que a loja não está cadastrada com endereço variante. Se nome fantasia/razão social, endereço, número, bairro e CEP estiverem incompletos, não publicar. Importador recusa CNPJ duplicado e endereço existente com CEP+número ou logradouro+número; revisão humana continua necessária para grafias diferentes. Todos os registros permanecem pendentes até decisão. Não usar CRIAR indiscriminadamente. Processar no máximo 500 decisões por SQL.
```powershell
py -3 scripts/catalogo_nacional/publicar_filiais.py --revisado "$dir\candidatos-revisados.csv" --usuario-importador-id $idAdmin --saida 29c-filiais-preview.sql
psql -X -v ON_ERROR_STOP=1 -f 29c-filiais-preview.sql
```
O comando apenas gera SQL, que termina em ROLLBACK; a execução psql precisa apontar para staging autorizado. Com revisão e backup, gerar a versão COMMIT com `--aplicar`. Não fornece coordenadas nem fotos falsas, e telefone fica vazio se não confirmado. Não afirma que registro RFB é loja efetivamente aberta.

## 4. Produtos e preços
- [Open Food Facts, dados](https://world.openfoodfacts.org/data), TSV oficial compactado: https://static.openfoodfacts.org/data/en.openfoodfacts.org.products.csv.gz . Base ODbL (atribuição, compartilhamento conforme licença). A licença de fotos é separada. Manter dados de fonte aberta em exportação separada até verificar compatibilidade da licença do NuPrecin; nenhum dado colaborativo no patch é gravado automaticamente.
```powershell
py -3 scripts/catalogo_nacional/fontes.py off --entrada "C:\Dados\produtos.csv.gz" --saida "C:\Dados\produtos-candidatos.csv"
```
Filtra en:brazil e dígito GTIN, não usa prefixo 789/790 como prova de fabricação/venda brasileira.
- [Open Prices dataset](https://huggingface.co/datasets/openfoodfacts/open-prices), [documentação](https://github.com/openfoodfacts/open-prices/blob/main/docs/guides/data.md): baixar Parquet correspondente. `pip install pyarrow` em ambiente virtual local e executar:
```powershell
py -3 scripts/catalogo_nacional/fontes.py open-prices --entrada "C:\Dados\prices.parquet" --saida "C:\Dados\precos-candidatos.csv"
```
Filtra país BR, moeda BRL, GTIN e prova. CNPJ permanece vazio; OSM não comprova CNPJ.
- NFC-e, XML de cupons disponibilizados com autorização:
```powershell
py -3 scripts/catalogo_nacional/fontes.py nfce --entrada "C:\Dados\cupons-autorizados" --saida "C:\Dados\cupons-candidatos.csv"
```
Verifica modelo 65, ambiente produção, protocolo 100 declarado, CNPJ emissor e GTIN. Não verifica assinatura ou autorização remota; confira cada prova fiscal antes de aprovar. Não armazena CPF/destinatário/chave de acesso no CSV, nem publica XML. Desconto/preço unitário e unidade comercial exigem revisão.
- Feed de parceiro autorizado, encarte oficial, ou candidato revisado: preencher `modelo-feed-revisado.csv`, com nome, marca, descrição, quantidade, G/ML/UN, categoria real do backend, fonte HTTPS do produto, preço unitário BRL, CNPJ, fonte filial, fonte preço, hash do artefato, data com fuso, condição comercial. Para catálogo sem preço, deixar valor em branco. Não atribuir preço de catálogo a filial incerta. Promoção exige período e preço original documentados. Em preço comum, `condicao_confirmada=SIM` só após conferir que é preço unitário sem condição.
```powershell
py -3 scripts/catalogo_nacional/feed_revisado.py --auditoria "C:\Dados\auditoria-atual.json" --feed "C:\Dados\feed-revisado.csv" --lote "29c-feed-001" --saida "C:\Dados\lote-001.json"
```
O conversor exige CNPJ completo presente na auditoria atual, GTIN válido, revisão APROVAR e confirmação da licença para OFF/Open Prices. Usar o gerador do 29b para emitir SQL de simulação. Não estender datas de observações antigas; não deixar preço comum de nota fiscal virar promoção com validade fictícia.

## 5. Fontes oficiais e bloqueios
- RFB: https://arquivos.receitafederal.gov.br/index.php/s/YggdBLfdninEJX9 e https://dados.gov.br/dados/conjuntos-dados/cadastro-nacional-da-pessoa-juridica---cnpj ; layout https://www.gov.br/receitafederal/dados/cnpj-metadados.pdf .
- GS1: https://portalapi.gs1br.org/pageApiProvider — plano/credenciais autorizadas, não há carga pública irrestrita do Cadastro Nacional de Produtos.
- Menor Preço Brasil: https://www.sef.sc.gov.br/servicos/instalar-o-aplicativo-menor-preco-brasil e https://www.procergs.rs.gov.br/politica-de-privacidade-mpbr — consulta pública por app, login Gov.br, dados de NF-e/NFC-e. Não foi encontrada API pública de importação em massa/redistribuição; não contornar autenticação. Solicitar formalmente acesso autorizado à PROCERGS/SEFAZ e confirmar cobertura, contrato e retenção.
- Open Food Facts/Open Prices são fontes de terceiros colaborativas, não catálogo da Receita nem garantia de preço oficial de loja. O pacote contém amostras separadas com a origem, sob ODbL. Não foram importadas no backend.
- Não existe uma fonte única confirmada com todos os preços, produtos e supermercados brasileiros em tempo real. RFB fornece cadastro, não estoque, preço ou catálogo. Os 19 ZIPs restantes não foram processados nesta etapa; o importador local retoma sem IA.

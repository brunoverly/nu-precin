# 30b — preços fiscais de referência sem quebrar a aplicação atual

Depende de V29 (30a). Não altera a consulta do comparativo de promoções. Não transforma nota fiscal em oferta válida no futuro.

- `GET /v1/precos?origem=CUPOM`: histórico filtrado.
- `GET /v1/precos/atuais?origem=CUPOM`: última observação fiscal por produto e filial ativos, apenas unidade comercial UN, até 7 dias (168h), sem dados futuros.
- `GET /v1/precos/atuais?origem=REFERENCIA`: mesma regra, combinando MANUAL e CUPOM por UN, sem perder isolamento produto + estabelecimento. Mais recente pela data original; desempate por ID. Filtro idUsuario aplicado ao vencedor.
- `GET /v1/precos/atuais` sem origem continua **MANUAL**: o frontend existente rejeita qualquer outra origem nesse contrato. Essa compatibilidade evita que a lista inteira deixe de carregar. A próxima atualização frontend deve pedir REFERENCIA, tratar CUPOM como origem distinta, mostrar data/autor e unidade, não confundir com promoção. O histórico geral inclui CUPOM e devolve quantidade/unidade; não expor chave fiscal nem dados do consumidor.
- KG/G/L/ML ficam no histórico, sem converter para preço da embalagem. A comparação por medida exige contrato específico.
- `POST /v1/precos` permanece MANUAL; não permite que um cliente se atribua origem CUPOM.
- Lotes de encarte 29b–29e continuam evidenciados e restritos por filial e vigência. RFB não fornece preços; as redes têm preços por loja. Não há cobertura oficial ilimitada nacional em uma API aberta. Menor Preço Brasil/Nota Gaúcha: FAQ confirma que a base não é compartilhada para outros usos, consulte https://nfg.sefaz.rs.gov.br/site/duvidas.aspx?a=a_empresa. Buscar parcerias autorizadas; sem copiar preços do e-commerce para as lojas físicas.

## Validação e commit
Aplicar 30b após commit 30a. `git diff --check`; `./mvnw.cmd test` em Windows (`.\mvnw.cmd test`). Homologação: migrations V29/V30, consultar os três modos antes e depois de um cupom de compra real. Confirmar repetição não cria preços duplicados, comparação entre filiais distintas, unidade e data. Só então habilitar UF testada.

`git add -- src/main/java/br/com/anima/nuPrecin/preco src/main/resources/db/migration/V30__indexar_precos_fiscais_referencia.sql src/test/java/br/com/anima/nuPrecin/preco/PrecoObservadoTest.java docs/30b-precos-fiscais-referencia.md`; `git diff --cached --check`; `git commit -m "feat(prices): consultar preços fiscais e manuais por filial"`.

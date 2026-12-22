# 29e — segunda revisão da identificação de filiais

Base de comparação: 728 estabelecimentos da auditoria original e lote 29d. 43 novos CNPJs completos, não previamente vinculados, localizados na base RFB 2026-12 em mesma cidade/UF e número, com logradouro equivalente por revisão de abreviações, grafia ou tipo de via. 593/728 (81,5%) com identificação proposta; 135 pendentes. 37 CEPs antes ausentes podem ser preenchidos. Nenhum registro existente é excluído, nenhum preço é acrescentado. O lote conserva o endereço anterior e registra o endereço fiscal como evidência. RFB é cadastro, não prova operação/estoque atual.

Não vincular candidatos com número diferente, duas empresas plausíveis, CNPJ já usado ou endereço incompleto. Exemplo: Serra/ES ID186, dois CNPJs BH no mesmo número. Solicitar DANFE NFC-e de compra real ou documentação oficial da filial; não inventar dados. A API traz 728 registros ativos, não prova que todos sejam filiais distintas.

## Execução local após as migrações 29b–29d

1. Rodar `py -3 -m unittest discover -s scripts/catalogo_nacional -p "test_29e.py" -v`.
2. Obter ID real de administrador ativo e backup em homologação.
3. `py -3 scripts/catalogo_oficial/gerar_carga.py --lote scripts/catalogo_nacional/dados/29e/lote-29e-revisao.json --usuario-importador-id ID_REAL --saida preview-29e.sql`.
4. `psql -X -v ON_ERROR_STOP=1 -f preview-29e.sql` (ROLLBACK padrão).
5. Conferir diferenças e quantidade. Gerar novamente com `--aplicar` para produzir COMMIT, executar apenas após validação da homologação e autorização de atualização.
6. Git: `git add -- docs/29e-revisao-filiais.md scripts/catalogo_nacional/dados/29e scripts/catalogo_nacional/test_29e.py`; `git diff --cached --check`; `git commit -m "data(catalog): revisar 43 identidades fiscais de filiais"`.

Não aplicar lotes de ofertas expirados como vigentes. Não apagar preço histórico. O script de carga rejeita alteração de cadastro desde a auditoria, CNPJ já utilizado e CEP divergente.

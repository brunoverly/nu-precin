-- Inclui somente CUPOM por unidade comercial UN nas consultas de referência.
CREATE INDEX idx_preco_cupom_un_produto_loja_data
 ON precos_observados(id_produto,id_estabelecimento,observado_em DESC,id DESC)
 WHERE origem='CUPOM' AND unidade='UN';

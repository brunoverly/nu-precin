-- Depende da identidade única da V27 e do catálogo de revisão V28.
ALTER TABLE estabelecimentos ALTER COLUMN telefone DROP NOT NULL,
    ADD CONSTRAINT uq_estabelecimento_id_cnpj UNIQUE (id,cnpj);
ALTER TABLE produtos ALTER COLUMN marca DROP NOT NULL, ALTER COLUMN codigo_de_barras DROP NOT NULL;

CREATE TABLE cupons_importados (
    chave VARCHAR(44) PRIMARY KEY CHECK (chave ~ '^[0-9]{6}[A-Z0-9]{12}[0-9]{26}$'),
    cnpj VARCHAR(14) NOT NULL CHECK (cnpj ~ '^[A-Z0-9]{12}[0-9]{2}$' AND substring(chave from 7 for 14)=cnpj),
    emitido_em TIMESTAMPTZ NOT NULL,
    id_usuario BIGINT NOT NULL REFERENCES usuarios(id),
    id_estabelecimento BIGINT NOT NULL REFERENCES estabelecimentos(id),
    produtos_criados INTEGER NOT NULL DEFAULT 0 CHECK (produtos_criados >= 0),
    precos_registrados INTEGER NOT NULL DEFAULT 0 CHECK (precos_registrados >= 0),
    UNIQUE (chave,id_estabelecimento),
    FOREIGN KEY (id_estabelecimento,cnpj) REFERENCES estabelecimentos(id,cnpj)
);
-- Código interno da loja pertence ao CNPJ COMPLETO; não é GTIN.
CREATE TABLE cupons_sku_produto (
    cnpj VARCHAR(14) NOT NULL REFERENCES estabelecimentos(cnpj),
    codigo VARCHAR(100) NOT NULL,
    id_produto BIGINT NOT NULL REFERENCES produtos(id),
    unidade VARCHAR(20) NOT NULL CHECK (unidade IN ('UN','KG','G','L','ML')),
    nome VARCHAR(250) NOT NULL,
    PRIMARY KEY (cnpj,codigo)
);
CREATE INDEX idx_cupom_sku_produto ON cupons_sku_produto(id_produto);
ALTER TABLE precos_observados
    ALTER COLUMN valor TYPE NUMERIC(21,10),
    ADD COLUMN chave_cupom VARCHAR(44),
    ADD COLUMN item_cupom INTEGER,
    ADD COLUMN quantidade NUMERIC(19,6),
    ADD COLUMN unidade VARCHAR(20),
    ADD CONSTRAINT fk_preco_cupom_filial FOREIGN KEY (chave_cupom,id_estabelecimento)
         REFERENCES cupons_importados(chave,id_estabelecimento),
    ADD CONSTRAINT uq_preco_cupom_item UNIQUE (chave_cupom,item_cupom),
    DROP CONSTRAINT ck_preco_observado_promocao;
ALTER TABLE precos_observados
    ADD CONSTRAINT ck_preco_observado_promocao CHECK (
        (origem IN ('MANUAL','CUPOM') AND id_promocao IS NULL AND preco_original IS NULL
           AND inicio_vigencia IS NULL AND fim_vigencia IS NULL AND NOT enquanto_durar_estoque)
        OR (origem='PROMOCAO' AND id_promocao IS NOT NULL
           AND preco_original IS NOT NULL AND preco_original >= valor AND inicio_vigencia IS NOT NULL
           AND ((fim_vigencia IS NULL AND enquanto_durar_estoque)
              OR (fim_vigencia IS NOT NULL AND inicio_vigencia<=fim_vigencia)))),
    ADD CONSTRAINT ck_preco_observado_dados_fiscais CHECK (
        (origem='CUPOM' AND chave_cupom IS NOT NULL AND item_cupom IS NOT NULL AND item_cupom>0
           AND quantidade IS NOT NULL AND quantidade>0 AND unidade IS NOT NULL AND unidade IN ('UN','KG','G','L','ML'))
        OR (origem<>'CUPOM' AND chave_cupom IS NULL AND item_cupom IS NULL AND quantidade IS NULL AND unidade IS NULL));

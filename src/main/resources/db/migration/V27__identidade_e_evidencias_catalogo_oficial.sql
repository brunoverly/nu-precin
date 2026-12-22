-- Compatível com CNPJ numérico e alfanumérico (RFB, julho/2026).
ALTER TABLE estabelecimentos ADD COLUMN cnpj VARCHAR(14);
ALTER TABLE estabelecimentos
    ADD CONSTRAINT ck_estabelecimento_cnpj_formato CHECK (cnpj IS NULL OR cnpj ~ '^[A-Z0-9]{12}[0-9]{2}$'),
    ADD CONSTRAINT uq_estabelecimento_cnpj UNIQUE (cnpj);

-- Evidência independente do cadastro. Não confundir preço anunciado com estoque confirmado.
CREATE TABLE catalogo_oficial_evidencias (
    chave CHAR(64) PRIMARY KEY CHECK (chave ~ '^[0-9a-f]{64}$'),
    tipo VARCHAR(20) NOT NULL CHECK (tipo IN ('FILIAL','PRODUTO','PROMOCAO','PRECO_MANUAL')),
    id_estabelecimento BIGINT REFERENCES estabelecimentos(id),
    id_produto BIGINT REFERENCES produtos(id),
    id_promocao BIGINT UNIQUE REFERENCES promocoes(id),
    id_preco_observado BIGINT UNIQUE REFERENCES precos_observados(id),
    fonte TEXT NOT NULL CHECK (fonte LIKE 'https://%'),
    coletado_em TIMESTAMPTZ NOT NULL,
    registrado_em TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    detalhes JSONB NOT NULL CHECK (jsonb_typeof(detalhes) = 'object'),
    CONSTRAINT ck_evidencia_catalogo_data CHECK (coletado_em <= registrado_em),
    CONSTRAINT ck_evidencia_catalogo_vinculos CHECK (
        (tipo='FILIAL' AND id_estabelecimento IS NOT NULL AND id_produto IS NULL AND id_promocao IS NULL AND id_preco_observado IS NULL)
        OR (tipo='PRODUTO' AND id_estabelecimento IS NULL AND id_produto IS NOT NULL AND id_promocao IS NULL AND id_preco_observado IS NULL)
        OR (tipo='PROMOCAO' AND id_estabelecimento IS NOT NULL AND id_produto IS NOT NULL AND id_promocao IS NOT NULL AND id_preco_observado IS NOT NULL)
        OR (tipo='PRECO_MANUAL' AND id_estabelecimento IS NOT NULL AND id_produto IS NOT NULL AND id_promocao IS NULL AND id_preco_observado IS NOT NULL)
    )
);
CREATE INDEX idx_catalogo_evidencia_filial ON catalogo_oficial_evidencias(id_estabelecimento);
CREATE INDEX idx_catalogo_evidencia_produto ON catalogo_oficial_evidencias(id_produto);

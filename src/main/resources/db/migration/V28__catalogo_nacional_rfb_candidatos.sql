-- Cadastro nacional separado do catálogo publicado; não altera os estabelecimentos atuais.
CREATE TABLE catalogo_nacional_rfb (
    competencia VARCHAR(7) NOT NULL CHECK (competencia ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
    cnpj VARCHAR(14) NOT NULL CHECK (cnpj ~ '^[A-Z0-9]{12}[0-9]{2}$'),
    matriz_filial VARCHAR(1),
    razao_social TEXT NOT NULL,
    fantasia TEXT,
    cnae VARCHAR(7) NOT NULL CHECK (cnae IN ('4711301','4711302','4712100')),
    logradouro TEXT,
    numero TEXT,
    complemento TEXT,
    bairro TEXT,
    cep VARCHAR(8),
    uf VARCHAR(2) NOT NULL CHECK (uf IN ('AC','AL','AP','AM','BA','CE','DF','ES','GO','MA','MT','MS','MG','PA','PB','PR','PE','PI','RJ','RN','RS','RO','RR','SC','SP','SE','TO')),
    municipio_codigo VARCHAR(10) NOT NULL,
    cidade TEXT NOT NULL,
    arquivo VARCHAR(40) NOT NULL,
    sha256 CHAR(64) NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    fonte TEXT NOT NULL CHECK (fonte LIKE 'https://arquivos.receitafederal.gov.br/%'),
    situacao_cadastral VARCHAR(2) NOT NULL DEFAULT '02' CHECK (situacao_cadastral='02'),
    revisao VARCHAR(20) NOT NULL DEFAULT 'PENDENTE' CHECK (revisao IN ('PENDENTE','VINCULADO','IGNORADO')),
    id_estabelecimento BIGINT REFERENCES estabelecimentos(id),
    importado_em TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_catalogo_nacional_rfb PRIMARY KEY (competencia,cnpj),
    CONSTRAINT ck_catalogo_nacional_vinculo CHECK ((revisao='VINCULADO')=(id_estabelecimento IS NOT NULL))
);
CREATE INDEX idx_catalogo_nacional_regiao ON catalogo_nacional_rfb(competencia,uf,cidade);
CREATE INDEX idx_catalogo_nacional_cnpj ON catalogo_nacional_rfb(cnpj);

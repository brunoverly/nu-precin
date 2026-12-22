-- Executado somente pelo SQL gerado; a tabela temporária _np_lote é obrigatória.
-- Bloqueia alteracoes concorrentes durante a conferência/gravacao; timeout curto.
LOCK TABLE estabelecimentos, enderecos, produtos, promocoes, precos_observados, catalogo_oficial_evidencias IN SHARE ROW EXCLUSIVE MODE;
DO $carga$
DECLARE
    f jsonb; p jsonb; o jsonb; lote jsonb; admin_id bigint;
    branch_id bigint; product_id bigint; promo_id bigint; price_id bigint;
    found_count integer; row_product produtos%ROWTYPE;
    branch_cnpj text; actual_cep text;
    inserted_products int := 0; inserted_prices int := 0; skipped_prices int := 0;
    filled_ceps int := 0; filled_cnpjs int := 0;
    ts timestamptz; fim timestamptz; source_key text;
BEGIN
    SELECT doc, admin INTO STRICT lote, admin_id FROM _np_lote;
    PERFORM 1 FROM usuarios WHERE id=admin_id AND ativo AND role='ADMIN' FOR SHARE;
    IF NOT FOUND THEN RAISE EXCEPTION 'ID do importador não é administrador ativo'; END IF;

    FOR f IN SELECT value FROM jsonb_array_elements(lote->'filiais') LOOP
        branch_id := (f->>'id')::bigint;
        SELECT e.cnpj, a.cep INTO branch_cnpj, actual_cep
        FROM estabelecimentos e JOIN enderecos a ON a.id=e.id_endereco
        WHERE e.id=branch_id AND e.ativo
          AND e.id_endereco=(f->>'id_endereco')::bigint
          AND e.nome IS NOT DISTINCT FROM f->>'nome'
          AND a.logradouro IS NOT DISTINCT FROM f->>'logradouro'
          AND a.numero IS NOT DISTINCT FROM f->>'numero'
          AND a.bairro IS NOT DISTINCT FROM f->>'bairro'
          AND a.cidade IS NOT DISTINCT FROM f->>'cidade'
          AND a.estado IS NOT DISTINCT FROM f->>'uf'
        FOR UPDATE OF e,a;
        IF NOT FOUND THEN RAISE EXCEPTION 'Filial % diverge da identidade auditada; conferir antes de continuar',branch_id; END IF;

        IF f->>'cep' IS NOT NULL THEN
            IF nullif(btrim(actual_cep),'') IS NOT NULL AND regexp_replace(actual_cep,'[^0-9]','','g')<>f->>'cep' THEN
                RAISE EXCEPTION 'CEP divergente na filial %',branch_id;
            END IF;
            IF nullif(btrim(actual_cep),'') IS NULL THEN
                UPDATE enderecos SET cep=f->>'cep' WHERE id=(f->>'id_endereco')::bigint;
                filled_ceps:=filled_ceps+1;
            END IF;
        END IF;
        IF f->>'cnpj' IS NOT NULL THEN
            IF branch_cnpj IS NOT NULL AND branch_cnpj<>f->>'cnpj' THEN RAISE EXCEPTION 'CNPJ divergente na filial %',branch_id; END IF;
            IF EXISTS (SELECT 1 FROM estabelecimentos WHERE cnpj=f->>'cnpj' AND id<>branch_id) THEN
                RAISE EXCEPTION 'CNPJ já vinculado a outra filial (ID %)',branch_id;
            END IF;
            IF branch_cnpj IS NULL THEN
                UPDATE estabelecimentos SET cnpj=f->>'cnpj' WHERE id=branch_id;
                filled_cnpjs:=filled_cnpjs+1;
            END IF;
        END IF;
        INSERT INTO catalogo_oficial_evidencias(chave,tipo,id_estabelecimento,fonte,coletado_em,detalhes)
        VALUES(f->>'chave','FILIAL',branch_id,f->>'fonte',(f->>'coletado_em')::timestamptz,f)
        ON CONFLICT(chave) DO NOTHING;
    END LOOP;

    FOR p IN SELECT value FROM jsonb_array_elements(lote->'produtos') LOOP
        SELECT count(*) INTO found_count FROM produtos WHERE
            codigo_de_barras ~ '^([0-9]{8}|[0-9]{12,14})$'
            AND lpad(codigo_de_barras,14,'0')=p->>'gtin_normalizado';
        IF found_count>1 THEN RAISE EXCEPTION 'GTIN % ambíguo no banco',p->>'gtin'; END IF;
        IF found_count=1 THEN
            SELECT * INTO STRICT row_product FROM produtos WHERE codigo_de_barras ~ '^([0-9]{8}|[0-9]{12,14})$' AND lpad(codigo_de_barras,14,'0')=p->>'gtin_normalizado';
            IF NOT row_product.ativo
               OR lower(btrim(row_product.marca)) IS DISTINCT FROM lower(btrim(p->>'marca'))
               OR row_product.quantidade_embalagem IS DISTINCT FROM (p->>'quantidade')::numeric
               OR row_product.unidade_embalagem IS DISTINCT FROM p->>'unidade'
               OR row_product.categoria IS DISTINCT FROM p->>'categoria' THEN
                RAISE EXCEPTION 'GTIN % tem cadastro divergente/inativo; revisar sem sobrescrever',p->>'gtin';
            END IF;
            product_id:=row_product.id;
        ELSE
            INSERT INTO produtos(nome,descricao,marca,codigo_de_barras,qr_code,imagem,categoria,ativo,id_usuario,quantidade_embalagem,unidade_embalagem)
            VALUES(p->>'nome',p->>'descricao',p->>'marca',p->>'gtin',NULL,NULL,p->>'categoria',TRUE,admin_id,(p->>'quantidade')::numeric,p->>'unidade')
            RETURNING id INTO product_id;
            inserted_products:=inserted_products+1;
        END IF;
        INSERT INTO catalogo_oficial_evidencias(chave,tipo,id_produto,fonte,coletado_em,detalhes)
        VALUES(p->>'chave','PRODUTO',product_id,p->>'fonte',(p->>'coletado_em')::timestamptz,p)
        ON CONFLICT(chave) DO NOTHING;
    END LOOP;

    FOR o IN SELECT value FROM jsonb_array_elements(lote->'precos') LOOP
        branch_id:=(o->>'id_estabelecimento')::bigint;
        SELECT id INTO STRICT product_id FROM produtos WHERE ativo AND codigo_de_barras ~ '^([0-9]{8}|[0-9]{12,14})$' AND lpad(codigo_de_barras,14,'0')=o->>'gtin_normalizado';
        source_key:=o->>'chave'; ts:=(o->>'coletado_em')::timestamptz; fim:=(o->>'fim')::timestamptz;
        IF ts>CURRENT_TIMESTAMP THEN RAISE EXCEPTION 'Observação futura'; END IF;
        IF (o->>'origem'='PROMOCAO' AND fim<CURRENT_TIMESTAMP)
          OR (o->>'origem'='MANUAL' AND ts<CURRENT_TIMESTAMP-INTERVAL '7 days') THEN
            skipped_prices:=skipped_prices+1; CONTINUE;
        END IF;
        -- Reimportar o mesmo encarte não renova validade, reativa nem duplica histórico.
        IF EXISTS (SELECT 1 FROM catalogo_oficial_evidencias WHERE chave=source_key) THEN
            IF NOT EXISTS (SELECT 1 FROM catalogo_oficial_evidencias WHERE chave=source_key AND id_produto=product_id AND id_estabelecimento=branch_id) THEN
                RAISE EXCEPTION 'Chave de evidência aponta para outros IDs';
            END IF;
            skipped_prices:=skipped_prices+1; CONTINUE;
        END IF;
        -- Não concorrer com promoção vigente de outra fonte: revisão humana.
        IF o->>'origem'='PROMOCAO' AND EXISTS (
            SELECT 1 FROM promocoes WHERE ativo AND id_produto=product_id AND id_estabelecimento=branch_id
            AND data_inicio<=CURRENT_TIMESTAMP AT TIME ZONE 'America/Sao_Paulo'
            AND (data_fim>=CURRENT_TIMESTAMP AT TIME ZONE 'America/Sao_Paulo'
                 OR (data_fim IS NULL AND enquanto_durar_estoque AND ultima_confirmacao_em>= (CURRENT_TIMESTAMP-INTERVAL '24 hours') AT TIME ZONE 'America/Sao_Paulo'))
        ) THEN
            RAISE NOTICE 'Oferta não importada: já existe promoção vigente para filial % produto %',branch_id,product_id;
            skipped_prices:=skipped_prices+1; CONTINUE;
        END IF;
        promo_id:=NULL;
        IF o->>'origem'='PROMOCAO' THEN
            INSERT INTO promocoes(preco_original,preco_promocao,data_criacao,data_inicio,data_fim,ativo,id_produto,id_estabelecimento,id_usuario,enquanto_durar_estoque,ultima_confirmacao_em)
            VALUES((o->>'preco_original')::numeric,(o->>'valor')::numeric,CURRENT_TIMESTAMP AT TIME ZONE 'America/Sao_Paulo',ts AT TIME ZONE 'America/Sao_Paulo',fim AT TIME ZONE 'America/Sao_Paulo',TRUE,product_id,branch_id,admin_id,TRUE,NULL)
            RETURNING id INTO promo_id;
        END IF;
        INSERT INTO precos_observados(id_produto,id_estabelecimento,id_usuario,valor,observado_em,registrado_em,origem,id_promocao,preco_original,inicio_vigencia,fim_vigencia,enquanto_durar_estoque)
        VALUES(product_id,branch_id,admin_id,(o->>'valor')::numeric,ts,CURRENT_TIMESTAMP,o->>'origem',promo_id,(o->>'preco_original')::numeric,
               CASE WHEN promo_id IS NOT NULL THEN ts AT TIME ZONE 'America/Sao_Paulo' END,
               CASE WHEN promo_id IS NOT NULL THEN fim AT TIME ZONE 'America/Sao_Paulo' END,promo_id IS NOT NULL)
        RETURNING id INTO price_id;
        INSERT INTO catalogo_oficial_evidencias(chave,tipo,id_estabelecimento,id_produto,id_promocao,id_preco_observado,fonte,coletado_em,detalhes)
        VALUES(source_key,CASE WHEN promo_id IS NULL THEN 'PRECO_MANUAL' ELSE 'PROMOCAO' END,branch_id,product_id,promo_id,price_id,o->>'fonte',ts,o);
        inserted_prices:=inserted_prices+1;
    END LOOP;
    RAISE NOTICE 'Resultado: CEP preenchido=%; CNPJ preenchido=%; produtos criados=%; observações inseridas=%; preços ignorados (repetidos/expirados/conflitantes)=%',filled_ceps,filled_cnpjs,inserted_products,inserted_prices,skipped_prices;
END
$carga$;

-- Resultado visível tanto na simulação quanto na aplicação.
SELECT tipo, count(*) AS evidencias FROM catalogo_oficial_evidencias
WHERE chave IN (
    SELECT f->>'chave' FROM _np_lote, jsonb_array_elements(doc->'filiais') f
    UNION ALL SELECT p->>'chave' FROM _np_lote, jsonb_array_elements(doc->'produtos') p
    UNION ALL SELECT o->>'chave' FROM _np_lote, jsonb_array_elements(doc->'precos') o
) GROUP BY tipo ORDER BY tipo;

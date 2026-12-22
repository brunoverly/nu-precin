-- Depende do Patch 29b / V27. Nenhuma foto, coordenada ou telefone inventado.
CREATE OR REPLACE FUNCTION pg_temp.np_endereco_norm(text) RETURNS text LANGUAGE sql IMMUTABLE AS $norm$
    SELECT regexp_replace(regexp_replace(btrim(regexp_replace(translate(upper(coalesce($1,'')), 'ÁÀÂÃÄÉÈÊËÍÌÎÏÓÒÔÕÖÚÙÛÜÇáàâãäéèêëíìîïóòôõöúùûüç', 'AAAAAEEEEIIIIOOOOOUUUUCAAAAAEEEEIIIIOOOOOUUUUC'), '[^A-Z0-9]+', ' ', 'g')), '^AV ', 'AVENIDA '), '^R ', 'RUA ')
$norm$;
LOCK TABLE estabelecimentos, enderecos, catalogo_oficial_evidencias IN SHARE ROW EXCLUSIVE MODE;
DO $nacional$
DECLARE
    r jsonb; lote jsonb; admin_id bigint; filial_id bigint; endereco_id bigint;
    old_cnpj text; old_cep text; created int:=0; linked int:=0; skipped int:=0;
BEGIN
    SELECT doc,admin INTO STRICT lote,admin_id FROM _np_nacional;
    PERFORM 1 FROM usuarios WHERE id=admin_id AND ativo AND role='ADMIN' FOR SHARE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Administrador importador inválido'; END IF;
    FOR r IN SELECT value FROM jsonb_array_elements(lote) LOOP
        filial_id:=NULL;
        SELECT e.id INTO filial_id FROM estabelecimentos e WHERE e.cnpj=r->>'cnpj';
        IF filial_id IS NOT NULL THEN
            -- CNPJ já registrado: não reativar/deslocar; se houve alteração, revisão.
            IF (r->>'decisao'='VINCULAR' AND filial_id<>(r->>'id_vincular')::bigint)
                OR NOT EXISTS (SELECT 1 FROM estabelecimentos e JOIN enderecos a ON a.id=e.id_endereco
                WHERE e.id=filial_id AND e.ativo AND upper(a.estado)=r->>'uf'
                AND pg_temp.np_endereco_norm(a.cidade)=pg_temp.np_endereco_norm(r->>'cidade')
                AND pg_temp.np_endereco_norm(a.logradouro)=pg_temp.np_endereco_norm(r->>'logradouro') AND replace(coalesce(a.cep,''),'-','')=r->>'cep'
                AND upper(btrim(a.numero))=upper(btrim(r->>'numero'))) THEN
                RAISE EXCEPTION 'CNPJ existente em registro divergente: %',r->>'cnpj';
            END IF;
            skipped:=skipped+1;
        ELSIF r->>'decisao'='VINCULAR' THEN
            filial_id:=(r->>'id_vincular')::bigint;
            SELECT e.id_endereco,e.cnpj,a.cep INTO endereco_id,old_cnpj,old_cep
            FROM estabelecimentos e JOIN enderecos a ON a.id=e.id_endereco
            WHERE e.id=filial_id AND e.ativo AND upper(a.estado)=r->>'uf'
              AND pg_temp.np_endereco_norm(a.cidade)=pg_temp.np_endereco_norm(r->>'cidade')
              AND upper(btrim(a.numero))=upper(btrim(r->>'numero'))
              AND pg_temp.np_endereco_norm(a.logradouro)=pg_temp.np_endereco_norm(r->>'logradouro') FOR UPDATE OF e,a;
            IF NOT FOUND OR old_cnpj IS NOT NULL OR (nullif(btrim(old_cep),'') IS NOT NULL AND replace(old_cep,'-','')<>r->>'cep') THEN
                RAISE EXCEPTION 'Identidade/endereço divergente para ID %; não alterado',filial_id;
            END IF;
            UPDATE estabelecimentos SET cnpj=r->>'cnpj' WHERE id=filial_id;
            UPDATE enderecos SET cep=r->>'cep' WHERE id=endereco_id AND nullif(btrim(cep),'') IS NULL;
            linked:=linked+1;
        ELSE
            -- Guardas conservadoras: endereço/CEP+número existente requer revisão.
            IF EXISTS (SELECT 1 FROM estabelecimentos e JOIN enderecos a ON a.id=e.id_endereco
                WHERE upper(a.estado)=r->>'uf' AND pg_temp.np_endereco_norm(a.cidade)=pg_temp.np_endereco_norm(r->>'cidade')
                AND upper(btrim(a.numero))=upper(btrim(r->>'numero'))
                AND (replace(coalesce(a.cep,''),'-','')=r->>'cep' OR
                    pg_temp.np_endereco_norm(a.logradouro)=pg_temp.np_endereco_norm(r->>'logradouro'))) THEN
                RAISE EXCEPTION 'Possível filial duplicada no endereço do CNPJ %',r->>'cnpj';
            END IF;
            INSERT INTO enderecos(logradouro,numero,bairro,cidade,estado,cep,latitude,longitude)
                VALUES(r->>'logradouro',r->>'numero',r->>'bairro',r->>'cidade',r->>'uf',r->>'cep',NULL,NULL) RETURNING id INTO endereco_id;
            INSERT INTO estabelecimentos(nome,tipo,foto,telefone,ativo,id_endereco,id_usuario,cnpj)
                VALUES(r->>'nome',r->>'tipo',NULL,'',TRUE,endereco_id,admin_id,r->>'cnpj') RETURNING id INTO filial_id;
            created:=created+1;
        END IF;
        INSERT INTO catalogo_oficial_evidencias(chave,tipo,id_estabelecimento,fonte,coletado_em,detalhes)
            VALUES(r->>'chave','FILIAL',filial_id,r->>'fonte',CURRENT_TIMESTAMP,r)
            ON CONFLICT(chave) DO NOTHING;
    END LOOP;
    RAISE NOTICE 'Filiais criadas=%, vinculadas=%, já registradas=%',created,linked,skipped;
END
$nacional$;

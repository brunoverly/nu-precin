-- Normalização de apresentação, não altera os dados nem infere coordenadas/município.
CREATE FUNCTION np_cidade_chave(valor TEXT) RETURNS TEXT
LANGUAGE SQL IMMUTABLE STRICT PARALLEL SAFE AS $$
    SELECT upper(regexp_replace(btrim(translate(valor,
    'ÁÀÂÃÄÉÈÊËÍÌÎÏÓÒÔÕÖÚÙÛÜÇáàâãäéèêëíìîïóòôõöúùûüç',
    'AAAAAEEEEIIIIOOOOOUUUUCAAAAAEEEEIIIIOOOOOUUUUC')), '[[:space:]]+', ' ', 'g'))
$$;
CREATE INDEX idx_enderecos_localidade_exata
 ON enderecos (upper(btrim(estado)), np_cidade_chave(cidade), id);

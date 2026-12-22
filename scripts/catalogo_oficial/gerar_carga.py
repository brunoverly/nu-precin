#!/usr/bin/env python3
"""Gera SQL auditável. Não conecta nem grava em banco. Padrão: ROLLBACK."""
import argparse
import hashlib
import json
import re
from datetime import datetime, timedelta, timezone
from decimal import Decimal, InvalidOperation
from pathlib import Path
from urllib.parse import urlsplit

ROOT = Path(__file__).resolve().parent
CATEGORIAS = set("CARNES PEIXES_E_FRUTOS_DO_MAR HORTIFRUTI PADARIA FRIOS_E_EMBUTIDOS LATICINIOS_E_OVOS MERCEARIA DOCES_E_SNACKS CONGELADOS CERVEJAS VINHOS_E_DESTILADOS REFRIGERANTES SUCOS AGUAS CAFES_E_CHAS HIGIENE_PESSOAL PET_SHOP BEBIDA ALIMENTO LIMPEZA ELETRONICO LAZER FERRAMENTA VESTIMENTA OUTRO".split())
UFS = set("AC AL AP AM BA CE DF ES GO MA MT MS MG PA PB PR PE PI RJ RN RS RO RR SC SP SE TO".split())

def require(ok, message):
    if not ok:
        raise ValueError(message)

def cnpj_valid(cnpj):
    if not isinstance(cnpj, str) or not re.fullmatch(r"[A-Z0-9]{12}[0-9]{2}", cnpj) or len(set(cnpj)) == 1:
        return False
    body = cnpj[:12]
    for weights in ([5,4,3,2,9,8,7,6,5,4,3,2],[6,5,4,3,2,9,8,7,6,5,4,3,2]):
        rest = sum((ord(c)-48)*w for c,w in zip(body,weights)) % 11
        body += str(0 if rest < 2 else 11-rest)
    return body == cnpj

def gtin_valid(g):
    return isinstance(g,str) and len(g) in (8,12,13,14) and g.isascii() and g.isdigit() and len(set(g)) > 1 and sum(int(d)*(3 if i%2 else 1) for i,d in enumerate(reversed(g)))%10 == 0

def instant(s):
    d=datetime.fromisoformat(s.replace("Z","+00:00"))
    require(d.tzinfo is not None,"Data sem fuso horário")
    return d.astimezone(timezone.utc)

def source(s):
    u=urlsplit(s)
    require(u.scheme=="https" and bool(u.hostname) and not u.username and not u.password and not u.fragment and len(s)<=3000, "Fonte HTTPS inválida")

def amount(x):
    require(isinstance(x,str) and re.fullmatch(r"[0-9]{1,10}\.[0-9]{2}",x), "Preço deve ser string decimal com 2 casas")
    v=Decimal(x)
    require(v>0,"Preço deve ser positivo")
    return v

def key(*value):
    return hashlib.sha256(json.dumps(value, ensure_ascii=False, separators=(",",":"),sort_keys=True).encode()).hexdigest()

def text_field(value, maxlen):
    require(isinstance(value,str) and 0<len(value.strip())<=maxlen and "\x00" not in value,"Campo textual obrigatório ou tamanho inválido")

def validate(data, now=None):
    now=now or datetime.now(timezone.utc)
    require(data["versao"]==1,"Versão desconhecida")
    require(re.fullmatch(r"[a-zA-Z0-9-]{1,80}",data["lote"]),"ID do lote inválido")
    ids=set();end_ids=set();cnpjs=set();gtins=set();offers=set()
    for f in data["filiais"]:
        for k in ("id","id_endereco"):require(type(f[k]) is int and f[k]>0,"ID inválido")
        require(f["id"] not in ids and f["id_endereco"] not in end_ids,"Filial/endereço duplicado")
        ids.add(f["id"]);end_ids.add(f["id_endereco"])
        for field in ("nome","logradouro","bairro","cidade","oficial"):text_field(f[field],1000)
        require(f["numero"] is None or isinstance(f["numero"],str),"Número inválido")
        require(f["uf"] in UFS,"UF inválida")
        if f["cnpj"]:
            require(cnpj_valid(f["cnpj"]) and f["cnpj"] not in cnpjs,"CNPJ inválido/repetido")
            cnpjs.add(f["cnpj"])
        require(f["cep"] is None or re.fullmatch(r"[0-9]{8}",f["cep"]),"CEP inválido")
        require(instant(f["coletado_em"])<=now,"Coleta futura")
        source(f["fonte"])
        f["chave"]=key("FILIAL",f["id"],f["id_endereco"],f["fonte"],f["oficial"],f["cep"],f["cnpj"])
    for p in data["produtos"]:
        g=p["gtin"];require(gtin_valid(g) and g.zfill(14) not in gtins,"GTIN inválido/repetido")
        gtins.add(g.zfill(14));p["gtin_normalizado"]=g.zfill(14)
        for field,maxlen in (("nome",250),("marca",250),("descricao",500),("metodo",1000)):text_field(p[field],maxlen)
        require(p["categoria"] in CATEGORIAS and p["unidade"] in ("G","ML","UN"),"Categoria/unidade inválida")
        q=Decimal(str(p["quantidade"]));require(q.is_finite() and 0<q<10**12 and q==q.quantize(Decimal(".001")),"Medida inválida")
        require(len(p["fontes_gtin"])>=1,"GTIN sem referência")
        for s in [p["fonte"]]+p["fontes_gtin"]:source(s)
        require(instant(p["coletado_em"])<=now,"Coleta futura")
        p["chave"]=key("PRODUTO",p["gtin_normalizado"],p["fontes_gtin"],p["nome"],p["marca"],p["quantidade"],p["unidade"])
    filiais={f["id"]:f for f in data["filiais"]}
    for o in data["precos"]:
        require(o["id_estabelecimento"] in ids and filiais[o["id_estabelecimento"]]["cnpj"],"Preço sem identidade CNPJ verificada da filial")
        require(gtin_valid(o["gtin"]) and o["gtin"].zfill(14) in gtins,"Preço sem produto identificado")
        o["gtin_normalizado"]=o["gtin"].zfill(14)
        require(o["origem"] in ("PROMOCAO","MANUAL"),"Origem inválida")
        value=amount(o["valor"]);when=instant(o["coletado_em"]);require(when<=now,"Preço futuro")
        source(o["fonte"]);text_field(o["abrangencia"],1000)
        require(re.fullmatch(r"[0-9a-f]{64}",o["sha256"]),"Hash de evidência inválido")
        if o["origem"]=="PROMOCAO":
            require(amount(o["preco_original"])>=value and instant(o["fim"])>=when,"Promoção inválida")
            require(type(o["pagina"]) is int and o["pagina"]>0,"Página de oferta inválida")
        else:
            require(o.get("preco_original") is None and o.get("fim") is None,"Preço comum não pode ter DE/fim promocional")
        o["chave"]=key("PRECO",o["id_estabelecimento"],o["gtin_normalizado"],o["origem"],o["fonte"],o["sha256"],o["valor"],o.get("preco_original"),o.get("fim"),o["coletado_em"] if o["origem"]=="MANUAL" else None)
        pair=(o["id_estabelecimento"],o["gtin_normalizado"])
        require(pair not in offers,"Mais de uma oferta por filial/GTIN no lote; resolver antes da carga")
        offers.add(pair)
    return data

def literal(x):
    return "'" + json.dumps(x,ensure_ascii=False,separators=(",",":")).replace("'","''") + "'::jsonb"

def generate(data,user_id,apply=False,now=None):
    require(type(user_id) is int and user_id>0,"Informe o ID real do administrador importador")
    validate(data,now)
    header = "-- NuPrecin: lote oficial; produção somente após revisão.\nBEGIN;\nSET LOCAL standard_conforming_strings = on;\nSET LOCAL TIME ZONE 'America/Sao_Paulo';\nSET LOCAL lock_timeout = '15s';\nSET LOCAL statement_timeout = '180s';\n"
    # A serialização é JSON, nunca código SQL. A transação evita cargas parciais.
    header += "CREATE TEMP TABLE _np_lote (doc jsonb NOT NULL, admin bigint NOT NULL) ON COMMIT DROP;\n"
    header += f"INSERT INTO _np_lote VALUES ({literal(data)}, {user_id});\n"
    return header+(ROOT/"carga.sql").read_text(encoding="utf-8")+"\n"+("COMMIT;\n" if apply else "ROLLBACK;\n")

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--lote",type=Path,default=ROOT/"dados/lote-2026-12-20.json")
    parser.add_argument("--usuario-importador-id",type=int,required=True)
    parser.add_argument("--saida",type=Path,required=True)
    parser.add_argument("--aplicar",action="store_true",help="A saída termina em COMMIT; ainda não executa o SQL")
    args=parser.parse_args()
    try:
        data=json.loads(args.lote.read_text(encoding="utf-8"))
        sql=generate(data,args.usuario_importador_id,args.aplicar)
        args.saida.write_text(sql,encoding="utf-8")
    except (ValueError, KeyError, TypeError, InvalidOperation, OSError) as e:
        parser.exit(1,f"ERRO: {e}\n")
    print(f"SQL gerado em {args.saida}: {'COMMIT' if args.aplicar else 'ROLLBACK'}. Nenhum banco acessado.")

if __name__=="__main__":
    main()

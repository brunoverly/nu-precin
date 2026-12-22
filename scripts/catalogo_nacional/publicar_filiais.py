"""Gera SQL de filiais expressamente revisadas; simulação por padrão."""
import argparse,csv,json,re,sys
from pathlib import Path
from datetime import datetime,timezone
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"catalogo_oficial"))
from gerar_carga import cnpj_valid,literal,key,source,UFS
from rfb import BASE,RETAIL
from cruzar_cnpj_rfb import norm

def approved(path):
    result=[];seen=set()
    with path.open(encoding="utf-8-sig",newline="") as f:
        for r in csv.DictReader(f,delimiter=";"):
            action=r["decisao"].strip().upper()
            if not action:continue
            if action not in ("CRIAR","VINCULAR","IGNORAR"):raise ValueError("Decisão inválida")
            if action=="IGNORAR":continue
            c=r["cnpj"]
            if not cnpj_valid(c) or c in seen or r["cnae"] not in RETAIL or r["uf"] not in UFS:raise ValueError("CNPJ/CNAE/UF inválido ou repetido")
            seen.add(c)
            if not re.fullmatch(r"\d{4}-(0[1-9]|1[0-2])",r["competencia"]):raise ValueError("Competência inválida")
            if not re.fullmatch(r"Estabelecimentos[0-9]\.zip",r["arquivo"]) or r["fonte"]!=BASE+r["competencia"]+"/"+r["arquivo"] or not re.fullmatch(r"[0-9a-f]{64}",r["sha256"]):raise ValueError("Evidência RFB inválida")
            name=(r.get("nome_exibicao") or r["fantasia"] or r["razao_social"]).strip()
            if r.get("nome_exibicao"):
                source(r.get("fonte_diretorio",""))
            display={}
            for field in ("cidade","logradouro","bairro"):
                value=(r.get(field+"_exibicao") or r[field]).strip()
                if norm(value)!=norm(r[field]):raise ValueError("Grafia de exibição altera a identidade cadastral")
                display[field]=value
            for field in (name,r["logradouro"],r["numero"],r["bairro"],r["cidade"]):
                if not field.strip() or len(field)>250 or "\x00" in field:raise ValueError("Identidade incompleta")
            if not re.fullmatch(r"[0-9]{8}",r["cep"]) or r["cep"]=="00000000":raise ValueError("CEP inválido")
            # Se o cruzamento encontrou um ID, não criar outra filial.
            ids=[int(i) for i in r["ids_auditoria"].split(",") if i]
            if action=="CRIAR" and ids:raise ValueError("Endereço já aparece na auditoria; escolha VINCULAR após revisão")
            selected=r.get("id_vincular","").strip()
            if action=="VINCULAR" and (not selected.isdigit() or int(selected) not in ids):raise ValueError("Informe id_vincular entre os IDs candidatos da auditoria")
            row={k:r[k] for k in ("cnpj","cnae","logradouro","numero","bairro","cep","uf","cidade","competencia","arquivo","sha256","fonte","fantasia","razao_social")}
            row.update(cidade_rfb=r["cidade"],logradouro_rfb=r["logradouro"],bairro_rfb=r["bairro"],fonte_diretorio=r.get("fonte_diretorio") or None,**display)
            row.update(nome=name,decisao=action,id_vincular=int(selected) if action=="VINCULAR" else None,tipo="MERCADO" if r["cnae"]=="4712100" else "SUPERMERCADO")
            row["chave"]=key("RFB",c,row["competencia"],row["sha256"])
            result.append(row)
            if len(result)>500:raise ValueError("Limite de 500 decisões por SQL; divida o lote.")
    if not result:raise ValueError("Nenhuma decisão aprovada")
    return result

def generate(rows,admin,apply=False):
    if type(admin) is not int or admin<=0:raise ValueError("ID de administrador inválido")
    sql="BEGIN;\nSET LOCAL standard_conforming_strings=on;\nSET LOCAL lock_timeout='15s';\nSET LOCAL statement_timeout='180s';\nCREATE TEMP TABLE _np_nacional(doc jsonb, admin bigint) ON COMMIT DROP;\n"
    sql+=f"INSERT INTO _np_nacional VALUES ({literal(rows)}, {admin});\n"
    return sql+Path(__file__).with_name("publicar_filiais.sql").read_text(encoding="utf-8")+"\n"+("COMMIT;\n" if apply else "ROLLBACK;\n")

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--revisado",type=Path,required=True);p.add_argument("--usuario-importador-id",type=int,required=True);p.add_argument("--saida",type=Path,required=True);p.add_argument("--aplicar",action="store_true")
    a=p.parse_args()
    a.saida.write_text(generate(approved(a.revisado),a.usuario_importador_id,a.aplicar),encoding="utf-8")
    print("SQL criado; nenhum banco acessado.")
if __name__=="__main__":main()

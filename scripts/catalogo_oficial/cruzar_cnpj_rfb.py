#!/usr/bin/env python3
"""Cruza ZIPs oficiais RFB com endereços da auditoria, em fluxo, sem gravar no banco."""
import argparse
import collections
import csv
import io
import json
import re
import unicodedata
import zipfile
from pathlib import Path
from gerar_carga import cnpj_valid

PORTAL = "https://dados.gov.br/dados/conjuntos-dados/cadastro-nacional-da-pessoa-juridica---cnpj"
ALIASES = {
    "SUPERMERCADOS BH": ("SUPERMERCADOS BH","BH COMERCIO DE ALIMENTOS"),
    "ABC": ("ABC ATACADO","ABC VAREJO","ABC PLUS","ABC HIPER","ADICAO DISTRIBUICAO"),
    "MART MINAS": ("MART MINAS",),
    "SUPERNOSSO": ("SUPERNOSSO","SUPER NOSSO","COMERCIAL DAHANA"),
    "VILLEFORT": ("VILLEFORT",),
}

def norm(s):
    s=unicodedata.normalize("NFKD",s or "").encode("ascii","ignore").decode().upper()
    s=re.sub(r"[^A-Z0-9]+"," ",s).strip()
    for regex,replacement in ((r"^AV\b","AVENIDA"),(r"^R\b","RUA"),(r"^(PC|PCA)\b","PRACA"),(r"^ROD\b","RODOVIA")):
        s=re.sub(regex,replacement,s)
    return s

def number(s):
    s=(s or "").strip().replace(".","")
    return str(int(s)) if s.isascii() and s.isdigit() else ""

def addr(uf,city,street,n):
    return (norm(uf),norm(city),norm(street),number(n))

def ziprows(files):
    for f in files:
        print("Lendo",f.name,flush=True)
        with zipfile.ZipFile(f) as z:
            for member in z.infolist():
                if member.is_dir():continue
                with z.open(member) as raw, io.TextIOWrapper(raw,encoding="latin-1",newline="") as stream:
                    yield from csv.reader(stream,delimiter=";")

def main():
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--diretorio",type=Path,required=True,help="ZIPs oficiais de uma mesma competência, sem descompactar")
    ap.add_argument("--auditoria",type=Path,required=True)
    ap.add_argument("--competencia",required=True,help="AAAA-MM da publicação oficial baixada")
    ap.add_argument("--saida",type=Path,required=True)
    a=ap.parse_args()
    if not re.fullmatch(r"\d{4}-(0[1-9]|1[0-2])",a.competencia):ap.error("Competência inválida")
    files=list(a.diretorio.glob("*.zip"))
    municipios=[f for f in files if "municip" in f.name.lower()]
    estabs=[f for f in files if "estabelec" in f.name.lower()]
    empresas=[f for f in files if "empresa" in f.name.lower()]
    if not municipios or not estabs or not empresas:ap.error("Inclua ZIPs de Municípios, Estabelecimentos e Empresas da competência")
    # Exige série completa (tradicionalmente 0 a 9); outra estrutura exige adaptação explícita.
    for group,label in ((estabs,"Estabelecimentos"),(empresas,"Empresas")):
        parts={m[1] for f in group if (m:=re.search(r"(\d+)\.zip$",f.name,re.I))}
        if parts!=set(map(str,range(10))):ap.error(f"Série {label} incompleta ou formato novo; não declarar cobertura nacional.")
    cities={r[0]:r[1] for r in ziprows(municipios) if len(r)>=2}
    audit=json.loads(a.auditoria.read_text(encoding="utf-8-sig"))["estabelecimentos"]["registros"]
    wanted=collections.defaultdict(list)
    for x in audit:
        e=x["endereco"]; k=addr(e["estado"],e["cidade"],e["logradouro"],e["numero"])
        if all(k):wanted[k].append(x)
    candidates=collections.defaultdict(list);roots=set();processed=0
    for r in ziprows(estabs):
        processed+=1
        if len(r)<21:raise ValueError("Layout RFB inesperado; conferir metadados")
        if r[5]!="02":continue
        k=addr(r[19],cities.get(r[20]),r[13]+" "+r[14],r[15])
        if k not in wanted:continue
        cnpj="".join(r[:3]).upper()
        if not cnpj_valid(cnpj):continue
        roots.add(r[0]); entry=dict(cnpj=cnpj,raiz=r[0],fantasia=r[4],logradouro=r[13]+" "+r[14],numero=r[15],bairro=r[17],cep=r[18],uf=r[19],cidade=cities.get(r[20]),cnae=r[11])
        for x in wanted[k]:candidates[x["id"]].append(entry)
    legal={}
    for r in ziprows(empresas):
        if len(r)<2:raise ValueError("Layout Empresas RFB inesperado")
        if r[0] in roots:legal[r[0]]=r[1]
    columns=["id","nome_nuprecin","situacao","cnpj","fantasia","razao_social","logradouro","numero","bairro","cep","cidade","uf","cnae","competencia","fonte"]
    with a.saida.open("w",encoding="utf-8-sig",newline="") as f:
        w=csv.DictWriter(f,fieldnames=columns,delimiter=";");w.writeheader()
        for x in audit:
            cs=candidates[x["id"]];chain=norm(x["nome"].split(" - ")[0]);aliases=ALIASES.get(chain,())
            match=[c for c in cs if any(s in norm(c["fantasia"]+" "+legal.get(c["raiz"],"")) for s in aliases)]
            base=dict(id=x["id"],nome_nuprecin=x["nome"],competencia=a.competencia,fonte=PORTAL)
            if not cs:w.writerow(dict(base,situacao="SEM_CORRESPONDENCIA"));continue
            for c in cs:
                row={k:v for k,v in c.items() if k!="raiz"}
                state="CANDIDATO_UNICO_REVISAR" if len(match)==1 and c in match else "AMBIGUO_OU_REDE_NAO_CONFIRMADA"
                w.writerow(dict(base,**row,situacao=state,razao_social=legal.get(c["raiz"],"")))
    print(f"{processed} registros RFB lidos; {len(candidates)} IDs com candidatos. Somente revisão: nenhum CNPJ gravado.")

if __name__=="__main__":main()

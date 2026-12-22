"""Importador de dados abertos RFB: stage SQLite local, sem conexão ao backend."""
import argparse
import csv
import hashlib
import io
import json
import re
import sqlite3
import sys
import urllib.request
import zipfile
from pathlib import Path
from urllib.parse import urlsplit

sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"catalogo_oficial"))
from gerar_carga import cnpj_valid, UFS
from cruzar_cnpj_rfb import addr

BASE = "https://arquivos.receitafederal.gov.br/public.php/dav/files/YggdBLfdninEJX9/"
DEFAULT_MANIFEST = Path(__file__).with_name("rfb-manifesto-2026-12.json")
RETAIL = {"4711301","4711302","4712100"}  # hiper, supermercados, minimercados
EXPECTED = {"Municipios.zip"} | {f"{kind}{i}.zip" for kind in ("Empresas","Estabelecimentos") for i in range(10)}
COLS = ("cnpj","raiz","matriz_filial","fantasia","cnae","logradouro","numero","complemento","bairro","cep","uf","codigo_municipio","cidade","chave_endereco","arquivo")
SCHEMA = """
CREATE TABLE IF NOT EXISTS config (k TEXT PRIMARY KEY, v TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS arquivos (nome TEXT PRIMARY KEY, sha256 TEXT NOT NULL, linhas INTEGER NOT NULL, aceitas INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS municipios (codigo TEXT PRIMARY KEY, nome TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS filiais (cnpj TEXT PRIMARY KEY, raiz TEXT NOT NULL, matriz_filial TEXT, fantasia TEXT, cnae TEXT, logradouro TEXT, numero TEXT, complemento TEXT, bairro TEXT, cep TEXT, uf TEXT, codigo_municipio TEXT, cidade TEXT, chave_endereco TEXT, arquivo TEXT);
CREATE INDEX IF NOT EXISTS ix_filiais_raiz ON filiais(raiz);
CREATE INDEX IF NOT EXISTS ix_filiais_uf ON filiais(uf);
CREATE INDEX IF NOT EXISTS ix_filiais_endereco ON filiais(chave_endereco);
CREATE TABLE IF NOT EXISTS empresas (raiz TEXT PRIMARY KEY, razao_social TEXT NOT NULL);
"""
def digest(path):
    h=hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda:f.read(1024*1024),b""):h.update(chunk)
    return h.hexdigest()

def manifest(path):
    doc=json.loads(path.read_text(encoding="utf-8"))
    competence=doc["competencia"]
    if not re.fullmatch(r"\d{4}-(0[1-9]|1[0-2])",competence):raise ValueError("Competência inválida")
    entries={}
    for e in doc["arquivos"]:
        name=e["arquivo"]
        if name not in EXPECTED:continue
        if name in entries or e["fonte"]!=BASE+competence+"/"+name or type(e["bytes"]) is not int or e["bytes"]<=0:raise ValueError("Manifesto inválido")
        entries[name]=e
    if set(entries)!=EXPECTED:raise ValueError("Manifesto incompleto")
    return competence,entries

class SameHost(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,req,fp,code,msg,headers,newurl):
        url=urlsplit(newurl)
        if url.scheme!="https" or url.hostname!="arquivos.receitafederal.gov.br":raise ValueError("Redirecionamento fora da RFB")
        return super().redirect_request(req,fp,code,msg,headers,newurl)

def download(entry,directory):
    dst=directory/entry["arquivo"];part=dst.with_suffix(".zip.part")
    if dst.exists():
        if dst.stat().st_size!=entry["bytes"]:raise ValueError(f"Tamanho inesperado: {dst}; não sobrescrito")
        return dst
    offset=part.stat().st_size if part.exists() else 0
    if offset>=entry["bytes"]:offset=0
    headers={"User-Agent":"NuPrecin-importador/1.0","Accept-Encoding":"identity"}
    if offset:headers["Range"]=f"bytes={offset}-"
    request=urllib.request.Request(entry["fonte"],headers=headers)
    with urllib.request.build_opener(SameHost()).open(request,timeout=60) as resp:
        if resp.status==206:
            cr=resp.headers.get("Content-Range","")
            if not offset or not re.fullmatch(rf"bytes {offset}-\d+/{entry['bytes']}",cr):raise ValueError("Resposta Range inválida")
            mode="ab"
        elif resp.status==200:mode="wb";offset=0
        else:raise ValueError(f"HTTP {resp.status}")
        with part.open(mode) as out:
            for chunk in iter(lambda:resp.read(1024*1024),b""):
                out.write(chunk);offset+=len(chunk)
                if offset>entry["bytes"]:raise ValueError("Download maior que manifesto")
    if part.stat().st_size!=entry["bytes"]:raise ValueError("Download incompleto; retome depois")
    # Zip central directory is parsed here; CRC is checked on full read during extraction.
    with zipfile.ZipFile(part) as z:
        if not z.namelist():raise ValueError("ZIP vazio")
    part.replace(dst)
    return dst

def rows(path):
    with zipfile.ZipFile(path) as z:
        members=[i for i in z.infolist() if not i.is_dir()]
        if len(members)!=1:raise ValueError(f"Layout inesperado: {path.name}")
        with z.open(members[0]) as raw,io.TextIOWrapper(raw,encoding="latin-1",newline="") as text:
            yield from csv.reader(text,delimiter=";")

def open_db(path,competence,states):
    db=sqlite3.connect(path)
    db.executescript(SCHEMA)
    expected={"competencia":competence,"ufs":",".join(sorted(states))}
    with db:
        for k,v in expected.items():
            old=db.execute("SELECT v FROM config WHERE k=?",(k,)).fetchone()
            if old and old[0]!=v:raise ValueError("Banco local pertence a outra competência/UF; use outro arquivo")
            db.execute("INSERT OR IGNORE INTO config VALUES (?,?)",(k,v))
    return db

def extract(db,path,states):
    name=path.name
    if name not in EXPECTED:raise ValueError("Arquivo desconhecido")
    if db.execute("SELECT 1 FROM arquivos WHERE nome=?",(name,)).fetchone():return False
    h=digest(path);seen=accepted=0
    def check_count(r,n):
        if len(r)<n:raise ValueError(f"Layout RFB inesperado em {name}: linha {seen}")
    with db:
        if name=="Municipios.zip":
            for r in rows(path):
                seen+=1;check_count(r,2)
                if r[0] and r[1]:
                    db.execute("INSERT INTO municipios VALUES(?,?)",(r[0],r[1]));accepted+=1
        elif name.startswith("Estabelecimentos"):
            cities=dict(db.execute("SELECT codigo,nome FROM municipios"))
            if not cities:raise ValueError("Extraia Municipios.zip primeiro")
            batch=[]
            for r in rows(path):
                seen+=1;check_count(r,21)
                if r[5]!="02" or r[11] not in RETAIL or r[19] not in states:continue
                cnpj="".join(r[:3]).upper();city=cities.get(r[20])
                if not cnpj_valid(cnpj) or not city:continue
                street=" ".join(x.strip() for x in r[13:15] if x.strip())
                a=addr(r[19],city,street,r[15]); address="|".join(a) if all(a) else ""
                batch.append((cnpj,r[0].upper(),r[3],r[4],r[11],street,r[15],r[16],r[17],r[18],r[19],r[20],city,address,name));accepted+=1
                if len(batch)>=2000:
                    db.executemany("INSERT INTO filiais VALUES ("+",".join("?" for _ in COLS)+")",batch);batch.clear()
            if batch:db.executemany("INSERT INTO filiais VALUES ("+",".join("?" for _ in COLS)+")",batch)
        else:
            # A associação usa apenas a raiz para razão social; identidade da filial permanece o CNPJ completo.
            if db.execute("SELECT count(*) FROM arquivos WHERE nome LIKE 'Estabelecimentos%.zip'").fetchone()[0]!=10:raise ValueError("Processe os dez arquivos de estabelecimentos antes de Empresas")
            roots={r[0] for r in db.execute("SELECT DISTINCT raiz FROM filiais")}
            for r in rows(path):
                seen+=1;check_count(r,2)
                if r[0].upper() in roots:
                    db.execute("INSERT INTO empresas VALUES (?,?)",(r[0].upper(),r[1]));accepted+=1
        db.execute("INSERT INTO arquivos VALUES(?,?,?,?)",(name,h,seen,accepted))
    print(f"{name}: {seen:,} linhas lidas, {accepted:,} selecionadas",flush=True)
    return True

def export(db,output,audit=None):
    competence=db.execute("SELECT v FROM config WHERE k='competencia'").fetchone()[0]
    done={r[0] for r in db.execute("SELECT nome FROM arquivos")}
    headers=["cnpj","matriz_filial","fantasia","razao_social","cnae","logradouro","numero","complemento","bairro","cep","uf","cidade","competencia","arquivo","sha256","fonte","ids_auditoria","situacao","decisao"]
    addresses={}
    if audit:
        doc=json.loads(audit.read_text(encoding="utf-8-sig"))
        for x in doc["estabelecimentos"]["registros"]:
            e=x["endereco"];k=addr(e["estado"],e["cidade"],e["logradouro"],e["numero"])
            if all(k):addresses.setdefault("|".join(k),[]).append(str(x["id"]))
    temp=output.with_suffix(output.suffix+".part")
    count=0
    with temp.open("w",encoding="utf-8-sig",newline="") as f:
        w=csv.DictWriter(f,fieldnames=headers,delimiter=";",lineterminator="\n");w.writeheader()
        q="""SELECT f.cnpj,f.matriz_filial,f.fantasia,coalesce(e.razao_social,''),f.cnae,f.logradouro,f.numero,f.complemento,f.bairro,f.cep,f.uf,f.cidade,f.arquivo,a.sha256,f.chave_endereco
              FROM filiais f LEFT JOIN empresas e ON e.raiz=f.raiz JOIN arquivos a ON a.nome=f.arquivo ORDER BY f.uf,f.cnpj"""
        for row in db.execute(q):
            d=dict(zip(headers[:12],row[:12]));d.update(competencia=competence,arquivo=row[12],sha256=row[13],fonte=BASE+competence+"/"+row[12],ids_auditoria=",".join(addresses.get(row[14],[])),situacao="CANDIDATO_REVISAR",decisao="")
            w.writerow(d);count+=1
    temp.replace(output)
    print(f"{count:,} candidatos exportados; {len(done & EXPECTED)}/21 arquivos processados; nenhuma publicação automática.")

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--manifesto",type=Path,default=DEFAULT_MANIFEST)
    p.add_argument("--diretorio",type=Path,required=True)
    p.add_argument("--banco",type=Path,required=True)
    p.add_argument("--uf",nargs="+",choices=sorted(UFS))
    p.add_argument("--baixar",action="store_true",help="Baixa somente arquivos selecionados do manifesto")
    p.add_argument("--max-arquivos",type=int,default=1,help="Máximo de partes novas por execução (1–21)")
    p.add_argument("--arquivo",choices=sorted(EXPECTED),help="Seleciona uma parte específica (dependências continuam obrigatórias)")
    p.add_argument("--exportar",type=Path)
    p.add_argument("--auditoria",type=Path)
    a=p.parse_args()
    if not 1<=a.max_arquivos<=21:p.error("max-arquivos deve estar entre 1 e 21")
    competence,entries=manifest(a.manifesto);states=set(a.uf or UFS)
    a.diretorio.mkdir(parents=True,exist_ok=True)
    order=["Municipios.zip"]+[f"Estabelecimentos{i}.zip" for i in range(10)]+[f"Empresas{i}.zip" for i in range(10)]
    with open_db(a.banco,competence,states) as db:
        done={r[0] for r in db.execute("SELECT nome FROM arquivos")}
        processed=0
        for name in ([a.arquivo] if a.arquivo else order):
            if name in done:continue
            path=a.diretorio/name
            if not path.exists() and not a.baixar:continue
            if name.startswith("Empresas") and db.execute("SELECT count(*) FROM arquivos WHERE nome LIKE 'Estabelecimentos%.zip'").fetchone()[0]!=10:continue
            if a.baixar:path=download(entries[name],a.diretorio)
            if path.stat().st_size!=entries[name]["bytes"]:raise ValueError(f"Tamanho divergente do manifesto: {name}")
            if extract(db,path,states):processed+=1
            if processed>=a.max_arquivos:break
        if a.exportar:export(db,a.exportar,a.auditoria)
        print("Partes completas:",db.execute("SELECT count(*) FROM arquivos").fetchone()[0],"/21")
if __name__=="__main__":main()

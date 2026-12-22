"""Converte checkpoint RFB completo em SQL por UF para tabela intermediária V28.
Nunca conecta ao PostgreSQL e não cria/atualiza estabelecimentos ativos.
"""
import argparse,json,sqlite3,sys,re
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"catalogo_oficial"))
from gerar_carga import UFS,cnpj_valid,literal
from rfb import EXPECTED, BASE

COLS=("competencia","cnpj","matriz_filial","razao_social","fantasia","cnae","logradouro","numero","complemento","bairro","cep","uf","municipio_codigo","cidade","arquivo","sha256","fonte")
TYPES=("varchar(7)","varchar(14)","varchar(1)","text","text","varchar(7)","text","text","text","text","varchar(8)","varchar(2)","varchar(10)","text","varchar(40)","char(64)","text")
def verify(db):
    config=dict(db.execute('SELECT k,v FROM config'))
    comp=config['competencia']
    if not re.fullmatch(r'\d{4}-(0[1-9]|1[0-2])',comp):raise ValueError("Competência inválida")
    done={x[0]:x[1:] for x in db.execute('SELECT nome,sha256,linhas,aceitas FROM arquivos')}
    if set(done)!=EXPECTED or set(config['ufs'].split(','))!=UFS:raise ValueError("Checkpoint nacional incompleto; não gerar carga nacional")
    for n,(h,l,a) in done.items():
        if not re.fullmatch(r'[a-f0-9]{64}',h) or l<a or l<1:raise ValueError("Checkpoint inválido")
    if db.execute('SELECT count(*) FROM filiais').fetchone()[0]!=sum(v[2] for k,v in done.items() if k.startswith('Estabelecimentos')):raise ValueError("Contagem de filiais divergente")
    if db.execute('SELECT count(*) FROM filiais f LEFT JOIN empresas e ON e.raiz=f.raiz WHERE e.raiz IS NULL').fetchone()[0]:raise ValueError("Razão social ausente")
    return comp

def records(db,comp,uf):
    q="""SELECT f.cnpj,f.matriz_filial,e.razao_social,f.fantasia,f.cnae,f.logradouro,f.numero,f.complemento,f.bairro,f.cep,f.uf,f.codigo_municipio,f.cidade,f.arquivo,a.sha256
         FROM filiais f JOIN empresas e ON e.raiz=f.raiz JOIN arquivos a ON a.nome=f.arquivo WHERE f.uf=? ORDER BY f.cnpj"""
    for r in db.execute(q,(uf,)):
        if not cnpj_valid(r[0]):raise ValueError("CNPJ inválido no checkpoint")
        d=dict(zip(COLS,(comp,*r,BASE+comp+'/'+r[-2])))
        if not d['razao_social'] or not d['cidade']:raise ValueError("Identidade incompleta")
        d['cep']=d['cep'] if re.fullmatch(r'\d{8}',d['cep'] or '') and d['cep']!='00000000' else None
        d['matriz_filial']=d['matriz_filial'] if d['matriz_filial'] in ('1','2') else None
        yield d

def write_sql(out,rows,admin,apply=False):
    if type(admin) is not int or admin<=0:raise ValueError("ID importador inválido")
    columns=",".join(COLS)
    types=",".join(n+" "+t for n,t in zip(COLS,TYPES))
    out.write(f"BEGIN;\nSET LOCAL standard_conforming_strings=on;\nSET LOCAL lock_timeout='15s';\nSET LOCAL statement_timeout='300s';\nDO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM usuarios WHERE id={admin} AND ativo AND role='ADMIN') THEN RAISE EXCEPTION 'Administrador inválido'; END IF; END $$;\nCREATE TEMP TABLE _np_rfb ({types}, PRIMARY KEY(competencia,cnpj)) ON COMMIT DROP;\n")
    batch=[];count=0
    def flush():
        if batch:
            out.write(f"INSERT INTO _np_rfb ({columns}) SELECT {columns} FROM jsonb_to_recordset({literal(batch)}) AS x({types});\n")
            batch.clear()
    for d in rows:
        batch.append(d);count+=1
        if len(batch)>=500:flush()
    flush()
    if not count:raise ValueError("UF sem registros")
    # Guard against changed data under same snapshot. Keep manual review on repeat.
    left=",".join("r."+c for c in COLS[2:]);right=",".join("s."+c for c in COLS[2:])
    out.write(f"LOCK TABLE catalogo_nacional_rfb IN SHARE ROW EXCLUSIVE MODE;\nDO $$ BEGIN IF EXISTS (SELECT 1 FROM catalogo_nacional_rfb r JOIN _np_rfb s USING(competencia,cnpj) WHERE ROW({left}) IS DISTINCT FROM ROW({right})) THEN RAISE EXCEPTION 'Dados divergentes na mesma competência; revisar'; END IF; END $$;\n")
    out.write(f"INSERT INTO catalogo_nacional_rfb ({columns}) SELECT {columns} FROM _np_rfb ON CONFLICT(competencia,cnpj) DO NOTHING;\n")
    out.write("SELECT uf,count(*) AS candidatos_no_lote FROM _np_rfb GROUP BY uf;\n")
    out.write("COMMIT;\n" if apply else "ROLLBACK;\n")
    return count

def main():
    a=argparse.ArgumentParser(description=__doc__)
    a.add_argument('--banco',type=Path,required=True);a.add_argument('--saida',type=Path,required=True)
    a.add_argument('--uf',nargs='+',choices=sorted(UFS));a.add_argument('--usuario-importador-id',type=int,required=True)
    a.add_argument('--aplicar',action='store_true');p=a.parse_args()
    if not p.banco.is_file():raise ValueError("SQLite não localizado")
    p.saida.mkdir(parents=True,exist_ok=True)
    with sqlite3.connect(p.banco.resolve().as_uri()+'?mode=ro',uri=True) as db:
        comp=verify(db)
        for uf in sorted(set(p.uf or UFS)):
            dst=p.saida/f'rfb-{comp}-{uf}-{"aplicar" if p.aplicar else "preview"}.sql'
            if dst.exists():raise ValueError(f"Arquivo já existe: {dst}")
            tmp=dst.with_suffix('.part')
            with tmp.open('w',encoding='utf-8',newline='\n') as f:n=write_sql(f,records(db,comp,uf),p.usuario_importador_id,p.aplicar)
            tmp.replace(dst);print(uf,n,dst,flush=True)
if __name__=='__main__':main()

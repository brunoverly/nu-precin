"""Converte feed CSV autorizado/revisado em lote 29b. CNPJ+GTIN exatos; sem aproximação."""
import argparse,csv,json,sys
from datetime import datetime,timezone
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"catalogo_oficial"))
from gerar_carga import validate,cnpj_valid,gtin_valid

def make(audit,feed,lote):
    markets={}
    for x in audit["estabelecimentos"]["registros"]:
        c=x.get("cnpj")
        if not cnpj_valid(c):continue
        if c in markets:raise ValueError("CNPJ duplicado na auditoria")
        markets[c]=x
    result=dict(versao=1,lote=lote,filiais=[],produtos=[],precos=[])
    fs={};ps={}
    for r in feed:
        if r.get("decisao")!="APROVAR":continue
        if r.get("fonte_tipo") not in ("PARCEIRO_AUTORIZADO","ENCARTE_OFICIAL","NFCE_VERIFICADA","OPEN_PRICES_REVISADO","CATALOGO_AUTORIZADO","OFF_REVISADO"):raise ValueError("Tipo de evidência inválido")
        if r.get("fonte_tipo") in ("OFF_REVISADO","OPEN_PRICES_REVISADO") and r.get("licenca_confirmada")!="SIM":raise ValueError("Confirme condições ODbL antes de reutilizar")
        if not gtin_valid(r["gtin"]):raise ValueError("GTIN inválido")
        g=r["gtin"].zfill(14)
        prod=dict(gtin=r["gtin"],nome=r["nome"],marca=r["marca"],descricao=r["descricao"],quantidade=r["quantidade"],unidade=r["unidade"],categoria=r["categoria"],fonte=r["fonte_produto"],fontes_gtin=[r["fonte_produto"]],coletado_em=r["observado_em"],metodo="Feed externo revisado: "+r["fonte_tipo"])
        if g in ps and {k:v for k,v in ps[g].items() if k!="coletado_em"}!={k:v for k,v in prod.items() if k!="coletado_em"}:raise ValueError("Produto divergente dentro do lote")
        ps[g]=prod
        if not r.get("valor"):continue  # catálogo sem preço não gera valor fictício
        if r.get("fonte_tipo") in ("CATALOGO_AUTORIZADO","OFF_REVISADO"):raise ValueError("Catálogo não comprova preço por filial")
        c=r.get("cnpj")
        if c not in markets:raise ValueError("CNPJ não consta na auditoria atual; cadastro de filial confirmado primeiro")
        x=markets[c];e=x["endereco"]
        fs[c]=dict(id=int(x["id"]),id_endereco=int(x["idEndereco"]),nome=x["nome"],logradouro=e["logradouro"],numero=e["numero"],bairro=e["bairro"],cidade=e["cidade"],uf=e["estado"],cep=e.get("cep"),cnpj=c,fonte=r["fonte_filial"],oficial="Identidade de filial confirmada na auditoria e fonte revisada",coletado_em=r["observado_em"])
        origin=r["origem"]
        if origin=="MANUAL" and r.get("condicao_confirmada")!="SIM":raise ValueError("Preço comum só após comprovar preço unitário sem condição promocional")
        if origin=="PROMOCAO" and r["fonte_tipo"]!="ENCARTE_OFICIAL" and r["fonte_tipo"]!="PARCEIRO_AUTORIZADO":raise ValueError("Venda fiscal ou prova colaborativa não comprova vigência promocional")
        result["precos"].append(dict(id_estabelecimento=int(x["id"]),gtin=r["gtin"],origem=origin,valor=r["valor"],preco_original=r.get("preco_original") or None,coletado_em=r["observado_em"],fim=r.get("fim") or None,fonte=r["fonte_preco"],sha256=r["sha256"],pagina=int(r["pagina"]) if r.get("pagina") else None,abrangencia=r["abrangencia"],fonte_tipo=r["fonte_tipo"]))
    result["filiais"]=list(fs.values());result["produtos"]=list(ps.values())
    if not ps:raise ValueError("Nenhum produto aprovado")
    if len(ps)>500 or len(result["precos"])>500:raise ValueError("Divida o feed em lotes de até 500 registros")
    return validate(result)

def main():
    p=argparse.ArgumentParser(description=__doc__)
    for n in ("auditoria","feed","saida"):p.add_argument("--"+n,type=Path,required=True)
    p.add_argument("--lote",required=True)
    a=p.parse_args()
    audit=json.loads(a.auditoria.read_text(encoding="utf-8-sig"))
    with a.feed.open(encoding="utf-8-sig",newline="") as f:r=make(audit,csv.DictReader(f,delimiter=";"),a.lote)
    a.saida.write_text(json.dumps(r,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
    print("Lote validado; use gerar_carga.py do Patch 29b para simular antes de gravar.")
if __name__=="__main__":main()

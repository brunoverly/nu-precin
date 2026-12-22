"""Extrai candidatos de produtos e preços de fontes baixadas/autorizadas. Nunca publica."""
import argparse,csv,gzip,hashlib,json,re,sys
from decimal import Decimal,InvalidOperation
from pathlib import Path
from datetime import datetime,timezone
import xml.etree.ElementTree as ET
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"catalogo_oficial"))
from gerar_carga import cnpj_valid,gtin_valid,instant

OFF="https://world.openfoodfacts.org/data"
OP="https://huggingface.co/datasets/openfoodfacts/open-prices"
NS={"n":"http://www.portalfiscal.inf.br/nfe"}
def csv_out(path,head,iterator):
    n=0;tmp=path.with_suffix(path.suffix+".part")
    with tmp.open("w",encoding="utf-8-sig",newline="") as f:
        w=csv.DictWriter(f,fieldnames=head,delimiter=";",lineterminator="\n");w.writeheader()
        for r in iterator:w.writerow(r);n+=1
    tmp.replace(path);return n

def products(path):
    opener=gzip.open if path.suffix==".gz" else open
    with opener(path,"rt",encoding="utf-8-sig",newline="") as f:
        rd=csv.DictReader(f,delimiter="\t")
        if not {"code","product_name","countries_tags","brands"}.issubset(rd.fieldnames or []):raise ValueError("Esperado TSV oficial OFF")
        for r in rd:
            if "en:brazil" not in (r.get("countries_tags") or "").split(","):continue
            g=r.get("code","")
            if not gtin_valid(g):continue
            yield dict(gtin=g,nome=r.get("product_name",""),marca=r.get("brands",""),embalagem_texto=r.get("quantity",""),quantidade=r.get("product_quantity",""),unidade=r.get("product_quantity_unit",""),categorias=r.get("categories_tags",""),fonte=OFF,licenca="ODbL",situacao="CANDIDATO_COLABORATIVO",decisao="")

def open_prices(path):
    # Arquivo Parquet oficial de Open Prices; leitura por lotes, dependência opcional.
    import pyarrow.parquet as pq
    p=pq.ParquetFile(path)
    required=["id","product_code","price","currency","date","location_osm_address_country_code","location_id","proof_id","price_is_discounted","price_per"]
    optional=["location_osm_display_name","location_osm_address_city","location_osm_address_postcode","proof_type","product_product_name"]
    if not set(required).issubset(p.schema_arrow.names):raise ValueError("Layout Open Prices incompatível")
    columns=required+[x for x in optional if x in p.schema_arrow.names]
    for batch in p.iter_batches(columns=columns,batch_size=4096):
        for r in batch.to_pylist():
            if str(r["location_osm_address_country_code"]).upper()!="BR" or r["currency"]!="BRL" or not gtin_valid(r["product_code"]) or not r["proof_id"]:continue
            yield dict(id_externo=r["id"],gtin=r["product_code"],nome=r.get("product_product_name",""),valor=str(r["price"]),data=str(r["date"]),local_id=r["location_id"],local=r.get("location_osm_display_name",""),cidade=r.get("location_osm_address_city",""),cep=r.get("location_osm_address_postcode",""),prova_id=r["proof_id"],tipo_prova=r.get("proof_type",""),desconto=r["price_is_discounted"],unidade_preco=r["price_per"],fonte=OP,licenca="ODbL",cnpj="",situacao="REVISAR_CNPJ_E_PROVA",decisao="")

def nfce(path):
    data=path.read_bytes()
    if len(data)>10*1024*1024 or re.search(br"<!\s*(?:DOCTYPE|ENTITY)",data,re.I):raise ValueError("XML fora do limite ou declaração externa proibida")
    root=ET.fromstring(data)
    if root.tag!="{http://www.portalfiscal.inf.br/nfe}nfeProc":raise ValueError("Esperado XML nfeProc")
    inf=root.find("n:NFe/n:infNFe",NS); prot=root.find("n:protNFe/n:infProt",NS)
    if inf is None or prot is None:raise ValueError("XML sem protocolo")
    def get(node,name):return node.findtext(name,default="",namespaces=NS).strip()
    if get(inf,"n:ide/n:mod")!="65" or get(inf,"n:ide/n:tpAmb")!="1" or get(prot,"n:cStat")!="100":raise ValueError("Somente NFC-e de produção com autorização registrada")
    cnpj=get(inf,"n:emit/n:CNPJ");chave=get(prot,"n:chNFe")
    if not cnpj_valid(cnpj) or not re.fullmatch(r"\d{44}",chave) or chave[6:20]!=cnpj or inf.get("Id")!="NFe"+chave:raise ValueError("Identidade fiscal divergente")
    emission=get(inf,"n:ide/n:dhEmi")
    if instant(emission)>datetime.now(timezone.utc):raise ValueError("Data futura")
    content_hash=hashlib.sha256(data).hexdigest()
    for det in inf.findall("n:det",NS):
        prod=det.find("n:prod",NS)
        if prod is None:continue
        g=get(prod,"n:cEAN")
        if not gtin_valid(g):continue
        try:
            unit=Decimal(get(prod,"n:vUnCom"));q=Decimal(get(prod,"n:qCom"));desc=Decimal(get(prod,"n:vDesc") or "0")
            if not all(v.is_finite() for v in (unit,q,desc)) or unit<=0 or q<=0 or desc<0:continue
        except InvalidOperation:continue
        # Não guardar chave fiscal, CPF, destinatário ou imagem; prova fica no ambiente autorizado.
        yield dict(cnpj=cnpj,gtin=g,nome=get(prod,"n:xProd"),valor_unitario=str(unit),quantidade=str(q),unidade_comercial=get(prod,"n:uCom"),desconto=str(desc),observado_em=emission,sha256=content_hash,item=det.get("nItem",""),situacao="REVISAR_AUTENTICIDADE_E_CONDICAO",decisao="")
def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("fonte",choices=["off","open-prices","nfce"]);p.add_argument("--entrada",type=Path,required=True);p.add_argument("--saida",type=Path,required=True)
    a=p.parse_args()
    if a.fonte=="off":
        fields="gtin nome marca embalagem_texto quantidade unidade categorias fonte licenca situacao decisao".split();iterator=products(a.entrada)
    elif a.fonte=="open-prices":
        fields="id_externo gtin nome valor data local_id local cidade cep prova_id tipo_prova desconto unidade_preco fonte licenca cnpj situacao decisao".split();iterator=open_prices(a.entrada)
    else:
        fields="cnpj gtin nome valor_unitario quantidade unidade_comercial desconto observado_em sha256 item situacao decisao".split()
        def export_xml():
            for f in sorted(a.entrada.glob("*.xml")):
                try:yield from nfce(f)
                except (ValueError,ET.ParseError,OSError) as e:print("XML ignorado:",str(e),file=sys.stderr)
        iterator=export_xml()
    print(csv_out(a.saida,fields,iterator),"candidatos; nenhum cadastro publicado.")
if __name__=="__main__":main()

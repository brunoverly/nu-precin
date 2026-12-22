"""Lista publicação oficial RFB por WebDAV público. Não baixa os ZIPs."""
import argparse,json,re,urllib.request,xml.etree.ElementTree as ET
from pathlib import Path
from rfb import BASE,EXPECTED,SameHost
NS={"d":"DAV:"}
def ls(u):
    q=urllib.request.Request(u,headers={"Depth":"1","User-Agent":"NuPrecin-importador/1.0"},method="PROPFIND")
    with urllib.request.build_opener(SameHost()).open(q,timeout=60) as r:return ET.fromstring(r.read(2_000_000))
def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--competencia");p.add_argument("--saida",type=Path,required=True);a=p.parse_args()
    dates=sorted(x.text.rstrip("/").split("/")[-1] for x in ls(BASE).findall(".//d:href",NS) if x.text and re.fullmatch(r"\d{4}-\d{2}",x.text.rstrip("/").split("/")[-1]))
    comp=a.competencia or dates[-1]
    if comp not in dates:raise ValueError("Competência não publicada")
    rows=[]
    for r in ls(BASE+comp+"/").findall("d:response",NS):
        name=r.findtext("d:href",namespaces=NS).split("/")[-1]
        size=r.findtext(".//d:getcontentlength",namespaces=NS)
        if name in EXPECTED and size:rows.append(dict(arquivo=name,bytes=int(size),etag=r.findtext(".//d:getetag",namespaces=NS),fonte=BASE+comp+"/"+name))
    if {x["arquivo"] for x in rows}!=EXPECTED:raise ValueError("Publicação incompleta; não iniciar")
    a.saida.write_text(json.dumps(dict(competencia=comp,arquivos=rows),ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
    print(comp,len(rows),"arquivos",sum(x["bytes"] for x in rows),"bytes")
if __name__=="__main__":main()
